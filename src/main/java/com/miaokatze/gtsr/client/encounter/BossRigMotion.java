// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.MimeticClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalCrush;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalSilence;

/** Server combat clocks drive the articulated rigs, including clients joining mid-transition. */
public final class BossRigMotion {

    // Indices match the synchronized server skill IDs. Every action is authored in server ticks.
    private static final String[] FOUNDRY = { "idle", "seismic_impact", "gravity_salvo", "fault_chain", "fault_line",
        "terminal_quake", "pincer", "overload", "pincer", "terminal_quake", "overload" };
    private static final String[] HIVE = { "idle", "summon_brood", "command_pulse", "brood_ring", "brood_mortar",
        "recall", "wing_wheel", "split_eggs", "split_eggs", "brood_mortar", "recall" };
    private static final String[] KING = { "idle", "silent_edict", "sound_vacuum", "crown_gaze", "royal_shock",
        "royal_sweep", "seal_slash", "crown_orbit", "royal_shock", "seal_slash", "crown_orbit" };

    private BossRigMotion() {}

    /** Each form has one key pose. The phase already points at the destination while the lock counts down. */
    static double formTick(int phase, int remaining, float partial) {
        int span = BossVitality.SHIFT_TICKS;
        int end = (Math.min(4, Math.max(1, phase)) - 1) * span;
        return Math.max(0, end - Math.min(span, Math.max(0, remaining - (double) partial)));
    }

    static String industrialClip(boolean foundry, int skill) {
        String[] actions = foundry ? FOUNDRY : HIVE;
        return skill > 0 && skill < actions.length ? actions[skill] : "idle";
    }

    static String kingClip(int skill) {
        return skill > 0 && skill < KING.length ? KING[skill] : "idle";
    }

    // Contacts in clip time, except the two gravity cycles which use the unwrapped server clock.
    private static final int[] COURT_CONTACT = { 0, 64, 50, 44, 52, 52, 56, 48, 60 };
    private static final int[] KING_CONTACT = { 0, RoyalCrush.FIRST, RoyalSilence.FIRST,
        EntitySilentKing.METEOR_IMPACT_TICKS, 24, 14, 32, 42, RoyalGravity.FIRST, 19, 28 };

