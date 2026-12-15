// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.biome;

/**
 * Pure-Java biome-plane fast-path and self-healing repair logic for Prosperity Ruins (dim78).
 * <p>
 * Intentionally free of Minecraft, Forge, and GregTech references so unit and jqwik property
 * tests execute without triggering game {@code <clinit>}.
 */
public final class ProsperityBiomeRepairPolicy {

    /** 16x16 chunk biome plane length. */
    public static final int PLANE_COLUMNS = 256;

    /** Confirmed legacy conflicting foreign biome slot (GT++ Toxic Everglades). */
    public static final int CONFIRMED_CONFLICTING_BIOME_ID = 199;

    @FunctionalInterface
    public interface ColumnPredicate {

        boolean test(int worldX, int worldZ);
    }

    private ProsperityBiomeRepairPolicy() {}

    /**
     * Builds a compact primitive lookup table mapping allocated Prosperity biome IDs to {@code true}.
     * Non-negative IDs up to the maximum allocated ID are indexed directly for O(1), zero-allocation checks.
     */
    public static boolean[] buildValidLookup(int[] allocatedIds) {
        if (allocatedIds == null || allocatedIds.length == 0) {
            return new boolean[0];
        }
        int maxId = -1;
        for (int id : allocatedIds) {
            if (id > maxId) {
                maxId = id;
            }
        }
        if (maxId < 0) {
            return new boolean[0];
        }
        final boolean[] lookup = new boolean[maxId + 1];
        for (int id : allocatedIds) {
            if (id >= 0) {
                lookup[id] = true;
            }
        }
        return lookup;
    }

    /** Returns {@code true} iff {@code biomeId} is one of the allocated Prosperity biome IDs. */
    public static boolean isValidProsperityId(int biomeId, boolean[] validLookup) {
        return validLookup != null && biomeId >= 0 && biomeId < validLookup.length && validLookup[biomeId];
    }

    /**
     * Builds a compact lookup table containing ONLY confirmed conflicting foreign biome IDs eligible
     * for dim 78 dry-riverbed repair: legacy conflict slot {@link #CONFIRMED_CONFLICTING_BIOME_ID} (199)
     * and, if non-negative, distinct from {@code witheredId}, and not in {@code validLookup}, the
     * configured/preferred slot for {@code WITHERED_RIVERBED}. All other foreign biome IDs (such as
     * intentional player biome changes) are excluded and preserved untouched.
     */
    public static boolean[] buildRepairableLookup(boolean[] validLookup, int witheredId, int preferredWitheredId) {
        final boolean include199 = CONFIRMED_CONFLICTING_BIOME_ID != witheredId
            && !isValidProsperityId(CONFIRMED_CONFLICTING_BIOME_ID, validLookup);
        final boolean includePreferred = preferredWitheredId >= 0 && preferredWitheredId != witheredId
            && !isValidProsperityId(preferredWitheredId, validLookup);
        if (!include199 && !includePreferred) {
            return new boolean[0];
        }
        int maxId = -1;
        if (include199 && CONFIRMED_CONFLICTING_BIOME_ID > maxId) {
            maxId = CONFIRMED_CONFLICTING_BIOME_ID;
        }
        if (includePreferred && preferredWitheredId > maxId) {
            maxId = preferredWitheredId;
        }
        final boolean[] lookup = new boolean[maxId + 1];
        if (include199) {
            lookup[CONFIRMED_CONFLICTING_BIOME_ID] = true;
        }
        if (includePreferred) {
            lookup[preferredWitheredId] = true;
        }
        return lookup;
    }

    /** Returns {@code true} iff {@code biomeId} is in the narrowed confirmed-conflict repair set. */
    public static boolean isRepairableConflictId(int biomeId, boolean[] repairableLookup) {
        return repairableLookup != null && biomeId >= 0
            && biomeId < repairableLookup.length
            && repairableLookup[biomeId];
    }

    /** Zero-allocation fast-path scan for confirmed conflicting biome IDs on {@code short[256]} planes. */
    public static boolean hasRepairableConflictBiome(short[] plane, boolean[] repairableLookup) {
        if (plane == null || plane.length != PLANE_COLUMNS
            || repairableLookup == null
            || repairableLookup.length == 0) {
            return false;
        }
        for (int i = 0; i < PLANE_COLUMNS; i++) {
            final int id = plane[i] & 0xFFFF;
            if (id < repairableLookup.length && repairableLookup[id]) {
                return true;
            }
        }
        return false;
    }

