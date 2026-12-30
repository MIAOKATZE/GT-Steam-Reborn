// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;

/** Authored teeth and their glow children fly as one hierarchy. The floor renderer reads the same wheel clock. */
public final class RoyalFlight {

    private static final double TAU = 2 * Math.PI;
    private final Vector3d pos = new Vector3d(), localEye = new Vector3d();
    private final float[] opacity = new float[7];
    private final double[] across = new double[7], along = new double[7], level = new double[7];
    private int waiting;
    private final Quaterniond mount = new Quaterniond(), target = new Quaterniond();
    private int slot;
    private double time, distance, floor, yaw, fx, fz, stop;

    /** Reuse the articulated hand rendered for this view, with no second rig evaluation or entity cache. */
    public static boolean finger(EntitySilentKing king, double partial, Vector3d point) {
        BossPose pose = BossPose.recent(king, partial);
        Matrix4d hand = pose == null ? null : pose.observerJoint("palm_-1");
        if (hand == null) return false;
        hand.transformPosition(point.set(-1.58381926, 3.36, -2.32446757));
        point.rotateY(Math.toRadians(180 - king.getHomeYaw()))
            .add(king.posX, king.posY + .68, king.posZ);
        return true;
    }

    public static boolean detached(int slot) {
        return slot == EntitySilentKing.SKILL_ORBIT || slot == EntitySilentKing.SKILL_SEAL
            || slot == EntitySilentKing.SKILL_CROWN
            || slot == EntitySilentKing.SKILL_VERDICT;
    }

    private static double blend(double t, double a, double b) {
        return BossRigMotion.smooth((t - a) / (b - a));
    }

    private static double arc(double t) {
        return Math.sin(Math.PI * Math.max(0, Math.min(1, (t - 96) / 37)));
    }

    public static double wheelX(double t) {
        if (t < 58) return -3 - (RoyalTechniques.PASS - 3) * blend(t, 36, 58);
        if (t <= 96) return RoyalTechniques.wheelX(t);
        return RoyalTechniques.PASS - (RoyalTechniques.PASS - 2.5) * blend(t, 96, 133) + 2.7 * arc(t);
    }

    public static double wheelY(double t) {
        return 8.1 - 6.18 * blend(t, 36, 58) + 4.7 * blend(t, 96, 133) + 5 * arc(t);
    }

    /** Longitudinal offset from the locked target, not the throne. */
    public static double wheelZ(double t, double distance) {
        double home = 1 - blend(t, 36, 58);
        return (5 - distance) * home + (4.4 - distance) * blend(t, 96, 133);
    }

    public static double tilt(double t) {
        return .6 + .47 * blend(t, 36, 58) - .95 * blend(t, 96, 133) + .09 * Math.sin(t * .15);
    }

    public static double spin(double t) {
        if (t < 58) return (t - 58) * (.07 + .24 * blend(t, 36, 58));
        if (t <= 96) return (t - 58) * .31;
        return 11.78 + .31 * (t - 96) * (1 - .5 * blend(t, 96, 133));
    }

    /** Project each immutable lock onto the original cast basis, shared with the floor and swept-tip trails. */
    void track(EntitySilentKing king) {
        double x = king.getGravityX(), z = king.getGravityZ();
        double dx = x - king.posX, dz = z - king.posZ, range = Math.hypot(dx, dz);
        double ux = range > .001 ? dx / range : -Math.sin(Math.toRadians(king.getHomeYaw()));
        double uz = range > .001 ? dz / range : Math.cos(Math.toRadians(king.getHomeYaw()));
        waiting = 0;
        for (int i = 0; i < 7; ++i) {
            CombatGeometry mark = king.nail(i);
            if (mark == null) {
                waiting |= 1 << i;
                continue;
            }
            project(i, mark.x - x, mark.y - king.getGravityY(), mark.z - z, ux, uz);
        }
    }

    void project(int i, double x, double y, double z, double forwardX, double forwardZ) {
        across[i] = x * forwardZ - z * forwardX;
        along[i] = x * forwardX + z * forwardZ;
        level[i] = y;
    }

    /** The final tooth leaves the ground last. Geometry and residual embers use the same stagger. */
    static double nailRelease(int i, double tick) {
        int start = RoyalTechniques.impact(EntitySilentKing.SKILL_SEAL, 6) + 11 + i;
        return blend(tick, start, start + 15);
    }

    boolean locked(int i) {
        return (waiting & 1 << i) == 0;
    }

    double nailX(int i) {
        return across[i];
    }

    double nailY(int i) {
        return level[i];
    }

    double nailZ(int i) {
        return along[i];
    }

    void sample(int id, double t, double localX, double localZ, double y) {
        slot = id;
        time = t;
        floor = y;
        distance = Math.hypot(localX, localZ);
        fx = distance < .001 ? 0 : localX / distance;
        fz = distance < .001 ? -1 : localZ / distance;
        yaw = Math.atan2(-fx, -fz);
        stop = switch (slot) {
            case EntitySilentKing.SKILL_ORBIT -> 135;
            case EntitySilentKing.SKILL_SEAL -> 162;
            case EntitySilentKing.SKILL_CROWN -> 154;
            default -> 218;
        };
    }

    /** Replace only this pivot's absolute frame. Children keep their own authored local transforms. */
    float opacity(String group) {
        int index = group.length() >= 7 && group.startsWith("crown_") ? group.charAt(6) - '0' : -1;
        return index >= 0 && index < opacity.length ? opacity[index] : 1;
    }

