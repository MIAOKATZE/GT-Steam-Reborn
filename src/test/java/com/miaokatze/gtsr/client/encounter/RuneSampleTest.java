// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

class RuneSampleTest {

    @Test
    void alternatingBodiesOverwriteTransformedCoordinatesAndColor() {
        double[] sample = new double[8];
        Arrays.fill(sample, Double.NaN);
        BossBodyRunes.sample(1, 0, 0, 0, false, sample);
        assertArrayEquals(new double[] { 0, 9.39, -2.33, .098, 1, .69, .13, .88 }, sample, 1e-10);
        // The renderer transforms xyz in place before reusing the same buffer for the hive.
        Arrays.fill(sample, 0, 3, Double.NaN);
        BossBodyRunes.sample(2, 0, 0, 0, false, sample);
        assertArrayEquals(new double[] { 1.45, 1.415, -.506, .0875, .805, .25, 1, .5 }, sample, 1e-10);
    }

    @Test
    void deathClustersCannotReuseAnEarlierVoxelsAlphaBeforeBirthOrAfterExpiry() {
        double[] sample = new double[8];
        for (boolean gold : new boolean[] { false, true }) {
            for (int i = 0; i < BoundedDeathVisual.count(10, 10); i++) {
                BoundedDeathVisual.sample(13L, i, 14, 10, 10, gold, sample);
                assertTrue(sample[3] > 0 && sample[4] > 0);
                BoundedDeathVisual.sample(13L, i, -1, 10, 10, gold, sample);
                assertArrayEquals(new double[5], Arrays.copyOf(sample, 5));
                BoundedDeathVisual.sample(13L, i, 14, 10, 10, gold, sample);
                BoundedDeathVisual.sample(13L, i, BoundedDeathVisual.duration(gold), 10, 10, gold, sample);
                assertArrayEquals(new double[5], Arrays.copyOf(sample, 5));
            }
        }
    }
}
