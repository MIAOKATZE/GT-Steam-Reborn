// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.function.Predicate;

/**
 * Pure-Java immutable compiled net-recipe plan for a static ore-processing chain.
 * Zero MC/GT {@code <clinit>} dependency so property tests and planner fast-paths can execute directly.
 *
 * @param <IK> item key type
 * @param <FK> fluid key type
 * @param <R>  opaque recipe reference type
 */
public final class CompiledChainPlan<IK, FK, R> {

    public enum CompileStatus {
        COMPILED,
        INTERPRETER_ONLY
    }

    public enum FallbackReason {

        NONE,
        CYCLIC_GRAPH,
        NON_ORDINARY_BACKEND,
        NON_BUFFERABLE_RECIPE,
        MULTI_SLOT_COMPETITION,
        INTERMEDIATE_AUX_CONFLICT,
        BOOST_FLUID_CONFLICT,
        DYNAMIC_HANDOFF_BRANCH,
        NON_STANDARD_CATALYST,
        SEEKING_ENTRY_DYNAMIC,
        STOCK_CONTENTION,
        EMPTY_CHAIN,
        ARITHMETIC_OVERFLOW,
        WORK_LIMIT_EXCEEDED,
        PROTOTYPE_MISSING;

        /**
         * Returns {@code true} only for static graph/recipe compilation failures that remain invalid
         * for the entire epoch/key; returns {@code false} for {@link #NONE} and dynamic runtime
         * conditions that may recover on the next batch without invalidating the key.
         */
        public boolean isStaticUncompilable() {
            switch (this) {
                case NONE:
                case STOCK_CONTENTION:
                case WORK_LIMIT_EXCEEDED:
                case PROTOTYPE_MISSING:
                    return false;
                default:
                    return true;
            }
        }
    }

    public static final class ResourceAmount<K> {

        public final K key;
        public final long amount;
        public final boolean catalyst;

