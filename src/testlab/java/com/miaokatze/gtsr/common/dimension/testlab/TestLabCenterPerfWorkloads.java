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

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.items.CenterModuleItems;
import com.miaokatze.gtsr.common.machine.base.MTEHatchHighPressureSteamInput;
import com.miaokatze.gtsr.common.machine.base.SteamGrade;
import com.miaokatze.gtsr.common.machine.orecenter.CenterFixtureGeometry;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;
import com.miaokatze.gtsr.common.machine.orecenter.CenterProcess;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;

import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

/**
 * Dedicated Stage 3 performance workloads for the Ore Integration Center:
 * empty idle, modules-installed idle, long output stall/backpressure, and burst wakeup latency.
 */
final class TestLabCenterPerfWorkloads implements TestLabTask {

    static final String EMPTY_IDLE_ID = "perf.ore_integration_center.empty_idle";
    static final String MODULES_IDLE_ID = "perf.ore_integration_center.modules_idle";
    static final String LONG_OUTPUT_STALL_ID = "perf.ore_integration_center.long_output_stall";
    static final String BURST_WAKEUP_ID = "perf.ore_integration_center.burst_wakeup";

    enum Mode {

        EMPTY_IDLE(EMPTY_IDLE_ID, "Ore integration center empty-machine idle steady-state", 1, 80, 400),
        MODULES_IDLE(MODULES_IDLE_ID, "Ore integration center modules-installed idle steady-state", 1, 80, 400),
        LONG_OUTPUT_STALL(LONG_OUTPUT_STALL_ID, "Ore integration center long output stall/backpressure steady-state", 1,
            40, 400),
        BURST_WAKEUP(BURST_WAKEUP_ID, "Ore integration center simultaneous burst wakeup latency", 3, 100, 400);

        final String id;
        final String displayName;
        final int machineCount;
        final int warmupTicks;
        final int measureTicks;

        Mode(String id, String displayName, int machineCount, int warmupTicks, int measureTicks) {
            this.id = id;
            this.displayName = displayName;
            this.machineCount = machineCount;
            this.warmupTicks = warmupTicks;
            this.measureTicks = measureTicks;
        }
    }

    private static final int ORE_COUNT = 8, STEAM_TARGET = 4096;
    private static final int HEIGHT_STEP = 64, FIXTURE_CHUNK_SPAN = 208;
    private static final int[] BURST_TICKS = { 20, 120, 220, 320 };

    private final Mode mode;
    private final Machine[] machines;
    private final IGregTechTileEntity[] observed;
    private final List<Integer> wakeupLatencies = new ArrayList<>();
    private List<int[]> footprint;
    private TestLabCenterTickSamples samples;
    private int originX, originZ, builtCount, cursor, phase, phaseTick, nextBurst;
    private ItemStack ore, product;
    private int expectedOutput;
    private Map<String, Object> measuredWindow;
    private boolean fixturesStopped, restoring, stallDrained;

    TestLabCenterPerfWorkloads(Mode mode) {
        this.mode = mode;
        this.machines = new Machine[mode.machineCount];
        this.observed = new IGregTechTileEntity[mode.machineCount];
    }

    static List<TestLabTask> all() {
        List<TestLabTask> list = new ArrayList<>(Mode.values().length);
        for (Mode mode : Mode.values()) list.add(new TestLabCenterPerfWorkloads(mode));
        return list;
    }

    @Override
    public String id() {
        return mode.id;
    }

    @Override
    public String displayName() {
        return mode.displayName;
    }

    @Override
    public int timeoutTicks() {
        return 4500;
    }

    @Override
    public void start(WorldServer world, int x, int y, int z) {
        require(world.provider instanceof TestLabWorldProvider, "Expected the owned Lab dimension");
        footprint = CenterFixtureGeometry.oneSector();
        for (int[] offset : footprint) {
            require(
                120 + offset[0] >= 0 && 120 + offset[0] < FIXTURE_CHUNK_SPAN
                    && 36 + offset[2] >= 0
                    && 36 + offset[2] < FIXTURE_CHUNK_SPAN,
                "Ore center footprint crosses its forced chunk window");
            require(offset[1] >= -2 && offset[1] < HEIGHT_STEP - 2, "Vertical ore center footprints overlap");
        }
        require(y + HEIGHT_STEP * machines.length - 3 < world.getHeight(), "Ore center exceeds dimension height");
        originX = x;
        originZ = z;
        Arrays.fill(observed, null);
        for (int i = 0; i < machines.length; i++) machines[i] = new Machine(x + 120, y + i * HEIGHT_STEP, z + 36);
        wakeupLatencies.clear();
        builtCount = cursor = phase = phaseTick = nextBurst = 0;
        measuredWindow = null;
        fixturesStopped = restoring = stallDrained = false;
        ore = GTOreDictUnificator.get(OrePrefixes.rawOre, Materials.Copper, ORE_COUNT);
        require(ore != null, "Missing GT copper");
        GTRecipe recipe = RecipeMaps.maceratorRecipes.findRecipeQuery()
            .items(ore.copy())
            .voltage(32L)
            .find();
        require(recipe != null && recipe.getOutputChance(0) == 10000, "Missing deterministic GT copper product");
        product = recipe.mOutputs[0].copy();
        expectedOutput = ORE_COUNT * product.stackSize;
        samples = new TestLabCenterTickSamples(world, observed);
        samples.start();
    }

