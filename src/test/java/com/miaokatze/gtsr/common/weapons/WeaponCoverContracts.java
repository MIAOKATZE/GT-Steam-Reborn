// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.weapons;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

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

    public static void verify() {
        Range range = allocate(Range.class);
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
