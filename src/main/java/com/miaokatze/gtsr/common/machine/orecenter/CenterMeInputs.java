// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.MachineSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.me.GridAccessException;
import appeng.me.helpers.AENetworkProxy;
import appeng.util.Platform;
import appeng.util.item.AEItemStack;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.util.GTUtility.FluidId;
import gregtech.api.util.GTUtility.ItemId;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;
import gregtech.common.tileentities.machines.MTEHatchInputME;

/** Center-only native stocking views. No recipe window, fake stack or native transaction is retained. */
final class CenterMeInputs {

    private CenterMeInputs() {}

    static void warmUp(ItemStack sample) {
        AEItemStack.create(sample)
            .copy();
        try {
            ClassLoader loader = CenterMeInputs.class.getClassLoader();
            Class.forName(ItemSource.class.getName(), true, loader);
            Class.forName(FluidSource.class.getName(), true, loader);
        } catch (ClassNotFoundException impossible) {
            throw new IllegalStateException("Missing native ME view types", impossible);
        }
    }

    static List<ItemSource> items(List<MTEHatchInputBus> buses) {
        List<ItemSource> result = new ArrayList<>();
        Map<Object, Map<ItemId, ItemSource>> networks = new IdentityHashMap<>();
        for (MTEHatchInputBus candidate : buses) {
            if (candidate == null || candidate.getClass() != MTEHatchInputBusME.class) continue;
            MTEHatchInputBusME bus = (MTEHatchInputBusME) candidate;
            if (!bus.isValid() || !bus.isAllowedToWork()
                || !bus.getProxy()
                    .isActive())
                continue;
            try {
                var proxy = bus.getProxy();
                IMEMonitor<IAEItemStack> network = proxy
                    .getStorage()
                    .getItemInventory();
                IGregTechTileEntity owner = bus.getBaseMetaTileEntity();
                if (!(owner instanceof IActionHost host)) continue;
                MachineSource actionSource = new MachineSource(host);
                Map<ItemId, ItemSource> types = networks.get(network);
                if (types == null) {
                    types = new LinkedHashMap<>();
                    networks.put(network, types);
                }
                for (int index = 0; index < MTEHatchInputBusME.SLOT_COUNT; index++) {
                    ItemStack config = bus.getSlotConfig(index);
                    if (config == null) continue;
                    // GT returns a private copy. Keep it for identity checks and create a template only for accepted slots.
                    config.stackSize = 1;
                    ItemId identity = ItemId.createNoCopy(config);
                    if (!types.containsKey(identity)) {
                        ItemSource source = new ItemSource(bus, index, network, config, owner, actionSource);
                        types.put(identity, source);
                        result.add(source);
                    }
                }
            } catch (GridAccessException unavailable) {
                // An offline native stocking bus offers no input evidence.
            }
        }
        return result;
    }

    static List<FluidSource> fluids(List<MTEHatchInput> hatches) {
        List<FluidSource> result = new ArrayList<>();
        Map<Object, Map<FluidId, FluidSource>> networks = new IdentityHashMap<>();
        for (MTEHatchInput candidate : hatches) {
            if (candidate == null || candidate.getClass() != MTEHatchInputME.class) continue;
            MTEHatchInputME hatch = (MTEHatchInputME) candidate;
            if (!hatch.isValid() || !hatch.isAllowedToWork()
                || !hatch.getProxy()
                    .isActive())
                continue;
            try {
                IMEMonitor<IAEFluidStack> network = hatch.getProxy()
                    .getStorage()
                    .getFluidInventory();
                Map<FluidId, FluidSource> types = networks.get(network);
                if (types == null) {
                    types = new LinkedHashMap<>();
                    networks.put(network, types);
                }
                for (int index = 0; index < MTEHatchInputME.SLOT_COUNT; index++) {
                    FluidStack config = hatch.getSlotConfig(index);
                    if (config == null) continue;
                    FluidSource source = new FluidSource(hatch, index, network, config);
                    FluidId identity = FluidId.create(source.identity);
                    if (!types.containsKey(identity)) {
                        types.put(identity, source);
                        result.add(source);
                    }
                }
            } catch (GridAccessException unavailable) {
                // An offline native stocking hatch offers no input evidence.
            }
        }
        return result;
    }

    static final class ItemSource {

        final MTEHatchInputBusME bus;
        final int index;
        final IMEMonitor<IAEItemStack> network;
        private final ItemStack identity;
        private final IGregTechTileEntity owner;
        private final MachineSource actionSource;
        private final IAEItemStack requestTemplate;

