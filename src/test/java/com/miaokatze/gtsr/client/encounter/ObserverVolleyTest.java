// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
            for (int i = 0; i < ObserverPattern.COLUMNS; i++) {
                Vector3d port = ObserverMotion.socket(i, 36, new Vector3d());
                port.z = forward;
                for (int q = -28; q <= 0; q++) {
                    ObserverFields.axes(port, ObserverPattern.column(0, i), q / 4.0, shaft, wing, spine);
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
    void everyShardLeavesItsOwnMirrorAndStopsOnTheLockedRow() {
        int skill = ObserverClock.VOLLEY;
        assertEquals(9, ObserverMotion.PORTS.length);
        assertEquals(ObserverPattern.COLUMNS, ObserverMotion.PORTS.length);
        Vector3d port = new Vector3d(), tip = new Vector3d();
        for (int k = 0; k < ObserverClock.count(skill, 4); k++) {
            int hit = ObserverClock.contact(skill, k);
            for (int i = 0; i < ObserverPattern.COLUMNS; i++) {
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

    @Test
    void joiningDuringAnAttackUsesTheCurrentPassAndItsOwnDeadlines() {
        for (int skill : new int[] { 1, 6, 8, 10 }) {
            int n = ObserverClock.count(skill, 4);
            for (int beat = 0; beat < n; beat++) {
                int first = beat == 0 ? 0 : ObserverClock.through(skill, beat - 1) + 1;
                int last = ObserverClock.through(skill, beat);
                for (double t = first; t < last + 1; t += .25) assertEquals(beat, ObserverFields.frameBeat(skill, t));
                assertTrue(ObserverClock.lock(skill, beat) <= first);
            }
        }
        for (int t = 80; t <= 96; t++) assertEquals(90, ObserverPattern.sweep(t), 1e-7);
        for (int t = 0; t <= 30; t++) assertEquals(ObserverPattern.sweep(50 + t), -ObserverPattern.sweep(96 + t), 1e-7);
    }

    @Test
    void eclipseHasAFullSweepAndRaisesTheShuttersBeforeBothSlamRings() {
        int skill = ObserverClock.ECLIPSE;
        int start = ObserverClock.contact(skill, 0), lock = ObserverClock.lock(skill, 1);
        assertEquals(32, ObserverEclipse.radius(start), 1e-7);
        for (int t = start; t <= lock; t++) {
            assertEquals(1.5, ObserverMotion.bladeHeight(t), 1e-7);
            assertTrue(ObserverPattern.contains(skill, t, 0, ObserverMotion.bladeRadius(t)));
            assertTrue(ObserverEclipse.radius(t) >= ObserverEclipse.radius(t + 1) || t == lock);
        }
        for (int beat = 1; beat <= 2; beat++) {
            int finish = ObserverClock.contact(skill, beat);
            for (int t = ObserverClock.lock(skill, beat) + 1; t < finish; t++) {
                assertTrue(ObserverMotion.bladeHeight(t) > 1.5);
                assertFalse(ObserverPattern.contains(skill, t, 0, ObserverMotion.bladeRadius(t)));
            }
            assertTrue(ObserverMotion.bladeHeight(finish - 7) > 9);
            assertEquals(1.5, ObserverMotion.bladeHeight(finish), 1e-7);
            assertEquals(ObserverPattern.ringOuter(skill, beat) - .6, ObserverMotion.bladeRadius(finish), 1e-7);
            assertTrue(ObserverPattern.contains(skill, finish, 0, ObserverMotion.bladeRadius(finish)));
        }
        assertEquals(10, ObserverEclipse.radius(ObserverClock.end(skill)), 1e-7);
    }
}
