// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.DoubleRange;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

/**
 * Pure-Java property-based suites for {@link CriticalEnergyMath}, {@link CriticalChemicalMath},
 * and {@link CriticalStellarPolicy}.
 */
class CriticalEnergyAndChemicalPropertyTest {

    @Provide
    Arbitrary<List<Integer>> positiveRatios() {
        return Arbitraries.integers()
            .between(1, 20)
            .list()
            .ofMinSize(2)
            .ofMaxSize(9);
    }

    @Provide
    Arbitrary<List<Long>> sixSteamVolumes() {
        return Arbitraries.longs()
            .between(0L, 1_000_000L)
            .list()
            .ofSize(6);
    }

    // ==================== CriticalEnergyMath Properties ====================

    @Property(tries = 200)
    void efficiencyClampAndRunningEfficiencyMonotonicity(@ForAll @IntRange(min = -500, max = 3000) int a,
        @ForAll @IntRange(min = -500, max = 3000) int b, @ForAll @IntRange(min = -100, max = 600) int ticksA,
        @ForAll @IntRange(min = -100, max = 600) int ticksB) {
        int ea = CriticalEnergyMath.efficiency(a);
        int eb = CriticalEnergyMath.efficiency(b);
        assertTrue(ea >= CriticalEnergyMath.MIN_EFFICIENCY && ea <= CriticalEnergyMath.MAX_EFFICIENCY);
        assertEquals(ea, CriticalEnergyMath.efficiency(ea), "efficiency clamp must be idempotent");
        if (a <= b) {
            assertTrue(ea <= eb, "efficiency must be monotone non-decreasing");
        }

        int ra = CriticalEnergyMath.runningEfficiency(ticksA);
        int rb = CriticalEnergyMath.runningEfficiency(ticksB);
        assertTrue(ra >= CriticalEnergyMath.MIN_EFFICIENCY && ra <= CriticalEnergyMath.MAX_EFFICIENCY);
        if (ticksA <= 0) {
            assertEquals(CriticalEnergyMath.MIN_EFFICIENCY, ra);
        }
        if (ticksA >= CriticalEnergyMath.TURBINE_WARMUP_TICKS) {
            assertEquals(CriticalEnergyMath.MAX_EFFICIENCY, ra);
        }
        if (ticksA <= ticksB) {
            assertTrue(ra <= rb, "runningEfficiency must be monotone non-decreasing in paidRunningTicks");
        }
    }

    @Property(tries = 200)
    void trendEfficiencyBandBoundariesAndStepClamp(@ForAll @IntRange(min = 0, max = 2500) int current,
        @ForAll @LongRange(min = 1L, max = 10_000_000L) long previousVal,
        @ForAll @LongRange(min = 1L, max = 10_000_000L) long rawVal) {
        BigInteger previous = BigInteger.valueOf(previousVal);
        BigInteger raw = BigInteger.valueOf(rawVal);
        int clamped = CriticalEnergyMath.efficiency(current);
        int next = CriticalEnergyMath.trendEfficiency(current, previous, raw);

        assertTrue(next >= CriticalEnergyMath.MIN_EFFICIENCY && next <= CriticalEnergyMath.MAX_EFFICIENCY);
        assertTrue(
            Math.abs(next - clamped) <= CriticalEnergyMath.EFFICIENCY_STEP,
            "trendEfficiency must change by at most EFFICIENCY_STEP from clamped current");

        BigInteger scaled = raw.multiply(BigInteger.TEN);
        int upperCmp = scaled.compareTo(previous.multiply(BigInteger.valueOf(11)));
        int lowerCmp = scaled.compareTo(previous.multiply(BigInteger.valueOf(9)));
        if (upperCmp > 0) {
            assertEquals(CriticalEnergyMath.efficiency(clamped + CriticalEnergyMath.EFFICIENCY_STEP), next);
        } else if (lowerCmp < 0) {
            assertEquals(CriticalEnergyMath.efficiency(clamped - CriticalEnergyMath.EFFICIENCY_STEP), next);
        } else {
            assertEquals(clamped, next, "Inclusive 10% band must hold efficiency steady");
        }

        // Exact inclusive boundary endpoints: 10*raw == 11*previous and 10*raw == 9*previous.
        BigInteger base = previous.multiply(BigInteger.TEN);
        assertEquals(
            clamped,
            CriticalEnergyMath.trendEfficiency(current, base, previous.multiply(BigInteger.valueOf(11))));
        assertEquals(
            clamped,
            CriticalEnergyMath.trendEfficiency(current, base, previous.multiply(BigInteger.valueOf(9))));

        // Non-positive previous or raw must hold clamped current.
        assertEquals(clamped, CriticalEnergyMath.trendEfficiency(current, BigInteger.ZERO, raw));
        assertEquals(clamped, CriticalEnergyMath.trendEfficiency(current, previous, BigInteger.ZERO));
    }

