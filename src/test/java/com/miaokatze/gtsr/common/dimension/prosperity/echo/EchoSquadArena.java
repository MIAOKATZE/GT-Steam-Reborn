// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.ContainerPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.pathfinding.PathEntity;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityMobSpawner;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.event.world.ChunkEvent;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BlockSealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionCinematic;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.HistoryProgress;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.ItemProsperityJournal;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.NavigatorNetwork;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.BranchBeeSpawner;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.ChestTier;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.FictionPedestalBlock;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterBlock;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterBlocks;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSpawn;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.IslandMegaTree;
import com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;

/** Flat test floor with native block DDA, swept movement, projectile ticks and production squad decisions. */
final class EchoSquadArena extends WorldServer {

    private Target victim;
    com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterArenaContracts.Floor factory;
    private boolean wall, loaded, eastBlocked, missingNeighbor, courtObstruction, pit, parapet;
    private boolean forbidMissingReads, rejectSpawn;
    private TileRemasterNode starter;
    private TileEntitySealedChest vault;
    private TileEntity cage;
    private int pathX, pathZ;

    private EchoSquadArena() {
        super(null, null, null, 0, null, null);
    }

    static void verify() throws Exception {
        for (EchoKind kind : EchoKind.values()) {
            if (kind.isRetired() || kind.isHeavy() || kind.isRitual() || kind == EchoKind.DO02) continue;
            for (int skill = 1; skill <= (kind == EchoKind.DI11 ? 2 : 1); skill++) {
                for (int mode = 0; mode < 4; mode++) create().cast(kind, skill, mode);
            }
        }
        create().healing();
        create().spiral();
        create().mirror(false);
        create().mirror(true);
        create().mirrorBreak();
        create().mirrorExclusions();
        create().lineEnd(false);
        create().lineEnd(true);
        create().levels();
        create().blockedLeap();
        create().blockedReturn(EchoKind.DR01);
        create().blockedReturn(EchoKind.DR20);
        create().peaceful();
        for (EchoKind kind : EchoKind.values())
            if (kind.isMinor() && kind.hasBossBar() && !kind.isRetired()) create().lastStand(kind);
        for (EchoKind kind : new EchoKind[] { EchoKind.DI07, EchoKind.DI08 }) {
            create().closeCounter(kind, false);
            create().closeCounter(kind, true);
        }
        create().reload();
        create().legacyHealth();
        create().cages();
        create().broodShield();
        create().sniper(false);
        create().sniper(true);
        create().lob();
        create().reflected();
        create().brood();
        create().broodHealing();
        create().formation();
        create().overlap();
        create().parry();
        create().rally();
        create().positioning();
        for (boolean thrust : new boolean[] { false, true }) {
            create().oathguard(false, thrust);
            create().oathguard(true, thrust);
        }
        create().guard();
        create().unloaded();
        create().loseSight();
        create().legacyArchive(439);
        create().legacyArchive(440);
        create().entryGifts();
        create().challenge(true);
        create().challenge(false);
        create().branchBees();
    }

    static EchoSquadArena create() throws Exception {
        EchoSquadArena w = allocate(EchoSquadArena.class);
        set(World.class, w, "theProfiler", new Profiler());
        set(World.class, w, "worldInfo", new WorldInfo(new NBTTagCompound()));
        set(World.class, w, "provider", new WorldProviderSurface());
        set(World.class, w, "collidingBoundingBoxes", new ArrayList<>());
        w.rand = new Random(1);
        w.playerEntities = new ArrayList<>();
        w.loadedEntityList = new ArrayList<>();
        w.worldAccesses = new ArrayList<>();
        w.loaded = true;
        w.chunkProvider = (IChunkProvider) Proxy.newProxyInstance(
            EchoSquadArena.class.getClassLoader(),
            new Class<?>[] { IChunkProvider.class },
            (p, method, args) -> {
                if (method.getName()
                    .equals("chunkExists")) return w.loaded && !(w.missingNeighbor && (int) args[0] == -1);
                throw new AssertionError("Unexpected chunk request " + method);
            });
        w.victim = allocate(Target.class);
        w.victim.init(w);
        return w;
    }

    private RemasterSite plaza() throws Exception {
        set(World.class, this, "provider", allocate(WorldProviderProsperityRuins.class));
        set(World.class, this, "perWorldStorage", new MapStorage(null));
        RemasterSite site = new RemasterSite("fiction_expansion_project", 0, 17L, -78, 39, -78, "natural-prefab");
        RemasterData.get(this)
            .register(site);
        return site;
    }

    private void entryGifts() throws Exception {
        plaza();
        set(EntityPlayer.class, victim, "field_146106_i", new GameProfile(victim.getUniqueID(), "Witness"));
        ItemProsperityJournal journal = LoreRegistry.journal;
        Item compass = LoreRegistry.RELICS.put(NavigatorNetwork.RELIC_ID, Items.compass);
        try {
            LoreRegistry.journal = new ItemProsperityJournal();
            victim.inventory = new InventoryPlayer(victim);
            victim.inventoryContainer = new ContainerPlayer(victim.inventory, false, victim);
            victim.capabilities.isCreativeMode = true;
            for (int i = 0; i < victim.inventory.mainInventory.length; i++)
                victim.inventory.mainInventory[i] = new ItemStack(Items.book, 64);
            rejectSpawn = true;
            check(!LoreRegistry.giveFirstJournal(victim), "a refused overflow drop cannot consume the journal");
            check(
                !NavigatorNetwork.giveCompass(victim)
                    && !HistoryProgress.hasRelicEvidence(victim, NavigatorNetwork.RELIC_ID),
                "creative overflow cannot invent compass evidence");
            rejectSpawn = false;
            check(LoreRegistry.giveFirstJournal(victim) && NavigatorNetwork.giveCompass(victim), "retry entry gifts");
            check(loadedEntityList.size() == 2, "full inventory receives both physical drops");
            for (int i = 0; i < 2; i++) {
                EntityItem drop = (EntityItem) loadedEntityList.get(i);
                ItemStack gift = drop.getEntityItem();
                check(
                    gift.stackSize == 1 && gift.getItem() == (i == 0 ? LoreRegistry.journal : Items.compass)
                        && victim.getCommandSenderName()
                            .equals(drop.func_145798_i()),
                    "one owned entry gift " + i);
            }
            victim.capabilities.isCreativeMode = false;
            victim.inventory.mainInventory[0] = null;
            check(
                !LoreRegistry.giveFirstJournal(victim) && !NavigatorNetwork.giveCompass(victim)
                    && victim.getHeldItem() == null,
                "a second arrival cannot duplicate a pending gift");
            ((EntityItem) loadedEntityList.get(1)).setDead();
            check(
                NavigatorNetwork.giveCompass(victim) && NavigatorNetwork.holdsCompass(victim)
                    && !NavigatorNetwork.giveCompass(victim),
                "lost compass is reissued once");
        } finally {
            NavigatorNetwork.resetServerState();
            LoreRegistry.journal = journal;
            if (compass == null) LoreRegistry.RELICS.remove(NavigatorNetwork.RELIC_ID);
            else LoreRegistry.RELICS.put(NavigatorNetwork.RELIC_ID, compass);
        }
    }

    private void legacyArchive(int elapsed) throws Exception {
        RemasterSite site = plaza();
        NBTTagCompound record = new NBTTagCompound(), saved = new NBTTagCompound();
        record.setString("id", site.id());
        record.setInteger("elapsed", elapsed);
        record.setInteger("x", 0);
        record.setInteger("z", 0);
        NBTTagList sites = new NBTTagList();
        sites.appendTag(record);
        saved.setTag("sites", sites);
        FictionTimeline timeline = FictionTimeline.get(this);
        timeline.readFromNBT(saved);
        FictionCinematic encounter = new FictionCinematic();
        TickEvent.WorldTickEvent end = new TickEvent.WorldTickEvent(Side.SERVER, TickEvent.Phase.END, this);
        encounter.tick(end);
        check(
            !RemasterData.get(this)
                .flag(site.id(), RemasterData.OBSERVER_VICTORY),
            "archival time cannot award the vaults");
        if (elapsed == 440) {
            check(timeline.worldCompleted() && !timeline.fighting() && loadedEntityList.isEmpty(), "archived ending");
            check(timeline.completedAt(RemasterData.get(this), site.id()), "pre-pedestal archive keeps its retry");
            return;
        }
        check(timeline.fighting() && !timeline.worldCompleted() && loadedEntityList.size() == 1, "resume old battle");
        EntityOldEcho first = (EntityOldEcho) loadedEntityList.remove(0);
        timeline.writeToNBT(saved);
        timeline.readFromNBT(saved);
        for (int step = 1; step <= 3; step++) {
            getWorldInfo().incrementTotalWorldTime(step * 20L);
            encounter.tick(end);
            check(loadedEntityList.size() == (step < 3 ? 0 : 1) && FictionTimeline.confined(this), "body grace period");
        }
        EntityOldEcho restored = (EntityOldEcho) loadedEntityList.get(0);
        check(
            first.getUniqueID()
                .equals(restored.getUniqueID()),
            "checkpoint restores the same body");
    }

