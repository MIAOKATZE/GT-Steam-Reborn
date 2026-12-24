// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui;

import static com.miaokatze.gtsr.common.machine.SpacetimeProduction.ALL;
import static com.miaokatze.gtsr.common.machine.SpacetimeProduction.FLUIDS;
import static com.miaokatze.gtsr.common.machine.SpacetimeProduction.PRODUCTION;
import static com.miaokatze.gtsr.common.machine.SpacetimeProduction.producing;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidRegistry;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.drawable.ItemDrawable;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.miaokatze.gtsr.common.gui.mui2.Mui2ServerActions;
import com.miaokatze.gtsr.common.gui.mui2.Mui2SessionGate;
import com.miaokatze.gtsr.common.gui.mui2.V9MachineUi;
import com.miaokatze.gtsr.common.machine.MTESpacetimeCalibration;
import com.miaokatze.gtsr.common.machine.SpacetimeProduction;
import com.miaokatze.gtsr.common.network.ServerPacketAuthority;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.skin.UiSkin;

import codegt.mui2.v7.modules.CompactStudioFrame;
import codegt.mui2.v7.modules.DomainIconButton;
import codegt.mui2.v7.modules.HeroReadoutCard;
import codegt.mui2.v7.modules.InspectorPropertyGrid;
import codegt.mui2.v7.modules.StatusFooterDock;
import codegt.mui2.v7.modules.V7ModuleSkinAssets;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.util.GTUtility;

/** One server-issued session for local and remote use. The client edits a draft and applies both fields together. */
public final class SpacetimeTerminal extends SyncHandler<SpacetimeTerminal> {

    private final PosGuiData data;
    private final MTESpacetimeCalibration machine;
    private final BooleanSupplier permitted;
    private final NetHandlerPlayServer connection;
    private final AtomicBoolean pending = new AtomicBoolean();
    private long saved = -1, power, cost;
    private int status, warmup;
    private volatile boolean awaiting;

    private SpacetimeTerminal(PosGuiData data, MTESpacetimeCalibration machine, BooleanSupplier permitted) {
        this.data = data;
        this.machine = machine;
        this.permitted = permitted;
        connection = ServerPacketAuthority.connection(data.getPlayer());
        allowC2S();
    }

    public static ModularPanel build(PosGuiData data, MTESpacetimeCalibration machine, PanelSyncManager manager,
        BooleanSupplier permitted) {
        var session = new SpacetimeTerminal(data, machine, permitted);
        manager.syncValue("spacetime", session);
        ModularPanel panel = ModularPanel.defaultPanel("spacetime_terminal", 308, 228);
        if (manager.isClient()) new Layout(session, panel);
        return panel;
    }

    @Override
    public void detectAndSendChanges(boolean init) {
        if (machine == null) return;
        int seconds = machine.getPreheatTicksForGui() / 20;
        if (!init && saved == machine.setting()
            && power == machine.availablePower()
            && cost == machine.getEnergyCostForGui()
            && status == machine.getStateForGui()
            && warmup == seconds) return;
        saved = machine.setting();
        power = machine.availablePower();
        status = machine.getStateForGui();
        cost = machine.getEnergyCostForGui();
        warmup = seconds;
        syncToClient(0, buf -> {
            buf.writeLong(saved);
            buf.writeLong(power);
            buf.writeLong(cost);
            buf.writeByte(status);
            buf.writeByte(warmup);
        });
    }

    private void apply(long draft) {
        if (awaiting || saved < 0 || !SpacetimeProduction.valid(draft)) return;
        awaiting = true;
        syncToServer(1, buf -> {
            buf.writeLong(saved);
            buf.writeLong(draft);
        });
    }

    @Override
    public void readOnServer(int id, PacketBuffer buf) {
        if (id != 1 || buf.readableBytes() != 16) return;
        long expected = buf.readLong(), next = buf.readLong();
        if (!SpacetimeProduction.valid(next) || !pending.compareAndSet(false, true)) return;
        Mui2ServerActions.enqueue(() -> {
            try {
                if (!Mui2SessionGate.active(this, data, connection) || !permitted.getAsBoolean()) return;
                if (machine.setting() == expected) machine.configure(next);
                detectAndSendChanges(true);
                syncToClient(1);
            } finally {
                pending.set(false);
            }
        });
    }

