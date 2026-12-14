// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.items.CenterModuleItems;
import com.miaokatze.gtsr.common.machine.base.BoosterType;
import com.miaokatze.gtsr.common.machine.base.SteamGrade;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalInputME;
import com.miaokatze.gtsr.common.machine.orecenter.CenterFixtureGeometry;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;
import com.miaokatze.gtsr.common.machine.orecenter.CenterProcess;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;

import appeng.api.AEApi;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBusCompressed;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;
import gregtech.common.tileentities.machines.outputme.MTEHatchOutputBusME;
import gregtech.common.tileentities.machines.outputme.MTEHatchOutputME;
import tectech.thing.CustomItemList;

/** Native recipes, debit and whole-batch ME capacity boundaries, observed only on natural world ticks. */
final class TestLabCenterLongOutput implements TestLabTask {

    static final String ID = "ore_integration_center.long_output";
    static final int FIXTURE_CHUNK_WIDTH = 18;
    private static final int COILS = 70_000_000, GEMS = 3_000_000;
    private static final CenterModule[] MODULES = new CenterModule[36];
    static {
        for (int sector = 0; sector < 6; sector++)
            MODULES[sector * 6] = (sector & 1) == 0 ? CenterModule.PARALLEL : CenterModule.SPEED;
        MODULES[1] = CenterModule.CRUSHER;
        MODULES[2] = CenterModule.EXTRACTOR;
        MODULES[3] = CenterModule.LOGISTICS;
    }

    private final boolean restartCheckpoint;
    private final List<IGregTechTileEntity> energy = new ArrayList<>();
    private final Map<String, Long> expectedItems = new LinkedHashMap<>(), expectedFluids = new LinkedHashMap<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private List<int[]> footprint, ports;
    private int x, y, z, cursor, port, module, phase, since;
    private IGregTechTileEntity controller, bootstrapFluid, bootstrapOutput, bootstrapFluidOutput;
    private MTEMineralIntegrationCenter center;
    private MTEHatchInputBusCompressed bootstrapInput;
    private MTEHatchInputBusME input;
    private MTEHatchCriticalInputME ingredients;
    private MTEHatchInput steam;
    private MTEHatchOutputBusME output;
    private MTEHatchOutputME fluidOutput;
    private TestLabCenterMeNetwork network;
    private ItemStack coil, gem;
    private Fluid speed, parallel, steamType;
    private long sequence, totalEnergy, totalSteam;
    private long billedEnergy, billedSteam;
    private NBTTagCompound paid;

    TestLabCenterLongOutput() {
        this(false);
    }

    TestLabCenterLongOutput(boolean restartCheckpoint) {
        this.restartCheckpoint = restartCheckpoint;
    }

    public String id() {
        return ID;
    }

    public String displayName() {
        return "Native >int item/fluid batch and finite ME backpressure";
    }

    public int timeoutTicks() {
        return 12000;
    }

    public int fixtureChunkWidth() {
        return FIXTURE_CHUNK_WIDTH;
    }