    @SuppressWarnings("unchecked")
    private void challenge(boolean firstScar) throws Exception {
        RemasterSite site = plaza();
        starter = new TileRemasterNode();
        starter.initialize(site.id(), "core-story-reading", "memory");
        starter.yCoord = 40;
        starter.setWorldObj(this);
        victim.inventory = new InventoryPlayer(victim);
        victim.setSneaking(true);
        Map<String, RemasterBlock> registry = (Map<String, RemasterBlock>) get(RemasterBlocks.class, "REGISTRY");
        String key = "gtsr:fiction_starter";
        RemasterBlock previous = registry.put(key, new FictionPedestalBlock(true));
        FictionCinematic encounter = new FictionCinematic();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(encounter);
        try {
            archive(site, registry, null);
            check(RemasterRuntime.valid(victim, starter), "physical starter matches authored tile");
            check(!ObserverCombat.challenge(victim, starter), "cannot challenge before the ending");
            activateStarter("gtsr.fiction.reading gtsr.causal_observer.started");
            FictionTimeline timeline = FictionTimeline.get(this);
            check(timeline.fighting() && !timeline.worldCompleted(), "archiving witnesses starts combat");
            check(FictionTimeline.arenaSpawn(this).posZ == 12, "temporary spawn on the plaza");
            EntityOldEcho first = (EntityOldEcho) loadedEntityList.get(0);
            check(first.isObserverBattle(), "first archive summons the combat body");
            vaults(site, 0);
            if (firstScar) {
                arrivalOwnership(encounter);
                retaliation(encounter, timeline, first, site);
                check(
                    !RemasterData.get(this)
                        .flag(site.id(), "courtInvitation"),
                    "no voluntary invitation from retaliation");
                return;
            }
            finish(first);
            vaults(site, 10);
            check("death_a".equals(first.getVisualClip()), "clean victory keeps the ordinary collapse");
            check(
                !timeline.fighting() && timeline.worldCompleted() && FictionTimeline.arenaSpawn(this) == null,
                "a clean defeat releases the dimension");
            check(
                FictionCinematic.missingPedestals(this, site)
                    .size() == 15,
                "witness slots released");
            for (int i = 0; i < 15; i++) check(
                !RemasterData.get(this)
                    .state(site.id())
                    .hasKey("offering:witness-" + i),
                "no ghost offering " + i);
            check(!first.preventEntitySpawning, "corpse cannot obstruct a fragment invitation");
            loadedEntityList.add(first);
            invitation(site, registry);
            loadedEntityList.remove(first);
            secondProject(encounter, site, registry, first);
            victim.inventory.mainInventory[0] = new ItemStack(Blocks.stone);
            activateStarter("gtsr.causal_observer.summon");
            victim.inventory.mainInventory[0] = null;
            victim.capabilities.isCreativeMode = true;
            activateStarter("gtsr.causal_observer.summon");
            victim.capabilities.isCreativeMode = false;
            missingNeighbor = true;
            activateStarter("gtsr.causal_observer.blocked");
            missingNeighbor = false;
            eastBlocked = true;
            activateStarter("gtsr.causal_observer.blocked");
            eastBlocked = false;
            check(loadedEntityList.isEmpty(), "blocked summons leave no entity");
            activateStarter("gtsr.causal_observer.started");
            activateStarter("gtsr.causal_observer.active");
            EntityOldEcho boss = (EntityOldEcho) loadedEntityList.get(0);
            check(
                loadedEntityList.size() == 1 && boss.isObserverBattle()
                    && boss.getHealth() == EchoKind.DO02.maxHealth
                    && boss.posX == 5.5
                    && boss.posY == 44
                    && boss.posZ == .5,
                "one encounter at the east landing");
            victim.setPosition(20, 40, 0);
            check(!RemasterRuntime.activateNode(this, 0, 40, 0, victim), "no remote activation");
            fourthPhase(boss);
            check(
                !boss.hasReactorScar() && boss.reactorStrike(new DamageSource("nuke").setExplosion(), 60, 1)
                    && !boss.isEntityAlive(),
                "first nuclear damage on the final blow");
            loadedEntityList.remove(boss);
            awaitCourt(encounter, timeline);
            vaults(site, 10);
        } finally {
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(encounter);
            if (previous == null) registry.remove(key);
            else registry.put(key, previous);
        }
    }

    private void arrivalOwnership(FictionCinematic encounter) throws Exception {
        encounter.loggedIn(new PlayerEvent.PlayerLoggedInEvent(victim));
        Map<?, ?> arrivals = (Map<?, ?>) get(encounter, "arrivals");
        Target replacement = allocate(Target.class);
        replacement.init(create());
        replacement.setEntityId(victim.getEntityId());
        set(Entity.class, replacement, "entityUniqueID", victim.getUniqueID());
        encounter.respawn(new PlayerEvent.PlayerRespawnEvent(replacement));
        check(arrivals.get(victim.getUniqueID()) == victim, "an unrelated dimension cannot register a fresh arrival");
        replacement.getEntityData()
            .setTag(
                Target.PERSISTED_NBT_TAG,
                victim.getEntityData()
                    .getCompoundTag(Target.PERSISTED_NBT_TAG)
                    .copy());
        encounter.respawn(new PlayerEvent.PlayerRespawnEvent(replacement));
        encounter.logout(new PlayerEvent.PlayerLoggedOutEvent(victim));
        check(arrivals.get(victim.getUniqueID()) == replacement, "late logout cannot discard the new bound player");
        encounter.logout(new PlayerEvent.PlayerLoggedOutEvent(replacement));
        check(arrivals.isEmpty(), "actual logout releases the queue");
        encounter.changed(new PlayerEvent.PlayerChangedDimensionEvent(replacement, provider.dimensionId, 0));
        check(arrivals.get(victim.getUniqueID()) == replacement, "bound player cannot switch dimensions freely");
        encounter.logout(new PlayerEvent.PlayerLoggedOutEvent(replacement));
        encounter.loggedIn(new PlayerEvent.PlayerLoggedInEvent(replacement));
        check(
            arrivals.get(victim.getUniqueID()) == replacement,
            "offline binding survives reconnect outside the arena");
        encounter.logout(new PlayerEvent.PlayerLoggedOutEvent(replacement));
    }

    private void vaults(RemasterSite site, int expected) {
        BlockSealedChest previous = ForgottenLakeEncounterRegistry.sealedChest;
        if (previous == null) ForgottenLakeEncounterRegistry.sealedChest = new BlockSealedChest();
        try {
            int total = 0, ready = 0;
            for (JsonObject node : RemasterRuntime.nodes(site)) {
                if (!ChestTier.observerReward(site, node)) continue;
                int[] pos = RemasterRuntime.nodePosition(this, site, node);
                vault = new TileEntitySealedChest();
                vault.setWorldObj(this);
                vault.xCoord = pos[0];
                vault.yCoord = pos[1];
                vault.zCoord = pos[2];
                vault.initializeRemaster(
                    ChestTier.resolveTier(site, node),
                    site.id(),
                    node.get("id")
                        .getAsString());
                vault.blockMetadata = RemasterRuntime.meta(
                    node.get("block")
                        .getAsString());
                check(vault.getTier() == 5, "victory grade");
                if (RemasterRuntime.chestReady(vault)) ready++;
                total++;
            }
            check(total == 10 && ready == expected, "victory vaults: expected " + expected + ", found " + ready);
        } finally {
            vault = null;
            ForgottenLakeEncounterRegistry.sealedChest = previous;
        }
    }

    private void fourthPhase(EntityOldEcho body) {
        body.getDataWatcher()
            .updateObject(28, EntityOldEcho.DEMONSTRATION_BIRTH_TICKS);
        for (int step = body.getCombatPhase(); step < 4; step++) {
            body.setHealth(0);
            for (int tick = 0; tick < 60; tick++) body.tickPhaseTransition();
        }
    }

    private void finish(EntityOldEcho body) {
        fourthPhase(body);
        body.setHealth(0);
        body.onDeath(DamageSource.generic);
        check(!body.isEntityAlive(), "accepted defeat");
        loadedEntityList.remove(body);
    }

    private void invitation(RemasterSite site, Map<String, RemasterBlock> registry) {
        String key = "gtsr:fiction_witness_pedestal";
        RemasterBlock previous = registry.put(key, new FictionPedestalBlock(false));
        Item fragment = LoreRegistry.causalFragment;
        TileRemasterNode core = starter;
        try {
            LoreRegistry.causalFragment = Items.emerald;
            for (JsonObject node : RemasterRuntime.nodes(site)) {
                if (!"witness-7".equals(
                    node.get("id")
                        .getAsString()))
                    continue;
                starter = new TileRemasterNode();
                starter.initialize(site.id(), "witness-7", "memory");
                int x = starter.xCoord = site.x + node.get("x")
                    .getAsInt();
                int y = starter.yCoord = site.y + node.get("y")
                    .getAsInt();
                int z = starter.zCoord = site.z + node.get("z")
                    .getAsInt();
                starter.setWorldObj(this);
                victim.setPosition(x + 1, y, z);
                victim.inventory.mainInventory[0] = new ItemStack(Items.book);
                check(
                    RemasterRuntime.activateNode(this, x, y, z, victim) && !FictionTimeline.confined(this),
                    "a released slot rejects a witness");
                ItemStack held = new ItemStack(Items.emerald, 2);
                victim.inventory.mainInventory[0] = held;
                check(
                    RemasterRuntime.activateNode(this, x, y, z, victim) && FictionTimeline.confined(this),
                    "invite the court");
                check(
                    RemasterRuntime.activateNode(this, x, y, z, victim) && loadedEntityList.size() == 2,
                    "one live court beside the still dissolving corpse");
                check(held == victim.getHeldItem() && held.stackSize == 2, "the invitation never consumes a fragment");
                check(
                    !FictionTimeline.get(this)
                        .worldCompleted(),
                    "the court restores restrictions");
                EntityOldEcho court = (EntityOldEcho) loadedEntityList.get(1);
                check(court.isCourtBattle() && court.posY == 46, "court floats above the starter");
                // The invitation pedestal is outside the fight. Enter the plaza before simulating a victory.
                victim.setPosition(core.xCoord + 2, core.yCoord, core.zCoord);
                check(court.inBattlefield(victim), "the challenger reached the summoned court");
                finish(court);
                check(!FictionTimeline.confined(this), "defeat releases the invited court");
                check(
                    FictionTimeline.get(this)
                        .worldCompleted(),
                    "optional court released");
                return;
            }
            throw new AssertionError("missing pedestal");
        } finally {
            LoreRegistry.causalFragment = fragment;
            if (previous == null) registry.remove(key);
            else registry.put(key, previous);
            starter = core;
            victim.inventory.mainInventory[0] = null;
            victim.setPosition(2, 40, 0);
        }
    }

