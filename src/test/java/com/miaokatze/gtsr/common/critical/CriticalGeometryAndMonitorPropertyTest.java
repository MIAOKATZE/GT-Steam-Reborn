// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.DoubleRange;
import net.jqwik.api.constraints.IntRange;
import net.minecraftforge.common.util.ForgeDirection;

/**
 * Pure-Java property-based suites for {@link CriticalStructureAlignment} and {@link CriticalStructureMonitor}.
 * Verifies C4 rotation bijection, radius preservation, mirror involution, direction normalization,
 * UNLOADED neutrality, repair monotonicity, re-entrant revision fencing, and post-round quiescence.
 */
class CriticalGeometryAndMonitorPropertyTest {

    @org.junit.jupiter.api.Test
    void portHighlightsFollowSampledObstructionsWithoutChangingPaidDamage() {
        CriticalStructureMonitor monitor = new CriticalStructureMonitor();
        monitor.primeConstruction(6);
        monitor.cellChanged(1);
        monitor.cellChanged(4);
        assertFalse(monitor.tick(6, index -> false));
        assertEquals(
            1,
            monitor.damagedPorts(3, 3)
                .cardinality());
        assertTrue(
            monitor.damagedPorts(3, 3)
                .get(1));
        assertTrue(
            monitor.damagedPorts(4, 3)
                .isEmpty());
        monitor.cellChanged(4);
        assertFalse(monitor.tick(6, index -> true));
        assertTrue(
            monitor.damagedPorts(3, 3)
                .isEmpty());
        assertTrue(monitor.hasKnownDamage());
    }

    @Property(tries = 20)
    void readyPortDuringLoomRetryIsNotDamage(@ForAll @IntRange(min = 1, max = 19) int delay) {
        CriticalStructureMonitor monitor = new CriticalStructureMonitor();
        monitor.primeConstruction(124961);
        monitor.cellChanged(94);
        monitor.observeLoom(false, true);
        for (int tick = 0; tick < delay; tick++) {
            assertFalse(monitor.tick(124961, index -> true));
            assertFalse(monitor.hasKnownDamage());
        }
        monitor.observeLoom(true, false);
        assertTrue(monitor.tick(124961, index -> false));
        assertEquals(0, monitor.getLastChecks());
        assertEquals(0, monitor.getCompletedRounds());
    }

    @org.junit.jupiter.api.Test
    void replacingLoomHatchRechecksOnlyThatCellAndKeepsLedgerDamage() {
        CriticalStructureMonitor monitor = new CriticalStructureMonitor();
        monitor.primeConstruction(124961);
        monitor.cellChanged(17);
        monitor.observeLoom(false, false);
        assertTrue(monitor.hasKnownDamage());
        assertFalse(monitor.tick(124961, index -> index != 17));
        monitor.observeLoom(false, true);
        assertTrue(monitor.hasKnownDamage());
        monitor.cellChanged(17);
        monitor.observeLoom(true, false);
        assertTrue(monitor.tick(124961, index -> index == 17));
        assertEquals(1, monitor.getLastChecks());
        assertEquals(0, monitor.getCompletedRounds());
        monitor.lostPlacement(1037);
        monitor.observeLoom(false, true);
        monitor.observeLoom(true, false);
        assertFalse(monitor.tick(124961, index -> index != 1037));
        assertTrue(monitor.hasKnownDamage());
    }

    @org.junit.jupiter.api.Test
    void replacingLoomHatchBehindCursorDoesNotPoisonRemainingSweep() {
        CriticalStructureMonitor monitor = new CriticalStructureMonitor();
        monitor.restoreValidation(12);
        monitor.observeLoom(false, false);
        assertFalse(monitor.tickSamples(12, 1, 4, index -> {
            if (index == 0) return CriticalStructureMonitor.Sample.BROKEN;
            return CriticalStructureMonitor.Sample.MATCH;
        }));
        monitor.cellChanged(0);
        monitor.observeLoom(true, false);
        assertTrue(monitor.hasKnownDamage());
        assertTrue(monitor.tick(12, index -> true));
        assertEquals(9, monitor.getLastChecks());
        assertEquals(1, monitor.getCompletedRounds());
        assertFalse(monitor.hasKnownDamage());
    }

