// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import static com.miaokatze.gtsr.common.gui.CriticalTerminalPanel.*;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.drawable.text.TextRenderer;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.Recipe;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.Result;
import com.miaokatze.gtsr.common.gui.CriticalTerminalAccess.Presets;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.widget.MiaoCharts.MiaoFunctionChart;
import com.miaokatze.miaoui.widget.MiaoControls.MiaoSegmentedControl;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoCard;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoScrollList;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoTextField;

import codegt.mui2.v7.modules.EquipmentMaterialRow;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The three slots keep independent local drafts. Only Apply publishes a validated, self-contained recipe. */
@SideOnly(Side.CLIENT)
final class CriticalBlendConsole {

    private static final int[] COLORS = { 0xff83c5e9, GOLD, OK, PURPLE, 0xffc9956b, AQUA, 0xffb7b8f8 };
    private final CriticalTerminalPanel ui;
    private final Draft[] drafts = new Draft[CriticalChemicalBlends.SLOTS];
    private final int[] offsets = new int[4];
    private final String[] filters = { "", "", "", "" };
    private Presets stored;
    private int slot, tab, basketOffset, stride;
    private MiaoScrollList library, basket;
    private ParentWidget<?> libraryHost;
    private int listWidth, listHeight;
    private boolean searchChanged;
    private boolean full;
    private int beforeSpecial;
    private List<MiaoFunctionChart.Series> oxygen = java.util.Collections.emptyList();
    private Result result;
    private String multiplier, perLitre, heatError, promoterError, advice;
    private boolean modified;
    private final Set<RichTooltip> blendTips = new HashSet<>();

    private static final class Draft {

        final Map<String, Integer> parts = new LinkedHashMap<>();
        String oxidizer, special;
        int oxy, pro, dose;
        boolean conflict;

        Draft(Recipe recipe) {
            for (int i = 0; i < recipe.fuels.length; i++) parts.put(recipe.fuels[i], recipe.parts[i]);
            oxidizer = recipe.oxidizer;
            special = recipe.special;
            oxy = recipe.oxy;
            pro = recipe.pro;
            dose = recipe.dose;
        }

        Recipe recipe() {
            return new Recipe(
                parts.keySet()
                    .toArray(new String[0]),
                parts.values()
                    .stream()
                    .mapToInt(i -> i)
                    .toArray(),
                oxidizer,
                oxy,
                pro,
                special,
                dose);
        }

        boolean matches(Recipe other) {
            if (other == null || !oxidizer.equals(other.oxidizer)
                || !special.equals(other.special)
                || oxy != other.oxy
                || pro != other.pro
                || dose != other.dose
                || parts.size() != other.fuels.length) return false;
            for (int i = 0; i < other.fuels.length; i++)
                if (parts.getOrDefault(other.fuels[i], -1) != other.parts[i]) return false;
            return true;
        }
    }

    CriticalBlendConsole(CriticalTerminalPanel ui) {
        this.ui = ui;
    }

    private Draft draft() {
        return drafts[slot];
    }

    boolean sync() {
        Presets received = ui.link.presets();
        if (received == null || received == stored) return false;
        if (stored == null) slot = received.active;
        for (int i = 0; i < drafts.length; i++) {
            Recipe next = received.recipes[i];
            if (next == null) next = CriticalChemicalBlends.defaults(i);
            if (drafts[i] == null || drafts[i].matches(next) || drafts[i].matches(stored.recipes[i]))
                drafts[i] = new Draft(next);
            else if (!new Draft(next).matches(stored.recipes[i])) drafts[i].conflict = true;
        }
        stored = received;
        return true;
    }

    private void undo() {
        Recipe saved = stored.recipes[slot];
        drafts[slot] = new Draft(saved == null ? CriticalChemicalBlends.defaults(slot) : saved);
        refresh(0);
    }

