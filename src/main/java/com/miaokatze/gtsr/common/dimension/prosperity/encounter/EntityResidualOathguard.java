// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.Objects;
import java.util.UUID;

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
        return kingOwner != null && kingDormant;
    }

    public void configureKingSummon(UUID owner, boolean dormant, boolean elite) {
        kingOwner = owner;
        king = null;
        kingDormant = dormant;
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
        kingDormant = false;
        anger(player);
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
        return owner != null && owner.isEntityAlive() && owner.ownsSummonedGuard(getUniqueID()) ? owner : null;
    }

    private boolean validPlayer(EntityPlayer p) {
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
        if (isKingSummonDormant() || kingOwner != null && s.getEntity() instanceof EntityPlayer p && !validPlayer(p))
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
                if (owner != null && !owner.ownsSummonedGuard(getUniqueID())) {
                    setDead();
                    return;
                }
            }
            if (kingDormant) {
                cancelSwing();
                if (getAttackTarget() != null) setAttackTarget(null);
                getNavigator().clearPathEntity();
                motionX = motionY = motionZ = 0;
                faceHome();
                return;
            }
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
            phase(tick);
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
            phase(0);
            CombatEffects.send(this, swingSerial * 32, 0, WINDUP, 0, swing);
            playSound("gtsr:oathguard.attack", .55F, getSoundPitch());
            return;
        }
        if ((ticksExisted + getEntityId()) % 10 != 0) return;
        double side = (slot & 1) == 0 ? 1.25 : -1.25;
        if (d < 3 && canEntityBeSeen(target)) getNavigator().clearPathEntity();
        else if (!getNavigator().tryMoveToXYZ(target.posX + dz / d * side, target.posY, target.posZ - dx / d * side, 1))
            getNavigator().tryMoveToEntityLiving(target, 1);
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
            boolean hit = p.attackEntityFrom(DamageSource.causeMobDamage(this), (kingElite ? 9 : 7) + (thrust ? 2 : 0));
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
        if (dead || deathRecorded) return;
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
            if (owner != null) owner.summonedGuardDied(getUniqueID());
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
        if (kingOwner != null) n.setString("kingOwner", kingOwner.toString());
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
        kingDormant = n.getBoolean("kingDormant");
        kingElite = n.getBoolean("kingElite");
        ordinal = n.getInteger("ordinal");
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
