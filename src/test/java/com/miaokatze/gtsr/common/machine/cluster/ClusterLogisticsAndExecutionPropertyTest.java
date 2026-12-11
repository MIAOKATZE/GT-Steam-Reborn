// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.cluster;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;

/**
 * Pure-Java property-based suites for {@link ClusterChainFSM}, {@link LogisticsChain},
 * {@link ExecutionPlan}, and {@link ClusterParams}.
 */
class ClusterLogisticsAndExecutionPropertyTest {

    @Provide
    Arbitrary<List<ChainLink>> chainLinks() {
        return Arbitraries.of(ChainLink.values())
            .list()
            .ofMinSize(0)
            .ofMaxSize(24);
    }

    @Provide
    Arbitrary<List<ChainLink>> nonEmptyChainLinks() {
        return Arbitraries.of(ChainLink.values())
            .list()
            .ofMinSize(1)
            .ofMaxSize(ClusterParams.CHAIN_MAX_LINKS);
    }

    @Provide
    Arbitrary<List<ChainLink>> nullableChainLinks() {
        return Arbitraries.of(ChainLink.values())
            .injectNull(0.15)
            .list()
            .ofMinSize(0)
            .ofMaxSize(24);
    }

    // ==================== ClusterChainFSM Properties ====================

    @Property(tries = 200)
    void fsmSimulateMatchesStepByStepAndUnknownAlwaysPassesThrough(@ForAll("chainLinks") List<ChainLink> chain,
        @ForAll ClusterChainFSM.Form form, @ForAll ChainLink link) {
        assertEquals(ClusterChainFSM.Form.ORE, ClusterChainFSM.start());
        assertEquals(
            form == ClusterChainFSM.Form.DUST || form == ClusterChainFSM.Form.INGOT,
            ClusterChainFSM.isTerminal(form));
        assertEquals(
            ClusterChainFSM.Form.UNKNOWN,
            ClusterChainFSM.next(ClusterChainFSM.Form.UNKNOWN, link),
            "UNKNOWN form must pass through every ChainLink unchanged");

        if (form != ClusterChainFSM.Form.UNKNOWN) {
            assertEquals(ClusterChainFSM.Form.INGOT, ClusterChainFSM.next(form, ChainLink.FURNACE));
            assertEquals(ClusterChainFSM.Form.INGOT, ClusterChainFSM.next(form, ChainLink.FURNACE_PRIMARY));
        }

        ClusterChainFSM.Form stepped = ClusterChainFSM.start();
        for (ChainLink step : chain) {
            stepped = ClusterChainFSM.next(stepped, step);
        }
        assertEquals(stepped, ClusterChainFSM.simulate(chain));
    }

    @Property(tries = 200)
    void fsmSimulateCompositionAndEmptyNullBase(@ForAll("chainLinks") List<ChainLink> prefix,
        @ForAll("chainLinks") List<ChainLink> suffix) {
        assertEquals(ClusterChainFSM.Form.ORE, ClusterChainFSM.simulate(null));
        assertEquals(ClusterChainFSM.Form.ORE, ClusterChainFSM.simulate(Collections.emptyList()));

        List<ChainLink> combined = new ArrayList<>(prefix.size() + suffix.size());
        combined.addAll(prefix);
        combined.addAll(suffix);

        ClusterChainFSM.Form mid = ClusterChainFSM.simulate(prefix);
        assertNotEquals(ClusterChainFSM.Form.UNKNOWN, mid, "simulate from start must never produce UNKNOWN");
        ClusterChainFSM.Form folded = mid;
        for (ChainLink step : suffix) {
            folded = ClusterChainFSM.next(folded, step);
        }
        ClusterChainFSM.Form full = ClusterChainFSM.simulate(combined);
        assertEquals(folded, full, "simulate(a + b) must equal folding b from simulate(a)");
        assertNotEquals(ClusterChainFSM.Form.UNKNOWN, full);
    }

    // ==================== LogisticsChain Properties ====================

    @Property(tries = 200)
    void logisticsChainAppendCapCountAndDirtyFlag(@ForAll("nullableChainLinks") List<ChainLink> inputs) {
        LogisticsChain chain = new LogisticsChain();
        assertFalse(chain.isDirty());
        assertTrue(chain.isEmpty());

        int expectedLen = 0;
        for (ChainLink link : inputs) {
            chain.clearDirty();
            chain.append(link);
            if (link != null && expectedLen < ClusterParams.CHAIN_MAX_LINKS) {
                expectedLen++;
                assertTrue(chain.isDirty(), "Valid append must mark chain dirty");
            } else {
                assertFalse(chain.isDirty(), "Null or over-cap append must not mark chain dirty");
            }
            assertEquals(expectedLen, chain.length());
            assertTrue(chain.length() <= ClusterParams.CHAIN_MAX_LINKS);
        }

        int totalCount = 0;
        for (ChainLink candidate : ChainLink.values()) {
            totalCount += chain.countOf(candidate);
        }
        assertEquals(chain.length(), totalCount, "Sum of countOf across all ChainLinks must equal chain length");
        assertEquals(0, chain.countOf(null), "Valid chain must contain zero nulls");
    }

