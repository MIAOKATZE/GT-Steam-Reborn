// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java Phase II invariants and policies for {@link CenterPlanner} and {@link MTEMineralIntegrationCenter}.
 * Zero MC/GT {@code <clinit>} dependency so jqwik property tests execute directly against production logic.
 */
public final class CenterPhase2Logic {

    /** Maximum EU/t covered by the 6 non-electric LV ore-processing processes without an energy hatch. */
    public static final long LV_EXEMPT_MAX_EUT = 32L;

    private CenterPhase2Logic() {}

    // -------------------------------------------------------------------------
    // 1. Energy Hatch Voltage-Tier Gate
    // -------------------------------------------------------------------------

    /**
     * Computes {@code max(h.maxEUInput())} across all installed energy hatches (standard + exotic/laser).
     * Negative values are clamped to 0.
     */
    public static long maxEnergyHatchEuPerTick(long... hatchMaxEuInputs) {
        if (hatchMaxEuInputs == null || hatchMaxEuInputs.length == 0) return 0L;
        long max = 0L;
        for (int i = 0; i < hatchMaxEuInputs.length; i++) {
            long v = hatchMaxEuInputs[i];
            if (v > max) max = v;
        }
        return max;
    }

    /**
     * Strict energy hatch voltage-tier gate:
     * permitted iff {@code (process.isLvEnergyExempt() && Math.abs(recipeEut) <= 32L)}
     * OR {@code maxEnergyHatchEuPerTick >= Math.abs(recipeEut)}.
     */
    public static boolean isRecipePermittedByEnergyTier(CenterProcess process, long recipeEut,
        long maxEnergyHatchEuPerTick) {
        long required = Math.abs(recipeEut);
        if (process != null && process.isLvEnergyExempt() && required <= LV_EXEMPT_MAX_EUT) {
            return true;
        }
        return Math.max(0L, maxEnergyHatchEuPerTick) >= required;
    }

    /**
     * Effective voltage ceiling passed to recipe lookup for a process:
     * LV-exempt processes get at least 32 EU/t; all other processes (including RECYCLER) strictly use
     * {@code maxEnergyHatchEuPerTick}.
     */
    public static long effectiveRecipeVoltage(CenterProcess process, long maxEnergyHatchEuPerTick) {
        long clamped = Math.max(0L, maxEnergyHatchEuPerTick);
        if (process != null && process.isLvEnergyExempt()) {
            return Math.max(LV_EXEMPT_MAX_EUT, clamped);
        }
        return clamped;
    }

    /**
     * Returns the minimum energy hatch EU/t required at commit time for a recipe step:
     * 0 if LV-exempt and {@code abs(recipeEut) <= 32}, otherwise {@code abs(recipeEut)}.
     */
    public static long requiredEnergyHatchTierEut(CenterProcess process, long recipeEut) {
        long required = Math.abs(recipeEut);
        if (process != null && process.isLvEnergyExempt() && required <= LV_EXEMPT_MAX_EUT) {
            return 0L;
        }
        return required;
    }

    /**
     * Returns {@code true} iff a recipe step's EU consumption must be billed.
     * LV-exempt processes with 0 standby EU are exempt only up to {@link #LV_EXEMPT_MAX_EUT};
     * any recipe exceeding 32 EU/t is always billed to prevent high-voltage 0-EU bypass.
     */
    public static boolean shouldBillRecipeEnergy(CenterProcess process, int moduleStandbyEu, long recipeEuPerTick) {
        return moduleStandbyEu > 0 || process == null
            || !process.isLvEnergyExempt()
            || Math.abs(recipeEuPerTick) > LV_EXEMPT_MAX_EUT;
    }

    /**
     * Computes steam-accelerated batch duration in ticks using the exact ceiling formula shared by
     * {@link CenterPlanner} and {@link MTEMineralIntegrationCenter}.
     * {@code speedTenths <= 10} returns {@code Math.max(1, baseTicks)}; {@code 12} and {@code 15}
     * match {@code ceil(10L * baseTicks / speedTenths)} bit-for-bit.
     */
    public static int steamDuration(int baseTicks, int speedTenths) {
        int clampedBase = Math.max(1, baseTicks);
        if (speedTenths <= 10) return clampedBase;
        long scaled = 10L * clampedBase;
        long ticks = scaled / speedTenths + (scaled % speedTenths == 0L ? 0L : 1L);
        return (int) Math.max(1L, Math.min(Integer.MAX_VALUE, ticks));
    }

