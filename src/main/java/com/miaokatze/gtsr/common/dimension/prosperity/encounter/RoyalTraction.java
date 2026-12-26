// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;

/** A single axis is fixed at contact. The next warning can already point in the opposite direction. */
final class RoyalTraction {

    private static final double[] STEPS = { 1, 1.8, 2.4, 2.2, 1.7, .9 };
    static final int DURATION = STEPS.length;

    private final int x, y, z;
    private final double limit;
    private int age, liftedAt;
    private double liftedY;

    RoyalTraction(EntityPlayer player, int direction) {
        x = direction == 2 ? -1 : direction == 3 ? 1 : 0;
        y = direction == 1 ? 1 : 0;
        z = direction == 4 ? -1 : direction == 5 ? 1 : 0;
        limit = projection(player) + 10;
    }

    private double projection(EntityPlayer p) {
        return p.posX * x + p.posY * y + p.posZ * z;
    }

    boolean finished() {
        return age == DURATION;
    }

    /** A ten-block fall takes about 17 ticks. Allow a short delay for the last vanilla position correction. */
    boolean descending(EntityPlayer p, int tick) {
        int elapsed = tick - liftedAt;
        return elapsed < 24 && p.posY <= liftedY + .125
            && p.ridingEntity == null
            && (elapsed <= 2 || !p.capabilities.isFlying && !p.onGround);
    }

    /** Returns true only for a collision, never for reaching the endpoint under the player's own power. */
    boolean slide(EntityPlayer p, EntitySilentKing king, int tick) {
        double distance = Math.min(STEPS[age++], limit - projection(p));
        if (distance <= 1e-6) {
            age = DURATION;
            return false;
        }
        // Each court cross section is continuous on either axis. Trim the forced step before sweeping for
        // real walls, so an open stair at the edge cannot reset the battle or award collision damage.
        if (y == 0 && !king.battlefieldContains(p.posX + x * distance, p.posY, p.posZ + z * distance)) {
            double inside = 0, outside = distance;
            for (int i = 0; i < 16; i++) {
                double d = (inside + outside) * .5;
                if (king.battlefieldContains(p.posX + d * x, p.posY, p.posZ + d * z)) inside = d;
                else outside = d;
            }
            distance = inside;
            age = DURATION;
            if (distance <= 1e-6) return false;
        }
        double dx = x * distance, dy = y * distance, dz = z * distance;
        AxisAlignedBB box = p.boundingBox;
        for (AxisAlignedBB block : p.worldObj.getCollidingBoundingBoxes(p, box.addCoord(dx, dy, dz))) {
            if (x != 0) dx = block.calculateXOffset(box, dx);
            if (y != 0) dy = block.calculateYOffset(box, dy);
            if (z != 0) dz = block.calculateZOffset(box, dz);
        }
        // Preserve all motion perpendicular to the axis, including strafing and ordinary gravity.
        if (x != 0) p.motionX = 0;
        if (y != 0) p.motionY = 0;
        if (z != 0) p.motionZ = 0;
        double travel = dx * x + dy * y + dz * z;
        if (travel > 1e-6) {
            if (p instanceof EntityPlayerMP && ((EntityPlayerMP) p).playerNetServerHandler != null)
                p.setPositionAndUpdate(p.posX + dx, p.posY + dy, p.posZ + dz);
            else p.setPosition(p.posX + dx, p.posY + dy, p.posZ + dz);
            if (y != 0) {
                liftedAt = tick;
                liftedY = p.posY;
            }
        }
        p.velocityChanged = true;
        return travel < distance - 1e-6;
    }
}
