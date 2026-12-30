// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;

class ProsperityLandformTest {

    @Test
    void waterGridsKeepFloorDivisionAndOneLruBudgetAcrossSeeds() {
        ProsperityTerrainProfile.RegionCache<long[]> cache = new ProsperityTerrainProfile.RegionCache<>(
            256,
            2,
            (seed, x, z) -> new long[] { seed, x, z });
        long[] west = cache.at(-9, -1, -257);
        assertArrayEquals(new long[] { -9, -256, -512 }, west);
        long[] otherSeed = cache.at(1, -1, -257);
        assertNotSame(west, otherSeed);
        assertSame(west, cache.at(-9, -256, -512));
        assertArrayEquals(new long[] { -9, 0, 256 }, cache.at(-9, 0, 511));
        assertSame(west, cache.at(-9, -255, -511));
        assertNotSame(otherSeed, cache.at(1, -1, -257));
    }

    @Test
    void sparseSettlementMatchesSnapshotPassesIncludingCornersAndLakeWalls() {
        Random random = new Random(20261001L);
        for (int trial = 0; trial < 120; trial++) {
            int side = 2 + random.nextInt(16);
            int[] floor = new int[side * side];
            int[] top = new int[floor.length];
            int[] fixed = trial % 2 == 0 ? null : new int[floor.length];
            for (int i = 0; i < floor.length; i++) {
                floor[i] = 45 + random.nextInt(28);
                int dry = fixed == null ? Integer.MIN_VALUE : -1;
                top[i] = random.nextInt(10) < trial % 10 ? 51 + random.nextInt(30) : dry;
                if (fixed != null) fixed[i] = random.nextInt(8) == 0 ? ProsperityTerrainProfile.SEA_LEVEL - 1 : dry;
            }
            int[] expected = top.clone();
            for (int pass = 0; pass < 96; pass++) {
                int[] prior = expected.clone();
                for (int i = 0; i < prior.length; i++) {
                    if (prior[i] < 0) continue;
                    for (int dz = -1; dz <= 1; dz++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int x = i % side + dx;
                            int z = i / side + dz;
                            if (x < 0 || z < 0 || x >= side || z >= side || (dx == 0 && dz == 0)) continue;
                            int j = x + z * side;
                            int wall = prior[j] > floor[j] ? prior[j] : floor[j];
                            if (fixed != null && fixed[j] >= 0) wall = Math.max(wall, fixed[j]);
                            expected[i] = Math.min(expected[i], wall);
                        }
                    }
                }
                if (Arrays.equals(expected, prior)) break;
            }
            ProsperityTerrainProfile.settleWater(side, floor, top, fixed);
            assertArrayEquals(expected, top, "trial " + trial);
        }
    }

    @Test
    void densePoolsPropagateOnlyNinetySixStepsAcrossDiagonalConnections() {
        int side = 128;
        int[] floor = new int[side * side];
        int[] top = new int[floor.length];
        Arrays.fill(floor, 59);
        Arrays.fill(top, 66);
        top[0] = -1;
        ProsperityTerrainProfile.settleWater(side, floor, top, null);
        assertEquals(-1, top[0]);
        assertEquals(59, top[96 * side + 96]);
        assertEquals(66, top[97 * side + 97]);
    }

    @Test
    void archesKeepStoneAboveTheOpeningAndClearEveryCellEdge() {
        Random rng = new Random(20261001L);
        for (int trial = 0; trial < 24; trial++) {
            int gx = rng.nextInt(1000) - 500, gz = rng.nextInt(1000) - 500;
            WindArch arch = new WindArch(rng.nextLong(), gx, gz);
            int[] roof = new int[160 * 160], gap = new int[roof.length];
            int open = 0, highest = 0, first = -1;
            for (int i = 0; i < 160; i++) {
                for (int j = 0; j < 160; j++) {
                    int x = gx * 160 + i, z = gz * 160 + j;
                    int p = i + j * 160;
                    roof[p] = arch.rise(x, z);
                    if (i < 16 || j < 16 || i >= 144 || j >= 144) assertEquals(0, roof[p]);
                    gap[p] = arch.opening(x, z, roof[p]);
                    if (gap[p] == 0) continue;
                    assertTrue(gap[p] >= 2 && gap[p] + 5 <= roof[p]);
                    highest = Math.max(highest, gap[p]);
                    first = p;
                    open++;
                }
            }
            assertTrue(open >= 80 && highest >= 10);
            assertConnectedSpan(roof, gap, first, open);
        }
    }

    // Each roof column is one solid interval (gap, roof]. Face contact requires an overlapping Y.
    private static void assertConnectedSpan(int[] roof, int[] gap, int first, int open) {
        int[] step = { -1, 1, -160, 160 };
        int[] queue = new int[open];
        boolean[] seen = new boolean[roof.length];
        boolean[] shoulder = new boolean[4];
        int count = 1;
        queue[0] = first;
        seen[first] = true;
        for (int i = 0; i < count; i++) {
            int p = queue[i];
            for (int d = 0; d < step.length; d++) {
                int q = p + step[d];
                if (seen[q] || Math.max(gap[p], gap[q]) >= Math.min(roof[p], roof[q])) continue;
                if (gap[q] == 0) shoulder[d] = true;
                else {
                    seen[q] = true;
                    queue[count++] = q;
                }
            }
        }
        assertEquals(open, count, "Detached stone at arch mouth");
        assertTrue(shoulder[0] && shoulder[1] || shoulder[2] && shoulder[3], "Arch must meet both shoulders");
    }

    @Test
    void headlandsLeaveTheBeachAndRiverMouthClear() {
        double edge = GTSRVoronoiRiverField.SANZU_BIOME_SHORE_MAX;
        double highest = 0D;
        for (int i = -512; i <= 512; i++) {
            assertEquals(0D, TerrainVariants.headland(22L, i, i, edge, 0D));
            assertEquals(0D, TerrainVariants.headland(22L, i, i, edge + .03D, 1D));
            assertEquals(0D, TerrainVariants.headland(22L, i, i, 1D, 0D));
            highest = Math.max(highest, TerrainVariants.headland(22L, i, i, edge + .03D, 0D));
        }
        assertTrue(highest >= 12D);
    }

    @Test
    void traceOfMarshDoesNotCutOffAnEntireRidge() {
        double[] forest = { 0D, 1D, 0D, 0D };
        double[] edge = { 0D, .9999D, 0D, .0001D };
        for (int x = -600; x < 600; x++) {
            double h = TerrainVariants.landform(12L, x, 47, forest, 0D, 1D, 1);
            assertEquals(h, TerrainVariants.landform(12L, x, 47, edge, 0D, 0D, 1), .01D);
        }
    }

    @Test
    void shoreStepsKeepAllNeighbouringClearancePredicates() {
        int sea = ProsperityTerrainProfile.SEA_LEVEL;
        int beach = sea + GTSRVoronoiRiverField.SANZU_DRY_BEACH_RISE;
        int slope = beach + GTSRVoronoiRiverField.SANZU_SHORE_SLOPE_HALO;
        int[] tiers = { sea, beach, GTSRVoronoiRiverField.SANZU_ISLAND_PLANE_TOP_Y, slope };
        int raised = 0;
        for (int x = 0; x <= 180; x++) {
            double lake = x * .001D;
            for (int h = sea - 4; h <= slope + 4; h++) {
                int y = TerrainVariants.shoreHeight(17L, x, -3 * x, h, lake);
                assertTrue(y >= h && y <= h + 2);
                for (int tier : tiers) assertEquals(h <= tier, y <= tier);
                if (h <= beach || lake < GTSRVoronoiRiverField.LAKE_WATER_LEVEL
                    || lake >= GTSRVoronoiRiverField.SANZU_BIOME_SHORE_MAX) assertEquals(h, y);
                if (y > h) raised++;
            }
        }
        assertTrue(raised > 0);
    }

    @Test
    void dryChannelCutsAndCrossingsStayInsideTheValleyAndOffTheShore() {
        int low = 0;
        int high = 0;
        for (int x = -512; x <= 512; x++) {
            assertEquals(0, TerrainVariants.riverTerrace(0L, x, 73, 0D, 1D));
            assertEquals(0, TerrainVariants.riverTerrace(0L, x, 73, 1D, GTSRVoronoiRiverField.SANZU_BIOME_SHORE_MAX));
            int cut = TerrainVariants.riverTerrace(0L, x, 73, 1D, 1D);
            low = Math.min(low, cut);
            high = Math.max(high, cut);
        }
        assertEquals(-1, low);
        assertEquals(1, high);
    }

    @Test
    void fourLandformsBlendByWeightAcrossNegativeCoordinates() {
        double[][] pure = { { 1, 0, 0, 0 }, { 0, 1, 0, 0 }, { 0, 0, 1, 0 }, { 0, 0, 0, 1 } };
        double[] mixed = { .10D, .20D, .30D, .40D };
        double[] min = new double[4];
        double[] max = new double[4];
        for (int x = -500; x < 500; x += 7) {
            for (int z = -300; z <= 300; z += 13) {
                double sum = 0D;
                for (int i = 0; i < pure.length; i++) {
                    double h = TerrainVariants.landform(12L, x, z, pure[i], 0D, 1D, 0);
                    min[i] = Math.min(min[i], h);
                    max[i] = Math.max(max[i], h);
                    sum += mixed[i] * h;
                }
                assertEquals(sum, TerrainVariants.landform(12L, x, z, mixed, 0D, 1D, 0), 1e-10D);
            }
        }
        assertTrue(min[0] < -3D && max[0] > 1D);
        assertTrue(min[1] < -8D && max[1] > 1D);
        assertTrue(min[2] < -1D && max[2] > 5D);
        assertTrue(min[3] >= 0D && max[3] > 2D);
    }
}
