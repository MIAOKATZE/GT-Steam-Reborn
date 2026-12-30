// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.DoubleRange;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

import org.junit.jupiter.api.Test;

/**
 * Pure-Java jqwik golden-oracle, boundary, overflow, catalyst, RNG-tail, and bounded-cache
 * tests for {@link CenterBinomial}, {@link CompiledChainPlan}, and {@link ChainCompiler}.
 * Zero MC/GT {@code <clinit>} dependency.
 */
class CenterCompiledChainGoldenPropertyTest {

    private static final double TICK_EPSILON = 1e-9;

    @Property(tries = 200)
    void compiledChainEvaluationMatchesStepSimulatorAndRngTail(@ForAll @IntRange(min = 1, max = 6) int stepCount,
        @ForAll boolean forwardHandoffDag, @ForAll @IntRange(min = 1, max = 4) int rootUnit,
        @ForAll @IntRange(min = 1, max = 64) int requestedBatches,
        @ForAll @DoubleRange(min = 0.0, max = 0.5) double mineralYieldBonus, @ForAll long seed) {

        Random gen = new Random(seed ^ 0x9E3779B97F4A7C15L);
        long requestedRoots = (long) requestedBatches * rootUnit;
        List<ChainCompiler.StepInput<String, String, String>> steps = new ArrayList<>(stepCount);
        Map<String, Long> availableItems = new LinkedHashMap<>();
        Map<String, Long> availableFluids = new LinkedHashMap<>();

        String rootKey = "item:root_ore";
        availableItems.put(rootKey, requestedRoots * 4L + gen.nextInt(16) + 1L);

        long[] producedMidPerUnit = new long[stepCount];

        for (int i = 0; i < stepCount; i++) {
            long unitInputMultiplier = new long[] { 1L, 2L, 3L, 5L }[gen.nextInt(4)];
            List<CompiledChainPlan.ResourceAmount<String>> itemInputs = new ArrayList<>();
            List<CompiledChainPlan.ResourceAmount<String>> fluidInputs = new ArrayList<>();
            List<CompiledChainPlan.ProbabilisticOutput<String>> itemOutputs = new ArrayList<>();
            List<CompiledChainPlan.ResourceAmount<String>> fluidOutputs = new ArrayList<>();

            if (i == 0) {
                itemInputs.add(new CompiledChainPlan.ResourceAmount<>(rootKey, 1L, false));
            } else {
                int upstream = forwardHandoffDag ? gen.nextInt(i) : (i - 1);
                String upstreamKey = "item:mid_" + upstream;
                long consumePerExec = 1L;
                itemInputs.add(new CompiledChainPlan.ResourceAmount<>(upstreamKey, consumePerExec, false));
                long needed = consumePerExec * unitInputMultiplier;
                if (needed > producedMidPerUnit[upstream]) {
                    addLong(
                        availableItems,
                        upstreamKey,
                        (needed - producedMidPerUnit[upstream]) * requestedBatches + 8L);
                    producedMidPerUnit[upstream] = 0L;
                } else {
                    producedMidPerUnit[upstream] -= needed;
                }
            }

            if (gen.nextBoolean()) {
                String auxItem = "item:aux_" + i;
                long perExec = 1L + gen.nextInt(4);
                itemInputs.add(new CompiledChainPlan.ResourceAmount<>(auxItem, perExec, false));
                addLong(availableItems, auxItem, perExec * unitInputMultiplier * requestedBatches + gen.nextInt(16));
            }

            if (gen.nextBoolean()) {
                String catItem = "item:cat_" + i;
                long catThreshold = gen.nextBoolean() ? 0L : (1L + gen.nextInt(3));
                itemInputs.add(new CompiledChainPlan.ResourceAmount<>(catItem, catThreshold, true));
                availableItems.put(catItem, Math.max(1L, catThreshold));
            }

            if (gen.nextBoolean()) {
                String auxFluid = "fluid:aux_" + i;
                long perExec = 25L * (1 + gen.nextInt(8));
                fluidInputs.add(new CompiledChainPlan.ResourceAmount<>(auxFluid, perExec, false));
                addLong(availableFluids, auxFluid, perExec * unitInputMultiplier * requestedBatches + 500L);
            }

            if (gen.nextBoolean()) {
                String catFluid = "fluid:cat_" + i;
                long catThreshold = gen.nextBoolean() ? 0L : 50L;
                fluidInputs.add(new CompiledChainPlan.ResourceAmount<>(catFluid, catThreshold, true));
                availableFluids.put(catFluid, Math.max(1L, catThreshold) + 50L);
            }

            if (i < stepCount - 1) {
                String midOut = "item:mid_" + i;
                long perExecOut = 1L + gen.nextInt(3);
                itemOutputs.add(new CompiledChainPlan.ProbabilisticOutput<>(midOut, perExecOut, 10_000, false, false));
                producedMidPerUnit[i] = perExecOut * unitInputMultiplier;
            } else {
                String finalOut = forwardHandoffDag ? "item:handoff_final" : "item:linear_final";
                long amount = 1L + gen.nextInt(3);
                itemOutputs.add(new CompiledChainPlan.ProbabilisticOutput<>(finalOut, amount, 10_000, false, false));
            }

            // Include edge chances (0, 1, 5000, 10000) as well as random interior chances.
            int[] edgeChances = { 0, 1, 5000, 10_000 };
            int byproductChanceBp = gen.nextInt(3) == 0 ? edgeChances[gen.nextInt(edgeChances.length)]
                : gen.nextInt(10_001);
            boolean mineralEligible = gen.nextBoolean();
            String byproductKey = "item:byproduct_" + i;
            itemOutputs.add(
                new CompiledChainPlan.ProbabilisticOutput<>(
                    byproductKey,
                    1L + gen.nextInt(2),
                    byproductChanceBp,
                    mineralEligible,
                    true));

            if (gen.nextBoolean()) {
                fluidOutputs
                    .add(new CompiledChainPlan.ResourceAmount<>("fluid:out_" + i, 50L * (1 + gen.nextInt(4)), false));
            }

            boolean billsEnergy = gen.nextBoolean();
            long recipeEut = 32L << gen.nextInt(5);
            long requiredEnergyTierEut = billsEnergy ? recipeEut : 0L;
            double stepTimeTicks = 10.0 + gen.nextInt(200) * 0.5;
            long stepSteamPerExec = 16L * (1 + gen.nextInt(20));
            long stepEnergyPerExec = 32L * (1 + gen.nextInt(64));
            int moduleOrdinal = i % 16;

            steps.add(
                new ChainCompiler.StepInput<>(
                    i,
                    forwardHandoffDag ? (100L + i) : 1L,
                    i % 8,
                    moduleOrdinal,
                    "recipe:step_" + i,
                    true,
                    true,
                    false,
                    false,
                    false,
                    false,
                    false,
                    unitInputMultiplier,
                    itemInputs,
                    fluidInputs,
                    itemOutputs,
                    fluidOutputs,
                    20,
                    recipeEut,
                    billsEnergy,
                    requiredEnergyTierEut,
                    stepTimeTicks,
                    stepSteamPerExec,
                    stepEnergyPerExec));
        }

        ChainCompiler<String, String, String> compiler = new ChainCompiler<>(16);
        CompiledChainPlan.PlanCacheKey<String> key = new CompiledChainPlan.PlanCacheKey<>(
            1L,
            0xCAFEBABEL,
            2,
            1800,
            128L,
            false,
            false,
            false,
            rootKey,
            0,
            0,
            0x1234L);

        CompiledChainPlan<String, String, String> plan = compiler
            .compileAndCache(key, true, rootUnit, steps, Collections.singleton("fluid:boost_steam"));

        assertEquals(CompiledChainPlan.CompileStatus.COMPILED, plan.status());
        assertEquals(CompiledChainPlan.FallbackReason.NONE, plan.fallbackReason());

        Random actualRng = new Random(seed);
        Random expectedRng = new Random(seed);

        CompiledChainPlan.EvaluationResult<String, String> actual = plan.evaluate(
            requestedRoots,
            new LinkedHashMap<>(availableItems),
            new LinkedHashMap<>(availableFluids),
            mineralYieldBonus,
            false,
            actualRng);

        SimOutcome expected = simulateStepByStep(
            steps,
            rootUnit,
            requestedRoots,
            availableItems,
            availableFluids,
            mineralYieldBonus,
            false,
            expectedRng);

        assertOutcomeEquals(expected, actual, "property");
        assertRngTailMatches(expectedRng, actualRng, "property");
    }

