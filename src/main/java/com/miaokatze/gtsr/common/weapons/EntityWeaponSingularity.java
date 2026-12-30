// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.weapons;

import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.boss.EntityDragonPart;
import net.minecraft.entity.boss.IBossDisplayData;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterHitboxes;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;

import cpw.mods.fml.common.registry.IEntityAdditionalSpawnData;
import io.netty.buffer.ByteBuf;

/** Stationary gravity node. Pull and damage are separate. WeaponDamageSource enforces team and PvP rules. */
public final class EntityWeaponSingularity extends Entity implements IEntityAdditionalSpawnData {

    private boolean critical, unstable, interrupted;
    public static final int PULL_TICKS = 320;
    private int baseDuration = PULL_TICKS;
    private UUID owner;
    WeaponDamageSource.Launch launch;
    private int age, blockCursor, blockSweepRemaining, blockSweepCooldown;
    private WeaponShotEnchantments shotEnchantments = new WeaponShotEnchantments();

    public EntityWeaponSingularity(World world) {
        super(world);
        ignoreFrustumCheck = true;
        setSize(.7f, .7f);
    }

    public EntityWeaponSingularity(World world, double x, double y, double z, UUID owner, boolean critical) {
        this(world, x, y, z, owner, critical, new WeaponShotEnchantments());
    }

    public EntityWeaponSingularity(World world, double x, double y, double z, UUID owner, boolean critical,
        WeaponShotEnchantments enchantments) {
        this(world, x, y, z, owner, critical, enchantments, false);
    }

    public EntityWeaponSingularity(World world, double x, double y, double z, UUID owner, boolean critical,
        WeaponShotEnchantments enchantments, boolean unstable) {
        this(world);
        this.unstable = unstable;
        shotEnchantments = enchantments;
        setPosition(x, y, z);
        this.owner = owner;
        this.critical = critical;
    }

    public WeaponShotEnchantments enchantments() {
        return shotEnchantments;
    }

    public int duration() {
        return shotEnchantments.extendedTicks(baseDuration);
    }

    public double absorptionRadius() {
        return shotEnchantments.pullRadius(critical);
    }

    public float dotDamage() {
        return shotEnchantments.pullDamage(critical);
    }

    public float explosionDamage(boolean magic) {
        return shotEnchantments.blastDamage(critical, magic, unstable);
    }

    public boolean unstable() {
        return unstable;
    }

    public double explosionRadius() {
        return WeaponShotEnchantments.blastRadius(critical, unstable);
    }

    public static boolean absorbableHardness(float hardness) {
        return hardness >= 0 && hardness <= 50;
    }

    public int blockBudget() {
        return 5 * shotEnchantments.destruction;
    }

    // Longer combat control must not double the terrain removal allowance.
    boolean canAbsorbBlocks() {
        return age <= shotEnchantments.extendedTicks(160) && blockBudget() > 0;
    }

    void interrupt(EntitySilentKing king) {
        if (!interrupted && !unstable) interrupted = king.pullBySingularity();
    }

    public boolean critical() {
        return critical;
    }

    public int life() {
        return age;
    }

    @Override
    public boolean isInRangeToRenderDist(double distance) {
        return true;
    }

    @Override
    protected void entityInit() {}

    public static boolean eligible(Entity target, UUID owner) {
        return target != null && !target.isDead
            && !(target instanceof EntityWeaponSingularity)
            && (owner == null || !owner.equals(target.getUniqueID()));
    }

    /** Multipart bosses also expose their parts to the world query. Only motion is suppressed. */
    private static boolean anchored(Entity target) {
        return target instanceof EntityResidualOathguard || BossCombatEffects.isBoss(target)
            || target instanceof IBossDisplayData
            || target instanceof EntityDragonPart part && part.entityDragonObj instanceof IBossDisplayData;
    }

    @Override
    public void onUpdate() {
        if (com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtStasis.paused(this)) {
            // World.updateEntity increments ticksExisted before invoking onUpdate.
            if (ticksExisted > 0) ticksExisted--;
            return;
        }
        super.onUpdate();
        age++;
        if (worldObj.isRemote) {
            if (age >= duration()) setDead();
            return;
        }
        double radius = absorptionRadius();
        if (!(worldObj.provider instanceof WorldProviderProsperityRuins) && canAbsorbBlocks()) absorbBlocks(radius);
        for (Object object : worldObj.getEntitiesWithinAABBExcludingEntity(
            this,
            EncounterHitboxes.candidates(boundingBox.expand(radius, radius, radius)))) {
            Entity target = (Entity) object;
            if (!eligible(target, owner)) continue;
            if (!WeaponDamageSource.canReach(target, launch)) continue;
            if (EncounterHitboxes.distanceSquared(target, posX, posY, posZ) > radius * radius) continue;
            if (target instanceof EntityPlayer player && !WeaponDamageSource.canAffectPlayer(shooter(), player))
                continue;
            if (target instanceof EntitySilentKing) {
                // The throne is anchored. Its cast, rather than its large collision box, is pulled off course.
                interrupt((EntitySilentKing) target);
            } else if (!anchored(target)) {
                double dx = posX - target.posX, dy = posY - (target.posY + target.height * .5), dz = posZ - target.posZ;
                double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (distance >= .1) {
                    double pull = .075 + .085 * Math.max(0, 1 - distance / radius);
                    target.motionX += dx / distance * pull;
                    target.motionY += dy / distance * pull;
                    target.motionZ += dz / distance * pull;
                    target.velocityChanged = true;
                }
            }
            if (age % 20 == 0 && target instanceof EntityLivingBase)
                hurt((EntityLivingBase) target, dotDamage(), false, false);
        }
        if (age >= duration()) {
            explode();
            setDead();
        }
    }

