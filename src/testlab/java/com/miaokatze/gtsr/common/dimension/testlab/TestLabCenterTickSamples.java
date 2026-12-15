// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToLongFunction;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.machine.orecenter.CenterTickTiming;
import com.miaokatze.gtsr.common.machine.orecenter.CenterTickTiming.Stage;
import com.miaokatze.gtsr.common.machine.orecenter.CenterTickTiming.Yield;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Uses the same tick boundary for an empty window and each pre-warmed entity scale. */
public final class TestLabCenterTickSamples implements CenterTickTiming.Observer {

    private static final Stage[] STAGES = Stage.values();
    private static final long SERVER_BUDGET_NS = 50_000_000L, PLANNING_BUDGET_NS = 2_000_000L;
    private static final long PREVIOUS_PLANNER_PEAK_NS = 13_793_900L;
    private final WorldServer world;
    private final IGregTechTileEntity[] observed;
    // Server-thread CPU distinguishes computation from wall-time stalls; this is an observation, not controller CPU.
    private final ThreadMXBean threadCpu = ManagementFactory.getThreadMXBean();
    private final com.sun.management.ThreadMXBean sunThreadMx = threadCpu instanceof com.sun.management.ThreadMXBean sun
        ? sun
        : null;
    private final TestLabCenterPlanningSnapshot planningSnapshot = new TestLabCenterPlanningSnapshot();
    private final int[] planningBefore = planningSnapshot.buffer();
    private final List<Sample> rows = new ArrayList<>();
    private final long[] stage = new long[STAGES.length], stageMax = new long[STAGES.length];
    private final int[] calls = new int[STAGES.length];
    private final long[] primaryStage = new long[STAGES.length], secondaryStage = new long[STAGES.length];
    private final int[] primaryCalls = new int[STAGES.length], secondaryCalls = new int[STAGES.length];
    private final long[] planningCallBoundaries = new long[4];
    private final long[] planningByMachine;
    private final long[] nestedCommit;
    private final int[] runningCounts;
    private int activeCount, target, worldTilesAtStart, worldChunksAtStart;
    private long serverStart, worldStart, worldElapsed, epochAtStart;
    private long serverCpuStart = -1, serverAllocStart = -1;
    private long nativeQueries, reusedQueries, routeHits, routeChecks, stockEntries;
    private long deadlineYields, workLimitYields, deferredYields;
    private long opMeQueries, opModuleScans, opSnapshotCalls, opMarkDirtyCalls, opPacketSends, opPlanningCalls,
        opWakeups;
    private boolean registered, missingWorldTick;

    TestLabCenterTickSamples(WorldServer world, IGregTechTileEntity[] observed) {
        this.world = world;
        this.observed = observed;
        planningByMachine = new long[observed.length];
        nestedCommit = new long[observed.length];
        runningCounts = new int[observed.length + 1];
    }

    void start() {
        CenterTickTiming.observe(this);
        try {
            FMLCommonHandler.instance()
                .bus()
                .register(this);
            registered = true;
        } finally {
            if (!registered) CenterTickTiming.stop(this);
        }
    }

    void stop() {
        if (!registered) return;
        CenterTickTiming.stop(this);
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        registered = false;
        target = 0;
    }

    void beginWindow(int centers, int ticks) {
        activeCount = centers;
        target = ticks;
        rows.clear();
        Arrays.fill(planningByMachine, 0);
        Arrays.fill(runningCounts, 0);
        worldTilesAtStart = world.loadedTileEntityList.size();
        worldChunksAtStart = world.getChunkProvider()
            .getLoadedChunkCount();
        epochAtStart = System.currentTimeMillis();
        GTSteamReborn.LOG
            .info("Ore center entity timing window opened centers={} epochMillis={}", centers, epochAtStart);
    }

    boolean isRecording() {
        return target > 0;
    }

    int count() {
        return rows.size();
    }

