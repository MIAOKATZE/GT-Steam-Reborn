// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

/** Pure-Java jqwik property tests for Kahn DAG acyclicity, cycle rejection, and deterministic topological order. */
class CenterGraphDagPropertyTest {

    @Property(tries = 200)
    void randomAcyclicHandoffDagAlwaysValidatesAndRespectsTopologicalOrder(
        @ForAll @IntRange(min = 2, max = 12) int chainCount, @ForAll long seed) {
        Random rng = new Random(seed);
        List<CenterGraph> graphs = new ArrayList<>(chainCount);
        CenterProcess[] processes = CenterProcess.values();

        // Build strictly forward-directed cross-chain handoffs (i -> j with j > i), guaranteeing a DAG.
        for (int i = 0; i < chainCount; i++) {
            long id = i + 1L;
            int priority = rng.nextInt(5) - 2;
            CenterProcess proc = processes[rng.nextInt(processes.length)];
            CenterGraph.Node tail;
            if (i < chainCount - 1 && rng.nextBoolean()) {
                int targetId = i + 2 + rng.nextInt(chainCount - 1 - i);
                tail = new CenterGraph.Node(proc, CenterGraph.HANDOFF, targetId, 0);
            } else {
                tail = new CenterGraph.Node(proc, CenterGraph.BUS);
            }
            graphs.add(
                new CenterGraph(
                    id,
                    "Chain" + id,
                    priority,
                    true,
                    Collections.singletonList("dust.*"),
                    Collections.singletonList(tail)));
        }

        CenterGraph.DagValidationResult result = CenterGraph.validateAcyclic(graphs);
        assertTrue(result.valid, "Forward-directed DAG must validate");
        int[] topo = result.topoOrder();
        assertEquals(chainCount, topo.length);

        int[] posOfIndex = new int[chainCount];
        for (int p = 0; p < chainCount; p++) posOfIndex[topo[p]] = p;

        for (int i = 0; i < chainCount; i++) {
            for (CenterGraph.Node node : graphs.get(i).nodes) {
                if (node.isExplicitHandoff()) {
                    int targetIdx = node.handoffGraphId - 1;
                    assertTrue(
                        posOfIndex[i] < posOfIndex[targetIdx],
                        "Upstream chain must precede explicit handoff target in topological order");
                }
            }
        }

        CenterGraph.CompiledGraphSet compiled = CenterGraph.compileSet(graphs, new int[CenterModule.MODULE_COUNT][3]);
        assertEquals(chainCount, compiled.topoCount());
        assertArrayEquals(topo, compiled.topoOrderCopy());
    }

    @Property(tries = 200)
    void anyCycleInCrossChainHandoffsIsRejected(@ForAll @IntRange(min = 1, max = 8) int cycleLen,
        @ForAll @IntRange(min = 0, max = 4) int prefixLen, @ForAll long seed) {
        Random rng = new Random(seed);
        int total = prefixLen + cycleLen;
        List<CenterGraph> graphs = new ArrayList<>(total);

        for (int i = 0; i < prefixLen; i++) {
            int id = i + 1;
            int nextId = prefixLen + 1;
            graphs.add(
                new CenterGraph(
                    id,
                    "Pre" + id,
                    0,
                    true,
                    Collections.singletonList("dust.*"),
                    Collections
                        .singletonList(new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.HANDOFF, nextId, 0))));
        }
        for (int c = 0; c < cycleLen; c++) {
            int id = prefixLen + c + 1;
            int targetId = prefixLen + ((c + 1) % cycleLen) + 1;
            graphs.add(
                new CenterGraph(
                    id,
                    "Cyc" + id,
                    rng.nextInt(10),
                    true,
                    Collections.singletonList("dust.*"),
                    Collections
                        .singletonList(new CenterGraph.Node(CenterProcess.WASHER, CenterGraph.HANDOFF, targetId, 0))));
        }

        Collections.shuffle(graphs, rng);
        CenterGraph.DagValidationResult validation = CenterGraph.validateAcyclic(graphs);
        assertFalse(validation.valid, "Cycle of length " + cycleLen + " must be rejected");
        assertTrue(validation.cycleGraphIds().length >= 1, "Cycle IDs must be reported");
        assertThrows(
            IllegalArgumentException.class,
            () -> CenterGraph.compileSet(graphs, new int[CenterModule.MODULE_COUNT][3]));
    }

    @Property(tries = 200)
    void topologicalOrderIsDeterministicAcrossInputPermutations(@ForAll @IntRange(min = 2, max = 10) int chainCount,
        @ForAll long seed) {
        Random rng = new Random(seed);
        List<CenterGraph> base = new ArrayList<>(chainCount);
        for (int i = 0; i < chainCount; i++) {
            int id = i + 1;
            int priority = rng.nextInt(7) - 3;
            CenterGraph.Node node = (i < chainCount - 1 && rng.nextInt(3) > 0) ? new CenterGraph.Node(
                CenterProcess.MIXER,
                CenterGraph.HANDOFF,
                i + 2 + rng.nextInt(chainCount - 1 - i),
                0) : new CenterGraph.Node(CenterProcess.MIXER, CenterGraph.BUS);
            base.add(
                new CenterGraph(
                    id,
                    "Det" + id,
                    priority,
                    true,
                    Collections.singletonList("dust.*"),
                    Collections.singletonList(node)));
        }

        List<CenterGraph> shuffled = new ArrayList<>(base);
        Collections.shuffle(shuffled, new Random(seed ^ 0x5DEECE66DL));

        int[] orderA = CenterGraph.validateAcyclic(base)
            .topoOrder();
        int[] orderB = CenterGraph.validateAcyclic(shuffled)
            .topoOrder();

        long[] idsA = new long[chainCount];
        long[] idsB = new long[chainCount];
        for (int i = 0; i < chainCount; i++) {
            idsA[i] = base.get(orderA[i]).id;
            idsB[i] = shuffled.get(orderB[i]).id;
        }
        assertArrayEquals(idsA, idsB, "Topological sequence of graph IDs must be permutation-invariant");
    }
}
