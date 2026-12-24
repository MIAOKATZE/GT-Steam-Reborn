// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind.BattleStyle;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterHitboxes;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;

/** Server owns combat, while clients consume watched animation phases. */
public class EntityOldEcho extends EntityEncounterBase
    implements cpw.mods.fml.common.registry.IEntityAdditionalSpawnData {

    public static final int IDLE = 0, COMBAT = 1, RETURNING = 2, DYING = 4;
    public static final int DEMONSTRATION_BIRTH_TICKS = 120, DEMONSTRATION_DEATH_START = 200,
        DEMONSTRATION_END_TICKS = 440;
    private boolean initialized, nightSpawn, deathRecorded;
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
    private final AuthoredEchoAbilities authored = new AuthoredEchoAbilities(this);
    final EchoSquadCombat squad = new EchoSquadCombat(this, authored);
    private final EchoIndustrialCombat industrialCombat = new EchoIndustrialCombat(this);
    private MimeticCombat mimetic;
    private int summonBudget = 8, summonedLifetime;
    private String summoner = "";
    private EntityOldEcho summonOwner;
    private boolean controlledPrepared, controlledFinished;
    private int lightningCooldown;
    private boolean restoringHealth, resolvingDamage, resolvingRangedDamage;
    // Last accepted server health also guards direct watcher writes at the death boundary.
    private float protectedBossHealth;

    public boolean isMimeticBattle() {
        return getKind() == EchoKind.DO02 && getEncounterId().startsWith(MimeticCombat.PREFIX);
    }

    public boolean isMajorBoss() {
        return getKind().isHeavy() || isMimeticBattle();
    }

    public boolean isApparition() {
        return getKind() == EchoKind.DO02 && !isMimeticBattle();
    }

    public boolean canInterruptBrood() {
        return getKind() == EchoKind.DC08 && industrialCombat.canInterruptBrood();
    }

    public boolean awakening() {
        return industrialFrozen()
            || isMimeticBattle() && dataWatcher.getWatchableObjectInt(28) < DEMONSTRATION_BIRTH_TICKS;
    }

    public boolean isExposed() {
        return getKind().isHeavy() ? dataWatcher.getWatchableObjectInt(16) < 0
            : isMimeticBattle() && dataWatcher.getWatchableObjectInt(16) == 1;
    }

    int mimeticDuration() {
        return authored.duration(getSkillId());
    }

    void expose(boolean active) {
        if (isMimeticBattle()) dataWatcher.updateObject(16, active ? 1 : 0);
    }

    private boolean authoredKind() {
        return getKind().style == BattleStyle.AUTHORED;
    }

    public boolean isSummonedEcho() {
        return !summoner.isEmpty();
    }

    boolean isSummonedBy(EntityOldEcho parent) {
        return summoner.equals(
            parent.getUniqueID()
                .toString());
    }

    int summonsRemaining() {
        return summonBudget;
    }

    void consumeSummon() {
        summonBudget--;
    }

    void markSummoned(EntityOldEcho parent, int lifetime) {
        summoner = parent.getUniqueID()
            .toString();
        summonOwner = parent;
        summonedLifetime = lifetime;
        summonBudget = 0;
    }

    private boolean ownerPresent() {
        if (summonOwner == null) {
            // Saves carry UUIDs, not runtime IDs. Resolve once, then use the native entity index for unloads.
            for (Object entity : worldObj.loadedEntityList) {
                if (entity instanceof EntityOldEcho && isSummonedBy((EntityOldEcho) entity)) {
                    summonOwner = (EntityOldEcho) entity;
                    break;
                }
            }
        }
        return summonOwner != null && summonOwner.isEntityAlive()
            && worldObj.getEntityByID(summonOwner.getEntityId()) == summonOwner;
    }

    /** Call before spawning the terminal apparition; the caller owns its short visible delay. */
    public boolean prepareControlledAntimeme() {
        if (worldObj.isRemote || !isApparition() || controlledPrepared || controlledFinished) return false;
        controlledPrepared = true;
        return true;
    }

    /** Explicit server-only terminal removal; never scheduled by the natural-spawn handler. */
    public boolean finishControlledAntimeme() {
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
        super(world);
        configure(EchoKind.DR01, true);
    }

    @Override
    protected void entityInit() {
        super.entityInit();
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
        getEntityAttribute(SharedMonsterAttributes.maxHealth).setBaseValue(60);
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
        if (id == 25 || id == 21) {
            EchoKind kind = getKind();
            setSize(isMimeticBattle() ? MimeticCombat.WIDTH : kind.width, kind.height);
            noClip = kind.isRitual();
            ignoreFrustumCheck = kind.isRitual() || isApparition();
        }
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
        return dataWatcher.getWatchableObjectInt(26);
    }

    public int getSkillTicks() {
        return dataWatcher.getWatchableObjectInt(27);
    }

    public void setNodeIndex(int node) {
        dataWatcher.updateObject(23, node);
    }

    public void initializeEcho(EchoKind kind, String structureId, double x, double y, double z, boolean night) {
        kind = kind.canonical();
        configure(kind, true);
        initialize(structureId == null ? "" : structureId, -1, x, y, z);
        nameEcho(kind);
        if (isMimeticBattle()) {
            mimetic = new MimeticCombat(this);
            setSize(MimeticCombat.WIDTH, kind.height);
            setPosition(x, y, z);
        }
        initialized = true;
        nightSpawn = night;
        controlledPrepared = controlledFinished = false;
        deathRecorded = false;
        ritualTicks = returnTicks = pathFailures = 0;
        cooldown = 40;
        state(isMimeticBattle() ? COMBAT : IDLE);
        skill(0, 0);
        dataWatcher.updateObject(28, 0);
        dataWatcher.updateObject(14, 0);
    }

    private void nameEcho(EchoKind kind) {
        setCustomNameTag("(旧日虚影)" + (isApparition() ? "逆模因实体" : kind.displayName));
    }

    private void configure(EchoKind kind, boolean fill) {
        kind = kind.canonical();
        dataWatcher.updateObject(25, kind.ordinal());
        setSize(isMimeticBattle() ? MimeticCombat.WIDTH : kind.width, kind.height);
        experienceValue = kind.isRitual() || kind == EchoKind.DO02 ? 0
            : kind.isHeavy() ? 100 : kind.hasBossBar() ? 30 : 8;
        getEntityAttribute(SharedMonsterAttributes.maxHealth).setBaseValue(kind.maxHealth);
        getEntityAttribute(SharedMonsterAttributes.movementSpeed).setBaseValue(kind.isHeavy() ? .12 : .20);
        getEntityAttribute(SharedMonsterAttributes.knockbackResistance).setBaseValue(kind.hasBossBar() ? 1 : .4);
        if (kind.style == BattleStyle.AUTHORED) {
            com.google.gson.JsonObject stats = AuthoredEchoAbilities.profile(kind)
                .getAsJsonObject("stats");
            getEntityAttribute(SharedMonsterAttributes.movementSpeed)
                .setBaseValue(AuthoredEchoAbilities.number(stats, "move_speed", .2));
            if (kind == EchoKind.DR08)
                getEntityAttribute(SharedMonsterAttributes.knockbackResistance).setBaseValue(.85);
        }
        boolean fixed = kind.stationary() || kind.isRitual() || kind == EchoKind.DC08 || kind == EchoKind.DO02;
        if (!fixed) {
            boolean smallCrawler = kind.code.startsWith("dr-") && kind.height <= 1 && !kind.flies();
            double minimum = kind.flies() ? .28 : smallCrawler ? .25 : .23;
            getEntityAttribute(SharedMonsterAttributes.movementSpeed).setBaseValue(
                Math.max(minimum, getEntityAttribute(SharedMonsterAttributes.movementSpeed).getBaseValue()));
        }
        if (fill) restoreHealth(kind.maxHealth);
        noClip = kind.isRitual();
        ignoreFrustumCheck = kind.isRitual() || isApparition();
    }

    void skill(int id, int ticks) {
        dataWatcher.updateObject(26, id);
        dataWatcher.updateObject(27, ticks);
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
        if (getKind() == EchoKind.DO02) {
            if (getHealth() <= 0 || controlledFinished || getEncounterState() == DYING) return "death_a";
            if (dataWatcher.getWatchableObjectInt(28) < DEMONSTRATION_BIRTH_TICKS) return "spawn";
            return isMimeticBattle() && getSkillId() > 0 ? authored.clip(getSkillId()) : "idle";
        }
        if (getHealth() <= 0 || getEncounterState() == DYING) return "death";
        if (authoredKind() && dataWatcher.getWatchableObjectInt(28) < authored.spawnDuration()) return "spawn";
        if (getKind().isRitual()) return getVisualPhaseTicks() < 80 ? "spawn" : "idle";
        if (getSkillId() != 0) {
            if (getKind() == EchoKind.DC02) return getSkillId() == 2 ? "fault_line" : "seismic_impact";
            if (getKind() == EchoKind.DC08) return getSkillId() == 1 ? "command_pulse" : "brood_mortar";
            return authored.clip(getSkillId());
        }
        return limbSwingAmount > .02F ? "walk" : "idle";
    }

    public double getVisualTicks(float partial) {
        if (getKind() == EchoKind.DO02) return getHealth() <= 0 ? getDeathAnimationTicks() + partial
            : dataWatcher.getWatchableObjectInt(28) < 120 ? dataWatcher.getWatchableObjectInt(28) + partial
                : getSkillId() > 0 ? getSkillTicks() + partial : ticksExisted + partial;
        if (getHealth() <= 0) return deathTime + partial;
        if (authoredKind() && dataWatcher.getWatchableObjectInt(28) < authored.spawnDuration())
            return dataWatcher.getWatchableObjectInt(28) + partial;
        if (getKind().isRitual()) return getVisualPhaseTicks() + partial;
        return getSkillId() != 0 ? getSkillTicks() + partial : ticksExisted + partial;
    }

    private boolean valid(EntityPlayer player) {
        return player != null && player.worldObj == worldObj
            && player.isEntityAlive()
            && !player.capabilities.isCreativeMode
            && !player.capabilities.disableDamage;
    }

    public boolean isInRangeToRenderDist(double distance) {
        return getKind().isRitual() ? distance < 256 * 256 : super.isInRangeToRenderDist(distance);
    }

    private double leash() {
        return getKind().hasBossBar() ? 48 : 24;
    }

    private EntityPlayer acquire() {
        EntityPlayer best = null;
        double distance = getKind().hasBossBar() ? 32 * 32 : 14 * 14;
        for (Object object : worldObj.playerEntities) {
            EntityPlayer player = (EntityPlayer) object;
            double d = getDistanceSqToEntity(player);
            if (valid(player) && d < distance
                && player.getDistanceSq(anchorX, anchorY, anchorZ) < leash() * leash()
                && canEntityBeSeen(player)) {
                best = player;
                distance = d;
            }
        }
        return best;
    }

    @Override
    public float getCollisionBorderSize() {
        return getKind().isRitual() ? super.getCollisionBorderSize()
            : getKind().isHeavy() || getKind() == EchoKind.DO02 ? .6F
                : getKind().hasBossBar() ? .45F : getKind().height >= 2F ? .25F : super.getCollisionBorderSize();
    }

    @Override
    public boolean canBeCollidedWith() {
        return !getKind().isRitual() && !isApparition() && super.canBeCollidedWith();
    }

    @Override
    public boolean canBePushed() {
        return !getKind().hasBossBar() && !getKind().isRitual() && super.canBePushed();
    }

    @Override
    public void applyEntityCollision(Entity entity) {
        if (!getKind().hasBossBar() && !getKind().isRitual()) super.applyEntityCollision(entity);
    }

    @Override
    public void addVelocity(double x, double y, double z) {
        if (!getKind().hasBossBar()) super.addVelocity(x, y, z);
    }

    /** Clamp the health actually accepted after Forge hurt hooks, armor and absorption. */
    @Override
    public void setHealth(float health) {
        float before = getHealth();
        boolean boss = isMajorBoss();
        if (!restoringHealth && boss && protectedBossHealth > before) before = protectedBossHealth;
        boolean transition = false;
        if (Float.isNaN(health) || health == Float.POSITIVE_INFINITY) health = Float.isFinite(before) ? before : 1;
        if (resolvingDamage && resolvingRangedDamage && boss)
            health = Math.max(health, before - BossVitality.RANGED_CAP);
        if (!restoringHealth && worldObj != null && !worldObj.isRemote && boss && before > 0) {
            if (awakening() || getPhaseLockTicks() > 0) health = before;
            else {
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
        boolean ranged = rangedDamage(source);
        if (getKind().isHeavy() && industrialCombat.rangedImmune() && ranged) return;
        boolean previous = resolvingDamage, previousRanged = resolvingRangedDamage;
        resolvingDamage = true;
        resolvingRangedDamage = ranged;
        try {
            super.damageEntity(
                source,
                isMajorBoss() && ranged ? Math.min(BossVitality.RANGED_CAP, amount) : Math.min(amount, 1.0E30F));
        } finally {
            resolvingDamage = previous;
            resolvingRangedDamage = previousRanged;
        }
        if (!Float.isFinite(getAbsorptionAmount())) setAbsorptionAmount(0);
    }

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        if (isApparition() || Float.isNaN(amount) || amount <= 0 || getPhaseLockTicks() > 0) return false;
        if (getKind().isRitual() || awakening() || (!worldObj.isRemote && dormant())) return false;
        if (isMimeticBattle() && (worldObj.isRemote || !MimeticCombat.attacker(this, source.getEntity()))) return false;
        if (!worldObj.isRemote && source.getEntity() instanceof EntityPlayer
            && valid((EntityPlayer) source.getEntity())) {
            setAttackTarget((EntityPlayer) source.getEntity());
            if (getEncounterState() != COMBAT) state(COMBAT);
        }
        if (getKind() == EchoKind.DI10 && squad.blocks(source.getEntity())) amount *= .35F;
        boolean ranged = rangedDamage(source);
        if (isMajorBoss() && ranged) {
            if (getKind().isHeavy() && industrialCombat.rangedImmune()) return false;
            amount = Math.min(BossVitality.RANGED_CAP, amount);
        }
        boolean counter = isExposed() && contact(source, ranged);
        if (counter) amount += getMaxHealth() * (isMimeticBattle() ? MimeticCombat.COUNTER_FRACTION : .025F);
        float before = getHealth();
        boolean accepted = super.attackEntityFrom(source, Math.min(amount, 1.0E30F));
        if (counter && accepted && before > getHealth()) expose(false);
        if (accepted && before > getHealth() && getKind().isHeavy() && getPhaseLockTicks() == 0 && isEntityAlive())
            industrialCombat.damaged(source, ranged);
        if (accepted && before > getHealth() && getKind() == EchoKind.DR11 && squad.interruptHeal()) cooldown = 50;
        return accepted;
    }

    boolean contact(DamageSource source, boolean ranged) {
        if (ranged || !(source.getEntity() instanceof EntityPlayer) || source.getSourceOfDamage() != source.getEntity())
            return false;
        EntityPlayer player = (EntityPlayer) source.getEntity();
        return valid(player) && EncounterHitboxes.attackDistanceSq(player, this) < 36;
    }

    static boolean rangedDamage(DamageSource source) {
        return source.isProjectile() || source instanceof net.minecraft.util.EntityDamageSourceIndirect
            || (source.getSourceOfDamage() != null && source.getSourceOfDamage() != source.getEntity());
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
        if (industrialFrozen() || getPhaseLockTicks() > 0 || getKind() == EchoKind.DO02) {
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
        double half = width * .5;
        int minX = ((int) Math.floor(Math.min(posX, posX + dx) - half)) >> 4;
        int maxX = ((int) Math.floor(Math.max(posX, posX + dx) + half)) >> 4;
        int minZ = ((int) Math.floor(Math.min(posZ, posZ + dz) - half)) >> 4;
        int maxZ = ((int) Math.floor(Math.max(posZ, posZ + dz) + half)) >> 4;
        for (int cx = minX; cx <= maxX; cx++) for (int cz = minZ; cz <= maxZ; cz++) if (!worldObj.getChunkProvider()
            .chunkExists(cx, cz)) return false;
        return true;
    }

    boolean withinArena(double x, double z, double limit) {
        double dx = x - anchorX, dz = z - anchorZ;
        return dx * dx + dz * dz <= limit * limit;
    }

    /** Large bosses may take a horizontal step only on a loaded, supported, obstacle-free footprint. */
    boolean arenaStep(double dx, double dz, double limit) {
        if (!loadedDroneStep(dx, dz)) return false;
        double x = posX + dx - anchorX, z = posZ + dz - anchorZ;
        if (x * x + z * z > limit * limit && x * x + z * z >= getDistanceSq(anchorX, posY, anchorZ)) return false;
        net.minecraft.util.AxisAlignedBB next = boundingBox.getOffsetBoundingBox(dx, 0, dz);
        if (!worldObj.getCollidingBoundingBoxes(this, next)
            .isEmpty()) return false;
        double inset = width * .35;
        if (worldObj.getCollidingBoundingBoxes(
            this,
            next.contract(inset, 0, inset)
                .getOffsetBoundingBox(0, -.5, 0))
            .isEmpty()) return false;
        moveEntity(dx, 0, dz);
        return true;
    }

    void towardsCenter(double speed) {
        double length = Math.sqrt(getDistanceSq(anchorX, posY, anchorZ));
        if (length > speed) arenaStep((anchorX - posX) * speed / length, (anchorZ - posZ) * speed / length, length);
    }

    void flyToward(double x, double y, double z, double speed) {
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
        if (worldObj.isRemote || !isEntityAlive()) return;
        if (!initialized) {
            initializeEcho(getKind(), "", posX, posY, posZ, false);
        }
        if (getKind().isHeavy()) industrialCombat.tickTimers();
        if (tickIndustrialRevival()) return;
        if (tickPhaseTransition()) return;
        if (industrialBoss())
            com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime.rememberBossState(this);
        if (isSummonedEcho() && (--summonedLifetime <= 0 || !ownerPresent())) {
            setDead();
            return;
        }
        if (tickDemonstration()) return;
        if (isMimeticBattle()) {
            if (awakening()) {
                dataWatcher.updateObject(28, dataWatcher.getWatchableObjectInt(28) + 1);
                return;
            }
            if (mimetic == null) mimetic = new MimeticCombat(this);
            mimetic.tick();
            return;
        }
        if (lightningCooldown > 0) lightningCooldown--;
        if (authoredKind() && dataWatcher.getWatchableObjectInt(28) < authored.spawnDuration()) {
            dataWatcher.updateObject(28, dataWatcher.getWatchableObjectInt(28) + 1);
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
            if (getSkillId() != 0) stopEffects();
            skill(0, 0);
            setAttackTarget(null);
            getNavigator().clearPathEntity();
            if (getDistanceSq(anchorX, anchorY, anchorZ) > 1) returnHome();
            faceHome();
            return;
        }
        if (cooldown > 0) cooldown--;
        EntityLivingBase target = getAttackTarget();
        if (!(target instanceof EntityPlayer) || !valid((EntityPlayer) target)
            || target.getDistanceSq(anchorX, anchorY, anchorZ) > leash() * leash()
            || getDistanceSq(anchorX, anchorY, anchorZ) > leash() * leash()) {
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
            EntityPlayer candidate = acquire();
            if (candidate == null) {
                if (getEncounterState() != IDLE) state(IDLE);
                if (getHealth() < getMaxHealth()) heal(getKind().hasBossBar() ? 2 : .25F);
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
            if (getSkillId() == 0) {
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
            return isSummonedBy(ally) || ally.isSummonedBy(this) || summoner.equals(ally.summoner);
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
        heal(getKind().hasBossBar() ? 4 : .5F);
        returnTicks++;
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

    private void stopEffects() {
        if (isMimeticBattle()) {
            if (mimetic != null) mimetic.cancel();
        } else if (getKind().isHeavy()) industrialCombat.cancel();
        else squad.cancel();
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
            if (getSkillId() != 0) stopEffects();
            if (!isSummonedEcho() && getEncounterId().startsWith("echo:"))
                RuinObjectives.onGuardDeath(worldObj, getEncounterId(), getPlatformId(), objectiveZone);
            state(DYING);
            skill(0, 0);
            if (!isSummonedEcho()) MinecraftForge.EVENT_BUS.post(new EchoDeathEvent(this, source));
        }
    }

    @Override
    public int getDeathAnimationDuration() {
        return getKind() == EchoKind.DO02 ? 240 : getKind() == EchoKind.DR09 ? 200 : getKind().hasBossBar() ? 140 : 100;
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
        return getKind().isRitual() ? null : combatSound("idle");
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
        if (worldObj.isRemote || nightSpawn || isSummonedEcho() || isApparition()) return;
        if (isMimeticBattle()) {
            entityDropItem(new net.minecraft.item.ItemStack(LoreRegistry.mimeticFragment), .35F);
            return;
        }
        String witness = com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreSources.bossRelic(getKind());
        net.minecraft.item.Item item = com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry.RELICS
            .get(witness);
        if (item != null) entityDropItem(new net.minecraft.item.ItemStack(item), .1F);
    }

    @Override
    public void writeEntityToNBT(NBTTagCompound n) {
        super.writeEntityToNBT(n);
        industrialCombat.write(n);
        authored.write(n);
        squad.write(n);
        n.setInteger("objectiveLayout", objectiveLayout);
        n.setInteger("objectiveZone", objectiveZone);
        n.setBoolean("objectiveBoss", objectiveBoss);
        n.setString("echoKind", getKind().code);
        if (isMajorBoss()) n.setInteger("echoVitality", 1);
        n.setBoolean("echoInitialized", initialized);
        n.setBoolean("echoNight", nightSpawn);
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
        n.setString("echoSummoner", summoner);
        n.setBoolean("echoControlledFinished", controlledFinished);
        n.setBoolean("echoControlledPrepared", controlledPrepared);
        n.setInteger("echoLightningCooldown", lightningCooldown);
        n.setInteger("echoSpawnTicks", dataWatcher.getWatchableObjectInt(28));
        n.setInteger("industrialBossStage", getIndustrialBossStage());
        n.setInteger("industrialRevivalTicks", getRevivalTicks());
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
            kind = savedEchoKind(n.getString("echoKind"));
            retiredAlias = !kind.code.equalsIgnoreCase(n.getString("echoKind"));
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
        nameEcho(kind);
        if (retiredAlias) {
            // Keep injury/death progress when an old body's maximum changes; never heal or keep an over-max body.
            float fraction = Float.isFinite(loadedMax) && loadedMax > 0 && Float.isFinite(loadedHealth)
                ? Math.max(0, Math.min(1, loadedHealth / loadedMax))
                : 0;
            restoreHealth(getMaxHealth() * fraction);
        } else if (isMajorBoss()) {
            // Scale only legacy base health. Never multiply a new save's active attribute modifiers.
            if (!n.hasKey("echoVitality") && loadedMax > 0 && loadedMax != getMaxHealth())
                restoreHealth(getMaxHealth() * Math.max(0, Math.min(1, loadedHealth / loadedMax)));
            protectedBossHealth = getHealth();
        }
        initialized = n.getBoolean("echoInitialized");
        nightSpawn = n.getBoolean("echoNight");
        deathRecorded = n.getBoolean("echoDeathRecorded");
        cooldown = Math.max(0, n.getInteger("echoCooldown"));
        returnTicks = n.getInteger("echoReturn");
        pathFailures = n.getInteger("echoPathFailures");
        ritualTicks = Math.max(0, n.getInteger("echoRitualTicks"));
        skill(Math.max(0, Math.min(5, n.getInteger("echoSkill"))), Math.max(0, n.getInteger("echoSkillTicks")));
        summonBudget = n.hasKey("echoSummonBudget") ? Math.max(0, Math.min(8, n.getInteger("echoSummonBudget"))) : 8;
        summonedLifetime = Math.max(0, Math.min(1200, n.getInteger("echoSummonedLifetime")));
        summoner = n.getString("echoSummoner");
        summonOwner = null;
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
        if (industrialBoss()) dataWatcher.updateObject(28, 120);
        dataWatcher.updateObject(
            29,
            n.hasKey("industrialBossStage") ? Math.max(0, Math.min(3, n.getInteger("industrialBossStage")))
                : industrialBoss() ? 0 : 2);
        dataWatcher.updateObject(30, Math.max(0, Math.min(208, n.getInteger("industrialRevivalTicks"))));
        if (industrialFrozen())
            restoreHealth(getIndustrialBossStage() == 0 ? 1 : 1 + (getMaxHealth() - 1) * getRevivalTicks() / 208F);
        if (getKind().isHeavy()) industrialCombat.read(n);
        authored.read(n);
        squad.read(n);
        dataWatcher.updateObject(14, Math.max(0, Math.min(60, n.getInteger("echoPhaseLockTicks"))));
        dataWatcher.updateObject(18, Math.max(0, n.getInteger("echoSkillAnnouncementSerial")));
        dataWatcher.updateObject(17, Math.max(0, Math.min(8, n.getInteger("echoAnnouncedSkill"))));
        if (isMimeticBattle()) {
            mimetic = new MimeticCombat(this);
            controlledFinished = controlledPrepared = false;
            initialized = true;
            skill(0, 0);
            state(deathRecorded || getHealth() <= 0 ? DYING : COMBAT);
        } else if (kind == EchoKind.DO02) {
            initialized = true;
            summoner = "";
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
        if (initialized && !worldObj.isRemote && isMajorBoss()) stopEffects();
        else if (squad != null) squad.cancel();
        super.setDead();
    }
}
