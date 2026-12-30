// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.drawable.text.TextRenderer;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetTheme;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widget.scroll.VerticalScrollData;
import com.cleanroommc.modularui.widget.sizer.Unit;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.miaokatze.gtsr.common.gui.mui2.TerminalUiStyle;
import com.miaokatze.gtsr.common.items.CenterModuleItems;
import com.miaokatze.gtsr.common.machine.orecenter.CenterAdmissionFault;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph.Node;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;
import com.miaokatze.gtsr.common.machine.orecenter.CenterPresets;
import com.miaokatze.gtsr.common.machine.orecenter.CenterPresets.Preset;
import com.miaokatze.gtsr.common.machine.orecenter.CenterProcess;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.util.GTUtility;

public final class CenterGraphGui {

    private static final String PANEL = "gtsr_ore_center_graph";
    private static final String PREFIX = "gtsr.ore_center.graph.";
    private static final int TAB_WIDTH = 64, TAB_HEIGHT = 15;
    private static final int TEXT_LIMIT = 8192;
    private static final int[] MATERIAL_ORDER = { 0, 1, 4, 5, 2, 3 };
    private static final CenterProcess[] PROCESSES = CenterProcess.values();
    private static final Pattern MINERAL = Pattern.compile(
        "(?:ore|variantOre|rawOre|crushedPurified|crushedCentrifuged|crushed|dustImpure|dustPure)([A-Z][A-Za-z0-9_]*)");

    private final MTEMineralIntegrationCenter machine;

    public CenterGraphGui(MTEMineralIntegrationCenter machine) {
        this.machine = machine;
    }

    public ModularPanel build(PosGuiData data, PanelSyncManager manager, UISettings settings) {
        ModularPanel panel = new ModularPanel(PANEL).sizeRel(1f)
            .background(TerminalUiStyle.CLUSTER_PANEL);
        CenterGraphSync sync = new CenterGraphSync(machine, manager, data.getPlayer());
        manager.syncValue("ore_center.graph", sync.allowC2S());
        Editor editor = new Editor(sync);
        // The dialog only edits the player's local selection. Applying it uses the main graph sync.
        editor.presets = IPanelHandler.simple(panel, (owner, player) -> {
            ModularPanel dialog = editor.presetPanel(editor.presets::closePanel);
            if (com.miaokatze.gtsr.main.GTSteamReborn.proxy != null) {
                com.miaokatze.gtsr.main.GTSteamReborn.proxy.skinCenterPresetDialog(dialog, 387, 224);
            } else {
                dialog.size(387, 224);
            }
            return dialog;
        }, true);
        CenterTerminalPages pages = new CenterTerminalPages(
            sync,
            id -> editor.graphId == id ? editor.selectedSample : null);
        FaultBanner faultBanner = new FaultBanner(sync, panel);
        int[] selectedPage = { 0 };
        ParentWidget<?> header = new ParentWidget<>().name("center_terminal_header")
            .background(TerminalUiStyle.CHIP_NORMAL)
            .left(4)
            .right(4)
            .top(3)
            .height(20);
        header.child(
            new BrandMark().pos(3, 3)
                .size(11, 14));
        header.child(
            new ParentWidget<>().background(compact(() -> "GTSR", () -> 0xFFE3BA74, Alignment.CenterLeft))
                .pos(14, 0)
                .size(70, 8));
        header.child(label(() -> tr("terminal.brand"), 14, 7, 73, 13).name("center_terminal_brand"));
        header.child(
            new StatusPillWidget(sync).name("center_idle_status_pill")
                .pos(136, 3)
                .size(92, 14));
        String[] ids = { "assembly", "routes", "stats", "calculation" };
        for (int i = 0; i < ids.length; i++) {
            int index = i;
            header.child(button("page_" + ids[i], () -> tr("page." + ids[index]), () -> {
                selectedPage[0] = index;
                pages.disarm();
                faultBanner.disarm();
                panel.scheduleResize();
            }).pos(89 + i * 48, 0)
                .size(47, 20)
                .background(
                    new DynamicDrawable(
                        () -> index == selectedPage[0] ? TerminalUiStyle.TAB_ACTIVE : TerminalUiStyle.TAB_INACTIVE))
                .overlay(
                    CriticalGuiStyle.fitted(
                        () -> tr("page." + ids[index]),
                        () -> index == selectedPage[0] ? 0xFFFFD197 : 0xFFC0C9C8,
                        Alignment.CENTER)));
        }
        header.child(button("header_presets", () -> tr("preset.open"), () -> {
            selectedPage[0] = 1;
            pages.disarm();
            faultBanner.disarm();
            panel.scheduleResize();
            editor.presets.openPanel();
        }).right(29)
            .top(3)
            .size(66, 13));
        for (int i = 0; i < MATERIAL_ORDER.length; i++) {
            int tier = MATERIAL_ORDER[i];
            header.child(
                new ParentWidget<>().name("tier_" + tier)
                    .right(98 + (MATERIAL_ORDER.length - 1 - i) * 24)
                    .top(3)
                    .size(22, 13)
                    .setEnabledIf(w -> header.getArea().width >= 535)
                    .background(
                        new DynamicDrawable(
                            () -> sync.terminal()
                                .hasKey("Tier")
                                && sync.terminal()
                                    .getInteger("Tier") == tier ? TerminalUiStyle.CHIP_ACTIVE
                                        : TerminalUiStyle.CHIP_NORMAL))
                    .child(
                        CriticalGuiStyle.fitted(() -> tr("terminal.tier." + tier), () -> 0xFFC0C9C8, Alignment.CENTER)
                            .asWidget()
                            .sizeRel(1f)));
        }
        header.child(
            new ParentWidget<>().name("current_tower_tier")
                .right(98)
                .top(3)
                .size(27, 13)
                .background(TerminalUiStyle.CHIP_ACTIVE)
                .setEnabledIf(
                    w -> header.getArea().width < 535 && sync.terminal()
                        .hasKey("Tier")
                        && sync.terminal()
                            .getInteger("Tier") >= 0)
                .child(
                    CriticalGuiStyle.fitted(
                        () -> tr(
                            "terminal.tier." + sync.terminal()
                                .getInteger("Tier")),
                        () -> 0xFFC0C9C8,
                        Alignment.CENTER)
                        .asWidget()
                        .sizeRel(1f)));
        header.child(
            button(
                "exit",
                () -> tr("exit"),
                () -> panel.getScreen()
                    .close()).right(1)
                        .top(3)
                        .size(26, 13));
        panel.child(header);
        panel.child(
            faultBanner.left(4)
                .right(4)
                .top(24)
                .height(20));
        List<ParentWidget<?>> bodies = Arrays
            .asList(pages.assembly(), editor.content(), pages.statistics(), pages.calculation());
        for (int i = 0; i < bodies.size(); i++) {
            int index = i;
            panel.child(
                bodies.get(i)
                    .left(4)
                    .right(4)
                    .top(
                        () -> sync.terminal()
                            .getBoolean("PaymentFault") ? 46 : 24,
                        Unit.Measure.PIXEL)
                    .bottom(15)
                    .setEnabledIf(w -> selectedPage[0] == index));
        }
        ParentWidget<?> footer = CenterTerminalPages.card("center_terminal_receipt")
            .left(4)
            .right(4)
            .bottom(5)
            .height(10);
        footer.child(
            CriticalGuiStyle.label(() -> tr("terminal.receipt"), () -> 0xFFCFAA75, Alignment.CenterLeft)
                .pos(2, 0)
                .size(36, 10));
        footer.child(
            CenterTerminalPages.label(() -> tr(sync.status()))
                .left(39)
                .right(3)
                .top(0)
                .height(10));
        panel.child(footer);
        if (manager.isClient() && com.miaokatze.gtsr.main.GTSteamReborn.proxy != null) {
            com.miaokatze.gtsr.main.GTSteamReborn.proxy.mountCenterTerminalUi(panel);
        }
        return panel;
    }

