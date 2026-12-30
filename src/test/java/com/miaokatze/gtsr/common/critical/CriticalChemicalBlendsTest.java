// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import static com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.pairsWith;
import static com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.trait;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.Recipe;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.Result;
import com.miaokatze.gtsr.common.critical.CriticalChemicalPayment.Problem;

class CriticalChemicalBlendsTest {

    private static final long[] A = { 104, 288, 80, 360 };
    private static final double EPS = 1e-10;

    private static Result calculate(Recipe recipe, long... prices) {
        return CriticalChemicalModel.calculate(recipe, prices, new int[prices.length]);
    }

    @Test
    void reviewedExamplesIncludeRoundedAuxiliaryDoses() {
        long[][] prices = { A, { 305, 70, 328, 576, 80 }, { 1200, 256, 1024, 1824, 1100, 400 } };
        double[] expected = { 45.707188765595625, 142.87405783141722, 49.47026874328498 };
        int[][] bills = { { 10, 3, 12, 5, 13, 3 }, { 4, 15, 7, 3, 26, 20, 7, 3 }, { 4, 15, 5, 4, 9, 15, 20, 7 } };
        for (int i = 0; i < CriticalChemicalBlends.SLOTS; i++) {
            Recipe recipe = CriticalChemicalBlends.defaults(i);
            Result actual = calculate(recipe, prices[i]);
            assertEquals(expected[i], actual.score, EPS);
            assertArrayEquals(bills[i], actual.ratio);
            assertEquals(41, actual.values.length);
            assertEquals(41, actual.promoter.length);
            NBTTagCompound tag = CriticalChemicalBlends.write(recipe);
            assertEquals(tag, CriticalChemicalBlends.write(CriticalChemicalBlends.read(tag)));
        }
        Recipe a = CriticalChemicalBlends.defaults(0);
        for (int i = 0; i < 4; i++) {
            a.parts[3] = 5 - i;
            assertEquals(new long[] { 457, 1099, 1412, 694 }[i], Math.round(calculate(a, A).score * 10));
        }
    }

    @Test
    void eachSpecialAndFuelLinkAffectsTheReviewedCurves() {
        Recipe a = CriticalChemicalBlends.defaults(0);
        double[] scores = { 14.618155929084644, 24.49833001899334, 5.85768539149494, 16.53934077956317,
            9.19078367711359, 45.91756521444962, 9.883954954865992, 5.98207239842387, 7.9305310671857185 };
        assertEquals(scores.length, CriticalChemicalProfiles.SPECIALS.size());
        for (int i = 0; i < scores.length; i++) {
            Recipe recipe = new Recipe(
                a.fuels,
                a.parts,
                a.oxidizer,
                a.oxy,
                a.pro,
                CriticalChemicalProfiles.SPECIALS.get(i),
                5);
            assertEquals(scores[i], calculate(recipe, A).score, EPS);
        }
        checkPair("fluid.rocketfuelmixb", "liquid_heavy_fuel", 1536, 240, 2.9677364262073116);
        checkPair("fluid.rocketfuelmixd", "hydrogen", 3072, 20, 1.2566890054461597);
        checkPair("fluid.rocketfuelmixc", "methanol", 6144, 84, 1.2799984043346575);
        checkPair("fluid.rocketfuelmixa", "highoctanegasoline", 12588, 2500, 1.412807615718179);
        checkPair("nefariousgas", "nefariousoil", 1200, 256, 1.846415816550914);
        checkPair("naquadah gas", "fuel", 1024, 480, 1.8137620022827374);
    }

    private static void checkPair(String first, String second, long a, long b, double expected) {
        Recipe recipe = new Recipe(
            new String[] { first, second },
            new int[] { 4, 9 },
            "liquidoxygen",
            35,
            17,
            "fire_water",
            4);
        assertEquals(expected, calculate(recipe, a, b).score, EPS);
    }

