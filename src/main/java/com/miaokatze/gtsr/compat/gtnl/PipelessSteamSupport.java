// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.compat.gtnl;

import java.util.ArrayList;
import java.util.List;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.api.compat.IAdditionalSteamSourceHolder;

import gregtech.api.enums.OutputHatchType;
import gregtech.api.interfaces.IOutputHatch;
import gregtech.api.interfaces.IOutputHatchTransaction;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.util.GTUtility.FluidId;

/** Accesses only the paid local tank; network refilling remains the hatch's responsibility. */
public final class PipelessSteamSupport {

    private static final String SUPPLY = "com.science.gtnl.common.machine.hatch.WirelessSteamEnergyHatch";
    private static final String VENT = "com.science.gtnl.common.machine.hatch.WirelessSteamDynamoHatch";

    private PipelessSteamSupport() {}

    public static boolean enabled() {
        return GTNLMixinSelection.pipelessEnabled();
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

    public static Class<? extends IMetaTileEntity> hatchClass() {
        return HatchTypes.SUPPLY;
    }

    private static final class HatchTypes {

        private static final Class<? extends IMetaTileEntity> SUPPLY = load(PipelessSteamSupport.SUPPLY);
    }

    private static final class VentType {

        private static final List<Class<? extends IMetaTileEntity>> CLASSES = java.util.Collections.singletonList(load(VENT));
    }

    private static Class<? extends IMetaTileEntity> load(String className) {
        try {
            return Class.forName(className, false, PipelessSteamSupport.class.getClassLoader())
                .asSubclass(IMetaTileEntity.class);
        } catch (ClassNotFoundException missing) {
            throw new IllegalStateException("GTNL pipeless compatibility loaded without its hatch", missing);
        }
    }

    public static boolean isSupplyPort(IMetaTileEntity tile) {
        return GTNLMixinSelection.pipelessEnabled() && tile instanceof MTEHatch hatch
            && supportedTier(hatch)
            && hatchClass().isInstance(hatch);
    }

    public static boolean isVentType(IMetaTileEntity tile) {
        return tile != null && tile.getClass().getName().equals(VENT);
    }

    public static boolean isVentPort(IMetaTileEntity tile) {
        return isVentType(tile) && GTNLMixinSelection.pipelessEnabled()
            && tile instanceof MTEHatch hatch && supportedTier(hatch);
    }

    public static List<Class<? extends IMetaTileEntity>> ventClasses() {
        return enabled() ? VentType.CLASSES : java.util.Collections.emptyList();
    }

    public static boolean addFluidOutput(MTEMultiBlockBase machine, IGregTechTileEntity tile, int casing) {
        if (tile == null) return false;
        IMetaTileEntity hatch = tile.getMetaTileEntity();
        return (!isVentType(hatch) || isVentPort(hatch)) && machine.addOutputHatchToMachineList(tile, casing);
    }

    public static boolean addVent(MTEMultiBlockBase machine, IGregTechTileEntity tile, int casing) {
        return tile != null && isVentPort(tile.getMetaTileEntity())
            && machine.addOutputHatchToMachineList(tile, casing);
    }

    public static boolean hasGeneralOutput(MTEMultiBlockBase machine) {
        return machine.mOutputHatches.stream().anyMatch(hatch -> !isVentType(hatch));
    }

    public static List<IOutputHatch> restrictVentOutputs(List<IOutputHatch> hatches) {
        if (!enabled()) return hatches;
        // GT returns a new list for each output lookup. Keep its original order and native transactions.
        hatches.replaceAll(hatch -> hatch instanceof IMetaTileEntity meta && isVentPort(meta)
            ? ventOutput(hatch) : hatch);
        return hatches;
    }

    public static IOutputHatch ventOutput(IOutputHatch hatch) {
        return new VentOutput(hatch);
    }

    private static final class VentOutput implements IOutputHatch {

        private final IOutputHatch nativeHatch;

        private VentOutput(IOutputHatch nativeHatch) {
            this.nativeHatch = nativeHatch;
        }

        @Override
        public boolean isFiltered() {
            return true;
        }

        @Override
        public boolean isFilteredToFluid(FluidId id) {
            return id != null && acceptsSteam(id.getFluidStack().getFluid()) && nativeHatch.isFilteredToFluid(id);
        }

        @Override
        public OutputHatchType getHatchType() {
            return nativeHatch.getHatchType();
        }

        @Override
        public boolean storePartial(FluidStack stack, boolean simulate) {
            return stack != null && acceptsSteam(stack.getFluid()) && nativeHatch.storePartial(stack, simulate);
        }

        @Override
        public IOutputHatchTransaction createTransaction() {
            IOutputHatchTransaction transaction = nativeHatch.createTransaction();
            return new IOutputHatchTransaction() {

                @Override
                public IOutputHatch getHatch() {
                    return VentOutput.this;
                }

                @Override
                public boolean hasAvailableSpace() {
                    return transaction.hasAvailableSpace();
                }

                @Override
                public boolean storePartial(FluidId id, FluidStack stack, long total, long parallel) {
                    return acceptsSteam(stack.getFluid()) && transaction.storePartial(id, stack, total, parallel);
                }

                @Override
                public void complete(FluidId id) {
                    transaction.complete(id);
                }

                @Override
                public void commit() {
                    transaction.commit();
                }
            };
        }
    }

    public static void addPaidSources(Object controller, List<MTEHatch> sources) {
        if (controller instanceof IAdditionalSteamSourceHolder holder) {
            for (MTEHatch hatch : holder.gtsr$getAdditionalSteamSources()) {
                if (localSteam(hatch) != null) sources.add(hatch);
            }
        }
    }

    private static boolean supportedTier(MTEHatch hatch) {
        return hatch.mTier == 0 || hatch.mTier == 1;
    }

    public static boolean acceptsSteam(Fluid fluid) {
        return fluid != null && (fluid == FluidRegistry.getFluid("steam")
            || fluid == FluidRegistry.getFluid("ic2superheatedsteam"));
    }

    /** The native GTNL hatch owns and pays for this tank; this view never reads the network. */
    public static FluidStack localSteam(MTEHatch hatch) {
        if (!hatch.isValid()) return null;
        FluidStack fluid = hatch.getDrainableStack();
        return fluid != null && acceptsSteam(fluid.getFluid()) ? fluid : null;
    }

    public static boolean add(Object controller, IGregTechTileEntity tile, int casing) {
        if (!GTNLMixinSelection.pipelessEnabled()) return false;
        if (!(controller instanceof IAdditionalSteamSourceHolder holder) || tile == null) return false;
        if (!(tile.getMetaTileEntity() instanceof MTEHatch hatch) || !isSupplyPort(hatch)) return false;
        hatch.updateTexture(casing);
        if (!holder.gtsr$getAdditionalSteamSources()
            .contains(hatch))
            holder.gtsr$getAdditionalSteamSources()
                .add(hatch);
        return true;
    }

    public static boolean matches(IMetaTileEntity tile, List<? extends Class<? extends IMetaTileEntity>> classes) {
        if (!GTNLMixinSelection.pipelessEnabled()) return classes.stream()
            .anyMatch(type -> type.isInstance(tile));
        if (hatchClass().isInstance(tile) && !isSupplyPort(tile)) return false;
        return classes.stream()
            .anyMatch(type -> type.isInstance(tile));
    }

    public static int count(Object controller) {
        if (!GTNLMixinSelection.pipelessEnabled()) return 0;
        return controller instanceof IAdditionalSteamSourceHolder holder ? holder.gtsr$getAdditionalSteamSources()
            .size() : 0;
    }

    public static List<FluidStack> getStored(Object controller) {
        if (!GTNLMixinSelection.pipelessEnabled()) return java.util.Collections.emptyList();
        List<FluidStack> result = new ArrayList<>();
        if (controller instanceof IAdditionalSteamSourceHolder holder) {
            for (MTEHatch hatch : holder.gtsr$getAdditionalSteamSources()) {
                if (!hatch.isValid()) continue;
                FluidStack stack = hatch.drain(Integer.MAX_VALUE, false);
                if (stack != null && stack.amount > 0 && acceptsSteam(stack.getFluid())) result.add(stack.copy());
            }
        }
        return result;
    }

    public static long available(Object controller, FluidStack request) {
        return drain(controller, request, Long.MAX_VALUE, true);
    }

    public static long drain(Object controller, FluidStack request, long amount, boolean simulate) {
        if (!GTNLMixinSelection.pipelessEnabled()) return 0;
        if (!(controller instanceof IAdditionalSteamSourceHolder holder) || request == null
            || !acceptsSteam(request.getFluid()) || amount <= 0) return 0;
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
