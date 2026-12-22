// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import net.minecraft.init.Items;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.isotope.Beam;
import com.miaokatze.gtsr.common.isotope.IsotopeMaterialChecks;
import com.miaokatze.gtsr.common.isotope.IsotopeMaterials;
import com.miaokatze.gtsr.common.isotope.ReactorRecipes;
import com.miaokatze.gtsr.common.isotope.SingularityLeadBox;
import com.miaokatze.gtsr.common.isotope.SingularityLeadTile;
import com.miaokatze.gtsr.common.isotope.ThermalCycle.Setting;
import com.miaokatze.gtsr.common.machine.MTEFluidFuelReactor;
import com.miaokatze.gtsr.common.machine.MTEIsotopeSource;
import com.miaokatze.gtsr.common.machine.base.MTESingularityModeMachineBase;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalOutputME;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualSpace;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchEnergyDebug;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBusDebug;
import gregtech.api.metatileentity.implementations.MTEHatchInputDebug;
import gregtech.api.metatileentity.implementations.MTEHatchMultiInput;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.util.GTModHandler;
import gtPlusPlus.core.item.materials.DustDecayable;

/** Explicit, journalled commissioning in the isolated dimension. No player inventories are used. */
final class TestLabIsotopeIndustry implements TestLabTask {

    static final String ID = "isotope.industry";
    private SingularityLeadTile box;
    private int phase, start, x, y, z;
    private IGregTechTileEntity tile, energy, output;
    private MTEMultiBlockBase machine;
    private TestLabStructure structure;
    private MTEHatchMultiInput fuel;
    private MTEHatchInput water, coolant;
    private MTEHatchCriticalOutputME waste;
    private MTEHatchOutput warm;
    private final java.util.List<MTEHatchOutput> steam = new java.util.ArrayList<>();
    private ReactorRecipes.Cycle cycle;
    private IInventory sourceBus;
    private MTEHatchInput medium;
    private boolean sampledSupply;
    private int pausedAt, removed, pausedProgress;
    private final TestLabDecayWarehouse warehouse = new TestLabDecayWarehouse();
    private long supplied, expectedSteam;
    private static final Setting DENSE = new Setting(700, 500);
    private long expectedCoolant;
    private int waterPerTick;
    private int stationX, stationZ, detachedAtStart;
    private TestLabReport.Result completed;

    public String id() {
        return ID;
    }

    public String displayName() {
        return "Isotope industry commissioning";
    }

    public int timeoutTicks() {
        return 12000;
    }

    public void start(WorldServer world, int originX, int originY, int originZ) {
        TestLabFixtures.attach(world);
        auditNodes("start");
        stationX = originX;
        stationZ = originZ;
        IsotopeMaterialChecks.verify();
        x = originX + 80;
        y = originY + 12;
        z = originZ + 48;
        int bx = x - 12;
        TestLabFixtures.track(world, bx, y, z);
        world.setBlock(bx, y, z, GameRegistry.findBlock("gtsr", SingularityLeadBox.KEY), 0, 2);
        box = (SingularityLeadTile) world.getTileEntity(bx, y, z);
        if (box.getAccessibleSlotsFromSide(1).length != 60 || box.canInsertItem(59, new ItemStack(Items.stick), 1))
            throw new IllegalStateException("Lead box insertion filter");
        for (int i = 0; i < 60; i++) {
            var dust = IsotopeMaterials.item("nuclide_mo103", 0, 1);
            if (!box.canInsertItem(i, dust, 1)) throw new IllegalStateException("Cannot insert " + i);
            box.setInventorySlotContents(i, dust);
        }
        phase = 0;
    }

    private void setup(WorldServer world, MetaTileEntityID id) throws Exception {
        tile = TestLabFixtures.machine(world, x, y, z, id.ID);
        machine = (MTEMultiBlockBase) tile.getMetaTileEntity();
        structure = new TestLabStructure(world, machine, new ItemStack(Items.stick));
    }

    private IGregTechTileEntity install(ItemList item) throws Exception {
        var port = structure.install(
            item.get(1)
                .getItemDamage());
        if (port == null) throw new IllegalStateException("No position for " + item);
        port.enableWorking();
        return port;
    }

