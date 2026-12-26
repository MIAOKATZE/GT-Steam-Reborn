// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.BossRigMotion.smooth;
import static java.lang.Math.toRadians;

import java.util.Arrays;

import org.joml.Matrix4d;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;

/** DC-08. Pressure moves from the lower sac into one valve or one pair of wing roots at a time. */
final class HiveMotion {

    // Six radial columns per row, front at zero. Never compact these five cells when a singer dies.
    private static final int[] SINGERS = { 5, 1, 11, 7, 0 };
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
                double pulse = pulse(t + 3 + 3 * i, 6, 4);
                valve[i * 6] = pulse;
                valve[i * 6 + 1] = valve[i * 6 + 5] = .6 * pulse;
            }
            volley(phase);
            return;
        }
        for (int i = 0;; i++) {
            int contact = HiveClock.contact(skill, i);
            if (contact < 0 || i == 2 && skill >= 3 && skill <= 5 && phase < 4 || skill == 6 && i == 3 && phase < 3)
                break;
            double t = tick - contact;
            if (skill == HiveClock.CHORUS && i > 0 && i < HiveClock.FINAL) {
                // The server retires a slot at contact. The gate leads the answer and falls silent with its bit.
                if ((voices & (1 << (i - 1))) != 0 && t < 0)
                    valve[SINGERS[i - 1]] = smooth((t + HiveClock.LEAD) / 15) * (.85 + .15 * pulse(t + 2, 5, 3));
                continue;
            }
            if (t < -24 || t > 24) continue;
            double draw = pulse(t + 5, 15, 5), hit = pulse(t, 4, 8);
            double side = (i & 1) == 0 ? 1 : -1;
            load += draw;
            kick += hit;
            switch (skill) {
                case 1 -> {
                    // A clutch hatches in two-tick increments, first high, then around the belly.
                    for (int n = 0; n < 3 + phase; n++) {
                        int cell = n == 6 ? (i + 1) % 3 * 6 : i * 6 + (n % 2 == 0 ? n / 2 : 6 - (n + 1) / 2);
                        valve[cell] = Math.max(valve[cell], pulse(t - 2 * n, 8, 5));
                    }
                    heave += .66 * hit - .26 * draw;
                    vent += pulse(t - 2, 6, 10);
                    stroke(0, t + 4, 39, 14);
                }
                case 3 -> {
                    twist += side * (17 * draw - 12 * hit);
                    for (int n = 0; n < 6; n++) valve[i * 6 + n] = pulse(t, 9, 7);
                    stroke(0, t + 1, 34, -12);
                }
                case 4 -> {
                    tilt += side * (10 * draw - 8 * hit);
                    nod += 19 * draw;
                    stroke((int) side, t + 3, 33, 22);
                }
                case 5 -> {
                    fold = Math.max(fold, .91 * draw);
                    heave += .68 * draw;
                    for (int n = 0; n < 6; n++) valve[6 + n] = Math.max(valve[6 + n], pulse(t + 4, 10, 4));
                    stroke(0, t - 2, 17, -19);
                }
                case 6 -> {
                    // The first wheel is +B (local +X), the second -B. The centre clap uses both wings.
                    double bank = i < 2 ? side : 0;
                    tilt += bank * (13 * draw - 14 * hit);
                    twist += bank * (-15 * draw + 18 * hit);
                    stroke((int) bank, t + 3, 48, 32);
                    if (i >= 2) fold = Math.max(fold, .92 * hit);
                }
                case 7 -> {
                    int column = i == 0 ? 0 : i == 1 ? 1 : 5;
                    valve[12 + column] = pulse(t + 1, 14, 10);
                    heave += .92 * draw - .49 * hit;
                    tilt += (i == 0 ? 0 : -side) * (7 * draw - 10 * hit);
                    jaw += hit;
                    stroke(0, t + 6, 21, 11);
                }
                case 8 -> {
                    int column = Math.min(i, 5 - i);
                    valve[(i < 3 ? 12 : 6) + column] = pulse(t, 11, 7);
                    twist += (i < 3 ? -1 : 1) * (12 * draw + 7 * hit);
                    nod += 10 * hit;
                    stroke(i < 3 ? 1 : -1, t + 2, 30, -15);
                }
                case 9 -> {
                    double shuttle = side * (draw - hit);
                    tilt += (i < 2 ? 12 : 4) * shuttle;
                    twist += (i < 2 ? 5 : 22) * shuttle;
                    jaw += .8 * draw;
                    stroke(1, t, 22 * side, 22 * side);
                    stroke(-1, t, -22 * side, -22 * side);
                    if (i == 4) fold = Math.max(fold, hit);
                }
                case HiveClock.CHORUS -> {
                    vent += pulse(t, 7, 12);
                    heave += i == 0 ? hit : .86 * draw - .55 * hit;
                    nod += i == 0 ? 8 * draw : -14 * hit;
                    stroke(0, t + 4, i == 0 ? 26 : 46, 26);
                    if (i == HiveClock.FINAL) fold = Math.max(fold, hit);
                }
            }
        }
        if (skill == 3 || skill == 4) volley(phase);
    }

    private void volley(int phase) {
        for (int n = 0;; n++) {
            int release = HiveClock.volley(skill, phase, n);
            if (release < 0) return;
            double t = tick - release;
            if (t < -10 || t > 8) continue;
            double inhale = pulse(t + 3, 7, 3), recoil = pulse(t - 1.8, 1.8, 5.2);
            // Seat the body before the last intake. Only the sac moves during the five-tick release.
            pin += smooth((t + 7) / 4) * smooth((5 - t) / 3);
            jaw += pulse(t, 6, 5);
            throat += .61 * inhale + .84 * recoil;
            vent += recoil;
            heave += .28 * recoil;
            nod -= (skill == 4 ? 13 : 7) * recoil;
        }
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

    void wing(String name, Matrix4d out, double hurt) {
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
            out.rotateY(toRadians((name.endsWith("_l") ? 74 : -74) * spread));
        } else if (name.startsWith("crown_")) {
            int n = name.charAt(6) - '0';
            double steam = .79 * vent + .36 * kick + .31 * open;
            out.translate((X[n] + X[(n + 1) % 6]) * steam * .36, steam, (Z[n] + Z[(n + 1) % 6]) * steam * .36);
        } else if (name.startsWith("corolla_")) {
            double a = (name.charAt(8) - '0' + .5) * Math.PI / 3;
            double radius = .62 * load + 1.03 * open + .14 * breath;
            out.translate(Math.sin(a) * radius, Math.cos(a) * radius, -.31 * kick);
        } else if (name.startsWith("dorsal_")) {
            out.rotateX(toRadians(-16 * vent + 9 * load + 12 * hurt));
            if (skill == HiveClock.SPORE) out.scale(1 + .23 * load, 1 + .19 * load - .08 * kick, 1 + .21 * load);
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
            if (hive.skill == HiveClock.CHORUS && flow == 0) return 0;
            power = .08 + .92 * flow;
        } else if (core) power = .25 + .14 * hive.breath + .75 * hive.open;
        else if (name.startsWith("elytron_")) {
            int row = name.charAt(name.indexOf("__") - 1) - '0';
            power = .12 + Math.abs(hive.fan[name.charAt(8) == '-' ? row : row + 3]) / 62;
        } else if (name.startsWith("mask")) power = .34 + .14 * hive.breath + .44 * hive.vent;
        else power = .16 + .45 * hive.load + .76 * hive.kick + .84 * hive.open;
        return (float) Math.min(1, power * (.18 + .82 * hive.wake));
    }
}
