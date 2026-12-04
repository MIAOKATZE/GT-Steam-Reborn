// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.ScrollWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widget.WidgetTree;
import com.cleanroommc.modularui.widget.scroll.VerticalScrollData;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.ProgressWidget;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoFolderTabs;

import codegt.mui2.v7.modules.AnnunciatorLampBank;
import codegt.mui2.v7.modules.AnnunciatorLampBank.LampState;
import codegt.mui2.v7.modules.DomainIconButton;
import codegt.mui2.v7.modules.EmptyTelemetryState;
import codegt.mui2.v7.modules.HeroReadoutCard;
import codegt.mui2.v7.modules.RuntimeDiagramLegend;
import codegt.mui2.v7.modules.StatusFooterDock;
import codegt.mui2.v7.modules.StatusFooterDock.DockTone;
import codegt.mui2.v7.modules.V7ModuleSkinAssets;
import codegt.mui2.v7.modules.V8ControlSurfaces;
import codegt.mui2.v7.modules.V8ControlSurfaces.Surface;

/** Reflows the controller's native pages, slots and actions into the V8 instrument panel. */
final class CriticalControllerLayout {

    public enum Lamp {
        STRUCTURE,
        POWER,
        BATCH,
        SAMPLE
    }

    public interface Telemetry {

        boolean hasSample();

        boolean hasRuntime();

        boolean hasBatch();

        boolean canUse();

        String title();

        String primaryTitle();

        String primaryValue();

        String companion();

        String scope();

        String lampLabel(Lamp lamp);

        LampState lampState(Lamp lamp);

        boolean showRouteControls();

        boolean controlAvailable(String action);

        String controlText(String action);

        DockTone receiptTone();

        String receiptTag();

        String receiptMessage();

        void updateLegend(RuntimeDiagramLegend legend);
    }

    private final UiSkin.Context skin;
    private final IDrawable card;
    private final IDrawable scrollbarThumb;
    private final V7ModuleSkinAssets.Tokens tokens;
    private final Telemetry telemetry;
    private final int width;
    private final int height;
    private final int bodyWidth;
    private final int bodyHeight;

    private CriticalControllerLayout(UiSkin.Context skin, int viewportWidth, int viewportHeight, Telemetry telemetry) {
        this.skin = skin;
        this.card = V8ControlSurfaces.texture(skin, Surface.CARD);
        this.scrollbarThumb = V8ControlSurfaces.texture(skin, Surface.SCROLLBAR_THUMB);
        this.tokens = V7ModuleSkinAssets.tokens(skin);
        this.telemetry = telemetry;
        this.width = Math.min(485, viewportWidth - 12);
        this.height = Math.min(328, viewportHeight - 6);
        this.bodyWidth = width - 12;
        this.bodyHeight = height - 96;
    }

    public static void mount(ModularPanel panel, UiSkin.Context skin, int viewportWidth, int viewportHeight,
        Telemetry telemetry) {
        new CriticalControllerLayout(skin, viewportWidth, viewportHeight, telemetry).build(panel);
    }

