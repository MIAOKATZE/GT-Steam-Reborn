// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;
import static com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime.array;
import static com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime.string;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldInfo;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.BaseSparseWorld;
import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BlockSealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalAdmissionContracts;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.HistoryProgress;

/**
 * Replay the server completion boundary on the real authored slices. Non-interactive solids use full cubes.
 * No loot registries, AI ticks or network clients. Opening stops before item generation.
 */
public class RemasterAdmissionContracts extends BaseSparseWorld {

    private RemasterSite site;
    private RemasterData data;
    private RemasterPrefab plan;
    private String owner;
    private Map<ChunkPosition, TileEntity> tiles;
    private Map<ChunkPosition, Block> blocks;
    private Visitor reader, other;
    private boolean accept;
    private int attempts;
    private long now;

    @SuppressWarnings("unchecked")
    public static void verify() throws Exception {
        Map<String, RemasterBlock> registry = (Map<String, RemasterBlock>) get(RemasterBlocks.class, "REGISTRY");
        Map<String, RemasterBlock> saved = new LinkedHashMap<>(registry);
        BlockSealedChest chest = ForgottenLakeEncounterRegistry.sealedChest;
        try {
            ForgottenLakeEncounterRegistry.sealedChest = new BlockSealedChest();
            for (int i : new int[] { 40, 70, 71, 72 }) {
                RemasterBlock b = (RemasterBlock) invoke(RemasterBlocks.class, null, "block" + i, new Class<?>[0]);
                registry.put(b.id(), b);
            }
            for (boolean starter : new boolean[] { true, false }) {
                RemasterBlock b = new FictionPedestalBlock(starter);
                registry.put(b.id(), b);
            }
            RoyalAdmissionContracts.verifyCourt();
            int sites = 0, boxes = 0, cages = 0, actors = 0;
            for (String id : RemasterCatalog.ids()) {
                if ("forgotten_lake_court".equals(id)) continue;
                RemasterAdmissionContracts world = allocate(RemasterAdmissionContracts.class);
                world.init(id);
                sites++;
                actors += world.admissions();
                if (ExpandedPlaza.applies(world.site)) world.verifyPlaza();
                for (JsonObject n : RemasterRuntime.nodes(world.site)) if ("spawner".equals(string(n, "role", ""))) {
                    world.cage(n);
                    cages++;
                }
                world.reload();
                for (JsonObject n : RemasterRuntime.nodes(world.site)) if ("chest".equals(string(n, "role", ""))) {
                    world.opening(n);
                    boxes++;
                }
                world.retryAfterRemoval();
            }
            check(sites == 75 && boxes == 512 && cages == 63 && actors == 289, "Incomplete prefab admission sweep");
            System.out.println(
                "REMASTER ADMISSION sites=" + sites + " boxes=" + boxes + " cages=" + cages + " actors=" + actors);
        } finally {
            registry.clear();
            registry.putAll(saved);
            ForgottenLakeEncounterRegistry.sealedChest = chest;
        }
    }

    protected final void initWorld() throws Exception {
        set(World.class, this, "theProfiler", new Profiler());
        set(World.class, this, "worldInfo", new WorldInfo(new NBTTagCompound()));
        set(World.class, this, "provider", allocate(WorldProviderProsperityRuins.class));
        provider.worldObj = this;
        set(World.class, this, "perWorldStorage", new MapStorage(null));
        set(World.class, this, "collidingBoundingBoxes", new ArrayList<>());
        rand = new Random(77);
        playerEntities = new ArrayList<>();
        loadedEntityList = new ArrayList<>();
        set(World.class, this, "worldAccesses", new ArrayList<>());
        tiles = new HashMap<>();
        blocks = new HashMap<>();
        reader = visitor();
        other = visitor();
    }

    private void init(String id) throws Exception {
        initWorld();
        site = new RemasterSite(
            id,
            0,
            77L,
            -131,
            80,
            253,
            FutureStructurePlanner.isFuture(id) ? "natural-prefab" : "compact-prefab");
        plan = site.plan();
        owner = site.id();
        data = RemasterData.get(this);
        data.register(site);
    }

