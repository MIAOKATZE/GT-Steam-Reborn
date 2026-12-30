// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

/**
 * Pure-Java jqwik property tests for Stage 1C {@link CenterOutputAccounting} covering all 5 output boundary matrix rows
 * and verifying {@code confirmed + unattempted + attempted_unknown == originalBatch} per product and in aggregate.
 * Zero MC/GT/AE2 {@code <clinit>} dependency.
 */
class CenterOutputBoundaryPropertyTest {

    /**
     * The 5 Stage 1C output boundary matrix rows:
     * 1. NATIVE_FILL_CLEAN: all native Fill arraycopy + markDirty succeed.
     * 2. NATIVE_FILL_MARK_DIRTY_THROWS: Fill arraycopy succeeds on bus k, then markDirty() throws; bus 0..k confirmed,
     * bus k+1..N-1 unattempted, persistenceUnconfirmed = true.
     * 3. COMPRESSED_FILL_CLEAN: all CompressedFill setStackInSlot + markDirty succeed.
     * 4. COMPRESSED_FILL_SLOT_THROWS: CompressedFill setStackInSlot throws at bus k slot s; prior slots confirmed,
     * throwing slot attempted_unknown, remaining slots/buses unattempted, persistenceUnconfirmed = false.
     * 5. COMPRESSED_FILL_MARK_DIRTY_THROWS: all slots of bus k succeed, then markDirty() throws; bus 0..k confirmed,
     * bus k+1..N-1 unattempted, persistenceUnconfirmed = true.
     */
    private enum OutputBoundaryRow {
        NATIVE_FILL_CLEAN,
        NATIVE_FILL_MARK_DIRTY_THROWS,
        COMPRESSED_FILL_CLEAN,
        COMPRESSED_FILL_SLOT_THROWS,
        COMPRESSED_FILL_MARK_DIRTY_THROWS
    }

    private static final class PlannedBus {

        final int[] productIndices;
        final long[] slotCounts;
        final int size;

        PlannedBus(int[] productIndices, long[] slotCounts, int size) {
            this.productIndices = productIndices;
            this.slotCounts = slotCounts;
            this.size = size;
        }
    }

