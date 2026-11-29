// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;

/** Hand-built bills isolate unpaid allocation and native payment; this is not recipe-planning acceptance. */
final class CenterAdmissionStagingFixture {

    private static final Class<?> OWNER = MTEMineralIntegrationCenter.class;
    private static final Class<?> ADMISSION = nested("Admission"), SLOT = nested("Slot"),
        FLUID_SLOT = nested("FluidSlot");

    static void run() throws Exception {
        sourceDiscoveryAndDefaultRoute();
        indexedPreparationAndNativePayment();
        boundedDemandMatching();
        finalLiveValidation();
        shortagesNeverPay();
        reloadDiscardsUnpaidAllocationAndRetainsFault();
        result.put(
            "unpaidAdmissionStaging",
            "hand-built payment bills only: index before bill, expired deadlines and 1024-unit resume, unchanged unpaid "
                + "stock, full native item/fluid take returns, live count/NBT/invalid-tile gates, shortage rejection, "
                + "reload discard and persistent partial-payment fault; no recipe or GUI acceptance");
    }

    @SuppressWarnings("unchecked")
    private static void sourceDiscoveryAndDefaultRoute() throws Exception {
        Fixture f = new Fixture();
        try {
            Class<?> base = gregtech.api.metatileentity.implementations.MTEMultiBlockBase.class;
            var itemPorts = base.getDeclaredField("mInputBusses");
            var fluidPorts = base.getDeclaredField("mInputHatches");
            itemPorts.setAccessible(true);
            fluidPorts.setAccessible(true);
            List<MTEHatchInputBus> buses = (List<MTEHatchInputBus>) itemPorts.get(f.machine);
            List<MTEHatchInput> tanks = (List<MTEHatchInput>) fluidPorts.get(f.machine);
            buses.add(f.bus);
            tanks.add(f.first);
            tanks.add(f.second);
            for (int i = 0; i < 8; i++) {
                var port = new MTEHatchInputBus("discovery_" + i, 2, new String[0], null);
                bind(port, f.world);
                buses.add(port);
            }
            Object staged = construct(ADMISSION, new Class<?>[] { OWNER }, f.machine);
            Class<?>[] limit = { long.class };
            check(!(Boolean) invoke(staged, "discoverSources", limit, 0L)
                && ((List<?>) get(staged, "slots")).isEmpty(), "expired discovery never enumerates a slot");
            check(!(Boolean) invoke(staged, "discoverSources", limit, Long.MAX_VALUE),
                "physical enumeration resumes after the slice work limit");
            check((Boolean) invoke(staged, "discoverSources", limit, Long.MAX_VALUE),
                "the same cursor completes remaining item and fluid sources");
            advance(staged, null, Long.MAX_VALUE);
            check(((List<?>) get(staged, "itemSnapshots")).size() == 2
                && ((List<?>) get(staged, "fluidSnapshots")).size() == 2, "discovery yields real ordered native stocks");
            f.unchanged("staged enumeration, stock indexing and preparation do not pay");
            int[] grades = new int[CenterModule.values().length];
            grades[CenterModule.CRUSHER.ordinal()] = 1;
            var dry = f.machine.defaultGraphs(grades);
            check(dry == f.machine.defaultGraphs(grades.clone()), "unchanged default routing reuses the compiled graph");
            grades[CenterModule.WASHER.ordinal()] = 1;
            var wet = f.machine.defaultGraphs(grades);
            check(wet != dry && wet.get(0).nodes.size() == 2, "a new routing capability builds a different default graph");
            grades[CenterModule.CRUSHER.ordinal()] = 0;
            check(f.machine.defaultGraphs(grades).isEmpty(), "absent crushing capability does not reuse a live default");
        } finally {
            CenterClaims.unload(f.world);
        }
    }

