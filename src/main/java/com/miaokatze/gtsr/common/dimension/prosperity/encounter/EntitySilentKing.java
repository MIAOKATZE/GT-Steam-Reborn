// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSourceIndirect;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;

/** Server authoritative throne encounter. Summoned guards never alter the native platform ledger. */
public class EntitySilentKing extends EntityEncounterBase {

    public static final int DORMANT = 0, AWAKENING = 1, ACTIVE = 2, RECOVERING = 3, DEFEATED = 4;
    public static final int ALERT_RADIUS = 55, AWAKENING_TICKS = 200;
    public static final float MAX_HEALTH = BossVitality.KING;
    public static final int GRAVITY_WINDUP_TICKS = 14, METEOR_WARNING_TICKS = 14, METEOR_TRACKING_TICKS = 28,
        METEOR_IMPACT_TICKS = 84;
    public static final int SKILL_NONE = 0, SKILL_ECHO = 1, SKILL_PULSE = 2, SKILL_CROWN = 3, SKILL_SHOCK = 4,
        SKILL_SWEEP = 5, SKILL_SEAL = 6, SKILL_ORBIT = 7;
    private static final int GUARD_LIMIT = 8, SHIELD_LIMIT = 900, RETURN_DELAY = 24;
    private static final int SEAL_FIRST = 32, SEAL_SECOND = 52, SEAL_END = 72, ORBIT_FIRST = 42, ORBIT_STEP = 16,
        ORBIT_END = 104;
    private static final double STRIDE_LIMIT = 3.25;
    // Start each phase on its signature attack. The reactive proximity shock never consumes a rotation slot.
    private static final int[][] ROTATIONS = { { SKILL_ECHO, SKILL_SWEEP },
        { SKILL_SEAL, SKILL_PULSE, SKILL_SWEEP, SKILL_ECHO },
        { SKILL_CROWN, SKILL_ORBIT, SKILL_SEAL, SKILL_ECHO, SKILL_PULSE, SKILL_SWEEP },
        { SKILL_ORBIT, SKILL_SWEEP, SKILL_SEAL, SKILL_PULSE, SKILL_CROWN, SKILL_ECHO } };
    private static final int[] COOLDOWN = { 0, 80, 220, 320, 280, 80, 205, 260 };
    private int rotation, beat;
    private boolean landed, meteorVisible;
    private double heading;
    private CombatGeometry primary, satellite;
    private int exposed;
    private final Set<UUID> condemned = new HashSet<>(), participants = new HashSet<>(),
        pendingGuards = new HashSet<>();
    private final Map<UUID, Integer> behindTicks = new HashMap<>();
    private final int[] cooldowns = new int[8];
    private int combatTicks, nextSkill = 160, attackSerial, lockTicks, absentTicks, guardWaveTicks;
    private boolean resolvingDamage, damageReachedFloor, restoringHealth;
    private float resolvingFloor, protectedBossHealth;
    private long lastPlayerPresence = -1;
    private int meteorTicks = -1, pullDirection, meteorSerial, initialGuardTarget;
    private double echoX, echoY, echoZ, meteorX, meteorY, meteorZ;
    private UUID meteorTarget;
    private boolean engaged, deathRecorded, initialGuardsSummoned;

    public EntitySilentKing(World w) {
        super(w);
        setSize(6F, 12F);
        setCustomNameTag("旧日王座");
    }

    protected void entityInit() {
        super.entityInit();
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
        return dataWatcher.getWatchableObjectInt(26);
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
        return dataWatcher.getWatchableObjectInt(28) != 0;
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
        if (id < 1 || id > SKILL_ORBIT) return 0;
        if (id > 5) return (dataWatcher.getWatchableObjectInt(15) >>> ((id - 6) * 6)) & 63;
        return (dataWatcher.getWatchableObjectInt(17) >>> ((id - 1) * 6)) & 63;
    }

    public int getSkillAnnouncementSerial() {
        return dataWatcher.getWatchableObjectInt(18);
    }

    private void announceSkill(int id) {
        int watcher = id > 5 ? 15 : 17;
        int shift = (id > 5 ? id - 6 : id - 1) * 6, packed = dataWatcher.getWatchableObjectInt(watcher);
        int next = (getSkillCastSerial(id) + 1) & 63;
        dataWatcher.updateObject(watcher, (packed & ~(63 << shift)) | (next << shift));
        dataWatcher.updateObject(18, getSkillAnnouncementSerial() + 1);
    }

