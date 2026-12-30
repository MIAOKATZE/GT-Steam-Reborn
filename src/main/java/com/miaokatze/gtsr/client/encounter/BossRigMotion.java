// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;

/** Server combat clocks drive the articulated rigs, including clients joining mid-transition. */
public final class BossRigMotion {

    private BossRigMotion() {}

    /** Each form has one key pose. The phase already points at the destination while the lock counts down. */
    static double formTick(int phase, int remaining, float partial) {
        int span = BossVitality.SHIFT_TICKS;
        int end = (Math.min(4, Math.max(1, phase)) - 1) * span;
        return Math.max(0, end - Math.min(span, Math.max(0, remaining - (double) partial)));
    }

    static String industrialClip(boolean foundry, int skill) {
        return foundry ? FoundryClock.clip(skill) : HiveClock.clip(skill);
    }

    static String kingClip(int skill) {
        return RoyalTechniques.clip(skill);
    }

    static int contact(String code, int skill) {
        if (code.equals("dc-02")) return Math.max(0, FoundryClock.contact(skill, 0));
        if (code.equals("dc-08")) return Math.max(0, HiveClock.contact(skill, 0));
        if (code.equals("do-02")) return Math.max(0, ObserverClock.contact(skill, 0));
        if (code.equals("do-01")) return Math.max(0, CourtClock.contact(skill, 0));
        return code.equals("dc-10") && RoyalTechniques.count(skill) > 0 ? RoyalTechniques.impact(skill, 0) : 0;
    }

    static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    /** Raise under load, drive through contact, then rebound and settle. Zero outside the accent. */
    static double drive(double relative) {
        if (relative < -5) return smooth((relative + 19) / 14);
        if (relative < 0) return 1 - 2 * smooth((relative + 5) / 5);
        if (relative < 6) return -1 + 1.18 * smooth(relative / 6);
        return .18 * (1 - smooth((relative - 6) / 8));
    }

    static final class Arm {

        double lift, yaw, pitch, roll, palmYaw, palmPitch, palmRoll;

        void set(double lift, double yaw, double pitch, double roll, double palmYaw, double palmPitch,
            double palmRoll) {
            this.lift = lift;
            this.yaw = yaw;
            this.pitch = pitch;
            this.roll = roll;
            this.palmYaw = palmYaw;
            this.palmPitch = palmPitch;
            this.palmRoll = palmRoll;
        }
    }

    /** Sample the whole command once, so the shoulder, wrist and gaze agree even when a bone is culled. */
    static final class Command {

        final Arm left = new Arm(), right = new Arm();
        double bend, twist, lean, nod, gaze, tilt, crest, seal, mantle, spread;
        int slot, phase;
        double time;

        private double hold(double a, double b, double c, double d) {
            return smooth((time - a) / (b - a)) * smooth((d - time) / (d - c));
        }

        private double pulse(double a, double b) {
            double p = Math.max(0, Math.min(1, (time - a) / (b - a)));
            return Math.sin(Math.PI * p);
        }

