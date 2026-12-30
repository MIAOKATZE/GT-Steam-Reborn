// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.NO_FLUIDS;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.complete;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.fluids;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.graph;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.items;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.modules;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.node;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.registerFluid;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.stack;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.taggedStr;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.enums.GTValues;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility.FluidId;
import gregtech.api.util.GTUtility.ItemId;

/**
 * Live {@link CenterPlanner.Session} contracts for {@link ChainCompiler} and {@link CompiledChainPlan}.
 * Runs after {@link CenterParallelBalanceContracts}'s native bootstrap; never starts a world or client.
 */
final class CenterCompiledChainSessionContracts {

    private static Method itemFactory;
    private static int identity;

    private CenterCompiledChainSessionContracts() {}

    static void run() throws Exception {
        itemFactory = CenterContractHelpers.fixtureItemFactory();
        oracleVsColdHotRecompiled();
        twoBatchRngTailContract();
        stockContentionTwoOneTwoLiveSessionRecovery();
        deterministicSeedSweepAndStage1ACounterexample();
        liveSessionFallbackReasonsZeroRng();
        forkedSingleGraphCriticalPathParity();
        pureFluidChainParity();
        secondaryBoostParity();
        nbtItemParity();
        disabledRecipeInvalidationParity();
        moduleChangeInvalidationParity();
        shortAuxMultiStepParity();
        System.out.println("PASS center compiled chain session: " + checks() + " checks(); game_started=false");
    }

    private static Item item(String name, boolean raw) throws Exception {
        int id = identity++;
        return CenterContractHelpers.registerItem(
            itemFactory,
            "gtsr_compiled_session:" + name + "_" + id,
            raw ? "rawOreCompiledSession" + id : null);
    }

    private static ItemStack[] cloneItems(ItemStack[] source) {
        ItemStack[] copy = new ItemStack[source.length];
        for (int i = 0; i < source.length; i++) {
            copy[i] = source[i] == null ? null : source[i].copy();
        }
        return copy;
    }

    private static FluidStack[] cloneFluids(FluidStack[] source) {
        FluidStack[] copy = new FluidStack[source.length];
        for (int i = 0; i < source.length; i++) {
            copy[i] = source[i] == null ? null : source[i].copy();
        }
        return copy;
    }

    private static CenterPlanner.Session createSession(List<CenterGraph> graphs, ItemStack[] inputs,
        FluidStack[] fluids, int[][] counts, int tier, int batchRounds, long seed,
        ChainCompiler<ItemId, FluidId, GTRecipe> compiler, long planEpoch) {
        return createSessionWithLimits(
            graphs,
            inputs,
            fluids,
            counts,
            tier,
            batchRounds,
            seed,
            compiler,
            planEpoch,
            CenterPlanner.MAX_BATCH_ROOTS);
    }

    private static CenterPlanner.Session createSessionWithLimits(List<CenterGraph> graphs, ItemStack[] inputs,
        FluidStack[] fluids, int[][] counts, int tier, int batchRounds, long seed,
        ChainCompiler<ItemId, FluidId, GTRecipe> compiler, long planEpoch, int rootLimit) {
        return new CenterPlanner.Session(
            graphs,
            cloneItems(inputs),
            cloneFluids(fluids),
            counts,
            tier,
            1,
            8192,
            Long.MAX_VALUE,
            4500,
            seed,
            false,
            false,
            rootLimit,
            batchRounds,
            null,
            0L,
            null,
            10,
            compiler,
            planEpoch);
    }

    private static Map<ItemId, Long> leftoverItems(ItemStack[] initial, CenterPlanner.Batch batch) {
        Map<ItemId, Long> remaining = sumItems(Arrays.asList(initial));
        if (batch == null) return remaining;
        for (Map.Entry<ItemId, Long> e : sumItems(batch.consumed).entrySet()) {
            long before = remaining.getOrDefault(e.getKey(), 0L);
            long after = before - e.getValue();
            check(after >= 0L, "consumed item must not exceed initial stock for " + e.getKey());
            if (after == 0L) remaining.remove(e.getKey());
            else remaining.put(e.getKey(), after);
        }
        return remaining;
    }

    private static Map<FluidId, Long> leftoverFluids(FluidStack[] initial, CenterPlanner.Batch batch) {
        Map<FluidId, Long> remaining = sumFluids(Arrays.asList(initial));
        if (batch == null) return remaining;
        for (Map.Entry<FluidId, Long> e : sumFluids(batch.consumedFluids).entrySet()) {
            long before = remaining.getOrDefault(e.getKey(), 0L);
            long after = before - e.getValue();
            check(after >= 0L, "consumed fluid must not exceed initial stock for " + e.getKey());
            if (after == 0L) remaining.remove(e.getKey());
            else remaining.put(e.getKey(), after);
        }
        return remaining;
    }

    private static void assertBlockFlagsEqual(CenterPlanner.Session expected, CenterPlanner.Session actual,
        String label) {
        check(
            expected.blockedByEnergyHatchTier() == actual.blockedByEnergyHatchTier()
                && expected.requiredEnergyTierEut() == actual.requiredEnergyTierEut()
                && expected.blockedByEnergy() == actual.blockedByEnergy()
                && expected.blockedByMissingModule() == actual.blockedByMissingModule()
                && Objects.equals(expected.missingModuleName(), actual.missingModuleName())
                && expected.blockedByChainTarget() == actual.blockedByChainTarget()
                && expected.blockedByMissingFluid() == actual.blockedByMissingFluid()
                && Objects.equals(expected.missingFluidName(), actual.missingFluidName())
                && expected.blockedByHeat() == actual.blockedByHeat()
                && expected.requiredHeat() == actual.requiredHeat()
                && expected.noMatchingGraph() == actual.noMatchingGraph()
                && expected.queueWaiting() == actual.queueWaiting(),
            label + ": session block flags must match oracle");
    }

    private static void assertFullSessionParity(CenterPlanner.Session expectedSession,
        CenterPlanner.Batch expectedBatch, CenterPlanner.Session actualSession, CenterPlanner.Batch actualBatch,
        ItemStack[] initialItems, FluidStack[] initialFluids, String label) {
        if (expectedBatch == null || actualBatch == null) {
            check(
                expectedBatch == null && actualBatch == null,
                label + ": batch nullness must match oracle (expected="
                    + expectedBatch
                    + ", actual="
                    + actualBatch
                    + ")");
        } else {
            assertBatchesEqual(expectedBatch, actualBatch, label);
        }
        check(
            leftoverItems(initialItems, expectedBatch).equals(leftoverItems(initialItems, actualBatch)),
            label + ": leftover item stock must match oracle");
        check(
            leftoverFluids(initialFluids, expectedBatch).equals(leftoverFluids(initialFluids, actualBatch)),
            label + ": leftover fluid stock must match oracle");
        assertBlockFlagsEqual(expectedSession, actualSession, label);
        assertRngTailEqual(expectedSession.randomForTest(), actualSession.randomForTest(), label);
    }

    private static CenterPlanner.Batch runToCompletion(CenterPlanner.Session session) {
        return complete(
            session,
            64,
            10000,
            false,
            "unfinished compiled-chain session must not publish partial batch",
            "Compiled-chain session fixture exceeded bounded slices");
    }

    private static Map<ItemId, Long> sumItems(List<ItemStack> stacks) {
        Map<ItemId, Long> totals = new LinkedHashMap<>();
        for (ItemStack s : stacks) {
            if (s == null || s.stackSize <= 0) continue;
            ItemId key = CenterPlanner.itemKey(s);
            Long prev = totals.get(key);
            totals.put(key, prev == null ? (long) s.stackSize : Math.addExact(prev, s.stackSize));
        }
        return totals;
    }

    private static Map<FluidId, Long> sumFluids(List<FluidStack> stacks) {
        Map<FluidId, Long> totals = new LinkedHashMap<>();
        for (FluidStack f : stacks) {
            if (f == null || f.amount <= 0 || f.getFluid() == null) continue;
            FluidId key = FluidId.createNoCopy(f.getFluid(), null, f.tag);
            Long prev = totals.get(key);
            totals.put(key, prev == null ? (long) f.amount : Math.addExact(prev, f.amount));
        }
        return totals;
    }

