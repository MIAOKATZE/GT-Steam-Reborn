// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

/**
 * Pure-Java jqwik property tests for Step 2 (v2.2.37) {@link CenterSingleTickKernel}:
 * exponential backoff scheduling, zero-latency wakeup, single-tick commit throughput,
 * dirty/cooling maintenance batching with boundary conservation, single-tick transaction
 * atomicity with guaranteed aware-window closure, and structure-tick short-circuit gating.
 * Zero MC/GT/AE2 {@code <clinit>} dependency.
 */
class CenterSingleTickKernelPropertyTest {

    // -------------------------------------------------------------------------
    // 1. Exponential Backoff Ladder & 20-Tick Cap
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void backoffFollowsExactExponentialLadderAndCapsAt20Ticks(
        @ForAll @LongRange(min = 0L, max = 10_000_000L) long startTick,
        @ForAll @IntRange(min = 6, max = 20) int idleCount) {
        assertArrayEquals(
            new int[] { 1, 2, 4, 8, 20 },
            CenterSingleTickKernel.BACKOFF_STEPS,
            "Locked backoff ladder must be {1, 2, 4, 8, 20}");

        CenterSingleTickKernel.BackoffScheduler scheduler = new CenterSingleTickKernel.BackoffScheduler();
        assertEquals(0, scheduler.stepIndex(), "Fresh scheduler must start at stepIndex 0");
        assertFalse(scheduler.isWakeupPending(), "Fresh scheduler must not have wakeup pending");

        long currentTick = startTick;
        for (int i = 0; i < idleCount; i++) {
            assertTrue(
                scheduler.shouldProbe(currentTick),
                "Scheduler must allow probe on scheduled tick " + currentTick + " at idle step " + i);

            int expectedInterval = i < CenterSingleTickKernel.BACKOFF_STEPS.length
                ? CenterSingleTickKernel.BACKOFF_STEPS[i]
                : 20;
            assertTrue(expectedInterval <= 20, "Backoff interval must never exceed 20 ticks");

            scheduler.onIdle(currentTick);
            long expectedNextProbe = currentTick + expectedInterval;
            assertEquals(
                expectedNextProbe,
                scheduler.nextProbeTick(),
                "nextProbeTick must advance by exact ladder interval " + expectedInterval + " at step " + i);
            assertFalse(scheduler.isWakeupPending(), "onIdle must leave wakeupPending false");

            for (long quietTick = currentTick + 1L; quietTick < expectedNextProbe; quietTick++) {
                assertFalse(
                    scheduler.shouldProbe(quietTick),
                    "shouldProbe must remain false between consecutive probes at tick " + quietTick
                        + " (next="
                        + expectedNextProbe
                        + ")");
            }

            currentTick = expectedNextProbe;
        }

        scheduler.reset();
        assertEquals(0, scheduler.stepIndex(), "reset() must restore stepIndex to 0");
        assertFalse(scheduler.isWakeupPending(), "reset() must clear wakeupPending");
        assertTrue(scheduler.shouldProbe(startTick), "reset() must allow immediate probe");
    }

    // -------------------------------------------------------------------------
    // 2. Zero-Latency Wakeup & Ladder Reset
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void wakeUpProvidesZeroLatencyProbeAndResetsLadder(@ForAll @LongRange(min = 0L, max = 10_000_000L) long startTick,
        @ForAll @IntRange(min = 1, max = 10) int initialIdleSteps,
        @ForAll @IntRange(min = 0, max = 25) int wakeupOffset) {
        CenterSingleTickKernel.BackoffScheduler scheduler = new CenterSingleTickKernel.BackoffScheduler();

        long lastProbeTick = startTick;
        for (int i = 0; i < initialIdleSteps; i++) {
            assertTrue(scheduler.shouldProbe(lastProbeTick));
            scheduler.onIdle(lastProbeTick);
            lastProbeTick = scheduler.nextProbeTick();
        }

        long wakeTick = lastProbeTick + wakeupOffset;
        scheduler.wakeUp();
        assertTrue(scheduler.isWakeupPending(), "wakeUp() must mark wakeupPending true");

        long probeTick = wakeTick + 1L;
        assertTrue(
            scheduler.shouldProbe(probeTick),
            "Next tick after wakeUp() must allow zero-latency probe regardless of backoff depth");

        long cursor = probeTick;
        int[] expectedRestartLadder = { 1, 2, 4, 8, 20, 20 };
        for (int step = 0; step < expectedRestartLadder.length; step++) {
            assertTrue(
                scheduler.shouldProbe(cursor),
                "Post-wakeup ladder must allow probe at step " + step + " tick " + cursor);
            scheduler.onIdle(cursor);
            assertFalse(scheduler.isWakeupPending(), "onIdle after wakeup must consume wakeupPending");

            long expectedNext = cursor + expectedRestartLadder[step];
            assertEquals(
                expectedNext,
                scheduler.nextProbeTick(),
                "Post-wakeup idle must restart ladder from 1t; mismatch at step " + step);

            for (long quiet = cursor + 1L; quiet < expectedNext; quiet++) {
                assertFalse(
                    scheduler.shouldProbe(quiet),
                    "Post-wakeup quiet tick " + quiet + " must not probe before " + expectedNext);
            }
            cursor = expectedNext;
        }
    }

