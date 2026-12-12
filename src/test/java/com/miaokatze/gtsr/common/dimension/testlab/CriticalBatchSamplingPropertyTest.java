// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

class CriticalBatchSamplingPropertyTest {

    @Property(tries = 200)
    void smallWaterStocksPayTwoIndividuallyRoundedBills(@ForAll @IntRange(min = 0, max = 8192) int stock) {
        TestLabCriticalTask.SolarBatch batch = new TestLabCriticalTask.SolarBatch(stock, 1D);
        // At unit multipliers and these stocks the heat quantum, not the collector curve, limits each half.
        long groups = stock * 160L / 15000;
        assertEquals(groups * 6, batch.output);
        assertEquals(2 * ((groups * 3000 + 159) / 160), batch.water);
        assertTrue(batch.water <= stock);
    }

    @Property(tries = 200)
    void onlyTheExactUnspentWirelessCreditMayBeReversed(@ForAll long seed, @ForAll long bill) {
        BigInteger before = BigInteger.valueOf(seed)
            .abs()
            .shiftLeft(64);
        BigInteger expected = BigInteger.valueOf(bill)
            .abs()
            .add(BigInteger.ONE);
        BigInteger after = before.add(expected);
        assertEquals(before, after.add(TestLabCriticalTask.wirelessRollback(before, after, expected)));
        assertEquals(BigInteger.ZERO, TestLabCriticalTask.wirelessRollback(before, before, expected));
        assertThrows(
            IllegalStateException.class,
            () -> TestLabCriticalTask.wirelessRollback(before, after.add(BigInteger.ONE), expected));
        assertThrows(
            IllegalStateException.class,
            () -> TestLabCriticalTask.wirelessRollback(before, before.subtract(BigInteger.ONE), expected));
    }

    @Example
    void minimumSolarFixturePaysForAllThreeMedia() {
        assertEquals(0, new TestLabCriticalTask.SolarBatch(93, 1D).output);
        assertEquals(6, new TestLabCriticalTask.SolarBatch(94, 1D).output);
        TestLabCriticalTask.SolarBatch batch = new TestLabCriticalTask.SolarBatch(100, 1D);
        assertEquals(6, batch.output);
        assertEquals(38, batch.water);
        assertEquals(800_000, batch.coolant);
        assertEquals(600_000, batch.exciter);
    }
}
