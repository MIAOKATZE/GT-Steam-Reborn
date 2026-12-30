// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.prosperity.CompactSceneTerrain;
import com.miaokatze.gtsr.common.dimension.prosperity.ProsperityTerrainProfile;
import com.miaokatze.gtsr.common.dimension.prosperity.TerrainVariants;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.GrottoCarver;

/** Population and locate use the same seed-only lattice, priority and terrain admission. */
public final class FutureStructurePlanner {

    private static final int CELL = CompactSceneTerrain.CELL_SIZE;
    private static final int LAKE = 4, RIVERBED = 5, GAP = 12;
    private static final Map<String, List<String>> POOLS = new LinkedHashMap<>();
    private static final Map<String, Grid> BY_ID = new LinkedHashMap<>();
    private static final Grid[] GRIDS = { new Grid("medium", 384, 90, 0x4D454449554D3832L),
        new Grid("small", 160, 90, 0x534D414C4C38324CL), new Grid("ruin", 160, 90, 0x5255494E5338324CL),
        new Grid("nature", 128, 90, 0x57494C4453495445L) };
    private static final int RADIUS;

    static {
        int radius = 0;
        for (String id : RemasterCatalog.ids()) {
            if (!isFuture(id)) continue;
            JsonObject p = placement(id);
            for (Grid grid : GRIDS) if (grid.name.equals(
                p.get("category")
                    .getAsString())) {
                        BY_ID.put(id, grid);
                        int roster = habitat(
                            p.get("biome")
                                .getAsString());
                        POOLS.computeIfAbsent(grid.name + roster, unused -> new ArrayList<>())
                            .add(id);
                        JsonArray size = RemasterCatalog.descriptor(id, 0)
                            .getAsJsonArray("nominal");
                        RemasterSite footprint = new RemasterSite(
                            id,
                            0,
                            0,
                            -size.get(0)
                                .getAsInt() / 2,
                            0,
                            -size.get(2)
                                .getAsInt() / 2,
                            "natural-prefab");
                        radius = Math.max(
                            radius,
                            Math.max(
                                Math.max(-footprint.minX(), footprint.maxX()),
                                Math.max(-footprint.minZ(), footprint.maxZ())));
                    }
        }
        RADIUS = radius;
    }

