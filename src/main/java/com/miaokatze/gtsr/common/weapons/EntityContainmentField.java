// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.weapons;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterHitboxes;

import cpw.mods.fml.common.registry.IEntityAdditionalSpawnData;
import io.netty.buffer.ByteBuf;

/** Project 1225. The beam and the field share one physical muzzle and one block trace. */
public final class EntityContainmentField extends Entity implements IEntityAdditionalSpawnData {

    public static final int PERIOD = 5, FIELD_TICKS = 240;
    public static final double RANGE = 100;
    private static final Map<World, Pulses> PULSES = new WeakHashMap<>();
    private UUID owner;
    WeaponDamageSource.Launch launch;
    private WeaponShotEnchantments enchantments = new WeaponShotEnchantments();
    private int duration, age;
    private long deployed;

    @Desugar
    private record Hit(UUID shooter, UUID target) {}

    /** Server thread only. Expire receipts on the next active pulse, never on an idle world tick. */
    static final class Pulses {

        private final Map<Hit, Long> hits = new HashMap<>();
        private long tick;

        void advance(long now) {
            if (now == tick) return;
            if (now < tick || now - tick >= PERIOD) hits.clear();
            else hits.values()
                .removeIf(previous -> now - previous >= PERIOD);
            tick = now;
        }

        boolean claim(UUID shooter, UUID target) {
            return hits.putIfAbsent(new Hit(shooter, target), tick) == null;
        }
    }

    public EntityContainmentField(World world) {
        super(world);
        setSize(.25f, .25f);
        noClip = true;
        ignoreFrustumCheck = true;
        isImmuneToFire = true;
    }

    static final class Shot {

        final Vec3 muzzle, end;

        Shot(Vec3 muzzle, Vec3 end) {
            this.muzzle = muzzle;
            this.end = end;
        }
    }

    /** Null means that world admission was vetoed, so the controller must refund the reserved round. */
    static Shot fire(EntityPlayer player, ItemStack gun, int mode) {
        World world = player.worldObj;
        if (world.isRemote || !player.isEntityAlive()) return null;
        WeaponPose.Physical pose = WeaponPose.physical(player, WeaponKind.CONTAINMENT, 1);
        Vec3 local = WeaponPose.localMuzzle(WeaponKind.CONTAINMENT);
        Vec3 muzzle = pose.modelPoint(local.xCoord, local.yCoord, local.zCoord);
        Vec3 eye = WeaponPose.eye(player, 1);
        // The muzzle may have passed through a one-block wall when pressed up against it.
        if (clip(world, eye, muzzle) != null) return null;
        Vec3 aim = muzzle
            .addVector(pose.forward.xCoord * RANGE, pose.forward.yCoord * RANGE, pose.forward.zCoord * RANGE);
        MovingObjectPosition block = clip(world, muzzle, aim);
        Vec3 wall = block == null ? null : block.hitVec;
        Vec3 end = wall == null ? aim : wall;
        boolean beam = mode == WeaponMode.ALTERNATE;
        WeaponShotEnchantments frozen = new WeaponShotEnchantments(gun);
        WeaponDamageSource source = radiation(player, player, frozen);
        double nearest = muzzle.squareDistanceTo(end);
        AxisAlignedBB sweep = AxisAlignedBB
            .getBoundingBox(muzzle.xCoord, muzzle.yCoord, muzzle.zCoord, muzzle.xCoord, muzzle.yCoord, muzzle.zCoord)
            .addCoord(end.xCoord - muzzle.xCoord, end.yCoord - muzzle.yCoord, end.zCoord - muzzle.zCoord)
            .expand(.4, .4, .4);
        for (Object object : world.getEntitiesWithinAABB(EntityLivingBase.class, EncounterHitboxes.candidates(sweep))) {
            EntityLivingBase target = (EntityLivingBase) object;
            if (target == player || !target.isEntityAlive() || !target.canBeCollidedWith()) continue;
            AxisAlignedBB bounds = EncounterHitboxes.attackBounds(target);
            Vec3 hit = EntityWeaponProjectile.proximityIntercept(bounds, muzzle, end, beam ? .40 : .10);
            if (hit == null) continue;
            // A thick beam must not wrap around the last face of a solid block.
            if (wall != null && behind(bounds, muzzle, wall) || !EntityWeaponProjectile.exposed(world, hit, bounds))
                continue;
            if (beam) {
                source.hit(target, frozen.radiationDamage(mode));
            } else if (muzzle.squareDistanceTo(hit) < nearest) {
                end = hit;
                nearest = muzzle.squareDistanceTo(hit);
            }
        }
        if (!beam) {
            EntityContainmentField field = new EntityContainmentField(world);
            field.owner = player.getUniqueID();
            field.launch = new WeaponDamageSource.Launch(player, WeaponKind.CONTAINMENT);
            field.enchantments = frozen;
            field.duration = frozen.extendedTicks(FIELD_TICKS);
            field.deployed = world.getTotalWorldTime();
            // A field placed on a wall must trace out from the incident side of either block face.
            Vec3 origin = end == wall ? EntityWeaponProjectile.blastOrigin(block, end) : end;
            field.setPosition(origin.xCoord, origin.yCoord, origin.zCoord);
            if (!world.spawnEntityInWorld(field)) {
                field.setDead();
                return null;
            }
        }
        return new Shot(muzzle, end);
    }

