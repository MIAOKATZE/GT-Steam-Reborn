// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Random;
import java.util.UUID;

import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.ai.attributes.RangedAttribute;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.CombatTracker;
import net.minecraft.util.DamageSource;
import net.minecraft.util.FoodStats;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;

import com.miaokatze.gtsr.client.encounter.RoyalSkillVisual;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/**
 * Isolated contracts against actual patched MC damage, attributes and potion lifecycle. Unsafe bypasses only
 * world/player
 * construction; the attack adapter omits unrelated death/knockback/network work. No client or complete game is started.
 */
public final class BossCombatContracts {

    private BossCombatContracts() {}

    public static void main(String[] args) throws Exception {
        // Reuse the existing test bootstrap rather than a second copy of FML/MC initialization.
        Class<?> bootstrap = Class.forName("com.miaokatze.gtsr.compat.gtnl.GtnlNativeBootstrap");
        if (!(Boolean) invoke(
            bootstrap,
            null,
            "enter",
            new Class<?>[] { String.class, String[].class },
            EventBootstrap.class.getName(),
            args)) return;
        for (Class<?> type : Arrays.asList(EntityPlayer.class, Potion.class, AttributeModifier.class))
            System.out.println(
                "BOSS ORACLE " + type.getName()
                    + "="
                    + type.getProtectionDomain()
                        .getCodeSource());
        LifeDisintegrationPotion potion = LifeDisintegrationPotion.register(31);
        for (int invalid : new int[] { -1, potion.id, 256 }) {
            try {
                ObservationTerminationPotion.register(invalid);
                throw new AssertionError("Accepted occupied or out-of-range potion ID " + invalid);
            } catch (IllegalStateException expected) {
                check(ObservationTerminationPotion.instance() == null, "rejected ID leaves no new potion");
            }
        }
        ObservationTerminationPotion terminal = ObservationTerminationPotion.register(30);
        PlayerHealthPotion.registerEvents();
        check(Potion.potionTypes[potion.id] == potion && potion.isBadEffect(), "registered real harmful Potion");
        check(
            Potion.potionTypes[terminal.id] == terminal && terminal.isBadEffect()
                && "potion.gtsr.observationTermination".equals(terminal.getName())
                && ObservationTerminationPotion.register(30) == terminal,
            "independent harmful potion has a stable slot and name");
        timing();
        com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoSquadContracts.verify();
        com.miaokatze.gtsr.common.dimension.prosperity.echo.EndgameCombatContracts.verify();
        com.miaokatze.gtsr.common.dimension.prosperity.echo.BossSkillContracts.verify();
        com.miaokatze.gtsr.client.echo.BossFieldContracts.verify();
        scopeAndDamage(potion);
        lifecycle(potion);
        rejectionAndAbsorption(potion);
        eclipse(terminal);
        LakeSourceContracts.verify();
        com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterAdmissionContracts.verify();
        System.out.println("BOSS CONTRACT PASS checks=" + checks() + " scope=isolated-patched-MC-no-game");
    }

    private static void timing() {
        equal(
            RoyalTechniques.impact(EntitySilentKing.SKILL_CROWN, 0),
            EntitySilentKing.METEOR_IMPACT_TICKS,
            "meteor impact");
        equal(9.2, RoyalSkillVisual.meteorHeight(113), "the crown stays above the arena until the release");
        equal(7.2925, RoyalSkillVisual.meteorHeight(118.5), "midpoint follows a quadratic fall");
        equal(1.57, RoyalSkillVisual.meteorHeight(124), "buried rim at server impact");
        equal(1.57, RoyalSkillVisual.meteorHeight(150), "no second strike in recovery");
    }