    private void verifyPlaza() {
        check(ExpandedPlaza.verify(this, site), "new expanded site must be admitted");
        int x = site.x + ExpandedPlaza.CENTER, z = site.z + ExpandedPlaza.CENTER;
        String chunk = (x >> 4) + ":" + (z >> 4);
        data.flag(owner, ExpandedPlaza.FLAG, false);
        data.flag(owner, "plazaChecked:" + chunk, false);
        data.flag(owner, "geom:" + chunk, false);
        check(!ExpandedPlaza.verify(this, site), "unadmitted geometry");
        ChunkPosition ground = new ChunkPosition(x, site.y, z);
        Block floor = blocks.put(ground, Blocks.air);
        check(
            ExpandedPlaza.diagnose(this, site)
                .contains("missing-geom= [" + chunk.replace(':', ',') + "]"),
            "missed the owner of unadmitted geometry");
        data.flag(owner, "geom:" + chunk, true);
        rejectPlaza("floor top=");
        blocks.put(ground, floor);
        ChunkPosition head = new ChunkPosition(x, site.y + 46, z);
        Block above = blocks.put(head, Blocks.stone);
        rejectPlaza("blocked clearance");
        blocks.put(head, above);
        ChunkPosition starter = new ChunkPosition(x, site.y + 1, z);
        TileEntity tile = tiles.remove(starter);
        rejectPlaza("node=core-story-reading");
        tiles.put(starter, tile);
        for (JsonObject node : RemasterRuntime.nodes(site)) {
            if (!ChestTier.observerReward(site, node)) continue;
            int[] p = RemasterRuntime.nodePosition(this, site, node);
            String stamp = "plazaChecked:" + (p[0] >> 4) + ":" + (p[2] >> 4);
            data.flag(owner, stamp, false);
            TileEntity chest = getTileEntity(p[0], p[1], p[2]);
            int meta = chest.blockMetadata;
            chest.blockMetadata = meta == 2 ? 3 : 2;
            rejectPlaza("node=" + string(node, "id", ""));
            chest.blockMetadata = meta;
        }
        check(ExpandedPlaza.verify(this, site), "restored plaza must pass again");
    }

    private void rejectPlaza(String reason) {
        check(!ExpandedPlaza.verify(this, site), "accepted " + reason);
        check(
            ExpandedPlaza.diagnose(this, site)
                .contains(reason),
            "missing plaza detail " + reason);
        check(!data.flag(owner, ExpandedPlaza.FLAG), "diagnosis admitted damaged plaza");
    }

    private void reload() {
        NBTTagCompound saved = new NBTTagCompound();
        data.writeToNBT(saved);
        data.readFromNBT((NBTTagCompound) saved.copy());
        site = data.site(owner);
        check(site != null, owner + " unreadable progress");
    }

    private void complete() {
        for (int x = site.minX() >> 4; x <= site.maxX() >> 4; x++)
            for (int z = site.minZ() >> 4; z <= site.maxZ() >> 4; z++) RemasterWorldgen.completeChunk(this, site, x, z);
    }

