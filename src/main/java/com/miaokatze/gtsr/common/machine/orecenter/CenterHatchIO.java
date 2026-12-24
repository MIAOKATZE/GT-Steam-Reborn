// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.MachineSource;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.me.GridAccessException;
import appeng.me.helpers.AENetworkProxy;
import appeng.util.Platform;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchInputBusCompressed;
import gregtech.api.metatileentity.implementations.MTEHatchInputBusDebug;
import gregtech.api.metatileentity.implementations.MTEHatchInputDebug;
import gregtech.api.metatileentity.implementations.MTEHatchMultiInput;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.util.GTUtility.FluidId;
import gregtech.api.util.GTUtility.ItemId;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gregtech.common.tileentities.machines.IDualInputInventory;
import gregtech.common.tileentities.machines.IRecipeProcessingAwareHatch;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputME;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputSlave;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;

/**
 * MC/GT hatch IO adapter for single-tick admission snapshots, recipe-processing-aware windows,
 * and two-phase atomic debit construction.
 */
public final class CenterHatchIO {

    private static final ItemStack[] EMPTY_ITEMS = new ItemStack[0];
    private static final FluidStack[] EMPTY_FLUIDS = new FluidStack[0];
    private static final long ME_FLUID_SNAPSHOT_LIMIT = (long) Integer.MAX_VALUE * CenterPlanner.MAX_OUTPUTS;

    private CenterHatchIO() {}

    /**
     * Zero-allocation fast pre-check before opening a single-tick admission: respects ME input buses
     * (both live ME stock and physical manual/circuit slots), {@link IDualInputHatch} /
     * {@link IRecipeProcessingAwareHatch} hatches, physical item buses, and fluid input hatches.
     */
    static boolean canSkipEmptyAdmission(List<MTEHatchInputBus> inputBusses, List<MTEHatchInput> inputHatches,
        List<IDualInputHatch> dualInputHatches, CenterMeInputs.ItemSources meItemSources,
        CenterMeInputs.FluidSources meFluidSources) {
        boolean hasMeInputBus = false;
        if (meItemSources != null && !meItemSources.result.isEmpty()) {
            for (int i = 0, n = meItemSources.result.size(); i < n; i++) {
                if (meItemSources.result.get(i)
                    .hasAnyStock()) {
                    hasMeInputBus = true;
                    break;
                }
            }
        }
        boolean hasDualOrAwareHatch = false;
        boolean hasPhysicalItem = false;

        if (!hasMeInputBus && dualInputHatches != null && !dualInputHatches.isEmpty()) {
            Set<IDualInputHatch> seenDuals = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<IGregTechTileEntity> seenDualTiles = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int i = 0, n = dualInputHatches.size(); i < n; i++) {
                IDualInputHatch resolved = resolveDualOwner(dualInputHatches.get(i));
                if (!markDualOwnerSeen(resolved, seenDuals, seenDualTiles)) continue;
                Iterator<? extends IDualInputInventory> it = resolved.inventories();
                while (it != null && it.hasNext()) {
                    IDualInputInventory inv = it.next();
                    if (inv == null) continue;
                    ItemStack[] items = inv.getItemInputs();
                    if (items != null) {
                        for (int s = 0; s < items.length; s++) {
                            ItemStack item = items[s];
                            if (item != null && item.stackSize > 0 && !isVirtualCircuitStack(item)) {
                                hasDualOrAwareHatch = true;
                                break;
                            }
                        }
                    }
                    if (hasDualOrAwareHatch) break;
                    if (resolved.supportsFluids()) {
                        FluidStack[] fluids = inv.getFluidInputs();
                        if (fluids != null) {
                            for (int s = 0; s < fluids.length; s++) {
                                FluidStack fluid = fluids[s];
                                if (fluid != null && fluid.amount > 0) {
                                    hasDualOrAwareHatch = true;
                                    break;
                                }
                            }
                        }
                    }
                    if (hasDualOrAwareHatch) break;
                }
                if (hasDualOrAwareHatch) break;
            }
        }

        if (inputBusses != null && !hasMeInputBus && !hasDualOrAwareHatch) {
            for (int i = 0, n = inputBusses.size(); i < n; i++) {
                MTEHatchInputBus bus = inputBusses.get(i);
                if (bus == null || !bus.isValid()) continue;
                if (bus.getClass() == MTEHatchInputBusME.class) {
                    MTEHatchInputBusME meBus = (MTEHatchInputBusME) bus;
                    IGregTechTileEntity tile = meBus.getBaseMetaTileEntity();
                    if (tile != null) {
                        ItemStack manual = tile.getStackInSlot(meBus.getManualSlot());
                        if (manual != null && manual.stackSize > 0 && !isVirtualCircuitStack(manual)) {
                            hasPhysicalItem = true;
                            break;
                        }
                        ItemStack circuit = tile.getStackInSlot(meBus.getCircuitSlot());
                        if (circuit != null && circuit.stackSize > 0 && !isVirtualCircuitStack(circuit)) {
                            hasPhysicalItem = true;
                            break;
                        }
                    }
                    continue;
                }
                if (bus instanceof IRecipeProcessingAwareHatch) {
                    hasDualOrAwareHatch = true;
                    break;
                }
                if (bus instanceof MTEHatchInputBusCompressed packed) {
                    var inv = packed.getAEInventory();
                    for (int s = 0, slots = inv.getSlots(); s < slots; s++) {
                        var stock = inv.getAEStackInSlot(s);
                        if (stock != null && stock.getStackSize() > 0) {
                            hasPhysicalItem = true;
                            break;
                        }
                    }
                } else {
                    IGregTechTileEntity tile = bus.getBaseMetaTileEntity();
                    if (tile != null) {
                        for (int s = 0, slots = tile.getSizeInventory(); s < slots; s++) {
                            if (!isSupplySlot(bus, s)) continue;
                            ItemStack stack = tile.getStackInSlot(s);
                            if (stack != null && stack.stackSize > 0 && !isVirtualCircuitStack(stack)) {
                                hasPhysicalItem = true;
                                break;
                            }
                        }
                    }
                }
                if (hasPhysicalItem) break;
            }
        }

        boolean hasInputFluid = false;
        if (!hasMeInputBus && !hasDualOrAwareHatch
            && !hasPhysicalItem
            && meFluidSources != null
            && !meFluidSources.result.isEmpty()) {
            for (int i = 0, n = meFluidSources.result.size(); i < n; i++) {
                if (meFluidSources.result.get(i)
                    .hasAnyStock()) {
                    hasInputFluid = true;
                    break;
                }
            }
        }
        if (!hasMeInputBus && !hasDualOrAwareHatch && !hasPhysicalItem && !hasInputFluid && inputHatches != null) {
            for (int i = 0, n = inputHatches.size(); i < n; i++) {
                MTEHatchInput hatch = inputHatches.get(i);
                if (hatch == null || !hatch.isValid()) continue;
                if (CenterMeInputs.supportsFluid(hatch)) {
                    continue;
                }
                if (hatch instanceof IRecipeProcessingAwareHatch) {
                    hasDualOrAwareHatch = true;
                    break;
                }
                if (hatch instanceof MTEHatchMultiInput || hatch instanceof MTEHatchInputDebug) {
                    FluidStack[] stored = multiFluids(hatch);
                    if (stored != null) {
                        for (int s = 0; s < stored.length; s++) {
                            FluidStack f = stored[s];
                            if (f != null && (hatch instanceof MTEHatchInputDebug || f.amount > 0)) {
                                hasInputFluid = true;
                                break;
                            }
                        }
                    }
                } else {
                    FluidStack f = hatch.getFluid();
                    if (f != null && f.amount > 0) {
                        hasInputFluid = true;
                    }
                }
                if (hasInputFluid) break;
            }
        }