    @Test
    void binomialAndMultiplierBoundariesMatchStepSimulatorAndRngTail() {
        int[] batchCounts = { 63, 64, 65, 4095, 4096, 4097 };
        long[] multipliers = { 1L, 2L, 3L, 5L };
        int[] chanceBps = { 0, 1, 5000, 10_000 };
        double[] bonuses = { 0.0, 0.2, 1.35 };

        long seedBase = 0x517CC1B727220A95L;
        int caseId = 0;
        for (int batches : batchCounts) {
            for (long mult : multipliers) {
                for (int bp : chanceBps) {
                    for (double bonus : bonuses) {
                        long seed = seedBase + (++caseId) * 31L;
                        List<ChainCompiler.StepInput<String, String, String>> steps = new ArrayList<>(2);
                        // Step 0: 1 root -> mult mid + 100% mineral-eligible slot BEFORE probabilistic slot
                        List<CompiledChainPlan.ProbabilisticOutput<String>> step0Outs = new ArrayList<>();
                        step0Outs
                            .add(new CompiledChainPlan.ProbabilisticOutput<>("item:mid", mult, 10_000, false, false));
                        step0Outs.add(new CompiledChainPlan.ProbabilisticOutput<>("item:s0_prob", 2L, bp, true, true));
                        steps.add(
                            new ChainCompiler.StepInput<>(
                                0,
                                1L,
                                0,
                                0,
                                "recipe:s0",
                                true,
                                true,
                                false,
                                false,
                                false,
                                false,
                                false,
                                1L,
                                Collections
                                    .singletonList(new CompiledChainPlan.ResourceAmount<>("item:root", 1L, false)),
                                Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
                                step0Outs,
                                Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
                                20,
                                32L,
                                true,
                                32L,
                                20.0,
                                100L,
                                32L));

                        // Step 1: mult executions per root unit, each with probabilistic output
                        List<CompiledChainPlan.ProbabilisticOutput<String>> step1Outs = new ArrayList<>();
                        step1Outs
                            .add(new CompiledChainPlan.ProbabilisticOutput<>("item:final", 1L, 10_000, false, false));
                        step1Outs.add(new CompiledChainPlan.ProbabilisticOutput<>("item:s1_prob", 3L, bp, true, true));
                        steps.add(
                            new ChainCompiler.StepInput<>(
                                1,
                                1L,
                                1,
                                1,
                                "recipe:s1",
                                true,
                                true,
                                false,
                                false,
                                false,
                                false,
                                false,
                                mult,
                                Collections
                                    .singletonList(new CompiledChainPlan.ResourceAmount<>("item:mid", 1L, false)),
                                Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
                                step1Outs,
                                Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
                                20,
                                32L,
                                true,
                                32L,
                                15.0,
                                80L,
                                32L));

                        ChainCompiler<String, String, String> compiler = new ChainCompiler<>(8);
                        CompiledChainPlan.PlanCacheKey<String> key = new CompiledChainPlan.PlanCacheKey<>(
                            1L,
                            caseId,
                            2,
                            1800,
                            128L,
                            false,
                            false,
                            false,
                            "item:root",
                            0,
                            0,
                            0L);
                        CompiledChainPlan<String, String, String> plan = compiler
                            .compileAndCache(key, true, 1L, steps, Collections.<String>emptySet());
                        assertEquals(CompiledChainPlan.CompileStatus.COMPILED, plan.status());

                        Map<String, Long> items = Collections.singletonMap("item:root", (long) batches);
                        Random actualRng = new Random(seed);
                        Random expectedRng = new Random(seed);

                        CompiledChainPlan.EvaluationResult<String, String> actual = plan
                            .evaluate(batches, items, Collections.<String, Long>emptyMap(), bonus, false, actualRng);
                        SimOutcome expected = simulateStepByStep(
                            steps,
                            1L,
                            batches,
                            items,
                            Collections.<String, Long>emptyMap(),
                            bonus,
                            false,
                            expectedRng);

                        String label = "batches=" + batches + ",mult=" + mult + ",bp=" + bp + ",bonus=" + bonus;
                        assertOutcomeEquals(expected, actual, label);
                        assertRngTailMatches(expectedRng, actualRng, label);
                    }
                }
            }
        }
    }

