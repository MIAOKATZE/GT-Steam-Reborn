// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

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
import com.miaokatze.gtsr.common.machine.cluster.ClusterParams.BoosterType;
import com.miaokatze.gtsr.common.machine.cluster.ClusterParams.SteamGrade;
import com.miaokatze.gtsr.common.machine.cluster.MTEBasicAmplifierUnit;
import com.miaokatze.gtsr.common.machine.orecenter.CenterFixtureGeometry;
import com.miaokatze.gtsr.common.machine.orecenter.CenterFixtureGeometry.SaturationLoad;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;
import com.miaokatze.gtsr.common.machine.orecenter.CenterPlanner;
import com.miaokatze.gtsr.common.machine.orecenter.CenterPresets;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;
import com.miaokatze.gtsr.main.GTSteamReborn;

import appeng.util.item.AEItemStack;
import gregtech.api.enums.ItemList;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBusCompressed;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBusCompressed;

/** Saturate the first shipped graph on native physical hatches, with a full next batch already stocked. */
final class TestLabCenterSaturation implements TestLabTask {

    static final String ID = "perf.ore_integration_center.saturation";
    static final String PREPARE_ID = ID + ".prepare";
    private static final int VARIETIES = 256, CYCLES = 7, OFFER_PER_ORE = 390625;
    private static final long OFFERED_ROOTS = (long) VARIETIES * OFFER_PER_ORE;
    private static final CenterModule[] MODULES = TestLabCenterPresetLoad.MODULES.clone();
    static {
        for (int sector = 0; sector < 6; sector++)
            MODULES[sector * 6] = (sector & 1) == 0 ? CenterModule.PARALLEL : CenterModule.SPEED;
    }

    private final IGregTechTileEntity[] observed = new IGregTechTileEntity[1];
    private final List<MTEHatchInputBusCompressed> inputs = new ArrayList<>();
    private final List<MTEHatchOutputBusCompressed> outputs = new ArrayList<>();
    private final List<IGregTechTileEntity> energy = new ArrayList<>();
    private final List<MTEHatchInput> water = new ArrayList<>(), speed = new ArrayList<>(),
        parallel = new ArrayList<>();
    private final List<MTEHatchOutput> fluidOutputs = new ArrayList<>();
    private final List<Map<String, Object>> batches = new ArrayList<>();
    private final Map<String, Long> delivered = new LinkedHashMap<>();
    private final Map<String, Long> accepted = new LinkedHashMap<>(), previousStock = new LinkedHashMap<>();
    private final Map<String, Long> finalUnusedStock = new LinkedHashMap<>();
    private final boolean prepareOnly;
    private List<int[]> footprint, ports;
    private List<ItemStack> ores;
    private IGregTechTileEntity controller;
    private MTEHatchInput steam;
    private Fluid steamType, speedType, parallelType;
    private MTEMineralIntegrationCenter center;
    private CenterGraph graph;
    private TestLabCenterTickSamples timing;
    private NBTTagCompound preparation;
    private int expectedParallelLimit;
    private Map<String, Long> pending;
    private Map<String, Long> pendingFluid;
    private int x, y, z, cursor, port, phase, module, phaseSince, started, finished, warmEnd;
    private long lastSequence, realEnergy, expectedEnergy, expectedSteam, expectedSpeed, expectedParallel;
    private long realSteam, realSpeed, realParallel, realWater;
    private long totalRoots, warmRoots, firstWindowTick, coldEndTick, lastWindowTick;
    private int requestTick, firstAcceptedTick, preparationSamples;
    private boolean checkedUnpaidPreparation, completed;

    TestLabCenterSaturation() {
        this(false);
    }

    TestLabCenterSaturation(boolean prepareOnly) {
        this.prepareOnly = prepareOnly;
    }

    @Override
    public String id() {
        return prepareOnly ? PREPARE_ID : ID;
    }

