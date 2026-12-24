// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.util.UUID;

import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.item.Item;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSourceIndirect;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Production boss instances, native attribute NBT, Forge hurt hooks and encounter state machines. */
public final class EndgameCombatContracts {

    private static final String LAKE = "lake-fixture";
    private static final Class<?>[] NO_ARGS = new Class<?>[0];
    private final EchoSquadArena world;
    private final Challenger player;

    private EndgameCombatContracts() throws Exception {
        world = EchoSquadArena.create();
        set(World.class, world, "perWorldStorage", new MapStorage(null));
        world.getGameRules()
            .setOrCreateGameRule("doMobLoot", "false");
        world.playerEntities.clear();
        player = allocate(Challenger.class);
        player.init(world);
        world.playerEntities.add(player);
        world.loadedEntityList.add(player);
    }

    public static void verify() throws Exception {
        check(BossVitality.LAYER == 1000 && BossVitality.SHIFT_TICKS == 60, "endgame constants");
        for (int maximum : new int[] { 50000, 80000, 120000, 999000 }) {
            new EndgameCombatContracts().chunkReload(maximum);
            new EndgameCombatContracts().fight(maximum, false);
            new EndgameCombatContracts().fight(maximum, true);
        }
        new EndgameCombatContracts().participation();
        new EndgameCombatContracts().legacy();
        new EndgameCombatContracts().story();
        new EndgameCombatContracts().recovery();
        new EndgameCombatContracts().shield();
        new EndgameCombatContracts().bones();
        new EndgameCombatContracts().watcher();
        new EndgameCombatContracts().kingRiposte();
        SilentKingSkillContracts.verify();
        System.out.println("ENDGAME CONTRACT PASS");
    }

    private EntityEncounterBase boss(int maximum) throws Exception {
        EntityEncounterBase boss;
        if (maximum == 120000) {
            EntitySilentKing king = new EntitySilentKing(world);
            king.initialize(LAKE, -1, 0, 40, 0);
            NBTTagCompound saved = save(king);
            saved.setInteger("state", EntitySilentKing.ACTIVE);
            saved.setBoolean("initialGuards", true);
            king.readEntityFromNBT(saved);
            boss = king;
        } else {
            EntityOldEcho echo = new EntityOldEcho(world);
            EchoKind kind = maximum == 50000 ? EchoKind.DC02 : maximum == 80000 ? EchoKind.DC08 : EchoKind.DO02;
            echo.initializeEcho(
                kind,
                kind == EchoKind.DO02 ? MimeticCombat.PREFIX + "arena" : "arena",
                0,
                40,
                0,
                false);
            if (kind == EchoKind.DO02) {
                check(!echo.attackEntityFrom(melee(), 100), "challenge birth lock");
                echo.getDataWatcher()
                    .updateObject(28, EntityOldEcho.DEMONSTRATION_BIRTH_TICKS);
            }
            boss = echo;
        }
        check(BossCombatEffects.isBoss(boss) && phase(boss) == 1, "real encounter " + maximum);
        check(
            boss.getMaxHealth() == maximum && boss.getHealth() == maximum,
            "actual HP " + maximum + "/" + boss.getHealth());
        check(BossVitality.layers(boss.getHealth(), 1000) == maximum / 1000, "layer count");
        return boss;
    }

    private void participation() throws Exception {
        EntityOldEcho old = (EntityOldEcho) boss(999000);
        for (int i = 1; i <= 66; i++) {
            invoke(
                com.miaokatze.gtsr.common.dimension.prosperity.lore.HistoryEvents.class,
                null,
                "participated",
                new Class<?>[] { EntityOldEcho.class, UUID.class },
                old,
                new UUID(0, i));
        }
        NBTTagCompound save = new NBTTagCompound();
        old.writeToNBT(save);
        EntityOldEcho restored = new EntityOldEcho(world);
        restored.readFromNBT(save);
        NBTTagCompound participants = restored.getEntityData()
            .getCompoundTag("gtsr.encounterParticipants");
        check(
            participants.func_150296_c()
                .size() == 64,
            "bounded participation survives a chunk reload");
        check(
            participants.getBoolean(new UUID(0, 1).toString()) && !participants.getBoolean(new UUID(0, 65).toString()),
            "first challengers keep their credit");
    }

