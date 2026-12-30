// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

/**
 * Pure-Java jqwik property tests for Step 1 (v2.2.36) diagnostic priority ordering,
 * energy-tier/billing invariants, and {@link IdleReason} idempotence.
 * Zero MC/GT {@code <clinit>} dependency.
 */
class CenterStep1DiagnosticsPropertyTest {

    @Property(tries = 200)
    void idleReasonResolveFollowsDeterministicTotalOrderPriority(@ForAll boolean running, @ForAll boolean allowedToWork,
        @ForAll boolean structureFormed, @ForAll boolean maintenanceRequired, @ForAll boolean hasRequiredPorts,
        @ForAll boolean hasModules, @ForAll @IntRange(min = -2, max = 6) int configuredGraphCount,
        @ForAll @IntRange(min = -2, max = 6) int enabledGraphCount, @ForAll boolean outputFull,
        @ForAll boolean hasAnyInput, @ForAll boolean queueWaiting, @ForAll boolean insufficientEnergyHatchTier,
        @ForAll boolean insufficientEnergy, @ForAll boolean insufficientSteam, @ForAll boolean missingModuleForStep,
        @ForAll boolean chainTargetBlocked, @ForAll boolean missingFluid, @ForAll boolean noMatchingGraph) {

        IdleReason.Snapshot snapshot = new IdleReason.Snapshot(
            running,
            allowedToWork,
            structureFormed,
            maintenanceRequired,
            hasRequiredPorts,
            hasModules,
            configuredGraphCount,
            enabledGraphCount,
            outputFull,
            hasAnyInput,
            queueWaiting,
            insufficientEnergyHatchTier,
            insufficientEnergy,
            insufficientSteam,
            missingModuleForStep,
            chainTargetBlocked,
            missingFluid,
            noMatchingGraph);

        IdleReason expected = referenceResolve(snapshot);
        IdleReason actual = IdleReason.resolve(snapshot);

        assertNotNull(actual);
        assertSame(expected, actual);
        assertSame(IdleReason.INCOMPLETE_STRUCTURE, IdleReason.resolve(null));
    }

    @Property(tries = 200)
    void higherPriorityStateAlwaysDominatesLowerPriorityBlockers(@ForAll @IntRange(min = 0, max = 18) int activeRank,
        @ForAll int lowerNoiseMask) {

        // Construct a snapshot where all ranks strictly above activeRank are healthy,
        // activeRank itself is triggered, and all lower ranks receive arbitrary noise bits.
        boolean running = (activeRank == 0);
        boolean allowedToWork = (activeRank < 1) ? bit(lowerNoiseMask, 0) : (activeRank != 1);
        boolean structureFormed = (activeRank < 2) ? bit(lowerNoiseMask, 1) : (activeRank != 2);
        boolean maintenanceRequired = (activeRank < 3) ? bit(lowerNoiseMask, 2) : (activeRank == 3);
        boolean hasRequiredPorts = (activeRank < 4) ? bit(lowerNoiseMask, 3) : (activeRank != 4);
        boolean hasModules = (activeRank < 5) ? bit(lowerNoiseMask, 4) : (activeRank != 5);
        int configuredGraphCount = (activeRank < 6) ? (bit(lowerNoiseMask, 5) ? 0 : 2) : (activeRank == 6 ? 0 : 2);
        int enabledGraphCount = (activeRank < 7) ? (bit(lowerNoiseMask, 6) ? 0 : 1) : (activeRank == 7 ? 0 : 1);
        boolean outputFull = (activeRank < 8) ? bit(lowerNoiseMask, 7) : (activeRank == 8);
        boolean hasAnyInput = (activeRank < 9) ? bit(lowerNoiseMask, 8) : (activeRank != 9);
        boolean queueWaiting = (activeRank < 10) ? bit(lowerNoiseMask, 9) : (activeRank == 10);
        boolean insufficientEnergyHatchTier = (activeRank < 11) ? bit(lowerNoiseMask, 10) : (activeRank == 11);
        boolean insufficientEnergy = (activeRank < 12) ? bit(lowerNoiseMask, 11) : (activeRank == 12);
        boolean insufficientSteam = (activeRank < 13) ? bit(lowerNoiseMask, 12) : (activeRank == 13);
        boolean missingModuleForStep = (activeRank < 14) ? bit(lowerNoiseMask, 13) : (activeRank == 14);
        boolean chainTargetBlocked = (activeRank < 15) ? bit(lowerNoiseMask, 14) : (activeRank == 15);
        boolean missingFluid = (activeRank < 16) ? bit(lowerNoiseMask, 15) : (activeRank == 16);
        boolean noMatchingGraph = (activeRank < 17) ? bit(lowerNoiseMask, 16) : (activeRank == 17);

        IdleReason.Snapshot snapshot = new IdleReason.Snapshot(
            running,
            allowedToWork,
            structureFormed,
            maintenanceRequired,
            hasRequiredPorts,
            hasModules,
            configuredGraphCount,
            enabledGraphCount,
            outputFull,
            hasAnyInput,
            queueWaiting,
            insufficientEnergyHatchTier,
            insufficientEnergy,
            insufficientSteam,
            missingModuleForStep,
            chainTargetBlocked,
            missingFluid,
            noMatchingGraph);

        IdleReason[] priorityOrder = { IdleReason.RUNNING, IdleReason.DISABLED, IdleReason.INCOMPLETE_STRUCTURE,
            IdleReason.MAINTENANCE_REQUIRED, IdleReason.NO_REQUIRED_PORTS, IdleReason.NO_MODULES, IdleReason.NO_GRAPHS,
            IdleReason.ALL_GRAPHS_DISABLED, IdleReason.OUTPUT_FULL, IdleReason.NO_INPUTS, IdleReason.QUEUE_WAITING,
            IdleReason.INSUFFICIENT_ENERGY_HATCH_TIER, IdleReason.INSUFFICIENT_ENERGY, IdleReason.INSUFFICIENT_STEAM,
            IdleReason.MISSING_MODULE_FOR_STEP, IdleReason.CHAIN_TARGET_BLOCKED, IdleReason.MISSING_FLUID,
            IdleReason.NO_MATCHING_GRAPH, IdleReason.NO_VALID_RECIPE };

        assertEquals(IdleReason.STATE_COUNT, priorityOrder.length);
        assertSame(
            priorityOrder[activeRank],
            IdleReason.resolve(snapshot),
            "Rank " + activeRank + " must dominate all lower-priority flags");
    }

