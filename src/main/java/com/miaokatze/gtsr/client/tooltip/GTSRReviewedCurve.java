// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.tooltip;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends;
import com.miaokatze.gtsr.common.critical.CriticalPromoterPlot;
import com.miaokatze.gtsr.common.critical.CriticalStellarPolicy;
import com.miaokatze.gtsr.common.critical.CriticalTooltips;
import com.miaokatze.gtsr.common.isotope.Beam;
import com.miaokatze.gtsr.common.isotope.ThermalCycle;
import com.miaokatze.miaokatzecore.api.tooltip.component.TooltipChart;

/**
 * Share exact inputs across the curves, axis ticks and the probe; in particular don't interpolate across the TCDS
 * knees.
 */
final class GTSRReviewedCurve {

    private GTSRReviewedCurve() {}

    static TooltipChart chart(JsonObject block) {
        String title = block.get("title")
            .getAsString();
        String xLabel = block.get("xLabel")
            .getAsString();
        String yLabel = block.get("yLabel")
            .getAsString();
        JsonArray series = block.getAsJsonArray("series");
        int[] colors = new int[series.size()];
        List<String> legends = new ArrayList<>();
        for (int i = 0; i < series.size(); i++) {
            JsonObject line = series.get(i)
                .getAsJsonObject();
            legends.add(
                line.get("name")
                    .getAsString());
            colors[i] = Integer.decode(
                line.get("color")
                    .getAsString());
        }
        String model = series.get(0)
            .getAsJsonObject()
            .get("model")
            .getAsString();
        CriticalChemicalBlends.Result blend = model.startsWith("blend") ? CriticalTooltips.blendExample(5) : null;
        if ("blendPromoter".equals(model)) {
            double[][] xs = { blend.promoterX, blend.idealPromoterX };
            double[][] ys = { blend.promoter, blend.idealPromoter };
            TooltipChart paths = CriticalPromoterPlot.create(title, xLabel, yLabel, legends, colors, xs, ys);
            return paths == null ? legacyPromoter(title, xLabel, yLabel, legends, colors, xs, ys) : paths;
        }
        double max = n(block, "xMax"), probe = n(block, "probe");
        TreeSet<Double> points = new TreeSet<>();
        double[] xTicks = numbers(block.getAsJsonArray("xTicks"));
        double min = block.has("xMin") ? n(block, "xMin") : 0;
        for (double x : xTicks) if (x >= min) points.add(x);
        points.add(probe);
        // Both beam selectors use whole MeV. Sample both sides of every power step.
        boolean beam = model.startsWith("activation") || model.startsWith("proton");
        boolean saving = "stellarSaving".equals(model);
        int intervals = beam ? Math.max(1, Math.min(2000, (int) (max - min))) : 180;
        if (blend != null) intervals = blend.values.length - 1;
        if (saving) {
            intervals = CriticalStellarPolicy.MAX_PARALLEL / 1024;
            for (int parallel : new int[] { 1, 64, 128, 256, 512, 768 }) points.add((double) parallel);
        }
        for (int i = 0; i <= intervals; i++) points.add(min + (max - min) * i / intervals);
        for (JsonElement e : series) {
            JsonObject s = e.getAsJsonObject();
            for (String key : new String[] { "half", "riseEnd", "plateauEnd" }) if (s.has(key)) points.add(n(s, key));
        }
        double[] xs = points.stream()
            .mapToDouble(Double::doubleValue)
            .toArray();
        int probeIndex = Arrays.binarySearch(xs, probe);
        double[][] ys = new double[series.size()][];
        List<String> values = new ArrayList<>();
        for (int i = 0; i < series.size(); i++) {
            JsonObject s = series.get(i)
                .getAsJsonObject();
            if (blend != null) {
                ys[i] = switch (s.get("model")
                    .getAsString()) {
                    case "blendOxidation" -> blend.values;
                    case "blendOxidationIdeal" -> blend.target;
                    default -> throw new IllegalArgumentException("Unknown blend curve: " + s);
                };
            } else {
                ys[i] = new double[xs.length];
                for (int j = 0; j < xs.length; j++) ys[i][j] = value(s, xs[j]);
            }
            String reading = BigDecimal.valueOf(ys[i][probeIndex])
                .round(beam ? MathContext.UNLIMITED : new MathContext(4))
                .stripTrailingZeros()
                .toPlainString();
            values.add(saving ? reading + "%" : reading);
        }
        return TooltipChart.lines(title, xLabel, yLabel, xs, legends, ys)
            .range(max, n(block, "yMax"))
            .plot(xTicks, numbers(block.getAsJsonArray("yTicks")), probe, values, colors);
    }

