// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;

class GripInterpolationTest {

    @Test
    void aPredictionMayNotReleaseEitherGravityGripBeforeTheActualLandingSignal() {
        for (int end : new int[] { RoyalGravity.contact(1), RoyalGravity.RELEASE }) {
            for (int t = 0; t < end + 20; ++t) {
                assertEquals(Math.min(t, end - 1), GravityView.progress(t, end, -1));
                assertEquals(end, GravityView.progress(t, end, 0));
            }
            assertEquals(end + 20, GravityView.progress(end + 20, end, -1));
        }
    }

    @Test
    void theActualLandingStartsAFullRecoveryDespiteClockSkew() {
        for (int local : new int[] { 79, 85, 88, 93, 103 }) {
            float last = 180;
            for (int elapsed = 0; elapsed <= 17; ++elapsed) {
                int now = GravityView.progress(local + elapsed, RoyalGravity.contact(1), elapsed);
                float turn = BattlePulse.inversion(now - RoyalGravity.FIRST);
                if (elapsed <= 3) assertEquals(180F, turn);
                else assertTrue(turn < last);
                last = turn;
            }
            assertEquals(0F, last);
        }
    }

    @Test
    void theLiftFollowsOnlyMovingSamplesIncludingClippedCeilings() {
        for (double clearance : new double[] { 0, .25, 2.1, 4.2, 6, 7.5, 18 }) {
            double floor = 148 + 1.6200000047683716, previous = floor;
            for (int age = 1; age <= RoyalGravity.HOLD; age++) {
                double y = floor + Math.min(clearance, RoyalGravity.lift(age));
                assertEquals(
                    previous != y,
                    GripInterpolation.step(0, y - previous, 0, age == RoyalGravity.HOLD, false));
                previous = y;
            }
            assertEquals(floor, previous);
        }
    }

    @Test
    void theFarthestCaptiveFitsTheHorizontalSweepAndTheCollapsingCore() {
        double x = 7, y = .9;
        for (int t = 127; t <= 220; t++) {
            double next = 7 * (1 - .84 * RoyalGravity.gather(t));
            double height = RoyalGravity.verdictHeight(t, .9);
            assertEquals(x != next || y != height, GripInterpolation.step(next - x, height - y, 0, t == 220, true));
            if (t >= 166 && t <= 196) assertEquals(12, height);
            if (t == 216) assertEquals(5.66, height, 1e-7);
            x = next;
            y = height;
        }
        assertEquals(.9, y);
        assertFalse(GripInterpolation.step(.2, .1, .2, false, true));
    }

    @Test
    void aLandingCanOnlyFinishOneBoundedDownwardStep() {
        assertTrue(GripInterpolation.step(0, -1.7578125, 0, true, false));
        assertFalse(GripInterpolation.step(0, -1.758, 0, true, false));
        assertFalse(GripInterpolation.step(0, .2, 0, true, false));
        assertFalse(GripInterpolation.step(0, -3.6, 0, true, false));
    }

    @Test
    void rejectLateralCorrectionsTransfersAndFloatingPointNoise() {
        assertTrue(GripInterpolation.step(0, 1.11, 0, false, false));
        assertFalse(GripInterpolation.step(0, 1.111, 0, false, false));
        assertFalse(GripInterpolation.step(.01, .2, 0, false, false));
        assertFalse(GripInterpolation.step(0, -.7, 1, true, false));
        assertFalse(GripInterpolation.step(0, 1e-8, 0, false, false));
        assertFalse(GripInterpolation.step(0, Double.NaN, 0, false, false));
        assertFalse(GripInterpolation.step(0, Double.NEGATIVE_INFINITY, 0, false, false));
    }
}
