// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.weapons;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.EntityDamageSourceIndirect;

import com.miaokatze.gtsr.mixin.WeaponDamageAccess;

/** Keeps native killer attribution while carrying the launch-time loot modifier. */
public final class WeaponDamageSource extends EntityDamageSourceIndirect {

    public final int looting;

    /**
     * Keep native armor, death, attribution, hurt events and true invulnerability.
     * The hit itself never adds momentum or borrows the next attack's invulnerability window.
     */
    public boolean hit(EntityLivingBase target, float amount) {
        if (target == null || !target.isEntityAlive() || target.isEntityInvulnerable() || !(amount > 0)) return false;
        if (target instanceof EntityPlayer && target != getEntity()) {
            // Lingering projectiles can lose their shooter across logout or dimension changes.
            if (!(getEntity() instanceof EntityPlayer) || getEntity().worldObj != target.worldObj) return false;
            EntityPlayer shooter = (EntityPlayer) getEntity();
            if (!shooter.canAttackPlayer((EntityPlayer) target)) return false;
            if (shooter instanceof EntityPlayerMP && !((EntityPlayerMP) shooter).mcServer.isPVPEnabled()) return false;
        }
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
                Entity direct = getSourceOfDamage();
                WeaponKind kind = direct instanceof EntityWeaponProjectile shot ? shot.kind()
                    : direct instanceof EntityWeaponSingularity ? WeaponKind.SINGULARITY
                        : direct instanceof EntityContainmentField || direct == shooter ? WeaponKind.CONTAINMENT : null;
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
