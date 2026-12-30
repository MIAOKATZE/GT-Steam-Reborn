// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.loader.recipes;

import static com.miaokatze.gtsr.loader.recipes.RecipeLoaderUtils.get;
import static com.miaokatze.gtsr.loader.recipes.RecipeLoaderUtils.hasNull;
import static com.miaokatze.gtsr.loader.recipes.RecipeLoaderUtils.log;
import static com.miaokatze.gtsr.loader.recipes.RecipeLoaderUtils.warn;
import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.recipe.RecipeMaps.implosionRecipes;

import java.util.Collection;

import net.minecraft.item.ItemStack;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.blocks.BlockSteamComponent;
import com.miaokatze.gtsr.common.blocks.BlocksGTSR;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;

/**
 * 杂项配方（SR-A03 组六，自 GTSRRecipeLoader 门面原样迁出）：聚爆压缩机（2 临界奇点 →
 * 8 普通奇点）/加固砖高炉控制器。方法体逐字未动；
 * 注册顺序与错误隔离由门面 run() 派发表 + safeRegister 单点决定。
 */
public final class MiscRecipes {

    private MiscRecipes() {}

    /** Gear-based crafting and assembly, plus one-way conversion of existing native GT gearboxes. */
    public static void registerTungstenSteelGearboxRecipes() {
        boolean crafted = GTModHandler.addCraftingRecipe(
            new ItemStack(BlocksGTSR.tungstenSteelGearbox),
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "PhP", "GFG", "PwP", 'P', GTOreDictUnificator.get(OrePrefixes.plate, Materials.Steel, 1),
                'G', GTOreDictUnificator.get(OrePrefixes.gearGt, Materials.TungstenSteel, 1), 'F',
                GTOreDictUnificator.get(OrePrefixes.frameGt, Materials.TungstenSteel, 1) });
        if (!crafted) throw new IllegalStateException("Failed to register tungstensteel gearbox crafting recipe");

        Collection<GTRecipe> assembled = GTValues.RA.stdBuilder()
            .itemInputs(
                GTOreDictUnificator.get(OrePrefixes.plate, Materials.Steel, 4),
                GTOreDictUnificator.get(OrePrefixes.frameGt, Materials.TungstenSteel, 1),
                GTOreDictUnificator.get(OrePrefixes.gearGt, Materials.TungstenSteel, 2))
            .circuit(3)
            .itemOutputs(new ItemStack(BlocksGTSR.tungstenSteelGearbox))
            .duration(200)
            .eut(TierEU.RECIPE_LV)
            .addTo(assemblerRecipes);
        if (assembled.isEmpty()) throw new IllegalStateException("Failed to register tungstensteel gearbox assembly");

        boolean converted = GTModHandler.addShapelessCraftingRecipe(
            new ItemStack(BlocksGTSR.tungstenSteelGearbox),
            new Object[] { ItemList.Casing_Gearbox_TungstenSteel.get(1) });
        if (!converted) throw new IllegalStateException("Failed to register native tungstensteel gearbox conversion");
    }

    public static void registerSteamComponentRecipes() {
        registerSteamComponentRecipes(
            Materials.Aluminium,
            BlocksGTSR.aluminiumPipeCasing,
            BlocksGTSR.aluminiumGearbox,
            BlocksGTSR.aluminiumFirebox);
        registerSteamComponentRecipes(
            Materials.StainlessSteel,
            BlocksGTSR.stainlessSteelPipeCasing,
            BlocksGTSR.stainlessSteelGearbox,
            BlocksGTSR.stainlessSteelFirebox);
    }

    private static void registerSteamComponentRecipes(Materials material, BlockSteamComponent pipe,
        BlockSteamComponent gearbox, BlockSteamComponent firebox) {
        Object plate = OrePrefixes.plate.get(material);
        Object frame = OrePrefixes.frameGt.get(material);
        registerSteamComponentRecipe(
            pipe,
            "PIP",
            "IFI",
            "PIP",
            'P',
            plate,
            'I',
            OrePrefixes.pipeMedium.get(material),
            'F',
            frame);
        registerSteamComponentRecipe(
            gearbox,
            "PhP",
            "GFG",
            "PwP",
            'P',
            plate,
            'G',
            OrePrefixes.gearGt.get(material),
            'F',
            frame);
        registerSteamComponentRecipe(
            firebox,
            "PSP",
            "SFS",
            "PSP",
            'P',
            plate,
            'S',
            OrePrefixes.stick.get(material),
            'F',
            frame);
    }

    private static void registerSteamComponentRecipe(BlockSteamComponent block, Object... recipe) {
        if (!GTModHandler.addCraftingRecipe(new ItemStack(block), GTModHandler.RecipeBits.BITS, recipe)) {
            throw new IllegalStateException("Failed to register crafting recipe for " + block.registryName());
        }
    }

    // 聚爆压缩机配方：2 临界蒸汽纠缠奇点 → 8 普通蒸汽纠缠奇点（duration 20、eut 30，不需要爆炸物）。
    // 使用 2 个 itemInput 使 GT5U implosionRecipes 的 recipeEmitter 走"原样注册"路径，不派生 ITNT/炸药变体；
    // 若只放 1 个输入会强制派生爆炸物变体，且 validateOutputCount 会拒绝 5 个以上的输出。
    public static void registerImplosionRecipes() {
        GTValues.RA.stdBuilder()
            .itemInputs(
                GTSRItemList.CriticalSteamEntangledSingularity.get(1),
                GTSRItemList.CriticalSteamEntangledSingularity.get(1))
            .itemOutputs(GTSRItemList.SteamEntangledSingularity.get(8))
            .duration(20)
            .eut(30)
            .addTo(implosionRecipes);
    }

    /**
     * 注册加固砖高炉控制器的工作台合成配方。
     * <p>
     * 配方：GT5U 砖高炉控制器居中，周围 8 格钢板。
     * 若 GT5U 砖高炉控制器或钢板为 null，则跳过并记录警告。
     */
    public static void registerReinforcedBrickBlastFurnaceRecipe() {
        log("Registering Reinforced Brick Blast Furnace crafting recipe...");

        ItemStack brickBlastFurnace = get(ItemList.Machine_Bricked_BlastFurnace, 1);
        ItemStack steelPlate = get(OrePrefixes.plate, Materials.Steel, 1);
        ItemStack output = get(GTSRItemList.ReinforcedBrickBlastFurnace, 1);

        if (hasNull(output, brickBlastFurnace, steelPlate)) {
            warn("Skipped ReinforcedBrickBlastFurnace recipe - output or inputs are null");
            return;
        }

        GTModHandler.addCraftingRecipe(
            output,
            GTModHandler.RecipeBits.BITSD,
            new Object[] { "SSS", "SBS", "SSS", 'S', steelPlate, 'B', brickBlastFurnace });

        log("Reinforced Brick Blast Furnace recipe registered.");
    }

}
