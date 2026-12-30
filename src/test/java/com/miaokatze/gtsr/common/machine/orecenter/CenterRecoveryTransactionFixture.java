// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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

import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.steam.SteamFuelAccount;
import com.miaokatze.gtsr.common.steam.SteamWorkBudget;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import gregtech.api.enums.Materials;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;

/** Uses real GT energy storage/debit and native output transactions; only world IO remains detached. */
final class CenterRecoveryTransactionFixture {

    static void run() throws Exception {
        energyAcrossTwoHatchesAndReload();
        workingSteamCreditAndReload();
        largeWorkingTick();
        denseSteamAdmissionAndPayment();
        fixedSteamSettlementAndReload();
        fluidOutputAdmission();
        jointItemFluidOutput();
        result.put(
            "nativeBatchTransactions",
            "two real energy hatches, 10EU/3tick exact debit, shortage/NBT recovery, two-fluid and locked-hatch admission, "
                + "joint item+fluid atomic output and exactly-once retry");
    }

    @SuppressWarnings("unchecked")
    private static void denseSteamAdmissionAndPayment() throws Exception {
        var original = Materials.DenseSupercriticalSteam.mGas;
        var dense = FluidRegistry.getFluid("densesupercriticalsteam");
        Materials.DenseSupercriticalSteam.mGas = dense;
        boolean pipeless = Boolean.getBoolean("gtsr.contract.pipeless");
        SparseWorld world = world();
        try {
            var batch = (CenterPlanner.Batch) unsafe.allocateInstance(CenterPlanner.Batch.class);
            set(batch, "ticks", 1);
            set(batch, "steam", 2500L);
            Method choose = method(
                "chooseSteam",
                CenterPlanner.Batch.class,
                int.class,
                List.class,
                java.util.Map.class,
                SteamFuelAccount.class);
            Method pay = method("payTick", IGregTechTileEntity.class);
            for (int tier = 0; tier <= (pipeless ? 1 : 0); tier++) {
                var machine = center(world);
                MTEHatch hatch;
                if (pipeless) {
                    hatch = (MTEHatch) unsafe.allocateInstance(PipelessSteamSupport.hatchClass());
                    set(hatch, "mTier", (byte) tier);
                    check(PipelessSteamSupport.isSupplyHatch(hatch), "the requested GTNL supply must be enabled");
                } else {
                    hatch = new MTEHatchInput("dense_supply", 1, new String[0], null);
                }
                bind(hatch, world);
                check(MTEMineralIntegrationCenter.acceptsPort(hatch), "center accepts the live input");
                var ports = (List<MTEHatch>) get(machine, "steamHatches");
                ports.add(hatch);
                hatch.mFluid = new FluidStack(dense, 1);
                var sources = CenterHatchIO.steamSupply(ports);
                var account = new SteamFuelAccount();
                check(
                    (Integer) choose.invoke(machine, batch, 3, sources, Collections.emptyMap(), account) < 0,
                    "one litre short cannot admit a tungsten steel batch");
                hatch.mFluid.amount = 3;
                int kind = (Integer) choose.invoke(machine, batch, 3, sources, Collections.emptyMap(), account);
                check(
                    kind == SteamFuel.DENSE_SUPERCRITICAL.ordinal() && hatch.getFluidAmount() == 3,
                    "admission sees the dense local tank without charging it");
                check(
                    (Integer) choose.invoke(machine, batch, 0, sources, Collections.emptyMap(), account) < 0,
                    "the bronze center cannot bypass the steam grade restriction");
                set(machine, "steamKind", kind);
                set(machine, "baseWorkTicks", 1);
                set(machine, "fixedSteamSettlement", true);
                set(machine, "totalTicks", 1);
                set(machine, "steamTotal", batch.steam);
                pay.invoke(machine, machine.getBaseMetaTileEntity());
                check(
                    (Integer) get(machine, "elapsed") == 1 && hatch.getFluidAmount() == 1,
                    "the running tick takes two local litres at 1250 units each");
            }
            result.put("denseSteamAdmissionAndPayment", pipeless ? "GTNL tiers 0 and 1" : "native local tank");
        } finally {
            Materials.DenseSupercriticalSteam.mGas = original;
            CenterClaims.unload(world);
        }
    }

