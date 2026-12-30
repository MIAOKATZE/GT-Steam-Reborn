// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.ObserverGlass.CRIMSON;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.ICE;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.INK;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.PEARL;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.TAU;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.color;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.facet;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.sector;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.smooth;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.HEAT;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.PRISM;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.RAY;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.SPARK;

import net.minecraft.client.renderer.Tessellator;

import org.joml.Vector3d;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;

/** Local glass, ash and pressure. None of these late visual trajectories takes part in hit testing. */
final class CausalInjury {

    private CausalInjury() {}

    private static double pointAt(Vector3d from, CombatGeometry to) {
        double x = to.x - from.x, y = to.y + 1.18 - from.y, z = to.z - from.z;
        double along = Math.hypot(x, z);
        GL11.glRotated(Math.toDegrees(Math.atan2(x, z)), 0, 1, 0);
        GL11.glRotated(-Math.toDegrees(Math.atan2(y, along)), 1, 0, 0);
        return Math.hypot(along, y);
    }

    static void reflect(Vector3d from, CombatGeometry to, double t) {
        double length = pointAt(from, to);
        double front = smooth(t, 0, 4) * length, back = smooth(t, 4, 9) * length;
        try (TechniqueLight light = TechniqueLight.begin(t)) {
            if (front > back) light.tube(PRISM, ICE, .94 * smooth(t, 9, 4), 0, 0, front, 0, 0, back, .43, 1.5);
            if (t < 6) light.pulse(PEARL, .9 * smooth(t, 6, 0), 0, 0, .14, .86, 2.18);
            for (int i = 0; i < 14; i++) {
                double a = i * 2.4 + t * .1, r = .54 + t * (.09 + .03 * (i % 5));
                double x = r * Math.sin(a), y = r * Math.cos(a), z = .22 + t * .1;
                double drop = .011 * t * t;
                light.beam(
                    SPARK,
                    i % 3 == 0 ? PEARL : ICE,
                    .8 * smooth(t, 12, 1),
                    x,
                    y - drop,
                    z,
                    .63 * x,
                    .63 * y - drop,
                    .7 * z,
                    .21,
                    .11);
            }
        }
    }

    static void wound(int skill, double t, double inEye) {
        if (t < 0 || t >= 26) return;
        double scale = 1 - .74 * inEye;
        GL11.glScaled(scale, scale, scale);
        double r = .38 + .36 * smooth(t, 7, 0), life = smooth(t, 26, 15);
        if (skill == ObserverClock.CINDER) {
            // Dark ash remains readable against the blast, even when the sky is bright.
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            Tessellator ash = Tessellator.instance;
            ash.startDrawingQuads();
            for (int i = 0; i < 74; i++) {
                double q = (t - i % 6) / 17;
                if (q < 0 || q >= 1) continue;
                double a = 2.39996 * i + q, radius = (.36 + .094 * (i % 7)) * (1 + .88 * q);
                color(i % 4 == 0 ? 0xdc5429 : 0x291b30, .91 * (1 - q * q));
                double h = .93 - (i % 11) * .18 + 1.56 * q * q;
                facet(radius * Math.cos(a), h, radius * Math.sin(a), .12 * (1 - q), .15, a + t * .19);
            }
            ash.draw();
        } else if (skill == ObserverClock.IMPLOSION) {
            double radius = pressureRadius(t);
            double fade = smooth(t, 15, 7);
            if (fade > 0) {
                Tessellator b = Tessellator.instance;
                b.startDrawingQuads();
                membrane(b, radius, radius * .95, 0, t, fade);
                b.draw();
            }
        } else if (skill == ObserverClock.LANCE) {
            GL11.glRotated(-90, 1, 0, 0);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            Tessellator b = Tessellator.instance;
            b.startDrawingQuads();
            color(INK, .91 * life);
            sector(0, TAU, 0, r, 0, 40);
            color(0xff4483, .72 * life);
            sector(0, TAU, r, r + .12, 0, 40);
            for (int i = 0; i < 14; i++) {
                double a = i * TAU / 14;
                double x = r * Math.sin(a), z = r * Math.cos(a);
                for (int k = 1; k <= 4; k++) {
                    double d = r + .21 * k * life, angle = a + .16 * Math.sin(i + k * 2.11);
                    double u = d * Math.sin(angle), v = d * Math.cos(angle);
                    color(i % 2 == 0 ? PEARL : 0xff426d, .84 * life);
                    ObserverGlass.strip(x, z, u, v, .066 - k * .011, 0);
                    x = u;
                    z = v;
                }
            }
            b.draw();
        }
        try (TechniqueLight light = TechniqueLight.begin(t)) {
            if (skill == ObserverClock.CINDER) {
                kindle(light, t, inEye);
                embers(light, t);
            } else if (skill == ObserverClock.IMPLOSION) collapse(light, t);
            else {
                ObserverFields.arc(light, 0xffb999, .86 * life, 0, TAU, r + .03, .21, 0, 40);
                for (int i = 0; i < 18; i++) {
                    double a = i * 2.39996, x = Math.sin(a), z = Math.cos(a), d = r + .32 + (i % 4) * .21;
                    light.beam(SPARK, CRIMSON, .72 * life, r * x, .012, r * z, d * x, .012, d * z, .12, .07);
                }
            }
        }
    }

