// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

/**
 * Pure-Java jqwik property tests for CompiledGraphSet immutability, transition-only rebuild,
 * zero-mutation steady-state evaluation, and preset bundle compilation invariants.
 */
class CenterSteadyStatePropertyTest {

    @Property(tries = 200)
    void compiledGraphSetIsImmutableAndRebuildsOnlyOnTransitions(@ForAll @IntRange(min = 1, max = 5) int chainCount,
        @ForAll long seed) {
        Random rng = new Random(seed);
        List<CenterGraph> graphs = new ArrayList<>(chainCount);
        for (int i = 0; i < chainCount; i++) {
            int id = i + 1;
            CenterGraph.Node node = (i < chainCount - 1 && rng.nextBoolean())
                ? new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.HANDOFF, id + 1, 0)
                : new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.BUS);
            graphs.add(
                new CenterGraph(
                    id,
                    "Steady" + id,
                    rng.nextInt(5),
                    true,
                    Collections.singletonList("rawOre.*"),
                    Collections.singletonList(node)));
        }

        int[][] bays = new int[CenterModule.MODULE_COUNT][3];
        for (int m = 0; m < CenterModule.MODULE_COUNT; m++) {
            for (int g = 0; g < 3; g++) bays[m][g] = rng.nextInt(4);
        }

        CenterGraph.CompiledGraphSet compiled = CenterGraph.compileSet(graphs, bays);
        long initialFingerprint = compiled.fingerprint();
        int[] initialTopo = compiled.topoOrderCopy();
        long initialStandby = compiled.totalStandbyEu();
        long initialSteam = compiled.totalSteamHold();

        // Mutating caller-owned copies must not mutate the compiled snapshot.
        int[] copyTopo = compiled.topoOrderCopy();
        if (copyTopo.length > 0) copyTopo[0] = -999;
        assertEquals(initialTopo[0], compiled.topoGraphIndexAt(0));
        assertThrows(UnsupportedOperationException.class, () -> compiled.graphs.clear());

        // Steady-state calls with structurally equal inputs return the exact same instance (transition-only rebuild).
        int[][] identicalBays = new int[CenterModule.MODULE_COUNT][3];
        for (int m = 0; m < CenterModule.MODULE_COUNT; m++) {
            System.arraycopy(bays[m], 0, identicalBays[m], 0, 3);
        }
        List<CenterGraph> identicalGraphs = new ArrayList<>(graphs);
        CenterGraph.CompiledGraphSet reused = CenterGraph.rebuildIfChanged(compiled, identicalGraphs, identicalBays);
        assertSame(compiled, reused, "Unchanged graphs and bays must reuse existing CompiledGraphSet");

        // Repeated steady-state queries never mutate state.
        for (int iter = 0; iter < 8; iter++) {
            assertEquals(initialFingerprint, reused.fingerprint());
            assertEquals(initialStandby, reused.totalStandbyEu());
            assertEquals(initialSteam, reused.totalSteamHold());
            for (int p = 0; p < reused.topoCount(); p++) {
                CenterGraph g = reused.topoGraphAt(p);
                assertTrue(g.matchesItemKey("gt:raw@0", new String[] { "rawOreIron" }));
            }
        }

        // Mutating a bay count triggers a rebuild with updated stats and a new instance.
        identicalBays[CenterModule.FURNACE.ordinal()][0]++;
        CenterGraph.CompiledGraphSet rebuiltBay = CenterGraph
            .rebuildIfChanged(compiled, identicalGraphs, identicalBays);
        assertNotSame(compiled, rebuiltBay, "Bay transition must rebuild CompiledGraphSet");
        assertEquals(initialStandby + CenterModule.FURNACE.standbyEU(), rebuiltBay.totalStandbyEu());
        assertEquals(initialSteam + CenterModule.FURNACE.steamRate(), rebuiltBay.totalSteamHold());

        // Original compiled snapshot remains completely unchanged.
        assertEquals(initialStandby, compiled.totalStandbyEu());
        assertEquals(initialSteam, compiled.totalSteamHold());

        // Mutating a graph triggers a rebuild.
        List<CenterGraph> modifiedGraphs = new ArrayList<>(graphs);
        CenterGraph first = modifiedGraphs.get(0);
        modifiedGraphs.set(
            0,
            first.reconfigure(
                first.name,
                first.priority + 1,
                first.enabled,
                first.rules(),
                first.nodes,
                first.entryRoutes()));
        CenterGraph.CompiledGraphSet rebuiltGraph = CenterGraph.rebuildIfChanged(compiled, modifiedGraphs, bays);
        assertNotSame(compiled, rebuiltGraph, "Graph transition must rebuild CompiledGraphSet");
    }

    @Example
    void allEightCodeDefinedPresetBundlesCompileIntoValidAcyclicGraphSets() {
        List<String> expectedIds = Arrays.asList(
            "ore-mpmc",
            "ore-mmc",
            "ore-fast",
            "ore-smelt-recycle",
            "petrochem-crack-distill",
            "metallurgy-ebf-freezer",
            "crystal-autoclave-bath",
            "chem-electro-lcr");
        assertEquals(
            expectedIds.size(),
            CenterPresets.all()
                .size());

        int[][] fullBays = new int[CenterModule.MODULE_COUNT][3];
        for (int m = 0; m < CenterModule.MODULE_COUNT; m++) fullBays[m][0] = 1;

        long nextBaseId = 1L;
        for (String id : expectedIds) {
            CenterPresets.Preset preset = CenterPresets.get(id);
            assertTrue(preset.importable());
            List<CenterGraph> bundle = preset.buildBundle(nextBaseId);
            assertEquals(preset.chainCount(), bundle.size());
            int totalNodes = 0;
            for (CenterGraph g : bundle) {
                assertTrue(g.runnable(), "Preset chain must be runnable: " + id + "/" + g.name);
                totalNodes += g.nodes.size();
            }
            assertEquals(preset.nodeCount(), totalNodes);
            CenterGraph.CompiledGraphSet compiled = CenterGraph.compileSet(bundle, fullBays);
            assertEquals(bundle.size(), compiled.topoCount());
            nextBaseId += bundle.size() + 1L;
        }
    }

    @Property(tries = 64)
    void presetImportKeepsLinkedIdsAfterDeletion(@ForAll @IntRange(min = 4, max = 1000000) int next) {
        var preset = CenterPresets.get("ore-mpmc");
        var original = preset.appendTo(Collections.emptyList(), 1, "MPMC 主线", "MPMC 离心");
        var result = preset.appendTo(original, next, "MPMC 主线", "MPMC 离心");
        assertEquals(2, original.size());
        assertEquals(4, result.size());
        assertSame(original.get(0), result.get(0));
        assertEquals(next, result.get(2).id);
        assertEquals(next + 1, result.get(3).id);
        assertEquals("MPMC 主线 2", result.get(2).name);
        assertEquals("MPMC 离心 2", result.get(3).name);
        assertEquals(next + 1, result.get(2).nodes.get(3).handoffGraphId);
        assertTrue(CenterGraph.validateAcyclic(result).valid);
    }

    @Example
    void invalidSecondNameCannotAppendHalfAPreset() {
        var preset = CenterPresets.get("ore-mpmc");
        List<CenterGraph> graphs = new ArrayList<>();
        assertThrows(IllegalArgumentException.class, () -> preset.appendTo(graphs, 1, "main", " "));
        assertThrows(IllegalArgumentException.class, () -> preset.appendTo(graphs, 1, "main"));
        assertThrows(IllegalArgumentException.class, () -> preset.appendTo(graphs, Integer.MAX_VALUE));
        assertTrue(graphs.isEmpty());
    }
}
