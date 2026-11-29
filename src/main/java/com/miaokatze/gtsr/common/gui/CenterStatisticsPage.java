// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Builds the terminal ledger page and controls its visible rows. */
public final class CenterStatisticsPage<S, T> {

    public static final int AUTO = -1;
    public static final String SEARCH_KEY = "ledger_search";
    public static final int SEARCH_LENGTH = 64;

    public static final class Position {

        public final int left, right, top, bottom, width, height;

        Position(int left, int right, int top, int bottom, int width, int height) {
            this.left = left;
            this.right = right;
            this.top = top;
            this.bottom = bottom;
            this.width = width;
            this.height = height;
        }
    }

    public static final class Row<T> {

        public final T item;
        public final String name, registryName;
        private final long[] amounts;

        public Row(T item, String name, String registryName, long[] amounts) {
            this.item = item;
            this.name = name;
            this.registryName = registryName;
            this.amounts = amounts;
        }
    }

    public static final class Viewport {

        public final int column, first, total;

        Viewport(int column, int first, int total) {
            this.column = column;
            this.first = first;
            this.total = total;
        }
    }

    public interface Source<S, T> {

        S snapshot();

        int size(S snapshot);

        Row<T> row(S snapshot, int index);
    }

    public interface View {

        void label(String key, Position at);

        void button(String key, String caption, Runnable action, Position at);

        void search(String hint, Position at);

        void ledger(Position at);
    }

    public interface Painter<T> {

        void header(int width, int height);

        void stripe(int y, int width, int height);

        void item(T stack, int x, int y, int size);

        void text(String value, int x, int y, int width, int height, boolean active);
    }

    private final Source<S, T> source;
    private final Function<String, String> translate;
    private final Runnable reset;
    private List<Row<T>> rows = Collections.emptyList();
    private S seen;
    private String query;
    private int first, column = -1, filtered = -2;
    private boolean resetArmed;

    public CenterStatisticsPage(Source<S, T> source, Function<String, String> translate, Runnable reset) {
        this.source = source;
        this.translate = translate;
        this.reset = reset;
    }

    public void build(View view) {
        view.label("stats.title", new Position(7, AUTO, 5, AUTO, 80, 15));
        for (int i = -1; i < 3; i++) {
            int next = i;
            view.button("stats_column_" + i, "stats.column." + i, () -> column = next,
                new Position(AUTO, 176 + (2 - i) * 36, 3, AUTO, 34, 13));
        }
        view.search("stats.search", new Position(AUTO, 55, 3, AUTO, 116, 13));
        view.button("stats_reset", "stats.reset", () -> {
            if (resetArmed) reset.run();
            resetArmed = !resetArmed;
        }, new Position(AUTO, 5, 3, AUTO, 47, 13));
        view.label("terminal.ledger_hint", new Position(3, 3, 18, AUTO, AUTO, 10));
        view.ledger(new Position(2, 2, 29, 17, AUTO, AUTO));
        view.label("terminal.ledger_detail", new Position(3, 3, AUTO, 3, AUTO, 12));
    }

    public String caption(String key) {
        return translate.apply(key.equals("stats.reset") && resetArmed ? "stats.confirm" : key);
    }

    public void disarm() {
        resetArmed = false;
    }

    public void scroll(int direction) {
        first = Math.max(0, first + direction);
    }

    private void refresh(String search) {
        String text = search.toLowerCase(Locale.ROOT).trim();
        S ledger = source.snapshot();
        if (seen == ledger && filtered == column && text.equals(query)) return;
        if (filtered != column || !text.equals(query)) first = 0;
        seen = ledger;
        filtered = column;
        query = text;
        rows = new ArrayList<>();
        for (int i = 0; i < source.size(ledger); i++) {
            Row<T> row = source.row(ledger, i);
            if (row == null || !row.name.toLowerCase(Locale.ROOT).contains(query)
                && !row.registryName.toLowerCase(Locale.ROOT).contains(query)) continue;
            if (filtered < 0 || row.amounts[filtered] > 0) rows.add(row);
        }
        if (filtered >= 0) rows.sort(Comparator.comparingLong((Row<T> row) -> row.amounts[filtered]).reversed());
    }

    public Viewport drawLedger(int width, int height, String search, Painter<T> painter) {
        refresh(search);
        int col = width / 6;
        painter.header(width, 17);
        painter.text(caption("stats.item"), 6, 0, 3 * col, 17, true);
        for (int i = 0; i < 3; i++) {
            painter.text(caption("stats.column." + i), width - (3 - i) * col, 0, col, 17, i == filtered);
        }
        int visible = Math.max(0, (height - 18) / 20);
        first = Math.min(first, Math.max(0, rows.size() - visible));
        for (int i = first; i < Math.min(first + visible, rows.size()); i++) {
            Row<T> row = rows.get(i);
            int y = 18 + (i - first) * 20;
            if ((i & 1) != 0) painter.stripe(y, width, 20);
            painter.item(row.item, 4, y + 2, 16);
            painter.text(row.name, 24, y, width - 3 * col - 25, 20, false);
            for (int j = 0; j < 3; j++) {
                painter.text(String.format(Locale.ROOT, "%,d", row.amounts[j]), width - (3 - j) * col, y, col, 20,
                    filtered == j);
            }
        }
        if (rows.isEmpty()) painter.text(caption("stats.empty"), 6, 20, width - 12, 20, false);
        return new Viewport(filtered, first, rows.size());
    }
}
