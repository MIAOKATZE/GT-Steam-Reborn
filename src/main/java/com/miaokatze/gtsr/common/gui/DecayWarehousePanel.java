// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.value.sync.GenericSyncValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.miaokatze.gtsr.common.gui.DecayWarehouseTerminal.Material;
import com.miaokatze.gtsr.common.gui.DecayWarehouseTerminal.Snapshot;
import com.miaokatze.gtsr.common.gui.DecayWarehouseTerminal.Stock;
import com.miaokatze.gtsr.common.gui.mui2.V9MachineUi;
import com.miaokatze.gtsr.common.machine.MTEDecayWarehouse;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoButton;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoBadge;
import com.miaokatze.miaoui.widget.MiaoDisplay.StatusTone;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoTextField;

import codegt.mui2.v7.modules.CompactStudioFrame;
import codegt.mui2.v7.modules.EmptyTelemetryState;
import codegt.mui2.v7.modules.HeroReadoutCard;
import codegt.mui2.v7.modules.InspectorPropertyGrid;
import codegt.mui2.v7.modules.StatusFooterDock;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** GTSR isotope terminal, with an inventory page opened from the machine footer. */
@SideOnly(Side.CLIENT)
final class DecayWarehousePanel {

    private static final int GOLD = 0xffffbb43, BLUE = 0xff63caff, MINT = 0xff51e8bb;
    private final UiSkin.Context skin;
    private Snapshot data;
    private final Map<Material, String> names = new HashMap<>();
    private int fluids;
    private final int width, height, pageSize;
    private static final int ROW_PITCH = 20;
    private final boolean small;
    private final PagedWidget<?> pages = new PagedWidget<>();
    private final MiaoTextField field;
    private String query = "";
    private boolean fluid;
    private int selected;
    private final List<Stock> matches = new ArrayList<>();

    private static String t(String key) {
        return StatCollector.translateToLocal("gtsr.decay." + key);
    }

