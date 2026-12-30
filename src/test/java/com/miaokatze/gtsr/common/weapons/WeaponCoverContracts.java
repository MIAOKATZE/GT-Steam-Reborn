// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Portable weapon contracts against vanilla collision shapes, after the combat fixture bootstrap. */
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

    private static final class King extends EntitySilentKing {

        int attempts;

        King(World world) {
            super(world);
        }

        @Override
        public boolean pullBySingularity() {
            return ++attempts == 2;
        }
    }

    private static void gravity() {
        King king = allocate(King.class);
        EntityWeaponSingularity node = allocate(EntityWeaponSingularity.class);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("age", 190);
        tag.setInteger("duration", 1);
        tag.setInteger("destruction", 5);
        node.readEntityFromNBT(tag);
        check(node.duration() == 190, "prior nodes retain their remaining time");
        tag.setInteger("baseDuration", 320);
        node.readEntityFromNBT(tag);
        check(node.duration() == 350 && node.canAbsorbBlocks(), "duration extends both original budgets");
        node.interrupt(king);
        node.interrupt(king);
        node.interrupt(king);
        check(king.attempts == 2, "only the first successful interruption spends this node");
        node.writeEntityToNBT(tag);
        tag.setInteger("age", 191);
        EntityWeaponSingularity restored = allocate(EntityWeaponSingularity.class);
        restored.readEntityFromNBT(tag);
        restored.interrupt(king);
        check(king.attempts == 2 && !restored.canAbsorbBlocks(), "no more interruptions or terrain damage");
        ByteBuf buf = Unpooled.buffer();
        try {
            restored.writeSpawnData(buf);
            node.readSpawnData(buf);
            check(node.life() == 191 && node.duration() == 350 && !buf.isReadable(), "late arrival node lifetime");
        } finally {
            buf.release();
        }
    }

    private static void pulses() {
        check(WeaponMode.damage(WeaponKind.CONTAINMENT, WeaponMode.STANDARD) == 45, "field damage per pulse");
        check(WeaponMode.damage(WeaponKind.CONTAINMENT, WeaponMode.ALTERNATE) == 96, "beam damage per pulse");
        EntityContainmentField.Pulses window = new EntityContainmentField.Pulses();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), target = UUID.randomUUID();
        for (long tick = 1; tick <= 400; tick++) {
            window.advance(tick);
            boolean due = tick % 5 == 1;
            check(window.claim(a, target) == due, "offset fields must respect a rolling five-tick interval");
            check(window.claim(b, target) == due && window.claim(a, b) == due, "independent owners and targets");
            window.advance(tick);
            check(!window.claim(a, target), "same tick overlap");
        }
        window.advance(1);
        check(window.claim(a, target), "clock rollback cannot strand pulse receipts");
    }

    private static void splash() {
        check(EntityWeaponProjectile.blastRadius(WeaponKind.T20, WeaponMode.ALTERNATE) == 3, "airburst reach");
        check(EntityWeaponProjectile.blastRadius(WeaponKind.T20, WeaponMode.STANDARD) == 1, "direct reach");
        for (int mode : new int[] { WeaponMode.STANDARD, WeaponMode.DRUM }) {
            float damage = WeaponMode.damage(WeaponKind.QLZ04, mode);
            check(EntityWeaponProjectile.blastRadius(WeaponKind.QLZ04, mode) == 2, "grenade reach");
            for (int i = 0; i <= 200; i++) {
                double r = i / 100.0;
                float actual = EntityWeaponProjectile.blastDamage(WeaponKind.QLZ04, damage, r * r);
                double expected = r <= 1 ? damage : damage * (.35 + .65 * (2 - r));
                check(Math.abs(actual - expected) < .00001, "linear outer grenade falloff");
                check(EntityWeaponProjectile.blastDamage(WeaponKind.T20, 22, r * r) == 22, "full T20 splash");
            }
        }
        EntityWeaponProjectile carrier = allocate(EntityWeaponProjectile.class);
        NBTTagCompound old = new NBTTagCompound();
        old.setInteger("kind", WeaponKind.QLZ04.id);
        old.setInteger("mode", WeaponMode.ALTERNATE);
        old.setFloat("damage", 42);
        carrier.readEntityFromNBT(old);
        NBTTagCompound saved = new NBTTagCompound();
        carrier.writeEntityToNBT(saved);
        check(saved.getFloat("pelletDamage") == 7, "old enchanted shell retains its per-pellet damage");
        carrier.readEntityFromNBT(saved);
        carrier.writeEntityToNBT(saved);
        check(saved.getFloat("pelletDamage") == 7, "no second conversion on reload");
        old.setBoolean("fragment", true);
        old.setFloat("damage", 7);
        carrier.readEntityFromNBT(old);
        carrier.writeEntityToNBT(old);
        check(old.getFloat("damage") == 7, "old loose pellet is already a single hit");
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
        gravity();
        pulses();
        splash();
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
