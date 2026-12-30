// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.loader.recipes;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.ShapedOreRecipe;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.items.CenterModuleItems;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;

import cpw.mods.fml.common.registry.GameData;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.AssemblyLineUtils;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTShapedRecipe;
import gregtech.api.util.GTUtility;
import gtPlusPlus.xmod.gregtech.api.enums.GregtechItemList;

/** Native GT recipe APIs with isolated ingredient identities. */
public final class OreIntegrationCenterRecipeContracts {

    private OreIntegrationCenterRecipeContracts() {}

    public static void main(String[] args) throws Exception {
        if (!com.miaokatze.gtsr.ContractSupport.enterNativeBootstrap(OreIntegrationCenterRecipeContracts.class, args))
            return;
        Method setup = com.miaokatze.gtsr.ContractSupport.method(PortableWeaponRecipeContracts.class, "bootstrapGt");
        setup.invoke(null);
        // This gate reads reviewed upstream/source evidence, before any ingredient placeholders exist.
        CenterIngredientRegistrationContracts.verify();
        // Isolate this regression even if a shared bootstrap later starts supplying unrelated GT++ entries.
        GregtechItemList obsoleteSeparator = GregtechItemList.Industrial_Electromagnetic_Separator;
        Field legacyStack = GregtechItemList.class.getDeclaredField("mStack");
        Field legacyUnset = GregtechItemList.class.getDeclaredField("mHasNotBeenSet");
        legacyStack.setAccessible(true);
        legacyUnset.setAccessible(true);
        Object previousStack = legacyStack.get(obsoleteSeparator);
        boolean previousUnset = legacyUnset.getBoolean(obsoleteSeparator);
        try {
            legacyStack.set(obsoleteSeparator, null);
            legacyUnset.setBoolean(obsoleteSeparator, true);
            prepareIngredients();
            check(!obsoleteSeparator.hasBeenSet(), "obsolete GT++ separator is absent from ingredient fixtures");
            verifyRecipes();
            workbenchCircuits();
            requiredIngredientGuards();
            check(!obsoleteSeparator.hasBeenSet(), "full recipe registration never initializes the obsolete separator");
        } finally {
            legacyStack.set(obsoleteSeparator, previousStack);
            legacyUnset.setBoolean(obsoleteSeparator, previousUnset);
        }
        System.out.println("PASS ore center manufacturing: " + checks() + " checks; game_started=false");
    }

    private static void verifyRecipes() {
        List<IRecipe> crafting = CraftingManager.getInstance()
            .getRecipeList();
        int start = crafting.size();
        OreIntegrationCenterRecipes.registerResearchAssemblyLineRecipes();
        check(crafting.size() == start, "early registration leaves workbench recipes for the late pipeline");
        check(
            RecipeMaps.assemblerRecipes.getAllRecipes()
                .isEmpty(),
            "early registration leaves assembler recipes for the late pipeline");
        OreIntegrationCenterRecipes.register();
        List<IRecipe> addedCrafting = crafting.subList(start, crafting.size());
        check(addedCrafting.size() == 12, "ten mechanical packs, first shell and controller use the workbench");
        check(
            RecipeMaps.assemblerRecipes.getAllRecipes()
                .size() == 26,
            "seven electric I packs, seventeen II and two shells");
        check(
            GTRecipe.RecipeAssemblyLine.sAssemblylineRecipes.size() == 17,
            "all seventeen III packs use the native line");
        check(
            RecipeMaps.scannerFakeRecipes.getAllRecipes()
                .size() == 17,
            "native scanner research registered for every III pack");
        for (IRecipe recipe : addedCrafting) check(recipe.getRecipeSize() <= 9, "physical workbench slots fit");

        for (CenterModule module : CenterModule.values()) {
            for (int grade = 1; grade <= 3; grade++) {
                ItemStack output = CenterModuleItems.stack(module, grade);
                int craftingCount = 0;
                for (IRecipe recipe : addedCrafting) if (same(recipe.getRecipeOutput(), output)) craftingCount++;
                int assemblerCount = 0;
                for (GTRecipe recipe : RecipeMaps.assemblerRecipes.getAllRecipes()) {
                    if (same(recipe.mOutputs[0], output)) {
                        assemblerCount++;
                        check(grade != 3, "no assembler shortcut to " + module + " III");
                        assembler(module, grade, recipe);
                    }
                }
                int lineCount = 0;
                for (GTRecipe.RecipeAssemblyLine recipe : GTRecipe.RecipeAssemblyLine.sAssemblylineRecipes) {
                    if (same(recipe.mOutput, output)) {
                        lineCount++;
                        check(grade == 3, "line output is grade III");
                        line(module, recipe);
                    }
                }
                check(
                    craftingCount + assemblerCount + lineCount == 1,
                    "exactly one manufacturing route for " + module + " " + grade);
                if (grade == 3) check(lineCount == 1, "research line is compulsory for " + module);
            }
        }
        for (int grade = 1; grade <= 3; grade++) {
            ItemStack output = CenterModuleItems.shell(grade);
            int routes = 0;
            for (IRecipe recipe : addedCrafting) if (same(recipe.getRecipeOutput(), output)) routes++;
            for (GTRecipe recipe : RecipeMaps.assemblerRecipes.getAllRecipes())
                if (same(recipe.mOutputs[0], output)) routes++;
            check(routes == 1, "exactly one recipe for shell " + grade);
        }
    }

