// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

/**
 * Pure-Java jqwik property tests for linear bay scaling (speed, standby EU, hold steam) and module/process invariants.
 */
class CenterBayScalingPropertyTest {

    @Property(tries = 200)
    void baySpeedStandbyEuAndHoldSteamScaleLinearlyAcrossDuplicateBays(@ForAll @IntRange(min = 0, max = 12) int g1,
        @ForAll @IntRange(min = 0, max = 12) int g2, @ForAll @IntRange(min = 0, max = 12) int g3,
        @ForAll @IntRange(min = 0, max = 16) int moduleOrdinal) {
        CenterModule module = CenterModule.values()[moduleOrdinal];
        int[] counts = new int[] { g1, g2, g3 };

        int expectedBays = g1 + g2 + g3;
        int expectedSpeed = g1 * module.gradeSpeed(1) + g2 * module.gradeSpeed(2) + g3 * module.gradeSpeed(3);
        long expectedStandby = (long) module.standbyEU() * expectedBays;
        long expectedSteam = (long) module.steamRate() * expectedBays;

        assertEquals(expectedBays, module.bayCount(counts));
        assertEquals(expectedSpeed, module.baySpeedSum(counts));
        assertEquals(expectedStandby, module.bayStandbyEuSum(counts));
        assertEquals(expectedStandby, module.bayStandbyEuSum(expectedBays));
        assertEquals(expectedSteam, module.baySteamHoldSum(counts));
        assertEquals(expectedSteam, module.baySteamHoldSum(expectedBays));
    }

    @Property(tries = 200)
    void compiledGraphSetSumsStatsLinearlyAcrossAllModulesAndIsAdditive(@ForAll long seed) {
        Random rng = new Random(seed);
        int moduleCount = CenterModule.MODULE_COUNT;
        int[][] baysA = new int[moduleCount][3];
        int[][] baysB = new int[moduleCount][3];
        int[][] baysSum = new int[moduleCount][3];

        for (int m = 0; m < moduleCount; m++) {
            for (int g = 0; g < 3; g++) {
                baysA[m][g] = rng.nextInt(6);
                baysB[m][g] = rng.nextInt(6);
                baysSum[m][g] = baysA[m][g] + baysB[m][g];
            }
        }

        CenterGraph.CompiledGraphSet setA = CenterGraph.compileSet(Collections.emptyList(), baysA);
        CenterGraph.CompiledGraphSet setB = CenterGraph.compileSet(Collections.emptyList(), baysB);
        CenterGraph.CompiledGraphSet setSum = CenterGraph.compileSet(Collections.emptyList(), baysSum);

        assertEquals(setA.totalStandbyEu() + setB.totalStandbyEu(), setSum.totalStandbyEu());
        assertEquals(setA.totalSteamHold() + setB.totalSteamHold(), setSum.totalSteamHold());

        for (CenterModule module : CenterModule.values()) {
            assertEquals(setA.bayCount(module) + setB.bayCount(module), setSum.bayCount(module));
            assertEquals(setA.baySpeedSum(module) + setB.baySpeedSum(module), setSum.baySpeedSum(module));
            assertEquals(setA.bayStandbyEuSum(module) + setB.bayStandbyEuSum(module), setSum.bayStandbyEuSum(module));
            assertEquals(setA.baySteamHoldSum(module) + setB.baySteamHoldSum(module), setSum.baySteamHoldSum(module));
        }
    }

    @Example
    void moduleCountProcessAllocationCircuitsAndLvExemptionMatchLockedSpec() {
        assertEquals(17, CenterModule.values().length, "Total modules must stay fixed at 17 (metas 0..50)");
        for (CenterModule module : CenterModule.values()) {
            List<CenterProcess> procs = CenterProcess.forModule(module);
            if (module.isProcessingModule()) {
                assertTrue(
                    procs.size() >= 1 && procs.size() <= 2,
                    "Processing module must host 1..2 processes: " + module);
            } else {
                assertTrue(procs.isEmpty(), "Non-processing module must host 0 processes: " + module);
            }
        }

        Set<CenterProcess> lvExempt = EnumSet.of(
            CenterProcess.CRUSHER,
            CenterProcess.HAMMER,
            CenterProcess.WASHER,
            CenterProcess.SIMPLE_WASHER,
            CenterProcess.CENTRIFUGE,
            CenterProcess.SIFTER,
            CenterProcess.SMELTING);
        for (CenterProcess p : CenterProcess.values()) {
            assertEquals(lvExempt.contains(p), p.isLvEnergyExempt(), "LV energy exemption mismatch for " + p);
            boolean expectedCircuit = p != CenterProcess.SMELTING && p != CenterProcess.RECYCLER;
            assertEquals(expectedCircuit, p.supportsCircuit(), "Circuit support mismatch for " + p);
        }
        assertFalse(CenterProcess.RECYCLER.isLvEnergyExempt(), "RECYCLER must require an energy hatch");
        assertEquals(CenterModule.SMELTING, CenterProcess.RECYCLER.module);
        assertEquals(CenterModule.EXTRACTOR, CenterProcess.CHEMICAL_BATH.module);
        assertEquals(CenterProcess.FLUID_EXTRACTOR, CenterProcess.fromName("EXTRACTOR"));
    }
}
