// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import java.lang.reflect.Method;
import java.util.List;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import appeng.api.storage.data.IAEItemStack;
import appeng.util.item.AEItemStack;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBusCompressed;

/** Real controller persistence and native compressed-bus capacity at and above the signed-int boundary. */
final class CenterLongOutputRecoveryFixture {

    static void run() throws Exception {
        pendingChunkRoundTrip();
        nativeLongCapacityAndExactlyOnce();
        result.put(
            "longOutputRecovery",
            "positive int chunks, full NBT budget, native compressed capacity MAX+1, "
                + "one-item shortage, blocked reload and exactly-once delivery");
    }

    @SuppressWarnings("unchecked")
    private static void pendingChunkRoundTrip() throws Exception {
        var world = world();
        MTEMineralIntegrationCenter machine = center(world);
        List<ItemStack> items = (List<ItemStack>) get(machine, "pendingItems");
        List<FluidStack> fluids = (List<FluidStack>) get(machine, "pendingFluids");
        int count = CenterPlanner.MAX_OUTPUTS / 2;
        for (int i = 0; i < count; i++) {
            items.add(tagged(i == count - 1 ? 1 : Integer.MAX_VALUE));
            fluids.add(new FluidStack(FluidRegistry.WATER, i == count - 1 ? 1 : Integer.MAX_VALUE));
        }
        NBTTagCompound saved = new NBTTagCompound();
        machine.saveNBTData(saved);
        check(
            saved.getTagList("CenterItemOutputs", 10)
                .tagCount() == count
                && saved.getTagList("CenterFluidOutputs", 10)
                    .tagCount() == count,
            "full shared chunk budget is represented without truncating saved rows");
        MTEMineralIntegrationCenter loaded = center(world);
        loaded.loadNBTData(saved);
        List<ItemStack> restoredItems = (List<ItemStack>) get(loaded, "pendingItems");
        List<FluidStack> restoredFluids = (List<FluidStack>) get(loaded, "pendingFluids");
        long expected = (long) (count - 1) * Integer.MAX_VALUE + 1;
        check(
            restoredItems.size() == count && restoredFluids.size() == count
                && restoredItems.stream()
                    .mapToLong(s -> s.stackSize)
                    .sum() == expected
                && restoredFluids.stream()
                    .mapToLong(s -> s.amount)
                    .sum() == expected,
            "reload retains exact item/fluid totals with repeated full chunks and a one-unit tail");
        check(
            restoredItems.stream()
                .allMatch(
                    s -> s.stackSize > 0 && s.getTagCompound() != null
                        && s.getTagCompound()
                            .getString("LongOutput")
                            .equals("recovery"))
                && restoredFluids.stream()
                    .allMatch(s -> s.amount > 0),
            "reload restores positive native quantities and complete item NBT identity");
        eject(loaded);
        check(
            restoredItems.size() == count && restoredFluids.size() == count,
            "blocked delivery retains every restored chunk");
        CenterClaims.unload(world);
    }

    @SuppressWarnings("unchecked")
    private static void nativeLongCapacityAndExactlyOnce() throws Exception {
        var world = world();
        MTEMineralIntegrationCenter machine = center(world);
        MTEHatchOutputBusCompressed bus = bus(world);
        ((List<MTEHatchOutputBus>) get(machine, "mOutputBusses")).add(bus);
        List<ItemStack> items = (List<ItemStack>) get(machine, "pendingItems");
        items.add(tagged(Integer.MAX_VALUE));
        items.add(tagged(1));
        long capacity = (long) Integer.MAX_VALUE + 1;
        bus.setStackLimitOverride(capacity / 64);
        for (int slot = 1; slot < bus.getAEInventory()
            .getSlots(); slot++) {
            IAEItemStack occupied = AEItemStack.create(new ItemStack(Items.gold_ingot));
            occupied.setStackSize(capacity);
            bus.getAEInventory()
                .setStackInSlot(slot, occupied);
        }
        bus.getAEInventory()
            .setStackInSlot(0, AEItemStack.create(tagged(1)));
        eject(machine);
        check(
            items.size() == 2 && bus.getAEInventory()
                .getAEStackInSlot(0)
                .getStackSize() == 1,
            "native capacity one item short rejects the entire MAX+1 batch without insertion");
        NBTTagCompound saved = new NBTTagCompound();
        machine.saveNBTData(saved);
        MTEMineralIntegrationCenter loaded = center(world);
        loaded.loadNBTData(saved);
        ((List<MTEHatchOutputBus>) get(loaded, "mOutputBusses")).add(bus);
        List<ItemStack> pending = (List<ItemStack>) get(loaded, "pendingItems");
        check(
            pending.size() == 2 && pending.get(0).stackSize == Integer.MAX_VALUE && pending.get(1).stackSize == 1,
            "blocked MAX+1 output reloads both chunks without re-paying or narrowing the count");
        bus.getAEInventory()
            .setStackInSlot(0, (IAEItemStack) null);
        eject(loaded);
        check(
            pending.isEmpty() && bus.getAEInventory()
                .getAEStackInSlot(0)
                .getStackSize() == capacity,
            "native compressed transaction accepts exact MAX+1 same-identity capacity");
        check(
            bus.getAEInventory()
                .getAEStackInSlot(0)
                .getItemStack()
                .getTagCompound()
                .getString("LongOutput")
                .equals("recovery"),
            "long native delivery preserves output NBT");
        eject(loaded);
        check(
            bus.getAEInventory()
                .getAEStackInSlot(0)
                .getStackSize() == capacity,
            "completed MAX+1 batch cannot be delivered again");
        NBTTagCompound completed = new NBTTagCompound();
        loaded.saveNBTData(completed);
        check(
            completed.getTagList("CenterItemOutputs", 10)
                .tagCount() == 0,
            "post-delivery persistence cannot resurrect a completed long batch");
        CenterClaims.unload(world);
    }

    private static ItemStack tagged(int count) {
        ItemStack stack = new ItemStack(Items.iron_ingot, count);
        stack.setTagCompound(new NBTTagCompound());
        stack.getTagCompound()
            .setString("LongOutput", "recovery");
        return stack;
    }

    private static MTEHatchOutputBusCompressed bus(SparseWorld world) {
        int id = GregTechAPI.METATILEENTITIES.length - 1;
        check(GregTechAPI.METATILEENTITIES[id] == null, "long output fixture ID is unused");
        try {
            var prototype = new MTEHatchOutputBusCompressed(id, "fixture_long_output", "Long output", 2, 1);
            var bus = (MTEHatchOutputBusCompressed) prototype.newMetaEntity(null);
            var tile = new BaseMetaTileEntity();
            tile.setWorldObj(world);
            tile.yCoord = 80;
            bus.setBaseMetaTileEntity(tile);
            check(bus.isValid(), "long output fixture uses the real GT compressed bus");
            return bus;
        } finally {
            GregTechAPI.METATILEENTITIES[id] = null;
        }
    }

    private static void eject(MTEMineralIntegrationCenter machine) throws Exception {
        Method eject = com.miaokatze.gtsr.ContractSupport
            .method(MTEMineralIntegrationCenter.class, "ejectBatch", IGregTechTileEntity.class);
        eject.invoke(machine, machine.getBaseMetaTileEntity());
    }
}