    boolean isComplete() {
        if (missingWorldTick) throw new IllegalStateException("Missing Lab world tick within the server tick");
        return rows.size() == target;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void serverTick(TickEvent.ServerTickEvent event) {
        if (!isRecording()) return;
        if (event.phase == TickEvent.Phase.START) {
            Arrays.fill(stage, 0);
            Arrays.fill(stageMax, 0);
            Arrays.fill(calls, 0);
            Arrays.fill(primaryStage, 0);
            Arrays.fill(secondaryStage, 0);
            Arrays.fill(primaryCalls, 0);
            Arrays.fill(secondaryCalls, 0);
            Arrays.fill(nestedCommit, 0);
            planningCallBoundaries[0] = 0;
            nativeQueries = reusedQueries = routeHits = routeChecks = stockEntries = 0;
            deadlineYields = workLimitYields = deferredYields = 0;
            opMeQueries = opModuleScans = opSnapshotCalls = opMarkDirtyCalls = opPacketSends = opPlanningCalls = opWakeups = 0;
            worldStart = worldElapsed = 0;
            planningSnapshot.read(activeCount == 1 ? observed[0] : null, planningBefore);
            serverCpuStart = currentThreadCpu();
            serverAllocStart = currentThreadAllocatedBytes();
            serverStart = System.nanoTime();
        } else if (serverStart != 0 && rows.size() < target) {
            long serverEnd = System.nanoTime();
            long epochMillisEnd = System.currentTimeMillis();
            long clockReadNanos = System.nanoTime() - serverEnd;
            long serverElapsed = serverEnd - serverStart;
            long cpuEnd = currentThreadCpu();
            long cpuElapsed = serverCpuStart < 0 || cpuEnd < serverCpuStart ? -1 : cpuEnd - serverCpuStart;
            long allocEnd = currentThreadAllocatedBytes();
            long allocElapsed = serverAllocStart < 0 || allocEnd < serverAllocStart ? -1 : allocEnd - serverAllocStart;
            if (worldElapsed == 0) {
                missingWorldTick = true;
                serverStart = 0;
                return;
            }
            int[] before = null, after = null;
            long[] callOffsets = null;
            if (activeCount == 1 && stage[Stage.TOTAL.ordinal()] > 1_000_000) {
                before = planningBefore.clone();
                after = planningSnapshot.buffer();
                planningSnapshot.read(observed[0], after);
                if (calls[Stage.PLANNING.ordinal()] == 1 && planningCallBoundaries[0] != 0) {
                    callOffsets = new long[] { planningCallBoundaries[0] - serverEnd,
                        planningCallBoundaries[1] - serverEnd, planningCallBoundaries[2] - serverEnd,
                        planningCallBoundaries[3] - serverEnd };
                }
            }
            rows.add(
                new Sample(
                    serverElapsed,
                    cpuElapsed,
                    allocElapsed,
                    worldElapsed,
                    epochMillisEnd,
                    clockReadNanos,
                    world.getTotalWorldTime(),
                    MinecraftServer.getServer()
                        .getTickCounter(),
                    stage.clone(),
                    stageMax.clone(),
                    calls.clone(),
                    primaryStage.clone(),
                    secondaryStage.clone(),
                    primaryCalls.clone(),
                    secondaryCalls.clone(),
                    before,
                    after,
                    callOffsets,
                    nativeQueries,
                    reusedQueries,
                    routeHits,
                    routeChecks,
                    stockEntries,
                    deadlineYields,
                    workLimitYields,
                    deferredYields,
                    opMeQueries,
                    opModuleScans,
                    opSnapshotCalls,
                    opMarkDirtyCalls,
                    opPacketSends,
                    opPlanningCalls,
                    opWakeups));
            int running = 0;
            for (int i = 0; i < activeCount; i++) if (observed[i].isActive()) running++;
            runningCounts[running]++;
            serverStart = 0;
        }
    }

    private long currentThreadCpu() {
        return threadCpu.isCurrentThreadCpuTimeSupported() && threadCpu.isThreadCpuTimeEnabled()
            ? threadCpu.getCurrentThreadCpuTime()
            : -1;
    }

    private long currentThreadAllocatedBytes() {
        if (sunThreadMx == null) return -1L;
        try {
            if (!sunThreadMx.isThreadAllocatedMemorySupported() || !sunThreadMx.isThreadAllocatedMemoryEnabled()) {
                return -1L;
            }
            return sunThreadMx.getThreadAllocatedBytes(
                Thread.currentThread()
                    .getId());
        } catch (UnsupportedOperationException unavailable) {
            return -1L;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void worldTick(TickEvent.WorldTickEvent event) {
        if (!isRecording() || serverStart == 0 || event.world != world) return;
        if (event.phase == TickEvent.Phase.START) worldStart = System.nanoTime();
        else if (worldStart != 0) worldElapsed = System.nanoTime() - worldStart;
    }

    @Override
    public void record(IGregTechTileEntity tile, Stage part, long nanos) {
        if (serverStart == 0 || worldStart == 0 || worldElapsed != 0) return;
        for (int i = 0; i < activeCount; i++) if (tile == observed[i]) {
            if (part == Stage.COMMIT) nestedCommit[i] += nanos;
            if (part == Stage.PLANNING) {
                nanos = Math.max(0, nanos - nestedCommit[i]);
                nestedCommit[i] = 0;
                planningByMachine[i]++;
            }
            int index = part.ordinal();
            stage[index] += nanos;
            stageMax[index] = Math.max(stageMax[index], nanos);
            calls[index]++;
            if (i == 0) {
                primaryStage[index] += nanos;
                primaryCalls[index]++;
            } else {
                secondaryStage[index] += nanos;
                secondaryCalls[index]++;
            }
            return;
        }
    }

    @Override
    public void tickOps(IGregTechTileEntity tile, int meQueries, int moduleScans, int snapshotCalls, int markDirtyCalls,
        int packetSends, int planningCalls, int wakeups) {
        if (serverStart == 0 || worldStart == 0 || worldElapsed != 0) return;
        for (int i = 0; i < activeCount; i++) if (tile == observed[i]) {
            opMeQueries += meQueries;
            opModuleScans += moduleScans;
            opSnapshotCalls += snapshotCalls;
            opMarkDirtyCalls += markDirtyCalls;
            opPacketSends += packetSends;
            opPlanningCalls += planningCalls;
            opWakeups += wakeups;
            return;
        }
    }

    @Override
    public void planningCall(IGregTechTileEntity tile, long start, long callStart, long callEnd, long end) {
        if (activeCount == 1 && tile == observed[0] && serverStart != 0 && worldStart != 0 && worldElapsed == 0) {
            planningCallBoundaries[0] = start;
            planningCallBoundaries[1] = callStart;
            planningCallBoundaries[2] = callEnd;
            planningCallBoundaries[3] = end;
        }
        CenterTickTiming.Observer.super.planningCall(tile, start, callStart, callEnd, end);
    }

    @Override
    public void planningWork(IGregTechTileEntity tile, long queries, long hits, long routeHits, int routeChecks,
        int stockEntries, Yield yielded) {
        if (serverStart == 0 || worldStart == 0 || worldElapsed != 0) return;
        for (int i = 0; i < activeCount; i++) if (tile == observed[i]) {
            nativeQueries += queries;
            reusedQueries += hits;
            this.routeHits += routeHits;
            this.routeChecks += routeChecks;
            this.stockEntries += stockEntries;
            switch (yielded) {
                case DEADLINE -> deadlineYields++;
                case WORK_LIMIT -> workLimitYields++;
                case DEFERRED -> deferredYields++;
                case NONE -> {}
            }
            return;
        }
    }

    Map<String, Object> finishWindow(List<Map<String, Object>> machines) {
        return finishWindow(machines, true, true);
    }

    Map<String, Object> finishWindow(List<Map<String, Object>> machines, boolean requireRunning,
        boolean requirePlanning) {
        int structure = Stage.STRUCTURE.ordinal(), planning = Stage.PLANNING.ordinal();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("simultaneousCenters", activeCount);
        result.put("elapsedTicks", rows.size());
        result.put("ticksByNumberOfRunningCenters", Arrays.copyOf(runningCounts, activeCount + 1));
        if (requireRunning && runningCounts[activeCount] == 0)
            throw new IllegalStateException("No tick with all loaded centers running");
        result.put("epochMillisStart", epochAtStart);
        result.put("epochMillisEnd", rows.get(rows.size() - 1).epochMillis);
        result.put("loadedLabTilesStartEnd", Arrays.asList(worldTilesAtStart, world.loadedTileEntityList.size()));
        result.put(
            "loadedLabChunksStartEnd",
            Arrays.asList(
                worldChunksAtStart,
                world.getChunkProvider()
                    .getLoadedChunkCount()));
        result.put("serverTickNanos", distribution(s -> s.serverNanos, SERVER_BUDGET_NS));
        addCpuFacts(result, rows);
        result.put("labWorldTickNanos", distribution(s -> s.worldNanos, SERVER_BUDGET_NS));
        for (Stage part : STAGES) {
            int index = part.ordinal();
            String key = part.name()
                .toLowerCase(Locale.ROOT);
            result.put(
                key + "NanosPerTick",
                distribution(
                    s -> s.stage[index],
                    part == Stage.PLANNING ? PLANNING_BUDGET_NS : part == Stage.TOTAL ? 1_000_000 : Long.MAX_VALUE));
            result.put(
                key + "Calls",
                rows.stream()
                    .mapToLong(s -> s.calls[index])
                    .sum());
        }
        result.put(
            "planningTicksAtOrAboveHistoricalPeak",
            rows.stream()
                .filter(s -> s.stage[planning] >= PREVIOUS_PLANNER_PEAK_NS)
                .count());
        result.put("worstServerTicks", worst(s -> s.serverNanos));
        result.put("worstLabWorldTicks", worst(s -> s.worldNanos));
        result.put("worstStructureTicks", worst(s -> s.stage[structure]));
        result.put("worstPlanningTicks", worst(s -> s.stage[planning]));
        result.put("worstControllerTicks", worst(s -> s.stage[Stage.TOTAL.ordinal()]));
        result.put("allControllerTicksOver1ms", overOneMillisecond(rows));
        for (int i = 0; i < activeCount; i++) {
            if (requirePlanning && planningByMachine[i] == 0)
                throw new IllegalStateException("No planner ticks sampled for center " + i);
            machines.get(i)
                .put("planningSlices", planningByMachine[i]);
        }
        result.put("tickOps", tickOpsTotals(rows));
        result.put("primaryMachine", machineTimingSummary(rows, true, planningByMachine[0]));
        long secondarySlices = 0;
        for (int i = 1; i < activeCount; i++) secondarySlices += planningByMachine[i];
        Map<String, Object> secondarySummary = machineTimingSummary(rows, false, secondarySlices);
        secondarySummary.put("machineCount", Math.max(0, activeCount - 1));
        result.put("secondaryMachines", secondarySummary);
        result.put("machines", machines);
        GTSteamReborn.LOG.info(
            "Ore center entity timing window closed centers={} samples={} epochMillis={}",
            activeCount,
            rows.size(),
            rows.get(rows.size() - 1).epochMillis);
        target = 0;
        return result;
    }

    /** Snapshot a complete business window after the server END event has recorded its last delivery tick. */
    Map<String, Object> snapshotWindow(long firstWorldTick, long lastWorldTick) {
        List<Sample> selected = new ArrayList<>();
        for (Sample row : rows)
            if (row.worldTick >= firstWorldTick && row.worldTick <= lastWorldTick) selected.add(row);
        if (selected.isEmpty()) throw new IllegalStateException("No controller samples in business window");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("firstWorldTick", firstWorldTick);
        result.put("lastWorldTick", lastWorldTick);
        result.put("elapsedTicks", selected.size());
        result.put("epochMillisStart", selected.get(0).epochMillis);
        result.put("epochMillisEnd", selected.get(selected.size() - 1).epochMillis);
        addCpuFacts(result, selected);
        for (Stage part : STAGES) {
            int index = part.ordinal();
            String key = part.name()
                .toLowerCase(Locale.ROOT);
            result.put(key + "NanosPerTick", distribution(selected, s -> s.stage[index], 1_000_000));
            result.put(
                key + "Calls",
                selected.stream()
                    .mapToLong(s -> s.calls[index])
                    .sum());
            List<Map<String, Object>> over = new ArrayList<>();
            for (Sample sample : selected) if (sample.stage[index] > 1_000_000) over.add(sample.fields());
            result.put(key + "AllTicksOver1ms", over);
        }
        result.put("allControllerTicksOver1ms", overOneMillisecond(selected));
        result.put("planningIncludesCommit", false);
        result.put("planningCallIncludesCommit", true);
        result.put(
            "planningChildren",
            "input_snapshot, graph_advance, batch_finalization and payment_preparation are exclusive within PLANNING");
        result.put(
            "nativeRecipeQueries",
            selected.stream()
                .mapToLong(s -> s.nativeQueries)
                .sum());
        result.put(
            "reusedRecipeQueries",
            selected.stream()
                .mapToLong(s -> s.reusedQueries)
                .sum());
        long deadline = selected.stream()
            .mapToLong(s -> s.deadlineYields)
            .sum();
        long units = selected.stream()
            .mapToLong(s -> s.workLimitYields)
            .sum();
        long deferred = selected.stream()
            .mapToLong(s -> s.deferredYields)
            .sum();
        result.put("yieldedPlanningSlices", deadline + units + deferred);
        Map<String, Long> reasons = new LinkedHashMap<>();
        reasons.put("deadline", deadline);
        reasons.put("workUnits", units);
        reasons.put("deferredRefill", deferred);
        result.put("planningYieldReasons", reasons);
        result.put(
            "routeCacheHits",
            selected.stream()
                .mapToLong(s -> s.routeHits)
                .sum());
        result.put(
            "routeChecks",
            selected.stream()
                .mapToLong(s -> s.routeChecks)
                .sum());
        result.put(
            "stockViewEntries",
            selected.stream()
                .mapToLong(s -> s.stockEntries)
                .sum());
        result.put("tickOps", tickOpsTotals(selected));
        return result;
    }

    private static Map<String, Long> tickOpsTotals(List<Sample> selected) {
        Map<String, Long> ops = new LinkedHashMap<>();
        ops.put(
            "meQueries",
            selected.stream()
                .mapToLong(s -> s.opMeQueries)
                .sum());
        ops.put(
            "moduleScans",
            selected.stream()
                .mapToLong(s -> s.opModuleScans)
                .sum());
        ops.put(
            "snapshotCalls",
            selected.stream()
                .mapToLong(s -> s.opSnapshotCalls)
                .sum());
        ops.put(
            "markDirtyCalls",
            selected.stream()
                .mapToLong(s -> s.opMarkDirtyCalls)
                .sum());
        ops.put(
            "packetSends",
            selected.stream()
                .mapToLong(s -> s.opPacketSends)
                .sum());
        ops.put(
            "planningCalls",
            selected.stream()
                .mapToLong(s -> s.opPlanningCalls)
                .sum());
        ops.put(
            "wakeups",
            selected.stream()
                .mapToLong(s -> s.opWakeups)
                .sum());
        return ops;
    }

    private Map<String, Object> machineTimingSummary(List<Sample> selected, boolean primary, long planningSlices) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("planningSlices", planningSlices);
        for (Stage part : STAGES) {
            int index = part.ordinal();
            String key = part.name()
                .toLowerCase(Locale.ROOT);
            summary.put(
                key + "NanosPerTick",
                distribution(selected, s -> primary ? s.primaryStage[index] : s.secondaryStage[index], Long.MAX_VALUE));
            summary.put(
                key + "Calls",
                selected.stream()
                    .mapToLong(s -> primary ? s.primaryCalls[index] : s.secondaryCalls[index])
                    .sum());
        }
        return summary;
    }

    private static List<Map<String, Object>> overOneMillisecond(List<Sample> selected) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Sample sample : selected) if (sample.stage[Stage.TOTAL.ordinal()] > 1_000_000) result.add(sample.fields());
        return result;
    }

