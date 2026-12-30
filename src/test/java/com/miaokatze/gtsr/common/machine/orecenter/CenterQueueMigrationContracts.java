// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.loader.recipes.PortableWeaponRecipeContracts;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.Materials;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.recipe.RecipeMaps;

/** Isolated native recipe and planner checks; no server, client or world is created. */
public final class CenterQueueMigrationContracts {

    private static Method fixtureItem;

    private CenterQueueMigrationContracts() {}

    public static void main(String[] args) throws Exception {
        if (!com.miaokatze.gtsr.ContractSupport.enterNativeBootstrap(CenterQueueMigrationContracts.class, args)) return;
        Method nativeSetup = com.miaokatze.gtsr.ContractSupport
            .method(PortableWeaponRecipeContracts.class, "bootstrapGt");
        nativeSetup.invoke(null);
        fixtureItem = PortableWeaponRecipeContracts.class.getDeclaredMethod("item", String.class);
        fixtureItem.setAccessible(true);
        check(MetaTileEntityID.ORE_INTEGRATION_CENTER.ID == 14858, "center uses work-machine ID 14858");
        check(
            Arrays.stream(MetaTileEntityID.values())
                .mapToInt(entry -> entry.ID)
                .distinct()
                .count() == MetaTileEntityID.values().length,
            "all GTSR MTE IDs remain unique");
        check(
            Arrays.stream(MetaTileEntityID.values())
                .noneMatch(entry -> entry.ID == 14972),
            "former center slot is no longer registered by GTSR");
        check(
            Arrays.stream(MetaTileEntityID.values())
                .allMatch(entry -> entry.relativeId() >= 0 && entry.relativeId() < 365),
            "all GTSR MTE relative IDs remain strictly below 365 (< 15065 GT5U boundary)");
        check(
            Arrays.stream(MetaTileEntityID.values())
                .noneMatch(entry -> entry.relativeId() == 272),
            "reserved migration relative ID 272 is never reused");
        check(
            Arrays.stream(MetaTileEntityID.values())
                .noneMatch(
                    entry -> entry.ID >= MetaTileEntityID.RETIRED_CLUSTER_MIN_DEFAULT_ID
                        && entry.ID <= MetaTileEntityID.RETIRED_CLUSTER_MAX_DEFAULT_ID),
            "tombstoned processing cluster IDs 15051..15064 (relative 351..364) are never reused");
        queueAdmission();
        queuePersistence();
        System.out.println("PASS center queue and tombstone IDs: " + checks() + " checks; game_started=false");
    }

    private static Item item(String key) throws Exception {
        return (Item) fixtureItem.invoke(null, "gtsr_queue_contract:" + key);
    }

    private static ItemStack ore(Item item, int count) {
        return new ItemStack(item, count);
    }

