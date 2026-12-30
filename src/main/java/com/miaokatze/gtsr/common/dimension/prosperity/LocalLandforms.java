// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity;

import static com.miaokatze.gtsr.common.dimension.prosperity.TerrainVariants.s01;

import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;

/** Broken rims, tilted ridges and eroded stone stacks around open patches of dry ground. */
final class LocalLandforms {

    // Share the footprint grid of the wind arches. Each site dies away before its cell ends.
    private static final int CELL = 160;
    private static final ThreadLocal<ProsperityTerrainProfile.RegionCache<LocalLandforms>> SITES = ThreadLocal
        .withInitial(() -> new ProsperityTerrainProfile.RegionCache<>(CELL, 16, LocalLandforms::survey));

    private final int cx, cz, kind;
    private final double cos, sin, scale, bias, spread;

    LocalLandforms(int cx, int cz, int kind, long hash) {
        this.cx = cx;
        this.cz = cz;
        this.kind = kind;
        double angle = (hash >>> 16 & 255) * (Math.PI / 128D);
        cos = Math.cos(angle);
        sin = Math.sin(angle);
        scale = .83D + (hash >>> 24 & 31) / 96D;
        bias = (hash >>> 32 & 31) / 15.5D - 1D;
        spread = .83D + (hash >>> 40 & 31) / 110D;
    }

    private static LocalLandforms survey(long seed, int ox, int oz) {
        long h = GTSRWorldgenHash.splitmix64(GTSRWorldgenHash.cellSeed(seed, ox, oz, 0x42555454L));
        if (WindArch.at(seed, ox, oz) != null) return null;
        int x = ox + 57 + (int) ((h >>> 2 & 63) * 46 / 64);
        int z = oz + 57 + (int) ((h >>> 8 & 63) * 46 / 64);
        int kind = ProsperityTerrainProfile.chainRosterIndexAt(seed, x >> 2, z >> 2);
        if (kind < 0 || kind > 2) return null;
        // Reject a whole site near a protected footprint, rather than cutting it along a chunk boundary.
        for (int a = x - 48; a <= x + 48; a += 16) {
            for (int b = z - 48; b <= z + 48; b += 16) {
                int roster = ProsperityTerrainProfile.chainRosterIndexAt(seed, a >> 2, b >> 2);
                if (roster < 0 || roster > 2
                    || GTSRVoronoiRiverField.lakeAt(seed, a, b) < GTSRVoronoiRiverField.SANZU_BIOME_SHORE_MAX + .03D
                    || GTSRVoronoiRiverField.strengthAt(seed, a, b, roster) < 0D
                    || DeepValley.contains(seed, a, b)
                    || CompactSceneTerrain.reservedChunk(seed, a >> 4, b >> 4)) return null;
            }
        }
        return new LocalLandforms(x, z, kind, h);
    }

    static int heightAt(long seed, int x, int z, int roster, int y) {
        if (roster < 0 || roster > 2) return y;
        LocalLandforms site = SITES.get()
            .at(seed, x, z);
        if (site == null) return y;
        int dx = x - site.cx, dz = z - site.cz;
        if (dx * dx + dz * dz >= 44 * 44) return y;
        int rise = site.rise(seed, dx, dz);
        if (rise == 0 || GTSRVoronoiRiverField.lakeAt(seed, x, z) < GTSRVoronoiRiverField.SANZU_BIOME_SHORE_MAX
            || GTSRVoronoiRiverField.strengthAt(seed, x, z, roster) < 0D
            || DeepValley.contains(seed, x, z)) return y;
        return y + rise;
    }

    int rise(long seed, int dx, int dz) {
        double warp = GTSRWorldgenHash.valueNoise(seed ^ 0x52494D53L, (cx + dx) / 16D, (cz + dz) / 16D);
        double u = dx * cos + dz * sin;
        double v = (dz * cos - dx * sin) * spread;
        double r = Math.sqrt(dx * dx + dz * dz);
        double edge = s01((44D - r) / 12D);
        double h;
        if (kind == 0) {
            // An open crescent wraps a sunken meadow. One long arm advances past the mouth of the basin.
            double d = Math.sqrt(u * u + 1.52D * v * v) + 3D * warp;
            double cleft = s01((19D + bias * v * .65D - u) / 17D);
            double rim = s01((13D - Math.abs(d - 27D)) / 11D);
            double step = s01((d - 17D) / 4D) * s01((29D - d) / 4D);
            h = (rim * (12D + 4D * warp) + 5D * step) * cleft - 6D * s01((20D - d) / 10D);
        } else if (kind == 1) {
            // Broken, staggered ribs leave a pair of winding gullies between the rocky crests.
            double p = v + warp * 4D + u * u * bias / 98D;
            double spine = rib(u, p, 30D);
            double north = rib(u + 12D, p + 17D + u * .17D, 21D);
            double south = rib(u - 10D, p - 18D + u * .10D, 23D);
            h = Math.max(spine, Math.max(north * .71D, south * .82D)) * (23D + 4D * warp);
        } else {
            // Outliers share a low foot, with routes between the individual hard caps.
            double p = u + 2D * warp + bias * .25D * v, q = v - 1.4D * warp;
            double pair = Math.max(stack(p + 10D, q + 6D, 11D), .76D * stack(p - 12D, q + 14D, 9D));
            double flank = Math.max(.52D * stack(p + 18D, q - 14D, 8D), .88D * stack(p - 9D, q - 10D - 5D * bias, 11D));
            h = 4D * s01((38D - r + 4D * warp) / 15D) + (21D + 3D * bias) * Math.max(pair, flank);
        }
        return (int) Math.round(edge * scale * h);
    }

    private static double rib(double u, double v, double length) {
        return s01((length - Math.abs(u)) / 16D) * s01((10D - Math.abs(v)) / 9D);
    }

    private static double stack(double u, double v, double width) {
        double d = Math.sqrt(u * u + 1.22D * v * v) / width;
        return .35D * s01((1.6D - d) / .9D) + .65D * s01((.89D - d) / .58D);
    }
}
