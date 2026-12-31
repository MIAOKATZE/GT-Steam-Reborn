// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.loader.recipes;

import static com.miaokatze.gtsr.loader.recipes.RecipeLoaderUtils.get;
import static com.miaokatze.gtsr.loader.recipes.RecipeLoaderUtils.hasNull;
import static com.miaokatze.gtsr.loader.recipes.RecipeLoaderUtils.log;
import static com.miaokatze.gtsr.loader.recipes.RecipeLoaderUtils.warn;
import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTModHandler;
import gtPlusPlus.core.material.MaterialsAlloy;
import gtPlusPlus.xmod.gregtech.api.enums.GregtechItemList;

/** 仓室的工作台和组装机配方。 */
public final class HatchRecipes {

    private HatchRecipes() {}

    public static void registerHatchRecipes() {
        log("Registering hatch recipes...");

        GTValues.RA.stdBuilder()
            .itemInputs(
                ItemList.Hull_LV.get(1),
                ItemList.Sensor_LV.get(2),
                new ItemStack(Items.comparator, 2),
                ItemList.Cover_ActivityDetector.get(1),
                get(OrePrefixes.circuit, Materials.LV, 2))
            .circuit(15)
            .fluidInputs(Materials.SolderingAlloy.getMolten(INGOTS))
            .itemOutputs(GTSRItemList.RedstoneHatch.get(1))
            .duration(20 * SECONDS)
            .eut(TierEU.RECIPE_LV)
            .addTo(assemblerRecipes);

        ItemStack tumbagaPlate = MaterialsAlloy.TUMBAGA.getPlate(1);
        if (tumbagaPlate == null) {
            warn("MaterialsAlloy.TUMBAGA.getPlate(1) returned null! Falling back to RoseGold plate.");
            tumbagaPlate = get(OrePrefixes.plate, Materials.RoseGold, 1);
        }

        // 蒸汽输入仓/输出仓合成表的 'D' 位置原为 BC 储罐（BuildCraft tankBlock），
        // 现替换为 MC 铁桶（Items.bucket），降低对 BuildCraft 的硬依赖。
        ItemStack ironBucket = new ItemStack(Items.bucket);

        ItemStack gtSteamHatch = GregtechItemList.Hatch_Input_Steam.get(1);
        if (gtSteamHatch == null) {
            warn("GregtechItemList.Hatch_Input_Steam is null!");
        }

        GTModHandler.addCraftingRecipe(
            GTSRItemList.SteamInputHatchGeneric.get(1),
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "ABA", "CDC", "ABA", 'A', "plateBronze", 'B', tumbagaPlate, 'C', "plateTin", 'D',
                ironBucket });

