// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

import com.miaokatze.gtsr.common.machine.MTECriticalMachine.SteadyStateGates;
import com.miaokatze.gtsr.common.machine.MTESingularityDrillingHub.CostCache;
import com.miaokatze.gtsr.common.machine.MTESingularityMinerNode.MinerQueueCursor;
import com.miaokatze.gtsr.common.machine.base.MTEHubArrayBase.HubNodeCacheGate;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter.CenterSteadyStateGate;

/**
 * Pure-Java property-based tests (zero MC/GT {@code <clinit>} dependency) verifying Wave 3F-A
 * Hub / Singularity / Mineral / Critical post-construction hibernation and steady-state invariants.
 */
class Wave3FHubSingularityHibernationPropertyTest {

    private enum QueueOp {
        POP_SUCCESS,
        POP_OUTPUT_BLOCKED,
        REFILL_BATCH,
        CLEAR_QUEUE
    }

    private enum CriticalEvent {
        TICK_20,
        MARK_DIRTY,
        FORCE_CHECK,
        TOGGLE_RECOVERING,
        TOGGLE_VALIDATED,
        CHANGE_REVISION,
        CHANGE_OWNER,
        CYCLE_JOURNAL_STATE
    }

    @Provide
    Arbitrary<List<QueueOp>> queueOpSequences() {
        return Arbitraries.of(QueueOp.values())
            .list()
            .ofMinSize(1)
            .ofMaxSize(100);
    }

    @Provide
    Arbitrary<List<Boolean>> booleanSequences() {
        return Arbitraries.of(false, false, false, true, true, true)
            .list()
            .ofMinSize(1)
            .ofMaxSize(120);
    }

    @Provide
    Arbitrary<List<CriticalEvent>> criticalEventSequences() {
        return Arbitraries.of(CriticalEvent.values())
            .list()
            .ofMinSize(1)
            .ofMaxSize(80);
    }

    @Property(tries = 200)
    void hubAndDrillingNodeCacheRevalidatesLiveOn100TicksAndRetriesMissOn20Ticks(
        @ForAll @LongRange(min = 0, max = 10_000) long startTick,
        @ForAll("booleanSequences") List<Boolean> worldNodeAlivePerWindow) {

        boolean hubCached = false;
        long hubLastLookup = -1L;
        long hubNextLookup = 0L;
        int hubWorldLookups = 0;

        boolean drillCached = false;
        long drillLastLookup = -1L;
        long drillNextLookup = 0L;
        int drillWorldLookups = 0;

        int steadyLiveWindows = 0;

        for (int w = 0; w < worldNodeAlivePerWindow.size(); w++) {
            long now = startTick + w * 20L;
            boolean worldAlive = worldNodeAlivePerWindow.get(w);
            boolean prevAlive = w > 0 && worldNodeAlivePerWindow.get(w - 1);
            if (worldAlive && prevAlive) {
                steadyLiveWindows++;
            }

            // Hub array cache resolution (loadChunk = true, simulating transferWithBoundNodes every 20t)
            boolean hubResolved;
            if (HubNodeCacheGate.shouldReuseCachedLive(hubCached, hubLastLookup, hubNextLookup, now)) {
                if (worldAlive) {
                    hubResolved = true;
                } else {
                    hubCached = false;
                    hubNextLookup = 0L;
                    hubWorldLookups++;
                    hubLastLookup = now;
                    hubResolved = false;
                    hubNextLookup = HubNodeCacheGate.nextLookupTick(now, false);
                }
            } else {
                hubWorldLookups++;
                hubLastLookup = now;
                hubCached = worldAlive;
                hubResolved = worldAlive;
                hubNextLookup = HubNodeCacheGate.nextLookupTick(now, worldAlive);
            }
            assertEquals(worldAlive, hubResolved, "Hub cached resolution must match live world state");

            // Drilling hub worker cache resolution (loadChunk = true, simulating 20t transfer)
            boolean drillResolved;
            if (CostCache.shouldReuseCachedWorker(drillCached, drillLastLookup, drillNextLookup, now)) {
                if (worldAlive) {
                    drillResolved = true;
                } else {
                    drillCached = false;
                    drillNextLookup = 0L;
                    drillWorldLookups++;
                    drillLastLookup = now;
                    drillResolved = false;
                    drillNextLookup = CostCache.nextWorkerLookupTick(now, false);
                }
            } else {
                drillWorldLookups++;
                drillLastLookup = now;
                drillCached = worldAlive;
                drillResolved = worldAlive;
                drillNextLookup = CostCache.nextWorkerLookupTick(now, worldAlive);
            }
            assertEquals(worldAlive, drillResolved, "Drilling hub cached worker must match live world state");
        }

        assertEquals(hubWorldLookups, drillWorldLookups, "Hub and drilling cache lookup counts must match");
        if (steadyLiveWindows >= 5) {
            assertTrue(
                hubWorldLookups < worldNodeAlivePerWindow.size(),
                "100-tick live revalidation must cut steady-state world/TE lookups compared to 20-tick polling");
        }
        assertTrue(HubNodeCacheGate.shouldSkipMissRetry(false, startTick + 20L, startTick + 19L));
        assertFalse(HubNodeCacheGate.shouldSkipMissRetry(false, startTick + 20L, startTick + 20L));
        assertFalse(HubNodeCacheGate.shouldSkipMissRetry(true, startTick + 20L, startTick + 10L));
    }

