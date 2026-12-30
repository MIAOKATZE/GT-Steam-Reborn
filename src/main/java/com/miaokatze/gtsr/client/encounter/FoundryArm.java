// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Pin the authored ram to an arena coordinate, with two sliding sleeves and a rigid striking face. */
final class FoundryArm {

    /** Bind-space bounds of the four rigid pieces. Read only their own corners, once when loading the mesh. */
    static final class Shell {

        final String bone;
        final boolean left;
        private final Vector3d low = new Vector3d(Double.POSITIVE_INFINITY);
        private final Vector3d high = new Vector3d(Double.NEGATIVE_INFINITY);

        Shell(RigMeshData mesh, String bone) {
            this.bone = bone;
            left = bone.endsWith("_l");
            double[] v = mesh.positions();
            int[] indices = mesh.groups()
                .get(bone);
            for (int i = 0; i < indices.length; i += 2) {
                int j = 3 * indices[i];
                low.set(Math.min(low.x, v[j]), Math.min(low.y, v[j + 1]), Math.min(low.z, v[j + 2]));
                high.set(Math.max(high.x, v[j]), Math.max(high.y, v[j + 1]), Math.max(high.z, v[j + 2]));
            }
        }

        /** Return to rig space before measuring the gap: the telescoping forearm has non-uniform scale. */
        double gap(Matrix4d world, Vector3d eye, Matrix4d inverse, Vector3d closest) {
            world.invertAffine(inverse)
                .transformPosition(eye, closest);
            closest.max(low)
                .min(high);
            return world.transformPosition(closest)
                .distance(eye);
        }
    }

    static Shell[] shells(RigMeshData mesh) {
        return mesh.groups()
            .keySet()
            .stream()
            .filter(name -> switch (name) {
            case "forearm_l", "hand_l", "breaker_l", "ram_l", "forearm_r", "hand_r", "breaker_r", "ram_r" -> true;
            default -> false;
            })
            .map(name -> new Shell(mesh, name))
            .toArray(Shell[]::new);
    }

    private final Vector3d hand = new Vector3d(), elbow = new Vector3d(), upper = new Vector3d();
    private final Vector3d pivot = new Vector3d(), axis = new Vector3d(), normal = new Vector3d();
    private final Quaterniond turn = new Quaterniond();
    private double yaw, pitch, bank, hook;
    private boolean swinging;
    boolean active, detached;

    void target(double x, double y, double z, double yaw, double pitch, double bank) {
        // The encounter renderer turns the rig 180 degrees around Y. The floor and beam use +Z forward.
        hand.set(-x, y, -z);
        this.yaw = yaw;
        this.pitch = pitch;
        this.bank = bank;
        swinging = false;
        active = true;
    }

    /** The hands leave their guard independently as the next wind-up takes over. */
    void unlock(int side, double weight) {
        if (weight <= 0) return;
        if (!active) target(4.94 * side, 3.24, .26, 0, 0, 0);
        hand.set(
            hand.x + (-3 * side - hand.x) * weight,
            hand.y + (7.63 - hand.y) * weight,
            hand.z + (-5.68 - hand.z) * weight);
        yaw += (-side * Math.PI * .5 - yaw) * weight;
        pitch *= 1 - weight;
        bank *= 1 - weight;
    }

    void detach(double hook) {
        detached = true;
        this.hook = hook;
    }

    /** Turn the severed sleeve with the striking head, so the cable stays on the inboard socket. */
    void swing(double hook) {
        detach(hook);
        swinging = true;
    }

    boolean anchors(Vector3d root, Vector3d end) {
        if (!active || !detached) return false;
        root.set(upper);
        end.set(elbow);
        return true;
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
            // Only the left forearm and its tooling leave the chassis.
            upper.set(pivot)
                .add(1.11, -2.88, -1.06);
            if (swinging) {
                upper.y = Math.max(1.2, upper.y);
                elbow.set(-.64 * (1 - hook), 2.83 - 2.51 * hook, 1.46 + 1.25 * hook)
                    .rotateY(yaw)
                    .add(hand);
            } else elbow.set(hand)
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