    private static void workbenchCircuits() {
        ItemStack plate = ItemList.Casing_BronzePlatedBricks.get(1);
        ItemStack singularity = GTSRItemList.SteamEntangledSingularity.get(1);
        ItemStack output = CenterModuleItems.shell(1);
        IRecipe hub = new ShapedOreRecipe(output, ProcessingMachineRecipes.hubChipInputs(plate, singularity));
        IRecipe planet = new GTShapedRecipe(
            output,
            true,
            false,
            null,
            null,
            NodeAndHubRecipes.tinyPlanetInputs(singularity));
        InventoryCrafting grid = new InventoryCrafting(new Container() {

            @Override
            public boolean canInteractWith(EntityPlayer player) {
                return false;
            }
        }, 3, 3);
        List<ItemStack> lv = GTOreDictUnificator.getOres(OrePrefixes.circuit, Materials.LV);
        check(lv.size() >= 2, "two independent LV options");
        ItemStack mv = GTOreDictUnificator.get(OrePrefixes.circuit, Materials.MV, 1);
        for (int slot = 0; slot < 9; slot++) grid.setInventorySlotContents(slot, plate.copy());
        grid.setInventorySlotContents(4, singularity);
        for (ItemStack left : lv) {
            grid.setInventorySlotContents(3, left);
            for (ItemStack right : lv) {
                grid.setInventorySlotContents(5, right);
                check(hub.matches(grid, null), "hub accepts each pair of LV circuits");
            }
            grid.setInventorySlotContents(5, mv);
            check(!hub.matches(grid, null), "hub rejects a mixed LV/MV pair");
        }
        for (int slot = 0; slot < 9; slot++) grid.setInventorySlotContents(slot, singularity.copy());
        for (ItemStack center : lv) {
            grid.setInventorySlotContents(4, center);
            check(planet.matches(grid, null), "tiny planet accepts every LV circuit");
        }
        grid.setInventorySlotContents(4, mv);
        check(!planet.matches(grid, null), "tiny planet rejects MV");
    }

