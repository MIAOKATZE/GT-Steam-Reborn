// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;

/** World-space, server-authored gravity paths; callers retain the exact damage footprint underneath. */
public final class RoyalSkillVisual {

    // The throne keeps the original layer visibility and emissive keys. Its joints use server time directly.
    private static final int[] THRONE = { 24, 48, 44 }, VERDICT = { 42, 58, 74, 90, 74, 78 };

    private RoyalSkillVisual() {}

    public static double poseTime(int id, double tick) {
        if (id != EntitySilentKing.SKILL_THRONE && id != EntitySilentKing.SKILL_VERDICT) return tick;
        int[] poses = id == EntitySilentKing.SKILL_THRONE ? THRONE : VERDICT;
        int start = 0, from = 0;
        for (int beat = 0; beat < poses.length; beat++) {
            boolean recovery = beat == poses.length - 1;
            int end = recovery ? (id == EntitySilentKing.SKILL_THRONE ? RoyalGravity.END : RoyalGravity.VERDICT_END)
                : EntitySilentKing.royalImpact(id, beat);
            if (tick <= end) return from + (poses[beat] - from) * (tick - start) / (end - start);
            from = poses[beat];
            start = end;
        }
        return from;
    }

    public static double meteorHeight(double tick) {
        double progress = Math.max(0, Math.min(1, (tick - 113) / 11));
        return 9.2 - 7.63 * progress * progress;
    }
}
