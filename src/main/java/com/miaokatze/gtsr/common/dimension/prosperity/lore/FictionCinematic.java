// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoDeathEvent;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverCombat;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterDamage;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.travel.SpacetimeTravel;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** The physical archive starts a persistent encounter. Only a confirmed boss death releases the dimension. */
public final class FictionCinematic {

    public static final String[] REQUIRED = { "future_pressure_witness", "future_recovery_witness",
        "future_weft_witness", "future_canal_witness", "future_lens_witness", "future_oath_witness",
        "future_ash_witness", "future_sound_witness", "future_road_witness", "future_anchor_witness",
        "future_city_address_witness", "future_city_return_witness", "foundry_heart_fragment", "hive_memory_knot",
        "old_crown" };

    private static boolean server(World world) {
        return world instanceof WorldServer && !world.isRemote
            && world.provider instanceof WorldProviderProsperityRuins;
    }

    public static List<String> missing(EntityPlayer player) {
        List<String> result = new ArrayList<>();
        for (String id : REQUIRED) {
            HistoryProgress.verifyFictionRelic(player, id);
            if (!HistoryProgress.hasRelicEvidence(player, id)) result.add(id);
        }
        return result;
    }

    /** Deposits are server-authoritative, consume exactly one, and remain in the world ledger. */
    public static boolean deposit(EntityPlayer player,
        com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode tile,
        com.google.gson.JsonObject node) {
        if (!server(player.worldObj) || !(player instanceof EntityPlayerMP)
            || player instanceof FakePlayer
            || !player.isEntityAlive()
            || tile.getWorldObj() != player.worldObj
            || player.getDistanceSq(tile.xCoord + .5, tile.yCoord + .5, tile.zCoord + .5) > 64
            || !tile.nodeId.startsWith("witness-")) return false;
        node = RemasterRuntime.node(tile);
        if (node == null) return false;
        RemasterData data = RemasterData.get(player.worldObj);
        RemasterSite owner = data.site(tile.siteId);
        if (owner == null || !"fiction_expansion_project".equals(owner.prefab)) return false;
        String relic = RemasterRuntime.string(node, "relicId", "");
        if (!java.util.Arrays.asList(REQUIRED)
            .contains(relic)) return false;
        FictionTimeline timeline = FictionTimeline.get(player.worldObj);
        if (timeline.fighting() || timeline.legacyPending) return notify(player, "gtsr.causal_observer.active");
        if (timeline.completedAt(data, tile.siteId)) {
            // A legacy presentation can be complete without a release flag. Never charge that ring twice.
            if (!data.flag(tile.siteId, "pedestalsReleased")) return notify(player, "gtsr.fiction.personal_only");
            if (!data.flag(tile.siteId, "courtInvitation")) return notify(player, "gtsr.court.sealed");
            if (player.getHeldItem() == null || player.getHeldItem().stackSize <= 0
                || player.getHeldItem()
                    .getItem() != LoreRegistry.causalFragment)
                return notify(player, "gtsr.court.invitation");
            // This is a key, not another deposit. The stack never leaves the player's hand.
            return begin(player, owner, true);
        }
        if (data.flag(tile.siteId, "witness:" + tile.nodeId)) {
            showWitness(player, owner, relic, "gtsr.fiction.pedestal_filled");
            return true;
        }
        net.minecraft.item.ItemStack held = player.getHeldItem();
        if (held == null || held.stackSize <= 0 || held.getItem() != LoreRegistry.RELICS.get(relic)) {
            requirement(player, relic, "gtsr.fiction.pedestal_requires");
            return true;
        }
        HistoryProgress.verifyFictionRelic(player, relic);
        if (!HistoryProgress.hasRelicEvidence(player, relic)) return false;
        // No removable inventory or reward exists: the stored copy is proof of the one consumed offering.
        net.minecraft.nbt.NBTTagCompound offering = new net.minecraft.nbt.NBTTagCompound();
        net.minecraft.item.ItemStack deposited = held.copy();
        deposited.stackSize = 1;
        deposited.writeToNBT(offering);
        data.state(tile.siteId)
            .setTag("offering:" + tile.nodeId, offering);
        data.flag(tile.siteId, "witness:" + tile.nodeId, true);
        held.stackSize--;
        if (held.stackSize == 0) player.inventory.setInventorySlotContents(player.inventory.currentItem, null);
        player.inventory.markDirty();
        ((EntityPlayerMP) player).inventoryContainer.detectAndSendChanges();
        tile.refresh();
        showWitness(player, owner, relic, "gtsr.fiction.pedestal_deposited");
        if (NavigatorNetwork.RELIC_ID.equals(relic)) notify(player, "gtsr.navigator.reissue");
        return true;
    }