    /** Core 1.0.22 accepts one ascending X axis. Draw each closed loop as two arcs sharing both endpoints. */
    static TooltipChart legacyPromoter(String title, String x, String y, List<String> names, int[] colors,
        double[][] xs, double[][] ys) {
        double[] ticks = { 0, 25, 50, 75, 100 };
        TreeSet<Double> points = new TreeSet<>();
        for (double tick : ticks) points.add(tick);
        // Each ellipse starts at its rightmost point and reaches the leftmost point at half a turn.
        for (double[] axis : xs) for (int i = 0; i <= axis.length / 2; i++) points.add(axis[i]);
        double[] axis = points.stream()
            .mapToDouble(Double::doubleValue)
            .toArray();
        double[][] arcs = new double[4][axis.length];
        for (int k = 0; k < 2; k++) {
            double[] xx = xs[k], yy = ys[k];
            int last = xx.length - 1, mid = last / 2, i = mid;
            for (int j = 0; j < axis.length; j++) {
                double at = axis[j];
                if (at < xx[mid] || at > xx[0]) {
                    arcs[2 * k][j] = arcs[2 * k + 1][j] = Double.NaN;
                    continue;
                }
                // Keep each original vertex. Interpolate only at ticks or vertices from the other loop.
                while (i > 0 && at > xx[i]) i--;
                double t = at == xx[i] ? 0 : (xx[i] - at) / (xx[i] - xx[i + 1]);
                arcs[2 * k][j] = yy[i] + t * (yy[i + 1] - yy[i]);
                arcs[2 * k + 1][j] = yy[last - i] + t * (yy[last - i - 1] - yy[last - i]);
            }
        }
        int centre = Arrays.binarySearch(axis, 50);
        List<String> readouts = new ArrayList<>();
        for (double[] arc : arcs) readouts.add(String.format(Locale.ROOT, "%.1f", arc[centre]));
        // Core wraps one reading at a time. Each half must still identify its curve on the next line.
        List<String> labels = new ArrayList<>(arcs.length);
        for (String name : names) {
            labels.add(name + "↑");
            labels.add(name + "↓");
        }
        return TooltipChart.lines(title, x, y, axis, labels, arcs)
            .range(100, 100)
            .plot(ticks, ticks, 50, readouts, new int[] { colors[0], colors[0], colors[1], colors[1] });
    }

    private static double value(JsonObject s, double x) {
        return switch (s.get("model")
            .getAsString()) {
            case "activationFactor" -> Beam.NEUTRON.coefficient(x, 600);
            case "activationLane" -> Beam.NEUTRON.power((int) x, 600, 4);
            case "activationFull" -> Beam.NEUTRON.power((int) x, 600, 4) * 32;
            case "protonFactor" -> Beam.PROTON.coefficient(x, 300);
            case "protonLane" -> Beam.PROTON.power((int) x, 300, 4);
            case "protonFull" -> Beam.PROTON.power((int) x, 300, 4) * 32;
            case "stellarSaving" -> CriticalStellarPolicy.saving(x) * 100;
            case "coreSteam" -> ThermalCycle.Setting.unpack(
                s.get("setting")
                    .getAsInt())
                .steamAt(new ThermalCycle.Fuel(6000, 8400000L, 5), x);
            case "saturation" -> n(s, "limit") * x / (x + n(s, "half"));
            case "plateauPower" -> {
                double rise = n(s, "riseEnd"), end = n(s, "plateauEnd");
                yield x <= rise ? x : x <= end ? rise : rise * Math.pow(x / end, n(s, "exponent"));
            }
            default -> throw new IllegalArgumentException("Unknown GTSR curve: " + s);
        };
    }

    private static double n(JsonObject object, String key) {
        return object.get(key)
            .getAsDouble();
    }

    private static double[] numbers(JsonArray array) {
        double[] out = new double[array.size()];
        for (int i = 0; i < out.length; i++) out[i] = array.get(i)
            .getAsDouble();
        return out;
    }
}
