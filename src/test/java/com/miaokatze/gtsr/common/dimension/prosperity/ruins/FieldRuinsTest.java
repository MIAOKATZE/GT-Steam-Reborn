// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.ruins;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class FieldRuinsTest {

    @Test
    void rewardAndFacingAreIndependentOfTheSilhouette() {
        for (int turn = 0; turn < 4; turn++) {
            for (int form = 0; form < 4; form++) {
                int[] counts = new int[3];
                for (int roll = 0; roll < 16; roll++) {
                    FieldRuins site = new FieldRuins(0, 0, turn << 6 | form << 4 | roll, true);
                    counts[site.reward()]++;
                    assertEquals(RelicShapes.Kind.values()[form], site.kind(0, 0));
                }
                assertEquals(11, counts[0]);
                assertEquals(4, counts[1]);
                assertEquals(1, counts[2]);
            }
        }
    }

    @Test
    void everyOrientationFitsTheOwnerAndBuildsDownToUnevenGround() {
        int[] dx = { 0, 0, -1, 1 }, dz = { -1, 1, 0, 0 };
        for (int turn = 0; turn < 4; turn++) {
            for (RelicShapes.Kind kind : RelicShapes.Kind.values()) {
                int x = -11, z = -22;
                FieldRuins site = new FieldRuins(x, z, turn << 6, false);
                assertTrue(site.fit((i, j) -> {
                    assertEquals(-1, i >> 4);
                    assertEquals(-2, j >> 4);
                    return Math.max(Math.abs(i - x), Math.abs(j - z)) < 3 ? 42 : 45;
                }));
                Set<Integer> blocks = new HashSet<>();
                site.build(kind, (i, y, j, id, meta, flags) -> {
                    assertEquals(-1, i >> 4);
                    assertEquals(-2, j >> 4);
                    assertTrue(blocks.add(y * 256 + (i - x) + 16 * (j - z)));
                    return true;
                });
                assertTrue(blocks.contains(43 * 256));
                assertTrue(blocks.contains(44 * 256));
                for (int v = 0; v <= 3; v++) {
                    int offset = v * (dx[turn] + dz[turn] * 16);
                    assertTrue(blocks.contains(45 * 256 + offset));
                    assertFalse(blocks.contains(46 * 256 + offset));
                    assertFalse(blocks.contains(47 * 256 + offset));
                }
            }
        }
    }

    @Test
    void rejectsWaterLargeDropsAndDeadEndsAndRotatesToOnlyWalkableExit() {
        FieldRuins site = new FieldRuins(0, 0, 0L, true);
        assertFalse(site.fit((i, j) -> i == -2 && j == 3 ? -1 : 48));
        assertFalse(site.fit((i, j) -> i > 2 ? 44 : 48));
        assertFalse(site.fit((i, j) -> Math.abs(i) == 5 || Math.abs(j) == 5 ? 46 : 48));
        assertTrue(site.fit((i, j) -> i == -5 || Math.abs(j) == 5 ? -1 : 48));
        Set<Integer> path = new HashSet<>();
        site.build(RelicShapes.Kind.WINCH, (i, y, j, id, meta, flags) -> {
            if (y == 48 && j == 0) path.add(i);
            return true;
        });
        for (int i = 0; i <= 3; i++) assertTrue(path.contains(i));
    }
}
