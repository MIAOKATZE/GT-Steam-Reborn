// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import static com.miaokatze.gtsr.common.gui.CriticalTerminalPanel.*;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.DoubleValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.SliderWidget;
import com.miaokatze.gtsr.common.critical.CriticalEnergyMath;
import com.miaokatze.gtsr.common.critical.CriticalEnergyRuntime;
import com.miaokatze.gtsr.common.critical.CriticalMachineKind;
import com.miaokatze.gtsr.common.critical.CriticalPlasmaCatalog;
import com.miaokatze.gtsr.common.critical.CriticalSolarPolicy;
import com.miaokatze.gtsr.common.critical.CriticalSolarPolicy.Entry;
import com.miaokatze.gtsr.common.critical.CriticalStellarPolicy;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.widget.MiaoButton;
import com.miaokatze.miaoui.widget.MiaoCharts.MiaoFunctionChart;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoTextField;

import codegt.mui2.v7.modules.AnnunciatorLampBank.LampState;
import codegt.mui2.v7.modules.DualAxisHistoryChart;
import codegt.mui2.v7.modules.DualAxisHistoryChart.AxisSpec;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gtPlusPlus.core.material.MaterialMisc;

@SideOnly(Side.CLIENT)
final class CriticalPowerConsole {

    private static final int MAX = CriticalStellarPolicy.MAX_PARALLEL;
    private final CriticalTerminalPanel ui;
    private final List<double[]> history = new ArrayList<>();
    private DualAxisHistoryChart turbine;
    private MiaoFunctionChart discount;
    private int limit, lastLimit;
    private MiaoTextField limitField;

    CriticalPowerConsole(CriticalTerminalPanel ui) {
        this.ui = ui;
    }

    private CriticalBusinessSnapshot sample() {
        return ui.sample();
    }

    private String value(String key) {
        return sample().value(key);
    }

    private int number(String key) {
        return sample().integer(key);
    }

    private boolean flag(String key) {
        return Boolean.parseBoolean(value(key));
    }

    boolean changed(CriticalMachineKind kind, CriticalBusinessSnapshot before, CriticalBusinessSnapshot after) {
        if (kind == CriticalMachineKind.TURBINE) {
            if (appendHistory() && turbine != null) {
                turbine.setAxes(axis(0), axis(1));
                historyTimeline();
            }
        } else if (kind == CriticalMachineKind.SUN) {
            int actual = after.integer("sun.limit");
            if (limit == lastLimit && actual != lastLimit) setLimit(actual);
            lastLimit = actual;
            if (discount != null && discount.probeX() == before.integer("sun.parallel"))
                discount.setProbeX(after.integer("sun.parallel"));
        } else if (kind == CriticalMachineKind.SOLAR) {
            return !Arrays.equals(solarKeys(before), solarKeys(after));
        }
        return false;
    }

    private static String[] solarKeys(CriticalBusinessSnapshot sample) {
        return new String[] { sample.value("solar.product"), sample.value("solar.active"),
            sample.value("solar.running"), sample.value("solar.coolant"), sample.value("solar.exciter"),
            sample.value("solar.stock"), sample.value("solar.factor"), sample.value("solar.plasma") };
    }

    void layout(CriticalMachineKind kind) {
        int w = ui.w, h = ui.h;
        boolean sun = kind == CriticalMachineKind.SUN;
        int bw = ui.small ? 45 : 73;
        ui.action(
            "power",
            () -> label(sample().productionEnabled() ? "off" : "on"),
            w - 8 - bw,
            h - 26,
            bw,
            false,
            () -> sample().construction.status() == 2);
        int left = w - 12 - bw;
        if (sun) {
            int extinguishWidth = ui.small ? 67 : 78;
            int pauseWidth = ui.small ? 82 : 88;
            ui.confirm(
                "ui.sun.extinguish",
                tr("ui.sun.extinguish"),
                label("extinguish"),
                left - extinguishWidth,
                h - 26,
                extinguishWidth,
                () -> number("sun.phase") != 0);
            left -= extinguishWidth + 4;
            ui.action(
                "ui.sun.production_pause",
                () -> tr("ui.sun.production_pause." + flag("sun.production_paused")),
                left - pauseWidth,
                h - 26,
                pauseWidth,
                false,
                () -> sample().construction.status() == 2);
            left -= pauseWidth + 4;
        }
        ui.add(
            new ParentWidget<>().pos(10, h - 26)
                .size(left - 11, 18)
                .background(
                    fitted(
                        ui::status,
                        () -> sample().runtimeBlockerKey()
                            .isEmpty() ? MUTED : GOLD,
                        false)));
        switch (kind) {
            case SUN -> stellar();
            case SOLAR -> solar();
            case TURBINE -> turbine();
            default -> ui.text(() -> tr("machine." + kind.key), 12, 12, w - 24, 14, FG, false);
        }
    }

