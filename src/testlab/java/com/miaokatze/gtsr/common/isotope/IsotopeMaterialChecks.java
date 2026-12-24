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
import com.miaokatze.gtsr.register.GTSRItemOrderCatalog;

import gregtech.api.enums.Materials;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTUtility;

public final class IsotopeMaterialChecks {

    private IsotopeMaterialChecks() {}

    public static void verify() {
        var data = IsotopeMaterials.read("materials", JsonObject.class);
        Set<Object> seen = new HashSet<>();
        var groups = GTSRItemOrderCatalog.materialGroups();
        Set<String> variants = new HashSet<>();
        groups.forEach((group, stacks) -> {
            GTSteamReborn.LOG.info("[GTSR] NEI group {} = {}", group, stacks.size());
            for (ItemStack stack : stacks) {
                if (stack.getItem() == null || !variants.add(
                    net.minecraft.item.Item.itemRegistry.getNameForObject(stack.getItem()) + ":"
                        + stack.getItemDamage()))
                    throw new IllegalStateException("Invalid or duplicate NEI entry in " + group);
            }
        });
        int visiblePowders = 0;
        for (var powder : data.getAsJsonArray("powders")) {
            if (!powder.getAsJsonObject()
                .has("legacy")) visiblePowders++;
        }
        if (groups.size() != 12 || groups.get("prosperity_dusts")
            .size() != 40
            || groups.get("prosperity_fluids")
                .size() != 49
            || groups.get("isotope_dusts")
                .size() != visiblePowders)
            throw new IllegalStateException("Incomplete NEI material groups");

        GTSRItemOrderCatalog.retiredDisplays(hidden -> {
            if (groups.values()
                .stream()
                .flatMap(java.util.Collection::stream)
                .anyMatch(hidden::isItemEqual))
                throw new IllegalStateException("Retired material in NEI group " + hidden);
        });
        for (var row : data.getAsJsonArray("fluids")) {
            var spec = row.getAsJsonObject();
            String key = spec.get("key")
                .getAsString();
            var fluid = IsotopeMaterials.fluid(key, 1000);
            var display = GTUtility.getFluidDisplayStack(fluid, true);
            var material = Materials.FLUID_MAP.get(fluid.getFluid());
            boolean molten = spec.has("molten") && spec.get("molten")
                .getAsBoolean();
            boolean legacy = spec.has("legacy") && spec.get("legacy")
                .getAsBoolean();
            if (material == null || molten != (material.mStandardMoltenFluid == fluid.getFluid())
                || spec.has("formula") && !material.getChemicalFormula()
                    .equals(
                        spec.get("formula")
                            .getAsString()))
                throw new IllegalStateException("Isotope fluid material " + key);
            String group = spec.has("texture") ? "isotope_fuels"
                : spec.get("gas")
                    .getAsBoolean() ? "isotope_gases" : molten ? "isotope_molten" : "isotope_liquids";
            if (groups.get(group)
                .stream()
                .anyMatch(display::isItemEqual) == legacy) throw new IllegalStateException("NEI fluid " + key);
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
                if (groups.get("powders".equals(family) ? "isotope_dusts" : "isotope_decays")
                    .stream()
                    .anyMatch(dust::isItemEqual) == spec.has("legacy"))
                    throw new IllegalStateException("NEI powder " + name);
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
            if (groups.get("isotope_metal_dusts")
                .stream()
                .noneMatch(powder::isItemEqual)
                || groups.get("isotope_parts")
                    .stream()
                    .noneMatch(plate::isItemEqual)
                || groups.get("isotope_ingots")
                    .stream()
                    .noneMatch(ingot::isItemEqual)
                || groups.get("isotope_molten")
                    .stream()
                    .noneMatch(
                        GTUtility.getFluidDisplayStack(IsotopeMaterials.fluid(key + ".molten", 1), false)::isItemEqual))
                throw new IllegalStateException("NEI metal " + key);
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
        GTSteamReborn.LOG.info(
            "[GTSR] isotope materials: {} GT display stacks, {} ore bindings, {} metal routes",
            data.getAsJsonArray("fluids")
                .size(),
            data.getAsJsonArray("powders")
                .size()
                + data.getAsJsonArray("decays")
                    .size(),
            data.getAsJsonArray("metals")
                .size());
    }
}
