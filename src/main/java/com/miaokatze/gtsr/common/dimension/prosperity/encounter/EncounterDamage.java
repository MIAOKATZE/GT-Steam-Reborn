// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSource;
import net.minecraft.util.EntityDamageSourceIndirect;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile;
import com.miaokatze.gtsr.common.weapons.WeaponDamageSource;
import com.miaokatze.gtsr.common.weapons.WeaponKind;

/** Classify the actual attack. A weapon switched into the shooter's hand after launch is irrelevant. */
public final class EncounterDamage {

    public enum Projectile {
        NONE,
        BOW,
        BOLT,
        DART
    }

    private EncounterDamage() {}

    public static boolean infinity(DamageSource source) {
        String key = source.getDamageType();
        return "infinity".equals(key) || "damage.gtnl.infinity".equals(key);
    }

    /** Execution normally writes zero and publishes death directly. Route it through the boss's hurt path. */
    public static boolean strikeInfinity(Entity target, EntityPlayer player) {
        if (!BossCombatEffects.isBoss(target)) return false;
        if (!target.worldObj.isRemote)
            target.attackEntityFrom(new EntityDamageSource("infinity", player).setDamageBypassesArmor(), 500);
        return true;
    }

    public static boolean ranged(DamageSource source) {
        return !infinity(source) && (source.isProjectile() || source instanceof EntityDamageSourceIndirect
            || source.getSourceOfDamage() != null && source.getSourceOfDamage() != source.getEntity());
    }

    public static boolean gun(DamageSource source) {
        return source instanceof WeaponDamageSource;
    }

    /** External bullets can pierce the foundry's ranged ward without gaining the five guns' bonus or cap exemption. */
    public static boolean firearm(DamageSource source) {
        if (gun(source)) return true;
        if (projectile(source) != Projectile.NONE) return false;
        String key = source.getDamageType();
        if (key == null) return false;
        // GTMD marks both the ordinary and armour-piercing portion as gttacz.bullet.
        if ("bullet".equals(key) || key.endsWith(".bullet") || key.endsWith(":bullet") || "gun".equals(key))
            return true;
        // Core hitscan uses a direct player/mob damage source with the projectile flag.
        return source.isProjectile() && source.getSourceOfDamage() == source.getEntity()
            && ("player".equals(key) || "mob".equals(key));
    }

    public static WeaponKind weapon(DamageSource source) {
        Entity direct = source.getSourceOfDamage();
        if (!gun(source)) return null;
        if (direct instanceof EntityWeaponProjectile) return ((EntityWeaponProjectile) direct).kind();
        if ("gtsr.singularity".equals(source.getDamageType())) return WeaponKind.SINGULARITY;
        if ("gtsr.radiation".equals(source.getDamageType())) return WeaponKind.CONTAINMENT;
        return null;
    }

    public static boolean radiation(DamageSource source) {
        return "radiation".equals(source.getDamageType()) || "gtsr.radiation".equals(source.getDamageType())
            || nuclear(source);
    }

    public static boolean nuclear(DamageSource source) {
        return "nuke".equals(source.getDamageType()) || "nuke.player".equals(source.getDamageType());
    }

    public static boolean explosion(DamageSource source) {
        return !infinity(source) && (source.isExplosion() || EntityWeaponProjectile.explosive(weapon(source)));
    }

    public static Projectile projectile(DamageSource source) {
        if (!ranged(source) || gun(source)) return Projectile.NONE;
        Entity direct = source.getSourceOfDamage();
        String name = direct == null ? ""
            : direct.getClass()
                .getName();
        // TConstruct's bolt, shuriken and throwing knife all descend from EntityArrow and report "arrow".
        if (name.equals("tconstruct.weaponry.entity.BoltEntity") || "bolt".equals(source.getDamageType()))
            return Projectile.BOLT;
        if (name.equals("tconstruct.weaponry.entity.ShurikenEntity")
            || name.equals("tconstruct.weaponry.entity.ThrowingKnifeEntity")
            || name.equals("tconstruct.tools.entity.DaggerEntity")
            || "shuriken".equals(source.getDamageType())
            || "dart".equals(source.getDamageType())) return Projectile.DART;
        if (direct instanceof EntityArrow || "arrow".equals(source.getDamageType())) return Projectile.BOW;
        return Projectile.NONE;
    }

    /** NONE means all three projectile families are uncapped in the opening phase. */
    public static Projectile courtWeakness(int phase) {
        if (phase <= 1) return Projectile.NONE;
        return phase == 2 ? Projectile.DART : phase == 3 ? Projectile.BOW : Projectile.BOLT;
    }

    public static boolean courtRestricts(int phase, Projectile type) {
        Projectile weakness = courtWeakness(phase);
        return type != Projectile.NONE && weakness != Projectile.NONE && type != weakness;
    }

    static float cap(EntityEncounterBase victim, DamageSource source) {
        boolean court = victim instanceof EntityOldEcho && ((EntityOldEcho) victim).isCourtBattle();
        if (infinity(source) && BossCombatEffects.isBoss(victim)) return court ? 200 : 500;
        if (gun(source)) return Float.MAX_VALUE;
        Projectile type = projectile(source);
        if (court) return courtRestricts(((EntityOldEcho) victim).getCombatPhase(), type) ? BossVitality.RANGED_CAP
            : Float.MAX_VALUE;
        if (type != Projectile.NONE) return BossVitality.RANGED_CAP;
        if (explosion(source) || radiation(source)) return Float.MAX_VALUE;
        return ranged(source) && BossCombatEffects.isBoss(victim) ? BossVitality.RANGED_CAP : Float.MAX_VALUE;
    }
}