    private static void scopeAndDamage(LifeDisintegrationPotion potion) throws Exception {
        EntitySilentKing king = (EntitySilentKing) allocate(EntitySilentKing.class);
        check(BossCombatEffects.isBoss(king), "silent king included");
        check(!BossCombatEffects.isBoss(null), "null excluded");
        for (EchoKind kind : EchoKind.values()) {
            EchoAttacker echo = (EchoAttacker) allocate(EchoAttacker.class);
            echo.kind = kind;
            boolean expected = kind == EchoKind.DC02 || kind == EchoKind.DC08;
            check(BossCombatEffects.isBoss(echo) == expected, "story apparition and non-boss exclusion " + kind);
            echo.battle = true;
            expected |= kind == EchoKind.DO02 || kind == EchoKind.DO01;
            check(BossCombatEffects.isBoss(echo) == expected, "exact boss roster " + kind);
            FixturePlayer target = player();
            check(BossCombatEffects.hit(echo, target, DamageSource.generic, 2), "physical accepted " + kind);
            equal(expected ? 94 : 98, target.getHealth(), "physical multiplier " + kind);
            check(target.isPotionActive(potion) == expected, "potion restricted to five bosses " + kind);
        }
        FixturePlayer target = player();
        check(BossCombatEffects.hit(king, target, DamageSource.magic, 3), "magic accepted");
        equal(94, target.getHealth(), "magic multiplier two, not physical three");
        equal(94, target.getMaxHealth(), "snapshot is HP after actual damage");
        equal(
            60,
            target.getActivePotionEffect(potion)
                .getDuration(),
            "real Potion has 60 ticks");
        check(target.lastSource == DamageSource.magic, "damage source identity retained");
        king.worldObj = target.worldObj;
        for (EnumDifficulty difficulty : EnumDifficulty.values()) {
            king.worldObj.difficultySetting = difficulty;
            DamageSource physical = BossCombatEffects.physical(king);
            DamageSource arcane = BossCombatEffects.indirectMagic(king);
            check(
                DamageSource.causeMobDamage(king)
                    .isDifficultyScaled(),
                "vanilla mob still scaled");
            check(
                physical.isDifficultyScaled() == (difficulty == EnumDifficulty.PEACEFUL)
                    && arcane.isDifficultyScaled() == (difficulty == EnumDifficulty.PEACEFUL),
                "authored damage " + difficulty);
            check(
                physical.getEntity() == king && !physical.isMagicDamage() && !physical.isUnblockable(),
                "mob attribution");
            check(
                arcane.getEntity() == king && arcane.getSourceOfDamage() == king
                    && arcane.isMagicDamage()
                    && arcane.isUnblockable(),
                "indirect attribution");
        }
        FixturePlayer authored = player();
        check(BossCombatEffects.hitFinal(king, authored, BossCombatEffects.physical(king), 39), "accepted book hit");
        equal(61, authored.getHealth(), "no second mob multiplier");
        check(BossCombatEffects.hitFinal(king, authored, BossCombatEffects.indirectMagic(king), 20), "accepted spell");
        equal(41, authored.getHealth(), "no second spell multiplier");
    }