    @Property(tries = 200)
    void minerQueueCursorMatchesLegacyArrayListRemoveZeroAndAddZeroFifoOrder(
        @ForAll @IntRange(min = 1, max = 25) int initialBatchSize, @ForAll("queueOpSequences") List<QueueOp> ops) {

        ArrayList<Integer> legacyQueue = new ArrayList<>();
        ArrayList<Integer> cursorQueue = new ArrayList<>();
        MinerQueueCursor cursor = new MinerQueueCursor();

        int nextId = 1;
        for (int i = 0; i < initialBatchSize; i++) {
            legacyQueue.add(nextId);
            cursorQueue.add(nextId);
            nextId++;
        }

        for (QueueOp op : ops) {
            switch (op) {
                case POP_SUCCESS -> {
                    boolean legacyHas = !legacyQueue.isEmpty();
                    boolean cursorHas = cursor.hasNext(cursorQueue.size());
                    assertEquals(legacyHas, cursorHas, "Queue non-empty state must match");
                    if (legacyHas) {
                        int expected = legacyQueue.remove(0);
                        int actual = cursorQueue.get(cursor.nextIndex());
                        assertEquals(expected, actual, "Popped ore element must match FIFO order");
                        if (cursor.isExhausted(cursorQueue.size())) {
                            cursorQueue.clear();
                            cursor.reset();
                        }
                    }
                }
                case POP_OUTPUT_BLOCKED -> {
                    boolean legacyHas = !legacyQueue.isEmpty();
                    boolean cursorHas = cursor.hasNext(cursorQueue.size());
                    assertEquals(legacyHas, cursorHas, "Queue non-empty state must match before rewind");
                    if (legacyHas) {
                        int expected = legacyQueue.remove(0);
                        legacyQueue.add(0, expected);
                        int actual = cursorQueue.get(cursor.nextIndex());
                        cursor.rewindOne();
                        assertEquals(expected, actual, "Blocked ore element must match before rewind");
                    }
                }
                case REFILL_BATCH -> {
                    legacyQueue.clear();
                    cursorQueue.clear();
                    cursor.reset();
                    for (int i = 0; i < 4; i++) {
                        legacyQueue.add(nextId);
                        cursorQueue.add(nextId);
                        nextId++;
                    }
                }
                case CLEAR_QUEUE -> {
                    legacyQueue.clear();
                    cursorQueue.clear();
                    cursor.reset();
                }
            }

            assertEquals(
                legacyQueue.size(),
                cursorQueue.size() - cursor.position(),
                "Remaining unread element count must match legacy ArrayList size");
        }
    }

