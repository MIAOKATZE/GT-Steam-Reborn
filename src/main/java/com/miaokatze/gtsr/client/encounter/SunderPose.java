// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector3d;

/** One local-space transform for the two wrists and all five pieces of the same steel beam. */
public final class SunderPose {

    public final double x, y, z;
    public final double seamX, seamY, seamZ, pickX, pickY, pickZ;
    public final double swing, carry, swivel, catchQ, raised, recover;
    public final Matrix4dc frame;

    public static SunderPose at(double tick) {
        return new SunderPose(tick);
    }

    private SunderPose(double t) {
        double grab = ramp(t, 28, 55);
        swivel = ramp(t, 59, 87);
        carry = ramp(t, 63, 86);
        swing = Math.pow(unit(t, 94, 108), 2.61);
        catchQ = pulse(t, 55, 71);
        raised = ramp(t, 0, 52) * (1 - ramp(t, 128, 167));
        recover = ramp(t, 124, 168);
        x = -2.12 + 5.54 * grab - 3.42 * swing;
        y = -4.42 + 5.26 * ramp(t, 24, 34)
            - .47 * pulse(t, 34, 39)
            + 16.01 * ramp(t, 38, 55)
            - 5.89 * catchQ
            + 4.21 * carry
            - 19.61 * swing
            + .36 * pulse(t, 108, 114);
        z = 4.83 - 5.36 * grab + .53 * swing;
        // Local X runs along the girder. After the strike it points down the lane, local Z points into the floor.
        frame = new Matrix4d().translation(x, y, z)
            .rotateX(-.85 * carry * (1 - swing))
            .rotateZ(
                -.14 * (1 - ramp(t, 31, 45)) + .34 * ramp(t, 34, 50) * (1 - ramp(t, 93, 108))
                    + Math.PI * .5 * ramp(t, 93, 108))
            .rotateY(.17 * (1 - swivel) - Math.PI * .5 * swivel - .33 * pulse(t, 32, 57) + .37 * pulse(t, 54, 84));
        Vector3d grip = new Vector3d(-1.7, -2.38, 0).mulPosition(frame);
        seamX = grip.x;
        seamY = grip.y;
        seamZ = grip.z;
        grip.set(1, -2.96, 0)
            .mulPosition(frame);
        pickX = grip.x;
        pickY = grip.y;
        pickZ = grip.z;
    }

    private static double unit(double t, double start, double end) {
        return Math.max(0, Math.min(1, (t - start) / (end - start)));
    }

    private static double ramp(double t, double start, double end) {
        double u = unit(t, start, end);
        return u * u * (3 - 2 * u);
    }

    private static double pulse(double t, double start, double end) {
        return Math.sin(Math.PI * unit(t, start, end));
    }
}
