// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui;

import java.util.Arrays;

import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.ScrollWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widget.WidgetTree;
import com.cleanroommc.modularui.widget.scroll.ScrollArea;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoButton;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoFolderTabs;

import codegt.mui2.v7.modules.V8ControlSurfaces;
import codegt.mui2.v7.modules.V8ControlSurfaces.Surface;

/** Pins the production page selection above the existing scrollable terminal content. */
final class CriticalLoomTerminalLayout {

    private static final String[] LOOM_TABS = { "ui.terminal.tab.progress", "ui.terminal.tab.materials",
        "ui.terminal.tab.engineering", "tab.inventory" };
    private static final String[] CONTROLLER_TABS = { "ui.terminal.tab.overview", "ui.terminal.tab.runtime",
        "tab.inventory" };
    private static final int MAX_PANEL_WIDTH = 485;
    private static final int WIDE_CONTENT_HEIGHT = 330;
    static final int NARROW_CONTENT_HEIGHT = 350;

    private CriticalLoomTerminalLayout() {}

    static int contentHeight(int viewportWidth) {
        return viewportWidth - 12 < MAX_PANEL_WIDTH ? NARROW_CONTENT_HEIGHT : WIDE_CONTENT_HEIGHT;
    }

    public static void mount(ModularPanel panel, UiSkin.Context skin, boolean loom, int viewportWidth,
        int viewportHeight) {
        PagedWidget<?> pages = (PagedWidget<?>) WidgetTree.findFirstWithNameNullable(panel, "critical_pages");
        ParentWidget<?> navigation = (ParentWidget<?>) WidgetTree
            .findFirstWithNameNullable(panel, "critical_navigation");
        ScrollWidget<?> viewport = (ScrollWidget<?>) WidgetTree
            .findFirstWithNameNullable(panel, "critical_terminal_viewport");
        if (pages == null || navigation == null
            || viewport == null
            || viewport.getChildren()
                .size() != 1
            || panel.getChildren()
                .size() != 1) {
            throw new IllegalStateException("The production Critical layout changed");
        }
        Flow content = (Flow) viewport.getChildren()
            .get(0);
        ParentWidget<?> previousRoot = (ParentWidget<?>) panel.getChildren()
            .get(0);
        if (!content.remove(navigation) || !previousRoot.remove(viewport)) {
            throw new IllegalStateException("Could not move Critical viewport content");
        }
        int width = Math.min(MAX_PANEL_WIDTH, viewportWidth - 12);
        int height = Math.min(356, viewportHeight - 4);
        int[] pageIndices = loom ? new int[] { 0, 1, 2, 3 } : new int[] { 0, 1, 3 };
        String[] labels = loom ? LOOM_TABS : CONTROLLER_TABS;
        String prefix = loom ? "critical_tab_" : "critical_main_tab_";
        MiaoFolderTabs folder = new MiaoFolderTabs(
            skin,
            () -> pageIndex(pages, pageIndices),
            i -> pages.setPage(pageIndices[i])).name("critical_navigation")
                .pos(5, 4)
                .size(width - 10, 17);
        for (int i = 0; i < labels.length; i++) {
            String key = "gtsr.critical." + labels[i];
            folder.addTab(prefix + pageIndices[i], () -> StatCollector.translateToLocal(key), null);
        }
        boolean narrow = width < MAX_PANEL_WIDTH;
        if (narrow) fitControls(content, width - 27, loom);
        viewport.pos(5, 22)
            .size(width - 10, height - (narrow ? 44 : 26))
            .background(V8ControlSurfaces.texture(skin, Surface.INSET));
        panel.removeAll();
        panel.size(width, height)
            .child(viewport)
            .child(folder);
        if (narrow) {
            ScrollArea area = viewport.getScrollArea();
            panel.child(
                new MiaoButton(skin).name("critical_body_left")
                    .variant(MiaoButton.Variant.ICON)
                    .icon("arrow_left")
                    .action(
                        () -> area.getScrollX()
                            .scrollTo(area, 0))
                    .pos(width - 84, height - 19)
                    .size(17, 15));
            panel.child(
                new MiaoButton(skin).name("critical_body_right")
                    .variant(MiaoButton.Variant.ICON)
                    .icon("arrow_right")
                    .action(
                        () -> area.getScrollX()
                            .scrollTo(area, 475))
                    .pos(width - 64, height - 19)
                    .size(17, 15));
            panel.child(
                new MiaoButton(skin).name("critical_body_start")
                    .variant(MiaoButton.Variant.ICON)
                    .icon("arrow_up")
                    .action(
                        () -> area.getScrollY()
                            .scrollTo(area, 0))
                    .pos(width - 44, height - 19)
                    .size(17, 15));
            panel.child(
                new MiaoButton(skin).name("critical_body_end")
                    .variant(MiaoButton.Variant.ICON)
                    .icon("arrow_down")
                    .action(
                        () -> area.getScrollY()
                            .scrollTo(area, NARROW_CONTENT_HEIGHT))
                    .pos(width - 24, height - 19)
                    .size(17, 15));
        }
    }

    private static void fitControls(Flow content, int width, boolean loom) {
        content.crossAxisAlignment(Alignment.CrossAxis.START);
        Widget<?> header = widget(content, "critical_status_header");
        header.width(width);
        widget(header, "critical_terminal_title").width(width - 99);
        widget(header, "critical_status_detail").width(width - 11);
        widget(header, "critical_access_state").pos(width - 89, 3);

        Widget<?> bar = widget(content, "critical_action_bar");
        bar.size(width, 50);
        int split = (width - 12) / 2;
        widget(bar, "critical_action_power").pos(4, 2)
            .width(split);
        if (loom) {
            widget(bar, "critical_action_build").pos(split + 8, 2)
                .width(split);
            widget(bar, "critical_action_repair").pos(4, 21)
                .width(split);
            widget(bar, "critical_action_dismantle").pos(split + 8, 21)
                .width(split);
        } else {
            widget(bar, "critical_action_ui.solar.change_route").pos(split + 8, 2)
                .width(split);
            widget(bar, "critical_action_ui.sun.production_pause").pos(split + 8, 2)
                .width(split);
            widget(bar, "critical_action_ui.change_mode").pos(4, 21)
                .width(split);
            widget(bar, "critical_action_ui.sun.extinguish").pos(4, 21)
                .width(split);
            widget(bar, "critical_recipe_preview").pos(split + 8, 21)
                .width(split);
            widget(bar, "critical_action_ui.sun.cancel_legacy").pos(split + 8, 21)
                .width(split);
        }
        widget(bar, "critical_action_feedback").pos(4, 39)
            .width(width - 8);
    }

    private static Widget<?> widget(Widget<?> root, String name) {
        Widget<?> widget = (Widget<?>) WidgetTree.findFirstWithNameNullable(root, name);
        if (widget == null) throw new IllegalStateException("Missing production widget " + name);
        return widget;
    }

    private static int pageIndex(PagedWidget<?> pages, int[] indices) {
        int index = Arrays.binarySearch(indices, pages.getCurrentPageIndex());
        return Math.max(0, index);
    }
}
