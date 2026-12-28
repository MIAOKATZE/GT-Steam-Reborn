// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.ObserverGlass.ICE;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.PEARL;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.TAU;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.color;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.sector;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.smooth;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.EDGE;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.PRISM;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.RAY;

import net.minecraft.client.renderer.Tessellator;

import org.joml.Vector3d;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverPattern;

/** A dark objective on the real iris. Eight independent bevels move with the detached shutter bones. */
final class ObserverEclipse {

    private static final int ROSE = 0xff427b, RIM = 0xffad9a;
    private static final double HALF = Math.toRadians(ObserverPattern.HALF_LEAF);

    private ObserverEclipse() {}

    static double radius(double t) {
        double close = smooth(t, 60, 112);
        return 10 + (22 - 13 * close + 6 * ObserverMotion.crown(t)) * smooth(t, 6, 44) * smooth(t, 172, 154);
    }

    /** Model space, behind the moving pupil. A raised rim and a dark centre make the changing aperture legible. */
    static void lens(double t) {
        double weight = smooth(t, 6, 41) * smooth(t, 172, 154);
        if (weight < .002) return;
        double r = radius(t), aperture = 6.9 + 2.6 * smooth(t, 60, 112);
        double flash = slam(t);
        Tessellator b = Tessellator.instance;
        b.startDrawingQuads();
        for (int i = 0; i < 8; i++) {
            double axis = TAU * i / 8;
            double start = axis - .384, end = axis + .384;
            color((i & 1) == 0 ? 0x190f25 : 0x271127, .92 * weight);
            sector(start, end, aperture, r, 1, 12);
            color(0x9d2853, .73 * weight);
            sector(start, end, .87 * r, .95 * r, 1.17, 12);
            color(ROSE, .92 * weight);
            sector(start, end, r - .69, r, 1.41, 12);
            color(PEARL, weight);
            sector(start, axis, r - .26, r + .11, 1.48, 6);
            double sweep = axis - .33 + .66 * smooth(t, 57, 112);
            color(0xff9697, (.57 + .31 * flash) * weight);
            sector(sweep - .03, sweep + .03, aperture, r - .28, 1.7, 2);
        }
        // Two counter-rotating banks of glass around the objective only. No particles over floor gaps.
        for (int i = 0; i < 72; i++) {
            double layer = (i & 1) == 0 ? 1 : -1;
            double a = i * TAU / 72 + layer * (.034 * t + .57 * flash);
            double wave = Math.sin(.164 * t + 1.31 * i);
            double d = r + 2.7 + 1.65 * wave + layer * 2 + 4 * flash;
            double z = 3 + layer * 1.7 + 2 * wave;
            color(i % 9 == 0 ? ICE : layer < 0 ? RIM : ROSE, weight * (.68 + .27 * wave));
            ObserverGlass.ray(
                d * Math.sin(a),
                z,
                d * Math.cos(a),
                (d + layer) * Math.sin(a + layer * .123),
                z + 1.5,
                (d + layer) * Math.cos(a + layer * .123),
                .42 + .31 * flash,
                .06);
        }
        color(PEARL, .95 * weight);
        sector(0, TAU, aperture - .42, aperture, 2, 72);
        b.draw();
        try (TechniqueLight light = TechniqueLight.begin(t)) {
            ObserverFields.arc(light, ROSE, weight, 0, TAU, r, 3.6, 1.55, 96);
            ObserverFields.arc(light, RIM, weight, 0, TAU, aperture, 1.8 + flash * 3, 2.13, 64);
            for (int i = 0; i < 64; i++) {
                double a = TAU * i / 64 - .078 * t;
                double arm = r + 1 + 1.57 * Math.sin(2.4 * i + .16 * t);
                double length = ((i & 7) == 0 ? 7.6 : 2.7) * weight;
                double x = arm * Math.sin(a), z = arm * Math.cos(a);
                light.beam(
                    PRISM,
                    (i & 7) == 0 ? ICE : ROSE,
                    weight,
                    x,
                    1,
                    z,
                    x + length * Math.sin(a + .7),
                    3,
                    z + length * Math.cos(a + .7),
                    .73,
                    .08);
            }
        }
    }