    /**
     * Clamps a snapshot fluid lot quantity against live remaining fluid availability and {@link Integer#MAX_VALUE}.
     */
    public static long clampFluidQuantity(long snapshotQuantity, long liveAvailable) {
        return Math
            .max(0L, Math.min(snapshotQuantity, Math.min((long) Integer.MAX_VALUE, Math.max(0L, liveAvailable))));
    }

    /**
     * Validates that a cross-chain handoff entry index is in bounds {@code [0, nodeCount)} and permitted by the
     * target graph's exclusion rules before indexing into target input queues.
     */
    public static boolean isValidHandoffEntry(int entryIndex, int nodeCount, boolean permittedByExclusions) {
        return entryIndex >= 0 && entryIndex < nodeCount && permittedByExclusions;
    }

    // -------------------------------------------------------------------------
    // 2. Virtual Circuit Filtering & Atomic Rollback
    // -------------------------------------------------------------------------

    /**
     * Returns {@code true} iff a slot item represents a non-consumable virtual circuit or zero-size catalyst
     * that must be filtered out of consumable debits.
     */
    public static boolean isVirtualCircuitOrCatalyst(boolean isCircuitItem, boolean isProgrammableCircuitSlot,
        int stackSize) {
        return isCircuitItem || isProgrammableCircuitSlot || stackSize <= 0;
    }

    /**
     * Filters raw slot descriptors from a programmable/dual/standard bus, keeping only consumable items
     * while preserving virtual circuits untouched.
     */
    public static <T> List<T> filterConsumableEntries(List<T> entries, VirtualCircuitPredicate<T> isVirtualCircuit) {
        if (entries == null || entries.isEmpty()) return Collections.emptyList();
        List<T> result = new ArrayList<>(entries.size());
        for (int i = 0; i < entries.size(); i++) {
            T entry = entries.get(i);
            if (entry != null && !isVirtualCircuit.test(entry)) {
                result.add(entry);
            }
        }
        return result;
    }

    @FunctionalInterface
    public interface VirtualCircuitPredicate<T> {

        boolean test(T entry);
    }

    /** Abstract transactional debit handle supporting extract + compensating rollback restore. */
    public interface TransactionalSlot {

        long take(long amount);

        boolean restore(long amount);
    }

    /** Optional hook invoked after reverse compensation to perform grouped post-write verification. */
    public interface RollbackVerifier {

        boolean verifyAfterRollback(List<DebitOperation> operations, long[] applied, int failedIndex);
    }

    /**
     * Optional custom rollback strategy invoked on short-take or throwing {@code take()} instead of per-slot
     * reverse restore. Implementations must update {@code restored}, {@code unknown}, {@code verifiable}, and
     * {@code stages} for every applied index in {@code [0, lastAppliedIndex]} and return the total unrecovered deficit.
     */
    public interface RollbackExecutor {

        long rollback(List<DebitOperation> operations, long[] applied, long[] restored, boolean[] unknown,
            boolean[] verifiable, DebitFailureStage[] stages, int lastAppliedIndex);
    }

    public enum DebitFailureStage {
        NONE,
        SHORT_TAKE,
        TAKE_THREW_UNKNOWN,
        RESTORE_FAILED,
        RESTORE_THREW,
        POST_VERIFY_FAILED
    }

    public static final class DebitStepRecord {

        public final int index;
        public final long requested;
        public final long taken;
        public final long restored;
        public final boolean verifiable;
        public final boolean unknownEffect;
        public final DebitFailureStage stage;

        public DebitStepRecord(int index, long requested, long taken, long restored, boolean verifiable,
            boolean unknownEffect, DebitFailureStage stage) {
            this.index = index;
            this.requested = requested;
            this.taken = taken;
            this.restored = restored;
            this.verifiable = verifiable;
            this.unknownEffect = unknownEffect;
            this.stage = stage == null ? DebitFailureStage.NONE : stage;
        }
    }

    public static final class DebitOperation {

        public final TransactionalSlot slot;
        public final long requested;

        public DebitOperation(TransactionalSlot slot, long requested) {
            if (slot == null) throw new IllegalArgumentException("slot must not be null");
            if (requested < 0L) throw new IllegalArgumentException("Negative requested amount: " + requested);
            this.slot = slot;
            this.requested = requested;
        }
    }

