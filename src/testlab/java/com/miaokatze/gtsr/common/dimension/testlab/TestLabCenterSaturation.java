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

import net.minecraft.item.Item;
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
import com.miaokatze.gtsr.common.machine.orecenter.CenterFixtureGeometry.SaturationLoad;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;
import com.miaokatze.gtsr.common.machine.orecenter.CenterPlanner;
import com.miaokatze.gtsr.common.machine.orecenter.CenterPresets;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;
import com.miaokatze.gtsr.main.GTSteamReborn;

import appeng.api.AEApi;
import gregtech.api.enums.ItemList;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBusCompressed;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;
import gregtech.common.tileentities.machines.MTEHatchInputME;
import gregtech.common.tileentities.machines.outputme.MTEHatchOutputBusME;
import gregtech.common.tileentities.machines.outputme.MTEHatchOutputME;
import tectech.thing.CustomItemList;

/** Saturate the first shipped graph on native physical hatches, with a full next batch already stocked. */
final class TestLabCenterSaturation implements TestLabTask {

    static final String ID = "perf.ore_integration_center.saturation";
    static final String PREPARE_ID = ID + ".prepare";
    static final String COLD_ID = ID + ".cold";
    private static final int VARIETIES = 256, FULL_CYCLES = 25, OFFER_PER_ORE = 390625;
    private static final long OFFERED_ROOTS = (long) VARIETIES * OFFER_PER_ORE;
    private static final CenterModule[] MODULES = TestLabCenterPresetLoad.MODULES.clone();
    static {
        for (int sector = 0; sector < 6; sector++)
            MODULES[sector * 6] = (sector & 1) == 0 ? CenterModule.PARALLEL : CenterModule.SPEED;
    }

    private final IGregTechTileEntity[] observed = new IGregTechTileEntity[1];
    private final List<MTEHatchInputBusME> inputs = new ArrayList<>();
    private final List<IGregTechTileEntity> energy = new ArrayList<>();
    private final Map<Fluid, Long> supplyTargets = new LinkedHashMap<>();
    private final List<Map<String, Long>> batchItemOutputs = new ArrayList<>(), batchFluidOutputs = new ArrayList<>();
    private final List<Map<String, Object>> batches = new ArrayList<>();
    private final Map<String, Object> activeProgressEvidence = new LinkedHashMap<>();
    private final Map<String, Long> delivered = new LinkedHashMap<>();
    private final Map<String, Long> accepted = new LinkedHashMap<>(), previousStock = new LinkedHashMap<>();
    private final Map<String, Long> finalUnusedStock = new LinkedHashMap<>();
    private final String taskId;
    private final boolean prepareOnly, coldOnly;
    private final int cycles;
    private List<int[]> footprint, ports;
    private List<ItemStack> ores;
    private IGregTechTileEntity controller;
    private MTEHatchInput steam;
    private MTEHatchInputBusCompressed bootstrapInput;
    private IGregTechTileEntity bootstrapFluid, bootstrapOutput, bootstrapFluidOutput;
    private MTEHatchCriticalInputME ingredients;
    private MTEHatchInputME nativeFluidProbe;
    private MTEHatchOutputBusME output;
    private MTEHatchOutputME fluidOutput;
    private TestLabCenterMeNetwork network;
    private Fluid steamType, speedType, parallelType;
    private MTEMineralIntegrationCenter center;
    private CenterGraph graph;
    private boolean multiAmp;
    private final Map<String, Map<String, Object>> calibration = new LinkedHashMap<>();
    private TestLabCenterTickSamples timing;
    private NBTTagCompound preparation;
    private int expectedParallelLimit;
    private int x, y, z, cursor, port, phase, module, phaseSince, started, finished, warmEnd;
    private long lastSequence, realEnergy, expectedEnergy, expectedSteam, expectedSpeed, expectedParallel,
        expectedWater;
    private long realSteam, realSpeed, realParallel, realWater, expectedSteamWork;
    private long totalRoots, warmRoots, firstWindowTick, coldEndTick, lastWindowTick;
    private long firstNetworkDeliveryWorldTick, maxItemOutputCache, maxFluidOutputCache;
    private long requiredItemOutputCache, requiredFluidOutputCache;
    private int firstNetworkDeliveryTick;
    private int requestTick, firstAcceptedTick, activeProgressSamples;
    private boolean observedActiveProgress, completed;
    private TestLabReport.Result scoredResult;
    private TestLabCenterMeDebitComparison debitComparison;

    TestLabCenterSaturation() {
        this(ID);
    }

    TestLabCenterSaturation(String taskId) {
        this.taskId = taskId;
        prepareOnly = PREPARE_ID.equals(taskId);
        coldOnly = COLD_ID.equals(taskId);
        cycles = coldOnly ? 1 : FULL_CYCLES;
    }

    @Override
    public String id() {
        return taskId;
    }

    @Override
    public String displayName() {
        if (prepareOnly) return "Unscored mixed-ore sizing receipt for a fresh saturation JVM";
        if (coldOnly) return "Cold first batch of 256 native ores on the saturation station";
        return "Cold first batch and 24 warm saturated batches of 256 native ores";
    }

    @Override
    public int timeoutTicks() {
        return 10000;
    }

    @Override
    public int fixtureChunkWidth() {
        return 18;
    }

    @Override
    public void start(WorldServer world, int originX, int originY, int originZ) throws java.io.IOException {
        require(world.provider instanceof TestLabWorldProvider, "Expected owned lab dimension");
        x = originX + 144;
        y = originY + 2;
        z = originZ + 128;
        footprint = CenterFixtureGeometry.fullPreset(MODULES);
        var preset = CenterPresets.all()
            .get(0);
        require(preset.id.equals("ore-mpmc") && preset.nodeCount() == 5, "First preset changed");
        // This case has always run the primary chain only. The centrifuge handoff would also consume nitric acid.
        graph = preset.graph(preset.name);
        require(graph.nodes.size() == 4, "Saturation primary chain changed");
        if (!prepareOnly) {
            preparation = TestLabCenterSaturationPreparation.read(world, graph);
            multiAmp = preparation.getBoolean("MultiAmp");
        }
        timing = new TestLabCenterTickSamples(world, observed);
        timing.start();
    }