    private static void assembler(CenterModule module, int grade, GTRecipe recipe) {
        check(recipe.mInputs.length <= 9, "assembler input slots fit");
        check(amount(recipe.mInputs, CenterModuleItems.shell(grade)) == 1, "correct shell is consumed");
        if (grade == 2)
            check(amount(recipe.mInputs, CenterModuleItems.stack(module, 1)) == 1, "II consumes matching I pack");
        int selectors = 0;
        ItemStack[] offered = new ItemStack[recipe.mInputs.length];
        ItemStack selector = null;
        for (int i = 0; i < offered.length; i++) {
            offered[i] = recipe.mInputs[i].copy();
            if (offered[i].getItem() == ItemList.Circuit_Integrated.getItem()) {
                selectors++;
                check(offered[i].stackSize == 0, "selector has zero consumed quantity");
                check(
                    offered[i].getItemDamage() == CenterModuleItems.stack(module, 1)
                        .getItemDamage() / 3 + 1,
                    "fixed selector follows saved module order");
                offered[i].stackSize = 1;
                selector = offered[i];
            }
        }
        check(selectors == 1, "exactly one selector");
        check(
            recipe.isRecipeInputEqual(true, new FluidStack[0], offered),
            "native recipe matching consumes the ingredient set");
        check(selector != null && selector.stackSize == 1, "native consumption leaves the selector intact");
        if (grade == 2) {
            Materials circuitTier = module == CenterModule.DRYER ? Materials.IV
                : module == CenterModule.FURNACE || module == CenterModule.REACTOR ? Materials.EV : Materials.HV;
            check(
                amount(recipe.mInputs, GTOreDictUnificator.get(OrePrefixes.circuit, circuitTier, 1)) == 8,
                "II consumes eight real circuits");
        }
        int minimum = module == CenterModule.DRYER ? 7680
            : module == CenterModule.FURNACE || module == CenterModule.REACTOR ? 1920
                : module == CenterModule.EXTRACTOR ? 30 : 120;
        if (grade == 1) check(recipe.mEUt >= minimum, "existing electric, blast, chemical and dryer gates remain");
        verifySingularityPricing(module, grade, recipe.mInputs);
    }

    private static void verifySingularityPricing(CenterModule module, int grade, ItemStack[] inputs) {
        for (ItemStack input : inputs) {
            check(input.stackSize <= 64, "singularity and component stacks never exceed maxStackSize 64");
        }
        int ses = amount(inputs, GTSRItemList.SteamEntangledSingularity.get(1));
        int cses = amount(inputs, GTSRItemList.CriticalSteamEntangledSingularity.get(1));
        int expectedSes;
        int expectedCses = 0;
        switch (module) {
            case THERMAL_CENTRIFUGE, EXTRACTOR, SEPARATOR -> {
                expectedSes = grade == 1 ? 32 : grade == 2 ? 96 : 192;
                expectedCses = grade == 3 ? 4 : 0;
            }
            case ELECTROLYZER, REACTOR, FURNACE, DRYER -> {
                expectedSes = grade == 1 ? 64 : grade == 2 ? 160 : 256;
                expectedCses = grade == 2 ? 4 : grade == 3 ? 16 : 0;
            }
            case YIELD, SECONDARY -> expectedSes = grade == 1 ? 5 : grade == 2 ? 8 : 16;
            case CRUSHER, WASHER, CENTRIFUGE, SPEED, PARALLEL -> expectedSes = grade == 1 ? 3 : grade == 2 ? 4 : 8;
            case SIFTER, SMELTING, LOGISTICS -> expectedSes = grade == 1 ? 2 : grade == 2 ? 4 : 8;
            default -> throw new AssertionError("Unexpected module: " + module);
        }
        check(ses == expectedSes, "exact SES singularity pricing for " + module + " grade " + grade);
        check(cses == expectedCses, "exact CSES singularity pricing for " + module + " grade " + grade);
    }

