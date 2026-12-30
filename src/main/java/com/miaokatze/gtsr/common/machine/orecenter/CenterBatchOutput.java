// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import appeng.api.storage.data.IAEItemStack;
import appeng.util.item.AEItemStack;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.interfaces.IOutputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBusCompressed;
import gregtech.api.util.FluidEjectionHelper;
import gregtech.api.util.GTUtility;
import gregtech.api.util.ItemEjectionHelper;
import gregtech.common.inventory.AEInventory;
import gregtech.common.tileentities.machines.outputme.MTEHatchOutputBusME;
import gregtech.common.tileentities.machines.outputme.MTEHatchOutputME;

/** Plans a linear fill of empty, interchangeable native buses in one server tick. */
final class CenterBatchOutput {

    /**
     * Detached product data only: no port, inventory snapshot or native transaction survives a tick here. The private
     * templates are never handed to a mutating operation; AEInventory.setStackInSlot copies its argument.
     */
    static final class Prepared {

        private final ItemStack[] sources, items;
        private final IAEItemStack[] compressed;
        private final int[] stackLimits;
        private int cursor;

        Prepared(List<ItemStack> outputs) {
            sources = outputs.toArray(new ItemStack[0]);
            items = new ItemStack[sources.length];
            compressed = new IAEItemStack[sources.length];
            stackLimits = new int[sources.length];
        }

        boolean advance(long deadlineNanos) {
            while (cursor < sources.length && System.nanoTime() < deadlineNanos) {
                ItemStack source = sources[cursor];
                if (source == null) {
                    items[cursor] = null;
                    compressed[cursor] = null;
                    stackLimits[cursor] = 0;
                } else {
                    ItemStack item = source.copy();
                    items[cursor] = item;
                    IAEItemStack aeStack = AEItemStack.create(item);
                    compressed[cursor] = aeStack;
                    stackLimits[cursor] = aeStack != null ? item.getMaxStackSize() : 0;
                }
                cursor++;
            }
            return ready();
        }

        boolean ready() {
            return cursor == sources.length;
        }

        private boolean matches(List<ItemStack> outputs) {
            if (!ready() || outputs.size() != items.length) return false;
            for (int i = 0; i < items.length; i++) if (items[i] == null || compressed[i] == null
                || !ItemStack.areItemStacksEqual(items[i], outputs.get(i))
                || items[i].getMaxStackSize() != stackLimits[i]) return false;
            return true;
        }
    }

    interface BatchOutputCommitter {

        CenterOutputAccounting.OutputCommitReceipt commit();
    }

    private static final class Fill {

        final MTEHatchOutputBus bus;
        final ItemStack[] inventory, staged;
        final int[] productIndices;
        final long[] slotCounts;
        int size;

        Fill(MTEHatchOutputBus bus, ItemStack[] inventory) {
            this.bus = bus;
            this.inventory = inventory;
            this.staged = new ItemStack[inventory.length];
            this.productIndices = new int[inventory.length];
            this.slotCounts = new long[inventory.length];
        }

        boolean commitWithReceipt(CenterOutputAccounting.Tracker tracker) {
            System.arraycopy(staged, 0, inventory, 0, staged.length);
            for (int i = 0; i < size; i++) {
                tracker.markConfirmed(productIndices[i], slotCounts[i]);
            }
            try {
                bus.markDirty();
                return true;
            } catch (RuntimeException failure) {
                tracker.markPersistenceUnconfirmed();
                return false;
            }
        }
    }

    private static final class CompressedFill {

        final MTEHatchOutputBusCompressed bus;
        final AEInventory inventory;
        final IAEItemStack[] staged;
        final int[] productIndices;
        final long[] slotCounts;
        int size;

        CompressedFill(MTEHatchOutputBusCompressed bus) {
            this.bus = bus;
            this.inventory = bus.getAEInventory();
            int slots = inventory.getSlots();
            this.staged = new IAEItemStack[slots];
            this.productIndices = new int[slots];
            this.slotCounts = new long[slots];
        }

        boolean commitWithReceipt(CenterOutputAccounting.Tracker tracker) {
            for (int slot = 0; slot < size; slot++) {
                try {
                    inventory.setStackInSlot(slot, staged[slot]);
                    tracker.markConfirmed(productIndices[slot], slotCounts[slot]);
                } catch (RuntimeException failure) {
                    tracker.markAttemptedUnknown(productIndices[slot], slotCounts[slot]);
                    return false;
                }
            }
            try {
                bus.markDirty();
                return true;
            } catch (RuntimeException failure) {
                tracker.markPersistenceUnconfirmed();
                return false;
            }
        }
    }

    private CenterBatchOutput() {}