    public void start(WorldServer world, int originX, int originY, int originZ) {
        require(world.provider instanceof TestLabWorldProvider, "Expected owned lab dimension");
        x = originX + 144;
        y = originY + 2;
        z = originZ + 128;
        footprint = CenterFixtureGeometry.fullPreset(MODULES);
        coil = ItemList.Casing_Coil_AwakenedDraconium.get(1);
        gem = GTOreDictUnificator.get(OrePrefixes.gem, Materials.Mercury, 1);
        require(coil != null && gem != null, "Required real GT recipe inputs are missing");
        GTRecipe itemRecipe = RecipeMaps.maceratorRecipes.findRecipeQuery()
            .items(coil.copy())
            .voltage(Long.MAX_VALUE)
            .find();
        GTRecipe fluidRecipe = RecipeMaps.fluidExtractionRecipes.findRecipeQuery()
            .items(gem.copy())
            .voltage(Long.MAX_VALUE)
            .find();
        require(itemRecipe != null && fluidRecipe != null, "Required real GT recipes are missing");
        require(
            itemRecipe.mInputs.length == 1 && itemRecipe.mInputs[0].stackSize == 1,
            "Coil recipe input ratio changed");
        for (int i = 0; i < itemRecipe.mOutputs.length; i++) {
            ItemStack stack = itemRecipe.mOutputs[i];
            if (stack == null || stack.stackSize <= 0) continue;
            require(itemRecipe.getOutputChance(i) == 10000, "Coil recipe must have deterministic outputs");
            expectedItems.merge(TestLabCenterSaturation.key(stack), (long) stack.stackSize * COILS, Long::sum);
        }
        require(
            fluidRecipe.mInputs.length == 1 && fluidRecipe.mInputs[0].stackSize == 1
                && fluidRecipe.mFluidOutputs.length == 1
                && fluidRecipe.mFluidOutputs[0].amount == 1000,
            "Mercury single recipe input/output ratio changed");
        for (FluidStack fluid : fluidRecipe.mFluidOutputs) expectedFluids.merge(
            fluid.getFluid()
                .getName(),
            (long) fluid.amount * GEMS,
            Long::sum);
        require(
            expectedItems.values()
                .stream()
                .anyMatch(amount -> amount > Integer.MAX_VALUE)
                && expectedFluids.values()
                    .stream()
                    .anyMatch(amount -> amount > Integer.MAX_VALUE),
            "The real recipes no longer exercise both long output boundaries");
        speed = BoosterType.resolveBoosterFluid(BoosterType.SPEED);
        parallel = BoosterType.resolveBoosterFluid(BoosterType.PARALLEL);
        steamType = SteamGrade.DENSE_SUPERCRITICAL_STEAM.resolveFluid();
    }

