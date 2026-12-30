// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.ChunkClampedSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.prosperity.ProsperityTerrainProfile;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;

/** Only the population owner's new slice writes rock, explicit air, interactive blocks and one-shot entities. */
public final class RemasterWorldgen {

    private static final int TREE_SOURCE_X = 160, TREE_SOURCE_Z = 152;

    private RemasterWorldgen() {}

    public static boolean allowed(World w, RemasterSite s) {
        return RemasterRollout.allowsGeneration(s) && !"tree-overlay".equals(s.layout)
            && RemasterData.get(w)
                .allowsSavedPlacement(s);
    }

    public static boolean generate(World w, int cx, int cz) {
        return !generateSites(w, cx, cz).isEmpty();
    }

    /** The population pass also needs the actual saved/planned owners for this chunk's vegetation mask. */
    public static Collection<RemasterSite> generateSites(World w, int cx, int cz) {
        if (w.isRemote) return Collections.emptyList();
        RemasterData data = RemasterData.get(w);
        Map<String, RemasterSite> sites = new LinkedHashMap<>();
        // Keep saved identities, including Y, but freeze all paused IDs and nonstandard variants.
        for (RemasterSite s : data.inChunk(cx, cz))
            if (RemasterRollout.allowsGeneration(s) && !"tree-overlay".equals(s.layout)) sites.put(s.id(), s);
        for (RemasterSite s : RemasterPlanner.near(w.getSeed(), cx, cz))
            if (s.intersects(cx, cz) && allowed(w, s) && data.site(s.id()) == null) sites.put(s.id(), s);
        for (RemasterSite s : sites.values()) placeChunk(w, s, cx, cz);
        return sites.isEmpty() ? Collections.emptyList() : sites.values();
    }

    /** Keep buildings, sparse props, explicitly cleared paths and entry aprons free of later low vegetation. */
    public static BlockSink uncoveredGround(Collection<RemasterSite> sites, int cx, int cz, BlockSink sink) {
        boolean[] occupied = new boolean[256];
        int bx = cx << 4, bz = cz << 4;
        for (RemasterSite site : sites) {
            RemasterPrefab plan = site.plan();
            if ("nature".equals(RemasterRuntime.string(plan.metadata, "category", ""))) {
                int ex = site.entryX(), ez = site.entryZ();
                for (int x = Math.max(bx, ex - 2); x <= Math.min(bx + 15, ex + 2); x++)
                    for (int z = Math.max(bz, ez - 2); z <= Math.min(bz + 15, ez + 2); z++)
                        occupied[Footings.index(x, z)] = true;
                int x0 = bx - site.x, z0 = bz - site.z;
                for (int lx = Math.floorDiv(x0, 16); lx <= Math.floorDiv(x0 + 15, 16); lx++)
                    for (int lz = Math.floorDiv(z0, 16); lz <= Math.floorDiv(z0 + 15, 16); lz++)
                        for (RemasterPrefab.Run run : plan.slice(lx, lz)) {
                            int z = site.z + run.z;
                            if ((z >> 4) != cz) continue;
                            int from = site.x + run.x;
                            for (int x = Math.max(bx, from); x < Math.min(bx + 16, from + run.length); x++)
                                occupied[Footings.index(x, z)] = true;
                        }
            } else {
                int endX = Math.min(bx + 15, site.maxX()), endZ = Math.min(bz + 15, site.maxZ());
                int startZ = Math.max(bz, site.minZ());
                for (int x = Math.max(bx, site.minX()); x <= endX; x++)
                    for (int z = startZ; z <= endZ; z++) occupied[Footings.index(x, z)] = true;
            }
        }
        for (boolean blocked : occupied) if (!blocked)
            return (x, y, z, block, meta, flags) -> owned(x, y, z, cx, cz) && !occupied[Footings.index(x, z)]
                && sink.setBlock(x, y, z, block, meta, flags);
        return null; // No open column. Skip even the surface probes in ProsperityDecorPlacer.
    }