    private void chunkReload(int maximum) throws Exception {
        EntityEncounterBase old = boss(maximum);
        old.setPosition(-2.5, 40, 1.5);
        NBTTagCompound nativeSave = new NBTTagCompound();
        old.writeToNBT(nativeSave);
        EntityEncounterBase restored = old instanceof EntitySilentKing ? new EntitySilentKing(world)
            : new EntityOldEcho(world);
        restored.readFromNBT(nativeSave);
        check(restored.getDistanceSq(-2.5, 40, 1.5) == 0, "do not cross a chunk seam on reload " + maximum);
        NBTTagCompound snapshot = save(restored);
        check(snapshot.getDouble("ax") == 0 && snapshot.getDouble("az") == 0, "keep the real home");
        check(reload(old, snapshot).getDistanceSq(0, 40, 0) == 0, "anchor fallback for a partial snapshot");
    }

    private void fight(int maximum, boolean direct) throws Exception {
        EntityEncounterBase boss = boss(maximum);
        if (!direct) {
            projectile(boss);
            boss = reload(boss, save(boss));
            check(boss.getHealth() == maximum - 30 && phase(boss) == 1, "current save preserves exact damage");
        }
        for (int stage = 2; stage <= 4; stage++) {
            boss.hurtResistantTime = 0;
            if (direct) boss.setHealth(0);
            else check(boss.attackEntityFrom(melee(), 10000000F), "native hit " + maximum);
            int floor = maximum / 4 * (5 - stage);
            check(
                boss.getHealth() == floor && phase(boss) == stage,
                "floor " + maximum + "/" + stage + "/" + boss.getHealth());
            check(lock(boss) == 60, "exact transition length " + maximum);
            boss.onDeath(melee());
            check(boss.isEntityAlive() && boss.getHealth() == floor, "no early death");
            for (int t = 60; t > 0; t--) {
                if (t == 37) boss = reload(boss, save(boss));
                check(lock(boss) == t && phase(boss) == stage, "transition survives save " + maximum);
                boss.setHealth(0);
                check(!boss.attackEntityFrom(melee(), 10000000F) && boss.getHealth() == floor, "damage suppressed");
                tick(boss);
            }
            check(lock(boss) == 0, "unlocked on tick 60");
            boss.heal(maximum);
            check(boss.getHealth() == floor, "healing cannot undo phase");
        }
        DeathCount deaths = new DeathCount();
        MinecraftForge.EVENT_BUS.register(deaths);
        try {
            deaths.cancel = true;
            boss.hurtResistantTime = 0;
            boss.attackEntityFrom(melee(), 10000000F);
            check(
                deaths.canceled && boss.isEntityAlive()
                    && boss.getHealth() == 1
                    && phase(boss) == 4
                    && boss.deathTime == 0,
                "Forge death veto restores a playable last phase " + maximum);
            deaths.cancel = false;
            if (direct) {
                boss.setHealth(0);
                boss.onDeath(melee());
            } else {
                boss.hurtResistantTime = 0;
                check(boss.attackEntityFrom(melee(), 10000000F), "last hit accepted " + maximum);
            }
            int terminal = boss instanceof EntitySilentKing ? EntitySilentKing.DEFEATED : EntityOldEcho.DYING;
            check(!boss.isEntityAlive() && boss.getHealth() == 0, "death " + maximum);
            check(boss.getEncounterState() == terminal && deaths.count == 1, "death state " + maximum);
            if (boss instanceof EntitySilentKing) check(
                ForgottenLakeEncounterData.get(world)
                    .kingDead(LAKE),
                "lake ledger records defeat");
            else check(save(boss).getBoolean("echoDeathRecorded"), "echo ledger records defeat");
            boss = reload(boss, save(boss));
            boss.onDeath(melee());
            check(
                boss.getHealth() == 0 && boss.getEncounterState() == terminal && deaths.count == 1,
                "death may not replay " + maximum);
        } finally {
            MinecraftForge.EVENT_BUS.unregister(deaths);
        }
    }

    public static final class DeathCount {

