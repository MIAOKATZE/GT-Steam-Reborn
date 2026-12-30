// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.loader.recipes;

import static com.miaokatze.gtsr.common.machine.MTEAirCompressor.BRONZE_CYCLE_TICKS;
import static com.miaokatze.gtsr.common.machine.MTEAirCompressor.BRONZE_OUTPUT_PER_CYCLE;
import static com.miaokatze.gtsr.common.machine.MTEAirCompressor.BRONZE_STEAM_RATE;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.api.recipe.GTSRRecipeMaps;
import com.miaokatze.gtsr.common.dimension.prosperity.air.GTSRProsperityAirMaterials;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.Materials;

/** Display recipes: actual extraction is dispatched by ProsperityAirLookup in the compressor. */
public final class ProsperityAirCompressorRecipes {

    private ProsperityAirCompressorRecipes() {}

    public static void register() {
        Materials[] feeds = { GTSRProsperityAirMaterials.WastesSigh, GTSRProsperityAirMaterials.ThickGrease,
            GTSRProsperityAirMaterials.MetalGrit, GTSRProsperityAirMaterials.UmbralMire,
            GTSRProsperityAirMaterials.SanzuResidualSteam, GTSRProsperityAirMaterials.WitheredBreath };
        for (Materials feed : feeds) {
            if (feed == null || feed.mGas == null) continue;
            GTValues.RA.stdBuilder()
                .fluidOutputs(feed.getGas(BRONZE_OUTPUT_PER_CYCLE))
                .duration(BRONZE_CYCLE_TICKS)
                .eut(-BRONZE_STEAM_RATE)
                .fake()
                .ignoreCollision()
                .addTo(GTSRRecipeMaps.airCompressorRecipes);
        }
    }

    public static String sourceKey(FluidStack stack) {
        if (stack == null) return null;
        Fluid fluid = stack.getFluid();
        if (fluid == null) return null;
        switch (fluid.getName()) {
            case "wastesigh":
                return "gtsr.air_compressor.source.rusted_steppe";
            case "thickgrease":
                return "gtsr.air_compressor.source.gearwork_forest";
            case "metalgrit":
                return "gtsr.air_compressor.source.brass_wastes";
            case "umbralmire":
                return "gtsr.air_compressor.source.fumarole_swamp";
            case "sanzu_residual_steam":
                return "gtsr.air_compressor.source.sanzu_river";
            case "withered_breath":
                return "gtsr.air_compressor.source.withered_riverbed";
            default:
                return null;
        }
    }
}
