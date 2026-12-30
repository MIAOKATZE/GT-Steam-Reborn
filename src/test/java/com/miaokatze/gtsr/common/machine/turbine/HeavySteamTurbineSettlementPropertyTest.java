// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.turbine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

import com.miaokatze.gtsr.common.steam.SteamFuel;

/**
 * Guards historical commit c81f88de (heavy steam turbine fuel precheck, settlement bounds, and EU credit conservation).
 */
class HeavySteamTurbineSettlementPropertyTest {

    @Property(tries = 200)
    void settleConservesEnergyAndNeverExceedsBounds(@ForAll @IntRange(min = 1, max = 6) int tier,
        @ForAll SteamFuel fuel, @ForAll @IntRange(min = 0, max = 400) int efficiency,
        @ForAll @IntRange(min = 0, max = 200_000) int credit, @ForAll @IntRange(min = 0, max = 200_000) int available,
        @ForAll @LongRange(min = 0, max = 200_000) long outputRoom,
        @ForAll @IntRange(min = 0, max = 200_000) int coolantRoom) {
        HeavySteamTurbineCycle.Settlement s = HeavySteamTurbineCycle
            .settle(tier, fuel, efficiency, credit, available, outputRoom, coolantRoom);
        int rated = HeavySteamTurbineCycle.ratedSteam(tier, fuel);
        int prepaidEU = credit / HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU;

        assertTrue(s.steam() >= 0);
        assertTrue(s.steam() <= rated);
        assertTrue(s.steam() <= available);
        assertTrue(s.steam() <= coolantRoom);
        assertTrue(s.output() >= 0);
        assertTrue(s.output() <= outputRoom);
        assertTrue(s.credit() >= 0);
        assertEquals(0, s.credit() % HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU);

        if (outputRoom == 0) {
            assertEquals(0, s.steam());
            assertEquals(0, s.output());
            assertEquals(prepaidEU * HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU, s.credit());
            assertFalse(s.fullFlow());
            return;
        }
        if (rated == 0) {
            assertEquals(0, s.steam());
            assertEquals(Math.min(outputRoom, prepaidEU), s.output());
            assertFalse(s.fullFlow());
            return;
        }
        int unitEnergy = s.efficiency() * (fuel.condenses() ? 1 : 2);
        int expectedTotalEU = prepaidEU
            + (int) ((long) s.steam() * unitEnergy / HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU);
        assertEquals(expectedTotalEU, s.output() + s.credit() / HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU);
        if (s.fullFlow()) {
            assertEquals(rated, s.steam());
            assertEquals(Math.min(efficiency, HeavySteamTurbineCycle.efficiencyLimit(tier, fuel)), s.efficiency());
        } else {
            assertTrue(s.efficiency() <= 100);
        }
    }

    @Property(tries = 200)
    void warmUpAndCoolDownStayWithinBounds(@ForAll @IntRange(min = 0, max = 350) int efficiency,
        @ForAll @IntRange(min = 100, max = 325) int limit, @ForAll boolean fullFlowSecond) {
        int warmed = HeavySteamTurbineCycle.warmUp(efficiency, limit, fullFlowSecond);
        if (efficiency < 100) {
            assertEquals(Math.min(100, efficiency + 2), warmed);
        } else if (fullFlowSecond && efficiency < limit) {
            assertEquals(efficiency + 1, warmed);
        } else {
            assertEquals(efficiency, warmed);
        }
        int cooled = HeavySteamTurbineCycle.coolDown(efficiency);
        assertTrue(cooled >= 0);
        assertTrue(cooled <= efficiency);
        assertEquals(Math.max(0, efficiency - 10), cooled);
    }

