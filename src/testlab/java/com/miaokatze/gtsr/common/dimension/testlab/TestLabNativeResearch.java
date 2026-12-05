// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.critical.recipe.CriticalShellCatalog;
import com.miaokatze.gtsr.common.items.CenterModuleItems;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;

import gregtech.api.GregTechAPI;
import gregtech.api.covers.CoverRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchDataAccess;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.AssemblyLineUtils;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe.RecipeAssemblyLine;
import gregtech.api.util.GTShapelessRecipe;
import gregtech.common.tileentities.machines.basic.MTEScanner;
import gregtech.common.tileentities.machines.multi.MTEAssemblyLine;
import gtPlusPlus.core.material.MaterialsAlloy;
import tectech.thing.CustomItemList;
import tectech.thing.metaTileEntity.hatch.MTEHatchCreativeData;
import tectech.thing.metaTileEntity.multi.MTEResearchStation;

/** Turn two real blank sticks into manufacturing authorization on separate native assembly lines. */
final class TestLabNativeResearch implements TestLabTask {

    static final String ID = "recipes.native_research";
    private static final int DENIAL_TICKS = 120;
    private static final long COMPUTATION_FIXTURE_PER_TICK = 8192;
    private static final List<CenterController> CENTER_CONTROLLERS = Arrays.asList(
        new CenterController(
            CenterModule.CRUSHER,
            ItemList.MacerationStack,
            MetaTileEntityIDs.Industrial_MacerationStack),
        new CenterController(CenterModule.WASHER, ItemList.OreWashingPlant, MetaTileEntityIDs.Industrial_WashPlant),
        new CenterController(CenterModule.SIFTER, ItemList.LargeSifter, MetaTileEntityIDs.Industrial_Sifter),
        new CenterController(
            CenterModule.CENTRIFUGE,
            ItemList.IndustrialCentrifuge,
            MetaTileEntityIDs.Industrial_Centrifuge),
        new CenterController(
            CenterModule.ELECTROLYZER,
            ItemList.IndustrialElectrolyzer,
            MetaTileEntityIDs.Industrial_Electrolyzer),
        new CenterController(
            CenterModule.THERMAL_CENTRIFUGE,
            ItemList.LargeThermalRefinery,
            MetaTileEntityIDs.Industrial_ThermalCentrifuge));

