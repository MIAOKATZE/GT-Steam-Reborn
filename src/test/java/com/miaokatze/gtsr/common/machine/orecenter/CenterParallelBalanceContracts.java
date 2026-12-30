// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.graph;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.items;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.modules;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.node;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.stack;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.withFluidOverride;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.Materials;
import gregtech.api.recipe.RecipeMaps;

/** Native recipe/planner fixtures only: no client, server or world is started. */
public final class CenterParallelBalanceContracts {

    private static Method fixtureItem;
    private static Fluid fixtureWashFluid;
    private static int identity;

    private CenterParallelBalanceContracts() {}

    public static void main(String[] args) throws Exception {
        if (!CenterContractHelpers.enterNativeBootstrap(CenterParallelBalanceContracts.class, args)) return;
        CenterContractHelpers.bootstrapGt();
        // CenterProcess resolves most maps by registry name, so trigger native GT's map registration first.
        check(RecipeMaps.maceratorRecipes != null, "native GT recipe maps are initialized");
        fixtureItem = CenterContractHelpers.fixtureItemFactory();
        fixtureWashFluid = CenterContractHelpers
            .registerFluid("gtsr_parallel_contract_wash", "native wash fixture fluid registration");
        com.miaokatze.gtsr.ContractSupport.recordCheck();
        parallelAndHostGrades();
        packageGradesAndPeakThroughput();
        processAliases();
        mixedCategoryBills();
        constantRoundTime();
        ordinaryDurationFloor();
        fairAdmission();
        weightedOrigins();
        mergedOrigins();
        multipliedAndBranchedOutputs();
        fixedTargetBatching();
        weightedBatching();
        subTickBatching();
        processingBillsAndPowerGate();
        speedBoosterBilling();
        queueAndBoosterPayment();
        unchangedBoosterValues();
        numericBoundaries();
        tickRemainderBoundaries();
        CenterPlannerCacheContracts.run(fixtureItem);
        CenterLongQuantityContracts.run(fixtureItem);
        CenterCompiledChainSessionContracts.run();
        System.out.println("PASS center parallel balance: " + checks() + " checks(); game_started=false");
    }

    private static Item item(String name, boolean raw) throws Exception {
        int id = identity++;
        return CenterContractHelpers.registerItem(
            fixtureItem,
            "gtsr_parallel_contract:" + name + "_" + id,
            raw ? "rawOreParallelContract" + id : null);
    }

    private static void recipe(CenterProcess process, Item input, int duration, int eut, ItemStack... outputs) {
        FluidStack[] fluids = recipeFluids(process, 1);
        check(
            !GTValues.RA.stdBuilder()
                .itemInputs(stack(input, 1))
                .itemOutputs(outputs)
                .fluidInputs(fluids)
                .duration(duration)
                .eut(eut)
                .addTo(process.recipes())
                .isEmpty(),
            "native recipe registration: " + process);
        check(
            CenterPlanner.findRecipe(process.recipes(), items(stack(input, 1)), fluids, Math.max(8192, eut), 4500)
                != null,
            "native recipe lookup: " + process);
    }

    private static FluidStack[] recipeFluids(CenterProcess process, int amount) {
        return process == CenterProcess.WASHER || process == CenterProcess.SIMPLE_WASHER
            || process == CenterProcess.CHEMICAL_BATH ? new FluidStack[] { new FluidStack(fixtureWashFluid, amount) }
                : CenterContractHelpers.NO_FLUIDS;
    }

    private static CenterPlanner.Session session(List<CenterGraph> graphs, ItemStack[] inputs, int[][] modules,
        int tier, int sectors, int modifier, boolean queue, long power, FluidStack... fluids) {
        int rootLimit = CenterPlanner.MAX_BATCH_ROOTS;
        for (int retry = 0; retry < 128; retry++) {
            CenterPlanner.Session session = new CenterPlanner.Session(
                graphs,
                inputs,
                fluids,
                modules,
                tier,
                sectors,
                8192,
                power,
                4500,
                17,
                false,
                false,
                rootLimit,
                modifier);
            session.queueMode(queue);
            int slices = 0;
            while (!session.advance(7, Long.MAX_VALUE)) {
                if (++slices > 10000) throw new AssertionError("Bounded planning did not finish");
            }
            if (session.batch() != null) return session;
            int nextLimit = session.smallerRootLimit();
            if (nextLimit <= 0) return session;
            check(nextLimit < rootLimit, "controller-style batch retries monotonically reduce the root limit");
            rootLimit = nextLimit;
        }
        throw new AssertionError("Controller-style shrinking did not converge");
    }

    private static CenterPlanner.Session session(CenterGraph graph, ItemStack[] inputs, int[][] modules, int tier,
        int sectors, int modifier, boolean queue, long power, FluidStack... fluids) {
        return session(
            Collections.singletonList(graph),
            inputs,
            modules,
            tier,
            sectors,
            modifier,
            queue,
            power,
            fluids);
    }

    private static CenterPlanner.Batch batch(CenterGraph graph, ItemStack[] inputs, int grade, int tier) {
        return require(
            session(graph, inputs, modules(graph, grade), tier, 1, 1, false, Long.MAX_VALUE).batch(),
            "native fixture produces a batch");
    }

    private static CenterPlanner.Batch batch(CenterGraph graph, ItemStack[] inputs, int grade, int tier, int modifier,
        String desc, FluidStack... fluids) {
        return require(
            session(graph, inputs, modules(graph, grade), tier, 1, modifier, false, Long.MAX_VALUE, fluids).batch(),
            desc);
    }

