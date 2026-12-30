// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class IndustrialFootprintTest {

    @Test
    void lockedFootprintsRotateWithoutWideningOrFollowingTheTarget() {
        for (int angle = 0; angle < 360; angle += 5) {
            double dx = Math.sin(Math.toRadians(angle)), dz = Math.cos(Math.toRadians(angle));
            CombatGeometry hammer = FoundryClock.hammer(17, 80, -23, dx, dz);
            assertTrue(inside(hammer, dx, dz, 9, 7.99));
            assertFalse(inside(hammer, dx, dz, 9, 8.01));
            CombatGeometry beam = FoundryClock.sunder(17, 80, -23, dx, dz);
            assertTrue(inside(beam, dx, dz, -2.99, 8.99));
            assertTrue(inside(beam, dx, dz, 34.99, -8.99));
            assertFalse(inside(beam, dx, dz, -.01, -9.01));
            assertFalse(inside(beam, dx, dz, 35.01, 0));
            for (int step = 0; step <= 30; step++) {
                double moved = .6 * step;
                CombatGeometry lane = FoundryClock.shoulder(17, 80, -23, dx, dz, moved);
                CombatGeometry live = FoundryClock.shoulder(17 + moved * dx, 80, -23 + moved * dz, dx, dz, 0);
                assertTrue(inside(lane, dx, dz, 1.51, 5.99));
                assertFalse(inside(lane, dx, dz, 1.49, 0));
                assertFalse(inside(lane, dx, dz, moved + 4.51, 0));
                assertFalse(inside(live, dx, dz, moved + 1.49, 0));
                assertTrue(inside(live, dx, dz, moved + 1.51, -5.99));
                assertTrue(inside(live, dx, dz, moved + 4.49, 5.99));
                assertFalse(inside(live, dx, dz, moved + 3, 6.01));
            }
        }
    }

    private static boolean inside(CombatGeometry g, double dx, double dz, double ahead, double side) {
        return g.contains(17 + ahead * dx + side * dz, 80, -23 + ahead * dz - side * dx);
    }

    @Test
    void exposureStampSurvivesLateJoinsWorldClockWrapAndSmallSkew() {
        for (long start : new long[] { 0, 117, Integer.MAX_VALUE - 7L, (1L << 32) - 9, Long.MAX_VALUE - 2 }) {
            int stamp = EchoIndustrialCombat.stamp(start);
            assertTrue(stamp < 0);
            for (int age = -3; age <= 61; age++) assertEquals(
                Math.max(0, 55 - Math.max(0, age)),
                EchoIndustrialCombat.remaining(stamp, start + age, 55));
            assertEquals(0, EchoIndustrialCombat.remaining(0, start, 55));
            assertEquals(0, EchoIndustrialCombat.remaining(13, start, 55));
        }
    }

    @Test
    void eachVolleyHasOneLaunchAndSixSecondaryArcsStartAtTheMothersFootprint() {
        assertEquals(16, HiveClock.RELEASE);
        assertEquals(1, HiveClock.marks(HiveClock.SPORE, 0));
        assertEquals(6, HiveClock.marks(HiveClock.SPORE, 1));
        assertEquals(-1, HiveClock.contact(HiveClock.SPORE, 2));
        for (int angle = 0; angle < 360; angle += 5) {
            double dx = Math.sin(Math.toRadians(angle)), dz = Math.cos(Math.toRadians(angle));
            CombatGeometry main = HiveClock.spore(0, 17, 80, -23, dx, dz);
            assertEquals(HiveClock.MOUTH_FORWARD, Math.hypot(main.tx - 17, main.tz + 23), 1e-6);
            assertTrue(inside(main, dx, dz, 14, 6.49));
            assertFalse(inside(main, dx, dz, 14, 6.51));
            for (int slot = 1; slot <= 6; slot++) {
                double side = slot == 1 ? -9 : slot == 2 ? 9 : (slot & 1) == 1 ? -4.5 : 4.5;
                double along = slot <= 2 ? 0 : (slot <= 4 ? -1 : 1) * Math.sqrt(81 - 4.5 * 4.5);
                CombatGeometry child = HiveClock.spore(slot, 17, 80, -23, dx, dz);
                assertEquals(main.x, child.tx, 1e-6);
                assertEquals(main.z, child.tz, 1e-6);
                assertTrue(inside(child, dx, dz, 14 + along, side + 4.74));
                assertFalse(inside(child, dx, dz, 14 + along, side + 4.76));
                assertFalse(inside(child, dx, dz, 14, 0));
            }
        }
        assertEquals(0, HiveClock.flight(0, 16));
        assertEquals(1, HiveClock.flight(0, 40));
        assertEquals(0, HiveClock.flight(1, 40));
        assertEquals(1, HiveClock.flight(1, 72));
        assertEquals(HiveClock.MOUTH_Y, HiveClock.height(0, 0));
        assertEquals(.42, HiveClock.height(1, 1));
        assertTrue(HiveClock.height(0, .5) > HiveClock.height(1, .5));
    }
}
