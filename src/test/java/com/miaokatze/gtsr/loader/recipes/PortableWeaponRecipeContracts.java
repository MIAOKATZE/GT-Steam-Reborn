// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.loader.recipes;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;
import static com.miaokatze.gtsr.ContractSupport.get;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.dimension.prosperity.air.GTSRProsperityAirMaterials;
import com.miaokatze.gtsr.common.isotope.IsotopeMaterials;

import cpw.mods.fml.common.registry.GameData;
import cpw.mods.fml.relauncher.Side;
import gregtech.GTMod;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.recipe.FindRecipeQuery;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipeBuilder;

/**
 * Production registration and native GT .279 lookup with isolated item identities and three source-equivalent
 * schematic recipes. No FML mod lifecycle, game, complete modpack recipe graph or third-party transformer runs.
 */
public final class PortableWeaponRecipeContracts {

    private static int nextItem = 29000;

    private PortableWeaponRecipeContracts() {}

    public static void main(String[] args) throws Exception {
        // Reuse the established registry/side bootstrap; this creates no client, server or world.
        if (!com.miaokatze.gtsr.ContractSupport.enterNativeBootstrap(PortableWeaponRecipeContracts.class, args)) return;
        bootstrapGt();
        prepareIngredients();

        GTSRItemList[] outputs = { GTSRItemList.PortableLM12, GTSRItemList.PortableT20, GTSRItemList.PortableQLZ04,
            GTSRItemList.PortableSingularity, GTSRItemList.Ammo762Pack, GTSRItemList.Ammo20Pack,
            GTSRItemList.Ammo35Pack, GTSRItemList.MimicAmmo762Pack, GTSRItemList.MimicAmmo20Pack,
            GTSRItemList.MimicAmmo35Pack, GTSRItemList.PortableContainment };
        for (GTSRItemList output : outputs) output.set(item("gtsr_contract:" + output.name()));
        GTSRItemList.SteamEntangledSingularity.set(item("gtsr_contract:singularity"));
        GTSRItemList.CriticalSteamEntangledSingularity.set(item("gtsr_contract:critical"));
        GTSRItemList.ContainmentAmmo.set(item("gtsr_contract:magazine"));
        preparePowders();

        check(
            RecipeMaps.assemblerRecipes.getAllRecipes()
                .isEmpty(),
            "fixture starts with an empty assembler map");
        // GT .277 AssemblerRecipes.java:974-1002. These are fixtures, not an invocation of the upstream loader.
        GTRecipe[] schematics = { schematic(Materials.Steel, Materials.LV, 4, 4, 600, 15),
            schematic(Materials.Aluminium, Materials.MV, 3, 2, 300, 30),
            schematic(Materials.StainlessSteel, Materials.HV, 2, 1, 150, 48) };
        PortableWeaponRecipes.register();
        PortableWeaponRecipes.auditRegisteredRecipes();
        check(
            RecipeMaps.assemblerRecipes.getAllRecipes()
                .size() == 44,
            "eleven single recipes, thirty interchangeable magazines and three schematics");

        List<GTRecipe> portable = new ArrayList<>();
        int[] ticks = { 600, 800, 1000, 1200, 200, 300, 400, 1200, 1200, 1200, 1600 };
        int[] eut = { 30, 120, 480, 1920, 30, 120, 480, 30720, 30720, 30720, 30720 };
        for (int i = 0; i < outputs.length; i++) {
            final GTSRItemList expected = outputs[i];
            List<GTRecipe> found = new ArrayList<>();
            for (GTRecipe recipe : RecipeMaps.assemblerRecipes.getAllRecipes()) {
                if (recipe.mOutputs.length == 1 && expected.isStackEqual(recipe.mOutputs[0])) found.add(recipe);
            }
            check(found.size() == 1, "one production recipe for " + expected);
            GTRecipe recipe = found.get(0);
            check(
                recipe.mDuration == ticks[i] && recipe.mEUt == eut[i],
                "unchanged duration and voltage for " + expected);
            check(recipe.mInputs.length == 6, "five consumable inputs and one selector for " + expected);
            int selectors = 0;
            for (ItemStack input : recipe.mInputs) {
                if (input.getItem() == ItemList.Circuit_Integrated.getItem()) {
                    selectors++;
                    check(
                        input.getItemDamage() == 24 && input.stackSize == 0,
                        "shared non-consumed selector 24 for " + expected);
                }
            }
            check(selectors == 1, "exactly one selector for " + expected);
            portable.add(recipe);
        }
        checkMagazines(portable);

        GTRecipe qlz = portable.get(2);
        ItemStack[] oldQlz = inputs(qlz, 3);
        check(
            schematics[2].isRecipeInputEqual(false, new FluidStack[0], oldQlz),
            "positive control: old QLZ inputs satisfy the native schematic matching rule");
        check(
            query(oldQlz, new FluidStack[0], schematics[2]).find() == schematics[2],
            "positive control: cached schematic captures old selector 3 QLZ inputs");

        for (GTRecipe recipe : portable) {
            RecipeMaps.assemblerRecipes.getBackend()
                .reInit();
            unique(recipe, null, "cold lookup");
            // Every previously selected family member must be rejected or select this exact recipe again.
            for (GTRecipe cached : portable) unique(recipe, cached, "cross-family machine cache");
            for (GTRecipe schematic : schematics) unique(recipe, schematic, "cached schematic");
            unique(recipe, null, "warm shared cache");
            ItemStack[] wrongSelector = inputs(recipe, 3);
            List<GTRecipe> wrongMatches = query(wrongSelector, copyFluids(recipe), recipe).findAll()
                .collect(java.util.stream.Collectors.toList());
            check(!wrongMatches.contains(recipe), "old selector cannot select a portable recipe");
        }
        for (GTRecipe schematic : schematics) {
            RecipeMaps.assemblerRecipes.getBackend()
                .reInit();
            unique(schematic, null, "original schematic selector 3");
            for (GTRecipe cached : portable) unique(schematic, cached, "schematic after portable machine cache");
        }

        // The production receipt audit must continue to accept an intentional downstream recipe edit.
        int originalDuration = qlz.mDuration;
        qlz.mDuration = originalDuration + 17;
        PortableWeaponRecipes.auditRegisteredRecipes();
        check(qlz.mDuration == originalDuration + 17, "receipt audit neither rejects nor restores downstream edits");
        qlz.mDuration = originalDuration;
        System.out.println(
            "PASS portable recipe lookup: checks=" + checks()
                + " production="
                + portable.size()
                + " schematic_fixtures=3 selector=24 game_started=false full_modpack_graph=false");
    }

