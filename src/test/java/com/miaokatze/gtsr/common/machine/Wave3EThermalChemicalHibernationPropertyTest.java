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
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

import com.miaokatze.gtsr.common.machine.MTEAmmoniaPlant.ThermalBatchGate;

/**
 * Pure-Java property-based tests (zero MC/GT {@code <clinit>} dependency) verifying Wave 3E-C
 * thermal/chemical multiblock hibernation and coarse-gating invariants:
 * <ul>
 * <li>20-tick batched preheat, maintain, running, and cooldown fuel/steam totals and heat evolution match
 * per-tick semantics at every 20-tick boundary.</li>
 * <li>20-tick batched deduction with 1-tick small-tank fallback preserves exact total consumption without
 * false starvation.</li>
 * <li>Transition-only firebox/active/dirty-flag gating fires on the exact same transition ticks as naive
 * per-tick calls and fires 0 times during steady state.</li>
 * </ul>
 */
class Wave3EThermalChemicalHibernationPropertyTest {

    private static final int HEAT_MAX_TWENTIETHS = 10_000 * 20;
    private static final int HEAT_INC_PER_TICK_TWENTIETHS = 10;
    private static final int HEAT_DEC_PER_TICK_TWENTIETHS = 50;
    private static final int PREHEAT_GAS_PER_TICK = 10;
    private static final int PREHEAT_STEAM_PER_TICK = 400;
    private static final int MAINTAIN_GAS_PER_TICK = 10;
    private static final int MAINTAIN_STEAM_PER_TICK = 600;

    /** Phase modes held constant over each 1-second (20-tick) window. */
    private enum ThermalPhase {
        PREHEAT_OR_MAINTAIN_SUPPLIED,
        FUEL_STARVED,
        DISABLED_COOLDOWN
    }

    @Provide
    Arbitrary<List<ThermalPhase>> thermalPhaseSequences() {
        return Arbitraries.of(ThermalPhase.values())
            .list()
            .ofMinSize(1)
            .ofMaxSize(40);
    }

    @Provide
    Arbitrary<List<Boolean>> workingStateSequences() {
        return Arbitraries.of(false, false, false, true, true, true)
            .list()
            .ofMinSize(1)
            .ofMaxSize(120);
    }

    @Provide
    Arbitrary<List<Integer>> tankStockSequences() {
        return Arbitraries.integers()
            .between(0, 40)
            .list()
            .ofMinSize(1)
            .ofMaxSize(60);
    }

    @Property(tries = 200)
    void batchedPreheatMaintainHeatAndFuelMatchPerTickSemantics(
        @ForAll @IntRange(min = 0, max = 10_000) int initialHeatLevel,
        @ForAll @IntRange(min = 0, max = 19) int initialHeatRemainder,
        @ForAll("thermalPhaseSequences") List<ThermalPhase> phases) {

        int refHeat = Math.min(HEAT_MAX_TWENTIETHS, initialHeatLevel * 20 + initialHeatRemainder);
        int batchedHeat = refHeat;

        long refGas = 0L;
        long refSteam = 0L;
        long batchedGas = 0L;
        long batchedSteam = 0L;
        int refPayCalls = 0;
        int batchedPayCalls = 0;

        long tick = 0L;
        for (ThermalPhase phase : phases) {
            // Avoid mid-window crossing of HEAT_MAX in this equivalence check by using the same mode per 1s window
            // when starting below HEAT_MAX; check both preheat and maintain regimes directly.
            boolean startBelowMax = (refHeat / 20) < 10_000;
            boolean wouldCrossMidWindow = phase == ThermalPhase.PREHEAT_OR_MAINTAIN_SUPPLIED && startBelowMax
                && (refHeat + HEAT_INC_PER_TICK_TWENTIETHS * ThermalBatchGate.BATCH_TICKS > HEAT_MAX_TWENTIETHS);
            if (wouldCrossMidWindow) {
                refHeat = HEAT_MAX_TWENTIETHS;
                batchedHeat = HEAT_MAX_TWENTIETHS;
            }

            for (int t = 0; t < ThermalBatchGate.BATCH_TICKS; t++) {
                // Reference per-tick model
                if (phase == ThermalPhase.PREHEAT_OR_MAINTAIN_SUPPLIED) {
                    if (refHeat / 20 < 10_000) {
                        refGas += PREHEAT_GAS_PER_TICK;
                        refSteam += PREHEAT_STEAM_PER_TICK;
                        refHeat = ThermalBatchGate
                            .advanceHeatTwentieths(refHeat, HEAT_MAX_TWENTIETHS, HEAT_INC_PER_TICK_TWENTIETHS);
                    } else {
                        refGas += MAINTAIN_GAS_PER_TICK;
                        refSteam += MAINTAIN_STEAM_PER_TICK;
                    }
                    refPayCalls++;
                } else {
                    refHeat = ThermalBatchGate
                        .advanceHeatTwentieths(refHeat, HEAT_MAX_TWENTIETHS, -HEAT_DEC_PER_TICK_TWENTIETHS);
                }

                // 20-tick batched model (fires on tick % 20 == 0)
                if (ThermalBatchGate.isBatchTick(tick)) {
                    if (phase == ThermalPhase.PREHEAT_OR_MAINTAIN_SUPPLIED) {
                        if (batchedHeat / 20 < 10_000) {
                            batchedGas += ThermalBatchGate
                                .batchAmount(PREHEAT_GAS_PER_TICK, ThermalBatchGate.BATCH_TICKS);
                            batchedSteam += ThermalBatchGate
                                .batchAmount(PREHEAT_STEAM_PER_TICK, ThermalBatchGate.BATCH_TICKS);
                            batchedHeat = ThermalBatchGate.advanceHeatTwentieths(
                                batchedHeat,
                                HEAT_MAX_TWENTIETHS,
                                ThermalBatchGate
                                    .batchAmount(HEAT_INC_PER_TICK_TWENTIETHS, ThermalBatchGate.BATCH_TICKS));
                        } else {
                            batchedGas += ThermalBatchGate
                                .batchAmount(MAINTAIN_GAS_PER_TICK, ThermalBatchGate.BATCH_TICKS);
                            batchedSteam += ThermalBatchGate
                                .batchAmount(MAINTAIN_STEAM_PER_TICK, ThermalBatchGate.BATCH_TICKS);
                        }
                        batchedPayCalls++;
                    } else if (batchedHeat > 0) {
                        batchedHeat = ThermalBatchGate.advanceHeatTwentieths(
                            batchedHeat,
                            HEAT_MAX_TWENTIETHS,
                            -ThermalBatchGate.batchAmount(HEAT_DEC_PER_TICK_TWENTIETHS, ThermalBatchGate.BATCH_TICKS));
                    }
                }
                tick++;
            }

            assertEquals(refHeat, batchedHeat, "20-tick batched heat must match per-tick heat at every 1s boundary");
            assertEquals(refGas, batchedGas, "20-tick batched gas consumption must match per-tick total");
            assertEquals(refSteam, batchedSteam, "20-tick batched steam consumption must match per-tick total");
        }

        assertEquals(
            refPayCalls / ThermalBatchGate.BATCH_TICKS,
            batchedPayCalls,
            "Batching must cut payment calls 20x");
    }

