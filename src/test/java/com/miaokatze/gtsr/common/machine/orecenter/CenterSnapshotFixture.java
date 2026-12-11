// SPDX-License-Identifier: AGPL-3.0-only
package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.construct;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.invoke;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.method;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.nested;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInput;

/** Real production save/load, including the native NBT array ownership that originally broke same-instance fixtures. */
final class CenterSnapshotFixture {

    static void run() throws Exception {
        linearFluidReservation();
        liveFluidViews();
        boundedLongFluidIdentities();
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

        CenterPlanner.Session session = new CenterPlanner.Session(
            Collections.emptyList(),
            new ItemStack[0],
            new FluidStack[0],
            new int[CenterModule.values().length][3],
            0,
            1,
            32,
            0,
            0,
            123);
        set(machine, "planning", session);
        Method advance = method(MTEMineralIntegrationCenter.class, "advancePreparation", long.class);
        Method mirror = method(MTEMineralIntegrationCenter.class, "mirrorProgress");
        Method stage = method(MTEMineralIntegrationCenter.class, "workStage");
        for (long tick = 1; tick <= 10; tick++) {
            advance.invoke(machine, tick);
            advance.invoke(machine, tick);
            check(
                (Integer) get(machine, "preparationElapsed") == tick,
                "waiting recipe advances once per active server tick");
        }
        mirror.invoke(machine);
        check("species".equals(stage.invoke(machine)), "unfinished routing remains in the ore-type GUI stage");
        session.advance(64, Long.MAX_VALUE);
        check("quantity".equals(stage.invoke(machine)), "completed routing displays the quantity GUI stage");
        set(machine, "totalTicks", 20);
        set(machine, "elapsed", 1);
        check("processing".equals(stage.invoke(machine)), "paid work takes GUI priority over next-batch preparation");
        set(machine, "totalTicks", 0);
        set(machine, "elapsed", 0);
        check(
            machine.mMaxProgresstime == 10 && machine.mProgresstime == 9,
            "native waiting recipe progress stays below completion while a plan is unfinished");
        NBTTagCompound unpaid = new NBTTagCompound();
        machine.saveNBTData(unpaid);
        check(
            unpaid.getInteger("CenterDuration") == 0 && unpaid.getTagList("CenterItemOutputs", 10)
                .tagCount() == 0,
            "waiting progress is not saved as a paid batch or imaginary product");
        machine.loadNBTData(unpaid);
        check(
            get(machine, "planning") == null && (Integer) get(machine, "preparationElapsed") == 0,
            "unpaid preparation is safely recomputed after reload");
        result.put(
            "snapshotAndPreparation",
            "independent module arrays; same-instance restore; transient waiting recipe progress");
    }

    private static void boundedLongFluidIdentities() {
        FluidStack water = new FluidStack(FluidRegistry.WATER, 1);
        FluidStack tagged = water.copy();
        tagged.tag = new NBTTagCompound();
        tagged.tag.setString("kind", "booster");
        MTEMineralIntegrationCenter.FluidFragments staged = new MTEMineralIntegrationCenter.FluidFragments(
            java.util.Arrays.asList(water, tagged),
            java.util.Arrays.asList(Long.MAX_VALUE, 123L),
            8);
        check(!staged.advance(0) && staged.result.isEmpty(), "expired snapshot does not copy a fluid fragment");
        check(
            !staged.advance(Long.MAX_VALUE, 1) && staged.result.size() == 1,
            "fragment cursor pauses after the first identity");
        check(
            !staged.advance(Long.MAX_VALUE, 1) && staged.result.get(1)
                .isFluidEqual(tagged),
            "later fluid identity is kept before extra water quantities");
        check(
            staged.advance(Long.MAX_VALUE) && staged.result.size() == 8,
            "resuming the cursor fills the bounded fragment snapshot");
        FluidStack[] snapshots = MTEMineralIntegrationCenter.splitFluidSnapshot(
            java.util.Arrays.asList(water, tagged),
            java.util.Arrays.asList(Long.MAX_VALUE, 123L),
            8);
        long booster = 0;
        for (FluidStack stack : snapshots) if (stack.isFluidEqual(tagged)) booster += stack.amount;
        check(
            snapshots.length == 8 && booster == 123,
            "a full long water network cannot hide later booster identities");
        FluidStack[] bill = MTEMineralIntegrationCenter.splitFluidSnapshot(
            java.util.Collections.singletonList(water),
            java.util.Collections.singletonList(227343750000L),
            2048);
        long total = 0;
        for (FluidStack stack : bill) total += stack.amount;
        check(
            bill.length == 106 && total == 227343750000L,
            "one ME source snapshots the full long batch with exact int fragments");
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
