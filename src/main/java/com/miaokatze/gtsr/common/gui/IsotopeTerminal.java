// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.LongSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.miaokatze.gtsr.common.gui.mui2.V9MachineUi;
import com.miaokatze.gtsr.common.isotope.ReactorRecipes;
import com.miaokatze.gtsr.common.machine.MTEFluidFuelReactor;
import com.miaokatze.gtsr.common.machine.MTEIsotopeSource;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoButton;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoBadge;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoCard;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoProgressBar;
import com.miaokatze.miaoui.widget.MiaoDisplay.StatusTone;
import com.miaokatze.miaoui.widget.MiaoNavigation.MiaoTextField;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;

final class IsotopeTerminal {

    private IsotopeTerminal() {}

    private static IntSyncValue read(PanelSyncManager manager, String key, IntSupplier value) {
        var sync = new IntSyncValue(value);
        manager.syncValue(key, sync);
        return sync;
    }

    static ModularPanel build(Object controller, PanelSyncManager manager, BooleanSupplier permitted) {
        var machine = (MTEMultiBlockBase) controller;
        boolean source = machine instanceof MTEIsotopeSource;
        var panel = ModularPanel.defaultPanel(source ? "isotope_source" : "isotope_reactor", 312, 214);
        var status = read(manager, "status", () -> !machine.mMachine ? 0 : machine.mMaxProgresstime > 0 ? 2 : 1);
        var choice = new IntSyncValue(
            () -> source ? ((MTEIsotopeSource) machine).selectedEnergy()
                : ((MTEFluidFuelReactor) machine).steamSelection(),
            (int next) -> {
                if (manager.isClient() || !permitted.getAsBoolean()) return;
                if (machine instanceof MTEIsotopeSource m) m.selectEnergy(next);
                else((MTEFluidFuelReactor) machine).selectSteam(next);
            }).allowC2S();
        manager.syncValue("choice", choice);
        if (machine instanceof MTEIsotopeSource m) {
            var limit = read(manager, "limit", m::limit);
            var seconds = read(manager, "seconds", m::sourceSeconds);
            var grade = read(manager, "coil", () -> m.mMachine ? m.level() : 0);
            var critical = read(manager, "critical", () -> m.criticalSource() ? 1 : 0);
            if (manager.isClient()) Layout.source(panel, status, choice, limit, seconds, grade, critical);
        } else {
            var m = (MTEFluidFuelReactor) machine;
            var current = read(manager, "active", m::currentSteam);
            var coolant = read(manager, "coolant", m::currentCoolant);
            var rate = new LongSyncValue(m::steamRate);
            manager.syncValue("rate", rate);
            if (manager.isClient()) Layout.reactor(panel, status, choice, current, coolant, rate);
        }
        return panel;
    }

    @SideOnly(Side.CLIENT)
    private static final class Layout {

        private static String tr(String key) {
            return StatCollector.translateToLocal("gtsr.nuclide.ui." + key);
        }

        private static void line(ModularPanel panel, String id, int left, int y, int width, Supplier<String> label) {
            panel.child(
                IKey.dynamic(label)
                    .asWidget()
                    .name("isotope." + id)
                    .textAlign(Alignment.CenterLeft)
                    .pos(left, y)
                    .size(width, 14));
        }

        private static UiSkin.Context header(ModularPanel panel, IntSyncValue status, String title) {
            var skin = V9MachineUi.industrial();
            line(
                panel,
                "title",
                12,
                9,
                206,
                () -> StatCollector.translateToLocal("gt.blockmachines.gtsr.isotope." + title + ".name"));
            panel.child(
                new MiaoBadge(
                    skin,
                    () -> tr("state." + status.getIntValue()),
                    () -> status.getIntValue() == 2 ? StatusTone.ONLINE
                        : status.getIntValue() == 1 ? StatusTone.INFO : StatusTone.WARN).pos(222, 7)
                            .size(80, 18));
            return skin;
        }

        private static void adjust(ModularPanel panel, UiSkin.Context skin, IntSyncValue value, int x, int delta) {
            panel.child(
                new MiaoButton(skin).name("energy." + delta)
                    .label((delta > 0 ? "+" : "") + delta)
                    .action(() -> value.setIntValue(Math.max(30, Math.min(1200, value.getIntValue() + delta))))
                    .pos(x, 58)
                    .size(41, 22));
        }

