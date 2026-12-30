// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

/**
 * Pure-Java jqwik regression tests for Step 0 (v2.2.35) P0 defects:
 * P0-1 (explicit fluid handoff entry bounds), P0-2 (high-voltage 0 EU billing bypass),
 * P0-3 (steam duration planning/commit parity), P0-4 (fluid quantity clamping),
 * and P0-6 (atomic debit rollback before irreversible ME slots).
 * Zero MC/GT {@code <clinit>} dependency.
 */
class CenterStep0P0RegressionPropertyTest {

    // -------------------------------------------------------------------------
    // P0-2: Recipe Energy Billing Gate (No High-Voltage 0 EU Bypass)
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void shouldBillRecipeEnergyAlwaysBillsAbove32EuPerTickEvenForLvExemptProcesses(@ForAll CenterProcess process,
        @ForAll @IntRange(min = 0, max = 512) int moduleStandbyEu,
        @ForAll @LongRange(min = 33L, max = 2_097_152L) long recipeEuPerTick) {
        assertTrue(
            CenterPhase2Logic.shouldBillRecipeEnergy(process, moduleStandbyEu, recipeEuPerTick),
            "Positive |EU/t| > 32 must always be billed for " + process);
        assertTrue(
            CenterPhase2Logic.shouldBillRecipeEnergy(process, moduleStandbyEu, -recipeEuPerTick),
            "Negative |EU/t| > 32 must always be billed for " + process);
        assertTrue(
            CenterPhase2Logic.shouldBillRecipeEnergy(process, 0, recipeEuPerTick),
            "Zero standby EU must never waive billing when |EU/t| > 32 for " + process);
        assertTrue(
            CenterPhase2Logic.shouldBillRecipeEnergy(process, 0, -recipeEuPerTick),
            "Zero standby EU must never waive billing when negative |EU/t| > 32 for " + process);
    }

    @Property(tries = 200)
    void shouldBillRecipeEnergyExemptsOnlyZeroStandbyLvExemptProcessesAtOrBelow32EuPerTick(
        @ForAll CenterProcess process, @ForAll @IntRange(min = 0, max = 256) int moduleStandbyEu,
        @ForAll @LongRange(min = -32L, max = 32L) long recipeEuPerTick) {
        boolean expected = !(moduleStandbyEu == 0 && process.isLvEnergyExempt());
        assertEquals(
            expected,
            CenterPhase2Logic.shouldBillRecipeEnergy(process, moduleStandbyEu, recipeEuPerTick),
            "Unexpected billing decision for " + process + " standby=" + moduleStandbyEu + " eut=" + recipeEuPerTick);

        boolean expectedAtZeroStandby = !process.isLvEnergyExempt();
        assertEquals(
            expectedAtZeroStandby,
            CenterPhase2Logic.shouldBillRecipeEnergy(process, 0, recipeEuPerTick),
            "Only LV-exempt processes may skip billing at standby=0 and |EU/t| <= 32: " + process);
        assertTrue(
            CenterPhase2Logic.shouldBillRecipeEnergy(CenterProcess.RECYCLER, 0, recipeEuPerTick),
            "RECYCLER must always bill recipe energy even at standby=0 and |EU/t| <= 32");
    }

    // -------------------------------------------------------------------------
    // P0-3: Steam Duration Planning / Commit Parity
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void steamDurationSatisfiesMonotonicityAndExactCeilingBounds(
        @ForAll @IntRange(min = 1, max = 10_000_000) int baseTicks) {
        long d10 = CenterPhase2Logic.steamDuration(baseTicks, 10);
        long d12 = CenterPhase2Logic.steamDuration(baseTicks, 12);
        long d15 = CenterPhase2Logic.steamDuration(baseTicks, 15);

        assertTrue(d15 >= 1L, "steamDuration(t, 15) must be >= 1");
        assertTrue(d12 >= 1L, "steamDuration(t, 12) must be >= 1");
        assertTrue(d10 >= 1L, "steamDuration(t, 10) must be >= 1");
        assertTrue(d15 <= d12, "Higher speed tier 15 must not be slower than 12");
        assertTrue(d12 <= d10, "Higher speed tier 12 must not be slower than 10");
        assertEquals(baseTicks, d10, "speedTenths == 10 must preserve baseTicks exactly");

        assertExactSteamCeiling(baseTicks, 10, d10);
        assertExactSteamCeiling(baseTicks, 12, d12);
        assertExactSteamCeiling(baseTicks, 15, d15);
    }

    private static void assertExactSteamCeiling(int baseTicks, int speedTenths, long duration) {
        long target = (long) baseTicks * 10L;
        assertTrue(
            duration * speedTenths >= target,
            "duration * speedTenths must be >= baseTicks * 10 for baseTicks=" + baseTicks + ", speed=" + speedTenths);
        assertTrue(
            (duration - 1L) * speedTenths < target,
            "(duration - 1) * speedTenths must be < baseTicks * 10 for baseTicks=" + baseTicks
                + ", speed="
                + speedTenths);
    }