    static double ignition(double age) {
        // The wound flares before the three late trails ever leave the iris.
        return smooth(age, -1, 2.5) * smooth(age, ObserverClock.AFTER, 5);
    }

    private static void kindle(TechniqueLight light, double t, double inEye) {
        double heat = ignition(t);
        if (heat <= 0) return;
        if (inEye > 0) {
            // View space is scaled by wound(). Keep the reticle and the incoming cause clear.
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 0; i < 5; i++) {
                    double x = side * (1.16 + i * .37);
                    double tip = -.9 + heat * (.97 + .49 * Math.sin(i * 7.43 + t * .84));
                    light.beam(HEAT, 0xff6419, .75 * heat, x, -1.96, 0, x + side * .28, tip, 0, .46, .04);
                }
            }
            return;
        }
        // Each tongue has a yellow root and a cooler, twisting tip. Anchor to the original wound, even after knockback.
        for (int i = 0; i < 16; i++) {
            double phase = i * 2.39996, a = phase + t * .14;
            double radius = .49 + .23 * Math.sin(t * .52 + phase);
            double x = Math.cos(a) * radius, z = Math.sin(a) * radius;
            double curl = .53 * Math.sin(phase + .81 * t);
            double mx = x + curl * z, mz = z - curl * x;
            double height = heat * (2.68 + .87 * Math.cos(phase * 3 - .66 * t));
            double h = -.93 + height * .51;
            light.beam(HEAT, 0xff5412, .84 * heat, x, -1.04, z, mx, h, mz, .51, .31);
            light.beam(SPARK, 0xffbe40, .84 * heat, x, -1.04, z, mx, h, mz, .25, .06);
            light.beam(HEAT, 0xff7015, .89 * heat, mx, h, mz, x * .49, height - .93, z * .49, .32, .018);
        }
        light.pulse(0xff8124, .84 * heat, 0, -.72, 0, .66, 2.1);
    }

    private static void embers(TechniqueLight light, double t) {
        // The ash falls before the fire ever leaves the eye.
        for (int i = 0; i < 60; i++) {
            double u = (t - i % 7) / 19;
            if (u < 0 || u >= 1) continue;
            double a = i * 2.39996, r = .55 + .81 * u;
            double y = .93 - (i % 11) * .17 + (.4 + i % 3) * u - 1.71 * u * u;
            double x = Math.sin(a + u) * r, z = Math.cos(a + u) * r;
            light.beam(
                HEAT,
                i % 3 == 0 ? 0xffbb72 : 0xff6433,
                .84 * (1 - u * u),
                x,
                y - .07,
                z,
                x + .09 * u,
                y + .34,
                z,
                .19,
                .04);
        }
    }

    static double pressureRadius(double age) {
        return 1.47 - .66 * smooth(age, 0, 4) + 1.7 * smooth(age, 5, 12);
    }

    /** Translucent pressure shell. Z is the original eye-to-wound axis before the ray rotation. */
    private static void membrane(Tessellator b, double radius, double depth, double z, double t, double fade) {
        for (int row = 0; row < 12; row++) {
            double a = (row - 6) * Math.PI / 12, h = a + Math.PI / 12;
            double r0 = radius * Math.cos(a), r1 = radius * Math.cos(h);
            double y0 = z + depth * Math.sin(a), y1 = z + depth * Math.sin(h);
            double u = 0, v = 1;
            for (int j = 1; j <= 24; j++) {
                double phi = TAU * j / 24;
                double x = Math.sin(phi), y = Math.cos(phi);
                double wave = .5 + .5 * Math.sin(3 * phi + row * 1.27 - t);
                double rim = Math.max(0, 1 - Math.abs(row - 5.5) * .44);
                color(wave > .83 ? 0xffcf77 : 0x86f6df, (.032 + wave * wave * .126 + rim * rim * .27) * fade);
                b.addVertex(u * r0, v * r0, y0);
                b.addVertex(x * r0, y * r0, y0);
                b.addVertex(x * r1, y * r1, y1);
                b.addVertex(u * r1, v * r1, y1);
                u = x;
                v = y;
            }
        }
    }

    private static void collapse(TechniqueLight light, double t) {
        // The pressure first points inward. The head of each streak reverses as the shell gives way.
        double close = smooth(t, 0, 4), burst = smooth(t, 4, 18), fade = smooth(t, 23, 5);
        double r = 1.77 - 1.61 * close + 3.2 * burst;
        double turn = smooth(t, 3, 5), tip = r + .73 * turn, tail = r + .73 * (1 - turn);
        for (int i = 0; i < 38; i++) {
            double a = i * 2.39996, y = 2 * (i + .5) / 38 - 1, ring = Math.sqrt(1 - y * y);
            double x = Math.cos(a) * ring, z = Math.sin(a) * ring;
            light.beam(
                SPARK,
                i % 3 == 0 ? PEARL : ICE,
                .56 * fade,
                x * tip,
                y * tip,
                z * tip,
                x * tail,
                y * tail,
                z * tail,
                .22,
                .08);
        }
        double height = .44 * (1 - close + burst);
        ObserverFields.arc(light, ICE, .74 * fade, 0, TAU, r, .15, height, 40);
        ObserverFields.arc(light, 0x8c9bff, .61 * fade, 0, TAU, r, .15, -height, 40);
    }

    static void release(int skill, Vector3d from, CombatGeometry to, double t, boolean empty) {
        double length = pointAt(from, to);
        if (length < .01 || t >= 30) return;
        if (skill == ObserverClock.IMPLOSION && t < 22) {
            Tessellator b = Tessellator.instance;
            b.startDrawingQuads();
            for (int i = 0; i < 3; i++) {
                double u = (t - 2 * i) / 17;
                if (u < 0 || u > 1) continue;
                double radius = .84 + 3.36 * u;
                membrane(b, radius, .41 * radius, length * 1.23 * u, t - 2 * i, smooth(u, 1, .72) * .66);
            }
            b.draw();
        }
        if (skill != ObserverClock.CINDER) GL11.glRotated(-90, 1, 0, 0);
        try (TechniqueLight light = TechniqueLight.begin(t)) {
            if (skill == ObserverClock.CINDER) burn(light, length, t);
            else if (skill == ObserverClock.IMPLOSION) pressure(light, length, t);
            else pierce(light, length, t, empty);
        }
    }

    private static void burn(TechniqueLight light, double length, double t) {
        // Sample head, midpoint and tail on one helix per flame, in the real eye-to-target frame.
        if (t < 8) light.pulse(0xff9937, .97 * smooth(t, 8, 1), 0, 0, .27, .93, 2.4);
        for (int i = 0; i < 4; i++) {
            double phase = t - i, u = Math.min(1.1, phase / 12), v = Math.max(0, (phase - 9) / 12);
            if (u <= v) continue;
            double mid = (u + v) * .5, seed = i * TAU / 4;
            double a = seed + 3.2 * u, b = seed + 3.2 * mid, c = seed + 3.2 * v;
            double r = .22 + 1.04 * u, s = .22 + 1.04 * mid, w = .22 + 1.04 * v;
            light.curve(
                HEAT,
                (i & 1) == 0 ? 0xffad4c : 0xff6427,
                .76 * smooth(phase, 0, 3) * smooth(phase, 22, 15),
                r * Math.cos(a),
                r * Math.sin(a),
                length * u,
                s * Math.cos(b),
                s * Math.sin(b),
                length * mid,
                w * Math.cos(c),
                w * Math.sin(c),
                length * v,
                .69 + .24 * mid,
                1.94);
        }
    }

    private static void pressure(TechniqueLight light, double length, double t) {
        for (int n = 0; n < 3; n++) {
            double u = (t - n * 2) / 17;
            if (u < 0 || u >= 1) continue;
            double r = .84 + 3.36 * u, z = -length * (1.23 * u);
            double strength = smooth(u, 1, .73) * (1 - .12 * n);
            ObserverFields.arc(light, n == 1 ? 0xffcf77 : 0x86f6df, .79 * strength, 0, TAU, r, .24 + .11 * u, z, 48);
            for (int k = 0; k < 12; k++) {
                double a = k * TAU / 12 + u;
                double x = Math.sin(a) * r, y = Math.cos(a) * r;
                light.beam(SPARK, ICE, .49 * strength, x, z, y, .83 * x, z + 1.4, .83 * y, .18, .06);
            }
        }
    }

    private static void pierce(TechniqueLight light, double length, double t, boolean empty) {
        double charge = smooth(t, -.4, 2) * smooth(t, 26, 10);
        if (charge <= 0) return;
        double end = -(length + 5.3) * smooth(t, -1, 3);
        double width = (.84 + .053 * Math.cos(t * 1.77)) * charge;
        int colour = empty ? 0x90a3af : 0xff4089;
        for (int i = 0; i < 6; i++) {
            double u = (i / 6.0 + t * .077) % 1;
            double r = width * (.8 + 1.14 * u);
            ObserverFields.arc(light, colour, .59 * charge, 0, TAU, r, .16, u * end, 24);
        }
        // The broad halo lights only what the shaft passes. The fine core is not a second surface light.
        light.tube(RAY, colour, .94 * charge, 0, end, 0, 0, 0, 0, width * 1.98, 2.94);
        light.tube(RAY, empty ? ICE : 0xffc579, .86 * charge, 0, end, 0, 0, 0, 0, width * .72, 0);
        light.pulse(colour, 1.08 * charge, 0, -.23, 0, 1.26, 2.2);
        for (int i = 0; i < 17; i++) {
            double a = i * TAU / 17 + t * .05;
            double x = width * Math.sin(a), z = width * Math.cos(a);
            double q = (t * .16 + i / 17.0) % 1;
            double fade = smooth(q, 0, .12) * smooth(q, 1, .76);
            double v = Math.max(0, q - .36);
            light.beam(
                SPARK,
                i % 2 == 0 ? PEARL : colour,
                .37 * charge * fade,
                x,
                end * q,
                z,
                x * 1.34,
                end * v,
                z * 1.34,
                .26,
                .15);
        }
    }
}