    private void addCpuFacts(Map<String, Object> result, List<Sample> selected) {
        result.put("planningCursorProbe", planningSnapshot.status());
        result.put(
            "planningCursorBoundary",
            "first observed center only; before/after whole server tick, not a stack captured inside the slow call");
        long unavailable = selected.stream()
            .filter(s -> s.serverCpuNanos < 0)
            .count();
        result.put("serverCpuTimeUnavailableSamples", unavailable);
        result.put(
            "serverCpuTimeBoundary",
            "whole server-thread tick; not isolated controller CPU; clock may be coarse; wall-minus-CPU is not proof of GC");
        long quantum = 0;
        for (Sample sample : selected) {
            long delta = sample.serverCpuNanos;
            if (delta <= 0) continue;
            while (delta != 0) {
                long remainder = quantum % delta;
                quantum = delta;
                delta = remainder;
            }
        }
        result.put("serverCpuObservedPositiveDeltaGcd", quantum);
        if (unavailable == 0)
            result.put("serverCpuNanosPerTick", distribution(selected, s -> s.serverCpuNanos, Long.MAX_VALUE));
        long allocUnavailable = selected.stream()
            .filter(s -> s.serverAllocBytes < 0)
            .count();
        result.put("serverAllocBytesUnavailableSamples", allocUnavailable);
        if (allocUnavailable == 0)
            result.put("serverAllocBytesPerTick", distribution(selected, s -> s.serverAllocBytes, Long.MAX_VALUE));
    }