        private ItemSource(MTEHatchInputBusME bus, int index, IMEMonitor<IAEItemStack> network, ItemStack identity,
            IGregTechTileEntity owner, MachineSource actionSource) {
            this.bus = bus;
            this.index = index;
            this.network = network;
            this.identity = identity;
            // Same immutable-definition sharing as native MTEHatchInputBusME.Slot.createAEStack.
            requestTemplate = AEItemStack.create(identity);
            this.owner = owner;
            this.actionSource = actionSource;
        }

        private IGrid liveGrid() throws GridAccessException {
            if (bus.getBaseMetaTileEntity() != owner || owner.getMetaTileEntity() != bus
                || !bus.isValid()
                || !owner.isAllowedToWork()
                || !bus.isAllowedToWork()) return null;
            // GT can return cached activity inside a native recipe window. Keep the explicit live check.
            AENetworkProxy proxy = bus.getProxy();
            if (!proxy.isActive()) return null;
            ItemStack current = bus.getSlotConfig(index);
            if (current == null || !identity.isItemEqual(current)
                || !ItemStack.areItemStackTagsEqual(identity, current)) return null;
            IGrid grid = proxy.getGrid();
            IStorageGrid storage = grid.getCache(IStorageGrid.class);
            return storage != null && storage.getItemInventory() == network ? grid : null;
        }

        ItemStack get() {
            IAEItemStack available = simulate(Integer.MAX_VALUE);
            return available == null || available.getStackSize() <= 0 ? null : available.getItemStack();
        }

        boolean has(ItemStack expected, int amount) {
            if (expected == null || amount <= 0) return false;
            IAEItemStack available = simulate(amount);
            return available != null && available.getStackSize() >= amount && available.isSameType(expected);
        }

        private IAEItemStack simulate(int amount) {
            try {
                if (liveGrid() == null) return null;
                return network.extractItems(requestTemplate.copy().setStackSize(amount), Actionable.SIMULATE, actionSource);
            } catch (GridAccessException unavailable) {
                return null;
            }
        }

        int take(int amount) {
            if (amount <= 0) return 0;
            try {
                IGrid grid = liveGrid();
                if (grid == null) return 0;
                IEnergyGrid energy = grid.getCache(IEnergyGrid.class);
                if (energy == null) return 0;
                IAEItemStack taken = Platform.poweredExtraction(
                    energy,
                    network,
                    requestTemplate.copy().setStackSize(amount),
                    actionSource);
                return taken == null ? 0 : (int) Math.min(Integer.MAX_VALUE, Math.max(0, taken.getStackSize()));
            } catch (GridAccessException unavailable) {
                return 0;
            }
        }
    }

    static final class FluidSource {

        final MTEHatchInputME hatch;
        final int index;
        final IMEMonitor<IAEFluidStack> network;
        final FluidStack prototype;
        private final FluidStack identity;
        private final IGregTechTileEntity owner;
        private final List<MTEHatch> source;

        private FluidSource(MTEHatchInputME hatch, int index, IMEMonitor<IAEFluidStack> network, FluidStack config) {
            this.hatch = hatch;
            this.index = index;
            this.network = network;
            prototype = config.copy();
            prototype.amount = 1;
            identity = prototype.copy();
            owner = hatch.getBaseMetaTileEntity();
            source = Collections.singletonList(hatch);
        }

        boolean valid() {
            if (hatch.getBaseMetaTileEntity() != owner || owner.getMetaTileEntity() != hatch
                || !hatch.isValid()
                || !owner.isAllowedToWork()
                || !hatch.isAllowedToWork()
                || !hatch.getProxy()
                    .isActive())
                return false;
            FluidStack current = hatch.getSlotConfig(index);
            if (current == null || !identity.isFluidEqual(current)) return false;
            try {
                return hatch.getProxy()
                    .getStorage()
                    .getFluidInventory() == network;
            } catch (GridAccessException unavailable) {
                return false;
            }
        }

        long amount(long cap) {
            return cap <= 0 || !valid() ? 0 : GTSRHatchFluidAccess.probeFluidAmountAcross(source, identity, cap);
        }

        long amount(Fluid fluid, FluidStack exact, long cap) {
            if (identity.getFluid() != fluid || exact != null && !identity.isFluidEqual(exact)) return 0;
            return amount(cap);
        }

        long take(long amount) {
            return amount <= 0 || !valid() ? 0 : GTSRHatchFluidAccess.depleteFluidAcross(source, identity, amount);
        }
    }
}
