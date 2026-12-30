// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

import com.miaokatze.gtsr.common.steam.SteamFuel;

/** Guards historical commit 7266998d (steam fluid drill cycle prepayment, identity lock, and output scaling). */
class SteamFluidDrillCyclePropertyTest {

    @Property(tries = 200)
    void restoreClampsAndMarksUncertainOnOutOfBoundsOrUnresolved(@ForAll @IntRange(min = -5000, max = 10000) int amount,
        @ForAll boolean heated, @ForAll boolean unresolved, @ForAll @IntRange(min = -500, max = 5000) int request,
        @ForAll @IntRange(min = 1, max = 6000) int limit) {
        SteamFluidDrillCycle cycle = new SteamFluidDrillCycle();
        cycle.restore(amount, heated, unresolved, request, limit);
        int expectedPrepaid = Math.max(0, Math.min(limit, amount));
        int expectedRequest = Math.max(0, Math.min(limit, request));
        boolean expectedUncertain = unresolved || request != 0 || amount < 0 || amount > limit;
        assertEquals(expectedPrepaid, cycle.prepaid());
        assertEquals(expectedRequest, cycle.unresolvedRequest());
        assertEquals(expectedUncertain, cycle.isUncertain());
        assertEquals(heated && (expectedPrepaid > 0 || expectedUncertain), cycle.superheated());
    }

    @Property(tries = 200)
    void prepaidCycleNeverSwitchesFuelIdentityAndConservesBalance(@ForAll @IntRange(min = 10, max = 2000) int required,
        @ForAll @IntRange(min = 1, max = 1000) int partial, @ForAll boolean heated) {
        int prepaid = Math.min(partial, required - 1);
        SteamFluidDrillCycle cycle = new SteamFluidDrillCycle();
        cycle.paid(prepaid, heated);
        assertEquals(prepaid, cycle.prepaid());
        assertEquals(heated, cycle.superheated());

        int needed = required - prepaid;
        assertThrows(IllegalArgumentException.class, () -> cycle.paid(1, !heated));

        cycle.paid(needed, heated);
        assertEquals(required, cycle.prepaid());
        cycle.spend(required);
        assertEquals(0, cycle.prepaid());
        assertFalse(cycle.superheated());
    }

    @Property(tries = 200)
    void failedPaymentLocksCycleIntoUncertainState(@ForAll @IntRange(min = 1, max = 2000) int requested,
        @ForAll boolean heated) {
        SteamFluidDrillCycle cycle = new SteamFluidDrillCycle();
        boolean ok = cycle.attemptPayment(
            requested,
            heated,
            4_000,
            () -> { throw new IllegalStateException("simulated withdrawal fault"); });
        assertFalse(ok);
        assertTrue(cycle.isUncertain());
        assertEquals(requested, cycle.unresolvedRequest());
        assertFalse(cycle.attemptPayment(1, heated, 4_000, () -> {}));
    }

    @Property(tries = 200)
    void outputMonotonicInEfficiency(@ForAll @IntRange(min = 1, max = 6) int tier,
        @ForAll @IntRange(min = -500, max = 10500) int effA, @ForAll @IntRange(min = -500, max = 10500) int effB,
        @ForAll @IntRange(min = 0, max = 3) int mode, @ForAll boolean nether) {
        int lo = Math.min(effA, effB);
        int hi = Math.max(effA, effB);
        int outLo = SteamFluidDrillCycle.output(tier, lo, mode, nether);
        int outHi = SteamFluidDrillCycle.output(tier, hi, mode, nether);
        assertTrue(outLo >= 0);
        assertTrue(outHi >= outLo);
    }

    @Property(tries = 200)
    void workPerTickAndRestoredWorkStayPositive(@ForAll SteamFuel fuel,
        @ForAll @IntRange(min = 0, max = 16) int saved) {
        int live = SteamFluidDrillCycle.workPerTick(fuel);
        int restored = SteamFluidDrillCycle.restoredWorkPerTick(saved, fuel);
        assertTrue(live >= 1);
        assertTrue(restored >= 1);
        if (saved == 0 || saved == fuel.speed()) {
            assertEquals(fuel.speed(), restored);
        } else {
            assertEquals(live, restored);
        }
    }
}
