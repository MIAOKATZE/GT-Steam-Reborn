// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

class DeepValleyTest {

    private static final int CELL = 320;

    @Test
    void cliffsBlendBeforeOwnershipEdgesAndLeaveReachableBuildingSites() {
        Random random = new Random(20261001L);
        for (int trial = 0; trial < 16; trial++) {
            int ox = (random.nextInt(1000) - 500) * CELL;
            int oz = (random.nextInt(1000) - 500) * CELL;
            DeepValley valley = new DeepValley(random.nextLong(), ox, oz);
            int[] height = new int[CELL * CELL];
            int[] land = new int[height.length];
            int low = 64, high = 64, floor = 0;
            for (int j = 0; j < CELL; j++) {
                for (int i = 0; i < CELL; i++) {
                    int p = i + j * CELL;
                    int h = height[p] = valley.shape(ox + i, oz + j, 64);
                    low = Math.min(low, h);
                    high = Math.max(high, h);
                    if (i < 12 || i >= CELL - 12 || j < 12 || j >= CELL - 12) assertEquals(64, h);
                    if (!valley.onFloor(ox + i, oz + j)) continue;
                    land[p] = 1;
                    floor++;
                    assertTrue(h >= 40 && h <= 47);
                    if (land[p - 1] != 0) assertTrue(Math.abs(h - height[p - 1]) <= 1);
                    if (land[p - CELL] != 0) assertTrue(Math.abs(h - height[p - CELL]) <= 1);
                }
            }
            assertTrue(high - low >= 30 && floor >= 2600);
            assertTrue(buildingSites(land) >= 2);
            assertEquals(floor, accessibleFloor(height, land));
        }
    }

    private static int buildingSites(int[] land) {
        int sites = 0;
        for (int x = 0; x < CELL; x += 16) {
            for (int z = 0; z < CELL; z += 16) {
                int clear = 0;
                for (int i = 3; i <= 12; i++) {
                    for (int j = 3; j <= 12; j++) clear += land[x + i + (z + j) * CELL];
                }
                if (clear == 100) sites++;
            }
        }
        return sites;
    }

    // Four-neighbour flood from an untouched corner. Every step must be walkable with one jump.
    private static int accessibleFloor(int[] height, int[] land) {
        int[] queue = new int[land.length];
        int[] offsets = { -1, 1, -CELL, CELL };
        int count = 1, floor = 0;
        land[0] = -1;
        for (int i = 0; i < count; i++) {
            int p = queue[i];
            for (int d : offsets) {
                int q = p + d;
                if (q < 0 || q >= land.length || land[q] < 0 || Math.abs(p % CELL - q % CELL) > 1) continue;
                if (Math.abs(height[p] - height[q]) > 1) continue;
                floor += land[q];
                land[q] = -1;
                queue[count++] = q;
            }
        }
        return floor;
    }
}
