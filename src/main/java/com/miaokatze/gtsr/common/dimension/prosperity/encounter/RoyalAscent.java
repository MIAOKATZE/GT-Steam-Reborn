// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import net.minecraft.init.Blocks;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.dimension.framework.structure.StructureBuilder;
import com.miaokatze.gtsr.common.dimension.prosperity.ProsperityTerrainProfile;
import com.miaokatze.gtsr.common.dimension.prosperity.architecture.RoyalArchitecture;
import com.miaokatze.gtsr.common.dimension.prosperity.architecture.RuinsArchitecture;

/** West landing, split root gate and the stair cut through the heart of the tree. All rises face east. */
final class RoyalAscent {

    private static final int WATERLINE = ProsperityTerrainProfile.SEA_LEVEL - 1;
    static final int PIER_START = -104;
    static final int LAMP_X = -45, LAMP_Y = 7, LAMP_SIDE = 4, LAMP_META = 1;
    private static final int[] TATTERS = { 8, 6, 7, 4, 6 };

    private RoyalAscent() {}

    /** The first few boards and steps are below the saved tree base. Coordinates are relative to its block origin. */
    static boolean onLanding(double x, double y, double z) {
        if (x < PIER_START || x >= -87 || y < WATERLINE + 1) return false;
        int width = x < -97 ? 5 : 3;
        return z >= -width && z < width + 1;
    }

    static void place(StructureBuilder b, int ax, int az, int y0, int trunkH) {
        if (b.maxZ() < az - 15 || b.minZ() > az + 15) return;
        int start = Math.max(b.minX(), ax + PIER_START) - ax, end = Math.min(b.maxX(), ax + 95) - ax;
        for (int u = start; u <= end; u++) {
            int x = ax + u, y = floor(u, y0, trunkH);
            boolean rise = y > floor(u - 1, y0, trunkH);
            walk(b, x, y, az, u, rise);
            if (u <= -62) pier(b, x, y, az, u);
            if (u >= -61 && u <= -29) gate(b, x, y, az, u, y0);
            if (u >= -22 && u <= 18) gallery(b, x, y, az, u);
            if (u >= 30 && u < 92) bough(b, x, y, az, u);
            if (u >= -87 && u <= -18) conduit(b, x, az, y0, u, y);
        }
    }

    /** Level crossings at both intersections with the old spiral. Each flight ends on a full-block landing. */
    private static int floor(int u, int y0, int trunkH) {
        if (u <= -97) return WATERLINE;
        if (u <= -88) return WATERLINE + (u + 97) * (y0 - WATERLINE) / 9;
        if (u <= -62) return y0;
        if (u <= -50) return y0 + (u + 62) * 5 / 12;
        if (u <= -36) return y0 + 5;
        if (u <= -23) return y0 + 5 + Math.min(5, u + 36);
        if (u <= 19) {
            int run = u + 22;
            return y0 + 10 + 10 * (run / 14) + Math.min(10, run % 14 + 1);
        }
        if (u < 30) return y0 + 40;
        int run = u - 30, steps = Math.min(48, 12 * (run / 16) + Math.min(12, run % 16 + 1));
        return y0 + 40 + steps * (trunkH - 106) / 48;
    }