    private static boolean owned(int x, int y, int z, int cx, int cz) {
        return y >= 1 && y <= 254 && (x >> 4) == cx && (z >> 4) == cz;
    }

    public static RemasterPrefab activePlan(World w, RemasterSite s) {
        return s.plan();
    }

    /** Survey once per owner chunk. Explicit AIR below a foundation must not excavate its own support. */
    private static final class Footings {

        private final int[] bottom = new int[256];
        private final byte[] authored;
        private final boolean[] covered = new boolean[256];
        private final int floor, ex, ez;
        private final boolean weather, nature;
        private final RemasterSite site;
        private final SceneApron apron;

        Footings(RemasterSite s, RemasterPrefab p, int cx, int cz) {
            site = s;
            JsonObject placement = s.descriptor()
                .getAsJsonObject("placement")
                .getAsJsonObject("futurePlacement");
            JsonArray entrance = placement.getAsJsonArray("entrance");
            floor = s.y + entrance.get(1)
                .getAsInt();
            ex = s.x + entrance.get(0)
                .getAsInt();
            ez = s.z + entrance.get(2)
                .getAsInt();
            String category = placement.get("category")
                .getAsString();
            weather = "small".equals(category) || "ruin".equals(category);
            nature = "nature".equals(category);
            boolean inside = (cx << 4) > s.x + p.min[0] && (cx << 4) + 15 < s.x + p.max[0]
                && (cz << 4) > s.z + p.min[2]
                && (cz << 4) + 15 < s.z + p.max[2];
            apron = s.apron == 0 || inside ? null : new SceneApron(s, p, placement, floor, ex, ez);
            authored = nature ? new byte[256] : null;
            int support = floor + (nature ? 1 : 0);
            int x0 = (cx << 4) - s.x, z0 = (cz << 4) - s.z;
            for (int lx = Math.floorDiv(x0, 16); lx <= Math.floorDiv(x0 + 15, 16); lx++)
                for (int lz = Math.floorDiv(z0, 16); lz <= Math.floorDiv(z0 + 15, 16); lz++)
                    for (RemasterPrefab.Run r : p.slice(lx, lz)) {
                        boolean air = "minecraft:air#0".equals(p.palette[r.paletteIndex]);
                        int y = s.y + r.y, z = s.z + r.z;
                        if (air && (!nature || y <= floor || y > floor + 2)) continue;
                        for (int i = 0; i < r.length; i++) {
                            int x = s.x + r.x + i;
                            if (!owned(x, y, z, cx, cz)) continue;
                            int index = index(x, z);
                            if (nature && y > floor && y <= floor + 2) authored[index] |= 1 << (y - floor - 1);
                            if (air) continue;
                            if (y > floor) covered[index] = true;
                            if (y <= support && (bottom[index] == 0 || bottom[index] > y)) bottom[index] = y;
                        }
                    }
        }

        private static int index(int x, int z) {
            return (x & 15) + (z & 15) * 16;
        }

        private boolean entrance(int x, int z) {
            return Math.abs(x - ex) <= 2 && Math.abs(z - ez) <= 2;
        }

        private String soil(int x, int z) {
            return SceneApron.soil(site.seed, x, z);
        }

