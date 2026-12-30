// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoCombatProjectile;

/**
 * One server-side catch. Sample from the original feet so neither client motion nor a low ceiling accumulates drift.
 */
final class ThroneGrip {

    final int sequence;
    private double x, y, z, toX, toZ, floor, lastX, lastY, lastZ;

    /** Choose stairs instead of a lift when the intended player's column is already obstructed. */
    static boolean clearAbove(EntityPlayer player) {
        AxisAlignedBB column = player.boundingBox.addCoord(0, RoyalGravity.HEIGHT, 0);
        return EchoCombatProjectile.loaded(player.worldObj, column.minX, column.minZ, column.maxX, column.maxZ)
            && player.worldObj.getCollidingBoundingBoxes(player, column)
                .isEmpty();
    }

    ThroneGrip(EntityPlayer player, int sequence) {
        this.sequence = sequence;
        lastX = toX = x = player.posX;
        lastY = floor = y = player.posY;
        lastZ = toZ = z = player.posZ;
    }

    /** Keep a little of each player's initial separation inside the hollow core. */
    void gatherAt(CombatGeometry disk) {
        toX = disk.x + (x - disk.x) * .16;
        toZ = disk.z + (z - disk.z) * .16;
        floor = disk.y;
    }

    void relocate(EntityPlayer player, double ground) {
        lastX = toX = x = player.posX;
        lastY = player.posY;
        lastZ = toZ = z = player.posZ;
        floor = y = ground;
    }

    boolean sameColumn(EntityPlayer player) {
        double dx = player.posX - lastX, dz = player.posZ - lastZ;
        return dx * dx + dz * dz <= 4;
    }

    /** Compare against the last collision-resolved feet, including a hold clipped by a low ceiling. */
    boolean atHeight(EntityPlayer player) {
        return Math.abs(player.posY - lastY) <= 1;
    }

    /** Lower only our last airborne pose. Never recall a rescue, issue S08, or guess the floor over a void. */
    void landOffline(EntityPlayerMP player) {
        if (Math.abs(player.posX - lastX) > .125 || Math.abs(player.posZ - lastZ) > .125
            || Math.abs(player.posY - lastY) > .25) return;
        AxisAlignedBB body = player.boundingBox;
        if (!EchoCombatProjectile.loaded(player.worldObj, body.minX, body.minZ, body.maxX, body.maxZ)) return;
        double sweep = Math.min(0, floor - player.posY) - 8, dy = sweep;
        // Only terrain can support the saved position. A passing boat or another player may be gone at login.
        for (AxisAlignedBB block : player.worldObj.func_147461_a(body.addCoord(0, sweep, 0)))
            dy = block.calculateYOffset(body, dy);
        if (dy == sweep) return;
        AxisAlignedBB destination = body.getOffsetBoundingBox(0, dy, 0);
        if (!player.worldObj.getCollidingBoundingBoxes(player, destination)
            .isEmpty() || player.worldObj.isAnyLiquid(destination)) return;
        player.setPosition(player.posX, player.posY + dy, player.posZ);
        player.motionX = player.motionY = player.motionZ = 0;
        player.fallDistance = 0;
        player.onGround = true;
    }

    void move(EntityPlayer player, int tick, boolean release) {
        boolean prison = (sequence & 31) == RoyalGravity.PRISON_SLOT;
        double progress = prison ? RoyalGravity.gather(tick) : 0;
        double centre = player.height * .5;
        double aimY = prison ? floor + RoyalGravity.verdictHeight(tick, centre) - centre + (y - floor) * (1 - progress)
            : y + RoyalGravity.lift(tick - RoyalGravity.FIRST);
        boolean connected = player instanceof EntityPlayerMP
            && ((EntityPlayerMP) player).playerNetServerHandler != null;
        if (player.ridingEntity != null && connected) player.mountEntity(null);
        ArenaFlight.ground(player.capabilities);
        if (!release && connected) ArenaFlight.suspended(player);
        player.motionX = player.motionY = player.motionZ = 0;
        player.fallDistance = 0;
        if (release || tick == (prison ? RoyalGravity.GATHER : RoyalGravity.FIRST)) player.velocityChanged = true;

        double dx = release ? 0 : x + (toX - x) * progress - player.posX;
        double dz = release ? 0 : z + (toZ - z) * progress - player.posZ;
        double dy = Math
            .min((release ? floor : aimY) - player.posY, player.worldObj.getActualHeight() - player.boundingBox.maxY);
        if (!release && dx * dx + dy * dy + dz * dz < 1e-12) return;

        // Resolve horizontal corrections first, then sweep the whole body up or down in that column.
        // On release find the first floor even for a jumping victim. Never force them down into a void.
        double sweep = release ? Math.min(0, dy) - 8 : dy;
        AxisAlignedBB box = player.boundingBox.copy();
        List<AxisAlignedBB> obstacles = player.worldObj.getCollidingBoundingBoxes(player, box.addCoord(dx, sweep, dz));
        for (AxisAlignedBB obstacle : obstacles) dx = obstacle.calculateXOffset(box, dx);
        box.offset(dx, 0, 0);
        for (AxisAlignedBB obstacle : obstacles) dz = obstacle.calculateZOffset(box, dz);
        box.offset(0, 0, dz);
        double clipped = sweep;
        for (AxisAlignedBB obstacle : obstacles) clipped = obstacle.calculateYOffset(box, clipped);
        if (release && clipped == sweep) clipped = Math.min(0, dy);
        if (dx * dx + clipped * clipped + dz * dz < 1e-12) return;
        if (connected) player.setPositionAndUpdate(player.posX + dx, player.posY + clipped, player.posZ + dz);
        else player.setPosition(player.posX + dx, player.posY + clipped, player.posZ + dz);
        lastX = player.posX;
        lastY = player.posY;
        lastZ = player.posZ;
    }
}