        private int count;
        private boolean cancel, canceled;

        @SubscribeEvent
        public void observe(LivingDeathEvent event) {
            if (cancel) {
                event.setCanceled(true);
                canceled = true;
            } else count++;
        }
    }

    private void legacy() throws Exception {
        for (int maximum : new int[] { 50000, 80000, 999000 }) {
            EntityEncounterBase entity = boss(maximum);
            int old = maximum == 50000 ? 2400 : maximum == 80000 ? 2000 : 900;
            for (int eighth = 1; eighth <= 8; eighth++) {
                NBTTagCompound n = oldSave(entity, old, old * eighth / 8F);
                n.removeTag("echoVitality");
                n.setInteger("echoSkill", 2);
                n.setInteger("echoSkillTicks", 45);
                EntityOldEcho restored = (EntityOldEcho) reload(entity, n);
                check(restored.getMaxHealth() == maximum, "restore old base " + maximum);
                check(restored.getHealth() == maximum * eighth / 8F, "legacy echo progress " + maximum);
                check(restored.getSkillId() == 0 && restored.getSkillTicks() == 0, "discard invisible echo cast");
                check(reload(restored, save(restored)).getHealth() == restored.getHealth(), "one migration only");
            }
        }
        EntityEncounterBase king = boss(120000);
        int[][] cases = { { 0, 1000, 250, 3, 45000 }, { 3, 3000, 1500, 2, 90000 }, { 4, 3000, 2700, 1, 105000 },
            { 4, 3000, 2400, 2, 90000 }, { 4, 3000, 1600, 3, 60000 }, { 4, 3000, 800, 4, 30000 } };
        for (int[] old : cases) {
            NBTTagCompound n = oldSave(king, old[1], old[2]);
            if (old[0] == 0) n.removeTag("healthSchema");
            else n.setInteger("healthSchema", old[0]);
            n.setInteger("kingPhase", old[3]);
            n.setInteger("skillId", 3);
            n.setInteger("skillTicks", 55);
            n.setInteger("meteorTicks", 60);
            EntitySilentKing restored = (EntitySilentKing) reload(king, n);
            check(restored.getHealth() == old[4] && phase(restored) == old[3], "king old phase " + old[2]);
            check(
                restored.getMaxHealth() == 120000 && reload(restored, save(restored)).getHealth() == old[4],
                "king migration idempotent");
            check(restored.getSkillId() == 0 && restored.getMeteorTicks() < 0, "discard invisible king cast");
        }
    }

    private static NBTTagCompound oldSave(EntityEncounterBase entity, int maximum, float health) {
        NBTTagCompound n = save(entity);
        NBTTagList attributes = n.getTagList("Attributes", 10);
        boolean found = false;
        for (int i = 0; i < attributes.tagCount(); i++) {
            NBTTagCompound attribute = attributes.getCompoundTagAt(i);
            if (!SharedMonsterAttributes.maxHealth.getAttributeUnlocalizedName()
                .equals(attribute.getString("Name"))) continue;
            attribute.setDouble("Base", maximum);
            found = true;
        }
        check(found, "native max health attribute");
        n.setFloat("HealF", health);
        n.setShort("Health", (short) health);
        return n;
    }

