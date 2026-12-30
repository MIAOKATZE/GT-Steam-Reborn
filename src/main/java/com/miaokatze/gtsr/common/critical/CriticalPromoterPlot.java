// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import java.lang.reflect.Method;
import java.util.List;

import com.miaokatze.miaokatzecore.api.tooltip.component.TooltipChart;

/** The 2.9.0 baseline ships Core 1.0.22, whose line charts require a single strictly increasing x axis. */
public final class CriticalPromoterPlot {

    private static final Method PATHS = lookup(
        "paths",
        String.class,
        String.class,
        String.class,
        double[][].class,
        List.class,
        double[][].class);
    private static final Method COLORS = lookup("colors", int[].class);

    private CriticalPromoterPlot() {}

    private static Method lookup(String name, Class<?>... parameters) {
        try {
            return TooltipChart.class.getMethod(name, parameters);
        } catch (NoSuchMethodException earlierCore) {
            return null;
        }
    }

    /** Returns null only when the installed Core needs the original ordered-line representation. */
    public static TooltipChart create(String title, String xAxis, String yAxis, List<String> legends, int[] colors,
        double[][] xs, double[][] ys) {
        if (PATHS == null || COLORS == null) return null;
        try {
            TooltipChart chart = (TooltipChart) PATHS.invoke(null, title, xAxis, yAxis, xs, legends, ys);
            return (TooltipChart) COLORS.invoke(chart.range(100, 100), (Object) colors);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Failed to construct a Core parametric plot", error);
        }
    }
}
