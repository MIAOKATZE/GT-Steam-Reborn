// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.BossRigMotion.smooth;
import static java.lang.Math.toRadians;

import java.util.Arrays;

import org.joml.Matrix4d;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;

/** DO-01. The meridian selects a plane, the second axis latches, and only the selected teeth descend. */
final class CourtMotion {

    // Archons are numbered counterclockwise from +X.
    private static final int[][] TEETH = { {}, { 2 }, { 2, 0 }, { 0, 2, 4 }, {}, { 2, 0 }, { 1, 3 }, { 2, 1, 0, 7 },
        { 1, 3, 0, 2 } };
    private static final int[] PLANE = { 0, 31, -24, 15, -32, -38, 27, 0, 45 };
    private static final int[] EAST = { 1, 0, 7 }, WEST = { 3, 4, 5 };
    private final double[] latch = new double[8], cut = new double[8], edge = new double[8];
    private boolean authored;
    private double hover, inclination, seal, phase, power, fracture;
    private double meridian, horizon, fold, flanks, shear, crown, press, lift, glint;

    private static double pulse(double t, double before, double after) {
        return smooth(1 + t / before) * smooth(1 - t / after);
    }

    void sample(String clip, int skill, double t, double form, double now) {
        Arrays.fill(latch, 0);
        Arrays.fill(cut, 0);
        Arrays.fill(edge, 0);
        shear = press = lift = fracture = glint = 0;
        boolean death = clip.startsWith("death");
        authored = death || "spawn".equals(clip);
        if (authored) skill = 0;
        phase = Math.max(0, Math.min(3, form / 60));
        double p2 = smooth(phase), p3 = smooth(phase - 1), p4 = smooth(phase - 2);
        int end = CourtClock.end(skill);
        double active = skill > 0 ? smooth(t / 10) * smooth((end - t) / 13) : 0;
        double settle = 1 - active;
        hover = .44 * Math.sin(now * .033) * settle;
        inclination = 8;
        seal = -8.8 - .61 * phase;
        meridian = 24 * p2 - 58 * p3 + 79 * p4 + 8 * Math.sin(now * .013) * settle;
        horizon = -24 + 52 * p2 - 45 * p3 + 62 * p4;
        fold = 41 - 57 * p2 + 68 * p3 - 97 * p4;
        flanks = 12 * p2 - 21 * p3 + 16 * p4;
        crown = 45 * phase - meridian + 4 * Math.cos(now * .026) * settle;
        power = 1;
        if (authored) {
            if (death) {
                fracture = smooth((t - 14) / 112);
                power = 1 - smooth((t - 15) / 114);
            } else power = smooth(t / 87);
            return;
        }
        if (skill <= 0 || end <= 0) return;
        if (skill == CourtClock.STASIS) {
            // The three open arcs meet, stop with the victim, then cut across one another on the same tick.
            double gather = smooth(t / CourtClock.STOP);
            double strike = pulse(t - CourtClock.RESUME, .65, 8);
            double sweep = smooth((t - CourtClock.RESUME) / 12);
            double locked = gather * smooth((end - t) / 38);
            meridian += locked * (108 + sweep * 118);
            horizon -= locked * (96 + sweep * 127);
            fold += locked * (61 - sweep * 179);
            horizon += strike * 8;
            crown -= locked * 77;
            press = 1.3 * locked + .84 * strike;
            inclination += 14 * locked;
            lift = -1.53 * locked + 2.08 * strike;
            glint = Math.max(strike, pulse(t - CourtClock.STOP, 4, 8) * .73);
            for (int k = 0; k < 8; k++) drive(k, locked, strike, .21 * locked + glint);
            return;
        }
        if (skill == CourtClock.FOLD) {
            double front = CourtClock.crease(t) / 26;
            double raise = smooth((t - 17) / 27) * smooth((104 - t) / 12);
            double shove = pulse(t - CourtClock.FOLD_START, 10, 15);
            meridian += 77 * raise;
            horizon -= 46 * raise;
            fold += (25 + 75 * front) * raise;
            flanks += 33 * raise;
            inclination += 18 * raise;
            press = 1.75 * raise + shove;
            lift = (.92 - 2.6 * front) * raise;
            glint = shove;
            for (int k = 0; k < 3; k++) {
                drive(EAST[k], raise, shove, .18 * raise + .62 * shove);
                drive(WEST[k], raise, shove, .18 * raise + .62 * shove);
            }
            return;
        }
        int firstLock = CourtClock.freeze(skill, 0);
        meridian += PLANE[skill] * smooth(t / firstLock) * smooth((end - t) / 13);
        for (int i = 0; i < CourtClock.zones(skill); i++) {
            int freeze = CourtClock.freeze(skill, i);
            double age = t - CourtClock.zoneContact(skill, i);
            double snap = smooth((t - freeze + 3) / 3) * smooth((6 - age) / 5);
            double stop = pulse(t - freeze, 2, 3);
            double hit = pulse(age, 2, 5);
            double brightness = .18 * snap + .51 * stop + .72 * hit;
            int tooth = TEETH[skill][i];
            drive(tooth, snap, hit, brightness);
            if (skill != 3) drive((tooth + 4) % 8, snap, hit, brightness);
            if (i != CourtClock.beat(skill, i)) continue; // Both final blades, one stroke of the seal.
            glint = Math.max(glint, hit);
            press = Math.max(press, (.77 + .14 * phase) * hit);
            double sign = (i & 1) == 0 ? 1 : -1;
            double snapBack = pulse(age - 4, 3, 8);
            double brace = smooth((age + 16) / 10) * smooth((7 - age) / 6);
            switch (skill) {
                case 1 -> {
                    horizon -= 41 * snap;
                    fold += 26 * brace;
                    lift += 2.1 * brace - 1.7 * hit;
                }
                case 2 -> {
                    horizon += sign * 38 * snap;
                    fold -= sign * 36 * brace;
                    lift += sign * (1.9 * brace - 3.4 * hit);
                }
                case 3 -> {
                    shear += (1 - i) * (3.1 * brace + 1.7 * hit);
                    crown += (i - 1) * 34 * snap;
                }
                case 5 -> {
                    fold += sign * 46 * brace;
                    horizon -= sign * 44 * snap;
                    flanks += sign * (14 * brace - 8 * snapBack);
                }
                case 6 -> {
                    lift += sign * (2.1 * brace - 2.7 * hit);
                    crown -= sign * 53 * snap;
                    flanks += sign * (11 * brace + 6 * hit);
                }
                case 7 -> {
                    int start = i == 0 ? 0 : CourtClock.contact(skill, i - 1);
                    double step = smooth((t - start) / (freeze - start)) * smooth((end - t) / 14);
                    meridian -= 45 * step;
                    fold += 45 * step;
                    horizon -= sign * 15 * snap;
                }
                case 8 -> {
                    flanks += sign * (9 * brace + 6 * hit);
                    horizon += (i == 2 ? 20 : 27 * sign) * snap;
                    fold += (i == 2 ? 20 : 24 * sign) * snap;
                    if (i == 2) {
                        lift += 2.9 * brace - 4.1 * hit + .8 * snapBack;
                        press += .93 * hit;
                    }
                }
            }
        }
    }

