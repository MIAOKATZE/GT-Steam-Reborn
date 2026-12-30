// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

class LocalLandformsTest {

    private static final long UNROTATED = 0x101010000000L;

    @Test
    void rotatedSitesHaveBoundedSlopesAndFadeBeforeAnyOwnershipBoundary() {
        Random random = new Random(20261001L);
        for (int kind = 0; kind < 3; kind++) {
            for (int trial = 0; trial < 32; trial++) {
                long seed = random.nextLong();
                LocalLandforms site = new LocalLandforms(-63, 81, kind, random.nextLong());
                int[] previousRow = new int[89];
                int peak = 0, steepest = 0;
                for (int dz = -44; dz <= 44; dz++) {
                    int west = 0;
                    for (int dx = -44; dx <= 44; dx++) {
                        int h = site.rise(seed, dx, dz);
                        if (dx * dx + dz * dz >= 44 * 44) assertEquals(0, h);
                        assertTrue(h >= (kind == 0 ? -7 : 0));
                        peak = Math.max(peak, h);
                        steepest = Math.max(steepest, Math.max(Math.abs(h - west), Math.abs(h - previousRow[dx + 44])));
                        west = previousRow[dx + 44] = h;
                    }
                }
                assertTrue(peak >= 10 && peak <= 33);
                assertTrue(steepest <= 8);
            }
        }
    }

    @Test
    void meadowHasALowFloorAndAnExitThroughTheRim() {
        LocalLandforms site = new LocalLandforms(72, -80, 0, UNROTATED);
        for (long seed = -8; seed <= 8; seed++) {
            assertTrue(site.rise(seed, 0, 0) <= -5);
            assertTrue(site.rise(seed, -26, 0) >= 8);
            for (int x = 0; x <= 44; x++) assertTrue(site.rise(seed, x, 0) <= 0);
        }
    }

    @Test
    void crestsStaySeparatedByTraversableSaddles() {
        LocalLandforms ribs = new LocalLandforms(-96, 60, 1, UNROTATED);
        LocalLandforms stacks = new LocalLandforms(65, -67, 2, UNROTATED);
        for (long seed = -8; seed <= 8; seed++) {
            int crests = 0;
            boolean high = false;
            for (int z = -44; z <= 44; z++) {
                boolean next = ribs.rise(seed, 0, z) > 6;
                if (next && !high) crests++;
                high = next;
            }
            assertEquals(3, crests);
            assertTrue(stacks.rise(seed, 0, 0) <= 10);
            assertTrue(stacks.rise(seed, -10, -6) >= 20);
            assertTrue(stacks.rise(seed, 12, -14) >= 16);
            assertTrue(stacks.rise(seed, -18, 14) >= 12);
            assertTrue(stacks.rise(seed, 9, 10) >= 18);
        }
    }
}
