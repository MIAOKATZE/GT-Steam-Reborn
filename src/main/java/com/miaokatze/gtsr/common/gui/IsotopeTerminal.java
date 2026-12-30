// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import java.util.Collections;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.LongSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.miaokatze.gtsr.common.gui.mui2.V9MachineUi;
import com.miaokatze.gtsr.common.isotope.Beam;
import com.miaokatze.gtsr.common.isotope.ThermalCycle.Fuel;
import com.miaokatze.gtsr.common.isotope.ThermalCycle.Setting;
import com.miaokatze.gtsr.common.machine.MTEFluidFuelReactor;
import com.miaokatze.gtsr.common.machine.MTEIsotopeSource;
import com.miaokatze.gtsr.main.GTSteamReborn;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoCharts.MiaoFunctionChart;
import com.miaokatze.miaoui.widget.MiaoCharts.MiaoFunctionChart.Series;
import com.miaokatze.miaoui.widget.MiaoControls.MiaoStepSlider;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoBadge;
import com.miaokatze.miaoui.widget.MiaoDisplay.StatusTone;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoTextField;

import codegt.mui2.v7.modules.CompactStudioFrame;
import codegt.mui2.v7.modules.ConsequenceTelemetryBar;
import codegt.mui2.v7.modules.DomainIconButton;
import codegt.mui2.v7.modules.HeroReadoutCard;
import codegt.mui2.v7.modules.InspectorPropertyGrid;
import codegt.mui2.v7.modules.StatusFooterDock;
import codegt.mui2.v7.modules.V8ControlSurfaces;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;

public final class IsotopeTerminal {

    private IsotopeTerminal() {}

    private static IntSyncValue read(PanelSyncManager manager, String key, IntSupplier value) {
        var sync = new IntSyncValue(value);
        manager.syncValue(key, sync);
        return sync;
    }

    static ModularPanel build(Object controller, PanelSyncManager manager, BooleanSupplier permitted) {
        var machine = (MTEMultiBlockBase) controller;
        var model = new Model();
        model.source = machine instanceof MTEIsotopeSource;
        model.status = read(
            manager,
            "status",
            () -> !machine.mMachine ? 0
                : machine instanceof MTEIsotopeSource source && source.waitingForSupply() ? 3
                    : (machine instanceof MTEFluidFuelReactor reactor ? reactor.producing()
                        : machine.mMaxProgresstime > 0 && ((MTEIsotopeSource) machine).sourceSeconds() > 0
                            && machine.getBaseMetaTileEntity()
                                .isAllowedToWork()) ? 2 : 1);
        IntSupplier current = () -> machine instanceof MTEIsotopeSource n ? n.selectedEnergy()
            : ((MTEFluidFuelReactor) machine).settingValue();
        model.current = read(manager, "readback", current);
        model.command = new IntSyncValue(current, (int value) -> {
            if (manager.isClient() || !permitted.getAsBoolean()) return;
            if (machine instanceof MTEIsotopeSource n) {
                if (value <= n.tuningLimit()) n.selectEnergy(value);
            } else((MTEFluidFuelReactor) machine).configure(value);
        }).allowC2S();
        manager.syncValue("command", model.command);
        if (machine instanceof MTEIsotopeSource n) {
            model.beam = n.isProton() ? Beam.PROTON : Beam.NEUTRON;
            model.limit = read(manager, "limit", n::tuningLimit);
            model.seconds = read(manager, "seconds", n::sourceSeconds);
            model.active = read(manager, "active", n::workingEnergy);
            model.coil = read(manager, "coil", n::level);
            model.critical = read(manager, "critical", () -> n.criticalSource() ? 1 : 0);
        } else {
            var r = (MTEFluidFuelReactor) machine;
            model.heat = read(manager, "heat", r::heat);
            model.left = read(manager, "remaining", r::remaining);
            model.ticks = read(
                manager,
                "ticks",
                () -> r.profile() == null ? 0
                    : r.profile()
                        .ticks());
            model.flow = read(
                manager,
                "flow",
                () -> r.profile() == null ? 0
                    : (int) r.profile()
                        .flow());
            model.rated = new LongSyncValue(
                () -> r.profile() == null ? 0L
                    : r.profile()
                        .rated());
            model.rate = new LongSyncValue(r::steamRate);
            manager.syncValue("rated", model.rated);
            manager.syncValue("rate", model.rate);
        }
        var panel = ModularPanel.defaultPanel(model.source ? "isotope_source" : "isotope_reactor", 312, 214);
        if (manager.isClient() && GTSteamReborn.proxy != null) GTSteamReborn.proxy.mountIsotopeTerminalUi(model, panel);
        return panel;
    }