    private void drive(int tooth, double pull, double drop, double gain) {
        latch[tooth] = Math.max(latch[tooth], pull);
        cut[tooth] = Math.max(cut[tooth], drop);
        edge[tooth] = Math.max(edge[tooth], gain);
    }

    private static int flank(String name) {
        int index = name.charAt(13) - '0';
        return name.startsWith("verdict_east") ? EAST[index] : WEST[index];
    }

    void apply(RigAsset rig, String name, String clip, double time, Matrix4d out, double hurt) {
        if (name.endsWith("__glow")) return;
        if (authored) rig.transform(out, name, clip, time);
        // Rest normals of the three inclined rims have |z| = .94, .38 and .36. Turn the narrow two out
        // before selecting the plane, so the central crown remains inside their projected opening.
        switch (name) {
            case "root" -> out.translate(0, 22.75 + hover, 0)
                .rotateX(toRadians(-inclination))
                .translate(0, -22.75, 0);
            case "meridian" -> out.translate(3.8 * fracture, 1.6 * fracture, 0)
                .rotateZ(toRadians(meridian + 53 * fracture))
                .rotateY(toRadians(14 + 4 * phase - 36 * fracture));
            case "horizon" -> out.translate(-4.2 * fracture, 0, 1.6 + 6 * fracture)
                .rotateZ(toRadians(horizon - 69 * fracture))
                .rotateX(toRadians(-40 + 45 * fracture));
            case "fold_axis" -> out.translate(0, -5.7 * fracture, 4.1)
                .rotateZ(toRadians(fold + 94 * fracture))
                .rotateY(toRadians(-43 - 3 * phase + 64 * fracture));
            case "ecliptic" -> out.translate(0, 0, 3)
                .rotateZ(toRadians(-meridian + 13 * phase));
            case "reliquary" -> out.translate(0, .69 * lift - press - 6 * fracture, seal - .85 * press)
                .rotateZ(toRadians(-22 * fracture));
            case "zenith" -> out.translate(0, .69 * lift - .8 * press, 1.4 - phase * .43)
                .rotateZ(toRadians(crown))
                .rotateY(toRadians(18 * fracture));
            default -> {
                if (name.startsWith("archon_")) {
                    int n = name.charAt(7) - '0';
                    double a = n * Math.PI / 4;
                    double radius = .81 * phase + latch[n] * 2.5 - cut[n] * 1.75;
                    out.translate(
                        radius * Math.cos(a),
                        radius * Math.sin(a) - 1.8 * cut[n],
                        -4 * latch[n] - 3.1 * cut[n])
                        .rotateZ(toRadians(17 * latch[n] - 31 * cut[n]))
                        .rotateX(toRadians(8 * hurt));
                } else if (name.startsWith("ephemeris_")) {
                    int sign = name.endsWith("east") ? 1 : -1;
                    out.translate(0, sign * shear, 1.2 + phase)
                        .rotateY(toRadians(sign * 6))
                        .rotateZ(toRadians(sign * flanks));
                } else if (name.startsWith("verdict_")) {
                    int n = flank(name), sign = name.startsWith("verdict_east") ? 1 : -1;
                    out.translate(
                        sign * (phase + 1.6 * latch[n]),
                        sign * shear + 3 * latch[n] - 6 * cut[n],
                        -4 * latch[n])
                        .rotateZ(toRadians(sign * (flanks * .72 + 13 * latch[n] - 16 * cut[n])));
                } else if (name.startsWith("space_fold_")) {
                    int sign = name.charAt(11) % 2 == 0 ? 1 : -1;
                    out.translate(0, sign * .7 * lift, 0)
                        .rotateX(toRadians(sign * (19 * phase + 11 * hurt)));
                } else if (name.startsWith("parallax_fold_")) {
                    out.translate(0, 0, 1.8 * phase)
                        .rotateZ(toRadians(meridian * .38));
                }
            }
        }
    }

    float light(String name) {
        double gain;
        if (name.startsWith("reliquary")) gain = .45 + .36 * glint;
        else if (name.startsWith("zenith")) gain = .30;
        else if (name.startsWith("archon_")) gain = .10 + edge[name.charAt(7) - '0'];
        else if (name.startsWith("verdict_")) gain = .11 + .83 * edge[flank(name)];
        else if (name.startsWith("ephemeris_")) gain = .17;
        else gain = .14 + .055 * glint;
        return (float) (power * Math.min(1, gain));
    }
}
