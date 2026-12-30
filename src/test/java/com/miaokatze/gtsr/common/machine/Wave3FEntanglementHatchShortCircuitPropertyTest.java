// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;

import com.miaokatze.gtsr.common.machine.base.MTEGTSRRedstoneHatch.RedstoneOutputState;
import com.miaokatze.gtsr.common.machine.base.MTERemoteWorkerNode.WorkerChunkCadence;
import com.miaokatze.gtsr.common.machine.base.MTESteamOutputHatch.OutputPushGate;
import com.miaokatze.gtsr.common.terminal.entanglement.EntanglementInputs.HatchFluidAccumulator;

/**
 * Pure-Java property-based tests for Wave 3F-B short-circuit and transition-driven optimizations:
 * {@link HatchFluidAccumulator}, {@link WorkerChunkCadence}, {@link RedstoneOutputState}, and
 * {@link OutputPushGate}. Zero Minecraft/GregTech {@code <clinit>} dependencies.
 */
class Wave3FEntanglementHatchShortCircuitPropertyTest {

    private static final int[] EXPECTED_IDLE_SCHEDULE = { 5, 10, 20 };

    private static final class TankEntry {

        final int kind; // -1 = unrelated fluid, 0..5 = entanglement fluid kind
        final long amount;

        TankEntry(int kind, long amount) {
            this.kind = kind;
            this.amount = amount;
        }
    }

    private static final class RedstoneStep {

        final double value;
        final double threshold;
        final boolean inverted;
        final boolean reload;

        RedstoneStep(double value, double threshold, boolean inverted, boolean reload) {
            this.value = value;
            this.threshold = threshold;
            this.inverted = inverted;
            this.reload = reload;
        }
    }

    private static final class OutputHatchStep {

        final int fluidAmount;
        final int facingOrdinal;
        final boolean neighborAccepts;

        OutputHatchStep(int fluidAmount, int facingOrdinal, boolean neighborAccepts) {
            this.fluidAmount = fluidAmount;
            this.facingOrdinal = facingOrdinal;
            this.neighborAccepts = neighborAccepts;
        }
    }

    @Provide
    Arbitrary<List<TankEntry>> tankEntryLists() {
        Arbitrary<Integer> kinds = Arbitraries.integers()
            .between(-1, 5);
        Arbitrary<Long> amounts = Arbitraries.oneOf(
            Arbitraries.of(-10L, 0L, 1L, 1000L, Long.MAX_VALUE / 2, Long.MAX_VALUE),
            Arbitraries.longs()
                .between(0L, 10_000_000L));
        return Combinators.combine(kinds, amounts)
            .as(TankEntry::new)
            .list()
            .ofMinSize(0)
            .ofMaxSize(24);
    }

    @Provide
    Arbitrary<List<RedstoneStep>> redstoneSequences() {
        Arbitrary<Double> values = Arbitraries.oneOf(
            Arbitraries.of(Double.NaN, -100.0, 0.0, 50.0, 100.0),
            Arbitraries.doubles()
                .between(-500.0, 500.0));
        Arbitrary<Double> thresholds = Arbitraries.doubles()
            .between(-500.0, 500.0);
        Arbitrary<Boolean> bools = Arbitraries.of(true, false);
        Arbitrary<Boolean> reloads = Arbitraries
            .frequency(net.jqwik.api.Tuple.of(9, false), net.jqwik.api.Tuple.of(1, true));
        return Combinators.combine(values, thresholds, bools, reloads)
            .as(RedstoneStep::new)
            .list()
            .ofMinSize(1)
            .ofMaxSize(60);
    }

