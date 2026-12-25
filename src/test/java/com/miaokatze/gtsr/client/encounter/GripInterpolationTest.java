// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;

class GripInterpolationTest {

    @Test
    void bothLiftsFollowOnlyTheMovingSamplesIncludingClippedCeilings() {
        for (boolean second : new boolean[] { false, true }) {
            for (double clearance : new double[] { 0, .25, 2.1, 4.2, 6 }) {
                double floor = 148 + 1.6200000047683716, previous = floor;
                for (int age = 1; age <= RoyalGravity.HOLD; age++) {
                    double y = floor + Math.min(clearance, RoyalGravity.lift(age, second));
                    assertEquals(previous != y, GripInterpolation.step(0, y - previous, 0, age == RoyalGravity.HOLD));
                    previous = y;
                }
                assertEquals(floor, previous);
            }
        }
    }

    @Test
    void aLandingCanOnlyFinishOneBoundedDownwardStep() {
        assertTrue(GripInterpolation.step(0, -1.125, 0, true));
        assertFalse(GripInterpolation.step(0, -1.126, 0, true));
        assertFalse(GripInterpolation.step(0, .2, 0, true));
        assertFalse(GripInterpolation.step(0, -3.6, 0, true));
    }

    @Test
    void rejectLateralCorrectionsTransfersAndFloatingPointNoise() {
        assertTrue(GripInterpolation.step(0, .912, 0, false));
        assertFalse(GripInterpolation.step(0, .913, 0, false));
        assertFalse(GripInterpolation.step(.01, .2, 0, false));
        assertFalse(GripInterpolation.step(0, -.7, 1, true));
        assertFalse(GripInterpolation.step(0, 1e-8, 0, false));
        assertFalse(GripInterpolation.step(0, Double.NaN, 0, false));
        assertFalse(GripInterpolation.step(0, Double.NEGATIVE_INFINITY, 0, false));
    }
}
