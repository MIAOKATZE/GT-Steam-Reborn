// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.CalibrationRun.BLOCKED;
import static com.miaokatze.gtsr.common.dimension.testlab.CalibrationRun.FILL;
import static com.miaokatze.gtsr.common.dimension.testlab.CalibrationRun.POWER;
import static com.miaokatze.gtsr.common.dimension.testlab.CalibrationRun.RESTORE;
import static com.miaokatze.gtsr.common.dimension.testlab.CalibrationRun.RETURN;
import static com.miaokatze.gtsr.common.dimension.testlab.CalibrationRun.Y;
import static com.miaokatze.gtsr.common.dimension.testlab.CalibrationRun.mask;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect.field;
import static com.miaokatze.gtsr.common.machine.SpacetimeProduction.ALL;
import static com.miaokatze.gtsr.common.machine.SpacetimeProduction.PRODUCTION;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.viewport.LocatedWidget;
import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.gui.SpacetimeTerminal;
import com.miaokatze.gtsr.common.items.HubTerminal;

import codegt.mui2.v7.modules.DomainIconButton;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Client thread only. Edit the real widgets and wait for the server-issued session to confirm each setting. */
@SideOnly(Side.CLIENT)
final class CalibrationScreen {

    private final RoyalFilmFixture.Hooks hooks;
    final Map<String, long[]> shots = new LinkedHashMap<>();
    private int step = -1, action, settled;
    private long initialRevision;
    private SpacetimeTerminal session;
    private boolean opened;

    CalibrationScreen(RoyalFilmFixture.Hooks hooks) {
        this.hooks = hooks;
    }

    boolean display(Minecraft mc, int x, int z, int next) throws Exception {
        var player = mc.thePlayer;
        if (!opened) {
            if (player == null || mc.currentScreen != null
                || player.getHeldItem() == null
                || !(player.getHeldItem()
                    .getItem() instanceof HubTerminal remote)
                || !(mc.theWorld.getTileEntity(x, Y, z) instanceof IGregTechTileEntity tile)
                || tile.getMetaTileID() != MetaTileEntityID.SPACETIME_CALIBRATION_NEW.ID) return false;
            opened = remote.onItemUseFirst(
                player.getHeldItem(),
                player,
                mc.theWorld,
                x,
                Y,
                z,
                ForgeDirection.NORTH.ordinal(),
                .5F,
                .5F,
                0);
            require(opened, "The handheld terminal did not target the controller");
            return false;
        }
        var gui = ModularScreen.getCurrent();
        if (gui == null || !(player.openContainer instanceof ModularContainer container)) return false;
        var panel = container.getSyncManager()
            .getMainPSM();
        require("spacetime_terminal".equals(panel.getPanelName()), "Unexpected terminal " + panel.getPanelName());
        var live = (SpacetimeTerminal) panel.findSyncHandlerNullable("spacetime", 0);
        if (session == null) session = live;
        require(session == live && live != null && live.isValid(), "Session replaced");
        if (step != next) {
            step = next;
            action = settled = 0;
        }
        if (step == 1 && action < 5) {
            require(
                (long) field(live, "saved") == 0 && (long) field(live, "revision") == initialRevision,
                "Draft changed the server before Apply");
            switch (action++) {
                case 0 -> click(gui, "fluids", true);
                case 1 -> {
                    click(gui, "apply", false);
                    capture("empty");
                }
                case 2 -> click(gui, "fluid.0", true);
                case 3 -> {
                    require(button(gui, "fluid.0").isSelectedState(), "Lost first draft");
                    capture("draft");
                }
                case 4 -> click(gui, "apply", true);
            }
            return false;
        }
        if ((step > 1 && step <= FILL || step == RETURN) && action < 2) {
            int changed = mask(step) ^ mask(step - 1);
            String key = step == RETURN ? "portal"
                : step == FILL ? "all" : "fluid." + Integer.numberOfTrailingZeros(changed);
            click(gui, action++ == 0 ? key : "apply", true);
            return false;
        }
        int status = step == 0 ? 2 : step == RETURN ? 1 : step == BLOCKED ? 9 : step == POWER ? 5 : 8;
        long expected = step == 0 ? 0 : step == RETURN ? ALL : PRODUCTION | mask(step);
        if ((boolean) field(live, "awaiting") || (long) field(live, "saved") != expected
            || (int) field(live, "status") != status) return false;
        int count = Integer.bitCount(mask(step));
        int factor = count <= 3 ? 4 : 1;
        long cost = status == 2 ? 15360 : status == 1 ? 30720 : status == 8 ? 16384L * (count + 1) * factor : 0;
        if (step == 0 && settled == 0) initialRevision = (long) field(live, "revision");
        require(
            (long) field(live, "revision") == initialRevision + (step == RETURN ? FILL + 1 : Math.min(step, FILL))
                && (long) field(live, "power") == 262144
                && (long) field(live, "cost") == cost
                && (int) field(live, "output") == (status == 8 ? 2500 * factor : 0),
            "Bad terminal receipt " + step);
        String photo = switch (step) {
            case 0 -> "portal";
            case 1 -> "single";
            case FILL -> "all";
            case BLOCKED -> "blocked";
            case POWER -> "unpowered";
            case RESTORE -> "recovered";
            case RETURN -> "return";
            default -> null;
        };
        if (photo != null && settled < 4) {
            if (++settled < 4) return false;
            capture(photo);
            return false; // The host resumes client ticks only after the real framebuffer has been captured.
        }
        return true;
    }

    private void capture(String key) throws Exception {
        shots.put(
            key,
            new long[] { (long) field(session, "saved"), (long) field(session, "revision"),
                (int) field(session, "status"), (long) field(session, "cost"), (int) field(session, "output") });
        hooks.screenshot("calibration-" + key);
    }

    private static DomainIconButton button(ModularScreen gui, String name) {
        for (var widget : gui.getMainPanel()
            .getChildren()) if (widget instanceof DomainIconButton key && name.equals(key.getName())) return key;
        throw new IllegalStateException("Missing calibration button " + name);
    }

    private static void click(ModularScreen gui, String name, boolean available) throws Exception {
        var button = button(gui, name);
        require(button.isAvailable() == available, "Unexpected button state " + name);
        var matrix = LocatedWidget.of(button)
            .getTransformationMatrix();
        float x = button.getArea()
            .w() / 2F,
            y = button.getArea()
                .h() / 2F;
        var context = gui.getContext();
        context.updateState((int) matrix.transformX(x, y), (int) matrix.transformY(x, y), 0);
        TestLabReflect.set(context, "mouseButton", 0);
        gui.onFrameUpdate();
        if (!gui.onMouseInputPre(0, true)) gui.onMousePressed(0);
        if (!gui.onMouseInputPre(0, false)) gui.onMouseRelease(0);
    }
}
