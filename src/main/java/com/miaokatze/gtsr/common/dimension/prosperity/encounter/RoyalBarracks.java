// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.framework.structure.StructureBuilder;
import com.miaokatze.gtsr.common.dimension.prosperity.architecture.RoyalArchitecture;

/** V4 interiors on the existing branch decks. Local +u points out of the tree, +v towards the next room. */
final class RoyalBarracks {

    // Shield, crossed blades, ranks and a forked standard. Spaces retain the living wall.
    private static final String[][] INLAYS = { { "CCCC", "CPPC", " CC " }, { "P  P", " CC ", "P  P" },
        { "C  C", "C  C", "PPPP" }, { "CCCC", " PP ", "P  P" } };

    private final StructureBuilder builder;
    private final int room, y;
    private int x, z;

    private RoyalBarracks(StructureBuilder builder, int room, int y) {
        this.builder = builder;
        this.room = room;
        this.y = y;
    }

    static void place(StructureBuilder b, int ax, int az, int y0, int trunkH) {
        for (int room = 0; room < ForgottenLakeEncounterStructure.PLATFORM_COUNT; room++) {
            int[] p = ForgottenLakeEncounterStructure.platform(ax, az, y0, trunkH, room);
            int reach = room == 7 ? 53 : 32;
            int x0 = Math.max(p[0] - reach, b.minX()), x1 = Math.min(p[0] + reach, b.maxX());
            int z0 = Math.max(p[2] - reach, b.minZ()), z1 = Math.min(p[2] + reach, b.maxZ());
            if (x0 > x1 || z0 > z1) continue;
            RoyalBarracks hall = new RoyalBarracks(b, room, p[1]);
            double angle = room * Math.PI / 4, cos = Math.cos(angle), sin = Math.sin(angle);
            // Match the original spoke's bowed profile at the far end of the new landing.
            int join = room == 7 ? 40 : 25;
            double t = join / (112 - (room % 2 == 0 ? 24 : Math.sqrt(1152)));
            int base = ForgottenLakeEncounterStructure.branchBase(y0, p[1], room);
            int rise = (int) Math.round(2 * Math.sin(Math.PI * t) - t * (p[1] - base));
            // Inverse rotation keeps the diagonal floors and the second pair of yard doors continuous.
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                int dx = x - p[0], dz = z - p[2];
                hall.x = x;
                hall.z = z;
                int u = (int) Math.round(dx * cos + dz * sin), v = (int) Math.round(dz * cos - dx * sin);
                if (room == 7 && u >= -67 && u <= -58 && v >= 3 && v <= 6 && p[1] - base <= 2)
                    hall.underGallery(-u, base);
                else if (room > 0 && u <= -16 && u >= -join && v >= 0) hall.elbow(-u, v, rise);
                else hall.column(u, v);
            }
            gate(
                signal(ax, az, y0, trunkH, room),
                room,
                (x, y, z, before, meta, after) -> {
                    if (x >= x0 && x <= x1 && z >= z0 && z <= z1) b.setBlock(x, y, z, before, meta, 2);
                });
        }
    }

    /** The highest three branch profiles meet the gallery braces. Keep the ring beam at deck + 4 intact. */
    private void underGallery(int distance, int base) {
        int floor = base - y + (distance < 64 && base < y ? 2 : 1);
        boolean slab = distance == 64 && base < y;
        put(floor, "heartwood");
        if (slab) put(floor + 1, "heartwood_slab");
        for (int h = floor + (slab ? 2 : 1); h <= 3; h++) builder.setBlock(x, y + h, z, Blocks.air, 0, 2);
    }

    /** Half slabs span the diagonal rise. The last spoke passes below the first span of the west procession. */
    private void elbow(int distance, int v, int rise) {
        int bend = Math.min(distance - 16, Math.max(6, Math.min(8, distance - 23)));
        if (Math.abs(v - bend) > 2) return;
        int half = room == 7 ? ramp(-1, distance - 17) + ramp(rise + 1, distance - 33) : ramp(rise, distance - 17);
        int floor = Math.floorDiv(half, 2);
        shaft(floor - 2, floor - 1, "heartwood");
        put(floor, v == bend ? "crownwood" : "oathwood");
        boolean slab = (half & 1) != 0;
        if (slab) put(floor + 1, "heartwood_slab");
        for (int h = slab ? 2 : 1; h <= 3; h++) builder.setBlock(x, y + floor + h, z, Blocks.air, 0, 2);
    }

    private static int ramp(int rise, int run) {
        return Integer.signum(rise) * Math.min(2 * Math.abs(rise), Math.max(0, run));
    }

    private void put(int h, String material) {
        builder.setBlock(x, y + h, z, RoyalArchitecture.get(material), 0, 2);
    }

    private void shaft(int bottom, int top, String material) {
        for (int h = bottom; h <= top; h++) put(h, material);
    }

    private void clear(int top) {
        for (int h = 1; h <= top; h++) builder.setBlock(x, y + h, z, Blocks.air, 0, 2);
    }

    private void column(int u, int v) {
        int a = Math.abs(v);
        // Keep the hanging stairs, their first rise and the yard cache (0,-25) outside the new work.
        if (a >= 21 && u <= 0) return;
        boolean hall = u >= -9 && u <= 12 && a <= 9;
        boolean porch = u >= -17 && u <= -10 && v >= -9 && v <= 3;
        boolean aisle = u >= 3 && u <= 8 && a >= 10 && a <= 20;
        boolean flank = room / 2 == 2 && u >= -7 && u <= -3 && a >= 10 && a <= 20;
        if (hall || porch || aisle || flank) {
            // The rising radial branch can otherwise leave a whole block on the inside of the turn.
            clear(hall && u >= 11 && a == 7 ? 3 : 5);
            if (aisle || flank || porch) put(-1, "heartwood");
            String wood = a == 9 || u == -9 || u == 12 ? "oathwood" : "heartwood";
            if (u == 5 || flank && u == -5 || v == -7 && u <= 5 || u == -15 && v >= -7 && v <= 0)
                wood = "patina_mosaic";
            if (v == 0 && u < 0) wood = "crownwood";
            if (u == 5 && (a == 6 || a == 14 || a == 19) || v == -7 && (u == -15 || u == -9) || u == 0 && v == 0)
                wood = "amber_lattice";
            put(0, wood);
        }
        if (room % 2 == 1) {
            // Back diagonal lintels with a second course so their lamps stay seated when the gate opens.
            if (u == -11 && a == 4) jamb(6);
            if (u == -9 && v >= -10 && v <= 4) put(6, "oathwood");
            if (a == 14 && (u >= 2 && u <= 9 || room == 5 && u >= -8 && u <= -2)) put(7, "oathwood");
            // The original shelf skips u=12 at |v|=7. Turn the cap around the back of the storage post.
            if (a == 8 && (u == 12 || u == 13)) put(4, "heartwood_slab");
        }
        if (u == -10 && v >= -10 && v <= 4) {
            if (v == -10 || v == -4 || v == 4 || a == 3 && room % 2 == 0) jamb(6);
            else if (v < -4) {
                put(5, v == -7 ? "amber_lattice" : "crownwood");
                put(6, "oathwood");
            } else {
                clear(10);
                put(5, "oathwood");
                put(6, "crownwood");
                if (v == 0) shaft(7, 10, "oathwood");
            }
        }
        if (a == 15 && u >= 2 && u <= 9) {
            if (u == 2 || u == 9) jamb(7);
            else {
                // One to four inset lights count the tiers from either end of the bridge.
                boolean light = u >= 4 && u <= 4 + room / 2 || room == 7 && u == 8;
                put(6, light ? "amber_lattice" : "crownwood");
                put(7, "oathwood");
            }
        }
        if (u >= 1 && u <= 8 && a >= 21 && a <= 24) {
            // An inlaid elbow points from the landing into the room and back out to the next stair.
            if (a == 23 && u <= 5 || u == 5 && a < 23) put(0, "patina_mosaic");
            if (a == 23 && u == (v < 0 ? 5 : 1)) put(0, "amber_lattice");
        }
        if (u >= 14 && u <= 15 && a <= 7) rackArch(u, v);
        if (u == -10 && (v >= 6 && v <= 11 || v >= -14 && v <= -11)) leafWall(v);
        switch (room / 2) {
            case 0 -> watch(u, v);
            case 1 -> armory(u, v);
            case 2 -> muster(u, v);
            case 3 -> oath(u, v);
        }
    }

    /** Seat the arch on the two storage posts. Keep the back course intact across the chipped face. */
    private void rackArch(int u, int v) {
        int a = Math.abs(v);
        int low = a < 3 ? 9 : Math.min(8, 12 - a);
        if (a == 7 && u == 14) low--; // Replace only the half-block cap on each original post.
        int high = a >= 6 ? 8 : a == 5 ? 9 : 10;
        boolean chipped = u == 14 && (v > 0) == (room % 2 == 0);
        if (chipped && (a == 3 || a == 4)) low++;
        if (chipped && a == 2) high--;
        shaft(low, high, u == 14 ? "oathwood" : "heartwood");
        if (u == 14 && (a == 0 || a == 6)) put(low, "crownwood");
    }

    /** Inset timber and stone only in the existing leaf screen. The short end retains a broken lintel. */
    private void leafWall(int v) {
        if (v == -14 || v == -11 || v == 6 || v == 11) {
            shaft(0, 1, "rootstone");
            shaft(2, v == -14 ? 3 : v == 11 ? 4 : 5, "oathwood");
        } else if (v < 0) {
            put(4, "heartwood");
            if (v == -13) put(3, "crownwood");
        } else {
            for (int h = 2; h <= 4; h++) {
                char mark = INLAYS[room / 2][4 - h].charAt(v - 7);
                if (mark != ' ') put(h, mark == 'C' ? "crownwood" : "patina_mosaic");
            }
        }
    }

    private void jamb(int height) {
        shaft(-2, 1, "rootstone");
        shaft(2, height, "oathwood");
        put(4, "amber_lattice");
        put(height + 1, "heartwood_slab");
    }

    /** A broken shield screen faces the first side door. The next screen turns to face the incoming stair. */
    private void watch(int u, int v) {
        int a = Math.abs(v);
        boolean screen = room == 0 ? u == -3 && v >= -8 && v <= -3 : v == -4 && u >= 1 && u <= 7;
        if (screen) {
            int i = room == 0 ? v + 8 : 7 - u;
            put(1, "rootstone");
            put(2, i % 3 == 0 ? "patina_mosaic" : "oathwood");
            if (i < 4) put(3, i == 1 ? "crownwood" : "heartwood_slab");
        }
        if (a == 27 && u >= 2 && u <= 8) {
            int height = 2 + (u & 1) + (v > 0 ? room : 1 - room);
            shaft(1, height, u == 5 ? "patina_mosaic" : "oathwood");
            put(height + 1, u == 5 ? "amber_lattice" : "heartwood_slab");
        }
        if (a == 26 && (u == 2 || u == 8)) shaft(1, 2, "rootstone");
    }

    /** Cantilevers carry bound timbers into the hall. One chain is broken over the empty loading cradle. */
    private void armory(int u, int v) {
        int a = Math.abs(v);
        if (a >= 3 && a <= 5 && u >= -6 && u <= 3) {
            if (u == -6 && a != 4) jamb(8);
            if (a == 4) {
                shaft(7, 8, "oathwood");
                if (u <= -3) shaft(10 + u, Math.min(7, 11 + u), "heartwood");
                if (u == -2 || u == 2) shaft(5, 6, "oath_fence");
                if (u >= -2 && u <= 2) put(4, Math.abs(u) == 2 ? "patina_mosaic" : "crownwood");
            }
            if (u == -6) put(8, "heartwood");
            if (u >= -5 && u <= -3 && a == 3 && (v > 0) == (room == 2)) {
                put(1, "rootstone");
                put(2, "heartwood_slab");
            }
        }
        if (a < 21 || a > 26 || u < 3 || u > 11) return;
        boolean broken = (v < 0) == (room == 2);
        if (u == 11 && (a == 22 || a == 25)) jamb(9);
        if (u == 11 && a >= 22 && a <= 25) put(9, "crownwood");
        if (a == 23 || a == 24) {
            put(9, u == 3 ? "amber_lattice" : "oathwood");
            if (u >= 8) shaft(16 - u, Math.min(8, 17 - u), "heartwood");
            if (u == 4 || u == 7) shaft(broken ? 7 : 5, 8, "oath_fence");
            if (!broken && u >= 4 && u <= 7) put(4, u % 3 == 1 ? "patina_mosaic" : "heartwood");
        }
        if (broken && a == 26 && u >= 5 && u <= 9) {
            put(1, "heartwood");
            if (u == 6 || u == 9) put(2, "patina_mosaic");
        }
    }

    /** Two open courts, two through lanes, staggered breastworks and a crossing picked out underfoot. */
    private void muster(int u, int v) {
        int a = Math.abs(v);
        if (Math.abs(u) <= 5 && Math.abs(Math.abs(u) - a) <= 1) put(0, a == 0 ? "amber_lattice" : "patina_mosaic");
        if (u == -5 && a == 15) {
            put(6, "amber_lattice");
            put(7, "oathwood");
        }
        if (a == 15 && (u == -8 || u == -2)) jamb(7);
        if (a == 15 && u >= -7 && u <= -3 && u != -5) put(7, "oathwood");
        int offset = (v > 0) == (room == 4) ? -2 : 1;
        if (a == 6 && u >= offset - 2 && u <= offset || a == 17 && u >= offset - 1 && u <= offset + 1) {
            put(1, "rootstone");
            put(2, u == offset ? "oathwood" : "heartwood_slab");
        }
        if (a == 26 && u >= 3 && u <= 9) {
            put(1, "rootstone");
            if (u != 6) put(2, "heartwood_slab");
        }
    }

    /** Paired standards tighten into ranks in the last hall, with the procession lane left open. */
    private void oath(int u, int v) {
        int a = Math.abs(v);
        if (u >= -7 && u <= 9 && (a == 2 || a == 5)) put(0, "patina_mosaic");
        if (u >= -7 && u <= 9 && a <= 1) put(0, u == 0 ? "amber_lattice" : "crownwood");
        if (a == 4 && (u == -6 || u == 1 || room == 7 && u == -4)) {
            shaft(1, 2, "rootstone");
            shaft(3, 7, "oath_fence");
            put(8, "amber_lattice");
        }
        if (a >= 3 && a <= 5 && (u == -6 || u == 1 || room == 7 && u == -4)) {
            put(7, "oathwood");
            if (a == 5) shaft(4 + ((room + v) & 1), 6, "crownwood");
        }
        if (a >= 21 && a <= 27 && u == 8 && a % 3 == 0) {
            int height = a == 27 && v < 0 ? 3 : 7 + room % 2;
            shaft(1, 2, "rootstone");
            shaft(3, height, "oath_fence");
            put(height + 1, height == 3 ? "heartwood" : "amber_lattice");
        }
    }

    static int[] signal(int ax, int az, int y0, int trunkH, int room) {
        int[] p = ForgottenLakeEncounterStructure.platform(ax, az, y0, trunkH, room);
        double angle = room * Math.PI / 4;
        return new int[] { p[0] - (int) Math.round(10 * Math.cos(angle)), p[1] + 5,
            p[2] - (int) Math.round(10 * Math.sin(angle)) };
    }

    @FunctionalInterface
    private interface GateCell {

        void change(int x, int y, int z, Block before, int meta, Block after);
    }

    /** Same discrete cells for placement and a later clear, including the four diagonal portcullises. */
    private static void gate(int[] lamp, int room, GateCell cells) {
        int dx = (int) Math.round(-Math.sin(room * Math.PI / 4)), dz = (int) Math.round(Math.cos(room * Math.PI / 4));
        int y = lamp[1];
        Block light = RoyalArchitecture.get("amber_lattice");
        Block fence = RoyalArchitecture.get("oath_fence");
        cells.change(lamp[0], y, lamp[2], light, 1, RoyalArchitecture.get("patina_mosaic"));
        for (int i = -2; i <= 2; i++) {
            int x = lamp[0] + dx * i, z = lamp[2] + dz * i;
            if (i != 0) {
                // Lower the pennant while its own generated fence still marks this column.
                cells.change(x, y + 2, z, Blocks.wool, 4, Blocks.wool);
                for (int h = 3; h <= 6 - Math.abs(i); h++) cells.change(x, y + h, z, Blocks.wool, 14, Blocks.air);
            }
            for (int h = 1; h <= 4; h++) {
                cells.change(x, y - h, z, fence, 1, Blocks.air);
                // Vanilla fences only connect along cardinal axes. Join each pair inside the five-cell span.
                if (dx != 0 && dz != 0 && i < 2) cells.change(x + dx, y - h, z, fence, 1, Blocks.air);
            }
        }
    }

    static void markCleared(World w, int ax, int az, int y0, int trunkH, int room) {
        markCleared(w, ax, az, y0, trunkH, room, Integer.MIN_VALUE, Integer.MIN_VALUE);
    }

    /** Replay only the owning slice on load. Never fetch a neighbour or rebuild player-edited blocks. */
    static void markCleared(World w, int ax, int az, int y0, int trunkH, int room, int cx, int cz) {
        if (w.isRemote) return;
        int[] lamp = signal(ax, az, y0, trunkH, room);
        boolean sliced = cx != Integer.MIN_VALUE;
        if (sliced && (cx < (lamp[0] - 2 >> 4) || cx > (lamp[0] + 2 >> 4)
            || cz < (lamp[2] - 2 >> 4)
            || cz > (lamp[2] + 2 >> 4))) return;
        gate(lamp, room, (x, y, z, before, meta, after) -> {
            if (sliced && (x >> 4 != cx || z >> 4 != cz)) return;
            if (!w.blockExists(x, y, z) || w.getBlock(x, y, z) != before || w.getBlockMetadata(x, y, z) != meta) return;
            if (before == Blocks.wool && (w.getBlock(x, lamp[1] - 1, z) != RoyalArchitecture.get("oath_fence")
                || w.getBlockMetadata(x, lamp[1] - 1, z) != 1)) return;
            w.setBlock(x, y, z, after, after == Blocks.wool ? 14 : 0, 2);
        });
    }
}