    // -------------------------------------------------------------------------
    // P0-4: Fluid Quantity Clamping (No Phantom Fluid Duplication)
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void clampFluidQuantityStaysWithinBoundsAndZeroesNonPositiveAvailability(
        @ForAll @LongRange(min = -1_000_000L, max = 10_000_000_000L) long snapshotQuantity,
        @ForAll @LongRange(min = -1_000_000L, max = 10_000_000_000L) long liveAvailable) {
        long clamped = CenterPhase2Logic.clampFluidQuantity(snapshotQuantity, liveAvailable);

        assertTrue(
            clamped >= 0L && clamped <= Integer.MAX_VALUE,
            "Clamped quantity must stay in [0, Integer.MAX_VALUE]");
        assertTrue(clamped <= Math.max(0L, liveAvailable), "Clamped quantity must never exceed liveAvailable");
        assertTrue(clamped <= Math.max(0L, snapshotQuantity), "Clamped quantity must never exceed snapshotQuantity");

        if (liveAvailable <= 0L) {
            assertEquals(0L, clamped, "Non-positive liveAvailable must always clamp to 0");
        }
        assertEquals(
            0L,
            CenterPhase2Logic.clampFluidQuantity(snapshotQuantity, 0L),
            "Zero liveAvailable must always clamp to 0");
        long negativeLive = liveAvailable == 0L ? -1L : -Math.abs(liveAvailable);
        assertEquals(
            0L,
            CenterPhase2Logic.clampFluidQuantity(snapshotQuantity, negativeLive),
            "Negative liveAvailable must always clamp to 0");
    }

    // -------------------------------------------------------------------------
    // P0-1: Explicit Fluid Handoff Entry Index & Exclusions Guard
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void isValidHandoffEntryRejectsOutOfBoundsAndExcludedEntries(@ForAll @IntRange(min = -10, max = 32) int entryIndex,
        @ForAll @IntRange(min = 0, max = 24) int nodeCount, @ForAll boolean permittedByExclusions) {
        boolean expected = permittedByExclusions && entryIndex >= 0 && entryIndex < nodeCount;
        assertEquals(
            expected,
            CenterPhase2Logic.isValidHandoffEntry(entryIndex, nodeCount, permittedByExclusions),
            "Unexpected handoff entry validity for index=" + entryIndex
                + " nodeCount="
                + nodeCount
                + " permitted="
                + permittedByExclusions);

        assertFalse(
            CenterPhase2Logic.isValidHandoffEntry(-1, nodeCount, true),
            "entryIndex == -1 must always be rejected");
        assertFalse(
            CenterPhase2Logic.isValidHandoffEntry(nodeCount, nodeCount, true),
            "entryIndex == nodeCount must always be rejected");
        assertFalse(
            CenterPhase2Logic.isValidHandoffEntry(0, 0, true),
            "Empty graph (nodeCount == 0) must reject index 0");
        if (nodeCount > 0) {
            assertFalse(
                CenterPhase2Logic.isValidHandoffEntry(0, nodeCount, false),
                "Disallowed exclusions must always be rejected");
        }
    }

    // -------------------------------------------------------------------------
    // P0-6: Atomic Debit Rollback & Physical-Before-ME Ordering Invariant
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void atomicDebitsRollbackPhysicalPrefixWithoutTouchingTrailingMeSlots(
        @ForAll @IntRange(min = 0, max = 6) int physicalPrefixCount,
        @ForAll @IntRange(min = 1, max = 4) int trailingMeCount,
        @ForAll @LongRange(min = 1L, max = 1000L) long requestedPerSlot,
        @ForAll @IntRange(min = 0, max = 2) int failureMode) {
        long initialBalance = requestedPerSlot + 100L;
        List<Integer> rollbackOrder = new ArrayList<>();
        List<RecordingPhysicalSlot> prefixSlots = new ArrayList<>(physicalPrefixCount);
        List<CenterPhase2Logic.DebitOperation> operations = new ArrayList<>(physicalPrefixCount + 1 + trailingMeCount);

        for (int i = 0; i < physicalPrefixCount; i++) {
            RecordingPhysicalSlot slot = new RecordingPhysicalSlot(i, initialBalance, rollbackOrder);
            prefixSlots.add(slot);
            operations.add(new CenterPhase2Logic.DebitOperation(slot, requestedPerSlot));
        }

        FailingPhysicalSlot failingSlot = new FailingPhysicalSlot(initialBalance, failureMode);
        operations.add(new CenterPhase2Logic.DebitOperation(failingSlot, requestedPerSlot));

        AtomicInteger meTakeCalls = new AtomicInteger(0);
        AtomicInteger meRestoreCalls = new AtomicInteger(0);
        for (int m = 0; m < trailingMeCount; m++) {
            IrreversibleMeSlot meSlot = new IrreversibleMeSlot(meTakeCalls, meRestoreCalls);
            operations.add(new CenterPhase2Logic.DebitOperation(meSlot, requestedPerSlot));
        }

        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(operations);

        assertFalse(outcome.committed, "Debit sequence with failing physical slot must abort");
        if (failureMode == 2) {
            assertFalse(
                outcome.rolledBackCleanly,
                "Throwing take() leaves failing slot side effect unknown and must never claim clean rollback");
            assertTrue(outcome.hasUnknownEffect, "Throwing take() must mark unknown effect");
        } else {
            assertTrue(outcome.rolledBackCleanly, "Reversible physical prefix must roll back cleanly");
        }
        assertEquals(physicalPrefixCount, outcome.failedIndex, "Failure index must match the failing physical slot");

        for (int i = 0; i < physicalPrefixCount; i++) {
            assertEquals(
                initialBalance,
                prefixSlots.get(i).balance,
                "Prefix physical slot " + i + " must be restored to its exact initial balance");
        }
        assertEquals(
            initialBalance,
            failingSlot.balance,
            "Failing physical slot must be restored to its exact initial balance");

        assertEquals(physicalPrefixCount, rollbackOrder.size(), "Every debited prefix slot must roll back once");
        for (int idx = 0; idx < physicalPrefixCount; idx++) {
            assertEquals(
                physicalPrefixCount - 1 - idx,
                rollbackOrder.get(idx)
                    .intValue(),
                "Prefix slots must roll back in strict reverse order");
        }

        assertEquals(
            0,
            meTakeCalls.get(),
            "Trailing ME slots must never be touched when a preceding physical slot fails");
        assertEquals(0, meRestoreCalls.get(), "Trailing ME slots must never receive rollback calls when never debited");
    }

