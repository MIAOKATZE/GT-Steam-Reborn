// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;

/** Uses real GT energy storage/debit and native output transactions; only world IO remains detached. */
final class CenterRecoveryTransactionFixture {

    static void run() throws Exception {
        energyAcrossTwoHatchesAndReload();
        workingSteamCreditAndReload();
        fluidOutputAdmission();
        jointItemFluidOutput();
        result.put(
            "nativeBatchTransactions",
            "two real energy hatches, 10EU/3tick exact debit, shortage/NBT recovery, two-fluid and locked-hatch admission, "
                + "joint item+fluid atomic output and exactly-once retry");
    }

    private static void workingSteamCreditAndReload() throws Exception {
        SparseWorld world = world();
        MTEMineralIntegrationCenter machine = center(world);
        MTEHatchEnergy energy = new MTEHatchEnergy("working_credit_energy", 1, new String[0], null);
        BaseMetaTileEntity port = bind(energy, world);
        machine.mEnergyHatches.add(energy);
        set(machine, "totalTicks", 1);
        set(machine, "elapsed", 0);
        set(machine, "energyTotal", 4L);
        set(machine, "steamTotal", 3L);
        // Seed a known paid prefix to test journal semantics, not native ME extraction (covered by the live scenario).
        set(machine, "workingSteamCredit", 3L);
        Method pay = method("payTick", IGregTechTileEntity.class);
        port.setStoredEU(2);
        pay.invoke(machine, machine.getBaseMetaTileEntity());
        check(
            port.getStoredEU() == 2 && (Integer) get(machine, "elapsed") == 0
                && (Long) get(machine, "workingSteamCredit") == 3L,
            "brownout retains the paid steam prefix without advancing");
        NBTTagCompound saved = new NBTTagCompound();
        machine.saveNBTData(saved);
        MTEMineralIntegrationCenter restored = center(world);
        restored.loadNBTData(saved);
        restored.mEnergyHatches.add(energy);
        check((Long) get(restored, "workingSteamCredit") == 3L, "reload preserves actual working-tick steam credit");
        port.setStoredEU(4);
        pay.invoke(restored, restored.getBaseMetaTileEntity());
        check(
            port.getStoredEU() == 0 && (Integer) get(restored, "elapsed") == 1
                && (Long) get(restored, "workingSteamCredit") == 0L,
            "restored tick pays only remaining EU and retires its steam credit once");
        CenterClaims.unload(world);
    }

    private static BaseMetaTileEntity bind(MetaTileEntity hatch, SparseWorld world) {
        BaseMetaTileEntity tile = new BaseMetaTileEntity();
        tile.setWorldObj(world);
        tile.yCoord = 80;
        hatch.setBaseMetaTileEntity(tile);
        check(hatch.isValid(), "transaction fixture uses a live native hatch/base-tile pair");
        return tile;
    }

