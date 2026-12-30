// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.gui.mui2.lore;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoButton;
import com.miaokatze.miaoui.widget.MiaoControls.MiaoSegmentedControl;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoScrollList;

/** The production journal's tabs, two reading columns and page controls. */
final class JournalLayout {

    private static final int SIDE = 8;
    private static final int CONTENT_TOP = 47;
    private static final int ROW_MIN_HEIGHT = 20;
    private static final int ROW_MARGIN = 2;
    private static final int ROW_INSET = 6;

    public interface Session {

        List<String> tabs();

        String tabTitle(String id);

        String selectedTab();

        List<String> entries();

        String entryTitle(String id);

        String selectedEntry();

        void selectTab(String id);

        void selectEntry(String id);

        String bookTitle();

        String articleTitle();

        List<String> paragraphs();

        boolean hasAppendix();

        String appendixTitle();

        void toggleAppendix();

        String closeTitle();

        String readingModeTitle(boolean reading);
    }

    private final UiSkin.Context skin;
    private final Session session;
    private final BiFunction<String, Integer, List<String>> wrap;
    private final int lineHeight;
    private final int rowInk;
    private final int selectedInk;
    private final boolean rowShadow;
    private final ModularPanel panel = ModularPanel.defaultPanel("prosperity_journal");
    private final TextWidget<?> book;
    private final TextWidget<?> title;
    private final MiaoSegmentedControl tabs;
    private final MiaoButton reading;
    private final TextWidget<?> position;
    private String entryPosition = "";
    private boolean articleOnly;
    private int viewportWidth;
    private int viewportHeight;
    private int directoryWidth;
    private final ParentWidget<?> directoryRows = new ParentWidget<>();
    private final ParentWidget<?> paragraphs = new ParentWidget<>();
    private final MiaoScrollList directory;
    private final MiaoScrollList body;
    private final MiaoButton previous;
    private final MiaoButton close;
    private final MiaoButton next;
    private final MiaoButton appendix;
    private int articleLeft;
    private int articleWidth;
    private int articleBottom;
    private int[] rowOffsets;
    private int scrollRestore = -1;
    private int directoryRestoreUpdates;

    public JournalLayout(UiSkin.Context skin, Session session, BiFunction<String, Integer, List<String>> wrap,
        int lineHeight, int rowInk, int selectedInk, boolean rowShadow, int width, int height) {
        this.skin = skin;
        this.session = session;
        this.wrap = wrap;
        this.lineHeight = lineHeight;
        this.rowInk = rowInk;
        this.selectedInk = selectedInk;
        this.rowShadow = rowShadow;
        book = IKey.dynamic(session::bookTitle)
            .asWidget()
            .name("journal.title")
            .color(selectedInk)
            .shadow(rowShadow)
            .alignment(Alignment.CenterLeft);
        panel.child(book);
        List<String> sections = session.tabs();
        tabs = new MiaoSegmentedControl(
            skin,
            () -> sections.indexOf(session.selectedTab()),
            index -> {
                if (!sections.get(index)
                    .equals(session.selectedTab())) chooseTab(sections.get(index));
            });
        for (String tab : sections) tabs.option("journal.tab." + tab, session.tabTitle(tab), null);
        panel.child(tabs);
        reading = new MiaoButton(skin).name("journal.reading-mode")
            .label(() -> session.readingModeTitle(articleOnly))
            .action(() -> {
                articleOnly = !articleOnly;
                resize(viewportWidth, viewportHeight);
            });
        position = IKey.dynamic(() -> entryPosition)
            .asWidget()
            .name("journal.entry-position")
            .color(rowInk)
            .shadow(rowShadow)
            .alignment(Alignment.Center);
        panel.child(reading)
            .child(position);
        directory = new MiaoScrollList(skin);
        directory.name("journal.directory");
        directory.addRow(directoryRows.pos(0, 0));
        panel.child(directory);
        title = IKey.dynamic(() -> "§l" + session.articleTitle())
            .asWidget()
            .name("journal.article-title")
            .color(selectedInk)
            .shadow(rowShadow)
            .alignment(Alignment.CenterLeft);
        panel.child(title);
        appendix = button("journal.appendix", "", () -> { session.toggleAppendix(); }).label(session::appendixTitle);
        panel.child(appendix);
        body = new MiaoScrollList(skin);
        body.name("journal.paragraphs");
        body.addRow(paragraphs.pos(0, 0));
        panel.child(body);
        previous = button("journal.previous", "<", () -> turn(-1));
        next = button("journal.next", ">", () -> turn(1));
        close = button("journal.close", session.closeTitle(), panel::closeIfOpen);
        panel.child(previous)
            .child(close)
            .child(next);
        resize(width, height);
    }