    private void recalculate() {
        Draft d = draft();
        result = d.parts.size() < 2 || d.oxidizer.isEmpty() ? null : CriticalChemicalBlends.evaluate(d.recipe());
        multiplier = result == null ? "—" : String.format(Locale.ROOT, "%.1f", result.score);
        perLitre = result == null ? "—" : compact(Long.toString(Math.round(result.perLitre)));
        oxygen = series();
        heatError = result == null ? "—" : label("deviation", percent(result.dev));
        promoterError = result == null ? "—" : label("deviation", percent(result.promoterDev));
        modified = !d.matches(stored.recipes[slot]);
        advice = advice(d);
        // MUI caches the radar and bill between edits, including while the pointer stays on a fuel.
        blendTips.forEach(RichTooltip::markDirty);
        blendTips.clear();
    }

    private List<MiaoFunctionChart.Series> series() {
        if (result == null) return java.util.Collections.emptyList();
        double[] actual = result.values;
        double[] ideal = result.target;
        return java.util.Arrays.asList(
            new MiaoFunctionChart.Series(
                label("ideal"),
                "",
                GOLD,
                GOLD,
                x -> CriticalTerminalCharts.interpolate(ideal, x / 100)),
            new MiaoFunctionChart.Series(
                label("actual"),
                "",
                AQUA,
                AQUA,
                x -> CriticalTerminalCharts.interpolate(actual, x / 100)));
    }

    private void refresh(int scroll) {
        full = false;
        if (library != null) offsets[tab] = library.getScrollArea()
            .getScrollY()
            .getScroll();
        basketOffset = scroll >= 0 ? scroll
            : basket == null ? 0
                : basket.getScrollArea()
                    .getScrollY()
                    .getScroll();
        ui.rebuild();
    }

    private void changeTab(int next) {
        if (tab == next) return;
        refresh(-1);
        tab = next;
    }

    private static void restore(MiaoScrollList target, int offset) {
        if (offset <= 0) return;
        target.onUpdateListener(widget -> {
            var area = widget.getScrollArea();
            if (area.height <= 0) return;
            var scroll = area.getScrollY();
            if (scroll.isScrollBarActive(area)) scroll.scrollTo(area, offset);
            widget.onUpdateListener(null);
        });
    }

    private void choice(String id, int x, int y, int w, int h, String[] names, IntSupplier read, IntConsumer write) {
        var choices = new MiaoSegmentedControl(ui.skin, read, write);
        for (int i = 0; i < names.length; i++) choices.option(id + i, names[i], null);
        ui.add(
            choices.name(id)
                .pos(x, y)
                .size(w, h));
    }

    private static String name(String id) {
        if (id.isEmpty()) return "";
        FluidStack stack = FluidRegistry.getFluidStack(id, 1);
        return stack == null ? id : stack.getLocalizedName();
    }

    private boolean selected(String id) {
        Draft d = draft();
        return d.parts.containsKey(id) || d.oxidizer.equals(id) || d.special.equals(id);
    }

    private void toggle(String id, int category) {
        Draft d = draft();
        if (category == 2) {
            d.oxidizer = id.equals(d.oxidizer) ? "" : id;
        } else if (category == 3) {
            d.special = id.equals(d.special) ? "" : id;
            d.dose = d.special.isEmpty() ? 0 : Math.max(1, d.dose);
            changeTab(beforeSpecial);
            return;
        } else if (d.parts.remove(id) == null) {
            if (d.parts.size() >= 7) {
                full = true;
                return;
            }
            d.parts.put(id, 1);
            refresh(Math.max(0, d.parts.size() - 1) * stride);
            return;
        }
        refresh(-1);
    }

    void layout() {
        if (stored == null) {
            ui.text(() -> tr("ui.state.loading"), 12, 12, ui.w - 24, 18, MUTED, false);
            return;
        }
        recalculate();
        int w = ui.w, h = ui.h, top = 34;
        stride = ui.small ? 18 : 22;
        int available = w - 22;
        int left = ui.small ? Math.max(89, available * 24 / 100) : available * 25 / 100;
        int middle = ui.small ? Math.max(130, available * 36 / 100) : available * 36 / 100;
        int mid = 7 + left + 4, right = mid + middle + 4;
        header();
        library(7, top, left, h - top - 31);
        mix(mid, top, middle, h - top - 31);
        graphs(right, top, w - 7 - right, h - top - 31);
        ui.foot(this::hint, () -> result == null || full || draft().conflict || result.over > 1e-12);
    }

