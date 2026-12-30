// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import net.minecraft.entity.player.EntityPlayer;

/** Drive from the locked tooling, even when the chassis has moved away from the mark. */
final class FoundryImpact {

    private FoundryImpact() {}

    static void apply(EntityPlayer p, CombatGeometry g, int skill, int beat, double forwardX, double forwardZ) {
        double dx = p.posX - g.x, dz = p.posZ - g.z;
        double force = .6, lift = .25;
        if (skill == 2) {
            // The shoulder carries a glancing hit out to the side instead of dragging it behind the machine.
            double side = (dz * forwardX - dx * forwardZ) / FoundryClock.SHOULDER;
            dx = forwardX - forwardZ * side;
            dz = forwardZ + forwardX * side;
            force = 1.1;
            lift = .18;
        } else if (skill == 4 || skill == 10 || skill == FoundryClock.SUNDER) {
            double side = dx * forwardZ - dz * forwardX;
            // Closing dies push to the seam. The two flat impacts shed victims away from the centreline.
            double sign = (side > 0 ? 1 : -1) * (skill == 4 ? -1 : 1);
            dx = forwardZ * sign;
            dz = -forwardX * sign;
            force = skill == 4 ? 1.3 : skill == 10 ? .85 : .58;
            lift = .12;
        } else if (skill == FoundryClock.TOW && beat == 0) {
            force = 1.34;
            lift = .42;
        } else if (skill == 8 || skill == FoundryClock.TOW) {
            // Velocity at the severed wrist is tangential, not along the cable.
            double tangent = dz;
            dz = -dx;
            dx = tangent;
            force = 1.14;
            lift = .18;
        } else if (skill == 5) {
            force = .88;
            lift = .15;
        }
        double length = Math.hypot(dx, dz);
        if (length < .001) {
            dx = forwardX;
            dz = forwardZ;
            length = 1;
        }
        // A vanilla mob hit can already have given the player a radial kick. Retain some player momentum,
        // but make the contact normal dominate it. Movement and wall collisions remain native.
        p.motionX = p.motionX * .35 + dx * force / length;
        p.motionZ = p.motionZ * .35 + dz * force / length;
        p.motionY = Math.max(p.motionY, lift);
        p.velocityChanged = true;
    }
}