    @Property(tries = 200)
    void mineralCenterAndDrillingHubTransitionGatesFireZeroTimesInSteadyState(
        @ForAll("booleanSequences") List<Boolean> activeStates, @ForAll boolean hasMeInputBus,
        @ForAll boolean hasPhysicalItem, @ForAll boolean fluidMatches, @ForAll boolean hasTag,
        @ForAll @IntRange(min = 0, max = 100_000) int tankAmount,
        @ForAll @LongRange(min = 0, max = 100_000) long needed) {

        boolean currentActive = false;
        boolean fireboxSynced = false;
        boolean lastFirebox = false;
        boolean drillSynced = false;
        boolean drillLastFirebox = false;
        int steadyStateActiveWrites = 0;
        int steadyStateFireboxWrites = 0;

        for (int i = 0; i < activeStates.size(); i++) {
            boolean desired = activeStates.get(i);
            boolean expectedActiveChange = (desired != currentActive);
            boolean activeUpdated = CenterSteadyStateGate.shouldUpdateActive(currentActive, desired);
            assertEquals(expectedActiveChange, activeUpdated, "Active gate must fire only on change");
            if (activeUpdated) {
                currentActive = desired;
            } else if (i > 0 && desired == activeStates.get(i - 1)) {
                steadyStateActiveWrites += activeUpdated ? 1 : 0;
            }

            boolean expectedFireboxChange = !fireboxSynced || (lastFirebox != desired);
            boolean centerFirebox = CenterSteadyStateGate.shouldUpdateFirebox(fireboxSynced, lastFirebox, desired);
            boolean drillFirebox = CostCache.shouldSyncFirebox(drillSynced, drillLastFirebox, desired);
            assertEquals(expectedFireboxChange, centerFirebox);
            assertEquals(expectedFireboxChange, drillFirebox);
            if (centerFirebox) {
                if (fireboxSynced && desired == lastFirebox) steadyStateFireboxWrites++;
                fireboxSynced = true;
                lastFirebox = desired;
            }
            if (drillFirebox) {
                drillSynced = true;
                drillLastFirebox = desired;
            }
        }

        assertEquals(0, steadyStateActiveWrites, "Active gate must fire 0 times in steady state");
        assertEquals(0, steadyStateFireboxWrites, "Firebox gate must fire 0 times in steady state");
        assertEquals(
            !hasMeInputBus && !hasPhysicalItem,
            CenterSteadyStateGate.shouldSkipEmptyAdmission(hasMeInputBus, hasPhysicalItem),
            "Empty admission fast-skip must trigger iff no ME bus and no physical items");
        assertEquals(
            fluidMatches && !hasTag && needed > 0L && tankAmount >= needed,
            CenterSteadyStateGate.canUseFastSteamTank(fluidMatches, hasTag, tankAmount, needed),
            "Fast steam tank eligibility must match exact fluid/tag/amount contract");
    }

    @Property(tries = 200)
    void criticalPostConstructionHibernationExtendsIntervalOnlyWhenCompleteAndValidated(
        @ForAll @LongRange(min = 0, max = 50_000) long startTick,
        @ForAll("criticalEventSequences") List<CriticalEvent> events) {

        int journalState = 0;
        boolean validated = false;
        boolean recovering = false;
        boolean dirty = true;
        boolean sameOwner = true;
        long cachedRev = 1L;
        long currentRev = 1L;
        long lastDiscoveryTick = Long.MIN_VALUE;
        boolean hasCachedPorts = false;
        long now = startTick;

        int activePhaseMismatches = 0;

        for (CriticalEvent event : events) {
            boolean force = false;
            switch (event) {
                case TICK_20 -> now += 20L;
                case MARK_DIRTY -> dirty = true;
                case FORCE_CHECK -> force = true;
                case TOGGLE_RECOVERING -> recovering = !recovering;
                case TOGGLE_VALIDATED -> validated = !validated;
                case CHANGE_REVISION -> currentRev++;
                case CHANGE_OWNER -> sameOwner = false;
                case CYCLE_JOURNAL_STATE -> journalState = (journalState + 1) % 5;
            }

            boolean canHibernate = SteadyStateGates.canHibernatePostConstruction(
                journalState,
                validated,
                recovering,
                dirty,
                sameOwner,
                cachedRev,
                currentRev,
                hasCachedPorts);

            boolean postDecision = SteadyStateGates.shouldRunHatchDiscoveryPostConstruction(
                force,
                dirty,
                sameOwner,
                cachedRev,
                currentRev,
                lastDiscoveryTick,
                now,
                journalState,
                validated,
                recovering,
                hasCachedPorts);

            boolean legacyDecision = SteadyStateGates
                .shouldRunHatchDiscovery(force, dirty, sameOwner, cachedRev, currentRev, lastDiscoveryTick, now);

            if (!canHibernate) {
                if (postDecision != legacyDecision) {
                    activePhaseMismatches++;
                }
            } else {
                // During post-construction hibernation, interval is strictly 400t instead of 100t.
                boolean expectedHibernating = force || lastDiscoveryTick == Long.MIN_VALUE
                    || now < lastDiscoveryTick
                    || (now - lastDiscoveryTick >= SteadyStateGates.POST_CONSTRUCTION_HATCH_INTERVAL_TICKS);
                assertEquals(
                    expectedHibernating,
                    postDecision,
                    "Post-construction hibernation must use 400t interval when complete, validated, and clean");
            }

            if (postDecision) {
                lastDiscoveryTick = now;
                dirty = false;
                sameOwner = true;
                cachedRev = currentRev;
                hasCachedPorts = true;
            }
        }

        assertEquals(
            0,
            activePhaseMismatches,
            "Active construction, unvalidated, or recovery states must match legacy discovery cadence 100%");
    }
}