    private void header() {
        int w = ui.w, b = ui.small ? 39 : 58, preset = ui.small ? 62 : 85;
        String title = label("short.battery");
        int controls = w - 7 - 2 * b - preset - 8, pw = ui.small ? 35 : 46;
        int help = Math.min(
            controls - pw - 31,
            18 + TextRenderer.getFontRenderer()
                .getStringWidth(title));
        ui.box(7, 7, controls - 11, 23);
        ui.text(() -> title, 13, 8, help - 14, 21, FG, false);
        ui.button("help", () -> "?", help, 10, 17, 17, false, () -> {})
            .tooltipBuilder(t -> {
                t.addLine("§6" + label("ideal"));
                for (int i = 0; i < 5; i++) t.addLine(label("help." + i));
                t.addLine("§a" + label("matchHelp"));
            })
            .tooltipShowUpTimer(0);
        int space = controls - help - pw - 37;
        if (space >= 47) ui.text(
            () -> label("active", String.valueOf((char) ('A' + stored.active))),
            help + 23,
            9,
            space,
            19,
            MUTED,
            true);
        choice("preset", controls, 8, preset, 21, new String[] { "A", "B", "C" }, () -> slot, i -> {
            refresh(0);
            slot = i;
        });
        ui.button("undo", () -> label("undo"), w - 11 - 2 * b, 10, b, 18, false, this::undo)
            .availableIf(() -> draft().conflict || modified);
        ui.button(
            "apply_mix",
            () -> label(ui.small ? "apply" : "save"),
            w - 7 - b,
            10,
            b,
            18,
            true,
            () -> ui.link.save(slot, stored.revision, draft().recipe()))
            .availableIf(
                () -> ui.link.permitted() && result != null && !draft().conflict && (stored.active != slot || modified))
            .tooltipBuilder(t -> t.addLine(label("saveHelp")));
        ui.action(
            "power",
            () -> label(sampleOn() ? "off" : "on"),
            controls - pw - 8,
            10,
            pw,
            false,
            () -> ui.sample().construction.status() == 2);
    }

    private boolean sampleOn() {
        return ui.sample()
            .productionEnabled();
    }

    private void library(int x, int y, int w, int h) {
        ui.box(x, y, w, h);
        if (tab == 3) {
            ui.button(
                "back_library",
                () -> label("backFluids"),
                x + 4,
                y + 4,
                w - 8,
                18,
                false,
                () -> changeTab(beforeSpecial));
        } else {
            choice(
                "category",
                x + 2,
                y + 2,
                w - 4,
                20,
                new String[] { label("oil"), label("gas"), label("oxidizerTab") },
                () -> tab,
                this::changeTab);
        }
        MiaoTextField search = new MiaoTextField(ui.skin, filters[tab], label("search"), text -> {
            if (!filters[tab].equals(text)) {
                filters[tab] = text;
                searchChanged = true;
            }
        });
        ui.add(
            search.name("search")
                .pos(x + 4, y + 24)
                .size(w - 8, 15));
        listWidth = w - 6;
        listHeight = h - 45;
        libraryHost = new ParentWidget<>().pos(x + 3, y + 42)
            .size(listWidth, listHeight);
        updateLibrary(offsets[tab]);
        ui.add(libraryHost);
    }

    private void updateLibrary(int offset) {
        libraryHost.removeAll();
        library = new MiaoScrollList(ui.skin);
        library.getScrollArea()
            .getScrollY()
            .setCancelScrollEdge(false);
        library.name("library")
            .size(listWidth, listHeight);
        library.getScrollArea()
            .getScrollY()
            .setScrollSpeed(stride);
        fillLibrary(listWidth - 12);
        libraryHost.child(library);
        restore(library, offset);
    }

    void update() {
        if (!searchChanged || library == null) return;
        searchChanged = false;
        updateLibrary(0);
        ui.scheduleResize();
    }

