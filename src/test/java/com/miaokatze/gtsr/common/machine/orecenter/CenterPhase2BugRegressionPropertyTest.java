// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

/**
 * Pure-Java jqwik regression tests for Phase II issues:
 * #199 #3 (Native Programmable Hatches compat), #199 #4 (crushed-ore stage coexistence),
 * #199 #6 (19-state IdleReason determinism), and linear duplicate-bay summation / zero-idle caching.
 * Zero MC/GT {@code <clinit>} dependency.
 */
class CenterPhase2BugRegressionPropertyTest {

    // -------------------------------------------------------------------------
    // #199 #3: Native Programmable Hatches Compatibility
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void dualInputHatchSatisfiesRequiredPortsAndPreventsEmptyAdmissionSkip(
        @ForAll @IntRange(min = 2, max = 16) int totalPorts, @ForAll boolean hasStandardInputBus,
        @ForAll boolean hasStandardInputHatch, @ForAll boolean hasDualPort, @ForAll boolean dualSupportsFluids) {
        boolean hasRequired = CenterPhase2Logic.hasRequiredPorts(
            totalPorts,
            16,
            hasStandardInputBus,
            true,
            hasStandardInputHatch,
            true,
            hasDualPort,
            hasDualPort && dualSupportsFluids);

        boolean expected = (hasStandardInputBus || hasDualPort)
            && (hasStandardInputHatch || (hasDualPort && dualSupportsFluids));
        assertEquals(expected, hasRequired);

        if (hasDualPort) {
            assertFalse(
                CenterPhase2Logic.shouldSkipEmptyAdmission(false, true, false, false, false),
                "Dual/aware hatch must never be skipped by empty-admission fast path");
        }
        assertFalse(
            CenterPhase2Logic.shouldSkipEmptyAdmission(false, false, false, true, true),
            "Fluid-only graph with fluid input must never be skipped by empty-admission fast path");
        assertTrue(CenterPhase2Logic.usesDirectMePath(true));
        assertFalse(
            CenterPhase2Logic.usesDirectMePath(false),
            "PH IMEHatchOverrided subclasses must route through native IRecipeProcessingAwareHatch window");
    }

    // -------------------------------------------------------------------------
    // #199 #4: Crushed-Ore Stage Coexistence
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void crushedOreStagesRouteToDistinctEntryNodesWithoutConflict(@ForAll @IntRange(min = 0, max = 3) int stageIndex) {
        String[] stageTags = { "oreIron", "crushedIron", "crushedPurifiedIron", "crushedCentrifugedIron" };
        List<CenterGraph.Node> nodes = Arrays.asList(
            new CenterGraph.Node(CenterProcess.CRUSHER, 1),
            new CenterGraph.Node(CenterProcess.WASHER, 2),
            new CenterGraph.Node(CenterProcess.THERMAL_CENTRIFUGE, 3),
            new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.BUS));
        List<CenterGraph.EntryRoute> routes = Arrays.asList(
            new CenterGraph.EntryRoute(0, "ore*"),
            new CenterGraph.EntryRoute(1, "crushed*"),
            new CenterGraph.EntryRoute(2, "crushedPurified*"),
            new CenterGraph.EntryRoute(3, "crushedCentrifuged*"));

        // Put more specific prefixes before broader "crushed*" to mirror stage-aware route configuration.
        List<CenterGraph.EntryRoute> orderedRoutes = Arrays
            .asList(routes.get(0), routes.get(3), routes.get(2), routes.get(1));
        CenterGraph graph = new CenterGraph(
            1L,
            "Coexisting Ore Stages",
            10,
            true,
            Collections.singletonList("ore*|crushed*"),
            nodes,
            orderedRoutes,
            Collections.emptyList());