    @Property(tries = 200)
    void logisticsChainRemoveAtMoveAndOrdinalRoundTrip(@ForAll("nonEmptyChainLinks") List<ChainLink> initial,
        @ForAll @IntRange(min = -3, max = 18) int idx, @ForAll @IntRange(min = -2, max = 2) int dir,
        @ForAll @IntRange(min = -5, max = 25) int peakIndex) {
        LogisticsChain chain = new LogisticsChain();
        chain.setLinks(initial);
        assertTrue(chain.isDirty());
        chain.clearDirty();

        LogisticsChain restored = LogisticsChain.fromOrdinalArray(chain.toOrdinalArray(), peakIndex);
        assertEquals(chain.getLinks(), restored.getLinks());
        assertEquals(Math.max(0, Math.min(chain.length() - 1, peakIndex)), restored.getPeakIndex());

        List<ChainLink> beforeMove = new ArrayList<>(chain.getLinks());
        int target = idx + dir;
        boolean validMove = idx >= 0 && idx < chain.length() && target >= 0 && target < chain.length();
        chain.move(idx, dir);
        if (!validMove) {
            assertFalse(chain.isDirty(), "Out-of-bounds move must not mark dirty");
            assertEquals(beforeMove, chain.getLinks());
        } else {
            assertTrue(chain.isDirty(), "In-bounds move must mark dirty");
            for (ChainLink candidate : ChainLink.values()) {
                int beforeCount = Collections.frequency(beforeMove, candidate);
                assertEquals(beforeCount, chain.countOf(candidate), "move must preserve link multiset");
            }
            chain.move(target, -dir);
            assertEquals(beforeMove, chain.getLinks(), "Inverse move must restore exact order");
        }

        chain.clearDirty();
        int lenBefore = chain.length();
        if (idx >= 0 && idx < lenBefore) {
            ChainLink removed = chain.getLinks()
                .get(idx);
            int countBefore = chain.countOf(removed);
            chain.removeAt(idx);
            assertTrue(chain.isDirty(), "In-bounds removeAt must mark dirty");
            assertEquals(lenBefore - 1, chain.length());
            assertEquals(countBefore - 1, chain.countOf(removed));
        } else {
            chain.removeAt(idx);
            assertFalse(chain.isDirty(), "Out-of-bounds removeAt must not mark dirty");
            assertEquals(lenBefore, chain.length());
        }
    }

    // ==================== ExecutionPlan Properties ====================

    @Property(tries = 200)
    void executionPlanEffectiveParallelAndTierFallback(@ForAll @IntRange(min = -5, max = 8) int tierIdx,
        @ForAll @IntRange(min = 0, max = ClusterParams.TIER_COUNT - 1) int tierA,
        @ForAll @IntRange(min = 0, max = ClusterParams.TIER_COUNT - 1) int tierB) {
        int expected = (tierIdx < 0 || tierIdx >= ClusterParams.TIER_COUNT) ? ClusterParams.LOGISTICS_BASE_PARALLEL[0]
            : ClusterParams.LOGISTICS_BASE_PARALLEL[tierIdx];
        assertEquals(expected, ExecutionPlan.effectiveParallel(tierIdx, null));
        assertEquals(expected, ExecutionPlan.effectiveParallel(tierIdx, BoosterState.EMPTY));

        if (tierA <= tierB) {
            assertTrue(
                ExecutionPlan.effectiveParallel(tierA, null) <= ExecutionPlan.effectiveParallel(tierB, null),
                "effectiveParallel must be monotone non-decreasing across valid tiers");
        }
    }

