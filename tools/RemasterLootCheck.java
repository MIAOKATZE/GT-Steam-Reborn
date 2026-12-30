// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime.array;
import static com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime.string;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.storage.MapStorage;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.BaseSparseWorld;
import com.miaokatze.gtsr.ContractSupport;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.RuinSite;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.RuinsEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BlockSealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.ChestTier;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.FutureStructurePlanner;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterCatalog;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterWorldgen;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.IslandMegaTree;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.ProsperityDecorPlacer;

/** Run on the development classpath including test classes. Pass --samples for tab-separated site observations. */
public final class RemasterLootCheck {
    private static final int SEEDS = 64;
    private static boolean samples, positions;

    private static final class Scene extends BaseSparseWorld {
        long seed;
        Map<String, TileEntitySealedChest> boxes;

        static Scene create(long seed) throws Exception {
            Scene world = ContractSupport.allocate(Scene.class);
            ContractSupport.set(world, "provider", new WorldProviderSurface());
            ContractSupport.set(world, "perWorldStorage", new MapStorage(null));
            world.seed = seed;
            world.boxes = new HashMap<>();
            return world;
        }

        public long getSeed() { return seed; }
        public int getActualHeight() { return 256; }
        public int getBlockMetadata(int x, int y, int z) { return getTileEntity(x, y, z).blockMetadata; }
        public boolean setBlockMetadataWithNotify(int x, int y, int z, int meta, int flags) {
            getTileEntity(x, y, z).blockMetadata = meta;
            return true;
        }
        public boolean blockExists(int x, int y, int z) { return true; }
        public void markTileEntityChunkModified(int x, int y, int z, TileEntity tile) {}
        public void markBlockForUpdate(int x, int y, int z) {}
        public void func_147453_f(int x, int y, int z, Block block) {}

        public TileEntitySealedChest getTileEntity(int x, int y, int z) {
            return boxes.get(x + ":" + y + ":" + z);
        }

        public Block getBlock(int x, int y, int z) {
            return getTileEntity(x, y, z) == null ? null : ForgottenLakeEncounterRegistry.sealedChest;
        }

        public boolean setBlock(int x, int y, int z, Block block, int meta, int flags) {
            String key = x + ":" + y + ":" + z;
            check(block == ForgottenLakeEncounterRegistry.sealedChest && y > 0 && y < 255, key);
            TileEntitySealedChest tile = new TileEntitySealedChest();
            tile.setWorldObj(this);
            tile.xCoord = x;
            tile.yCoord = y;
            tile.zCoord = z;
            tile.blockMetadata = meta;
            check(boxes.put(key, tile) == null, "overlap " + key);
            return true;
        }
    }

    // Coordinates relative to the prefab origin (or the foot of the tree for the lake court).
    private static void sample(long seed, String scene, String mode, int tier, TileEntitySealedChest tile,
        RemasterSite site) {
        if (!samples) return;
        String row = seed + "\t" + scene + "\t" + mode + "\t" + tier;
        if (positions) row += "\t" + (tile.xCoord - (site == null ? 0 : site.x))
            + "\t" + (tile.yCoord - (site == null ? 64 : site.y)) + "\t" + (tile.zCoord - (site == null ? 0 : site.z));
        System.out.println(row);
    }

