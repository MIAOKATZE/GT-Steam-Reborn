// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.ArrayList;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;

import com.kuba6000.mobsinfo.api.IMobInfoProvider;
import com.kuba6000.mobsinfo.api.MobDrop;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind.BattleStyle;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BattleRounds;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterDamage;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterHitboxes;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.common.dimension.prosperity.loot.EchoLoot;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.HistoryEvents;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreSources;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile;

import cpw.mods.fml.common.registry.GameRegistry;

/** Server owns combat, while clients consume watched animation phases. */
@cpw.mods.fml.common.Optional.Interface(iface = "com.kuba6000.mobsinfo.api.IMobInfoProvider", modid = "mobsinfo")
public class EntityOldEcho extends EntityEncounterBase
    implements cpw.mods.fml.common.registry.IEntityAdditionalSpawnData, IMobInfoProvider {

    public static final int COURT_SENTENCE = CourtCombat.SENTENCE;
    // Watcher 26 carries the cast flag. Watcher 27 still counts real ticks between native checkpoints.
    private static final int QUICK_COURT = 1 << 16;
    public static final int IDLE = 0, COMBAT = 1, RETURNING = 2, DYING = 4;
    public static final int DEMONSTRATION_BIRTH_TICKS = 120, DEMONSTRATION_DEATH_START = 200,
        DEMONSTRATION_END_TICKS = 440;
    private final EchoKind registeredKind;
    private boolean initialized, nightSpawn, deathRecorded, wounded;
    private int objectiveLayout, objectiveZone = -1;
    private boolean objectiveBoss;

    public void configureObjective(int layout, int zone, boolean boss) {
        objectiveLayout = layout;
        objectiveZone = zone;
        objectiveBoss = boss;
        if (industrialBoss()) {
            dataWatcher.updateObject(29, 0);
            dataWatcher.updateObject(30, 0);
            dataWatcher.updateObject(28, 120);
            restoreHealth(1);
        }
    }

    private boolean industrialBoss() {
        return getEncounterId().startsWith("echo:r7:") && (getKind() == EchoKind.DC02 || getKind() == EchoKind.DC08);
    }

    /** Older ruins also own a fixed arena, but do not use the remastered revival sequence. */
    private void bindRuinBattlefield() {
        if (!hasBattlefield() && getKind().isHeavy() && getEncounterId().startsWith("echo:"))
            setBattlefield(anchorX, anchorY, anchorZ, false);
    }

    /** The final duel uses the starter, not the offset body or its relocated recovery position. */
    public void setBattlefield(double cx, double floorY, double cz, boolean expanded) {
        if (getKind().isHeavy()) bindBattlefield(cx, floorY, cz, 32);
        else if (isFinalBattle()) bindBattlefield(cx, floorY, cz, expanded ? 36 : 26);
    }

    /** 0 dormant, 1 restoring, 2 active, 3 defeated; synchronized separately from combat animation. */
    public int getIndustrialBossStage() {
        return dead || deathRecorded ? 3 : dataWatcher.getWatchableObjectInt(29);
    }

    public int getRevivalTicks() {
        return dataWatcher.getWatchableObjectInt(30);
    }

    private boolean industrialFrozen() {
        return industrialBoss() && getIndustrialBossStage() < 2;
    }

    private boolean tickIndustrialRevival() {
        if (!industrialFrozen()) return false;
        if (getIndustrialBossStage() == 0 && com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime
            .bossReady(worldObj, getEncounterId())) dataWatcher.updateObject(29, 1);
        if (getSkillId() != 0) stopEffects();
        skill(0, 0);
        if (getAttackTarget() != null) setAttackTarget(null);
        getNavigator().clearPathEntity();
        motionX = motionY = motionZ = 0;
        setPosition(anchorX, anchorY, anchorZ);
        state(IDLE);
        if (getIndustrialBossStage() == 1) {
            int ticks = Math.min(208, getRevivalTicks() + 1);
            dataWatcher.updateObject(30, ticks);
            if (ticks == 18) playSound(combatSound("birth"), 2.1F, 1);
            restoreHealth(1 + (getMaxHealth() - 1) * ticks / 208F);
            if (ticks == 208) {
                dataWatcher.updateObject(29, 2);
                cooldown = 40;
            }
        } else restoreHealth(1);
        com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime.rememberBossState(this);
        return true;
    }

    private boolean dormant() {
        return objectiveLayout >= 2 && objectiveBoss
            && !(getEncounterId().startsWith("echo:r7:")
                ? com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime
                    .bossReady(worldObj, getEncounterId())
                : RuinObjectives.isBossReady(worldObj, getEncounterId()));
    }

    private int cooldown = 40, returnTicks, pathFailures, ritualTicks;
    private int staggerStart = -12;
    private final AuthoredEchoAbilities authored = new AuthoredEchoAbilities(this);
    final EchoSquadCombat squad = new EchoSquadCombat(this, authored);
    private EchoIndustrialCombat industrialCombat;
    HiveBrood brood;
    private DamageSource incoming;
    private ObserverCombat observer;
    private CourtCombat court;
    private static final int CONVULSION_TICKS = 100, RECOVERY_TICKS = 100;
    private int convulsion, convulsionRecovery, resistanceClock;
    private boolean reactorScar;
    private static final int EXPOSED = 1, CONVULSION = 2, RESISTANT = 4, SCAR = 32;
    private int summonBudget = 8, summonedLifetime;
    private UUID summoner;
    private EntityOldEcho summonOwner;
    private boolean hiveSummon;
    private int broodPhase, broodRound;
    private boolean controlledPrepared, controlledFinished;
    private int lightningCooldown;
    private boolean restoringHealth;
    private int rigFrom, rigUntil;
    // Last accepted server health also guards direct watcher writes at the death boundary.
    private float protectedBossHealth;

    EchoIndustrialCombat industrial() {
        return industrialCombat;
    }

    ObserverCombat observerCombat() {
        return observer;
    }

    CourtCombat courtCombat() {
        return court;
    }

    public boolean isObserverBattle() {
        return getKind() == EchoKind.DO02 && getEncounterId().startsWith(ObserverCombat.PREFIX);
    }

    public boolean isCourtBattle() {
        return getKind() == EchoKind.DO01 && getEncounterId().startsWith(CourtCombat.PREFIX);
    }

    private boolean legacyDuel;

    /** Pre-battle saves can contain a live optional duel without a world-level record. */
    public boolean legacyDuel() {
        return legacyDuel && isObserverBattle();
    }

    public boolean isFinalBattle() {
        return isObserverBattle() || isCourtBattle();
    }

    public void onStartTracking(net.minecraft.entity.player.EntityPlayerMP viewer) {
        if (getSkillId() == 0 || !isEntityAlive()) return;
        if (court != null) court.onStartTracking(viewer);
        if (observer != null) observer.onStartTracking(viewer);
        if (industrialCombat != null && getKind().isHeavy()) industrialCombat.onStartTracking(viewer);
    }

    public boolean isMajorBoss() {
        return getKind().isHeavy() || isFinalBattle();
    }

    private void configureBody(EchoKind kind) {
        if (isObserverBattle()) setSize(ObserverCombat.WIDTH, ObserverCombat.HEIGHT);
        else if (isCourtBattle()) setSize(CourtCombat.WIDTH, CourtCombat.HEIGHT);
        else setSize(kind.width, kind.height);
        noClip = kind.isRitual() && !isCourtBattle();
        configureFrustum(kind);
    }

    // Detached parts still belong to the owner's mesh. Keep the ordinary distance and collision bounds.
    private void configureFrustum(EchoKind kind) {
        rigUntil = 0;
        ignoreFrustumCheck = kind.isRitual() || isApparition();
        // Watcher metadata can be applied before a preview body belongs to a world.
        if (ignoreFrustumCheck || worldObj == null || !worldObj.isRemote) return;
        if (kind == EchoKind.DO02) {
            if ((dataWatcher.getWatchableObjectInt(16) & ObserverCombat.WHITE) != 0) {
                ignoreFrustumCheck = true;
                return;
            }
            switch (getSkillId()) {
                case ObserverClock.NEGATIVE -> rigWindow(1, ObserverClock.contact(ObserverClock.NEGATIVE, 0));
                case ObserverClock.BLADE -> rigWindow(ObserverClock.DRAW, ObserverClock.DRAW + 34);
                case ObserverClock.VOLLEY -> rigWindow(0, 122);
                case ObserverClock.ECLIPSE -> rigWindow(13, 172);
            }
        } else if (kind == EchoKind.DC02) {
            switch (getSkillId()) {
                case 4 -> rigWindow(4, 107);
                case 8 -> rigWindow(0, 148);
                case 9 -> rigWindow(1, 146);
                case FoundryClock.SUNDER -> rigWindow(6, 163);
            }
        }
    }

    private void rigWindow(int from, int until) {
        rigFrom = from;
        rigUntil = until;
        updateRigFrustum();
    }

    private void updateRigFrustum() {
        int tick = getSkillTicks();
        ignoreFrustumCheck = tick >= rigFrom && tick < rigUntil;
    }

    public boolean isConvulsing() {
        return isObserverBattle() && (dataWatcher.getWatchableObjectInt(16) & CONVULSION) != 0;
    }

    public boolean resistsConvulsion() {
        return isObserverBattle() && (dataWatcher.getWatchableObjectInt(16) & RESISTANT) != 0;
    }

    public int courtSentences(EntityPlayer player) {
        return court == null ? 0 : court.count(player);
    }

    public boolean hasReactorScar() {
        return isObserverBattle() && (dataWatcher.getWatchableObjectInt(16) & SCAR) != 0;
    }

    public void restoreReactorScar() {
        if (!isObserverBattle()) return;
        reactorScar = true;
        status(SCAR, true);
    }

    private void status(int mask, boolean value) {
        int old = dataWatcher.getWatchableObjectInt(16);
        int next = value ? old | mask : old & ~mask;
        if (next != old) dataWatcher.updateObject(16, next);
    }

    private boolean immuneToConvulsion(int phase) {
        return convulsionRecovery > 0 || observer != null && observer.skipping()
            || ObserverCombat.resistant(phase, resistanceClock);
    }

    void updateResistance() {
        int phase = getCombatPhase();
        if (phase == 4 || observer != null && observer.skipping()) convulsion = 0;
        status(CONVULSION, convulsion > 0);
        status(RESISTANT, convulsion == 0 && immuneToConvulsion(phase));
        status(SCAR, reactorScar);
    }

    void tickResistance() {
        if (observer != null) observer.tickStatus();
        if (convulsion > 0) {
            if (--convulsion == 0) convulsionRecovery = RECOVERY_TICKS;
        } else if (convulsionRecovery > 0) convulsionRecovery--;
        resistanceClock = (resistanceClock + 1) % 240;
        updateResistance();
    }

    /** The IC2 hook supplies the actual capped power only after its native ray test hit this body. */
    public boolean reactorStrike(DamageSource source, float power, float damage) {
        if (!isObserverBattle() || !EncounterDamage.nuclear(source) || !(damage > 0) || !Float.isFinite(power))
            return false;
        int before = hurtResistantTime;
        hurtResistantTime = 0;
        try {
            return attackEntityFrom(source, ObserverCombat.reactorDamage(power, damage, getMaxHealth()));
        } finally {
            hurtResistantTime = before;
        }
    }

    public boolean isApparition() {
        return getKind() == EchoKind.DO02 && !isObserverBattle();
    }

    public boolean canInterruptBrood() {
        return industrialCombat != null && industrialCombat.canInterruptBrood();
    }

    public boolean awakening() {
        return industrialFrozen()
            || isFinalBattle() && dataWatcher.getWatchableObjectInt(28) < DEMONSTRATION_BIRTH_TICKS;
    }

    public boolean isExposed() {
        return getKind().isHeavy() ? dataWatcher.getWatchableObjectInt(16) < 0
            : isObserverBattle() && (dataWatcher.getWatchableObjectInt(16) & EXPOSED) != 0;
    }

    int observerDuration() {
        return ObserverClock.end(getSkillId());
    }

    void expose(boolean active) {
        if (isObserverBattle()) status(EXPOSED, active);
    }

    private boolean authoredKind() {
        return getKind().style == BattleStyle.AUTHORED;
    }

    private int exposureTicks(int duration) {
        if (industrialCombat != null) return industrialCombat.exposed;
        int marker = dataWatcher.getWatchableObjectInt(16);
        return marker >= 0 ? 0 : EchoIndustrialCombat.remaining(marker, worldObj.getTotalWorldTime(), duration);
    }

    public int hiveExposureTicks() {
        return getKind() == EchoKind.DC08 ? exposureTicks(HiveClock.EXPOSED) : 0;
    }

    /** Positive while the brood protects the hive. Negative values mark exposure. */
    public int hiveVoiceMask() {
        return getKind() == EchoKind.DC08 ? Math.max(0, dataWatcher.getWatchableObjectInt(16)) : 0;
    }

    public int broodState() {
        return dataWatcher.getWatchableObjectInt(16);
    }

    void setBroodState(int value) {
        dataWatcher.updateObject(16, value);
    }

    public int foundryFlags() {
        return Math.max(0, dataWatcher.getWatchableObjectInt(12));
    }

    /** The cold, sealed furnace cannot vent or use the severed arm. Reuse its inactive flags for the stamp. */
    public boolean foundryArmored() {
        return getKind() == EchoKind.DC02 && dataWatcher.getWatchableObjectInt(12) < 0;
    }

    public int foundryArmorTicks() {
        if (!foundryArmored()) return 0;
        if (industrialCombat instanceof FoundryCombat foundry) return foundry.armorTicks();
        return EchoIndustrialCombat
            .remaining(dataWatcher.getWatchableObjectInt(12), worldObj.getTotalWorldTime(), FoundryClock.ARMOR_TICKS);
    }

    void foundryFlags(int flags) {
        dataWatcher.updateObject(12, flags);
    }

    public boolean isSummonedEcho() {
        return summoner != null;
    }

    boolean isSummonedBy(EntityOldEcho parent) {
        return summoner != null && summoner.equals(parent.getUniqueID());
    }

    int summonsRemaining() {
        return summonBudget;
    }

    void consumeSummon() {
        summonBudget--;
    }

    void markSummoned(EntityOldEcho parent, int lifetime) {
        summoner = parent.getUniqueID();
        summonOwner = parent;
        hiveSummon = parent.getKind() == EchoKind.DC08;
        broodPhase = hiveSummon ? parent.getCombatPhase() : 0;
        broodRound = parent.battleRound();
        if (hiveSummon && parent.hasBattlefield())
            bindBattlefield(parent.battlefieldX(), parent.battlefieldY(), parent.battlefieldZ(), 32);
        summonedLifetime = lifetime;
        summonBudget = 0;
    }

    @Override
    public EntityOldEcho battleOwner() {
        return !hiveSummon ? this : ownerPresent() ? summonOwner : null;
    }

    void rejoinHive(EntityOldEcho queen) {
        if (brood != null && isSummonedBy(queen)) summonOwner = queen;
    }

    @Override
    public void setLocationAndAngles(double x, double y, double z, float yaw, float pitch) {
        // Absolute relocations, never normal flight, melee or pre-spawn positioning.
        if (brood != null && !worldObj.isRemote
            && !battlefieldContains(x, y, z)
            && worldObj.getEntityByID(getEntityId()) == this) return;
        super.setLocationAndAngles(x, y, z, yaw, pitch);
        // Powered spawners may try several positions. A vial also restores the old position before placing its mob.
        if (!addedToChunk && registeredKind != null
            && !registeredKind.hasBossBar()
            && !worldObj.isRemote
            && getEncounterId().isEmpty()
            && !isSummonedEcho()) {
            dimension = worldObj.provider.dimensionId;
            if (!initialized) initializeEcho(registeredKind, "", x, y, z, false);
            else initialize("", -1, x, y, z);
        }
    }

    public void loseBroodSeat(UUID child, String kind) {
        if (industrialCombat instanceof HiveCombat hive) hive.choir.lost(child, kind);
    }

    void reportBroodLoss() {
        if (brood != null && hasBattlefield()) BattleRounds.lost(worldObj, summoner, broodRound, this);
    }

    boolean expiredBrood() {
        return summonOwner != null && (!summonOwner.isEntityAlive() || broodRound != summonOwner.battleRound());
    }

    private boolean ownerPresent() {
        if (summonOwner != null && worldObj.getEntityByID(summonOwner.getEntityId()) != summonOwner) {
            if (brood != null) brood.detached(summonOwner);
            summonOwner = null;
        }
        if (summonOwner == null && brood != null) {
            if (hasBattlefield()) summonOwner = BattleRounds.queen(worldObj, summoner);
            if (summonOwner == null) summonOwner = brood.findOwner();
        } else if (summonOwner == null) {
            // Saves carry UUIDs, not runtime IDs. Resolve once, then use the native entity index for unloads.
            for (Object entity : worldObj.loadedEntityList) {
                if (entity instanceof EntityOldEcho && isSummonedBy((EntityOldEcho) entity)) {
                    summonOwner = (EntityOldEcho) entity;
                    hiveSummon = summonOwner.getKind() == EchoKind.DC08;
                    if (hiveSummon && broodPhase == 0) broodPhase = summonOwner.getCombatPhase();
                    break;
                }
            }
        }
        return summonOwner != null && summonOwner.isEntityAlive()
            && (!hiveSummon || (brood != null || broodPhase == summonOwner.getCombatPhase())
                && broodRound == summonOwner.battleRound());
    }

    /** Call before spawning the terminal apparition; the caller owns its short visible delay. */
    public boolean prepareControlledObserver() {
        if (worldObj.isRemote || !isApparition() || controlledPrepared || controlledFinished) return false;
        controlledPrepared = true;
        return true;
    }

    /** Explicit server-only terminal removal; never scheduled by the natural-spawn handler. */
    public boolean finishControlledObserver() {
        return beginDemonstrationDeath();
    }

    /** Story-only visual disappearance. No combat death hook, rewards or objective ledger. */
    public boolean beginDemonstrationDeath() {
        if (worldObj.isRemote || !isApparition() || controlledFinished) return false;
        controlledFinished = true;
        setAttackTarget(null);
        authored.cancel();
        skill(0, 0);
        state(DYING);
        phase(0);
        restoreHealth(0);
        return true;
    }

    /** Restore the story's authoritative elapsed time without replaying combat or birth. */
    public void restoreDemonstrationTimeline(int elapsedTicks) {
        if (worldObj.isRemote || !isApparition()) return;
        int elapsed = Math.max(0, elapsedTicks);
        setAttackTarget(null);
        skill(0, 0);
        getNavigator().clearPathEntity();
        motionX = motionY = motionZ = 0;
        dataWatcher.updateObject(28, Math.min(DEMONSTRATION_BIRTH_TICKS, elapsed));
        if (elapsed >= DEMONSTRATION_DEATH_START) {
            beginDemonstrationDeath();
            deathTime = Math
                .min(DEMONSTRATION_END_TICKS - DEMONSTRATION_DEATH_START, elapsed - DEMONSTRATION_DEATH_START);
            syncDeathAnimation();
            if (elapsed >= DEMONSTRATION_END_TICKS) setDead();
        } else if (!controlledFinished) state(IDLE);
    }

    public int getDemonstrationStage() {
        if (!isApparition()) return -1;
        return getHealth() <= 0 || controlledFinished || getEncounterState() == DYING ? 2
            : dataWatcher.getWatchableObjectInt(28) < 120 ? 0 : 1;
    }

    /** Birth, idle and scripted disappearance are the apparition's only executable states. */
    boolean tickDemonstration() {
        if (!isApparition()) return false;
        setAttackTarget(null);
        skill(0, 0);
        getNavigator().clearPathEntity();
        motionX = motionY = motionZ = 0;
        setPosition(anchorX, anchorY, anchorZ);
        if (!controlledFinished && dataWatcher.getWatchableObjectInt(28) < 120)
            dataWatcher.updateObject(28, dataWatcher.getWatchableObjectInt(28) + 1);
        return true;
    }

    /** A real lightning source charges and heals the rooted vine, with a bounded gain. */
    @Override
    public void onStruckByLightning(net.minecraft.entity.effect.EntityLightningBolt bolt) {
        if (!worldObj.isRemote && getKind() == EchoKind.DI11) {
            if (lightningCooldown == 0) {
                heal(Math.min(20, getMaxHealth() * .15F));
                cooldown = 0;
                lightningCooldown = 200;
            }
            return;
        }
        super.onStruckByLightning(bolt);
    }

    public EntityOldEcho(World world) {
        this(world, null);
    }

    EntityOldEcho(World world, EchoKind registeredKind) {
        super(world);
        this.registeredKind = registeredKind;
        configure(registeredKind == null ? EchoKind.DR01 : registeredKind, true);
    }

    @Override
    protected boolean interact(EntityPlayer player) {
        ItemStack held = player.getCurrentEquippedItem();
        if (held == null || held.getItem() != GameRegistry.findItem("EnderIO", "itemSoulVessel"))
            return super.interact(player);
        EchoKind kind = getKind();
        if (worldObj.isRemote || !isEntityAlive() || !kind.isMinor() || kind.hasBossBar() || isSummonedEcho())
            return true;
        if (registeredKind != null && !nightSpawn && getEncounterId().isEmpty()) return super.interact(player);

        // Old saves share an ID; guards and patrols also have world-local ownership. Offer Ender IO a detached
        // specimen, and only retire the original after the vial has actually consumed it (never in creative).
        EntityOldEcho specimen = EchoSpecies.create(worldObj, kind);
        specimen.initializeEcho(kind, "", posX, posY, posZ, false);
        specimen.setHealth(getHealth());
        if (held.interactWithEntity(player, specimen) && specimen.isDead) {
            if (getEncounterId().startsWith("echo:"))
                RuinObjectives.onGuardDeath(worldObj, getEncounterId(), getPlatformId(), objectiveZone);
            setDead();
        }
        return true;
    }

    @Override
    protected void entityInit() {
        super.entityInit();
        dataWatcher.addObject(12, 0);
        dataWatcher.addObject(14, 0);
        dataWatcher.addObject(17, 0);
        dataWatcher.addObject(18, 0);
        dataWatcher.addObject(25, 0);
        dataWatcher.addObject(26, 0);
        dataWatcher.addObject(27, 0);
        dataWatcher.addObject(28, 0);
        dataWatcher.addObject(29, 2);
        dataWatcher.addObject(30, 0);
        dataWatcher.addObject(16, 0);
    }

    @Override
    protected void applyEntityAttributes() {
        super.applyEntityAttributes();
        getEntityAttribute(SharedMonsterAttributes.maxHealth).setBaseValue(EchoKind.DR01.maxHealth);
        getEntityAttribute(SharedMonsterAttributes.movementSpeed).setBaseValue(.20);
        getEntityAttribute(SharedMonsterAttributes.knockbackResistance).setBaseValue(.4);
    }

    @Override
    protected boolean isAIEnabled() {
        return true;
    }

    @Override
    public void func_145781_i(int id) {
        super.func_145781_i(id);
        // The existing phase edge starts a local recoil. A late tracker skips old recoveries.
        if (id == 22 && getVisualPhaseTicks() < 0 && (!worldObj.isRemote || ticksExisted > 0))
            staggerStart = ticksExisted;
        if (id == 25 || id == 21) configureBody(getKind());
        else if ((id == 26 || id == 16 && getKind() == EchoKind.DO02) && worldObj != null && worldObj.isRemote)
            configureFrustum(getKind());
        else if (id == 27 && rigUntil != 0) updateRigFrustum();
    }

    public EchoKind getKind() {
        return EchoKind.byWireId(dataWatcher.getWatchableObjectInt(25));
    }

    @Override
    public void writeSpawnData(io.netty.buffer.ByteBuf buffer) {
        buffer.writeLong(getUniqueID().getMostSignificantBits());
        buffer.writeLong(getUniqueID().getLeastSignificantBits());
    }

    @Override
    public void readSpawnData(io.netty.buffer.ByteBuf buffer) {
        entityUniqueID = new java.util.UUID(buffer.readLong(), buffer.readLong());
    }

    public int getPhaseLockTicks() {
        return dataWatcher.getWatchableObjectInt(14);
    }

    public boolean isNightSpawn() {
        return nightSpawn;
    }

    public int getSkillId() {
        return dataWatcher.getWatchableObjectInt(26) & ~QUICK_COURT;
    }

    boolean quickCourtCast() {
        return (dataWatcher.getWatchableObjectInt(26) & QUICK_COURT) != 0;
    }

    public int foundryExposureTicks() {
        return getKind() == EchoKind.DC02 ? exposureTicks(FoundryClock.EXPOSED) : 0;
    }

    public static final int MIRROR_WINDUP = 8;

    public boolean mirrorGuarding() {
        return getKind() == EchoKind.DI10 && getSkillId() == 1 && getSkillTicks() < 20;
    }

    // During combat, positive phase stores DI10's lock tick plus one. Negative values mark recovery.
    public int mirrorAge() {
        int lock = getVisualPhaseTicks();
        return getKind() == EchoKind.DI10 && getSkillId() == 1 && lock > 0 ? getSkillTicks() - (lock - 1) : -1;
    }

    public boolean mirrorBroken() {
        return getKind() == EchoKind.DI10 && getVisualPhaseTicks() == -1;
    }

    public boolean eliteInterrupted() {
        return getKind().isMinor() && getKind().hasBossBar() && getVisualPhaseTicks() < 0;
    }

    public int staggerAge() {
        int age = ticksExisted - staggerStart;
        return age >= 0 && age < 12 && eliteInterrupted() ? age : -1;
    }

    public int getSkillTicks() {
        int elapsed = castAge(27);
        return quickCourtCast() ? elapsed + Math.min(elapsed, CourtClock.quickWindup(getSkillId())) : elapsed;
    }

    public float courtPartial(float partial) {
        return quickCourtCast() && castAge(27) < CourtClock.quickWindup(getSkillId()) ? 2 * partial : partial;
    }

    void beginCourtSkill(int slot, boolean quick) {
        skill(quick ? slot | QUICK_COURT : slot, CourtClock.WARNING);
    }

    int advanceCourtSkill() {
        castClock(27, castAge(27) + 1, true);
        return getSkillTicks();
    }

    public void setNodeIndex(int node) {
        dataWatcher.updateObject(23, node);
    }

    public void initializeEcho(EchoKind kind, String structureId, double x, double y, double z, boolean night) {
        kind = registeredKind == null ? kind.canonical() : registeredKind;
        initialize(structureId == null ? "" : structureId, -1, x, y, z);
        configure(kind, true);
        setPosition(x, y, z);
        bindRuinBattlefield();
        nameEcho(kind);
        if (isObserverBattle()) observer = new ObserverCombat(this);
        if (isCourtBattle()) court = new CourtCombat(this);
        initialized = true;
        nightSpawn = night;
        controlledPrepared = controlledFinished = false;
        deathRecorded = wounded = false;
        ritualTicks = returnTicks = pathFailures = 0;
        cooldown = 40;
        state(isFinalBattle() ? COMBAT : IDLE);
        skill(0, 0);
        dataWatcher.updateObject(28, 0);
        dataWatcher.updateObject(14, 0);
    }

    private void nameEcho(EchoKind kind) {
        setCustomNameTag(isMajorBoss() ? kind.displayName : kind.taggedName);
    }

    @Override
    protected String defaultNameCode(String raw) {
        EchoKind kind = getKind();
        if (HiveBrood.egg(this) && raw.equals(HiveBrood.EGG_NAME)) return "egg";
        if (kind == EchoKind.DR09 && HiveBrood.member(this) && raw.equals(HiveBrood.GUARD_NAME)) return "hive_guard";
        return raw.equals(isMajorBoss() ? kind.displayName : kind.taggedName) ? kind.code : null;
    }

    private void configure(EchoKind kind, boolean fill) {
        if (!worldObj.isRemote) {
            if (kind == EchoKind.DC02) {
                if (!(industrialCombat instanceof FoundryCombat)) industrialCombat = new FoundryCombat(this);
            } else if (kind == EchoKind.DC08) {
                if (!(industrialCombat instanceof HiveCombat)) industrialCombat = new HiveCombat(this);
            } else industrialCombat = null;
        }
        kind = kind.canonical();
        dataWatcher.updateObject(25, kind.ordinal());
        configureBody(kind);
        experienceValue = kind.isRitual() || kind == EchoKind.DO02 ? 0
            : kind.isHeavy() ? 100 : kind.hasBossBar() ? 30 : 8;
        float maximum = isCourtBattle() ? BossVitality.COURT : kind.maxHealth;
        getEntityAttribute(SharedMonsterAttributes.maxHealth).setBaseValue(maximum);
        getEntityAttribute(SharedMonsterAttributes.movementSpeed).setBaseValue(kind.isHeavy() ? .12 : .20);
        getEntityAttribute(SharedMonsterAttributes.knockbackResistance).setBaseValue(kind.hasBossBar() ? 1 : .4);
        if (kind.style == BattleStyle.AUTHORED) {
            com.google.gson.JsonObject stats = AuthoredEchoAbilities.profile(kind)
                .getAsJsonObject("stats");
            getEntityAttribute(SharedMonsterAttributes.movementSpeed)
                .setBaseValue(AuthoredEchoAbilities.number(stats, "move_speed", .2));
            if (kind == EchoKind.DR09)
                getEntityAttribute(SharedMonsterAttributes.knockbackResistance).setBaseValue(.75);
        }
        boolean fixed = kind.stationary() || kind.isRitual() || kind == EchoKind.DC08 || kind == EchoKind.DO02;
        if (!fixed) {
            boolean smallCrawler = kind.code.startsWith("dr-") && kind.height <= 1 && !kind.flies();
            double minimum = kind.flies() ? .28 : smallCrawler ? .25 : .23;
            getEntityAttribute(SharedMonsterAttributes.movementSpeed).setBaseValue(
                Math.max(minimum, getEntityAttribute(SharedMonsterAttributes.movementSpeed).getBaseValue()));
        }
        if (fill) restoreHealth(maximum);
    }

    void skill(int id, int ticks) {
        if (ticks == 0 && getKind().isMinor() && getVisualPhaseTicks() != 0) phase(0);
        dataWatcher.updateObject(26, id);
        castClock(27, ticks, id > 0 && (brood != null || isMajorBoss()));
    }

    public int getSkillAnnouncementSerial() {
        return dataWatcher.getWatchableObjectInt(18);
    }

    public int getAnnouncedSkill() {
        return dataWatcher.getWatchableObjectInt(17);
    }

    /** A cast event, not a skill animation tick; repeated casts of the same skill remain distinct. */
    void announceSkill(int id) {
        if (worldObj.isRemote || id <= 0) return;
        dataWatcher.updateObject(17, id);
        dataWatcher
            .updateObject(18, getSkillAnnouncementSerial() == Integer.MAX_VALUE ? 1 : getSkillAnnouncementSerial() + 1);
    }

    public String getVisualClip() {
        if (isCourtBattle()) {
            if (getHealth() <= 0 || getEncounterState() == DYING) return "death";
            if (awakening()) return "spawn";
            return CourtCombat.clip(getSkillId());
        }
        if (getKind() == EchoKind.DO02) {
            if (getHealth() <= 0 || controlledFinished || getEncounterState() == DYING)
                return hasReactorScar() ? "death_b" : "death_a";
            if (dataWatcher.getWatchableObjectInt(28) < DEMONSTRATION_BIRTH_TICKS) return "spawn";
            if (!isObserverBattle() || getSkillId() <= 0) return "idle";
            return ObserverClock.clip(getSkillId());
        }
        if (getHealth() <= 0 || getEncounterState() == DYING) return "death";
        if (authoredKind() && dataWatcher.getWatchableObjectInt(28) < authored.spawnDuration()) return "spawn";
        if (getKind().isRitual()) return getVisualPhaseTicks() < 80 ? "spawn" : "idle";
        if (getSkillId() != 0) {
            if (getKind() == EchoKind.DC02) return FoundryClock.clip(getSkillId());
            if (getKind() == EchoKind.DC08) return HiveClock.clip(getSkillId());
            return authored.clip(getSkillId());
        }
        return limbSwingAmount > .02F ? "walk" : "idle";
    }

    public double getVisualTicks(float partial) {
        if (getKind() == EchoKind.DO02 || isCourtBattle()) return getHealth() <= 0 ? getDeathAnimationTicks() + partial
            : dataWatcher.getWatchableObjectInt(28) < 120 ? dataWatcher.getWatchableObjectInt(28) + partial
                : getSkillId() > 0 ? getSkillTicks() + courtPartial(partial) : ticksExisted + partial;
        if (getHealth() <= 0) return deathTime + partial;
        if (authoredKind() && dataWatcher.getWatchableObjectInt(28) < authored.spawnDuration())
            return dataWatcher.getWatchableObjectInt(28) + partial;
        if (getKind().isRitual()) return getVisualPhaseTicks() + partial;
        return getSkillId() != 0 ? getSkillTicks() + partial : ticksExisted + partial;
    }

    private boolean valid(EntityPlayer player) {
        return inBattlefield(player);
    }

    @Override
    public boolean canEntityBeSeen(Entity target) {
        return (worldObj.isRemote || !hasBattlefield()
            || EchoCombatProjectile.loaded(worldObj, posX, posZ, target.posX, target.posZ))
            && super.canEntityBeSeen(target);
    }

    public boolean isInRangeToRenderDist(double distance) {
        return getKind().isRitual() ? distance < 256 * 256 : super.isInRangeToRenderDist(distance);
    }

    private double leash() {
        return getKind().hasBossBar() ? 48 : 24;
    }

    private boolean canReachFromRoot(EntityPlayer player) {
        EchoKind kind = getKind();
        if (!kind.stationary()) return !kind.isMinor() || Math.abs(player.posY - posY) <= (kind.flies() ? 5 : 2);
        double distance = Math.hypot(posX - player.posX, posZ - player.posZ);
        return Math.abs(posY - player.posY) <= 2 && distance <= authored.range(EchoSquadCombat.select(kind, distance));
    }

    EntityPlayer acquire() {
        return acquire(false);
    }

    private EntityPlayer acquire(boolean committed) {
        EntityPlayer best = null, covered = null;
        EchoKind kind = getKind();
        boolean arenaBoss = hasBattlefield() && isMajorBoss();
        double radius = arenaBoss ? Double.POSITIVE_INFINITY : kind.hasBossBar() ? 32 : nightSpawn ? 14 : 18;
        double distance = radius * radius;
        for (Object object : worldObj.playerEntities) {
            EntityPlayer player = (EntityPlayer) object;
            double d = getDistanceSqToEntity(player);
            if (!valid(player) || d >= distance
                || !arenaBoss && player.getDistanceSq(anchorX, anchorY, anchorZ) >= leash() * leash()
                || !canReachFromRoot(player)) continue;
            if (canEntityBeSeen(player)) {
                best = player;
                distance = d;
            } else if (committed && covered == null) covered = player;
        }
        return best == null ? covered : best;
    }

    @Override
    public float getCollisionBorderSize() {
        return isCourtBattle() ? .7F
            : getKind().isRitual() ? super.getCollisionBorderSize()
                : getKind().isHeavy() || getKind() == EchoKind.DO02 ? .6F
                    : getKind().hasBossBar() ? .45F : getKind().height >= 2F ? .25F : super.getCollisionBorderSize();
    }

    @Override
    public boolean canBeCollidedWith() {
        if (isMajorBoss() && (awakening() || emptyArena())) return false;
        return (!getKind().isRitual() || isCourtBattle()) && !isApparition() && super.canBeCollidedWith();
    }

    // Only the server knows the field. First and last hits may precede the next state watcher update.
    private boolean emptyArena() {
        return worldObj.isRemote ? getEncounterState() != COMBAT : hasBattlefield() && !battlefieldOccupied();
    }

    @Override
    public boolean isEntityInvulnerable() {
        return super.isEntityInvulnerable() || isMajorBoss() && (awakening() || emptyArena());
    }

    @Override
    public boolean canBePushed() {
        return !getKind().hasBossBar() && !getKind().isRitual() && !HiveBrood.rooted(this) && super.canBePushed();
    }

    @Override
    public void applyEntityCollision(Entity entity) {
        EchoKind kind = getKind();
        if (kind.hasBossBar() || kind.isRitual() || HiveBrood.rooted(this)) return;
        if (kind == EchoKind.DR18 && brood != null
            && getSkillId() == 0
            && entity instanceof EntityOldEcho bee
            && bee.brood != null
            && bee.getKind() == EchoKind.DR18
            && bee.getSkillId() == 0
            && !HiveBrood.rooted(bee)
            && broodRound == bee.broodRound
            && summoner != null
            && summoner.equals(bee.summoner)) applyCrowdCollision(bee);
        else super.applyEntityCollision(entity);
    }

    @Override
    public void addVelocity(double x, double y, double z) {
        if (!getKind().hasBossBar() && !isCourtBattle() && !HiveBrood.rooted(this)) super.addVelocity(x, y, z);
    }

    /** Clamp the health actually accepted after Forge hurt hooks, armor and absorption. */
    @Override
    public void setHealth(float health) {
        float before = getHealth();
        boolean boss = isMajorBoss();
        if (!restoringHealth && boss && protectedBossHealth > before) before = protectedBossHealth;
        boolean transition = false;
        if (Float.isNaN(health) || health == Float.POSITIVE_INFINITY) health = Float.isFinite(before) ? before : 1;
        health = limitHealthLoss(health);
        if (!restoringHealth && worldObj != null && !worldObj.isRemote && boss && before > 0) {
            if (awakening() || getPhaseLockTicks() > 0
                || industrialCombat != null && industrialCombat.invulnerable()
                || health < before && emptyArena()) health = before;
            else {
                if (observer != null && health < before) health = observer.resolve(incoming, before, health);
                int current = BossVitality.phase(before, getMaxHealth());
                float floor = BossVitality.floor(current, getMaxHealth());
                // Regeneration within a phase must never replay the preceding transformation.
                if (current > 1) health = Math.min(health, BossVitality.floor(current - 1, getMaxHealth()));
                if (floor > 0 && health <= floor) {
                    health = floor;
                    transition = true;
                }
            }
        }
        super.setHealth(health);
        if (boss || getKind() == EchoKind.DO02) protectedBossHealth = getHealth();
        if (transition) {
            dataWatcher.updateObject(14, BossVitality.SHIFT_TICKS);
            stopEffects();
            skill(0, 0);
            getNavigator().clearPathEntity();
            motionX = motionY = motionZ = 0;
            if (getKind().isHeavy()) industrialCombat.enteredPhase();
            if (isObserverBattle()) updateResistance();
            worldObj.playSoundEffect(posX, posY, posZ, combatSound("phase"), 1, .85F);
        }
    }

    private void restoreHealth(float health) {
        boolean previous = restoringHealth;
        restoringHealth = true;
        try {
            setHealth(health);
        } finally {
            restoringHealth = previous;
        }
    }

    @Override
    protected void damageEntity(DamageSource source, float amount) {
        if (isApparition() || Float.isNaN(amount) || amount <= 0 || getPhaseLockTicks() > 0 || awakening()) return;
        DamageSource previous = incoming;
        incoming = source;
        try {
            super.damageEntity(source, amount);
            if (observer != null) observer.reflect();
        } finally {
            incoming = previous;
        }
        if (!Float.isFinite(getAbsorptionAmount())) setAbsorptionAmount(0);
    }

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        if (source == null || isApparition() || Float.isNaN(amount) || amount <= 0 || getPhaseLockTicks() > 0)
            return false;
        if (getKind().isRitual() && !isCourtBattle() || awakening() || (!worldObj.isRemote && dormant())) return false;
        boolean radiation = isObserverBattle() && EncounterDamage.radiation(source);
        if (isMajorBoss()) {
            Entity attacker = source.getEntity();
            if (attacker != null && (!(attacker instanceof EntityPlayer player) || !valid(player))) return false;
            if (source.getSourceOfDamage() instanceof EntityLivingBase direct && direct != attacker) return false;
            if (attacker == null && emptyArena()) return false;
        }
        if (hasBattlefield() && !worldObj.isRemote) {
            if (source.getEntity() instanceof EntityPlayer player && !inBattlefield(player)) return false;
            if (hiveSummon && !ownerPresent()) return false;
            if (isMajorBoss() && !prepareRound()) return false;
        }
        if (industrialCombat != null && industrialCombat.invulnerable()) return false;
        if (isFinalBattle() && (worldObj.isRemote || !radiation && !ObserverCombat.attacker(this, source.getEntity())))
            return false;
        if (!worldObj.isRemote && source.getEntity() instanceof EntityPlayer
            && (!getKind().isMinor() || getSkillId() == 0)
            && valid((EntityPlayer) source.getEntity())
            && (!getKind().isMinor() || source.getEntity()
                .getDistanceSq(anchorX, anchorY, anchorZ) <= leash() * leash()
                && canReachFromRoot((EntityPlayer) source.getEntity()))) {
            setAttackTarget((EntityPlayer) source.getEntity());
            if (getEncounterState() != COMBAT) state(COMBAT);
        }
        boolean ranged = rangedDamage(source);
        boolean explosive = EncounterDamage.explosion(source);
        if (getKind() == EchoKind.DI10 && squad.blocks(source.getEntity())) amount *= .35F;
        if (getKind() == EchoKind.DR09 && ranged
            && !explosive
            && (brood != null ? brood.blocks(source.getEntity()) : squad.blocks(source.getEntity()))) amount *= .55F;
        if (getKind() == EchoKind.DC02) {
            if (explosive) amount *= 1.5F;
            else if (ranged && !EncounterDamage.firearm(source)) {
                if (industrialCombat != null) industrialCombat.damaged(source, true);
                return false;
            }
            if (industrialCombat != null && industrialCombat.brace()) amount *= .65F;
        }
        if (radiation) amount *= ObserverCombat.RADIATION_MULTIPLIER;
        boolean counter = isExposed() && (isObserverBattle()
            ? !EncounterDamage.infinity(source) && !explosive && !radiation && contact(source, ranged)
            : industrialMelee(source, ranged));
        if (counter) amount += getMaxHealth() * (isObserverBattle() ? ObserverCombat.COUNTER_FRACTION : .025F);
        float before = getHealth();
        boolean accepted = super.attackEntityFrom(source, Math.min(amount, 1.0E30F));
        if (accepted && before > getHealth()
            && court != null
            && !worldObj.isRemote
            && isCourtBattle()
            && isEntityAlive()
            && getPhaseLockTicks() == 0
            && EncounterDamage.gun(source)) court.gunHit();
        if (accepted && before > getHealth() && isObserverBattle() && EncounterDamage.nuclear(source)) {
            restoreReactorScar();
            com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline.recordStrike(this);
        }
        if (accepted && before > getHealth()
            && isObserverBattle()
            && "gtsr.radiation".equals(source.getDamageType())
            && isEntityAlive()
            && convulsion == 0
            && !immuneToConvulsion(getCombatPhase())) {
            if (observer != null) observer.disrupt();
            playSound("gtsr:entity.do-02.tremor", 1, 1);
            convulsion = CONVULSION_TICKS;
            updateResistance();
        }
        if (counter && accepted && before > getHealth()) expose(false);
        // Only rejected shots above show the reinforced-bones cue. Accepted shots cannot consume a melee opening.
        if (!ranged && accepted
            && before > getHealth()
            && industrialCombat != null
            && getPhaseLockTicks() == 0
            && isEntityAlive()) industrialCombat.damaged(source, false);
        if (accepted && before > getHealth() && !worldObj.isRemote && isEntityAlive() && getKind().isMinor()) {
            if (getKind() == EchoKind.DR11 && squad.interruptHeal()) cooldown = 50;
            if (getKind().hasBossBar()) eliteHit(source, before, ranged, explosive);
        }
        return accepted;
    }

    private void eliteHit(DamageSource source, float before, boolean ranged, boolean explosive) {
        float threshold = getMaxHealth() * .25F;
        boolean stagger = !wounded && before > threshold && getHealth() <= threshold;
        if (stagger) wounded = true;
        if (getSkillId() == 0) return;
        EchoKind kind = getKind();
        boolean mirror = mirrorGuarding();
        if (!stagger && authored.windingUp()
            && !explosive
            && !EncounterDamage.radiation(source)
            && source.getEntity() instanceof EntityPlayer player
            && valid(player)) {
            boolean melee = !source.isMagicDamage() && contact(source, ranged);
            if (mirror) {
                // A real projectile, never a beam, explosion or reflected spell. Lock once per raised shield.
                boolean shot = source.getSourceOfDamage() instanceof EntityArrow
                    || source.getSourceOfDamage() instanceof EntityWeaponProjectile;
                stagger = melee || shot && !squad.blocks(player) && canEntityBeSeen(player);
                if (!stagger && shot && mirrorAge() < 0 && authored.catchShot(player)) phase(getSkillTicks() + 1);
            } else stagger = melee && (kind == EchoKind.DI07 || kind == EchoKind.DI08);
        }
        if (!stagger) return;
        // Keep the normal recovery. Already launched bolts and living brood are independent of the cast.
        cooldown = Math.max(cooldown, authored.cooldown(getSkillId()));
        squad.cancel();
        skill(0, 0);
        phase(mirror ? -1 : -2);
    }

    /** Granting and consuming an industrial counter must classify the same direct player hit. */
    boolean industrialMelee(DamageSource source, boolean ranged) {
        return source != null && !source.isMagicDamage()
            && !EncounterDamage.radiation(source)
            && !EncounterDamage.explosion(source)
            && !EncounterDamage.infinity(source)
            && contact(source, ranged);
    }

    boolean contact(DamageSource source, boolean ranged) {
        if (ranged || !(source.getEntity() instanceof EntityPlayer) || source.getSourceOfDamage() != source.getEntity())
            return false;
        EntityPlayer player = (EntityPlayer) source.getEntity();
        return valid(player) && EncounterHitboxes.attackDistanceSq(player, this) < 36;
    }

    static boolean rangedDamage(DamageSource source) {
        return EncounterDamage.ranged(source);
    }

    @Override
    public int getTotalArmorValue() {
        return getKind() == EchoKind.DC02 ? 12 + getCombatPhase() * 2
            : getKind() == EchoKind.DC08 ? 8 : super.getTotalArmorValue();
    }

    public boolean hasReinforcedBones() {
        return getKind() == EchoKind.DC02 && dataWatcher.getWatchableObjectInt(16) > 0;
    }

    @Override
    public void moveEntityWithHeading(float strafe, float forward) {
        if (industrialFrozen() || getPhaseLockTicks() > 0 || getKind() == EchoKind.DO02 || isCourtBattle()) {
            motionX = motionY = motionZ = 0;
            return;
        }
        if (!getKind().flies()) {
            if (getKind().stationary()) {
                motionX = motionZ = 0;
                strafe = forward = 0;
            }
            super.moveEntityWithHeading(strafe, forward);
            return;
        }
        // EntityLivingBase's normal path applies gravity even when combat AI is idle or spawning.
        moveFlying(strafe, forward, .025F);
        if (!loadedDroneStep(motionX, motionZ)) motionX = motionY = motionZ = 0;
        moveEntity(motionX, motionY, motionZ);
        motionX *= .8;
        motionY *= .8;
        motionZ *= .8;
        fallDistance = 0;
    }

    boolean loadedDroneStep(double dx, double dz) {
        return loadedStep(dx, dz, width * .5);
    }

    private boolean loadedStep(double dx, double dz, double half) {
        int minX = ((int) Math.floor(Math.min(posX, posX + dx) - half)) >> 4;
        int maxX = ((int) Math.floor(Math.max(posX, posX + dx) + half)) >> 4;
        int minZ = ((int) Math.floor(Math.min(posZ, posZ + dz) - half)) >> 4;
        int maxZ = ((int) Math.floor(Math.max(posZ, posZ + dz) + half)) >> 4;
        for (int cx = minX; cx <= maxX; cx++) for (int cz = minZ; cz <= maxZ; cz++) if (!worldObj.getChunkProvider()
            .chunkExists(cx, cz)) return false;
        return true;
    }

    double arenaX() {
        return anchorX;
    }

    double arenaZ() {
        return anchorZ;
    }

    boolean withinArena(double x, double z, double limit) {
        double dx = x - anchorX, dz = z - anchorZ;
        return dx * dx + dz * dz <= limit * limit;
    }

    private double cornerDistanceSq(double offsetX, double offsetZ, double half) {
        double x = Math.abs(posX + offsetX - battlefieldX()) + half;
        double z = Math.abs(posZ + offsetZ - battlefieldZ()) + half;
        return x * x + z * z;
    }

    /** Test the whole swept body. An unloaded corner, unsupported sole or projecting shoulder stops this step. */
    boolean clearStep(double startX, double startZ, double dx, double dz, double limit) {
        double ox = posX + startX - anchorX, oz = posZ + startZ - anchorZ;
        double x = ox + dx, z = oz + dz;
        if (x * x + z * z > limit * limit && x * x + z * z >= ox * ox + oz * oz) return false;
        double half = width * .5;
        if (hasBattlefield()) {
            AxisAlignedBB body = EncounterHitboxes.attackBounds(this);
            half = (body.maxX - body.minX) * .5;
            double edge = cornerDistanceSq(startX + dx, startZ + dz, half);
            // A legacy save or enlarged body can start astride the rim. Only inward recovery is legal there.
            if (edge > battlefieldRadius() * battlefieldRadius() && edge >= cornerDistanceSq(startX, startZ, half))
                return false;
        }
        if (!loadedStep(startX + dx, startZ + dz, half)) return false;
        AxisAlignedBB swept = boundingBox.getOffsetBoundingBox(startX, 0, startZ)
            .addCoord(dx, 0, dz);
        if (!worldObj.getCollidingBoundingBoxes(this, swept)
            .isEmpty()) return false;
        if (getKind().flies()) return true;
        if (!hasBattlefield()) {
            // Standalone encounters allow edges under the outer chassis.
            double inset = width * .35;
            AxisAlignedBB support = boundingBox.contract(inset, 0, inset)
                .getOffsetBoundingBox(startX + dx, -.5, startZ + dz);
            return !worldObj.getCollidingBoundingBoxes(this, support)
                .isEmpty();
        }
        // A sliver of the old footprint must not support the entire chassis over a drop.
        int floor = (int) Math.floor(swept.minY - .01);
        for (int bx = (int) Math.floor(swept.minX + .01); bx < swept.maxX - .01; bx++) {
            for (int bz = (int) Math.floor(swept.minZ + .01); bz < swept.maxZ - .01; bz++) {
                AxisAlignedBB support = worldObj.getBlock(bx, floor, bz)
                    .getCollisionBoundingBoxFromPool(worldObj, bx, floor, bz);
                if (support == null || support.maxY < swept.minY - .5) return false;
            }
        }
        return true;
    }

    /** Predict the exact stride count that can be advertised. The server rechecks each stride at contact. */
    double arenaTravel(double dx, double dz, double limit) {
        double length = Math.hypot(dx, dz);
        if (!(length > 0) || !Double.isFinite(length) || !Double.isFinite(limit)) return 0;
        double sx = dx / length * FoundryClock.CHARGE_STEP, sz = dz / length * FoundryClock.CHARGE_STEP;
        int steps = Math.min(FoundryClock.CHARGE_STEPS, (int) Math.floor(limit / FoundryClock.CHARGE_STEP + 1E-8));
        int i = 0;
        while (i < steps && clearStep(i * sx, i * sz, sx, sz, 23)) i++;
        return i * FoundryClock.CHARGE_STEP;
    }

    boolean arenaStep(double dx, double dz, double limit) {
        double distance = Math.hypot(dx, dz);
        if (!Double.isFinite(distance) || distance > 64 || !Double.isFinite(limit)) return false;
        int count = Math.max(1, (int) Math.ceil(distance / .6 - 1E-8));
        double sx = dx / count, sz = dz / count;
        for (int i = 0; i < count; i++) if (!clearStep(i * sx, i * sz, sx, sz, limit)) return false;
        super.moveEntity(dx, 0, dz);
        return true;
    }

    /** Vanilla push, knockback and navigation must respect the same limits as authored lunges. */
    @Override
    public void moveEntity(double dx, double dy, double dz) {
        if (!worldObj.isRemote && hasBattlefield() && isMajorBoss()) {
            if (dx != 0 || dz != 0) {
                double limit = getKind() == EchoKind.DC02 ? 23
                    : getKind() == EchoKind.DC08 ? 12 : isCourtBattle() ? 7 : 6;
                if (!arenaStep(dx, dz, limit)) motionX = motionZ = 0;
            }
            motionY = 0;
            return;
        }
        super.moveEntity(dx, dy, dz);
    }

    void towardsCenter(double speed) {
        double length = Math.sqrt(getDistanceSq(anchorX, posY, anchorZ));
        if (length > speed) arenaStep((anchorX - posX) * speed / length, (anchorZ - posZ) * speed / length, length);
    }

    void flyToward(double x, double y, double z, double speed) {
        if (brood != null && HiveBrood.enhanced(this)) speed *= 1.2;
        getNavigator().clearPathEntity();
        double dx = x - posX, dy = y - posY, dz = z - posZ;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < .25) {
            motionX = motionY = motionZ = 0;
        } else {
            motionX = dx / length * speed;
            motionY = dy / length * speed;
            motionZ = dz / length * speed;
        }
    }

    boolean tickPhaseTransition() {
        if (getPhaseLockTicks() <= 0) return false;
        dataWatcher.updateObject(14, getPhaseLockTicks() - 1);
        getNavigator().clearPathEntity();
        motionX = motionY = motionZ = 0;
        return true;
    }

    @Override
    public void onLivingUpdate() {
        super.onLivingUpdate();
        if (rigUntil != 0) updateRigFrustum();
        if (worldObj.isRemote || !isEntityAlive()) return;
        if (nightSpawn && EchoWorldEvents.retirePatrol(this)) return;
        if (!initialized) {
            initializeEcho(getKind(), "", posX, posY, posZ, false);
        }
        // Birth and revival keep their own timeline. A reset boss waits for the next challenger at tick zero.
        if (tickIndustrialRevival()) return;
        if (isMajorBoss() && (!hasBattlefield() || !awakening())) {
            if (!prepareRound()) {
                if (getEncounterState() != IDLE) state(IDLE);
                return;
            }
            if (isFinalBattle()) {
                if (getEncounterState() != COMBAT) state(COMBAT);
                if (!(getAttackTarget() instanceof EntityPlayer player) || !valid(player))
                    setAttackTarget(acquire(true));
            }
            if (getKind().isHeavy()) industrialCombat.tickTimers();
            else if (isObserverBattle()) tickResistance();
            else if (court != null) court.tickStatus();
        }
        if (tickPhaseTransition()) return;
        if (industrialBoss())
            com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime.rememberBossState(this);
        if (brood != null) {
            if (brood.tick(battleOwner())) return;
        } else if (isSummonedEcho() && (--summonedLifetime <= 0 || !ownerPresent())) {
            setDead();
            return;
        }
        if (tickDemonstration()) return;
        if (isFinalBattle()) {
            if (awakening()) {
                int age = dataWatcher.getWatchableObjectInt(28) + 1;
                dataWatcher.updateObject(28, age);
                // Spawn runs before the arena recalls distant players. Let both clients finish the transfer.
                if (age == 10) playSound(combatSound("birth"), 1.85F, 1);
                return;
            }
            if (isCourtBattle()) {
                if (court == null) court = new CourtCombat(this);
                court.tick();
            } else {
                if (observer == null) observer = new ObserverCombat(this);
                observer.tick();
            }
            return;
        }
        if (lightningCooldown > 0) lightningCooldown--;
        if (authoredKind() && dataWatcher.getWatchableObjectInt(28) < authored.spawnDuration()) {
            dataWatcher.updateObject(28, dataWatcher.getWatchableObjectInt(28) + 1);
            if (cooldown > 0) cooldown--;
            getNavigator().clearPathEntity();
            return;
        }
        if (getKind().isRitual()) {
            noClip = true;
            motionX = motionY = motionZ = 0;
            setPosition(anchorX, anchorY, anchorZ);
            phase(++ritualTicks);
            if (ritualTicks >= 600) setDead();
            return;
        }
        if (dormant()) {
            if (getSkillId() != 0 || foundryExposureTicks() > 0 || hiveActive()) stopEffects();
            skill(0, 0);
            setAttackTarget(null);
            getNavigator().clearPathEntity();
            if (getDistanceSq(anchorX, anchorY, anchorZ) > 1) returnHome();
            faceHome();
            return;
        }
        if (cooldown > 0) cooldown--;
        if (getKind().isMinor() && getEncounterState() == RETURNING && getDistanceSq(anchorX, anchorY, anchorZ) <= 1) {
            motionX = motionZ = 0;
            if (getKind().flies()) motionY = 0;
            getNavigator().clearPathEntity();
            if (getAttackTarget() == null) state(IDLE);
            cooldown = Math.max(40, cooldown);
        }
        EntityLivingBase target = getAttackTarget();
        double limit = leash() * leash();
        boolean outside = getDistanceSq(anchorX, anchorY, anchorZ) > limit;
        boolean lost = !(target instanceof EntityPlayer p) || !valid(p)
            || target.getDistanceSq(anchorX, anchorY, anchorZ) > limit;
        // A locked cast belongs to the encounter. Replace a departing player before clearing its effects.
        if (lost && !outside && getKind().isHeavy()) {
            EntityPlayer next = acquire(getSkillId() != 0);
            if (next != null) {
                setAttackTarget(next);
                target = next;
                returnTicks = pathFailures = 0;
                lost = false;
            }
        }
        if (lost || outside) {
            if (getSkillId() != 0) {
                stopEffects();
                skill(0, 0);
                cooldown = Math.max(20, cooldown);
            }
            if (target != null) setAttackTarget(null);
            if (getDistanceSq(anchorX, anchorY, anchorZ) > 1) {
                returnHome();
                return;
            }
            if (!getKind().isHeavy() && getEncounterState() == IDLE && (ticksExisted + getEntityId()) % 8 != 0) {
                if (getHealth() < getMaxHealth()) heal(getKind().hasBossBar() ? 2 : .25F);
                return;
            }
            EntityPlayer candidate = getKind().isHeavy() ? null : acquire();
            if (candidate == null) {
                if (foundryExposureTicks() > 0 || hiveActive()) industrialCombat.cancel();
                if (getEncounterState() != IDLE) state(IDLE);
                if (!hasBattlefield() && getHealth() < getMaxHealth()) heal(getKind().hasBossBar() ? 2 : .25F);
                getNavigator().clearPathEntity();
                faceHome();
                return;
            }
            setAttackTarget(candidate);
            target = candidate;
            state(COMBAT);
            returnTicks = pathFailures = 0;
        }
        if (getEncounterState() != COMBAT) state(COMBAT);
        if (getKind().isHeavy()) {
            if (getSkillId() == 0 && foundryExposureTicks() == 0) {
                faceEntity(target, 16, 16);
                getLookHelper().setLookPositionWithEntity(target, 30, 30);
            }
            industrialCombat.tick((EntityPlayer) target);
            return;
        }
        cooldown = squad.tick((EntityPlayer) target, cooldown);
    }

    boolean canAssist(EntityPlayer player) {
        return initialized && isEntityAlive()
            && getEncounterState() == IDLE
            && getAttackTarget() == null
            && !dormant()
            && player.getDistanceSq(anchorX, anchorY, anchorZ) < leash() * leash()
            && canReachFromRoot(player)
            && canEntityBeSeen(player);
    }

    boolean sameSquad(EntityOldEcho ally) {
        if (ally == this || ally.worldObj != worldObj
            || !ally.isEntityAlive()
            || ally.getKind()
                .isHeavy()
            || ally.getKind()
                .isRitual()
            || ally.getKind() == EchoKind.DO02) return false;
        if (isSummonedEcho() || ally.isSummonedEcho())
            return isSummonedBy(ally) || ally.isSummonedBy(this) || summoner != null && summoner.equals(ally.summoner);
        return nightSpawn == ally.nightSpawn && EchoSquadCombat.sameSite(getEncounterId(), ally.getEncounterId());
    }

    private void returnHome() {
        if (getEncounterState() != RETURNING) {
            state(RETURNING);
            stopEffects();
            skill(0, 0);
            returnTicks = pathFailures = 0;
            getNavigator().clearPathEntity();
        }
        if (!hasBattlefield()) heal(getKind().hasBossBar() ? 4 : .5F);
        returnTicks++;
        // A shut gate may block a foot patrol indefinitely. Fliers have no navigator to report a failed path.
        // Re-engage only from within the original leash and only through the normal sight and reach filters.
        if (getKind().isMinor() && (returnTicks >= 80 || pathFailures >= 3)
            && returnTicks % 20 == 0
            && !dormant()
            && getDistanceSq(anchorX, anchorY, anchorZ) <= leash() * leash()) {
            EntityPlayer nearby = acquire();
            if (nearby != null) {
                getNavigator().clearPathEntity();
                motionX = motionZ = 0;
                if (getKind().flies()) motionY = 0;
                state(COMBAT);
                setAttackTarget(nearby);
                cooldown = Math.max(cooldown, 12);
                returnTicks = pathFailures = 0;
                return;
            }
        }
        if (getKind().flies()) {
            flyToward(anchorX, anchorY, anchorZ, .32);
            if (getDistanceSq(anchorX, anchorY, anchorZ) < .25) state(IDLE);
            return;
        }
        if (ticksExisted % 10 == 0 && !getNavigator().tryMoveToXYZ(anchorX, anchorY, anchorZ, 1)) pathFailures++;
        if (getDistanceSq(anchorX, anchorY, anchorZ) < 1) {
            motionX = motionY = motionZ = 0;
            getNavigator().clearPathEntity();
            state(IDLE);
            cooldown = Math.max(40, cooldown);
        }
    }

    public int getCombatPhase() {
        if (!isMajorBoss() || awakening()) return 1;
        return BossVitality.phase(getHealth(), getMaxHealth());
    }

    private boolean hiveActive() {
        return industrialCombat != null && industrialCombat.hasHiveActivity();
    }

    private void stopEffects() {
        if (isCourtBattle()) {
            if (court != null) court.cancel();
        } else if (isObserverBattle()) {
            if (observer != null) observer.cancel();
        } else if (industrialCombat != null) industrialCombat.cancel();
        else squad.cancel();
    }

    @Override
    protected void resetBattle() {
        if (deathRecorded || getEncounterState() == DYING || industrialFrozen()) return;
        if (court != null) court.cancel(true);
        else stopEffects();
        skill(0, 0);
        dataWatcher.updateObject(12, 0);
        dataWatcher.updateObject(14, 0);
        dataWatcher.updateObject(16, 0);
        dataWatcher.updateObject(17, 0);
        setTarget(null);
        setAttackTarget(null);
        setRevengeTarget(null);
        getNavigator().clearPathEntity();
        motionX = motionY = motionZ = 0;
        fallDistance = 0;
        setPosition(anchorX, anchorY, anchorZ);
        faceHome();
        returnTicks = pathFailures = hurtResistantTime = hurtTime = 0;
        cooldown = 40;
        summonBudget = 8;
        restoreHealth(getMaxHealth());
        state(IDLE);
        HistoryEvents.clearParticipation(this);
        if (isFinalBattle()) {
            if (isCourtBattle()) court = new CourtCombat(this);
            else {
                convulsion = convulsionRecovery = resistanceClock = 0;
                observer = new ObserverCombat(this);
                updateResistance();
            }
            FictionTimeline.get(worldObj)
                .markDirty();
        } else {
            industrialCombat = industrialCombat.nextRound();
            if (industrialBoss()) RemasterRuntime.rememberBossState(this);
        }
    }

    @Override
    public void onDeath(DamageSource source) {
        if (isApparition()) {
            beginDemonstrationDeath();
            return;
        }
        if (dead || deathRecorded) return;
        if (!worldObj.isRemote && isMajorBoss()) {
            // Reject before Forge death/loot hooks, never resurrect after publishing a death.
            if (getHealth() > 0) return;
            if (awakening() || getPhaseLockTicks() > 0 || protectedBossHealth > 0) {
                setHealth(
                    BossVitality.phase(protectedBossHealth, getMaxHealth()) == 4 ? Math.max(1, protectedBossHealth)
                        : 0);
                deathTime = 0;
                return;
            }
        }
        super.onDeath(source);
        if (!dead && !worldObj.isRemote && getHealth() <= 0) {
            restoreHealth(1);
            deathTime = 0;
            return;
        }
        if (dead && !worldObj.isRemote && !deathRecorded) {
            deathRecorded = true;
            if (brood != null) brood.died();
            if (isFinalBattle() || getSkillId() != 0 || foundryExposureTicks() > 0 || hiveActive()) stopEffects();
            if (!isSummonedEcho() && getEncounterId().startsWith("echo:"))
                RuinObjectives.onGuardDeath(worldObj, getEncounterId(), getPlatformId(), objectiveZone);
            state(DYING);
            skill(0, 0);
            if (!isSummonedEcho()) MinecraftForge.EVENT_BUS.post(new EchoDeathEvent(this, source));
        }
    }

    @Override
    public int getDeathAnimationDuration() {
        if (HiveBrood.egg(this)) return 1;
        return getKind() == EchoKind.DO02 || isCourtBattle() ? 240
            : getKind() == EchoKind.DR09 ? 200 : getKind().hasBossBar() ? 140 : 100;
    }

    @Override
    public int getDeathAnimationHoldTicks() {
        return getKind() == EchoKind.DR09 ? 80 : 12;
    }

    @Override
    public boolean isGoldenDeath() {
        return getKind() == EchoKind.DR09;
    }

    private String combatSound(String event) {
        return "gtsr:" + (getKind() == EchoKind.DC02 ? "colossus."
            : getKind() == EchoKind.DC08 ? "hive." : "entity." + getKind().code + ".") + event;
    }

    @Override
    protected String getLivingSound() {
        return getKind().isRitual() || awakening() || isMajorBoss() && getSkillId() != 0 ? null : combatSound("idle");
    }

    @Override
    protected String getHurtSound() {
        return combatSound("hurt");
    }

    @Override
    protected String getDeathSound() {
        return combatSound("death");
    }

    @Override
    protected float damageSoundGain(boolean death) {
        if (!hiveSummon || summonOwner == null
            || summonOwner.isDead
            || summonOwner.worldObj != worldObj
            || !(summonOwner.industrialCombat instanceof HiveCombat hive)) return 1;
        return hive.choir.voices.gain(worldObj.getTotalWorldTime(), death);
    }

    @Override
    protected void onDeathUpdate() {
        if (!worldObj.isRemote && isMajorBoss()
            && !dead
            && !deathRecorded
            && (awakening() || getPhaseLockTicks() > 0 || protectedBossHealth > 0)) {
            setHealth(
                BossVitality.phase(protectedBossHealth, getMaxHealth()) == 4 ? Math.max(1, protectedBossHealth) : 0);
            deathTime = 0;
            return;
        }
        deathTime++;
        syncDeathAnimation();
        finishDeathAnimation();
    }

    @Override
    protected int getExperiencePoints(EntityPlayer player) {
        return isSummonedEcho() || getKind() == EchoKind.DO02 ? 0 : super.getExperiencePoints(player);
    }

    @Override
    protected void dropFewItems(boolean hit, int looting) {
        if (worldObj.isRemote || isSummonedEcho() || isApparition()) return;
        if (isCourtBattle()) {
            entityDropItem(new ItemStack(LoreRegistry.heterogeneousCore), .35F);
            return;
        }
        if (isObserverBattle()) {
            entityDropItem(new ItemStack(LoreRegistry.causalFragment), .35F);
            return;
        }
        EchoKind kind = getKind();
        if (!kind.isMinor() && !kind.isHeavy()) return;
        Item witness = LoreRegistry.RELICS.get(LoreSources.bossRelic(kind));
        if (!nightSpawn && witness != null) entityDropItem(new ItemStack(witness), .1F);
        EchoLoot.drop(this, kind.code);
    }

    @Override
    @cpw.mods.fml.common.Optional.Method(modid = "mobsinfo")
    public void provideDropsInformation(ArrayList<MobDrop> drops) {
        // The original shared ID is retained for old saves, summons and scripted appearances only.
        if (getClass() == EntityOldEcho.class) return;
        EchoKind kind = getKind();
        Item witness = LoreRegistry.RELICS.get(LoreSources.bossRelic(kind));
        if (witness != null) drops.add(MobDrop.create(witness));
        EchoLoot.describe(drops, kind.code);
    }

    @Override
    public void writeEntityToNBT(NBTTagCompound n) {
        super.writeEntityToNBT(n);
        // Upgrade an existing actor on its next native save, without replacing it in a live chunk.
        if (registeredKind == null && n.hasKey("id") && !isSummonedEcho() && !isApparition())
            n.setString("id", EchoSpecies.entityName(getKind()));
        if (industrialCombat != null) industrialCombat.write(n);
        authored.write(n);
        squad.write(n);
        n.setInteger("objectiveLayout", objectiveLayout);
        n.setInteger("objectiveZone", objectiveZone);
        n.setBoolean("objectiveBoss", objectiveBoss);
        n.setString("echoKind", getKind().code);
        if (isMajorBoss()) n.setInteger("echoVitality", BossVitality.ECHO_SCHEMA);
        if (isObserverBattle()) {
            n.setInteger("observerConvulsion", convulsion);
            n.setInteger("observerRecovery", convulsionRecovery);
            n.setInteger("observerResistance", resistanceClock);
            n.setBoolean("reactorScar", reactorScar);
            if (observer != null) observer.write(n);
        }
        if (isCourtBattle() && court != null) court.write(n);
        n.setBoolean("echoInitialized", initialized);
        n.setBoolean("echoNight", nightSpawn);
        if (wounded) n.setBoolean("echoWounded", true);
        n.setBoolean("echoDeathRecorded", deathRecorded);
        n.setInteger("echoCooldown", cooldown);
        n.setInteger("echoReturn", returnTicks);
        n.setInteger("echoPathFailures", pathFailures);
        n.setInteger("echoRitualTicks", ritualTicks);
        n.setInteger("echoPhaseLockTicks", getPhaseLockTicks());
        n.setInteger("echoSkillAnnouncementSerial", getSkillAnnouncementSerial());
        n.setInteger("echoAnnouncedSkill", getAnnouncedSkill());
        n.setInteger("echoSkill", getSkillId());
        n.setInteger("echoSkillTicks", getSkillTicks());
        n.setInteger("echoSummonBudget", summonBudget);
        n.setInteger("echoSummonedLifetime", summonedLifetime);
        n.setString("echoSummoner", summoner == null ? "" : summoner.toString());
        if (hiveSummon) {
            n.setBoolean("echoHiveSummon", true);
            n.setInteger("echoBroodPhase", broodPhase);
            n.setInteger("echoBroodRound", broodRound);
        }
        n.setBoolean("echoControlledFinished", controlledFinished);
        n.setBoolean("echoControlledPrepared", controlledPrepared);
        n.setInteger("echoLightningCooldown", lightningCooldown);
        n.setInteger("echoSpawnTicks", dataWatcher.getWatchableObjectInt(28));
        n.setInteger("industrialBossStage", getIndustrialBossStage());
        n.setInteger("industrialRevivalTicks", getRevivalTicks());
        if (brood != null) brood.write(n);
    }

    /** Retired rollout identities migrate only while reading saved entities. */
    private static EchoKind savedEchoKind(String code) {
        return EchoKind.byCode(code);
    }

    @Override
    public void readEntityFromNBT(NBTTagCompound n) {
        objectiveLayout = n.getInteger("objectiveLayout");
        objectiveZone = n.hasKey("objectiveZone") ? n.getInteger("objectiveZone") : -1;
        objectiveBoss = n.getBoolean("objectiveBoss");
        EchoKind kind;
        boolean retiredAlias;
        try {
            kind = registeredKind == null ? savedEchoKind(n.getString("echoKind")) : registeredKind;
            retiredAlias = registeredKind == null && !kind.code.equalsIgnoreCase(n.getString("echoKind"));
        } catch (IllegalArgumentException e) {
            kind = EchoKind.DR01;
            retiredAlias = false;
        }
        configure(kind, false);
        NBTTagCompound body = n;
        if (kind == EchoKind.DO02) {
            body = (NBTTagCompound) n.copy();
            body.setInteger("encounterDeathXP", 0);
            body.setBoolean("encounterDeathXPReleased", true);
        }
        boolean previous = restoringHealth;
        restoringHealth = true;
        try {
            super.readEntityFromNBT(body);
        } finally {
            restoringHealth = previous;
        }
        float loadedMax = getMaxHealth(), loadedHealth = getHealth();
        configure(kind, false);
        String savedName = n.getString("CustomName");
        if (savedName.isEmpty() || savedName.equals(kind.taggedName)) {
            nameEcho(kind);
        } else if (retiredAlias) {
            for (EchoKind old : EchoKind.values()) {
                if (old.canonical() == kind && savedName.equals(old.taggedName)) {
                    nameEcho(kind);
                    break;
                }
            }
        }
        if (retiredAlias || (kind.isMinor() || isApparition()) && loadedMax != getMaxHealth()) {
            // Preserve injury and death across both retired identities and changes to the active roster.
            float fraction = Float.isFinite(loadedMax) && loadedMax > 0 && Float.isFinite(loadedHealth)
                ? Math.max(0, Math.min(1, loadedHealth / loadedMax))
                : 0;
            restoreHealth(getMaxHealth() * fraction);
        } else if (isMajorBoss()) {
            // Scale only legacy base health. Never multiply a new save's active attribute modifiers.
            if (n.getInteger("echoVitality") < BossVitality.ECHO_SCHEMA && loadedMax > 0 && loadedMax != getMaxHealth())
                restoreHealth(BossVitality.rescale(loadedHealth, loadedMax, getMaxHealth()));
            protectedBossHealth = getHealth();
        }
        initialized = n.getBoolean("echoInitialized");
        nightSpawn = n.getBoolean("echoNight");
        wounded = n.getBoolean("echoWounded");
        deathRecorded = n.getBoolean("echoDeathRecorded");
        cooldown = Math.max(0, n.getInteger("echoCooldown"));
        returnTicks = n.getInteger("echoReturn");
        pathFailures = n.getInteger("echoPathFailures");
        ritualTicks = Math.max(0, n.getInteger("echoRitualTicks"));
        skill(Math.max(0, Math.min(5, n.getInteger("echoSkill"))), Math.max(0, n.getInteger("echoSkillTicks")));
        summonBudget = n.hasKey("echoSummonBudget") ? Math.max(0, Math.min(8, n.getInteger("echoSummonBudget"))) : 8;
        summonedLifetime = Math.max(0, Math.min(1200, n.getInteger("echoSummonedLifetime")));
        String savedOwner = n.getString("echoSummoner");
        try {
            summoner = savedOwner.isEmpty() ? null : UUID.fromString(savedOwner);
        } catch (IllegalArgumentException malformed) {
            summoner = new UUID(0, 0); // Retire an invalid summon instead of turning it into a wild spawn.
        }
        if (isSummonedEcho()) summonBudget = 0;
        hiveSummon = isSummonedEcho() && n.getBoolean("echoHiveSummon");
        if (hiveSummon && n.hasKey("broodDimension")
            && n.getInteger("broodDimension") != worldObj.provider.dimensionId) {
            // An inter-world copy owns neither a seat nor a loss in the destination world's ledger.
            super.setDead();
            return;
        }
        broodPhase = hiveSummon ? n.getInteger("echoBroodPhase") : 0;
        broodRound = hiveSummon ? Math.max(0, n.getInteger("echoBroodRound")) : 0;
        summonOwner = null;
        brood = hiveSummon ? HiveBrood.read(this, n) : null;
        controlledFinished = n.getBoolean("echoControlledFinished");
        controlledPrepared = n.getBoolean("echoControlledPrepared");
        lightningCooldown = Math.max(0, Math.min(200, n.getInteger("echoLightningCooldown")));
        dataWatcher.updateObject(
            28,
            n.hasKey("echoSpawnTicks") ? Math.max(0, Math.min(120, n.getInteger("echoSpawnTicks"))) : 120);
        if (industrialBoss()) {
            objectiveLayout = 2;
            objectiveBoss = true;
        }
        bindRuinBattlefield();
        if (industrialBoss()) dataWatcher.updateObject(28, 120);
        dataWatcher.updateObject(
            29,
            n.hasKey("industrialBossStage") ? Math.max(0, Math.min(3, n.getInteger("industrialBossStage")))
                : industrialBoss() ? 0 : 2);
        dataWatcher.updateObject(30, Math.max(0, Math.min(208, n.getInteger("industrialRevivalTicks"))));
        if (industrialFrozen())
            restoreHealth(getIndustrialBossStage() == 0 ? 1 : 1 + (getMaxHealth() - 1) * getRevivalTicks() / 208F);
        if (industrialCombat != null) industrialCombat.read(n);
        authored.read(n);
        squad.read(n);
        dataWatcher.updateObject(14, Math.max(0, Math.min(60, n.getInteger("echoPhaseLockTicks"))));
        dataWatcher.updateObject(18, Math.max(0, n.getInteger("echoSkillAnnouncementSerial")));
        int announcement = n.getInteger("echoAnnouncedSkill");
        int group = TechniqueSlots.kind(kind);
        dataWatcher.updateObject(
            17,
            announcement > 0 && announcement <= (group == 0 ? 10 : TechniqueSlots.capacity(group)) ? announcement : 0);
        if (isFinalBattle()) {
            if (isCourtBattle()) {
                court = new CourtCombat(this);
                court.read(n);
            } else {
                legacyDuel = n.getInteger("echoVitality") < 2;
                if (legacyDuel) {
                    anchorY += 4;
                    setPosition(posX, posY + 4, posZ);
                }
                observer = new ObserverCombat(this);
                observer.read(n);
                convulsion = Math.max(0, Math.min(CONVULSION_TICKS, n.getInteger("observerConvulsion")));
                convulsionRecovery = Math.max(0, Math.min(RECOVERY_TICKS, n.getInteger("observerRecovery")));
                resistanceClock = Math.floorMod(n.getInteger("observerResistance"), 240);
                reactorScar = n.getBoolean("reactorScar");
                updateResistance();
            }
            controlledFinished = controlledPrepared = false;
            initialized = true;
            skill(0, 0);
            state(
                deathRecorded || getHealth() <= 0 ? DYING
                    : hasBattlefield() && !n.getBoolean("battleActive") ? IDLE : COMBAT);
        } else if (kind == EchoKind.DO02) {
            initialized = true;
            summoner = null;
            summonedLifetime = summonBudget = 0;
            objectiveLayout = 0;
            objectiveZone = -1;
            objectiveBoss = false;
            deathRecorded = false;
            setAttackTarget(null);
            authored.cancel();
            skill(0, 0);
            dataWatcher.updateObject(14, 0);
            dataWatcher.updateObject(17, 0);
            dataWatcher.updateObject(18, 0);
            if (controlledFinished || getHealth() <= 0) {
                controlledFinished = true;
                state(DYING);
                restoreHealth(0);
            } else state(IDLE);
        }
        if (isMajorBoss() && !awakening()) resumeLegacyRound(n);
        // A fresh telegraph is required for every attack after a reload.
        if (retiredAlias || (!kind.isHeavy() && !kind.isRitual() && kind != EchoKind.DO02)) {
            squad.cancel();
            skill(0, 0);
            cooldown = Math.max(40, cooldown);
            if (retiredAlias) {
                dataWatcher.updateObject(14, 0);
                dataWatcher.updateObject(17, 0);
                if (getHealth() > 0 && getEncounterState() != DYING) state(IDLE);
            }
        }
    }

    @Override
    public void setDead() {
        if (initialized && !worldObj.isRemote && isMajorBoss()) {
            if (court != null) court.cancel(true);
            else if (industrialCombat instanceof HiveCombat hive) hive.remove();
            else stopEffects();
        } else if (squad != null) squad.cancel();
        // Chunk unloading detaches the actor without setDead. Only an explicit removal vacates a living seat.
        if (brood != null && !deathRecorded && !worldObj.isRemote) brood.died();
        super.setDead();
    }
}
