// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;

/** A tracked, swept projectile. Detonation never edits blocks or damages friendly echoes. */
public final class EchoCombatProjectile extends Entity
    implements cpw.mods.fml.common.registry.IEntityAdditionalSpawnData {

    // A DR-11 bolt shares palette 3. Preserve the palette in NBT and use one watcher bit only in flight.
    private static final int HIVE_SPORE = 1 << 8;
    private EntityOldEcho owner;
    private int round;
    private HiveSpores spores;
    private float damage;
    private double blastRadius, gravity;
    private double lineTicks = Double.POSITIVE_INFINITY;
    private int life = 100;

    public EchoCombatProjectile(World world) {
        super(world);
        setSize(.35F, .35F);
    }

    public static void fire(EntityOldEcho owner, double x, double y, double z, double tx, double ty, double tz,
        double speed, float damage, double radius, double gravity, int palette) {
        fire(owner, x, y, z, tx, ty, tz, speed, damage, radius, gravity, palette, null);
    }

    static boolean fire(EntityOldEcho owner, double x, double y, double z, double tx, double ty, double tz,
        double speed, float damage, double radius, double gravity, int palette, HiveSpores spores) {
        if (owner.worldObj.isRemote) return false;
        EchoCombatProjectile bolt = new EchoCombatProjectile(owner.worldObj);
        bolt.spores = spores;
        bolt.owner = owner;
        bolt.round = owner.battleRound();
        bolt.damage = damage;
        bolt.blastRadius = Math.max(.5, Math.min(6, radius));
        bolt.gravity = Math.max(0, Math.min(.1, gravity));
        boolean hive = owner.getKind() == EchoKind.DC08 && palette == 3;
        bolt.dataWatcher.updateObject(20, hive ? palette | HIVE_SPORE : palette);
        bolt.setPosition(x, y, z);
        double dx = tx - x, dy = ty - y, dz = tz - z, len = Math.max(.01, Math.sqrt(dx * dx + dy * dy + dz * dz));
        // A straight minor bolt has a warned endpoint. Lobbed crystals and hive spores keep their native flight.
        if (owner.getKind()
            .isMinor() && bolt.gravity == 0
            && speed > 0) bolt.lineTicks = len / speed;
        bolt.motionX = dx / len * speed;
        bolt.motionY = dy / len * speed;
        bolt.motionZ = dz / len * speed;
        return owner.worldObj.getChunkProvider()
            .chunkExists(((int) Math.floor(x)) >> 4, ((int) Math.floor(z)) >> 4)
            && owner.worldObj.spawnEntityInWorld(bolt);
    }

    protected void entityInit() {
        dataWatcher.addObject(20, 1);
        dataWatcher.addObject(21, 0);
    }

    @Override
    public void writeSpawnData(io.netty.buffer.ByteBuf buffer) {
        buffer.writeLong(getUniqueID().getMostSignificantBits());
        buffer.writeLong(getUniqueID().getLeastSignificantBits());
    }

    @Override
    public void readSpawnData(io.netty.buffer.ByteBuf buffer) {
        entityUniqueID = new java.util.UUID(buffer.readLong(), buffer.readLong());
    }

    public boolean hasExploded() {
        return dataWatcher.getWatchableObjectInt(21) != 0;
    }

    public int getPalette() {
        return dataWatcher.getWatchableObjectInt(20) & ~HIVE_SPORE;
    }

    public boolean isHiveSpore() {
        return (dataWatcher.getWatchableObjectInt(20) & HIVE_SPORE) != 0;
    }

    public boolean canBeCollidedWith() {
        return false;
    }

    /** Native DDA may cross a third chunk when both endpoints straddle a chunk corner. */
    public static boolean loaded(World world, double x0, double z0, double x1, double z1) {
        int left = (int) Math.floor(Math.min(x0, x1)) >> 4, right = (int) Math.floor(Math.max(x0, x1)) >> 4;
        int near = (int) Math.floor(Math.min(z0, z1)) >> 4, far = (int) Math.floor(Math.max(z0, z1)) >> 4;
        for (int cx = left; cx <= right; cx++) for (int cz = near; cz <= far; cz++) if (!world.getChunkProvider()
            .chunkExists(cx, cz)) return false;
        return true;
    }

    public void onUpdate() {
        super.onUpdate();
        if (hasExploded()) {
            if (!worldObj.isRemote && --life <= 0) setDead();
            return;
        }
        if (worldObj.isRemote) {
            setPosition(posX + motionX, posY + motionY, posZ + motionZ);
            return;
        }
        if (--life <= 0 || owner == null
            || owner.worldObj != worldObj
            || owner.battleRound() != round
            || !owner.isEntityAlive()
            || owner.hasBattlefield()
                && (worldObj.getEntityByID(owner.getEntityId()) != owner || owner.battleOwner() == null)
            || owner.getPhaseLockTicks() > 0
            || owner.getKind() == EchoKind.DO02
            || spores != null && !spores.active()) {
            setDead();
            return;
        }
        double fraction = Math.min(1, lineTicks);
        double nx = posX + motionX * fraction, ny = posY + motionY * fraction, nz = posZ + motionZ * fraction;
        boolean exits = false;
        if (owner.hasBattlefield()) {
            if (!owner.battlefieldContains(posX, owner.battlefieldY(), posZ)) {
                setDead();
                return;
            }
            if (!owner.battlefieldContains(nx, owner.battlefieldY(), nz)) {
                // Sweep up to the circular rim. Only the part beyond it may be discarded.
                double x = posX - owner.battlefieldX(), z = posZ - owner.battlefieldZ();
                double r = owner.battlefieldRadius(), a = motionX * motionX + motionZ * motionZ;
                double b = x * motionX + z * motionZ, inside = Math.max(0, r * r - (x * x + z * z));
                fraction = Math.min(fraction, (Math.sqrt(b * b + a * inside) - b) / a);
                nx = Math.nextAfter(posX + motionX * fraction, posX);
                ny = posY + motionY * fraction;
                nz = Math.nextAfter(posZ + motionZ * fraction, posZ);
                exits = true;
            }
        }
        if (!loaded(worldObj, posX, posZ, nx, nz)) {
            setDead();
            return;
        }
        Vec3 from = Vec3.createVectorHelper(posX, posY, posZ), to = Vec3.createVectorHelper(nx, ny, nz);
        // Native block DDA advances its input origin through each crossed voxel. Player contacts
        // must still use the complete flight segment, including targets before the first block.
        MovingObjectPosition block = worldObj.rayTraceBlocks(
            Vec3.createVectorHelper(from.xCoord, from.yCoord, from.zCoord),
            Vec3.createVectorHelper(to.xCoord, to.yCoord, to.zCoord));
        double nearest = block == null ? Double.POSITIVE_INFINITY : from.squareDistanceTo(block.hitVec);
        Vec3 impact = block == null ? null : block.hitVec;
        for (Object object : worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) object;
            if (!valid(p)) continue;
            net.minecraft.util.AxisAlignedBB box = p.boundingBox.expand(.2, .2, .2);
            MovingObjectPosition hit = box.calculateIntercept(from, to);
            if (box.isVecInside(from)) {
                nearest = 0;
                impact = from;
            } else if (hit != null && from.squareDistanceTo(hit.hitVec) < nearest) {
                nearest = from.squareDistanceTo(hit.hitVec);
                impact = hit.hitVec;
            }
        }
        if (impact != null) {
            setPosition(impact.xCoord, impact.yCoord, impact.zCoord);
            detonate();
            return;
        }
        setPosition(nx, ny, nz);
        if (exits || (lineTicks -= fraction) <= 0) setDead();
        motionY -= gravity;
    }

    private boolean valid(EntityPlayer p) {
        return owner.battleRound() == round && owner.inBattlefield(p);
    }

    private void detonate() {
        CombatEffects.send(
            this,
            32,
            1,
            16,
            getPalette(),
            new CombatGeometry(CombatGeometry.CIRCLE, posX, posY, posZ, 0, 0, blastRadius, 0));
        if (spores != null) spores.burst(posX, posY, posZ);
        else if (owner.getKind() == EchoKind.DR14) {
            worldObj.playSoundEffect(posX, posY, posZ, "gtsr:entity.dr-14.splash", .67F, 1);
        } else if (owner.getKind() == EchoKind.DI10) {
            worldObj.playSoundEffect(posX, posY, posZ, "gtsr:entity.di-10.shatter", .78F, 1);
        } else {
            worldObj.playSoundEffect(
                posX,
                posY,
                posZ,
                "gtsr:echo.projectile.explode",
                owner.getKind() == EchoKind.DC08 ? .28F : .8F,
                .8F);
        }
        for (Object object : worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) object;
            if (!valid(p)) continue;
            // The swept body contact may be above a short blast's radius from the feet.
            double y = owner.getKind()
                .isMinor() ? Math.max(p.boundingBox.minY, Math.min(p.boundingBox.maxY, posY)) : p.posY;
            double dx = p.posX - posX, dy = y - posY, dz = p.posZ - posZ;
            if (dx * dx + dy * dy + dz * dz > blastRadius * blastRadius) continue;
            Vec3 head = Vec3.createVectorHelper(p.posX, p.posY + p.getEyeHeight(), p.posZ);
            // Nudge the blast point out of its impact surface before testing line of sight.
            Vec3 origin = Vec3.createVectorHelper(posX - motionX * .1, posY - motionY * .1, posZ - motionZ * .1);
            if (!loaded(worldObj, origin.xCoord, origin.zCoord, p.posX, p.posZ)
                || worldObj.rayTraceBlocks(origin, head) != null) continue;
            boolean accepted = BossCombatEffects
                .hit(owner, p, DamageSource.causeIndirectMagicDamage(this, owner), damage);
            if (!owner.isEntityAlive() || owner.getPhaseLockTicks() > 0 || spores != null && !spores.active()) break;
            if (accepted && owner.getKind() == EchoKind.DC08 && getPalette() == 3) {
                // The second typed hit must pass the vanilla hurt-resistance gate independently.
                int resistance = p.hurtResistantTime;
                p.hurtResistantTime = 0;
                try {
                    BossCombatEffects.hit(
                        owner,
                        p,
                        new net.minecraft.util.EntityDamageSourceIndirect("mob", this, owner).setProjectile(),
                        6);
                } finally {
                    p.hurtResistantTime = Math.max(resistance, p.hurtResistantTime);
                }
                if (!owner.isEntityAlive() || owner.getPhaseLockTicks() > 0 || spores != null && !spores.active())
                    break;
                p.addPotionEffect(new net.minecraft.potion.PotionEffect(net.minecraft.potion.Potion.poison.id, 200, 0));
                p.addPotionEffect(
                    new net.minecraft.potion.PotionEffect(net.minecraft.potion.Potion.weakness.id, 200, 0));
            }
            if (accepted) {
                double len = Math.max(.1, Math.sqrt(dx * dx + dz * dz));
                p.addVelocity(dx / len * .25, .12, dz / len * .25);
                p.velocityChanged = true;
            }
        }
        dataWatcher.updateObject(21, 1);
        motionX = motionY = motionZ = 0;
        life = 16;
    }

    protected void writeEntityToNBT(NBTTagCompound n) {
        n.setInteger("palette", getPalette());
    }

    protected void readEntityFromNBT(NBTTagCompound n) {
        dataWatcher.updateObject(20, n.getInteger("palette"));
        life = 0;
    }
}
