// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.ruins;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class RelicShapesTest {

    private static final int CENTER = 8 * 16 + 8;
    private static final int UP = 256;
    private static final int[] STEPS = { 1, -1, 16, -16, UP, -UP };

    @Test
    void everyVariantKeepsItsPathOpenWithOrWithoutACache() {
        for (RelicShapes.Kind kind : RelicShapes.Kind.values()) {
            for (int design = 0; design < 2; design++) {
                Set<Integer> variants = new HashSet<>();
                for (int mask = 0; mask < 8; mask++) {
                    variants.add(Arrays.hashCode(build(kind, detail(design, mask))));
                }
                assertTrue(variants.size() >= 4, kind.name());
            }
        }
    }

    private static long detail(int design, int mask) {
        return (mask & 1L) << 14 | (mask & 2L) << 19 | (mask & 4L) << 26 | (long) design << 36;
    }

    @Test
    void designsDifferInSilhouetteEvenWithoutMaterialsAndPaving() {
        Set<BitSet> seen = new HashSet<>();
        for (RelicShapes.Kind kind : RelicShapes.Kind.values()) {
            for (int design = 0; design < 2; design++) {
                Set<BitSet> variants = new HashSet<>();
                for (int mask = 0; mask < 8; mask++) {
                    BitSet views = new BitSet();
                    RelicShapes.build(kind, detail(design, mask), (x, y, z, key, meta) -> {
                        if (y == 0) return;
                        // Two 7-by-10 elevations followed by the 7-by-7 plan.
                        views.set(7 * y + x + 3);
                        views.set(70 + 7 * y + z + 3);
                        views.set(140 + 7 * z + x + 24);
                    });
                    assertFalse(seen.contains(views), "Repeated front, side and plan views in " + kind);
                    variants.add(views);
                }
                seen.addAll(variants);
            }
        }
    }

    private static String[] build(RelicShapes.Kind kind, long hash) {
        String[] blocks = new String[11 * UP];
        RelicShapes.build(kind, hash, (x, y, z, key, meta) -> {
            assertTrue(Math.abs(x) <= 3 && Math.abs(z) <= 3 && y >= 0 && y <= 9);
            assertTrue(key.startsWith("gtsr:ruins_") || key.equals("gtsr:royal_heartwood"));
            assertEquals(0, meta);
            int p = CENTER + x + 16 * z + y * UP;
            assertNull(blocks[p], "Double write in " + kind + " at " + p);
            blocks[p] = key;
        });
        for (int p = CENTER; p <= CENTER + 3 * 16; p += 16) {
            assertNotNull(blocks[p], kind.name());
            assertFalse(blocks[p].endsWith("_slab"));
            assertNull(blocks[p + UP], kind.name());
            assertNull(blocks[p + 2 * UP], kind.name());
        }
        checkSupport(kind, blocks);
        return blocks;
    }

    private static void checkSupport(RelicShapes.Kind kind, String[] blocks) {
        ArrayDeque<Integer> todo = new ArrayDeque<>();
        int remaining = 0;
        for (int p = 0; p < blocks.length; p++) {
            if (blocks[p] == null) continue;
            if (p < UP) todo.add(p);
            else {
                remaining++;
                if (p < UP * 2) assertNotNull(blocks[p - UP], "Missing footing in " + kind + " at " + p);
                if (blocks[p].endsWith("_chain")) {
                    assertNotNull(blocks[p + UP], "Chain without hanger");
                    assertFalse(blocks[p + UP].endsWith("_slab"), "Suspended from a half slab");
                }
                if (blocks[p].endsWith("_slab")) assertNull(blocks[p + UP], "Load above half slab");
            }
        }
        boolean[] seen = new boolean[blocks.length];
        while (!todo.isEmpty()) {
            int p = todo.remove();
            for (int step : STEPS) {
                int n = p + step;
                if (n < UP || seen[n] || blocks[n] == null) continue;
                if (Math.abs(step) < UP && (blocks[p].endsWith("_chain") || blocks[n].endsWith("_chain"))) continue;
                seen[n] = true;
                remaining--;
                todo.add(n);
            }
        }
        assertEquals(0, remaining, "Detached component in " + kind);
    }
}