    private static void line(CenterModule module, GTRecipe.RecipeAssemblyLine recipe) {
        ItemStack previous = CenterModuleItems.stack(module, 2);
        check(same(recipe.mResearchItem, previous), "research scans the corresponding II pack");
        check(amount(recipe.mInputs, previous) == 1, "line consumes the corresponding II pack");
        check(amount(recipe.mInputs, CenterModuleItems.shell(3)) == 1, "line consumes shell III");
        switch (module) {
            case CRUSHER -> controllerIngredient(recipe, ItemList.MacerationStack, 1600);
            case WASHER -> controllerIngredient(recipe, ItemList.OreWashingPlant, 1600);
            case SIFTER -> controllerIngredient(recipe, ItemList.LargeSifter, 1600);
            case CENTRIFUGE -> controllerIngredient(recipe, ItemList.IndustrialCentrifuge, 1800);
            case ELECTROLYZER -> controllerIngredient(recipe, ItemList.IndustrialElectrolyzer, 2000);
            case THERMAL_CENTRIFUGE -> controllerIngredient(recipe, ItemList.LargeThermalRefinery, 2120);
            case SEPARATOR -> check(
                amount(recipe.mInputs, ItemList.Machine_Multi_IndustrialElectromagneticSeparator.get(1)) == 2,
                "separator III consumes two identities of the GT industrial electromagnetic separator entry");
            default -> {}
        }
        check(recipe.mInputs.length >= 4 && recipe.mInputs.length <= 16, "native line item slot bounds");
        check(recipe.mFluidInputs.length >= 1 && recipe.mFluidInputs.length <= 4, "native line fluid slot bounds");
        boolean dryer = module == CenterModule.DRYER;
        int slot = module == CenterModule.ELECTROLYZER ? 5 : 6;
        ItemStack[] alternatives = recipe.mOreDictAlt[slot];
        Materials tier = dryer ? Materials.LuV : Materials.IV;
        List<ItemStack> circuits = GTOreDictUnificator.getOres(OrePrefixes.circuit, tier);
        check(circuits.size() >= 2, "line fixture has distinct alternatives");
        ItemStack required = recipe.mInputs[slot];
        for (ItemStack circuit : circuits) {
            check(
                GTRecipe.RecipeAssemblyLine.getMatchedIngredientAmount(circuit, required, alternatives) == 16,
                "line accepts sixteen of each matching circuit: " + module);
        }
        ItemStack wrongTier = GTOreDictUnificator.get(OrePrefixes.circuit, dryer ? Materials.IV : Materials.LuV, 16);
        check(
            GTRecipe.RecipeAssemblyLine.getMatchedIngredientAmount(wrongTier, required, alternatives) < 0,
            "line rejects the other tier: " + module);
        ItemStack stick = ItemList.Tool_DataStick.get(1);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag(
            "output",
            CenterModuleItems.stack(module, 3)
                .writeToNBT(new NBTTagCompound()));
        stick.setTagCompound(tag);
        check(
            AssemblyLineUtils.findALRecipeFromDataStick(stick)
                .contains(recipe),
            "existing output-only data stick finds the line: " + module);
        check(recipe.mEUt == (dryer ? 30720 : 7680), "recipe power is independent of LuV line infrastructure");
        check(recipe.mResearchVoltage == (dryer ? 30720 : 7680), "native scanner voltage is explicit");
        check(recipe.mResearchTime >= (dryer ? 3600 : 2400), "research duration is enforced");
        for (ItemStack input : recipe.mInputs) check(input.stackSize > 0, "all physical line ingredients are consumed");
        verifySingularityPricing(module, 3, recipe.mInputs);
        int scanRoutes = 0;
        for (GTRecipe scan : RecipeMaps.scannerFakeRecipes.getAllRecipes()) {
            if (same(scan.mOutputs[0], recipe.mOutput)) {
                scanRoutes++;
                check(same(scan.mInputs[0], previous), "native scanner advertises matching II input");
                check(
                    scan.mSpecialValue == -201 && scan.mSpecialItems != null,
                    "native scanned research data-stick path");
            }
        }
        check(scanRoutes == 1, "one scanner research route per III pack");
    }

    private static void controllerIngredient(GTRecipe.RecipeAssemblyLine recipe, ItemList controller, int duration) {
        check(amount(recipe.mInputs, controller.get(1)) == 2, "line consumes two current " + controller);
        check(recipe.mDuration == duration, "line maintains manufacturing duration for " + controller);
    }

