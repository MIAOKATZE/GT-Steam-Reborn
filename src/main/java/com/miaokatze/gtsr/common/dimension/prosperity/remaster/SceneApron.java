// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.prosperity.ProsperityTerrainProfile;

/** A dry perimeter owned by new land scenes. Never expands mission bounds or alters authored voxels. */
final class SceneApron {

    private enum Detail {
        RAIL,
        DRAIN,
        WHARF,
        KILN,
        ROOT,
        PAVING
    }

    private static final String PLATE = "gtsr:ruins_rust_riveted_plate";
    private static final String IRON = "gtsr:ruins_cast_iron_pillar";
    private static final String WOOD = "gtsr:royal_heartwood";
    private static final String MOSS = "gtsr:ruins_mossroot_paving";
    private static final String BRICK = "gtsr:ruins_furnace_firebrick";
    private static final String SLAG = "gtsr:ruins_slag_masonry";
    private static final String ROOT = "gtsr:ruins_rootbound_brick";
    private static final String[] SOILS = { "gtsr:ProsperitySteppeTop", "gtsr:ProsperityForestTop",
        "gtsr:ProsperityWastesTop", "gtsr:ProsperitySwampTop", "gtsr:ProsperitySilicaSand",
        "gtsr:ProsperityRiverGravel" };

    private final RemasterSite site;
    private final Detail detail;
    private final int x0, x1, z0, z1, floor, ex, ez, side, offset, hand, pattern;

    static int maxWidth(JsonObject descriptor) {
        JsonObject p = descriptor.getAsJsonObject("placement")
            .getAsJsonObject("futurePlacement");
        if (p == null) return 0;
        String category = p.get("category")
            .getAsString();
        if ("medium".equals(category)) return 5;
        return "small".equals(category) || "ruin".equals(category) ? 4 : 0;
    }

    static String soil(long seed, int x, int z) {
        int habitat = FutureStructurePlanner.habitatAt(seed, x, z);
        return habitat >= 0 && habitat < SOILS.length ? SOILS[habitat] : "gtsr:ProsperityStone";
    }

    private static Detail detail(String id, String biome) {
        if ("last_shift_shelter".equals(id) || "ruin_tram_turnout".equals(id)
            || "ruin_ticket_hall".equals(id)
            || "roadbed_testyard".equals(id)
            || "recovery_exchange".equals(id)) return Detail.RAIL;
        if (biome.startsWith("rivers") || biome.startsWith("lake") || "ruin_mooring_records".equals(id))
            return Detail.WHARF;
        if (biome.startsWith("swamp") || "filter_pressure_nook".equals(id)) return Detail.DRAIN;
        if (biome.startsWith("brass_desert") || "slag_sorter_annex".equals(id)) return Detail.KILN;
        if (biome.startsWith("forest") || biome.startsWith("gearwork_forest")) return Detail.ROOT;
        return Detail.PAVING;
    }

    SceneApron(RemasterSite site, RemasterPrefab plan, JsonObject placement, int floor, int ex, int ez) {
        this.site = site;
        this.floor = floor;
        this.ex = ex;
        this.ez = ez;
        x0 = site.x + plan.min[0];
        z0 = site.z + plan.min[2];
        x1 = site.x + plan.max[0];
        z1 = site.z + plan.max[2];
        String biome = placement.get("biome")
            .getAsString();
        detail = detail(site.prefab, biome);
        long hash = GTSRWorldgenHash.splitmix64(GTSRWorldgenHash.cellSeed(site.seed, site.x, site.z, 0x4150524F4E39L));
        pattern = (int) (hash >>> 4 & 3);
        hand = (hash & 4) == 0 ? 1 : -1;
        int start = (int) hash & 3;
        side = detail == Detail.WHARF || detail == Detail.DRAIN ? bank(start) : start;
        int span = side < 2 ? z1 - z0 : x1 - x0;
        offset = (side < 2 ? z0 : x0) + span / 2 + hand * Math.min(span / 4, 1 + pattern);
    }