    @Provide
    Arbitrary<List<OutputHatchStep>> outputHatchSequences() {
        Arbitrary<Integer> amounts = Arbitraries.oneOf(
            Arbitraries.of(0, 0, 6400, 64_000, 128_000),
            Arbitraries.integers()
                .between(0, 128_000));
        Arbitrary<Integer> facings = Arbitraries.integers()
            .between(0, 5);
        Arbitrary<Boolean> accepts = Arbitraries.of(true, false);
        return Combinators.combine(amounts, facings, accepts)
            .as(OutputHatchStep::new)
            .list()
            .ofMinSize(1)
            .ofMaxSize(60);
    }

    // ===== 1. EntanglementInputs single-pass accumulation vs legacy per-kind scan =====

    @Property(tries = 200)
    void entanglementSinglePassAccumulationMatchesLegacyPerKindScan(@ForAll("tankEntryLists") List<TankEntry> tanks,
        @ForAll boolean critical, @ForAll boolean meHatch, @ForAll boolean hasLimits,
        @ForAll @IntRange(min = -50, max = 50) int x, @ForAll @IntRange(min = 0, max = 255) int y,
        @ForAll @IntRange(min = -50, max = 50) int z, @ForAll @IntRange(min = -1, max = 500_000) int configuredLimit) {
        int kindCount = critical ? 6 : 5;
        Map<String, Long> limits = new HashMap<>();
        if (hasLimits && configuredLimit >= 0) {
            limits.put(HatchFluidAccumulator.key(x, y, z, 0), (long) configuredLimit);
            limits.put(HatchFluidAccumulator.key(x, y, z, kindCount - 1), (long) configuredLimit / 2L);
        }

        // Optimized single-pass scan (matches EntanglementInputs.collect)
        long[] fastStored = new long[kindCount];
        for (TankEntry tank : tanks) {
            if (tank.amount <= 0L || tank.kind < 0 || tank.kind >= kindCount) continue;
            fastStored[tank.kind] = HatchFluidAccumulator.accumulate(fastStored[tank.kind], tank.amount, meHatch);
        }

        // Legacy per-kind scan (for each kind, scan all tanks)
        for (int kind = 0; kind < kindCount; kind++) {
            long legacyStored = 0L;
            for (TankEntry tank : tanks) {
                if (tank.kind != kind) continue;
                long present = Math.max(0L, tank.amount);
                legacyStored = meHatch ? Math.max(legacyStored, present)
                    : (present > Long.MAX_VALUE - legacyStored ? Long.MAX_VALUE : legacyStored + present);
            }
            assertEquals(legacyStored, fastStored[kind], "Stored amount mismatch for kind " + kind);

            long legacyLimit = limits.getOrDefault(x + "," + y + "," + z + "," + kind, -1L);
            long fastLimit = HatchFluidAccumulator.resolveLimit(limits, x, y, z, kind);
            assertEquals(legacyLimit, fastLimit, "Limit resolution mismatch for kind " + kind);

            long legacyRequested = legacyLimit < 0L ? legacyStored : Math.min(legacyStored, legacyLimit);
            long fastRequested = HatchFluidAccumulator.requestedAmount(fastStored[kind], fastLimit);
            assertEquals(legacyRequested, fastRequested, "Requested amount mismatch for kind " + kind);
        }
    }

    // ===== 2. MTERemoteWorkerNode steady-state 20t chunk cadence & release short-circuit =====