    private void retaliation(FictionCinematic encounter, FictionTimeline timeline, EntityOldEcho body,
        RemasterSite site) {
        DamageSource blast = new DamageSource("nuke").setExplosion();
        check(!body.reactorStrike(blast, 60, 10) && !body.hasReactorScar(), "protected birth is not a scar");
        body.getDataWatcher()
            .updateObject(28, EntityOldEcho.DEMONSTRATION_BIRTH_TICKS);
        check(body.reactorStrike(blast, 25, 1) && body.hasReactorScar(), "nonlethal scar");
        NBTTagCompound stored = new NBTTagCompound();
        timeline.writeToNBT(stored);
        NBTTagCompound saved = new NBTTagCompound();
        body.writeToNBT(saved);
        check(
            stored.getCompoundTag("battle")
                .getBoolean("reactorScar"),
            "battle retains nuclear damage independently");
        saved.removeTag("reactorScar");
        loadedEntityList.remove(body);
        timeline.readFromNBT(stored);
        check(timeline.fighting() && !timeline.worldCompleted(), "reloading the battle restores confinement");
        EntityOldEcho restored = new EntityOldEcho(this);
        restored.readFromNBT(saved);
        encounter.joined(new net.minecraftforge.event.entity.EntityJoinWorldEvent(restored, this));
        spawnEntityInWorld(restored);
        check(restored.hasReactorScar(), "battle restores the scar on an older entity snapshot");
        EntityOldEcho duplicate = new EntityOldEcho(this);
        duplicate.readFromNBT(saved);
        net.minecraftforge.event.entity.EntityJoinWorldEvent join = new net.minecraftforge.event.entity.EntityJoinWorldEvent(
            duplicate,
            this);
        encounter.joined(join);
        check(join.isCanceled() && duplicate.isDead, "a duplicate chunk record cannot fork the battle");
        encounter.victory(new EchoDeathEvent(duplicate, DamageSource.generic));
        encounter.victory(new EchoDeathEvent(restored, DamageSource.generic));
        check(timeline.finalScene(victim) != null, "an old copy or unconfirmed death cannot retire the live boss");
        vaults(site, 0);
        finish(restored);
        check("death_b".equals(restored.getVisualClip()), "restored reactor scar survives an ordinary final blow");
        check(timeline.fighting() && !timeline.worldCompleted(), "a later non-nuclear kill still provokes the court");
        vaults(site, 10);
        check(
            FictionCinematic.missingPedestals(this, site)
                .isEmpty(),
            "offerings remain during retaliation");
        RemasterData data = RemasterData.get(this);
        data.flag(site.id(), "claimed:antimeme-vault-0", true);
        NBTTagCompound progress = new NBTTagCompound();
        data.writeToNBT(progress);
        data.readFromNBT(progress);
        vaults(site, 9);
        awaitCourt(encounter, timeline);
        vaults(site, 9);
        check(
            FictionCinematic.missingPedestals(this, site)
                .size() == 15,
            "court releases the offerings");
    }

    private void awaitCourt(FictionCinematic encounter, FictionTimeline timeline) {
        NBTTagCompound stored = new NBTTagCompound();
        timeline.writeToNBT(stored);
        timeline.readFromNBT(stored);
        TickEvent.WorldTickEvent end = new TickEvent.WorldTickEvent(Side.SERVER, TickEvent.Phase.END, this);
        for (int elapsed = 1; elapsed < 240; elapsed++) {
            getWorldInfo().incrementTotalWorldTime(elapsed);
            encounter.tick(end);
            check(
                loadedEntityList.isEmpty() && FictionTimeline.arenaSpawn(this) != null && !timeline.worldCompleted(),
                "sealed throughout the death animation");
        }
        timeline.writeToNBT(stored);
        timeline.readFromNBT(stored);
        courtObstruction = true;
        getWorldInfo().incrementTotalWorldTime(240);
        encounter.tick(end);
        check(loadedEntityList.size() == 1 && FictionTimeline.confined(this), "one retaliating court at tick 240");
        encounter.tick(end);
        check(loadedEntityList.size() == 1, "the same deadline cannot admit another court");
        EntityOldEcho court = (EntityOldEcho) loadedEntityList.get(0);
        check(
            court.isCourtBattle() && (court.posX != .5 || court.posY != 46 || court.posZ != .5)
                && getCollidingBoundingBoxes(court, court.boundingBox).isEmpty(),
            "a newly obstructed plaza cannot prevent retaliation");
        NBTTagCompound relocated = new NBTTagCompound();
        court.writeToNBT(relocated);
        check(
            court.posX == relocated.getDouble("ax") && court.posY == relocated.getDouble("ay")
                && court.posZ == relocated.getDouble("az"),
            "court's drift anchor follows the safe location");
        finish(court);
        check(timeline.worldCompleted() && !FictionTimeline.confined(this), "retaliation releases only on victory");
    }

    /** The same survivor has every personal witness and a clean victory, but this ring is new. */
    private void secondProject(FictionCinematic encounter, RemasterSite first, Map<String, RemasterBlock> registry,
        EntityOldEcho defeated) throws Exception {
        FictionTimeline timeline = FictionTimeline.get(this);
        RemasterData data = RemasterData.get(this);
        TileRemasterNode home = starter;
        victim.setSneaking(false);
        activateStarter("gtsr.causal_observer.summon gtsr.fiction.world_completed");
        check(!timeline.fighting(), "standing at a finished ring registers without starting combat");
        RemasterSite next = new RemasterSite(first.prefab, 0, 17L, 434, 39, -78, "natural-prefab");
        data.register(next);
        starter = new TileRemasterNode();
        starter.initialize(next.id(), "core-story-reading", "memory");
        starter.xCoord = 512;
        starter.yCoord = 40;
        starter.setWorldObj(this);
        victim.setPosition(514, 40, 0);
        victim.setSneaking(true);
        check(!ObserverCombat.challenge(victim, starter), "an old victory cannot skip another ring");
        archive(next, registry, () -> {
            NBTTagCompound partial = new NBTTagCompound();
            data.writeToNBT(partial);
            data.readFromNBT(partial);
            String missing = "gtsr.fiction.reading gtsr.fiction.requirements gtsr.fiction.missing";
            activateStarter(missing);
            victim.setSneaking(false);
            activateStarter(missing);
            check(timeline.blue() && !timeline.fighting(), "fourteen deposits never reseal the world");
        });
        rejectSpawn = true;
        activateStarter("gtsr.fiction.reading gtsr.causal_observer.blocked");
        rejectSpawn = false;
        check(
            !timeline.sites.containsKey(next.id()) && timeline.blue()
                && !FictionTimeline.confined(this)
                && FictionCinematic.missingPedestals(this, next)
                    .isEmpty()
                && data.state(next.id())
                    .hasKey("offering:witness-14", 10),
            "a cancelled entity spawn rolls back only the combat reservation");
        activateStarter("gtsr.fiction.reading gtsr.causal_observer.started");
        EntityOldEcho body = (EntityOldEcho) loadedEntityList.get(0);
        check(body.isObserverBattle() && body.posX == 517.5, "second observer uses its own center");
        activateStarter("gtsr.causal_observer.active");
        check(loadedEntityList.size() == 1, "no duplicate challenge");
        vaults(first, 10);
        vaults(next, 0);
        NBTTagCompound saved = new NBTTagCompound();
        timeline.writeToNBT(saved);
        check(saved.getBoolean("worldCompleted"), "a second battle must not erase the first ending");
        timeline.readFromNBT(saved);
        encounter.joined(new net.minecraftforge.event.entity.EntityJoinWorldEvent(body, this));
        check(timeline.finalScene(victim) != null, "the reloaded body publishes a scene to players at the new ring");
        EntityOldEcho stale = new EntityOldEcho(this);
        stale.readFromNBT(
            saved.getCompoundTag("battle")
                .getCompoundTag("checkpoint"));
        check(
            body.getUniqueID()
                .equals(stale.getUniqueID()),
            "checkpoint preserves the live UUID");
        FictionTimeline.recordStrike(stale);
        NBTTagCompound afterStrike = new NBTTagCompound();
        timeline.writeToNBT(afterStrike);
        check(
            !afterStrike.getCompoundTag("battle")
                .getBoolean("reactorScar"),
            "old body cannot provoke the court");
        encounter.victory(new EchoDeathEvent(defeated, DamageSource.generic));
        check(
            !timeline.worldCompleted() && !timeline.blue()
                && FictionTimeline.confined(this)
                && FictionTimeline.arenaSpawn(this).posX == 512,
            "old deaths cannot remove the new air limit, arena or purple sky after reload");
        arrivalOwnership(encounter);
        finish(body);
        check(
            !victim.getEntityData()
                .getCompoundTag(Target.PERSISTED_NBT_TAG)
                .hasKey("gtsr.fictionBattle"),
            "victory releases the returning player's binding");
        check(
            timeline.blue() && timeline.completedAt(data, next.id())
                && timeline.completedAt(data, first.id())
                && FictionCinematic.missingPedestals(this, next)
                    .size() == 15,
            "second victory restores stability and releases its own pedestals");
        vaults(next, 10);
        data.flag(next.id(), "claimed:antimeme-vault-0", true);
        victim.setSneaking(true);
        activateStarter("gtsr.causal_observer.started");
        check(!timeline.worldCompleted() && loadedEntityList.size() == 1, "retry at the second site");
        NBTTagCompound retry = new NBTTagCompound();
        timeline.writeToNBT(retry);
        encounter.respawn(new PlayerEvent.PlayerRespawnEvent(victim));
        check(
            retry.getCompoundTag("battle")
                .getString("battleId")
                .equals(
                    victim.getEntityData()
                        .getCompoundTag(Target.PERSISTED_NBT_TAG)
                        .getString("gtsr.fictionBattle")),
            "respawn during a rematch uses its new binding");
        encounter.logout(new PlayerEvent.PlayerLoggedOutEvent(victim));
        check(
            !retry.getCompoundTag("battle")
                .getString("battleId")
                .equals(
                    saved.getCompoundTag("battle")
                        .getString("battleId")),
            "each rematch gets a new player binding");
        encounter.victory(new EchoDeathEvent(body, DamageSource.generic));
        check(timeline.fighting(), "even the previous death at this site cannot finish a new battle");
        finish((EntityOldEcho) loadedEntityList.get(0));
        vaults(next, 9);
        starter = home;
        victim.setPosition(2, 40, 0);
        check(timeline.blue() && data.flag(first.id(), "courtInvitation"), "old site still accepts its fragment");
    }

