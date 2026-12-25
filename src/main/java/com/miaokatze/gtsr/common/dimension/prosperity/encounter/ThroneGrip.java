// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;

/**
 * One server-side catch. Sample from the original feet so neither client motion nor a low ceiling accumulates drift.
 */
final class ThroneGrip {

    final int sequence;
    private double x, y, z;

    ThroneGrip(EntityPlayer player, int sequence) {
        this.sequence = sequence;
        x = player.posX;
        y = player.posY;
        z = player.posZ;
    }

    void relocate(EntityPlayer player) {
        x = player.posX;
        z = player.posZ;
        // A horizontal blink at the apex must not stack a second lift on top of the first one.
        y = CombatGeometry.groundY(player.worldObj, x, player.posY, z);
    }

    // Allow the full vertical trajectory plus ordinary input. A blink across the court changes the column.
    boolean nearby(EntityPlayer player) {
        double dx = player.posX - x, dz = player.posZ - z;
        return dx * dx + dz * dz <= 4 && Math.abs(player.posY - y) <= 6;
    }

    void move(EntityPlayer player, double lift, boolean release) {
        boolean connected = player instanceof EntityPlayerMP
            && ((EntityPlayerMP) player).playerNetServerHandler != null;
        if (player.ridingEntity != null && connected) player.mountEntity(null);
        ArenaFlight.ground(player.capabilities);
        player.motionX = player.motionY = player.motionZ = 0;
        player.fallDistance = 0;
        if (release || lift == 0) player.velocityChanged = true;

        double dx = x - player.posX, dz = z - player.posZ;
        double dy = Math.min(y + lift - player.posY, player.worldObj.getActualHeight() - player.boundingBox.maxY);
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
    }
}
