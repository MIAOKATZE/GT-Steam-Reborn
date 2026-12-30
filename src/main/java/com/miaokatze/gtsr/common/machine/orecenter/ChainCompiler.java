// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Pure-Java lazy compiler and bounded LRU cache for static ore-processing chain plans.
 * Zero MC/GT {@code <clinit>} dependency.
 *
 * @param <IK> item key type
 * @param <FK> fluid key type
 * @param <R>  opaque recipe reference type
 */
public final class ChainCompiler<IK, FK, R> {

    public static final int DEFAULT_MAX_ENTRIES = 256;

    /**
     * Immutable per-step input descriptor supplied by the planner to {@link #compileAndCache}.
     */
    public static final class StepInput<IK, FK, R> {

        public final int nodeIndex;
        public final long graphId;
        public final int processOrdinal;
        public final int moduleOrdinal;
        public final R recipeRef;
        public final boolean ordinaryBackend;
        public final boolean bufferableRecipe;
        public final boolean multiSlotCompetition;
        public final boolean nonStandardCatalyst;
        public final boolean non100PercentInputChance;
        public final boolean seekingEntryDynamic;
        public final boolean dynamicHandoffBranch;
        public final long unitInputMultiplier;
        public final List<CompiledChainPlan.ResourceAmount<IK>> itemInputs;
        public final List<CompiledChainPlan.ResourceAmount<FK>> fluidInputs;
        public final List<CompiledChainPlan.ProbabilisticOutput<IK>> itemOutputs;
        public final List<CompiledChainPlan.ResourceAmount<FK>> fluidOutputs;
        public final int recipeDurationTicks;
        public final long recipeEut;
        public final boolean billsEnergy;
        public final long requiredEnergyTierEut;
        public final double stepTimeTicks;
        public final long stepSteamPerExec;
        public final long stepEnergyPerExec;

        public StepInput(int nodeIndex, long graphId, int processOrdinal, int moduleOrdinal, R recipeRef,
            boolean ordinaryBackend, boolean bufferableRecipe, boolean multiSlotCompetition,
            boolean nonStandardCatalyst, boolean non100PercentInputChance, boolean seekingEntryDynamic,
            boolean dynamicHandoffBranch, long unitInputMultiplier,
            List<CompiledChainPlan.ResourceAmount<IK>> itemInputs,
            List<CompiledChainPlan.ResourceAmount<FK>> fluidInputs,
            List<CompiledChainPlan.ProbabilisticOutput<IK>> itemOutputs,
            List<CompiledChainPlan.ResourceAmount<FK>> fluidOutputs, int recipeDurationTicks, long recipeEut,
            boolean billsEnergy, long requiredEnergyTierEut, double stepTimeTicks, long stepSteamPerExec,
            long stepEnergyPerExec) {
            this.nodeIndex = nodeIndex;
            this.graphId = graphId;
            this.processOrdinal = processOrdinal;
            this.moduleOrdinal = moduleOrdinal;
            this.recipeRef = recipeRef;
            this.ordinaryBackend = ordinaryBackend;
            this.bufferableRecipe = bufferableRecipe;
            this.multiSlotCompetition = multiSlotCompetition;
            this.nonStandardCatalyst = nonStandardCatalyst;
            this.non100PercentInputChance = non100PercentInputChance;
            this.seekingEntryDynamic = seekingEntryDynamic;
            this.dynamicHandoffBranch = dynamicHandoffBranch;
            this.unitInputMultiplier = unitInputMultiplier;
            this.itemInputs = copyList(itemInputs);
            this.fluidInputs = copyList(fluidInputs);
            this.itemOutputs = copyList(itemOutputs);
            this.fluidOutputs = copyList(fluidOutputs);
            this.recipeDurationTicks = recipeDurationTicks;
            this.recipeEut = recipeEut;
            this.billsEnergy = billsEnergy;
            this.requiredEnergyTierEut = requiredEnergyTierEut;
            this.stepTimeTicks = stepTimeTicks;
            this.stepSteamPerExec = stepSteamPerExec;
            this.stepEnergyPerExec = stepEnergyPerExec;
        }

