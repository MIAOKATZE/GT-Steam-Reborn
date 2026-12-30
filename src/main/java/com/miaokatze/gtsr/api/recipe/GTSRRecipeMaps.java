// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.api.recipe;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidStack;

import com.gtnewhorizons.modularui.common.widget.ProgressBar;
import com.miaokatze.gtsr.common.machine.GeothermalByproducts;
import com.miaokatze.gtsr.config.Config;
import com.miaokatze.gtsr.loader.recipes.ProsperityAirCompressorRecipes;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.gui.modularui.GTUITextures;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMapBackend;
import gregtech.api.recipe.RecipeMapBuilder;
import gregtech.nei.formatter.DefaultSpecialValueFormatter;
import gregtech.nei.formatter.INEISpecialInfoFormatter;

public class GTSRRecipeMaps {

    private static final INEISpecialInfoFormatter AIR_COMPRESSOR_FORMATTER = recipeInfo -> {
        List<String> result = new ArrayList<>(DefaultSpecialValueFormatter.INSTANCE.format(recipeInfo));
        if (recipeInfo.recipe.mFluidOutputs != null) {
            for (FluidStack output : recipeInfo.recipe.mFluidOutputs) {
                String source = ProsperityAirCompressorRecipes.sourceKey(output);
                if (source != null) {
                    int width = recipeInfo.recipeMap.getFrontend()
                        .getNEIProperties().recipeBackgroundSize.width - 10;
                    result.addAll(
                        GTSteamReborn.proxy.wrapAirCompressorSourceInfo(
                            StatCollector.translateToLocalFormatted(source, Config.prosperityDimId),
                            width));
                }
                if (output != null && output.getFluid() != null
                    && "netherair".equals(
                        output.getFluid()
                            .getName())) {
                    result.add(
                        EnumChatFormatting.LIGHT_PURPLE
                            + StatCollector.translateToLocal("gtsr.tooltip.air_compressor.nether_recipe"));
                    break;
                }
            }
        }
        return result;
    };

    public static final RecipeMap<RecipeMapBackend> largeCokeOvenRecipes = RecipeMapBuilder
        .of("gtsr.recipe.large_coke_oven")
        .maxIO(1, 1, 0, 1)
        .minInputs(1, 0)
        .progressBar(GTUITextures.PROGRESSBAR_ARROW, ProgressBar.Direction.RIGHT)
        .build();

    public static final RecipeMap<RecipeMapBackend> siemensMartinRecipes = RecipeMapBuilder
        .of("gtsr.recipe.siemens_martin_furnace")
        .maxIO(2, 2, 0, 0)
        .minInputs(1, 0)
        .progressBar(GTUITextures.PROGRESSBAR_ARROW, ProgressBar.Direction.RIGHT)
        .build();

    public static final RecipeMap<RecipeMapBackend> ammoniaPlantRecipes = RecipeMapBuilder
        .<RecipeMapBackend>of("gtsr.recipe.ammonia_plant", properties -> new RecipeMapBackend(properties) {

            @Override
            public boolean containsInput(net.minecraftforge.fluids.Fluid fluid) {
                // Thermal steam is an input obligation even though it is not a recipe ingredient.
                return fluid != null
                    && (fluid == gregtech.api.enums.Materials.Steam.mGas || super.containsInput(fluid));
            }
        })
        .maxIO(0, 2, 2, 1)
        .minInputs(0, 2)
        .progressBar(GTUITextures.PROGRESSBAR_ARROW, ProgressBar.Direction.RIGHT)
        .build();

    public static final RecipeMap<RecipeMapBackend> airCompressorRecipes = RecipeMapBuilder
        .of("gtsr.recipe.air_compressor")
        .maxIO(0, 0, 1, 1)
        .minInputs(0, 0)
        .progressBar(GTUITextures.PROGRESSBAR_ARROW, ProgressBar.Direction.RIGHT)
        .neiSpecialInfoFormatter(AIR_COMPRESSOR_FORMATTER)
        .build();

    public static final RecipeMap<RecipeMapBackend> atmosphericCentrifugeRecipes = RecipeMapBuilder
        .of("gtsr.recipe.atmospheric_centrifuge")
        .maxIO(0, 0, 1, 9)
        .minInputs(0, 1)
        .progressBar(GTUITextures.PROGRESSBAR_ARROW, ProgressBar.Direction.RIGHT)
        .frontend(FluidGridFrontend::new)
        .build();