    /**
     * Startup simulation only. Public GT transactions stage private state; deliberately never commit to the prototype.
     */
    static void warmUp(ItemStack sample) {
        try {
            ClassLoader loader = CenterBatchOutput.class.getClassLoader();
            Class.forName(CompressedFill.class.getName(), true, loader);
            Class.forName(Fill.class.getName(), true, loader);
        } catch (ClassNotFoundException impossible) {
            throw new IllegalStateException("Missing local output types", impossible);
        }
        AEItemStack.create(sample.copy());
        ItemStack registered = ItemList.Hatch_Output_LV.get(1);
        if (!(GregTechAPI.METATILEENTITIES[registered.getItemDamage()] instanceof MTEHatchOutput hatch))
            throw new IllegalStateException("Missing registered native output hatch");
        FluidStack before = hatch.getFluid() == null ? null
            : hatch.getFluid()
                .copy();
        FluidEjectionHelper simulation = new FluidEjectionHelper(Collections.singletonList(hatch), true);
        if (simulation.ejectFluids(Collections.singletonList(new FluidStack(FluidRegistry.WATER, 1)), 1) != 1)
            throw new IllegalStateException("Native output warm-up rejected registered water");
        FluidStack after = hatch.getFluid();
        if (before == null ? after != null : after == null || !before.isFluidStackIdentical(after))
            throw new IllegalStateException("Output simulation changed the registered prototype");

        MTEHatchOutputBusME meBus = registeredPrototype(ItemList.Hatch_Output_Bus_ME, MTEHatchOutputBusME.class);
        MTEHatchOutputME meHatch = registeredPrototype(ItemList.Hatch_Output_ME, MTEHatchOutputME.class);
        var itemProvider = meBus.getProvider();
        var fluidProvider = meHatch.getProvider();
        long itemAmount = itemProvider.getCachedAmount(), fluidAmount = fluidProvider.getCachedAmount();
        long itemTick = itemProvider.getLastInputTick(), fluidTick = fluidProvider.getLastInputTick();
        ItemStack itemCell = meBus.getCellStack(), fluidCell = meHatch.getCellStack();
        ItemStack itemCellBefore = itemCell == null ? null : itemCell.copy();
        ItemStack fluidCellBefore = fluidCell == null ? null : fluidCell.copy();
        // GT .277 ME transactions stage private AECacheCounters. Non-recipe simulation never flushes the provider;
        // only commit writes its real cache, so discard both helpers in this startup call without committing.
        ItemEjectionHelper itemSimulation = new ItemEjectionHelper(Collections.singletonList(meBus), true, false);
        int acceptedItems = itemSimulation.ejectItems(Collections.singletonList(sample.copy()), 1);
        FluidEjectionHelper fluidSimulation = new FluidEjectionHelper(Collections.singletonList(meHatch), true, false);
        int acceptedFluids = fluidSimulation
            .ejectFluids(Collections.singletonList(new FluidStack(FluidRegistry.WATER, 1)), 1);
        if (itemProvider.getCachedAmount() != itemAmount || fluidProvider.getCachedAmount() != fluidAmount
            || itemProvider.getLastInputTick() != itemTick
            || fluidProvider.getLastInputTick() != fluidTick
            || meBus.getCellStack() != itemCell
            || meHatch.getCellStack() != fluidCell
            || !ItemStack.areItemStacksEqual(itemCellBefore, meBus.getCellStack())
            || !ItemStack.areItemStacksEqual(fluidCellBefore, meHatch.getCellStack()))
            throw new IllegalStateException("ME output simulation changed a registered prototype");
        if (acceptedItems != 1 || acceptedFluids != 1)
            throw new IllegalStateException("Native ME output warm-up rejected registered products");
    }

    private static <T> T registeredPrototype(ItemList item, Class<T> type) {
        if (!item.hasBeenSet()) throw new IllegalStateException("Missing registered ME output: " + item);
        ItemStack stack = item.get(1);
        if (stack == null || stack.getItemDamage() < 0 || stack.getItemDamage() >= GregTechAPI.METATILEENTITIES.length)
            throw new IllegalStateException("Invalid registered ME output: " + item);
        Object prototype = GregTechAPI.METATILEENTITIES[stack.getItemDamage()];
        if (prototype == null || prototype.getClass() != type)
            throw new IllegalStateException("Unexpected registered ME output type: " + item);
        return type.cast(prototype);
    }

    static Runnable emptyBusses(List<IOutputBus> busses, List<ItemStack> outputs) {
        return emptyBusses(busses, outputs, null);
    }

    static Runnable emptyBusses(List<IOutputBus> busses, List<ItemStack> outputs, Prepared prepared) {
        BatchOutputCommitter committer = emptyBussesWithReceipt(busses, outputs, prepared);
        return committer == null ? null : committer::commit;
    }

    static BatchOutputCommitter emptyBussesWithReceipt(List<IOutputBus> busses, List<ItemStack> outputs) {
        return emptyBussesWithReceipt(busses, outputs, null);
    }