    private void fillLibrary(int w) {
        int category = tab;
        List<String> options = tab == 2 ? CriticalChemicalBlends.oxidizers()
            : tab == 3 ? CriticalChemicalBlends.specials() : CriticalChemicalBlends.fuels();
        int count = 0;
        String filter = filters[tab].toLowerCase(Locale.ROOT)
            .trim();
        for (String id : options) {
            if (tab < 2 && ("gas".equals(CriticalChemicalBlends.kind(id)) != (tab == 1))) continue;
            String name = name(id);
            if (!filter.isEmpty() && !(name + " " + id).toLowerCase(Locale.ROOT)
                .contains(filter)) continue;
            int index = count++;
            FluidStack stack = FluidRegistry.getFluidStack(id, 1);
            boolean pairs = category < 2 && draft().parts.keySet()
                .stream()
                .anyMatch(f -> CriticalChemicalBlends.pairsWith(f, id));
            var row = new EquipmentMaterialRow(ui.skin, "pick" + index, id).pos(3, 3 + stride * index)
                .size(w, stride - 2)
                .title(() -> name)
                .fluid(() -> stack)
                .selectedIf(() -> selected(id))
                .tone(() -> pairs ? EquipmentMaterialRow.StatusTone.OK : EquipmentMaterialRow.StatusTone.INFO)
                .onSelect(() -> toggle(id, category))
                .tooltipBuilder(t -> {
                    CriticalFuelTooltip.describe(ui, t, id, name, category < 2);
                    if (pairs) t.addLine("§a" + label(selected(id) ? "paired" : "partner"));
                });
            library.addRow(row);
        }
        if (count == 0) library.addRow(
            new ParentWidget<>().pos(3, 3)
                .size(w, 16)
                .background(fitted(() -> label("noMatch"), () -> MUTED, false)));
    }

    private void mix(int x, int y, int w, int h) {
        int auxH = ui.small ? 77 : 91, selectedH = h - auxH - 4;
        ui.box(x, y, w, selectedH);
        ui.text(() -> label("blend"), x + 6, y + 2, w - 38, 13, GOLD, false);
        ui.text(() -> draft().parts.size() + " / 7", x + w - 36, y + 2, 30, 13, MUTED, true);
        ui.add(
            new ParentWidget<>().name("composition")
                .pos(x + 5, y + 16)
                .size(w - 10, 4)
                .background((ctx, dx, dy, width, height, theme) -> {
                    int i = 0, total = 0;
                    for (int value : draft().parts.values()) total += value;
                    int accumulated = 0;
                    for (int value : draft().parts.values()) {
                        int start = accumulated * width / total;
                        accumulated += value;
                        int end = accumulated * width / total;
                        GuiDraw.drawRect(dx + start, dy, Math.max(1, end - start - 1), height, COLORS[i++]);
                    }
                })
                .tooltipBuilder(this::bill));
        basket = new MiaoScrollList(ui.skin);
        basket.getScrollArea()
            .getScrollY()
            .setCancelScrollEdge(false);
        basket.name("basket")
            .pos(x + 3, y + 22)
            .size(w - 6, selectedH - 25);
        basket.getScrollArea()
            .getScrollY()
            .setScrollSpeed(stride);
        int i = 0;
        for (String id : draft().parts.keySet()) {
            int index = i++, rowWidth = w - 18, height = stride - 2;
            ParentWidget<?> row = new ParentWidget<>().name("ingredient" + index)
                .pos(3, 3 + index * stride)
                .size(rowWidth, height);
            row.child(new MiaoCard(ui.skin).size(rowWidth, height));
            int step = ui.small ? 72 : 85;
            ButtonWidget<?> fuelIcon = material(
                id,
                name(id),
                rowWidth - step - 1,
                height,
                COLORS[index],
                () -> toggle(id, 0));
            fuelIcon.tooltipBuilder(t -> {
                blendTips.add(t);
                CriticalFuelTooltip.describe(ui, t, id, name(id), true);
                if (result != null && index < result.shares.length)
                    t.addLine(label("share", percent(result.shares[index]), percent(result.caps[index])));
                t.addLine(label("remove"));
            });
            row.child(fuelIcon);
            row.child(ui.number("fuel" + index, 99, 1, () -> draft().parts.getOrDefault(id, 1), v -> {
                draft().parts.replace(id, v);
                recalculate();
            })
                .pos(rowWidth - step - 1, 1)
                .size(step, height - 2));
            basket.addRow(row);
        }
        ui.add(basket);
        restore(basket, basketOffset);
        int a = y + selectedH + 4;
        ui.box(x, a, w, auxH);
        ui.text(() -> label("per100"), x + 6, a + 3, w - 12, 13, GOLD, false);
        int row = (auxH - 18) / 3;
        for (int j = 0; j < 3; j++) auxiliary(j, x + 4, a + 16 + j * row, w - 8, row - 1);
    }