    private Map<String, Object> distribution(ToLongFunction<Sample> measure, long budget) {
        return distribution(rows, measure, budget);
    }

    private Map<String, Object> distribution(List<Sample> selected, ToLongFunction<Sample> measure, long budget) {
        long[] values = selected.stream()
            .mapToLong(measure)
            .sorted()
            .toArray();
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("p50", percentile(values, .50));
        detail.put("p95", percentile(values, .95));
        detail.put("p99", percentile(values, .99));
        detail.put("max", values[values.length - 1]);
        if (budget != Long.MAX_VALUE) {
            detail.put("budget", budget);
            detail.put(
                "overBudget",
                Arrays.stream(values)
                    .filter(nanos -> nanos > budget)
                    .count());
        }
        return detail;
    }

    private static long percentile(long[] sorted, double percentile) {
        return sorted[(int) Math.ceil(sorted.length * percentile) - 1];
    }

    private List<Map<String, Object>> worst(ToLongFunction<Sample> measure) {
        List<Map<String, Object>> peak = new ArrayList<>();
        rows.stream()
            .filter(s -> measure.applyAsLong(s) > 0)
            .sorted(
                Comparator.comparingLong(measure)
                    .reversed())
            .limit(8)
            .forEach(s -> peak.add(s.fields()));
        return peak;
    }