    @Test
    void zeroAmountVsNAmountCatalystThresholdsAndConflicts() {
        // 1. 0-amount catalyst requires >= 1; N-amount catalyst requires >= N.
        List<CompiledChainPlan.ResourceAmount<String>> itemInputs = new ArrayList<>();
        itemInputs.add(new CompiledChainPlan.ResourceAmount<>("item:root", 1L, false));
        itemInputs.add(new CompiledChainPlan.ResourceAmount<>("item:cat_zero", 0L, true));
        itemInputs.add(new CompiledChainPlan.ResourceAmount<>("item:cat_five", 5L, true));

        List<CompiledChainPlan.ResourceAmount<String>> fluidInputs = new ArrayList<>();
        fluidInputs.add(new CompiledChainPlan.ResourceAmount<>("fluid:cat_zero", 0L, true));
        fluidInputs.add(new CompiledChainPlan.ResourceAmount<>("fluid:cat_hundred", 100L, true));

        ChainCompiler.StepInput<String, String, String> step = new ChainCompiler.StepInput<>(
            0,
            1L,
            0,
            0,
            "recipe:cat_threshold",
            true,
            true,
            false,
            false,
            false,
            false,
            false,
            1L,
            itemInputs,
            fluidInputs,
            Collections
                .singletonList(new CompiledChainPlan.ProbabilisticOutput<>("item:out", 1L, 10_000, false, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            20,
            32L,
            true,
            32L,
            20.0,
            100L,
            32L);

        ChainCompiler<String, String, String> compiler = new ChainCompiler<>(8);
        CompiledChainPlan.PlanCacheKey<String> key = new CompiledChainPlan.PlanCacheKey<>(
            1L,
            101L,
            1,
            900,
            128L,
            false,
            false,
            false,
            "item:root",
            0,
            0,
            0L);
        CompiledChainPlan<String, String, String> plan = compiler
            .compileAndCache(key, true, 1L, Collections.singletonList(step), Collections.<String>emptySet());
        assertEquals(CompiledChainPlan.CompileStatus.COMPILED, plan.status());

        // 0-amount catalyst with 0 stock -> STOCK_CONTENTION
        Map<String, Long> items = new LinkedHashMap<>();
        items.put("item:root", 10L);
        items.put("item:cat_zero", 0L);
        items.put("item:cat_five", 5L);
        Map<String, Long> fluids = new LinkedHashMap<>();
        fluids.put("fluid:cat_zero", 1L);
        fluids.put("fluid:cat_hundred", 100L);
        CompiledChainPlan.PreflightPlan<String, String> p0 = plan.preflight(10L, items, fluids, false);
        assertFalse(p0.ok);
        assertEquals(CompiledChainPlan.FallbackReason.STOCK_CONTENTION, p0.fallbackReason);

        // N-amount item catalyst with N-1 stock -> STOCK_CONTENTION
        items.put("item:cat_zero", 1L);
        items.put("item:cat_five", 4L);
        CompiledChainPlan.PreflightPlan<String, String> p1 = plan.preflight(10L, items, fluids, false);
        assertFalse(p1.ok);
        assertEquals(CompiledChainPlan.FallbackReason.STOCK_CONTENTION, p1.fallbackReason);

        // N-amount fluid catalyst with N-1 stock -> STOCK_CONTENTION
        items.put("item:cat_five", 5L);
        fluids.put("fluid:cat_hundred", 99L);
        CompiledChainPlan.PreflightPlan<String, String> p2 = plan.preflight(10L, items, fluids, false);
        assertFalse(p2.ok);
        assertEquals(CompiledChainPlan.FallbackReason.STOCK_CONTENTION, p2.fallbackReason);

        // Exact thresholds (1, 5, 1, 100) -> succeeds without consuming catalysts
        fluids.put("fluid:cat_hundred", 100L);
        CompiledChainPlan.PreflightPlan<String, String> p3 = plan.preflight(10L, items, fluids, false);
        assertTrue(p3.ok);
        assertEquals(10L, p3.executedRoots);
        assertFalse(p3.consumedItems.containsKey("item:cat_zero"));
        assertFalse(p3.consumedItems.containsKey("item:cat_five"));
        assertFalse(p3.consumedFluids.containsKey("fluid:cat_zero"));
        assertFalse(p3.consumedFluids.containsKey("fluid:cat_hundred"));

        // 2. Catalyst + consumable ambiguity must be rejected with INTERMEDIATE_AUX_CONFLICT.
        List<CompiledChainPlan.ResourceAmount<String>> ambiguousInputs = new ArrayList<>();
        ambiguousInputs.add(new CompiledChainPlan.ResourceAmount<>("item:root", 1L, false));
        ambiguousInputs.add(new CompiledChainPlan.ResourceAmount<>("item:dual", 1L, true));
        ambiguousInputs.add(new CompiledChainPlan.ResourceAmount<>("item:dual", 1L, false));
        ChainCompiler.StepInput<String, String, String> ambiguousStep = new ChainCompiler.StepInput<>(
            0,
            1L,
            0,
            0,
            "recipe:dual_cat",
            true,
            true,
            false,
            false,
            false,
            false,
            false,
            1L,
            ambiguousInputs,
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            Collections
                .singletonList(new CompiledChainPlan.ProbabilisticOutput<>("item:out", 1L, 10_000, false, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            20,
            32L,
            true,
            32L,
            20.0,
            100L,
            32L);
        CompiledChainPlan.PlanCacheKey<String> ambKey = new CompiledChainPlan.PlanCacheKey<>(
            1L,
            102L,
            1,
            900,
            128L,
            false,
            false,
            false,
            "item:root",
            0,
            0,
            1L);
        CompiledChainPlan<String, String, String> ambPlan = compiler.compileAndCache(
            ambKey,
            true,
            1L,
            Collections.singletonList(ambiguousStep),
            Collections.<String>emptySet());
        assertEquals(CompiledChainPlan.CompileStatus.INTERPRETER_ONLY, ambPlan.status());
        assertEquals(CompiledChainPlan.FallbackReason.INTERMEDIATE_AUX_CONFLICT, ambPlan.fallbackReason());
        assertTrue(
            ambPlan.fallbackReason()
                .isStaticUncompilable());
    }

    @Test
    void arithmeticOverflowAtCompileAndPreflightNeverMutatesRng() {
        ChainCompiler<String, String, String> compiler = new ChainCompiler<>(8);
        CompiledChainPlan.PlanCacheKey<String> compileOverflowKey = new CompiledChainPlan.PlanCacheKey<>(
            1L,
            201L,
            1,
            900,
            128L,
            false,
            false,
            false,
            "item:root",
            0,
            0,
            0L);
        // Compile-time overflow: unitInputMultiplier * amount > Long.MAX_VALUE
        ChainCompiler.StepInput<String, String, String> overflowStep = new ChainCompiler.StepInput<>(
            0,
            1L,
            0,
            0,
            "recipe:overflow_compile",
            true,
            true,
            false,
            false,
            false,
            false,
            false,
            Long.MAX_VALUE / 2L,
            Collections.singletonList(new CompiledChainPlan.ResourceAmount<>("item:root", 4L, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            Collections
                .singletonList(new CompiledChainPlan.ProbabilisticOutput<>("item:out", 1L, 10_000, false, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            20,
            32L,
            true,
            32L,
            20.0,
            100L,
            32L);
        CompiledChainPlan<String, String, String> compileOverflow = compiler.compileAndCache(
            compileOverflowKey,
            true,
            1L,
            Collections.singletonList(overflowStep),
            Collections.<String>emptySet());
        assertEquals(CompiledChainPlan.CompileStatus.INTERPRETER_ONLY, compileOverflow.status());
        assertEquals(CompiledChainPlan.FallbackReason.ARITHMETIC_OVERFLOW, compileOverflow.fallbackReason());
        assertEquals(1L, compiler.fallbackCount(CompiledChainPlan.FallbackReason.ARITHMETIC_OVERFLOW));

        // Runtime preflight overflow: compiles cleanly for 1 rootUnit, overflows at large requestedRoots.
        CompiledChainPlan.PlanCacheKey<String> runtimeOverflowKey = new CompiledChainPlan.PlanCacheKey<>(
            1L,
            202L,
            1,
            900,
            128L,
            false,
            false,
            false,
            "item:root",
            0,
            0,
            1L);
        ChainCompiler.StepInput<String, String, String> hugeOutStep = new ChainCompiler.StepInput<>(
            0,
            1L,
            0,
            0,
            "recipe:overflow_runtime",
            true,
            true,
            false,
            false,
            false,
            false,
            false,
            1L,
            Collections.singletonList(new CompiledChainPlan.ResourceAmount<>("item:root", 1L, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            Collections.singletonList(
                new CompiledChainPlan.ProbabilisticOutput<>("item:prob_huge", Long.MAX_VALUE / 4L, 5000, false, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            20,
            32L,
            true,
            32L,
            20.0,
            100L,
            32L);
        CompiledChainPlan<String, String, String> plan = compiler.compileAndCache(
            runtimeOverflowKey,
            true,
            1L,
            Collections.singletonList(hugeOutStep),
            Collections.<String>emptySet());
        assertEquals(CompiledChainPlan.CompileStatus.COMPILED, plan.status());

        Random rng = new Random(12345L);
        Random untouched = new Random(12345L);
        CompiledChainPlan.EvaluationResult<String, String> res = plan.evaluate(
            10L,
            Collections.singletonMap("item:root", 10L),
            Collections.<String, Long>emptyMap(),
            0.0,
            false,
            rng);
        assertFalse(res.usedCompiledPlan);
        assertEquals(CompiledChainPlan.FallbackReason.ARITHMETIC_OVERFLOW, res.fallbackReason);
        assertRngTailMatches(untouched, rng, "preflight overflow must not consume RNG");
    }

    @Test
    void stockContentionTwoOneTwoRecoversImmediatelyWithoutNegativeCaching() {
        ChainCompiler<String, String, String> compiler = new ChainCompiler<>(8);
        CompiledChainPlan.PlanCacheKey<String> key = new CompiledChainPlan.PlanCacheKey<>(
            1L,
            303L,
            1,
            900,
            128L,
            false,
            false,
            false,
            "item:root",
            0,
            0,
            0L);
        ChainCompiler.StepInput<String, String, String> step = new ChainCompiler.StepInput<>(
            0,
            1L,
            0,
            0,
            "recipe:stock_212",
            true,
            true,
            false,
            false,
            false,
            false,
            false,
            1L,
            Collections.singletonList(new CompiledChainPlan.ResourceAmount<>("item:root", 2L, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            Collections.singletonList(new CompiledChainPlan.ProbabilisticOutput<>("item:out", 1L, 5000, false, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            20,
            32L,
            true,
            32L,
            20.0,
            100L,
            32L);
        CompiledChainPlan<String, String, String> plan = compiler
            .compileAndCache(key, true, 2L, Collections.singletonList(step), Collections.<String>emptySet());
        assertEquals(CompiledChainPlan.CompileStatus.COMPILED, plan.status());

        // Batch 1: stock = 2 -> succeeds
        CompiledChainPlan<String, String, String> hit1 = compiler.getIfValid(key, 1L, 303L, s -> true);
        assertNotNull(hit1);
        CompiledChainPlan.EvaluationResult<String, String> r1 = hit1.evaluate(
            2L,
            Collections.singletonMap("item:root", 2L),
            Collections.<String, Long>emptyMap(),
            0.0,
            false,
            new Random(1L));
        assertTrue(r1.usedCompiledPlan);
        assertEquals(2L, r1.executedRoots);
        compiler.recordApplied();

        // Batch 2: stock = 1 -> STOCK_CONTENTION, RNG untouched, plan NOT evicted or negative-cached
        CompiledChainPlan<String, String, String> hit2 = compiler.getIfValid(key, 1L, 303L, s -> true);
        assertNotNull(hit2);
        Random rng2 = new Random(2L);
        Random untouched2 = new Random(2L);
        CompiledChainPlan.PreflightPlan<String, String> pre2 = hit2
            .preflight(2L, Collections.singletonMap("item:root", 1L), Collections.<String, Long>emptyMap(), false);
        assertFalse(pre2.ok);
        assertEquals(CompiledChainPlan.FallbackReason.STOCK_CONTENTION, pre2.fallbackReason);
        assertFalse(pre2.fallbackReason.isStaticUncompilable());
        compiler.recordFallback(pre2.fallbackReason);
        assertRngTailMatches(untouched2, rng2, "contended preflight must not touch RNG");

        // Batch 3: stock = 2 -> immediate recovery on cached compiled plan
        CompiledChainPlan<String, String, String> hit3 = compiler.getIfValid(key, 1L, 303L, s -> true);
        assertNotNull(hit3);
        assertEquals(CompiledChainPlan.CompileStatus.COMPILED, hit3.status());
        CompiledChainPlan.EvaluationResult<String, String> r3 = hit3.evaluate(
            2L,
            Collections.singletonMap("item:root", 2L),
            Collections.<String, Long>emptyMap(),
            0.0,
            false,
            new Random(3L));
        assertTrue(r3.usedCompiledPlan);
        assertEquals(2L, r3.executedRoots);
        compiler.recordApplied();

        assertEquals(3L, compiler.cacheLookups());
        assertEquals(3L, compiler.cacheHits());
        assertEquals(2L, compiler.appliedPlans());
        assertEquals(0L, compiler.negativeCacheHits());
        assertEquals(1L, compiler.fallbackCount(CompiledChainPlan.FallbackReason.STOCK_CONTENTION));
    }

    @Property(tries = 200)
    void dynamicBoundaryViolationsForceInterpreterOnlyWithExactFallbackReason(
        @ForAll @IntRange(min = 0, max = 9) int violationMode,
        @ForAll @IntRange(min = 1, max = 4) int trailingValidSteps) {

        ChainCompiler<String, String, String> compiler = new ChainCompiler<>(16);
        CompiledChainPlan.PlanCacheKey<String> key = new CompiledChainPlan.PlanCacheKey<>(
            1L,
            100L + violationMode,
            1,
            900,
            128L,
            false,
            false,
            false,
            "item:root",
            0,
            0,
            7L);

        Set<String> boostFluids = Collections.singleton("fluid:boost_water");
        boolean dagValid = (violationMode != 0);
        List<ChainCompiler.StepInput<String, String, String>> steps = new ArrayList<>();
        CompiledChainPlan.FallbackReason expectedReason;

        switch (violationMode) {
            case 0:
                expectedReason = CompiledChainPlan.FallbackReason.CYCLIC_GRAPH;
                steps.add(validLinearStep(0, "item:root", "item:out_0"));
                break;
            case 1:
                expectedReason = CompiledChainPlan.FallbackReason.NON_ORDINARY_BACKEND;
                steps.add(stepWithFlags(0, false, true, false, false, false, false, false));
                break;
            case 2:
                expectedReason = CompiledChainPlan.FallbackReason.NON_BUFFERABLE_RECIPE;
                steps.add(stepWithFlags(0, true, false, false, false, false, false, false));
                break;
            case 3:
                expectedReason = CompiledChainPlan.FallbackReason.MULTI_SLOT_COMPETITION;
                steps.add(stepWithFlags(0, true, true, true, false, false, false, false));
                break;
            case 4:
                expectedReason = CompiledChainPlan.FallbackReason.NON_STANDARD_CATALYST;
                steps.add(stepWithFlags(0, true, true, false, true, false, false, false));
                break;
            case 5:
                expectedReason = CompiledChainPlan.FallbackReason.SEEKING_ENTRY_DYNAMIC;
                steps.add(stepWithFlags(0, true, true, false, false, false, true, false));
                break;
            case 6:
                expectedReason = CompiledChainPlan.FallbackReason.DYNAMIC_HANDOFF_BRANCH;
                steps.add(stepWithFlags(0, true, true, false, false, false, false, true));
                break;
            case 7:
                expectedReason = CompiledChainPlan.FallbackReason.BOOST_FLUID_CONFLICT;
                steps.add(
                    new ChainCompiler.StepInput<>(
                        0,
                        1L,
                        0,
                        0,
                        "recipe:boost_conflict",
                        true,
                        true,
                        false,
                        false,
                        false,
                        false,
                        false,
                        1L,
                        Collections.singletonList(new CompiledChainPlan.ResourceAmount<>("item:root", 1L, false)),
                        Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
                        Collections.singletonList(
                            new CompiledChainPlan.ProbabilisticOutput<>("item:out", 1L, 10_000, false, false)),
                        Collections
                            .singletonList(new CompiledChainPlan.ResourceAmount<>("fluid:boost_water", 100L, false)),
                        20,
                        32L,
                        true,
                        32L,
                        20.0,
                        100L,
                        32L));
                break;
            case 8:
                expectedReason = CompiledChainPlan.FallbackReason.INTERMEDIATE_AUX_CONFLICT;
                List<CompiledChainPlan.ResourceAmount<String>> step0Inputs = new ArrayList<>();
                step0Inputs.add(new CompiledChainPlan.ResourceAmount<>("item:root", 1L, false));
                step0Inputs.add(new CompiledChainPlan.ResourceAmount<>("item:shared_aux", 1L, false));
                steps.add(
                    new ChainCompiler.StepInput<>(
                        0,
                        1L,
                        0,
                        0,
                        "recipe:aux_consumer",
                        true,
                        true,
                        false,
                        false,
                        false,
                        false,
                        false,
                        1L,
                        step0Inputs,
                        Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
                        Collections.singletonList(
                            new CompiledChainPlan.ProbabilisticOutput<>("item:mid_0", 1L, 10_000, false, false)),
                        Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
                        20,
                        32L,
                        true,
                        32L,
                        20.0,
                        100L,
                        32L));
                steps.add(
                    new ChainCompiler.StepInput<>(
                        1,
                        1L,
                        1,
                        1,
                        "recipe:aux_producer",
                        true,
                        true,
                        false,
                        false,
                        false,
                        false,
                        false,
                        1L,
                        Collections.singletonList(new CompiledChainPlan.ResourceAmount<>("item:mid_0", 1L, false)),
                        Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
                        Collections.singletonList(
                            new CompiledChainPlan.ProbabilisticOutput<>("item:shared_aux", 1L, 10_000, false, false)),
                        Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
                        20,
                        32L,
                        true,
                        32L,
                        20.0,
                        100L,
                        32L));
                break;
            default:
                expectedReason = CompiledChainPlan.FallbackReason.EMPTY_CHAIN;
                break;
        }

        if (violationMode >= 1 && violationMode <= 6 && trailingValidSteps > 1) {
            steps.add(validLinearStep(1, "item:mid_0", "item:final"));
        }

        CompiledChainPlan<String, String, String> plan = compiler
            .compileAndCache(key, dagValid, 1L, steps, boostFluids);

        assertEquals(CompiledChainPlan.CompileStatus.INTERPRETER_ONLY, plan.status());
        assertEquals(expectedReason, plan.fallbackReason(), "FallbackReason mismatch for mode " + violationMode);
        assertEquals(expectedReason, compiler.lastFallbackReason());
        assertEquals(1L, compiler.interpreterFallbacks());
        assertEquals(1L, compiler.fallbackCount(expectedReason));

        // Static uncompilable reason is negative-cached and increments negativeCacheHits on subsequent lookup.
        CompiledChainPlan<String, String, String> cached = compiler
            .getIfValid(key, 1L, 100L + violationMode, s -> true);
        assertNotNull(cached);
        assertEquals(CompiledChainPlan.CompileStatus.INTERPRETER_ONLY, cached.status());
        assertEquals(1L, compiler.negativeCacheHits());
    }

    @Property(tries = 200)
    void epochAndKeyFieldMutationsNeverReturnStaleCachedPlan(@ForAll @LongRange(min = 1, max = 10_000) long epoch,
        @ForAll long fingerprint, @ForAll @IntRange(min = 0, max = 8) int tier,
        @ForAll @IntRange(min = 300, max = 9000) int heat, @ForAll @LongRange(min = 32, max = 524_288) long voltage,
        @ForAll long auxSignature, @ForAll @IntRange(min = 0, max = 5) int mutatedField) {

        ChainCompiler<String, String, String> compiler = new ChainCompiler<>(16);
        CompiledChainPlan.PlanCacheKey<String> originalKey = new CompiledChainPlan.PlanCacheKey<>(
            epoch,
            fingerprint,
            tier,
            heat,
            voltage,
            false,
            false,
            false,
            "item:root",
            0,
            0,
            auxSignature);

        List<ChainCompiler.StepInput<String, String, String>> steps = Collections
            .singletonList(validLinearStep(0, "item:root", "item:out"));
        CompiledChainPlan<String, String, String> compiled = compiler
            .compileAndCache(originalKey, true, 1L, steps, Collections.<String>emptySet());
        assertEquals(CompiledChainPlan.CompileStatus.COMPILED, compiled.status());

        CompiledChainPlan<String, String, String> hit = compiler
            .getIfValid(originalKey, epoch, fingerprint, step -> true);
        assertNotNull(hit);
        assertEquals(1L, compiler.compiledHits());

        long lookupEpoch = epoch;
        long lookupFingerprint = fingerprint;
        CompiledChainPlan.PlanCacheKey<String> mutatedKey;
        switch (mutatedField) {
            case 0:
                lookupEpoch = epoch + 1L;
                mutatedKey = new CompiledChainPlan.PlanCacheKey<>(
                    lookupEpoch,
                    fingerprint,
                    tier,
                    heat,
                    voltage,
                    false,
                    false,
                    false,
                    "item:root",
                    0,
                    0,
                    auxSignature);
                break;
            case 1:
                lookupFingerprint = fingerprint ^ 1L;
                mutatedKey = new CompiledChainPlan.PlanCacheKey<>(
                    epoch,
                    lookupFingerprint,
                    tier,
                    heat,
                    voltage,
                    false,
                    false,
                    false,
                    "item:root",
                    0,
                    0,
                    auxSignature);
                break;
            case 2:
                mutatedKey = new CompiledChainPlan.PlanCacheKey<>(
                    epoch,
                    fingerprint,
                    tier + 1,
                    heat,
                    voltage,
                    false,
                    false,
                    false,
                    "item:root",
                    0,
                    0,
                    auxSignature);
                break;
            case 3:
                mutatedKey = new CompiledChainPlan.PlanCacheKey<>(
                    epoch,
                    fingerprint,
                    tier,
                    heat + 100,
                    voltage,
                    false,
                    false,
                    false,
                    "item:root",
                    0,
                    0,
                    auxSignature);
                break;
            case 4:
                mutatedKey = new CompiledChainPlan.PlanCacheKey<>(
                    epoch,
                    fingerprint,
                    tier,
                    heat,
                    voltage + 32L,
                    false,
                    false,
                    false,
                    "item:root",
                    0,
                    0,
                    auxSignature);
                break;
            default:
                mutatedKey = new CompiledChainPlan.PlanCacheKey<>(
                    epoch,
                    fingerprint,
                    tier,
                    heat,
                    voltage,
                    false,
                    false,
                    false,
                    "item:root",
                    0,
                    0,
                    auxSignature ^ 1L);
                break;
        }

        assertNull(
            compiler.getIfValid(mutatedKey, lookupEpoch, lookupFingerprint, step -> true),
            "Mutated key must never hit stale plan");

        compiler.compileAndCache(originalKey, true, 1L, steps, Collections.<String>emptySet());
        assertNull(compiler.getIfValid(originalKey, epoch, fingerprint ^ 0x55L, step -> true));
        assertEquals(0, compiler.cacheSize());

        compiler.compileAndCache(originalKey, true, 1L, steps, Collections.<String>emptySet());
        assertEquals(1, compiler.cacheSize());
        compiler.invalidateOnEpoch(epoch + 1L);
        assertEquals(0, compiler.cacheSize(), "invalidateOnEpoch must clear cache immediately");
        assertNull(compiler.getIfValid(originalKey, epoch + 1L, fingerprint, step -> true));
    }

    @Property(tries = 200)
    void secondaryStepLivenessFailureEvictsCachedPlanImmediately(@ForAll @IntRange(min = 1, max = 6) int stepCount,
        @ForAll @IntRange(min = 0, max = 5) int rawFailIdx) {

        int failIdx = rawFailIdx % stepCount;
        List<ChainCompiler.StepInput<String, String, String>> steps = new ArrayList<>(stepCount);
        for (int i = 0; i < stepCount; i++) {
            String inKey = (i == 0) ? "item:root" : ("item:mid_" + (i - 1));
            String outKey = (i == stepCount - 1) ? "item:final" : ("item:mid_" + i);
            steps.add(validLinearStep(i, inKey, outKey));
        }

        ChainCompiler<String, String, String> compiler = new ChainCompiler<>(16);
        CompiledChainPlan.PlanCacheKey<String> key = new CompiledChainPlan.PlanCacheKey<>(
            1L,
            42L,
            2,
            1800,
            128L,
            false,
            false,
            false,
            "item:root",
            0,
            0,
            0L);

        CompiledChainPlan<String, String, String> compiled = compiler
            .compileAndCache(key, true, 1L, steps, Collections.<String>emptySet());
        assertEquals(CompiledChainPlan.CompileStatus.COMPILED, compiled.status());
        assertEquals(1, compiler.cacheSize());

        String failingRecipeRef = "recipe:valid_" + failIdx;
        CompiledChainPlan<String, String, String> result = compiler
            .getIfValid(key, 1L, 42L, step -> !failingRecipeRef.equals(step.recipeRef));

        assertNull(result, "Failing liveness check on step " + failIdx + " must reject cached plan");
        assertEquals(0, compiler.cacheSize(), "Failed liveness check must evict the plan from cache");
        assertNull(compiler.getIfValid(key, 1L, 42L, step -> true), "Evicted plan must remain absent");
    }

    @Property(tries = 200)
    void boundedLruCacheNeverExceedsCapacityAndTracksExactEvictions(@ForAll @IntRange(min = 1, max = 24) int maxEntries,
        @ForAll @IntRange(min = 1, max = 48) int extraInsertions) {

        ChainCompiler<String, String, String> compiler = new ChainCompiler<>(maxEntries);
        int totalInserted = maxEntries + extraInsertions;
        List<ChainCompiler.StepInput<String, String, String>> steps = Collections
            .singletonList(validLinearStep(0, "item:root", "item:out"));

        for (int i = 0; i < totalInserted; i++) {
            CompiledChainPlan.PlanCacheKey<String> key = new CompiledChainPlan.PlanCacheKey<>(
                1L,
                1000L + i,
                1,
                900,
                128L,
                false,
                false,
                false,
                "item:root_" + i,
                0,
                0,
                i);
            CompiledChainPlan<String, String, String> plan = compiler
                .compileAndCache(key, true, 1L, steps, Collections.<String>emptySet());
            assertEquals(CompiledChainPlan.CompileStatus.COMPILED, plan.status());
            assertTrue(compiler.cacheSize() <= maxEntries, "Cache size must never exceed maxEntries");
        }

        assertEquals(maxEntries, compiler.cacheSize());
        assertEquals((long) (totalInserted - maxEntries), compiler.evictions());
    }

    // -------------------------------------------------------------------------
    // Independent Step-by-Step Simulator & Helpers
    // -------------------------------------------------------------------------

    private static void assertOutcomeEquals(SimOutcome expected,
        CompiledChainPlan.EvaluationResult<String, String> actual, String context) {
        assertTrue(actual.usedCompiledPlan, context + ": expected compiled plan");
        assertEquals(CompiledChainPlan.FallbackReason.NONE, actual.fallbackReason, context);
        assertEquals(expected.executedRoots, actual.executedRoots, context + ": executedRoots mismatch");
        assertEquals(expected.consumedItems, actual.consumedItems, context + ": consumedItems mismatch");
        assertEquals(expected.consumedFluids, actual.consumedFluids, context + ": consumedFluids mismatch");
        assertEquals(expected.outputs, actual.outputs, context + ": outputs mismatch");
        assertEquals(expected.bonuses, actual.bonuses, context + ": bonuses mismatch");
        assertEquals(expected.outputFluids, actual.outputFluids, context + ": outputFluids mismatch");
        assertEquals(expected.totalPathTicks, actual.totalPathTicks, TICK_EPSILON, context + ": totalPathTicks");
        assertEquals(expected.workSteam, actual.workSteam, context + ": workSteam mismatch");
        assertEquals(expected.recipeEnergy, actual.recipeEnergy, context + ": recipeEnergy mismatch");
        assertEquals(expected.maxRequiredEut, actual.maxRequiredEut, context + ": maxRequiredEut mismatch");
        assertEquals(expected.usedModuleMask, actual.usedModuleMask, context + ": usedModuleMask mismatch");
    }

    private static void assertRngTailMatches(Random expected, Random actual, String context) {
        assertEquals(expected.nextLong(), actual.nextLong(), context + ": RNG tail nextLong mismatch");
        assertEquals(
            Double.doubleToRawLongBits(expected.nextGaussian()),
            Double.doubleToRawLongBits(actual.nextGaussian()),
            context + ": RNG tail nextGaussian(1) mismatch");
        assertEquals(
            Double.doubleToRawLongBits(expected.nextDouble()),
            Double.doubleToRawLongBits(actual.nextDouble()),
            context + ": RNG tail nextDouble mismatch");
        assertEquals(
            Double.doubleToRawLongBits(expected.nextGaussian()),
            Double.doubleToRawLongBits(actual.nextGaussian()),
            context + ": RNG tail nextGaussian(2) mismatch");
    }

    private static ChainCompiler.StepInput<String, String, String> validLinearStep(int idx, String inKey,
        String outKey) {
        return new ChainCompiler.StepInput<>(
            idx,
            1L,
            idx % 8,
            idx % 16,
            "recipe:valid_" + idx,
            true,
            true,
            false,
            false,
            false,
            false,
            false,
            1L,
            Collections.singletonList(new CompiledChainPlan.ResourceAmount<>(inKey, 1L, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            Collections.singletonList(new CompiledChainPlan.ProbabilisticOutput<>(outKey, 1L, 10_000, false, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            20,
            32L,
            true,
            32L,
            20.0,
            100L,
            32L);
    }

    private static ChainCompiler.StepInput<String, String, String> stepWithFlags(int idx, boolean ordinaryBackend,
        boolean bufferableRecipe, boolean multiSlotCompetition, boolean nonStandardCatalyst,
        boolean non100PercentInputChance, boolean seekingEntryDynamic, boolean dynamicHandoffBranch) {
        return new ChainCompiler.StepInput<>(
            idx,
            1L,
            0,
            0,
            "recipe:flag_" + idx,
            ordinaryBackend,
            bufferableRecipe,
            multiSlotCompetition,
            nonStandardCatalyst,
            non100PercentInputChance,
            seekingEntryDynamic,
            dynamicHandoffBranch,
            1L,
            Collections.singletonList(new CompiledChainPlan.ResourceAmount<>("item:root", 1L, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            Collections
                .singletonList(new CompiledChainPlan.ProbabilisticOutput<>("item:mid_0", 1L, 10_000, false, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            20,
            32L,
            true,
            32L,
            20.0,
            100L,
            32L);
    }

    private static void addLong(Map<String, Long> map, String key, long delta) {
        if (delta <= 0L) return;
        Long prev = map.get(key);
        map.put(key, prev == null ? delta : Math.addExact(prev, delta));
    }

    /**
     * Independent step-by-step live-inventory simulator: binary-searches the maximum affordable
     * batch count via direct step-by-step dry runs, then executes each step in order against live
     * external and intermediate stocks while drawing RNG in exact step/slot order.
     */
    private static SimOutcome simulateStepByStep(List<ChainCompiler.StepInput<String, String, String>> steps,
        long rootUnit, long requestedRoots, Map<String, Long> availableItems, Map<String, Long> availableFluids,
        double mineralYieldBonus, boolean ignoreFluids, Random rng) {

        long hi = requestedRoots / rootUnit;
        if (hi <= 0L) {
            return SimOutcome.contended();
        }
        long lo = 0L;
        while (lo < hi) {
            long mid = (lo + hi + 1L) >>> 1;
            if (canExecuteBatches(steps, mid, availableItems, availableFluids, ignoreFluids)) {
                lo = mid;
            } else {
                hi = mid - 1L;
            }
        }
        if (lo <= 0L) {
            return SimOutcome.contended();
        }
        long batches = lo;

        Map<String, Long> externalItems = new LinkedHashMap<>(availableItems);
        Map<String, Long> externalFluids = new LinkedHashMap<>(availableFluids);
        Map<String, Long> internalItems = new LinkedHashMap<>();
        Map<String, Long> internalFluids = new LinkedHashMap<>();
        Map<String, Long> consumedItems = new LinkedHashMap<>();
        Map<String, Long> consumedFluids = new LinkedHashMap<>();
        Map<String, Long> probOutputs = new LinkedHashMap<>();
        Map<String, Long> bonuses = new LinkedHashMap<>();

        double totalPathTicks = 0.0;
        long workSteam = 0L;
        long recipeEnergy = 0L;
        long maxRequiredEut = 0L;
        int usedModuleMask = 0;
        double effectiveBonus = Math.max(0.0, mineralYieldBonus);

        for (ChainCompiler.StepInput<String, String, String> step : steps) {
            long stepExecs = Math.multiplyExact(batches, step.unitInputMultiplier);

            for (CompiledChainPlan.ResourceAmount<String> in : step.itemInputs) {
                if (in.catalyst || in.amount <= 0L) continue;
                long need = Math.multiplyExact(in.amount, stepExecs);
                long fromInternal = Math.min(internalItems.getOrDefault(in.key, 0L), need);
                if (fromInternal > 0L) {
                    long rem = internalItems.get(in.key) - fromInternal;
                    if (rem == 0L) internalItems.remove(in.key);
                    else internalItems.put(in.key, rem);
                }
                long fromExternal = need - fromInternal;
                if (fromExternal > 0L) {
                    externalItems.put(in.key, externalItems.getOrDefault(in.key, 0L) - fromExternal);
                    addLong(consumedItems, in.key, fromExternal);
                }
            }

            if (!ignoreFluids) {
                for (CompiledChainPlan.ResourceAmount<String> fin : step.fluidInputs) {
                    if (fin.catalyst || fin.amount <= 0L) continue;
                    long need = Math.multiplyExact(fin.amount, stepExecs);
                    long fromInternal = Math.min(internalFluids.getOrDefault(fin.key, 0L), need);
                    if (fromInternal > 0L) {
                        long rem = internalFluids.get(fin.key) - fromInternal;
                        if (rem == 0L) internalFluids.remove(fin.key);
                        else internalFluids.put(fin.key, rem);
                    }
                    long fromExternal = need - fromInternal;
                    if (fromExternal > 0L) {
                        externalFluids.put(fin.key, externalFluids.getOrDefault(fin.key, 0L) - fromExternal);
                        addLong(consumedFluids, fin.key, fromExternal);
                    }
                }
            }

            for (CompiledChainPlan.ProbabilisticOutput<String> out : step.itemOutputs) {
                if (out.amountPerTrial <= 0L || out.chanceBasisPoints <= 0) continue;
                if (out.chanceBasisPoints >= 10_000 && !out.mineralYieldEligible && !out.bonusSlot) {
                    long qty = Math
                        .multiplyExact(Math.multiplyExact(out.amountPerTrial, out.trialsPerRootUnit), stepExecs);
                    addLong(internalItems, out.key, qty);
                } else {
                    long totalTrials = Math.multiplyExact(stepExecs, out.trialsPerRootUnit);
                    double chance = out.chanceBasisPoints / 10000.0;
                    long ordinaryTrials = CenterBinomial.samplePlannerLong(rng, totalTrials, chance);
                    long ordinaryAmount = Math.multiplyExact(ordinaryTrials, out.amountPerTrial);
                    if (ordinaryAmount > 0L) {
                        addLong(probOutputs, out.key, ordinaryAmount);
                    }
                    if (effectiveBonus > 0.0 && out.mineralYieldEligible) {
                        long extraAmount = 0L;
                        if (chance > 0.0 && chance < 1.0) {
                            long remainingTrials = totalTrials - ordinaryTrials;
                            if (remainingTrials > 0L) {
                                double bonusProb = Math.min(1.0 - chance, chance * effectiveBonus) / (1.0 - chance);
                                long extraTrials = CenterBinomial.samplePlannerLong(rng, remainingTrials, bonusProb);
                                extraAmount = Math.multiplyExact(extraTrials, out.amountPerTrial);
                            }
                        } else if (chance >= 1.0 && ordinaryAmount > 0L) {
                            long guaranteedMult = (long) Math.floor(effectiveBonus);
                            double fractional = effectiveBonus - guaranteedMult;
                            long guaranteedExtra = Math.multiplyExact(ordinaryAmount, guaranteedMult);
                            long sampledExtra = fractional > 0.0
                                ? CenterBinomial.samplePlannerLong(rng, ordinaryAmount, fractional)
                                : 0L;
                            extraAmount = Math.addExact(guaranteedExtra, sampledExtra);
                        }
                        if (extraAmount > 0L) {
                            addLong(probOutputs, out.key, extraAmount);
                            if (out.bonusSlot) {
                                addLong(bonuses, out.key, extraAmount);
                            }
                        }
                    }
                }
            }

            for (CompiledChainPlan.ResourceAmount<String> fout : step.fluidOutputs) {
                if (fout.amount > 0L) {
                    addLong(internalFluids, fout.key, Math.multiplyExact(fout.amount, stepExecs));
                }
            }

            totalPathTicks += Math.max(0.0, step.stepTimeTicks) * stepExecs;
            workSteam = Math.addExact(workSteam, Math.multiplyExact(Math.max(0L, step.stepSteamPerExec), stepExecs));
            if (step.billsEnergy) {
                recipeEnergy = Math
                    .addExact(recipeEnergy, Math.multiplyExact(Math.max(0L, step.stepEnergyPerExec), stepExecs));
            }
            if (step.requiredEnergyTierEut > maxRequiredEut) {
                maxRequiredEut = step.requiredEnergyTierEut;
            }
            if (step.moduleOrdinal >= 0 && step.moduleOrdinal < 31) {
                usedModuleMask |= (1 << step.moduleOrdinal);
            }
        }

        Map<String, Long> finalOutputs = new LinkedHashMap<>(internalItems);
        for (Map.Entry<String, Long> e : probOutputs.entrySet()) {
            addLong(finalOutputs, e.getKey(), e.getValue());
        }

        return new SimOutcome(
            Math.multiplyExact(batches, rootUnit),
            consumedItems,
            consumedFluids,
            finalOutputs,
            bonuses,
            internalFluids,
            totalPathTicks,
            workSteam,
            recipeEnergy,
            maxRequiredEut,
            usedModuleMask);
    }

    private static boolean canExecuteBatches(List<ChainCompiler.StepInput<String, String, String>> steps, long batches,
        Map<String, Long> availableItems, Map<String, Long> availableFluids, boolean ignoreFluids) {
        Map<String, Long> stockItems = new LinkedHashMap<>(availableItems);
        Map<String, Long> stockFluids = new LinkedHashMap<>(availableFluids);
        try {
            for (ChainCompiler.StepInput<String, String, String> step : steps) {
                long stepExecs = Math.multiplyExact(batches, step.unitInputMultiplier);
                for (CompiledChainPlan.ResourceAmount<String> in : step.itemInputs) {
                    if (in.catalyst) {
                        if (stockItems.getOrDefault(in.key, 0L) < Math.max(1L, in.amount)) return false;
                    } else if (in.amount > 0L) {
                        long need = Math.multiplyExact(in.amount, stepExecs);
                        long have = stockItems.getOrDefault(in.key, 0L);
                        if (have < need) return false;
                        stockItems.put(in.key, have - need);
                    }
                }
                if (!ignoreFluids) {
                    for (CompiledChainPlan.ResourceAmount<String> fin : step.fluidInputs) {
                        if (fin.catalyst) {
                            if (stockFluids.getOrDefault(fin.key, 0L) < Math.max(1L, fin.amount)) return false;
                        } else if (fin.amount > 0L) {
                            long need = Math.multiplyExact(fin.amount, stepExecs);
                            long have = stockFluids.getOrDefault(fin.key, 0L);
                            if (have < need) return false;
                            stockFluids.put(fin.key, have - need);
                        }
                    }
                }
                for (CompiledChainPlan.ProbabilisticOutput<String> out : step.itemOutputs) {
                    if (out.amountPerTrial <= 0L || out.chanceBasisPoints <= 0) continue;
                    if (out.chanceBasisPoints >= 10_000 && !out.mineralYieldEligible && !out.bonusSlot) {
                        long qty = Math
                            .multiplyExact(Math.multiplyExact(out.amountPerTrial, out.trialsPerRootUnit), stepExecs);
                        addLong(stockItems, out.key, qty);
                    }
                }
                for (CompiledChainPlan.ResourceAmount<String> fout : step.fluidOutputs) {
                    if (fout.amount > 0L) {
                        addLong(stockFluids, fout.key, Math.multiplyExact(fout.amount, stepExecs));
                    }
                }
            }
            return true;
        } catch (ArithmeticException overflow) {
            return false;
        }
    }

    private static final class SimOutcome {

        final long executedRoots;
        final Map<String, Long> consumedItems;
        final Map<String, Long> consumedFluids;
        final Map<String, Long> outputs;
        final Map<String, Long> bonuses;
        final Map<String, Long> outputFluids;
        final double totalPathTicks;
        final long workSteam;
        final long recipeEnergy;
        final long maxRequiredEut;
        final int usedModuleMask;

        SimOutcome(long executedRoots, Map<String, Long> consumedItems, Map<String, Long> consumedFluids,
            Map<String, Long> outputs, Map<String, Long> bonuses, Map<String, Long> outputFluids, double totalPathTicks,
            long workSteam, long recipeEnergy, long maxRequiredEut, int usedModuleMask) {
            this.executedRoots = executedRoots;
            this.consumedItems = consumedItems;
            this.consumedFluids = consumedFluids;
            this.outputs = outputs;
            this.bonuses = bonuses;
            this.outputFluids = outputFluids;
            this.totalPathTicks = totalPathTicks;
            this.workSteam = workSteam;
            this.recipeEnergy = recipeEnergy;
            this.maxRequiredEut = maxRequiredEut;
            this.usedModuleMask = usedModuleMask;
        }

        static SimOutcome contended() {
            return new SimOutcome(
                0L,
                Collections.<String, Long>emptyMap(),
                Collections.<String, Long>emptyMap(),
                Collections.<String, Long>emptyMap(),
                Collections.<String, Long>emptyMap(),
                Collections.<String, Long>emptyMap(),
                0.0,
                0L,
                0L,
                0L,
                0);
        }
    }
}
