// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityCreature;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;

import cpw.mods.fml.common.registry.IEntityAdditionalSpawnData;
import io.netty.buffer.ByteBuf;

public abstract class EntityEncounterBase extends EntityCreature
    implements com.miaokatze.gtsr.common.dimension.prosperity.entity.ProsperityDeathVisual, IEntityAdditionalSpawnData {

    protected double anchorX, anchorY, anchorZ;
    private int deathExperience;
    private boolean deathExperienceReleased;

    public EntityEncounterBase(World w) {
        super(w);
        func_110163_bv();
    }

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
            boolean hurt = name.endsWith(".hurt");
            // Vanilla replays damage/death on status 2/3. The server already sent one positional cue to all listeners.
            if (worldObj.isRemote && (hurt || name.endsWith(".death"))) return;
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
        }
        super.playSound(name, volume, pitch);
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
        return Math.max(deathTime, dataWatcher.getWatchableObjectInt(31));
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

    protected void syncDeathAnimation() {
        if (!worldObj.isRemote) dataWatcher.updateObject(31, deathTime);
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
        n.setString("encounter", getEncounterId());
        n.setInteger("platform", getPlatformId());
        n.setInteger("state", getEncounterState());
        n.setInteger("phase", getVisualPhaseTicks());
        n.setDouble("ax", anchorX);
        n.setDouble("ay", anchorY);
        n.setDouble("az", anchorZ);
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
