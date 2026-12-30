// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.BossRigMotion.smooth;
import static java.lang.Math.toRadians;

import java.util.Arrays;

import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;

/** DC-08. Pressure moves from the lower sac into one valve or one pair of wing roots at a time. */
public final class HiveMotion {

    private static final double BODY_Y = 8.796208530805687;
    private final Matrix4d inverse = new Matrix4d();
    private final Vector3d tip = new Vector3d(), point = new Vector3d();
    private final Quaterniond resting = new Quaterniond(), aiming = new Quaterniond();
    private static final double[] X = { 0, .8660254, .8660254, 0, -.8660254, -.8660254 };
    private static final double[] Z = { -1, -.5, .5, 1, .5, -.5 };
    private static final String[] LAMPS = new String[18];

    static {
        for (int i = 0; i < LAMPS.length; i++) LAMPS[i] = "lamp_" + i / 6 + "_" + i % 6;
    }

    private final double[] valve = new double[18], fan = new double[6], sweep = new double[6];
    private final double[] pump = new double[2], doors = new double[2];
    private int skill;
    private double tick, breath, open, wake, collapse, fold, pin, load, kick, heave, tilt, twist, nod, jaw, throat,
        vent, sway, depth, bloom, thrust, compression;

    private static double pulse(double t, double before, double after) {
        return smooth(1 + t / before) * smooth(1 - t / after);
    }