    private void metric(int index, String title, Supplier<String> value, int color) {
        ui.metric(index, title, value, () -> "", () -> Double.NaN, color);
    }

    private static LampState lamp(boolean active) {
        return active ? LampState.OK : LampState.OFF;
    }

    private LampState supply(boolean active, String missing) {
        return missing.equals(sample().runtimeBlockerKey()) ? LampState.WARN : lamp(active);
    }

    private void setLimit(int value) {
        limit = Math.max(1, Math.min(MAX, value));
        if (limitField != null) {
            String text = Integer.toString(limit);
            limitField.getStringValue()
                .setStringValue(text);
            limitField.setTextSilent(text);
        }
    }

    private String consumption() {
        String ignition = value("sun.ignition");
        if (!ignition.isEmpty()) return ignition;
        BigInteger power = flag("sun.sustaining") ? BigInteger.valueOf(CriticalStellarPolicy.SUSTAIN_EUT)
            : BigInteger.ZERO;
        return (flag("sun.processing") ? power.add(new BigInteger(sample().power())) : power).toString();
    }

    private void stellar() {
        ui.header(
            ui.machineTitle(CriticalMachineKind.SUN),
            new String[] { label("ignite"), label("hold"), label("fusion") },
            () -> {
                int p = number("sun.phase");
                LampState ignition = p == 6 ? LampState.FAULT
                    : !value("sun.ignition").isEmpty() ? LampState.INFO
                        : supply(p == 3 || p == 4, "runtime.sun.igniting");
                return new LampState[] { ignition, lamp(flag("sun.sustaining")), lamp(flag("sun.processing")) };
            });
        ui.metric(0, label("power"), () -> compact(consumption()), () -> "", () -> Double.NaN, GOLD)
            .hoverSummary(() -> consumption() + " EU/t");
        metric(1, label("parallel"), () -> value("sun.parallel"), AQUA);
        metric(
            2,
            label("saving"),
            () -> percent(flag("sun.legacy") ? 0 : CriticalStellarPolicy.saving(number("sun.parallel"))),
            OK);
        int top = 38 + ui.meterHeight, bottom = ui.h - 30, w = ui.w, y = top + 5;
        ui.box(8, top, w - 16, bottom - top);
        if (limit == 0) limit = lastLimit = Math.max(1, number("sun.limit"));
        int step = ui.small ? 109 : 130, field = w - 16 - step, sx = ui.small ? 91 : 111;
        int saveW = ui.small ? 42 : 58;
        ui.text(() -> label("limit"), 15, y, sx - 17, 18, GOLD, false);
        var input = ui.number("limit", MAX, MAX, () -> limit, v -> limit = v);
        for (var group : input.getChildren())
            for (var child : group.getChildren()) if (child instanceof MiaoTextField text) limitField = text;
        ui.add(
            input.pos(field - saveW - 4, y)
                .size(step, 18));
        ui.button(
            "apply_limit",
            () -> label("apply"),
            w - 16 - saveW,
            y,
            saveW,
            18,
            true,
            () -> ui.link.configure(CriticalMachineKind.SUN, limit))
            .availableIf(() -> ui.link.permitted() && limit != number("sun.limit"));
        var slider = new SliderWidget().name("capSlider")
            .pos(sx, y)
            .size(field - saveW - sx - 10, 18)
            .sliderSize(12, 14)
            .bounds(1, MAX)
            .value(new DoubleValue.Dynamic(() -> limit, v -> setLimit((int) Math.round(v))))
            .background(
                (ctx, x, py, width, height, theme) -> ui.skin.skin()
                    .surfaces()
                    .progressTrack()
                    .draw(ctx, x, py + 6, width, 6, theme))
            .sliderTexture(
                ui.skin.skin()
                    .surfaces()
                    .switchKnob())
            .scrollValues(1, 10, 1, 1);
        ui.add(slider);
        int gw = 30 + ((w - 54) / 16) * 16, gy = y + 22;
        List<MiaoFunctionChart.Series> series = java.util.Collections.singletonList(
            new MiaoFunctionChart.Series(label("saving"), "%", OK, OK, x -> 100 * CriticalStellarPolicy.saving(x)));
        discount = CriticalTerminalCharts.add(
            ui,
            "discount",
            label("p"),
            (w - gw) / 2,
            gy,
            gw,
            bottom - gy - 4,
            MAX,
            50,
            number("sun.parallel"),
            () -> series);
        // Core's standard tick cell is only 18 pixels wide. Keep the full five-digit counts legible.
        discount.overlay((ctx, x, py, width, height, theme) -> {
            int ty = py + height - 20;
            GuiDraw.drawRect(x + 21, ty, width - 23, 9, 0xff14181f);
            GuiDraw.drawRect(
                x + width - 2,
                ty,
                1,
                9,
                ui.skin.skin()
                    .palette()
                    .scrollBorder());
            for (int i = 0; i <= 4; i++) {
                int center = 24 + i * (width - 30) / 4, tx = Math.min(width - 41, center - 19);
                UiBehaviors.drawFittedSingleLine(
                    Integer.toString(MAX * i / 4),
                    x + tx,
                    ty,
                    38,
                    9,
                    MUTED,
                    false,
                    Alignment.Center);
            }
        });
    }