    @Property(tries = 200)
    void generatedEUAndLogarithmicMonotonicityAndBounds(@ForAll @LongRange(min = 0L, max = 100_000_000L) long rawA,
        @ForAll @LongRange(min = 0L, max = 100_000_000L) long rawB, @ForAll @IntRange(min = 0, max = 2500) int effA,
        @ForAll @IntRange(min = 0, max = 2500) int effB,
        @ForAll @LongRange(min = 0L, max = 10_000_000_000L) long stockA,
        @ForAll @LongRange(min = 0L, max = 10_000_000_000L) long stockB,
        @ForAll @DoubleRange(min = 0.01, max = 50.0) double factor,
        @ForAll @DoubleRange(min = 1.0, max = 1_000_000.0) double a,
        @ForAll @DoubleRange(min = 1.0, max = 1_000_000.0) double b) {
        BigInteger euA = CriticalEnergyMath.generatedEU(BigInteger.valueOf(rawA), effA);
        assertTrue(
            euA.compareTo(BigInteger.valueOf(rawA)) >= 0,
            "generatedEU must be >= raw since min efficiency is 100%");
        if (rawA <= rawB && effA <= effB) {
            BigInteger euB = CriticalEnergyMath.generatedEU(BigInteger.valueOf(rawB), effB);
            assertTrue(euA.compareTo(euB) <= 0, "generatedEU must be monotone in raw and efficiency");
        }

        long logLongA = CriticalEnergyMath.logarithmic(stockA, factor, a, b);
        BigInteger logBigA = CriticalEnergyMath.logarithmic(BigInteger.valueOf(stockA), factor, a, b);
        assertTrue(logLongA >= 0 && logLongA <= stockA, "logarithmic must stay within [0, stock]");
        assertEquals(BigInteger.valueOf(logLongA), logBigA, "long and BigInteger logarithmic overloads must agree");

        if (stockA <= stockB) {
            long logLongB = CriticalEnergyMath.logarithmic(stockB, factor, a, b);
            assertTrue(logLongA <= logLongB, "logarithmic must be monotone non-decreasing in stock");
        }

        // Non-positive arguments must return 0.
        assertEquals(0L, CriticalEnergyMath.logarithmic(0L, factor, a, b));
        assertEquals(0L, CriticalEnergyMath.logarithmic(stockA, 0.0, a, b));
        assertEquals(BigInteger.ZERO, CriticalEnergyMath.logarithmic(BigInteger.valueOf(stockA), -1.0, a, b));
    }