    private int admissions() {
        JsonArray list = array(site.plan().metadata, "spawns");
        complete();
        check(tiles.isEmpty() && attempts == 0, owner + " completion before geometry");
        for (int x = site.minX() >> 4; x <= site.maxX() >> 4; x++)
            for (int z = site.minZ() >> 4; z <= site.maxZ() >> 4; z++) data.flag(owner, "geom:" + x + ":" + z, true);

        // Unmarked lookalikes must not be adopted. Recover the same tile after a genuine origin stamp.
        for (JsonObject n : RemasterRuntime.nodes(site)) {
            int[] a = RemasterRuntime.nodePosition(this, site, n);
            String key = string(n, "block", ""), label = owner + "/" + n.get("id");
            setBlock(a[0], a[1], a[2], RemasterRuntime.resolve(key), RemasterRuntime.meta(key), 2);
            TileEntity tile = getTileEntity(a[0], a[1], a[2]);
            RemasterRuntime.recordGeneratedTile(this, site, a[0], a[1], a[2], tile);
            check(!RemasterRuntime.installNode(this, site, n), label + " adopted a replacement");
            RemasterRuntime.recordGeneratedTile(this, site, a[0], a[1], a[2], null);
            check(RemasterRuntime.initializeNatural(tile) && !RemasterRuntime.generatedFor(tile, site), label);
        }
        complete();
        check(attempts == list.size(), owner + " rejected spawn attempts " + attempts + "/" + list.size());
        for (int i = 0; i < list.size(); i++) {
            String key = string(
                list.get(i)
                    .getAsJsonObject(),
                "id",
                "");
            RemasterRuntime.death(this, owner, i);
            check(
                !data.flag(owner, "entity:" + i) && !data.flag(owner, "dead:" + key)
                    && !data.state(owner)
                        .hasKey("spawn-pos:" + key),
                owner + " credited failed admission " + key);
        }
        reload();
        accept = true;
        complete();
        check(loadedEntityList.size() == list.size(), owner + " lost admission");
        boolean[] seen = new boolean[list.size()];
        for (Object object : loadedEntityList) {
            EntityOldEcho actor = (EntityOldEcho) object;
            int i = actor.getPlatformId();
            check(i >= 0 && i < seen.length && !seen[i], owner + " duplicate index " + i);
            seen[i] = true;
            JsonObject n = list.get(i)
                .getAsJsonObject();
            String key = string(n, "id", ""), label = owner + "/" + key;
            int[] a = RemasterRuntime.nodePosition(this, site, n);
            NBTTagCompound p = data.state(owner)
                .getCompoundTag("spawn-pos:" + key);
            check(
                data.flag(owner, "entity:" + i) && actor.posX == a[0] + .5
                    && actor.posY == a[1]
                    && actor.posZ == a[2] + .5
                    && p.getDouble("x") == actor.posX
                    && p.getDouble("y") == actor.posY
                    && p.getDouble("z") == actor.posZ,
                label + " feet");
            NBTTagCompound tag = new NBTTagCompound();
            actor.writeToNBT(tag);
            EntityOldEcho restored = new EntityOldEcho(this);
            restored.readFromNBT(tag);
            check(
                restored.getKind().code.equals(string(n, "code", "")) && owner.equals(restored.getEncounterId())
                    && restored.getPlatformId() == i
                    && restored.getHomeYaw() == RemasterFacing.yaw(site, n)
                    && actor.rotationYaw == restored.getHomeYaw(),
                label + " identity or facing after load");
        }
        loadedEntityList.clear();
        reload();
        complete();
        check(loadedEntityList.isEmpty() && attempts == list.size() * 2, owner + " respawned unloaded actor");
        for (int i = 0; i < list.size(); i++) RemasterRuntime.death(this, owner, i);
        return list.size();
    }

    private TileEntity tile(JsonObject n) {
        int[] a = RemasterRuntime.nodePosition(this, site, n);
        return getTileEntity(a[0], a[1], a[2]);
    }

