// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import static com.miaokatze.gtsr.common.gui.CriticalTerminalPanel.*;

import java.math.BigInteger;
import java.util.Locale;

import com.cleanroommc.modularui.widget.ParentWidget;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoCard;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoScrollList;

import codegt.mui2.v7.modules.AnnunciatorLampBank.LampState;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Only the loom owns the project. Show whole-project quantities, independent of the active construction step. */
@SideOnly(Side.CLIENT)
final class CriticalLoomConsole {

    private final CriticalTerminalPanel ui;
    private boolean materials;
    private boolean equipment;

    CriticalLoomConsole(CriticalTerminalPanel ui) {
        this.ui = ui;
    }

    boolean changed(CriticalBusinessSnapshot old, CriticalBusinessSnapshot next) {
        return old == null || old.construction.status() != next.construction.status()
            || old.construction.phase() != next.construction.phase()
            || old.identityCount() != next.identityCount();
    }

    private CriticalConstructionSnapshot view() {
        return ui.sample().construction;
    }

    private String project() {
        return ui.machineTitle(
            ui.sample()
                .configuration().kind);
    }

    void layout() {
        boolean small = ui.small;
        int w = ui.w, h = ui.h;
        ui.header(
            label("loom"),
            new String[] { label("structure"), label("supply"), label("building") },
            () -> new LampState[] { ui.sample()
                .loomValid() ? LampState.OK : LampState.FAULT, view().reason() == 0 ? LampState.OK : LampState.WARN,
                view().enabled() ? LampState.OK : LampState.OFF });
        boolean foundation = view().showsFoundation() && view().status() != 0;
        boolean pouring = foundation && view().phase() == 1;
        ui.meterHeight = small ? 55 : 69;
        ui.metric(
            0,
            label(foundation ? "foundation" : "project"),
            () -> percent(view().progress()),
            () -> tr(
                ui.sample()
                    .engineeringStatusKey()),
            () -> view().progress(),
            GOLD);
        ui.metric(
            1,
            label(pouring ? "cells" : "placed"),
            () -> compact(String.valueOf(pouring ? view().completedCells() : view().placed())),
            () -> "/ " + compact(String.valueOf(pouring ? view().totalCells() : view().total())),
            () -> fraction(
                pouring ? view().completedCells() : view().placed(),
                pouring ? view().totalCells() : view().total()),
            AQUA);
        if (pouring) {
            ui.metric(
                2,
                label("chunks"),
                () -> "" + view().completedChunks(),
                () -> "/ " + view().chunkCount(),
                () -> fraction(view().completedChunks(), view().chunkCount()),
                OK);
        } else {
            ui.metric(2, label("remaining"), () -> {
                int ticks = view().phase() == 2 ? view().curingRemaining()
                    : view().constructionDuration() - view().constructionTicks();
                return view().status() == 0 || view().status() == 2 ? "—"
                    : Long.toString((Math.max(0, ticks) + 19L) / 20);
            }, () -> label("clock"), () -> Double.NaN, OK);
        }
        int y = 38 + ui.meterHeight, bottom = h - 53, width = (w - 20) / 2, x = width + 12;
        ui.box(8, y, width, bottom - y);
        ui.box(x, y, w - x - 8, bottom - y);
        if (materials) {
            ui.text(this::project, 14, y + 4, width - 12, 13, GOLD, false);
            ui.text(() -> label("supplyHint"), 14, y + 23, width - 12, 14, FG, false);
            ui.text(() -> label("supplyItems"), 14, y + 40, width - 12, 14, AQUA, false);
            ui.text(() -> label("supplyFluids"), 14, y + 57, width - 12, 14, AQUA, false);
            ui.text(() -> label(equipment ? "equipment" : "parts"), x + 5, y + 3, w - x - 18, 14, GOLD, false);
            materialList(x + 4, y + 19, w - x - 16, bottom - y - 23);
        } else {
            ui.text(() -> label("projection"), 14, y + 3, width - 12, 14, GOLD, false);
            ui.add(
                new ParentWidget<>().name("critical_construction_preview")
                    .pos(12, y + 18)
                    .size(width - 8, bottom - y - 22)
                    .background(new CriticalConstructionPreview(ui::sample)));
            ui.text(this::project, x + 6, y + 3, w - x - 20, 14, GOLD, false);
            int line = (bottom - y - 20) / 4;
            for (int i = 0; i < 4; i++) {
                int index = i, row = y + 17 + line * i;
                ui.text(() -> label("part." + index), x + 6, row, width / 2 - 5, line, MUTED, false);
                ui.text(() -> stage(index), x + width / 2, row, width / 2 - 6, line, AQUA, true);
            }
        }
        controls(bottom + 3);
        ui.foot(
            () -> materials ? label("supplyInfo") : ui.status(),
            () -> !ui.link.permitted() || view().reason() != 0
                || ui.sample()
                    .structureDamaged());
    }