    private static void indexedPreparationAndNativePayment() throws Exception {
        Fixture f = new Fixture();
        try {
            advance(f.admission, null, 0);
            check(
                (Integer) get(f.admission, "phase") == 0 && (Integer) get(f.admission, "cursor") == 0,
                "expired admission deadline does not start indexing");
            advance(f.admission, null, Long.MAX_VALUE);
            check(
                (Integer) get(f.admission, "phase") == 2 && get(f.admission, "batch") == null,
                "source indexing finishes before an explicit bill exists");
            check(
                map(f.admission, "debits").isEmpty() && map(f.admission, "ingredients").isEmpty(),
                "indexing alone cannot allocate or pay a bill");
            f.unchanged("indexing preserves all physical sources");
            CenterPlanner.Batch bill = bill(
                Arrays.asList(tagged(6, "ore")),
                Arrays.asList(water(70, "process"), water(10, "process")));
            advance(f.admission, bill, 0);
            check(
                get(f.admission, "batch") == bill && !ready(f.admission) && map(f.admission, "debits").isEmpty(),
                "expired matching deadline binds the bill but defers allocation");
            finish(f.admission, bill);
            check(validate(f.admission), "indexed bill is ready and live sources validate");
            check(
                map(f.admission, "debits").size() == 2 && map(f.admission, "ingredients").size() == 2,
                "one bill combines native slots and repeated fluid demands without double allocation");
            f.unchanged("ready unpaid bill has not taken items or fluids");
            int items = 0, fluids = 0;
            for (var debit : map(f.admission, "debits").entrySet()) {
                int actual = (Integer) invoke(debit.getKey(), "take", new Class<?>[] { int.class }, debit.getValue());
                check(actual == debit.getValue(), "native decrStackSize returns the exact prepared item debit");
                items += actual;
            }
            for (var debit : longMap(f.admission, "ingredients").entrySet()) {
                long actual = (Long) invoke(
                    debit.getKey(),
                    "takeLong",
                    new Class<?>[] { long.class },
                    debit.getValue()
                        .longValue());
                check(
                    actual == debit.getValue()
                        .longValue(),
                    "native drain returns the exact prepared fluid debit");
                fluids += actual;
            }
            check(
                items == 6 && fluids == 80
                    && f.bus.getStackInSlot(0) == null
                    && f.bus.getStackInSlot(1).stackSize == 2
                    && f.first.getFluid() == null
                    && f.second.getFluid().amount == 20,
                "native payment empties exact sources and preserves remainders");
            check(!validate(f.admission), "a paid allocation cannot validate against already-depleted stock");
        } finally {
            CenterClaims.unload(f.world);
        }
    }

    private static void boundedDemandMatching() throws Exception {
        Fixture f = new Fixture();
        try {
            f.bus.setInventorySlotContents(0, tagged(2048, "ore"));
            f.bus.setInventorySlotContents(1, null);
            advance(f.admission, null, Long.MAX_VALUE);
            List<ItemStack> demands = new ArrayList<>();
            for (int i = 0; i < 1100; i++) demands.add(tagged(1, "ore"));
            CenterPlanner.Batch bill = bill(demands, Collections.emptyList());
            advance(f.admission, bill, Long.MAX_VALUE);
            check(
                !ready(f.admission) && (Integer) get(f.admission, "phase") == 2
                    && (Integer) get(f.admission, "demandCursor") <= 1024,
                "one admission advance cannot consume more than its 1024 matching units");
            int cursor = (Integer) get(f.admission, "demandCursor");
            advance(f.admission, bill, 0);
            check(
                (Integer) get(f.admission, "demandCursor") == cursor,
                "expired deadline preserves the partially matched bill cursor");
            finish(f.admission, bill);
            check(
                validate(f.admission) && map(f.admission, "debits").values()
                    .stream()
                    .mapToInt(Integer::intValue)
                    .sum() == 1100,
                "resumed matching produces the same exact debit as the full hand-built bill");
            check(
                f.bus.getStackInSlot(0).stackSize == 2048 && f.first.getFluid().amount == 30,
                "multi-call matching and product preparation still leave sources unpaid");
        } finally {
            CenterClaims.unload(f.world);
        }
    }