    private static void walk(StructureBuilder b, int x, int y, int az, int u, boolean rise) {
        boolean stone = u > -62 && u < 19;
        boolean crossing = u >= -28 && u <= -23 || u >= 19 && u < 30;
        int radius = u <= -98 ? 5 : u <= -62 ? 3 : u <= -29 ? 5 : 4;
        for (int v = -radius; v <= radius; v++) {
            int z = az + v, edge = Math.abs(v);
            if (z < b.minZ() || z > b.maxZ()) continue;
            // Torn planking only reaches the outer stringer. Keep all five central files intact.
            if (v == -3 && u >= -81 && u <= -76 || v == 3 && u >= -71 && u <= -69) continue;
            int head = u >= -22 && u <= 18 ? 10 - Math.max(0, edge - 1) : 5;
            for (int h = 1; h <= head; h++) b.setBlock(x, y + h, z, Blocks.air, 0, 2);
            b.setBlock(x, y - 1, z, BlocksGTSR.prosperityZenithLog, 4, 2);
            String material;
            if (rise) material = stone ? "rootstone_stairs" : "heartwood_stairs";
            else if (edge == 2 && u > -62) {
                // Recess lanterns into the bronze borders only on landings. Keep every stair tread intact.
                material = switch (u) {
                    case -58, -48, -38, -30, -24, 20, 28 -> "amber_lattice";
                    default -> "patina_mosaic";
                };
            } else if (edge == radius || u % 8 == 0 && !stone) material = "oathwood";
            else material = stone ? "rootstone" : "heartwood";
            royal(b, x, y, z, material);
            if (edge == 4 && !crossing && u >= -22 && u < 92) royal(b, x, y + 1, z, "root_fence");
        }
    }

    private static void pier(StructureBuilder b, int x, int y, int az, int u) {
        if (u == -87 || u == -65) pennant(b, x, y, az, u == -87 ? -1 : 1, 4, 10);
        for (int side = -1; side <= 1; side += 2) {
            if (u == -87 && side < 0) continue; // The first mast itself carries the railing.
            int z = az + side * 4;
            if ((u + 101) % 9 == 0) {
                for (int h = WATERLINE - 28; h <= y + 1; h++) b.setBlock(x, h, z, BlocksGTSR.prosperityZenithLog, 0, 2);
                royal(b, x, y + 2, z, u == -74 && side < 0 ? "heartwood_slab" : "amber_lattice");
                for (int j = 0; j <= 3; j++) b.setBlock(x, y - 2, z - side * j, BlocksGTSR.prosperityZenithLog, 8, 2);
            } else if (side < 0 && u >= -81 && u <= -76) {
                // A narrow stringer catches each drop in the drowned planks and ends at the broken pile.
                int h = WATERLINE - (u + 81) / 2;
                for (int j = 0; j < 3; j++) b.setBlock(x, h, z - j, BlocksGTSR.prosperityZenithLog, 8, 2);
                if (u == -80 || u == -78) b.setBlock(x, h - 1, z, BlocksGTSR.prosperityZenithLog, 4, 2);
            } else if (side < 0 && u == -75) {
                b.setBlock(x, WATERLINE - 2, z, BlocksGTSR.prosperityZenithLog, 4, 2);
            } else if (u < -98 || u > -91 && u < -83 || u > -69) {
                royal(b, x, y, z, "heartwood");
                royal(b, x, y + 1, z, "root_fence");
            }
        }
    }

    /** Charcoal standards with a forked ochre oath mark. Staggered hems leave the cross-tree visible. */
    private static void pennant(StructureBuilder b, int x, int y, int az, int side, int post, int height) {
        for (int h = -2; h <= height + 1; h++)
            b.setBlock(x, y + h, az + side * post, BlocksGTSR.prosperityZenithLog, 0, 2);
        for (int j = 0; j < 5; j++) {
            int z = az + side * (post + j + 1);
            b.setBlock(x, y + height, z, BlocksGTSR.prosperityZenithLog, 8, 2);
            int length = TATTERS[side < 0 ? j : 4 - j];
            for (int k = 1; k <= length; k++) {
                boolean fork = k >= 2 && k <= 4 && Math.abs(j - 2) == 4 - k || k == 5 && j == 2;
                b.setBlock(x, y + height - k, z, Blocks.wool, fork ? 12 : 7, 2);
            }
        }
    }