    public static final class AtomicDebitOutcome {

        public final boolean committed;
        public final boolean rolledBackCleanly;
        public final int failedIndex;
        public final long actualAtFailure;
        public final DebitFailureStage failureStage;
        public final boolean hasUnknownEffect;
        public final long unrecoveredDeficit;
        public final List<DebitStepRecord> stepRecords;

        private AtomicDebitOutcome(boolean committed, boolean rolledBackCleanly, int failedIndex, long actualAtFailure,
            DebitFailureStage failureStage, boolean hasUnknownEffect, long unrecoveredDeficit,
            List<DebitStepRecord> stepRecords) {
            this.committed = committed;
            this.rolledBackCleanly = rolledBackCleanly;
            this.failedIndex = failedIndex;
            this.actualAtFailure = actualAtFailure;
            this.failureStage = failureStage == null ? DebitFailureStage.NONE : failureStage;
            this.hasUnknownEffect = hasUnknownEffect;
            this.unrecoveredDeficit = Math.max(0L, unrecoveredDeficit);
            this.stepRecords = stepRecords == null ? Collections.emptyList()
                : Collections.unmodifiableList(stepRecords);
        }

        public static AtomicDebitOutcome ok() {
            return new AtomicDebitOutcome(
                true,
                true,
                -1,
                0L,
                DebitFailureStage.NONE,
                false,
                0L,
                Collections.emptyList());
        }

        public static AtomicDebitOutcome ok(List<DebitStepRecord> records) {
            return new AtomicDebitOutcome(true, true, -1, 0L, DebitFailureStage.NONE, false, 0L, records);
        }

        public static AtomicDebitOutcome aborted(boolean rolledBackCleanly, int failedIndex, long actualAtFailure) {
            return new AtomicDebitOutcome(
                false,
                rolledBackCleanly,
                failedIndex,
                actualAtFailure,
                rolledBackCleanly ? DebitFailureStage.SHORT_TAKE : DebitFailureStage.RESTORE_FAILED,
                !rolledBackCleanly && actualAtFailure < 0L,
                0L,
                Collections.emptyList());
        }

        public static AtomicDebitOutcome aborted(boolean rolledBackCleanly, int failedIndex, long actualAtFailure,
            DebitFailureStage failureStage, boolean hasUnknownEffect, long unrecoveredDeficit,
            List<DebitStepRecord> records) {
            return new AtomicDebitOutcome(
                false,
                rolledBackCleanly && !hasUnknownEffect,
                failedIndex,
                actualAtFailure,
                failureStage,
                hasUnknownEffect,
                unrecoveredDeficit,
                records);
        }
    }

    /**
     * Executes a list of debit operations atomically. If any operation returns {@code taken != requested} or throws,
     * rolls back all previously applied debits (plus any partial debit on the failing slot) in reverse order.
     * A throwing {@code take()} is always treated as unknown effect (never clean); a throwing {@code restore()}
     * never aborts compensation of earlier applied slots.
     */
    public static AtomicDebitOutcome executeAtomicDebits(List<DebitOperation> operations) {
        return executeAtomicDebits(operations, null, null);
    }

    public static AtomicDebitOutcome executeAtomicDebits(List<DebitOperation> operations, RollbackVerifier verifier) {
        return executeAtomicDebits(operations, verifier, null);
    }

