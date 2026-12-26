// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;

/** World-space, server-authored gravity paths; callers retain the exact damage footprint underneath. */
public final class RoyalSkillVisual {

    // The throne keeps the original layer visibility and emissive keys. Its joints use server time directly.
    private static final int[][] POSES = { { 24, 48, 44 }, { 32, 52, 32, 52, 72 }, { 42, 58, 74, 90, 74, 78 } };

    private RoyalSkillVisual() {}

    public static double poseTime(int id, double tick) {
        int index = id - EntitySilentKing.SKILL_THRONE;
        if (index < 0 || index >= POSES.length) return tick;
        int[] poses = POSES[index];
        int start = 0, from = 0;
        for (int beat = 0; beat < poses.length; beat++) {
            boolean recovery = beat == poses.length - 1;
            int end = recovery ? switch (id) {
                case EntitySilentKing.SKILL_THRONE -> RoyalGravity.END;
                case EntitySilentKing.SKILL_VERDICT -> RoyalGravity.VERDICT_END;
                default -> start + 12;
            } : EntitySilentKing.royalImpact(id, beat);
            if (tick <= end) return from + (poses[beat] - from) * (tick - start) / (end - start);
            from = poses[beat];
            start = end;
        }
        return from;
    }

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