    @Override
    public void readOnClient(int id, PacketBuffer buf) {
        if (id == 1) awaiting = false;
        if (id != 0 || buf.readableBytes() != 26) return;
        saved = buf.readLong();
        power = buf.readLong();
        cost = buf.readLong();
        status = buf.readUnsignedByte();
        warmup = buf.readUnsignedByte();
    }

    @SideOnly(Side.CLIENT)
    private static final class Layout {

        final SpacetimeTerminal session;
        final ModularPanel panel;
        final UiSkin.Context skin = V9MachineUi.industrial();
        private static final String[] BIOMES = { "Rusted Steppe", "Gearwork Forest", "Brass Wastes", "Fumarole Swamp",
            "Sanzu Lake", "Withered Riverbed" };
        final int w, foot;
        long draft, last = -1, lastPower = -1, lastDraft = -1, lastCost = -1;
        String selected, currentDraw, baseDraw, estimate, perSecond, ratedYield, totalYield, input;
        boolean conflict;
        SpacetimeProduction.Rate rate;

        Layout(SpacetimeTerminal session, ModularPanel panel) {
            this.session = session;
            this.panel = panel;
            var view = V9MachineUi.viewport();
            w = Math.min(view.getScaledWidth() - 12, 496);
            foot = Math.min(view.getScaledHeight() - 12, 280) - 26;
            skin.attachPanel(panel);
            panel.size(w, foot + 26)
                .disableThemeBackground(true)
                .background(CompactStudioFrame.floatingBackdrop(skin));
            refresh();
            panel.onUpdateListener(widget -> refresh());
            panel.child(
                CompactStudioFrame
                    .sectionMat(
                        skin,
                        "head",
                        () -> t("title"),
                        () -> MTESpacetimeCalibrationGui.stateText(session.status))
                    .pos(6, 4)
                    .size(w - 12, 17));
            int half = (w - 16) / 2;
            panel.child(
                button("portal", this::editable, () -> !producing(draft), () -> draft &= ALL).pos(6, 23)
                    .size(half, 18));
            panel.child(
                button("fluids", this::editable, () -> producing(draft), () -> draft |= PRODUCTION).pos(10 + half, 23)
                    .size(half, 18));
            portal(half);
            selection(half);
            // NEI keeps two 20 px buttons in the lower left, even over floating panels.
            int action = w < 400 ? 43 : 65;
            int inset = (view.getScaledHeight() - foot - 26) / 2 < 18
                ? Math.max(6, 46 - (view.getScaledWidth() - w) / 2)
                : 6;
            panel.child(
                new StatusFooterDock(skin, "receipt").tone(this::tone)
                    .message(this::receipt)
                    .pos(inset, foot)
                    .size(w - action * 2 - 12 - inset, 20));
            panel.child(button("undo", () -> !session.awaiting && (conflict || dirty()), null, () -> {
                draft = session.saved;
                conflict = false;
            }).pos(w - 9 - 2 * action, foot)
                .size(action, 20));
            panel.child(
                button(
                    "apply",
                    () -> editable() && dirty() && SpacetimeProduction.valid(draft),
                    null,
                    () -> session.apply(draft)).primaryKeycap()
                        .pos(w - 6 - action, foot)
                        .size(action, 20));
        }