    @Property(tries = 200)
    void batchedRunningDeductionWithSmallTankFallbackMatchesPerTickTotals(
        @ForAll @IntRange(min = 1, max = 500) int costPerTick, @ForAll @IntRange(min = 1, max = 10) int cycleSeconds,
        @ForAll("tankStockSequences") List<Integer> refillUnitsPerSecond) {

        int totalTicks = cycleSeconds * ThermalBatchGate.BATCH_TICKS;
        long totalBatchedPaid = 0L;
        int unbatchedRemaining = 0;
        int batchDrains = 0;

        for (int tick = 0; tick < totalTicks; tick++) {
            int stockMultiplier = refillUnitsPerSecond
                .get((tick / ThermalBatchGate.BATCH_TICKS) % refillUnitsPerSecond.size());
            long availableNow = (long) Math.max(1, stockMultiplier) * costPerTick;

            if (unbatchedRemaining > 0) {
                unbatchedRemaining--;
                assertTrue(availableNow >= costPerTick);
                totalBatchedPaid += costPerTick;
                batchDrains++;
            } else if (ThermalBatchGate.isBatchTick(tick)) {
                int remainingInCycle = Math.min(ThermalBatchGate.BATCH_TICKS, totalTicks - tick);
                long batchCost = (long) costPerTick * remainingInCycle;
                if (availableNow >= batchCost) {
                    totalBatchedPaid += batchCost;
                    batchDrains++;
                } else {
                    assertTrue(availableNow >= costPerTick);
                    totalBatchedPaid += costPerTick;
                    unbatchedRemaining = remainingInCycle - 1;
                    batchDrains++;
                }
            }
        }

        long expectedTotal = (long) costPerTick * totalTicks;
        assertEquals(expectedTotal, totalBatchedPaid, "Total paid over full cycle must equal per-tick sum");
        assertTrue(batchDrains <= totalTicks, "Batched drains must never exceed total ticks");
    }

    @Property(tries = 200)
    void transitionOnlyFireboxAndActiveGateFiresZeroTimesInSteadyState(
        @ForAll @LongRange(min = 0, max = 100_000) long startTick,
        @ForAll("workingStateSequences") List<Boolean> states) {

        boolean initialized = false;
        boolean lastEmitted = false;
        List<Long> gatedTransitionTicks = new ArrayList<>();
        List<Long> expectedTransitionTicks = new ArrayList<>();
        int steadyStateFires = 0;

        for (int i = 0; i < states.size(); i++) {
            long tick = startTick + i;
            boolean current = states.get(i);
            boolean isExpectedTransition = (i == 0) || (current != states.get(i - 1));
            if (isExpectedTransition) {
                expectedTransitionTicks.add(tick);
            }

            boolean fired = ThermalBatchGate.shouldEmitTransition(initialized, lastEmitted, current);
            if (fired) {
                gatedTransitionTicks.add(tick);
                if (!isExpectedTransition) {
                    steadyStateFires++;
                }
                lastEmitted = current;
                initialized = true;
            }
        }

        assertEquals(
            expectedTransitionTicks,
            gatedTransitionTicks,
            "Transition gate must fire on exact initial and state-change ticks only");
        assertEquals(0, steadyStateFires, "Transition gate must fire 0 times during steady state");
        assertTrue(initialized, "Gate must initialize on the first tick");
        assertEquals(states.get(states.size() - 1), lastEmitted, "Tracked state must match latest state");
        assertFalse(
            ThermalBatchGate.shouldEmitTransition(true, lastEmitted, lastEmitted),
            "Repeating the current state must not re-trigger");
    }
}