        int support(BlockSink sink, int cx, int cz) {
            int writes = 0;
            for (int i = 0; i < bottom.length; i++) {
                int x = (cx << 4) + (i & 15), z = (cz << 4) + (i >> 4);
                int base = bottom[i];
                if (apron != null && base == 0) {
                    int placed = apron.place(sink, x, z);
                    if (placed >= 0) {
                        writes += placed;
                        continue;
                    }
                }
                boolean route = entrance(x, z);
                if (base == 0 && !route) continue;
                int ground = ProsperityTerrainProfile.heightAt(site.seed, x, z);
                int target = base == 0 ? floor : base - 1;
                for (int y = ground + 1; y <= target; y++) {
                    String material = y == floor ? soil(x, z) : "gtsr:ProsperityStone";
                    if (owned(x, y, z, cx, cz) && sink.setBlock(x, y, z, material, 0, 2)) writes++;
                }
                if (nature && route
                    && base == 0
                    && ground > floor
                    && sink.setBlock(x, floor, z, soil(x, z), 0, BlockSink.FLAG_POPULATE)) writes++;
                // Dig out only the apron and buried footprints. Authored walls and props go in afterwards.
                int clearTo = route ? ground : floor;
                if (nature) clearTo = route ? floor + 2 : Math.min(floor + 2, ground);
                for (int y = floor + 1; y <= clearTo; y++) {
                    if (nature && (authored[i] & (1 << (y - floor - 1))) != 0) continue;
                    if (owned(x, y, z, cx, cz) && sink.setBlock(x, y, z, "minecraft:air", 0, BlockSink.FLAG_POPULATE))
                        writes++;
                }
            }
            return writes;
        }

        boolean preserve(int x, int y, int z) {
            int base = bottom[index(x, z)];
            return base == 0 ? y <= floor : y < base;
        }

        boolean wornEdge(int x, int y, int z) {
            // Weather exposed paving only. Never replace a wall, an actor's plinth or the entry walk.
            if (!weather || y != floor || covered[index(x, z)] || entrance(x, z)) return false;
            int edge = Math.min(Math.min(x - site.minX(), site.maxX() - x), Math.min(z - site.minZ(), site.maxZ() - z));
            if (edge > 2) return false;
            double patch = GTSRWorldgenHash.valueNoise(site.seed ^ 0x534F494CL, x / 4D, z / 4D);
            return patch + GTSRWorldgenHash.unitNoise(site.seed, x, z) * .28D > edge * .38D - .26D;
        }
    }

    /** Pure production geometry entrypoint also used by the offline owner-chunk harness. */
    public static int geometry(RemasterSite s, RemasterPrefab p, BlockSink sink, int cx, int cz) {
        if (!RemasterRollout.allowsGeneration(s) || "tree-overlay".equals(s.layout)) return 0;
        int writes = 0;
        int localX0 = (cx << 4) - s.x, localZ0 = (cz << 4) - s.z;
        // The expansion ring already has a dedicated height branch. Its AIR also shapes the dunes.
        Footings footings = "natural-prefab".equals(s.layout) && !"fiction_expansion_project".equals(s.prefab)
            ? new Footings(s, p, cx, cz)
            : null;
        if (footings != null) writes += footings.support(sink, cx, cz);
        for (int lx = Math.floorDiv(localX0, 16); lx <= Math.floorDiv(localX0 + 15, 16); lx++)
            for (int lz = Math.floorDiv(localZ0, 16); lz <= Math.floorDiv(localZ0 + 15, 16); lz++)
                for (RemasterPrefab.Run r : p.slice(lx, lz)) {
                    String key = p.palette[r.paletteIndex];
                    if (s.originalSpawners && key.startsWith("gtsr:draft6_spawner_")) key = "minecraft:air#0";
                    int split = key.lastIndexOf('#');
                    String block = split < 0 ? key : key.substring(0, split);
                    int meta = split < 0 ? 0 : Integer.parseInt(key.substring(split + 1));
                    for (int i = 0; i < r.length; i++) {
                        int x = s.x + r.x + i, y = s.y + r.y, z = s.z + r.z;
                        if (!owned(x, y, z, cx, cz)) continue;
                        if (footings != null && "minecraft:air".equals(block) && footings.preserve(x, y, z)) continue;
                        if (footings != null && footings.wornEdge(x, y, z)
                            && (block.equals("gtsr:ruins_masonry") || block.equals("gtsr:ruins_slag_masonry")
                                || block.equals("gtsr:ruins_mossroot_paving"))) {
                            if (sink.setBlock(x, y, z, footings.soil(x, z), 0, 2)) writes++;
                        } else if (sink.setBlock(x, y, z, block, meta, 2)) writes++;
                    }
                }
        // An old save may have generated only half a site. Keep its remaining cages on the original
        // coordinates too. Existing owner chunks are protected by their normal geometry flags.
        if (s.originalSpawners && p.metadata.has("originalSpawners")) {
            for (JsonElement element : p.metadata.getAsJsonArray("originalSpawners")) {
                JsonObject cage = element.getAsJsonObject();
                int x = s.x + cage.get("x")
                    .getAsInt();
                int y = s.y + cage.get("y")
                    .getAsInt();
                int z = s.z + cage.get("z")
                    .getAsInt();
                if (!owned(x, y, z, cx, cz)) continue;
                String key = cage.get("block")
                    .getAsString();
                int split = key.lastIndexOf('#');
                if (sink.setBlock(x, y, z, key.substring(0, split), Integer.parseInt(key.substring(split + 1)), 2))
                    writes++;
            }
        }
        return writes;
    }

