// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

import com.miaokatze.gtsr.common.critical.CriticalMachineState.SteadyStateTracker;
import com.miaokatze.gtsr.common.critical.CriticalMachineState.SteadyStateTracker.ChunkLoadedCache;
import com.miaokatze.gtsr.common.critical.CriticalMachineState.SteadyStateTracker.ProtectionFlushTracker;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine.SteadyStateGates;

/**
 * Pure-Java property-based tests for Wave 3D-B steady-state optimizations (zero MC/GT {@code <clinit>} dependency).
 * Covers revision-gated render anchor sync, tri-state chunk-loaded caching, coalesced protection dirty flushes,
 * and 100-tick event-driven hatch discovery gating.
 */
class Wave3DCriticalSteadyStatePropertyTest {

    enum AnchorEvent {
        NOOP,
        VISUAL_CHANGE,
        PROTECTION_CHANGE,
        TOGGLE_LOOM_VISIBLE,
        OWNER_CHANGE
    }

    enum ChunkEvent {
        READ_LOOM,
        READ_STRUCTURE,
        FLIP_WORLD_LOOM_LOADED,
        FLIP_WORLD_STRUCTURE_LOADED,
        STRUCTURE_CHUNK_CHANGED
    }

    enum FlushEvent {
        MARK_DIRTY,
        TICK_END_FLUSH,
        SAVE_FLUSH,
        INVALIDATE_FLUSH,
        TOGGLE_CAN_FLUSH
    }

    @Provide
    Arbitrary<List<AnchorEvent>> anchorEvents() {
        return Arbitraries.of(AnchorEvent.values())
            .list()
            .ofMinSize(1)
            .ofMaxSize(80);
    }

    @Provide
    Arbitrary<List<ChunkEvent>> chunkEvents() {
        return Arbitraries.of(ChunkEvent.values())
            .list()
            .ofMinSize(1)
            .ofMaxSize(80);
    }

    @Provide
    Arbitrary<List<FlushEvent>> flushEvents() {
        return Arbitraries.of(FlushEvent.values())
            .list()
            .ofMinSize(1)
            .ofMaxSize(80);
    }

    @Property(tries = 200)
    void revisionCounterRenderAnchorSyncSkipsUnchangedAndFiresOnTransitions(
        @ForAll("anchorEvents") List<AnchorEvent> events, @ForAll boolean initialLoomVisible) {
        int visualRev = 1;
        int protectionRev = 1;
        boolean loomVisible = initialLoomVisible;

        int lastSyncedVisualRev = Integer.MIN_VALUE;
        int lastSyncedProtectionRev = Integer.MIN_VALUE;
        boolean lastSyncedLoomVisible = false;
        boolean sameOwner = false;

        for (AnchorEvent event : events) {
            boolean expectedChange = !sameOwner || lastSyncedVisualRev != visualRev
                || lastSyncedProtectionRev != protectionRev
                || lastSyncedLoomVisible != loomVisible;

            switch (event) {
                case NOOP -> {}
                case VISUAL_CHANGE -> {
                    visualRev++;
                    expectedChange = true;
                }
                case PROTECTION_CHANGE -> {
                    protectionRev++;
                    expectedChange = true;
                }
                case TOGGLE_LOOM_VISIBLE -> {
                    loomVisible = !loomVisible;
                    expectedChange = true;
                }
                case OWNER_CHANGE -> {
                    sameOwner = false;
                    expectedChange = true;
                }
            }

            boolean skipped = SteadyStateTracker.shouldSkipRenderAnchorSync(
                sameOwner,
                lastSyncedVisualRev,
                visualRev,
                lastSyncedProtectionRev,
                protectionRev,
                lastSyncedLoomVisible,
                loomVisible);

            assertEquals(!expectedChange, skipped, "Anchor sync skip decision must match state-change truth");
            if (!skipped) {
                lastSyncedVisualRev = visualRev;
                lastSyncedProtectionRev = protectionRev;
                lastSyncedLoomVisible = loomVisible;
                sameOwner = true;
            }
        }
    }

