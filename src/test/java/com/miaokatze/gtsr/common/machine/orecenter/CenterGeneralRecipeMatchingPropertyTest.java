// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

/**
 * Pure-Java jqwik property tests for general non-ore recipes, fluid-only 0-item chains,
 * zero-size catalysts, separate item/fluid auxiliary whitelists, and cross-chain HANDOFF routing.
 * Zero MC/GT {@code <clinit>} dependency.
 */
class CenterGeneralRecipeMatchingPropertyTest {

    private static int[][] allModulesInstalled() {
        int[][] counts = new int[CenterModule.MODULE_COUNT][CenterModule.GRADES];
        for (int m = 0; m < CenterModule.MODULE_COUNT; m++) {
            counts[m][0] = 1;
        }
        return counts;
    }

    @Property(tries = 200)
    void nonOreItemMatchesExactItemRuleAndFallbackWithoutOreDict(@ForAll @IntRange(min = 0, max = 9999) int meta,
        @ForAll boolean useFallback) {
        String itemKey = "gregtech:gt.metaitem.01@" + meta;
        String otherKey = "gregtech:gt.metaitem.01@" + (meta + 1);
        List<String> rules = useFallback ? Collections.emptyList() : Collections.singletonList("item:" + itemKey);
        CenterGraph graph = new CenterGraph(
            1L,
            "General Item Chain",
            10,
            true,
            rules,
            Collections.singletonList(new CenterGraph.Node(CenterProcess.MIXER, CenterGraph.BUS)));
        CenterGraph.CompiledGraphSet set = CenterGraph
            .compileSet(Collections.singletonList(graph), allModulesInstalled());

        assertEquals(0, CenterPhase2Logic.matchItemGraphTopoIndex(set, itemKey, new String[0]));
        if (useFallback) {
            assertEquals(0, CenterPhase2Logic.matchItemGraphTopoIndex(set, otherKey, new String[0]));
        } else {
            assertEquals(-1, CenterPhase2Logic.matchItemGraphTopoIndex(set, otherKey, new String[0]));
        }
    }

    @Property(tries = 200)
    void fluidOnlyZeroItemChainMatchesOnlyConfiguredFluid(@ForAll @IntRange(min = 1, max = 500) int fluidVariant) {
        String targetFluid = "oil_heavy_" + fluidVariant;
        String unrelatedFluid = "water_" + (fluidVariant + 1);

        CenterGraph fluidChain = new CenterGraph(
            10L,
            "Petrochem Crack",
            10,
            true,
            Collections.singletonList("fluid:" + targetFluid),
            Arrays.asList(
                new CenterGraph.Node(CenterProcess.CRACKING, 1, 0, 1),
                new CenterGraph.Node(CenterProcess.DISTILLATION_TOWER, CenterGraph.BUS)));

        assertTrue(fluidChain.acceptsFluidOnly());
        assertEquals(0, fluidChain.entryForFluidName(targetFluid));
        assertEquals(-1, fluidChain.entryForFluidName(unrelatedFluid));

        CenterGraph.CompiledGraphSet set = CenterGraph
            .compileSet(Collections.singletonList(fluidChain), allModulesInstalled());
        assertEquals(0, CenterPhase2Logic.matchFluidGraphTopoIndex(set, targetFluid));
        assertEquals(-1, CenterPhase2Logic.matchFluidGraphTopoIndex(set, unrelatedFluid));
    }

    @Property(tries = 200)
    void zeroSizeCatalystIsNeverConsumedWhilePositiveInputsScaleLinearly(
        @ForAll @IntRange(min = 0, max = 64) int stackSize, @ForAll @LongRange(min = 1, max = 10_000) long runs) {
        if (stackSize == 0) {
            assertTrue(CenterGraph.Node.isCatalystInput(stackSize));
            assertEquals(0L, CenterGraph.Node.consumedAmount(stackSize, runs));
        } else {
            assertFalse(CenterGraph.Node.isCatalystInput(stackSize));
            assertEquals((long) stackSize * runs, CenterGraph.Node.consumedAmount(stackSize, runs));
        }
    }