    public static boolean placeGeometryChunk(final World w, final RemasterSite s, int cx, int cz) {
        if (!RemasterRollout.allowsGeneration(s)) return false;
        if ("tree-overlay".equals(s.layout)) return false;
        RemasterPrefab plan = activePlan(w, s);
        final BlockSink owned = new ChunkClampedSink(w, cx, cz);
        final int[] accepted = { 0 };
        final boolean[] failed = { false };
        BlockSink resolve = (x, y, z, b, meta, flags) -> {
            if (!owned(x, y, z, cx, cz) || !w.blockExists(x, y, z)) {
                failed[0] = true;
                return false;
            }
            // Dense ruins explicitly clear their entire bounding box. Already empty cells need no tile lookup.
            if ("minecraft:air".equals(b) && w.getBlock(x, y, z) == net.minecraft.init.Blocks.air
                && w.getBlockMetadata(x, y, z) == 0) {
                accepted[0]++;
                return false;
            }
            String authored = b.toString() + "#" + meta;
            Block block = RemasterRuntime.resolve(authored);
            int actualMeta = RemasterRuntime.meta(authored);
            TileEntity before = w.getTileEntity(x, y, z);
            boolean set = owned.setBlock(x, y, z, block, actualMeta, flags);
            if (w.getBlock(x, y, z) == block && w.getBlockMetadata(x, y, z) == actualMeta) {
                accepted[0]++;
                if (set) RemasterRuntime.recordGeneratedTile(w, s, x, y, z, before);
            } else failed[0] = true;
            return set;
        };
        geometry(s, plan, resolve, cx, cz);
        return accepted[0] > 0 && !failed[0];
    }

    public static void placeChunk(World w, RemasterSite s, int cx, int cz) {
        if (!RemasterRollout.allowsGeneration(s) || w.isRemote) return;
        RemasterData d = RemasterData.get(w);
        RemasterSite saved = d.site(s.id());
        if (saved != null) s = saved;
        if (!s.intersects(cx, cz) || !allowed(w, s)) return;
        d.register(s);
        String geom = "geom:" + cx + ":" + cz;
        if (!d.flag(s.id(), geom)) {
            if (!placeGeometryChunk(w, s, cx, cz)) return;
            d.flag(s.id(), geom, true);
        }
        completeChunk(w, s, cx, cz);
    }

    /** Retry only the completion of existing geometry; never regenerate player-edited buildings. */
    public static void completeChunk(World w, RemasterSite s, int cx, int cz) {
        completeChunk(w, s, cx, cz, false);
    }

    /** Mission completion reuses spawn admission without installing nodes or admitting ordinary guards. */
    public static void completeBossChunk(World w, RemasterSite s, int cx, int cz) {
        completeChunk(w, s, cx, cz, true);
    }

