// SPDX-License-Identifier: AGPL-3.0-only
package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.construct;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.invoke;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.method;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.nested;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInput;

/** Real production save/load, single-tick progress/status invariants, and fluid snapshot/rollback contracts. */
final class CenterSnapshotFixture {

    static void run() throws Exception {
        linearFluidReservation();
        liveFluidViews();
        singleTickFluidSnapshotAndRollback();
        MTEMineralIntegrationCenter machine = center(world());
        int[] modules = (int[]) get(machine, "modules"), grades = (int[]) get(machine, "grades");
        modules[1] = CenterModule.CRUSHER.ordinal();
        modules[3] = CenterModule.LOGISTICS.ordinal();
        grades[1] = 1;
        grades[3] = 2;
        NBTTagCompound saved = new NBTTagCompound();
        machine.saveNBTData(saved);
        check(
            saved.getIntArray("CenterModules") != modules && saved.getIntArray("CenterGrades") != grades,
            "save returns independent module arrays using actual native NBT ownership");
        grades[1] = 3;
        check(saved.getIntArray("CenterGrades")[1] == 1, "later controller mutations do not change a saved snapshot");
        machine.loadNBTData(saved);
        check(
            grades[1] == 1 && grades[3] == 2 && modules[3] == CenterModule.LOGISTICS.ordinal(),
            "same controller restores nonzero module grades without a fixture deep-copy workaround");
        check(saved.getIntArray("CenterGrades")[1] == 1, "loading does not clear the supplied snapshot");
        NBTTagCompound aliased = new NBTTagCompound();
        aliased.setIntArray("CenterModules", modules);
        aliased.setIntArray("CenterGrades", grades);
        machine.loadNBTData(aliased);
        check(
            grades[1] == 1 && grades[3] == 2,
            "legacy caller-owned aliases are read before clearing controller state");

        // Single-tick progress and operationStatus invariants (zero 10t preprocessing).
        Method mirror = method(MTEMineralIntegrationCenter.class, "mirrorProgress");
        set(machine, "totalTicks", 0);
        set(machine, "elapsed", 0);
        mirror.invoke(machine);
        check(
            machine.mMaxProgresstime == 0 && machine.mProgresstime == 0,
            "idle controller mirrors zero progress rather than a 10t waiting bar");
        NBTTagCompound idleStatus = machine.operationStatus();
        check(
            !idleStatus.hasKey("WorkStage") && !idleStatus.hasKey("Preprocessing")
                && !idleStatus.hasKey("PreparationElapsed")
                && !idleStatus.getBoolean("Active")
                && !idleStatus.getString("IdleReason")
                    .isEmpty(),
            "idle operationStatus omits removed 10t keys and reports deterministic IdleReason");

        set(machine, "totalTicks", 20);
        set(machine, "elapsed", 1);
        machine.getBaseMetaTileEntity()
            .setActive(true);
        mirror.invoke(machine);
        check(
            machine.mMaxProgresstime == 20 && machine.mProgresstime == 1,
            "active batch mirrors exact totalTicks and elapsed in the same tick instead of 10");
        NBTTagCompound activeStatus = machine.operationStatus();
        check(
            activeStatus.getBoolean("Active") && "RUNNING".equals(activeStatus.getString("IdleReason"))
                && activeStatus.getInteger("Duration") == 20
                && activeStatus.getInteger("Elapsed") == 1,
            "active batch exposes Active=true, IdleReason=RUNNING and exact duration/elapsed");

        set(machine, "totalTicks", 0);
        set(machine, "elapsed", 0);
        machine.getBaseMetaTileEntity()
            .setActive(false);
        set(machine, "lastOutputBlocked", true);
        mirror.invoke(machine);
        check(
            machine.mMaxProgresstime == 0 && machine.mProgresstime == 0,
            "blocked idle controller keeps mMaxProgresstime == 0");

        NBTTagCompound unpaid = new NBTTagCompound();
        machine.saveNBTData(unpaid);
        check(
            unpaid.getInteger("CenterDuration") == 0 && unpaid.getTagList("CenterItemOutputs", 10)
                .tagCount() == 0,
            "idle state is not saved as a paid batch or imaginary product");
        machine.loadNBTData(unpaid);
        check(
            get(machine, "planning") == null && machine.mMaxProgresstime == 0 && machine.mProgresstime == 0,
            "reloading idle state keeps progress zeroed with no transient planning");
        result.put(
            "snapshotAndSingleTickProgress",
            "independent module arrays; same-instance restore; single-tick progress/IdleReason invariants; "
                + "fluid split cap and multi-tank rollback consistency");
    }