    /** Zero-allocation fast-path scan for confirmed conflicting biome IDs on {@code byte[256]} planes. */
    public static boolean hasRepairableConflictBiome(byte[] plane, boolean[] repairableLookup) {
        if (plane == null || plane.length != PLANE_COLUMNS
            || repairableLookup == null
            || repairableLookup.length == 0) {
            return false;
        }
        for (int i = 0; i < PLANE_COLUMNS; i++) {
            final int id = plane[i] & 0xFF;
            if (id < repairableLookup.length && repairableLookup[id]) {
                return true;
            }
        }
        return false;
    }

    /**
     * Narrowed predicate: returns {@code true} iff {@code storedId} is NOT a valid Prosperity ID,
     * IS in {@code repairableLookup}, and {@code !isSanzu && isDryRiver}.
     */
    public static boolean shouldRepairColumn(int storedId, boolean[] validLookup, boolean[] repairableLookup,
        int worldX, int worldZ, ColumnPredicate isSanzuColumn, ColumnPredicate isDryRiverColumn) {
        if (isValidProsperityId(storedId, validLookup) || !isRepairableConflictId(storedId, repairableLookup)) {
            return false;
        }
        return !isSanzuColumn.test(worldX, worldZ) && isDryRiverColumn.test(worldX, worldZ);
    }

    /** Narrowed in-place repair for a {@code short[256]} biome plane using {@code repairableLookup}. */
    public static int repairShortPlane(short[] plane, int chunkX, int chunkZ, boolean[] validLookup,
        boolean[] repairableLookup, int witheredId, ColumnPredicate isSanzuColumn, ColumnPredicate isDryRiverColumn) {
        if (witheredId < 0 || !hasRepairableConflictBiome(plane, repairableLookup)
            || isSanzuColumn == null
            || isDryRiverColumn == null) {
            return 0;
        }
        final int baseX = chunkX << 4;
        final int baseZ = chunkZ << 4;
        final short target = (short) witheredId;
        int repaired = 0;
        for (int lz = 0; lz < 16; lz++) {
            final int row = lz << 4;
            final int wz = baseZ + lz;
            for (int lx = 0; lx < 16; lx++) {
                final int index = row | lx;
                final int id = plane[index] & 0xFFFF;
                if (id != witheredId && shouldRepairColumn(
                    id,
                    validLookup,
                    repairableLookup,
                    baseX + lx,
                    wz,
                    isSanzuColumn,
                    isDryRiverColumn)) {
                    plane[index] = target;
                    repaired++;
                }
            }
        }
        return repaired;
    }

    /** Narrowed in-place repair for a {@code byte[256]} biome plane using {@code repairableLookup}. */
    public static int repairBytePlane(byte[] plane, int chunkX, int chunkZ, boolean[] validLookup,
        boolean[] repairableLookup, int witheredId, ColumnPredicate isSanzuColumn, ColumnPredicate isDryRiverColumn) {
        if (witheredId < 0 || witheredId > 255
            || !hasRepairableConflictBiome(plane, repairableLookup)
            || isSanzuColumn == null
            || isDryRiverColumn == null) {
            return 0;
        }
        final int baseX = chunkX << 4;
        final int baseZ = chunkZ << 4;
        final byte target = (byte) witheredId;
        int repaired = 0;
        for (int lz = 0; lz < 16; lz++) {
            final int row = lz << 4;
            final int wz = baseZ + lz;
            for (int lx = 0; lx < 16; lx++) {
                final int index = row | lx;
                final int id = plane[index] & 0xFF;
                if (id != witheredId && shouldRepairColumn(
                    id,
                    validLookup,
                    repairableLookup,
                    baseX + lx,
                    wz,
                    isSanzuColumn,
                    isDryRiverColumn)) {
                    plane[index] = target;
                    repaired++;
                }
            }
        }
        return repaired;
    }