    @Override
    public TestLabReport.Result tick(WorldServer world, int tick) {
        if (phase == 0) {
            int end = Math.min(footprint.size(), cursor + 2048);
            while (cursor < end) {
                int[] p = footprint.get(cursor++);
                TestLabFixtures.track(world, x + p[0], y + p[1], z + p[2]);
            }
            if (cursor != footprint.size()) return null;
            place(world);
            phase = 1;
        } else if (phase == 1) {
            if (!center.mMachine || center.terminalState()
                .getInteger("Sectors") != 63) return null;
            while (module < MODULES.length && MODULES[module] == null) module++;
            if (module < MODULES.length) {
                bootstrapInput.setInventorySlotContents(0, CenterModuleItems.stack(MODULES[module], 3));
                require(center.installModuleFromBus(module++), "Cannot install saturation module");
            } else {
                phase = 2;
                phaseSince = tick;
            }
        } else if (phase == 2 && tick - phaseSince >= 120) {
            if (!center.mMachine) return null;
            require(center.setGraphs(Collections.singletonList(graph)), "Preset rejected by live controller");
            if (prepareOnly) {
                if (ores == null) {
                    ores = CenterFixtureGeometry.presetFeed(graph, VARIETIES, center.getMaxInputVoltage());
                    // Reproduce the previous detached preview with its original queue, steam and voltage settings.
                    calibrate(true, "preview");
                }
                String key = multiAmp ? "primaryMultiAmp" : "primaryStandard";
                SaturationLoad load = calibrate(false, key);
                if (load == null) {
                    if (multiAmp || !Boolean.TRUE.equals(
                        calibration.get(key)
                            .get("energyBlocked")))
                        throw new IllegalStateException("Native preparation failed at 100M roots: " + calibration);
                    // Change only the native amperage after a measured power rejection, keeping all four ports.
                    multiAmp = true;
                    for (int i = 0; i < energy.size(); i++)
                        energy.set(i, replacePort(world, energy.get(i), energyPort()));
                    phaseSince = tick;
                    return null;
                }
                try {
                    TestLabCenterSaturationPreparation.write(world, graph, ores, load, multiAmp);
                } catch (java.io.IOException failure) {
                    throw new IllegalStateException("Cannot write saturation sizing receipt", failure);
                }
                Map<String, Object> receipt = new LinkedHashMap<>();
                receipt.put(
                    "receipt",
                    TestLabCenterSaturationPreparation.file(world)
                        .getAbsolutePath());
                receipt.put("calibration", calibration);
                receipt.put("presetScope", "PRIMARY_CHAIN_ONLY");
                receipt.put("multiAmp", multiAmp);
                receipt.put("scope", "PREPARATION_ONLY");
                receipt.put("performanceScored", false);
                receipt.put("freshJvmRequired", true);
                receipt.put("roots", load.batch.roots);
                receipt.put("acceptedOreIdentities", ores.size());
                receipt.put("parallel", load.batch.parallel);
                receipt.put("capacity", load.batch.capacity);
                receipt.put("recipeTicks", load.batch.ticks);
                receipt.put("weightedTicks", load.batch.weightedTicks);
                receipt.put("executions", load.executions);
                List<Map<String, Object>> ingredients = new ArrayList<>();
                for (FluidStack fluid : load.batch.consumedFluids) {
                    Map<String, Object> ingredient = new LinkedHashMap<>();
                    ingredient.put(
                        "fluid",
                        fluid.getFluid()
                            .getName());
                    ingredient.put("litres", fluid.amount);
                    ingredients.add(ingredient);
                }
                receipt.put("ingredients", ingredients);
                receipt.put("physicalSizingMargin", 1.25);
                return new TestLabReport.Result(
                    TestLabReport.Status.PASS,
                    "Sizing receipt prepared; restart JVM before scored saturation",
                    receipt);
            }
            ores = new ArrayList<>();
            NBTTagList savedOres = preparation.getTagList("Ores", 10);
            for (int i = 0; i < savedOres.tagCount(); i++) {
                ItemStack ore = ItemStack.loadItemStackFromNBT(savedOres.getCompoundTagAt(i));
                require(ore != null, "Preparation ore identity is no longer registered");
                ores.add(ore);
            }
            require(
                ores.size() == VARIETIES && preparation.getInteger("OfferedPerOre") == OFFER_PER_ORE,
                "Preparation must offer exactly 256 distinct ores and 100M roots");
            steamType = SteamGrade.DENSE_SUPERCRITICAL_STEAM.resolveFluid();
            speedType = BoosterType.resolveBoosterFluid(BoosterType.SPEED);
            parallelType = BoosterType.resolveBoosterFluid(BoosterType.PARALLEL);
            expectedParallelLimit = CenterFixtureGeometry
                .saturationParallel(MODULES, center.maxEnergyHatchEuPerTick(), center.getMaxInputEu());
            expandPorts(world);
            phase = 3;
            phaseSince = tick;
        } else if (phase == 3 && tick - phaseSince >= 60) {
            if (!network.ready() || !center.mMachine) return null;
            verifyNativeFluidDebit();
            require(
                output.getProvider()
                    .getCacheCapacity() >= requiredItemOutputCache
                    && fluidOutput.getProvider()
                        .getCacheCapacity() >= requiredFluidOutputCache
                    && output.getProvider()
                        .getCacheCapacity() < Long.MAX_VALUE
                    && fluidOutput.getProvider()
                        .getCacheCapacity() < Long.MAX_VALUE,
                "Native finite ME output cache cells must cover at least two prepared batches");
            replenish();
            realEnergy = realSteam = realSpeed = realParallel = realWater = 0;
            stock();
            require(center.supportsBatchMode() && !center.isBatchModeEnabled(), "Invalid native batch default");
            center.setBatchMode(true);
            var actor = net.minecraftforge.common.util.FakePlayerFactory
                .get(world, new com.mojang.authlib.GameProfile(TestLabFixtures.OWNER, "[GTSR Test Lab]"));
            actor.setPosition(x + .5, y + .5, z + .5);
            center.configureQueue(actor, true);
            require(
                center.operationStatus()
                    .getBoolean("QueueMode"),
                "Native queue mode was not enabled");
            lastSequence = center.batchSequence();
            requestTick = tick;
            firstWindowTick = world.getTotalWorldTime() + 1;
            timing.beginWindow(1, timeoutTicks());
            controller.enableWorking();
            phase = 4;
            phaseSince = tick;
        } else if (phase == 4) {
            if (completed) {
                scoredResult = report(tick);
                timing.stop();
                if (coldOnly) return scoredResult;
                try {
                    debitComparison = new TestLabCenterMeDebitComparison(center, inputs, ores, network, OFFER_PER_ORE);
                } catch (RuntimeException failure) {
                    Map<String, Object> diagnostic = new LinkedHashMap<>();
                    diagnostic.put("scope", "DIAGNOSTIC_NATIVE_COMPARISON");
                    diagnostic.put("status", "FAIL");
                    diagnostic.put("initializationFailure", failure.toString());
                    return withDebitComparison(diagnostic);
                }
                phase = 5;
                return null;
            }
            observeActiveProgress();
            replenish();
            settle(tick);
            if (center.batchSequence() != lastSequence) beginBatch(tick);
            if (finished == cycles) {
                controller.disableWorking();
                lastWindowTick = world.getTotalWorldTime();
                completed = true;
                return null;
            }
            require(tick - phaseSince < 1200, "Saturation stalled, phase=" + debug(world));
        } else if (phase == 5) {
            Map<String, Object> diagnostic = debitComparison.tick();
            if (diagnostic != null) return withDebitComparison(diagnostic);
        }
        return null;
    }

