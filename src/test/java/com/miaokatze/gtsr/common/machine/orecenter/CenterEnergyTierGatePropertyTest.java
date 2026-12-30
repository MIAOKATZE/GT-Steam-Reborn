// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.Set;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.LongRange;
import net.jqwik.api.constraints.Size;

/**
 * Pure-Java jqwik property tests for the strict Phase II Energy Hatch Voltage-Tier Gate.
 * Zero MC/GT {@code <clinit>} dependency.
 */
class CenterEnergyTierGatePropertyTest {

    private static final Set<CenterProcess> EXPECTED_LV_EXEMPT = EnumSet.of(
        CenterProcess.CRUSHER,
        CenterProcess.HAMMER,
        CenterProcess.WASHER,
        CenterProcess.SIMPLE_WASHER,
        CenterProcess.SIFTER,
        CenterProcess.CENTRIFUGE,
        CenterProcess.SMELTING);

    @Property(tries = 200)
    void exactSevenProcessesAreLvExemptAndRecyclerIsExcluded(@ForAll CenterProcess process) {
        assertEquals(
            EXPECTED_LV_EXEMPT.contains(process),
            process.isLvEnergyExempt(),
            "Unexpected LV exemption for " + process);
        assertFalse(CenterProcess.RECYCLER.isLvEnergyExempt(), "RECYCLER must never be LV-exempt");
    }

    @Property(tries = 200)
    void lvExemptProcessesAllowUpTo32EutWithoutEnergyHatch(@ForAll CenterProcess process,
        @ForAll @LongRange(min = -32, max = 32) long recipeEut,
        @ForAll @LongRange(min = 0, max = 31) long hatchMaxEut) {
        boolean permitted = CenterPhase2Logic.isRecipePermittedByEnergyTier(process, recipeEut, hatchMaxEut);
        long required = Math.abs(recipeEut);
        if (process.isLvEnergyExempt()) {
            assertTrue(permitted, "LV-exempt process must allow <= 32 EU/t without energy hatch: " + process);
            assertEquals(0L, CenterPhase2Logic.requiredEnergyHatchTierEut(process, recipeEut));
        } else {
            assertEquals(
                hatchMaxEut >= required,
                permitted,
                "Non-exempt process must enforce strict hatch tier gate: " + process);
            assertEquals(required, CenterPhase2Logic.requiredEnergyHatchTierEut(process, recipeEut));
        }
    }

    @Property(tries = 200)
    void recipesAbove32EutAlwaysRequireMatchingEnergyHatchTier(@ForAll CenterProcess process,
        @ForAll @LongRange(min = 33, max = 2_097_152) long recipeEut,
        @ForAll @LongRange(min = 0, max = 2_097_152) long hatchMaxEut) {
        boolean permittedPositive = CenterPhase2Logic.isRecipePermittedByEnergyTier(process, recipeEut, hatchMaxEut);
        boolean permittedNegative = CenterPhase2Logic.isRecipePermittedByEnergyTier(process, -recipeEut, hatchMaxEut);
        boolean expected = hatchMaxEut >= recipeEut;

        assertEquals(expected, permittedPositive);
        assertEquals(expected, permittedNegative);
        assertEquals(recipeEut, CenterPhase2Logic.requiredEnergyHatchTierEut(process, recipeEut));
    }

    @Property(tries = 200)
    void recyclerStrictlyRequiresHatchVoltageEvenAtLv(@ForAll @LongRange(min = 1, max = 128) long recipeEut,
        @ForAll @LongRange(min = 0, max = 128) long hatchMaxEut) {
        boolean permitted = CenterPhase2Logic
            .isRecipePermittedByEnergyTier(CenterProcess.RECYCLER, recipeEut, hatchMaxEut);
        assertEquals(hatchMaxEut >= recipeEut, permitted);
        assertEquals(hatchMaxEut, CenterPhase2Logic.effectiveRecipeVoltage(CenterProcess.RECYCLER, hatchMaxEut));
    }

    @Property(tries = 200)
    void maxEnergyHatchEuPerTickComputesClampedMaximum(@ForAll @Size(min = 0, max = 16) long[] hatchVoltages) {
        long expected = 0L;
        for (long v : hatchVoltages) {
            if (v > expected) expected = v;
        }
        assertEquals(expected, CenterPhase2Logic.maxEnergyHatchEuPerTick(hatchVoltages));
    }

    @Property(tries = 200)
    void commitReverificationBlocksWhenHatchDowngradedMidPlanning(@ForAll CenterProcess process,
        @ForAll @LongRange(min = 33, max = 524_288) long recipeEut,
        @ForAll @LongRange(min = 0, max = 524_288) long initialHatchEut,
        @ForAll @LongRange(min = 0, max = 524_288) long commitHatchEut) {
        long requiredAtCommit = CenterPhase2Logic.requiredEnergyHatchTierEut(process, recipeEut);
        boolean planAllowed = CenterPhase2Logic.isRecipePermittedByEnergyTier(process, recipeEut, initialHatchEut);
        boolean commitAllowed = requiredAtCommit <= commitHatchEut;

        assertEquals(initialHatchEut >= recipeEut, planAllowed);
        assertEquals(commitHatchEut >= recipeEut, commitAllowed);
        if (planAllowed && commitHatchEut < recipeEut) {
            assertFalse(commitAllowed, "Downgrading hatch before commit must be blocked");
        }
    }
}
