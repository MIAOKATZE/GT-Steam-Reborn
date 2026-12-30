// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.Objects;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoCombatProjectile;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;

public class EntityResidualOathguard extends EntityEncounterBase {

    private static final int BASE_HEALTH = 300;
    private int ordinal;
    private UUID kingOwner;
    private EntitySilentKing king;
    private boolean kingDormant, kingElite;
    public static final int WINDUP = 14, RECOVERED = 26;
    private int swingCooldown, returnTicks, pathFailures, swingSerial;
    private CombatGeometry swing;
    private boolean deathRecorded;

    public EntityResidualOathguard(World w) {
        super(w);
        setSize(1.2F, 2.5F);
        setCustomNameTag("(旧日虚影)残誓兵");
    }

    @Override
    protected String defaultNameCode(String raw) {
        return "(旧日虚影)残誓兵".equals(raw) ? "dr-09" : null;
    }

    @Override
    protected void entityInit() {
        super.entityInit();
        dataWatcher.addObject(25, 0);
        dataWatcher.addObject(26, 0);
    }

    protected void applyEntityAttributes() {
        super.applyEntityAttributes();
        getEntityAttribute(SharedMonsterAttributes.maxHealth).setBaseValue(BASE_HEALTH);
        getEntityAttribute(SharedMonsterAttributes.movementSpeed).setBaseValue(.23);
        getEntityAttribute(SharedMonsterAttributes.knockbackResistance).setBaseValue(1);
    }

    protected boolean isAIEnabled() {
        return true;
    }

    @Override
    public int getTalkInterval() {
        return kingOwner == null ? 180 : 360;
    }

    @Override
    protected String getLivingSound() {
        return isKingSummonDormant() ? null : "gtsr:oathguard.idle";
    }

    protected String getHurtSound() {
        return "gtsr:oathguard.hurt";
    }

    protected String getDeathSound() {
        return "gtsr:oathguard.death";
    }

    @Override
    protected float damageSoundGain(boolean death) {
        if (kingOwner == null) return 1;
        // Long tails overlap even when adjacent soldiers fall on different ticks.
        float gain = death ? .60F : .75F;
        if (king == null || king.isDead || king.worldObj != worldObj) return gain;
        return gain * king.court.voices.gain(worldObj.getTotalWorldTime(), death);
    }

    /** One audible marcher per eight seats on both sides. Keep native platform guards and block hooks intact. */
    @Override
    protected void func_145780_a(int x, int y, int z, Block block) {
        int seat = royalSeat();
        if (seat < 0 || (seat & 7) == 0 && !isKingSummonDormant()) super.func_145780_a(x, y, z, block);
    }

    public int getDeathAnimationDuration() {
        return 260;
    }

    public int getDeathAnimationHoldTicks() {
        return 100;
    }

    public boolean isGoldenDeath() {
        return true;
    }

    public boolean isKingSummon(UUID king) {
        return kingOwner != null && kingOwner.equals(king);
    }

    public boolean isKingSummonDormant() {
        return dataWatcher.getWatchableObjectInt(25) < 0;
    }

    /** Negative = kneeling, positive = awake, zero = unrelated platform guard. */
    public int royalSeat() {
        return Math.abs(dataWatcher.getWatchableObjectInt(25)) - 1;
    }

    @Override
    public int getVisualPhaseTicks() {
        return castAge(22);
    }

    public int saluteAge() {
        return (int) worldObj.getTotalWorldTime() - dataWatcher.getWatchableObjectInt(26);
    }

    void takeSeat(EntitySilentKing owner, int slot) {
        kingOwner = owner.getUniqueID();
        king = owner;
        ordinal = slot;
        kingDormant = true;
        dataWatcher.updateObject(25, -(slot + 1));
    }

