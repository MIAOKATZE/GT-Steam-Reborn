// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui.mui2.hub;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.item.ItemStack;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.ObjectValue;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.Dialog;
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoButton;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoCard;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoScrollList;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoTextField;

import codegt.mui2.v7.modules.AnnunciatorLampBank;
import codegt.mui2.v7.modules.AnnunciatorLampBank.LampState;
import codegt.mui2.v7.modules.CompactStudioFrame;
import codegt.mui2.v7.modules.ConsequenceTelemetryBar;
import codegt.mui2.v7.modules.DomainIconButton;
import codegt.mui2.v7.modules.EmptyTelemetryState;
import codegt.mui2.v7.modules.HeroReadoutCard;
import codegt.mui2.v7.modules.StatusFooterDock;
import codegt.mui2.v7.modules.StatusFooterDock.DockTone;
import codegt.mui2.v7.modules.V8ControlSurfaces;

/** Hub directory and controls for the selected node. Each row uses its own online state and permission gates. */
final class HubWorkspace {

    interface Session {

        boolean drilling();

        String title();

        ItemStack icon(int index);

        String rowName();

        String hint(String key);

        String query();

        void query(String value);

        String sort();

        void sortNext();

        int count();

        String row(int index, int column);

        void select(int index);

        boolean pageAllowed(int delta);

        void page(int delta);

        String page();

        String selection();

        String field();

        void field(String value);

        String metric(int which);

        String receipt();

        boolean editing();

        String numeric();

        void numeric(String value);

        String range();

        String actionName(String key);

        boolean allowed(String key);

        void action(String key);

        boolean waiting();

        String editPreview();

        ConsequenceTelemetryBar.Tone editTone();

        int pageSize();

        boolean selected(int row);

        boolean hasSelection();

        boolean online();

        String columnValue(int row, int metric);

        String selectedReadout(int metric);

        String selectedLimit(int metric);

        String editorBaseline();

        double displayedRatio(int metric);

        boolean workerFlag(int flag);

        DockTone receiptTone();

        String rowLabel(int row, int column, int width);

        int titleColor();

        int mutedColor();
    }

    private static final int MARGIN = 8;
    private static final int GAP = 6;
    private static final int ROW_HEIGHT = 43;
    private static final int COMPACT_ROW_HEIGHT = 56;
    private static final int ROW_GAP = 3;
    private static final int ROW_INSET = 7;
    private static final int ROW_ICON_SIZE = 20;
    private static final int ROW_LABEL_X = ROW_INSET + ROW_ICON_SIZE + 5;
    private static final int BODY_TOP = 50;
    private static final int FOOTER_HEIGHT = 20;
    private static final String[] CACHE_ACTIONS = { "rate", "capacity", "mode", "auto", "teleport" };
    private static final String[] DRILL_ACTIONS = { "toggle", "upgrade", "recycle", "teleport" };

    private final ModularPanel panel;
    private final UiSkin.Context skin;
    private final Session session;
    private final int width;
    private final int height;
    private final IPanelHandler editorDialog;
    private final MiaoScrollList nodes;
    private final EmptyTelemetryState emptyNodes;
    private int visibleRows = -1;
    private MiaoTextField rename;

    public HubWorkspace(ModularPanel panel, UiSkin.Context skin, Session session, int width, int height) {
        this.panel = panel;
        this.skin = skin;
        this.session = session;
        this.width = width;
        this.height = height;
        this.nodes = new MiaoScrollList(skin);
        this.emptyNodes = new EmptyTelemetryState(skin, "hub7.empty");
        this.editorDialog = IPanelHandler.simple(panel, (owner, player) -> editor(), true);
        draw();
    }

    private void draw() {
        panel.removeAll();
        panel.height(height);
        overview();
        if (panel.isValid()) panel.scheduleResize();
    }

    void refreshEditor() {
        if (session.editing() && !editorDialog.isPanelOpen()) editorDialog.openPanel();
        if (!session.editing() && editorDialog.isPanelOpen()) editorDialog.closePanel();
    }

    void closeEditor() {
        if (editorDialog.isPanelOpen()) editorDialog.closePanel();
    }