    private static void showWitness(EntityPlayer player, RemasterSite site, String relic, String key) {
        int filled = REQUIRED.length - missingPedestals(player.worldObj, site).size();
        player.addChatMessage(
            new ChatComponentTranslation(
                key,
                new ChatComponentTranslation("item.prosperity." + relic + ".name"),
                filled,
                new ChatComponentTranslation("gtsr.fiction.trace." + relic)));
    }

    private static void requirement(EntityPlayer player, String relic, String key) {
        ProsperityAchievements.Definition definition = ProsperityAchievements.CATALOG.get("relic." + relic);
        String source = definition == null ? "unknown" : definition.source;
        player.addChatMessage(
            new ChatComponentTranslation(
                key,
                new ChatComponentTranslation("item.prosperity." + relic + ".name"),
                new ChatComponentTranslation("lore.entry.structures." + source + ".title")));
    }

    public static List<String> missingPedestals(World world, RemasterSite site) {
        List<String> missing = new ArrayList<>();
        RemasterData data = RemasterData.get(world);
        for (int i = 0; i < REQUIRED.length; i++)
            if (!data.flag(site.id(), "witness:witness-" + i)) missing.add(REQUIRED[i]);
        return missing;
    }

    /** Runtime must first prove the real generated reading tile and persist its story-read flag. */
    public static boolean read(EntityPlayerMP player, RemasterSite site, String nodeId) {
        if (site == null || !"fiction_expansion_project".equals(site.prefab)
            || !server(player.worldObj)
            || player instanceof FakePlayer
            || !player.isEntityAlive()
            || !("core-story-reading".equals(nodeId) || "single-archive-submit".equals(nodeId))) return false;
        World world = player.worldObj;
        RemasterData remaster = RemasterData.get(world);
        if (remaster.site(site.id()) == null || !remaster.flag(site.id(), "story-read:" + nodeId)) return false;
        int[] reading = null, center = null;
        for (com.google.gson.JsonObject node : RemasterRuntime.nodes(site)) {
            String id = RemasterRuntime.string(node, "id", "");
            if (nodeId.equals(id)) reading = RemasterRuntime.nodePosition(world, site, node);
            if ("core-story-reading".equals(id)) center = RemasterRuntime.nodePosition(world, site, node);
        }
        if (reading == null || center == null
            || player.getDistanceSq(reading[0] + .5, reading[1] + .5, reading[2] + .5) > 64) return false;
        FictionTimeline timeline = FictionTimeline.get(world);
        if (timeline.fighting() || timeline.legacyPending) return notify(player, "gtsr.causal_observer.active");
        boolean personal = timeline.completedAt(remaster, site.id());
        if ("core-story-reading".equals(nodeId))
            notify(player, personal ? "gtsr.causal_observer.summon" : "gtsr.fiction.reading");
        List<String> missing = personal ? missing(player) : missingPedestals(world, site);
        if (!missing.isEmpty()) {
            String status = personal ? "gtsr.fiction.personal_progress" : "gtsr.fiction.requirements";
            String line = personal ? "gtsr.fiction.personal_missing" : "gtsr.fiction.missing";
            player.addChatMessage(new ChatComponentTranslation(status, REQUIRED.length - missing.size()));
            for (String id : missing) requirement(player, id, line);
            return false;
        }
        if (!HistoryProgress.hasSceneStage(player, site.id(), "read:core-story-reading"))
            return notify(player, personal ? "gtsr.fiction.confirm_personal" : "gtsr.fiction.return_to_center");
        if (personal) {
            HistoryProgress.fictionArchived(player);
            HistoryProgress.fictionFinished(player);
            player.addChatMessage(
                new ChatComponentTranslation("gtsr.fiction.world_completed")
                    .setChatStyle(new net.minecraft.util.ChatStyle().setBold(true)));
            return false;
        }
        if (!"core-story-reading".equals(nodeId)) return notify(player, "gtsr.fiction.return_to_center");
        if (!begin(player, site, false) || !timeline.fighting()) return false;
        HistoryProgress.fictionArchived(player);
        return true;
    }

    private static boolean notify(EntityPlayer player, String key) {
        player.addChatMessage(new ChatComponentTranslation(key));
        return true;
    }

