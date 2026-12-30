// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.BigInteger;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.DoubleRange;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

import com.miaokatze.gtsr.common.terminal.entanglement.EntanglementMath;

/**
 * Pure-Java property-based suites for {@link CriticalSolarPolicy} and {@link EntanglementMath}.
 */
class CriticalSolarAndEntanglementPropertyTest {

    @Provide
    Arbitrary<CriticalSolarPolicy.Entry> coolants() {
        return Arbitraries.of(CriticalSolarPolicy.COOLANTS);
    }

    @Provide
    Arbitrary<CriticalSolarPolicy.Entry> exciters() {
        return Arbitraries.of(CriticalSolarPolicy.EXCITERS);
    }

    // ==================== CriticalSolarPolicy Properties ====================

    @Property(tries = 200)
    void solarDenseSupercriticalAndHotSaltSaturationInvariants(
        @ForAll @LongRange(min = 0L, max = 500_000_000_000L) long stockA,
        @ForAll @LongRange(min = 0L, max = 500_000_000_000L) long stockB,
        @ForAll @DoubleRange(min = 0.1, max = 4.0) double factorA,
        @ForAll @DoubleRange(min = 0.1, max = 4.0) double factorB,
        @ForAll("coolants") CriticalSolarPolicy.Entry coolant, @ForAll("exciters") CriticalSolarPolicy.Entry exciter) {
        BigInteger sA = BigInteger.valueOf(stockA);
        BigInteger sB = BigInteger.valueOf(stockB);

        BigInteger denseA = CriticalSolarPolicy.batchDenseSupercriticalLitres(sA, factorA, coolant, exciter);
        BigInteger saltA = CriticalSolarPolicy.batchHotSaltLitres(sA, factorA, coolant, exciter);

        assertTrue(denseA.signum() >= 0);
        assertEquals(
            BigInteger.ZERO,
            denseA.mod(BigInteger.valueOf(3)),
            "Dense supercritical yield must be a multiple of 3L");
        assertTrue(saltA.signum() >= 0);

        // Non-positive stock or factor returns 0.
        assertEquals(
            BigInteger.ZERO,
            CriticalSolarPolicy.batchDenseSupercriticalLitres(BigInteger.ZERO, factorA, coolant, exciter));
        assertEquals(BigInteger.ZERO, CriticalSolarPolicy.batchDenseSupercriticalLitres(sA, 0.0, coolant, exciter));
        assertEquals(
            BigInteger.ZERO,
            CriticalSolarPolicy.batchDenseSupercriticalLitres(sA, Double.NaN, coolant, exciter));
        assertEquals(
            BigInteger.ZERO,
            CriticalSolarPolicy.batchHotSaltLitres(BigInteger.ZERO, factorA, coolant, exciter));
        assertEquals(BigInteger.ZERO, CriticalSolarPolicy.batchHotSaltLitres(sA, -1.0, coolant, exciter));

        // Asymptotic ceiling: stock / (stock + 100G) < 1.
        BigDecimal denseCap = new BigDecimal(CriticalSolarPolicy.baseDenseSupercriticalLitres())
            .multiply(BigDecimal.valueOf(factorA))
            .multiply(BigDecimal.valueOf(coolant.multiplier))
            .multiply(BigDecimal.valueOf(exciter.multiplier));
        BigDecimal saltCap = new BigDecimal(CriticalSolarPolicy.baseHotSaltLitres())
            .multiply(BigDecimal.valueOf(factorA))
            .multiply(BigDecimal.valueOf(coolant.multiplier))
            .multiply(BigDecimal.valueOf(exciter.multiplier));
        assertTrue(new BigDecimal(denseA).compareTo(denseCap) <= 0);
        assertTrue(new BigDecimal(saltA).compareTo(saltCap) <= 0);

        // Monotonicity in stock and factor.
        if (stockA <= stockB) {
            assertTrue(
                denseA.compareTo(CriticalSolarPolicy.batchDenseSupercriticalLitres(sB, factorA, coolant, exciter))
                    <= 0);
            assertTrue(saltA.compareTo(CriticalSolarPolicy.batchHotSaltLitres(sB, factorA, coolant, exciter)) <= 0);
        }
        if (factorA <= factorB) {
            assertTrue(
                denseA.compareTo(CriticalSolarPolicy.batchDenseSupercriticalLitres(sA, factorB, coolant, exciter))
                    <= 0);
            assertTrue(saltA.compareTo(CriticalSolarPolicy.batchHotSaltLitres(sA, factorB, coolant, exciter)) <= 0);
        }
    }

