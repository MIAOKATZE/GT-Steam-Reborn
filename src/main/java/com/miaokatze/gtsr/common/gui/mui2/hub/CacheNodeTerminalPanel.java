// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui.mui2.hub;

import java.nio.ByteBuffer;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.sizer.Unit;
import com.cleanroommc.modularui.widgets.Dialog;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.miaokatze.gtsr.common.gui.mui2.ResponsiveTerminalPanel;
import com.miaokatze.gtsr.common.terminal.CacheHubTerminalData;
import com.miaokatze.gtsr.common.terminal.CacheHubTerminalData.CacheNodeInfo;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.skin.BuiltinSkins;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoCard;

import codegt.mui2.v7.modules.AnnunciatorLampBank;
import codegt.mui2.v7.modules.AnnunciatorLampBank.LampState;
import codegt.mui2.v7.modules.CompactStudioFrame;
import codegt.mui2.v7.modules.ConsequenceTelemetryBar;
import codegt.mui2.v7.modules.ConsequenceTelemetryBar.Tone;
import codegt.mui2.v7.modules.DomainIconButton;
import codegt.mui2.v7.modules.EmptyTelemetryState;
import codegt.mui2.v7.modules.HeroReadoutCard;
import codegt.mui2.v7.modules.InspectorPropertyGrid;
import codegt.mui2.v7.modules.LongFluidReadout;
import codegt.mui2.v7.modules.StatusFooterDock;
import codegt.mui2.v7.modules.StatusFooterDock.DockTone;
import codegt.mui2.v7.modules.V7ModuleSkinAssets;
import codegt.mui2.v7.modules.V8ControlSurfaces;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;

/** Mechanical Terminal for cache nodes and singularity compartments. */
@SideOnly(Side.CLIENT)
public final class CacheNodeTerminalPanel {

    private static final int MARGIN = 8;
    private static final int RATE_ACCENT = 0xFFFFBA55;
    private static final int STOCK_ACCENT = 0xFFB6D9EB;

    private final ModularPanel panel;
    private final UiSkin.Context skin;
    private final HubTerminalSession session;
    private final HubTerminalViewState view;
    private final IPanelHandler editor;
    private final IMetaTileEntity localMachine;
    private byte[] draftPayload;
    private Long draftNumber;
    private DockTone feedback = DockTone.READY;

    public static ModularPanel createEditorPanel(HubTerminalSession session, IMetaTileEntity localMachine) {
        return ModularPanel.defaultPanel("cache_node_editor", 436, 218)
            .onUpdateListener(panel -> install(panel, session, localMachine));
    }

    static void install(ModularPanel panel, HubTerminalSession session, IMetaTileEntity localMachine) {
        new CacheNodeTerminalPanel(panel, session, localMachine).build();
    }

    private CacheNodeTerminalPanel(ModularPanel panel, HubTerminalSession session, IMetaTileEntity localMachine) {
        this.panel = panel;
        this.session = session;
        this.view = session.view;
        this.localMachine = localMachine;
        skin = ResponsiveTerminalPanel.attachSkin(panel, BuiltinSkins.INDUSTRIAL);
        editor = IPanelHandler.simple(panel, (owner, player) -> editorPanel(), true);
    }