    private void overview() {
        int inner = width - 2 * MARGIN;
        int bodyHeight = height - BODY_TOP - FOOTER_HEIGHT - MARGIN - GAP;
        boolean compact = inner < 430;
        int directoryWidth = inner * (compact ? 43 : 54) / 100;
        int cardX = MARGIN + directoryWidth + GAP;
        MiaoCard header = new MiaoCard(skin).pos(MARGIN, 5)
            .size(inner, 19);
        header.child(
            label("title", session::title).pos(6, 1)
                .size(inner - 128, 17)
                .color(session::titleColor));
        header.child(
            key("prev", () -> "<", () -> session.pageAllowed(-1), () -> changePage(-1)).right(92)
                .top(1)
                .size(18, 17)
                .addTooltipLine(IKey.lang("gtsr.mui2.hub.previous")));
        header.child(
            label("page", session::page).right(24)
                .top(1)
                .size(67, 17)
                .textAlign(Alignment.Center));
        header.child(
            key("next", () -> ">", () -> session.pageAllowed(1), () -> changePage(1)).right(4)
                .top(1)
                .size(18, 17)
                .addTooltipLine(IKey.lang("gtsr.mui2.hub.next")));
        panel.child(header);

        int sortWidth = Math.min(116, inner / 3);
        panel.child(
            field("search", session::query, session::query, text("gtsr.cache_hub_status.filter"), 64).pos(MARGIN, 27)
                .size(inner - sortWidth - 4, 19));
        panel.child(
            key("sort", session::sort, () -> true, session::sortNext).pos(MARGIN + inner - sortWidth, 27)
                .size(sortWidth, 19));
        directory(directoryWidth, bodyHeight, compact);
        controls(cardX, width - MARGIN - cardX, bodyHeight, compact);
        panel.child(
            footer("receipt").pos(MARGIN, height - MARGIN - FOOTER_HEIGHT)
                .size(inner, FOOTER_HEIGHT));
    }

    private void changePage(int delta) {
        session.page(delta);
    }

    private void directory(int width, int height, boolean compact) {
        MiaoCard frame = new MiaoCard(skin).pos(MARGIN, BODY_TOP)
            .size(width, height);
        int headingWidth = width - 12;
        frame.child(
            label("node-heading", () -> copy("nodes")).pos(6, 1)
                .size(headingWidth / 2, 14)
                .color(session::titleColor));
        frame.child(
            label("metric-heading", () -> copy(session.drilling() ? "worker_heading" : "metrics")).right(6)
                .top(1)
                .size(headingWidth - 32, 14)
                .color(session::mutedColor)
                .textAlign(Alignment.CenterRight));

        nodes.name("hub7.nodes")
            .pos(3, 16)
            .size(width - 6, height - 19);
        int rowWidth = width - 18;
        int rowHeight = compact ? COMPACT_ROW_HEIGHT : ROW_HEIGHT;
        for (int row = 0; row < session.pageSize(); row++) {
            nodes.addRow(directoryRow(row, rowWidth, rowHeight, compact));
        }
        refreshDirectory();
        frame.child(nodes);
        frame.child(
            emptyNodes.pos(3, 16)
                .size(width - 6, height - 19)
                .title(
                    () -> copy(
                        session.waiting() ? "waiting"
                            : session.query()
                                .isEmpty() ? "no_nodes" : "no_matches"))
                .subtitle(
                    () -> copy(
                        session.query()
                            .isEmpty() ? "bind_node" : "search_again")));
        panel.child(frame);
    }

    void refreshDirectory() {
        int count = session.count();
        if (count == visibleRows) return;
        visibleRows = count;
        emptyNodes.setEnabled(count == 0);
        showRows(nodes, count);
    }

    static void showRows(MiaoScrollList list, int count) {
        list.setEnabled(count > 0);
        int index = 0;
        for (IWidget row : list.getChildren()) row.setEnabled(index++ < count);
        // FixedScrollWidget measures enabled direct children and clamps the offset in postResize.
        list.scheduleResize();
    }

