// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.framework.structure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.DoubleRange;
import net.jqwik.api.constraints.IntRange;

import com.miaokatze.gtsr.common.blocks.SingularityScanOrderTestAccess;
import com.miaokatze.gtsr.common.machine.orecenter.CenterBinomialTestAccess;
import com.miaokatze.gtsr.common.network.BoundedRequestQueue;

/**
 * Pure-Java property-based suites for {@link ChunkSpans}, {@code SingularityScanOrder},
 * {@link BoundedRequestQueue}, and {@code CenterBinomial}.
 */
class DimensionAndQueueInvariantsPropertyTest {

    @Provide
    Arbitrary<List<Integer>> queueOps() {
        return Arbitraries.integers()
            .between(-1, 20)
            .list()
            .ofMinSize(1)
            .ofMaxSize(320);
    }

    // ==================== ChunkSpans Properties ====================

    @Property(tries = 200)
    void chunkSpansCoordinateAndIntersectionAlgebra(@ForAll @IntRange(min = -10_000, max = 10_000) int originX,
        @ForAll @IntRange(min = 1, max = 64) int sizeX, @ForAll @IntRange(min = -10_000, max = 10_000) int originZ,
        @ForAll @IntRange(min = 1, max = 64) int sizeZ, @ForAll @IntRange(min = -2, max = 5) int chunkOffsetX,
        @ForAll @IntRange(min = -2, max = 5) int chunkOffsetZ) {
        assertEquals(Math.floorDiv(originX, 16), ChunkSpans.chunkOf(originX));
        assertEquals(Math.floorDiv(originZ, 16), ChunkSpans.chunkOf(originZ));
        assertEquals((sizeX + 15) / 16, ChunkSpans.chunksAcross(sizeX));
        assertTrue(ChunkSpans.reachBack(sizeX) >= ChunkSpans.chunksAcross(sizeX));

        int anchorChunkX = ChunkSpans.chunkOf(originX);
        int anchorChunkZ = ChunkSpans.chunkOf(originZ);
        int testChunkX = anchorChunkX + chunkOffsetX;
        int testChunkZ = anchorChunkZ + chunkOffsetZ;

        boolean expectedIntersects = false;
        for (int dx = 0; dx < sizeX && !expectedIntersects; dx++) {
            if (ChunkSpans.chunkOf(originX + dx) != testChunkX) continue;
            for (int dz = 0; dz < sizeZ; dz++) {
                if (ChunkSpans.chunkOf(originZ + dz) == testChunkZ) {
                    expectedIntersects = true;
                    break;
                }
            }
        }

        boolean actualIntersects = ChunkSpans.intersects(originX, sizeX, originZ, sizeZ, testChunkX, testChunkZ);
        assertEquals(expectedIntersects, actualIntersects, "intersects must match exact block-level overlap");

        if (actualIntersects) {
            assertTrue(
                anchorChunkX >= testChunkX - ChunkSpans.reachBack(sizeX) && anchorChunkX <= testChunkX,
                "Intersecting anchor chunk must lie within reachBack window");

            int lxMin = ChunkSpans.localMin(originX, sizeX, testChunkX);
            int lxMax = ChunkSpans.localMax(originX, sizeX, testChunkX);
            assertTrue(lxMin >= 0 && lxMin <= lxMax && lxMax < sizeX);
            for (int dx = lxMin; dx <= lxMax; dx++) {
                assertEquals(testChunkX, ChunkSpans.chunkOf(originX + dx));
            }
            if (lxMin > 0) {
                assertEquals(testChunkX - 1, ChunkSpans.chunkOf(originX + lxMin - 1));
            }
            if (lxMax < sizeX - 1) {
                assertEquals(testChunkX + 1, ChunkSpans.chunkOf(originX + lxMax + 1));
            }
        }
    }

