// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;

@Pseudo
@Mixin(targets = "ic2.core.block.reactor.tileentity.TileEntityNuclearReactorElectric", remap = false)
public abstract class Ic2RuinsReactorMixin {

    @Shadow
    public abstract void setHeat(int heat);

    // The reactor and its chambers are normally removed before IC2 even creates the explosion.
    @WrapOperation(
        method = "explode",
        at = { @At(value = "INVOKE", target = "Lnet/minecraft/world/World;func_147468_f(III)Z"),
            @At(value = "INVOKE", target = "Lnet/minecraft/world/World;setBlockToAir(III)Z") },
        require = 2)
    private boolean gtsr$preserveHousing(World world, int x, int y, int z, Operation<Boolean> original) {
        return !(world.provider instanceof WorldProviderProsperityRuins) && original.call(world, x, y, z);
    }

    @Inject(method = "explode", at = @At("RETURN"), require = 1)
    private void gtsr$endMeltdown(CallbackInfo ci) {
        // IC2 has already spent the contents. Do not let the retained empty housing explode again each cycle.
        if (((TileEntity) (Object) this).getWorldObj().provider instanceof WorldProviderProsperityRuins) setHeat(0);
    }
}