    @SuppressWarnings("unchecked")
    private static void preparePowders() throws Exception {
        // Simulate GT++ item identities from the live catalog, excluding retired and ticking dusts.
        Map<String, Item> powders = (Map<String, Item>) get(IsotopeMaterials.class, "POWDERS");
        for (Object spec : (Object[]) get(get(IsotopeMaterials.class, "DATA"), "powders")) {
            String key = (String) get(spec, "key");
            if (key.startsWith("nuclide_") && !(boolean) get(spec, "legacy"))
                powders.put(key, item("gtsr_contract:" + key));
        }
    }

    private static void checkMagazines(List<GTRecipe> portable) {
        Set<Item> powders = new HashSet<>();
        int[] batches = new int[5];
        for (GTRecipe recipe : RecipeMaps.assemblerRecipes.getAllRecipes()) {
            if (!GTSRItemList.ContainmentAmmo.isStackEqual(recipe.mOutputs[0])) continue;
            check(recipe.mDuration == 200 && recipe.mEUt == 7680, "IV magazine assembly takes ten seconds");
            ItemStack[] items = inputs(recipe, -1);
            check(items.length == 3 && recipe.mFluidInputs.length == 0, "two ingredients and a selector");
            check(
                GTSRItemList.CriticalSteamEntangledSingularity.isStackEqual(items[0]) && items[0].stackSize == 1,
                "one critical singularity per batch");
            int count = recipe.mOutputs[0].stackSize;
            check(count == 1 || count == 2 || count == 4, "valid magazine batch");
            batches[count]++;
            Item powder = items[1].getItem();
            check(powders.add(powder), "one magazine recipe per nuclide");
            check(items[1].stackSize == (count == 1 ? 4 : 1), "powder cost per batch");
            check(
                powder.delegate.name()
                    .endsWith("_crit") == (count == 4),
                "sealed powders yield four");
            check(
                items[2].getItem() == ItemList.Circuit_Integrated.getItem() && items[2].getItemDamage() == 24,
                "portable selector");
            check(recipe.isRecipeInputEqual(true, new FluidStack[0], items), "batch can be consumed");
            check(
                items[0].stackSize == 0 && items[1].stackSize == 0 && items[2].stackSize == 1,
                "consume the singularity and powder but retain the selector");
            portable.add(recipe);
        }
        check(batches[1] == 12 && batches[2] == 8 && batches[4] == 10, "magazine batch distribution");
    }