        public static <IK, FK, R> StepInput<IK, FK, R> of(int nodeIndex, long graphId, int processOrdinal,
            int moduleOrdinal, R recipeRef, boolean ordinaryBackend, boolean bufferableRecipe,
            boolean multiSlotCompetition, boolean nonStandardCatalyst, boolean non100PercentInputChance,
            boolean seekingEntryDynamic, boolean dynamicHandoffBranch, long unitInputMultiplier,
            List<CompiledChainPlan.ResourceAmount<IK>> itemInputs,
            List<CompiledChainPlan.ResourceAmount<FK>> fluidInputs,
            List<CompiledChainPlan.ProbabilisticOutput<IK>> itemOutputs,
            List<CompiledChainPlan.ResourceAmount<FK>> fluidOutputs, int recipeDurationTicks, long recipeEut,
            boolean billsEnergy, long requiredEnergyTierEut, double stepTimeTicks, long stepSteamPerExec,
            long stepEnergyPerExec) {
            return new StepInput<>(
                nodeIndex,
                graphId,
                processOrdinal,
                moduleOrdinal,
                recipeRef,
                ordinaryBackend,
                bufferableRecipe,
                multiSlotCompetition,
                nonStandardCatalyst,
                non100PercentInputChance,
                seekingEntryDynamic,
                dynamicHandoffBranch,
                unitInputMultiplier,
                itemInputs,
                fluidInputs,
                itemOutputs,
                fluidOutputs,
                recipeDurationTicks,
                recipeEut,
                billsEnergy,
                requiredEnergyTierEut,
                stepTimeTicks,
                stepSteamPerExec,
                stepEnergyPerExec);
        }

        private static <T> List<T> copyList(List<T> source) {
            if (source == null || source.isEmpty()) return Collections.emptyList();
            return Collections.unmodifiableList(new ArrayList<>(source));
        }
    }

    private final int maxEntries;
    private final LinkedHashMap<CompiledChainPlan.PlanCacheKey<?>, CompiledChainPlan<IK, FK, R>> cache;

    private long currentEpoch = Long.MIN_VALUE;
    private long cacheLookups;
    private long cacheHits;
    private long appliedPlans;
    private long negativeCacheHits;
    private long interpreterFallbacks;
    private long evictions;
    private final long[] fallbackCounts = new long[CompiledChainPlan.FallbackReason.values().length];
    private CompiledChainPlan.FallbackReason lastFallbackReason = CompiledChainPlan.FallbackReason.NONE;

    public ChainCompiler() {
        this(DEFAULT_MAX_ENTRIES);
    }

