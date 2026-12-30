// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;

/**
 * Pure-Java jqwik property tests for virtual circuit filtering and atomic debit rollback.
 * Zero MC/GT {@code <clinit>} dependency.
 */
class CenterVirtualCircuitRollbackPropertyTest {

    private static final class FakeSlot implements CenterPhase2Logic.TransactionalSlot {

        long balance;
        final boolean throwOnTake;
        final boolean failRestore;

        FakeSlot(long balance, boolean throwOnTake, boolean failRestore) {
            this.balance = balance;
            this.throwOnTake = throwOnTake;
            this.failRestore = failRestore;
        }

        @Override
        public long take(long amount) {
            if (throwOnTake) throw new IllegalStateException("Simulated hatch failure");
            long taken = Math.min(balance, amount);
            balance -= taken;
            return taken;
        }

        @Override
        public boolean restore(long amount) {
            if (failRestore) return false;
            balance += amount;
            return true;
        }
    }

    private static final class Entry {

        final boolean circuit;
        final boolean progSlot;
        final int size;

        Entry(boolean circuit, boolean progSlot, int size) {
            this.circuit = circuit;
            this.progSlot = progSlot;
            this.size = size;
        }
    }

    @Property(tries = 200)
    void virtualCircuitsAndZeroSizeCatalystsAreAlwaysFiltered(
        @ForAll @Size(min = 0, max = 24) List<@IntRange(min = 0, max = 64) Integer> sizes,
        @ForAll @Size(min = 0, max = 24) List<Boolean> circuitFlags,
        @ForAll @Size(min = 0, max = 24) List<Boolean> progFlags) {
        int n = Math.min(sizes.size(), Math.min(circuitFlags.size(), progFlags.size()));
        List<Entry> raw = new ArrayList<>(n);
        int expectedConsumable = 0;
        for (int i = 0; i < n; i++) {
            boolean c = circuitFlags.get(i);
            boolean p = progFlags.get(i);
            int s = sizes.get(i);
            raw.add(new Entry(c, p, s));
            if (!c && !p && s > 0) expectedConsumable++;
        }

        List<Entry> filtered = CenterPhase2Logic.filterConsumableEntries(
            raw,
            e -> CenterPhase2Logic.isVirtualCircuitOrCatalyst(e.circuit, e.progSlot, e.size));

        assertEquals(expectedConsumable, filtered.size());
        for (Entry e : filtered) {
            assertFalse(e.circuit, "Virtual circuit leaked into consumable list");
            assertFalse(e.progSlot, "Programmable circuit slot leaked into consumable list");
            assertTrue(e.size > 0, "Zero-size catalyst leaked into consumable list");
        }
    }

    @Property(tries = 200)
    void atomicDebitCommitsExactAmountsWhenAllSlotsSufficient(
        @ForAll @Size(min = 1, max = 16) List<@IntRange(min = 1, max = 500) Integer> requests,
        @ForAll @Size(min = 1, max = 16) List<@IntRange(min = 0, max = 500) Integer> extras) {
        int n = Math.min(requests.size(), extras.size());
        List<FakeSlot> slots = new ArrayList<>(n);
        List<CenterPhase2Logic.DebitOperation> ops = new ArrayList<>(n);
        long[] initial = new long[n];

        for (int i = 0; i < n; i++) {
            long req = requests.get(i);
            long bal = req + extras.get(i);
            initial[i] = bal;
            FakeSlot slot = new FakeSlot(bal, false, false);
            slots.add(slot);
            ops.add(new CenterPhase2Logic.DebitOperation(slot, req));
        }

        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(ops);
        assertTrue(outcome.committed);
        assertTrue(outcome.rolledBackCleanly);
        assertEquals(-1, outcome.failedIndex);
        for (int i = 0; i < n; i++) {
            assertEquals(initial[i] - requests.get(i), slots.get(i).balance);
        }
    }

    @Property(tries = 200)
    void partialFailureMidCommitRollsBackAllBalancesExactly(
        @ForAll @Size(min = 2, max = 16) List<@IntRange(min = 2, max = 500) Integer> requests,
        @ForAll @IntRange(min = 0, max = 15) int rawFailIndex, @ForAll boolean throwException) {
        int n = requests.size();
        int failIndex = Math.floorMod(rawFailIndex, n);
        List<FakeSlot> slots = new ArrayList<>(n);
        List<CenterPhase2Logic.DebitOperation> ops = new ArrayList<>(n);
        long[] initial = new long[n];

        for (int i = 0; i < n; i++) {
            long req = requests.get(i);
            long bal = i == failIndex ? req / 2 : req + 100;
            initial[i] = bal;
            FakeSlot slot = new FakeSlot(bal, i == failIndex && throwException, false);
            slots.add(slot);
            ops.add(new CenterPhase2Logic.DebitOperation(slot, req));
        }

        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(ops);
        assertFalse(outcome.committed);
        if (throwException) {
            assertFalse(outcome.rolledBackCleanly, "Exception during take() leaves debit state unknown");
            assertTrue(outcome.hasUnknownEffect);
            assertEquals(CenterPhase2Logic.DebitFailureStage.TAKE_THREW_UNKNOWN, outcome.failureStage);
        } else {
            assertTrue(outcome.rolledBackCleanly, "Clean rollback must succeed when restore is supported");
        }
        assertEquals(failIndex, outcome.failedIndex);
        assertEquals(throwException ? -1L : initial[failIndex], outcome.actualAtFailure);

        for (int i = 0; i < n; i++) {
            assertEquals(
                initial[i],
                slots.get(i).balance,
                "Slot " + i + " balance must be conserved with zero loss/dupe after rollback");
        }
    }

    @Property(tries = 200)
    void failedRestoreReportsUncleanRollbackHonestly(
        @ForAll @Size(min = 2, max = 12) List<@IntRange(min = 2, max = 200) Integer> requests) {
        int n = requests.size();
        int failIndex = n - 1;
        List<FakeSlot> slots = new ArrayList<>(n);
        List<CenterPhase2Logic.DebitOperation> ops = new ArrayList<>(n);

        for (int i = 0; i < n; i++) {
            long req = requests.get(i);
            long bal = i == failIndex ? 0L : req + 50;
            FakeSlot slot = new FakeSlot(bal, false, i == 0);
            slots.add(slot);
            ops.add(new CenterPhase2Logic.DebitOperation(slot, req));
        }

        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(ops);
        assertFalse(outcome.committed);
        assertFalse(outcome.rolledBackCleanly, "Must flag unclean rollback when compensating restore fails");
        assertEquals(failIndex, outcome.failedIndex);
    }
}