    private boolean appendHistory() {
        double power;
        try {
            power = Double.parseDouble(value("steam.power"));
        } catch (NumberFormatException missing) {
            return false;
        }
        if (!Double.isFinite(power)) return false;
        int efficiency = number("steam.multiplier");
        if (!history.isEmpty()) {
            double[] last = history.get(history.size() - 1);
            if (power == last[0] && efficiency == last[1]) return false;
        }
        history.add(new double[] { power, efficiency });
        if (history.size() > 64) history.remove(0);
        return true;
    }

    private void historyTimeline() {
        // A single observation spans the chart as a horizontal reference at one instant.
        // Only a real change adds a second observation to history.
        if (history.size() == 1) turbine.setTimeline(new long[] { 0, 0 }, ignored -> label("now"));
        else turbine.setTimeline(null, null);
    }

    private AxisSpec axis(int which) {
        double[] values = new double[history.size() == 1 ? 2 : history.size()];
        double max = 1;
        for (int i = 0; i < values.length; i++) {
            values[i] = history.get(Math.min(i, history.size() - 1))[which];
            max = Math.max(max, values[i]);
        }
        int unit = 0;
        if (which == 0) {
            while (max >= 1000 && unit < 6) {
                max /= 1000;
                for (int i = 0; i < values.length; i++) values[i] /= 1000;
                unit++;
            }
            double step = Math.pow(10, Math.floor(Math.log10(max)));
            double upper = Math.ceil(max * 1.15 / step) * step;
            return new AxisSpec(
                label("generation"),
                new String[] { "", "k", "M", "G", "T", "P", "E" }[unit] + "EU/t",
                0,
                upper,
                values);
        }
        double upper = Math.min(CriticalEnergyMath.MAX_EFFICIENCY, Math.ceil(max / 100) * 100 + 100);
        return new AxisSpec(label("efficiency"), "%", 0, upper, values);
    }

    private void turbine() {
        ui.header(
            ui.machineTitle(CriticalMachineKind.TURBINE),
            new String[] { label("inlet"), label("water"), label("grid") },
            () -> new LampState[] { supply(flag("steam.active"), "runtime.turbine.no_steam"),
                lamp(flag("steam.active") && decimal(value("steam.water")) > 0),
                lamp(flag("steam.active") && decimal(value("steam.power")) > 0) });
        metric(0, label("rate"), () -> compact(value("steam.power")), GOLD);
        metric(1, label("efficiency"), () -> value("steam.multiplier") + "%", AQUA);
        metric(2, label("return"), () -> compact(value("steam.water")), OK);
        appendHistory();
        int top = 38 + ui.meterHeight;
        turbine = new DualAxisHistoryChart(ui.skin, axis(0), axis(1), ignored -> {});
        historyTimeline();
        turbine.setTimeStepUnit(label("changes"))
            .pos(8, top)
            .size(ui.w - 16, ui.h - top - 30);
        ui.add(turbine);
    }