    public TestLabReport.Result tick(WorldServer world, int tick) {
        if (phase == 0) {
            int end = Math.min(footprint.size(), cursor + 2048);
            while (cursor < end) {
                int[] p = footprint.get(cursor++);
                TestLabFixtures.track(world, x + p[0], y + p[1], z + p[2]);
            }
            if (cursor < footprint.size()) return null;
            place(world);
            phase = 1;
        } else if (phase == 1) {
            if (!center.mMachine || center.terminalState()
                .getInteger("Sectors") != 63) return null;
            while (module < MODULES.length && MODULES[module] == null) module++;
            if (module < MODULES.length) {
                bootstrapInput.setInventorySlotContents(0, CenterModuleItems.stack(MODULES[module], 3));
                require(center.installModuleFromBus(module++), "Cannot install long-output fixture module");
            } else {
                expand(world);
                phase = 2;
                since = tick;
            }
        } else if (phase == 2 && tick - since >= 100 && center.mMachine && network.ready()) {
            require(center.setGraphs(Collections.singletonList(graph())), "Long-output graph was rejected");
            center.setBatchMode(true);
            network.supplyItem(coil, COILS);
            network.supplyItem(gem, GEMS);
            network.supplyFluid(speed, 1_000_000);
            network.supplyFluid(parallel, 1_000_000);
            replenish();
            totalEnergy = totalSteam = 0;
            sequence = center.batchSequence();
            block();
            controller.enableWorking();
            phase = 3;
            since = tick;
        } else if (phase == 3) {
            replenish();
            require(
                center.batchSequence() == sequence && network.inputItems()
                    .equals(expectedInput()),
                "Finite ME backpressure admitted or debited an unpaid batch");
            require(
                center.mOutputItems == null && center.mOutputFluids == null,
                "Unpaid blocked batch published GT output mirrors");
            if (tick - since < 200 || !nativeAdmissionBlocked()) return null;
            require(
                totalEnergy == 0 && totalSteam == 0
                    && network.inputFluids()
                        .getOrDefault(speed.getName(), 0L) == 1_000_000
                    && network.inputFluids()
                        .getOrDefault(parallel.getName(), 0L) == 1_000_000,
                "Unpaid output rejection consumed energy, steam or boost fluid");
            evidence.put("beforeAdmissionBlockedTicks", tick - since);
            evidence.put("beforeAdmissionInputUnchanged", true);
            evidence.put("actualNativeAdmissionOutputBlocked", true);
            phase = 4;
        } else if (phase == 4) {
            // Only fixture blockers exist at this stage; their native removal permits an actual admission.
            network.collectOutputStock();
            replenish();
            if (output.getProvider()
                .getCachedAmount() > 0
                || fluidOutput.getProvider()
                    .getCachedAmount() > 0)
                return null;
            network.collectOutputStock();
            phase = 5;
        } else if (phase == 5) {
            replenish();
            if (center.batchSequence() == sequence) return null;
            require(
                center.batchSequence() == sequence + 1 && network.inputItems()
                    .isEmpty(),
                "Native ME input did not debit the two complete real recipe supplies once");
            paid = snapshot();
            require(
                !paid.getBoolean("CenterDebugFluids") && !paid.getBoolean("CenterDebugEnergy"),
                "Long-output batch enabled a debug resource exemption");
            billedEnergy = paid.getLong("CenterEnergy");
            NBTTagCompound bill = center.operationStatus();
            require(bill.getInteger("SteamDensity") == 1_250, "Center dense steam discount must be 20%");
            billedSteam = (paid.getLong("CenterSteam") + 1_249) / 1_250;
            require(bill.getLong("SteamUnits") == billedSteam, "Published dense steam bill differs from the batch");
            require(
                paid.getInteger("CenterBatchRoots") == COILS + GEMS,
                "Fixture was split into smaller batches and did not exercise the required long products");
            require(
                items(center.mOutputItems).equals(expectedItems) && fluids(center.mOutputFluids).equals(expectedFluids),
                "GT mirrors differ from full real recipe long outputs");
            evidence.put("gtItemOutputSlices", center.mOutputItems.length);
            evidence.put("gtFluidOutputSlices", center.mOutputFluids.length);
            evidence.put("nativeItemDebits", expectedInput());
            block();
            phase = 6;
            since = tick;
        } else if (phase == 6) {
            replenish();
            require(
                center.batchSequence() == sequence + 1 && network.inputItems()
                    .isEmpty(),
                "Blocked paid batch consumed another recipe supply");
            require(
                items(center.mOutputItems).equals(expectedItems) && fluids(center.mOutputFluids).equals(expectedFluids),
                "Blocked paid batch lost some of its GT mirrors");
            require(
                !network.outputItems()
                    .containsKey(
                        expectedItems.keySet()
                            .iterator()
                            .next())
                    && !network.outputFluids()
                        .containsKey(
                            Materials.Mercury.getFluid(1)
                                .getFluid()
                                .getName()),
                "Paid products leaked into blocked finite output cells");
            if (tick - since < 400 || center.batchProgress() < center.maxProgresstime()) return null;
            evidence.put("afterPaymentBlockedTicks", tick - since);
            evidence.put("awaitingDeliveryWithFullMirrors", true);
            if (restartCheckpoint) return null;
            phase = 7;
        } else if (phase == 7) {
            // Drain the fixture blockers only. Keep all paid products for the final exact native receipt.
            network.collect(
                Collections.singletonMap(
                    TestLabCenterSaturation.key(new ItemStack(Items.stick)),
                    network.outputItems()
                        .getOrDefault(TestLabCenterSaturation.key(new ItemStack(Items.stick)), 0L)),
                Collections.singletonMap(
                    FluidRegistry.WATER.getName(),
                    network.outputFluids()
                        .getOrDefault(FluidRegistry.WATER.getName(), 0L)));
            replenish();
            if (output.getProvider()
                .getCachedAmount() > 0
                || fluidOutput.getProvider()
                    .getCachedAmount() > 0
                || !network.outputItems()
                    .equals(expectedItems)
                || !network.outputFluids()
                    .equals(expectedFluids))
                return null;
            network.verifyOutputCells();
            require(
                totalEnergy == billedEnergy && totalSteam == billedSteam,
                "Physical paid energy/steam differs from bill");
            phase = 8;
            since = tick;
        } else if (phase == 8) {
            require(
                center.batchSequence() == sequence + 1 && network.inputItems()
                    .isEmpty()
                    && network.outputItems()
                        .equals(expectedItems)
                    && network.outputFluids()
                        .equals(expectedFluids)
                    && output.getProvider()
                        .getCachedAmount() == 0
                    && fluidOutput.getProvider()
                        .getCachedAmount() == 0,
                "Paid long batch was delivered more than once");
            if (tick - since < 100) return null;
            verifyLedger();
            evidence.put("expectedNativeItemReceipt", expectedItems);
            evidence.put("actualNativeItemReceipt", network.outputItems());
            evidence.put("expectedNativeFluidReceipt", expectedFluids);
            evidence.put("actualNativeFluidReceipt", network.outputFluids());
            evidence.put("exactlyOnceObservedTicks", tick - since);
            evidence.put("physicalEU", totalEnergy);
            evidence.put("physicalSteamL", totalSteam);
            evidence.put("me", network.receipt());
            return new TestLabReport.Result(
                TestLabReport.Status.PASS,
                "Real >int item/fluid outputs paid once, blocked by finite ME capacity and delivered whole once",
                evidence);
        }
        return null;
    }

