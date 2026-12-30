// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityCreature;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;

import cpw.mods.fml.common.registry.IEntityAdditionalSpawnData;
import io.netty.buffer.ByteBuf;

public abstract class EntityEncounterBase extends EntityCreature
    implements com.miaokatze.gtsr.common.dimension.prosperity.entity.ProsperityDeathVisual, IEntityAdditionalSpawnData {

    protected double anchorX, anchorY, anchorZ;
    Battlefield battlefield;
    private int battleRound;
    private int serverCastAge, clientDeathAge;
    private int clientStamp, clientAge;
    private long resetAt = -1;
    private boolean roundAttached, resumeRound;
    private int deathExperience;
    private boolean deathExperienceReleased;

    public EntityEncounterBase(World w) {
        super(w);
        func_110163_bv();
    }

    // Vanilla persists the watched name verbatim. Translate only our own generated tags on the viewing client.
    @Override
    public String getCustomNameTag() {
        String raw = super.getCustomNameTag();
        if (worldObj == null || !worldObj.isRemote || raw.isEmpty()) return raw;
        String code = defaultNameCode(raw);
        if (code == null) return raw;
        String name = StatCollector.translateToLocal("echo.name." + code);
        return raw.startsWith("(旧日虚影)")
            ? StatCollector
                .translateToLocalFormatted("echo.name.tagged", StatCollector.translateToLocal("echo.name.prefix"), name)
            : name;
    }

    protected String defaultNameCode(String raw) {
        return null;
    }

    /** A routine sideways shove between allies can wait for their normal tracker tick. Keep both impulses. */
    protected final void applyCrowdCollision(EntityEncounterBase other) {
        boolean mine = isAirBorne, theirs = other.isAirBorne;
        super.applyEntityCollision(other);
        // Entity.addVelocity marks both bodies urgent. Never consume an earlier jump, hit or external push.
        if (!worldObj.isRemote && canDeferPush() && other.canDeferPush()) {
            isAirBorne = mine;
            other.isAirBorne = theirs;
        }
    }

    private boolean canDeferPush() {
        return ridingEntity == null && riddenByEntity == null
            && !isJumping
            && hurtTime == 0
            && !velocityChanged
            && isEntityAlive();
    }

    public boolean hasBattlefield() {
        return battlefield != null;
    }

    protected final boolean battlefieldOccupied() {
        return battlefield != null && battlefield.occupied(worldObj, this);
    }

    public final double battlefieldX() {
        return battlefield == null ? anchorX : battlefield.x;
    }

    /** Standing feet on the main floor, independent of the flying body's current height. */
    public final double battlefieldY() {
        return battlefield == null ? anchorY : battlefield.y;
    }

    public final double battlefieldZ() {
        return battlefield == null ? anchorZ : battlefield.z;
    }

    public final double battlefieldRadius() {
        return battlefield == null ? 48 : battlefield.radius;
    }

    protected final void bindBattlefield(double x, double y, double z, int radius) {
        if (battlefield != null && battlefield.x == x
            && battlefield.y == y
            && battlefield.z == z
            && battlefield.radius == radius) return;
        battlefield = new Battlefield(x, y, z, radius);
        resumeRound |= roundAttached;
        roundAttached = false;
    }

    public final boolean battlefieldContains(double x, double feetY, double z) {
        return battlefield == null || battlefield.contains(x, feetY, z);
    }

    public boolean inBattlefield(EntityPlayer player) {
        return Battlefield.eligible(worldObj, player) && battlefieldContains(player.posX, player.posY, player.posZ);
    }

    private boolean acceptsTarget(Entity target) {
        return target == null || !BossCombatEffects.isBoss(this)
            || target instanceof EntityPlayer player && inBattlefield(player);
    }

    @Override
    public void setTarget(Entity target) {
        if (acceptsTarget(target)) super.setTarget(target);
    }

    @Override
    public void setAttackTarget(EntityLivingBase target) {
        if (acceptsTarget(target)) super.setAttackTarget(target);
    }

    @Override
    public void setRevengeTarget(EntityLivingBase target) {
        if (acceptsTarget(target)) super.setRevengeTarget(target);
    }

    public final int battleRound() {
        return battleRound;
    }

    /** A wounded boss from before battlefield tracking still needs its first end-of-tick occupancy check. */
    protected final void resumeLegacyRound(NBTTagCompound n) {
        if (!n.hasKey("battleActive") && getHealth() > 0 && getHealth() < getMaxHealth()) resumeRound = true;
    }

    /** A summoned body shares its owner's launch boundary and reset time. Null means its wave has expired. */
    public EntityEncounterBase battleOwner() {
        return this;
    }

    /** Delayed player shots use world time because one shot may touch several independent encounters. */
    public final boolean acceptsShot(EntityPlayer player, double x, double feetY, double z, long firedAt) {
        EntityEncounterBase boss = battleOwner();
        return boss != null && boss.inBattlefield(player)
            && boss.battlefieldContains(x, feetY, z)
            && (!boss.resumeRound || boss.prepareRound())
            && firedAt > boss.resetAt;
    }

    /** Open on first participation. A queued reset must win even if the returning player can strike immediately. */
    protected final boolean prepareRound() {
        if (battlefield == null || roundAttached || worldObj.isRemote) return true;
        if (!resumeRound && !battlefield.occupied(worldObj, this)) return false;
        resumeRound = false;
        roundAttached = BattleRounds.attach(this);
        return roundAttached;
    }

    final void abandonRound() {
        roundAttached = resumeRound = false;
        if (!isEntityAlive() || dead) return;
        extinguish();
        clearActivePotions();
        setAbsorptionAmount(0);
        attackingPlayer = null;
        recentlyHit = 0;
        resetBattle();
        resetAt = worldObj.getTotalWorldTime();
        battleRound = battleRound == Integer.MAX_VALUE ? 1 : battleRound + 1;
    }

    protected void resetBattle() {}

    @Override
    public void writeSpawnData(ByteBuf data) {
        data.writeLong(getUniqueID().getMostSignificantBits());
        data.writeLong(getUniqueID().getLeastSignificantBits());
    }

    @Override
    public void readSpawnData(ByteBuf data) {
        if (data.readableBytes() >= 16) entityUniqueID = new java.util.UUID(data.readLong(), data.readLong());
    }

    private int lastWound = -100, lastAction = -100;

    @Override
    public void playSound(String name, float volume, float pitch) {
        if (name != null && name.startsWith("gtsr:")) {
            boolean hurt = name.endsWith(".hurt"), death = name.endsWith(".death");
            // Vanilla replays damage/death on status 2/3. Only the server selects positional voices.
            if (worldObj.isRemote && (hurt || death)) return;
            if (hurt) {
                boolean boss = this instanceof EntitySilentKing
                    || this instanceof EntityOldEcho echo && echo.isMajorBoss();
                if (ticksExisted - lastWound < (boss ? 15 : 8)) return;
                lastWound = ticksExisted;
                volume *= boss ? .75F : .64F;
            }
            if (name.endsWith(".idle")) {
                if (ticksExisted - lastAction < 42 || this instanceof EntityOldEcho echo && echo.getSkillId() != 0
                    || this instanceof EntitySilentKing king && king.getSkillId() != 0) return;
                volume *= .58F;
            } else lastAction = ticksExisted;
            if (hurt || death) {
                float gain = damageSoundGain(death);
                if (gain == 0) return;
                volume *= gain;
            }
        }
        super.playSound(name, volume, pitch);
    }

    /** Already filtered for remote replays and this actor's wound cooldown. */
    protected float damageSoundGain(boolean death) {
        return 1;
    }

    private float damageFloor, projectileLoss;
    private int projectileTick, projectileId;
    private boolean trackingProjectile;

    /** One TConstruct impact can call attackEntityFrom twice (ordinary plus armour-piercing damage). */
    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        if (source == null || !(amount > 0)) return false;
        // One bonus for all five guns, including delayed nodes, fields and summoned ruin creatures.
        if (EncounterDamage.gun(source)) amount *= 2;
        float cap = EncounterDamage.cap(this, source);
        if (cap == Float.MAX_VALUE) return super.attackEntityFrom(source, Math.min(amount, 1.0E30F));
        Entity projectile = source.getSourceOfDamage();
        boolean split = cap == BossVitality.RANGED_CAP && projectile != null && projectile != source.getEntity();
        if (split) {
            if (!trackingProjectile || ticksExisted != projectileTick || projectileId != projectile.getEntityId()) {
                projectileTick = ticksExisted;
                projectileId = projectile.getEntityId();
                trackingProjectile = true;
                projectileLoss = 0;
            }
            cap -= projectileLoss;
            if (cap <= 0) return false;
        }
        float previous = damageFloor, before = getHealth();
        damageFloor = Math.max(previous, before - cap);
        try {
            return super.attackEntityFrom(source, Math.min(amount, cap));
        } finally {
            if (split) projectileLoss += Math.max(0, before - getHealth());
            damageFloor = previous;
        }
    }

    protected final float limitHealthLoss(float health) {
        return Math.max(health, damageFloor);
    }

    @Override
    public void setHealth(float health) {
        super.setHealth(limitHealthLoss(health));
    }

    protected void entityInit() {
        super.entityInit();
        dataWatcher.addObject(20, 0);
        dataWatcher.addObject(21, "");
        dataWatcher.addObject(22, 0);
        dataWatcher.addObject(23, -1);
        dataWatcher.addObject(24, 90F);
        dataWatcher.addObject(31, 0);
        dataWatcher.addObject(19, 0);
    }

    /** Watched corpse age, also available to renderers when local deathTime lags. */
    public int getDeathAnimationTicks() {
        if (!worldObj.isRemote) return deathTime;
        int stamp = dataWatcher.getWatchableObjectInt(31);
        if (stamp >= 0) return clientDeathAge = Math.max(deathTime, stamp);
        // Late trackers receive one timestamp, including the age already played before tracking began.
        clientDeathAge = Math.max(clientDeathAge, readClock(stamp, worldObj.getTotalWorldTime()));
        return Math.max(deathTime, clientDeathAge);
    }

    public int getDeathAnimationDuration() {
        return 100;
    }

    public int getDeathAnimationHoldTicks() {
        return 12;
    }

    public boolean isGoldenDeath() {
        return false;
    }

    public float getDeathAlpha(float partial) {
        if (getHealth() > 0) return 1;
        float age = getDeathAnimationTicks() + partial - getDeathAnimationHoldTicks();
        return Math
            .max(0, Math.min(1, 1 - age / Math.max(1, getDeathAnimationDuration() - getDeathAnimationHoldTicks())));
    }

    @Override
    public void onDeath(net.minecraft.util.DamageSource source) {
        int pending = !worldObj.isRemote && recentlyHit > 0 ? getExperiencePoints(attackingPlayer) : 0;
        super.onDeath(source);
        if (!worldObj.isRemote && dead && !deathExperienceReleased) deathExperience = pending;
    }

    @Override
    protected void onDeathUpdate() {
        deathTime++;
        syncDeathAnimation();
        finishDeathAnimation();
    }

    protected void finishDeathAnimation() {
        if (deathTime < getDeathAnimationDuration()) return;
        if (!worldObj.isRemote && !deathExperienceReleased) {
            deathExperienceReleased = true;
            if (worldObj.getGameRules()
                .getGameRuleBooleanValue("doMobLoot")) {
                int xp = deathExperience;
                deathExperience = 0;
                while (xp > 0) {
                    int split = net.minecraft.entity.item.EntityXPOrb.getXPSplit(xp);
                    xp -= split;
                    worldObj.spawnEntityInWorld(
                        new net.minecraft.entity.item.EntityXPOrb(worldObj, posX, posY, posZ, split));
                }
            }
        }
        setDead();
    }

    /** A wave of dying minions shares the world clock. Re-anchor on load, a discontinuity or each full second. */
    static int corpseStamp(int previous, long now, int age) {
        if (age <= 0 || age > 4095) return age;
        if (previous < 0 && age - (previous & 4095) < 20 && readClock(previous, now) == age) return previous;
        return encodeClock(now, age);
    }

    protected void syncDeathAnimation() {
        if (!worldObj.isRemote) {
            int stamp = dataWatcher.getWatchableObjectInt(31);
            int next = corpseStamp(stamp, worldObj.getTotalWorldTime(), deathTime);
            if (next != stamp) dataWatcher.updateObject(31, next);
        }
        motionX = motionY = motionZ = 0;
        getNavigator().clearPathEntity();
    }

    public int getSpawnerTier() {
        return dataWatcher.getWatchableObjectInt(19);
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (!worldObj.isRemote) {
            dataWatcher.updateObject(19, Math.max(0, Math.min(3, getEntityData().getInteger("gtsr.spawnerTier"))));
            if (getHealth() <= 0) syncDeathAnimation();
        }
    }

    public int getEncounterState() {
        return dataWatcher.getWatchableObjectInt(20);
    }

    public String getEncounterId() {
        return dataWatcher.getWatchableObjectString(21);
    }

    public int getVisualPhaseTicks() {
        return dataWatcher.getWatchableObjectInt(22);
    }

    /** Reuse the existing watcher. Only a discontinuity or a one-second checkpoint changes its bytes. */
    protected final void castClock(int watcher, int age, boolean playing) {
        if (!playing || age < 0 || age > 4095) {
            dataWatcher.updateObject(watcher, age);
        } else if (age == 0 || age != serverCastAge + 1 || age % 20 == 0) {
            dataWatcher.updateObject(watcher, encodeClock(worldObj.getTotalWorldTime(), age));
        }
        serverCastAge = age;
    }

    protected final int castAge(int watcher) {
        int stamp = dataWatcher.getWatchableObjectInt(watcher);
        if (!worldObj.isRemote) return stamp < 0 ? serverCastAge : stamp;
        clientAge = advanceClock(clientStamp, clientAge, stamp, worldObj.getTotalWorldTime());
        clientStamp = stamp;
        return clientAge;
    }

    /** A delayed world-time packet can roll the local clock back. Only a new server cue may rewind an action. */
    static int advanceClock(int previous, int age, int stamp, long now) {
        if (stamp >= 0) return stamp;
        int next = readClock(stamp, now);
        return stamp == previous ? Math.max(age, next) : next;
    }

    static int encodeClock(long tick, int age) {
        return Integer.MIN_VALUE | ((int) tick << 12) | age;
    }

    static int readClock(int stamp, long now) {
        int elapsed = (int) (now - (stamp >>> 12)) & 0x7ffff;
        // A joining client may still be awaiting the first world clock. Never advance beyond the next checkpoint.
        return (stamp & 4095) + (elapsed > 0x3ffff ? 0 : Math.min(20, elapsed));
    }

    public int getPlatformId() {
        return dataWatcher.getWatchableObjectInt(23);
    }

    public float getHomeYaw() {
        return dataWatcher.getWatchableObjectFloat(24);
    }

    public void setHomeYaw(float yaw) {
        dataWatcher.updateObject(24, yaw);
        faceHome();
    }

    protected void faceHome() {
        rotationYaw = rotationYawHead = renderYawOffset = getHomeYaw();
    }

    protected void state(int s) {
        dataWatcher.updateObject(20, s);
        dataWatcher.updateObject(22, 0);
    }

    protected void phase(int t) {
        dataWatcher.updateObject(22, t);
    }

    public void initialize(String id, int platform, double x, double y, double z) {
        bind(id, platform, x, y, z);
        setPosition(x, y, z);
    }

    private void bind(String id, int platform, double x, double y, double z) {
        dataWatcher.updateObject(21, id);
        dataWatcher.updateObject(23, platform);
        anchorX = x;
        anchorY = y;
        anchorZ = z;
    }

    protected boolean canDespawn() {
        return false;
    }

    public void writeEntityToNBT(NBTTagCompound n) {
        super.writeEntityToNBT(n);
        if (worldObj != null && worldObj.isRemote) n.setString("CustomName", super.getCustomNameTag());
        n.setString("encounter", getEncounterId());
        n.setInteger("platform", getPlatformId());
        n.setInteger("state", getEncounterState());
        n.setInteger("phase", getVisualPhaseTicks());
        n.setDouble("ax", anchorX);
        n.setDouble("ay", anchorY);
        n.setDouble("az", anchorZ);
        if (battlefield != null) {
            n.setTag("battlefield", battlefield.save());
            n.setInteger("battleRound", battleRound);
            n.setLong("battleResetAt", resetAt);
            n.setBoolean("battleActive", roundAttached || resumeRound);
        }
        n.setFloat("homeYaw", getHomeYaw());
        n.setInteger("corpseTicks", deathTime);
        n.setInteger("encounterDeathXP", deathExperience);
        n.setBoolean("encounterDeathXPReleased", deathExperienceReleased);
    }

    public void readEntityFromNBT(NBTTagCompound n) {
        super.readEntityFromNBT(n);
        bind(
            n.getString("encounter"),
            n.getInteger("platform"),
            n.getDouble("ax"),
            n.getDouble("ay"),
            n.getDouble("az"));
        battlefield = n.hasKey("battlefield", 10) ? Battlefield.read(n.getCompoundTag("battlefield")) : null;
        battleRound = Math.max(0, n.getInteger("battleRound"));
        resetAt = n.hasKey("battleResetAt") ? Math.min(n.getLong("battleResetAt"), worldObj.getTotalWorldTime()) : -1;
        roundAttached = false;
        resumeRound = n.getBoolean("battleActive");
        // Entity.readFromNBT already restored the real position in the owning chunk.
        // Only partial encounter snapshots without native coordinates need the spawn fallback.
        if (!n.hasKey("Pos", 9)) setPosition(anchorX, anchorY, anchorZ);
        state(n.getInteger("state"));
        phase(n.getInteger("phase"));
        setHomeYaw(n.hasKey("homeYaw") ? n.getFloat("homeYaw") : 90F);
        deathTime = n.getInteger("corpseTicks");
        deathExperience = Math.max(0, Math.min(1000, n.getInteger("encounterDeathXP")));
        deathExperienceReleased = n.getBoolean("encounterDeathXPReleased");
    }
}
