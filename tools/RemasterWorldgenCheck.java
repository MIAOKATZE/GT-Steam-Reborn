// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.world.biome.BiomeGenBase;

import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority;
import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority.BiomeId;
import com.miaokatze.gtsr.common.dimension.prosperity.ChunkProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.ProsperityTerrainProfile;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.ChestTier;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterCatalog;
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

    private static int habitat(int x, int z) {
        if (GTSRVoronoiRiverField.isSanzuColumn(SEED, x, z)) return 4;
        if (GTSRVoronoiRiverField.isDryRiverColumn(SEED, x, z)) return 5;
        return ProsperityTerrainProfile.chainRosterIndexAt(SEED, x >> 2, z >> 2);
    }

    private static long key(int x, int y, int z) {
        return (long) x << 36 | (z & 0xfffffffL) << 8 | y;
    }

    private static Map<Long, String> write(RemasterSite site, boolean reverse) {
        Map<Long, String> blocks = new HashMap<>();
        List<int[]> chunks = new ArrayList<>();
        for (int cx = site.minX() >> 4; cx <= site.maxX() >> 4; cx++)
            for (int cz = site.minZ() >> 4; cz <= site.maxZ() >> 4; cz++)
                chunks.add(new int[] { cx, cz });
        if (reverse) Collections.reverse(chunks);
        RemasterPrefab plan = site.plan();
        for (int[] chunk : chunks) {
            int cx = chunk[0], cz = chunk[1];
            check(RemasterPlanner.near(site.seed, cx, cz).stream().anyMatch(s -> s.id().equals(site.id())),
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
        for (int x = s.minX(); x <= s.maxX(); x++) for (int z = s.minZ(); z <= s.maxZ(); z++) {
            int h = ProsperityTerrainProfile.heightAt(SEED, x, z);
            check(ChunkProviderProsperityRuins.naturalWaterTopAt(SEED, x, z) < 0, "water " + s.id());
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
        check(expected.equals(biomes[habitat(s.entryX(), s.entryZ())]), "wrong habitat " + s.id());
        List<JsonObject> nodes = RemasterRuntime.nodes(s);
        check(nodes.size() == 1, "natural site needs one interaction " + s.id());
        JsonObject cache = nodes.get(0);
        int tier = ChestTier.resolveTier(s, cache);
        check(tier >= 1 && tier <= 2 && "direct".equals(cache.get("unlockMode").getAsString())
            && "gtsr:SealedChest#2".equals(cache.get("block").getAsString()), "cache binding " + s.id());
        int x = s.x + cache.get("x").getAsInt(), y = s.y + cache.get("y").getAsInt();
        int z = s.z + cache.get("z").getAsInt();
        check("gtsr:SealedChest#2".equals(blocks.get(key(x, y, z))), "missing cache " + s.id());
        check(AIR.equals(blocks.get(key(x, y + 1, z))), "lid obstructed " + s.id());
        for (int p = s.entryZ(); p < z; p++) {
            check(AIR.equals(blocks.get(key(x, y, p))) && AIR.equals(blocks.get(key(x, y + 1, p))),
                "cache approach " + s.id());
        }
        RemasterSite found = RemasterPlanner.nearest(SEED, s.prefab, s.entryX(), s.entryZ(), 1);
        check(found != null && found.id().equals(s.id()), "locate mismatch " + s.id());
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
                check(s.minY() >= 1 && s.maxY() <= 254, s.id());
                for (RemasterSite other : planned)
                    if (s != other && s.overlaps(other.minX(), other.minZ(), other.maxX(), other.maxZ(), 0))
                        throw new AssertionError(s.id() + " overlaps " + other.id());
                if (!found.add(s.prefab) || !"natural-prefab".equals(s.layout)
                    || "fiction_expansion_project".equals(s.prefab)) continue;
                geometry(s);
            }
        }
        check(initial.equals(snapshot(0, 0)), "cache eviction changed placements");
        Set<String> missing = new HashSet<>(RemasterCatalog.ids());
        missing.removeAll(found);
        check(missing.equals(Collections.singleton("forgotten_lake_court")), "missing land sites " + missing);
        System.out.println("PASS: " + sites + " sites, " + found.size()
            + " land IDs, stable industrial anchors, dry footings and owner-order parity.");
    }
}