    @Property(tries = 200)
    void chunkSpansSlicePartitionAndUnionEqualsBox(@ForAll @IntRange(min = 1, max = 36) int sizeX,
        @ForAll @IntRange(min = 1, max = ChunkSpans.MAX_SLICE_HEIGHT) int sizeY,
        @ForAll @IntRange(min = 1, max = 36) int sizeZ, @ForAll long seed) {
        Random rng = new Random(seed);
        String[][] layers = new String[sizeY][sizeZ];
        String[][] emptyLayers = new String[sizeY][sizeZ];
        int totalSolid = 0;

        for (int ly = 0; ly < sizeY; ly++) {
            for (int z = 0; z < sizeZ; z++) {
                StringBuilder sb = new StringBuilder(sizeX);
                StringBuilder emptySb = new StringBuilder(sizeX);
                for (int x = 0; x < sizeX; x++) {
                    boolean forceCorner = (ly == 0 && z == 0 && x == 0)
                        || (ly == sizeY - 1 && z == sizeZ - 1 && x == sizeX - 1);
                    char c;
                    if (forceCorner) {
                        c = '#';
                    } else {
                        int pick = rng.nextInt(3);
                        c = pick == 0 ? ' ' : (pick == 1 ? '.' : '#');
                    }
                    if (ChunkSpans.isSolid(c)) totalSolid++;
                    sb.append(c);
                    emptySb.append(rng.nextBoolean() ? ' ' : '.');
                }
                layers[ly][z] = sb.toString();
                emptyLayers[ly][z] = emptySb.toString();
            }
        }

        ChunkSpans.Slice[] slices = ChunkSpans.slice(layers, sizeX, sizeY, sizeZ);
        int sliceSolidSum = 0;
        for (ChunkSpans.Slice s : slices) {
            assertTrue(s.withinSliceLimits(), "Every slice must satisfy <= 16x16x12 limits");
            assertTrue(s.usedInsideSelf(), "Every slice used bounds must lie inside its own chunk frame");
            assertTrue(s.solidChars > 0, "Empty slices must not be emitted");
            sliceSolidSum += s.solidChars;
        }
        assertEquals(totalSolid, sliceSolidSum, "Sum of solidChars across slices must equal total solid count");
        assertTrue(
            ChunkSpans.unionEqualsBox(slices, sizeX, sizeY, sizeZ),
            "Box with solid opposite corners must satisfy unionEqualsBox");

        ChunkSpans.Slice[] emptySlices = ChunkSpans.slice(emptyLayers, sizeX, sizeY, sizeZ);
        assertEquals(0, emptySlices.length, "All-blank/air template must produce zero slices");
        assertFalse(ChunkSpans.unionEqualsBox(emptySlices, sizeX, sizeY, sizeZ));
    }

    // ==================== SingularityScanOrder Properties ====================

    @Property(tries = 200)
    void singularityScanOrderPackUnpackRoundTrip(@ForAll @IntRange(min = -64, max = 63) int dx,
        @ForAll @IntRange(min = -64, max = 63) int dy, @ForAll @IntRange(min = -64, max = 63) int dz) {
        int d2 = dx * dx + dy * dy + dz * dz;
        long packed = SingularityScanOrderTestAccess.pack(dx, dy, dz, d2);
        assertEquals(dx, SingularityScanOrderTestAccess.x(packed));
        assertEquals(dy, SingularityScanOrderTestAccess.y(packed));
        assertEquals(dz, SingularityScanOrderTestAccess.z(packed));
        assertEquals(d2, SingularityScanOrderTestAccess.distanceSquared(packed));
    }

    @Property(tries = 200)
    void singularityScanOrderSortMatchesDistanceThenLexicographic(@ForAll @IntRange(min = 1, max = 80) int count,
        @ForAll long seed) {
        Random rng = new Random(seed);
        long[] packed = new long[count];
        for (int i = 0; i < count; i++) {
            int dx = rng.nextInt(97) - 48;
            int dy = rng.nextInt(97) - 48;
            int dz = rng.nextInt(97) - 48;
            int d2 = dx * dx + dy * dy + dz * dz;
            packed[i] = SingularityScanOrderTestAccess.pack(dx, dy, dz, d2);
        }

        long[] copy = Arrays.copyOf(packed, count);
        SingularityScanOrderTestAccess.sort(packed, count);
        Arrays.sort(copy);
        assertTrue(Arrays.equals(copy, packed), "sort must preserve exact multiset");

        for (int i = 1; i < count; i++) {
            long prev = packed[i - 1];
            long curr = packed[i];
            int cmp = Integer.compare(
                SingularityScanOrderTestAccess.distanceSquared(prev),
                SingularityScanOrderTestAccess.distanceSquared(curr));
            if (cmp == 0)
                cmp = Integer.compare(SingularityScanOrderTestAccess.x(prev), SingularityScanOrderTestAccess.x(curr));
            if (cmp == 0)
                cmp = Integer.compare(SingularityScanOrderTestAccess.y(prev), SingularityScanOrderTestAccess.y(curr));
            if (cmp == 0)
                cmp = Integer.compare(SingularityScanOrderTestAccess.z(prev), SingularityScanOrderTestAccess.z(curr));
            assertTrue(cmp <= 0, "Sorted points must be ordered by distanceSquared, then dx, dy, dz");
        }
    }

