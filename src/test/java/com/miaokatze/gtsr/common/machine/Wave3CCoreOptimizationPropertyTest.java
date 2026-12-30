// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.LongRange;

import com.miaokatze.gtsr.common.machine.MTECriticalMachine.SteadyStateGates;
import com.miaokatze.gtsr.common.machine.MTEKineticProcessingArray.MarkDirtyThrottle;
import com.miaokatze.gtsr.common.machine.MTESingularityDrillingHub.CostCache;

/**
 * Pure-Java property-based tests (zero MC/GT {@code <clinit>} dependency) verifying Wave 3C Core P0
 * steady-state optimizations:
 * <ul>
 * <li>{@link MarkDirtyThrottle}: transition-immediate dirtiness + 20-tick periodic checkpoint.</li>
 * <li>{@link CostCache#nodeSteamContribution}: single-pass node cost resolution equivalence with legacy two-pass.</li>
 * <li>{@link SteadyStateGates}: hatch discovery cache invalidation and display-result diff-gate equivalence.</li>
 * </ul>
 */
class Wave3CCoreOptimizationPropertyTest {

    private static final class TickStep {

        final boolean stateTransition;
        final boolean workMutated;

        TickStep(boolean stateTransition, boolean workMutated) {
            this.stateTransition = stateTransition;
            this.workMutated = workMutated;
        }
    }

    private static final class BoundNodeSample {

        final boolean isActive;
        final boolean workerPresent;
        final boolean working;
        final boolean isMiner;
        final int tier;

        BoundNodeSample(boolean isActive, boolean workerPresent, boolean working, boolean isMiner, int tier) {
            this.isActive = isActive;
            this.workerPresent = workerPresent;
            this.working = working;
            this.isMiner = isMiner;
            this.tier = tier;
        }
    }

    private static final class DiscoveryEvent {

        final boolean force;
        final boolean dirty;
        final int ownerId;
        final long revision;
        final int tickDelta;

        DiscoveryEvent(boolean force, boolean dirty, int ownerId, long revision, int tickDelta) {
            this.force = force;
            this.dirty = dirty;
            this.ownerId = ownerId;
            this.revision = revision;
            this.tickDelta = tickDelta;
        }
    }

    private static final class DisplayEvent {

        final int reasonCode;
        final boolean working;
        final long batchEuPerTick;

        DisplayEvent(int reasonCode, boolean working, long batchEuPerTick) {
            this.reasonCode = reasonCode;
            this.working = working;
            this.batchEuPerTick = batchEuPerTick;
        }
    }

    @Provide
    Arbitrary<List<TickStep>> tickStepSequences() {
        return Combinators.combine(Arbitraries.of(false, false, false, false, true), Arbitraries.of(true, false))
            .as(TickStep::new)
            .list()
            .ofMinSize(1)
            .ofMaxSize(80);
    }

    @Provide
    Arbitrary<List<BoundNodeSample>> boundNodeLists() {
        return Combinators
            .combine(
                Arbitraries.of(true, false),
                Arbitraries.of(true, true, false),
                Arbitraries.of(true, false),
                Arbitraries.of(true, false),
                Arbitraries.integers()
                    .between(-1, 8))
            .as(BoundNodeSample::new)
            .list()
            .ofMinSize(0)
            .ofMaxSize(24);
    }

    @Provide
    Arbitrary<List<DiscoveryEvent>> discoverySequences() {
        return Combinators
            .combine(
                Arbitraries.of(false, false, false, true),
                Arbitraries.of(false, false, false, true),
                Arbitraries.integers()
                    .between(0, 2),
                Arbitraries.longs()
                    .between(0L, 4L),
                Arbitraries.integers()
                    .between(0, 25))
            .as(DiscoveryEvent::new)
            .list()
            .ofMinSize(1)
            .ofMaxSize(60);
    }

    @Provide
    Arbitrary<List<DisplayEvent>> displaySequences() {
        return Combinators.combine(
            Arbitraries.integers()
                .between(0, 3),
            Arbitraries.of(true, false),
            Arbitraries.of(0L, 128L, 8192L, 524_288L, Long.MAX_VALUE))
            .as(DisplayEvent::new)
            .list()
            .ofMinSize(1)
            .ofMaxSize(80);
    }