    private static void assertBatchesEqual(CenterPlanner.Batch expected, CenterPlanner.Batch actual, String label) {
        check(expected != null && actual != null, label + ": both batches must be non-null");
        check(
            expected.roots == actual.roots && expected.parallel == actual.parallel
                && expected.capacity == actual.capacity
                && expected.ticks == actual.ticks
                && expected.chargedRounds == actual.chargedRounds
                && expected.steam == actual.steam
                && expected.processingSteam == actual.processingSteam
                && expected.maintenanceSteam == actual.maintenanceSteam
                && expected.energy == actual.energy
                && expected.processingEnergy == actual.processingEnergy
                && expected.maintenanceEnergy == actual.maintenanceEnergy
                && expected.maxRequiredEut == actual.maxRequiredEut
                && Math.abs(expected.weightedTicks - actual.weightedTicks) < 1e-12,
            label + ": batch bills, roots, and ticks must match oracle");
        check(
            sumItems(expected.consumed).equals(sumItems(actual.consumed)),
            label + ": consumed items must match oracle");
        check(sumItems(expected.outputs).equals(sumItems(actual.outputs)), label + ": output items must match oracle");
        check(sumItems(expected.bonuses).equals(sumItems(actual.bonuses)), label + ": bonus items must match oracle");
        check(
            sumFluids(expected.consumedFluids).equals(sumFluids(actual.consumedFluids)),
            label + ": consumed fluids must match oracle");
        check(
            sumFluids(expected.outputFluids).equals(sumFluids(actual.outputFluids)),
            label + ": output fluids must match oracle");
    }

    private static void assertRngTailEqual(Random expected, Random actual, String label) {
        check(expected.nextLong() == actual.nextLong(), label + ": RNG tail nextLong must match");
        check(
            Double.doubleToRawLongBits(expected.nextGaussian()) == Double.doubleToRawLongBits(actual.nextGaussian()),
            label + ": RNG tail nextGaussian(1) must match");
        check(
            Double.doubleToRawLongBits(expected.nextDouble()) == Double.doubleToRawLongBits(actual.nextDouble()),
            label + ": RNG tail nextDouble must match");
        check(
            Double.doubleToRawLongBits(expected.nextGaussian()) == Double.doubleToRawLongBits(actual.nextGaussian()),
            label + ": RNG tail nextGaussian(2) must match");
    }

