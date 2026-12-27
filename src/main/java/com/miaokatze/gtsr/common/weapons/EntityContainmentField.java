// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.weapons;

import java.util.UUID;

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

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterHitboxes;

import cpw.mods.fml.common.registry.IEntityAdditionalSpawnData;
import io.netty.buffer.ByteBuf;

/** Project 1225. The beam and the field share one physical muzzle and one block trace. */
public final class EntityContainmentField extends Entity implements IEntityAdditionalSpawnData {

    public static final int PERIOD = 5;
    public static final double RANGE = 100;
    private UUID owner;
    WeaponDamageSource.Launch launch;
    private WeaponShotEnchantments enchantments = new WeaponShotEnchantments();
    private int duration, age;
    private long deployed;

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
        Vec3 obstruction = clip(world, eye, muzzle);
        if (obstruction != null) return null;
        Vec3 aim = muzzle
            .addVector(pose.forward.xCoord * RANGE, pose.forward.yCoord * RANGE, pose.forward.zCoord * RANGE);
        Vec3 wall = clip(world, muzzle, aim);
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
            if (wall != null && behind(bounds, muzzle, wall)) continue;
            if (beam) {
                source.hit(target, WeaponKind.CONTAINMENT.damage * (1 + .2f * frozen.tearing));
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
            field.duration = 240 + 30 * frozen.duration;
            field.deployed = world.getTotalWorldTime();
            field.setPosition(end.xCoord, end.yCoord, end.zCoord);
            if (!world.spawnEntityInWorld(field)) {
                field.setDead();
                return null;
            }
        }
        return new Shot(muzzle, end);
    }

    private static Vec3 clip(World world, Vec3 a, Vec3 b) {
        MovingObjectPosition hit = world.func_147447_a(
            Vec3.createVectorHelper(a.xCoord, a.yCoord, a.zCoord),
            Vec3.createVectorHelper(b.xCoord, b.yCoord, b.zCoord),
            false,
            true,
            false);
        return hit == null ? null : hit.hitVec;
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
        WeaponDamageSource source = radiation(this, player, enchantments);
        for (Object object : worldObj
            .getEntitiesWithinAABB(EntityLivingBase.class, EncounterHitboxes.candidates(boundingBox.expand(r, r, r)))) {
            EntityLivingBase target = (EntityLivingBase) object;
            if (target == player || !target.isEntityAlive()) continue;
            if (EncounterHitboxes.distanceSquared(target, posX, posY, posZ) <= r * r)
                source.hit(target, 210 * (1 + .2f * enchantments.tearing));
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
        return 24 + enchantments.diffusion;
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
        duration = MathHelper.clamp_int(tag.getInteger("lifetime"), 0, 240 + 30 * enchantments.duration);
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