    private static void court(long seed, int layout) throws Exception {
        Scene world = Scene.create(seed);
        ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(world);
        String id = ForgottenLakeEncounterStructure.encounterId(world, 0, 0);
        data.registerLayout(id, layout);
        int guards = data.remaining(id);
        // Seed entity admissions only. The actual chunk initializer owns all box placements and grades.
        data.createdNode(id, "king");
        for (int i = 0; i < guards; i++) data.createdNode(id, "guard" + i);
        for (int i = 0; i < 50; i++) data.createdNode(id, "wildBee82:" + i);
        for (int i = 0; i < 8; i++) data.createdNode(id, "beeSpawner82:" + i);
        int height = ProsperityDecorPlacer.islandTreeHeightAt(seed, 0, 0);
        for (int cx = -10; cx <= 10; cx++) for (int cz = -10; cz <= 10; cz++)
            ForgottenLakeEncounterStructure.initializeChunk(world, 0, 0, 64, height, cx, cz);
        check(data.layoutVersion(id) == layout, "court layout changed on initialization");
        int[] counts = new int[8];
        if (layout >= 3) for (int[] p : IslandMegaTree.courtTips(seed, 0, 0, 64, height, layout >= 4)) {
            TileEntitySealedChest tile = world.getTileEntity(p[0], p[1], p[2]);
            check(tile != null && tile.getTier() <= 2, "missing branch chest");
        }
        String scene = layout == 2 ? "savedCourt" : layout == 3 ? "savedCourtV3" : "forgotten_lake_court";
        for (TileEntitySealedChest tile : world.boxes.values()) {
            tile.updateEntity();
            String mode = tile.getSealKind();
            int tier = tile.getTier();
            boolean direct = mode.equals("click"), king = mode.equals("boss");
            check(direct == tile.isSealReady(), "court initial " + mode);
            check(direct ? tier <= 2 : king ? tier >= 3 : mode.equals("guards") && tier >= 2 && tier <= 4,
                "court " + mode);
            if (!king && tier == 4) check(tile.getPlatformId() >= 5, "early platform IV");
            if (tier == 5) check(tile.yCoord >= 64 + height, "LuV outside throne");
            counts[direct ? tier - 1 : king ? tier + 2 : tier]++;
            sample(seed, scene, mode, tier, tile, null);
        }
        int[] expected = layout >= 3 ? new int[] { 3, 19, 2, 7, 3, 1, 3, 5 } : new int[] { 0, 0, 6, 0, 0, 1, 3, 5 };
        check(Arrays.equals(counts, expected), Arrays.toString(counts));
        for (int i = 0; i < guards; i++) {
            check(!data.kingReady(id), "early king");
            data.guardDied(id, i);
            TileEntitySealedChest.refresh(world, id);
            for (TileEntitySealedChest tile : world.boxes.values())
                check(tile.isSealReady() == ("click".equals(tile.getSealKind())
                    || data.platformCleared(id, tile.getPlatformId())), "court guard " + i);
        }
        check(data.kingReady(id), "dormant king");
        data.kingDied(id);
        TileEntitySealedChest.refresh(world, id);
        for (TileEntitySealedChest tile : world.boxes.values()) check(tile.isSealReady(), "locked throne");
    }

    /** Replay the actual owner-chunk writes once per layout. Subsequent seeds use the same packaged geometry. */
    private static void geometry(Scene world, RemasterSite site) {
        for (int cx = site.minX() >> 4; cx <= site.maxX() >> 4; cx++)
            for (int cz = site.minZ() >> 4; cz <= site.maxZ() >> 4; cz++) geometry(world, site, cx, cz);
        check(world.boxes.size() == array(site.plan().metadata, "lootPlan7").size(), "geometry " + site.id());
    }

    private static void geometry(Scene world, RemasterSite site, int cx, int cz) {
        RemasterWorldgen.geometry(site, site.plan(), (x, y, z, block, meta, flags) -> {
            if ("gtsr:SealedChest".equals(block)) {
                world.setBlock(x, y, z, ForgottenLakeEncounterRegistry.sealedChest, meta, flags);
                RemasterRuntime.recordGeneratedTile(world, site, x, y, z, null);
            }
            return true;
        }, cx, cz);
    }

    /** A claimed cache left of a chunk seam must not reappear at the revised location on the right. */
    private static void savedBoundary() throws Exception {
        Scene world = Scene.create(42);
        RemasterData data = RemasterData.get(world);
        RemasterSite active = new RemasterSite("iron_pan", 0, 42, 9, 80, 48, "natural-prefab");
        NBTTagCompound old = active.save();
        old.removeTag("planRevision");
        RemasterSite original = RemasterSite.read(old);
        String owner = original.id();
        data.register(original);
        geometry(world, original, 0, 3);
        data.flag(owner, "geom:0:3", true);
        RemasterWorldgen.completeChunk(world, original, 0, 3);
        TileEntitySealedChest cache = world.getTileEntity(15, 81, 53);
        check(cache != null && RemasterRuntime.chestReady(cache), "original cache not admitted");
        data.flag(owner, "claimed:" + cache.getRemasterNode(), true);
        check(!RemasterRuntime.chestReady(cache), "old reward repeated");
        world.boxes.clear();
        NBTTagCompound save = new NBTTagCompound();
        data.writeToNBT(save);
        data.readFromNBT(save);
        RemasterWorldgen.placeChunk(world, active, 0, 3);
        check(world.boxes.isEmpty(), "completed owner regenerated");
        RemasterSite pending = data.inChunk(1, 3).get(0);
        check(pending.id().equals(active.id()) && !data.flag(owner, "geom:1:3"), "lost pending owner");
        geometry(world, pending, 1, 3);
        data.flag(owner, "geom:1:3", true);
        RemasterWorldgen.placeChunk(world, active, 1, 3);
        check(world.boxes.isEmpty(), "pending owner created another reward");
        geometry(world, active, 1, 3);
        check(world.boxes.size() == 1, "fixture no longer moves the cache across the seam");
    }