    @Override
    public String displayName() {
        return prepareOnly ? "Unscored mixed-ore sizing receipt for a fresh saturation JVM"
            : "Cold first batch and six warm saturated batches of 256 native ores";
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
        require(preset.id.equals("regular-MPMC") && preset.nodeCount() == 26, "First preset changed");
        graph = preset.graph(preset.name);
        if (!prepareOnly) preparation = TestLabCenterSaturationPreparation.read(world, graph);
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
                inputs.get(0)
                    .setInventorySlotContents(0, CenterModuleItems.stack(MODULES[module], 3));
                require(center.installModuleFromBus(module++), "Cannot install saturation module");
            } else {
                phase = 2;
                phaseSince = tick;
            }
        } else if (phase == 2 && tick - phaseSince >= 120) {
            require(center.setGraphs(Collections.singletonList(graph)), "Preset rejected by live controller");
            if (prepareOnly) {
                ores = CenterFixtureGeometry.presetFeed(graph, VARIETIES, center.getMaxInputVoltage());
                SaturationLoad load = CenterFixtureGeometry
                    .calibrateSaturation(graph, ores, MODULES, center.getMaxInputVoltage(), center.getMaxInputEu());
                try {
                    TestLabCenterSaturationPreparation.write(world, graph, ores, load);
                } catch (java.io.IOException failure) {
                    throw new IllegalStateException("Cannot write saturation sizing receipt", failure);
                }
                Map<String, Object> receipt = new LinkedHashMap<>();
                receipt.put(
                    "receipt",
                    TestLabCenterSaturationPreparation.file(world)
                        .getAbsolutePath());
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
            speedType = MTEBasicAmplifierUnit.resolveBoosterFluid(BoosterType.SPEED);
            parallelType = MTEBasicAmplifierUnit.resolveBoosterFluid(BoosterType.PARALLEL);
            expectedParallelLimit = CenterFixtureGeometry
                .saturationParallel(MODULES, center.getMaxInputVoltage(), center.getMaxInputEu());
            expandPorts(world);
            phase = 3;
            phaseSince = tick;
        } else if (phase == 3 && tick - phaseSince >= 60) {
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
            if (completed) return report(tick);
            replenish();
            if (started == 0) observeUnpaidPreparation();
            if (pending != null && (center.batchProgress() == 0 || center.batchProgress() >= center.maxProgresstime()))
                settle(tick);
            if (center.batchSequence() != lastSequence) beginBatch(tick);
            if (finished == CYCLES) {
                controller.disableWorking();
                lastWindowTick = world.getTotalWorldTime();
                completed = true;
                return null;
            }
            require(tick - phaseSince < 1200, "Saturation stalled, phase=" + debug(world));
        }
        return null;
    }

    private void place(WorldServer world) {
        ItemStack stack = GTSRItemList.OreIntegrationCenter.get(4);
        controller = TestLabFixtures.machine(world, x, y, z, stack.getItemDamage());
        controller.setFrontFacing(ForgeDirection.NORTH);
        controller.disableWorking();
        observed[0] = controller;
        center = (MTEMineralIntegrationCenter) controller.getMetaTileEntity();
        ChannelDataAccessor.setChannelData(stack, "ore_center_sectors", 6);
        center.construct(stack, false);
        ports = CenterFixtureGeometry.towerPorts();
        for (int i = 0; i < 4; i++) energy.add(placePort(world, ItemList.Hatch_Energy_UXV.get(1)));
        steam = (MTEHatchInput) placePort(world, GTSRItemList.OverpressureTurbineInputHatch.get(1)).getMetaTileEntity();
        water.add(nativeFluid(world));
        inputs.add(nativeInputBus(world));
        outputs.add(nativeOutputBus(world));
        fluidOutputs.add(nativeFluidOutput(world));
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
            List<MTEHatchInput> bank = spent.getKey() == speedType ? speed
                : spent.getKey() == parallelType ? parallel : water;
            require(bank != water || spent.getKey() == FluidRegistry.WATER, "Unexpected calibration ingredient");
            long capacity = bank.stream()
                .mapToLong(MTEHatchInput::getCapacity)
                .sum();
            while (capacity < spent.getValue() * 1.25) {
                MTEHatchInput hatch = nativeFluid(world);
                bank.add(hatch);
                capacity += hatch.getCapacity();
            }
        }
        long slots = outputs.get(0)
            .getAEInventory()
            .getSlots();
        long needed = 0;
        NBTTagList savedItems = preparation.getTagList("Outputs", 10);
        for (int i = 0; i < savedItems.tagCount(); i++) {
            NBTTagCompound saved = savedItems.getCompoundTagAt(i);
            ItemStack item = ItemStack.loadItemStackFromNBT(saved);
            require(item != null, "Preparation output disappeared");
            item.stackSize = saved.getInteger("Quantity");
            long limit = outputs.get(0)
                .getAEInventory()
                .getAESlotLimit(0, AEItemStack.create(item));
            require(limit > 0, "Compressed output has no capacity for " + key(item));
            needed += 1 + ((long) Math.ceil(item.stackSize * 1.25) - 1) / limit;
        }
        while (slots < Math.max(2048, needed + 64)) {
            MTEHatchOutputBusCompressed next = nativeOutputBus(world);
            outputs.add(next);
            slots += next.getAEInventory()
                .getSlots();
        }
        int tanks = 1;
        int fluidCapacity = fluidOutputs.get(0)
            .getCapacity();
        NBTTagList savedOutputFluids = preparation.getTagList("OutputFluids", 10);
        for (int i = 0; i < savedOutputFluids.tagCount(); i++) {
            FluidStack fluid = FluidStack.loadFluidStackFromNBT(savedOutputFluids.getCompoundTagAt(i));
            require(fluid != null, "Preparation fluid output disappeared");
            tanks += (int) Math.ceil(fluid.amount * 1.25 / fluidCapacity) + 1;
        }
        while (fluidOutputs.size() < tanks) fluidOutputs.add(nativeFluidOutput(world));

        int inputSlots = inputs.get(0)
            .getAEInventory()
            .getSlots();
        while (inputSlots < VARIETIES) {
            MTEHatchInputBusCompressed next = nativeInputBus(world);
            inputs.add(next);
            inputSlots += next.getAEInventory()
                .getSlots();
        }
    }

    private MTEHatchInputBusCompressed nativeInputBus(WorldServer world) {
        return (MTEHatchInputBusCompressed) placePort(world, ItemList.CompressedInputBusUXV.get(1)).getMetaTileEntity();
    }

    private MTEHatchOutputBusCompressed nativeOutputBus(WorldServer world) {
        return (MTEHatchOutputBusCompressed) placePort(world, ItemList.CompressedOutputBusUXV.get(1))
            .getMetaTileEntity();
    }

    private MTEHatchOutput nativeFluidOutput(WorldServer world) {
        return (MTEHatchOutput) placePort(world, ItemList.Hatch_Output_MAX.get(1)).getMetaTileEntity();
    }

    private MTEHatchInput nativeFluid(WorldServer world) {
        return (MTEHatchInput) placePort(world, ItemList.Hatch_Input_MAX.get(1)).getMetaTileEntity();
    }

    private IGregTechTileEntity placePort(WorldServer world, ItemStack stack) {
        require(port < ports.size(), "No legal tower ports left");
        int[] p = ports.get(port++);
        return TestLabFixtures.machine(world, x + p[0], y + p[1], z + p[2], stack.getItemDamage());
    }

    private void stock() {
        int placed = 0;
        for (MTEHatchInputBusCompressed bus : inputs) {
            var inventory = bus.getAEInventory();
            for (int slot = 0; slot < inventory.getSlots() && placed < VARIETIES; slot++) {
                ItemStack ore = ores.get(placed++);
                var current = inventory.getAEStackInSlot(slot);
                long residue = current == null ? 0 : current.getStackSize();
                require(current == null || key(current.getItemStack()).equals(key(ore)), "Input slot changed identity");
                var item = AEItemStack.create(ore)
                    .setStackSize(OFFER_PER_ORE - residue);
                require(
                    inventory.insertAEItem(slot, item, false, false) == null,
                    "Compressed input rejected test supply");
            }
        }
        require(placed == VARIETIES, "Input buses held only " + placed + " ore types");
        previousStock.clear();
        for (ItemStack ore : ores) previousStock.put(key(ore), (long) OFFER_PER_ORE);
    }

    private Map<String, Long> inputStock() {
        Map<String, Long> result = new LinkedHashMap<>();
        for (MTEHatchInputBusCompressed bus : inputs) {
            var inventory = bus.getAEInventory();
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                var item = inventory.getAEStackInSlot(slot);
                if (item != null) result.merge(key(item.getItemStack()), item.getStackSize(), Long::sum);
            }
        }
        return result;
    }

    private void observeUnpaidPreparation() {
        NBTTagCompound status = center.operationStatus();
        if (!status.getBoolean("Preprocessing")) return;
        // The fixture callback can run after commit; require the sequence before interpreting GT's mirror.
        if (center.batchSequence() != lastSequence) return;
        preparationSamples++;
        require(
            controller.isActive() && center.maxProgresstime() == 10 && center.getProgresstime() <= 9,
            "Unpaid preparation did not expose native active 0..9/10 progress");
        require(
            inputStock().equals(previousStock) && center.mOutputItems == null,
            "Preparation took ore or published a paid output before commit");
        require(
            realEnergy == 0 && realSteam == 0 && realWater == 0 && realSpeed == 0 && realParallel == 0,
            "Unpaid preparation consumed a physical supply");
        checkedUnpaidPreparation = true;
    }

    private void beginBatch(int tick) {
        require(pending == null && center.batchSequence() == lastSequence + 1, "Overlapping or skipped batch");
        lastSequence++;
        started++;
        Map<String, Long> residueByOre = inputStock(), batchDebits = new LinkedHashMap<>();
        long roots = 0;
        for (var stock : previousStock.entrySet()) {
            long debit = stock.getValue() - residueByOre.getOrDefault(stock.getKey(), 0L);
            require(debit > 0, "Saturated batch omitted a native ore identity: " + stock.getKey());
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
        require(
            center.maxProgresstime() <= 200 && batch.getInteger("CenterBatchModifier") == 200,
            "Combined recipe did not use the current default 200 tick batch window");
        require(
            batch.getInteger("CenterSteamKind") == SteamGrade.DENSE_SUPERCRITICAL_STEAM.ordinal(),
            "Wrong paid steam type");
        long density = SteamGrade.DENSE_SUPERCRITICAL_STEAM.getDivisor();
        expectedEnergy += batch.getLong("CenterEnergy");
        expectedSteam += (batch.getLong("CenterSteam") + density - 1) / density;
        int[] additives = batch.getIntArray("CenterBoostFluids");
        int chargedRounds = (int) (1 + (roots - 1) / parallelLimit);
        require(batch.getInteger("CenterBatchRounds") == chargedRounds, "Incorrect number of combined work rounds");
        require(
            additives[0] == chargedRounds * 135 && additives[1] == chargedRounds * 108,
            "Combined work rounds were not fully paid");
        expectedSpeed += additives[0];
        expectedParallel += additives[1];
        pending = new LinkedHashMap<>();
        require(center.mOutputItems != null, "Paid batch had no expected items");
        for (ItemStack item : center.mOutputItems) pending.merge(key(item), (long) item.stackSize, Long::sum);
        pendingFluid = new LinkedHashMap<>();
        if (center.mOutputFluids != null) for (FluidStack fluid : center.mOutputFluids) pendingFluid.merge(
            fluid.getFluid()
                .getName(),
            (long) fluid.amount,
            Long::sum);
        Map<String, Object> info = new LinkedHashMap<>();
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
        if (started < CYCLES) stock();
        else {
            // Keep the paid seventh batch running, but prevent its unused fixture stock becoming an eighth batch.
            for (MTEHatchInputBusCompressed bus : inputs) {
                var inventory = bus.getAEInventory();
                for (int slot = 0; slot < inventory.getSlots(); slot++) {
                    var item = inventory.getAEStackInSlot(slot);
                    if (item == null) continue;
                    var unused = inventory.extractAEItem(slot, item.getStackSize(), false, true);
                    finalUnusedStock.merge(key(unused.getItemStack()), unused.getStackSize(), Long::sum);
                }
            }
        }
        phaseSince = tick;
    }

    private void settle(int tick) {
        Map<String, Long> items = new LinkedHashMap<>();
        for (MTEHatchOutputBusCompressed bus : outputs) {
            var inventory = bus.getAEInventory();
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                var item = inventory.getAEStackInSlot(slot);
                if (item == null) continue;
                var extracted = inventory.extractAEItem(slot, item.getStackSize(), false, true);
                items.merge(key(extracted.getItemStack()), extracted.getStackSize(), Long::sum);
            }
        }
        if (items.isEmpty()) return;
        require(items.equals(pending), "Incomplete physical batch output");
        Map<String, Long> fluids = new LinkedHashMap<>();
        for (MTEHatchOutput hatch : fluidOutputs) {
            FluidStack stack = hatch.getFluid();
            if (stack == null) continue;
            fluids.merge(
                stack.getFluid()
                    .getName(),
                (long) stack.amount,
                Long::sum);
            hatch.setFillableStack(null);
        }
        require(fluids.equals(pendingFluid), "Incomplete physical fluid output");
        items.forEach((key, amount) -> delivered.merge(key, amount, Long::sum));
        pending = null;
        batches.get(finished++)
            .put("deliveredTick", tick);
        batches.get(finished - 1)
            .put(
                "deliveredWorldTick",
                controller.getWorld()
                    .getTotalWorldTime());
        if (finished == 1) {
            warmEnd = tick;
            coldEndTick = controller.getWorld()
                .getTotalWorldTime();
        }
        phaseSince = tick;
    }

    private void replenish() {
        for (IGregTechTileEntity hatch : energy) {
            long charge = hatch.getEUCapacity() - hatch.getStoredEU();
            if (charge > 0)
                require(hatch.increaseStoredEnergyUnits(charge, false), "Native energy hatch did not refill");
            realEnergy += charge;
        }
        realSteam += fill(steam, steamType);
        for (MTEHatchInput hatch : speed) realSpeed += fill(hatch, speedType);
        for (MTEHatchInput hatch : parallel) realParallel += fill(hatch, parallelType);
        for (MTEHatchInput hatch : water) realWater += fill(hatch, FluidRegistry.WATER);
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
            checkedUnpaidPreparation && preparationSamples > 0,
            "Cold window did not observe natural unpaid preparation with unchanged supplies");
        require(
            realEnergy == expectedEnergy && realSteam == expectedSteam && realWater > 0,
            "Native EU, steam or water receipt is inconsistent");
        require(realSpeed == expectedSpeed && realParallel == expectedParallel, "Boost stock does not match receipts");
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
        details.put("preset", "regular-MPMC");
        details.put("presetName", graph.name);
        details.put("presetNodes", graph.nodes.size());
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
        details.put("coldRequestToDeliveredTicks", warmEnd - requestTick);
        details.put("unpaidPreparationSamples", preparationSamples);
        details.put("unpaidPreparationKeptInputsAndSupplies", checkedUnpaidPreparation);
        details.put("oreIdentities", debits.size());
        details.put(
            "oreMaterials",
            ores.stream()
                .map(CenterFixtureGeometry::oreMaterial)
                .distinct()
                .count());
        details.put("oreTotal", totalRoots);
        details.put("offeredRootsPerBatch", OFFERED_ROOTS);
        details.put("offeredPerMaterial", OFFER_PER_ORE);
        details.put("actualInputDebits", accepted);
        details.put("unconsumedOwnedFixtureOreRemovedAfterLastAdmission", finalUnusedStock);
        details.put("preparedRoots", preparation.getInteger("Roots"));
        details.put("preparedCapacity", preparation.getInteger("Capacity"));
        details.put("preparedExecutions", preparation.getInteger("Executions"));
        details.put("preparedWeightedTicks", preparation.getDouble("WeightedTicks"));
        details.put("inputItemBusses", inputs.size());
        details.put("outputItemBusses", outputs.size());
        details.put("physicalHatches", port);
        details.put(
            "waterTankCapacityL",
            water.stream()
                .mapToLong(MTEHatchInput::getCapacity)
                .sum());
        details.put(
            "speedTankCapacityL",
            speed.stream()
                .mapToLong(MTEHatchInput::getCapacity)
                .sum());
        details.put(
            "parallelTankCapacityL",
            parallel.stream()
                .mapToLong(MTEHatchInput::getCapacity)
                .sum());
        details.put("physicalSizingMargin", 1.25);
        details.put("inputEuPerTick", center.getMaxInputEu());
        details.put("nativeBatchMode", center.isBatchModeEnabled());
        long warmTicks = lastWindowTick - coldEndTick;
        details.put("warmBatches", CYCLES - 1);
        details.put("warmMeasuredTicks", warmTicks);
        details.put("sustainedOrePerTick", (double) warmRoots / warmTicks);
        details.put(
            "coldOrePerTick",
            ((Number) batches.get(0)
                .get("rawOre")).doubleValue() / (warmEnd - requestTick));
        details.put("multipleOfLegacyUpperBound", warmRoots * 20.0 / warmTicks / 4096);
        details.put("batches", batches);
        details.put("spent", Arrays.asList(realEnergy, realSteam, realWater, realSpeed, realParallel));
        Map<String, Object> spent = new LinkedHashMap<>();
        spent.put("energyEU", realEnergy);
        spent.put("steamL", realSteam);
        spent.put("waterL", realWater);
        spent.put("speedFluidL", realSpeed);
        spent.put("parallelFluidL", realParallel);
        details.put("physicalPayments", spent);
        Map<String, Object> coldTiming = timing.snapshotWindow(firstWindowTick, coldEndTick);
        Map<String, Object> warmTiming = timing.snapshotWindow(coldEndTick, lastWindowTick);
        require(
            ((Number) coldTiming.get("commitCalls")).longValue() > 0
                && ((Number) warmTiming.get("commitCalls")).longValue() >= CYCLES - 1,
            "Business windows omitted native commit timing");
        details.put("coldTiming", coldTiming);
        details.put("warmTiming", warmTiming);
        details.put("sharedColdDeliveryAndWarmAdmissionWorldTick", coldEndTick);
        details.put("timing", timing.snapshotWindow(firstWindowTick, lastWindowTick));
        timing.finishWindow(Collections.singletonList(new LinkedHashMap<>()));
        boolean reachedTarget = ((Number) details.get("multipleOfLegacyUpperBound")).doubleValue() >= 200;
        return new TestLabReport.Result(
            reachedTarget ? TestLabReport.Status.PASS : TestLabReport.Status.FAIL,
            reachedTarget ? "Native mixed-ore throughput reached 200x the legacy upper bound"
                : "Native mixed-ore throughput below 200x the legacy upper bound",
            details);
    }

    private static String key(ItemStack item) {
        return Item.itemRegistry.getNameForObject(item.getItem()) + "/" + item.getItemDamage();
    }

    @Override
    public void stop(WorldServer world) {
        if (timing != null) timing.stop();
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

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
