// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

/** The mute sign, listening interval and closing palm are driven by the same watched cast clock. */
public final class RoyalSilence {

    public static final int FIRST = 36, REPRISE = 24, LISTEN = 12, RECOVERY = 14;

    private RoyalSilence() {}

    public static int contact(int beat) {
        return FIRST + REPRISE * beat;
    }

    public static int end(int phase) {
        return contact(phase >= 2 ? 1 : 0) + RECOVERY;
    }

    public static int remaining(int sequence, boolean warning, int duration, int castTick) {
        int impact = contact((sequence & 31) / 4);
        int start = warning ? impact - duration : impact;
        return Math.max(0, duration - Math.max(0, castTick - start));
    }

    public static double hush(double elapsed) {
        double t = Math.max(0, Math.min(1, elapsed / LISTEN));
        return t * t * (3 - 2 * t);
    }
}
