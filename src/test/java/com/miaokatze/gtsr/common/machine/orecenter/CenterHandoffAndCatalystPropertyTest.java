// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

/**
 * Pure-Java jqwik property tests for HANDOFF (-3) routing semantics (handoffGraphId == 0 vs > 0),
 * stackSize == 0 catalyst non-consumption, general item/fluid entry matching, and separate auxiliary whitelists.
 */
class CenterHandoffAndCatalystPropertyTest {

    @Property(tries = 200)
    void handoffSemanticsDistinguishRuleMatchFromExplicitTarget(@ForAll @IntRange(min = 1, max = 500) int targetGraphId,
        @ForAll @IntRange(min = 0, max = 24) int circuit) {
        CenterGraph.Node ruleMatch = new CenterGraph.Node(CenterProcess.REACTOR, CenterGraph.HANDOFF, 0, circuit);
        assertTrue(ruleMatch.isHandoff());
        assertTrue(ruleMatch.isRuleMatchHandoff());
        assertFalse(ruleMatch.isExplicitHandoff());
        assertEquals(0, ruleMatch.handoffGraphId);

        CenterGraph.Node explicit = new CenterGraph.Node(
            CenterProcess.REACTOR,
            CenterGraph.HANDOFF,
            targetGraphId,
            circuit);
        assertTrue(explicit.isHandoff());
        assertTrue(explicit.isExplicitHandoff());
        assertFalse(explicit.isRuleMatchHandoff());
        assertEquals(targetGraphId, explicit.handoffGraphId);

        // Non-HANDOFF nodes must reject non-zero handoffGraphId.
        assertThrows(
            IllegalArgumentException.class,
            () -> new CenterGraph.Node(CenterProcess.REACTOR, CenterGraph.BUS, targetGraphId, circuit));

        CenterGraph upstream = new CenterGraph(
            targetGraphId + 1L,
            "Upstream",
            10,
            true,
            Collections.singletonList("dust.*"),
            Collections.singletonList(explicit));
        CenterGraph downstream = new CenterGraph(
            targetGraphId,
            "Downstream",
            5,
            true,
            Collections.singletonList("dust.*"),
            Collections.singletonList(new CenterGraph.Node(CenterProcess.ELECTROLYZER, CenterGraph.BUS)));

        CenterGraph.CompiledGraphSet compiled = CenterGraph
            .compileSet(Arrays.asList(downstream, upstream), new int[CenterModule.MODULE_COUNT][3]);
        assertEquals(0, compiled.resolveExplicitHandoffIndex(targetGraphId));
        assertEquals(upstream.id, compiled.topoGraphAt(0).id);
        assertEquals(downstream.id, compiled.topoGraphAt(1).id);
    }

    @Property(tries = 200)
    void catalystStackSizeZeroIsNeverConsumedWhilePositiveStacksScaleLinearly(
        @ForAll @IntRange(min = 0, max = 64) int stackSize, @ForAll @IntRange(min = 0, max = 10000) int runs) {
        if (stackSize == 0) {
            assertTrue(CenterGraph.Node.isCatalystInput(stackSize));
            assertEquals(0L, CenterGraph.Node.consumedAmount(stackSize, runs));
        } else {
            assertFalse(CenterGraph.Node.isCatalystInput(stackSize));
            assertEquals((long) stackSize * runs, CenterGraph.Node.consumedAmount(stackSize, runs));
        }
    }

    @Property(tries = 200)
    void generalItemFluidAndAuxiliaryWhitelistMatchingBehaveDeterministically(
        @ForAll @IntRange(min = 0, max = 32000) int meta, @ForAll @IntRange(min = 1, max = 999) int suffix) {
        String itemKey = "gregtech:gt.metaitem.01@" + meta;
        String otherItemKey = "gregtech:gt.metaitem.02@" + meta;
        String fluidName = "cracked_oil_" + suffix;
        String otherFluidName = "water_" + suffix;

        CenterGraph itemGraph = new CenterGraph(
            1L,
            "ItemEntry",
            0,
            true,
            Collections.singletonList("item:" + itemKey),
            Collections.singletonList(
                new CenterGraph.Node(
                    CenterProcess.REACTOR,
                    CenterGraph.BUS,
                    0,
                    1,
                    Collections.singletonList(itemKey),
                    Collections.singletonList(fluidName))));

        assertFalse(itemGraph.acceptsFluidOnly());
        assertTrue(itemGraph.matchesItemKey(itemKey, new String[0]));
        assertFalse(itemGraph.matchesItemKey(otherItemKey, new String[0]));
        assertFalse(itemGraph.matchesFluidName(fluidName));
        assertTrue(itemGraph.acceptsAuxiliaryItemKey(0, itemKey));
        assertFalse(itemGraph.acceptsAuxiliaryItemKey(0, otherItemKey));
        assertTrue(itemGraph.acceptsAuxiliaryFluidName(0, fluidName));
        assertFalse(itemGraph.acceptsAuxiliaryFluidName(0, otherFluidName));

        CenterGraph fluidGraph = new CenterGraph(
            2L,
            "FluidEntry",
            0,
            true,
            Collections.singletonList("fluid:" + fluidName),
            Collections.singletonList(new CenterGraph.Node(CenterProcess.DISTILLATION_TOWER, CenterGraph.BUS)));

        assertTrue(fluidGraph.acceptsFluidOnly());
        assertTrue(fluidGraph.matchesFluidName(fluidName));
        assertFalse(fluidGraph.matchesFluidName(otherFluidName));
        assertFalse(fluidGraph.matchesItemKey(itemKey, new String[] { "fluid:" + fluidName }));
    }

    @Example
    void stageAwareCrushedOreCoexistenceRoutesEachFormToItsExactStage() {
        List<CenterGraph> mpmc = CenterPresets.get("ore-mpmc")
            .buildBundle(1L);
        CenterGraph main = mpmc.get(0);

        assertEquals(0, main.entryForItemKey("gt:raw@0", new String[] { "rawOreIron" }));
        assertEquals(0, main.entryForItemKey("gt:ore@0", new String[] { "oreIron" }));
        assertEquals(1, main.entryForItemKey("gt:crushed@0", new String[] { "crushedIron" }));
        assertEquals(2, main.entryForItemKey("gt:purified@0", new String[] { "crushedPurifiedIron" }));
        assertEquals(3, main.entryForItemKey("gt:centrifuged@0", new String[] { "crushedCentrifugedIron" }));
        assertTrue(main.matchesItemKey("gt:centrifuged@0", new String[] { "crushedCentrifugedIron" }));
    }
}
