// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.ruins;

import java.util.function.IntBinaryOperator;

import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.prosperity.CompactSceneTerrain;
import com.miaokatze.gtsr.common.dimension.prosperity.ProsperityTerrainProfile;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;

/** The plant owns the alignment. Each surviving span owns its supports, even at the edge of an old save. */
final class IndustrialLine {

    private static final String IRON = "gtsr:ruins_cast_iron_pillar";
    private static final String PLATE = "gtsr:ruins_rust_riveted_plate";
    private static final String SLAB = "gtsr:ruins_riveted_plate_slab";
    private static final String WOOD = "gtsr:royal_heartwood";
    private static final String PIPE = "gtsr:ruins_pressure_pipe";
    private static final String VALVE = "gtsr:ruins_steam_valve";
    private static final String FENCE = "gtsr:ruins_iron_catwalk_fence";
    private static final String CHAIN = "gtsr:ruins_suspended_chain";
    private static final String SIGN = "gtsr:ruins_foundry_nameplate";
    private static final int REACH = 5;

    private final int x, z, axis;
    private final boolean freight;
    private final String stone;
    private final IntBinaryOperator survey;
    private final BlockSink sink;
    private final int[] ground = new int[16 * (2 * REACH + 1)];
    private boolean placed;

    static boolean place(World world, long seed, int cx, int cz, int tier, BlockSink sink) {
        CompactSceneTerrain.Branch plant = CompactSceneTerrain.lineOwner(seed, cx, cz);
        if (plant == null) return false;
        boolean freight = cx == (plant.freightX() >> 4);
        int along = freight ? cz - (plant.centerZ >> 4) : cx - (plant.centerX >> 4);
        long route = GTSRWorldgenHash.splitmix64(GTSRWorldgenHash.columnSeed(seed, plant.centerX, plant.centerZ));
        int arm = (freight ? 0 : 2) + (along < 0 ? 1 : 0);
        if (Math.abs(along) > 34 + (route >>> (arm * 8) & 31)) return false;
        long hash = GTSRWorldgenHash.splitmix64(GTSRWorldgenHash.chunkSeed(route, cx, cz));
        if ((hash & 7) == 0) return false;
        // A successful span suppresses the tree pass. Never take ownership from any slice of the island canopy.
        double[][] anchors = new double[MegaTreeAnchors.ENUM_CAP][MegaTreeAnchors.ANCHOR_OUT_LEN];
        if (MegaTreeAnchors.enumerateAnchors(seed, cx, cz, MegaTreeAnchors.CANOPY_RADIUS, anchors) != 0) return false;
        return new IndustrialLine(
            cx,
            cz,
            freight,
            freight ? plant.freightX() : plant.centerZ,
            tier,
            (x, z) -> groundAt(world, seed, x, z),
            (x, y, z, key, meta, flags) -> sink.setBlock(x, y, z, RemasterRuntime.resolve((String) key), meta, flags))
                .build(hash);
    }

    private static int groundAt(World world, long seed, int x, int z) {
        int y = world.getHeightValue(x, z) - 1;
        if (y <= 0 || y > 200
            || !ProsperityDecorPlacer.isNaturalTop(world.getBlock(x, y, z))
            || GrottoCarver.grottoSiteAt(seed, x, z)
            || ProsperityTerrainProfile.windArchOpeningAt(seed, x, z)) return -1;
        // Height maps omit transparent obstacles. Six blocks of grade plus the highest crossarm and cap fit here.
        for (int i = 1; i <= 23; i++) if (!world.isAirBlock(x, y + i, z)) return -1;
        return y;
    }

    IndustrialLine(int cx, int cz, boolean freight, int cross, int tier, IntBinaryOperator survey, BlockSink sink) {
        x = cx << 4;
        z = cz << 4;
        axis = Math.max(REACH, Math.min(15 - REACH, cross & 15));
        this.freight = freight;
        this.survey = survey;
        this.sink = sink;
        stone = tier == 3 ? "gtsr:ruins_mossroot_paving"
            : tier == 2 ? "gtsr:ruins_furnace_firebrick"
                : tier == 1 ? "gtsr:ruins_rootbound_brick" : "gtsr:ruins_slag_masonry";
    }

    // Local coordinates are distance along the line and offset from its centre. Cache only probed columns.
    private int floor(int u, int v) {
        int i = (v + REACH) * 16 + u;
        if (ground[i] == 0) ground[i] = survey.applyAsInt(x + (freight ? axis + v : u), z + (freight ? u : axis + v));
        return ground[i];
    }

    private void put(int u, int v, int y, String key) {
        put(u, v, y, key, 0);
    }

    private void put(int u, int v, int y, String key, int meta) {
        placed |= sink.setBlock(
            x + (freight ? axis + v : u),
            y,
            z + (freight ? u : axis + v),
            key,
            meta,
            BlockSink.FLAG_POPULATE);
    }

    boolean build(long hash) {
        boolean tower = (hash >>> 3 & 3) == 0;
        if (!tower && span(hash)) return placed;
        if (freight) track(hash);
        if (tower) mast(hash);
        return placed;
    }

