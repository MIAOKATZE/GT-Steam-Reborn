// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.ruins;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Random;
import java.util.function.IntBinaryOperator;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;

class IndustrialLineTest {

    private static final int CX = -3, CZ = -5;

    @Test
    void lostFootingsAndRejectedWritesLeaveTheChunkToTrees() {
        BlockSink reject = (x, y, z, key, meta, flags) -> false;
        assertFalse(new IndustrialLine(CX, CZ, true, 0, 0, (x, z) -> 70, reject).build(0));
        BlockSink fail = (x, y, z, key, meta, flags) -> { throw new AssertionError("Unanchored span"); };
        IntBinaryOperator river = (x, z) -> (x & 15) == 2 ? -1 : 70;
        assertFalse(new IndustrialLine(CX, CZ, false, 15, 3, river, fail).build(8));
    }

    @Test
    void eachComponentStandsOnItsOwnGroundAcrossSlopesAndChunkEdges() {
        Random random = new Random(20261001);
        for (int i = 0; i < 512; i++) {
            boolean freight = (i & 1) == 0;
            int grade = (i >> 1) % 5;
            IntBinaryOperator floor = (x, z) -> {
                assertEquals(CX, x >> 4);
                assertEquals(CZ, z >> 4);
                int u = (freight ? z : x) & 15;
                if (grade == 4 && u == 7) return -1;
                return 70 + Math.abs(u - 8) * grade / 2;
            };
            BitSet columns = new BitSet();
            IntBinaryOperator survey = (x, z) -> {
                int column = (x & 15) + ((z & 15) << 4);
                assertFalse(columns.get(column));
                columns.set(column);
                return floor.applyAsInt(x, z);
            };
            ArrayDeque<Integer> anchored = new ArrayDeque<>();
            BitSet blocks = new BitSet();
            BlockSink sink = (x, y, z, key, meta, flags) -> {
                int base = floor.applyAsInt(x, z);
                assertTrue(base > 0 && y >= base && y <= base + 23);
                assertEquals(BlockSink.FLAG_POPULATE, flags);
                int p = (y << 8) | ((z & 15) << 4) | (x & 15);
                assertFalse(blocks.get(p), "Duplicate write");
                blocks.set(p);
                if (y <= base + 1) anchored.add(p);
                return true;
            };
            boolean built = new IndustrialLine(CX, CZ, freight, i >> 1, i % 4, survey, sink).build(random.nextLong());
            assertEquals(!blocks.isEmpty(), built);
            if (grade < 3) assertTrue(built);
            while (!anchored.isEmpty()) {
                int p = anchored.remove();
                if (!blocks.get(p)) continue;
                blocks.clear(p);
                if ((p & 15) > 0) anchored.add(p - 1);
                if ((p & 15) < 15) anchored.add(p + 1);
                if ((p & 240) > 0) anchored.add(p - 16);
                if ((p & 240) < 240) anchored.add(p + 16);
                anchored.add(p + 256);
                anchored.add(p - 256);
            }
            assertTrue(blocks.isEmpty(), "Floating remnant");
        }
    }
}
