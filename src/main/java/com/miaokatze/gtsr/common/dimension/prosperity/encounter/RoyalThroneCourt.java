// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.StructureBuilder;
import com.miaokatze.gtsr.common.dimension.prosperity.architecture.RoyalArchitecture;

/** V4 west court. Coordinates are relative to the block under the king, with the lake bridge to the west. */
final class RoyalThroneCourt {

    private static final int GATE = -48;
    private static final int SEAL = 9;
    // Only plain royal cubes carry this placement tag. Never remove a replacement placed by a player on reload.
    private static final int SEALED = 1;
    private final StructureBuilder b;
    private final int ax, az, top;
    private final Block heart = RoyalArchitecture.get("heartwood");
    private final Block oath = RoyalArchitecture.get("oathwood");
    private final Block crown = RoyalArchitecture.get("crownwood");
    private final Block stone = RoyalArchitecture.get("rootstone");
    private final Block bronze = RoyalArchitecture.get("patina_mosaic");
    private final Block lamp = RoyalArchitecture.get("amber_lattice");
    private final Block chain = RoyalArchitecture.get("root_fence");
    private final Block slab = RoyalArchitecture.get("heartwood_slab");
    private final Block bark = BlocksGTSR.prosperityZenithLog;
    private final Block leaves = BlocksGTSR.prosperityJadeLeaves;

    private RoyalThroneCourt(StructureBuilder b, int ax, int az, int top) {
        this.b = b;
        this.ax = ax;
        this.az = az;
        this.top = top;
    }

    static void place(StructureBuilder b, int ax, int az, int y0, int trunkH) {
        int x0 = Math.max(ax - 61, b.minX()), x1 = Math.min(ax + 40, b.maxX());
        int z0 = Math.max(az - 34, b.minZ()), z1 = Math.min(az + 34, b.maxZ());
        if (x0 > x1 || z0 > z1) return;
        RoyalThroneCourt court = new RoyalThroneCourt(b, ax, az, y0 + trunkH + 2);
        for (int x = x0 - ax; x <= x1 - ax; x++) for (int z = z0 - az; z <= z1 - az; z++) court.column(x, z);
    }

    private void put(int x, int h, int z, Block block) {
        put(x, h, z, block, 0);
    }

    private void put(int x, int h, int z, Block block, int meta) {
        if (top + h <= 254) b.setBlock(ax + x, top + h, az + z, block, meta, BlockSink.FLAG_POPULATE);
    }

    private void post(int x, int z, int low, int high, Block block) {
        for (int h = low; h <= high; h++) put(x, h, z, block);
    }

    private static int gallery(int x) {
        return 31 - (x + 8) * (x + 8) / 70;
    }

    /** The upper deck only. The lower tree, outer bridges and barracks keep their night encounters. */
    static boolean onDeck(int x, int z) {
        if (x < -61 || x > 40 || Math.abs(z) > 34) return false;
        int v = Math.abs(z);
        if (x < -32) return v <= Math.max(16, x + 57);
        if (x <= 14) return v <= gallery(x) + 3;
        return v <= 12 || x <= 37 && v <= Math.min(24, 55 - x);
    }

    private void column(int x, int z) {
        if (!onDeck(x, z)) return;
        int v = Math.abs(z);
        int gallery = gallery(x);
        boolean wing = x >= -32 && x <= 14;
        boolean hall = x <= -33;
        boolean treasury = x >= SEAL && v <= 12;

        // Remove only the old western roofs and the roots that would otherwise run through the vault.
        int clear = treasury ? 10 : 2;
        if (Math.abs(x + 58) <= 3 || Math.abs(x + 44) <= 3) clear = 28;
        post(x, z, 1, clear, Blocks.air);
        put(x, -1, z, bark, 4);
        floor(x, z, v);
        if (hall) westGate(x, z, v);
        if (wing && v >= gallery - 3) colonnade(x, z, v - gallery);
        if (treasury) vault(x, z, v);
        if (x >= -4 && x <= 6 && v <= 8) seat(x, z, v);
        if (x >= 7 && x <= 17) throne(x, z, v);
    }