    private Map<String, Object> evidence;
    private BaseMetaTileEntity scannerTile;
    private MTEScanner scanner;
    private BaseMetaTileEntity stationTile;
    private MTEResearchStation station;
    private BaseMetaTileEntity stationOutput;
    private BaseMetaTileEntity computationSource;
    private NativeLine scanLine;
    private NativeLine computationLine;
    private ItemStack scannedStick;
    private ItemStack computedStick;
    private boolean sawScannerProgress;
    private boolean sawComputationProgress;
    private boolean checkedWithoutFlash;
    private int wrongFlashSince = -1;
    private boolean authorized;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "原生扫描、TecTech 研究与普通数据仓制造";
    }

    @Override
    public int timeoutTicks() {
        return 9600;
    }

    @Override
    public int fixtureChunkWidth() {
        return 5;
    }

    @Override
    public void start(WorldServer world, int x, int y, int z) {
        evidence = new LinkedHashMap<>(TestLabResearchStartup.verify());
        evidence.put("centerControllerRecipes", verifyCenterControllerRecipes());
        evidence.put("gtsrControllerTransition", verifyControllerTransition());
        RecipeAssemblyLine scan = findRecipe(CenterModuleItems.stack(CenterModule.CRUSHER, 3));
        RecipeAssemblyLine computation = findRecipe(GTSRItemList.CriticalLoom.get(1));

        scannerTile = placeMachine(
            world,
            new Position(x + 16, y, z + 12),
            ItemList.ScannerLuV.get(1),
            ForgeDirection.NORTH);
        scanner = (MTEScanner) scannerTile.getMetaTileEntity();
        power(scannerTile);
        scannerTile.setInventorySlotContents(scanner.getInputSlot(), scan.mResearchItem.copy());
        scannerTile.setInventorySlotContents(scanner.getSpecialSlotIndex(), ItemList.Tool_DataStick.get(1));
        scannerTile.enableWorking();

        buildStation(world, new Position(x + 32, y, z + 12));
        scanLine = new NativeLine(world, new Position(x + 40, y, z + 32), scan);
        computationLine = new NativeLine(world, new Position(x + 40, y, z + 48), computation);
    }

    @Override
    public TestLabReport.Result tick(WorldServer world, int elapsedTicks) {
        sawScannerProgress |= scanner.mProgresstime > 0;
        sawComputationProgress |= station.computationRemaining > 0;
        if (scannedStick == null) scannedStick = takeStick(scannerTile, scanner.getOutputSlot(), scanLine.recipe);
        if (computedStick == null) computedStick = takeStick(stationOutput, -1, computationLine.recipe);

        if (elapsedTicks >= DENIAL_TICKS && !checkedWithoutFlash) {
            scanLine.assertDenied("without a stick");
            computationLine.assertDenied("without a stick");
            checkedWithoutFlash = true;
            evidence.put("blankDataHatchesRetainedAllInputs", true);
        }
        if (!checkedWithoutFlash || scannedStick == null || computedStick == null) return null;
        if (!sawScannerProgress || !sawComputationProgress) {
            throw new IllegalStateException("Native research output lacked observed progression: " + debug(world));
        }

        if (wrongFlashSince < 0) {
            scanLine.install(computedStick, false);
            computationLine.install(scannedStick, false);
            wrongFlashSince = elapsedTicks;
            return null;
        }
        if (!authorized && elapsedTicks - wrongFlashSince < DENIAL_TICKS) return null;
        if (!authorized) {
            scanLine.assertDenied("with a different recipe's actual stick");
            computationLine.assertDenied("with a different recipe's actual stick");
            scanLine.install(scannedStick, true);
            computationLine.install(computedStick, true);
            evidence.put("wrongStickRetainedAllInputs", true);
            authorized = true;
        }

        if (!scanLine.hasProduct() || !computationLine.hasProduct()) return null;
        scanLine.assertConsumedInputs();
        computationLine.assertConsumedInputs();

        evidence.put("scannerProducedTargetStick", true);
        evidence.put("tectechStationProducedTargetStick", true);
        evidence.put("ordinaryDataHatchesAuthorizedNativeManufacturing", true);
        evidence.put("nativeAssemblyLinesConsumedInputsAndProducedTargets", true);
        evidence.put("crusherModuleIIIProduced", true);
        evidence.put("tectechComputingFixturePerTick", COMPUTATION_FIXTURE_PER_TICK);
        return new TestLabReport.Result(
            TestLabReport.Status.PASS,
            "Checked 22 native recipe pairs at cold start; native scanner and research station produced sticks "
                + "that authorized both real assembly lines through ordinary data access hatches",
            evidence);
    }

    @Override
    public void stop(WorldServer world) {
        if (scannerTile != null) scannerTile.disableWorking();
        if (stationTile != null) stationTile.disableWorking();
        if (computationSource != null) computationSource.disableWorking();
        if (scanLine != null) scanLine.controllerTile.disableWorking();
        if (computationLine != null) computationLine.controllerTile.disableWorking();
    }

    @Override
    public String debug(WorldServer world) {
        return "scannerProgress=" + (scanner == null ? 0 : scanner.mProgresstime)
            + ", computationRemaining="
            + (station == null ? 0 : station.computationRemaining)
            + ", scanned="
            + (scannedStick != null)
            + ", computed="
            + (computedStick != null)
            + ", authorized="
            + authorized
            + ", scanLine="
            + (scanLine == null ? "missing" : scanLine.controller.mProgresstime)
            + ", computationLine="
            + (computationLine == null ? "missing" : computationLine.controller.mProgresstime);
    }

    private void buildStation(WorldServer world, Position position) {
        ItemStack researchStation = CustomItemList.Machine_Multi_Research.get(1);
        stationTile = placeMachine(world, position, researchStation, ForgeDirection.NORTH);
        station = (MTEResearchStation) stationTile.getMetaTileEntity();
        ExtendedFacing alignment = station.getExtendedFacing();
        for (int a = -1; a <= 1; a++) {
            for (int b = -3; b <= 3; b++) {
                for (int c = -4; c <= 2; c++) {
                    Position cell = position.offset(alignment, a, b, c);
                    TestLabFixtures.track(world, cell.x, cell.y, cell.z);
                }
            }
        }
        station.construct(researchStation, false);
        BaseMetaTileEntity holder = placeMachine(
            world,
            position.offset(alignment, 0, 0, -3),
            CustomItemList.holder_Hatch.get(1),
            ForgeDirection.SOUTH);
        BaseMetaTileEntity energy = placeMachine(
            world,
            position.offset(alignment, -1, -1, 2),
            ItemList.Hatch_Energy_UHV.get(1),
            ForgeDirection.SOUTH);
        power(energy);
        placeMachine(
            world,
            position.offset(alignment, 0, -1, 2),
            ItemList.Hatch_Maintenance.get(1),
            ForgeDirection.SOUTH);
        computationSource = placeMachine(
            world,
            position.offset(alignment, 1, -1, 2),
            CustomItemList.hatch_CreativeData.get(1),
            ForgeDirection.SOUTH);
        MTEHatchCreativeData computations = (MTEHatchCreativeData) computationSource.getMetaTileEntity();
        NBTTagCompound fixtureSettings = new NBTTagCompound();
        computations.saveNBTData(fixtureSettings);
        fixtureSettings.setLong("computation", COMPUTATION_FIXTURE_PER_TICK);
        computations.loadNBTData(fixtureSettings);
        computationSource.enableWorking();
        stationOutput = placeMachine(
            world,
            position.offset(alignment, -1, 0, 2),
            ItemList.Hatch_Output_Bus_LV.get(1),
            ForgeDirection.SOUTH);
        stationOutput.disableWorking();
        placeMachine(world, position.offset(alignment, 1, 0, 2), ItemList.Hatch_Input_LuV.get(1), ForgeDirection.SOUTH);
        station.fixAllIssues();
        if (!station.checkStructure(true, stationTile))
            throw new IllegalStateException("Native research station did not form");
        holder.setInventorySlotContents(0, CriticalShellCatalog.shell("v2_loom_controller", 1));
        stationTile.setInventorySlotContents(station.getControllerSlotIndex(), ItemList.Tool_DataStick.get(1));
        stationTile.enableWorking();
    }

    private static ItemStack takeStick(IInventory source, int slot, RecipeAssemblyLine recipe) {
        int first = slot < 0 ? 0 : slot;
        int last = slot < 0 ? source.getSizeInventory() : slot + 1;
        for (int i = first; i < last; i++) {
            ItemStack stick = source.getStackInSlot(i);
            if (stick == null) continue;
            if (!ItemList.Tool_DataStick.isStackEqual(stick, false, true)
                || !AssemblyLineUtils.findALRecipeFromDataStick(stick)
                    .contains(recipe)) {
                throw new IllegalStateException("Real research produced the wrong stick for " + recipe.mOutput);
            }
            source.setInventorySlotContents(i, null);
            return stick;
        }
        return null;
    }

    private static RecipeAssemblyLine findRecipe(ItemStack output) {
        Collection<RecipeAssemblyLine> indexed = AssemblyLineUtils.findALRecipeByOutput(output);
        if (indexed.size() != 1)
            throw new IllegalStateException("Native indexed manufacturing count " + output + " = " + indexed.size());
        return indexed.iterator()
            .next();
    }

    private static List<Map<String, Object>> verifyCenterControllerRecipes() {
        Item machines = ItemList.MacerationStack.getItem();
        Set<Integer> retiredIds = CENTER_CONTROLLERS.stream()
            .map(controller -> controller.retired.ID)
            .collect(Collectors.toSet());
        Predicate<ItemStack> isRetired = stack -> stack != null && stack.getItem() == machines
            && retiredIds.contains(stack.getItemDamage());

        List<String> failures = new ArrayList<>();
        List<Map<String, Object>> verified = new ArrayList<>();
        for (CenterController controller : CENTER_CONTROLLERS) {
            ItemStack expected = controller.current.get(1);
            int metadata = expected.getItemDamage();
            RecipeAssemblyLine recipe = findRecipe(CenterModuleItems.stack(controller.module, 3));
            int amount = Arrays.stream(recipe.mInputs)
                .filter(
                    input -> input != null && input.getItem() == expected.getItem()
                        && input.getItemDamage() == metadata)
                .mapToInt(input -> input.stackSize)
                .sum();
            boolean hasRetiredInput = Arrays.stream(recipe.mInputs)
                .anyMatch(isRetired)
                || recipe.mOreDictAlt != null && Arrays.stream(recipe.mOreDictAlt)
                    .filter(Objects::nonNull)
                    .flatMap(Arrays::stream)
                    .anyMatch(isRetired);
            ItemStack[] workbench = controllerWorkbenchInputs(controller.module);
            boolean validWorkbench = Arrays.stream(workbench)
                .allMatch(input -> input != null && !isRetired.test(input));
            ItemStack manufactured = validWorkbench ? GTModHandler.getRecipeOutput(workbench) : null;
            boolean workbenchMatched = manufactured != null && manufactured.getItem() == expected.getItem()
                && manufactured.getItemDamage() == metadata
                && manufactured.stackSize == 1;
            if (amount != 2 || hasRetiredInput || !workbenchMatched) {
                failures.add(
                    controller.module + ": expected="
                        + controller.current
                        + "@"
                        + metadata
                        + ", amount="
                        + amount
                        + ", retiredInput="
                        + hasRetiredInput
                        + ", workbenchResult="
                        + manufactured
                        + ", workbenchInputs="
                        + Arrays.toString(workbench));
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("module", controller.module.name());
            row.put("controller", controller.current.name());
            row.put("controllerMetadata", metadata);
            row.put("controllerCount", amount);
            row.put("retiredControllerMetadata", controller.retired.ID);
            row.put("retiredControllerInput", false);
            row.put("workbenchProductMetadata", manufactured.getItemDamage());
            verified.add(row);
        }
        if (!failures.isEmpty()) {
            throw new IllegalStateException("Wrong tier III controller recipe: " + String.join(" | ", failures));
        }
        return verified;
    }

    private static Map<String, Object> verifyControllerTransition() {
        List<?> crafts = CraftingManager.getInstance()
            .getRecipeList();
        Set<Integer> retiredIds = new HashSet<>();
        Item machine = GTSRItemList.CrustSteamBorer.getItem();
        for (ControllerRevision pair : ControllerRevision.values()) {
            verifyControllerConversion(pair, crafts);
            retiredIds.add(pair.oldId());
        }
        Predicate<ItemStack> retired = stack -> stack != null && stack.getItem() == machine
            && retiredIds.contains(stack.getItemDamage());
        if (crafts.stream()
            .anyMatch(raw -> raw instanceof IRecipe recipe && retired.test(recipe.getRecipeOutput()))
            || RecipeMaps.assemblerRecipes.getAllRecipes()
                .stream()
                .anyMatch(
                    recipe -> Arrays.stream(recipe.mOutputs)
                        .anyMatch(retired))
            || RecipeAssemblyLine.sAssemblylineRecipes.stream()
                .anyMatch(recipe -> retired.test(recipe.mOutput))) {
            throw new IllegalStateException("Regular machine manufacturing still outputs a retired GTSR controller");
        }

        ItemStack casing = ItemList.Casing_BronzePlatedBricks.get(1);
        ItemStack gear = transitionOre(OrePrefixes.gearGt, Materials.Bronze, 1);
        ItemStack pipe = transitionOre(OrePrefixes.pipeLarge, Materials.Bronze, 1);
        ItemStack frame = MaterialsAlloy.TUMBAGA.getFrameBox(1);
        if (frame == null) frame = transitionOre(OrePrefixes.frameGt, Materials.RoseGold, 1);
        ItemStack borer = GTModHandler.getRecipeOutput(casing, gear, casing, gear, frame, gear, gear, pipe, gear);
        ControllerRevision borerPair = ControllerRevision.CRUST_STEAM_BORER;
        if (!hasController(borer, machine, borerPair.newId())) {
            throw new IllegalStateException(
                "The normal borer workbench recipe did not produce the new controller: " + borer);
        }

        ItemStack[] inputs = { GTSRItemList.SteamEntangledSingularity.get(8), borer,
            transitionOre(OrePrefixes.plateTriple, Materials.Steel, 8),
            transitionOre(OrePrefixes.frameGt, Materials.Steel, 2), transitionOre(OrePrefixes.circuit, Materials.LV, 2),
            ItemList.Electric_Piston_LV.get(4) };
        FluidStack solder = Materials.SolderingAlloy.getMolten(576);
        int aggregatorId = ControllerRevision.SINGULARITY_CRUST_STEAM_BORER.newId();
        boolean matched = RecipeMaps.assemblerRecipes.findRecipeQuery()
            .items(inputs)
            .fluids(solder)
            .voltage(TierEU.RECIPE_LV)
            .findAll()
            .anyMatch(
                recipe -> recipe.mOutputs.length == 1 && hasController(recipe.mOutputs[0], machine, aggregatorId));
        inputs[1] = GregTechAPI.METATILEENTITIES[borerPair.oldId()].getStackForm(1);
        boolean matchedOld = RecipeMaps.assemblerRecipes.findRecipeQuery()
            .items(inputs)
            .fluids(solder)
            .voltage(TierEU.RECIPE_LV)
            .findAll()
            .anyMatch(
                recipe -> recipe.mOutputs.length == 1 && hasController(recipe.mOutputs[0], machine, aggregatorId));
        if (!matched || matchedOld) {
            throw new IllegalStateException("Aggregator assembly did not require the new borer controller");
        }
        Map<String, Object> verified = new LinkedHashMap<>();
        verified.put("oneToOneConversions", retiredIds.size());
        verified.put("craftingPositionsCheckedPerConversion", 9);
        verified.put("namedAndUpgradedControllerTagPreserved", true);
        verified.put("regularOldControllerOutputs", 0);
        verified.put("newBorerWorkbenchOutput", borer.getItemDamage());
        verified.put("newAggregatorAssemblerOutput", aggregatorId);
        return verified;
    }

    private static void verifyControllerConversion(ControllerRevision pair, List<?> crafts) {
        ItemStack old = GregTechAPI.METATILEENTITIES[pair.oldId()].getStackForm(1);
        Item item = old.getItem();
        long conversions = crafts.stream()
            .filter(
                raw -> raw instanceof GTShapelessRecipe recipe
                    && hasController(recipe.getRecipeOutput(), item, pair.newId())
                    && recipe.getInput()
                        .size() == 1
                    && recipe.getInput()
                        .get(0) instanceof ItemStack ingredient
                    && hasController(ingredient, item, pair.oldId()))
            .count();
        if (conversions != 1) throw new IllegalStateException("Expected one workbench conversion for " + pair);

        old.setStackDisplayName("Named GTSR test controller");
        NBTTagCompound tag = (NBTTagCompound) old.getTagCompound()
            .copy();
        tag.setBoolean("mMuffler", true);
        tag.setBoolean("mSteamConverter", true);
        tag.setByte("mColor", (byte) 4);
        old.setTagCompound((NBTTagCompound) tag.copy());
        old.stackSize = 3;
        ItemStack[] grid = new ItemStack[9];
        for (int slot = 0; slot < grid.length; slot++) {
            grid[slot] = old;
            ItemStack product = GTModHandler.getRecipeOutput(grid);
            if (!hasController(product, item, pair.newId()) || !tag.equals(product.getTagCompound())
                || old.stackSize != 3
                || !tag.equals(old.getTagCompound())) {
                throw new IllegalStateException(
                    "Wrong converted stack, NBT or input at workbench slot " + slot + " for " + pair);
            }
            grid[slot] = null;
        }
        ItemStack other = GTSRItemList.CrustSteamBorer.get(1);
        ItemStack multiple = GTModHandler.getRecipeOutput(old, other);
        if (hasController(multiple, item, pair.newId())) {
            throw new IllegalStateException("Conversion accepts an extra machine for " + pair);
        }
    }

    private static boolean hasController(ItemStack stack, Item item, int metadata) {
        return stack != null && stack.getItem() == item && stack.getItemDamage() == metadata && stack.stackSize == 1;
    }

    private static ItemStack transitionOre(OrePrefixes prefix, Materials material, int count) {
        ItemStack stack = GTOreDictUnificator.get(prefix, material, count);
        if (stack == null) throw new IllegalStateException("Missing controller recipe ingredient " + prefix + material);
        return stack;
    }

    // Stock GT5U .277 grids from RecipesMachinesMulti and MTERecipeLoader, before any legacy conversions.
    private static ItemStack[] controllerWorkbenchInputs(CenterModule module) {
        return switch (module) {
            case CRUSHER -> {
                ItemStack plate = GTOreDictUnificator.get(OrePrefixes.plate, Materials.Titanium, 1);
                ItemStack machine = ItemList.Machine_EV_Macerator.get(1);
                ItemStack circuit = GTOreDictUnificator.getFirstOre("circuitData", 1);
                yield new ItemStack[] { plate, machine, plate, machine, circuit, machine, plate, machine, plate };
            }
            case WASHER -> {
                ItemStack plate = MaterialsAlloy.LEAGRISIUM.getPlate(1);
                ItemStack talonite = MaterialsAlloy.TALONITE.getPlate(1);
                ItemStack circuit = GTOreDictUnificator.getFirstOre("circuitData", 1);
                yield new ItemStack[] { plate, plate, plate, talonite, circuit, talonite, plate,
                    ItemList.Machine_EV_OreWasher.get(1), plate };
            }
            case SIFTER -> {
                ItemStack plate = MaterialsAlloy.EGLIN_STEEL.getPlate(1);
                ItemStack cable = GTOreDictUnificator.get(OrePrefixes.cableGt04, Materials.Gold, 1);
                ItemStack circuit = GTOreDictUnificator.getFirstOre("circuitAdvanced", 1);
                yield new ItemStack[] { plate, circuit, plate, cable, ItemList.Machine_HV_Sifter.get(1), cable, plate,
                    circuit, plate };
            }
            case CENTRIFUGE -> {
                ItemStack circuit = GTOreDictUnificator.getFirstOre("circuitData", 1);
                ItemStack pipe = GTOreDictUnificator.get(OrePrefixes.pipeHuge, Materials.StainlessSteel, 1);
                ItemStack maraging = MaterialsAlloy.MARAGING250.getPlate(1);
                ItemStack inconel = MaterialsAlloy.INCONEL_792.getPlate(1);
                yield new ItemStack[] { circuit, pipe, circuit, maraging, ItemList.Machine_EV_Centrifuge.get(1),
                    maraging, inconel, ItemList.Casing_EV.get(1), inconel };
            }
            case ELECTROLYZER -> {
                ItemStack plate = MaterialsAlloy.STELLITE.getPlate(1);
                ItemStack hull = ItemList.Casing_IV.get(1);
                ItemStack circuit = GTOreDictUnificator.getFirstOre("circuitElite", 1);
                yield new ItemStack[] { plate, circuit, plate, hull, ItemList.Machine_IV_Electrolyzer.get(1), hull,
                    plate, MaterialsAlloy.STELLITE.getRotor(1), plate };
            }
            case THERMAL_CENTRIFUGE -> {
                ItemStack plate = GTOreDictUnificator.get(OrePrefixes.plate, Materials.RedSteel, 1);
                ItemStack rod = MaterialsAlloy.TALONITE.getRod(1);
                ItemStack circuit = GTOreDictUnificator.getFirstOre("circuitData", 1);
                yield new ItemStack[] { plate, circuit, plate, rod, ItemList.Machine_EV_ThermalCentrifuge.get(1), rod,
                    plate, MaterialsAlloy.TALONITE.getGear(1), plate };
            }
            default -> throw new IllegalArgumentException("No stock controller workbench fixture for " + module);
        };
    }

    private static final class CenterController {

        private final CenterModule module;
        private final ItemList current;
        private final MetaTileEntityIDs retired;

        private CenterController(CenterModule module, ItemList current, MetaTileEntityIDs retired) {
            this.module = module;
            this.current = current;
            this.retired = retired;
        }
    }

    private static BaseMetaTileEntity placeMachine(WorldServer world, Position position, ItemStack item,
        ForgeDirection facing) {
        BaseMetaTileEntity tile = (BaseMetaTileEntity) TestLabFixtures
            .machine(world, position.x, position.y, position.z, item.getItemDamage());
        tile.setFrontFacing(facing);
        return tile;
    }

    private static void placeBlock(WorldServer world, Position position, Block block, int metadata) {
        TestLabFixtures.track(world, position.x, position.y, position.z);
        world.setBlock(position.x, position.y, position.z, block, metadata, 2);
    }

    private static void power(BaseMetaTileEntity tile) {
        tile.attachCover(
            CoverRegistry.buildCover(ItemList.Cover_Wireless_Energy_Debug.get(1), ForgeDirection.UP, tile));
    }

    private static final class Position {

        private final int x;
        private final int y;
        private final int z;

        Position(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        Position offset(ExtendedFacing alignment, int a, int b, int c) {
            int[] relative = new int[3];
            alignment.getWorldOffset(new int[] { a, b, c }, relative);
            return new Position(x + relative[0], y + relative[1], z + relative[2]);
        }
    }

    private static final class NativeLine {

        private final RecipeAssemblyLine recipe;
        private final BaseMetaTileEntity controllerTile;
        private final MTEAssemblyLine controller;
        private final BaseMetaTileEntity output;
        private final BaseMetaTileEntity[] buses;
        private final BaseMetaTileEntity[] fluids;
        private final MTEHatchDataAccess data;

        NativeLine(WorldServer world, Position origin, RecipeAssemblyLine recipe) {
            this.recipe = recipe;
            controllerTile = placeMachine(
                world,
                origin,
                ItemList.Machine_Multi_Assemblyline.get(1),
                ForgeDirection.NORTH);
            controller = (MTEAssemblyLine) controllerTile.getMetaTileEntity();
            ExtendedFacing alignment = controller.getExtendedFacing();
            buses = new BaseMetaTileEntity[recipe.mInputs.length];
            fluids = new BaseMetaTileEntity[recipe.mFluidInputs.length];
            for (int i = 0; i < buses.length; i++) {
                placeBlock(world, origin.offset(alignment, i, -1, 1), GregTechAPI.sBlockCasings2, 0);
                if (i != 0) placeBlock(world, origin.offset(alignment, i, 0, 0), GregTechAPI.sBlockCasings3, 10);
                placeBlock(world, origin.offset(alignment, i, 0, 1), GregTechAPI.sBlockCasings2, 9);
                placeBlock(world, origin.offset(alignment, i, 0, 2), GregTechAPI.sBlockCasings3, 10);
                placeBlock(world, origin.offset(alignment, i, 1, 0), Blocks.glass, 0);
                placeBlock(world, origin.offset(alignment, i, 1, 1), GregTechAPI.sBlockCasings2, 5);
                placeBlock(world, origin.offset(alignment, i, 1, 2), Blocks.glass, 0);
                placeBlock(world, origin.offset(alignment, i, 2, 0), GregTechAPI.sBlockCasings2, 0);
                placeBlock(world, origin.offset(alignment, i, 2, 2), GregTechAPI.sBlockCasings2, 0);
                buses[i] = placeMachine(
                    world,
                    origin.offset(alignment, i, 2, 1),
                    ItemList.Hatch_Input_Bus_LuV.get(1),
                    ForgeDirection.DOWN);
            }
            for (int i = 0; i < fluids.length; i++) {
                fluids[i] = placeMachine(
                    world,
                    origin.offset(alignment, i, 2, 0),
                    ItemList.Hatch_Input_UHV.get(1),
                    ForgeDirection.DOWN);
            }
            output = placeMachine(
                world,
                origin.offset(alignment, buses.length - 1, 2, 0),
                ItemList.Hatch_Output_Bus_LV.get(1),
                ForgeDirection.DOWN);
            output.disableWorking();
            placeMachine(
                world,
                origin.offset(alignment, 0, 2, 2),
                ItemList.Hatch_Maintenance.get(1),
                ForgeDirection.DOWN);
            BaseMetaTileEntity dataTile = placeMachine(
                world,
                origin.offset(alignment, 1, 0, 2),
                ItemList.Hatch_DataAccess_EV.get(1),
                ForgeDirection.NORTH);
            data = (MTEHatchDataAccess) dataTile.getMetaTileEntity();
            BaseMetaTileEntity energy = placeMachine(
                world,
                origin.offset(alignment, 0, -1, 1),
                ItemList.Hatch_Energy_UHV.get(1),
                ForgeDirection.UP);
            power(energy);
            controller.fixAllIssues();
            if (!controller.checkStructure(true, controllerTile) || controller.mInputBusses.size() != buses.length
                || controller.mInputHatches.size() != fluids.length) {
                throw new IllegalStateException("Native assembly line failed to form for " + recipe.mOutput);
            }
            for (int i = 0; i < buses.length; i++) buses[i].setInventorySlotContents(0, recipe.mInputs[i].copy());
            for (int i = 0; i < fluids.length; i++) {
                FluidStack fluid = recipe.mFluidInputs[i].copy();
                MTEHatchInput hatch = (MTEHatchInput) fluids[i].getMetaTileEntity();
                if (hatch.fill(ForgeDirection.DOWN, fluid, true) != fluid.amount)
                    throw new IllegalStateException("Native input hatch refused fixture stock " + fluid);
            }
            controllerTile.enableWorking();
        }

        void assertDenied(String condition) {
            if (controller.mMaxProgresstime > 0 || hasProduct()) {
                throw new IllegalStateException("Assembly line ran " + condition + " for " + recipe.mOutput);
            }
            for (int i = 0; i < buses.length; i++) {
                ItemStack stock = buses[i].getStackInSlot(0);
                if (!TestLabResearchStartup.same(stock, recipe.mInputs[i])
                    || stock.stackSize != recipe.mInputs[i].stackSize)
                    throw new IllegalStateException("Assembly line removed item " + i + " " + condition);
            }
            for (int i = 0; i < fluids.length; i++) {
                FluidStack stock = fluids[i].getTankInfo(ForgeDirection.DOWN)[0].fluid;
                if (stock == null || stock.amount != recipe.mFluidInputs[i].amount
                    || !stock.isFluidEqual(recipe.mFluidInputs[i]))
                    throw new IllegalStateException("Assembly line removed fluid " + i + " " + condition);
            }
        }

        void install(ItemStack flash, boolean shouldAuthorize) {
            data.getInventoryHandler()
                .setStackInSlot(0, flash.copy());
            if (data.getAssemblyLineRecipes()
                .contains(recipe) != shouldAuthorize) {
                throw new IllegalStateException(
                    "Ordinary data access hatch authorization mismatch for " + recipe.mOutput);
            }
        }

        boolean hasProduct() {
            for (int i = 0; i < output.getSizeInventory(); i++) {
                ItemStack product = output.getStackInSlot(i);
                if (TestLabResearchStartup.same(product, recipe.mOutput)
                    && product.stackSize == recipe.mOutput.stackSize) return true;
            }
            return false;
        }

        void assertConsumedInputs() {
            for (BaseMetaTileEntity bus : buses) {
                ItemStack stock = bus.getStackInSlot(0);
                if (stock != null && stock.stackSize > 0)
                    throw new IllegalStateException("Native manufacturing left fixture item stock in an input bus");
            }
            for (BaseMetaTileEntity hatch : fluids) {
                FluidStack stock = hatch.getTankInfo(ForgeDirection.DOWN)[0].fluid;
                if (stock != null && stock.amount > 0)
                    throw new IllegalStateException("Native manufacturing left fixture fluid stock in an input hatch");
            }
        }
    }
}