    @Property(tries = 120)
    void indexedRepairRetainsOtherFailuresAndUnknowns(@ForAll @IntRange(min = 4, max = 1024) int n) {
        CriticalStructureMonitor monitor = new CriticalStructureMonitor();
        monitor.primeConstruction(n);
        for (int i = 0; i < 50; i++) monitor.cellChanged(n - 1);
        monitor.cellChanged(0);
        assertFalse(
            monitor.tickSamples(
                n,
                x -> x == 0 ? CriticalStructureMonitor.Sample.BROKEN : CriticalStructureMonitor.Sample.UNLOADED));
        assertEquals(2, monitor.getLastChecks());
        assertTrue(monitor.hasKnownDamage());
        monitor.cellChanged(n - 1);
        assertFalse(monitor.tick(n, x -> true));
        assertTrue(monitor.hasKnownDamage());
        monitor.cellChanged(0);
        assertTrue(monitor.tick(n, x -> true));
        assertEquals(1, monitor.getLastChecks());
        assertEquals(0, monitor.getCompletedRounds());
        assertTrue(monitor.tick(n, x -> false));
        assertEquals(0, monitor.getLastChecks());
    }

    @org.junit.jupiter.api.Test
    void lostPlacementIsImmediateAndRetainsOtherEvidence() {
        CriticalStructureMonitor monitor = new CriticalStructureMonitor();
        monitor.primeConstruction(124961);
        monitor.lostPlacement(101234);
        assertTrue(monitor.hasKnownDamage());
        assertFalse(monitor.tick(124961, i -> i != 101234));
        assertEquals(1, monitor.getLastChecks());
        monitor.cellChanged(6);
        assertFalse(monitor.tick(124961, i -> true));
        assertTrue(monitor.hasKnownDamage());
        monitor.cellChanged(101234);
        assertTrue(monitor.tick(124961, i -> true));
        assertEquals(0, monitor.getCompletedRounds());
    }

    @org.junit.jupiter.api.Test
    void busyFrontPortCannotStarveTailOrPublishAStaleSample() {
        CriticalStructureMonitor monitor = new CriticalStructureMonitor();
        int n = 124961;
        monitor.restoreValidation(n);
        int[] visits = new int[n];
        for (int i = 0; i < 5000 && monitor.getCompletedRounds() == 0; i++) {
            if (i % 5 == 0) monitor.cellChanged(0);
            monitor.tick(n, x -> {
                visits[x]++;
                return true;
            });
        }
        assertEquals(1, monitor.getCompletedRounds());
        assertEquals(1, visits[n - 1]);
        assertTrue(visits[0] >= 2);
        monitor.cellChanged(9);
        assertFalse(monitor.tick(n, x -> {
            monitor.cellChanged(x);
            return true;
        }));
        assertFalse(monitor.tick(n, x -> x != 9));
        assertTrue(monitor.hasKnownDamage());
    }

    @Provide
    Arbitrary<ForgeDirection> allDirectionsIncludingNull() {
        return Arbitraries.of(
            ForgeDirection.NORTH,
            ForgeDirection.EAST,
            ForgeDirection.SOUTH,
            ForgeDirection.WEST,
            ForgeDirection.UP,
            ForgeDirection.DOWN,
            ForgeDirection.UNKNOWN,
            null);
    }

    @Provide
    Arbitrary<ForgeDirection> nonHorizontalDirections() {
        return Arbitraries.of(ForgeDirection.UP, ForgeDirection.DOWN, ForgeDirection.UNKNOWN, null);
    }

    @Provide
    Arbitrary<ForgeDirection> horizontalDirections() {
        return Arbitraries.of(ForgeDirection.NORTH, ForgeDirection.EAST, ForgeDirection.SOUTH, ForgeDirection.WEST);
    }

    @Provide
    Arbitrary<List<CriticalStructureMonitor.Sample>> matchOrUnloadedSamples() {
        return Arbitraries.of(CriticalStructureMonitor.Sample.MATCH, CriticalStructureMonitor.Sample.UNLOADED)
            .list()
            .ofMinSize(1)
            .ofMaxSize(96);
    }

    @Provide
    Arbitrary<List<CriticalStructureMonitor.Sample>> anySamples() {
        return Arbitraries.of(CriticalStructureMonitor.Sample.values())
            .list()
            .ofMinSize(1)
            .ofMaxSize(96);
    }

