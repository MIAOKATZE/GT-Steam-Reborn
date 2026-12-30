// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.compat.gtnl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.api.compat.IAdditionalSteamSourceHolder;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;

/** GTNL owns steam conversion and accounting. Consumers draw only from the paid local tank. */
public final class PipelessSteamSupport {

    private static volatile boolean hatchClassResolved;
    private static Class<? extends IMetaTileEntity> cachedHatchClass;

    private PipelessSteamSupport() {}

    public static Fluid inletFluid(Fluid fluid, Fluid steam) {
        if (steam == null || fluid == null || fluid == steam) return fluid;
        return "steam".equals(fluid.getName()) || "ic2steam".equals(fluid.getName()) ? steam : fluid;
    }

    public static FluidStack inletStack(FluidStack stack, Fluid steam) {
        if (stack == null || steam == null || (stack.tag != null && !stack.tag.hasNoTags())) return stack;
        Fluid fluid = stack.getFluid();
        if (inletFluid(fluid, steam) != steam || (fluid == steam && stack.tag == null)) return stack;
        return new FluidStack(steam, stack.amount);
    }

    public static List<Class<? extends IMetaTileEntity>> candidates(
        List<? extends Class<? extends IMetaTileEntity>> nativeClasses, boolean steam) {
        List<Class<? extends IMetaTileEntity>> result = new ArrayList<>(nativeClasses);
        if (steam && GTNLMixinSelection.pipelessEnabled()) result.add(hatchClass());
        return result;
    }

    public static void clear(Object controller) {
        if (controller instanceof IAdditionalSteamSourceHolder holder) holder.gtsr$getAdditionalSteamSources()
            .clear();
    }

    public static void updateTextures(Object controller, int casing) {
        if (!GTNLMixinSelection.pipelessEnabled()) return;
        if (controller instanceof IAdditionalSteamSourceHolder holder)
            for (MTEHatch hatch : holder.gtsr$getAdditionalSteamSources()) hatch.updateTexture(casing);
    }

    @SuppressWarnings("unchecked")
    public static Class<? extends IMetaTileEntity> hatchClass() {
        if (hatchClassResolved) {
            return cachedHatchClass;
        }
        try {
            Class<? extends IMetaTileEntity> resolved = (Class<? extends IMetaTileEntity>) Class.forName(
                "com.science.gtnl.common.machine.hatch.WirelessSteamEnergyHatch",
                false,
                PipelessSteamSupport.class.getClassLoader());
            cachedHatchClass = resolved;
            hatchClassResolved = true;
            return resolved;
        } catch (ClassNotFoundException missing) {
            throw new IllegalStateException("GTNL pipeless compatibility loaded without its hatch", missing);
        }
    }

    public static boolean add(Object controller, IGregTechTileEntity tile, int casing) {
        if (!(controller instanceof IAdditionalSteamSourceHolder holder) || tile == null) return false;
        if (!(tile.getMetaTileEntity() instanceof MTEHatch hatch) || !isSupplyHatch(hatch)) return false;
        hatch.updateTexture(casing);
        if (!holder.gtsr$getAdditionalSteamSources()
            .contains(hatch))
            holder.gtsr$getAdditionalSteamSources()
                .add(hatch);
        return true;
    }

    public static boolean isSupplyHatch(MTEHatch hatch) {
        return GTNLMixinSelection.pipelessEnabled() && supportedTier(hatch) && hatchClass().isInstance(hatch);
    }

    private static boolean supportedTier(MTEHatch hatch) {
        return hatch.mTier == 0 || hatch.mTier == 1;
    }

    public static boolean matches(IMetaTileEntity tile, List<? extends Class<? extends IMetaTileEntity>> classes) {
        if (GTNLMixinSelection.pipelessEnabled() && hatchClass().isInstance(tile) && !supportedTier((MTEHatch) tile)) {
            return false;
        }
        for (int i = 0, size = classes.size(); i < size; i++) {
            if (classes.get(i)
                .isInstance(tile)) return true;
        }
        return false;
    }

    public static int count(Object controller) {
        if (!GTNLMixinSelection.pipelessEnabled()) return 0;
        return controller instanceof IAdditionalSteamSourceHolder holder ? holder.gtsr$getAdditionalSteamSources()
            .size() : 0;
    }

    public static List<FluidStack> getStored(Object controller) {
        if (!GTNLMixinSelection.pipelessEnabled()) return Collections.emptyList();
        if (!(controller instanceof IAdditionalSteamSourceHolder holder)) return Collections.emptyList();
        List<MTEHatch> sources = holder.gtsr$getAdditionalSteamSources();
        if (sources.isEmpty()) return Collections.emptyList();
        List<FluidStack> result = new ArrayList<>(sources.size());
        for (int i = 0, size = sources.size(); i < size; i++) {
            MTEHatch hatch = sources.get(i);
            if (!hatch.isValid()) continue;
            FluidStack stack = hatch.drain(Integer.MAX_VALUE, false);
            if (stack != null && stack.amount > 0) result.add(stack.copy());
        }
        return result;
    }

    public static long available(Object controller, FluidStack request) {
        return drain(controller, request, Long.MAX_VALUE, true);
    }

    public static long drain(Object controller, FluidStack request, long amount, boolean simulate) {
        if (!GTNLMixinSelection.pipelessEnabled()) return 0;
        if (!(controller instanceof IAdditionalSteamSourceHolder holder) || request == null || amount <= 0) return 0;
        long remaining = amount;
        for (MTEHatch hatch : holder.gtsr$getAdditionalSteamSources()) {
            if (!hatch.isValid() || remaining <= 0) continue;
            int limit = (int) Math.min(remaining, Integer.MAX_VALUE);
            FluidStack probe = hatch.drain(limit, false);
            if (probe == null || !probe.isFluidEqual(request) || probe.amount <= 0) continue;
            FluidStack drained = simulate ? probe : hatch.drain(Math.min(limit, probe.amount), true);
            if (drained != null && drained.isFluidEqual(request)) remaining -= drained.amount;
        }
        return amount - remaining;
    }
}
