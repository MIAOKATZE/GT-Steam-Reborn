// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.boss.EntityDragon;
import net.minecraft.entity.boss.EntityWither;
import net.minecraft.entity.passive.EntityPig;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSource;
import net.minecraft.util.EntityDamageSourceIndirect;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BattleRounds;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterProgress;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;
import com.miaokatze.gtsr.common.weapons.EntityContainmentField;
import com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile;
import com.miaokatze.gtsr.common.weapons.EntityWeaponSingularity;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.WeaponController;
import com.miaokatze.gtsr.common.weapons.WeaponDamageSource;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.mixin.WeaponDamageAccess;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Production boss instances, native attribute NBT, Forge hurt hooks and encounter state machines. */
public final class EndgameCombatContracts {

    private static final String LAKE = "lake-fixture";
    private static final int[] HEALTH = { 160000, 100000, 240000, 500000, 999000 };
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
        for (int maximum : HEALTH) {
            new EndgameCombatContracts().idleTargets(maximum);
            new EndgameCombatContracts().chunkReload(maximum);
            new EndgameCombatContracts().fight(maximum, false);
            new EndgameCombatContracts().fight(maximum, true);
        }
        new EndgameCombatContracts().participation();
        new EndgameCombatContracts().legacy();
        new EndgameCombatContracts().story();
        new EndgameCombatContracts().countermeasures();
        new EndgameCombatContracts().radiation();
        new EndgameCombatContracts().convulsionRecovery();
        new EndgameCombatContracts().firearms();
        new EndgameCombatContracts().externalFirearms();
        new EndgameCombatContracts().courtFirearms();
        new EndgameCombatContracts().ruinDamage();
        new EndgameCombatContracts().containment();
        new EndgameCombatContracts().court();
        courtLayouts();
        new EndgameCombatContracts().recovery();
        new EndgameCombatContracts().legacyRounds();
        new EndgameCombatContracts().summonRound();
        new EndgameCombatContracts().projectileRim();
        new EndgameCombatContracts().industrialReentry();
        new EndgameCombatContracts().industrialTimers();
        new EndgameCombatContracts().archiveRound(false);
        new EndgameCombatContracts().archiveRound(true);
        EndgameCombatContracts archive = new EndgameCombatContracts();
        ArchiveReloadProbe.verify(archive.world, archive.player, () -> archive.player.received);
        new EndgameCombatContracts().foundryTravel();
        new EndgameCombatContracts().sightline();
        for (int health : HEALTH) if (health != BossVitality.KING) new EndgameCombatContracts().fieldRound(health);
        new EndgameCombatContracts().courtUnderpass();
        new EndgameCombatContracts().shield();
        new EndgameCombatContracts().bones();
        new EndgameCombatContracts().watcher();
        new EndgameCombatContracts().kingRiposte();
        SilentKingSkillContracts.verify();
        System.out.println("ENDGAME CONTRACT PASS");
    }

    private EntityEncounterBase boss(int maximum) throws Exception {
        EntityEncounterBase boss;
        if (maximum == BossVitality.KING) {
            EntitySilentKing king = new EntitySilentKing(world);
            king.initialize(LAKE, -1, 0, 40, 0);
            NBTTagCompound saved = save(king);
            saved.setInteger("state", EntitySilentKing.ACTIVE);
            king.readEntityFromNBT(saved);
            boss = king;
        } else {
            EntityOldEcho echo = new EntityOldEcho(world);
            EchoKind kind = maximum == BossVitality.FOUNDRY ? EchoKind.DC02
                : maximum == BossVitality.HIVE ? EchoKind.DC08
                    : maximum == BossVitality.COURT ? EchoKind.DO01 : EchoKind.DO02;
            echo.initializeEcho(
                kind,
                kind == EchoKind.DO02 ? ObserverCombat.PREFIX + "arena"
                    : kind == EchoKind.DO01 ? ObserverCombat.COURT_PREFIX + "arena" : "arena",
                0,
                40,
                0,
                false);
            if (echo.isFinalBattle()) {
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

    private void idleTargets(int maximum) throws Exception {
        EntityEncounterBase boss = boss(maximum);
        if (boss instanceof EntityOldEcho echo) echo.setBattlefield(0, 40, 0, false);
        world.loadedEntityList.add(boss);
        EntityPig pet = new EntityPig(world);
        world.loadedEntityList.add(pet);
        EchoWorldEvents events = new EchoWorldEvents();
        MinecraftForge.EVENT_BUS.register(events);
        try {
            check(boss.attackEntityFrom(melee(), 90), "start the encounter with a real challenger");
            pet.setAttackTarget(boss);
            pet.setRevengeTarget(boss);
            pet.setTarget(boss);
            check(pet.getAttackTarget() == boss && pet.getAITarget() == boss, "active boss remains targetable");
            player.setPosition(100, 40, 0);
            BattleRounds.finish(world);
            check(
                pet.getAttackTarget() == null && pet.getAITarget() == null && pet.getEntityToAttack() == null,
                "abandoning the arena clears existing locks");
            pet.setAttackTarget(player);
            pet.setRevengeTarget(boss);
            check(pet.getAttackTarget() == player && pet.getAITarget() == null, "reject only the idle revenge target");
            pet.setAttackTarget(boss);
            check(pet.getAttackTarget() == null && boss.isEntityAlive(), "idle boss cannot be reacquired");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(events);
        }
    }

    private void participation() throws Exception {
        EntityOldEcho old = (EntityOldEcho) boss(BossVitality.CAUSAL_OBSERVER);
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
            float expected = maximum == BossVitality.FOUNDRY ? 0 : maximum == BossVitality.COURT ? 4096 : 20;
            if (expected == 4096) check(boss.attackEntityFrom(bolt(), expected), "court first phase accepts bolts");
            else projectile(boss);
            boss = reload(boss, save(boss));
            check(boss.getHealth() == maximum - expected && phase(boss) == 1, "current save preserves exact damage");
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
        if (boss instanceof EntitySilentKing king) {
            for (int t = 0; king.getGuardCount() == 0 && t < 35; t++) {
                check(king.isEntityInvulnerable(), "no vulnerable gap before the reloaded decree");
                tick(king);
            }
            check(
                king.getGuardCount() == RoyalTechniques.SEATS && king.isEntityInvulnerable(),
                "the first royal decree seals the fourth phase");
            check(!king.attackEntityFrom(melee(), 10000000F), "death cannot bypass the decree");
            // Native seat deaths are exercised separately. Resume the death-path checks after the last seat.
            NBTTagCompound victory = save(king);
            victory.setInteger("royalDecree", 2);
            victory.setLong("royalDeadSeats", (1L << RoyalTechniques.SEATS) - 1);
            boss = reload(king, victory);
            check(!boss.isEntityInvulnerable(), "completed retinue cannot shield a reloaded king");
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
        // Native maximum for each released echoVitality schema (0..4). Earlier Court bodies were rituals.
        for (int[] row : new int[][] { { BossVitality.FOUNDRY, 2400, 50000, 100000, 50000, 100000 },
            { BossVitality.HIVE, 2000, 80000, 160000, 60000, 160000 },
            { BossVitality.CAUSAL_OBSERVER, 900, 999000, 999000, 200000, 500000 },
            { BossVitality.COURT, 0, 0, 9999000, 500000, 999000 } }) {
            int maximum = row[0];
            check(row.length == BossVitality.ECHO_SCHEMA + 1, "every released vitality schema");
            EntityEncounterBase entity = boss(maximum);
            for (int schema = 0; schema < row.length - 1; schema++) {
                int old = row[1 + schema];
                if (old == 0) continue;
                for (int eighth = 0; eighth <= 8; eighth++) {
                    NBTTagCompound n = oldSave(entity, old, old * eighth / 8F);
                    if (schema == 0) n.removeTag("echoVitality");
                    else n.setInteger("echoVitality", schema);
                    n.setInteger("echoSkill", 2);
                    n.setInteger("echoSkillTicks", 45);
                    EntityOldEcho restored = (EntityOldEcho) reload(entity, n);
                    check(restored.getMaxHealth() == maximum, "restore old base " + maximum);
                    check(restored.getHealth() == maximum * eighth / 8F, "legacy echo progress " + maximum);
                    check(restored.getSkillId() == 0 && restored.getSkillTicks() == 0, "discard invisible echo cast");
                    if (schema >= 2) check(restored.posY == entity.posY, "no second duel relocation");
                    check(reload(restored, save(restored)).getHealth() == restored.getHealth(), "one migration only");
                }
            }
        }
        EntityEncounterBase king = boss(BossVitality.KING);
        int[][] cases = { { 0, 1000, 250, 3, 90000 }, { 3, 3000, 1500, 2, 180000 }, { 4, 3000, 2700, 1, 210000 },
            { 4, 3000, 2400, 2, 180000 }, { 4, 3000, 1600, 3, 120000 }, { 4, 3000, 800, 4, 60000 },
            { 5, 120000, 120000, 1, 240000 }, { 5, 120000, 67434, 2, 134868 }, { 5, 120000, 15000, 4, 30000 },
            { 6, 240000, 240000, 1, 240000 }, { 6, 240000, 180000, 2, 180000 }, { 6, 240000, 120000, 3, 120000 },
            { 6, 240000, 60000, 4, 60000 }, { 6, 240000, 0, 4, 0 }, { 7, 80000, 80000, 1, 240000 },
            { 7, 80000, 60000, 2, 180000 }, { 7, 80000, 40000, 3, 120000 }, { 7, 80000, 20000, 4, 60000 },
            { 7, 80000, 0, 4, 0 } };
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
                restored.getMaxHealth() == BossVitality.KING && reload(restored, save(restored)).getHealth() == old[4],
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
        check(story.prepareControlledObserver() && !story.isMajorBoss() && !story.canBeCollidedWith(), "story routing");
        check(!story.attackEntityFrom(melee(), 1000000F), "story invulnerable");
        story.restoreDemonstrationTimeline(120);
        check(story.getDemonstrationStage() == 1 && story.tickDemonstration(), "story idle");
        story = (EntityOldEcho) reload(story, save(story));
        check(story.getDemonstrationStage() == 1 && !BossCombatEffects.isBoss(story), "story reload");
        story.restoreDemonstrationTimeline(220);
        check(story.getDemonstrationStage() == 2 && story.getHealth() == 0 && story.deathTime == 20, "scripted exit");
        check(!save(story).getBoolean("echoDeathRecorded"), "story cannot publish a defeat");
        EntityOldEcho challenge = (EntityOldEcho) boss(BossVitality.CAUSAL_OBSERVER);
        check(
            !challenge.prepareControlledObserver() && !challenge.tickDemonstration()
                && !challenge.beginDemonstrationDeath()
                && challenge.canBeCollidedWith(),
            "challenge routing");
        check(
            story.isApparition() && story.getCustomNameTag()
                .endsWith("因果观测者"),
            "story name after reload");
        check(
            !challenge.isApparition() && challenge.getCustomNameTag()
                .equals("因果观测者"),
            "challenge name");
        Item previous = LoreRegistry.causalFragment;
        try {
            LoreRegistry.causalFragment = new Item();
            story.captureDrops = challenge.captureDrops = true;
            story.dropFewItems(true, 10);
            challenge.dropFewItems(true, 10);
            check(story.capturedDrops.isEmpty(), "no story reward");
            check(
                challenge.capturedDrops.size() == 1 && challenge.capturedDrops.get(0)
                    .getEntityItem()
                    .getItem() == LoreRegistry.causalFragment
                    && challenge.capturedDrops.get(0)
                        .getEntityItem().stackSize == 1,
                "one fragment independent of looting");
        } finally {
            LoreRegistry.causalFragment = previous;
        }
        challenge.restoreDemonstrationTimeline(440);
        check(challenge.isEntityAlive() && challenge.getDemonstrationStage() == -1, "challenge ignores story clock");
        player.capabilities.isCreativeMode = true;
        check(!challenge.attackEntityFrom(melee(), 100), "creative excluded");
        player.capabilities.isCreativeMode = false;
        player.setPosition(45, 40, 0);
        check(!challenge.attackEntityFrom(melee(), 100), "arena range");
    }

    private void countermeasures() throws Exception {
        for (int maximum : HEALTH) {
            EntityEncounterBase target = boss(maximum);
            float before = target.getHealth();
            DamageSource sword = new EntityDamageSource("infinity", player).setDamageBypassesArmor();
            check(target.attackEntityFrom(sword, Float.MAX_VALUE), "sword hit " + maximum);
            check(before - target.getHealth() == (maximum == BossVitality.COURT ? 200 : 500), "sword clamp " + maximum);
        }
        EntityEncounterBase foundry = boss(BossVitality.FOUNDRY);
        EntityEncounterBase control = boss(BossVitality.FOUNDRY);
        check(
            control.attackEntityFrom(melee(), 500)
                && foundry.attackEntityFrom(new DamageSource("explosion").setExplosion(), 500)
                && foundry.getMaxHealth() - foundry.getHealth()
                    == 1.5F * (control.getMaxHealth() - control.getHealth()),
            "all explosions deal 50% more damage through foundry plating");
        EntityOldEcho court = (EntityOldEcho) boss(BossVitality.COURT);
        check("天外神庭".equals(court.getCustomNameTag()), "the active Court has its own name");
        player.setPosition(76, 40, 0);
        check(
            court.attackEntityFrom(bolt(), 8192) && court.getHealth() == BossVitality.COURT - 8192,
            "court accepts aimed bolts across its own attack range");
        player.setPosition(0, 40, 1);
        String[] types = { "arrow", "bolt", "dart" };
        for (int stage = 1; stage <= 4; stage++) {
            for (int index = 0; index < types.length; index++) {
                float before = court.getHealth();
                court.hurtResistantTime = 0;
                DamageSource attack = new EntityDamageSourceIndirect(types[index], new EntityArrow(world), player);
                boolean full = stage == 1 || stage == 2 && index == 2
                    || stage == 3 && index == 0
                    || stage == 4 && index == 1;
                check(court.attackEntityFrom(attack, 8192), "court accepts projectiles");
                check(before - court.getHealth() == (full ? 8192 : 20), "court rotation " + stage + "/" + index);
            }
            if (stage == 4) break;
            court.setHealth(0);
            for (int i = 0; i < 60; i++) tick(court);
        }
        Item previous = LoreRegistry.heterogeneousCore;
        try {
            LoreRegistry.heterogeneousCore = new Item();
            court.captureDrops = true;
            court.dropFewItems(true, 12);
            check(
                court.capturedDrops.size() == 1 && court.capturedDrops.get(0)
                    .getEntityItem()
                    .getItem() == LoreRegistry.heterogeneousCore,
                "one court core independent of looting");
        } finally {
            LoreRegistry.heterogeneousCore = previous;
        }
    }

    /** Exercise the same native fields as the live accessor in an untransformed test VM. */
    private static final class DamageProbe extends EntityOldEcho implements WeaponDamageAccess {

        private boolean explosion;

        DamageProbe(World world) {
            super(world);
            initializeEcho(EchoKind.DC08, "arena", 0, 40, 0, false);
        }

        @Override
        public boolean attackEntityFrom(DamageSource source, float amount) {
            explosion = source.isExplosion();
            return super.attackEntityFrom(source, amount);
        }

        @Override
        public float gtsr$getLastDamage() {
            return lastDamage;
        }

        @Override
        public void gtsr$setLastDamage(float value) {
            lastDamage = value;
        }
    }

    private void firearms() throws Exception {
        com.miaokatze.gtsr.common.weapons.WeaponCoverContracts.verify();
        DamageProbe probe = new DamageProbe(world);
        WeaponDamageSource radiation = new WeaponDamageSource("gtsr.radiation", player, player, 0);
        check(probe.attackEntityFrom(melee(), 2), "prime ordinary hurt window");
        int ticks = probe.hurtResistantTime;
        check(
            ticks > 0 && probe.gtsr$getLastDamage() == 2
                && radiation.hit(probe, 96)
                && probe.hurtResistantTime == ticks
                && probe.gtsr$getLastDamage() == 2,
            "guns restore both immunity fields");
        DamageProbe unarmed = new DamageProbe(world);
        check(unarmed.attackEntityFrom(melee(), 2), "control ordinary hurt window");
        float before2 = probe.getHealth(), beforeControl = unarmed.getHealth();
        check(
            probe.attackEntityFrom(melee(), 8) && unarmed.attackEntityFrom(melee(), 8)
                && before2 - probe.getHealth() == beforeControl - unarmed.getHealth()
                && probe.gtsr$getLastDamage() == unarmed.gtsr$getLastDamage(),
            "ordinary damage after armor and hurt resistance must match the unarmed control");
        check(
            !new WeaponDamageSource("gtsr.singularity", probe, null, 0).hit(player, 10),
            "unowned nodes cannot bypass player protections");
        check(WeaponKind.QLZ04.armorPenetration == 16, "QLZ penetration");
        for (WeaponKind kind : new WeaponKind[] { WeaponKind.LM12, WeaponKind.T20, WeaponKind.QLZ04 }) {
            int[] damages = kind == WeaponKind.LM12 ? new int[] { 6, 5 }
                : kind == WeaponKind.T20 ? new int[] { 32, 22 } : new int[] { 60, 4, 48 };
            check(WeaponMode.count(kind) == damages.length, "weapon modes " + kind);
            for (int mode = 0; mode < damages.length; mode++) {
                float base = WeaponMode.damage(kind, mode);
                check(base == damages[mode], "base damage " + kind + "/" + mode);
                float penetration = kind.armorPenetration;
                EntityWeaponProjectile shot = new EntityWeaponProjectile(world, player, kind, base, penetration, 0);
                shot.setMode(mode);
                check(
                    EntityWeaponProjectile.applyDamage(probe, base, penetration, 0, shot, player)
                        && probe.explosion == (kind != WeaponKind.LM12),
                    "native explosion flag " + kind + "/" + mode);
                for (int maximum : HEALTH) {
                    EntityEncounterBase target = boss(maximum);
                    float armor = Math.max(0, target.getTotalArmorValue() - penetration);
                    float multiplier = maximum == BossVitality.FOUNDRY && kind != WeaponKind.LM12 ? 3 : 2;
                    float loss = base * multiplier * (25 - armor) / 25;
                    target.hurtResistantTime = 19;
                    target.motionX = .4;
                    target.motionY = -.25;
                    target.motionZ = -1;
                    target.velocityChanged = false;
                    for (int i = 1; i <= 3; i++) {
                        float before = target.getHealth();
                        boolean hit = EntityWeaponProjectile.applyDamage(target, base, penetration, 0, shot, player);
                        check(
                            hit == (loss > 0) && target.getHealth() == before - loss,
                            "actual matchup " + kind + "/" + mode + " vs " + maximum);
                        check(
                            target.hurtResistantTime == 19 && target.motionX == .4
                                && target.motionY == -.25
                                && target.motionZ == -1
                                && !target.velocityChanged,
                            "momentum and invulnerability preserved");
                    }
                    if (maximum == BossVitality.FOUNDRY) {
                        check(!((EntityOldEcho) target).hasReinforcedBones(), "no blocked-shot cue for " + kind);
                        for (int plating : new int[] { 16, 18, 20 }) {
                            target.setHealth(0);
                            for (int i = 0; i < 60; i++) tick(target);
                            float before = target.getHealth();
                            float expected = base * multiplier * (25 - Math.max(0, plating - penetration)) / 25;
                            check(
                                EntityWeaponProjectile.applyDamage(target, base, penetration, 0, shot, player)
                                    && target.getHealth() == before - expected,
                                kind + " phase " + phase(target) + " mode " + mode);
                        }
                    }
                }
            }
        }
        EntityWeaponSingularity core = new EntityWeaponSingularity(world);
        check(
            core.duration() == 320 && core.dotDamage() == 4
                && core.explosionDamage(false) == 40
                && core.explosionDamage(true) == 10,
            "1017 damage");
        EntityOldEcho target = (EntityOldEcho) boss(BossVitality.CAUSAL_OBSERVER);
        WeaponDamageSource beam = new WeaponDamageSource("gtsr.radiation", player, player, 0);
        check(
            beam.hit(target, WeaponKind.CONTAINMENT.damage) && target.getHealth() == BossVitality.CAUSAL_OBSERVER - 288
                && target.isConvulsing()
                && !target.hasReactorScar(),
            "1225 accepted with no IC2 scar");
    }

    private void courtFirearms() throws Exception {
        EntityOldEcho target = (EntityOldEcho) boss(BossVitality.COURT);
        CourtCombat combat = target.courtCombat();
        EntityWeaponProjectile shot = new EntityWeaponProjectile(world, player, WeaponKind.LM12, 6, 25, 0);
        DamageSource foreign = new EntityDamageSourceIndirect("gttacz.bullet", shot, player);
        check(target.attackEntityFrom(foreign, 6), "external bullets still deal damage");
        check(!EntityWeaponProjectile.applyDamage(target, 0, 25, 0, shot, player), "rejected shot");
        combat.begin(CourtClock.SPIKES, player);
        check(!target.quickCourtCast(), "only damaging GTSR shots can enrage the Court");
        check(EntityWeaponProjectile.applyDamage(target, 6, 25, 0, shot, player), "accepted GTSR shot");
        check(!target.quickCourtCast(), "current attack keeps its timing");
        for (int t = 0; t <= CourtClock.end(CourtClock.SPIKES); ++t) combat.tick();
        check(target.quickCourtCast() && target.getSkillTicks() == 0, "the next ordinary attack starts at zero");
        combat.cancel(true);
    }

    private void externalFirearms() throws Exception {
        EntityOldEcho target = (EntityOldEcho) boss(BossVitality.FOUNDRY);
        for (DamageSource source : new DamageSource[] {
            new EntityDamageSourceIndirect("gttacz.bullet", new EntityWeaponProjectile(world), player),
            new EntityDamageSourceIndirect("bullet", new EntityWeaponProjectile(world), player),
            DamageSource.causePlayerDamage(player) }) {
            source.setProjectile()
                .setDamageBypassesArmor();
            target.hurtResistantTime = 0;
            float before = target.getHealth();
            check(target.attackEntityFrom(source, 8) && before - target.getHealth() == 8, "no foreign gun bonus");
            target.hurtResistantTime = 0;
            float remaining = source.getSourceOfDamage() == player ? 20 : 12;
            before = target.getHealth();
            check(
                target.attackEntityFrom(source, 100) && before - target.getHealth() == remaining,
                "only split hits from the same projectile share the ordinary cap");
            check(!target.hasReinforcedBones(), "accepted bullet cannot trigger the blocked-shot cue");
        }
        target.hurtResistantTime = 0;
        DamageSource disguised = new EntityDamageSourceIndirect("bullet", new EntityArrow(world), player)
            .setProjectile();
        check(
            !target.attackEntityFrom(disguised, 8) && target.hasReinforcedBones(),
            "arrows cannot borrow a bullet ID");
    }

    private void anchored(EntityWeaponSingularity core, Entity target) {
        core.setPosition(target.posX + 1, target.posY + 1, target.posZ);
        target.motionX = .25;
        target.velocityChanged = false;
        world.loadedEntityList.add(target);
        core.onUpdate();
        world.loadedEntityList.remove(target);
        check(target.motionX == .25 && !target.velocityChanged, "singularity cannot pull " + target.getClass());
    }

    private void ruinDamage() throws Exception {
        WeaponDamageSource beam = new WeaponDamageSource("gtsr.radiation", player, player, 0);
        beam.setDamageBypassesArmor();
        check(beam.hit(player, 7) && player.received == 7, "no bonus against players");
        EntityOldEcho minor = new EntityOldEcho(world);
        minor.initializeEcho(EchoKind.DR01, "ruins", 0, 40, 0, false);
        for (EntityEncounterBase mob : new EntityEncounterBase[] { minor, new EntityResidualOathguard(world) }) {
            float before = mob.getHealth();
            check(beam.hit(mob, 7) && before - mob.getHealth() == 14, "ordinary ruin creature " + mob.getClass());
        }
        EntityEncounterBase hive = boss(BossVitality.HIVE);
        DamageSource named = new EntityDamageSource("gtsr.portable", player).setDamageBypassesArmor();
        check(hive.attackEntityFrom(named, 7) && hive.getHealth() == BossVitality.HIVE - 7, "source type, not name");

        EntityWeaponSingularity core = new EntityWeaponSingularity(world, 0, 40, 0, player.getUniqueID(), false);
        // The real projectile transfers its original shooter, position and round clock to the gravity node.
        EntityWeaponProjectile shot = new EntityWeaponProjectile(world, player, WeaponKind.SINGULARITY, 0, 0, 0);
        set(core, "launch", get(shot, "launch"));
        Class<?>[] hurt = { EntityLivingBase.class, float.class, boolean.class, boolean.class };
        Challenger ally = allocate(Challenger.class);
        ally.init(world);
        player.team = ally.team = new net.minecraft.scoreboard.Scoreboard().createTeam("allies");
        player.team.setAllowFriendlyFire(false);
        check(!beam.hit(ally, 96), "team blocks beam");
        invoke(core, "hurt", hurt, ally, core.dotDamage(), false, false);
        invoke(core, "hurt", hurt, ally, core.explosionDamage(false), false, true);
        invoke(core, "hurt", hurt, ally, core.explosionDamage(true), true, true);
        check(ally.received == 0, "team blocks pull and both blast components");
        player.team = null;
        minor.setPosition(1, 40, 0);
        world.loadedEntityList.add(minor);
        core.onUpdate();
        world.loadedEntityList.remove(minor);
        check(minor.motionX < 0, "ordinary creatures are still pulled");
        EntityDragon dragon = new EntityDragon(world);
        anchored(core, dragon);
        anchored(core, dragon.dragonPartHead);
        anchored(core, new EntityWither(world));
        for (int maximum : HEALTH) {
            EntityEncounterBase target = boss(maximum);
            anchored(core, target);
            float before = target.getHealth();
            float armor = (25 - target.getTotalArmorValue()) / 25F;
            boolean accepted = (Boolean) invoke(core, "hurt", hurt, target, core.dotDamage(), false, false);
            check(accepted && target.getHealth() == before - 8 * armor, "singularity damage vs " + maximum);
            before = target.getHealth();
            invoke(core, "hurt", hurt, target, core.explosionDamage(false), false, true);
            invoke(core, "hurt", hurt, target, core.explosionDamage(true), true, true);
            float blast = (40 * armor + 10) * (maximum == BossVitality.FOUNDRY ? 3 : 2);
            check(Math.abs(before - target.getHealth() - blast) < .07F, "singularity blast vs " + maximum);
            before = target.getHealth();
            if (target instanceof EntitySilentKing king) king.chargedSingularityHit();
            int multiplier = maximum == BossVitality.CAUSAL_OBSERVER || maximum == BossVitality.KING ? 3 : 2;
            check(beam.hit(target, 96) && before - target.getHealth() == 96 * multiplier, "beam vs " + maximum);
        }
    }

    private Object fire(ItemStack gun, int mode, ItemStack round) throws Exception {
        return invoke(
            WeaponController.class,
            null,
            "fireContainment",
            new Class<?>[] { EntityPlayer.class, ItemStack.class, int.class, ItemStack.class },
            player,
            gun,
            mode,
            round);
    }

    private void containment() throws Exception {
        PortableWeapons.WeaponItem item = allocate(PortableWeapons.WeaponItem.class);
        PortableWeapons.AmmoItem ammo = allocate(PortableWeapons.AmmoItem.class);
        set(item, "kind", WeaponKind.CONTAINMENT);
        set(ammo, "kind", WeaponKind.CONTAINMENT);
        // Isolate the physical shots from the GT creative tab, but use real Forge item delegates.
        for (Item entry : new Item[] { item, ammo }) set(
            Item.class,
            entry,
            "delegate",
            ((cpw.mods.fml.common.registry.FMLControlledNamespacedRegistry) Item.itemRegistry)
                .getDelegate(entry, Item.class));
        ItemStack gun = new ItemStack(item);
        ItemStack cell = new ItemStack(ammo, 2);
        check(
            WeaponController.beamRemaining(gun, 0) == 0 && !gun.hasTagCompound(),
            "reading charge does not write NBT");
        check(
            WeaponController.remaining(cell) == 2 && !WeaponController.debit(cell, 3)
                && cell.stackSize == 2
                && WeaponController.debit(cell, 1)
                && cell.stackSize == 1
                && cell.getItemDamage() == 0,
            "stackable round cannot be overdrawn");
        check(
            WeaponMode.interval(WeaponKind.CONTAINMENT, 0) == 80 && WeaponMode.interval(WeaponKind.CONTAINMENT, 1) == 4,
            "1225 cadence");
        cell.stackSize = 4;
        player.setPosition(-25, 41, .5);
        player.rotationYaw = -90;
        EntityOldEcho near = (EntityOldEcho) boss(BossVitality.CAUSAL_OBSERVER);
        EntityOldEcho far = (EntityOldEcho) boss(BossVitality.CAUSAL_OBSERVER);
        near.setPosition(-12, 40, 0);
        far.setPosition(15, 40, 0);
        world.loadedEntityList.add(near);
        world.loadedEntityList.add(far);
        float first = BossVitality.CAUSAL_OBSERVER - 96 * 3, second = first - 96 * 3;
        int pulse = 45 * 3;
        set(world, "wall", true);
        check(
            fire(gun, 1, cell) != null && cell.stackSize == 3
                && near.getHealth() == first
                && far.getHealth() == BossVitality.CAUSAL_OBSERVER,
            "beam stops at the first solid wall");
        player.setPosition(-.25, 41, .5);
        check(
            fire(gun, 1, null) == null && fire(gun, 0, cell) == null
                && cell.stackSize == 3
                && far.getHealth() == BossVitality.CAUSAL_OBSERVER,
            "eye to muzzle obstacle blocks both modes");
        player.setPosition(-25, 41, .5);
        set(world, "wall", false);
        check(
            fire(gun, 1, null) != null && near.getHealth() == second && far.getHealth() == first,
            "beam pierces mobs, including targets still in hurt resistance");
        check(
            fire(gun, 0, cell) != null && cell.stackSize == 2 && WeaponController.beamRemaining(gun, 0) == 120,
            "field always pays separately, without resetting paid beam");
        EntityContainmentField field = (EntityContainmentField) world.loadedEntityList.get(3);
        check(
            field.radius() == 16 && field.duration() == 240 && field.posX < -12 && field.posX > -19,
            "full field at the nearest body");
        for (int i = 1; i <= 240; i++) {
            world.getWorldInfo()
                .incrementTotalWorldTime(i);
            field.onUpdate();
            check(
                near.getHealth() == second - pulse * (i / 5) && far.getHealth() == first,
                "actual spherical field pulse " + i);
            if (i == 85) {
                NBTTagCompound saved = new NBTTagCompound();
                field.writeToNBT(saved);
                field = new EntityContainmentField(world);
                field.readFromNBT(saved);
                field.onUpdate();
                check(field.age() == 85 && near.getHealth() == second - pulse * 17, "reload cannot duplicate a pulse");
                ByteBuf bytes = Unpooled.buffer();
                field.writeSpawnData(bytes);
                EntityContainmentField copy = new EntityContainmentField(world);
                copy.readSpawnData(bytes);
                check(
                    copy.duration() == 240 && copy.age() == 85 && copy.radius() == 16 && !bytes.isReadable(),
                    "late client spawn age and envelope");
                bytes.release();
            }
        }
        check(field.expired() && field.isDead && !near.hasReactorScar(), "field expires without reactor retaliation");
        check(fire(gun, 0, cell) != null && cell.stackSize == 1, "second field consumes another round");
        field = (EntityContainmentField) world.loadedEntityList.remove(4);
        world.getWorldInfo()
            .incrementTotalWorldTime(800);
        field.onUpdate();
        check(
            field.isDead && near.getHealth() == second - pulse * 48 && lock(near) == 0,
            "no catch-up damage after chunk unload");
        set(world, "wall", true);
        player.setPosition(-.25, 41, .5);
        check(
            fire(gun, 1, cell) == null && cell.stackSize == 1 && WeaponController.beamRemaining(gun, 800) == 0,
            "blocked first beam restores its round and does not start a window");
        player.setPosition(-25, 41, .5);
        cell.stackSize = 2;
        for (int tick = 0; tick <= 240; tick++) {
            long now = 800L + tick;
            world.getWorldInfo()
                .incrementTotalWorldTime(now);
            if (tick % 4 == 0) {
                check(
                    (fire(gun, 1, cell) != null) == (tick < 240),
                    "continuous beam stops at exact exhaustion " + tick);
            }
            if (tick == 51) gun = gun.copy();
            check(cell.stackSize == (tick < 120 ? 1 : 0), "no charge per pulse " + tick);
            check(
                WeaponController.beamRemaining(gun, now) == (tick < 240 ? 120 - tick % 120 : 0),
                "one round buys exactly six seconds " + tick);
        }
        check(WeaponController.beamRemaining(gun, 900) == 0, "a clock rollback cannot extend the paid window");
        gun.getTagCompound()
            .setString("gtsr.weapon", "malformed");
        WeaponController.data(gun)
            .setLong("nextShot", 80);
        check(
            WeaponController.data(gun)
                .getLong("nextShot") == 80,
            "a malformed gun tag cannot drop cooldown writes");
    }

    private void court() throws Exception {
        EntityOldEcho owner = (EntityOldEcho) boss(BossVitality.COURT);
        world.loadedEntityList.add(owner);
        CourtCombat court = (CourtCombat) get(owner, "court");
        for (int i = 0; i < 13; i++) court.tick();
        CombatGeometry plane = (CombatGeometry) get(court, "basis");
        check(plane != null, "the cast must lock a plane");
        int serial = owner.getSkillAnnouncementSerial();
        player.setPosition(-10, 40, 25);
        WeaponKind gun = WeaponKind.LM12;
        float damage = WeaponMode.damage(gun, 0), penetration = gun.armorPenetration;
        EntityWeaponProjectile shot = new EntityWeaponProjectile(world, player, gun, damage, penetration, 0);
        check(EntityWeaponProjectile.applyDamage(owner, damage, penetration, 0, shot, player), "mid-cast gun hit");
        for (int i = 0; i < 64; i++) court.tick();
        check(
            owner.getSkillAnnouncementSerial() == serial && owner.courtSentences(player) == 0
                && plane == get(court, "basis"),
            "gunfire cannot redirect the announced plane, arm an extra cast or add marks");
        court.cancel();
        for (int phase = 1; phase < 4; phase++) {
            owner.setHealth(0);
            for (int i = 0; i < BossVitality.SHIFT_TICKS; i++) tick(owner);
        }
        Challenger other = allocate(Challenger.class);
        other.init(world);
        other.capabilities.isCreativeMode = true;
        world.playerEntities.add(other);
        player.setPosition(-8, 40, 0);
        float ordinary = player.received;
        for (int i = 0; i < CourtClock.LIMIT; i++) {
            if (i == 5) {
                world.loadedEntityList.remove(owner);
                owner = (EntityOldEcho) reload(owner, save(owner));
                world.loadedEntityList.add(owner);
                court = (CourtCombat) get(owner, "court");
            }
            check(owner.courtSentences(player) == i, "personal verdict survives reload " + i);
            set(court, "stasisReady", world.getTotalWorldTime());
            for (int step = 0; step <= CourtClock.RESUME; step++) court.tick();
            court.cancel();
            check(owner.courtSentences(other) == 0 && other.verdicts == 0, "unaffected by another player's marks");
        }
        check(
            player.verdicts == 1 && player.getHealth() == 0
                && player.received - ordinary == CourtClock.LIMIT * 180
                && owner.courtSentences(player) == 0,
            "tenth accepted stasis hit executes exactly once");
    }

    private void convulsionRecovery() throws Exception {
        EntityOldEcho victim = (EntityOldEcho) boss(BossVitality.CAUSAL_OBSERVER);
        WeaponDamageSource beam = new WeaponDamageSource("gtsr.radiation", player, player, 0);
        // Continuous fire cannot extend the original 100 ticks.
        for (int tick = 0; tick <= 200; tick++) {
            if (tick == 99 || tick == 100 || tick == 199) victim = (EntityOldEcho) reload(victim, save(victim));
            float before = victim.getHealth();
            check(beam.hit(victim, 1) && before - victim.getHealth() == 3, "radiation still hurts at " + tick);
            check(victim.isConvulsing() == (tick < 100 || tick == 200), "convulsion duration at " + tick);
            check(victim.resistsConvulsion() == (tick >= 100 && tick < 200), "recovery at " + tick);
            victim.tickResistance();
        }
    }

    private void radiation() throws Exception {
        for (int stage = 1; stage <= 4; stage++) {
            int immune = 0;
            for (int i = 0; i < 240; i++) if (ObserverCombat.resistant(stage, i)) immune++;
            check(immune == (stage == 4 ? 240 : 32 << (stage - 1)), "shorter resistance cycle " + stage);
        }
        EntityEncounterBase external = boss(BossVitality.CAUSAL_OBSERVER);
        check(
            external.attackEntityFrom(new EntityDamageSource("radiation", player), 100)
                && external.getHealth() == BossVitality.CAUSAL_OBSERVER - 150,
            "external radiation receives only the 50% weakness");
        WeaponDamageSource beam = new WeaponDamageSource("gtsr.radiation", player, player, 0);
        DamageSource blast = new DamageSource("nuke").setExplosion();
        EntityOldEcho victim = (EntityOldEcho) boss(BossVitality.CAUSAL_OBSERVER);
        check(!victim.reactorStrike(blast, 80, 0) && !victim.hasReactorScar(), "no damage, no retaliation");
        check(
            victim.attackEntityFrom(beam, 100) && victim.getHealth() == BossVitality.CAUSAL_OBSERVER - 300
                && victim.isConvulsing()
                && !victim.hasReactorScar(),
            "weapon radiation staggers without a reactor scar");
        NBTTagCompound saved = save(victim);
        saved.setInteger("observerConvulsion", 1);
        saved.setInteger("observerResistance", 235);
        victim = (EntityOldEcho) reload(victim, saved);
        check(
            victim.attackEntityFrom(beam, 100) && save(victim).getInteger("observerConvulsion") == 1,
            "another hit cannot refresh a running convulsion");
        saved.setInteger("observerConvulsion", 0);
        victim = (EntityOldEcho) reload(victim, saved);
        check(
            victim.resistsConvulsion() && victim.attackEntityFrom(beam, 100) && !victim.isConvulsing(),
            "an active resistance window defeats fresh convulsions");
        check(
            victim.reactorStrike(blast, 25, 3) && victim.hasReactorScar()
                && victim.getHealth() == BossVitality.CAUSAL_OBSERVER * .9F - 600,
            "medium reactor strike and scar");
        victim = (EntityOldEcho) reload(victim, save(victim));
        check(victim.hasReactorScar(), "scar survives save");
        for (int stage = 2; stage <= 4; stage++) {
            check(
                victim.reactorStrike(blast, 60, 1) && phase(victim) == stage && lock(victim) == 60,
                "major blast crosses exactly one boundary");
            check(!victim.reactorStrike(blast, 90, 1000), "no transition bypass");
            for (int i = 0; i < 60; i++) tick(victim);
        }
        check(
            victim.resistsConvulsion() && victim.attackEntityFrom(beam, 100) && !victim.isConvulsing(),
            "last form never convulses");
        check(victim.reactorStrike(blast, 60, 1) && !victim.isEntityAlive(), "last-stage execution");
        EntityOldEcho clean = (EntityOldEcho) boss(BossVitality.CAUSAL_OBSERVER);
        for (int step = 1; step < 4; step++) {
            clean.setHealth(0);
            for (int i = 0; i < 60; i++) tick(clean);
        }
        check(
            !clean.hasReactorScar() && clean.reactorStrike(blast, 60, 1)
                && !clean.isEntityAlive()
                && clean.hasReactorScar()
                && "death_b".equals(clean.getVisualClip()),
            "first nuclear damage on final blow");
    }

    /** A partly visited tree must retain its original layout and every kill, including the sign bit. */
    private static void courtLayouts() {
        for (int version = 2; version <= ForgottenLakeEncounterData.CURRENT_LAYOUT; version++) {
            int size = version == 2 ? 16 : 32;
            ForgottenLakeEncounterData ledger = new ForgottenLakeEncounterData();
            ledger.registerLayout(LAKE, version);
            for (int index = size - 1; index >= 0; index--) {
                check(!ledger.kingReady(LAKE), "king before all guards");
                ledger.guardDied(LAKE, index);
                ledger.guardDied(LAKE, index);
                NBTTagCompound saved = new NBTTagCompound();
                ledger.writeToNBT(saved);
                ledger = new ForgottenLakeEncounterData();
                ledger.readFromNBT(saved);
                ledger.registerLayout(LAKE, ForgottenLakeEncounterData.CURRENT_LAYOUT);
                check(ledger.layoutVersion(LAKE) == version && ledger.remaining(LAKE) == index, "layout changed");
                for (int room = 0; room < 8; room++) {
                    int first = ledger.guardIndex(LAKE, room, 0);
                    check(ledger.platformCleared(LAKE, room) == (first >= index), "wrong room cleared");
                }
            }
            check(ledger.kingReady(LAKE) && ledger.allGuardsDead(LAKE), "final soldier");
            ledger.kingDied(LAKE);
            check(!ledger.kingReady(LAKE), "king revived on revisit");
        }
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
                echo.onLivingUpdate();
            }
            check(echo.getIndustrialBossStage() == 2 && echo.getHealth() == echo.getMaxHealth(), "revival completes");
            check(save(echo).getInteger("industrialCombatCooldown") == 50, "revival spent the opening delay");
        }
        EntitySilentKing king = new EntitySilentKing(world);
        king.initialize(LAKE, -1, 0, 40, 0);
        ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(world);
        data.registerLayout(LAKE, 3);
        check(!king.awakenForMission(), "court gate");
        data.completeKingMission(LAKE);
        long departure = 5000;
        world.getWorldInfo()
            .incrementTotalWorldTime(departure);
        check(king.awakenForMission() && king.getHealth() == 1, "court awakens");
        for (int i = 0; i < 200; i++) {
            if (i == 0 || i == 107) {
                NBTTagCompound old = oldSave(king, 80000, 1 + 79999F * i / 200);
                old.setInteger("healthSchema", 7);
                // This fixture saves entity-specific NBT only. Keep the native UUID that owns the live guards.
                king.readEntityFromNBT(old);
                check(king.getHealth() == 1 + 239999F * i / 200, "king migration restores awakening clock");
            }
            check(!king.attackEntityFrom(melee(), 1), "king awakening is protected");
            tick(king);
        }
        check(
            king.getEncounterState() == EntitySilentKing.ACTIVE && king.getHealth() == BossVitality.KING,
            "court active");
        king.setHealth(0);
        check(phase(king) == 2 && king.getGuardCount() == 0, "the dormant seats do not shield the second phase");
        EntityWeaponProjectile oldShot = new EntityWeaponProjectile(world, player, WeaponKind.LM12, 6, 0, 0);
        // The chunk can unload while a challenger remains. Only the departure ends this round.
        NBTTagCompound saved = new NBTTagCompound();
        king.writeToNBT(saved);
        BattleRounds.finish(world);
        world.loadedEntityList.remove(player);
        world.playerEntities.remove(player);
        BattleRounds.finish(world);
        king = new EntitySilentKing(world);
        king.readFromNBT(saved);
        world.loadedEntityList.add(king);
        world.playerEntities.add(player);
        world.loadedEntityList.add(player);
        tick(king);
        check(
            king.getEncounterState() == EntitySilentKing.RECOVERING && phase(king) == 1
                && lock(king) == 0
                && king.getGuardCount() == 0
                && king.battleRound() == 1
                && king.getHealth() == BossVitality.KING,
            "abandoned court resets on load before the returning player can wake it");
        player.setPosition(25, 40, 0);
        tick(king);
        SceneBossSignal scene = EncounterProgress.nativeScene(world, LAKE);
        check(
            king.getEncounterState() == EntitySilentKing.RECOVERING && scene.entity == king.getEntityId()
                && scene.state == 0
                && scene.score() == 0,
            "returning behind the throne outside 24 blocks leaves the court quiet");
        player.setPosition(-24, 40, 0);
        tick(king);
        check(
            king.getEncounterState() == EntitySilentKing.AWAKENING && king.getHealth() == 1
                && EncounterProgress.nativeScene(world, LAKE).state == 1,
            "returning at 24 blocks restarts ordinary awakening");
        world.getWorldInfo()
            .incrementTotalWorldTime(world.getTotalWorldTime() + 1);
        EntityResidualOathguard fresh = null;
        for (Object raw : world.loadedEntityList) {
            if (raw instanceof EntityResidualOathguard && ((EntityResidualOathguard) raw).isEntityAlive()
                && ((EntityResidualOathguard) raw).battleOwner() == king) fresh = (EntityResidualOathguard) raw;
        }
        check(fresh != null, "next awakening owns its replacement guards");
        fresh.activateKingSummon(player);
        check(!EntityWeaponProjectile.applyDamage(fresh, 6, 0, 0, oldShot, player), "stale shot vs replacement guard");
        check(
            !fresh.acceptsShot(player, 56, 40, 0, world.getTotalWorldTime()),
            "guard shares the court launch boundary");
        check(fresh.acceptsShot(player, 0, 40, 0, world.getTotalWorldTime()), "guard accepts a current shot");
    }

    private EntityOldEcho brood(EntityOldEcho hive) {
        CombatGeometry site = new CombatGeometry(CombatGeometry.POINT, 6, 40, 0, 0, 0, 1, 0);
        check(HiveBrood.spawn(hive, player, 11, site, 0, true), "spawn and enroll a real hive guard");
        return (EntityOldEcho) world.loadedEntityList.get(world.loadedEntityList.size() - 1);
    }

    private EntityContainmentField field() throws Exception {
        EntityWeaponProjectile token = new EntityWeaponProjectile(world, player, WeaponKind.CONTAINMENT, 0, 0, 0);
        EntityContainmentField field = new EntityContainmentField(world);
        field.setPosition(0, 41, 0);
        set(field, "owner", player.getUniqueID());
        set(field, "launch", get(token, "launch"));
        return field;
    }

    private void summonRound() throws Exception {
        EntityOldEcho hive = (EntityOldEcho) boss(BossVitality.HIVE);
        hive.setBattlefield(0, 40, 0, false);
        world.loadedEntityList.add(hive);
        check(hive.attackEntityFrom(melee(), 10), "hive registered");
        EntityOldEcho original = brood(hive);
        EntityWeaponProjectile stale = new EntityWeaponProjectile(world, player, WeaponKind.LM12, 6, 0, 0);
        EntityContainmentField oldField = field();
        NBTTagCompound interrupted = new NBTTagCompound();
        original.writeToNBT(interrupted);
        player.setPosition(33, 40, 0);
        BattleRounds.finish(world);
        check(original.isDead && hive.battleRound() == 1, "old brood dismissed");
        EntityOldEcho restored = new EntityOldEcho(world);
        restored.readFromNBT(interrupted);
        check(restored.battleOwner() == null, "a late-loaded child cannot rejoin another wave");
        player.setPosition(-8, 40, 0);
        world.getWorldInfo()
            .incrementTotalWorldTime(world.getTotalWorldTime() + 1);
        EntityOldEcho child = brood(hive);
        check(!EntityWeaponProjectile.applyDamage(child, 6, 0, 0, stale, player), "stale shot vs replacement brood");
        check(
            child.acceptsShot(player, -8, 40, 0, world.getTotalWorldTime()),
            "new volley can reach replacement brood");
        Class<?>[] pulse = { EntityPlayer.class };
        invoke(oldField, "pulse", pulse, player);
        check(hive.getHealth() == hive.getMaxHealth(), "abandoned radiation field has no effect");
        invoke(field(), "pulse", pulse, player);
        check(hive.getHealth() < hive.getMaxHealth(), "a stale pulse cannot claim the new field's target");
        EchoCombatProjectile.fire(hive, 0, 41, 0, -8, 41, 0, 1, 6, 2, 0, 3);
        EchoCombatProjectile bolt = (EchoCombatProjectile) world.loadedEntityList
            .get(world.loadedEntityList.size() - 1);
        world.loadedEntityList.remove(hive);
        bolt.onUpdate();
        check(bolt.isDead && !bolt.hasExploded(), "an unloaded owner cannot keep an old projectile alive");
    }

    private void legacyRounds() throws Exception {
        for (int health : HEALTH) {
            player.setPosition(-8, 40, 0);
            EntityEncounterBase first = boss(health);
            first.setHealth(health - 90);
            NBTTagCompound old = save(first);
            player.setPosition(90, 40, 0);
            old.removeTag("battlefield");
            old.removeTag("battleActive");
            old.removeTag("battleRound");
            old.removeTag("battleResetAt");
            if (first instanceof EntityOldEcho echo && echo.getKind()
                .isHeavy()) {
                EntityEncounterBase free = reload(first, old);
                world.loadedEntityList.add(free);
                free.onLivingUpdate();
                BattleRounds.finish(world);
                check(!free.hasBattlefield() && free.battleRound() == 0 && free.getHealth() < health, "unbound boss");
                world.loadedEntityList.remove(free);
                old.setString("encounter", "echo:r7:fixture");
                old.setInteger("industrialBossStage", 2);
            }
            EntityEncounterBase loaded = reload(first, old);
            if (loaded instanceof EntityOldEcho echo && echo.isFinalBattle()) echo.setBattlefield(0, 40, 0, false);
            world.loadedEntityList.add(loaded);
            check(loaded.getHealth() == health - 90, "NBT read alone must preserve a live fight");
            if (loaded instanceof EntitySilentKing) tick(loaded);
            else loaded.onLivingUpdate();
            BattleRounds.finish(world);
            check(loaded.battleRound() == 1 && loaded.getHealth() == health, "empty pre-boundary round " + health);
            world.loadedEntityList.remove(loaded);
        }
        EntityOldEcho observer = new EntityOldEcho(world);
        observer.initializeEcho(EchoKind.DO02, ObserverCombat.PREFIX + "birth", 0, 46, 0, false);
        observer.setBattlefield(0, 40, 0, false);
        for (int i = 0; i < EntityOldEcho.DEMONSTRATION_BIRTH_TICKS; i++) observer.onLivingUpdate();
        check(
            !observer.awakening() && save(observer).getInteger("observerResistance") == 0,
            "birth finishes without spending resistance time");
    }

    private void projectileRim() throws Exception {
        EntityOldEcho hive = (EntityOldEcho) boss(BossVitality.HIVE);
        hive.setBattlefield(0, 40, 0, false);
        world.loadedEntityList.add(hive);
        set(EntityLivingBase.class, player, "activePotionsMap", new java.util.HashMap<>());
        for (double x : new double[] { 31.8, 32.1 }) {
            player.setPosition(x, 40, 0);
            float before = player.received;
            check(EchoCombatProjectile.fireTracked(hive, 31.1, 41, 0, 33, 41, 0, 1.1, 6, 2, 0, 3), "rim projectile");
            EchoCombatProjectile bolt = (EchoCombatProjectile) world.loadedEntityList
                .get(world.loadedEntityList.size() - 1);
            bolt.onUpdate();
            check(
                x < 32 ? bolt.hasExploded() && bolt.posX < 32 && player.received > before
                    : bolt.isDead && !bolt.hasExploded() && player.received == before,
                "a crossing segment hits only on the inner side of the boundary");
        }
    }

    private void industrialTimers() throws Exception {
        for (int max : new int[] { BossVitality.FOUNDRY, BossVitality.HIVE }) {
            EntityOldEcho owner = (EntityOldEcho) boss(max);
            boolean hive = max == BossVitality.HIVE;
            int last = hive ? 14 : 11;
            String timer = hive ? "industrialSkillCooldown10" : "industrialBonesCooldown";
            int limit = hive ? HiveClock.CHORUS_DELAY : 600;
            for (int ticks : new int[] { Integer.MIN_VALUE, 0, 640, 641, 1200, 2399, 2400, Integer.MAX_VALUE }) {
                NBTTagCompound tag = save(owner);
                tag.setInteger(timer, ticks);
                tag.setInteger("echoAnnouncedSkill", last);
                EntityOldEcho next = (EntityOldEcho) reload(owner, tag);
                check(
                    save(next).getInteger(timer) == Math.max(0, Math.min(limit, ticks)),
                    "stored long cooldown " + ticks);
                check(next.getAnnouncedSkill() == last, "don't alias a reserved slot to an older attack");
                tag.setInteger("echoAnnouncedSkill", last + 1);
                check(((EntityOldEcho) reload(owner, tag)).getAnnouncedSkill() == 0, "invalid slot should be silent");
            }
        }
    }

    private void industrialReentry() throws Exception {
        for (int health : new int[] { BossVitality.FOUNDRY, BossVitality.HIVE }) {
            EntityOldEcho echo = (EntityOldEcho) boss(health);
            echo.setBattlefield(0, 40, 0, false);
            world.loadedEntityList.add(echo);
            for (int round = 1; round <= 3; round++) {
                player.setPosition(-8, 40, 0);
                check(echo.attackEntityFrom(melee(), 10), "same entity accepts the returning team");
                for (int i = 1; i < 50; i++) echo.onLivingUpdate();
                check(echo.getSkillId() == 0, "opening delay must survive a team change");
                echo.onLivingUpdate();
                check(
                    echo.getSkillId() > 0 && save(echo).getInteger("industrialCombatSerial") == round,
                    "the first warning after a wipe must follow the previous sequence");
                player.setPosition(33, 40, 0);
                BattleRounds.finish(world);
                check(echo.battleRound() == round && echo.getSkillId() == 0, "abort the current warning");
            }
            world.loadedEntityList.remove(echo);
        }
    }

    private void archiveRound(boolean court) throws Exception {
        double homeX = court ? .5 : 5.5, homeY = court ? 68 : 46.25;
        EntityOldEcho echo = new EntityOldEcho(world);
        echo.initializeEcho(
            court ? EchoKind.DO01 : EchoKind.DO02,
            (court ? ObserverCombat.COURT_PREFIX : ObserverCombat.PREFIX) + "arena",
            homeX,
            homeY,
            .5,
            false);
        echo.setBattlefield(.5, 40, .5, true);
        echo.getDataWatcher()
            .updateObject(28, EntityOldEcho.DEMONSTRATION_BIRTH_TICKS);
        world.loadedEntityList.add(echo);
        check(echo.attackEntityFrom(melee(), 90), "archive round active");
        echo.setPosition(homeX - 2, homeY, 3);
        if (!court) echo.restoreReactorScar();
        player.setHealth(0);
        BattleRounds.finish(world);
        check(
            echo.getDistanceSq(homeX, homeY, .5) == 0 && echo.getHealth() == echo.getMaxHealth()
                && echo.battleRound() == 1
                && (court || echo.hasReactorScar()),
            "wipe returns the boss to its own home");
        player.setHealth(100);
        world.getWorldInfo()
            .incrementTotalWorldTime(2);
        check(echo.attackEntityFrom(melee(), 90), "restart after a wipe");
        echo.setPosition(homeX + 1, homeY, 2);
        NBTTagCompound chunk = new NBTTagCompound();
        echo.writeToNBT(chunk);
        world.loadedEntityList.remove(echo);
        player.setPosition(36.51, 40, .5);
        BattleRounds.finish(world);
        BattleRounds active = (BattleRounds) invoke(
            BattleRounds.class,
            null,
            "get",
            new Class<?>[] { World.class },
            world);
        NBTTagCompound state = new NBTTagCompound();
        active.writeToNBT(state);
        BattleRounds restored = new BattleRounds("gtsr.battleRounds");
        restored.readFromNBT(state);
        world.perWorldStorage.setData("gtsr.battleRounds", restored);
        check(((java.util.Map<?, ?>) get(restored, "rounds")).isEmpty(), "deferred resets leave the active tick list");
        EntityOldEcho returned = new EntityOldEcho(world);
        returned.readFromNBT(chunk);
        world.loadedEntityList.add(returned);
        player.setPosition(-8, 40, 0);
        check(!returned.acceptsShot(player, 0, 40, 0, 2), "pending reset precedes delayed gravity or radiation");
        check(
            returned.battleRound() == 2 && returned.getDistanceSq(homeX, homeY, .5) == 0
                && returned.getHealth() == returned.getMaxHealth()
                && returned.battlefieldY() == 40
                && returned.battlefieldRadius() == 36,
            "lost fight survives both chunk and world reload");
    }

    private void foundryTravel() throws Exception {
        EntityOldEcho boss = (EntityOldEcho) boss(BossVitality.FOUNDRY);
        boss.setBattlefield(0, 40, 0, false);
        world.loadedEntityList.add(boss);
        check(Math.abs(boss.arenaTravel(1, 0, 18) - 18) < 1E-6, "clear runway");
        set(world, "pit", true);
        check(boss.arenaTravel(1, 0, 18) == 0 && !boss.arenaStep(.6, 0, 23), "unsupported forefoot");
        EntityOldEcho free = (EntityOldEcho) boss(BossVitality.FOUNDRY);
        check(free.arenaStep(.6, 0, 23), "unbound bosses retain the original central footing rule");
        set(world, "pit", false);
        set(world, "missingNeighbor", true);
        check(!boss.arenaStep(.6, 0, 23), "unloaded back corner");
        boss.setPosition(7, 40, 0);
        check(!boss.arenaStep(-.6, 0, 23) && boss.arenaTravel(-1, 0, 18) == 0, "unloaded shoulder only");
        set(world, "missingNeighbor", false);
        boss.setPosition(22.5, 40, 0);
        boss.moveEntity(2, 0, 0);
        check(
            boss.posX == 22.5 && boss.arenaStep(-.6, 0, 23),
            "push stops at travel limit, inward movement remains legal");
        boss.setPosition(15.8, 40, 15.8);
        check(!boss.arenaStep(.4, .4, 23), "the far shoulder must stay on the field");
        boss.setPosition(27, 40, 0);
        check(!boss.arenaStep(.6, 0, 23) && boss.arenaStep(-.6, 0, 23), "an old outlying body can only retreat");
    }

    private void sightline() throws Exception {
        player.setPosition(8, 40, 0);
        for (int health : HEALTH) {
            EntityEncounterBase actor = boss(health);
            actor.setPosition(-18, 40, 0);
            set(world, "missingNeighbor", true);
            if (actor instanceof EntityOldEcho echo) {
                check(echo.canEntityBeSeen(player), "unbound sight keeps the native ray");
                echo.setBattlefield(0, 40, 0, false);
            }
            set(world, "forbidMissingReads", true);
            check(!actor.canEntityBeSeen(player), "loaded endpoints do not span a missing chunk " + health);
            if (actor instanceof EntityOldEcho echo) {
                if (echo.getKind()
                    .isHeavy()) check(invoke(echo, "acquire", NO_ARGS) == null, "no blind acquisition");
                else check(!ObserverCombat.attacker(echo, player), "no attack through missing terrain");
            }
            set(world, "forbidMissingReads", false);
            set(world, "missingNeighbor", false);
            check(actor.canEntityBeSeen(player), "sight returns when the intervening chunk loads");
            set(world, "wall", true);
            check(!actor.canEntityBeSeen(player), "native block occlusion still applies");
            set(world, "wall", false);
        }
    }

    private void fieldRound(int maximum) throws Exception {
        EntityOldEcho echo = (EntityOldEcho) boss(maximum);
        world.loadedEntityList.add(echo);
        echo.setBattlefield(0, 40, 0, false);
        int radius = echo.isFinalBattle() ? 26 : 32;
        check(echo.battlefieldContains(-radius, 39, 0) && echo.battlefieldContains(0, 45, radius), "rim and jump");
        check(
            !echo.battlefieldContains(radius + .01, 40, 0) && !echo.battlefieldContains(0, 38.99, 0)
                && !echo.battlefieldContains(0, 45.01, 0),
            "bound the player's feet in all three axes");
        player.setPosition(-radius - .01, 40, 0);
        check(!echo.attackEntityFrom(melee(), 90) && echo.getHealth() == maximum, "reject outside attack");
        EntityOldEcho pet = new EntityOldEcho(world);
        pet.initializeEcho(EchoKind.DR01, "", 1, 40, 0, false);
        world.loadedEntityList.add(pet);
        DamageSource proxy = DamageSource.causeMobDamage(pet);
        check(
            !echo.canBeCollidedWith() && echo.isEntityInvulnerable() && !echo.attackEntityFrom(proxy, 90),
            "a pet alone cannot wake the boss");
        if (echo.isFinalBattle()) {
            echo.setBattlefield(0, 40, 0, true);
            check(echo.battlefieldContains(36, 40, 0) && !echo.battlefieldContains(36.01, 40, 0), "expanded rim");
        }
        player.setPosition(-8, 40, 0);
        check(
            !echo.attackEntityFrom(proxy, 90)
                && !echo.attackEntityFrom(new EntityDamageSourceIndirect("pet", pet, player), 90),
            "neither a mob nor an owner-attributed pet can fight for a player");
        check(echo.attackEntityFrom(melee(), 90), "real challenge starts a round");
        echo.setTarget(pet);
        echo.setAttackTarget(pet);
        echo.setRevengeTarget(pet);
        check(
            echo.getAttackTarget() == player && echo.getAITarget() != pet
                && echo.getEntityToAttack() != pet
                && echo.canBeCollidedWith(),
            "even a forced mob target cannot displace the player");
        player.setPosition(100, 40, 0);
        float before = echo.getHealth();
        echo.setHealth(0);
        check(
            echo.getHealth() == before && !echo.canBeCollidedWith()
                && echo.isEntityInvulnerable()
                && !echo.attackEntityFrom(new DamageSource("nuke").setExplosion(), maximum),
            "last departure protects health before world END");
        player.setPosition(-8, 40, 0);
        echo.setHealth(0);
        check(phase(echo) == 2 && lock(echo) > 0, "leave during a phase lock");
        Challenger other = allocate(Challenger.class);
        other.init(world);
        world.playerEntities.add(other);
        player.setPosition(100, 40, 0);
        set(world, "wall", true);
        BattleRounds.finish(world);
        check(phase(echo) == 2 && echo.battleRound() == 0, "the last challenger is behind a wall");
        echo.setPosition(3, 40, 1);
        echo.setFire(5);
        echo.addPotionEffect(new PotionEffect(Potion.weakness.id, 100, 0));
        echo.setAbsorptionAmount(3);
        other.capabilities.disableDamage = true;
        BattleRounds.finish(world);
        check(
            phase(echo) == 1 && echo.getHealth() == maximum
                && lock(echo) == 0
                && echo.battleRound() == 1
                && echo.getSkillId() == 0
                && echo.getDistanceSq(0, 40, 0) == 0,
            "one immediate reset across all phases");
        check(
            !echo.isBurning() && !echo.isPotionActive(Potion.weakness) && echo.getAbsorptionAmount() == 0,
            "abandoned round left a timed combat effect");
        check(
            echo.getEncounterState() == EntityOldEcho.IDLE && echo.getAttackTarget() == null
                && echo.getAITarget() == null
                && echo.isEntityInvulnerable()
                && !echo.canBeCollidedWith()
                && !echo.attackEntityFrom(proxy, 90),
            "a pet cannot target or restart an abandoned round");
        for (int i = 0; i < 208; i++) {
            echo.onLivingUpdate();
            BattleRounds.finish(world);
        }
        check(echo.battleRound() == 1, "empty field does not repeat a reset");
        NBTTagCompound empty = save(echo);
        if (echo.getKind()
            .isHeavy())
            check(empty.getInteger("industrialCombatCooldown") == 50, "a waiting boss keeps its full opening delay");
        if (echo.isObserverBattle()) check(
            empty.getInteger("observerResistance") == 0 && !echo.resistsConvulsion(),
            "empty arena advanced resistance");
        other.capabilities.disableDamage = false;
        check(!echo.acceptsShot(other, 0, 40, 0, world.getTotalWorldTime()), "old shot cannot follow new round");
        world.getWorldInfo()
            .incrementTotalWorldTime(world.getTotalWorldTime() + 1);
        check(echo.acceptsShot(other, 0, 40, 0, world.getTotalWorldTime()), "next round permits a fresh shot");
        check(!echo.acceptsShot(other, 37, 40, 0, world.getTotalWorldTime()), "shooter crossing the rim after firing");
    }

    private void courtUnderpass() throws Exception {
        int ax = 16, az = -16, y0 = 72, height = 133;
        String id = ForgottenLakeEncounterStructure.encounterId(world, ax, az);
        ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(world);
        data.registerLayout(id, 4);
        data.registerBounds(id, ax, az, y0, y0 + height + 16, 160);
        for (int i = 0; i < 32; i++) data.guardDied(id, i);
        check(data.kingReady(id), "all eight rooms cleared before testing the underpass");
        int[] t = ForgottenLakeEncounterStructure.throne(ax, az, y0, height);
        EntitySilentKing king = new EntitySilentKing(world);
        king.initialize(id, -1, t[0] + .5, t[1], t[2] + .5);
        king.setHomeYaw(ForgottenLakeEncounterStructure.KING_YAW);
        world.loadedEntityList.add(king);

        // At height 133 the west spiral landing passes inside the 24-block sphere below the sealed deck.
        player.setPosition(king.posX - 23, t[1] - 5, king.posZ);
        tick(king);
        check(king.getEncounterState() == EntitySilentKing.DORMANT, "west underpass cannot wake the king");
        check(
            king.battlefieldContains(ax - 32, t[1], az) && !king.battlefieldContains(ax - 32.01, t[1], az)
                && king.battlefieldContains(ax + 8.99, t[1], az)
                && !king.battlefieldContains(ax + 9, t[1], az)
                && !king.battlefieldContains(ax - 32, t[1], az + 27),
            "the active wing excludes the west gate, curved corners and sealed treasury");
        player.setPosition(king.posX - 24, t[1], king.posZ);
        tick(king);
        check(king.getEncounterState() == EntitySilentKing.AWAKENING, "west deck wakes the king at 24 blocks");
        for (int i = 0; i < EntitySilentKing.AWAKENING_TICKS; i++) tick(king);
        check(king.getEncounterState() == EntitySilentKing.ACTIVE, "court active above the spiral");

        Challenger below = allocate(Challenger.class);
        below.init(world);
        below.setPosition(king.posX + 24, t[1] - 5, king.posZ);
        world.playerEntities.add(below);
        world.loadedEntityList.add(below);
        // Keep the lower player closer. Observe the first lock after the rear timer would have expired.
        player.setPosition(king.posX - 32, t[1], king.posZ);
        set(king, "nextSkill", 201);
        for (int i = 0; i < 201; i++) tick(king);
        check(
            save(king).getTagList("rearTicks", 10)
                .tagCount() == 0 && !king.isCondemned(below) && !king.isEnraged(),
            "east underpass never accrues rear time");
        Set<?> warned = ((java.util.Map<?, ?>) get(king, "audience")).keySet();
        check(
            king.getSkillId() != 0 && (double) get(king, "echoX") == player.posX
                && warned.contains(player)
                && !warned.contains(below),
            "only the challenger on the deck is targeted and warned");
        below.setPosition(king.posX + 7, t[1], king.posZ);
        tick(king);
        NBTTagList rear = save(king).getTagList("rearTicks", 10);
        check(
            rear.tagCount() == 1 && rear.getCompoundTagAt(0)
                .getInteger("ticks") == 1,
            "first tick on the east deck starts the rear timer");
    }

    private void shield() throws Exception {
        EntitySilentKing king = (EntitySilentKing) boss(BossVitality.KING);
        NBTTagCompound n = save(king);
        n.setFloat("HealF", BossVitality.KING / 4F);
        n.setInteger("kingPhase", 4);
        n.setInteger("lockTicks", Integer.MAX_VALUE);
        n.setInteger("royalDecree", 2);
        long all = (1L << RoyalTechniques.SEATS) - 1;
        n.setLong("royalDeadSeats", all ^ 1);
        king = (EntitySilentKing) reload(king, n);
        check(lock(king) == 60 && king.getGuardCount() == 1, "one remaining seat across a bounded transition");
        for (int i = 0; i < 60; i++) tick(king);
        check(!king.attackEntityFrom(melee(), 10), "the missing guard must not count as a death");
        n = save(king);
        n.setInteger("guardWaveTicks", Integer.MAX_VALUE);
        king = (EntitySilentKing) reload(king, n);
        tick(king);
        check(king.getGuardCount() == 1 && king.isEntityInvulnerable(), "an obsolete age cannot expire protection");
        n = save(king);
        n.setLong("royalDeadSeats", all);
        king = (EntitySilentKing) reload(king, n);
        check(king.getGuardCount() == 0 && !king.isEntityInvulnerable(), "only the last death breaks protection");
    }

    private void kingRiposte() throws Exception {
        EntitySilentKing king = (EntitySilentKing) boss(BossVitality.KING);
        for (int stage = 1; stage < 3; stage++) {
            king.setHealth(0);
            for (int i = 0; i < 60; i++) tick(king);
        }
        player.setPosition(-14, 40, 0);
        invoke(
            king,
            "beginSkill",
            new Class<?>[] { int.class, EntityPlayer.class },
            EntitySilentKing.SKILL_CROWN,
            player);
        for (int i = 0; i < 80; i++) tick(king);
        player.setPosition(-4, 40, 0);
        for (int i = 80; i < 124; i++) tick(king);
        check(king.isExposed(), "sidestep opens a melee counter");
        projectileDuringExposure(king);
        king.hurtResistantTime = 0;
        float hp = king.getHealth();
        check(
            king.attackEntityFrom(melee(), 1) && hp - king.getHealth() > 1000 && !king.isExposed(),
            "armor mitigates the successful melee counter");
        king.hurtResistantTime = 0;
        hp = king.getHealth();
        check(king.attackEntityFrom(melee(), 1) && hp - king.getHealth() <= 1, "counter consumed once");
    }

    private void projectileDuringExposure(EntitySilentKing king) {
        float hp = king.getHealth();
        check(
            king.attackEntityFrom(bolt(), 10000) && hp - king.getHealth() <= 20 && king.isExposed(),
            "indirect attacks do not consume the melee counter");
    }

    private void bones() throws Exception {
        EntityEncounterBase echo = boss(BossVitality.FOUNDRY);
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
        for (int maximum : HEALTH) {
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
            if (boss.getMaxHealth() == BossVitality.FOUNDRY) {
                check(
                    !boss.attackEntityFrom(bolt(), 10000000F) && boss.getHealth() == before && hook.calls == 0,
                    "the foundry rejects arrows even before its armor indicator");
                return;
            }
            DamageSource impact = bolt();
            check(boss.attackEntityFrom(impact, 10000000F), "indirect attack accepted");
            boss.hurtResistantTime = 0;
            check(!boss.attackEntityFrom(impact.setDamageBypassesArmor(), 10000000F), "same bolt already spent");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(hook);
        }
        check(hook.calls == 1 && hook.seen <= 20, "ranged cap before Forge");
        check(before - boss.getHealth() == 20, "ranged cap after Forge " + before + "/" + boss.getHealth());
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

        private net.minecraft.scoreboard.ScorePlayerTeam team;

        @Override
        public net.minecraft.scoreboard.Team getTeam() {
            return team;
        }

        private int verdicts;
        private float received;

        @Override
        public boolean attackEntityFrom(DamageSource source, float value) {
            received += value;
            return true;
        }

        @Override
        public void onDeath(DamageSource source) {
            check(getHealth() == 0 && "gtsr.verdict".equals(source.getDamageType()), "court execution");
            verdicts++;
        }

        private Challenger() {
            super(null, null);
        }

        private void init(World world) throws Exception {
            worldObj = world;
            entityUniqueID = UUID.randomUUID();
            dataWatcher = new DataWatcher(this);
            dataWatcher.addObject(0, (byte) 0);
            dataWatcher.addObject(6, 100F);
            set(EntityLivingBase.class, this, "activePotionsMap", new java.util.HashMap<>());
            getAttributeMap().registerAttribute(SharedMonsterAttributes.movementSpeed)
                .setBaseValue(.1);
            getAttributeMap().registerAttribute(SharedMonsterAttributes.maxHealth)
                .setBaseValue(100);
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
