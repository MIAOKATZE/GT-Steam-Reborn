// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.tooltip;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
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
        double max = n(block, "xMax"), probe = n(block, "probe");
        TreeSet<Double> points = new TreeSet<>();
        double[] xTicks = numbers(block.getAsJsonArray("xTicks"));
        double min = block.has("xMin") ? n(block, "xMin") : 0;
        for (double x : xTicks) if (x >= min) points.add(x);
        points.add(probe);
        JsonArray series = block.getAsJsonArray("series");
        String model = series.get(0)
            .getAsJsonObject()
            .get("model")
            .getAsString();
        // Both beam selectors use whole MeV. Sample both sides of every power step.
        boolean beam = model.startsWith("activation") || model.startsWith("proton");
        int intervals = beam ? Math.max(1, Math.min(2000, (int) (max - min))) : 180;
        for (int i = 0; i <= intervals; i++) points.add(min + (max - min) * i / intervals);
        for (JsonElement e : series) {
            JsonObject s = e.getAsJsonObject();
            for (String key : new String[] { "half", "riseEnd", "plateauEnd" }) if (s.has(key)) points.add(n(s, key));
        }
        double[] xs = points.stream()
            .mapToDouble(Double::doubleValue)
            .toArray();
        double[][] ys = new double[series.size()][xs.length];
        int[] colors = new int[series.size()];
        List<String> legends = new ArrayList<>(), values = new ArrayList<>();
        for (int i = 0; i < series.size(); i++) {
            JsonObject s = series.get(i)
                .getAsJsonObject();
            legends.add(
                s.get("name")
                    .getAsString());
            colors[i] = Integer.decode(
                s.get("color")
                    .getAsString());
            for (int j = 0; j < xs.length; j++) ys[i][j] = value(s, xs[j]);
            values.add(
                BigDecimal.valueOf(value(s, probe))
                    .round(beam ? MathContext.UNLIMITED : new MathContext(4))
                    .stripTrailingZeros()
                    .toPlainString());
        }
        return TooltipChart.lines(
            block.get("title")
                .getAsString(),
            block.get("xLabel")
                .getAsString(),
            block.get("yLabel")
                .getAsString(),
            xs,
            legends,
            ys)
            .range(max, n(block, "yMax"))
            .plot(xTicks, numbers(block.getAsJsonArray("yTicks")), probe, values, colors);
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
