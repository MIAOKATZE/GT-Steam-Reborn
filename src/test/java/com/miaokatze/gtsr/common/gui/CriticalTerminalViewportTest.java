// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.cleanroommc.modularui.theme.WidgetTheme;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.ScrollWidget;
import com.cleanroommc.modularui.widget.scroll.ScrollArea;

class CriticalTerminalViewportTest {

    @Test
    void toolbarAndFooterAreReachableInsideTheClampedScreen() {
        for (int width : new int[] { 308, 344, 368 }) {
            for (int height : new int[] { 188, 220, 228 }) {
                ParentWidget<?> panel = new ParentWidget<>();
                panel.getArea().width = width;
                panel.getArea().height = height;
                ParentWidget<?> canvas = new ParentWidget<>().pos(0, 0)
                    .size(368, 228);
                ScrollWidget<?> viewport = CriticalTerminalPanel.viewport(canvas, 368, 228, width, height);
                ScrollArea area = viewport.getScrollArea();
                area.applyWidgetTheme(WidgetTheme.whiteTextShadow(4, 4, null));
                viewport.resizer()
                    .initialize(panel.resizer(), panel.resizer());
                viewport.resizer()
                    .resize(false);
                viewport.postResize();
                assertEquals(width, area.width);
                assertEquals(height, area.height);
                area.getScrollX()
                    .scrollTo(area, Integer.MAX_VALUE);
                area.getScrollY()
                    .scrollTo(area, Integer.MAX_VALUE);
                assertTrue(viewport.getScrollX() + width >= 368);
                assertTrue(viewport.getScrollY() + height >= 228);
            }
        }
    }
}
