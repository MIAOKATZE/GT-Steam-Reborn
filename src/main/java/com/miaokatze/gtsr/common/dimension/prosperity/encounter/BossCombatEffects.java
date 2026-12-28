// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSource;
import net.minecraft.util.EntityDamageSourceIndirect;
import net.minecraft.world.EnumDifficulty;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.util.IndependentDamage;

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
        return apply(attacker, target, source, amount, Impact.STRIKE);
    }

    /** Only the cutting leaves and the two slams qualify. A simultaneous reflected shot is still a pulse. */
    public static boolean hitEclipse(EntityOldEcho attacker, EntityPlayer target, float amount) {
        return attacker.isObserverBattle() && apply(attacker, target, indirectMagic(attacker), amount, Impact.ECLIPSE);
    }

    /** An active status can tick through another strike. Neither hit can consume the other's damage. */
    public static boolean pulse(Entity attacker, EntityPlayer target, DamageSource source, float amount) {
        return apply(attacker, target, source, amount, Impact.PULSE);
    }

    private static boolean apply(Entity attacker, EntityPlayer target, DamageSource source, float amount,
        Impact impact) {
        if (attacker instanceof EntityEncounterBase actor) {
            EntityEncounterBase owner = actor.battleOwner();
            if (owner == null || owner.hasBattlefield() && !owner.inBattlefield(target)) return false;
        }
        float before = target.getHealth();
        boolean accepted = impact == Impact.PULSE ? IndependentDamage.apply(target, source, amount)
            : target.attackEntityFrom(source, amount);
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
}