        private void portal(int half) {
            int height = foot - 130;
            panel.child(
                new HeroReadoutCard(skin, "warmup").tooltip((RichTooltip) null)
                    .title(() -> t("warmup"))
                    .currentText(() -> Integer.toString(session.warmup))
                    .unit(() -> "/ 30 s")
                    .ratio(() -> session.warmup / 30d)
                    .barColor(() -> 0xff5bdaff)
                    .pos(6, 43)
                    .size(half, height)
                    .setEnabledIf(widget -> !producing(draft)));
            panel.child(
                new HeroReadoutCard(skin, "power").tooltip((RichTooltip) null)
                    .title(() -> t("current"))
                    .currentText(() -> producing(session.saved) ? "0" : Long.toString(session.cost))
                    .unit(() -> "EU/t")
                    .ratio(() -> producing(session.saved) ? 0 : session.cost / 30720d)
                    .barColor(() -> 0xffffb357)
                    .pos(10 + half, 43)
                    .size(half, height)
                    .setEnabledIf(widget -> !producing(draft)));
            panel.child(
                new InspectorPropertyGrid(skin, "approach").title(() -> t("entry"))
                    .addRow(() -> t("warmup"), () -> "30 s  /  30,720 EU/t")
                    .addRow(() -> t("upkeep"), () -> "15,360 EU/t")
                    .addRow(() -> t("touch"), () -> t("destination"))
                    .pos(6, 46 + height)
                    .size(w - 12, foot - 49 - height)
                    .setEnabledIf(widget -> !producing(draft)));
        }

        private void selection(int half) {
            int columns = w >= 448 ? 3 : 2;
            int rows = FLUIDS.size() / columns;
            int height = Math.min(80, foot - 67 - 27 * rows);
            int strip = 46 + height;
            int controls = w < 400 ? 51 : 60;
            panel.child(
                new HeroReadoutCard(skin, "yield").title(() -> t("each"))
                    .currentText(() -> perSecond)
                    .unit(() -> "L/s")
                    .nextText(() -> ratedYield)
                    .barColor(() -> 0xff63e0e8)
                    .tooltip((RichTooltip) null)
                    .pos(6, 43)
                    .size(half, height)
                    .setEnabledIf(widget -> producing(draft)));
            panel.child(
                new HeroReadoutCard(skin, "estimate").title(() -> t("estimate"))
                    .currentText(() -> estimate)
                    .unit(() -> "EU/t")
                    .nextText(() -> currentDraw)
                    .barColor(() -> rate.cost > session.power ? 0xffff7562 : 0xffffb357)
                    .tooltip((RichTooltip) null)
                    .pos(10 + half, 43)
                    .size(half, height)
                    .setEnabledIf(widget -> producing(draft)));
            panel.child(
                CompactStudioFrame.sectionMat(skin, "source", () -> selected, () -> baseDraw)
                    .pos(6, strip)
                    .size(w - 18 - 2 * controls, 18)
                    .setEnabledIf(widget -> producing(draft)));
            panel.child(
                button("all", () -> editable() && (draft & ALL) != ALL, null, () -> draft |= ALL)
                    .pos(w - 9 - 2 * controls, strip)
                    .size(controls, 18)
                    .setEnabledIf(widget -> producing(draft)));
            panel.child(
                button("clear", () -> editable() && (draft & ALL) != 0, null, () -> draft = PRODUCTION)
                    .pos(w - 6 - controls, strip)
                    .size(controls, 18)
                    .setEnabledIf(widget -> producing(draft)));
            int top = strip + 21;
            for (int i = 0; i < FLUIDS.size(); i++) {
                int col = i % columns, row = i / columns;
                int x = (w - 9) * col / columns, y = (foot - top) * row / rows;
                long mask = 1L << i;
                panel.child(
                    DomainIconButton
                        .create(
                            skin,
                            "fluid." + i,
                            null,
                            this::editable,
                            () -> (draft & mask) != 0,
                            null,
                            () -> draft ^= mask)
                        .pixelKeycap()
                        .overlay(gas(i, mask))
                        .pos(6 + x, top + y)
                        .size((w - 9) * (col + 1) / columns - x - 3, (foot - top) * (row + 1) / rows - y - 3)
                        .setEnabledIf(widget -> producing(draft)));
            }
        }