    private static void lifecycle(LifeDisintegrationPotion potion) throws Exception {
        FixturePlayer target = player();
        IAttributeInstance health = target.getEntityAttribute(SharedMonsterAttributes.maxHealth);
        AttributeModifier flat = modifier(1, 20, 0), base = modifier(2, .5, 1), total = modifier(3, .25, 2);
        health.applyModifier(flat);
        health.applyModifier(base);
        health.applyModifier(total);
        equal(225, target.getMaxHealth(), "native operation zero/one/two modifiers");
        target.setHealth(190);
        check(hit(target, DamageSource.generic, 10), "first boss hit");
        equal(160, target.getHealth(), "HP snapshot after tripled physical damage");
        equal(160, target.getMaxHealth(), "cap includes existing multiplicative max-health modifiers");
        equal(100, health.getBaseValue(), "base max-health remains intact");
        check(
            health.getModifier(flat.getID()) == flat && health.getModifier(base.getID()) == base
                && health.getModifier(total.getID()) == total,
            "other modifiers preserved by identity");
        target.heal(100);
        equal(160, target.getHealth(), "healing cannot pass locked HP");
        tick(target, 35);
        equal(
            25,
            target.getActivePotionEffect(potion)
                .getDuration(),
            "native Potion ticks elapsed");
        check(hit(target, DamageSource.magic, 5), "repeat hit accepted");
        equal(150, target.getHealth(), "repeat snapshots new current HP");
        equal(150, target.getMaxHealth(), "repeat replaces old cap");
        equal(
            60,
            target.getActivePotionEffect(potion)
                .getDuration(),
            "repeat resets complete 60 ticks");
        check(
            health.func_111122_c()
                .size() == 4,
            "refresh has exactly one extra max-health modifier");
        AttributeModifier later = modifier(4, 40, 0);
        health.applyModifier(later);
        tick(target, 1);
        equal(150, target.getMaxHealth(), "later max-health modifier cannot raise the cap");
        health.removeModifier(total);
        tick(target, 1);
        equal(150, target.getMaxHealth(), "removed max-health modifier retains snapshot");
        tick(target, 57);
        check(target.isPotionActive(potion), "cap remains through tick 59");
        equal(
            1,
            target.getActivePotionEffect(potion)
                .getDuration(),
            "one tick before expiry");
        tick(target, 1);
        check(!target.isPotionActive(potion), "native Potion expires exactly on tick 60");
        equal(240, target.getMaxHealth(), "expiry restores current external modifiers");
        equal(150, target.getHealth(), "expiry grants no free healing");
        check(
            health.func_111122_c()
                .size() == 3,
            "expiry removes only cap modifier");
        check(hit(target, DamageSource.magic, 5), "can apply again after expiry");
        target.removePotionEffect(potion.id);
        equal(240, target.getMaxHealth(), "explicit removal restores maximum immediately");
        equal(140, target.getHealth(), "explicit removal preserves damaged HP");
        check(
            health.func_111122_c()
                .size() == 3,
            "explicit removal leaves no stale cap");
    }

    private static void rejectionAndAbsorption(LifeDisintegrationPotion potion) throws Exception {
        FixturePlayer denied = player();
        denied.reject = true;
        check(!hit(denied, DamageSource.generic, 3), "original rejection return preserved");
        check(!denied.isPotionActive(potion), "rejected hit does not apply potion");
        FixturePlayer absorbed = player();
        absorbed.setAbsorptionAmount(20);
        check(hit(absorbed, DamageSource.generic, 3), "fully absorbed native damage still accepted");
        equal(100, absorbed.getHealth(), "absorption preserves real HP");
        equal(11, absorbed.getAbsorptionAmount(), "native absorption charged tripled damage");
        check(!absorbed.isPotionActive(potion), "accepted without HP decrease does not apply potion");
        absorbed.setAbsorptionAmount(2);
        check(hit(absorbed, DamageSource.magic, 3), "partial absorption accepted");
        equal(96, absorbed.getHealth(), "partial absorption snapshot uses final HP");
        equal(96, absorbed.getMaxHealth(), "partial absorption cap uses final HP");
        tick(absorbed, 10);
        absorbed.setAbsorptionAmount(20);
        hit(absorbed, DamageSource.magic, 1);
        equal(
            50,
            absorbed.getActivePotionEffect(potion)
                .getDuration(),
            "no-HP repeat does not reset duration");
        HurtCancellation cancellation = new HurtCancellation();
        MinecraftForge.EVENT_BUS.register(cancellation);
        try {
            FixturePlayer canceled = player();
            cancellation.target = canceled;
            check(hit(canceled, DamageSource.generic, 3), "native LivingHurt cancellation may retain accepted=true");
            equal(100, canceled.getHealth(), "real Forge cancellation prevents HP damage");
            check(!canceled.isPotionActive(potion), "canceled actual damage does not apply potion");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(cancellation);
        }
        FixturePlayer dead = player();
        check(hit(dead, DamageSource.generic, 50), "lethal hit accepted");
        equal(0, dead.getHealth(), "native health clamps lethal damage to zero");
        check(!dead.isPotionActive(potion), "lethal hit does not attach stale potion");
        FixturePlayer fractional = player();
        fractional.setHealth(3.5F);
        check(hit(fractional, DamageSource.generic, 1), "sub-one surviving hit accepted");
        equal(.5, fractional.getHealth(), "fractional HP snapshot");
        equal(.5, fractional.getMaxHealth(), "GTNH native max-health permits a fractional cap");
        fractional.heal(10);
        equal(.5, fractional.getHealth(), "real Forge healing event enforces fractional cap");
        tick(fractional, 60);
        fractional.heal(10);
        equal(10.5, fractional.getHealth(), "fractional healing restriction ends with real Potion expiry");
        // A bounded native RangedAttribute fixture also covers packs retaining vanilla's minimum of one.
        Field minimum = com.miaokatze.gtsr.ContractSupport.field(RangedAttribute.class, "minimumValue");
        double originalMinimum = minimum.getDouble(SharedMonsterAttributes.maxHealth);
        try {
            minimum.setDouble(SharedMonsterAttributes.maxHealth, 1D);
            FixturePlayer bounded = player();
            bounded.setHealth(3.5F);
            hit(bounded, DamageSource.generic, 1);
            equal(1, bounded.getMaxHealth(), "minimum-one native attribute clamp fixture");
            bounded.heal(10);
            equal(.5, bounded.getHealth(), "real healing event enforces cap below attribute lower bound");
        } finally {
            minimum.setDouble(SharedMonsterAttributes.maxHealth, originalMinimum);
        }
    }