    private void story() throws Exception {
        EntityOldEcho story = new EntityOldEcho(world);
        story.initializeEcho(EchoKind.DO02, "fiction", 0, 40, 0, false);
        check(story.prepareControlledAntimeme() && !story.isMajorBoss() && !story.canBeCollidedWith(), "story routing");
        check(!story.attackEntityFrom(melee(), 1000000F), "story invulnerable");
        story.restoreDemonstrationTimeline(120);
        check(story.getDemonstrationStage() == 1 && story.tickDemonstration(), "story idle");
        story = (EntityOldEcho) reload(story, save(story));
        check(story.getDemonstrationStage() == 1 && !BossCombatEffects.isBoss(story), "story reload");
        story.restoreDemonstrationTimeline(220);
        check(story.getDemonstrationStage() == 2 && story.getHealth() == 0 && story.deathTime == 20, "scripted exit");
        check(!save(story).getBoolean("echoDeathRecorded"), "story cannot publish a defeat");
        EntityOldEcho challenge = (EntityOldEcho) boss(999000);
        check(
            !challenge.prepareControlledAntimeme() && !challenge.tickDemonstration()
                && !challenge.beginDemonstrationDeath()
                && challenge.canBeCollidedWith(),
            "challenge routing");
        check(
            story.isApparition() && story.getCustomNameTag()
                .endsWith("逆模因实体"),
            "story name after reload");
        check(
            !challenge.isApparition() && challenge.getCustomNameTag()
                .endsWith("拟模因实体"),
            "challenge name");
        Item previous = LoreRegistry.mimeticFragment;
        try {
            LoreRegistry.mimeticFragment = new Item();
            story.captureDrops = challenge.captureDrops = true;
            story.dropFewItems(true, 10);
            challenge.dropFewItems(true, 10);
            check(story.capturedDrops.isEmpty(), "no story reward");
            check(
                challenge.capturedDrops.size() == 1 && challenge.capturedDrops.get(0)
                    .getEntityItem()
                    .getItem() == LoreRegistry.mimeticFragment
                    && challenge.capturedDrops.get(0)
                        .getEntityItem().stackSize == 1,
                "one fragment independent of looting");
        } finally {
            LoreRegistry.mimeticFragment = previous;
        }
        challenge.restoreDemonstrationTimeline(440);
        check(challenge.isEntityAlive() && challenge.getDemonstrationStage() == -1, "challenge ignores story clock");
        player.capabilities.isCreativeMode = true;
        check(!challenge.attackEntityFrom(melee(), 100), "creative excluded");
        player.capabilities.isCreativeMode = false;
        player.setPosition(45, 40, 0);
        check(!challenge.attackEntityFrom(melee(), 100), "arena range");
    }

    private void recovery() throws Exception {
        for (EchoKind kind : new EchoKind[] { EchoKind.DC02, EchoKind.DC08 }) {
            EntityOldEcho echo = new EntityOldEcho(world);
            echo.initializeEcho(kind, "echo:r7:fixture", 0, 40, 0, false);
            echo.configureObjective(2, 0, true);
            check(echo.getHealth() == 1 && !echo.attackEntityFrom(melee(), 30), "inactive industrial boss");
            NBTTagCompound n = save(echo);
            n.setInteger("industrialBossStage", 1);
            n.setInteger("industrialRevivalTicks", 104);
            echo = (EntityOldEcho) reload(echo, n);
            check(echo.getHealth() == (echo.getMaxHealth() + 1) / 2, "revival clock restores health");
            for (int i = 104; i < 208; i++) {
                check(!echo.attackEntityFrom(melee(), 1), "industrial awakening is protected");
                invoke(echo, "tickIndustrialRevival", NO_ARGS);
            }
            check(echo.getIndustrialBossStage() == 2 && echo.getHealth() == echo.getMaxHealth(), "revival completes");
        }
        EntitySilentKing king = new EntitySilentKing(world);
        king.initialize(LAKE, -1, 0, 40, 0);
        ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(world);
        data.registerLayout(LAKE, 3);
        check(!king.awakenForMission(), "court gate");
        data.completeKingMission(LAKE);
        check(king.awakenForMission() && king.getHealth() == 1, "court awakens");
        for (int i = 0; i < 200; i++) {
            check(!king.attackEntityFrom(melee(), 1), "king awakening is protected");
            tick(king);
        }
        check(king.getEncounterState() == EntitySilentKing.ACTIVE && king.getHealth() == 120000, "court active");
        king.setHealth(0);
        check(king.getGuardCount() > 0 && king.getGuardCount() <= 8, "bounded live guard shield");
        world.loadedEntityList.remove(player);
        world.getWorldInfo()
            .incrementTotalWorldTime(1200);
        tick(king);
        check(
            king.getEncounterState() == EntitySilentKing.RECOVERING && phase(king) == 1
                && lock(king) == 0
                && king.getGuardCount() == 0
                && king.getHealth() == 120000,
            "abandoned encounter reset");
    }