    private static void prepareIngredients() throws Exception {
        Method fixture = com.miaokatze.gtsr.ContractSupport
            .method(PortableWeaponRecipeContracts.class, "item", String.class);
        Item components = (Item) fixture.invoke(null, "gtsr_ore_recipe_contract:components");
        int metadata = 0;
        // Reviewed, finite recipe dependencies. Add new identities explicitly when a recipe changes;
        // populating every enum value hides production references to controllers GT never registers.
        ItemList[] gtIngredients = { ItemList.Casing_BronzePlatedBricks, ItemList.Casing_Chemically_Inert,
            ItemList.Casing_Coil_Cupronickel, ItemList.Casing_Coil_Nichrome, ItemList.Casing_Gearbox_Bronze,
            ItemList.Casing_Gearbox_TungstenSteel, ItemList.Casing_HeatProof, ItemList.Casing_RobustTungstenSteel,
            ItemList.Casing_SolidSteel, ItemList.Conveyor_Module_HV, ItemList.Conveyor_Module_IV,
            ItemList.Electric_Motor_HV, ItemList.Electric_Motor_IV, ItemList.Electric_Piston_EV,
            ItemList.Electric_Piston_HV, ItemList.Electric_Piston_IV, ItemList.Electric_Pump_EV,
            ItemList.Electric_Pump_HV, ItemList.Electric_Pump_IV, ItemList.Electric_Pump_LuV, ItemList.Electric_Pump_LV,
            ItemList.Machine_Bronze_Furnace, ItemList.Machine_Bronze_Macerator, ItemList.Machine_EV_ChemicalReactor,
            ItemList.Machine_HV_Centrifuge, ItemList.Machine_HV_E_Furnace, ItemList.Machine_HV_Electrolyzer,
            ItemList.Machine_HV_ElectromagneticSeparator, ItemList.Machine_HV_FluidExtractor,
            ItemList.Machine_HV_Macerator, ItemList.Machine_HV_OreWasher, ItemList.Machine_HV_Sifter,
            ItemList.Machine_HV_ThermalCentrifuge, ItemList.Machine_IV_FluidExtractor,
            ItemList.Machine_LV_FluidExtractor, ItemList.Machine_Multi_BlastFurnace, ItemList.Machine_Multi_Furnace,
            ItemList.Machine_Multi_IndustrialElectromagneticSeparator, ItemList.Machine_Multi_LargeChemicalReactor,
            ItemList.Machine_MV_Electrolyzer, ItemList.Machine_MV_ElectromagneticSeparator,
            ItemList.Machine_MV_ThermalCentrifuge, ItemList.Robot_Arm_HV, ItemList.Robot_Arm_IV, ItemList.Sensor_HV,
            ItemList.Sensor_IV, ItemList.MacerationStack, ItemList.OreWashingPlant, ItemList.LargeSifter,
            ItemList.IndustrialCentrifuge, ItemList.IndustrialElectrolyzer, ItemList.LargeThermalRefinery,
            // Native assembly-line research advertises these data carriers.
            ItemList.Tool_DataStick, ItemList.Tool_DataOrb };
        GregtechItemList[] gtppIngredients = { GregtechItemList.Casing_Adv_BlastFurnace,
            GregtechItemList.Casing_Centrifuge1, GregtechItemList.Casing_Electrolyzer,
            GregtechItemList.Casing_MacerationStack, GregtechItemList.Casing_Sifter,
            GregtechItemList.Casing_SifterGrate, GregtechItemList.Casing_ThermalCentrifuge,
            GregtechItemList.Casing_Vacuum_Furnace, GregtechItemList.Casing_WashPlant,
            GregtechItemList.Controller_SteamCentrifugeMulti, GregtechItemList.Controller_SteamFurnaceMulti,
            GregtechItemList.Controller_SteamMaceratorMulti, GregtechItemList.Controller_SteamWasherMulti,
            GregtechItemList.Controller_Vacuum_Furnace, GregtechItemList.GT_Dehydrator_IV,
            GregtechItemList.Hatch_Input_Bus_Steam, GregtechItemList.Hatch_Output_Bus_Steam,
            GregtechItemList.Machine_Adv_BlastFurnace };
        for (ItemList entry : gtIngredients) entry.set(new ItemStack(components, 1, metadata++));
        for (GregtechItemList entry : gtppIngredients) entry.set(new ItemStack(components, 1, metadata++));
        ItemList.Circuit_Integrated.set((Item) fixture.invoke(null, "gtsr_ore_recipe_contract:selector"));
        for (GTSRItemList entry : Arrays.asList(
            GTSRItemList.SteamEntangledSingularity,
            GTSRItemList.CriticalSteamEntangledSingularity,
            GTSRItemList.OreIntegrationCenter,
            GTSRItemList.KineticProcessingArray)) {
            entry.set(new ItemStack(components, 1, metadata++));
        }
        metadata = ores(components, metadata, OrePrefixes.bolt, Materials.Steel, Materials.Titanium);
        metadata = ores(
            components,
            metadata,
            OrePrefixes.circuit,
            Materials.LV,
            Materials.MV,
            Materials.HV,
            Materials.EV,
            Materials.IV,
            Materials.LuV);
        for (Materials tier : Arrays.asList(Materials.LV, Materials.IV, Materials.LuV)) {
            ItemStack alternative = new ItemStack(components, 1, metadata++);
            check(
                GTOreDictUnificator.registerOre(OrePrefixes.circuit.get(tier), alternative),
                "register a second circuit for " + tier);
        }
        metadata = ores(
            components,
            metadata,
            OrePrefixes.frameGt,
            Materials.Bronze,
            Materials.StainlessSteel,
            Materials.TungstenSteel);
        metadata = ores(components, metadata, OrePrefixes.gearGt, Materials.Bronze, Materials.TungstenSteel);
        metadata = ores(
            components,
            metadata,
            OrePrefixes.pipeLarge,
            Materials.Bronze,
            Materials.Titanium,
            Materials.Polytetrafluoroethylene);
        metadata = ores(
            components,
            metadata,
            OrePrefixes.plate,
            Materials.Bronze,
            Materials.Steel,
            Materials.Titanium,
            Materials.TungstenSteel);
        metadata = ores(components, metadata, OrePrefixes.plateDouble, Materials.Bronze);
        metadata = ores(
            components,
            metadata,
            OrePrefixes.ring,
            Materials.Bronze,
            Materials.StainlessSteel,
            Materials.TungstenSteel);
        metadata = ores(
            components,
            metadata,
            OrePrefixes.rotor,
            Materials.Bronze,
            Materials.StainlessSteel,
            Materials.TungstenSteel);
        ores(
            components,
            metadata,
            OrePrefixes.stick,
            Materials.Steel,
            Materials.SteelMagnetic,
            Materials.NeodymiumMagnetic);
        Fluid solder = new Fluid("gtsr_ore_recipe_contract_solder");
        Fluid lubricant = new Fluid("gtsr_ore_recipe_contract_lubricant");
        check(
            FluidRegistry.registerFluid(solder) && FluidRegistry.registerFluid(lubricant),
            "isolated line fluids registered");
        Materials.SolderingAlloy.mStandardMoltenFluid = solder;
        Materials.Lubricant.mFluid = lubricant;

        Constructor<CenterModuleItems> constructor = CenterModuleItems.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        CenterModuleItems modules = constructor.newInstance();
        Field instance = com.miaokatze.gtsr.ContractSupport.field(CenterModuleItems.class, "instance");
        instance.set(null, modules);
        // Persistent assembly-line hashes require a registered identity even in this isolated fixture.
        Field controllerField = com.miaokatze.gtsr.ContractSupport
            .field(cpw.mods.fml.common.Loader.class, "modController");
        Object controller = controllerField.get(cpw.mods.fml.common.Loader.instance());
        Field active = com.miaokatze.gtsr.ContractSupport
            .field(cpw.mods.fml.common.LoadController.class, "activeContainer");
        Object previous = active.get(controller);
        cpw.mods.fml.common.ModMetadata owner = new cpw.mods.fml.common.ModMetadata();
        owner.modId = "gtsr_ore_recipe_contract";
        owner.name = "Isolated ore-center recipe identities";
        active.set(controller, new cpw.mods.fml.common.DummyModContainer(owner));
        try {
            GameData.getItemRegistry()
                .addObject(28800, "gtsr_ore_recipe_contract:modules", modules);
        } finally {
            active.set(controller, previous);
        }
    }