    private static void eclipse(ObservationTerminationPotion potion) throws Exception {
        EchoAttacker observer = (EchoAttacker) allocate(EchoAttacker.class);
        observer.kind = EchoKind.DO02;
        FixturePlayer target = player();
        observer.worldObj = target.worldObj;
        check(!BossCombatEffects.hitEclipse(observer, target, 5), "story observer cannot inflict eclipse");
        observer.battle = true;
        for (int beat = 0; beat < ObserverClock.count(ObserverClock.ECLIPSE, 4); beat++) {
            FixturePlayer victim = player();
            IAttributeInstance health = victim.getEntityAttribute(SharedMonsterAttributes.maxHealth);
            health.applyModifier(modifier(1, 20, 0));
            health.applyModifier(modifier(2, .5, 1));
            AttributeModifier total = modifier(3, .25, 2);
            health.applyModifier(total);
            victim.setHealth(225);
            hit(victim, DamageSource.magic, 1);
            int damage = ObserverClock.amount(ObserverClock.ECLIPSE, beat);
            check(BossCombatEffects.hitEclipse(observer, victim, damage), "eclipse contact " + beat);
            equal(1, victim.getMaxHealth(), "eclipse supersedes ordinary wound and gear");
            equal(1, victim.getHealth(), "surviving HP clamped on contact");
            PotionEffect effect = victim.getActivePotionEffect(potion);
            check(effect.getAmplifier() == 0 && effect.getDuration() == 600, "thirty-second eclipse");
            check(victim.isPotionActive(LifeDisintegrationPotion.instance()), "ordinary wound remains active");
            health.applyModifier(modifier(4, 40, 0));
            victim.heal(10);
            equal(1, victim.getHealth(), "gear and healing cannot bypass eclipse");
            health.removeModifier(total);
            tick(victim, 23);
            equal(1, victim.getMaxHealth(), "unequipping percentage gear keeps one HP ceiling");
            hit(victim, DamageSource.magic, .125F);
            equal(1, victim.getMaxHealth(), "ordinary hit cannot reduce the eclipse ceiling");
            check(
                effect == victim.getActivePotionEffect(potion) && effect.getDuration() == 577,
                "ordinary wound cannot replace or refresh eclipse");
            check(BossCombatEffects.hitEclipse(observer, victim, .25F), "repeat eclipse");
            equal(.5, victim.getHealth(), "refresh cannot grant fractional HP");
            equal(1, victim.getMaxHealth(), "repeat eclipse keeps its fixed ceiling");
            equal(
                4,
                health.func_111122_c()
                    .size(),
                "one modifier across repeated contacts");
            tick(victim, 60);
            check(!victim.isPotionActive(LifeDisintegrationPotion.instance()), "ordinary wound expires separately");
            equal(1, victim.getMaxHealth(), "ordinary expiry preserves eclipse");
            tick(victim, 539);
            equal(1, victim.getMaxHealth(), "refresh lasts through tick 599");
            tick(victim, 1);
            equal(240, victim.getMaxHealth(), "tick 600 restores current equipment");
            equal(.5, victim.getHealth(), "expiry does not heal");
            check(!victim.isPotionActive(potion), "eclipse expired");
        }
        equal(100, target.getMaxHealth(), "eclipse isolated per player");
        target.reject = true;
        check(!BossCombatEffects.hitEclipse(observer, target, 5), "rejected eclipse");
        target.reject = false;
        target.setAbsorptionAmount(5);
        check(BossCombatEffects.hitEclipse(observer, target, 5), "fully absorbed eclipse accepted");
        check(!target.isPotionActive(potion), "no eclipse without real damage");
        HurtCancellation cancellation = new HurtCancellation();
        cancellation.target = target;
        MinecraftForge.EVENT_BUS.register(cancellation);
        try {
            BossCombatEffects.hitEclipse(observer, target, 5);
            check(!target.isPotionActive(potion), "Forge cancellation prevents eclipse");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(cancellation);
        }
        BossCombatEffects.hitEclipse(observer, target, 100);
        check(!target.isPotionActive(potion) && target.getHealth() == 0, "no eclipse on lethal damage");

        FixturePlayer original = player();
        BossCombatEffects.hitEclipse(observer, original, 5);
        check(!original.isPotionActive(LifeDisintegrationPotion.instance()), "eclipse alone applies no other effect");
        tick(original, 24);
        NBTTagCompound saved = original.getActivePotionEffect(potion)
            .writeCustomPotionEffectToNBT(new NBTTagCompound());
        FixturePlayer restored = player();
        restored.addPotionEffect(PotionEffect.readCustomPotionEffectFromNBT(saved));
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.Clone(restored, original, false));
        equal(1, restored.getMaxHealth(), "native effect NBT restores eclipse without the custom cap tag");
        equal(
            576,
            restored.getActivePotionEffect(potion)
                .getDuration(),
            "transfer keeps remaining ticks");
        MinecraftForge.EVENT_BUS.post(new LivingDeathEvent(original, DamageSource.generic));
        equal(100, original.getMaxHealth(), "death clears eclipse");
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.Clone(restored, original, true));
        equal(100, restored.getMaxHealth(), "respawn clears copied eclipse");
        FixturePlayer cleansed = player();
        hit(cleansed, DamageSource.magic, 3);
        BossCombatEffects.hitEclipse(observer, cleansed, 8);
        cleansed.removePotionEffect(potion.id);
        equal(94, cleansed.getMaxHealth(), "removing eclipse reveals the ordinary snapshot");
        equal(1, cleansed.getHealth(), "cleansing does not heal");
        cleansed.heal(15);
        BossCombatEffects.hitEclipse(observer, cleansed, 3);
        cleansed.clearActivePotions();
        equal(100, cleansed.getMaxHealth(), "clearing both removes the shared modifier");
        equal(1, cleansed.getHealth(), "clearing both preserves surviving HP");
        cleansed.getEntityAttribute(SharedMonsterAttributes.maxHealth)
            .applyModifier(new AttributeModifier(PlayerHealthPotion.MODIFIER_ID, "orphan", -.99, 2));
        MinecraftForge.EVENT_BUS.post(new EntityJoinWorldEvent(cleansed, cleansed.worldObj));
        equal(100, cleansed.getMaxHealth(), "login discards stale modifier without a matching active effect");
        set(World.class, cleansed.worldObj, "provider", new WorldProviderSurface());
        EntityZombie zombie = new EntityZombie(cleansed.worldObj);
        float baseline = zombie.getMaxHealth();
        zombie.addPotionEffect(new PotionEffect(potion.id, 600));
        potion.performEffect(zombie, 0);
        equal(baseline, zombie.getMaxHealth(), "even a directly added effect cannot cap a non-player");
        equal(baseline, zombie.getHealth(), "non-player health is intact");
    }

    private static boolean hit(FixturePlayer target, DamageSource source, float amount) throws Exception {
        return BossCombatEffects.hit((EntitySilentKing) allocate(EntitySilentKing.class), target, source, amount);
    }

    private static void tick(FixturePlayer target, int count) {
        for (int i = 0; i < count; i++) target.potionTick();
    }

    private static AttributeModifier modifier(int id, double amount, int operation) {
        return new AttributeModifier(new UUID(0, id), "boss contract " + id, amount, operation);
    }

    private static FixturePlayer player() throws Exception {
        WorldServer world = allocate(WorldServer.class);
        set(World.class, world, "worldAccesses", new ArrayList<>());
        set(World.class, world, "worldInfo", new WorldInfo(new NBTTagCompound()));
        FixturePlayer player = allocate(FixturePlayer.class);
        player.worldObj = world;
        player.initialize();
        return player;
    }

    public static final class EventBootstrap {

        public static void main(String[] args) throws Exception {
            // Normal Forge transforms add no-arg event constructors and per-event listener lists before registration.
            Launch.classLoader.registerTransformer("cpw.mods.fml.common.asm.transformers.EventSubscriptionTransformer");
            BossCombatContracts.main(args);
        }
    }

    private static void equal(double expected, double actual, String message) {
        check(Math.abs(expected - actual) < .0001, message + " expected=" + expected + " actual=" + actual);
    }

    public static final class HurtCancellation {

        private EntityPlayer target;

        @SubscribeEvent
        public void cancel(LivingHurtEvent event) {
            if (event.entityLiving == target) event.setCanceled(true);
        }
    }

    private static final class EchoAttacker extends EntityOldEcho {

        private EchoKind kind;
        private boolean battle;

        @Override
        public String getEncounterId() {
            return !battle ? "ritual" : kind == EchoKind.DO01 ? "court:fixture" : "causal_observer:fixture";
        }

        private EchoAttacker() {
            super(null);
        }

        @Override
        public EchoKind getKind() {
            return kind;
        }
    }

    private static final class FixturePlayer extends EntityPlayer {

        private boolean reject;
        private DamageSource lastSource;

        private FixturePlayer() {
            super(null, null);
        }

        private void initialize() throws Exception {
            rand = new Random(0);
            entityUniqueID = UUID.randomUUID();
            dataWatcher = new DataWatcher(this);
            dataWatcher.addObject(0, (byte) 0);
            dataWatcher.addObject(1, (short) 300);
            entityInit();
            set(EntityLivingBase.class, this, "activePotionsMap", new HashMap<>());
            set(EntityLivingBase.class, this, "_combatTracker", new CombatTracker(this));
            inventory = new InventoryPlayer(this);
            capabilities = new PlayerCapabilities();
            foodStats = new FoodStats();
            applyEntityAttributes();
            getEntityAttribute(SharedMonsterAttributes.maxHealth).setBaseValue(100);
            setHealth(100);
        }

        @Override
        public boolean attackEntityFrom(DamageSource source, float amount) {
            lastSource = source;
            if (reject || ForgeHooks.onLivingAttack(this, source, amount)) return false;
            super.damageEntity(source, amount);
            return true;
        }

        @Override
        public boolean isOnLadder() {
            return false;
        }

        private void potionTick() {
            ++ticksExisted;
            super.updatePotionEffects();
        }

        @Override
        public void addChatMessage(IChatComponent message) {}

        @Override
        public boolean canCommandSenderUseCommand(int level, String name) {
            return false;
        }

        @Override
        public ChunkCoordinates getPlayerCoordinates() {
            return new ChunkCoordinates(0, 0, 0);
        }

        @Override
        public IChatComponent func_145748_c_() {
            return new ChatComponentText("boss contract player");
        }
    }
}
