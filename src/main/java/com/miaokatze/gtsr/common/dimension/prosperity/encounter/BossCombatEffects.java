// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSource;
import net.minecraft.util.EntityDamageSourceIndirect;
import net.minecraft.world.EnumDifficulty;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.util.IndependentDamage;
import com.miaokatze.gtsr.mixin.WeaponDamageAccess;

/** Shared player damage boundary for active prosperity bosses, including their projectiles. */
public final class BossCombatEffects {

    private enum Impact {
        STRIKE,
        PULSE,
        ECLIPSE
    }

    private BossCombatEffects() {}

    public static boolean isBoss(Entity attacker) {
        if (attacker instanceof EntitySilentKing) return true;
        return attacker instanceof EntityOldEcho && ((EntityOldEcho) attacker).isMajorBoss();
    }

    // EntityDamageSource normally scales all mob hits again in EntityPlayer#attackEntityFrom.
    // The formula book already specifies incoming HP. Preserve vanilla's peaceful suppression.
    private static boolean peaceful(Entity attacker) {
        return attacker.worldObj != null && attacker.worldObj.difficultySetting == EnumDifficulty.PEACEFUL;
    }

    public static DamageSource physical(Entity attacker) {
        return new EntityDamageSource("mob", attacker) {

            @Override
            public boolean isDifficultyScaled() {
                return peaceful(attacker);
            }
        };
    }

    public static DamageSource indirectMagic(Entity attacker) {
        return new EntityDamageSourceIndirect("indirectMagic", attacker, attacker) {

            @Override
            public boolean isDifficultyScaled() {
                return peaceful(attacker);
            }
        }.setDamageBypassesArmor()
            .setMagicDamage();
    }

    /** Keep vanilla's accepted-hit result for the caller's knockback and mixed-damage follow-up. */
    public static boolean hit(Entity attacker, EntityPlayer target, DamageSource source, float amount) {
        return hitFinal(
            attacker,
            target,
            source,
            isBoss(attacker) ? amount * (source.isMagicDamage() ? 2F : 3F) : amount);
    }

    /** Authored encounters specify final pre-mitigation damage. Keep Forge, armour and absorption in the path. */
    public static boolean hitFinal(Entity attacker, EntityPlayer target, DamageSource source, float amount) {
        return hitFinal(attacker, target, source, amount, 0);
    }

    public static boolean hitFinal(Entity attacker, EntityPlayer target, DamageSource source, float amount,
        float fire) {
        return hitFinal(attacker, target, source, amount, null, 0, fire);
    }

    public static boolean hitFinal(Entity attacker, EntityPlayer target, DamageSource source, float amount,
        DamageSource second, float secondAmount, float fire) {
        return apply(attacker, target, source, amount, Impact.STRIKE, second, secondAmount, fire);
    }

    /** Only the cutting leaves and the two slams qualify. A simultaneous reflected shot is still a pulse. */
    public static boolean hitEclipse(EntityOldEcho attacker, EntityPlayer target, float amount) {
        return attacker.isObserverBattle()
            && apply(attacker, target, indirectMagic(attacker), amount, Impact.ECLIPSE, null, 0, 0);
    }

    /** An active status can tick through another strike. Neither hit can consume the other's damage. */
    public static boolean pulse(Entity attacker, EntityPlayer target, DamageSource source, float amount) {
        return pulse(attacker, target, source, amount, 0);
    }

    public static boolean pulse(Entity attacker, EntityPlayer target, DamageSource source, float amount, float fire) {
        return apply(attacker, target, source, amount, Impact.PULSE, null, 0, fire);
    }

    private static boolean apply(Entity attacker, EntityPlayer target, DamageSource source, float amount, Impact impact,
        DamageSource second, float secondAmount, float fire) {
        if (attacker instanceof EntityEncounterBase actor) {
            EntityEncounterBase owner = actor.battleOwner();
            if (owner == null || owner.hasBattlefield() && !owner.inBattlefield(target)) return false;
        }
        float before = target.getHealth();
        int phase = fire > 0 && attacker instanceof EntitySilentKing king ? king.getCombatPhase() : 0;
        boolean accepted = second != null ? split(attacker, target, source, amount, second, secondAmount)
            : impact == Impact.PULSE ? IndependentDamage.apply(target, source, amount)
                : target.attackEntityFrom(source, amount);
        if (accepted && fire > 0
            && canContinue(attacker, target)
            && (!(attacker instanceof EntitySilentKing king) || king.getCombatPhase() == phase)) {
            IndependentDamage.apply(target, physical(attacker).setFireDamage(), fire);
        }
        float after = target.getHealth();
        // Absorption, cancellation and invulnerability can accept a hit without costing any actual HP.
        if (isBoss(attacker) && !target.worldObj.isRemote && after < before && after > 0 && target.isEntityAlive()) {
            PlayerHealthPotion potion = impact == Impact.ECLIPSE ? ObservationTerminationPotion.instance()
                : LifeDisintegrationPotion.instance();
            if (potion == null) throw new IllegalStateException("Missing boss wound potion for " + impact);
            potion.lock(target);
        }
        return accepted;
    }

    private static boolean canContinue(Entity attacker, EntityPlayer target) {
        return attacker.isEntityAlive() && target.isEntityAlive()
            && (!(attacker instanceof EntityOldEcho echo) || echo.getPhaseLockTicks() == 0);
    }

    // Both parts share one vanilla hurt window. Only the excess over the preceding hit is due, in the same ratio.
    private static boolean split(Entity attacker, EntityPlayer target, DamageSource source, float amount,
        DamageSource second, float secondAmount) {
        WeaponDamageAccess memory = target instanceof WeaponDamageAccess access ? access : null;
        float total = amount + secondAmount;
        float previous = memory == null ? 0 : memory.gtsr$getLastDamage();
        float blocked = target.hurtResistantTime > target.maxHurtResistantTime / 2F ? Math.min(1F, previous / total)
            : 0;
        boolean accepted = false;
        try {
            if (memory != null && blocked > 0) memory.gtsr$setLastDamage(amount * blocked);
            accepted = target.attackEntityFrom(source, amount);
        } finally {
            if (memory != null) memory.gtsr$setLastDamage(accepted ? total : previous);
        }
        if (accepted && blocked < 1 && canContinue(attacker, target)) {
            IndependentDamage.apply(target, second, secondAmount * (1 - blocked));
        }
        return accepted;
    }
}