        int entryNode = graph.entryForItemKey(null, new String[] { stageTags[stageIndex] });
        assertEquals(stageIndex, entryNode, "Stage " + stageTags[stageIndex] + " must enter at node " + stageIndex);
    }

    // -------------------------------------------------------------------------
    // #199 #6: 19-State IdleReason Determinism & Completeness
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void idleReasonResolutionIsPureDeterministicAndCoversAll19States(@ForAll boolean running,
        @ForAll boolean allowedToWork, @ForAll boolean structureFormed, @ForAll boolean maintenanceRequired,
        @ForAll boolean hasRequiredPorts, @ForAll boolean hasModules,
        @ForAll @IntRange(min = 0, max = 4) int configuredGraphs, @ForAll @IntRange(min = 0, max = 4) int enabledGraphs,
        @ForAll boolean outputFull, @ForAll boolean hasAnyInput, @ForAll boolean queueWaiting,
        @ForAll boolean insufficientEnergyTier, @ForAll boolean insufficientEnergy, @ForAll boolean insufficientSteam,
        @ForAll boolean missingModule, @ForAll boolean chainBlocked, @ForAll boolean missingFluid,
        @ForAll boolean noMatchingGraph) {
        assertEquals(19, IdleReason.STATE_COUNT, "Phase II requires exactly 19 IdleReason states");

        IdleReason.Snapshot snap = new IdleReason.Snapshot(
            running,
            allowedToWork,
            structureFormed,
            maintenanceRequired,
            hasRequiredPorts,
            hasModules,
            configuredGraphs,
            Math.min(configuredGraphs, enabledGraphs),
            outputFull,
            hasAnyInput,
            queueWaiting,
            insufficientEnergyTier,
            insufficientEnergy,
            insufficientSteam,
            missingModule,
            chainBlocked,
            missingFluid,
            noMatchingGraph);

        IdleReason first = IdleReason.resolve(snap);
        IdleReason second = IdleReason.resolve(snap);
        assertSame(first, second, "IdleReason.resolve must be deterministic");
        assertEquals(first, IdleReason.fromName(first.name()));

        if (running) assertEquals(IdleReason.RUNNING, first);
        else if (!allowedToWork) assertEquals(IdleReason.DISABLED, first);
        else if (!structureFormed) assertEquals(IdleReason.INCOMPLETE_STRUCTURE, first);
        else if (maintenanceRequired) assertEquals(IdleReason.MAINTENANCE_REQUIRED, first);
    }

    @Property(tries = 200)
    void everyOneOfThe19IdleReasonsIsDirectlyReachable(@ForAll IdleReason target) {
        Set<IdleReason> reachable = EnumSet.noneOf(IdleReason.class);
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    true,
                    true,
                    true,
                    false,
                    true,
                    true,
                    1,
                    1,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    false,
                    true,
                    false,
                    true,
                    true,
                    1,
                    1,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    false,
                    false,
                    true,
                    true,
                    1,
                    1,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    true,
                    true,
                    true,
                    1,
                    1,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    false,
                    true,
                    1,
                    1,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    true,
                    false,
                    1,
                    1,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    true,
                    true,
                    0,
                    0,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    true,
                    true,
                    1,
                    0,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    true,
                    true,
                    1,
                    1,
                    true,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    true,
                    true,
                    1,
                    1,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    true,
                    true,
                    1,
                    1,
                    false,
                    true,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    true,
                    true,
                    1,
                    1,
                    false,
                    true,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    true,
                    true,
                    1,
                    1,
                    false,
                    true,
                    false,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    true,
                    true,
                    1,
                    1,
                    false,
                    true,
                    false,
                    false,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    true,
                    true,
                    1,
                    1,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    true,
                    false,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    true,
                    true,
                    1,
                    1,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    true,
                    false,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    true,
                    true,
                    1,
                    1,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    true,
                    false)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    true,
                    true,
                    1,
                    1,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    true)));
        reachable.add(
            IdleReason.resolve(
                new IdleReason.Snapshot(
                    false,
                    true,
                    true,
                    false,
                    true,
                    true,
                    1,
                    1,
                    false,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false)));

        assertEquals(19, reachable.size());
        assertTrue(reachable.contains(target), "IdleReason not reachable: " + target);
    }

    // -------------------------------------------------------------------------
    // Linear Duplicate-Bay Summation & Zero-Idle CompiledGraphSet Caching
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void duplicateBaysScaleLinearlyAndSteadyStateReusesCompiledGraphSet(@ForAll CenterModule module,
        @ForAll @IntRange(min = 0, max = 12) int g1, @ForAll @IntRange(min = 0, max = 12) int g2,
        @ForAll @IntRange(min = 0, max = 12) int g3) {
        int[][] counts = new int[CenterModule.MODULE_COUNT][CenterModule.GRADES];
        int[] row = { g1, g2, g3 };
        counts[module.ordinal()] = row.clone();

        CenterGraph graph = new CenterGraph(
            1L,
            "Linear Bay Test",
            10,
            true,
            Collections.singletonList("ore*"),
            Collections.singletonList(new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.BUS)));
        List<CenterGraph> list = Collections.singletonList(graph);

        CenterGraph.CompiledGraphSet compiled = CenterGraph.compileSet(list, counts);
        assertEquals(module.bayCount(row), compiled.bayCount(module));
        assertEquals(module.baySpeedSum(row), compiled.baySpeedSum(module));
        assertEquals(module.bayStandbyEuSum(row), compiled.bayStandbyEuSum(module));
        assertEquals(module.baySteamHoldSum(row), compiled.baySteamHoldSum(module));
        assertEquals(module.effectiveTimeMultiplier(row), compiled.effectiveTimeMultiplier(module), 1e-12);

        // Zero-idle steady state: identical inputs MUST return the exact cached instance.
        CenterGraph.CompiledGraphSet cached = CenterGraph.rebuildIfChanged(compiled, list, counts);
        assertSame(compiled, cached, "Steady-state rebuildIfChanged must not recompile unchanged graphs/bays");

        // Changing a bay count MUST trigger recompilation.
        int[][] mutated = new int[CenterModule.MODULE_COUNT][CenterModule.GRADES];
        mutated[module.ordinal()] = new int[] { g1 + 1, g2, g3 };
        CenterGraph.CompiledGraphSet rebuilt = CenterGraph.rebuildIfChanged(compiled, list, mutated);
        assertNotSame(compiled, rebuilt, "Bay count change must invalidate and rebuild CompiledGraphSet");
    }
}