    @Override
    public void setLocationAndAngles(double x, double y, double z, float yaw, float pitch) {
        if (kingOwner != null && !worldObj.isRemote
            && worldObj.getEntityByID(getEntityId()) == this
            && (king == null || !king.battlefieldContains(x, y, z))) return;
        super.setLocationAndAngles(x, y, z, yaw, pitch);
    }

    boolean onDeck() {
        return !isDead && king != null && king.battlefieldContains(posX, posY, posZ);
    }

    /** A transferred body may no longer tick, even while its owner still sees its entity ID. */
    void recall(EntitySilentKing owner) {
        king = owner;
        if (onDeck()
            || !EchoCombatProjectile.loaded(worldObj, anchorX - .61, anchorZ - .61, anchorX + .61, anchorZ + .61))
            return;
        cancelSwing();
        setPositionAndUpdate(anchorX, anchorY, anchorZ);
        motionX = motionY = motionZ = 0;
        fallDistance = 0;
        getNavigator().clearPathEntity();
    }

    void restoreSeatHealth(float health) {
        if (Float.isFinite(health) && health > 0) super.setHealth(Math.min(health, getMaxHealth()));
    }

    @Override
    public void setHealth(float health) {
        if (kingDormant && health < getHealth()) return;
        super.setHealth(health);
    }

    @Override
    public boolean canBeCollidedWith() {
        return !isKingSummonDormant() && super.canBeCollidedWith();
    }

    @Override
    public boolean canBePushed() {
        return !isKingSummonDormant() && super.canBePushed();
    }

    @Override
    public void applyEntityCollision(net.minecraft.entity.Entity other) {
        if (isKingSummonDormant()) return;
        if (kingOwner != null && onGround
            && swing == null
            && other instanceof EntityResidualOathguard guard
            && guard.onGround
            && guard.swing == null
            && fellow(guard)) applyCrowdCollision(guard);
        else super.applyEntityCollision(other);
    }

    public void configureKingSummon(UUID owner, boolean dormant, boolean elite) {
        kingOwner = owner;
        king = null;
        kingDormant = dormant;
        dataWatcher.updateObject(25, dormant ? -1 : 1);
        kingElite = elite;
        applyKingBuffs();
    }

    private void applyKingBuffs() {
        addPotionEffect(new PotionEffect(Potion.regeneration.id, Integer.MAX_VALUE, kingElite ? 1 : 0));
        addPotionEffect(new PotionEffect(Potion.resistance.id, Integer.MAX_VALUE, kingElite ? 2 : 1));
        addPotionEffect(new PotionEffect(Potion.field_76434_w.id, Integer.MAX_VALUE, kingElite ? 2 : 1));
        addPotionEffect(new PotionEffect(Potion.damageBoost.id, Integer.MAX_VALUE, kingElite ? 2 : 1));
        if (kingElite) addPotionEffect(new PotionEffect(Potion.moveSpeed.id, Integer.MAX_VALUE, 0));
        setHealth(getMaxHealth());
    }

    public void activateKingSummon(EntityPlayer player) {
        if (kingDormant) {
            dataWatcher.updateObject(25, ordinal + 1);
            dataWatcher.updateObject(26, (int) worldObj.getTotalWorldTime() + RoyalTechniques.salute(ordinal));
        }
        kingDormant = false;
        if (player != null) anger(player);
    }

    public boolean isEntityInvulnerable() {
        return isKingSummonDormant() || super.isEntityInvulnerable();
    }

    public void setOrdinal(int n) {
        ordinal = n;
        registerAnchor();
    }

    private void registerAnchor() {
        if (worldObj.isRemote || kingOwner != null || getEncounterId().isEmpty()) return;
        ForgottenLakeEncounterData d = ForgottenLakeEncounterData.get(worldObj);
        d.registerGuardAnchor(
            getEncounterId(),
            d.guardIndex(getEncounterId(), getPlatformId(), ordinal),
            anchorX,
            anchorY,
            anchorZ);
    }