    private static void largeWorkingTick() throws Exception {
        var original = Materials.Steam.mGas;
        Materials.Steam.mGas = FluidRegistry.WATER;
        try {
            long charge = Integer.MAX_VALUE + 57L;
            Method pay = method("payTick", IGregTechTileEntity.class);
            for (boolean fixed : new boolean[] { true, false }) {
                SparseWorld world = world();
                var machine = center(world);
                var energy = new MTEHatchEnergy("wide_tick_energy", 14, new String[0], null);
                var power = bind(energy, world);
                machine.mEnergyHatches.add(energy);
                var a = new MTEHatchInput("wide_steam_a", 1, new String[0], null);
                var b = new MTEHatchInput("wide_steam_b", 1, new String[0], null);
                bind(a, world);
                bind(b, world);
                machine.mInputHatches.add(a);
                machine.mInputHatches.add(b);
                a.mFluid = new FluidStack(FluidRegistry.WATER, Integer.MAX_VALUE);
                b.mFluid = new FluidStack(FluidRegistry.WATER, 56);
                set(machine, "steamKind", SteamFuel.STEAM.ordinal());
                set(machine, "baseWorkTicks", fixed ? 1 : 0);
                set(machine, "fixedSteamSettlement", fixed);
                set(machine, "totalTicks", 1);
                set(machine, "energyTotal", charge);
                set(machine, "steamTotal", charge);
                power.setStoredEU(charge);
                pay.invoke(machine, machine.getBaseMetaTileEntity());
                check(
                    (Integer) get(machine, "elapsed") == 0 && power.getStoredEU() == charge
                        && a.mFluid.amount == Integer.MAX_VALUE
                        && b.mFluid.amount == 56,
                    "one litre short on a >2^31 tick cannot partially debit steam or EU");
                b.mFluid.amount = 58;
                var batch = (CenterPlanner.Batch) unsafe.allocateInstance(CenterPlanner.Batch.class);
                set(batch, "steam", charge);
                set(batch, "ticks", 1);
                var sources = CenterHatchIO.readFluidSupply(machine.mInputHatches, Collections.emptyList(), null);
                Method choose = method(
                    "chooseSteam",
                    CenterPlanner.Batch.class,
                    int.class,
                    List.class,
                    java.util.Map.class,
                    SteamFuelAccount.class);
                check(
                    (Integer) choose.invoke(
                        machine,
                        batch,
                        0,
                        sources,
                        Collections.singletonMap(sources.get(1), 1L),
                        new SteamFuelAccount()) == SteamFuel.STEAM.ordinal(),
                    "admission uses both tanks and excludes the reserved litre");
                pay.invoke(machine, machine.getBaseMetaTileEntity());
                check(
                    (Integer) get(machine, "elapsed") == 1 && power.getStoredEU() == 0
                        && a.getFluid() == null
                        && b.mFluid.amount == 1,
                    "new and legacy settlement debit the exact >2^31 EU and steam bill");
                CenterClaims.unload(world);
            }
        } finally {
            Materials.Steam.mGas = original;
        }
    }