    private MiaoButton directoryRow(int row, int width, int height, boolean compact) {
        int contentRight = width - ROW_INSET;
        int metricWidth = Math.min(114, width * 44 / 100);
        int labelRight = compact ? contentRight : contentRight - metricWidth - GAP;
        int labelWidth = labelRight - ROW_LABEL_X;
        MiaoButton line = new MiaoButton(skin).name("hub7.row." + row)
            .variant(MiaoButton.Variant.ROW)
            .selectedIf(() -> session.selected(row))
            .action(() -> {
                session.select(row);
                rename.setTextSilent(session.field());
            });
        line.pos(0, row * (height + ROW_GAP))
            .size(width, height);
        ParentWidget<?> fields = new ParentWidget<>().size(width, height);
        fields.child(
            framedIcon("hub7.icon." + row, ROW_ICON_SIZE, () -> session.icon(row))
                .pos(ROW_INSET, compact ? 5 : (height - ROW_ICON_SIZE) / 2));
        fields.child(
            label("name." + row, () -> session.rowLabel(row, 0, labelWidth)).pos(ROW_LABEL_X, 4)
                .size(labelWidth, 11));
        fields.child(
            label("address." + row, () -> session.rowLabel(row, 1, labelWidth)).pos(ROW_LABEL_X, 16)
                .size(labelWidth, 11)
                .color(session::mutedColor));
        int coordinatesX = compact ? ROW_INSET : ROW_LABEL_X;
        int coordinatesWidth = contentRight - coordinatesX;
        fields.child(
            label("coordinates." + row, () -> session.rowLabel(row, 3, coordinatesWidth)).pos(coordinatesX, 28)
                .size(coordinatesWidth, 10)
                .color(session::mutedColor));
        if (compact) {
            int available = contentRight - ROW_INSET - GAP;
            int primaryWidth = available * 58 / 100;
            int secondaryWidth = available - primaryWidth;
            fields.child(
                new DirectoryMetric("numbers." + row, () -> session.columnValue(row, 0), Alignment.CenterLeft)
                    .pos(ROW_INSET, 41)
                    .size(primaryWidth, 11));
            fields.child(
                new DirectoryMetric("secondary." + row, () -> session.columnValue(row, 1), Alignment.CenterRight)
                    .right(ROW_INSET)
                    .top(41)
                    .size(secondaryWidth, 11));
        } else {
            fields.child(
                new DirectoryMetric("numbers." + row, () -> session.columnValue(row, 0), Alignment.CenterRight)
                    .right(ROW_INSET)
                    .top(4)
                    .size(metricWidth, 11));
            fields.child(
                new DirectoryMetric("secondary." + row, () -> session.columnValue(row, 1), Alignment.CenterRight)
                    .right(ROW_INSET)
                    .top(16)
                    .size(metricWidth, 11));
        }
        line.child(fields);
        return line.addTooltipLine(IKey.dynamic(() -> session.row(row, 0)))
            .addTooltipLine(IKey.dynamic(() -> session.row(row, 1)))
            .addTooltipLine(IKey.dynamic(() -> session.row(row, 3)))
            .addTooltipLine(IKey.dynamic(() -> session.row(row, 4)))
            .tooltipAutoUpdate(true);
    }

    private TextWidget<?> selectedHeader(String id, Supplier<String> value, int width) {
        return label(id, () -> HubClientText.headerLine(value.get(), width - 2)).size(width, 16)
            .addTooltipLine(IKey.dynamic(() -> session.hasSelection() ? value.get() : ""))
            .tooltipAutoUpdate(true);
    }

    private ParentWidget<?> framedIcon(String name, int size, Supplier<ItemStack> stack) {
        ParentWidget<?> frame = new ParentWidget<>().name(name + ".frame")
            .size(size)
            .background(V8ControlSurfaces.texture(skin, V8ControlSurfaces.Surface.SLOT_RIM))
            .setEnabledIf(widget -> stack.get() != null);
        frame.child(
            new ItemDisplayWidget().name(name)
                .pos(1, 1)
                .size(size - 2)
                .background(IDrawable.EMPTY)
                .disableThemeBackground(true)
                .item(new ObjectValue.Dynamic<>(ItemStack.class, stack, ignored -> {})));
        return frame;
    }

