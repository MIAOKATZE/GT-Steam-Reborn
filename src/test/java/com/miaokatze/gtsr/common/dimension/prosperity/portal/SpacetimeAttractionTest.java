// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.portal;

import static com.miaokatze.gtsr.common.dimension.prosperity.portal.SpacetimeAttraction.inApproach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SpacetimeAttractionTest {

    @Test
    void bothStructuresLeaveControllerAndRearApproachClear() {
        for (double centreZ : new double[] { 1.5, 4.5 }) {
            assertFalse(inApproach(23.5, 2.5, 8.5, centreZ, false));
            assertFalse(inApproach(23.5, 24.5, centreZ - 1, centreZ, false));
            assertFalse(inApproach(28, 3, 13, centreZ, false));
            // The high inward leg is for players already lifted from the front.
            assertFalse(inApproach(23.5, 24, centreZ, centreZ, false));
            assertFalse(inApproach(23.5, 24, 8.5, centreZ, false));
            assertFalse(inApproach(23.5, 24, centreZ - 1, centreZ, true));
            assertFalse(inApproach(27.51, 20, 10, centreZ, true));
            assertTrue(inApproach(23.5, 3, 13, centreZ, false));
            for (int i = 0; i <= 100; i++) {
                double t = i / 100d;
                assertTrue(inApproach(23.5, 13 + 11 * t, 13 + (centreZ - 13) * t, centreZ, true));
            }
        }
    }

    @Test
    void releaseOnlyRefundsTheLiftOnTheImmediateDescent() {
        var drop = new SpacetimeAttraction.Descent(9, 120, 86, 19.5);
        assertEquals(0f, drop.remaining(17));
        assertEquals(4f, drop.remaining(23.5f));
        assertTrue(drop.follows(9, 121, 86.42));
        assertTrue(drop.follows(9, 142, 70));
        assertFalse(drop.follows(10, 143, 68));
        assertFalse(drop.follows(9, 180, 67));
        assertFalse(drop.follows(9, 145, 80));
    }
}
