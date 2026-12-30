// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;

/** One authoritative clock for the wrists, captive, camera and floor. All times are in server ticks. */
public final class RoyalGravity {

    public static final int FIRST = 40, END = 156, PROTECTION = 36;
    // These are ages since the catch. The physical restraint ends before the camera and armour right themselves.
    public static final int APEX = 10, INVERTED = 34, FALL = 40, HOLD = 48, RIGHTING = 51, UPRIGHT = 65;
    public static final double HEIGHT = 7.5;
    public static final int GATHER = 126, HIGH = 166, SEALED = 196, IMPACT = 216, RELEASE = 220, VERDICT_END = 296;
    public static final int PRISON_SLOT = 3 * 4;
    private static final int[] VERDICT = { 52, 78, 104, GATHER, IMPACT };
    private static final int[] WARN = { 0, 26, 52, 72, GATHER };

    private RoyalGravity() {}

    public static int contact(int beat) {
        return FIRST + beat * HOLD;
    }

    public static int verdict(int beat) {
        return VERDICT[beat];
    }

    public static int warning(int beat) {
        return WARN[beat];
    }

    /** One locked footprint per beat. A player facing the king sees the left-hand column fall first. */
    public static CombatGeometry mark(int skill, int beat, double x, double y, double z, double heading) {
        if (skill == EntitySilentKing.SKILL_VERDICT && beat < 3)
            return lane(x, y, z, heading, beat == 0 ? 8 : beat == 1 ? -8 : 0, 6, 3);
        double radius = skill == EntitySilentKing.SKILL_THRONE ? 4.25 : beat == 3 ? 7 : 9;
        return new CombatGeometry(CombatGeometry.POINT, x, y, z, 0, 0, radius, 0);
    }

    static CombatGeometry lane(double x, double y, double z, double angle, double offset, double reach, double width) {
        double dx = Math.cos(angle), dz = Math.sin(angle);
        x -= dz * offset;
        z += dx * offset;
        return new CombatGeometry(
            CombatGeometry.LINE,
            x - dx * reach,
            y,
            z - dz * reach,
            x + dx * reach,
            z + dz * reach,
            width,
            0);
    }

    /** Damage before vanilla mitigation. Gathering is control only, the merged final impact hits once. */
    public static int amount(int skill, int beat) {
        if (skill == EntitySilentKing.SKILL_THRONE) return beat == 0 ? 24 : 20;
        return beat < 3 ? 24 : beat == 3 ? 0 : 62;
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    /** Use the king's watched clock, even when several client ticks elapse between server updates. */
    public static int remaining(int sequence, boolean warning, int duration, int castTick) {
        int contact = contact((sequence & 31) / 4);
        int begin = warning ? contact - duration : contact;
        return Math.max(0, duration - Math.max(0, castTick - begin));
    }

    /** Elapsed time since a successful catch, not since the start of the cast. */
    public static double rise(double age) {
        if (age <= 0 || age >= HOLD) return 0;
        if (age <= FALL) return smooth(age / APEX);
        double d = (age - FALL) / (HOLD - FALL);
        return 1 - d * d;
    }

    public static double lift(double age) {
        return rise(age) * HEIGHT;
    }

    /** Remain inverted through the landing and the three-tick impact pause. */
    public static double inversion(double age) {
        return smooth((age - APEX) / (INVERTED - APEX)) * smooth((UPRIGHT - age) / (UPRIGHT - RIGHTING));
    }

    public static double gather(double tick) {
        return smooth((tick - GATHER) / (HIGH - GATHER));
    }

    /** The shell meets the floor at IMPACT. Its collapsing core settles over the next four ticks. */
    public static double verdictHeight(double tick, double rest) {
        if (tick < HIGH) return rest + (12 - rest) * gather(tick);
        if (tick < SEALED) return 12;
        if (tick < IMPACT) return 12 - 6.34 * Math.pow((tick - SEALED) / (IMPACT - SEALED), 2.8);
        if (tick < RELEASE) return rest + (5.66 - rest) * Math.pow((RELEASE - tick) / (RELEASE - IMPACT), 1.3);
        return rest;
    }
}