    /** Called only after the validated core or witness interaction. Never trust coordinates from the client. */
    public static boolean begin(EntityPlayer player, RemasterSite site, boolean court) {
        if (site == null || !"fiction_expansion_project".equals(site.prefab)
            || !server(player.worldObj)
            || !(player instanceof EntityPlayerMP)
            || player instanceof FakePlayer
            || !player.isEntityAlive()) return false;
        WorldServer world = (WorldServer) player.worldObj;
        FictionTimeline data = FictionTimeline.get(world);
        if (data.fighting() || data.legacyPending) return notify(player, "gtsr.causal_observer.active");
        if (player.capabilities.isCreativeMode || player.capabilities.disableDamage)
            return notify(player, "gtsr.fiction.combat_mode");
        int[] center = null;
        for (com.google.gson.JsonObject node : RemasterRuntime.nodes(site))
            if ("core-story-reading".equals(RemasterRuntime.string(node, "id", ""))) {
                center = RemasterRuntime.nodePosition(world, site, node);
                break;
            }
        if (center == null) return false;
        if (!start(
            world,
            data,
            site,
            center,
            court,
            player.getUniqueID()
                .toString()))
            return notify(player, "gtsr.causal_observer.blocked");
        return notify(player, court ? "gtsr.court.started" : "gtsr.causal_observer.started");
    }

    private static boolean start(WorldServer world, FictionTimeline data, RemasterSite site, int[] center,
        boolean court, String reader) {
        FictionBattle battle = new FictionBattle(site, center[0], center[1], center[2], court);
        if (court) battle.loadPlaza(world);
        if (data.fighting()) return false;
        for (Object raw : world.loadedEntityList) {
            if (!(raw instanceof EntityOldEcho)) continue;
            EntityOldEcho echo = (EntityOldEcho) raw;
            if (echo.isEntityAlive() && echo.isFinalBattle()) return false;
        }
        // EntityJoinWorldEvent fires inside spawnEntityInWorld. It must see our reservation.
        data.battle = battle;
        boolean spawned = false;
        try {
            spawned = battle.spawn(world);
            if (!spawned) return false;
        } finally {
            if (!spawned) data.battle = null;
        }
        NBTTagCompound record = data.sites.computeIfAbsent(site.id(), key -> new NBTTagCompound());
        record.setString("id", site.id());
        record.setBoolean("combat", true);
        if (!record.getBoolean("complete") || !record.hasKey("reader", 8)) record.setString("reader", reader);
        data.markDirty();
        battle.gather(world, true);
        sync(world, battle.sky());
        return true;
    }

    private static void sync(World world, int phase) {
        for (Object raw : world.playerEntities) if (raw instanceof EntityPlayerMP)
            FictionNetwork.send((EntityPlayerMP) raw, phase, world.getTotalWorldTime());
    }

    @SubscribeEvent
    public void victory(EchoDeathEvent event) {
        EntityOldEcho echo = event.entity;
        if (!echo.isFinalBattle() || !server(echo.worldObj)) return;
        World world = echo.worldObj;
        FictionTimeline timeline = FictionTimeline.get(world);
        FictionBattle battle = timeline.battle;
        if (battle == null || !battle.current(echo) || echo.isEntityAlive()) return;
        // A lethal nuclear strike publishes the death callback before attackEntityFrom returns.
        echo.preventEntitySpawning = false;
        RemasterData data = RemasterData.get(world);
        // A reactor provocation delays release of the dimension, never the earned victory or its loot.
        if (echo.isObserverBattle() && data.site(battle.site) != null
            && !data.flag(battle.site, RemasterData.OBSERVER_VICTORY)) {
            data.flag(battle.site, RemasterData.OBSERVER_VICTORY, true);
            TileEntitySealedChest.refresh(world, battle.site);
        }
        if (echo.isObserverBattle()
            && (battle.scarred() || echo.hasReactorScar() || EncounterDamage.nuclear(event.source))) {
            battle.retaliate(world);
            timeline.markDirty();
            sync(world, battle.sky());
            return;
        }
        NBTTagCompound record = timeline.sites.computeIfAbsent(battle.site, key -> new NBTTagCompound());
        record.setString("id", battle.site);
        record.setBoolean("complete", true);
        record.setInteger("elapsed", 440);
        if (echo.isObserverBattle()) record.setBoolean("normalVictory", true);
        if (data.site(battle.site) != null) {
            NBTTagCompound state = data.state(battle.site);
            for (int i = 0; i < REQUIRED.length; i++) {
                data.flag(battle.site, "witness:witness-" + i, false);
                state.removeTag("offering:witness-" + i);
            }
            data.flag(battle.site, "pedestalsReleased", true);
            if (echo.isObserverBattle()) data.flag(battle.site, "courtInvitation", true);
        }
        timeline.finish();
        for (Object raw : world.playerEntities) if (raw instanceof EntityPlayerMP && !(raw instanceof FakePlayer)) {
            EntityPlayerMP player = (EntityPlayerMP) raw;
            FictionBattle.binding(player)
                .removeTag(FictionBattle.BINDING);
            HistoryProgress.fictionFinished(player);
            notify(player, echo.isCourtBattle() ? "gtsr.court.released" : "gtsr.court.invitation");
        }
        sync(world, 4);
    }