    private void place(WorldServer world) {
        ItemStack stack = GTSRItemList.OreIntegrationCenter.get(6);
        controller = TestLabFixtures.machine(world, x, y, z, stack.getItemDamage());
        controller.setFrontFacing(ForgeDirection.NORTH);
        controller.disableWorking();
        center = (MTEMineralIntegrationCenter) controller.getMetaTileEntity();
        ChannelDataAccessor.setChannelData(stack, "ore_center_sectors", 6);
        center.construct(stack, false);
        ports = CenterFixtureGeometry.towerPorts();
        for (int i = 0; i < 8; i++) energy.add(placePort(world, CustomItemList.eM_energyMulti64_UXV.get(1)));
        steam = (MTEHatchInput) placePort(world, GTSRItemList.OverpressureTurbineInputHatch.get(1)).getMetaTileEntity();
        bootstrapFluid = placePort(world, ItemList.Hatch_Input_MAX.get(1));
        bootstrapInput = (MTEHatchInputBusCompressed) placePort(world, ItemList.CompressedInputBusUXV.get(1))
            .getMetaTileEntity();
        bootstrapOutput = placePort(world, ItemList.CompressedOutputBusUXV.get(1));
        bootstrapFluidOutput = placePort(world, ItemList.Hatch_Output_MAX.get(1));
    }