    private static Entry entry(List<Entry> options, String id) {
        for (Entry entry : options) if (entry.id.equals(id)) return entry;
        return null;
    }

    private void solar() {
        int product = number("solar.product");
        boolean running = flag("solar.running");
        boolean same = running && number("solar.active") == product;
        Entry coolant = running ? entry(CriticalSolarPolicy.COOLANTS, value("solar.coolant")) : null;
        Entry exciter = running ? entry(CriticalSolarPolicy.EXCITERS, value("solar.exciter")) : null;
        double factor = decimal(value("solar.factor"));
        CriticalPlasmaCatalog.Entry plasma = same && product == 7 ? plasma() : null;
        boolean ready = coolant != null && exciter != null && factor > 0;
        String boost = ready ? compact(Double.toString(factor * coolant.multiplier * exciter.multiplier)) + "x" : "—";
        ui.header(
            ui.machineTitle(CriticalMachineKind.SOLAR),
            new String[] { label("heat"), label("coolant"), label("exciter") },
            () -> new LampState[] {
                supply(running && decimal(value("solar.output")) > 0, "runtime.solar.missing_working_fluid"),
                supply(coolant != null, "runtime.solar.missing_coolant"),
                supply(exciter != null, "runtime.solar.missing_exciter") });
        String name = product < 6 ? tr("steam_mode." + product)
            : product == 6 ? label("salt") : plasma == null ? label("plasma") : plasma.output.getLocalizedName();
        metric(0, label("stock"), () -> same ? compact(value("solar.stock")) : "—", AQUA);
        metric(1, label("output"), () -> same ? compact(value("solar.output")) : "—", GOLD);
        metric(2, label("boost"), () -> boost, OK);
        int y = 38 + ui.meterHeight, left = (ui.w - 20) * (ui.small ? 49 : 48) / 100;
        int height = ui.h - 30 - y, row = (height - 8) / 3;
        FluidStack output = product < 6 ? CriticalEnergyRuntime.steam(product)
            : product == 6 ? MaterialMisc.SOLAR_SALT_HOT.getFluidStack(1) : plasma == null ? null : plasma.output;
        solarCard(0, 8, y, left, row, label("product"), output, name, null);
        FluidStack cold = coolant == null ? null : CriticalEnergyRuntime.solarCoolant(coolant);
        FluidStack active = exciter == null ? null : CriticalEnergyRuntime.solarExciter(exciter);
        solarCard(
            1,
            8,
            y + row + 4,
            left,
            row,
            label("coolant"),
            cold,
            cold == null ? "—" : cold.getLocalizedName(),
            coolant);
        solarCard(
            2,
            8,
            y + 2 * row + 8,
            left,
            height - 2 * row - 8,
            label("exciter"),
            active,
            active == null ? "—" : active.getLocalizedName(),
            exciter);
        int x = 12 + left, width = ui.w - x - 8;
        ui.box(x, y, width, height);
        if (product == 7 && plasma == null) {
            ui.text(() -> label("awaitPlasma"), x + 8, y + 10, width - 16, 16, MUTED, false);
            return;
        }
        // Before first payment the curve is explicitly marked as a reference at unit gain.
        double dimension = ready ? factor : 1;
        Entry coldRef = ready ? coolant : CriticalSolarPolicy.COOLANTS.get(0);
        Entry hotRef = ready ? exciter : CriticalSolarPolicy.EXCITERS.get(0);
        boolean gas = product == 7;
        long scale = gas ? 1_000_000L : 1_000_000_000L;
        double divisor = gas ? 1e6 : product < 3 ? 1e12 : 1e9;
        int maximum = gas ? 900 : 500;
        String inputUnit = gas ? "ML" : "GL", outputUnit = gas ? "ML" : product < 3 ? "TL" : "GL";
        ui.text(
            () -> label(ready ? "yield" : "reference", inputUnit, outputUnit),
            x + 6,
            y + 3,
            width - 12,
            14,
            GOLD,
            false);
        double[] samples = new double[181];
        for (int i = 0; i < samples.length; i++) {
            BigInteger stock = BigInteger.valueOf(Math.round((double) i * maximum * scale / (samples.length - 1)));
            BigInteger amount = product == 7 ? plasma.batchLitres(stock, dimension, coldRef, hotRef)
                .min(stock)
                : product == 6 ? CriticalSolarPolicy.batchHotSaltLitres(stock, dimension, coldRef, hotRef)
                    .min(stock)
                    : CriticalSolarPolicy.steamLitres(
                        CriticalSolarPolicy.batchWaterHalfHeat(stock, dimension, coldRef, hotRef, product),
                        product);
            samples[i] = amount.doubleValue() / divisor;
        }
        var series = java.util.Collections.singletonList(
            new MiaoFunctionChart.Series(
                label("quantity"),
                " " + outputUnit,
                GOLD,
                GOLD,
                u -> CriticalTerminalCharts.interpolate(samples, u / maximum)));
        double at = same && ready ? decimal(value("solar.stock")) / scale : maximum / 2D;
        CriticalTerminalCharts.add(
            ui,
            "yield",
            label("input"),
            x + 4,
            y + 19,
            width - 8,
            height - 23,
            maximum,
            Math.max(.1, Math.ceil(samples[samples.length - 1] * 10) / 10),
            at,
            () -> series);
    }