    private static CenterPlanner.Batch require(CenterPlanner.Batch batch, String description) {
        check(batch != null, description);
        check(batch.ticks > 0 && batch.roots > 0 && batch.parallel > 0, "positive batch dimensions");
        check(
            batch.capacity >= batch.roots && batch.capacity >= batch.parallel
                && batch.capacity <= CenterPlanner.MAX_BATCH_ROOTS,
            "batch capacity bounds admitted inputs independently of physical parallel");
        check(
            batch.chargedRounds == 1 + (batch.roots - 1) / batch.parallel,
            "charged recipe batches use actual inputs divided by physical P");
        check(
            batch.energy == Math.addExact(batch.processingEnergy, batch.maintenanceEnergy),
            "electric total contains processing and maintenance exactly once");
        check(
            batch.steam == Math.addExact(batch.processingSteam, batch.maintenanceSteam),
            "steam total contains processing and maintenance exactly once");
        check(
            batch.processingEnergy >= 0 && batch.maintenanceEnergy >= 0
                && batch.processingSteam >= 0
                && batch.maintenanceSteam >= 0,
            "all bill components are nonnegative");
        return batch;
    }

    private static void parallelAndHostGrades() throws Exception {
        Item raw = item("host", true), output = item("host_product", false);
        recipe(CenterProcess.CRUSHER, raw, 9600, 2, stack(output, 1));
        CenterGraph graph = graph(node(CenterProcess.CRUSHER, CenterGraph.BUS));
        int[] parallel = { 240, 960, 2160, 5440, 1120, 1440 }, ticks = { 960, 384, 175, 88, 320, 256 };
        for (int tier = 0; tier < parallel.length; tier++) {
            CenterPlanner.Batch single = batch(graph, items(stack(raw, 1)), 1, tier);
            check(
                single.parallel == parallel[tier] && single.ticks == ticks[tier],
                "host tier " + tier + " uses the declared parallel and speed");
            for (int sectorCount = 1; sectorCount <= 6; sectorCount++) {
                CenterPlanner.Batch sectors = require(
                    session(graph, items(stack(raw, 1)), modules(graph, 1), tier, sectorCount, 1, false, Long.MAX_VALUE)
                        .batch(),
                    sectorCount + "-sector batch");
                check(
                    sectors.parallel == sectorCount * parallel[tier],
                    "sectors linearly multiply the host base parallel: " + sectorCount);
            }
        }
        for (int grade = 1; grade <= 3; grade++) {
            CenterPlanner.Batch upgraded = batch(graph, items(stack(raw, 1)), grade, 3);
            check(
                upgraded.ticks == new int[] { 88, 30, 10 }[grade - 1],
                "crusher package grade uses ten-percent time and divisor 1/3/10: " + grade);
        }
        int[][] logistics = modules(graph, 1);
        logistics[CenterModule.LOGISTICS.ordinal()] = new int[] { 2, 3, 4 };
        CenterPlanner.Batch expanded = require(
            session(graph, items(stack(raw, 1)), logistics, 3, 2, 1, false, Long.MAX_VALUE).batch(),
            "logistics batch");
        check(
            expanded.parallel == 5440 * 2 + 2 * 240 + 3 * 1440 + 4 * 11520,
            "logistics grades add their independent parallel per installed package");
        CenterPlanner.Batch base = batch(graph, items(stack(raw, 1)), 1, 3);
        check(expanded.ticks == base.ticks, "logistics and extra empty lanes cannot change one-chain time");
    }

    private static void packageGradesAndPeakThroughput() throws Exception {
        // Independent balance table: do not derive expected values from CenterModule's new accessors.
        CenterProcess[] processes = { CenterProcess.CRUSHER, CenterProcess.WASHER, CenterProcess.SIFTER,
            CenterProcess.CENTRIFUGE, CenterProcess.SMELTING, CenterProcess.THERMAL_CENTRIFUGE, CenterProcess.SEPARATOR,
            CenterProcess.ELECTROLYZER, CenterProcess.FLUID_EXTRACTOR, CenterProcess.REACTOR, CenterProcess.FURNACE,
            CenterProcess.DRYER };
        int[] timePercent = { 10, 10, 10, 50, 50, 50, 50, 50, 50, 75, 75, 50 };
        int[] energyPercent = { 50, 50, 50, 10, 10, 10, 10, 10, 10, 75, 75, 65 };
        int[] steamRate = { 2000, 500, 1000, 3000, 2000, 1000, 300, 1000, 600, 2400, 4000, 4000 };
        int[][] gradeSpeed = { { 1, 3, 10 }, { 1, 3, 10 }, { 1, 3, 10 }, { 1, 6, 48 }, { 1, 6, 48 }, { 1, 6, 48 },
            { 1, 6, 48 }, { 1, 6, 48 }, { 1, 6, 48 }, { 1, 9, 72 }, { 1, 9, 72 }, { 1, 6, 48 } };
        check(
            Arrays.stream(CenterModule.values())
                .filter(m -> m.kind == 1)
                .count() == 12 && processes.length == 12,
            "peak comparison covers all 12 processing modules");
        for (CenterModule module : CenterModule.values()) {
            if (module.kind != 1) continue;
            long bound = Arrays.stream(CenterProcess.values())
                .filter(proc -> proc.module == module)
                .count();
            check(bound >= 1 && bound <= 2, "each processing module binds 1-2 processes: " + module + "=" + bound);
        }
        for (int p = 0; p < processes.length; p++) {
            CenterProcess process = processes[p];
            Item raw = item("package_" + process, true), output = item("package_product_" + process, false);
            // The native furnace backend derives its own 128t/4EU recipe from Minecraft's furnace registry.
            int duration = process == CenterProcess.SMELTING ? 128 : 9600;
            int eut = process == CenterProcess.SMELTING ? 4 : 8;
            if (process == CenterProcess.SMELTING) GameRegistry.addSmelting(stack(raw, 1), stack(output, 1), 0);
            else recipe(process, raw, duration, eut, stack(output, 1));
            CenterGraph graph = graph(node(process, CenterGraph.BUS));
            for (int grade = 1; grade <= 3; grade++) {
                double expectedTime = duration * (double) timePercent[p] / (100 * gradeSpeed[p][grade - 1]) / 11;
                int expectedCapacity = expectedTime < 200 ? (int) Math.floor(5440 * 200 / expectedTime) : 5440;
                int expectedTicks = (int) Math.ceil(Math.max(200, expectedTime));
                CenterPlanner.Batch result = batch(
                    graph,
                    items(stack(raw, 10000000)),
                    grade,
                    3,
                    200,
                    "native package peak " + process + " grade " + grade,
                    recipeFluids(process, 10000000));
                check(
                    result.parallel == 5440 && result.roots == expectedCapacity
                        && result.capacity == expectedCapacity
                        && result.ticks == expectedTicks
                        && Math.abs(result.weightedTicks - expectedTime) < 1e-10,
                    "independent time, grade speed and fixed-target peak: " + process + " grade " + grade);
                long nativeSteam = (long) duration * expectedCapacity * steamRate[p] * energyPercent[p];
                long expectedSteam = (nativeSteam + 100 * 20 * 136 - 1) / (100 * 20 * 136);
                long expectedEnergy = (p >= 5 || !process.isLvEnergyExempt())
                    ? (long) duration * eut * expectedCapacity * energyPercent[p] / 100
                    : 0;
                check(
                    result.processingSteam == expectedSteam && result.processingEnergy == expectedEnergy,
                    "native bills use the category coefficient once, independently of grade: " + process
                        + " grade "
                        + grade);
                if (grade == 3) {
                    double oldTime = duration * .5 / 48 / 11;
                    int oldCapacity = (int) Math.floor(5440 * 200 / oldTime);
                    double peakRatio = (double) result.roots / oldCapacity;
                    check(
                        peakRatio >= .95 && peakRatio <= 1.05,
                        "grade III actual 200t full-load throughput stays within five percent of old 0.5/48: "
                            + process);
                }
            }
        }
    }