    private static double fraction(int value, int total) {
        return total > 0 ? value / (double) total : 0;
    }

    private String stage(int index) {
        CriticalConstructionSnapshot v = view();
        if (v.status() == 0) return label("waiting");
        if (v.status() == 2) return label("done");
        if (v.status() == 3) return tr("status.3");
        if (index == 0) {
            if (!v.showsFoundation()) return label("done");
            if (!v.enabled()) return label("paused");
            return label(v.phase() == 2 ? "curing" : v.phase() == 4 ? "heating" : "pouring");
        }
        double progress = v.partProgress(index - 1);
        if (progress >= 1) return label("done");
        if (!v.enabled() && v.activePart() == index - 1) return label("paused");
        return v.activePart() == index - 1 || progress > 0 ? percent(progress) : label("waiting");
    }

    private void controls(int y) {
        int status = view().status();
        int count = materials ? 2 : status == 0 ? 3 : status == 2 ? 4 : 3;
        int width = Math.min(ui.small ? 84 : 98, (ui.w - 16 - (count - 1) * 4) / count);
        int step = width + 4, x = ui.w - 4 - step * count;
        if (materials) {
            ui.button("material_type", () -> label(equipment ? "parts" : "equipment"), x, y, width, 18, false, () -> {
                equipment = !equipment;
                ui.rebuild();
            });
        } else if (status == 0) {
            ui.action("kind", () -> label("switch"), x, y, width, false, () -> true);
            ui.action(
                "build",
                () -> tr("build"),
                x + step,
                y,
                width,
                true,
                () -> ui.sample()
                    .loomValid());
        } else {
            if (status == 2) {
                ui.action("highlight_damage", () -> label("highlight"), x, y, width, false, () -> true);
                ui.action(
                    "repair",
                    () -> tr("repair"),
                    x + step,
                    y,
                    width,
                    true,
                    () -> !ui.sample()
                        .dismantleRequested());
            } else {
                ui.action("power", () -> label(view().enabled() ? "pause" : "resume"), x, y, width, true, () -> true);
            }
            ui.confirm(
                "dismantle",
                tr("dismantle"),
                label("confirmDismantle"),
                x + step * (count - 2),
                y,
                width,
                () -> view().status() != 3 && !ui.sample()
                    .dismantleRequested());
        }
        ui.button(
            "materials",
            () -> label(materials ? "back" : "materials"),
            x + step * (count - 1),
            y,
            width,
            18,
            materials,
            () -> {
                materials = !materials;
                ui.rebuild();
            });
    }

    private void materialList(int x, int y, int width, int height) {
        MiaoScrollList list = new MiaoScrollList(ui.skin);
        list.getScrollArea()
            .getScrollY()
            .setCancelScrollEdge(false);
        list.name("critical_materials")
            .pos(x, y)
            .size(width, height);
        int count = 0;
        CriticalBusinessSnapshot sample = ui.sample();
        for (int i = 0; i < sample.identityCount(); i++) {
            if ("equipment".equals(sample.identity(i, 0)) != equipment) continue;
            String demand = sample.identity(i, 3);
            if (demand.isEmpty() || demand.equals("0")) continue;
            String name = sample.identity(i, 2);
            String amount = String.format(Locale.ROOT, "%,d", new BigInteger(demand));
            int rowWidth = width - 12, qty = Math.min(rowWidth / 2, Math.max(32, amount.length() * 6));
            ParentWidget<?> row = new ParentWidget<>().pos(3, 3 + count * 18)
                .size(rowWidth, 16);
            if ((count++ & 1) == 0) row.child(new MiaoCard(ui.skin).size(rowWidth, 16));
            row.child(
                new ParentWidget<>().pos(3, 0)
                    .size(rowWidth - qty - 8, 16)
                    .background(fitted(() -> name, () -> FG, false)));
            row.child(
                new ParentWidget<>().pos(rowWidth - qty - 3, 0)
                    .size(qty, 16)
                    .background(fitted(() -> amount, () -> AQUA, true)));
            row.tooltipBuilder(t -> {
                t.addLine(name);
                t.addLine(amount);
            });
            list.addRow(row);
        }
        if (count == 0) ui.text(() -> label("empty"), x + 4, y + 2, width - 8, 14, MUTED, false);
        else ui.add(list);
    }
}
