// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterDamage;

/** Execution bypasses the entire damage pipeline. Only replace the execution branch on actual bosses. */
@Pseudo
@Mixin(targets = "fox.spiteful.avaritia.items.tools.ItemSwordInfinity", remap = false)
public abstract class InfinitySwordEncounterMixin {

    @Inject(
        method = { "hitEntity", "func_77644_a" },
        at = { @At(value = "INVOKE", target = "Lnet/minecraft/entity/EntityLivingBase;func_70606_j(F)V"),
            @At(value = "INVOKE", target = "Lnet/minecraft/entity/EntityLivingBase;setHealth(F)V") },
        cancellable = true,
        require = 1)
    private void gtsr$limitExecution(ItemStack weapon, EntityLivingBase target, EntityLivingBase user,
        CallbackInfoReturnable<Boolean> ci) {
        if (user instanceof EntityPlayer && EncounterDamage.strikeInfinity(target, (EntityPlayer) user))
            ci.setReturnValue(true);
    }
}
