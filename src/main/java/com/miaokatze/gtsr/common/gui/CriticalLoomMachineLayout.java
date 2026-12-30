// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import java.util.function.Supplier;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.TreeUtil;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoCard;

/** Moves the original GT status, actions and inventory into V7 cards before sync values are collected. */
public final class CriticalLoomMachineLayout {

    private CriticalLoomMachineLayout() {}

    public static void mount(ModularPanel panel, UiSkin.Context skin, int viewportWidth, int viewportHeight,
        Supplier<String> title, String inventoryTitle) {
        Flow main = widget(panel, "loom-machine-column", Flow.class);
        Flow terminalRow = (Flow) main.getChildren()
            .get(0);
        ParentWidget<?> terminal = widget(main, "loom-machine-terminal", ParentWidget.class);
        Widget<?> feed = widget(terminal, "loom-machine-feed", Widget.class);
        Flow toolbar = widget(main, "loom-machine-toolbar", Flow.class);
        Flow inventory = widget(main, "loom-machine-inventory", Flow.class);
        Flow originalActions = widget(inventory, "loom-machine-actions", Flow.class);
        Widget<?>[] actions = { (Widget<?>) originalActions.getChildren()
            .get(0),
            (Widget<?>) originalActions.getChildren()
                .get(1),
            (Widget<?>) originalActions.getChildren()
                .get(2) };
        Widget<?> muffler = (Widget<?>) TreeUtil.findFirst(main, child -> child.isName("loom-machine-muffler"));
        if (!terminalRow.remove(terminal) || !main.remove(toolbar)
            || !main.remove(inventory)
            || !inventory.remove(originalActions)
            || !panel.remove(main)) {
            throw new IllegalStateException("The native loom controls could not be moved");
        }
        for (Widget<?> action : actions) if (!originalActions.remove(action)) {
            throw new IllegalStateException("The native loom action row changed");
        }
        if (muffler != null) main.remove(muffler);

        boolean narrow = viewportWidth < 440;
        int width = Math.min(450, viewportWidth - 12);
        int height = Math.min(narrow ? 200 : 183, viewportHeight - 12);
        int inventoryWidth = narrow ? 198 : 220;
        int statusWidth = width - inventoryWidth - 12;
        panel.size(width, height)
            .center();

        MiaoCard status = new MiaoCard(skin).name("loom-machine-status-card")
            .title(title)
            .pos(4, 4)
            .size(statusWidth, height - 8);
        place(terminal, 4, 19, statusWidth - 8, height - 31);
        terminal.padding(2);
        place(feed, 1, 1, statusWidth - 14, height - 37);
        status.child(terminal);

        MiaoCard storage = new MiaoCard(skin).name("loom-machine-inventory-card")
            .title(inventoryTitle)
            .pos(statusWidth + 8, 4)
            .size(inventoryWidth, height - 8);
        place(toolbar, 5, 19, inventoryWidth - 10, 18);
        place(inventory, (inventoryWidth - 170) / 2, 40, 170, 76);
        storage.child(toolbar)
            .child(inventory);

        IKey construction = IKey.lang("gtsr.critical.tab.construction");
        actions[2].overlay(construction)
            .hoverOverlay(construction);
        place(actions[0], 5, 123, 18, 18);
        place(actions[1], 28, 123, 18, 18);
        place(actions[2], 51, 123, inventoryWidth - 56, 18);
        for (Widget<?> action : actions) storage.child(action);
        if (muffler != null) {
            place(muffler, inventoryWidth - 20, 2, 15, 15);
            storage.child(muffler);
        }
        panel.child(status)
            .child(storage);
    }

    private static <T> T widget(IWidget parent, String name, Class<T> type) {
        IWidget result = TreeUtil.findFirst(parent, child -> child.isName(name));
        if (!type.isInstance(result)) throw new IllegalStateException("Missing native loom widget " + name);
        return type.cast(result);
    }

    private static void place(Widget<?> widget, int x, int y, int width, int height) {
        widget.resizer()
            .resetPosition();
        widget.pos(x, y)
            .size(width, height);
    }
}
