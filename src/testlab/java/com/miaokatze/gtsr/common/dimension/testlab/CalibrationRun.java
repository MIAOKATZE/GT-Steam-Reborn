// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;
import static com.miaokatze.gtsr.common.machine.SpacetimeProduction.ALL;
import static com.miaokatze.gtsr.common.machine.SpacetimeProduction.FLUIDS;
import static com.miaokatze.gtsr.common.machine.SpacetimeProduction.PRODUCTION;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Vec3;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;

import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.machine.MTESpacetimeCalibration;
import com.miaokatze.gtsr.common.structure.MachineShape;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;

/** One owned flat save, one real controller. Sample at server END before replenishing or draining the hatches. */
@SideOnly(Side.CLIENT)
final class CalibrationRun {

    static final int FILL = 64, BLOCKED = 65, RETRY = 66, POWER = 67, RESTORE = 68, RETURN = 69;
    static final int Y = 180;
    private final Path root;
    private final Map<String, Object> report;
    private final CalibrationScreen screen;
    private final List<long[]> rows = new ArrayList<>();
    private final MTEHatchOutput[] outlets = new MTEHatchOutput[6];
    private final int[] litres = new int[6];
    private final long[] totals = new long[6];
    private BaseMetaTileEntity controller, energy;
    private MTESpacetimeCalibration machine;
    private Exception alloyFailure;
    private int x, z, age, ticks, warmup, retained, slot;
    private long stock, paid, timer, initialRevision;
    private ItemStack previous;
    private volatile int request = -1, observed = -1;

    CalibrationRun(Path root, RoyalFilmFixture.Hooks hooks, Map<String, Object> report) {
        this.root = root;
        this.report = report;
        screen = new CalibrationScreen(hooks);
        report.put("scope", "Integrated survival, native GT hatches and MUI2 button dispatch, no physical mouse");
        report.put("litresOrder", FLUIDS);
        report.put("columns", "mask,revision,lastGTtick,paidTicks,EU,litres[6]");
        report.put("samples", rows);
    }

    // Adjacent nonempty masks differ in one real fluid button.
    static int mask(int step) {
        return step >= FILL ? (int) ALL : step ^ (step >> 1);
    }

    void client(Minecraft mc) throws Exception {
        int next = request;
        if (observed != next && screen.display(mc, x, z, next)) observed = next;
    }

    boolean tick(EntityPlayerMP actor) throws Exception {
        if (controller == null) {
            build(actor);
            return false;
        }
        require(
            actor.worldObj == controller.getWorld() && ++age <= 1500,
            "Lost operator or stalled at " + request
                + ", observed "
                + observed
                + ", state "
                + machine.getStateForGui());
        if (timer == 0) {
            if (controller.getTimer() < 60) return false;
            require(TestLabStructure.checkStructure(machine, controller), "Calibration did not form");
            require(machine.availablePower() == 262144, "ZPM input " + machine.availablePower());
            require(machine.setting() == 0, "Expected a fresh portal");
            initialRevision = machine.revision();
            report.put("initialRevision", initialRevision);
            controller.enableWorking();
        } else {
            require(controller.getTimer() == timer + 1, "Skipped natural controller tick");
            long draw = stock - energy.getStoredEU();
            readOutputs();
            if (sample(draw)) {
                controller.disableWorking();
                actor.closeScreen();
                actor.inventory.setInventorySlotContents(slot, previous);
                actor.inventoryContainer.detectAndSendChanges();
                report.put("terminal", screen.shots);
                report.put(
                    "screenshots",
                    Paths.get(System.getProperty("gtsr.uiqa.receipt"))
                        .resolveSibling("screenshots")
                        .toString());
                TestLabProfileSupport.write(root.resolve("calibration.json"), report);
                if (alloyFailure != null) throw alloyFailure;
                return true;
            }
        }
        timer = controller.getTimer();
        stock = request == POWER ? 0 : energy.getEUCapacity();
        energy.setStoredEU(stock);
        return false;
    }

