// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.List;

import net.minecraft.init.Blocks;

import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.dimension.framework.structure.StructureBuilder;
import com.miaokatze.gtsr.common.dimension.prosperity.architecture.RoyalArchitecture;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.BranchBeeSpawner;

/** Two broken boughs, outside the drill yards and inside the return bridges respectively. */
public final class RoyalApiaries {

    private static final int OUTER = 147, INNER = 78;

    private RoyalApiaries() {}

    private static double radius(int r, double angle) {
        return r + 3 * Math.sin(5 * angle) + 2 * Math.sin(11 * angle);
    }

    /** Leave the eastern approach and the fifth-to-sixth room crossing open at their respective heights. */
    private static double gap(int r) {
        return r == OUTER ? .10 : .32;
    }

    private static double split(int r) {
        return r == OUTER ? 0 : -.75 * Math.PI;
    }

    /** Bend each seed's original tips around the break without changing the persisted cage and loot ordinals. */
    public static void align(List<int[]> tips, int ax, int az, int y0, int trunkH) {
        for (int[] p : tips) {
            int dx = p[0] - ax, dz = p[2] - az;
            int r = dx * dx + dz * dz > 115 * 115 ? OUTER : INNER;
            double a = Math.IEEEremainder(Math.atan2(dz, dx) - split(r), 2 * Math.PI);
            double margin = gap(r) + 7D / r;
            double angle = split(r) + a + Math.copySign(margin * (1 - Math.abs(a) / Math.PI), a);
            double reach = radius(r, angle);
            p[0] = ax + (int) Math.round(reach * Math.cos(angle));
            p[1] = y0 + (r == OUTER ? 82 : trunkH - 24) + 1;
            p[2] = az + (int) Math.round(reach * Math.sin(angle));
        }
    }

    static void place(StructureBuilder b, int ax, int az, int y0, int trunkH, List<int[]> tips) {
        // The west landing is 6 full turns + 10. The north landing is 9 turns, ten blocks past the corner.
        int lower = y0 + 82, upper = y0 + trunkH - 24;
        spur(b, ax, az, true, lower, lower, OUTER);
        spur(b, ax - 14, az, false, y0 + 108, upper, INNER);
        bough(b, ax, az, lower, OUTER);
        bough(b, ax, az, upper, INNER);
        for (int i = 0; i < tips.size(); i++) {
            int[] p = tips.get(i);
            if (p[0] + 6 < b.minX() || p[0] - 6 > b.maxX() || p[2] + 6 < b.minZ() || p[2] - 6 > b.maxZ()) continue;
            landing(b, p[0], p[1], p[2], i);
        }
    }

    private static void spur(StructureBuilder b, int ax, int az, boolean west, int start, int end, int length) {
        if (west ? az + 2 < b.minZ() || az - 2 > b.maxZ() : ax + 2 < b.minX() || ax - 2 > b.maxX()) return;
        for (int d = 28; d <= length; d++) {
            int rise = Math.min(end - start, (d - 28) / 2);
            boolean stair = d > 28 && d % 2 == 0 && (d - 28) / 2 <= end - start;
            int y = start + rise;
            for (int side = -2; side <= 2; side++) {
                int x = ax + (west ? -d : side), z = az + (west ? side : -d);
                if (!inside(b, x, z)) continue;
                if (Math.abs(side) == 2) {
                    if (d % 16 == 12) {
                        put(b, x, y, z, "heartwood");
                        put(b, x, y + 1, z, "root_fence");
                        put(b, x, y + 2, z, "amber_lattice");
                        put(b, x, y + 3, z, "oath_flower");
                    }
                    continue;
                }
                b.setBlock(x, y - 1, z, BlocksGTSR.prosperityZenithLog, west ? 4 : 8, 2);
                if (stair) b.setBlock(x, y, z, RoyalArchitecture.get("zenith_log_stairs"), 3, 2);
                else put(b, x, y, z, side == 0 ? "heartwood" : "crownwood");
                clear(b, x, y + 1, z, 4);
            }
        }
    }