    private static void singleTickFluidSnapshotAndRollback() throws Exception {
        Method split = method(CenterHatchIO.class, "splitFluidSnapshot", List.class, List.class, int.class);
        FluidStack water = new FluidStack(FluidRegistry.WATER, 1);
        FluidStack tagged = water.copy();
        tagged.tag = new NBTTagCompound();
        tagged.tag.setString("kind", "booster");

        FluidStack[] snapshots = (FluidStack[]) split
            .invoke(null, Arrays.asList(water, tagged), Arrays.asList(Long.MAX_VALUE, 123L), 8);
        long booster = 0;
        for (FluidStack stack : snapshots) if (stack.isFluidEqual(tagged)) booster += stack.amount;
        check(
            snapshots.length == 8 && booster == 123,
            "a full long water network cannot hide later booster identities within the fragment cap");

        FluidStack[] bill = (FluidStack[]) split
            .invoke(null, Collections.singletonList(water), Collections.singletonList(227343750000L), 2048);
        long total = 0;
        for (FluidStack stack : bill) total += stack.amount;
        check(
            bill.length == 106 && total == 227343750000L,
            "one ME source snapshots the full long batch with exact int fragments");

        // Multi-tank aggregation and lossless rollback consistency via CenterHatchIO.
        var w = world();
        CountingInput tankA = new CountingInput();
        CountingInput tankB = new CountingInput();
        CountingInput tankC = new CountingInput();
        for (CountingInput tank : Arrays.asList(tankA, tankB, tankC)) {
            var tile = new gregtech.api.metatileentity.BaseMetaTileEntity();
            tile.setWorldObj(w);
            tank.setBaseMetaTileEntity(tile);
        }
        tankA.mFluid = new FluidStack(FluidRegistry.WATER, 400);
        tankB.mFluid = new FluidStack(FluidRegistry.WATER, 600);
        FluidStack taggedCopy = tagged.copy();
        taggedCopy.amount = 150;
        tankC.mFluid = taggedCopy;

        CenterHatchIO.InputSnapshot snapshot = CenterHatchIO.captureSnapshot(
            Collections.emptyList(),
            Arrays.asList(tankA, tankB, tankC),
            Collections.emptyList(),
            null,
            null);
        check(
            snapshot.fluids().length == 3,
            "multi-tank single-tick capture preserves all physical tank fluid entries");

        CenterPlanner.Batch batch = (CenterPlanner.Batch) unsafe.allocateInstance(CenterPlanner.Batch.class);
        set(batch, "consumed", Collections.emptyList());
        FluidStack needTagged = tagged.copy();
        needTagged.amount = 100;
        set(batch, "consumedFluids", Arrays.asList(new FluidStack(FluidRegistry.WATER, 850), needTagged));
        set(batch, "outputs", Collections.emptyList());

        List<CenterPhase2Logic.DebitOperation> ops = snapshot.buildAtomicDebits(batch);
        check(
            ops != null && ops.size() == 3,
            "multi-tank aggregation splits 850 water across two tanks and isolates tagged booster");
        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(ops);
        check(
            outcome.committed && tankA.getFluid() == null
                && tankB.getFluid().amount == 150
                && tankC.getFluid().amount == 50,
            "multi-tank atomic commit drains exact aggregated amounts");
        check(
            CenterHatchIO.InputSnapshot.rollbackOperations(ops) && tankA.getFluid().amount == 400
                && tankB.getFluid().amount == 600
                && tankC.getFluid().amount == 150
                && tankC.getFluid()
                    .isFluidEqual(tagged),
            "multi-tank rollback restores exact original quantities and NBT across all tanks");
    }

