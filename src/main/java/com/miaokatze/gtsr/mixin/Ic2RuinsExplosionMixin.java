// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterDamage;

/** IC2 maintains a private destruction bitset. Keep its native ray tests, shielding, damage and radiation. */
@Pseudo
@Mixin(targets = "ic2.core.ExplosionIC2", remap = false)
public abstract class Ic2RuinsExplosionMixin {

    @Shadow
    @Final
    private World worldObj;
    @Shadow
    @Final
    private float power;

    @Inject(method = "destroyUnchecked", at = @At("HEAD"), cancellable = true, require = 1)
    private void gtsr$protectRuins(int x, int y, int z, boolean noDrop, CallbackInfo ci) {
        if (worldObj.provider instanceof WorldProviderProsperityRuins) ci.cancel();
    }

    @WrapOperation(
        method = "doExplosion",
        at = {
            @At(
                value = "INVOKE",
                target = "Lnet/minecraft/entity/Entity;func_70097_a(Lnet/minecraft/util/DamageSource;F)Z"),
            @At(
                value = "INVOKE",
                target = "Lnet/minecraft/entity/Entity;attackEntityFrom(Lnet/minecraft/util/DamageSource;F)Z") },
        require = 1)
    private boolean gtsr$reactorDamage(Entity target, DamageSource source, float damage, Operation<Boolean> original) {
        if (damage > 0 && target instanceof EntityOldEcho echo
            && echo.isObserverBattle()
            && worldObj.provider instanceof WorldProviderProsperityRuins
            && EncounterDamage.nuclear(source)) return echo.reactorStrike(source, power, damage);
        return original.call(target, source, damage);
    }
}