    // -------------------------------------------------------------------------
    // 3. Single-Tick Commit Throughput
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void commitMaintainsSingleTickThroughput(@ForAll @LongRange(min = 0L, max = 10_000_000L) long startTick,
        @ForAll @IntRange(min = 0, max = 8) int preIdleSteps,
        @ForAll @IntRange(min = 1, max = 40) int consecutiveCommits) {
        CenterSingleTickKernel.BackoffScheduler scheduler = new CenterSingleTickKernel.BackoffScheduler();

        long tick = startTick;
        for (int i = 0; i < preIdleSteps; i++) {
            scheduler.onIdle(tick);
            tick = scheduler.nextProbeTick();
        }

        for (int c = 0; c < consecutiveCommits; c++) {
            assertTrue(scheduler.shouldProbe(tick), "Active commit streak must be allowed to probe at tick " + tick);
            scheduler.onCommit(tick);
            assertEquals(0, scheduler.stepIndex(), "onCommit must reset backoff stepIndex to 0");
            assertFalse(scheduler.isWakeupPending(), "onCommit must clear wakeupPending");
            assertTrue(scheduler.nextProbeTick() <= tick + 1L, "onCommit must not schedule next probe later than t+1");
            assertTrue(
                scheduler.shouldProbe(tick + 1L),
                "onCommit(t) must allow immediate probe at t+1 with zero backoff penalty");
            tick++;
        }

        // First idle after a commit streak must restart at 1t.
        scheduler.onIdle(tick);
        assertEquals(tick + 1L, scheduler.nextProbeTick(), "First idle after commits must schedule t+1");
    }