    // ==================== BoundedRequestQueue Properties ====================

    @Property(tries = 200)
    void boundedRequestQueueFifoPerConnectionCapGlobalCapAndClear(@ForAll("queueOps") List<Integer> ops) {
        BoundedRequestQueue<Integer> queue = new BoundedRequestQueue<>();
        Object[] connections = new Object[21];
        int[] perConnCount = new int[21];
        for (int i = 0; i < connections.length; i++) {
            connections[i] = new Object();
        }
        ArrayDeque<Integer> modelRequests = new ArrayDeque<>();
        ArrayDeque<Integer> modelConnIds = new ArrayDeque<>();

        assertFalse(queue.offer(null, 1), "Null connection must be rejected");
        assertFalse(queue.offer(connections[0], null), "Null request must be rejected");
        assertEquals(0, queue.size());

        int nextId = 1;
        for (int op : ops) {
            if (op < 0) {
                Integer actual = queue.poll();
                Integer expected = modelRequests.pollFirst();
                assertEquals(expected, actual, "poll must return FIFO order");
                if (expected != null) {
                    int connIdx = modelConnIds.removeFirst();
                    perConnCount[connIdx]--;
                }
            } else {
                int reqId = nextId++;
                boolean expectedAccept = modelRequests.size() < BoundedRequestQueue.MAX_PENDING
                    && perConnCount[op] < BoundedRequestQueue.MAX_PER_CONNECTION;
                boolean actualAccept = queue.offer(connections[op], reqId);
                assertEquals(expectedAccept, actualAccept, "offer must enforce MAX_PENDING and MAX_PER_CONNECTION");
                if (expectedAccept) {
                    modelRequests.addLast(reqId);
                    modelConnIds.addLast(op);
                    perConnCount[op]++;
                }
            }
            assertEquals(modelRequests.size(), queue.size());
            assertTrue(queue.size() <= BoundedRequestQueue.MAX_PENDING);
        }

        queue.clear();
        assertEquals(0, queue.size());
        assertNull(queue.poll());
        assertTrue(queue.offer(connections[0], 999), "clear must reset per-connection counts");
    }

    // ==================== CenterBinomial Properties ====================

    @Property(tries = 200)
    void centerBinomialSampleAndGeometricBoundsAndSymmetry(@ForAll @IntRange(min = 0, max = 5000) int trials,
        @ForAll @DoubleRange(min = 0.0, max = 1.0) double probability, @ForAll long seed) {
        assertEquals(0, CenterBinomialTestAccess.sample(new Random(seed), 0, probability));
        assertEquals(0, CenterBinomialTestAccess.sample(new Random(seed), trials, 0.0));
        assertEquals(trials, CenterBinomialTestAccess.sample(new Random(seed), trials, 1.0));

        int s1 = CenterBinomialTestAccess.sample(new Random(seed), trials, probability);
        int s2 = CenterBinomialTestAccess.sample(new Random(seed), trials, probability);
        assertEquals(s1, s2, "Same RNG seed must produce deterministic binomial sample");
        assertTrue(s1 >= 0 && s1 <= trials, "sample must lie within [0, trials]");

        if (probability > 0.5 && probability < 1.0) {
            int mirrored = CenterBinomialTestAccess.sample(new Random(seed), trials, 1.0 - probability);
            assertEquals(trials - mirrored, s1, "p > 0.5 must satisfy exact complement symmetry");
        }

        if (trials > 0 && probability > 0.0 && probability <= 0.5) {
            int g = CenterBinomialTestAccess.geometric(new Random(seed), trials, probability);
            assertTrue(g >= 0 && g <= trials, "geometric must lie within [0, trials]");
        }
    }
}