    @Override
    public EntityEncounterBase battleOwner() {
        if (kingOwner == null) return this;
        EntitySilentKing owner = king();
        return owner != null && owner.isEntityAlive() && owner.court.accepts(this) ? owner : null;
    }

    private boolean validPlayer(EntityPlayer p) {
        if (kingOwner != null && king == null) return false; // The staggered owner lookup already ran.
        EntityEncounterBase owner = battleOwner();
        return owner != null && owner.inBattlefield(p);
    }

    private void anger(EntityPlayer p) {
        setAttackTarget(p);
        if (getEncounterState() != 1) {
            state(1);
            phase(RECOVERED);
        }
        returnTicks = pathFailures = 0;
    }

    public boolean attackEntityFrom(DamageSource s, float a) {
        if (s == null || isKingSummonDormant()
            || kingOwner != null
                && (battleOwner() == null || s.getEntity() instanceof EntityPlayer p && !validPlayer(p)))
            return false;
        // A braced sweep faces the announced direction. Thrusts and recovery leave the shield open.
        if (swing != null && swing.shape == CombatGeometry.CONE
            && getVisualPhaseTicks() < WINDUP
            && s.getEntity() != null
            && EncounterDamage.ranged(s)
            && !EncounterDamage.explosion(s)
            && swing.faces(s.getEntity().posX, s.getEntity().posZ)) a *= .6F;
        boolean accepted = super.attackEntityFrom(s, a);
        if (accepted && !worldObj.isRemote && s.getEntity() instanceof EntityPlayer) {
            EntityPlayer p = (EntityPlayer) s.getEntity();
            if (validPlayer(p)) {
                if (isEntityAlive()) anger(p);
                int assists = 0;
                for (Object o : worldObj
                    .getEntitiesWithinAABB(EntityResidualOathguard.class, boundingBox.expand(5, 5, 5))) {
                    EntityResidualOathguard g = (EntityResidualOathguard) o;
                    if (!fellow(g) || g.getAttackTarget() != null
                        || getDistanceSqToEntity(g) > 25
                        || !canEntityBeSeen(g)
                        || !g.canEntityBeSeen(p)) continue;
                    g.anger(p);
                    if (++assists == 2) break;
                }
            }
        }
        return accepted;
    }

    private EntitySilentKing king() {
        if (king != null && worldObj.getEntityByID(king.getEntityId()) == king) return king;
        king = null;
        for (Object o : worldObj.loadedEntityList) {
            if (o instanceof EntitySilentKing && ((EntitySilentKing) o).getUniqueID()
                .equals(kingOwner)) {
                king = (EntitySilentKing) o;
                break;
            }
        }
        return king;
    }