        void sample(int skill, double tick, int stage) {
            time = tick;
            slot = skill;
            phase = stage;
            int recover = RoyalTechniques.recovery(skill);
            spread = smooth(time / 23) * smooth((recover - time) / 14);
            left.set(0, 0, 0, 0, 0, 0, 0);
            right.set(0, 0, 0, 0, 0, 0, 0);
            bend = twist = lean = nod = gaze = tilt = crest = seal = mantle = 0;
            switch (skill) {
                case EntitySilentKing.SKILL_ECHO -> {
                    // Keep the forearm on the armrest. The wrist snaps shut before the weight reaches the chest.
                    double finger = hold(10, 31, 34, 40), tap = hold(35, 40, 41, 48);
                    double rebound = pulse(41, 54);
                    left.set(
                        .04 * finger,
                        -5 * finger,
                        7 * finger,
                        0,
                        -12 * finger,
                        62 * finger + 9 * rebound,
                        21 * finger);
                    twist = 6 * finger - 4 * tap;
                    bend = 3 * finger - 7 * tap;
                    nod = -11 * tap + 4 * rebound;
                    mantle = pulse(37, 54);
                    seal = 47 * finger - 21 * tap;
                }
                case EntitySilentKing.SKILL_PULSE -> {
                    double wrist = hold(12, 42, 64, 92), drift = hold(33, 55, 68, 90);
                    double up = hold(6, 39, 63, 86);
                    left.set(.17 * up, -22 * drift, 32 * up, -3 * up, 10 * drift, 45 * up, 94 * wrist);
                    gaze = 19 * hold(17, 48, 70, 88);
                    lean = 9 * drift;
                    twist = -11 * drift;
                    right.set(.11 * up, -16 * drift, 16 * up, 5 * drift, 0, 19 * up, -28 * wrist);
                    tilt = 12 * wrist - 6 * pulse(69, 93);
                    mantle = pulse(35, 80);
                    seal = 62 * wrist - 36 * drift;
                }
                case EntitySilentKing.SKILL_SHOCK -> {
                    double up = hold(3, 29, 47, 70), sweep = hold(24, 37, 41, 67);
                    double swing = 58 * sweep - 23 * pulse(0, 33) - 8 * pulse(44, 69);
                    left.set(.16 * up, swing, 31 * up, 9 * sweep, swing, 28 * up, 72 * up);
                    double counter = pulse(17, 49);
                    right.set(.11 * counter, -22 * counter, 16 * counter, 0, 0, 19 * counter, -31 * counter);
                    twist = 17 * sweep - 9 * pulse(4, 29);
                    gaze = 19 * sweep;
                    lean = 8 * sweep - 4 * pulse(46, 68);
                    mantle = pulse(25, 65);
                }
                case EntitySilentKing.SKILL_SWEEP -> {
                    int last = RoyalTechniques.impact(skill, RoyalTechniques.count(skill) - 1);
                    double raised = hold(4, 54, last + 1, last + 25);
                    double order = 0, reach = 0;
                    for (int i = 0; i < RoyalTechniques.count(skill); ++i) {
                        int at = RoyalTechniques.impact(skill, i);
                        double press = hold(at - 7, at, at, at + 9);
                        order += press;
                        reach += (1 + i) * press;
                    }
                    left.set(
                        .29 * raised - .07 * reach,
                        -9 * raised,
                        79 * raised - 7 * reach,
                        -8 * raised,
                        0,
                        88 * raised - 24 * order,
                        156 * hold(7, 34, 49, 63));
                    right.set(.22 * raised, 19 * raised, 41 * raised, 0, 0, 57 * raised - 31 * order, -79 * raised);
                    bend = 5 * raised - 4 * reach;
                    nod = -8 * order;
                    seal = 38 * raised + 16 * reach;
                    mantle = order;
                }
                case EntitySilentKing.SKILL_ORBIT -> {
                    double cast = hold(5, 37, 52, 67), receive = hold(84, 123, 132, 153);
                    right.set(.27 * cast, -12 * cast, 58 * cast, 13 * cast, 0, 55 * cast, 146 * cast);
                    left.set(.27 * receive, 12 * receive, 58 * receive, -13 * receive, 0, 55 * receive, -146 * receive);
                    gaze = 29 * hold(11, 49, 58, 92) - 28 * hold(67, 94, 107, 147);
                    double track = hold(45, 58, 96, 115);
                    double turn = 1 - 2 * smooth((tick - 58) / 38);
                    tilt = -7 * pulse(0, 40) + 6 * track * turn;
                    twist = 13 * (cast - receive) + 10 * track * turn;
                    lean = 6 * (receive - cast);
                    nod = -10 * track + 8 * pulse(96, 134);
                    mantle = pulse(34, 73) + pulse(96, 144);
                }
                case EntitySilentKing.SKILL_SEAL -> {
                    int last = RoyalTechniques.impact(skill, 6);
                    double up = hold(4, 39, last + 4, last + 27), release = pulse(last + 9, last + 54);
                    // Alternate the two commanding hands. Every wrist reaches the bottom on its own nail's tick.
                    double drive = 0, sway = 0;
                    for (int i = 0; i < 7; ++i) {
                        int hit = RoyalTechniques.impact(skill, i);
                        double stroke = hold(hit - 5, hit, hit, hit + 6);
                        drive += stroke;
                        sway += (i % 2 == 0 ? 1 : -1) * stroke;
                    }
                    for (int side = -1; side <= 1; side += 2) {
                        double drop = .5 * (drive - side * sway);
                        Arm hand = side < 0 ? left : right;
                        hand.set(
                            .32 * up - .18 * drop,
                            -side * (21 * up - 14 * drop),
                            67 * up - 28 * drop + 27 * release,
                            side * 8 * up,
                            side * 17 * drop,
                            81 * up - 46 * drop + 34 * release,
                            -side * (106 * up - 59 * drop));
                    }
                    twist = 9 * sway;
                    lean = -4 * sway;
                    bend = 5 * up - 7 * drive;
                    nod = 9 * pulse(24, 51) - 7 * drive + 13 * release;
                    double first = RoyalTechniques.impact(skill, 0);
                    gaze = 9 * sway + 18 * up * (1 - 2 * smooth((tick - first) / (last - first)));
                    tilt = -6 * sway;
                    crest = 5 * release;
                    seal = 60 * up + 22 * drive;
                    mantle = .7 * drive + release;
                }
                case EntitySilentKing.SKILL_CROWN -> {
                    double clasp = hold(76, 103, 111, 124);
                    for (int s = -1; s <= 1; s += 2) {
                        double up = hold(7, 67, 105, s < 0 ? 118 : 124);
                        (s < 0 ? left : right).set(
                            .31 * up,
                            -s * (31 * up - 47 * clasp),
                            66 * up,
                            s * 8 * up,
                            s * 28 * clasp,
                            78 * up,
                            s * (140 * up - 60 * clasp));
                    }
                    seal = 75 * clasp;
                    mantle = 1.4 * pulse(109, 136);
                    nod = 16 * hold(66, 106, 110, 120) - 10 * pulse(116, 139);
                    bend = -5 * pulse(114, 141);
                }
                case EntitySilentKing.SKILL_EDICT -> {
                    double tap = hold(2, 10, 12, 16), salute = hold(13, 24, 30, 40);
                    for (int s = -1; s <= 1; s += 2) (s < 0 ? left : right).set(
                        .25 * salute,
                        -s * 45 * salute,
                        21 * tap + 44 * salute,
                        s * 12 * salute,
                        0,
                        28 * tap + 42 * salute,
                        s * 67 * salute);
                    nod = -9 * pulse(9, 21) + 9 * salute;
                    gaze = 13 * (pulse(2, 20) - pulse(15, 35));
                    bend = -5 * tap + 4 * salute;
                    seal = 85 * salute;
                    mantle = pulse(10, 40);
                }
                case EntitySilentKing.SKILL_WELL -> {
                    double up = hold(0, 25, 134, 160), pass = hold(53, 76, 130, 154);
                    left.set(
                        .22 * up,
                        30 * up - 55 * pass,
                        70 * up - 17 * pass,
                        -6 * up,
                        0,
                        83 * up - 36 * pass,
                        -159 * hold(0, 27, 54, 73) - 16 * pass);
                    gaze = -17 * hold(0, 26, 51, 74) + 21 * hold(54, 78, 136, 164);
                    nod = 8 * hold(0, 27, 54, 80) - 8 * pulse(130, 163);
                    // The world-space release at 54 is fixed. Let the other hand catch the drift after it leaves.
                    double catchUp = hold(55, 79, 130, 158), recoil = pulse(134, 162);
                    right.set(.13 * catchUp, 18 * catchUp, 37 * catchUp, 0, -12 * catchUp, 41 * catchUp, 79 * catchUp);
                    twist = 11 * catchUp;
                    lean = -7 * catchUp + 4 * recoil;
                    mantle = catchUp;
                    seal = 97 * up;
                }
                case EntitySilentKing.SKILL_VERDICT -> verdict(tick);
            }
        }