    private void archive(RemasterSite site, Map<String, RemasterBlock> registry, Runnable beforeLast) {
        victim.inventoryContainer = new ContainerPlayer(victim.inventory, false, victim);
        String key = "gtsr:fiction_witness_pedestal";
        RemasterBlock previous = registry.put(key, new FictionPedestalBlock(false));
        TileRemasterNode core = starter;
        int verified = 0;
        try {
            for (JsonObject node : RemasterRuntime.nodes(site)) {
                String id = node.get("id")
                    .getAsString();
                if (!id.startsWith("witness-")) continue;
                String relic = node.get("relicId")
                    .getAsString();
                check(relic.equals(FictionCinematic.REQUIRED[Integer.parseInt(id.substring(8))]), id);
                if (beforeLast != null && verified == 14) {
                    starter = core;
                    victim.inventory.mainInventory[0] = null;
                    victim.setPosition(core.xCoord + 2, 40, 0);
                    beforeLast.run();
                }
                starter = new TileRemasterNode();
                starter.initialize(site.id(), id, "memory");
                int x = starter.xCoord = site.x + node.get("x")
                    .getAsInt();
                int y = starter.yCoord = site.y + node.get("y")
                    .getAsInt();
                int z = starter.zCoord = site.z + node.get("z")
                    .getAsInt();
                starter.setWorldObj(this);
                victim.setPosition(x + 1, y, z);
                Item priorItem = LoreRegistry.RELICS.put(relic, Items.book);
                try {
                    victim.inventory.mainInventory[0] = new ItemStack(Items.book, 2);
                    victim.feedback = "";
                    String receipt = "gtsr.fiction.pedestal_deposited";
                    if (NavigatorNetwork.RELIC_ID.equals(relic)) receipt += " gtsr.navigator.reissue";
                    check(
                        RemasterRuntime.activateNode(this, x, y, z, victim) && receipt.equals(victim.feedback),
                        "first deposit " + id + " got " + victim.feedback);
                    victim.feedback = "";
                    check(
                        RemasterRuntime.activateNode(this, x, y, z, victim)
                            && victim.feedback.equals("gtsr.fiction.pedestal_filled"),
                        "reread " + id);
                    check(victim.getHeldItem().stackSize == 1, "consume exactly one " + id);
                    verified++;
                    check(
                        FictionCinematic.missingPedestals(this, site)
                            .size() == 15 - verified,
                        "progress " + id);
                } finally {
                    if (priorItem == null) LoreRegistry.RELICS.remove(relic);
                    else LoreRegistry.RELICS.put(relic, priorItem);
                }
            }
            check(verified == 15, "fifteen active pedestals");
        } finally {
            if (previous == null) registry.remove(key);
            else registry.put(key, previous);
            starter = core;
            victim.inventory.mainInventory[0] = null;
            victim.setPosition(core.xCoord + 2, 40, 0);
        }
    }

    private void activateStarter(String message) {
        victim.feedback = "";
        check(
            RemasterRuntime.activateNode(this, starter.xCoord, 40, 0, victim) && victim.feedback.equals(message),
            "starter " + message + " got " + victim.feedback);
    }

    private EntityOldEcho spawn(EchoKind kind, String site, double x) {
        EntityOldEcho owner = new EntityOldEcho(this);
        owner.initializeEcho(kind, site, x, 40, 0, false);
        spawnEntityInWorld(owner);
        owner.setAttackTarget(victim);
        return owner;
    }

    private void cast(EchoKind kind, int skill, int mode) {
        EntityOldEcho owner = spawn(kind, "site", -.5);
        AuthoredEchoAbilities abilities = new AuthoredEchoAbilities(owner);
        double distance = kind == EchoKind.DI07 ? 4 : abilities.range(skill) * .9;
        victim.setPosition(owner.posX + distance, 40, 0);
        owner.squad.tick(victim, 0);
        check(owner.getSkillId() == skill && owner.getSkillTicks() == 0, "skill selection " + kind);
        if (mode == 1) victim.setPosition(victim.posX, 40, 12);
        if (mode == 2) wall = true;
        if (mode == 3) victim.capabilities.isCreativeMode = true;
        int firstImpact = Integer.MAX_VALUE;
        for (JsonElement element : abilities.skill(skill)
            .getAsJsonArray("events")) {
            JsonObject e = element.getAsJsonObject();
            String type = e.get("type")
                .getAsString();
            if ("damage".equals(type) || "projectile".equals(type)) firstImpact = Math.min(
                firstImpact,
                e.get("at")
                    .getAsInt());
        }
        int cooldown = 0;
        for (int tick = 1; tick <= abilities.duration(skill) + 32; tick++) {
            if (tick <= abilities.duration(skill)) cooldown = owner.squad.tick(victim, cooldown);
            for (Entity e : loadedEntityList) if (!e.isDead && e instanceof EchoCombatProjectile) e.onUpdate();
            if (tick < firstImpact) check(victim.damage == 0, "no early damage " + kind);
        }
        check(owner.getSkillId() == 0 && cooldown == abilities.cooldown(skill), "recovery " + kind);
        check((victim.damage > 0) == (mode == 0), "hit or evade " + kind + "/" + skill + "/" + mode);
        if (mode != 0) check(victim.effects == 0 && !victim.velocityChanged, "no stray crowd control " + kind);
        if (mode == 0 && kind == EchoKind.DI07) {
            check(owner.summonsRemaining() == 5 && loadedEntityList.size() == 4, "three new brood members");
            check(
                victim.explosionDamage == 8 && victim.fireDamage == 1 && victim.magicDamage == 7 && victim.damage == 16,
                "summoning does not displace the opening blast");
        }
        if (mode == 0 && kind == EchoKind.DI11) check(
            skill == 1 ? victim.damage == 10 && victim.magicDamage == 0 && victim.fireDamage == 0
                : victim.damage == 18 && victim.magicDamage == 17 && victim.fireDamage == 1,
            "physical lash or two magic discharges with a fiery finish");
        if (mode == 0 && kind == EchoKind.DR12) check(
            victim.damage == 5 && victim.magicDamage == 5 && victim.fireDamage == 0 && victim.effects == 1,
            "standing inside the ring takes the first hit and ignition only");
        if (mode == 0 && kind == EchoKind.DR14) check(loadedEntityList.size() == 4, "three physical bolts");
    }

    private void spiral() {
        EntityOldEcho tower = spawn(EchoKind.DI02, "site", 0);
        tower.squad.tick(victim, 0);
        check(tower.rotationYaw == -90, "body faces the first warned sector");
        for (int i = 1; i <= 47; i++) {
            if (i == 23) victim.setPosition(0, 40, 3);
            if (i == 35) victim.setPosition(-3, 40, 0);
            tower.squad.tick(victim, 0);
            if (i == 22) check(tower.rotationYaw == -90 && victim.damage == 9, "first sector");
            if (i == 34) check(tower.rotationYaw == 0 && victim.damage == 17, "quarter turn");
        }
        check(
            tower.rotationYaw == 90 && victim.damage == 26 && victim.fireDamage == 1,
            "third sector and positive spin");
    }

    private void arrow(EntityOldEcho guard) {
        guard.hurtResistantTime = 0;
        check(
            guard.attackEntityFrom(DamageSource.causeArrowDamage(new EntityArrow(this), victim), 10),
            "accepted physical arrow");
    }

    private void mirror(boolean evade) {
        EntityOldEcho guard = spawn(EchoKind.DI10, "site", 0);
        guard.squad.tick(victim, 0);
        victim.setPosition(8, 40, 0);
        arrow(guard);
        check(guard.mirrorAge() == 0 && guard.mirrorGuarding(), "catch at first front shot");
        if (evade) victim.setPosition(8, 40, 3);
        for (int tick = 1; tick <= 12; tick++) {
            guard.squad.tick(victim, 0);
            if (tick == 4 || tick == 10) arrow(guard);
            check(guard.mirrorAge() == tick, "additional arrows cannot restart the lock");
            check(loadedEntityList.size() == (tick < 8 ? 1 : 2), "single physical counter after eight ticks");
        }
        Entity bolt = loadedEntityList.get(1);
        for (int i = 0; i < 16 && !bolt.isDead; i++) bolt.onUpdate();
        check(victim.damage == (evade ? 0 : 5), "mirror returns to the fixed mark");
    }

