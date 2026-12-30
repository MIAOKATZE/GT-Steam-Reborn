// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui.mui2;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoCharts.MiaoFunctionChart;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoBadge;
import com.miaokatze.miaoui.widget.MiaoDisplay.StatusTone;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoTextField;

import codegt.mui2.v7.modules.CompactStudioFrame;
import codegt.mui2.v7.modules.ConsequenceTelemetryBar;
import codegt.mui2.v7.modules.DomainIconButton;
import codegt.mui2.v7.modules.HeroReadoutCard;
import codegt.mui2.v7.modules.InspectorPropertyGrid;
import codegt.mui2.v7.modules.StatusFooterDock;
import codegt.mui2.v7.modules.V7ModuleSkinAssets;

/** The hand terminal reads the last production tick and lets the operator test a new setpoint. */
final class TcdsFlowConsole {

    enum Metric {
        FLOW,
        CAP,
        HEAT,
        ACTUAL,
        EFFICIENCY,
        OUTPUT,
        GAS,
        LIQUID,
        AIR,
        WATER,
        STATUS,
        CHIP
    }

    enum Receipt {
        READY,
        INVALID,
        PENDING,
        APPLIED,
        REJECTED
    }

    interface Session {

        String metric(Metric metric);

        String equation(boolean gas);

        double efficiency();

        int flow();

        List<MiaoFunctionChart.Series> efficiencyCurve();

        boolean formulaPage();

        void formulaPage(boolean show);

        boolean familyActive(boolean gas);

        boolean running();

        String draft();

        void edit(String value);

        void submit(String value);

        Receipt receipt();

        int inlet(boolean gas);
    }

    private final UiSkin.Context skin;
    private final Session data;
    private final ModularPanel panel;
    private final boolean narrow;
    private final int width, height;
    private MiaoTextField input;
    private MiaoFunctionChart overviewChart, detailChart;

    TcdsFlowConsole(ModularPanel panel, UiSkin.Context skin, Session data, int width, int height) {
        this.skin = skin;
        this.data = data;
        this.width = width;
        this.height = height;
        narrow = width < 470 || height < 250;
        this.panel = panel;
        panel.removeAll();
        panel.child(text("tcds_title", () -> tr("title"), 8, 4, width - 108, 14));
        panel.child(
            new MiaoBadge(
                skin,
                () -> data.metric(Metric.STATUS),
                () -> data.running() ? StatusTone.ONLINE : StatusTone.INFO).name("tcds_status")
                    .pos(width - 78, 4)
                    .size(72, 14)
                    .addTooltipLine(hint("formula_shortage"))
                    .addTooltipLine(hint("formula_buffer")));
        ParentWidget<?> overview = new ParentWidget<>().name("tcds_overview")
            .size(width, height)
            .setEnabledIf(widget -> !data.formulaPage());
        panel.child(overview);
        controls(overview);
        overview(overview);
        formula();
        panel.child(
            new StatusFooterDock(skin, "tcds_receipt").tone(this::tone)
                .message(
                    () -> data.metric(Metric.FLOW) + "    "
                        + tr(
                            "mui2." + data.receipt()
                                .name()
                                .toLowerCase(Locale.ROOT)))
                .tag(() -> tr("console.set"))
                .pos(6, height - 23)
                .size(width - 12, 18));
    }

    void acceptSetpoint(int flow) {
        overviewChart.setProbeX(flow);
        detailChart.setProbeX(flow);
    }

    void syncInput() {
        if (!input.getText()
            .equals(data.draft())) input.setTextSilent(data.draft());
    }

    private void controls(ParentWidget<?> root) {
        int labelWidth = narrow ? 37 : 64;
        int inputX = 8 + labelWidth;
        int inputWidth = narrow ? 49 : 83;
        int applyX = inputX + inputWidth + 3;
        int applyWidth = narrow ? 43 : 58;
        int chartWidth = narrow ? 65 : 94;
        int chartX = width - 6 - chartWidth;
        int readX = applyX + applyWidth + 4;
        root.child(text("tcds_input_label", () -> tr("console.setUnit"), 7, 22, labelWidth, 19));
        input = new MiaoTextField(skin, data.draft(), "L/t", null);
        input.value(new StringValue.Dynamic(data::draft, data::edit))
            .autoUpdateOnChange(true)
            .name("tcds_flow_input")
            .pos(inputX, 22)
            .size(inputWidth, 19)
            .setMaxLength(11)
            .addTooltipLine(hint("mui2.input_hint"));
        root.child(input);
        root.child(
            DomainIconButton
                .create(
                    skin,
                    "tcds_apply",
                    null,
                    () -> data.receipt() != Receipt.PENDING,
                    null,
                    null,
                    () -> data.submit(input.getText()))
                .primaryKeycap()
                .label(() -> tr("console.apply"))
                .pos(applyX, 22)
                .size(applyWidth, 19)
                .addTooltipLine(hint("confirm_hint")));
        root.child(
            new ConsequenceTelemetryBar(skin, "tcds_actual_value").primaryTag(() -> tr("console.inlet"))
                .consequence(() -> data.metric(Metric.ACTUAL))
                .detailTooltip(() -> tr("formula_flow"))
                .pos(readX, 22)
                .size(chartX - readX - 4, 19));
        DomainIconButton help = DomainIconButton
            .create(skin, "tcds_formula_help", null, null, null, null, () -> data.formulaPage(true))
            .pixelKeycap()
            .label(() -> tr("console.curveKey"))
            .pos(chartX, 22)
            .size(chartWidth, 19);
        help.tooltipBuilder(tooltip -> {
            for (String key : new String[] { "flow", "efficiency", "output", "cap", "consumption", "shortage", "buffer",
                "chip" }) {
                tooltip.addLine(hint("formula_" + key));
            }
        });
        help.getTooltip()
            .showUpTimer(0);
        root.child(help);
    }