    private void build(EntityPlayerMP actor) throws Exception {
        WorldServer world = (WorldServer) actor.worldObj;
        require(actor.dimension == 0 && world.provider.dimensionId == 0, "Expected the host's private overworld");
        var alloys = new LinkedHashMap<String, Object>();
        try {
            TestLabAlloyProducts.verify(world, alloys);
        } catch (Exception e) {
            alloyFailure = e;
            alloys.put("failure", e.toString());
        }
        TestLabProfileSupport.write(root.resolve("alloys.json"), alloys);
        x = (actor.chunkCoordX << 4) + 8;
        z = (actor.chunkCoordZ << 4) + 8;
        for (int dx = -28; dx <= 28; dx++) for (int dz = -5; dz <= 15; dz++)
            require(world.getHeightValue(x + dx, z + dz) < Y - 2, "Site must be clear above terrain");
        controller = place(actor, x, Y, z, MetaTileEntityID.SPACETIME_CALIBRATION_NEW.ID);
        machine = (MTESpacetimeCalibration) controller.getMetaTileEntity();
        machine.construct(new ItemStack(Items.stick), false);
        var seats = MachineShape.of(ControllerRevision.SPACETIME_CALIBRATION)
            .coordinates("main", "port:C")
            .iterator();
        for (int i = -2; i < outlets.length; i++) {
            var at = seats.next();
            Vec3 delta = machine.getExtendedFacing()
                .getWorldOffset(Vec3.createVectorHelper(at.a(), at.b(), at.c()));
            int a = x + (int) delta.xCoord, b = Y + (int) delta.yCoord, c = z + (int) delta.zCoord;
            require(
                world.getBlock(a, b, c) == GregTechAPI.sBlockCasings1 && world.getBlockMetadata(a, b, c) == 6,
                "Expected a constructed C casing");
            ItemList item = i == -2 ? ItemList.Hatch_Energy_ZPM
                : i == -1 ? ItemList.Hatch_AutoMaintenance : ItemList.Hatch_Output_HV;
            BaseMetaTileEntity port = place(
                actor,
                a,
                b,
                c,
                item.get(1)
                    .getItemDamage());
            if (i == -2) energy = port;
            else if (i == -1) TestLabMachineTask.supplyMaintenance(port);
            else {
                outlets[i] = (MTEHatchOutput) port.getMetaTileEntity();
                var gas = FluidRegistry.getFluidStack(FLUIDS.get(i), 1);
                require(gas != null && outlets[i].setFilter(gas), "Cannot lock " + FLUIDS.get(i));
            }
        }
        // The approved north-facing controller has its own front deck. Never move the actor to a machine-only
        // dimension.
        require(
            !world.isAirBlock(x, Y - 2, z - 3) && world.isAirBlock(x, Y - 1, z - 3) && world.isAirBlock(x, Y, z - 3),
            "Missing controller approach");
        TestLabCommand.transfer(actor, world, x + .5, Y - 1, z - 2.5, 0, 2);
        slot = actor.inventory.currentItem;
        previous = actor.getHeldItem();
        actor.inventory.setInventorySlotContents(slot, GTSRItemList.HubTerminal.get(1));
        actor.inventoryContainer.detectAndSendChanges();
        report.put("controller", new int[] { x, Y, z, controller.getMetaTileID() });
    }

    private static BaseMetaTileEntity place(EntityPlayerMP actor, int x, int y, int z, int id) {
        var world = actor.worldObj;
        require(
            world.setBlock(
                x,
                y,
                z,
                GregTechAPI.sBlockMachines,
                GregTechAPI.METATILEENTITIES[id].getTileEntityBaseType(),
                3),
            "Cannot place GT " + id);
        var tile = (BaseMetaTileEntity) world.getTileEntity(x, y, z);
        tile.setInitialValuesAsNBT(null, (short) id);
        tile.setFrontFacing(ForgeDirection.NORTH);
        tile.setOwnerName(actor.getCommandSenderName());
        tile.setOwnerUuid(actor.getUniqueID());
        tile.disableWorking();
        return tile;
    }

    private void readOutputs() {
        for (int i = 0; i < outlets.length; i++) {
            var hatch = outlets[i];
            int now = hatch.getFluidAmount();
            if (now != 0) require(
                hatch.getFluid()
                    .getFluid()
                    .getName()
                    .equals(FLUIDS.get(i)),
                "Wrong fluid in " + i);
            if (i == outlets.length - 1) {
                litres[i] = now - retained;
                if (request == FILL && observed == FILL || request == BLOCKED) {
                    retained = now;
                    continue;
                }
            } else litres[i] = now;
            if (now > 0) require(hatch.drain(now, true).amount == now, "Could not drain " + i);
        }
    }