    @Test
    void everyBuiltInFuelHasATraitAndOnlyItsActualPartnersAreHighlighted() {
        assertEquals(CriticalChemicalProfiles.FUELS.keySet(), CriticalChemicalProfiles.TRAITS.keySet());
        for (String id : CriticalChemicalProfiles.FUELS.keySet()) {
            assertNotNull(trait(id));
            assertFalse(pairsWith(id, id));
            int count = 0;
            for (String other : CriticalChemicalProfiles.FUELS.keySet()) {
                assertEquals(pairsWith(id, other), pairsWith(other, id));
                if (pairsWith(id, other)) {
                    assertEquals(trait(id), trait(other));
                    count++;
                }
            }
            int expected = switch (id) {
                case "naquadah gas", "short.mead" -> 0;
                case "gas_sulfuricgas" -> 2;
                default -> 1;
            };
            assertEquals(expected, count, id);
        }
        assertEquals("d", trait("hydrogen"));
        assertTrue(pairsWith("hydrogen", "fluid.rocketfuelmixd"));
        assertTrue(pairsWith("nefariousgas", "nefariousoil"));
        assertTrue(pairsWith("gas_sulfuricgas", "liquid_sulfuricheavy_fuel"));
        assertTrue(pairsWith("gas_sulfuricgas", "liquid_sufluriclight_fuel"));
        assertFalse(pairsWith("liquid_sulfuricheavy_fuel", "liquid_sufluriclight_fuel"));
        List<String> others = Arrays
            .asList(null, "", "unprofiled", "oxygen", "cryotheum", CriticalChemicalBlends.PROMOTER);
        for (String other : others) {
            assertNull(trait(other));
            assertFalse(pairsWith("hydrogen", other));
            assertFalse(pairsWith(other, "hydrogen"));
        }
    }

    @Test
    void shortMeadScalesWithHeatRatherThanVolumeAndStopsAtTenPercent() {
        assertEquals("mead", trait("short.mead"));
        // 9 L of methane at 104 EU/L and 26 L of short mead at 4 EU/L give exactly 10% mead heat.
        for (int amount = 1; amount <= 99; amount++) {
            Recipe mix = new Recipe(
                new String[] { "methane", "short.mead" },
                new int[] { 9, amount },
                "oxygen",
                42,
                9,
                "",
                0);
            Result r = calculate(mix, 104, 4);
            double centre = (r.idealPromoterX[0] + r.idealPromoterX[20]) / 2;
            assertEquals(50 + 1.8 * Math.min(1, 40.0 * amount / (936 + 4 * amount)), centre, EPS);
        }
        Recipe mix = new Recipe(
            new String[] { "methane", "gas_natural_gas", "phenol", "creosote", "short.mead" },
            new int[] { 7, 11, 4, 35, 70 },
            "oxygen",
            42,
            9,
            "cryotheum",
            3);
        Result full = calculate(mix, 104, 20, 288, 8, 4);
        assertArrayEquals(new int[] { 7, 11, 4, 35, 70, 54, 12, 4 }, full.ratio);
        assertEquals(31.88483757144951, full.score, EPS);
        assertEquals(BigInteger.valueOf(84_813), full.generatedEU(BigInteger.valueOf(2660)));
    }

    @Test
    void pairEffectsRedistributeHeatWithoutCreatingEnergyOrRewardingTraces() {
        int checked = 0;
        for (String id : CriticalChemicalProfiles.FUELS.keySet()) {
            CriticalChemicalProfiles.Trait trait = CriticalChemicalProfiles.TRAITS.get(id);
            if (trait.heat == null || !id.equals(trait.anchor)) continue;
            for (String other : trait.partners) {
                checked++;
                for (long[] prices : new long[][] { { 1, 1 }, { 1, 1000000000 }, { 1000000000, 1 } }) {
                    String[] names = { id, other };
                    int[] parts = { 1, 1 };
                    Result plan = calculate(new Recipe(names, parts, "oxygen", 1, 1, "", 0), prices);
                    Result r = calculate(new Recipe(names, parts, "oxygen", plan.qo, plan.qp, "", 0), prices);
                    double[] baseline = new double[r.values.length];
                    for (int i = 0; i < names.length; i++) {
                        CriticalChemicalProfiles.Fuel fuel = CriticalChemicalProfiles.FUELS.get(names[i]);
                        for (int k = 0; k < baseline.length; k++)
                            baseline[k] += fuel.pulse[k] * fuel.strength * r.shares[i];
                    }
                    double difference = 0, area = 0;
                    for (int k = 0; k < baseline.length; k++) {
                        assertTrue(r.values[k] >= 0);
                        difference += Math.abs(r.values[k] - baseline[k]);
                        area += r.values[k] - baseline[k];
                    }
                    assertEquals(0, area, EPS, id);
                    assertTrue(prices[0] == prices[1] ? difference > .01 : difference < 1e-6, id);
                }
            }
        }
        assertEquals(25, checked);
    }