    private void form() throws Exception {
        if (!machine.getDefaultHasMaintenanceChecks() || TestLabStructure.checkStructure(machine, tile))
            throw new IllegalStateException("Expected an incomplete structure without maintenance");
        TestLabMachineTask.supplyMaintenance(install(ItemList.Hatch_AutoMaintenance));
        if (!TestLabStructure.checkStructure(machine, tile))
            throw new IllegalStateException(structure.describe() + " " + structure.diagnoseFailure());
        tile.enableWorking();
    }

    private void checkDebugInputs(MTEHatchInputBusDebug bus, MTEHatchInputDebug tank) {
        if (!machine.mInputBusses.contains(bus) || !machine.mInputHatches.contains(tank)
            || !machine.mEnergyHatches.contains(energy.getMetaTileEntity()))
            throw new IllegalStateException("Debug port binding");
        ItemStack sample = GTSRItemList.SteamEntangledSingularity.get(1);
        bus.finiteMode = true;
        bus.stackSizeParseAs = 3;
        bus.phantomHolder.setStackInSlot(0, sample);
        ItemStack paid = MTESingularityModeMachineBase.extractBusStack(bus, 0, sample, 5);
        if (paid == null || paid.stackSize != 3 || bus.getStackInSlot(0).stackSize != 3)
            throw new IllegalStateException("Debug input bus must retain its virtual supply");
        bus.phantomHolder.setStackInSlot(0, null);
        FluidStack fluid = Beam.NEUTRON.supply(100, 1);
        var slots = tank.getFluidList();
        slots[0] = gregtech.api.enums.Materials.Water.getFluid(1);
        slots[15] = fluid.copy();
        fluid.amount = 731;
        if (GTSRHatchFluidAccess.probeFluidAmount(tank, fluid) == null
            || GTSRHatchFluidAccess.drainFluidExact(tank, fluid) != 731
            || slots[15].amount != 1
            || slots[0].amount != 1)
            throw new IllegalStateException("Debug fluid supply must include the last configured fluid");
        slots[0] = slots[15] = null;
        if (GTSRHatchFluidAccess.drainFluidExact(tank, fluid) != 0)
            throw new IllegalStateException("Stale Debug supply");
    }