    private static String exact(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    private static String brief(long value) {
        if (value < 1000000) return exact(value);
        int power = 0;
        double v = value;
        while (v >= 1000) {
            v /= 1000;
            power++;
        }
        return String.format(Locale.ROOT, "%.2f%c", v, " KMGTPE".charAt(power));
    }

    static void mount(ModularPanel panel, GenericSyncValue<Snapshot, ?> reading) {
        var layout = new DecayWarehousePanel(panel, reading.getValue());
        reading.setChangeListener(() -> layout.update(reading.getValue()));
    }

    DecayWarehousePanel(ModularPanel panel, Snapshot initial) {
        skin = V9MachineUi.industrial();
        skin.attachPanel(panel);
        update(initial);
        var view = V9MachineUi.viewport();
        int viewportWidth = view.getScaledWidth(), viewportHeight = view.getScaledHeight();
        width = Math.min(508, viewportWidth - 24);
        height = Math.min(224, viewportHeight - 65);
        pageSize = Math.max(1, (height - 23 - 38) / ROW_PITCH);
        small = width < 440 || height < 200;
        panel.size(width + 12, height + 53)
            .disableThemeBackground(true)
            .background(CompactStudioFrame.floatingBackdrop(skin));
        panel.child(
            CompactStudioFrame.sectionMat(skin, "head", () -> t("title"), () -> "")
                .pos(6, 5)
                .size(width, 19));
        panel.child(
            new MiaoBadge(
                skin,
                () -> t("status." + data.status()),
                () -> running() ? StatusTone.ONLINE : StatusTone.WARN).name("state")
                    .pos(width - 65, 7)
                    .size(68, 14));
        field = new MiaoTextField(skin, "", t("search"), null);
        pages.name("decay.pages")
            .pos(6, 27)
            .size(width, height);
        pages.addPage(overview());
        pages.addPage(inventory());
        panel.child(pages);
        int button = small ? 80 : 112;
        panel.child(
            new StatusFooterDock(skin, "decay.status").tag(() -> t(browsing() ? "amount" : "terminal"))
                .message(this::footer)
                .pos(6, height + 30)
                .size(width - button - 4, 18));
        panel.child(
            new MiaoButton(skin).name("decay.open")
                .variant(MiaoButton.Variant.PRIMARY)
                .label(() -> t(browsing() ? "back" : "open"))
                .action(() -> pages.setPage(browsing() ? 0 : 1))
                .pos(width + 6 - button, height + 30)
                .size(button, 18));
    }

    private boolean browsing() {
        return pages.getCurrentPageIndex() == 1;
    }

    private static final Material NONE = new Material(false, 0, 0);
    private static final Stock NO_STOCK = new Stock(NONE, NONE, 0, 0, 0, 0, 0, false);

    private Stock stock() {
        return matches.isEmpty() ? NO_STOCK : matches.get(selected);
    }

    private boolean running() {
        return "running".equals(data.status());
    }

    private int types(boolean liquid) {
        return liquid ? fluids
            : data.rows()
                .size() - fluids;
    }

    private static String unit(boolean liquid) {
        return liquid ? " mB" : " " + t("pieces");
    }

    private String footer() {
        if (!browsing()) return t("pause");
        if (matches.isEmpty()) return t("again");
        return exact(stock().amount()) + unit(fluid);
    }

    private HeroReadoutCard hero(String id, Supplier<String> value, int color) {
        return new HeroReadoutCard(skin, id).title(() -> t(id))
            .currentText(value)
            .readoutStyle(HeroReadoutCard.ReadoutStyle.BOLD_HERO)
            .barColor(() -> color);
    }

    private ParentWidget<?> overview() {
        ParentWidget<?> page = new ParentWidget<>().size(width, height);
        int col = (width - 8) / 3, h = small ? 52 : 72;
        page.child(
            hero("items", () -> "" + types(false), GOLD).pos(0, 0)
                .size(col, h));
        page.child(
            hero("fluids", () -> "" + types(true), BLUE).pos(col + 4, 0)
                .size(col, h));
        page.child(
            hero("time", () -> Integer.toString((data.ticksLeft() + 19) / 20), MINT)
                .ratio(() -> data.ticksLeft() / (double) MTEDecayWarehouse.CHARGE_TICKS)
                .pos(2 * col + 8, 0)
                .size(width - 2 * col - 8, h));
        int hint = small ? 20 : 28;
        page.child(
            new InspectorPropertyGrid(skin, "supply").title(() -> t("supply"))
                .addRow(() -> t("normal"), () -> supply(false))
                .addRow(() -> t("critical"), () -> supply(true))
                .addRow(() -> t("cost"), () -> t("ticks"))
                .addRow(() -> t("limit"), () -> exact(Long.MAX_VALUE))
                .addRow(() -> t("unit"), () -> t("units"))
                .pos(0, h + 3)
                .size(width, height - h - hint - 6));
        page.child(
            CompactStudioFrame.sectionMat(skin, "rule", () -> t("switch"), () -> t("ratio"))
                .pos(0, height - hint)
                .size(width, hint));
        return page;
    }

    private String supply(boolean critical) {
        long count = critical ? data.critical() : data.ordinary();
        boolean active = data.criticalActive() == critical && data.ticksLeft() > 0;
        return t(active ? "using" : count == 0 ? "empty" : "reserve") + "   " + brief(count);
    }

    private String name(Material material) {
        if (material == NONE) return "";
        return names.computeIfAbsent(material, key -> {
            if (key.fluid()) {
                var f = FluidRegistry.getFluid(key.id());
                return f == null ? "?" : new FluidStack(f, 1000).getLocalizedName();
            }
            Item item = Item.getItemById(key.id());
            return item == null ? "?" : new ItemStack(item, 1, key.meta()).getDisplayName();
        });
    }

    void update(Snapshot next) {
        Material previous = stock().parent();
        data = next;
        fluids = 0;
        for (Stock row : data.rows()) if (row.parent()
            .fluid()) fluids++;
        filter(query);
        for (int i = 0; i < matches.size(); i++) {
            if (matches.get(i)
                .parent()
                .equals(previous)) {
                selected = i;
                break;
            }
        }
    }

    private void filter(String value) {
        query = value;
        String key = value.trim()
            .toLowerCase(Locale.ROOT);
        matches.clear();
        for (Stock row : data.rows()) {
            if (row.parent()
                .fluid() == fluid
                && (key.isEmpty() || name(row.parent()).toLowerCase(Locale.ROOT)
                    .contains(key)))
                matches.add(row);
        }
        selected = 0;
    }

    private void clear() {
        field.setTextSilent("");
        filter("");
    }

    private String state() {
        Stock s = stock();
        if (s.amount() == 0) return t("drain");
        if (s.blocked()) return t("status.blocked");
        if (s.ready() == 0) return t("need") + " " + (1000 - s.amount()) + " mB";
        return running() ? t("inProgress") : t("status." + data.status());
    }

    private String product() {
        return name(stock().product()) + (stock().product()
            .fluid() ? " 1,000 mB" : "");
    }

    private String pending(boolean full) {
        long output = stock().output();
        return (full ? exact(output) : brief(output)) + unit(
            stock().product()
                .fluid());
    }

    @SideOnly(Side.CLIENT)
    private final class Caption extends Widget<Caption> {

        private final int row;

        Caption(int row) {
            this.row = row;
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            if (!has(row)) return;
            Stock s = matches.get(index(row));
            int col = (getArea().width - 14) / 2;
            String amount = brief(s.amount()) + (small && !fluid ? "" : unit(fluid));
            UiBehaviors.drawFittedSingleLine(
                DecayWarehousePanel.this.name(s.parent()),
                8,
                0,
                col,
                getArea().height,
                skin.skin()
                    .palette()
                    .textBody(),
                false,
                Alignment.CenterLeft,
                false);
            UiBehaviors.drawFittedSingleLine(
                amount,
                col + 10,
                0,
                col,
                getArea().height,
                fluid ? BLUE : GOLD,
                false,
                Alignment.CenterRight,
                false);
        }
    }

    private ParentWidget<?> inventory() {
        ParentWidget<?> page = new ParentWidget<>().size(width, height);
        int tab = small ? 58 : 85;
        for (boolean liquid : new boolean[] { false, true }) {
            String kind = liquid ? "fluid" : "item";
            page.child(
                new MiaoButton(skin).name(kind)
                    .label(() -> t(kind) + " " + types(liquid))
                    .selectedIf(() -> liquid == fluid)
                    .action(() -> {
                        fluid = liquid;
                        clear();
                    })
                    .pos(liquid ? tab + 3 : 0, 0)
                    .size(tab, 19));
        }
        field.value(new StringValue.Dynamic(() -> query, this::filter))
            .autoUpdateOnChange(true)
            .name("search")
            .pos(2 * tab + 6, 0)
            .size(width - 2 * tab - 31, 19)
            .setMaxLength(32);
        page.child(field);
        page.child(
            new MiaoButton(skin).name("clear")
                .label("×")
                .action(this::clear)
                .pos(width - 22, 0)
                .size(22, 19));
        int left = small ? 119 : 190, right = width - left - 4, area = height - 23;
        int pitch = ROW_PITCH;
        ParentWidget<?> list = new ParentWidget<>().pos(0, 23)
            .size(left, area);
        list.child(
            CompactStudioFrame
                .sectionMat(
                    skin,
                    "list",
                    () -> t("stock"),
                    () -> (selected / pageSize + 1) + "/" + ((matches.size() + pageSize - 1) / pageSize))
                .size(left, area));
        for (int idx = 0; idx < pageSize; idx++) {
            int row = idx;
            MiaoButton line = new MiaoButton(skin).name("stock." + row)
                .variant(MiaoButton.Variant.ROW)
                .selectedIf(() -> selected % pageSize == row)
                .action(() -> { if (has(row)) selected = index(row); })
                .pos(4, 18 + row * pitch)
                .size(left - 8, pitch - 2);
            line.child(new Caption(row).size(left - 8, pitch - 2));
            list.child(line.setEnabledIf(widget -> has(row)));
        }
        int half = (left - 10) / 2;
        list.child(
            new MiaoButton(skin).name("prev")
                .label("<")
                .availableIf(() -> selected >= pageSize)
                .action(() -> selected = Math.max(0, index(0) - pageSize))
                .pos(4, area - 20)
                .size(half, 17));
        list.child(
            new MiaoButton(skin).name("next")
                .label(">")
                .availableIf(() -> has(pageSize))
                .action(() -> { if (has(pageSize)) selected = index(pageSize); })
                .pos(6 + half, area - 20)
                .size(half, 17));
        page.child(list.setEnabledIf(widget -> !matches.isEmpty()));
        ParentWidget<?> detail = new ParentWidget<>().pos(left + 4, 23)
            .size(right, area);
        int h = small ? 48 : 68, split = (right - 4) / 2;
        detail.child(
            hero("speed", () -> Integer.toString(data.ticksLeft() > 0 ? stock().speed() : 0), GOLD).pos(0, 0)
                .size(split, h));
        detail.child(
            hero("progress", () -> stock().progress() + "%", MINT).ratio(() -> stock().progress() / 100d)
                .pos(split + 4, 0)
                .size(right - split - 4, h));
        detail.child(
            new InspectorPropertyGrid(skin, "details").title(() -> name(stock().parent()))
                .badge(() -> t(data.ticksLeft() == 0 ? "idle" : data.criticalActive() ? "boost" : "base"))
                .addRow(() -> t("pending"), () -> pending(false))
                .addRow(() -> t("effective"), () -> brief(stock().units()))
                .addRow(() -> t("ready"), () -> brief(stock().ready()))
                .addRow(
                    () -> t("half"),
                    () -> java.math.BigDecimal.valueOf(stock().halfLife())
                        .stripTrailingZeros()
                        .toPlainString() + " s")
                .addRow(() -> t("product"), this::product)
                .addRow(() -> t("next"), this::state)
                .tooltipBuilder(tip -> {
                    tip.add(name(stock().parent()) + "  " + exact(stock().amount()) + unit(fluid));
                    tip.add(t("product") + "  " + product());
                    tip.add(t("pending") + "  " + pending(true));
                })
                .pos(0, h + 3)
                .size(right, area - h - 3));
        page.child(detail.setEnabledIf(widget -> !matches.isEmpty()));
        page.child(
            new EmptyTelemetryState(skin, "empty").title(() -> t("missing"))
                .subtitle(() -> t("again"))
                .pos(0, 23)
                .size(width, area)
                .setEnabledIf(widget -> matches.isEmpty()));
        return page;
    }

    private int index(int row) {
        return selected / pageSize * pageSize + row;
    }

    private boolean has(int row) {
        return index(row) < matches.size();
    }
}