    private void expand(WorldServer world) {
        input = (MTEHatchInputBusME) replace(
            world,
            bootstrapInput.getBaseMetaTileEntity(),
            ItemList.Hatch_Input_Bus_ME.get(1)).getMetaTileEntity();
        ingredients = (MTEHatchCriticalInputME) replace(world, bootstrapFluid, GTSRItemList.CriticalInputHatchME.get(1))
            .getMetaTileEntity();
        output = (MTEHatchOutputBusME) replace(world, bootstrapOutput, ItemList.Hatch_Output_Bus_ME.get(1))
            .getMetaTileEntity();
        fluidOutput = (MTEHatchOutputME) replace(world, bootstrapFluidOutput, ItemList.Hatch_Output_ME.get(1))
            .getMetaTileEntity();
        network = new TestLabCenterMeNetwork(world, x - 128, y, z - 100, expectedItems.size(), expectedFluids.size());
        input.setConnectsToAllSides(false);
        input.getBaseMetaTileEntity()
            .enableWorking();
        input.setSlotConfig(0, coil);
        input.setSlotConfig(1, gem);
        ingredients.setConnectsToAllSides(false);
        ingredients.getBaseMetaTileEntity()
            .enableWorking();
        ingredients.setSlotConfig(0, new FluidStack(speed, 1));
        ingredients.setSlotConfig(1, new FluidStack(parallel, 1));
        output.setConnectsToAllSides(false);
        fluidOutput.setConnectsToAllSides(false);
        output.setInventorySlotContents(
            0,
            AEApi.instance()
                .definitions()
                .items()
                .cellUniverse()
                .maybeStack(1)
                .get());
        fluidOutput.setInventorySlotContents(0, TestLabCenterMeNetwork.fluidCell(true));
        output.getProvider()
            .setCacheMode(false);
        fluidOutput.getProvider()
            .setCacheMode(false);
        // Exact physical capacity is required at both admission and delivery; disable GT's optional permissive check.
        output.getProvider()
            .setCheckMode(true);
        fluidOutput.getProvider()
            .setCheckMode(true);
        network.input(input);
        network.input(ingredients);
        network.output(output);
        network.output(fluidOutput);
    }

    private void block() {
        Map<String, Long> disks = network.blockOutput(new ItemStack(Items.stick), FluidRegistry.WATER);
        long itemSpace = output.getProvider()
            .getPhysicalSpace(),
            fluidSpace = fluidOutput.getProvider()
                .getPhysicalSpace();
        require(
            itemSpace > 0 && fluidSpace > 0 && itemSpace < Long.MAX_VALUE && fluidSpace < Long.MAX_VALUE,
            "Fixture needs real finite nonvoid ME cache capacity");
        output.getProvider()
            .addToCache(
                AEItemStack.create(new ItemStack(Items.stick))
                    .setStackSize(itemSpace));
        fluidOutput.getProvider()
            .addToCache(
                AEFluidStack.create(new FluidStack(FluidRegistry.WATER, 1))
                    .setStackSize(fluidSpace));
        require(
            output.getProvider()
                .getPhysicalSpace() == 0
                && fluidOutput.getProvider()
                    .getPhysicalSpace() == 0,
            "Actual ME output provider caches were not full");
        evidence.put(paid == null ? "beforeAdmissionNativeCapacity" : "afterPaymentNativeCapacity", disks);
    }