    @Property(tries = 200)
    void solarWaterHalfHeatAndWaterLitresConsistency(@ForAll @LongRange(min = 0L, max = 500_000_000_000L) long stockA,
        @ForAll @LongRange(min = 0L, max = 500_000_000_000L) long stockB,
        @ForAll @DoubleRange(min = 0.1, max = 4.0) double factor, @ForAll("coolants") CriticalSolarPolicy.Entry coolant,
        @ForAll("exciters") CriticalSolarPolicy.Entry exciter, @ForAll @IntRange(min = -12, max = 18) int mode) {
        BigInteger sA = BigInteger.valueOf(stockA);
        BigInteger sB = BigInteger.valueOf(stockB);

        BigInteger heatA = CriticalSolarPolicy.batchWaterHalfHeat(sA, factor, coolant, exciter, mode);
        assertTrue(heatA.signum() >= 0);
        assertEquals(BigInteger.ZERO, heatA.mod(BigInteger.valueOf(2)), "batchWaterHalfHeat must always be even");
        assertEquals(
            heatA,
            CriticalSolarPolicy.batchWaterHalfHeat(sA, factor, coolant, exciter, mode + 6),
            "batchWaterHalfHeat must wrap mode modulo 6");

        BigInteger waterBill = CriticalSolarPolicy.batchWaterLitres(heatA, mode);
        assertTrue(waterBill.signum() >= 0);
        assertEquals(BigInteger.ZERO, waterBill.mod(BigInteger.valueOf(2)), "batchWaterLitres must always be even");
        assertEquals(
            waterBill,
            CriticalSolarPolicy.batchWaterLitres(heatA, mode + 6),
            "batchWaterLitres must wrap mode modulo 6");
        assertTrue(
            waterBill.compareTo(sA) <= 0,
            "Paid water bill for batchWaterHalfHeat must never exceed available water stock");

        if (stockA <= stockB) {
            BigInteger heatB = CriticalSolarPolicy.batchWaterHalfHeat(sB, factor, coolant, exciter, mode);
            assertTrue(heatA.compareTo(heatB) <= 0, "batchWaterHalfHeat must be monotone non-decreasing in stock");
        }
    }

    @Property(tries = 200)
    void solarPlasmaLitresMonotonicityAndBounds(@ForAll @LongRange(min = 0L, max = 500_000_000_000L) long stockA,
        @ForAll @LongRange(min = 0L, max = 500_000_000_000L) long stockB,
        @ForAll @DoubleRange(min = 0.1, max = 4.0) double factor, @ForAll("coolants") CriticalSolarPolicy.Entry coolant,
        @ForAll("exciters") CriticalSolarPolicy.Entry exciter,
        @ForAll @LongRange(min = 1L, max = 10_000L) long hotLitresVal,
        @ForAll @LongRange(min = 1L, max = 10_000L) long denseSteamVal) {
        BigInteger sA = BigInteger.valueOf(stockA);
        BigInteger sB = BigInteger.valueOf(stockB);
        BigInteger hot = BigInteger.valueOf(hotLitresVal);
        BigInteger denseSteam = BigInteger.valueOf(denseSteamVal);

        BigInteger plasmaA = CriticalSolarPolicy.batchPlasmaLitres(sA, factor, coolant, exciter, hot, denseSteam);
        assertTrue(plasmaA.signum() >= 0);
        assertEquals(
            BigInteger.ZERO,
            CriticalSolarPolicy.batchPlasmaLitres(BigInteger.ZERO, factor, coolant, exciter, hot, denseSteam));
        assertEquals(
            BigInteger.ZERO,
            CriticalSolarPolicy.batchPlasmaLitres(sA, 0.0, coolant, exciter, hot, denseSteam));

        if (stockA <= stockB) {
            BigInteger plasmaB = CriticalSolarPolicy.batchPlasmaLitres(sB, factor, coolant, exciter, hot, denseSteam);
            assertTrue(plasmaA.compareTo(plasmaB) <= 0, "batchPlasmaLitres must be monotone non-decreasing in stock");
        }

        // Bounded by asymptotic ceiling (60G * hot / denseSteam) * factor * coolant * exciter.
        BigDecimal ceiling = new BigDecimal(
            CriticalSolarPolicy.baseDenseSupercriticalLitres()
                .multiply(BigInteger.valueOf(5))
                .divide(BigInteger.valueOf(2))).multiply(new BigDecimal(hot))
                    .multiply(BigDecimal.valueOf(factor))
                    .multiply(BigDecimal.valueOf(coolant.multiplier))
                    .multiply(BigDecimal.valueOf(exciter.multiplier));
        assertTrue(
            new BigDecimal(plasmaA).multiply(new BigDecimal(denseSteam))
                .compareTo(ceiling) <= 0);
    }

