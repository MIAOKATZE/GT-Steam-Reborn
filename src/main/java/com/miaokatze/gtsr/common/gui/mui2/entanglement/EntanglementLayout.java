// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui.mui2.entanglement;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoButton;
import com.miaokatze.miaoui.widget.MiaoCharts.MiaoFunctionChart;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoBadge;
import com.miaokatze.miaoui.widget.MiaoDisplay.StatusTone;
import com.miaokatze.miaoui.widget.MiaoDraw;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoScrollList;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoTextField;

import codegt.mui2.v7.modules.ConsequenceTelemetryBar;
import codegt.mui2.v7.modules.EquipmentMaterialRow;
import codegt.mui2.v7.modules.HeroReadoutCard;
import codegt.mui2.v7.modules.V7ModuleSkinAssets;
import codegt.mui2.v7.modules.V8ControlSurfaces;

/** The shared layout for the two entanglement terminals. */
final class EntanglementLayout {

    interface Session {

        boolean available();

        boolean critical();

        String status();

        StatusTone statusTone();

        String formula();

        String equation();

        String saturation();

        String predictionWarning();

        String exactStored(int row);

        String exactUse(int row);

        List<MiaoFunctionChart.Series> curve();

        String curveProbe(List<MiaoFunctionChart.Series> curve, double flow);

        double selectedFlow();

        double maxFlow();

        double maxGain();

        boolean details();

        void details(boolean show);

        int textHeight(String text, int width);

        double metric(int index);

        double metricRatio(int index);

        String metricForecast(int index);

        String metricNext(int index);

        int rowCapacity();

        int ruleCount();

        String fluid(int row);

        FluidStack fluidStack(int row);

        String hatch(int row);

        String stored(int row);

        String draft(int row);

        String consume(int row);

        String effect(int row);

        String receipt();

        String pageLabel();

        boolean pageAvailable(int delta);

        void page(int delta);

        void edit(int row, String value);

        void discard();

        void defaults();

        boolean canSubmit();

        void submit();

        double nextMetric(int index);

        double nextMetricRatio(int index);

        String metricDelta(int index);

        int fluidKind(int row);

        boolean rowInvalid(int row);

        boolean anyInvalid();

        boolean isFallbackTakeover();

        boolean isDangerWarning();

        boolean isDirty();

        String telemetryPrimaryTag();

        String telemetryConsequence();

        String receiptCode();
    }

    private static final String[] METRICS = { "heat", "overlimit", "instability", "tear" };
    private static final String[] COLUMNS = { "fluid", "limit", "stored", "consume", "effect" };
    private static final int[] COLUMN_WIDTHS_WIDE = { 33, 24, 14, 14, 15 };
    private static final int[] COLUMN_WIDTHS_NARROW = { 32, 24, 14, 15, 15 };
    private static final int MARGIN = 8;
    private static final int ROW_HEIGHT = 24;

    private EntanglementLayout() {}