    private void next() {
        ticks = age = 0;
        paid = 0;
        Arrays.fill(totals, 0);
        request++;
    }

    private void check(long draw, long expected, int selected, int amount, int cores) {
        require(
            draw == expected && draw == machine.getEnergyCostForGui()
                && amount == machine.getProductionForGui()
                && machine.getCoreCountForGui() == cores,
            "Unexpected EU/core at " + request + ": " + draw + "/" + expected);
        for (int i = 0; i < litres.length; i++) {
            require(
                litres[i] == ((selected & (1 << i)) == 0 ? 0 : amount),
                "Wrong volume for " + FLUIDS.get(i) + " at " + request + ": " + litres[i]);
        }
    }

    private boolean sample(long draw) {
        int state = machine.getStateForGui();
        if (request == -1) {
            if (warmup == 0 && state != 1) {
                check(draw, 0, 0, 0, 0);
                return false;
            }
            if (++warmup <= 600) {
                check(draw, 30720, 0, 0, 1);
                require(
                    machine.getPreheatTicksForGui() == warmup && machine.isPortalActive() == (warmup == 600),
                    "Warmup interrupted at " + warmup);
            } else {
                check(draw, 15360, 0, 0, 1);
                report.put("warmupTicks", warmup - 1);
                next();
            }
            return false;
        }
        if (request == 0) {
            require(machine.isPortalActive() && machine.revision() == initialRevision, "Changed before Apply");
            check(draw, 15360, 0, 0, 1);
            if (observed == 0) next();
            return false;
        }
        if (request == BLOCKED || request == POWER || request == RETRY && state == 9) {
            require(
                state == (request == POWER ? 5 : 9) && machine.setting() == (PRODUCTION | ALL)
                    && !machine.isPortalActive(),
                "Wrong protected stop " + state);
            check(draw, 0, 0, 0, 0);
            if (request == RETRY) require(age < 20, "Missed first output retry");
            else if (++ticks >= 200 && observed == request) {
                if (request == BLOCKED) {
                    report.put("blockedTicks", ticks);
                    require(outlets[5].drain(retained, true).amount == retained, "Unblock");
                    retained = 0;
                } else report.put("unpoweredTicks", ticks);
                next();
            }
            return false;
        }
        // Recovery is automatic. Check the first paid tick even if the UI has not updated yet.
        if (request == RETRY && !report.containsKey("retryTicks")) {
            require(age <= 20 && state == 8, "Output retry did not resume");
            report.put("retryTicks", age);
        }
        if (observed != request && request != RETRY && request != RESTORE) return false;
        if (request == RETURN) {
            check(draw, 30720, 0, 0, 1);
            require(
                machine.setting() == ALL && machine.revision() == initialRevision + FILL + 1
                    && !machine.isPortalActive()
                    && machine.getPreheatTicksForGui() > 0
                    && machine.getPreheatTicksForGui() < 600,
                "Unsafe return");
            report.put("returnPreheat", machine.getPreheatTicksForGui());
            return true;
        }
        int selected = mask(request);
        require(
            machine.setting() == (PRODUCTION | selected)
                && machine.revision() == initialRevision + Math.min(request, FILL)
                && !machine.isPortalActive()
                && state == 8
                && machine.getPreheatTicksForGui() == 0,
            "Selection " + request);
        int count = Integer.bitCount(selected);
        int scale = count <= 3 ? 4 : 1; // 262144 EU/t runs one perfect OC exactly through the three-gas selection.
        check(draw, 16384L * (count + 1) * scale, selected, 2500 * scale, 1);
        if (request < FILL) {
            paid += draw;
            for (int i = 0; i < litres.length; i++) totals[i] += litres[i];
            if (++ticks == 20) {
                rows.add(
                    new long[] { selected, machine.revision(), controller.getTimer(), ticks, paid, totals[0], totals[1],
                        totals[2], totals[3], totals[4], totals[5] });
                next();
            }
        } else if (request == FILL) {
            if (outlets[5].getCapacity() - retained < 2500) {
                report.put("retainedLitres", retained);
                next();
            }
        } else if (observed == request) next();
        return false;
    }
}