    private void build(ModularPanel panel) {
        ParentWidget<?> header = parent(panel, "critical_status_header");
        ParentWidget<?> actionBar = parent(panel, "critical_action_bar");
        PagedWidget<?> pages = (PagedWidget<?>) nativeWidget(panel, "critical_pages");
        ParentWidget<?> content = (ParentWidget<?>) nativeWidget(panel, "critical_terminal_viewport").getChildren()
            .get(0);
        detach(content, header);
        detach(content, actionBar);
        detach(content, pages);

        header.pos(6, 5)
            .size(bodyWidth, 19)
            .background(this.card);
        nativeWidget(header, "critical_terminal_title").pos(8, 2)
            .size(bodyWidth - 107, 15)
            .background(text(telemetry::title, () -> tokens.textPrimary, Alignment.CenterLeft))
            .tooltipBuilder(t -> t.add(telemetry.title()))
            .tooltipAutoUpdate(true);
        detach(header, nativeWidget(header, "critical_status_detail"));
        nativeWidget(header, "critical_access_state").pos(bodyWidth - 94, 2)
            .size(86, 15)
            .background(
                text(
                    () -> tr(telemetry.canUse() ? "ui.terminal.access.edit" : "ui.terminal.access.view"),
                    () -> tokens.textMuted,
                    Alignment.CenterRight));

        MiaoFolderTabs tabs = new MiaoFolderTabs(
            skin,
            () -> pages.getCurrentPageIndex() == 3 ? 2 : pages.getCurrentPageIndex(),
            index -> pages.setPage(index == 2 ? 3 : index));
        tabs.name("critical_navigation")
            .pos(6, 27)
            .size(bodyWidth, 16);
        tabs.addTab("critical_main_tab_0", () -> tr("ui.terminal.tab.overview"), null);
        tabs.addTab("critical_main_tab_1", () -> tr("ui.terminal.tab.runtime"), null);
        tabs.addTab("critical_main_tab_3", () -> tr("tab.inventory"), null);

        pages.pos(6, 46)
            .size(bodyWidth, bodyHeight);
        ParentWidget<?> overview = parent(pages, "critical_page_overview");
        overview.size(bodyWidth, bodyHeight);
        configureOverview(parent(overview, "critical_page_control"));
        ParentWidget<?> details = parent(pages, "critical_page_details");
        details.size(bodyWidth, bodyHeight);
        configureRuntime(parent(details, "critical_page_runtime_details"));
        configureInventory(pages);
        StatusFooterDock dock = new StatusFooterDock(skin, "critical_action_feedback").pos(6, height - 28)
            .size(bodyWidth, 22)
            .tone(telemetry::receiptTone)
            .tag(telemetry::receiptTag)
            .message(telemetry::receiptMessage)
            .tooltipBuilder(t -> t.add(telemetry.receiptMessage()))
            .tooltipAutoUpdate(true);
        configureActions(actionBar, dock);

        panel.removeAll();
        panel.size(width, height)
            .child(header)
            .child(tabs)
            .child(pages)
            .child(actionBar)
            .child(dock);
    }

    private void configureOverview(ParentWidget<?> overview) {
        int readoutWidth = bodyWidth * 56 / 100;
        int topHeight = 58;
        int lowerTop = topHeight + 5;
        int lowerHeight = bodyHeight - lowerTop;
        overview.size(bodyWidth, bodyHeight);
        HeroReadoutCard hero = new HeroReadoutCard(skin, "critical_primary_readout").size(readoutWidth, topHeight)
            .pos(0, 0)
            .title(telemetry::primaryTitle)
            .currentText(telemetry::primaryValue)
            .nextText(telemetry::companion)
            .hoverSummary(() -> {
                String companion = telemetry.companion();
                return companion.isEmpty() ? telemetry.primaryValue() : telemetry.primaryValue() + "\n" + companion;
            });
        AnnunciatorLampBank lamps = new AnnunciatorLampBank(skin, "critical_interlocks").pos(readoutWidth + 5, 0)
            .size(bodyWidth - readoutWidth - 5, topHeight)
            .title(() -> copy("interlocks"))
            .columns(2);
        for (Lamp lamp : Lamp.values()) {
            lamps.addLamp(lamp.name(), () -> telemetry.lampLabel(lamp), () -> telemetry.lampState(lamp));
        }
        EmptyTelemetryState empty = empty("critical_telemetry_empty", "empty_process", lowerHeight).pos(0, lowerTop);
        empty.setEnabledIf(w -> !telemetry.hasRuntime());
        ParentWidget<?> process = parent(overview, "critical_runtime_process_card");
        ParentWidget<?> guidance = parent(overview, "critical_runtime_guidance_card");
        Widget<?> recipe = nativeWidget(overview, "critical_chemical_recipe");
        detach(overview, process);
        detach(overview, guidance);
        detach(overview, recipe);
        detach(overview, nativeWidget(overview, "critical_runtime_hint"));
        detach(overview, nativeWidget(overview, "critical_metric_card_ui.energy"));
        detach(overview, nativeWidget(overview, "critical_metric_card_ui.secondary"));

        ScrollWidget<?> live = scroll("critical_live_scroll", lowerHeight, 166).pos(0, lowerTop)
            .setEnabledIf(w -> telemetry.hasRuntime());
        configureLive(process, guidance, recipe);
        live.child(process)
            .child(guidance);
        overview.child(hero)
            .child(lamps)
            .child(empty)
            .child(live);
    }

