// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.items.CenterModuleItems;
import com.miaokatze.gtsr.common.machine.base.MTEHatchHighPressureSteamInput;
import com.miaokatze.gtsr.common.machine.base.MTESteamCoolingHatch;
import com.miaokatze.gtsr.common.machine.base.SteamGrade;
import com.miaokatze.gtsr.common.machine.orecenter.CenterFixtureGeometry;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraphPreview;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;
import com.miaokatze.gtsr.common.machine.orecenter.CenterPresets;
import com.miaokatze.gtsr.common.machine.orecenter.CenterProcess;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.api.util.shutdown.ShutDownReasonRegistry;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;

/** Natural world ticks with real tower/wings, virtual paid packages and ordinary GT hatches. */
final class TestLabIntegrationCenterMachine implements TestLabTask {

    static final String ID = "ore_integration_center.machine";
    private static final int ORE_COUNT = 8, STEAM_FILL = 4096, FUEL_FILL = 512000;
    private static final int[] CASING_TIER_ORDER = { 0, 1, 4, 5, 2, 3 };

    private final boolean useMeForRestart;
    private final List<int[]> positions = new ArrayList<>();
    private final Map<Integer, Integer> hatchTexturesByTier = new LinkedHashMap<>();
    private List<IGregTechTileEntity> hatches;
    private int expectedCasingTier, checkHatchesAt;
    private int x, y, z, cursor, phase, pauseAt, steamAtPause, expected, outputCount;
    private long buildNanos, initialSequence;
    private IGregTechTileEntity controller, input, output;
    private MTEMineralIntegrationCenter center;
    private MTEHatchHighPressureSteamInput steam;
    private MTEHatchInput ordinaryInput;
    private MTESteamCoolingHatch cooling;
    private long expectedWater;
    private ItemStack ore, product;
    private FluidStack withheld, coolingAtCheckpoint;
    private NBTTagCompound checkpoint;
    private ChunkCoordIntPair controllerChunk;
    private boolean controllerSuspended;
    private boolean reloadedController, outputsBlocked;
    private int batchRequestedAt = -1, nativeRecipeTicks, nativeOutputKinds;
    private int restartMeBoundAt;
    private TestLabCenterMePackageChecks mePackageChecks;
    private TestLabCenterMeNetwork restartMeNetwork;
    private Map<String, Object> completedReport;

    TestLabIntegrationCenterMachine() {
        this(false);
    }

    TestLabIntegrationCenterMachine(boolean useMeForRestart) {
        this.useMeForRestart = useMeForRestart;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "Ore center assembled one-sector batch, native buses and saved progress";
    }

    @Override
    public int timeoutTicks() {
        return 3600;
    }

    @Override
    public void start(WorldServer world, int originX, int originY, int originZ) throws IOException {
        require(world.provider instanceof TestLabWorldProvider, "Expected the owned Lab dimension");
        x = originX + 120;
        // Preserve the established real-tower mounting height; virtual packages have no floor collision.
        y = originY + 2;
        z = originZ + 36;
        cursor = phase = 0;
        pauseAt = -1;
        controllerChunk = new ChunkCoordIntPair(x >> 4, z >> 4);
        controllerSuspended = false;
        reloadedController = false;
        positions.clear();
        hatchTexturesByTier.clear();
        for (int[] relative : CenterFixtureGeometry.oneSector())
            positions.add(new int[] { x + relative[0], y + relative[1], z + relative[2] });

        ore = GTOreDictUnificator.get(OrePrefixes.rawOre, Materials.Copper, ORE_COUNT);
        require(ore != null, "Missing GT copper");
        GTRecipe recipe = RecipeMaps.maceratorRecipes.findRecipeQuery()
            .items(ore.copy())
            .voltage(32L)
            .find();
        require(recipe != null && recipe.getOutputChance(0) == 10000, "Missing deterministic GT copper product");
        product = recipe.mOutputs[0].copy();
        expected = ORE_COUNT * product.stackSize;
        nativeRecipeTicks = recipe.mDuration;
        nativeOutputKinds = 0;
        for (int i = 0; i < recipe.mOutputs.length; i++)
            if (recipe.mOutputs[i] != null && recipe.mOutputs[i].stackSize > 0 && recipe.getOutputChance(i) > 0)
                nativeOutputKinds++;
    }