    /**
     * Cloned-fixture Session(chainCompiler=null) oracle vs Cold (record+compile),
     * Hot (cache hit + fast path), and Recompiled (epoch invalidation -> cold -> hot).
     */
    private static void oracleVsColdHotRecompiled() throws Exception {
        Item raw = item("ochr_raw", true);
        Item crushed = item("ochr_crushed", false);
        Item dust = item("ochr_dust", false);
        Item byprodA = item("ochr_byprod_a", false);
        Item byprodB = item("ochr_byprod_b", false);

        // Step 0: 1 raw -> 2 crushed (multiplies step 1 executions by 2 per root unit)
        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(raw, 1))
                .itemOutputs(stack(crushed, 2))
                .duration(40)
                .eut(8)
                .addTo(CenterProcess.CRUSHER.recipes())
                .isEmpty(),
            "register crusher step for oracleVsColdHotRecompiled");
        // Step 1: 1 crushed -> 1 dust (100%) + 1 byprodA (50%) + 2 byprodB (25%)
        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(crushed, 1))
                .itemOutputs(stack(dust, 1), stack(byprodA, 1), stack(byprodB, 2))
                .outputChances(10000, 5000, 2500)
                .duration(60)
                .eut(16)
                .addTo(CenterProcess.SIFTER.recipes())
                .isEmpty(),
            "register sifter step for oracleVsColdHotRecompiled");

        CenterGraph g = graph(node(CenterProcess.CRUSHER, 1), node(CenterProcess.SIFTER, CenterGraph.BUS));
        List<CenterGraph> graphs = Collections.singletonList(g);
        int[][] counts = modules(g, 1);

        // Test both sub-threshold (64) and >BASE_WORK (4097) batch sizes to exercise both geometric and Devroye paths.
        int[] rootCounts = { 64, 4097 };
        long[] seeds = { 0x1A2B3C4D5E6F7788L, 0x7F6E5D4C3B2A1901L };

        for (int idx = 0; idx < rootCounts.length; idx++) {
            int roots = rootCounts[idx];
            long seed = seeds[idx];
            ItemStack[] fixture = items(stack(raw, roots));
            int batchRounds = roots > 240 ? 200 : 1;

            // Oracle (chainCompiler = null)
            CenterPlanner.Session oracleSession = createSession(
                graphs,
                fixture,
                NO_FLUIDS,
                counts,
                3,
                batchRounds,
                seed,
                null,
                1L);
            CenterPlanner.Batch oracleBatch = runToCompletion(oracleSession);
            check(oracleBatch != null && oracleBatch.roots == roots, "oracle executed all roots: " + roots);

            ChainCompiler<ItemId, FluidId, GTRecipe> compiler = new ChainCompiler<>(16);

            // Cold run (miss -> record -> compile)
            CenterPlanner.Session coldSession = createSession(
                graphs,
                fixture,
                NO_FLUIDS,
                counts,
                3,
                batchRounds,
                seed,
                compiler,
                1L);
            CenterPlanner.Batch coldBatch = runToCompletion(coldSession);
            check(coldSession.compiledPlanHits() == 0L, "cold session does not report compiled hit");
            check(compiler.cacheSize() == 1, "cold session compiles and caches plan");
            assertBatchesEqual(oracleBatch, coldBatch, "cold roots=" + roots);
            assertRngTailEqual(
                cloneOracleRngTail(graphs, fixture, counts, batchRounds, seed),
                coldSession.randomForTest(),
                "cold RNG tail roots=" + roots);

            // Hot run (cache hit -> fast path applied)
            CenterPlanner.Session hotSession = createSession(
                graphs,
                fixture,
                NO_FLUIDS,
                counts,
                3,
                batchRounds,
                seed,
                compiler,
                1L);
            CenterPlanner.Batch hotBatch = runToCompletion(hotSession);
            check(hotSession.compiledPlanHits() == 1L, "hot session applies compiled fast path");
            check(hotSession.nativeRecipeQueries() == 0L, "hot session avoids native recipe queries");
            check(compiler.cacheHits() == 1L && compiler.appliedPlans() == 1L, "compiler tracks hit and applied plan");
            assertBatchesEqual(oracleBatch, hotBatch, "hot roots=" + roots);
            assertRngTailEqual(
                cloneOracleRngTail(graphs, fixture, counts, batchRounds, seed),
                hotSession.randomForTest(),
                "hot RNG tail roots=" + roots);

            // Recompiled run after epoch advance
            compiler.invalidateOnEpoch(2L);
            check(compiler.cacheSize() == 0, "epoch invalidation clears cache");
            CenterPlanner.Session recompileCold = createSession(
                graphs,
                fixture,
                NO_FLUIDS,
                counts,
                3,
                batchRounds,
                seed,
                compiler,
                2L);
            CenterPlanner.Batch recompileColdBatch = runToCompletion(recompileCold);
            check(recompileCold.compiledPlanHits() == 0L && compiler.cacheSize() == 1, "epoch 2 recompiles plan");
            assertBatchesEqual(oracleBatch, recompileColdBatch, "recompiled-cold roots=" + roots);

            CenterPlanner.Session recompileHot = createSession(
                graphs,
                fixture,
                NO_FLUIDS,
                counts,
                3,
                batchRounds,
                seed,
                compiler,
                2L);
            CenterPlanner.Batch recompileHotBatch = runToCompletion(recompileHot);
            check(recompileHot.compiledPlanHits() == 1L, "epoch 2 hot session applies recompiled plan");
            check(compiler.appliedPlans() == 2L, "appliedPlans increments on recompiled hot session");
            assertBatchesEqual(oracleBatch, recompileHotBatch, "recompiled-hot roots=" + roots);
            assertRngTailEqual(
                cloneOracleRngTail(graphs, fixture, counts, batchRounds, seed),
                recompileHot.randomForTest(),
                "recompiled-hot RNG tail roots=" + roots);
        }
    }

    private static Random cloneOracleRngTail(List<CenterGraph> graphs, ItemStack[] fixture, int[][] counts,
        int batchRounds, long seed) {
        CenterPlanner.Session s = createSession(graphs, fixture, NO_FLUIDS, counts, 3, batchRounds, seed, null, 1L);
        runToCompletion(s);
        return s.randomForTest();
    }

    /**
     * Two consecutive batches where Batch 2 is seeded from Batch 1's post-planning RNG stream:
     * verifies Oracle (Batch 1 -> Batch 2) matches Compiled (Cold Batch 1 -> Hot Batch 2) bit-for-bit.
     */
    private static void twoBatchRngTailContract() throws Exception {
        Item raw = item("twobatch_raw", true);
        Item mid = item("twobatch_mid", false);
        Item out = item("twobatch_out", false);
        Item byprod = item("twobatch_byprod", false);

        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(raw, 1))
                .itemOutputs(stack(mid, 3))
                .duration(30)
                .eut(8)
                .addTo(CenterProcess.CRUSHER.recipes())
                .isEmpty(),
            "register two-batch crusher step");
        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(mid, 1))
                .itemOutputs(stack(out, 1), stack(byprod, 1))
                .outputChances(10000, 3500)
                .duration(40)
                .eut(8)
                .addTo(CenterProcess.SIFTER.recipes())
                .isEmpty(),
            "register two-batch sifter step");

        CenterGraph g = graph(node(CenterProcess.CRUSHER, 1), node(CenterProcess.SIFTER, CenterGraph.BUS));
        List<CenterGraph> graphs = Collections.singletonList(g);
        int[][] counts = modules(g, 1);
        ItemStack[] batch1Items = items(stack(raw, 65));
        ItemStack[] batch2Items = items(stack(raw, 120));
        long seed1 = 0xDEADBEEFCAFE1234L;

        // Oracle two-batch sequence
        CenterPlanner.Session o1 = createSession(graphs, batch1Items, NO_FLUIDS, counts, 3, 1, seed1, null, 1L);
        CenterPlanner.Batch ob1 = runToCompletion(o1);
        long oracleSeed2 = o1.randomForTest()
            .nextLong();
        CenterPlanner.Session o2 = createSession(graphs, batch2Items, NO_FLUIDS, counts, 3, 1, oracleSeed2, null, 1L);
        CenterPlanner.Batch ob2 = runToCompletion(o2);

        // Compiled two-batch sequence (Cold -> Hot)
        ChainCompiler<ItemId, FluidId, GTRecipe> compiler = new ChainCompiler<>(8);
        CenterPlanner.Session c1 = createSession(graphs, batch1Items, NO_FLUIDS, counts, 3, 1, seed1, compiler, 1L);
        CenterPlanner.Batch cb1 = runToCompletion(c1);
        long compiledSeed2 = c1.randomForTest()
            .nextLong();
        check(oracleSeed2 == compiledSeed2, "two-batch derived seed2 must match oracle");
        assertBatchesEqual(ob1, cb1, "two-batch #1 (cold)");

        CenterPlanner.Session c2 = createSession(
            graphs,
            batch2Items,
            NO_FLUIDS,
            counts,
            3,
            1,
            compiledSeed2,
            compiler,
            1L);
        CenterPlanner.Batch cb2 = runToCompletion(c2);
        check(c2.compiledPlanHits() == 1L && compiler.appliedPlans() == 1L, "two-batch #2 uses compiled fast path");
        assertBatchesEqual(ob2, cb2, "two-batch #2 (hot)");
        assertRngTailEqual(o2.randomForTest(), c2.randomForTest(), "two-batch #2 RNG tail");
    }

    /**
     * Live Session 2 -> 1 -> 2 stock contention recovery:
     * Batch 1 (stock=2) compiles plan; Batch 2 (stock=1) contends cleanly with zero RNG drift and
     * without negative-caching or evicting the plan; Batch 3 (stock=2) recovers immediately on hot path.
     */
    private static void stockContentionTwoOneTwoLiveSessionRecovery() throws Exception {
        Item raw = item("recover_raw", true);
        Item out = item("recover_out", false);
        Item byprod = item("recover_byprod", false);

        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(raw, 2))
                .itemOutputs(stack(out, 1), stack(byprod, 1))
                .outputChances(10000, 5000)
                .duration(40)
                .eut(8)
                .addTo(CenterProcess.SIFTER.recipes())
                .isEmpty(),
            "register 2-root recipe for 2->1->2 live recovery");

        CenterGraph g = graph(node(CenterProcess.SIFTER, CenterGraph.BUS));
        List<CenterGraph> graphs = Collections.singletonList(g);
        int[][] counts = modules(g, 1);
        ChainCompiler<ItemId, FluidId, GTRecipe> compiler = new ChainCompiler<>(8);

        // Batch 1: stock = 2 -> compiles plan (rootUnit = 2)
        CenterPlanner.Session s1 = createSession(
            graphs,
            items(stack(raw, 2)),
            NO_FLUIDS,
            counts,
            3,
            1,
            1001L,
            compiler,
            1L);
        CenterPlanner.Batch b1 = runToCompletion(s1);
        check(b1 != null && b1.roots == 2, "2->1->2 batch 1 (stock=2) succeeds");
        check(compiler.cacheSize() == 1, "2->1->2 batch 1 populates compiled cache");

        // Batch 2: stock = 1 -> STOCK_CONTENTION, RNG untouched, plan retained (never negative-cached)
        long seed2 = 2002L;
        CenterPlanner.Session s2 = createSession(
            graphs,
            items(stack(raw, 1)),
            NO_FLUIDS,
            counts,
            3,
            1,
            seed2,
            compiler,
            1L);
        CenterPlanner.Batch b2 = runToCompletion(s2);
        check(b2 == null, "2->1->2 batch 2 (stock=1) produces no batch");
        check(s2.compiledPlanHits() == 0L, "2->1->2 batch 2 does not apply compiled plan");
        check(compiler.cacheSize() == 1, "2->1->2 batch 2 keeps compiled plan in cache");
        check(compiler.negativeCacheHits() == 0L, "2->1->2 batch 2 never negative-caches stock contention");
        check(
            compiler.fallbackCount(CompiledChainPlan.FallbackReason.STOCK_CONTENTION) == 1L,
            "2->1->2 batch 2 records STOCK_CONTENTION fallback");
        assertRngTailEqual(new Random(seed2), s2.randomForTest(), "2->1->2 batch 2 contended preflight RNG untouched");

        // Batch 3: stock = 2 -> immediate hot recovery matching oracle + RNG tail
        long seed3 = 3003L;
        CenterPlanner.Session o3 = createSession(
            graphs,
            items(stack(raw, 2)),
            NO_FLUIDS,
            counts,
            3,
            1,
            seed3,
            null,
            1L);
        CenterPlanner.Batch ob3 = runToCompletion(o3);

        CenterPlanner.Session s3 = createSession(
            graphs,
            items(stack(raw, 2)),
            NO_FLUIDS,
            counts,
            3,
            1,
            seed3,
            compiler,
            1L);
        CenterPlanner.Batch b3 = runToCompletion(s3);
        check(
            s3.compiledPlanHits() == 1L && compiler.appliedPlans() == 1L,
            "2->1->2 batch 3 recovers immediately on hot path");
        assertBatchesEqual(ob3, b3, "2->1->2 batch 3 recovery");
        assertRngTailEqual(o3.randomForTest(), s3.randomForTest(), "2->1->2 batch 3 recovery RNG tail");
    }

    /**
     * Deterministic seed sweep 0..99 plus Stage 1A binomial boundary counterexamples
     * (BASE_WORK=4096 vs 4097, geometric vs Devroye, p>0.5 complement, spare Gaussian cache).
     */
    private static void deterministicSeedSweepAndStage1ACounterexample() throws Exception {
        Item raw = item("sweep_raw", true);
        Item crushed = item("sweep_crushed", false);
        Item dust = item("sweep_dust", false);
        Item byprodA = item("sweep_byprod_a", false);
        Item byprodB = item("sweep_byprod_b", false);

        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(raw, 1))
                .itemOutputs(stack(crushed, 2))
                .duration(40)
                .eut(8)
                .addTo(CenterProcess.CRUSHER.recipes())
                .isEmpty(),
            "register crusher step for seed sweep");
        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(crushed, 1))
                .itemOutputs(stack(dust, 1), stack(byprodA, 1), stack(byprodB, 1))
                .outputChances(10000, 5000, 2500)
                .duration(60)
                .eut(16)
                .addTo(CenterProcess.SIFTER.recipes())
                .isEmpty(),
            "register sifter step for seed sweep");

        CenterGraph g = graph(node(CenterProcess.CRUSHER, 1), node(CenterProcess.SIFTER, CenterGraph.BUS));
        List<CenterGraph> graphs = Collections.singletonList(g);
        int[][] counts = modules(g, 1);
        ItemStack[] sweepFixture = items(stack(raw, 64));

        ChainCompiler<ItemId, FluidId, GTRecipe> compiler = new ChainCompiler<>(16);
        // Warm cache once on seed 0 (cold), then sweep seeds 0..99 on hot path.
        CenterPlanner.Session warmCold = createSession(graphs, sweepFixture, NO_FLUIDS, counts, 3, 1, 0L, compiler, 1L);
        CenterPlanner.Batch warmColdBatch = runToCompletion(warmCold);
        CenterPlanner.Session warmOracle = createSession(graphs, sweepFixture, NO_FLUIDS, counts, 3, 1, 0L, null, 1L);
        CenterPlanner.Batch warmOracleBatch = runToCompletion(warmOracle);
        check(compiler.cacheSize() == 1, "seed sweep warms compiled cache");
        assertFullSessionParity(
            warmOracle,
            warmOracleBatch,
            warmCold,
            warmColdBatch,
            sweepFixture,
            NO_FLUIDS,
            "seed sweep cold seed=0");

        for (long seed = 0L; seed < 100L; seed++) {
            CenterPlanner.Session oracle = createSession(graphs, sweepFixture, NO_FLUIDS, counts, 3, 1, seed, null, 1L);
            CenterPlanner.Batch oracleBatch = runToCompletion(oracle);
            CenterPlanner.Session hot = createSession(
                graphs,
                sweepFixture,
                NO_FLUIDS,
                counts,
                3,
                1,
                seed,
                compiler,
                1L);
            CenterPlanner.Batch hotBatch = runToCompletion(hot);
            check(hot.compiledPlanHits() == 1L, "seed sweep hot hit for seed=" + seed);
            assertFullSessionParity(
                oracle,
                oracleBatch,
                hot,
                hotBatch,
                sweepFixture,
                NO_FLUIDS,
                "seed sweep seed=" + seed);
        }

        // Stage 1A counterexample: single-step crossing BASE_WORK=4096 -> 4097 with Devroye (50%, 75% complement, 1%)
        // and geometric (0.78%, 4097*0.0078=31.9566 < 32) slots in the same recipe.
        Item s1aRaw = item("s1a_raw", true);
        Item s1aMain = item("s1a_main", false);
        Item s1aHalf = item("s1a_half", false);
        Item s1aComp = item("s1a_comp", false);
        Item s1aOnePct = item("s1a_onepct", false);
        Item s1aSubThresh = item("s1a_subthresh", false);
        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(s1aRaw, 1))
                .itemOutputs(
                    stack(s1aMain, 1),
                    stack(s1aHalf, 1),
                    stack(s1aComp, 1),
                    stack(s1aOnePct, 1),
                    stack(s1aSubThresh, 1))
                .outputChances(10000, 5000, 7500, 100, 78)
                .duration(40)
                .eut(8)
                .addTo(CenterProcess.SIFTER.recipes())
                .isEmpty(),
            "register Stage 1A counterexample sifter recipe");

        CenterGraph s1aGraph = graph(node(CenterProcess.SIFTER, CenterGraph.BUS));
        List<CenterGraph> s1aGraphs = Collections.singletonList(s1aGraph);
        int[][] s1aCounts = modules(s1aGraph, 1);
        ChainCompiler<ItemId, FluidId, GTRecipe> s1aCompiler = new ChainCompiler<>(8);
        int[] boundaryRoots = { 4096, 4097 };
        long[] boundarySeeds = { 0L, 1L, 42L, 0x51A61AL };
        for (int roots : boundaryRoots) {
            ItemStack[] fixture = items(stack(s1aRaw, roots));
            for (long seed : boundarySeeds) {
                CenterPlanner.Session oracle = createSession(
                    s1aGraphs,
                    fixture,
                    NO_FLUIDS,
                    s1aCounts,
                    3,
                    200,
                    seed,
                    null,
                    1L);
                CenterPlanner.Batch oracleBatch = runToCompletion(oracle);
                CenterPlanner.Session run = createSession(
                    s1aGraphs,
                    fixture,
                    NO_FLUIDS,
                    s1aCounts,
                    3,
                    200,
                    seed,
                    s1aCompiler,
                    1L);
                CenterPlanner.Batch runBatch = runToCompletion(run);
                assertFullSessionParity(
                    oracle,
                    oracleBatch,
                    run,
                    runBatch,
                    fixture,
                    NO_FLUIDS,
                    "Stage1A counterexample roots=" + roots + " seed=" + seed);
            }
        }
        check(
            s1aCompiler.appliedPlans() >= 7L,
            "Stage 1A counterexample exercises compiled hot path across boundaries");
    }

    /**
     * Verifies live-session fallback reasons (STOCK_CONTENTION, WORK_LIMIT_EXCEEDED) and
     * preflight mineralYieldBonus ARITHMETIC_OVERFLOW with zero RNG consumption on fallback.
     */
    private static void liveSessionFallbackReasonsZeroRng() throws Exception {
        Item raw = item("fb_raw", true);
        Item mid = item("fb_mid", false);
        Item out = item("fb_out", false);
        Item byprod = item("fb_byprod", false);

        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(raw, 3))
                .itemOutputs(stack(mid, 2))
                .duration(40)
                .eut(8)
                .addTo(CenterProcess.CRUSHER.recipes())
                .isEmpty(),
            "register fallback crusher step");
        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(mid, 1))
                .itemOutputs(stack(out, 1), stack(byprod, 1))
                .outputChances(10000, 5000)
                .duration(40)
                .eut(8)
                .addTo(CenterProcess.SIFTER.recipes())
                .isEmpty(),
            "register fallback sifter step");

        CenterGraph g = graph(node(CenterProcess.CRUSHER, 1), node(CenterProcess.SIFTER, CenterGraph.BUS));
        List<CenterGraph> graphs = Collections.singletonList(g);
        int[][] counts = modules(g, 1);
        ChainCompiler<ItemId, FluidId, GTRecipe> compiler = new ChainCompiler<>(8);

        // Compile plan with roots=6 (rootUnit=3, 2 batches).
        CenterPlanner.Session warm = createSession(
            graphs,
            items(stack(raw, 6)),
            NO_FLUIDS,
            counts,
            3,
            1,
            77L,
            compiler,
            1L);
        check(runToCompletion(warm) != null && compiler.cacheSize() == 1, "fallback fixture compiles plan");

        // 1. STOCK_CONTENTION (roots=2 < rootUnit=3): zero RNG consumption, not negative-cached.
        long scSeed = 7701L;
        ItemStack[] scItems = items(stack(raw, 2));
        CenterPlanner.Session scOracle = createSession(graphs, scItems, NO_FLUIDS, counts, 3, 1, scSeed, null, 1L);
        CenterPlanner.Batch scOracleBatch = runToCompletion(scOracle);
        CenterPlanner.Session scRun = createSession(graphs, scItems, NO_FLUIDS, counts, 3, 1, scSeed, compiler, 1L);
        CenterPlanner.Batch scRunBatch = runToCompletion(scRun);
        check(
            compiler.fallbackCount(CompiledChainPlan.FallbackReason.STOCK_CONTENTION) == 1L,
            "live session records STOCK_CONTENTION fallback");
        check(
            compiler.negativeCacheHits() == 0L && compiler.cacheSize() == 1,
            "STOCK_CONTENTION never negative-caches");
        assertFullSessionParity(
            scOracle,
            scOracleBatch,
            scRun,
            scRunBatch,
            scItems,
            NO_FLUIDS,
            "fallback STOCK_CONTENTION");
        // assertFullSessionParity consumed the 4-call RNG tail on scRun; verify zero RNG was consumed before that.
        Random scExpectedAfterTail = new Random(scSeed);
        scExpectedAfterTail.nextLong();
        scExpectedAfterTail.nextGaussian();
        scExpectedAfterTail.nextDouble();
        scExpectedAfterTail.nextGaussian();
        assertRngTailEqual(scExpectedAfterTail, scRun.randomForTest(), "STOCK_CONTENTION zero RNG drift");

        // 2. WORK_LIMIT_EXCEEDED: tight workLimit triggers preflight WORK_LIMIT_EXCEEDED before RNG.
        long wlSeed = 7702L;
        ItemStack[] wlItems = items(stack(raw, 30));
        CenterPlanner.Session wlOracle = createSession(graphs, wlItems, NO_FLUIDS, counts, 3, 1, wlSeed, null, 1L);
        while (!(Boolean) CenterContractHelpers.get(wlOracle, "boostConfigured")) {
            wlOracle.advance(1, Long.MAX_VALUE);
        }
        CenterContractHelpers.set(wlOracle, "workLimit", 5);
        CenterPlanner.Batch wlOracleBatch = runToCompletion(wlOracle);

        CenterPlanner.Session wlRun = createSession(graphs, wlItems, NO_FLUIDS, counts, 3, 1, wlSeed, compiler, 1L);
        while (!(Boolean) CenterContractHelpers.get(wlRun, "boostConfigured")) {
            wlRun.advance(1, Long.MAX_VALUE);
        }
        CenterContractHelpers.set(wlRun, "workLimit", 5);
        CenterPlanner.Batch wlRunBatch = runToCompletion(wlRun);
        check(
            compiler.fallbackCount(CompiledChainPlan.FallbackReason.WORK_LIMIT_EXCEEDED) == 1L,
            "live session records WORK_LIMIT_EXCEEDED fallback");
        check(
            wlRunBatch == null && wlRun.compiledPlanHits() == 0L,
            "WORK_LIMIT_EXCEEDED falls back without applying plan");
        assertFullSessionParity(
            wlOracle,
            wlOracleBatch,
            wlRun,
            wlRunBatch,
            wlItems,
            NO_FLUIDS,
            "fallback WORK_LIMIT_EXCEEDED");
        // assertFullSessionParity consumed the 4-call RNG tail on wlRun; verify zero RNG was consumed before that.
        Random wlExpectedAfterTail = new Random(wlSeed);
        wlExpectedAfterTail.nextLong();
        wlExpectedAfterTail.nextGaussian();
        wlExpectedAfterTail.nextDouble();
        wlExpectedAfterTail.nextGaussian();
        assertRngTailEqual(wlExpectedAfterTail, wlRun.randomForTest(), "WORK_LIMIT_EXCEEDED zero RNG drift");

        // 3. ARITHMETIC_OVERFLOW on mineralYieldBonus scaling in preflight(): zero RNG consumption.
        CompiledChainPlan.PlanCacheKey<String> ovKey = new CompiledChainPlan.PlanCacheKey<>(
            1L,
            999L,
            3,
            4500,
            8192L,
            false,
            false,
            false,
            "item:root",
            0,
            0,
            0L);
        CompiledChainPlan<String, String, String> ovPlan = CompiledChainPlan.compiled(
            ovKey,
            1L,
            Collections.singletonList(new CompiledChainPlan.ResourceAmount<>("item:root", 1L, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            Collections.singletonList(
                new CompiledChainPlan.ProbabilisticOutput<>("item:bonus_huge", Long.MAX_VALUE / 4L, 10000, true, true)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            Collections.singletonList(
                new CompiledChainPlan.CompiledStep<>(0, 1L, 0, 0, "r", 1L, 20, 8L, true, 8L, 20.0, 10L, 10L)),
            1,
            8L,
            10L,
            10L,
            20.0);
        Map<String, Long> ovItems = Collections.singletonMap("item:root", 2L);
        Map<String, Long> ovFluids = Collections.emptyMap();
        check(
            !ovPlan.preflight(2L, ovItems, ovFluids, 4.0, false).ok
                && ovPlan.preflight(2L, ovItems, ovFluids, 4.0, false).fallbackReason
                    == CompiledChainPlan.FallbackReason.ARITHMETIC_OVERFLOW,
            "preflight catches mineralYieldBonus scaling overflow");
        check(
            ovPlan.preflight(2L, ovItems, ovFluids, Double.POSITIVE_INFINITY, false).fallbackReason
                == CompiledChainPlan.FallbackReason.ARITHMETIC_OVERFLOW
                && ovPlan.preflight(2L, ovItems, ovFluids, Double.NaN, false).fallbackReason
                    == CompiledChainPlan.FallbackReason.ARITHMETIC_OVERFLOW,
            "preflight catches non-finite mineralYieldBonus");
        Random ovRng = new Random(7703L);
        CompiledChainPlan.EvaluationResult<String, String> ovEval = ovPlan
            .evaluate(2L, ovItems, ovFluids, 4.0, false, ovRng);
        check(
            !ovEval.usedCompiledPlan && ovEval.fallbackReason == CompiledChainPlan.FallbackReason.ARITHMETIC_OVERFLOW,
            "evaluate returns ARITHMETIC_OVERFLOW on mineralYieldBonus overflow");
        assertRngTailEqual(new Random(7703L), ovRng, "mineralYieldBonus overflow zero RNG drift");
    }

    /**
     * Forked single-graph chain critical path parity:
     * Step 0 (40t) splits into Branch A (100t) and Branch B (60t) at Node 1;
     * critical path must be max(40+100, 40+60)=140t rather than sum 40+100+60=200t.
     */
    private static void forkedSingleGraphCriticalPathParity() throws Exception {
        Item raw = item("fork_raw", true);
        Item midA = item("fork_mid_a", false);
        Item midB = item("fork_mid_b", false);
        Item outA = item("fork_out_a", false);
        Item outB = item("fork_out_b", false);
        Item byprodA = item("fork_byprod_a", false);
        Item byprodB = item("fork_byprod_b", false);

        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(raw, 1))
                .itemOutputs(stack(midA, 1), stack(midB, 1))
                .duration(40)
                .eut(8)
                .addTo(CenterProcess.CRUSHER.recipes())
                .isEmpty(),
            "register forked crusher split step");
        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(midA, 1))
                .itemOutputs(stack(outA, 1), stack(byprodA, 1))
                .outputChances(10000, 4000)
                .duration(100)
                .eut(8)
                .addTo(CenterProcess.SIFTER.recipes())
                .isEmpty(),
            "register forked sifter branch A");
        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(midB, 1))
                .itemOutputs(stack(outB, 1), stack(byprodB, 1))
                .outputChances(10000, 3000)
                .duration(60)
                .eut(8)
                .addTo(CenterProcess.SIFTER.recipes())
                .isEmpty(),
            "register forked sifter branch B");

        CenterGraph g = graph(node(CenterProcess.CRUSHER, 1), node(CenterProcess.SIFTER, CenterGraph.BUS));
        List<CenterGraph> graphs = Collections.singletonList(g);
        int[][] counts = modules(g, 1);
        ItemStack[] fixture = items(stack(raw, 32));
        long seed = 8801L;

        CenterPlanner.Session oracle = createSession(graphs, fixture, NO_FLUIDS, counts, 3, 1, seed, null, 1L);
        CenterPlanner.Batch oracleBatch = runToCompletion(oracle);
        check(oracleBatch != null && oracleBatch.roots == 32, "forked oracle succeeds");

        ChainCompiler<ItemId, FluidId, GTRecipe> compiler = new ChainCompiler<>(8);
        CenterPlanner.Session cold = createSession(graphs, fixture, NO_FLUIDS, counts, 3, 1, seed, compiler, 1L);
        CenterPlanner.Batch coldBatch = runToCompletion(cold);
        check(compiler.cacheSize() == 1, "forked single-graph chain compiles");
        assertFullSessionParity(oracle, oracleBatch, cold, coldBatch, fixture, NO_FLUIDS, "forked chain cold");

        CenterPlanner.Session oracleHot = createSession(graphs, fixture, NO_FLUIDS, counts, 3, 1, seed, null, 1L);
        CenterPlanner.Batch oracleHotBatch = runToCompletion(oracleHot);
        CenterPlanner.Session hot = createSession(graphs, fixture, NO_FLUIDS, counts, 3, 1, seed, compiler, 1L);
        CenterPlanner.Batch hotBatch = runToCompletion(hot);
        check(hot.compiledPlanHits() == 1L, "forked single-graph chain hits compiled fast path");
        assertFullSessionParity(oracleHot, oracleHotBatch, hot, hotBatch, fixture, NO_FLUIDS, "forked chain hot");
    }

    /**
     * Pure-fluid chain parity: fluid root -> intermediate fluid -> output fluid + probabilistic item.
     */
    private static void pureFluidChainParity() throws Exception {
        Fluid fIn = registerFluid("gtsr_compiled_session_fluid_in", "register pure-fluid input");
        Fluid fMid = registerFluid("gtsr_compiled_session_fluid_mid", "register pure-fluid intermediate");
        Fluid fOut = registerFluid("gtsr_compiled_session_fluid_out", "register pure-fluid output");
        Item byprod = item("fluid_byprod", false);

        check(
            !GTValues.RA.stdBuilder()
                .fluidInputs(new FluidStack(fIn, 1000))
                .fluidOutputs(new FluidStack(fMid, 500))
                .duration(40)
                .eut(8)
                .addTo(CenterProcess.CENTRIFUGE.recipes())
                .isEmpty(),
            "register pure-fluid step 0");
        check(
            !GTValues.RA.stdBuilder()
                .fluidInputs(new FluidStack(fMid, 500))
                .fluidOutputs(new FluidStack(fOut, 250))
                .itemOutputs(stack(byprod, 1))
                .outputChances(5000)
                .duration(60)
                .eut(8)
                .addTo(CenterProcess.CENTRIFUGE.recipes())
                .isEmpty(),
            "register pure-fluid step 1");

        CenterGraph g = new CenterGraph(
            0,
            true,
            Collections.singletonList("fluid:" + fIn.getName()),
            Arrays.asList(node(CenterProcess.CENTRIFUGE, 1), node(CenterProcess.CENTRIFUGE, CenterGraph.BUS)));
        List<CenterGraph> graphs = Collections.singletonList(g);
        int[][] counts = modules(g, 1);
        ItemStack[] initialItems = new ItemStack[0];
        FluidStack[] initialFluids = fluids(new FluidStack(fIn, 10000));
        long seed = 9001L;

        CenterPlanner.Session oracle = createSession(graphs, initialItems, initialFluids, counts, 3, 1, seed, null, 1L);
        CenterPlanner.Batch oracleBatch = runToCompletion(oracle);
        check(oracleBatch != null, "pure-fluid oracle produces batch");

        ChainCompiler<ItemId, FluidId, GTRecipe> compiler = new ChainCompiler<>(8);
        CenterPlanner.Session compiled = createSession(
            graphs,
            initialItems,
            initialFluids,
            counts,
            3,
            1,
            seed,
            compiler,
            1L);
        CenterPlanner.Batch compiledBatch = runToCompletion(compiled);
        check(compiled.compiledPlanHits() == 0L, "pure-fluid chain bypasses item-only fast path cleanly");
        assertFullSessionParity(
            oracle,
            oracleBatch,
            compiled,
            compiledBatch,
            initialItems,
            initialFluids,
            "pure-fluid chain");
    }

    /**
     * Secondary-boost parity: mineralYieldBonus active on Sifter byproduct slots.
     */
    private static void secondaryBoostParity() throws Exception {
        Item raw = item("secboost_raw", true);
        Item crushed = item("secboost_crushed", false);
        Item dust = item("secboost_dust", false);
        Item byprodA = item("secboost_byprod_a", false);
        Item byprodB = item("secboost_byprod_b", false);

        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(raw, 1))
                .itemOutputs(stack(crushed, 2))
                .duration(30)
                .eut(8)
                .addTo(CenterProcess.CRUSHER.recipes())
                .isEmpty(),
            "register secondary-boost crusher step");
        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(crushed, 1))
                .itemOutputs(stack(dust, 1), stack(byprodA, 1), stack(byprodB, 1))
                .outputChances(10000, 5000, 2500)
                .duration(50)
                .eut(16)
                .addTo(CenterProcess.SIFTER.recipes())
                .isEmpty(),
            "register secondary-boost sifter step");

        CenterGraph g = graph(node(CenterProcess.CRUSHER, 1), node(CenterProcess.SIFTER, CenterGraph.BUS));
        List<CenterGraph> graphs = Collections.singletonList(g);
        int[][] counts = modules(g, 1);
        Fluid secFluid = CenterPlanner.boostFluid(3);
        FluidStack[] initialFluids = NO_FLUIDS;
        if (secFluid != null) {
            counts[CenterModule.SPEED.ordinal() + 3][2] = 4;
            initialFluids = fluids(new FluidStack(secFluid, 10000));
        }
        ItemStack[] fixture = items(stack(raw, 80));
        long seed = 9101L;

        CenterPlanner.Session oracle = createSession(graphs, fixture, initialFluids, counts, 3, 1, seed, null, 1L);
        if (secFluid == null) ((double[]) CenterContractHelpers.get(oracle, "gain"))[3] = 20.0;
        CenterPlanner.Batch oracleBatch = runToCompletion(oracle);
        check(oracleBatch != null && !oracleBatch.bonuses.isEmpty(), "secondary-boost oracle produces bonus outputs");

        ChainCompiler<ItemId, FluidId, GTRecipe> compiler = new ChainCompiler<>(8);
        CenterPlanner.Session cold = createSession(graphs, fixture, initialFluids, counts, 3, 1, seed, compiler, 1L);
        if (secFluid == null) ((double[]) CenterContractHelpers.get(cold, "gain"))[3] = 20.0;
        CenterPlanner.Batch coldBatch = runToCompletion(cold);
        check(compiler.cacheSize() == 1, "secondary-boost cold compiles plan");
        assertFullSessionParity(oracle, oracleBatch, cold, coldBatch, fixture, initialFluids, "secondary-boost cold");

        CenterPlanner.Session oracleHot = createSession(graphs, fixture, initialFluids, counts, 3, 1, seed, null, 1L);
        if (secFluid == null) ((double[]) CenterContractHelpers.get(oracleHot, "gain"))[3] = 20.0;
        CenterPlanner.Batch oracleHotBatch = runToCompletion(oracleHot);
        CenterPlanner.Session hot = createSession(graphs, fixture, initialFluids, counts, 3, 1, seed, compiler, 1L);
        if (secFluid == null) ((double[]) CenterContractHelpers.get(hot, "gain"))[3] = 20.0;
        CenterPlanner.Batch hotBatch = runToCompletion(hot);
        check(hot.compiledPlanHits() == 1L, "secondary-boost hot applies compiled plan");
        assertFullSessionParity(
            oracleHot,
            oracleHotBatch,
            hot,
            hotBatch,
            fixture,
            initialFluids,
            "secondary-boost hot");
    }

    /**
     * NBT item parity: two distinct NBT tags on the same Item must isolate cache keys and match oracle bit-for-bit.
     */
    private static void nbtItemParity() throws Exception {
        Item raw = item("nbt_raw", true);
        Item outAlpha = item("nbt_out_alpha", false);
        Item byprodAlpha = item("nbt_byprod_alpha", false);
        Item outBeta = item("nbt_out_beta", false);
        Item byprodBeta = item("nbt_byprod_beta", false);

        ItemStack alphaIn = taggedStr(raw, 1, "grade", "alpha");
        ItemStack betaIn = taggedStr(raw, 1, "grade", "beta");

        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(alphaIn.copy())
                .itemOutputs(stack(outAlpha, 1), stack(byprodAlpha, 1))
                .outputChances(10000, 5000)
                .duration(40)
                .eut(8)
                .addTo(CenterProcess.SIFTER.recipes())
                .isEmpty(),
            "register NBT alpha recipe");
        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(betaIn.copy())
                .itemOutputs(stack(outBeta, 1), stack(byprodBeta, 1))
                .outputChances(10000, 3500)
                .duration(50)
                .eut(8)
                .addTo(CenterProcess.SIFTER.recipes())
                .isEmpty(),
            "register NBT beta recipe");

        CenterGraph g = graph(node(CenterProcess.SIFTER, CenterGraph.BUS));
        List<CenterGraph> graphs = Collections.singletonList(g);
        int[][] counts = modules(g, 1);
        ChainCompiler<ItemId, FluidId, GTRecipe> compiler = new ChainCompiler<>(8);

        ItemStack[] alphaFixture = items(taggedStr(raw, 24, "grade", "alpha"));
        ItemStack[] betaFixture = items(taggedStr(raw, 24, "grade", "beta"));

        for (int pass = 0; pass < 2; pass++) {
            long seedA = 9200L + pass;
            CenterPlanner.Session oA = createSession(graphs, alphaFixture, NO_FLUIDS, counts, 3, 1, seedA, null, 1L);
            CenterPlanner.Batch obA = runToCompletion(oA);
            CenterPlanner.Session cA = createSession(
                graphs,
                alphaFixture,
                NO_FLUIDS,
                counts,
                3,
                1,
                seedA,
                compiler,
                1L);
            CenterPlanner.Batch cbA = runToCompletion(cA);
            if (pass == 1) check(cA.compiledPlanHits() == 1L, "NBT alpha hot pass hits compiled plan");
            assertFullSessionParity(oA, obA, cA, cbA, alphaFixture, NO_FLUIDS, "NBT alpha pass=" + pass);

            long seedB = 9210L + pass;
            CenterPlanner.Session oB = createSession(graphs, betaFixture, NO_FLUIDS, counts, 3, 1, seedB, null, 1L);
            CenterPlanner.Batch obB = runToCompletion(oB);
            CenterPlanner.Session cB = createSession(graphs, betaFixture, NO_FLUIDS, counts, 3, 1, seedB, compiler, 1L);
            CenterPlanner.Batch cbB = runToCompletion(cB);
            if (pass == 1) check(cB.compiledPlanHits() == 1L, "NBT beta hot pass hits compiled plan");
            assertFullSessionParity(oB, obB, cB, cbB, betaFixture, NO_FLUIDS, "NBT beta pass=" + pass);
        }
        check(compiler.cacheSize() == 2, "distinct NBT tags compile to distinct cache entries");
    }

    /**
     * Disabled recipe invalidation parity: disabling a live recipe evicts the cached plan via liveness guard
     * and matches oracle (null batch, block flags, leftover stock, untouched RNG).
     */
    private static void disabledRecipeInvalidationParity() throws Exception {
        Item raw = item("disable_raw", true);
        Item out = item("disable_out", false);
        Item byprod = item("disable_byprod", false);

        Collection<GTRecipe> added = GTValues.RA.stdBuilder()
            .itemInputs(stack(raw, 1))
            .itemOutputs(stack(out, 1), stack(byprod, 1))
            .outputChances(10000, 5000)
            .duration(40)
            .eut(8)
            .addTo(CenterProcess.SIFTER.recipes());
        check(!added.isEmpty(), "register disableable recipe");
        GTRecipe recipe = added.iterator()
            .next();

        CenterGraph g = graph(node(CenterProcess.SIFTER, CenterGraph.BUS));
        List<CenterGraph> graphs = Collections.singletonList(g);
        int[][] counts = modules(g, 1);
        ItemStack[] fixture = items(stack(raw, 16));
        ChainCompiler<ItemId, FluidId, GTRecipe> compiler = new ChainCompiler<>(8);

        // Cold + Hot while enabled
        check(
            runToCompletion(createSession(graphs, fixture, NO_FLUIDS, counts, 3, 1, 9301L, compiler, 1L)) != null,
            "disabled-recipe test cold succeeds");
        CenterPlanner.Session hotEnabled = createSession(graphs, fixture, NO_FLUIDS, counts, 3, 1, 9302L, compiler, 1L);
        check(
            runToCompletion(hotEnabled) != null && hotEnabled.compiledPlanHits() == 1L,
            "disabled-recipe test hot hits before disable");

        recipe.mEnabled = false;
        try {
            long seed = 9303L;
            CenterPlanner.Session oracle = createSession(graphs, fixture, NO_FLUIDS, counts, 3, 1, seed, null, 1L);
            CenterPlanner.Batch oracleBatch = runToCompletion(oracle);
            CenterPlanner.Session afterDisable = createSession(
                graphs,
                fixture,
                NO_FLUIDS,
                counts,
                3,
                1,
                seed,
                compiler,
                1L);
            CenterPlanner.Batch afterDisableBatch = runToCompletion(afterDisable);
            check(
                afterDisable.compiledPlanHits() == 0L && compiler.evictions() >= 1L,
                "disabled recipe evicts cached plan via liveness guard");
            assertFullSessionParity(
                oracle,
                oracleBatch,
                afterDisable,
                afterDisableBatch,
                fixture,
                NO_FLUIDS,
                "disabled recipe");
            Random disableExpectedAfterTail = new Random(seed);
            disableExpectedAfterTail.nextLong();
            disableExpectedAfterTail.nextGaussian();
            disableExpectedAfterTail.nextDouble();
            disableExpectedAfterTail.nextGaussian();
            assertRngTailEqual(
                disableExpectedAfterTail,
                afterDisable.randomForTest(),
                "disabled recipe zero RNG drift");
        } finally {
            recipe.mEnabled = true;
        }
    }

    /**
     * Module change invalidation parity: upgrading module grade changes fingerprint & tick multiplier,
     * and removing required module matches oracle blockedByMissingModule flag + untouched RNG.
     */
    private static void moduleChangeInvalidationParity() throws Exception {
        Item raw = item("modchg_raw", true);
        Item out = item("modchg_out", false);
        Item byprod = item("modchg_byprod", false);

        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(raw, 1))
                .itemOutputs(stack(out, 1), stack(byprod, 1))
                .outputChances(10000, 5000)
                .duration(120)
                .eut(8)
                .addTo(CenterProcess.SIFTER.recipes())
                .isEmpty(),
            "register module-change sifter recipe");

        CenterGraph g = graph(node(CenterProcess.SIFTER, CenterGraph.BUS));
        List<CenterGraph> graphs = Collections.singletonList(g);
        int[][] countsG1 = modules(g, 1);
        int[][] countsG3 = modules(g, 3);
        int[][] countsEmpty = new int[CenterModule.values().length][3];
        ItemStack[] fixture = items(stack(raw, 20));
        ChainCompiler<ItemId, FluidId, GTRecipe> compiler = new ChainCompiler<>(8);

        // Grade 1: Cold + Hot
        long seed1 = 9401L;
        CenterPlanner.Session o1 = createSession(graphs, fixture, NO_FLUIDS, countsG1, 3, 1, seed1, null, 1L);
        CenterPlanner.Batch ob1 = runToCompletion(o1);
        runToCompletion(createSession(graphs, fixture, NO_FLUIDS, countsG1, 3, 1, seed1, compiler, 1L));
        CenterPlanner.Session h1 = createSession(graphs, fixture, NO_FLUIDS, countsG1, 3, 1, seed1, compiler, 1L);
        CenterPlanner.Batch hb1 = runToCompletion(h1);
        check(h1.compiledPlanHits() == 1L, "module-change Grade 1 hot hit");
        assertFullSessionParity(o1, ob1, h1, hb1, fixture, NO_FLUIDS, "module-change Grade 1");

        // Grade 3: fingerprint changes -> recompiles and matches oracle
        long seed3 = 9403L;
        CenterPlanner.Session o3 = createSession(graphs, fixture, NO_FLUIDS, countsG3, 3, 1, seed3, null, 1L);
        CenterPlanner.Batch ob3 = runToCompletion(o3);
        CenterPlanner.Session c3 = createSession(graphs, fixture, NO_FLUIDS, countsG3, 3, 1, seed3, compiler, 1L);
        CenterPlanner.Batch cb3 = runToCompletion(c3);
        check(c3.compiledPlanHits() == 0L && compiler.cacheSize() == 2, "module-change Grade 3 misses G1 and compiles");
        assertFullSessionParity(o3, ob3, c3, cb3, fixture, NO_FLUIDS, "module-change Grade 3 cold");

        CenterPlanner.Session o3Hot = createSession(graphs, fixture, NO_FLUIDS, countsG3, 3, 1, seed3, null, 1L);
        CenterPlanner.Batch ob3Hot = runToCompletion(o3Hot);
        CenterPlanner.Session h3 = createSession(graphs, fixture, NO_FLUIDS, countsG3, 3, 1, seed3, compiler, 1L);
        CenterPlanner.Batch hb3 = runToCompletion(h3);
        check(h3.compiledPlanHits() == 1L, "module-change Grade 3 hot hit");
        check(hb3.weightedTicks < hb1.weightedTicks, "Grade 3 module reduces weightedTicks vs Grade 1");
        assertFullSessionParity(o3Hot, ob3Hot, h3, hb3, fixture, NO_FLUIDS, "module-change Grade 3 hot");

        // Missing module: matches oracle blockedByMissingModule flag + untouched RNG
        long seedMissing = 9404L;
        CenterPlanner.Session oMissing = createSession(
            graphs,
            fixture,
            NO_FLUIDS,
            countsEmpty,
            3,
            1,
            seedMissing,
            null,
            1L);
        CenterPlanner.Batch obMissing = runToCompletion(oMissing);
        CenterPlanner.Session cMissing = createSession(
            graphs,
            fixture,
            NO_FLUIDS,
            countsEmpty,
            3,
            1,
            seedMissing,
            compiler,
            1L);
        CenterPlanner.Batch cbMissing = runToCompletion(cMissing);
        check(
            obMissing == null && cbMissing == null && cMissing.blockedByMissingModule(),
            "missing module blocks session cleanly");
        assertFullSessionParity(
            oMissing,
            obMissing,
            cMissing,
            cbMissing,
            fixture,
            NO_FLUIDS,
            "module-change missing module");
        Random missingExpectedAfterTail = new Random(seedMissing);
        missingExpectedAfterTail.nextLong();
        missingExpectedAfterTail.nextGaussian();
        missingExpectedAfterTail.nextDouble();
        missingExpectedAfterTail.nextGaussian();
        assertRngTailEqual(missingExpectedAfterTail, cMissing.randomForTest(), "missing module zero RNG drift");
    }

    /**
     * Short-aux multi-step chain parity (1D P0 regression):
     * Step 0: 1 raw -> 2 crushed; Step 1: 1 crushed + 100L washFluid -> 1 dust (100%) + 1 byprod (50%).
     * When downstream aux is short (raw=10, washFluid=600L), compiled preflight must fall back to
     * STOCK_CONTENTION before RNG so the greedy interpreter consumes all 10 raw and emits 14 leftover crushed.
     */
    private static void shortAuxMultiStepParity() throws Exception {
        Item raw = item("shortaux_raw", true);
        Item crushed = item("shortaux_crushed", false);
        Fluid washFluid = registerFluid("gtsr_compiled_session_shortaux_wash", "register short-aux wash fluid");
        Item dust = item("shortaux_dust", false);
        Item byprod = item("shortaux_byprod", false);

        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(raw, 1))
                .itemOutputs(stack(crushed, 2))
                .duration(40)
                .eut(8)
                .addTo(CenterProcess.CRUSHER.recipes())
                .isEmpty(),
            "register short-aux step 0 crusher");
        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(crushed, 1))
                .fluidInputs(new FluidStack(washFluid, 100))
                .itemOutputs(stack(dust, 1), stack(byprod, 1))
                .outputChances(10000, 5000)
                .duration(60)
                .eut(16)
                .addTo(CenterProcess.WASHER.recipes())
                .isEmpty(),
            "register short-aux step 1 ore washer");

        CenterGraph g = graph(node(CenterProcess.CRUSHER, 1), node(CenterProcess.WASHER, CenterGraph.BUS));
        List<CenterGraph> graphs = Collections.singletonList(g);
        int[][] counts = modules(g, 1);
        ChainCompiler<ItemId, FluidId, GTRecipe> compiler = new ChainCompiler<>(8);

        // Batch 1 & 2: ample aux fluid -> compiles and hits hot path
        ItemStack[] rawFixture = items(stack(raw, 10));
        FluidStack[] ampleFluids = fluids(new FluidStack(washFluid, 2000));
        long seedAmple = 9501L;
        CenterPlanner.Session oAmple = createSession(
            graphs,
            rawFixture,
            ampleFluids,
            counts,
            3,
            1,
            seedAmple,
            null,
            1L);
        CenterPlanner.Batch obAmple = runToCompletion(oAmple);
        CenterPlanner.Session coldAmple = createSession(
            graphs,
            rawFixture,
            ampleFluids,
            counts,
            3,
            1,
            seedAmple,
            compiler,
            1L);
        CenterPlanner.Batch coldAmpleBatch = runToCompletion(coldAmple);
        check(compiler.cacheSize() == 1, "short-aux ample batch compiles 2-step plan");
        assertFullSessionParity(
            oAmple,
            obAmple,
            coldAmple,
            coldAmpleBatch,
            rawFixture,
            ampleFluids,
            "short-aux ample cold");

        CenterPlanner.Session oAmpleHot = createSession(
            graphs,
            rawFixture,
            ampleFluids,
            counts,
            3,
            1,
            seedAmple,
            null,
            1L);
        CenterPlanner.Batch obAmpleHot = runToCompletion(oAmpleHot);
        CenterPlanner.Session hotAmple = createSession(
            graphs,
            rawFixture,
            ampleFluids,
            counts,
            3,
            1,
            seedAmple,
            compiler,
            1L);
        CenterPlanner.Batch hotAmpleBatch = runToCompletion(hotAmple);
        check(hotAmple.compiledPlanHits() == 1L, "short-aux ample batch hits hot path");
        assertFullSessionParity(
            oAmpleHot,
            obAmpleHot,
            hotAmple,
            hotAmpleBatch,
            rawFixture,
            ampleFluids,
            "short-aux ample hot");

        // Batch 3: short downstream aux fluid (raw=10, washFluid=600L -> only 6 of 20 crushed can be washed)
        FluidStack[] shortFluids = fluids(new FluidStack(washFluid, 600));
        long seedShort = 9502L;
        CenterPlanner.Session oShort = createSession(
            graphs,
            rawFixture,
            shortFluids,
            counts,
            3,
            1,
            seedShort,
            null,
            1L);
        CenterPlanner.Batch obShort = runToCompletion(oShort);
        check(
            obShort != null && obShort.roots == 10
                && sumItems(obShort.outputs).getOrDefault(CenterPlanner.itemKey(new ItemStack(crushed, 1, 0)), 0L)
                    == 14L,
            "short-aux oracle consumes all 10 roots and emits 14 leftover crushed");

        CenterPlanner.Session cShort = createSession(
            graphs,
            rawFixture,
            shortFluids,
            counts,
            3,
            1,
            seedShort,
            compiler,
            1L);
        CenterPlanner.Batch cbShort = runToCompletion(cShort);
        check(
            cShort.compiledPlanHits() == 0L
                && compiler.fallbackCount(CompiledChainPlan.FallbackReason.STOCK_CONTENTION) == 1L
                && compiler.cacheSize() == 1
                && compiler.negativeCacheHits() == 0L,
            "short-aux multi-step falls back to STOCK_CONTENTION without evicting or negative-caching plan");
        assertFullSessionParity(
            oShort,
            obShort,
            cShort,
            cbShort,
            rawFixture,
            shortFluids,
            "short-aux multi-step contention");

        // Batch 4: ample aux restored -> immediate hot recovery
        long seedRecover = 9503L;
        CenterPlanner.Session oRec = createSession(
            graphs,
            rawFixture,
            ampleFluids,
            counts,
            3,
            1,
            seedRecover,
            null,
            1L);
        CenterPlanner.Batch obRec = runToCompletion(oRec);
        CenterPlanner.Session hRec = createSession(
            graphs,
            rawFixture,
            ampleFluids,
            counts,
            3,
            1,
            seedRecover,
            compiler,
            1L);
        CenterPlanner.Batch hbRec = runToCompletion(hRec);
        check(hRec.compiledPlanHits() == 1L, "short-aux recovers immediately on hot path when aux is restored");
        assertFullSessionParity(oRec, obRec, hRec, hbRec, rawFixture, ampleFluids, "short-aux recovery");

        // Direct preflight check for multi-step downstream item aux shortage (zero-RNG STOCK_CONTENTION).
        CompiledChainPlan.PlanCacheKey<String> itemAuxKey = new CompiledChainPlan.PlanCacheKey<>(
            1L,
            1001L,
            3,
            4500,
            8192L,
            false,
            false,
            false,
            "item:root",
            0,
            0,
            0L);
        CompiledChainPlan<String, String, String> itemAuxPlan = CompiledChainPlan.compiled(
            itemAuxKey,
            1L,
            Arrays.asList(
                new CompiledChainPlan.ResourceAmount<>("item:root", 1L, false),
                new CompiledChainPlan.ResourceAmount<>("item:aux", 2L, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            Collections.singletonList(new CompiledChainPlan.ResourceAmount<>("item:out", 2L, false)),
            Collections
                .singletonList(new CompiledChainPlan.ProbabilisticOutput<>("item:byprod", 1L, 5000, false, false)),
            Collections.<CompiledChainPlan.ResourceAmount<String>>emptyList(),
            Arrays.asList(
                new CompiledChainPlan.CompiledStep<>(0, 1L, 0, 0, "r0", 1L, 40, 8L, true, 8L, 40.0, 10L, 10L),
                new CompiledChainPlan.CompiledStep<>(1, 1L, 1, 1, "r1", 2L, 60, 16L, true, 16L, 100.0, 10L, 10L)),
            3,
            16L,
            30L,
            30L,
            100.0);
        Map<String, Long> shortItemAux = new LinkedHashMap<>();
        shortItemAux.put("item:root", 10L);
        shortItemAux.put("item:aux", 6L);
        Random itemAuxRng = new Random(9504L);
        CompiledChainPlan.EvaluationResult<String, String> itemAuxEval = itemAuxPlan
            .evaluate(10L, shortItemAux, Collections.<String, Long>emptyMap(), 0.0, false, itemAuxRng);
        check(
            !itemAuxEval.usedCompiledPlan
                && itemAuxEval.fallbackReason == CompiledChainPlan.FallbackReason.STOCK_CONTENTION,
            "multi-step downstream item aux shortage returns STOCK_CONTENTION");
        assertRngTailEqual(new Random(9504L), itemAuxRng, "multi-step item aux STOCK_CONTENTION zero RNG drift");
    }
}