    @Property(tries = 200)
    void energyTierGateAndRecipeEnergyBillingAreMutuallyConsistent(@ForAll CenterProcess process,
        @ForAll @IntRange(min = 0, max = 512) int moduleStandbyEu,
        @ForAll @LongRange(min = -2_097_152, max = 2_097_152) long recipeEut,
        @ForAll @LongRange(min = 0, max = 2_097_152) long maxHatchEut) {

        long absEut = Math.abs(recipeEut);
        boolean permitted = CenterPhase2Logic.isRecipePermittedByEnergyTier(process, recipeEut, maxHatchEut);
        long requiredHatchEut = CenterPhase2Logic.requiredEnergyHatchTierEut(process, recipeEut);
        boolean billedZeroStandby = CenterPhase2Logic.shouldBillRecipeEnergy(process, 0, recipeEut);
        boolean billedActualStandby = CenterPhase2Logic.shouldBillRecipeEnergy(process, moduleStandbyEu, recipeEut);
        long effectiveVoltage = CenterPhase2Logic.effectiveRecipeVoltage(process, maxHatchEut);

        if (process.isLvEnergyExempt() && absEut <= CenterPhase2Logic.LV_EXEMPT_MAX_EUT) {
            assertTrue(permitted, "LV-exempt process at <= 32 EU/t must never be blocked");
            assertEquals(0L, requiredHatchEut, "LV-exempt process at <= 32 EU/t requires 0 hatch EU/t");
            assertFalse(billedZeroStandby, "LV-exempt process with 0 standby at <= 32 EU/t must not bill EU");
            assertEquals(moduleStandbyEu > 0, billedActualStandby);
        } else if (absEut > CenterPhase2Logic.LV_EXEMPT_MAX_EUT) {
            assertTrue(billedZeroStandby, "Any recipe with |mEUt| > 32 must always bill EU");
            assertTrue(billedActualStandby, "Any recipe with |mEUt| > 32 must always bill EU");
            assertEquals(
                maxHatchEut >= absEut,
                permitted,
                "Recipes > 32 EU/t must be gated by maxEnergyHatchEuPerTick");
            assertEquals(absEut, requiredHatchEut);
        } else {
            // Non-exempt process with |mEUt| <= 32
            assertTrue(billedZeroStandby, "Non-LV-exempt process must always bill EU");
            assertTrue(billedActualStandby, "Non-LV-exempt process must always bill EU");
            assertEquals(maxHatchEut >= absEut, permitted);
            assertEquals(absEut, requiredHatchEut);
        }

        if (process.isLvEnergyExempt()) {
            assertEquals(Math.max(CenterPhase2Logic.LV_EXEMPT_MAX_EUT, maxHatchEut), effectiveVoltage);
        } else {
            assertEquals(maxHatchEut, effectiveVoltage);
        }

        // Consistency between gate and requiredEnergyHatchTierEut:
        assertEquals(maxHatchEut >= requiredHatchEut, permitted);
    }