    private static void queueAdmission() throws Exception {
        Item a = item("ore_a"), b = item("ore_b"), missing = item("ore_without_recipe");
        Item unrelated = item("unrelated"), output = item("product");
        OreDictionary.registerOre("rawOreQueueAlpha", ore(a, 1));
        OreDictionary.registerOre("rawOreQueueBeta", ore(b, 1));
        OreDictionary.registerOre("rawOreQueueMissing", ore(missing, 1));
        for (Item input : Arrays.asList(a, b)) GTValues.RA.stdBuilder()
            .itemInputs(ore(input, 1))
            .itemOutputs(ore(output, 1))
            .duration(40)
            .eut(2)
            .addTo(RecipeMaps.maceratorRecipes);

        ItemStack[] scarce = { ore(a, 120), ore(b, 119), ore(unrelated, 100000) };
        check(plan(scarce, true) == null, "unrelated items cannot fill the current 240 parallel lanes");
        check(scarce[0].stackSize == 120 && scarce[1].stackSize == 119, "waiting leaves input stacks unchanged");
        CenterPlanner.Batch mixed = plan(new ItemStack[] { ore(a, 120), ore(b, 120) }, true);
        check(mixed != null && mixed.roots == 240, "different ores combine to fill current parallel exactly");
        check(mixed.consumed.size() == 2, "both ore identities are consumed by the accepted plan");
        check(
            plan(new ItemStack[] { ore(a, 6), ore(missing, 24) }, true) == null,
            "a matching ore without a native recipe cannot fill the committed parallel lanes");
        CenterPlanner.Batch immediate = plan(new ItemStack[] { ore(a, 1) }, false);
        check(immediate != null && immediate.roots == 1, "disabled queue retains immediate small batches");
        check(plan(new ItemStack[] { ore(a, 239) }, true) == null, "one short of full parallel remains queued");
        CenterPlanner.Session expanded = planner(new ItemStack[] { ore(a, 479) }, true, 0, 2, 0);
        check(expanded.parallelLimit() == 480 && expanded.batch() == null, "sector expansion raises the queue target");
        check(
            planner(new ItemStack[] { ore(a, 480) }, true, 0, 2, 0).batch().roots == 480,
            "expanded sectors accept their full parallel count");
        CenterPlanner.Session upgraded = planner(new ItemStack[] { ore(a, 959) }, true, 1, 1, 0);
        check(upgraded.parallelLimit() == 960 && upgraded.batch() == null, "structure grade raises the queue target");
        check(
            planner(new ItemStack[] { ore(a, 960) }, true, 1, 1, 0).batch().roots == 960,
            "upgraded structure accepts its full parallel count");

        Fluid original = Materials.NitricAcid.mFluid;
        Fluid acid = new Fluid("gtsr_queue_contract_nitric");
        FluidRegistry.registerFluid(acid);
        Materials.NitricAcid.mFluid = acid;
        try {
            CenterPlanner.Session unpaid = planner(
                new ItemStack[] { ore(a, 240) },
                true,
                0,
                1,
                1,
                new FluidStack(acid, 3));
            check(
                unpaid.parallelLimit() == 240 && unpaid.batch() != null,
                "a booster without its dose cannot increase the admission target");
            CenterPlanner.Session boosted = planner(
                new ItemStack[] { ore(a, 379) },
                true,
                0,
                1,
                1,
                new FluidStack(acid, 4));
            check(
                boosted.parallelLimit() == 380 && boosted.batch() == null,
                "the paid parallel boost updates the target before native planning");
            check(
                planner(new ItemStack[] { ore(a, 380) }, true, 0, 1, 1, new FluidStack(acid, 4)).batch().roots == 380,
                "paid parallel boost admits a full batch");
        } finally {
            Materials.NitricAcid.mFluid = original;
        }
    }

    private static CenterPlanner.Batch plan(ItemStack[] input, boolean queue) {
        return planner(input, queue, 0, 1, 0).batch();
    }

