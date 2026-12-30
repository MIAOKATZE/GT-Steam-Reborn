// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import static com.miaokatze.gtsr.common.gui.CriticalTerminalPanel.*;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.function.Supplier;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.Widget;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.Result;
import com.miaokatze.gtsr.common.critical.CriticalPromoterPlot;
import com.miaokatze.miaokatzecore.api.tooltip.component.TooltipChart;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.skin.UiSkin;

import codegt.mui2.v7.modules.V7ModuleSkinAssets;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Adapt independently sampled XY coordinates to both generations of Core. Never treat the Y array as y(x). */
@SideOnly(Side.CLIENT)
final class CriticalPromoterWidget {

    private static final Constructor<?> WIDGET = constructor();

    private CriticalPromoterWidget() {}

    private static Constructor<?> constructor() {
        try {
            return Class
                .forName(
                    "com.miaokatze.miaoui.widget.MiaoPathChart",
                    false,
                    CriticalPromoterWidget.class.getClassLoader())
                .getConstructor(UiSkin.Context.class, Supplier.class);
        } catch (ClassNotFoundException | NoSuchMethodException earlierCore) {
            return null;
        }
    }

    static Widget<?> create(UiSkin.Context skin, Supplier<Result> values) {
        if (WIDGET == null) return new Legacy(skin, values);
        Supplier<TooltipChart> source = new Supplier<TooltipChart>() {

            private Result previous;
            private TooltipChart chart;

            @Override
            public TooltipChart get() {
                Result next = values.get();
                if (previous != next) {
                    previous = next;
                    chart = next == null ? null
                        : CriticalPromoterPlot.create(
                            label("promoterChart"),
                            label("stage"),
                            label("intensity"),
                            Arrays.asList(label("ideal"), label("actual")),
                            new int[] { GOLD, AQUA },
                            new double[][] { next.idealPromoterX, next.promoterX },
                            new double[][] { next.idealPromoter, next.promoter });
                }
                return chart;
            }
        };
        try {
            return (Widget<?>) WIDGET.newInstance(skin, source);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Failed to open Core path chart", error);
        }
    }

    /** Draw the closed curve with vertical tangents on Core versions without MiaoPathChart. */
    @SideOnly(Side.CLIENT)
    private static final class Legacy extends Widget<Legacy> {

        private final UiSkin.Context skin;
        private final Supplier<Result> values;

        Legacy(UiSkin.Context skin, Supplier<Result> values) {
            this.skin = skin;
            this.values = values;
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            int w = getArea().width, h = getArea().height;
            var colors = V7ModuleSkinAssets.tokens(skin);
            GuiDraw.drawRect(0, 0, w, h, colors.chartBg);
            GuiDraw.drawBorderInsideXYWH(0, 0, w, h, colors.outline);
            Result r = values.get();
            if (r == null || w < 80 || h < 34) return;
            int left = 19, top = 5, bottom = h - 11;
            int legend = Math.min(56, w / 3), right = w - legend - 4;
            int inset = Math.max(0, (right - left - (bottom - top) * 9 / 5) / 2);
            left += inset;
            right -= inset;
            for (int i = 1; i <= 4; i++) {
                GuiDraw.drawRect(left + (right - left) * i / 4, top, 1, bottom - top, colors.gridLine);
                GuiDraw.drawRect(left, bottom - (bottom - top) * i / 4, right - left, 1, colors.gridLine);
            }
            GuiDraw.drawRect(left, top, 1, bottom - top, colors.axisLine);
            GuiDraw.drawRect(left, bottom, right - left + 1, 1, colors.axisLine);
            UiBehaviors.drawFittedSingleLine("100", left - 19, 1, 17, 9, MUTED, false, Alignment.CenterRight);
            UiBehaviors.drawFittedSingleLine("0", left - 10, bottom, 8, 9, MUTED, false, Alignment.CenterRight);
            UiBehaviors.drawFittedSingleLine("100", right - 14, bottom + 1, 18, 9, MUTED, false, Alignment.CenterRight);
            UiBehaviors.drawFittedSingleLine(
                label("ideal"),
                w - legend,
                h / 2 - 11,
                legend - 2,
                10,
                GOLD,
                false,
                Alignment.Center);
            UiBehaviors.drawFittedSingleLine(
                label("actual"),
                w - legend,
                h / 2 + 1,
                legend - 2,
                10,
                AQUA,
                false,
                Alignment.Center);
            GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LINE_BIT);
            try {
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                GL11.glLineWidth(2);
                path(r.idealPromoterX, r.idealPromoter, GOLD, left, bottom, right - left, bottom - top);
                path(r.promoterX, r.promoter, AQUA, left, bottom, right - left, bottom - top);
            } finally {
                GL11.glPopAttrib();
            }
        }

        private static void path(double[] xs, double[] ys, int color, int x, int bottom, int w, int h) {
            Tessellator mesh = Tessellator.instance;
            mesh.startDrawing(GL11.GL_LINE_STRIP);
            mesh.setColorOpaque_I(color);
            for (int i = 0; i < xs.length; i++) mesh.addVertex(x + w * xs[i] / 100, bottom - h * ys[i] / 100, 0);
            mesh.draw();
        }
    }
}
