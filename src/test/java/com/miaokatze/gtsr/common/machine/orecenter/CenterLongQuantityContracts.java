// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.graph;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.registerFluid;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.registerItem;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.stack;
import static com.miaokatze.gtsr.common.machine.orecenter.CenterContractHelpers.taggedInt;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.Materials;
import gregtech.api.util.GTRecipe;

/** Native recipe maps and planner code, with detached item identities; no game or production recipe loader. */
final class CenterLongQuantityContracts {

    private static final long MAX = Integer.MAX_VALUE;
    private static Method itemFactory;
    private static int identity;

    static void run(Method factory) throws Exception {
        itemFactory = factory;
        int before = checks();
        Fluid speed = Materials.HydrochloricAcid.mFluid, parallel = Materials.NitricAcid.mFluid;
        Fluid yield = Materials.SulfuricAcid.mFluid;
        Materials.HydrochloricAcid.mFluid = fluid();
        Materials.NitricAcid.mFluid = fluid();
        Materials.SulfuricAcid.mFluid = fluid();
        try {
            itemBoundaries();
            fluidBoundariesAndIdentity();
            productionCoefficients();
            longIntermediatePaths();
            longRewardAndSlicedFinalization();
            chunkBudget();
        } finally {
            Materials.HydrochloricAcid.mFluid = speed;
            Materials.NitricAcid.mFluid = parallel;
            Materials.SulfuricAcid.mFluid = yield;
        }
        System.out.println("PASS center long quantities: " + (checks() - before) + " checks; game_started=false");
        System.out.println(
            "LIMIT coil/cinnabar quantities use GT .277 production coefficients in native recipe maps, "
                + "with fixture identities; full production loader and real output ports require MiaoTestLab");
    }

    private static Item item(boolean raw) throws Exception {
        int id = identity++;
        return registerItem(itemFactory, "gtsr_long_quantity:fixture_" + id, raw ? "rawOreLongQuantity" + id : null);
    }

    private static Fluid fluid() {
        return registerFluid("gtsr_long_quantity_" + identity++, "register detached native fluid identity");
    }

    private static ItemStack tagged(Item item, int count, int marker) {
        return taggedInt(item, count, "LongQuantity", marker);
    }

    private static GTRecipe recipe(CenterProcess process, Item input, int consumed, int duration, ItemStack[] items,
        FluidStack... fluids) {
        GTRecipe recipe = GTValues.RA.stdBuilder()
            .itemInputs(stack(input, consumed))
            .itemOutputs(items)
            .fluidOutputs(fluids)
            .duration(duration)
            .eut(4)
            .build()
            .get();
        process.recipes()
            .getBackend()
            .compileRecipe(recipe);
        return recipe;
    }

    private static CenterGraph.Node node(CenterProcess process, int target) {
        return CenterContractHelpers.node(process, target, target, target);
    }

    private static CenterPlanner.Session session(CenterGraph graph, ItemStack[] inputs, int rounds, boolean reward) {
        int[][] counts = CenterContractHelpers.modules(graph, 3);
        counts[CenterModule.LOGISTICS.ordinal()][2] = 18;
        if (reward) counts[CenterModule.YIELD.ordinal()][2] = 4;
        else {
            counts[CenterModule.PARALLEL.ordinal()][2] = 3;
            counts[CenterModule.SPEED.ordinal()][2] = 3;
        }
        return new CenterPlanner.Session(
            Collections.singletonList(graph),
            inputs,
            new FluidStack[] { new FluidStack(Materials.HydrochloricAcid.mFluid, 1_000_000),
                new FluidStack(Materials.NitricAcid.mFluid, 1_000_000),
                new FluidStack(Materials.SulfuricAcid.mFluid, 1_000_000) },
            counts,
            3,
            6,
            8192,
            Long.MAX_VALUE,
            4500,
            173,
            false,
            false,
            CenterPlanner.MAX_BATCH_ROOTS,
            rounds);
    }