    /** Pure-Java zero-idle gating helper (zero MC/GT {@code <clinit>} dependency). */
    public static final class FastPath {

        public static final long SYNC_INTERVAL_TICKS = 20L;

        private FastPath() {}

        public static boolean shouldRunFullTick(boolean sitesEmpty, boolean worldCompleted, boolean allSitesComplete,
            long worldTime) {
            if (sitesEmpty) return false;
            if (!worldCompleted) return true;
            return !allSitesComplete || (worldTime % SYNC_INTERVAL_TICKS) == 0L;
        }

        public static boolean shouldSyncPeriodic(boolean hasPlayers, boolean fighting, long worldTime) {
            return hasPlayers && fighting && (worldTime % SYNC_INTERVAL_TICKS) == 0L;
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.WorldTickEvent event) {
        World world = event.world;
        if (event.phase != TickEvent.Phase.END || !server(world)) return;
        if (world.playerEntities.isEmpty()) return;
        FictionTimeline timeline = FictionTimeline.get(world);
        if (!timeline.fighting() && !timeline.legacyPending) return;
        long now = world.getTotalWorldTime();
        if (timeline.fighting()) timeline.battle.tick((WorldServer) world, timeline);
        if (timeline.legacyPending && now % FastPath.SYNC_INTERVAL_TICKS == 0L)
            resumeArchive((WorldServer) world, timeline);
        // Only the purple sky has a lease. A normal sky is the client default, and blue persists for this visit.
        if (FastPath.shouldSyncPeriodic(true, timeline.fighting(), now)) sync(world, timeline.battle.sky());
    }

    /** Active presentations in an older save must no longer time out into a victory. */
    private static void resumeArchive(WorldServer world, FictionTimeline timeline) {
        for (NBTTagCompound record : timeline.sites.values()) {
            if (record.getBoolean("complete")) continue;
            RemasterSite site = RemasterData.get(world)
                .site(record.getString("id"));
            if (site == null) continue;
            int[] center = { record.getInteger("x"), site.y + 1, record.getInteger("z") };
            if (!world.getChunkProvider()
                .chunkExists(center[0] >> 4, center[2] >> 4)) return;
            for (Object raw : world.loadedEntityList) if (raw instanceof EntityOldEcho) {
                EntityOldEcho old = (EntityOldEcho) raw;
                if (old.isApparition() && site.id()
                    .equals(old.getEncounterId())) old.setDead();
            }
            if (start(world, timeline, site, center, false, record.getString("reader"))) timeline.legacyPending = false;
            return;
        }
    }

    @SubscribeEvent
    public void joined(net.minecraftforge.event.entity.EntityJoinWorldEvent event) {
        if (!server(event.world)) return;
        if (event.entity instanceof EntityPlayerMP) {
            queue((EntityPlayerMP) event.entity);
            return;
        }
        if (!(event.entity instanceof EntityOldEcho)) return;
        EntityOldEcho echo = (EntityOldEcho) event.entity;
        if (!echo.isFinalBattle() || !echo.isEntityAlive()) return;
        FictionTimeline data = FictionTimeline.get(event.world);
        if (data.fighting()) {
            if (data.battle.owns(echo) && !data.battle.duplicate(echo)) data.battle.adopt(echo);
            else discard(event, echo);
            return;
        }
        // Only optional fights saved by the old schema can legitimately lack a world record.
        if (!echo.legacyDuel() || !data.worldCompleted()) {
            discard(event, echo);
            return;
        }
        String id = echo.getEncounterId()
            .substring(ObserverCombat.PREFIX.length());
        RemasterSite site = RemasterData.get(event.world)
            .site(id);
        if (site == null || !"fiction_expansion_project".equals(site.prefab)) {
            discard(event, echo);
            return;
        }
        for (com.google.gson.JsonObject node : RemasterRuntime.nodes(site))
            if ("core-story-reading".equals(RemasterRuntime.string(node, "id", ""))) {
                int[] center = RemasterRuntime.nodePosition(event.world, site, node);
                data.battle = new FictionBattle(site, center[0], center[1], center[2], false);
                data.battle.adopt(echo);
                data.markDirty();
                return;
            }
        discard(event, echo);
    }