    private static void gate(StructureBuilder b, int x, int y, int az, int u, int y0) {
        int depth = Math.abs(u + 43);
        for (int side = -1; side <= 1; side += 2) {
            // Twin roots swell out of the stair cheeks, overgrow the lintel and bury into the trunk.
            int t = u + 61, root = t < 12 ? 4 + t / 3 : 8 + (t - 12) / 4;
            int ridge = y0 + Math.min(t * 3 / 4, 40 - t) + (side < 0 ? 1 : -1);
            for (int j = -2; j <= 2; j++) {
                int z = az + side * (root + j);
                int top = ridge - Math.abs(j) * 2;
                for (int h = y0 - 5; h <= top; h++)
                    b.setBlock(x, h, z, BlocksGTSR.prosperityZenithLog, h >= top - 1 ? 4 : 0, 2);
                if (j == -1 && t % 5 < 3) royal(b, x, top + 1, z, "crown_fern");
            }
            if (depth <= 2) {
                for (int j = 5; j <= 8; j++) {
                    int z = az + side * j;
                    for (int h = -6; h < 13; h++)
                        royal(b, x, y + h, z, h < 3 || h == 10 ? "rootstone" : j == 6 ? "oathwood" : "heartwood");
                    if (depth == 2 && j == 6) {
                        ruins(b, x, y + 4, z, "oath_inscription", 0);
                        royal(b, x, y + 7, z, "amber_lattice");
                    }
                }
            }
            if (u == -46) pennant(b, x, y, az, side, 7, side < 0 ? 14 : 11);
            if (u == -52 || u == -36) {
                for (int h = -3; h <= 2; h++) royal(b, x, y + h, az + side * 4, "rootstone");
                royal(b, x, y + 3, az + side * 4, "amber_lattice");
                royal(b, x, y + 4, az + side * 4, "heartwood_slab");
            }
        }
        if (depth > 2) return;
        for (int v = -10; v <= 10; v++) {
            int edge = Math.abs(v), z = az + v;
            int arch = 12 - Math.max(0, edge - 1);
            if (edge < 5) for (int h = arch; h < 13; h++) royal(b, x, y + h, z, "oathwood");
            b.setBlock(x, y + 13, z, BlocksGTSR.prosperityZenithLog, 8, 2);
            if (v > 5 && depth == 2) continue;
            int peak = 3 - Math.min(3, edge / 2);
            for (int k = 0; k <= peak; k++) royal(b, x, y + 14 + k, z, k == peak ? "crownwood" : "heartwood");
            if (depth == 2 && edge <= 2) royal(b, x, y + 13 + edge, z, "patina_mosaic");
        }
        if (u == -43) pendant(b, x, y + 12, az);
        if (u >= LAMP_X && u <= LAMP_X + 2) {
            for (int side = -1; side <= 1; side += 2) {
                int z = az + side * LAMP_SIDE;
                if (z < b.minZ() || z > b.maxZ()) continue;
                int lamp = y0 + LAMP_Y;
                if (u == LAMP_X) {
                    royal(b, x, lamp - 1, z, "rootstone");
                    ruins(b, x, lamp, z, "amber_lamp", LAMP_META);
                }
                for (int room = 0; room < ForgottenLakeEncounterStructure.PLATFORM_COUNT; room++) {
                    int start = barStart(room);
                    if (u < start || u > start + 1) continue;
                    b.setBlock(x, lamp + room + 1, z, RoyalArchitecture.get("patina_mosaic"), LAMP_META, 2);
                }
            }
        }
    }

    private static int barStart(int room) {
        return LAMP_X + (room & 1);
    }

    /** Each two-block rung records its own room. Only the saved guard ledger authorizes travel. */
    static void lightBar(World world, int ax, int az, int y0, int room, int cx, int cz) {
        int start = ax + barStart(room), y = y0 + LAMP_Y + room + 1;
        for (int x = start; x <= start + 1; x++) for (int side = -1; side <= 1; side += 2) {
            int z = az + side * LAMP_SIDE;
            if (cx != Integer.MIN_VALUE && (x >> 4 != cx || z >> 4 != cz)) continue;
            if (world.blockExists(x, y, z) && world.getBlock(x, y, z) == RoyalArchitecture.get("patina_mosaic")
                && world.getBlockMetadata(x, y, z) == LAMP_META)
                world.setBlock(x, y, z, RoyalArchitecture.get("amber_lattice"), 0, 2);
        }
    }