        private void verdict(double tick) {
            // Cast down each column with the matching hand, then drive the middle one with both wrists.
            for (int i = 0; i < 3; i++) {
                double t = tick - RoyalGravity.verdict(i);
                double up = smooth((t + (i == 0 ? 42 : 16)) / (i == 0 ? 32 : 10)) * smooth((10 - t) / 8);
                if (up == 0) continue;
                double down = smooth((t + 5) / 5) * up;
                for (int side = -1; side <= 1; side += 2) {
                    // The authored rig looks along -Z, so its +X hand is on the viewer's left.
                    if (i != 2 && side != 1 - 2 * i) continue;
                    Arm hand = side < 0 ? left : right;
                    hand.set(
                        .25 * up - .45 * down,
                        side * (i == 2 ? -9 : 14) * up,
                        74 * up - 42 * down,
                        -side * 5 * up,
                        side * 15 * up,
                        78 * up - 68 * down,
                        side * (22 * up - 28 * down));
                    if (i != 2) {
                        twist -= side * (6 * up - 3 * down);
                        gaze -= side * 6 * up;
                    }
                }
                bend = 2 * up - 6 * down;
                nod = -4 * down;
                seal = 30 * down;
                mantle = up + down;
                tilt = i == 2 ? 0 : (1 - 2 * i) * 5 * up;
                return;
            }
            if (tick < RoyalGravity.verdict(2)) return;
            // Scoop from below, close the palms around the prisoner, and pitch both wrists down with the sphere.
            double t = tick - RoyalGravity.IMPACT;
            double settle = smooth((37 - t) / 30);
            double lift = RoyalGravity.gather(tick);
            double close = smooth((tick - RoyalGravity.HIGH) / (RoyalGravity.SEALED - RoyalGravity.HIGH));
            double drop = Math.pow(Math.max(0, Math.min(1, (tick - RoyalGravity.SEALED) / 20)), 2.8);
            double cup = smooth((tick - 114) / 12) * (1 - drop);
            double press = drop * settle;
            for (int side = -1; side <= 1; side += 2) {
                Arm hand = side < 0 ? left : right;
                hand.set(
                    (.13 + .35 * lift) * cup,
                    side * (16 - 31 * close) * cup,
                    (29 + 49 * lift) * cup,
                    side * 9 * cup,
                    -side * 19 * close * cup,
                    (53 + 25 * lift) * cup,
                    side * (108 - 63 * close) * cup);
            }
            bend = 4 * lift * cup - 6 * press;
            nod = 9 * lift * cup - 10 * smooth((t + 3) / 5) * settle;
            crest = -3 * press;
            seal = 70 * close * cup + 116 * press;
            mantle = 6 * lift * cup + 2 * pulse(RoyalGravity.IMPACT - 3, RoyalGravity.IMPACT + 19);
        }

    }