    @Property(tries = 200)
    void workerChunkCadenceGatesSteadyStateTo20tAndShortCircuitsInactiveRelease(
        @ForAll @IntRange(min = 1, max = 100) int steadyTicks, @ForAll @IntRange(min = 1, max = 30) int unboundTicks,
        @ForAll boolean externalEviction) {
        WorkerChunkCadence cadence = new WorkerChunkCadence();

        // Initially unbound/inactive: must never trigger redundant releaseAllChunks().
        assertFalse(cadence.needsReleaseWhenInactive(false, false));

        // First bound tick with selfChunkRequested=false must verify immediately.
        assertTrue(cadence.shouldVerifySelfTicket(false));
        cadence.onTicketAcquired();
        assertTrue(cadence.hasActiveTicket());

        // Steady state: verify exactly once every 20 ticks (19 skips + 1 verify).
        int verifyCount = 0;
        for (int t = 1; t <= steadyTicks; t++) {
            boolean shouldVerify = cadence.shouldVerifySelfTicket(true);
            boolean expectedVerify = (t % WorkerChunkCadence.SELF_VERIFY_INTERVAL) == 0;
            assertEquals(expectedVerify, shouldVerify, "Verify cadence mismatch at steady tick " + t);
            if (shouldVerify) {
                verifyCount++;
                cadence.onSelfVerified(!externalEviction);
                if (externalEviction) {
                    // Eviction detected -> next tick with selfChunkRequested=false verifies immediately.
                    assertTrue(cadence.shouldVerifySelfTicket(false));
                    cadence.onTicketAcquired();
                }
            }
        }
        assertEquals(steadyTicks / WorkerChunkCadence.SELF_VERIFY_INTERVAL, verifyCount);

        // Transition to unbound/disabled: release executes ONCE, then stays zero-cost.
        assertTrue(cadence.needsReleaseWhenInactive(true, false));
        cadence.onReleasedAll();
        for (int t = 0; t < unboundTicks; t++) {
            assertFalse(
                cadence.needsReleaseWhenInactive(false, false),
                "Unbound steady state must not re-invoke releaseAllChunks");
        }
    }

    // ===== 3. MTEGTSRRedstoneHatch transition-only 6-side signal output =====

    @Property(tries = 200)
    void redstoneOutputStateMatchesLegacyEvaluationAndEmitsOnlyOnTransitions(
        @ForAll("redstoneSequences") List<RedstoneStep> steps) {
        RedstoneOutputState state = new RedstoneOutputState();
        boolean legacySynced = false;
        boolean legacyOn = false;

        for (RedstoneStep step : steps) {
            if (step.reload) {
                state.invalidate();
                legacySynced = false;
            }

            boolean expectedOn = !Double.isNaN(step.value) && ((step.value > step.threshold) ^ step.inverted);
            boolean expectedEmit = !legacySynced || expectedOn != legacyOn;
            legacyOn = expectedOn;
            legacySynced = true;

            boolean actualEmit = state.update(step.value, step.threshold, step.inverted);
            assertEquals(expectedEmit, actualEmit, "Redstone emission trigger mismatch");
            assertEquals(expectedOn, state.isOn(), "Redstone ON/OFF state mismatch");
            assertEquals((byte) (expectedOn ? 15 : 0), state.signalStrength(), "Redstone signal strength mismatch");

            // Immediate steady-state repeat must never re-emit 6-side redstone updates.
            assertFalse(
                state.update(step.value, step.threshold, step.inverted),
                "Unchanged redstone state must short-circuit");
        }
    }

    // ===== 4. Rate-limited output hatch empty short-circuit, 1t active flow & 5->10->20t idle backoff =====

