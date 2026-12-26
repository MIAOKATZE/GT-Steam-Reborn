// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.weapons;

import java.lang.ref.WeakReference;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.EntityDamageSourceIndirect;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.mixin.WeaponDamageAccess;

/** Keeps native killer attribution while carrying the launch-time loot modifier. */
public final class WeaponDamageSource extends EntityDamageSourceIndirect {

    public final int looting;

    /** Shared by the projectile and its fragments or gravity node. A UUID persists, a HUD receipt does not. */
    static final class Launch extends WeakReference<EntityLivingBase> {

        final WeaponKind kind;
        private final double x, y, z;
        private final long firedAt;

        Launch(EntityLivingBase shooter, WeaponKind kind) {
            super(shooter);
            this.kind = kind;
            x = shooter.posX;
            y = shooter.posY;
            z = shooter.posZ;
            firedAt = shooter.worldObj == null || shooter.worldObj.getWorldInfo() == null ? 0
                : shooter.worldObj.getTotalWorldTime();
        }

        boolean reaches(EntityEncounterBase target) {
            return get() instanceof EntityPlayer player && target.acceptsShot(player, x, y, z, firedAt);
        }
    }

    static WeaponKind receipt(Entity direct, EntityLivingBase shooter) {
        if (shooter == null) return null;
        if (direct == shooter) return WeaponKind.CONTAINMENT;
        Launch launch = launch(direct);
        return launch != null && launch.get() == shooter ? launch.kind : null;
    }

    private static Launch launch(Entity direct) {
        return direct instanceof EntityWeaponProjectile shot ? shot.launch
            : direct instanceof EntityWeaponSingularity node ? node.launch
                : direct instanceof EntityContainmentField field ? field.launch : null;
    }

    static boolean canReach(Entity target, Launch shot) {
        if (!(target instanceof EntityEncounterBase actor)) return true;
        EntityEncounterBase owner = actor.battleOwner();
        return owner != null && (!owner.hasBattlefield() || shot != null && shot.reaches(owner));
    }

    boolean canReach(Entity target) {
        if (!(target instanceof EntityEncounterBase) || getSourceOfDamage() == getEntity()) return true;
        Launch shot = launch(getSourceOfDamage());
        return (shot == null || shot.get() == getEntity()) && canReach(target, shot);
    }

    /** Check physical control and health damage against the same current team and server rules. */
    static boolean canAffectPlayer(Entity source, EntityPlayer target) {
        if (source == target) return true;
        if (!(source instanceof EntityPlayer shooter) || shooter.worldObj != target.worldObj) return false;
        if (shooter instanceof EntityPlayerMP mp && (mp.mcServer == null || !mp.mcServer.isPVPEnabled())) return false;
        return shooter.canAttackPlayer(target);
    }

    /**
     * Keep native armor, death, attribution, hurt events and true invulnerability.
     * The hit itself never adds momentum or borrows the next attack's invulnerability window.
     */
    public boolean hit(EntityLivingBase target, float amount) {
        if (target == null || !target.isEntityAlive() || target.isEntityInvulnerable() || !(amount > 0)) return false;
        if (!canReach(target)) return false;
        if (target instanceof EntityPlayer player && !canAffectPlayer(getEntity(), player)) return false;
        int prior = target.hurtResistantTime;
        WeaponDamageAccess memory = target instanceof WeaponDamageAccess ? (WeaponDamageAccess) target : null;
        float last = memory == null ? 0 : memory.gtsr$getLastDamage();
        double x = target.motionX, y = target.motionY, z = target.motionZ;
        boolean changed = target.velocityChanged, airborne = target.isAirBorne;
        float yaw = target.attackedAtYaw;
        target.hurtResistantTime = 0;
        try {
            boolean accepted = target.attackEntityFrom(this, amount);
            if (accepted && getEntity() instanceof EntityPlayerMP shooter
                && shooter != target
                && shooter.worldObj == target.worldObj) {
                WeaponKind kind = receipt(getSourceOfDamage(), shooter);
                if (kind != null) PortableWeapons.CONTROLLER.confirmHit(shooter, kind);
            }
            return accepted;
        } finally {
            target.hurtResistantTime = prior;
            if (memory != null) memory.gtsr$setLastDamage(last);
            target.motionX = x;
            target.motionY = y;
            target.motionZ = z;
            target.velocityChanged = changed;
            target.isAirBorne = airborne;
            target.attackedAtYaw = yaw;
        }
    }

    public WeaponDamageSource(String name, Entity direct, EntityLivingBase shooter, int looting) {
        super(name, direct, shooter);
        this.looting = looting;
    }
}