    private void configureLive(ParentWidget<?> process, ParentWidget<?> guidance, Widget<?> recipe) {
        int graphWidth = bodyWidth * 46 / 100;
        int infoX = graphWidth + 15;
        Widget<?> scope = nativeWidget(process, "critical_runtime_sample_scope");
        Widget<?> graph = nativeWidget(process, "critical_runtime_process");
        ProgressWidget batch = (ProgressWidget) process.getChildren()
            .get(
                process.getChildren()
                    .size() - 1);
        process.pos(0, 0)
            .size(bodyWidth - 5, 89)
            .background(this.card);
        scope.pos(8, 3)
            .size(bodyWidth - 24, 13)
            .background(text(telemetry::scope, () -> tokens.textPrimary, Alignment.CenterLeft));
        graph.pos(9, 18)
            .size(graphWidth, 37);
        nativeWidget(process, "critical_chemical_flow").pos(29, 18)
            .size(graphWidth - 21, 37);
        nativeWidget(process, "critical_runtime_priority").pos(infoX, 18)
            .size(bodyWidth - infoX - 41, 38);
        batch
            .texture(
                V8ControlSurfaces.texture(skin, Surface.PROGRESS_TRACK),
                V8ControlSurfaces.texture(skin, Surface.PROGRESS_FILL),
                20)
            .name("critical_native_batch_progress")
            .pos(bodyWidth - 35, 26)
            .setEnabledIf(w -> telemetry.hasBatch());
        RuntimeDiagramLegend legend = new RuntimeDiagramLegend(skin, "critical_runtime_legend").pos(8, 56)
            .size(bodyWidth - 21, 28)
            .header(() -> tr("ui.terminal.legend.title"));
        legend.routeSummary(() -> {
            telemetry.updateLegend(legend);
            return "";
        });
        process.child(legend);
        guidance.pos(0, 94)
            .size(bodyWidth - 5, 68)
            .background(this.card);
        ((Widget<?>) guidance.getChildren()
            .get(0)).pos(8, 3)
                .size(bodyWidth - 21, 14)
                .background(text(() -> tr("ui.next_action"), () -> tokens.textPrimary, Alignment.CenterLeft));
        nativeWidget(guidance, "critical_runtime_guidance").pos(8, 18)
            .size(bodyWidth - 21, 43);
        // The native chemical recipe is a separate value and appears only on that machine.
        recipe.pos(infoX, 40)
            .size(bodyWidth - infoX - 12, 13);
        process.child(recipe);
    }

    private void configureRuntime(ParentWidget<?> details) {
        details.size(bodyWidth, bodyHeight)
            .background(this.card);
        ((Widget<?>) details.getChildren()
            .get(0)).pos(8, 4)
                .size(bodyWidth - 16, 14)
                .background(text(() -> tr("ui.details.runtime"), () -> tokens.textPrimary, Alignment.CenterLeft));
        nativeWidget(details, "critical_status_summary").pos(6, 24)
            .size(bodyWidth - 12, bodyHeight - 30)
            .setEnabledIf(w -> telemetry.hasRuntime());
        details.child(
            empty("critical_runtime_empty", "empty_runtime", bodyHeight).setEnabledIf(w -> !telemetry.hasRuntime()));
    }

    private void configureInventory(PagedWidget<?> pages) {
        ParentWidget<?> inventory = parent(pages, "critical_page_inventory");
        int inventoryHeight = bodyHeight < 200 ? 75 : 110;
        int contentHeight = inventoryHeight + 109;
        int areaWidth = bodyWidth - (contentHeight > bodyHeight ? 5 : 0);
        int half = (areaWidth - 5) / 2;
        inventory.pos(0, 0)
            .size(areaWidth, contentHeight)
            .setEnabled(true);
        inventoryCard(inventory, 0, 0, half, inventoryHeight);
        inventoryCard(inventory, 1, half + 5, areaWidth - half - 5, inventoryHeight);
        inventory.child(
            empty("critical_inventory_empty", "empty_inventory", inventoryHeight).width(areaWidth)
                .setEnabledIf(w -> !telemetry.hasSample()));

        ParentWidget<?> backpack = parent(inventory, "critical_player_inventory_card");
        backpack.pos(0, inventoryHeight + 5)
            .size(areaWidth, 104)
            .background(this.card);
        ((Widget<?>) backpack.getChildren()
            .get(0)).pos(8, 3)
                .size(areaWidth - 16, 15)
                .background(
                    text(() -> tr("ui.terminal.player_inventory"), () -> tokens.textPrimary, Alignment.CenterLeft));
        nativeWidget(backpack, "critical_inventory_hint").pos(8, 24)
            .size(areaWidth - 188, 72);
        ((Widget<?>) backpack.getChildren()
            .get(2)).name("critical_player_slots")
                .pos(areaWidth - 170, 20);

        ScrollWidget<?> scroll = scroll("critical_inventory_scroll", bodyHeight, contentHeight);
        scroll.child(inventory)
            .setEnabled(false);
        pages.getPages()
            .set(3, scroll);
    }

