// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.entity.Entity;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.play.server.S29PacketSoundEffect;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoCombatProjectile;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;

/** Server authoritative throne encounter. Summoned guards never alter the native platform ledger. */
public class EntitySilentKing extends EntityEncounterBase {

    public static final int DORMANT = 0, AWAKENING = 1, ACTIVE = 2, RECOVERING = 3, DEFEATED = 4;
    public static final int ALERT_RADIUS = 55, AWAKENING_TICKS = 200;
    private static final int SINGULARITY_TICKS = 120 * 20;
    public static final float MAX_HEALTH = BossVitality.KING;
    public static final int GRAVITY_WINDUP_TICKS = 14, METEOR_WARNING_TICKS = 14, METEOR_TRACKING_TICKS = 28,
        METEOR_IMPACT_TICKS = 84;
    public static final int SKILL_NONE = 0, SKILL_ECHO = 1, SKILL_PULSE = 2, SKILL_CROWN = 3, SKILL_SHOCK = 4,
        SKILL_SWEEP = 5, SKILL_SEAL = 6, SKILL_ORBIT = 7, SKILL_THRONE = 8, SKILL_EDICT = 9, SKILL_VERDICT = 10;
    private static final int GUARD_LIMIT = 8, SHIELD_LIMIT = 900, RETURN_DELAY = 24;
    private static final int SEAL_FIRST = 32, SEAL_SECOND = 52, SEAL_END = 72, ORBIT_FIRST = 42, ORBIT_STEP = 16,
        ORBIT_END = 104;
    // Start each phase on its signature attack. The reactive proximity shock never consumes a rotation slot.
    private static final int[][] ROTATIONS = { { SKILL_ECHO, SKILL_SWEEP, SKILL_PULSE },
        { SKILL_THRONE, SKILL_SEAL, SKILL_PULSE, SKILL_SWEEP, SKILL_ECHO },
        { SKILL_EDICT, SKILL_CROWN, SKILL_ORBIT, SKILL_THRONE, SKILL_ECHO, SKILL_PULSE, SKILL_SWEEP },
        { SKILL_VERDICT, SKILL_SWEEP, SKILL_EDICT, SKILL_PULSE, SKILL_CROWN, SKILL_THRONE, SKILL_ORBIT, SKILL_ECHO } };
    private static final int[] COOLDOWN = { 0, 64, 145, 240, 150, 64, 120, 190, 165, 165, 220 };
    // Every watcher stores five independent 6-bit counters. Keep the existing ten slots in their original order.
    private static final int[] CAST_WATCHERS = { 17, 15, 14 };
    public static final int CAST_SLOTS = 5 * CAST_WATCHERS.length;
    private static final int[] EDICT_PITCH = { 61, 65, 62, 66 };
    // Reference identity distinguishes a newly connected player from the previous session with the same UUID.
    private final Set<EntityPlayer> warned = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<EntityPlayer> meteorWarned = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<EntityPlayer, ThroneGrip> grips = new IdentityHashMap<>();
    // Only the logical server touches this index. An entity ID cannot keep an unloaded world alive.
    private static final Map<EntityPlayer, Integer> CAPTORS = new WeakHashMap<>();
    private final Map<EntityPlayer, Integer> verdictAudience = new IdentityHashMap<>();
    private final Map<EntityPlayer, Integer> landing = new IdentityHashMap<>();
    private final CombatGeometry[] verdictFields = new CombatGeometry[5];
    private final Map<EntityPlayer, SilenceSample> listening = new IdentityHashMap<>();
    private final Map<EntityPlayer, RoyalTraction> slides = new IdentityHashMap<>();
    private final Map<EntityPlayer, RoyalTraction> airborne = new IdentityHashMap<>();
    private final Map<EntityPlayer, Integer> seals = new IdentityHashMap<>();
    private final CrushPressure pressure = new CrushPressure();
    private int rotation, beat;
    private boolean landed;
    private double heading;
    private final CombatGeometry[] fields = new CombatGeometry[4];
    private CombatGeometry meteor;
    private int exposed, pullCycle, singularityWindow;
    private final Set<UUID> condemned = new HashSet<>(), participants = new HashSet<>(),
        pendingGuards = new HashSet<>();
    private final Map<UUID, Integer> behindTicks = new HashMap<>();
    private final int[] cooldowns = new int[COOLDOWN.length];
    private int combatTicks, nextSkill = 160, attackSerial, lockTicks, guardWaveTicks;
    private boolean resolvingDamage, damageReachedFloor, restoringHealth;
    private float resolvingFloor, protectedBossHealth;
    private int meteorTicks = -1, pullDirection, meteorSerial, initialGuardTarget;
    private double echoX, echoY, echoZ;
    private UUID meteorTarget;
    private boolean engaged, deathRecorded, initialGuardsSummoned;