    private static int ores(Item components, int metadata, OrePrefixes prefix, Materials... materials) {
        for (Materials material : materials)
            GTOreDictUnificator.set(prefix, material, new ItemStack(components, 1, metadata++));
        return metadata;
    }

    private static void requiredIngredientGuards() throws Exception {
        Method item = OreIntegrationCenterRecipes.class
            .getDeclaredMethod("requiredItem", ItemStack.class, String.class, int.class);
        item.setAccessible(true);
        ItemStack valid = ItemList.Sensor_IV.get(1);
        check(item.invoke(null, valid, "valid", 1) == valid, "registered ingredient identity is preserved");
        rejected(item, "null", null, "null", 1);
        rejected(item, "null Item wrapper", new ItemStack((Item) null, 1), "null Item", 1);
        rejected(item, "unregistered Item", new ItemStack(new Item(), 1), "unregistered", 1);
        rejected(item, "wrong amount", valid, "wrong amount", 2);
        ItemStack selector = GTUtility.getIntegratedCircuit(1);
        check(selector.stackSize == 0, "native selector has zero consumed amount");
        check(item.invoke(null, selector, "selector", 0) == selector, "registered zero-size selector remains valid");
        rejected(item, "negative amount", valid, "negative amount", -1);
        invalidEnumStack(ItemList.Sensor_IV);
        invalidEnumStack(GregtechItemList.Controller_Vacuum_Furnace);
        invalidEnumStack(GTSRItemList.KineticProcessingArray);

        Method fluid = OreIntegrationCenterRecipes.class
            .getDeclaredMethod("requiredFluid", FluidStack.class, String.class, int.class);
        fluid.setAccessible(true);
        FluidStack lubricant = Materials.Lubricant.getFluid(1000);
        check(fluid.invoke(null, lubricant, "Lubricant", 1000) == lubricant, "registered recipe fluid is preserved");
        rejected(fluid, "null fluid", null, "missing fluid", 1000);
        rejected(fluid, "wrong fluid amount", lubricant, "wrong fluid amount", 999);
        rejected(fluid, "zero fluid amount", lubricant, "zero fluid amount", 0);
        FluidStack unregisteredAlias = new FluidStack(
            new Fluid(
                lubricant.getFluid()
                    .getName()),
            1000);
        rejected(fluid, "same name without a registered fluid identity", unregisteredAlias, "unregistered alias", 1000);
        Fluid solder = Materials.SolderingAlloy.mStandardMoltenFluid;
        Fluid oil = Materials.Lubricant.mFluid;
        try {
            Materials.SolderingAlloy.mStandardMoltenFluid = null;
            Materials.Lubricant.mFluid = null;
            rejected(fluid, "missing native solder", Materials.SolderingAlloy.getMolten(1440), "SolderingAlloy", 1440);
            rejected(fluid, "missing native lubricant", Materials.Lubricant.getFluid(1000), "Lubricant", 1000);
        } finally {
            Materials.SolderingAlloy.mStandardMoltenFluid = solder;
            Materials.Lubricant.mFluid = oil;
        }
    }