    @Property(tries = 200)
    void markDirtyCadencePreservesImmediateTransitionsAndPeriodicCheckpoints(
        @ForAll @LongRange(min = 0, max = 100_000) long startTick, @ForAll("tickStepSequences") List<TickStep> steps) {
        boolean dirtyPending = false;
        int unFlushedDirtyTicks = 0;

        for (int i = 0; i < steps.size(); i++) {
            long tick = startTick + i;
            TickStep step = steps.get(i);
            if (step.workMutated) {
                dirtyPending = true;
            }
            boolean isBoundary = (tick % MarkDirtyThrottle.CHECKPOINT_INTERVAL_TICKS) == 0L;
            boolean flushed = MarkDirtyThrottle.shouldMarkDirty(tick, step.stateTransition, dirtyPending);

            if (step.stateTransition) {
                assertTrue(flushed, "Start/stop/complete/mode transition must markDirty immediately");
            } else if (dirtyPending && isBoundary) {
                assertTrue(flushed, "Pending dirty state must checkpoint on 20-tick boundary");
            } else {
                assertFalse(flushed, "Steady intermediate or clean ticks must not trigger markDirty");
            }

            if (flushed) {
                dirtyPending = false;
                unFlushedDirtyTicks = 0;
            } else if (dirtyPending) {
                unFlushedDirtyTicks++;
                assertTrue(
                    unFlushedDirtyTicks < MarkDirtyThrottle.CHECKPOINT_INTERVAL_TICKS,
                    "Dirty state must never go 20 consecutive ticks without a checkpoint");
            }
        }
    }

    @Property(tries = 200)
    void singlePassDrillingHubNodeCostMatchesLegacyTwoPass(@ForAll("boundNodeLists") List<BoundNodeSample> nodes) {
        int legacyCost = CostCache.BASE_STEAM_PER_SECOND;
        int legacyLookups = 0;
        for (BoundNodeSample node : nodes) {
            if (!node.isActive) continue;
            // Legacy pass 1: resolveNodeWorking
            legacyLookups++;
            boolean working = node.workerPresent && node.working;
            if (!working) continue;
            // Legacy pass 2: resolveNodeTier
            legacyLookups++;
            int tier = node.workerPresent ? node.tier : 0;
            legacyCost += CostCache.nodeSteamCost(node.isMiner, tier);
        }

        int singlePassCost = CostCache.BASE_STEAM_PER_SECOND;
        int singlePassLookups = 0;
        for (BoundNodeSample node : nodes) {
            if (!node.isActive) continue;
            singlePassLookups++;
            if (!node.workerPresent) continue;
            singlePassCost += CostCache.nodeSteamContribution(true, true, node.working, node.isMiner, node.tier);
        }

        assertEquals(legacyCost, singlePassCost, "Single-pass cost must exactly match legacy two-pass cost");
        assertTrue(singlePassLookups <= legacyLookups, "Single-pass resolution must never exceed legacy lookup count");
    }

    @Property(tries = 200)
    void criticalHatchDiscoveryGateInvalidatesOnRevisionDirtyOwnerAndBoundary(
        @ForAll @LongRange(min = 0, max = 50_000) long startTick,
        @ForAll("discoverySequences") List<DiscoveryEvent> events) {
        long now = startTick;
        long lastDiscoveryTick = Long.MIN_VALUE;
        int lastOwner = Integer.MIN_VALUE;
        long lastRevision = Long.MIN_VALUE;

        for (DiscoveryEvent event : events) {
            now += event.tickDelta;
            boolean sameOwner = lastOwner == event.ownerId;
            boolean shouldRun = SteadyStateGates.shouldRunHatchDiscovery(
                event.force,
                event.dirty,
                sameOwner,
                lastRevision,
                event.revision,
                lastDiscoveryTick,
                now);

            boolean expected = event.force || event.dirty
                || !sameOwner
                || lastRevision != event.revision
                || lastDiscoveryTick == Long.MIN_VALUE
                || now - lastDiscoveryTick >= SteadyStateGates.HATCH_DISCOVERY_INTERVAL_TICKS
                || now < lastDiscoveryTick;

            assertEquals(expected, shouldRun, "Hatch discovery gate must match exact invalidation criteria");
            if (shouldRun) {
                lastDiscoveryTick = now;
                lastOwner = event.ownerId;
                lastRevision = event.revision;
            }
        }
    }

    @Property(tries = 200)
    void criticalDisplayResultDiffGateMatchesUnfilteredState(@ForAll("displaySequences") List<DisplayEvent> events) {
        int gatedKind = Integer.MIN_VALUE;
        long gatedEu = Long.MIN_VALUE;
        int gatedUpdates = 0;

        for (DisplayEvent event : events) {
            int refKind = SteadyStateGates.displayResultKind(event.reasonCode, event.working);
            long refEu = refKind == SteadyStateGates.RESULT_INSUFFICIENT_POWER ? event.batchEuPerTick : 0L;

            boolean changed = SteadyStateGates.shouldUpdateDisplayResult(gatedKind, gatedEu, refKind, refEu);
            boolean actuallyDifferent = (gatedKind != refKind)
                || (refKind == SteadyStateGates.RESULT_INSUFFICIENT_POWER && gatedEu != refEu);
            assertEquals(actuallyDifferent, changed, "Diff-gate must fire if and only if displayed result changes");

            if (changed) {
                gatedKind = refKind;
                gatedEu = refEu;
                gatedUpdates++;
            }

            assertEquals(refKind, gatedKind, "Displayed result kind must always match unfiltered state");
            assertEquals(refEu, gatedEu, "Displayed EU parameter must always match unfiltered state");
        }

        assertTrue(gatedUpdates <= events.size(), "Diff-gated updates must never exceed total tick count");
    }
}
