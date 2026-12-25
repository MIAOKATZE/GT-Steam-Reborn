// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.miaokatzecore.client.camera.WorldCameraHooks;
import com.miaokatze.miaokatzecore.client.camera.WorldCameras;

/** Reconstruct the previous sample lost when vanilla accepts a server position before ticking the player. */
public final class GripInterpolation {

    private static final double EPS = 1e-6;
    private static final double UP = RoyalGravity.lift(1, true), DOWN = RoyalGravity.lift(RoyalGravity.HOLD - 1, true);
    private static EntityPlayer owner;
    private static World world;
    private static double x, y, z, previous = Double.NaN;
    private static boolean landing;

    private GripInterpolation() {}

    static boolean step(double dx, double dy, double dz, boolean impact) {
        return Math.abs(dx) <= EPS && Math.abs(dz) <= EPS
            && (dy < -EPS && dy >= -DOWN - EPS || !impact && dy > EPS && dy <= UP + EPS);
    }

    static void release(EntityPlayer player, boolean impact) {
        if (player != owner) return;
        if (impact) landing = true;
        else clear();
    }

    private static void clear() {
        owner = null;
        world = null;
        previous = Double.NaN;
        landing = false;
    }

    static void tick(Minecraft mc) {
        EntityPlayer p = mc.thePlayer;
        if (p == null || !GravityView.held(p) && !landing) {
            if (owner != null) clear();
            return;
        }
        previous = Double.NaN;
        if (p == owner && world == mc.theWorld
            && p.worldObj == world
            && step(p.posX - x, p.posY - y, p.posZ - z, landing)
            && world.getCollidingBoundingBoxes(
                p,
                p.boundingBox.addCoord(0, y - p.posY, 0)
                    .contract(EPS, EPS, EPS))
                .isEmpty())
            previous = y;
        landing = false;
        owner = p;
        world = mc.theWorld;
        x = p.posX;
        y = p.posY;
        z = p.posZ;
    }

    /** Only the matching vanilla first-person render may use this tick's pair of actual positions. */
    public static double previousY(Minecraft mc) {
        if (Double.isNaN(previous) || owner != mc.thePlayer
            || owner != mc.renderViewEntity
            || world != mc.theWorld
            || !owner.isEntityAlive()
            || owner.isPlayerSleeping()
            || owner.posX != x
            || owner.posY != y
            || owner.posZ != z
            || mc.gameSettings.thirdPersonView != 0
            || mc.gameSettings.debugCamEnable
            || WorldCameras.currentOwnerId() != null
            || WorldCameraHooks.orthographicActive()
            || WorldCameraHooks.frame() != null) return Double.NaN;
        return previous;
    }
}
