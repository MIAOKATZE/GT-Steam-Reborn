// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui.mui2.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

import com.cleanroommc.modularui.theme.WidgetTheme;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.scroll.ScrollArea;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoScrollList;

class HubDirectoryScrollPropertyTest {

    @Example
    void firstSnapshotMakesTheFifthRowReachableWithoutResizingTheWindow() {
        MiaoScrollList list = directory(43, 201);
        ScrollArea area = list.getScrollArea();
        show(list, 0);
        assertFalse(list.isEnabled());
        show(list, 5);
        assertTrue(list.isEnabled());
        assertTrue(area.mouseScroll(10, 10, -1, false));
        assertTrue(area.mouseClicked(317, 2));
        area.drag(317, 200);
        area.mouseReleased(317, 200);
        assertEquals(30, list.getScrollY());
        show(list, 4);
        assertEquals(0, list.getScrollY());
        assertFalse(area.mouseScroll(10, 10, -1, false));
    }

    @Property
    void filteringOrPagingClampsTheOffsetToTheLastEnabledRow(@ForAll boolean compact,
        @ForAll @IntRange(min = 1, max = 32) int count) {
        int height = compact ? 56 : 43;
        int viewport = compact ? 125 : 201;
        MiaoScrollList list = directory(height, viewport);
        ScrollArea area = list.getScrollArea();
        show(list, HubTerminalViewState.PAGE_SIZE);
        area.getScrollY()
            .scrollTo(area, Integer.MAX_VALUE);
        show(list, count);
        int bottom = (count - 1) * (height + 3) + height;
        assertEquals(Math.max(0, bottom + 4 - viewport), list.getScrollY());
        assertEquals(bottom + 4 > viewport, area.isScrollBarYActive());
    }

    private static MiaoScrollList directory(int height, int viewport) {
        MiaoScrollList list = new MiaoScrollList(null);
        list.getArea().width = 318;
        list.getArea().height = viewport;
        list.getScrollArea()
            .applyWidgetTheme(WidgetTheme.whiteTextShadow(4, 4, null));
        for (int i = 0; i < HubTerminalViewState.PAGE_SIZE; i++) {
            ParentWidget<?> row = new ParentWidget<>().pos(0, i * (height + 3))
                .size(306, height);
            list.addRow(row);
            row.resizer()
                .initialize(list.resizer(), list.resizer());
            row.resizer()
                .initResizing(false);
            row.resizer()
                .resize(false);
        }
        return list;
    }

    private static void show(MiaoScrollList list, int count) {
        list.resizer()
            .onResized();
        HubWorkspace.showRows(list, count);
        assertTrue(list.requiresResize());
        list.postResize();
    }
}