    // ==================== CriticalStructureAlignment Properties ====================

    @Property(tries = 200)
    void c4RotationIsBijectiveAndHasOrderFour(@ForAll @IntRange(min = -10_000, max = 10_000) int x,
        @ForAll @IntRange(min = -10_000, max = 10_000) int z,
        @ForAll("allDirectionsIncludingNull") ForgeDirection frame) {
        int rx = CriticalStructureAlignment.rotateX(x, z, frame);
        int rz = CriticalStructureAlignment.rotateZ(x, z, frame);

        assertEquals(
            (double) x,
            CriticalStructureAlignment.unrotateX(rx, rz, frame),
            0.0,
            "unrotateX(rotate(x, z, f), f) must equal x");
        assertEquals(
            (double) z,
            CriticalStructureAlignment.unrotateZ(rx, rz, frame),
            0.0,
            "unrotateZ(rotate(x, z, f), f) must equal z");

        double ux = CriticalStructureAlignment.unrotateX(x, z, frame);
        double uz = CriticalStructureAlignment.unrotateZ(x, z, frame);
        assertEquals(
            (double) x,
            CriticalStructureAlignment.rotateX(ux, uz, frame),
            0.0,
            "rotateX(unrotate(x, z, f), f) must equal x");
        assertEquals(
            (double) z,
            CriticalStructureAlignment.rotateZ(ux, uz, frame),
            0.0,
            "rotateZ(unrotate(x, z, f), f) must equal z");

        // C4 generator (EAST): 4 applications restore (x, z); 2 == SOUTH; 3 == WEST.
        int cx = x, cz = z;
        for (int step = 1; step <= 4; step++) {
            int nx = CriticalStructureAlignment.rotateX(cx, cz, ForgeDirection.EAST);
            int nz = CriticalStructureAlignment.rotateZ(cx, cz, ForgeDirection.EAST);
            cx = nx;
            cz = nz;
            if (step == 2) {
                assertEquals(CriticalStructureAlignment.rotateX(x, z, ForgeDirection.SOUTH), cx);
                assertEquals(CriticalStructureAlignment.rotateZ(x, z, ForgeDirection.SOUTH), cz);
            } else if (step == 3) {
                assertEquals(CriticalStructureAlignment.rotateX(x, z, ForgeDirection.WEST), cx);
                assertEquals(CriticalStructureAlignment.rotateZ(x, z, ForgeDirection.WEST), cz);
            }
        }
        assertEquals(x, cx, "4 quarter-turns must restore x");
        assertEquals(z, cz, "4 quarter-turns must restore z");
    }

    @Property(tries = 200)
    void rotationAndUnrotationPreserveSquaredRadius(@ForAll @IntRange(min = -100_000, max = 100_000) int x,
        @ForAll @IntRange(min = -100_000, max = 100_000) int z,
        @ForAll @DoubleRange(min = -10_000.0, max = 10_000.0) double dx,
        @ForAll @DoubleRange(min = -10_000.0, max = 10_000.0) double dz,
        @ForAll("allDirectionsIncludingNull") ForgeDirection frame) {
        long origIntR2 = (long) x * x + (long) z * z;
        long rx = CriticalStructureAlignment.rotateX(x, z, frame);
        long rz = CriticalStructureAlignment.rotateZ(x, z, frame);
        assertEquals(origIntR2, rx * rx + rz * rz, "Integer rotate must preserve x^2 + z^2");

        double origDoubleR2 = dx * dx + dz * dz;
        double drx = CriticalStructureAlignment.rotateX(dx, dz, frame);
        double drz = CriticalStructureAlignment.rotateZ(dx, dz, frame);
        double dux = CriticalStructureAlignment.unrotateX(dx, dz, frame);
        double duz = CriticalStructureAlignment.unrotateZ(dx, dz, frame);
        assertEquals(origDoubleR2, drx * drx + drz * drz, 1e-6, "Double rotate must preserve x^2 + z^2");
        assertEquals(origDoubleR2, dux * dux + duz * duz, 1e-6, "Double unrotate must preserve x^2 + z^2");
    }