    private void cage(JsonObject n) {
        TileRemasterNode cage = (TileRemasterNode) tile(n);
        String id = string(n, "id", ""), label = owner + "/" + id, key = "spawner:" + id;
        int x = cage.xCoord, y = cage.yCoord, z = cage.zCoord;
        int tier = RemasterRuntime.spawnerTier(n), quota = RemasterSpawnerContract.quota(tier);
        other.capabilities.isCreativeMode = true;
        other.at(cage, 0);
        reader.at(cage, 16);
        cage.updateEntity();
        NBTTagCompound ledger = data.state(owner)
            .getCompoundTag(key);
        now = ledger.getLong("next");
        int before = attempts;
        check(now > 0, label + " missing initial timer");
        cage.updateEntity();
        check(attempts == before && ledger.getLong("next") == now, label + " activated out of range or in creative");
        reader.at(cage, 15);
        accept = false;
        cage.updateEntity();
        check(
            ledger.getLong("next") > now && ledger.getInteger("count") == 0 && ledger.getInteger("serial") == 0,
            label + " consumed quota on rejection");
        accept = true;
        int total = 0;
        for (int wave = 0; wave < 256 && !data.flag(owner, "sealed:" + id); wave++) {
            now = ledger.getLong("next");
            cage.updateEntity();
            for (Object object : loadedEntityList) {
                EntityOldEcho unit = (EntityOldEcho) object;
                check(
                    unit.getEncounterId()
                        .equals(owner + ":spawn:" + id) && unit.getPlatformId() == total
                        && unit.getKind().code.equals(string(n, "code", ""))
                        && unit.getEntityData()
                            .getInteger("gtsr.spawnerTier") == tier,
                    label + " member " + total);
                total++;
            }
            // Members leave the loaded area alive. Never credit their deaths until after destruction and reload.
            loadedEntityList.clear();
            check(ledger.getInteger("count") == total && ledger.getInteger("serial") == total && total <= quota, label);
        }
        check(total == quota && data.flag(owner, "sealed:" + id), label + " exhausted attempts at " + total);
        check(ledger.getLong("unsealAt") == now + RemasterSpawnerContract.COOLDOWN, label + " cooldown");
        check(RemasterRuntime.spawnerHardness(cage) == 200, label + " early hardness change");
        now += 40;
        check(RemasterRuntime.spawnerHardness(cage) == 10, label + " still protected");
        reload();
        ledger = data.state(owner)
            .getCompoundTag(key);
        now = ledger.getLong("unsealAt") - 1;
        cage.updateEntity();
        check(data.flag(owner, "sealed:" + id), label + " early recharge");
        now++;
        cage.updateEntity();
        check(
            !data.flag(owner, "sealed:" + id) && ledger.getInteger("count") == 0
                && ledger.getInteger("serial") == total,
            label + " lost survivors on recharge");

        Block block = getBlock(x, y, z);
        RemasterRuntime.spawnerDestroyed(this, x, y, z, block, cage.blockMetadata ^ 1);
        check(!data.flag(owner, "destroyed:" + id), label + " accepted wrong metadata");
        RemasterRuntime.spawnerDestroyed(this, x, y, z, block, cage.blockMetadata);
        check(data.flag(owner, "destroyed:" + id) && RemasterRuntime.node(cage) == null, label + " removal");
        reload();
        ledger = data.state(owner)
            .getCompoundTag(key);
        String group = string(n, "module", "");
        if (!group.isEmpty()) check(!RemasterRuntime.combatCleared(this, site, group), label + " skipped survivors");
        for (int i = total - 1; i >= 0; i--) {
            RemasterRuntime.death(this, owner + ":spawn:" + id, i);
            RemasterRuntime.death(this, owner + ":spawn:" + id, i);
            check(ledger.getInteger("deadCount") == total - i, label + " death " + i);
        }
    }

    private void opening(JsonObject n) {
        TileEntitySealedChest chest = (TileEntitySealedChest) tile(n);
        String id = string(n, "id", ""), label = owner + "/" + id;
        check(chest.isRemasterNode(owner, id) && chest.getTier() == RemasterRuntime.rewardTier(chest), label);
        reader.at(chest, 0);
        other.at(chest, 0);
        other.capabilities.isCreativeMode = false;
        if ("story".equals(string(n, "unlockMode", ""))) {
            String story = string(n, "storyNode", "");
            data.flag(owner, "story-read:" + story, true);
            HistoryProgress.sceneStage(reader, owner, site.prefab, "read:" + story, false);
            chest.tryUnlockByClick(other);
            check(chest.getOpeningTicks() < 0, label + " borrowed another reader's progress");
        }
        // Stage the two progression flags supplied by external missions, without faking a loot roll.
        if (RemasterRuntime.industrialBossSite(site)) data.flag(owner, "mission-boss-ready", true);
        if (ChestTier.observerReward(site, n)) data.flag(owner, RemasterData.OBSERVER_VICTORY, true);
        reader.at(chest, 9);
        chest.tryUnlockByClick(reader);
        check(chest.getOpeningTicks() < 0, label + " remote click");
        reader.at(chest, 0);
        chest.tryUnlockByClick(reader);
        check(chest.getOpeningTicks() == 0, label + " valid click");
        chest.updateEntity();
        chest.tryUnlockByClick(other);
        check(chest.getOpeningTicks() == 1, label + " duplicate click reset opening");
        chest.onChunkUnload();
        data.flag(owner, "claimed:" + id, true);
    }