    /**
     * Zero-allocation fast-path scan for EndlessIDs {@code short[256]} biome planes.
     *
     * @return {@code true} if at least one column holds a biome ID outside {@code validLookup}
     */
    public static boolean hasForeignBiome(short[] plane, boolean[] validLookup) {
        if (plane == null || plane.length != PLANE_COLUMNS || validLookup == null || validLookup.length == 0) {
            return false;
        }
        for (int i = 0; i < PLANE_COLUMNS; i++) {
            final int id = plane[i] & 0xFFFF;
            if (id >= validLookup.length || !validLookup[id]) {
                return true;
            }
        }
        return false;
    }

    /**
     * Zero-allocation fast-path scan for vanilla {@code byte[256]} biome planes.
     *
     * @return {@code true} if at least one column holds a biome ID outside {@code validLookup}
     */
    public static boolean hasForeignBiome(byte[] plane, boolean[] validLookup) {
        if (plane == null || plane.length != PLANE_COLUMNS || validLookup == null || validLookup.length == 0) {
            return false;
        }
        for (int i = 0; i < PLANE_COLUMNS; i++) {
            final int id = plane[i] & 0xFF;
            if (id >= validLookup.length || !validLookup[id]) {
                return true;
            }
        }
        return false;
    }

    /**
     * Pure predicate for whether a single column with {@code storedId} should be repaired to
     * {@code WITHERED_RIVERBED}: stored ID is foreign AND {@code !isSanzu && isDryRiver}.
     */
    public static boolean shouldRepairColumn(int storedId, boolean[] validLookup, int worldX, int worldZ,
        ColumnPredicate isSanzuColumn, ColumnPredicate isDryRiverColumn) {
        if (isValidProsperityId(storedId, validLookup)) {
            return false;
        }
        return !isSanzuColumn.test(worldX, worldZ) && isDryRiverColumn.test(worldX, worldZ);
    }

    /**
     * In-place repair for a {@code short[256]} biome plane (EndlessIDs).
     *
     * @return number of columns overwritten with {@code witheredId} (0 on fast-path or no matching columns)
     */
    public static int repairShortPlane(short[] plane, int chunkX, int chunkZ, boolean[] validLookup, int witheredId,
        ColumnPredicate isSanzuColumn, ColumnPredicate isDryRiverColumn) {
        if (witheredId < 0 || !hasForeignBiome(plane, validLookup)
            || isSanzuColumn == null
            || isDryRiverColumn == null) {
            return 0;
        }
        final int baseX = chunkX << 4;
        final int baseZ = chunkZ << 4;
        final short target = (short) witheredId;
        int repaired = 0;
        for (int lz = 0; lz < 16; lz++) {
            final int row = lz << 4;
            final int wz = baseZ + lz;
            for (int lx = 0; lx < 16; lx++) {
                final int index = row | lx;
                final int id = plane[index] & 0xFFFF;
                if (id != witheredId
                    && shouldRepairColumn(id, validLookup, baseX + lx, wz, isSanzuColumn, isDryRiverColumn)) {
                    plane[index] = target;
                    repaired++;
                }
            }
        }
        return repaired;
    }

    /**
     * In-place repair for a {@code byte[256]} biome plane (vanilla).
     *
     * @return number of columns overwritten with {@code witheredId} (0 on fast-path or no matching columns)
     */
    public static int repairBytePlane(byte[] plane, int chunkX, int chunkZ, boolean[] validLookup, int witheredId,
        ColumnPredicate isSanzuColumn, ColumnPredicate isDryRiverColumn) {
        if (witheredId < 0 || witheredId > 255
            || !hasForeignBiome(plane, validLookup)
            || isSanzuColumn == null
            || isDryRiverColumn == null) {
            return 0;
        }
        final int baseX = chunkX << 4;
        final int baseZ = chunkZ << 4;
        final byte target = (byte) witheredId;
        int repaired = 0;
        for (int lz = 0; lz < 16; lz++) {
            final int row = lz << 4;
            final int wz = baseZ + lz;
            for (int lx = 0; lx < 16; lx++) {
                final int index = row | lx;
                final int id = plane[index] & 0xFF;
                if (id != witheredId
                    && shouldRepairColumn(id, validLookup, baseX + lx, wz, isSanzuColumn, isDryRiverColumn)) {
                    plane[index] = target;
                    repaired++;
                }
            }
        }
        return repaired;
    }
}
