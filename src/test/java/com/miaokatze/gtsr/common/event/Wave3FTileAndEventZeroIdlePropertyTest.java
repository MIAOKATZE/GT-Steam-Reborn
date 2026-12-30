// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.event;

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
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

import com.miaokatze.gtsr.common.blocks.TileSpacetimeSingularity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterProgress;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionCinematic;

/**
 * Pure-Java property-based tests (zero MC/GT {@code <clinit>} dependency) verifying Wave 3F-C TileEntity and global
 * Forge/FML event handler zero-idle optimizations:
 * <ul>
 * <li>{@link TileSpacetimeSingularity.FastPath}: steady-state calibration sync suppression and 20-tick orphan-owner
 * check throttling.</li>
 * <li>{@link FictionCinematic.FastPath}: empty-site and completed-world hibernation with 20-tick periodic sync
 * gating.</li>
 * <li>{@link EncounterProgress.FastPath}: zero-idle suppression of duplicate empty {@code SceneBossSignal} packets
 * with exact client-cache equivalence across arbitrary active/inactive transitions.</li>
 * </ul>
 */
class Wave3FTileAndEventZeroIdlePropertyTest {

    private static final class CalibrationStep {

        final boolean stateChanged;
        final int preheatTicks;

        CalibrationStep(boolean stateChanged, int preheatTicks) {
            this.stateChanged = stateChanged;
            this.preheatTicks = preheatTicks;
        }
    }

    @Provide
    Arbitrary<List<CalibrationStep>> calibrationSequences() {
        return Combinators.combine(
            Arbitraries.of(false, false, false, true),
            Arbitraries.integers()
                .between(0, 600))
            .as(CalibrationStep::new)
            .list()
            .ofMinSize(1)
            .ofMaxSize(80);
    }

    @Provide
    Arbitrary<List<Boolean>> booleanSequences() {
        return Arbitraries.of(false, true)
            .list()
            .ofMinSize(1)
            .ofMaxSize(100);
    }

    @Property(tries = 200)
    void singularityCalibrationSyncZeroIdleAndTransitionEquivalence(
        @ForAll @LongRange(min = 0, max = 100_000L) long startTick,
        @ForAll("calibrationSequences") List<CalibrationStep> steps) {
        long lastSync = Long.MIN_VALUE;
        int lastSyncedPreheat = Integer.MIN_VALUE;

        for (int i = 0; i < steps.size(); i++) {
            long tick = startTick + i;
            CalibrationStep step = steps.get(i);
            boolean shouldSync = TileSpacetimeSingularity.FastPath
                .shouldSyncCalibration(step.stateChanged, step.preheatTicks, lastSyncedPreheat, tick, lastSync);

            boolean expected = step.stateChanged || lastSync == Long.MIN_VALUE
                || (step.preheatTicks != lastSyncedPreheat
                    && tick - lastSync >= TileSpacetimeSingularity.FastPath.SYNC_INTERVAL_TICKS);
            assertEquals(expected, shouldSync, "Calibration sync decision must match exact transition/preheat rule");

            if (shouldSync) {
                lastSync = tick;
                lastSyncedPreheat = step.preheatTicks;
            }
        }

        // Steady-state invariant: once synced with unchanging preheat and no state change, zero syncs fire.
        int steadyPreheat = lastSyncedPreheat;
        for (int i = 1; i <= 60; i++) {
            long tick = startTick + steps.size() + i;
            assertFalse(
                TileSpacetimeSingularity.FastPath
                    .shouldSyncCalibration(false, steadyPreheat, lastSyncedPreheat, tick, lastSync),
                "Unchanged steady-state calibration must emit zero redundant sync packets");
        }
    }