    private void mirrorBreak() {
        EntityOldEcho guard = spawn(EchoKind.DI10, "site", 0);
        guard.squad.tick(victim, 0);
        victim.setPosition(7, 40, 0);
        arrow(guard);
        victim.setPosition(-7, 40, 0);
        arrow(guard);
        check(guard.mirrorBroken() && guard.getSkillId() == 0 && guard.mirrorAge() < 0, "rear hit drops the lock");
        for (int i = 0; i < 12; i++, guard.ticksExisted++)
            check(guard.staggerAge() == i, "stagger follows the interruption once");
        check(guard.staggerAge() < 0, "recovery does not pin the pose");
        for (int i = 0; i < 10; i++) guard.squad.tick(victim, 10);
        check(loadedEntityList.size() == 1, "no delayed return on break");
        victim.setPosition(2, 40, 0);
        guard.squad.tick(victim, 0);
        check(!guard.mirrorBroken() && guard.mirrorGuarding(), "new brace");
        guard.hurtResistantTime = 0;
        guard.attackEntityFrom(DamageSource.causePlayerDamage(victim), 5);
        check(guard.mirrorBroken() && !guard.mirrorGuarding(), "melee cracks a front brace");
    }

    private void mirrorExclusions() {
        EntityOldEcho guard = spawn(EchoKind.DI10, "site", 0);
        guard.squad.tick(victim, 0);
        arrow(guard);
        victim.setPosition(20, 40, 0);
        arrow(guard);
        victim.setPosition(5, 40, 8);
        arrow(guard);
        victim.setPosition(8, 40, 0);
        guard.hurtResistantTime = 0;
        guard.attackEntityFrom(
            DamageSource.causeArrowDamage(new EntityArrow(this), victim)
                .setExplosion(),
            10);
        guard.hurtResistantTime = 0;
        guard.attackEntityFrom(
            DamageSource.causePlayerDamage(victim)
                .setProjectile(),
            10);
        check(guard.mirrorGuarding() && guard.mirrorAge() < 0, "near, far, oblique, explosive and ray excluded");
        for (int i = 1; i <= 12; i++) guard.squad.tick(victim, 0);
        arrow(guard);
        check(guard.mirrorGuarding() && guard.mirrorAge() < 0, "full warning must precede the first blow");
    }

    private void lastStand(EchoKind kind) {
        EntityOldEcho owner = spawn(kind, "site", 0);
        victim.setPosition(3, 40, 0);
        owner.squad.tick(victim, 0);
        float healthy = owner.getMaxHealth() * .25F + 1;
        owner.setHealth(healthy);
        owner.attackEntityFrom(DamageSource.generic, 1);
        check(owner.getSkillId() == 0 && owner.eliteInterrupted(), "first wound interrupts " + kind);
        owner.setHealth(healthy);
        NBTTagCompound n = new NBTTagCompound();
        owner.writeEntityToNBT(n);
        check(n.getBoolean("echoWounded"), "wound persists after a heal");
        loadedEntityList.remove(owner);
        EntityOldEcho restored = new EntityOldEcho(this);
        restored.readEntityFromNBT(n);
        spawnEntityInWorld(restored);
        restored.setAttackTarget(victim);
        restored.squad.tick(victim, 0);
        restored.hurtResistantTime = 0;
        restored.attackEntityFrom(DamageSource.generic, 1);
        check(restored.getSkillId() == 1 && !restored.eliteInterrupted(), "no repeated wound after load " + kind);
    }

    private void closeCounter(EchoKind kind, boolean late) {
        EntityOldEcho elite = spawn(kind, "site", 0);
        elite.squad.tick(victim, 0);
        int contact = kind == EchoKind.DI07 ? 24 : 34;
        for (int i = 1; i < contact; i++) elite.squad.tick(victim, 0);
        if (late) elite.squad.tick(victim, 0);
        elite.attackEntityFrom(DamageSource.causePlayerDamage(victim), 5);
        check(elite.eliteInterrupted() != late && (elite.getSkillId() == 1) == late, "commit boundary " + kind);
        if (kind == EchoKind.DI07) check(loadedEntityList.size() == (late ? 4 : 1), "released brood remains");
    }

    private void lineEnd(boolean dodge) {
        EntityOldEcho jelly = spawn(EchoKind.DR14, "site", 0);
        victim.setPosition(dodge ? 8 : 4, 40, 0);
        EchoCombatProjectile.fire(jelly, 0, 41.75, 0, 4, 41.75, 0, .68, 4, 1.3, 0, 1);
        Entity bolt = loadedEntityList.get(1);
        for (int i = 0; i < 16 && !bolt.isDead; i++) bolt.onUpdate();
        check(victim.damage == (dodge ? 0 : 4), "upper body contact inside the segment only");
        if (dodge) check(bolt.isDead && Math.abs(bolt.posX - 4) < 1e-6, "expire exactly at the line end");
    }

    private void levels() throws Exception {
        EntityOldEcho medic = spawn(EchoKind.DR11, "site", 0);
        EntityOldEcho guard = spawn(EchoKind.DR09, "site", 3);
        guard.setPosition(3, 44, 0);
        guard.setHealth(10);
        for (int tick = 0; tick <= 24; tick++) medic.squad.tick(victim, 0);
        check(guard.getHealth() == 10 && victim.damage == 4, "no healing between galleries");
        check(invoke(guard, "acquire", new Class<?>[0]) == null, "ignore a visible lower floor");
        loadedEntityList.clear();
        pit = true;
        EntityOldEcho carrier = spawn(EchoKind.DI07, "site", 0);
        for (int tick = 0; tick <= 24; tick++) carrier.squad.tick(victim, 0);
        check(carrier.summonsRemaining() == 6 && loadedEntityList.size() == 3, "pit skips one spawn without spending");
    }

    private void blockedLeap() {
        EntityOldEcho hunter = spawn(EchoKind.DI04, "site", -3.5);
        victim.setPosition(.3, 40, 0);
        hunter.squad.tick(victim, 0);
        parapet = true;
        for (int i = 1; i <= 45; i++) hunter.squad.tick(victim, 0);
        check(hunter.posX < 0 && victim.damage == 0, "parapet blocks the leap under a clear eye ray");
    }

    private void blockedReturn(EchoKind kind) throws Exception {
        EntityOldEcho owner = spawn(kind, "site", 0);
        owner.setPosition(-4, 40, 0);
        owner.setAttackTarget(null);
        owner.onGround = true;
        for (int i = 1; i <= 80 && owner.getAttackTarget() == null; i++) {
            owner.ticksExisted = i;
            invoke(owner, "returnHome", new Class<?>[0]);
        }
        check(
            owner.getAttackTarget() == victim && owner.posX == -4 && owner.getSkillId() == 0,
            "local target breaks a blocked return without a teleport or free hit " + kind);
    }

    private void peaceful() throws Exception {
        EntityOldEcho patrol = new EntityOldEcho(this);
        patrol.initializeEcho(EchoKind.DR12, "", 0, 40, 0, true);
        patrol.setAttackTarget(victim);
        patrol.squad.tick(victim, 0);
        check(patrol.getSkillId() == 1, "patrol warning");
        playerEntities.clear();
        set(World.class, this, "provider", allocate(WorldProviderProsperityRuins.class));
        provider.worldObj = this;
        difficultySetting = net.minecraft.world.EnumDifficulty.PEACEFUL;
        check(
            EchoWorldEvents.retirePatrol(patrol) && patrol.isDead && patrol.getAttackTarget() == null,
            "peaceful retires an armed patrol before contact");
    }

    private void legacyHealth() {
        for (EchoKind slot : EchoKind.values()) {
            if (!slot.isMinor()) continue;
            EchoKind kind = slot.canonical();
            EntityOldEcho echo = spawn(slot, "site", 0);
            check(echo.getKind() == kind && echo.getHealth() == kind.maxHealth, "initial health " + slot);
            echo.getEntityAttribute(SharedMonsterAttributes.maxHealth)
                .setBaseValue(40);
            for (float fraction : new float[] { 0, .375F, 1 }) {
                echo.setHealth(40 * fraction);
                NBTTagCompound n = new NBTTagCompound();
                echo.writeEntityToNBT(n);
                n.setString("echoKind", slot.code);
                for (int i = 0; i < 2; i++) {
                    EntityOldEcho restored = new EntityOldEcho(this);
                    restored.readEntityFromNBT(n);
                    check(
                        restored.getKind() == kind && restored.getHealth() == kind.maxHealth * fraction,
                        "migrate injury once " + slot);
                    restored.writeEntityToNBT(n);
                }
            }
        }
        for (int maximum : new int[] { 40, 200 }) {
            EntityResidualOathguard guard = new EntityResidualOathguard(this);
            guard.initialize("", 0, 0, 40, 0);
            check(guard.getHealth() == 300, "new oathguard starts at full strength");
            guard.getEntityAttribute(SharedMonsterAttributes.maxHealth)
                .setBaseValue(maximum);
            guard.setHealth(maximum / 2F);
            NBTTagCompound n = new NBTTagCompound();
            guard.writeEntityToNBT(n);
            if (maximum == 40) n.removeTag("healthSchema");
            else n.setInteger("healthSchema", 2);
            for (int i = 0; i < 2; i++) {
                guard = new EntityResidualOathguard(this);
                guard.readEntityFromNBT(n);
                check(guard.getMaxHealth() == 300 && guard.getHealth() == 150, "guard migration");
                guard.writeEntityToNBT(n);
            }
        }
        for (boolean elite : new boolean[] { false, true }) {
            EntityResidualOathguard guard = new EntityResidualOathguard(this);
            guard.initialize("", -1, 0, 40, 0);
            guard.configureKingSummon(java.util.UUID.randomUUID(), !elite, elite);
            NBTTagCompound n = new NBTTagCompound();
            guard.writeEntityToNBT(n);
            EntityResidualOathguard restored = new EntityResidualOathguard(this);
            restored.readEntityFromNBT(n);
            check(
                restored.getHealth() == (elite ? 312 : 308) && restored.isKingSummonDormant() != elite,
                "king guard keeps its boost and activation state");
        }
    }