    private static MovingObjectPosition clip(World world, Vec3 a, Vec3 b) {
        return world.func_147447_a(
            Vec3.createVectorHelper(a.xCoord, a.yCoord, a.zCoord),
            Vec3.createVectorHelper(b.xCoord, b.yCoord, b.zCoord),
            false,
            true,
            false);
    }

    public static boolean behind(AxisAlignedBB box, Vec3 from, Vec3 end) {
        double x = end.xCoord - from.xCoord, y = end.yCoord - from.yCoord, z = end.zCoord - from.zCoord;
        return x * ((x < 0 ? box.maxX : box.minX) - end.xCoord) + y * ((y < 0 ? box.maxY : box.minY) - end.yCoord)
            + z * ((z < 0 ? box.maxZ : box.minZ) - end.zCoord) >= 0;
    }

    private static WeaponDamageSource radiation(Entity direct, EntityPlayer player, WeaponShotEnchantments shot) {
        WeaponDamageSource source = new WeaponDamageSource("gtsr.radiation", direct, player, shot.looting);
        source.setDamageBypassesArmor();
        return source;
    }

    private void pulse(EntityPlayer player) {
        double r = radius();
        Vec3 center = Vec3.createVectorHelper(posX, posY, posZ);
        Pulses pulses = PULSES.computeIfAbsent(worldObj, ignored -> new Pulses());
        pulses.advance(worldObj.getTotalWorldTime());
        WeaponDamageSource source = radiation(this, player, enchantments);
        for (Object object : worldObj
            .getEntitiesWithinAABB(EntityLivingBase.class, EncounterHitboxes.candidates(boundingBox.expand(r, r, r)))) {
            EntityLivingBase target = (EntityLivingBase) object;
            if (target == player || !target.isEntityAlive()) continue;
            if (EncounterHitboxes.distanceSquared(target, posX, posY, posZ) <= r * r
                && EntityWeaponProjectile.exposed(worldObj, center, EncounterHitboxes.attackBounds(target))
                && source.canReach(target)
                && pulses.claim(owner, target.getUniqueID()))
                source.hit(target, enchantments.radiationDamage(WeaponMode.STANDARD));
        }
    }

    @Override
    protected void entityInit() {}

    public int age() {
        return age;
    }

    public int duration() {
        return duration;
    }

    public float radius() {
        return enchantments.fieldRadius();
    }

    public boolean expired() {
        return age >= duration;
    }

    @Override
    public boolean isInRangeToRenderDist(double distance) {
        return distance <= 160 * 160;
    }

    @Override
    public void onUpdate() {
        if (com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtStasis.paused(this)) {
            // World.updateEntity increments ticksExisted before invoking onUpdate.
            if (ticksExisted > 0) ticksExisted--;
            if (!worldObj.isRemote) deployed++;
            return;
        }
        super.onUpdate();
        if (isDead) return;
        if (worldObj.isRemote) {
            age++;
        } else {
            // Unloaded time expires the field. Never replay missed damage on chunk load.
            long elapsed = worldObj.getTotalWorldTime() - deployed;
            if (owner == null || elapsed < 0 || elapsed > duration) {
                setDead();
                return;
            }
            if (elapsed <= age) return;
            age = (int) elapsed;
            if (age % PERIOD == 0) {
                EntityPlayer player = worldObj.func_152378_a(owner);
                if (player == null || !player.isEntityAlive() || player.worldObj != worldObj) {
                    setDead();
                    return;
                }
                pulse(player);
            }
        }
        if (expired()) setDead();
    }

    @Override
    protected void writeEntityToNBT(NBTTagCompound tag) {
        if (owner != null) {
            tag.setLong("ownerMost", owner.getMostSignificantBits());
            tag.setLong("ownerLeast", owner.getLeastSignificantBits());
        }
        tag.setInteger("lifetime", duration);
        tag.setInteger("elapsed", age);
        tag.setLong("deployed", deployed);
        enchantments.write(tag);
    }

    @Override
    protected void readEntityFromNBT(NBTTagCompound tag) {
        launch = null;
        owner = tag.hasKey("ownerMost", 4) && tag.hasKey("ownerLeast", 4)
            ? new UUID(tag.getLong("ownerMost"), tag.getLong("ownerLeast"))
            : null;
        enchantments = WeaponShotEnchantments.read(tag);
        duration = MathHelper.clamp_int(tag.getInteger("lifetime"), 0, enchantments.extendedTicks(FIELD_TICKS));
        age = MathHelper.clamp_int(tag.getInteger("elapsed"), 0, duration);
        deployed = tag.getLong("deployed");
    }

    @Override
    public void writeSpawnData(ByteBuf buf) {
        buf.writeShort(duration)
            .writeShort(age);
        enchantments.write(buf);
    }

    @Override
    public void readSpawnData(ByteBuf buf) {
        duration = buf.readUnsignedShort();
        age = buf.readUnsignedShort();
        enchantments = WeaponShotEnchantments.read(buf);
    }
}
