// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import java.util.List;
import java.util.function.Supplier;

import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.miaokatze.miaoui.widget.MiaoCharts.MiaoFunctionChart;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class CriticalTerminalCharts {

    private CriticalTerminalCharts() {}

    static double interpolate(double[] curve, double fraction) {
        double at = Math.max(0, Math.min(1, fraction)) * (curve.length - 1);
        int low = (int) at;
        return curve[low] + (at - low) * (curve[Math.min(low + 1, curve.length - 1)] - curve[low]);
    }

    static MiaoFunctionChart add(CriticalTerminalPanel ui, String name, String axis, int x, int y, int w, int h,
        double maxX, double maxY, double at, Supplier<List<MiaoFunctionChart.Series>> series) {
        return add(ui, null, name, axis, x, y, w, h, maxX, maxY, at, series);
    }

    static MiaoFunctionChart add(CriticalTerminalPanel ui, ParentWidget<?> host, String name, String axis, int x, int y,
        int w, int h, double maxX, double maxY, double at, Supplier<List<MiaoFunctionChart.Series>> series) {
        MiaoFunctionChart chart = new MiaoFunctionChart(ui.skin, axis, "", 0, maxX, 0, maxY, at, series).name(name)
            .pos(x, y)
            .size(w, h);
        Pointer pointer = new Pointer(chart, maxX).name(name + "_probe")
            .pos(x, y)
            .size(w, h);
        chart.background(
            (ctx, px, py, width, height, theme) -> { if (pointer.isHovering() && !pointer.pinned) pointer.sample(); });
        if (host == null) {
            ui.add(chart);
            ui.add(pointer);
        } else {
            host.child(chart)
                .child(pointer);
            if (host.isValid()) host.scheduleResize();
        }
        return chart;
    }

    /**
     * Core 1.0.22 subtracts the widget origin from already-local mouse coordinates. Keep native plotting and values.
     */
    private static final class Pointer extends Widget<Pointer> implements Interactable {

        final MiaoFunctionChart chart;
        final double maxX;
        boolean pinned;

        Pointer(MiaoFunctionChart chart, double maxX) {
            this.chart = chart;
            this.maxX = maxX;
        }

        void sample() {
            int x = getContext().getAbsMouseX() - getArea().x - 24;
            double u = maxX * x / (getArea().width - 30);
            chart.setProbeX(maxX > 1000 ? Math.round(u) : Math.round(u * 2) * .5);
        }

        @Override
        public Result onMousePressed(int button) {
            if (button == 0) {
                sample();
                pinned = true;
                return Result.SUCCESS;
            }
            if (button == 1) {
                pinned = false;
                return Result.SUCCESS;
            }
            return Result.IGNORE;
        }

        @Override
        public void onMouseDrag(int button, long elapsed) {
            if (button == 0) sample();
        }
    }
}