    @Property(tries = 200)
    void steamDurationFormulaIsExactAndMonotonicallyNonIncreasing(
        @ForAll @IntRange(min = -5, max = 50_000) int baseTicks, @ForAll @IntRange(min = 1, max = 30) int speedTenths) {

        int actual = CenterPhase2Logic.steamDuration(baseTicks, speedTenths);
        int clampedBase = Math.max(1, baseTicks);
        assertTrue(actual >= 1, "Steam duration must always be >= 1 tick");

        if (speedTenths <= 10) {
            assertEquals(clampedBase, actual);
        } else {
            long expected = (10L * clampedBase + speedTenths - 1L) / speedTenths;
            assertEquals((int) expected, actual);
        }

        int faster = CenterPhase2Logic.steamDuration(baseTicks, speedTenths + 1);
        assertTrue(faster <= actual, "Increasing speedTenths must never increase duration");
    }

    @Property(tries = 200)
    void idleReasonResolveIsIdempotentNonNullAndRoundTripsByName(@ForAll boolean running, @ForAll boolean allowedToWork,
        @ForAll boolean structureFormed, @ForAll boolean maintenanceRequired, @ForAll boolean hasRequiredPorts,
        @ForAll boolean hasModules, @ForAll @IntRange(min = 0, max = 4) int configuredGraphCount,
        @ForAll @IntRange(min = 0, max = 4) int enabledGraphCount, @ForAll boolean outputFull,
        @ForAll boolean hasAnyInput, @ForAll boolean queueWaiting, @ForAll boolean insufficientEnergyHatchTier,
        @ForAll boolean insufficientEnergy, @ForAll boolean insufficientSteam, @ForAll boolean missingModuleForStep,
        @ForAll boolean chainTargetBlocked, @ForAll boolean missingFluid, @ForAll boolean noMatchingGraph) {

        IdleReason.Snapshot snapshot = new IdleReason.Snapshot(
            running,
            allowedToWork,
            structureFormed,
            maintenanceRequired,
            hasRequiredPorts,
            hasModules,
            configuredGraphCount,
            enabledGraphCount,
            outputFull,
            hasAnyInput,
            queueWaiting,
            insufficientEnergyHatchTier,
            insufficientEnergy,
            insufficientSteam,
            missingModuleForStep,
            chainTargetBlocked,
            missingFluid,
            noMatchingGraph);

        IdleReason first = IdleReason.resolve(snapshot);
        assertNotNull(first);
        assertNotNull(first.code);
        assertFalse(first.code.isEmpty());
        assertTrue(first.translationKey.startsWith(IdleReason.KEY_PREFIX));
        assertSame(first, IdleReason.fromName(first.name()));

        for (int i = 0; i < 16; i++) {
            IdleReason repeated = IdleReason.resolve(snapshot);
            assertSame(first, repeated, "IdleReason.resolve must be strictly idempotent");
        }
    }

    private static boolean bit(int mask, int index) {
        return ((mask >>> index) & 1) != 0;
    }

    private static IdleReason referenceResolve(IdleReason.Snapshot s) {
        if (s.running) return IdleReason.RUNNING;
        if (!s.allowedToWork) return IdleReason.DISABLED;
        if (!s.structureFormed) return IdleReason.INCOMPLETE_STRUCTURE;
        if (s.maintenanceRequired) return IdleReason.MAINTENANCE_REQUIRED;
        if (!s.hasRequiredPorts) return IdleReason.NO_REQUIRED_PORTS;
        if (!s.hasModules) return IdleReason.NO_MODULES;
        if (s.configuredGraphCount <= 0) return IdleReason.NO_GRAPHS;
        if (s.enabledGraphCount <= 0) return IdleReason.ALL_GRAPHS_DISABLED;
        if (s.outputFull) return IdleReason.OUTPUT_FULL;
        if (!s.hasAnyInput) return IdleReason.NO_INPUTS;
        if (s.queueWaiting) return IdleReason.QUEUE_WAITING;
        if (s.insufficientEnergyHatchTier) return IdleReason.INSUFFICIENT_ENERGY_HATCH_TIER;
        if (s.insufficientEnergy) return IdleReason.INSUFFICIENT_ENERGY;
        if (s.insufficientSteam) return IdleReason.INSUFFICIENT_STEAM;
        if (s.missingModuleForStep) return IdleReason.MISSING_MODULE_FOR_STEP;
        if (s.chainTargetBlocked) return IdleReason.CHAIN_TARGET_BLOCKED;
        if (s.missingFluid) return IdleReason.MISSING_FLUID;
        if (s.noMatchingGraph) return IdleReason.NO_MATCHING_GRAPH;
        return IdleReason.NO_VALID_RECIPE;
    }
}
