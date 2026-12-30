// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverPattern;

class ObserverEclipseFloorTest {

    private static final int SKILL = ObserverClock.ECLIPSE;

    @Test
    void theWholeStripFitsBetweenLiveEdgesAndDisappearsBeforeBothRings() {
        int first = ObserverClock.contact(SKILL, 0);
        assertEquals(1, ObserverEclipse.guide(first), 1e-8);
        for (int t = first; t <= ObserverClock.through(SKILL, 0); t++) {
            double outer = ObserverPattern.outer(t);
            for (int i = 0; i < 8; i++) {
                double a = ObserverEclipse.gap(i);
                assertEquals(Math.toRadians(45 * i + 22.5), a, 1e-8);
                double x = Math.sin(a), z = Math.cos(a);
                for (double r = outer - ObserverPattern.DEPTH; r <= outer; r += .5) {
                    for (int side = -1; side <= 1; side++) {
                        double w = side * .23;
                        assertFalse(ObserverPattern.contains(SKILL, t, x * r + z * w, z * r - x * w));
                    }
                }
            }
        }
        for (double t = ObserverClock.lock(SKILL, 1); t < ObserverClock.end(SKILL); t += .25)
            assertEquals(0, ObserverEclipse.guide(t), 1e-8);
    }

    @Test
    void eachRuptureCrossesItsFourRowsInOrderWithoutTouchingTheRestOfTheFloor() {
        for (int beat = 1; beat <= 2; beat++) {
            int hit = ObserverClock.contact(SKILL, beat);
            double inner = ObserverPattern.ringInner(SKILL, beat), outer = ObserverPattern.ringOuter(SKILL, beat);
            double previous = ObserverEclipse.wave(beat, 0);
            for (double age = 0; age <= 8; age += .125) {
                double r = ObserverEclipse.wave(beat, age);
                assertTrue(beat == 1 ? r <= previous : r >= previous);
                assertTrue(ObserverPattern.contains(SKILL, hit, 0, r - .38));
                assertTrue(ObserverPattern.contains(SKILL, hit, 0, r + .38));
                previous = r;
            }
            for (int row = 0; row < 4; row++) {
                double fraction = beat == 1 ? 3.5 - row : row + .5;
                assertEquals(inner + (outer - inner) * fraction / 4, ObserverEclipse.wave(beat, 1 + 2 * row), 1e-8);
            }
        }
    }
}