    private static JsonObject group(RemasterSite site, String id) {
        for (JsonElement e : array(site.plan().metadata, "encounterClusters7"))
            if (id.equals(string(e.getAsJsonObject(), "id", ""))) return e.getAsJsonObject();
        throw new AssertionError(site.id() + " missing " + id);
    }

    /** Start with a cleared site, then withdraw each witness separately. */
    private static void requireGroup(TileEntitySealedChest tile, JsonObject cluster, NBTTagCompound state) {
        for (JsonElement member : array(cluster, "members")) {
            String key = "dead:" + member.getAsString();
            state.setBoolean(key, false);
            check(!RemasterRuntime.chestReady(tile), tile.getRemasterNode() + " skipped " + key);
            state.setBoolean(key, true);
        }
        for (JsonElement cage : array(cluster, "sealedSpawners")) {
            String id = cage.getAsString();
            requireCage(tile, state, id);
        }
        RemasterSite site = RemasterData.get(tile.getWorldObj()).site(tile.getRemasterSite());
        if (RemasterRuntime.industrialBossSite(site)) {
            String group = string(cluster, "id", "");
            for (JsonElement entry : array(site.plan().metadata, "spawnerPlan")) {
                JsonObject cage = entry.getAsJsonObject();
                if (group.equals(string(cage, "module", ""))) requireCage(tile, state, string(cage, "id", ""));
            }
        }
    }

    private static void requireCage(TileEntitySealedChest tile, NBTTagCompound state, String id) {
        state.setBoolean("destroyed:" + id, false);
        check(!RemasterRuntime.chestReady(tile), "intact cage " + id);
        state.setBoolean("destroyed:" + id, true);
        NBTTagCompound ledger = state.getCompoundTag("spawner:" + id);
        ledger.setInteger("deadCount", 0);
        check(!RemasterRuntime.chestReady(tile), "living reinforcement " + id);
        ledger.setInteger("deadCount", 1);
    }

    private static void survivingGuard(boolean original) throws Exception {
        Scene world = Scene.create(47);
        RemasterData data = RemasterData.get(world);
        RemasterSite site = new RemasterSite("fallen_foundry", 0, 47, 0, 90, 0);
        if (original) {
            NBTTagCompound anchor = site.save();
            anchor.removeTag("planRevision");
            anchor.removeTag("distributedSpawners");
            site = RemasterSite.read(anchor);
        }
        RemasterSite other = new RemasterSite("fallen_foundry", 0, 47, 800, 90, 0);
        data.register(site);
        data.register(other);
        String id = site.id(), cage = "fallen_foundry-spawner-0";
        JsonObject reward = null;
        for (JsonObject node : RemasterRuntime.nodes(site))
            if ("mould-reward".equals(string(node, "id", ""))) reward = node;
        check(reward != null && RemasterRuntime.installNode(world, site, reward), "casting reward");
        TileEntitySealedChest chest = world.boxes.values().iterator().next();
        chest.updateEntity();
        check(chest.cageMark(0) != 0 && chest.cageMark(1) != 0 && chest.cageMark(2) == 0, "two casting marks");
        int index = 0;
        for (JsonElement spawn : array(site.plan().metadata, "spawns")) {
            data.flag(id, "entity:" + index, true);
            RemasterRuntime.death(world, id, index++);
        }
        check(!chest.isSealReady() && chest.remainingTargets() == 2, "same-zone cages still intact");
        for (String owner : new String[] { id, other.id() }) {
            data.flag(owner, "destroyed:" + cage, true);
            data.flag(owner, "destroyed:fallen_foundry-spawner-1", true);
            data.flag(owner, "spawner-admitted:" + cage + ":0", true);
            NBTTagCompound ledger = new NBTTagCompound();
            ledger.setInteger("serial", 1);
            data.state(owner).setTag("spawner:" + cage, ledger);
        }
        chest.onChunkUnload();
        NBTTagCompound written = new NBTTagCompound();
        data.writeToNBT(written);
        data.readFromNBT(written);
        chest.updateEntity();
        RemasterRuntime.death(world, other.id() + ":spawn:" + cage, 0);
        RemasterRuntime.death(world, id + ":spawn:" + cage, 1);
        check(chest.cageMark(0) == 0 && chest.remainingTargets() == 1 && !RemasterRuntime.chestReady(chest),
            "foreign death or empty cage cleared the surviving guard");
        RemasterRuntime.death(world, id + ":spawn:" + cage, 0);
        RemasterRuntime.death(world, id + ":spawn:" + cage, 0);
        check(chest.isSealReady() && chest.remainingTargets() == 0 && RemasterRuntime.chestReady(chest),
            "last reinforcement failed to release the seal");
        check(data.state(id).getCompoundTag("spawner:" + cage).getInteger("deadCount") == 1, "duplicate credit");
        chest.onChunkUnload();
    }