    private static void discard(net.minecraftforge.event.entity.EntityJoinWorldEvent event, EntityOldEcho echo) {
        echo.setDead();
        event.setCanceled(true);
    }

    // FML can publish a respawn before the connection points to the replacement player.
    // Never move a player inside a dimension callback or a movement packet handler.
    private final Map<UUID, EntityPlayerMP> arrivals = new HashMap<>();

    private void queue(EntityPlayer player) {
        if (!(player instanceof EntityPlayerMP) || player instanceof FakePlayer) return;
        if (server(player.worldObj)) {
            FictionTimeline timeline = FictionTimeline.get(player.worldObj);
            if (timeline.fighting()) timeline.battle.bind((EntityPlayerMP) player);
            else if (!timeline.worldCompleted()) return;
        } else if (!FictionBattle.binding(player)
            .hasKey(FictionBattle.BINDING, 8)) return;
        arrivals.put(player.getUniqueID(), (EntityPlayerMP) player);
    }

    @SubscribeEvent
    public void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.player instanceof EntityPlayerMP player && !(player instanceof FakePlayer)
            && SpacetimeTravel.updateArrival(player)) {
            FictionBattle.binding(player)
                .removeTag(FictionBattle.BINDING);
        }
        queue(event.player);
    }

    @SubscribeEvent
    public void changed(PlayerEvent.PlayerChangedDimensionEvent event) {
        queue(event.player);
    }

    @SubscribeEvent
    public void respawn(PlayerEvent.PlayerRespawnEvent event) {
        queue(event.player);
    }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) return;
        // A reconnect can queue the replacement before the old connection finishes logging out.
        // Respawn also reuses the entity ID, so Entity.equals cannot distinguish the two instances.
        UUID id = event.player.getUniqueID();
        if (arrivals.get(id) == event.player) arrivals.remove(id);
    }

    @SubscribeEvent
    public void reconcile(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || arrivals.isEmpty()) return;
        List<EntityPlayerMP> batch = new ArrayList<>(arrivals.values());
        arrivals.clear();
        for (EntityPlayerMP player : batch) {
            if (player.playerNetServerHandler == null || !player.isEntityAlive()
                || player.playerNetServerHandler.playerEntity != player
                || !player.playerNetServerHandler.netManager.isChannelOpen()) continue;
            reconcile(player);
        }
    }

    private void reconcile(EntityPlayerMP player) {
        NBTTagCompound saved = FictionBattle.binding(player);
        boolean local = server(player.worldObj);
        WorldServer world;
        if (local) world = (WorldServer) player.worldObj;
        else {
            if (!saved.hasKey(FictionBattle.BINDING, 8)) return;
            int id = com.miaokatze.gtsr.config.Config.prosperityDimId;
            if (!net.minecraftforge.common.DimensionManager.isDimensionRegistered(id)) return;
            if (net.minecraftforge.common.DimensionManager.getWorld(id) == null)
                net.minecraftforge.common.DimensionManager.initDimension(id);
            world = net.minecraftforge.common.DimensionManager.getWorld(id);
            if (!server(world)) return;
        }
        FictionTimeline timeline = FictionTimeline.get(world);
        if (timeline.fighting() && (local || timeline.battle.bound(saved))) {
            timeline.battle.confine(world, player, true);
            // A blocked arrival will be retried with the same lease. Visiting the arena will
            // itself publish a dimension-change callback, which does not require a second move.
            if (player.worldObj == world) arrivals.remove(player.getUniqueID());
            else arrivals.put(player.getUniqueID(), player);
            return;
        }
        saved.removeTag(FictionBattle.BINDING);
        if (local && timeline.worldCompleted()) {
            FictionNetwork.send(player, 4, world.getTotalWorldTime());
            String id = player.getUniqueID()
                .toString();
            for (NBTTagCompound record : timeline.sites.values())
                if (record.getBoolean("complete") && id.equals(record.getString("reader"))) {
                    HistoryProgress.fictionArchived(player);
                    HistoryProgress.fictionFinished(player);
                    return;
                }
        }
    }
}