    @Property(tries = 200)
    void solarRatedBudgetAndIrradiationBudgetRelationships(@ForAll @DoubleRange(min = 0.1, max = 4.0) double factor,
        @ForAll("coolants") CriticalSolarPolicy.Entry coolant, @ForAll("exciters") CriticalSolarPolicy.Entry exciter,
        @ForAll @LongRange(min = 0L, max = 1_000_000_000_000L) long waterBudgetVal) {
        assertEquals(BigInteger.ZERO, CriticalSolarPolicy.ratedBatchEquivalentEU(0.0, coolant, exciter, false));
        assertEquals(
            BigInteger.ZERO,
            CriticalSolarPolicy.ratedBatchEquivalentEU(Double.POSITIVE_INFINITY, coolant, exciter, true));

        BigInteger ratedWater = CriticalSolarPolicy.ratedBatchEquivalentEU(factor, coolant, exciter, false);
        BigInteger ratedSalt = CriticalSolarPolicy.ratedBatchEquivalentEU(factor, coolant, exciter, true);
        BigInteger twiceRatedWater = ratedWater.multiply(BigInteger.valueOf(2));
        assertTrue(
            ratedSalt.compareTo(twiceRatedWater) >= 0 && ratedSalt.compareTo(twiceRatedWater.add(BigInteger.ONE)) <= 0,
            "Salt ratedBatchEquivalentEU must be 2x water mode up to integer truncation");

        BigInteger budgetWater = CriticalSolarPolicy.batchBudgetEU(factor, coolant, exciter, false);
        BigInteger budgetSalt = CriticalSolarPolicy.batchBudgetEU(factor, coolant, exciter, true);
        assertEquals(
            budgetWater.multiply(BigInteger.valueOf(CriticalSolarPolicy.SALT_POWER_MULTIPLIER)),
            budgetSalt,
            "Salt batchBudgetEU must be exact SALT_POWER_MULTIPLIER times water budget");

        BigInteger waterBudget = BigInteger.valueOf(waterBudgetVal);
        BigInteger irrad = CriticalSolarPolicy.irradiationBudgetEU(waterBudget);
        BigInteger parallel = BigInteger.valueOf(CriticalEnergyMath.IRRADIATION_PARALLEL);
        assertTrue(
            irrad.multiply(parallel)
                .compareTo(waterBudget) >= 0,
            "irradiationBudgetEU must be ceiling division");
        if (irrad.signum() > 0) {
            assertTrue(
                irrad.subtract(BigInteger.ONE)
                    .multiply(parallel)
                    .compareTo(waterBudget) < 0,
                "irradiationBudgetEU must be tightest ceiling division by IRRADIATION_PARALLEL");
        }
    }

    // ==================== EntanglementMath Properties ====================