    static void attach(ModularPanel panel, UiSkin.Context skin, Session session, int width, int height) {
        int inner = width - 2 * MARGIN;
        panel.removeAll();
        if (session.details()) {
            detail(panel, skin, session, width, height, inner);
            return;
        }
        boolean wide = inner >= 500 && height >= 280;

        Runnable openFormula = () -> {
            session.details(true);
            attach(panel, skin, session, width, height);
        };

        int headerY = 5;
        int headerH = 19;
        panel.child(MiaoDraw.canvas((ctx, cw, ch, wt) -> {
            V7ModuleSkinAssets.Tokens tk = V7ModuleSkinAssets.tokens(skin);
            V7ModuleSkinAssets.drawChunkyFrame(0, 0, cw, ch, tk.outline, tk.bevelDark, tk.surfaceBg);
            GuiDraw.drawRect(2, 2, 3, ch - 4, tk.accentBright);
        })
            .pos(MARGIN, headerY)
            .size(inner, headerH));

        int formulaBtnW = wide ? 64 : 52;
        int statusW = wide ? 88 : 66;
        int titleW = Math.max(80, inner - formulaBtnW - statusW - 14);
        panel.child(
            text("title", literalKey(session.critical() ? "cess" : "sse")).pos(MARGIN + 8, headerY + 2)
                .size(titleW, 15));
        panel.child(
            status(skin, session).pos(MARGIN + inner - formulaBtnW - statusW - 6, headerY + 2)
                .size(statusW, 15));
        panel.child(
            formulaButton(skin, openFormula).pos(MARGIN + inner - formulaBtnW - 2, headerY + 2)
                .size(formulaBtnW, 15));

        int teleY = headerY + headerH + 3;
        int teleH = wide ? 22 : 24;
        ConsequenceTelemetryBar telemetryBar = new ConsequenceTelemetryBar(skin, "ent7.formula").tone(() -> {
            if (session.anyInvalid()) return ConsequenceTelemetryBar.Tone.INVALID;
            if (session.isDangerWarning()) return ConsequenceTelemetryBar.Tone.DANGER;
            if (session.isFallbackTakeover()) return ConsequenceTelemetryBar.Tone.FALLBACK;
            if (session.isDirty()) return ConsequenceTelemetryBar.Tone.DRAFT_CHANGE;
            return ConsequenceTelemetryBar.Tone.NORMAL;
        })
            .primaryTag(session::telemetryPrimaryTag)
            .consequence(session::telemetryConsequence)
            .detailTooltip(() -> session.equation() + "  |  " + session.predictionWarning());
        telemetryBar.pos(MARGIN, teleY)
            .size(inner, teleH);
        panel.child(telemetryBar);

        int gaugeY = teleY + teleH + 3;
        int gaugeH = wide ? 66 : 42;
        int metricCount = session.critical() ? 4 : 3;
        int gaugeGap = 4;
        int gaugeW = (inner - gaugeGap * (metricCount - 1)) / metricCount;
        for (int i = 0; i < metricCount; i++) {
            final int idx = i;
            int gx = MARGIN + i * (gaugeW + gaugeGap);
            int gw = (i == metricCount - 1) ? (inner - i * (gaugeW + gaugeGap)) : gaugeW;
            HeroReadoutCard card = new HeroReadoutCard(skin, "ent7.metric." + idx)
                .readoutStyle(HeroReadoutCard.ReadoutStyle.BOLD_HERO)
                .title(() -> tr(!wide && idx == 3 ? "tear_short" : METRICS[idx]))
                .currentText(() -> session.available() ? formatPercentShort(session.metric(idx)) : "—")
                .nextText(() -> session.metricNext(idx))
                .deltaText(() -> session.metricDelta(idx))
                .ratio(() -> session.metricRatio(idx))
                .nextRatio(() -> session.nextMetricRatio(idx))
                .barColor(() -> metricColor(idx))
                .deltaColor(() -> deltaColor(idx, session.nextMetric(idx) - session.metric(idx), skin))
                .hoverSummary(() -> session.metricForecast(idx));
            card.pos(gx, gaugeY)
                .size(gw, gaugeH);
            panel.child(card);
        }

        int footerReserve = wide ? 42 : 40;
        int tableHeaderY = gaugeY + gaugeH + 3;
        int tableHeaderH = wide ? 24 : 14;
        int tableY = tableHeaderY + tableHeaderH;
        int eqHeight = wide && height >= 310 ? 34 : 0;
        int tableHeight = Math.max(58, height - tableY - footerReserve - (eqHeight > 0 ? eqHeight + 4 : 0));

        MiaoTextField[] fields = rules(
            panel,
            skin,
            session,
            inner,
            tableHeaderY,
            tableHeaderH,
            tableY,
            tableHeight,
            wide);

        if (eqHeight > 0) {
            liveCalculation(panel, skin, session, inner, tableY + tableHeight + 4, eqHeight);
        }

        footer(panel, skin, session, fields, inner, wide);
        if (panel.isValid()) panel.scheduleResize();
    }