    private static CenterPlanner.Session planner(ItemStack[] input, boolean queue, int tier, int sectors,
        int parallelModules, FluidStack... supply) {
        CenterGraph graph = new CenterGraph(
            1,
            "queue",
            0,
            true,
            Collections.emptyList(),
            Collections.singletonList(new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.BUS)));
        int[][] modules = new int[CenterModule.values().length][3];
        modules[CenterModule.CRUSHER.ordinal()][0] = 1;
        modules[CenterModule.PARALLEL.ordinal()][0] = parallelModules;
        CenterPlanner.Session session = new CenterPlanner.Session(
            Collections.singletonList(graph),
            input,
            supply,
            modules,
            tier,
            sectors,
            32,
            0,
            0,
            17,
            false,
            true,
            100000,
            1);
        session.queueMode(queue);
        int slices = 0;
        while (!session.advance(64, Long.MAX_VALUE)) {
            if (++slices > 100) throw new AssertionError("Queue planning did not finish");
        }
        return session;
    }

    private static void queuePersistence() throws Exception {
        Constructor<MTEMineralIntegrationCenter> constructor = MTEMineralIntegrationCenter.class
            .getDeclaredConstructor(String.class);
        constructor.setAccessible(true);
        MTEMineralIntegrationCenter center = constructor.newInstance("queue_contract");
        center.setBaseMetaTileEntity(new BaseMetaTileEntity());
        NBTTagCompound saved = new NBTTagCompound();
        saved.setBoolean("CenterQueueMode", true);
        saved.setInteger("CenterDuration", 100);
        saved.setInteger("CenterElapsed", 37);
        saved.setLong("CenterSteam", 12345);
        saved.setLong("CenterEnergy", 20000);
        saved.setInteger("CenterTotalParallel", 960);
        saved.setInteger("CenterBatchRoots", 915);
        saved.setInteger("CenterBatchRounds", 1);
        saved.setInteger("CenterBatchCapacity", 12000);
        saved.setBoolean("CenterBatched", true);
        saved.setInteger("CenterBatchModifier", 128);
        saved.setBoolean("CenterBillBreakdownKnown", true);
        saved.setLong("CenterProcessingEnergy", 16000);
        saved.setLong("CenterMaintenanceEnergy", 4000);
        saved.setLong("CenterProcessingSteam", 12000);
        saved.setLong("CenterMaintenanceSteam", 345);
        saved.setDouble("CenterWeightedTicks", 42.5);
        NBTTagList chains = new NBTTagList();
        NBTTagCompound chain = new NBTTagCompound();
        chain.setLong("GraphId", 7);
        chain.setString("Name", "fixture ore");
        chain.setInteger("Roots", 915);
        chain.setDouble("Ticks", 42.5);
        chains.appendTag(chain);
        saved.setTag("CenterChainTimes", chains);
        center.loadNBTData(saved);
        NBTTagCompound restored = new NBTTagCompound();
        center.saveNBTData(restored);
        check(restored.getBoolean("CenterQueueMode"), "queue selection survives the production NBT round trip");
        check(
            restored.getInteger("CenterDuration") == 100 && restored.getInteger("CenterElapsed") == 37
                && restored.getLong("CenterSteam") == 12345
                && restored.getLong("CenterEnergy") == 20000,
            "queue persistence preserves the paid batch progress and bill");
        check(
            restored.getInteger("CenterTotalParallel") == 960 && restored.getInteger("CenterBatchRoots") == 915
                && restored.getInteger("CenterBatchRounds") == 1,
            "new batch parallel, actual roots and charged round count survive NBT");
        check(
            restored.getInteger("CenterBatchCapacity") == 12000 && restored.getBoolean("CenterBatched")
                && restored.getInteger("CenterBatchModifier") == 128,
            "fixed-target capacity, batching state and selected modifier survive NBT independently of P");
        check(
            restored.getBoolean("CenterBillBreakdownKnown") && restored.getLong("CenterProcessingEnergy") == 16000
                && restored.getLong("CenterMaintenanceEnergy") == 4000
                && restored.getLong("CenterProcessingSteam") == 12000
                && restored.getLong("CenterMaintenanceSteam") == 345,
            "processing and maintenance bill components survive the production NBT round trip");
        check(
            restored.getDouble("CenterWeightedTicks") == 42.5
                && chains.equals(restored.getTagList("CenterChainTimes", 10)),
            "weighted duration and original chain rows survive NBT without recomputation");
        check(
            "status.read_only".equals(center.configureQueue(null, false)),
            "queue settings require the normal player authority");
        saved.removeTag("CenterBatchCapacity");
        saved.removeTag("CenterBatched");
        saved.removeTag("CenterBatchModifier");
        center.loadNBTData(saved);
        center.saveNBTData(restored);
        check(
            restored.getInteger("CenterBatchCapacity") == 960 && !restored.getBoolean("CenterBatched")
                && restored.getInteger("CenterBatchModifier") == 1,
            "old paid batches display their original P without inferring the new batching state");
        check(
            restored.getInteger("CenterDuration") == 100 && restored.getInteger("CenterElapsed") == 37
                && restored.getLong("CenterSteam") == 12345
                && restored.getLong("CenterEnergy") == 20000
                && restored.getLong("CenterProcessingEnergy") == 16000
                && restored.getLong("CenterMaintenanceEnergy") == 4000,
            "loading an old paid batch preserves its original progress and charges without recalculation");
        center.loadNBTData(new NBTTagCompound());
        center.saveNBTData(restored);
        check(
            !restored.getBoolean("CenterQueueMode"),
            "old saves retain immediate processing until queue mode is enabled");
        check(
            !restored.getBoolean("CenterBillBreakdownKnown") && restored.getLong("CenterProcessingEnergy") == 0
                && restored.getLong("CenterMaintenanceEnergy") == 0
                && restored.getLong("CenterProcessingSteam") == 0
                && restored.getLong("CenterMaintenanceSteam") == 0
                && restored.getTagList("CenterChainTimes", 10)
                    .tagCount() == 0,
            "old saves mark the unavailable breakdown unknown and do not retain a previous batch ledger");
    }
}