    /** Resume a bounded sweep instead of sorting the full sphere every tick. Air never consumes the removal budget. */
    private void absorbBlocks(double radius) {
        int budget = blockBudget();
        if (blockSweepCooldown > 0) {
            blockSweepCooldown--;
            return;
        }
        int reach = (int) Math.ceil(radius), width = 2 * reach + 1, volume = width * width * width;
        if (blockSweepRemaining <= 0) blockSweepRemaining = volume;
        int cx = MathHelper.floor_double(posX), cy = MathHelper.floor_double(posY), cz = MathHelper.floor_double(posZ);
        int removed = 0;
        // Bound terrain reads even in a depleted sphere; resume from this cursor next tick.
        for (int scanned = 0; scanned < 4096 && blockSweepRemaining > 0
            && removed < budget; scanned++, blockSweepRemaining--) {
            int index = blockCursor++ % volume;
            int x = cx + index % width - reach, y = cy + index / width % width - reach,
                z = cz + index / (width * width) - reach;
            double dx = x + .5 - posX, dy = y + .5 - posY, dz = z + .5 - posZ;
            if (y < 0 || y >= worldObj.getHeight()
                || dx * dx + dy * dy + dz * dz > radius * radius
                || !worldObj.blockExists(x, y, z)) continue;
            Block block = worldObj.getBlock(x, y, z);
            if (block.isAir(worldObj, x, y, z) || block.getMaterial()
                .isLiquid() || !absorbableHardness(block.getBlockHardness(worldObj, x, y, z))) continue;
            // Vanilla destruction drops at probability 1 and invokes breakBlock, including container cleanup.
            if (worldObj.func_147480_a(x, y, z, true)) removed++;
        }
        blockCursor %= volume;
        // A depleted sphere is rescanned once per second, rather than every tick.
        if (blockSweepRemaining == 0) blockSweepCooldown = 20;
    }

    private EntityLivingBase shooter() {
        if (owner == null) return null;
        // Live nodes follow the actual shooter. Reloaded nodes only have a persistent player UUID.
        EntityLivingBase source = launch == null ? worldObj.func_152378_a(owner) : launch.get();
        return source != null && !source.isDead && source.worldObj == worldObj ? source : null;
    }

    private boolean hurt(EntityLivingBase target, float amount, boolean magic, boolean blast) {
        WeaponDamageSource source = new WeaponDamageSource(
            "gtsr.singularity",
            this,
            shooter(),
            shotEnchantments.looting);
        if (magic) source.setMagicDamage()
            .setDamageBypassesArmor();
        if (blast) source.setExplosion();
        return source.hit(target, amount);
    }

    public void explodeInstantly() {
        if (worldObj.isRemote || isDead) return;
        explode();
        setDead();
    }

    private void explode() {
        double radius = explosionRadius();
        for (Object object : worldObj.getEntitiesWithinAABB(
            EntityLivingBase.class,
            EncounterHitboxes.candidates(boundingBox.expand(radius, radius, radius)))) {
            EntityLivingBase target = (EntityLivingBase) object;
            if (!eligible(target, owner)
                || EncounterHitboxes.distanceSquared(target, posX, posY, posZ) > radius * radius) continue;
            float before = target.getHealth();
            hurt(target, explosionDamage(false), false, true);
            hurt(target, explosionDamage(true), true, true);
            if (unstable && target instanceof EntitySilentKing && target.getHealth() < before)
                ((EntitySilentKing) target).chargedSingularityHit();
        }
        Effect effect = new Effect();
        effect.kind = WeaponKind.SINGULARITY.id;
        effect.type = 1;
        effect.mode = unstable ? WeaponMode.ALTERNATE : WeaponMode.STANDARD;
        effect.entityId = getEntityId();
        effect.x = posX;
        effect.y = posY;
        effect.z = posZ;
        effect.shotSerial = critical ? 1 : 0;
        WeaponNetwork.effect(worldObj, effect);
    }

    @Override
    protected void writeEntityToNBT(NBTTagCompound n) {
        shotEnchantments.write(n);
        n.setInteger("blockCursor", blockCursor);
        n.setBoolean("critical", critical);
        n.setBoolean("unstable", unstable);
        n.setBoolean("interrupted", interrupted);
        n.setInteger("baseDuration", baseDuration);
        n.setInteger("age", age);
        if (owner != null) n.setString("owner", owner.toString());
    }

    @Override
    protected void readEntityFromNBT(NBTTagCompound n) {
        launch = null;
        shotEnchantments = WeaponShotEnchantments.read(n);
        blockCursor = Math.max(0, n.getInteger("blockCursor"));
        critical = n.getBoolean("critical");
        unstable = n.getBoolean("unstable");
        interrupted = n.getBoolean("interrupted");
        // Existing active nodes already paid for an eight-second lifetime. Don't extend them on load.
        baseDuration = n.getInteger("baseDuration") == 320 ? 320 : 160;
        age = n.getInteger("age");
        try {
            owner = n.hasKey("owner") ? UUID.fromString(n.getString("owner")) : null;
        } catch (IllegalArgumentException e) {
            owner = null;
        }
    }

    @Override
    public void writeSpawnData(ByteBuf b) {
        shotEnchantments.write(b);
        b.writeBoolean(critical);
        b.writeBoolean(unstable);
        b.writeInt(age);
        b.writeShort(baseDuration);
    }

    @Override
    public void readSpawnData(ByteBuf b) {
        shotEnchantments = WeaponShotEnchantments.read(b);
        critical = b.readBoolean();
        unstable = b.readBoolean();
        age = b.readInt();
        baseDuration = b.readUnsignedShort();
    }
}
