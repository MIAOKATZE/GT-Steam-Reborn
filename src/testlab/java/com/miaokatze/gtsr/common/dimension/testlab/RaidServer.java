// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.CenterGraphTcpFixture.require;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabCommand.transfer;

import java.nio.file.Paths;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.DamageSource;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.FakePlayer;

import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.air.ProsperityAirIntake;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntityUnsealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionCinematic;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterPlanner;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterWorldgen;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode;
import com.miaokatze.gtsr.config.Config;
import com.miaokatze.miaokatzecore.testlab.runtime.ChunkTicketGuard;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Only active in the host's UUID-owned scratch world, on a dedicated server with two real survival players. */
public final class RaidServer {

    private final Map<String, Object> report = RaidSync.start("server");
    private final RaidArena arena = new RaidArena();
    private final RaidCourt court = new RaidCourt();
    private final RaidRange range = new RaidRange();
    private final RaidTechniques techniques = RaidSync.TECHNIQUES || RaidSync.VERDICT ? new RaidTechniques() : null;
    private WorldServer earth, ruins;
    private RemasterSite site;
    private int[] center, pedestal;
    private int step, ticks;
    private Map<String, Object> evidence;
    private long since, retaliation;
    private boolean finished, struck;
    private EntityPlayerMP dead;

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (RaidSync.rejoin(step) && RaidSync.uuid(RaidSync.WATCH)
            .equals(event.player.getUniqueID())) evidence.put("disconnected", true);
    }

    @SubscribeEvent
    public void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if ((step == 13 || step == 23 || RaidSync.TREE && step == RaidSync.TREE_DEATH) && dead != null
            && event.player.getUniqueID()
                .equals(dead.getUniqueID())
            && event.player instanceof EntityPlayerMP) {
            evidence.put("atRespawn", position((EntityPlayerMP) event.player));
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (finished) return;
        if (event.phase == TickEvent.Phase.START) {
            if (techniques != null) techniques.startTick();
            return;
        }
        try {
            MinecraftServer server = MinecraftServer.getServer();
            if (earth == null) {
                require(server.isDedicatedServer(), "Dedicated TCP server required");
                earth = server.worldServerForDimension(0);
                CenterGraphTcpFixture
                    .verifyWorld(earth, Paths.get(System.getProperty(RaidSync.KEY + "world")), RaidSync.RUN);
                prepareRange();
                RaidSync.progress(report, 0);
            }
            var sessions = server.getConfigurationManager();
            // Exactly one expected disconnect. The original pilot stays online throughout the FML handshake.
            if (RaidSync.rejoin(step) && sessions.playerEntityList.size() <= 2) {
                EntityPlayerMP observer = sessions.func_152612_a(RaidSync.WATCH);
                check(sessions.func_152612_a(RaidSync.PILOT), RaidSync.PILOT);
                if (observer == null || !observer.playerNetServerHandler.netManager.isChannelOpen()) {
                    require(System.nanoTime() - since < TimeUnit.SECONDS.toNanos(240), "Observer failed to rejoin");
                    if (observer == null) evidence.put("disconnected", true);
                    if (RaidSync.VERDICT) techniques.awaitReconnect();
                    return;
                }
            }
            if (sessions.playerEntityList.size() != 2) {
                require(
                    step == 0 && sessions.playerEntityList.size() < 2,
                    "Player count changed in the middle of the run");
                return;
            }
            EntityPlayerMP pilot = sessions.func_152612_a(RaidSync.PILOT);
            EntityPlayerMP watch = sessions.func_152612_a(RaidSync.WATCH);
            check(pilot, RaidSync.PILOT);
            check(watch, RaidSync.WATCH);
            if (step == 0) {
                // Being in playerEntityList precedes the first client movement packets.
                require(++ticks <= 4800, "Actors did not land at the range");
                if (!pilot.onGround || !watch.onGround) return;
                // Core finishes its deferred recipe registration at the end of the first server tick.
                TestLabAlloyTools.verify(report);
                begin(1, pilot, watch);
            }
            ticks++;
            require(
                System.nanoTime() - since
                    < TimeUnit.SECONDS.toNanos(step == 1 || RaidSync.TREE || techniques != null ? 240 : 95),
                "Barrier " + step + " ticks=" + ticks + " both=" + RaidSync.both() + " evidence=" + evidence);
            if (step == RaidSync.FINISH) {
                if (!RaidSync.both()) return;
                finished = true;
                RaidSync.finish(report, null);
                return;
            }
            boolean ready = techniques != null && step >= 100 ? techniques.ready(step, ticks, pilot, watch, evidence)
                : RaidSync.TREE && step == RaidSync.TREE_DEATH ? respawnInCourtTest(pilot)
                    : RaidSync.TREE && step >= 70 ? court.tick(step, ticks, pilot, watch, evidence)
                        : step >= 100 ? range.ready(step, pilot, watch, evidence)
                            : step == 1 ? ticks >= 10 : verify(pilot, watch);
            if ((RaidSync.VERDICT || RaidSync.JOURNEY) && ticks % 100 == 0) RaidSync.progress(report, step);
            if (!ready || !RaidSync.both()) return;
            if (RaidSync.TREE_FOCUS) court.recordLight(step, pilot, watch, evidence);
            if (RaidSync.rejoin(step)) require(evidence.containsKey("disconnected"), "Missing actual disconnect");
            if (step == RaidArena.LAST) arena.inspectBranchCages(evidence);
            evidence.put("serverTicks", ticks);
            evidence.put("pilot", position(pilot));
            evidence.put("watch", position(watch));
            begin(next(), pilot, watch);
        } catch (Throwable failure) {
            finished = true;
            RaidSync.finish(report, failure);
        }
    }

    private static void check(EntityPlayerMP player, String name) {
        require(
            player != null && !(player instanceof FakePlayer)
                && RaidSync.uuid(name)
                    .equals(player.getUniqueID())
                && player.playerNetServerHandler.netManager.isChannelOpen()
                && !player.canCommandSenderUseCommand(2, "gtsrtest")
                && !player.capabilities.isCreativeMode
                && player.theItemInWorldManager.getGameType() == WorldSettings.GameType.SURVIVAL,
            "Expected survival TCP actor " + name
                + " actual="
                + player
                + " mode="
                + (player == null ? "missing" : player.theItemInWorldManager.getGameType()));
    }

    private static Object position(EntityPlayerMP player) {
        return Arrays.asList(player.dimension, player.posX, player.posY, player.posZ, player.getHealth());
    }

    private int next() {
        if (techniques != null) return RaidTechniques.next(step);
        if (RaidSync.TREE_FOCUS && step == 70) return 81;
        if (RaidSync.TREE_FOCUS && step == 86) return RaidSync.TREE_REVISIT;
        if (RaidSync.TREE) return step == 1 ? 70 : step == RaidSync.TREE_REVISIT ? RaidSync.FINISH : step + 1;
        if (step == 1) return RaidSync.RANGE ? 100 : 10;
        if (step == RaidRange.LAST) return RaidSync.BOSS ? 10 : RaidSync.FINISH;
        if (step == 42) return 50;
        return step == RaidArena.LAST ? RaidSync.FINISH : step + 1;
    }

    private void prepareRange() {
        // Only the verified temporary world reaches here. Both logins must start beside the range.
        earth.getGameRules()
            .setOrCreateGameRule("keepInventory", "true");
        // A long client handshake can carry the holding range into night. The disposable overworld
        // is just the lobby for boss runs. Keep spawning, damage and difficulty in the arena intact.
        if (techniques != null) earth.setAllowedSpawnTypes(
            false,
            MinecraftServer.getServer()
                .getCanSpawnAnimals());
        // The spawn ticket can leave the far end of the range in EmptyChunk before the players arrive.
        for (int cx = -1; cx <= 0; cx++) for (int cz = -1; cz <= 2; cz++) load(earth, cx, cz);
        for (int x = -12; x <= 12; x++) for (int z = -8; z <= 44; z++) {
            earth.setBlock(x, 170, z, RaidRange.FLOOR, 0, 2);
            require(earth.getBlock(x, 170, z) == RaidRange.FLOOR, "Missing range floor at " + x + "," + z);
        }
        earth.setSpawnLocation(0, 171, 4);
    }

    private void begin(int n, EntityPlayerMP pilot, EntityPlayerMP watch) throws Exception {
        step = n;
        ticks = 0;
        struck = false;
        since = System.nanoTime();
        evidence = new LinkedHashMap<>();
        report.put("step-" + step, evidence);
        RaidSync.progress(report, step);
        if (techniques != null && step >= 100) {
            techniques.begin(step, pilot, watch, evidence);
            if (RaidTechniques.preparing(step)) return; // Send the barrier only after the real site is ready.
        } else if (RaidSync.TREE && step == RaidSync.TREE_DEATH) {
            pilot.worldObj.getGameRules()
                .setOrCreateGameRule("keepInventory", "true");
            killActor(pilot);
        } else if (RaidSync.TREE && step >= 70 && step < RaidSync.FINISH) court.begin(step, pilot, watch, evidence);
        else if (step >= 100 && step < RaidSync.FINISH) range.begin(step, pilot, watch, evidence);
        else if (step >= 50 && step < 100) arena.begin(step, pilot, watch, evidence);
        else switch (step) {
            case 1 -> {
                require(RaidRange.supported(earth), "Range floor changed during login");
                evidence.put("worldSeed", Long.toString(earth.getSeed()));
                for (EntityPlayerMP actor : Arrays.asList(pilot, watch)) actor.inventory.clearInventory(null, -1);
                transfer(pilot, earth, .5, 171, .5, 0, 0);
                transfer(watch, earth, 5.5, 171, 5.5, 135, 0);
            }
            case 10, 20, 30 -> {
                prepare();
                if (step == 10) rewards(false, false);
                outside(pilot, true);
                outside(watch, false);
                for (EntityPlayerMP actor : Arrays.asList(pilot, watch)) {
                    actor.inventory.clearInventory(null, -1);
                    sustain(actor);
                }
                evidence.put("site", site.id());
                evidence.put("center", center);
            }
            case 11, 31 -> {
                plaza();
                require(
                    FictionCinematic.begin(pilot, site, false) && FictionTimeline.confined(ruins),
                    "Core did not admit boss");
            }
            case 21 -> {
                load(ruins, pedestal[0] >> 4, pedestal[2] >> 4);
                transfer(pilot, ruins, pedestal[0] + .5, pedestal[1] + 1, pedestal[2] + .5, 0, 60);
                TileRemasterNode plinth = (TileRemasterNode) ruins.getTileEntity(pedestal[0], pedestal[1], pedestal[2]);
                ItemStack key = new ItemStack(LoreRegistry.causalFragment, 2);
                pilot.inventory.setInventorySlotContents(pilot.inventory.currentItem, key);
                pilot.inventoryContainer.detectAndSendChanges();
                require(
                    FictionCinematic.deposit(pilot, plinth, RemasterRuntime.node(plinth))
                        && FictionTimeline.confined(ruins)
                        && pilot.getHeldItem() == key
                        && key.stackSize == 2,
                    "Pedestal key consumed or no court");
                evidence.put("fragmentCount", key.stackSize);
            }
            case 12, 22 -> {
                outside(pilot, true);
                outside(watch, false);
                evidence.put("outOfBounds", Arrays.asList(position(pilot), position(watch)));
            }
            case 13, 23 -> killActor(step == 13 ? pilot : watch);
            case 14, 24 -> {
                EntityPlayerMP outbound = step == 14 ? watch : pilot;
                transfer(outbound, earth, .5, 171, .5, 0, 0);
                evidence.put("escapeDimension", outbound.dimension);
            }
            case 19, 29, 42 -> {
                outside(pilot, true);
                transfer(watch, earth, .5, 171, .5, 0, 0);
            }
            default -> {}
        }
        RaidSync.begin(step, pilot, watch);
    }

    private void killActor(EntityPlayerMP actor) {
        dead = actor;
        // AngerMod's temporary login/dimension bubble sets disableDamage on survival players.
        require(!dead.capabilities.disableDamage, "Spawn protection persisted after leaving the spawn");
        dead.removePotionEffect(Potion.resistance.id);
        dead.attackEntityFrom(DamageSource.outOfWorld, 1000000F);
        require(!dead.isEntityAlive(), "No actual player death");
        evidence.put("died", dead.getCommandSenderName());
    }

    private boolean respawnInCourtTest(EntityPlayerMP current) {
        if (dead == null) return true;
        if (dead == current || !current.isEntityAlive() || current.ticksExisted < 5 || !current.onGround) return false;
        require(
            dead.getUniqueID()
                .equals(current.getUniqueID()) && evidence.containsKey("atRespawn"),
            "Missing pilot respawn");
        evidence.put("respawned", true);
        dead = null;
        return true;
    }

    private void prepare() {
        if (site != null) return;
        int dim = Config.prosperityDimId;
        if (DimensionManager.getWorld(dim) == null) DimensionManager.initDimension(dim);
        ruins = DimensionManager.getWorld(dim);
        require(ruins != null && ruins.provider instanceof WorldProviderProsperityRuins, "Prosperity not present");
        ruins.getGameRules()
            .setOrCreateGameRule("keepInventory", "true");
        site = RemasterPlanner.nearest(ruins.getSeed(), "fiction_expansion_project", 0, 0, 16);
        require(site != null && RemasterWorldgen.allowed(ruins, site), "No eligible project site");
        for (JsonObject node : RemasterRuntime.nodes(site)) {
            String id = RemasterRuntime.string(node, "id", "");
            if ("core-story-reading".equals(id)) center = RemasterRuntime.nodePosition(ruins, site, node);
            if ("witness-0".equals(id)) pedestal = RemasterRuntime.nodePosition(ruins, site, node);
        }
        require(center != null && pedestal != null, "Missing center/witness");
        plaza();
        chunk(pedestal[0] >> 4, pedestal[2] >> 4);
        require(
            ruins.getTileEntity(pedestal[0], pedestal[1], pedestal[2]) instanceof TileRemasterNode,
            "Missing actual plinth at " + Arrays.toString(
                pedestal) + " block=" + ruins.getBlock(pedestal[0], pedestal[1], pedestal[2]) + " site=" + site.id());
        require(
            ruins.getTileEntity(center[0], center[1], center[2]) instanceof TileRemasterNode,
            "Missing actual core");
        report.put("site", site.id());
    }

    private TileEntitySealedChest rewards(boolean earned, boolean claimed) {
        RemasterData data = RemasterData.get(ruins);
        require(data.flag(site.id(), RemasterData.OBSERVER_VICTORY) == earned, "Wrong observer loot state");
        int total = 0;
        TileEntitySealedChest first = null;
        for (JsonObject node : RemasterRuntime.nodes(site)) {
            String id = RemasterRuntime.string(node, "id", "");
            if (!id.startsWith("antimeme-vault-")) continue;
            int[] at = RemasterRuntime.nodePosition(ruins, site, node);
            if (step == 10) chunk(at[0] >> 4, at[2] >> 4);
            else load(ruins, at[0] >> 4, at[2] >> 4);
            var tile = ruins.getTileEntity(at[0], at[1], at[2]);
            boolean opened = claimed && "antimeme-vault-0".equals(id);
            require(data.flag(site.id(), "claimed:" + id) == opened, "Claim ledger " + id);
            if (opened) {
                require(
                    tile instanceof TileEntityUnsealedChest && ((TileEntityUnsealedChest) tile).getRewardTier() == 5,
                    "Reward reset or downgraded");
                TileEntityUnsealedChest reward = (TileEntityUnsealedChest) tile;
                int filled = 0;
                for (int i = 0; i < reward.getSizeInventory(); i++) if (reward.getStackInSlot(i) != null) filled++;
                require(filled > 0, "No contents in opened LuV chest");
                evidence.put("claimedSlots", filled);
            } else {
                require(tile instanceof TileEntitySealedChest, "Missing ring chest " + id);
                TileEntitySealedChest seal = (TileEntitySealedChest) tile;
                require(
                    seal.getTier() == 5 && seal.isRemasterNode(site.id(), id)
                        && RemasterRuntime.chestReady(seal) == earned,
                    "Bad ring reward " + id);
                if ("antimeme-vault-0".equals(id)) first = seal;
            }
            total++;
        }
        require(total == 10, "Vault number " + total);
        evidence.put("ringLuV", total);
        evidence.put("readyLuV", earned ? total - (claimed ? 1 : 0) : 0);
        return first;
    }

    // GTNH servers can return EmptyChunk from an ordinary world lookup before a player is present.
    static void load(WorldServer world, int x, int z) {
        ChunkTicketGuard.verifyLoadedChunk(world.theChunkProviderServer.loadChunk(x, z), x, z);
    }

    static void pad(WorldServer world, int x, int y, int z) {
        for (int cx = (x - 2) >> 4; cx <= (x + 2) >> 4; cx++)
            for (int cz = (z - 2) >> 4; cz <= (z + 2) >> 4; cz++) load(world, cx, cz);
        for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) world.setBlock(x + i, y, z + j, Blocks.stone, 0, 2);
    }

    private void chunk(int x, int z) {
        load(ruins, x, z);
        RemasterWorldgen.placeChunk(ruins, site, x, z);
    }

    private void plaza() {
        for (int x = (center[0] - 24) >> 4; x <= (center[0] + 26) >> 4; x++)
            for (int z = (center[2] - 24) >> 4; z <= (center[2] + 24) >> 4; z++) chunk(x, z);
    }

    private void outside(EntityPlayerMP player, boolean east) {
        int px = east ? site.maxX() + 12 : site.minX() - 12;
        int pz = center[2];
        pad(ruins, px, 198, pz);
        // Enter eight blocks from the staging pad. Moving onto it naturally ends AngerMod's arrival shield.
        if (player.worldObj != ruins) transfer(player, ruins, px + .5, 199, pz + 8.5, east ? 90 : -90, 24);
        transfer(player, ruins, px + .5, 199, pz + .5, east ? 90 : -90, 24);
    }

    private static void sustain(EntityPlayerMP player) {
        if (!player.isEntityAlive()) return;
        // Keep attacks live while waiting for slow renderers. The actual death test removes this effect.
        if (!player.isPotionActive(Potion.resistance))
            player.addPotionEffect(new PotionEffect(Potion.resistance.id, 12000, 4, true));
        if (player.getHealth() < player.getMaxHealth()) player.heal(player.getMaxHealth());
    }

    private static String binding(EntityPlayerMP actor) {
        return actor.getEntityData()
            .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
            .getString("gtsr.fictionBattle");
    }

    private boolean landed(EntityPlayerMP p) {
        return p.worldObj == ruins && p.isEntityAlive()
            && p.posX >= site.minX()
            && p.posX < site.maxX() + 1
            && p.posY >= site.minY()
            && p.posY < site.maxY() + 1
            && p.posZ >= site.minZ()
            && p.posZ < site.maxZ() + 1
            && !p.capabilities.isFlying
            && !p.capabilities.allowFlying;
    }

    private EntityOldEcho body() {
        EntityOldEcho found = null;
        for (Object entity : ruins.loadedEntityList)
            if (entity instanceof EntityOldEcho echo && echo.isFinalBattle() && echo.isEntityAlive()) {
                require(found == null, "Duplicate body");
                found = echo;
            }
        return found;
    }

    private void reactorPulse(EntityOldEcho boss) throws Exception {
        require(
            step == 32 && boss.isObserverBattle()
                && boss.worldObj == ruins
                && ruins.provider instanceof WorldProviderProsperityRuins,
            "Wrong IC2 test target");
        CenterGraphTcpFixture.verifyWorld(ruins, Paths.get(System.getProperty(RaidSync.KEY + "world")), RaidSync.RUN);
        int x = (int) Math.floor(boss.posX), y = (int) Math.floor(boss.posY) + 1, z = (int) Math.floor(boss.posZ) + 18;
        require(ruins.isAirBlock(x, y, z) && ruins.isAirBlock(x, y + 1, z), "Blocked blast probe");
        require(ruins.setBlock(x, y + 1, z, Blocks.glass, 0, 2), "Missing glass probe");
        try {
            Object burst = TestLabRuinsReactor.blast(ruins, x + .5, y + .5, z + .5, 25F);
            TestLabReflect.call(burst, "doExplosion");
            long[][] rows = (long[][]) TestLabReflect.field(burst, "destroyedBlockPositions");
            for (long[] row : rows) require(row == null, "IC2 scheduled block destruction in the ruins");
            require(ruins.getBlock(x, y + 1, z) == Blocks.glass, "IC2 broke the glass probe");
            evidence.put("glassIntact", true);
            evidence.put("nativeRays", true);
            evidence.put("blast", Arrays.asList(x + .5, y + .5, z + .5));
        } finally {
            if (ruins.getBlock(x, y + 1, z) == Blocks.glass) ruins.setBlockToAir(x, y + 1, z);
        }
    }

    private void strike(EntityPlayerMP pilot, EntityOldEcho boss, boolean reactor) throws Exception {
        if (boss.awakening() || boss.getPhaseLockTicks() > 0 || boss.hurtResistantTime > 0) return;
        int phase = boss.getCombatPhase();
        float before = boss.getHealth();
        if (reactor) {
            reactorPulse(boss);
            require(
                boss.hasReactorScar() && before - boss.getHealth() == boss.getMaxHealth() * .10F,
                "IC2 damage or scar " + (before - boss.getHealth()));
        } else {
            if (boss.getDistanceSqToEntity(pilot) > 30 * 30 || !boss.canEntityBeSeen(pilot)) {
                transfer(pilot, ruins, center[0] + .5, center[1] + 1, center[2] + 12.5, 180, -25);
                return;
            }
            if (!boss.attackEntityFrom(DamageSource.causePlayerDamage(pilot), 8E7F)) return;
            require(
                phase < 4
                    ? boss.getCombatPhase() == phase + 1
                        && boss.getHealth() == BossVitality.floor(phase, boss.getMaxHealth())
                    : !boss.isEntityAlive(),
                "Skipped phase or missed death");
        }
        evidence.put("hit", reactor ? "ExplosionIC2.Nuclear 25" : "player");
        evidence.put("before", before);
        evidence.put("after", boss.getHealth());
        if (step == 36) retaliation = ruins.getTotalWorldTime();
        struck = true;
    }

    /** Probe the same column across the first battle, the invitation and the nuclear retaliation. */
    private void intake(boolean expected) {
        if (evidence.containsKey("intakeLimited")) return;
        BaseMetaTileEntity base = new BaseMetaTileEntity();
        base.setWorldObj(ruins);
        base.xCoord = center[0];
        base.zCoord = center[2];
        boolean limited = ProsperityAirIntake.unstable(base);
        require(limited == expected, "Prosperity air intake restriction at step " + step + " was " + limited);
        evidence.put("intakeLimited", limited);
    }

    private boolean verify(EntityPlayerMP pilot, EntityPlayerMP watch) throws Exception {
        if (step >= 50) return arena.ready(step, pilot, watch, evidence);
        sustain(pilot);
        sustain(watch);
        FictionTimeline timeline = FictionTimeline.get(ruins);
        if (step == 10 || step == 20 || step == 30 || step == 19 || step == 29 || step == 42) {
            require(
                !timeline.fighting() && binding(pilot).isEmpty() && binding(watch).isEmpty(),
                "Stale arena binding");
            require(!landed(pilot) && !landed(watch), "Unable to leave arena");
            require(
                pilot.worldObj == ruins && watch.worldObj == (step % 10 == 0 ? ruins : earth),
                "Unable to change dimension");
            if (step % 10 == 0) {
                intake(step == 10);
                evidence.put(
                    "arrivalShields",
                    Arrays.asList(pilot.capabilities.disableDamage, watch.capabilities.disableDamage));
                if (pilot.capabilities.disableDamage || watch.capabilities.disableDamage) return false;
            }
            return ticks >= 32;
        }
        boolean damage = step >= 15 && step <= 18 || step >= 25 && step <= 28 || step >= 32 && step <= 36 || step >= 38;
        if (damage && !struck) {
            EntityOldEcho live = body();
            require(live != null && timeline.fighting(), "No active body for hit");
            strike(pilot, live, step == 32);
            if (!struck) return false;
        }
        ChunkCoordinates spawn = FictionTimeline.arenaSpawn(ruins);
        if (step == 18 || step == 28 || step == 41) {
            require(
                body() == null && !timeline.fighting() && timeline.worldCompleted() && spawn == null,
                "Arena not released");
            intake(false);
            require(binding(pilot).isEmpty() && binding(watch).isEmpty(), "Stale player binding");
            require(
                RemasterData.get(ruins)
                    .flag(site.id(), "pedestalsReleased"),
                "Witnesses not released");
            if (step == 18 && !evidence.containsKey("openingTick")) {
                TileEntitySealedChest seal = rewards(true, false);
                require(seal != null, "No sample vault");
                transfer(pilot, ruins, seal.xCoord + .5, seal.yCoord + 1, seal.zCoord + .5, 0, 80);
                seal.tryUnlockByClick(pilot);
                require(seal.getOpeningTicks() == 0, "Right click did not release the seal");
                evidence.put("openingTick", ticks);
            }
            if (step == 18 && ticks - (int) evidence.get("openingTick") < 65) return false;
            if (!evidence.containsKey("released")) rewards(true, true);
            evidence.put("released", true);
            return ticks >= 10;
        }
        require(
            timeline.fighting() && !timeline.worldCompleted()
                && spawn != null
                && spawn.equals(ruins.provider.getSpawnPoint())
                && spawn.equals(ruins.provider.getRandomizedSpawnPoint())
                && spawn.posX == center[0]
                && spawn.posY == center[1]
                && spawn.posZ == center[2] + 12,
            "Spawn override/lock lost");
        if (step == 11 || step == 21 || step == 31 || step == 36 || step == 37) intake(true);
        if ((step == 13 || step == 23) && dead != null) {
            EntityPlayerMP current = step == 13 ? pilot : watch;
            if (dead == current || !current.isEntityAlive() || current.ticksExisted < 5) return false;
            require(
                dead.getUniqueID()
                    .equals(current.getUniqueID()),
                "Unexpected player replacement");
            evidence.put("replacement", true);
            dead = null;
        }
        if (!landed(pilot) || !landed(watch)) return false;
        if (step == 13 || step == 14 || step == 23 || step == 24) {
            if (step == 13 || step == 23) require(evidence.containsKey("atRespawn"), "Missing respawn event");
            if (pilot.capabilities.disableDamage || watch.capabilities.disableDamage) {
                for (EntityPlayerMP actor : Arrays.asList(pilot, watch)) {
                    if (!actor.capabilities.disableDamage) continue;
                    String key = "protectedArrival-" + actor.getCommandSenderName();
                    if (!evidence.containsKey(key)) {
                        evidence.put(key, position(actor));
                        // Displace from the recorded return point only after checking confinement and the new body.
                        int dx = actor.posX < center[0] ? 9 : -9;
                        transfer(actor, ruins, center[0] + .5 + dx, center[1], center[2] - 8.5, 0, -25);
                    }
                }
                return false;
            }
        }
        require(!binding(pilot).isEmpty() && binding(pilot).equals(binding(watch)), "Split party binding");
        evidence.put("binding", binding(pilot));
        evidence.put("spawn", Arrays.asList(spawn.posX, spawn.posY, spawn.posZ));
        if (step == 36) {
            require(body() == null, "No retaliation gap");
            evidence.put("scarHeldLock", true);
            return true;
        }
        EntityOldEcho boss = body();
        if (boss == null && step == 37) return false;
        require(boss != null && boss.isCourtBattle() == (step >= 21 && step <= 27 || step >= 37), "Wrong active boss");
        if (step == 37) {
            long elapsed = ruins.getTotalWorldTime() - retaliation;
            require(
                evidence.containsKey("delay") || elapsed >= 240 && elapsed <= 260,
                "Unexpected retaliation delay " + elapsed);
            evidence.putIfAbsent("delay", elapsed);
        }
        evidence.put("entity", boss.getEntityId());
        evidence.put("phase", boss.getCombatPhase());
        evidence.put("hp", boss.getHealth());
        evidence.put("max", boss.getMaxHealth());
        evidence.put("kind", boss.getKind().code);
        evidence.put("layers", BossVitality.layers(boss.getHealth(), BossVitality.LAYER));
        evidence.put("scar", boss.hasReactorScar());
        return ticks >= 5;
    }
}
