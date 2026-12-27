// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.BossRigMotion.smooth;
import static java.lang.Math.toRadians;

import java.util.Arrays;

import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;

/** DC-08. Pressure moves from the lower sac into one valve or one pair of wing roots at a time. */
final class HiveMotion {

    private final Matrix4d inverse = new Matrix4d();
    private final Vector3d tip = new Vector3d(), point = new Vector3d();
    private final Quaterniond resting = new Quaterniond(), aiming = new Quaterniond();
    private static final double[] X = { 0, .8660254, .8660254, 0, -.8660254, -.8660254 };
    private static final double[] Z = { -1, -.5, .5, 1, .5, -.5 };
    private final double[] valve = new double[18], fan = new double[6], sweep = new double[6];
    private int skill;
    private double tick, breath, open, wake, collapse, fold, pin, load, kick, heave, tilt, twist, nod, jaw, throat,
        vent;

    private static double pulse(double t, double before, double after) {
        return smooth(1 + t / before) * smooth(1 - t / after);
    }

    void sample(String clip, int skill, double tick, int phase, int voices, double exposure) {
        this.skill = skill;
        this.tick = tick;
        Arrays.fill(valve, 0);
        Arrays.fill(fan, 0);
        Arrays.fill(sweep, 0);
        pin = load = kick = heave = tilt = twist = nod = jaw = throat = vent = 0;
        wake = "spawn".equals(clip) ? smooth((tick - 46) / 43) : 1;
        collapse = skill < 0 ? smooth((tick - 19) / 63) : 0;
        open = smooth(exposure / 6) * smooth((HiveClock.EXPOSED - exposure) / 7);
        fold = Math.max(open, collapse);
        breath = wake * (1 - collapse) * (.5 + .5 * Math.sin(tick * .163));
        if (skill < 0) {
            vent = pulse(tick - 9, 9, 17);
            jaw = .7 * vent;
            return;
        }

        if (voices > 0) {
            // A continuous chorus rides on top of the next attack. No gate stands in for an individual child.
            for (int i = 0; i < valve.length; i++) {
                double tremor = .5 + .5 * Math.cos(tick * .36 + i % 6 * Math.PI / 3 - i / 6 * .82);
                valve[i] = .34 + .53 * tremor;
            }
            vent = .46 + .26 * Math.sin(tick * .26);
        }
        if (skill == 0) {
            if (wake < 1) {
                for (int i = 0; i < valve.length; i++)
                    valve[i] = .68 * pulse(tick - 58 - (2 - i / 6) * 7 - i % 6, 6, 8);
                vent = pulse(tick - 84, 10, 11);
                stroke(1, tick - 83, 31, 18);
                stroke(-1, tick - 86, 31, 18);
            }
            return;
        }
        if (skill == HiveClock.SPORE) {
            // One discharge from the mother. The two small sacs rebound from the ground on their own.
            double t = tick - HiveClock.RELEASE;
            load = pulse(t + 4, 12, 5);
            kick = pulse(t - 2, 2, 9);
            heave = .61 * load - .34 * kick;
            nod = 11 * load - 14 * kick;
            stroke(0, t, 32, 22);
            for (int i = 0; i < 3; i++) {
                double pressure = pulse(t + 3 + 3 * i, 6, 4);
                excite(i * 6, pressure);
                excite(i * 6 + 1, .6 * pressure);
                excite(i * 6 + 5, .6 * pressure);
            }
            muzzle(t);
            return;
        }
        for (int i = 0; HiveClock.contact(skill, i) >= 0; i++) {
            int lead = switch (skill) {
                case 4 -> 31;
                case 7 -> 23;
                case 13 -> 8;
                case 14 -> 33;
                default -> 0;
            };
            double t = tick - HiveClock.contact(skill, i) + lead;
            double draw = pulse(t + 5, 15, 5), hit = pulse(t, 4, 8);
            int side = (i & 1) == 0 ? 1 : -1;
            load += draw;
            kick += hit;
            switch (skill) {
                case 1 -> {
                    // Both front rows open for four workers, then one bank per pair.
                    int bank = i == 1 ? 1 : i == 2 ? -1 : 0;
                    for (int n = 0; n < 2; n++) {
                        double release = pulse(t, 14 - 3 * n, 13);
                        if (bank >= 0) excite(6 * n + 1, release);
                        if (bank <= 0) excite(6 * n + 5, release);
                    }
                    heave += .66 * hit - .26 * draw;
                    vent += pulse(t - 2, 6, 10);
                    stroke(bank, t + 4, 39, 14);
                }
                case 3 -> {
                    double pressure = smooth((t + 28) / 26) * smooth((19 - t) / 13);
                    fold = Math.max(fold, .86 * draw);
                    heave += .74 * draw - .83 * hit;
                    vent += pressure;
                    jaw += .88 * pressure;
                    for (int n = 0; n < 6; n++) {
                        excite(12 + n, pressure);
                        excite(6 + n, .72 * pulse(t - 1, 7, 10));
                    }
                    stroke(0, t - 1, 58, -17);
                }
                case 4 -> {
                    int bank = 1 - i;
                    tilt += bank * (10 * draw - 8 * hit);
                    nod += 17 * draw - 12 * hit;
                    heave += .52 * draw - .41 * hit;
                    excite(6 + (bank == 1 ? 1 : bank == 0 ? 0 : 5), pulse(t, 11, 9));
                    stroke(bank, t + 3, 33, 22);
                }
                case 5 -> {
                    double give = smooth((t + 18) / 17) * smooth((162 - t) / 24);
                    heave += .61 * give + .64 * hit;
                    vent += give * (.47 + .29 * Math.cos(t * .14));
                    for (int n = 0; n < 6; n++) valve[6 + n] = give * (.68 + .27 * Math.sin(t * .18 - n));
                    stroke(0, t - 2, 28, -19);
                }
                case 6 -> {
                    double sweep = reach(t);
                    // Local +X is the wing on the queen's left. Lower this shoulder before its tips touch down.
                    tilt -= side * (34 * sweep - 10 * draw);
                    twist += Math.toDegrees(HiveClock.wing(i, t) + side * Math.PI / 2) * sweep;
                    heave -= 1.55 * sweep;
                    stroke(-side, t - 8, 39, 20);
                }
                case 7 -> {
                    for (int n = 0; n < 6; n++) {
                        int cell = 12 + n;
                        valve[cell] = Math.max(valve[cell], pulse(t - n * .4, 10, 10));
                    }
                    heave += .92 * draw - .49 * hit;
                    tilt += side * (7 * draw - 10 * hit);
                    jaw += hit;
                    stroke(0, t + 6, 21, 11);
                }
                case 8 -> {
                    int cell = (i % 3) * 6;
                    excite(cell + 1, pulse(t, 11, 9));
                    excite(cell + 5, pulse(t, 11, 9));
                    twist += side * (12 * draw + 7 * hit);
                    nod += 10 * hit;
                    stroke(side, t + 2, 30, -15);
                }
                case 9 -> {
                    double tension = smooth((t + 28) / 22) * smooth((98 - t) / 11);
                    tilt += 5 * Math.sin(.18 * t) * tension;
                    twist += 12 * Math.cos(.18 * t) * tension;
                    jaw += .82 * tension;
                    throat -= .33 * tension;
                    stroke(1, t, 22, 22);
                    stroke(-1, t, -22, -22);
                }
                case HiveClock.CHORUS -> {
                    double inhale = smooth((t + 40) / 29) * smooth((9 - t) / 9);
                    for (int n = 0; n < 18; n++) valve[n] = Math.max(valve[n], pulse(t, 15 + n / 6 * 8, 16));
                    vent += inhale;
                    heave += .77 * inhale + .54 * hit;
                    nod += 11 * draw - 7 * hit;
                    stroke(0, t + 4, 36, 26);
                }
                case 11 -> {
                    double gate = smooth((t + 23) / 20) * smooth((41 - t) / 12);
                    for (int n = 0; n < 3; n++) valve[n * 6 + (i == 0 ? 1 : 5)] = gate;
                    tilt += 11 * side * gate;
                    heave += .87 * gate - .51 * hit;
                    stroke(side, t, 46, -18);
                }
                case 12 -> {
                    double gate = pulse(t, 18, 16);
                    for (int n = 0; n < 3; n++) for (int k = 1; k <= 5; k++) if (k != 3) {
                        int cell = ((n + i) % 3) * 6 + k;
                        valve[cell] = Math.max(valve[cell], pulse(t - n * 1.3, 15, 17));
                    }
                    heave += .65 * gate + .42 * hit;
                    vent += .67 * gate;
                    stroke(0, t, 37, 26);
                }
                case 13 -> {
                    muzzle(t);
                    for (int n = 1; n < 3; n++) {
                        double open = smooth((t + 21) / 12) * smooth((8 - t) / 8);
                        excite(6 * n + 1, open);
                        excite(6 * n + 5, open);
                    }
                    heave += .31 * draw;
                    stroke(0, t, 19, 30);
                }
                case 14 -> {
                    tilt += side * (11 * draw - 14 * hit);
                    nod -= 15 * draw - 13 * hit;
                    heave += .48 * hit;
                    stroke(-side, t + 3, 39, 13);
                }
            }
        }
    }

