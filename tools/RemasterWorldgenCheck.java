// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.world.biome.BiomeGenBase;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority;
import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority.BiomeId;
import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;
import com.miaokatze.gtsr.common.dimension.prosperity.ChunkProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.GrottoCarver;
import com.miaokatze.gtsr.common.dimension.prosperity.ProsperityTerrainProfile;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.ChestTier;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterCatalog;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterFacing;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterPlanner;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterPrefab;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterWorldgen;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;

/** Standalone production planner/owner-sink test on the development classpath. Never opens a world. */
public final class RemasterWorldgenCheck {
    private static final long SEED = 20261001L;
    private static final String AIR = "minecraft:air#0";

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static int habitat(long seed, int x, int z) {
        if (GTSRVoronoiRiverField.isSanzuColumn(seed, x, z)) return 4;
        if (GTSRVoronoiRiverField.isDryRiverColumn(seed, x, z)) return 5;
        return ProsperityTerrainProfile.chainRosterIndexAt(seed, x >> 2, z >> 2);
    }

    private static long key(int x, int y, int z) {
        return (long) x << 36 | (z & 0xfffffffL) << 8 | y;
    }

    private static Map<Long, String> write(RemasterSite site, boolean reverse) {
        Map<Long, String> blocks = new HashMap<>();
        List<int[]> chunks = new ArrayList<>();
        for (int cx = site.ownerMinX() >> 4; cx <= site.ownerMaxX() >> 4; cx++)
            for (int cz = site.ownerMinZ() >> 4; cz <= site.ownerMaxZ() >> 4; cz++)
                chunks.add(new int[] { cx, cz });
        if (reverse) Collections.reverse(chunks);
        RemasterPrefab plan = site.plan();
        for (int[] chunk : chunks) {
            int cx = chunk[0], cz = chunk[1];
            check(RemasterPlanner.near(site.seed, cx, cz).stream().anyMatch(s -> s.id().equals(site.id()) && s.y == site.y),
                "owner did not recover " + site.id());
            RemasterWorldgen.geometry(site, plan, (x, y, z, block, meta, flags) -> {
                check((x >> 4) == cx && (z >> 4) == cz && y >= 1 && y <= 254, site.prefab);
                blocks.put(key(x, y, z), block + "#" + meta);
                return true;
            }, cx, cz);
        }
        return blocks;
    }

