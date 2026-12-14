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
import java.util.Set;

import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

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
import gregtech.api.metatileentity.implementations.MTEHatchMultiInput;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.util.GTUtility.FluidId;
import gregtech.api.util.GTUtility.ItemId;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gregtech.common.tileentities.machines.IDualInputInventory;
import gregtech.common.tileentities.machines.IRecipeProcessingAwareHatch;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;

/**
 * MC/GT hatch IO adapter for single-tick admission snapshots, recipe-processing-aware windows,
 * and two-phase atomic debit construction.
 */
final class CenterHatchIO {

    private static final ItemStack[] EMPTY_ITEMS = new ItemStack[0];
    private static final FluidStack[] EMPTY_FLUIDS = new FluidStack[0];
    private static final long ME_FLUID_SNAPSHOT_LIMIT = (long) Integer.MAX_VALUE * CenterPlanner.MAX_OUTPUTS;

    private CenterHatchIO() {}

    /**
     * Zero-allocation fast pre-check before opening a single-tick admission: respects ME input buses,
     * {@link IDualInputHatch} / {@link IRecipeProcessingAwareHatch} hatches, physical item buses,
     * and fluid input hatches.
     */
    static boolean canSkipEmptyAdmission(List<MTEHatchInputBus> inputBusses, List<MTEHatchInput> inputHatches,
        List<IDualInputHatch> dualInputHatches, CenterMeInputs.ItemSources meItemSources,
        CenterMeInputs.FluidSources meFluidSources) {
        boolean hasMeInputBus = meItemSources != null && !meItemSources.result.isEmpty();
        boolean hasDualOrAwareHatch = false;
        boolean hasPhysicalItem = false;

        if (dualInputHatches != null && !dualInputHatches.isEmpty()) {
            for (int i = 0, n = dualInputHatches.size(); i < n; i++) {
                if (isValidDualHatch(dualInputHatches.get(i))) {
                    hasDualOrAwareHatch = true;
                    break;
                }
            }
        }

        if (inputBusses != null && !hasMeInputBus && !hasDualOrAwareHatch) {
            for (int i = 0, n = inputBusses.size(); i < n; i++) {
                MTEHatchInputBus bus = inputBusses.get(i);
                if (bus == null || !bus.isValid()) continue;
                if (bus.getClass() == MTEHatchInputBusME.class) {
                    hasMeInputBus = true;
                    break;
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
                            if (!bus.isValidSlot(s)) continue;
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

        boolean hasInputFluid = meFluidSources != null && !meFluidSources.result.isEmpty();
        if (!hasMeInputBus && !hasDualOrAwareHatch && !hasPhysicalItem && !hasInputFluid && inputHatches != null) {
            for (int i = 0, n = inputHatches.size(); i < n; i++) {
                MTEHatchInput hatch = inputHatches.get(i);
                if (hatch == null || !hatch.isValid()) continue;
                if (CenterMeInputs.supportsFluid(hatch)) {
                    hasInputFluid = true;
                    break;
                }
                if (hatch instanceof IRecipeProcessingAwareHatch) {
                    hasDualOrAwareHatch = true;
                    break;
                }
                if (hatch instanceof MTEHatchMultiInput multi) {
                    FluidStack[] stored = multi.getStoredFluid();
                    if (stored != null) {
                        for (int s = 0; s < stored.length; s++) {
                            FluidStack f = stored[s];
                            if (f != null && f.amount > 0) {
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

    /**
     * Opens the native recipe-processing window for all non-direct-ME {@link IRecipeProcessingAwareHatch}
     * and {@link IDualInputHatch} ports. Standard {@code MTEHatchInputBusME}, {@code MTEHatchInputME},
     * and {@code MTEHatchCriticalInputME} stay on the direct ME path and are excluded from the outer window.
     */
    static List<IRecipeProcessingAwareHatch> startAwareHatchWindow(List<MTEHatchInputBus> inputBusses,
        List<MTEHatchInput> inputHatches, List<IDualInputHatch> dualInputHatches) {
        List<IRecipeProcessingAwareHatch> active = new ArrayList<>();
        Set<IRecipeProcessingAwareHatch> seen = Collections.newSetFromMap(new IdentityHashMap<>());

        if (inputBusses != null) {
            for (int i = 0, n = inputBusses.size(); i < n; i++) {
                MTEHatchInputBus bus = inputBusses.get(i);
                if (bus == null || !bus.isValid()) continue;
                if (CenterPhase2Logic.usesDirectMePath(bus.getClass() == MTEHatchInputBusME.class)) continue;
                if (bus instanceof IRecipeProcessingAwareHatch aware && seen.add(aware)) {
                    aware.startRecipeProcessing();
                    active.add(aware);
                }
            }
        }

        if (inputHatches != null) {
            for (int i = 0, n = inputHatches.size(); i < n; i++) {
                MTEHatchInput hatch = inputHatches.get(i);
                if (hatch == null || !hatch.isValid()) continue;
                if (CenterPhase2Logic.usesDirectMePath(CenterMeInputs.supportsFluid(hatch))) continue;
                if (hatch instanceof IRecipeProcessingAwareHatch aware && seen.add(aware)) {
                    aware.startRecipeProcessing();
                    active.add(aware);
                }
            }
        }

        if (dualInputHatches != null) {
            for (int i = 0, n = dualInputHatches.size(); i < n; i++) {
                IDualInputHatch dual = dualInputHatches.get(i);
                if (!isValidDualHatch(dual)) continue;
                if (dual instanceof IRecipeProcessingAwareHatch aware && seen.add(aware)) {
                    aware.startRecipeProcessing();
                    active.add(aware);
                }
            }
        }

        return active;
    }

    /**
     * Closes the active recipe-processing window in reverse order. Returns {@code false} if any hatch
     * reports an unsuccessful {@link CheckRecipeResult} or throws a runtime exception.
     */
    static boolean endAwareHatchWindow(List<IRecipeProcessingAwareHatch> active, MTEMineralIntegrationCenter host) {
        if (active == null || active.isEmpty()) return true;
        boolean ok = true;
        for (int i = active.size() - 1; i >= 0; i--) {
            IRecipeProcessingAwareHatch aware = active.get(i);
            if (aware == null) continue;
            try {
                CheckRecipeResult result = aware.endRecipeProcessing(host);
                if (result != null && !result.wasSuccessful()) {
                    ok = false;
                }
            } catch (RuntimeException failure) {
                ok = false;
            }
        }
        return ok;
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
                        if (!bus.isValidSlot(s)) continue;
                        recordItemSlot(new PhysicalItemSlot(tile, s), itemSnapshots, itemStock, itemIdentity);
                    }
                }
            }
        }

        for (int i = 0, n = resolvedMeItems.result.size(); i < n; i++) {
            recordItemSlot(new MeItemSlot(resolvedMeItems.result.get(i)), itemSnapshots, itemStock, itemIdentity);
        }

        if (dualInputHatches != null) {
            for (int i = 0, n = dualInputHatches.size(); i < n; i++) {
                IDualInputHatch hatch = dualInputHatches.get(i);
                if (!isValidDualHatch(hatch)) continue;
                Iterator<? extends IDualInputInventory> it = hatch.inventories();
                while (it != null && it.hasNext()) {
                    IDualInputInventory inv = it.next();
                    if (inv == null) continue;
                    ItemStack[] items = inv.getItemInputs();
                    if (items != null) {
                        for (int s = 0; s < items.length; s++) {
                            if (items[s] != null && items[s].stackSize > 0 && !isVirtualCircuitStack(items[s])) {
                                recordItemSlot(
                                    new DualItemSlot(hatch, items, s),
                                    itemSnapshots,
                                    itemStock,
                                    itemIdentity);
                            }
                        }
                    }
                    if (hatch.supportsFluids()) {
                        FluidStack[] fluidArr = inv.getFluidInputs();
                        if (fluidArr != null) {
                            for (int s = 0; s < fluidArr.length; s++) {
                                if (fluidArr[s] != null && fluidArr[s].amount > 0) {
                                    recordFluidSlot(
                                        new DualFluidSlot(hatch, fluidArr, s),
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
                if (hatch instanceof MTEHatchMultiInput multi) {
                    FluidStack[] stored = multi.getStoredFluid();
                    if (stored != null) {
                        for (int s = 0; s < stored.length; s++) {
                            if (stored[s] != null && stored[s].amount > 0) {
                                recordFluidSlot(
                                    new MultiFluidSlot(multi, s),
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

    private static boolean isValidDualHatch(IDualInputHatch dual) {
        if (dual == null) return false;
        if (dual instanceof MTEHatch hatch) return hatch.isValid();
        IGregTechTileEntity base = dual.getBaseMetaTileEntity();
        return base != null && !base.isDead();
    }

    private static boolean isVirtualCircuitStack(ItemStack stack) {
        if (stack == null) return false;
        boolean isCircuit = ItemList.Circuit_Integrated.hasBeenSet()
            && stack.getItem() == ItemList.Circuit_Integrated.getItem();
        return CenterPhase2Logic.isVirtualCircuitOrCatalyst(isCircuit, false, stack.stackSize);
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
         * Rolls back previously executed debit operations in reverse order, attempting every entry even
         * if an earlier restore returns {@code false} or throws.
         */
        static boolean rollbackOperations(List<CenterPhase2Logic.DebitOperation> ops) {
            if (ops == null || ops.isEmpty()) return true;
            boolean clean = true;
            for (int i = ops.size() - 1; i >= 0; i--) {
                CenterPhase2Logic.DebitOperation op = ops.get(i);
                if (op == null || op.requested <= 0L) continue;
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

        private static CenterPhase2Logic.DebitOperation toItemDebitOp(ItemSlot slot, ItemStack expected, int amount) {
            return new CenterPhase2Logic.DebitOperation(new CenterPhase2Logic.TransactionalSlot() {

                @Override
                public long take(long req) {
                    return slot.take((int) req);
                }

                @Override
                public boolean restore(long req) {
                    return slot.restore(expected, (int) req);
                }
            }, amount);
        }

        private static CenterPhase2Logic.DebitOperation toFluidDebitOp(FluidSlot slot, FluidStack expected,
            long amount) {
            return new CenterPhase2Logic.DebitOperation(new CenterPhase2Logic.TransactionalSlot() {

                @Override
                public long take(long req) {
                    return slot.takeLong(req);
                }

                @Override
                public boolean restore(long req) {
                    return slot.restore(expected, req);
                }
            }, amount);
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
            ItemStack taken = te.decrStackSize(index, count);
            return taken == null ? 0 : taken.stackSize;
        }

        @Override
        public boolean restore(ItemStack expected, int count) {
            if (expected == null || count <= 0) return true;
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
                live.stackSize += count;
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
                var updated = current.copy();
                updated.setStackSize(current.getStackSize() + count);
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

        private final IGregTechTileEntity te;
        private final IMetaTileEntity owner;
        private final ItemStack[] array;
        private final int index;

        DualItemSlot(IDualInputHatch hatch, ItemStack[] array, int arrayIndex) {
            this.te = hatch != null ? hatch.getBaseMetaTileEntity() : null;
            this.owner = te == null ? null : te.getMetaTileEntity();
            this.array = array;
            this.index = arrayIndex;
        }

        @Override
        public ItemStack get() {
            if (array == null || index < 0 || index >= array.length) return null;
            return array[index];
        }

        @Override
        public int take(int count) {
            ItemStack live = get();
            if (live == null || count <= 0) return 0;
            int taken = Math.min(count, live.stackSize);
            live.stackSize -= taken;
            if (live.stackSize <= 0) array[index] = null;
            if (te != null) te.markDirty();
            return taken;
        }

        @Override
        public boolean restore(ItemStack expected, int count) {
            if (expected == null || count <= 0) return true;
            if (array == null || index < 0 || index >= array.length) return false;
            if (owner instanceof MTEHatch hatch && !hatch.isValid()) return false;
            ItemStack live = array[index];
            if (live == null) {
                ItemStack restored = expected.copy();
                restored.stackSize = count;
                array[index] = restored;
                if (te != null) te.markDirty();
                return true;
            }
            if (live.isItemEqual(expected) && ItemStack.areItemStackTagsEqual(live, expected)) {
                live.stackSize += count;
                if (te != null) te.markDirty();
                return true;
            }
            return false;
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

    private static final class MultiFluidSlot implements FluidSlot {

        private final MTEHatchMultiInput multi;
        private final int tankIndex;

        MultiFluidSlot(MTEHatchMultiInput multi, int tankIndex) {
            this.multi = multi;
            this.tankIndex = tankIndex;
        }

        private FluidStack get() {
            if (!multi.isValid()) return null;
            FluidStack[] stored = multi.getStoredFluid();
            if (stored == null || tankIndex < 0 || tankIndex >= stored.length) return null;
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

        private final MTEHatch tank;
        private final IGregTechTileEntity te;
        private final FluidStack[] array;
        private final int arrayIndex;

        DualFluidSlot(IDualInputHatch hatch, FluidStack[] array, int arrayIndex) {
            this.tank = hatch instanceof MTEHatch h ? h : null;
            this.te = hatch != null ? hatch.getBaseMetaTileEntity() : null;
            this.array = array;
            this.arrayIndex = arrayIndex;
        }

        private FluidStack get() {
            if (tank != null && !tank.isValid()) return null;
            if (array == null || arrayIndex < 0 || arrayIndex >= array.length) return null;
            return array[arrayIndex];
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
            int taken = Math.min((int) count, live.amount);
            live.amount -= taken;
            if (live.amount <= 0) array[arrayIndex] = null;
            if (te != null) te.markDirty();
            return taken;
        }

        @Override
        public boolean restore(FluidStack expected, long count) {
            if (expected == null || count <= 0L) return true;
            if (count > Integer.MAX_VALUE) return false;
            if (tank != null && !tank.isValid()) return false;
            if (array == null || arrayIndex < 0 || arrayIndex >= array.length) return false;
            FluidStack live = array[arrayIndex];
            if (live == null) {
                FluidStack copy = expected.copy();
                copy.amount = (int) count;
                array[arrayIndex] = copy;
                if (te != null) te.markDirty();
                return true;
            }
            if (live.isFluidEqual(expected)) {
                live.amount += (int) count;
                if (te != null) te.markDirty();
                return true;
            }
            return false;
        }
    }
}