    private CenterGraph graph() {
        String coilRule = rule(coil), gemRule = rule(gem);
        return new CenterGraph(
            930001,
            "native-long-output",
            0,
            true,
            Arrays.asList(coilRule, gemRule),
            Arrays.asList(
                new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.BUS),
                new CenterGraph.Node(CenterProcess.FLUID_EXTRACTOR, CenterGraph.BUS)),
            Arrays.asList(new CenterGraph.EntryRoute(0, coilRule), new CenterGraph.EntryRoute(1, gemRule)),
            Collections.emptyList());
    }

    private static String rule(ItemStack item) {
        return "item:" + GameRegistry.findUniqueIdentifierFor(item.getItem()) + "@" + item.getItemDamage();
    }

    private Map<String, Long> expectedInput() {
        Map<String, Long> stock = new LinkedHashMap<>();
        stock.put(TestLabCenterSaturation.key(coil), (long) COILS);
        stock.put(TestLabCenterSaturation.key(gem), (long) GEMS);
        return stock;
    }

    private void replenish() {
        for (IGregTechTileEntity hatch : energy) {
            long charge = hatch.getEUCapacity() - hatch.getStoredEU();
            if (charge > 0) require(hatch.increaseStoredEnergyUnits(charge, false), "Energy fixture refill failed");
            totalEnergy += charge;
        }
        int amount = steam.getCapacity() - steam.getFluidAmount();
        if (amount > 0) require(
            steam.fill(ForgeDirection.UNKNOWN, new FluidStack(steamType, amount), true) == amount,
            "Steam fixture refill failed");
        totalSteam += amount;
    }

    private NBTTagCompound snapshot() {
        NBTTagCompound tag = new NBTTagCompound();
        center.saveNBTData(tag);
        return tag;
    }

    private boolean nativeAdmissionBlocked() {
        try {
            java.lang.reflect.Field lastBlocked = com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect
                .findField(MTEMineralIntegrationCenter.class, "lastOutputBlocked");
            if (lastBlocked.getBoolean(center)) return true;
            java.lang.reflect.Field admission = com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect
                .findField(MTEMineralIntegrationCenter.class, "admission");
            Object value = admission.get(center);
            if (value == null) return false;
            java.lang.reflect.Field blocked = com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect
                .findField(value.getClass(), "outputBlocked");
            return blocked.getBoolean(value);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot observe native unpaid output rejection", failure);
        }
    }

    private static Map<String, Long> items(ItemStack[] stacks) {
        Map<String, Long> result = new LinkedHashMap<>();
        if (stacks != null) for (ItemStack stack : stacks) {
            require(stack != null && stack.stackSize > 0, "Invalid native GT item output slice");
            result.merge(TestLabCenterSaturation.key(stack), (long) stack.stackSize, Long::sum);
        }
        return result;
    }

    private static Map<String, Long> fluids(FluidStack[] stacks) {
        Map<String, Long> result = new LinkedHashMap<>();
        if (stacks != null) for (FluidStack stack : stacks) {
            require(stack != null && stack.amount > 0, "Invalid native GT fluid output slice");
            result.merge(
                stack.getFluid()
                    .getName(),
                (long) stack.amount,
                Long::sum);
        }
        return result;
    }

    private void verifyLedger() {
        Map<String, Long> debits = new LinkedHashMap<>(), deliveries = new LinkedHashMap<>();
        NBTTagList ledger = center.terminalLedger();
        for (int i = 0; i < ledger.tagCount(); i++) {
            NBTTagCompound row = ledger.getCompoundTagAt(i);
            String key = TestLabCenterSaturation.key(ItemStack.loadItemStackFromNBT(row.getCompoundTag("Item")));
            if (row.getLong("C0") != 0) debits.put(key, row.getLong("C0"));
            if (row.getLong("C1") != 0) deliveries.put(key, row.getLong("C1"));
        }
        require(
            debits.equals(expectedInput()) && deliveries.equals(expectedItems),
            "Long debit/delivery ledger differs from native stocks");
    }

    boolean prepareRestartCheckpoint() {
        return restartCheckpoint && phase == 6 && evidence.containsKey("awaitingDeliveryWithFullMirrors");
    }

    boolean prepareRestartCheckpoint(int tick) {
        return prepareRestartCheckpoint();
    }

    IGregTechTileEntity restartController() {
        return controller;
    }

    TestLabCenterMeNetwork restartNetwork() {
        return network;
    }

    List<IGregTechTileEntity> restartPorts() {
        List<IGregTechTileEntity> result = new ArrayList<>(energy);
        result.add(steam.getBaseMetaTileEntity());
        result.add(input.getBaseMetaTileEntity());
        result.add(ingredients.getBaseMetaTileEntity());
        result.add(output.getBaseMetaTileEntity());
        result.add(fluidOutput.getBaseMetaTileEntity());
        return result;
    }

    List<int[]> restartStructurePositions() {
        List<int[]> result = new ArrayList<>();
        for (int[] p : footprint) result.add(new int[] { x + p[0], y + p[1], z + p[2] });
        return result;
    }

    NBTTagCompound restartWitness() {
        NBTTagCompound tag = checkpointJournal();
        tag.setTag("input", position(input.getBaseMetaTileEntity()));
        tag.setTag("ingredients", position(ingredients.getBaseMetaTileEntity()));
        tag.setTag("output", position(output.getBaseMetaTileEntity()));
        tag.setTag("fluidOutput", position(fluidOutput.getBaseMetaTileEntity()));
        Map<String, ItemStack> templates = new LinkedHashMap<>();
        for (ItemStack item : center.mOutputItems) templates.put(TestLabCenterSaturation.key(item), item);
        NBTTagList itemTotals = new NBTTagList();
        for (Map.Entry<String, Long> entry : expectedItems.entrySet()) {
            ItemStack identity = templates.get(entry.getKey())
                .copy();
            identity.stackSize = 1;
            NBTTagCompound row = identity.writeToNBT(new NBTTagCompound());
            row.setLong("CenterQuantity", entry.getValue());
            itemTotals.appendTag(row);
            if (entry.getValue() > Integer.MAX_VALUE) {
                tag.setLong("expectedItems", entry.getValue());
                tag.setTag("product", identity.writeToNBT(new NBTTagCompound()));
            }
        }
        tag.setTag("expectedItemTotals", itemTotals);
        NBTTagList fluidTotals = new NBTTagList();
        for (FluidStack fluid : center.mOutputFluids) {
            String key = fluid.getFluid()
                .getName();
            if (!expectedFluids.containsKey(key)) continue;
            boolean duplicate = false;
            for (int i = 0; i < fluidTotals.tagCount(); i++) if (fluidTotals.getCompoundTagAt(i)
                .getString("FluidName")
                .equals(key)) duplicate = true;
            if (duplicate) continue;
            FluidStack identity = fluid.copy();
            identity.amount = 1;
            NBTTagCompound row = identity.writeToNBT(new NBTTagCompound());
            row.setLong("CenterQuantity", expectedFluids.get(key));
            fluidTotals.appendTag(row);
            if (expectedFluids.get(key) > Integer.MAX_VALUE) {
                tag.setLong("expectedFluids", expectedFluids.get(key));
                tag.setTag("fluid", identity.writeToNBT(new NBTTagCompound()));
            }
        }
        tag.setTag("expectedFluidTotals", fluidTotals);
        return tag;
    }

    private static NBTTagCompound position(IGregTechTileEntity tile) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("x", tile.getXCoord());
        tag.setInteger("y", tile.getYCoord());
        tag.setInteger("z", tile.getZCoord());
        return tag;
    }

    NBTTagCompound checkpointJournal() {
        require(prepareRestartCheckpoint(), "Long-output paid checkpoint is not ready");
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("network", network.locationWitness());
        tag.setLong("sequence", sequence + 1);
        tag.setTag("paid", snapshot());
        tag.setLong("physicalEU", totalEnergy);
        tag.setLong("physicalSteamL", totalSteam);
        return tag;
    }

    private IGregTechTileEntity placePort(WorldServer world, ItemStack stack) {
        require(port < ports.size(), "No legal center port left");
        int[] p = ports.get(port++);
        return TestLabFixtures.machine(world, x + p[0], y + p[1], z + p[2], stack.getItemDamage());
    }

    private IGregTechTileEntity replace(WorldServer world, IGregTechTileEntity prior, ItemStack stack) {
        int px = prior.getXCoord(), py = prior.getYCoord(), pz = prior.getZCoord();
        world.setBlockToAir(px, py, pz);
        return TestLabFixtures.machine(world, px, py, pz, stack.getItemDamage());
    }

    public void stop(WorldServer world) {
        if (network != null) network.stop();
    }

    public String debug(WorldServer world) {
        return "long-output phase=" + phase
            + ",sequence="
            + (center == null ? -1 : center.batchSequence())
            + ",formed="
            + (center != null && center.mMachine)
            + (center == null ? "" : ",status=" + center.operationStatus());
    }
}