    public ModularPanel panel() {
        return panel;
    }

    public void resize(int width, int height) {
        resize(width, height, true);
    }

    private void resize(int width, int height, boolean retainScroll) {
        viewportWidth = width;
        viewportHeight = height;
        int w = Math.max(1, Math.min(570, width - 12));
        int h = Math.max(1, Math.min(334, height - 12));
        panel.size(w, h);
        directoryWidth = w >= 430 ? 142 : 104;
        articleLeft = articleOnly ? SIDE : SIDE + directoryWidth + 7;
        articleWidth = w - SIDE - articleLeft;
        articleBottom = h - 28;
        book.pos(SIDE, 5)
            .size(w - 78, 16);
        close.pos(w - SIDE - 52, 4)
            .size(52, 17);
        tabs.pos(SIDE, 25)
            .size(w - 2 * SIDE, 18);
        directory.pos(SIDE, CONTENT_TOP)
            .size(directoryWidth, h - CONTENT_TOP - 28)
            .setEnabled(!articleOnly);
        int footer = h - 23;
        reading.pos(SIDE, footer)
            .size(57, 17);
        position.pos(SIDE + 58, footer)
            .size(directoryWidth - 58, 17);
        previous.pos(w - SIDE - 52, footer)
            .size(24, 17);
        next.pos(w - SIDE - 24, footer)
            .size(24, 17);
        appendix.pos(w - SIDE - 160, footer)
            .size(103, 17);
        refreshDirectory();
        refreshArticle(retainScroll);
    }

    public boolean keyPressed(char key, int code) {
        if (code == 1 && articleOnly) {
            articleOnly = false;
            resize(viewportWidth, viewportHeight);
            return true;
        }
        if (code == 203 || code == 205) turn(code == 203 ? -1 : 1);
        else if (code == 200 || code == 208) {
            List<String> ids = session.entries();
            int index = ids.indexOf(session.selectedEntry()) + (code == 200 ? -1 : 1);
            chooseEntry(ids.get(Math.max(0, Math.min(ids.size() - 1, index))));
        } else if (key >= '1' && key - '1' < session.tabs()
            .size()) chooseTab(
                session.tabs()
                    .get(key - '1'));
        else return false;
        return true;
    }

    public void restoreScroll() {
        if (directoryRestoreUpdates > 0 && --directoryRestoreUpdates == 0 && !articleOnly) {
            int index = session.entries()
                .indexOf(session.selectedEntry());
            if (index >= 0 && index + 1 < rowOffsets.length) {
                int top = rowOffsets[index];
                int bottom = rowOffsets[index + 1] - ROW_MARGIN;
                int current = directory.getScrollArea()
                    .getScrollY()
                    .getScroll();
                int viewport = directory.getArea().height;
                int scroll = Math.min(top, Math.max(current, bottom - viewport));
                directory.getScrollArea()
                    .getScrollY()
                    .scrollTo(directory.getScrollArea(), scroll);
            }
        }
        if (scrollRestore >= 0 && body.isValid()) {
            body.getScrollArea()
                .getScrollY()
                .scrollTo(body.getScrollArea(), scrollRestore);
            scrollRestore = -1;
        }
    }

    public void refreshArticle(boolean retainScroll) {
        scrollRestore = retainScroll && body.isValid() ? body.getScrollArea()
            .getScrollY()
            .getScroll() : -1;
        List<String> entries = session.entries();
        entryPosition = (entries.indexOf(session.selectedEntry()) + 1) + " / " + entries.size();
        appendix.setEnabled(session.hasAppendix());
        int titleWidth = articleWidth - 4;
        int titleHeight = Math.max(15, textHeight("§l" + session.articleTitle(), titleWidth) + 4);
        title.pos(articleLeft + 2, CONTENT_TOP)
            .size(titleWidth, titleHeight);
        int bodyTop = CONTENT_TOP + titleHeight + 2;
        body.pos(articleLeft, bodyTop)
            .size(articleWidth, articleBottom - bodyTop);
        paragraphs.removeAll();
        int width = articleWidth - 12;
        int offset = 3;
        List<String> story = session.paragraphs();
        for (int i = 0; i < story.size(); i++) {
            Paragraph paragraph = new Paragraph(story.get(i), width);
            int textHeight = paragraph.lines.size() * lineHeight;
            paragraphs.child(
                paragraph.name("journal.paragraph." + i)
                    .pos(3, offset)
                    .size(width, textHeight));
            offset += textHeight + 5;
        }
        paragraphs.size(width + 3, Math.max(1, offset));
        body.getScrollArea()
            .getScrollY()
            .scrollTo(body.getScrollArea(), 0);
        if (panel.isValid()) panel.scheduleResize();
    }

