// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.util;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.DamageSource;

import com.miaokatze.gtsr.mixin.WeaponDamageAccess;

/** One pellet or status tick. Keep vanilla mitigation, Forge events and the surrounding hit's full hurt window. */
public final class IndependentDamage {

    private IndependentDamage() {}

    public static boolean apply(EntityLivingBase target, DamageSource source, float amount) {
        int prior = target.hurtResistantTime;
        WeaponDamageAccess memory = target instanceof WeaponDamageAccess ? (WeaponDamageAccess) target : null;
        float last = memory == null ? 0 : memory.gtsr$getLastDamage();
        double x = target.motionX, y = target.motionY, z = target.motionZ;
        boolean changed = target.velocityChanged, airborne = target.isAirBorne;
        float yaw = target.attackedAtYaw;
        target.hurtResistantTime = 0;
        try {
            return target.attackEntityFrom(source, amount);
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
}