    public TestLabReport.Result tick(WorldServer world, int tick) throws Exception {
        if (phase == 9) {
            if (!warehouse.tick(tick - start)) return null;
            warehouse.stop();
            TestLabFixtures.reset(world, stationX, stationZ, 256, true);
            phase = 7;
        }
        if (phase == 7) {
            if (!TestLabFixtures.tickReset(world)) return null;
            auditNodes("reset");
            phase = 8;
            start = tick;
        }
        if (phase == 8) return tick - start >= 20 ? completed : null;
        if (energy != null && !(energy.getMetaTileEntity() instanceof MTEHatchEnergyDebug))
            ((BaseMetaTileEntity) energy).setStoredEU(energy.getEUCapacity());
        if (phase == 0) {
            if (tick < 5) return null;
            // Advance the native clock to each boundary, then let real world ticks replace the items.
            for (int i = 0; i < 60; i++) {
                var stack = box.getStackInSlot(i);
                if (!(stack.getItem() instanceof DustDecayable d)) continue;
                if (d.getTicks(stack) < 10) return null;
                stack.getTagCompound()
                    .getCompoundTag("TickableItem")
                    .setLong("Tick", d.maxTicks - 10);
            }
            phase = 1;
            start = tick;
            return null;
        }
        if (phase == 1) {
            if (tick - start < 3) return null;
            if (box.getStackInSlot(59)
                .getItem() instanceof DustDecayable) {
                phase = 0;
                return null;
            }
            for (int i = 0; i < 60; i++) {
                var item = box.getStackInSlot(i);
                if (!box.canExtractItem(i, item, 0) || !IsotopeMaterials.item("bartworks:gt.bwMetaGenerateddust", 78, 1)
                    .isItemEqual(box.decrStackSize(i, 1)) || box.getStackInSlot(i) != null)
                    throw new IllegalStateException("Lead box chain slot " + i);
            }
            GTSteamReborn.LOG.info("[GTSR] 60 world slots completed Mo/Tc/Ru/Rh decay");
            setup(world, MetaTileEntityID.SINGULARITY_NEUTRON_SOURCE);
            phase = 2;
            return null;
        }
        if (phase == 2) {
            if (!structure.buildTick()) return null;
            energy = install(ItemList.DebugEnergyHatch);
            ((MTEHatchEnergyDebug) energy.getMetaTileEntity()).setVoltageTier(5);
            var debugBus = (MTEHatchInputBusDebug) install(ItemList.Hatch_Input_Bus_Debug).getMetaTileEntity();
            var debugTank = (MTEHatchInputDebug) install(ItemList.Hatch_Input_Debug).getMetaTileEntity();
            var input = install(ItemList.Hatch_Input_Bus_IV);
            output = install(ItemList.Hatch_Output_Bus_IV);
            medium = (MTEHatchInput) install(ItemList.Hatch_Input_IV).getMetaTileEntity();
            sampledSupply = false;
            removed = 0;
            install(ItemList.Hatch_Output_IV);
            form();
            checkDebugInputs(debugBus, debugTank);
            sourceBus = (IInventory) input;
            sourceBus.setInventorySlotContents(0, GTSRItemList.SteamEntangledSingularity.get(1));
            start = tick;
            phase = 3;
            return null;
        }
        if (phase == 3) {
            var source = (MTEIsotopeSource) machine;
            boolean proton = source.isProton();
            Beam beam = proton ? Beam.PROTON : Beam.NEUTRON;
            int valid = proton ? 20 : 100, outside = proton ? 10 : 200;
            int minStart = beam.ratePerSecond(valid), full = beam.batchVolume(valid, proton ? 300 : 600);
            int age = tick - start;
            if (age <= 260) {
                if (source.sourceSeconds() != 0 || sourceBus.getStackInSlot(0) == null
                    || sourceBus.getStackInSlot(0).stackSize != 1)
                    throw new IllegalStateException("Singularity debited without a runnable recipe");
                if (age == 140) {
                    if (!source.mMachine || source.limit() < valid) throw new IllegalStateException("Source not ready");
                    source.selectEnergy(outside);
                    sourceBus.setInventorySlotContents(
                        1,
                        IsotopeMaterials.item(proton ? "nuclide_fe56" : "nuclide_zn68", 0, 8));
                    if (medium.fill(beam.supply(valid, full), true) != full)
                        throw new IllegalStateException("Source medium rejected");
                }
                if (age == 200 || age == 260) {
                    if (sourceBus.getStackInSlot(1) == null || sourceBus.getStackInSlot(1).stackSize != 8
                        || medium.getFluidAmount() != (age == 200 ? full : minStart - 1))
                        throw new IllegalStateException("Out-of-band or dry source consumed inputs");
                    if (age == 200) {
                        medium.drain(net.minecraftforge.common.util.ForgeDirection.UNKNOWN, full - minStart + 1, true);
                        source.selectEnergy(valid);
                    } else if (medium.fill(beam.supply(valid, full - minStart + 1), true) != full - minStart + 1)
                        throw new IllegalStateException("Cannot replenish source");
                }
                return null;
            }
            if (removed > 0) {
                if (source.mProgresstime != pausedProgress || source.workingEnergy() != valid)
                    throw new IllegalStateException("Unpaid source progress");
                if (tick - pausedAt >= 25) {
                    if (!source.waitingForSupply() || medium.getFluidAmount() != 0
                        || medium.fill(beam.supply(valid, removed), true) != removed)
                        throw new IllegalStateException("Source did not retain partial supply payment");
                    removed = 0;
                }
                return null;
            }
            if (source.waitingForSupply() && tick - pausedAt < 50) return null;
            if (source.mProgresstime > 0 && source.mMaxProgresstime > 0) {
                if (medium.getFluidAmount() != full - Beam.due(full, source.mProgresstime, source.mMaxProgresstime)
                    || source.workingEnergy() != valid) throw new IllegalStateException("Source progress accounting");
                if (!sampledSupply && Beam.due(full, source.mProgresstime + 1, source.mMaxProgresstime)
                    > Beam.due(full, source.mProgresstime, source.mMaxProgresstime)) {
                    sampledSupply = true;
                    source.selectEnergy(outside);
                    pausedAt = tick;
                    pausedProgress = source.mProgresstime;
                    removed = medium.getFluidAmount();
                    medium.drain(removed, true);
                }
            }
            var inv = (IInventory) output;
            int count = 0;
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (stack != null && IsotopeMaterials.item(proton ? "nuclide_co56" : "nuclide_zn69", 0, 1)
                    .isItemEqual(stack)) count += stack.stackSize;
            }
            if (count == 8) {
                if (source.sourceSeconds() <= 0 || sourceBus.getStackInSlot(0) != null
                    || !sampledSupply
                    || medium.getFluidAmount() != 0) throw new IllegalStateException("Missing source payment");
                sourceBus = null;
                GTSteamReborn.LOG.info("[GTSR] world activation {} x8 used {} L in {} ticks", beam, full, tick - start);
                tile.disableWorking();
                energy.disableWorking();
                energy = null;
                if (!proton) {
                    x += 18;
                    setup(world, MetaTileEntityID.SINGULARITY_PROTON_SOURCE);
                    phase = 2;
                    return null;
                }
                x -= 4;
                z += 48;
                setup(world, MetaTileEntityID.SINGULARITY_FLUID_REACTOR);
                populate(world);
                phase = 4;
                return null;
            }
            if (tick - start > 1150) throw new IllegalStateException(
                "Source output " + count + " progress " + machine.getMaxProgresstime() + " " + structure.describe());
        }
        if (phase == 4) {
            if (!structure.buildTick()) return null;
            form();
            cycle = ReactorRecipes.CYCLES.get("gtsr:ev-salt/tib-run");
            var reactor = (MTEFluidFuelReactor) machine;
            reactor.configure(DENSE.packed());
            var profile = cycle.profile(0);
            int ticks = DENSE.duration(profile);
            expectedSteam = 0;
            for (int n = 1; n <= ticks; n++) expectedSteam += DENSE.steamAt(profile, DENSE.temperature(100 * n));
            expectedCoolant = (DENSE.coolantUnits(profile) * ticks + 1999999) / 2000000;
            for (FluidStack part : cycle.recipe.mFluidInputs) if (fuel.fill(part.copy(), true) != part.amount)
                throw new IllegalStateException("Rejected fuel " + part);
            // Keep up with the peak dense steam flow so the test measures an uninterrupted warmup.
            waterPerTick = Math.toIntExact((DENSE.steamAt(profile, 100) * 1000 + 159) / 160);
            supplied = water.fill(GTModHandler.getDistilledWater(waterPerTick), true);
            if (supplied != waterPerTick) throw new IllegalStateException("Distilled water " + supplied);
            start = tick;
            phase = 5;
            return null;
        }
        if (phase == 5) {
            if (tick - start < 60) return null;
            for (FluidStack part : cycle.recipe.mFluidInputs)
                if (fuel.getFluidAmount(part) != part.amount) throw new IllegalStateException("Dry start spent fuel");
            if (produced() != 0 || water.getFluidAmount() != supplied) throw new IllegalStateException("Dry start");
            FluidStack helium = ReactorRecipes.coolant(0)
                .cold();
            helium.amount = (int) expectedCoolant;
            if (coolant.fill(helium, true) != helium.amount) throw new IllegalStateException("Rejected helium");
            GTSteamReborn.LOG.info("[GTSR] reactor formed with 39 ports, no debit without coolant");
            auditNodes("formed");
            phase = 6;
            start = tick;
            return null;
        }
        if (phase == 6) {
            long spent = Long.MAX_VALUE - waste.getRemainingCapacity();
            if (spent != 0) {
                long vapor = produced(), returned = warm.getFluidAmount();
                if (spent != 300000L || vapor != expectedSteam
                    || returned != expectedCoolant
                    || coolant.getFluidAmount() != 0
                    || supplied - water.getFluidAmount() != (expectedSteam * 1000 + 159) / 160
                    || fuel.getFluidAmount() != 0)
                    throw new IllegalStateException(
                        "Cycle accounting: " + spent + " " + vapor + " " + returned + " " + supplied);
                completed = new TestLabReport.Result(
                    TestLabReport.Status.PASS,
                    "60 decays, 8 neutron and 8 proton activations, warehouse, UV steam " + vapor
                        + " spent "
                        + spent
                        + " return "
                        + returned);
                retire();
                energy = null;
                warehouse.start(world, stationX + 42, y, stationZ + 48);
                phase = 9;
                start = tick;
                return null;
            }
            if (tick - start > 1850 || tick - start > 150 && produced() == 0) throw new IllegalStateException(
                "Stalled UV cycle: " + machine.mMachine
                    + " "
                    + machine.mProgresstime
                    + " steam="
                    + produced()
                    + " water="
                    + water.getFluidAmount()
                    + " cold="
                    + coolant.getFluidAmount()
                    + " EU="
                    + energy.getStoredEU());
            supplied += water.fill(GTModHandler.getDistilledWater(waterPerTick), true);
        }
        return null;
    }

    private long produced() {
        long total = 0;
        for (var port : steam) total += port.getFluidAmount();
        return total;
    }

    private void populate(WorldServer world) throws Exception {
        var reactor = (MTEFluidFuelReactor) machine;
        try (var reader = new java.io.BufferedReader(
            new java.io.InputStreamReader(
                MTEFluidFuelReactor.class.getResourceAsStream("/assets/gtsr/isotope/reactor.shape"),
                java.nio.charset.StandardCharsets.US_ASCII))) {
            for (int n = 0; n < 56 * 45; n++) {
                String row = reader.readLine();
                for (int col = 0; col < 56; col++) {
                    char role = row.charAt(col);
                    if ("EIWLORV".indexOf(role) < 0) continue;
                    int id = switch (role) {
                        case 'E' -> ItemList.Hatch_Energy_UV.get(1)
                            .getItemDamage();
                        case 'I' -> ItemList.Hatch_Input_Multi_2x2_UV.get(1)
                            .getItemDamage();
                        case 'W', 'L' -> ItemList.Hatch_Input_Multi_2x2_UXV.get(1)
                            .getItemDamage();
                        case 'O' -> MetaTileEntityID.CRITICAL_OUTPUT_HATCH_ME.ID;
                        default -> ItemList.Hatch_Output_MAX.get(1)
                            .getItemDamage();
                    };
                    int[] p = MachineVisualSpace
                        .transform(reactor.getExtendedFacing(), col - 27, 43 - n % 45, n / 45 - 15);
                    var port = TestLabFixtures.machine(world, x + p[0], y + p[1], z + p[2], id);
                    port.enableWorking();
                    var meta = port.getMetaTileEntity();
                    switch (role) {
                        case 'E' -> energy = port;
                        case 'I' -> fuel = (MTEHatchMultiInput) meta;
                        case 'W' -> water = (MTEHatchInput) meta;
                        case 'L' -> coolant = (MTEHatchInput) meta;
                        case 'O' -> waste = (MTEHatchCriticalOutputME) meta;
                        case 'R' -> warm = (MTEHatchOutput) meta;
                        case 'V' -> steam.add((MTEHatchOutput) meta);
                    }
                }
            }
        }
        if (steam.size() != 32) throw new IllegalStateException("Steam ports " + steam.size());
    }

    public void stop(WorldServer world) {
        if (phase == 9) warehouse.stop();
        if (phase == 7) TestLabFixtures.cancelReset();
        if (phase < 7) retire();
    }

    private void auditNodes(String stage) {
        int count = 0, owned = 0, detached = 0;
        for (var grid : appeng.hooks.TickHandler.INSTANCE.getGridList()) {
            for (var node : grid.getNodes()) {
                if (node
                    .getMachine() instanceof gregtech.common.tileentities.machines.outputme.MTEHatchOutputME hatch) {
                    count++;
                    if (hatch == waste) owned++;
                    if (hatch.getBaseMetaTileEntity() == null) detached++;
                }
            }
        }
        GTSteamReborn.LOG
            .info("[GTSR] AE output nodes {} total {} owned {} detached {}", stage, count, owned, detached);
        if (phase == 0) detachedAtStart = detached;
        if (detached > detachedAtStart) throw new IllegalStateException("Detached ME output during " + stage);
        if (phase == 7 && owned != 0) throw new IllegalStateException("Spent hatch retained by AE after reset");
    }

    private void retire() {
        if (tile != null) tile.disableWorking();
        if (energy != null) energy.disableWorking();
        if (waste != null) {
            var proxy = waste.getProxy();
            proxy.invalidate();
            if (proxy.getNode() != null) throw new IllegalStateException("Spent output still connected");
        }
    }

    public String debug(WorldServer world) {
        return id() + " phase=" + phase;
    }
}