    private static void unique(GTRecipe expected, GTRecipe cached, String scenario) {
        ItemStack[] items = inputs(expected, -1);
        FluidStack[] fluids = copyFluids(expected);
        List<GTRecipe> found = query(items, fluids, cached).findAll()
            .collect(java.util.stream.Collectors.toList());
        check(found.size() == 1 && found.get(0) == expected, scenario + ": exactly the intended native match");
        check(
            query(items, fluids, cached).voltage(expected.mEUt)
                .find() == expected,
            scenario + ": intended voltage");
        check(
            query(items, fluids, cached).caching(true)
                .find() == expected,
            scenario + ": first selected output");
    }

    private static FindRecipeQuery query(ItemStack[] items, FluidStack[] fluids, GTRecipe cached) {
        return RecipeMaps.assemblerRecipes.findRecipeQuery()
            .items(items)
            .fluids(fluids)
            .voltage(Integer.MAX_VALUE)
            .cachedRecipe(cached);
    }

    private static ItemStack[] inputs(GTRecipe recipe, int configuration) {
        ItemStack[] items = new ItemStack[recipe.mInputs.length];
        for (int i = 0; i < items.length; i++) {
            items[i] = recipe.mInputs[i].copy();
            if (items[i].getItem() == ItemList.Circuit_Integrated.getItem()) {
                items[i].stackSize = 1; // An actual machine contains one physical, non-consumed circuit.
                if (configuration >= 0) items[i].setItemDamage(configuration);
            }
        }
        return items;
    }

    private static FluidStack[] copyFluids(GTRecipe recipe) {
        FluidStack[] fluids = new FluidStack[recipe.mFluidInputs.length];
        for (int i = 0; i < fluids.length; i++) fluids[i] = recipe.mFluidInputs[i].copy();
        return fluids;
    }

    private static GTRecipe schematic(Materials plate, Materials circuit, int plates, int circuits, int ticks,
        int eut) {
        GTRecipe recipe = GTRecipeBuilder.builder()
            .itemInputs(
                GTOreDictUnificator.get(OrePrefixes.plate, plate, plates),
                GTOreDictUnificator.get(OrePrefixes.circuit, circuit, circuits))
            .circuit(3)
            .itemOutputs(ItemList.Schematic.get(1))
            .duration(ticks)
            .eut(eut)
            .build()
            .get();
        return RecipeMaps.assemblerRecipes.getBackend()
            .compileRecipe(recipe);
    }

    private static void prepareIngredients() throws Exception {
        for (Materials material : Arrays
            .asList(Materials.Steel, Materials.Aluminium, Materials.StainlessSteel, Materials.Titanium, Materials.HSSS))
            ore(OrePrefixes.plate, material);
        for (Materials material : Arrays.asList(Materials.Steel, Materials.StainlessSteel, Materials.Titanium))
            ore(OrePrefixes.stickLong, material);
        for (Materials material : Arrays.asList(Materials.LV, Materials.MV, Materials.HV, Materials.EV, Materials.LuV))
            ore(OrePrefixes.circuit, material);
        ore(OrePrefixes.dust, Materials.Lead);
        ore(OrePrefixes.dust, Materials.Gunpowder);
        ore(OrePrefixes.foil, Materials.Copper);
        for (ItemList item : Arrays.asList(
            ItemList.Circuit_Integrated,
            ItemList.Schematic,
            ItemList.Paper_Printed_Pages,
            ItemList.Electric_Motor_LV,
            ItemList.Electric_Motor_MV,
            ItemList.Electric_Motor_HV,
            ItemList.Electric_Piston_LV,
            ItemList.Electric_Piston_MV,
            ItemList.Electric_Piston_HV,
            ItemList.Field_Generator_EV,
            ItemList.Field_Generator_LuV,
            ItemList.Emitter_LuV,
            ItemList.Sensor_LuV)) item.set(item("gtsr_contract:" + item.name()));
        item("TConstruct:materials"); // Only the moss item's identity/meta is supplied; no TConstruct lifecycle runs.
        Fluid abyss = new Fluid("gtsr_portable_contract_abyss");
        check(FluidRegistry.registerFluid(abyss), "isolated abyss fluid registration");
        GTSRProsperityAirMaterials.AbyssalObsession = Materials.Water;
        Materials.Water.mFluid = abyss;
    }