    private TestLabReport.Result withDebitComparison(Map<String, Object> diagnostic) {
        Map<String, Object> details = new LinkedHashMap<>(scoredResult.details);
        details.put("scoredBusinessResult", scoredResult.status.name());
        details.put("nativeMeDebitComparison", diagnostic);
        boolean diagnosticPassed = "PASS".equals(diagnostic.get("status"));
        return new TestLabReport.Result(
            diagnosticPassed ? scoredResult.status : TestLabReport.Status.FAIL,
            diagnosticPassed ? scoredResult.detail
                : "Scored 25-batch result retained; native ME debit comparison failed",
            details);
    }

    private SaturationLoad calibrate(boolean preview, String key) {
        Map<String, Object> diagnostic = new LinkedHashMap<>();
        calibration.put(key, diagnostic);
        SaturationLoad result = CenterFixtureGeometry.calibrateSaturation(
            graph,
            ores,
            MODULES,
            preview ? center.getMaxInputVoltage() : center.maxEnergyHatchEuPerTick(),
            center.getMaxInputEu(),
            preview,
            diagnostic);
        GTSteamReborn.LOG.info("Saturation preparation {} {}", key, diagnostic);
        return result;
    }

    private ItemStack energyPort() {
        return multiAmp ? CustomItemList.eM_energyMulti64_UXV.get(1) : ItemList.Hatch_Energy_UXV.get(1);
    }

    private void place(WorldServer world) {
        ItemStack stack = GTSRItemList.OreIntegrationCenter.get(6);
        controller = TestLabFixtures.machine(world, x, y, z, stack.getItemDamage());
        controller.setFrontFacing(ForgeDirection.NORTH);
        controller.disableWorking();
        observed[0] = controller;
        center = (MTEMineralIntegrationCenter) controller.getMetaTileEntity();
        ChannelDataAccessor.setChannelData(stack, "ore_center_sectors", 6);
        center.construct(stack, false);
        ports = CenterFixtureGeometry.towerPorts();
        for (int i = 0; i < 4; i++) energy.add(placePort(world, energyPort()));
        steam = (MTEHatchInput) placePort(world, GTSRItemList.OverpressureTurbineInputHatch.get(1)).getMetaTileEntity();
        bootstrapFluid = placePort(world, ItemList.Hatch_Input_MAX.get(1));
        bootstrapInput = (MTEHatchInputBusCompressed) placePort(world, ItemList.CompressedInputBusUXV.get(1))
            .getMetaTileEntity();
        bootstrapOutput = placePort(world, ItemList.CompressedOutputBusUXV.get(1));
        bootstrapFluidOutput = placePort(world, ItemList.Hatch_Output_MAX.get(1));
    }

