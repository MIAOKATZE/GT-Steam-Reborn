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
            assertTrue(inside(hammer, dx, dz, 9, 5.99));
            assertFalse(inside(hammer, dx, dz, 9, 6.01));
            CombatGeometry beam = FoundryClock.sunder(17, 80, -23, dx, dz);
            assertTrue(inside(beam, dx, dz, -2.99, 6.99));
            assertTrue(inside(beam, dx, dz, 32.99, -6.99));
            assertFalse(inside(beam, dx, dz, -.01, -7.01));
            assertFalse(inside(beam, dx, dz, 33.01, 0));
            for (int step = 0; step <= 30; step++) {
                double moved = .6 * step;
                CombatGeometry lane = FoundryClock.shoulder(17, 80, -23, dx, dz, moved);
                CombatGeometry live = FoundryClock.shoulder(17 + moved * dx, 80, -23 + moved * dz, dx, dz, 0);
                assertTrue(inside(lane, dx, dz, 1.51, 4.99));
                assertFalse(inside(lane, dx, dz, 1.49, 0));
                assertFalse(inside(lane, dx, dz, moved + 4.51, 0));
                assertFalse(inside(live, dx, dz, moved + 1.49, 0));
                assertTrue(inside(live, dx, dz, moved + 1.51, -4.99));
                assertTrue(inside(live, dx, dz, moved + 4.49, 4.99));
                assertFalse(inside(live, dx, dz, moved + 3, 5.01));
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
    void eachVolleyHasOneLaunchAndFourSecondaryArcsStartAtTheMothersFootprint() {
        assertEquals(16, HiveClock.RELEASE);
        assertEquals(1, HiveClock.marks(HiveClock.SPORE, 0));
        assertEquals(4, HiveClock.marks(HiveClock.SPORE, 1));
        assertEquals(-1, HiveClock.contact(HiveClock.SPORE, 2));
        for (int angle = 0; angle < 360; angle += 5) {
            double dx = Math.sin(Math.toRadians(angle)), dz = Math.cos(Math.toRadians(angle));
            CombatGeometry main = HiveClock.spore(0, 17, 80, -23, dx, dz);
            assertEquals(HiveClock.MOUTH_FORWARD, Math.hypot(main.tx - 17, main.tz + 23), 1e-6);
            assertTrue(inside(main, dx, dz, 14, 5.49));
            assertFalse(inside(main, dx, dz, 14, 5.51));
            for (int slot = 1; slot <= 4; slot++) {
                int side = slot == 1 ? -1 : slot == 2 ? 1 : 0;
                int along = slot == 3 ? -1 : slot == 4 ? 1 : 0;
                CombatGeometry child = HiveClock.spore(slot, 17, 80, -23, dx, dz);
                assertEquals(main.x, child.tx, 1e-6);
                assertEquals(main.z, child.tz, 1e-6);
                assertTrue(inside(child, dx, dz, 14 + along * 11.99, side * 11.99));
                assertFalse(inside(child, dx, dz, 14 + along * 12.01, side * 12.01));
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