    private void track(long hash) {
        int gap = (int) (hash >>> 8 & 15);
        for (int u = 0; u < 16; u++) {
            int y = floor(u, 0);
            if (y < 0 || Math.abs(y - floor(u, -1)) > 1
                || Math.abs(y - floor(u, 1)) > 1
                || u > 0 && Math.abs(y - floor(u - 1, 0)) > 1
                || u < 15 && Math.abs(y - floor(u + 1, 0)) > 1) continue;
            boolean sleeper = Math.floorMod(z + u, 3) == 1 && u != gap;
            for (int v = -2; v <= 2; v++) {
                int top = floor(u, v);
                if (Math.abs(top - y) > 1) continue;
                if (Math.abs(v) == 1 && Math.abs(u - gap) > (v < 0 ? 0 : 2)) {
                    put(u, v, top, sleeper ? WOOD : stone);
                    put(u, v, top + 1, SLAB);
                } else if (sleeper) put(u, v, top, WOOD);
            }
        }
    }

    /** Two bents, each carrying its own cantilever. A collapse removes the middle, never the footings. */
    private boolean span(long hash) {
        int lo = 255, hi = 0;
        for (int u = 1; u <= 14; u++) for (int v = -1; v <= 1; v++) {
            int y = floor(u, v);
            if (y < 0) return false;
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
        }
        if (hi - lo > 8 || freight && hi - lo < 3) return false;
        int deck = hi + (freight ? 1 : 4);
        boolean broken = (hash >>> 5 & 3) == 0;
        for (int u = 1; u <= 14; u++) {
            if (broken && u >= 6 && u <= 9) continue;
            int end = Math.min(u, 15 - u);
            for (int v = -1; v <= 1; v += 2) {
                if (end == 2) {
                    int base = floor(u, v);
                    for (int y = base; y < deck; y++) put(u, v, y, y <= base + 1 ? stone : IRON);
                } else if (end == 3 || end == 4) {
                    for (int y = Math.max(floor(u, v), deck + end - 5); y < deck; y++) put(u, v, y, PLATE);
                }
                put(u, v, deck, end == 2 || end == 7 ? IRON : PLATE);
                if (freight) put(u, v, deck + 1, SLAB);
                else if (v < 0 && end <= 5) put(u, v, deck + 1, FENCE);
            }
            if (freight) {
                put(u, 0, deck, WOOD);
                // Occasional projecting ties and the remains of a one-sided safety rail.
                int side = (hash & 256) == 0 ? -2 : 2;
                int bank = floor(u, side);
                if (bank > 0 && bank < deck && deck - bank <= 10 && end >= 2 && end <= 5) {
                    put(u, side, deck, end == 2 ? WOOD : PLATE);
                    put(u, side, deck + 1, FENCE);
                }
            } else if (end >= 2) {
                if (end == 2) {
                    int base = floor(u, 0);
                    for (int y = base; y <= deck; y++) put(u, 0, y, PIPE, 1);
                } else put(u, 0, deck, PLATE);
                put(u, 0, deck + 1, end == 4 ? VALVE : PIPE, 5);
                if (broken && u == 5) for (int i = 1; i <= 3; i++) put(u, 1, deck - i, CHAIN);
            }
        }
        return true;
    }

    /** Stepped portal, narrowing upper frame and a broken or intact pair of transverse arms. */
    private void mast(long hash) {
        int u = 5 + (int) (hash >>> 12 & 3);
        int lo = 255, hi = 0;
        for (int v = -REACH; v <= REACH; v++) {
            int y = floor(u, v);
            if (y < 0) return;
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
        }
        if (hi - lo > 6) return;
        for (int v = -3; v <= 3; v += 6) {
            int base = floor(u, v);
            for (int y = base; y < hi + 6; y++) put(u, v, y, y <= base + 1 ? stone : IRON);
            for (int du = -2; du <= 2; du++) {
                if (du == 0) continue;
                int foot = floor(u + du, v);
                if (foot < 0 || Math.abs(foot - base) > 2) continue;
                int shoulder = base + (Math.abs(du) == 1 ? 3 : 1);
                for (int y = foot; y <= shoulder; y++)
                    put(u + du, v, y, y < shoulder ? stone : du == 1 && v < 0 ? SIGN : PLATE);
            }
        }
        boolean snapped = (hash >>> 7 & 3) == 0;
        for (int h = 6; h <= (snapped ? 12 : 16); h++) {
            int width = h == 12 ? REACH : h == 6 || h == 15 ? 3 : h <= 11 ? 2 : 1;
            for (int v = -width; v <= width; v++) {
                if (h == 12 && snapped && v > 2) break;
                if (h == 6 || h == 12 || h == 15) {
                    put(u, v, hi + h, PLATE);
                    if (h != 6 && Math.abs(v) == width) {
                        put(u, v, hi + h - 1, IRON);
                        if (h == 12 && v < 0) for (int i = 2; i <= 4; i++) put(u, v, hi + h - i, CHAIN);
                    }
                } else if (Math.abs(v) == width) put(u, v, hi + h, h == 16 ? SLAB : IRON);
            }
        }
    }
}