    public void onLivingUpdate() {
        // A seated soldier has no navigation, potion or contact work. The owner wakes these exact bodies.
        if (isKingSummonDormant()) {
            if (!worldObj.isRemote && (ticksExisted == 1 || (ticksExisted + getEntityId()) % 40 == 0)) {
                EntitySilentKing owner = king();
                if (owner != null && !owner.court.accepts(this) || ForgottenLakeEncounterData.get(worldObj)
                    .kingDead(getEncounterId())) setDead();
                else if (owner != null && owner.guardsAwake()) activateKingSummon(null);
                if (posX != anchorX || posY != anchorY || posZ != anchorZ) setPosition(anchorX, anchorY, anchorZ);
            }
            motionX = motionY = motionZ = 0;
            faceHome();
            return;
        }
        super.onLivingUpdate();
        if (worldObj.isRemote || !isEntityAlive()) return;
        if (kingOwner != null) {
            if (ForgottenLakeEncounterData.get(worldObj)
                .kingDead(getEncounterId())) {
                setDead();
                return;
            }
            if (king != null || ticksExisted == 1 || (ticksExisted + getEntityId()) % 20 == 0) {
                EntitySilentKing owner = king();
                if (owner != null && !owner.court.accepts(this)) {
                    setDead();
                    return;
                }
            }
            if (saluteAge() < 16) {
                faceHome();
                return;
            }
            if (king != null && (ticksExisted + ordinal) % 20 == 0) recall(king);
            if (getAttackTarget() == null || !getAttackTarget().isEntityAlive()) {
                cancelSwing();
                EntityPlayer nearest = null;
                double best = 40 * 40;
                for (Object raw : worldObj.playerEntities) {
                    EntityPlayer p = (EntityPlayer) raw;
                    double distance = getDistanceSqToEntity(p);
                    if (distance < best && validPlayer(p)) {
                        nearest = p;
                        best = distance;
                    }
                }
                if (nearest != null) anger(nearest);
            }
        }
        if (ticksExisted == 1) registerAnchor();
        EntityLivingBase t = getAttackTarget();
        if (!(t instanceof EntityPlayer) || !validPlayer((EntityPlayer) t) || getDistanceSqToEntity(t) > 1600) {
            cancelSwing();
            if (t != null) setAttackTarget(null);
            if (getEncounterState() != 2 && getDistanceSq(anchorX, anchorY, anchorZ) > 1) {
                state(2);
                returnTicks = pathFailures = 0;
                getNavigator().clearPathEntity();
            }
            if (getHealth() < getMaxHealth()) heal(1F);
            if (getDistanceSq(anchorX, anchorY, anchorZ) > 1) {
                returnTicks++;
                if (ticksExisted % 10 == 0 && !getNavigator().tryMoveToXYZ(anchorX, anchorY, anchorZ, 1))
                    pathFailures++;
                if (returnTicks >= 100 || pathFailures >= 3) {
                    setPosition(anchorX, anchorY, anchorZ);
                    getNavigator().clearPathEntity();
                    motionX = motionY = motionZ = 0;
                }
            } else {
                getNavigator().clearPathEntity();
                motionX = motionY = motionZ = 0;
                if (getEncounterState() != 0) state(0);
                faceHome();
            }
        } else {
            if (kingOwner == null && (Math.abs(posY - anchorY) > 4 || getDistanceSq(anchorX, anchorY, anchorZ) > 225)) {
                cancelSwing();
                setPosition(anchorX, anchorY, anchorZ);
                getNavigator().clearPathEntity();
            } else engage((EntityPlayer) t);
        }
    }

    private boolean fellow(EntityResidualOathguard guard) {
        return guard != this && guard.isEntityAlive()
            && !guard.isKingSummonDormant()
            && Objects.equals(kingOwner, guard.kingOwner)
            && getEncounterId().equals(guard.getEncounterId());
    }