    @Property(tries = 200)
    void entanglementCurvesAndDecayMonotonicity(@ForAll @LongRange(min = 0L, max = 1_000_000L) long amountA,
        @ForAll @LongRange(min = 0L, max = 1_000_000L) long amountB,
        @ForAll @DoubleRange(min = 0.0, max = 5000.0) double overlimit,
        @ForAll @LongRange(min = -10L, max = 10_000L) long g0, @ForAll @LongRange(min = -10L, max = 10_000L) long g1,
        @ForAll @LongRange(min = -10L, max = 10_000L) long g2) {
        double pA = EntanglementMath.pyrotheum(amountA);
        double cA = EntanglementMath.cryotheum(amountA);
        assertTrue(pA >= 0.0 && pA < 5.0, "pyrotheum must lie in [0, 5)");
        assertTrue(cA >= 0.0 && cA < 1.0, "cryotheum must lie in [0, 1)");
        assertEquals(0.0, EntanglementMath.pyrotheum(0L), 0.0);
        assertEquals(0.0, EntanglementMath.cryotheum(0L), 0.0);
        if (amountA < amountB) {
            assertTrue(pA < EntanglementMath.pyrotheum(amountB), "pyrotheum must be strictly increasing");
            assertTrue(cA < EntanglementMath.cryotheum(amountB), "cryotheum must be strictly increasing");
        }

        double decayed = EntanglementMath.decayOverlimit(overlimit);
        assertTrue(decayed >= 0.0 && decayed <= overlimit);
        if (overlimit < 0.01d) {
            assertEquals(0.0, decayed, 0.0);
        } else {
            assertTrue(decayed < overlimit, "Positive overlimit must strictly decay");
        }

        long[] amounts = { g0, g1, g2, 0, 0, 0, 0, 0, 0 };
        int expectedGrade = g2 > 0 ? 2 : (g1 > 0 ? 1 : (g0 > 0 ? 0 : -1));
        assertEquals(expectedGrade, EntanglementMath.grade(false, amounts));
    }

    @Property(tries = 200)
    void entanglementPredictIdleCoolingAndNonCriticalZeroTear(@ForAll boolean critical, @ForAll boolean cycling,
        @ForAll boolean outputSpace, @ForAll @DoubleRange(min = 0.0, max = 200.0) double heat,
        @ForAll @DoubleRange(min = 0.0, max = 1500.0) double overlimit,
        @ForAll @DoubleRange(min = 0.0, max = 150.0) double instability,
        @ForAll @DoubleRange(min = 0.0, max = 150.0) double tear,
        @ForAll @LongRange(min = 0L, max = 100_000L) long fuel0,
        @ForAll @LongRange(min = 0L, max = 100_000L) long pyro) {
        long[] requested = { fuel0, 0L, 0L, pyro, 0L, 0L, 0, 0, 0 };

        // Disallowed or unformed machine must not consume fluids and must cool down.
        EntanglementMath.Forecast idle = EntanglementMath.predict(
            critical,
            false,
            true,
            cycling,
            outputSpace,
            outputSpace,
            critical,
            heat,
            overlimit,
            instability,
            tear,
            requested);
        assertEquals(-1, idle.grade);
        assertEquals(0.0, idle.heatGain, 0.0);
        assertFalse(idle.output);
        assertFalse(idle.chill);
        assertFalse(idle.solidify);
        assertEquals(Math.max(0.0, heat - 1.0), idle.heat, 1e-9);
        assertEquals(Math.max(0.0, instability - 0.1d), idle.instability, 1e-9);
        assertEquals(EntanglementMath.decayOverlimit(overlimit), idle.overlimit, 1e-9);

        // Non-critical mode always zeros tear and never triggers solidify or tearExplosion.
        EntanglementMath.Forecast nonCrit = EntanglementMath.predict(
            false,
            true,
            true,
            cycling,
            outputSpace,
            outputSpace,
            critical,
            heat,
            overlimit,
            instability,
            tear,
            requested);
        assertEquals(0.0, nonCrit.tear, 0.0);
        assertFalse(nonCrit.solidify);
        assertFalse(nonCrit.tearExplosion);
        assertEquals(nonCrit.overlimit > 500.0, nonCrit.overlimitExplosion);
    }