    private void excite(int index, double amount) {
        valve[index] = Math.max(valve[index], amount);
    }

    private static double reach(double t) {
        return smooth((t + 16) / 16) * smooth((32 - t) / 14);
    }

    private void muzzle(double t) {
        double inhale = pulse(t + 3, 7, 3), recoil = pulse(t - 1.8, 1.8, 5.2);
        pin += smooth((t + 7) / 4) * smooth((5 - t) / 3);
        jaw += pulse(t, 6, 5);
        throat += .61 * inhale + .84 * recoil;
        vent += recoil;
        heave += .28 * recoil;
        nod -= 7 * recoil;
    }

    /** The distal pair follows the root. The returning membrane bends past rest in the opposite direction. */
    private void stroke(int side, double time, double spread, double rake) {
        for (int i = 0; i < 6; i++) {
            int sign = i < 3 ? -1 : 1;
            if (side != 0 && side != sign) continue;
            double t = time - (i % 3) * 1.48 - .38 * sign;
            fan[i] += spread * (pulse(t, 12, 4) - .57 * pulse(t - 5, 4, 7));
            sweep[i] += rake * (pulse(t - 3, 5, 5) - .62 * pulse(t + 3, 6, 5));
        }
    }

    void wing(String name, Matrix4d out, double hurt, Matrix4d hinge) {
        int side = name.charAt(8) == '-' ? -1 : 1;
        int row = name.charAt(name.length() - 1) - '0';
        int i = row + (side > 0 ? 3 : 0);
        // The original short covers use Z then Y. At 132 degrees a full-length tip would cross the head.
        double spread = Math.toDegrees(Math.atan2(-out.m10(), out.m11())) * side;
        double rake = Math.atan2(-out.m02(), out.m22());
        double flutter = Math.sin(tick * .42 - row * .8 + side * .43) * wake;
        double fall = Math.max(fold, skill < 0 ? smooth((tick - 7 - 6 * row) / 36) : 0);
        double angle = 8 - row * 3 + wake * (.64 * spread + fan[i] + 3 * flutter + side * 7 * hurt);
        angle = angle * (1 - fall) + (12 - 5 * row) * fall;
        out.rotationZ(toRadians(side * Math.min(104 - row * 17, Math.max(1, angle))))
            .rotateY(rake * .52)
            .rotateX(toRadians(-5 - row * 3 + (sweep[i] + 5 * flutter) * (1 - fall)));
        if (skill != 6) return;
        // Transform the actual distal point into this hinged bone's rest frame. All three covers stay attached.
        int beat = side > 0 ? 0 : 1;
        double age = tick - HiveClock.contact(6, beat);
        double factor = reach(age);
        if (factor <= 0) return;
        double radius = 10.72 - row * 1.39, a = HiveClock.wing(beat, age) - side * (row - 1) * .13;
        tip.set(side * (3.502 - .44 * row), -8.408 + 1.09 * row, 2.349 + .26 * row);
        point.set(-Math.sin(a) * radius, 1.08 - row * .27, -Math.cos(a) * radius);
        hinge.invertAffine(inverse)
            .transformPosition(point);
        double extension = Math.max(.85, Math.min(1.24, point.length() / tip.length()));
        aiming.rotationTo(tip.normalize(), point.normalize());
        out.getNormalizedRotation(resting)
            .slerp(aiming, factor);
        out.rotation(resting)
            .scale(1 + (extension - 1) * factor);
    }