    private static void reserve(TileEntitySealedChest tile, NBTTagCompound state, boolean factory) {
        String code = "boss-dead:" + (factory ? "dc-08" : "dc-02");
        state.setBoolean("boss-dead", false);
        state.setBoolean(code, false);
        int steps = factory ? 2 : 3;
        for (int step = 0; step <= steps; step++) {
            state.setInteger("industrialAwakening", step);
            check(RemasterRuntime.chestReady(tile) == (step == steps), "awakening " + tile.getRemasterNode());
        }
        state.removeTag("industrialAwakening");
        state.setBoolean("mission-boss-ready", true);
        check(RemasterRuntime.chestReady(tile), "completed mission " + tile.getRemasterNode());
        state.setBoolean("mission-boss-ready", false);
        state.setBoolean("boss-dead", true);
        state.setBoolean(code, true);
    }

    private static void victory(Scene world, RemasterSite site) {
        RemasterData data = RemasterData.get(world);
        String id = site.id();
        data.flag(id, "boss-dead", true);
        data.flag(id, "boss-dead:do-01", true);
        data.flag(id, "court-victory", true);
        for (TileEntitySealedChest tile : world.boxes.values())
            if (tile.getRemasterNode().startsWith("antimeme-vault-"))
                check(!RemasterRuntime.chestReady(tile), "unrelated victory " + id);
        data.flag(id, "boss-dead", false);
        data.flag(id, "boss-dead:do-01", false);
        data.flag(id, "court-victory", false);
        data.flag(id, RemasterData.OBSERVER_VICTORY, true);
        TileEntitySealedChest.refresh(world, id);
        JsonObject test = new JsonObject();
        test.addProperty("unlockMode", "combat");
        test.addProperty("combatModule", "antimeme-victory");
        test.addProperty("tier", 5);
        for (String suffix : new String[] { "", "-1", "00", "10", "a" }) {
            test.addProperty("id", "antimeme-vault-" + suffix);
            check(ChestTier.resolveTier(site, test) <= 2, "invalid victory chest " + suffix);
        }
        test.addProperty("id", "antimeme-vault-0");
        test.addProperty("unlockMode", "direct");
        check(ChestTier.resolveTier(site, test) <= 2, "unguarded victory chest");
    }