    private void cages() throws Exception {
        set(World.class, this, "perWorldStorage", new MapStorage(null));
        String id = "echo:r7:42:site:1:0:spawn:cage";
        for (EchoKind kind : new EchoKind[] { EchoKind.DR04, EchoKind.DR14, EchoKind.DR15, EchoKind.DR18 }) {
            loadedEntityList.clear();
            EntityOldEcho echo = RemasterSpawn.spawn(this, kind, id, 0, 40, 0, -1, false);
            check(echo != null && echo.getHealth() == kind.maxHealth, "physical cage admission " + kind);
            echo.setNodeIndex(1234);
            echo.getEntityData()
                .setInteger("gtsr.spawnerTier", 3);
            echo.addPotionEffect(new PotionEffect(Potion.damageBoost.id, 24000, 2));
            echo.addPotionEffect(new PotionEffect(Potion.field_76434_w.id, 24000, 2));
            echo.setHealth(echo.getMaxHealth() / 2);
            NBTTagCompound n = new NBTTagCompound();
            echo.writeToNBT(n);
            EntityOldEcho restored = new EntityOldEcho(this);
            restored.readFromNBT(n);
            check(
                restored.getEncounterId()
                    .equals(id) && restored.getPlatformId() == 1234
                    && restored.getEntityData()
                        .getInteger("gtsr.spawnerTier") == 3
                    && restored.getHealth() == echo.getHealth()
                    && restored.getMaxHealth() == echo.getMaxHealth(),
                "cage identity and boosts survive reload " + kind);
            loadedEntityList.clear();
            loadedEntityList.add(restored);
            restored.setAttackTarget(victim);
            victim.damage = victim.fireDamage = victim.magicDamage = victim.explosionDamage = 0;
            victim.setPosition(kind == EchoKind.DR04 ? 1.5 : kind == EchoKind.DR14 ? 12 : 3, 40, 0);
            for (int i = 0; i < 65; i++) {
                if (i == 0 || restored.getSkillId() != 0) restored.squad.tick(victim, 0);
                for (Entity e : loadedEntityList) if (!e.isDead && e instanceof EchoCombatProjectile) e.onUpdate();
            }
            check(
                Math.abs(victim.damage - victim.fireDamage - (kind == EchoKind.DR18 ? 6.5 : 5.2)) < .01
                    && victim.fireDamage == (kind == EchoKind.DR18 ? 1 : 0),
                "strength " + kind + " received " + victim.damage);
        }
    }

    private void broodShield() throws Exception {
        EntityOldEcho hive = spawn(EchoKind.DC08, "hive", -10);
        for (WeaponKind weapon : new WeaponKind[] { WeaponKind.LM12, WeaponKind.T20 }) {
            EntityOldEcho child = spawn(EchoKind.DR09, "", 0);
            child.markSummoned(hive, 1200);
            NBTTagCompound n = new NBTTagCompound();
            child.writeEntityToNBT(n);
            n.setInteger("echoSummonBudget", 8);
            loadedEntityList.remove(child);
            child = new EntityOldEcho(this);
            child.readEntityFromNBT(n);
            loadedEntityList.add(child);
            check(child.summonsRemaining() == 0 && (Boolean) invoke(child, "ownerPresent", new Class<?>[0]), "brood");
            child.setAttackTarget(victim);
            child.squad.tick(victim, 0);
            check(child.squad.blocks(victim), "summoned shield faces the shot");
            EntityWeaponProjectile shot = new EntityWeaponProjectile(this, victim, weapon, weapon.damage, 25, 0);
            float before = child.getHealth();
            EntityWeaponProjectile.applyDamage(child, weapon.damage, 25, 0, shot, victim);
            float shield = weapon == WeaponKind.T20 ? 1F : .55F;
            check(
                child.getHealth() == before - weapon.damage * 2 * shield,
                "brood shield only stops bullets " + weapon);
            loadedEntityList.remove(child);
        }
    }

    private void sniper(boolean evade) {
        EntityOldEcho echo = spawn(EchoKind.DI08, "site", 0);
        victim.setPosition(12, 40, 0);
        echo.squad.tick(victim, 0);
        victim.setPosition(12, 40, 3);
        for (int i = 1; i <= 52; i++) {
            echo.squad.tick(victim, 0);
            if (evade && i == 35) victim.setPosition(12, 40, 0);
            if (i < 52) check(victim.damage == 0, "first line stays on original position");
        }
        check(victim.damage == (evade ? 0 : 7), "second line locks once at warning");
    }

    private void lob() {
        EntityOldEcho echo = spawn(EchoKind.DR03, "site", 0);
        victim.setPosition(15, 40, 0);
        echo.squad.tick(victim, 0);
        victim.setPosition(15, 40, 8);
        for (int tick = 1; tick <= 65; tick++) {
            if (tick <= 40) echo.squad.tick(victim, 0);
            // Stand in both bursts without intercepting either projectile before it lands.
            if (tick == 33) victim.setPosition(15, 40, Math.copySign(1.95, loadedEntityList.get(2).motionZ));
            for (Entity e : loadedEntityList) if (!e.isDead && e instanceof EchoCombatProjectile) e.onUpdate();
            if (tick == 46) check(
                victim.magicDamage == 2 && victim.explosionDamage == 4
                    && victim.damage == 6
                    && victim.bypassDamage == 2,
                "first crystal splits its six points without fire");
        }
        check(loadedEntityList.size() == 3, "two actual lob projectiles");
        check(
            victim.magicDamage == 3 && victim.explosionDamage == 7 && victim.fireDamage == 1 && victim.damage == 11,
            "second crystal splits four and adds one fire");
        for (int i = 1; i <= 2; i++) {
            EchoCombatProjectile bolt = (EchoCombatProjectile) loadedEntityList.get(i);
            check(
                bolt.hasExploded() && Math.abs(bolt.posX - 15) < .6
                    && Math.abs(Math.abs(bolt.posZ) - (i == 1 ? 0 : 3.25)) < .3,
                "bomb lands on its own warning " + i);
        }
    }

    private void reload() {
        EntityOldEcho archer = spawn(EchoKind.DI08, "site", 0);
        archer.squad.tick(victim, 0);
        for (int i = 0; i < 32; i++) archer.squad.tick(victim, 0);
        NBTTagCompound saved = new NBTTagCompound();
        archer.writeEntityToNBT(saved);
        check(saved.getInteger("echoSkillTicks") == 32, "saved just before impact");
        EntityOldEcho restored = new EntityOldEcho(this);
        restored.readEntityFromNBT(saved);
        check(restored.getSkillId() == 0 && restored.getSkillTicks() == 0, "no silent cast on reload");
        restored.writeEntityToNBT(saved);
        check(saved.getInteger("echoCooldown") >= 40, "grace before a fresh warning");
    }

    private void reflected() {
        EntityOldEcho weaver = spawn(EchoKind.DI05, "site", 0);
        victim.reflect = true;
        weaver.squad.tick(victim, 0);
        for (int i = 1; i <= 24; i++) weaver.squad.tick(victim, 0);
        check(weaver.isDead && victim.damage == 6, "reactive damage can cancel a cast inside its own hit loop");
    }

    private void brood() throws Exception {
        EntityOldEcho carrier = spawn(EchoKind.DI07, "site", 0);
        carrier.squad.tick(victim, 0);
        for (int i = 1; i <= 24; i++) carrier.squad.tick(victim, 0);
        EntityOldEcho child = (EntityOldEcho) loadedEntityList.get(1);
        check(
            child.isSummonedBy(carrier) && child.summonsRemaining() == 0 && child.getAttackTarget() == victim,
            "brood inherits target but cannot summon");
        check((Boolean) invoke(child, "ownerPresent", new Class<?>[0]), "live summoner");
        loadedEntityList.remove(carrier);
        check(!(Boolean) invoke(child, "ownerPresent", new Class<?>[0]), "unloaded summoner");
    }

    private void broodHealing() {
        EntityOldEcho hive = spawn(EchoKind.DC08, "site", 0);
        EntityOldEcho medic = spawn(EchoKind.DR11, "", 1);
        EntityOldEcho ally = spawn(EchoKind.DR14, "", 2);
        EntityOldEcho outsider = spawn(EchoKind.DR18, "", 3);
        medic.markSummoned(hive, 300);
        ally.markSummoned(hive, 300);
        outsider.markSummoned(spawn(EchoKind.DC08, "other", 4), 300);
        hive.setHealth(hive.getMaxHealth() * .8F);
        ally.setHealth(15);
        outsider.setHealth(1);
        for (int tick = 0; tick <= 24; tick++) medic.squad.tick(victim, 0);
        check(
            ally.getHealth() > 15 && ally.getHealth() <= 15 + ally.getMaxHealth() * .18F,
            "mender can tend a sibling");
        check(hive.getHealth() == hive.getMaxHealth() * .8F && outsider.getHealth() == 1, "no boss or foreign heal");
    }