    /** Two flush bent lanes around a split heartwood floor. The guards form up inside the outer band. */
    private void floor(int x, int z, int v) {
        int d = (int) Math.round(Math.hypot((x + 8) * .79, v));
        int r = (int) Math.round(Math.hypot(x, v));
        // Plain heartwood keeps the floor readable. Reserve gilding for the king's axis and the retreat lane.
        Block wood = heart;
        if (d == 25 && (x + 8) % 6 == 0) wood = crown;
        if (x < -26 && v <= 4) wood = v == 4 || x % 12 == 0 && v <= 1 ? crown : heart;
        if (d == 22 || d == 28 || x < -26 && v == 5) wood = bronze;
        if (r == 9 && v <= 2 || r == 15 && v > 3) wood = crown;
        if (x < -8 && v == 3 || r == 8) wood = oath;
        if (v == 5 && x < -27 && (x + 48) % 8 == 0 || d == 22 && (x == -8 || v == 14) || floorLight(x, v)) wood = lamp;
        // A long live seam has lifted the inlay at the north foot; its top stays flush across the retreat lane.
        int seam = x + 32 - (z + 19) / 2 - (z + 19) * (z + 19) / 43;
        if (z < -7 && Math.abs(seam) <= (-z - 5) / 8) put(x, 0, z, bark, 8);
        else put(x, 0, z, wood);
    }

    /** Flush lights pick out the procession, the king's circle and both retreat arcs without raised obstacles. */
    private static boolean floorLight(int x, int v) {
        return switch (v) {
            case 0 -> x == -24 || x == -8 || x == 4;
            case 7 -> x == -16;
            case 8 -> x == 0;
            case 15 -> x == -23;
            case 17 -> x == -12 || x == 2;
            default -> false;
        };
    }

    private void westGate(int x, int z, int v) {
        int u = x - GATE, a = Math.abs(u);
        if (a > 4 || v > 15) return;
        int roof = 19 - v * 2 / 5 + Math.max(0, v - 11);
        if (v >= 8 && v <= 13) {
            int inset = Math.max(0, 2 - Math.abs(v - 10));
            post(x, z, 1, 1 + inset, stone);
            if (v >= 9 && v <= 12 && a <= 2) {
                post(x, z, 2, roof - 1, crown);
                for (int h = 3; h < roof; h += 7) put(x, h, z, bronze);
                if (a == 2 && v == 10) post(x, z, 5, 8, lamp);
            }
            // The north jamb has been split open by a rising root.
            if (z < 0 && u >= -4 && u <= 1) {
                int rise = (u + 4) * 2 + 12 - v;
                post(x, z, Math.max(1, rise - 2), rise + 1, bark);
            }
        }
        if (a <= 2 && v >= 5 && v <= 10) post(x, z, roof - v + 3, roof - 1, heart);
        if (!(z > 10 && u > 13 - z)) {
            int h = roof + (4 - a) / 2;
            put(x, h - 1, z, crown);
            put(x, h, z, a == 4 ? bronze : heart);
            if (a == 0) put(x, h + 1, z, bark, 8);
        }
        if (u == -3 && v >= 6 && v <= 8) {
            // Echo the torn red and gold standards at the bends in the west procession.
            int length = v == 7 ? 9 : z > 0 ? 5 : 7;
            put(x, roof - 1, z, chain);
            for (int i = 2; i <= length; i++) put(x, roof - i, z, Blocks.wool, standardDye(v - 7, i - 2));
        }
        if (u == -4 && v == 0) {
            post(x, z, roof - 3, roof, bronze);
            put(x, roof - 2, z, lamp);
        }
    }

    /** A surviving scarlet fork and a single gilt stud on smoke-darkened cloth. */
    static int standardDye(int column, int row) {
        if (column == 0) return row == 2 ? 4 : 14;
        if (row == 1) return 14;
        return row == 2 || row > 3 ? 12 : 7;
    }

    private void pennant(int x, int z, int head, int length) {
        post(x, z, head - 1, head, chain);
        post(x, z, head - length, head - 2, RoyalArchitecture.get("amber_pane"));
        put(x, head - length, z, bronze);
    }

    /** The two galleries lost different bays. Keep the torn curtain and the fallen beam outside both walking arcs. */
    private void colonnade(int x, int z, int offset) {
        int a = Math.abs(offset), bay = Math.floorMod(x, 10);
        int pillar = Math.min(bay, 10 - bay);
        int fracture = x - (z < 0 ? -10 : 0), breach = Math.abs(fracture);
        int head = 12 + (pillar + 1) / 2;
        if (a <= 2 && pillar <= 2) {
            post(x, z, 1, 3 - Math.max(a, pillar), stone);
            if (a <= 1 && pillar <= 1) {
                int high = breach <= 1 ? 4 - offset : head;
                post(x, z, 3, high, crown);
                put(x, high, z, bronze);
                if (pillar == 0 && offset == -1 && high > 6) put(x, 5, z, lamp);
            }
        }
        if (a <= 2 && breach > 4 + offset) {
            put(x, head, z, bark, 4);
            put(x, head + 1, z, offset == -2 ? bronze : heart);
            if (a <= 1) put(x, head + 2, z, slab);
            if (offset == -1 && bay >= 3 && bay <= 7)
                pennant(x, z, head - 1, 8 - Math.abs(5 - bay) - (x < -16 && z > 0 ? 3 : 0));
        }
        if (offset >= 0 && offset <= 2 && breach <= 6) {
            int h = 1 + (fracture + 6) * (fracture + 6) / 16;
            put(x, h, z, bark, 4);
            put(x, h + 1, z, bark, 4);
            if (offset != 0 && breach > 3) post(x, z, h + 2, h + 4 - offset, leaves);
        }
    }

