// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.loader.recipes;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;

import java.util.Collection;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.dimension.prosperity.air.GTSRProsperityAirMaterials;
import com.miaokatze.gtsr.common.isotope.IsotopeMaterials;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;

/** Portable weapons and full ammunition packs; missing required ingredients fail explicitly. */
public final class PortableWeaponRecipes {

    // One selector for the portable family; configuration 3 also matches GT's empty schematic.
    private static final int PORTABLE_CONFIGURATION = 24;
    // Stockpiled powders only. Short-lived dusts and mixed targets stay in their production chains.
    private static final String[] COMMON = { "ca44", "cu63", "cu65", "fe56", "zn64", "ag107", "ag109", "zn68", "ga69",
        "ge74", "si28", "ti48" };
    private static final String[] RARE = { "sc45", "cd114", "mo100", "w182", "sm150", "dy158", "ta181", "re185" };
    private static final String[] CRITICAL = { "ag110m_crit", "cd115m_crit", "in115m_crit", "ho166m_crit",
        "ta180m_crit", "ir192m2_crit", "hf178m2_crit", "lu177m_crit", "tc99m_crit", "am242m_crit" };
    private static final int EXPECTED_RECIPES = 11 + COMMON.length + RARE.length + CRITICAL.length;
    private static int registeredRecipeCount;

    private PortableWeaponRecipes() {}

    public static void register() {
        if (registeredRecipeCount != 0) throw failure("Duplicate registration attempt");
        add(
            "LM12",
            GTSRItemList.PortableLM12,
            TierEU.RECIPE_LV,
            600,
            null,
            ore(OrePrefixes.plate, Materials.Steel, 6),
            ore(OrePrefixes.stickLong, Materials.Steel, 6),
            ItemList.Electric_Motor_LV.get(2),
            ItemList.Electric_Piston_LV.get(1),
            ore(OrePrefixes.circuit, Materials.LV, 2));
        add(
            "T20",
            GTSRItemList.PortableT20,
            TierEU.RECIPE_MV,
            800,
            null,
            ore(OrePrefixes.plate, Materials.Aluminium, 8),
            ore(OrePrefixes.stickLong, Materials.Steel, 4),
            ItemList.Electric_Motor_MV.get(2),
            ItemList.Electric_Piston_MV.get(1),
            ore(OrePrefixes.circuit, Materials.MV, 2));
        add(
            "QLZ04",
            GTSRItemList.PortableQLZ04,
            TierEU.RECIPE_HV,
            1000,
            null,
            ore(OrePrefixes.plate, Materials.StainlessSteel, 8),
            ore(OrePrefixes.stickLong, Materials.StainlessSteel, 2),
            ItemList.Electric_Motor_HV.get(2),
            ItemList.Electric_Piston_HV.get(1),
            ore(OrePrefixes.circuit, Materials.HV, 2));
        add(
            "107",
            GTSRItemList.PortableSingularity,
            TierEU.RECIPE_EV,
            1200,
            null,
            ore(OrePrefixes.plate, Materials.Titanium, 8),
            ore(OrePrefixes.stickLong, Materials.Titanium, 2),
            ItemList.Field_Generator_EV.get(1),
            ore(OrePrefixes.circuit, Materials.EV, 2),
            GTSRItemList.SteamEntangledSingularity.get(1));

        ammo("7.62mm/500", GTSRItemList.Ammo762Pack, Materials.Steel, Materials.LV, 16, TierEU.RECIPE_LV, 200);
        ammo("20mm/160", GTSRItemList.Ammo20Pack, Materials.Aluminium, Materials.MV, 24, TierEU.RECIPE_MV, 300);
        ammo("35mm/60", GTSRItemList.Ammo35Pack, Materials.StainlessSteel, Materials.HV, 32, TierEU.RECIPE_HV, 400);

        // Native TConstruct materials metadata 6 is the moss ball, not an ore-dictionary substitute.
        ItemStack moss = GTModHandler.getModItem("TConstruct", "materials", 1, 6);
        require(moss, "TConstruct:materials:6 moss ball");
        if (GTSRProsperityAirMaterials.AbyssalObsession == null)
            throw failure("Missing required AbyssalObsession material");
        FluidStack abyss = GTSRProsperityAirMaterials.AbyssalObsession.getFluid(1000);
        if (abyss == null || abyss.getFluid() == null) throw failure("Missing required AbyssalObsession fluid");
        mimic("Mimic7.62mm", GTSRItemList.Ammo762Pack, GTSRItemList.MimicAmmo762Pack, moss, abyss);
        mimic("Mimic20mm", GTSRItemList.Ammo20Pack, GTSRItemList.MimicAmmo20Pack, moss, abyss);
        mimic("Mimic35mm", GTSRItemList.Ammo35Pack, GTSRItemList.MimicAmmo35Pack, moss, abyss);
        add(
            "1225",
            GTSRItemList.PortableContainment,
            TierEU.RECIPE_LuV,
            1600,
            null,
            ore(OrePrefixes.plate, Materials.HSSS, 8),
            ItemList.Field_Generator_LuV.get(2),
            ItemList.Emitter_LuV.get(2),
            ore(OrePrefixes.circuit, Materials.LuV, 4),
            GTSRItemList.CriticalSteamEntangledSingularity.get(4));

        containmentAmmo(COMMON, 4, 1);
        containmentAmmo(RARE, 1, 2);
        containmentAmmo(CRITICAL, 1, 4);
        GTSteamReborn.LOG.info("[GTSR-PortableRecipes] Registered " + registeredRecipeCount + " assembler recipes");
    }