    private static void processAliases() throws Exception {
        CenterProcess[] aliases = { CenterProcess.HAMMER, CenterProcess.SIMPLE_WASHER, CenterProcess.SEPARATION,
            CenterProcess.CHEMICAL_BATH };
        int[] expectedTime = { 11, 11, 55, 55 }, energyPercent = { 50, 50, 10, 10 };
        int[] steamRate = { 2000, 500, 3000, 600 };
        for (int p = 0; p < aliases.length; p++) {
            CenterProcess process = aliases[p];
            Item raw = item("alias_" + process, true), output = item("alias_product_" + process, false);
            recipe(process, raw, 1200, 8, stack(output, 1));
            CenterGraph graph = graph(node(process, CenterGraph.BUS));
            CenterPlanner.Batch result = batch(
                graph,
                items(stack(raw, 10)),
                1,
                3,
                1,
                "native process alias " + process,
                recipeFluids(process, 10));
            long nativeSteam = 1200L * 10 * steamRate[p] * energyPercent[p];
            check(
                result.ticks == expectedTime[p] && result.processingSteam == (nativeSteam + 272000 - 1) / 272000
                    && result.processingEnergy == (!process.isLvEnergyExempt() ? 9600 : 0),
                "process alias retains its package time and energy class: " + process);
        }
        check(CenterProcess.RECYCLER.module == CenterModule.SMELTING, "recycler uses the smelting package class");
    }

    private static void mixedCategoryBills() throws Exception {
        Item raw = item("category_mix", true), crushed = item("category_mix_crushed", false);
        Item extracted = item("category_mix_extracted", false), output = item("category_mix_product", false);
        recipe(CenterProcess.CRUSHER, raw, 400, 2, stack(crushed, 2));
        recipe(CenterProcess.FLUID_EXTRACTOR, crushed, 600, 8, stack(extracted, 1));
        recipe(CenterProcess.REACTOR, extracted, 800, 16, stack(output, 1));
        CenterGraph graph = graph(
            node(CenterProcess.CRUSHER, 1),
            node(CenterProcess.FLUID_EXTRACTOR, 2),
            node(CenterProcess.REACTOR, CenterGraph.BUS));
        for (int grade = 1; grade <= 3; grade++) {
            CenterPlanner.Batch result = batch(graph, items(stack(raw, 10)), grade, 3);
            double expectedTime = new double[] { 940, 130, 18.583333333333334 }[grade - 1] / 11;
            check(
                Math.abs(result.weightedTicks - expectedTime) < 1e-12
                    && result.ticks == Math.max(10, (int) Math.ceil(expectedTime))
                    && result.outputs.size() == 1
                    && result.outputs.get(0).stackSize == 20,
                "mixed chain retains original roots and sums each category's own grade time: " + grade);
            check(
                result.processingEnergy == 201600 && result.processingSteam == 12324,
                "mixed-category bill sums 10 mechanical, 20 ordinary and 20 reactor executions once: " + grade);
        }
    }

    private static void constantRoundTime() throws Exception {
        Item raw = item("constant", true), output = item("constant_product", false);
        recipe(CenterProcess.CRUSHER, raw, 401, 2, stack(output, 1));
        CenterGraph graph = graph(node(CenterProcess.CRUSHER, CenterGraph.BUS));
        for (int count : new int[] { 1, 120, 240 }) {
            CenterPlanner.Batch result = batch(graph, items(stack(raw, count)), 1, 0);
            check(
                result.ticks == 41 && result.roots == count && result.chargedRounds == 1,
                "one/half/full round has constant chain time: " + count);
        }
        ItemStack original = stack(raw, 241);
        CenterPlanner.Batch capped = batch(graph, items(original), 1, 0);
        check(
            capped.roots == 240 && original.stackSize == 241,
            "ordinary batch admits at most P and planning does not mutate caller input");
    }