    void sample(String clip, int skill, double tick, int phase, int voices, double exposure) {
        this.skill = skill;
        this.tick = tick;
        Arrays.fill(valve, 0);
        Arrays.fill(fan, 0);
        Arrays.fill(sweep, 0);
        Arrays.fill(pump, 0);
        Arrays.fill(doors, 0);
        bloom = thrust = compression = 0;
        pin = load = kick = heave = tilt = twist = nod = jaw = throat = vent = sway = depth = 0;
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
            bloom = .57 + .18 * Math.sin(tick * .36);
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
            // Draw back the entire abdomen, snap to the locked muzzle, then open both banks at the split.
            double t = tick - HiveClock.RELEASE;
            double coil = pulse(t + 7, 9, 6), recoil = pulse(t - 6, 5, 14);
            double split = pulse(tick - HiveClock.contact(skill, 0), 11, 16);
            double close = pulse(tick - HiveClock.contact(skill, 1), 21, 25);
            load = pulse(t + 4, 12, 5);
            kick = pulse(t - 2, 2, 9);
            depth = 1.48 * coil + 1.27 * recoil - .91 * split;
            heave = .72 * load + 1.31 * coil - .52 * kick + 1.72 * recoil - .86 * split;
            nod = 19 * coil - 23 * recoil - 11 * split + 9 * close;
            twist = 12 * (split - close);
            fold = Math.max(fold, .72 * coil);
            pump[0] = pump[1] = coil;
            bloom = Math.max(bloom, .74 * split + .43 * close);
            stroke(0, t - 2, 68, 35);
            stroke(0, tick - HiveClock.contact(skill, 0), 47, -23);
            stroke(0, tick - HiveClock.contact(skill, 1), -23, 16);
            for (int i = 0; i < 3; i++) {
                double pressure = pulse(t + 3 + 3 * i, 6, 4);
                excite(i * 6, pressure);
                excite(i * 6 + 1, .6 * pressure + .73 * split);
                excite(i * 6 + 5, .6 * pressure + .73 * split);
            }
            for (int i = 0; i < 6; i++) excite(12 + i, .87 * split + .63 * close);
            muzzle(t);
            return;
        }
        int last = 0, lead = HiveClock.lead(skill);
        for (int i = 0; HiveClock.contact(skill, i) >= 0; i++) {
            last = HiveClock.contact(skill, i);
            double t = tick - last + lead;
            double draw = pulse(t + 5, 15, 5), hit = pulse(t, 4, 8);
            double pull = pulse(t + 9, i == 0 ? 19 : 9, 9);
            double rebound = pulse(t - 5, 5, 10), settle = pulse(t - 13, 7, 13);
            int side = (i & 1) == 0 ? 1 : -1;
            // On the short volleys the next intake must not cancel the previous barrel's recoil.
            if (skill == 4 || skill == 14) {
                draw = pulse(t + 3, i == 0 ? 14 : 5, 3);
                pull = pulse(t + 6, i == 0 ? 14 : 5, 6);
                rebound = pulse(t - 4, 4, 5);
            }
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
                    // Lift the side about to empty. The opposite antenna remains behind the shell.
                    for (int n = 0; n < 2; n++)
                        if (bank == 0 || (bank > 0) == (n == 1)) doors[n] = Math.max(doors[n], pulse(t, 12, 10));
                    heave += 1.38 * hit - .89 * pull + .38 * settle;
                    depth += .8 * pull - .77 * hit;
                    nod += 12 * pull - 15 * hit + 9 * rebound;
                    tilt += bank * (19 * draw - 13 * rebound);
                    sway += bank * (1.03 * pull - .71 * hit);
                    vent += pulse(t - 2, 6, 10);
                    stroke(bank, t + 4, 57, 27);
                }
                case 3 -> {
                    double pressure = smooth((t + 28) / 26) * smooth((19 - t) / 13);
                    double rise = pulse(t + 12, 27, 11);
                    compression = smooth((t + 35) / 30) * smooth((1 - t) / 4);
                    fold = Math.max(fold, .93 * compression);
                    heave += 2.16 * rise - 1.03 * hit - .62 * rebound + .53 * settle;
                    twist += 18 * rise - 14 * hit + 7 * settle;
                    nod += 8 * rise - 9 * hit;
                    vent += pressure;
                    jaw += .88 * pressure;
                    for (int n = 0; n < 6; n++) {
                        excite(12 + n, pressure);
                        excite(6 + n, .72 * pulse(t - 1, 7, 10));
                    }
                    stroke(0, t - 1, 82, -34);
                }
                case 4 -> {
                    int bank = Integer.compare(3, i);
                    double barrel = pulse(t + 2, 9, 4);
                    if (bank >= 0) pump[1] = Math.max(pump[1], bank == 0 ? .66 * barrel : barrel);
                    if (bank <= 0) pump[0] = Math.max(pump[0], bank == 0 ? .66 * barrel : barrel);
                    // Each barrel seats in turn as the attack traverses from left to right.
                    pin = Math.max(pin, pulse(t, 4, 4));
                    sway += bank * (1.06 * pull - .77 * rebound);
                    depth += .87 * draw - .91 * rebound;
                    tilt += bank * (18 * draw - 17 * rebound);
                    twist += bank * (18 * pull + 6 * rebound);
                    nod += 21 * draw - 17 * rebound;
                    heave += 1.13 * draw - .99 * rebound;
                    excite(6 + (bank == 1 ? 1 : bank == 0 ? 0 : 5), pulse(t, 7, 6));
                    excite(i % 6, pulse(t - 1, 5, 6));
                    stroke(bank, t + 2, 54, 31);
                }
                case 5 -> {
                    double give = smooth((t + 27) / 21);
                    double bow = pulse(t + 22, 17, 15);
                    bloom = Math.max(bloom, give);
                    heave += 1.61 * give + .58 * hit - 1.12 * bow;
                    nod += -18 * bow + 16 * pull;
                    twist += 24 * pulse(t + 14, 19, 13);
                    fold = Math.max(fold, .73 * bow);
                    vent += give * (.47 + .29 * Math.cos(t * .14));
                    for (int n = 0; n < 6; n++) excite(6 + n, give * (.68 + .27 * Math.sin(t * .18 - n)));
                    stroke(0, t + 7, 61, -32);
                }
                case 6 -> {
                    double sweep = reach(t);
                    double windup = pulse(t + 19, i == 0 ? 16 : 9, 17), stop = pulse(t - 27, 9, 15);
                    // Local +X is the wing on the queen's left. Lower this shoulder before its tips touch down.
                    tilt -= side * (34 * sweep - 10 * draw - 19 * windup);
                    twist += Math.toDegrees(HiveClock.wing(i, t) + side * Math.PI / 2) * sweep;
                    twist += side * (-32 * windup + 13 * stop);
                    sway += side * (1.32 * windup - .93 * stop);
                    heave += 1.12 * windup - 1.55 * sweep + .71 * stop;
                    // Three shutters chase the cutting edge of the lowered wing.
                    for (int n = 0; n < 3; n++) {
                        excite(6 * n + (side == 1 ? 1 : 5), pulse(t - 6 * n, 9, 9));
                    }
                    stroke(side, t + 13, 44, -35);
                    stroke(-side, t - 8, 61, 24);
                }
                case 7 -> {
                    // Peristalsis moves from the top chambers down to a single clutch.
                    for (int n = 0; n < 6; n++) {
                        excite(n, .43 * pulse(t + 9, 7, 6));
                        excite(6 + n, .72 * pulse(t + 5, 7, 6));
                        excite(12 + n, pulse(t - n * .4, 10, 10));
                    }
                    heave += 1.52 * draw - 1.03 * hit + .63 * rebound;
                    tilt += side * (12 * draw - 15 * hit);
                    depth += 1.41 * pull - .79 * rebound;
                    nod += -17 * pull + 21 * hit - 8 * settle;
                    jaw += hit;
                    stroke(0, t + 3, 49, 26);
                }
                case 8 -> {
                    int cell = (i % 3) * 6;
                    excite(cell + 1, pulse(t, 11, 9));
                    excite(cell + 5, pulse(t, 11, 9));
                    bloom = Math.max(bloom, .78 * pulse(t - 3, 7, 10));
                    stroke(-side, t - 3, 36, 19);
                    twist += side * (26 * draw + 13 * hit);
                    sway += side * (.74 * draw - .57 * rebound);
                    heave += (i % 3 - 1) * .62 * pull + .94 * hit;
                    nod += 14 * hit - 12 * rebound;
                    stroke(side, t + 2, 52, -29);
                }
                case 9 -> {
                    double tension = smooth((t + 28) / 22) * smooth((98 - t) / 11);
                    double tug = .5 - .5 * Math.cos(.21 * t);
                    tilt += 13 * Math.sin(.18 * t) * tension;
                    twist += 24 * Math.cos(.18 * t) * tension;
                    nod += (16 * tug - 9) * tension;
                    sway += 1.24 * Math.sin(.18 * t) * tension;
                    depth += (1.67 * tug - .79) * tension - 1.25 * hit;
                    heave += .83 * pull - .74 * hit + .57 * tug * tension;
                    jaw += (.47 + .53 * tug) * tension;
                    thrust = (.36 + .71 * (1 - tug)) * tension;
                    throat -= .33 * tension;
                    stroke(1, t, 49, 37);
                    stroke(-1, t, -43, -32);
                    for (int n = 0; n < 3; n++) stroke(1 - 2 * (n & 1), t - 15 - 30 * n, 31, -24);
                }
                case HiveClock.CHORUS -> {
                    double inhale = smooth((t + 40) / 29) * smooth((9 - t) / 9);
                    for (int n = 0; n < 18; n++) valve[n] = Math.max(valve[n], pulse(t, 15 + n / 6 * 8, 16));
                    vent += inhale;
                    bloom = Math.max(bloom, inhale);
                    double crouch = pulse(t + 16, 23, 14);
                    heave += -.94 * crouch + 1.89 * draw + .56 * hit;
                    nod += 20 * crouch - 15 * draw;
                    twist += -27 * crouch + 13 * draw;
                    fold = Math.max(fold, .88 * crouch);
                    stroke(0, t + 4, 69, 39);
                }
                case 11 -> {
                    double gate = smooth((t + 23) / 20) * smooth((41 - t) / 12);
                    doors[i == 0 ? 1 : 0] = smooth((t + 32) / 22) * smooth((35 - t) / 23);
                    for (int n = 0; n < 3; n++) excite(n * 6 + (i == 0 ? 1 : 5), gate);
                    tilt += 16 * side * gate;
                    twist += side * (27 * draw - 19 * rebound);
                    sway += side * (1.17 * gate - .74 * hit);
                    nod += -12 * draw + 14 * rebound;
                    heave += 1.05 * gate - 1.12 * hit;
                    stroke(side, t, 61, -33);
                }
                case 12 -> {
                    double gate = pulse(t, 18, 16);
                    // The rear triad precedes the front triad, in HiveFormation's row order.
                    for (int n = 0; n < 6; n++) {
                        int row = (n + i) % 3, col = n < 3 ? 2 : 1;
                        double slit = pulse(t + 4 - n * 1.35, 12, 11);
                        excite(row * 6 + col, slit);
                        excite(row * 6 + 6 - col, slit);
                    }
                    heave += 1.14 * gate + .71 * hit - .61 * rebound;
                    twist += side * (29 * pull - 19 * rebound);
                    tilt += side * (11 * hit - 8 * settle);
                    depth += .84 * pull - .93 * hit;
                    vent += .67 * gate;
                    stroke(0, t, 64, 32);
                }
                case 13 -> {
                    muzzle(t);
                    // Stroke forward with the five spines, seating the centre barb again at release.
                    thrust = Math.max(thrust, pulse(t + 7, 10, 7));
                    jaw += .76 * pulse(t + 7, 10, 7);
                    for (int n = 1; n < 3; n++) {
                        double open = smooth((t + 21) / 12) * smooth((8 - t) / 8);
                        excite(6 * n + 1, open);
                        excite(6 * n + 5, open);
                    }
                    double aim = pulse(t + 11, 17, 9);
                    heave += 1.49 * aim - .93 * rebound;
                    depth += 1.38 * aim + 1.16 * rebound;
                    tilt += side * (13 * aim - 12 * rebound);
                    nod += 17 * aim - 19 * rebound;
                    fold = Math.max(fold, .58 * aim);
                    stroke(0, t, 68, 38);
                }
                case 14 -> {
                    pin = Math.max(pin, pulse(t, 4, 4));
                    tilt += side * (20 * draw - 16 * rebound);
                    twist += side * (-14 * pull + 17 * rebound);
                    nod += -22 * draw + 17 * rebound;
                    heave += -1.02 * draw + 1.67 * rebound;
                    depth += -1.08 * draw + .85 * rebound;
                    // The server's first locked port is at negative across, local +X.
                    int barrel = (i & 1) == 0 ? 1 : 0;
                    pump[barrel] = Math.max(pump[barrel], pulse(t, 12, 7));
                    excite(i % 2 == 0 ? 2 : 4, pulse(t, 8, 7));
                    stroke(-side, t + 3, 61, 28);
                }
            }
        }
        // Stay over the last flight until it lands, then close the empty bank as the cloud thins.
        double age = tick - last;
        if (skill == 4 || skill == 13 || skill == 14) {
            double track = smooth((age + lead - 5) / 13) * smooth((HiveClock.end(skill) - tick) / 24);
            double slam = pulse(age - (skill == 13 ? 11 : 2), 12, 16);
            int side = skill == 13 ? 0 : -1;
            heave += 1.16 * track - 1.77 * slam;
            depth -= .98 * track;
            nod -= 11 * track + 7 * slam;
            twist += side * (17 * track - 9 * slam);
            tilt += side * 12 * slam;
            fold = Math.max(fold, .49 * track);
            stroke(0, age - 7, -32, 26);
        } else if (skill == 1 || skill == 7 || skill == 8 || skill == 11 || skill == 12) {
            // Follow the hatchlings down, or conduct the two marching lines until their feet touch down.
            double watch = smooth((age - 6) / 15) * smooth((HiveClock.end(skill) - tick) / 27);
            double step = Math.sin((skill == 11 ? Math.PI / 8 : .17) * age) * watch;
            nod -= (skill == 8 ? 19 : 11) * watch;
            heave += (skill == 12 ? 1.39 : -.86) * watch + .39 * step;
            twist += (skill == 7 ? 21 : 13) * step;
            tilt += 8 * step;
            sway += .88 * step;
            stroke(0, age - (skill == 11 ? HiveClock.MARCH : 24), 39, -21);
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

    private void body(Matrix4d out, double turn) {
        // At release pin the entire parent transform, not just the barrel. The flight uses that locked position.
        double free = 1 - HiveClock.clamp(pin);
        out.translate(free * sway, free * (heave + .37 * open - 2.21 * collapse), free * depth + .25 * throat)
            .rotateY(toRadians(free * twist))
            .rotateZ(toRadians(free * (tilt + 3 * turn + 7 * collapse)))
            .rotateX(toRadians(free * (nod - 11 * collapse)));
    }

    /** Render-thread scratch for the separate light pass. The model faces -Z about its actual body pivot. */
    public Matrix4d emission(int skill, double tick, double heading) {
        sample(HiveClock.clip(skill), skill, tick, 1, 0, -1);
        inverse.rotationY(Math.PI + heading)
            .translate(0, BODY_Y, 0);
        body(inverse, 0);
        return inverse.translate(0, -BODY_Y, 0);
    }

    /** A socket follows the matrix actually drawn, including the phase's extra chamber travel. */
    public static boolean socket(EntityOldEcho queen, float partial, String bone, Vector3d point) {
        return socket(BossPose.recent(queen, partial), bone, point);
    }

    /** Return the light of a shutter with its physical lamp position, even while the queen turns or banks. */
    public static double lamp(EntityOldEcho queen, float partial, int row, int column, Vector3d point) {
        BossPose pose = BossPose.recent(queen, partial);
        String bone = LAMPS[row * 6 + column];
        double radius = 5.06 - row * 1.16;
        point.set(radius * X[column], row == 0 ? 12.22 : row == 1 ? 8.73 : 5.73, radius * Z[column]);
        if (!socket(pose, bone, point)) return -1;
        return HiveClock.clamp((pose.radiance("dc-08", bone) - .08) / .92);
    }

    private static boolean socket(BossPose pose, String bone, Vector3d point) {
        if (pose == null) return false;
        Matrix4d joint = pose.observerJoint(bone);
        if (joint == null) return false;
        joint.transformPosition(point)
            .rotateY(toRadians(180 - pose.facing()));
        return true;
    }

    void apply(RigAsset rig, String name, String clip, double time, Matrix4d out, double hurt, double turn) {
        if (name.endsWith("__glow")) return;
        if (skill < 0 || skill == 0 && !"exposed".equals(clip)) rig.transform(out, name, clip, time);
        double pressure = .13 * breath + .47 * load - .22 * kick;
        if (name.startsWith("chamber_")) {
            int cell = cell(name, 8), column = cell % 6;
            double travel = (cell / 6 + 1) * pressure * .48 + 1.24 * valve[cell] + .43 * open;
            double height = .25 * valve[cell];
            if (skill == 3) {
                travel += .59 * compression;
                height += (cell / 6 - 1) * .65 * compression;
            }
            if (skill == 11 && (cell == 13 || cell == 17)) {
                // Lower a bay almost to the floor; shield bearers emerge under its outer lip.
                double gate = doors[column == 1 ? 1 : 0];
                out.translate(0, -2.42 * gate, -.49 * gate)
                    .scale(1 + .93 * gate, 1 + .74 * gate, 1 + .69 * gate);
                travel *= 1 - .49 * gate;
            }
            out.translate(
                X[column] * travel,
                height,
                Z[column] * travel - (cell == 13 || cell == 17 ? .93 * thrust : 0));
        } else if (name.startsWith("gate_")) {
            int cell = cell(name, 5);
            double spread = Math.max(open, valve[cell]);
            if (skill == 3 && cell >= 12) out.rotate(toRadians(38 * valve[cell]), -Z[cell % 6], 0, X[cell % 6]);
            out.rotateY(toRadians((name.endsWith("_l") ? 74 : -74) * spread));
        } else if (name.startsWith("crown_")) {
            int n = name.charAt(6) - '0';
            double steam = .79 * vent + .36 * kick + .31 * open;
            out.translate((X[n] + X[(n + 1) % 6]) * steam * .36, steam, (Z[n] + Z[(n + 1) % 6]) * steam * .36);
            int side = n < 3 ? 1 : -1;
            double flare = doors[n < 3 ? 1 : 0] + bloom * (.81 + .36 * Math.cos(tick * .17 - n));
            if (skill == 12) flare += .79 * valve[n % 3 * 6 + (side > 0 ? 1 : 5)];
            out.translate(0, flare - .54 * compression, 0)
                .rotateZ(toRadians(-side * 21 * flare));
        } else if (name.startsWith("corolla_")) {
            double a = (name.charAt(8) - '0' + .5) * Math.PI / 3;
            double radius = .62 * load + 1.03 * open + .14 * breath;
            double fan = bloom * (.86 + .21 * Math.cos(tick * .14 + a));
            out.translate(Math.sin(a) * (radius + fan), Math.cos(a) * (radius + fan), -.31 * kick)
                .rotate(toRadians(33 * fan), -Math.cos(a), Math.sin(a), 0);
        } else if (name.startsWith("veil_") && skill > 0) {
            int row = name.charAt(name.length() - 1) - '0';
            int i = row + (name.charAt(5) == '-' ? 0 : 3);
            // The membrane and shell share a hinge. Only the free edge trails the reversal.
            if (skill == 6) {
                double t = tick - HiveClock.contact(6, i < 3 ? 1 : 0);
                double drag = pulse(t - 8 - row * 2, 13, 14) - .49 * pulse(t - 22 - row, 6, 7);
                out.rotateX(toRadians((11 - 2 * row) * drag));
            } else out.rotateX(toRadians(.28 * sweep[i] - .11 * fan[i]));
        } else if (name.startsWith("dorsal_")) {
            out.rotateX(toRadians(-16 * vent + 9 * load + 12 * hurt));
            if (skill == HiveClock.SPORE) {
                double fill = pump[name.endsWith("-1") ? 0 : 1];
                out.translate(0, .84 * fill, .28 * fill)
                    .scale(1 + .33 * fill, 1 + .19 * load - .08 * kick, 1 + .29 * fill);
            }
            if (skill == 14 || skill == 4) {
                double draw = pump[name.endsWith("-1") ? 0 : 1];
                out.translate(0, (skill == 14 ? 1.78 : 1.09) * draw - .31 * kick, 0)
                    .rotateX(toRadians(-32 * draw + 17 * kick))
                    .scale(1 + .17 * draw, 1 + .1 * draw, 1 + .17 * draw);
            }
        } else if (name.startsWith("mandible_")) {
            int side = name.endsWith("-1") ? -1 : 1;
            out.rotateY(toRadians(-side * (32 * jaw + 8 * open + 13 * collapse)))
                .rotateZ(toRadians(side * (12 * jaw + 5 * hurt)));
        } else switch (name) {
            case "body" -> body(out, turn);
            case "launcher" -> out.translate(0, 0, throat + .24 * open - 1.29 * thrust);
            case "will_core" -> out.translate(0, .56 * load + .23 * breath + .89 * open, -.79 * open);
            case "will_inner" -> out.rotateZ(toRadians(39 * load - 17 * kick + 48 * open));
            case "mask" -> out.translate(0, 1.77 * open + .31 * load + .78 * bloom, .34 * hurt - .61 * kick)
                .rotateX(toRadians(9 * hurt + 10 * load - 8 * kick - .24 * nod))
                .rotateY(toRadians(-.47 * twist));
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
        } else if (name.startsWith("corolla_")) {
            double wave = .65 + .35 * Math.cos(hive.tick * .26 - (name.charAt(8) - '0') * Math.PI / 3);
            power = .13 + .45 * hive.load + .76 * hive.kick + .84 * hive.open + hive.bloom * wave;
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