    private void healing() {
        EntityOldEcho medic = spawn(EchoKind.DR11, "site:spawn:1", 0);
        EntityOldEcho guard = spawn(EchoKind.DR09, "site:spawn:2", 3);
        EntityOldEcho outsider = spawn(EchoKind.DR09, "other", 2);
        guard.setHealth(20);
        outsider.setHealth(1);
        medic.squad.tick(victim, 0);
        check(medic.attackEntityFrom(DamageSource.generic, 1) && medic.getSkillId() == 0, "damage interrupts chant");
        medic.squad.tick(victim, 0);
        for (int i = 1; i <= 42; i++) {
            medic.squad.tick(victim, 0);
            if (i < 24) check(guard.getHealth() == 20, "no heal before chant");
        }
        check(guard.getHealth() > 20 && guard.getHealth() <= 32 && outsider.getHealth() == 1, "site and heal cap");
        check(victim.damage == 0, "a chant cannot simultaneously harm the player");
        medic.squad.tick(victim, 0);
        check(!medic.squad.interruptHeal(), "patient has a cooldown");
    }

    private void formation() {
        EntityOldEcho first = spawn(EchoKind.DR09, "site:spawn:1", 0);
        EntityOldEcho second = spawn(EchoKind.DR09, "site:spawn:2", 0);
        EntityOldEcho third = spawn(EchoKind.DR09, "other", 0);
        first.squad.tick(victim, 0);
        second.squad.tick(victim, 0);
        third.squad.tick(victim, 0);
        check(first.getSkillId() == 1 && second.getSkillId() == 0 && third.getSkillId() == 1, "stagger allies only");
        for (int tick = 1; tick <= 11; tick++) first.squad.tick(victim, 0);
        second.squad.tick(victim, 0);
        check(second.getSkillId() == 1, "second guard may follow up");
    }

    private void overlap() {
        for (int i = 0; i < 4; i++) {
            EntityOldEcho guard = spawn(EchoKind.DR09, "site" + i, 0);
            guard.squad.tick(victim, 0);
            check(guard.getSkillId() == (i < 3 ? 1 : 0), "at most three simultaneous attack sequences");
        }
    }

    private void parry() {
        EntityOldEcho guard = spawn(EchoKind.DR09, "site", 0);
        guard.squad.tick(victim, 0);
        for (int side : new int[] { 1, -1, 1 }) {
            victim.setPosition(side * 2, 40, 0);
            guard.hurtResistantTime = 0;
            float before = guard.getHealth();
            guard.attackEntityFrom(
                DamageSource.causePlayerDamage(victim)
                    .setProjectile(),
                20);
            check(
                before - guard.getHealth() == (side > 0 && guard.getSkillTicks() == 0 ? 11 : 20),
                "front of braced shield only");
            if (side < 0) for (int i = 1; i <= 15; i++) guard.squad.tick(victim, 0);
        }
    }

    private void rally() {
        EntityOldEcho leader = spawn(EchoKind.DR15, "site", 0);
        EntityOldEcho[] allies = new EntityOldEcho[4];
        for (int i = 0; i < allies.length; i++) {
            allies[i] = spawn(EchoKind.DR01, i == 0 ? "other" : "site:spawn:" + i, 3 + i);
            allies[i].setAttackTarget(null);
        }
        leader.squad.rally(victim);
        int called = 0;
        for (EntityOldEcho ally : allies) if (ally.getAttackTarget() == victim) called++;
        check(called == 2 && allies[0].getAttackTarget() == null, "one call alerts at most two allies");
    }

    private void positioning() {
        EntityOldEcho support = spawn(EchoKind.DR11, "site", 2);
        support.setPosition(2, 40, 5);
        move(spawn(EchoKind.DR09, "site", 0));
        check(pathX == 2 && pathZ > 0 && pathZ < 5, "guard screens healer");
        move(spawn(EchoKind.DI08, "site", 0));
        check(pathX < -8, "sniper keeps distance");
        move(spawn(EchoKind.DR01, "site", -5));
        check(pathX == 2 && Math.abs(pathZ) >= 2, "stalker enters from a side");
    }

    private void move(EntityOldEcho echo) {
        pathX = pathZ = 0;
        echo.onGround = true;
        echo.ticksExisted = 10 - echo.getEntityId() % 10;
        echo.squad.tick(victim, 10);
    }

    private void oathguard(boolean covered, boolean thrust) throws Exception {
        EntityResidualOathguard guard = new EntityResidualOathguard(this);
        guard.setOrdinal(thrust ? 1 : 0);
        guard.initialize("lake", 1, -.5, 40, 0);
        guard.activateKingSummon(victim);
        Class<?>[] signature = { net.minecraft.entity.player.EntityPlayer.class };
        invoke(guard, "engage", signature, victim);
        check(guard.getVisualPhaseTicks() == 0 && victim.damage == 0, "oathguard announces before damage");
        wall = covered;
        for (int tick = 1; tick <= EntityResidualOathguard.RECOVERED; tick++) {
            invoke(guard, "engage", signature, victim);
            if (tick < EntityResidualOathguard.WINDUP) check(victim.damage == 0, "oathguard windup");
        }
        check(victim.damage == (covered ? 0 : thrust ? 9 : 7), "oathguard strike respects cover");
        check(
            victim.magicDamage == (thrust && !covered ? 9 : 0) && victim.bypassDamage == 0,
            "only the thrust deals magic damage, and both respect armour");
        check(victim.velocityChanged == (!thrust && !covered), "only the slash pushes its target");
    }

    private void guard() {
        EntityOldEcho mirror = spawn(EchoKind.DI10, "site", 0);
        mirror.squad.tick(victim, 0);
        check(mirror.squad.blocks(victim), "mirror faces attacker");
        victim.setPosition(-2, 40, 0);
        check(!mirror.squad.blocks(victim), "walking behind the guard bypasses the shield");
        victim.setPosition(2, 40, 0);
        for (int i = 1; i <= 20; i++) mirror.squad.tick(victim, 0);
        check(!mirror.squad.blocks(victim), "mirror vulnerable after strike");
    }

    private void loseSight() throws Exception {
        EntityOldEcho root = spawn(EchoKind.DR17, "site", -.5);
        victim.setPosition(10, 40, 0);
        check(invoke(root, "acquire", new Class<?>[0]) == null, "root ignores players outside its reach");
        victim.setPosition(2, 40, 0);
        check(invoke(root, "acquire", new Class<?>[0]) == victim, "root can acquire nearby players");
        wall = true;
        int cooldown = 0;
        for (root.ticksExisted = 1; root.ticksExisted <= 70 && root.getAttackTarget() != null; root.ticksExisted++) {
            cooldown = root.squad.tick(victim, Math.max(0, cooldown - 1));
        }
        check(root.getAttackTarget() == null && root.getSkillId() == 0, "lose hidden target");
    }

    private void unloaded() {
        EntityOldEcho hunter = spawn(EchoKind.DI04, "site", 0);
        victim.setPosition(6, 40, 0);
        hunter.squad.tick(victim, 0);
        loaded = false;
        for (int i = 1; i <= 44; i++) hunter.squad.tick(victim, 0);
        check(hunter.posX == 0 && victim.damage == 0, "blocked jump cannot damage its landing site");
    }

    @Override
    public PathEntity getEntityPathToXYZ(Entity e, int x, int y, int z, float range, boolean openDoors,
        boolean breakDoors, boolean avoidWater, boolean swim) {
        pathX = x;
        pathZ = z;
        return null;
    }

    @Override
    public PathEntity getPathEntityToEntity(Entity e, Entity target, float range, boolean openDoors, boolean breakDoors,
        boolean avoidWater, boolean swim) {
        return null;
    }

    @Override
    public Entity getEntityByID(int id) {
        for (Entity e : loadedEntityList) if (e.getEntityId() == id) return e;
        return null;
    }

    @Override
    public void setEntityState(Entity e, byte state) {}

    @Override
    public boolean spawnEntityInWorld(Entity e) {
        return !rejectSpawn && loadedEntityList.add(e);
    }

    @Override
    public <T> List<T> getEntitiesWithinAABB(Class<T> type, AxisAlignedBB box) {
        List<T> list = new ArrayList<>();
        for (Entity e : loadedEntityList)
            if (type.isInstance(e) && e.boundingBox.intersectsWith(box)) list.add(type.cast(e));
        return list;
    }

    @Override
    public int getBlockMetadata(int x, int y, int z) {
        return 0;
    }

    @Override
    public void markTileEntityChunkModified(int x, int y, int z, TileEntity tile) {}

    @Override
    public void markBlockForUpdate(int x, int y, int z) {}

    @Override
    public boolean func_147451_t(int x, int y, int z) {
        return false;
    }