    void pose(int i, Matrix4d pivot, Vector3d eye) {
        opacity[i] = 1;
        int v = i - 3;
        double t = time, from = 2 * (3 - Math.abs(v));
        double back = RoyalTechniques.length(slot) - (slot == EntitySilentKing.SKILL_VERDICT ? 49 : 3);
        double free = blend(t, from, from + 21) * (1 - blend(t, stop + Math.abs(v), back));
        if (free <= 0) return;
        double x, y, z, roll, pitch = 0, width = 1, height = 1, ready;
        switch (slot) {
            case EntitySilentKing.SKILL_ORBIT -> {
                roll = spin(t) + TAU * i / 7;
                pitch = tilt(t);
                x = wheelX(t) + 1.98 * Math.sin(roll);
                y = floor + wheelY(t) + 1.98 * Math.cos(roll) * Math.cos(pitch);
                z = distance + wheelZ(t, distance) - 1.98 * Math.cos(roll) * Math.sin(pitch);
                width = 1.09 + .085 * Math.pow(Math.sin(t * .19), 2);
                ready = 42;
            }
            case EntitySilentKing.SKILL_SEAL -> {
                double contact = RoyalTechniques.impact(slot, i);
                double land = Math.max(0, Math.min(1, (t - contact + 9) / 9));
                double aim = locked(i) ? blend(t, RoyalTechniques.warning(slot, i), contact - 9) : 0;
                double release = nailRelease(i, t);
                double high = 11.9 - .16 * v * v + .5 * Math.sin(t * .06 + i) + 2.4 * Math.sin(Math.PI * aim);
                // Unfired teeth hang above the throne. A released tooth fans out only after leaving the ground.
                double locked = aim * (1 - release);
                x = 2.1 * v * (1 - locked) + across[i] * locked;
                z = (4.8 + .22 * v * v) * (1 - locked) + (distance + along[i]) * locked;
                y = floor + high + (level[i] + (2.49 - high) * land * land) * locked;
                roll = Math.PI + .21 * Math.sin(t * .07 + i) * (1 - aim) + .39 * Math.sin(aim * Math.PI);
                // Splay spent pins about their buried tips so stationary players still see seven distinct shafts.
                double tilt = .38 * blend(t, contact + 1, contact + 10) * locked;
                if (tilt > 0) {
                    double angle = TAU * i / 7;
                    double u = Math.tan(tilt) * Math.cos(angle), w = Math.tan(tilt) * Math.sin(angle);
                    x += 2.49 * u;
                    z += 2.49 * w;
                    // In the -Z authored frame the rotated +Y axis must point back toward the buried end.
                    roll += Math.atan2(u, Math.hypot(1, w));
                    pitch = -Math.atan(w);
                }
                width = 1.57;
                height = 1.58;
                ready = 43;
            }
            case EntitySilentKing.SKILL_CROWN -> {
                double a = TAU * i / 7 + Math.min(104, t) * .059;
                double r = 5 - .92 * blend(t, 67, 104);
                roll = a + Math.PI * blend(t, 75, 102);
                pitch = .89;
                x = r * Math.sin(a);
                y = floor + 9.2 + r * Math.cos(a) * Math.cos(pitch);
                z = distance - r * Math.cos(a) * Math.sin(pitch);
                width = 1.22;
                ready = 58;
            }
            default -> {
                double glide = blend(t, 126, 196);
                x = -v * (1.8 - .64 * glide);
                y = 13.65 + 1.1 * glide - .22 * v * v;
                z = 1.16 + .22 * v * v;
                roll = -.31 * v;
                width = 1.48;
                ready = 58;
            }
        }
        double gather = blend(t, 17 + from * .58, ready) * (1 - blend(t, stop - 4, stop + 18));
        double wx = 1.48 * v * (1 - gather) + (fx * z + fz * x) * gather;
        double wy = (12.83 - .39 * Math.abs(v)) * (1 - gather) + y * gather;
        double wz = -(2.26 + .08 * v * v) * (1 - gather) + (fz * z - fx * x) * gather;
        pos.set(pivot.m30(), pivot.m31(), pivot.m32());
        pos.add((wx - pos.x) * free, (wy - pos.y) * free, (wz - pos.z) * free);
        // Unwrap a complete wheel revolution while free. Never slerp across the antipode of a spinning tooth.
        double reference = slot == EntitySilentKing.SKILL_ORBIT ? spin(stop - 4) + TAU * i / 7 : roll;
        double cycles = t < stop - 4 ? (i >= 4 ? 1 : 0) : Math.rint(reference / TAU);
        double spin = -.21 * v * (1 - gather) + (roll - TAU * cycles) * gather;
        target.identity()
            .rotateY(yaw * gather)
            .rotateX(pitch * gather)
            .rotateZ(spin);
        if (free < 1) {
            pivot.getNormalizedRotation(mount);
            mount.slerp(target, free, target)
                .normalize();
        }
        double scale = 1 + (width - 1) * free * gather;
        double length = scale * (1 + (height - 1) * free * gather);
        pivot.translation(pos)
            .rotate(target)
            .scale(scale, length, scale);
        // All seven teeth share the same envelope, including the luminous tip. Test it in metres
        // along the rotated axes, so growing the nail does not enlarge the camera's fade distance.
        if (pos.distanceSquared(eye) > 36) return;
        target.conjugate()
            .transform(
                localEye.set(eye)
                    .sub(pos));
        double side = Math.abs(localEye.x) - .25 * scale;
        double end = Math.max(-localEye.y - 1.14 * length, localEye.y - 1.8 * length);
        double face = Math.max(-localEye.z - .63 * scale, localEye.z - .5 * scale);
        opacity[i] = (float) blend(Math.max(side, Math.max(end, face)), .06, .84);
    }
}