    private void build() {
        MiaoCard identity = new MiaoCard(skin).left(MARGIN)
            .right(MARGIN)
            .top(MARGIN)
            .height(29);
        identity.child(
            label("terminal", () -> copy("terminal"), false).left(7)
                .right(7)
                .top(2)
                .height(10));
        identity.child(
            label("machine", this::machineName, true).left(7)
                .right(7)
                .top(13)
                .height(13));
        panel.child(identity);

        panel.child(
            readout(false).left(MARGIN)
                .top(42)
                .widthRelOffset(.5f, -11)
                .height(65));
        panel.child(
            readout(true).right(MARGIN)
                .top(42)
                .widthRelOffset(.5f, -11)
                .height(65));
        panel.child(
            new InspectorPropertyGrid(skin, "cache8.details").title(() -> copy("tank_details"))
                .addRow(() -> copy("fluid"), this::fluid)
                .addRow(() -> copy("position"), this::position)
                .left(MARGIN)
                .top(112)
                .widthRelOffset(.60f, -12)
                .height(51)
                .addTooltipLine(IKey.dynamic(this::position))
                .tooltipAutoUpdate(true)
                .setEnabledIf(widget -> row() != null));
        panel.child(
            new AnnunciatorLampBank(skin, "cache8.direction").columns(1)
                .addLamp("flow", () -> copy(row() != null && row().out ? "receive" : "send"), () -> LampState.INFO)
                .addLamp(
                    "auto",
                    () -> copy(directionLocked() ? "direction_locked" : autoOutput() ? "auto_on" : "auto_off"),
                    () -> directionLocked() ? LampState.INFO : autoOutput() ? LampState.OK : LampState.OFF)
                .right(MARGIN)
                .top(112)
                .widthRelOffset(.40f, -10)
                .height(51)
                .setEnabledIf(widget -> row() != null));
        panel.child(
            new EmptyTelemetryState(skin, "cache8.unavailable").title(() -> copy("unavailable"))
                .subtitle(() -> copy("unavailable_help"))
                .left(MARGIN)
                .right(MARGIN)
                .top(42)
                .height(121)
                .setEnabledIf(widget -> row() == null));

        TextFieldWidget name = new HubTerminalPanel.CommandField(this::rename, () -> {});
        name.value(new StringValue.Dynamic(view::nameDraft, value -> {
            if (canWrite()) {
                view.nameDraft(value);
                feedback = DockTone.READY;
            }
        }))
            .setMaxLength(24)
            .hintText(copy("name"))
            .autoUpdateOnChange(true);
        panel.child(
            V8ControlSurfaces.skinInput(skin, name)
                .name("cache8.name")
                .left(MARGIN)
                .right(243)
                .top(168)
                .height(19)
                .setEnabledIf(widget -> row() != null));
        panel.child(
            button("rename", "rename", this::canWrite, this::rename).right(176)
                .top(168)
                .size(62, 19));
        panel.child(
            button("rate", "edit_rate", this::canWrite, () -> beginEdit(Setting.RATE)).right(101)
                .top(168)
                .size(70, 19));
        panel.child(
            button("capacity", "edit_cap", () -> canWrite() && adjustableCapacity(), () -> beginEdit(Setting.CAPACITY))
                .label(() -> copy(row() != null && !adjustableCapacity() ? "fixed_cap" : "edit_cap"))
                .right(MARGIN)
                .top(168)
                .size(88, 19));
        panel.child(
            new StatusFooterDock(skin, "cache8.receipt").tone(this::overviewTone)
                .message(() -> view.editing == null ? receipt() : copy("linked"))
                .left(MARGIN)
                .right(MARGIN)
                .top(193)
                .height(17));
        consume();
        panel.onUpdateListener(ignored -> consume());
    }

    private HeroReadoutCard readout(boolean rate) {
        Setting setting = rate ? Setting.RATE : Setting.CAPACITY;
        return new HeroReadoutCard(skin, rate ? "cache8.readout.rate" : "cache8.readout.stored")
            .title(() -> copy(rate ? "rate" : "stored"))
            .currentText(() -> LongFluidReadout.formatCompact(rate ? saved(setting) : stored()))
            .nextText(
                () -> copy(rate ? "maximum" : "limit") + " "
                    + amount(rate ? maximum(setting) : saved(setting), setting))
            .barColor(() -> rate ? RATE_ACCENT : STOCK_ACCENT)
            .ratio(() -> {
                long limit = rate ? maximum(setting) : saved(setting);
                return limit > 0 ? (double) (rate ? saved(setting) : stored()) / limit : 0;
            })
            .hoverSummary(
                () -> amount(rate ? saved(setting) : stored(), setting) + " / "
                    + amount(rate ? maximum(setting) : saved(setting), setting))
            .setEnabledIf(widget -> row() != null);
    }

    private ModularPanel editorPanel() {
        Dialog<?> dialog = new EditorDialog();
        dialog.setCloseOnOutOfBoundsClick(false)
            .disableThemeBackground(true)
            .background(CompactStudioFrame.floatingBackdrop(skin))
            .height(151)
            .align(Alignment.Center);
        dialog.width(
            () -> Math.max(
                1,
                Math.min(
                    338,
                    panel.getScreen()
                        .getScreenArea().width - 60)),
            Unit.Measure.PIXEL);
        dialog.themeOverride(
            skin.skin()
                .themeId());
        dialog.onCloseAction(() -> {
            view.cancelEdit();
            draftPayload = null;
            draftNumber = null;
        });
        dialog.child(
            label("editor-title", () -> copy(setting().label), true).left(10)
                .right(10)
                .top(3)
                .height(14));
        MiaoCard input = new MiaoCard(skin).left(10)
            .right(10)
            .top(23)
            .height(49);
        input.child(
            label("range", () -> range(setting()), false).left(5)
                .right(5)
                .top(3)
                .height(12));
        TextFieldWidget number = new TextFieldWidget().name("cache8.numeric")
            .value(new StringValue.Dynamic(() -> view.numericDraft, this::setDraft))
            .setMaxLength(19)
            .autoUpdateOnChange(true)
            .setFocusOnGuiOpen(true);
        input.child(
            V8ControlSurfaces.skinInput(skin, number)
                .left(5)
                .right(5)
                .top(18)
                .height(24)
                .setEnabledIf(widget -> canWrite()));
        input.child(
            label("pending-value", () -> view.numericDraft, false).left(9)
                .right(9)
                .top(18)
                .height(24)
                .setEnabledIf(widget -> !canWrite()));
        dialog.child(input);
        dialog.child(
            new ConsequenceTelemetryBar(skin, "cache8.consequence").primaryTag(this::effect)
                .consequence(this::nextValue)
                .tone(this::effectTone)
                .left(10)
                .right(10)
                .top(77)
                .height(24));
        dialog.child(
            button("cancel", "cancel", () -> !session.awaiting, this::cancel).left(10)
                .top(106)
                .widthRelOffset(.5f, -13)
                .height(19));
        dialog.child(
            button("confirm", "apply", () -> canWrite() && draftNumber != null, this::confirm).primaryKeycap()
                .right(10)
                .top(106)
                .widthRelOffset(.5f, -13)
                .height(19));
        dialog.child(
            new StatusFooterDock(skin, "cache8.editor-receipt").tone(this::receiptTone)
                .message(this::receipt)
                .left(10)
                .right(10)
                .top(130)
                .height(16));
        return dialog;
    }

