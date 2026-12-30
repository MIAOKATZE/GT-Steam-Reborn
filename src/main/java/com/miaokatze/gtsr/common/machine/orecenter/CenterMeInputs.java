// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;
import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.LongFluidSource;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalInputME;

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
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.util.GTUtility.FluidId;
import gregtech.api.util.GTUtility.ItemId;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;
import gregtech.common.tileentities.machines.MTEHatchInputME;

/** Center stocking views. Native recipe windows are confined to the synchronous payment call. */
public final class CenterMeInputs {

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

    public static final class ItemSources {

        public final List<ItemSource> result = new ArrayList<>();
        private final Map<Object, Map<ItemId, ItemSource>> networks = new IdentityHashMap<>();

        public void add(MTEHatchInputBus candidate) {
            if (candidate == null || candidate.getClass() != MTEHatchInputBusME.class) return;
            MTEHatchInputBusME bus = (MTEHatchInputBusME) candidate;
            if (!bus.isValid() || !bus.isAllowedToWork()
                || !bus.getProxy()
                    .isActive())
                return;
            try {
                var proxy = bus.getProxy();
                IMEMonitor<IAEItemStack> network = proxy.getStorage()
                    .getItemInventory();
                IGregTechTileEntity owner = bus.getBaseMetaTileEntity();
                if (!(owner instanceof IActionHost host)) return;
                MachineSource actionSource = new MachineSource(host);
                Map<ItemId, ItemSource> types = networks.get(network);
                if (types == null) {
                    types = new LinkedHashMap<>();
                    networks.put(network, types);
                }
                int configured = 0;
                ItemSource only = null;
                for (int index = 0; index < MTEHatchInputBusME.SLOT_COUNT; index++) {
                    ItemStack config = bus.getSlotConfig(index);
                    if (config == null) continue;
                    configured++;
                    // GT returns a private copy. Keep it for identity checks and create a template only for accepted
                    // slots.
                    config.stackSize = 1;
                    ItemId identity = ItemId.createNoCopy(config);
                    if (!types.containsKey(identity)) {
                        ItemSource source = new ItemSource(bus, index, network, config, owner, actionSource);
                        types.put(identity, source);
                        result.add(source);
                        only = source;
                    }
                }
                if (configured == 1 && only != null) only.singleFilter = true;
            } catch (GridAccessException unavailable) {
                // An offline native stocking bus offers no input evidence.
            }
        }
    }

    static boolean supportsFluid(MTEHatchInput hatch) {
        return hatch.getClass() == MTEHatchInputME.class || hatch.getClass() == MTEHatchCriticalInputME.class;
    }

    static List<FluidSource> fluids(List<MTEHatchInput> hatches) {
        FluidSources collector = new FluidSources();
        for (MTEHatchInput port : hatches) collector.add(port);
        return collector.result;
    }

    static final class FluidSources {

        final List<FluidSource> result = new ArrayList<>();
        private final Map<Object, Map<FluidId, FluidSource>> networks = new IdentityHashMap<>();