    private void expandPorts(WorldServer world) {
        Map<Fluid, Long> consumption = new LinkedHashMap<>();
        NBTTagList savedFluids = preparation.getTagList("Fluids", 10);
        for (int i = 0; i < savedFluids.tagCount(); i++) {
            FluidStack spent = FluidStack.loadFluidStackFromNBT(savedFluids.getCompoundTagAt(i));
            require(spent != null, "Preparation ingredient disappeared");
            consumption.merge(spent.getFluid(), (long) spent.amount, Long::sum);
        }
        for (var spent : consumption.entrySet()) {
            require(
                spent.getKey() == FluidRegistry.WATER || spent.getKey() == speedType || spent.getKey() == parallelType,
                "Unexpected calibration ingredient");
            if (spent.getKey() == FluidRegistry.WATER) expectedWater = spent.getValue() * cycles;
            supplyTargets.put(spent.getKey(), spent.getValue() + (spent.getValue() + 3) / 4);
        }
        int itemTypes = preparation.getTagList("Outputs", 10)
            .tagCount();
        int fluidTypes = preparation.getTagList("OutputFluids", 10)
            .tagCount();
        network = new TestLabCenterMeNetwork(world, x - 128, y, z - 100, itemTypes, fluidTypes);
        IGregTechTileEntity firstInput = replacePort(
            world,
            bootstrapInput.getBaseMetaTileEntity(),
            ItemList.Hatch_Input_Bus_ME.get(1));
        inputs.add((MTEHatchInputBusME) firstInput.getMetaTileEntity());
        for (int i = 1; i < 16; i++)
            inputs.add((MTEHatchInputBusME) placePort(world, ItemList.Hatch_Input_Bus_ME.get(1)).getMetaTileEntity());
        ingredients = (MTEHatchCriticalInputME) replacePort(
            world,
            bootstrapFluid,
            GTSRItemList.CriticalInputHatchME.get(1)).getMetaTileEntity();
        output = (MTEHatchOutputBusME) replacePort(world, bootstrapOutput, ItemList.Hatch_Output_Bus_ME.get(1))
            .getMetaTileEntity();
        fluidOutput = (MTEHatchOutputME) replacePort(world, bootstrapFluidOutput, ItemList.Hatch_Output_ME.get(1))
            .getMetaTileEntity();
        int placed = 0;
        for (MTEHatchInputBusME bus : inputs) {
            require(bus.getClass() == MTEHatchInputBusME.class, "Expected exact native ME storage input bus");
            bus.getBaseMetaTileEntity()
                .enableWorking();
            bus.setConnectsToAllSides(false);
            for (int slot = 0; slot < MTEHatchInputBusME.SLOT_COUNT; slot++)
                bus.setSlotConfig(slot, ores.get(placed++));
            network.input(bus);
        }
        require(
            placed == VARIETIES && ingredients.getClass() == MTEHatchCriticalInputME.class
                && output.getClass() == MTEHatchOutputBusME.class
                && fluidOutput.getClass() == MTEHatchOutputME.class,
            "ME saturation requires native item and output ports and the exact critical long fluid input");
        ingredients.getBaseMetaTileEntity()
            .enableWorking();
        ingredients.setConnectsToAllSides(false);
        ingredients.setSlotConfig(0, new FluidStack(FluidRegistry.WATER, 1));
        ingredients.setSlotConfig(1, new FluidStack(speedType, 1));
        ingredients.setSlotConfig(2, new FluidStack(parallelType, 1));
        nativeFluidProbe = (MTEHatchInputME) TestLabFixtures
            .machine(
                world,
                x - 128,
                y,
                z - 96,
                ItemList.Hatch_Input_ME.get(1)
                    .getItemDamage())
            .getMetaTileEntity();
        nativeFluidProbe.getBaseMetaTileEntity()
            .enableWorking();
        nativeFluidProbe.setConnectsToAllSides(false);
        nativeFluidProbe.setSlotConfig(0, new FluidStack(FluidRegistry.WATER, 1));
        network.input(nativeFluidProbe);
        output.setConnectsToAllSides(false);
        fluidOutput.setConnectsToAllSides(false);
        // Native inventory setters notify each provider; the cells expand the hatch cache, not the resource supply.
        output.setInventorySlotContents(
            0,
            AEApi.instance()
                .definitions()
                .items()
                .cellUniverse()
                .maybeStack(1)
                .get());
        fluidOutput.setInventorySlotContents(0, TestLabCenterMeNetwork.fluidCell(true));
        NBTTagList preparedItems = preparation.getTagList("Outputs", 10);
        for (int i = 0; i < preparedItems.tagCount(); i++)
            requiredItemOutputCache += 2L * preparedItems.getCompoundTagAt(i)
                .getInteger("Quantity");
        NBTTagList preparedFluids = preparation.getTagList("OutputFluids", 10);
        for (int i = 0; i < preparedFluids.tagCount(); i++) {
            FluidStack fluid = FluidStack.loadFluidStackFromNBT(preparedFluids.getCompoundTagAt(i));
            require(fluid != null, "Preparation output fluid disappeared");
            requiredFluidOutputCache += 2L * fluid.amount;
        }
        output.getProvider()
            .setCacheMode(false);
        fluidOutput.getProvider()
            .setCacheMode(false);
        network.input(ingredients);
        network.output(output);
        network.output(fluidOutput);
        require(port == 24 && port <= 64, "ME saturation must use 24 total machine hatches within the 64-hatch cap");
    }

    private void verifyNativeFluidDebit() {
        require(nativeFluidProbe.getClass() == MTEHatchInputME.class, "Expected exact native probe hatch");
        network.supplyFluid(FluidRegistry.WATER, 2350);
        try {
            String packageName = MTEMineralIntegrationCenter.class.getPackage()
                .getName();
            Class<?> access = Class.forName(packageName + ".CenterMeInputs");
            var discover = com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect
                .method(access, "fluids", List.class);
            List<?> sources = (List<?>) discover.invoke(null, Collections.singletonList(nativeFluidProbe));
            require(sources.size() == 1, "Expected one exact native water source");
            Object source = sources.get(0);
            var amount = source.getClass()
                .getDeclaredMethod("amount", long.class);
            var take = source.getClass()
                .getDeclaredMethod("take", long.class);
            amount.setAccessible(true);
            take.setAccessible(true);
            require(
                (long) amount.invoke(source, 2351L) == 2350 && (long) amount.invoke(source, 2000L) == 2000,
                "Native fluid quote lost actual stock or request bound");
            require(
                (long) take.invoke(source, 1050L) == 1050 && (long) amount.invoke(source, 2351L) == 1300,
                "Native partial take did not reach the actual ME cell");
            require(
                (long) take.invoke(source, 1300L) == 1300 && (long) amount.invoke(source, 2351L) == 0,
                "Native fluid probe left a residual supply");
            network.verifyInputCells();
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot observe the production native fluid source", failure);
        }
    }

    private IGregTechTileEntity replacePort(WorldServer world, IGregTechTileEntity previous, ItemStack stack) {
        int px = previous.getXCoord(), py = previous.getYCoord(), pz = previous.getZCoord();
        world.setBlockToAir(px, py, pz);
        return TestLabFixtures.machine(world, px, py, pz, stack.getItemDamage());
    }

    private IGregTechTileEntity placePort(WorldServer world, ItemStack stack) {
        require(port < ports.size(), "No legal tower ports left");
        int[] p = ports.get(port++);
        return TestLabFixtures.machine(world, x + p[0], y + p[1], z + p[2], stack.getItemDamage());
    }

    private void stock() {
        for (ItemStack ore : ores) network.supplyItem(ore, OFFER_PER_ORE);
        previousStock.clear();
        for (ItemStack ore : ores) previousStock.put(key(ore), (long) OFFER_PER_ORE);
        require(inputStock().equals(previousStock), "Actual ME storage does not contain all 256 complete ore supplies");
        network.verifyInputCells();
    }

    private Map<String, Long> inputStock() {
        return network.inputItems();
    }