    private static void finalLiveValidation() throws Exception {
        Fixture f = new Fixture();
        try {
            CenterPlanner.Batch bill = bill(Arrays.asList(tagged(6, "ore")), Arrays.asList(water(80, "process")));
            finish(f.admission, bill);
            f.bus.setInventorySlotContents(0, tagged(20, "ore"));
            f.first.setFillableStack(water(200, "process"));
            check(validate(f.admission), "increased live quantities do not invalidate an otherwise sufficient bill");
            f.bus.getStackInSlot(0)
                .getTagCompound()
                .setString("origin", "different");
            check(!validate(f.admission), "same item and metadata with different live NBT rejects the old bill");
            f.bus.setInventorySlotContents(0, tagged(2, "ore"));
            check(!validate(f.admission), "a source below its allocated debit rejects payment");
            f.bus.setInventorySlotContents(0, tagged(20, "ore"));
            f.bus.setInventorySlotContents(1, new ItemStack(Items.gold_ingot, 20));
            check(!validate(f.admission), "replacement of a second allocated slot rejects payment");
            f.bus.setInventorySlotContents(1, tagged(20, "ore"));
            f.first.setFillableStack(water(200, "different"));
            check(!validate(f.admission), "same fluid with different live NBT rejects the old bill");
            f.first.setFillableStack(water(29, "process"));
            check(!validate(f.admission), "a fluid source below its allocated debit rejects payment");
            f.first.setFillableStack(new FluidStack(FluidRegistry.LAVA, 200));
            check(!validate(f.admission), "live fluid replacement rejects payment");
            f.first.setFillableStack(null);
            check(!validate(f.admission), "a fluid source emptied after preparation rejects payment");
            f.first.setFillableStack(water(200, "process"));
            check(validate(f.admission), "restored sufficient exact sources validate again without a payment");
            ((BaseMetaTileEntity) f.first.getBaseMetaTileEntity()).invalidate();
            check(!validate(f.admission), "an invalid native fluid tile cannot supply a prepared debit");
        } finally {
            CenterClaims.unload(f.world);
        }
        Fixture itemInvalid = new Fixture();
        try {
            finish(itemInvalid.admission, bill(Arrays.asList(tagged(6, "ore")), Collections.emptyList()));
            ((BaseMetaTileEntity) itemInvalid.bus.getBaseMetaTileEntity()).invalidate();
            check(!validate(itemInvalid.admission), "an invalid native item tile cannot supply a prepared debit");
        } finally {
            CenterClaims.unload(itemInvalid.world);
        }
        Fixture duringIndex = new Fixture();
        try {
            advance(duringIndex.admission, null, Long.MAX_VALUE);
            duringIndex.bus.getStackInSlot(0)
                .getTagCompound()
                .setString("origin", "changed-after-index");
            advance(
                duringIndex.admission,
                bill(Arrays.asList(tagged(6, "ore")), Collections.emptyList()),
                Long.MAX_VALUE);
            check(
                (Boolean) get(duringIndex.admission, "failed")
                    || ready(duringIndex.admission) && !validate(duringIndex.admission),
                "NBT changed after indexing is rejected during matching or the final live check");
        } finally {
            CenterClaims.unload(duringIndex.world);
        }
        Fixture replacedOwner = new Fixture();
        try {
            finish(replacedOwner.admission, bill(Arrays.asList(tagged(6, "ore")), Collections.emptyList()));
            IGregTechTileEntity sameTile = replacedOwner.bus.getBaseMetaTileEntity();
            MTEHatchInputBus replacement = new MTEHatchInputBus("admission_replacement", 1, new String[0], null);
            replacement.setBaseMetaTileEntity(sameTile);
            replacement.setInventorySlotContents(0, tagged(3, "ore"));
            replacement.setInventorySlotContents(1, tagged(5, "ore"));
            check(
                replacement.isValid() && sameTile.getMetaTileEntity() == replacement,
                "replacement fixture retains a live native tile with a new valid inventory owner");
            check(
                !validate(replacedOwner.admission),
                "same tile and matching stock cannot authorize an allocation owned by its previous meta tile");
            check(
                replacedOwner.bus.getStackInSlot(0).stackSize == 3 && replacedOwner.bus.getStackInSlot(1).stackSize == 5
                    && replacement.getStackInSlot(0).stackSize == 3
                    && replacement.getStackInSlot(1).stackSize == 5,
                "owner replacement rejection leaves both old and new native inventories untouched");
        } finally {
            CenterClaims.unload(replacedOwner.world);
        }
    }

    private static void shortagesNeverPay() throws Exception {
        for (boolean fluidShortage : new boolean[] { false, true }) {
            Fixture f = new Fixture();
            try {
                CenterPlanner.Batch bill = bill(
                    Arrays.asList(tagged(fluidShortage ? 6 : 9, "ore")),
                    Arrays.asList(water(fluidShortage ? 101 : 80, "process")));
                advance(f.admission, bill, Long.MAX_VALUE);
                check(
                    (Boolean) get(f.admission, "failed") && !ready(f.admission),
                    "insufficient " + (fluidShortage ? "fluid" : "item") + " stock rejects the unpaid allocation");
                f.unchanged("allocation failure leaves every original source untouched");
            } finally {
                CenterClaims.unload(f.world);
            }
        }
    }

