// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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

/**
 * Pure-Java jqwik golden-oracle, dynamic-boundary fallback, and bounded-cache property tests
 * for {@link CompiledChainPlan} and {@link ChainCompiler} (Step 1 / v2.2.36).
 * Zero MC/GT {@code <clinit>} dependency.
 */
class CenterCompiledChainGoldenPropertyTest {

    private static final double TICK_EPSILON = 1e-9;

    @Property(tries = 200)
    void compiledChainEvaluationMatchesReferenceInterpreterBitForBit(@ForAll @IntRange(min = 1, max = 6) int stepCount,
        @ForAll boolean forwardHandoffDag, @ForAll @IntRange(min = 1, max = 4) int rootUnit,
        @ForAll @IntRange(min = 1, max = 32) int requestedBatches,
        @ForAll @DoubleRange(min = 0.0, max = 0.5) double mineralYieldBonus, @ForAll long seed) {

        Random gen = new Random(seed ^ 0x9E3779B97F4A7C15L);
        long requestedRoots = (long) requestedBatches * rootUnit;
        List<ChainCompiler.StepInput<String, String, String>> steps = new ArrayList<>(stepCount);
        Map<String, Long> availableItems = new LinkedHashMap<>();
        Map<String, Long> availableFluids = new LinkedHashMap<>();

        String rootKey = "item:root_ore";
        availableItems.put(rootKey, requestedRoots * 4L + gen.nextInt(16) + 1L);

        // Track deterministic intermediate production per rootUnit so forward HANDOFF DAG edges are well-typed.
        long[] producedMidPerUnit = new long[stepCount];

        for (int i = 0; i < stepCount; i++) {
            long unitInputMultiplier = 1L + gen.nextInt(3);
            List<CompiledChainPlan.ResourceAmount<String>> itemInputs = new ArrayList<>();
            List<CompiledChainPlan.ResourceAmount<String>> fluidInputs = new ArrayList<>();
            List<CompiledChainPlan.ProbabilisticOutput<String>> itemOutputs = new ArrayList<>();
            List<CompiledChainPlan.ResourceAmount<String>> fluidOutputs = new ArrayList<>();

            if (i == 0) {
                itemInputs.add(new CompiledChainPlan.ResourceAmount<>(rootKey, 1L, false));
            } else {
                // Linear chain links to i-1; forward HANDOFF DAG may link to any earlier step with available output.
                int upstream = forwardHandoffDag ? gen.nextInt(i) : (i - 1);
                String upstreamKey = "item:mid_" + upstream;
                long consumePerExec = 1L;
                itemInputs.add(new CompiledChainPlan.ResourceAmount<>(upstreamKey, consumePerExec, false));
                // Ensure sufficient external fallback stock if DAG fan-out consumes more than upstream produced.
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

            // Optional external auxiliary item (distinct from intermediates).
            if (gen.nextBoolean()) {
                String auxItem = "item:aux_" + i;
                long perExec = 1L + gen.nextInt(4);
                itemInputs.add(new CompiledChainPlan.ResourceAmount<>(auxItem, perExec, false));
                addLong(availableItems, auxItem, perExec * unitInputMultiplier * requestedBatches + gen.nextInt(16));
            }

            // Optional non-consumed catalyst item.
            if (gen.nextBoolean()) {
                String catItem = "item:cat_" + i;
                itemInputs.add(new CompiledChainPlan.ResourceAmount<>(catItem, 0L, true));
                availableItems.put(catItem, 1L);
            }

            // Optional external auxiliary fluid.
            if (gen.nextBoolean()) {
                String auxFluid = "fluid:aux_" + i;
                long perExec = 25L * (1 + gen.nextInt(8));
                fluidInputs.add(new CompiledChainPlan.ResourceAmount<>(auxFluid, perExec, false));
                addLong(availableFluids, auxFluid, perExec * unitInputMultiplier * requestedBatches + 500L);
            }

            // Optional non-consumed catalyst fluid.
            if (gen.nextBoolean()) {
                String catFluid = "fluid:cat_" + i;
                fluidInputs.add(new CompiledChainPlan.ResourceAmount<>(catFluid, 0L, true));
                availableFluids.put(catFluid, 100L);
            }

            // Primary deterministic output: intermediate for downstream steps, or final output on the last step.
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

            // Probabilistic byproduct (0..10000 bp) with optional mineralYield eligibility.
            int byproductChanceBp = gen.nextInt(10_001);
            boolean mineralEligible = gen.nextBoolean();
            String byproductKey = "item:byproduct_" + i;
            itemOutputs.add(
                new CompiledChainPlan.ProbabilisticOutput<>(
                    byproductKey,
                    1L + gen.nextInt(2),
                    byproductChanceBp,
                    mineralEligible,
                    true));

            // Optional deterministic fluid output (disjoint from boostFluidKeys and fluid inputs).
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

        CompiledChainPlan.EvaluationResult<String, String> actual = plan.evaluate(
            requestedRoots,
            new LinkedHashMap<>(availableItems),
            new LinkedHashMap<>(availableFluids),
            mineralYieldBonus,
            false,
            new Random(seed));

        ReferenceOutcome expected = referenceInterpret(
            steps,
            rootUnit,
            requestedRoots,
            availableItems,
            availableFluids,
            mineralYieldBonus,
            false,
            new Random(seed));

        assertTrue(actual.usedCompiledPlan);
        assertEquals(CompiledChainPlan.FallbackReason.NONE, actual.fallbackReason);
        assertEquals(expected.executedRoots, actual.executedRoots, "executedRoots mismatch");
        assertEquals(expected.consumedItems, actual.consumedItems, "consumedItems mismatch");
        assertEquals(expected.consumedFluids, actual.consumedFluids, "consumedFluids mismatch");
        assertEquals(expected.outputs, actual.outputs, "outputs mismatch");
        assertEquals(expected.bonuses, actual.bonuses, "bonuses mismatch");
        assertEquals(expected.outputFluids, actual.outputFluids, "outputFluids mismatch");
        assertEquals(expected.totalPathTicks, actual.totalPathTicks, TICK_EPSILON, "totalPathTicks mismatch");
        assertEquals(expected.workSteam, actual.workSteam, "workSteam mismatch");
        assertEquals(expected.recipeEnergy, actual.recipeEnergy, "recipeEnergy mismatch");
        assertEquals(expected.maxRequiredEut, actual.maxRequiredEut, "maxRequiredEut mismatch");
        assertEquals(expected.usedModuleMask, actual.usedModuleMask, "usedModuleMask mismatch");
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

        // Exact key + epoch + fingerprint hits the cache.
        CompiledChainPlan<String, String, String> hit = compiler
            .getIfValid(originalKey, epoch, fingerprint, step -> true);
        assertNotNull(hit);
        assertEquals(1L, compiler.compiledHits());

        // Mutating any single cache-key dimension (or fingerprint) must never hit the stale plan.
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

        // Also verify fingerprint mismatch on originalKey evicts immediately.
        compiler.compileAndCache(originalKey, true, 1L, steps, Collections.<String>emptySet());
        assertNull(compiler.getIfValid(originalKey, epoch, fingerprint ^ 0x55L, step -> true));
        assertEquals(0, compiler.cacheSize());

        // Re-populate and verify O(1) invalidateOnEpoch clears the cache immediately.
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

    @Property(tries = 200)
    void missingCatalystContendsAndPartialAuxStockConvergesWithoutConsumingCatalysts(
        @ForAll @IntRange(min = 2, max = 40) int requestedRoots, @ForAll @IntRange(min = 1, max = 5) int auxPerRoot,
        @ForAll @IntRange(min = 1, max = 39) int rawAffordableRoots, @ForAll boolean missingItemCatalyst,
        @ForAll boolean missingFluidCatalyst, @ForAll long seed) {

        int affordableRoots = Math.max(1, Math.min(requestedRoots - 1, rawAffordableRoots));
        List<CompiledChainPlan.ResourceAmount<String>> itemInputs = new ArrayList<>();
        itemInputs.add(new CompiledChainPlan.ResourceAmount<>("item:root", 1L, false));
        itemInputs.add(new CompiledChainPlan.ResourceAmount<>("item:aux", auxPerRoot, false));
        itemInputs.add(new CompiledChainPlan.ResourceAmount<>("item:catalyst", 0L, true));

        List<CompiledChainPlan.ResourceAmount<String>> fluidInputs = new ArrayList<>();
        fluidInputs.add(new CompiledChainPlan.ResourceAmount<>("fluid:aux", 100L, false));
        fluidInputs.add(new CompiledChainPlan.ResourceAmount<>("fluid:catalyst", 0L, true));

        ChainCompiler.StepInput<String, String, String> step = new ChainCompiler.StepInput<>(
            0,
            1L,
            0,
            0,
            "recipe:cat_test",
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
            64L);

        ChainCompiler<String, String, String> compiler = new ChainCompiler<>(8);
        CompiledChainPlan.PlanCacheKey<String> key = new CompiledChainPlan.PlanCacheKey<>(
            1L,
            777L,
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

        // Case 1: Missing catalyst must contend and execute 0 roots.
        if (missingItemCatalyst || missingFluidCatalyst) {
            Map<String, Long> items = new LinkedHashMap<>();
            items.put("item:root", (long) requestedRoots);
            items.put("item:aux", (long) requestedRoots * auxPerRoot);
            if (!missingItemCatalyst) {
                items.put("item:catalyst", 1L);
            }
            Map<String, Long> fluids = new LinkedHashMap<>();
            fluids.put("fluid:aux", (long) requestedRoots * 100L);
            if (!missingFluidCatalyst) {
                fluids.put("fluid:catalyst", 100L);
            }

            CompiledChainPlan.EvaluationResult<String, String> missingResult = plan
                .evaluate(requestedRoots, items, fluids, 0.0, false, new Random(seed));
            assertFalse(missingResult.usedCompiledPlan, "Missing catalyst must not use compiled plan");
            assertEquals(CompiledChainPlan.FallbackReason.STOCK_CONTENTION, missingResult.fallbackReason);
            assertEquals(0L, missingResult.executedRoots);
        }

        // Case 2: Catalysts present, aux item stock limits execution to affordableRoots < requestedRoots.
        Map<String, Long> partialItems = new LinkedHashMap<>();
        partialItems.put("item:root", (long) requestedRoots);
        long availableAux = (long) affordableRoots * auxPerRoot;
        partialItems.put("item:aux", availableAux);
        partialItems.put("item:catalyst", 1L);

        Map<String, Long> fullFluids = new LinkedHashMap<>();
        fullFluids.put("fluid:aux", (long) requestedRoots * 100L);
        fullFluids.put("fluid:catalyst", 100L);

        CompiledChainPlan.EvaluationResult<String, String> partialResult = plan
            .evaluate(requestedRoots, partialItems, fullFluids, 0.0, false, new Random(seed));

        assertTrue(partialResult.usedCompiledPlan);
        assertEquals(CompiledChainPlan.FallbackReason.NONE, partialResult.fallbackReason);
        assertEquals((long) affordableRoots, partialResult.executedRoots);

        for (Map.Entry<String, Long> e : partialResult.consumedItems.entrySet()) {
            long avail = partialItems.getOrDefault(e.getKey(), 0L);
            assertTrue(e.getValue() <= avail, "Consumed item " + e.getKey() + " must not exceed available stock");
        }
        for (Map.Entry<String, Long> e : partialResult.consumedFluids.entrySet()) {
            long avail = fullFluids.getOrDefault(e.getKey(), 0L);
            assertTrue(e.getValue() <= avail, "Consumed fluid " + e.getKey() + " must not exceed available stock");
        }
        assertEquals(
            0L,
            partialResult.consumedItems.getOrDefault("item:catalyst", 0L)
                .longValue());
        assertEquals(
            0L,
            partialResult.consumedFluids.getOrDefault("fluid:catalyst", 0L)
                .longValue());
    }

    // -------------------------------------------------------------------------
    // Helpers & Pure-Java Reference Node-by-Node Interpreter
    // -------------------------------------------------------------------------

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
        map.put(key, prev == null ? delta : prev + delta);
    }

    /**
     * Independent node-by-node reference interpreter matching step-wise execution, internal intermediate handoff,
     * binomial sampling via {@link CenterBinomial#sample}, and resource/energy/steam accumulation.
     */
    private static ReferenceOutcome referenceInterpret(List<ChainCompiler.StepInput<String, String, String>> steps,
        long rootUnit, long requestedRoots, Map<String, Long> availableItems, Map<String, Long> availableFluids,
        double mineralYieldBonus, boolean ignoreFluids, Random rng) {

        long maxBatches = requestedRoots / rootUnit;
        if (maxBatches <= 0L) {
            return ReferenceOutcome.contended();
        }

        // Simulate one unit batch node-by-node to compute exact external requirements and catalyst checks.
        Map<String, Long> carriedItems = new LinkedHashMap<>();
        Map<String, Long> carriedFluids = new LinkedHashMap<>();
        Map<String, Long> unitExternalItems = new LinkedHashMap<>();
        Map<String, Long> unitExternalFluids = new LinkedHashMap<>();
        List<CompiledChainPlan.ProbabilisticOutput<String>> probabilisticOutputs = new ArrayList<>();

        double pathTicksPerUnit = 0.0;
        long workSteamPerUnit = 0L;
        long recipeEnergyPerUnit = 0L;
        long maxRequiredEut = 0L;
        int usedModuleMask = 0;

        for (ChainCompiler.StepInput<String, String, String> step : steps) {
            long mult = step.unitInputMultiplier;

            for (CompiledChainPlan.ResourceAmount<String> in : step.itemInputs) {
                if (in.catalyst) {
                    if (availableItems.getOrDefault(in.key, 0L) <= 0L) {
                        return ReferenceOutcome.contended();
                    }
                } else if (in.amount > 0L) {
                    long req = in.amount * mult;
                    long fromPrev = Math.min(carriedItems.getOrDefault(in.key, 0L), req);
                    if (fromPrev > 0L) {
                        long rem = carriedItems.get(in.key) - fromPrev;
                        if (rem == 0L) carriedItems.remove(in.key);
                        else carriedItems.put(in.key, rem);
                    }
                    long external = req - fromPrev;
                    if (external > 0L) {
                        addLong(unitExternalItems, in.key, external);
                    }
                }
            }

            if (!ignoreFluids) {
                for (CompiledChainPlan.ResourceAmount<String> fin : step.fluidInputs) {
                    if (fin.catalyst) {
                        if (availableFluids.getOrDefault(fin.key, 0L) <= 0L) {
                            return ReferenceOutcome.contended();
                        }
                    } else if (fin.amount > 0L) {
                        long req = fin.amount * mult;
                        long fromPrev = Math.min(carriedFluids.getOrDefault(fin.key, 0L), req);
                        if (fromPrev > 0L) {
                            long rem = carriedFluids.get(fin.key) - fromPrev;
                            if (rem == 0L) carriedFluids.remove(fin.key);
                            else carriedFluids.put(fin.key, rem);
                        }
                        long external = req - fromPrev;
                        if (external > 0L) {
                            addLong(unitExternalFluids, fin.key, external);
                        }
                    }
                }
            }

            for (CompiledChainPlan.ProbabilisticOutput<String> out : step.itemOutputs) {
                if (out.amount <= 0L || out.chanceBasisPoints <= 0) continue;
                if (out.chanceBasisPoints >= 10_000 && !out.mineralYieldEligible && !out.bonusSlot) {
                    addLong(carriedItems, out.key, out.amount * mult);
                } else {
                    probabilisticOutputs.add(
                        new CompiledChainPlan.ProbabilisticOutput<>(
                            out.key,
                            out.amount * mult,
                            out.chanceBasisPoints,
                            out.mineralYieldEligible,
                            out.bonusSlot));
                }
            }

            for (CompiledChainPlan.ResourceAmount<String> fout : step.fluidOutputs) {
                if (fout.amount > 0L) {
                    addLong(carriedFluids, fout.key, fout.amount * mult);
                }
            }

            pathTicksPerUnit += Math.max(0.0, step.stepTimeTicks) * mult;
            workSteamPerUnit += Math.max(0L, step.stepSteamPerExec) * mult;
            if (step.billsEnergy) {
                recipeEnergyPerUnit += Math.max(0L, step.stepEnergyPerExec) * mult;
            }
            if (step.requiredEnergyTierEut > maxRequiredEut) {
                maxRequiredEut = step.requiredEnergyTierEut;
            }
            if (step.moduleOrdinal >= 0 && step.moduleOrdinal < 31) {
                usedModuleMask |= (1 << step.moduleOrdinal);
            }
        }

        // Converge affordable batches against external stock.
        long batches = maxBatches;
        for (Map.Entry<String, Long> e : unitExternalItems.entrySet()) {
            long avail = availableItems.getOrDefault(e.getKey(), 0L);
            batches = Math.min(batches, avail / e.getValue());
        }
        if (!ignoreFluids) {
            for (Map.Entry<String, Long> e : unitExternalFluids.entrySet()) {
                long avail = availableFluids.getOrDefault(e.getKey(), 0L);
                batches = Math.min(batches, avail / e.getValue());
            }
        }
        if (batches <= 0L) {
            return ReferenceOutcome.contended();
        }

        Map<String, Long> consumedItems = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : unitExternalItems.entrySet()) {
            consumedItems.put(e.getKey(), e.getValue() * batches);
        }
        Map<String, Long> consumedFluids = new LinkedHashMap<>();
        if (!ignoreFluids) {
            for (Map.Entry<String, Long> e : unitExternalFluids.entrySet()) {
                consumedFluids.put(e.getKey(), e.getValue() * batches);
            }
        }

        Map<String, Long> outputs = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : carriedItems.entrySet()) {
            addLong(outputs, e.getKey(), e.getValue() * batches);
        }

        Map<String, Long> bonuses = new LinkedHashMap<>();
        double effectiveBonus = Math.max(0.0, mineralYieldBonus);
        for (CompiledChainPlan.ProbabilisticOutput<String> pout : probabilisticOutputs) {
            double chance = pout.chanceBasisPoints / 10000.0;
            int trials = Math.toIntExact(batches);
            long ordinaryTrials = (chance >= 1.0) ? trials : CenterBinomial.sample(rng, trials, chance);
            long ordinaryAmount = ordinaryTrials * pout.amount;
            if (ordinaryAmount > 0L) {
                addLong(outputs, pout.key, ordinaryAmount);
            }
            if (effectiveBonus > 0.0 && pout.mineralYieldEligible) {
                long extraAmount = 0L;
                if (chance > 0.0 && chance < 1.0) {
                    long remaining = batches - ordinaryTrials;
                    if (remaining > 0L) {
                        double bonusProb = Math.min(1.0 - chance, chance * effectiveBonus) / (1.0 - chance);
                        long extraTrials = CenterBinomial.sample(rng, Math.toIntExact(remaining), bonusProb);
                        extraAmount = extraTrials * pout.amount;
                    }
                } else if (chance >= 1.0 && ordinaryAmount > 0L) {
                    long guaranteedMultiplier = (long) Math.floor(effectiveBonus);
                    double fractionalBonus = effectiveBonus - guaranteedMultiplier;
                    long guaranteedExtra = ordinaryAmount * guaranteedMultiplier;
                    long sampledExtra = fractionalBonus > 0.0
                        ? CenterBinomial.sample(rng, Math.toIntExact(ordinaryAmount), fractionalBonus)
                        : 0L;
                    extraAmount = guaranteedExtra + sampledExtra;
                }
                if (extraAmount > 0L) {
                    addLong(outputs, pout.key, extraAmount);
                    if (pout.bonusSlot) {
                        addLong(bonuses, pout.key, extraAmount);
                    }
                }
            }
        }

        Map<String, Long> outputFluids = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : carriedFluids.entrySet()) {
            addLong(outputFluids, e.getKey(), e.getValue() * batches);
        }

        return new ReferenceOutcome(
            batches * rootUnit,
            consumedItems,
            consumedFluids,
            outputs,
            bonuses,
            outputFluids,
            pathTicksPerUnit * batches,
            workSteamPerUnit * batches,
            recipeEnergyPerUnit * batches,
            maxRequiredEut,
            usedModuleMask);
    }

    private static final class ReferenceOutcome {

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

        ReferenceOutcome(long executedRoots, Map<String, Long> consumedItems, Map<String, Long> consumedFluids,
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

        static ReferenceOutcome contended() {
            return new ReferenceOutcome(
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