    /** The hand, paving and camera must use the same strength for a given contact. */
    public static double throneForce(int beat) {
        return Throne.FORCE[beat];
    }

    /** Sample both hands from the unwrapped server clock, including a late join during suspension. */
    static final class Throne {

        private static final double[] FORCE = { .72, 1 };
        double focus, high, strike, breath, swing;
        private double arm, flip, follow, contact;

        void sample(double tick) {
            double lift = RoyalGravity.contact(0), drop = RoyalGravity.contact(1);
            double age = tick - lift;
            high = RoyalGravity.rise(age);
            flip = RoyalGravity.inversion(age) * smooth((drop - tick) / 8);

            // The far hand braces only for the descent. The near hand owns the full turn.
            follow = smooth((age - RoyalGravity.INVERTED + 3) / 9);
            double gather = .28 * smooth(tick / lift) * (1 - smooth((tick - drop + 8) / 8));
            double tension = smooth((age - RoyalGravity.FALL + 7) / 7);
            double reach = .96 + .04 * tension;
            arm = gather + high * (reach - gather);
            focus = smooth((tick - 3) / 14) - smooth((tick - drop + 1) / 9);
            breath = Math.sin(tick * .125);
            swing = Math.sin((tick - 2) * .44);

            // The chest commits first. The palm lands squarely and stays planted as the torso recovers.
            strike = smooth((age - RoyalGravity.FALL) / (RoyalGravity.HOLD - RoyalGravity.FALL))
                * (1 - smooth((age - RoyalGravity.HOLD - 1) / 10));
            contact = smooth((tick - drop + 4) / 4) - smooth((tick - drop - 4) / 12);
        }

        double arm(int side) {
            return side > 0 ? arm : arm * (.08 + .92 * follow);
        }

        double flip(int side) {
            return side > 0 ? flip : 0;
        }

        double planted(int side) {
            return contact;
        }

        double follow(int side) {
            return side > 0 ? 1 : follow;
        }
    }

    /** Avoid a dead second half when a 120-frame death clip is held for a 240-tick encounter. */
    static double deathTick(double elapsed, int duration, double frames) {
        if (duration <= 0) return frames;
        double t = Math.max(0, Math.min(1, elapsed / duration));
        return frames * t * (1 + (1 - t) * (Math.max(0, 1 - frames / duration)));
    }

    /** The scarred eye loses its last plate at frame 80 of 120. Match death_a's twenty-tick empty tail. */
    static double scarDeathTick(double elapsed, int duration) {
        double last = Math.max(1, duration - 20);
        return 80 * Math.min(1, elapsed / last) + 40 * Math.max(0, Math.min(1, (elapsed - last) / 20));
    }

    static float facing(float previous, float next, float partial) {
        float delta = (next - previous) % 360;
        if (delta >= 180) delta -= 360;
        if (delta < -180) delta += 360;
        return previous + delta * partial;
    }
}