    static int contact(String code, int skill) {
        if (code.equals("dc-02")) return Math.max(0, FoundryClock.contact(skill, 0));
        if (code.equals("dc-08")) return Math.max(0, HiveClock.contact(skill, 0));
        if (code.equals("do-02")) return Math.max(0, MimeticClock.contact(skill, 0));
        int[] beats = switch (code) {
            case "do-01" -> COURT_CONTACT;
            case "dc-10" -> KING_CONTACT;
            default -> null;
        };
        return beats != null && skill > 0 && skill < beats.length ? beats[skill] : 0;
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

    /** One hand turns edge-on, holds a flat press, then rolls the same wrist out over the reprise. */
    static final class Crush {

        double reach, edge, pressure, snap, settle, turn, sweep;

        void sample(double tick, int phase) {
            double first = RoyalCrush.contact(0), release = RoyalCrush.end(phase);
            double secondStart = RoyalCrush.contact(1) - RoyalCrush.LOAD;
            boolean reprise = phase >= 2 && tick >= secondStart;
            double contact = reprise ? RoyalCrush.contact(1) : first;
            double load = contact - RoyalCrush.LOAD;
            // Keep the palm out between the two presses. Only the wrist unweights and rolls inward.
            double back = smooth((release - tick) / (RoyalCrush.RECOVERY - 6));
            double relax = phase >= 2 && !reprise ? smooth((secondStart - tick) / (secondStart - first - 4)) : back;
            reach = smooth(tick / (first - RoyalCrush.LOAD)) * back;
            edge = smooth(tick / 8) * smooth((first - RoyalCrush.LOAD - tick) / 6);
            pressure = RoyalCrush.pressure(tick - load) * relax;
            snap = smooth((tick - contact + 3) / 3) * relax;
            settle = smooth((tick - contact) / 3) * relax;
            turn = phase >= 2 ? smooth((tick - first - 4) / (secondStart - first - 4)) * back : 0;
            sweep = reprise ? smooth((tick - secondStart) / (RoyalCrush.LOAD - 1)) * back : 0;
        }
    }

    /** Raise a finger to the mask, listen, cut the sound, then turn the palm inward. */
    static final class Silence {

        double lift, wrist, listen, cut, reverse, close;

        void sample(double tick, int phase) {
            double first = RoyalSilence.contact(0), second = RoyalSilence.contact(1);
            double back = smooth((RoyalSilence.end(phase) - tick) / (RoyalSilence.RECOVERY - 3));
            lift = smooth(tick / 16) * back;
            wrist = smooth((tick - 4) / 12) * back;
            listen = RoyalSilence.hush(tick - first + RoyalSilence.LISTEN) * smooth((first + 2 - tick) / 4);
            cut = smooth((tick - first + 3) / 3) * back;
            reverse = phase >= 2 ? smooth((tick - first - 4) / 8) * back : 0;
            close = phase >= 2 ? RoyalSilence.hush(tick - second + RoyalSilence.LISTEN) * back : 0;
        }
    }

    /** The star starts to fall before target tracking ends. The watcher clears on impact. */
    static final class Meteor {

        double reach, draw, cast, gaze, fall, landing;

        void sample(double tick) {
            double warning = EntitySilentKing.METEOR_WARNING_TICKS;
            double impact = EntitySilentKing.METEOR_IMPACT_TICKS;
            reach = smooth(tick / (warning - 2));
            draw = smooth((tick - 3) / (warning - 3));
            cast = smooth((tick - warning) / 4);
            gaze = smooth((tick - warning) / (EntitySilentKing.METEOR_TRACKING_TICKS - warning));
            double progress = Math.max(0, (tick - warning) / (impact - warning));
            fall = smooth(progress * progress);
            landing = smooth((tick - impact + 5) / 4);
        }
    }

    /** The hands stay planted. The first ring opens from the sternum, the outer one unwinds in reverse. */
    static final class Domain {

        double rise, stroke, prepare, returnStroke;

        void sample(double tick, int phase) {
            double beat = contact("dc-10", EntitySilentKing.SKILL_SHOCK);
            double release = phase < 3 ? smooth((2 * beat - tick) / 13) : 1;
            rise = smooth(tick / 14) * release;
            prepare = phase >= 3 ? smooth((tick - beat - 6) / 10) : 0;
            stroke = smooth((tick - beat + 5) / 5) * smooth((beat + 10 - tick) / 7);
            returnStroke = phase >= 3 ? smooth((tick - 2 * beat + 5) / 5) : 0;
        }

        double open(int rank) {
            double step = smooth((rise - rank * .14) / .58);
            return step * (1 - .54 * prepare) + .34 * stroke + .94 * returnStroke;
        }
    }

    /** Sleeve angles and palm orientation in the seated king's frame, relative to the armrest. */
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
        double bend, twist, lean, nod, gaze, tilt, crest, seal, mantle;
        private int firstPull, firstGap, currentSkill;

        void sample(int skill, double tick, int phase, int direction, double heading, int gap) {
            if (currentSkill != skill) {
                currentSkill = skill;
                firstPull = firstGap = 0;
            }
            left.set(0, 0, 0, 0, 0, 0, 0);
            right.set(0, 0, 0, 0, 0, 0, 0);
            bend = twist = lean = nod = gaze = tilt = crest = seal = mantle = 0;
            switch (skill) {
                case EntitySilentKing.SKILL_SWEEP -> pull(tick, phase, direction);
                case EntitySilentKing.SKILL_SEAL -> slash(tick);
                case EntitySilentKing.SKILL_ORBIT -> orbit(tick, phase, heading);
                case EntitySilentKing.SKILL_EDICT -> edict(tick, gap);
                case EntitySilentKing.SKILL_VERDICT -> verdict(tick);
            }
        }

        private void verdict(double tick) {
            double last = EntitySilentKing.royalImpact(EntitySilentKing.SKILL_VERDICT, 4);
            for (int i = 0; i < 4; i++) {
                double t = tick - EntitySilentKing.royalImpact(EntitySilentKing.SKILL_VERDICT, i);
                double up = smooth((t + (i == 0 ? 25 : 13)) / (i == 0 ? 19 : 8)) * smooth((13 - t) / 10);
                if (up == 0) continue;
                int side = i % 2 == 0 ? -1 : 1;
                double down = smooth((t + 4) / 4) * up;
                double angle = i * Math.PI / 6;
                Arm hand = side < 0 ? left : right;
                hand.set(
                    .25 * up - .45 * down,
                    side * (6 + 18 * Math.sin(angle)) * up,
                    (68 + 7 * Math.cos(angle)) * up - 42 * down,
                    -side * 5 * up,
                    side * 15 * up,
                    78 * up - 68 * down,
                    side * (22 * up - 28 * down));
                twist -= side * (6 * up - 3 * down);
                gaze -= side * 6 * up;
                bend += 2 * up - 6 * down;
                nod -= 4 * down;
                seal += 30 * down;
            }
            // The last stamp is the throne itself. Both wrists stop, then the crown sinks and recovers last.
            double t = tick - last;
            double gather = smooth((t + 9) / 5) * smooth(-t / 4);
            double press = smooth((t + 4) / 4) * smooth((12 - t) / 9);
            double bow = smooth((t + 1) / 3) * smooth((12 - t) / 8);
            if (gather > 0) {
                for (int side = -1; side <= 1; side += 2) {
                    Arm hand = side < 0 ? left : right;
                    hand.lift += .24 * gather;
                    hand.pitch += 19 * gather;
                    hand.palmPitch += 27 * gather;
                }
            }
            bend += 3 * gather - 6 * press;
            nod += 3 * gather - 10 * bow;
            crest = -3 * bow;
            seal += 45 * press;
        }

        private void edict(double tick, int gap) {
            // On each contact the warning already points at the next gap. Keep the first packet's polarity.
            int first = EntitySilentKing.royalImpact(EntitySilentKing.SKILL_EDICT, 0);
            if (gap != 0 && firstGap == 0) {
                int warning = tick < first ? 0 : Math.min(3, 1 + (int) ((tick - first) / 14));
                firstGap = warning % 2 == 0 ? gap : -gap;
            }
            double up = smooth(tick / 12) * smooth((73 - tick) / 9);
            double shift = 1, look = 1, clap = 0;
            for (int i = 0; i < 4; i++) {
                double t = tick - EntitySilentKing.royalImpact(EntitySilentKing.SKILL_EDICT, i);
                if (i > 0) {
                    int sign = i % 2 == 0 ? 1 : -1;
                    look += 2 * sign * smooth((t + 12) / 5);
                    shift += 2 * sign * smooth((t + 9) / 5);
                }
                clap += smooth((t + 3) / 3) * smooth((7 - t) / 4);
                mantle += smooth(t / 2) * smooth((8 - t) / 6);
            }
            double sign = firstGap == 0 ? 1 : firstGap;
            shift *= sign * up;
            wall(left, -1, up, shift, clap);
            wall(right, 1, up, shift, clap);
            twist = -7 * shift;
            gaze = -16 * look * sign * up;
            nod = -6 * clap;
            bend = -4 * clap;
            lean = 2 * shift;
        }

        private void wall(Arm hand, int side, double up, double shift, double clap) {
            hand.set(
                .27 * up - .14 * clap,
                side * (32 * clap - 22 * up) - 15 * shift,
                63 * up - 16 * clap + 4 * side * shift,
                side * (-9 * up + 6 * mantle),
                side * (29 * up + 29 * clap),
                139 * up + 12 * clap,
                side * (26 * up - 24 * clap));
        }

        private void orbit(double tick, int phase, double heading) {
            double direction = phase == 4 ? -1 : 1;
            double lift = smooth(tick / 24) * smooth((104 - tick) / 11);
            double beat = 0, eye = 0, flick = 0, trail = 0;
            for (int i = 0; i < 4; i++) {
                double t = tick - EntitySilentKing.impactTick(EntitySilentKing.SKILL_ORBIT, i);
                // Watch the next quarter before the hand travels. The crown follows the flick.
                if (i > 0) {
                    beat += smooth((t + 11) / 7);
                    eye += smooth((t + 14) / 9);
                }
                flick += smooth((t + 4) / 4) * smooth((8 - t) / 5);
                mantle += smooth(t / 2) * smooth((9 - t) / 7);
                trail += smooth((t + 1) / 4) * smooth((10 - t) / 7);
            }
            double target = heading + direction * beat * Math.PI / 2;
            double sight = heading + direction * eye * Math.PI / 2;
            // The west-facing king's +X is world -Z. Keep the wrist in front even on the rear arc.
            double lateral = -Math.sin(target), depth = -Math.cos(target);
            orbitArm(left, -1, lift, lateral, depth, flick, direction);
            orbitArm(right, 1, lift, lateral, depth, flick, direction);
            twist = -8 * lateral * lift;
            gaze = 16 * Math.sin(sight) * lift;
            nod = 5 * Math.cos(sight) * lift;
            lean = -direction * 3 * flick;
            crest = direction * (9 * trail - 3 * flick);
            seal = direction * (90 * beat + 20 * flick + 90 * smooth((tick - 93) / 11));
        }

        private void orbitArm(Arm hand, int side, double lift, double lateral, double depth, double flick,
            double direction) {
            double active = lift * (.5 + .5 * side * lateral);
            hand.set(
                (.21 + .17 * flick) * active,
                -24 * lateral * lift,
                20 * lift + (34 - 9 * depth + 18 * flick) * active,
                (-9 * side + direction * 8 * mantle) * active,
                -33 * lateral * lift,
                24 * lift + 68 * active + 36 * flick * active,
                direction * (69 * flick - 29) * active);
        }

        private void slash(double tick) {
            // The meteor can hand the same shoulder straight into the first guard on the tracking lock.
            double guard = smooth(tick / 18) * smooth((72 - tick) / 13);
            double first = smooth((tick - 28) / 4) * smooth((43 - tick) / 8);
            double second = smooth((tick - 46) / 6) * smooth((68 - tick) / 11);
            double cross = first + second, cut = first - second;
            double high = smooth((tick - 6) / 15) - 2 * smooth((tick - 35) / 10);
            double blade = (high * (1 - cross) + .9 * cut) * guard;
            slashArm(left, -1, guard, cross, blade, second);
            slashArm(right, 1, guard, cross, blade, second);
            twist = 9 * blade - 15 * cut;
            bend = 2 * guard - 5 * first - 8 * second;
            nod = -3 * guard - 4 * second;
            gaze = -8 * blade;
            crest = -4 * cut;
            seal = 45 * cut;
        }

        private void slashArm(Arm hand, int side, double guard, double cross, double blade, double heavy) {
            // Cross in projection but pass one cuff above the other. The crest remains at their intersection.
            double arc = side * blade;
            hand.set(
                .16 * guard + .18 * arc - .24 * heavy,
                side * (57 * cross - 12 * guard),
                45 * guard + 24 * arc - 4 * heavy,
                -6 * side * guard,
                12 * side * guard,
                84 * guard + 25 * arc,
                side * (19 * guard - 85 * cross));
        }

        private void pull(double tick, int phase, int direction) {
            // The watcher changes to the next warning on the hit tick itself. Retain the old hook for six ticks.
            double first = EntitySilentKing.GRAVITY_WINDUP_TICKS;
            if (firstPull == 0 && (tick < first || phase == 1)) firstPull = direction;
            else if (firstPull == 0 && direction > 1) firstPull = direction ^ 1;
            boolean second = phase >= 2 && tick >= first + 10;
            double t = tick - first - (second ? 24 : 0);
            int axis = second || firstPull == 0 ? direction : firstPull;
            int side = axis == 4 ? 1 : axis == 5 ? -1 : second ? 1 : -1;
            double hold = second ? 1 : smooth(((phase >= 2 ? 10 : 21) - t) / (phase >= 2 ? 4 : 15));
            double shoulder = smooth((t + first) / 8) * hold;
            double hook = smooth((t + 9) / 9) * hold;
            double tug = smooth((t + 4) / 4) * hold;
            boolean lateral = axis >= 4;
            Arm hand = side < 0 ? left : right;
            double pitch = axis == 1 ? 190 : lateral ? 10 : 100;
            hand.set(
                .29 * shoulder - .14 * tug,
                -side * (lateral ? 23 : 6) * tug,
                45 * shoulder + (axis == 1 ? 41 : axis == 3 ? 24 : 7) * tug,
                side * 6 * hook,
                axis == 3 ? 180 * hook : 0,
                pitch * hook,
                side * (lateral ? 84 : -6) * hook);
            lean = side * (3 * shoulder - 6 * tug);
            twist = side * (7 * hook - 10 * tug);
            bend = -4 * shoulder + 7 * tug;
            nod = (axis == 1 ? 12 : -5) * tug;
            gaze = -side * (lateral ? 16 : 5) * hook;
        }
    }