    @Property(tries = 200)
    void turbineConservationAcrossSplitBatches(@ForAll("sixSteamVolumes") List<Long> firstList,
        @ForAll("sixSteamVolumes") List<Long> secondList, @ForAll @IntRange(min = 0, max = 159) int prevWaterRem,
        @ForAll @IntRange(min = 0, max = 1) int prevEnergyRem) {
        BigInteger[] first = new BigInteger[6];
        BigInteger[] second = new BigInteger[6];
        BigInteger[] combined = new BigInteger[6];
        long[] firstLong = new long[6];
        BigInteger expectedWaterNum = BigInteger.valueOf(prevWaterRem);
        BigInteger expectedHeat = BigInteger.ZERO;

        for (int i = 0; i < 6; i++) {
            firstLong[i] = firstList.get(i);
            first[i] = BigInteger.valueOf(firstList.get(i));
            second[i] = BigInteger.valueOf(secondList.get(i));
            combined[i] = first[i].add(second[i]);
            expectedWaterNum = expectedWaterNum.add(first[i].multiply(BigInteger.valueOf(i < 3 ? 1 : 1000)));
            expectedHeat = expectedHeat.add(first[i].multiply(CriticalEnergyMath.steamHeatPerL(i)));
        }

        CriticalEnergyMath.TurbineBatch b1 = CriticalEnergyMath.turbine(first, prevWaterRem, prevEnergyRem);
        assertEquals(expectedHeat, b1.rawHeat);
        assertTrue(b1.remainder >= 0 && b1.remainder < 160);
        assertTrue(b1.energyRemainder >= 0 && b1.energyRemainder <= 1);
        assertEquals(
            expectedWaterNum,
            b1.water.multiply(BigInteger.valueOf(160))
                .add(BigInteger.valueOf(b1.remainder)),
            "Water conservation identity must hold");
        assertEquals(
            b1.rawHeat.add(BigInteger.valueOf(prevEnergyRem)),
            b1.eu.multiply(BigInteger.valueOf(2))
                .add(BigInteger.valueOf(b1.energyRemainder)),
            "Half-EU energy conservation identity must hold");

        // long[] overload agrees with BigInteger[] when previousEnergyRemainder == 0.
        CriticalEnergyMath.TurbineBatch b1Long = CriticalEnergyMath.turbine(firstLong, prevWaterRem);
        CriticalEnergyMath.TurbineBatch b1Zero = CriticalEnergyMath.turbine(first, prevWaterRem, 0);
        assertEquals(b1Zero.eu, b1Long.eu);
        assertEquals(b1Zero.water, b1Long.water);
        assertEquals(b1Zero.remainder, b1Long.remainder);
        assertEquals(b1Zero.energyRemainder, b1Long.energyRemainder);

        // Split-batch additivity carrying remainders forward must equal combined batch.
        CriticalEnergyMath.TurbineBatch b2 = CriticalEnergyMath.turbine(second, b1.remainder, b1.energyRemainder);
        CriticalEnergyMath.TurbineBatch total = CriticalEnergyMath.turbine(combined, prevWaterRem, prevEnergyRem);
        assertEquals(total.eu, b1.eu.add(b2.eu), "Split batches must conserve EU");
        assertEquals(total.water, b1.water.add(b2.water), "Split batches must conserve condensed water");
        assertEquals(total.remainder, b2.remainder, "Final water remainder must match combined batch");
        assertEquals(total.energyRemainder, b2.energyRemainder, "Final half-EU remainder must match combined batch");
    }

    // ==================== CriticalChemicalMath Properties ====================