    private static void weightedOrigins() throws Exception {
        Item longOre = item("weighted_long", true), shortOre = item("weighted_short", true);
        Item longMiddle = item("weighted_long_middle", false), shortMiddle = item("weighted_short_middle", false);
        Item output = item("weighted_product", false);
        recipe(CenterProcess.THERMAL_CENTRIFUGE, longOre, 4000, 8, stack(longMiddle, 1));
        recipe(CenterProcess.THERMAL_CENTRIFUGE, shortOre, 400, 8, stack(shortMiddle, 1));
        recipe(CenterProcess.FLUID_EXTRACTOR, longMiddle, 1000, 4, stack(output, 1));
        recipe(CenterProcess.FLUID_EXTRACTOR, shortMiddle, 100, 4, stack(output, 1));
        CenterGraph graph = graph(
            node(CenterProcess.THERMAL_CENTRIFUGE, 1),
            node(CenterProcess.FLUID_EXTRACTOR, CenterGraph.BUS));
        CenterPlanner.Batch mixed = batch(graph, items(stack(longOre, 90), stack(shortOre, 10)), 1, 1);
        check(mixed.ticks == 910, "90/10 origins weight their longest chain by actual raw input count");
        check(mixed.processingEnergy == 327600, "native electric cost sums actual recipe executions at ten percent");
        CenterPlanner.Batch reverse = batch(graph, items(stack(shortOre, 10), stack(longOre, 90)), 1, 1);
        check(
            reverse.ticks == mixed.ticks && reverse.energy == mixed.energy && reverse.steam == mixed.steam,
            "origin weighting and bills are independent of input visitation order");

        String longTag = CenterGraph.tags(stack(longOre, 1))[0], shortTag = CenterGraph.tags(stack(shortOre, 1))[0];
        CenterGraph longGraph = new CenterGraph(0, true, Collections.singletonList(longTag), graph.nodes);
        CenterGraph shortGraph = new CenterGraph(0, true, Collections.singletonList(shortTag), graph.nodes);
        CenterPlanner.Batch separate = require(
            session(
                Arrays.asList(longGraph, shortGraph),
                items(stack(longOre, 90), stack(shortOre, 10)),
                modules(graph, 1),
                1,
                1,
                1,
                false,
                Long.MAX_VALUE).batch(),
            "separate graph fixture");
        check(
            separate.ticks == mixed.ticks && separate.energy == mixed.energy && separate.steam == mixed.steam,
            "separating matching ores into two graphs adds no empty-slot weighting or graph tax");
    }

    private static void fairAdmission() throws Exception {
        Item a = item("fair_a", true), b = item("fair_b", true), missing = item("fair_missing", true);
        Item excessiveVoltage = item("fair_excessive_voltage", true), output = item("fair_product", false);
        recipe(CenterProcess.CRUSHER, a, 400, 2, stack(output, 1));
        recipe(CenterProcess.CRUSHER, b, 800, 2, stack(output, 1));
        recipe(CenterProcess.CRUSHER, excessiveVoltage, 4000, 30720, stack(output, 1));
        CenterGraph graph = graph(node(CenterProcess.CRUSHER, CenterGraph.BUS));
        for (ItemStack[] inputs : new ItemStack[][] { { stack(a, 100000), stack(b, 100000) },
            { stack(b, 100000), stack(a, 100000) } }) {
            CenterPlanner.Batch mixed = batch(graph, inputs, 1, 0);
            check(
                mixed.roots == 240 && mixed.consumed.stream()
                    .anyMatch(s -> s.getItem() == a)
                    && mixed.consumed.stream()
                        .anyMatch(s -> s.getItem() == b),
                "two large valid mineral stocks both enter bounded P regardless of slot order");
        }
        for (boolean queue : new boolean[] { false, true }) {
            CenterPlanner.Batch valid = require(
                session(
                    graph,
                    items(stack(missing, 100000), stack(a, 240)),
                    modules(graph, 1),
                    0,
                    1,
                    1,
                    queue,
                    Long.MAX_VALUE).batch(),
                "valid ore following a large recipe-less ore stock");
            check(
                valid.roots == 240 && valid.consumed.size() == 1
                    && valid.consumed.get(0)
                        .getItem() == a,
                "recipe-less first stock cannot starve a complete later queue: " + queue);
            for (ItemStack[] inputs : new ItemStack[][] { { stack(excessiveVoltage, 100000), stack(a, 100000) },
                { stack(a, 100000), stack(excessiveVoltage, 100000) } }) {
                CenterPlanner.Batch refilled = require(
                    session(graph, inputs, modules(graph, 1), 0, 1, 1, queue, Long.MAX_VALUE).batch(),
                    "native rejection releases provisional raw seats");
                check(
                    refilled.roots == 240 && refilled.ticks == 40
                        && refilled.consumed.size() == 1
                        && refilled.consumed.get(0)
                            .getItem() == a,
                    "native voltage rejection cannot block or dilute another complete raw batch: " + queue);
                check(
                    inputs[0].stackSize == 100000 && inputs[1].stackSize == 100000,
                    "native rejection and deferred refilling leave caller inventory unchanged");
            }
        }
    }

    private static void mergedOrigins() throws Exception {
        Item longOre = item("merged_long", true), shortOre = item("merged_short", true);
        Item common = item("merged_middle", false), output = item("merged_product", false);
        recipe(CenterProcess.THERMAL_CENTRIFUGE, longOre, 4000, 8, stack(common, 1));
        recipe(CenterProcess.THERMAL_CENTRIFUGE, shortOre, 400, 8, stack(common, 1));
        recipe(CenterProcess.FLUID_EXTRACTOR, common, 1000, 4, stack(output, 1));
        CenterGraph graph = graph(
            node(CenterProcess.THERMAL_CENTRIFUGE, 1),
            node(CenterProcess.FLUID_EXTRACTOR, CenterGraph.BUS));
        CenterPlanner.Batch mixed = batch(graph, items(stack(longOre, 90), stack(shortOre, 10)), 1, 1);
        check(mixed.ticks == 928, "merging identical intermediate items preserves each origin's accumulated path");
        check(mixed.processingEnergy == 331200, "merged intermediates charge their actual common second recipe");
    }

