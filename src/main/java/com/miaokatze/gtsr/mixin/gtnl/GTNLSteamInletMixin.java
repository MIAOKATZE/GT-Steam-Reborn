// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin.gtnl;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import gregtech.api.enums.Materials;

/** Keep the original tank contents. Only GTNL's filter and accounting lookups need the GT steam identity. */
@Pseudo
@Mixin(targets = "com.science.gtnl.common.machine.hatch.WirelessSteamDynamoHatch", remap = false)
public abstract class GTNLSteamInletMixin {

    @ModifyArg(
        method = "isFluidInputAllowed",
        at = @At(
            value = "INVOKE",
            target = "Lcom/science/gtnl/common/machine/hatch/FluidIdUtils;matchesAny(Ljava/util/Set;Lnet/minecraftforge/fluids/FluidStack;)Z"),
        index = 1,
        require = 1)
    private FluidStack gtsr$inletStack(FluidStack stack) {
        return PipelessSteamSupport.inletStack(stack, Materials.Steam.mGas);
    }

    @ModifyArg(
        method = "isFilteredToFluid",
        at = @At(
            value = "INVOKE",
            target = "Lcom/science/gtnl/common/machine/hatch/FluidIdUtils;matchesAny(Ljava/util/Set;Lnet/minecraftforge/fluids/Fluid;)Z"),
        index = 1,
        require = 1)
    private Fluid gtsr$inletFilter(Fluid fluid) {
        return PipelessSteamSupport.inletFluid(fluid, Materials.Steam.mGas);
    }

    @ModifyArg(
        method = { "tryDepositingSteam", "tryFetchingSteam" },
        at = @At(
            value = "INVOKE",
            target = "Lcom/science/gtnl/utils/enums/SteamTypes;fromFluid(Lnet/minecraftforge/fluids/Fluid;)Lcom/science/gtnl/utils/enums/SteamTypes;"),
        index = 0,
        require = 1)
    private Fluid gtsr$inletCredit(Fluid fluid) {
        return PipelessSteamSupport.inletFluid(fluid, Materials.Steam.mGas);
    }
}
