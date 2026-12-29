// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;

import com.google.common.collect.MapMaker;
import com.kuba6000.mobsinfo.api.IMobInfoProvider;
import com.kuba6000.mobsinfo.api.MobDrop;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects.GravitySignal;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoCombatProjectile;
import com.miaokatze.gtsr.common.dimension.prosperity.loot.EchoLoot;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;

/** Server authoritative throne encounter. Summoned guards never alter the native platform ledger. */
@cpw.mods.fml.common.Optional.Interface(iface = "com.kuba6000.mobsinfo.api.IMobInfoProvider", modid = "mobsinfo")
public class EntitySilentKing extends EntityEncounterBase implements IMobInfoProvider {

    public static final int DORMANT = 0, AWAKENING = 1, ACTIVE = 2, RECOVERING = 3, DEFEATED = 4;
    public static final int ALERT_RADIUS = 55, AWAKENING_TICKS = 200;
    // The sleeve catches a wider group, while the same close approach still prompts the reaction.
    private static final int APPROACH = 9;
    private static final int SINGULARITY_TICKS = 120 * 20;
    public static final float MAX_HEALTH = BossVitality.KING;
    public static final int METEOR_IMPACT_TICKS = 124;
    public static final int SKILL_NONE = 0, SKILL_ECHO = 1, SKILL_PULSE = 2, SKILL_CROWN = 3, SKILL_SHOCK = 4,
        SKILL_SWEEP = 5, SKILL_SEAL = 6, SKILL_ORBIT = 7, SKILL_THRONE = 8, SKILL_EDICT = 9, SKILL_VERDICT = 10,
        SKILL_WELL = 12;
    // The first five slots of each rotation match the book. The suffix keeps prior phases in circulation.
    private static final int[][] ROTATIONS = { { SKILL_ECHO, SKILL_PULSE },
        { SKILL_WELL, SKILL_THRONE, SKILL_ECHO, SKILL_SWEEP, SKILL_PULSE },
        { SKILL_ORBIT, SKILL_PULSE, SKILL_SEAL, SKILL_ECHO, SKILL_CROWN, SKILL_THRONE, SKILL_SWEEP, SKILL_WELL },
        { SKILL_ORBIT, SKILL_THRONE, SKILL_WELL, SKILL_ECHO, SKILL_VERDICT, SKILL_SEAL, SKILL_PULSE, SKILL_CROWN,
            SKILL_SWEEP } };
    // Every watcher stores five independent 6-bit counters. Keep the existing ten slots in their original order.
    private static final int[] CAST_WATCHERS = { 17, 15, 14 };
    public static final int CAST_SLOTS = 5 * CAST_WATCHERS.length;
    final RoyalRetinue court = new RoyalRetinue();
    // Object identity distinguishes a new connection or respawn from a warned body with the same UUID.
    private final Map<EntityPlayer, Integer> audience = new IdentityHashMap<>();
    private final Set<UUID> swept = new HashSet<>();
    private final Map<EntityPlayer, RoyalTraction> slides = new IdentityHashMap<>();
    private final Map<EntityPlayer, ThroneGrip> grips = new IdentityHashMap<>();
    // Only the logical server touches this index. An entity ID cannot keep an unloaded world alive.
    private static final Map<EntityPlayer, Integer> CAPTORS = new MapMaker().weakKeys()
        .makeMap();
    private final Map<EntityPlayer, Integer> landing = new IdentityHashMap<>();
    private final CombatGeometry[] verdictFields = new CombatGeometry[5];
    private final CombatGeometry[] fields = new CombatGeometry[7];
    private int rotation, beat;
    private EntityPlayer nailTarget;
    private int nailSerial = -1;
    private boolean landed, close;
    private double heading, echoX, echoY, echoZ;
    private int exposed, pullCycle, singularityWindow;
    private final Set<UUID> condemned = new HashSet<>(), participants = new HashSet<>();
    private final Map<UUID, Integer> behindTicks = new HashMap<>();
    private int combatTicks, attackSerial, lockTicks;
    int nextSkill = 160;
    private boolean resolvingDamage, damageReachedFloor, restoringHealth;
    private float resolvingFloor, protectedBossHealth;
    private boolean engaged, deathRecorded;

    public EntitySilentKing(World w) {
        super(w);
        setSize(6F, 12F);
        setCustomNameTag("旧日王座");
    }

    @Override
    protected String defaultNameCode(String raw) {
        if ("旧日王座".equals(raw)) return "throne";
        return "缄王".equals(raw) ? "dc-10" : null;
    }

    protected void entityInit() {
        super.entityInit();
        dataWatcher.addObject(12, 0);
        dataWatcher.addObject(13, 0);
        dataWatcher.addObject(14, 0);
        dataWatcher.addObject(15, 0);
        dataWatcher.addObject(16, 0);
        dataWatcher.addObject(17, 0);
        dataWatcher.addObject(18, 0);
        for (int i = 25; i <= 30; i++) dataWatcher.addObject(i, 0);
        dataWatcher.updateObject(27, 1);
        dataWatcher.updateObject(30, -1);
    }

    public int getSkillId() {
        return dataWatcher.getWatchableObjectInt(25);
    }

    public int getSkillTicks() {
        return castAge(26);
    }

    /** The throne is fixed. Two signed 1/256-block offsets cover the entire court even at the world border. */
    public double getGravityX() {
        return posX + (short) dataWatcher.getWatchableObjectInt(12) / 256D;
    }

    public double getGravityY() {
        return dataWatcher.getWatchableObjectInt(13) / 256D;
    }

    public double getGravityZ() {
        return posZ + (dataWatcher.getWatchableObjectInt(12) >> 16) / 256D;
    }

    public int getCombatPhase() {
        return dataWatcher.getWatchableObjectInt(27);
    }

    public int getGuardCount() {
        return Math.max(0, dataWatcher.getWatchableObjectInt(16));
    }

    public boolean isExposed() {
        return dataWatcher.getWatchableObjectInt(16) < 0;
    }

    public boolean isEnraged() {
        return (dataWatcher.getWatchableObjectInt(28) & 1) != 0;
    }

    public boolean isPullImmune() {
        return (dataWatcher.getWatchableObjectInt(28) & 2) != 0;
    }

    public boolean isSingularityExposed() {
        return (dataWatcher.getWatchableObjectInt(28) & 4) != 0;
    }

    private void syncSingularity(boolean rage) {
        int status = (rage ? 1 : 0) | (pullCycle > 0 && pullCycle <= 600 ? 2 : 0) | (singularityWindow > 0 ? 4 : 0);
        if (dataWatcher.getWatchableObjectInt(28) != status) dataWatcher.updateObject(28, status);
    }

    /** First interruption starts a fixed 30 s grace period followed by 30 s immunity. Repeats cannot defer it. */
    public boolean pullBySingularity() {
        if (worldObj.isRemote || !isEntityAlive()
            || getEncounterState() != ACTIVE
            || lockTicks > 0
            || isPullImmune()
            || court.sealed()
            || getSkillId() == SKILL_NONE) return false;
        if (pullCycle == 0) pullCycle = 1200;
        cancelAttacks();
        syncSingularity(true);
        nextSkill = 12;
        rotation = 0;
        sound("warning");
        return true;
    }

