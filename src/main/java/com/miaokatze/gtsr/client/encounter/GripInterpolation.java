// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.miaokatzecore.client.camera.WorldCameraHooks;
import com.miaokatze.miaokatzecore.client.camera.WorldCameras;

/** Reconstruct the previous sample lost when vanilla accepts a server position before ticking the player. */
public final class GripInterpolation {

    private static final double EPS = 1e-6;
    private static final double UP = RoyalGravity.lift(5) - RoyalGravity.lift(4);
    private static final double DOWN = RoyalGravity.lift(RoyalGravity.HOLD - 1);
    private static EntityPlayer owner;
    private static World world;
    private static double x, y, z;
    private static Vec3 previous;
    private static boolean landing, prison;

    private GripInterpolation() {}

    static boolean step(double dx, double dy, double dz, boolean impact, boolean gathering) {
        double horizontal = dx * dx + dz * dz;
        if (!(horizontal <= (gathering ? .25 * .25 : EPS * EPS))) return false;
        return dy < -EPS && dy >= -DOWN - EPS
            || !impact && dy <= UP + EPS && (dy > EPS || gathering && horizontal > EPS * EPS && dy >= -EPS);
    }

    static void release(EntityPlayer player, boolean impact) {
        if (player != owner) return;
        if (impact) landing = true;
        else clear();
    }

    private static void clear() {
        owner = null;
        world = null;
        previous = null;
        landing = prison = false;
    }

    static void tick(Minecraft mc) {
        EntityPlayer p = mc.thePlayer;
        if (p == null || !GravityView.held(p) && !landing) {
            if (owner != null) clear();
            return;
        }
        previous = null;
        if (!landing) prison = GravityView.gathered(p);
        if (p == owner && world == mc.theWorld
            && p.worldObj == world
            && step(p.posX - x, p.posY - y, p.posZ - z, landing, prison)
            && world.getCollidingBoundingBoxes(
                p,
                p.boundingBox.addCoord(x - p.posX, y - p.posY, z - p.posZ)
                    .contract(EPS, EPS, EPS))
                .isEmpty())
            previous = Vec3.createVectorHelper(x, y, z);
        landing = false;
        owner = p;
        world = mc.theWorld;
        x = p.posX;
        y = p.posY;
        z = p.posZ;
    }

    /** Use the same sample for the first person, F5 body and the world. Leave detached cameras alone. */
    public static Vec3 previous(Minecraft mc) {
        if (previous == null || owner != mc.thePlayer
            || owner != mc.renderViewEntity
            || world != mc.theWorld
            || !owner.isEntityAlive()
            || owner.isPlayerSleeping()
            || owner.posX != x
            || owner.posY != y
            || owner.posZ != z
            || mc.gameSettings.debugCamEnable
            || WorldCameras.currentOwnerId() != null
            || WorldCameraHooks.orthographicActive()
            || WorldCameraHooks.frame() != null) return null;
        return previous;
    }
}