    @Property(tries = 200)
    void controllerMirrorIsInvolutionAndConsistentWithFacing(@ForAll @IntRange(min = 0, max = 256) int coord,
        @ForAll boolean selector, @ForAll("horizontalDirections") ForgeDirection frame) {
        assertEquals(
            coord,
            CriticalStructureAlignment.shapeA(CriticalStructureAlignment.shapeA(coord, selector), selector),
            "shapeA must be an involution");
        assertEquals(
            coord,
            CriticalStructureAlignment.shapeC(CriticalStructureAlignment.shapeC(coord, selector), selector),
            "shapeC must be an involution");
        assertEquals(
            CriticalStructureAlignment.V2_MAX,
            CriticalStructureAlignment.shapeA(coord, true) + CriticalStructureAlignment.shapeA(coord, false),
            "shapeA(true) + shapeA(false) must equal V2_MAX");
        assertEquals(
            CriticalStructureAlignment.V2_MAX,
            CriticalStructureAlignment.shapeC(coord, true) + CriticalStructureAlignment.shapeC(coord, false),
            "shapeC(true) + shapeC(false) must equal V2_MAX");

        assertEquals(
            CriticalStructureAlignment.shapeA(CriticalLayoutDefinition.V2_CONTROLLER_X, selector),
            CriticalStructureAlignment.controllerA(selector));
        assertEquals(
            CriticalStructureAlignment
                .shapeC(selector ? CriticalLayoutDefinition.V2_LOOM_Z : CriticalLayoutDefinition.V2_MAIN_Z, selector),
            CriticalStructureAlignment.controllerC(selector));

        ForgeDirection expectedFacing = selector ? frame : frame.getOpposite();
        assertEquals(
            expectedFacing,
            CriticalStructureAlignment.facing(frame, selector)
                .getDirection());
    }

    @Property(tries = 200)
    void nonHorizontalDirectionsNormalizeToNorth(@ForAll("nonHorizontalDirections") ForgeDirection nonHorizontal,
        @ForAll("horizontalDirections") ForgeDirection horizontal, @ForAll @IntRange(min = -5000, max = 5000) int x,
        @ForAll @IntRange(min = -5000, max = 5000) int z, @ForAll boolean selector) {
        assertEquals(ForgeDirection.NORTH, CriticalStructureAlignment.horizontal(nonHorizontal));
        assertEquals(horizontal, CriticalStructureAlignment.horizontal(horizontal));
        assertEquals(x, CriticalStructureAlignment.rotateX(x, z, nonHorizontal));
        assertEquals(z, CriticalStructureAlignment.rotateZ(x, z, nonHorizontal));
        assertEquals((double) x, CriticalStructureAlignment.unrotateX(x, z, nonHorizontal), 0.0);
        assertEquals((double) z, CriticalStructureAlignment.unrotateZ(x, z, nonHorizontal), 0.0);
        assertEquals(0.0, CriticalStructureAlignment.yawDegrees(nonHorizontal), 0.0);
        assertEquals(
            CriticalStructureAlignment.facing(ForgeDirection.NORTH, selector),
            CriticalStructureAlignment.facing(nonHorizontal, selector));
    }

    // ==================== CriticalStructureMonitor Properties ====================