    private void observeActiveProgress() {
        NBTTagCompound status = center.operationStatus();
        require(
            !status.hasKey("WorkStage") && !status.hasKey("Preprocessing") && !status.hasKey("PreparationElapsed"),
            "Single-tick operationStatus still exposes removed 10t preprocessing keys");
        if (!status.getBoolean("Active")) return;
        int duration = status.getInteger("Duration");
        if (duration <= 0) return;
        activeProgressSamples++;
        require(controller.isActive(), "Active status disagrees with native controller active flag");
        require(
            "RUNNING".equals(status.getString("IdleReason")),
            "Active batch did not report IdleReason=RUNNING: " + status.getString("IdleReason"));
        require(
            center.maxProgresstime() == duration && center.getProgresstime() == center.batchProgress(),
            "Real-time progress mirror disagrees with batch duration/progress");
        if (!observedActiveProgress) {
            activeProgressEvidence.put(
                "worldTick",
                controller.getWorld()
                    .getTotalWorldTime());
            activeProgressEvidence.put("active", true);
            activeProgressEvidence.put("idleReason", status.getString("IdleReason"));
            activeProgressEvidence.put("duration", duration);
            activeProgressEvidence.put("progress", center.getProgresstime());
            observedActiveProgress = true;
        }
    }

    private void beginBatch(int tick) {
        require(center.batchSequence() == lastSequence + 1 && started < cycles, "Skipped or excess batch admission");
        lastSequence++;
        started++;
        Map<String, Long> residueByOre = inputStock(), batchDebits = new LinkedHashMap<>();
        long roots = 0;
        for (var stock : previousStock.entrySet()) {
            long debit = stock.getValue() - residueByOre.getOrDefault(stock.getKey(), 0L);
            require(
                debit == OFFER_PER_ORE,
                "Saturated batch did not fully debit a native ore identity: " + stock.getKey() + "=" + debit);
            roots += debit;
            batchDebits.put(stock.getKey(), debit);
            accepted.merge(stock.getKey(), debit, Long::sum);
        }
        NBTTagCompound batch = new NBTTagCompound();
        center.saveNBTData(batch);
        require(batch.getBoolean("batchMode"), "Native batch setting did not persist in the controller journal");
        require(
            !batch.getBoolean("CenterDebugFluids") && !batch.getBoolean("CenterDebugEnergy"),
            "Saturation must use real fluid and energy payments");
        int parallelLimit = batch.getInteger("CenterTotalParallel"), capacity = batch.getInteger("CenterBatchCapacity");
        require(
            parallelLimit == expectedParallelLimit && roots == batch.getInteger("CenterBatchRoots"),
            "Actual physical roots or parallel width differ from production journal");
        require(
            roots > parallelLimit && roots <= capacity && roots >= capacity * .98,
            "Batch did not saturate its actual combined capacity: roots=" + roots
                + "/"
                + capacity
                + "; P="
                + parallelLimit);
        require(roots == OFFERED_ROOTS && capacity == OFFERED_ROOTS, "Expected the full 100M-root batch ceiling");
        require(
            batch.getInteger("CenterBaseWorkTicks") == 200 && center.maxProgresstime() == 134
                && batch.getInteger("CenterBatchModifier") == 200,
            "Combined recipe did not keep the 200-work-tick window while accelerating its execution");
        require(
            batch.getInteger("CenterSteamKind") == SteamGrade.DENSE_SUPERCRITICAL_STEAM.ordinal(),
            "Wrong paid steam type");
        long density = 1_250;
        require(
            center.operationStatus()
                .getInteger("SteamDensity") == density,
            "Center dense steam discount must be 20%");
        expectedEnergy += batch.getLong("CenterEnergy");
        expectedSteamWork += batch.getLong("CenterSteam");
        expectedSteam = (expectedSteamWork + density - 1) / density;
        int[] additives = batch.getIntArray("CenterBoostFluids");
        int chargedRounds = (int) (1 + (roots - 1) / parallelLimit);
        require(batch.getInteger("CenterBatchRounds") == chargedRounds, "Incorrect number of combined work rounds");
        require(
            additives[0] == chargedRounds * 135 && additives[1] == chargedRounds * 108,
            "Combined work rounds were not fully paid");
        expectedSpeed += additives[0];
        expectedParallel += additives[1];
        Map<String, Long> pending = new LinkedHashMap<>();
        require(center.mOutputItems != null, "Paid batch had no expected items");
        for (ItemStack item : center.mOutputItems) pending.merge(key(item), (long) item.stackSize, Long::sum);
        Map<String, Long> pendingFluid = new LinkedHashMap<>();
        if (center.mOutputFluids != null) for (FluidStack fluid : center.mOutputFluids) pendingFluid.merge(
            fluid.getFluid()
                .getName(),
            (long) fluid.amount,
            Long::sum);
        batchItemOutputs.add(pending);
        batchFluidOutputs.add(pendingFluid);
        network.verifyInputCells();
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("batch", started);
        info.put("acceptedTick", tick);
        info.put(
            "acceptedWorldTick",
            controller.getWorld()
                .getTotalWorldTime());
        info.put("window", started == 1 ? "cold-first-batch" : "warm");
        info.put("inputDebits", batchDebits);
        info.put("distinctOreIdentities", batchDebits.size());
        info.put("recipeTicks", center.maxProgresstime());
        info.put("rawOre", roots);
        info.put("parallel", parallelLimit);
        info.put("capacity", capacity);
        info.put("capacityFillRatio", (double) roots / capacity);
        info.put("rootsPerParallel", (double) roots / parallelLimit);
        info.put("rootCeiling100MLimited", capacity >= OFFERED_ROOTS);
        info.put("batchModifier", batch.getInteger("CenterBatchModifier"));
        info.put("chargedRounds", chargedRounds);
        info.put("energyEU", batch.getLong("CenterEnergy"));
        info.put("steamEquivalentL", batch.getLong("CenterSteam"));
        info.put("boostFluidL", additives);
        info.put("processingEnergyEU", batch.getLong("CenterProcessingEnergy"));
        info.put("maintenanceEnergyEU", batch.getLong("CenterMaintenanceEnergy"));
        info.put("processingSteamL", batch.getLong("CenterProcessingSteam"));
        info.put("maintenanceSteamL", batch.getLong("CenterMaintenanceSteam"));
        batches.add(info);
        totalRoots += roots;
        if (started > 1) warmRoots += roots;
        else firstAcceptedTick = tick;
        GTSteamReborn.LOG.info(
            "Ore center saturated batch {} accepted at tick {} for {} ticks",
            started,
            tick,
            center.maxProgresstime());
        if (started < cycles) stock();
        else {
            // Keep the final paid batch running without admitting another batch from unused fixture stock.
            finalUnusedStock.putAll(network.removeUnusedInput());
        }
        phaseSince = tick;
    }