    private static void reloadDiscardsUnpaidAllocationAndRetainsFault() throws Exception {
        Fixture f = new Fixture();
        try {
            finish(f.admission, bill(Arrays.asList(tagged(6, "ore")), Arrays.asList(water(80, "process"))));
            set(f.machine, "admission", f.admission);
            NBTTagCompound saved = new NBTTagCompound();
            f.machine.saveNBTData(saved);
            f.machine.loadNBTData(saved);
            check(
                get(f.machine, "admission") == null && get(f.machine, "planning") == null
                    && get(f.machine, "paidOutput") == null
                    && f.machine.mOutputItems == null,
                "same-controller reload discards unpaid allocation, planning and prepared output");
            MTEMineralIntegrationCenter loaded = center(f.world);
            loaded.loadNBTData(saved);
            check(
                get(loaded, "admission") == null && get(loaded, "planning") == null && loaded.mOutputItems == null,
                "fresh-controller reload cannot restore or publish an unpaid bill");
            f.unchanged("reloading unpaid preparation cannot debit fixture sources");

            NBTTagCompound fault = new NBTTagCompound();
            fault.setString("Reason", "item");
            fault.setInteger("ActualAtFailure", 2);
            fault.setLong("Sequence", 7);
            NBTTagList receipts = new NBTTagList();
            NBTTagCompound receipt = tagged(3, "ore").writeToNBT(new NBTTagCompound());
            receipt.setInteger("Requested", 3);
            receipt.setInteger("Paid", 2);
            receipts.appendTag(receipt);
            fault.setTag("Items", receipts);
            set(loaded, "admissionFault", fault);
            NBTTagCompound withFault = new NBTTagCompound();
            loaded.saveNBTData(withFault);
            check(
                withFault.getCompoundTag("CenterAdmissionFault")
                    .equals(fault),
                "partial-payment fault saves its exact observed quantities and identities");
            MTEMineralIntegrationCenter recovered = center(f.world);
            recovered.loadNBTData(withFault);
            check(fault.equals(get(recovered, "admissionFault")), "partial-payment fault survives reload unchanged");
            withFault.getCompoundTag("CenterAdmissionFault")
                .setString("Reason", "caller-mutated");
            check(fault.equals(get(recovered, "admissionFault")), "loaded fault does not alias caller-owned NBT");
            invoke(
                recovered,
                "tickBatch",
                new Class<?>[] { IGregTechTileEntity.class, long.class },
                recovered.getBaseMetaTileEntity(),
                1L);
            check(
                fault.equals(get(recovered, "admissionFault")) && recovered.mOutputItems == null,
                "natural batch entry preserves the fault and cannot publish unpaid outputs");
            NBTTagCompound resaved = new NBTTagCompound();
            recovered.saveNBTData(resaved);
            check(
                fault.equals(resaved.getCompoundTag("CenterAdmissionFault")),
                "a fault remains serializable after automatic batch entry");
            f.unchanged("a restored payment fault cannot replay physical debits");
        } finally {
            CenterClaims.unload(f.world);
        }
    }

    private static CenterPlanner.Batch bill(List<ItemStack> items, List<FluidStack> fluids) throws Exception {
        CenterPlanner.Batch batch = (CenterPlanner.Batch) unsafe.allocateInstance(CenterPlanner.Batch.class);
        set(batch, "consumed", items);
        set(batch, "consumedFluids", fluids);
        set(batch, "outputs", Arrays.asList(new ItemStack(Items.iron_ingot, 2)));
        return batch;
    }

    private static ItemStack tagged(int amount, String origin) {
        ItemStack item = new ItemStack(Items.iron_ingot, amount);
        item.setTagCompound(new NBTTagCompound());
        item.getTagCompound()
            .setString("origin", origin);
        return item;
    }

    private static FluidStack water(int amount, String origin) {
        FluidStack fluid = new FluidStack(FluidRegistry.WATER, amount);
        fluid.tag = new NBTTagCompound();
        fluid.tag.setString("origin", origin);
        return fluid;
    }