    private static void prefab(long seed, String id, boolean saved) throws Exception {
        Scene world = Scene.create(seed);
        String layout = FutureStructurePlanner.isFuture(id) ? "natural-prefab" : "compact-prefab";
        RemasterSite site = new RemasterSite(id, 0, seed, -128, 80, 256, layout);
        if (saved) {
            NBTTagCompound anchor = site.save();
            anchor.removeTag("planRevision");
            anchor.removeTag("distributedSpawners");
            site = RemasterSite.read(anchor);
        }
        RemasterData data = RemasterData.get(world);
        data.register(site);
        String owner = site.id();
        NBTTagCompound state = data.state(owner);
        JsonObject plan = site.plan().metadata;
        String category = string(plan, "category", "");
        boolean medium = "medium".equals(category), factory = "subsided_factory".equals(id);
        boolean dungeon = factory || "fallen_foundry".equals(id);
        boolean expansion = "fiction_expansion_project".equals(id);
        if (seed == 0) geometry(world, site);
        for (JsonObject n : RemasterRuntime.nodes(site)) {
            String key = n.get("id").getAsString();
            if (!"chest".equals(string(n, "role", ""))) continue;
            check(RemasterRuntime.installNode(world, site, n), owner + " install " + key);
            int[] pos = RemasterRuntime.nodePosition(world, site, n);
            TileEntitySealedChest tile = world.getTileEntity(pos[0], pos[1], pos[2]);
            if (seed == 0) {
                String lid = RemasterRuntime.material(site.plan(), pos[0] - site.x, pos[1] + 1 - site.y, pos[2] - site.z);
                check("minecraft:air#0".equals(lid), "blocked lid " + key);
            }
            if (saved) {
                NBTTagCompound old = new NBTTagCompound();
                old.setInteger("x", pos[0]);
                old.setInteger("y", pos[1]);
                old.setInteger("z", pos[2]);
                old.setString("encounter", owner);
                old.setString("remasterSite", owner);
                old.setString("remasterNode", key);
                old.setInteger("tier", 5);
                tile.readFromNBT(old);
            }
            tile.updateEntity();
            check(tile.getTier() == ChestTier.resolveTier(data.site(owner), n)
                && tile.getTier() == RemasterRuntime.rewardTier(tile), "unstable grade " + key);
            check(tile.isSealReady() == "direct".equals(string(n, "unlockMode", "")), "initial lock " + key);
        }
        check(world.boxes.size() == array(plan, "lootPlan7").size() && !world.boxes.isEmpty(), owner);
        for (JsonObject n : RemasterRuntime.nodes(site)) {
            if (!"spawner".equals(string(n, "role", ""))) continue;
            String key = n.get("id").getAsString();
            state.setBoolean("destroyed:" + key, true);
            NBTTagCompound ledger = new NBTTagCompound();
            ledger.setInteger("serial", 1);
            ledger.setInteger("deadCount", 1);
            state.setTag("spawner:" + key, ledger);
        }
        int index = 0;
        for (JsonElement e : array(plan, "spawns")) {
            JsonObject spawn = e.getAsJsonObject();
            if (!spawn.has("spawn") || spawn.get("spawn").getAsBoolean()) {
                data.flag(owner, "entity:" + index, true);
                RemasterRuntime.death(world, owner, index);
            }
            index++;
        }
        if (expansion) victory(world, site);
        int vaults = 0, reserves = 0, deep = 0;
        for (JsonElement e : array(plan, "lootPlan7")) {
            JsonObject n = e.getAsJsonObject();
            String mode = string(n, "unlockMode", ""), key = string(n, "id", "");
            int[] pos = RemasterRuntime.nodePosition(world, site, n);
            TileEntitySealedChest tile = world.getTileEntity(pos[0], pos[1], pos[2]);
            check(tile.isRemasterNode(owner, key), key);
            int tier = tile.getTier();
            check(tier >= 1 && tier <= 5, key);
            if ("nature".equals(category)) check("direct".equals(mode) && world.boxes.size() == 1, id);
            if ("combat".equals(mode) && expansion) {
                check("antimeme-victory".equals(string(n, "combatModule", "")) && key.matches("antimeme-vault-[0-9]")
                    && tier == 5 && "boss".equals(tile.getSealKind()) && tile.isSealReady(), "victory " + key);
                state.setBoolean(RemasterData.OBSERVER_VICTORY, false);
                check(!RemasterRuntime.chestReady(tile), "missing victory " + key);
                state.setBoolean(RemasterData.OBSERVER_VICTORY, true);
                vaults++;
            } else if ("combat".equals(mode)) {
                String module = string(n, "combatModule", "");
                JsonObject cluster = group(site, module);
                boolean boss = dungeon && module.equals(factory ? "factory-boss-group" : "foundry-boss-group");
                check((boss ? "boss" : "guards").equals(tile.getSealKind()), key);
                check(RemasterRuntime.chestReady(tile), "locked after combat " + owner + " " + key);
                requireGroup(tile, cluster, state);
                if (boss) {
                    boolean fixed = key.matches("deep-vault-[0-2]");
                    if (fixed) {
                        check(tier == 5, "deep grade " + key);
                        deep++;
                    }
                    check(tier >= 4 && (factory ? pos[1] - site.y == (saved ? -7 : fixed ? -49 : -39)
                        : pos[2] < site.entryZ() - 64), "core location " + key);
                    if (tier == 5) vaults++;
                    String kill = "boss-dead:" + (factory ? "dc-08" : "dc-02");
                    state.setBoolean(kill, false);
                    check(!RemasterRuntime.chestReady(tile), "missing kill " + key);
                    state.setBoolean(kill, true);
                } else if (dungeon && key.matches("reserve-[0-2]")) {
                    check(tier == 4 && (!factory || pos[1] < site.y), "reserve " + key);
                    reserve(tile, state, factory);
                    reserves++;
                } else if (medium && module.equals(id + "-boss-group")) {
                    check(tier == 3 || tier == 4, key);
                    JsonObject guards = group(site, id + "-guard-group");
                    check(array(guards, "members").size() > 0 && array(guards, "sealedSpawners").size() > 0, id);
                    String guard = "dead:" + array(guards, "members").get(0).getAsString();
                    state.setBoolean(guard, false);
                    check(RemasterRuntime.chestReady(tile) == (tier == 3), "captain gate " + key);
                    state.setBoolean(guard, true);
                    if (tier == 4) {
                        vaults++;
                        requireGroup(tile, guards, state);
                    }
                } else {
                    boolean defended = array(cluster, "members").size() >= 3 || array(cluster, "sealedSpawners").size() > 0;
                    check(tier <= (defended ? 3 : 2), key);
                }
            } else {
                boolean read = "story".equals(mode);
                check(tier <= 2 && (read || "direct".equals(mode)), key);
                check((read ? "story" : "click").equals(tile.getSealKind()), key);
                if (read) {
                    state.setBoolean("story-read:" + string(n, "storyNode", ""), false);
                    check(!RemasterRuntime.chestReady(tile), "skipped reading " + key);
                    state.setBoolean("story-read:" + string(n, "storyNode", ""), true);
                }
            }
            check(RemasterRuntime.chestReady(tile), "locked after completion " + owner + " " + key);
            state.setBoolean("claimed:" + key, true);
            if (expansion) state.setBoolean("boss-dead:do-01", true);
            check(!RemasterRuntime.chestReady(tile), "repeat claim " + key);
            tile.onChunkUnload();
            sample(seed, saved ? "savedFactory" : id, "boss".equals(tile.getSealKind()) ? "boss" : mode, tier, tile,
                site);
        }
        check(vaults == (expansion ? 10 : saved || medium ? 1 : dungeon ? 4 : 0), "vault count " + owner);
        check(deep == reserves && deep == (dungeon && !saved ? 3 : 0), "reserve count " + owner);
        if (expansion || dungeon) {
            int expected = expansion ? 18 : saved ? 25 : factory ? 45 : 50;
            check(world.boxes.size() == expected, "supply count " + owner);
        }
        if (expansion) {
            NBTTagCompound snapshot = new NBTTagCompound();
            data.writeToNBT(snapshot);
            data.readFromNBT(snapshot);
            check(data.flag(owner, RemasterData.OBSERVER_VICTORY), "lost victory " + owner);
            for (int i = 0; i < 10; i++)
                check(data.flag(owner, "claimed:antimeme-vault-" + i), "lost claim " + i);
        }
    }