    private static CenterPlanner.Batch complete(CenterPlanner.Session session, int budget) {
        return CenterContractHelpers.complete(
            session,
            budget,
            20000,
            true,
            "partial long results remain private until finalization completes",
            "Long quantity fixture exceeded bounded slices");
    }

    private static CenterPlanner.Batch batch(CenterGraph graph, ItemStack[] inputs, int rounds) {
        CenterPlanner.Batch batch = complete(session(graph, inputs, rounds, false), 64);
        check(batch != null, "native long recipe produces a batch");
        return batch;
    }

    private static long items(List<ItemStack> stacks, ItemStack identity) {
        long sum = 0;
        for (ItemStack stack : stacks) {
            check(stack.stackSize > 0, "materialized item chunks are positive native int quantities");
            if (CenterPlanner.equal(stack, identity)) sum = Math.addExact(sum, stack.stackSize);
        }
        return sum;
    }

    private static long fluids(List<FluidStack> stacks, FluidStack identity) {
        long sum = 0;
        for (FluidStack stack : stacks) {
            check(stack.amount > 0, "materialized fluid chunks are positive native int quantities");
            if (stack.isFluidEqual(identity)) sum = Math.addExact(sum, stack.amount);
        }
        return sum;
    }

    private static void itemBoundaries() throws Exception {
        for (long expected : new long[] { MAX - 1, MAX, MAX + 1, MAX * 2, MAX * 3 + 1 }) {
            Item raw = item(true), product = item(false);
            ItemStack[] outputs = expected <= MAX ? new ItemStack[] { stack(product, (int) expected) }
                : expected == MAX + 1 ? new ItemStack[] { stack(product, Integer.MAX_VALUE), stack(product, 1) }
                    : expected == MAX * 2
                        ? new ItemStack[] { stack(product, Integer.MAX_VALUE), stack(product, Integer.MAX_VALUE) }
                        : new ItemStack[] { stack(product, Integer.MAX_VALUE), stack(product, Integer.MAX_VALUE),
                            stack(product, Integer.MAX_VALUE), stack(product, 1) };
            recipe(CenterProcess.CRUSHER, raw, 1, 1, outputs);
            CenterPlanner.Batch batch = batch(
                graph(node(CenterProcess.CRUSHER, CenterGraph.BUS)),
                new ItemStack[] { stack(raw, 1) },
                1);
            check(items(batch.outputs, stack(product, 1)) == expected, "exact item boundary " + expected);
            check(batch.outputs.size() == 1 + (expected - 1) / MAX, "minimal canonical item chunk count");
            check(batch.distinctOutputs == 1, "chunks retain one complete output identity");
            check(
                batch.requiredItemSlots == (expected + 63) / 64,
                "output capacity charges the actual long count at native stack size");
        }
        Item raw = item(true), product = item(false);
        recipe(
            CenterProcess.CRUSHER,
            raw,
            1,
            1,
            new ItemStack[] { tagged(product, Integer.MAX_VALUE, 1), tagged(product, 1, 1),
                tagged(product, Integer.MAX_VALUE, 2) });
        CenterPlanner.Batch tagged = batch(
            graph(node(CenterProcess.CRUSHER, CenterGraph.BUS)),
            new ItemStack[] { stack(raw, 1) },
            1);
        check(
            items(tagged.outputs, tagged(product, 1, 1)) == MAX + 1
                && items(tagged.outputs, tagged(product, 1, 2)) == MAX,
            "same item with distinct NBT preserves separate long ledgers");
        check(
            tagged.distinctOutputs == 2 && tagged.outputs.size() == 3,
            "identity count is independent of physical item chunks");
    }

