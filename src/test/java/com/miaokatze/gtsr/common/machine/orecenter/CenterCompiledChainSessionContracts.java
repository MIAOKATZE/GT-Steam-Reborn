// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.NO_FLUIDS;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.complete;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.graph;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.items;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.modules;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.node;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.stack;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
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
            CenterPlanner.MAX_BATCH_ROOTS,
            batchRounds,
            null,
            0L,
            null,
            10,
            compiler,
            planEpoch);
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
}