    public static void main(String[] args) throws Exception {
        positions = Arrays.asList(args).contains("--positions");
        samples = positions || Arrays.asList(args).contains("--samples");
        ForgottenLakeEncounterRegistry.sealedChest = new BlockSealedChest();
        savedBoundary();
        survivingGuard(false);
        survivingGuard(true);
        Scene world = Scene.create(0);
        for (int kind = 2; kind < RuinSite.NAMES.length; kind++) {
            RuinSite minor = new RuinSite(0, kind, 0, 64, 0, 0);
            RuinsEncounterData.get(world).registerSite(minor);
            world.setBlock(kind, 64, 0, ForgottenLakeEncounterRegistry.sealedChest, 2, 2);
            TileEntitySealedChest tile = world.getTileEntity(kind, 64, 0);
            tile.initialize(5, minor.id(), -1);
            check(tile.getTier() <= 2, minor.id());
        }
        for (String id : RemasterCatalog.ids()) for (long seed = -SEEDS / 2; seed < SEEDS / 2; seed++) {
            if (id.equals("forgotten_lake_court")) {
                court(seed, 2);
                court(seed, 3);
                court(seed, 4);
            } else prefab(seed, id, false);
            if (id.equals("subsided_factory")) prefab(seed, id, true);
        }
        System.out.println("PASS " + RemasterCatalog.ids().size() + " scenes + savedFactory + savedCourt + savedCourtV3, "
            + SEEDS + " seeds, " + ContractSupport.checks() + " checks");
    }
}
