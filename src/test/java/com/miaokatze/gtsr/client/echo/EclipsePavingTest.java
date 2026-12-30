// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverPattern;

class EclipsePavingTest {

    @Test
    void movingFloorFitsTheDamageMasksAndTheExistingProbeAndMeshBudgets() {
        int skill = ObserverClock.ECLIPSE;
        for (int pose = 0; pose < 16; pose++) {
            int[] count = new int[3];
            double aim = pose * Math.PI / 64;
            for (int x = -30; x <= 30; x++) for (int z = -30; z <= 30; z++) {
                double dx = x + (pose % 4 - 2) * .25, dz = z + (pose / 4 - 2) * .25;
                double r = Math.hypot(dx, dz);
                double angle = Math.IEEEremainder(Math.atan2(dx, dz) - aim, Math.PI / 4);
                for (int beat = 0; beat < 3; beat++) {
                    double at = EclipsePaving.arrival(beat, r, angle);
                    if (at < 0) continue;
                    count[beat]++;
                    int hit = ObserverClock.contact(skill, beat);
                    assertTrue(at >= hit && at + 13 < ObserverClock.end(skill));
                    int tick = beat == 0 ? (int) at : hit;
                    assertTrue(ObserverPattern.contains(skill, tick, r * Math.sin(angle), r * Math.cos(angle)));
                }
            }
            int probes = 0;
            for (int beat = 0; beat < 3; beat++) {
                probes += count[beat];
                assertTrue(probes <= 32 * ObserverClock.contact(skill, beat));
                assertTrue(count[beat] * 3 <= 6144);
            }
            assertTrue(count[0] > 1200 && count[1] > 480 && count[2] > 1150);
        }
    }
}
