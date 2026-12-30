// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.terminal;

import java.util.List;

import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoButton;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoBadge;
import com.miaokatze.miaoui.widget.MiaoDisplay.StatusTone;

/** A six-row history page driven by the host's authoritative rows and action callbacks. */
final class HistoryLayout {

    private static final int PAGE_SIZE = 6;
    private static final int ROW_TOP = 34;
    private static final int ROW_HEIGHT = 24;
    private static final String TRANSLATION = "gtsr.terminal.history.";

    public static final class Entry {

        private final int index;
        private final String nameKey;
        private final String location;
        private final String status;

        public Entry(int index, String nameKey, String location, String status) {
            this.index = index;
            this.nameKey = nameKey;
            this.location = location;
            this.status = status;
        }
    }

    public interface Session {

        List<Entry> visibleEntries();

        String receipt();

        void open(int index);

        void removeEntry(int index);
    }

    private final ModularPanel panel;
    private final Session session;
    private final int width;
    private final ParentWidget<?>[] rows = new ParentWidget<?>[PAGE_SIZE];
    private final ParentWidget<?> pager;
    private final TextWidget<?> empty;
    private final TextWidget<?> receipt;
    private List<Entry> entries;
    private int page;

    public HistoryLayout(ModularPanel panel, UiSkin.Context skin, Session session, int width, int bodyText,
        int mutedText, int accentText) {
        this.panel = panel;
        this.session = session;
        this.width = width;
        int bodyWidth = width - 20;

        panel.child(
            text("history.title", IKey.dynamic(() -> "§l" + key("title").getFormatted())).pos(10, 7)
                .size(bodyWidth - 100, 14));
        panel.child(
            text("history.hint", key("hint")).color(mutedText)
                .pos(10, 22)
                .size(bodyWidth, 10)
                .scale(0.85f));
        empty = text("history.empty", key("empty")).pos(10, ROW_TOP)
            .size(bodyWidth, 17)
            .scale(0.85f);
        panel.child(empty);

        for (int row = 0; row < PAGE_SIZE; row++) {
            rows[row] = createRow(skin, row, bodyWidth, bodyText, mutedText);
            panel.child(rows[row]);
        }

        int pagerWidth = 89;
        int arrowWidth = 22;
        pager = new ParentWidget<>().pos(width - 99, 5)
            .size(pagerWidth, 17)
            .child(
                new MiaoButton(skin).name("history.previous")
                    .size(arrowWidth, 17)
                    .label("<")
                    .availableIf(() -> page > 0)
                    .action(() -> changePage(-1)))
            .child(
                text("history.page", IKey.dynamic(() -> (page + 1) + " / " + pages())).pos(arrowWidth + 2, 0)
                    .size(pagerWidth - 2 * arrowWidth - 4, 17)
                    .textAlign(Alignment.Center))
            .child(
                new MiaoButton(skin).name("history.next")
                    .size(arrowWidth, 17)
                    .right(0)
                    .label(">")
                    .availableIf(() -> page + 1 < pages())
                    .action(() -> changePage(1)));
        panel.child(pager);
        receipt = text("history.receipt", IKey.dynamicKey(() -> key(session.receipt()))).color(accentText)
            .size(bodyWidth, 11)
            .scale(0.85f);
        panel.child(receipt);
        refresh();
    }