    private void skill(int id, int ticks) {
        dataWatcher.updateObject(25, id);
        dataWatcher.updateObject(26, ticks);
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
        return source.isProjectile() || source instanceof EntityDamageSourceIndirect
            || source.getSourceOfDamage() != null && source.getSourceOfDamage() != source.getEntity();
    }

    private float limitRangedDamage(DamageSource source, float amount) {
        return isRangedDamage(source) ? Math.min(BossVitality.RANGED_CAP, amount) : amount;
    }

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

    private boolean valid(EntityPlayer p) {
        return p.isEntityAlive() && p.worldObj == worldObj
            && !p.capabilities.isCreativeMode
            && !p.capabilities.disableDamage;
    }

    private boolean front(Entity source) {
        double yaw = getHomeYaw() * Math.PI / 180;
        return -Math.sin(yaw) * (source.posX - posX) + Math.cos(yaw) * (source.posZ - posZ) >= 0;
    }

    public boolean attackEntityFrom(DamageSource source, float amount) {
        Entity attacker = source.getEntity();
        if (worldObj.isRemote || isEntityInvulnerable()
            || !(attacker instanceof EntityPlayer)
            || !valid((EntityPlayer) attacker)
            || !canEntityBeSeen(attacker)) return false;
        EntityPlayer player = (EntityPlayer) attacker;
        boolean wasParticipant = participants.contains(player.getUniqueID());
        participants.add(player.getUniqueID());
        engaged = true;
        if (Float.isNaN(amount) || amount <= 0) {
            if (!wasParticipant) participants.remove(player.getUniqueID());
            return false;
        }
        boolean counter = isExposed() && !isRangedDamage(source)
            && source.getSourceOfDamage() == player
            && EncounterHitboxes.attackDistanceSq(player, this) < 36;
        float before = getHealth();
        if (counter) amount += MAX_HEALTH * .025F;
        boolean accepted = super.attackEntityFrom(
            source,
            limitRangedDamage(source, Float.isInfinite(amount) ? Float.MAX_VALUE : amount));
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
        // Forge hurt hooks run inside super.damageEntity; also bound the final health loss after those hooks.
        if (isRangedDamage(source)) resolvingFloor = Math.max(resolvingFloor, getHealth() - BossVitality.RANGED_CAP);
        damageReachedFloor = false;
        resolvingDamage = true;
        try {
            super.damageEntity(source, limitRangedDamage(source, amount));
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

    private List<EntityPlayer> players() {
        List<EntityPlayer> out = new ArrayList<>();
        for (Object o : worldObj.getEntitiesWithinAABB(EntityPlayer.class, boundingBox.expand(55, 55, 55))) {
            EntityPlayer p = (EntityPlayer) o;
            if (valid(p) && getDistanceSqToEntity(p) <= ALERT_RADIUS * ALERT_RADIUS) out.add(p);
        }
        return out;
    }

    public boolean isCondemned(EntityPlayer p) {
        return condemned.contains(p.getUniqueID());
    }

    private void sound(String event) {
        worldObj.playSoundEffect(posX, posY + 4, posZ, "gtsr:king." + event, 2F, isEnraged() ? .85F : .6F);
    }

    private void trackRear(List<EntityPlayer> ps) {
        for (EntityPlayer p : ps) if (!front(p)) {
            UUID id = p.getUniqueID();
            int t = behindTicks.containsKey(id) ? behindTicks.get(id) + 1 : 1;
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
                    dataWatcher.updateObject(28, 1);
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

    /** Start ordinary awakening even when the mission administrator is in creative mode. */
    public boolean awakenForMission() {
        if (worldObj.isRemote || !isEntityAlive()
            || getEncounterState() == DEFEATED
            || !ForgottenLakeEncounterData.get(worldObj)
                .kingReady(getEncounterId()))
            return false;
        if (getEncounterState() != DORMANT && getEncounterState() != RECOVERING) return true;
        state(AWAKENING);
        restoreHealth(1);
        setCustomNameTag("(旧日虚影)缄王");
        initialGuardTarget = 6 + rand.nextInt(3);
        summonGuards(initialGuardTarget, false, true);
        initialGuardsSummoned = true;
        sound("chant");
        return true;
    }

    private void updateEncounter() {
        if (worldObj.isRemote || !isEntityAlive()) return;
        if (posY != anchorY || horizontalSq(this, anchorX, anchorZ) > STRIDE_LIMIT * STRIDE_LIMIT + .0001)
            setPosition(anchorX, anchorY, anchorZ);
        if (getEncounterId().isEmpty()) return;
        for (int i = 1; i < cooldowns.length; i++) if (cooldowns[i] > 0) cooldowns[i]--;
        List<EntityPlayer> ps = players();
        ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(worldObj);
        if (data.kingDead(getEncounterId())) {
            if (getEncounterState() != DEFEATED) setDead();
            return;
        }
        long now = worldObj.getTotalWorldTime();
        if (lastPlayerPresence < 0 || now < lastPlayerPresence) lastPlayerPresence = now;
        long absence = Math.max(0, now - lastPlayerPresence);
        if (getEncounterState() != DORMANT && getEncounterState() != RECOVERING && absence >= 1200) {
            resetEncounter();
            lastPlayerPresence = now;
            absentTicks = 0;
            return;
        }
        if (!ps.isEmpty()) {
            lastPlayerPresence = now;
            absentTicks = 0;
        } else absentTicks = (int) Math.min(Integer.MAX_VALUE, absence);
        if (getEncounterState() == DORMANT) {
            for (EntityPlayer p : ps) if (getDistanceSqToEntity(p) <= 24 * 24 && data.kingReady(getEncounterId())) {
                awakenForMission();
                break;
            }
            return;
        }
        if (getEncounterState() == AWAKENING) {
            phase(getVisualPhaseTicks() + 1);
            restoreHealth(1 + (MAX_HEALTH - 1) * Math.min(AWAKENING_TICKS, getVisualPhaseTicks()) / AWAKENING_TICKS);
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
        absentTicks = 0;
        if (getEncounterState() == RECOVERING) {
            state(AWAKENING);
            restoreHealth(1);
            initialGuardTarget = 6 + rand.nextInt(3);
            summonGuards(initialGuardTarget, false, true);
            initialGuardsSummoned = true;
            sound("chant");
            return;
        }
        if (!initialGuardsSummoned && getCombatPhase() == 1) {
            initialGuardTarget = 6 + rand.nextInt(3);
            summonGuards(initialGuardTarget, false, true);
            initialGuardsSummoned = true;
            state(AWAKENING);
            restoreHealth(1);
            sound("chant");
            return;
        }
        engaged = true;
        trackRear(ps);
        phase(getVisualPhaseTicks() + 1);
        combatTicks++;
        if (lockTicks > 0) {
            lock(lockTicks - 1);
            return;
        }
        if (exposed > 0 && --exposed == 0) dataWatcher.updateObject(16, 0);
        advanceMeteor(ps);
        if (lockTicks > 0 || !isEntityAlive()) return;
        if (getGuardCount() > 0) {
            if (++guardWaveTicks >= SHIELD_LIMIT) expose();
            else return;
        }
        if (getCombatPhase() == 4 && ++guardWaveTicks >= 600) {
            summonGuards(Math.min(4, GUARD_LIMIT - pendingGuards.size()), true, false);
            guardWaveTicks = 0;
        }
        if (getSkillId() != SKILL_NONE) {
            advanceSkill(ps);
            return;
        }
        if (exposed > 0 || meteorTicks >= 0) return;
        if (cooldowns[SKILL_SHOCK] == 0 && (nextSkill > 20 || rotation > 0 && nextSkill > 16)) {
            for (EntityPlayer p : ps) {
                if (horizontalBodyDistanceSq(p) > 9 || Math.abs(p.posY - posY) > 5 || !canEntityBeSeen(p)) continue;
                beginSkill(SKILL_SHOCK, p);
                return;
            }
        }
        if (getCombatPhase() >= 3 && nextSkill <= 16 && nextSkill > 0) approach(ps);
        if (--nextSkill <= 0) nextSkill = chooseSkill(ps) ? attackInterval() : 10;
    }

    private int attackInterval() {
        int ticks = 68 - 10 * getCombatPhase();
        return isEnraged() ? Math.max(18, ticks / 2) : ticks;
    }

    /** Court lift begins at radius eight. Keep even the corners of the six-wide body on the flat deck. */
    private void approach(List<EntityPlayer> players) {
        EntityPlayer target = visibleTarget(players);
        if (target == null) return;
        double dx = target.posX - posX, dz = target.posZ - posZ;
        double distance = Math.hypot(dx, dz);
        if (distance < .001) return;
        double speed = (getCombatPhase() == 4 ? .29 : .22) / distance;
        // Alternate pursuit with a lateral pass. A distant stationary opponent cannot pin every cast to one edge.
        if (distance < 9 || (rotation & 1) != 0) {
            double side = (attackSerial & 1) == 0 ? 1 : -1;
            double x = -dz * side;
            dz = dx * side;
            dx = x;
        }
        double x = posX + dx * speed - anchorX, z = posZ + dz * speed - anchorZ;
        double scale = Math.max(1, Math.hypot(x, z) / STRIDE_LIMIT);
        x = anchorX + x / scale;
        z = anchorZ + z / scale;
        if (horizontalSq(this, x, z) < .0001) return;
        AxisAlignedBB swept = boundingBox.addCoord(x - posX, 0, z - posZ);
        for (EntityPlayer p : players) if (p.boundingBox.intersectsWith(swept)) return;
        // Include the one-block border queried by vanilla's swept collision scan.
        int minX = (int) Math.floor(swept.minX) - 1, maxX = (int) Math.floor(swept.maxX) + 1;
        int minZ = (int) Math.floor(swept.minZ) - 1, maxZ = (int) Math.floor(swept.maxZ) + 1;
        for (int a = minX >> 4; a <= maxX >> 4; a++)
            for (int b = minZ >> 4; b <= maxZ >> 4; b++) if (!worldObj.getChunkProvider()
                .chunkExists(a, b)) return;
        if (!worldObj.getCollidingBoundingBoxes(this, swept)
            .isEmpty() || !worldObj.checkNoEntityCollision(swept, this) || worldObj.isAnyLiquid(swept)) return;
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++)
            if (Math.abs(CombatGeometry.groundY(worldObj, x + a * 2.95, anchorY + .01, z + b * 2.95) - anchorY) > .001)
                return;
        setPosition(x, anchorY, z);
    }

    /** Horizontal separation between collision bodies, not the six-wide king's inaccessible center. */
    public double horizontalBodyDistanceSq(Entity entity) {
        double dx = Math
            .max(0, Math.max(boundingBox.minX - entity.boundingBox.maxX, entity.boundingBox.minX - boundingBox.maxX));
        double dz = Math
            .max(0, Math.max(boundingBox.minZ - entity.boundingBox.maxZ, entity.boundingBox.minZ - boundingBox.maxZ));
        return dx * dx + dz * dz;
    }

    private double horizontalSq(Entity p, double x, double z) {
        double dx = p.posX - x, dz = p.posZ - z;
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
                if (cy < 0) continue;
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

    private void resetEncounter() {
        for (EntityResidualOathguard g : summons()) g.setDead();
        pendingGuards.clear();
        participants.clear();
        engaged = false;
        exposed = 0;
        dataWatcher.updateObject(16, 0);
        cancelAttacks();
        setPosition(anchorX, anchorY, anchorZ);
        rotation = 0;
        restoreHealth(MAX_HEALTH);
        dataWatcher.updateObject(27, 1);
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
        if (meteorVisible) sendMeteor(2, 0);
        meteorVisible = false;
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
        heading = Math.atan2(echoZ - posZ, echoX - posX);
        pullDirection = id == SKILL_SWEEP ? 1 + rand.nextInt(5) : 0;
        lock(lockTicks);
        announceSkill(id);
        skill(id, 0);
        beat = 0;
        landed = false;
        attackSerial = (attackSerial + 1) % 1000000;
        cooldowns[id] = COOLDOWN[id];
        sound(
            id == SKILL_SEAL ? "seal"
                : id == SKILL_ORBIT ? "orbit"
                    : id == SKILL_SHOCK ? "domain"
                        : id == SKILL_PULSE ? "silence" : id == SKILL_ECHO ? "crush" : "pull");
        warn(impactTick());
    }

    private int impactTick() {
        switch (getSkillId()) {
            case SKILL_SEAL:
                return beat == 0 ? SEAL_FIRST : SEAL_SECOND;
            case SKILL_ORBIT:
                return ORBIT_FIRST + ORBIT_STEP * beat;
            case SKILL_PULSE:
                return 36 + beat * RETURN_DELAY;
            case SKILL_SHOCK:
                return 24 + beat * RETURN_DELAY;
            default:
                return GRAVITY_WINDUP_TICKS + beat * RETURN_DELAY;
        }
    }

    /** A warning owns its geometry until impact. Never sample a moving victim again for either cut. */
    private void warn(int duration) {
        boolean second = beat != 0;
        satellite = null;
        switch (getSkillId()) {
            case SKILL_SEAL:
                double angle = heading + (second ? -1 : 1) * Math.PI / 4;
                double x = Math.cos(angle) * 14, z = Math.sin(angle) * 14;
                primary = new CombatGeometry(
                    CombatGeometry.LINE,
                    echoX - x,
                    echoY,
                    echoZ - z,
                    echoX + x,
                    echoZ + z,
                    1.85,
                    0);
                break;
            case SKILL_ORBIT:
                // Two annuli trade places. The additional point travels one quadrant per beat on a fixed track.
                boolean outer = (beat & 1) == 0;
                primary = field(outer ? 16 : 9, outer ? 20 : 13);
                double a = heading + beat * Math.PI / 2 * (getCombatPhase() == 4 ? -1 : 1);
                double radius = Math.min(26, Math.max(5.5, Math.hypot(echoX - posX, echoZ - posZ)));
                double px = posX + Math.cos(a) * radius, pz = posZ + Math.sin(a) * radius;
                satellite = new CombatGeometry(
                    CombatGeometry.POINT,
                    px,
                    CombatGeometry.groundY(worldObj, px, echoY, pz),
                    pz,
                    0,
                    0,
                    2.75,
                    0);
                break;
            case SKILL_PULSE:
                primary = second ? field(0, 8) : field(8, 21);
                break;
            case SKILL_SHOCK:
                primary = second ? field(7, 14) : field(0, 3);
                break;
            default:
                primary = new CombatGeometry(
                    second ? CombatGeometry.RING : CombatGeometry.POINT,
                    echoX,
                    echoY,
                    echoZ,
                    0,
                    0,
                    second ? 8 : 3,
                    second ? 3 : 0);
        }
        effects(0, duration);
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

    private void effects(int stage, int duration) {
        int id = getSkillId(), sequence = attackSerial * 32 + beat * 2;
        int direction = id == SKILL_SWEEP ? pullDirection : 0;
        CombatEffects.send(this, sequence, stage, duration, 2, primary, id, direction);
        if (satellite != null) CombatEffects.send(this, sequence + 1, stage, duration, 2, satellite, id, direction);
    }

    @Override
    public void setDead() {
        if (worldObj != null && !worldObj.isRemote && (primary != null || meteorVisible)) cancelAttacks();
        super.setDead();
    }

    private void cancelAttacks() {
        if (primary != null) {
            // Only the preceding impact can still be fading while the current warning is active.
            effects(2, 0);
            if (beat > 0) {
                beat--;
                effects(2, 0);
            }
        }
        primary = satellite = null;
        beat = pullDirection = 0;
        lock(lockTicks);
        skill(SKILL_NONE, 0);
        cancelMeteor();
    }

    private boolean damage(EntityPlayer p, DamageSource type, float amount) {
        if (!isEntityAlive() || !valid(p)) return false;
        p.hurtResistantTime = 0;
        int phase = getCombatPhase();
        if (!BossCombatEffects.hit(this, p, type, amount) || !isEntityAlive()
            || phase != getCombatPhase()
            || isEntityInvulnerable()) return false;
        participants.add(p.getUniqueID());
        return true;
    }

    private void crush(EntityPlayer p) {
        double ground = surface(p.posX, p.posY, p.posZ);
        if (ground < 0) return;
        double height = Math.min(8, Math.max(0, p.posY - ground));
        if (!damage(p, DamageSource.magic, 6) || !valid(p)) return;
        if (height > .1 && !damage(p, DamageSource.causeMobDamage(this), (float) Math.min(10, height * 2))) return;
        p.moveEntity(0, -height, 0);
        p.motionY = -.8;
        p.velocityChanged = true;
    }

    private void traction(EntityPlayer p) {
        if (!damage(p, DamageSource.magic, 5) || !valid(p)) return;
        double dx = pullDirection == 2 ? -10 : pullDirection == 3 ? 10 : 0;
        double dy = pullDirection == 1 ? 10 : 0;
        double dz = pullDirection == 4 ? -10 : pullDirection == 5 ? 10 : 0;
        double x = p.posX, y = p.posY, z = p.posZ;
        // moveEntity performs vanilla swept AABB clipping: no teleport through a wall.
        p.moveEntity(dx, dy, dz);
        p.velocityChanged = true;
        if (Math.abs(p.posX - x - dx) > .01 || Math.abs(p.posY - y - dy) > .01 || Math.abs(p.posZ - z - dz) > .01)
            damage(p, DamageSource.causeMobDamage(this), 10);
    }

    private void advanceSkill(List<EntityPlayer> ps) {
        int id = getSkillId(), t = getSkillTicks() + 1;
        skill(id, t);
        if (t == impactTick()) {
            effects(1, 12);
            sound("impact");
            for (EntityPlayer p : ps) {
                if (!valid(p) || !canEntityBeSeen(p)) continue;
                boolean point = satellite != null && satellite.contains(p.posX, p.posY, p.posZ);
                boolean inside = id == SKILL_SHOCK && beat == 0
                    ? horizontalBodyDistanceSq(p) <= 9 && Math.abs(p.posY - posY) <= 5
                    : primary.contains(p.posX, p.posY, p.posZ);
                if (!point && !inside) continue;
                // One hit even when a moving crown point overlaps the current ring.
                landed = true;
                strike(p, id, point);
                if (getSkillId() != id || !isEntityAlive()) return; // reflected damage may have changed the phase
            }
            int last = id == SKILL_ORBIT ? 3 : id == SKILL_SEAL || getCombatPhase() == 4 ? 1 : 0;
            if (beat < last) {
                beat++;
                if (id == SKILL_SWEEP) {
                    pullDirection = pullDirection == 1 ? 2 : (pullDirection ^ 1);
                    lock(lockTicks);
                }
                warn(impactTick() - t);
                sound("warning");
                return;
            }
        }
        // Keep the authored follow-through even in phases without the second, delayed strike.
        int end = id == SKILL_SEAL ? SEAL_END
            : id == SKILL_ORBIT ? ORBIT_END : impactTick() + (beat == 0 ? RETURN_DELAY : 0);
        if (t >= end) finishSkill();
    }

    private void finishSkill() {
        skill(SKILL_NONE, 0);
        if (pullDirection != 0) {
            pullDirection = 0;
            lock(lockTicks);
        }
        if (!landed) expose();
    }

    private void strike(EntityPlayer p, int id, boolean point) {
        switch (id) {
            case SKILL_ECHO:
                crush(p);
                break;
            case SKILL_SWEEP:
                traction(p);
                break;
            case SKILL_PULSE:
                if (damage(p, DamageSource.magic, 5)) {
                    p.addPotionEffect(new PotionEffect(Potion.weakness.id, 100, 1));
                    p.addPotionEffect(new PotionEffect(Potion.moveSlowdown.id, 55, 0));
                }
                break;
            case SKILL_SHOCK:
                if (damage(p, DamageSource.magic, 6)) push(p, p.posX - posX, p.posZ - posZ, 1.15);
                break;
            case SKILL_SEAL:
                if (damage(p, DamageSource.causeMobDamage(this), beat == 0 ? 6 : 8))
                    push(p, primary.tx - primary.x, primary.tz - primary.z, .75);
                break;
            case SKILL_ORBIT:
                if (damage(p, DamageSource.magic, point ? 8 : 6))
                    push(p, p.posX - posX, p.posZ - posZ, point ? .75 : (beat & 1) == 0 ? .5 : -.5);
                break;
        }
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
        meteorVisible = true;
        meteorTarget = p.getUniqueID();
        meteorX = p.posX;
        meteorZ = p.posZ;
        meteorY = surface(p.posX, p.posY, p.posZ);
        if (meteorY < 0) meteorY = p.posY;
        cooldowns[SKILL_CROWN] = COOLDOWN[SKILL_CROWN];
        sound("meteor");
        dataWatcher.updateObject(30, 0);
        sendMeteor(0, METEOR_IMPACT_TICKS);
    }

    private void sendMeteor(int stage, int duration) {
        CombatEffects.send(
            this,
            1900000000 + meteorSerial * 32,
            stage,
            duration,
            2,
            new CombatGeometry(CombatGeometry.POINT, meteorX, meteorY, meteorZ, 0, 0, 5, 0),
            SKILL_CROWN,
            0);
    }

    private void advanceMeteor(List<EntityPlayer> ps) {
        if (meteorTicks < 0) return;
        meteorTicks++;
        dataWatcher.updateObject(30, meteorTicks);
        if (meteorTicks <= METEOR_TRACKING_TICKS) for (EntityPlayer p : ps) if (p.getUniqueID()
            .equals(meteorTarget)) {
                meteorX = p.posX;
                meteorZ = p.posZ;
                double ground = surface(p.posX, p.posY, p.posZ);
                if (ground >= 0) meteorY = ground;
                if (meteorTicks % 5 == 0 || meteorTicks == METEOR_TRACKING_TICKS)
                    sendMeteor(0, METEOR_IMPACT_TICKS - meteorTicks);
            }
        // Keep the visual warning/descent on the same shortened server timeline.
        if (meteorTicks >= METEOR_IMPACT_TICKS) {
            sendMeteor(1, 20);
            sound("impact");
            DamageSource explosion = new DamageSource("explosion").setExplosion();
            boolean struck = false;
            for (EntityPlayer p : ps) if (valid(p) && horizontalSq(p, meteorX, meteorZ) <= 25
                && Math.abs(p.posY - meteorY) <= 5
                && canEntityBeSeen(p)) {
                    struck = true;
                    damage(p, DamageSource.magic, 10);
                    if (meteorTicks < 0) return;
                    damage(p, explosion, 14);
                    if (meteorTicks < 0) return;
                }
            if (!struck) expose();
            meteorTicks = -1;
            meteorTarget = null;
            dataWatcher.updateObject(30, -1);
        }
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
            ForgottenLakeEncounterData.get(worldObj)
                .kingDied(getEncounterId());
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
        n.setInteger("royalRotation", rotation);
        n.setInteger("skillAnnouncements", dataWatcher.getWatchableObjectInt(17));
        n.setInteger("skillAnnouncementSerial", getSkillAnnouncementSerial());
        n.setInteger("healthSchema", 5);
        n.setInteger("combat", combatTicks);
        n.setInteger("attackSerial", attackSerial);
        n.setInteger("nextSkill", nextSkill);
        n.setInteger("kingPhase", getCombatPhase());
        n.setInteger("lockTicks", lockTicks);
        n.setInteger("absentTicks", absentTicks);
        n.setLong("lastPlayerPresence", lastPlayerPresence);
        n.setInteger("guardWaveTicks", guardWaveTicks);
        n.setBoolean("enraged", isEnraged());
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
        } finally {
            restoringHealth = previous;
        }
        dataWatcher.updateObject(15, n.getInteger("royalAnnouncements") & 4095);
        dataWatcher.updateObject(17, n.getInteger("skillAnnouncements"));
        dataWatcher.updateObject(18, n.getInteger("skillAnnouncementSerial"));
        if (n.getInteger("healthSchema") < 5) {
            float old = getHealth();
            getEntityAttribute(SharedMonsterAttributes.maxHealth).setBaseValue(MAX_HEALTH);
            restoreHealth(BossVitality.migrateKing(old, n.getInteger("healthSchema")));
        }
        combatTicks = n.getInteger("combat");
        attackSerial = Math.max(0, n.getInteger("attackSerial")) % 1000000;
        // Warning packets do not survive a reload. Never resume an invisible strike.
        skill(SKILL_NONE, 0);
        nextSkill = Math.min(160, Math.max(35, n.getInteger("nextSkill")));
        dataWatcher.updateObject(27, n.hasKey("kingPhase") ? Math.max(1, Math.min(4, n.getInteger("kingPhase"))) : 1);
        dataWatcher.updateObject(28, n.getBoolean("enraged") ? 1 : 0);
        lock(Math.max(0, Math.min(BossVitality.SHIFT_TICKS, n.getInteger("lockTicks"))));
        absentTicks = Math.max(0, n.getInteger("absentTicks"));
        long now = worldObj.getTotalWorldTime();
        lastPlayerPresence = n.hasKey("lastPlayerPresence") && n.getLong("lastPlayerPresence") >= 0
            ? Math.min(now, n.getLong("lastPlayerPresence"))
            : Math.max(0, now - absentTicks);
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
    }
}
