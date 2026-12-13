// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
        if (expectedUncertain) {
            assertEquals(0, cycle.select(1, limit, limit));
        }
    }

    @Property(tries = 200)
    void prepaidCycleNeverSwitchesFuelIdentityAndConservesBalance(@ForAll @IntRange(min = 10, max = 2000) int required,
        @ForAll @IntRange(min = 1, max = 1000) int partial, @ForAll boolean heated,
        @ForAll @IntRange(min = 0, max = 3000) int otherAvailable) {
        int prepaid = Math.min(partial, required - 1);
        SteamFluidDrillCycle cycle = new SteamFluidDrillCycle();
        cycle.paid(prepaid, heated);
        assertEquals(prepaid, cycle.prepaid());
        assertEquals(heated, cycle.superheated());

        int needed = required - prepaid;
        int ordinaryStock = heated ? otherAvailable : needed - 1;
        int heatedStock = heated ? needed - 1 : otherAvailable;
        assertEquals(0, cycle.select(required, ordinaryStock, heatedStock));

        int selected = cycle.select(required, heated ? 0 : needed, heated ? needed : 0);
        assertEquals(heated ? 2 : 1, selected);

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
        assertEquals(0, cycle.select(1, 4_000, 4_000));
        assertFalse(cycle.attemptPayment(1, heated, 4_000, () -> {}));
    }

    @Property(tries = 200)
    void outputMonotonicInEfficiencyAndRespectsLegacyHeatedBonus(@ForAll @IntRange(min = 1, max = 6) int tier,
        @ForAll @IntRange(min = -500, max = 10500) int effA, @ForAll @IntRange(min = -500, max = 10500) int effB,
        @ForAll @IntRange(min = 0, max = 3) int mode, @ForAll boolean nether) {
        int lo = Math.min(effA, effB);
        int hi = Math.max(effA, effB);
        int outLo = SteamFluidDrillCycle.output(tier, lo, mode, nether, false);
        int outHi = SteamFluidDrillCycle.output(tier, hi, mode, nether, false);
        assertTrue(outLo >= 0);
        assertTrue(outHi >= outLo);
        assertEquals(outHi * 2, SteamFluidDrillCycle.output(tier, hi, mode, nether, true));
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