    private static Method method(String name, Class<?>... parameters) throws Exception {
        Method method = MTEMineralIntegrationCenter.class.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    private static void energyAcrossTwoHatchesAndReload() throws Exception {
        SparseWorld world = world();
        MTEMineralIntegrationCenter machine = center(world);
        MTEHatchEnergy first = new MTEHatchEnergy("transaction_energy_a", 1, new String[0], null);
        MTEHatchEnergy second = new MTEHatchEnergy("transaction_energy_b", 1, new String[0], null);
        BaseMetaTileEntity a = bind(first, world), b = bind(second, world);
        machine.mEnergyHatches.add(first);
        machine.mEnergyHatches.add(second);
        set(machine, "totalTicks", 3);
        set(machine, "elapsed", 0);
        set(machine, "energyTotal", 10L);
        set(machine, "steamTotal", 0L);
        Method pay = method("payTick", IGregTechTileEntity.class);
        check(a.setStoredEU(1) && b.setStoredEU(1), "native energy storage accepts fixture supply");
        pay.invoke(machine, machine.getBaseMetaTileEntity());
        check(
            a.getStoredEU() == 1 && b.getStoredEU() == 1 && (Integer) get(machine, "elapsed") == 0,
            "aggregate shortage cannot partially drain either energy hatch or advance progress");
        b.setStoredEU(2);
        pay.invoke(machine, machine.getBaseMetaTileEntity());
        check(
            a.getStoredEU() == 0 && b.getStoredEU() == 0 && (Integer) get(machine, "elapsed") == 1,
            "first 3EU tick drains exactly 1+2 across native hatches and advances once");
        a.setStoredEU(2);
        pay.invoke(machine, machine.getBaseMetaTileEntity());
        check(
            a.getStoredEU() == 2 && b.getStoredEU() == 0 && (Integer) get(machine, "elapsed") == 1,
            "a later brownout retains its partially available EU and paid progress");
        NBTTagCompound saved = new NBTTagCompound();
        machine.saveNBTData(saved);
        MTEMineralIntegrationCenter loaded = center(world);
        loaded.loadNBTData(saved);
        loaded.mEnergyHatches.add(first);
        loaded.mEnergyHatches.add(second);
        check(
            (Integer) get(loaded, "elapsed") == 1 && (Integer) get(loaded, "totalTicks") == 3
                && (Long) get(loaded, "energyTotal") == 10L,
            "brownout NBT retains the nonzero full bill and exact previously paid progress");
        pay.invoke(loaded, loaded.getBaseMetaTileEntity());
        check(
            a.getStoredEU() == 2 && b.getStoredEU() == 0 && (Integer) get(loaded, "elapsed") == 1,
            "reload does not repay an old tick or partially drain the still insufficient supply");
        b.setStoredEU(1);
        pay.invoke(loaded, loaded.getBaseMetaTileEntity());
        check(
            a.getStoredEU() == 0 && b.getStoredEU() == 0 && (Integer) get(loaded, "elapsed") == 2,
            "restored second tick pays exactly its remaining 3EU");
        a.setStoredEU(4);
        pay.invoke(loaded, loaded.getBaseMetaTileEntity());
        check(
            a.getStoredEU() == 0 && b.getStoredEU() == 0 && (Integer) get(loaded, "elapsed") == 3,
            "last tick pays the 4EU remainder, completing exactly the original 10EU bill");
        CenterClaims.unload(world);
    }

    @SuppressWarnings("unchecked")
    private static void fluidOutputAdmission() throws Exception {
        SparseWorld world = world();
        try {
            MTEMineralIntegrationCenter machine = center(world);
            MTEHatchOutput tank = new MTEHatchOutput("admission_output_tank", 1, new String[0], null);
            bind(tank, world);
            List<MTEHatchOutput> hatches = (List<MTEHatchOutput>) get(machine, "mOutputHatches");
            hatches.add(tank);
            FluidStack water = new FluidStack(FluidRegistry.WATER, 1000);
            FluidStack lava = new FluidStack(FluidRegistry.LAVA, 500);
            List<FluidStack> mixed = Arrays.asList(water, lava);
            Method stage = method("stageFluidOutputs", List.class);
            check(water.amount + lava.amount < tank.getCapacity(), "the mixed batch fits the old capacity estimate");
            check(stage.invoke(machine, mixed) == null && tank.getFillableStack() == null,
                "one empty native tank rejects two different fluids without inserting either");

            tank.lockFluid(true);
            tank.setLockedFluid(FluidRegistry.WATER);
            check(stage.invoke(machine, Collections.singletonList(lava)) == null && tank.getFillableStack() == null,
                "an empty locked tank rejects a different fluid");
            check(stage.invoke(machine, Collections.singletonList(water)) != null && tank.getFillableStack() == null,
                "a matching fluid can be staged without filling an empty locked tank");
            check(tank.isFluidLocked() && tank.getLockedFluid() == FluidRegistry.WATER,
                "simulation leaves the native lock unchanged");

            MTEHatchOutput second = new MTEHatchOutput("admission_output_tank_b", 1, new String[0], null);
            bind(second, world);
            hatches.add(second);
            check(stage.invoke(machine, mixed) != null && tank.getFillableStack() == null
                && second.getFillableStack() == null && water.amount == 1000 && lava.amount == 500,
                "two compatible native tanks stage the whole mixed batch without applying it or changing its bill");

            List<FluidStack> pending = (List<FluidStack>) get(machine, "pendingFluids");
            pending.addAll(mixed);
            method("ejectBatch", IGregTechTileEntity.class).invoke(machine, machine.getBaseMetaTileEntity());
            check(pending.isEmpty() && water.isFluidEqual(tank.getFluid()) && tank.getFluidAmount() == 1000
                && lava.isFluidEqual(second.getFluid()) && second.getFluidAmount() == 500,
                "delivery uses the same native routing and commits both fluid identities and amounts exactly");
        } finally {
            CenterClaims.unload(world);
        }
    }

    @SuppressWarnings("unchecked")
    private static void jointItemFluidOutput() throws Exception {
        SparseWorld world = world();
        MTEMineralIntegrationCenter machine = center(world);
        MTEHatchOutputBus bus = new MTEHatchOutputBus("transaction_output_bus", 1, new String[0], null);
        MTEHatchOutput tank = new MTEHatchOutput("transaction_output_tank", 1, new String[0], null);
        bind(bus, world);
        bind(tank, world);
        ((List<MTEHatchOutputBus>) get(machine, "mOutputBusses")).add(bus);
        ((List<MTEHatchOutput>) get(machine, "mOutputHatches")).add(tank);
        check(
            machine.getOutputBusses()
                .size() == 1
                && machine.getOutputHatches()
                    .size() == 1,
            "production output discovery recognizes both native fixture ports");
        List<ItemStack> items = (List<ItemStack>) get(machine, "pendingItems");
        List<FluidStack> fluids = (List<FluidStack>) get(machine, "pendingFluids");
        items.add(new ItemStack(Items.iron_ingot, 3));
        fluids.add(new FluidStack(FluidRegistry.WATER, 1000));
        Method eject = method("ejectBatch", IGregTechTileEntity.class);
        tank.setFillableStack(new FluidStack(FluidRegistry.WATER, tank.getCapacity()));
        eject.invoke(machine, machine.getBaseMetaTileEntity());
        check(
            Arrays.stream(bus.getRealInventory())
                .allMatch(stack -> stack == null) && tank.getFluidAmount() == tank.getCapacity()
                && items.size() == 1
                && items.get(0).stackSize == 3
                && fluids.size() == 1
                && fluids.get(0).amount == 1000,
            "fluid blockage leaves staged item output uncommitted and both pending outputs unchanged");
        tank.setFillableStack(null);
        for (int slot = 0; slot < bus.getRealInventory().length; slot++)
            bus.getRealInventory()[slot] = new ItemStack(Blocks.cobblestone, 64);
        eject.invoke(machine, machine.getBaseMetaTileEntity());
        check(
            tank.getFluidAmount() == 0 && Arrays.stream(bus.getRealInventory())
                .allMatch(
                    stack -> stack != null
                        && stack.getItem() == net.minecraft.item.Item.getItemFromBlock(Blocks.cobblestone)
                        && stack.stackSize == 64)
                && items.size() == 1
                && items.get(0).stackSize == 3
                && fluids.size() == 1
                && fluids.get(0).amount == 1000,
            "item blockage leaves native fluid transaction uncommitted and both pending outputs unchanged");
        Arrays.fill(bus.getRealInventory(), null);
        eject.invoke(machine, machine.getBaseMetaTileEntity());
        int iron = Arrays.stream(bus.getRealInventory())
            .filter(stack -> stack != null && stack.getItem() == Items.iron_ingot)
            .mapToInt(stack -> stack.stackSize)
            .sum();
        check(
            iron == 3 && tank.getFluidAmount() == 1000 && items.isEmpty() && fluids.isEmpty(),
            "freeing both outputs commits exactly three items and 1000mB together");
        eject.invoke(machine, machine.getBaseMetaTileEntity());
        int ironAfterRetry = Arrays.stream(bus.getRealInventory())
            .filter(stack -> stack != null && stack.getItem() == Items.iron_ingot)
            .mapToInt(stack -> stack.stackSize)
            .sum();
        check(
            ironAfterRetry == 3 && tank.getFluidAmount() == 1000,
            "a second output retry cannot duplicate either committed product");
        CenterClaims.unload(world);
    }
}