    private static void bough(StructureBuilder b, int ax, int az, int y, int r) {
        int minX = Math.max(b.minX(), ax - r - 8), maxX = Math.min(b.maxX(), ax + r + 8);
        int minZ = Math.max(b.minZ(), az - r - 8), maxZ = Math.min(b.maxZ(), az + r + 8);
        int near = (r - 8) * (r - 8), far = (r + 8) * (r + 8);
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            int dx = x - ax, dz = z - az, rr = dx * dx + dz * dz;
            if (rr < near || rr > far) continue;
            double a = Math.atan2(dz, dx);
            if (Math.abs(Math.IEEEremainder(a - split(r), Math.PI * 2)) < gap(r)) continue;
            double offset = Math.abs(Math.sqrt(rr) - radius(r, a));
            if (offset > 2.8) continue;
            if (offset > 1.9) {
                b.setBlock(x, y - 1, z, BlocksGTSR.prosperityJadeLeaves, 0, 2);
                continue;
            }
            b.setBlock(x, y - 1, z, BlocksGTSR.prosperityZenithLog, Math.abs(dx) > Math.abs(dz) ? 8 : 4, 2);
            put(b, x, y, z, offset > 1.1 ? "crownwood" : (dx + dz) % 23 == 0 ? "amber_lattice" : "heartwood");
            clear(b, x, y + 1, z, 3);
        }
    }

    private static void landing(StructureBuilder b, int cx, int y, int cz, int index) {
        boolean hive = index < BranchBeeSpawner.COUNT;
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
            int x = cx + dx, z = cz + dz, rr = dx * dx + dz * dz;
            if (!inside(b, x, z) || rr > (hive ? 27 : 15)) continue;
            b.setBlock(x, y - 2, z, BlocksGTSR.prosperityZenithLog, Math.abs(dx) > Math.abs(dz) ? 4 : 8, 2);
            put(b, x, y - 1, z, rr <= 4 ? "oathwood" : rr > 16 ? "crownwood" : "heartwood");
            clear(b, x, y, z, hive ? 5 : 3);
            if (rr > 10 && (dx * 5 + dz * 7 + index) % 4 == 0)
                put(b, x, y, z, (dx + index) % 2 == 0 ? "oath_flower" : "crown_fern");
            if (!hive) continue;
            if (rr >= 16) {
                int fall = 1 + Math.floorMod(dx * 3 + dz + index, 6);
                for (int h = 3; h <= fall + 2; h++) b.setBlock(x, y - h, z, BlocksGTSR.prosperityJadeLeaves, 0, 2);
            }
            // One broken upriver post and a surviving lintel. The comb hangs clear of the cage and chest lids.
            if (dx == 2 && Math.abs(dz) == 3) {
                int height = (dz > 0) == (index % 2 == 0) ? 5 : 1;
                for (int h = 0; h <= height; h++) put(b, x, y + h, z, h == 1 ? "amber_lattice" : "oathwood");
            }
            if (dx == 2 && Math.abs(dz) <= 3) b.setBlock(x, y + 5, z, BlocksGTSR.prosperityZenithLog, 8, 2);
            int cell = Math.abs(dx - 2) + Math.abs(dz);
            if (cell <= 1) put(b, x, y + 4, z, cell == 0 || dx == 2 ? "amber_lattice" : "amber_pane");
            if (cell == 0) put(b, x, y + 3, z, "amber_lattice");
        }
    }

    private static boolean inside(StructureBuilder b, int x, int z) {
        return x >= b.minX() && x <= b.maxX() && z >= b.minZ() && z <= b.maxZ();
    }

    private static void put(StructureBuilder b, int x, int y, int z, String id) {
        b.setBlock(x, y, z, RoyalArchitecture.get(id), 0, 2);
    }

    private static void clear(StructureBuilder b, int x, int y, int z, int height) {
        for (int h = 0; h < height; h++) b.setBlock(x, y + h, z, Blocks.air, 0, 2);
    }
}
