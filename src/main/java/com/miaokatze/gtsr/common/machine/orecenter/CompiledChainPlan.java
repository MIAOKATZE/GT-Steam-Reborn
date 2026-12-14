// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
        EMPTY_CHAIN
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
        public final long amount;
        public final int chanceBasisPoints;
        public final boolean mineralYieldEligible;
        public final boolean bonusSlot;

        public ProbabilisticOutput(K key, long amount, int chanceBasisPoints, boolean mineralYieldEligible,
            boolean bonusSlot) {
            this.key = Objects.requireNonNull(key, "key");
            if (amount < 0L) {
                throw new IllegalArgumentException("Negative output amount: " + amount);
            }
            this.amount = amount;
            this.chanceBasisPoints = Math.max(0, Math.min(10000, chanceBasisPoints));
            this.mineralYieldEligible = mineralYieldEligible;
            this.bonusSlot = bonusSlot;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ProbabilisticOutput<?>)) return false;
            ProbabilisticOutput<?> that = (ProbabilisticOutput<?>) o;
            return amount == that.amount && chanceBasisPoints == that.chanceBasisPoints
                && mineralYieldEligible == that.mineralYieldEligible
                && bonusSlot == that.bonusSlot
                && key.equals(that.key);
        }

        @Override
        public int hashCode() {
            int result = key.hashCode();
            result = 31 * result + Long.hashCode(amount);
            result = 31 * result + chanceBasisPoints;
            result = 31 * result + (mineralYieldEligible ? 1 : 0);
            result = 31 * result + (bonusSlot ? 1 : 0);
            return result;
        }

        @Override
        public String toString() {
            return "ProbabilisticOutput{key=" + key
                + ", amount="
                + amount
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
     * Evaluates this compiled net-recipe plan against live stock in O(|inputs| + |outputs|).
     */
    public EvaluationResult<IK, FK> evaluate(long requestedRoots, Map<IK, Long> availableItems,
        Map<FK, Long> availableFluids, double mineralYieldBonus, boolean ignoreFluids, Random rng) {
        if (status != CompileStatus.COMPILED) {
            return EvaluationResult.fallback(fallbackReason);
        }
        if (requestedRoots <= 0L || rootUnit <= 0L) {
            return EvaluationResult.fallback(FallbackReason.STOCK_CONTENTION);
        }

        // Verify all required catalysts are present in live stock.
        for (int i = 0, n = netItemInputs.size(); i < n; i++) {
            ResourceAmount<IK> in = netItemInputs.get(i);
            if (in.catalyst && getAvailable(availableItems, in.key) <= 0L) {
                return EvaluationResult.fallback(FallbackReason.STOCK_CONTENTION);
            }
        }
        if (!ignoreFluids) {
            for (int i = 0, n = netFluidInputs.size(); i < n; i++) {
                ResourceAmount<FK> fin = netFluidInputs.get(i);
                if (fin.catalyst && getAvailable(availableFluids, fin.key) <= 0L) {
                    return EvaluationResult.fallback(FallbackReason.STOCK_CONTENTION);
                }
            }
        }

        // Converge affordable batch count against all non-catalyst item/fluid inputs.
        long batches = requestedRoots / rootUnit;
        if (batches <= 0L) {
            return EvaluationResult.fallback(FallbackReason.STOCK_CONTENTION);
        }
        for (int i = 0, n = netItemInputs.size(); i < n; i++) {
            ResourceAmount<IK> in = netItemInputs.get(i);
            if (!in.catalyst && in.amount > 0L) {
                long avail = getAvailable(availableItems, in.key);
                batches = Math.min(batches, avail / in.amount);
                if (batches <= 0L) {
                    return EvaluationResult.fallback(FallbackReason.STOCK_CONTENTION);
                }
            }
        }
        if (!ignoreFluids) {
            for (int i = 0, n = netFluidInputs.size(); i < n; i++) {
                ResourceAmount<FK> fin = netFluidInputs.get(i);
                if (!fin.catalyst && fin.amount > 0L) {
                    long avail = getAvailable(availableFluids, fin.key);
                    batches = Math.min(batches, avail / fin.amount);
                    if (batches <= 0L) {
                        return EvaluationResult.fallback(FallbackReason.STOCK_CONTENTION);
                    }
                }
            }
        }

        long executedRoots = saturatedMultiply(batches, rootUnit);

        Map<IK, Long> consumedItems = new LinkedHashMap<>();
        for (int i = 0, n = netItemInputs.size(); i < n; i++) {
            ResourceAmount<IK> in = netItemInputs.get(i);
            if (!in.catalyst && in.amount > 0L) {
                addSaturated(consumedItems, in.key, saturatedMultiply(in.amount, batches));
            }
        }

        Map<FK, Long> consumedFluids = new LinkedHashMap<>();
        if (!ignoreFluids) {
            for (int i = 0, n = netFluidInputs.size(); i < n; i++) {
                ResourceAmount<FK> fin = netFluidInputs.get(i);
                if (!fin.catalyst && fin.amount > 0L) {
                    addSaturated(consumedFluids, fin.key, saturatedMultiply(fin.amount, batches));
                }
            }
        }

        Map<IK, Long> outputs = new LinkedHashMap<>();
        for (int i = 0, n = deterministicItemOutputs.size(); i < n; i++) {
            ResourceAmount<IK> out = deterministicItemOutputs.get(i);
            if (out.amount > 0L) {
                addSaturated(outputs, out.key, saturatedMultiply(out.amount, batches));
            }
        }

        Map<IK, Long> bonuses = new LinkedHashMap<>();
        Random effectiveRng = rng;
        double effectiveBonus = Math.max(0.0, mineralYieldBonus);
        for (int i = 0, n = probabilisticItemOutputs.size(); i < n; i++) {
            ProbabilisticOutput<IK> pout = probabilisticItemOutputs.get(i);
            if (pout.amount <= 0L || pout.chanceBasisPoints <= 0) {
                continue;
            }
            double chance = pout.chanceBasisPoints / 10000.0;
            if (effectiveRng == null && (chance < 1.0 || (effectiveBonus > 0.0 && pout.mineralYieldEligible))) {
                effectiveRng = new Random();
            }
            long ordinaryTrials = sampleBinomialLong(effectiveRng, batches, chance);
            long ordinaryAmount = saturatedMultiply(ordinaryTrials, pout.amount);
            if (ordinaryAmount > 0L) {
                addSaturated(outputs, pout.key, ordinaryAmount);
            }
            if (effectiveBonus > 0.0 && pout.mineralYieldEligible) {
                long extraAmount = 0L;
                if (chance > 0.0 && chance < 1.0) {
                    long remainingTrials = batches - ordinaryTrials;
                    if (remainingTrials > 0L) {
                        double bonusProb = Math.min(1.0 - chance, chance * effectiveBonus) / (1.0 - chance);
                        long extraTrials = sampleBinomialLong(effectiveRng, remainingTrials, bonusProb);
                        extraAmount = saturatedMultiply(extraTrials, pout.amount);
                    }
                } else if (chance >= 1.0 && ordinaryAmount > 0L) {
                    long guaranteedMultiplier = (long) Math.floor(effectiveBonus);
                    double fractionalBonus = effectiveBonus - guaranteedMultiplier;
                    long guaranteedExtra = saturatedMultiply(ordinaryAmount, guaranteedMultiplier);
                    long sampledExtra = fractionalBonus > 0.0
                        ? sampleBinomialLong(effectiveRng, ordinaryAmount, fractionalBonus)
                        : 0L;
                    extraAmount = saturatedAdd(guaranteedExtra, sampledExtra);
                }
                if (extraAmount > 0L) {
                    addSaturated(outputs, pout.key, extraAmount);
                    if (pout.bonusSlot) {
                        addSaturated(bonuses, pout.key, extraAmount);
                    }
                }
            }
        }

        Map<FK, Long> outputFluids = new LinkedHashMap<>();
        for (int i = 0, n = deterministicFluidOutputs.size(); i < n; i++) {
            ResourceAmount<FK> fout = deterministicFluidOutputs.get(i);
            if (fout.amount > 0L) {
                addSaturated(outputFluids, fout.key, saturatedMultiply(fout.amount, batches));
            }
        }

        double totalPathTicks = pathTicksPerRootUnit * batches;
        long workSteam = saturatedMultiply(workSteamPerRootUnit, batches);
        long recipeEnergy = saturatedMultiply(recipeEnergyPerRootUnit, batches);

        return EvaluationResult.compiled(
            executedRoots,
            consumedItems,
            consumedFluids,
            outputs,
            bonuses,
            outputFluids,
            totalPathTicks,
            workSteam,
            recipeEnergy,
            maxRequiredEut,
            usedModuleMask);
    }

    static long sampleBinomialLong(Random rng, long trials, double probability) {
        if (trials <= 0L || probability <= 0.0) {
            return 0L;
        }
        if (probability >= 1.0) {
            return trials;
        }
        if (trials <= Integer.MAX_VALUE) {
            return CenterBinomial.sample(rng, (int) trials, probability);
        }
        long remaining = trials;
        long sampled = 0L;
        while (remaining > 0L) {
            int chunk = (int) Math.min(Integer.MAX_VALUE, remaining);
            sampled = saturatedAdd(sampled, CenterBinomial.sample(rng, chunk, probability));
            remaining -= chunk;
        }
        return sampled;
    }

    static long saturatedAdd(long a, long b) {
        if (a <= 0L) return Math.max(0L, b);
        if (b <= 0L) return a;
        if (a > Long.MAX_VALUE - b) return Long.MAX_VALUE;
        return a + b;
    }

    static long saturatedMultiply(long a, long b) {
        if (a <= 0L || b <= 0L) return 0L;
        if (a > Long.MAX_VALUE / b) return Long.MAX_VALUE;
        return a * b;
    }

    static <K> void addSaturated(Map<K, Long> target, K key, long delta) {
        if (delta <= 0L) return;
        Long existing = target.get(key);
        long next = existing == null ? delta : saturatedAdd(existing.longValue(), delta);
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