    /** The supply pipe connects elbow to elbow, even when the walking stair rises in a different chunk. */
    private static void conduit(StructureBuilder b, int x, int az, int y0, int u, int floorY) {
        int z = az + 6;
        int h = u < -57 ? y0 + 1 : u < -38 ? y0 + 6 : y0 + 8;
        int bottom = u == -87 ? WATERLINE - 3 : u == -57 ? y0 + 1 : u == -38 ? y0 + 6 : h;
        for (int y = bottom; y <= h; y++) ruins(b, x, y, z, u == -73 || u == -48 ? "steam_valve" : "pressure_pipe", 4);
        if (u % 8 == 0) {
            for (int y = WATERLINE - 1; y < h; y++) royal(b, x, y, z, "rootstone");
            // At the high elbow, seat a short brace on the stair cheek instead of crossing the steps.
            int beamY = Math.min(h - 2, floorY + 1), reach = beamY > floorY ? 1 : 3;
            for (int j = 1; j <= reach; j++) b.setBlock(x, beamY, z - j, BlocksGTSR.prosperityZenithLog, 8, 2);
        }
    }

    private static void gallery(StructureBuilder b, int x, int y, int az, int u) {
        int span = (u + 22) % 14;
        for (int side = -1; side <= 1; side += 2) {
            int z = az + 4 * side;
            if (span < 10) {
                if (span == 3 || span == 8) royal(b, x, y + 2, z, "amber_lattice");
                else royal(b, x, y + 2, z, "oath_fence");
                continue;
            }
            for (int h = 0; h < 8; h++) royal(b, x, y + h, z, h <= 1 ? "rootstone" : "oathwood");
            if (span == 11) ruins(b, x, y + 3, z, "oath_inscription", 0);
            for (int j = 1; j <= 3; j++) royal(b, x, y + 4 + j, z - j * side, "crownwood");
            // Tie the middle corbel to the post without lowering the arch over the walking lane.
            royal(b, x, y + 6, z - side, "oathwood");
        }
        if (span < 10) return;
        for (int v = -6; v <= 6; v++) b.setBlock(x, y + 8, az + v, BlocksGTSR.prosperityZenithLog, 8, 2);
        if (span == 11) pendant(b, x, y + 8, az);
    }

    private static void pendant(StructureBuilder b, int x, int y, int z) {
        for (int k = 1; k <= 2; k++) ruins(b, x, y - k, z, "suspended_chain", 0);
        royal(b, x, y - 3, z, "amber_lattice");
    }

    private static void bough(StructureBuilder b, int x, int y, int az, int u) {
        int span = (u - 30) % 16;
        for (int side = -1; side <= 1; side += 2) {
            int z = az + side * 4;
            int depth = 2 + Math.min(span, 16 - span) / 2;
            for (int h = 2; h <= depth + 1; h++) b.setBlock(x, y - h, z - side, BlocksGTSR.prosperityZenithLog, 4, 2);
            if (span == 6 || span == 13) {
                for (int j = 0; j <= 6; j++) b.setBlock(x, y - 2, az + side * j, BlocksGTSR.prosperityZenithLog, 8, 2);
                royal(b, x, y + 1, z, "oathwood");
                royal(b, x, y + 2, z, "amber_lattice");
                royal(b, x, y + 3, z, "heartwood_slab");
            }
            if (span >= 5 && span <= 9) b.setBlock(x, y - depth, z, BlocksGTSR.prosperityJadeLeaves, 0, 2);
        }
    }

    private static void royal(StructureBuilder b, int x, int y, int z, String id) {
        b.setBlock(x, y, z, RoyalArchitecture.get(id), 0, 2);
    }

    private static void ruins(StructureBuilder b, int x, int y, int z, String id, int meta) {
        b.setBlock(x, y, z, RuinsArchitecture.get(id), meta, 2);
    }
}