    @SuppressWarnings("unchecked")
    private void branchBees() throws Exception {
        set(World.class, this, "provider", allocate(WorldProviderProsperityRuins.class));
        provider.worldObj = this;
        set(World.class, this, "perWorldStorage", new MapStorage(null));
        ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(this);
        String id = ForgottenLakeEncounterStructure.encounterId(this, 0, 0);
        data.registerLayout(id, 3);
        data.registerBounds(id, 0, 0, 72, 188, 160);
        List<int[]> tips = IslandMegaTree.branchChestPositions(getSeed(), 0, 0, 72, 100);
        int x = tips.get(0)[0] + 2, y = tips.get(0)[1], z = tips.get(0)[2];
        Map<String, RemasterBlock> blocks = (Map<String, RemasterBlock>) get(RemasterBlocks.class, "REGISTRY");
        RemasterBlock block = (RemasterBlock) invoke(RemasterBlocks.class, null, "block70", new Class<?>[0]);
        RemasterBlock previous = blocks.put(block.id(), block);
        String name = "gtsr.OldEcho";
        EntityList.classToStringMapping.put(EntityOldEcho.class, name);
        EntityList.stringToClassMapping.put(name, EntityOldEcho.class);
        String beeId = EchoSpecies.entityName(EchoKind.DR18);
        EntityList.classToStringMapping.put(EchoSpecies.DR18.class, beeId);
        EntityList.stringToClassMapping.put(beeId, EchoSpecies.DR18.class);
        TileEntity.addMapping(TileRemasterNode.class, "gtsr.remasterNode7");
        try {
            Chunk chunk = new Chunk(this, x >> 4, z >> 4);
            TileEntityMobSpawner old = new TileEntityMobSpawner();
            cage = old;
            old.setWorldObj(this);
            old.xCoord = x;
            old.yCoord = y;
            old.zCoord = z;
            chunk.chunkTileEntityMap.put(new net.minecraft.world.ChunkPosition(x & 15, y, z & 15), old);
            BranchBeeSpawner.Upgrade upgrade = new BranchBeeSpawner.Upgrade();
            ChunkEvent.Load load = new ChunkEvent.Load(chunk);
            upgrade.onChunkLoad(load);
            check(cage == old, "player spawner stays vanilla");
            NBTTagCompound saved = new NBTTagCompound(), body = new NBTTagCompound();
            old.writeToNBT(saved);
            EntityOldEcho bee = new EntityOldEcho(this);
            bee.initializeEcho(EchoKind.DR18, "", x + .5, y + 1, z + .5, false);
            bee.writeToNBT(body);
            for (String key : new String[] { "Pos", "Motion", "Rotation", "UUIDMost", "UUIDLeast" })
                body.removeTag(key);
            saved.setString("EntityId", name);
            saved.setTag("SpawnData", body);
            saved.setShort("SpawnCount", (short) 2);
            saved.setShort("SpawnRange", (short) 6);
            saved.setShort("MinSpawnDelay", (short) 400);
            saved.setShort("Delay", (short) 3);
            old.readFromNBT(saved);
            upgrade.onChunkLoad(load);
            check(cage == old, "missing generation record preserves a matching spawner");
            for (int i = 0; i < 8; i++) {
                int[] tip = tips.get(i);
                data.createdNode(id, "beeSpawner82:" + i);
                check(data.ownsBeeCage(this, tip[0] + 2, tip[1], tip[2]), "recorded cage " + i);
                check(!data.ownsBeeCage(this, tip[0], tip[1], tip[2]), "adjacent chest " + i);
            }
            body.setString("echoKind", "dr-01");
            old.readFromNBT(saved);
            upgrade.onChunkLoad(load);
            check(cage == old, "player replacement on a generated slot stays intact");
            body.setString("echoKind", "dr-18");
            old.readFromNBT(saved);
            upgrade.onChunkLoad(load);
            check(cage instanceof TileRemasterNode && ((TileRemasterNode) cage).isBeeSpawner(), "branch cage upgrade");
            TileEntity upgraded = cage;
            upgrade.onChunkLoad(load);
            check(cage == upgraded, "no replay");
            cage.updateEntity();
            NBTTagCompound fresh = new NBTTagCompound();
            cage.writeToNBT(fresh);
            check(fresh.getShort("beeDelay") == 3, "paused timer outside activation radius");
            cage = TileEntity.createAndLoadEntity(fresh);
            cage.setWorldObj(this);
            victim.setPosition(x + 2, y, z);
            for (int i = 0; i < 3; i++) cage.updateEntity();
            check(loadedEntityList.isEmpty(), "remaining delay survives upgrade and reload");
            cage.updateEntity();
            check(loadedEntityList.size() == 2 && data.remaining(id) == 32, "two independent bees");
            for (Entity e : loadedEntityList) {
                check(e instanceof EchoSpecies.DR18, "upgraded cage spawns the capturable bee species");
                EntityOldEcho echo = (EntityOldEcho) e;
                check(
                    echo.getKind() == EchoKind.DR18 && echo.getEncounterId()
                        .isEmpty(),
                    "only unbound worker bees");
            }
            cage.writeToNBT(fresh);
            check(fresh.getShort("beeDelay") >= 400 && fresh.getShort("beeDelay") < 800, "native delay");
            for (int i = 0; i < 4000; i++) cage.updateEntity();
            check(loadedEntityList.size() == 6, "native nearby population limit");
            cage = null;
            ForgottenLakeEncounterData freshTree = new ForgottenLakeEncounterData();
            for (int i = 0; i < 50; i++) freshTree.createdNode(id, "wildBee82:" + i);
            for (int pass = 0; pass < 2; pass++) {
                invoke(
                    ForgottenLakeEncounterStructure.class,
                    null,
                    "initializeBees",
                    new Class<?>[] { World.class, ForgottenLakeEncounterData.class, String.class, int.class, int.class,
                        int.class, int.class, int.class, int.class, List.class },
                    this,
                    freshTree,
                    id,
                    0,
                    0,
                    72,
                    100,
                    x >> 4,
                    z >> 4,
                    tips);
                if (pass == 1) {
                    check(cage == null, "broken branch cages never regenerate");
                    break;
                }
                check(
                    cage instanceof TileRemasterNode && freshTree.created(id, BranchBeeSpawner.NODE + 0),
                    "new branch cage");
                cage.writeToNBT(fresh);
                check(fresh.getShort("beeDelay") == 20, "new cage initial delay");
                cage = null;
            }
        } finally {
            if (previous == null) blocks.remove(block.id());
            else blocks.put(block.id(), previous);
            EntityList.classToStringMapping.remove(EntityOldEcho.class);
            EntityList.stringToClassMapping.remove(name);
            EntityList.classToStringMapping.remove(EchoSpecies.DR18.class);
            EntityList.stringToClassMapping.remove(beeId);
        }
    }

    @Override
    public boolean setBlock(int x, int y, int z, Block block, int metadata, int flags) {
        if (block != RemasterBlocks.get(BranchBeeSpawner.BLOCK)) return super.setBlock(x, y, z, block, metadata, flags);
        cage = new TileRemasterNode();
        cage.setWorldObj(this);
        cage.xCoord = x;
        cage.yCoord = y;
        cage.zCoord = z;
        return true;
    }

    @Override
    public TileEntity getTileEntity(int x, int y, int z) {
        if (vault != null && x == vault.xCoord && y == vault.yCoord && z == vault.zCoord) return vault;
        if (cage != null && x == cage.xCoord && y == cage.yCoord && z == cage.zCoord) return cage;
        return starter != null && x == starter.xCoord && y == starter.yCoord && z == starter.zCoord ? starter : null;
    }

    @Override
    public Block getBlock(int x, int y, int z) {
        if (forbidMissingReads && missingNeighbor && (x >> 4) == -1)
            throw new AssertionError("sight ray read an unloaded column");
        if (factory != null) return factory.solid(x, y - 40, z) ? Blocks.stone : Blocks.air;
        if (vault != null && getTileEntity(x, y, z) == vault) return ForgottenLakeEncounterRegistry.sealedChest;
        if (cage != null && getTileEntity(x, y, z) == cage)
            return cage instanceof TileEntityMobSpawner ? Blocks.mob_spawner
                : RemasterBlocks.get(BranchBeeSpawner.BLOCK);
        if (getTileEntity(x, y, z) != null) return RemasterBlocks
            .get(starter.nodeId.startsWith("witness-") ? "gtsr:fiction_witness_pedestal" : "gtsr:fiction_starter");
        if (courtObstruction && x == -5 && y == 47 && z == 0) return Blocks.stone;
        if (eastBlocked && x == 5 && y == 46 && z == 0) return Blocks.stone;
        if (pit && x >= 3) return y < 37 ? Blocks.stone : Blocks.air;
        if (parapet && x == 0 && y == 40) return Blocks.stone;
        return y < 40 || wall && x == 0 ? Blocks.stone : Blocks.air;
    }

    @Override
    public boolean blockExists(int x, int y, int z) {
        return loaded;
    }

    @Override
    public int getActualHeight() {
        return 256;
    }

    @Override
    public boolean isAnyLiquid(AxisAlignedBB box) {
        return false;
    }

    @Override
    public List<Entity> getEntitiesWithinAABBExcludingEntity(Entity e, AxisAlignedBB box) {
        List<Entity> entities = getEntitiesWithinAABB(Entity.class, box);
        if (e != null) entities.remove(e);
        return entities;
    }

    private static final class Target extends EntityPlayerMP {

        private float damage, fireDamage, magicDamage, explosionDamage, bypassDamage;
        private boolean reflect, reflectToPhase;
        private String feedback;

        @Override
        public void addChatMessage(IChatComponent message) {
            String key = ((net.minecraft.util.ChatComponentTranslation) message).getKey();
            feedback = feedback == null || feedback.isEmpty() ? key : feedback + " " + key;
        }

        private int effects;

        private Target() {
            super(null, null, null, null);
        }

        private void init(EchoSquadArena arena) throws Exception {
            entityUniqueID = java.util.UUID.randomUUID();
            worldObj = arena;
            dataWatcher = new DataWatcher(this);
            dataWatcher.addObject(0, (byte) 0);
            dataWatcher.addObject(6, 100F);
            capabilities = new PlayerCapabilities();
            width = .6F;
            height = 1.8F;
            set(Entity.class, this, "boundingBox", AxisAlignedBB.getBoundingBox(0, 0, 0, 1, 1, 1));
            setPosition(2, 40, 0);
            arena.playerEntities.add(this);
        }

        @Override
        public boolean isEntityAlive() {
            return true;
        }

        @Override
        public boolean attackEntityFrom(DamageSource s, float value) {
            damage += value;
            if (s.isFireDamage()) fireDamage += value;
            if (s.isMagicDamage()) magicDamage += value;
            if (s.isExplosion()) explosionDamage += value;
            if (s.isUnblockable()) bypassDamage += value;
            if (reflectToPhase) ((EntityOldEcho) s.getEntity()).setHealth(0);
            if (reflect) s.getEntity()
                .setDead();
            return true;
        }

        @Override
        public void addPotionEffect(PotionEffect effect) {
            effects++;
        }

        @Override
        public void setFire(int ticks) {
            effects++;
        }
    }
}
