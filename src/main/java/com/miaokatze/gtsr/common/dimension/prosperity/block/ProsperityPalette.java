// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.block;

/** World-space contours shared by the ground and the exposed faces of cut banks. */
public final class ProsperityPalette {

    private ProsperityPalette() {}

    // Two long, oblique folds and a shorter ripple. The masks also wrap continuously at negative coordinates.
    private static int fold(int u) {
        return Math.abs((u & 255) - 128);
    }

    private static int relief(int x, int z) {
        return fold(2 * x + z) + (fold(3 * z - x) >> 1) + (fold(7 * x - 5 * z) >> 3);
    }

    /** A tilted mineral seam tapers out above the red bed. All faces at a corner use the same rock. */
    public static int stratum(int x, int y, int z) {
        int level = (y + (relief(x, z) >> 5)) & 31;
        if (level == 6 || level == 7 || level == 22) return 2;
        if (level == 8 && fold(x + 3 * z) < 48) return 3;
        return level >= 4 && level <= 10 || level >= 19 && level <= 24 || level == 29 ? 1 : 0;
    }

    // Vary the painted top only slightly. Multiplying by the full biome grass colour would double-tint it.
    static int groundTint(int x, int y, int z) {
        int warmth = Math.max(-24, Math.min(24, (relief(x, z) - 104) / 2 + 72 - y));
        int cool = Math.max(0, -warmth);
        int warm = Math.max(0, warmth);
        return (255 - cool) << 16 | (255 - (warm >> 1)) << 8 | (255 - warm);
    }
}
