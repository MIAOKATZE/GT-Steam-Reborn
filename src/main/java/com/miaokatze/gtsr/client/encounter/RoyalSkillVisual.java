// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;

/** World-space, server-authored gravity paths; callers retain the exact damage footprint underneath. */
public final class RoyalSkillVisual {

    private RoyalSkillVisual() {}

    /** King chooses world-axis directions on the server; zero is the compatible upward fallback. */
    public static double[] direction(int id) {
        return id == 2 ? new double[] { -1, 0, 0 }
            : id == 3 ? new double[] { 1, 0, 0 }
                : id == 4 ? new double[] { 0, 0, -1 } : id == 5 ? new double[] { 0, 0, 1 } : new double[] { 0, 1, 0 };
    }

    public static double meteorHeight(double tick) {
        double progress = Math.max(
            0,
            Math.min(
                1,
                (tick - EntitySilentKing.METEOR_WARNING_TICKS)
                    / (double) (EntitySilentKing.METEOR_IMPACT_TICKS - EntitySilentKing.METEOR_WARNING_TICKS)));
        return 32 * (1 - progress * progress);
    }
}