    private static void ore(OrePrefixes prefix, Materials material) throws Exception {
        GTOreDictUnificator
            .set(prefix, material, new ItemStack(item("gtsr_contract:" + prefix.name() + material.mName)));
    }

    private static Item item(String name) throws Exception {
        Item item = new Item().setHasSubtypes(true);
        Field controllerField = com.miaokatze.gtsr.ContractSupport
            .field(cpw.mods.fml.common.Loader.class, "modController");
        Object controller = controllerField.get(cpw.mods.fml.common.Loader.instance());
        Field active = com.miaokatze.gtsr.ContractSupport
            .field(cpw.mods.fml.common.LoadController.class, "activeContainer");
        Object previous = active.get(controller);
        cpw.mods.fml.common.ModMetadata metadata = new cpw.mods.fml.common.ModMetadata();
        metadata.modId = name.substring(0, name.indexOf(':'));
        metadata.name = "Isolated recipe ingredient identities";
        active.set(controller, new cpw.mods.fml.common.DummyModContainer(metadata));
        try {
            GameData.getItemRegistry()
                .addObject(nextItem++, name, item);
        } finally {
            active.set(controller, previous);
        }
        check(name.equals(item.delegate.name()), "fixture item has its registered ore-dictionary identity: " + name);
        return item;
    }

    private static void bootstrapGt() throws Exception {
        // The published dev jar inlines/removes GT_Version; its Mod annotation retains the actual artifact version.
        String version = GTMod.class.getAnnotation(cpw.mods.fml.common.Mod.class)
            .version();
        check("5.09.54.279".equals(version), "native GT dependency is .279: " + version);
        System.out.println(
            "SOURCE GT " + GTRecipe.class.getProtectionDomain()
                .getCodeSource()
                .getLocation());
        System.out.println(
            "SOURCE production " + PortableWeaponRecipes.class.getProtectionDomain()
                .getCodeSource()
                .getLocation());
        set(cpw.mods.fml.relauncher.FMLRelaunchLog.class, null, "side", Side.SERVER);
        cpw.mods.fml.common.ModMetadata metadata = new cpw.mods.fml.common.ModMetadata();
        metadata.modId = "gregtech";
        metadata.version = version;
        set(
            cpw.mods.fml.common.Loader.class,
            cpw.mods.fml.common.Loader.instance(),
            "namedMods",
            Collections.singletonMap("gregtech", new cpw.mods.fml.common.DummyModContainer(metadata)));
        GTMod.GT = com.miaokatze.gtsr.ContractSupport.allocate(GTMod.class);
        GTMod.proxy = com.miaokatze.gtsr.ContractSupport.allocate(gregtech.common.GTProxy.class);
        for (String name : Arrays.asList(
            "steam",
            "ic2superheatedsteam",
            "supercriticalsteam",
            "densesteam",
            "densesuperheatedsteam",
            "densesupercriticalsteam")) {
            if (FluidRegistry.getFluid(name) == null) FluidRegistry.registerFluid(new Fluid(name));
        }
        GregTechAPI.sPreloadStarted = true;
        // Supply only the recipe-builder entry point; builder, registration, matching and cache are upstream code.
        GTValues.RA = (gregtech.api.interfaces.internal.IGTRecipeAdder) Proxy.newProxyInstance(
            PortableWeaponRecipeContracts.class.getClassLoader(),
            new Class<?>[] { gregtech.api.interfaces.internal.IGTRecipeAdder.class },
            (proxy, method, values) -> {
                if (method.getName()
                    .equals("stdBuilder")) return GTRecipeBuilder.builder();
                throw new AssertionError("Unexpected recipe-adder call: " + method);
            });
    }

    private static void set(Class<?> type, Object instance, String name, Object value) throws Exception {
        Field field = com.miaokatze.gtsr.ContractSupport.field(type, name);
        field.set(instance, value);
    }

}