    /** Vaulted over the original nine anchors. The western three sit one block higher than the other six. */
    private void vault(int x, int z, int v) {
        int bay = Math.floorMod(x - 14, 8);
        boolean rib = bay == 0 || x == SEAL || x == 40;
        int roof = 12 - v * v / 24;
        int wall = Math.min(12, Math.min(x - 2, 48 - x));
        if (v >= wall || x == 40 || x == SEAL) {
            for (int h = 1; h <= roof; h++) {
                Block face = h <= 2 ? stone : h == 3 || h == roof - 1 ? bronze : rib ? crown : heart;
                if (h >= 4 && h <= 6 && bay >= 3 && bay <= 5 && v == 12 && x > 15 && x < 36)
                    face = bay == 4 ? lamp : oath;
                if (x == 40 && h > 3 && v == Math.abs(h - 7)) face = lamp;
                put(x, h, z, face);
            }
        } else {
            int rise = x >= 14 && x <= 22 ? 1 : 0;
            int edge = Math.max(Math.abs(4 - bay), Math.min(v, Math.abs(v - 7)));
            Block floor = edge == 2 ? bronze : edge < 2 ? crown : heart;
            if (v == 3 || v == 4) floor = bay == 4 && v == 3 ? lamp : oath;
            if (x == 14 || x == 22) put(x, 1, z, RoyalArchitecture.get("heartwood_stairs"), x == 14 ? 0 : 1);
            else put(x, rise, z, floor);
            if (rib) {
                post(x, z, roof - 2, roof - 1, crown);
                if (v == 3) {
                    post(x, z, roof - 5, roof - 3, chain);
                    put(x, roof - 6, z, lamp);
                }
            }
        }
        // A continuous timber shell joins the old east boughs. Turn the grain across the transverse ribs.
        put(x, roof, z, bark, rib ? 8 : 4);
        put(x, roof + 1, z, rib ? bronze : crown);
    }

    // Half of the west elevation, from the centre out. Capitals recess the face by one block.
    // The two folds of the mantle meet at a single gilt clasp, well below the king's crown.
    private static final String[] BACK = { "c.......", // 16
        "cc....m.", "Cc.c..o.", "Cmoc.mo.", "OOom.omc", "CRrmoo.c", "Crr.o..c", "cRo.o..c", "Rro.o..c", "ROmmoo.c",
        "GOm.o.mc", "mOomoooc" }; // 5

    private void back(int x, int z, int v) {
        if (x >= 5) put(x, 4, z, x == 6 ? crown : oath);
        for (int i = 0; i < BACK.length; i++) {
            char part = BACK[i].charAt(v);
            if (part == '.') continue;
            int h = 16 - i;
            if (x == 6 && v >= 3 && h > 5 || x == 5 && Character.isUpperCase(part)
                || x == 4 && v != 7 && !(v == 6 && h >= 11)) continue;
            char face = Character.toLowerCase(part);
            if (face == 'r' || face == 'g') put(x, h, z, Blocks.wool, face == 'r' ? 14 : 4);
            else put(x, h, z, face == 'm' ? bronze : face == 'o' ? oath : crown);
        }
    }