        /** Native keycap supplies keyboard focus, pressed and selected states. Keep both labels on the hit target. */
        private IDrawable gas(int index, long mask) {
            var fluid = FluidRegistry.getFluid(FLUIDS.get(index));
            var icon = fluid == null ? null : new ItemDrawable(GTUtility.getFluidDisplayStack(fluid));
            String name = StatCollector.translateToLocal("Material." + FLUIDS.get(index));
            String source = StatCollector.translateToLocal("biome." + BIOMES[index] + ".name");
            return (context, x, y, width, height, theme) -> {
                var palette = V7ModuleSkinAssets.tokens(skin);
                boolean on = (draft & mask) != 0;
                int center = y + height / 2;
                int left = x + (width >= 152 ? 10 : 6);
                if (icon != null) icon.draw(context, left, center - 8, 16, 16, theme);
                int text = left + (width >= 152 ? 23 : 19);
                int line = height >= 30 ? 12 : 10;
                int space = x + width - text - 4;
                UiBehaviors.drawFittedSingleLine(
                    name,
                    text,
                    center - line,
                    space,
                    line,
                    editable() ? palette.textPrimary : palette.textDisabled,
                    !palette.light,
                    Alignment.CenterLeft);
                UiBehaviors.drawFittedSingleLine(
                    source,
                    text,
                    center,
                    space,
                    line,
                    on ? palette.accentBright : palette.textMuted,
                    !palette.light,
                    Alignment.CenterLeft);
            };
        }

        private StatusFooterDock.DockTone tone() {
            if (conflict) return StatusFooterDock.DockTone.ERROR;
            if (!editable()) return StatusFooterDock.DockTone.PENDING;
            if (!SpacetimeProduction.valid(draft)
                || producing(draft) && (rate.litres == 0 || !dirty() && session.status == 9))
                return StatusFooterDock.DockTone.ERROR;
            if (dirty()) return StatusFooterDock.DockTone.DIRTY;
            return session.status == 8 || session.status == 2 ? StatusFooterDock.DockTone.SUCCESS
                : StatusFooterDock.DockTone.READY;
        }

        private DomainIconButton button(String key, BooleanSupplier enabled, BooleanSupplier selected,
            Runnable action) {
            return DomainIconButton.create(skin, key, null, enabled, selected, null, action)
                .pixelKeycap()
                .label(() -> t(key));
        }

        private void refresh() {
            if (last != session.saved) {
                if (last < 0 || draft == last || draft == session.saved) {
                    draft = session.saved;
                    conflict = false;
                } else conflict = true;
                last = session.saved;
            }
            if (draft != lastDraft || session.power != lastPower) {
                lastDraft = draft;
                lastPower = session.power;
                rate = SpacetimeProduction.rate(draft, lastPower);
                int count = Long.bitCount(draft & ALL);
                selected = t("selected") + "  " + count + "/" + FLUIDS.size();
                baseDraw = (w < 400 ? "" : t("base") + " ") + amount(SpacetimeProduction.baseCost(draft)) + " EU/t";
                perSecond = Long.toString(20L * rate.litres);
                estimate = Long.toString(rate.cost);
                ratedYield = t("baseline") + "  1,000,000 L / 20 s";
                totalYield = " " + amount(rate.litres * 20L * count) + " L/s";
                input = t("input") + " " + amount(session.power) + " EU/t";
            }
            if (session.cost != lastCost) {
                lastCost = session.cost;
                currentDraw = t("actual") + "  " + amount(lastCost) + " EU/t";
            }
        }

        private boolean dirty() {
            return last >= 0 && draft != last;
        }

        private boolean editable() {
            return last >= 0 && !conflict && !session.awaiting;
        }

        private String receipt() {
            if (conflict) return t("conflict");
            if (!editable()) return t("pending");
            if (!producing(draft)) return t(dirty() ? "switch" : "walk");
            if (!SpacetimeProduction.valid(draft)) return t("empty");
            if (session.status == 3) return t("form");
            if (rate.litres == 0) return input;
            if (session.status == 9 && !dirty()) return t("output");
            return t(dirty() ? "plan" : "online") + totalYield;
        }

        private static String amount(long value) {
            return String.format(java.util.Locale.ROOT, "%,d", value);
        }

        private static String t(String key) {
            return StatCollector.translateToLocal("gtsr.spacetime.terminal." + key);
        }
    }
}