    private static void liveCalculation(ModularPanel panel, UiSkin.Context skin, Session session, int width, int y,
        int height) {
        ParentWidget<?> box = new ParentWidget<>().name("ent7.live-calculation")
            .pos(MARGIN, y)
            .size(width, height);
        box.child(MiaoDraw.canvas((ctx, cw, ch, wt) -> {
            V7ModuleSkinAssets.Tokens tk = V7ModuleSkinAssets.tokens(skin);
            int border = session.anyInvalid() ? tk.statusError
                : (session.isFallbackTakeover() ? tk.accentBright : tk.bevelDark);
            V7ModuleSkinAssets.drawChunkyFrame(0, 0, cw, ch, tk.outline, border, tk.chartBg);
            GuiDraw.drawRect(2, 2, 2, ch - 4, border);
            UiBehaviors.drawFittedSingleLine(
                tr("formula_title"),
                7,
                3,
                96,
                10,
                tk.accentBright,
                !tk.light,
                Alignment.CenterLeft);
            UiBehaviors.drawFittedSingleLine(
                session.predictionWarning(),
                108,
                3,
                Math.max(40, cw - 114),
                10,
                session.anyInvalid() ? tk.statusError : tk.textMuted,
                !tk.light,
                Alignment.CenterRight);
            GuiDraw.drawRect(6, 14, cw - 12, 1, tk.divider);
        })
            .pos(0, 0)
            .size(width, height));

        int leftW = (width - 20) * 56 / 100;
        box.child(
            text("live-equation", IKey.dynamic(session::equation)).pos(7, 17)
                .size(leftW, 18)
                .textAlign(Alignment.CenterLeft));
        box.child(
            text("live-saturation", IKey.dynamic(session::saturation)).pos(11 + leftW, 17)
                .size(Math.max(40, width - leftW - 18), 18)
                .textAlign(Alignment.CenterRight));
        panel.child(box);
    }

    private static void footer(ModularPanel panel, UiSkin.Context skin, Session session, MiaoTextField[] fields,
        int inner, boolean wide) {
        int receiptBottom = wide ? 26 : 24;
        int btnH = wide ? 19 : 18;
        int receiptW = inner - 78;

        panel.child(MiaoDraw.canvas((ctx, cw, ch, wt) -> {
            V7ModuleSkinAssets.Tokens tk = V7ModuleSkinAssets.tokens(skin);
            String code = session.receiptCode();
            int accent = "invalid".equals(code) || "rejected".equals(code) || "conflict".equals(code) ? tk.statusError
                : ("applied".equals(code) ? tk.statusOnline
                    : ("draft".equals(code) || "default_draft".equals(code) || "pending".equals(code) ? tk.statusWarn
                        : tk.bevelDark));
            V7ModuleSkinAssets.drawChunkyFrame(0, 0, cw, ch, tk.outline, accent, tk.insetBg);
            GuiDraw.drawRect(2, 2, 3, ch - 4, accent);
        })
            .left(MARGIN)
            .bottom(receiptBottom)
            .size(receiptW, 16));

        panel.child(
            text("receipt", IKey.dynamic(session::receipt)).left(MARGIN + 8)
                .bottom(receiptBottom)
                .size(receiptW - 12, 16)
                .addTooltipLine(IKey.dynamic(session::receipt))
                .tooltipAutoUpdate(true));

        panel.child(
            button(skin, "previous", () -> "<", () -> session.page(-1)).availableIf(() -> session.pageAvailable(-1))
                .right(60)
                .bottom(receiptBottom)
                .size(18, 16));
        panel.child(
            text("page", IKey.dynamic(session::pageLabel)).right(28)
                .bottom(receiptBottom)
                .size(30, 16)
                .textAlign(Alignment.Center));
        panel.child(
            button(skin, "next", () -> ">", () -> session.page(1)).availableIf(() -> session.pageAvailable(1))
                .right(MARGIN)
                .bottom(receiptBottom)
                .size(18, 16));

        int buttonWidth = (inner - 10) / 3;
        panel.child(button(skin, "discard", () -> tr("discard_short"), () -> {
            session.discard();
            refreshFields(fields, session);
        }).left(MARGIN)
            .bottom(4)
            .size(buttonWidth, btnH));
        panel.child(button(skin, "defaults", () -> tr("defaults_short"), () -> {
            session.defaults();
            refreshFields(fields, session);
        }).left(MARGIN + buttonWidth + 5)
            .bottom(4)
            .size(buttonWidth, btnH));
        panel.child(
            button(skin, "apply", () -> tr("apply"), session::submit).variant(MiaoButton.Variant.PRIMARY)
                .availableIf(session::canSubmit)
                .right(MARGIN)
                .bottom(4)
                .size(inner - 2 * (buttonWidth + 5), btnH));
    }