    private void beginEdit(Setting setting) {
        if (!canWrite()) return;
        view.edit(setting.action);
        if (view.editing == null) return;
        feedback = DockTone.READY;
        validateDraft();
        editor.openPanel();
    }

    private void setDraft(String value) {
        if (!canWrite()) return;
        view.numericDraft = value;
        feedback = DockTone.READY;
        validateDraft();
    }

    private void validateDraft() {
        draftPayload = null;
        draftNumber = null;
        if (view.editing == null) return;
        try {
            draftPayload = view.numericPayload(view.numericDraft);
            draftNumber = ByteBuffer.wrap(draftPayload)
                .getLong(16);
        } catch (IllegalArgumentException invalid) {
            // The draft stays visible for correction.
        }
    }

    private void rename() {
        if (!canWrite()) return;
        String name = view.nameDraft();
        session.submit(CacheHubTerminalData.ACTION_RENAME, view.selectedPayload(null, name));
    }

    private void confirm() {
        if (!canWrite() || view.editing == null) return;
        validateDraft();
        if (draftPayload == null) return;
        session.submit(view.editingAction, draftPayload);
    }

    private void cancel() {
        if (!session.awaiting) editor.closePanel();
    }

    private void consume() {
        boolean wasAwaiting = session.awaiting;
        boolean wasEditing = view.editing != null;
        long revision = view.revision;
        session.consume(view);
        if (wasEditing && view.editing == null && editor.isPanelOpen()) editor.closePanel();
        if (revision != view.revision && view.editing != null) validateDraft();
        if (!wasAwaiting || session.awaiting) return;
        // The action result belongs to this sequence. A newer snapshot may already include another player's change.
        boolean applied = session.receiptKey.endsWith(".processed");
        feedback = applied ? DockTone.SUCCESS : DockTone.ERROR;
        if (!applied) return;
        if (view.editing == null) view.clearNameDraft();
        else editor.closePanel();
    }

    private boolean canWrite() {
        return row() != null && !session.awaiting;
    }

    private CacheNodeInfo row() {
        HubTerminalViewState.Row selected = view.selectedRow();
        return selected != null && selected.online() ? selected.cache : null;
    }

    private String machineName() {
        CacheNodeInfo current = row();
        if (localMachine != null) return StatCollector.translateToLocal(localMachine.getLocalNameKey());
        if (current != null) {
            var stack = HubClientText.icon(current.type);
            if (stack != null) return stack.getDisplayName();
        }
        return copy(current == null ? "unavailable" : "node");
    }

    private boolean adjustableCapacity() {
        HubTerminalViewState.Row selected = view.selectedRow();
        return selected != null && selected.capacity();
    }

    private boolean directionLocked() {
        CacheNodeInfo current = row();
        return current != null && current.modeLocked;
    }

    private String position() {
        HubTerminalViewState.Row selected = view.selectedRow();
        return selected == null ? ""
            : selected.key.dim + " · " + selected.key.x + "," + selected.key.y + "," + selected.key.z;
    }

    private String fluid() {
        CacheNodeInfo current = row();
        if (current == null) return "";
        return "steam".equals(current.fluid)
            ? StatCollector.translateToLocal("gtsr.tooltip.steam_cache_node.fluid_type.steam")
            : HubClientText.fluid(current.fluid);
    }

    private boolean autoOutput() {
        CacheNodeInfo current = row();
        return current != null && current.auto;
    }

    private long stored() {
        CacheNodeInfo current = row();
        return current == null ? 0 : current.stored;
    }