    public ChainCompiler(int maxEntries) {
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be >= 1: " + maxEntries);
        }
        this.maxEntries = maxEntries;
        this.cache = new LinkedHashMap<CompiledChainPlan.PlanCacheKey<?>, CompiledChainPlan<IK, FK, R>>(
            16,
            0.75f,
            true) {

            @Override
            protected boolean removeEldestEntry(
                Map.Entry<CompiledChainPlan.PlanCacheKey<?>, CompiledChainPlan<IK, FK, R>> eldest) {
                if (size() > ChainCompiler.this.maxEntries) {
                    evictions++;
                    return true;
                }
                return false;
            }
        };
    }

    public long cacheLookups() {
        return cacheLookups;
    }

    public long cacheHits() {
        return cacheHits;
    }

    public long compiledHits() {
        return cacheHits;
    }

    public long appliedPlans() {
        return appliedPlans;
    }

    public void recordApplied() {
        appliedPlans++;
    }

    public long negativeCacheHits() {
        return negativeCacheHits;
    }

    public long interpreterFallbacks() {
        return interpreterFallbacks;
    }

    public long evictions() {
        return evictions;
    }

    public CompiledChainPlan.FallbackReason lastFallbackReason() {
        return lastFallbackReason;
    }

    public long fallbackCount(CompiledChainPlan.FallbackReason reason) {
        return reason == null ? 0L : fallbackCounts[reason.ordinal()];
    }

    public Map<CompiledChainPlan.FallbackReason, Long> fallbackCounts() {
        EnumMap<CompiledChainPlan.FallbackReason, Long> snapshot = new EnumMap<>(
            CompiledChainPlan.FallbackReason.class);
        CompiledChainPlan.FallbackReason[] reasons = CompiledChainPlan.FallbackReason.values();
        for (int i = 0; i < reasons.length; i++) {
            if (fallbackCounts[i] > 0L) {
                snapshot.put(reasons[i], fallbackCounts[i]);
            }
        }
        return Collections.unmodifiableMap(snapshot);
    }

    public void recordFallback(CompiledChainPlan.FallbackReason reason) {
        CompiledChainPlan.FallbackReason effective = reason == null ? CompiledChainPlan.FallbackReason.NONE : reason;
        interpreterFallbacks++;
        lastFallbackReason = effective;
        fallbackCounts[effective.ordinal()]++;
    }

    public int cacheSize() {
        return cache.size();
    }

    public long currentEpoch() {
        return currentEpoch;
    }

    /**
     * O(1) epoch invalidation: clears cached plans whenever the graph epoch advances or changes.
     */
    public void invalidateOnEpoch(long newEpoch) {
        if (newEpoch != currentEpoch) {
            cache.clear();
            currentEpoch = newEpoch;
        }
    }

    public void clear() {
        cache.clear();
    }

    /**
     * Looks up a cached plan after verifying epoch, graph-set fingerprint, and per-step liveness.
     * Evicts stale compiled plans and returns {@code null} on miss or invalidation.
     */
    public CompiledChainPlan<IK, FK, R> getIfValid(CompiledChainPlan.PlanCacheKey<?> key, long currentEpoch,
        long graphSetFingerprint, Predicate<CompiledChainPlan.CompiledStep<R>> stepLivenessCheck) {
        invalidateOnEpoch(currentEpoch);
        if (key == null) {
            return null;
        }
        cacheLookups++;
        CompiledChainPlan<IK, FK, R> plan = cache.get(key);
        if (plan == null) {
            return null;
        }
        if (plan.status() == CompiledChainPlan.CompileStatus.INTERPRETER_ONLY) {
            negativeCacheHits++;
            recordFallback(plan.fallbackReason());
            return plan;
        }
        CompiledChainPlan.PlanCacheKey<?> planKey = plan.key();
        if (planKey == null || planKey.graphSetFingerprint != graphSetFingerprint || !plan.isLive(stepLivenessCheck)) {
            cache.remove(key);
            evictions++;
            return null;
        }
        cacheHits++;
        return plan;
    }

    /**
     * Statically folds a chain of step descriptors into a net-recipe {@link CompiledChainPlan},
     * caching either a {@link CompiledChainPlan.CompileStatus#COMPILED} plan or an
     * {@link CompiledChainPlan.CompileStatus#INTERPRETER_ONLY} sentinel with its exact fallback reason.
     */
    public CompiledChainPlan<IK, FK, R> compileAndCache(CompiledChainPlan.PlanCacheKey<?> key, boolean dagValid,
        long rootUnit, List<StepInput<IK, FK, R>> steps, Set<FK> boostFluidKeys) {
        Objects.requireNonNull(key, "key");
        invalidateOnEpoch(key.graphEpoch);

        // 1. Structural & emptiness gates.
        if (!dagValid) {
            return cacheFallback(key, CompiledChainPlan.FallbackReason.CYCLIC_GRAPH);
        }
        if (steps == null || steps.isEmpty() || rootUnit <= 0L) {
            return cacheFallback(key, CompiledChainPlan.FallbackReason.EMPTY_CHAIN);
        }

        // 2. Single-step eligibility checks in strict priority order.
        for (int i = 0, n = steps.size(); i < n; i++) {
            StepInput<IK, FK, R> step = steps.get(i);
            if (step == null || step.unitInputMultiplier <= 0L) {
                return cacheFallback(key, CompiledChainPlan.FallbackReason.EMPTY_CHAIN);
            }
            if (!step.ordinaryBackend) {
                return cacheFallback(key, CompiledChainPlan.FallbackReason.NON_ORDINARY_BACKEND);
            }
            if (!step.bufferableRecipe || step.non100PercentInputChance) {
                return cacheFallback(key, CompiledChainPlan.FallbackReason.NON_BUFFERABLE_RECIPE);
            }
            if (step.multiSlotCompetition) {
                return cacheFallback(key, CompiledChainPlan.FallbackReason.MULTI_SLOT_COMPETITION);
            }
            if (step.nonStandardCatalyst) {
                return cacheFallback(key, CompiledChainPlan.FallbackReason.NON_STANDARD_CATALYST);
            }
            if (step.seekingEntryDynamic) {
                return cacheFallback(key, CompiledChainPlan.FallbackReason.SEEKING_ENTRY_DYNAMIC);
            }
            if (step.dynamicHandoffBranch) {
                return cacheFallback(key, CompiledChainPlan.FallbackReason.DYNAMIC_HANDOFF_BRANCH);
            }
        }

        // 3. Multi-step static folding and conflict detection with exact overflow checks.
        Map<IK, Long> netItemIn = new LinkedHashMap<>();
        Map<IK, Long> itemCatalysts = new LinkedHashMap<>();
        Map<FK, Long> netFluidIn = new LinkedHashMap<>();
        Map<FK, Long> fluidCatalysts = new LinkedHashMap<>();
        Map<IK, Long> detItemOut = new LinkedHashMap<>();
        List<CompiledChainPlan.ProbabilisticOutput<IK>> probItemOut = new ArrayList<>();
        Set<IK> probProducedItems = new HashSet<>();
        Map<FK, Long> detFluidOut = new LinkedHashMap<>();
        List<CompiledChainPlan.CompiledStep<R>> compiledSteps = new ArrayList<>(steps.size());

        int usedModuleMask = 0;
        long maxRequiredEut = 0L;
        long workSteamPerRootUnit = 0L;
        long recipeEnergyPerRootUnit = 0L;
        double pathTicksPerRootUnit = 0.0;

        try {
            for (int i = 0, n = steps.size(); i < n; i++) {
                StepInput<IK, FK, R> step = steps.get(i);
                long mult = step.unitInputMultiplier;

                // Fold item inputs against deterministic outputs produced by earlier steps.
                for (int j = 0, m = step.itemInputs.size(); j < m; j++) {
                    CompiledChainPlan.ResourceAmount<IK> in = step.itemInputs.get(j);
                    if (in == null) continue;
                    if (in.catalyst) {
                        if (netItemIn.containsKey(in.key) || detItemOut.containsKey(in.key)
                            || probProducedItems.contains(in.key)) {
                            return cacheFallback(key, CompiledChainPlan.FallbackReason.INTERMEDIATE_AUX_CONFLICT);
                        }
                        Long prev = itemCatalysts.get(in.key);
                        itemCatalysts.put(in.key, prev == null ? in.amount : Math.max(prev.longValue(), in.amount));
                    } else if (in.amount > 0L) {
                        if (itemCatalysts.containsKey(in.key) || probProducedItems.contains(in.key)) {
                            return cacheFallback(key, CompiledChainPlan.FallbackReason.INTERMEDIATE_AUX_CONFLICT);
                        }
                        long req = Math.multiplyExact(in.amount, mult);
                        Long availBoxed = detItemOut.get(in.key);
                        long avail = availBoxed == null ? 0L : availBoxed.longValue();
                        long consumedFromPrev = Math.min(avail, req);
                        if (consumedFromPrev > 0L) {
                            long rem = avail - consumedFromPrev;
                            if (rem == 0L) {
                                detItemOut.remove(in.key);
                            } else {
                                detItemOut.put(in.key, rem);
                            }
                        }
                        long externalReq = req - consumedFromPrev;
                        if (externalReq > 0L) {
                            CompiledChainPlan.addExact(netItemIn, in.key, externalReq);
                        }
                    }
                }

                // Fold fluid inputs against deterministic fluid outputs produced by earlier steps.
                for (int j = 0, m = step.fluidInputs.size(); j < m; j++) {
                    CompiledChainPlan.ResourceAmount<FK> fin = step.fluidInputs.get(j);
                    if (fin == null) continue;
                    if (fin.catalyst) {
                        if (netFluidIn.containsKey(fin.key) || detFluidOut.containsKey(fin.key)) {
                            return cacheFallback(key, CompiledChainPlan.FallbackReason.INTERMEDIATE_AUX_CONFLICT);
                        }
                        Long prev = fluidCatalysts.get(fin.key);
                        fluidCatalysts.put(fin.key, prev == null ? fin.amount : Math.max(prev.longValue(), fin.amount));
                    } else if (fin.amount > 0L) {
                        if (fluidCatalysts.containsKey(fin.key)) {
                            return cacheFallback(key, CompiledChainPlan.FallbackReason.INTERMEDIATE_AUX_CONFLICT);
                        }
                        long req = Math.multiplyExact(fin.amount, mult);
                        Long availBoxed = detFluidOut.get(fin.key);
                        long avail = availBoxed == null ? 0L : availBoxed.longValue();
                        long consumedFromPrev = Math.min(avail, req);
                        if (consumedFromPrev > 0L) {
                            long rem = avail - consumedFromPrev;
                            if (rem == 0L) {
                                detFluidOut.remove(fin.key);
                            } else {
                                detFluidOut.put(fin.key, rem);
                            }
                        }
                        long externalReq = req - consumedFromPrev;
                        if (externalReq > 0L) {
                            CompiledChainPlan.addExact(netFluidIn, fin.key, externalReq);
                        }
                    }
                }

                // Validate and accumulate item outputs in exact step/slot order.
                for (int j = 0, m = step.itemOutputs.size(); j < m; j++) {
                    CompiledChainPlan.ProbabilisticOutput<IK> out = step.itemOutputs.get(j);
                    if (out == null || out.amountPerTrial <= 0L || out.chanceBasisPoints <= 0) {
                        continue;
                    }
                    if (netItemIn.containsKey(out.key) || itemCatalysts.containsKey(out.key)) {
                        return cacheFallback(key, CompiledChainPlan.FallbackReason.INTERMEDIATE_AUX_CONFLICT);
                    }
                    if (out.chanceBasisPoints >= 10000 && !out.mineralYieldEligible && !out.bonusSlot) {
                        long totalPerUnit = Math
                            .multiplyExact(Math.multiplyExact(out.amountPerTrial, out.trialsPerRootUnit), mult);
                        CompiledChainPlan.addExact(detItemOut, out.key, totalPerUnit);
                    } else {
                        long trialsPerUnit = Math.multiplyExact(out.trialsPerRootUnit, mult);
                        Math.multiplyExact(trialsPerUnit, out.amountPerTrial);
                        probProducedItems.add(out.key);
                        probItemOut.add(
                            new CompiledChainPlan.ProbabilisticOutput<>(
                                out.key,
                                out.amountPerTrial,
                                trialsPerUnit,
                                out.chanceBasisPoints,
                                out.mineralYieldEligible,
                                out.bonusSlot));
                    }
                }

                // Validate and accumulate fluid outputs.
                for (int j = 0, m = step.fluidOutputs.size(); j < m; j++) {
                    CompiledChainPlan.ResourceAmount<FK> fout = step.fluidOutputs.get(j);
                    if (fout == null || fout.amount <= 0L) {
                        continue;
                    }
                    if (boostFluidKeys != null && boostFluidKeys.contains(fout.key)) {
                        return cacheFallback(key, CompiledChainPlan.FallbackReason.BOOST_FLUID_CONFLICT);
                    }
                    if (netFluidIn.containsKey(fout.key) || fluidCatalysts.containsKey(fout.key)) {
                        return cacheFallback(key, CompiledChainPlan.FallbackReason.INTERMEDIATE_AUX_CONFLICT);
                    }
                    CompiledChainPlan.addExact(detFluidOut, fout.key, Math.multiplyExact(fout.amount, mult));
                }

                compiledSteps.add(
                    new CompiledChainPlan.CompiledStep<>(
                        step.nodeIndex,
                        step.graphId,
                        step.processOrdinal,
                        step.moduleOrdinal,
                        step.recipeRef,
                        step.unitInputMultiplier,
                        step.recipeDurationTicks,
                        step.recipeEut,
                        step.billsEnergy,
                        step.requiredEnergyTierEut,
                        step.stepTimeTicks,
                        step.stepSteamPerExec,
                        step.stepEnergyPerExec));

                if (step.moduleOrdinal >= 0 && step.moduleOrdinal < 31) {
                    usedModuleMask |= (1 << step.moduleOrdinal);
                }
                if (step.requiredEnergyTierEut > maxRequiredEut) {
                    maxRequiredEut = step.requiredEnergyTierEut;
                }
                pathTicksPerRootUnit += Math.max(0.0, step.stepTimeTicks) * mult;
                if (!Double.isFinite(pathTicksPerRootUnit)) {
                    return cacheFallback(key, CompiledChainPlan.FallbackReason.ARITHMETIC_OVERFLOW);
                }
                workSteamPerRootUnit = Math
                    .addExact(workSteamPerRootUnit, Math.multiplyExact(Math.max(0L, step.stepSteamPerExec), mult));
                if (step.billsEnergy) {
                    recipeEnergyPerRootUnit = Math.addExact(
                        recipeEnergyPerRootUnit,
                        Math.multiplyExact(Math.max(0L, step.stepEnergyPerExec), mult));
                }
            }
        } catch (ArithmeticException overflow) {
            return cacheFallback(key, CompiledChainPlan.FallbackReason.ARITHMETIC_OVERFLOW);
        }

        List<CompiledChainPlan.ResourceAmount<IK>> finalItemInputs = assembleResourceInputs(netItemIn, itemCatalysts);
        List<CompiledChainPlan.ResourceAmount<FK>> finalFluidInputs = assembleResourceInputs(
            netFluidIn,
            fluidCatalysts);
        List<CompiledChainPlan.ResourceAmount<IK>> finalDetItemOutputs = assembleResourceOutputs(detItemOut);
        List<CompiledChainPlan.ResourceAmount<FK>> finalDetFluidOutputs = assembleResourceOutputs(detFluidOut);

        CompiledChainPlan<IK, FK, R> compiled = CompiledChainPlan.compiled(
            key,
            rootUnit,
            finalItemInputs,
            finalFluidInputs,
            finalDetItemOutputs,
            probItemOut,
            finalDetFluidOutputs,
            compiledSteps,
            usedModuleMask,
            maxRequiredEut,
            workSteamPerRootUnit,
            recipeEnergyPerRootUnit,
            pathTicksPerRootUnit);
        cache.put(key, compiled);
        return compiled;
    }

    private CompiledChainPlan<IK, FK, R> cacheFallback(CompiledChainPlan.PlanCacheKey<?> key,
        CompiledChainPlan.FallbackReason reason) {
        CompiledChainPlan.FallbackReason effective = reason == null ? CompiledChainPlan.FallbackReason.NONE : reason;
        CompiledChainPlan<IK, FK, R> plan = CompiledChainPlan.interpreterOnly(key, effective);
        if (effective.isStaticUncompilable()) {
            cache.put(key, plan);
        }
        recordFallback(effective);
        return plan;
    }

    private static <K> List<CompiledChainPlan.ResourceAmount<K>> assembleResourceInputs(Map<K, Long> consumables,
        Map<K, Long> catalysts) {
        int total = consumables.size() + catalysts.size();
        if (total == 0) return Collections.emptyList();
        List<CompiledChainPlan.ResourceAmount<K>> list = new ArrayList<>(total);
        for (Map.Entry<K, Long> entry : consumables.entrySet()) {
            list.add(
                new CompiledChainPlan.ResourceAmount<>(
                    entry.getKey(),
                    entry.getValue()
                        .longValue(),
                    false));
        }
        for (Map.Entry<K, Long> entry : catalysts.entrySet()) {
            list.add(
                new CompiledChainPlan.ResourceAmount<>(
                    entry.getKey(),
                    entry.getValue()
                        .longValue(),
                    true));
        }
        return list;
    }

    private static <K> List<CompiledChainPlan.ResourceAmount<K>> assembleResourceOutputs(Map<K, Long> outputs) {
        if (outputs.isEmpty()) return Collections.emptyList();
        List<CompiledChainPlan.ResourceAmount<K>> list = new ArrayList<>(outputs.size());
        for (Map.Entry<K, Long> entry : outputs.entrySet()) {
            list.add(
                new CompiledChainPlan.ResourceAmount<>(
                    entry.getKey(),
                    entry.getValue()
                        .longValue(),
                    false));
        }
        return list;
    }
}