    /** The chair remains on the deck when the king and his portable seat disappear. */
    private void seat(int x, int z, int v) {
        // The rear apron straddles a five-wide passage to the sealed chamber. No chair timber
        // shares the door's column or its removal tag. The centre fits underneath the seated robe.
        if (x >= 3 && v <= 6) {
            if (v >= 3 && x >= 5 || v >= 5) {
                put(x, 1, z, stone);
                put(x, 2, z, v == 3 || v == 6 ? oath : crown);
            }
            if (x >= 5 || v >= 4) put(x, 3, z, v == 6 ? bronze : crown);
            if (x == 4 && v <= 2) put(x, 4, z, Blocks.wool, 14);
            else if (v > 2) put(x, 4, z, v == 6 ? bronze : oath);
        }
        if (x >= 0 && x <= 3 && v <= 2) {
            // Rebate the front for the lap and the underside for the moving ring behind the dais.
            if (x <= 1) put(x, 3, z, x == 0 ? oath : heart);
            if (x >= 2 || v == 2) put(x, 4, z, slab);
        }
        if (x >= 4 && v <= 7) back(x, z, v);
        // Raised hand rests turn down to a low open rail through the sweep of the king's pinions.
        if (v == 7 && x <= 5) {
            if (x == -4 || x == 5) post(x, z, 1, 2, stone);
            if (x == -3 || x >= 3) {
                post(x, z, 1, 5, crown);
                put(x, 2, z, bronze);
                if (x < 4) put(x, 5, z, oath);
            }
            if (x >= -3 && x <= 3) put(x, 4, z, oath);
            if (x == -4) {
                put(x, 3, z, crown);
                put(x, 4, z, bronze);
                put(x, 5, z, slab);
            }
            if (x == -3 || x == 3) put(x, 6, z, slab);
        }
        if (v == 8 && (x <= -3 || x >= 3 && x <= 5)) {
            put(x, 1, z, stone);
            put(x, 2, z, slab);
        }
        if (v == 6 && x <= -3) {
            put(x, 1, z, stone);
            put(x, 2, z, x == -4 ? slab : bronze);
        }
        if (x == -4 && v == 5) put(x, 1, z, slab);
    }

    private void throne(int x, int z, int v) {
        if (x == SEAL && v <= 3) {
            for (int h = 1; h <= 5; h++) put(x, h, z, panel(v, h), SEALED);
            put(x, 6, z, bronze);
        }
        // The splayed roots frame the passage behind the chair.
        if (v >= 6 && v <= 18 && x <= 13) {
            int base = 9 + (v - 6) / 4;
            int h = 18 - (v - 6) * (v - 6) / 9 - Math.abs(base - x) * 3;
            if (h > 0) {
                post(x, z, 1, h, bark);
                put(x, h + 1, z, oath);
            }
        }

        // Five forked tines surround the silhouette, with a snapped tip on the south side.
        if (v > 20) return;
        int center = v <= 4 ? 0 : v <= 12 ? 7 : 15;
        int point = center == 0 ? 32 : center == 7 ? 28 : z > 0 ? 21 : 26;
        int low = v < 6 ? 7 : v < 14 ? 13 : 16 - (v - 14) / 2;
        int front = 8 + v / 5;
        for (int h = low; h <= point; h++) {
            int flare = center == 0 ? 0 : Math.max(0, Math.min(h, point - 3) - 17) / (center == 7 ? 4 : 2);
            int side = Math.abs(v - center - flare);
            int height = Math.max(19 - v / 8, point - side * 3);
            if (h > height) continue;
            int face = front + (h - low) / 6;
            if (x < face || x > face + (h >= height - 2 ? 1 : 3)) continue;
            if (x > face) put(x, h, z, bark);
            else if (side == 0 && h >= point - 3 || h == 16 && v <= 10 && v % 5 == 0) put(x, h, z, lamp);
            else if (h == height || h == 15 || h == 17 || h == 10 + v) put(x, h, z, bronze);
            else put(x, h, z, side <= 1 ? oath : crown);
        }
        if (x == front && v >= 15 && v <= 18) {
            post(x, z, low - 2, low, leaves);
            pennant(x, z, low - 3, 4 + (z < 0 ? v - 14 : 18 - v));
        }
    }

    private static Block panel(int v, int h) {
        return RoyalArchitecture.get(v == 3 ? "patina_mosaic" : v == Math.abs(3 - h) ? "oathwood" : "crownwood");
    }

    /** Called on the king's death and on later loads of the owning chunks. No adjacent reads or ticking required. */
    static void openVault(World w, int ax, int az, int y0, int trunkH, int cx, int cz) {
        int x = ax + SEAL;
        if ((x >> 4) != cx || ((az - 3) >> 4) > cz || ((az + 3) >> 4) < cz) return;
        int top = y0 + trunkH + 2;
        for (int z = az - 3; z <= az + 3; z++) {
            if ((z >> 4) != cz) continue;
            int v = Math.abs(z - az);
            for (int h = 1; h <= 5; h++) {
                int y = top + h;
                if (w.getBlockMetadata(x, y, z) != SEALED || w.getBlock(x, y, z) != panel(v, h)) continue;
                Block opened = v == 3 ? RoyalArchitecture.get("amber_lattice") : Blocks.air;
                w.setBlock(x, y, z, opened, 0, BlockSink.FLAG_POPULATE);
            }
        }
    }
}
