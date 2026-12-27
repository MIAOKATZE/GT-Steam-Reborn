// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverPattern;

class ObserverVolleyTest {

    @Test
    void shardsStaySolidAndLandOnTheLongAxisOfEachSlit() {
        Vector3d shaft = new Vector3d(), wing = new Vector3d(), spine = new Vector3d();
        for (int forward = -26; forward <= 26; forward += 2) {
            for (int side = -2; side <= 2; side++) {
                Vector3d port = ObserverMotion.socket(side + 2, 36, new Vector3d());
                port.z = forward;
                for (int q = -28; q <= 0; q++) {
                    ObserverFields.axes(port, 6 * side, q / 4.0, shaft, wing, spine);
                    assertEquals(1, shaft.length(), 1e-7);
                    assertEquals(1, wing.length(), 1e-7);
                    assertEquals(1, spine.length(), 1e-7);
                    assertEquals(0, wing.dot(shaft), 1e-7);
                    assertEquals(0, spine.dot(shaft), 1e-7);
                    assertEquals(0, spine.dot(wing), 1e-7);
                }
                assertEquals(1, Math.abs(shaft.z), 1e-7);
                assertEquals(1, Math.abs(wing.x), 1e-7);
            }
        }
    }

    @Test
    void filmDevelopsOnContactAndPressureReboundsBeforeItsCause() {
        double previous = 0;
        for (int t = 0; t <= ObserverClock.contact(ObserverClock.NEGATIVE, 0); t++) {
            double offset = ObserverNegative.separation(t);
            assertTrue(offset >= previous && offset <= 1);
            previous = offset;
        }
        assertEquals(1, previous);
        assertEquals(1.47, CausalInjury.pressureRadius(0), 1e-7);
        assertEquals(.81, CausalInjury.pressureRadius(4), 1e-7);
        assertEquals(2.51, CausalInjury.pressureRadius(ObserverClock.AFTER), 1e-7);
    }

    @Test
    void fireRisesFromTheWoundAndVanishesBeforeTheCauseArrives() {
        double previous = 0;
        for (int i = 0; i <= 2 * (ObserverClock.AFTER + 4); i++) {
            double t = i * .5;
            double heat = CausalInjury.ignition(t);
            assertTrue(heat >= 0 && heat <= 1);
            if (t <= 2.5) assertTrue(heat >= previous);
            if (t >= 2.5 && t <= 5) assertEquals(1, heat);
            if (t >= 5) assertTrue(heat <= previous);
            if (t >= ObserverClock.AFTER) assertEquals(0, heat);
            previous = heat;
        }
    }

    @Test
    void allFifteenTipsLeaveTheirMirrorsAndStopOnTheLockedRow() {
        int skill = ObserverClock.VOLLEY;
        Vector3d port = new Vector3d(), tip = new Vector3d();
        for (int k = 0; k < ObserverClock.count(skill, 4); k++) {
            int hit = ObserverClock.contact(skill, k);
            for (int i = 0; i < 5; i++) {
                double x = ObserverPattern.column(k, i);
                ObserverMotion.socket(i, hit - 12, port)
                    .add(0, 0, -14);
                ObserverFields.tip(port, x, ObserverFields.travel(-12), tip);
                assertEquals(0, tip.distance(port), 1e-8);
                double height = tip.y;
                for (int frame = -47; frame <= 0; frame++) {
                    ObserverFields.tip(port, x, ObserverFields.travel(frame * .25), tip);
                    assertTrue(tip.y < height);
                    height = tip.y;
                }
                assertEquals(x, tip.x, 1e-8);
                assertEquals(0, tip.z, 1e-8);
                assertTrue(tip.y > 0 && tip.y < .2);
                assertTrue(ObserverPattern.contains(skill, hit, tip.x, tip.z));
                assertFalse(ObserverPattern.contains(skill, hit - 1, tip.x, tip.z));
                assertFalse(ObserverPattern.contains(skill, hit + 1, tip.x, tip.z));
                assertEquals(1, ObserverFields.travel(4), 1e-8);
            }
        }
    }
}
