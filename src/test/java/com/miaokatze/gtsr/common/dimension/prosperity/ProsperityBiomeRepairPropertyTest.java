// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
    private static final int GT_PLUS_PLUS_EVERGLADES_ID = ProsperityBiomeRepairPolicy.CONFIRMED_CONFLICTING_BIOME_ID;

    @Property(tries = 200)
    void shortFastPathReturnsFalseAndMakesZeroChangesWhenNoRepairableConflictExists(@ForAll long seed,
        @ForAll @IntRange(min = -500, max = 500) int chunkX, @ForAll @IntRange(min = -500, max = 500) int chunkZ,
        @ForAll @IntRange(min = 201, max = 250) int preferredWitheredId) {
        final boolean[] validLookup = ProsperityBiomeRepairPolicy.buildValidLookup(PROSPERITY_IDS);
        final boolean[] repairableLookup = ProsperityBiomeRepairPolicy
            .buildRepairableLookup(validLookup, WITHERED_ID, preferredWitheredId);
        final Random rng = new Random(seed);
        final short[] plane = new short[ProsperityBiomeRepairPolicy.PLANE_COLUMNS];
        for (int i = 0; i < plane.length; i++) {
            if (rng.nextBoolean()) {
                plane[i] = (short) PROSPERITY_IDS[rng.nextInt(PROSPERITY_IDS.length)];
            } else {
                // Non-conflicting foreign biome (e.g., player-changed biome) must not trigger repair.
                int candidate = rng.nextInt(65536);
                while (ProsperityBiomeRepairPolicy.isValidProsperityId(candidate, validLookup)
                    || ProsperityBiomeRepairPolicy.isRepairableConflictId(candidate, repairableLookup)) {
                    candidate = (candidate + 1) & 0xFFFF;
                }
                plane[i] = (short) candidate;
            }
        }
        final short[] snapshot = Arrays.copyOf(plane, plane.length);

        assertFalse(ProsperityBiomeRepairPolicy.hasRepairableConflictBiome(plane, repairableLookup));
        final int repaired = ProsperityBiomeRepairPolicy.repairShortPlane(
            plane,
            chunkX,
            chunkZ,
            validLookup,
            repairableLookup,
            WITHERED_ID,
            (x, z) -> false,
            (x, z) -> true);

        assertEquals(0, repaired);
        assertArrayEquals(snapshot, plane);
    }

    @Property(tries = 200)
    void byteFastPathReturnsFalseAndMakesZeroChangesWhenNoRepairableConflictExists(@ForAll long seed,
        @ForAll @IntRange(min = -500, max = 500) int chunkX, @ForAll @IntRange(min = -500, max = 500) int chunkZ,
        @ForAll @IntRange(min = 201, max = 250) int preferredWitheredId) {
        final boolean[] validLookup = ProsperityBiomeRepairPolicy.buildValidLookup(PROSPERITY_IDS);
        final boolean[] repairableLookup = ProsperityBiomeRepairPolicy
            .buildRepairableLookup(validLookup, WITHERED_ID, preferredWitheredId);
        final Random rng = new Random(seed);
        final byte[] plane = new byte[ProsperityBiomeRepairPolicy.PLANE_COLUMNS];
        for (int i = 0; i < plane.length; i++) {
            if (rng.nextBoolean()) {
                plane[i] = (byte) PROSPERITY_IDS[rng.nextInt(PROSPERITY_IDS.length)];
            } else {
                int candidate = rng.nextInt(256);
                while (ProsperityBiomeRepairPolicy.isValidProsperityId(candidate, validLookup)
                    || ProsperityBiomeRepairPolicy.isRepairableConflictId(candidate, repairableLookup)) {
                    candidate = (candidate + 1) & 0xFF;
                }
                plane[i] = (byte) candidate;
            }
        }
        final byte[] snapshot = Arrays.copyOf(plane, plane.length);

        assertFalse(ProsperityBiomeRepairPolicy.hasRepairableConflictBiome(plane, repairableLookup));
        final int repaired = ProsperityBiomeRepairPolicy.repairBytePlane(
            plane,
            chunkX,
            chunkZ,
            validLookup,
            repairableLookup,
            WITHERED_ID,
            (x, z) -> false,
            (x, z) -> true);

        assertEquals(0, repaired);
        assertArrayEquals(snapshot, plane);
    }

    @Property(tries = 200)
    void shortPlaneRepairIsIdempotentAndOnlyRepairsConfirmedConflictColumns(@ForAll long seed,
        @ForAll @IntRange(min = -500, max = 500) int chunkX, @ForAll @IntRange(min = -500, max = 500) int chunkZ,
        @ForAll @IntRange(min = 201, max = 250) int preferredWitheredId) {
        final boolean[] validLookup = ProsperityBiomeRepairPolicy.buildValidLookup(PROSPERITY_IDS);
        final boolean[] repairableLookup = ProsperityBiomeRepairPolicy
            .buildRepairableLookup(validLookup, WITHERED_ID, preferredWitheredId);
        final Random rng = new Random(seed);
        final short[] plane = new short[ProsperityBiomeRepairPolicy.PLANE_COLUMNS];
        final boolean[] sanzuMask = new boolean[ProsperityBiomeRepairPolicy.PLANE_COLUMNS];
        final boolean[] dryRiverMask = new boolean[ProsperityBiomeRepairPolicy.PLANE_COLUMNS];

        int expectedRepairs = 0;
        boolean injectedConflict = false;
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                final int idx = (lz << 4) | lx;
                sanzuMask[idx] = rng.nextInt(5) == 0;
                dryRiverMask[idx] = rng.nextInt(3) == 0;
                final int roll = rng.nextInt(10);
                final int id;
                if (roll < 4) {
                    id = PROSPERITY_IDS[rng.nextInt(PROSPERITY_IDS.length)];
                } else if (roll < 6) {
                    id = GT_PLUS_PLUS_EVERGLADES_ID;
                    injectedConflict = true;
                } else if (roll < 8) {
                    id = preferredWitheredId;
                    injectedConflict = true;
                } else {
                    int candidate = rng.nextInt(65536);
                    while (ProsperityBiomeRepairPolicy.isValidProsperityId(candidate, validLookup)
                        || ProsperityBiomeRepairPolicy.isRepairableConflictId(candidate, repairableLookup)) {
                        candidate = (candidate + 1) & 0xFFFF;
                    }
                    id = candidate;
                }
                plane[idx] = (short) id;
                if (ProsperityBiomeRepairPolicy.isRepairableConflictId(id, repairableLookup) && !sanzuMask[idx]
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

        if (injectedConflict) {
            assertTrue(ProsperityBiomeRepairPolicy.hasRepairableConflictBiome(plane, repairableLookup));
        }

        final int pass1 = ProsperityBiomeRepairPolicy
            .repairShortPlane(plane, chunkX, chunkZ, validLookup, repairableLookup, WITHERED_ID, isSanzu, isDryRiver);
        assertEquals(expectedRepairs, pass1);

        for (int idx = 0; idx < plane.length; idx++) {
            final int origId = before[idx] & 0xFFFF;
            final int afterId = plane[idx] & 0xFFFF;
            final boolean isConfirmedConflict = ProsperityBiomeRepairPolicy
                .isRepairableConflictId(origId, repairableLookup);
            if (isConfirmedConflict && !sanzuMask[idx] && dryRiverMask[idx]) {
                assertEquals(
                    WITHERED_ID,
                    afterId,
                    "confirmed conflict (199 or preferred slot) dry-river column must repair to WITHERED_RIVERBED");
            } else {
                assertEquals(
                    origId,
                    afterId,
                    "valid, non-conflicting foreign, sanzu, or non-dry-river column must not change");
            }
        }

        // Pass 2 must be 100% idempotent (zero changes).
        final short[] afterPass1 = Arrays.copyOf(plane, plane.length);
        final int pass2 = ProsperityBiomeRepairPolicy
            .repairShortPlane(plane, chunkX, chunkZ, validLookup, repairableLookup, WITHERED_ID, isSanzu, isDryRiver);
        assertEquals(0, pass2);
        assertArrayEquals(afterPass1, plane);
    }

    @Property(tries = 200)
    void bytePlaneRepairIsIdempotentAndOnlyRepairsConfirmedConflictColumns(@ForAll long seed,
        @ForAll @IntRange(min = -500, max = 500) int chunkX, @ForAll @IntRange(min = -500, max = 500) int chunkZ,
        @ForAll @IntRange(min = 201, max = 250) int preferredWitheredId) {
        final boolean[] validLookup = ProsperityBiomeRepairPolicy.buildValidLookup(PROSPERITY_IDS);
        final boolean[] repairableLookup = ProsperityBiomeRepairPolicy
            .buildRepairableLookup(validLookup, WITHERED_ID, preferredWitheredId);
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
                if (roll < 4) {
                    id = PROSPERITY_IDS[rng.nextInt(PROSPERITY_IDS.length)];
                } else if (roll < 6) {
                    id = GT_PLUS_PLUS_EVERGLADES_ID;
                } else if (roll < 8) {
                    id = preferredWitheredId;
                } else {
                    int candidate = rng.nextInt(256);
                    while (ProsperityBiomeRepairPolicy.isValidProsperityId(candidate, validLookup)
                        || ProsperityBiomeRepairPolicy.isRepairableConflictId(candidate, repairableLookup)) {
                        candidate = (candidate + 1) & 0xFF;
                    }
                    id = candidate;
                }
                plane[idx] = (byte) id;
                if (ProsperityBiomeRepairPolicy.isRepairableConflictId(id, repairableLookup) && !sanzuMask[idx]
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
            .repairBytePlane(plane, chunkX, chunkZ, validLookup, repairableLookup, WITHERED_ID, isSanzu, isDryRiver);
        assertEquals(expectedRepairs, pass1);

        for (int idx = 0; idx < plane.length; idx++) {
            final int origId = before[idx] & 0xFF;
            final int afterId = plane[idx] & 0xFF;
            final boolean isConfirmedConflict = ProsperityBiomeRepairPolicy
                .isRepairableConflictId(origId, repairableLookup);
            if (isConfirmedConflict && !sanzuMask[idx] && dryRiverMask[idx]) {
                assertEquals(
                    WITHERED_ID,
                    afterId,
                    "confirmed conflict (199 or preferred slot) dry-river column must repair to WITHERED_RIVERBED");
            } else {
                assertEquals(
                    origId,
                    afterId,
                    "valid, non-conflicting foreign, sanzu, or non-dry-river column must not change");
            }
        }

        // Pass 2 must be 100% idempotent (zero changes).
        final byte[] afterPass1 = Arrays.copyOf(plane, plane.length);
        final int pass2 = ProsperityBiomeRepairPolicy
            .repairBytePlane(plane, chunkX, chunkZ, validLookup, repairableLookup, WITHERED_ID, isSanzu, isDryRiver);
        assertEquals(0, pass2);
        assertArrayEquals(afterPass1, plane);
    }

    @org.junit.jupiter.api.Test
    void spaceCollisionOnlyRepairsDryColumns() {
        boolean[] valid = ProsperityBiomeRepairPolicy.buildValidLookup(PROSPERITY_IDS);
        boolean[] conflicts = ProsperityBiomeRepairPolicy.buildRepairableLookup(valid, WITHERED_ID, 185, 201);
        short[] plane = new short[256];
        Arrays.fill(plane, (short) 201);
        assertEquals(
            1,
            ProsperityBiomeRepairPolicy.repairShortPlane(
                plane,
                0,
                0,
                valid,
                conflicts,
                WITHERED_ID,
                (x, z) -> false,
                (x, z) -> x == 1 && z == 0));
        assertEquals(WITHERED_ID, plane[1]);
        assertEquals(201, plane[0]);
    }

    @Property(tries = 100)
    void repairableLookupOnlyIncludes199AndDistinctUnallocatedPreferredSlot(
        @ForAll @IntRange(min = -1, max = 255) int preferredWitheredId) {
        final boolean[] validLookup = ProsperityBiomeRepairPolicy.buildValidLookup(PROSPERITY_IDS);
        final boolean[] repairableLookup = ProsperityBiomeRepairPolicy
            .buildRepairableLookup(validLookup, WITHERED_ID, preferredWitheredId);

        assertTrue(ProsperityBiomeRepairPolicy.isRepairableConflictId(GT_PLUS_PLUS_EVERGLADES_ID, repairableLookup));
        assertFalse(ProsperityBiomeRepairPolicy.isRepairableConflictId(WITHERED_ID, repairableLookup));
        for (int validId : PROSPERITY_IDS) {
            assertFalse(ProsperityBiomeRepairPolicy.isRepairableConflictId(validId, repairableLookup));
        }
        final boolean expectPreferred = preferredWitheredId >= 0 && preferredWitheredId != WITHERED_ID
            && !ProsperityBiomeRepairPolicy.isValidProsperityId(preferredWitheredId, validLookup);
        assertEquals(
            expectPreferred,
            ProsperityBiomeRepairPolicy.isRepairableConflictId(preferredWitheredId, repairableLookup));
    }
}