    // -------------------------------------------------------------------------
    // 4. Maintenance Batcher: Dirty Flush Conservation & Cooling Backpressure
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void maintenanceBatcherConservesDirtyFlushesAndCoolingBackpressure(
        @ForAll @IntRange(min = 1, max = 120) int totalWorkTicks, @ForAll long seed) {
        assertEquals(20, CenterSingleTickKernel.BATCH_INTERVAL_TICKS);
        assertEquals(0, CenterSingleTickKernel.ACTION_NONE);
        assertEquals(1, CenterSingleTickKernel.ACTION_DIRTY);
        assertEquals(2, CenterSingleTickKernel.ACTION_COOLING);

        Random rng = new Random(seed);
        CenterSingleTickKernel.MaintenanceBatcher batcher = new CenterSingleTickKernel.MaintenanceBatcher();
        assertFalse(batcher.isDirtyPending(), "Fresh batcher must have no pending dirty state");
        assertEquals(0, batcher.dirtyTicks());
        assertEquals(0, batcher.coolingTicks());
        assertFalse(batcher.consumeDirtyOnBoundary(), "Boundary consume on fresh batcher must be false");

        // Part A: Steady-state random sequence with random backpressure and random boundary interrupts.
        int unflushedWorkTicks = 0;
        int ticksSinceLastDirtyAction = 0;
        int coolantRoomTicksSinceLastCoolingAction = 0;
        int totalFlushedSegments = 0;

        for (int t = 0; t < totalWorkTicks; t++) {
            boolean hasPendingCoolant = rng.nextInt(5) != 0; // 80% true
            boolean hasCoolingRoom = rng.nextInt(4) != 0; // 25% backpressure
            int actions = batcher.onWorkTick(hasPendingCoolant, hasCoolingRoom);

            boolean dirtyFired = (actions & CenterSingleTickKernel.ACTION_DIRTY) != 0;
            boolean coolingFired = (actions & CenterSingleTickKernel.ACTION_COOLING) != 0;
            assertEquals(
                0,
                actions & ~(CenterSingleTickKernel.ACTION_DIRTY | CenterSingleTickKernel.ACTION_COOLING),
                "Only ACTION_DIRTY and ACTION_COOLING bits may be set");

            unflushedWorkTicks++;
            ticksSinceLastDirtyAction++;

            if (dirtyFired) {
                assertTrue(
                    ticksSinceLastDirtyAction >= CenterSingleTickKernel.BATCH_INTERVAL_TICKS,
                    "ACTION_DIRTY must fire at most once every 20 work ticks in steady state");
                assertFalse(batcher.isDirtyPending(), "ACTION_DIRTY must clear dirtyPending");
                assertEquals(0, batcher.dirtyTicks(), "ACTION_DIRTY must reset dirtyTicks to 0");
                unflushedWorkTicks = 0;
                ticksSinceLastDirtyAction = 0;
                totalFlushedSegments++;
            } else {
                assertTrue(
                    unflushedWorkTicks < CenterSingleTickKernel.BATCH_INTERVAL_TICKS,
                    "ACTION_DIRTY must fire by the 20th unflushed work tick");
                assertTrue(batcher.isDirtyPending(), "Unflushed work tick must keep dirtyPending true");
            }

            if (!hasPendingCoolant) {
                assertFalse(coolingFired, "ACTION_COOLING must not fire when there is no pending coolant");
            } else if (!hasCoolingRoom) {
                assertTrue(
                    coolingFired,
                    "ACTION_COOLING must fire immediately under cooling backpressure (!hasCoolingRoom)");
                assertEquals(0, batcher.coolingTicks(), "Immediate backpressure cooling must reset coolingTicks");
                coolantRoomTicksSinceLastCoolingAction = 0;
            } else {
                coolantRoomTicksSinceLastCoolingAction++;
                if (coolingFired) {
                    assertTrue(
                        coolantRoomTicksSinceLastCoolingAction >= CenterSingleTickKernel.BATCH_INTERVAL_TICKS,
                        "With cooling room available, ACTION_COOLING must fire at most once every 20 ticks");
                    assertEquals(0, batcher.coolingTicks(), "Steady-state ACTION_COOLING must reset coolingTicks");
                    coolantRoomTicksSinceLastCoolingAction = 0;
                }
            }

            // Random boundary / unload interrupt.
            if (rng.nextInt(13) == 0) {
                boolean expectedBoundaryDirty = unflushedWorkTicks > 0;
                assertEquals(
                    expectedBoundaryDirty,
                    batcher.consumeDirtyOnBoundary(),
                    "Boundary consume must return true iff unflushed work ticks exist (0 progress loss)");
                assertFalse(batcher.consumeDirtyOnBoundary(), "Immediate second boundary consume must return false");
                assertFalse(batcher.isDirtyPending(), "Boundary consume must clear dirtyPending");
                if (expectedBoundaryDirty) {
                    totalFlushedSegments++;
                }
                unflushedWorkTicks = 0;
                ticksSinceLastDirtyAction = 0;
            }

            // Random cooling timer reset check.
            if (rng.nextInt(29) == 0) {
                batcher.resetCoolingTimer();
                assertEquals(0, batcher.coolingTicks(), "resetCoolingTimer must zero coolingTicks");
                coolantRoomTicksSinceLastCoolingAction = 0;
            }
        }

        // Final boundary conservation check: any remaining unflushed work tick must be flushed.
        boolean finalBoundary = batcher.consumeDirtyOnBoundary();
        assertEquals(
            unflushedWorkTicks > 0,
            finalBoundary,
            "Final boundary consume must conserve any remaining unflushed work ticks");
        if (finalBoundary) {
            totalFlushedSegments++;
        }
        assertTrue(
            totalFlushedSegments >= 1,
            "At least one dirty flush (periodic or boundary) must occur for positive work ticks");
        assertFalse(batcher.isDirtyPending());

        // Part B: Pure steady-state check (hasPendingCoolant=true, hasCoolingRoom=true, no boundary interrupts).
        batcher.reset();
        assertFalse(batcher.isDirtyPending());
        assertEquals(0, batcher.dirtyTicks());
        assertEquals(0, batcher.coolingTicks());

        int steadyDirtyCount = 0;
        int steadyCoolingCount = 0;
        for (int t = 1; t <= totalWorkTicks; t++) {
            int actions = batcher.onWorkTick(true, true);
            if ((actions & CenterSingleTickKernel.ACTION_DIRTY) != 0) steadyDirtyCount++;
            if ((actions & CenterSingleTickKernel.ACTION_COOLING) != 0) steadyCoolingCount++;
        }
        int expectedPeriodicCount = totalWorkTicks / CenterSingleTickKernel.BATCH_INTERVAL_TICKS;
        assertEquals(expectedPeriodicCount, steadyDirtyCount, "Steady-state ACTION_DIRTY count must be floor(N / 20)");
        assertEquals(
            expectedPeriodicCount,
            steadyCoolingCount,
            "Steady-state ACTION_COOLING count with room must be floor(N / 20)");
        assertEquals(
            totalWorkTicks % CenterSingleTickKernel.BATCH_INTERVAL_TICKS != 0,
            batcher.consumeDirtyOnBoundary(),
            "Boundary flush must catch exact remainder N % 20 != 0");
    }

