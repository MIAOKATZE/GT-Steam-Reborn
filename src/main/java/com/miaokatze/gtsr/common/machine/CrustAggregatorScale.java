// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

public final class CrustAggregatorScale {

    private static final int[] COST_FACTORS = { 1, 4, 16, 64, 128 };

    private CrustAggregatorScale() {}

    static int tier(int tier) {
        return tier >= 1 && tier <= 5 ? tier : 1;
    }

    public static int factor(int tier) {
        return 1 << (tier(tier) - 1);
    }

    public static int costFactor(int tier) {
        return COST_FACTORS[tier(tier) - 1];
    }

    public static int cost(int modules) {
        return modules > 0 ? 1 + modules * (modules - 1) / 2 : 0;
    }

    public static double increase(int moduleCost) {
        return 100.0d * Math.max(0, moduleCost - 1);
    }

    static int draws(int modules, int tier) {
        return modules * factor(tier);
    }

    static double scale(double base, int modules, int tier) {
        return base * cost(modules) * costFactor(tier);
    }

    public static long steamPerSecond(boolean dense, double multiplier) {
        int base = dense ? MTECrustMatterAggregator.DENSE_STEAM_PER_TICK
            : MTECrustMatterAggregator.NORMAL_STEAM_PER_TICK;
        return (long) (20.0d * Math.ceil(base * multiplier));
    }
}