        static void source(ModularPanel panel, IntSyncValue status, IntSyncValue value, IntSyncValue limit,
            IntSyncValue seconds, IntSyncValue grade, IntSyncValue critical) {
            var skin = header(panel, status, "source");
            panel.child(
                new MiaoCard(skin).title(tr("energy"))
                    .pos(9, 31)
                    .size(294, 74));
            adjust(panel, skin, value, 17, -100);
            adjust(panel, skin, value, 62, -10);
            panel.child(
                new MiaoTextField(skin, "", "MeV", null).autoUpdateOnChange(false)
                    .setNumbers(30, 1200)
                    .value(
                        new StringValue.Dynamic(
                            () -> Integer.toString(value.getIntValue()),
                            s -> { if (s.matches("[0-9]{1,4}")) value.setIntValue(Integer.parseInt(s)); }))
                    .name("energy.input")
                    .pos(110, 58)
                    .size(92, 22));
            adjust(panel, skin, value, 209, 10);
            adjust(panel, skin, value, 254, 100);
            line(
                panel,
                "range",
                18,
                85,
                278,
                () -> limit.getIntValue() == 0 ? tr("unformed")
                    : tr("range") + " 30–"
                        + limit.getIntValue()
                        + " MeV   "
                        + (value.getIntValue() > limit.getIntValue() ? tr("above") : ""));
            panel.child(
                new MiaoCard(skin).title(() -> tr(critical.getIntValue() == 1 ? "critical" : "source"))
                    .pos(9, 110)
                    .size(294, 73));
            panel.child(
                new MiaoProgressBar(skin, () -> seconds.getIntValue() + " / 200 s", () -> seconds.getIntValue() / 200d)
                    .pos(18, 134)
                    .size(276, 18));
            line(
                panel,
                "coil",
                18,
                159,
                277,
                () -> grade.getIntValue() == 0 ? tr("coils")
                    : tr("coil") + " "
                        + grade.getIntValue()
                        + "    "
                        + tr("parallel")
                        + " "
                        + 8 * grade.getIntValue()
                        + "    "
                        + tr("cost")
                        + " "
                        + (105 - 5 * grade.getIntValue())
                        + "%");
            line(panel, "hint", 14, 190, 286, () -> tr("expiry"));
            V9MachineUi.skin(panel, skin);
        }

        private static String steam(int mode) {
            return tr("steam." + (mode % 6));
        }

        static void reactor(ModularPanel panel, IntSyncValue status, IntSyncValue value, IntSyncValue current,
            IntSyncValue coolant, LongSyncValue rate) {
            var skin = header(panel, status, "reactor");
            panel.child(
                new MiaoCard(skin).title(tr("next"))
                    .pos(9, 31)
                    .size(294, 86));
            for (int i = 0; i < 6; i++) {
                final int mode = i;
                panel.child(
                    new MiaoButton(skin).name("steam." + mode)
                        .label(steam(mode))
                        .selectedIf(() -> value.getIntValue() % 6 == mode)
                        .action(() -> value.setIntValue(mode + (value.getIntValue() >= 6 ? 6 : 0)))
                        .pos(17 + 94 * (i % 3), 56 + 28 * (i / 3))
                        .size(90, 24));
            }
            panel.child(
                new MiaoButton(skin).name("steam.boost")
                    .label(() -> tr(value.getIntValue() >= 6 ? "boost" : "normal"))
                    .selectedIf(() -> value.getIntValue() >= 6)
                    .action(() -> value.setIntValue((value.getIntValue() + 6) % 12))
                    .pos(10, 121)
                    .size(118, 22));
            line(panel, "need", 135, 125, 168, () -> tr(value.getIntValue() >= 6 ? "suspension" : "noBoost"));
            panel.child(
                new MiaoCard(skin)
                    .title(
                        () -> tr("current") + "   "
                            + (current.getIntValue() < 0 ? "—"
                                : steam(current.getIntValue()) + (current.getIntValue() >= 6 ? " ×5" : "")))
                    .pos(9, 148)
                    .size(294, 57));
            var numbers = java.text.NumberFormat.getIntegerInstance();
            line(panel, "rate", 17, 171, 278, () -> tr("output") + "  " + numbers.format(rate.getLongValue()) + " L/t");
            line(
                panel,
                "coolant",
                17,
                186,
                278,
                () -> tr("coolant") + "  "
                    + (coolant.getIntValue() < 0 ? tr("idle")
                        : ReactorRecipes.coolant(coolant.getIntValue())
                            .cold()
                            .getLocalizedName()));
            V9MachineUi.skin(panel, skin);
        }
    }
}
