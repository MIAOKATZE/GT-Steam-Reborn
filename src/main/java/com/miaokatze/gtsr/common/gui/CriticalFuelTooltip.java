// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import static com.miaokatze.gtsr.common.gui.CriticalTerminalPanel.*;

import java.util.Arrays;

import org.lwjgl.opengl.GL11;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.screen.viewport.GuiContext;
import com.cleanroommc.modularui.theme.WidgetTheme;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends;
import com.miaokatze.miaoui.widget.MiaoCharts.MiaoRadarChart;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A Core radar embedded in an ordinary MUI rich tooltip. No overlay or global mouse listener. */
@SideOnly(Side.CLIENT)
final class CriticalFuelTooltip implements IDrawable {

    private final CriticalTerminalPanel ui;
    private final MiaoRadarChart chart;

    CriticalFuelTooltip(CriticalTerminalPanel ui, int[] stats) {
        this.ui = ui;
        double[] values = Arrays.stream(stats)
            .mapToDouble(value -> value / 100D)
            .toArray();
        String[] names = new String[6];
        for (int i = 0; i < names.length; i++) names[i] = label("axis." + i);
        chart = new MiaoRadarChart(ui.skin, names, () -> values);
    }

    static void describe(CriticalTerminalPanel ui, RichTooltip tip, String id, String name, boolean fuel) {
        tip.addLine("§b" + name);
        if (fuel) {
            int[] stats = CriticalChemicalBlends.stats(id);
            tip.addLine(CriticalChemicalBlends.price(id) + " EU/L");
            tip.addLine(new CriticalFuelTooltip(ui, stats));
            for (int i = 0; i < 6; i += 3) tip.addLine(
                label("axis." + i) + " "
                    + stats[i]
                    + "  "
                    + label("axis." + (i + 1))
                    + " "
                    + stats[i + 1]
                    + "  "
                    + label("axis." + (i + 2))
                    + " "
                    + stats[i + 2]);
        }
        String key = fuel ? CriticalChemicalBlends.trait(id) : id;
        if (key != null) {
            String value = tr("deck.trait." + key);
            for (String line : value.split("\\|")) tip.addLine("§d" + line);
        }
    }

    @Override
    public int getDefaultWidth() {
        return 148;
    }

    @Override
    public int getDefaultHeight() {
        return 108;
    }

    @Override
    public void draw(GuiContext context, int x, int y, int width, int height, WidgetTheme theme) {
        chart.getArea()
            .setSize(width, height);
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, y, 0);
            chart.draw(ui.getContext(), ui.getWidgetTheme(ui.getTheme()));
        } finally {
            GL11.glPopMatrix();
        }
    }
}
