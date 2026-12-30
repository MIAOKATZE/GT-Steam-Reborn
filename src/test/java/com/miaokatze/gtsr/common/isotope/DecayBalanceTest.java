// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.isotope;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class DecayBalanceTest {

    private static DecayBalance balance(double seconds, boolean fluid, boolean liquidOutput, long stock) {
        DecayBalance balance = new DecayBalance(seconds, fluid, liquidOutput);
        balance.deposit(stock);
        return balance;
    }

    @Test
    void allSixtyThreeInventoryThresholdsUseWholeLongs() {
        for (int bit = 0; bit < 63; bit++) {
            long threshold = 1L << bit;
            int speed = 16 + 4 * bit;
            var solid = balance(360, false, false, threshold);
            assertEquals(speed, solid.speed(false));
            assertEquals(speed * 4, solid.speed(true));
            solid.withdraw(1, false);
            assertEquals(bit > 0 ? speed - 4 : 0, solid.speed(false));
            if (threshold <= Long.MAX_VALUE / 1000) {
                var liquid = balance(60, true, false, threshold * 1000 - 999);
                assertEquals(speed, liquid.speed(false));
                liquid.withdraw(1, false);
                assertEquals(bit > 0 ? speed - 4 : 0, liquid.speed(false));
            }
        }
    }

    @Test
    void exactReferenceCountsAtTheLongBoundary() {
        var solid = balance(360, false, false, Long.MAX_VALUE);
        assertTrue(solid.step(false, true));
        assertEquals(3675398298136774599L, solid.output());
        var gas = balance(300, true, true, Long.MAX_VALUE);
        assertTrue(gas.step(true, true));
        assertEquals(8101977231420909000L, gas.output());
        var critical = balance(270, false, false, Long.MAX_VALUE);
        assertTrue(critical.step(true, true));
        assertEquals(8610276766244635605L, critical.output());
        var half = balance(264, false, false, Long.MAX_VALUE);
        assertTrue(half.step(false, true));
        assertEquals(Long.MAX_VALUE / 2, half.output());
        var fraction = balance(10.5, false, false, 16);
        assertTrue(fraction.step(false, true));
        assertEquals(14, fraction.output());
    }

    @Test
    void blockedOrIncompleteRowsPreserveCreditAndInventory() {
        var gas = balance(20, true, false, 1999);
        assertTrue(gas.step(false, false));
        assertEquals(0d, gas.progress());
        assertTrue(gas.step(false, true));
        assertTrue(gas.progress() > 0);
        assertEquals(0, gas.output());
        byte[] carry = gas.credit();
        gas.restore(gas.stock(), Long.MAX_VALUE, carry);
        assertFalse(gas.step(false, false));
        assertFalse(gas.step(false, true));
        assertArrayEquals(carry, gas.credit());
        assertEquals(1999, gas.stock());
        gas.withdraw(1, true);
        assertTrue(gas.step(false, true));
        assertEquals(Long.MAX_VALUE, gas.output());
        assertEquals(999, gas.stock());
        assertEquals(0d, gas.progress());
        assertFalse(gas.step(true, true));
        var tooMuch = balance(264, false, true, Long.MAX_VALUE);
        assertFalse(tooMuch.step(false, true));
        assertEquals(0, tooMuch.output());
        assertThrows(IllegalArgumentException.class, () -> tooMuch.deposit(1));
    }

    @Test
    void reloadingCreditEachSecondMatchesContinuousOperation() {
        var running = balance(2400, true, true, Long.MAX_VALUE);
        for (int second = 0; second < 120; second++) {
            var loaded = balance(2400, true, true, 0);
            loaded.restore(running.stock(), running.output(), running.credit());
            assertTrue(running.step(second >= 60, true));
            assertTrue(loaded.step(second >= 60, true));
            assertEquals(Long.MAX_VALUE, loaded.stock() + loaded.output());
            assertEquals(Long.MAX_VALUE % 1000, loaded.stock() % 1000);
            assertEquals(running.stock(), loaded.stock());
            assertArrayEquals(running.credit(), loaded.credit());
        }
    }
}
