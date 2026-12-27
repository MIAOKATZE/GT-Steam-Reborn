// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
            assertTrue(inside(hammer, dx, dz, 9, 3.59));
            assertFalse(inside(hammer, dx, dz, 9, 3.61));
            CombatGeometry beam = FoundryClock.sunder(17, 80, -23, dx, dz);
            assertTrue(inside(beam, dx, dz, -2.99, 4.49));
            assertTrue(inside(beam, dx, dz, 26.99, -4.49));
            assertFalse(inside(beam, dx, dz, -.01, -4.51));
            assertFalse(inside(beam, dx, dz, 27.01, 0));
            for (int step = 0; step <= 30; step++) {
                double moved = .6 * step;
                CombatGeometry lane = FoundryClock.shoulder(17, 80, -23, dx, dz, moved);
                CombatGeometry live = FoundryClock.shoulder(17 + moved * dx, 80, -23 + moved * dz, dx, dz, 0);
                assertTrue(inside(lane, dx, dz, 1.51, 3.49));
                assertFalse(inside(lane, dx, dz, 1.49, 0));
                assertFalse(inside(lane, dx, dz, moved + 4.51, 0));
                assertFalse(inside(live, dx, dz, moved + 1.49, 0));
                assertTrue(inside(live, dx, dz, moved + 1.51, -3.49));
                assertTrue(inside(live, dx, dz, moved + 4.49, 3.49));
                assertFalse(inside(live, dx, dz, moved + 3, 3.51));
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
    void eachVolleyHasOneLaunchAndBothSecondaryArcsStartAtTheMothersFootprint() {
        assertEquals(16, HiveClock.RELEASE);
        assertEquals(1, HiveClock.marks(HiveClock.SPORE, 0));
        assertEquals(2, HiveClock.marks(HiveClock.SPORE, 1));
        assertEquals(-1, HiveClock.contact(HiveClock.SPORE, 2));
        for (int angle = 0; angle < 360; angle += 5) {
            double dx = Math.sin(Math.toRadians(angle)), dz = Math.cos(Math.toRadians(angle));
            CombatGeometry main = HiveClock.sac(0, 17, 80, -23, dx, dz);
            assertEquals(HiveClock.MOUTH_FORWARD, Math.hypot(main.tx - 17, main.tz + 23), 1e-6);
            assertTrue(inside(main, dx, dz, 14, 3.99));
            assertFalse(inside(main, dx, dz, 14, 4.01));
            for (int side : new int[] { -1, 1 }) {
                CombatGeometry child = HiveClock.sac(side, 17, 80, -23, dx, dz);
                assertEquals(main.x, child.tx, 1e-6);
                assertEquals(main.z, child.tz, 1e-6);
                assertTrue(inside(child, dx, dz, 14, side * 9.99));
                assertFalse(inside(child, dx, dz, 14, side * 10.01));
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