    @SideOnly(Side.CLIENT)
    public static void mountClientLayout(Object model, ModularPanel panel) {
        new Layout((Model) model, panel);
    }

    private static final class Model {

        boolean source;
        Beam beam;
        IntSyncValue current, command, status, limit, seconds, active, coil, critical, heat, left, ticks, flow;
        LongSyncValue rated, rate;
    }

    @SideOnly(Side.CLIENT)
    private static final class Layout {

        private final Beam beam;
        private final Model data;
        private final UiSkin.Context skin;
        private final boolean source, small;
        private final int w, h, foot;
        private final ModularPanel panel;
        private int limit, coil;
        private Fuel fuel = new Fuel(0, 0, 0);
        private Setting active = new Setting(0, 0), plan = active;
        private int last = -1;
        private final MiaoFunctionChart[] charts = new MiaoFunctionChart[7];
        private boolean applied;
        private int draft, saved;
        private MiaoTextField number;
        private MiaoFunctionChart plot;

        private static String t(String key) {
            return StatCollector.translateToLocal("gtsr.iso." + key);
        }

        Layout(Model model, ModularPanel panel) {
            data = model;
            beam = model.beam;
            this.panel = panel;
            skin = V9MachineUi.industrial();
            skin.attachPanel(panel);
            source = data.source;
            var view = V9MachineUi.viewport();
            int width = view.getScaledWidth(), height = view.getScaledHeight();
            saved = draft = source ? 100 : 0;
            refresh();
            w = Math.min(width - 12, source ? 520 : 628);
            h = Math.min(height - 12, source ? 292 : 294);
            small = w < 500 || h < 260;
            foot = h - 26;
            panel.size(w, h)
                .disableThemeBackground(true)
                .background(CompactStudioFrame.floatingBackdrop(skin));
            panel.child(
                CompactStudioFrame
                    .sectionMat(
                        skin,
                        "head",
                        () -> t(source ? (beam == Beam.PROTON ? "proton" : "source") : "reactor"),
                        () -> "")
                    .pos(6, 5)
                    .size(w - 12, 19));
            panel.onUpdateListener(widget -> refresh());
            panel.child(
                new MiaoBadge(
                    skin,
                    () -> StatCollector.translateToLocal("gtsr.nuclide.ui.state." + data.status.getIntValue()),
                    () -> running() ? StatusTone.ONLINE : StatusTone.WARN).name("state")
                        .pos(w - 90, 7)
                        .size(81, 14));
            if (source) source();
            else reactor();
            int ax = w < 500 ? 53 : 78;
            panel.child(
                new StatusFooterDock(skin, "receipt")
                    .tone(
                        () -> invalid() ? StatusFooterDock.DockTone.ERROR
                            : dirty() ? StatusFooterDock.DockTone.DIRTY
                                : applied ? StatusFooterDock.DockTone.SUCCESS : StatusFooterDock.DockTone.READY)
                    .message(this::hint)
                    .tag(() -> t(dirty() ? "draft" : "set"))
                    .pos(6, foot)
                    .size(w - 18 - 2 * ax, 20));
            panel.child(DomainIconButton.create(skin, "undo", null, this::dirty, null, null, () -> {
                if (source) change(saved);
                else {
                    plan = active;
                    applied = false;
                }
            })
                .pixelKeycap()
                .label(() -> t("undo"))
                .pos(w - 9 - 2 * ax, foot)
                .size(ax, 20));
            panel.child(
                DomainIconButton
                    .create(
                        skin,
                        "apply",
                        null,
                        () -> !invalid() && dirty(),
                        null,
                        null,
                        () -> { data.command.setIntValue(source ? draft : plan.packed()); })
                    .primaryKeycap()
                    .label(() -> t(source ? "apply" : "save"))
                    .pos(w - 6 - ax, foot)
                    .size(ax, 20));
        }

        private void change(int value) {
            draft = value;
            applied = false;
            if (number != null) number.setText(Integer.toString(value));
            if (source && plot != null) plot.setProbeX(validEnergy());
        }

        private boolean dirty() {
            return source ? draft != saved : !plan.equals(active);
        }

        private boolean invalid() {
            return source && (draft < beam.minimum || draft > limit);
        }

        private String vapor(int mode) {
            return t("steam." + (mode % 6));
        }