    private static final class Sample {

        final long serverNanos, serverCpuNanos, serverAllocBytes, worldNanos, epochMillis, clockReadNanos, worldTick;
        final int serverTick;
        final long[] stage, stageMax, primaryStage, secondaryStage;
        final int[] calls, primaryCalls, secondaryCalls;
        final int[] planningBefore, planningAfter;
        final long[] planningCallOffsets;
        final long nativeQueries, reusedQueries, routeHits, routeChecks, stockEntries;
        final long deadlineYields, workLimitYields, deferredYields;
        final long opMeQueries, opModuleScans, opSnapshotCalls, opMarkDirtyCalls, opPacketSends, opPlanningCalls,
            opWakeups;

        Sample(long serverNanos, long serverCpuNanos, long serverAllocBytes, long worldNanos, long epochMillis,
            long clockReadNanos, long worldTick, int serverTick, long[] stage, long[] stageMax, int[] calls,
            long[] primaryStage, long[] secondaryStage, int[] primaryCalls, int[] secondaryCalls, int[] planningBefore,
            int[] planningAfter, long[] planningCallOffsets, long nativeQueries, long reusedQueries, long routeHits,
            long routeChecks, long stockEntries, long deadlineYields, long workLimitYields, long deferredYields,
            long opMeQueries, long opModuleScans, long opSnapshotCalls, long opMarkDirtyCalls, long opPacketSends,
            long opPlanningCalls, long opWakeups) {
            this.serverNanos = serverNanos;
            this.serverCpuNanos = serverCpuNanos;
            this.serverAllocBytes = serverAllocBytes;
            this.worldNanos = worldNanos;
            this.epochMillis = epochMillis;
            this.clockReadNanos = clockReadNanos;
            this.worldTick = worldTick;
            this.serverTick = serverTick;
            this.stage = stage;
            this.stageMax = stageMax;
            this.calls = calls;
            this.primaryStage = primaryStage;
            this.secondaryStage = secondaryStage;
            this.primaryCalls = primaryCalls;
            this.secondaryCalls = secondaryCalls;
            this.planningBefore = planningBefore;
            this.planningAfter = planningAfter;
            this.planningCallOffsets = planningCallOffsets;
            this.nativeQueries = nativeQueries;
            this.reusedQueries = reusedQueries;
            this.routeHits = routeHits;
            this.routeChecks = routeChecks;
            this.stockEntries = stockEntries;
            this.deadlineYields = deadlineYields;
            this.workLimitYields = workLimitYields;
            this.deferredYields = deferredYields;
            this.opMeQueries = opMeQueries;
            this.opModuleScans = opModuleScans;
            this.opSnapshotCalls = opSnapshotCalls;
            this.opMarkDirtyCalls = opMarkDirtyCalls;
            this.opPacketSends = opPacketSends;
            this.opPlanningCalls = opPlanningCalls;
            this.opWakeups = opWakeups;
        }