    private long saved(Setting setting) {
        CacheNodeInfo current = row();
        return current == null ? 0 : setting == Setting.RATE ? current.actualRate : current.cap;
    }

    private long maximum(Setting setting) {
        CacheNodeInfo current = row();
        return current == null ? 0 : setting == Setting.RATE ? current.maxRate : current.maxCap;
    }

    private Setting setting() {
        return view.editingAction == CacheHubTerminalData.ACTION_SET_CAPACITY ? Setting.CAPACITY : Setting.RATE;
    }

    private String range(Setting setting) {
        return copy("range") + "  " + setting.minimum + " – " + amount(maximum(setting), setting);
    }

    private String effect() {
        if (draftNumber == null) return copy("whole_number");
        Setting setting = setting();
        if (setting == Setting.RATE && draftNumber == 0) return copy("paused");
        if (setting == Setting.CAPACITY && draftNumber < stored()) return copy("intake_paused");
        return copy(draftNumber == saved(setting) ? "current" : "after_apply");
    }

    private Tone effectTone() {
        if (draftNumber == null) return Tone.INVALID;
        return draftNumber == saved(setting()) ? Tone.NORMAL : Tone.DRAFT_CHANGE;
    }

    private String nextValue() {
        Setting setting = setting();
        long savedValue = saved(setting);
        if (draftNumber == null) return copy("current") + "  " + amount(savedValue, setting);
        if (draftNumber == savedValue) return amount(savedValue, setting);
        return LongFluidReadout.formatGrouped(savedValue) + " → " + amount(draftNumber, setting);
    }

    private String receipt() {
        if (session.awaiting) return copy("pending");
        if (row() == null) return copy("unavailable_foot");
        if (feedback == DockTone.ERROR) return copy("rejected");
        if (view.editing != null) return copy(draftNumber == null ? "draft_kept" : "edit_ready");
        return copy(feedback == DockTone.SUCCESS ? "saved" : "linked");
    }

    private DockTone overviewTone() {
        return view.editing == null ? receiptTone() : DockTone.READY;
    }

    private DockTone receiptTone() {
        if (session.awaiting) return DockTone.PENDING;
        if (row() == null || feedback == DockTone.ERROR || view.editing != null && draftNumber == null)
            return DockTone.ERROR;
        return view.editing != null && draftNumber != saved(setting()) ? DockTone.DIRTY : feedback;
    }

    private DomainIconButton button(String id, String caption, BooleanSupplier enabled, Runnable action) {
        return DomainIconButton.create(skin, "cache8." + id, null, enabled, null, null, action)
            .label(() -> copy(caption))
            .pixelKeycap();
    }

    private TextWidget<?> label(String id, Supplier<String> caption, boolean featured) {
        return new FittedLabel(caption, featured).name("cache8." + id);
    }

    @SideOnly(Side.CLIENT)
    private final class EditorDialog extends Dialog<Object> {

        EditorDialog() {
            super("cache8.editor");
        }

        @Override
        public boolean onKeyPressed(char character, int keyCode) {
            if (keyCode == Keyboard.KEY_ESCAPE) {
                cancel();
                return true;
            }
            if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
                confirm();
                return true;
            }
            return super.onKeyPressed(character, keyCode);
        }
    }

    @SideOnly(Side.CLIENT)
    private final class FittedLabel extends TextWidget<FittedLabel> {

        private final boolean featured;

        FittedLabel(Supplier<String> caption, boolean featured) {
            super(IKey.dynamic(caption::get));
            this.featured = featured;
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            V7ModuleSkinAssets.Tokens tokens = V7ModuleSkinAssets.tokens(skin);
            int color = featured ? (tokens.light ? tokens.accent : tokens.accentBright) : tokens.textPrimary;
            UiBehaviors.drawFittedSingleLine(
                getKey().getFormatted(),
                0,
                0,
                getArea().width,
                getArea().height,
                color,
                !tokens.light,
                Alignment.CenterLeft);
        }
    }

    private static String amount(long value, Setting setting) {
        return LongFluidReadout.formatGrouped(value) + " " + setting.unit;
    }

    private static String copy(String key) {
        return StatCollector.translateToLocal("gtsr.mui2.cache_terminal." + key);
    }

    @SideOnly(Side.CLIENT)
    private enum Setting {

        RATE(CacheHubTerminalData.ACTION_SET_RATE, "edit_rate", "L/s", 0),
        CAPACITY(CacheHubTerminalData.ACTION_SET_CAPACITY, "edit_cap", "L", 1);

        final int action, minimum;
        final String label, unit;

        Setting(int action, String label, String unit, int minimum) {
            this.action = action;
            this.label = label;
            this.unit = unit;
            this.minimum = minimum;
        }
    }

}