    @Property(tries = 200)
    void chemicalEvaluateInvariantsAndBounds(@ForAll("positiveRatios") List<Integer> ratioList,
        @ForAll @LongRange(min = 1L, max = 10_000L) long baseScale,
        @ForAll @LongRange(min = 0L, max = 10_000L) long extraInert,
        @ForAll @LongRange(min = 1L, max = 100_000_000L) long rawHeatVal,
        @ForAll @IntRange(min = 1, max = 100) int peakMultiplier) {
        int n = ratioList.size();
        int[] ratios = new int[n];
        BigInteger[] idealComponents = new BigInteger[n];
        BigInteger[] dilutedComponents = new BigInteger[n];
        BigInteger idealTotal = BigInteger.ZERO;

        for (int i = 0; i < n; i++) {
            ratios[i] = ratioList.get(i);
            idealComponents[i] = BigInteger.valueOf(baseScale)
                .multiply(BigInteger.valueOf(ratios[i]));
            dilutedComponents[i] = idealComponents[i];
            idealTotal = idealTotal.add(idealComponents[i]);
        }

        BigInteger rawHeat = BigInteger.valueOf(rawHeatVal);
        CriticalChemicalMath.Evaluation ideal = CriticalChemicalMath
            .evaluate(idealComponents, ratios, idealTotal, rawHeat, peakMultiplier);
        assertTrue(ideal.eligible);
        assertEquals(BigInteger.ONE, ideal.qualityNumerator);
        assertEquals(BigInteger.ONE, ideal.qualityDenominator);
        assertEquals(BigInteger.valueOf(peakMultiplier), ideal.efficiencyNumerator);
        assertEquals(BigInteger.ONE, ideal.efficiencyDenominator);
        assertEquals(peakMultiplier * 100, ideal.efficiencyHundredths());
        assertEquals(rawHeat.multiply(BigInteger.valueOf(peakMultiplier)), ideal.generatedEU);

        BigInteger dilutedTotal = idealTotal.add(BigInteger.valueOf(extraInert));
        CriticalChemicalMath.Evaluation diluted = CriticalChemicalMath
            .evaluate(dilutedComponents, ratios, dilutedTotal, rawHeat, peakMultiplier);
        assertTrue(diluted.eligible);
        assertTrue(diluted.qualityNumerator.signum() > 0);
        assertTrue(diluted.qualityNumerator.compareTo(diluted.qualityDenominator) <= 0);
        assertEquals(BigInteger.ONE, diluted.qualityNumerator.gcd(diluted.qualityDenominator));
        assertEquals(BigInteger.ONE, diluted.efficiencyNumerator.gcd(diluted.efficiencyDenominator));
        assertTrue(diluted.efficiencyHundredths() >= 100 && diluted.efficiencyHundredths() <= peakMultiplier * 100);
        assertTrue(diluted.generatedEU.compareTo(rawHeat) >= 0);
        assertTrue(diluted.generatedEU.compareTo(ideal.generatedEU) <= 0);

        // Verify sum(BigInteger[3]) matches exact sum and is commutative.
        BigInteger[] heat = { rawHeat, idealTotal, dilutedTotal };
        BigInteger[] swapped = { dilutedTotal, rawHeat, idealTotal };
        assertEquals(
            rawHeat.add(idealTotal)
                .add(dilutedTotal),
            CriticalChemicalMath.sum(heat));
        assertEquals(CriticalChemicalMath.sum(heat), CriticalChemicalMath.sum(swapped));
    }