    private static void linearFluidReservation() throws Exception {
        Class<?> slot = nested(MTEMineralIntegrationCenter.class, "FluidSlot");
        Method reserve = method(
            MTEMineralIntegrationCenter.class,
            "reserveFrom",
            List.class,
            FluidStack.class,
            Map.class,
            int.class);
        List<Object> slots = new ArrayList<>();
        List<CountingInput> tanks = new ArrayList<>();
        for (int i = 0; i < 32; i++) {
            CountingInput tank = new CountingInput();
            var tile = new gregtech.api.metatileentity.BaseMetaTileEntity();
            tile.setWorldObj(world());
            tank.setBaseMetaTileEntity(tile);
            tank.mFluid = new FluidStack(FluidRegistry.WATER, 1000);
            tanks.add(tank);
            slots.add(construct(slot, new Class<?>[] { MTEHatch.class }, tank));
        }
        Map<Object, Integer> debits = new IdentityHashMap<>();
        int cursor = 0;
        for (int i = 0; i < 32; i++) {
            cursor = (Integer) reserve.invoke(null, slots, new FluidStack(FluidRegistry.WATER, 1000), debits, cursor);
            check(cursor >= 0, "split same-fluid requirements reserve all actual stock");
        }
        check(
            debits.size() == 32 && debits.values()
                .stream()
                .allMatch(amount -> amount == 1000),
            "continued reservations preserve exact per-tank debits");
        check(
            tanks.stream()
                .mapToInt(tank -> tank.reads)
                .sum() <= 64,
            "split fluid bills read tanks linearly instead of restarting at tank zero");
        FluidStack tagged = new FluidStack(FluidRegistry.WATER, 1);
        tagged.tag = new NBTTagCompound();
        tagged.tag.setString("variant", "different");
        check(
            (Integer) reserve.invoke(null, slots, tagged, debits, 0) == -1,
            "reservation still rejects different fluid tags");
        check(
            tanks.stream()
                .allMatch(tank -> tank.mFluid.amount == 1000),
            "reservations do not debit physical tanks before the atomic commit");
    }

    private static final class CountingInput extends MTEHatchInput {

        int reads;

        CountingInput() {
            super("center_reservation_contract", 1, new String[0], null);
        }

        @Override
        public FluidStack getFluid() {
            reads++;
            return super.getFluid();
        }
    }

    @SuppressWarnings("unchecked")
    private static void liveFluidViews() throws Exception {
        var world = world();
        MTEMineralIntegrationCenter machine = center(world);
        CountingInput tank = new CountingInput();
        var tile = new gregtech.api.metatileentity.BaseMetaTileEntity();
        tile.setWorldObj(world);
        tank.setBaseMetaTileEntity(tile);
        tank.mFluid = new FluidStack(FluidRegistry.WATER, 1000);
        ((List<MTEHatchInput>) get(machine, "mInputHatches")).add(tank);
        List<?> first = (List<?>) invoke(machine, "fluidSlots", new Class<?>[0]);
        check(
            first == invoke(machine, "fluidSlots", new Class<?>[0]),
            "stable fluid ports reuse wrappers without snapshotting fluid quantities");
        Object slot = first.get(0);
        Method read = method(slot.getClass(), "get");
        tank.mFluid = new FluidStack(FluidRegistry.WATER, 123);
        check(((FluidStack) read.invoke(slot)).amount == 123, "cached wrapper reads current native stock after refill");
        tank.setBaseMetaTileEntity(null);
        check(read.invoke(slot) == null, "cached wrapper cannot expose fluid from an invalid native hatch");
        tank.setBaseMetaTileEntity(tile);
        NBTTagCompound saved = new NBTTagCompound();
        machine.saveNBTData(saved);
        machine.loadNBTData(saved);
        check(get(machine, "inputFluidSlots") == null, "NBT restore drops all live port wrappers");
    }
}