    private void retryAfterRemoval() {
        reload();
        tiles.clear();
        blocks.clear();
        int before = attempts;
        complete();
        check(tiles.isEmpty() && before == attempts, owner + " resurrected completed content");
    }

    private Visitor visitor() {
        Visitor p = allocate(Visitor.class);
        p.worldObj = this;
        p.capabilities = new PlayerCapabilities();
        playerEntities.add(p);
        return p;
    }

    private static final class Visitor extends EntityPlayerMP {

        private Visitor() {
            super(null, null, null, null);
        }

        private void at(TileEntity tile, double offset) {
            posX = tile.xCoord + .5 + offset;
            posY = tile.yCoord + .5;
            posZ = tile.zCoord + .5;
        }

        @Override
        public boolean isEntityAlive() {
            return true;
        }

        @Override
        public void addChatMessage(IChatComponent message) {}
    }

    @Override
    public long getTotalWorldTime() {
        return now;
    }

    @Override
    public int getActualHeight() {
        return 256;
    }

    @Override
    public boolean blockExists(int x, int y, int z) {
        return y >= 0 && y < 256;
    }

    @Override
    public boolean spawnEntityInWorld(Entity e) {
        attempts++;
        return accept && loadedEntityList.add(e);
    }

    @Override
    public List<Entity> getEntitiesWithinAABBExcludingEntity(Entity e, AxisAlignedBB box) {
        List<Entity> hits = new ArrayList<>();
        for (Object item : loadedEntityList)
            if (item instanceof Entity actor && actor != e && actor.boundingBox.intersectsWith(box)) hits.add(actor);
        return hits;
    }

    @Override
    public boolean isAnyLiquid(AxisAlignedBB box) {
        return false;
    }

    @Override
    public Block getBlock(int x, int y, int z) {
        Block b = blocks.get(new ChunkPosition(x, y, z));
        if (b != null) return b;
        String material = RemasterRuntime.material(plan, x - site.x, y - site.y, z - site.z);
        Block value = "minecraft:air#0".equals(material) ? Blocks.air : Blocks.stone;
        blocks.put(new ChunkPosition(x, y, z), value);
        return value;
    }

    @Override
    public TileEntity getTileEntity(int x, int y, int z) {
        return tiles.get(new ChunkPosition(x, y, z));
    }

    @Override
    public int getBlockMetadata(int x, int y, int z) {
        TileEntity tile = getTileEntity(x, y, z);
        return tile == null ? 0 : tile.blockMetadata;
    }

    @Override
    public boolean setBlock(int x, int y, int z, Block block, int meta, int flags) {
        ChunkPosition pos = new ChunkPosition(x, y, z);
        TileEntity tile = block == ForgottenLakeEncounterRegistry.sealedChest ? new TileEntitySealedChest()
            : new TileRemasterNode();
        tile.xCoord = x;
        tile.yCoord = y;
        tile.zCoord = z;
        tile.blockMetadata = meta;
        tile.setWorldObj(this);
        check(tiles.put(pos, tile) == null, owner + " reinstalled tile " + pos);
        blocks.put(pos, block);
        return true;
    }

    @Override
    public void markTileEntityChunkModified(int x, int y, int z, TileEntity tile) {}

    @Override
    public void markBlockForUpdate(int x, int y, int z) {}

    @Override
    public boolean func_147451_t(int x, int y, int z) {
        return false;
    }
}