    private static void fixedSteamSettlementAndReload() throws Exception {
        int[] expectedTicks = { 80, 67, 54, 80, 67, 54 };
        for (SteamFuel fuel : SteamFuel.values()) check(
            MTEMineralIntegrationCenter.steamDuration(80, fuel) == expectedTicks[fuel.ordinal()],
            "center adopts duration 80/67/54 without changing the temperature pairing");
        SteamFuel fuel = SteamFuel.DENSE_SUPERCRITICAL;
        int divisor = MTEMineralIntegrationCenter.steamDivisor(fuel, true);
        check(
            divisor == 1250 && MTEMineralIntegrationCenter.steamDivisor(fuel, false) == 2000,
            "new and previous dense batches retain their own billing basis");
        long batch = 125001L, paid = 0;
        int duration = MTEMineralIntegrationCenter.steamDuration(80, fuel);
        var account = new SteamFuelAccount();
        for (int elapsed = 0; elapsed < duration; elapsed++) {
            long charge = SteamWorkBudget.charge(batch, duration, elapsed, 1);
            long needed = account.required(fuel, charge, divisor);
            paid += needed;
            account.credit(fuel, needed, divisor);
            check(
                charge <= SteamWorkBudget.peak(batch, duration, 1) && account.spend(fuel, charge, divisor),
                "planned peak bounds each paid tick and does not displace the original bill");
        }
        check(
            paid == 101 && account.available(fuel) == 1249 && account.pendingCoolant() == 100,
            "physical dense draw, the residual ledger, and completed returns agree with the full bill");

        var previous = new SteamFuelAccount();
        previous.credit(fuel, 2, 2000);
        check(previous.spend(fuel, 2500, 2000), "old dense batch spends one full and one partial litre");
        var rebased = previous.withBillingDivisor(2000, 1250);
        check(
            previous.available(fuel) == 1500 && rebased.available(fuel) == 937 && rebased.pendingCoolant() == 1,
            "requote retains paid physical work proportionally, with existing returns and no preview mutation");
        check(
            rebased.spend(fuel, 937, 1250) && rebased.pendingCoolant() == 2,
            "finishing the carried partial litre makes exactly one additional physical return");
        check(previous.spend(fuel, 1499, 2000), "old dense credit keeps the last indivisible work unit");
        var last = previous.withBillingDivisor(2000, 1250);
        check(
            last.available(fuel) == 1 && last.spend(fuel, 1, 1250) && last.pendingCoolant() == 2,
            "requote does not discard the last paid fraction before its physical return");

        for (boolean fixed : new boolean[] { false, true }) {
            SparseWorld world = world();
            var machine = center(world);
            long steam = 83000L;
            int ticks = fixed ? MTEMineralIntegrationCenter.steamDuration(83, fuel) : 6;
            int activeDivisor = MTEMineralIntegrationCenter.steamDivisor(fuel, fixed);
            set(machine, "baseWorkTicks", 83);
            set(machine, "totalTicks", ticks);
            set(machine, "elapsed", 4);
            set(machine, "steamKind", fuel.ordinal());
            set(machine, "steamTotal", steam);
            set(machine, "fixedSteamSettlement", fixed);
            set(machine, "batchSteamUnits", 67L);
            ((SteamFuelAccount) get(machine, "steamAccount")).credit(fuel, 9, activeDivisor);
            NBTTagCompound state = new NBTTagCompound();
            machine.saveNBTData(state);
            if (!fixed) {
                state.removeTag("CenterFixedSteamSettlement");
                state.removeTag("CenterBatchSteamUnits");
            }
            var resumed = center(world);
            resumed.loadNBTData(state);
            NBTTagCompound bill = resumed.operationStatus();
            check(
                bill.getInteger("Duration") == ticks && bill.getInteger("SteamDensity") == activeDivisor
                    && bill.getLong("SteamUnits") == (fixed ? 67 : 42),
                "each settled model reloads its saved duration, divisor and physical quote");
            method("payTick", IGregTechTileEntity.class).invoke(resumed, resumed.getBaseMetaTileEntity());
            long charge = fixed ? SteamWorkBudget.charge(steam, ticks, 4, 1) : 16000L;
            check(
                (Integer) get(resumed, "elapsed") == 5
                    && ((SteamFuelAccount) get(resumed, "steamAccount")).available(fuel) == 9L * activeDivisor - charge,
                "first resumed tick charges the saved policy's exact work progression");
            CenterClaims.unload(world);
        }
        result.put(
            "centerSteamSettlement",
            "80/67/54 t, dense 1250, exact per-tick sums, retained physical credit and historical NBT");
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
        set(machine, "steamTotal", (Integer.MAX_VALUE + 3L));
        // Seed a known paid prefix to test journal semantics, not native ME extraction (covered by the live scenario).
        set(machine, "workingSteamCredit", (Integer.MAX_VALUE + 3L));
        Method pay = method("payTick", IGregTechTileEntity.class);
        port.setStoredEU(2);
        pay.invoke(machine, machine.getBaseMetaTileEntity());
        check(
            port.getStoredEU() == 2 && (Integer) get(machine, "elapsed") == 0
                && (Long) get(machine, "workingSteamCredit") == (Integer.MAX_VALUE + 3L),
            "brownout retains the paid steam prefix without advancing");
        NBTTagCompound saved = new NBTTagCompound();
        machine.saveNBTData(saved);
        MTEMineralIntegrationCenter restored = center(world);
        restored.loadNBTData(saved);
        restored.mEnergyHatches.add(energy);
        check(
            (Long) get(restored, "workingSteamCredit") == (Integer.MAX_VALUE + 3L),
            "reload preserves actual working-tick steam credit");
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
        Method method = com.miaokatze.gtsr.ContractSupport.method(MTEMineralIntegrationCenter.class, name, parameters);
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
            check(
                stage.invoke(machine, mixed) == null && tank.getFillableStack() == null,
                "one empty native tank rejects two different fluids without inserting either");

            tank.lockFluid(true);
            tank.setLockedFluid(FluidRegistry.WATER);
            check(
                stage.invoke(machine, Collections.singletonList(lava)) == null && tank.getFillableStack() == null,
                "an empty locked tank rejects a different fluid");
            check(
                stage.invoke(machine, Collections.singletonList(water)) != null && tank.getFillableStack() == null,
                "a matching fluid can be staged without filling an empty locked tank");
            check(
                tank.isFluidLocked() && tank.getLockedFluid() == FluidRegistry.WATER,
                "simulation leaves the native lock unchanged");

            MTEHatchOutput second = new MTEHatchOutput("admission_output_tank_b", 1, new String[0], null);
            bind(second, world);
            hatches.add(second);
            check(
                stage.invoke(machine, mixed) != null && tank.getFillableStack() == null
                    && second.getFillableStack() == null
                    && water.amount == 1000
                    && lava.amount == 500,
                "two compatible native tanks stage the whole mixed batch without applying it or changing its bill");

            List<FluidStack> pending = (List<FluidStack>) get(machine, "pendingFluids");
            pending.addAll(mixed);
            method("ejectBatch", IGregTechTileEntity.class).invoke(machine, machine.getBaseMetaTileEntity());
            check(
                pending.isEmpty() && water.isFluidEqual(tank.getFluid())
                    && tank.getFluidAmount() == 1000
                    && lava.isFluidEqual(second.getFluid())
                    && second.getFluidAmount() == 500,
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