        void add(MTEHatchInput candidate) {
            if (candidate == null || !supportsFluid(candidate)) return;
            MTEHatchInputME hatch = (MTEHatchInputME) candidate;
            if (!hatch.isValid() || !hatch.isAllowedToWork()
                || !hatch.getProxy()
                    .isActive())
                return;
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
                    FluidId identity = FluidId.create(config);
                    if (!types.containsKey(identity)) {
                        LongFluidSource longSource = hatch instanceof MTEHatchCriticalInputME critical
                            ? critical.getLongInputSource(index)
                            : null;
                        if (hatch instanceof MTEHatchCriticalInputME && longSource == null) continue;
                        FluidSource source = new FluidSource(hatch, index, network, config, longSource);
                        types.put(identity, source);
                        result.add(source);
                    }
                }
            } catch (GridAccessException unavailable) {
                // An offline native stocking hatch offers no input evidence.
            }
        }
    }

    public static final class ItemSource {

        final MTEHatchInputBusME bus;
        final int index;
        final IMEMonitor<IAEItemStack> network;
        private final ItemStack identity;
        private final IGregTechTileEntity owner;
        private final MachineSource actionSource;
        private final IAEItemStack requestTemplate;
        private boolean singleFilter;

        ItemSource(MTEHatchInputBusME bus, int index, IMEMonitor<IAEItemStack> network, ItemStack identity,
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

        boolean hasAnyStock() {
            IAEItemStack available = simulate(1);
            return available != null && available.getStackSize() > 0L;
        }

        public ItemStack get() {
            if (canUseNativeSlot()) {
                ItemStack stock = nativeStock();
                return stock == null ? null : stock.copy();
            }
            IAEItemStack available = simulate(Integer.MAX_VALUE);
            return available == null || available.getStackSize() <= 0 ? null : available.getItemStack();
        }

        boolean has(ItemStack expected, int amount) {
            if (expected == null || amount <= 0) return false;
            if (canUseNativeSlot()) {
                ItemStack stock = nativeStock();
                return sameItem(stock, expected) && stock.stackSize >= amount;
            }
            IAEItemStack available = simulate(amount);
            return available != null && available.getStackSize() >= amount && available.isSameType(expected);
        }

        private IAEItemStack simulate(int amount) {
            try {
                if (liveGrid() == null) return null;
                return network.extractItems(
                    requestTemplate.copy()
                        .setStackSize(amount),
                    Actionable.SIMULATE,
                    actionSource);
            } catch (GridAccessException unavailable) {
                return null;
            }
        }

        private boolean canUseNativeSlot() {
            if (!singleFilter) return false;
            for (int slot = 0; slot < MTEHatchInputBusME.SLOT_COUNT; slot++) {
                if (slot != index && bus.getSlotConfig(slot) != null) return false;
            }
            return true;
        }

        private ItemStack nativeStock() {
            try {
                if (liveGrid() == null) return null;
                bus.updateInformationSlot(index);
                ItemStack stock = bus.getFirstValidStack();
                return sameItem(stock, identity) ? stock : null;
            } catch (GridAccessException unavailable) {
                return null;
            }
        }

        public int take(int amount, MTEMultiBlockBase host) {
            if (amount <= 0 || !canUseNativeSlot()) return takeDirect(amount);
            // The public result cannot report which of several shadow deductions reached ME. With one filter,
            // the only raw write in the window is the one whose amount the native bus checks before returning.
            try {
                if (liveGrid() == null) return 0;
            } catch (GridAccessException unavailable) {
                return 0;
            }
            boolean requested = false;
            boolean success;
            try {
                // The native window refreshes its configured slot before exposing the stock.
                bus.startRecipeProcessing();
                ItemStack stock = bus.getStackInSlot(index);
                if (sameItem(stock, identity) && stock.stackSize >= amount && exactLiveSlot(stock)) {
                    stock.stackSize -= amount;
                    requested = true;
                }
            } finally {
                var result = bus.endRecipeProcessing(host);
                success = result != null && result.wasSuccessful();
            }
            // An unsuccessful native result does not distinguish zero payment from a partial actual debit.
            return requested ? (success ? amount : -1) : 0;
        }

        private boolean exactLiveSlot(ItemStack stock) {
            try {
                return liveGrid() != null && bus.getStackInSlot(index) == stock && canUseNativeSlot();
            } catch (GridAccessException unavailable) {
                return false;
            }
        }

        int takeDirect(int amount) {
            if (amount <= 0) return 0;
            try {
                IGrid grid = liveGrid();
                if (grid == null) return 0;
                IEnergyGrid energy = grid.getCache(IEnergyGrid.class);
                if (energy == null) return 0;
                IAEItemStack taken = Platform.poweredExtraction(
                    energy,
                    network,
                    requestTemplate.copy()
                        .setStackSize(amount),
                    actionSource);
                return taken == null ? 0 : (int) Math.min(Integer.MAX_VALUE, Math.max(0, taken.getStackSize()));
            } catch (GridAccessException unavailable) {
                return 0;
            }
        }
    }

    private static boolean sameItem(ItemStack a, ItemStack b) {
        return a != null && b != null && a.isItemEqual(b) && ItemStack.areItemStackTagsEqual(a, b);
    }

    static final class FluidSource {

        final MTEHatchInputME hatch;
        final int index;
        final IMEMonitor<IAEFluidStack> network;
        final FluidStack prototype;
        private final FluidStack identity;
        private final IGregTechTileEntity owner;
        private final List<MTEHatch> source;
        private final LongFluidSource longSource;

        FluidSource(MTEHatchInputME hatch, int index, IMEMonitor<IAEFluidStack> network, FluidStack config,
            LongFluidSource longSource) {
            this.hatch = hatch;
            this.index = index;
            this.network = network;
            prototype = config.copy();
            prototype.amount = 1;
            identity = prototype.copy();
            owner = hatch.getBaseMetaTileEntity();
            source = Collections.singletonList(hatch);
            this.longSource = longSource;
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

        boolean hasAnyStock() {
            if (!valid()) return false;
            if (longSource != null) return longSource.available() > 0L;
            return drain(1, false) > 0;
        }

        long amount(long cap) {
            if (cap <= 0 || !valid()) return 0;
            if (longSource != null) return Math.min(cap, longSource.available());
            int nativeAmount = drain((int) Math.min(cap, Integer.MAX_VALUE), false);
            return cap <= Integer.MAX_VALUE || nativeAmount < Integer.MAX_VALUE ? nativeAmount
                : GTSRHatchFluidAccess.probeFluidAmountAcross(source, identity, cap);
        }

        long amount(Fluid fluid, FluidStack exact, long cap) {
            if (identity.getFluid() != fluid || exact != null && !identity.isFluidEqual(exact)) return 0;
            return amount(cap);
        }

        long take(long amount) {
            if (amount <= 0 || !valid()) return 0;
            if (longSource != null) return longSource.extract(amount, true);
            return amount <= Integer.MAX_VALUE ? drain((int) amount, true)
                : GTSRHatchFluidAccess.depleteFluidAcross(source, identity, amount);
        }

        private int drain(int amount, boolean commit) {
            FluidStack taken = hatch.drain(ForgeDirection.UNKNOWN, new FluidStack(identity, amount), commit);
            return taken != null && taken.isFluidEqual(identity) ? Math.min(amount, Math.max(taken.amount, 0)) : 0;
        }
    }
}
