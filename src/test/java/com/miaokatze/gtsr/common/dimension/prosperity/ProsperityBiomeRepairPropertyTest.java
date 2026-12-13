// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Random;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

import com.miaokatze.gtsr.common.dimension.prosperity.biome.ProsperityBiomeRepairPolicy;

class ProsperityBiomeRepairPropertyTest {

    /**
     * Production-representative allocated Prosperity IDs after deferring init to postInit:
     * 5 existing biomes stay on 183, 194, 195, 197, 198 while WITHERED_RIVERBED skips GT++ 199 and lands on 200.
     */
    private static final int[] PROSPERITY_IDS = { 183, 194, 195, 197, 198, 200 };
    private static final int WITHERED_ID = 200;
    private static final int GT_PLUS_PLUS_EVERGLADES_ID = 199;

    @Property(tries = 200)
    void shortFastPathReturnsFalseAndMakesZeroChangesWhenAllCellsAreValidProsperityBiomes(@ForAll long seed,
        @ForAll @IntRange(min = -500, max = 500) int chunkX, @ForAll @IntRange(min = -500, max = 500) int chunkZ) {
        final boolean[] validLookup = ProsperityBiomeRepairPolicy.buildValidLookup(PROSPERITY_IDS);
        final Random rng = new Random(seed);
        final short[] plane = new short[ProsperityBiomeRepairPolicy.PLANE_COLUMNS];
        for (int i = 0; i < plane.length; i++) {
            plane[i] = (short) PROSPERITY_IDS[rng.nextInt(PROSPERITY_IDS.length)];
        }
        final short[] snapshot = Arrays.copyOf(plane, plane.length);

        assertFalse(ProsperityBiomeRepairPolicy.hasForeignBiome(plane, validLookup));
        final int repaired = ProsperityBiomeRepairPolicy
            .repairShortPlane(plane, chunkX, chunkZ, validLookup, WITHERED_ID, (x, z) -> false, (x, z) -> true);

        assertEquals(0, repaired);
        assertArrayEquals(snapshot, plane);
    }

    @Property(tries = 200)
    void byteFastPathReturnsFalseAndMakesZeroChangesWhenAllCellsAreValidProsperityBiomes(@ForAll long seed,
        @ForAll @IntRange(min = -500, max = 500) int chunkX, @ForAll @IntRange(min = -500, max = 500) int chunkZ) {
        final boolean[] validLookup = ProsperityBiomeRepairPolicy.buildValidLookup(PROSPERITY_IDS);
        final Random rng = new Random(seed);
        final byte[] plane = new byte[ProsperityBiomeRepairPolicy.PLANE_COLUMNS];
        for (int i = 0; i < plane.length; i++) {
            plane[i] = (byte) PROSPERITY_IDS[rng.nextInt(PROSPERITY_IDS.length)];
        }
        final byte[] snapshot = Arrays.copyOf(plane, plane.length);

        assertFalse(ProsperityBiomeRepairPolicy.hasForeignBiome(plane, validLookup));
        final int repaired = ProsperityBiomeRepairPolicy
            .repairBytePlane(plane, chunkX, chunkZ, validLookup, WITHERED_ID, (x, z) -> false, (x, z) -> true);

        assertEquals(0, repaired);
        assertArrayEquals(snapshot, plane);
    }

