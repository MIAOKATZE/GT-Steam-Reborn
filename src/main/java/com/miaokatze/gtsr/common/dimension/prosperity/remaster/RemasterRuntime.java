// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverCombat;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntityUnsealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.HistoryProgress;

import cpw.mods.fml.common.registry.GameRegistry;

/** Immutable authored ownership plus server-only named state, independent of legacy encounter masks. */
public final class RemasterRuntime {

    private static final Map<String, List<JsonObject>> NODE_CACHE = new LinkedHashMap<String, List<JsonObject>>(
        16,
        .75f,
        true) {

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<JsonObject>> eldest) {
            return size() > 16;
        }
    };

    private RemasterRuntime() {}

    public static String string(JsonObject o, String key, String fallback) {
        return o.has(key) && !o.get(key)
            .isJsonNull() ? o.get(key)
                .getAsString() : fallback;
    }

    public static int integer(JsonObject o, String key, int fallback) {
        return o.has(key) && !o.get(key)
            .isJsonNull() ? o.get(key)
                .getAsInt() : fallback;
    }

    public static JsonArray array(JsonObject o, String key) {
        return o.has(key) && o.get(key)
            .isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
    }

    public static void register() {
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(new RetryTicker());
        GameRegistry.registerTileEntity(TileRemasterNode.class, "gtsr.remasterNode7");
        RemasterBlocks.setInteractionHandler(new RemasterBlocks.InteractionHandler() {

            public boolean activate(World w, int x, int y, int z, EntityPlayer player) {
                return activateNode(w, x, y, z, player);
            }

            public TileEntity createTileEntity(World w, int meta, String id) {
                return new TileRemasterNode();
            }

            public float hardness(World w, int x, int y, int z, float fallback) {
                TileEntity t = w.getTileEntity(x, y, z);
                if (t instanceof com.miaokatze.gtsr.common.dimension.prosperity.altar.TileSpacetimeAltarStory)
                    return -1;
                if (!(t instanceof TileRemasterNode)) return fallback;
                TileRemasterNode tile = (TileRemasterNode) t;
                if (tile.isBeeSpawner()) return 5F;
                if (w.isRemote && "spawner".equals(tile.role)) return spawnerHardness(tile);
                if (node(tile) == null) return fallback;
                if (!"spawner".equals(tile.role)) return -1;
                return spawnerHardness(tile);
            }
        });
    }

    /** The exact block callback, separated from FML registration so world-generation integration can exercise it. */
    public static boolean activateNode(World world, int x, int y, int z, EntityPlayer player) {
        if (world.isRemote) return true;
        TileEntity actual = world.getTileEntity(x, y, z);
        if (actual instanceof com.miaokatze.gtsr.common.dimension.prosperity.altar.TileSpacetimeAltarStory)
            return com.miaokatze.gtsr.common.dimension.prosperity.altar.SpacetimeAltarStory
                .read(player, (com.miaokatze.gtsr.common.dimension.prosperity.altar.TileSpacetimeAltarStory) actual);
        if (!(actual instanceof TileRemasterNode)) return false;
        TileRemasterNode tile = (TileRemasterNode) actual;
        if (tile.isBeeSpawner() || !valid(player, tile) || disabledRole(tile.role)) return false;
        if ("memory".equals(tile.role) || "story".equals(tile.role)) return action(player, tile, 100);
        if ("spawner".equals(tile.role)) {
            JsonObject dial = view(tile);
            IChatComponent state = !dial.has("spent") ? new ChatComponentTranslation("gtsr.seal.cage.closed")
                : dial.get("spent")
                    .getAsBoolean()
                        ? new ChatComponentTranslation("gtsr.seal.cage.broken")
                        : new ChatComponentTranslation(
                            "gtsr.seal.cage.live",
                            integer(dial, "count", 0),
                            integer(dial, "quota", 0));
            player.addChatMessage(state.setChatStyle(new ChatStyle().setBold(true)));
            return true;
        }
        return false;
    }

    /** Every interactive coordinate is derived from the packaged prefab, including readable units. */
    public static synchronized List<JsonObject> nodes(RemasterSite s) {
        String cages = s.originalSpawners ? "originalSpawners" : "spawnerPlan";
        String cacheKey = s.prefab + ":" + s.variant + ":" + s.planRevision + ":" + cages;
        List<JsonObject> cached = NODE_CACHE.get(cacheKey);
        if (cached != null) return cached;
        Map<String, JsonObject> out = new LinkedHashMap<>();
        JsonObject m = s.plan().metadata;
        for (JsonElement e : array(m, "nodes")) {
            JsonObject n = e.getAsJsonObject();
            String role = string(n, "role", "");
            if (role.equals("memory") || role.equals("story")) putNode(out, s, n, role);
        }
        for (String name : new String[] { "lootPlan7", cages }) for (JsonElement e : array(m, name)) {
            JsonObject n = e.getAsJsonObject();
            putNode(out, s, n, name.equals("lootPlan7") ? "chest" : "spawner");
        }
        List<JsonObject> result = java.util.Collections.unmodifiableList(new ArrayList<>(out.values()));
        NODE_CACHE.put(cacheKey, result);
        return result;
    }

    /** Bounded, loaded-owner retries; successful entity/chest ledgers remain authoritative. */
    public static final class RetryTicker {

        private final Map<World, Integer> cursors = new java.util.WeakHashMap<>();

        @cpw.mods.fml.common.eventhandler.SubscribeEvent
        public void worldTick(cpw.mods.fml.common.gameevent.TickEvent.WorldTickEvent event) {
            World world = event.world;
            if (event.phase != cpw.mods.fml.common.gameevent.TickEvent.Phase.END || world.isRemote
                || !(world.provider instanceof WorldProviderProsperityRuins)
                || world.getTotalWorldTime() % 40 != 0) return;
            List<RemasterData.GeneratedOwner> owners = RemasterData.get(world)
                .retryOwners();
            if (owners.isEmpty()) return;
            int start = Math.floorMod(cursors.getOrDefault(world, 0), owners.size()), scanned = 0, completed = 0;
            while (scanned < Math.min(64, owners.size()) && completed < 16) {
                RemasterData.GeneratedOwner owner = owners.get((start + scanned) % owners.size());
                scanned++;
                if (!RemasterRollout.allowsGeneration(owner.site)) continue;
                if (!world.getChunkProvider()
                    .chunkExists(owner.x, owner.z)) continue;
                RemasterWorldgen.completeChunk(world, owner.site, owner.x, owner.z);
                completed++;
            }
            cursors.put(world, (start + scanned) % owners.size());
        }
    }

    private static void putNode(Map<String, JsonObject> out, RemasterSite s, JsonObject source, String role) {
        JsonObject n = new com.google.gson.JsonParser().parse(source.toString())
            .getAsJsonObject();
        if (disabledRole(role) || source.has("runtimeEnabled") && !source.get("runtimeEnabled")
            .getAsBoolean() || string(source, "id", "").equals("entrance-story-board") || source.has("navigationHint"))
            return;
        n.addProperty("role", role);
        int x = integer(n, "x", 0), y = integer(n, "y", 0), z = integer(n, "z", 0);
        String block = string(n, "block", material(s.plan(), x, y, z));
        if (!block.contains(":")) block = "gtsr:" + block;
        if (!block.contains("#")) block += "#0";
        // A readable plaque/pedestal needs its own tile even when the author used a native decorative support.
        RemasterBlock authored = RemasterBlocks.get(block.split("#")[0]);
        if ((role.equals("memory") || role.equals("story"))
            && (authored == null || !authored.hasTileEntity(meta(block)))) {
            block = "gtsr:draft_pressure_console#0";
        }
        if (role.equals("chest")) block = "gtsr:SealedChest#" + RemasterFacing.nodeMeta(s, n);
        if (role.equals("spawner")) {
            // Old cages keep their coordinates, but the released workstations use the same stable cage IDs.
            if (s.originalSpawners && !n.has("module")) {
                for (JsonElement row : array(s.plan().metadata, "spawnerPlan")) {
                    JsonObject cage = row.getAsJsonObject();
                    if (string(n, "id", "").equals(string(cage, "id", "")) && cage.has("module"))
                        n.add("module", cage.get("module"));
                }
            }
            int slot = 0;
            for (JsonObject other : out.values()) if ("spawner".equals(string(other, "role", ""))) slot++;
            if (industrialBossSite(s)) {
                String module = string(n, "module", "");
                boolean linked = false;
                for (JsonElement entry : array(s.plan().metadata, "lootPlan7"))
                    if (!module.isEmpty() && module.equals(string(entry.getAsJsonObject(), "combatModule", "")))
                        linked = true;
                if (!linked) slot = -1;
            }
            n.addProperty("sealSlot", slot);
        }
        if ("fiction_expansion_project".equals(s.prefab)) {
            if (string(n, "id", "").startsWith("witness-") && n.has("relicId"))
                block = "gtsr:fiction_witness_pedestal#0";
            else if ("core-story-reading".equals(string(n, "id", ""))) block = "gtsr:fiction_starter#0";
        }
        n.addProperty("block", block);
        out.put(x + "," + y + "," + z, n);
    }

    public static String material(RemasterPrefab p, int x, int y, int z) {
        for (RemasterPrefab.Run run : p.slice(Math.floorDiv(x, 16), Math.floorDiv(z, 16))) {
            if (run.y == y && run.z == z && x >= run.x && x < run.x + run.length) return p.palette[run.paletteIndex];
        }
        return "minecraft:air#0";
    }

    /** Called only for the new tile identity produced by an admitted natural geometry write. */
    public static void recordGeneratedTile(World world, RemasterSite site, int x, int y, int z, TileEntity before) {
        if (!RemasterRollout.allowsGeneration(site)) return;
        TileEntity current = world.getTileEntity(x, y, z);
        if (world.isRemote || current == null || current == before || current.getWorldObj() != world) return;
        if (current instanceof TileRemasterNode) {
            TileRemasterNode node = (TileRemasterNode) current;
            if (node.siteId.isEmpty() && node.nodeId.isEmpty() && node.role.isEmpty()) recordOrigin(current, site);
        } else if (current instanceof TileEntitySealedChest) {
            TileEntitySealedChest chest = (TileEntitySealedChest) current;
            if (chest.getRemasterSite()
                .isEmpty()
                && chest.getRemasterNode()
                    .isEmpty()
                && chest.getEncounterId()
                    .isEmpty()
                && chest.getOpeningTicks() < 0) recordOrigin(current, site);
        }
    }

    private static void recordOrigin(TileEntity tile, RemasterSite site) {
        NBTTagCompound origin = new NBTTagCompound();
        origin.setString("site", site.id());
        origin.setInteger("x", tile.xCoord);
        origin.setInteger("y", tile.yCoord);
        origin.setInteger("z", tile.zCoord);
        if (tile instanceof TileRemasterNode) ((TileRemasterNode) tile).geometryOrigin = origin;
        else((TileEntitySealedChest) tile).remasterGeometryOrigin = origin;
        tile.markDirty();
    }

    static boolean generatedFor(TileEntity tile, RemasterSite site) {
        NBTTagCompound origin = tile instanceof TileRemasterNode ? ((TileRemasterNode) tile).geometryOrigin
            : ((TileEntitySealedChest) tile).remasterGeometryOrigin;
        return site.id()
            .equals(origin.getString("site")) && tile.xCoord == origin.getInteger("x")
            && tile.yCoord == origin.getInteger("y")
            && tile.zCoord == origin.getInteger("z");
    }

    /** Recover a naturally created empty tile after a delayed save or chunk load, without touching geometry. */
    public static boolean initializeNatural(TileEntity tile) {
        World world = tile.getWorldObj();
        if (world == null || world.isRemote) return false;
        NBTTagCompound origin = tile instanceof TileRemasterNode ? ((TileRemasterNode) tile).geometryOrigin
            : tile instanceof TileEntitySealedChest ? ((TileEntitySealedChest) tile).remasterGeometryOrigin
                : new NBTTagCompound();
        RemasterData data = RemasterData.get(world);
        RemasterSite site = data.site(origin.getString("site"));
        if (!RemasterRollout.allowsGeneration(site) || !generatedFor(tile, site)) return false;
        for (JsonObject node : nodes(site)) {
            if (!atNode(tile, site, node)) continue;
            if (!installNode(world, site, node)) return false;
            data.flag(site.id(), "node:" + string(node, "id", ""), true);
            return true;
        }
        return false;
    }

    /** Authored node coordinates belong to the admitted scene anchor. */
    public static int[] nodePosition(World world, RemasterSite site, JsonObject node) {
        if (site == null || node == null) return null;
        boolean natural = "natural-prefab".equals(site.layout);
        if (!"compact-prefab".equals(site.layout) && !natural) return null;
        if (natural && !RemasterRollout.allowsGeneration(site)) return null;
        return new int[] { site.x + integer(node, "x", 0), site.y + integer(node, "y", 0),
            site.z + integer(node, "z", 0) };
    }

    private static boolean atNode(TileEntity tile, RemasterSite site, JsonObject node) {
        int[] position = nodePosition(tile.getWorldObj(), site, node);
        return position != null && tile.xCoord == position[0]
            && tile.yCoord == position[1]
            && tile.zCoord == position[2];
    }

    /** Install only after geometry admission. Existing empty player tiles never imply natural provenance. */
    public static boolean installNode(World world, RemasterSite site, JsonObject node) {
        if (world.isRemote || !RemasterRollout.allowsGeneration(site)) return false;
        int[] position = nodePosition(world, site, node);
        if (position == null) return false;
        int x = position[0], y = position[1], z = position[2];
        if (world.isRemote || y < 1 || y >= world.getActualHeight() - 1 || !world.blockExists(x, y, z)) return false;
        String role = string(node, "role", ""), id = string(node, "id", ""), key = string(node, "block", "");
        if (id.isEmpty() || role.isEmpty()) return false;
        if (role.equals("chest") && RemasterData.get(world)
            .flag(site.id(), "claimed:" + id)) return true;
        if (role.equals("spawner") && RemasterData.get(world)
            .flag(site.id(), "destroyed:" + id)) return true;
        Block block = resolve(key);
        TileEntity prior = world.getTileEntity(x, y, z);
        if (prior == null && RemasterData.get(world)
            .flag(site.id(), "node:" + id)) return false;
        if (prior instanceof TileRemasterNode) {
            TileRemasterNode existing = (TileRemasterNode) prior;
            if (!role.equals("chest") && existing.siteId.isEmpty()
                && existing.nodeId.isEmpty()
                && existing.role.isEmpty()
                && generatedFor(existing, site)
                && matches(world, x, y, z, key)) {
                existing.initialize(site.id(), id, role);
                existing.geometryOrigin = new NBTTagCompound();
                existing.markDirty();
                return true;
            }
            return site.id()
                .equals(existing.siteId) && id.equals(existing.nodeId)
                && role.equals(existing.role)
                && world.getBlock(x, y, z) == block
                && node(existing) != null;
        }
        if (prior instanceof TileEntitySealedChest && role.equals("chest")) {
            TileEntitySealedChest chest = (TileEntitySealedChest) prior;
            if (chest.getRemasterSite()
                .isEmpty()
                && chest.getRemasterNode()
                    .isEmpty()
                && generatedFor(chest, site)
                && world.getBlock(x, y, z) == ForgottenLakeEncounterRegistry.sealedChest
                && (matches(world, x, y, z, key)
                    || matches(world, x, y, z, material(site.plan(), x - site.x, y - site.y, z - site.z)))) {
                // Newly admitted authored geometry carries its palette direction until node initialization.
                if (world.getBlockMetadata(x, y, z) != meta(key)) {
                    if (!world.setBlockMetadataWithNotify(x, y, z, meta(key), 2)) return false;
                    chest.blockMetadata = meta(key);
                }
                chest.initializeRemaster(ChestTier.resolveTier(site, node), site.id(), id);
                chest.remasterGeometryOrigin = new NBTTagCompound();
                chest.markDirty();
                return true;
            }
            return chest.isRemasterNode(site.id(), id) && matches(world, x, y, z, key);
        }
        if (prior != null) return false;
        if (!world.setBlock(x, y, z, block, meta(key), 3) && !matches(world, x, y, z, key)) return false;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (role.equals("chest")) {
            if (!(tile instanceof TileEntitySealedChest)) return false;
            ((TileEntitySealedChest) tile).initializeRemaster(ChestTier.resolveTier(site, node), site.id(), id);
        } else {
            if (!(tile instanceof TileRemasterNode)) return false;
            ((TileRemasterNode) tile).initialize(site.id(), id, role);
        }
        return true;
    }

    public static JsonObject node(TileRemasterNode tile) {
        if (tile.getWorldObj() == null || tile.getWorldObj().isRemote || disabledRole(tile.role)) return null;
        RemasterData data = RemasterData.get(tile.getWorldObj());
        RemasterSite site = data.site(tile.siteId);
        if (!RemasterRollout.allowsGeneration(site)
            || "spawner".equals(tile.role) && data.flag(tile.siteId, "destroyed:" + tile.nodeId)) return null;
        for (JsonObject n : nodes(site)) if (tile.nodeId.equals(string(n, "id", "")) && atNode(tile, site, n)
            && tile.role.equals(string(n, "role", ""))
            && tile.getWorldObj()
                .getBlock(tile.xCoord, tile.yCoord, tile.zCoord) == resolve(string(n, "block", ""))
            && tile.getBlockMetadata() == meta(string(n, "block", ""))) return n;
        return null;
    }

    public static boolean valid(EntityPlayer player, TileRemasterNode tile) {
        return presentPlayer(player, tile) && node(tile) != null;
    }

    private static boolean active(World world, String id) {
        return world != null && !world.isRemote
            && RemasterRollout.allowsGeneration(
                RemasterData.get(world)
                    .site(id));
    }

    private static boolean paused(World world, String id) {
        RemasterSite site = RemasterData.get(world)
            .site(id);
        return site != null && !RemasterRollout.allowsGeneration(site);
    }

    private static boolean presentPlayer(EntityPlayer player, TileEntity tile) {
        World w = tile.getWorldObj();
        return player instanceof EntityPlayerMP && !(player instanceof FakePlayer)
            && w != null
            && !w.isRemote
            && player.worldObj == w
            && w.provider instanceof WorldProviderProsperityRuins
            && player.isEntityAlive()
            && player.getDistanceSq(tile.xCoord + .5, tile.yCoord + .5, tile.zCoord + .5) <= 64
            && w.blockExists(tile.xCoord, tile.yCoord, tile.zCoord)
            && w.getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) == tile;
    }

    public static JsonObject view(TileRemasterNode tile) {
        JsonObject out = new JsonObject(), n = node(tile);
        if (n == null) return out;
        out.addProperty("title", string(n, "label", "现场记录"));
        out.addProperty("role", tile.role);
        out.addProperty("readOnly", true);
        if ("fiction_expansion_project".equals(
            RemasterData.get(tile.getWorldObj())
                .site(tile.siteId).prefab)
            && tile.nodeId.startsWith("witness-")
            && n.has("relicId")) {
            out.addProperty("relicId", string(n, "relicId", ""));
            out.addProperty(
                "deposited",
                RemasterData.get(tile.getWorldObj())
                    .flag(tile.siteId, "witness:" + tile.nodeId));
        }
        if ("spawner".equals(tile.role)) {
            NBTTagCompound state = RemasterData.get(tile.getWorldObj())
                .state(tile.siteId)
                .getCompoundTag("spawner:" + tile.nodeId);
            int tier = spawnerTier(n);
            boolean spent = RemasterData.get(tile.getWorldObj())
                .flag(tile.siteId, "sealed:" + tile.nodeId);
            out.addProperty("tier", tier);
            out.addProperty("slot", integer(n, "sealSlot", 0));
            out.addProperty("count", state.getInteger("count"));
            out.addProperty("quota", RemasterSpawnerContract.quota(tier));
            out.addProperty("spent", spent);
            out.addProperty("unlockAt", state.getLong("unlockAt"));
            out.addProperty("pulseAt", state.getLong("pulseAt"));
            out.addProperty("rechargeAt", state.getLong("unsealAt"));
        }
        return out;
    }

    private static String recordKey(JsonObject record) {
        // Old observation halls predate the translation keys, but refer to the same memorandum.
        if ("expansion-calibration-record".equals(string(record, "id", "")))
            return "gtsr.record.expansion-calibration-record";
        return string(record, "textKey", "").trim();
    }

    private static IChatComponent recordTitle(RemasterSite site, String id) {
        for (JsonObject record : nodes(site)) {
            if (!id.equals(string(record, "id", ""))) continue;
            String key = recordKey(record);
            if (!key.isEmpty()) return new ChatComponentTranslation(key + ".title");
            String label = string(record, "label", "");
            if (!label.isEmpty()) return new ChatComponentText(label);
        }
        return new ChatComponentTranslation("gtsr.seal.fallback");
    }

    public static boolean action(EntityPlayer player, TileRemasterNode tile, int button) {
        if (disabledRole(tile.role) || !valid(player, tile) || button != 100) return false;
        if ("memory".equals(tile.role) || "story".equals(tile.role)) {
            JsonObject record = node(tile);
            RemasterSite owner = RemasterData.get(tile.getWorldObj())
                .site(tile.siteId);
            if ("fiction_expansion_project".equals(owner.prefab) && tile.nodeId.startsWith("witness-"))
                return com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionCinematic
                    .deposit(player, tile, record);
            boolean project = "fiction_expansion_project".equals(owner.prefab);
            boolean starter = project && "core-story-reading".equals(tile.nodeId);
            if (starter && player.isSneaking() && ObserverCombat.challenge(player, tile)) return true;
            String textKey = recordKey(record);
            if (!textKey.isEmpty()) player.addChatMessage(
                new ChatComponentTranslation(
                    "gtsr.seal.read",
                    new ChatComponentTranslation(textKey + ".title"),
                    new ChatComponentTranslation(textKey)));
            else if (!starter && !(project && "single-archive-submit".equals(tile.nodeId))) {
                String story = string(record, "text", "");
                if (!story.isEmpty()) player.addChatMessage(new ChatComponentText(story));
                else player
                    .addChatMessage(new ChatComponentTranslation("lore.entry.structures." + owner.prefab + ".p0"));
            }
            RemasterData ledger = RemasterData.get(tile.getWorldObj());
            if (!ledger.flag(tile.siteId, "story-read:" + tile.nodeId)) {
                ledger.flag(tile.siteId, "story-read:" + tile.nodeId, true);
                TileEntitySealedChest.refresh(tile.getWorldObj(), tile.siteId);
            }
            HistoryProgress.sceneStage(player, owner.id(), owner.prefab, "read:" + tile.nodeId, false);
            HistoryProgress.readSurvey(player, owner.prefab, tile.nodeId);
            if (industrialBossSite(owner)) IndustrialAwakening.read((EntityPlayerMP) player, owner, tile.nodeId);
            if (player instanceof EntityPlayerMP) com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionCinematic
                .read((EntityPlayerMP) player, owner, tile.nodeId);
            return true;
        }
        return false;
    }

    public static Block resolve(String key) {
        String id = key.indexOf('#') >= 0 ? key.substring(0, key.indexOf('#')) : key;
        // Authored lowercase keys and published registry names share the active construction palette.
        if (id.startsWith("gtsr:Ruins_")) id = "gtsr:ruins_" + id.substring("gtsr:Ruins_".length());
        if (id.startsWith("gtsr:Royal_")) id = "gtsr:royal_" + id.substring("gtsr:Royal_".length());
        Block block = RemasterBlocks.get(id);
        if (id.equals("minecraft:air")) block = Blocks.air;
        if (block == null && id.startsWith("gtsr:ruins_"))
            block = com.miaokatze.gtsr.common.dimension.prosperity.architecture.RuinsArchitecture
                .get(id.substring("gtsr:ruins_".length()));
        if (block == null && id.startsWith("gtsr:royal_"))
            block = com.miaokatze.gtsr.common.dimension.prosperity.architecture.RoyalArchitecture
                .get(id.substring("gtsr:royal_".length()));
        if (id.equals("gtsr:ruin_debris_rivet_plate")) block = com.miaokatze.gtsr.common.blocks.BlocksGTSR.ruinDebris;
        if (id.equals("gtsr:ruined_casing_rusted")) block = com.miaokatze.gtsr.common.blocks.BlocksGTSR.ruinedCasing;
        if (id.equals("gtsr:ProsperityStone")) block = com.miaokatze.gtsr.common.blocks.BlocksGTSR.prosperityStone;
        if (id.equals("gtsr:ProsperityZenithLog"))
            block = com.miaokatze.gtsr.common.blocks.BlocksGTSR.prosperityZenithLog;
        if (id.equals("gtsr:ProsperityJadeLeaves"))
            block = com.miaokatze.gtsr.common.blocks.BlocksGTSR.prosperityJadeLeaves;
        if (id.equals("gtsr:SealedChest")) block = ForgottenLakeEncounterRegistry.sealedChest;
        if (id.equals("gt5u:CasingBronzePlated")) block = gregtech.api.GregTechAPI.sBlockCasings1;
        if (id.equals("gt5u:CasingSolidSteel")) block = gregtech.api.GregTechAPI.sBlockCasings2;
        if (block == null && Block.blockRegistry.containsKey(id)) block = (Block) Block.blockRegistry.getObject(id);
        if (block == null) throw new IllegalArgumentException("Missing remaster material " + key);
        return block;
    }

    public static int meta(String key) {
        if (key.startsWith("gtsr:ruin_debris_rivet_plate")) return 2;
        return key.indexOf('#') >= 0 ? Integer.parseInt(key.substring(key.indexOf('#') + 1)) : 0;
    }

    private static boolean matches(World w, int x, int y, int z, String key) {
        return w.getBlock(x, y, z) == resolve(key) && w.getBlockMetadata(x, y, z) == meta(key);
    }

    public static void initializeLoaded(TileRemasterNode tile) {
        if (disabledRole(tile.role) || node(tile) == null) {
            invalidateDisplay(tile);
            return;
        }
        if (tile.role.equals("spawner")) {
            NBTTagCompound state = RemasterData.get(tile.getWorldObj())
                .state(tile.siteId);
            String key = "spawner:" + tile.nodeId;
            if (!state.hasKey(key)) state.setTag(key, new NBTTagCompound());
            if (!state.getCompoundTag(key)
                .hasKey("next"))
                state.getCompoundTag(key)
                    .setLong(
                        "next",
                        tile.getWorldObj()
                            .getTotalWorldTime() + RemasterSpawnerContract.delay(tile.getWorldObj().rand));
            RemasterData.get(tile.getWorldObj())
                .markDirty();
        }
        tile.refresh();
    }

    private static JsonObject chestNode(TileEntitySealedChest tile) {
        World world = tile.getWorldObj();
        RemasterSite site = RemasterData.get(world)
            .site(tile.getRemasterSite());
        if (world.isRemote || !RemasterRollout.allowsGeneration(site)
            || world.getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) != tile
            || world.getBlock(tile.xCoord, tile.yCoord, tile.zCoord) != ForgottenLakeEncounterRegistry.sealedChest)
            return null;
        for (JsonObject n : nodes(site)) if ("chest".equals(string(n, "role", "")) && tile.getRemasterNode()
            .equals(string(n, "id", ""))
            && atNode(tile, site, n)
            && tile.getBlockMetadata() == meta(string(n, "block", ""))) return n;
        return null;
    }

    public static String sealKind(TileEntitySealedChest tile) {
        JsonObject n = chestNode(tile);
        if (n == null) return "guards";
        String mode = string(n, "unlockMode", "");
        if ("direct".equals(mode)) return "click";
        if (!"combat".equals(mode)) return mode;
        RemasterSite owner = RemasterData.get(tile.getWorldObj())
            .site(tile.getRemasterSite());
        return ChestTier.bossReward(owner, n) || ChestTier.observerReward(owner, n) ? "boss" : "guards";
    }

    /** Re-evaluate an older, still sealed node against its saved geometry, never a player's opened inventory. */
    public static int rewardTier(TileEntitySealedChest tile) {
        JsonObject n = chestNode(tile);
        return n == null ? 0
            : ChestTier.resolveTier(
                RemasterData.get(tile.getWorldObj())
                    .site(tile.getRemasterSite()),
                n);
    }

    public static boolean chestReady(TileEntitySealedChest tile) {
        return chestReady(tile, chestNode(tile));
    }

    private static boolean chestReady(TileEntitySealedChest tile, JsonObject n) {
        if (n == null) return false;
        World w = tile.getWorldObj();
        RemasterData data = RemasterData.get(w);
        String site = tile.getRemasterSite();
        if (data.flag(site, "claimed:" + tile.getRemasterNode())) return false;
        String mode = string(n, "unlockMode", "");
        if (mode.equals("direct")) return true;
        if (mode.equals("story")) return storyReady(w, data.site(site), string(n, "storyNode", ""));
        if (mode.equals("puzzle")) {
            String puzzle = string(n, "puzzleNode", "");
            return !puzzle.isEmpty() && data.flag(site, "puzzle:" + puzzle);
        }
        RemasterSite owner = data.site(site);
        if (ChestTier.observerReward(owner, n)) return data.flag(site, RemasterData.OBSERVER_VICTORY);
        if (!mode.equals("combat") || !combatCleared(w, owner, string(n, "combatModule", ""))) return false;
        if (ChestTier.bossReward(owner, n)) {
            String code = "fallen_foundry".equals(owner.prefab) ? "dc-02" : "dc-08";
            return data.flag(site, "boss-dead:" + code);
        }
        if (tile.getTier() >= 4 && industrialBossSite(owner)) return bossReady(w, site);
        return !ChestTier.captain(owner, n) || tile.getTier() < 4
            || combatCleared(w, owner, owner.prefab + "-guard-group");
    }

    public static boolean chestClick(EntityPlayer player, TileEntitySealedChest tile) {
        World world = tile.getWorldObj();
        if (paused(world, tile.getRemasterSite()) && presentPlayer(player, tile)) {
            player.addChatMessage(new ChatComponentTranslation("gtsr.seal.reserved"));
            return false;
        }
        if (!(player instanceof EntityPlayerMP) || player instanceof FakePlayer
            || world.isRemote
            || player.worldObj != world
            || !player.isEntityAlive()
            || !(world.provider instanceof WorldProviderProsperityRuins)
            || player.getDistanceSq(tile.xCoord + .5, tile.yCoord + .5, tile.zCoord + .5) > 64) return false;
        JsonObject n = chestNode(tile);
        if (n == null) return false;
        boolean ready = chestReady(tile, n);
        if ("story".equals(string(n, "unlockMode", ""))) ready &= HistoryProgress
            .hasSceneStage(player, tile.getRemasterSite(), "read:" + string(n, "storyNode", ""));
        String mode = string(n, "unlockMode", "");
        RemasterSite owner = RemasterData.get(world)
            .site(tile.getRemasterSite());
        if (ready) {
            player.addChatMessage(new ChatComponentTranslation("gtsr.seal.opening"));
            return true;
        }
        IChatComponent clue;
        if ("story".equals(mode)) {
            clue = new ChatComponentTranslation("gtsr.seal.story", recordTitle(owner, string(n, "storyNode", "")));
        } else {
            String key;
            if (ChestTier.bossReward(owner, n)) key = "boss";
            else if (ChestTier.observerReward(owner, n)) key = "causal_observer";
            else if (industrialBossSite(owner) && tile.getTier() >= 4) key = "industrial";
            else if (ChestTier.captain(owner, n)) key = tile.getTier() == 4 ? "outpost" : "captain";
            else key = "puzzle".equals(mode) ? "puzzle" : "area";
            clue = new ChatComponentTranslation("gtsr.seal." + key);
        }
        player.addChatMessage(
            new ChatComponentTranslation("gtsr.seal.locked", clue.setChatStyle(new ChatStyle().setBold(true))));
        return false;
    }

    public static boolean completeChest(TileEntitySealedChest tile) {
        if (!chestReady(tile)) return false;
        World world = tile.getWorldObj();
        JsonObject node = chestNode(tile);
        RemasterData data = RemasterData.get(world);
        RemasterSite site = data.site(tile.getRemasterSite());
        com.miaokatze.gtsr.common.dimension.prosperity.encounter.SealedChestLoot.Prepared reward;
        try {
            reward = RemasterLoot.prepare(tile, node);
        } catch (RuntimeException failure) {
            tile.cancelRewardOpening(failure);
            return false;
        }
        if (!world.setBlock(
            tile.xCoord,
            tile.yCoord,
            tile.zCoord,
            ForgottenLakeEncounterRegistry.unsealedChest,
            tile.getBlockMetadata(),
            3)) return false;
        TileEntity opened = world.getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord);
        if (!(opened instanceof TileEntityUnsealedChest))
            throw new IllegalStateException("Missing remaster reward container");
        TileEntityUnsealedChest chest = (TileEntityUnsealedChest) opened;
        if (!com.miaokatze.gtsr.common.dimension.prosperity.encounter.SealedChestLoot.apply(chest, reward))
            return false;
        data.flag(site.id(), "claimed:" + tile.getRemasterNode(), true);
        chest.markDirty();
        world.markBlockForUpdate(tile.xCoord, tile.yCoord, tile.zCoord);
        return true;
    }

    public static boolean clusterCleared(World w, RemasterSite s, String reference) {
        return !w.isRemote && RemasterRollout.allowsGeneration(s)
            && clusterRemaining(
                RemasterData.get(w)
                    .state(s.id()),
                s,
                reference,
                null,
                null) == 0;
    }

    /** A combat seal shows only the current owner's outstanding work. No chunk lookups or entity scans. */
    public static int[] sealTargets(TileEntitySealedChest tile) {
        JsonObject chest = chestNode(tile);
        if (chest == null || !"combat".equals(string(chest, "unlockMode", ""))) return null;
        RemasterData data = RemasterData.get(tile.getWorldObj());
        RemasterSite site = data.site(tile.getRemasterSite());
        NBTTagCompound state = data.state(site.id());
        // Remaining targets, base count, then up to four directional cage marks, the largest authored group.
        int[] marks = new int[6];
        int left = clusterRemaining(state, site, string(chest, "combatModule", ""), chest, marks);
        if (left < 0) return null;
        if (ChestTier.captain(site, chest) && tile.getTier() >= 4) {
            int guards = clusterRemaining(state, site, site.prefab + "-guard-group", chest, marks);
            if (guards < 0) return null;
            left += guards;
        }
        marks[0] = left;
        return marks;
    }

    private static int clusterRemaining(NBTTagCompound state, RemasterSite s, String reference, JsonObject chest,
        int[] marks) {
        for (JsonElement e : array(s.plan().metadata, "encounterClusters7")) {
            JsonObject cluster = e.getAsJsonObject();
            if (!reference.equals(string(cluster, "id", ""))) continue;
            JsonArray members = array(cluster, "members");
            JsonArray cages = array(cluster, "sealedSpawners");
            int remaining = 0, total = members.size(), unmatched = cages.size();
            // Streets and barracks declare IDs in the group. Foundry and factory declare ownership on each cage.
            for (JsonObject node : nodes(s)) {
                if (!"spawner".equals(string(node, "role", ""))) continue;
                String id = string(node, "id", "");
                boolean listed = false;
                for (JsonElement cage : cages) if (id.equals(cage.getAsString())) listed = true;
                if (listed) unmatched--;
                else if (!reference.equals(string(node, "module", "")) || reference.isEmpty()) continue;
                total++;
                if (!state.getBoolean("destroyed:" + id)) {
                    remaining++;
                    if (marks == null) return remaining;
                    int slot = integer(node, "sealSlot", -1);
                    for (int i = 2; slot >= 0 && i < marks.length; i++) if (marks[i] == 0) {
                        int dx = integer(node, "x", 0) - integer(chest, "x", 0);
                        int dz = integer(node, "z", 0) - integer(chest, "z", 0);
                        int bearing = (int) Math.round(Math.atan2(dx, -dz) * 32 / Math.PI) & 63;
                        marks[i] = (bearing << 6) | (slot << 2) | spawnerTier(node);
                        break;
                    }
                }
                NBTTagCompound ledger = state.getCompoundTag("spawner:" + id);
                int serial = ledger.getInteger("serial"), dead = ledger.getInteger("deadCount");
                if (dead < 0 || dead > serial) return -1;
                remaining += serial - dead;
            }
            if (unmatched != 0 || total == 0) return -1;
            JsonArray spawns = array(s.plan().metadata, "spawns");
            for (JsonElement member : members) {
                boolean admitted = false;
                String id = member.getAsString();
                for (int i = 0; i < spawns.size(); i++) if (id.equals(
                    string(
                        spawns.get(i)
                            .getAsJsonObject(),
                        "id",
                        ""))) {
                            admitted = state.getBoolean("entity:" + i);
                            break;
                        }
                if (!admitted || !state.getBoolean("dead:" + id)) remaining++;
            }
            if (marks != null) marks[1] += total;
            return remaining;
        }
        return -1;
    }

    public static void death(World w, String id, int nodeIndex) {
        if (w.isRemote) return;
        RemasterData data = RemasterData.get(w);
        RemasterSite s = data.site(id);
        if (s == null && id.contains(":spawn:")) {
            int split = id.lastIndexOf(":spawn:");
            String owner = id.substring(0, split), cage = id.substring(split + 7);
            s = data.site(owner);
            if (!RemasterRollout.allowsGeneration(s) || nodeIndex < 0) return;
            boolean authored = false;
            for (JsonObject node : nodes(s))
                if (cage.equals(string(node, "id", "")) && "spawner".equals(string(node, "role", ""))) authored = true;
            if (!authored || !data.flag(owner, "spawner-admitted:" + cage + ":" + nodeIndex)) return;
            NBTTagCompound siteState = data.state(owner), state = siteState.getCompoundTag("spawner:" + cage);
            if (RemasterSpawnerLedger.compact(siteState, state, cage)) data.markDirty();
            if (!RemasterSpawnerLedger.died(siteState, state, cage, nodeIndex)) return;
            data.markDirty();
            TileEntitySealedChest.refresh(w, owner);
            return;
        }
        if (!RemasterRollout.allowsGeneration(s)) return;
        JsonArray spawns = array(s.plan().metadata, "spawns");
        if (nodeIndex < 0 || nodeIndex >= spawns.size() || !data.flag(id, "entity:" + nodeIndex)) return;
        JsonObject spawn = spawns.get(nodeIndex)
            .getAsJsonObject();
        data.flag(id, "dead:" + string(spawn, "id", Integer.toString(nodeIndex)), true);
        String code = string(spawn, "code", "");
        boolean boss = "boss".equals(string(spawn, "role", ""));
        if (boss) {
            data.flag(id, "boss-dead", true);
            data.flag(id, "boss-dead:" + code, true);
        }
        TileEntitySealedChest.refresh(w, id);
    }

    /** Resolve generated ownership and return the result key for translation by the calling player. */
    public static String completeBossMission(EntityPlayerMP player) {
        World world = player.worldObj;
        if (world.isRemote || !(world.provider instanceof WorldProviderProsperityRuins))
            return "gtsr.command.mission.dimension";
        RemasterData data = RemasterData.get(world);
        int cx = net.minecraft.util.MathHelper.floor_double(player.posX) >> 4;
        int cz = net.minecraft.util.MathHelper.floor_double(player.posZ) >> 4;
        RemasterSite selected = null;
        for (RemasterSite site : data.inChunk(cx, cz)) {
            if (site.seed != world.getSeed() || !RemasterRollout.allowsGeneration(site)
                || !data.flag(site.id(), "geom:" + cx + ":" + cz)
                || player.posX < site.minX()
                || player.posX >= site.maxX() + 1
                || player.posZ < site.minZ()
                || player.posZ >= site.maxZ() + 1) continue;
            if ("tree-overlay".equals(site.layout)) {
                String encounter = com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure
                    .encounterId(world, site.x + 160, site.z + 152);
                if (!com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData.get(world)
                    .contains(encounter, player.posX, player.posY, player.posZ)) continue;
            } else if (player.posY < site.minY() || player.posY >= site.maxY() + 2) continue;
            if (selected != null) return "gtsr.command.mission.overlap";
            selected = site;
        }
        if (selected == null) return "gtsr.command.mission.outside";
        if ("tree-overlay".equals(selected.layout)) return completeKingMission(world, data, selected);
        List<Integer> bosses = new ArrayList<>();
        JsonArray spawns = array(selected.plan().metadata, "spawns");
        for (int i = 0; i < spawns.size(); i++) {
            JsonObject spawn = spawns.get(i)
                .getAsJsonObject();
            if (!"boss".equals(string(spawn, "role", "")) || (spawn.has("spawn") && !spawn.get("spawn")
                .getAsBoolean())) continue;
            if (data.flag(selected.id(), "boss-dead")
                || data.flag(selected.id(), "dead:" + string(spawn, "id", Integer.toString(i))))
                return "gtsr.command.mission.defeated";
            int bx = (selected.x + integer(spawn, "x", 0)) >> 4;
            int bz = (selected.z + integer(spawn, "z", 0)) >> 4;
            if (!data.flag(selected.id(), "geom:" + bx + ":" + bz)) return "gtsr.command.mission.ungenerated";
            bosses.add(i);
        }
        if (bosses.isEmpty()) return "gtsr.command.mission.no_boss";
        data.flag(selected.id(), "mission-boss-ready", true);
        TileEntitySealedChest.refresh(player.worldObj, selected.id());
        for (int i : bosses) {
            JsonObject spawn = spawns.get(i)
                .getAsJsonObject();
            int bx = (selected.x + integer(spawn, "x", 0)) >> 4;
            int bz = (selected.z + integer(spawn, "z", 0)) >> 4;
            // Only previously generated chunks may be loaded; surrounding space still passes safe admission.
            loadGeneratedBossChunks(world, data, selected, bx, bz);
            RemasterWorldgen.completeBossChunk(world, selected, bx, bz);
            boolean present = false;
            for (Object raw : world.loadedEntityList) if (raw instanceof EntityOldEcho) {
                EntityOldEcho entity = (EntityOldEcho) raw;
                if (entity.isEntityAlive() && selected.id()
                    .equals(entity.getEncounterId()) && entity.getPlatformId() == i) {
                    present = true;
                    break;
                }
            }
            if (!present) return "gtsr.command.mission.blocked";
        }
        return "gtsr.command.mission.ready";
    }

    private static void loadGeneratedBossChunks(World world, RemasterData data, RemasterSite site, int cx, int cz) {
        for (int x = cx - 1; x <= cx + 1; x++) for (int z = cz - 1; z <= cz + 1; z++)
            if (data.flag(site.id(), "geom:" + x + ":" + z) && !world.blockExists(x << 4, site.y, z << 4))
                world.getChunkFromChunkCoords(x, z);
    }

    private static String completeKingMission(World world, RemasterData data, RemasterSite site) {
        int ax = site.x + 160, az = site.z + 152;
        String id = com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure
            .encounterId(world, ax, az);
        com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData encounter = com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData
            .get(world);
        if (!encounter.known(id)) return "gtsr.command.mission.court_unknown";
        if (encounter.kingDead(id)) return "gtsr.command.mission.king_dead";
        int cx = ax >> 4, cz = az >> 4;
        if (!data.flag(site.id(), "geom:" + cx + ":" + cz)) return "gtsr.command.mission.throne_pending";
        loadGeneratedBossChunks(world, data, site, cx, cz);
        for (Object raw : new ArrayList<>(world.loadedEntityList))
            if (raw instanceof com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing) {
                com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing king = (com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing) raw;
                if (!id.equals(king.getEncounterId()) || !king.isEntityAlive()) continue;
                encounter.completeKingMission(id);
                if (king.awakenForMission()) return "gtsr.command.mission.king_ready";
            }
        return "gtsr.command.mission.king_missing";
    }

    public static boolean bossReady(World w, String id) {
        if (!active(w, id)) return false;
        RemasterSite owner = RemasterData.get(w)
            .site(id);
        if (RemasterData.get(w)
            .flag(id, "mission-boss-ready")) return true;
        if (industrialBossSite(owner)) return IndustrialAwakening.remaining(
            owner,
            RemasterData.get(w)
                .state(id))
            == 0;
        boolean found = false;
        for (JsonElement element : array(owner.plan().metadata, "spawns")) {
            JsonObject spawn = element.getAsJsonObject();
            if (!"boss".equals(string(spawn, "role", ""))) continue;
            found = true;
            if (!spawnReady(w, owner, spawn)) return false;
        }
        return found;
    }

    /** Both first generation and loaded-chunk retries use the same authored activation contract. */
    public static boolean spawnReady(World world, RemasterSite site, JsonObject spawn) {
        if (world == null || world.isRemote || !RemasterRollout.allowsGeneration(site)) return false;
        if ("boss".equals(string(spawn, "role", "")) && RemasterData.get(world)
            .flag(site.id(), "mission-boss-ready")) return true;
        if (industrialBossSite(site) && "boss".equals(string(spawn, "role", ""))) return true;
        if (spawn.has("activationModules") && !spawn.get("activationModules")
            .isJsonArray()) return false;
        for (JsonElement module : array(spawn, "activationModules")) {
            if (!module.isJsonPrimitive() || !module.getAsJsonPrimitive()
                .isString() || !combatCleared(world, site, module.getAsString())) return false;
        }
        return true;
    }

    public static boolean industrialBossSite(RemasterSite site) {
        return site != null && ("subsided_factory".equals(site.prefab) || "fallen_foundry".equals(site.prefab));
    }

    /** Called by the actual block removal callback while the old tile is still installed. Never infer absence. */
    public static void spawnerDestroyed(World world, int x, int y, int z, Block oldBlock, int oldMeta) {
        if (world == null || world.isRemote) return;
        TileEntity actual = world.getTileEntity(x, y, z);
        if (!(actual instanceof TileRemasterNode)) return;
        TileRemasterNode tile = (TileRemasterNode) actual;
        RemasterData data = RemasterData.get(world);
        RemasterSite site = data.site(tile.siteId);
        if (!RemasterRollout.allowsGeneration(site) || !"spawner".equals(tile.role)
            || !data.flag(tile.siteId, "node:" + tile.nodeId)) return;
        for (JsonObject node : nodes(site))
            if (tile.nodeId.equals(string(node, "id", "")) && "spawner".equals(string(node, "role", ""))
                && atNode(tile, site, node)
                && oldBlock == resolve(string(node, "block", ""))
                && oldMeta == meta(string(node, "block", ""))) {
                    data.flag(tile.siteId, "destroyed:" + tile.nodeId, true);
                    TileEntitySealedChest.refresh(world, tile.siteId);
                    return;
                }
    }

    /** Immutable server snapshot for the scene HUD, including progress while the boss chunk is unloaded. */
    public static final class BossStatus {

        public final int totalSteps, remainingSteps, state, revivalTicks, entityId;
        public final float health, maxHealth;
        public final String bossCode;

        private BossStatus(int total, int remaining, int state, int ticks, int entityId, float health, float max,
            String code) {
            this.totalSteps = total;
            this.remainingSteps = remaining;
            this.state = state;
            this.revivalTicks = ticks;
            this.entityId = entityId;
            this.health = health;
            this.maxHealth = max;
            this.bossCode = code;
        }
    }

    /** Persist the last authoritative phase even when the boss chunk later unloads. */
    public static void rememberBossState(EntityOldEcho boss) {
        World world = boss.worldObj;
        if (world == null || world.isRemote || !active(world, boss.getEncounterId())) return;
        RemasterData data = RemasterData.get(world);
        RemasterSite site = data.site(boss.getEncounterId());
        if (!industrialBossSite(site)) return;
        int index = boss.getPlatformId();
        JsonArray spawns = array(site.plan().metadata, "spawns");
        if (index < 0 || index >= spawns.size() || !data.flag(site.id(), "entity:" + index)) return;
        JsonObject spawn = spawns.get(index)
            .getAsJsonObject();
        if (!"boss".equals(string(spawn, "role", "")) || !boss.getKind().code.equals(string(spawn, "code", ""))) return;
        NBTTagCompound state = data.state(site.id());
        int phase = boss.getIndustrialBossStage(), ticks = boss.getRevivalTicks();
        float health = phase == 0 ? 0 : boss.getHealth();
        if (state.getInteger("industrialBossStage") == phase && state.getInteger("industrialRevivalTicks") == ticks
            && state.getFloat("industrialBossHealth") == health
            && state.getFloat("industrialBossMax") == boss.getMaxHealth()) return;
        state.setInteger("industrialBossStage", phase);
        state.setInteger("industrialRevivalTicks", ticks);
        state.setFloat("industrialBossHealth", health);
        state.setFloat("industrialBossMax", boss.getMaxHealth());
        data.markDirty();
    }

    public static BossStatus bossStatus(World world, String siteId) {
        if (!active(world, siteId)) return null;
        RemasterSite site = RemasterData.get(world)
            .site(siteId);
        if (!industrialBossSite(site)) return null;
        String code = "";
        for (JsonElement element : array(site.plan().metadata, "spawns")) {
            JsonObject spawn = element.getAsJsonObject();
            if ("boss".equals(string(spawn, "role", ""))) {
                code = string(spawn, "code", "");
                break;
            }
        }
        NBTTagCompound saved = RemasterData.get(world)
            .state(siteId);
        int total = IndustrialAwakening.total(site), remaining = IndustrialAwakening.remaining(site, saved);
        for (Object object : world.loadedEntityList) if (object instanceof EntityOldEcho) {
            EntityOldEcho boss = (EntityOldEcho) object;
            if (siteId.equals(boss.getEncounterId()) && code.equals(boss.getKind().code)) return new BossStatus(
                total,
                boss.getIndustrialBossStage() == 0 ? remaining : 0,
                boss.getIndustrialBossStage(),
                boss.getRevivalTicks(),
                boss.getEntityId(),
                boss.getIndustrialBossStage() == 0 ? 0 : boss.getHealth(),
                boss.getMaxHealth(),
                code);
        }
        boolean defeated = saved.getBoolean("boss-dead");
        float max = code.isEmpty() ? 0 : EchoKind.byCode(code).maxHealth;
        float oldMax = saved.hasKey("industrialBossMax") ? saved.getFloat("industrialBossMax")
            : "dc-02".equals(code) ? 2400F : 2000F;
        // The HUD may enter range before the chunk containing the boss loads.
        float shown = saved.getFloat("industrialBossHealth");
        if (oldMax != max && oldMax > 0) shown = BossVitality.rescale(shown, oldMax, max);
        return new BossStatus(
            total,
            remaining,
            defeated ? 3 : saved.getInteger("industrialBossStage"),
            saved.getInteger("industrialRevivalTicks"),
            -1,
            defeated || !Float.isFinite(shown) ? 0 : Math.max(0, Math.min(shown, max)),
            max,
            code);
    }

    public static boolean disabledRole(String role) {
        return !"memory".equals(role) && !"story".equals(role) && !"spawner".equals(role) && !"chest".equals(role);
    }

    private static boolean storyReady(World world, RemasterSite site, String reference) {
        if (site == null || reference.isEmpty()) return false;
        for (JsonObject node : nodes(site)) if (reference.equals(string(node, "id", ""))
            && ("memory".equals(string(node, "role", "")) || "story".equals(string(node, "role", ""))))
            return RemasterData.get(world)
                .flag(site.id(), "story-read:" + reference);
        return false;
    }

    public static boolean withinGeneratedSite(EntityPlayer player, RemasterSite site) {
        if (site == null || "tree-overlay".equals(site.layout)) return false;
        int x = (int) Math.floor(player.posX), y = (int) Math.floor(player.posY), z = (int) Math.floor(player.posZ);
        if (!player.worldObj.blockExists(x, y, z) || !RemasterData.get(player.worldObj)
            .flag(site.id(), "geom:" + (x >> 4) + ":" + (z >> 4))) return false;
        return site.containsAuthored(x, y, z);
    }

    public static void observePlayer(EntityPlayer player, RemasterSite site) {
        if (!(player instanceof EntityPlayerMP) || player instanceof FakePlayer
            || !player.isEntityAlive()
            || player.worldObj.isRemote
            || !(player.worldObj.provider instanceof WorldProviderProsperityRuins)
            || !RemasterRollout.allowsGeneration(site)
            || !withinGeneratedSite(player, site)) return;
        HistoryProgress.sceneEntered(player, site.id(), site.prefab);
        if (RemasterData.get(player.worldObj)
            .flag(site.id(), "boss-dead")) HistoryProgress.sceneStage(player, site.id(), site.prefab, "battle", false);
        if ("compact-prefab".equals(site.layout) || "natural-prefab".equals(site.layout)) {
            for (JsonObject node : nodes(site)) {
                if ("combat".equals(string(node, "unlockMode", ""))
                    && combatCleared(player.worldObj, site, string(node, "combatModule", "")))
                    HistoryProgress.sceneStage(
                        player,
                        site.id(),
                        site.prefab,
                        "battle:" + string(node, "combatModule", ""),
                        false);
            }
            HistoryProgress.visitSite(player, site.prefab);
        }
    }

    private static boolean eligibleGuard(JsonObject spawn) {
        String role = string(spawn, "role", ""), code = string(spawn, "code", "");
        if (spawn.has("productionBattleGuard") && spawn.get("productionBattleGuard")
            .getAsBoolean())
            return (role.equals("guard") || role.equals("elite") || role.equals("mob")) && !code.equals("dc-10")
                && EchoKind.byCode(code) != null
                && (!spawn.has("spawn") || spawn.get("spawn")
                    .getAsBoolean());
        return (role.equals("guard") || role.equals("elite")) && !code.equals("dr-09")
            && !code.equals("dc-10")
            && EchoKind.byCode(code) != null
            && !EchoKind.byCode(code)
                .isRitual()
            && (!spawn.has("spawn") || spawn.get("spawn")
                .getAsBoolean());
    }

    /** A non-empty authored module needs successful admission and accepted deaths for every real member. */
    public static boolean combatCleared(World world, RemasterSite site, String module) {
        if (world == null || world.isRemote || !RemasterRollout.allowsGeneration(site) || module.isEmpty())
            return false;
        RemasterData data = RemasterData.get(world);
        for (JsonElement raw : array(site.plan().metadata, "encounterClusters7"))
            if (module.equals(string(raw.getAsJsonObject(), "id", ""))) return clusterCleared(world, site, module);
        JsonArray spawns = array(site.plan().metadata, "spawns");
        boolean found = false;
        for (int i = 0; i < spawns.size(); i++) {
            JsonObject spawn = spawns.get(i)
                .getAsJsonObject();
            boolean eligible = eligibleGuard(spawn);
            if (module.equals("guards") ? !eligible : !module.equals(string(spawn, "module", ""))) continue;
            if (spawn.has("spawn") && !spawn.get("spawn")
                .getAsBoolean()) continue;
            if (!eligible && !"boss".equals(string(spawn, "role", ""))) continue;
            found = true;
            if (!data.flag(site.id(), "entity:" + i)
                || !data.flag(site.id(), "dead:" + string(spawn, "id", Integer.toString(i)))) return false;
        }
        return found;
    }

    public static int spawnerTier(JsonObject node) {
        String block = string(node, "block", string(node, "material", ""));
        if (block.contains("runaway")) return 3;
        if (block.contains("stable")) return 2;
        if (block.contains("fragile")) return 1;
        if (node.has("tier") && node.get("tier")
            .isJsonPrimitive()) {
            com.google.gson.JsonPrimitive tier = node.getAsJsonPrimitive("tier");
            if (tier.isNumber()) return Math.max(1, Math.min(3, tier.getAsInt()));
            String name = tier.getAsString();
            if ("runaway".equals(name)) return 3;
            if ("stable".equals(name)) return 2;
            if ("fragile".equals(name)) return 1;
        }
        JsonObject policy = node.has("policy") ? node.getAsJsonObject("policy") : new JsonObject();
        int quota = integer(policy, "sealAt", 10);
        return quota >= 45 ? 3 : quota >= 24 ? 2 : 1;
    }

    public static float spawnerHardness(TileRemasterNode tile) {
        if (tile.getWorldObj().isRemote) {
            try {
                JsonObject display = new com.google.gson.JsonParser().parse(tile.display)
                    .getAsJsonObject();
                return display.has("spent") && display.get("spent")
                    .getAsBoolean()
                    && tile.getWorldObj()
                        .getTotalWorldTime()
                        >= display.get("unlockAt")
                            .getAsLong() + 40 ? 10 : 200;
            } catch (RuntimeException ignored) {
                return 200;
            }
        }
        RemasterData data = RemasterData.get(tile.getWorldObj());
        NBTTagCompound state = data.state(tile.siteId)
            .getCompoundTag("spawner:" + tile.nodeId);
        return data.flag(tile.siteId, "sealed:" + tile.nodeId) && tile.getWorldObj()
            .getTotalWorldTime() >= state.getLong("unlockAt") + 40 ? 10 : 200;
    }

    /** Effects applied after spawn/tracker admission must also reach already tracking clients. */
    public static void synchronizeSpawnerEffects(EntityOldEcho entity) {
        if (!(entity.worldObj instanceof net.minecraft.world.WorldServer)) return;
        net.minecraft.world.WorldServer server = (net.minecraft.world.WorldServer) entity.worldObj;
        for (Object value : entity.getActivePotionEffects()) {
            net.minecraft.potion.PotionEffect effect = (net.minecraft.potion.PotionEffect) value;
            server.getEntityTracker()
                .func_151247_a(
                    entity,
                    new net.minecraft.network.play.server.S1DPacketEntityEffect(entity.getEntityId(), effect));
        }
    }

    public static void tick(TileRemasterNode tile) {
        World w = tile.getWorldObj();
        JsonObject n = node(tile);
        if (n == null) {
            invalidateDisplay(tile);
            return;
        }
        if (!"spawner".equals(tile.role)) return;
        RemasterData data = RemasterData.get(w);
        NBTTagCompound state = data.state(tile.siteId);
        String k = "spawner:" + tile.nodeId;
        if (!state.hasKey(k)) state.setTag(k, new NBTTagCompound());
        NBTTagCompound spawner = state.getCompoundTag(k);
        if (RemasterSpawnerLedger.compact(state, spawner, tile.nodeId)) data.markDirty();
        long now = w.getTotalWorldTime();
        int tier = spawnerTier(n), quota = RemasterSpawnerContract.quota(tier);
        if (spawner.getInteger("contract") != 1) {
            spawner.setInteger("contract", 1);
            if (data.flag(tile.siteId, "sealed:" + tile.nodeId)) {
                spawner
                    .setLong("unsealAt", Math.min(spawner.getLong("unsealAt"), now + RemasterSpawnerContract.COOLDOWN));
                if (!spawner.hasKey("unlockAt")) spawner.setLong("unlockAt", now - 40);
            }
            data.markDirty();
        }
        if (data.flag(tile.siteId, "sealed:" + tile.nodeId)) {
            if (now < spawner.getLong("unsealAt")) return;
            data.flag(tile.siteId, "sealed:" + tile.nodeId, false);
            spawner.setInteger("count", 0);
            spawner.setLong("next", now + RemasterSpawnerContract.delay(w.rand));
            w.playSoundEffect(tile.xCoord + .5, tile.yCoord + .5, tile.zCoord + .5, "gtsr:spawner.recharge", 1, 1);
            data.markDirty();
            tile.refresh();
        }
        if (!hasSpawnerPlayer(w, tile.xCoord + .5, tile.yCoord + .5, tile.zCoord + .5)) return;
        if (!spawner.hasKey("next")) {
            spawner.setLong("next", now + RemasterSpawnerContract.delay(w.rand));
            data.markDirty();
        }
        if (now < spawner.getLong("next")) return;
        spawner.setLong("next", now + RemasterSpawnerContract.delay(w.rand));
        EchoKind kind = EchoKind.byCode(string(n, "code", ""));
        if (kind == null) return;
        int batch = RemasterSpawnerContract.batch(tier, spawner.getInteger("count")), admitted = 0;
        // Four random admissions per requested mob, never bypass collision or loaded/support checks.
        for (int attempt = 0; attempt < batch * 4 && admitted < batch; attempt++) {
            double x = tile.xCoord + .5 + (w.rand.nextDouble() - w.rand.nextDouble()) * 4;
            double y = tile.yCoord + w.rand.nextInt(3) - 1;
            double z = tile.zCoord + .5 + (w.rand.nextDouble() - w.rand.nextDouble()) * 4;
            EntityOldEcho entity = RemasterSpawn
                .spawn(w, kind, tile.siteId + ":spawn:" + tile.nodeId, x, y, z, -1, false);
            if (entity == null) continue;
            int serial = spawner.getInteger("serial");
            entity.setNodeIndex(serial);
            spawner.setInteger("serial", serial + 1);
            data.flag(tile.siteId, "spawner-admitted:" + tile.nodeId + ":" + serial, true);
            entity.getEntityData()
                .setInteger("gtsr.spawnerTier", tier);
            entity.getEntityData()
                .setBoolean("gtsr.spawnerAura", true);
            int[] effects = { net.minecraft.potion.Potion.damageBoost.id, net.minecraft.potion.Potion.resistance.id,
                net.minecraft.potion.Potion.field_76434_w.id, net.minecraft.potion.Potion.regeneration.id };
            int[] chosen = RemasterSpawnerContract.buffs(tier, w.rand);
            for (int effect : chosen)
                entity.addPotionEffect(new net.minecraft.potion.PotionEffect(effects[effect], 24000, tier - 1));
            entity.setHealth(entity.getMaxHealth());
            synchronizeSpawnerEffects(entity);
            spawner.setInteger("count", spawner.getInteger("count") + 1);
            admitted++;
        }
        if (admitted > 0) {
            TileEntitySealedChest.refresh(w, tile.siteId);
            spawner.setLong("pulseAt", now);
            w.playSoundEffect(
                tile.xCoord + .5,
                tile.yCoord + .5,
                tile.zCoord + .5,
                "gtsr:spawner.spawn",
                .9F,
                1 + tier * .08F);
        }
        if (spawner.getInteger("count") >= quota) {
            data.flag(tile.siteId, "sealed:" + tile.nodeId, true);
            spawner.setLong("unlockAt", now);
            spawner.setLong("unsealAt", now + RemasterSpawnerContract.COOLDOWN);
            w.playSoundEffect(tile.xCoord + .5, tile.yCoord + .5, tile.zCoord + .5, "gtsr:spawner.unlock", 1, 1);
        }
        data.markDirty();
        tile.refresh();
    }

    /** Ineligible bystanders must not mask another player's activation; retain the native strict radius. */
    private static boolean hasSpawnerPlayer(World world, double x, double y, double z) {
        for (Object object : world.playerEntities) {
            EntityPlayer player = (EntityPlayer) object;
            if (player.isEntityAlive() && !player.capabilities.isCreativeMode
                && !(player instanceof FakePlayer)
                && player.getDistanceSq(x, y, z) < 16 * 16) return true;
        }
        return false;
    }

    /** A cached inactive display must also invalidate Minecraft's saved emitted-light calculation. */
    private static void invalidateDisplay(TileRemasterNode tile) {
        World world = tile.getWorldObj();
        if (world == null || world.isRemote || "{}".equals(tile.display)) return;
        tile.refresh();
        world.func_147451_t(tile.xCoord, tile.yCoord, tile.zCoord);
    }
}