    // -------------------------------------------------------------------------
    // 5. Single-Tick Transaction: Inventory Conservation & Aware Window Closure
    // -------------------------------------------------------------------------

    private enum FaultKind {
        NONE,
        START_WINDOW_FALSE,
        NO_WORK,
        OUTPUT_FULL,
        DEBIT_FAIL_CLEAN_ROLLBACK,
        DEBIT_FAIL_DIRTY_ROLLBACK,
        END_WINDOW_FALSE_CLEAN_ROLLBACK,
        END_WINDOW_THROWS_CLEAN_ROLLBACK,
        END_WINDOW_FALSE_DIRTY_ROLLBACK,
        END_WINDOW_THROWS_DIRTY_ROLLBACK
    }

    @Property(tries = 200)
    void singleTickTransactionConservesInventoryAndAlwaysClosesAwareWindow(
        @ForAll @IntRange(min = 1, max = 4) int phase1NonMeSlots, @ForAll @IntRange(min = 1, max = 4) int phase2MeSlots,
        @ForAll @LongRange(min = 2L, max = 500L) long requestedPerSlot,
        @ForAll @LongRange(min = 0L, max = 300L) long surplusPerSlot, @ForAll FaultKind faultKind, @ForAll long seed) {
        Random rng = new Random(seed);
        int totalSlots = phase1NonMeSlots + phase2MeSlots;
        long initialBalance = requestedPerSlot + surplusPerSlot;

        int failIndex = rng.nextInt(totalSlots);
        int debitFailMode = rng.nextInt(3); // 0 = zero taken, 1 = partial taken, 2 = throws RuntimeException
        int dirtyRestoreIndex = failIndex > 0 ? rng.nextInt(failIndex) : 0;
        boolean dirtyRestoreThrows = rng.nextBoolean();

        List<SimulatedSlot> slots = new ArrayList<>(totalSlots);
        List<CenterPhase2Logic.DebitOperation> operations = new ArrayList<>(totalSlots);

        for (int i = 0; i < totalSlots; i++) {
            boolean isMeSlot = i >= phase1NonMeSlots;
            int slotFailMode = -1;
            boolean failRestore = false;
            boolean throwOnRestore = false;

            if (faultKind == FaultKind.DEBIT_FAIL_CLEAN_ROLLBACK && i == failIndex) {
                slotFailMode = debitFailMode;
            } else if (faultKind == FaultKind.DEBIT_FAIL_DIRTY_ROLLBACK) {
                if (failIndex == 0 && i == 0) {
                    // Partial take (>= 1 because requestedPerSlot >= 2) followed by failed restore guarantees dirty
                    // rollback.
                    slotFailMode = 1;
                    failRestore = true;
                    throwOnRestore = false;
                } else {
                    if (i == failIndex) {
                        slotFailMode = debitFailMode;
                    }
                    if (i == dirtyRestoreIndex) {
                        failRestore = true;
                        throwOnRestore = dirtyRestoreThrows;
                    }
                }
            }

            SimulatedSlot slot = new SimulatedSlot(isMeSlot, initialBalance, slotFailMode, failRestore, throwOnRestore);
            slots.add(slot);
            operations.add(new CenterPhase2Logic.DebitOperation(slot, requestedPerSlot));
        }

        RecordingTransactionHooks hooks = new RecordingTransactionHooks(faultKind, slots, operations, requestedPerSlot);

        CenterSingleTickKernel.TransactionOutcome outcome = CenterSingleTickKernel.SingleTickTransaction.run(hooks);

        // Invariant A: Aware window closure contract.
        if (hooks.startWindowReturnedTrue) {
            assertEquals(
                1,
                hooks.endWindowCalls,
                "endAwareWindow() must be called exactly once whenever startAwareWindow() returns true (" + faultKind
                    + ")");
        } else {
            assertEquals(
                0,
                hooks.endWindowCalls,
                "endAwareWindow() must not be called when startAwareWindow() returns false");
        }

        // Invariant B: Outcome, commit publication, quarantine, and exact inventory conservation.
        switch (faultKind) {
            case NONE:
                assertEquals(CenterSingleTickKernel.TransactionOutcome.COMMITTED, outcome);
                assertEquals(1, hooks.publishCommitCalls, "COMMITTED must call publishCommit() exactly once");
                assertEquals(0, hooks.quarantineCalls, "COMMITTED must not quarantine");
                assertEquals(0, hooks.rollbackCommittedCalls, "COMMITTED must not call rollbackCommittedDebits()");
                for (int i = 0; i < totalSlots; i++) {
                    assertEquals(
                        initialBalance - requestedPerSlot,
                        slots.get(i).balance,
                        "Committed slot " + i + " must deduct exact target amount");
                }
                break;

            case START_WINDOW_FALSE:
                assertNotEquals(CenterSingleTickKernel.TransactionOutcome.COMMITTED, outcome);
                assertNotEquals(CenterSingleTickKernel.TransactionOutcome.QUARANTINED, outcome);
                assertEquals(0, hooks.publishCommitCalls, "Failed window start must not publish commit");
                assertEquals(0, hooks.quarantineCalls, "Failed window start must not quarantine");
                assertAllSlotsConserved(slots, initialBalance);
                break;

            case NO_WORK:
                assertEquals(CenterSingleTickKernel.TransactionOutcome.IDLE_NO_WORK, outcome);
                assertEquals(0, hooks.publishCommitCalls, "IDLE_NO_WORK must not publish commit");
                assertEquals(0, hooks.quarantineCalls, "IDLE_NO_WORK must not quarantine");
                assertAllSlotsConserved(slots, initialBalance);
                break;

            case OUTPUT_FULL:
                assertEquals(CenterSingleTickKernel.TransactionOutcome.BLOCKED_OUTPUT_FULL, outcome);
                assertEquals(0, hooks.publishCommitCalls, "BLOCKED_OUTPUT_FULL must not publish commit");
                assertEquals(0, hooks.quarantineCalls, "BLOCKED_OUTPUT_FULL must not quarantine");
                assertAllSlotsConserved(slots, initialBalance);
                break;

            case DEBIT_FAIL_CLEAN_ROLLBACK:
            case END_WINDOW_FALSE_CLEAN_ROLLBACK:
            case END_WINDOW_THROWS_CLEAN_ROLLBACK:
                assertEquals(
                    CenterSingleTickKernel.TransactionOutcome.FAILED_ROLLED_BACK,
                    outcome,
                    "Cleanly rolled back failure must return FAILED_ROLLED_BACK for " + faultKind);
                assertEquals(0, hooks.publishCommitCalls, "FAILED_ROLLED_BACK must not publish commit");
                assertEquals(0, hooks.quarantineCalls, "FAILED_ROLLED_BACK must not quarantine");
                assertAllSlotsConserved(slots, initialBalance);
                break;

            case DEBIT_FAIL_DIRTY_ROLLBACK:
            case END_WINDOW_FALSE_DIRTY_ROLLBACK:
            case END_WINDOW_THROWS_DIRTY_ROLLBACK:
                assertEquals(
                    CenterSingleTickKernel.TransactionOutcome.QUARANTINED,
                    outcome,
                    "Dirty rollback must return QUARANTINED for " + faultKind);
                assertEquals(1, hooks.quarantineCalls, "QUARANTINED must invoke quarantineFault() exactly once");
                assertEquals(0, hooks.publishCommitCalls, "QUARANTINED must never publish commit");
                assertNotNull(hooks.lastQuarantineReason, "quarantineFault reason must be non-null");
                assertFalse(hooks.lastQuarantineReason.isEmpty(), "quarantineFault reason must be non-empty");
                if (faultKind == FaultKind.DEBIT_FAIL_DIRTY_ROLLBACK) {
                    assertEquals(
                        failIndex,
                        hooks.lastQuarantineFailedIndex,
                        "quarantineFault must report the failing debit index");
                }
                break;
        }
    }

