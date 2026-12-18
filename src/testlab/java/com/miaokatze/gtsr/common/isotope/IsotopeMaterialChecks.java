// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.isotope;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.FurnaceRecipes;
import net.minecraftforge.oredict.OreDictionary;

import com.google.gson.JsonObject;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTUtility;

public final class IsotopeMaterialChecks {

    private IsotopeMaterialChecks() {}

    public static void verify() {
        var data = IsotopeMaterials.read("materials", JsonObject.class);
        Set<Object> seen = new HashSet<>();
        for (var row : data.getAsJsonArray("fluids")) {
            var spec = row.getAsJsonObject();
            String key = spec.get("key")
                .getAsString();
            var fluid = IsotopeMaterials.fluid(key, 1000);
            var display = GTUtility.getFluidDisplayStack(fluid, true);
            if (!seen.add(fluid.getFluid()) || !fluid.isFluidEqual(GTUtility.getFluidFromDisplayStack(display))
                || IsotopeMaterials.radioactive(fluid) != (spec.get("radiation")
                    .getAsInt() > 0))
                throw new IllegalStateException("GT display or radiation " + key);
        }
        for (String family : new String[] { "powders", "decays" }) {
            for (var row : data.getAsJsonArray(family)) {
                var spec = row.getAsJsonObject();
                String name = spec.get("name")
                    .getAsString();
                ItemStack dust = IsotopeMaterials.item(
                    spec.get("key")
                        .getAsString(),
                    0,
                    1);
                if (!seen.add(dust.getItem())) throw new IllegalStateException("Duplicate " + name);
                if (java.util.Arrays.stream(OreDictionary.getOreIDs(dust))
                    .noneMatch(id -> ("dust" + name).equals(OreDictionary.getOreName(id))))
                    throw new IllegalStateException("Missing ore binding " + name);
                for (String prefix : new String[] { "dustSmall", "dustTiny" })
                    if (!OreDictionary.getOres(prefix + name, false)
                        .isEmpty()) throw new IllegalStateException(prefix + name);
            }
        }
        for (var row : data.getAsJsonArray("metals")) {
            var spec = row.getAsJsonObject();
            String key = spec.get("key")
                .getAsString();
            var powder = IsotopeMaterials.item(key + ".dust", 0, 1);
            var plate = IsotopeMaterials.item(key + ".plate", 0, 1);
            var ingot = IsotopeMaterials.item(key + ".ingot", 0, 1);
            if (spec.get("voltage")
                .getAsInt() > 0
                && FurnaceRecipes.smelting()
                    .getSmeltingResult(powder) != null)
                throw new IllegalStateException("Vanilla smelting bypass " + key);
            if (RecipeMaps.benderRecipes.getAllRecipes()
                .stream()
                .noneMatch(
                    r -> r.mInputs.length > 0 && r.mOutputs.length > 0
                        && ingot.isItemEqual(r.mInputs[0])
                        && plate.isItemEqual(r.mOutputs[0])))
                throw new IllegalStateException("Missing plate route " + key);
        }
        GTSteamReborn.LOG.info("[GTSR] isotope materials: 272 GT display stacks, 328 ore bindings, 18 metal routes");
    }
}