    private void settle(int tick) {
        if (finished == started) return;
        long itemCache = output.getProvider()
            .getCachedAmount(),
            fluidCache = fluidOutput.getProvider()
                .getCachedAmount();
        maxItemOutputCache = Math.max(maxItemOutputCache, itemCache);
        maxFluidOutputCache = Math.max(maxFluidOutputCache, fluidCache);
        Map<String, Long> items = network.outputItems(), fluids = network.outputFluids();
        Map<String, Object> info = batches.get(finished);
        long now = controller.getWorld()
            .getTotalWorldTime();
        if (!info.containsKey("controllerDeliveredTick") && (itemCache > 0 || fluidCache > 0 || !items.isEmpty())) {
            info.put("controllerDeliveredTick", tick);
            info.put("controllerDeliveredWorldTick", now);
            if (finished == 0) {
                warmEnd = tick;
                coldEndTick = now;
            }
        }
        Map<String, Long> expectedItems = batchItemOutputs.get(finished),
            expectedFluids = batchFluidOutputs.get(finished);
        if (itemCache != 0 || fluidCache != 0 || !contains(items, expectedItems) || !contains(fluids, expectedFluids))
            return;
        network.verifyOutputCells();
        network.collect(expectedItems, expectedFluids);
        expectedItems.forEach((key, amount) -> delivered.merge(key, amount, Long::sum));
        info.put("deliveredTick", tick);
        info.put("deliveredWorldTick", now);
        info.put("nativeItemOutputCacheAtReceipt", itemCache);
        info.put("nativeFluidOutputCacheAtReceipt", fluidCache);
        info.put("actualMeItemReceipt", expectedItems);
        info.put("actualMeFluidReceipt", expectedFluids);
        info.put("controllerToNetworkDeliveryTicks", tick - ((Number) info.get("controllerDeliveredTick")).intValue());
        finished++;
        if (finished == 1) {
            firstNetworkDeliveryTick = tick;
            firstNetworkDeliveryWorldTick = now;
        }
        phaseSince = tick;
    }

    private static boolean contains(Map<String, Long> actual, Map<String, Long> expected) {
        for (var entry : expected.entrySet())
            if (actual.getOrDefault(entry.getKey(), 0L) < entry.getValue()) return false;
        return true;
    }

    private void replenish() {
        for (IGregTechTileEntity hatch : energy) {
            long charge = hatch.getEUCapacity() - hatch.getStoredEU();
            if (charge > 0)
                require(hatch.increaseStoredEnergyUnits(charge, false), "Native energy hatch did not refill");
            realEnergy += charge;
        }
        realSteam += fill(steam, steamType);
        for (var target : supplyTargets.entrySet()) {
            long supplied = network.supplyFluid(target.getKey(), target.getValue());
            if (target.getKey() == FluidRegistry.WATER) realWater += supplied;
            else if (target.getKey() == speedType) realSpeed += supplied;
            else if (target.getKey() == parallelType) realParallel += supplied;
        }
    }

    private static int fill(MTEHatchInput tank, Fluid fluid) {
        FluidStack stock = tank.getFluid();
        int need = tank.getCapacity() - (stock == null ? 0 : stock.amount);
        if (need > 0) require(
            tank.fill(ForgeDirection.UNKNOWN, new FluidStack(fluid, need), true) == need,
            "Native ingredient tank did not refill: " + fluid.getName());
        return need;
    }