    private void overview(ParentWidget<?> root) {
        int bodyY = 46, gap = 4, left = (width - 12 - gap) * 47 / 100;
        int rightX = 6 + left + gap, right = width - 6 - rightX;
        int heroH = narrow ? 56 : 70;
        root.child(
            new HeroReadoutCard(skin, "tcds_output_value")
                .title(() -> tr(narrow ? "console.steamShort" : "console.steam"))
                .currentText(() -> rateNumber(Metric.OUTPUT))
                .nextText(() -> tr("mui2.chip_output") + " " + data.metric(Metric.CHIP))
                .hoverSummary(() -> tr("formula_output"))
                .ratio(() -> Double.NaN)
                .pos(6, bodyY)
                .size(left, heroH));
        int tableY = bodyY + heroH + gap;
        fuelTable(root, 6, tableY, left, height - 27 - tableY);
        int conditionH = narrow ? 53 : 69;
        root.child(
            new InspectorPropertyGrid(skin, "tcds_condition").title(() -> tr("console.operating"))
                .badge(() -> tr("console.live"))
                .addRow(() -> tr("mui2.heat"), () -> data.metric(Metric.HEAT) + " / " + data.metric(Metric.CAP))
                .addMeterRow(
                    () -> tr("mui2.efficiency"),
                    () -> data.metric(Metric.EFFICIENCY),
                    data::efficiency,
                    () -> V7ModuleSkinAssets.tokens(skin).accentBright)
                .pos(rightX, bodyY)
                .size(right, conditionH));
        int chartY = bodyY + conditionH + gap;
        int chartH = height - 27 - chartY;
        root.child(
            CompactStudioFrame.sectionMat(skin, "tcds_curve_mat", () -> tr("console.curveTitle"), () -> "%")
                .pos(rightX, chartY)
                .size(right, chartH));
        overviewChart = chart("tcds_efficiency_overview", right - 4, chartH - 16);
        root.child(overviewChart.pos(rightX + 2, chartY + 14));
    }

    private void fuelTable(ParentWidget<?> root, int x, int y, int w, int h) {
        int conversionH = (h - 3) * 55 / 100;
        root.child(
            CompactStudioFrame.sectionMat(skin, "tcds_fuel_mat", () -> tr("console.fuelPaths"), () -> "L/t")
                .pos(x, y)
                .size(w, conversionH));
        int a = x + 5, c = x + w * 48 / 100, e = x + w - 5;
        int step = (conversionH - 16) / 3;
        int labelWidth = w * 28 / 100;
        int rowY = y + 15;
        root.child(
            text("tcds_inlet_label", () -> tr("console.in"), a + labelWidth, rowY, c - a - labelWidth + 7, step)
                .textAlign(Alignment.CenterRight));
        root.child(
            text("tcds_yield_label", () -> tr("console.derived"), c + 11, rowY, e - c - 11, step)
                .textAlign(Alignment.CenterRight)
                .addTooltipLine(hint("formula_output")));
        for (int i = 0; i < 2; i++) {
            boolean gas = i == 0;
            String id = gas ? "gas" : "liquid";
            int r = rowY + (i + 1) * step;
            root.child(text("tcds_" + id + "_label", () -> tr("derive_" + id), a, r, labelWidth, step));
            root.child(
                text(
                    "tcds_" + id + "_in",
                    () -> Integer.toString(data.inlet(gas)),
                    a + labelWidth,
                    r,
                    c - a - labelWidth + 7,
                    step).textAlign(Alignment.CenterRight));
            root.child(
                text(
                    "tcds_" + id + "_value",
                    () -> data.familyActive(gas) ? rateNumber(gas ? Metric.GAS : Metric.LIQUID) : tr("console.off"),
                    c + 11,
                    r,
                    e - c - 11,
                    step).textAlign(Alignment.CenterRight)
                        .addTooltipLine(IKey.dynamic(() -> data.equation(gas)))
                        .tooltipAutoUpdate(true));
        }
        int utilitiesY = y + conversionH + 3, utilitiesH = h - conversionH - 3;
        root.child(
            CompactStudioFrame.sectionMat(skin, "tcds_utilities_mat", () -> tr("mui2.consumption"), null)
                .pos(x, utilitiesY)
                .size(w, utilitiesH));
        int line = (utilitiesH - 16) / 2;
        amount(root, "air", () -> tr("kv_air"), Metric.AIR, a, utilitiesY + 15, e - a, line);
        amount(root, "water", () -> tr("kv_water"), Metric.WATER, a, utilitiesY + 15 + line, e - a, line);
    }