    @Property(tries = 200)
    void chemicalEvaluateIneligibilityAndScaleInvariance(@ForAll("positiveRatios") List<Integer> ratioList,
        @ForAll @IntRange(min = 1, max = 500) int scale, @ForAll @LongRange(min = 1L, max = 1_000_000L) long rawHeatVal,
        @ForAll @IntRange(min = 1, max = 100) int peakMultiplier, @ForAll @IntRange(min = 0, max = 8) int rawZeroIdx) {
        int n = ratioList.size();
        int[] ratios = new int[n];
        BigInteger[] comps = new BigInteger[n];
        BigInteger[] scaledComps = new BigInteger[n];
        BigInteger total = BigInteger.ZERO;
        BigInteger scaleBig = BigInteger.valueOf(scale);

        for (int i = 0; i < n; i++) {
            ratios[i] = ratioList.get(i);
            comps[i] = BigInteger.valueOf((i + 1L) * 7L + ratios[i]);
            scaledComps[i] = comps[i].multiply(scaleBig);
            total = total.add(comps[i]);
        }
        total = total.add(BigInteger.valueOf(13));
        BigInteger scaledTotal = total.multiply(scaleBig);
        BigInteger rawHeat = BigInteger.valueOf(rawHeatVal);

        CriticalChemicalMath.Evaluation base = CriticalChemicalMath
            .evaluate(comps, ratios, total, rawHeat, peakMultiplier);
        CriticalChemicalMath.Evaluation scaled = CriticalChemicalMath
            .evaluate(scaledComps, ratios, scaledTotal, rawHeat, peakMultiplier);
        assertEquals(base.eligible, scaled.eligible);
        assertEquals(base.qualityNumerator, scaled.qualityNumerator);
        assertEquals(base.qualityDenominator, scaled.qualityDenominator);
        assertEquals(base.efficiencyNumerator, scaled.efficiencyNumerator);
        assertEquals(base.efficiencyDenominator, scaled.efficiencyDenominator);
        assertEquals(base.efficiencyHundredths(), scaled.efficiencyHundredths());
        assertEquals(base.generatedEU, scaled.generatedEU);

        // Zeroing any component or zeroing rawHeat yields ineligible evaluation.
        int zeroIdx = rawZeroIdx % n;
        comps[zeroIdx] = BigInteger.ZERO;
        CriticalChemicalMath.Evaluation missingComp = CriticalChemicalMath
            .evaluate(comps, ratios, total, rawHeat, peakMultiplier);
        assertFalse(missingComp.eligible);
        assertEquals(BigInteger.ZERO, missingComp.generatedEU);
        assertEquals(100, missingComp.efficiencyHundredths());

        CriticalChemicalMath.Evaluation zeroHeat = CriticalChemicalMath
            .evaluate(scaledComps, ratios, scaledTotal, BigInteger.ZERO, peakMultiplier);
        assertFalse(zeroHeat.eligible);
        assertEquals(BigInteger.ZERO, zeroHeat.generatedEU);
    }

    // ==================== CriticalStellarPolicy Properties ====================

    @Property(tries = 300)
    void fusionGroupsShareOnlyUnpaintedInputs(@ForAll @IntRange(min = -1, max = 15) int fuel,
        @ForAll @IntRange(min = -1, max = 15) int reaction) {
        List<Integer> colors = Arrays.asList(fuel, reaction, reaction, -1);
        int groups = CriticalStellarPolicy.fusionColors(colors, Integer::intValue);
        int passes = 0;
        for (int group = 0; group < 16; group++) {
            if ((groups & (1 << group)) == 0) continue;
            passes++;
            List<Integer> inputs = CriticalStellarPolicy.fusionInputs(colors, Integer::intValue, group);
            List<Integer> expected = new ArrayList<>(colors);
            final int selected = group;
            expected.removeIf(dye -> dye != -1 && dye != selected);
            assertEquals(expected, inputs, "Preserve shared stock, distinct hatches and reservation order");
            if (fuel >= 0 || reaction >= 0) assertTrue(group == fuel || group == reaction);
            else assertEquals(0, group);
        }
        assertEquals(fuel >= 0 && reaction >= 0 && fuel != reaction ? 2 : 1, passes);
    }

