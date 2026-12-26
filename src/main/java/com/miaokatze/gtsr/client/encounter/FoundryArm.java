// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Pin the authored ram to an arena coordinate, with two sliding sleeves and a rigid striking face. */
final class FoundryArm {

    private final Vector3d hand = new Vector3d(), elbow = new Vector3d(), upper = new Vector3d();
    private final Vector3d pivot = new Vector3d(), axis = new Vector3d(), normal = new Vector3d();
    private final Quaterniond turn = new Quaterniond();
    private double yaw, pitch, bank, hook;
    boolean active, detached;

    void target(double x, double y, double z, double yaw, double pitch, double bank) {
        // The encounter renderer turns the rig 180 degrees around Y. The floor and beam use +Z forward.
        hand.set(-x, y, -z);
        this.yaw = yaw;
        this.pitch = pitch;
        this.bank = bank;
        active = true;
    }

    void detach(double hook) {
        detached = true;
        this.hook = hook;
    }

    void arm(Matrix4d parent, Matrix4d out, int side, double floor) {
        hand.y = Math.max(floor, hand.y);
        parent.getTranslation(pivot);
        axis.set(hand)
            .sub(pivot);
        double length = Math.max(.01, axis.length());
        axis.div(length);
        normal.set(side, 0, .39);
        normal.fma(-normal.dot(axis), axis)
            .normalize();
        double bow = Math.sqrt(Math.max(0, 3.37 * 3.37 - .25 * length * length)) + .51;
        elbow.set(pivot)
            .fma(.47 * length, axis)
            .fma(bow, normal);
        if (detached) {
            // During the extraction the broken left forearm leaves the upper arm on the chassis.
            upper.set(pivot)
                .add(1.11, -2.88, -1.06);
            elbow.set(hand)
                .add(-.64, 2.83 - 2.51 * hook, 1.46);
        } else upper.set(elbow);
        sleeve(parent, out, pivot, upper, side, 3.4, .10);
    }

    void forearm(Matrix4d parent, Matrix4d out, int side) {
        sleeve(parent, out, elbow, hand, side, 3.8, .20);
    }

    void wrist(Matrix4d parent, Matrix4d out) {
        out.set(parent)
            .invertAffine()
            .translate(hand)
            .rotateYXZ(yaw, pitch, bank);
    }

    private void sleeve(Matrix4d parent, Matrix4d out, Vector3d start, Vector3d end, int side, double span,
        double inset) {
        axis.set(end)
            .sub(start);
        double extension = Math.sqrt(Math.max(.01, axis.lengthSquared() - .13 * .13 - inset * inset)) / span;
        turn.rotationTo(side * .13, -span * extension, -inset, axis.x, axis.y, axis.z);
        out.set(parent)
            .invertAffine()
            .translate(start)
            .rotate(turn)
            .scale(1, extension, 1);
    }
}