    @Property(tries = 250)
    void allFiveOutputBoundaryMatrixRowsConserveOriginalBatch(@ForAll OutputBoundaryRow row,
        @ForAll @IntRange(min = 1, max = 5) int productCount, @ForAll @IntRange(min = 1, max = 4) int slotsPerBus,
        @ForAll long seed) {
        Random rng = new Random(seed);
        String[] keys = new String[productCount];
        long[] originalAmounts = new long[productCount];
        long totalOriginal = 0L;

        // Plan multi-bus fills so every product splits across slots and buses.
        List<int[]> busProdList = new ArrayList<>();
        List<long[]> busCountList = new ArrayList<>();
        List<Integer> busSizeList = new ArrayList<>();

        int[] curProd = new int[slotsPerBus];
        long[] curCount = new long[slotsPerBus];
        int curSize = 0;

        for (int p = 0; p < productCount; p++) {
            keys[p] = "product#" + p;
            int chunks = 1 + rng.nextInt(4);
            long prodTotal = 0L;
            for (int c = 0; c < chunks; c++) {
                long amount = 1L + rng.nextInt(512);
                prodTotal += amount;
                if (curSize == slotsPerBus) {
                    busProdList.add(curProd);
                    busCountList.add(curCount);
                    busSizeList.add(curSize);
                    curProd = new int[slotsPerBus];
                    curCount = new long[slotsPerBus];
                    curSize = 0;
                }
                curProd[curSize] = p;
                curCount[curSize] = amount;
                curSize++;
            }
            originalAmounts[p] = prodTotal;
            totalOriginal += prodTotal;
        }
        if (curSize > 0) {
            busProdList.add(curProd);
            busCountList.add(curCount);
            busSizeList.add(curSize);
        }

        List<PlannedBus> buses = new ArrayList<>(busProdList.size());
        for (int b = 0; b < busProdList.size(); b++) {
            buses.add(new PlannedBus(busProdList.get(b), busCountList.get(b), busSizeList.get(b)));
        }

        int failBus = rng.nextInt(buses.size());
        int failSlot = rng.nextInt(buses.get(failBus).size);

        CenterOutputAccounting.Tracker tracker = new CenterOutputAccounting.Tracker(keys, originalAmounts);
        long expectedConfirmed = 0L;
        long expectedAttemptedUnknown = 0L;
        boolean expectedPersistenceUnconfirmed = false;

        switch (row) {
            case NATIVE_FILL_CLEAN:
                for (PlannedBus bus : buses) {
                    for (int s = 0; s < bus.size; s++) {
                        tracker.markConfirmed(bus.productIndices[s], bus.slotCounts[s]);
                        expectedConfirmed += bus.slotCounts[s];
                    }
                }
                break;

            case NATIVE_FILL_MARK_DIRTY_THROWS:
                for (int b = 0; b < buses.size(); b++) {
                    PlannedBus bus = buses.get(b);
                    // System.arraycopy succeeds for bus b first -> all slots in bus b confirmed.
                    for (int s = 0; s < bus.size; s++) {
                        tracker.markConfirmed(bus.productIndices[s], bus.slotCounts[s]);
                        expectedConfirmed += bus.slotCounts[s];
                    }
                    if (b == failBus) {
                        // markDirty() throws -> persistenceUnconfirmed = true, remaining buses unattempted.
                        tracker.markPersistenceUnconfirmed();
                        expectedPersistenceUnconfirmed = true;
                        break;
                    }
                }
                break;

            case COMPRESSED_FILL_CLEAN:
                for (PlannedBus bus : buses) {
                    for (int s = 0; s < bus.size; s++) {
                        tracker.markConfirmed(bus.productIndices[s], bus.slotCounts[s]);
                        expectedConfirmed += bus.slotCounts[s];
                    }
                }
                break;

            case COMPRESSED_FILL_SLOT_THROWS:
                outer: for (int b = 0; b < buses.size(); b++) {
                    PlannedBus bus = buses.get(b);
                    for (int s = 0; s < bus.size; s++) {
                        if (b == failBus && s == failSlot) {
                            // setStackInSlot throws -> throwing slot is attempted_unknown, rest unattempted.
                            tracker.markAttemptedUnknown(bus.productIndices[s], bus.slotCounts[s]);
                            expectedAttemptedUnknown += bus.slotCounts[s];
                            break outer;
                        }
                        tracker.markConfirmed(bus.productIndices[s], bus.slotCounts[s]);
                        expectedConfirmed += bus.slotCounts[s];
                    }
                }
                break;

            case COMPRESSED_FILL_MARK_DIRTY_THROWS:
                for (int b = 0; b < buses.size(); b++) {
                    PlannedBus bus = buses.get(b);
                    for (int s = 0; s < bus.size; s++) {
                        tracker.markConfirmed(bus.productIndices[s], bus.slotCounts[s]);
                        expectedConfirmed += bus.slotCounts[s];
                    }
                    if (b == failBus) {
                        // All slots of bus b already confirmed; markDirty() throws -> persistenceUnconfirmed = true,
                        // remaining buses unattempted.
                        tracker.markPersistenceUnconfirmed();
                        expectedPersistenceUnconfirmed = true;
                        break;
                    }
                }
                break;
        }

        CenterOutputAccounting.OutputCommitReceipt receipt = tracker.build();

        // Exact per-product conservation invariant.
        assertEquals(productCount, receipt.entries.size());
        for (int p = 0; p < productCount; p++) {
            CenterOutputAccounting.Entry entry = receipt.entries.get(p);
            assertEquals(p, entry.productIndex);
            assertEquals(originalAmounts[p], entry.originalAmount);
            assertEquals(
                entry.originalAmount,
                entry.confirmedAmount + entry.unattemptedAmount + entry.attemptedUnknownAmount,
                "Per-product conservation invariant failed for " + row + " product " + p);
        }

        // Exact batch-level totals.
        long expectedUnattempted = totalOriginal - expectedConfirmed - expectedAttemptedUnknown;
        assertEquals(totalOriginal, receipt.totalOriginal());
        assertEquals(expectedConfirmed, receipt.totalConfirmed());
        assertEquals(expectedUnattempted, receipt.totalUnattempted());
        assertEquals(expectedAttemptedUnknown, receipt.totalAttemptedUnknown());
        assertEquals(
            receipt.totalOriginal(),
            receipt.totalConfirmed() + receipt.totalUnattempted() + receipt.totalAttemptedUnknown(),
            "Aggregate conservation invariant failed for " + row);
        assertEquals(expectedPersistenceUnconfirmed, receipt.persistenceUnconfirmed);

        boolean expectedFault = row != OutputBoundaryRow.NATIVE_FILL_CLEAN
            && row != OutputBoundaryRow.COMPRESSED_FILL_CLEAN;
        assertEquals(expectedFault, receipt.hasFault(), "hasFault() mismatch for " + row);

        if (row == OutputBoundaryRow.COMPRESSED_FILL_SLOT_THROWS) {
            assertTrue(receipt.hasAttemptedUnknown(), "Throwing slot must record attempted_unknown > 0");
            assertFalse(
                receipt.persistenceUnconfirmed,
                "Slot throw before markDirty must not set persistenceUnconfirmed");
        } else if (row == OutputBoundaryRow.NATIVE_FILL_MARK_DIRTY_THROWS
            || row == OutputBoundaryRow.COMPRESSED_FILL_MARK_DIRTY_THROWS) {
                assertFalse(
                    receipt.hasAttemptedUnknown(),
                    "markDirty throw after slot write must have attempted_unknown == 0");
                assertTrue(receipt.persistenceUnconfirmed, "markDirty throw must set persistenceUnconfirmed");
                assertEquals(failBus < buses.size() - 1, receipt.hasUnattempted());
            } else {
                assertFalse(receipt.hasUnattempted());
                assertFalse(receipt.hasAttemptedUnknown());
                assertFalse(receipt.persistenceUnconfirmed);
            }
    }

    @Property(tries = 100)
    void entryConstructorRejectsConservationViolations(@ForAll @LongRange(min = 1L, max = 10_000L) long original,
        @ForAll @LongRange(min = 1L, max = 100L) long delta) {
        assertThrows(
            IllegalArgumentException.class,
            () -> new CenterOutputAccounting.Entry(0, "p0", original, original - 1L, 0L, 0L));
        assertThrows(
            IllegalArgumentException.class,
            () -> new CenterOutputAccounting.Entry(0, "p0", original, original, delta, 0L));
        assertThrows(
            IllegalArgumentException.class,
            () -> new CenterOutputAccounting.Entry(0, "p0", original, -1L, original + 1L, 0L));
    }
}