    private static void invalidEnumStack(Enum<?> entry) throws Exception {
        Class<?> owner = entry.getDeclaringClass();
        Field stack = com.miaokatze.gtsr.ContractSupport.field(owner, "mStack"),
            unset = owner.getDeclaredField("mHasNotBeenSet");
        unset.setAccessible(true);
        Object previous = stack.get(entry);
        boolean wasUnset = unset.getBoolean(entry);
        Method item = com.miaokatze.gtsr.ContractSupport
            .method(OreIntegrationCenterRecipes.class, "item", owner, int.class);
        try {
            stack.set(entry, null);
            unset.setBoolean(entry, false);
            // hasBeenSet is true even though the internal stack is invalid: this was the old blind spot.
            check(
                (Boolean) owner.getMethod("hasBeenSet")
                    .invoke(entry),
                "set flag alone is not material validity");
            rejected(item, "set flag with no material: " + entry, entry, 1);
        } finally {
            stack.set(entry, previous);
            unset.setBoolean(entry, wasUnset);
        }
    }

    private static void rejected(Method method, String description, Object... args) throws Exception {
        try {
            method.invoke(null, args);
            throw new AssertionError("Accepted invalid ingredient: " + description);
        } catch (InvocationTargetException rejected) {
            check(
                rejected.getCause() instanceof IllegalStateException,
                "invalid ingredient fails explicitly: " + description);
        }
    }

    private static boolean same(ItemStack left, ItemStack right) {
        return left != null && right != null && GTUtility.areStacksEqual(left, right, true);
    }

    private static int amount(ItemStack[] inputs, ItemStack expected) {
        int total = 0;
        for (ItemStack input : inputs) if (same(input, expected)) total += input.stackSize;
        return total;
    }
}