    private TestLabReport.Result report(int tick) {
        require(
            observedActiveProgress && activeProgressSamples > 0,
            "Saturation did not observe real-time Active/IdleReason=RUNNING progress");
        require(
            realEnergy == expectedEnergy && realSteam == expectedSteam
                && expectedWater > 0
                && realWater == expectedWater,
            "Native EU, steam or water receipt is inconsistent");
        require(realSpeed == expectedSpeed && realParallel == expectedParallel, "Boost stock does not match receipts");
        require(started == cycles && finished == cycles, "Saturation did not complete every requested batch");
        require(totalRoots == OFFERED_ROOTS * cycles, "Total physical ore debit differs from the batch count");
        require(
            network.outputItems()
                .isEmpty()
                && network.outputFluids()
                    .isEmpty()
                && this.output.getProvider()
                    .getCachedAmount() == 0
                && fluidOutput.getProvider()
                    .getCachedAmount() == 0,
            "Unreceipted output remains in a native ME cache or finite storage cell");
        Map<String, Long> debits = new LinkedHashMap<>(), output = new LinkedHashMap<>();
        NBTTagList rows = center.terminalLedger();
        for (int i = 0; i < rows.tagCount(); i++) {
            NBTTagCompound row = rows.getCompoundTagAt(i);
            String item = key(ItemStack.loadItemStackFromNBT(row.getCompoundTag("Item")));
            if (row.getLong("C0") != 0) debits.put(item, row.getLong("C0"));
            if (row.getLong("C1") != 0) output.put(item, row.getLong("C1"));
        }
        require(
            debits.size() == VARIETIES && debits.equals(accepted),
            "Ledger lost a mixed input identity or quantity: " + debits.size());
        require(delivered.equals(output), "Ledger delivery differs from physical stock");
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("preset", "ore-mpmc");
        details.put("presetName", graph.name);
        details.put("presetNodes", graph.nodes.size());
        details.put("presetScope", "PRIMARY_CHAIN_ONLY");
        details.put("multiAmp", multiAmp);
        details.put("gtVersion", TestLabCenterSaturationPreparation.gtVersion());
        details.put(
            "preparationReceipt",
            TestLabCenterSaturationPreparation.file((WorldServer) controller.getWorld())
                .getAbsolutePath());
        details.put("preparationPerformanceScored", false);
        details.put("preparationJvm", preparation.getString("PreparationJvm"));
        details.put("preparationRunId", preparation.getString("PreparationRunId"));
        details.put("preparationArchivedReceipt", preparation.getString("ReceiptRelativePath"));
        details.put("startupPrewarmNanos", CenterPlanner.startupWarmupNanos());
        require(CenterPlanner.startupWarmupNanos() > 0, "Required bounded startup prewarm was not recorded");
        details.put(
            "firstBatchPlanningWarmup",
            "none; sizing receipt from a separate JVM; startup prewarm reported separately");
        details.put("coldRequestTick", requestTick);
        details.put("coldAcceptedTick", firstAcceptedTick);
        details.put("coldRequestToAcceptedTicks", firstAcceptedTick - requestTick);
        details.put("coldRequestToControllerDeliveredTicks", warmEnd - requestTick);
        details.put("coldRequestToDeliveredTicks", firstNetworkDeliveryTick - requestTick);
        details.put("firstNetworkDeliveryWorldTick", firstNetworkDeliveryWorldTick);
        details.put("activeProgressSamples", activeProgressSamples);
        details.put("activeProgressObserved", observedActiveProgress);
        details.put("activeProgressEvidence", activeProgressEvidence);
        details.put(
            "progressEvidenceBoundary",
            "server operationStatus Active/IdleReason/Duration and real-time controller progress only; client GUI rendering is unverified");
        details.put("oreIdentities", debits.size());
        details.put(
            "oreMaterials",
            ores.stream()
                .map(CenterFixtureGeometry::oreMaterial)
                .distinct()
                .count());
        details.put("oreTotal", totalRoots);
        details.put("requestedBatches", cycles);
        details.put("expectedOreTotal", OFFERED_ROOTS * cycles);
        details.put("offeredRootsPerBatch", OFFERED_ROOTS);
        details.put("offeredPerMaterial", OFFER_PER_ORE);
        details.put("actualInputDebits", accepted);
        details.put("unconsumedOwnedFixtureOreRemovedAfterLastAdmission", finalUnusedStock);
        details.put("preparedRoots", preparation.getInteger("Roots"));
        details.put("preparedCapacity", preparation.getInteger("Capacity"));
        details.put("preparedExecutions", preparation.getInteger("Executions"));
        details.put("preparedWeightedTicks", preparation.getDouble("WeightedTicks"));
        details.put("inputItemBusses", inputs.size());
        details.put("outputItemBusses", 1);
        details.put("inputFluidHatches", 1);
        details.put("outputFluidHatches", 1);
        details.put("physicalHatches", port);
        details.put("maximumMachineHatches", 64);
        details.put("inputClass", MTEHatchInputBusME.class.getName());
        details.put(
            "inputFluidClass",
            ingredients.getClass()
                .getName());
        details.put(
            "nativeSmallFluidBoundary",
            "native ME hatch drained 1050 + 1300 L through the production source before timing");
        details.put("outputClass", MTEHatchOutputBusME.class.getName());
        details.put("outputFluidClass", MTEHatchOutputME.class.getName());
        details.put("waterMeTargetL", supplyTargets.get(FluidRegistry.WATER));
        details.put("speedMeTargetL", supplyTargets.get(speedType));
        details.put("parallelMeTargetL", supplyTargets.get(parallelType));
        details.put("meNetwork", network.receipt());
        details.put("maxNativeItemOutputCacheObserved", maxItemOutputCache);
        details.put("maxNativeFluidOutputCacheObserved", maxFluidOutputCache);
        Map<String, Object> outputCaches = new LinkedHashMap<>();
        outputCaches.put("itemCell", key(this.output.getStackInSlot(0)));
        outputCaches.put("fluidCell", key(fluidOutput.getStackInSlot(0)));
        outputCaches.put(
            "itemCapacity",
            this.output.getProvider()
                .getCacheCapacity());
        outputCaches.put(
            "fluidCapacityL",
            fluidOutput.getProvider()
                .getCacheCapacity());
        outputCaches.put("requiredItemCapacityForTwoPreparedBatches", requiredItemOutputCache);
        outputCaches.put("requiredFluidCapacityForTwoPreparedBatchesL", requiredFluidOutputCache);
        outputCaches.put(
            "itemCacheMode",
            this.output.getProvider()
                .getCacheMode());
        outputCaches.put(
            "fluidCacheMode",
            fluidOutput.getProvider()
                .getCacheMode());
        outputCaches.put(
            "receiptBoundary",
            "finite cells only expand native hatch caches; output still requires external ME monitor/cell receipt and empty hatch caches");
        details.put("nativeOutputCacheCells", outputCaches);
        details.put(
            "outputReceiptBoundary",
            "native ME monitor and finite-cell NBT agree, full item/fluid quantities present and both hatch caches empty");
        details.put(
            "probeSupplyScope",
            "native monitor injections refill only owned fixture resources; all machine withdrawals are real");
        details.put("physicalSizingMargin", 1.25);
        details.put("inputEuPerTick", center.getMaxInputEu());
        details.put("nativeBatchMode", center.isBatchModeEnabled());
        details.put(
            "coldOrePerTick",
            ((Number) batches.get(0)
                .get("rawOre")).doubleValue() / (firstNetworkDeliveryTick - requestTick));
        details.put("batches", batches);
        details.put("spent", Arrays.asList(realEnergy, realSteam, realWater, realSpeed, realParallel));
        Map<String, Object> spent = new LinkedHashMap<>();
        spent.put("energyEU", realEnergy);
        spent.put("steamL", realSteam);
        spent.put("waterL", realWater);
        spent.put("speedFluidL", realSpeed);
        spent.put("parallelFluidL", realParallel);
        details.put("physicalPayments", spent);
        Map<String, Object> expected = new LinkedHashMap<>();
        expected.put("energyEU", expectedEnergy);
        expected.put("steamL", expectedSteam);
        expected.put("waterL", expectedWater);
        expected.put("speedFluidL", expectedSpeed);
        expected.put("parallelFluidL", expectedParallel);
        details.put("expectedPhysicalPayments", expected);
        details.put("expectedWaterSource", "matching separate-JVM sizing receipt multiplied by requestedBatches");
        Map<String, Object> coldTiming = timing.snapshotWindow(firstWindowTick, coldEndTick);
        require(((Number) coldTiming.get("commitCalls")).longValue() > 0, "Cold window omitted native commit timing");
        details.put("coldTiming", coldTiming);
        long firstAdmission = ((Number) batches.get(0)
            .get("acceptedWorldTick")).longValue();
        details.put("coldUntilFirstPaymentTiming", timing.snapshotWindow(firstWindowTick, firstAdmission));
        addBatchTiming(details);
        details.put("timing", timing.snapshotWindow(firstWindowTick, lastWindowTick));
        details.put("wholeServerTiming", timing.finishWindow(Collections.singletonList(new LinkedHashMap<>())));
        if (coldOnly) {
            return new TestLabReport.Result(
                TestLabReport.Status.PASS,
                "Cold batch paid and delivered on the native ME station",
                details);
        }
        long warmTicks = lastWindowTick - firstNetworkDeliveryWorldTick;
        details.put("warmBatches", cycles - 1);
        details.put("warmMeasuredTicks", warmTicks);
        details.put("sustainedOrePerTick", (double) warmRoots / warmTicks);
        details.put("multipleOfLegacyUpperBound", warmRoots * 20.0 / warmTicks / 4096);
        Map<String, Object> warmTiming = timing.snapshotWindow(coldEndTick, lastWindowTick);
        require(
            ((Number) warmTiming.get("commitCalls")).longValue() >= cycles - 1,
            "Warm window omitted native commit timing");
        details.put("warmTiming", warmTiming);
        details.put("sharedColdDeliveryAndWarmAdmissionWorldTick", coldEndTick);
        long firstWarmAdmission = ((Number) batches.get(1)
            .get("acceptedWorldTick")).longValue();
        details.put("firstWarmAdmissionWorldTick", firstWarmAdmission);
        details.put("coldDeliverySharesWarmAdmissionWorldTick", firstWarmAdmission == coldEndTick);
        details.put("warmTimingIncludesColdDeliveryBoundary", true);
        details.put("coldDeliveryAndWarmAdmissionBoundaryTiming", timing.snapshotWindow(coldEndTick, coldEndTick));
        details.put("strictWarmTiming", timing.snapshotWindow(coldEndTick + 1, lastWindowTick));
        boolean reachedTarget = ((Number) details.get("multipleOfLegacyUpperBound")).doubleValue() >= 200;
        return new TestLabReport.Result(
            reachedTarget ? TestLabReport.Status.PASS : TestLabReport.Status.FAIL,
            reachedTarget ? "Native mixed-ore throughput reached 200x the legacy upper bound"
                : "Native mixed-ore throughput below 200x the legacy upper bound",
            details);
    }