    // Project the discharge or broken landing towards a low bank. Ties vary per anchor, never by owner order.
    private int bank(int start) {
        int best = start, score = Integer.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            int face = (start + i) & 3;
            int x = face == 0 ? x0 - site.apron : face == 1 ? x1 + site.apron : (x0 + x1) >> 1;
            int z = face == 2 ? z0 - site.apron : face == 3 ? z1 + site.apron : (z0 + z1) >> 1;
            int h = ProsperityTerrainProfile.heightAt(site.seed, x, z);
            if (FutureStructurePlanner.habitatAt(site.seed, x, z) >= 4) h -= 8;
            if (h < score) {
                best = face;
                score = h;
            }
        }
        return best;
    }

    private static int write(BlockSink sink, int x, int y, int z, String key) {
        return sink.setBlock(x, y, z, key, 0, BlockSink.FLAG_POPULATE) ? 1 : 0;
    }

    /** Never touch authored solids or explicit air. The caller already clamped x/z to the owner chunk. */
    int place(BlockSink sink, int x, int z) {
        int distance = Math.max(Math.max(x0 - x, x - x1), Math.max(z0 - z, z - z1));
        if (distance < 1 || distance > site.apron) return -1;
        int raw = ProsperityTerrainProfile.heightAt(site.seed, x, z);
        int dx = Math.abs(x - ex), dz = Math.abs(z - ez);
        boolean entry = Math.max(dx, dz) <= 2;
        // Bound the change between successive treads even on a sharp bank. Two neighbours
        // differ by at most the steeper of their original slope and this two-block envelope.
        int delta = raw - floor;
        int ramp = 2 * distance - (site.apron >= 3 ? 1 : 0);
        boolean path = Math.max(dx, dz) <= site.apron + 1 && Math.min(dx, dz) <= 1;
        if (path) ramp = Math.min(ramp, Math.max(0, Math.max(dx, dz) - 2));
        int y = entry ? floor : floor + Math.max(-ramp, Math.min(ramp, delta));
        int writes = 0;
        for (int py = y + 1; py <= raw; py++) writes += write(sink, x, py, z, "minecraft:air");
        for (int py = raw + 1; py < y; py++) writes += write(sink, x, py, z, "gtsr:ProsperityStone");
        int depth = side == 0 ? x0 - x : side == 1 ? x - x1 : side == 2 ? z0 - z : z - z1;
        int u = hand * ((side < 2 ? z : x) - offset);
        String top = null;
        if (path) {
            if (dx == 0 || dz == 0 || ((x + z + pattern) & 3) != 0) top = detail == Detail.KILN ? BRICK : MOSS;
        } else if (depth > 0 && Math.abs(u) <= 6 && Math.max(dx, dz) > 3) {
            top = paving(u, depth);
        }
        if (top != null) {
            writes += write(sink, x, y, z, top);
            if (!path && depth > 1) writes += remnants(sink, x, y, z, u, depth);
        } else if (y != raw) writes += write(sink, x, y, z, soil(site.seed, x, z));
        return writes;
    }

    private String paving(int u, int depth) {
        int width = Math.abs(u);
        switch (detail) {
            case RAIL:
                if (width == 1 && (u < 0 || depth < site.apron)) return IRON;
                return width <= 2 && ((depth + pattern) & 1) == 0 ? WOOD : null;
            case DRAIN:
                // Ash channel with a staggered iron strainer and two broken lips.
                if (u == 0) return depth == 2 ? IRON : SLAG;
                if (width == 1 && (u < 0 || depth <= 2)) return PLATE;
                return depth == 2 && u > 1 && u <= 3 + pattern ? SLAG : null;
            case WHARF:
                if (width <= 1 && (u != 1 || depth < site.apron)) return WOOD;
                return width == 2 && depth == 2 + (pattern & 1) ? IRON : null;
            case KILN:
                if (width <= 2 && depth == 1) return SLAG;
                return depth == 2 + (u > 1 ? 1 : 0) && width <= 3 + pattern && u != -1 ? BRICK : null;
            case ROOT:
                return Math.abs(u - (depth >> 1)) <= 1 ? (u == 0 ? ROOT : MOSS) : null;
            default:
                return width <= 3 && depth <= 3 && ((u + depth + pattern) & 3) != 0 ? (u == 0 ? SLAG : MOSS) : null;
        }
    }

    private int remnants(BlockSink sink, int x, int y, int z, int u, int depth) {
        switch (detail) {
            case DRAIN:
            case WHARF:
                if (detail == Detail.WHARF ? Math.abs(u) != 2 : u != 2 && u != 3 + pattern) return 0;
                int post = write(sink, x, y + 1, z, detail == Detail.WHARF ? WOOD : IRON);
                return u == 2 ? post + write(sink, x, y + 2, z, PLATE) : post;
            case KILN:
                if (depth == 2 && u == 0) return write(sink, x, y + 1, z, IRON) + write(sink, x, y + 2, z, PLATE);
                return ((u + pattern) & 3) == 1 ? 0 : write(sink, x, y + 1, z, BRICK);
            case ROOT:
                if (u == (depth >> 1)) return write(sink, x, y + 1, z, depth == 2 ? WOOD : ROOT);
                return 0;
            default:
                return 0;
        }
    }
}