        Map<String, Object> fields() {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("epochMillisEnd", epochMillis);
            detail.put("epochMillisEndReadNanos", clockReadNanos);
            detail.put("worldTick", worldTick);
            detail.put("serverTick", serverTick);
            detail.put("serverNanos", serverNanos);
            detail.put("serverCpuNanos", serverCpuNanos);
            detail.put("serverAllocBytes", serverAllocBytes);
            detail.put("labWorldNanos", worldNanos);
            detail.put("nativeRecipeQueries", nativeQueries);
            detail.put("reusedRecipeQueries", reusedQueries);
            detail.put("routeCacheHits", routeHits);
            detail.put("stockViewEntries", stockEntries);
            if (planningCallOffsets != null) {
                detail.put("planningOuterStartFromTickEndNanos", planningCallOffsets[0]);
                detail.put("planningCallStartFromTickEndNanos", planningCallOffsets[1]);
                detail.put("planningCallEndFromTickEndNanos", planningCallOffsets[2]);
                detail.put("planningOuterEndFromTickEndNanos", planningCallOffsets[3]);
            }
            if (planningBefore != null) {
                detail.put("planningCursorBefore", TestLabCenterPlanningSnapshot.fields(planningBefore));
                detail.put("planningCursorAfter", TestLabCenterPlanningSnapshot.fields(planningAfter));
            }
            for (Stage part : STAGES) {
                int index = part.ordinal();
                String key = part.name()
                    .toLowerCase(Locale.ROOT);
                detail.put(key + "Nanos", stage[index]);
                detail.put(key + "LargestCallNanos", stageMax[index]);
                detail.put(key + "Calls", calls[index]);
            }
            return detail;
        }
    }
}
