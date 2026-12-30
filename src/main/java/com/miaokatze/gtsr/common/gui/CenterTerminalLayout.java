// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.ScrollWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widget.WidgetTree;
import com.cleanroommc.modularui.widget.scroll.HorizontalScrollData;
import com.cleanroommc.modularui.widget.scroll.VerticalScrollData;
import com.cleanroommc.modularui.widget.sizer.Area;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoButton;

/**
 * Separates production pages from the mineral center header and receipt, and provides pure-Java
 * widget-local mouse coordinate & hit-testing helpers immune to MUI2 tooltip coordinate drift.
 */
public final class CenterTerminalLayout {

    private static final String[] TABS = { "assembly", "routes", "stats", "calculation" };
    private static final String[] BODIES = { "assembly", "routes", "statistics", "calculation" };

    private CenterTerminalLayout() {}

    /**
     * Pure-Java widget-local coordinate transform {@code absMouse - areaOrigin} with strict
     * {@code [0, areaSize)} bounds checking. Returns {@code -1} when out of bounds or invalid.
     */
    public static int localCoord(int absMouse, int areaOrigin, int areaSize) {
        if (areaSize <= 0) return -1;
        long delta = (long) absMouse - (long) areaOrigin;
        return delta >= 0L && delta < areaSize ? (int) delta : -1;
    }

    /**
     * Pure-Java list row hit-test. Rejects negative/out-of-bounds coordinates so false row-0 hover is impossible.
     */
    public static int hitRow(int localY, int headerOffset, int rowHeight, int firstRow, int totalRows, int areaHeight) {
        if (localY < 0 || localY < headerOffset
            || localY >= areaHeight
            || rowHeight <= 0
            || firstRow < 0
            || totalRows <= 0) {
            return -1;
        }
        int row = firstRow + (localY - headerOffset) / rowHeight;
        return row >= 0 && row < totalRows ? row : -1;
    }

    /**
     * Pure-Java 2D grid cell hit-test. Rejects negative/out-of-bounds coordinates so false cell-0 hover is impossible.
     */
    public static int hitGrid(int localX, int localY, int originX, int originY, int cellWidth, int cellHeight, int cols,
        int visibleRows, int firstRow, int totalItems) {
        if (localX < 0 || localY < 0
            || cellWidth <= 0
            || cellHeight <= 0
            || cols <= 0
            || visibleRows <= 0
            || firstRow < 0
            || totalItems <= 0) {
            return -1;
        }
        int rx = localX - originX;
        int ry = localY - originY;
        if (rx < 0 || ry < 0) return -1;
        int col = rx / cellWidth;
        int row = ry / cellHeight;
        if (col >= cols || row >= visibleRows) return -1;
        int index = (firstRow + row) * cols + col;
        return index >= 0 && index < totalItems ? index : -1;
    }

    /** Widget-local mouse X using MUI2 absolute coordinates ({@code getAbsMouseX() - area.x}), or {@code -1}. */
    static int localMouseX(ModularGuiContext context, Area area) {
        return context == null || area == null ? -1 : localCoord(context.getAbsMouseX(), area.x, area.width);
    }

    /** Widget-local mouse Y using MUI2 absolute coordinates ({@code getAbsMouseY() - area.y}), or {@code -1}. */
    static int localMouseY(ModularGuiContext context, Area area) {
        return context == null || area == null ? -1 : localCoord(context.getAbsMouseY(), area.y, area.height);
    }

    /** Draws a compact 4px vertical scrollbar when {@code totalRows > visibleRows}. */
    static void drawScrollbar(int x, int y, int height, int firstRow, int visibleRows, int totalRows) {
        if (height <= 4 || visibleRows <= 0 || totalRows <= visibleRows) return;
        GuiDraw.drawRect(x, y, 4, height, 0xFF1B2329);
        int thumbHeight = Math.max(8, Math.round((float) height * visibleRows / totalRows));
        int maxScroll = Math.max(1, totalRows - visibleRows);
        int clamped = Math.max(0, Math.min(maxScroll, firstRow));
        int thumbY = y + Math.round((float) (height - thumbHeight) * clamped / maxScroll);
        GuiDraw.drawRect(x + 1, thumbY, 2, thumbHeight, 0xFF8AA4AD);
    }

    public static void mount(ModularPanel panel, UiSkin.Context skin, int width, int height) {
        Widget<?> header = find(panel, "center_terminal_header");
        header.height(46);
        Widget<?> brand = findNullable(header, "center_terminal_brand");
        if (brand != null) brand.width(120);
        Widget<?> statusPill = findNullable(header, "center_idle_status_pill");
        if (statusPill != null) statusPill.left(136)
            .top(4)
            .size(92, 15);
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
        Widget<?> result = findNullable(root, name);
        if (result == null) throw new IllegalStateException("Missing production widget " + name);
        return result;
    }

    private static Widget<?> findNullable(Widget<?> root, String name) {
        return (Widget<?>) WidgetTree.findFirstWithNameNullable(root, name);
    }
}