    private ParentWidget<?> createRow(UiSkin.Context skin, int row, int bodyWidth, int bodyText, int mutedText) {
        int openWidth = bodyWidth - 32;
        int badgeWidth = width >= 390 ? 124 : 100;
        int textWidth = openWidth - badgeWidth - 14;
        IKey name = IKey.dynamic(() -> entryText(row, false));
        IKey info = IKey.dynamic(() -> entryText(row, true));
        IKey fullStatus = IKey.dynamic(() -> {
            Entry entry = visible(row);
            return entry == null ? "" : key("status." + entry.status).getFormatted();
        });
        MiaoBadge badge = new MiaoBadge(skin, () -> {
            Entry entry = visible(row);
            return entry == null ? "" : key("chip." + entry.status).getFormatted();
        }, () -> {
            Entry entry = visible(row);
            if (entry == null) return StatusTone.INFO;
            switch (entry.status) {
                case "ready":
                    return StatusTone.ONLINE;
                case "replaced":
                case "denied":
                    return StatusTone.ERROR;
                default:
                    return StatusTone.WARN;
            }
        });
        badge.name("history.status." + row)
            .right(4)
            .top(4)
            .size(badgeWidth, 14)
            .addTooltipLine(fullStatus)
            .tooltipAutoUpdate(true);
        ParentWidget<?> labels = new ParentWidget<>().size(openWidth, 22)
            .child(
                text("history.name." + row, name).color(bodyText)
                    .pos(5, 1)
                    .size(textWidth, 10))
            .child(
                text("history.info." + row, info).color(mutedText)
                    .pos(5, 11)
                    .size(textWidth, 10));
        labels.child(badge);
        MiaoButton open = new MiaoButton(skin).variant(MiaoButton.Variant.ROW)
            .name("machine_history_row_" + row)
            .size(openWidth, 22)
            .action(() -> request(row, false))
            .child(labels)
            .addTooltipLine(name)
            .addTooltipLine(info)
            .addTooltipLine(fullStatus)
            .tooltipAutoUpdate(true);
        MiaoButton remove = new MiaoButton(skin).name("machine_history_delete_" + row)
            .right(0)
            .top(0)
            .size(26, 22)
            .label(
                IKey.lang(TRANSLATION + "remove.short")
                    .getFormatted())
            .action(() -> request(row, true))
            .addTooltipLine(key("delete"));
        return new ParentWidget<>().pos(10, ROW_TOP + row * ROW_HEIGHT)
            .size(bodyWidth, 22)
            .child(open)
            .child(remove);
    }

    /** Reflow from the host snapshot after a synchronized status or visible-entry change. */
    public void refresh() {
        entries = session.visibleEntries();
        page = Math.min(page, pages() - 1);
        int rowsOnPage = Math.min(PAGE_SIZE, entries.size() - page * PAGE_SIZE);
        for (int row = 0; row < PAGE_SIZE; row++) rows[row].setEnabled(row < rowsOnPage);
        empty.setEnabled(rowsOnPage == 0);
        int footer = ROW_TOP + Math.max(1, rowsOnPage) * ROW_HEIGHT + 1;
        receipt.pos(10, footer + 2);
        panel.height(footer + 19);
        if (panel.isValid()) panel.scheduleResize();
    }

    public int page() {
        return page + 1;
    }

    void restorePage(int number) {
        if (number == page + 1) return;
        page = Math.max(0, Math.min(number - 1, pages() - 1));
        refresh();
    }

    private int pages() {
        return Math.max(1, (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    private void changePage(int step) {
        page = Math.max(0, Math.min(page + step, pages() - 1));
        refresh();
    }

    private void request(int row, boolean remove) {
        Entry entry = visible(row);
        if (entry == null) return;
        if (remove) session.removeEntry(entry.index);
        else session.open(entry.index);
        refresh();
    }

    private Entry visible(int row) {
        int index = page * PAGE_SIZE + row;
        return entries != null && index < entries.size() ? entries.get(index) : null;
    }

    private String entryText(int row, boolean details) {
        Entry entry = visible(row);
        if (entry == null) return "";
        return details ? entry.location : StatCollector.translateToLocal(entry.nameKey);
    }

    private static TextWidget<?> text(String name, IKey key) {
        return key.asWidget()
            .name(name)
            .textAlign(Alignment.CenterLeft);
    }

    private static IKey key(String name) {
        return IKey.lang(TRANSLATION + name);
    }
}
