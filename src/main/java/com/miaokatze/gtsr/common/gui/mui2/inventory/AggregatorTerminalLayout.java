// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui.mui2.inventory;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widget.WidgetTree;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoFolderTabs;

import codegt.mui2.v7.modules.EmptyTelemetryState;
import codegt.mui2.v7.modules.HeroReadoutCard;
import codegt.mui2.v7.modules.InspectorPropertyGrid;
import codegt.mui2.v7.modules.StatusFooterDock;
import codegt.mui2.v7.modules.StatusFooterDock.DockTone;
import codegt.mui2.v7.modules.V8ControlSurfaces;

/** Groups the production slots and controls by operation and reuses their listeners. */
public final class AggregatorTerminalLayout {

    private static final String PREFIX = "gtsr.aggregator_config.";
    private static final Pattern RULE_CLAUSE = Pattern.compile("[;；]\\s*");
    private static final Pattern FORMULA_NOTE = Pattern.compile("\\s*[(（]([^()（）]+)[)）]$");
    private final ParentWidget<?> source;
    private final UiSkin.Context skin;

    private final BooleanSupplier hasConfiguration;
    private final BooleanSupplier hasOrePool;
    private final Supplier<String> receiptKey;
    private final IDrawable slotAccent;
    private final IDrawable card;
    private final IDrawable thumb;
    private final int headingColor;
    private final Supplier<String> steamDetail;

    private AggregatorTerminalLayout(ParentWidget<?> source, UiSkin.Context skin, IDrawable card, IDrawable thumb,
        int headingColor, IDrawable slotAccent, BooleanSupplier hasConfiguration, BooleanSupplier hasOrePool,
        Supplier<String> receiptKey, Supplier<String> steamDetail) {
        this.slotAccent = slotAccent;
        this.hasConfiguration = hasConfiguration;
        this.hasOrePool = hasOrePool;
        this.receiptKey = receiptKey;
        this.card = card;
        this.thumb = thumb;
        this.headingColor = headingColor;
        this.steamDetail = steamDetail;
        this.source = source;
        this.skin = skin;
    }

    public static void mount(ModularPanel panel, ParentWidget<?> source, UiSkin.Context skin, int viewportWidth,
        int viewportHeight, IDrawable card, IDrawable thumb, int headingColor, IDrawable slotAccent,
        BooleanSupplier hasConfiguration, BooleanSupplier hasOrePool, Supplier<String> receiptKey,
        Supplier<String> steamDetail) {
        new AggregatorTerminalLayout(
            source,
            skin,
            card,
            thumb,
            headingColor,
            slotAccent,
            hasConfiguration,
            hasOrePool,
            receiptKey,
            steamDetail).build(panel, viewportWidth, viewportHeight);
    }

    private void build(ModularPanel panel, int viewportWidth, int viewportHeight) {
        int width = Math.min(752, viewportWidth - 8);
        int height = Math.min(424, viewportHeight - 8);
        int bodyWidth = width - 12;
        int bodyHeight = height - 78;
        boolean split = bodyWidth >= 548;
        PagedWidget<?> pages = new PagedWidget<>().name("aggregator_pages")
            .pos(6, 46)
            .size(bodyWidth, bodyHeight);
        MiaoFolderTabs tabs = new MiaoFolderTabs(skin, pages::getCurrentPageIndex, pages::setPage);
        tabs.name("aggregator_navigation")
            .pos(6, 23)
            .size(bodyWidth, 21);
        tab(tabs, "dimensions", split ? "workbench.setup" : "slots_title");
        if (split) {
            int left = Math.min(220, bodyWidth / 3);
            int right = bodyWidth - left - 6;
            ParentWidget<?> setup = new ParentWidget<>().size(bodyWidth, bodyHeight);
            setup.child(dimensions(left, bodyHeight).pos(0, 0));
            setup.child(browser(right, bodyHeight, null).pos(left + 6, 0));
            pages.addPage(setup);
        } else {
            pages.addPage(dimensions(bodyWidth, bodyHeight));
            pages.addPage(browser(bodyWidth, bodyHeight, () -> pages.setPage(0)));
            tab(tabs, "browser", "browser_title");
        }
        pages.addPage(settings(bodyWidth, bodyHeight));
        tab(tabs, "settings", "workbench.settings");
        panel.removeAll();
        panel.size(width, height);
        ParentWidget<?> header = card(bodyWidth, 18).pos(6, 3);
        header.child(
            label(PREFIX + "workbench.title").pos(7, 0)
                .size(bodyWidth - 14, 18));
        panel.child(header)
            .child(tabs)
            .child(pages)
            .child(
                new StatusFooterDock(skin, "aggregator_receipt").pos(6, height - 28)
                    .size(bodyWidth, 21)
                    .tone(this::receiptTone)
                    .message(() -> StatCollector.translateToLocal(receiptKey.get())));
    }

