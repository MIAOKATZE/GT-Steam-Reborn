// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.gui.mui2.lore;

import java.util.List;
import java.util.function.Supplier;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoButton;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoScrollList;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoTextField;

/** The same search, directory, status and action order as the production navigator. */
final class NavigatorLayout {

    public interface Session {

        String query();

        void search(String query);

        List<String> results();

        String name(String id);

        boolean isSelected(String id);

        void select(String id);

        boolean canLocate();

        void locate();

        String status();

        String selectedName();

        void close();
    }

    private NavigatorLayout() {}

    public static Runnable attach(ModularPanel panel, UiSkin.Context skin, Session session, int width,
        int maximumHeight) {
        MiaoScrollList directory = new MiaoScrollList(skin);
        directory.name("navigator.directory")
            .pos(10, 51)
            .width(width - 20);
        ParentWidget<?> rows = new ParentWidget<>().pos(0, 0)
            .width(width - 24);
        directory.addRow(rows);
        int[] resultCount = new int[1];
        Runnable refresh = () -> resultCount[0] = refresh(panel, directory, rows, skin, session, width, maximumHeight);
        MiaoTextField search = new MiaoTextField(skin, session.query(), "", null);
        search.value(new StringValue.Dynamic(session::query, query -> {
            if (session.query()
                .equals(query)) return;
            session.search(query);
        }))
            .name("navigator.search")
            .pos(10, 29)
            .size(width - 141, 18)
            .setFocusOnGuiOpen(true)
            .setMaxLength(64);
        panel.child(
            key("title").asWidget()
                .name("navigator.title")
                .pos(10, 6)
                .size(width - 100, 18)
                .textAlign(Alignment.CenterLeft));
        panel.child(
            button(skin, "close", () -> key("close").getFormatted(), session::close).right(10)
                .top(6)
                .size(57, 17));
        panel.child(search)
            .child(directory);
        panel.child(
            IKey.dynamic(
                () -> IKey
                    .lang(
                        resultCount[0] == 1 ? "gtsr.navigator.result_count.single" : "gtsr.navigator.result_count",
                        resultCount[0])
                    .getFormatted())
                .asWidget()
                .name("navigator.count")
                .right(64)
                .top(29)
                .size(62, 18)
                .textAlign(Alignment.CenterRight));
        panel.child(
            button(skin, "previous", () -> "↑", () -> scroll(directory, -1)).right(35)
                .top(29)
                .size(22, 18));
        panel.child(
            button(skin, "next", () -> "↓", () -> scroll(directory, 1)).right(10)
                .top(29)
                .size(22, 18));
        panel.child(
            IKey.dynamic(session::status)
                .asWidget()
                .name("navigator.status")
                .left(11)
                .bottom(29)
                .size(width - 22, 14)
                .textAlign(Alignment.CenterLeft));
        panel.child(
            IKey.dynamic(session::selectedName)
                .asWidget()
                .name("navigator.selected")
                .left(11)
                .bottom(8)
                .size(width - 142, 18)
                .textAlign(Alignment.CenterLeft));
        panel.child(
            button(skin, "query", () -> key("query").getFormatted(), session::locate)
                .variant(MiaoButton.Variant.PRIMARY)
                .availableIf(session::canLocate)
                .right(10)
                .bottom(8)
                .size(116, 18));
        refresh.run();
        return refresh;
    }

    private static int refresh(ModularPanel panel, MiaoScrollList directory, ParentWidget<?> rows, UiSkin.Context skin,
        Session session, int width, int maximumHeight) {
        rows.removeAll();
        List<String> results = session.results();
        int columns = width >= 400 ? 2 : 1;
        int rowHeight = 21;
        int contentHeight = 6 + rowHeight * Math.max(1, (results.size() + columns - 1) / columns);
        int directoryHeight = Math.max(1, Math.min(contentHeight, maximumHeight - 101));
        rows.height(contentHeight);
        directory.height(directoryHeight);
        panel.height(directoryHeight + 101);
        if (results.isEmpty()) {
            rows.child(
                key("no_match").asWidget()
                    .name("navigator.no-match")
                    .pos(5, 3)
                    .size(width - 36, 20)
                    .textAlign(Alignment.CenterLeft));
        } else {
            int columnWidth = (width - 32) / columns;
            for (int index = 0; index < results.size(); index++) {
                String id = results.get(index);
                int y = 3 + index / columns * rowHeight;
                int x = 4 + index % columns * columnWidth;
                MiaoButton row = button(skin, "entry." + id, () -> session.name(id), () -> session.select(id))
                    .variant(MiaoButton.Variant.ROW)
                    .selectedIf(() -> session.isSelected(id))
                    .pos(x, y)
                    .size(columnWidth - 2, 19)
                    .addTooltipLine(IKey.dynamic(() -> session.name(id)));
                rows.child(row);
            }
        }
        if (directory.isValid()) directory.getScrollArea()
            .getScrollY()
            .scrollTo(directory.getScrollArea(), 0);
        if (panel.isValid()) panel.scheduleResize();
        return results.size();
    }

    private static void scroll(MiaoScrollList directory, int direction) {
        int page = Math.max(12, directory.getArea().height - 12);
        directory.getScrollArea()
            .getScrollY()
            .scrollTo(directory.getScrollArea(), directory.getScrollY() + direction * page);
    }

    private static MiaoButton button(UiSkin.Context skin, String id, Supplier<String> label, Runnable action) {
        return new MiaoButton(skin).name("navigator." + id)
            .label(label)
            .action(action);
    }

    public static IKey key(String suffix) {
        return IKey.lang("gtsr.navigator." + suffix);
    }
}