    /** A scythe's cutting edge is low. Its spine is high enough to read from the player's own eye level. */
    static void steel(double t) {
        double fade = smooth(t, 46, 60) * smooth(t, 118, 112);
        if (fade <= 0) return;
        double outer = ObserverPattern.outer(t), inner = outer - ObserverPattern.DEPTH;
        Tessellator b = Tessellator.instance;
        for (int blade = 0; blade < 8; blade++) {
            double axis = blade * TAU / 8;
            for (int j = -8; j < 8; j++) {
                double a = axis + HALF * j / 8, c = axis + HALF * (j + 1) / 8;
                double x = Math.sin(a), z = Math.cos(a), u = Math.sin(c), v = Math.cos(c);
                double h = crest(j), k = crest(j + 1);
                color((j & 1) == 0 ? 0x662149 : 0x3c2450, .69 * fade);
                b.addVertex(x * inner, .33, z * inner);
                b.addVertex(x * (outer - 1), h, z * (outer - 1));
                b.addVertex(u * (outer - 1), k, v * (outer - 1));
                b.addVertex(u * inner, .33, v * inner);
                color(0xff6278, .48 * fade);
                b.addVertex(x * (outer - 1), h, z * (outer - 1));
                b.addVertex(x * outer, .38, z * outer);
                b.addVertex(u * outer, .38, v * outer);
                b.addVertex(u * (outer - 1), k, v * (outer - 1));
            }
        }
    }

    private static double crest(int step) {
        return .53 + 2.54 * (1 - step * step / 64.);
    }

    private static double slam(double t) {
        int at = ObserverClock.contact(ObserverClock.ECLIPSE, t < 146 ? 1 : 2);
        return smooth(t, at - 5, at) * smooth(t, at + 11, at);
    }

    /** Bevel, spine and the film pulled back up by the real blades before each strike. */
    static void cut(TechniqueLight light, Vector3d eye, double t) {
        double live = smooth(t, 46, 60) * smooth(t, 118, 112);
        double crown = ObserverMotion.crown(t), recoil = slam(t);
        if (live + crown + recoil <= 0) return;
        double outer = ObserverPattern.outer(t), inner = outer - ObserverPattern.DEPTH;
        for (int blade = 0; blade < 8; blade++) {
            double a = blade * TAU / 8, x = Math.sin(a), z = Math.cos(a);
            if (live > 0) {
                ObserverFields.arc(light, ROSE, live, a - HALF, a + HALF, inner, .88, .3, 16);
                ObserverFields.arc(light, PEARL, live, a - HALF, a + HALF, inner, .18, .37, 16);
                for (int j = -8; j < 8; j++) {
                    double left = a + HALF * j / 8, right = a + HALF * (j + 1) / 8;
                    light.beam(
                        EDGE,
                        RIM,
                        live,
                        Math.sin(left) * (outer - 1),
                        crest(j),
                        Math.cos(left) * (outer - 1),
                        Math.sin(right) * (outer - 1),
                        crest(j + 1),
                        Math.cos(right) * (outer - 1),
                        .18,
                        .18);
                }
                light.pulse(ROSE, live, inner * x, .39, inner * z, .85, 2.15);
            }
            double r = ObserverMotion.bladeRadius(t), y = ObserverMotion.bladeHeight(t);
            double tension = .39 * live + .7 * crown + .85 * recoil;
            light.beam(RAY, ROSE, tension, eye.x, eye.y, eye.z, x * r, y, z * r, .17, .4);
            if (crown + recoil <= 0) continue;
            light.tube(PRISM, RIM, crown + recoil, x * r, y, z * r, x * r, .15, z * r, .58, 2.4);
            double start = ObserverPattern.ringInner(ObserverClock.ECLIPSE, t < 146 ? 1 : 2);
            light.beam(RAY, PEARL, recoil, x * start, .18, z * start, x * r, y, z * r, .15, 1.1);
        }
    }
}