    private DockTone receiptTone() {
        switch (receiptKey.get()) {
            case PREFIX + "mui2.pending":
                return DockTone.PENDING;
            case PREFIX + "mui2.applied":
                return DockTone.SUCCESS;
            case PREFIX + "mui2.rejected":
                return DockTone.ERROR;
            default:
                return DockTone.READY;
        }
    }

    private static void tab(MiaoFolderTabs tabs, String name, String key) {
        tabs.addTab("aggregator_jump_" + name, () -> StatCollector.translateToLocal(PREFIX + key), null);
    }

    private Widget<?> dimensions(int width, int height) {
        boolean beside = width >= 306;
        int gridLeft = beside ? 9 : (width - 106) / 2;
        int inventoryX = beside ? width - 174 : (width - 162) / 2;
        int inventoryY = beside ? 30 : 174;
        int contentHeight = Math.max(height, inventoryY + (beside ? 118 : 97));
        ParentWidget<?> body = card(width, contentHeight);
        body.child(
            label(PREFIX + (beside ? "workbench.controller" : "slots_title")).pos(8, 5)
                .size(beside ? width - 187 : width - 16, 16));
        body.child(
            new ParentWidget<>().background(slotAccent)
                .pos(gridLeft - 2, 26)
                .size(22, 22));
        for (int i = 0; i < 25; i++) {
            body.child(
                take("slot_" + i).pos(gridLeft + i % 5 * 22, 28 + i / 5 * 22)
                    .size(18, 18));
        }
        body.child(
            take("refresh").pos(gridLeft, 136)
                .size(106, 17));
        body.child(
            label(PREFIX + "workbench.inventory").pos(inventoryX, inventoryY - 19)
                .size(162, 16));
        body.child(take("player_inventory").pos(inventoryX, inventoryY));
        body.child(
            label(PREFIX + (beside ? "workbench.slot_help" : "deluxe.controller_slot")).name("aggregator_slot_help")
                .textAlign(Alignment.TopLeft)
                .pos(beside ? inventoryX : 8, inventoryY + 83)
                .size(beside ? 162 : width - 16, beside ? 34 : 14));
        return clipped(body, width, height, contentHeight);
    }