    private static void assertAllSlotsConserved(List<SimulatedSlot> slots, long initialBalance) {
        long netDebit = 0L;
        for (int i = 0; i < slots.size(); i++) {
            SimulatedSlot slot = slots.get(i);
            assertEquals(
                initialBalance,
                slot.balance,
                "Slot " + i + " (" + (slot.isMeSlot ? "ME" : "non-ME") + ") must be restored to exact initial balance");
            netDebit += (initialBalance - slot.balance);
        }
        assertEquals(0L, netDebit, "Total net debit across all slots must be strictly 0 on rollback/abort");
    }

    // -------------------------------------------------------------------------
    // 6. Structure Tick Short-Circuit Gate (All 8 Flags Clean)
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void structureTickShortCircuitRequiresAllFlagsClean(@ForAll boolean legacyClaimsEmpty,
        @ForAll @IntRange(min = -2, max = 16) int unconvertedModuleCount, @ForAll boolean geometryDirty,
        @ForAll boolean attachClaims, @ForAll @IntRange(min = -2, max = 16) int reviewSectors,
        @ForAll boolean facingMatches, @ForAll boolean towerFastSweep, @ForAll boolean anySectorFastSweep) {
        boolean expected = legacyClaimsEmpty && unconvertedModuleCount == 0
            && !geometryDirty
            && !attachClaims
            && reviewSectors == 0
            && facingMatches
            && !towerFastSweep
            && !anySectorFastSweep;

        assertEquals(
            expected,
            CenterSingleTickKernel.canShortCircuitStructureTick(
                legacyClaimsEmpty,
                unconvertedModuleCount,
                geometryDirty,
                attachClaims,
                reviewSectors,
                facingMatches,
                towerFastSweep,
                anySectorFastSweep),
            "Short-circuit predicate must match exact 8-flag conjunction");

        // All-clean witness must always return true.
        assertTrue(
            CenterSingleTickKernel.canShortCircuitStructureTick(true, 0, false, false, 0, true, false, false),
            "All 8 flags clean must allow structure tick short-circuit");

        // Any single dirty/non-clean flag must block short-circuit.
        int nonZeroUnconverted = unconvertedModuleCount == 0 ? 1 : unconvertedModuleCount;
        int nonZeroReview = reviewSectors == 0 ? 1 : reviewSectors;
        assertFalse(CenterSingleTickKernel.canShortCircuitStructureTick(false, 0, false, false, 0, true, false, false));
        assertFalse(
            CenterSingleTickKernel
                .canShortCircuitStructureTick(true, nonZeroUnconverted, false, false, 0, true, false, false));
        assertFalse(CenterSingleTickKernel.canShortCircuitStructureTick(true, 0, true, false, 0, true, false, false));
        assertFalse(CenterSingleTickKernel.canShortCircuitStructureTick(true, 0, false, true, 0, true, false, false));
        assertFalse(
            CenterSingleTickKernel
                .canShortCircuitStructureTick(true, 0, false, false, nonZeroReview, true, false, false));
        assertFalse(CenterSingleTickKernel.canShortCircuitStructureTick(true, 0, false, false, 0, false, false, false));
        assertFalse(CenterSingleTickKernel.canShortCircuitStructureTick(true, 0, false, false, 0, true, true, false));
        assertFalse(CenterSingleTickKernel.canShortCircuitStructureTick(true, 0, false, false, 0, true, false, true));
    }

