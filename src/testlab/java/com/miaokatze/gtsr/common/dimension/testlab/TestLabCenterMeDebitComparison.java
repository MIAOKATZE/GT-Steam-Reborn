// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;

import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;

import gregtech.api.util.GTUtility.ItemId;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;

/** Item-only native call-path comparison after scored business/timing have ended; no recipe or full-machine score. */
final class TestLabCenterMeDebitComparison {

    private static final int ROUNDS = 12;
    private static final String[] PATHS = { "GT_NATIVE_RECIPE_WINDOW", "PRODUCTION_ME_SLOT" };
    private final MTEMineralIntegrationCenter center;
    private final List<MTEHatchInputBusME> buses;
    private final List<ItemStack> ores;
    private final TestLabCenterMeNetwork network;
    private final int amount;
    private final Method itemSlots;
    private final Field nativeSlots = field(MTEHatchInputBusME.class, "slots");
    private final Field processing = field(MTEHatchInputBusME.class, "processingRecipe");
    private final Field activity = field(MTEHatchInputBusME.class, "cachedActivity");
    private final MethodHandle get, take;
    private final List<Map<String, Object>> samples = new ArrayList<>();
    private final Map<String, Object> reserveCleanup = new LinkedHashMap<>();
    private int invocation;
    private boolean failed;

    TestLabCenterMeDebitComparison(MTEMineralIntegrationCenter center, List<MTEHatchInputBusME> buses,
        List<ItemStack> ores, TestLabCenterMeNetwork network, int amount) throws ReflectiveOperationException {
        this.center = center;
        this.buses = new ArrayList<>(buses);
        this.ores = new ArrayList<>(ores);
        this.network = network;
        this.amount = amount;
        Class<?> owner = MTEMineralIntegrationCenter.class;
        Class<?> me = Class.forName(owner.getName() + "$MeSlot");
        itemSlots = method(owner, "itemSlots");
        get = MethodHandles.lookup()
            .unreflect(method(me, "get"))
            .asType(MethodType.methodType(ItemStack.class, Object.class));
        take = MethodHandles.lookup()
            .unreflect(method(me, "take", int.class))
            .asType(MethodType.methodType(int.class, Object.class, int.class));
    }

