// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.steam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

/** Guards historical commits 7266998d and c81f88de (exact fractional steam work billing and peak budget). */
class SteamWorkBudgetPropertyTest {

    @Property(tries = 200)
    void partitionedChargesSumExactlyToTotal(@ForAll @LongRange(min = 0, max = 1_000_000_000L) long total,
        @ForAll @IntRange(min = 1, max = 500) int duration, @ForAll @IntRange(min = 1, max = 32) int step) {
        long sum = 0;
        int offset = 0;
        while (offset < duration) {
            int work = Math.min(step, duration - offset);
            long slice = SteamWorkBudget.charge(total, duration, offset, work);
            assertTrue(slice >= 0);
            assertTrue(slice <= SteamWorkBudget.peak(total, duration, work));
            sum += slice;
            offset += work;
        }
        assertEquals(total, sum);
    }

    @Property(tries = 200)
    void peakMatchesExactCeilingAndBoundsEveryOffset(@ForAll @LongRange(min = 0, max = 1_000_000_000L) long total,
        @ForAll @IntRange(min = 1, max = 500) int duration, @ForAll @IntRange(min = 1, max = 128) int rawWork,
        @ForAll @IntRange(min = 0, max = 499) int rawOffset) {
        int work = Math.min(rawWork, duration);
        int offset = rawOffset % (duration - work + 1);
        long peak = SteamWorkBudget.peak(total, duration, work);
        long expectedPeak = BigInteger.valueOf(total)
            .multiply(BigInteger.valueOf(work))
            .add(BigInteger.valueOf(duration - 1L))
            .divide(BigInteger.valueOf(duration))
            .longValueExact();
        assertEquals(expectedPeak, peak);
        long charge = SteamWorkBudget.charge(total, duration, offset, work);
        assertTrue(charge >= 0 && charge <= peak);
    }
}