    private ButtonWidget<?> material(String id, String title, int width, int h, int color, Runnable click) {
        ButtonWidget<?> row = new ButtonWidget<>();
        row.disableThemeBackground(true)
            .disableHoverThemeBackground(true);
        int size = Math.min(h - 2, ui.small ? 12 : 16);
        IDrawable icon = fluid(FluidRegistry.getFluidStack(id, 1));
        row.size(width, h)
            .background((ctx, x, y, w, height, theme) -> {
                if (row.isHovering()) GuiDraw.drawRect(x, y, w, height, 0x3869a2b4);
                int offset = 2;
                if (!id.isEmpty()) {
                    icon.draw(ctx, x + 2, y + (height - size) / 2, size, size, theme);
                    offset += size + 3;
                }
                UiBehaviors.drawFittedSingleLine(
                    title,
                    x + offset,
                    y,
                    w - offset - 1,
                    height,
                    color,
                    false,
                    Alignment.CenterLeft);
            });
        row.onMousePressed(button -> {
            if (button != 0) return false;
            click.run();
            return true;
        });
        return row;
    }

    private void auxiliary(int index, int x, int y, int w, int height) {
        Draft d = draft();
        String id = index == 0 ? d.oxidizer : index == 1 ? CriticalChemicalBlends.PROMOTER : d.special;
        String key = index == 0 ? "oxidizer" : index == 1 ? "promoter" : "special";
        int color = index == 0 ? FG : index == 1 ? AQUA : PURPLE;
        String caption = id.isEmpty() ? "+ " + label(key) : name(id);
        int step = ui.small ? 72 : 85;
        int band = w >= 164 && index < 2 ? 23 : 0;
        var icon = material(id, caption, id.isEmpty() ? w : w - step - band - 3, height, color, () -> {
            if (index == 0) changeTab(2);
            if (index == 2) {
                if (tab == 3) changeTab(beforeSpecial);
                else {
                    beforeSpecial = tab;
                    changeTab(3);
                }
            }
        });
        ui.add(
            icon.name(key + "_row")
                .pos(x, y)
                .tooltipBuilder(t -> {
                    blendTips.add(t);
                    t.addLine(label(key));
                    if (!id.isEmpty()) CriticalFuelTooltip.describe(ui, t, id, caption, false);
                    if (index < 2 && result != null) t.addLine(label("suggest", index == 0 ? result.qo : result.qp));
                    if (index == 2) t.addLine(label("optional"));
                }));
        if (id.isEmpty()) return;
        if (band > 0) ui.button(
            key + "_suggestion",
            () -> result == null ? "—" : Integer.toString(index == 0 ? result.qo : result.qp),
            x + w - step - band - 2,
            y + 2,
            band,
            height - 4,
            false,
            () -> {
                if (result == null) return;
                if (index == 0) d.oxy = result.qo;
                else d.pro = result.qp;
                refresh(-1);
            })
            .availableIf(() -> result != null)
            .tooltipBuilder(t -> t.addLine(label("suggestHelp")));
        int field = ui.small ? 14 : 17;
        ui.add(ui.number(key, index == 2 ? 5 : 99, 1, () -> index == 0 ? d.oxy : index == 1 ? d.pro : d.dose, v -> {
            if (index == 0) d.oxy = v;
            else if (index == 1) d.pro = v;
            else d.dose = v;
            recalculate();
        })
            .pos(x + w - step, y + (height - field) / 2)
            .size(step, field));
    }