    private void amount(ParentWidget<?> root, String id, Supplier<String> name, Metric metric, int x, int y, int w,
        int h) {
        root.child(text("tcds_" + id + "_label", name, x, y, w / 2, h));
        TextWidget<?> value = text("tcds_" + id + "_value", () -> data.metric(metric), x + w / 2, y, w - w / 2, h)
            .textAlign(Alignment.CenterRight);
        if (metric == Metric.AIR) value.addTooltipLine(IKey.lang("gtsr.tcds_terminal.air_ratio"));
        root.child(value);
    }

    private void formula() {
        int foot = height - 27;
        ParentWidget<?> page = new ParentWidget<>().name("tcds_formula_page")
            .size(width, height)
            .setEnabledIf(widget -> data.formulaPage());
        panel.child(page);
        page.child(
            CompactStudioFrame.sectionMat(skin, "tcds_probe_mat", () -> tr("console.probeTitle"), null)
                .pos(6, 22)
                .size(width - 12, foot - 22));
        page.child(
            DomainIconButton.create(skin, "tcds_formula_back", null, null, null, null, () -> data.formulaPage(false))
                .pixelKeycap()
                .label(() -> tr("mui2.back"))
                .pos(width - 72, 23)
                .size(62, 16));
        detailChart = chart("tcds_efficiency_chart", width - 20, foot - 76);
        page.child(detailChart.pos(10, 41));
        page.child(text("tcds_probe_value", () -> {
            double probe = detailChart.probeX();
            return (probe == (int) probe ? Integer.toString((int) probe) : Double.toString(probe)) + " L/t";
        }, width - 149, 24, 70, 14).textAlign(Alignment.CenterRight)
            .addTooltipLine(hint("mui2.curve_hint")));
        for (int i = 0; i < 2; i++) {
            boolean gas = i == 0;
            String id = gas ? "gas" : "liquid";
            page.child(
                text(
                    "tcds_" + id + "_equation",
                    () -> tr("derive_" + id) + "   " + data.equation(gas),
                    12,
                    foot - 28 + i * 12,
                    width - 24,
                    12).setEnabledIf(widget -> data.familyActive(gas)));
        }
    }

    private MiaoFunctionChart chart(String name, int w, int h) {
        return new MiaoFunctionChart(
            skin,
            tr("console.probe"),
            "%",
            1,
            5001,
            0,
            100,
            data.flow(),
            data::efficiencyCurve).name(name)
                .size(w, h)
                .addTooltipLine(hint("mui2.curve_hint"));
    }

    private String rateNumber(Metric metric) {
        String rate = data.metric(metric);
        return rate.endsWith(" L/t") ? rate.substring(0, rate.length() - 4) : rate;
    }

    private StatusFooterDock.DockTone tone() {
        switch (data.receipt()) {
            case INVALID:
            case REJECTED:
                return StatusFooterDock.DockTone.ERROR;
            case PENDING:
                return StatusFooterDock.DockTone.PENDING;
            case APPLIED:
                return StatusFooterDock.DockTone.SUCCESS;
            default:
                return data.draft()
                    .trim()
                    .equals(Integer.toString(data.flow())) ? StatusFooterDock.DockTone.READY
                        : StatusFooterDock.DockTone.DIRTY;
        }
    }

    private static TextWidget<?> text(String name, Supplier<String> value, int x, int y, int w, int h) {
        return IKey.dynamic(value)
            .asWidget()
            .name(name)
            .pos(x, y)
            .size(w, h)
            .textAlign(Alignment.CenterLeft);
    }

    private static String tr(String suffix) {
        return StatCollector.translateToLocal("gtsr.tcds_terminal." + suffix);
    }

    private static IKey hint(String suffix) {
        return IKey.dynamic(() -> tr(suffix));
    }
}