    @Property(tries = 200)
    void triStateChunkLoadedCacheReturnsCachedValueUntilStructureChunkChanged(
        @ForAll("chunkEvents") List<ChunkEvent> events, @ForAll boolean initialLoomLoaded,
        @ForAll boolean initialStructureLoaded) {
        ChunkLoadedCache cache = new ChunkLoadedCache();
        assertEquals(SteadyStateTracker.CHUNK_UNKNOWN, cache.rawLoomState());
        assertEquals(SteadyStateTracker.CHUNK_UNKNOWN, cache.rawStructureState());

        AtomicBoolean worldLoomLoaded = new AtomicBoolean(initialLoomLoaded);
        AtomicBoolean worldStructureLoaded = new AtomicBoolean(initialStructureLoaded);
        AtomicInteger loomProbes = new AtomicInteger();
        AtomicInteger structureProbes = new AtomicInteger();

        Boolean expectedCachedLoom = null;
        Boolean expectedCachedStructure = null;

        for (ChunkEvent event : events) {
            switch (event) {
                case FLIP_WORLD_LOOM_LOADED -> worldLoomLoaded.set(!worldLoomLoaded.get());
                case FLIP_WORLD_STRUCTURE_LOADED -> worldStructureLoaded.set(!worldStructureLoaded.get());
                case STRUCTURE_CHUNK_CHANGED -> {
                    cache.invalidate();
                    expectedCachedLoom = null;
                    expectedCachedStructure = null;
                    assertEquals(SteadyStateTracker.CHUNK_UNKNOWN, cache.rawLoomState());
                    assertEquals(SteadyStateTracker.CHUNK_UNKNOWN, cache.rawStructureState());
                }
                case READ_LOOM -> {
                    int beforeProbes = loomProbes.get();
                    boolean result = cache.resolveLoom(() -> {
                        loomProbes.incrementAndGet();
                        return worldLoomLoaded.get();
                    });
                    if (expectedCachedLoom == null) {
                        expectedCachedLoom = worldLoomLoaded.get();
                        assertEquals(beforeProbes + 1, loomProbes.get(), "Cold loom read must probe exactly once");
                    } else {
                        assertEquals(beforeProbes, loomProbes.get(), "Warm loom read must not re-probe");
                    }
                    assertEquals(expectedCachedLoom, result, "Loom cache must return exact cached state");
                }
                case READ_STRUCTURE -> {
                    int beforeProbes = structureProbes.get();
                    boolean result = cache.resolveStructure(() -> {
                        structureProbes.incrementAndGet();
                        return worldStructureLoaded.get();
                    });
                    if (expectedCachedStructure == null) {
                        expectedCachedStructure = worldStructureLoaded.get();
                        assertEquals(
                            beforeProbes + 1,
                            structureProbes.get(),
                            "Cold structure read must probe exactly once");
                    } else {
                        assertEquals(beforeProbes, structureProbes.get(), "Warm structure read must not re-probe");
                    }
                    assertEquals(expectedCachedStructure, result, "Structure cache must return exact cached state");
                }
            }
        }
    }

    @Property(tries = 200)
    void coalescedProtectionDirtyFlushWritesOnlyWhenDirtyAndEligible(@ForAll("flushEvents") List<FlushEvent> events,
        @ForAll boolean initialCanFlush) {
        ProtectionFlushTracker tracker = new ProtectionFlushTracker();
        assertTrue(tracker.isDirty(), "New tracker must start dirty");

        boolean expectedDirty = true;
        int expectedRevision = tracker.revision();
        boolean canFlush = initialCanFlush;
        AtomicInteger writes = new AtomicInteger();

        for (FlushEvent event : events) {
            switch (event) {
                case MARK_DIRTY -> {
                    tracker.markDirty();
                    expectedDirty = true;
                    expectedRevision++;
                    assertTrue(tracker.isDirty());
                    assertEquals(
                        expectedRevision,
                        tracker.revision(),
                        "Protection revision must increase monotonically");
                }
                case TOGGLE_CAN_FLUSH -> canFlush = !canFlush;
                case TICK_END_FLUSH, SAVE_FLUSH, INVALIDATE_FLUSH -> {
                    int beforeWrites = writes.get();
                    boolean flushed = tracker.flushIfDirty(canFlush, writes::incrementAndGet);
                    if (expectedDirty && canFlush) {
                        assertTrue(flushed, "Dirty eligible state must flush on " + event);
                        assertEquals(beforeWrites + 1, writes.get(), "Coalesced flush must write exactly once");
                        expectedDirty = false;
                    } else {
                        assertFalse(flushed, "Clean or ineligible state must skip flush on " + event);
                        assertEquals(beforeWrites, writes.get(), "Skipped flush must perform zero writes");
                    }
                    assertEquals(expectedDirty, tracker.isDirty());
                }
            }
        }
    }

    @Property(tries = 200)
    void eventDrivenHatchDiscoveryThrottlesSteadyStateTo100Ticks(@ForAll boolean force, @ForAll boolean dirty,
        @ForAll boolean sameOwner, @ForAll @IntRange(min = 0, max = 3) int cachedRev,
        @ForAll @IntRange(min = 0, max = 3) int currentRev, @ForAll @LongRange(min = 0, max = 10_000) long lastTick,
        @ForAll @IntRange(min = -5, max = 150) int delta) {
        assertEquals(100, SteadyStateGates.HATCH_DISCOVERY_INTERVAL_TICKS);
        long nowTick = lastTick + delta;
        boolean shouldRun = SteadyStateGates
            .shouldRunHatchDiscovery(force, dirty, sameOwner, cachedRev, currentRev, lastTick, nowTick);
        boolean expected = force || dirty || !sameOwner || cachedRev != currentRev || delta < 0 || delta >= 100;
        assertEquals(expected, shouldRun);
    }
}