    @Test
    void weakerHeatShareControlsPairStrengthAndAlternativePartnersDoNotStack() {
        Recipe gas = new Recipe(
            new String[] { "methane", "gas_natural_gas" },
            new int[] { 1, 1 },
            "oxygen",
            30,
            4,
            "",
            0);
        for (int n : new int[] { 1, 5, 10, 20, 50, 99 }) {
            Result r = calculate(gas, n, 100 - n);
            double strength = Math.min(1, Math.min(n, 100 - n) / 10D);
            assertEquals(50 + .8 * (34 + 2.5 * strength), r.idealPromoterX[0], EPS);
        }
        String[] sulfur = { "gas_sulfuricgas", "liquid_sulfuricheavy_fuel", "liquid_sufluriclight_fuel" };
        Recipe blend = new Recipe(sulfur, new int[] { 1, 1, 1 }, "oxygen", 61, 19, "", 0);
        Result partial = calculate(blend, 92, 3, 5);
        assertEquals(50 - 23 * .065 * .5, (partial.idealPromoter[0] + partial.idealPromoter[20]) / 2, EPS);
        Result full = calculate(blend, 1, 1, 1);
        assertEquals(50 - 23 * .065, (full.idealPromoter[0] + full.idealPromoter[20]) / 2, EPS);
    }

    @Test
    void multiplePairsUseCanonicalOrderAndAffectBothCostsAndCurves() {
        String[] ids = { "methane", "gas_natural_gas", "phenol", "creosote", "octane", "nitrofuel" };
        Recipe recipe = new Recipe(ids, new int[] { 10, 49, 4, 99, 13, 1 }, "oxygen", 47, 9, "", 0);
        Result r = calculate(recipe, 104, 20, 288, 8, 80, 1000);
        Collections.reverse(Arrays.asList(ids));
        Recipe reverse = new Recipe(ids, new int[] { 1, 13, 99, 4, 49, 10 }, "oxygen", 47, 9, "", 0);
        Result swapped = calculate(reverse, 1000, 80, 8, 288, 20, 104);
        assertArrayEquals(r.values, swapped.values);
        assertArrayEquals(r.idealPromoterX, swapped.idealPromoterX);
        assertEquals(r.score, swapped.score);
        assertEquals(47, r.qo);
        assertEquals(9, r.qp);
        assertEquals(.1801111254663472, r.dev, EPS);
        assertEquals(.10355358957213764, r.promoterDev, EPS);
        assertEquals(48.83018220525614, r.score, EPS);
    }

    @Test
    void perfectRequiresBothCurvesDosesAndHeatCaps() {
        // Synthetic prices avoid publishing a complete in-game solution.
        String[] names = { "gasoline", "ethane", "phenol", "nefariousoil", "methane", "liquid_sufluriclight_fuel",
            "biodiesel" };
        long[] prices = { 2304, 672, 2304, 768, 2496, 280, 1920 };
        int[] parts = { 1, 1, 1, 1, 1, 1, 1 };
        Result best = calculate(new Recipe(names, parts, "oxygen", 39, 10, "", 0), prices);
        assertTrue(best.perfect);
        assertEquals(1000, best.score);
        assertEquals(BigInteger.TEN.pow(83), best.generatedEU(BigInteger.TEN.pow(80)));
        assertTrue(best.dev <= .05 && best.promoterDev <= .04 && best.over <= 1e-12);
        for (int[] doses : new int[][] { { 39, 11 }, { 37, 10 }, { 41, 10 } }) {
            Result miss = calculate(new Recipe(names, parts, "oxygen", doses[0], doses[1], "", 0), prices);
            assertFalse(miss.perfect);
            assertTrue(miss.score <= 999.9);
        }
    }

