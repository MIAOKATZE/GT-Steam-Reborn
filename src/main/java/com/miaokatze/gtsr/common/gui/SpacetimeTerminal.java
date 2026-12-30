// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
import codegt.mui2.v7.modules.ReadoutMagnitude;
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
    private long saved = -1, revision, power, cost;
    private int status, warmup, output;
    private volatile boolean awaiting, denied;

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
            && revision == machine.revision()
            && output == machine.getProductionForGui()
            && power == machine.availablePower()
            && cost == machine.getEnergyCostForGui()
            && status == machine.getStateForGui()
            && warmup == seconds) return;
        saved = machine.setting();
        revision = machine.revision();
        output = machine.getProductionForGui();
        power = machine.availablePower();
        status = machine.getStateForGui();
        cost = machine.getEnergyCostForGui();
        warmup = seconds;
        syncToClient(0, buf -> {
            buf.writeLong(saved);
            buf.writeLong(revision);
            buf.writeInt(output);
            buf.writeLong(power);
            buf.writeLong(cost);
            buf.writeByte(status);
            buf.writeByte(warmup);
        });
    }

    private void apply(long baseRevision, long draft) {
        if (awaiting || denied || saved < 0 || !SpacetimeProduction.valid(draft)) return;
        awaiting = true;
        syncToServer(1, buf -> {
            // Use the version the player actually edited, even if a newer packet just arrived.
            buf.writeLong(baseRevision);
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
                if (!Mui2SessionGate.active(this, data, connection)) return;
                if (!permitted.getAsBoolean()) {
                    syncToClient(2);
                    return;
                }
                if (machine.revision() == expected) machine.configure(next);
                detectAndSendChanges(true);
                syncToClient(1);
            } finally {
                pending.set(false);
            }
        });
    }

    @Override
    public void readOnClient(int id, PacketBuffer buf) {
        if (id == 1 || id == 2) {
            denied = id == 2;
            awaiting = false;
            return;
        }
        if (id != 0 || buf.readableBytes() != 38) return;
        saved = buf.readLong();
        revision = buf.readLong();
        output = buf.readInt();
        power = buf.readLong();
        cost = buf.readLong();
        status = buf.readUnsignedByte();
        warmup = buf.readUnsignedByte();
    }

    /** A newer snapshot may confirm a draft, but must not silently rebase an unrelated edit. */
    static final class Draft {

        long value, saved = -1, version = -1;
        boolean conflict;

        boolean receive(long selection, long revision) {
            if (saved == selection && version == revision) return false;
            conflict = dirty() && value != selection;
            saved = selection;
            if (!conflict) revert();
            version = revision;
            return true;
        }

        void revert() {
            value = Math.max(0, saved);
            conflict = false;
        }

        boolean dirty() {
            return saved >= 0 && value != saved;
        }
    }

    @SideOnly(Side.CLIENT)
    private static final class Layout {

        final SpacetimeTerminal session;
        final ModularPanel panel;
        final UiSkin.Context skin = V9MachineUi.industrial();
        private static final String[] BIOMES = { "Rusted Steppe", "Gearwork Forest", "Brass Wastes", "Fumarole Swamp",
            "Sanzu Lake", "Withered Riverbed" };
        final int w, foot;
        final Draft plan = new Draft();
        long lastPower = -1, lastDraft = -1, lastCost = -1, lastTotal = -1;
        String selected, currentDraw, overclock, estimate, currentYield, ratedYield, each, input;
        String yieldDetails, powerDetails;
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
                button("portal", this::editable, () -> !producing(plan.value), () -> plan.value &= ALL).pos(6, 23)
                    .size(half, 18));
            panel.child(
                button("fluids", this::editable, () -> producing(plan.value), () -> plan.value |= PRODUCTION)
                    .pos(10 + half, 23)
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
            panel.child(
                button(
                    "undo",
                    () -> !session.awaiting && !session.denied && (plan.conflict || plan.dirty()),
                    null,
                    plan::revert).pos(w - 9 - 2 * action, foot)
                        .size(action, 20));
            panel.child(
                button(
                    "apply",
                    () -> editable() && plan.dirty() && SpacetimeProduction.valid(plan.value),
                    null,
                    () -> session.apply(plan.version, plan.value)).primaryKeycap()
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
                    .setEnabledIf(widget -> !producing(plan.value)));
            panel.child(
                new HeroReadoutCard(skin, "power").tooltip((RichTooltip) null)
                    .title(() -> t("current"))
                    .currentText(() -> currentDraw)
                    .unit(() -> "EU/t")
                    .ratio(() -> session.cost / (double) Math.max(session.power, 30720L))
                    .barColor(() -> 0xffffb357)
                    .pos(10 + half, 43)
                    .size(half, height)
                    .setEnabledIf(widget -> !producing(plan.value)));
            panel.child(
                new InspectorPropertyGrid(skin, "approach").title(() -> t("entry"))
                    .addRow(() -> t("warmup"), () -> "30 s  /  30,720 EU/t")
                    .addRow(() -> t("upkeep"), () -> "15,360 EU/t")
                    .addRow(() -> t("touch"), () -> t("destination"))
                    .pos(6, 46 + height)
                    .size(w - 12, foot - 49 - height)
                    .setEnabledIf(widget -> !producing(plan.value)));
        }

        private void selection(int half) {
            int columns = w >= 448 ? 3 : 2;
            int rows = FLUIDS.size() / columns;
            int height = Math.min(80, foot - 67 - 27 * rows);
            int strip = 46 + height;
            int controls = w < 400 ? 51 : 60;
            panel.child(
                new HeroReadoutCard(skin, "yield").title(() -> t("online"))
                    .currentText(() -> currentYield)
                    .unit(() -> "L/s")
                    .nextText(() -> ratedYield)
                    .barColor(() -> 0xff63e0e8)
                    .hoverSummary(() -> yieldDetails + "\n" + ratedYield + "\n" + each)
                    .pos(6, 43)
                    .size(half, height)
                    .setEnabledIf(widget -> producing(plan.value)));
            panel.child(
                new HeroReadoutCard(skin, "estimate").title(() -> t("actual"))
                    .currentText(() -> currentDraw)
                    .unit(() -> "EU/t")
                    .nextText(() -> estimate)
                    .barColor(() -> rate.cost > session.power ? 0xffff7562 : 0xffffb357)
                    .hoverSummary(() -> powerDetails + "\n" + estimate + "\n" + input)
                    .pos(10 + half, 43)
                    .size(half, height)
                    .setEnabledIf(widget -> producing(plan.value)));
            panel.child(
                CompactStudioFrame.sectionMat(skin, "source", () -> selected, () -> overclock)
                    .pos(6, strip)
                    .size(w - 18 - 2 * controls, 18)
                    .setEnabledIf(widget -> producing(plan.value)));
            panel.child(
                button("all", () -> editable() && (plan.value & ALL) != ALL, null, () -> plan.value |= ALL)
                    .pos(w - 9 - 2 * controls, strip)
                    .size(controls, 18)
                    .setEnabledIf(widget -> producing(plan.value)));
            panel.child(
                button("clear", () -> editable() && (plan.value & ALL) != 0, null, () -> plan.value = PRODUCTION)
                    .pos(w - 6 - controls, strip)
                    .size(controls, 18)
                    .setEnabledIf(widget -> producing(plan.value)));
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
                            () -> (plan.value & mask) != 0,
                            null,
                            () -> plan.value ^= mask)
                        .pixelKeycap()
                        .overlay(gas(i, mask))
                        .pos(6 + x, top + y)
                        .size((w - 9) * (col + 1) / columns - x - 3, (foot - top) * (row + 1) / rows - y - 3)
                        .setEnabledIf(widget -> producing(plan.value)));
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
                boolean on = (plan.value & mask) != 0;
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
            if (plan.conflict || session.denied) return StatusFooterDock.DockTone.ERROR;
            if (!editable()) return StatusFooterDock.DockTone.PENDING;
            if (!SpacetimeProduction.valid(plan.value) || producing(plan.value) && rate.cost > session.power
                || !plan.dirty() && session.status >= 3 && session.status != 8) return StatusFooterDock.DockTone.ERROR;
            if (plan.dirty()) return StatusFooterDock.DockTone.DIRTY;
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
            if (plan.receive(session.saved, session.revision)) lastDraft = -1;
            if (plan.value != lastDraft || session.power != lastPower) {
                lastDraft = plan.value;
                lastPower = session.power;
                rate = SpacetimeProduction.rated(plan.value, lastPower);
                int count = Long.bitCount(plan.value & ALL);
                selected = t("selected") + "  " + count + "/" + FLUIDS.size();
                overclock = count == 0 ? "" : t("oc") + " ×" + amount(rate.multiplier());
                String label = t(plan.dirty() ? "plan" : "estimate") + "  ";
                ratedYield = label + amount(SpacetimeProduction.totalPerSecond(plan.value, rate.litres)) + " L/s";
                estimate = label + amount(rate.cost) + " EU/t";
                each = t("each") + " " + amount(rate.litres * 20L) + " L/s";
                input = t("input") + " " + amount(session.power) + " EU/t";
            }
            long actual = SpacetimeProduction.totalPerSecond(session.saved, session.output);
            if (actual != lastTotal || session.cost != lastCost) {
                lastTotal = actual;
                lastCost = session.cost;
                currentYield = digits(actual);
                currentDraw = digits(lastCost);
                yieldDetails = t("online") + " " + amount(actual) + " L/s";
                powerDetails = t("actual") + " " + amount(lastCost) + " EU/t";
            }
        }

        private static String digits(long value) {
            return value < 10_000_000 ? Long.toString(value) : ReadoutMagnitude.compact(value);
        }

        private boolean editable() {
            return plan.saved >= 0 && !plan.conflict && !session.awaiting && !session.denied;
        }

        private String receipt() {
            if (session.denied) return t("denied");
            if (plan.conflict) return t("conflict");
            if (!editable()) return t("pending");
            if (!SpacetimeProduction.valid(plan.value)) return t("empty");
            if (plan.dirty()) {
                if (!producing(plan.value)) return t("switch");
                if (rate.cost > session.power && session.power > 0) return input;
                return producing(plan.saved) ? t("review") : t("pausePortal");
            }
            return switch (session.status) {
                case 3 -> t("form");
                case 4 -> t("maintenance");
                case 5 -> producing(plan.value) && rate.cost > session.power ? input : t("power");
                case 6 -> t("disabled");
                case 7 -> t("blocked");
                case 9 -> t("output");
                case 10 -> t("empty");
                default -> producing(plan.value) ? each : t("walk");
            };
        }

        private static String amount(long value) {
            return String.format(java.util.Locale.ROOT, "%,d", value);
        }

        private static String t(String key) {
            return StatCollector.translateToLocal("gtsr.spacetime.terminal." + key);
        }
    }
}