    private static void geometry(RemasterSite s) {
        Map<Long, String> blocks = write(s, false);
        check(blocks.equals(write(s, true)), "order dependent " + s.id());
        int floor = s.entryY() - 1;
        for (int x = s.ownerMinX(); x <= s.ownerMaxX(); x++) for (int z = s.ownerMinZ(); z <= s.ownerMaxZ(); z++) {
            check(!GrottoCarver.grottoSiteAt(s.seed, x, z), "grotto below " + s.id() + " at " + x + "," + z);
            int h = ProsperityTerrainProfile.heightAt(s.seed, x, z);
            check(ChunkProviderProsperityRuins.naturalWaterTopAt(s.seed, x, z) < 0, "water " + s.id());
            int bottom = 0;
            for (int y = s.minY(); y <= floor; y++) {
                String cell = blocks.get(key(x, y, z));
                if (cell != null && !AIR.equals(cell)) {
                    bottom = y;
                    break;
                }
            }
            if (bottom == 0) continue;
            if (bottom > 1) check(!AIR.equals(blocks.get(key(x, bottom - 1, z))), "excavated foundation " + s.id());
            for (int y = Math.min(bottom, h + 1); y < bottom; y++) {
                String cell = blocks.get(key(x, y, z));
                check(cell != null && !AIR.equals(cell), "suspended footing " + s.id());
            }
        }
        JsonObject m = s.plan().metadata;
        if (!"nature".equals(m.get("category").getAsString())) return;
        String[] biomes = { "rusted_steppe", "gearwork_forest", "brass_desert", "swamp", "lake", "rivers" };
        String expected = m.getAsJsonObject("futurePlacement").get("biome").getAsString();
        check(expected.equals(biomes[habitat(s.seed, s.entryX(), s.entryZ())]), "wrong habitat " + s.id());
        List<JsonObject> nodes = RemasterRuntime.nodes(s);
        check(nodes.size() == 1, "natural site needs one interaction " + s.id());
        JsonObject cache = nodes.get(0);
        int tier = ChestTier.resolveTier(s, cache);
        int meta = RemasterFacing.nodeMeta(s, cache);
        String facing = cache.get("facing").getAsString();
        String chest = "gtsr:SealedChest#" + meta;
        check(meta >= 2 && meta <= 5 && FACINGS[meta - 2].equals(facing), "cache facing " + s.id());
        check(tier >= 1 && tier <= 2 && "direct".equals(cache.get("unlockMode").getAsString())
            && chest.equals(cache.get("block").getAsString()), "cache binding " + s.id());
        int x = s.x + cache.get("x").getAsInt(), y = s.y + cache.get("y").getAsInt();
        int z = s.z + cache.get("z").getAsInt();
        check(chest.equals(blocks.get(key(x, y, z))), "missing or rotated cache " + s.id());
        check(y == s.entryY() && footing(blocks.get(key(x, y - 1, z))), "cache support " + s.id());
        check(AIR.equals(blocks.get(key(x, y + 1, z))), "lid obstructed " + s.id());
        JsonArray entrance = m.getAsJsonObject("futurePlacement").getAsJsonArray("entrance");
        check(s.entryX() == s.x + entrance.get(0).getAsInt() && s.entryZ() == s.z + entrance.get(2).getAsInt()
            && s.entryY() == s.y + entrance.get(1).getAsInt() + 1, "entrance mismatch " + s.id());
        JsonArray approach = cache.getAsJsonArray("approach");
        int px = s.x + approach.get(0).getAsInt(), pz = s.z + approach.get(2).getAsInt();
        check(px == x + DX[meta - 2] && pz == z + DZ[meta - 2] && s.y + approach.get(1).getAsInt() == y,
            "approach is not in front " + s.id());
        check(ProsperityTerrainProfile.heightAt(s.seed, s.entryX(), s.entryZ()) == floor, "raised entry " + s.id());
        verifyApron(s, blocks);
        check(reachable(s, blocks, px, pz), "no walkable path to front " + s.id());
        RemasterSite found = RemasterPlanner.nearest(s.seed, s.prefab, s.entryX(), s.entryZ(), 1);
        check(found != null && found.id().equals(s.id()) && found.y == s.y, "locate mismatch " + s.id());
    }

    private static void verifyApron(RemasterSite site, Map<Long, String> blocks) {
        int ex = site.entryX(), ez = site.entryZ(), y = site.entryY();
        for (int cx = site.ownerMinX() >> 4; cx <= site.ownerMaxX() >> 4; cx++)
            for (int cz = site.ownerMinZ() >> 4; cz <= site.ownerMaxZ() >> 4; cz++) {
                BlockSink open = RemasterWorldgen.uncoveredGround(
                    Collections.singleton(site), cx, cz, (x, h, z, b, m, flags) -> true);
                for (int x = cx << 4; x < ((cx + 1) << 4); x++) for (int z = cz << 4; z < ((cz + 1) << 4); z++) {
                    boolean apron = Math.abs(x - ex) <= 2 && Math.abs(z - ez) <= 2;
                    boolean occupied = apron;
                    for (int h = site.minY(); h <= site.maxY() && !occupied; h++)
                        occupied = blocks.containsKey(key(x, h, z));
                    boolean accepts = open != null && open.setBlock(x, y, z, "tuft", 0, BlockSink.FLAG_POPULATE);
                    check(accepts != occupied, "wildland mask " + site.id() + " " + x + "," + z);
                    if (!apron) continue;
                    int surface = ProsperityTerrainProfile.heightAt(site.seed, x, z);
                    check(Math.abs(surface - (y - 1)) <= 1, "entry step " + site.id());
                    if (surface < y - 1) {
                        String base = blocks.get(key(x, y - 1, z));
                        check(base != null && !AIR.equals(base), "hole on entry apron " + site.id());
                    }
                    check(blocks.containsKey(key(x, y, z)) && blocks.containsKey(key(x, y + 1, z)),
                        "uncontrolled approach clearance " + site.id());
                }
            }
    }