        private String hint() {
            if (source && limit == 0) return StatCollector.translateToLocal("gtsr.nuclide.ui.state.0");
            if (invalid()) return beam.minimum + "–" + limit + " MeV";
            if (!source)
                return dirty() ? t("reset") : t("leftFuel") + " " + compact(data.left.getIntValue() / 20d) + " s";
            return dirty() ? saved + " → " + draft + " MeV" : saved + " MeV";
        }

        private static String compact(double n) {
            String[] units = { "", "k", "M", "G", "T" };
            int p = 0;
            while (Math.abs(n) >= 1000 && p < units.length - 1) {
                n /= 1000d;
                p++;
            }
            return java.math.BigDecimal.valueOf(n)
                .setScale(2, java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString() + units[p];
        }

        private void gauge(String id, String title, Supplier<String> reading, Supplier<String> sub, int x, int y,
            int width, int height, int color) {
            panel.child(
                new HeroReadoutCard(skin, id).title(() -> t(title))
                    .currentText(reading)
                    .nextText(sub)
                    .readoutStyle(HeroReadoutCard.ReadoutStyle.BOLD_HERO)
                    .barColor(() -> color)
                    .ratio(() -> Double.NaN)
                    .pos(x, y)
                    .size(width, height));
        }

        private void label(String key, int x, int y, int width) {
            panel.child(
                IKey.dynamic(() -> t(key))
                    .asWidget()
                    .name(key + ".label")
                    .pos(x, y)
                    .size(width, 16)
                    .textAlign(Alignment.CenterLeft));
        }

        private int validEnergy() {
            return Math.max(beam.minimum, Math.min(limit, draft));
        }

        private void source() {
            int width = (w - 20) / 3, g = small ? 46 : 62;
            gauge(
                "current",
                "active",
                () -> "" + data.active.getIntValue(),
                () -> t("current"),
                6,
                27,
                width,
                g,
                0xffffbb43);
            gauge(
                "ceiling",
                "limit",
                () -> "" + limit,
                () -> t(
                    data.seconds.getIntValue() == 0 ? "potential"
                        : data.critical.getIntValue() == 1 ? "ceiling" : "normal"),
                10 + width,
                27,
                width,
                g,
                0xff63caff);
            gauge(
                "source",
                "left",
                () -> "" + data.seconds.getIntValue(),
                () -> data.seconds.getIntValue() == 0 ? "—"
                    : t(data.critical.getIntValue() == 1 ? "critical" : "ordinary"),
                14 + 2 * width,
                27,
                width,
                g,
                0xff51e8bb);
            int y = 30 + g, left = (w - 16) * (small ? 48 : 46) / 100, x = 10 + left, area = foot - y - 4;
            panel.child(
                CompactStudioFrame
                    .sectionMat(
                        skin,
                        "tuning",
                        () -> t("energy"),
                        () -> limit == 0 ? "—" : beam.minimum + "–" + limit + " MeV")
                    .pos(6, y)
                    .size(left, area));
            panel.child(
                CompactStudioFrame
                    .sectionMat(
                        skin,
                        "energy.cost",
                        () -> t("curvePower"),
                        () -> invalid() ? "—" : "×" + compact(beam.coefficient(validEnergy(), limit)))
                    .pos(x, y)
                    .size(w - x - 6, area));

            number = new MiaoTextField(skin, "", "MeV", null);
            number.setPattern(java.util.regex.Pattern.compile("[0-9]*"));
            number.value(new StringValue.Dynamic(() -> Integer.toString(draft), s -> {
                draft = s.matches("[0-9]{1,4}") ? Integer.parseInt(s) : 0;
                if (plot != null) plot.setProbeX(validEnergy());
                applied = false;
            }))
                .autoUpdateOnChange(true);
            int gap = small ? 2 : 4, button = small ? 27 : 38, rowY = y + (small ? 17 : 20), rowH = small ? 17 : 21;
            int step = button + gap, sliderY = rowY + rowH + gap, sliderH = small ? 17 : 20;
            int fieldX = 10 + 2 * step, fieldW = left - 8 - 4 * step;
            panel.child(
                V8ControlSurfaces.texture(skin, V8ControlSurfaces.Surface.INPUT)
                    .asWidget()
                    .pos(fieldX, rowY)
                    .size(fieldW, rowH));
            panel.child(
                number.name("energy")
                    .pos(fieldX, rowY)
                    .size(fieldW, rowH)
                    .setMaxLength(4));
            for (int delta : new int[] { -100, -10, 10, 100 }) {
                int bx = delta < 0 ? 10 + (delta == -100 ? 0 : step) : left + 2 - button - (delta == 100 ? 0 : step);
                panel.child(
                    DomainIconButton
                        .create(
                            skin,
                            "energy." + delta,
                            null,
                            () -> limit > 0,
                            null,
                            null,
                            () -> change(Math.max(beam.minimum, Math.min(limit, validEnergy() + delta))))
                        .pixelKeycap()
                        .label(() -> (delta > 0 ? "+" : "") + delta)
                        .pos(bx, rowY)
                        .size(button, rowH));
            }
            // Core controls have immutable axes. Only the active hatch range receives input.
            for (int index = 1; index <= 6; index++) {
                int cap = beam.ceiling(beam.firstTier + index - 1, false);
                Series curve = new Series(t("factor"), "×", 0xff3280ba, 0xffffbb43, e -> beam.coefficient(e, cap));
                charts[index] = new MiaoFunctionChart(
                    skin,
                    "MeV",
                    "×",
                    beam.minimum,
                    cap,
                    1,
                    2,
                    Math.min(saved, cap),
                    () -> Collections.singletonList(curve));
                panel.child(
                    charts[index].name("power.probe." + cap)
                        .pos(x + 2, y + 16)
                        .size(w - x - 10, area - 39)
                        .setEnabledIf(widget -> limit == cap));
                panel.child(
                    new MiaoStepSlider(skin, beam.minimum, cap, 1, "", this::validEnergy, v -> change((int) v))
                        .name("energy.slider." + cap)
                        .pos(10, sliderY)
                        .size(left - 8, sliderH)
                        .setEnabledIf(widget -> limit == cap));
            }
            plot = charts[limit == 0 ? 0 : beam.band(limit) + 1];
            panel.child(
                CompactStudioFrame
                    .sectionMat(
                        skin,
                        "supply",
                        () -> invalid() ? t("supply") : t("medium." + beam.medium(draft)),
                        () -> invalid() ? "—" : beam.ratePerSecond(draft) + " " + t("perSecond"))
                    .pos(x, y + area - 19)
                    .size(w - x - 6, 19));
            int gridY = sliderY + sliderH + gap;
            panel.child(
                new InspectorPropertyGrid(skin, "capacity").title(() -> t("coil") + " " + coil)
                    .badge(() -> coil * 8 + " " + t("lanes"))
                    .addRow(() -> t("lane"), () -> invalid() ? "—" : beam.power(draft, limit, coil) + " EU/t")
                    .addRow(
                        () -> t("full"),
                        () -> invalid() ? "—" : (beam.power(draft, limit, coil) * 8 * coil) + " EU/t")
                    .addRow(() -> t("speed"), () -> (105 - 5 * coil) + "%")
                    .pos(9, gridY)
                    .size(left - 6, y + area - gridY - 3));
        }

        private boolean running() {
            return data.status.getIntValue() == 2;
        }

        private double temperature() {
            return active.temperature(data.heat.getIntValue());
        }

        private void refresh() {
            int value = data.current.getIntValue();
            if (source) {
                int next = data.limit.getIntValue();
                coil = Math.max(1, data.coil.getIntValue());
                if (next != limit) {
                    limit = next;
                    plot = charts[limit == 0 ? 0 : beam.band(limit) + 1];
                    if (plot != null) plot.setProbeX(validEnergy());
                }
            } else if (fuel.ticks() != data.ticks.getIntValue() || fuel.rated() != data.rated.getLongValue()
                || fuel.flow() != data.flow.getIntValue()) {
                    fuel = new Fuel(data.ticks.getIntValue(), data.rated.getLongValue(), data.flow.getIntValue());
                }
            if (last == value || source && value < beam.minimum) return;
            boolean reset = last < 0 || !dirty();
            last = value;
            if (source) {
                saved = value;
                if (reset) change(saved);
            } else {
                active = Setting.unpack(value);
                if (reset) plan = active;
            }
            applied = !dirty() && !reset;
        }

        private void tune(boolean capacity, double value) {
            plan = capacity ? plan.withCapacity(value) : plan.withPressure(value);
            applied = false;
            plot.setProbeX(100);
        }

        private void marker(String key, int x, int y) {
            IDrawable tick = (ctx, l, top, width, height, theme) -> GuiDraw.drawRect(l, top, width, height, 0xffffbf59);
            panel.child(
                tick.asWidget()
                    .pos(x, y)
                    .size(1, small ? 3 : 5));
            int width = small ? 38 : 70;
            panel.child(
                IKey.dynamic(() -> t(key + (small ? ".short" : "")))
                    .asWidget()
                    .pos(x - width / 2, y + (small ? 3 : 6))
                    .size(width, 11)
                    .textAlign(Alignment.Center));
        }

        private void reactor() {
            int g = small ? 46 : 62;
            int col = (w - 24) / 4;
            gauge(
                "steam",
                "rate",
                () -> compact(data.rate.getLongValue()),
                () -> vapor(active.mode()),
                6,
                27,
                col,
                g,
                0xffffbb43);
            gauge(
                "thermal",
                "thermal",
                () -> compact(Math.floor(temperature() * 100) / 100d) + "%",
                () -> t(dirty() ? "plannedHeat" : "target") + " " + compact(plan.maxHeatMJ() / 1000) + " GJ",
                10 + col,
                27,
                col,
                g,
                0xff51e8bb);
            gauge(
                "heating",
                "heating",
                () -> compact(running() && temperature() < 100 ? 100 / active.warmup() : 0),
                () -> dirty() ? t("next") + " " + compact(100 / plan.warmup()) + "%/s"
                    : t("warmup") + " " + compact(plan.warmup()) + "s",
                14 + 2 * col,
                27,
                col,
                g,
                0xffff9051);
            gauge(
                "coolant",
                "coolant",
                () -> compact(running() ? active.coolant(fuel) : 0),
                () -> fuel.ticks() == 0 ? "—" : t("next") + " " + compact(plan.coolant(fuel)) + " L/t",
                18 + 3 * col,
                27,
                col,
                g,
                0xff63caff);
            int y = 30 + g, left = (w - 16) * (small ? 48 : 45) / 100, right = w - 16 - left, area = foot - y - 4;
            panel.child(
                new ConsequenceTelemetryBar(skin, "selector").primaryTag(() -> vapor(plan.mode()))
                    .consequence(() -> fuel.ticks() == 0 ? "—" : compact(plan.steamAt(fuel, 100)) + " L/t")
                    .tone(
                        () -> dirty() ? ConsequenceTelemetryBar.Tone.DRAFT_CHANGE : ConsequenceTelemetryBar.Tone.NORMAL)
                    .pos(6, y)
                    .size(left, 20));
            int row = (area - 41) / 2;
            int dy = small ? 12 : 17;
            for (int i = 0; i < 2; i++) {
                boolean capacity = i == 0;
                String id = capacity ? "heat" : "pressure";
                int top = y + 21 + i * row;
                label(id, 11, top - (small ? 2 : 0), left - 10);
                int sliderW = left - 10, sliderH = small ? 14 : 18;
                panel.child(
                    new MiaoStepSlider(
                        skin,
                        capacity ? 1 : 0,
                        capacity ? 11 : 20,
                        capacity ? 0.01 : 0.02,
                        "",
                        () -> capacity ? plan.capacityMJ() : plan.pressureMPa(),
                        v -> tune(capacity, v)).name(id)
                            .pos(11, top + dy)
                            .size(sliderW, sliderH));
                // The Core slider maps clicks from x+4 through x+width-40.
                int track = sliderW - 44, tickY = top + dy + sliderH - 1;
                if (capacity) {
                    marker("hot", 15 + Math.round(0.35f * track), tickY);
                    marker("super", 15 + Math.round(0.70f * track), tickY);
                } else marker("dense", 15 + track / 2, tickY);
            }
            panel.child(
                IKey.dynamic(
                    () -> (fuel.ticks() == 0 ? "" : t("burn") + " " + compact(plan.duration(fuel) / 20d) + "s  ")
                        + t("yield")
                        + " ×"
                        + compact(plan.peak()))
                    .asWidget()
                    .name("burn")
                    .pos(11, y + area - 19)
                    .size(left - 10, 16)
                    .textAlign(Alignment.CenterLeft));
            int x = left + 10;
            panel.child(
                CompactStudioFrame
                    .sectionMat(
                        skin,
                        "production",
                        () -> t("curve"),
                        () -> fuel.ticks() == 0 ? "—" : compact(plan.steamAt(fuel, plot.probeX())) + " L/t")
                    .pos(x, y)
                    .size(right, area));
            Series line = new Series(t("total"), "%", 0xff21aac1, 0xff51e8bb, temp -> 100 * plan.outputFraction(temp));
            plot = new MiaoFunctionChart(
                skin,
                t("tempAxis"),
                "%",
                0,
                100,
                0,
                100,
                100,
                () -> Collections.singletonList(line));
            panel.child(
                plot.name("production.probe")
                    .pos(x + 2, y + 16)
                    .size(right - 4, area - 18));
        }
    }
}
