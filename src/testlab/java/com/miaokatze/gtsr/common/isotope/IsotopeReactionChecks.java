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

import gregtech.api.enums.TextureSet;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipeConstants;
import gregtech.api.util.GTUtility;
import gtPlusPlus.core.item.base.dusts.BaseItemDust;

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
            if (row.id.startsWith("gtsr:late/") && !"stellar".equals(row.map)) verifyInputs(row, map, match);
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

    private static void verifyInputs(IsotopeRecipes.Entry row, RecipeMap<?> map, GTRecipe recipe) {
        ItemStack[] bill = java.util.Arrays.stream(recipe.mInputs)
            .map(ItemStack::copy)
            .toArray(ItemStack[]::new);
        for (ItemStack stack : bill) if (stack.stackSize == 0) stack.stackSize = 1;
        FluidStack[] liquids = java.util.Arrays.stream(recipe.mFluidInputs)
            .map(FluidStack::copy)
            .toArray(FluidStack[]::new);
        if (map == RecipeMaps.nanoForgeRecipes) verifyNanites(row, map, recipe, bill, liquids);
        if (map.findRecipeQuery()
            .items(bill)
            .fluids(liquids)
            .voltage(row.eut)
            .caching(false)
            .find() != recipe) throw new IllegalStateException("Shadowed recipe " + row.id);
        for (int i = 0; i < bill.length; i++) {
            ItemStack saved = bill[i];
            bill[i] = null;
            if (recipe.isRecipeInputEqual(false, liquids, bill))
                throw new IllegalStateException("Optional ingredient " + row.id + " slot " + i);
            bill[i] = saved;
        }
        for (FluidStack liquid : liquids) {
            liquid.amount--;
            if (recipe.isRecipeInputEqual(false, liquids, bill))
                throw new IllegalStateException("Underpaid fluid " + row.id);
            liquid.amount++;
        }
        if (!recipe.isRecipeInputEqual(true, liquids, bill))
            throw new IllegalStateException("Payment failed " + row.id);
        for (int i = 0; i < bill.length; i++) {
            int retained = recipe.mInputs[i].stackSize == 0 ? 1 : 0;
            if (bill[i].stackSize != retained) throw new IllegalStateException("Wrong consumption " + row.id);
        }
        for (FluidStack liquid : liquids) {
            if (liquid.amount != 0) throw new IllegalStateException("Unpaid fluid " + row.id);
        }
    }

    private static void verifyNanites(IsotopeRecipes.Entry row, RecipeMap<?> map, GTRecipe recipe, ItemStack[] bill,
        FluidStack[] liquids) {
        ItemStack seeds = bill[bill.length - 1];
        if (!(seeds.getItem() instanceof BaseItemDust dust) || dust.componentMaterial.radiationLevel != 1
            || dust.componentMaterial.getTextureSet() != TextureSet.SET_NUCLEAR)
            throw new IllegalStateException("Missing radioactive nanite substrate " + row.id);
        ItemStack[] plain = java.util.Arrays.copyOf(bill, bill.length - 1);
        GTRecipe original = map.findRecipeQuery()
            .items(plain)
            .fluids(liquids)
            .voltage(row.eut)
            .caching(false)
            .find();
        if (original == null || original == recipe
            || original.mDuration != recipe.mDuration
            || original.mEUt != recipe.mEUt
            || original.mSpecialValue != row.nano_forge_tier
            || original.mInputs.length != plain.length
            || original.mFluidInputs.length != liquids.length
            || !original.mOutputs[0].isItemEqual(recipe.mOutputs[0])
            || java.util.Arrays.stream(recipe.mOutputs)
                .mapToInt(s -> s.stackSize)
                .sum() != switch (original.mOutputs[0].stackSize) {
            case 1 -> 9;
            case 2 -> 14;
            case 4 -> 20;
            case 8 -> 32;
            case 64 -> 128;
            default -> throw new IllegalStateException("Unknown native nanite yield " + row.id);
            }) throw new IllegalStateException("Native charge " + row.id);
        for (int i = 0; i < plain.length; i++) {
            if (original.mInputs[i].stackSize != recipe.mInputs[i].stackSize
                || !GTUtility.areUnificationsEqual(original.mInputs[i], recipe.mInputs[i])
                    && !original.mInputs[i].isItemEqual(recipe.mInputs[i]))
                throw new IllegalStateException("Changed input " + row.id + " " + i);
        }
        for (int i = 0; i < liquids.length; i++) {
            if (!liquids[i].isFluidEqual(original.mFluidInputs[i])
                || liquids[i].amount != original.mFluidInputs[i].amount)
                throw new IllegalStateException("Changed fluid " + row.id + " " + i);
        }
        if (bill.length > 6 && !IsotopeRecipes.hasOverflowInputs(recipe))
            throw new IllegalStateException("Seed slot hidden " + row.id);
        for (int n : new int[] { 7, 8, 16 }) {
            seeds.stackSize = n;
            GTRecipe expected = n < 8 ? original : recipe;
            if (map.findRecipeQuery()
                .items(bill)
                .fluids(liquids)
                .cachedRecipe(n < 8 ? recipe : original)
                .voltage(row.eut)
                .caching(false)
                .find() != expected) throw new IllegalStateException("Buffered seed selection " + row.id + " " + n);
        }
        seeds.stackSize = 8;
    }

    private static boolean matches(GTRecipe recipe, IsotopeRecipes.Entry row) {
        if (recipe.mHidden != row.legacy || recipe.mInputs.length + recipe.mFluidInputs.length != row.inputs.length
            || recipe.mOutputs.length + recipe.mFluidOutputs.length != row.outputs.length) return false;
        if ("decay".equals(row.map)) {
            if ((row.inputs[0].fluid || row.half_life > 0)
                && recipe.getMetadataOrDefault(GTRecipeConstants.HALF_LIFE, 0d) != row.half_life) return false;
        } else if (recipe.mEUt != row.eut || recipe.mDuration != row.ticks) return false;
        if ("nanoForgeRecipes".equals(row.map)
            && recipe.getMetadataOrDefault(GTRecipeConstants.NANO_FORGE_TIER, -1) != row.nano_forge_tier) return false;
        if ("chemicalPlantRecipes".equals(row.map)
            && recipe.getMetadataOrDefault(GTRecipeConstants.CHEMPLANT_CASING_TIER, -1) != row.chemplant_casing_tier)
            return false;
        if (row.coil_heat > 0 && recipe.getMetadataOrDefault(GTRecipeConstants.COIL_HEAT, 0) != row.coil_heat)
            return false;
        if (row.fusion_threshold > 0
            && recipe.getMetadataOrDefault(GTRecipeConstants.FUSION_THRESHOLD, 0L) != row.fusion_threshold)
            return false;
        if (row.nke_range + row.pke_range != IsotopeRecipes.range(recipe)) return false;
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