    @Property(tries = 200)
    void singularityOrphanCheckThrottlingAndFirstTickResponsiveness(
        @ForAll @LongRange(min = 0, max = 100_000L) long startTick, @ForAll boolean hasOwner,
        @ForAll @IntRange(min = 1, max = 100) int numTicks) {
        boolean orphanChecked = false;
        int checks = 0;

        for (int i = 0; i < numTicks; i++) {
            long tick = startTick + i;
            boolean shouldCheck = TileSpacetimeSingularity.FastPath
                .shouldCheckOrphanOwner(hasOwner, orphanChecked, tick);

            if (!hasOwner) {
                assertFalse(shouldCheck, "Ownerless singularity must never probe owner chunk");
            } else {
                boolean expected = !orphanChecked
                    || (tick % TileSpacetimeSingularity.FastPath.ORPHAN_CHECK_INTERVAL_TICKS) == 0L;
                assertEquals(expected, shouldCheck, "Orphan check must run immediately once, then every 20 ticks");
                if (shouldCheck) {
                    orphanChecked = true;
                    checks++;
                }
            }
        }

        if (hasOwner) {
            assertTrue(checks >= 1, "Owned idle singularity must perform immediate first-tick check");
            int maxExpectedChecks = 1 + (numTicks / 20) + 1;
            assertTrue(checks <= maxExpectedChecks, "Throttled orphan checks must stay bounded by O(numTicks / 20)");
        } else {
            assertEquals(0, checks);
        }
    }

    @Property(tries = 200)
    void fictionCinematicZeroIdleAndCompletionTransitionEquivalence(
        @ForAll @LongRange(min = 0, max = 100_000L) long worldTime, @ForAll boolean sitesEmpty,
        @ForAll boolean worldCompleted, @ForAll boolean allSitesComplete, @ForAll boolean hasPlayers,
        @ForAll boolean fighting) {
        boolean runFull = FictionCinematic.FastPath
            .shouldRunFullTick(sitesEmpty, worldCompleted, allSitesComplete, worldTime);
        boolean syncPeriodic = FictionCinematic.FastPath.shouldSyncPeriodic(hasPlayers, fighting, worldTime);

        if (sitesEmpty) {
            assertFalse(runFull, "Empty FictionTimeline must never run full per-site tick");
        } else if (!worldCompleted) {
            assertTrue(runFull, "Active uncompleted cinematic must run every tick");
        } else if (!allSitesComplete) {
            assertTrue(runFull, "Legacy incomplete site after worldCompleted must reconcile immediately");
        } else {
            assertEquals(
                (worldTime % FictionCinematic.FastPath.SYNC_INTERVAL_TICKS) == 0L,
                runFull,
                "Completed cinematic with all sites complete must hibernate to 20-tick periodic checks");
        }

        assertEquals(
            hasPlayers && fighting && (worldTime % FictionCinematic.FastPath.SYNC_INTERVAL_TICKS) == 0L,
            syncPeriodic,
            "Only a live finale with players present needs a purple-sky lease");
    }

    @Property(tries = 200)
    void encounterProgressScenePacketZeroIdleTransitionEquivalence(
        @ForAll("booleanSequences") List<Boolean> activeSequence) {
        boolean serverTrackedActive = false;
        boolean optimizedClientActive = false;
        boolean legacyClientActive = false;
        int idleSkips = 0;

        for (boolean activeNow : activeSequence) {
            // Legacy always sends a packet (active or empty) and updates client cache.
            legacyClientActive = activeNow;

            // Optimized only sends on active ticks or active -> inactive transition.
            boolean send = EncounterProgress.FastPath.shouldSendScenePacket(activeNow, serverTrackedActive);
            if (send) {
                optimizedClientActive = activeNow;
                serverTrackedActive = activeNow;
            } else {
                assertFalse(activeNow, "Active encounter must never be suppressed");
                assertFalse(serverTrackedActive, "Active -> inactive clear packet must never be suppressed");
                idleSkips++;
            }

            assertEquals(
                legacyClientActive,
                optimizedClientActive,
                "Client SceneBossCache state must remain 100% identical to legacy every-tick broadcast");
        }

        // Verify consecutive idle ticks emit zero packets.
        for (int i = 0; i < 10; i++) {
            boolean send = EncounterProgress.FastPath.shouldSendScenePacket(false, serverTrackedActive);
            if (serverTrackedActive) {
                assertTrue(send, "First idle tick after active must send exactly one clear packet");
                serverTrackedActive = false;
                optimizedClientActive = false;
            } else {
                assertFalse(send, "Subsequent idle ticks must emit zero packets");
                idleSkips++;
            }
        }
        assertFalse(optimizedClientActive);
        assertTrue(idleSkips >= 9, "Steady-state idle sequence must skip redundant empty packets");
    }
}
