// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import net.minecraft.entity.EntityLivingBase;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Vanilla compares the next ordinary hit against this amount for the remaining hurt-resistant ticks. */
@Mixin(EntityLivingBase.class)
public interface WeaponDamageAccess {

    @Accessor("lastDamage")
    float gtsr$getLastDamage();

    @Accessor("lastDamage")
    void gtsr$setLastDamage(float damage);
}