        return CenterPhase2Logic
            .shouldSkipEmptyAdmission(hasMeInputBus, hasDualOrAwareHatch, hasPhysicalItem, true, hasInputFluid);
    }

    enum CloseStatus {
        OK,
        REJECTED,
        THREW_UNKNOWN,
        NULL_UNKNOWN
    }

    static final class CloseEntry {

        final IRecipeProcessingAwareHatch hatch;
        final CloseStatus status;
        final String detail;

        CloseEntry(IRecipeProcessingAwareHatch hatch, CloseStatus status, String detail) {
            this.hatch = hatch;
            this.status = status;
            this.detail = detail == null ? "" : detail;
        }
    }

    static final class CloseReceipt {

        final List<CloseEntry> entries;
        final boolean allOk;
        final boolean anyRejected;
        final boolean anyUnknown;

        CloseReceipt(List<CloseEntry> entries, boolean allOk, boolean anyRejected, boolean anyUnknown) {
            this.entries = entries == null ? Collections.emptyList() : Collections.unmodifiableList(entries);
            this.allOk = allOk;
            this.anyRejected = anyRejected;
            this.anyUnknown = anyUnknown;
        }

        static CloseReceipt empty() {
            return new CloseReceipt(Collections.emptyList(), true, false, false);
        }
    }

    static final class WindowSession {

        final List<IRecipeProcessingAwareHatch> opened;
        final boolean openSucceeded;
        final int failedOpenIndex;
        final CloseReceipt openRollbackReceipt;

        WindowSession(List<IRecipeProcessingAwareHatch> opened, boolean openSucceeded, int failedOpenIndex,
            CloseReceipt openRollbackReceipt) {
            this.opened = opened == null ? Collections.emptyList() : opened;
            this.openSucceeded = openSucceeded;
            this.failedOpenIndex = failedOpenIndex;
            this.openRollbackReceipt = openRollbackReceipt;
        }
    }

    /**
     * Opens the native recipe-processing window for all non-direct-ME {@link IRecipeProcessingAwareHatch}
     * ports. Deduplicates strictly by identity on objects that actually implement {@link IRecipeProcessingAwareHatch}.
     * If opening the k-th hatch throws, reverse-closes only the already-opened prefix [k-1..0] and records k as
     * unknown.
     */
    static WindowSession startAwareHatchWindowSession(List<MTEHatchInputBus> inputBusses,
        List<MTEHatchInput> inputHatches, List<IDualInputHatch> dualInputHatches, MTEMineralIntegrationCenter host) {
        List<IRecipeProcessingAwareHatch> candidates = new ArrayList<>();
        Set<IRecipeProcessingAwareHatch> seen = Collections.newSetFromMap(new IdentityHashMap<>());

        if (inputBusses != null) {
            for (int i = 0, n = inputBusses.size(); i < n; i++) {
                MTEHatchInputBus bus = inputBusses.get(i);
                if (bus == null || !bus.isValid()) continue;
                if (CenterPhase2Logic.usesDirectMePath(bus.getClass() == MTEHatchInputBusME.class)) continue;
                if (bus instanceof IRecipeProcessingAwareHatch aware && seen.add(aware)) {
                    candidates.add(aware);
                }
            }
        }

        if (inputHatches != null) {
            for (int i = 0, n = inputHatches.size(); i < n; i++) {
                MTEHatchInput hatch = inputHatches.get(i);
                if (hatch == null || !hatch.isValid()) continue;
                if (CenterPhase2Logic.usesDirectMePath(CenterMeInputs.supportsFluid(hatch))) continue;
                if (hatch instanceof IRecipeProcessingAwareHatch aware && seen.add(aware)) {
                    candidates.add(aware);
                }
            }
        }

        if (dualInputHatches != null) {
            for (int i = 0, n = dualInputHatches.size(); i < n; i++) {
                IDualInputHatch dual = dualInputHatches.get(i);
                if (resolveDualOwner(dual) == null) continue;
                if (dual instanceof IRecipeProcessingAwareHatch aware && seen.add(aware)) {
                    candidates.add(aware);
                }
            }
        }

        List<IRecipeProcessingAwareHatch> active = new ArrayList<>(candidates.size());
        for (int i = 0, n = candidates.size(); i < n; i++) {
            IRecipeProcessingAwareHatch aware = candidates.get(i);
            try {
                aware.startRecipeProcessing();
                active.add(aware);
            } catch (RuntimeException failure) {
                CloseReceipt rollbackReceipt = endAwareHatchWindowWithReceipt(active, host);
                return new WindowSession(active, false, i, rollbackReceipt);
            }
        }
        return new WindowSession(active, true, -1, null);
    }

    /**
     * Closes the active recipe-processing window in reverse order, separating call results from
     * effective receipts per hatch: {@link CloseStatus#OK}, {@link CloseStatus#REJECTED},
     * {@link CloseStatus#THREW_UNKNOWN}, and {@link CloseStatus#NULL_UNKNOWN}.
     */
    static CloseReceipt endAwareHatchWindowWithReceipt(List<IRecipeProcessingAwareHatch> active,
        MTEMineralIntegrationCenter host) {
        if (active == null || active.isEmpty()) return CloseReceipt.empty();
        List<CloseEntry> entries = new ArrayList<>(active.size());
        boolean allOk = true;
        boolean anyRejected = false;
        boolean anyUnknown = false;
        for (int i = active.size() - 1; i >= 0; i--) {
            IRecipeProcessingAwareHatch aware = active.get(i);
            if (aware == null) continue;
            try {
                CheckRecipeResult result = aware.endRecipeProcessing(host);
                if (result == null) {
                    allOk = false;
                    anyUnknown = true;
                    entries.add(new CloseEntry(aware, CloseStatus.NULL_UNKNOWN, "null CheckRecipeResult"));
                } else if (result.wasSuccessful()) {
                    entries.add(new CloseEntry(aware, CloseStatus.OK, ""));
                } else {
                    allOk = false;
                    anyRejected = true;
                    entries.add(new CloseEntry(aware, CloseStatus.REJECTED, String.valueOf(result.getID())));
                }
            } catch (RuntimeException failure) {
                allOk = false;
                anyUnknown = true;
                entries.add(
                    new CloseEntry(
                        aware,
                        CloseStatus.THREW_UNKNOWN,
                        failure.getClass()
                            .getSimpleName()));
            }
        }
        return new CloseReceipt(entries, allOk, anyRejected, anyUnknown);
    }

    /**
     * Single-pass snapshot capture across physical, compressed, ME, and dual input hatches.
     * Filters virtual circuits and splits long-quantity fluid stocks using the bounded fragment budget.
     */
    static InputSnapshot captureSnapshot(List<MTEHatchInputBus> inputBusses, List<MTEHatchInput> inputHatches,
        List<IDualInputHatch> dualInputHatches, CenterMeInputs.ItemSources meItemSources,
        CenterMeInputs.FluidSources meFluidSources) {
        List<ItemStack> itemSnapshots = new ArrayList<>();
        Map<ItemId, List<ItemSlotStock>> itemStock = new HashMap<>();
        Map<ItemSlot, ItemStack> itemIdentity = new IdentityHashMap<>();

        List<FluidStack> fluidIdentities = new ArrayList<>();
        List<Long> fluidAmounts = new ArrayList<>();
        Map<FluidId, List<FluidSlotStock>> fluidStock = new HashMap<>();
        Map<FluidSlot, FluidStack> fluidIdentity = new IdentityHashMap<>();

        CenterMeInputs.ItemSources resolvedMeItems = meItemSources != null ? meItemSources
            : new CenterMeInputs.ItemSources();
        boolean populateMeItems = resolvedMeItems.result.isEmpty();

        if (inputBusses != null) {
            for (int i = 0, n = inputBusses.size(); i < n; i++) {
                MTEHatchInputBus bus = inputBusses.get(i);
                if (bus == null || !bus.isValid()) continue;
                if (CenterPhase2Logic.usesDirectMePath(bus.getClass() == MTEHatchInputBusME.class)) {
                    MTEHatchInputBusME input = (MTEHatchInputBusME) bus;
                    IGregTechTileEntity tile = input.getBaseMetaTileEntity();
                    if (tile != null) {
                        recordItemSlot(
                            new PhysicalItemSlot(tile, input.getManualSlot()),
                            itemSnapshots,
                            itemStock,
                            itemIdentity);
                        recordItemSlot(
                            new PhysicalItemSlot(tile, input.getCircuitSlot()),
                            itemSnapshots,
                            itemStock,
                            itemIdentity);
                    }
                    if (populateMeItems) {
                        resolvedMeItems.add(bus);
                    }
                    continue;
                }
                if (bus instanceof MTEHatchInputBusCompressed packed) {
                    int slots = packed.getAEInventory()
                        .getSlots();
                    for (int s = 0; s < slots; s++) {
                        recordItemSlot(new CompressedItemSlot(packed, s), itemSnapshots, itemStock, itemIdentity);
                    }
                } else {
                    IGregTechTileEntity tile = bus.getBaseMetaTileEntity();
                    if (tile == null) continue;
                    for (int s = 0, slots = tile.getSizeInventory(); s < slots; s++) {
                        if (!isSupplySlot(bus, s)) continue;
                        recordItemSlot(new PhysicalItemSlot(tile, s), itemSnapshots, itemStock, itemIdentity);
                    }
                }
            }
        }

        for (int i = 0, n = resolvedMeItems.result.size(); i < n; i++) {
            recordItemSlot(new MeItemSlot(resolvedMeItems.result.get(i)), itemSnapshots, itemStock, itemIdentity);
        }

        if (dualInputHatches != null) {
            Set<IDualInputHatch> seenDualOwners = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<IGregTechTileEntity> seenDualTiles = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<IDualInputInventory> seenDualInventories = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<ItemStack> seenDualItemRefs = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<FluidStack> seenDualFluidRefs = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int i = 0, n = dualInputHatches.size(); i < n; i++) {
                IDualInputHatch resolved = resolveDualOwner(dualInputHatches.get(i));
                if (!isValidDualHatch(resolved) || !markDualOwnerSeen(resolved, seenDualOwners, seenDualTiles))
                    continue;
                Iterator<? extends IDualInputInventory> it = resolved.inventories();
                while (it != null && it.hasNext()) {
                    IDualInputInventory inv = it.next();
                    if (inv == null || !seenDualInventories.add(inv)) continue;
                    ItemStack[] items = inv.getItemInputs();
                    if (items != null) {
                        for (int s = 0; s < items.length; s++) {
                            ItemStack item = items[s];
                            if (item != null && item.stackSize > 0
                                && !isVirtualCircuitStack(item)
                                && seenDualItemRefs.add(item)) {
                                recordItemSlot(
                                    new DualItemSlot(resolved, inv, item),
                                    itemSnapshots,
                                    itemStock,
                                    itemIdentity);
                            }
                        }
                    }
                    if (resolved.supportsFluids()) {
                        FluidStack[] fluidArr = inv.getFluidInputs();
                        if (fluidArr != null) {
                            for (int s = 0; s < fluidArr.length; s++) {
                                FluidStack fluid = fluidArr[s];
                                if (fluid != null && fluid.amount > 0 && seenDualFluidRefs.add(fluid)) {
                                    recordFluidSlot(
                                        new DualFluidSlot(resolved, inv, fluid),
                                        fluidIdentities,
                                        fluidAmounts,
                                        fluidStock,
                                        fluidIdentity);
                                }
                            }
                        }
                    }
                }
            }
        }

        CenterMeInputs.FluidSources resolvedMeFluids = meFluidSources != null ? meFluidSources
            : new CenterMeInputs.FluidSources();
        boolean populateMeFluids = resolvedMeFluids.result.isEmpty();

        if (inputHatches != null) {
            for (int i = 0, n = inputHatches.size(); i < n; i++) {
                MTEHatchInput hatch = inputHatches.get(i);
                if (hatch == null || !hatch.isValid()) continue;
                if (CenterMeInputs.supportsFluid(hatch)) {
                    if (populateMeFluids) {
                        resolvedMeFluids.add(hatch);
                    }
                    continue;
                }
                if (hatch instanceof MTEHatchMultiInput || hatch instanceof MTEHatchInputDebug) {
                    FluidStack[] stored = multiFluids(hatch);
                    if (stored != null) {
                        for (int s = 0; s < stored.length; s++) {
                            if (stored[s] != null && (hatch instanceof MTEHatchInputDebug || stored[s].amount > 0)) {
                                recordFluidSlot(
                                    new MultiFluidSlot(hatch, s),
                                    fluidIdentities,
                                    fluidAmounts,
                                    fluidStock,
                                    fluidIdentity);
                            }
                        }
                    }
                } else {
                    recordFluidSlot(
                        new PhysicalFluidSlot(hatch),
                        fluidIdentities,
                        fluidAmounts,
                        fluidStock,
                        fluidIdentity);
                }
            }
        }

        for (int i = 0, n = resolvedMeFluids.result.size(); i < n; i++) {
            recordFluidSlot(
                new MeFluidSlot(resolvedMeFluids.result.get(i)),
                fluidIdentities,
                fluidAmounts,
                fluidStock,
                fluidIdentity);
        }

        ItemStack[] itemArray = itemSnapshots.isEmpty() ? EMPTY_ITEMS : itemSnapshots.toArray(new ItemStack[0]);
        FluidStack[] fluidArray = fluidIdentities.isEmpty() ? EMPTY_FLUIDS
            : splitFluidSnapshot(
                fluidIdentities,
                fluidAmounts,
                Math.max(CenterPlanner.MAX_OUTPUTS, fluidIdentities.size()));

        return new InputSnapshot(itemArray, fluidArray, itemStock, itemIdentity, fluidStock, fluidIdentity);
    }

    private static void recordItemSlot(ItemSlot slot, List<ItemStack> itemSnapshots,
        Map<ItemId, List<ItemSlotStock>> itemStock, Map<ItemSlot, ItemStack> itemIdentity) {
        ItemStack item = slot.get();
        if (item == null || item.stackSize <= 0 || isVirtualCircuitStack(item)) return;
        ItemStack snapshot = item.copy();
        itemSnapshots.add(snapshot);
        ItemId key = CenterPlanner.itemKey(snapshot);
        List<ItemSlotStock> group = itemStock.get(key);
        if (group == null) {
            group = new ArrayList<>();
            itemStock.put(key, group);
        }
        group.add(new ItemSlotStock(slot, item.stackSize));
        itemIdentity.put(slot, snapshot);
    }

    private static void recordFluidSlot(FluidSlot slot, List<FluidStack> fluidIdentities, List<Long> fluidAmounts,
        Map<FluidId, List<FluidSlotStock>> fluidStock, Map<FluidSlot, FluidStack> fluidIdentity) {
        FluidSlotStock reading = slot.snapshot();
        if (reading == null || reading.amount <= 0L) return;
        FluidStack snapshot = reading.identity;
        fluidIdentities.add(snapshot);
        fluidAmounts.add(reading.amount);
        FluidId key = FluidId.create(snapshot);
        List<FluidSlotStock> group = fluidStock.get(key);
        if (group == null) {
            group = new ArrayList<>();
            fluidStock.put(key, group);
        }
        group.add(reading);
        fluidIdentity.put(slot, snapshot);
    }

    private static FluidStack[] splitFluidSnapshot(List<FluidStack> identities, List<Long> amounts, int budget) {
        int count = identities.size();
        List<FluidStack> result = new ArrayList<>(count);
        long[] remaining = new long[count];
        for (int i = 0; i < count; i++) {
            long qty = amounts.get(i);
            if (qty > 0L) {
                int chunk = (int) Math.min(Integer.MAX_VALUE, qty);
                FluidStack part = identities.get(i)
                    .copy();
                part.amount = chunk;
                result.add(part);
                remaining[i] = qty - chunk;
            }
        }
        int extra = 0;
        while (extra < count && result.size() < budget) {
            if (remaining[extra] <= 0L) {
                extra++;
            } else {
                int chunk = (int) Math.min(Integer.MAX_VALUE, remaining[extra]);
                FluidStack part = identities.get(extra)
                    .copy();
                part.amount = chunk;
                result.add(part);
                remaining[extra] -= chunk;
            }
        }
        return result.toArray(new FluidStack[0]);
    }

    /**
     * Resolves a dual input hatch to its authoritative backing owner.
     * {@link MTEHatchCraftingInputSlave} resolves to its live {@link MTEHatchCraftingInputME} master;
     * an unloaded or unbound slave returns {@code null} and is never treated as an empty hatch.
     */
    static IDualInputHatch resolveDualOwner(IDualInputHatch dual) {
        if (dual == null) return null;
        if (dual instanceof MTEHatchCraftingInputSlave slave) {
            if (!slave.isValid()) return null;
            MTEHatchCraftingInputME master = slave.getMaster();
            return master != null && master.isValid() ? master : null;
        }
        if (dual instanceof MTEHatch hatch) {
            return hatch.isValid() ? dual : null;
        }
        IGregTechTileEntity base = dual.getBaseMetaTileEntity();
        return base != null && !base.isDead() ? dual : null;
    }

    static boolean isValidDualHatch(IDualInputHatch dual) {
        return resolveDualOwner(dual) != null;
    }

    private static boolean markDualOwnerSeen(IDualInputHatch resolved, Set<IDualInputHatch> seenOwners,
        Set<IGregTechTileEntity> seenTiles) {
        if (resolved == null || !seenOwners.add(resolved)) return false;
        IGregTechTileEntity te = resolved.getBaseMetaTileEntity();
        return te == null || seenTiles.add(te);
    }

    private static boolean isVirtualCircuitStack(ItemStack stack) {
        if (stack == null) return false;
        boolean isCircuit = ItemList.Circuit_Integrated.hasBeenSet()
            && stack.getItem() == ItemList.Circuit_Integrated.getItem();
        return CenterPhase2Logic.isVirtualCircuitOrCatalyst(isCircuit, false, stack.stackSize);
    }

    static void warmUpLocalTypes(ItemStack sample) {
        CenterMeInputs.warmUp(sample);
        try {
            ClassLoader loader = CenterHatchIO.class.getClassLoader();
            for (Class<?> type : new Class<?>[] { CenterHatchIO.class, MeItemSlot.class, MeFluidSlot.class,
                FluidSupplySlot.class, InputSnapshot.class }) {
                Class.forName(type.getName(), true, loader);
            }
        } catch (ClassNotFoundException impossible) {
            throw new IllegalStateException("Missing center hatch IO types", impossible);
        }
    }

    /** Non-mutating item supply view for UI / terminal inspection. */
    static List<ItemStack> readItemSupply(List<MTEHatchInputBus> buses, List<IDualInputHatch> duals,
        CenterMeInputs.ItemSources meItems) {
        List<ItemStack> result = new ArrayList<>();
        CenterMeInputs.ItemSources resolvedMe = meItems != null ? meItems : new CenterMeInputs.ItemSources();
        boolean populateMe = meItems == null;

        if (buses != null) {
            for (int i = 0, n = buses.size(); i < n; i++) {
                MTEHatchInputBus bus = buses.get(i);
                if (bus == null || !bus.isValid()) continue;
                if (CenterPhase2Logic.usesDirectMePath(bus.getClass() == MTEHatchInputBusME.class)) {
                    MTEHatchInputBusME input = (MTEHatchInputBusME) bus;
                    IGregTechTileEntity tile = input.getBaseMetaTileEntity();
                    if (tile != null) {
                        addVisibleItem(result, tile.getStackInSlot(input.getManualSlot()));
                        addVisibleItem(result, tile.getStackInSlot(input.getCircuitSlot()));
                    }
                    if (populateMe) resolvedMe.add(bus);
                    continue;
                }
                if (bus instanceof MTEHatchInputBusCompressed packed) {
                    var inv = packed.getAEInventory();
                    for (int s = 0, slots = inv.getSlots(); s < slots; s++) {
                        var stock = inv.getAEStackInSlot(s);
                        if (stock != null) addVisibleItem(result, stock.getItemStack());
                    }
                } else {
                    IGregTechTileEntity tile = bus.getBaseMetaTileEntity();
                    if (tile == null) continue;
                    for (int s = 0, slots = tile.getSizeInventory(); s < slots; s++) {
                        if (isSupplySlot(bus, s)) addVisibleItem(result, tile.getStackInSlot(s));
                    }
                }
            }
        }

        for (int i = 0, n = resolvedMe.result.size(); i < n; i++) {
            addVisibleItem(
                result,
                resolvedMe.result.get(i)
                    .get());
        }

        if (duals != null) {
            Set<IDualInputHatch> seenOwners = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<IGregTechTileEntity> seenTiles = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<IDualInputInventory> seenInvs = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<ItemStack> seenRefs = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int i = 0, n = duals.size(); i < n; i++) {
                IDualInputHatch resolved = resolveDualOwner(duals.get(i));
                if (!isValidDualHatch(resolved) || !markDualOwnerSeen(resolved, seenOwners, seenTiles)) continue;
                Iterator<? extends IDualInputInventory> it = resolved.inventories();
                while (it != null && it.hasNext()) {
                    IDualInputInventory inv = it.next();
                    if (inv == null || !seenInvs.add(inv)) continue;
                    ItemStack[] items = inv.getItemInputs();
                    if (items == null) continue;
                    for (int s = 0; s < items.length; s++) {
                        ItemStack item = items[s];
                        if (item != null && seenRefs.add(item)) addVisibleItem(result, item);
                    }
                }
            }
        }
        return result;
    }

    private static void addVisibleItem(List<ItemStack> out, ItemStack stack) {
        if (stack != null && stack.stackSize > 0 && !isVirtualCircuitStack(stack)) {
            out.add(stack.copy());
        }
    }

    /** Atomic 1-item take for module package installation from physical, compressed, ME, or dual buses. */
    static boolean takePackageFromBuses(List<MTEHatchInputBus> buses, List<IDualInputHatch> duals, ItemStack expected) {
        if (expected == null) return false;
        CenterMeInputs.ItemSources meSources = null;
        if (buses != null) {
            for (int i = 0, n = buses.size(); i < n; i++) {
                MTEHatchInputBus bus = buses.get(i);
                if (bus == null || !bus.isValid()) continue;
                if (CenterPhase2Logic.usesDirectMePath(bus.getClass() == MTEHatchInputBusME.class)) {
                    MTEHatchInputBusME input = (MTEHatchInputBusME) bus;
                    IGregTechTileEntity tile = input.getBaseMetaTileEntity();
                    if (tile != null) {
                        if (takePhysicalPackage(tile, input.getManualSlot(), expected)) return true;
                        if (takePhysicalPackage(tile, input.getCircuitSlot(), expected)) return true;
                    }
                    if (meSources == null) meSources = new CenterMeInputs.ItemSources();
                    meSources.add(bus);
                    continue;
                }
                if (bus instanceof MTEHatchInputBusCompressed packed) {
                    var inv = packed.getAEInventory();
                    for (int s = 0, slots = inv.getSlots(); s < slots; s++) {
                        var current = inv.getAEStackInSlot(s);
                        if (current == null || current.getStackSize() < 1L) continue;
                        ItemStack stack = current.getItemStack();
                        if (stack != null && stack.isItemEqual(expected)
                            && ItemStack.areItemStackTagsEqual(stack, expected)) {
                            var taken = inv.extractAEItem(s, 1, false, true);
                            packed.markDirty();
                            if (taken != null && taken.getStackSize() == 1L) return true;
                        }
                    }
                } else {
                    IGregTechTileEntity tile = bus.getBaseMetaTileEntity();
                    if (tile == null) continue;
                    for (int s = 0, slots = tile.getSizeInventory(); s < slots; s++) {
                        if (isSupplySlot(bus, s) && takePhysicalPackage(tile, s, expected)) return true;
                    }
                }
            }
        }

        if (meSources != null) {
            for (int i = 0, n = meSources.result.size(); i < n; i++) {
                CenterMeInputs.ItemSource source = meSources.result.get(i);
                ItemStack current = source.get();
                if (current != null && current.stackSize >= 1
                    && current.isItemEqual(expected)
                    && ItemStack.areItemStackTagsEqual(current, expected)
                    && source.takeDirect(1) == 1) {
                    return true;
                }
            }
        }

        if (duals != null) {
            Set<IDualInputHatch> seenOwners = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<IGregTechTileEntity> seenTiles = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<IDualInputInventory> seenInvs = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int i = 0, n = duals.size(); i < n; i++) {
                IDualInputHatch resolved = resolveDualOwner(duals.get(i));
                if (!isValidDualHatch(resolved) || !markDualOwnerSeen(resolved, seenOwners, seenTiles)) continue;
                IGregTechTileEntity te = resolved.getBaseMetaTileEntity();
                Iterator<? extends IDualInputInventory> it = resolved.inventories();
                while (it != null && it.hasNext()) {
                    IDualInputInventory inv = it.next();
                    if (inv == null || !seenInvs.add(inv)) continue;
                    ItemStack[] items = inv.getItemInputs();
                    if (items == null) continue;
                    for (int s = 0; s < items.length; s++) {
                        ItemStack item = items[s];
                        if (item != null && item.stackSize >= 1
                            && item.isItemEqual(expected)
                            && ItemStack.areItemStackTagsEqual(item, expected)) {
                            item.stackSize -= 1;
                            if (te != null) te.markDirty();
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    // GT exposes Debug bus items at 0..15 and moves its physical configuration circuit to the last index.
    private static boolean isSupplySlot(MTEHatchInputBus bus, int index) {
        return bus instanceof MTEHatchInputBusDebug ? index < bus.getSizeInventory() - 1 : bus.isValidSlot(index);
    }

    private static boolean takePhysicalPackage(IGregTechTileEntity te, int index, ItemStack expected) {
        if (te == null) return false;
        ItemStack current = te.getStackInSlot(index);
        if (current == null || current.stackSize < 1
            || !current.isItemEqual(expected)
            || !ItemStack.areItemStackTagsEqual(current, expected)) {
            return false;
        }
        if (te.getMetaTileEntity() instanceof MTEHatchInputBusDebug) return true;
        ItemStack taken = te.decrStackSize(index, 1);
        return taken != null && taken.stackSize == 1
            && taken.isItemEqual(expected)
            && ItemStack.areItemStackTagsEqual(taken, expected);
    }

    static final class FluidSupplySlot {

        private final FluidSlot delegate;

        FluidSupplySlot(FluidSlot delegate) {
            this.delegate = delegate;
        }

        FluidStack get() {
            FluidSlotStock stock = delegate.snapshot();
            return stock == null ? null : stock.identity;
        }

        int take(int count) {
            long taken = delegate.takeLong(count);
            return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, taken));
        }

        long takeLong(long count) {
            return delegate.takeLong(count);
        }

        boolean restore(FluidStack expected, long count) {
            return delegate.restore(expected, count);
        }

        long unreserved(Fluid fluid, NBTTagCompound tag, long prior, long requested) {
            long limit = prior + Math.min(Long.MAX_VALUE - prior, requested);
            return Math.max(0L, available(fluid, tag, limit) - prior);
        }

        long available(Fluid fluid, NBTTagCompound tag, long limit) {
            if (fluid == null || limit <= 0L) return 0L;
            if (delegate instanceof MeFluidSlot me) {
                FluidStack identity = me.source.prototype;
                if (identity.getFluid() != fluid || !Objects.equals(identity.tag, tag)) return 0L;
                return me.source.amount(limit);
            }
            FluidSlotStock stock = delegate.snapshot();
            if (stock == null || stock.identity == null || stock.identity.getFluid() != fluid) return 0L;
            if (!Objects.equals(stock.identity.tag, tag)) return 0L;
            return Math.min(limit, stock.amount);
        }
    }

    static List<FluidSupplySlot> readFluidSupply(List<MTEHatchInput> hatches, List<IDualInputHatch> duals,
        CenterMeInputs.FluidSources meFluids) {
        List<FluidSupplySlot> result = new ArrayList<>();
        CenterMeInputs.FluidSources resolvedMe = meFluids != null ? meFluids : new CenterMeInputs.FluidSources();
        boolean populateMe = resolvedMe.result.isEmpty();

        if (hatches != null) {
            for (int i = 0, n = hatches.size(); i < n; i++) {
                MTEHatchInput hatch = hatches.get(i);
                if (hatch == null || !hatch.isValid()) continue;
                if (CenterMeInputs.supportsFluid(hatch)) {
                    if (populateMe) resolvedMe.add(hatch);
                    continue;
                }
                if (hatch instanceof MTEHatchMultiInput || hatch instanceof MTEHatchInputDebug) {
                    FluidStack[] stored = multiFluids(hatch);
                    if (stored != null) {
                        for (int s = 0; s < stored.length; s++) {
                            if (stored[s] != null && (hatch instanceof MTEHatchInputDebug || stored[s].amount > 0)) {
                                result.add(new FluidSupplySlot(new MultiFluidSlot(hatch, s)));
                            }
                        }
                    }
                } else {
                    result.add(new FluidSupplySlot(new PhysicalFluidSlot(hatch)));
                }
            }
        }

        for (int i = 0, n = resolvedMe.result.size(); i < n; i++) {
            result.add(new FluidSupplySlot(new MeFluidSlot(resolvedMe.result.get(i))));
        }

        if (duals != null) {
            Set<IDualInputHatch> seenOwners = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<IGregTechTileEntity> seenTiles = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<IDualInputInventory> seenInvs = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<FluidStack> seenRefs = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int i = 0, n = duals.size(); i < n; i++) {
                IDualInputHatch resolved = resolveDualOwner(duals.get(i));
                if (!isValidDualHatch(resolved) || !resolved.supportsFluids()
                    || !markDualOwnerSeen(resolved, seenOwners, seenTiles)) continue;
                Iterator<? extends IDualInputInventory> it = resolved.inventories();
                while (it != null && it.hasNext()) {
                    IDualInputInventory inv = it.next();
                    if (inv == null || !seenInvs.add(inv)) continue;
                    FluidStack[] fluids = inv.getFluidInputs();
                    if (fluids == null) continue;
                    for (int s = 0; s < fluids.length; s++) {
                        FluidStack fluid = fluids[s];
                        if (fluid != null && fluid.amount > 0 && seenRefs.add(fluid)) {
                            result.add(new FluidSupplySlot(new DualFluidSlot(resolved, inv, fluid)));
                        }
                    }
                }
            }
        }
        return result;
    }

    static List<FluidSupplySlot> steamSupply(List<MTEHatch> steamHatches) {
        if (steamHatches == null || steamHatches.isEmpty()) return Collections.emptyList();
        List<FluidSupplySlot> result = new ArrayList<>(steamHatches.size());
        for (int i = 0, n = steamHatches.size(); i < n; i++) {
            MTEHatch hatch = steamHatches.get(i);
            if (hatch != null && hatch.isValid()) {
                result.add(new FluidSupplySlot(new PhysicalFluidSlot(hatch)));
            }
        }
        return result;
    }

    // Forge limits a physical tank to int litres. The request and a single ME source need not fit one tank.
    static int reserveFluidFrom(List<FluidSupplySlot> tanks, Fluid fluid, NBTTagCompound tag, long amount,
        Map<FluidSupplySlot, Long> debits, int cursor) {
        if (amount <= 0) return Math.max(0, cursor);
        if (tanks == null || debits == null || fluid == null) return -1;
        for (int i = Math.max(0, cursor), n = tanks.size(); i < n; i++) {
            FluidSupplySlot slot = tanks.get(i);
            long prior = debits.getOrDefault(slot, 0L);
            long take = slot.unreserved(fluid, tag, prior, amount);
            if (take > 0) {
                debits.put(slot, prior + take);
                amount -= take;
                if (amount == 0) return i;
            }
        }
        return -1;
    }

    public static CenterSingleTickKernel.RollbackReceipt rollbackOperationsWithReceipt(
        List<CenterPhase2Logic.DebitOperation> ops, CenterSingleTickKernel.WindowCloseReceipt closeReceipt) {
        if (ops == null || ops.isEmpty()) {
            return closeReceipt != null && closeReceipt.anyUnknown()
                ? CenterSingleTickKernel.RollbackReceipt.unknown(-1)
                : CenterSingleTickKernel.RollbackReceipt.clean(0);
        }
        boolean awareWindowReversible = closeReceipt != null && !closeReceipt.entries.isEmpty()
            && closeReceipt.anyRejected()
            && !closeReceipt.anyOk()
            && !closeReceipt.anyUnknown();
        boolean closeUnknown = closeReceipt == null || closeReceipt.anyUnknown();
        boolean clean = true;
        boolean anyUnknown = false;
        int failedIndex = -1;
        List<CenterPhase2Logic.DebitOperation> reversibleOps = new ArrayList<>(ops.size());
        for (int i = 0, n = ops.size(); i < n; i++) {
            CenterPhase2Logic.DebitOperation op = ops.get(i);
            if (op == null || op.requested <= 0L) continue;
            if (isAwareOrDualSlot(op.slot)) {
                boolean windowAbsent = closeReceipt != null && closeReceipt.allOk && closeReceipt.entries.isEmpty();
                if (!awareWindowReversible && !(windowAbsent && !isAwareHatchSlot(op.slot))) {
                    clean = false;
                    if (closeUnknown) anyUnknown = true;
                    if (failedIndex < 0) failedIndex = i;
                    continue;
                }
            }
            reversibleOps.add(op);
        }
        if (reversibleOps.isEmpty()) {
            return new CenterSingleTickKernel.RollbackReceipt(clean && !anyUnknown, anyUnknown, 0, failedIndex);
        }
        boolean rolledClean = InputSnapshot.rollbackOperations(reversibleOps);
        if (!rolledClean) {
            clean = false;
            if (failedIndex < 0) failedIndex = ops.size() - 1;
        }
        return new CenterSingleTickKernel.RollbackReceipt(
            clean && !anyUnknown,
            anyUnknown,
            rolledClean ? reversibleOps.size() : 0,
            failedIndex);
    }

    public static CenterPhase2Logic.DebitOperation createDualItemDebitOperation(IDualInputHatch resolvedOwner,
        IDualInputInventory inventory, ItemStack liveRef, long requested) {
        ItemStack expected = liveRef == null ? null : liveRef.copy();
        return new CenterPhase2Logic.DebitOperation(
            new InputSnapshot.ItemDebitSlot(new DualItemSlot(resolvedOwner, inventory, liveRef), expected),
            requested);
    }

    public static CenterPhase2Logic.DebitOperation createDualFluidDebitOperation(IDualInputHatch resolvedOwner,
        IDualInputInventory inventory, FluidStack liveRef, long requested) {
        FluidStack expected = liveRef == null ? null : liveRef.copy();
        return new CenterPhase2Logic.DebitOperation(
            new InputSnapshot.FluidDebitSlot(new DualFluidSlot(resolvedOwner, inventory, liveRef), expected),
            requested);
    }

    public static CenterPhase2Logic.AtomicDebitOutcome executeAtomicDebits(List<CenterPhase2Logic.DebitOperation> ops) {
        return InputSnapshot.executeAtomicDebits(ops);
    }

    public static boolean rollbackOperations(List<CenterPhase2Logic.DebitOperation> ops) {
        return InputSnapshot.rollbackOperations(ops);
    }

    private static boolean isAwareOrDualSlot(CenterPhase2Logic.TransactionalSlot slot) {
        if (slot instanceof InputSnapshot.ItemDebitSlot ids) {
            return ids.slot instanceof DualItemSlot || isAwareHatchSlot(slot);
        }
        if (slot instanceof InputSnapshot.FluidDebitSlot fds) {
            return fds.slot instanceof DualFluidSlot || isAwareHatchSlot(slot);
        }
        return false;
    }

    private static boolean isAwareHatchSlot(CenterPhase2Logic.TransactionalSlot slot) {
        if (slot instanceof InputSnapshot.ItemDebitSlot ids) {
            if (ids.slot instanceof PhysicalItemSlot p) return p.owner instanceof IRecipeProcessingAwareHatch;
            if (ids.slot instanceof CompressedItemSlot c) return c.bus instanceof IRecipeProcessingAwareHatch;
            if (ids.slot instanceof DualItemSlot d) return d.owner instanceof IRecipeProcessingAwareHatch;
        } else if (slot instanceof InputSnapshot.FluidDebitSlot fds) {
            if (fds.slot instanceof PhysicalFluidSlot p) return p.tank instanceof IRecipeProcessingAwareHatch;
            if (fds.slot instanceof MultiFluidSlot m) return m.multi instanceof IRecipeProcessingAwareHatch;
            if (fds.slot instanceof DualFluidSlot d) return d.owner instanceof IRecipeProcessingAwareHatch;
        }
        return false;
    }

    static final class InputSnapshot {

        private final ItemStack[] items;
        private final FluidStack[] fluids;
        private final Map<ItemId, List<ItemSlotStock>> itemStock;
        private final Map<ItemSlot, ItemStack> itemIdentity;
        private final Map<FluidId, List<FluidSlotStock>> fluidStock;
        private final Map<FluidSlot, FluidStack> fluidIdentity;

        private InputSnapshot(ItemStack[] items, FluidStack[] fluids, Map<ItemId, List<ItemSlotStock>> itemStock,
            Map<ItemSlot, ItemStack> itemIdentity, Map<FluidId, List<FluidSlotStock>> fluidStock,
            Map<FluidSlot, FluidStack> fluidIdentity) {
            this.items = items;
            this.fluids = fluids;
            this.itemStock = itemStock;
            this.itemIdentity = itemIdentity;
            this.fluidStock = fluidStock;
            this.fluidIdentity = fluidIdentity;
        }

        ItemStack[] items() {
            return items;
        }

        FluidStack[] fluids() {
            return fluids;
        }

        boolean isEmpty() {
            return items.length == 0 && fluids.length == 0;
        }

        /**
         * Synchronously allocates per-slot debits for {@code batch.consumed} and {@code batch.consumedFluids}
         * and constructs ordered {@link CenterPhase2Logic.DebitOperation}s:
         * Phase 1 non-ME reversible slots first, then Phase 2 ME slots.
         * Returns {@code null} if any required item or fluid cannot be satisfied.
         */
        List<CenterPhase2Logic.DebitOperation> buildAtomicDebits(CenterPlanner.Batch batch) {
            if (batch == null) return null;

            Map<ItemSlot, Integer> itemDebits = new LinkedHashMap<>();
            if (batch.consumed != null) {
                for (int i = 0, n = batch.consumed.size(); i < n; i++) {
                    ItemStack need = batch.consumed.get(i);
                    if (need == null || need.stackSize <= 0) continue;
                    int left = need.stackSize;
                    List<ItemSlotStock> sources = itemStock.get(CenterPlanner.itemKey(need));
                    if (sources == null) return null;
                    for (int s = 0, sn = sources.size(); s < sn && left > 0; s++) {
                        ItemSlotStock src = sources.get(s);
                        int prior = itemDebits.getOrDefault(src.slot, 0);
                        int take = Math.min(left, src.amount - prior);
                        if (take > 0) {
                            itemDebits.put(src.slot, prior + take);
                            left -= take;
                        }
                    }
                    if (left > 0) return null;
                }
            }

            Map<FluidSlot, Long> fluidDebits = new LinkedHashMap<>();
            if (batch.consumedFluids != null && !batch.consumedFluids.isEmpty()) {
                Map<FluidId, Integer> fluidCursors = new HashMap<>();
                for (int i = 0, n = batch.consumedFluids.size(); i < n; i++) {
                    FluidStack need = batch.consumedFluids.get(i);
                    if (need == null || need.amount <= 0) continue;
                    long left = need.amount;
                    FluidId key = FluidId.create(need);
                    List<FluidSlotStock> sources = fluidStock.get(key);
                    if (sources == null) return null;
                    int cursor = fluidCursors.getOrDefault(key, 0);
                    while (left > 0L && cursor < sources.size()) {
                        FluidSlotStock src = sources.get(cursor);
                        long prior = fluidDebits.getOrDefault(src.slot, 0L);
                        long take = Math.min(left, src.amount - prior);
                        if (take > 0L) {
                            fluidDebits.put(src.slot, prior + take);
                            left -= take;
                        }
                        if (prior + take >= src.amount) {
                            cursor++;
                        }
                    }
                    fluidCursors.put(key, cursor);
                    if (left > 0L) return null;
                }
            }

            List<CenterPhase2Logic.DebitOperation> operations = new ArrayList<>(itemDebits.size() + fluidDebits.size());

            // Phase 1: reversible non-ME item slots, then non-ME fluid slots.
            for (Map.Entry<ItemSlot, Integer> entry : itemDebits.entrySet()) {
                ItemSlot slot = entry.getKey();
                if (slot instanceof MeItemSlot) continue;
                ItemStack expected = itemIdentity.get(slot);
                operations.add(toItemDebitOp(slot, expected, entry.getValue()));
            }
            for (Map.Entry<FluidSlot, Long> entry : fluidDebits.entrySet()) {
                FluidSlot slot = entry.getKey();
                if (slot instanceof MeFluidSlot) continue;
                FluidStack expected = fluidIdentity.get(slot);
                operations.add(toFluidDebitOp(slot, expected, entry.getValue()));
            }

            // Phase 2: ME item slots, then ME fluid slots.
            for (Map.Entry<ItemSlot, Integer> entry : itemDebits.entrySet()) {
                ItemSlot slot = entry.getKey();
                if (!(slot instanceof MeItemSlot)) continue;
                ItemStack expected = itemIdentity.get(slot);
                operations.add(toItemDebitOp(slot, expected, entry.getValue()));
            }
            for (Map.Entry<FluidSlot, Long> entry : fluidDebits.entrySet()) {
                FluidSlot slot = entry.getKey();
                if (!(slot instanceof MeFluidSlot)) continue;
                FluidStack expected = fluidIdentity.get(slot);
                operations.add(toFluidDebitOp(slot, expected, entry.getValue()));
            }

            return operations;
        }

        /**
         * Executes atomic debits with dual-slot aggregation, per-group pre-validation, and grouped post-write reread
         * verification for dual-input pattern slots on the primary short-take/throw rollback path.
         */
        static CenterPhase2Logic.AtomicDebitOutcome executeAtomicDebits(List<CenterPhase2Logic.DebitOperation> ops) {
            return CenterPhase2Logic.executeAtomicDebits(
                ops,
                InputSnapshot::verifyDualRollback,
                InputSnapshot::rollbackAppliedWithGrouping);
        }

        private static long rollbackAppliedWithGrouping(List<CenterPhase2Logic.DebitOperation> ops, long[] applied,
            long[] restored, boolean[] unknown, boolean[] verifiable, CenterPhase2Logic.DebitFailureStage[] stages,
            int lastAppliedIndex) {
            long deficit = 0L;
            Map<DualItemSlot, Long> dualItemTotals = new IdentityHashMap<>();
            Map<DualItemSlot, List<Integer>> dualItemIndices = new IdentityHashMap<>();
            Set<DualItemSlot> dualItemOverflow = Collections.newSetFromMap(new IdentityHashMap<>());
            Map<DualFluidSlot, Long> dualFluidTotals = new IdentityHashMap<>();
            Map<DualFluidSlot, List<Integer>> dualFluidIndices = new IdentityHashMap<>();
            Set<DualFluidSlot> dualFluidOverflow = Collections.newSetFromMap(new IdentityHashMap<>());
            List<Integer> nonDualIndices = new ArrayList<>();

            for (int j = lastAppliedIndex; j >= 0; j--) {
                if (applied[j] <= 0L) continue;
                CenterPhase2Logic.DebitOperation op = ops.get(j);
                if (op == null) continue;
                if (op.slot instanceof ItemDebitSlot ids && ids.slot instanceof DualItemSlot dual) {
                    dualItemIndices.computeIfAbsent(dual, k -> new ArrayList<>())
                        .add(j);
                    Long prev = dualItemTotals.get(dual);
                    try {
                        long sum = prev == null ? applied[j] : Math.addExact(prev.longValue(), applied[j]);
                        dualItemTotals.put(dual, sum);
                    } catch (ArithmeticException overflow) {
                        dualItemOverflow.add(dual);
                        dualItemTotals.put(dual, Long.MAX_VALUE);
                    }
                } else if (op.slot instanceof FluidDebitSlot fds && fds.slot instanceof DualFluidSlot dual) {
                    dualFluidIndices.computeIfAbsent(dual, k -> new ArrayList<>())
                        .add(j);
                    Long prev = dualFluidTotals.get(dual);
                    try {
                        long sum = prev == null ? applied[j] : Math.addExact(prev.longValue(), applied[j]);
                        dualFluidTotals.put(dual, sum);
                    } catch (ArithmeticException overflow) {
                        dualFluidOverflow.add(dual);
                        dualFluidTotals.put(dual, Long.MAX_VALUE);
                    }
                } else {
                    nonDualIndices.add(j);
                }
            }

            Map<IDualInputInventory, List<DualItemSlot>> itemGroups = new IdentityHashMap<>();
            for (DualItemSlot slot : dualItemTotals.keySet()) {
                itemGroups.computeIfAbsent(slot.inventory, k -> new ArrayList<>())
                    .add(slot);
            }
            Map<IDualInputInventory, List<DualFluidSlot>> fluidGroups = new IdentityHashMap<>();
            for (DualFluidSlot slot : dualFluidTotals.keySet()) {
                fluidGroups.computeIfAbsent(slot.inventory, k -> new ArrayList<>())
                    .add(slot);
            }

            for (List<DualItemSlot> slots : itemGroups.values()) {
                long[] amounts = new long[slots.size()];
                // Pre-validate entire inventory group before mutating any slot.
                for (int i = 0; i < slots.size(); i++) {
                    DualItemSlot s = slots.get(i);
                    long total = dualItemTotals.get(s)
                        .longValue();
                    if (dualItemOverflow.contains(s) || total > Integer.MAX_VALUE || !s.canRestoreInPlace(total)) {
                        amounts[i] = -1L;
                        for (int idx : dualItemIndices.get(s)) {
                            stages[idx] = CenterPhase2Logic.DebitFailureStage.RESTORE_FAILED;
                            deficit = CenterPhase2Logic.saturatedAddLong(deficit, applied[idx]);
                        }
                    } else {
                        amounts[i] = total;
                    }
                }
                for (int i = 0; i < slots.size(); i++) {
                    if (amounts[i] <= 0L) continue;
                    DualItemSlot s = slots.get(i);
                    List<Integer> indices = dualItemIndices.get(s);
                    try {
                        if (s.applyRestoreInPlace(amounts[i])) {
                            for (int idx : indices) {
                                restored[idx] = applied[idx];
                            }
                        } else {
                            for (int idx : indices) {
                                stages[idx] = CenterPhase2Logic.DebitFailureStage.RESTORE_FAILED;
                                deficit = CenterPhase2Logic.saturatedAddLong(deficit, applied[idx]);
                            }
                        }
                    } catch (RuntimeException failure) {
                        for (int idx : indices) {
                            stages[idx] = CenterPhase2Logic.DebitFailureStage.RESTORE_THREW;
                            unknown[idx] = true;
                            verifiable[idx] = false;
                            deficit = CenterPhase2Logic.saturatedAddLong(deficit, applied[idx]);
                        }
                    }
                }
            }

            for (List<DualFluidSlot> slots : fluidGroups.values()) {
                long[] amounts = new long[slots.size()];
                for (int i = 0; i < slots.size(); i++) {
                    DualFluidSlot s = slots.get(i);
                    long total = dualFluidTotals.get(s)
                        .longValue();
                    if (dualFluidOverflow.contains(s) || total > Integer.MAX_VALUE || !s.canRestoreInPlace(total)) {
                        amounts[i] = -1L;
                        for (int idx : dualFluidIndices.get(s)) {
                            stages[idx] = CenterPhase2Logic.DebitFailureStage.RESTORE_FAILED;
                            deficit = CenterPhase2Logic.saturatedAddLong(deficit, applied[idx]);
                        }
                    } else {
                        amounts[i] = total;
                    }
                }
                for (int i = 0; i < slots.size(); i++) {
                    if (amounts[i] <= 0L) continue;
                    DualFluidSlot s = slots.get(i);
                    List<Integer> indices = dualFluidIndices.get(s);
                    try {
                        if (s.applyRestoreInPlace(amounts[i])) {
                            for (int idx : indices) {
                                restored[idx] = applied[idx];
                            }
                        } else {
                            for (int idx : indices) {
                                stages[idx] = CenterPhase2Logic.DebitFailureStage.RESTORE_FAILED;
                                deficit = CenterPhase2Logic.saturatedAddLong(deficit, applied[idx]);
                            }
                        }
                    } catch (RuntimeException failure) {
                        for (int idx : indices) {
                            stages[idx] = CenterPhase2Logic.DebitFailureStage.RESTORE_THREW;
                            unknown[idx] = true;
                            verifiable[idx] = false;
                            deficit = CenterPhase2Logic.saturatedAddLong(deficit, applied[idx]);
                        }
                    }
                }
            }

            for (int i = 0; i < nonDualIndices.size(); i++) {
                int idx = nonDualIndices.get(i);
                try {
                    if (ops.get(idx).slot.restore(applied[idx])) {
                        restored[idx] = applied[idx];
                    } else {
                        stages[idx] = CenterPhase2Logic.DebitFailureStage.RESTORE_FAILED;
                        deficit = CenterPhase2Logic.saturatedAddLong(deficit, applied[idx]);
                    }
                } catch (RuntimeException failure) {
                    stages[idx] = CenterPhase2Logic.DebitFailureStage.RESTORE_THREW;
                    unknown[idx] = true;
                    verifiable[idx] = false;
                    deficit = CenterPhase2Logic.saturatedAddLong(deficit, applied[idx]);
                }
            }
            return deficit;
        }

        /**
         * Rolls back previously executed debit operations in reverse order, attempting every entry even
         * if an earlier restore returns {@code false} or throws. Dual-input pattern slots are aggregated
         * per live reference with checked long arithmetic, pre-validated per inventory group before writing,
         * and verified with a single post-write reread per inventory.
         */
        static boolean rollbackOperations(List<CenterPhase2Logic.DebitOperation> ops) {
            if (ops == null || ops.isEmpty()) return true;
            boolean clean = true;
            Map<DualItemSlot, Long> dualItemTotals = new IdentityHashMap<>();
            Map<DualFluidSlot, Long> dualFluidTotals = new IdentityHashMap<>();
            List<CenterPhase2Logic.DebitOperation> nonDualOps = new ArrayList<>();

            for (int i = ops.size() - 1; i >= 0; i--) {
                CenterPhase2Logic.DebitOperation op = ops.get(i);
                if (op == null || op.requested <= 0L) continue;
                if (op.slot instanceof ItemDebitSlot ids && ids.slot instanceof DualItemSlot dual) {
                    Long prev = dualItemTotals.get(dual);
                    try {
                        long sum = prev == null ? op.requested : Math.addExact(prev.longValue(), op.requested);
                        dualItemTotals.put(dual, sum);
                    } catch (ArithmeticException overflow) {
                        clean = false;
                        dualItemTotals.put(dual, Long.MAX_VALUE);
                    }
                } else if (op.slot instanceof FluidDebitSlot fds && fds.slot instanceof DualFluidSlot dual) {
                    Long prev = dualFluidTotals.get(dual);
                    try {
                        long sum = prev == null ? op.requested : Math.addExact(prev.longValue(), op.requested);
                        dualFluidTotals.put(dual, sum);
                    } catch (ArithmeticException overflow) {
                        clean = false;
                        dualFluidTotals.put(dual, Long.MAX_VALUE);
                    }
                } else {
                    nonDualOps.add(op);
                }
            }

            // Group dual slots by inventory so each group is pre-validated before any write and reread once after.
            Map<IDualInputInventory, List<DualItemSlot>> itemGroups = new IdentityHashMap<>();
            for (DualItemSlot slot : dualItemTotals.keySet()) {
                IDualInputInventory inv = slot.inventory;
                itemGroups.computeIfAbsent(inv, k -> new ArrayList<>())
                    .add(slot);
            }
            Map<IDualInputInventory, List<DualFluidSlot>> fluidGroups = new IdentityHashMap<>();
            for (DualFluidSlot slot : dualFluidTotals.keySet()) {
                IDualInputInventory inv = slot.inventory;
                fluidGroups.computeIfAbsent(inv, k -> new ArrayList<>())
                    .add(slot);
            }

            for (Map.Entry<IDualInputInventory, List<DualItemSlot>> group : itemGroups.entrySet()) {
                List<DualItemSlot> slots = group.getValue();
                List<DualItemSlot> validSlots = new ArrayList<>(slots.size());
                long[] amounts = new long[slots.size()];
                // Pre-validate entire group without calling destructive getters.
                for (int i = 0; i < slots.size(); i++) {
                    DualItemSlot s = slots.get(i);
                    long total = dualItemTotals.get(s)
                        .longValue();
                    if (total > Integer.MAX_VALUE || !s.canRestoreInPlace((int) total)) {
                        clean = false;
                        amounts[i] = -1L;
                    } else {
                        amounts[i] = total;
                    }
                }
                // Write all validated entries in-place without interleaved getters.
                for (int i = 0; i < slots.size(); i++) {
                    if (amounts[i] > 0L) {
                        DualItemSlot s = slots.get(i);
                        try {
                            if (s.applyRestoreInPlace((int) amounts[i])) {
                                validSlots.add(s);
                            } else {
                                clean = false;
                            }
                        } catch (RuntimeException failure) {
                            clean = false;
                        }
                    }
                }
                // Single fresh reread verification for the whole inventory group.
                if (!validSlots.isEmpty() && !verifyItemInventoryGroup(group.getKey(), validSlots)) {
                    clean = false;
                }
            }

            for (Map.Entry<IDualInputInventory, List<DualFluidSlot>> group : fluidGroups.entrySet()) {
                List<DualFluidSlot> slots = group.getValue();
                List<DualFluidSlot> validSlots = new ArrayList<>(slots.size());
                long[] amounts = new long[slots.size()];
                for (int i = 0; i < slots.size(); i++) {
                    DualFluidSlot s = slots.get(i);
                    long total = dualFluidTotals.get(s)
                        .longValue();
                    if (total > Integer.MAX_VALUE || !s.canRestoreInPlace(total)) {
                        clean = false;
                        amounts[i] = -1L;
                    } else {
                        amounts[i] = total;
                    }
                }
                for (int i = 0; i < slots.size(); i++) {
                    if (amounts[i] > 0L) {
                        DualFluidSlot s = slots.get(i);
                        try {
                            if (s.applyRestoreInPlace(amounts[i])) {
                                validSlots.add(s);
                            } else {
                                clean = false;
                            }
                        } catch (RuntimeException failure) {
                            clean = false;
                        }
                    }
                }
                if (!validSlots.isEmpty() && !verifyFluidInventoryGroup(group.getKey(), validSlots)) {
                    clean = false;
                }
            }

            // Reverse-compensate remaining non-dual slots.
            for (int i = 0; i < nonDualOps.size(); i++) {
                CenterPhase2Logic.DebitOperation op = nonDualOps.get(i);
                try {
                    if (!op.slot.restore(op.requested)) {
                        clean = false;
                    }
                } catch (RuntimeException failure) {
                    clean = false;
                }
            }
            return clean;
        }

        private static boolean verifyDualRollback(List<CenterPhase2Logic.DebitOperation> ops, long[] applied,
            int failedIndex) {
            Map<IDualInputInventory, List<DualItemSlot>> itemGroups = new IdentityHashMap<>();
            Set<DualItemSlot> seenItems = Collections.newSetFromMap(new IdentityHashMap<>());
            Map<IDualInputInventory, List<DualFluidSlot>> fluidGroups = new IdentityHashMap<>();
            Set<DualFluidSlot> seenFluids = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int i = 0; i <= failedIndex && i < ops.size(); i++) {
                if (applied[i] <= 0L) continue;
                CenterPhase2Logic.TransactionalSlot slot = ops.get(i).slot;
                if (slot instanceof ItemDebitSlot ids && ids.slot instanceof DualItemSlot dual
                    && dual.restoredInTx
                    && seenItems.add(dual)) {
                    itemGroups.computeIfAbsent(dual.inventory, k -> new ArrayList<>())
                        .add(dual);
                } else if (slot instanceof FluidDebitSlot fds && fds.slot instanceof DualFluidSlot dual
                    && dual.restoredInTx
                    && seenFluids.add(dual)) {
                        fluidGroups.computeIfAbsent(dual.inventory, k -> new ArrayList<>())
                            .add(dual);
                    }
            }
            boolean ok = true;
            for (Map.Entry<IDualInputInventory, List<DualItemSlot>> entry : itemGroups.entrySet()) {
                if (!verifyItemInventoryGroup(entry.getKey(), entry.getValue())) ok = false;
            }
            for (Map.Entry<IDualInputInventory, List<DualFluidSlot>> entry : fluidGroups.entrySet()) {
                if (!verifyFluidInventoryGroup(entry.getKey(), entry.getValue())) ok = false;
            }
            return ok;
        }

        private static boolean verifyItemInventoryGroup(IDualInputInventory inv, List<DualItemSlot> restoredSlots) {
            if (inv == null) return true;
            ItemStack[] fresh;
            try {
                fresh = inv.getItemInputs();
            } catch (RuntimeException failure) {
                return false;
            }
            if (fresh == null) return false;
            for (int i = 0; i < restoredSlots.size(); i++) {
                DualItemSlot s = restoredSlots.get(i);
                boolean found = false;
                for (int j = 0; j < fresh.length; j++) {
                    if (fresh[j] == s.liveRef) {
                        found = true;
                        break;
                    }
                }
                if (!found || s.liveRef.stackSize != s.expectedPostRestore
                    || s.liveRef.stackSize != s.preDebitAmount
                    || s.debitedInTxAmount != 0L) {
                    return false;
                }
            }
            return true;
        }

        private static boolean verifyFluidInventoryGroup(IDualInputInventory inv, List<DualFluidSlot> restoredSlots) {
            if (inv == null) return true;
            FluidStack[] fresh;
            try {
                fresh = inv.getFluidInputs();
            } catch (RuntimeException failure) {
                return false;
            }
            if (fresh == null) return false;
            for (int i = 0; i < restoredSlots.size(); i++) {
                DualFluidSlot s = restoredSlots.get(i);
                boolean found = false;
                for (int j = 0; j < fresh.length; j++) {
                    if (fresh[j] == s.liveRef) {
                        found = true;
                        break;
                    }
                }
                if (!found || s.liveRef.amount != s.expectedPostRestore
                    || s.liveRef.amount != s.preDebitAmount
                    || s.debitedInTxAmount != 0L) {
                    return false;
                }
            }
            return true;
        }

        private static final class ItemDebitSlot implements CenterPhase2Logic.TransactionalSlot {

            final ItemSlot slot;
            final ItemStack expected;

            ItemDebitSlot(ItemSlot slot, ItemStack expected) {
                this.slot = slot;
                this.expected = expected;
            }

            @Override
            public long take(long req) {
                if (req <= 0L || req > Integer.MAX_VALUE) return 0L;
                return slot.take((int) req);
            }

            @Override
            public boolean restore(long req) {
                if (req <= 0L) return true;
                if (req > Integer.MAX_VALUE) return false;
                return slot.restore(expected, (int) req);
            }
        }

        private static final class FluidDebitSlot implements CenterPhase2Logic.TransactionalSlot {

            final FluidSlot slot;
            final FluidStack expected;

            FluidDebitSlot(FluidSlot slot, FluidStack expected) {
                this.slot = slot;
                this.expected = expected;
            }

            @Override
            public long take(long req) {
                return slot.takeLong(req);
            }

            @Override
            public boolean restore(long req) {
                return slot.restore(expected, req);
            }
        }

        private static CenterPhase2Logic.DebitOperation toItemDebitOp(ItemSlot slot, ItemStack expected, int amount) {
            return new CenterPhase2Logic.DebitOperation(new ItemDebitSlot(slot, expected), amount);
        }

        private static CenterPhase2Logic.DebitOperation toFluidDebitOp(FluidSlot slot, FluidStack expected,
            long amount) {
            return new CenterPhase2Logic.DebitOperation(new FluidDebitSlot(slot, expected), amount);
        }
    }

    private static final class ItemSlotStock {

        final ItemSlot slot;
        final int amount;

        ItemSlotStock(ItemSlot slot, int amount) {
            this.slot = slot;
            this.amount = amount;
        }
    }

    private static final class FluidSlotStock {

        final FluidSlot slot;
        final FluidStack identity;
        final long amount;

        FluidSlotStock(FluidSlot slot, FluidStack identity, long amount) {
            this.slot = slot;
            this.identity = identity;
            this.amount = amount;
        }
    }

    private interface ItemSlot {

        ItemStack get();

        int take(int count);

        boolean restore(ItemStack expected, int count);
    }

    private static final class PhysicalItemSlot implements ItemSlot {

        private final IGregTechTileEntity te;
        private final IMetaTileEntity owner;
        private final int index;

        PhysicalItemSlot(IGregTechTileEntity te, int index) {
            this.te = te;
            this.owner = te == null ? null : te.getMetaTileEntity();
            this.index = index;
        }

        @Override
        public ItemStack get() {
            return te == null ? null : te.getStackInSlot(index);
        }

        @Override
        public int take(int count) {
            if (te == null || count <= 0) return 0;
            if (owner instanceof MTEHatchInputBusDebug) {
                if (te.getMetaTileEntity() != owner) return 0;
                ItemStack offered = get();
                return offered == null ? 0 : Math.max(0, Math.min(count, offered.stackSize));
            }
            ItemStack taken = te.decrStackSize(index, count);
            return taken == null ? 0 : taken.stackSize;
        }

        @Override
        public boolean restore(ItemStack expected, int count) {
            if (expected == null || count <= 0) return true;
            if (owner instanceof MTEHatchInputBusDebug) return true;
            if (te == null || te.getMetaTileEntity() != owner || !(owner instanceof MTEHatch hatch) || !hatch.isValid())
                return false;
            ItemStack live = get();
            if (live == null) {
                ItemStack restored = expected.copy();
                restored.stackSize = count;
                te.setInventorySlotContents(index, restored);
                te.markDirty();
                return true;
            }
            if (live.isItemEqual(expected) && ItemStack.areItemStackTagsEqual(live, expected)) {
                if (live.stackSize < 0) return false;
                long sum = (long) live.stackSize + (long) count;
                if (sum > Integer.MAX_VALUE) return false;
                live.stackSize = (int) sum;
                te.setInventorySlotContents(index, live);
                te.markDirty();
                return true;
            }
            return false;
        }
    }

    private static final class CompressedItemSlot implements ItemSlot {

        private final MTEHatchInputBusCompressed bus;
        private final int index;

        CompressedItemSlot(MTEHatchInputBusCompressed bus, int index) {
            this.bus = bus;
            this.index = index;
        }

        @Override
        public ItemStack get() {
            var stock = bus.getAEInventory()
                .getAEStackInSlot(index);
            return stock == null ? null : stock.getItemStack();
        }

        @Override
        public int take(int count) {
            if (count <= 0) return 0;
            var taken = bus.getAEInventory()
                .extractAEItem(index, count, false, true);
            bus.markDirty();
            return taken == null ? 0 : (int) taken.getStackSize();
        }

        @Override
        public boolean restore(ItemStack expected, int count) {
            if (expected == null || count <= 0) return true;
            if (!bus.isValid()) return false;
            var inventory = bus.getAEInventory();
            var current = inventory.getAEStackInSlot(index);
            if (current == null) {
                var restored = AEItemStack.create(expected.copy());
                if (restored == null) return false;
                restored.setStackSize(count);
                inventory.setStackInSlot(index, restored);
                bus.markDirty();
                return true;
            }
            ItemStack currentStack = current.getItemStack();
            if (currentStack != null && currentStack.isItemEqual(expected)
                && ItemStack.areItemStackTagsEqual(currentStack, expected)) {
                long cur = current.getStackSize();
                if (cur < 0L || count > Long.MAX_VALUE - cur) return false;
                var updated = current.copy();
                updated.setStackSize(cur + count);
                inventory.setStackInSlot(index, updated);
                bus.markDirty();
                return true;
            }
            return false;
        }
    }

    private static final class MeItemSlot implements ItemSlot {

        private final CenterMeInputs.ItemSource source;

        MeItemSlot(CenterMeInputs.ItemSource source) {
            this.source = source;
        }

        @Override
        public ItemStack get() {
            return source.get();
        }

        @Override
        public int take(int count) {
            return source.takeDirect(count);
        }

        @Override
        public boolean restore(ItemStack expected, int count) {
            if (count <= 0) return true;
            if (expected == null || source == null || source.bus == null || source.network == null) return false;
            try {
                AENetworkProxy proxy = source.bus.getProxy();
                if (proxy == null || !proxy.isActive()) return false;
                IGrid grid = proxy.getGrid();
                if (grid == null) return false;
                IEnergyGrid energy = grid.getCache(IEnergyGrid.class);
                if (energy == null) return false;
                IGregTechTileEntity owner = source.bus.getBaseMetaTileEntity();
                if (!(owner instanceof IActionHost host)) return false;
                IAEItemStack toInsert = AEItemStack.create(expected);
                if (toInsert == null) return false;
                toInsert.setStackSize(count);
                IAEItemStack rem = Platform.poweredInsert(energy, source.network, toInsert, new MachineSource(host));
                return rem == null || rem.getStackSize() <= 0L;
            } catch (GridAccessException | RuntimeException unavailable) {
                return false;
            }
        }
    }

    private static final class DualItemSlot implements ItemSlot {

        final IDualInputInventory inventory;
        final ItemStack liveRef;
        private final IGregTechTileEntity te;
        private final IMetaTileEntity owner;
        private final ItemStack expectedPrototype;
        boolean debitedInTx;
        int preDebitAmount;
        int expectedPostDebitRemainder;
        long debitedInTxAmount;
        boolean restoredInTx;
        int expectedPostRestore;

        DualItemSlot(IDualInputHatch resolvedOwner, IDualInputInventory inventory, ItemStack liveRef) {
            this.inventory = inventory;
            this.liveRef = liveRef;
            this.te = resolvedOwner != null ? resolvedOwner.getBaseMetaTileEntity() : null;
            this.owner = te == null ? null : te.getMetaTileEntity();
            this.expectedPrototype = liveRef == null ? null : liveRef.copy();
        }

        @Override
        public ItemStack get() {
            if (owner instanceof MTEHatch hatch && !hatch.isValid()) return null;
            if (te != null && te.getMetaTileEntity() != owner) return null;
            if (liveRef == null || liveRef.stackSize <= 0) return null;
            return liveRef;
        }

        @Override
        public int take(int count) {
            ItemStack live = get();
            if (live == null || count <= 0) return 0;
            int before = live.stackSize;
            int taken = Math.min(count, before);
            if (taken <= 0) return 0;
            if (!debitedInTx) {
                this.preDebitAmount = before;
                this.debitedInTx = true;
            }
            live.stackSize = before - taken;
            this.expectedPostDebitRemainder = live.stackSize;
            this.debitedInTxAmount += taken;
            if (te != null) te.markDirty();
            return taken;
        }

        boolean canRestoreInPlace(long count) {
            if (count <= 0L) return true;
            if (liveRef == null || count > Integer.MAX_VALUE) return false;
            if (owner instanceof MTEHatch hatch && !hatch.isValid()) return false;
            if (te != null && te.getMetaTileEntity() != owner) return false;
            if (liveRef.stackSize < 0) return false;
            if (expectedPrototype != null && (!liveRef.isItemEqual(expectedPrototype)
                || !ItemStack.areItemStackTagsEqual(liveRef, expectedPrototype))) {
                return false;
            }
            if (!debitedInTx || count > debitedInTxAmount) return false;
            if (liveRef.stackSize != expectedPostDebitRemainder) return false;
            long sum = (long) liveRef.stackSize + count;
            return sum <= Integer.MAX_VALUE && sum <= preDebitAmount;
        }

        boolean applyRestoreInPlace(long count) {
            if (!canRestoreInPlace(count)) return false;
            if (count <= 0L) return true;
            int target = (int) ((long) liveRef.stackSize + count);
            liveRef.stackSize = target;
            this.expectedPostDebitRemainder = target;
            this.debitedInTxAmount -= count;
            this.expectedPostRestore = target;
            this.restoredInTx = true;
            if (te != null) te.markDirty();
            return true;
        }

        @Override
        public boolean restore(ItemStack expected, int count) {
            if (expected == null || count <= 0) return true;
            if (liveRef == null) return false;
            if (!liveRef.isItemEqual(expected) || !ItemStack.areItemStackTagsEqual(liveRef, expected)) return false;
            return applyRestoreInPlace(count);
        }
    }

    private interface FluidSlot {

        FluidSlotStock snapshot();

        long takeLong(long count);

        boolean restore(FluidStack expected, long count);
    }

    private static final class PhysicalFluidSlot implements FluidSlot {

        private final MTEHatch tank;

        PhysicalFluidSlot(MTEHatch tank) {
            this.tank = tank;
        }

        private FluidStack get() {
            FluidStack contents = tank.isValid() ? tank.getFluid() : null;
            if (contents != null && contents.getFluid() == Materials.DenseSupercriticalSteam.mGas
                && PipelessSteamSupport.isSupplyHatch(tank)) return null;
            return contents;
        }

        @Override
        public FluidSlotStock snapshot() {
            FluidStack live = get();
            return live == null || live.amount <= 0 ? null : new FluidSlotStock(this, live.copy(), live.amount);
        }

        @Override
        public long takeLong(long count) {
            if (count <= 0L || count > Integer.MAX_VALUE) return 0L;
            FluidStack taken = tank.drain((int) count, true);
            return taken == null ? 0L : taken.amount;
        }

        @Override
        public boolean restore(FluidStack expected, long count) {
            if (expected == null || count <= 0L) return true;
            if (tank == null || !tank.isValid() || count > Integer.MAX_VALUE) return false;
            FluidStack copy = expected.copy();
            copy.amount = (int) count;
            return tank.fill(copy, true) == (int) count;
        }
    }

    private static FluidStack[] multiFluids(MTEHatchInput hatch) {
        return hatch instanceof MTEHatchInputDebug debug ? debug.getFluidList()
            : ((MTEHatchMultiInput) hatch).getStoredFluid();
    }

    private static final class MultiFluidSlot implements FluidSlot {

        private final MTEHatchInput multi;
        private final int tankIndex;

        MultiFluidSlot(MTEHatchInput multi, int tankIndex) {
            this.multi = multi;
            this.tankIndex = tankIndex;
        }

        private FluidStack get() {
            if (!multi.isValid()) return null;
            FluidStack[] stored = multiFluids(multi);
            if (stored == null || tankIndex < 0 || tankIndex >= stored.length) return null;
            if (multi instanceof MTEHatchInputDebug) return GTSRHatchFluidAccess.debugFluid(stored, tankIndex);
            FluidStack contents = stored[tankIndex];
            if (contents != null && contents.getFluid() == Materials.DenseSupercriticalSteam.mGas
                && PipelessSteamSupport.isSupplyHatch(multi)) return null;
            return contents;
        }

        @Override
        public FluidSlotStock snapshot() {
            FluidStack live = get();
            return live == null || live.amount <= 0 ? null : new FluidSlotStock(this, live.copy(), live.amount);
        }

        @Override
        public long takeLong(long count) {
            if (count <= 0L || count > Integer.MAX_VALUE) return 0L;
            FluidStack live = get();
            if (live == null) return 0L;
            FluidStack request = live.copy();
            request.amount = Math.min((int) count, live.amount);
            FluidStack drained = multi.drain(ForgeDirection.UNKNOWN, request, true);
            return drained == null ? 0L : drained.amount;
        }

        @Override
        public boolean restore(FluidStack expected, long count) {
            if (expected == null || count <= 0L) return true;
            if (multi instanceof MTEHatchInputDebug) return true;
            if (!multi.isValid() || count > Integer.MAX_VALUE) return false;
            FluidStack copy = expected.copy();
            copy.amount = (int) count;
            return multi.fill(ForgeDirection.UNKNOWN, copy, true) == (int) count;
        }
    }

    private static final class MeFluidSlot implements FluidSlot {

        private final CenterMeInputs.FluidSource source;

        MeFluidSlot(CenterMeInputs.FluidSource source) {
            this.source = source;
        }

        @Override
        public FluidSlotStock snapshot() {
            long amount = source.amount(ME_FLUID_SNAPSHOT_LIMIT);
            if (amount <= 0L) return null;
            FluidStack view = source.prototype.copy();
            view.amount = (int) Math.min(Integer.MAX_VALUE, amount);
            return new FluidSlotStock(this, view, amount);
        }

        @Override
        public long takeLong(long count) {
            return source.take(count);
        }

        @Override
        public boolean restore(FluidStack expected, long count) {
            if (count <= 0L) return true;
            if (expected == null || source == null || source.hatch == null || source.network == null) return false;
            try {
                AENetworkProxy proxy = source.hatch.getProxy();
                if (proxy == null || !proxy.isActive()) return false;
                IGrid grid = proxy.getGrid();
                if (grid == null) return false;
                IEnergyGrid energy = grid.getCache(IEnergyGrid.class);
                if (energy == null) return false;
                IGregTechTileEntity owner = source.hatch.getBaseMetaTileEntity();
                if (!(owner instanceof IActionHost host)) return false;
                IAEFluidStack toInsert = AEFluidStack.create(expected);
                if (toInsert == null) return false;
                toInsert.setStackSize(count);
                IAEFluidStack rem = Platform.poweredInsert(energy, source.network, toInsert, new MachineSource(host));
                return rem == null || rem.getStackSize() <= 0L;
            } catch (GridAccessException | RuntimeException unavailable) {
                return false;
            }
        }
    }

    private static final class DualFluidSlot implements FluidSlot {

        final IDualInputInventory inventory;
        final FluidStack liveRef;
        private final MTEHatch tank;
        private final IGregTechTileEntity te;
        private final IMetaTileEntity owner;
        private final FluidStack expectedPrototype;
        boolean debitedInTx;
        int preDebitAmount;
        int expectedPostDebitRemainder;
        long debitedInTxAmount;
        boolean restoredInTx;
        int expectedPostRestore;

        DualFluidSlot(IDualInputHatch resolvedOwner, IDualInputInventory inventory, FluidStack liveRef) {
            this.inventory = inventory;
            this.liveRef = liveRef;
            this.tank = resolvedOwner instanceof MTEHatch h ? h : null;
            this.te = resolvedOwner != null ? resolvedOwner.getBaseMetaTileEntity() : null;
            this.owner = te == null ? null : te.getMetaTileEntity();
            this.expectedPrototype = liveRef == null ? null : liveRef.copy();
        }

        private FluidStack get() {
            if (tank != null && !tank.isValid()) return null;
            if (te != null && te.getMetaTileEntity() != owner) return null;
            if (liveRef == null || liveRef.amount <= 0) return null;
            return liveRef;
        }

        @Override
        public FluidSlotStock snapshot() {
            FluidStack live = get();
            return live == null || live.amount <= 0 ? null : new FluidSlotStock(this, live.copy(), live.amount);
        }

        @Override
        public long takeLong(long count) {
            if (count <= 0L || count > Integer.MAX_VALUE) return 0L;
            FluidStack live = get();
            if (live == null) return 0L;
            int before = live.amount;
            int taken = Math.min((int) count, before);
            if (taken <= 0) return 0L;
            if (!debitedInTx) {
                this.preDebitAmount = before;
                this.debitedInTx = true;
            }
            live.amount = before - taken;
            this.expectedPostDebitRemainder = live.amount;
            this.debitedInTxAmount += taken;
            if (te != null) te.markDirty();
            return taken;
        }

        boolean canRestoreInPlace(long count) {
            if (count <= 0L) return true;
            if (liveRef == null || count > Integer.MAX_VALUE) return false;
            if (tank != null && !tank.isValid()) return false;
            if (te != null && te.getMetaTileEntity() != owner) return false;
            if (liveRef.amount < 0) return false;
            if (expectedPrototype != null && !liveRef.isFluidEqual(expectedPrototype)) return false;
            if (!debitedInTx || count > debitedInTxAmount) return false;
            if (liveRef.amount != expectedPostDebitRemainder) return false;
            long sum = (long) liveRef.amount + count;
            return sum <= Integer.MAX_VALUE && sum <= preDebitAmount;
        }

        boolean applyRestoreInPlace(long count) {
            if (!canRestoreInPlace(count)) return false;
            if (count <= 0L) return true;
            int target = (int) ((long) liveRef.amount + count);
            liveRef.amount = target;
            this.expectedPostDebitRemainder = target;
            this.debitedInTxAmount -= count;
            this.expectedPostRestore = target;
            this.restoredInTx = true;
            if (te != null) te.markDirty();
            return true;
        }

        @Override
        public boolean restore(FluidStack expected, long count) {
            if (expected == null || count <= 0L) return true;
            if (liveRef == null || !liveRef.isFluidEqual(expected)) return false;
            return applyRestoreInPlace(count);
        }
    }
}
