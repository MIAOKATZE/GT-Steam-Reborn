// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.isotope;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.critical.CriticalEnergyMath;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.enums.GTValues;
import gregtech.api.objects.SubstituteFluidStack;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMapBackend;
import gregtech.api.recipe.RecipeMapBuilder;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipeBuilder;
import gregtech.api.util.GTRecipeConstants;

public final class IsotopeRecipes {

    private IsotopeRecipes() {}

    private static final List<GTRecipe> STELLAR = new ArrayList<>();
    public static final RecipeMap<RecipeMapBackend> ACTIVATION = RecipeMapBuilder
        .<RecipeMapBackend>of("gtsr.recipe.activation", props -> new RecipeMapBackend(props) {

            @Override
            public boolean containsInput(ItemStack item) {
                return isSource(item, true) || isSource(item, false) || super.containsInput(item);
            }
        })
        .maxIO(9, 9, 1, 1)
        .dontUseProgressBar()
        .addSpecialTexture(73, 22, 31, 21, goodgenerator.client.GUI.GGUITextures.PICTURE_NEUTRON_ACTIVATOR)
        .frontend(IsotopeFrontend::source)
        .build();

    public static boolean isSource(ItemStack item, boolean critical) {
        if (item == null || item.stackSize < 1) return false;
        var source = critical ? com.miaokatze.gtsr.common.api.enums.GTSRItemList.CriticalSteamEntangledSingularity
            : com.miaokatze.gtsr.common.api.enums.GTSRItemList.SteamEntangledSingularity;
        return source.hasBeenSet() && source.isStackEqual(item, false, true);
    }

    private static void activate(Entry r) {
        int low = r.nke_range % 10000, high = r.nke_range / 10000;
        if (low < 30 || high < low
            || high > 1200
            || r.eut != ActivationPower.baseEUt(high)
            || r.eut != ActivationPower.baseEUt(low)
            || r.inputs.length != 1
            || r.outputs.length != 1) throw new IllegalArgumentException(r.id);
        GTRecipeBuilder builder = r.builder();
        Port input = r.inputs[0];
        for (GTRecipe other : ACTIVATION.getAllRecipes()) {
            boolean same = input.fluid ? other.mFluidInputs.length == 1 && input.liquid()
                .isFluidEqual(other.mFluidInputs[0])
                : other.mInputs.length == 1 && input.item()
                    .isItemEqual(other.mInputs[0]);
            if (!same) continue;
            int previous = other.getMetadataOrDefault(GTRecipeConstants.NKE_RANGE, 0);
            if (previous == 0 || (low <= previous / 10000 && high >= previous % 10000))
                throw new IllegalStateException("Overlapping NKE: " + r.id);
            // Only a proven disjoint interval may share the exact same feed on this private map.
            builder.ignoreCollision();
        }
        if (builder.addTo(ACTIVATION)
            .size() != 1) throw new IllegalStateException(r.id);
    }

    public static List<GTRecipe> stellar() {
        return Collections.unmodifiableList(STELLAR);
    }

    static final class Port {

        String key;
        String[] alternatives;
        boolean fluid;
        int amount, meta;
        int chance = 10000;

        ItemStack item() {
            return IsotopeMaterials.item(key, meta, amount);
        }

        FluidStack liquid() {
            return IsotopeMaterials.fluid(key, amount);
        }

        Object input() {
            if (alternatives == null) return fluid ? liquid() : item();
            if (fluid) {
                FluidStack[] values = new FluidStack[alternatives.length + 1];
                values[0] = liquid();
                for (int i = 0; i < alternatives.length; i++)
                    values[i + 1] = IsotopeMaterials.fluid(alternatives[i], amount);
                return new SubstituteFluidStack(values);
            }
            ItemStack[] values = new ItemStack[alternatives.length + 1];
            values[0] = item();
            for (int i = 0; i < alternatives.length; i++)
                values[i + 1] = IsotopeMaterials.item(alternatives[i], 0, amount);
            return values;
        }
    }

    static final class Entry {

        String id, map;
        int ticks, eut, coil_heat, nke_range, multiplier;
        long fusion_threshold;
        Port[] inputs, outputs;