    // Share raw surveys and final admission under one budget. A search for another prefab may only need the former.
    private static final Map<String, Candidate> CACHE = new LinkedHashMap<String, Candidate>(256, .75f, true) {

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Candidate> e) {
            return size() > 8192;
        }
    };

    private FutureStructurePlanner() {}

    public static boolean isFuture(String id) {
        return RemasterCatalog.ids()
            .contains(id)
            && RemasterCatalog.descriptor(id, 0)
                .getAsJsonObject("placement")
                .has("futurePlacement");
    }

    private static JsonObject placement(String id) {
        return RemasterCatalog.descriptor(id, 0)
            .getAsJsonObject("placement")
            .getAsJsonObject("futurePlacement");
    }

    private static int habitat(String biome) {
        if (biome.startsWith("grassland") || biome.startsWith("rusted_steppe")) return 0;
        if (biome.startsWith("forest") || biome.startsWith("gearwork_forest")) return 1;
        if (biome.startsWith("brass_desert")) return 2;
        if (biome.startsWith("swamp")) return 3;
        if (biome.startsWith("lake")) return LAKE;
        if (biome.startsWith("rivers")) return RIVERBED;
        throw new IllegalArgumentException("Unknown structure habitat " + biome);
    }

    static int habitatAt(long seed, int x, int z) {
        if (GTSRVoronoiRiverField.isSanzuColumn(seed, x, z)) return LAKE;
        if (GTSRVoronoiRiverField.isDryRiverColumn(seed, x, z)) return RIVERBED;
        return ProsperityTerrainProfile.chainRosterIndexAt(seed, x >> 2, z >> 2);
    }

    private static final class Grid {

        final String name;
        final int spacing, percent;
        final long salt;

        Grid(String name, int spacing, int percent, long salt) {
            this.name = name;
            this.spacing = spacing;
            this.percent = percent;
            this.salt = salt;
        }

        void collect(long seed, int minX, int minZ, int maxX, int maxZ, List<Candidate> result) {
            for (int ix = Math.floorDiv(minX, spacing); ix <= Math.floorDiv(maxX, spacing); ix++)
                for (int iz = Math.floorDiv(minZ, spacing); iz <= Math.floorDiv(maxZ, spacing); iz++) {
                    long h = GTSRWorldgenHash.cellSeed(seed, ix, iz, salt);
                    if ("nature".equals(name)) h = GTSRWorldgenHash.splitmix64(h);
                    if (Math.floorMod(h, 100) >= percent) continue;
                    int cx = ix * spacing + spacing / 2 + (int) Math.floorMod(h >>> 8, spacing / 3) - spacing / 6;
                    int cz = iz * spacing + spacing / 2 + (int) Math.floorMod(h >>> 32, spacing / 3) - spacing / 6;
                    if (cx >= minX && cx <= maxX && cz >= minZ && cz <= maxZ)
                        result.add(new Candidate(this, cx, cz, h));
                }
        }
    }

    private static final class Candidate {

        final Grid grid;
        final int cx, cz;
        final long rank;
        private RemasterSite raw, admitted;
        private boolean resolved;

        Candidate(Grid grid, int cx, int cz, long rank) {
            this.grid = grid;
            this.cx = cx;
            this.cz = cz;
            this.rank = rank;
        }

        boolean nature() {
            return "nature".equals(grid.name);
        }

        boolean winsAgainst(Candidate other) {
            if (nature() != other.nature()) return !nature();
            int order = Long.compareUnsigned(rank, other.rank);
            if (order == 0) order = grid.name.compareTo(other.grid.name);
            if (order == 0) order = Integer.compare(cx, other.cx);
            return order < 0 || order == 0 && cz < other.cz;
        }

        RemasterSite footprint(long seed) {
            if (GTSRVoronoiRiverField.lakeWaterAt(seed, cx, cz)) return null;
            int habitat = habitatAt(seed, cx, cz);
            // Larger buildings stand back from narrow channels. A bank must actually meet the
            // channel, not just share the underlying land biome. Small finds use the exact column.
            if (!nature() && habitat < LAKE) {
                int reach = "medium".equals(grid.name) ? 32 : 12;
                for (int dx = -reach; dx <= reach && habitat < LAKE; dx += reach)
                    for (int dz = -reach; dz <= reach && habitat < LAKE; dz += reach) {
                        if (dx == 0 && dz == 0) continue;
                        if (GTSRVoronoiRiverField.isSanzuColumn(seed, cx + dx, cz + dz)) habitat = LAKE;
                        else if (GTSRVoronoiRiverField.isDryRiverColumn(seed, cx + dx, cz + dz)) habitat = RIVERBED;
                    }
            }
            List<String> pool = POOLS.get(grid.name + habitat);
            if (pool == null) return null;
            String id = pool.get((int) Math.floorMod(rank >>> 16, pool.size()));
            JsonArray size = RemasterCatalog.descriptor(id, 0)
                .getAsJsonArray("nominal");
            return new RemasterSite(
                id,
                0,
                seed,
                cx - size.get(0)
                    .getAsInt() / 2,
                0,
                cz - size.get(2)
                    .getAsInt() / 2,
                "natural-prefab");
        }

        private Candidate survey(long seed) {
            String key = seed + ":" + grid.name + ":" + cx + ":" + cz;
            Candidate cached = CACHE.get(key);
            if (cached != null) return cached;
            raw = footprint(seed);
            CACHE.put(key, this);
            return this;
        }

        RemasterSite resolve(long seed, String target) {
            Candidate slot = survey(seed);
            if (slot.raw == null || target != null && !target.equals(slot.raw.prefab)) return null;
            if (!slot.resolved) {
                slot.admitted = slot.admit(seed, slot.raw);
                slot.resolved = true;
            }
            return slot.admitted;
        }

        private RemasterSite admit(long seed, RemasterSite s) {
            int margin = RADIUS + GAP;
            List<Candidate> nearby = new ArrayList<>();
            for (Grid layer : GRIDS) {
                if (!nature() && "nature".equals(layer.name)) continue;
                layer.collect(seed, s.minX() - margin, s.minZ() - margin, s.maxX() + margin, s.maxZ() + margin, nearby);
            }
            // Compare raw footprints, never the outcomes of an earlier chunk's admission.
            for (Candidate other : nearby) if (other.winsAgainst(this)) {
                RemasterSite o = other.survey(seed).raw;
                if (o != null && s.overlaps(o.minX(), o.minZ(), o.maxX(), o.maxZ(), GAP)) return null;
            }
            for (int gx = Math.floorDiv(s.minX() - 24, CELL); gx <= Math.floorDiv(s.maxX() + 24, CELL); gx++)
                for (int gz = Math.floorDiv(s.minZ() - 24, CELL); gz <= Math.floorDiv(s.maxZ() + 24, CELL); gz++)
                    for (CompactSceneTerrain.Branch b : CompactSceneTerrain.cell(seed, gx, gz))
                        if (b.overlaps(s.minX(), s.minZ(), s.maxX(), s.maxZ(), 24)) return null;
            JsonArray entry = placement(s.prefab).getAsJsonArray("entrance");
            int ex = s.x + entry.get(0)
                .getAsInt(), ez = s.z
                    + entry.get(2)
                        .getAsInt();
            if (nature() && habitatAt(seed, ex, ez) != habitat(
                placement(s.prefab).get("biome")
                    .getAsString()))
                return null;
            int floor = ProsperityTerrainProfile.heightAt(seed, ex, ez);
            int y = floor - entry.get(1)
                .getAsInt();
            if (y + s.minY() < 8 || y + s.maxY() > 250 || !drySite(seed, s, floor, ex, ez, nature())) return null;
            if (nature()) return s.atSurface(y, 0);
            int width = apronWidth(seed, s, floor);
            return width >= 0 && SceneApron.accessible(s, ex, ez, width, floor) ? s.atSurface(y, width) : null;
        }
    }

    static synchronized List<RemasterSite> near(long seed, int bx, int bz) {
        // Population only pays for slots touching this chunk. The largest radius includes entry aprons.
        List<Candidate> local = new ArrayList<>();
        int r = RADIUS + 8;
        for (Grid grid : GRIDS) grid.collect(seed, bx - r, bz - r, bx + 15 + r, bz + 15 + r, local);
        if (local.isEmpty()) return Collections.emptyList();
        List<RemasterSite> sites = new ArrayList<>();
        for (Candidate c : local) {
            RemasterSite site = c.resolve(seed, null);
            if (site != null && site.overlaps(bx, bz, bx + 15, bz + 15, 8)) sites.add(site);
        }
        return sites;
    }

    public static List<RemasterSite> cell(long seed, int gx, int gz) {
        CellSearch search = beginCell(seed, gx, gz);
        while (!search.done()) search.step();
        return search.result();
    }

    public static CellSearch beginCell(long seed, int gx, int gz) {
        return beginCell(seed, gx, gz, null);
    }

    public static CellSearch beginCell(long seed, int gx, int gz, String target) {
        return new CellSearch(seed, gx, gz, target);
    }

    public static final class CellSearch {

        private final long seed;
        private final String target;
        private final List<Candidate> owned = new ArrayList<>();
        private final List<RemasterSite> sites = new ArrayList<>();
        private int slot;
        private final CompactSceneTerrain.CellSearch compact;

        private CellSearch(long seed, int gx, int gz, String target) {
            this.seed = seed;
            this.target = target;
            compact = CompactSceneTerrain.beginCell(seed, gx, gz);
            for (Grid grid : GRIDS) if (target == null || grid == BY_ID.get(target))
                grid.collect(seed, gx * CELL, gz * CELL, (gx + 1) * CELL - 1, (gz + 1) * CELL - 1, owned);
        }

        public boolean done() {
            return slot == owned.size();
        }

        public List<RemasterSite> result() {
            return done() ? Collections.unmodifiableList(sites) : null;
        }

        public void step() {
            synchronized (FutureStructurePlanner.class) {
                if (done()) return;
                if (!compact.done()) {
                    compact.step();
                    return;
                }
                RemasterSite site = owned.get(slot++)
                    .resolve(seed, target);
                if (site != null) sites.add(site);
            }
        }
    }

    // Conservative upper bound on every natural water source. Relaxation only lowers pool tops.
    // Avoid constructing the provider's 384 x 384 water field for a single distant locate probe.
    private static boolean unsafe(long seed, int x, int z, int height) {
        if (GTSRVoronoiRiverField.lakeWaterAt(seed, x, z)) return true;
        int roster = ProsperityTerrainProfile.chainRosterIndexAt(seed, x >> 2, z >> 2);
        if (roster == 2) return ProsperityTerrainProfile.windArchOpeningAt(seed, x, z);
        if (roster != 3) return false;
        // The provider cuts the grotto after heightAt, before any of our owner chunks. A closed
        // throat also has a thin roof that a buried floor could breach.
        if (GrottoCarver.grottoSiteAt(seed, x, z)) return true;
        if (height >= GTSRVoronoiRiverField.poolLevelAt(seed, x, z, 3) - 1) return false;
        return GTSRVoronoiRiverField.swampPoolWaterAt(seed, x, z, 3) || TerrainVariants.swampTieredAt(seed, x, z, 3);
    }

    private static int relief(long seed, int x, int z, int floor) {
        int h = ProsperityTerrainProfile.heightAt(seed, x, z);
        return unsafe(seed, x, z, h) ? Integer.MAX_VALUE : Math.abs(h - floor);
    }

    // Keep the widest dry skirt that can grade back to the unmodified bank in two-block courses.
    // Only the doorway needs one-block treads. Both skirts stay within the original 12-block gap.
    private static int apronWidth(long seed, RemasterSite s, int floor) {
        int limit = SceneApron.maxWidth(s.descriptor());
        int width = -1;
        for (int d = 1; d <= limit + 1; d++) {
            int x0 = s.minX() - d, x1 = s.maxX() + d, z0 = s.minZ() - d, z1 = s.maxZ() + d;
            int rise = 0;
            for (int x = x0; x <= x1; x++) {
                rise = Math.max(rise, Math.max(relief(seed, x, z0, floor), relief(seed, x, z1, floor)));
                if (rise == Integer.MAX_VALUE) return width;
            }
            for (int z = z0 + 1; z < z1; z++) {
                rise = Math.max(rise, Math.max(relief(seed, x0, z, floor), relief(seed, x1, z, floor)));
                if (rise == Integer.MAX_VALUE) return width;
            }
            if (rise <= 2 * d) width = d - 1;
            else if (rise > 2 * d + 8) break;
        }
        return width;
    }

    private static boolean drySite(long seed, RemasterSite s, int floor, int ex, int ez, boolean nature) {
        double[] lake = new double[5];
        for (int dx = -320; dx <= 320; dx += 128) for (int dz = -320; dz <= 320; dz += 128) {
            GTSRVoronoiRiverField.lakeCellCenterAt(seed, ex + dx, ez + dz, lake);
            if ((int) lake[2] == Integer.MIN_VALUE) continue;
            int ax = (int) Math.round(lake[0]), az = (int) Math.round(lake[1]);
            if (s.overlaps(ax - 176, az - 176, ax + 176, az + 176, 16)
                && GTSRVoronoiRiverField.lakeAt(seed, ax, az) < GTSRVoronoiRiverField.LAKE_ISLAND) return false;
        }
        for (int x = ex - 2; x <= ex + 2; x++) for (int z = ez - 2; z <= ez + 2; z++) {
            int h = x == ex && z == ez ? floor : ProsperityTerrainProfile.heightAt(seed, x, z);
            if (Math.abs(h - floor) > (nature ? 1 : 2) || unsafe(seed, x, z, h)) return false;
        }
        int minX = s.minX() - 1, minZ = s.minZ() - 1, maxX = s.maxX() + 1, maxZ = s.maxZ() + 1;
        int limit = nature ? 2
            : "medium".equals(
                placement(s.prefab).get("category")
                    .getAsString()) ? 9 : 6;
        // A terraced footing can extend further downhill than the exposed walls can cut into the hill.
        int drop = nature ? limit : limit + 2;
        // Reject steep sites cheaply before checking every column including the one-block dry rim.
        for (int stride = 8; stride >= 1; stride /= 8)
            for (int x = minX; x <= maxX; x += stride) for (int z = minZ; z <= maxZ; z += stride) {
                // The apron already passed a stricter test. The fine pass fills only the holes in the coarse grid.
                if (Math.abs(x - ex) <= 2 && Math.abs(z - ez) <= 2) continue;
                if (stride == 1 && (((x - minX) | (z - minZ)) & 7) == 0) continue;
                int h = ProsperityTerrainProfile.heightAt(seed, x, z);
                if (h - floor > limit || floor - h > drop || unsafe(seed, x, z, h)) return false;
            }
        return true;
    }
}