        public ResourceAmount(K key, long amount, boolean catalyst) {
            this.key = Objects.requireNonNull(key, "key");
            if (amount < 0L) {
                throw new IllegalArgumentException("Negative resource amount: " + amount);
            }
            this.amount = amount;
            this.catalyst = catalyst;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ResourceAmount<?>)) return false;
            ResourceAmount<?> that = (ResourceAmount<?>) o;
            return amount == that.amount && catalyst == that.catalyst && key.equals(that.key);
        }

        @Override
        public int hashCode() {
            int result = key.hashCode();
            result = 31 * result + Long.hashCode(amount);
            result = 31 * result + (catalyst ? 1 : 0);
            return result;
        }

        @Override
        public String toString() {
            return "ResourceAmount{key=" + key + ", amount=" + amount + ", catalyst=" + catalyst + '}';
        }
    }

    public static final class ProbabilisticOutput<K> {

        public final K key;
        public final long amountPerTrial;
        public final long trialsPerRootUnit;
        public final int chanceBasisPoints;
        public final boolean mineralYieldEligible;
        public final boolean bonusSlot;

        public ProbabilisticOutput(K key, long amountPerTrial, int chanceBasisPoints, boolean mineralYieldEligible,
            boolean bonusSlot) {
            this(key, amountPerTrial, 1L, chanceBasisPoints, mineralYieldEligible, bonusSlot);
        }

        public ProbabilisticOutput(K key, long amountPerTrial, long trialsPerRootUnit, int chanceBasisPoints,
            boolean mineralYieldEligible, boolean bonusSlot) {
            this.key = Objects.requireNonNull(key, "key");
            if (amountPerTrial < 0L) {
                throw new IllegalArgumentException("Negative output amountPerTrial: " + amountPerTrial);
            }
            if (trialsPerRootUnit <= 0L) {
                throw new IllegalArgumentException("Non-positive trialsPerRootUnit: " + trialsPerRootUnit);
            }
            this.amountPerTrial = amountPerTrial;
            this.trialsPerRootUnit = trialsPerRootUnit;
            this.chanceBasisPoints = Math.max(0, Math.min(10000, chanceBasisPoints));
            this.mineralYieldEligible = mineralYieldEligible;
            this.bonusSlot = bonusSlot;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ProbabilisticOutput<?>)) return false;
            ProbabilisticOutput<?> that = (ProbabilisticOutput<?>) o;
            return amountPerTrial == that.amountPerTrial && trialsPerRootUnit == that.trialsPerRootUnit
                && chanceBasisPoints == that.chanceBasisPoints
                && mineralYieldEligible == that.mineralYieldEligible
                && bonusSlot == that.bonusSlot
                && key.equals(that.key);
        }

        @Override
        public int hashCode() {
            int result = key.hashCode();
            result = 31 * result + Long.hashCode(amountPerTrial);
            result = 31 * result + Long.hashCode(trialsPerRootUnit);
            result = 31 * result + chanceBasisPoints;
            result = 31 * result + (mineralYieldEligible ? 1 : 0);
            result = 31 * result + (bonusSlot ? 1 : 0);
            return result;
        }

        @Override
        public String toString() {
            return "ProbabilisticOutput{key=" + key
                + ", amountPerTrial="
                + amountPerTrial
                + ", trialsPerRootUnit="
                + trialsPerRootUnit
                + ", chanceBasisPoints="
                + chanceBasisPoints
                + ", mineralYieldEligible="
                + mineralYieldEligible
                + ", bonusSlot="
                + bonusSlot
                + '}';
        }
    }

    public static final class CompiledStep<R> {

        public final int nodeIndex;
        public final long graphId;
        public final int processOrdinal;
        public final int moduleOrdinal;
        public final R recipeRef;
        public final long unitInputMultiplier;
        public final int recipeDurationTicks;
        public final long recipeEut;
        public final boolean billsEnergy;
        public final long requiredEnergyTierEut;
        public final double stepTimeTicks;
        public final long stepSteamPerExec;
        public final long stepEnergyPerExec;

        public CompiledStep(int nodeIndex, long graphId, int processOrdinal, int moduleOrdinal, R recipeRef,
            long unitInputMultiplier, int recipeDurationTicks, long recipeEut, boolean billsEnergy,
            long requiredEnergyTierEut, double stepTimeTicks, long stepSteamPerExec, long stepEnergyPerExec) {
            this.nodeIndex = nodeIndex;
            this.graphId = graphId;
            this.processOrdinal = processOrdinal;
            this.moduleOrdinal = moduleOrdinal;
            this.recipeRef = recipeRef;
            this.unitInputMultiplier = unitInputMultiplier;
            this.recipeDurationTicks = recipeDurationTicks;
            this.recipeEut = recipeEut;
            this.billsEnergy = billsEnergy;
            this.requiredEnergyTierEut = requiredEnergyTierEut;
            this.stepTimeTicks = stepTimeTicks;
            this.stepSteamPerExec = stepSteamPerExec;
            this.stepEnergyPerExec = stepEnergyPerExec;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CompiledStep<?>)) return false;
            CompiledStep<?> that = (CompiledStep<?>) o;
            return nodeIndex == that.nodeIndex && graphId == that.graphId
                && processOrdinal == that.processOrdinal
                && moduleOrdinal == that.moduleOrdinal
                && unitInputMultiplier == that.unitInputMultiplier
                && recipeDurationTicks == that.recipeDurationTicks
                && recipeEut == that.recipeEut
                && billsEnergy == that.billsEnergy
                && requiredEnergyTierEut == that.requiredEnergyTierEut
                && Double.compare(that.stepTimeTicks, stepTimeTicks) == 0
                && stepSteamPerExec == that.stepSteamPerExec
                && stepEnergyPerExec == that.stepEnergyPerExec
                && Objects.equals(recipeRef, that.recipeRef);
        }

        @Override
        public int hashCode() {
            int result = nodeIndex;
            result = 31 * result + Long.hashCode(graphId);
            result = 31 * result + processOrdinal;
            result = 31 * result + moduleOrdinal;
            result = 31 * result + Objects.hashCode(recipeRef);
            result = 31 * result + Long.hashCode(unitInputMultiplier);
            result = 31 * result + recipeDurationTicks;
            result = 31 * result + Long.hashCode(recipeEut);
            result = 31 * result + (billsEnergy ? 1 : 0);
            result = 31 * result + Long.hashCode(requiredEnergyTierEut);
            result = 31 * result + Double.hashCode(stepTimeTicks);
            result = 31 * result + Long.hashCode(stepSteamPerExec);
            result = 31 * result + Long.hashCode(stepEnergyPerExec);
            return result;
        }
    }

    public static final class PlanCacheKey<K> {

        public final long graphEpoch;
        public final long graphSetFingerprint;
        public final int tier;
        public final int heat;
        public final long voltage;
        public final boolean ignoreFluids;
        public final boolean ignoreEnergy;
        public final boolean fluidRoot;
        public final K rootKey;
        public final int entryGraphIndex;
        public final int entryNodeIndex;
        public final long auxSignature;

        private final int cachedHashCode;

        public PlanCacheKey(long graphEpoch, long graphSetFingerprint, int tier, int heat, long voltage,
            boolean ignoreFluids, boolean ignoreEnergy, boolean fluidRoot, K rootKey, int entryGraphIndex,
            int entryNodeIndex, long auxSignature) {
            this.graphEpoch = graphEpoch;
            this.graphSetFingerprint = graphSetFingerprint;
            this.tier = tier;
            this.heat = heat;
            this.voltage = voltage;
            this.ignoreFluids = ignoreFluids;
            this.ignoreEnergy = ignoreEnergy;
            this.fluidRoot = fluidRoot;
            this.rootKey = rootKey;
            this.entryGraphIndex = entryGraphIndex;
            this.entryNodeIndex = entryNodeIndex;
            this.auxSignature = auxSignature;
            this.cachedHashCode = computeHashCode();
        }

        private int computeHashCode() {
            int result = Long.hashCode(graphEpoch);
            result = 31 * result + Long.hashCode(graphSetFingerprint);
            result = 31 * result + tier;
            result = 31 * result + heat;
            result = 31 * result + Long.hashCode(voltage);
            result = 31 * result + (ignoreFluids ? 1 : 0);
            result = 31 * result + (ignoreEnergy ? 1 : 0);
            result = 31 * result + (fluidRoot ? 1 : 0);
            result = 31 * result + Objects.hashCode(rootKey);
            result = 31 * result + entryGraphIndex;
            result = 31 * result + entryNodeIndex;
            result = 31 * result + Long.hashCode(auxSignature);
            return result;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PlanCacheKey<?>)) return false;
            PlanCacheKey<?> that = (PlanCacheKey<?>) o;
            return graphEpoch == that.graphEpoch && graphSetFingerprint == that.graphSetFingerprint
                && tier == that.tier
                && heat == that.heat
                && voltage == that.voltage
                && ignoreFluids == that.ignoreFluids
                && ignoreEnergy == that.ignoreEnergy
                && fluidRoot == that.fluidRoot
                && entryGraphIndex == that.entryGraphIndex
                && entryNodeIndex == that.entryNodeIndex
                && auxSignature == that.auxSignature
                && Objects.equals(rootKey, that.rootKey);
        }

        @Override
        public int hashCode() {
            return cachedHashCode;
        }
    }

    public static final class PreflightPlan<IK, FK> {

        public final boolean ok;
        public final FallbackReason fallbackReason;
        public final long batches;
        public final long executedRoots;
        public final Map<IK, Long> consumedItems;
        public final Map<FK, Long> consumedFluids;
        public final Map<IK, Long> deterministicOutputs;
        public final Map<FK, Long> outputFluids;
        public final double totalPathTicks;
        public final long workSteam;
        public final long recipeEnergy;
        public final long maxRequiredEut;
        public final int usedModuleMask;

        private PreflightPlan(boolean ok, FallbackReason fallbackReason, long batches, long executedRoots,
            Map<IK, Long> consumedItems, Map<FK, Long> consumedFluids, Map<IK, Long> deterministicOutputs,
            Map<FK, Long> outputFluids, double totalPathTicks, long workSteam, long recipeEnergy, long maxRequiredEut,
            int usedModuleMask) {
            this.ok = ok;
            this.fallbackReason = fallbackReason;
            this.batches = batches;
            this.executedRoots = executedRoots;
            this.consumedItems = consumedItems;
            this.consumedFluids = consumedFluids;
            this.deterministicOutputs = deterministicOutputs;
            this.outputFluids = outputFluids;
            this.totalPathTicks = totalPathTicks;
            this.workSteam = workSteam;
            this.recipeEnergy = recipeEnergy;
            this.maxRequiredEut = maxRequiredEut;
            this.usedModuleMask = usedModuleMask;
        }

        public static <IK, FK> PreflightPlan<IK, FK> fallback(FallbackReason reason) {
            return new PreflightPlan<>(
                false,
                reason == null ? FallbackReason.NONE : reason,
                0L,
                0L,
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyMap(),
                0.0,
                0L,
                0L,
                0L,
                0);
        }

        public static <IK, FK> PreflightPlan<IK, FK> ready(long batches, long executedRoots,
            Map<IK, Long> consumedItems, Map<FK, Long> consumedFluids, Map<IK, Long> deterministicOutputs,
            Map<FK, Long> outputFluids, double totalPathTicks, long workSteam, long recipeEnergy, long maxRequiredEut,
            int usedModuleMask) {
            return new PreflightPlan<>(
                true,
                FallbackReason.NONE,
                batches,
                executedRoots,
                unmodifiableMapCopy(consumedItems),
                unmodifiableMapCopy(consumedFluids),
                unmodifiableMapCopy(deterministicOutputs),
                unmodifiableMapCopy(outputFluids),
                totalPathTicks,
                workSteam,
                recipeEnergy,
                maxRequiredEut,
                usedModuleMask);
        }
    }

    public static final class EvaluationResult<IK, FK> {

        public final boolean usedCompiledPlan;
        public final FallbackReason fallbackReason;
        public final long executedRoots;
        public final Map<IK, Long> consumedItems;
        public final Map<FK, Long> consumedFluids;
        public final Map<IK, Long> outputs;
        public final Map<IK, Long> bonuses;
        public final Map<FK, Long> outputFluids;
        public final double totalPathTicks;
        public final long workSteam;
        public final long recipeEnergy;
        public final long maxRequiredEut;
        public final int usedModuleMask;

        private EvaluationResult(boolean usedCompiledPlan, FallbackReason fallbackReason, long executedRoots,
            Map<IK, Long> consumedItems, Map<FK, Long> consumedFluids, Map<IK, Long> outputs, Map<IK, Long> bonuses,
            Map<FK, Long> outputFluids, double totalPathTicks, long workSteam, long recipeEnergy, long maxRequiredEut,
            int usedModuleMask) {
            this.usedCompiledPlan = usedCompiledPlan;
            this.fallbackReason = fallbackReason;
            this.executedRoots = executedRoots;
            this.consumedItems = consumedItems;
            this.consumedFluids = consumedFluids;
            this.outputs = outputs;
            this.bonuses = bonuses;
            this.outputFluids = outputFluids;
            this.totalPathTicks = totalPathTicks;
            this.workSteam = workSteam;
            this.recipeEnergy = recipeEnergy;
            this.maxRequiredEut = maxRequiredEut;
            this.usedModuleMask = usedModuleMask;
        }

        public static <IK, FK> EvaluationResult<IK, FK> fallback(FallbackReason reason) {
            return new EvaluationResult<>(
                false,
                reason == null ? FallbackReason.NONE : reason,
                0L,
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyMap(),
                0.0,
                0L,
                0L,
                0L,
                0);
        }

        public static <IK, FK> EvaluationResult<IK, FK> compiled(long executedRoots, Map<IK, Long> consumedItems,
            Map<FK, Long> consumedFluids, Map<IK, Long> outputs, Map<IK, Long> bonuses, Map<FK, Long> outputFluids,
            double totalPathTicks, long workSteam, long recipeEnergy, long maxRequiredEut, int usedModuleMask) {
            return new EvaluationResult<>(
                true,
                FallbackReason.NONE,
                executedRoots,
                unmodifiableMapCopy(consumedItems),
                unmodifiableMapCopy(consumedFluids),
                unmodifiableMapCopy(outputs),
                unmodifiableMapCopy(bonuses),
                unmodifiableMapCopy(outputFluids),
                totalPathTicks,
                workSteam,
                recipeEnergy,
                maxRequiredEut,
                usedModuleMask);
        }
    }

    private final CompileStatus status;
    private final FallbackReason fallbackReason;
    private final PlanCacheKey<?> key;
    private final long rootUnit;
    private final List<ResourceAmount<IK>> netItemInputs;
    private final List<ResourceAmount<FK>> netFluidInputs;
    private final List<ResourceAmount<IK>> deterministicItemOutputs;
    private final List<ProbabilisticOutput<IK>> probabilisticItemOutputs;
    private final List<ResourceAmount<FK>> deterministicFluidOutputs;
    private final List<CompiledStep<R>> steps;
    private final int usedModuleMask;
    private final long maxRequiredEut;
    private final long workSteamPerRootUnit;
    private final long recipeEnergyPerRootUnit;
    private final double pathTicksPerRootUnit;

    private CompiledChainPlan(CompileStatus status, FallbackReason fallbackReason, PlanCacheKey<?> key, long rootUnit,
        List<ResourceAmount<IK>> netItemInputs, List<ResourceAmount<FK>> netFluidInputs,
        List<ResourceAmount<IK>> deterministicItemOutputs, List<ProbabilisticOutput<IK>> probabilisticItemOutputs,
        List<ResourceAmount<FK>> deterministicFluidOutputs, List<CompiledStep<R>> steps, int usedModuleMask,
        long maxRequiredEut, long workSteamPerRootUnit, long recipeEnergyPerRootUnit, double pathTicksPerRootUnit) {
        this.status = status;
        this.fallbackReason = fallbackReason;
        this.key = key;
        this.rootUnit = rootUnit;
        this.netItemInputs = netItemInputs;
        this.netFluidInputs = netFluidInputs;
        this.deterministicItemOutputs = deterministicItemOutputs;
        this.probabilisticItemOutputs = probabilisticItemOutputs;
        this.deterministicFluidOutputs = deterministicFluidOutputs;
        this.steps = steps;
        this.usedModuleMask = usedModuleMask;
        this.maxRequiredEut = maxRequiredEut;
        this.workSteamPerRootUnit = workSteamPerRootUnit;
        this.recipeEnergyPerRootUnit = recipeEnergyPerRootUnit;
        this.pathTicksPerRootUnit = pathTicksPerRootUnit;
    }

    public static <IK, FK, R> CompiledChainPlan<IK, FK, R> interpreterOnly(PlanCacheKey<?> key, FallbackReason reason) {
        return new CompiledChainPlan<>(
            CompileStatus.INTERPRETER_ONLY,
            reason == null ? FallbackReason.NONE : reason,
            key,
            0L,
            Collections.emptyList(),
            Collections.emptyList(),
            Collections.emptyList(),
            Collections.emptyList(),
            Collections.emptyList(),
            Collections.emptyList(),
            0,
            0L,
            0L,
            0L,
            0.0);
    }

    public static <IK, FK, R> CompiledChainPlan<IK, FK, R> compiled(PlanCacheKey<?> key, long rootUnit,
        List<ResourceAmount<IK>> netItemInputs, List<ResourceAmount<FK>> netFluidInputs,
        List<ResourceAmount<IK>> deterministicItemOutputs, List<ProbabilisticOutput<IK>> probabilisticItemOutputs,
        List<ResourceAmount<FK>> deterministicFluidOutputs, List<CompiledStep<R>> steps, int usedModuleMask,
        long maxRequiredEut, long workSteamPerRootUnit, long recipeEnergyPerRootUnit, double pathTicksPerRootUnit) {
        if (rootUnit <= 0L) {
            throw new IllegalArgumentException("rootUnit must be positive: " + rootUnit);
        }
        return new CompiledChainPlan<>(
            CompileStatus.COMPILED,
            FallbackReason.NONE,
            key,
            rootUnit,
            unmodifiableListCopy(netItemInputs),
            unmodifiableListCopy(netFluidInputs),
            unmodifiableListCopy(deterministicItemOutputs),
            unmodifiableListCopy(probabilisticItemOutputs),
            unmodifiableListCopy(deterministicFluidOutputs),
            unmodifiableListCopy(steps),
            usedModuleMask,
            Math.max(0L, maxRequiredEut),
            Math.max(0L, workSteamPerRootUnit),
            Math.max(0L, recipeEnergyPerRootUnit),
            Math.max(0.0, pathTicksPerRootUnit));
    }

    public CompileStatus status() {
        return status;
    }

    public FallbackReason fallbackReason() {
        return fallbackReason;
    }

    public PlanCacheKey<?> key() {
        return key;
    }

    public long rootUnit() {
        return rootUnit;
    }

    public List<ResourceAmount<IK>> netItemInputs() {
        return netItemInputs;
    }

    public List<ResourceAmount<FK>> netFluidInputs() {
        return netFluidInputs;
    }

    public List<ResourceAmount<IK>> deterministicItemOutputs() {
        return deterministicItemOutputs;
    }

    public List<ProbabilisticOutput<IK>> probabilisticItemOutputs() {
        return probabilisticItemOutputs;
    }

    public List<ResourceAmount<FK>> deterministicFluidOutputs() {
        return deterministicFluidOutputs;
    }

    public List<CompiledStep<R>> steps() {
        return steps;
    }

    public int usedModuleMask() {
        return usedModuleMask;
    }

    public long maxRequiredEut() {
        return maxRequiredEut;
    }

    public long workSteamPerRootUnit() {
        return workSteamPerRootUnit;
    }

    public long recipeEnergyPerRootUnit() {
        return recipeEnergyPerRootUnit;
    }

    public double pathTicksPerRootUnit() {
        return pathTicksPerRootUnit;
    }

    /**
     * Verifies all compiled steps remain live without allocating intermediate collections.
     */
    public boolean isLive(Predicate<CompiledStep<R>> stepLivenessCheck) {
        if (status != CompileStatus.COMPILED) {
            return false;
        }
        if (stepLivenessCheck == null) {
            return true;
        }
        for (int i = 0, n = steps.size(); i < n; i++) {
            if (!stepLivenessCheck.test(steps.get(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Zero-RNG preflight validation against live stock with exact overflow-checked arithmetic.
     * Callers must validate all runtime constraints on the returned {@link PreflightPlan} before
     * calling {@link #materialize} so failed preflights never mutate caller RNG state.
     */
    public PreflightPlan<IK, FK> preflight(long requestedRoots, Map<IK, Long> availableItems,
        Map<FK, Long> availableFluids, boolean ignoreFluids) {
        return preflight(requestedRoots, availableItems, availableFluids, 0.0, ignoreFluids);
    }

    /**
     * Zero-RNG preflight validation against live stock with exact overflow-checked arithmetic,
     * including worst-case {@code mineralYieldBonus} scaling and multi-step auxiliary parity checks.
     */
    public PreflightPlan<IK, FK> preflight(long requestedRoots, Map<IK, Long> availableItems,
        Map<FK, Long> availableFluids, double mineralYieldBonus, boolean ignoreFluids) {
        if (status != CompileStatus.COMPILED) {
            return PreflightPlan.fallback(fallbackReason);
        }
        if (requestedRoots <= 0L || rootUnit <= 0L) {
            return PreflightPlan.fallback(FallbackReason.STOCK_CONTENTION);
        }
        if (!Double.isFinite(mineralYieldBonus)) {
            return PreflightPlan.fallback(FallbackReason.ARITHMETIC_OVERFLOW);
        }

        // Verify all required catalysts meet their minimum threshold in live stock.
        for (int i = 0, n = netItemInputs.size(); i < n; i++) {
            ResourceAmount<IK> in = netItemInputs.get(i);
            if (in.catalyst && getAvailable(availableItems, in.key) < Math.max(1L, in.amount)) {
                return PreflightPlan.fallback(FallbackReason.STOCK_CONTENTION);
            }
        }
        if (!ignoreFluids) {
            for (int i = 0, n = netFluidInputs.size(); i < n; i++) {
                ResourceAmount<FK> fin = netFluidInputs.get(i);
                if (fin.catalyst && getAvailable(availableFluids, fin.key) < Math.max(1L, fin.amount)) {
                    return PreflightPlan.fallback(FallbackReason.STOCK_CONTENTION);
                }
            }
        }

        // Converge affordable batch count against all non-catalyst item/fluid inputs.
        // For multi-step chains, the greedy per-step interpreter consumes all roots affordable at
        // step 0 and emits leftover intermediates if a downstream auxiliary input runs short.
        // Shrinking batches in preflight would diverge from that behavior, so any non-root auxiliary
        // shortage below root-affordable batches must fall back to STOCK_CONTENTION before RNG.
        long batches = requestedRoots / rootUnit;
        if (batches <= 0L) {
            return PreflightPlan.fallback(FallbackReason.STOCK_CONTENTION);
        }
        boolean multiStep = steps.size() > 1;
        Object rootKey = key != null ? key.rootKey : null;
        boolean fluidRoot = key != null && key.fluidRoot;
        if (multiStep && rootKey != null) {
            if (!fluidRoot) {
                for (int i = 0, n = netItemInputs.size(); i < n; i++) {
                    ResourceAmount<IK> in = netItemInputs.get(i);
                    if (!in.catalyst && in.amount > 0L && rootKey.equals(in.key)) {
                        long avail = getAvailable(availableItems, in.key);
                        batches = Math.min(batches, avail / in.amount);
                        if (batches <= 0L) {
                            return PreflightPlan.fallback(FallbackReason.STOCK_CONTENTION);
                        }
                    }
                }
            } else if (!ignoreFluids) {
                for (int i = 0, n = netFluidInputs.size(); i < n; i++) {
                    ResourceAmount<FK> fin = netFluidInputs.get(i);
                    if (!fin.catalyst && fin.amount > 0L && rootKey.equals(fin.key)) {
                        long avail = getAvailable(availableFluids, fin.key);
                        batches = Math.min(batches, avail / fin.amount);
                        if (batches <= 0L) {
                            return PreflightPlan.fallback(FallbackReason.STOCK_CONTENTION);
                        }
                    }
                }
            }
        }
        for (int i = 0, n = netItemInputs.size(); i < n; i++) {
            ResourceAmount<IK> in = netItemInputs.get(i);
            if (!in.catalyst && in.amount > 0L) {
                long avail = getAvailable(availableItems, in.key);
                long affordable = avail / in.amount;
                boolean isRootItem = !fluidRoot && rootKey != null && rootKey.equals(in.key);
                if (multiStep && !isRootItem) {
                    if (affordable < batches) {
                        return PreflightPlan.fallback(FallbackReason.STOCK_CONTENTION);
                    }
                } else {
                    batches = Math.min(batches, affordable);
                    if (batches <= 0L) {
                        return PreflightPlan.fallback(FallbackReason.STOCK_CONTENTION);
                    }
                }
            }
        }
        if (!ignoreFluids) {
            for (int i = 0, n = netFluidInputs.size(); i < n; i++) {
                ResourceAmount<FK> fin = netFluidInputs.get(i);
                if (!fin.catalyst && fin.amount > 0L) {
                    long avail = getAvailable(availableFluids, fin.key);
                    long affordable = avail / fin.amount;
                    boolean isRootFluid = fluidRoot && rootKey != null && rootKey.equals(fin.key);
                    if (multiStep && !isRootFluid) {
                        if (affordable < batches) {
                            return PreflightPlan.fallback(FallbackReason.STOCK_CONTENTION);
                        }
                    } else {
                        batches = Math.min(batches, affordable);
                        if (batches <= 0L) {
                            return PreflightPlan.fallback(FallbackReason.STOCK_CONTENTION);
                        }
                    }
                }
            }
        }

        try {
            long executedRoots = Math.multiplyExact(batches, rootUnit);

            Map<IK, Long> consumedItems = new LinkedHashMap<>();
            for (int i = 0, n = netItemInputs.size(); i < n; i++) {
                ResourceAmount<IK> in = netItemInputs.get(i);
                if (!in.catalyst && in.amount > 0L) {
                    addExact(consumedItems, in.key, Math.multiplyExact(in.amount, batches));
                }
            }

            Map<FK, Long> consumedFluids = new LinkedHashMap<>();
            if (!ignoreFluids) {
                for (int i = 0, n = netFluidInputs.size(); i < n; i++) {
                    ResourceAmount<FK> fin = netFluidInputs.get(i);
                    if (!fin.catalyst && fin.amount > 0L) {
                        addExact(consumedFluids, fin.key, Math.multiplyExact(fin.amount, batches));
                    }
                }
            }

            Map<IK, Long> deterministicOutputs = new LinkedHashMap<>();
            for (int i = 0, n = deterministicItemOutputs.size(); i < n; i++) {
                ResourceAmount<IK> out = deterministicItemOutputs.get(i);
                if (out.amount > 0L) {
                    addExact(deterministicOutputs, out.key, Math.multiplyExact(out.amount, batches));
                }
            }

            // Worst-case probabilistic trial, output-amount, and mineralYieldBonus overflow check without touching RNG.
            double effectiveBonus = Math.max(0.0, mineralYieldBonus);
            Map<IK, Long> worstCaseOutputs = new LinkedHashMap<>(deterministicOutputs);
            Map<IK, Long> worstCaseBonuses = new LinkedHashMap<>();
            for (int i = 0, n = probabilisticItemOutputs.size(); i < n; i++) {
                ProbabilisticOutput<IK> pout = probabilisticItemOutputs.get(i);
                if (pout.amountPerTrial <= 0L || pout.chanceBasisPoints <= 0) {
                    continue;
                }
                long totalTrials = Math.multiplyExact(batches, pout.trialsPerRootUnit);
                long maxOrdinaryAmount = Math.multiplyExact(totalTrials, pout.amountPerTrial);
                addExact(worstCaseOutputs, pout.key, maxOrdinaryAmount);
                if (effectiveBonus > 0.0 && pout.mineralYieldEligible) {
                    long maxExtraAmount = 0L;
                    if (pout.chanceBasisPoints < 10000) {
                        maxExtraAmount = maxOrdinaryAmount;
                    } else if (maxOrdinaryAmount > 0L) {
                        double floorVal = Math.floor(effectiveBonus);
                        if (floorVal >= (double) Long.MAX_VALUE) {
                            return PreflightPlan.fallback(FallbackReason.ARITHMETIC_OVERFLOW);
                        }
                        long guaranteedMultiplier = (long) floorVal;
                        double fractionalBonus = effectiveBonus - guaranteedMultiplier;
                        long guaranteedExtra = Math.multiplyExact(maxOrdinaryAmount, guaranteedMultiplier);
                        long maxSampledExtra = fractionalBonus > 0.0 ? maxOrdinaryAmount : 0L;
                        maxExtraAmount = Math.addExact(guaranteedExtra, maxSampledExtra);
                        addExact(worstCaseOutputs, pout.key, maxExtraAmount);
                    }
                    if (pout.bonusSlot && maxExtraAmount > 0L) {
                        addExact(worstCaseBonuses, pout.key, maxExtraAmount);
                    }
                }
            }

            Map<FK, Long> outputFluids = new LinkedHashMap<>();
            for (int i = 0, n = deterministicFluidOutputs.size(); i < n; i++) {
                ResourceAmount<FK> fout = deterministicFluidOutputs.get(i);
                if (fout.amount > 0L) {
                    addExact(outputFluids, fout.key, Math.multiplyExact(fout.amount, batches));
                }
            }

            double totalPathTicks = pathTicksPerRootUnit * batches;
            if (!Double.isFinite(totalPathTicks)) {
                return PreflightPlan.fallback(FallbackReason.ARITHMETIC_OVERFLOW);
            }
            long workSteam = Math.multiplyExact(workSteamPerRootUnit, batches);
            long recipeEnergy = Math.multiplyExact(recipeEnergyPerRootUnit, batches);

            return PreflightPlan.ready(
                batches,
                executedRoots,
                consumedItems,
                consumedFluids,
                deterministicOutputs,
                outputFluids,
                totalPathTicks,
                workSteam,
                recipeEnergy,
                maxRequiredEut,
                usedModuleMask);
        } catch (ArithmeticException overflow) {
            return PreflightPlan.fallback(FallbackReason.ARITHMETIC_OVERFLOW);
        }
    }

    /**
     * Materializes probabilistic outputs and bonuses for a validated {@link PreflightPlan} using
     * {@link CenterBinomial#samplePlannerLong} to preserve exact RNG parity with {@link CenterPlanner.Session}.
     */
    public EvaluationResult<IK, FK> materialize(PreflightPlan<IK, FK> preflight, double mineralYieldBonus, Random rng) {
        if (preflight == null) {
            return EvaluationResult.fallback(FallbackReason.STOCK_CONTENTION);
        }
        if (!preflight.ok) {
            return EvaluationResult.fallback(preflight.fallbackReason);
        }
        if (!Double.isFinite(mineralYieldBonus)) {
            return EvaluationResult.fallback(FallbackReason.ARITHMETIC_OVERFLOW);
        }

        try {
            Map<IK, Long> outputs = new LinkedHashMap<>(preflight.deterministicOutputs);
            Map<IK, Long> bonuses = new LinkedHashMap<>();
            Random effectiveRng = rng;
            double effectiveBonus = Math.max(0.0, mineralYieldBonus);
            long batches = preflight.batches;

            for (int i = 0, n = probabilisticItemOutputs.size(); i < n; i++) {
                ProbabilisticOutput<IK> pout = probabilisticItemOutputs.get(i);
                if (pout.amountPerTrial <= 0L || pout.chanceBasisPoints <= 0) {
                    continue;
                }
                double chance = pout.chanceBasisPoints / 10000.0;
                if (effectiveRng == null && (chance < 1.0 || (effectiveBonus > 0.0 && pout.mineralYieldEligible))) {
                    effectiveRng = new Random();
                }
                long totalTrials = Math.multiplyExact(batches, pout.trialsPerRootUnit);
                long ordinaryTrials = CenterBinomial.samplePlannerLong(effectiveRng, totalTrials, chance);
                long ordinaryAmount = Math.multiplyExact(ordinaryTrials, pout.amountPerTrial);
                if (ordinaryAmount > 0L) {
                    addExact(outputs, pout.key, ordinaryAmount);
                }
                if (effectiveBonus > 0.0 && pout.mineralYieldEligible) {
                    long extraAmount = 0L;
                    if (chance > 0.0 && chance < 1.0) {
                        long remainingTrials = totalTrials - ordinaryTrials;
                        if (remainingTrials > 0L) {
                            double bonusProb = Math.min(1.0 - chance, chance * effectiveBonus) / (1.0 - chance);
                            long extraTrials = CenterBinomial
                                .samplePlannerLong(effectiveRng, remainingTrials, bonusProb);
                            extraAmount = Math.multiplyExact(extraTrials, pout.amountPerTrial);
                        }
                    } else if (chance >= 1.0 && ordinaryAmount > 0L) {
                        double floorVal = Math.floor(effectiveBonus);
                        if (floorVal >= (double) Long.MAX_VALUE) {
                            return EvaluationResult.fallback(FallbackReason.ARITHMETIC_OVERFLOW);
                        }
                        long guaranteedMultiplier = (long) floorVal;
                        double fractionalBonus = effectiveBonus - guaranteedMultiplier;
                        long guaranteedExtra = Math.multiplyExact(ordinaryAmount, guaranteedMultiplier);
                        long sampledExtra = fractionalBonus > 0.0
                            ? CenterBinomial.samplePlannerLong(effectiveRng, ordinaryAmount, fractionalBonus)
                            : 0L;
                        extraAmount = Math.addExact(guaranteedExtra, sampledExtra);
                    }
                    if (extraAmount > 0L) {
                        addExact(outputs, pout.key, extraAmount);
                        if (pout.bonusSlot) {
                            addExact(bonuses, pout.key, extraAmount);
                        }
                    }
                }
            }

            return EvaluationResult.compiled(
                preflight.executedRoots,
                preflight.consumedItems,
                preflight.consumedFluids,
                outputs,
                bonuses,
                preflight.outputFluids,
                preflight.totalPathTicks,
                preflight.workSteam,
                preflight.recipeEnergy,
                preflight.maxRequiredEut,
                preflight.usedModuleMask);
        } catch (ArithmeticException overflow) {
            return EvaluationResult.fallback(FallbackReason.ARITHMETIC_OVERFLOW);
        }
    }

    /**
     * Evaluates this compiled net-recipe plan against live stock in O(|inputs| + |outputs|).
     */
    public EvaluationResult<IK, FK> evaluate(long requestedRoots, Map<IK, Long> availableItems,
        Map<FK, Long> availableFluids, double mineralYieldBonus, boolean ignoreFluids, Random rng) {
        PreflightPlan<IK, FK> preflight = preflight(
            requestedRoots,
            availableItems,
            availableFluids,
            mineralYieldBonus,
            ignoreFluids);
        return materialize(preflight, mineralYieldBonus, rng);
    }

    static <K> void addExact(Map<K, Long> target, K key, long delta) {
        if (delta <= 0L) return;
        Long existing = target.get(key);
        long next = existing == null ? delta : Math.addExact(existing.longValue(), delta);
        target.put(key, next);
    }

    private static <K> long getAvailable(Map<K, Long> stock, K key) {
        if (stock == null) return 0L;
        Long v = stock.get(key);
        return v == null || v.longValue() <= 0L ? 0L : v.longValue();
    }

    private static <T> List<T> unmodifiableListCopy(List<T> source) {
        if (source == null || source.isEmpty()) return Collections.emptyList();
        return Collections.unmodifiableList(new ArrayList<>(source));
    }

    private static <K, V> Map<K, V> unmodifiableMapCopy(Map<K, V> source) {
        if (source == null || source.isEmpty()) return Collections.emptyMap();
        return Collections.unmodifiableMap(new LinkedHashMap<>(source));
    }
}