    @Test
    void malformedOrIncompleteDraftsCannotBeSaved() {
        Recipe a = CriticalChemicalBlends.defaults(0);
        for (Recipe broken : Arrays.asList(
            new Recipe(new String[] { "one" }, new int[] { 1 }, "oxygen", 1, 1, "", 0),
            new Recipe(new String[] { "one", "one" }, new int[] { 1, 1 }, "oxygen", 1, 1, "", 0),
            new Recipe(new String[] { "one", "cryotheum" }, new int[] { 1, 1 }, "oxygen", 1, 1, "", 0),
            new Recipe(a.fuels, a.parts, "oxygen", 0, 1, "", 0),
            new Recipe(a.fuels, a.parts, "oxygen", 1, 100, "", 0),
            new Recipe(a.fuels, a.parts, "oxygen", 1, 1, "", 1),
            new Recipe(a.fuels, a.parts, "oxygen", 1, 1, "fire_water", 6),
            new Recipe(a.fuels, a.parts, "missing", 1, 1, "", 0))) {
            assertFalse(broken.valid());
            assertNull(CriticalChemicalBlends.read(CriticalChemicalBlends.write(broken)));
        }
        NBTTagCompound tag = CriticalChemicalBlends.write(a);
        tag.setLong("pro", 4294967297L);
        assertNull(CriticalChemicalBlends.read(tag));
        assertNull(calculate(a, 104, 288, 0, 360));
    }

    @Property(tries = 256)
    void permutationAndCommonScaleCannotRaiseOutput(@ForAll long seed) {
        Random rng = new Random(seed);
        List<String> fuels = new ArrayList<>(CriticalChemicalProfiles.FUELS.keySet());
        Collections.shuffle(fuels, rng);
        int count = 2 + rng.nextInt(6);
        String[] ids = new String[count], reversed = new String[count];
        long[] prices = new long[count], otherPrices = new long[count];
        int[] parts = new int[count], scaled = new int[count];
        for (int i = 0; i < count; i++) {
            ids[i] = reversed[count - 1 - i] = fuels.get(i);
            prices[i] = otherPrices[count - 1 - i] = rng.nextBoolean() ? 100 : 1 + rng.nextInt(100000);
            parts[i] = rng.nextBoolean() ? 1 : 1 + rng.nextInt(33);
            scaled[count - 1 - i] = 3 * parts[i];
        }
        String ox = new ArrayList<>(CriticalChemicalProfiles.OXIDIZERS.keySet()).get(rng.nextInt(7));
        String special = CriticalChemicalProfiles.SPECIALS.get(rng.nextInt(CriticalChemicalProfiles.SPECIALS.size()));
        int oxygen = 1 + rng.nextInt(99), promoter = 1 + rng.nextInt(99), dose = 1 + rng.nextInt(5);
        Result a = calculate(new Recipe(ids, parts, ox, oxygen, promoter, special, dose), prices);
        Result b = calculate(new Recipe(reversed, scaled, ox, oxygen, promoter, special, dose), otherPrices);
        assertNotNull(a);
        assertEquals(a.score, b.score);
        assertArrayEquals(a.values, b.values);
        assertArrayEquals(a.promoterX, b.promoterX);
        assertArrayEquals(a.promoter, b.promoter);
        assertArrayEquals(a.idealPromoterX, b.idealPromoterX);
        assertArrayEquals(a.idealPromoter, b.idealPromoter);
        checkOutline(a.promoterX, a.promoter);
        checkOutline(a.idealPromoterX, a.idealPromoter);
        assertTrue(a.score >= 1 && (a.perfect ? a.score == 1000 : a.score <= 999.9));
        double sum = 0, excess = 0;
        for (int i = 0; i < count; i++) {
            sum += a.shares[i];
            excess += Math.max(0, a.shares[i] - a.caps[i]);
            assertEquals(a.ratio[i], b.ratio[count - 1 - i]);
        }
        assertEquals(1, sum, EPS);
        assertEquals(excess, a.over, EPS);
    }