    @Override
    public TestLabReport.Result tick(WorldServer world, int elapsedTicks) {
        if (restoring) return TestLabFixtures.tickReset(world) ? restored(world) : null;

        // Phase 0: build & configure all machines for this workload.
        if (phase == 0) {
            Machine pending = machines[builtCount];
            if (pending.controller == null) {
                prepareNext(world, pending);
                return null;
            }
            if (!pending.center.mMachine) return null;
            if (mode != Mode.EMPTY_IDLE) {
                if (!pending.crusher) {
                    if (pending.center.installModuleFromBus(1)) {
                        require(pending.input.getStackInSlot(0) == null, "Crusher pack was not paid by input bus");
                        pending.crusher = true;
                        pending.input.setInventorySlotContents(0, CenterModuleItems.stack(CenterModule.LOGISTICS, 1));
                    }
                    return null;
                }
                if (!pending.logistics) {
                    if (pending.center.installModuleFromBus(3)) {
                        require(pending.input.getStackInSlot(0) == null, "Logistics pack was not paid by input bus");
                        pending.logistics = true;
                        require(
                            pending.center.setGraphs(
                                Collections.singletonList(
                                    new CenterGraph(
                                        7,
                                        true,
                                        Collections.singletonList("rawOreCopper"),
                                        Collections.singletonList(
                                            new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.BUS))))),
                            "Controller rejected valid copper graph");
                        pending.fillSteam();
                    }
                    return null;
                }
            } else {
                pending.fillSteam();
            }
            observed[builtCount] = pending.controller;
            pending.controller.enableWorking();
            builtCount++;
            cursor = 0;
            if (builtCount == machines.length) {
                phase = mode == Mode.LONG_OUTPUT_STALL ? 1 : 2;
                phaseTick = 0;
                if (mode == Mode.LONG_OUTPUT_STALL) {
                    machines[0].feedOre();
                }
            }
            return null;
        }

        // Phase 1 (LONG_OUTPUT_STALL only): wait for 1 batch to admit, then fill output bus with blockers.
        if (phase == 1) {
            Machine m = machines[0];
            if (m.center.batchSequence() == m.initialSequence) return null;
            m.fillOutputBlockers();
            phase = 2;
            phaseTick = 0;
            return null;
        }

        // Phase 2: warmup ticks to settle into steady state (idle backoff or output stall).
        if (phase == 2) {
            if (++phaseTick < mode.warmupTicks) return null;
            for (Machine m : machines) m.beginWindow();
            samples.beginWindow(machines.length, mode.measureTicks);
            phase = 3;
            phaseTick = 0;
            return null;
        }

        // Phase 3: measurement window.
        if (phase == 3) {
            if (mode == Mode.BURST_WAKEUP) {
                tickBurstWakeup();
            }
            if (samples.isComplete()) {
                List<Map<String, Object>> machineRows = new ArrayList<>(machines.length);
                for (Machine m : machines) machineRows.add(m.measured());
                measuredWindow = samples.finishWindow(machineRows, false, false);
                if (mode == Mode.EMPTY_IDLE || mode == Mode.MODULES_IDLE) {
                    require(
                        machines[0].center.batchSequence() == 0,
                        mode.id + " unexpectedly admitted a batch while idle");
                }
                if (mode == Mode.LONG_OUTPUT_STALL) {
                    machines[0].clearOutput();
                    phase = 4;
                    phaseTick = 0;
                    return null;
                }
                beginRestore(world);
            }
            return null;
        }