    @Property(tries = 200)
    void entanglementPredictMutualExclusionAndHeatOutput(@ForAll boolean critical, @ForAll boolean formed,
        @ForAll boolean allowed, @ForAll boolean cycling, @ForAll boolean outputSpace,
        @ForAll @DoubleRange(min = 0.0, max = 150.0) double heat,
        @ForAll @DoubleRange(min = 0.0, max = 1500.0) double overlimit,
        @ForAll @DoubleRange(min = 0.0, max = 150.0) double instability,
        @ForAll @DoubleRange(min = 0.0, max = 150.0) double tear, @ForAll @LongRange(min = 0L, max = 100_000L) long r0,
        @ForAll @LongRange(min = 0L, max = 100_000L) long r1, @ForAll @LongRange(min = 0L, max = 100_000L) long r2,
        @ForAll @LongRange(min = 0L, max = 10_000L) long r3, @ForAll @LongRange(min = 0L, max = 10_000L) long r4,
        @ForAll @LongRange(min = 0L, max = 10_000L) long r5) {
        long[] requested = { r0, r1, r2, r3, r4, r5, 0, 0, 0 };
        EntanglementMath.Forecast f = EntanglementMath.predict(
            critical,
            formed,
            allowed,
            cycling,
            outputSpace,
            outputSpace,
            critical,
            heat,
            overlimit,
            instability,
            tear,
            requested);

        // Failure flags are strictly mutually exclusive.
        int failures = (f.overlimitExplosion ? 1 : 0) + (f.collapse ? 1 : 0) + (f.tearExplosion ? 1 : 0);
        assertTrue(failures <= 1, "At most one failure flag may fire in a single forecast");

        // All numeric state outputs remain non-negative.
        assertTrue(f.heat >= 0.0);
        assertTrue(f.overlimit >= 0.0);
        assertTrue(f.instability >= 0.0);
        assertTrue(f.tear >= 0.0);

        double expectedMult = (1.0 + overlimit / 100.0) * (critical ? 1.0 + tear / 100.0 : 1.0);
        assertEquals(expectedMult, f.multiplier, 1e-9);

        if (f.output) {
            assertTrue(formed && allowed && outputSpace && f.grade >= 0);
            assertEquals(0.0, f.heat, 0.0, "Triggered output must reset heat to 0");
        }
    }

    @Property(tries = 200)
    void equalSteamVolumeRespectsDensityAndNeverCarriesHeatBetweenProducts(@ForAll boolean critical,
        @ForAll @LongRange(min = 1, max = 9000000000000000L) long litres,
        @ForAll @DoubleRange(min = 1, max = 20) double boost) {
        int regular = critical ? 8 : 2;
        int dense = critical ? 2 : 8;
        double normal = EntanglementMath.heatGain(critical, regular, litres * 1000, boost);
        double compressed = EntanglementMath.heatGain(critical, dense, litres, boost);
        assertEquals(normal * (critical ? 0.5 : 0.05), compressed, 1e-10);
        assertTrue(Double.isFinite(EntanglementMath.heatGain(critical, dense, Long.MAX_VALUE, boost)));
        long[] inputs = new long[9];
        inputs[regular] = litres * 1000;
        inputs[dense] = litres;
        assertEquals(dense, EntanglementMath.grade(critical, inputs));
        for (boolean fromDense : new boolean[] { false, true }) {
            if (fromDense) inputs[dense] = 0;
            var next = EntanglementMath
                .predict(critical, true, true, true, true, true, fromDense, 99.99, 0, 0, 0, inputs);
            assertTrue(next.reset);
            assertFalse(next.output);
            assertEquals(next.heatGain, next.heat, 1e-10);
            assertEquals(fromDense ? regular : dense, next.grade);
        }
    }

    @Property(tries = 100)
    void denseComesFirstEvenAgainstHotterSteam(@ForAll @LongRange(min = 1) long paid) {
        long[] inputs = { paid, paid, paid, 0, 0, 0, 1, 0, 0 };
        assertEquals(6, EntanglementMath.grade(false, inputs));
        inputs[2] = 0;
        assertEquals(-1, EntanglementMath.grade(true, inputs));
        inputs[8] = paid;
        assertEquals(8, EntanglementMath.grade(true, inputs));
        var blocked = EntanglementMath.predict(true, true, true, true, false, true, false, 100, 0, 0, 0, inputs);
        assertFalse(blocked.output);
        assertFalse(blocked.reset);
        assertTrue(blocked.heat >= 100);
        assertEquals(2.5, EntanglementMath.heatGain(true, 8, 5000, 1), 1e-10);
        assertEquals(1.25, EntanglementMath.heatGain(false, 1, 200000, 1), 1e-10);
    }
}