    /** One complete native payment window stays inside this one main-thread callback. */
    Map<String, Object> tick() {
        if (failed || invocation == ROUNDS * PATHS.length) return report();
        int round = invocation / PATHS.length, order = invocation % PATHS.length;
        int path = (round & 1) == 0 ? order : PATHS.length - 1 - order;
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("round", round + 1);
        row.put("order", order + 1);
        row.put("path", PATHS[path]);
        row.put(
            "worldTick",
            center.getBaseMetaTileEntity()
                .getWorld()
                .getTotalWorldTime());
        List<BusState> saved = new ArrayList<>();
        try {
            require(
                !center.getBaseMetaTileEntity()
                    .isAllowedToWork(),
                "Comparison requires the scored controller to be disabled");
            for (MTEHatchInputBusME bus : buses) saved.add(new BusState(bus));
            long supplyAt = System.nanoTime();
            for (ItemStack ore : ores) network.supplyItem(ore, 2L * amount);
            row.put("probeSupplyNanosExcluded", System.nanoTime() - supplyAt);
            Map<String, Long> before = network.inputItems();
            require(
                before.size() == 256 && ores.size() == 256 && buses.size() == 16,
                "Comparison requires the same 256-ore, 16-bus fixture");
            for (ItemStack ore : ores) require(
                before.getOrDefault(TestLabCenterSaturation.key(ore), 0L) == 2L * amount,
                "Native ME supply must contain the equal comparison bill plus one reserved batch");
            network.verifyInputCells();
            row.put("actualMonitorBefore", before);
            if (path == 0) nativeWindow(row);
            else production(row);
            row.put(
                "totalMeasuredPathNanos",
                ((Number) row.get("endpointPreparationNanos")).longValue()
                    + ((Number) row.get("simulationValidationNanos")).longValue()
                    + ((Number) row.get("actualDebitNanos")).longValue());
            Map<String, Long> after = network.inputItems();
            row.put("actualMonitorAfter", after);
            require(after.size() == ores.size(), "Comparison payment changed the native ME ore identity set");
            for (ItemStack ore : ores) require(
                after.getOrDefault(TestLabCenterSaturation.key(ore), 0L) == amount,
                "Comparison path did not debit exactly one bill while retaining its reserved batch");
            network.verifyInputCells();
            row.put("paidRoots", (long) ores.size() * amount);
            row.put("retainedReserveRoots", (long) ores.size() * amount);
            row.put("cellNbtMatchesMonitor", true);
            row.put("status", "PASS");
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError) throw (VirtualMachineError) failure;
            if (failure instanceof ThreadDeath) throw (ThreadDeath) failure;
            failed = true;
            row.put("status", "FAIL");
            row.put("error", failure.toString());
            try {
                row.put("actualMonitorAfterFailure", network.inputItems());
            } catch (RuntimeException unavailable) {
                row.put("monitorReadFailure", unavailable.toString());
            }
        } finally {
            boolean restored = true;
            for (int i = 0; i < saved.size(); i++) try {
                saved.get(i)
                    .restore();
            } catch (ReflectiveOperationException | RuntimeException failure) {
                failed = true;
                restored = false;
                row.put("status", "FAIL");
                row.put("restoreErrorBus" + i, failure.toString());
            }
            row.put("nativeConfigurationPhysicalSlotsAndWindowsRestored", restored);
            samples.add(row);
            invocation++;
        }
        if (!failed && invocation == ROUNDS * PATHS.length) cleanupReserve();
        return failed || invocation == ROUNDS * PATHS.length ? report() : null;
    }

    private void cleanupReserve() {
        long at = System.nanoTime();
        reserveCleanup.put("scope", "OWNED_PROBE_RESERVE_REMOVAL_EXCLUDED_FROM_PAYMENT_AND_PATH_TIMING");
        try {
            Map<String, Long> before = network.inputItems();
            reserveCleanup.put("actualReserveBeforeRemoval", before);
            require(before.size() == ores.size(), "Final diagnostic reserve lost an ore identity");
            for (ItemStack ore : ores) require(
                before.getOrDefault(TestLabCenterSaturation.key(ore), 0L) == amount,
                "Final diagnostic reserve differs from its one owned batch");
            network.verifyInputCells();
            Map<String, Long> removed = network.removeUnusedInput();
            reserveCleanup.put("actualRemovedReserve", removed);
            require(removed.equals(before), "Native probe reserve collection did not match the owned reserve");
            Map<String, Long> after = network.inputItems();
            reserveCleanup.put("actualMonitorAfterRemoval", after);
            require(after.isEmpty(), "Native probe reserve collection left unexpected ME stock");
            network.verifyInputCells();
            reserveCleanup.put("removedReserveRoots", (long) ores.size() * amount);
            reserveCleanup.put("cellNbtMatchesMonitor", true);
            reserveCleanup.put("status", "PASS");
        } catch (RuntimeException failure) {
            failed = true;
            reserveCleanup.put("status", "FAIL");
            reserveCleanup.put("error", failure.toString());
            try {
                reserveCleanup.put("actualMonitorRemainingAfterFailure", network.inputItems());
            } catch (RuntimeException unavailable) {
                reserveCleanup.put("monitorReadFailure", unavailable.toString());
            }
        } finally {
            reserveCleanup.put("excludedCleanupNanos", System.nanoTime() - at);
        }
    }

    private void nativeWindow(Map<String, Object> row) throws Throwable {
        boolean[] opened = new boolean[buses.size()], endAttempted = new boolean[buses.size()];
        int starts = 0, ends = 0;
        long worldTick = center.getBaseMetaTileEntity()
            .getWorld()
            .getTotalWorldTime();
        try {
            long at = System.nanoTime();
            for (int i = 0; i < buses.size(); i++) {
                opened[i] = true;
                starts++;
                buses.get(i)
                    .startRecipeProcessing();
            }
            row.put("endpointPreparationNanos", System.nanoTime() - at);
            at = System.nanoTime();
            int oreIndex = 0;
            for (MTEHatchInputBusME bus : buses) for (int slot = 0; slot < MTEHatchInputBusME.SLOT_COUNT; slot++) {
                ItemStack shadow = bus.getStackInSlot(slot), ore = ores.get(oreIndex++);
                require(
                    shadow != null && shadow.stackSize == 2L * amount
                        && shadow.isItemEqual(ore)
                        && ItemStack.areItemStackTagsEqual(shadow, ore),
                    "Native recipe-window shadow differs from the two-batch stock");
            }
            require(oreIndex == 256, "Native window omitted a configured ore");
            for (MTEHatchInputBusME bus : buses) for (int slot = 0; slot < MTEHatchInputBusME.SLOT_COUNT; slot++)
                bus.getStackInSlot(slot).stackSize -= amount;
            row.put("simulationValidationNanos", System.nanoTime() - at);
            at = System.nanoTime();
            for (int i = 0; i < buses.size(); i++) {
                endAttempted[i] = true; // A throwing/partial native end must never be paid a second time.
                ends++;
                require(
                    buses.get(i)
                        .endRecipeProcessing(center)
                        .wasSuccessful(),
                    "Native recipe-window extraction failed");
            }
            row.put("actualDebitNanos", System.nanoTime() - at);
        } finally {
            for (int i = 0; i < buses.size(); i++) if (opened[i] && !endAttempted[i]) {
                MTEHatchInputBusME bus = buses.get(i);
                // Cancel only unattempted bills before closing; retain actual partial payment evidence on failure.
                try {
                    for (MTEHatchInputBusME.Slot slot : (MTEHatchInputBusME.Slot[]) nativeSlots.get(bus))
                        if (slot != null && slot.extracted != null) slot.extracted.stackSize = slot.extractedAmount;
                    endAttempted[i] = true;
                    ends++;
                    bus.endRecipeProcessing(center);
                } catch (RuntimeException | ReflectiveOperationException closingFailure) {
                    row.put("nativeCancellationFailureBus" + i, closingFailure.toString());
                }
            }
            row.put("nativeStartAttempts", starts);
            row.put("nativeEndAttempts", ends);
            row.put("nativeWindowStartWorldTick", worldTick);
            row.put(
                "nativeWindowEndWorldTick",
                center.getBaseMetaTileEntity()
                    .getWorld()
                    .getTotalWorldTime());
            require(
                starts == ends && worldTick == center.getBaseMetaTileEntity()
                    .getWorld()
                    .getTotalWorldTime(),
                "Every native window must close exactly once within its opening world tick");
        }
    }

    private void production(Map<String, Object> row) throws Throwable {
        long oracleAt = System.nanoTime();
        Map<ItemId, ItemStack> expected = new LinkedHashMap<>();
        for (ItemStack ore : ores) require(
            expected.put(ItemId.create(ore), ore) == null,
            "Expected comparison bill contains a duplicate complete ore identity");
        row.put("expectedIdentityOraclePreparationNanosExcluded", System.nanoTime() - oracleAt);
        long at = System.nanoTime();
        List<Object> slots = new ArrayList<>();
        for (Object slot : (List<?>) itemSlots.invoke(center)) if (slot.getClass()
            .getSimpleName()
            .equals("MeSlot")) slots.add(slot);
        require(slots.size() == 256, "Production endpoint discovery did not retain all 256 ME identities");
        row.put("endpointPreparationNanos", System.nanoTime() - at);
        at = System.nanoTime();
        for (Object slot : slots) {
            ItemStack live = (ItemStack) get.invokeExact(slot);
            ItemStack ore = live == null ? null : expected.remove(ItemId.create(live));
            require(
                live != null && ore != null
                    && live.stackSize == 2L * amount
                    && live.isItemEqual(ore)
                    && ItemStack.areItemStackTagsEqual(live, ore),
                "Production MeSlot simulation differs from the two-batch stock");
        }
        require(expected.isEmpty(), "Production MeSlot simulation omitted an expected complete ore identity");
        row.put("simulationValidationNanos", System.nanoTime() - at);
        row.put("simulationValidationIncludesDiagnosticIdentityLookup", true);
        at = System.nanoTime();
        for (Object slot : slots)
            require((int) take.invokeExact(slot, amount) == amount, "Production MeSlot item payment was partial");
        row.put("actualDebitNanos", System.nanoTime() - at);
        row.put("reflectiveItemSlotsDiscoveryCalls", 1);
        row.put("methodHandleSimulationCalls", slots.size());
        row.put("methodHandleDebitCalls", slots.size());
    }

    private Map<String, Object> report() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("scope", "DIAGNOSTIC_NATIVE_COMPARISON");
        result.put("status", failed ? "FAIL" : "PASS");
        result.put("rounds", ROUNDS);
        result.put("requestedInvocationsPerPath", ROUNDS);
        result.put("pathsPerRound", Arrays.asList(PATHS));
        result.put("invocationsCompleted", invocation);
        result.put("oreIdentitiesPerInvocation", ores.size());
        result.put("debitPerIdentity", amount);
        result.put("stockBeforePerIdentity", 2L * amount);
        result.put("retainedReservePerIdentity", amount);
        result.put("expectedRetainedReserveRoots", (long) ores.size() * amount);
        if (reserveCleanup.isEmpty()) reserveCleanup.put("status", "SKIPPED_AFTER_PAYMENT_FAILURE");
        result.put("reserveCleanup", reserveCleanup);
        result.put(
            "inventoryPolicy",
            "every path starts with two batches and pays one; all 256 identities remain present during every measured extraction. The final owned reserve is collected separately only after all payments pass");
        result.put("requestedDiagnosticPaidRoots", (long) ROUNDS * PATHS.length * ores.size() * amount);
        result.put(
            "successfulDiagnosticPaidRoots",
            samples.stream()
                .filter(row -> "PASS".equals(row.get("status")))
                .count() * ores.size()
                * amount);
        result.put("excludedFromScoredBusinessPaymentsAndTiming", true);
        result.put("samples", samples);
        result.put(
            "boundary",
            "item payment call paths only; the explicit MeSlot.get SIMULATE loop is not CenterHatchIO single-tick debit, recipe/output-capacity admission, full controller or server performance acceptance");
        result.put(
            "timingPolicy",
            "scored timing is closed before this diagnostic; monitor/cell receipts, supply and control-state capture/restore are excluded; cached method-handle private calls are included without overhead subtraction");
        result.put(
            "stagePolicy",
            "native start includes shadow SIMULATE preparation, then shadow validation/edit and native end payment; production endpoints prepare separately, then the explicit MeSlot.get SIMULATE loop, then production MeSlot.take");
        result.put(
            "dispatchOverhead",
            "native window calls are direct; production endpoint discovery uses reflection and private get/take use cached MethodHandles. Per-sample call counts are reported; extra dispatch is included and not separately quantified or subtracted. This is not a dispatch-neutral full-machine comparison");
        result.put(
            "failurePolicy",
            "each native end is attempted at most once; unfinished windows cancel only unpaid shadow deltas before end; paid inventory is never replayed or rolled back");
        return result;
    }

    private final class BusState {

        final MTEHatchInputBusME bus;
        final MTEHatchInputBusME.Slot[] original;
        final ItemStack[] configs = new ItemStack[16], extracted = new ItemStack[16];
        final int[] amounts = new int[16];
        final ItemStack circuit, manual;
        final boolean cached;

        BusState(MTEHatchInputBusME bus) throws IllegalAccessException {
            this.bus = bus;
            require(
                !processing.getBoolean(bus),
                "A pre-existing native recipe window cannot be borrowed by the diagnostic");
            cached = activity.getBoolean(bus);
            original = ((MTEHatchInputBusME.Slot[]) nativeSlots.get(bus)).clone();
            for (int i = 0; i < 16; i++) if (original[i] != null) {
                configs[i] = copy(original[i].config);
                extracted[i] = copy(original[i].extracted);
                amounts[i] = original[i].extractedAmount;
            }
            circuit = copy(bus.getStackInSlot(bus.getCircuitSlot()));
            manual = copy(bus.getStackInSlot(bus.getManualSlot()));
        }

        void restore() throws IllegalAccessException {
            processing.setBoolean(bus, false);
            activity.setBoolean(bus, cached);
            MTEHatchInputBusME.Slot[] live = (MTEHatchInputBusME.Slot[]) nativeSlots.get(bus);
            boolean configsUnchanged = true;
            for (int i = 0; i < 16; i++) {
                live[i] = original[i];
                if (live[i] == null) continue;
                configsUnchanged &= ItemStack.areItemStacksEqual(live[i].config, configs[i]);
                live[i].extracted = copy(extracted[i]);
                live[i].extractedAmount = amounts[i];
            }
            require(configsUnchanged, "Diagnostic changed a native bus filter");
            require(
                ItemStack.areItemStacksEqual(circuit, bus.getStackInSlot(bus.getCircuitSlot()))
                    && ItemStack.areItemStacksEqual(manual, bus.getStackInSlot(bus.getManualSlot())),
                "Diagnostic changed a native physical circuit or manual slot");
        }
    }

    private static ItemStack copy(ItemStack stack) {
        return stack == null ? null : stack.copy();
    }

    private static Field field(Class<?> owner, String name) {
        return TestLabReflect.findFieldUnchecked(owner, name);
    }

    private static Method method(Class<?> owner, String name, Class<?>... parameters) throws NoSuchMethodException {
        return TestLabReflect.method(owner, name, parameters);
    }
}