    @Property(tries = 200)
    void outputPushGateShortCircuitsEmptyMaintains1tFlowAndBacksOffOnIdle(
        @ForAll("outputHatchSequences") List<OutputHatchStep> steps) {
        OutputPushGate gate = new OutputPushGate();
        int consecutiveIdles = 0;
        int lastAmount = 0;
        int lastFacing = -1;

        for (OutputHatchStep step : steps) {
            if (step.fluidAmount <= 0) {
                assertFalse(gate.shouldAttempt(step.fluidAmount, step.facingOrdinal), "Empty tank must short-circuit");
                assertEquals(OutputPushGate.ACTIVE_INTERVAL, gate.currentInterval());
                assertEquals(0, gate.currentCooldown());
                consecutiveIdles = 0;
                lastAmount = 0;
                lastFacing = step.facingOrdinal;
                continue;
            }

            boolean transitioned = (step.fluidAmount != lastAmount) || (step.facingOrdinal != lastFacing);
            if (transitioned) {
                // Any fluid-amount or facing transition must wake immediately on tick 0.
                assertTrue(
                    gate.shouldAttempt(step.fluidAmount, step.facingOrdinal),
                    "Transition in fluid amount or facing must attempt immediately");
                consecutiveIdles = 0;
            } else {
                // Advance through cooldown ticks until eligible; verify bounded backoff <= 20t.
                int waited = 0;
                while (!gate.shouldAttempt(step.fluidAmount, step.facingOrdinal)) {
                    waited++;
                    assertTrue(waited <= OutputPushGate.MAX_IDLE_INTERVAL, "Idle backoff must be bounded by 20t");
                }
            }

            if (step.neighborAccepts) {
                int remaining = Math.max(0, step.fluidAmount - 6400);
                gate.recordFlow(remaining);
                consecutiveIdles = 0;
                lastAmount = remaining;
                lastFacing = step.facingOrdinal;
                assertEquals(OutputPushGate.ACTIVE_INTERVAL, gate.currentInterval());
                assertEquals(0, gate.currentCooldown());
            } else {
                gate.recordIdle();
                int expectedInterval = EXPECTED_IDLE_SCHEDULE[Math
                    .min(consecutiveIdles, EXPECTED_IDLE_SCHEDULE.length - 1)];
                consecutiveIdles++;
                lastAmount = step.fluidAmount;
                lastFacing = step.facingOrdinal;
                assertEquals(expectedInterval, gate.currentInterval());
                assertEquals(expectedInterval - 1, gate.currentCooldown());
            }
        }
    }

    @Property(tries = 200)
    void outputPushGateResetOnResumeAttemptsImmediatelyAndBoundsWaitTo20t(
        @ForAll @IntRange(min = 1, max = 128_000) int fluidAmount,
        @ForAll @IntRange(min = 0, max = 5) int facingOrdinal,
        @ForAll @IntRange(min = 1, max = 10) int idleCyclesBeforeOff,
        @ForAll @IntRange(min = 1, max = 45) int resumeTicks, @ForAll boolean neighborAcceptsAfterBackoff) {
        OutputPushGate gate = new OutputPushGate();
        assertTrue(gate.shouldAttempt(fluidAmount, facingOrdinal), "Initial tick must attempt immediately");
        for (int i = 0; i < idleCyclesBeforeOff; i++) {
            gate.recordIdle();
            while (!gate.shouldAttempt(fluidAmount, facingOrdinal)) {
                // Spin through idle backoff before OFF transition.
            }
        }
        gate.recordIdle();
        assertTrue(gate.currentCooldown() > 0, "Gate must be in idle backoff before OFF -> ON reset");

        // OFF -> ON transition resets the gate: first resume tick must attempt immediately (1-tick resume).
        gate.reset();
        assertEquals(OutputPushGate.ACTIVE_INTERVAL, gate.currentInterval());
        assertEquals(0, gate.currentCooldown());
        assertTrue(gate.shouldAttempt(fluidAmount, facingOrdinal), "Reset on OFF -> ON must wake on tick 1 of resume");

        // Subsequent ticks without reset remain bounded by MAX_IDLE_INTERVAL (<= 20 ticks worst-case wait).
        gate.recordIdle();
        int wait = 0;
        for (int t = 0; t < resumeTicks; t++) {
            if (gate.shouldAttempt(fluidAmount, facingOrdinal)) {
                assertTrue(wait <= OutputPushGate.MAX_IDLE_INTERVAL, "Worst-case wait must stay <= 20 ticks");
                wait = 0;
                if (neighborAcceptsAfterBackoff) {
                    gate.recordFlow(fluidAmount);
                } else {
                    gate.recordIdle();
                }
            } else {
                wait++;
                assertTrue(wait < OutputPushGate.MAX_IDLE_INTERVAL, "Cooldown wait must stay < 20 ticks");
            }
        }
    }
}