    private static void detail(ModularPanel panel, UiSkin.Context skin, Session session, int width, int height,
        int inner) {
        panel.child(MiaoDraw.canvas((ctx, cw, ch, wt) -> {
            V7ModuleSkinAssets.Tokens tk = V7ModuleSkinAssets.tokens(skin);
            V7ModuleSkinAssets.drawChunkyFrame(0, 0, cw, ch, tk.outline, tk.accent, tk.surfaceBg);
            GuiDraw.drawRect(2, 2, 3, ch - 4, tk.accentBright);
        })
            .pos(MARGIN, 5)
            .size(inner, 20));
        panel.child(
            text("detail-title", literalKey("formula_title")).pos(MARGIN + 8, 7)
                .size(inner - 108, 16));
        panel.child(button(skin, "formula-back", () -> tr("back"), () -> {
            session.details(false);
            attach(panel, skin, session, width, height);
        }).right(MARGIN + 2)
            .top(7)
            .size(92, 16));

        MiaoScrollList serve = new MiaoScrollList(skin);
        serve.name("ent7.formula-scroll")
            .pos(MARGIN, 29)
            .size(inner, height - 35);
        int textWidth = inner - 22;
        ParentWidget<?> rows = new ParentWidget<>().width(textWidth + 4);
        serve.addRow(rows);
        panel.child(serve);

        int y = 4;
        String[] expressions = { session.equation(), session.saturation() };
        for (int i = 0; i < expressions.length; i++) {
            int lineHeight = Math.max(12, session.textHeight(expressions[i], textWidth - 8) + 4);
            final int lh = lineHeight;
            final int idx = i;
            rows.child(MiaoDraw.canvas((ctx, cw, ch, wt) -> {
                V7ModuleSkinAssets.Tokens tk = V7ModuleSkinAssets.tokens(skin);
                V7ModuleSkinAssets
                    .drawChunkyFrame(0, 0, cw, ch, tk.outline, idx == 0 ? tk.accentBright : tk.bevelDark, tk.chartBg);
            })
                .pos(2, y)
                .size(textWidth, lh));
            rows.child(
                text("detail-term." + i, IKey.str(expressions[i])).pos(6, y + 2)
                    .size(textWidth - 8, lh - 3)
                    .textAlign(Alignment.CenterLeft));
            y += lh + 3;
        }

        double maxFlow = session.maxFlow();
        if (maxFlow > 0) {
            List<MiaoFunctionChart.Series> curve = session.curve();
            int chartHeight = Math.min(132, Math.max(76, height - 110));
            MiaoFunctionChart chart = new MiaoFunctionChart(
                skin,
                "mB/s",
                "%/s",
                0,
                maxFlow,
                0,
                session.maxGain(),
                session.selectedFlow(),
                () -> curve).name("ent7.heat-curve")
                    .pos(2, y)
                    .size(textWidth, chartHeight)
                    .addTooltipLine(literalKey("curve_hint"));
            chart.overlay((context, x, chartY, chartWidth, h, theme) -> {
                V7ModuleSkinAssets.Tokens tokens = V7ModuleSkinAssets.tokens(skin);
                int readoutY = chartY + h - 12;
                GuiDraw.drawRect(x + 2, readoutY, chartWidth - 4, 11, tokens.chartBg);
                GuiDraw.drawRect(x + 2, readoutY, chartWidth - 4, 1, tokens.divider);
                GuiDraw.drawRect(x + 5, readoutY + 4, 3, 3, tokens.accentBright);
            });
            rows.child(chart);
            rows.child(
                text("curve-reading", IKey.dynamic(() -> session.curveProbe(curve, chart.probeX())))
                    .color(V7ModuleSkinAssets.tokens(skin).textPrimary)
                    .pos(13, y + chartHeight - 11)
                    .size(textWidth - 16, 10));
            y += chartHeight + 6;
        }

        for (int i = 0; i <= 10; i++) {
            String translated = tr("rule_" + i);
            int lineHeight = Math.max(11, session.textHeight(translated, textWidth - 6) + 2);
            rows.child(
                text("rule-help." + i, IKey.str(translated)).pos(4, y)
                    .size(textWidth - 6, lineHeight)
                    .textAlign(Alignment.TopLeft));
            y += lineHeight + 3;
        }
        rows.height(y + 4);
        if (panel.isValid()) panel.scheduleResize();
    }

    private static MiaoBadge status(UiSkin.Context skin, Session session) {
        return new MiaoBadge(skin, session::status, session::statusTone).name("ent7.status");
    }

    private static MiaoButton formulaButton(UiSkin.Context skin, Runnable openFormula) {
        return button(skin, "formula-help", () -> tr("formula_short"), openFormula)
            .addTooltipLine(literalKey("formula_title"));
    }