    // -------------------------------------------------------------------------
    // Pure-Java Test Doubles for Transaction Simulation
    // -------------------------------------------------------------------------

    private static final class SimulatedSlot implements CenterPhase2Logic.TransactionalSlot {

        final boolean isMeSlot;
        final int failMode; // -1 = ok, 0 = return 0, 1 = partial (amount - 1), 2 = throw
        final boolean failRestore;
        final boolean throwOnRestore;
        long balance;

        SimulatedSlot(boolean isMeSlot, long initialBalance, int failMode, boolean failRestore,
            boolean throwOnRestore) {
            this.isMeSlot = isMeSlot;
            this.balance = initialBalance;
            this.failMode = failMode;
            this.failRestore = failRestore;
            this.throwOnRestore = throwOnRestore;
        }

        @Override
        public long take(long amount) {
            if (failMode == 2) {
                throw new IllegalStateException("Simulated debit fault");
            }
            if (failMode == 0) {
                return 0L;
            }
            if (failMode == 1) {
                long partial = Math.max(0L, amount - 1L);
                balance -= partial;
                return partial;
            }
            long taken = Math.min(balance, amount);
            balance -= taken;
            return taken;
        }

        @Override
        public boolean restore(long amount) {
            if (failRestore) {
                if (throwOnRestore) {
                    throw new IllegalStateException("Simulated restore fault");
                }
                return false;
            }
            balance += amount;
            return true;
        }
    }