    private void controls(int x, int width, int height, boolean compact) {
        int inner = width - 12;
        int displayHeight = compact ? 58 : 70;
        int displayY = 19;
        MiaoCard controls = new MiaoCard(skin).name("hub7.controls")
            .pos(x, BODY_TOP)
            .size(width, height);
        controls.child(
            selectedHeader(
                "selected-node",
                () -> session.hasSelection() ? session.rowName() : copy("selected"),
                Math.max(1, inner / 2)).pos(6, 1)
                    .color(session::titleColor));
        controls.child(
            selectedHeader("selection", () -> session.hasSelection() ? session.selection() : "", inner / 2).right(6)
                .top(1)
                .textAlign(Alignment.CenterRight)
                .color(session::mutedColor));

        controls.child(
            new EmptyTelemetryState(skin, "hub7.readout-empty").pos(6, displayY)
                .size(inner, displayHeight)
                .title(() -> copy(session.hasSelection() ? "offline" : "choose"))
                .subtitle(() -> copy(session.hasSelection() ? "reconnect" : "choose_help"))
                .setEnabledIf(widget -> !session.online()));
        if (session.drilling()) {
            int tierWidth = compact ? 56 : 84;
            controls.child(metric("tier", 0, tierWidth, displayHeight).pos(6, displayY));
            AnnunciatorLampBank lamps = new AnnunciatorLampBank(skin, "hub7.worker-lamps").pos(tierWidth + 11, displayY)
                .size(inner - tierWidth - 5, displayHeight)
                .title(() -> copy("worker_status"))
                .columns(2);
            workerLamp(lamps, "worker_power", 0);
            workerLamp(lamps, "worker_running", 1);
            workerLamp(lamps, "worker_retract", 2);
            workerLamp(lamps, "worker_recycle", 3);
            controls.child(lamps.setEnabledIf(widget -> session.online()));
        } else {
            int half = (inner - 5) / 2;
            controls.child(metric("stored", 0, half, displayHeight).pos(6, displayY));
            controls.child(metric("rate", 1, inner - half - 5, displayHeight).pos(11 + half, displayY));
        }

        int fieldY = displayY + displayHeight + 5;
        int renameWidth = compact ? 53 : 73;
        int keyHeight = compact ? 17 : 20;
        rename = field("name", session::field, session::field, text("gtsr.mui2.hub.rename"), 24);
        controls.child(
            rename.pos(6, fieldY)
                .size(inner - renameWidth - 4, keyHeight)
                .setEnabledIf(widget -> session.online()));
        controls.child(
            action("rename").right(6)
                .top(fieldY)
                .size(renameWidth, keyHeight));
        String[] actions = session.drilling() ? DRILL_ACTIONS : CACHE_ACTIONS;
        int columns = 3;
        int actionWidth = (inner - (columns - 1) * 3) / columns;
        int actionY = fieldY + keyHeight + 4;
        for (int i = 0; i < actions.length; i++) {
            String id = actions[i];
            controls.child(
                action(id).pos(6 + i % columns * (actionWidth + 3), actionY + i / columns * (keyHeight + 4))
                    .size(actionWidth, keyHeight)
                    .addTooltipLine(IKey.dynamic(() -> session.hint(id)))
                    .tooltipAutoUpdate(true));
        }
        panel.child(controls);
    }

    private HeroReadoutCard metric(String caption, int metric, int width, int height) {
        HeroReadoutCard card = new HeroReadoutCard(skin, "hub7.readout." + caption).size(width, height)
            .title(() -> copy(caption))
            .currentText(() -> session.selectedReadout(metric))
            .setEnabledIf(widget -> session.online());
        if (!session.drilling()) {
            card.nextText(() -> session.selectedLimit(metric))
                .ratio(() -> session.displayedRatio(metric))
                .hoverSummary(() -> session.metric(metric));
        }
        return card;
    }

    private void workerLamp(AnnunciatorLampBank lamps, String caption, int field) {
        lamps.addLamp(caption, () -> copy(caption), () -> session.workerFlag(field) ? LampState.OK : LampState.OFF);
    }

    private StatusFooterDock footer(String name) {
        return new StatusFooterDock(skin, "hub7." + name).tone(session::receiptTone)
            .message(() -> "editor-receipt".equals(name) || !session.editing() ? session.receipt() : "")
            .addTooltipLine(IKey.dynamic(session::receipt))
            .tooltipAutoUpdate(true);
    }