    private void addBatchTiming(Map<String, Object> details) {
        for (int i = 0; i < batches.size(); i++) {
            Map<String, Object> batch = batches.get(i);
            long acceptedTick = ((Number) batch.get("acceptedWorldTick")).longValue();
            long deliveredTick = ((Number) batch.get("deliveredWorldTick")).longValue();
            long controllerDeliveredTick = ((Number) batch.get("controllerDeliveredWorldTick")).longValue();
            batch.put("acceptedToDeliveredTicks", deliveredTick - acceptedTick);
            batch.put("acceptedToControllerDeliveredTicks", controllerDeliveredTick - acceptedTick);
            batch.put("admissionTiming", timing.snapshotWindow(acceptedTick, acceptedTick));
            batch.put(
                "controllerDeliveryTiming",
                timing.snapshotWindow(controllerDeliveredTick, controllerDeliveredTick));
            batch.put("deliveryTiming", timing.snapshotWindow(deliveredTick, deliveredTick));
            batch.put("timingIncludingAdmissionAndDelivery", timing.snapshotWindow(acceptedTick, deliveredTick));
            boolean sharesNextAdmission = i + 1 < batches.size() && ((Number) batches.get(i + 1)
                .get("acceptedWorldTick")).longValue() == deliveredTick;
            batch.put("deliverySharesNextAdmission", sharesNextAdmission);
            if (i > 0) {
                long previousDelivery = ((Number) batches.get(i - 1)
                    .get("deliveredWorldTick")).longValue();
                batch.put("previousDeliveryToAdmissionTicks", acceptedTick - previousDelivery);
            }
        }
        if (coldOnly) return;
        int earlyWarmBatches = (cycles - 1) / 2;
        long middleDelivery = ((Number) batches.get(earlyWarmBatches)
            .get("controllerDeliveredWorldTick")).longValue();
        Map<String, Object> early = new LinkedHashMap<>(), late = new LinkedHashMap<>();
        early.put("batches", Arrays.asList(2, earlyWarmBatches + 1));
        late.put("batches", Arrays.asList(earlyWarmBatches + 2, cycles));
        early.put("timing", timing.snapshotWindow(coldEndTick + 1, middleDelivery));
        late.put("timing", timing.snapshotWindow(middleDelivery + 1, lastWindowTick));
        details.put("earlyWarmWindow", early);
        details.put("lateWarmWindow", late);
        details.put(
            "warmWindowBoundaryPolicy",
            "Closed windows are disjoint and exclude the cold delivery tick; early includes the midpoint delivery "
                + "and any next admission on that tick. Per-batch admission/delivery snapshots explicitly overlap.");
    }

    static String key(ItemStack item) {
        return Item.itemRegistry.getNameForObject(item.getItem()) + "/" + item.getItemDamage();
    }

    @Override
    public void stop(WorldServer world) {
        if (timing != null) timing.stop();
        if (network != null) network.stop();
        if (controller == null) return;
        controller.disableWorking();
        for (int i = 0; i < module; i++) if (MODULES[i] != null) CenterFixtureGeometry.release(controller, i);
    }

    @Override
    public String debug(WorldServer world) {
        return "phase=" + phase
            + " module="
            + module
            + " started="
            + started
            + " delivered="
            + finished
            + " progress="
            + (center == null ? 0 : center.batchProgress())
            + " formed="
            + (center != null && center.mMachine)
            + " power="
            + (center == null ? 0 : center.getMaxInputEu())
            + " enabled="
            + (controller != null && controller.isAllowedToWork())
            + " batch="
            + (center != null && center.isBatchModeEnabled());
    }
}
