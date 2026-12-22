// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.isotope;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.api.recipe.CriticalRecipeMaps;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipeConstants;
import gregtech.api.util.GTUtility;

/**
 * Check the actual GT registrations after all mods have loaded, including zero-size selectors and secondary outputs.
 */
final class IsotopeReactionChecks {

    private IsotopeReactionChecks() {}

    static void verify() {
        Map<RecipeMap<?>, Collection<GTRecipe>> maps = new IdentityHashMap<>();
        Set<GTRecipe> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        int notes = 0;
        var missing = new java.util.ArrayList<String>();
        for (IsotopeRecipes.Entry row : IsotopeMaterials.read("recipes", IsotopeRecipes.Entry[].class)) {
            RecipeMap<?> map = switch (row.map) {
                case "activation" -> IsotopeRecipes.ACTIVATION;
                case "proton" -> IsotopeRecipes.PROTON;
                case "decay" -> row.inputs[0].fluid ? IsotopeRecipes.FLUID_DECAY : RecipeMaps.isotopeDecay;
                case "reactor" -> ReactorRecipes.MAP;
                case "stellar" -> CriticalRecipeMaps.stellarIrradiation;
                default -> IsotopeRecipes.nativeMap(row.map);
            };
            var candidates = maps.computeIfAbsent(map, key -> key.getAllRecipes());
            GTRecipe match = candidates.stream()
                .filter(recipe -> matches(recipe, row))
                .findFirst()
                .orElse(null);
            if (match == null) {
                missing.add(row.id);
                GTSteamReborn.LOG.error(
                    "[GTSR] No exact match for {} on {}. Same power and time: {}",
                    row.id,
                    row.map,
                    candidates.stream()
                        .filter(r -> r.mEUt == row.eut && r.mDuration == row.ticks)
                        .limit(8)
                        .map(
                            r -> java.util.Arrays.toString(r.mInputs) + " -> "
                                + java.util.Arrays.toString(r.mOutputs)
                                + " hidden="
                                + r.mHidden)
                        .collect(java.util.stream.Collectors.joining("; ")));
                continue;
            }
            if (!seen.add(match)) throw new IllegalStateException("Reused GT registration " + row.id);
            if ("stellar".equals(row.map) && !IsotopeRecipes.stellar()
                .contains(match)) throw new IllegalStateException("Unbound irradiation recipe " + row.id);
            if (match.mInputs.length > 9 && !IsotopeRecipes.hasOverflowInputs(match))
                throw new IllegalStateException("Unreachable NEI inputs " + row.id);
            if (row.reaction != null) {
                var note = IsotopeRecipes.REACTIONS.get(match);
                if (note == null || !Objects.equals(note.type, row.reaction.type)
                    || !note.formula.equals(row.reaction.formula))
                    throw new IllegalStateException("Lost NEI reaction " + row.id);
                notes++;
            }
        }
        if (!missing.isEmpty()) throw new IllegalStateException("Missing or altered GT registrations " + missing);
        if (notes != IsotopeRecipes.reactionCount()) throw new IllegalStateException("Stale reaction labels");
        GTSteamReborn.LOG.info("[GTSR] Checked {} isotope registrations, {} NEI reactions", seen.size(), notes);
    }

    private static boolean matches(GTRecipe recipe, IsotopeRecipes.Entry row) {
        if (recipe.mHidden != row.legacy || recipe.mInputs.length + recipe.mFluidInputs.length != row.inputs.length
            || recipe.mOutputs.length + recipe.mFluidOutputs.length != row.outputs.length) return false;
        if ("decay".equals(row.map)) {
            if ((row.inputs[0].fluid || row.half_life > 0)
                && recipe.getMetadataOrDefault(GTRecipeConstants.HALF_LIFE, 0d) != row.half_life) return false;
        } else if (recipe.mEUt != row.eut || recipe.mDuration != row.ticks) return false;
        if (row.coil_heat > 0 && recipe.getMetadataOrDefault(GTRecipeConstants.COIL_HEAT, 0) != row.coil_heat)
            return false;
        if (row.fusion_threshold > 0
            && recipe.getMetadataOrDefault(GTRecipeConstants.FUSION_THRESHOLD, 0L) != row.fusion_threshold)
            return false;
        if (row.nke_range + row.pke_range != IsotopeRecipes.range(recipe)) return false;
        if ("stellar".equals(row.map)) {
            int mode = recipe.getMetadataOrDefault(IsotopeRecipes.STELLAR_MODE, -1);
            int expected = "高通量辐照".equals(row.mode) ? 0
                : java.util.Arrays.asList("风核轰入", "γ裂解", "临界直构")
                    .indexOf(row.mode);
            if (mode != expected) return false;
        }
        return ports(recipe, row.inputs, false) && ports(recipe, row.outputs, true);
    }

    private static boolean ports(GTRecipe recipe, IsotopeRecipes.Port[] ports, boolean output) {
        int item = 0, fluid = 0;
        ItemStack[] items = output ? recipe.mOutputs : recipe.mInputs;
        FluidStack[] fluids = output ? recipe.mFluidOutputs : recipe.mFluidInputs;
        for (var port : ports) {
            if (port.fluid) {
                if (fluid >= fluids.length || fluids[fluid] == null
                    || fluids[fluid].amount != port.amount
                    || !fluids[fluid].isFluidEqual(port.liquid())
                    || output && recipe.getFluidOutputChance(fluid) != port.chance) return false;
                fluid++;
            } else {
                if (item >= items.length || items[item] == null
                    || items[item].stackSize != port.amount
                    || output && recipe.getOutputChance(item) != port.chance) return false;
                ItemStack expected = port.item();
                if (!expected.isItemEqual(items[item]) && !GTUtility.areUnificationsEqual(expected, items[item]))
                    return false;
                item++;
            }
        }
        return true;
    }
}