    private static void containmentAmmo(String[] nuclides, int powder, int magazines) {
        for (String nuclide : nuclides) {
            String key = "nuclide_" + nuclide;
            add(
                "1225/" + key,
                GTSRItemList.ContainmentAmmo.get(magazines),
                TierEU.RECIPE_IV,
                200,
                null,
                GTSRItemList.CriticalSteamEntangledSingularity.get(1),
                IsotopeMaterials.item(key, 0, powder));
        }
    }

    private static void ammo(String id, GTSRItemList output, Materials casing, Materials circuit, int charge, long eut,
        int duration) {
        add(
            id,
            output,
            eut,
            duration,
            null,
            ore(OrePrefixes.plate, casing, 2),
            ore(OrePrefixes.dust, Materials.Lead, charge),
            ore(OrePrefixes.dust, Materials.Gunpowder, charge),
            ore(OrePrefixes.foil, Materials.Copper, charge),
            ore(OrePrefixes.circuit, circuit, 1));
    }

    private static void mimic(String id, GTSRItemList ordinary, GTSRItemList output, ItemStack moss, FluidStack abyss) {
        add(
            id,
            output,
            TierEU.RECIPE_LuV,
            1200,
            abyss.copy(),
            full(ordinary),
            moss.copy(),
            ore(OrePrefixes.plate, Materials.HSSS, 2),
            ItemList.Sensor_LuV.get(1),
            ore(OrePrefixes.circuit, Materials.LuV, 1));
    }

    private static ItemStack ore(OrePrefixes prefix, Materials material, int amount) {
        ItemStack result = GTOreDictUnificator.get(prefix, material, amount);
        require(result, prefix.name() + material.mName);
        return result;
    }

    private static ItemStack full(GTSRItemList item) {
        ItemStack stack = item.get(1);
        require(stack, item.name());
        stack.setItemDamage(0);
        return stack;
    }

    private static void add(String id, GTSRItemList output, long eut, int duration, FluidStack fluid,
        ItemStack... inputs) {
        add(id, full(output), eut, duration, fluid, inputs);
    }

    private static void add(String id, ItemStack result, long eut, int duration, FluidStack fluid,
        ItemStack... inputs) {
        if (inputs.length > 5) throw failure(id + " exceeds five ingredients plus the assembler selector");
        for (int i = 0; i < inputs.length; i++) require(inputs[i], id + " input " + i);
        require(result, id + " output");
        Collection<GTRecipe> added = GTValues.RA.stdBuilder()
            .itemInputs(inputs)
            .circuit(PORTABLE_CONFIGURATION)
            .itemOutputs(result)
            .fluidInputs(fluid == null ? new FluidStack[0] : new FluidStack[] { fluid })
            .duration(duration)
            .eut(eut)
            .addTo(assemblerRecipes);
        if (added.isEmpty()) throw failure(id + " was rejected by assembler recipe map");
        registeredRecipeCount++;
    }

    /** Checks successful registration receipts without inspecting the live recipe map. */
    public static void auditRegisteredRecipes() {
        if (registeredRecipeCount != EXPECTED_RECIPES)
            throw failure("Expected " + EXPECTED_RECIPES + " registrations, found " + registeredRecipeCount);
    }

    private static void require(ItemStack item, String name) {
        // GTUtility.getIntegratedCircuit deliberately returns a zero-size, non-consumed selector.
        if (item == null || item.getItem() == null
            || item.stackSize < 0
            || (item.stackSize == 0 && item.getItem() != ItemList.Circuit_Integrated.getItem()))
            throw failure("Missing required item " + name);
    }

    private static IllegalStateException failure(String message) {
        GTSteamReborn.LOG.error("[GTSR-PortableRecipes] " + message);
        return new IllegalStateException("[GTSR-PortableRecipes] " + message);
    }
}