    private static void completeChunk(World w, RemasterSite s, int cx, int cz, boolean bossOnly) {
        if (!RemasterRollout.allowsGeneration(s) || w.isRemote
            || !s.intersects(cx, cz)
            || !s.hasContent(cx, cz)
            || !w.blockExists(cx << 4, s.y, cz << 4)) return;
        if ("tree-overlay".equals(s.layout)) return;
        RemasterData d = RemasterData.get(w);
        if (!d.flag(s.id(), "geom:" + cx + ":" + cz)) return;
        List<JsonObject> nodes = RemasterRuntime.nodes(s);
        if (!bossOnly) for (JsonObject n : nodes) {
            int[] at = RemasterRuntime.nodePosition(w, s, n);
            if (at == null) continue;
            int x = at[0], y = at[1], z = at[2];
            String id = RemasterRuntime.string(n, "id", "");
            if (!owned(x, y, z, cx, cz) || !w.blockExists(x, y, z)) continue;
            if (RemasterRuntime.installNode(w, s, n)) d.flag(s.id(), "node:" + id, true);
        }
        if (!bossOnly && ExpandedPlaza.applies(s)) ExpandedPlaza.checkChunk(w, s, cx, cz);
        int index = 0;
        for (JsonElement e : RemasterRuntime.array(s.plan().metadata, "spawns")) {
            JsonObject spawn = e.getAsJsonObject();
            int i = index++;
            if (bossOnly && !"boss".equals(RemasterRuntime.string(spawn, "role", ""))) continue;
            int x = s.x + RemasterRuntime.integer(spawn, "x", 0), y = s.y + RemasterRuntime.integer(spawn, "y", 0),
                z = s.z + RemasterRuntime.integer(spawn, "z", 0);
            String code = RemasterRuntime.string(spawn, "code", "");
            if (!owned(x, y, z, cx, cz) || !w.blockExists(x, y, z)
                || d.flag(s.id(), "entity:" + i)
                || code.isEmpty()
                || ("compact-prefab".equals(s.layout) && "dr-09".equals(code))
                || "dc-10".equals(code)) continue;
            if (spawn.has("spawn") && !spawn.get("spawn")
                .getAsBoolean()) continue;
            if (d.flag(s.id(), "dead:" + RemasterRuntime.string(spawn, "id", Integer.toString(i)))
                || !RemasterRuntime.spawnReady(w, s, spawn)) continue;
            EntityOldEcho echo = RemasterSpawn.spawn(
                w,
                EchoKind.byCode(code),
                s.id(),
                x + .5,
                y,
                z + .5,
                i,
                "boss".equals(RemasterRuntime.string(spawn, "role", "")));
            if (echo != null) {
                net.minecraft.nbt.NBTTagCompound position = new net.minecraft.nbt.NBTTagCompound();
                position.setDouble("x", echo.posX);
                position.setDouble("y", echo.posY);
                position.setDouble("z", echo.posZ);
                d.state(s.id())
                    .setTag("spawn-pos:" + RemasterRuntime.string(spawn, "id", Integer.toString(i)), position);
                d.flag(s.id(), "entity:" + i, true);
            }
        }
    }

    /** Record the real native tree owner after its original generator admitted this chunk. */
    public static void treeOverlay(World w, int ax, int az, int y0, int cx, int cz) {
        RemasterSite site = new RemasterSite(
            "forgotten_lake_court",
            0,
            w.getSeed(),
            ax - TREE_SOURCE_X,
            y0,
            az - TREE_SOURCE_Z,
            "tree-overlay");
        if (w.isRemote || !RemasterRollout.allowsGeneration(site)) return;
        RemasterData data = RemasterData.get(w);
        data.register(site);
        if (data.site(site.id()) == null) return; // Unreadable saved progress is frozen, never recreated as empty.
        if (site.intersects(cx, cz)) data.flag(site.id(), "geom:" + cx + ":" + cz, true);
    }
}