    private static void fluidBoundariesAndIdentity() throws Exception {
        for (long expected : new long[] { MAX - 1, MAX, MAX + 1, MAX * 2 }) {
            Item first = item(true), second = item(true);
            Fluid fluid = fluid();
            int firstAmount = (int) Math.min(MAX, expected);
            recipe(CenterProcess.FLUID_EXTRACTOR, first, 1, 1, new ItemStack[0], new FluidStack(fluid, firstAmount));
            ItemStack[] inputs;
            if (expected <= MAX) inputs = new ItemStack[] { stack(first, 1) };
            else {
                recipe(
                    CenterProcess.FLUID_EXTRACTOR,
                    second,
                    1,
                    1,
                    new ItemStack[0],
                    new FluidStack(fluid, (int) (expected - MAX)));
                inputs = new ItemStack[] { stack(first, 1), stack(second, 1) };
            }
            CenterPlanner.Batch batch = batch(graph(node(CenterProcess.FLUID_EXTRACTOR, CenterGraph.BUS)), inputs, 1);
            check(fluids(batch.outputFluids, new FluidStack(fluid, 1)) == expected, "exact fluid boundary " + expected);
            check(
                batch.outputFluids.size() == 1 + (expected - 1) / MAX,
                "same fluid from separate origins merges before minimal chunking");
        }
        Item first = item(true), second = item(true);
        Fluid fluid = fluid();
        NBTTagCompound a = new NBTTagCompound(), b = new NBTTagCompound();
        a.setInteger("LongQuantity", 1);
        b.setInteger("LongQuantity", 2);
        FluidStack firstFluid = new FluidStack(fluid, Integer.MAX_VALUE, a);
        FluidStack secondFluid = new FluidStack(fluid, Integer.MAX_VALUE, b);
        recipe(CenterProcess.FLUID_EXTRACTOR, first, 1, 1, new ItemStack[0], firstFluid);
        recipe(CenterProcess.FLUID_EXTRACTOR, second, 1, 1, new ItemStack[0], secondFluid);
        CenterPlanner.Batch batch = batch(
            graph(node(CenterProcess.FLUID_EXTRACTOR, CenterGraph.BUS)),
            new ItemStack[] { stack(first, 2), stack(second, 1) },
            1);
        check(
            fluids(batch.outputFluids, firstFluid) == MAX * 2 && fluids(batch.outputFluids, secondFluid) == MAX,
            "fluid NBT isolates long output quantities");
        check(batch.outputFluids.size() == 3, "fluid NBT identities retain their minimal physical chunks");
    }