    public static AtomicDebitOutcome executeAtomicDebits(List<DebitOperation> operations, RollbackVerifier verifier,
        RollbackExecutor rollbackExecutor) {
        if (operations == null || operations.isEmpty()) return AtomicDebitOutcome.ok();
        int n = operations.size();
        long[] applied = new long[n];
        long[] restored = new long[n];
        boolean[] unknown = new boolean[n];
        boolean[] verifiable = new boolean[n];
        DebitFailureStage[] stages = new DebitFailureStage[n];
        for (int i = 0; i < n; i++) {
            verifiable[i] = true;
            stages[i] = DebitFailureStage.NONE;
        }
        for (int i = 0; i < n; i++) {
            DebitOperation op = operations.get(i);
            if (op.requested == 0L) continue;
            long taken;
            try {
                taken = op.slot.take(op.requested);
            } catch (RuntimeException failure) {
                // take() may have partially or fully debited before throwing: never report clean.
                applied[i] = -1L;
                unknown[i] = true;
                verifiable[i] = false;
                stages[i] = DebitFailureStage.TAKE_THREW_UNKNOWN;
                long deficit = runRollbackExecutorOrPrefix(
                    rollbackExecutor,
                    operations,
                    applied,
                    restored,
                    unknown,
                    verifiable,
                    stages,
                    i - 1);
                if (verifier != null) {
                    try {
                        verifier.verifyAfterRollback(operations, applied, i);
                    } catch (RuntimeException ignored) {
                        // Already quarantined due to TAKE_THREW_UNKNOWN.
                    }
                }
                return AtomicDebitOutcome.aborted(
                    false,
                    i,
                    -1L,
                    DebitFailureStage.TAKE_THREW_UNKNOWN,
                    true,
                    deficit,
                    buildRecords(operations, applied, restored, verifiable, unknown, stages, i + 1));
            }
            if (taken != op.requested) {
                boolean clean = true;
                boolean hasUnknown = false;
                long deficit = 0L;
                DebitFailureStage primaryStage = DebitFailureStage.SHORT_TAKE;
                applied[i] = taken;
                if (taken < 0L) {
                    clean = false;
                    hasUnknown = true;
                    verifiable[i] = false;
                    unknown[i] = true;
                    stages[i] = DebitFailureStage.TAKE_THREW_UNKNOWN;
                    primaryStage = DebitFailureStage.TAKE_THREW_UNKNOWN;
                    long prefixDeficit = runRollbackExecutorOrPrefix(
                        rollbackExecutor,
                        operations,
                        applied,
                        restored,
                        unknown,
                        verifiable,
                        stages,
                        i - 1);
                    if (prefixDeficit > 0L) {
                        deficit = saturatedAddLong(deficit, prefixDeficit);
                    }
                } else if (rollbackExecutor != null) {
                    stages[i] = DebitFailureStage.SHORT_TAKE;
                    long groupedDeficit = runRollbackExecutorOrPrefix(
                        rollbackExecutor,
                        operations,
                        applied,
                        restored,
                        unknown,
                        verifiable,
                        stages,
                        i);
                    if (groupedDeficit > 0L) {
                        clean = false;
                        deficit = saturatedAddLong(deficit, groupedDeficit);
                    }
                } else {
                    if (taken > 0L) {
                        try {
                            if (op.slot.restore(taken)) {
                                restored[i] = taken;
                                stages[i] = DebitFailureStage.SHORT_TAKE;
                            } else {
                                clean = false;
                                deficit = saturatedAddLong(deficit, taken);
                                stages[i] = DebitFailureStage.RESTORE_FAILED;
                                primaryStage = DebitFailureStage.RESTORE_FAILED;
                            }
                        } catch (RuntimeException failure) {
                            clean = false;
                            hasUnknown = true;
                            verifiable[i] = false;
                            unknown[i] = true;
                            deficit = saturatedAddLong(deficit, taken);
                            stages[i] = DebitFailureStage.RESTORE_THREW;
                            primaryStage = DebitFailureStage.RESTORE_THREW;
                        }
                    } else {
                        stages[i] = DebitFailureStage.SHORT_TAKE;
                    }
                    long prefixDeficit = rollbackPrefix(
                        operations,
                        applied,
                        restored,
                        unknown,
                        verifiable,
                        stages,
                        i - 1);
                    if (prefixDeficit > 0L) {
                        clean = false;
                        deficit = saturatedAddLong(deficit, prefixDeficit);
                    }
                }
                for (int j = i; j >= 0; j--) {
                    if (unknown[j]) hasUnknown = true;
                    if (stages[j] == DebitFailureStage.RESTORE_THREW) {
                        clean = false;
                        if (primaryStage == DebitFailureStage.SHORT_TAKE)
                            primaryStage = DebitFailureStage.RESTORE_THREW;
                    } else if (stages[j] == DebitFailureStage.RESTORE_FAILED) {
                        clean = false;
                        if (primaryStage == DebitFailureStage.SHORT_TAKE)
                            primaryStage = DebitFailureStage.RESTORE_FAILED;
                    }
                }
                if (verifier != null) {
                    boolean verified;
                    try {
                        verified = verifier.verifyAfterRollback(operations, applied, i);
                    } catch (RuntimeException failure) {
                        verified = false;
                        hasUnknown = true;
                    }
                    if (!verified) {
                        clean = false;
                        if (primaryStage == DebitFailureStage.SHORT_TAKE) {
                            primaryStage = DebitFailureStage.POST_VERIFY_FAILED;
                        }
                    }
                }
                return AtomicDebitOutcome.aborted(
                    clean && !hasUnknown,
                    i,
                    taken,
                    primaryStage,
                    hasUnknown,
                    deficit,
                    buildRecords(operations, applied, restored, verifiable, unknown, stages, i + 1));
            }
            applied[i] = taken;
        }
        return AtomicDebitOutcome.ok(buildRecords(operations, applied, restored, verifiable, unknown, stages, n));
    }