    private static MiaoTextField[] rules(ModularPanel panel, UiSkin.Context skin, Session session, int width,
        int headerY, int headerH, int tableY, int tableHeight, boolean wide) {
        panel.child(MiaoDraw.canvas((ctx, cw, ch, wt) -> {
            V7ModuleSkinAssets.Tokens tk = V7ModuleSkinAssets.tokens(skin);
            V7ModuleSkinAssets.drawChunkyFrame(0, 0, cw, ch, tk.outline, tk.bevelDark, tk.surfaceBg);
            if (wide) {
                GuiDraw.drawRect(2, 12, cw - 4, 1, tk.divider);
            }
        })
            .pos(MARGIN, headerY)
            .size(width, headerH));

        if (wide) {
            panel.child(
                text("rules", literalKey("rules_short")).pos(MARGIN + 6, headerY + 1)
                    .size(100, 11));
            panel.child(
                text("limit-key", literalKey("limit_short_help")).pos(MARGIN + 110, headerY + 1)
                    .size(width - 116, 11)
                    .textAlign(Alignment.CenterRight));
        }

        int[] colPct = wide ? COLUMN_WIDTHS_WIDE : COLUMN_WIDTHS_NARROW;
        int[] x = new int[COLUMNS.length];
        int[] w = new int[COLUMNS.length];
        int left = 4;
        int colLabelY = wide ? headerY + 13 : headerY + 2;
        for (int i = 0; i < COLUMNS.length; i++) {
            x[i] = left;
            w[i] = (width - 16) * colPct[i] / 100;
            left += w[i];
            panel.child(
                text("column." + i, literalKey("column_" + COLUMNS[i])).pos(MARGIN + 2 + x[i], colLabelY)
                    .size(w[i] - 2, 11)
                    .scale(wide ? 1f : 0.88f));
        }

        MiaoScrollList table = new MiaoScrollList(skin);
        table.name("ent7.rules-table")
            .pos(MARGIN, tableY)
            .size(width, tableHeight);
        ParentWidget<?> rows = new ParentWidget<>().width(width - 12)
            .height(ROW_HEIGHT * Math.max(1, session.ruleCount()));
        rows.onUpdateListener(widget -> {
            int required = Math.max(1, session.ruleCount()) * ROW_HEIGHT;
            if (widget.getArea().height != required) widget.height(required)
                .scheduleResize();
        });
        panel.child(table.addRow(rows));
        rows.child(
            text("empty", IKey.dynamic(() -> tr(session.available() ? "no_inputs_short" : "syncing"))).pos(6, 2)
                .size(width - 20, 20)
                .setEnabledIf(widget -> session.ruleCount() == 0));

        MiaoTextField[] fields = new MiaoTextField[session.rowCapacity()];
        UITexture iconFrame = V8ControlSurfaces.texture(skin, V8ControlSurfaces.Surface.SLOT_RIM);
        int iconSize = wide ? 20 : 16;
        for (int i = 0; i < fields.length; i++) {
            final int row = i;
            ParentWidget<?> line = new ParentWidget<>().pos(0, i * ROW_HEIGHT)
                .size(width - 12, ROW_HEIGHT)
                .setEnabledIf(widget -> row < session.ruleCount())
                .background((ctx, rowX, rowY, cw, ch, theme) -> {
                    V7ModuleSkinAssets.Tokens tk = V7ModuleSkinAssets.tokens(skin);
                    boolean invalid = session.rowInvalid(row);
                    int rowBg = invalid ? (tk.light ? 0xFFFBE2DC : 0xFF2B171B)
                        : (row % 2 == 0 ? tk.chartBg : tk.insetBg);
                    GuiDraw.drawRect(rowX, rowY, cw, ch - 1, rowBg);
                    if (invalid) {
                        GuiDraw.drawBorderInsideXYWH(rowX, rowY, cw, ch - 1, tk.statusError);
                    } else {
                        GuiDraw.drawRect(rowX, rowY + ch - 1, cw, 1, tk.divider);
                    }
                    int fluid = fluidColor(session.fluidKind(row));
                    GuiDraw.drawRect(rowX + 2, rowY + 4, 3, ch - 9, invalid ? tk.statusError : fluid);
                });

            line.child(MiaoDraw.canvas((ctx, cw, ch, theme) -> {
                FluidStack stack = session.fluidStack(row);
                if (stack == null || stack.getFluid() == null
                    || (stack.getFluid()
                        .getIcon(stack) == null
                        && stack.getFluid()
                            .getStillIcon() == null))
                    return;
                iconFrame.draw(ctx, 0, 0, cw, ch, theme);
                EquipmentMaterialRow.drawNativeFluidIcon(stack, 2, 2, cw - 4);
            })
                .name("ent7.fluid-icon." + row)
                .pos(6, (ROW_HEIGHT - iconSize) / 2)
                .size(iconSize));

            line.child(
                text("fluid." + i, IKey.dynamic(() -> session.fluid(row))).pos(x[0] + iconSize + 4, 0)
                    .size(Math.max(24, w[0] - iconSize - 5), ROW_HEIGHT)
                    .scale(wide ? 1f : 0.88f)
                    .addTooltipLine(IKey.dynamic(() -> session.hatch(row)))
                    .tooltipAutoUpdate(true));

            MiaoTextField limit = new MiaoTextField(skin, session.draft(i), tr("all"), null);
            fields[i] = limit;
            limit.autoUpdateOnChange(true)
                .value(
                    new StringValue.Dynamic(
                        () -> session.draft(row),
                        next -> {
                            if (!session.draft(row)
                                .equals(next)) session.edit(row, next);
                        }))
                .name("ent7.limit." + i)
                .pos(x[1], 2)
                .size(w[1] - 5, 20)
                .setMaxLength(19)
                .addTooltipLine(literalKey("limit_short_help"));
            line.child(limit);

            line.child(
                text("stored." + i, IKey.dynamic(() -> session.stored(row))).pos(x[2], 0)
                    .size(w[2] - 2, ROW_HEIGHT)
                    .addTooltipLine(IKey.dynamic(() -> session.exactStored(row))));
            line.child(
                text("consume." + i, IKey.dynamic(() -> session.consume(row))).pos(x[3], 0)
                    .size(w[3] - 2, ROW_HEIGHT)
                    .addTooltipLine(IKey.dynamic(() -> session.exactUse(row))));
            line.child(
                text("effect." + i, IKey.dynamic(() -> session.effect(row))).pos(x[4], 0)
                    .size(w[4] - 2, ROW_HEIGHT)
                    .addTooltipLine(literalKey("effect_hint")));
            rows.child(line);
        }
        return fields;
    }