    /** The hand, paving and camera must use the same strength for a given contact. */
    public static double throneForce(int beat) {
        return Throne.FORCE[beat];
    }

    /** Sample both hands from the unwrapped server clock, including a late join during suspension. */
    static final class Throne {

        private static final double[] FORCE = { .67, .78, .89, 1 };
        double focus, high, strike, breath, swing;
        private double arm, flip, follow, first, both;

        void sample(double tick) {
            double lift = RoyalGravity.contact(0), drop = RoyalGravity.contact(1);
            double reprise = RoyalGravity.contact(2), slam = RoyalGravity.contact(3);
            boolean second = tick >= reprise;
            double age = tick - (second ? reprise : lift);
            high = RoyalGravity.rise(age);
            flip = RoyalGravity.inversion(age);

            // The first hand gathers alone. Bring both elbows forward during the second warning.
            follow = smooth((tick - drop - 2) / 7);
            double gather = .24 * smooth(tick / lift) * (1 - smooth((tick - drop + 8) / 8))
                + .30 * smooth((tick - drop - 3) / (reprise - drop - 3)) * (1 - smooth((tick - slam + 8) / 8));
            double tension = smooth((age - RoyalGravity.FALL + 7) / 7);
            double reach = second ? .96 + .04 * tension : .72 + .05 * tension;
            arm = gather + high * (reach - gather);
            focus = smooth((tick - 3) / 14) - smooth((tick - drop + 1) / 9);
            breath = Math.sin(tick * .125);
            swing = Math.sin((tick - 2) * .44);

            // The chest commits first. The palm lands squarely and stays planted as the torso recovers.
            strike = smooth((age - RoyalGravity.FALL) / (RoyalGravity.HOLD - RoyalGravity.FALL))
                * (1 - smooth((age - RoyalGravity.HOLD - 1) / (second ? 10 : 7)));
            first = smooth((tick - drop + 4) / 4) - smooth((tick - drop - 2) / 6);
            both = smooth((tick - slam + 4) / 4) - smooth((tick - slam - 3) / (RoyalGravity.END - slam - 3));
        }

        double arm(int side) {
            return side > 0 ? arm : arm * (.08 + .92 * follow);
        }

        double flip(int side) {
            return side > 0 ? flip : flip * follow;
        }

        double planted(int side) {
            return side > 0 ? first + both : both;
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