    @Property(tries = 200)
    void stellarPolicyRunEuPerTickAndCapability(@ForAll @LongRange(min = -10L, max = 30_000_000_000L) long threshold,
        @ForAll @LongRange(min = -10L, max = 10_000_000L) long nativeEut,
        @ForAll @LongRange(min = 0L, max = 10_000_000L) long mkVVoltage,
        @ForAll @IntRange(min = 1, max = 2000) int nativeTicks,
        @ForAll @IntRange(min = 1, max = CriticalStellarPolicy.MAX_PARALLEL) int parallel) {
        boolean expectedCap = threshold >= 0 && threshold <= CriticalStellarPolicy.MKV_STARTUP
            && nativeEut >= 0
            && nativeEut <= mkVVoltage;
        assertEquals(expectedCap, CriticalStellarPolicy.nativeCapability(threshold, nativeEut, mkVVoltage));
        assertEquals(CriticalStellarPolicy.DURATION_TICKS, CriticalStellarPolicy.duration(nativeTicks));

        long safeNativeEut = Math.max(0L, nativeEut);
        long runEu = CriticalStellarPolicy.runEuPerTick(safeNativeEut, nativeTicks, parallel);
        long clampedTicks = Math.min(800, Math.max(8, nativeTicks));
        BigInteger exactNum = BigInteger.valueOf(safeNativeEut)
            .multiply(BigInteger.valueOf(parallel))
            .multiply(BigInteger.valueOf(clampedTicks));
        BigInteger denom = BigInteger.valueOf(8000);
        assertTrue(
            BigInteger.valueOf(runEu)
                .multiply(denom)
                .compareTo(exactNum) >= 0,
            "runEuPerTick must be a ceiling of exact numerator / 8000");
        if (runEu > 0) {
            assertTrue(
                BigInteger.valueOf(runEu - 1)
                    .multiply(denom)
                    .compareTo(exactNum) < 0,
                "runEuPerTick must be the tightest ceiling");
        }

        // Clamping invariance at ticks <= 8 and ticks >= 800.
        if (nativeTicks <= 8) {
            assertEquals(CriticalStellarPolicy.runEuPerTick(safeNativeEut, 8, parallel), runEu);
        }
        if (nativeTicks >= 800) {
            assertEquals(CriticalStellarPolicy.runEuPerTick(safeNativeEut, 800, parallel), runEu);
        }
        assertEquals(
            CriticalStellarPolicy.runEuPerTick(safeNativeEut, 400, parallel),
            CriticalStellarPolicy.runEuPerTick(safeNativeEut, parallel));
    }

    @Property(tries = 200)
    void stellarPolicyPowerLimitedParallelAndBudget(@ForAll @LongRange(min = 0L, max = 500_000_000L) long power,
        @ForAll @LongRange(min = 0L, max = 500_000L) long nativeEut,
        @ForAll @IntRange(min = 1, max = 1200) int nativeTicks,
        @ForAll @IntRange(min = -5, max = CriticalStellarPolicy.MAX_PARALLEL + 50) int maximum,
        @ForAll @LongRange(min = -1000L, max = 100_000_000L) long remainingPower,
        @ForAll @LongRange(min = -1000L, max = 100_000_000L) long tickCap, @ForAll boolean sustainPaid) {
        int cap = Math.min(CriticalStellarPolicy.MAX_PARALLEL, Math.max(0, maximum));
        int p = CriticalStellarPolicy.powerLimitedParallel(power, nativeEut, nativeTicks, maximum);
        assertTrue(p >= 0 && p <= cap, "powerLimitedParallel must stay within [0, min(MAX_PARALLEL, max(0, maximum))]");
        if (p > 0) {
            assertTrue(
                CriticalStellarPolicy.runEuPerTick(nativeEut, nativeTicks, p) <= power,
                "Chosen parallel must be affordable within power");
        }
        if (p < cap) {
            assertTrue(
                CriticalStellarPolicy.runEuPerTick(nativeEut, nativeTicks, p + 1) > power,
                "Next parallel above chosen must exceed power");
        }

        // 3-arg overload matches 4-arg with nativeTicks=400.
        assertEquals(
            CriticalStellarPolicy.powerLimitedParallel(power, nativeEut, 400, maximum),
            CriticalStellarPolicy.powerLimitedParallel(power, nativeEut, maximum));

        long budget = CriticalStellarPolicy.processingPowerBudget(remainingPower, tickCap, sustainPaid);
        if (!sustainPaid || remainingPower < 0 || tickCap <= 0) {
            assertEquals(0L, budget);
        } else {
            assertEquals(Math.min(tickCap, remainingPower), budget);
            assertTrue(budget >= 0 && budget <= tickCap);
        }
    }
}
