// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui;

import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.ScrollWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widget.WidgetTree;
import com.cleanroommc.modularui.widget.scroll.HorizontalScrollData;
import com.cleanroommc.modularui.widget.scroll.VerticalScrollData;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoButton;

/** Separates production pages from the mineral center header and receipt. */
final class CenterTerminalLayout {

    private static final String[] TABS = { "assembly", "routes", "stats", "calculation" };
    private static final String[] BODIES = { "assembly", "routes", "statistics", "calculation" };

    private CenterTerminalLayout() {}

    public static void mount(ModularPanel panel, UiSkin.Context skin, int width, int height) {
        Widget<?> header = find(panel, "center_terminal_header");
        header.height(46);
        ((Widget<?>) header.getChildren()
            .get(2)).width(156);
        int each = (width - 32) / TABS.length;
        for (int i = 0; i < TABS.length; i++) {
            find(header, "center_graph_page_" + TABS[i]).pos(6 + i * each, 25)
                .size(each - 2, 17);
        }
        Widget<?> presets = find(header, "center_graph_header_presets");
        presets.right(50)
            .top(4)
            .size(102, 16);
        find(header, "center_graph_exit").right(4)
            .top(4)
            .size(42, 16);
        int[] tierOrder = { 0, 1, 4, 5, 2, 3 };
        for (int i = 0; i < tierOrder.length; i++) {
            find(header, "tier_" + tierOrder[i]).right(160 + (tierOrder.length - 1 - i) * 24);
        }
        find(header, "current_tower_tier").right(160);

        int visibleWidth = width - 12;
        int visibleHeight = height - 73;
        int bodyWidth = Math.max(visibleWidth, 515);
        int bodyHeight = Math.max(visibleHeight, 320);
        ParentWidget<?> body = new ParentWidget<>().name("center_pages")
            .pos(0, 0)
            .size(bodyWidth, bodyHeight);
        for (String page : BODIES) {
            Widget<?> widget = find(panel, "center_" + page);
            if (!panel.remove(widget)) throw new IllegalStateException("Could not move Center page " + page);
            body.child(
                widget.left(0)
                    .right(0)
                    .top(0)
                    .bottom(0));
        }
        VerticalScrollData vertical = new VerticalScrollData(false, 4).cancelScrollEdge(false);
        vertical.setScrollSize(bodyHeight > visibleHeight ? bodyHeight : 0);
        ScrollWidget<?> viewport = new ScrollWidget<>(vertical).name("center_pages_viewport")
            .left(5)
            .right(5)
            .top(53)
            .bottom(20)
            .child(body);
        HorizontalScrollData horizontal = new HorizontalScrollData(false, 4);
        horizontal.setScrollSize(bodyWidth > visibleWidth ? bodyWidth : 0);
        viewport.getScrollArea()
            .setScrollDataX(horizontal);
        panel.child(viewport);
        if (bodyHeight > visibleHeight) {
            jump(panel, skin, "top", "arrow_up", 64, () -> vertical.scrollTo(viewport.getScrollArea(), 0));
            jump(
                panel,
                skin,
                "bottom",
                "arrow_down",
                44,
                () -> vertical.scrollTo(viewport.getScrollArea(), bodyHeight));
            find(panel, "center_terminal_receipt").right(87);
        }
        if (bodyWidth > visibleWidth) {
            jump(panel, skin, "left", "arrow_left", 24, () -> horizontal.scrollTo(viewport.getScrollArea(), 0));
            jump(
                panel,
                skin,
                "right",
                "arrow_right",
                4,
                () -> horizontal.scrollTo(viewport.getScrollArea(), bodyWidth));
            find(panel, "center_terminal_receipt").right(87);
        }
    }

    private static void jump(ModularPanel panel, UiSkin.Context skin, String name, String icon, int right,
        Runnable run) {
        panel.child(
            new MiaoButton(skin).name("center_jump_" + name)
                .variant(MiaoButton.Variant.ICON)
                .icon(icon)
                .action(run)
                .right(right)
                .bottom(4)
                .size(17, 14));
    }

    private static Widget<?> find(Widget<?> root, String name) {
        Widget<?> result = (Widget<?>) WidgetTree.findFirstWithNameNullable(root, name);
        if (result == null) throw new IllegalStateException("Missing production widget " + name);
        return result;
    }
}
