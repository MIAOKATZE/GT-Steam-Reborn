// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import net.minecraft.entity.player.EntityPlayer;

/** Drive from the locked tooling, even when the chassis has moved away from the mark. */
final class FoundryImpact {

    private FoundryImpact() {}

    static void apply(EntityPlayer p, CombatGeometry g, int skill, int beat, int inward, double forwardX,
        double forwardZ) {
        double dx = p.posX - g.x, dz = p.posZ - g.z;
        double force = .6, lift = .25;
        if (skill == 2) {
            // The shoulder carries a glancing hit out to the side instead of dragging it behind the machine.
            double side = (dz * forwardX - dx * forwardZ) / FoundryClock.SHOULDER;
            dx = forwardX - forwardZ * side;
            dz = forwardZ + forwardX * side;
            force = 1.1;
            lift = .18;
        } else if (g.shape == CombatGeometry.CONE) {
            dx = g.tx - g.x;
            dz = g.tz - g.z;
            force = 1.3;
        } else if (g.shape == CombatGeometry.LINE) {
            double ax = g.tx - g.x, az = g.tz - g.z;
            if (skill == 7 && beat != 1) {
                // The return jet has reversed endpoints. Its transverse cut sheds victims to either side.
                dx = ax;
                dz = az;
                force = .84;
            } else {
                // Opposing jaws close towards the seam. A centre cut pushes out onto the cooled metal.
                double side = inward != 0 ? inward : dz * ax - dx * az;
                double sign = side < 0 ? -1 : 1;
                dx = -az * sign;
                dz = ax * sign;
                force = skill == 4 ? 1.3 : skill == 10 ? .85 : .58;
            }
            lift = .12;
        } else if (skill == 9 || skill == 5 || skill == 10) {
            // Closing pressure draws only a short distance. The central piston blows back out of the die.
            force = g.shape == CombatGeometry.RING ? -.38 : .88;
            lift = force < 0 ? .03 : .31;
        } else if (skill == 3) {
            force = .46 + .08 * beat;
            lift = .29;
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
