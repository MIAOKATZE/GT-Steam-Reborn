// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity;

import static com.miaokatze.gtsr.common.dimension.prosperity.TerrainVariants.s01;

import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority;
import com.miaokatze.gtsr.common.dimension.framework.genlayer.GTSRGenLayerChain;
import com.miaokatze.gtsr.common.dimension.framework.genlayer.GTSRGenLayerRosterFace;
import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;

/** Dry, sinuous valley with a walk-in mouth, two ledges and a wide, buildable floor. */
public final class DeepValley {

    private static final int CELL = 320;
    private static final int EDGE = 76;
    private static final ThreadLocal<ProsperityTerrainProfile.RegionCache<DeepValley>> SITES = ThreadLocal
        .withInitial(() -> new ProsperityTerrainProfile.RegionCache<>(CELL, 16, DeepValley::survey));

    private final int cx, cz, bottom, width, bend;
    private final double east, south;
    private final long salt;

    DeepValley(long hash, int ox, int oz) {
        salt = hash;
        cx = ox + CELL / 2 + (int) (hash & 31) - 16;
        cz = oz + CELL / 2 + (int) (hash >>> 5 & 31) - 16;
        double angle = (hash >>> 10 & 255) * (Math.PI / 128D);
        east = Math.cos(angle);
        south = Math.sin(angle);
        bottom = 42 + (int) (hash >>> 18 & 3);
        width = 17 + (int) (hash >>> 20 & 3);
        bend = (24 + (int) (hash >>> 22 & 15)) * ((hash & 0x4000000L) == 0 ? 1 : -1);
    }

    // Never consult heightAt here. A cold survey can run inside the first height query of a cell.
    private static DeepValley survey(long seed, int ox, int oz) {
        long hash = GTSRWorldgenHash.splitmix64(GTSRWorldgenHash.cellSeed(seed, ox / CELL, oz / CELL, 0x474F524745L));
        if ((hash >>> 27 & 3) == 0) return null;
        DeepValley site = new DeepValley(hash, ox, oz);
        if (!dry(seed, site.cx, site.cz)) return null;
        // One valley cell covers exactly four complete wind-arch cells.
        for (int x = ox; x < ox + CELL; x += CELL / 2) {
            for (int z = oz; z < oz + CELL; z += CELL / 2) {
                if (WindArch.at(seed, x, z) != null) return null;
            }
        }
        for (int x = ox + 8; x < ox + CELL; x += 16) {
            for (int z = oz + 8; z < oz + CELL; z += 16) {
                if (CompactSceneTerrain.reservedChunk(seed, x >> 4, z >> 4)) return null;
                if (site.radius(x, z) < EDGE + 16 && !dry(seed, x, z)) return null;
            }
        }
        // Skip high mountain saddles where a 46-block ramp would stop against another escarpment.
        int mouthX = site.cx - (int) Math.round(site.east * 115D);
        int mouthZ = site.cz - (int) Math.round(site.south * 115D);
        if (ProsperityTerrainProfile.originalHeightAt(seed, mouthX, mouthZ) > 92) return null;
        // A single 4x4 swamp spur can carry a grotto. Read one coarse window instead of thousands of chains.
        String key = GTSRBiomeAuthority.DIM_KEY_PROSPERITY;
        int swamp = GTSRBiomeAuthority.forDimKey(key)
            .actualIdOf(GTSRBiomeAuthority.BiomeId.FUMAROLE_SWAMP);
        if (swamp < 0) return site;
        int[] ids = GTSRGenLayerRosterFace.allocatedRosterIds(key);
        GTSRGenLayerChain chain = new GTSRGenLayerChain(seed ^ ProsperityTerrainProfile.CHAIN_SEED_SALT, ids);
        int n = CELL / 4;
        int[] cells = chain.coarseInts(ox >> 2, oz >> 2, n, n);
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] == swamp && site.radius(ox + 4 * (i % n) + 2, oz + 4 * (i / n) + 2) < EDGE + 4) return null;
        }
        return site;
    }

    private static boolean dry(long seed, int x, int z) {
        int tier = ProsperityTerrainProfile.chainRosterIndexAt(seed, x >> 2, z >> 2);
        return tier >= 0 && tier < 3
            && GTSRVoronoiRiverField.lakeAt(seed, x, z) >= GTSRVoronoiRiverField.SANZU_BIOME_SHORE_MAX + .018D
            && GTSRVoronoiRiverField.strengthAt(seed, x, z, tier) >= 0;
    }

    private double along(int x, int z) {
        return (x - cx) * east + (z - cz) * south;
    }

    private double radius(int x, int z) {
        double u = along(x, z);
        double t = u / 132D;
        double v = (z - cz) * east - (x - cx) * south - bend * t * (1D - t * t);
        double cap = Math.max(0D, Math.abs(u) - 56D);
        return Math.sqrt(v * v + cap * cap);
    }

    /** Includes the outer slope where each rock bench blends back into the surrounding biome. */
    public static boolean contains(long seed, int x, int z) {
        DeepValley site = SITES.get()
            .at(seed, x, z);
        return site != null && site.radius(x, z) < EDGE;
    }

    /** Excludes the access ramp and cliff toes, so small structures can leave them clear. */
    public static boolean floorAt(long seed, int x, int z) {
        DeepValley site = SITES.get()
            .at(seed, x, z);
        return site != null && site.onFloor(x, z);
    }

    boolean onFloor(int x, int z) {
        return Math.abs(along(x, z)) <= 48D && radius(x, z) <= width - 3D;
    }

    static int heightAt(long seed, int x, int z, int natural) {
        DeepValley site = SITES.get()
            .at(seed, x, z);
        return site == null ? natural : site.shape(x, z, natural);
    }

    int shape(int x, int z, int natural) {
        double radius = radius(x, z);
        if (radius >= EDGE) return natural;
        double u = along(x, z);
        double weather = GTSRWorldgenHash.valueNoise(salt, x / 29D, z / 29D);
        double r = radius - width + 3D * weather;
        // The entrance climbs just as the walls fall away. Keep the negative end free of a closing rim.
        double floor = bottom + 1.35D * weather + 21D * s01((-u - 48D) / 46D);
        double cliff = 7D * s01(r / 6D) + 13D * s01((r - 7D) / 4D)
            + (15D + 5D * weather) * s01((r - 16D - 3D * weather) / 5D);
        double rock = floor + cliff * s01((u + 95D) / 44D);
        return (int) Math.round(rock + (natural - rock) * s01((r - 22D) / 30D));
    }
}