    @Property(tries = 200)
    void shortPlaneRepairIsIdempotentAndPreservesValidAndSanzuColumns(@ForAll long seed,
        @ForAll @IntRange(min = -500, max = 500) int chunkX, @ForAll @IntRange(min = -500, max = 500) int chunkZ) {
        final boolean[] validLookup = ProsperityBiomeRepairPolicy.buildValidLookup(PROSPERITY_IDS);
        final Random rng = new Random(seed);
        final short[] plane = new short[ProsperityBiomeRepairPolicy.PLANE_COLUMNS];
        final boolean[] sanzuMask = new boolean[ProsperityBiomeRepairPolicy.PLANE_COLUMNS];
        final boolean[] dryRiverMask = new boolean[ProsperityBiomeRepairPolicy.PLANE_COLUMNS];

        int expectedRepairs = 0;
        boolean injectedForeign = false;
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                final int idx = (lz << 4) | lx;
                sanzuMask[idx] = rng.nextInt(5) == 0;
                dryRiverMask[idx] = rng.nextInt(3) == 0;
                final int roll = rng.nextInt(10);
                final int id;
                if (roll < 5) {
                    id = PROSPERITY_IDS[rng.nextInt(PROSPERITY_IDS.length)];
                } else if (roll < 8) {
                    id = GT_PLUS_PLUS_EVERGLADES_ID;
                    injectedForeign = true;
                } else {
                    int candidate = rng.nextInt(65536);
                    while (ProsperityBiomeRepairPolicy.isValidProsperityId(candidate, validLookup)) {
                        candidate = (candidate + 1) & 0xFFFF;
                    }
                    id = candidate;
                    injectedForeign = true;
                }
                plane[idx] = (short) id;
                if (!ProsperityBiomeRepairPolicy.isValidProsperityId(id, validLookup) && !sanzuMask[idx]
                    && dryRiverMask[idx]) {
                    expectedRepairs++;
                }
            }
        }
        final short[] before = Arrays.copyOf(plane, plane.length);
        final int baseX = chunkX << 4;
        final int baseZ = chunkZ << 4;
        final ProsperityBiomeRepairPolicy.ColumnPredicate isSanzu = (wx,
            wz) -> sanzuMask[((wz - baseZ) << 4) | (wx - baseX)];
        final ProsperityBiomeRepairPolicy.ColumnPredicate isDryRiver = (wx,
            wz) -> dryRiverMask[((wz - baseZ) << 4) | (wx - baseX)];

        if (injectedForeign) {
            assertTrue(ProsperityBiomeRepairPolicy.hasForeignBiome(plane, validLookup));
        }

        final int pass1 = ProsperityBiomeRepairPolicy
            .repairShortPlane(plane, chunkX, chunkZ, validLookup, WITHERED_ID, isSanzu, isDryRiver);
        assertEquals(expectedRepairs, pass1);

        for (int idx = 0; idx < plane.length; idx++) {
            final int origId = before[idx] & 0xFFFF;
            final int afterId = plane[idx] & 0xFFFF;
            final boolean wasValid = ProsperityBiomeRepairPolicy.isValidProsperityId(origId, validLookup);
            if (wasValid || sanzuMask[idx] || !dryRiverMask[idx]) {
                assertEquals(origId, afterId, "valid, sanzu, or non-dry-river column must not change");
            } else {
                assertEquals(WITHERED_ID, afterId, "foreign dry-river column must repair to WITHERED_RIVERBED");
            }
        }

        // Pass 2 must be 100% idempotent (zero changes).
        final short[] afterPass1 = Arrays.copyOf(plane, plane.length);
        final int pass2 = ProsperityBiomeRepairPolicy
            .repairShortPlane(plane, chunkX, chunkZ, validLookup, WITHERED_ID, isSanzu, isDryRiver);
        assertEquals(0, pass2);
        assertArrayEquals(afterPass1, plane);
    }

    @Property(tries = 200)
    void bytePlaneRepairIsIdempotentAndPreservesValidAndSanzuColumns(@ForAll long seed,
        @ForAll @IntRange(min = -500, max = 500) int chunkX, @ForAll @IntRange(min = -500, max = 500) int chunkZ) {
        final boolean[] validLookup = ProsperityBiomeRepairPolicy.buildValidLookup(PROSPERITY_IDS);
        final Random rng = new Random(seed);
        final byte[] plane = new byte[ProsperityBiomeRepairPolicy.PLANE_COLUMNS];
        final boolean[] sanzuMask = new boolean[ProsperityBiomeRepairPolicy.PLANE_COLUMNS];
        final boolean[] dryRiverMask = new boolean[ProsperityBiomeRepairPolicy.PLANE_COLUMNS];

        int expectedRepairs = 0;
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                final int idx = (lz << 4) | lx;
                sanzuMask[idx] = rng.nextInt(5) == 0;
                dryRiverMask[idx] = rng.nextInt(3) == 0;
                final int roll = rng.nextInt(10);
                final int id;
                if (roll < 5) {
                    id = PROSPERITY_IDS[rng.nextInt(PROSPERITY_IDS.length)];
                } else if (roll < 8) {
                    id = GT_PLUS_PLUS_EVERGLADES_ID;
                } else {
                    int candidate = rng.nextInt(256);
                    while (ProsperityBiomeRepairPolicy.isValidProsperityId(candidate, validLookup)) {
                        candidate = (candidate + 1) & 0xFF;
                    }
                    id = candidate;
                }
                plane[idx] = (byte) id;
                if (!ProsperityBiomeRepairPolicy.isValidProsperityId(id, validLookup) && !sanzuMask[idx]
                    && dryRiverMask[idx]) {
                    expectedRepairs++;
                }
            }
        }
        final byte[] before = Arrays.copyOf(plane, plane.length);
        final int baseX = chunkX << 4;
        final int baseZ = chunkZ << 4;
        final ProsperityBiomeRepairPolicy.ColumnPredicate isSanzu = (wx,
            wz) -> sanzuMask[((wz - baseZ) << 4) | (wx - baseX)];
        final ProsperityBiomeRepairPolicy.ColumnPredicate isDryRiver = (wx,
            wz) -> dryRiverMask[((wz - baseZ) << 4) | (wx - baseX)];

        final int pass1 = ProsperityBiomeRepairPolicy
            .repairBytePlane(plane, chunkX, chunkZ, validLookup, WITHERED_ID, isSanzu, isDryRiver);
        assertEquals(expectedRepairs, pass1);

        for (int idx = 0; idx < plane.length; idx++) {
            final int origId = before[idx] & 0xFF;
            final int afterId = plane[idx] & 0xFF;
            final boolean wasValid = ProsperityBiomeRepairPolicy.isValidProsperityId(origId, validLookup);
            if (wasValid || sanzuMask[idx] || !dryRiverMask[idx]) {
                assertEquals(origId, afterId, "valid, sanzu, or non-dry-river column must not change");
            } else {
                assertEquals(WITHERED_ID, afterId, "foreign dry-river column must repair to WITHERED_RIVERBED");
            }
        }

        // Pass 2 must be 100% idempotent (zero changes).
        final byte[] afterPass1 = Arrays.copyOf(plane, plane.length);
        final int pass2 = ProsperityBiomeRepairPolicy
            .repairBytePlane(plane, chunkX, chunkZ, validLookup, WITHERED_ID, isSanzu, isDryRiver);
        assertEquals(0, pass2);
        assertArrayEquals(afterPass1, plane);
    }
}