    private Widget<?> browser(int width, int height, Runnable showDimensions) {
        int rowHeight = Math.max(16, Math.min(26, (height - 66) / 7));
        int listHeight = 7 * rowHeight;
        int contentHeight = Math.max(height, 66 + listHeight);
        ParentWidget<?> body = card(width, contentHeight);
        body.child(
            take("browser_title").pos(8, 4)
                .size(88, 15));
        body.child(
            label(PREFIX + "workbench.weight_cost").pos(width - 144, 4)
                .size(90, 15)
                .setEnabledIf(w -> hasConfiguration.getAsBoolean()));
        body.child(
            take("weight_increase").pos(width - 52, 4)
                .size(45, 15)
                .setEnabledIf(w -> hasConfiguration.getAsBoolean()));
        int clearW = Math.min(86, Math.max(63, width / 5));
        int filterW = Math.min(95, Math.max(66, width / 5));
        int searchW = Math.min(64, Math.max(45, width / 7));
        int input = width - 26 - clearW - filterW - searchW;
        body.child(
            take("search_input").pos(7, 24)
                .size(input, 20));
        body.child(
            take("search").pos(11 + input, 24)
                .size(searchW, 20));
        body.child(
            take("category").pos(15 + input + searchW, 24)
                .size(filterW, 20));
        body.child(
            take("clear").pos(width - 7 - clearW, 24)
                .size(clearW, 20));

        int listW = width - 24;
        int actionW = Math.min(78, listW / 5);
        int dimW = Math.min(80, listW / 5);
        int weightW = Math.min(72, listW / 6);
        int nameW = listW - 24 - actionW - dimW - weightW;
        int[] x = { 20, 20 + nameW, 20 + nameW + weightW, 20 + nameW + weightW + dimW };
        int[] widths = { nameW, weightW, dimW, actionW };
        String[] headers = { "sort_name", "sort_weight", "sort_dim", "action_header" };
        for (int i = 0; i < headers.length; i++) {
            body.child(
                take(headers[i]).pos(8 + x[i], 48)
                    .size(widths[i] - 2, 17));
        }
        Widget<?> list = take("ore_list");
        Widget<?> rows = (Widget<?>) list.getChildren()
            .get(0);
        rows.pos(0, 0)
            .size(listW, listHeight);
        for (int i = 0; i < 7; i++) {
            Widget<?> row = find(rows, "ore_row_" + i);
            row.size(listW, rowHeight);
            ((Widget<?>) row.getChildren()
                .get(0)).pos(1, (rowHeight - 16) / 2);
            String[] names = { "ore_name_", "ore_weight_", "ore_dims_", "ore_action_" };
            for (int j = 0; j < names.length; j++) {
                find(row, names[j] + i).pos(x[j], 1)
                    .size(widths[j] - 2, rowHeight - 2);
            }
        }
        body.child(
            list.pos(8, 66)
                .size(listW, listHeight));
        TextWidget<?> count = (TextWidget<?>) take("ore_count");
        Widget<?> firstRow = find(rows, "ore_row_0");
        Widget<?> slider = take("ore_scrollbar").pos(width - 13, 66)
            .size(8, listHeight);
        slider.setEnabledIf(w -> firstRow.isEnabled());
        body.child(slider);
        count.setEnabledIf(w -> firstRow.isEnabled());
        body.child(
            count.pos(102, 4)
                .size(Math.max(56, width - 254), 15)
                .scale(.95f));
        EmptyTelemetryState empty = new EmptyTelemetryState(skin, "aggregator_empty").pos(8, 66)
            .size(width - 16, Math.min(listHeight, height - 66))
            .title(
                () -> copy(
                    !hasConfiguration.getAsBoolean() ? "waiting"
                        : hasOrePool.getAsBoolean() ? "no_matches" : "no_pool"))
            .subtitle(
                () -> copy(
                    !hasConfiguration.getAsBoolean() ? "refresh_data"
                        : hasOrePool.getAsBoolean() ? "change_filter" : "build_pool"))
            .setEnabledIf(w -> !firstRow.isEnabled());
        if (showDimensions != null) {
            empty.action(() -> hasOrePool.getAsBoolean() ? "" : copy("view_slots"), showDimensions);
        }
        body.child(empty);
        return clipped(body, width, height, contentHeight);
    }