    private static final String[] FACINGS = { "north", "south", "west", "east" };
    private static final int[] DX = { 0, 0, -1, 1 }, DZ = { -1, 1, 0, 0 };

    // Solid tops used by the twelve paths. A fern, suspended pipe or decorative slab is not a footing.
    private static boolean footing(String cell) {
        if (cell == null) return false;
        switch (cell) {
            case "gtsr:royal_rootstone#0":
            case "gtsr:ruins_mossroot_paving#0":
            case "gtsr:ruins_slag_masonry#0":
            case "gtsr:ruins_furnace_firebrick#0":
            case "gtsr:ruins_rust_riveted_plate#0":
            case "gtsr:royal_heartwood#0":
            case "gtsr:ruins_sootstone_tiles#0":
            case "gtsr:ruins_rootbound_brick#0":
            case "gtsr:ruins_masonry#0":
            case "gtsr:ruins_masonry#1":
            case "gtsr:ruins_masonry#9":
                return true;
            default:
                return false;
        }
    }

    // Only explicitly cleared, supported columns count. Corner cutting and ungenerated hillside air do not.
    private static boolean reachable(RemasterSite site, Map<Long, String> blocks, int targetX, int targetZ) {
        int y = site.entryY();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        queue.add(new int[] { site.entryX(), site.entryZ() });
        while (!queue.isEmpty()) {
            int[] point = queue.removeFirst();
            int x = point[0], z = point[1];
            if (!visited.add(key(x, y, z)) || !footing(blocks.get(key(x, y - 1, z)))
                || !AIR.equals(blocks.get(key(x, y, z))) || !AIR.equals(blocks.get(key(x, y + 1, z)))) continue;
            if (x == targetX && z == targetZ) return true;
            for (int i = 0; i < 4; i++) queue.addLast(new int[] { x + DX[i], z + DZ[i] });
        }
        return false;
    }

    private static void industrial(int gx, String id, int x, int y, int z) {
        check(RemasterPlanner.cell(SEED, 0, gx, 0).stream()
            .anyMatch(s -> id.equals(s.prefab) && s.x == x && s.y == y && s.z == z), "moved landmark " + id);
    }

    private static void terrainWindow(int x, int z) {
        int[] row = new int[64];
        for (int i = 0; i < row.length; i++) {
            row[i] = ProsperityTerrainProfile.heightAt(SEED, x + i - 32, z);
            check(row[i] >= 40 && row[i] <= 180, "height out of bounds");
            if (i > 0) check(Math.abs(row[i - 1] - row[i]) <= 4, "abrupt cut " + x + "," + z);
        }
        for (int i = row.length - 1; i >= 0; i--)
            check(ProsperityTerrainProfile.heightAt(SEED, x + i - 32, z) == row[i], "height changed on reverse");
    }

    private static void negativeSeams(long seed) {
        // All four owners meet at a negative coordinate. Repeat the same columns in inverse order.
        int[] columns = new int[32 * 32];
        for (int i = 0; i < columns.length; i++) {
            int x = (i & 31) - 32, z = (i >> 5) - 32;
            columns[i] = ProsperityTerrainProfile.heightAt(seed, x, z);
            check(columns[i] >= 40 && columns[i] <= 180, "out of range at negative seam");
        }
        for (int i = columns.length - 1; i >= 0; i--) {
            int x = (i & 31) - 32, z = (i >> 5) - 32;
            check(ProsperityTerrainProfile.heightAt(seed, x, z) == columns[i], "unstable column " + seed);
        }
        for (RemasterSite site : RemasterPlanner.cell(seed, 0, -1, -1)) {
            if ((site.ownerMinX() >> 4) == (site.ownerMaxX() >> 4) && (site.ownerMinZ() >> 4) == (site.ownerMaxZ() >> 4)) continue;
            JsonObject descriptor = RemasterCatalog.descriptor(site.prefab, site.variant);
            if (!descriptor.has("placement")) continue;
            JsonObject placement = descriptor.getAsJsonObject("placement").getAsJsonObject("futurePlacement");
            if (placement == null || !"nature".equals(placement.get("category").getAsString())) continue;
            geometry(site);
            return;
        }
        throw new AssertionError("no natural site straddling a chunk seam at seed " + seed);
    }