    private static long runRollbackExecutorOrPrefix(RollbackExecutor rollbackExecutor, List<DebitOperation> operations,
        long[] applied, long[] restored, boolean[] unknown, boolean[] verifiable, DebitFailureStage[] stages,
        int lastIndex) {
        if (lastIndex < 0) return 0L;
        if (rollbackExecutor == null) {
            return rollbackPrefix(operations, applied, restored, unknown, verifiable, stages, lastIndex);
        }
        try {
            return Math.max(
                0L,
                rollbackExecutor.rollback(operations, applied, restored, unknown, verifiable, stages, lastIndex));
        } catch (RuntimeException failure) {
            long deficit = 0L;
            for (int j = lastIndex; j >= 0; j--) {
                if (applied[j] > 0L && restored[j] < applied[j]) {
                    unknown[j] = true;
                    verifiable[j] = false;
                    stages[j] = DebitFailureStage.RESTORE_THREW;
                    deficit = saturatedAddLong(deficit, applied[j] - restored[j]);
                }
            }
            return deficit;
        }
    }

    private static long rollbackPrefix(List<DebitOperation> operations, long[] applied, long[] restored,
        boolean[] unknown, boolean[] verifiable, DebitFailureStage[] stages, int lastIndex) {
        long deficit = 0L;
        for (int j = lastIndex; j >= 0; j--) {
            if (applied[j] > 0L) {
                try {
                    if (operations.get(j).slot.restore(applied[j])) {
                        restored[j] = applied[j];
                    } else {
                        stages[j] = DebitFailureStage.RESTORE_FAILED;
                        deficit = saturatedAddLong(deficit, applied[j]);
                    }
                } catch (RuntimeException failure) {
                    stages[j] = DebitFailureStage.RESTORE_THREW;
                    unknown[j] = true;
                    verifiable[j] = false;
                    deficit = saturatedAddLong(deficit, applied[j]);
                }
            }
        }
        return deficit;
    }

