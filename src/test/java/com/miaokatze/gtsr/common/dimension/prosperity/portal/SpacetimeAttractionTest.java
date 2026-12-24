// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.portal;

import static com.miaokatze.gtsr.common.dimension.prosperity.portal.SpacetimeAttraction.inApproach;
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
            assertTrue(inApproach(23.5, 3, 13, centreZ, false));
            for (int i = 0; i <= 100; i++) {
                double t = i / 100d;
                assertTrue(inApproach(23.5, 13 + 11 * t, 13 + (centreZ - 13) * t, centreZ, true));
            }
        }
    }
}