    private void bill(RichTooltip tip) {
        blendTips.add(tip);
        if (result == null) return;
        String[] inputs = draft().recipe()
            .inputs();
        tip.addLine("§6" + label("blend"));
        for (int i = 0; i < inputs.length; i++) {
            if (i == draft().parts.size()) tip.addLine("§6" + label("needed"));
            tip.addLine(name(inputs[i]) + "  " + result.ratio[i] + " L");
        }
        tip.addLine(label("help.4"));
    }

    private void graphs(int x, int y, int w, int h) {
        int height = ui.small ? 36 : 46, half = (w - 3) / 2;
        ui.meter(
            "multiplier",
            x,
            y,
            half,
            height,
            label("multiplier"),
            () -> multiplier,
            () -> "",
            () -> Double.NaN,
            AQUA)
            .hoverSummary(() -> label("cap"));
        ui.meter(
            "density",
            x + half + 3,
            y,
            w - half - 3,
            height,
            "EU/L",
            () -> perLitre,
            () -> "",
            () -> Double.NaN,
            GOLD)
            .hoverSummary(() -> result == null ? "" : Math.round(result.perLitre) + " EU/L");
        int top = y + height + 3;
        // Core needs a 20 px plot below the top inset, plus room for ticks and the probe legend.
        int upper = Math.max(66, (h - height - 6) / 2);
        graph(false, x, top, w, upper);
        graph(true, x, top + upper + 3, w, h - height - 6 - upper);
    }

    private void graph(boolean lower, int x, int y, int w, int h) {
        ui.box(x, y, w, h);
        ui.text(() -> label(lower ? "promoterChart" : "oxygenChart"), x + 4, y + 1, w - 66, 12, GOLD, false);
        ui.text(() -> lower ? promoterError : heatError, x + w - 61, y + 1, 56, 12, MUTED, true);
        int chartY = y + 13;
        int plotHeight = h - 16;
        if (lower) {
            ui.add(
                CriticalPromoterWidget.create(ui.skin, () -> result)
                    .name("promoter_chart")
                    .pos(x + 3, chartY)
                    .size(w - 6, plotHeight));
            return;
        }
        ParentWidget<?> plot = new ParentWidget<>().pos(x + 3, chartY)
            .size(w - 6, plotHeight);
        int[] range = { -1 };
        Runnable update = () -> {
            double maximum = 1.75;
            if (result != null) {
                double[] actual = result.values;
                double[] ideal = result.target;
                for (int i = 0; i < actual.length; i++) maximum = Math.max(maximum, Math.max(actual[i], ideal[i]));
            }
            int next = (int) Math.ceil(maximum * 4 + .1);
            if (next == range[0]) return;
            range[0] = next;
            plot.removeAll();
            CriticalTerminalCharts.add(
                ui,
                plot,
                "oxygen_chart",
                label("stage"),
                0,
                0,
                w - 6,
                plotHeight,
                100,
                next / 4D,
                50,
                () -> oxygen);
        };
        update.run();
        Result[] last = { result };
        plot.onUpdateListener(widget -> {
            if (last[0] != result) {
                last[0] = result;
                update.run();
            }
        });
        ui.add(plot);
    }

    private String hint() {
        if (!ui.link.permitted()) return tr("action.permission");
        Draft d = draft();
        if (d.conflict) return label("conflict");
        if (full) return label("full");
        if (stored.active == slot && !modified && result != null) {
            String blocker = ui.sample()
                .runtimeBlockerKey();
            if (!blocker.isEmpty() && !"runtime.power_off".equals(blocker)) return ui.status();
        }
        return advice;
    }

    private String advice(Draft d) {
        if (d.oxidizer.isEmpty()) return label("chooseOx");
        if (d.parts.size() < 2) return label("min");
        if (result == null) return label("unavailable");
        if (result.perfect) return label("perfect");
        if (result.over > 1e-12) {
            int i = 0;
            for (String id : d.parts.keySet()) {
                if (result.shares[i] > result.caps[i] + 1e-12) return label("over", name(id), percent(result.caps[i]));
                i++;
            }
        }
        if (d.oxy < result.bandO[0] || d.oxy > result.bandO[1]) return label("tune", name(d.oxidizer), result.qo);
        if (d.pro < result.bandP[0] || d.pro > result.bandP[1]) return label("tune", label("promoter"), result.qp);
        return label("help.0");
    }
}