    @Property(tries = 200)
    void unloadedSamplesNeverInventDamageAndNeverMaskLaterBroken(
        @ForAll("matchOrUnloadedSamples") List<CriticalStructureMonitor.Sample> cleanSamples,
        @ForAll @IntRange(min = 1, max = 16) int budget, @ForAll boolean pauseMidway) {
        int total = cleanSamples.size();
        CriticalStructureMonitor monitor = new CriticalStructureMonitor();

        boolean sawUnloaded = false;
        for (CriticalStructureMonitor.Sample s : cleanSamples) {
            if (s == CriticalStructureMonitor.Sample.UNLOADED) {
                sawUnloaded = true;
                break;
            }
        }

        int guard = 0;
        while (monitor.getCompletedRounds() == 0 && guard++ < total + 8) {
            if (pauseMidway && guard == 2) {
                monitor.pauseUnloaded();
                assertFalse(monitor.hasKnownDamage(), "pauseUnloaded must not invent damage");
                assertEquals(CriticalStructureMonitor.Status.UNLOADED, monitor.getStatus());
            }
            monitor.tickSamples(total, 1, budget, cleanSamples::get);
            assertFalse(monitor.hasKnownDamage(), "UNLOADED/MATCH stream must never flip hasKnownDamage to true");
            assertTrue(
                monitor.getStatus() != CriticalStructureMonitor.Status.BROKEN,
                "UNLOADED/MATCH stream must never enter BROKEN status");
        }
        assertEquals(1L, monitor.getCompletedRounds());
        if (sawUnloaded) {
            assertEquals(CriticalStructureMonitor.Status.UNLOADED, monitor.getStatus());
        } else {
            assertEquals(CriticalStructureMonitor.Status.VALID, monitor.getStatus());
        }

        // Now place UNLOADED before BROKEN in a fresh round: UNLOADED must never mask the later BROKEN.
        int mixedTotal = Math.max(2, total);
        int unloadedIdx = Math.min(mixedTotal - 2, total / 3);
        int brokenIdx = Math.max(unloadedIdx + 1, mixedTotal - 1);
        CriticalStructureMonitor maskedCheck = new CriticalStructureMonitor();
        int stepGuard = 0;
        boolean lastValid = false;
        while (maskedCheck.getCompletedRounds() == 0 && stepGuard++ < mixedTotal + 8) {
            lastValid = maskedCheck.tickSamples(mixedTotal, 1, budget, idx -> {
                if (idx == unloadedIdx) return CriticalStructureMonitor.Sample.UNLOADED;
                if (idx == brokenIdx) return CriticalStructureMonitor.Sample.BROKEN;
                return CriticalStructureMonitor.Sample.MATCH;
            });
        }
        assertFalse(lastValid, "Round containing BROKEN after UNLOADED must not validate");
        assertTrue(maskedCheck.hasKnownDamage(), "Early UNLOADED must never mask later BROKEN");
        assertEquals(CriticalStructureMonitor.Status.BROKEN, maskedCheck.getStatus());
    }

    @Property(tries = 200)
    void repairMonotonicityRequiresFullCleanRoundAfterDamage(@ForAll @IntRange(min = 2, max = 64) int total,
        @ForAll @IntRange(min = 0, max = 63) int rawBrokenIdx, @ForAll @IntRange(min = 1, max = 10) int budget) {
        int brokenIdx = rawBrokenIdx % total;
        CriticalStructureMonitor monitor = new CriticalStructureMonitor();

        // First round observes BROKEN at brokenIdx; even if every remaining cell matches, validity stays false.
        boolean[] repairedMidRound = { false };
        int guard = 0;
        while (monitor.getCompletedRounds() == 0 && guard++ < total + 8) {
            boolean valid = monitor.tickSamples(total, 1, budget, idx -> {
                if (idx == brokenIdx && !repairedMidRound[0]) {
                    return CriticalStructureMonitor.Sample.BROKEN;
                }
                return CriticalStructureMonitor.Sample.MATCH;
            });
            assertFalse(valid, "Broken round must never become valid midway through repairs");
            if (monitor.hasKnownDamage()) {
                repairedMidRound[0] = true;
            }
        }
        assertTrue(monitor.hasKnownDamage(), "Completed broken round must retain hasKnownDamage=true");
        assertEquals(CriticalStructureMonitor.Status.BROKEN, monitor.getStatus());

        // Start a fresh sweep after repair: must remain invalid until the exact final cell finishes.
        monitor.dependencyChanged();
        assertTrue(monitor.hasKnownDamage(), "dependencyChanged must preserve known damage until full clean round");
        assertEquals(CriticalStructureMonitor.Status.BROKEN, monitor.getStatus());

        long roundsBeforeRepair = monitor.getCompletedRounds();
        int checkedTotal = 0;
        int repairGuard = 0;
        boolean becameValid = false;
        while (monitor.getCompletedRounds() == roundsBeforeRepair && repairGuard++ < total + 8) {
            boolean valid = monitor.tickSamples(total, 1, budget, idx -> CriticalStructureMonitor.Sample.MATCH);
            checkedTotal += monitor.getLastChecks();
            if (monitor.getCompletedRounds() == roundsBeforeRepair) {
                assertFalse(valid, "Repair sweep must not report valid before full round completes");
                assertTrue(monitor.hasKnownDamage(), "Known damage must persist until clean round completes");
            } else {
                becameValid = valid;
            }
        }
        assertEquals(total, checkedTotal, "Clean repair round must sample all cells");
        assertTrue(becameValid, "Completed clean round must restore validity");
        assertFalse(monitor.hasKnownDamage(), "Completed clean round must clear hasKnownDamage");
        assertEquals(CriticalStructureMonitor.Status.VALID, monitor.getStatus());
    }

