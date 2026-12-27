// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.weapons;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.util.Collections;
import java.util.UUID;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import com.miaokatze.gtsr.BaseSparseWorld;

/** T20 cover and proximity against actual vanilla collision shapes, after the combat fixture bootstrap. */
public final class WeaponCoverContracts {

    private WeaponCoverContracts() {}

    private static final class Range extends BaseSparseWorld {

        Block cover;

        @Override
        public Block getBlock(int x, int y, int z) {
            return x == 0 && y == 64 ? cover : Blocks.air;
        }

        @Override
        public int getBlockMetadata(int x, int y, int z) {
            return 0;
        }
    }

    private static Vec3 at(double x, double y) {
        return Vec3.createVectorHelper(x, y, .5);
    }

    private static void flightOwner(Range range) throws Exception {
        UUID id = UUID.randomUUID();
        EntityZombie original = allocate(EntityZombie.class);
        EntityZombie replacement = allocate(EntityZombie.class);
        set(Entity.class, original, "entityUniqueID", id);
        set(Entity.class, replacement, "entityUniqueID", id);
        original.worldObj = replacement.worldObj = range;
        EntityWeaponProjectile shell = allocate(EntityWeaponProjectile.class);
        shell.worldObj = range;
        NBTTagCompound saved = new NBTTagCompound();
        saved.setString("shooter", id.toString());
        saved.setInteger("kind", WeaponKind.T20.id);
        shell.readEntityFromNBT(saved);
        shell.launch = new WeaponDamageSource.Launch(original, WeaponKind.T20);
        EntityWeaponSingularity node = allocate(EntityWeaponSingularity.class);
        node.launch = new WeaponDamageSource.Launch(original, WeaponKind.SINGULARITY);
        EntityContainmentField field = allocate(EntityContainmentField.class);
        field.launch = new WeaponDamageSource.Launch(original, WeaponKind.CONTAINMENT);
        for (Entity effect : new Entity[] { shell, node, field }) {
            check(WeaponDamageSource.receipt(effect, original) != null, "original actor gets feedback");
            check(WeaponDamageSource.receipt(effect, replacement) == null, "no feedback across lives");
        }
        check(shell.excludes(original, false) && !shell.excludes(original, true), "preserve original self-splash");
        check(shell.credit() == original, "live shooter gets credit");
        original.worldObj = allocate(Range.class);
        check(shell.credit() == original, "the same actor can transfer before impact");
        original.isDead = true;
        set(World.class, range, "loadedEntityList", Collections.singletonList(replacement));
        check(shell.credit() == null, "a new life cannot inherit an in-flight shot");
        check(shell.excludes(replacement, false) && shell.excludes(replacement, true), "exclude replacement body");
        shell.readEntityFromNBT(saved);
        check(
            shell.credit() == replacement && WeaponDamageSource.receipt(shell, replacement) == null,
            "UUID restores credit only");
        check(shell.excludes(replacement, true), "credit lookup does not enable self-splash after reload");
    }

    public static void verify() throws Exception {
        Range range = allocate(Range.class);
        flightOwner(range);
        AxisAlignedBB box = AxisAlignedBB.getBoundingBox(1.25, 64, .2, 1.85, 65.8, .8);
        Vec3 fuse = EntityWeaponProjectile.proximityIntercept(box, at(-6, 64.25), at(6, 64.25), 1.5);
        check(fuse != null && Math.abs(fuse.xCoord + .25) < 1e-8, "1.5-block fuse even at full speed");
        range.cover = Blocks.stone;
        check(!EntityWeaponProjectile.exposed(range, fuse, box), "solid wall blocks proximity");
        check(Math.abs(fuse.xCoord + .25) < 1e-8, "DDA does not move the explosion between victims");
        for (Block screen : new Block[] { Blocks.air, Blocks.tallgrass, Blocks.water }) {
            range.cover = screen;
            check(EntityWeaponProjectile.exposed(range, fuse, box), "liquid and plants do not intercept the fuse");
        }

        range.cover = Blocks.stone;
        AxisAlignedBB west = AxisAlignedBB.getBoundingBox(-.8, 64, 0, -.1, 66, 1);
        AxisAlignedBB east = west.getOffsetBoundingBox(1.9, 0, 0);
        for (int side : new int[] { -1, 1 }) {
            MovingObjectPosition hit = range
                .func_147447_a(at(.5 + side, 64.5), at(.5 - side, 64.5), false, true, false);
            check(hit != null, "incident wall face");
            Vec3 from = EntityWeaponProjectile.blastOrigin(hit, hit.hitVec);
            check(Math.abs(.5 + side * .5 - hit.hitVec.xCoord) < 1e-8, "retain the true radius origin");
            check(EntityWeaponProjectile.exposed(range, from, west) == (side < 0), "west face");
            check(EntityWeaponProjectile.exposed(range, from, east) == (side > 0), "east face");
        }

        AxisAlignedBB tall = AxisAlignedBB.getBoundingBox(1.1, 51, -6, 14.6, 67, 6);
        check(EntityWeaponProjectile.exposed(range, at(-.3, 65.2), tall), "upper boss hull over a wall");
        check(!EntityWeaponProjectile.exposed(range, at(-.3, 64.8), tall), "shielded boss hull");
        range.cover = Blocks.stone_slab;
        check(EntityWeaponProjectile.exposed(range, at(-.3, 64.8), tall), "above a lower slab");
        check(!EntityWeaponProjectile.exposed(range, at(-.3, 64.2), tall), "below a lower slab");
    }
}