    @Property(tries = 200)
    void executionPlanItemTimeAndThroughputInvariants(@ForAll("chainLinks") List<ChainLink> chainA,
        @ForAll("chainLinks") List<ChainLink> chainB,
        @ForAll @IntRange(min = 0, max = ClusterParams.TIER_COUNT - 1) int tierA,
        @ForAll @IntRange(min = 0, max = ClusterParams.TIER_COUNT - 1) int tierB) {
        assertEquals(0.0, ExecutionPlan.itemTimeSec(chainA, -1, null, null), 0.0);
        assertEquals(0.0, ExecutionPlan.itemTimeSec(chainA, ClusterParams.TIER_COUNT, null, null), 0.0);
        assertEquals(0.0, ExecutionPlan.chainThroughputPerSec(chainA, -1, null, null), 0.0);

        double logistics = ClusterParams.LOGISTICS_TIME_SEC[tierA];
        assertEquals(logistics, ExecutionPlan.itemTimeSec(null, tierA, null, null), 1e-12);
        assertEquals(logistics, ExecutionPlan.itemTimeSec(Collections.emptyList(), tierA, null, null), 1e-12);

        List<ChainLink> combined = new ArrayList<>(chainA.size() + chainB.size());
        combined.addAll(chainA);
        combined.addAll(chainB);
        double timeA = ExecutionPlan.itemTimeSec(chainA, tierA, null, null);
        double timeB = ExecutionPlan.itemTimeSec(chainB, tierA, null, null);
        double timeAB = ExecutionPlan.itemTimeSec(combined, tierA, null, null);
        assertEquals((timeA - logistics) + (timeB - logistics), timeAB - logistics, 1e-9);

        if (tierA <= tierB) {
            assertTrue(
                ExecutionPlan.itemTimeSec(chainA, tierB, null, null) <= timeA + 1e-12,
                "Higher cluster tier must not increase itemTimeSec");
        }

        double expectedThroughput = ExecutionPlan.effectiveParallel(tierA, null) / Math.max(0.05, timeA);
        assertEquals(expectedThroughput, ExecutionPlan.chainThroughputPerSec(chainA, tierA, null, null), 1e-9);
    }

    @Property(tries = 200)
    void executionPlanChainSteamWeightedAverageBounds(@ForAll("nonEmptyChainLinks") List<ChainLink> chain,
        @ForAll @IntRange(min = 0, max = ClusterParams.TIER_COUNT - 1) int tierIdx,
        @ForAll @IntRange(min = 2, max = 4) int repeatCount, @ForAll long shuffleSeed) {
        assertEquals(0.0, ExecutionPlan.chainSteamLps(null, tierIdx, null), 0.0);
        assertEquals(0.0, ExecutionPlan.chainSteamLps(Collections.emptyList(), tierIdx, null), 0.0);
        assertEquals(0.0, ExecutionPlan.chainSteamLps(chain, -1, null), 0.0);

        double steam = ExecutionPlan.chainSteamLps(chain, tierIdx, null);
        assertEquals(steam, ExecutionPlan.computeChainSteam(chain, tierIdx, null), 0.0);

        int minSteam = Integer.MAX_VALUE;
        int maxSteam = Integer.MIN_VALUE;
        for (ChainLink link : chain) {
            minSteam = Math.min(minSteam, link.getBaseSteamLps());
            maxSteam = Math.max(maxSteam, link.getBaseSteamLps());
        }
        assertTrue(
            steam >= minSteam - 1e-9 && steam <= maxSteam + 1e-9,
            "Weighted chain steam must lie within [min(baseSteamLps), max(baseSteamLps)]");

        List<ChainLink> repeated = new ArrayList<>(chain.size() * repeatCount);
        for (int i = 0; i < repeatCount; i++) {
            repeated.addAll(chain);
        }
        assertEquals(steam, ExecutionPlan.chainSteamLps(repeated, tierIdx, null), 1e-6);

        List<ChainLink> shuffled = new ArrayList<>(chain);
        Collections.shuffle(shuffled, new Random(shuffleSeed));
        assertEquals(steam, ExecutionPlan.chainSteamLps(shuffled, tierIdx, null), 1e-6);
    }

    // ==================== ClusterParams Properties ====================

    @Property(tries = 200)
    void clusterParamsAmplifierFluidAndTierClamp(@ForAll ClusterParams.BoosterType type,
        @ForAll @IntRange(min = -10, max = 10) int rawTier) {
        int clamped = Math.max(0, Math.min(rawTier, ClusterParams.TIER_COUNT - 1));
        int cost = ClusterParams.amplifierFluidLps(type, rawTier);
        assertTrue(cost > 0, "amplifierFluidLps must always be positive");
        assertEquals(ClusterParams.amplifierFluidLps(type, clamped), cost, "Out-of-bounds tier must clamp to edges");

        for (int t = 0; t < ClusterParams.TIER_COUNT - 1; t++) {
            assertTrue(
                ClusterParams.amplifierFluidLps(type, t) < ClusterParams.amplifierFluidLps(type, t + 1),
                "amplifierFluidLps must strictly increase with tier");
        }

        ClusterParams.ClusterTier tier = ClusterParams.ClusterTier.get(rawTier);
        if (rawTier >= 0 && rawTier < ClusterParams.TIER_COUNT) {
            assertEquals(rawTier, tier.getIndex());
        } else {
            assertEquals(ClusterParams.ClusterTier.BRONZE, tier);
        }
    }
}