    @Property(tries = 200)
    void reentrantDependencyChangedOrPauseUnloadedFencesObsoleteRound(@ForAll @IntRange(min = 2, max = 64) int total,
        @ForAll @IntRange(min = 0, max = 63) int rawTriggerIdx, @ForAll boolean usePauseUnloaded,
        @ForAll boolean preDamaged) {
        int triggerIdx = rawTriggerIdx % total;
        CriticalStructureMonitor monitor = new CriticalStructureMonitor();
        monitor.restoreValidation(total);
        if (preDamaged) {
            monitor.invalidate();
        }
        long roundsBefore = monitor.getCompletedRounds();

        boolean[] fired = { false };
        boolean valid = true;
        int guard = 0;
        while (!fired[0] && guard++ < total) {
            valid = monitor.tickSamples(total, 1, total, idx -> {
                if (!fired[0] && idx == triggerIdx) {
                    fired[0] = true;
                    if (usePauseUnloaded) {
                        monitor.pauseUnloaded();
                    } else {
                        monitor.dependencyChanged();
                    }
                }
                return CriticalStructureMonitor.Sample.MATCH;
            });
        }

        assertTrue(fired[0], "Re-entrant callback must have fired");
        assertFalse(valid, "Revision-fenced tick must immediately abort and return false");
        assertEquals(roundsBefore, monitor.getCompletedRounds(), "Obsolete round must never be published");
        assertTrue(monitor.isFastSweep(), "Revision-fenced monitor must remain in fast-sweep state");
        if (preDamaged) {
            assertTrue(monitor.hasKnownDamage());
            assertEquals(CriticalStructureMonitor.Status.BROKEN, monitor.getStatus());
        } else {
            assertFalse(monitor.hasKnownDamage(), "Re-entrant event must never invent damage");
            assertEquals(
                usePauseUnloaded ? CriticalStructureMonitor.Status.UNLOADED : CriticalStructureMonitor.Status.PENDING,
                monitor.getStatus());
        }
    }

    @Property(tries = 200)
    void postRoundQuiescencePerformsZeroChecksUntilInvalidated(
        @ForAll("anySamples") List<CriticalStructureMonitor.Sample> samples,
        @ForAll @IntRange(min = 1, max = 16) int budget, @ForAll @IntRange(min = 1, max = 8) int idleTicks) {
        int total = samples.size();
        CriticalStructureMonitor monitor = new CriticalStructureMonitor();

        boolean finalValid = false;
        int guard = 0;
        while (monitor.getCompletedRounds() == 0 && guard++ < total + 8) {
            finalValid = monitor.tickSamples(total, 1, budget, samples::get);
        }
        assertEquals(1L, monitor.getCompletedRounds());
        assertFalse(monitor.isFastSweep(), "Monitor must exit fast-sweep once a round completes");

        CriticalStructureMonitor.Status settledStatus = monitor.getStatus();
        boolean settledDamage = monitor.hasKnownDamage();
        AtomicInteger callbackInvocations = new AtomicInteger(0);

        for (int t = 0; t < idleTicks; t++) {
            boolean repeatedValid = monitor.tickSamples(total, 1, budget, idx -> {
                callbackInvocations.incrementAndGet();
                return CriticalStructureMonitor.Sample.BROKEN;
            });
            assertEquals(0, monitor.getLastChecks(), "Post-round quiescent tick must perform zero checks");
            assertEquals(0, callbackInvocations.get(), "Post-round quiescent tick must not invoke sampler");
            assertEquals(finalValid, repeatedValid, "Cached validity verdict must remain stable");
            assertEquals(1L, monitor.getCompletedRounds(), "Completed rounds must not advance while quiescent");
            assertEquals(settledStatus, monitor.getStatus());
            assertEquals(settledDamage, monitor.hasKnownDamage());
        }
    }
}