    private static Class<?> nested(String name) {
        try {
            return Class.forName(OWNER.getName() + "$" + name);
        } catch (ClassNotFoundException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static Object construct(Class<?> type, Class<?>[] parameters, Object... args) throws Exception {
        Constructor<?> constructor = type.getDeclaredConstructor(parameters);
        constructor.setAccessible(true);
        return constructor.newInstance(args);
    }

    private static Object invoke(Object target, String name, Class<?>[] parameters, Object... args) throws Exception {
        Method method = target.getClass()
            .getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method.invoke(target, args);
    }

    @SuppressWarnings("unchecked")
    private static Map<Object, Integer> map(Object target, String name) throws Exception {
        return (Map<Object, Integer>) get(target, name);
    }

    @SuppressWarnings("unchecked")
    private static Map<Object, Long> longMap(Object target, String name) throws Exception {
        return (Map<Object, Long>) get(target, name);
    }

    private static void advance(Object admission, CenterPlanner.Batch bill, long deadline) throws Exception {
        invoke(admission, "advance", new Class<?>[] { CenterPlanner.Batch.class, long.class }, bill, deadline);
    }

    private static boolean ready(Object admission) throws Exception {
        return (Boolean) invoke(admission, "ready", new Class<?>[0]);
    }

    private static boolean validate(Object admission) throws Exception {
        return (Boolean) invoke(admission, "validate", new Class<?>[0]);
    }

    private static void finish(Object admission, CenterPlanner.Batch bill) throws Exception {
        for (int i = 0; i < 8 && !ready(admission) && !(Boolean) get(admission, "failed"); i++)
            advance(admission, bill, Long.MAX_VALUE);
        check(ready(admission), "bounded fixture bill allocation completes without failure");
    }

    private static BaseMetaTileEntity bind(MetaTileEntity hatch, SparseWorld world) {
        BaseMetaTileEntity tile = new BaseMetaTileEntity();
        tile.setWorldObj(world);
        tile.yCoord = 80;
        hatch.setBaseMetaTileEntity(tile);
        check(hatch.isValid(), "admission fixture uses native inventory/fluid methods on a live base tile");
        return tile;
    }

    private static final class Fixture {

        final SparseWorld world;
        final MTEMineralIntegrationCenter machine;
        final MTEHatchInputBus bus;
        final MTEHatchInput first, second;
        final Object admission;

        Fixture() throws Exception {
            world = world();
            machine = center(world);
            bus = new MTEHatchInputBus("admission_input", 1, new String[0], null);
            first = new MTEHatchInput("admission_fluid_a", 1, new String[0], null);
            second = new MTEHatchInput("admission_fluid_b", 1, new String[0], null);
            BaseMetaTileEntity inputTile = bind(bus, world);
            bind(first, world);
            bind(second, world);
            bus.setInventorySlotContents(0, tagged(3, "ore"));
            bus.setInventorySlotContents(1, tagged(5, "ore"));
            first.setFillableStack(water(30, "process"));
            second.setFillableStack(water(70, "process"));
            List<Object> slots = Arrays.asList(
                construct(SLOT, new Class<?>[] { IGregTechTileEntity.class, int.class }, inputTile, 0),
                construct(SLOT, new Class<?>[] { IGregTechTileEntity.class, int.class }, inputTile, 1));
            List<Object> tanks = Arrays.asList(
                construct(FLUID_SLOT, new Class<?>[] { MTEHatch.class }, first),
                construct(FLUID_SLOT, new Class<?>[] { MTEHatch.class }, second));
            admission = construct(ADMISSION, new Class<?>[] { OWNER, List.class, List.class }, machine, slots, tanks);
        }

        void unchanged(String label) {
            check(
                ItemStack.areItemStacksEqual(bus.getStackInSlot(0), tagged(3, "ore"))
                    && ItemStack.areItemStacksEqual(bus.getStackInSlot(1), tagged(5, "ore"))
                    && first.getFluid() != null
                    && first.getFluid().amount == 30
                    && first.getFluid()
                        .isFluidEqual(water(30, "process"))
                    && second.getFluid() != null
                    && second.getFluid().amount == 70
                    && second.getFluid()
                        .isFluidEqual(water(70, "process")),
                label);
        }
    }
}