    private void engage(EntityPlayer target) {
        if (swing != null) {
            getLookHelper().setLookPosition(swing.tx, swing.y + 1, swing.tz, 35, 30);
            int tick = getVisualPhaseTicks() + 1;
            // Fifty guards use the existing cast clock. Only start, checkpoint and release dirty the watcher.
            castClock(22, tick, kingOwner != null && tick < RECOVERED);
            if (tick == WINDUP) strike();
            if (tick >= RECOVERED) {
                swing = null;
                swingCooldown = kingElite ? 10 : 14;
            }
            return;
        }
        getLookHelper().setLookPositionWithEntity(target, 30, 30);
        if (swingCooldown > 0) swingCooldown--;
        double dx = target.posX - posX, dz = target.posZ - posZ;
        double d = Math.max(.01, Math.sqrt(dx * dx + dz * dz));
        int slot = kingOwner == null ? ordinal : getEntityId();
        boolean thrust = ((swingSerial + slot) & 1) != 0;
        if (swingCooldown == 0 && d <= (thrust ? 4.4 : 3.15)
            && Math.abs(posY - target.posY) <= 1.75
            && canEntityBeSeen(target)) {
            if (!opening(target)) {
                swingCooldown = 6;
                return;
            }
            swing = swingArea(thrust, posX, posY, posZ, dx, dz);
            getNavigator().clearPathEntity();
            swingSerial = swingSerial >= 50000000 ? 1 : swingSerial + 1;
            castClock(22, 0, kingOwner != null);
            CombatEffects.send(this, swingSerial * 32, 0, WINDUP, 0, swing);
            playSound("gtsr:oathguard.attack", .55F, getSoundPitch());
            return;
        }
        if ((ticksExisted + getEntityId()) % (kingOwner == null ? 10 : 19) != 0) return;
        if (d < 3 && canEntityBeSeen(target)) {
            getNavigator().clearPathEntity();
            return;
        }
        double side = (slot & 1) == 0 ? 1.25 : -1.25;
        double x = target.posX + dz / d * side, z = target.posZ - dx / d * side;
        if (kingOwner != null) {
            // Spread the formation over both flanks and avoid fifty simultaneous long A* requests.
            double spread = Math.min(5, d * .22) * Math.sin(ordinal * 2.4);
            x += dz / d * spread;
            z -= dx / d * spread;
            if (d > 12) {
                x -= dx * (d - 12) / d;
                z -= dz * (d - 12) / d;
            }
        }
        if (!getNavigator().tryMoveToXYZ(x, target.posY, z, 1)) getNavigator().tryMoveToEntityLiving(target, 1);
    }

