// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import net.jqwik.api.constraints.Size;

import com.miaokatze.gtsr.common.machine.MTESingularityDrillingHub.CostCache;

/**
 * Pure-Java property-based tests for {@link MTESingularityDrillingHub.CostCache}, verifying exact
 * 20-tick boundary equivalence, intermediate-tick cache reuse, and immediate invalidation on node mutations.
 */
class DrillingHubCostCachePropertyTest {

    private static final int[] EXPECTED_DRILL_COSTS = { 2_000, 6_000, 12_000, 20_000 };
    private static final int[] EXPECTED_MINER_COSTS = { 5_000, 10_000, 20_000, 80_000, 240_000 };

    private static final class SimNode {

        final boolean isMiner;
        boolean active;
        final boolean working;
        int tier;

        SimNode(boolean isMiner, boolean active, boolean working, int tier) {
            this.isMiner = isMiner;
            this.active = active;
            this.working = working;
            this.tier = tier;
        }
    }

    @Provide
    Arbitrary<SimNode> simNodes() {
        return Combinators
            .combine(
                Arbitraries.of(true, false),
                Arbitraries.of(true, false),
                Arbitraries.of(true, false),
                Arbitraries.integers()
                    .between(0, 6))
            .as(SimNode::new);
    }

    @Provide
    Arbitrary<List<SimNode>> simNodeLists() {
        return simNodes().list()
            .ofMinSize(0)
            .ofMaxSize(12);
    }

    @Provide
    Arbitrary<List<SimNode>> nonEmptySimNodeLists() {
        return simNodes().list()
            .ofMinSize(1)
            .ofMaxSize(8);
    }

    private static int computeFreshCost(List<SimNode> nodes) {
        int total = CostCache.BASE_STEAM_PER_SECOND;
        for (SimNode node : nodes) {
            if (!node.active || !node.working) continue;
            total += CostCache.nodeSteamCost(node.isMiner, node.tier);
        }
        return total;
    }

    @Example
    void initialStateIsDirtyAndRefreshesOnFirstNonBoundaryTick() {
        CostCache cache = new CostCache();
        assertTrue(cache.isDirty());
        assertTrue(cache.shouldRefresh(7L));
        cache.update(CostCache.BASE_STEAM_PER_SECOND, true);
        assertFalse(cache.isDirty());
        assertFalse(cache.shouldRefresh(8L));
        assertTrue(cache.shouldRefresh(20L));
    }

    @Property(tries = 200)
    void boundaryTicksAlwaysRefreshAndIntermediateTicksReuseCache(
        @ForAll @LongRange(min = 0, max = 100_000) long startTick, @ForAll @IntRange(min = 21, max = 65) int tickCount,
        @ForAll("simNodeLists") List<SimNode> nodes,
        @ForAll @Size(min = 65, max = 65) List<Boolean> superheatedByTick) {
        CostCache cache = new CostCache();
        int scanCount = 0;
        int lastScannedCost = -1;
        boolean lastScannedSuperheated = false;

        for (int i = 0; i < tickCount; i++) {
            long tick = startTick + i;
            boolean isBoundary = (tick % CostCache.REFRESH_INTERVAL_TICKS) == 0L;
            boolean superheatedNow = superheatedByTick.get(i);
            int freshCost = computeFreshCost(nodes);

            boolean shouldRefresh = cache.shouldRefresh(tick);
            if (i == 0 || isBoundary) {
                assertTrue(shouldRefresh, "Must refresh on initial tick and every 20-tick boundary");
            } else {
                assertFalse(shouldRefresh, "Must reuse cache on clean intermediate ticks");
            }

            if (shouldRefresh) {
                scanCount++;
                lastScannedCost = freshCost;
                lastScannedSuperheated = superheatedNow;
                cache.update(freshCost, superheatedNow);
                assertFalse(cache.isDirty());
            }

            if (isBoundary) {
                assertEquals(freshCost, cache.steamCost(), "Steam cost on 20-tick boundary must match fresh scan");
                assertEquals(
                    superheatedNow,
                    cache.isSuperheated(),
                    "Superheated flag on 20-tick boundary must match fresh scan");
            } else {
                assertEquals(lastScannedCost, cache.steamCost());
                assertEquals(lastScannedSuperheated, cache.isSuperheated());
            }
        }

        assertTrue(scanCount < tickCount, "Caching must eliminate scans on intermediate ticks");
    }

    @Property(tries = 200)
    void bindUnbindToggleAndUpgradeInvalidateImmediatelyOffBoundary(
        @ForAll @LongRange(min = 0, max = 50_000) long baseCycle, @ForAll @IntRange(min = 1, max = 18) int offset,
        @ForAll("nonEmptySimNodeLists") List<SimNode> initialNodes, @ForAll("simNodes") SimNode addedNode,
        @ForAll @IntRange(min = 0, max = 3) int mutationKind, @ForAll boolean initialSuperheated,
        @ForAll boolean postMutationSuperheated) {
        long boundaryTick = baseCycle * CostCache.REFRESH_INTERVAL_TICKS;
        long mutationTick = boundaryTick + offset;
        assertFalse(mutationTick % CostCache.REFRESH_INTERVAL_TICKS == 0L);

        List<SimNode> nodes = new ArrayList<SimNode>();
        for (SimNode n : initialNodes) {
            nodes.add(new SimNode(n.isMiner, n.active, n.working, n.tier));
        }

        CostCache cache = new CostCache();
        assertTrue(cache.shouldRefresh(boundaryTick));
        cache.update(computeFreshCost(nodes), initialSuperheated);
        assertFalse(cache.shouldRefresh(mutationTick));

        if (mutationKind == 0) {
            // Bind new node
            nodes.add(addedNode);
        } else if (mutationKind == 1) {
            // Unbind existing node
            nodes.remove(0);
        } else if (mutationKind == 2) {
            // Toggle active flag from GUI
            nodes.get(0).active = !nodes.get(0).active;
        } else {
            // Upgrade tier from GUI
            nodes.get(0).tier++;
        }
        cache.markDirty();

        assertTrue(cache.isDirty());
        assertTrue(cache.shouldRefresh(mutationTick), "Dirty cache must refresh immediately even off 20-tick boundary");

        int expectedCost = computeFreshCost(nodes);
        cache.update(expectedCost, postMutationSuperheated);
        assertFalse(cache.isDirty());
        assertEquals(expectedCost, cache.steamCost());
        assertEquals(postMutationSuperheated, cache.isSuperheated());

        long nextTick = mutationTick + 1L;
        if (nextTick % CostCache.REFRESH_INTERVAL_TICKS != 0L) {
            assertFalse(cache.shouldRefresh(nextTick), "Subsequent non-boundary tick must not rescan after refresh");
        }
    }

    @Property(tries = 200)
    void nodeSteamCostClampsTiersAndIsMonotonic(@ForAll boolean isMiner,
        @ForAll @IntRange(min = -5, max = 12) int tier) {
        int[] table = isMiner ? EXPECTED_MINER_COSTS : EXPECTED_DRILL_COSTS;
        int expectedIndex = Math.max(0, Math.min(tier, table.length - 1));
        int cost = CostCache.nodeSteamCost(isMiner, tier);
        assertEquals(table[expectedIndex], cost);

        int nextCost = CostCache.nodeSteamCost(isMiner, tier + 1);
        assertTrue(nextCost >= cost, "Higher tier must never cost less than lower tier");
    }
}