    public void chargedSingularityHit() {
        if (worldObj.isRemote || !isEntityAlive() || getEncounterState() != ACTIVE) return;
        singularityWindow = SINGULARITY_TICKS;
        syncSingularity(isEnraged());
    }

    void tickSingularity() {
        boolean sync = false;
        if (pullCycle > 0) {
            pullCycle--;
            sync = pullCycle == 600 || pullCycle == 0;
        }
        if (singularityWindow > 0 && --singularityWindow == 0) sync = true;
        if (sync) syncSingularity(isEnraged());
    }

    public int getLockTicks() {
        return dataWatcher.getWatchableObjectInt(29) & 65535;
    }

    public int getMeteorTicks() {
        if (getSkillId() != SKILL_CROWN) return -1;
        int tick = getSkillTicks();
        return tick <= METEOR_IMPACT_TICKS ? tick : -1;
    }

    /** Independent modulo-64 counters retain simultaneous and instant casts in one watcher snapshot. */
    public int getSkillCastSerial(int id) {
        if (id < 1 || id > CAST_SLOTS) return 0;
        return (dataWatcher.getWatchableObjectInt(CAST_WATCHERS[(id - 1) / 5]) >>> ((id - 1) % 5 * 6)) & 63;
    }

    public int getSkillAnnouncementSerial() {
        return dataWatcher.getWatchableObjectInt(18);
    }

    private void announceSkill(int id) {
        if (id < 1 || id > CAST_SLOTS) throw new IllegalArgumentException("Unknown royal skill " + id);
        int watcher = CAST_WATCHERS[(id - 1) / 5];
        int shift = (id - 1) % 5 * 6, packed = dataWatcher.getWatchableObjectInt(watcher);
        int next = (getSkillCastSerial(id) + 1) & 63;
        dataWatcher.updateObject(watcher, (packed & ~(63 << shift)) | (next << shift));
        dataWatcher.updateObject(18, getSkillAnnouncementSerial() + 1);
    }

    private void skill(int id, int ticks) {
        dataWatcher.updateObject(25, id);
        castClock(26, ticks, id != SKILL_NONE);
    }

    private void lock(int ticks) {
        lockTicks = ticks;
        dataWatcher.updateObject(29, ticks);
    }

    protected float getSoundPitch() {
        return isEnraged() ? .85F : .6F;
    }

    protected String getLivingSound() {
        return "gtsr:king.idle";
    }

    protected String getHurtSound() {
        return "gtsr:king.hurt";
    }

    protected String getDeathSound() {
        return "gtsr:king.death";
    }

    public int getDeathAnimationDuration() {
        return 240;
    }

    public int getDeathAnimationHoldTicks() {
        return 80;
    }

    public boolean isGoldenDeath() {
        return true;
    }

    protected void applyEntityAttributes() {
        super.applyEntityAttributes();
        getEntityAttribute(SharedMonsterAttributes.maxHealth).setBaseValue(MAX_HEALTH);
        getEntityAttribute(SharedMonsterAttributes.knockbackResistance).setBaseValue(1);
        getEntityAttribute(SharedMonsterAttributes.movementSpeed).setBaseValue(0);
    }

    public boolean isEntityInvulnerable() {
        return getEncounterState() != ACTIVE || lockTicks > 0
            || getGuardCount() > 0
            || !worldObj.isRemote && getCombatPhase() == 4 && !court.called()
            || super.isEntityInvulnerable();
    }

    @Override
    public int getTotalArmorValue() {
        return 12;
    }

    private boolean isRangedDamage(DamageSource source) {
        return EncounterDamage.ranged(source);
    }

    @Override
    public void moveEntity(double x, double y, double z) {}

    @Override
    public void applyEntityCollision(Entity entity) {}

    @Override
    public void addVelocity(double x, double y, double z) {}

    @Override
    public float getCollisionBorderSize() {
        return .6F;
    }