    private static final INEISpecialInfoFormatter GEOTHERMAL_CHIP_FORMATTER = recipeInfo -> {
        List<String> result = new ArrayList<>(DefaultSpecialValueFormatter.INSTANCE.format(recipeInfo));
        if (recipeInfo.recipe.mSpecialValue == GeothermalByproducts.CHIP_REQUIRED) {
            result.add(
                EnumChatFormatting.DARK_AQUA
                    + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.chip_required"));
        }
        return result;
    };

    public static final RecipeMap<RecipeMapBackend> geothermalSteamBoilerRecipes = RecipeMapBuilder
        .of("gtsr.recipe.geothermal_steam_boiler")
        .maxIO(0, 12, 1, 0)
        .minInputs(0, 1)
        .progressBar(GTUITextures.PROGRESSBAR_ARROW, ProgressBar.Direction.RIGHT)
        .neiSpecialInfoFormatter(GEOTHERMAL_CHIP_FORMATTER)
        .build();

    private static final INEISpecialInfoFormatter STEAM_FLUID_DRILL_FORMATTER = recipeInfo -> {
        List<String> result = new ArrayList<>();
        if (recipeInfo.recipe.mFluidOutputs != null && recipeInfo.recipe.mFluidOutputs.length > 0) {
            FluidStack output = recipeInfo.recipe.mFluidOutputs[0];
            if (output != null && output.getFluid() != null) {
                String fluidName = output.getFluid()
                    .getName();
                // 蒸馏水模式：水模式的20%（独立显示）；盐水模式：水模式的10%；岩浆模式：下界5%/其他0.5%
                if ("ic2distilledwater".equals(fluidName)) {
                    result.add(
                        EnumChatFormatting.GOLD
                            + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.nei_efficiency_20"));
                } else if ("saltwater".equals(fluidName)) {
                    result.add(
                        EnumChatFormatting.GOLD
                            + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.nei_efficiency_10"));
                } else if ("lava".equals(fluidName)) {
                    result.add(
                        EnumChatFormatting.GOLD
                            + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.nei_efficiency_lava"));
                }
            }
        }
        return result;
    };

    public static final RecipeMap<RecipeMapBackend> steamFluidDrillRecipes = RecipeMapBuilder
        .of("gtsr.recipe.steam_fluid_drill")
        .maxIO(0, 0, 0, 1)
        .minInputs(0, 0)
        .progressBar(GTUITextures.PROGRESSBAR_ARROW, ProgressBar.Direction.RIGHT)
        .neiSpecialInfoFormatter(STEAM_FLUID_DRILL_FORMATTER)
        .build();

    // 蒸汽奇点纠缠装置（展示用伪合成表：1 流体入槽 → 1 奇点出槽；描述说明获取方式）
    private static final INEISpecialInfoFormatter STEAM_SINGULARITY_ENTANGLER_FORMATTER = recipeInfo -> {
        List<String> result = new ArrayList<>();
        result.add(
            EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.singularity_entangler.nei_use"));
        return result;
    };

    public static final RecipeMap<RecipeMapBackend> steamSingularityEntanglerRecipes = RecipeMapBuilder
        .of("gtsr.recipe.steam_singularity_entangler")
        .maxIO(0, 1, 1, 0)
        .minInputs(0, 0)
        .progressBar(GTUITextures.PROGRESSBAR_ARROW, ProgressBar.Direction.RIGHT)
        .neiSpecialInfoFormatter(STEAM_SINGULARITY_ENTANGLER_FORMATTER)
        .build();

    // 临界纠缠奇点稳定装置（展示用伪合成表：1 致密态流体入槽 → 1 临界奇点出槽）
    private static final INEISpecialInfoFormatter CRITICAL_SINGULARITY_COMPRESSOR_FORMATTER = recipeInfo -> {
        List<String> result = new ArrayList<>();
        result
            .add(EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.critical_compressor.nei_use"));
        return result;
    };

    public static final RecipeMap<RecipeMapBackend> criticalSingularityCompressorRecipes = RecipeMapBuilder
        .of("gtsr.recipe.critical_singularity_compressor")
        .maxIO(0, 1, 1, 0)
        .minInputs(0, 0)
        .progressBar(GTUITextures.PROGRESSBAR_ARROW, ProgressBar.Direction.RIGHT)
        .neiSpecialInfoFormatter(CRITICAL_SINGULARITY_COMPRESSOR_FORMATTER)
        .build();

    // 致密态操纵装置（展示用伪合成表：1 流体入槽 → 1 流体出槽；压缩/解压共用）
    public static final RecipeMap<RecipeMapBackend> denseStateManipulatorRecipes = RecipeMapBuilder
        .of("gtsr.recipe.dense_state_manipulator")
        .maxIO(0, 0, 1, 1)
        .minInputs(0, 0)
        .progressBar(GTUITextures.PROGRESSBAR_ARROW, ProgressBar.Direction.RIGHT)
        .build();

    public static final RecipeMap<RecipeMapBackend> gearSteamCompressorRecipes = RecipeMapBuilder
        .of("gtsr.recipe.gear_steam_compressor")
        .maxIO(0, 0, 1, 2)
        .minInputs(0, 0)
        .progressBar(GTUITextures.PROGRESSBAR_ARROW, ProgressBar.Direction.RIGHT)
        .build();
}