    private static void productionCoefficients() throws Exception {
        int baseParallel = 6 * 5440 + 18 * 11520;
        int expectedParallel = (int) Math.ceil(baseParallel * (1.0 + 48.0 / 136) * 2 * 4);
        // GT .277 Pulverizer: 24/32 same dust. Input identities are detached to avoid full loader side effects.
        Item superconducting = item(true), awakened = item(true), dust = item(false);
        recipe(CenterProcess.CRUSHER, superconducting, 1, 1500, new ItemStack[] { stack(dust, 24) }).mEUt = 80;
        recipe(CenterProcess.CRUSHER, awakened, 1, 1500, new ItemStack[] { stack(dust, 32) }).mEUt = 80;
        CenterGraph crusher = graph(node(CenterProcess.CRUSHER, CenterGraph.BUS));
        ItemStack[] mixedInput = { stack(superconducting, 50_000_000), stack(awakened, 50_000_000) };
        CenterPlanner.Batch mixed = batch(crusher, mixedInput, 200);
        check(
            mixed.roots == 100_000_000 && mixed.parallel == expectedParallel && mixed.ticks == 200,
            "six-sector coil witness admits 100m roots using actual P and fixed batch window");
        check(
            items(mixed.outputs, stack(dust, 1)) == 2_800_000_000L && mixed.outputs.size() == 2,
            "50m of each coil merge to 2.8b same dust without shrinking");
        CenterPlanner.Batch single = batch(crusher, new ItemStack[] { stack(awakened, 100_000_000) }, 200);
        check(
            single.roots == 100_000_000 && items(single.outputs, stack(dust, 1)) == 3_200_000_000L,
            "single recipe multiplies to 3.2b before materialization");
        check(
            mixedInput[0].stackSize == 50_000_000 && mixedInput[1].stackSize == 50_000_000,
            "long planner never debits caller inventory");
        check(
            single.processingSteam > 0 && single.steam >= single.processingSteam,
            "long production keeps nonnegative exact long steam bills");

        // GT .277 FluidExtractorRecipes: cinnabar 128t/4EU -> 1000L mercury.
        Item cinnabar = item(true);
        Fluid mercury = fluid();
        recipe(CenterProcess.FLUID_EXTRACTOR, cinnabar, 1, 128, new ItemStack[0], new FluidStack(mercury, 1000));
        CenterGraph extractor = graph(node(CenterProcess.FLUID_EXTRACTOR, CenterGraph.BUS));
        CenterPlanner.Batch ordinary = batch(extractor, new ItemStack[] { stack(cinnabar, 100_000_000) }, 1);
        check(
            ordinary.roots == expectedParallel
                && fluids(ordinary.outputFluids, new FluidStack(mercury, 1)) == expectedParallel * 1000L,
            "unbatched cinnabar multiplies beyond int at the physical width");
        CenterPlanner.Batch batched = batch(extractor, new ItemStack[] { stack(cinnabar, 100_000_000) }, 200);
        check(
            batched.roots == 100_000_000 && fluids(batched.outputFluids, new FluidStack(mercury, 1)) == 100_000_000_000L
                && batched.outputFluids.size() == 47,
            "batched cinnabar produces exactly 100b L in 47 legal chunks");
    }

    private static void longIntermediatePaths() throws Exception {
        Item raw = item(true), middle = item(false), next = item(false), product = item(false);
        recipe(CenterProcess.CRUSHER, raw, 1, 1, new ItemStack[] { stack(middle, Integer.MAX_VALUE) });
        recipe(CenterProcess.FLUID_EXTRACTOR, middle, 3, 1, new ItemStack[] { stack(next, 3) });
        CenterGraph oneLong = graph(
            node(CenterProcess.CRUSHER, 1),
            node(CenterProcess.FLUID_EXTRACTOR, CenterGraph.BUS));
        CenterPlanner.Batch one = batch(oneLong, new ItemStack[] { stack(raw, 2) }, 200);
        check(
            one.roots == 2 && items(one.outputs, stack(next, 1)) == MAX * 2 - 2
                && items(one.outputs, stack(middle, 1)) == 2,
            "long intermediate preserves native input multiple across chunk boundaries and exports the remainder");
        recipe(CenterProcess.THERMAL_CENTRIFUGE, next, 7, 1, new ItemStack[] { stack(product, 1) });
        CenterGraph twoLong = graph(
            node(CenterProcess.CRUSHER, 1),
            node(CenterProcess.FLUID_EXTRACTOR, 2),
            node(CenterProcess.THERMAL_CENTRIFUGE, CenterGraph.BUS));
        CenterPlanner.Batch two = batch(twoLong, new ItemStack[] { stack(raw, 2) }, 200);
        long middleTotal = MAX * 2, nextTotal = middleTotal / 3 * 3;
        check(
            items(two.outputs, stack(product, 1)) == nextTotal / 7
                && items(two.outputs, stack(next, 1)) == nextTotal % 7
                && items(two.outputs, stack(middle, 1)) == middleTotal % 3,
            "two long intermediate queues preserve exact quantity and both native recipe remainders");
        check(
            two.chains.size() == 1 && two.chains.get(0).roots == 2 && two.chains.get(0).ticks > one.chains.get(0).ticks,
            "slicing keeps one origin and extends its path through each downstream node");

        Item fallbackRaw = item(true), unmatched = item(false);
        recipe(CenterProcess.CRUSHER, fallbackRaw, 1, 1, new ItemStack[] { stack(unmatched, Integer.MAX_VALUE) });
        CenterPlanner.Batch fallback = batch(oneLong, new ItemStack[] { stack(fallbackRaw, 2) }, 200);
        check(
            items(fallback.outputs, stack(unmatched, 1)) == MAX * 2 && fallback.outputs.size() == 2,
            "downstream recipe miss exports the full long intermediate through the existing fallback");

        Item expensiveRaw = item(true), expensiveMiddle = item(false), expensiveProduct = item(false);
        recipe(
            CenterProcess.CRUSHER,
            expensiveRaw,
            1,
            1,
            new ItemStack[] { stack(expensiveMiddle, Integer.MAX_VALUE) });
        recipe(CenterProcess.FLUID_EXTRACTOR, expensiveMiddle, 1, 1, new ItemStack[] { stack(expensiveProduct, 1) });
        CenterPlanner.Session expensive = session(oneLong, new ItemStack[] { stack(expensiveRaw, 2) }, 200, false);
        check(
            complete(expensive, 64) == null && expensive.smallerRootLimit() > 0,
            "long intermediates exceeding the existing recipe-work budget still request shrinking");
    }