    static CombatGeometry swingArea(boolean thrust, double x, double y, double z, double dx, double dz) {
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d < .01) {
            dx = 0;
            dz = d = 1;
        }
        double reach = thrust ? 4.6 : 3.4;
        return new CombatGeometry(
            thrust ? CombatGeometry.LINE : CombatGeometry.CONE,
            x,
            y,
            z,
            x + dx / d * reach,
            z + dz / d * reach,
            thrust ? .85 : reach,
            0);
    }

    private boolean opening(EntityPlayer target) {
        for (Object o : worldObj
            .getEntitiesWithinAABB(EntityResidualOathguard.class, target.boundingBox.expand(5, 3, 5))) {
            EntityResidualOathguard guard = (EntityResidualOathguard) o;
            if (guard.swing != null && guard.getVisualPhaseTicks() < 12
                && guard.getAttackTarget() == target
                && fellow(guard)) return false;
        }
        return true;
    }

    private void strike() {
        CombatEffects.send(this, swingSerial * 32, 1, 8, 0, swing);
        boolean thrust = swing.shape == CombatGeometry.LINE;
        EntitySilentKing owner = kingOwner == null ? null : king();
        playSound(thrust ? "gtsr:oathguard.thrust" : "gtsr:oathguard.cut", .65F, getSoundPitch());
        for (Object object : worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) object;
            if (!validPlayer(p) || owner != null && owner.protectedLanding(p)
                || Math.abs(p.posY - swing.y) > 1.75
                || !swing.contains(p.posX, p.posY, p.posZ)
                || !canEntityBeSeen(p)) continue;
            DamageSource source = DamageSource.causeMobDamage(this);
            if (thrust) source.setMagicDamage();
            boolean hit = p.attackEntityFrom(source, (kingElite ? 9 : 7) + (thrust ? 2 : 0));
            // Reflected damage can synchronously kill the guard and cancel this swing.
            if (swing == null || !isEntityAlive()) return;
            if (hit && !thrust) {
                p.addVelocity((swing.tx - swing.x) * .1, .13, (swing.tz - swing.z) * .1);
                p.velocityChanged = true;
            }
        }
    }

    private void cancelSwing() {
        if (swing == null) return;
        if (getVisualPhaseTicks() < WINDUP && !worldObj.isRemote)
            CombatEffects.send(this, swingSerial * 32, 2, 0, 0, swing);
        swing = null;
        swingCooldown = 12;
        phase(RECOVERED);
    }

    @Override
    public void setDead() {
        cancelSwing();
        super.setDead();
    }

    public void onDeath(DamageSource s) {
        if (dead || deathRecorded || isKingSummonDormant()) return;
        super.onDeath(s);
        if (!dead && !worldObj.isRemote && getHealth() <= 0) {
            // Forge cancellation does not restore health. Keep this unique guardian alive and retryable.
            setHealth(1);
            deathTime = 0;
            return;
        }
        if (dead && !worldObj.isRemote) cancelSwing();
        if (dead && !worldObj.isRemote && kingOwner != null) {
            EntitySilentKing owner = king();
            if (owner != null && owner.court.accepts(this)) owner.summonedGuardDied(getUniqueID());
        }
        if (dead && !worldObj.isRemote && !deathRecorded && kingOwner == null && !getEncounterId().isEmpty()) {
            deathRecorded = true;
            ForgottenLakeEncounterData d = ForgottenLakeEncounterData.get(worldObj);
            d.guardDied(getEncounterId(), d.guardIndex(getEncounterId(), getPlatformId(), ordinal));
            if (d.platformCleared(getEncounterId(), getPlatformId()))
                d.refreshCourt(worldObj, getEncounterId(), getPlatformId());
            TileEntitySealedChest.refresh(worldObj, getEncounterId());
        }
    }

    @Override
    protected void dropFewItems(boolean recentlyHit, int looting) {
        if (kingOwner == null) entityDropItem(LoreRegistry.oathFragment(), 0);
    }

    public void writeEntityToNBT(NBTTagCompound n) {
        super.writeEntityToNBT(n);
        n.setInteger("ordinal", ordinal);
        n.setInteger("oathSwingSerial", swingSerial);
        if (kingOwner != null) {
            n.setString("kingOwner", kingOwner.toString());
            n.setInteger("kingDimension", worldObj.provider.dimensionId);
        }
        n.setBoolean("kingDormant", kingDormant);
        n.setBoolean("kingElite", kingElite);
        n.setInteger("healthSchema", 3);
        n.setBoolean("deathRecorded", deathRecorded);
    }

    public void readEntityFromNBT(NBTTagCompound n) {
        super.readEntityFromNBT(n);
        if (getCustomNameTag().equals("（旧日虚影）残誓兵")) setCustomNameTag("(旧日虚影)残誓兵");
        try {
            kingOwner = UUID.fromString(n.getString("kingOwner"));
        } catch (IllegalArgumentException ignored) {
            kingOwner = null;
        }
        king = null;
        if (kingOwner != null && n.hasKey("kingDimension")
            && n.getInteger("kingDimension") != worldObj.provider.dimensionId) {
            super.setDead();
            return;
        }
        kingDormant = kingOwner != null && n.getBoolean("kingDormant");
        kingElite = n.getBoolean("kingElite");
        ordinal = n.getInteger("ordinal");
        if (kingOwner != null) ordinal = Math.max(0, Math.min(RoyalTechniques.SEATS - 1, ordinal));
        dataWatcher.updateObject(25, kingOwner == null ? 0 : (kingDormant ? -1 : 1) * (ordinal + 1));
        dataWatcher.updateObject(26, (int) worldObj.getTotalWorldTime() - 30);
        swingSerial = Math.max(0, Math.min(50000000, n.getInteger("oathSwingSerial")));
        swing = null;
        swingCooldown = 12;
        if (getEncounterState() == 1) phase(RECOVERED);
        deathRecorded = n.getBoolean("deathRecorded");
        if (n.getInteger("healthSchema") < 3) {
            float fraction = getHealth() / getMaxHealth();
            getEntityAttribute(SharedMonsterAttributes.maxHealth).setBaseValue(BASE_HEALTH);
            setHealth(Float.isFinite(fraction) ? fraction * getMaxHealth() : 0);
        }
        registerAnchor();
    }
}