        GTModHandler.addCraftingRecipe(
            GTSRItemList.SteamOutputHatchGeneric.get(1),
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "ABA", "CDC", "ABA", 'A', "plateBronze", 'B', "plateTin", 'C', tumbagaPlate, 'D',
                ironBucket });

        GTModHandler.addCraftingRecipe(
            GTSRItemList.SteamOutputHatch.get(1),
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "ABA", "CDC", "ABA", 'A', "plateBronze", 'B', "plateTin", 'C', tumbagaPlate, 'D',
                "pipeHugeBronze" });

        GTModHandler.addCraftingRecipe(
            GTSRItemList.PressureSteamOutputHatch.get(1),
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "ABA", "CDC", "ABA", 'A', "screwSteel", 'B', "plateSteel", 'C', "plateSteel", 'D',
                GTSRItemList.SteamOutputHatch.get(1) });

        GTModHandler.addCraftingRecipe(
            GTSRItemList.PressureSteamHatch.get(1),
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "ABA", "CDC", "ABA", 'A', "screwSteel", 'B', "plateSteel", 'C', "plateSteel", 'D',
                gtSteamHatch });

        GTModHandler.addCraftingRecipe(
            GTSRItemList.SteamCoolingHatch.get(1),
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "ABA", "CDC", "ABA", 'A', "plateBronze", 'B', "pipeNonupleCopper", 'C', "pipeNonupleCopper",
                'D', get(OrePrefixes.frameGt, Materials.Bronze, 1) });

        GTModHandler.addCraftingRecipe(
            GTSRItemList.PressureSteamCoolingHatch.get(1),
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "ABA", "CDC", "ABA", 'A', "screwSteel", 'B', "plateSteel", 'C', "plateSteel", 'D',
                GTSRItemList.SteamCoolingHatch.get(1) });
        registerHighPressureHatch(GTSRItemList.PressureSteamHatch, GTSRItemList.HighPressureSteamHatch, 20);
        registerHighPressureHatch(
            GTSRItemList.PressureSteamCoolingHatch,
            GTSRItemList.HighPressureFluidCoolingHatch,
            30);

        // 巨型空气输入仓：装配机配方 = 64×HV输入仓 + 1×蒸汽纠缠奇点（v1.8.5 起不再用流体，
        // 彻底规避 Air/NetherAir 流体/单元在运行时返回 null 导致注册异常的历史问题，见 v1.8.4 Bug2）
        ItemStack megaAirHatchOut = GTSRItemList.MegaAirInputHatch.get(1);
        ItemStack megaAirHatchSingularity = GTSRItemList.SteamEntangledSingularity.get(1);
        if (megaAirHatchOut != null && megaAirHatchSingularity != null) {
            GTValues.RA.stdBuilder()
                .itemInputs(ItemList.Hatch_Input_HV.get(64), megaAirHatchSingularity)
                .circuit(17)
                .itemOutputs(megaAirHatchOut)
                .duration(15 * SECONDS)
                .eut(TierEU.RECIPE_HV)
                .addTo(assemblerRecipes);
        } else {
            warn("Skipped MegaAirInputHatch assembler recipe - output or singularity is null");
        }

        GTModHandler.addCraftingRecipe(
            GTSRItemList.SteamHubInputHatch.get(1),
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "ABA", "CDC", "ABA", 'A', "screwBronze", 'B', "pipeHugeBronze", 'C', "pipeHugeBronze", 'D',
                GTSRItemList.SteamInputHatchGeneric.get(1) });

        GTModHandler.addCraftingRecipe(
            GTSRItemList.SteamHubOutputHatch.get(1),
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "ABA", "CDC", "ABA", 'A', "screwBronze", 'B', "pipeHugeBronze", 'C', "pipeHugeBronze", 'D',
                GTSRItemList.SteamOutputHatchGeneric.get(1) });

        GTModHandler.addCraftingRecipe(
            GTSRItemList.WaterHubInputHatch.get(1),
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "ABA", "CDC", "ABA", 'A', "screwBronze", 'B', "plateBronze", 'C', "pipeLargeBronze", 'D',
                GTSRItemList.SteamInputHatchGeneric.get(1) });

        GTModHandler.addCraftingRecipe(
            GTSRItemList.WaterHubOutputHatch.get(1),
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "ABA", "CDC", "ABA", 'A', "screwBronze", 'B', "plateBronze", 'C', "pipeLargeBronze", 'D',
                GTSRItemList.SteamOutputHatchGeneric.get(1) });

        GTModHandler.addCraftingRecipe(
            GTSRItemList.HubStorageUnit.get(1),
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "ABA", "CDC", "ABA", 'A', "screwBronze", 'B', "plateTripleBronze", 'C', "plateTripleBronze",
                'D', GregtechItemList.GTFluidTank_ULV.get(1) });

        GTModHandler.addCraftingRecipe(
            GTSRItemList.ReinforcedHubStorageUnit.get(1),
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "ABA", "CDC", "ABA", 'A', "screwSteel", 'B', "plateTripleSteel", 'C', "plateTripleBronze",
                'D', GTSRItemList.HubStorageUnit.get(1) });
        registerHubUnit(
            GTSRItemList.ReinforcedHubStorageUnit,
            GTSRItemList.AluminiumHubStorageUnit,
            ItemList.Super_Tank_LV,
            Materials.Aluminium,
            OrePrefixes.plateTriple,
            TierEU.RECIPE_LV,
            20);
        registerHubUnit(
            GTSRItemList.AluminiumHubStorageUnit,
            GTSRItemList.StainlessSteelHubStorageUnit,
            ItemList.Super_Tank_MV,
            Materials.StainlessSteel,
            OrePrefixes.plateTriple,
            TierEU.RECIPE_MV,
            30);
        registerHubUnit(
            GTSRItemList.StainlessSteelHubStorageUnit,
            GTSRItemList.TitaniumHubStorageUnit,
            ItemList.Super_Tank_EV,
            Materials.Titanium,
            OrePrefixes.plateDense,
            TierEU.RECIPE_EV,
            50);

        log("Hatch recipes done.");
    }

    private static void registerHighPressureHatch(GTSRItemList input, GTSRItemList output, int seconds) {
        GTValues.RA.stdBuilder()
            .itemInputs(
                input.get(1),
                ItemList.Super_Tank_MV.get(1),
                ItemList.Electric_Pump_MV.get(2),
                get(OrePrefixes.plateTriple, Materials.StainlessSteel, 4))
            .itemOutputs(output.get(1))
            .duration(seconds * SECONDS)
            .eut(TierEU.RECIPE_MV)
            .addTo(assemblerRecipes);
    }

    private static void registerHubUnit(GTSRItemList input, GTSRItemList output, ItemList tank, Materials material,
        OrePrefixes plate, long eu, int seconds) {
        GTValues.RA.stdBuilder()
            .itemInputs(input.get(1), tank.get(1), get(plate, material, 4), get(OrePrefixes.screw, material, 4))
            .itemOutputs(output.get(1))
            .duration(seconds * SECONDS)
            .eut(eu)
            .addTo(assemblerRecipes);
    }

    /**
     * 蒸馏水仓配方：蓄水仓（Reservoir Hatch）+ 16 个蒸汽纠缠奇点，
     * 电功率 24 EU/t，耗时 1600 tick。
     */
    public static void registerDistilledWaterHatchRecipe() {
        log("Registering Distilled Water Hatch recipe...");

        ItemStack distilledOut = get(GTSRItemList.DistilledWaterHatch, 1);
        if (hasNull(distilledOut)) {
            warn("Skipped DistilledWaterHatch recipe - output is null");
            return;
        }

        ItemStack[] inputs = new ItemStack[] { GregtechItemList.Hatch_Reservoir.get(1),
            get(GTSRItemList.SteamEntangledSingularity, 16) };
        if (hasNull(inputs)) {
            warn("Skipped DistilledWaterHatch recipe - inputs contain null");
            return;
        }

        GTValues.RA.stdBuilder()
            .itemInputs(inputs)
            .itemOutputs(distilledOut)
            .duration(1600)
            .eut(24)
            .addTo(assemblerRecipes);
        log("Distilled Water Hatch recipe registered.");
    }

}