    private static List<DebitStepRecord> buildRecords(List<DebitOperation> operations, long[] applied, long[] restored,
        boolean[] verifiable, boolean[] unknown, DebitFailureStage[] stages, int count) {
        List<DebitStepRecord> records = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            records.add(
                new DebitStepRecord(
                    i,
                    operations.get(i).requested,
                    applied[i],
                    restored[i],
                    verifiable[i],
                    unknown[i],
                    stages[i]));
        }
        return records;
    }

    static long saturatedAddLong(long a, long b) {
        if (a <= 0L) return Math.max(0L, b);
        if (b <= 0L) return a;
        return a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b;
    }

    // -------------------------------------------------------------------------
    // 3. General Recipe Matching, Catalysts & Cross-Chain Handoff
    // -------------------------------------------------------------------------

    /**
     * Resolves the highest-priority enabled, runnable graph in {@code compiledSet} matching a general item
     * (ore OR non-ore) without any ore-only fallback restriction.
     * Returns the topological position {@code [0, topoCount)} or {@code -1} if no graph matches.
     */
    public static int matchItemGraphTopoIndex(CenterGraph.CompiledGraphSet compiledSet, String itemKey, String[] tags) {
        if (compiledSet == null || compiledSet.topoCount() == 0) return -1;
        int fallbackTopo = -1;
        for (int pos = 0; pos < compiledSet.topoCount(); pos++) {
            CenterGraph g = compiledSet.topoGraphAt(pos);
            if (!g.enabled || !g.runnable()) continue;
            if (!g.fallback() && g.matchesItemKey(itemKey, tags)) return pos;
            if (fallbackTopo < 0 && g.fallback() && g.permitsItemKeyExclusions(itemKey, tags)) {
                fallbackTopo = pos;
            }
        }
        return fallbackTopo;
    }

    /**
     * Resolves the highest-priority enabled, runnable fluid-accepting graph in {@code compiledSet}
     * matching {@code fluidName}. Returns topological position or {@code -1} if none matches.
     */
    public static int matchFluidGraphTopoIndex(CenterGraph.CompiledGraphSet compiledSet, String fluidName) {
        if (compiledSet == null || fluidName == null || fluidName.isEmpty()) return -1;
        for (int pos = 0; pos < compiledSet.topoCount(); pos++) {
            CenterGraph g = compiledSet.topoGraphAt(pos);
            if (!g.enabled || !g.runnable() || !g.acceptsFluidOnly()) continue;
            if (g.matchesFluidName(fluidName)) return pos;
        }
        return -1;
    }

    /**
     * Resolves the strictly downstream target topological position for a {@link CenterGraph#HANDOFF} node.
     * Guarantees forward-only progress ({@code targetTopo > currentTopo}) so cross-chain handoff can never loop.
     * Returns {@code -1} if no eligible downstream target exists.
     */
    public static int resolveDownstreamHandoffTopoIndex(CenterGraph.CompiledGraphSet compiledSet, int currentTopo,
        CenterGraph.Node node, String itemKey, String[] tags, String fluidName) {
        if (compiledSet == null || node == null || !node.isHandoff()) return -1;
        int topoCount = compiledSet.topoCount();
        if (node.isExplicitHandoff()) {
            int targetGraphIdx = compiledSet.resolveExplicitHandoffIndex(node.handoffGraphId);
            if (targetGraphIdx < 0) return -1;
            for (int pos = currentTopo + 1; pos < topoCount; pos++) {
                if (compiledSet.topoGraphIndexAt(pos) == targetGraphIdx) {
                    CenterGraph target = compiledSet.topoGraphAt(pos);
                    return target.enabled && target.runnable() ? pos : -1;
                }
            }
            return -1;
        }
        // Rule-matched downstream handoff (strictly downstream only).
        for (int pos = currentTopo + 1; pos < topoCount; pos++) {
            CenterGraph target = compiledSet.topoGraphAt(pos);
            if (!target.enabled || !target.runnable()) continue;
            if (itemKey != null && !target.fallback() && target.matchesItemKey(itemKey, tags)) return pos;
            if (fluidName != null && target.acceptsFluidOnly() && target.matchesFluidName(fluidName)) return pos;
        }
        return -1;
    }

    // -------------------------------------------------------------------------
    // 4. Native Programmable Hatches Compat Predicates
    // -------------------------------------------------------------------------

    /**
     * Determines whether the center has required input/output ports, counting {@code IDualInputHatch} as a valid
     * item input bus (and valid fluid input hatch when {@code hasValidDualFluidPort} is true).
     */
    public static boolean hasRequiredPorts(int totalPortCount, int maxPorts, boolean hasValidInputBus,
        boolean hasValidOutputBus, boolean hasValidInputHatch, boolean hasValidOutputHatch, boolean hasValidDualPort,
        boolean hasValidDualFluidPort) {
        return totalPortCount <= maxPorts && (hasValidInputBus || hasValidDualPort)
            && hasValidOutputBus
            && (hasValidInputHatch || hasValidDualFluidPort)
            && hasValidOutputHatch;
    }

    /**
     * Phase II steady-state empty-admission gate: never skip when ME input bus, dual input hatch,
     * recipe-processing-aware hatch, physical item, or fluid-only graph + fluid input is present.
     */
    public static boolean shouldSkipEmptyAdmission(boolean hasMeInputBus, boolean hasDualOrAwareHatch,
        boolean hasPhysicalItem, boolean hasFluidOnlyGraph, boolean hasInputFluid) {
        if (hasMeInputBus || hasDualOrAwareHatch || hasPhysicalItem) return false;
        return !(hasFluidOnlyGraph && hasInputFluid);
    }

    /**
     * Exact-class check preserving {@link CenterMeInputs} direct ME path for standard GT5u ME hatches
     * while routing subclasses (including Programmable Hatches {@code IMEHatchOverrided}) through the native
     * {@code IRecipeProcessingAwareHatch} recipe window.
     */
    public static boolean usesDirectMePath(boolean isExactStandardMeClass) {
        return isExactStandardMeClass;
    }
}
