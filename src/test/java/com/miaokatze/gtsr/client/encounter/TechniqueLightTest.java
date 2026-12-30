// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TechniqueLightTest {

    private static int alpha(int style, double u, double y) {
        return TechniqueLight.sample(style, u, y) >>> 24;
    }

    @Test
    void noLobeCanLeakIntoTheNextRowAtLinearFilterBoundaries() {
        for (int i = 0; i < TechniqueLight.STYLES; i++) {
            int max = 0;
            for (int x = 0; x < TechniqueLight.WIDTH; x++) {
                double u = x / (double) (TechniqueLight.WIDTH - 1);
                for (int j = 0; j < TechniqueLight.ROWS / 2; j++) {
                    double v = (j + .5) / 29;
                    int a = alpha(i, u, v);
                    assertEquals(a, alpha(i, u, -v));
                    if (j >= 28) assertEquals(0, a);
                    if (j == 0) max = Math.max(max, a);
                }
            }
            assertTrue(max > 220);
        }
    }

    @Test
    void tailIsDarkAndLensReflectionHasTwoDifferentEdges() {
        for (int i : new int[] { TechniqueLight.PRISM, TechniqueLight.ARC, TechniqueLight.SPARK }) {
            assertTrue(alpha(i, .03, 0) > alpha(i, .8, 0));
            for (int j = -29; j <= 29; j++) assertEquals(0, alpha(i, 1, j / 29.));
        }
        int style = TechniqueLight.PRISM;
        assertTrue(TechniqueLight.sample(style, .5, -.3) != TechniqueLight.sample(style, .5, .3));
        for (int i : new int[] { TechniqueLight.RAY, TechniqueLight.EDGE, TechniqueLight.HEAT }) {
            for (int j = 0; j < 29; j++) assertTrue(alpha(i, .5, j / 29.) >= alpha(i, .5, (1 + j) / 29.));
        }
    }

    @Test
    void sporeHasNoCornerOrPreferredDirection() {
        for (int i = 0; i <= 100; ++i) {
            double r = i / 100.;
            assertEquals(alpha(TechniqueLight.SPORE, .5, r), alpha(TechniqueLight.SPORE, .5 + r / 2, 0), 1);
            assertEquals(0, alpha(TechniqueLight.SPORE, 0, r));
            assertEquals(0, alpha(TechniqueLight.FLARE, 1, r));
        }
    }
}