    public boolean canBePushed() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        // The vault is already open while the last animation is still playing.
        return getEncounterState() != DEFEATED && super.canBeCollidedWith();
    }

    private boolean valid(EntityPlayer p) {
        return Battlefield.eligible(worldObj, p);
    }

    @Override
    public boolean canEntityBeSeen(Entity target) {
        return (worldObj.isRemote || !hasBattlefield()
            || EchoCombatProjectile.loaded(worldObj, posX, posZ, target.posX, target.posZ))
            && super.canEntityBeSeen(target);
    }

    private boolean front(Entity source) {
        double yaw = getHomeYaw() * Math.PI / 180;
        return -Math.sin(yaw) * (source.posX - posX) + Math.cos(yaw) * (source.posZ - posZ) >= 0;
    }

    public boolean attackEntityFrom(DamageSource source, float amount) {
        if (source == null) return false;
        Entity attacker = source.getEntity();
        if (worldObj.isRemote || isEntityInvulnerable()
            || !(attacker instanceof EntityPlayer)
            || !inBattlefield((EntityPlayer) attacker)
            || !canEntityBeSeen(attacker)
            || !prepareRound()) return false;
        EntityPlayer player = (EntityPlayer) attacker;
        boolean wasParticipant = participants.contains(player.getUniqueID());
        participants.add(player.getUniqueID());
        engaged = true;
        if (Float.isNaN(amount) || amount <= 0) {
            if (!wasParticipant) participants.remove(player.getUniqueID());
            return false;
        }
        boolean counter = isExposed() && !EncounterDamage.infinity(source)
            && !isRangedDamage(source)
            && source.getSourceOfDamage() == player
            && EncounterHitboxes.attackDistanceSq(player, this) < 36;
        float before = getHealth();
        if (counter) amount += MAX_HEALTH * .025F;
        if (isSingularityExposed()) amount *= 1.5F;
        boolean accepted = super.attackEntityFrom(source, amount);
        if (counter && accepted && getHealth() < before && isExposed()) {
            exposed = 0;
            dataWatcher.updateObject(16, 0);
        }
        if (!accepted && !wasParticipant) participants.remove(player.getUniqueID());
        return accepted;
    }

    /** Enforce the phase floor at the final health mutation, after Forge hurt hooks, armor and absorption. */
    @Override
    protected void damageEntity(DamageSource source, float amount) {
        if (resolvingDamage || isEntityInvulnerable() || Float.isNaN(amount) || amount <= 0) return;
        int phaseBefore = getCombatPhase();
        float threshold = BossVitality.floor(phaseBefore, MAX_HEALTH);
        resolvingFloor = Math.min(threshold, getHealth());
        resolvingFloor = limitHealthLoss(resolvingFloor);
        damageReachedFloor = false;
        resolvingDamage = true;
        try {
            super.damageEntity(source, amount);
        } finally {
            resolvingDamage = false;
            if (!Float.isFinite(getAbsorptionAmount())) setAbsorptionAmount(0);
        }
        if (damageReachedFloor && threshold > 0 && getCombatPhase() == phaseBefore && getHealth() > 0)
            enterPhase(phaseBefore + 1);
    }

    @Override
    public void setHealth(float health) {
        float before = getHealth();
        if (!restoringHealth && protectedBossHealth > before) before = protectedBossHealth;
        if (Float.isNaN(health) || health == Float.POSITIVE_INFINITY) health = before;
        boolean transition = false;
        int phaseBefore = 0;
        if (!restoringHealth && worldObj != null && !worldObj.isRemote && before > 0) {
            phaseBefore = getCombatPhase();
            if (health < before && isEntityInvulnerable()) health = before;
            else if (getEncounterState() == ACTIVE) {
                float threshold = BossVitality.floor(phaseBefore, MAX_HEALTH);
                if (phaseBefore > 1) health = Math.min(health, BossVitality.floor(phaseBefore - 1, MAX_HEALTH));
                float floor = resolvingDamage ? resolvingFloor : Math.min(threshold, before);
                if (floor > 0 && health <= floor && health < before) {
                    health = floor;
                    if (resolvingDamage) damageReachedFloor = health <= threshold;
                    else transition = true;
                }
            }
        }
        super.setHealth(health);
        protectedBossHealth = getHealth();
        if (transition && getCombatPhase() == phaseBefore) enterPhase(phaseBefore + 1);
    }

    private float awakeningHealth() {
        return 1 + (MAX_HEALTH - 1) * Math.min(AWAKENING_TICKS, getVisualPhaseTicks()) / AWAKENING_TICKS;
    }

    /** Only encounter initialization/recovery and persisted health bypass combat phase transitions. */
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
    protected float applyArmorCalculations(DamageSource source, float amount) {
        return super.applyArmorCalculations(source, Float.isInfinite(amount) ? Float.MAX_VALUE : amount);
    }

    @Override
    protected float applyPotionDamageCalculations(DamageSource source, float amount) {
        return super.applyPotionDamageCalculations(source, Float.isInfinite(amount) ? Float.MAX_VALUE : amount);
    }

    private boolean inCourt(EntityPlayer p) {
        bindCourt();
        return super.inBattlefield(p);
    }

    /** A projectile can reach a loaded king before his first server tick. Gate that shot at launch too. */
    @Override
    public boolean hasBattlefield() {
        bindCourt();
        return super.hasBattlefield();
    }

    private void bindCourt() {
        if (super.hasBattlefield() || worldObj == null
            || worldObj.isRemote
            || worldObj.perWorldStorage == null
            || getEncounterId().isEmpty()) return;
        ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(worldObj);
        boolean deck = data.known(getEncounterId()) && data.layoutVersion(getEncounterId()) >= 4;
        bindBattlefield(anchorX, anchorY, anchorZ, deck ? Battlefield.THRONE : Battlefield.LEGACY_COURT);
    }

    @Override
    public boolean inBattlefield(EntityPlayer p) {
        if (p == null || p.dimension != dimension) return false;
        if (inCourt(p)) return true;
        if (grips.isEmpty() || !gravityTarget(p)) return false;
        ThroneGrip grip = grips.get(p);
        return grip != null && followsGrip(p, grip);
    }

    /** Only the upper height limit is waived while the king is moving this player. */
    private boolean followsGrip(EntityPlayer p, ThroneGrip grip) {
        return grip.atHeight(p) && battlefieldContains(p.posX, Math.min(p.posY, battlefieldY()), p.posZ);
    }

    private List<EntityPlayer> players() {
        List<EntityPlayer> out = new ArrayList<>();
        for (Object o : worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) o;
            if (inBattlefield(p)) out.add(p);
        }
        return out;
    }

    public boolean isCondemned(EntityPlayer p) {
        return condemned.contains(p.getUniqueID());
    }

    private int lastWarning = -100;

    private void sound(String event) {
        // Players turning the same flank share one shield strike.
        if ("warning".equals(event)) {
            if (ticksExisted - lastWarning < 38) return;
            lastWarning = ticksExisted;
        }
        soundAt(event, posX, posY + 4, posZ);
    }

    private void soundAt(String event, double x, double y, double z) {
        // Only ambient encounter cues vary with rage. A pitch change would stretch the timed skill recordings.
        boolean ambient = "warning".equals(event) || "chant".equals(event) || "phase".equals(event);
        soundAt(event, x, y, z, ambient ? (isEnraged() ? 1.06F : .95F) : 1F);
    }

    private void soundAt(String event, double x, double y, double z, float pitch) {
        worldObj.playSoundEffect(x, y, z, "gtsr:king." + event, "warning".equals(event) ? 1.62F : 2F, pitch);
    }

    private void trackRear(List<EntityPlayer> ps) {
        for (EntityPlayer p : ps) if (!front(p)) {
            UUID id = p.getUniqueID();
            if (condemned.contains(id)) continue;
            int t = behindTicks.getOrDefault(id, 0) + 1;
            behindTicks.put(id, t);
            if (t == 1) {
                p.addChatMessage(
                    new ChatComponentTranslation("lore.king.condemned")
                        .setChatStyle(new net.minecraft.util.ChatStyle().setBold(true)));
                sound("warning");
            }
            if (t >= 200) {
                condemned.add(id);
                if (!isEnraged()) {
                    syncSingularity(true);
                    nextSkill = Math.min(nextSkill, attackInterval());
                }
            }
        }
    }

    public void onLivingUpdate() {
        super.onLivingUpdate();
        motionX = motionY = motionZ = 0;
        faceHome();
        // The real crown can be in front of the camera while its parent throne is behind it.
        if (worldObj.isRemote) {
            int id = getSkillId();
            ignoreFrustumCheck = id == SKILL_ORBIT || id == SKILL_SEAL
                || id == SKILL_CROWN
                || id == SKILL_VERDICT
                || id == SKILL_WELL;
        }
        updateEncounter();
    }

    /** An abandoned court keeps its saved recovery state, but uses the same throne as a first visit. */
    public boolean awaitingChallenge() {
        int state = getEncounterState();
        return state == DORMANT || state == RECOVERING;
    }

    /** Start ordinary awakening even when the mission administrator is in creative mode. */
    public boolean awakenForMission() {
        if (worldObj.isRemote || !isEntityAlive()
            || getEncounterState() == DEFEATED
            || !ForgottenLakeEncounterData.get(worldObj)
                .kingReady(getEncounterId()))
            return false;
        if (!awaitingChallenge()) return true;
        bindCourt();
        prepareRound();
        state(AWAKENING);
        restoreHealth(1);
        if (!hasCustomNameTag() || "旧日王座".equals(getCustomNameTag())) setCustomNameTag("缄王");
        court.maintain(this, null);
        return true;
    }

    private void updateEncounter() {
        if (worldObj.isRemote || !isEntityAlive()) return;
        tickSingularity();
        if (getEncounterId().isEmpty()) return;
        // Older saves can resume a stride off the dais. Correct it on the owning server tick after chunk load.
        if (posX != anchorX || posY != anchorY || posZ != anchorZ) setPosition(anchorX, anchorY, anchorZ);
        List<EntityPlayer> ps = players();
        ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(worldObj);
        if (data.kingDead(getEncounterId())) {
            if (getEncounterState() != DEFEATED) setDead();
            return;
        }
        if (!awaitingChallenge()) {
            bindCourt();
            if (!prepareRound() && awaitingChallenge()) return;
        }
        if (awaitingChallenge()) {
            for (EntityPlayer p : ps) if (getDistanceSqToEntity(p) <= 24 * 24) {
                awakenForMission();
                break;
            }
            return;
        }
        if (getEncounterState() == AWAKENING) {
            phase(getVisualPhaseTicks() + 1);
            if (getVisualPhaseTicks() == 12) sound("chant");
            restoreHealth(awakeningHealth());
            if (getVisualPhaseTicks() % 20 == 0) court.maintain(this, null);
            if (getVisualPhaseTicks() >= AWAKENING_TICKS) {
                state(ACTIVE);
                nextSkill = attackInterval();
            }
            return;
        }
        if (ps.isEmpty()) {
            // No observer can carry an old warning back into the court after its client timer elapsed.
            if (getSkillId() != SKILL_NONE) {
                if (getSkillId() == SKILL_EDICT && !court.awake()) court.awaken(this, null);
                cancelAttacks();
                nextSkill = Math.max(30, nextSkill);
            }
            return;
        }
        engaged = true;
        trackRear(ps);
        combatTicks++;
        if (!landing.isEmpty()) landing.entrySet()
            .removeIf(e -> {
                if (e.getValue() > combatTicks && valid(e.getKey())) return false;
                if (!grips.containsKey(e.getKey())) CAPTORS.remove(e.getKey(), getEntityId());
                return true;
            });
        if (combatTicks == 1 || combatTicks % 40 == 0) court.maintain(this, ps.get(0));
        if (lockTicks > 0) {
            lock(lockTicks - 1);
            if (lockTicks > 0) return;
        }
        if (getCombatPhase() == 4 && !court.called()) {
            if (--nextSkill <= 0) beginSkill(SKILL_EDICT, ps.get(0));
            return;
        }
        if (exposed > 0 && --exposed == 0) dataWatcher.updateObject(16, 0);
        if (getSkillId() != SKILL_NONE) {
            advanceSkill(ps);
            return;
        }
        if (exposed > 0) return;
        EntityPlayer near = null;
        for (EntityPlayer p : ps) {
            double x = p.posX - posX, z = p.posZ - posZ;
            if (x * x + z * z <= APPROACH * APPROACH && Math.abs(p.posY - posY) <= 5 && canEntityBeSeen(p)) {
                near = p;
                break;
            }
        }
        if (near == null) close = false;
        else if (!close && nextSkill <= 1) {
            close = true;
            beginSkill(SKILL_SHOCK, near);
            return;
        }
        if (--nextSkill <= 0) nextSkill = chooseSkill(ps) ? 1 : 10;
    }

    private int attackInterval() {
        int ticks = 48 - 8 * getCombatPhase();
        return isEnraged() ? Math.max(10, ticks / 2) : ticks;
    }

    /** Horizontal separation between collision bodies, not the six-wide king's inaccessible center. */
    public double horizontalBodyDistanceSq(Entity entity) {
        double dx = Math
            .max(0, Math.max(boundingBox.minX - entity.boundingBox.maxX, entity.boundingBox.minX - boundingBox.maxX));
        double dz = Math
            .max(0, Math.max(boundingBox.minZ - entity.boundingBox.maxZ, entity.boundingBox.minZ - boundingBox.maxZ));
        return dx * dx + dz * dz;
    }

    public boolean ownsSummonedGuard(UUID id) {
        return court.owns(id);
    }

    boolean guardsAwake() {
        return court.awake();
    }

    public void summonedGuardDied(UUID id) {
        if (!court.died(id)) return;
        dataWatcher.updateObject(16, court.remaining());
        if (!court.sealed()) {
            rotation = 0;
            nextSkill = 1;
        }
    }

    double guardSurface(double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!worldObj.getChunkProvider()
            .chunkExists(bx >> 4, bz >> 4)) return -1;
        for (int by = Math.min(254, (int) anchorY + 8); by >= Math.max(0, (int) anchorY - 6); by--) {
            net.minecraft.util.AxisAlignedBB support = worldObj.getBlock(bx, by, bz)
                .getCollisionBoundingBoxFromPool(worldObj, bx, by, bz);
            if (support != null && support.maxY >= anchorY - 5 && support.maxY <= anchorY + 8) return support.maxY;
        }
        return -1;
    }

    @Override
    protected void resetBattle() {
        if (deathRecorded || getEncounterState() == DEFEATED || awaitingChallenge()) return;
        court.dismiss(this);
        participants.clear();
        engaged = false;
        exposed = 0;
        dataWatcher.updateObject(16, 0);
        cancelAttacks();
        landing.clear();
        close = false;
        combatTicks = hurtTime = hurtResistantTime = 0;
        motionX = motionY = motionZ = 0;
        setAttackTarget(null);
        setRevengeTarget(null);
        getNavigator().clearPathEntity();
        setPosition(anchorX, anchorY, anchorZ);
        faceHome();
        rotation = 0;
        restoreHealth(MAX_HEALTH);
        dataWatcher.updateObject(27, 1);
        pullCycle = singularityWindow = 0;
        dataWatcher.updateObject(28, 0);
        behindTicks.clear();
        condemned.clear();
        lock(0);
        nextSkill = 160;
        state(RECOVERING);
    }

    private void enterPhase(int stage) {
        cancelAttacks();
        rotation = 0;
        dataWatcher.updateObject(27, stage);
        lock(BossVitality.SHIFT_TICKS);
        sound("phase");
        nextSkill = 1;
        close = false;
        exposed = 0;
        dataWatcher.updateObject(16, 0);
        if (stage == 4) court.maintain(this, null);
    }

    private EntityPlayer visibleTarget(List<EntityPlayer> ps) {
        EntityPlayer nearest = null;
        double best = Double.MAX_VALUE;
        for (EntityPlayer p : ps) {
            double distance = getDistanceSqToEntity(p);
            if (!valid(p) || !canEntityBeSeen(p)) continue;
            if (isCondemned(p)) return p;
            if (distance < best) {
                best = distance;
                nearest = p;
            }
        }
        return nearest;
    }

    private boolean chooseSkill(List<EntityPlayer> ps) {
        EntityPlayer target = visibleTarget(ps);
        if (target == null) return false;
        int[] order = ROTATIONS[court.sealed() ? 0 : getCombatPhase() - 1];
        int id = order[rotation % order.length];
        rotation = (rotation + 1) % order.length;
        if (id == SKILL_THRONE && !ThroneGrip.clearAbove(target)) id = SKILL_SWEEP;
        beginSkill(id, target);
        return true;
    }

    void beginSkill(int id, EntityPlayer target) {
        if (RoyalTechniques.phase(id) == 0 || court.sealed() && RoyalTechniques.phase(id) > 1) return;
        if (id == SKILL_EDICT) {
            if (court.called() || getCombatPhase() != 4) return;
            court.call(this);
            dataWatcher.updateObject(16, court.remaining());
        }
        boolean fixed = id == SKILL_SHOCK || id == SKILL_EDICT;
        int x = fixed ? 0 : (int) Math.round((target.posX - posX) * 256);
        int z = fixed ? 0 : (int) Math.round((target.posZ - posZ) * 256);
        double y = fixed ? posY : CombatGeometry.groundY(worldObj, target.posX, target.posY, target.posZ);
        dataWatcher.updateObject(12, (x & 65535) | (z << 16));
        dataWatcher.updateObject(13, (int) Math.round(y * 256));
        echoX = getGravityX();
        echoY = getGravityY();
        echoZ = getGravityZ();
        heading = x == 0 && z == 0 ? Math.toRadians(getHomeYaw() + 90) : Math.atan2(echoZ - posZ, echoX - posX);
        announceSkill(id);
        skill(id, 0);
        beat = 0;
        landed = false;
        attackSerial = (attackSerial + 1) % 1000000;
        if (id == SKILL_SEAL) {
            nailTarget = target;
            return; // No future footprint exists until its own warning.
        }
        if (id == SKILL_VERDICT) {
            for (int i = 0; i < verdictFields.length; i++)
                verdictFields[i] = RoyalGravity.mark(id, i, echoX, echoY, echoZ, heading);
            fields[0] = verdictFields[0];
            warnVerdict(0);
            return;
        }
        int count = id == SKILL_THRONE ? 1 : RoyalTechniques.count(id);
        for (int i = 0; i < count; i++) {
            fields[i] = RoyalTechniques.mark(id, i, echoX, echoY, echoZ, heading, 0);
            if (RoyalTechniques.warning(id, i) == 0) warn(i);
        }
    }

    public static int royalImpact(int id, int beat) {
        return RoyalTechniques.impact(id, beat);
    }

    public static int impactTick(int id, int beat) {
        return RoyalTechniques.impact(id, beat);
    }

    private void lockNail(int index, List<EntityPlayer> players) {
        if (nailTarget == null || !players.contains(nailTarget) || !valid(nailTarget) || !canEntityBeSeen(nailTarget))
            nailTarget = visibleTarget(players);
        if (nailTarget == null) return;
        double x = nailTarget.posX, z = nailTarget.posZ;
        double y = CombatGeometry.groundY(worldObj, x, nailTarget.posY, z);
        fields[index] = RoyalTechniques.mark(SKILL_SEAL, index, x, y, z, heading, 0);
        warn(index);
    }

    /** Client mirror of the server marks. Replay and live warnings share the same cast-local slots. */
    public void receiveNail(CombatEffects.Signal signal) {
        int index = (signal.sequence & 31) / 4;
        if (!worldObj.isRemote || signal.skill != SKILL_SEAL || index >= fields.length || (signal.sequence & 3) != 0)
            return;
        if (nailSerial != signal.sequence / 32) {
            java.util.Arrays.fill(fields, null);
            nailSerial = signal.sequence / 32;
        }
        fields[index] = signal.stage == 2 ? null : signal.geometry;
    }

    public CombatGeometry nail(int index) {
        return getSkillId() == SKILL_SEAL && getSkillTicks() >= RoyalTechniques.warning(SKILL_SEAL, index)
            ? fields[index]
            : null;
    }

    private void warn(int i) {
        int id = getSkillId();
        for (Object raw : worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) raw;
            if (inCourt(p)) audience.put(p, audience.getOrDefault(p, 0) | 1 << i);
        }
        effects(0, RoyalTechniques.impact(id, i) - RoyalTechniques.warning(id, i), i);
    }

    private void effects(int stage, int duration, int index) {
        CombatGeometry area = fields[getSkillId() == SKILL_THRONE ? 0 : index];
        CombatEffects.send(this, attackSerial * 32 + index * 4, stage, duration, 2, area, getSkillId(), 0);
    }

    @Override
    public void setDead() {
        if (worldObj != null && !worldObj.isRemote && !isDead) {
            if (getSkillId() != SKILL_NONE) cancelAttacks();
            // Forced removal can bypass onDeath. Never leave an invulnerable kneeling squad without its owner.
            if (!deathRecorded) court.dismiss(this);
        }
        super.setDead();
    }

    void cancelAttacks() {
        if (getSkillId() == SKILL_VERDICT) {
            int now = getSkillTicks();
            for (int i = 0; i < verdictFields.length; i++) {
                if (verdictFields[i] != null && now >= RoyalGravity.warning(i) && now < RoyalGravity.verdict(i) + 12)
                    verdictSignal(i, 2, 0);
            }
        } else if (getSkillId() == SKILL_THRONE && fields[0] != null) {
            int now = getSkillTicks();
            if (now < RoyalGravity.contact(1) + 5) effects(2, 0, 0);
            if (now >= RoyalGravity.contact(1) && now < RoyalGravity.contact(1) + 12) effects(2, 0, 1);
        } else if (fields[0] != null || getSkillId() == SKILL_SEAL) {
            int id = getSkillId(), now = getSkillTicks();
            for (int i = 0; i < RoyalTechniques.count(id); ++i)
                if (fields[i] != null && now >= RoyalTechniques.warning(id, i)) effects(2, 0, i);
        }
        clearSkill();
    }

    private void clearSkill() {
        if (!grips.isEmpty()) moveGrips(getSkillTicks(), GravitySignal.CANCEL);
        if (getSkillId() == SKILL_THRONE) for (EntityPlayer p : landing.keySet()) CAPTORS.remove(p, getEntityId());
        audience.clear();
        swept.clear();
        slides.clear();
        nailTarget = null;
        java.util.Arrays.fill(verdictFields, null);
        java.util.Arrays.fill(fields, null);
        beat = 0;
        skill(SKILL_NONE, 0);
    }

    boolean protectedLanding(EntityPlayer player) {
        return landing.getOrDefault(player, 0) > combatTicks;
    }

    private boolean damage(EntityPlayer p, DamageSource type, float amount) {
        if (!isEntityAlive() || !valid(p) || protectedLanding(p)) return false;
        int cast = getSkillId();
        p.hurtResistantTime = 0;
        int phase = getCombatPhase();
        boolean accepted = BossCombatEffects.hitFinal(this, p, type, amount);
        if (!accepted || !isEntityAlive() || phase != getCombatPhase() || cast != getSkillId()) return false;
        participants.add(p.getUniqueID());
        return true;
    }

    private boolean gravityTarget(EntityPlayer p) {
        if (p.isDead || !valid(p) || p.dimension != dimension) return false;
        return !(p instanceof EntityPlayerMP mp) || mp.playerNetServerHandler == null || ArenaFlight.connected(mp);
    }

    private boolean retainGrip(EntityPlayer p, ThroneGrip grip) {
        if (!gravityTarget(p)) return false;
        for (Object player : worldObj.playerEntities) if (player == p) {
            if (!followsGrip(p, grip)) {
                // Flight equipment can write a grounded position before we disable it this tick.
                // A rescue to another height otherwise ends this hold, even inside the same court.
                return (p.capabilities.isFlying || p.ridingEntity != null) && grip.sameColumn(p)
                    && inCourt(p)
                    && fields[0] != null
                    && fields[0].sharesFloor(worldObj, p.posX, p.boundingBox.minY, p.posZ);
            }
            if (!grip.sameColumn(p)) {
                // A horizontal blink keeps the press. Anchor it to the new floor, never to the apex.
                double base = Math.min(p.posY, battlefieldY() + 5);
                double ground = CombatGeometry.groundY(worldObj, p.posX, base, p.posZ);
                if (!battlefieldContains(p.posX, ground, p.posZ)) return false;
                grip.relocate(p, ground);
            }
            return true;
        }
        return false;
    }

    private void catchPlayer(EntityPlayer p) {
        if (!gravityTarget(p)) return;
        int serial = attackSerial;
        ThroneGrip grip = new ThroneGrip(p, serial * 32 + beat * 4);
        // damage checks life, phase and skill again after the hit. Also reject a replacement cast of the same skill.
        if (getSkillId() == SKILL_VERDICT) grip.gatherAt(verdictFields[3]);
        else if (!damage(p, DamageSource.magic, RoyalGravity.amount(SKILL_THRONE, beat))) return;
        if (attackSerial != serial || !retainGrip(p, grip)) return;
        grips.put(p, grip);
        CAPTORS.put(p, getEntityId());
        grip.move(p, getSkillTicks(), false);
        if (grips.get(p) == grip) CombatEffects.gravity(this, p, grip.sequence, GravitySignal.CAUGHT);
    }

    void onStartTracking(EntityPlayerMP viewer) {
        int now = getSkillTicks(), id = getSkillId();
        if (id != SKILL_VERDICT) {
            int count = id == SKILL_THRONE ? 1 : RoyalTechniques.count(id);
            for (int i = 0; i < count; ++i) {
                int remaining = RoyalTechniques.impact(id, i) - now;
                if (remaining > 0 && now >= RoyalTechniques.warning(id, i)) {
                    CombatEffects.gravityWarning(viewer, this, attackSerial * 32 + i * 4, remaining, fields[i], id);
                } else if (id == SKILL_SEAL && remaining <= 0) {
                    CombatEffects.gravityField(
                        viewer,
                        this,
                        attackSerial * 32 + i * 4,
                        RoyalTechniques.length(id) - now,
                        fields[i]);
                } else if (remaining <= 0 && (RoyalTechniques.drift(id) || id == SKILL_ORBIT)
                    && now <= RoyalTechniques.end(id, i)) {
                        CombatEffects.gravityField(
                            viewer,
                            this,
                            attackSerial * 32,
                            RoyalTechniques.end(id, i) + 1 - now,
                            fields[i]);
                    }
            }
        } else {
            for (int i = 0; i < verdictFields.length; i++) {
                int remaining = RoyalGravity.verdict(i) - now;
                if (remaining > 0 && now >= RoyalGravity.warning(i)) CombatEffects
                    .gravityWarning(viewer, this, attackSerial * 32 + i * 4, remaining, verdictFields[i], id);
            }
        }
        for (Map.Entry<EntityPlayer, ThroneGrip> entry : grips.entrySet()) CombatEffects
            .gravitySnapshot(viewer, this, entry.getKey(), entry.getValue().sequence, GravitySignal.CAUGHT);
        for (EntityPlayer p : landing.keySet()) recoverySnapshot(viewer, p);
    }

    /** Require both the current caster and this particular player connection, even after an entity ID is reused. */
    static EntitySilentKing captor(EntityPlayer victim) {
        Integer id = CAPTORS.get(victim);
        if (id == null || !(victim.worldObj.getEntityByID(id) instanceof EntitySilentKing king)
            || !king.isEntityAlive()
            || victim.dimension != king.dimension) return null;
        ThroneGrip grip = king.grips.get(victim);
        if (grip == null || !grip.sameColumn(victim) || !king.gravityTarget(victim) || !king.followsGrip(victim, grip))
            return null;
        int skill = king.getSkillId(), tick = king.getSkillTicks();
        if (skill == SKILL_THRONE && tick >= RoyalGravity.FIRST && tick < RoyalGravity.contact(1)) return king;
        if (skill == SKILL_VERDICT && tick >= RoyalGravity.GATHER && tick < RoyalGravity.RELEASE) return king;
        return null;
    }

    /** FML fires this before saving Pos. A replacement body can reuse the old network ID, never its grip. */
    static void releaseAtLogout(EntityPlayerMP player) {
        Integer id = CAPTORS.remove(player);
        if (id == null || !(player.worldObj.getEntityByID(id) instanceof EntitySilentKing king)) return;
        ThroneGrip grip = king.grips.remove(player);
        if (grip != null) king.landOffline(player, grip);
    }

    private void landOffline(EntityPlayerMP player, ThroneGrip grip) {
        if (player.worldObj != worldObj || worldObj.isRemote
            || player.dimension != dimension
            || !player.isEntityAlive()
            || player.ridingEntity != null
            || player.playerNetServerHandler != null && player.playerNetServerHandler.playerEntity != player) return;
        grip.landOffline(player);
    }

    /** The remote player and boss may start tracking in either order. */
    static void trackingPlayer(EntityPlayerMP viewer, EntityPlayer victim) {
        EntitySilentKing king = captor(victim);
        if (king != null) {
            CombatEffects.gravitySnapshot(viewer, king, victim, king.grips.get(victim).sequence, GravitySignal.CAUGHT);
            return;
        }
        Integer id = CAPTORS.get(victim);
        if (id != null && victim.worldObj.getEntityByID(id) instanceof EntitySilentKing source)
            source.recoverySnapshot(viewer, victim);
    }

    private void recoverySnapshot(EntityPlayerMP viewer, EntityPlayer player) {
        if (getSkillId() != SKILL_THRONE || !protectedLanding(player) || !gravityTarget(player)) return;
        int elapsed = getSkillTicks() - RoyalGravity.contact(1);
        if (elapsed >= 0 && elapsed < RoyalGravity.UPRIGHT - RoyalGravity.HOLD)
            CombatEffects.gravitySnapshot(viewer, this, player, attackSerial * 32, GravitySignal.RECOVER + elapsed);
    }

    /** Only the original connection can finish a catch. Interruptions lower survivors without a second hit. */
    private void moveGrips(int tick, int edge) {
        boolean release = edge != GravitySignal.CAUGHT;
        Iterator<Map.Entry<EntityPlayer, ThroneGrip>> it = grips.entrySet()
            .iterator();
        while (it.hasNext()) {
            Map.Entry<EntityPlayer, ThroneGrip> entry = it.next();
            EntityPlayer p = entry.getKey();
            ThroneGrip grip = entry.getValue();
            boolean bound = retainGrip(p, grip);
            if (bound) grip.move(p, tick, release);
            // The connection can close before the logout event, even before the last-player round reset.
            else if (p instanceof EntityPlayerMP mp && mp.playerNetServerHandler != null && !ArenaFlight.connected(mp))
                landOffline(mp, grip);
            if (bound && !release) continue;
            // Remove before invoking damage: reflected damage can synchronously interrupt this entire cast.
            it.remove();
            CAPTORS.remove(p, getEntityId());
            CombatEffects.gravity(this, p, grip.sequence, bound ? edge : GravitySignal.CANCEL);
            if (bound && edge == GravitySignal.LANDED && getSkillId() == SKILL_THRONE) {
                damage(p, DamageSource.magic, RoyalGravity.amount(SKILL_THRONE, beat));
                if (getSkillId() != SKILL_THRONE || !isEntityAlive()) return;
                if (valid(p)) {
                    landing.put(p, combatTicks + RoyalGravity.PROTECTION);
                    CAPTORS.put(p, getEntityId()); // Index the pose only. With no grip, captor() remains null.
                }
            }
        }
    }

    private void advanceSkill(List<EntityPlayer> ps) {
        int id = getSkillId(), t = getSkillTicks() + 1;
        skill(id, t);
        if (id == SKILL_VERDICT) {
            advanceVerdict(ps, t);
            return;
        }
        if (id == SKILL_THRONE) {
            advanceThrone(ps, t);
            return;
        }
        int serial = attackSerial;
        for (int i = 0; i < RoyalTechniques.count(id); ++i) {
            if (t == RoyalTechniques.warning(id, i)) {
                if (id == SKILL_SEAL) lockNail(i, ps);
                else warn(i);
            }
            if (fields[i] == null) continue;
            int impact = RoyalTechniques.impact(id, i), end = RoyalTechniques.end(id, i);
            if (t < impact || t > end) continue;
            if (t == impact) effects(1, Math.max(12, end - impact + 1), i);
            if (id == SKILL_EDICT) {
                if (t == impact) court.awaken(this, ps.get(0));
                continue;
            }
            CombatGeometry zone = id == SKILL_ORBIT ? RoyalTechniques.mark(id, i, echoX, echoY, echoZ, heading, t)
                : fields[i];
            for (EntityPlayer p : ps) {
                if ((audience.getOrDefault(p, 0) & 1 << i) == 0 || !valid(p)) continue;
                // A single outward impulse carries on past the disk edge. Sideways gravity stops on exit.
                RoyalTraction slide = slides.get(p);
                if (id == SKILL_SHOCK && slide != null) {
                    slide.apply(t);
                    continue;
                }
                if (!zone.contains(p.posX, p.posY, p.posZ)
                    || !zone.sharesFloor(worldObj, p.posX, p.boundingBox.minY, p.posZ)) continue;
                if (RoyalTechniques.drift(id)) {
                    if (p.ridingEntity != null) continue;
                    if (slide == null) {
                        slide = RoyalTraction.start(p, this, id, t);
                        slides.put(p, slide);
                    }
                    slide.apply(t);
                } else {
                    if (id == SKILL_ORBIT && !swept.add(p.getUniqueID())) continue;
                    landed = true;
                    DamageSource source = RoyalTechniques.physical(id, i) ? BossCombatEffects.physical(this)
                        : DamageSource.magic;
                    damage(p, source, RoyalTechniques.amount(id, i));
                }
                if (getSkillId() != id || attackSerial != serial || !isEntityAlive()) return;
            }
            if (id == SKILL_CROWN && !landed) {
                exposed = RoyalTechniques.length(id) - t - 1;
                dataWatcher.updateObject(16, -1);
            }
        }
        if (t >= RoyalTechniques.recovery(id)) {
            clearSkill();
            nextSkill = 1;
        }
    }

    private void advanceThrone(List<EntityPlayer> ps, int t) {
        if (t == RoyalGravity.FIRST) {
            effects(1, RoyalGravity.HOLD + 5, 0);
            int serial = attackSerial;
            for (EntityPlayer p : ps) {
                if (!audience.containsKey(p) || !valid(p)
                    || !canEntityBeSeen(p)
                    || !fields[0].contains(p.posX, p.posY, p.posZ)
                    || !fields[0].sharesFloor(worldObj, p.posX, p.boundingBox.minY, p.posZ)) continue;
                landed = true;
                catchPlayer(p);
                if (getSkillId() != SKILL_THRONE || attackSerial != serial || !isEntityAlive()) return;
            }
            beat = 1;
        } else if (t == RoyalGravity.contact(1)) {
            effects(1, 12, 1);
            moveGrips(t, GravitySignal.LANDED);
            if (getSkillId() == SKILL_THRONE && isEntityAlive()) restAfterGravity(RoyalGravity.END - t);
        } else if (!grips.isEmpty()) moveGrips(t, GravitySignal.CAUGHT);
        if (t >= RoyalGravity.END) clearSkill();
    }

    private void restAfterGravity(int recovery) {
        // Recovery is already part of this cast. Keep the existing reward for a complete dodge inside that window.
        nextSkill = 1;
        if (!landed) {
            exposed = recovery + 1;
            dataWatcher.updateObject(16, -1);
        }
    }

    private void verdictSignal(int i, int stage, int duration) {
        CombatEffects.send(this, attackSerial * 32 + i * 4, stage, duration, 2, verdictFields[i], SKILL_VERDICT, 0);
    }

    /** The next telegraph can start before the previous column falls. Each warning has its own audience. */
    private void warnVerdict(int i) {
        for (Object raw : worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) raw;
            if (inCourt(p)) audience.put(p, audience.getOrDefault(p, 0) | 1 << i);
        }
        verdictSignal(i, 0, RoyalGravity.verdict(i) - RoyalGravity.warning(i));
    }

    private void advanceVerdict(List<EntityPlayer> players, int tick) {
        for (int i = 1; i < verdictFields.length; i++) if (tick == RoyalGravity.warning(i)) warnVerdict(i);
        if (!grips.isEmpty())
            moveGrips(tick, tick >= RoyalGravity.RELEASE ? GravitySignal.LANDED : GravitySignal.CAUGHT);
        if (tick == RoyalGravity.verdict(beat)) {
            CombatGeometry zone = verdictFields[beat];
            verdictSignal(beat, 1, 12);
            int serial = attackSerial;
            for (EntityPlayer p : players) {
                // One pass over the union: even a captive high above the disk or behind cover takes exactly one hit.
                boolean captive = tick == RoyalGravity.IMPACT && grips.containsKey(p);
                if (!captive && ((audience.getOrDefault(p, 0) & 1 << beat) == 0 || !gravityTarget(p)
                    || !zone.contains(p.posX, p.posY, p.posZ)
                    || !zone.sharesFloor(worldObj, p.posX, p.boundingBox.minY, p.posZ))) continue;
                if (tick == RoyalGravity.GATHER) catchPlayer(p);
                else {
                    landed = true;
                    damage(p, BossCombatEffects.physical(this), RoyalGravity.amount(SKILL_VERDICT, beat));
                }
                if (getSkillId() != SKILL_VERDICT || attackSerial != serial || !isEntityAlive()) return;
            }
            if (tick == RoyalGravity.IMPACT) restAfterGravity(RoyalGravity.VERDICT_END - tick);
            else fields[0] = verdictFields[++beat];
        }
        if (tick >= RoyalGravity.VERDICT_END) clearSkill();
    }

    private boolean interceptedDeath() {
        if (worldObj.isRemote || dead || deathRecorded) return false;
        if (getHealth() > 0) return true;
        if (protectedBossHealth <= 0 && getCombatPhase() == 4 && !isEntityInvulnerable()) return false;
        setHealth(getCombatPhase() == 4 ? Math.max(1, protectedBossHealth) : 0);
        deathTime = 0;
        return true;
    }

    @Override
    protected void onDeathUpdate() {
        if (!interceptedDeath()) super.onDeathUpdate();
    }

    @Override
    public void onDeath(DamageSource s) {
        if (dead || deathRecorded || interceptedDeath()) return;
        super.onDeath(s);
        if (!dead && !worldObj.isRemote && getHealth() <= 0) {
            setHealth(1);
            deathTime = 0;
            return;
        }
        if (dead && !worldObj.isRemote && !deathRecorded) {
            deathRecorded = true;
            court.dismiss(this);
            cancelAttacks();
            ForgottenLakeEncounterData ledger = ForgottenLakeEncounterData.get(worldObj);
            ledger.kingDied(getEncounterId());
            ledger.refreshCourt(worldObj, getEncounterId(), -1);
            TileEntitySealedChest.refresh(worldObj, getEncounterId());
            state(DEFEATED);
            List<EntityPlayer> credited = new ArrayList<>();
            for (Object o : worldObj.playerEntities) {
                EntityPlayer p = (EntityPlayer) o;
                if (valid(p) && participants.contains(p.getUniqueID())) credited.add(p);
            }
            LoreRegistry.kingDefeated(this, s, credited);
        }
    }

    @Override
    protected void dropFewItems(boolean recentlyHit, int looting) {
        if (worldObj.isRemote) return;
        entityDropItem(LoreRegistry.kingCrown(), 0);
        EchoLoot.drop(this, "dc-10");
    }

    @Override
    @cpw.mods.fml.common.Optional.Method(modid = "mobsinfo")
    public void provideDropsInformation(ArrayList<MobDrop> drops) {
        drops.add(MobDrop.create(LoreRegistry.kingCrown()));
        EchoLoot.describe(drops, "dc-10");
    }

    private void writeIds(NBTTagCompound n, String key, Set<UUID> ids) {
        NBTTagList l = new NBTTagList();
        for (UUID id : ids) {
            NBTTagCompound entry = new NBTTagCompound();
            entry.setString("uuid", id.toString());
            l.appendTag(entry);
        }
        n.setTag(key, l);
    }

    private void readIds(NBTTagCompound n, String key, Set<UUID> ids) {
        ids.clear();
        NBTTagList l = n.getTagList(key, 10);
        for (int i = 0; i < l.tagCount(); i++) {
            try {
                ids.add(
                    UUID.fromString(
                        l.getCompoundTagAt(i)
                            .getString("uuid")));
            } catch (IllegalArgumentException ignored) { /*
                                                          * Ignore invalid legacy entry without clearing valid
                                                          * participants.
                                                          */ }
        }
    }

    public void writeEntityToNBT(NBTTagCompound n) {
        super.writeEntityToNBT(n);
        n.setInteger("royalAnnouncements", dataWatcher.getWatchableObjectInt(15));
        n.setInteger("extraRoyalAnnouncements", dataWatcher.getWatchableObjectInt(14));
        n.setInteger("royalRotation", rotation);
        n.setInteger("skillAnnouncements", dataWatcher.getWatchableObjectInt(17));
        n.setInteger("skillAnnouncementSerial", getSkillAnnouncementSerial());
        n.setInteger("healthSchema", BossVitality.KING_SCHEMA);
        n.setInteger("combat", combatTicks);
        n.setInteger("attackSerial", attackSerial);
        n.setInteger("nextSkill", nextSkill);
        n.setInteger("kingPhase", getCombatPhase());
        n.setInteger("lockTicks", lockTicks);
        court.save(n);
        n.setBoolean("enraged", isEnraged());
        n.setInteger("pullCycle", pullCycle);
        n.setInteger("singularityWindow", singularityWindow);
        n.setBoolean("engaged", engaged);
        n.setBoolean("deathRecorded", deathRecorded);
        NBTTagList rear = new NBTTagList();
        for (Map.Entry<UUID, Integer> e : behindTicks.entrySet()) {
            NBTTagCompound entry = new NBTTagCompound();
            entry.setString(
                "uuid",
                e.getKey()
                    .toString());
            entry.setInteger("ticks", e.getValue());
            rear.appendTag(entry);
        }
        n.setTag("rearTicks", rear);
        writeIds(n, "condemned", condemned);
        writeIds(n, "participants", participants);
    }

    public void readEntityFromNBT(NBTTagCompound n) {
        if (!worldObj.isRemote) cancelAttacks();
        boolean previous = restoringHealth;
        restoringHealth = true;
        try {
            super.readEntityFromNBT(n);
            if ("(旧日虚影)缄王".equals(getCustomNameTag())) setCustomNameTag("缄王");
        } finally {
            restoringHealth = previous;
        }
        dataWatcher.updateObject(15, n.getInteger("royalAnnouncements") & 0x3FFFFFFF);
        dataWatcher.updateObject(14, n.getInteger("extraRoyalAnnouncements") & 0x3FFFFFFF);
        landing.clear();
        close = false;
        dataWatcher.updateObject(17, n.getInteger("skillAnnouncements"));
        dataWatcher.updateObject(18, n.getInteger("skillAnnouncementSerial"));
        if (n.getInteger("healthSchema") < BossVitality.KING_SCHEMA) {
            float old = getHealth();
            getEntityAttribute(SharedMonsterAttributes.maxHealth).setBaseValue(MAX_HEALTH);
            restoreHealth(
                getEncounterState() == AWAKENING && old > 0 ? awakeningHealth()
                    : BossVitality.migrateKing(old, n.getInteger("healthSchema")));
        }
        combatTicks = n.getInteger("combat");
        attackSerial = Math.max(0, n.getInteger("attackSerial")) % 1000000;
        // Warning packets do not survive a reload. Never resume an invisible strike.
        skill(SKILL_NONE, 0);
        nextSkill = Math.min(160, Math.max(35, n.getInteger("nextSkill")));
        dataWatcher.updateObject(27, n.hasKey("kingPhase") ? Math.max(1, Math.min(4, n.getInteger("kingPhase"))) : 1);
        pullCycle = Math.max(0, Math.min(1200, n.getInteger("pullCycle")));
        singularityWindow = Math.max(0, Math.min(SINGULARITY_TICKS, n.getInteger("singularityWindow")));
        syncSingularity(pullCycle > 0 || n.getBoolean("enraged"));
        lock(Math.max(0, Math.min(BossVitality.SHIFT_TICKS, n.getInteger("lockTicks"))));
        engaged = n.getBoolean("engaged");
        deathRecorded = n.getBoolean("deathRecorded");
        court.read(n, getCombatPhase());
        rotation = Math.floorMod(n.getInteger("royalRotation"), ROTATIONS[getCombatPhase() - 1].length);
        behindTicks.clear();
        NBTTagList rear = n.getTagList("rearTicks", 10);
        for (int i = 0; i < rear.tagCount(); i++) {
            NBTTagCompound entry = rear.getCompoundTagAt(i);
            try {
                behindTicks.put(UUID.fromString(entry.getString("uuid")), Math.max(0, entry.getInteger("ticks")));
            } catch (IllegalArgumentException ignored) {}
        }
        exposed = 0;
        dataWatcher.updateObject(16, court.sealed() ? court.remaining() : 0);
        readIds(n, "condemned", condemned);
        readIds(n, "participants", participants);
        if (getEncounterState() == ACTIVE) resumeLegacyRound(n);
    }
}
