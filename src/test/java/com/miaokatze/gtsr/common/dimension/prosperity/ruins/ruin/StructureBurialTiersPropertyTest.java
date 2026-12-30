// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.ruins.ruin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

/** Guards historical commit 1cdc880e (biome-tiered structure burial clamping, determinism, and ceiling geometry). */
class StructureBurialTiersPropertyTest {

    @Property(tries = 200)
    void floorAndBurialDepthAlwaysClampedWithinVerifiedCeiling(@ForAll @IntRange(min = -5, max = 20) int ceiling,
        @ForAll @IntRange(min = -3, max = 10) int rosterIndex) {
        int floor = StructureBurialTiers.floorDepthFor(ceiling, rosterIndex);
        int burial = StructureBurialTiers.burialDepthFor(ceiling, rosterIndex);
        int top = Math.max(0, ceiling);
        assertEquals(floor, burial);
        assertTrue(floor >= 0 && floor <= top);
        if (rosterIndex == 2) {
            assertEquals(top, floor);
        } else if (rosterIndex < 0 || rosterIndex >= StructureBurialTiers.DEPTH_TIER_BY_ROSTER.length) {
            assertEquals(0, floor);
        }
    }

    @Property(tries = 200)
    void depthAtRespectsWindowAndIsDeterministic(@ForAll long salt, @ForAll int a, @ForAll int b,
        @ForAll @IntRange(min = -2, max = 16) int ceiling, @ForAll @IntRange(min = -2, max = 16) int legacyTop,
        @ForAll @IntRange(min = -2, max = 8) int rosterIndex) {
        int first = StructureBurialTiers.depthAt(salt, a, b, ceiling, legacyTop, rosterIndex);
        int second = StructureBurialTiers.depthAt(salt, a, b, ceiling, legacyTop, rosterIndex);
        assertEquals(first, second);
        int top0 = Math.max(0, ceiling);
        int floor = StructureBurialTiers.floorDepthFor(top0, rosterIndex);
        int top = Math.min(top0, Math.max(Math.max(0, legacyTop), floor));
        assertTrue(first >= floor && first <= top);
    }

    @Property(tries = 200)
    void ceilingForRespectsGeometricHalfAndMinExposedPct(@ForAll @IntRange(min = 1, max = 5) int sizeX,
        @ForAll @IntRange(min = 1, max = 11) int sizeY, @ForAll @IntRange(min = 1, max = 5) int sizeZ,
        @ForAll long solidMask) {
        StructureBurialTiers.CharDisc disc = (y, x, z) -> {
            int bit = (y * 25 + z * 5 + x) & 63;
            return ((solidMask >>> bit) & 1L) != 0L ? '#' : ' ';
        };
        int ceiling = StructureBurialTiers.ceilingFor(sizeX, sizeY, sizeZ, disc);
        if (sizeY < 3) {
            assertEquals(0, ceiling);
            return;
        }
        assertTrue(ceiling >= 0 && ceiling <= (sizeY - 1) / 2);
        int total = 0;
        int above = 0;
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    if (disc.charAt(y, x, z) == '#') {
                        total++;
                        if (y >= ceiling) above++;
                    }
                }
            }
        }
        if (total == 0) {
            assertEquals(0, ceiling);
        } else {
            assertTrue(above * 100L >= (long) total * StructureBurialTiers.CEILING_MIN_EXPOSED_PCT);
        }
    }
}