    private ModularPanel editor() {
        int editorWidth = Math.min(width - 44, 388);
        int editorHeight = 156;
        int inner = editorWidth - 20;
        Dialog<?> card = new Dialog<>("hub_numeric_editor") {

            @Override
            public boolean onKeyPressed(char typedChar, int keyCode) {
                if (keyCode == Keyboard.KEY_ESCAPE || keyCode == Keyboard.KEY_RETURN
                    || keyCode == Keyboard.KEY_NUMPADENTER) {
                    session.action(keyCode == Keyboard.KEY_ESCAPE ? "cancel" : "confirm");
                    refreshEditor();
                    return true;
                }
                return super.onKeyPressed(typedChar, keyCode);
            }
        };
        card.themeOverride(
            skin.skin()
                .themeId());
        card.setDisablePanelsBelow(true)
            .setCloseOnOutOfBoundsClick(false)
            .size(editorWidth, editorHeight)
            .align(Alignment.Center)
            .disableThemeBackground(true)
            .background(CompactStudioFrame.floatingBackdrop(skin));
        card.child(
            label("editor-title", () -> session.actionName("edit-title")).pos(10, 3)
                .size(inner, 15)
                .color(session::titleColor));
        card.child(
            label("node", () -> session.rowName() + "  ·  " + session.selection()).pos(10, 21)
                .size(inner, 16));
        card.child(
            new ConsequenceTelemetryBar(skin, "hub7.editor-reading").pos(10, 39)
                .size(inner, 16)
                .primaryTag(session::editorBaseline)
                .consequence(session::editPreview)
                .tone(session::editTone));
        card.child(
            label("range", session::range).pos(10, 57)
                .size(inner, 16));
        card.child(
            field("numeric", session::numeric, session::numeric, "", 19).setFocusOnGuiOpen(true)
                .pos(10, 76)
                .size(inner, 22));
        int half = (inner - 5) / 2;
        card.child(
            action("cancel").pos(10, 103)
                .size(half, 21));
        card.child(
            action("confirm").primaryKeycap()
                .right(10)
                .top(103)
                .size(half, 21));
        card.child(
            footer("editor-receipt").pos(10, 130)
                .size(inner, 18));
        return card;
    }

    private MiaoTextField field(String id, Supplier<String> get, Consumer<String> set, String hint, int maxLength) {
        MiaoTextField field = new MiaoTextField(skin, get.get(), hint, null);
        field.name("hub7." + id)
            .value(new StringValue.Dynamic(get, set))
            .setMaxLength(maxLength);
        return field;
    }

    private DomainIconButton action(String id) {
        return key(id, () -> session.actionName(id), () -> session.allowed(id), () -> {
            boolean wasEditing = session.editing();
            session.action(id);
            if (wasEditing != session.editing()) refreshEditor();
        });
    }

    private DomainIconButton key(String id, Supplier<String> caption, BooleanSupplier enabled, Runnable action) {
        return DomainIconButton.create(skin, "hub7." + id, null, enabled, null, null, action)
            .label(caption)
            .pixelKeycap();
    }

    private final class DirectoryMetric extends TextWidget<DirectoryMetric> {

        private final Alignment alignment;

        DirectoryMetric(String id, Supplier<String> caption, Alignment alignment) {
            super(IKey.dynamic(caption::get));
            this.alignment = alignment;
            name("hub7." + id);
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            UiBehaviors.drawFittedSingleLine(
                getKey().getFormatted(),
                0,
                0,
                getArea().width,
                getArea().height,
                session.titleColor(),
                false,
                alignment,
                false);
        }
    }

    private static TextWidget<?> label(String id, Supplier<String> caption) {
        return IKey.dynamic(caption::get)
            .asWidget()
            .name("hub7." + id)
            .textAlign(Alignment.CenterLeft);
    }

    private static String copy(String key) {
        return text("gtsr.mui2.hub.deluxe." + key);
    }

    private static String text(String key) {
        return IKey.lang(key)
            .getFormatted();
    }
}
