// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

/** The king's wrist, the captured player and the loose floor all use the same two commands. Times are in ticks. */
public final class RoyalGravity {

    public static final int FIRST = 22, REPRISE = 48;
    public static final int APEX = 10, FALL = 24, HOLD = 32;
    public static final int END = FIRST + REPRISE + HOLD + 12;

    private RoyalGravity() {}

    public static int contact(int beat) {
        return FIRST + (beat / 2) * REPRISE + (beat & 1) * HOLD;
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
        if (age >= APEX && age <= FALL) return 1;
        double d = age < APEX ? 1 - age / APEX : (age - FALL) / (HOLD - FALL);
        return 1 - d * d;
    }

    public static double lift(double age, boolean second) {
        return rise(age) * (second ? 4.8 : 3.6);
    }

    /** Turn around the sight line. The horizon settles before the descent, then rights itself by contact. */
    public static double inversion(double age) {
        if (age <= 1 || age >= HOLD) return 0;
        if (age >= 12 && age <= FALL) return 1;
        double t = age < 12 ? (age - 1) / 11 : (HOLD - age) / (HOLD - FALL);
        return t * t * (3 - 2 * t);
    }
}