    private static Set<String> snapshot(int gx, int gz) {
        Set<String> ids = new HashSet<>();
        for (RemasterSite site : RemasterPlanner.cell(SEED, 0, gx, gz))
            check(ids.add(site.id() + ":" + site.y), "duplicate site " + site.id());
        return ids;
    }

    public static void main(String[] args) {
        BiomeGenBase[] land = { BiomeGenBase.plains, BiomeGenBase.forest, BiomeGenBase.desert, BiomeGenBase.swampland };
        for (BiomeId id : BiomeId.values()) {
            if (!GTSRBiomeAuthority.DIM_KEY_PROSPERITY.equals(id.dimKey()) || !id.inSelector()) continue;
            BiomeGenBase b = land[id.rosterIndex()];
            GTSRBiomeAuthority.recordAllocation(id, b.biomeID, b.biomeID, b);
        }
        check(ProsperityTerrainProfile.heightAt(0L, 0, 0) >= 40, "zero seed at origin matched an empty slot");
        terrainWindow(1015649, -1198196); // Former 66-block jump between two adjacent dunes.
        terrainWindow(1017062, -1198151); // Former 15-block pit rim in swamp.
        negativeSeams(0L);
        negativeSeams(-20261001L);
        Set<String> initial = snapshot(0, 0);
        industrial(0, "subsided_factory", 389, 68, 537);
        industrial(1, "fiction_expansion_project", 2358, 68, 1205);
        industrial(7, "fallen_foundry", 14719, 73, 728);
        Set<String> found = new HashSet<>();
        // A fixed sample covers both overlays, sparse mission sites and negative cell boundaries.
        int[][] sample = { { -4, -4 }, { -4, -3 }, { -4, -2 }, { -4, -1 }, { -4, 0 }, { -4, 1 }, { -4, 3 },
            { -4, 4 }, { -3, -3 }, { -3, -2 }, { -3, -1 }, { -3, 0 }, { -3, 3 }, { -2, -2 }, { 3, 3 } };
        int sites = 0;
        for (int[] cell : sample) {
            List<RemasterSite> planned = RemasterPlanner.cell(SEED, 0, cell[0], cell[1]);
            for (RemasterSite s : planned) {
                sites++;
                // The old silt booth at (-5676, -1685) had a 12-block cavity beneath its approach.
                if ("silt_sampling_booth".equals(s.prefab))
                    check(!GrottoCarver.grottoSiteAt(SEED, s.entryX(), s.entryZ()), "undercut booth " + s.id());
                check(s.minY() >= 1 && s.maxY() <= 254, s.id());
                for (RemasterSite other : planned)
                    if (s != other && s.ownerMinX() <= other.ownerMaxX() && s.ownerMaxX() >= other.ownerMinX()
                        && s.ownerMinZ() <= other.ownerMaxZ() && s.ownerMaxZ() >= other.ownerMinZ())
                        throw new AssertionError(s.id() + " overlaps " + other.id());
                if (!found.add(s.prefab) || !"natural-prefab".equals(s.layout)
                    || "fiction_expansion_project".equals(s.prefab)) continue;
                geometry(s);
            }
        }
        check(initial.equals(snapshot(0, 0)), "cache eviction changed placements");
        Set<String> missing = new HashSet<>(RemasterCatalog.ids());
        missing.removeAll(found);
        // Turning an entrance can reject a narrow dry bank. Resolve any missing ID with the production locator,
        // then run exactly the same owner, biome, support and navigability assertions; never waive coverage.
        for (String id : new ArrayList<>(missing)) {
            if ("forgotten_lake_court".equals(id)) continue;
            RemasterSite alternate = RemasterPlanner.nearest(SEED, id, -4096, -2048, 4);
            if (alternate == null || !"natural-prefab".equals(alternate.layout)) continue;
            geometry(alternate);
            found.add(id);
            missing.remove(id);
            sites++;
        }
        check(missing.equals(Collections.singleton("forgotten_lake_court")), "missing land sites " + missing);
        System.out.println("PASS: " + sites + " sites, " + found.size()
            + " land IDs, stable industrial anchors, dry footings and owner-order parity.");
    }
}