    private void inventoryCard(ParentWidget<?> inventory, int side, int x, int width, int height) {
        ParentWidget<?> card = parent(inventory, "critical_inventory_card_" + side);
        card.pos(x, 0)
            .size(width, height)
            .background(this.card);
        card.setEnabledIf(w -> telemetry.hasSample());
        ((Widget<?>) card.getChildren()
            .get(0)).pos(8, 3)
                .size(width - 16, 15)
                .background(
                    text(() -> tr(side == 0 ? "input" : "output"), () -> tokens.textPrimary, Alignment.CenterLeft));
        nativeWidget(card, "critical_inventory_" + side).pos(6, 22)
            .size(width - 12, height - 28);
    }

    private void configureActions(ParentWidget<?> bar, StatusFooterDock dock) {
        int buttonWidth = bodyWidth < 380 ? 78 : 104;
        int stride = buttonWidth + 4;
        int start = bodyWidth - 2 * stride - 3;
        detach(bar, nativeWidget(bar, "critical_action_feedback"));
        dock.actionReserveWidth(2 * stride + 5);
        dockButton(bar, dock, "power", start, buttonWidth, false);
        dockButton(bar, dock, "recipe_preview", start + stride, buttonWidth, true);
        dockButton(bar, dock, "ui.sun.cancel_legacy", start + stride, buttonWidth, false);

        bar.pos(6 + start, height - 48)
            .size(2 * stride, 18)
            .setEnabledIf(w -> telemetry.showRouteControls());
        button(bar, "ui.solar.change_route", 0, buttonWidth, false);
        button(bar, "ui.sun.production_pause", 0, buttonWidth, false);
        button(bar, "ui.change_mode", stride, buttonWidth, false);
        button(bar, "ui.sun.extinguish", stride, buttonWidth, false);
    }

    private void dockButton(ParentWidget<?> bar, StatusFooterDock dock, String action, int x, int width,
        boolean recipe) {
        ButtonWidget<?> button = button(bar, action, x, width, recipe).top(2);
        detach(bar, button);
        dock.child(button);
    }

    private ButtonWidget<?> button(ParentWidget<?> bar, String action, int x, int width, boolean recipe) {
        String name = recipe ? "critical_recipe_preview" : "critical_action_" + action;
        ButtonWidget<?> button = (ButtonWidget<?>) nativeWidget(bar, name);
        BooleanSupplier usable = () -> recipe || telemetry.controlAvailable(action);
        return DomainIconButton
            .skinNative(
                skin,
                button,
                () -> telemetry.controlText(action),
                usable,
                null,
                DomainIconButton.KeyTone.STANDARD)
            .pos(x, 1)
            .size(width, 17);
    }

    private EmptyTelemetryState empty(String name, String title, int height) {
        return new EmptyTelemetryState(skin, name).size(bodyWidth, height)
            .title(() -> copy(title))
            .subtitle(() -> copy("empty_help"));
    }

    private ScrollWidget<?> scroll(String name, int height, int contentHeight) {
        VerticalScrollData vertical = new VerticalScrollData(false, 4).cancelScrollEdge(false);
        vertical.texture(scrollbarThumb);
        vertical.setScrollSize(contentHeight);
        vertical.setScrollSpeed(18);
        return new ScrollWidget<>(vertical).name(name)
            .size(bodyWidth, height)
            .showScrollShadows(false);
    }

    private IDrawable text(Supplier<String> value, IntSupplier color, Alignment alignment) {
        return (ctx, x, y, w, h, theme) -> UiBehaviors
            .drawFittedSingleLine(value.get(), x + 2, y, w - 4, h, color.getAsInt(), !tokens.light, alignment);
    }

    public static Widget<?> nativeWidget(Widget<?> root, String name) {
        Widget<?> widget = (Widget<?>) WidgetTree.findFirstWithNameNullable(root, name);
        if (widget == null) throw new IllegalStateException("Missing production widget " + name);
        return widget;
    }

    private static ParentWidget<?> parent(Widget<?> root, String name) {
        return (ParentWidget<?>) nativeWidget(root, name);
    }

    private static void detach(ParentWidget<?> from, Widget<?> widget) {
        if (!from.remove(widget)) throw new IllegalStateException("Cannot move production widget " + widget.getName());
    }

    public static String copy(String suffix) {
        return StatCollector.translateToLocal("gtsr.critical.terminal." + suffix);
    }

    private static String tr(String suffix) {
        return StatCollector.translateToLocal("gtsr.critical." + suffix);
    }
}