    private static double decimal(String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException missing) {
            return 0;
        }
    }

    private CriticalPlasmaCatalog.Entry plasma() {
        String id = value("solar.plasma");
        if (!id.isEmpty()) for (CriticalPlasmaCatalog.Entry entry : CriticalPlasmaCatalog.entries())
            if (entry.id.equals(id)) return entry;
        return null;
    }

    private void cycle(int delta) {
        if (ui.link.permitted()) ui.link.configure(CriticalMachineKind.SOLAR, Integer.signum(delta));
    }

    private void solarCard(int index, int x, int y, int w, int h, String role, FluidStack stack, String name,
        Entry entry) {
        int color = index == 0 ? GOLD : index == 1 ? AQUA : PURPLE;
        int side = ui.small ? 20 : 26, size = ui.small ? 16 : 19, right = x + w - size * 2 - 10;
        int sx = x + side + 12, center = y + h / 2;
        ui.box(x, y, w, h);
        ui.add(
            new ParentWidget<>().pos(x + 2, y + 4)
                .size(2, h - 8)
                .background((ctx, px, py, ww, hh, theme) -> GuiDraw.drawRect(px, py, ww, hh, color)));
        ui.add(
            new ParentWidget<>().pos(x + 8, center - side / 2)
                .size(side, side)
                .background(fluid(stack)));
        ui.text(() -> role, sx, center - 13, right - sx, 12, color, false);
        ui.text(() -> name, sx, center, right - sx, 12, FG, false);
        if (index == 0) {
            ButtonWidget<?> card = new ButtonWidget<>();
            card.disableThemeBackground(true)
                .disableHoverThemeBackground(true);
            card.onMousePressed(button -> {
                cycle(button == 1 ? -1 : 1);
                return true;
            });
            card.onMouseScrolled((dir, amount) -> {
                cycle(-dir.modifier);
                return true;
            });
            ui.add(
                card.name("product")
                    .pos(x + 3, y + 2)
                    .size(right - x - 4, h - 4)
                    .tooltipBuilder(t -> {
                        t.addLine(name);
                        t.addLine(label("scroll"));
                    }));
            for (int i = 0; i < 2; i++) {
                int delta = i == 0 ? -1 : 1;
                MiaoButton arrow = new MiaoButton(ui.skin).variant(MiaoButton.Variant.ICON)
                    .icon(i == 0 ? "arrow_left" : "arrow_right")
                    .name(i == 0 ? "previousHeat" : "nextHeat")
                    .pos(right + i * (size + 3), center - size / 2)
                    .size(size, size)
                    .availableIf(ui.link::permitted)
                    .action(() -> cycle(delta));
                arrow.onMouseScrolled((dir, amount) -> {
                    cycle(-dir.modifier);
                    return true;
                });
                ui.add(arrow);
            }
        } else if (entry != null) {
            ui.text(
                () -> compact(Double.toString(entry.multiplier)) + "x",
                right,
                center - 7,
                w + x - right - 7,
                14,
                color,
                true);
        }
    }
}