    private Widget<?> settings(int width, int height) {
        int gap = 6, pad = 8;
        int inner = width - 2 * pad;
        boolean split = width > 480;
        int metricHeight = split ? 72 : 62;
        int metricTop = 36;
        int hintsTop = metricTop + metricHeight + gap;
        int ruleHeight = 110;
        int helpTop = split ? hintsTop : hintsTop + ruleHeight + gap;
        int contentHeight = Math.max(height, Math.max(hintsTop + ruleHeight, helpTop + 78) + 10);
        ParentWidget<?> body = card(width, contentHeight);

        int buttonW = (inner - 2 * gap) / 3;
        body.child(
            take("ore_mode").pos(pad, 8)
                .size(buttonW, 20));
        body.child(
            take("fortune").pos(pad + buttonW + gap, 8)
                .size(buttonW, 20));
        body.child(
            take("directional").pos(pad + 2 * (buttonW + gap), 8)
                .size(buttonW, 20));

        TextWidget<?> steam = (TextWidget<?>) take("steam");
        TextWidget<?> formula = (TextWidget<?>) take("steam_formula");
        int steamWidth = (inner - gap) * 54 / 100;
        ParentWidget<?> steamReading = new ParentWidget<>().name("aggregator_steam")
            .pos(pad, metricTop)
            .size(steamWidth, metricHeight);
        steamReading.child(
            new HeroReadoutCard(skin, "aggregator_steam_value").pos(0, 0)
                .size(steamWidth, metricHeight)
                .title(() -> copy("steam"))
                .currentText(() -> steamValue(text(formula)))
                .nextText(() -> text(formula))
                .tooltipBuilder(t -> {
                    t.addLine(IKey.str(text(steam)));
                    t.addLine(IKey.str(steamDetail.get()));
                })
                .setEnabledIf(w -> hasConfiguration.getAsBoolean()));
        steamReading.child(
            new EmptyTelemetryState(skin, "aggregator_steam_awaiting").pos(0, 0)
                .size(steamWidth, metricHeight)
                .title(() -> copy("waiting_steam"))
                .subtitle(() -> copy("refresh_short"))
                .setEnabledIf(w -> !hasConfiguration.getAsBoolean()));
        body.child(steamReading);
        TextWidget<?> dimension = (TextWidget<?>) take("dimension_increase");
        TextWidget<?> uu = (TextWidget<?>) take("uu_cost");
        body.child(
            new InspectorPropertyGrid(skin, "aggregator_costs").pos(pad + steamWidth + gap, metricTop)
                .size(inner - steamWidth - gap, metricHeight)
                .title(() -> copy("costs"))
                .addRow(() -> copy("dimension"), () -> valueOrWaiting(text(dimension)))
                .addRow(() -> copy("uu"), () -> hasConfiguration.getAsBoolean() ? uuCost(text(uu)) : copy("waiting")));

        int rulesW = split ? (inner - gap) / 2 : inner;
        ParentWidget<?> rules = card(rulesW, ruleHeight).pos(pad, hintsTop);
        Widget<?> hint = take("mode_hint");
        TextWidget<?> ruleTitle = (TextWidget<?>) hint.getChildren()
            .get(0);
        TextWidget<?> ruleBody = (TextWidget<?>) hint.getChildren()
            .get(1);
        rules.child(
            ruleTitle.getKey()
                .asWidget()
                .name("aggregator_mode_rule_title")
                .color(headingColor)
                .textAlign(Alignment.CenterLeft)
                .pos(6, 4)
                .size(rulesW - 12, 14)
                .setEnabledIf(w -> hasConfiguration.getAsBoolean()));
        rules.child(
            take("dimension_cost").pos(6, 20)
                .size(rulesW - 12, 12));
        int ruleTextW = rulesW - 12;
        rules.child(
            ruleLine(ruleBody, 0).name("aggregator_mode_rule")
                .pos(6, 38)
                .size(ruleTextW, 22));
        rules.child(
            ruleLine(ruleBody, 1).name("aggregator_mode_formula")
                .pos(6, 62)
                .size(ruleTextW, 22));
        rules.child(
            ruleLine(ruleBody, 2).name("aggregator_mode_variables")
                .pos(6, 86)
                .size(ruleTextW, 20));
        body.child(rules);

        ParentWidget<?> instructions = card(rulesW, 78).pos(split ? pad + rulesW + gap : pad, helpTop);
        Widget<?> help = take("help");
        resizeText(help, rulesW - 12);
        instructions.child(
            label(PREFIX + "deluxe.instructions").pos(6, 3)
                .size(rulesW - 12, 13));
        instructions.child(
            help.pos(6, 20)
                .size(rulesW - 12, 54));
        body.child(instructions);
        return clipped(body, width, height, contentHeight).name("aggregator_settings_viewport");
    }