    private void shield() throws Exception {
        EntitySilentKing king = (EntitySilentKing) boss(120000);
        king.setHealth(0);
        NBTTagCompound n = save(king);
        n.setInteger("lockTicks", Integer.MAX_VALUE);
        NBTTagCompound orphan = new NBTTagCompound();
        orphan.setString(
            "uuid",
            UUID.randomUUID()
                .toString());
        NBTTagList pending = new NBTTagList();
        pending.appendTag(orphan);
        n.setTag("pendingGuards", pending);
        n.setInteger("guardWaveTicks", Integer.MIN_VALUE);
        check(save(reload(king, n)).getInteger("guardWaveTicks") == 0, "shield cannot acquire negative age");
        n.setInteger("guardWaveTicks", 898);
        king = (EntitySilentKing) reload(king, n);
        check(lock(king) == 60 && king.getGuardCount() == 1, "orphan shield restored with bounded transition");
        for (int i = 0; i < 60; i++) tick(king);
        check(!king.attackEntityFrom(melee(), 10), "shield holds");
        tick(king);
        king = (EntitySilentKing) reload(king, save(king));
        tick(king);
        check(king.getGuardCount() == 0 && !king.isEntityInvulnerable(), "orphan shield expires across saves");
    }

    private void kingRiposte() throws Exception {
        EntitySilentKing king = (EntitySilentKing) boss(120000);
        king.setHealth(0);
        for (int i = 0; i < 60; i++) tick(king);
        invoke(
            king,
            "beginSkill",
            new Class<?>[] { int.class, EntityPlayer.class },
            EntitySilentKing.SKILL_SEAL,
            player);
        player.setPosition(-8, 40, 5);
        for (int i = 0; i < 72; i++) tick(king);
        check(king.isExposed(), "sidestep opens a melee counter");
        projectileInPhaseTwo(king);
        king.hurtResistantTime = 0;
        float hp = king.getHealth();
        check(
            king.attackEntityFrom(melee(), 1) && hp - king.getHealth() > 1000 && !king.isExposed(),
            "armor mitigates the successful melee counter");
        king.hurtResistantTime = 0;
        hp = king.getHealth();
        check(king.attackEntityFrom(melee(), 1) && hp - king.getHealth() <= 1, "counter consumed once");
    }

    private void projectileInPhaseTwo(EntitySilentKing king) {
        float hp = king.getHealth();
        check(
            king.attackEntityFrom(bolt(), 10000) && hp - king.getHealth() <= 30 && king.isExposed(),
            "indirect attacks do not consume the melee counter");
    }

    private void bones() throws Exception {
        EntityEncounterBase echo = boss(50000);
        projectile(echo);
        NBTTagCompound corrupted = save(echo);
        corrupted.setInteger("industrialBonesTicks", Integer.MAX_VALUE);
        corrupted.setInteger("industrialBonesCooldown", Integer.MAX_VALUE);
        corrupted.setInteger("echoPhaseLockTicks", Integer.MAX_VALUE);
        EntityEncounterBase restored = reload(echo, corrupted);
        NBTTagCompound bounded = save(restored);
        check(
            lock(restored) == 60 && bounded.getInteger("industrialBonesTicks") == 160
                && bounded.getInteger("industrialBonesCooldown") == 600,
            "bounded industrial protection");
        for (int i = 160; i > 0; i--) {
            if (i == 90) echo = reload(echo, save(echo));
            echo.hurtResistantTime = 0;
            check(!echo.attackEntityFrom(bolt(), 100), "ranged suppression persists");
            ((EchoIndustrialCombat) get(echo, "industrialCombat")).tickTimers();
        }
        projectile(echo);
        check(save(echo).getInteger("industrialBonesTicks") == 0, "ranged shield expires before rearm");
    }