    @Property(tries = 200)
    void selectFuelAlwaysHonorsPrepaidOrdinaryAndPriority(@ForAll @IntRange(min = 1, max = 6) int tier,
        @ForAll @IntRange(min = 0, max = 5000) int prepaidOrdinary) {
        if (prepaidOrdinary > 0) {
            assertEquals(SteamFuel.STEAM, HeavySteamTurbineCycle.selectFuel(tier, prepaidOrdinary, f -> null));
            return;
        }
        SteamFuel picked = HeavySteamTurbineCycle
            .selectFuel(tier, 0, f -> HeavySteamTurbineCycle.settle(tier, f, 100, 0, 1_000_000, 1_000_000, 1_000_000));
        SteamFuel expected = null;
        for (SteamFuel candidate : SteamFuel.PRIORITY) {
            if (candidate.isAllowed(tier)) {
                expected = candidate;
                break;
            }
        }
        assertEquals(expected, picked);
    }

    @Property(tries = 200)
    void usableDynamoCapacityNeverNegativeOrOverLimit(@ForAll @LongRange(min = 0, max = 1_000_000) long voltage,
        @ForAll @LongRange(min = 0, max = 64) long amperes, @ForAll @LongRange(min = 0, max = 10_000_000) long capacity,
        @ForAll @LongRange(min = 0, max = 12_000_000) long stored) {
        long usable = HeavySteamTurbineCycle.usableDynamoCapacity(voltage, amperes, capacity, stored);
        assertTrue(usable >= 0);
        assertTrue(usable <= voltage * amperes);
        assertTrue(usable <= Math.max(0L, capacity - stored));
    }

    @Property(tries = 200)
    void reloadGuardProtectsWarmReloadUntilWorkOrExpiry(@ForAll @IntRange(min = 0, max = 325) int savedEfficiency,
        @ForAll @IntRange(min = 0, max = 180) int latePortTicks, @ForAll @IntRange(min = 0, max = 25) int fuelWaitTicks,
        @ForAll boolean disableEarly) {
        HeavySteamTurbineCycle.ReloadGuard guard = new HeavySteamTurbineCycle.ReloadGuard();
        guard.onLoad(savedEfficiency);
        if (savedEfficiency <= 0) {
            assertFalse(guard.isGuarding());
            assertFalse(guard.shouldSuppressStructureStop(true));
            assertFalse(guard.shouldFreezeCounters(false));
            assertFalse(guard.shouldRecheckStructure(false, true, 20));
            return;
        }
        assertTrue(guard.isGuarding());
        assertEquals(HeavySteamTurbineCycle.ReloadGuard.GRACE_TICKS, guard.remainingTicks());
        assertFalse(guard.shouldSuppressStructureStop(false));

        long tick = 1;
        int unformedBudget = Math.min(latePortTicks, HeavySteamTurbineCycle.ReloadGuard.GRACE_TICKS - 1);
        for (int i = 0; i < unformedBudget; i++, tick++) {
            assertTrue(guard.shouldSuppressStructureStop(true));
            assertTrue(guard.shouldFreezeCounters(false));
            assertEquals(
                tick > 1 && tick % HeavySteamTurbineCycle.TICKS_PER_SECOND == 0,
                guard.shouldRecheckStructure(false, true, tick));
            assertFalse(guard.shouldRecheckStructure(true, true, tick));
            guard.onTickEnd(true, false, false);
        }

        if (disableEarly) {
            guard.onTickEnd(false, false, false);
            assertFalse(guard.isGuarding());
            assertFalse(guard.shouldSuppressStructureStop(true));
            assertFalse(guard.shouldFreezeCounters(false));
            return;
        }

        int waitBudget = Math.min(fuelWaitTicks, guard.remainingTicks());
        for (int i = 0; i < waitBudget; i++, tick++) {
            assertTrue(guard.shouldFreezeCounters(false));
            guard.onTickEnd(true, false, false);
        }

        if (guard.isGuarding()) {
            // First fueled tick immediately ends reload protection so ordinary fuel starvation decays normally.
            assertFalse(guard.shouldFreezeCounters(true));
            guard.onTickEnd(true, true, false);
        }
        assertFalse(guard.isGuarding());
        assertEquals(0, guard.remainingTicks());
        assertFalse(guard.shouldSuppressStructureStop(true));
        assertFalse(guard.shouldFreezeCounters(false));
    }
}