    private static int cell(String name, int start) {
        return 6 * (name.charAt(start) - '0') + name.charAt(start + 2) - '0';
    }

    void apply(RigAsset rig, String name, String clip, double time, Matrix4d out, double hurt, double turn) {
        if (name.endsWith("__glow")) return;
        if (skill < 0 || skill == 0 && !"exposed".equals(clip)) rig.transform(out, name, clip, time);
        double pressure = .13 * breath + .47 * load - .22 * kick;
        if (name.startsWith("chamber_")) {
            int cell = cell(name, 8), column = cell % 6;
            double travel = (cell / 6 + 1) * pressure * .48 + 1.24 * valve[cell] + .43 * open;
            out.translate(X[column] * travel, .25 * valve[cell], Z[column] * travel);
        } else if (name.startsWith("gate_")) {
            int cell = cell(name, 5);
            double spread = Math.max(open, valve[cell]);
            if (skill == 3 && cell >= 12) out.rotate(toRadians(38 * valve[cell]), -Z[cell % 6], 0, X[cell % 6]);
            out.rotateY(toRadians((name.endsWith("_l") ? 74 : -74) * spread));
        } else if (name.startsWith("crown_")) {
            int n = name.charAt(6) - '0';
            double steam = .79 * vent + .36 * kick + .31 * open;
            out.translate((X[n] + X[(n + 1) % 6]) * steam * .36, steam, (Z[n] + Z[(n + 1) % 6]) * steam * .36);
            if (skill == 5 || skill == HiveClock.CHORUS) out.translate(0, .86 * vent, 0)
                .rotateZ(toRadians(-18 * vent));
        } else if (name.startsWith("corolla_")) {
            double a = (name.charAt(8) - '0' + .5) * Math.PI / 3;
            double radius = .62 * load + 1.03 * open + .14 * breath;
            out.translate(Math.sin(a) * radius, Math.cos(a) * radius, -.31 * kick);
        } else if (name.startsWith("dorsal_")) {
            out.rotateX(toRadians(-16 * vent + 9 * load + 12 * hurt));
            if (skill == HiveClock.SPORE) out.scale(1 + .23 * load, 1 + .19 * load - .08 * kick, 1 + .21 * load);
            if (skill == 14 || skill == 4) out.rotateX(toRadians(22 * load - 24 * kick))
                .translate(0, .44 * load - .3 * kick, 0);
        } else if (name.startsWith("mandible_")) {
            int side = name.endsWith("-1") ? -1 : 1;
            out.rotateY(toRadians(-side * (32 * jaw + 8 * open + 13 * collapse)))
                .rotateZ(toRadians(side * (12 * jaw + 5 * hurt)));
        } else switch (name) {
            case "body" -> {
                // A shot is born at the authored muzzle. No inherited hover, bank or hit reaction on release.
                double free = 1 - pin;
                out.translate(0, free * (heave + .37 * open - 2.21 * collapse), .25 * throat)
                    .rotateY(toRadians(free * twist))
                    .rotateZ(toRadians(free * (tilt + 3 * turn + 7 * collapse)))
                    .rotateX(toRadians(free * (nod - 11 * collapse)));
            }
            case "launcher" -> out.translate(0, 0, throat + .24 * open);
            case "will_core" -> out.translate(0, .56 * load + .23 * breath + .89 * open, -.79 * open);
            case "will_inner" -> out.rotateZ(toRadians(39 * load - 17 * kick + 48 * open));
            case "mask" -> out.translate(0, 1.77 * open, .34 * hurt - .41 * kick)
                .rotateX(toRadians(9 * hurt + 7 * load - 6 * kick))
                .rotateY(toRadians(-.39 * twist));
            case "royal_heart" -> out.translate(0, 0, -pressure - 1.15 * open)
                .rotateZ(toRadians(14 * load - 8 * kick));
        }
    }

    static float light(HiveMotion hive, String name) {
        if (hive == null) return 1;
        boolean core = name.startsWith("will_");
        if (hive.skill < 0) {
            double fade = core ? 101 : name.startsWith("mask") ? 73 : name.startsWith("lamp_") ? 27 : 44;
            return (float) (.8 * smooth((fade - hive.tick) / 21));
        }
        double power;
        if (name.startsWith("lamp_")) {
            double flow = hive.valve[cell(name, 5)];
            power = .08 + .92 * flow;
        } else if (core) power = .25 + .14 * hive.breath + .75 * hive.open;
        else if (name.startsWith("elytron_")) {
            int row = name.charAt(name.indexOf("__") - 1) - '0';
            int side = name.charAt(8) == '-' ? 1 : 0;
            if (hive.skill == 6) power = .17 + .78 * reach(hive.tick - HiveClock.contact(6, side));
            else power = .12 + Math.abs(hive.fan[side == 1 ? row : row + 3]) / 62;
        } else if (name.startsWith("mask")) power = .34 + .14 * hive.breath + .44 * hive.vent;
        else power = .16 + .45 * hive.load + .76 * hive.kick + .84 * hive.open;
        return (float) Math.min(1, power * (.18 + .82 * hive.wake));
    }
}