    @Property(tries = 200)
    void separateItemAndFluidAuxWhitelistsDoNotInterfere(@ForAll @IntRange(min = 1, max = 200) int itemId,
        @ForAll @IntRange(min = 1, max = 200) int fluidId) {
        String allowedItem = "gregtech:gt.metaitem.01@" + itemId;
        String blockedItem = "gregtech:gt.metaitem.01@" + (itemId + 1);
        String allowedFluid = "sulfuricacid_" + fluidId;
        String blockedFluid = "nitricacid_" + (fluidId + 1);

        CenterGraph.Node node = new CenterGraph.Node(
            CenterProcess.REACTOR,
            CenterGraph.BUS,
            0,
            1,
            Collections.singletonList(allowedItem),
            Collections.singletonList(allowedFluid));
        CenterGraph graph = new CenterGraph(
            20L,
            "Chem",
            10,
            true,
            Collections.singletonList("fluid:" + allowedFluid),
            Collections.singletonList(node));

        assertTrue(graph.acceptsAuxiliaryItemKey(0, allowedItem));
        assertFalse(graph.acceptsAuxiliaryItemKey(0, blockedItem));
        assertTrue(graph.acceptsAuxiliaryFluidName(0, allowedFluid));
        assertFalse(graph.acceptsAuxiliaryFluidName(0, blockedFluid));

        CenterGraph.Node fluidOnlyRestricted = new CenterGraph.Node(
            CenterProcess.REACTOR,
            CenterGraph.BUS,
            0,
            1,
            Collections.emptyList(),
            Collections.singletonList(allowedFluid));
        assertTrue(fluidOnlyRestricted.acceptsAuxiliaryItemKey(blockedItem));
        assertFalse(fluidOnlyRestricted.acceptsAuxiliaryFluidName(blockedFluid));
    }

    @Property(tries = 200)
    void crossChainHandoffAlwaysProgressesStrictlyDownstreamAndRejectsCycles(
        @ForAll @IntRange(min = 1, max = 100) int idOffset, @ForAll boolean explicitHandoff) {
        int idA = idOffset;
        int idB = idOffset + 1000;
        String handedItem = "gregtech:gt.metaitem.01@300";

        CenterGraph upstream = new CenterGraph(
            idA,
            "Upstream",
            20,
            true,
            Collections.singletonList("item:gregtech:gt.metaitem.01@100"),
            Collections.singletonList(
                new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.HANDOFF, explicitHandoff ? idB : 0, 0)));
        CenterGraph downstream = new CenterGraph(
            idB,
            "Downstream",
            10,
            true,
            Collections.singletonList("item:" + handedItem),
            Collections.singletonList(new CenterGraph.Node(CenterProcess.SMELTING, CenterGraph.BUS)));

        List<CenterGraph> dag = Arrays.asList(downstream, upstream);
        assertTrue(CenterGraph.validateAcyclic(dag).valid);

        CenterGraph.CompiledGraphSet set = CenterGraph.compileSet(dag, allModulesInstalled());
        int upstreamTopo = -1;
        int downstreamTopo = -1;
        for (int i = 0; i < set.topoCount(); i++) {
            long gid = set.topoGraphAt(i).id;
            if (gid == idA) upstreamTopo = i;
            if (gid == idB) downstreamTopo = i;
        }
        assertTrue(upstreamTopo >= 0 && downstreamTopo >= 0);

        if (explicitHandoff) {
            assertTrue(upstreamTopo < downstreamTopo, "Explicit handoff target must appear downstream in topo order");
            int resolved = CenterPhase2Logic.resolveDownstreamHandoffTopoIndex(
                set,
                upstreamTopo,
                upstream.nodes.get(0),
                handedItem,
                new String[0],
                null);
            assertEquals(downstreamTopo, resolved);
            assertTrue(resolved > upstreamTopo);
        }

        // Verify direct cycle A -> B -> A is rejected by Kahn DAG validator.
        CenterGraph cyclicA = new CenterGraph(
            idA,
            "CycleA",
            10,
            true,
            Collections.singletonList("item:gregtech:gt.metaitem.01@1"),
            Collections.singletonList(new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.HANDOFF, idB, 0)));
        CenterGraph cyclicB = new CenterGraph(
            idB,
            "CycleB",
            10,
            true,
            Collections.singletonList("item:gregtech:gt.metaitem.01@2"),
            Collections.singletonList(new CenterGraph.Node(CenterProcess.WASHER, CenterGraph.HANDOFF, idA, 0)));
        assertFalse(CenterGraph.validateAcyclic(Arrays.asList(cyclicA, cyclicB)).valid);
    }
}