    private void chooseTab(String tab) {
        session.selectTab(tab);
    }

    private void chooseEntry(String entry) {
        session.selectEntry(entry);
    }

    void selectionChanged(boolean tabChanged) {
        if (tabChanged && articleOnly) {
            articleOnly = false;
            resize(viewportWidth, viewportHeight, false);
            return;
        }
        if (tabChanged) refreshDirectory();
        refreshArticle(false);
        directoryRestoreUpdates = 2;
    }

    private int textHeight(String text, int width) {
        return wrap.apply(text, width)
            .size() * lineHeight;
    }

    /** A shadow pass ending in an open underline would also underline the start of the foreground pass. */
    static String closeUnderline(String line) {
        return line.lastIndexOf("§n") > line.lastIndexOf("§r") ? line + "§r" : line;
    }

    /** Use the font's formatted continuation lines for both measurement and drawing, with room below each underline. */
    private final class Paragraph extends TextWidget<Paragraph> {

        private final List<String> lines;

        private Paragraph(String text, int width) {
            super(IKey.str(text));
            lines = new ArrayList<>(wrap.apply(text, Math.max(10, width - (rowShadow ? 2 : 1))));
            lines.replaceAll(JournalLayout::closeUnderline);
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            int y = 0;
            for (String line : lines) {
                UiBehaviors.drawFittedSingleLine(
                    line,
                    0,
                    y,
                    getArea().width,
                    lineHeight,
                    rowInk,
                    rowShadow,
                    Alignment.TopLeft,
                    false);
                y += lineHeight;
            }
        }
    }

    private void refreshDirectory() {
        directoryRows.removeAll();
        List<String> ids = session.entries();
        rowOffsets = new int[ids.size() + 1];
        int width = directoryWidth - 12;
        int textWidth = width - ROW_INSET * 2 - (rowShadow ? 2 : 1);
        int top = 3;
        for (int index = 0; index < ids.size(); index++) {
            String id = ids.get(index);
            String title = session.entryTitle(id);
            List<String> lines = wrap.apply((index + 1) + " · " + title, textWidth);
            int height = Math.max(ROW_MIN_HEIGHT, lines.size() * lineHeight + 6);
            MiaoButton entry = new DirectoryEntry(id, lines).name("journal.entry." + id)
                .variant(MiaoButton.Variant.ROW)
                .selectedIf(() -> id.equals(session.selectedEntry()))
                .action(() -> chooseEntry(id));
            directoryRows.child(
                entry.pos(3, top)
                    .size(width, height));
            rowOffsets[index] = top;
            top += height + ROW_MARGIN;
        }
        rowOffsets[ids.size()] = top;
        directoryRows.size(directoryWidth - 8, top);
        directory.getScrollArea()
            .getScrollY()
            .scrollTo(directory.getScrollArea(), 0);
        directoryRestoreUpdates = 2;
    }

    private final class DirectoryEntry extends MiaoButton {

        private final String id;
        private final List<String> lines;

        private DirectoryEntry(String id, List<String> lines) {
            super(skin);
            this.id = id;
            this.lines = lines;
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            super.draw(context, theme);
            int color = id.equals(session.selectedEntry()) ? selectedInk : rowInk;
            int y = (getArea().height - lines.size() * lineHeight) / 2;
            for (String line : lines) {
                UiBehaviors.drawFittedSingleLine(
                    line,
                    ROW_INSET,
                    y,
                    getArea().width - ROW_INSET * 2,
                    lineHeight,
                    color,
                    rowShadow,
                    Alignment.CenterLeft);
                y += lineHeight;
            }
        }
    }

    private void turn(int direction) {
        if (!body.isValid()) return;
        varScroll().scrollTo(
            body.getScrollArea(),
            varScroll().getScroll() + direction * Math.max(12, body.getArea().height - 12));
    }

    private com.cleanroommc.modularui.widget.scroll.ScrollData varScroll() {
        return body.getScrollArea()
            .getScrollY();
    }

    private MiaoButton button(String id, String title, Runnable action) {
        return new MiaoButton(skin).name(id)
            .label(title)
            .action(action);
    }
}