    @Override
    public TestLabReport.Result tick(WorldServer world, int elapsedTicks) throws ReflectiveOperationException {
        if (controller != null && elapsedTicks % 200 == 0) {
            GTSteamReborn.LOG.info(
                "Ore center machine phase={}, formed={}, shutdown={}, enabled={}, GT startup={}",
                phase,
                center.mMachine,
                controller.getLastShutDownReason()
                    .getKey(),
                controller.isAllowedToWork(),
                center.getmStartUpCheck());
        }
        if (phase == 0) {
            int end = Math.min(positions.size(), cursor + 1024);
            while (cursor < end) {
                int[] pos = positions.get(cursor++);
                TestLabFixtures.track(world, pos[0], pos[1], pos[2]);
            }
            if (cursor == positions.size()) {
                controller = TestLabFixtures.machine(
                    world,
                    x,
                    y,
                    z,
                    GTSRItemList.OreIntegrationCenter.get(1)
                        .getItemDamage());
                center = (MTEMineralIntegrationCenter) controller.getMetaTileEntity();
                controller.disableWorking();
                phase = 7;
            }
        } else if (phase == 7 && center.getmStartUpCheck() < 0) {
            require(
                !center.mMachine && (center.getErrorDisplayID() & 64) != 0,
                "An unbuilt controller did not report missing structure");
            center.stopMachine(ShutDownReasonRegistry.STRUCTURE_INCOMPLETE);
            require(failedStructure(), "GT did not record the structure stop reason");
            long begin = System.nanoTime();
            center.construct(GTSRItemList.OreIntegrationCenter.get(1), false);
            buildNanos = System.nanoTime() - begin;
            input = place(world, 5, ItemList.Hatch_Input_Bus_LV);
            output = place(world, -5, ItemList.Hatch_Output_Bus_LV);
            ordinaryInput = (MTEHatchInput) place(world, 3, ItemList.Hatch_Input_IV).getMetaTileEntity();
            place(world, -3, ItemList.Hatch_Output_LV);
            phase = 8;
        } else if (phase == 8 && center.operationStatus()
            .getInteger("Sectors") != 0) {
                assertFormedWithFourPorts();
                require(
                    world.setBlock(x - 3, y, z, GregTechAPI.sBlockCasings3, 10, 3),
                    "Failed to replace the output hatch with its original casing");
                phase = 9;
            } else if (phase == 9 && !center.mMachine) {
                require(
                    !center.operationStatus()
                        .getBoolean("Formed") && (center.getErrorDisplayID() & 64) != 0,
                    "Removing a required fluid output did not update both GUIs");
                place(world, -3, ItemList.Hatch_Output_LV);
                phase = 10;
            } else if (phase == 10 && center.mMachine) {
                assertFormedWithFourPorts();
                steam = (MTEHatchHighPressureSteamInput) TestLabFixtures
                    .machine(
                        world,
                        x + 7,
                        y,
                        z,
                        GTSRItemList.HighPressureSteamHatch.get(1)
                            .getItemDamage())
                    .getMetaTileEntity();
                cooling = (MTESteamCoolingHatch) TestLabFixtures
                    .machine(
                        world,
                        x - 7,
                        y,
                        z,
                        GTSRItemList.SteamCoolingHatch.get(1)
                            .getItemDamage())
                    .getMetaTileEntity();
                IGregTechTileEntity energy = place(world, -6, ItemList.Hatch_Energy_LV);
                IGregTechTileEntity laser = TestLabFixtures
                    .machine(world, x + 6, y, z, gregtech.api.enums.MetaTileEntityIDs.IV256AtLaserTargetHatch.ID);
                hatches = Arrays.asList(
                    laser,
                    input,
                    output,
                    ordinaryInput.getBaseMetaTileEntity(),
                    (IGregTechTileEntity) world.getTileEntity(x - 3, y, z),
                    steam.getBaseMetaTileEntity(),
                    cooling.getBaseMetaTileEntity(),
                    energy);
                expectedCasingTier = 0;
                checkHatchesAt = elapsedTicks + 25;
                phase = 11;
            } else if (phase == 11 && elapsedTicks >= checkHatchesAt
                && formedAtTier(CASING_TIER_ORDER[expectedCasingTier])) {
                    checkHatchTextures(world, CASING_TIER_ORDER[expectedCasingTier]);
                    NBTTagCompound supply = center.operationStatus();
                    require(
                        supply.getLong("Voltage") == 8192L && supply.getLong("Power") == 8192L * 256 + 64,
                        "LV and IV laser inputs must add power but not voltage: " + supply.getLong("Power"));
                    ItemStack tower = GTSRItemList.OreIntegrationCenter
                        .get(expectedCasingTier == 5 ? 1 : expectedCasingTier + 2);
                    center.construct(tower, false);
                    if (expectedCasingTier == 5) phase = 12;
                    else expectedCasingTier++;
                } else if (phase == 12 && formedAtTier(0)) {
                    checkHatchTextures(world, 0);
                    input.setInventorySlotContents(0, CenterModuleItems.stack(CenterModule.CRUSHER, 1));
                    phase = 1;
                } else if (phase == 1 && center.installModuleFromBus(1)) {
                    require(input.getStackInSlot(0) == null, "Crusher pack was not charged through real input bus");
                    CenterFixtureGeometry.verifyVirtualModule(controller, 1, CenterModule.CRUSHER, 1);
                    input.setInventorySlotContents(0, CenterModuleItems.stack(CenterModule.LOGISTICS, 1));
                    phase = 2;
                } else if (phase == 2 && center.installModuleFromBus(3)) {
                    require(input.getStackInSlot(0) == null, "Logistics pack was not charged through real input bus");
                    CenterFixtureGeometry.verifyVirtualModule(controller, 3, CenterModule.LOGISTICS, 1);
                    CenterGraph graph = new CenterGraph(
                        7,
                        true,
                        Arrays.asList("rawOreCopper"),
                        Arrays.asList(new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.BUS)));
                    require(center.setGraphs(Arrays.asList(graph)), "Controller rejected valid copper graph");
                    supply();
                    var preview = new CenterGraphPreview(graph, ore, center.terminalState());
                    preview.advance();
                    require(
                        preview.products(0)
                            .stream()
                            .anyMatch(p -> p.port == 0 && p.canEnter(CenterProcess.WASHER)),
                        "The live washer map did not accept the crusher's principal copper product");
                    verifyPresetTrace();
                    NBTTagCompound legacy = new NBTTagCompound();
                    center.saveNBTData(legacy);
                    legacy.setBoolean("CenterDebugItems", true);
                    center.loadNBTData(legacy);
                    require(
                        legacy.getIntArray("CenterGrades")[1] == 1 && legacy.getIntArray("CenterGrades")[3] == 1,
                        "Same-instance NBT restore mutated the saved module grade snapshot");
                    CenterFixtureGeometry.verifyVirtualModule(controller, 1, CenterModule.CRUSHER, 1);
                    CenterFixtureGeometry.verifyVirtualModule(controller, 3, CenterModule.LOGISTICS, 1);
                    if (useMeForRestart) {
                        require(world.setBlockToAir(x + 5, y, z), "Could not replace the owned empty test input bus");
                        input = place(world, 5, ItemList.Hatch_Input_Bus_ME);
                        input.enableWorking();
                        MTEHatchInputBusME bus = (MTEHatchInputBusME) input.getMetaTileEntity();
                        bus.setConnectsToAllSides(false);
                        bus.setSlotConfig(0, ore);
                        restartMeNetwork = TestLabCenterMeNetwork.restartInput(world, x - 96, y, z + 112);
                        restartMeNetwork.input(bus);
                        restartMeBoundAt = elapsedTicks;
                        phase = 17;
                    } else {
                        input.setInventorySlotContents(0, ore.copy());
                        requestBatch(elapsedTicks);
                    }
                } else if (phase == 17 && restartMeNetwork.ready()
                    && elapsedTicks - restartMeBoundAt >= 60
                    && center.mMachine
                    && center.mInputBusses.contains(input.getMetaTileEntity())
                    && !center.operationStatus()
                        .getBoolean("CheckingFormation")) {
                            restartMeNetwork.supplyItem(ore, ORE_COUNT);
                            ItemStack sentinel = new ItemStack(Items.stick);
                            restartMeNetwork.supplyItem(sentinel, 1);
                            Map<String, Long> stock = restartMeNetwork.inputItems();
                            require(
                                stock.size() == 2
                                    && stock.getOrDefault(TestLabCenterSaturation.key(ore), 0L) == ORE_COUNT
                                    && stock.getOrDefault(TestLabCenterSaturation.key(sentinel), 0L) == 1L,
                                "The finite native restart cell did not receive the ore and sentinel");
                            requestBatch(elapsedTicks);
                        } else
                    if (phase == 3 && paidBatchCheckpointReady(elapsedTicks)) {
                        verifyGraphLock();
                        blockOutputsForCheckpoint();
                        require(input.getStackInSlot(0) == null, "Paid copper remains in real input bus");
                        require(quantity(output, product) == 0, "Outputs appeared before recipe completion");
                        checkpoint = new NBTTagCompound();
                        center.saveNBTData(checkpoint);
                        require(
                            center.getProgresstime() == center.batchProgress()
                                && center.maxProgresstime() == checkpoint.getInteger("CenterDuration")
                                && center.mOutputItems != null
                                && Arrays.stream(center.mOutputItems)
                                    .filter(product::isItemEqual)
                                    .mapToInt(s -> s.stackSize)
                                    .sum() == expected,
                            "GT's recipe panel did not receive the paid batch progress and rolled item quantity");
                        require(
                            !checkpoint.hasKey("mOutputItemsLength") && !checkpoint.hasKey("mMaxProgresstime"),
                            "GT UI mirrors became a second saved batch");
                        FluidStack water = cooling.getFluid();
                        coolingAtCheckpoint = water == null ? null : water.copy();
                        require(
                            checkpoint.getInteger("CenterSteamKind") == SteamGrade.STEAM.ordinal(),
                            "The ordinary input displaced the dedicated steam hatch");
                        require(ordinaryInput.getFluid().amount == STEAM_FILL, "Ordinary input unexpectedly drained");
                        steamAtPause = steam.getFluid().amount;
                        withheld = steam.drain(steamAtPause, true);
                        require(
                            withheld != null && withheld.amount == steamAtPause,
                            "Could not suspend dedicated steam supply");
                        pauseAt = elapsedTicks;
                        phase = 4;
                    } else if (phase == 4 && elapsedTicks >= pauseAt + 8) {
                        require(
                            center.batchProgress() == checkpoint.getInteger("CenterElapsed"),
                            "Discontinuous steam advanced progress");
                        verifyGraphLock();
                        require(
                            "gtsr.ore_center.idle.steam_interrupted".equals(
                                center.operationStatus()
                                    .getString("IdleReasonKey")),
                            "Interrupted steam must be visible in both terminals");
                        center.loadNBTData(checkpoint);
                        CenterGraph restored = center.graphSnapshot()
                            .get(0);
                        require(
                            restored.priority == 7 && restored.enabled
                                && restored.rules()
                                    .equals(Arrays.asList("rawOreCopper"))
                                && restored.nodes.size() == 1
                                && restored.nodes.get(0).process == CenterProcess.CRUSHER
                                && restored.nodes.get(0).next == CenterGraph.BUS,
                            "Controller NBT lost graph structure or rules");
                        // Restore the paired tank too: cooling can drain its backlog during a stalled batch.
                        cooling.setFillableStack(coolingAtCheckpoint);
                        require(center.batchSequence() == initialSequence + 1, "NBT restore changed batch identity");
                        require(
                            center.batchProgress() == checkpoint.getInteger("CenterElapsed"),
                            "NBT restore lost saved progress");
                        require(
                            steam.fill(ForgeDirection.UNKNOWN, withheld, true) == withheld.amount,
                            "Could not restore the withheld dedicated steam supply");
                        pauseAt = elapsedTicks;
                        TestLabRuntime.INSTANCE.suspendTaskChunk(this, world, controllerChunk);
                        controllerSuspended = true;
                        world.theChunkProviderServer
                            .unloadChunksIfNotNearSpawn(controllerChunk.chunkXPos, controllerChunk.chunkZPos);
                        phase = 15;
                    } else if (phase == 15) {
                        if (world.theChunkProviderServer
                            .chunkExists(controllerChunk.chunkXPos, controllerChunk.chunkZPos)) {
                            require(
                                elapsedTicks - pauseAt < 20,
                                "Controller chunk never unloaded on the native provider tick");
                            return null;
                        }
                        require(
                            center.batchProgress() == checkpoint.getInteger("CenterElapsed"),
                            "Controller ticked while its chunk was unloading");
                        if (controllerSuspended) {
                            TestLabRuntime.INSTANCE.resumeTaskChunk(this, world, controllerChunk);
                            controllerSuspended = false;
                        }
                        TestLabFixtures.requireChunk(world, controllerChunk.chunkXPos, controllerChunk.chunkZPos);
                        IGregTechTileEntity restoredController = tile(world, 0);
                        require(restoredController != controller, "Chunk reload reused the original live controller");
                        controller = restoredController;
                        center = (MTEMineralIntegrationCenter) controller.getMetaTileEntity();
                        input = tile(world, 5);
                        output = tile(world, -5);
                        steam = (MTEHatchHighPressureSteamInput) tile(world, 7).getMetaTileEntity();
                        ordinaryInput = (MTEHatchInput) tile(world, 3).getMetaTileEntity();
                        cooling = (MTESteamCoolingHatch) tile(world, -7).getMetaTileEntity();
                        require(
                            center.batchSequence() == initialSequence + 1
                                && center.batchProgress() == checkpoint.getInteger("CenterElapsed"),
                            "Native chunk read did not restore the paid batch");
                        require(
                            input.getStackInSlot(0) == null && quantity(output, product) == 0,
                            "Native chunk reload duplicated input or output");
                        require(controller.isAllowedToWork(), "Reload changed the controller's work switch");
                        reloadedController = true;
                        pauseAt = elapsedTicks;
                        phase = 5;
                    } else if (phase == 5) {
                        if (elapsedTicks >= pauseAt + 5) require(
                            center.operationStatus()
                                .getInteger("Sectors") == 1,
                            "Saved formation did not resume promptly with its footprint loaded");
                        if (center.batchProgress() < checkpoint.getInteger("CenterDuration")) return null;
                        require(quantity(output, product) == 0, "Full output bus accepted more products");
                        NBTTagCompound after = new NBTTagCompound();
                        center.saveNBTData(after);
                        require(
                            after.getTagList("CenterItemOutputs", 10)
                                .tagCount() > 0,
                            "Full bus lost pending outputs");
                        long paid = FUEL_FILL - steam.getFluid().amount;
                        int density = SteamGrade.STEAM.getDivisor();
                        require(
                            paid == (checkpoint.getLong("CenterSteam") + density - 1) / density,
                            "Steam paid is not the frozen batch total");
                        expectedWater = paid * density / 160;
                        ItemStack nearlyFull = product.copy();
                        nearlyFull.stackSize = nearlyFull.getMaxStackSize() - expected + 1;
                        output.setInventorySlotContents(0, nearlyFull);
                        pauseAt = elapsedTicks;
                        phase = 14;
                    } else if (phase == 14 && elapsedTicks >= pauseAt + 12) {
                        require(
                            quantity(output, product) == product.getMaxStackSize() - expected + 1,
                            "Output transaction ejected a partial batch into the available space");
                        require(
                            center.batchSequence() == initialSequence + 1,
                            "An unpaid or undelivered batch started again");
                        for (int i = 0; i < output.getSizeInventory(); i++) output.setInventorySlotContents(i, null);
                        phase = 6;
                    } else if (phase == 6) {
                        outputCount = quantity(output, product);
                        require(outputCount == 0 || outputCount == expected, "The output bus received part of a batch");
                        FluidStack water = cooling.getFluid();
                        int waterAmount = water == null ? 0 : water.amount;
                        require(
                            waterAmount <= expectedWater,
                            "Condensate was duplicated: " + waterAmount + "/" + expectedWater);
                        if (outputCount == expected && waterAmount == expectedWater) {
                            require(
                                water == null || water.getFluid() == FluidRegistry.getFluid("ic2distilledwater"),
                                "Invalid condensate");
                            Map<String, Object> report = new LinkedHashMap<>();
                            report.put("hatchCasingTexturesByTowerTier", hatchTexturesByTier);
                            report.put("hatchesKeptDuringTowerRebuild", hatches.size());
                            report.put("restoredGraphRoundTrip", true);
                            report.put("copperCrusherProductAcceptedByNativeWasher", true);
                            report.put("presetRawSamplesFollowFourProcessStagesWithoutStock", true);
                            report.put("fourRequiredPortsFormed", true);
                            report.put("nativeFormationAndTerminalAgreeAfterRemovalAndRestore", true);
                            report.put("clearedStaleStructureShutdownWithPowerSwitchOff", true);
                            report.put("ore", ORE_COUNT);
                            report.put("nativeOutput", expected);
                            report.put("actualOutput", outputCount);
                            report.put("legacyItemWaiverIgnored", true);
                            report.put("atomicOutputAfterPartialSpace", true);
                            report.put("savedFormationResumed", true);
                            report.put("nativeControllerChunkUnloadedAndReloaded", reloadedController);
                            report.put("nativeGtBatchDisplay", true);
                            report.put("steamAtCheckpoint", steamAtPause);
                            report.put("condensedDistilledWater", waterAmount);
                            CenterFixtureGeometry.verifyVirtualModule(controller, 1, CenterModule.CRUSHER, 1);
                            CenterFixtureGeometry.verifyVirtualModule(controller, 3, CenterModule.LOGISTICS, 1);
                            report.put("virtualPaidPackagesAfterReload", true);
                            report.put("footprintSamples", positions.size());
                            report.put("constructNanos", buildNanos);
                            report.put(
                                "restoreScope",
                                "in-place checkpoint and native chunk reload into a new controller");
                            report.put("fixtureOriginYOffset", 2);
                            report.put("actualController", Arrays.asList(x, y, z));
                            completedReport = report;
                            controller.disableWorking();
                            mePackageChecks = new TestLabCenterMePackageChecks(world, x - 100, y, z + 100);
                            phase = 16;
                        }
                        require(outputCount <= expected, "Output was duplicated");
                    } else if (phase == 16) {
                        Map<String, Object> paymentReceipt = mePackageChecks.tick();
                        if (paymentReceipt == null) return null;
                        completedReport.put("nativeMePackagePaymentBoundary", paymentReceipt);
                        return new TestLabReport.Result(
                            TestLabReport.Status.PASS,
                            "Live assembly, real chunk reload, atomic output and native ME package payment boundary",
                            completedReport);
                    }
        return null;
    }

    private boolean formedAtTier(int tier) {
        return center.mMachine && center.operationStatus()
            .getInteger("Tier") == tier;
    }

    private static void verifyPresetTrace() {
        var search = new CenterGraph.PreviewInputs("^crushedPurified(?:Copper|Lead)$");
        List<ItemStack> samples = new ArrayList<>();
        while (!search.advance(samples)) {
            // Advance the actual OreDictionary search under its normal per-call budget.
        }
        require(samples.size() == 2, "Purified copper and lead rule did not resolve two raw minerals");
        CenterGraph preset = CenterPresets.get("ore-mpmc")
            .graph("Preview fixture");
        for (ItemStack raw : samples) {
            require(
                Arrays.stream(CenterGraph.tags(raw))
                    .anyMatch(tag -> tag.equals("rawOreCopper") || tag.equals("rawOreLead")),
                "Preset mineral picker did not return a coarse ore");
            CenterGraphPreview trace = new CenterGraphPreview(preset, raw, new NBTTagCompound());
            for (int step = 0; step < 32; step++) trace.advance();
            require(
                trace.entryNode() == 0 && !trace.products(0)
                    .isEmpty(),
                "Preset coarse ore did not produce crushed output at the first crusher");
            require(
                trace.conditionalRecipe(1) && !trace.products(1)
                    .isEmpty()
                    && !trace.products(2)
                        .isEmpty()
                    && !trace.products(3)
                        .isEmpty(),
                "Preset trace stopped before washing, thermal centrifuging, and second grinding");
        }
    }

    private void checkHatchTextures(WorldServer world, int tier) {
        int casing = switch (tier) {
            case 0 -> GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings1, 10);
            case 1 -> GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings2, 0);
            case 2 -> GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings4, 2);
            case 3 -> GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings4, 0);
            case 4 -> GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings2, 1);
            case 5 -> GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings4, 1);
            default -> throw new IllegalArgumentException("Unsupported fixture tier " + tier);
        };
        for (IGregTechTileEntity hatch : hatches) {
            require(
                world.getTileEntity(hatch.getXCoord(), hatch.getYCoord(), hatch.getZCoord()) == hatch,
                "Tower rebuild replaced the existing hatch at X offset " + (hatch.getXCoord() - x));
            NBTTagCompound texture = new NBTTagCompound();
            ((MTEHatch) hatch.getMetaTileEntity()).saveNBTData(texture);
            int actual = texture.getInteger("texturePage") << 7 | texture.getInteger("textureIndex");
            require(
                actual == casing,
                "Hatch at X offset " + (hatch.getXCoord() - x) + " had casing " + actual + ", expected " + casing);
        }
        hatchTexturesByTier.put(tier, casing);
    }

    private void verifyGraphLock() {
        long revision = center.graphRevision();
        require(
            center.operationStatus()
                .getBoolean("GraphLocked") && !center.setGraphs(center.graphSnapshot())
                && center.graphRevision() == revision,
            "Active or suspended batch accepted a graph edit");
    }

    private void requestBatch(int elapsedTicks) {
        for (int i = 0; i < output.getSizeInventory(); i++) output.setInventorySlotContents(i, null);
        outputsBlocked = false;
        initialSequence = center.batchSequence();
        batchRequestedAt = elapsedTicks;
        controller.enableWorking();
        phase = 3;
    }

    /** The ordinary fixture and restart wrapper share the same paid, strictly in-flight boundary. */
    boolean prepareRestartCheckpoint(int elapsedTicks) {
        if (!paidBatchCheckpointReady(elapsedTicks)) return false;
        blockOutputsForCheckpoint();
        return true;
    }

    NBTTagCompound restartMeCellWitness() {
        require(restartMeNetwork != null, "Native ME restart network missing");
        restartMeNetwork.verifyInputCells();
        require(
            restartMeNetwork.inputItems()
                .equals(Collections.singletonMap(TestLabCenterSaturation.key(new ItemStack(Items.stick)), 1L)),
            "The paid native ME batch did not consume exactly eight ores and leave the sentinel");
        return restartMeNetwork.inputCellWitness();
    }

    private boolean paidBatchCheckpointReady(int elapsedTicks) {
        if (phase != 3 || center == null) return false;
        if (center.batchSequence() > initialSequence) {
            require(center.batchSequence() == initialSequence + 1, "Unexpected extra paid batch: " + checkpointDebug());
            int duration = center.maxProgresstime(), progress = center.batchProgress();
            require(
                duration > 8,
                "Native batch is too short for the unfinished >=8tick checkpoint: " + checkpointDebug());
            require(
                progress < duration,
                "Batch completed before an unfinished recovery checkpoint: " + checkpointDebug());
            return progress >= 8;
        }
        if (batchRequestedAt < 0 || elapsedTicks - batchRequestedAt >= 400) {
            throw new IllegalStateException("No naturally paid batch within 400ticks: " + checkpointDebug());
        }
        return false;
    }

    private void blockOutputsForCheckpoint() {
        if (outputsBlocked) return;
        require(
            center.batchSequence() == initialSequence + 1 && center.batchProgress() >= 8
                && center.batchProgress() < center.maxProgresstime(),
            "Cannot block outputs outside a paid live batch: " + checkpointDebug());
        require(input.getStackInSlot(0) == null, "Native package/ore debit was not completed: " + checkpointDebug());
        require(
            quantity(output, product) == 0,
            "Actual products arrived before the recovery checkpoint: " + checkpointDebug());
        for (int i = 0; i < output.getSizeInventory(); i++)
            output.setInventorySlotContents(i, new ItemStack(Blocks.cobblestone, 64));
        outputsBlocked = true;
    }

    String checkpointDebug() {
        if (center == null) return "center=not-created";
        int slots = output == null ? 0 : output.getSizeInventory(), free = 0;
        if (output != null) for (int i = 0; i < slots; i++) if (output.getStackInSlot(i) == null) free++;
        NBTTagCompound status = center.operationStatus();
        return "fixturePhase=" + phase
            + " sequence="
            + center.batchSequence()
            + "/"
            + initialSequence
            + " progress="
            + center.batchProgress()
            + "/"
            + center.maxProgresstime()
            + " nativeRecipeTicks="
            + nativeRecipeTicks
            + " batchMode="
            + center.isBatchModeEnabled()
            + " input="
            + (input == null ? "none" : input.getStackInSlot(0))
            + " outputCapacitySlots="
            + slots
            + " outputFreeSlots="
            + free
            + " nativeOutputKinds="
            + nativeOutputKinds
            + " outputPrimary="
            + (output == null || product == null ? 0 : quantity(output, product))
            + " checkingFormation="
            + status.getBoolean("CheckingFormation")
            + " formed="
            + status.getBoolean("Formed")
            + " sectors="
            + status.getInteger("Sectors")
            + " working="
            + controller.isAllowedToWork()
            + " active="
            + status.getBoolean("Active")
            + " idleReason="
            + status.getString("IdleReason")
            + " shutdown="
            + controller.getLastShutDownReason()
                .getKey()
            + (restartMeNetwork == null ? "" : " ME=" + meCheckpointDebug())
            + " steam="
            + (steam == null ? "none" : steam.getFluid());
    }

    private String meCheckpointDebug() {
        MTEHatchInputBusME bus = (MTEHatchInputBusME) input.getMetaTileEntity();
        boolean allowed = bus.isAllowedToWork();
        return "bound=" + center.mInputBusses.contains(bus)
            + ",working="
            + input.isAllowedToWork()
            + ",gridActive="
            + bus.getProxy()
                .isActive()
            + ",allowed="
            + allowed
            + ",configured="
            + bus.getSlotConfig(0)
            + ",stocks="
            + (allowed ? restartMeNetwork.inputItems() : "inactive");
    }

    private boolean failedStructure() {
        return ShutDownReasonRegistry.STRUCTURE_INCOMPLETE.getKey()
            .equals(
                controller.getLastShutDownReason()
                    .getKey());
    }

    private void assertFormedWithFourPorts() {
        NBTTagCompound state = center.operationStatus();
        require(
            center.mMachine && state.getBoolean("Formed") && (center.getErrorDisplayID() & 64) == 0,
            "GT and center did not agree that the four required ports are enough");
        require(state.getLong("Power") == 0, "Fixture must have no energy hatch at formation");
        require(
            !failedStructure() && !controller.isAllowedToWork(),
            "Recovery should clear the stale structure reason and preserve the off switch");
    }

    private IGregTechTileEntity place(WorldServer world, int offset, ItemList item) {
        return TestLabFixtures.machine(
            world,
            x + offset,
            y,
            z,
            item.get(1)
                .getItemDamage());
    }

    private IGregTechTileEntity tile(WorldServer world, int offset) {
        TileEntity restored = world.getTileEntity(x + offset, y, z);
        require(restored instanceof IGregTechTileEntity, "GT tile not restored at offset " + offset);
        return (IGregTechTileEntity) restored;
    }

    private void supply() {
        FluidStack normal = FluidRegistry.getFluidStack(SteamGrade.STEAM.getFluidName(), FUEL_FILL);
        FluidStack higher = FluidRegistry.getFluidStack(SteamGrade.DENSE_SUPERHEATED_STEAM.getFluidName(), STEAM_FILL);
        require(
            normal != null && steam.fill(ForgeDirection.UNKNOWN, normal, true) == FUEL_FILL,
            "Dedicated hatch rejected ordinary steam");
        require(
            higher != null && ordinaryInput.fill(ForgeDirection.UNKNOWN, higher, true) == STEAM_FILL,
            "Ordinary input rejected dense superheated steam");
    }

    private static int quantity(IGregTechTileEntity bus, ItemStack stack) {
        int sum = 0;
        for (int i = 0; i < bus.getSizeInventory(); i++) {
            ItemStack entry = bus.getStackInSlot(i);
            if (GTUtility.areStacksEqual(entry, stack, false)) sum += entry.stackSize;
        }
        return sum;
    }

    @Override
    public void stop(WorldServer world) {
        if (mePackageChecks != null) mePackageChecks.stop();
        if (restartMeNetwork != null) restartMeNetwork.stop();
        if (controller != null) controller.disableWorking();
        if (steam != null) steam.drain(Integer.MAX_VALUE, true);
    }

    @Override
    public String debug(WorldServer world) {
        return "ore center machine phase=" + phase
            + " journal="
            + cursor
            + " progress="
            + (center == null ? 0 : center.batchProgress())
            + " checkpoint="
            + checkpointDebug()
            + " output="
            + outputCount
            + " condensate="
            + (cooling == null ? 0 : cooling.getFluidAmount())
            + "/"
            + expectedWater;
    }
}