    private static int metricColor(int index) {
        if (index == 0) return 0xFFF2A93B; // Heat amber
        if (index == 1) return 0xFFE86A42; // Overlimit orange-red
        if (index == 2) return 0xFF4CD696; // Instability emerald-cyan
        return 0xFFC582FF; // Dimension Tear violet
    }

    private static int deltaColor(int index, double delta, UiSkin.Context skin) {
        V7ModuleSkinAssets.Tokens tk = V7ModuleSkinAssets.tokens(skin);
        if (Math.abs(delta) < 0.0005) return tk.textMuted;
        if (index == 0) return delta > 0 ? tk.accentBright : tk.statusWarn;
        return delta > 0 ? tk.statusError : tk.statusOnline;
    }

    private static int fluidColor(int kind) {
        if (kind >= 6) kind -= 6;
        if (kind == 0) return 0xFFD9E6F2; // Steam / Dense Steam
        if (kind == 1) return 0xFFF5A623; // Superheated Steam
        if (kind == 2) return 0xFFFF6E3A; // Supercritical Steam
        if (kind == 3) return 0xFFFF5A2A; // Blazing Pyrotheum
        if (kind == 4) return 0xFF5CD6FF; // Gelid Cryotheum
        return 0xFFC77DFF; // UU-Matter
    }

    private static String formatPercentShort(double value) {
        return String.format(Locale.ROOT, "%.2f%%", value);
    }

    private static void refreshFields(MiaoTextField[] fields, Session session) {
        for (int i = 0; i < fields.length; i++) {
            fields[i].setTextSilent(session.draft(i));
        }
    }

    static String tr(String suffix) {
        return StatCollector.translateToLocal("gtsr.entanglement_terminal." + suffix);
    }

    /** Literal IKey that bypasses String.format so raw '%' characters NEVER emit Format error. */
    static IKey literalKey(String suffix) {
        return IKey.str(tr(suffix));
    }

    private static MiaoButton button(UiSkin.Context skin, String id, Supplier<String> label, Runnable action) {
        return new MiaoButton(skin).name("ent7." + id)
            .label(label)
            .action(action);
    }

    private static TextWidget<?> text(String id, IKey value) {
        return value.asWidget()
            .name("ent7." + id)
            .textAlign(Alignment.CenterLeft);
    }
}