    private void watcher() throws Exception {
        for (int maximum : new int[] { 50000, 80000, 999000, 120000 }) {
            EntityEncounterBase boss = boss(maximum);
            for (int phase = 2; phase <= 4; phase++) {
                int floor = maximum / 4 * (5 - phase);
                boss.getDataWatcher()
                    .updateObject(6, 0F);
                boss.onDeath(melee());
                check(
                    boss.isEntityAlive() && boss.getHealth() == floor && lock(boss) == 60,
                    "bypass death event " + maximum + "/" + phase);
                boss.getDataWatcher()
                    .updateObject(6, 0F);
                invoke(boss, "onDeathUpdate", NO_ARGS);
                check(
                    boss.isEntityAlive() && boss.deathTime == 0 && boss.getHealth() == floor && lock(boss) == 60,
                    "bypass death update during lock " + maximum);
                for (int i = 0; i < 60; i++) tick(boss);
            }
            boss.getDataWatcher()
                .updateObject(6, 0F);
            boss.onDeath(melee());
            check(
                boss.isEntityAlive() && boss.getHealth() == maximum * .25F && lock(boss) == 0,
                "external watcher write cannot publish death " + maximum);
        }
    }

    private DamageSource bolt() {
        return new EntityDamageSourceIndirect("bolt", new EntityArrow(world), player);
    }

    private void projectile(EntityEncounterBase boss) {
        Amplify hook = new Amplify();
        MinecraftForge.EVENT_BUS.register(hook);
        float before = boss.getHealth();
        try {
            check(boss.attackEntityFrom(bolt(), 10000000F), "indirect attack accepted");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(hook);
        }
        check(hook.calls == 1 && hook.seen <= 30, "ranged cap before Forge");
        check(before - boss.getHealth() == 30, "ranged cap after Forge " + before + "/" + boss.getHealth());
        check(phase(boss) == 1 && lock(boss) == 0, "cap is not a phase floor");
    }

    public static final class Amplify {

        private int calls;
        private float seen;

        @SubscribeEvent
        public void hurt(LivingHurtEvent event) {
            calls++;
            seen = event.ammount;
            event.ammount = 10000000F;
        }
    }

    private static NBTTagCompound save(EntityEncounterBase boss) {
        NBTTagCompound n = new NBTTagCompound();
        boss.writeEntityToNBT(n);
        return n;
    }

    private EntityEncounterBase reload(EntityEncounterBase old, NBTTagCompound saved) {
        EntityEncounterBase next = old instanceof EntitySilentKing ? new EntitySilentKing(world)
            : new EntityOldEcho(world);
        next.readEntityFromNBT(saved);
        return next;
    }

    private static int lock(EntityEncounterBase boss) {
        return boss instanceof EntitySilentKing ? ((EntitySilentKing) boss).getLockTicks()
            : ((EntityOldEcho) boss).getPhaseLockTicks();
    }

    private static int phase(EntityEncounterBase boss) {
        return boss instanceof EntitySilentKing ? ((EntitySilentKing) boss).getCombatPhase()
            : ((EntityOldEcho) boss).getCombatPhase();
    }

    private static void tick(EntityEncounterBase boss) throws Exception {
        if (boss instanceof EntitySilentKing) invoke(boss, "updateEncounter", NO_ARGS);
        else((EntityOldEcho) boss).tickPhaseTransition();
    }

    private DamageSource melee() {
        return DamageSource.causePlayerDamage(player);
    }

    private static final class Challenger extends EntityPlayer {

        private Challenger() {
            super(null, null);
        }

        private void init(World world) throws Exception {
            worldObj = world;
            entityUniqueID = UUID.randomUUID();
            dataWatcher = new DataWatcher(this);
            dataWatcher.addObject(6, 100F);
            capabilities = new PlayerCapabilities();
            inventory = new InventoryPlayer(this);
            width = .6F;
            height = 1.8F;
            set(Entity.class, this, "boundingBox", AxisAlignedBB.getBoundingBox(0, 0, 0, 1, 1, 1));
            setPosition(-8, 40, 0);
        }

        @Override
        public void onKillEntity(EntityLivingBase victim) {}

        @Override
        public void addToPlayerScore(Entity victim, int points) {}

        @Override
        public void addChatMessage(IChatComponent message) {}

        @Override
        public boolean canCommandSenderUseCommand(int level, String name) {
            return false;
        }

        @Override
        public ChunkCoordinates getPlayerCoordinates() {
            return new ChunkCoordinates(-8, 40, 0);
        }

        @Override
        public IChatComponent func_145748_c_() {
            return new ChatComponentText("challenger");
        }
    }
}