    private static void multipliedAndBranchedOutputs() throws Exception {
        Item ore = item("branch", true), doubled = item("branch_double", false), side = item("branch_side", false);
        Item output = item("branch_product", false);
        net.minecraftforge.oredict.OreDictionary.registerOre("branchDouble", stack(doubled, 1));
        net.minecraftforge.oredict.OreDictionary.registerOre("branchSide", stack(side, 1));
        recipe(CenterProcess.CRUSHER, ore, 400, 2, stack(doubled, 2), stack(side, 3));
        recipe(CenterProcess.HAMMER, doubled, 1000, 2, stack(output, 1));
        recipe(CenterProcess.SIFTER, side, 2000, 2, stack(output, 1));
        List<CenterGraph> graphs = Arrays.asList(
            new CenterGraph(
                1L,
                "branch-root",
                10,
                true,
                Collections.emptyList(),
                Collections.singletonList(new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.HANDOFF))),
            new CenterGraph(
                2L,
                "branch-double",
                5,
                true,
                Collections.singletonList("branchDouble"),
                Collections.singletonList(node(CenterProcess.HAMMER, CenterGraph.BUS))),
            new CenterGraph(
                3L,
                "branch-side",
                4,
                true,
                Collections.singletonList("branchSide"),
                Collections.singletonList(node(CenterProcess.SIFTER, CenterGraph.BUS))));
        CenterPlanner.Batch result = require(
            session(graphs, items(stack(ore, 10)), modules(graphs, 1), 0, 1, 1, false, Long.MAX_VALUE).batch(),
            "multi-chain handoff fixture produces a batch");
        check(
            result.roots == 10 && result.ticks == 240,
            "product multiplication and parallel handoff branches retain original root weight and longest path");
        check(
            result.outputs.stream()
                .mapToInt(s -> s.stackSize)
                .sum() == 50,
            "both multiplied handoff branches still execute all native recipe inputs");
        check(
            result.processingSteam == 112500,
            "steam bill counts all crusher, hammer and sifter executions at fifty-percent native energy");
    }

    private static void ordinaryDurationFloor() throws Exception {
        Item output = item("duration_floor_product", false);
        CenterGraph graph = graph(node(CenterProcess.CRUSHER, CenterGraph.BUS));
        for (int nativeTicks : new int[] { 1, 10, 99, 100, 101 }) {
            Item ore = item("duration_floor_" + nativeTicks, true);
            recipe(CenterProcess.CRUSHER, ore, nativeTicks, 2, stack(output, 1));
            double theoretical = nativeTicks * .1;
            for (int roots : new int[] { 1, 239, 240 }) {
                CenterPlanner.Batch result = batch(graph, items(stack(ore, roots)), 1, 0);
                check(
                    result.ticks == (nativeTicks <= 100 ? 10 : 11)
                        && Math.abs(result.weightedTicks - theoretical) < 1e-12
                        && result.parallel == 240
                        && result.roots == roots
                        && result.chargedRounds == 1
                        && !result.batched,
                    "ordinary ten-tick floor preserves fractional chain work and admission: " + nativeTicks
                        + "/"
                        + roots);
            }
        }
    }

    private static void fixedTargetBatching() throws Exception {
        Item output = item("batch_product", false);
        CenterGraph graph = graph(node(CenterProcess.CRUSHER, CenterGraph.BUS));
        for (int time : new int[] { 10, 100, 199, 200, 201 }) {
            Item ore = item("batch_time_" + time, true);
            recipe(CenterProcess.CRUSHER, ore, time * 10, 2, stack(output, 1));
            int capacity = time < 200 ? 240 * 200 / time : 240;
            long maintenance = -1;
            for (int count : new int[] { 1, capacity / 2, capacity, capacity + 1 }) {
                CenterPlanner.Batch result = batch(
                    graph,
                    items(stack(ore, count)),
                    1,
                    0,
                    200,
                    "fixed target batch at unrounded t=" + time);
                check(
                    result.parallel == 240 && result.capacity == capacity && result.roots == Math.min(count, capacity),
                    "target capacity changes admission while physical P remains 240 at t=" + time);
                check(
                    result.ticks == Math.max(200, time) && result.batched == (time < 200)
                        && result.weightedTicks == time,
                    "one, half and full target capacity share the fixed duration at t=" + time);
                if (maintenance >= 0) check(
                    result.maintenanceSteam == maintenance,
                    "maintenance follows the same target duration for partial and full target capacity");
                maintenance = result.maintenanceSteam;
            }
            CenterPlanner.Batch ordinary = batch(graph, items(stack(ore, capacity + 1)), 1, 0);
            check(
                ordinary.parallel == 240 && ordinary.capacity == 240
                    && ordinary.roots == 240
                    && ordinary.ticks == time
                    && !ordinary.batched,
                "ordinary mode preserves P and native weighted time at t=" + time);
            if (time == 10) {
                CenterPlanner.Batch doubled = batch(graph, items(stack(ore, 1000)), 1, 0, 2, "modifier two batch");
                check(
                    doubled.ticks == 20 && doubled.capacity == 480 && doubled.roots == 480 && doubled.batched,
                    "modifier two grows the target to 2t while retaining physical P");
            }
        }
    }

    private static void weightedBatching() throws Exception {
        Item shortOre = item("batch_short", true), longOre = item("batch_long", true);
        Item output = item("batch_mixed_product", false);
        recipe(CenterProcess.CRUSHER, shortOre, 20, 2, stack(output, 1));
        recipe(CenterProcess.CRUSHER, longOre, 200, 2, stack(output, 1));
        CenterGraph graph = graph(node(CenterProcess.CRUSHER, CenterGraph.BUS));
        CenterPlanner.Batch first = null;
        for (ItemStack[] inputs : new ItemStack[][] { { stack(shortOre, 720), stack(longOre, 80) },
            { stack(longOre, 80), stack(shortOre, 720) } }) {
            CenterPlanner.Batch mixed = batch(graph, inputs, 1, 0, 200, "global weighted mixed batch");
            check(
                mixed.roots == 800 && mixed.parallel == 240
                    && mixed.capacity == 12631
                    && mixed.ticks == 200
                    && Math.abs(mixed.weightedTicks - 3.8) < 1e-12
                    && mixed.chargedRounds == 4,
                "90/10 global raw weighting defines one target without ordered per-round duration");
            check(mixed.processingSteam == 63334, "all mixed crusher work is billed at fifty percent once");
            if (first != null) check(
                mixed.energy == first.energy && mixed.steam == first.steam,
                "mixed batch final bills are independent of input visitation order");
            first = mixed;
        }
    }

    private static void subTickBatching() throws Exception {
        Item ore = item("batch_subtick", true), output = item("batch_subtick_product", false);
        recipe(CenterProcess.CRUSHER, ore, 15, 2, stack(output, 1));
        CenterGraph graph = graph(node(CenterProcess.CRUSHER, CenterGraph.BUS));
        int capacity = 2200 * 2160;
        for (int count : new int[] { 1, capacity / 2, capacity, capacity + 1 }) {
            CenterPlanner.Batch result = batch(
                graph,
                items(stack(ore, count)),
                2,
                2,
                200,
                "subtick fixed target batch");
            check(
                Math.abs(result.weightedTicks - 1.0 / 11) < 1e-12 && result.parallel == 2160
                    && result.capacity == capacity
                    && result.roots == Math.min(count, capacity)
                    && result.ticks == 200
                    && result.batched,
                "fractional work retains 2200P capacity and a 200 tick target");
        }
        CenterPlanner.Batch full = batch(graph, items(stack(ore, capacity)), 2, 2, 200, "full subtick batch");
        check(
            full.chargedRounds == 2200 && full.processingSteam == 49500000,
            "subtick batch charges 2200 actual native batches rather than enlarging P");
        CenterPlanner.Batch ordinary = batch(graph, items(stack(ore, capacity)), 2, 2);
        check(
            ordinary.ticks == 10 && Math.abs(ordinary.weightedTicks - 1.0 / 11) < 1e-12
                && ordinary.roots == 2160
                && !ordinary.batched,
            "ordinary subtick execution floors machine duration at ten without changing theoretical time or P");
        CenterPlanner.Batch smallModifier = batch(
            graph,
            items(stack(ore, 50000)),
            2,
            2,
            2,
            "subtick modifier two target");
        check(
            smallModifier.ticks == 2 && smallModifier.capacity == 47520
                && smallModifier.roots == 47520
                && smallModifier.parallel == 2160
                && smallModifier.chargedRounds == 22,
            "subtick modifier two expands capacity using fractional time and retains its two tick target");
    }

    private static void processingBillsAndPowerGate() throws Exception {
        Item ore = item("electric", true), output = item("electric_product", false);
        recipe(CenterProcess.THERMAL_CENTRIFUGE, ore, 400, 8, stack(output, 1));
        CenterGraph graph = graph(node(CenterProcess.THERMAL_CENTRIFUGE, CenterGraph.BUS));
        for (int grade = 1; grade <= 3; grade++) {
            CenterPlanner.Batch result = batch(graph, items(stack(ore, 10)), grade, 3);
            check(
                result.processingEnergy == 3200 && result.processingSteam == 148,
                "grade " + grade + " changes time without applying old grade multipliers to processing bills");
        }
        CenterPlanner.Batch ample = batch(graph, items(stack(ore, 10)), 1, 1);
        check(
            session(graph, items(stack(ore, 10)), modules(graph, 1), 1, 1, 1, false, 1).batch() == null,
            "insufficient electric supply rejects a batch instead of extending time");
        long enough = (ample.energy + ample.ticks - 1) / ample.ticks;
        CenterPlanner.Batch exact = require(
            session(graph, items(stack(ore, 10)), modules(graph, 1), 1, 1, 1, false, enough).batch(),
            "sufficient average native power");
        check(exact.ticks == ample.ticks, "power admission never stretches the weighted process duration");
        for (boolean queue : new boolean[] { false, true }) {
            CenterPlanner.Batch limited = require(
                session(graph, items(stack(ore, 100000)), modules(graph, 1), 1, 1, 1, queue, enough).batch(),
                "backlog must run at the sustainable width");
            check(
                limited.roots == 10 && limited.powerParallel == 10 && limited.energy == exact.energy,
                "only the affordable roots are billed, even in queue mode");
            check(
                limited.ticks == exact.ticks && limited.parallel > limited.powerParallel,
                "supply does not change the machine rating or duration");
        }
        check(
            session(graph, items(stack(ore, 9)), modules(graph, 1), 1, 1, 1, true, enough).queueWaiting(),
            "queue still waits below the sustainable width");
        for (int width : new int[] { 1, 2, 3, 9, 17, 64, 239, 959 }) {
            CenterPlanner.Batch sample = batch(graph, items(stack(ore, width)), 1, 1);
            long budget = (sample.energy + sample.ticks - 1) / sample.ticks;
            for (int offered : new int[] { width, width + 1, 100000 }) {
                CenterPlanner.Batch paid = require(
                    session(graph, items(stack(ore, offered)), modules(graph, 1), 1, 1, 1, true, budget).batch(),
                    "one excess item must not stall the queue");
                check(
                    paid.roots == width && paid.energy <= budget * paid.effectiveTicks
                        && paid.consumed.get(0).stackSize == width,
                    "power boundary preserves excess input");
            }
        }
        Item shortOre = item("electric_batched", true);
        recipe(CenterProcess.THERMAL_CENTRIFUGE, shortOre, 50, 8, stack(output, 1));
        CenterPlanner.Batch shortBatch = batch(
            graph,
            items(stack(shortOre, 12288)),
            1,
            1,
            200,
            "full fixed-target electric batch");
        check(
            shortBatch.parallel == 960 && shortBatch.capacity == 19200
                && shortBatch.roots == 12288
                && shortBatch.ticks == 200
                && shortBatch.chargedRounds == 13,
            "short electric recipes use one fixed target and retain physical P");
        check(
            shortBatch.processingEnergy == 491520,
            "fixed-target electric batching pays ten percent of all 12288 native recipe executions");
    }

    private static void queueAndBoosterPayment() throws Exception {
        Item ore = item("queue", true), output = item("queue_product", false), missing = item("missing", true);
        recipe(CenterProcess.CRUSHER, ore, 20, 2, stack(output, 1));
        CenterGraph graph = graph(node(CenterProcess.CRUSHER, CenterGraph.BUS));
        check(
            session(
                graph,
                items(stack(ore, 239), stack(missing, 500)),
                modules(graph, 1),
                0,
                1,
                1,
                true,
                Long.MAX_VALUE).batch() == null,
            "queue counts successfully planned recipe roots rather than unrelated matching ores");
        Fluid acid = CenterContractHelpers.registerFluid("gtsr_parallel_contract_nitric", "nitric fixture");
        withFluidOverride(Materials.NitricAcid, acid, () -> {
            int[][] boosted = modules(graph, 1);
            boosted[CenterModule.PARALLEL.ordinal()][0] = 1;
            CenterPlanner.Session unpaid = session(
                graph,
                items(stack(ore, 240)),
                boosted,
                0,
                1,
                1,
                true,
                Long.MAX_VALUE,
                new FluidStack(acid, 3));
            check(
                unpaid.parallelLimit() == 240 && unpaid.batch() != null,
                "unpaid booster neither changes P nor prevents the base queue from starting");
            CenterPlanner.Session waiting = session(
                graph,
                items(stack(ore, 379)),
                boosted,
                0,
                1,
                1,
                true,
                Long.MAX_VALUE,
                new FluidStack(acid, 4));
            check(
                waiting.parallelLimit() == 380 && waiting.batch() == null,
                "paid original parallel amplifier applies before queue admission");
            CenterPlanner.Batch paid = require(
                session(graph, items(stack(ore, 380)), boosted, 0, 1, 1, true, Long.MAX_VALUE, new FluidStack(acid, 4))
                    .batch(),
                "fully paid parallel queue");
            check(
                paid.parallel == 380 && paid.boostFluids[1] == 4,
                "paid queue records current P and one original dose");
            CenterPlanner.Batch limited = require(
                session(graph, items(stack(ore, 760)), boosted, 0, 1, 2, false, Long.MAX_VALUE, new FluidStack(acid, 4))
                    .batch(),
                "booster-affordable round");
            check(
                limited.chargedRounds == 1 && limited.roots == 380,
                "batch cannot admit a second boosted round without its dose");
            CenterPlanner.Batch tail = require(
                session(graph, items(stack(ore, 1)), boosted, 0, 1, 1, false, Long.MAX_VALUE, new FluidStack(acid, 4))
                    .batch(),
                "fractional boosted tail bill");
            CenterPlanner.Batch two = require(
                session(graph, items(stack(ore, 381)), boosted, 0, 1, 2, false, Long.MAX_VALUE, new FluidStack(acid, 8))
                    .batch(),
                "paid boosted full and partial round");
            check(
                two.chargedRounds == 2 && two.boostFluids[1] == 8
                    && two.ticks == 4
                    && two.capacity == 760
                    && two.batched,
                "modifier two uses the fixed target and charges both actual recipe batches");
            check(
                two.processingSteam == 15875 && paid.processingSteam == 15834 && tail.processingSteam == 42,
                "boosted batch sums unrounded native work and rounds only its final ledger");
            check(
                paid.ticks == 10 && tail.ticks == 10
                    && paid.maintenanceSteam == tail.maintenanceSteam
                    && two.maintenanceSteam < paid.maintenanceSteam,
                "batched four-tick maintenance is separate from the ordinary ten-tick machine floor");
            Item tenthTick = item("paid_subtick", true);
            recipe(CenterProcess.CRUSHER, tenthTick, 15, 2, stack(output, 1));
            int[][] subtickModules = modules(graph, 2);
            subtickModules[CenterModule.PARALLEL.ordinal()][0] = 1;
            int physicalP = 3088, targetCapacity = physicalP * 2200;
            for (int doses : new int[] { 1, 2, 3, 2200 }) {
                CenterPlanner.Batch affordable = require(
                    session(
                        graph,
                        items(stack(tenthTick, targetCapacity + 1)),
                        subtickModules,
                        2,
                        1,
                        200,
                        false,
                        Long.MAX_VALUE,
                        new FluidStack(acid, doses * 4)).batch(),
                    "subtick dose-limited batch");
                check(
                    affordable.parallel == physicalP && affordable.capacity == targetCapacity
                        && affordable.roots == physicalP * doses
                        && affordable.chargedRounds == doses
                        && affordable.boostFluids[1] == doses * 4
                        && affordable.ticks == 200,
                    "actual dose count limits admitted roots without inflating physical P: " + doses);
            }
        });
    }

    private static void speedBoosterBilling() throws Exception {
        Item ore = item("speed", true), output = item("speed_product", false);
        recipe(CenterProcess.THERMAL_CENTRIFUGE, ore, 400, 8, stack(output, 1));
        CenterGraph graph = graph(node(CenterProcess.THERMAL_CENTRIFUGE, CenterGraph.BUS));
        CenterPlanner.Batch base = batch(graph, items(stack(ore, 10)), 1, 1);
        Fluid acid = CenterContractHelpers.registerFluid("gtsr_parallel_contract_hydrochloric", "hcl fixture");
        withFluidOverride(Materials.HydrochloricAcid, acid, () -> {
            int[][] counts = modules(graph, 1);
            counts[CenterModule.SPEED.ordinal()][0] = 1;
            CenterPlanner.Batch result = require(
                session(graph, items(stack(ore, 10)), counts, 1, 1, 1, false, Long.MAX_VALUE, new FluidStack(acid, 4))
                    .batch(),
                "paid original speed booster");
            check(
                base.ticks == 80 && result.ticks == 70 && result.boostFluids[0] == 4,
                "original speed gain applies both original factors and consumes one original dose");
            check(
                result.processingEnergy == base.processingEnergy && result.processingSteam == base.processingSteam,
                "booster surcharges apply to maintenance without inflating native processing bills");
        });
    }

    private static void unchangedBoosterValues() throws Exception {
        Field field = com.miaokatze.gtsr.ContractSupport.field(CenterPlanner.class, "BOOSTS");
        CenterPlanner.Boost[] boosts = (CenterPlanner.Boost[]) field.get(null);
        double[][] gain = { { 5, 10, 20 }, { 4, 8, 16 }, { .5, 1, 2 }, { 1, 2.5, 5 } };
        int[][] price = { { 4, 14, 45 }, { 4, 12, 36 }, { 8, 24, 75 }, { 3, 10, 30 } };
        double[][] steam = { { .05, .12, .24 }, { .04, .10, .20 }, { .08, .16, .30 }, { .05, .12, .22 } };
        double[][] eu = { { .03, .07, .14 }, { .02, .06, .12 }, { .04, .09, .18 }, { .03, .07, .14 } };
        double[] cap = { 50, 48, 8, 20 };
        for (int i = 0; i < boosts.length; i++) {
            check(
                Arrays.equals(boosts[i].gain, gain[i]) && Arrays.equals(boosts[i].price, price[i])
                    && Arrays.equals(boosts[i].steam, steam[i])
                    && Arrays.equals(boosts[i].eu, eu[i])
                    && boosts[i].cap == cap[i],
                "original gain, price, surcharge and cap for booster " + i);
        }
    }

    private static void numericBoundaries() throws Exception {
        Item ore = item("tiny", true), output = item("tiny_product", false);
        recipe(CenterProcess.FLUID_EXTRACTOR, ore, 1, 1, stack(output, 1));
        CenterGraph graph = graph(node(CenterProcess.FLUID_EXTRACTOR, CenterGraph.BUS));
        CenterPlanner.Batch tiny = batch(graph, items(stack(ore, 1)), 1, 1);
        check(
            tiny.ticks == 10 && tiny.processingEnergy == 1 && tiny.processingSteam == 1,
            "fractional processing costs round up while ordinary machine duration is at least ten ticks");
        Item overflow = item("overflow", true), enormous = item("overflow_product", false);
        recipe(CenterProcess.CRUSHER, overflow, 40, 2, stack(enormous, Integer.MAX_VALUE));
        CenterGraph crusher = graph(node(CenterProcess.CRUSHER, CenterGraph.BUS));
        ItemStack caller = stack(overflow, Integer.MAX_VALUE);
        CenterPlanner.Batch overflowSafe = session(
            crusher,
            items(caller),
            modules(crusher, 1),
            0,
            1,
            1,
            false,
            Long.MAX_VALUE).batch();
        check(
            overflowSafe != null && overflowSafe.outputs.size() == overflowSafe.roots
                && overflowSafe.outputs.stream()
                    .allMatch(s -> s.stackSize == Integer.MAX_VALUE)
                && overflowSafe.outputs.stream()
                    .mapToLong(s -> s.stackSize)
                    .sum() == (long) overflowSafe.roots * Integer.MAX_VALUE
                && caller.stackSize == Integer.MAX_VALUE,
            "native long output keeps all admitted production without wrapping or mutating inventory");
        CenterPlanner.Batch hugeInput = batch(graph, items(stack(ore, Integer.MAX_VALUE)), 1, 3);
        check(
            hugeInput.roots == 5440 && hugeInput.energy > 0 && hugeInput.steam > 0,
            "large caller stack is capped to P while Long.MAX_VALUE power cannot overflow capacity arithmetic");
        Item fast = item("capacity_limit", true);
        recipe(CenterProcess.CRUSHER, fast, 1, 2, stack(output, 1));
        CenterPlanner.Batch bounded = batch(
            crusher,
            items(stack(fast, Integer.MAX_VALUE)),
            3,
            3,
            200,
            "global capacity ceiling");
        check(
            bounded.parallel == 5440 && bounded.capacity == 100000000
                && bounded.roots == 100000000
                && bounded.chargedRounds == 18383
                && bounded.ticks == 200,
            "subtick capacity clips to 100 million without enlarging P or truncating actual batch count");
        check(
            (long) bounded.roots * 128 == 64_000_000L * bounded.ticks,
            "the larger batch ceiling preserves the old 64-million/128-tick capped throughput");
        check(
            bounded.energy >= 0 && bounded.steam > 0,
            "maximum admitted capacity keeps final bills nonnegative and within long range");
    }

    private static void tickRemainderBoundaries() {
        for (long amount : new long[] { 0, 1, 23, Integer.MAX_VALUE, Long.MAX_VALUE - 1, Long.MAX_VALUE }) {
            for (int ticks : new int[] { 1, 2, 3, 7, 24000, Integer.MAX_VALUE }) {
                for (int elapsed : new int[] { 0, ticks / 2, ticks - 1 }) {
                    BigInteger bill = BigInteger.valueOf(amount), duration = BigInteger.valueOf(ticks);
                    long expected = bill.multiply(BigInteger.valueOf((long) elapsed + 1))
                        .divide(duration)
                        .subtract(
                            bill.multiply(BigInteger.valueOf(elapsed))
                                .divide(duration))
                        .longValueExact();
                    check(
                        MTEMineralIntegrationCenter.tickCharge(amount, elapsed, ticks) == expected,
                        "tick remainder matches exact arithmetic at amount=" + amount
                            + ", elapsed="
                            + elapsed
                            + ", ticks="
                            + ticks);
                }
                if (ticks <= 24000) {
                    long sum = 0;
                    for (int elapsed = 0; elapsed < ticks; elapsed++)
                        sum = Math.addExact(sum, MTEMineralIntegrationCenter.tickCharge(amount, elapsed, ticks));
                    check(sum == amount, "tick charges distribute the exact full bill without overflow");
                }
            }
        }
    }

}