    public EntitySilentKing(World w) {
        super(w);
        setSize(6F, 12F);
        setCustomNameTag("旧日王座");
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
            || getSkillId() == SKILL_NONE && meteorTicks < 0) return false;
        if (pullCycle == 0) pullCycle = 1200;
        cancelAttacks();
        syncSingularity(true);
        nextSkill = 12;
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
        return dataWatcher.getWatchableObjectInt(30);
    }

    public int getGravityDirection() {
        return dataWatcher.getWatchableObjectInt(29) >>> 16;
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
        dataWatcher.updateObject(29, ticks | (pullDirection << 16));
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
        return getEncounterState() != ACTIVE || lockTicks > 0 || getGuardCount() > 0 || super.isEntityInvulnerable();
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
            enterPhase(phaseBefore + 1, players());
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
        if (transition && getCombatPhase() == phaseBefore) enterPhase(phaseBefore + 1, players());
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
        if (grips.isEmpty() && airborne.isEmpty() || !gravityTarget(p)) return false;
        ThroneGrip grip = grips.get(p);
        if (grip != null && followsGrip(p, grip)) return true;
        RoyalTraction lift = airborne.get(p);
        return lift != null && lift.descending(p, combatTicks)
            && battlefieldContains(p.posX, battlefieldY(), p.posZ)
            && p.posY > battlefieldY();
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

    private void closeSound() {
        // Follow the alternating gap along the normal, just inside the advancing wall.
        double side = ((attackSerial + beat) & 1) == 0 ? 3 : -3;
        soundAt(
            "edict.close",
            echoX - side * Math.sin(heading),
            echoY + .5,
            echoZ + side * Math.cos(heading),
            EDICT_PITCH[beat] / 63F);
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
        setCustomNameTag("缄王");
        initialGuardTarget = 6 + rand.nextInt(3);
        summonGuards(initialGuardTarget, false, true);
        initialGuardsSummoned = true;
        return true;
    }

    private void updateEncounter() {
        if (worldObj.isRemote || !isEntityAlive()) return;
        tickSingularity();
        if (getEncounterId().isEmpty()) return;
        // Older saves can resume a stride off the dais. Correct it on the owning server tick after chunk load.
        if (posX != anchorX || posY != anchorY || posZ != anchorZ) setPosition(anchorX, anchorY, anchorZ);
        for (int i = 1; i < cooldowns.length; i++) if (cooldowns[i] > 0) cooldowns[i]--;
        List<EntityPlayer> ps = players();
        // An interrupted lift can still leave a player falling. Expire it on re-entry or departure, independently
        // of the skill's recovery animation. It never grants a second lift or exempts horizontal movement.
        if (!airborne.isEmpty()) airborne.keySet()
            .removeIf(p -> inCourt(p) || !ps.contains(p));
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
            if (getVisualPhaseTicks() % 20 == 0 && livingSummons() < initialGuardTarget)
                summonGuards(initialGuardTarget - livingSummons(), false, true);
            if (getVisualPhaseTicks() >= AWAKENING_TICKS) {
                state(ACTIVE);
                nextSkill = attackInterval();
            }
            return;
        }
        if (ps.isEmpty()) {
            // No observer can carry an old warning back into the court after its client timer elapsed.
            if (getSkillId() != SKILL_NONE || meteorTicks >= 0) {
                cancelAttacks();
                nextSkill = Math.max(30, nextSkill);
            }
            return;
        }
        if (!initialGuardsSummoned && getCombatPhase() == 1) {
            initialGuardTarget = 6 + rand.nextInt(3);
            summonGuards(initialGuardTarget, false, true);
            initialGuardsSummoned = true;
            state(AWAKENING);
            restoreHealth(1);
            return;
        }
        engaged = true;
        trackRear(ps);
        combatTicks++;
        if (!landing.isEmpty()) landing.entrySet()
            .removeIf(e -> e.getValue() <= combatTicks || !valid(e.getKey()));
        if (lockTicks > 0) {
            lock(lockTicks - 1);
            return;
        }
        if (exposed > 0 && --exposed == 0) dataWatcher.updateObject(16, 0);
        boolean casting = getSkillId() != SKILL_NONE;
        advanceMeteor(ps);
        if (!casting && getSkillId() != SKILL_NONE) return;
        if (lockTicks > 0 || !isEntityAlive()) return;
        if (getGuardCount() > 0) {
            if (++guardWaveTicks >= SHIELD_LIMIT) expose();
            else return;
        }
        if (getCombatPhase() == 4 && getSkillId() != SKILL_VERDICT && ++guardWaveTicks >= 600) {
            summonGuards(Math.min(4, GUARD_LIMIT - pendingGuards.size()), true, false);
            guardWaveTicks = 0;
        }
        if (getSkillId() != SKILL_NONE) {
            advanceSkill(ps);
            return;
        }
        if (exposed > 0 || meteorTicks >= 0) return;
        if (cooldowns[SKILL_SHOCK] == 0 && nextSkill > 12) {
            for (EntityPlayer p : ps) {
                if (horizontalBodyDistanceSq(p) > 9 || Math.abs(p.posY - posY) > 5 || !canEntityBeSeen(p)) continue;
                beginSkill(SKILL_SHOCK, p);
                return;
            }
        }
        if (--nextSkill <= 0) nextSkill = chooseSkill(ps) ? attackInterval() : 10;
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

    private EntityPlayer priorityPlayer(List<EntityPlayer> ps) {
        for (EntityPlayer p : ps) if (isCondemned(p)) return p;
        return ps.get(rand.nextInt(ps.size()));
    }

    private List<EntityResidualOathguard> summons() {
        List<EntityResidualOathguard> out = new ArrayList<>();
        for (Object o : worldObj.loadedEntityList) if (o instanceof EntityResidualOathguard) {
            EntityResidualOathguard g = (EntityResidualOathguard) o;
            if (g.isKingSummon(getUniqueID())) out.add(g);
        }
        return out;
    }

    public boolean ownsSummonedGuard(UUID id) {
        return pendingGuards.contains(id);
    }

    public void summonedGuardDied(UUID id) {
        if (!pendingGuards.remove(id) || getGuardCount() == 0) return;
        dataWatcher.updateObject(16, pendingGuards.size());
        if (pendingGuards.isEmpty()) expose();
    }

    private int livingSummons() {
        return pendingGuards.size();
    }

    private void summonGuards(int count, boolean elite, boolean dormant) {
        List<EntityPlayer> ps = players();
        double yaw = Math.toRadians(getHomeYaw()), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double sx = Math.cos(yaw), sz = Math.sin(yaw);
        for (int i = 0; i < count; i++) {
            double side = (i & 1) == 0 ? -1 : 1;
            int row = i / 2;
            double x = 0, y = -1, z = 0;
            // Front-facing staggered banks leave the western entrance's z +/-3 walk clear.
            for (int attempt = 0; attempt < 60; attempt++) {
                double forward = 2 + ((row + attempt) % (elite ? 4 : 7)) * 2.8;
                double lateral = side * ((elite ? 8 : 9) + ((row / 4 + attempt / 7) % 4) * 3.2);
                double cx = anchorX + fx * forward + sx * lateral;
                double cz = anchorZ + fz * forward + sz * lateral;
                double cy = guardSurface(cx, cz);
                if (cy < 0 || !battlefieldContains(cx, cy, cz)) continue;
                net.minecraft.util.AxisAlignedBB body = net.minecraft.util.AxisAlignedBB
                    .getBoundingBox(cx - .65, cy + .01, cz - .65, cx + .65, cy + 2.6, cz + .65);
                if (!worldObj.getCollidingBoundingBoxes(this, body)
                    .isEmpty() || worldObj.isAnyLiquid(body) || !worldObj.checkNoEntityCollision(body)) continue;
                boolean supported = true;
                for (double dx : new double[] { -.55, .55 }) for (double dz : new double[] { -.55, .55 }) {
                    double floor = guardSurface(cx + dx, cz + dz);
                    if (floor < 0 || Math.abs(floor - cy) > .5) supported = false;
                }
                if (!supported) continue;
                x = cx;
                y = cy;
                z = cz;
                break;
            }
            if (y < 0) continue;
            EntityResidualOathguard g = new EntityResidualOathguard(worldObj);
            g.initialize(getEncounterId(), -1, x, y, z);
            g.configureKingSummon(getUniqueID(), dormant, elite);
            if (worldObj.spawnEntityInWorld(g)) {
                pendingGuards.add(g.getUniqueID());
                if (!dormant && !ps.isEmpty()) g.activateKingSummon(priorityPlayer(ps));
            }
        }
    }

    private double guardSurface(double x, double z) {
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

    private double surface(double x, double y, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!worldObj.getChunkProvider()
            .chunkExists(bx >> 4, bz >> 4)) return -1;
        for (int by = Math.min(254, (int) y); by >= 0; by--) {
            net.minecraft.util.AxisAlignedBB box = worldObj.getBlock(bx, by, bz)
                .getCollisionBoundingBoxFromPool(worldObj, bx, by, bz);
            if (box != null) return box.maxY;
        }
        return -1;
    }

    @Override
    protected void resetBattle() {
        if (deathRecorded || getEncounterState() == DEFEATED || awaitingChallenge()) return;
        for (EntityResidualOathguard g : summons()) g.setDead();
        pendingGuards.clear();
        participants.clear();
        engaged = false;
        exposed = 0;
        dataWatcher.updateObject(16, 0);
        cancelAttacks();
        landing.clear();
        airborne.clear();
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
        guardWaveTicks = 0;
        nextSkill = 160;
        java.util.Arrays.fill(cooldowns, 0);
        initialGuardsSummoned = false;
        state(RECOVERING);
    }

    private void enterPhase(int stage, List<EntityPlayer> ps) {
        cancelAttacks();
        rotation = 0;
        dataWatcher.updateObject(27, stage);
        lock(BossVitality.SHIFT_TICKS);
        sound("phase");
        java.util.Arrays.fill(cooldowns, 0);
        nextSkill = 20;
        guardWaveTicks = 0;
        exposed = 0;
        dataWatcher.updateObject(16, 0);
        if (stage == 2) {
            // Only guards present at the transition can uphold the shield. Orphaned saves cannot stall it.
            Set<UUID> live = new HashSet<>();
            for (EntityResidualOathguard guard : summons()) {
                if (!guard.isEntityAlive() || !pendingGuards.contains(guard.getUniqueID())) continue;
                if (live.size() >= GUARD_LIMIT) {
                    guard.setDead();
                    continue;
                }
                live.add(guard.getUniqueID());
                if (!ps.isEmpty()) guard.activateKingSummon(priorityPlayer(ps));
            }
            pendingGuards.retainAll(live);
            dataWatcher.updateObject(16, pendingGuards.size());
        }
    }

    private void cancelMeteor() {
        if (meteor != null) sendMeteor(2, 0);
        meteorWarned.clear();
        meteor = null;
        meteorTicks = -1;
        meteorTarget = null;
        dataWatcher.updateObject(30, -1);
    }

    private void expose() {
        exposed = 70;
        dataWatcher.updateObject(16, -1);
        nextSkill = 20;
        sound("warning");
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
        int[] order = ROTATIONS[getCombatPhase() - 1];
        for (int i = 0; i < order.length; i++) {
            int id = order[rotation];
            rotation = (rotation + 1) % order.length;
            if (cooldowns[id] > 0) continue;
            if (id == SKILL_CROWN) startMeteor(target);
            else beginSkill(id, target);
            return true;
        }
        return false;
    }

    private void beginSkill(int id, EntityPlayer target) {
        echoX = target.posX;
        echoY = CombatGeometry.groundY(worldObj, echoX, target.posY, target.posZ);
        echoZ = target.posZ;
        if (id == SKILL_THRONE || id == SKILL_VERDICT) {
            int x = (int) Math.round((echoX - posX) * 256), z = (int) Math.round((echoZ - posZ) * 256);
            dataWatcher.updateObject(12, (x & 65535) | (z << 16));
            dataWatcher.updateObject(13, (int) Math.round(echoY * 256));
            echoX = getGravityX();
            echoY = getGravityY();
            echoZ = getGravityZ();
        }
        heading = Math.atan2(echoZ - posZ, echoX - posX);
        pullDirection = id == SKILL_SWEEP ? 1 + rand.nextInt(5) : 0;
        lock(lockTicks);
        announceSkill(id);
        skill(id, 0);
        beat = 0;
        landed = false;
        attackSerial = (attackSerial + 1) % 1000000;
        cooldowns[id] = COOLDOWN[id];
        if (id == SKILL_VERDICT) {
            for (int i = 0; i < verdictFields.length; i++)
                verdictFields[i] = RoyalGravity.mark(id, i, echoX, echoY, echoZ, heading);
            fields[0] = verdictFields[0];
            warnVerdict(0);
            return;
        }
        // The two gravity casts use the same client timeline for their sound and geometry.
        if (id != SKILL_THRONE) sound(
            id == SKILL_EDICT ? "edict"
                : id == SKILL_SEAL ? "seal"
                    : id == SKILL_ORBIT ? "orbit"
                        : id == SKILL_SHOCK ? "domain"
                            : id == SKILL_PULSE ? "silence" : id == SKILL_ECHO ? "crush" : "pull");
        warn(impactTick());
    }

    /** Server beats also drive the repeated strike poses on the client. */
    public static int royalImpact(int id, int beat) {
        if (id == SKILL_THRONE) return RoyalGravity.contact(beat);
        if (id == SKILL_EDICT) return 19 + 14 * beat;
        return RoyalGravity.verdict(beat);
    }

    private int impactTick() {
        return impactTick(getSkillId(), beat);
    }

    public static int impactTick(int id, int beat) {
        switch (id) {
            case SKILL_CROWN:
                return METEOR_IMPACT_TICKS;
            case SKILL_ECHO:
                return RoyalCrush.contact(beat);
            case SKILL_THRONE:
            case SKILL_EDICT:
            case SKILL_VERDICT:
                return royalImpact(id, beat);
            case SKILL_SEAL:
                return beat == 0 ? SEAL_FIRST : SEAL_SECOND;
            case SKILL_ORBIT:
                return ORBIT_FIRST + ORBIT_STEP * beat;
            case SKILL_PULSE:
                return RoyalSilence.contact(beat);
            case SKILL_SHOCK:
                return 24 + beat * RETURN_DELAY;
            default:
                return GRAVITY_WINDUP_TICKS + beat * RETURN_DELAY;
        }
    }

    /** A complete beat, including both cuts and both rings, shares one immutable lock and one hit per player. */
    private void warn(int duration) {
        boolean outer = (beat & 1) == 0;
        switch (getSkillId()) {
            case SKILL_THRONE:
                // Only the catch is avoidable. Its matching press keeps that disk and has no new warning.
                if (!outer) {
                    warned.clear();
                    return;
                }
                fields[0] = RoyalGravity.mark(SKILL_THRONE, beat, echoX, echoY, echoZ, heading);
                break;
            case SKILL_EDICT:
                // Two parallel walls leave a 2.2-block aisle. Each reversal crosses the previous safe strip.
                double gap = (outer ? 1.65 : -1.65) * ((attackSerial & 1) == 0 ? 1 : -1);
                fields[0] = lane(heading, gap - 19.1, 38, 18);
                fields[1] = lane(heading, gap + 19.1, 38, 18);
                break;
            case SKILL_SEAL:
                fields[0] = lane(heading + (outer ? 1 : -1) * Math.PI / 4, 0, 21, 2.65);
                break;
            case SKILL_ORBIT:
                fields[0] = outer ? field(13, 25) : field(5.5, 15);
                double a = heading + beat * Math.PI / 2 * (getCombatPhase() == 4 ? -1 : 1);
                double radius = Math.min(38, Math.max(5.5, Math.hypot(echoX - posX, echoZ - posZ)));
                double px = posX + Math.cos(a) * radius, pz = posZ + Math.sin(a) * radius;
                fields[1] = new CombatGeometry(
                    CombatGeometry.POINT,
                    px,
                    CombatGeometry.groundY(worldObj, px, echoY, pz),
                    pz,
                    0,
                    0,
                    4.5,
                    0);
                break;
            case SKILL_PULSE:
                fields[0] = outer ? field(9, 25) : field(0, 11);
                break;
            case SKILL_SHOCK:
                fields[0] = outer ? field(0, 3) : field(6, 17);
                break;
            default:
                fields[0] = outer ? mark(0, 3.25) : mark(2.75, 12);
        }
        rememberAudience(warned);
        effects(0, duration, beat);
    }

    private void rememberAudience(Set<EntityPlayer> audience) {
        audience.clear();
        for (Object object : worldObj.playerEntities) {
            EntityPlayer player = (EntityPlayer) object;
            if (inCourt(player)) audience.add(player);
        }
    }

    private CombatGeometry lane(double angle, double offset, double reach, double width) {
        return RoyalGravity.lane(echoX, echoY, echoZ, angle, offset, reach, width);
    }

    private CombatGeometry mark(double inner, double outer) {
        return new CombatGeometry(
            inner == 0 ? CombatGeometry.POINT : CombatGeometry.RING,
            echoX,
            echoY,
            echoZ,
            0,
            0,
            outer,
            inner);
    }

    private CombatGeometry field(double inner, double outer) {
        return new CombatGeometry(
            inner == 0 ? CombatGeometry.CIRCLE : CombatGeometry.RING,
            posX,
            posY,
            posZ,
            0,
            0,
            outer,
            inner);
    }

    private void effects(int stage, int duration, int index) {
        int id = getSkillId(), sequence = attackSerial * 32 + index * fields.length;
        int direction = id == SKILL_SWEEP ? pullDirection : 0;
        for (int i = 0; i < fields.length && fields[i] != null; i++)
            CombatEffects.send(this, sequence + i, stage, duration, 2, fields[i], id, direction);
    }

    @Override
    public void setDead() {
        if (worldObj != null && !worldObj.isRemote && (fields[0] != null || meteor != null)) cancelAttacks();
        super.setDead();
    }

    private void cancelAttacks() {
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
        } else if (fields[0] != null) {
            effects(2, 0, beat);
            // Each skill uses the same slots on every beat. Stage 2 removes by sequence alone.
            if (beat > 0) effects(2, 0, beat - 1);
        }
        clearSkill();
        cancelMeteor();
    }

    private void clearSkill() {
        seals.clear();
        slides.clear();
        listening.clear();
        pressure.clear();
        if (!grips.isEmpty()) moveGrips(getSkillTicks(), true, false);
        verdictAudience.clear();
        java.util.Arrays.fill(verdictFields, null);
        java.util.Arrays.fill(fields, null);
        warned.clear();
        beat = pullDirection = 0;
        lock(lockTicks);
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
        boolean accepted = cast == SKILL_THRONE || cast == SKILL_VERDICT
            ? BossCombatEffects.hitFinal(this, p, type, amount)
            : BossCombatEffects.hit(this, p, type, amount);
        if (!accepted || !isEntityAlive()
            || phase != getCombatPhase()
            || cast != getSkillId()
            || isEntityInvulnerable()) return false;
        participants.add(p.getUniqueID());
        return true;
    }

    private void loadCrush(int elapsed) {
        if (elapsed == 0) soundAt("crush.load", echoX, echoY + .4, echoZ);
        for (EntityPlayer p : warned) {
            if (crushTarget(p) && insideWarning(p) && canEntityBeSeen(p)) pressure.press(p, elapsed);
            else pressure.release(p);
        }
    }

    private boolean crushTarget(EntityPlayer p) {
        if (p.isDead || p.dimension != dimension || !inCourt(p)) return false;
        for (Object player : worldObj.playerEntities) if (player == p) return true;
        return false;
    }

    private void crush(EntityPlayer p) {
        double height = pressure.strike(p);
        if (damage(p, DamageSource.magic, 11) && valid(p) && height > .1)
            damage(p, DamageSource.causeMobDamage(this), (float) Math.min(10, height * 2));
    }

    private void advanceTraction(List<EntityPlayer> ps) {
        Iterator<Map.Entry<EntityPlayer, RoyalTraction>> it = slides.entrySet()
            .iterator();
        while (it.hasNext()) {
            Map.Entry<EntityPlayer, RoyalTraction> entry = it.next();
            EntityPlayer p = entry.getKey();
            RoyalTraction slide = entry.getValue();
            if (p.ridingEntity != null || !ps.contains(p) || !valid(p)) {
                it.remove();
                continue;
            }
            double before = p.posY;
            boolean blocked = slide.slide(p, this, combatTicks);
            if (p.posY > before && !inCourt(p)) airborne.put(p, slide);
            if (blocked || slide.finished()) it.remove();
            if (blocked) {
                damage(p, DamageSource.causeMobDamage(this), 14);
                if (getSkillId() != SKILL_SWEEP || !isEntityAlive()) return;
            }
        }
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
        ThroneGrip grip = new ThroneGrip(p, serial * 32 + beat * fields.length);
        // damage checks life, phase and skill again after the hit. Also reject a replacement cast of the same skill.
        if (getSkillId() == SKILL_VERDICT) grip.gatherAt(verdictFields[3]);
        else if (!damage(p, DamageSource.magic, RoyalGravity.amount(SKILL_THRONE, beat))) return;
        if (attackSerial != serial || !retainGrip(p, grip)) return;
        grips.put(p, grip);
        CAPTORS.put(p, getEntityId());
        grip.move(p, getSkillTicks(), false);
        if (grips.get(p) == grip) CombatEffects.gravity(this, p, grip.sequence, true);
    }

    void onStartTracking(EntityPlayerMP viewer) {
        int now = getSkillTicks(), id = getSkillId();
        if (id == SKILL_THRONE && now < RoyalGravity.FIRST)
            CombatEffects.gravityWarning(viewer, this, attackSerial * 32, RoyalGravity.FIRST - now, fields[0], id);
        if (id == SKILL_VERDICT) {
            for (int i = 0; i < verdictFields.length; i++) {
                int remaining = RoyalGravity.verdict(i) - now;
                if (remaining > 0 && now >= RoyalGravity.warning(i)) CombatEffects.gravityWarning(
                    viewer,
                    this,
                    attackSerial * 32 + i * fields.length,
                    remaining,
                    verdictFields[i],
                    id);
            }
        }
        for (Map.Entry<EntityPlayer, ThroneGrip> entry : grips.entrySet())
            CombatEffects.gravitySnapshot(viewer, this, entry.getKey(), entry.getValue().sequence);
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

    /** The remote player and boss may start tracking in either order. */
    static void trackingPlayer(EntityPlayerMP viewer, EntityPlayer victim) {
        EntitySilentKing king = captor(victim);
        if (king != null) CombatEffects.gravitySnapshot(viewer, king, victim, king.grips.get(victim).sequence);
    }

    /** Only the original connection can finish a catch. Interruptions lower survivors without a second hit. */
    private void moveGrips(int tick, boolean release, boolean slam) {
        Iterator<Map.Entry<EntityPlayer, ThroneGrip>> it = grips.entrySet()
            .iterator();
        while (it.hasNext()) {
            Map.Entry<EntityPlayer, ThroneGrip> entry = it.next();
            EntityPlayer p = entry.getKey();
            ThroneGrip grip = entry.getValue();
            boolean bound = retainGrip(p, grip);
            if (bound) grip.move(p, tick, release);
            if (bound && !release) continue;
            // Remove before invoking damage: reflected damage can synchronously interrupt this entire cast.
            it.remove();
            CAPTORS.remove(p, getEntityId());
            CombatEffects.gravity(this, p, grip.sequence, false);
            if (bound && slam) {
                damage(p, DamageSource.magic, RoyalGravity.amount(SKILL_THRONE, beat));
                if (valid(p)) landing.put(p, combatTicks + RoyalGravity.PROTECTION);
                if (getSkillId() != SKILL_THRONE || !isEntityAlive()) return;
            }
        }
    }

    /** Network movement updates can overwrite prevPos. Compare consecutive samples from the king's clock. */
    private static final class SilenceSample {

        private double x, y, z;
        private boolean swinging, heard;
        private int swing;

        private boolean sample(EntityPlayer p) {
            double dx = p.posX - x, dy = p.posY - y, dz = p.posZ - z;
            double threshold = p.isSneaking() ? .15 : .08;
            boolean step = dx * dx + dz * dz > threshold * threshold || !p.onGround && dy > .24;
            boolean strike = p.isSwingInProgress && (!swinging || p.swingProgressInt < swing);
            x = p.posX;
            y = p.posY;
            z = p.posZ;
            swinging = p.isSwingInProgress;
            swing = p.swingProgressInt;
            return strike || p.ridingEntity == null && step;
        }
    }

    private void listen(List<EntityPlayer> ps, int elapsed) {
        if (elapsed == 0) sound("silence.listen");
        for (EntityPlayer p : ps) {
            if (!warned.contains(p)) continue;
            SilenceSample s = listening.get(p);
            if (s == null) {
                // Seed one tick early so a swing already in progress is quiet, even on the first listening tick.
                s = new SilenceSample();
                listening.put(p, s);
                s.sample(p);
            } else if (!s.heard && s.sample(p) && insideWarning(p) && canEntityBeSeen(p)) {
                s.heard = true;
                if (p instanceof EntityPlayerMP && ((EntityPlayerMP) p).playerNetServerHandler != null)
                    ((EntityPlayerMP) p).playerNetServerHandler.sendPacket(
                        new S29PacketSoundEffect("gtsr:king.silence.breach", p.posX, p.posY, p.posZ, .85F, 1F));
            }
        }
    }

    private void gatherDomain(List<EntityPlayer> ps, int remaining) {
        if (remaining < 8 || remaining > 20 || remaining % 4 != 0) return;
        for (EntityPlayer p : ps) {
            if (!warned.contains(p) || !insideWarning(p) || !canEntityBeSeen(p)) continue;
            double dx = p.posX - posX, dz = p.posZ - posZ;
            if (beat == 0) nudge(p, dx, dz, .09);
            else drawDomain(p, dx, dz, .14);
        }
    }

    private void drawDomain(EntityPlayer p, double dx, double dz, double force) {
        // Keep the inward pulse grounded and ease off at the near edge of the ring.
        double distance = Math.hypot(dx, dz);
        if (distance <= fields[0].inner) return;
        double scale = (distance - fields[0].inner) / distance;
        nudge(p, -dx * scale, -dz * scale, force);
    }

    private void advanceSkill(List<EntityPlayer> ps) {
        int id = getSkillId(), t = getSkillTicks() + 1;
        skill(id, t);
        if (id == SKILL_VERDICT) {
            advanceVerdict(ps, t);
            return;
        }
        if (id == SKILL_SWEEP && !slides.isEmpty()) {
            advanceTraction(ps);
            if (getSkillId() != id || !isEntityAlive()) return;
        }
        if (id == SKILL_SHOCK) gatherDomain(ps, impactTick() - t);
        if (id == SKILL_PULSE && t >= impactTick() - RoyalSilence.LISTEN - 1 && t < impactTick())
            listen(ps, t - impactTick() + RoyalSilence.LISTEN);
        if (id == SKILL_ECHO && t >= impactTick() - RoyalCrush.LOAD && t < impactTick())
            loadCrush(t - impactTick() + RoyalCrush.LOAD);
        boolean press = id == SKILL_THRONE && (beat & 1) != 0;
        if (press && !grips.isEmpty() && t < impactTick()) moveGrips(t, false, false);
        if (t == impactTick()) {
            int duration = id == SKILL_THRONE && !press ? RoyalGravity.HOLD + 5
                : id == SKILL_ECHO ? RoyalCrush.AFTER : 12;
            effects(1, duration, beat);
            if (id == SKILL_ECHO) soundAt(beat == 0 ? "crush.break" : "crush.roll", echoX, echoY + .4, echoZ);
            else if (id == SKILL_PULSE) sound("silence.close");
            else if (id == SKILL_SHOCK) sound(beat == 0 ? "domain.out" : "domain.in");
            else if (id == SKILL_SWEEP) soundAt("pull.hit", echoX, echoY + .5, echoZ);
            else if (id == SKILL_SEAL) soundAt(beat == 0 ? "seal.first" : "seal.second", echoX, echoY + .5, echoZ);
            else if (id == SKILL_ORBIT) {
                sound("orbit.pass");
                soundAt("orbit.cast", fields[1].x, fields[1].y + .5, fields[1].z);
            } else if (id == SKILL_EDICT) closeSound();
            if (press) {
                moveGrips(t, true, true);
                if (getSkillId() != id || !isEntityAlive()) return;
                restAfterGravity(RoyalGravity.END - t);
            } else for (EntityPlayer p : ps) {
                if (!warned.contains(p) || !valid(p) || !canEntityBeSeen(p)) continue;
                if (id == SKILL_ECHO && !crushTarget(p)) continue;
                if (id == SKILL_PULSE && (!listening.containsKey(p) || !listening.get(p).heard)) continue;
                boolean point = id == SKILL_ORBIT && fields[1].contains(p.posX, p.posY, p.posZ);
                if (!point && !insideWarning(p)) continue;
                if (id == SKILL_THRONE && !fields[0].sharesFloor(worldObj, p.posX, p.boundingBox.minY, p.posZ))
                    continue;
                landed = true;
                strike(p, id, point);
                if (getSkillId() != id || !isEntityAlive()) return; // reflected damage may have changed the phase
            }
            if (id == SKILL_ECHO) pressure.clear();
            if (id == SKILL_PULSE) listening.clear();
            if (id == SKILL_SEAL && beat == lastBeat(id)) seals.clear();
            if (beat < lastBeat(id)) {
                beat++;
                if (id == SKILL_SWEEP) {
                    pullDirection = pullDirection == 1 ? 2 : (pullDirection ^ 1);
                    lock(lockTicks);
                }
                warn(impactTick() - t);
                return;
            }
        }
        if (id == SKILL_THRONE) {
            if (t >= RoyalGravity.END) clearSkill();
            return;
        }
        int end = id == SKILL_ECHO ? RoyalCrush.end(getCombatPhase())
            : id == SKILL_SWEEP && beat == 1 ? impactTick() + RoyalTraction.DURATION
                : id == SKILL_PULSE ? RoyalSilence.end(getCombatPhase())
                    : id == SKILL_SEAL ? SEAL_END
                        : id == SKILL_ORBIT ? ORBIT_END
                            : id >= SKILL_THRONE ? impactTick() + 12 : impactTick() + (beat == 0 ? RETURN_DELAY : 0);
        if (t >= end) {
            clearSkill();
            if (!landed) expose();
        }
    }

    private int lastBeat(int id) {
        if (id == SKILL_ORBIT || id == SKILL_EDICT) return 3;
        if (id == SKILL_SEAL || id == SKILL_THRONE) return 1;
        return getCombatPhase() >= (id == SKILL_SHOCK ? 3 : 2) ? 1 : 0;
    }

    private boolean insideWarning(EntityPlayer p) {
        if (getSkillId() == SKILL_SHOCK && beat == 0) {
            // BossFieldMesh offsets the circle by the king's half extents, then measures from the player's feet.
            double dx = Math.max(0, Math.abs(p.posX - fields[0].x) - width * .5);
            double dz = Math.max(0, Math.abs(p.posZ - fields[0].z) - width * .5);
            return dx * dx + dz * dz <= 9 && Math.abs(p.posY - fields[0].y) <= 5;
        }
        for (CombatGeometry field : fields) {
            if (field == null) break;
            if (field.contains(p.posX, p.posY, p.posZ)) return true;
        }
        return false;
    }

    private void strike(EntityPlayer p, int id, boolean point) {
        switch (id) {
            case SKILL_THRONE:
                catchPlayer(p);
                break;
            case SKILL_EDICT:
                closeEdict(p);
                break;
            case SKILL_ECHO:
                crush(p);
                break;
            case SKILL_SWEEP:
                if (damage(p, DamageSource.magic, 10) && valid(p) && p.ridingEntity == null)
                    slides.put(p, new RoyalTraction(p, pullDirection));
                break;
            case SKILL_PULSE:
                if (damage(p, DamageSource.magic, 11) && valid(p)) {
                    p.addPotionEffect(new PotionEffect(Potion.weakness.id, 100, 1));
                    p.addPotionEffect(new PotionEffect(Potion.moveSlowdown.id, 55, 0));
                    if (p.ridingEntity == null) {
                        p.motionX = p.motionZ = 0;
                        p.motionY = p.onGround ? 0 : Math.min(p.motionY, -.65);
                        p.velocityChanged = true;
                    }
                }
                break;
            case SKILL_SHOCK:
                if (damage(p, DamageSource.magic, 12) && p.ridingEntity == null) {
                    double dx = p.posX - posX, dz = p.posZ - posZ;
                    if (beat == 0) push(p, dx, dz, 1.15);
                    else drawDomain(p, dx, dz, .95);
                }
                break;
            case SKILL_SEAL:
                crossCut(p);
                break;
            case SKILL_ORBIT:
                if (damage(p, DamageSource.magic, point ? 16 : 12) && valid(p) && p.ridingEntity == null) {
                    double dx = p.posX - posX, dz = p.posZ - posZ;
                    int turn = getCombatPhase() == 4 ? -1 : 1;
                    if (point) push(p, dx, dz, .85);
                    else nudge(p, -turn * dz, turn * dx, .58);
                }
                break;
        }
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
        CombatEffects
            .send(this, attackSerial * 32 + i * fields.length, stage, duration, 2, verdictFields[i], SKILL_VERDICT, 0);
    }

    /** The next telegraph can start before the previous column falls. Each warning has its own audience. */
    private void warnVerdict(int i) {
        for (Object raw : worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) raw;
            if (inCourt(p)) verdictAudience.put(p, verdictAudience.getOrDefault(p, 0) | 1 << i);
        }
        verdictSignal(i, 0, RoyalGravity.verdict(i) - RoyalGravity.warning(i));
    }

    private void advanceVerdict(List<EntityPlayer> players, int tick) {
        for (int i = 1; i < verdictFields.length; i++) if (tick == RoyalGravity.warning(i)) warnVerdict(i);
        if (!grips.isEmpty()) moveGrips(tick, tick >= RoyalGravity.RELEASE, false);
        if (tick == RoyalGravity.verdict(beat)) {
            CombatGeometry zone = verdictFields[beat];
            verdictSignal(beat, 1, 12);
            int serial = attackSerial;
            for (EntityPlayer p : players) {
                // One pass over the union: even a captive high above the disk or behind cover takes exactly one hit.
                boolean captive = tick == RoyalGravity.IMPACT && grips.containsKey(p);
                if (!captive && ((verdictAudience.getOrDefault(p, 0) & 1 << beat) == 0 || !gravityTarget(p)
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

    private void closeEdict(EntityPlayer p) {
        if (!damage(p, DamageSource.magic, 13) || !valid(p)) return;
        p.addPotionEffect(new PotionEffect(Potion.weakness.id, 80, 2));
        if (p.ridingEntity != null) return;
        // The safe aisle moves off-centre. Use the actual closing wall, never the lock point, to choose a side.
        double nx = -Math.sin(heading), nz = Math.cos(heading);
        double side = fields[0].contains(p.posX, p.posY, p.posZ) ? -1 : 1;
        double normal = p.motionX * nx + p.motionZ * nz;
        double delta = (beat == 3 ? 0 : side * .18) - normal;
        p.addVelocity(nx * delta, 0, nz * delta);
        p.velocityChanged = true;
    }

    private void crossCut(EntityPlayer p) {
        if (!damage(p, DamageSource.causeMobDamage(this), beat == 0 ? 11 : 15) || !valid(p)) return;
        boolean crossed = beat == 1 && seals.containsKey(p);
        if (beat == 0) seals.put(p, 1);
        CombatGeometry blade = fields[0];
        double nx = blade.z - blade.tz, nz = blade.tx - blade.x;
        double side = (p.posX - echoX) * nx + (p.posZ - echoZ) * nz;
        // A lone blade draws the victim across its edge. A second cut through the same seal kicks them away.
        double direction = (side < 0) == crossed ? -1 : 1;
        nudge(p, nx * direction, nz * direction, crossed ? .92 : .46);
    }

    private void push(EntityPlayer p, double dx, double dz, double force) {
        if (!valid(p)) return;
        double scale = force / Math.max(.01, Math.hypot(dx, dz));
        p.addVelocity(dx * scale, .28, dz * scale);
        p.velocityChanged = true;
    }

    private void startMeteor(EntityPlayer p) {
        announceSkill(SKILL_CROWN);
        meteorSerial = (meteorSerial + 1) % 1000000;
        meteorTicks = 0;
        meteorTarget = p.getUniqueID();
        markMeteor(p);
        rememberAudience(meteorWarned);
        cooldowns[SKILL_CROWN] = COOLDOWN[SKILL_CROWN];
        sound("meteor");
        dataWatcher.updateObject(30, 0);
        sendMeteor(0, METEOR_IMPACT_TICKS);
    }

    private void markMeteor(EntityPlayer p) {
        double ground = surface(p.posX, p.posY, p.posZ);
        meteor = new CombatGeometry(CombatGeometry.POINT, p.posX, ground < 0 ? p.posY : ground, p.posZ, 0, 0, 8, 0);
    }

    private void sendMeteor(int stage, int duration) {
        CombatEffects.send(this, 1900000000 + meteorSerial * 32, stage, duration, 2, meteor, SKILL_CROWN, 0);
    }

    /** A short velocity nudge leaves normal movement and block collisions in charge between pulses. */
    private void nudge(EntityPlayer p, double dx, double dz, double force) {
        double distance = Math.hypot(dx, dz);
        if (distance < .1 || p.ridingEntity != null) return;
        double speed = (p.motionX * dx + p.motionZ * dz) / distance;
        double step = Math.min(force, Math.min(Math.max(.24, force), distance * .25) - speed);
        if (step <= 0) return;
        p.addVelocity(dx * step / distance, 0, dz * step / distance);
        p.velocityChanged = true;
    }

    private boolean meteorTarget(EntityPlayer p) {
        return meteorWarned.contains(p) && valid(p) && meteor.contains(p.posX, p.posY, p.posZ) && canEntityBeSeen(p);
    }

    private void repelMeteor(EntityPlayer p) {
        if (!valid(p) || p.ridingEntity != null) return;
        double dx = p.posX - meteor.x, dz = p.posZ - meteor.z;
        double distance = Math.hypot(dx, dz);
        if (distance < .01) {
            // At ground zero there is no radial normal. Launch away from the throne.
            dx = p.posX - posX;
            dz = p.posZ - posZ;
        }
        push(p, dx, dz, 1.15 - .8 * distance / meteor.radius);
    }

    private void advanceMeteor(List<EntityPlayer> ps) {
        if (meteorTicks < 0) return;
        meteorTicks++;
        dataWatcher.updateObject(30, meteorTicks);
        if (meteorTicks <= METEOR_TRACKING_TICKS && (meteorTicks % 5 == 0 || meteorTicks == METEOR_TRACKING_TICKS)) {
            for (EntityPlayer p : ps) if (p.getUniqueID()
                .equals(meteorTarget)) {
                    markMeteor(p);
                    sendMeteor(0, METEOR_IMPACT_TICKS - meteorTicks);
                    // The final lock anchors two diagonal cuts. Both strike before the crown lands.
                    if (meteorTicks == METEOR_TRACKING_TICKS && getCombatPhase() >= 3 && canEntityBeSeen(p))
                        beginSkill(SKILL_SEAL, p);
                    break;
                }
        }
        int elapsed = meteorTicks - METEOR_TRACKING_TICKS;
        if (elapsed == 0) soundAt("meteor.lock", meteor.x, meteor.y + .5, meteor.z);
        if (meteorTicks < METEOR_IMPACT_TICKS) {
            if (elapsed >= 0 && elapsed % 4 == 0) {
                double strength = .06 + .12 * elapsed / (METEOR_IMPACT_TICKS - METEOR_TRACKING_TICKS);
                for (EntityPlayer p : ps) if (meteorTarget(p)) nudge(p, meteor.x - p.posX, meteor.z - p.posZ, strength);
            }
            return;
        }
        sendMeteor(1, 20);
        soundAt("meteor.fall", meteor.x, meteor.y + .5, meteor.z);
        DamageSource explosion = new DamageSource("explosion").setExplosion();
        boolean struck = false;
        for (EntityPlayer p : ps) {
            if (!meteorTarget(p)) continue;
            struck = true;
            boolean accepted = damage(p, DamageSource.magic, 18);
            if (meteorTicks < 0) return;
            accepted |= damage(p, explosion, 22);
            if (meteorTicks < 0) return;
            if (accepted) repelMeteor(p);
        }
        // The linked slash finishes later. A meteor hit prevents a false riposte even if both cuts missed.
        if (getSkillId() != SKILL_NONE) landed |= struck;
        else if (!struck) expose();
        meteorWarned.clear();
        meteorTicks = -1;
        meteorTarget = null;
        dataWatcher.updateObject(30, -1);
    }

    /** A mod may zero watcher 6 without going through setHealth. Stop that before Forge publishes a death. */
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
            for (EntityResidualOathguard guard : summons()) guard.setDead();
            cancelAttacks();
            ForgottenLakeEncounterData court = ForgottenLakeEncounterData.get(worldObj);
            court.kingDied(getEncounterId());
            court.refreshCourt(worldObj, getEncounterId(), -1);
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
        entityDropItem(LoreRegistry.kingCrown(), 0);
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
        n.setInteger("guardWaveTicks", guardWaveTicks);
        n.setBoolean("enraged", isEnraged());
        n.setInteger("pullCycle", pullCycle);
        n.setInteger("singularityWindow", singularityWindow);
        n.setBoolean("engaged", engaged);
        n.setBoolean("deathRecorded", deathRecorded);
        n.setInteger("initialGuardTarget", initialGuardTarget);
        n.setBoolean("initialGuards", initialGuardsSummoned);
        for (int i = 1; i < cooldowns.length; i++) n.setInteger("cooldown" + i, cooldowns[i]);
        n.setInteger("meteorSerial", meteorSerial);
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
        writeIds(n, "pendingGuards", pendingGuards);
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
        airborne.clear();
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
        guardWaveTicks = Math.max(0, Math.min(SHIELD_LIMIT, n.getInteger("guardWaveTicks")));
        engaged = n.getBoolean("engaged");
        deathRecorded = n.getBoolean("deathRecorded");
        initialGuardsSummoned = n.getBoolean("initialGuards");
        initialGuardTarget = Math
            .min(GUARD_LIMIT, n.hasKey("initialGuardTarget") ? n.getInteger("initialGuardTarget") : 6);
        rotation = Math.floorMod(n.getInteger("royalRotation"), ROTATIONS[getCombatPhase() - 1].length);
        pullDirection = 0;
        lock(lockTicks);
        for (int i = 1; i < cooldowns.length; i++)
            cooldowns[i] = Math.min(COOLDOWN[i], Math.max(0, n.getInteger("cooldown" + i)));
        meteorSerial = Math.max(0, n.getInteger("meteorSerial")) % 1000000;
        meteorTicks = -1;
        meteorTarget = null;
        dataWatcher.updateObject(30, -1);
        behindTicks.clear();
        NBTTagList rear = n.getTagList("rearTicks", 10);
        for (int i = 0; i < rear.tagCount(); i++) {
            NBTTagCompound entry = rear.getCompoundTagAt(i);
            try {
                behindTicks.put(UUID.fromString(entry.getString("uuid")), Math.max(0, entry.getInteger("ticks")));
            } catch (IllegalArgumentException ignored) {}
        }
        readIds(n, "pendingGuards", pendingGuards);
        exposed = 0;
        dataWatcher.updateObject(16, getCombatPhase() == 2 && guardWaveTicks < SHIELD_LIMIT ? pendingGuards.size() : 0);
        readIds(n, "condemned", condemned);
        readIds(n, "participants", participants);
        if (getEncounterState() == ACTIVE) resumeLegacyRound(n);
    }
}