    @Property(tries = 200)
    void atomicDebitsCommitAllSlotsWhenEverySlotSucceeds(@ForAll @IntRange(min = 1, max = 8) int slotCount,
        @ForAll @LongRange(min = 1L, max = 1000L) long requestedPerSlot,
        @ForAll @LongRange(min = 0L, max = 500L) long surplus) {
        long initialBalance = requestedPerSlot + surplus;
        List<Integer> rollbackOrder = new ArrayList<>();
        List<RecordingPhysicalSlot> slots = new ArrayList<>(slotCount);
        List<CenterPhase2Logic.DebitOperation> operations = new ArrayList<>(slotCount);

        for (int i = 0; i < slotCount; i++) {
            RecordingPhysicalSlot slot = new RecordingPhysicalSlot(i, initialBalance, rollbackOrder);
            slots.add(slot);
            operations.add(new CenterPhase2Logic.DebitOperation(slot, requestedPerSlot));
        }

        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(operations);

        assertTrue(outcome.committed, "Debit sequence must commit when all slots succeed");
        assertTrue(outcome.rolledBackCleanly, "Committed sequence must report clean status");
        assertEquals(-1, outcome.failedIndex, "Committed sequence must have failedIndex == -1");
        assertTrue(rollbackOrder.isEmpty(), "Committed sequence must not roll back any slot");
        for (int i = 0; i < slotCount; i++) {
            assertEquals(surplus, slots.get(i).balance, "Committed slot must deduct exact requested amount");
        }
    }

    private static final class RecordingPhysicalSlot implements CenterPhase2Logic.TransactionalSlot {

        private final int index;
        private final List<Integer> rollbackOrder;
        long balance;

        RecordingPhysicalSlot(int index, long initialBalance, List<Integer> rollbackOrder) {
            this.index = index;
            this.balance = initialBalance;
            this.rollbackOrder = rollbackOrder;
        }

        @Override
        public long take(long amount) {
            long taken = Math.min(balance, amount);
            balance -= taken;
            return taken;
        }

        @Override
        public boolean restore(long amount) {
            balance += amount;
            rollbackOrder.add(index);
            return true;
        }
    }

    private static final class FailingPhysicalSlot implements CenterPhase2Logic.TransactionalSlot {

        private final int failureMode;
        long balance;

        FailingPhysicalSlot(long initialBalance, int failureMode) {
            this.balance = initialBalance;
            this.failureMode = failureMode;
        }

        @Override
        public long take(long amount) {
            if (failureMode == 2) {
                throw new IllegalStateException("Simulated physical slot debit fault");
            }
            long partial = failureMode == 0 ? 0L : Math.max(0L, amount - 1L);
            balance -= partial;
            return partial;
        }

        @Override
        public boolean restore(long amount) {
            balance += amount;
            return true;
        }
    }

    private static final class IrreversibleMeSlot implements CenterPhase2Logic.TransactionalSlot {

        private final AtomicInteger takeCalls;
        private final AtomicInteger restoreCalls;

        IrreversibleMeSlot(AtomicInteger takeCalls, AtomicInteger restoreCalls) {
            this.takeCalls = takeCalls;
            this.restoreCalls = restoreCalls;
        }

        @Override
        public long take(long amount) {
            takeCalls.incrementAndGet();
            return amount;
        }

        @Override
        public boolean restore(long amount) {
            restoreCalls.incrementAndGet();
            return false;
        }
    }
}
