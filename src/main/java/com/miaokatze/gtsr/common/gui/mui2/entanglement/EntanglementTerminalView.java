// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui.mui2.entanglement;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidStack;

import org.lwjgl.input.Keyboard;

import com.miaokatze.gtsr.common.gui.mui2.ResponsiveTerminalPanel;
import com.miaokatze.gtsr.common.terminal.entanglement.EntanglementInputs;
import com.miaokatze.gtsr.common.terminal.entanglement.EntanglementMath;
import com.miaokatze.gtsr.common.terminal.entanglement.EntanglementSnapshot;
import com.miaokatze.gtsr.common.util.GtsrNumFormat;
import com.miaokatze.miaoui.skin.BuiltinSkins;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoCharts.MiaoFunctionChart;
import com.miaokatze.miaoui.widget.MiaoDisplay.StatusTone;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class EntanglementTerminalView extends ResponsiveTerminalPanel implements EntanglementLayout.Session {

    private final EntanglementTerminalSession session;
    private boolean details;
    private boolean criticalLayout;
    private EntanglementSnapshot savedSnapshot;
    private EntanglementMath.Forecast savedForecast;
    private int curveAccent;

    EntanglementTerminalView(EntanglementTerminalSession session) {
        super(EntanglementTerminalFactory.PANEL_NAME, 620, 340, BuiltinSkins.INDUSTRIAL);
        this.session = session;
        onUpdateListener(panel -> { if (critical() != criticalLayout) redraw(); });
    }

    @Override
    protected void layout(UiSkin.Context skin, int width, int height) {
        criticalLayout = critical();
        curveAccent = skin.skin()
            .palette()
            .statusWarn();
        EntanglementLayout.attach(this, skin, this, width, height);
    }

    @Override
    public boolean onKeyPressed(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE && details) {
            details = false;
            redraw();
            return true;
        }
        return super.onKeyPressed(typedChar, keyCode);
    }

    private EntanglementMath.Forecast savedForecast() {
        EntanglementSnapshot snapshot = session.snapshot();
        if (snapshot != savedSnapshot) {
            savedSnapshot = snapshot;
            savedForecast = snapshot == null ? null : snapshot.forecast(Collections.emptyMap(), false);
        }
        return savedForecast;
    }

    @Override
    public boolean available() {
        return session.snapshot() != null;
    }

    @Override
    public boolean critical() {
        EntanglementSnapshot snapshot = session.snapshot();
        return snapshot != null && snapshot.critical;
    }

    @Override
    public String status() {
        EntanglementSnapshot snapshot = session.snapshot();
        if (snapshot == null) return tr("syncing");
        if (!snapshot.formed) return tr("unformed_short");
        if (!snapshot.allowed) return tr("stopped");
        return tr(running(snapshot) ? "running_short" : "idle_short");
    }

    @Override
    public StatusTone statusTone() {
        EntanglementSnapshot snapshot = session.snapshot();
        if (snapshot == null) return StatusTone.INFO;
        if (!snapshot.formed) return StatusTone.ERROR;
        return snapshot.allowed && running(snapshot) ? StatusTone.ONLINE : StatusTone.WARN;
    }

    private static boolean running(EntanglementSnapshot snapshot) {
        return snapshot.cycling || EntanglementMath.grade(snapshot.amounts) >= 0;
    }

    @Override
    public String formula() {
        return telemetryPrimaryTag() + " · " + telemetryConsequence();
    }

    @Override
    public String equation() {
        return EnumChatFormatting.getTextWithoutFormattingCodes(EntanglementTerminalPanel.heatEquation(session));
    }

    @Override
    public String saturation() {
        return EntanglementTerminalPanel.saturationEquation(session);
    }

    @Override
    public String predictionWarning() {
        return anyInvalid() ? tr("preview_saved") : EntanglementTerminalPanel.warning(session);
    }

    @Override
    public boolean anyInvalid() {
        return "invalid".equals(session.receipt());
    }

    @Override
    public boolean rowInvalid(int row) {
        return session.row(row) != null && EntanglementTerminalSession.parse(session.draft(row)) == null;
    }

    @Override
    public boolean isFallbackTakeover() {
        if (anyInvalid()) return false;
        EntanglementMath.Forecast saved = savedForecast();
        EntanglementMath.Forecast preview = session.forecast();
        return saved != null && preview != null
            && saved.grade >= 0
            && preview.grade >= 0
            && saved.grade != preview.grade;
    }

    @Override
    public boolean isDangerWarning() {
        EntanglementMath.Forecast forecast = session.forecast();
        return forecast != null && (forecast.overlimitExplosion || forecast.collapse
            || forecast.tearExplosion
            || forecast.chill
            || forecast.solidify);
    }

    @Override
    public boolean isDirty() {
        return session.dirty();
    }

    @Override
    public String telemetryPrimaryTag() {
        if (anyInvalid()) {
            for (int row = 0; row < ruleCount(); row++) {
                if (!rowInvalid(row)) continue;
                long limit = session.row(row).limit;
                return format("invalid_row", row + 1, limit < 0 ? tr("missing_saved") : GtsrNumFormat.grouped(limit));
            }
        }
        EntanglementMath.Forecast preview = session.forecast();
        if (preview == null) return tr("syncing");
        if (preview.grade < 0) return tr("awaiting_steam");
        return format(
            isFallbackTakeover() ? "takeover" : "active_steam",
            fluidForKind(preview.grade),
            GtsrNumFormat.grouped(session.requested()[preview.grade]) + " mB/s");
    }

    @Override
    public String telemetryConsequence() {
        EntanglementMath.Forecast preview = session.forecast();
        if (preview == null) return "";
        String heat = tr("heat") + " " + percent(metric(0)) + " → " + percent(preview.heat);
        String result = heat + " (" + perSecond(preview.heatGain) + ")";
        if (anyInvalid()) return tr("draft_kept") + " · " + result;
        EntanglementMath.Forecast saved = savedForecast();
        double change = saved == null ? 0 : preview.heat - saved.heat;
        return Math.abs(change) < .0005 ? result
            : result + " · " + format("change_vs_saved", String.format(Locale.ROOT, "%+.3f%%", change));
    }

    @Override
    public List<MiaoFunctionChart.Series> curve() {
        EntanglementSnapshot snapshot = session.snapshot();
        EntanglementMath.Forecast forecast = session.forecast();
        if (snapshot == null || forecast == null || forecast.grade < 0) return Collections.emptyList();
        int grade = forecast.grade;
        long[] amounts = session.requested();
        return Collections
            .singletonList(new MiaoFunctionChart.Series(fluidForKind(grade), "%/s", curveAccent, curveAccent, flow -> {
                amounts[grade] = Math.round(flow);
                return EntanglementMath.predict(
                    snapshot.critical,
                    snapshot.formed,
                    snapshot.allowed,
                    snapshot.cycling,
                    snapshot.outputSpace,
                    snapshot.heat,
                    snapshot.overlimit,
                    snapshot.instability,
                    snapshot.tear,
                    amounts).heatGain;
            }));
    }

    @Override
    public String curveProbe(List<MiaoFunctionChart.Series> curve, double flow) {
        if (curve.isEmpty()) return "";
        MiaoFunctionChart.Series series = curve.get(0);
        return GtsrNumFormat.grouped(Math.round(flow)) + " mB/s · "
            + series.label()
            + " · "
            + perSecond(
                series.fn()
                    .applyAsDouble(flow));
    }

    @Override
    public double selectedFlow() {
        EntanglementMath.Forecast forecast = session.forecast();
        return forecast == null || forecast.grade < 0 ? 0 : session.requested()[forecast.grade];
    }

    @Override
    public double maxFlow() {
        EntanglementMath.Forecast forecast = session.forecast();
        return forecast == null || forecast.grade < 0 ? 0 : session.snapshot().storedAmounts[forecast.grade];
    }

    @Override
    public double maxGain() {
        List<MiaoFunctionChart.Series> series = curve();
        if (series.isEmpty()) return 1;
        var fn = series.get(0)
            .fn();
        return Math.max(.01, Math.max(fn.applyAsDouble(maxFlow()), fn.applyAsDouble(0)) * 1.1);
    }

    @Override
    public boolean details() {
        return details;
    }

    @Override
    public void details(boolean show) {
        details = show;
    }

    @Override
    public int textHeight(String text, int width) {
        var font = Minecraft.getMinecraft().fontRenderer;
        return font.listFormattedStringToWidth(text, width)
            .size() * (font.FONT_HEIGHT + 1);
    }

    @Override
    public double metric(int index) {
        EntanglementSnapshot snapshot = session.snapshot();
        return snapshot == null ? 0 : EntanglementTerminalPanel.value(snapshot, index);
    }

    @Override
    public double metricRatio(int index) {
        return EntanglementTerminalPanel.progress(session, index);
    }

    @Override
    public double nextMetric(int index) {
        EntanglementMath.Forecast forecast = session.forecast();
        if (forecast == null) return 0;
        return switch (index) {
            case 0 -> forecast.heat;
            case 1 -> forecast.overlimit;
            case 2 -> forecast.instability;
            default -> forecast.tear;
        };
    }

    @Override
    public double nextMetricRatio(int index) {
        return nextMetric(index) / (index == 1 ? critical() ? 1000 : 500 : 100);
    }

    @Override
    public String metricDelta(int index) {
        return EntanglementTerminalPanel.metricDelta(session, index);
    }

    @Override
    public String metricForecast(int index) {
        return EntanglementTerminalPanel.metricName(session, index) + " "
            + EntanglementTerminalPanel.metricValue(session, index)
            + " · "
            + metricNext(index)
            + " · "
            + metricDelta(index);
    }

    @Override
    public String metricNext(int index) {
        return EntanglementTerminalPanel.metricNext(session, index);
    }

    @Override
    public int rowCapacity() {
        return EntanglementSnapshot.PAGE_SIZE;
    }

    @Override
    public int ruleCount() {
        EntanglementSnapshot snapshot = session.snapshot();
        return snapshot == null ? 0 : snapshot.rows.size();
    }

    @Override
    public int fluidKind(int row) {
        EntanglementSnapshot.Row input = session.row(row);
        return input == null ? 0 : input.kind;
    }

    @Override
    public FluidStack fluidStack(int row) {
        EntanglementSnapshot.Row input = session.row(row);
        return input == null ? null : EntanglementInputs.fluid(critical(), input.kind);
    }

    private String fluidForKind(int kind) {
        return tr((kind < 3 && critical() ? "dense_" : "fluid_") + kind);
    }

    @Override
    public String fluid(int row) {
        return EntanglementTerminalPanel.fluidName(session, row);
    }

    @Override
    public String hatch(int row) {
        return EntanglementTerminalPanel.position(session, row);
    }

    @Override
    public String stored(int row) {
        EntanglementSnapshot.Row input = session.row(row);
        return input == null ? "" : GtsrNumFormat.compact3(input.stored);
    }

    @Override
    public String exactStored(int row) {
        EntanglementSnapshot.Row input = session.row(row);
        return input == null ? "" : GtsrNumFormat.grouped(input.stored) + " mB";
    }

    @Override
    public String draft(int row) {
        return session.draft(row);
    }

    @Override
    public String consume(int row) {
        return GtsrNumFormat.compact3(session.planned(row));
    }

    @Override
    public String exactUse(int row) {
        return GtsrNumFormat.grouped(session.planned(row)) + " mB/s";
    }

    @Override
    public String effect(int row) {
        return EnumChatFormatting.getTextWithoutFormattingCodes(EntanglementTerminalPanel.effect(session, row));
    }

    @Override
    public String receipt() {
        if (!available()) return tr("syncing");
        return tr(switch (receiptCode()) {
            case "invalid" -> "invalid_limit_short";
            case "ready" -> "ready_short";
            case "draft" -> "draft_short";
            case "default_draft" -> "default_draft_short";
            case "rejected" -> "rejected_short";
            case "conflict" -> "conflict_short";
            default -> "receipt_" + receiptCode();
        });
    }

    @Override
    public String receiptCode() {
        return session.receipt();
    }

    @Override
    public String pageLabel() {
        EntanglementSnapshot snapshot = session.snapshot();
        return snapshot == null ? "—" : (snapshot.page + 1) + " / " + snapshot.pages();
    }

    @Override
    public boolean pageAvailable(int delta) {
        EntanglementSnapshot snapshot = session.snapshot();
        return snapshot != null && snapshot.page + delta >= 0 && snapshot.page + delta < snapshot.pages();
    }

    @Override
    public void page(int delta) {
        session.page(delta);
    }

    @Override
    public void edit(int row, String value) {
        session.edit(row, value);
    }

    @Override
    public void discard() {
        session.discard();
    }

    @Override
    public void defaults() {
        session.defaults();
    }

    @Override
    public boolean canSubmit() {
        return session.canApply();
    }

    @Override
    public void submit() {
        session.apply();
    }

    private static String percent(double value) {
        return String.format(Locale.ROOT, "%.3f%%", value);
    }

    private static String perSecond(double value) {
        return String.format(Locale.ROOT, "%+.3f%%/s", value);
    }

    private static String tr(String suffix) {
        return EntanglementLayout.tr(suffix);
    }

    private static String format(String suffix, Object... arguments) {
        return StatCollector.translateToLocalFormatted("gtsr.entanglement_terminal." + suffix, arguments);
    }
}