    private TextWidget<?> ruleLine(TextWidget<?> original, int index) {
        return IKey.dynamic(() -> {
            String[] lines = FORMULA_NOTE.matcher(
                RULE_CLAUSE.matcher(text(original).trim())
                    .replaceFirst("\n"))
                .replaceFirst("\n$1")
                .split("\n", 3);
            return index < lines.length ? lines[index] : "";
        })
            .asWidget()
            .color(original.getColor())
            .textAlign(Alignment.TopLeft)
            .setEnabledIf(w -> hasConfiguration.getAsBoolean());
    }

    private static String steamValue(String formula) {
        int equals = formula.lastIndexOf(" = ");
        if (equals < 0) return copy("waiting");
        String value = formula.substring(equals + 3);
        return value.endsWith(" L/s") ? value.substring(0, value.length() - 4) : value;
    }

    private static String uuCost(String original) {
        String heading = StatCollector.translateToLocal(PREFIX + "uu_cost");
        String value = original.startsWith(heading) ? original.substring(heading.length())
            .trim() : original;
        if (value.equals(
            StatCollector.translateToLocal(PREFIX + "uu_cost.off")
                .trim()))
            return copy("directional_only");
        return valueOrWaiting(value);
    }

    private static String valueOrWaiting(String value) {
        return value.isEmpty() || "-".equals(value) || "—".equals(value) ? copy("waiting") : value;
    }

    private static String text(TextWidget<?> text) {
        return EnumChatFormatting.getTextWithoutFormattingCodes(
            text.getKey()
                .getFormatted());
    }

    private static String copy(String key) {
        return StatCollector.translateToLocal(PREFIX + "deluxe." + key);
    }

    private static void resizeText(Widget<?> group, int width) {
        for (com.cleanroommc.modularui.api.widget.IWidget child : group.getChildren()) {
            ((Widget<?>) child).width(width);
        }
    }

    private ParentWidget<?> card(int width, int height) {
        return new ParentWidget<>().size(width, height)
            .background(card);
    }

    private Widget<?> clipped(ParentWidget<?> content, int width, int height, int contentHeight) {
        if (contentHeight <= height) return content;
        UiBehaviors.FixedScrollWidget scroll = new UiBehaviors.FixedScrollWidget().size(width, height);
        if (V8ControlSurfaces.isMounted(skin)) scroll.showScrollShadows(false);
        scroll.getScrollArea()
            .getScrollY()
            .texture(thumb);
        scroll.child(content);
        return scroll;
    }

    private TextWidget<?> label(String key) {
        return IKey.lang(key)
            .asWidget()
            .textAlign(Alignment.CenterLeft)
            .color(headingColor);
    }

    private Widget<?> take(String name) {
        Widget<?> widget = find(source, name);
        if (!source.remove(widget)) throw new IllegalStateException("Cannot detach aggregator_" + name);
        return widget;
    }

    private static Widget<?> find(Widget<?> parent, String name) {
        Widget<?> widget = (Widget<?>) WidgetTree.findFirstWithNameNullable(parent, "aggregator_" + name);
        if (widget == null) throw new IllegalStateException("Missing production aggregator_" + name);
        return widget;
    }
}
