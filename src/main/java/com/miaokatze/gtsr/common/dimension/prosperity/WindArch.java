// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity;

import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;

/** A freestanding, wind-cut rock bridge. Both the skyline and the tunnel use the same world-space section. */
final class WindArch {

    private static final int CELL = 160;
    private static final ThreadLocal<WindArch[]> CACHE = ThreadLocal.withInitial(() -> new WindArch[16]);

    private final long seed;
    private final int gx, gz, cx, cz, length, span, height;
    private final boolean turns;
    private final double skew;
    private boolean enabled;

    WindArch(long seed, int gx, int gz) {
        this.seed = seed;
        this.gx = gx;
        this.gz = gz;
        long h = GTSRWorldgenHash.splitmix64(GTSRWorldgenHash.cellSeed(seed, gx, gz, 0x41524348L));
        cx = gx * CELL + 48 + (int) (h & 63);
        cz = gz * CELL + 48 + (int) (h >>> 6 & 63);
        turns = (h & 4096) != 0;
        length = 25 + (int) (h >>> 13 & 7);
        span = 6 + (int) (h >>> 16 & 3);
        height = 16 + (int) (h >>> 18 & 7);
        skew = ((h >>> 21 & 31) - 15) / 44D;
        enabled = (h >>> 27 & 3) == 0;
    }

    // Each 160-block cell owns whole chunks. Keep adjacent cells for row scans across ownership boundaries.
    static WindArch at(long seed, int x, int z) {
        int gx = Math.floorDiv(x, CELL), gz = Math.floorDiv(z, CELL);
        WindArch[] cache = CACHE.get();
        int index = (gx & 3) | ((gz & 3) << 2);
        WindArch site = cache[index];
        if (site == null || seed != site.seed || gx != site.gx || gz != site.gz) {
            site = new WindArch(seed, gx, gz);
            if (site.enabled) site.enabled = site.clear();
            cache[index] = site;
        }
        return site.enabled ? site : null;
    }

    private boolean clear() {
        if (ProsperityTerrainProfile.chainRosterIndexAt(seed, cx >> 2, cz >> 2) != 2) return false;
        // Inspect the whole footprint before accepting either abutment. This only reads coarse land,
        // water and compact plans; never recurse into the height cache or load a neighbouring chunk.
        // A 16-block apron outside the entire rock keeps the compact scenery's 13-block blend clear.
        for (int x = (cx - 48) >> 4; x <= (cx + 48) >> 4; x++) {
            for (int z = (cz - 48) >> 4; z <= (cz + 48) >> 4; z++) {
                if (CompactSceneTerrain.reservedChunk(seed, x, z)) return false;
            }
        }
        for (int a = -32; a <= 32; a += 4) {
            for (int b = -28; b <= 28; b += 4) {
                int x = cx + (turns ? b : a), z = cz + (turns ? a : b);
                if (ProsperityTerrainProfile.chainRosterIndexAt(seed, x >> 2, z >> 2) != 2
                    || GTSRVoronoiRiverField.lakeAt(seed, x, z) < GTSRVoronoiRiverField.SANZU_BIOME_SHORE_MAX + .06D
                    || GTSRVoronoiRiverField.strengthAt(seed, x, z, 2) < 0D) return false;
            }
        }
        return true;
    }

    int rise(int x, int z) {
        if (Math.abs(x - cx) >= length || Math.abs(z - cz) >= length) return 0;
        int along = turns ? z - cz : x - cx;
        double cross = (turns ? x - cx : z - cz) - skew * along;
        double shoulder = Math.abs(along) / (double) length;
        double foot = Math.abs(cross - 2D * shoulder * shoulder);
        double lintel = Math.max(0D, 1D - Math.abs(along) / (double) span);
        double taper = smooth((1D - shoulder) * 2.4D);
        double width = 5D + 3D * taper - 2D * lintel;
        double face = smooth((width - foot) / (4D - 3D * lintel));
        double apron = 4D * smooth((width + 5D - foot) / 6D) * (1D - lintel);
        int rise = (int) Math.round(taper * (apron + face * (height + 3D * shoulder)));
        if (lintel == 0D) return rise;
        // A tapered lip can hang entirely below its neighbour's ceiling. Give the whole span a
        // common band of stone above the tallest opening and leave the outer mouth unobstructed.
        return rise < 8 ? 0 : Math.max(height, rise);
    }

    int opening(int x, int z, int rise) {
        int along = turns ? z - cz : x - cx;
        if (Math.abs(along) >= span) return 0;
        double u = along / (double) span;
        return Math.min(Math.max(0, rise - 5), (int) Math.round((height - 6D) * (1D - u * u)));
    }

    private static double smooth(double x) {
        double t = Math.max(0D, Math.min(1D, x));
        return t * t * (3D - 2D * t);
    }
}
