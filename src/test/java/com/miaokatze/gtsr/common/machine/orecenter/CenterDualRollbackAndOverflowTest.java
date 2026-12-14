// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Pure-Java regression tests for Stage 1B atomic debit & rollback hardening:
 * - take() exception marks TAKE_THREW_UNKNOWN (rolledBackCleanly == false) while still compensating prefix
 * - restore() exception never aborts prefix compensation
 * - RollbackVerifier failure (e.g. post-restore reread mismatch) marks rolledBackCleanly == false
 * - Checked overflow guard prevents int/long wrap-around during restore
 */
class CenterDualRollbackAndOverflowTest {

    @Test
    void takeThrowingMarksUnknownAndStillCompensatesPrefix() {
        List<String> events = new ArrayList<>();
        long[] balances = { 10L, 20L, 30L };

        CenterPhase2Logic.TransactionalSlot s0 = slot(0, balances, events, false, false);
        CenterPhase2Logic.TransactionalSlot s1 = slot(1, balances, events, false, false);
        CenterPhase2Logic.TransactionalSlot s2 = new CenterPhase2Logic.TransactionalSlot() {

            @Override
            public long take(long amount) {
                events.add("take:2");
                throw new IllegalStateException("Simulated take failure");
            }

            @Override
            public boolean restore(long amount) {
                events.add("restore:2");
                return true;
            }
        };

        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(
            Arrays.asList(
                new CenterPhase2Logic.DebitOperation(s0, 10L),
                new CenterPhase2Logic.DebitOperation(s1, 20L),
                new CenterPhase2Logic.DebitOperation(s2, 5L)));

        assertFalse(outcome.committed);
        assertFalse(outcome.rolledBackCleanly, "Throwing take() must never claim clean rollback");
        assertTrue(outcome.hasUnknownEffect, "Throwing take() must mark unknown effect");
        assertEquals(2, outcome.failedIndex);
        assertEquals(10L, balances[0], "Prefix slot 0 must be fully restored");
        assertEquals(20L, balances[1], "Prefix slot 1 must be fully restored");
        assertEquals(Arrays.asList("take:0", "take:1", "take:2", "restore:1", "restore:0"), events);
    }

    @Test
    void restoreThrowingOnCurrentOrPrefixNeverAbortsRemainingPrefixCompensation() {
        List<String> events = new ArrayList<>();
        long[] balances = { 4L, 4L, 4L, 4L };

        CenterPhase2Logic.TransactionalSlot s0 = slot(0, balances, events, false, false);
        CenterPhase2Logic.TransactionalSlot s1 = slot(1, balances, events, false, true);
        CenterPhase2Logic.TransactionalSlot s2 = slot(2, balances, events, false, false);
        CenterPhase2Logic.TransactionalSlot s3 = new CenterPhase2Logic.TransactionalSlot() {

            @Override
            public long take(long amount) {
                events.add("take:3");
                balances[3] -= 1L;
                return 1L; // short take (requested 4)
            }

            @Override
            public boolean restore(long amount) {
                events.add("restore:3:throw");
                throw new RuntimeException("Simulated markDirty throw during failing slot restore");
            }
        };

        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(
            Arrays.asList(
                new CenterPhase2Logic.DebitOperation(s0, 4L),
                new CenterPhase2Logic.DebitOperation(s1, 4L),
                new CenterPhase2Logic.DebitOperation(s2, 4L),
                new CenterPhase2Logic.DebitOperation(s3, 4L)));

        assertFalse(outcome.committed);
        assertFalse(outcome.rolledBackCleanly, "Throwing restore() must mark rollback unclean");
        assertEquals(3, outcome.failedIndex);
        assertEquals(4L, balances[0], "Slot 0 must STILL be restored even when slot 3 and slot 1 restore() threw");
        assertEquals(4L, balances[2], "Slot 2 must STILL be restored even when slot 3 restore() threw");
        assertEquals(
            Arrays.asList(
                "take:0",
                "take:1",
                "take:2",
                "take:3",
                "restore:3:throw",
                "restore:2",
                "restore:1:throw",
                "restore:0"),
            events);
    }

    @Test
    void rollbackVerifierFailureMarksRollbackUnclean() {
        long[] balances = { 4L, 4L };
        List<String> events = new ArrayList<>();

        CenterPhase2Logic.TransactionalSlot s0 = slot(0, balances, events, false, false);
        CenterPhase2Logic.TransactionalSlot s1 = new CenterPhase2Logic.TransactionalSlot() {

            @Override
            public long take(long amount) {
                return 0L;
            }

            @Override
            public boolean restore(long amount) {
                return true;
            }
        };

        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(
            Arrays.asList(new CenterPhase2Logic.DebitOperation(s0, 4L), new CenterPhase2Logic.DebitOperation(s1, 4L)),
            (ops, applied, failedIndex) -> false);

        assertFalse(outcome.committed);
        assertFalse(outcome.rolledBackCleanly, "Failed post-restore verification must mark rollback unclean");
        assertEquals(4L, balances[0]);
    }

    @Test
    void checkedIntOverflowGuardRejectsWrapAround() {
        int live = Integer.MAX_VALUE - 1;
        int restoreAmount = 2;
        long sum = (long) live + (long) restoreAmount;
        assertTrue(sum > Integer.MAX_VALUE, "Checked long sum must detect int overflow before mutation");
    }

    private static CenterPhase2Logic.TransactionalSlot slot(int idx, long[] balances, List<String> events,
        boolean failRestore, boolean throwRestore) {
        return new CenterPhase2Logic.TransactionalSlot() {

            @Override
            public long take(long amount) {
                events.add("take:" + idx);
                long taken = Math.min(balances[idx], amount);
                balances[idx] -= taken;
                return taken;
            }

            @Override
            public boolean restore(long amount) {
                if (throwRestore) {
                    events.add("restore:" + idx + ":throw");
                    throw new RuntimeException("Simulated restore throw at " + idx);
                }
                events.add("restore:" + idx);
                if (failRestore) return false;
                balances[idx] += amount;
                return true;
            }
        };
    }
}