    private static final class RecordingTransactionHooks implements CenterSingleTickKernel.TransactionHooks {

        private final FaultKind faultKind;
        private final List<SimulatedSlot> slots;
        private final List<CenterPhase2Logic.DebitOperation> operations;
        private final long requestedPerSlot;

        boolean startWindowReturnedTrue;
        int endWindowCalls;
        int rollbackCommittedCalls;
        int publishCommitCalls;
        int quarantineCalls;
        String lastQuarantineReason;
        int lastQuarantineFailedIndex = Integer.MIN_VALUE;
        long lastQuarantineActual = Long.MIN_VALUE;

        RecordingTransactionHooks(FaultKind faultKind, List<SimulatedSlot> slots,
            List<CenterPhase2Logic.DebitOperation> operations, long requestedPerSlot) {
            this.faultKind = faultKind;
            this.slots = slots;
            this.operations = operations;
            this.requestedPerSlot = requestedPerSlot;
        }

        @Override
        public boolean startAwareWindow() {
            if (faultKind == FaultKind.START_WINDOW_FALSE) {
                startWindowReturnedTrue = false;
                return false;
            }
            startWindowReturnedTrue = true;
            return true;
        }

        @Override
        public boolean snapshotAndPlan() {
            return faultKind != FaultKind.NO_WORK;
        }

        @Override
        public boolean validateAndStageOutputs() {
            return faultKind != FaultKind.OUTPUT_FULL;
        }

        @Override
        public CenterPhase2Logic.AtomicDebitOutcome executeDebits() {
            return CenterPhase2Logic.executeAtomicDebits(operations);
        }

        @Override
        public boolean endAwareWindow() {
            endWindowCalls++;
            if (faultKind == FaultKind.END_WINDOW_FALSE_CLEAN_ROLLBACK
                || faultKind == FaultKind.END_WINDOW_FALSE_DIRTY_ROLLBACK) {
                return false;
            }
            if (faultKind == FaultKind.END_WINDOW_THROWS_CLEAN_ROLLBACK
                || faultKind == FaultKind.END_WINDOW_THROWS_DIRTY_ROLLBACK) {
                throw new IllegalStateException("Simulated endAwareWindow fault");
            }
            return true;
        }

        @Override
        public boolean rollbackCommittedDebits() {
            rollbackCommittedCalls++;
            if (faultKind == FaultKind.END_WINDOW_FALSE_DIRTY_ROLLBACK
                || faultKind == FaultKind.END_WINDOW_THROWS_DIRTY_ROLLBACK) {
                return false;
            }
            boolean clean = true;
            for (int i = slots.size() - 1; i >= 0; i--) {
                if (!slots.get(i)
                    .restore(requestedPerSlot)) {
                    clean = false;
                }
            }
            return clean;
        }

        @Override
        public void publishCommit() {
            publishCommitCalls++;
        }

        @Override
        public void quarantineFault(String reason, int failedIndex, long actualAtFailure) {
            quarantineCalls++;
            lastQuarantineReason = reason;
            lastQuarantineFailedIndex = failedIndex;
            lastQuarantineActual = actualAtFailure;
        }
    }
}