    private static void checkOutline(double[] x, double[] y) {
        assertEquals(41, x.length);
        assertEquals(41, y.length);
        assertEquals(x[0], x[40]);
        assertEquals(y[0], y[40]);
        assertTrue(x[0] > x[20] && y[0] > y[20]);
        double cx = (x[0] + x[20]) * .5, cy = (y[0] + y[20]) * .5;
        for (int i = 0; i < 40; i++) {
            assertTrue(x[i] >= 3 - EPS && x[i] <= 97 + EPS && y[i] >= 3 - EPS && y[i] <= 97 + EPS);
            assertEquals(2 * cx, x[i] + x[(i + 20) % 40], EPS);
            assertEquals(2 * cy, y[i] + y[(i + 20) % 40], EPS);
        }
    }

    @Property(tries = 256)
    void aggregateAllFuelsAndCeilEachAdditiveOnlyOnce(@ForAll @IntRange(min = 0, max = 300) int exponent,
        @ForAll @IntRange(min = 1, max = 99) int first, @ForAll @IntRange(min = 1, max = 99) int second,
        @ForAll @IntRange(min = 1, max = 99) int oxy, @ForAll @IntRange(min = 1, max = 99) int pro,
        @ForAll @IntRange(min = 1, max = 5) int dose) {
        Recipe recipe = new Recipe(
            new String[] { "a", "b" },
            new int[] { first, second },
            "oxygen",
            oxy,
            pro,
            "fire_water",
            dose);
        BigInteger scale = BigInteger.ONE.shiftLeft(exponent);
        BigInteger total = scale.multiply(BigInteger.valueOf(first + second));
        Map<String, BigInteger> stock = new LinkedHashMap<>(), bill = new LinkedHashMap<>();
        stock.put("a", scale.multiply(BigInteger.valueOf(first)));
        stock.put("b", scale.multiply(BigInteger.valueOf(second)));
        for (String id : Arrays.asList("oxygen", CriticalChemicalBlends.PROMOTER, "fire_water", "cryotheum", "water"))
            stock.put(id, total);
        java.util.Set<String> registered = new java.util.HashSet<>(Arrays.asList("a", "b", "c"));
        assertNull(CriticalChemicalPayment.plan(recipe, registered, stock, bill));
        assertEquals(5, bill.size());
        assertEquals(
            total,
            bill.get("a")
                .add(bill.get("b")));
        assertFalse(bill.containsKey("cryotheum") || bill.containsKey("water"));
        String[] inputs = recipe.inputs();
        BigInteger hundred = BigInteger.valueOf(100);
        int[] densities = { oxy, pro, dose };
        Problem[] shortages = { Problem.OXIDIZER, Problem.PROMOTER, Problem.SPECIAL };
        for (int i = 0; i < 3; i++) {
            String id = inputs[i + 2];
            BigInteger debit = bill.get(id);
            BigInteger extra = debit.multiply(hundred)
                .subtract(total.multiply(BigInteger.valueOf(densities[i])));
            assertTrue(extra.signum() >= 0 && extra.compareTo(hundred) < 0);
            stock.put(id, debit.subtract(BigInteger.ONE));
            Map<String, BigInteger> failed = new LinkedHashMap<>();
            assertEquals(shortages[i], CriticalChemicalPayment.plan(recipe, registered, stock, failed));
            assertTrue(failed.isEmpty());
            stock.put(id, debit);
        }
        bill.clear();
        stock.put("c", BigInteger.ONE);
        assertEquals(Problem.EXTRA, CriticalChemicalPayment.plan(recipe, registered, stock, bill));
        stock.remove("c");
        stock.put(
            "a",
            stock.get("a")
                .add(BigInteger.ONE));
        assertEquals(Problem.RATIO, CriticalChemicalPayment.plan(recipe, registered, stock, bill));
        assertTrue(bill.isEmpty());
    }
}
