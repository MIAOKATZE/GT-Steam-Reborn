// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.UUID;

/** The hand, the floor and the players underneath it share one clock. All times are in ticks. */
public final class RoyalCrush {

    public static final int FIRST = 30, REPRISE = 28, LOAD = 16, RECOVERY = 14, AFTER = 12;
    public static final UUID WEIGHT = UUID.fromString("0a49ab17-23d7-485b-bc91-36a27840349a");

    private RoyalCrush() {}

    public static int contact(int beat) {
        return FIRST + beat * REPRISE;
    }

    public static int end(int phase) {
        return contact(phase >= 2 ? 1 : 0) + RECOVERY;
    }

    public static int remaining(int sequence, boolean warning, int duration, int castTick) {
        int impact = contact((sequence & 31) / 4);
        int start = warning ? impact - duration : impact;
        return Math.max(0, duration - Math.max(0, castTick - start));
    }

    /** Time from the start of the load. Seat the weight, hold the wrist, then drive through the last three ticks. */
    public static double pressure(double elapsed) {
        if (elapsed <= 0) return 0;
        if (elapsed >= LOAD) return 1;
        if (elapsed < 9) return .60 * ease(elapsed / 9);
        if (elapsed < 13) return .60 + .09 * ease((elapsed - 9) / 4);
        return .69 + .31 * ease((elapsed - 13) / (LOAD - 13));
    }

    private static double ease(double t) {
        return t * t * (3 - 2 * t);
    }
}
