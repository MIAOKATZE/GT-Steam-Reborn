// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.prosperity.CompactSceneTerrain;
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

    private static final String LAMP = "gtsr:ruins_amber_lamp";
    private static final String FENCE = "gtsr:ruins_iron_catwalk_fence";
    private static final String CAP = "gtsr:ruins_riveted_plate_slab";

    private final RemasterSite site;
    private final Detail detail;
    private final int x0, x1, z0, z1, floor, ex, ez, side, offset, hand, pattern;
    private final boolean west;
    private final int reach, rise, minX, minZ;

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
        west = west(site, ex, ez);
        minX = site.ownerMinX();
        minZ = site.ownerMinZ();
        reach = west ? ex - minX : ez - minZ;
        int delta = landing(site, ex, ez, west, reach) - floor;
        // Existing saved owners keep their Y even if a new terrain pass predicts a different landing.
        rise = Math.max(-site.apron, Math.min(site.apron, delta));
        if (detail == Detail.DRAIN || detail == Detail.WHARF) side = bank(start);
        else if (detail == Detail.RAIL) side = siding(start);
        else side = start;
        int span = side < 2 ? z1 - z0 : x1 - x0;
        offset = (side < 2 ? z0 : x0) + span / 2 + hand * Math.min(span / 4, 1 + pattern);
    }

    // The land catalogue opens to the west or north. Use the same dry landing in admission and population.
    private static boolean west(RemasterSite s, int ex, int ez) {
        return ex - s.x < ez - s.z;
    }

    private static int landing(RemasterSite s, int ex, int ez, boolean west, int reach) {
        return ProsperityTerrainProfile.heightAt(s.seed, west ? ex - reach - 1 : ex, west ? ez : ez - reach - 1);
    }

    static boolean accessible(RemasterSite s, int ex, int ez, int width, int floor) {
        boolean west = west(s, ex, ez);
        int reach = (west ? ex - s.minX() : ez - s.minZ()) + width;
        return Math.abs(landing(s, ex, ez, west, reach) - floor) <= Math.max(1, width);
    }

    // A siding runs towards the factory freight axis, turning parallel when already beside it.
    private int siding(int fallback) {
        int x = (x0 + x1) >> 1, z = (z0 + z1) >> 1;
        int gx = Math.floorDiv(x, CompactSceneTerrain.CELL_SIZE), gz = Math.floorDiv(z, CompactSceneTerrain.CELL_SIZE);
        for (CompactSceneTerrain.Branch b : CompactSceneTerrain.cell(site.seed, gx, gz)) {
            if (b.roster == 2) continue;
            if (b.freightX() < x0 - site.apron) return 0;
            if (b.freightX() > x1 + site.apron) return 1;
            return b.centerZ < z ? 2 : 3;
        }
        return fallback;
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

    // Fit one stair per block at most. The stair always occupies the lower of the two treads,
    // keeping the doorway level and the unmodified landing walkable from either direction.
    private int tread(int run) {
        int step = Math.max(0, run - reach + site.apron - (rise > 0 ? 1 : 0));
        return floor + Math.floorDiv(step * rise + site.apron / 2, site.apron);
    }

    private String support(int x, int z) {
        if (((x + z + pattern) & 3) == 0) return IRON;
        return detail == Detail.ROOT ? ROOT : detail == Detail.KILN ? BRICK : SLAG;
    }

    /** Never touch authored solids or explicit air. The caller already clamped x/z to the owner chunk. */
    int place(BlockSink sink, int x, int z) {
        int distance = Math.max(Math.max(x0 - x, x - x1), Math.max(z0 - z, z - z1));
        if (distance < 1 || x < minX || z < minZ || x > x1 + site.apron || z > z1 + site.apron) return -1;
        int dx = Math.abs(x - ex), dz = Math.abs(z - ez);
        int run = west ? ex - x : ez - z;
        boolean path = run > 0 && run <= reach && (west ? dz : dx) <= 1;
        int raw = ProsperityTerrainProfile.heightAt(site.seed, x, z);
        int ramp = 2 * distance;
        int y = path ? tread(run)
            : Math.max(dx, dz) <= 2 ? floor : floor + Math.max(-ramp, Math.min(ramp, raw - floor));
        int depth = side == 0 ? x0 - x : side == 1 ? x - x1 : side == 2 ? z0 - z : z - z1;
        int writes = 0;
        for (int py = y + 1; py <= raw; py++) writes += write(sink, x, py, z, "minecraft:air");
        // Leave visible masonry courses and spaced piers where an embankment breaks out of the slope.
        String fill = distance == 1 || path ? support(x, z) : "gtsr:ProsperityStone";
        for (int py = raw + 1; py < y; py++) writes += write(sink, x, py, z, fill);
        int u = hand * ((side < 2 ? z : x) - offset);
        String top = null;
        if (path) {
            top = detail == Detail.KILN ? BRICK : MOSS;
            if (dx != 0 && dz != 0 && ((x + z + pattern) & 3) == 0) top = SLAG;
        } else if (depth > 0 && depth <= site.apron && Math.abs(u) <= 6 && Math.max(dx, dz) > 3) {
            top = paving(u, depth);
        }
        if (top != null) {
            writes += write(sink, x, y, z, top);
            if (!path && depth > 1) writes += remnants(sink, x, y, z, u, depth);
            if (path && run > reach - site.apron && tread(run + Integer.signum(rise)) > y) {
                String stair = detail == Detail.KILN ? "gtsr:ruins_firebrick_stairs"
                    : "gtsr:ruins_mossroot_paving_stairs";
                int facing = (west ? 0 : 2) + (rise > 0 ? 1 : 0);
                if (sink.setBlock(x, y + 1, z, stair, facing, BlockSink.FLAG_POPULATE)) writes++;
            }
        } else if (y != raw) writes += write(sink, x, y, z, soil(site.seed, x, z));
        return writes;
    }

    private String paving(int u, int depth) {
        int width = Math.abs(u);
        switch (detail) {
            case RAIL:
                if (width == 1 && (u < 0 || depth < site.apron)) return IRON;
                if (u == 3 && depth == 2) return PLATE;
                return width <= 2 ? ((depth + pattern) & 1) == 0 ? WOOD : SLAG : null;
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
            case RAIL:
                if (u != 3 || depth != 2) return 0;
                return write(sink, x, y + 1, z, IRON) + write(sink, x, y + 2, z, IRON)
                    + write(sink, x, y + 3, z, LAMP)
                    + write(sink, x, y + 4, z, CAP);
            case DRAIN:
            case WHARF:
                if (detail == Detail.WHARF ? Math.abs(u) != 2 : u != 2 && u != 3 + pattern) return 0;
                int post = write(sink, x, y + 1, z, detail == Detail.WHARF ? WOOD : IRON);
                if (detail == Detail.DRAIN) return post + write(sink, x, y + 2, z, "gtsr:ruins_steam_valve");
                return post + write(sink, x, y + 2, z, u == 2 ? PLATE : CAP);
            case KILN:
                if (depth == 2 && u == 0) return write(sink, x, y + 1, z, IRON) + write(sink, x, y + 2, z, PLATE);
                return ((u + pattern) & 3) == 1 ? 0 : write(sink, x, y + 1, z, BRICK);
            case ROOT:
                if (u == (depth >> 1)) return write(sink, x, y + 1, z, depth == 2 ? WOOD : ROOT);
                return 0;
            case PAVING:
                if (depth != 2 || u < 1) return 0;
                return write(sink, x, y + 1, z, u == 3 ? PLATE : FENCE);
            default:
                return 0;
        }
    }
}