    private static void longRewardAndSlicedFinalization() throws Exception {
        Item raw = item(true), product = item(false);
        recipe(CenterProcess.CRUSHER, raw, 1, 1, new ItemStack[] { stack(product, Integer.MAX_VALUE) });
        CenterGraph graph = graph(node(CenterProcess.CRUSHER, CenterGraph.BUS));
        CenterPlanner.Batch ordinary = complete(session(graph, new ItemStack[] { stack(raw, 2) }, 1, true), 64);
        CenterPlanner.Session slicedSession = session(graph, new ItemStack[] { stack(raw, 2) }, 1, true);
        check(
            !slicedSession.advanceUntil(1, 0) && slicedSession.batch() == null,
            "expired deadline cannot publish or start a long reward batch");
        CenterPlanner.Batch sliced = complete(slicedSession, 1);
        check(ordinary != null && sliced != null, "long reward plans finish at both work slice sizes");
        long reward = items(ordinary.bonuses, stack(product, 1));
        check(
            reward > 0 && reward <= MAX * 2 && items(ordinary.outputs, stack(product, 1)) == MAX * 2 + reward,
            "long primary reward samples the full product population and is included exactly once");
        check(
            items(sliced.outputs, stack(product, 1)) == items(ordinary.outputs, stack(product, 1))
                && items(sliced.bonuses, stack(product, 1)) == reward
                && sliced.chainTimes.equals(ordinary.chainTimes),
            "deadline yields never replay random samples or lose long output and chain materialization");
    }

    private static void chunkBudget() throws Exception {
        Item raw = item(true), product = item(false);
        recipe(CenterProcess.CRUSHER, raw, 1, 1, new ItemStack[] { stack(product, Integer.MAX_VALUE) });
        CenterGraph graph = graph(node(CenterProcess.CRUSHER, CenterGraph.BUS));
        CenterPlanner.Batch exact = batch(graph, new ItemStack[] { stack(raw, CenterPlanner.MAX_OUTPUTS) }, 1);
        check(
            exact.outputs.size() == CenterPlanner.MAX_OUTPUTS
                && items(exact.outputs, stack(product, 1)) == MAX * CenterPlanner.MAX_OUTPUTS,
            "existing NBT output budget accepts its exact long chunk boundary");
        CenterPlanner.Session over = session(
            graph,
            new ItemStack[] { stack(raw, CenterPlanner.MAX_OUTPUTS + 1) },
            1,
            false);
        check(
            complete(over, 64) == null && over.smallerRootLimit() > 0,
            "one chunk beyond saved-output budget rejects before any input payment and requests existing shrink");
    }
}