        GTRecipeBuilder builder() {
            GTRecipeBuilder b = GTValues.RA.stdBuilder()
                .duration(ticks)
                .eut(eut);
            for (boolean liquid : new boolean[] { false, true }) {
                Port[] in = Arrays.stream(inputs)
                    .filter(p -> p.fluid == liquid)
                    .toArray(Port[]::new);
                Port[] out = Arrays.stream(outputs)
                    .filter(p -> p.fluid == liquid)
                    .toArray(Port[]::new);
                if (Arrays.stream(in)
                    .anyMatch(p -> p.alternatives != null)) {
                    Object[] variants = Arrays.stream(in)
                        .map(Port::input)
                        .toArray();
                    if (liquid) b.fluidInputs(variants);
                    else b.itemInputs(variants);
                } else if (liquid) b.fluidInputs(
                    Arrays.stream(in)
                        .map(Port::liquid)
                        .toArray(FluidStack[]::new));
                else b.itemInputs(
                    Arrays.stream(in)
                        .map(Port::item)
                        .toArray(ItemStack[]::new));
                if (liquid) b.fluidOutputs(
                    Arrays.stream(out)
                        .map(Port::liquid)
                        .toArray(FluidStack[]::new));
                else b.itemOutputs(
                    Arrays.stream(out)
                        .map(Port::item)
                        .toArray(ItemStack[]::new));
                if (Arrays.stream(out)
                    .anyMatch(p -> p.chance != 10000)) {
                    int[] chances = Arrays.stream(out)
                        .mapToInt(p -> p.chance)
                        .toArray();
                    if (liquid) b.fluidOutputChances(chances);
                    else b.outputChances(chances);
                }
            }
            if (coil_heat > 0) b.metadata(GTRecipeConstants.COIL_HEAT, coil_heat);
            if (fusion_threshold > 0) b.metadata(GTRecipeConstants.FUSION_THRESHOLD, fusion_threshold);
            if (nke_range > 0) b.metadata(GTRecipeConstants.NKE_RANGE, nke_range);
            return b;
        }
    }

    public static void register() {
        int nativeCount = 0;
        for (Entry r : IsotopeMaterials.read("recipes", Entry[].class)) {
            try {
                switch (r.map) {
                    case "stellar":
                        if (r.ticks != CriticalEnergyMath.CYCLE_TICKS || r.eut != 0
                            || r.inputs.length != 1
                            || r.outputs.length != 1
                            || r.inputs[0].amount != 1
                            || r.outputs[0].amount != 1) throw new IllegalStateException("Invalid solar cycle");
                        STELLAR.add(
                            r.builder()
                                .build()
                                .orElseThrow(() -> new IllegalStateException(r.id)));
                        break;
                    case "activation":
                        activate(r);
                        break;
                    case "reactor":
                        ReactorRecipes.register(r);
                        break;
                    default:
                        int registered = r.builder()
                            .addTo(nativeMap(r.map))
                            .size();
                        if (registered != 1)
                            throw new IllegalStateException("Registered " + registered + " on " + r.map);
                        nativeCount++;
                }
            } catch (RuntimeException e) {
                throw new IllegalStateException("Failed to register " + r.id, e);
            }
        }
        ReactorRecipes.finish();
        GTSteamReborn.LOG.info(
            "[GTSR] isotope processes: native={}, stellar={}, activation={}, reactor={}, casing recipes=3",
            nativeCount,
            STELLAR.size(),
            ACTIVATION.getAllRecipes()
                .size(),
            ReactorRecipes.CYCLES.size());
    }

    private static RecipeMap<?> nativeMap(String key) {
        switch (key) {
            case "sifterRecipes":
                return RecipeMaps.sifterRecipes;
            case "autoclaveRecipes":
                return RecipeMaps.autoclaveRecipes;
            case "fluidHeaterRecipes":
                return RecipeMaps.fluidHeaterRecipes;
            case "mixerNonCellRecipes":
                return RecipeMaps.mixerNonCellRecipes;
            case "electrolyzerRecipes":
                return RecipeMaps.electrolyzerRecipes;
            case "chemicalReactorRecipes":
                return RecipeMaps.chemicalReactorRecipes;
            case "mixerRecipes":
                return RecipeMaps.mixerRecipes;
            case "multiblockChemicalReactorRecipes":
                return RecipeMaps.multiblockChemicalReactorRecipes;
            case "centrifugeRecipes":
                return RecipeMaps.centrifugeRecipes;
            case "distillationTowerRecipes":
                return RecipeMaps.distillationTowerRecipes;
            case "chemicalBathRecipes":
                return RecipeMaps.chemicalBathRecipes;
            case "chemicalDehydratorRecipes":
                return RecipeMaps.chemicalDehydratorRecipes;
            case "chemicalDehydratorNonCellRecipes":
                return RecipeMaps.chemicalDehydratorNonCellRecipes;
            case "centrifugeNonCellRecipes":
                return RecipeMaps.centrifugeNonCellRecipes;
            case "vacuumFreezerRecipes":
                return RecipeMaps.vacuumFreezerRecipes;
            case "fusionRecipes":
                return RecipeMaps.fusionRecipes;
            case "fluidExtractionRecipes":
                return RecipeMaps.fluidExtractionRecipes;
            case "blastFurnaceRecipes":
                return RecipeMaps.blastFurnaceRecipes;
            case "alloyBlastSmelterRecipes":
                return RecipeMaps.alloyBlastSmelterRecipes;
            case "assemblerRecipes":
                return RecipeMaps.assemblerRecipes;
            default:
                throw new IllegalArgumentException(key);
        }
    }
}