        // Phase 4 (LONG_OUTPUT_STALL only): verify blocked paid batch drains cleanly after unblock.
        if (phase == 4) {
            Machine m = machines[0];
            int actual = m.countProduct();
            if (actual < expectedOutput) {
                require(++phaseTick < 200, "Stalled batch did not drain after output bus was cleared");
                return null;
            }
            require(actual == expectedOutput, "Unblocked output bus received unexpected product count: " + actual);
            require(
                m.center.batchSequence() == m.initialSequence + 1,
                "Stall recovery double-debited an additional batch");
            stallDrained = true;
            beginRestore(world);
        }
        return null;
    }

    private void tickBurstWakeup() {
        int windowTick = samples.count();
        if (nextBurst < BURST_TICKS.length && windowTick >= BURST_TICKS[nextBurst]) {
            nextBurst++;
            for (Machine m : machines) {
                m.clearOutput();
                m.fillSteam();
                m.feedOre();
                m.pendingWakeupTick = windowTick;
            }
        }
        for (Machine m : machines) {
            if (m.pendingWakeupTick >= 0 && m.center.batchSequence() > m.initialSequence) {
                wakeupLatencies.add(Math.max(0, windowTick - m.pendingWakeupTick));
                m.pendingWakeupTick = -1;
            }
            if (m.countProduct() >= expectedOutput) {
                m.completed++;
                m.clearOutput();
            }
        }
    }

    private void beginRestore(WorldServer world) {
        stopFixtures();
        restoring = true;
        TestLabFixtures.reset(world, originX, originZ);
    }

    private TestLabReport.Result restored(WorldServer world) {
        restoring = false;
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("world", world.provider.dimensionId);
        detail.put("workload", mode.name());
        detail.put("warmupTicks", mode.warmupTicks);
        detail.put("measureTicks", mode.measureTicks);
        detail.put("machineCount", machines.length);
        detail.put("window", measuredWindow);
        if (mode == Mode.LONG_OUTPUT_STALL) {
            detail.put("stallDrainedCleanly", stallDrained);
        }
        if (mode == Mode.BURST_WAKEUP) {
            require(!wakeupLatencies.isEmpty(), "No burst wakeups were observed");
            int[] sorted = wakeupLatencies.stream()
                .mapToInt(Integer::intValue)
                .sorted()
                .toArray();
            Map<String, Object> latency = new LinkedHashMap<>();
            latency.put("bursts", BURST_TICKS.length);
            latency.put("samples", sorted.length);
            latency.put("minTicks", sorted[0]);
            latency.put("p50Ticks", sorted[(int) Math.ceil(sorted.length * 0.50) - 1]);
            latency.put("p95Ticks", sorted[(int) Math.ceil(sorted.length * 0.95) - 1]);
            latency.put("maxTicks", sorted[sorted.length - 1]);
            detail.put("wakeupLatency", latency);
        }
        detail.put("fixtureRestore", "verified canonical terrain at journaled positions in this case's worksite");
        return new TestLabReport.Result(TestLabReport.Status.PASS, mode.displayName + " completed", detail);
    }

    private void prepareNext(WorldServer world, Machine machine) {
        int end = Math.min(footprint.size(), cursor + 2048);
        while (cursor < end) {
            int[] offset = footprint.get(cursor++);
            int x = machine.x + offset[0], y = machine.y + offset[1], z = machine.z + offset[2];
            checkTerrain(world, x, y, z);
            TestLabFixtures.track(world, x, y, z);
        }
        if (cursor != footprint.size()) return;
        checkTerrain(world, machine.x, machine.y, machine.z);
        machine.place(world);
    }

    private static void checkTerrain(WorldServer world, int x, int y, int z) {
        require(
            world.getChunkProvider()
                .chunkExists(x >> 4, z >> 4),
            "Fixture coordinate has no owned loaded chunk");
        Block expected = y == 63 ? Blocks.stone : y == 64 ? Blocks.quartz_block : Blocks.air;
        if (world.getBlock(x, y, z) != expected || world.getTileEntity(x, y, z) != null)
            throw new IllegalStateException("Fixture footprint already occupied at " + x + "," + y + "," + z);
    }

    @Override
    public void stop(WorldServer world) {
        if (restoring) TestLabFixtures.cancelReset();
        restoring = false;
        stopFixtures();
    }

    private void stopFixtures() {
        if (samples != null) {
            samples.stop();
            samples = null;
        }
        if (fixturesStopped) return;
        for (Machine machine : machines) if (machine != null) machine.stop();
        fixturesStopped = true;
    }

    @Override
    public String performancePhase() {
        return restoring ? "orecenter.perf.restore"
            : samples != null && samples.isRecording() ? "orecenter.perf.measure" : "orecenter.perf.prepare";
    }

    @Override
    public String debug(WorldServer world) {
        return "mode=" + mode.name()
            + " phase="
            + phase
            + " built="
            + builtCount
            + " sampled="
            + (samples == null ? 0 : samples.count())
            + " restoring="
            + restoring;
    }

    private final class Machine {

        final int x, y, z;
        boolean crusher, logistics;
        IGregTechTileEntity controller, input, output;
        MTEMineralIntegrationCenter center;
        MTEHatchHighPressureSteamInput steam;
        int completed, startCompleted, pendingWakeupTick = -1;
        long initialSequence, supplied, startConsumed;

        Machine(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        void place(WorldServer world) {
            ItemStack centerStack = GTSRItemList.OreIntegrationCenter.get(1);
            controller = TestLabFixtures.machine(world, x, y, z, centerStack.getItemDamage());
            controller.disableWorking();
            center = (MTEMineralIntegrationCenter) controller.getMetaTileEntity();
            center.construct(centerStack, false);
            input = placeHatch(world, 5, ItemList.Hatch_Input_Bus_LV);
            output = placeHatch(world, -5, ItemList.Hatch_Output_Bus_LV);
            placeHatch(world, 3, ItemList.Hatch_Input_IV);
            placeHatch(world, -3, ItemList.Hatch_Output_LV);
            steam = (MTEHatchHighPressureSteamInput) TestLabFixtures
                .machine(
                    world,
                    x + 7,
                    y,
                    z,
                    GTSRItemList.HighPressureSteamHatch.get(1)
                        .getItemDamage())
                .getMetaTileEntity();
            TestLabFixtures.machine(
                world,
                x - 7,
                y,
                z,
                GTSRItemList.SteamCoolingHatch.get(1)
                    .getItemDamage());
            if (mode != Mode.EMPTY_IDLE) {
                input.setInventorySlotContents(0, CenterModuleItems.stack(CenterModule.CRUSHER, 1));
            }
        }

        private IGregTechTileEntity placeHatch(WorldServer world, int dx, ItemList item) {
            return TestLabFixtures.machine(
                world,
                x + dx,
                y,
                z,
                item.get(1)
                    .getItemDamage());
        }

        void fillSteam() {
            int missing = STEAM_TARGET - remainingSteam();
            if (missing <= 0) return;
            FluidStack dense = FluidRegistry.getFluidStack(SteamGrade.DENSE_STEAM.getFluidName(), missing);
            require(
                dense != null && steam.fill(ForgeDirection.UNKNOWN, dense, true) == dense.amount,
                "Native input hatch rejected dense steam");
            supplied += dense.amount;
        }

        void feedOre() {
            fillSteam();
            initialSequence = center.batchSequence();
            input.setInventorySlotContents(0, ore.copy());
        }

        void fillOutputBlockers() {
            for (int slot = 0; slot < output.getSizeInventory(); slot++) {
                output.setInventorySlotContents(slot, new ItemStack(Items.stick, 64));
            }
        }

        void clearOutput() {
            clear(output);
        }

        int countProduct() {
            int total = 0;
            for (int slot = 0; slot < output.getSizeInventory(); slot++) {
                ItemStack stack = output.getStackInSlot(slot);
                if (GTUtility.areStacksEqual(stack, product, false)) total += stack.stackSize;
            }
            return total;
        }

        int remainingSteam() {
            FluidStack remaining = steam.getFillableStack();
            return remaining == null ? 0 : remaining.amount;
        }

        void beginWindow() {
            startCompleted = completed;
            startConsumed = supplied - remainingSteam();
        }

        Map<String, Object> measured() {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("controller", Arrays.asList(x, y, z));
            row.put("batchSequence", center.batchSequence());
            row.put("completedBatches", completed - startCompleted);
            row.put("denseSteamConsumed", supplied - remainingSteam() - startConsumed);
            row.put(
                "idleReason",
                center.idleReason()
                    .name());
            return row;
        }

        void stop() {
            if (controller != null) controller.disableWorking();
            if (steam != null) steam.setFillableStack(null);
            clear(input);
            clear(output);
            if (crusher) CenterFixtureGeometry.release(controller, 1);
            if (logistics) CenterFixtureGeometry.release(controller, 3);
        }

        private void clear(IGregTechTileEntity bus) {
            if (bus == null) return;
            for (int slot = 0; slot < bus.getSizeInventory(); slot++) bus.setInventorySlotContents(slot, null);
        }
    }
}