    static BatchOutputCommitter emptyBussesWithReceipt(List<IOutputBus> busses, List<ItemStack> outputs,
        Prepared prepared) {
        if (busses.isEmpty()) return null;
        if (busses.get(0)
            .getClass() == MTEHatchOutputBusCompressed.class)
            return emptyCompressedBussesWithReceipt(
                busses,
                outputs,
                prepared != null && prepared.matches(outputs) ? prepared : null);
        for (IOutputBus output : busses) {
            if (output.getClass() != MTEHatchOutputBus.class) return null;
            MTEHatchOutputBus bus = (MTEHatchOutputBus) output;
            if (bus.isLocked()) return null;
            for (ItemStack item : bus.getRealInventory()) if (item != null) return null;
        }
        String[] resourceKeys = new String[outputs.size()];
        long[] originalAmounts = new long[outputs.size()];
        List<Fill> fills = new ArrayList<>();
        Fill fill = null;
        int nextBus = 0, slot = 0;
        for (int outputIndex = 0; outputIndex < outputs.size(); outputIndex++) {
            ItemStack item = outputs.get(outputIndex);
            resourceKeys[outputIndex] = outputKey(item, outputIndex);
            originalAmounts[outputIndex] = item.stackSize;
            int left = item.stackSize;
            while (left > 0) {
                if (fill == null || slot == fill.staged.length) {
                    if (nextBus == busses.size()) return null;
                    MTEHatchOutputBus bus = (MTEHatchOutputBus) busses.get(nextBus++);
                    ItemStack[] inventory = bus.getRealInventory();
                    if (inventory.length == 0) return null;
                    fill = new Fill(bus, inventory);
                    fills.add(fill);
                    slot = 0;
                }
                int limit = Math.min(fill.bus.getInventoryStackLimit(), fill.bus.getStackSizeLimit(-1, item));
                if (limit <= 0) return null;
                int count = Math.min(left, limit);
                fill.staged[slot] = GTUtility.copyAmountUnsafe(count, item);
                fill.productIndices[slot] = outputIndex;
                fill.slotCounts[slot] = count;
                slot++;
                fill.size = slot;
                left -= count;
            }
        }
        return () -> {
            CenterOutputAccounting.Tracker tracker = new CenterOutputAccounting.Tracker(resourceKeys, originalAmounts);
            for (Fill stagedFill : fills) {
                if (!stagedFill.commitWithReceipt(tracker)) {
                    break;
                }
            }
            return tracker.build();
        };
    }

    private static BatchOutputCommitter emptyCompressedBussesWithReceipt(List<IOutputBus> busses,
        List<ItemStack> outputs, Prepared prepared) {
        // Check all candidates now, even those a small batch may not use. Never reuse an earlier empty/lock check.
        for (IOutputBus output : busses) {
            if (output.getClass() != MTEHatchOutputBusCompressed.class) return null;
            MTEHatchOutputBusCompressed bus = (MTEHatchOutputBusCompressed) output;
            if (bus.isLocked()) return null;
            AEInventory inventory = bus.getAEInventory();
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                if (inventory.getAEStackInSlot(slot) != null) return null;
            }
        }
        String[] resourceKeys = new String[outputs.size()];
        long[] originalAmounts = new long[outputs.size()];
        List<CompressedFill> fills = new ArrayList<>(busses.size());
        CompressedFill fill = null;
        int nextBus = 0;
        for (int output = 0; output < outputs.size(); output++) {
            ItemStack item = outputs.get(output);
            if (item == null) return null;
            IAEItemStack stack = prepared == null ? AEItemStack.create(item) : prepared.compressed[output];
            if (stack == null) return null;
            resourceKeys[output] = outputKey(item, output);
            long left = stack.getStackSize();
            originalAmounts[output] = left;
            while (left > 0) {
                if (fill == null || fill.size == fill.staged.length) {
                    if (nextBus == busses.size()) return null;
                    fill = new CompressedFill((MTEHatchOutputBusCompressed) busses.get(nextBus++));
                    if (fill.staged.length == 0) return null;
                    fills.add(fill);
                }
                // Exact native BusInventory.getAESlotLimit: max stack size * current stackLimitOverride. Product
                // max stack size is prepared, but the mutable port limit is always read in this delivery tick.
                long limit = prepared == null ? fill.inventory.getAESlotLimit(fill.size, stack)
                    : prepared.stackLimits[output] * fill.bus.getStackLimitOverride();
                if (limit <= 0) return null;
                long count = Math.min(left, limit);
                int slotIndex = fill.size++;
                fill.staged[slotIndex] = count == stack.getStackSize() ? stack
                    : stack.copy()
                        .setStackSize(count);
                fill.productIndices[slotIndex] = output;
                fill.slotCounts[slotIndex] = count;
                left -= count;
            }
        }
        return () -> {
            CenterOutputAccounting.Tracker tracker = new CenterOutputAccounting.Tracker(resourceKeys, originalAmounts);
            for (CompressedFill stagedFill : fills) {
                if (stagedFill.size > 0 && !stagedFill.commitWithReceipt(tracker)) {
                    break;
                }
            }
            return tracker.build();
        };
    }

    private static String outputKey(ItemStack item, int index) {
        if (item == null || item.getItem() == null) {
            return "output#" + index;
        }
        String unlocalized = item.getUnlocalizedName();
        if (unlocalized == null || unlocalized.isEmpty()) {
            return "output#" + index;
        }
        return unlocalized + "@" + item.getItemDamage();
    }
}