    private static final class BrandMark extends Widget<BrandMark> {

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            for (int row = 0; row < 11; row++) {
                int x = (10 - row) / 3;
                for (int stroke = 0; stroke < 3; stroke++)
                    GuiDraw.drawRect(x + stroke * 3, row, 2, 1, row % 2 == 0 ? 0xFFEBC17D : 0xFFC89958);
            }
        }
    }

    /** Color-coded header status pill backed by {@link CenterOperationText#statusPill(NBTTagCompound)}. */
    private static final class StatusPillWidget extends Widget<StatusPillWidget> {

        private final CenterGraphSync sync;
        private String labelText = "";
        private int textColor = CenterOperationText.StatusPill.AMBER_TEXT;
        private final IDrawable text = compact(() -> labelText, () -> textColor, Alignment.CENTER);

        StatusPillWidget(CenterGraphSync sync) {
            this.sync = sync;
            tooltipBuilder(t -> {
                CenterOperationText.StatusPill pill = CenterOperationText.statusPill(sync.terminal());
                t.add(pill.label);
                if (!pill.tooltip.isEmpty() && !pill.tooltip.equals(pill.label)) t.add(pill.tooltip);
            });
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            CenterOperationText.StatusPill pill = CenterOperationText.statusPill(sync.terminal());
            int w = getArea().width, h = getArea().height;
            GuiDraw.drawRect(0, 0, w, h, pill.borderColor);
            GuiDraw.drawRect(1, 1, Math.max(0, w - 2), Math.max(0, h - 2), pill.bgColor);
            labelText = pill.label;
            textColor = pill.textColor;
            text.draw(context, 2, 0, Math.max(1, w - 4), h, null);
            markTooltipDirty();
        }
    }

    /** Active quarantined fault banner with two-click confirmation for CLEAR_FAULT and WRITEOFF_FAULT. */
    private static final class FaultBanner extends ParentWidget<FaultBanner> {

        private final CenterGraphSync sync;
        private final ModularPanel panel;
        private boolean lastActive;
        private String armedFaultId = "";
        private int armedAction;

        FaultBanner(CenterGraphSync sync, ModularPanel panel) {
            this.sync = sync;
            this.panel = panel;
            name("center_fault_banner").setEnabledIf(w -> {
                NBTTagCompound state = sync.terminal();
                boolean active = state.getBoolean("PaymentFault");
                if (!active || !state.getString("FaultId")
                    .equals(armedFaultId)) {
                    disarm();
                }
                if (active != lastActive) {
                    lastActive = active;
                    panel.scheduleResize();
                }
                return active;
            })
                .background((IDrawable) (ctx, x, y, w, h, t) -> {
                    GuiDraw.drawRect(x, y, w, h, CenterOperationText.StatusPill.RED_BORDER);
                    GuiDraw.drawRect(
                        x + 1,
                        y + 1,
                        Math.max(0, w - 2),
                        Math.max(0, h - 2),
                        CenterOperationText.StatusPill.RED_BG);
                });
            child(CriticalGuiStyle.label(() -> {
                NBTTagCompound state = sync.terminal();
                String debt = state.getBoolean("FaultHasDebt") ? " " + tr("fault.debt_badge") : "";
                return tr("fault.banner", faultSummary(state), faultShortId(state)) + debt;
            }, () -> CenterOperationText.StatusPill.RED_TEXT, Alignment.CenterLeft)
                .left(4)
                .right(178)
                .top(0)
                .height(20)
                .tooltipBuilder(t -> populateFaultTooltip(t, sync.terminal())));
            child(
                button(
                    "fault_clear",
                    () -> armedAction == 1 ? tr("fault.clear.confirm") : tr("fault.clear"),
                    this::onClearClicked).right(92)
                        .top(3)
                        .size(84, 14)
                        .tooltipBuilder(t -> {
                            NBTTagCompound state = sync.terminal();
                            t.add(tr("fault.clear.tooltip"));
                            if (state.getBoolean("FaultHasDebt")) t.add(tr("fault.clear.debt_blocked"));
                            if (!state.getBoolean("CanResolveFault")) t.add(tr("fault.unauthorized_hint"));
                            populateFaultTooltip(t, state);
                        }));
            child(
                button(
                    "fault_writeoff",
                    () -> armedAction == 2 ? tr("fault.writeoff.confirm") : tr("fault.writeoff"),
                    this::onWriteOffClicked).right(4)
                        .top(3)
                        .size(86, 14)
                        .tooltipBuilder(t -> {
                            NBTTagCompound state = sync.terminal();
                            t.add(tr("fault.writeoff.tooltip"));
                            if (!state.getBoolean("CanResolveFault")) t.add(tr("fault.unauthorized_hint"));
                            populateFaultTooltip(t, state);
                        }));
        }

        void disarm() {
            armedAction = 0;
            armedFaultId = "";
        }

        private void onClearClicked() {
            NBTTagCompound state = sync.terminal();
            if (!state.getBoolean("PaymentFault")) return;
            if (!state.getBoolean("CanResolveFault")) {
                sync.setStatus("status.fault_unauthorized");
                disarm();
                return;
            }
            if (state.getBoolean("FaultHasDebt")) {
                sync.setStatus("status.fault_debt_writeoff");
                disarm();
                return;
            }
            String faultId = state.getString("FaultId");
            if (armedAction == 1 && faultId.equals(armedFaultId)) {
                disarm();
                sync.resolveFault(false, faultId);
            } else {
                armedAction = 1;
                armedFaultId = faultId;
            }
        }

        private void onWriteOffClicked() {
            NBTTagCompound state = sync.terminal();
            if (!state.getBoolean("PaymentFault")) return;
            if (!state.getBoolean("CanResolveFault")) {
                sync.setStatus("status.fault_unauthorized");
                disarm();
                return;
            }
            String faultId = state.getString("FaultId");
            if (armedAction == 2 && faultId.equals(armedFaultId)) {
                disarm();
                sync.resolveFault(true, faultId);
            } else {
                armedAction = 2;
                armedFaultId = faultId;
            }
        }

        @Override
        public void onUpdate() {
            super.onUpdate();
            NBTTagCompound state = sync.terminal();
            boolean active = state.getBoolean("PaymentFault");
            if (!active || !state.getString("FaultId")
                .equals(armedFaultId)) {
                disarm();
            }
            if (active != lastActive) {
                lastActive = active;
                panel.scheduleResize();
            }
        }
    }

    static String faultSummary(NBTTagCompound state) {
        if (state == null) return StatCollector.translateToLocal(CenterAdmissionFault.DEFAULT_SUMMARY_CODE);
        String code = state.hasKey("FaultSummaryCode") ? state.getString("FaultSummaryCode")
            : CenterAdmissionFault.DEFAULT_SUMMARY_CODE;
        if (code == null || code.isEmpty()) code = CenterAdmissionFault.DEFAULT_SUMMARY_CODE;
        return StatCollector.canTranslate(code) ? StatCollector.translateToLocal(code) : code;
    }

    static String faultShortId(NBTTagCompound state) {
        if (state == null || !state.hasKey("FaultId")) return "—";
        String id = state.getString("FaultId");
        return id.length() >= 8 ? id.substring(0, 8) : id.isEmpty() ? "—" : id;
    }

    static void populateFaultTooltip(com.cleanroommc.modularui.screen.RichTooltip tooltip, NBTTagCompound state) {
        if (state == null || !state.getBoolean("PaymentFault")) return;
        tooltip.add(faultSummary(state));
        String stage = state.hasKey("FaultStage") ? state.getString("FaultStage") : "LEGACY";
        tooltip.add(tr("fault.tooltip.stage", stage));
        String faultId = state.hasKey("FaultId") ? state.getString("FaultId") : "";
        if (!faultId.isEmpty()) tooltip.add(tr("fault.tooltip.id", faultId));
        tooltip.add(tr("fault.tooltip.batch", state.getLong("FaultBatchSequence"), state.getLong("FaultCreatedTick")));
        tooltip.add(tr(state.getBoolean("FaultHasDebt") ? "fault.tooltip.debt_present" : "fault.tooltip.debt_clean"));
        if (!state.getBoolean("CanResolveFault")) {
            tooltip.add(tr("fault.unauthorized_hint"));
        }
    }

    /** Auto-committing text field: commits on Enter or focus-loss without dropping edits while sync is busy. */
    private static final class AutoCommitField extends TextFieldWidget {

        private final Runnable commit;
        private final CenterGraphSync sync;
        private boolean wasFocused;
        private boolean pendingCommit;

        AutoCommitField(String key, int maxLength, CenterGraphSync sync, Runnable commit) {
            this.commit = commit;
            this.sync = sync;
            name("center_graph_" + key).background(CriticalGuiStyle.CARD)
                .setMaxLength(maxLength);
        }

        boolean hasPendingCommit() {
            return pendingCommit;
        }

        void clearPendingCommit() {
            pendingCommit = false;
        }

        @Override
        public void onUpdate() {
            super.onUpdate();
            if (sync.graphLocked()) {
                wasFocused = pendingCommit = false;
                if (isFocused()) getContext().removeFocus();
                return;
            }
            boolean focused = isFocused();
            if (focused) {
                pendingCommit = false;
            } else if (wasFocused) {
                pendingCommit = true;
            }
            wasFocused = focused;
            if (pendingCommit && !focused && !sync.isWaiting()) {
                pendingCommit = false;
                commit.run();
            }
        }

        @Override
        public Result onKeyPressed(char character, int keyCode) {
            if (sync.graphLocked()) return Result.SUCCESS;
            if (isFocused() && (keyCode == 28 || keyCode == 156)) {
                wasFocused = false;
                if (sync.isWaiting()) {
                    pendingCommit = true;
                } else {
                    pendingCommit = false;
                    commit.run();
                }
                getContext().removeFocus();
                return Result.SUCCESS;
            }
            return super.onKeyPressed(character, keyCode);
        }
    }

    private static final class Editor {

        private static final int SOURCE_TARGET_RULE = 0, SOURCE_TARGET_ITEM_AUX = 1, SOURCE_TARGET_FLUID_AUX = 2;

        private final CenterGraphSync sync;
        private CenterGraphSync.Snapshot snapshot = CenterGraphSync.Snapshot.EMPTY;
        private long graphId = -1;
        private int nodeIndex;
        private NBTTagCompound moduleSnapshot;
        private final int[] unlocked = new int[CenterModule.values().length];
        private CenterGraph graph;
        private CenterGraph renderedStepsGraph;
        private ItemStack selectedSample;
        private boolean showSources, showRules, previewFluids, sourceFluids, confirmDelete;
        private int sourceTarget = SOURCE_TARGET_RULE;
        private IPanelHandler presets;
        private String presetSummary;
        private Preset preset = CenterPresets.all()
            .get(0);

        private final AutoCommitField name;
        private final AutoCommitField priority;
        private final AutoCommitField rules;
        private final AutoCommitField itemAuxInput;
        private final AutoCommitField fluidAuxInput;
        private final TextFieldWidget sourceSearch = field("source_find", 64);
        private final TextFieldWidget processSearch = field("find_process", 32);
        private final Tabs tabs;
        private final ListWidget<IWidget, ?> stepList;

        private final class StepListWidget extends ListWidget<IWidget, StepListWidget> {

            @Override
            public void onUpdate() {
                super.onUpdate();
                Editor.this.update();
                Editor.this.syncStepRows();
            }
        }

        private Editor(CenterGraphSync sync) {
            this.sync = sync;
            this.name = new AutoCommitField("name", 32, sync, this::commitName);
            this.priority = new AutoCommitField("priority", 11, sync, this::commitPriority);
            this.rules = new AutoCommitField("rules", TEXT_LIMIT, sync, this::commitRules);
            this.itemAuxInput = new AutoCommitField("item_aux_input", TEXT_LIMIT, sync, () -> commitAux(0));
            this.fluidAuxInput = new AutoCommitField("fluid_aux_input", TEXT_LIMIT, sync, () -> commitAux(1));
            this.tabs = new Tabs(this);
            this.stepList = new StepListWidget();
            this.stepList.name("center_chain_steps");
            this.stepList.getScrollArea()
                .setScrollDataY(new VerticalScrollData(false, 4));
        }

        private ParentWidget<?> content() {
            ParentWidget<?> contents = new ParentWidget<>().name("center_routes");

            // Row 1: Paged chain tabs (>7 chains always reachable via < / > and mouse wheel) + quota + add
            ParentWidget<?> documents = CenterTerminalPages.card("center_graph_documents")
                .left(0)
                .right(0)
                .top(0)
                .height(17);
            documents.child(
                button("tabs_prev", () -> "<", () -> tabs.shift(-1)).pos(2, 1)
                    .size(13, TAB_HEIGHT));
            documents.child(
                tabs.name("center_graph_tabs")
                    .left(16)
                    .right(92)
                    .top(1)
                    .height(TAB_HEIGHT)
                    .tooltipBuilder(t -> t.add(IKey.lang(PREFIX + "tabs.help"))));
            documents.child(
                button("tabs_next", () -> ">", () -> tabs.shift(1)).right(78)
                    .top(1)
                    .size(13, TAB_HEIGHT));
            documents.child(
                CenterTerminalPages.label(
                    () -> tr(
                        "terminal.quota",
                        snapshot.graphs()
                            .size(),
                        snapshot.capacity()))
                    .right(42)
                    .top(1)
                    .size(35, 14));
            documents.child(
                button("add", () -> "+ " + tr("graph"), () -> edit(CenterGraphSync.Action.ADD, 0, 0, "")).right(2)
                    .top(1)
                    .size(39, 14));
            contents.child(documents);

            // Row 2: Compact single-row chain toolbar (auto-commit inputs, zero manual Save buttons)
            ParentWidget<?> toolbar = CenterTerminalPages.card("center_graph_actions")
                .left(0)
                .right(0)
                .top(18)
                .height(16);
            toolbar.child(
                button("enabled", this::enabledText, () -> edit(CenterGraphSync.Action.TOGGLE, 0, 0, "")).pos(2, 1)
                    .size(44, 14));
            toolbar.child(
                name.pos(48, 2)
                    .size(84, 12)
                    .tooltipBuilder(t -> t.add(tr("rename"))));
            toolbar.child(label(() -> tr("priority"), 135, 1, 28, 14));
            toolbar.child(
                priority.pos(164, 2)
                    .size(32, 12)
                    .tooltipBuilder(t -> t.add(tr("priority.help"))));
            toolbar.child(
                button(
                    "rules_toggle",
                    () -> tr(
                        "terminal.entry",
                        graph == null ? 0
                            : graph.rules()
                                .size()),
                    () -> {
                        showRules = !showRules;
                        showSources = false;
                    }).pos(199, 1)
                        .size(56, 14)
                        .background(
                            new DynamicDrawable(
                                () -> showRules ? TerminalUiStyle.CHIP_ACTIVE : TerminalUiStyle.BUTTON)));
            toolbar.child(button("source", () -> tr(showSources ? "source.return" : "source"), () -> {
                showSources = !showSources;
                if (showSources) {
                    showRules = false;
                    sourceTarget = SOURCE_TARGET_RULE;
                }
            }).pos(257, 1)
                .size(52, 14)
                .background(
                    new DynamicDrawable(() -> showSources ? TerminalUiStyle.CHIP_ACTIVE : TerminalUiStyle.BUTTON)));
            toolbar.child(
                button("generator_presets", () -> tr("preset.open"), () -> presets.openPanel()).pos(311, 1)
                    .size(48, 14));
            toolbar.child(
                button("undo", () -> tr("terminal.undo"), () -> edit(CenterGraphSync.Action.UNDO, 0, 0, "")).right(84)
                    .top(1)
                    .size(26, 14));
            toolbar.child(
                button("redo", () -> tr("terminal.redo"), () -> edit(CenterGraphSync.Action.REDO, 0, 0, "")).right(56)
                    .top(1)
                    .size(26, 14));
            toolbar.child(button("delete", () -> tr(confirmDelete ? "delete.confirm" : "delete"), () -> {
                if (graph == null) return;
                if (confirmDelete) edit(CenterGraphSync.Action.DELETE, 0, 0, "");
                confirmDelete = !confirmDelete;
            }).right(2)
                .top(1)
                .size(52, 14));
            contents.child(toolbar);

            // Kahn DAG cycle rejection banner (visible only when a cycle edit is rejected)
            ParentWidget<?> cycleBanner = new ParentWidget<>().name("center_graph_cycle_banner")
                .left(0)
                .right(0)
                .top(35)
                .height(14)
                .setEnabledIf(
                    w -> !sync.cycleError()
                        .isEmpty())
                .background((IDrawable) (ctx, x, y, w, h, t) -> {
                    GuiDraw.drawRect(x, y, w, h, CenterOperationText.StatusPill.RED_BORDER);
                    GuiDraw.drawRect(
                        x + 1,
                        y + 1,
                        Math.max(0, w - 2),
                        Math.max(0, h - 2),
                        CenterOperationText.StatusPill.RED_BG);
                });
            cycleBanner.child(
                CriticalGuiStyle
                    .label(
                        () -> tr("editor.cycle") + " " + sync.cycleError(),
                        () -> CenterOperationText.StatusPill.RED_TEXT,
                        Alignment.CenterLeft)
                    .left(4)
                    .right(18)
                    .top(0)
                    .height(14));
            cycleBanner.child(
                button("dismiss_cycle", () -> "×", sync::clearCycleError).right(2)
                    .top(1)
                    .size(14, 12));
            contents.child(cycleBanner);

            // Left column: Process Palette (all 23 processes, search, fixed tooltip #1, scrollbar)
            ParentWidget<?> tools = CenterTerminalPages.card("center_process_toolbox")
                .left(0)
                .top(36)
                .bottom(0)
                .width(106);
            tools.child(label(() -> tr("terminal.processes"), 3, 2, 46, 12));
            tools.child(
                CriticalGuiStyle
                    .label(
                        () -> tr("terminal.process_count", processCount(), PROCESSES.length),
                        () -> 0xFF9BC6AB,
                        Alignment.CenterRight)
                    .right(3)
                    .top(2)
                    .size(52, 12));
            tools.child(
                processSearch.left(3)
                    .right(3)
                    .top(15)
                    .height(13)
                    .tooltipBuilder(t -> t.add(tr("terminal.find_process"))));
            tools.child(
                new ProcessList(this).left(3)
                    .right(3)
                    .top(30)
                    .bottom(3));
            contents.child(tools);

            // Center column: Native MUI2 ListWidget linear chain step editor (515x320 layout)
            ParentWidget<?> chainCard = CenterTerminalPages.card("center_chain_panel")
                .left(108)
                .right(158)
                .top(36)
                .bottom(0);
            chainCard.child(
                CriticalGuiStyle
                    .label(
                        () -> graph == null ? tr("empty")
                            : (graph.name.isEmpty() ? tr("graph") + " " + graph.id : graph.name) + " · "
                                + tr("step.count", graph.nodes.size()),
                        () -> CriticalGuiStyle.TEXT_TITLE,
                        Alignment.CenterLeft)
                    .left(4)
                    .right(64)
                    .top(2)
                    .height(12));
            chainCard.child(
                CriticalGuiStyle
                    .label(
                        () -> graph != null && graph.runnable() ? tr("terminal.connected") : tr("assembly.idle"),
                        () -> graph != null && graph.runnable() ? 0xFF9BC6AB : 0xFFE0A94B,
                        Alignment.CenterRight)
                    .right(4)
                    .top(2)
                    .size(58, 12));
            chainCard.child(
                stepList.left(3)
                    .right(3)
                    .top(16)
                    .bottom(3));
            contents.child(chainCard);

            // Right column mode 1: Step Inspector (Handoff + Item Aux Whitelist + Fluid Aux Whitelist)
            ParentWidget<?> inspector = CenterTerminalPages.card("center_graph_properties")
                .right(0)
                .top(36)
                .bottom(0)
                .width(156)
                .setEnabledIf(w -> !showSources && !showRules);
            inspector.child(label(() -> tr("terminal.properties"), 4, 3, 148, 12).setEnabledIf(w -> node() == null));
            inspector.child(
                CriticalGuiStyle.label(() -> tr("editor.hint"), () -> CriticalGuiStyle.TEXT_MUTED, Alignment.CenterLeft)
                    .left(4)
                    .right(4)
                    .top(18)
                    .height(28)
                    .setEnabledIf(w -> node() == null));

            ParentWidget<?> nodeDetails = new ParentWidget<>().sizeRel(1f)
                .setEnabledIf(w -> node() != null);
            nodeDetails.child(label(this::nodeText, 4, 2, 148, 12));

            // Tail Handoff Target controls (visible when tail step is selected)
            ParentWidget<?> handoffBox = new ParentWidget<>().left(3)
                .right(3)
                .top(16)
                .height(30)
                .setEnabledIf(w -> isTailSelected());
            handoffBox.child(
                CriticalGuiStyle.label(this::tailTargetSummary, () -> 0xFF9BC6AB, Alignment.CenterLeft)
                    .left(1)
                    .right(1)
                    .top(0)
                    .height(12));
            handoffBox.child(
                button(
                    "handoff_bus",
                    () -> tr("editor.bus"),
                    () -> edit(CenterGraphSync.Action.HANDOFF, nodeIndex, -1, "")).pos(1, 14)
                        .size(34, 13)
                        .background(
                            new DynamicDrawable(
                                () -> node() != null && node().next == CenterGraph.BUS ? TerminalUiStyle.CHIP_ACTIVE
                                    : TerminalUiStyle.BUTTON)));
            handoffBox.child(
                button(
                    "handoff_auto",
                    () -> tr("editor.auto"),
                    () -> edit(CenterGraphSync.Action.HANDOFF, nodeIndex, 0, "")).pos(37, 14)
                        .size(38, 13)
                        .background(
                            new DynamicDrawable(
                                () -> node() != null && node().isRuleMatchHandoff() ? TerminalUiStyle.CHIP_ACTIVE
                                    : TerminalUiStyle.BUTTON)));
            handoffBox.child(
                button("handoff_chain", this::nextHandoffLabel, this::cycleHandoffTarget).left(77)
                    .right(1)
                    .top(14)
                    .height(13)
                    .background(
                        new DynamicDrawable(
                            () -> node() != null && node().isExplicitHandoff() ? TerminalUiStyle.CHIP_ACTIVE
                                : TerminalUiStyle.BUTTON)));
            nodeDetails.child(handoffBox);

            // Item Aux Whitelist editor
            nodeDetails.child(label(() -> tr("aux.item"), 4, 48, 102, 12));
            nodeDetails.child(button("pick_item_aux", () -> tr("aux.pick"), () -> {
                sourceTarget = SOURCE_TARGET_ITEM_AUX;
                sourceFluids = false;
                showSources = true;
                showRules = false;
            }).right(4)
                .top(47)
                .size(42, 12));
            nodeDetails.child(
                itemAuxInput.left(4)
                    .right(4)
                    .top(61)
                    .height(13)
                    .tooltipBuilder(t -> t.add(tr("aux.item_help"))));
            nodeDetails.child(
                new AuxList(this, false).left(4)
                    .right(4)
                    .top(76)
                    .height(58));

            // Fluid Aux Whitelist editor
            nodeDetails.child(label(() -> tr("aux.fluid"), 4, 138, 102, 12));
            nodeDetails.child(button("pick_fluid_aux", () -> tr("aux.pick"), () -> {
                sourceTarget = SOURCE_TARGET_FLUID_AUX;
                sourceFluids = true;
                showSources = true;
                showRules = false;
            }).right(4)
                .top(137)
                .size(42, 12));
            nodeDetails.child(
                fluidAuxInput.left(4)
                    .right(4)
                    .top(151)
                    .height(13)
                    .tooltipBuilder(t -> t.add(tr("aux.fluid_help"))));
            nodeDetails.child(
                new AuxList(this, true).left(4)
                    .right(4)
                    .top(166)
                    .bottom(4));
            inspector.child(nodeDetails);
            contents.child(inspector);

            // Right column mode 2: Entry Rules & Items | Fluids Preview (#199 #5)
            ParentWidget<?> entries = CenterTerminalPages.card("center_graph_entries")
                .right(0)
                .top(36)
                .bottom(0)
                .width(156)
                .setEnabledIf(w -> showRules && !showSources);
            entries.child(label(() -> tr("rules"), 4, 3, 76, 12));
            entries.child(
                button("preview_items", () -> tr("aux.items"), () -> previewFluids = false).right(44)
                    .top(2)
                    .size(36, 12)
                    .background(
                        new DynamicDrawable(
                            () -> !previewFluids ? TerminalUiStyle.CHIP_ACTIVE : TerminalUiStyle.BUTTON)));
            entries.child(
                button("preview_fluids", () -> tr("aux.fluids"), () -> previewFluids = true).right(4)
                    .top(2)
                    .size(38, 12)
                    .background(
                        new DynamicDrawable(
                            () -> previewFluids ? TerminalUiStyle.CHIP_ACTIVE : TerminalUiStyle.BUTTON)));
            entries.child(
                rules.left(4)
                    .right(4)
                    .top(17)
                    .height(14)
                    .tooltipBuilder(t -> t.add(IKey.lang(PREFIX + "rules.help"))));
            entries.child(
                new MatchingMinerals(this).name("center_graph_matching")
                    .left(4)
                    .right(4)
                    .top(34)
                    .bottom(4));
            contents.child(entries);

            // Right column mode 3: Sources Picker (sourceSearch above SourceItems — ZERO overlap!)
            ParentWidget<?> sourcePanel = CenterTerminalPages.card("center_graph_source")
                .right(0)
                .top(36)
                .bottom(0)
                .width(156)
                .setEnabledIf(w -> showSources);
            sourcePanel.child(label(this::sourceHeader, 4, 3, 72, 12));
            sourcePanel.child(
                button("src_items", () -> tr("aux.items"), () -> sourceFluids = false).right(44)
                    .top(2)
                    .size(36, 12)
                    .background(
                        new DynamicDrawable(
                            () -> !sourceFluids ? TerminalUiStyle.CHIP_ACTIVE : TerminalUiStyle.BUTTON)));
            sourcePanel.child(
                button("src_fluids", () -> tr("aux.fluids"), () -> sourceFluids = true).right(4)
                    .top(2)
                    .size(38, 12)
                    .background(
                        new DynamicDrawable(
                            () -> sourceFluids ? TerminalUiStyle.CHIP_ACTIVE : TerminalUiStyle.BUTTON)));
            sourcePanel.child(
                sourceSearch.left(4)
                    .right(4)
                    .top(17)
                    .height(13)
                    .tooltipBuilder(t -> t.add(tr("aux.search"))));
            sourcePanel.child(
                new SourceItems(this).left(4)
                    .right(4)
                    .top(32)
                    .bottom(14));
            sourcePanel.child(
                CriticalGuiStyle.label(this::sourceFooter, () -> 0xFFC0C9C8, Alignment.CenterLeft)
                    .left(4)
                    .right(4)
                    .bottom(2)
                    .height(11));
            contents.child(sourcePanel);

            return contents;
        }

        private void syncStepRows() {
            if (renderedStepsGraph == graph && !stepList.getChildren()
                .isEmpty()) return;
            renderedStepsGraph = graph;
            // Let MUI2 detach the old resize nodes. Selecting a different row only changes its skin.
            stepList.removeAll();
            if (graph == null || graph.nodes.isEmpty()) {
                stepList.child(
                    CriticalGuiStyle
                        .label(
                            () -> graph == null ? tr("empty") : tr("editor.first"),
                            () -> CriticalGuiStyle.TEXT_MUTED,
                            Alignment.CENTER)
                        .fullWidth()
                        .height(28));
                stepList.scheduleResize();
                return;
            }
            int count = graph.nodes.size();
            for (int i = 0; i < count; i++) {
                stepList.child(buildStepRow(i, graph.nodes.get(i), i == count - 1));
            }
            stepList.scheduleResize();
        }

        private ParentWidget<?> buildStepRow(int idx, Node step, boolean isTail) {
            ParentWidget<?> row = new ParentWidget<>().name("center_step_row_" + idx)
                .fullWidth()
                .height(24)
                .marginBottom(2)
                .background(
                    new DynamicDrawable(
                        () -> idx == nodeIndex ? TerminalUiStyle.CHIP_ACTIVE : TerminalUiStyle.CHIP_NORMAL));

            // Step info & selection area (Tooltip Site #4: fixed widget-local coordinate check)
            row.child(
                new StepLabel(this, idx, step, isTail).name("center_step_label_" + idx)
                    .left(2)
                    .right(step.process.supportsCircuit() ? 132 : 84)
                    .top(1)
                    .height(22));

            // Compact inline circuit selector (0..24) when process.supportsCircuit()
            if (step.process.supportsCircuit()) {
                row.child(button("ic_dec_" + idx, () -> "-", () -> {
                    int next = step.circuit <= 0 ? CenterGraph.MAX_CIRCUIT : step.circuit - 1;
                    edit(CenterGraphSync.Action.CIRCUIT, idx, next, "");
                }).right(118)
                    .top(4)
                    .size(12, 16));
                row.child(
                    CriticalGuiStyle.label(() -> "IC:" + step.circuit, () -> 0xFFE2CA9E, Alignment.CENTER)
                        .right(96)
                        .top(4)
                        .size(22, 16));
                row.child(button("ic_inc_" + idx, () -> "+", () -> {
                    int next = step.circuit >= CenterGraph.MAX_CIRCUIT ? 0 : step.circuit + 1;
                    edit(CenterGraphSync.Action.CIRCUIT, idx, next, "");
                }).right(84)
                    .top(4)
                    .size(12, 16));
            }

            // Output target pill (Next Step / Bus / Handoff)
            if (isTail) {
                row.child(button("step_target_" + idx, () -> tailPillLabel(step), () -> {
                    selectNode(idx);
                    cycleHandoffTarget();
                }).right(40)
                    .top(4)
                    .size(42, 16)
                    .background(step.isHandoff() ? TerminalUiStyle.CHIP_ACTIVE : TerminalUiStyle.BUTTON)
                    .tooltipBuilder(t -> t.add(tailTargetSummary(step))));
            } else {
                row.child(
                    CriticalGuiStyle.label(() -> "→ #" + (idx + 2), () -> 0xFF9BC6AB, Alignment.CENTER)
                        .right(40)
                        .top(4)
                        .size(42, 16));
            }

            // Up / Down / Remove controls
            row.child(button("step_up_" + idx, () -> "▲", () -> {
                if (idx > 0) {
                    nodeIndex = idx - 1;
                    edit(CenterGraphSync.Action.STEP_MOVE, idx, idx - 1, "");
                }
            }).right(26)
                .top(4)
                .size(12, 16));
            row.child(button("step_dn_" + idx, () -> "▼", () -> {
                if (graph != null && idx + 1 < graph.nodes.size()) {
                    nodeIndex = idx + 1;
                    edit(CenterGraphSync.Action.STEP_MOVE, idx, idx + 1, "");
                }
            }).right(13)
                .top(4)
                .size(12, 16));
            row.child(
                button("step_rm_" + idx, () -> "×", () -> edit(CenterGraphSync.Action.STEP_REMOVE, idx, 0, "")).right(1)
                    .top(4)
                    .size(11, 16));
            return row;
        }

        private ModularPanel presetPanel(Runnable close) {
            presetSummary = null;
            var panel = new ModularPanel("gtsr_center_presets").size(387, 224)
                .background(TerminalUiStyle.CLUSTER_PANEL);
            panel.child(label(() -> tr("preset.title"), 5, 3, 195, 16));
            panel.child(
                button("preset_close", () -> tr("exit"), close).right(4)
                    .top(3)
                    .size(37, 15));
            ListWidget<IWidget, ?> menu = new ListWidget<>();
            menu.name("center_preset_groups")
                .left(4)
                .top(23)
                .bottom(4)
                .width(136);
            menu.getScrollArea()
                .setScrollDataY(new VerticalScrollData(false, 4));
            String group = "";
            for (Preset item : CenterPresets.all()) {
                if (!item.group.equals(group)) {
                    group = item.group;
                    String label = "preset.group." + item.group;
                    menu.child(
                        CriticalGuiStyle.label(() -> tr(label), () -> 0xFFE3BA74, Alignment.CenterLeft)
                            .fullWidth()
                            .height(12));
                }
                menu.child(button("preset_" + item.id, () -> tr("preset." + item.id + ".title"), () -> {
                    preset = item;
                    presetSummary = null;
                    panel.scheduleResize();
                }).fullWidth()
                    .height(16)
                    .background(
                        new DynamicDrawable(
                            () -> preset == item ? TerminalUiStyle.CHIP_ACTIVE : TerminalUiStyle.CHIP_NORMAL)));
            }
            panel.child(menu);
            var detail = CenterTerminalPages.card("center_preset_details")
                .left(144)
                .right(4)
                .top(23)
                .bottom(4);
            detail.child(
                CenterTerminalPages.label(() -> tr("preset." + preset.id + ".title"))
                    .left(4)
                    .right(4)
                    .top(3)
                    .height(14));
            detail.child(
                IKey.dynamic(() -> tr("preset." + preset.id + ".desc"))
                    .color(0xFFC9D3D1)
                    .asWidget()
                    .left(4)
                    .right(4)
                    .top(19)
                    .height(34));
            detail.child(
                CriticalGuiStyle
                    .label(
                        () -> tr("preset.count", preset.chainCount(), preset.nodeCount()),
                        () -> 0xFF9BC6AB,
                        Alignment.CenterLeft)
                    .left(4)
                    .right(4)
                    .top(55)
                    .height(13));
            detail.child(
                IKey.dynamic(this::presetBundleSummary)
                    .color(0xFFD9E6E2)
                    .asWidget()
                    .left(4)
                    .right(4)
                    .top(70)
                    .bottom(22));
            detail.child(button("preset_apply", () -> tr("preset.apply"), () -> {
                if (!preset.importable() || !snapshot.writable() || sync.graphLocked()) return;
                if (snapshot.graphs()
                    .size() + preset.chainCount() > snapshot.capacity()) {
                    sync.setStatus("status.capacity");
                    return;
                }
                // Editable graph names follow the importing player. The server owns every recipe and link.
                StringBuilder request = new StringBuilder(preset.id);
                for (int c = 0; c < preset.chainCount(); c++) request.append('\n')
                    .append(tr("preset." + preset.id + ".chain." + c));
                edit(CenterGraphSync.Action.PRESET_BUNDLE, 0, 0, request.toString());
                close.run();
            }).left(4)
                .right(4)
                .bottom(3)
                .height(15));
            return panel.child(detail);
        }

        private String presetBundleSummary() {
            if (presetSummary != null) return presetSummary;
            Preset item = preset;
            List<CenterGraph> bundle = item.buildBundle(1L);
            StringBuilder sb = new StringBuilder();
            for (int c = 0; c < bundle.size(); c++) {
                CenterGraph g = bundle.get(c);
                if (c > 0) sb.append('\n');
                sb.append(tr("preset." + item.id + ".chain." + c))
                    .append(": ");
                for (int i = 0; i < g.nodes.size(); i++) {
                    if (i > 0) sb.append(" → ");
                    sb.append(processName(g.nodes.get(i).process));
                }
                if (g.hasHandoff()) sb.append(" → [")
                    .append(tr("preset.handoff"))
                    .append("]");
            }
            presetSummary = sb.toString();
            return presetSummary;
        }

        private void commitName() {
            if (graph == null) return;
            String trimmed = name.getText()
                .trim();
            String current = graph.name.isEmpty() ? tr("graph") + " " + graph.id : graph.name;
            if (!trimmed.equals(current) && !trimmed.equals(graph.name)) {
                edit(CenterGraphSync.Action.RENAME, 0, 0, trimmed);
            }
        }

        private void commitPriority() {
            if (graph == null) return;
            try {
                int parsed = Integer.parseInt(
                    priority.getText()
                        .trim());
                if (parsed != graph.priority) edit(CenterGraphSync.Action.PRIORITY, parsed, 0, "");
            } catch (NumberFormatException invalid) {
                sync.setStatus("priority.invalid");
            }
        }

        private void commitRules() {
            if (graph == null) return;
            String text = rules.getText()
                .trim();
            if (!text.equals(String.join(";", graph.rules()))) {
                edit(CenterGraphSync.Action.RULES, 0, 0, text);
            }
        }

        private void commitAux(int mode) {
            Node current = node();
            if (current == null) return;
            String text = (mode == 0 ? itemAuxInput : fluidAuxInput).getText()
                .trim();
            List<String> existing = mode == 0 ? current.itemAuxWhitelist() : current.fluidAuxWhitelist();
            if (!text.equals(String.join(";", existing))) {
                edit(CenterGraphSync.Action.AUXILIARY, nodeIndex, mode, text);
            }
        }

        private void removeAuxEntry(boolean fluid, String key) {
            Node current = node();
            if (current == null) return;
            List<String> next = new ArrayList<>(fluid ? current.fluidAuxWhitelist() : current.itemAuxWhitelist());
            if (next.remove(key)) {
                edit(CenterGraphSync.Action.AUXILIARY, nodeIndex, fluid ? 1 : 0, String.join(";", next));
            }
        }

        private void acceptSourceItem(ItemStack stack) {
            if (graph == null || stack == null) return;
            if (sourceTarget == SOURCE_TARGET_ITEM_AUX) {
                Node current = node();
                if (current == null) return;
                GameRegistry.UniqueIdentifier uid = GameRegistry.findUniqueIdentifierFor(stack.getItem());
                if (uid == null) return;
                String key = uid + "@" + stack.getItemDamage();
                Set<String> set = new LinkedHashSet<>(current.itemAuxWhitelist());
                if (set.add(key)) edit(CenterGraphSync.Action.AUXILIARY, nodeIndex, 0, String.join(";", set));
                return;
            }
            if (sourceTarget == SOURCE_TARGET_FLUID_AUX) {
                FluidStack fluid = GTUtility.getFluidForFilledItem(stack, true);
                if (fluid != null && fluid.getFluid() != null) acceptSourceFluid(fluid.getFluid());
                return;
            }
            // Add to chain entry rules: ore-dict pattern if mineral, else exact item:<mod>:<id>@<meta>
            String rule = null;
            for (String tag : CenterGraph.tags(stack)) {
                Matcher matcher = MINERAL.matcher(tag);
                if (matcher.matches()) {
                    rule = "^(?:ore|variantOre|rawOre|crushedPurified|crushedCentrifuged|crushed|dustImpure|dustPure)"
                        + matcher.group(1)
                        + "$";
                    break;
                }
            }
            if (rule == null) {
                GameRegistry.UniqueIdentifier uid = GameRegistry.findUniqueIdentifierFor(stack.getItem());
                if (uid != null) rule = "item:" + uid + "@" + stack.getItemDamage();
            }
            if (rule != null) {
                Set<String> entries = new LinkedHashSet<>(graph.rules());
                if (entries.add(rule)) edit(CenterGraphSync.Action.RULES, 0, 0, String.join(";", entries));
                selectedSample = stack.copy();
            }
        }

        private void acceptSourceFluid(Fluid fluid) {
            if (graph == null || fluid == null) return;
            String fname = fluid.getName();
            if (sourceTarget == SOURCE_TARGET_FLUID_AUX) {
                Node current = node();
                if (current == null) return;
                Set<String> set = new LinkedHashSet<>(current.fluidAuxWhitelist());
                if (set.add(fname)) edit(CenterGraphSync.Action.AUXILIARY, nodeIndex, 1, String.join(";", set));
                return;
            }
            Set<String> entries = new LinkedHashSet<>(graph.rules());
            if (entries.add("fluid:" + fname)) edit(CenterGraphSync.Action.RULES, 0, 0, String.join(";", entries));
        }

        private boolean isTailSelected() {
            return graph != null && !graph.nodes.isEmpty() && nodeIndex == graph.nodes.size() - 1;
        }

        private void cycleHandoffTarget() {
            Node tail = node();
            if (graph == null || tail == null || !isTailSelected()) return;
            List<CenterGraph> others = new ArrayList<>();
            for (CenterGraph candidate : snapshot.graphs()) {
                if (candidate.id != graph.id) others.add(candidate);
            }
            if (tail.next == CenterGraph.BUS) {
                edit(CenterGraphSync.Action.HANDOFF, nodeIndex, 0, "");
            } else if (tail.isRuleMatchHandoff()) {
                if (!others.isEmpty()) edit(CenterGraphSync.Action.HANDOFF, nodeIndex, (int) others.get(0).id, "");
                else edit(CenterGraphSync.Action.HANDOFF, nodeIndex, -1, "");
            } else {
                int pos = -1;
                for (int i = 0; i < others.size(); i++) {
                    if (others.get(i).id == tail.handoffGraphId) {
                        pos = i;
                        break;
                    }
                }
                if (pos >= 0 && pos + 1 < others.size()) {
                    edit(CenterGraphSync.Action.HANDOFF, nodeIndex, (int) others.get(pos + 1).id, "");
                } else {
                    edit(CenterGraphSync.Action.HANDOFF, nodeIndex, -1, "");
                }
            }
        }

        private String tailPillLabel(Node step) {
            if (step.next == CenterGraph.BUS) return "→ " + tr("editor.bus");
            if (step.isRuleMatchHandoff()) return "→ " + tr("editor.auto");
            return "→ #" + step.handoffGraphId;
        }

        private String tailTargetSummary() {
            Node current = node();
            return current == null ? "" : tailTargetSummary(current);
        }

        private String tailTargetSummary(Node step) {
            if (step.next == CenterGraph.BUS) return tr("editor.bus_target");
            if (step.isRuleMatchHandoff()) return tr("editor.auto_target");
            for (CenterGraph g : snapshot.graphs()) {
                if (g.id == step.handoffGraphId) {
                    return tr("editor.send", g.name.isEmpty() ? "#" + g.id : g.name);
                }
            }
            return tr("editor.send", tr("graph") + " #" + step.handoffGraphId);
        }

        private String nextHandoffLabel() {
            Node current = node();
            if (current != null && current.isExplicitHandoff()) {
                for (CenterGraph g : snapshot.graphs()) {
                    if (g.id == current.handoffGraphId) return g.name.isEmpty() ? "#" + g.id : g.name;
                }
                return "#" + current.handoffGraphId;
            }
            return tr("editor.chain");
        }

        private boolean processReady(CenterProcess process) {
            NBTTagCompound state = sync.terminal();
            if (moduleSnapshot != state) {
                moduleSnapshot = state;
                Arrays.fill(unlocked, 0);
                int[] grades = state.getIntArray("Grades"), modules = state.getIntArray("Modules");
                int sectors = state.getInteger("Sectors");
                for (int i = 0; i < Math.min(grades.length, modules.length); i++) {
                    if ((sectors & (1 << i / 6)) == 0 || grades[i] <= 0) continue;
                    unlocked[modules[i]] = Math.max(unlocked[modules[i]], grades[i]);
                }
            }
            return process.installed(unlocked);
        }

        private int processCount() {
            int count = 0;
            for (CenterProcess process : PROCESSES) if (processReady(process)) count++;
            return count;
        }

        private boolean locked;

        private void update() {
            if (locked != sync.graphLocked()) {
                locked = sync.graphLocked();
                refresh();
            }
            long imported = sync.takeImportedGraph();
            CenterGraphSync.Snapshot next = sync.snapshot();
            if (imported > 0) {
                snapshot = next;
                selectGraph(imported);
                tabs.ensureVisible(imported);
                return;
            }
            if (next == snapshot) return;
            boolean sameRevision = next.revision() == snapshot.revision();
            snapshot = next;
            if (sameRevision) return;
            refresh();
        }

        private void refresh() {
            long previousId = graphId;
            graph = null;
            for (CenterGraph candidate : snapshot.graphs()) {
                if (candidate.id == graphId) {
                    graph = candidate;
                    break;
                }
            }
            if (graph == null && !snapshot.graphs()
                .isEmpty())
                graph = snapshot.graphs()
                    .get(0);
            graphId = graph == null ? -1 : graph.id;
            boolean switchedGraph = locked || previousId != graphId;
            if (switchedGraph) {
                confirmDelete = false;
                name.clearPendingCommit();
                priority.clearPendingCommit();
                rules.clearPendingCommit();
                itemAuxInput.clearPendingCommit();
                fluidAuxInput.clearPendingCommit();
            }
            if (switchedGraph || (!name.isFocused() && !name.hasPendingCommit())) {
                setField(name, graph == null ? "" : graph.name.isEmpty() ? tr("graph") + " " + graph.id : graph.name);
            }
            if (switchedGraph || (!priority.isFocused() && !priority.hasPendingCommit())) {
                setField(priority, graph == null ? "" : Integer.toString(graph.priority));
            }
            if (switchedGraph || (!rules.isFocused() && !rules.hasPendingCommit())) {
                setField(rules, graph == null ? "" : String.join(";", graph.rules()));
            }
            nodeIndex = graph == null || graph.nodes.isEmpty() ? 0 : Math.min(nodeIndex, graph.nodes.size() - 1);
            readSelectedStep(switchedGraph);
        }

        private void selectGraph(long id) {
            if (id == graphId) return;
            graphId = id;
            nodeIndex = 0;
            confirmDelete = false;
            refresh();
        }

        private void selectNode(int index) {
            nodeIndex = index;
            itemAuxInput.clearPendingCommit();
            fluidAuxInput.clearPendingCommit();
            readSelectedStep(true);
        }

        private Node node() {
            return graph == null || graph.nodes.isEmpty() || nodeIndex < 0 || nodeIndex >= graph.nodes.size() ? null
                : graph.nodes.get(nodeIndex);
        }

        private void readSelectedStep(boolean force) {
            Node current = node();
            if (force || (!itemAuxInput.isFocused() && !itemAuxInput.hasPendingCommit())) {
                setField(itemAuxInput, current == null ? "" : String.join(";", current.itemAuxWhitelist()));
            }
            if (force || (!fluidAuxInput.isFocused() && !fluidAuxInput.hasPendingCommit())) {
                setField(fluidAuxInput, current == null ? "" : String.join(";", current.fluidAuxWhitelist()));
            }
        }

        private void edit(CenterGraphSync.Action action, int a, int b, String value) {
            if (action != CenterGraphSync.Action.ADD && action != CenterGraphSync.Action.PRESET_BUNDLE && graph == null)
                return;
            sync.edit(action, snapshot, graphId, a, b, value);
        }

        private String enabledText() {
            return tr(graph != null && graph.enabled ? "enabled" : "disabled");
        }

        private String nodeText() {
            return node() == null ? tr("select_node") : "#" + (nodeIndex + 1) + "  " + processName(node().process);
        }

        private String sourceHeader() {
            return switch (sourceTarget) {
                case SOURCE_TARGET_ITEM_AUX -> tr("aux.item_pick");
                case SOURCE_TARGET_FLUID_AUX -> tr("aux.fluid_pick");
                default -> tr("source.pack");
            };
        }

        private String sourceFooter() {
            return switch (sourceTarget) {
                case SOURCE_TARGET_ITEM_AUX -> tr("aux.item_add");
                case SOURCE_TARGET_FLUID_AUX -> tr("aux.fluid_add");
                default -> tr("aux.entry_add");
            };
        }
    }

    /** Step label inside native ListWidget row — Tooltip Site #4 with fixed localMouseX/Y bounds check. */
    private static final class StepLabel extends Widget<StepLabel> implements Interactable {

        private final Editor editor;
        private final int stepIndex;
        private final Node step;
        private final boolean isTail;
        private String caption = "";
        private final IDrawable text = CriticalGuiStyle.fitted(() -> caption, () -> 0xFFF0E8D8, Alignment.CenterLeft);

        StepLabel(Editor editor, int stepIndex, Node step, boolean isTail) {
            this.editor = editor;
            this.stepIndex = stepIndex;
            this.step = step;
            this.isTail = isTail;
            tooltipBuilder(t -> {
                int lx = CenterTerminalLayout.localMouseX(getContext(), getArea());
                int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
                if (lx < 0 || ly < 0) return;
                t.add("#" + (stepIndex + 1) + " " + processName(step.process));
                if (!editor.processReady(step.process)) t.add(tr("terminal.module_required"));
                if (step.process.supportsCircuit()) t.add(tr("editor.circuit", step.circuit));
                if (step.hasItemAuxWhitelist()) t.add(
                    tr(
                        "aux.item_count",
                        step.itemAuxWhitelist()
                            .size()));
                if (step.hasFluidAuxWhitelist()) t.add(
                    tr(
                        "aux.fluid_count",
                        step.fluidAuxWhitelist()
                            .size()));
                if (isTail) t.add(editor.tailTargetSummary(step));
            });
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            int w = getArea().width, h = getArea().height;
            boolean ready = editor.processReady(step.process);
            GuiDraw.drawRect(0, 3, 2, h - 6, ready ? 0xFF55B87B : 0xFFD95B5B);
            ItemStack icon = processIcon(step.process);
            if (icon != null) GuiDraw.drawItem(icon, 5, (h - 12) / 2, 12, 12, context.getCurrentDrawingZ());
            caption = "#" + (stepIndex + 1) + " " + processName(step.process);
            text.draw(context, 19, 0, Math.max(1, w - 21), h, null);
            markTooltipDirty();
        }

        @Override
        public Result onMousePressed(int button) {
            if (button != 0) return Result.IGNORE;
            editor.selectNode(stepIndex);
            editor.showRules = false;
            editor.showSources = false;
            return Result.SUCCESS;
        }
    }

    /** Compact scrollable list of Item or Fluid Aux Whitelist entries; click an entry to remove it. */
    private static final class AuxList extends Widget<AuxList> implements Interactable {

        private final Editor editor;
        private final boolean fluidMode;
        private int first;
        private String caption = "";
        private final IDrawable text = CriticalGuiStyle.fitted(() -> caption, () -> 0xFFD9E6E2, Alignment.CenterLeft);

        AuxList(Editor editor, boolean fluidMode) {
            this.editor = editor;
            this.fluidMode = fluidMode;
            tooltipBuilder(t -> {
                List<String> entries = entries();
                int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
                int idx = CenterTerminalLayout.hitRow(ly, 0, 13, first, entries.size(), getArea().height);
                if (idx >= 0) {
                    t.add(entries.get(idx));
                    t.add(tr("aux.remove"));
                }
            });
        }

        private List<String> entries() {
            Node n = editor.node();
            if (n == null) return Collections.emptyList();
            return fluidMode ? n.fluidAuxWhitelist() : n.itemAuxWhitelist();
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            List<String> entries = entries();
            int w = getArea().width, h = getArea().height;
            int visible = Math.max(1, h / 13);
            first = Math.min(first, Math.max(0, entries.size() - visible));
            if (entries.isEmpty()) {
                caption = fluidMode ? tr("aux.fluid_all") : tr("aux.item_all");
                text.draw(context, 2, 0, w - 4, 13, null);
                return;
            }
            int contentW = entries.size() > visible ? w - 5 : w;
            for (int i = first; i < Math.min(entries.size(), first + visible); i++) {
                int y = (i - first) * 13;
                TerminalUiStyle.CHIP_NORMAL.draw(context, 0, y, contentW, 12, theme.getTheme());
                caption = entries.get(i);
                text.draw(context, 3, y, Math.max(1, contentW - 14), 12, null);
                caption = "×";
                text.draw(context, contentW - 10, y, 9, 12, null);
            }
            CenterTerminalLayout.drawScrollbar(w - 4, 0, h, first, visible, entries.size());
            markTooltipDirty();
        }

        @Override
        public Result onMousePressed(int button) {
            List<String> entries = entries();
            int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
            int idx = CenterTerminalLayout.hitRow(ly, 0, 13, first, entries.size(), getArea().height);
            if (button != 0 || idx < 0) return Result.IGNORE;
            editor.removeAuxEntry(fluidMode, entries.get(idx));
            return Result.SUCCESS;
        }

        @Override
        public boolean onMouseScroll(UpOrDown direction, int amount) {
            first = Math.max(0, first + (direction == UpOrDown.UP ? -1 : 1));
            return true;
        }
    }

    private static ItemStack processIcon(CenterProcess process) {
        return CenterModuleItems.stack(process.module, 1);
    }

    /** Process palette — Tooltip Site #1 (fixed localMouseX/Y), negative mouseY guard, native scrollbar. */
    private static final class ProcessList extends Widget<ProcessList> implements Interactable {

        private final Editor editor;
        private final List<CenterProcess> rows = new ArrayList<>();
        private final ItemStack[] icons = new ItemStack[PROCESSES.length];
        private int first;
        private String name = "";
        private final IDrawable text = CriticalGuiStyle.fitted(() -> name, () -> 0xFFF0E8D8, Alignment.CenterLeft);

        ProcessList(Editor editor) {
            this.editor = editor;
            tooltipBuilder(t -> {
                int lx = CenterTerminalLayout.localMouseX(getContext(), getArea());
                int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
                if (lx < 0) return;
                int index = CenterTerminalLayout.hitRow(ly, 0, 16, first, rows.size(), getArea().height);
                if (index >= 0) {
                    CenterProcess process = rows.get(index);
                    t.add(processName(process));
                    if (!editor.processReady(process)) t.add(tr("terminal.module_required"));
                    else t.add(tr("editor.append"));
                }
            });
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            rows.clear();
            String query = editor.processSearch.getText()
                .trim()
                .toLowerCase(Locale.ROOT);
            for (CenterProcess process : PROCESSES) if (query.isEmpty() || processName(process).toLowerCase(Locale.ROOT)
                .contains(query)) rows.add(process);
            int w = getArea().width, h = getArea().height;
            int count = Math.max(1, h / 16);
            first = Math.min(first, Math.max(0, rows.size() - count));
            int contentW = rows.size() > count ? w - 5 : w;
            int lx = CenterTerminalLayout.localMouseX(context, getArea());
            int ly = CenterTerminalLayout.localMouseY(context, getArea());
            int hoveredRow = lx >= 0 && lx < contentW ? CenterTerminalLayout.hitRow(ly, 0, 16, first, rows.size(), h)
                : -1;
            for (int i = first; i < Math.min(rows.size(), first + count); i++) {
                CenterProcess process = rows.get(i);
                int y = (i - first) * 16;
                boolean available = editor.processReady(process);
                (i == hoveredRow && available ? TerminalUiStyle.HOVER
                    : available ? TerminalUiStyle.BUTTON : TerminalUiStyle.CHIP_NORMAL)
                        .draw(context, 0, y, contentW, 15, theme.getTheme());
                ItemStack icon = icons[process.ordinal()];
                if (icon == null) icons[process.ordinal()] = icon = processIcon(process);
                if (icon != null) GuiDraw.drawItem(icon, 4, y + 3, 10, 10, context.getCurrentDrawingZ());
                name = processName(process);
                text.draw(context, 15, y, Math.max(1, contentW - 25), 15, null);
                name = available ? "+" : "·";
                text.draw(context, contentW - 9, y, 8, 15, null);
            }
            CenterTerminalLayout.drawScrollbar(w - 4, 0, h, first, count, rows.size());
            markTooltipDirty();
        }

        @Override
        public Result onMousePressed(int mouseButton) {
            int lx = CenterTerminalLayout.localMouseX(getContext(), getArea());
            int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
            if (mouseButton != 0 || lx < 0) return Result.IGNORE;
            int index = CenterTerminalLayout.hitRow(ly, 0, 16, first, rows.size(), getArea().height);
            if (index < 0) return Result.IGNORE;
            CenterProcess process = rows.get(index);
            if (!editor.processReady(process)) return Result.IGNORE;
            editor.edit(CenterGraphSync.Action.STEP_ADD, -1, process.ordinal(), "");
            return Result.SUCCESS;
        }

        @Override
        public boolean onMouseScroll(UpOrDown direction, int amount) {
            first = Math.max(0, first + (direction == UpOrDown.UP ? -2 : 2));
            return true;
        }
    }

    /**
     * Matching Items | Fluids Preview — Tooltip Site #2 (fixed localMouseX/Y), supports crushedCentrifuged,
     * non-ore {@code item:<mod>:<id>@<meta>}, and {@code fluid:<name>} in Fluids mode without lag.
     */
    private static final class MatchingMinerals extends Widget<MatchingMinerals> implements Interactable {

        private final Editor editor;
        private final List<ItemStack> itemMatches = new ArrayList<>();
        private final List<Fluid> fluidMatches = new ArrayList<>();
        private List<CenterGraph.PreviewInputs> oreSearches = Collections.emptyList();
        private int oreSearchIndex;
        private List<Fluid> fluidScan = Collections.emptyList();
        private int fluidScanIndex;
        private String rulesKey;
        private boolean lastFluidMode;
        private int first;

        MatchingMinerals(Editor editor) {
            this.editor = editor;
            tooltipBuilder(t -> {
                int lx = CenterTerminalLayout.localMouseX(getContext(), getArea());
                int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
                if (lx < 0) return;
                if (editor.previewFluids) {
                    int idx = CenterTerminalLayout.hitRow(ly, 0, 16, first, fluidMatches.size(), getArea().height);
                    if (idx >= 0) {
                        Fluid f = fluidMatches.get(idx);
                        t.add(f.getLocalizedName(new FluidStack(f, 1000)));
                        t.add("fluid:" + f.getName());
                    }
                } else {
                    int idx = CenterTerminalLayout.hitRow(ly, 0, 16, first, itemMatches.size(), getArea().height);
                    if (idx >= 0) {
                        for (String line : itemMatches.get(idx)
                            .getTooltip(GTSteamReborn.proxy.getClientPlayer(), false)) t.add(line);
                    }
                }
            });
        }

        @Override
        public void onUpdate() {
            super.onUpdate();
            String currentRules = editor.graph == null ? "" : String.join(";", editor.graph.rules());
            if (!Objects.equals(rulesKey, currentRules) || lastFluidMode != editor.previewFluids) {
                rulesKey = currentRules;
                lastFluidMode = editor.previewFluids;
                itemMatches.clear();
                fluidMatches.clear();
                oreSearches = new ArrayList<>();
                oreSearchIndex = 0;
                fluidScan = Collections.emptyList();
                fluidScanIndex = 0;
                first = 0;
                if (editor.graph != null) {
                    if (editor.previewFluids) {
                        List<Fluid> all = new ArrayList<>(
                            FluidRegistry.getRegisteredFluids()
                                .values());
                        all.sort(Comparator.comparing(Fluid::getName));
                        fluidScan = all;
                    } else {
                        Set<GTUtility.ItemId> seen = new LinkedHashSet<>();
                        for (String rule : editor.graph.rules()) {
                            if (rule.startsWith("fluid:")) continue;
                            if (rule.startsWith("item:")) {
                                ItemStack exact = parseItemKey(rule.substring(5));
                                if (exact != null && seen.add(GTUtility.ItemId.createNoCopy(exact))) {
                                    itemMatches.add(exact);
                                }
                            } else {
                                oreSearches.add(new CenterGraph.PreviewInputs(rule));
                            }
                        }
                    }
                }
            }
            if (editor.previewFluids && editor.graph != null && fluidScanIndex < fluidScan.size()) {
                long deadline = System.nanoTime() + 1_200_000L;
                while (fluidScanIndex < fluidScan.size() && System.nanoTime() < deadline) {
                    Fluid f = fluidScan.get(fluidScanIndex++);
                    if (f == null) continue;
                    boolean matches = editor.graph.fallback() ? editor.graph.permitsFluidNameExclusions(f.getName())
                        : editor.graph.matchesFluidName(f.getName());
                    if (matches) fluidMatches.add(f);
                }
            } else if (!editor.previewFluids && oreSearchIndex < oreSearches.size()) {
                if (oreSearches.get(oreSearchIndex)
                    .advance(itemMatches)) oreSearchIndex++;
            }
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            int w = getArea().width, h = getArea().height;
            int rows = Math.max(1, h / 16);
            int total = editor.previewFluids ? fluidMatches.size() : itemMatches.size();
            first = Math.min(first, Math.max(0, total - rows));
            int contentW = total > rows ? w - 5 : w;
            if (editor.previewFluids) {
                for (int i = 0; i < rows && first + i < fluidMatches.size(); i++) {
                    Fluid f = fluidMatches.get(first + i);
                    int y = i * 16;
                    TerminalUiStyle.CHIP_NORMAL.draw(context, 0, y, contentW, 15, theme.getTheme());
                    GuiDraw.drawRect(3, y + 3, 9, 9, 0xFF4CA8D8);
                    CriticalGuiStyle
                        .fitted(
                            () -> f.getLocalizedName(new FluidStack(f, 1000)),
                            () -> 0xFFB8E2F4,
                            Alignment.CenterLeft)
                        .draw(context, 15, y, Math.max(1, contentW - 17), 15, theme.getTheme());
                }
            } else {
                for (int i = 0; i < rows && first + i < itemMatches.size(); i++) {
                    ItemStack mineral = itemMatches.get(first + i);
                    int y = i * 16;
                    TerminalUiStyle.CHIP_NORMAL.draw(context, 0, y, contentW, 15, theme.getTheme());
                    GuiDraw.drawItem(mineral, 2, y + 1, 13, 13, context.getCurrentDrawingZ());
                    CriticalGuiStyle
                        .fitted(mineral::getDisplayName, () -> CriticalGuiStyle.TEXT_TITLE, Alignment.CenterLeft)
                        .draw(context, 17, y, Math.max(1, contentW - 19), 15, theme.getTheme());
                }
            }
            if (total == 0) {
                boolean scanning = editor.previewFluids ? fluidScanIndex < fluidScan.size()
                    : oreSearchIndex < oreSearches.size();
                CriticalGuiStyle
                    .fitted(
                        () -> tr(scanning ? "status.loading" : "rule.no_matches"),
                        () -> CriticalGuiStyle.TEXT_MUTED,
                        Alignment.Center)
                    .draw(context, 0, 0, w, 16, theme.getTheme());
            }
            CenterTerminalLayout.drawScrollbar(w - 4, 0, h, first, rows, total);
            markTooltipDirty();
        }

        @Override
        public Result onMousePressed(int button) {
            if (button != 0 || editor.previewFluids) return Result.IGNORE;
            int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
            int index = CenterTerminalLayout.hitRow(ly, 0, 16, first, itemMatches.size(), getArea().height);
            if (index < 0) return Result.IGNORE;
            editor.selectedSample = itemMatches.get(index)
                .copy();
            return Result.SUCCESS;
        }

        @Override
        public boolean onMouseScroll(UpOrDown direction, int amount) {
            int total = editor.previewFluids ? fluidMatches.size() : itemMatches.size();
            int max = Math.max(0, total - Math.max(1, getArea().height / 16));
            first = Math.max(0, Math.min(max, first + (direction == UpOrDown.UP ? -1 : 1)));
            return true;
        }
    }

    /**
     * Sources Picker — Tooltip Site #3 (fixed localMouseX/Y), ZERO overlap with sourceSearch, Items|Fluids, scrollbar.
     */
    private static final class SourceItems extends Widget<SourceItems> implements Interactable {

        private static final int COLS = 9, CELL = 15, INV_H = 60, NEI_TOP = 64;

        private final Editor editor;
        private List<ItemStack> filtered = Collections.emptyList(), source;
        private List<Fluid> filteredFluids = Collections.emptyList();
        private String query = "";
        private boolean lastFluidMode;
        private int row;

        SourceItems(Editor editor) {
            this.editor = editor;
            tooltipBuilder(t -> {
                int lx = CenterTerminalLayout.localMouseX(getContext(), getArea());
                int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
                if (lx < 0 || ly < 0) return;
                if (editor.sourceFluids) {
                    int idx = CenterTerminalLayout.hitRow(ly, 0, 15, row, filteredFluids.size(), getArea().height);
                    if (idx >= 0) {
                        Fluid f = filteredFluids.get(idx);
                        t.add(f.getLocalizedName(new FluidStack(f, 1000)));
                        t.add("fluid:" + f.getName());
                    }
                } else {
                    ItemStack item = hitItem(lx, ly);
                    if (item != null)
                        for (String line : item.getTooltip(GTSteamReborn.proxy.getClientPlayer(), false)) t.add(line);
                }
            });
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            EntityPlayer player = GTSteamReborn.proxy.getClientPlayer();
            if (player == null) return;
            String search = editor.sourceSearch.getText()
                .trim()
                .toLowerCase(Locale.ROOT);
            int w = getArea().width, h = getArea().height;
            if (editor.sourceFluids) {
                if (!lastFluidMode || !search.equals(query)) {
                    lastFluidMode = true;
                    query = search;
                    row = 0;
                    filteredFluids = new ArrayList<>();
                    for (Map.Entry<String, Fluid> entry : FluidRegistry.getRegisteredFluids()
                        .entrySet()) {
                        Fluid f = entry.getValue();
                        if (f == null) continue;
                        String localized = f.getLocalizedName(new FluidStack(f, 1000))
                            .toLowerCase(Locale.ROOT);
                        if (query.isEmpty() || f.getName()
                            .toLowerCase(Locale.ROOT)
                            .contains(query) || localized.contains(query)) {
                            filteredFluids.add(f);
                        }
                    }
                    filteredFluids.sort(Comparator.comparing(Fluid::getName));
                }
                int visible = Math.max(1, h / 15);
                row = Math.min(row, Math.max(0, filteredFluids.size() - visible));
                int contentW = filteredFluids.size() > visible ? w - 5 : w;
                for (int i = 0; i < visible && row + i < filteredFluids.size(); i++) {
                    Fluid f = filteredFluids.get(row + i);
                    int y = i * 15;
                    TerminalUiStyle.CHIP_NORMAL.draw(context, 0, y, contentW, 14, theme.getTheme());
                    GuiDraw.drawRect(3, y + 3, 8, 8, 0xFF4CA8D8);
                    CriticalGuiStyle
                        .fitted(
                            () -> f.getLocalizedName(new FluidStack(f, 1000)),
                            () -> 0xFFB8E2F4,
                            Alignment.CenterLeft)
                        .draw(context, 14, y, Math.max(1, contentW - 16), 14, theme.getTheme());
                }
                CenterTerminalLayout.drawScrollbar(w - 4, 0, h, row, visible, filteredFluids.size());
                markTooltipDirty();
                return;
            }
            List<ItemStack> catalog = GTSteamReborn.proxy.getCenterItemCatalog();
            if (lastFluidMode || source != catalog || !search.equals(query)) {
                lastFluidMode = false;
                source = catalog;
                query = search;
                row = 0;
                if (query.isEmpty()) filtered = catalog;
                else {
                    filtered = new ArrayList<>();
                    for (ItemStack item : catalog) if (item != null && item.getDisplayName()
                        .toLowerCase(Locale.ROOT)
                        .contains(query)) filtered.add(item);
                }
            }
            for (int i = 0; i < 36; i++) {
                int inventory = i < 27 ? i + 9 : i - 27;
                slot(context, theme, player.inventory.getStackInSlot(inventory), (i % COLS) * CELL, (i / COLS) * CELL);
            }
            GuiDraw.drawRect(0, INV_H + 1, w - 5, 1, 0xFF48555C);
            int visibleRows = neiRows();
            int totalRows = (filtered.size() + COLS - 1) / COLS;
            row = Math.min(row, Math.max(0, totalRows - visibleRows));
            for (int i = 0; i < visibleRows * COLS && row * COLS + i < filtered.size(); i++)
                slot(context, theme, filtered.get(row * COLS + i), (i % COLS) * CELL, NEI_TOP + (i / COLS) * CELL);
            CenterTerminalLayout.drawScrollbar(w - 4, NEI_TOP, Math.max(0, h - NEI_TOP), row, visibleRows, totalRows);
            markTooltipDirty();
        }

        private int neiRows() {
            return Math.max(0, (getArea().height - NEI_TOP) / CELL);
        }

        private void slot(ModularGuiContext context, WidgetThemeEntry<?> theme, ItemStack item, int x, int y) {
            TerminalUiStyle.SLOT_FRAME.draw(context, x, y, 14, 14, theme.getTheme());
            if (item != null) GuiDraw.drawItem(item, x + 1, y + 1, 12, 12, context.getCurrentDrawingZ());
        }

        private ItemStack hitItem(int x, int y) {
            EntityPlayer player = GTSteamReborn.proxy.getClientPlayer();
            if (player == null) return null;
            int invIdx = CenterTerminalLayout.hitGrid(x, y, 0, 0, CELL, CELL, COLS, 4, 0, 36);
            if (invIdx >= 0) {
                return player.inventory.getStackInSlot(invIdx < 27 ? invIdx + 9 : invIdx - 27);
            }
            int neiIdx = CenterTerminalLayout
                .hitGrid(x, y, 0, NEI_TOP, CELL, CELL, COLS, neiRows(), row, filtered.size());
            return neiIdx >= 0 ? filtered.get(neiIdx) : null;
        }

        @Override
        public Result onMousePressed(int button) {
            if (button != 0 && button != 1) return Result.IGNORE;
            int lx = CenterTerminalLayout.localMouseX(getContext(), getArea());
            int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
            if (lx < 0 || ly < 0) return Result.IGNORE;
            if (editor.sourceFluids) {
                int idx = CenterTerminalLayout.hitRow(ly, 0, 15, row, filteredFluids.size(), getArea().height);
                if (idx < 0) return Result.IGNORE;
                editor.acceptSourceFluid(filteredFluids.get(idx));
                return Result.SUCCESS;
            }
            ItemStack item = hitItem(lx, ly);
            if (item == null) return Result.IGNORE;
            editor.acceptSourceItem(item);
            return Result.SUCCESS;
        }

        @Override
        public boolean onMouseScroll(UpOrDown direction, int amount) {
            row = Math.max(0, row + (direction == UpOrDown.UP ? -1 : 1));
            return true;
        }
    }

    /** Paged & scrollable chain tab strip so >7 chains (up to 54) are always reachable. */
    private static final class Tabs extends Widget<Tabs> implements Interactable {

        private final Editor editor;
        private final IDrawable title;
        private long pressedId = -1;
        private int offset;
        private String text = "";
        private int color;

        private Tabs(Editor editor) {
            this.editor = editor;
            title = CriticalGuiStyle.fitted(() -> text, () -> color, Alignment.CENTER);
        }

        void shift(int delta) {
            int max = Math.max(
                0,
                editor.snapshot.graphs()
                    .size() - columns());
            offset = Math.max(0, Math.min(max, offset + delta));
        }

        void ensureVisible(long graphId) {
            List<CenterGraph> graphs = editor.snapshot.graphs();
            int cols = columns();
            for (int i = 0; i < graphs.size(); i++) {
                if (graphs.get(i).id == graphId) {
                    if (i < offset) offset = i;
                    else if (i >= offset + cols) offset = i - cols + 1;
                    return;
                }
            }
        }

        @Override
        public void onUpdate() {
            super.onUpdate();
            editor.update();
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            List<CenterGraph> graphs = editor.snapshot.graphs();
            int cols = columns();
            offset = Math.min(offset, Math.max(0, graphs.size() - cols));
            int lx = CenterTerminalLayout.localMouseX(context, getArea());
            int ly = CenterTerminalLayout.localMouseY(context, getArea());
            int hovered = indexAt(lx, ly);
            for (int slot = 0; slot < cols && offset + slot < graphs.size(); slot++) {
                int i = offset + slot;
                CenterGraph graph = graphs.get(i);
                int x = slot * TAB_WIDTH;
                boolean selected = graph.id == editor.graphId;
                IDrawable skin = selected ? CriticalGuiStyle.SELECTED_TAB
                    : i == hovered ? CriticalGuiStyle.HOVER : CriticalGuiStyle.TAB;
                skin.draw(context, x, 0, TAB_WIDTH - 2, TAB_HEIGHT - 2, theme.getTheme());
                GuiDraw.drawRect(
                    x + 3,
                    4,
                    2,
                    6,
                    graph.enabled ? CriticalGuiStyle.STATE_ONLINE : CriticalGuiStyle.STATE_OFFLINE);
                text = graph.name.isEmpty() ? tr("graph") + " " + (i + 1) : graph.name;
                color = graph.enabled ? CriticalGuiStyle.TEXT_TITLE : CriticalGuiStyle.TEXT_MUTED;
                title.draw(context, x + 5, 0, TAB_WIDTH - 9, TAB_HEIGHT - 2, null);
                if (pressedId > 0 && i == hovered && graphs.get(i).id != pressedId) {
                    GuiDraw.drawRect(x, TAB_HEIGHT - 2, TAB_WIDTH - 2, 2, CriticalGuiStyle.TEXT_ACCENT);
                }
            }
        }

        private int indexAt(int x, int y) {
            int cols = columns();
            if (x < 0 || y < 0 || x >= cols * TAB_WIDTH || y >= TAB_HEIGHT) return -1;
            int i = offset + x / TAB_WIDTH;
            return i < editor.snapshot.graphs()
                .size() ? i : -1;
        }

        private int columns() {
            return Math.max(1, getArea().width / TAB_WIDTH);
        }

        @Override
        public Result onMousePressed(int mouseButton) {
            if (mouseButton != 0) return Result.IGNORE;
            pressedId = -1;
            int lx = CenterTerminalLayout.localMouseX(getContext(), getArea());
            int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
            int index = indexAt(lx, ly);
            if (index < 0) return Result.IGNORE;
            pressedId = editor.snapshot.graphs()
                .get(index).id;
            editor.selectGraph(pressedId);
            return Result.SUCCESS;
        }

        @Override
        public void onMouseLeaveArea() {
            super.onMouseLeaveArea();
            pressedId = -1;
        }

        @Override
        public boolean onMouseRelease(int mouseButton) {
            if (mouseButton != 0 || pressedId < 0) return false;
            long sourceId = pressedId;
            pressedId = -1;
            int lx = CenterTerminalLayout.localMouseX(getContext(), getArea());
            int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
            int index = indexAt(lx, ly);
            if (index < 0 || sourceId == editor.snapshot.graphs()
                .get(index).id) return true;
            editor.sync.edit(CenterGraphSync.Action.REORDER, editor.snapshot, sourceId, index, 0, "");
            return true;
        }

        @Override
        public boolean onMouseScroll(UpOrDown direction, int amount) {
            shift(direction == UpOrDown.UP ? -1 : 1);
            return true;
        }
    }

    private static ItemStack parseItemKey(String key) {
        int colon = key.indexOf(':'), meta = key.lastIndexOf('@');
        if (colon < 1 || meta <= colon + 1) return null;
        try {
            Item item = GameRegistry.findItem(key.substring(0, colon), key.substring(colon + 1, meta));
            return item == null ? null : new ItemStack(item, 1, Integer.parseInt(key.substring(meta + 1)));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    static ButtonWidget<?> button(String key, Supplier<String> caption, Runnable action) {
        return new ButtonWidget<>().name("center_graph_" + key)
            .background(TerminalUiStyle.BUTTON)
            .hoverBackground(TerminalUiStyle.HOVER)
            .overlay(compact(caption, () -> CriticalGuiStyle.TEXT_CONTROL, Alignment.CENTER))
            .onMousePressed(button -> {
                if (button != 0) return false;
                action.run();
                return true;
            });
    }

    static IDrawable compact(Supplier<String> text, IntSupplier color, Alignment alignment) {
        return compact(text, color, alignment, .64f);
    }

    private static IDrawable compact(Supplier<String> text, IntSupplier color, Alignment alignment, float minScale) {
        return new IDrawable() {

            private final TextRenderer renderer = new TextRenderer();

            @Override
            public void draw(com.cleanroommc.modularui.screen.viewport.GuiContext context, int x, int y, int width,
                int height, WidgetTheme theme) {
                String value = text.get();
                int available = Math.max(1, width - 3);
                int measured = TextRenderer.getFontRenderer()
                    .getStringWidth(value);
                float scale = Math.min(.82f, (float) available / Math.max(1, measured));
                if (scale < minScale) {
                    scale = minScale;
                    value = TextRenderer.getFontRenderer()
                        .trimStringToWidth(value, (int) (available / scale));
                }
                renderer.setColor(color.getAsInt());
                renderer.setShadow(false);
                renderer.setScale(scale);
                renderer.setAlignment(alignment, available, height);
                renderer.setHardWrapOnBorder(false);
                renderer.setPos(x + 1, y);
                renderer.draw(value);
            }
        };
    }

    static TextFieldWidget field(String key, int maxLength) {
        return new TextFieldWidget().name("center_graph_" + key)
            .background(CriticalGuiStyle.CARD)
            .setMaxLength(maxLength);
    }

    private static void setField(TextFieldWidget field, String value) {
        field.getStringValue()
            .setStringValue(value);
        field.setText(value);
        field.markTooltipDirty();
    }

    private static ParentWidget<?> label(Supplier<String> text, int x, int y, int w, int h) {
        return CriticalGuiStyle.label(text, () -> CriticalGuiStyle.TEXT_TITLE, Alignment.CenterLeft)
            .pos(x, y)
            .size(w, h);
    }

    static String processName(CenterProcess process) {
        return tr(
            "process." + process.name()
                .toLowerCase(Locale.ROOT));
    }

    static String tr(String key, Object... args) {
        return args.length == 0 ? StatCollector.translateToLocal(PREFIX + key)
            : StatCollector.translateToLocalFormatted(PREFIX + key, args);
    }
}
