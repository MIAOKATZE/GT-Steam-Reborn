// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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

    /** Eight hooked vanes wind down into the iris, then peel apart on each impact. */
    static void lens(double t) {
        double weight = smooth(t, 6, 41) * smooth(t, 172, 154);
        if (weight < .002) return;
        double r = radius(t), close = smooth(t, 60, 112);
        double flash = slam(t), lift = ObserverMotion.crown(t);
        double aperture = 7.2 + 1.8 * lift - 1.2 * flash;
        double twist = .38 + .85 * close - .91 * flash;
        double spin = .28 * lift - .51 * flash;
        Tessellator b = Tessellator.instance;
        b.startDrawingQuads();
        for (int i = 0; i < 8; i++) {
            double axis = TAU * i / 8 + spin;
            boolean high = (i & 1) == 0;
            double reach = r * (high ? 1.15 : .88) + 6 * flash;
            double depth = high ? 8 * lift - 3 : 8 - 13 * lift;
            double x = Math.sin(axis), z = Math.cos(axis);
            double h = 2, previous = aperture, width = .32;
            for (int j = 1; j <= 12; j++) {
                double s = j / 12., a = axis + twist * s * s;
                double u = Math.sin(a), v = Math.cos(a);
                double d = aperture + (reach - aperture) * s;
                double y = 2 + depth * s + (4 + 9 * flash) * s * s;
                double w = (.32 + .34 * s) * (1 - s * s);
                color(high ? 0x361630 : 0x171126, .91 * weight);
                vane(b, x, z, previous, h, width, u, v, d, y, w, -1, .24);
                color(high ? 0x961f48 : 0x672043, .85 * weight);
                vane(b, x, z, previous, h, width, u, v, d, y, w, .24, .84);
                color(high ? PEARL : RIM, weight);
                vane(b, x, z, previous, h, width, u, v, d, y, w, .84, 1);
                x = u;
                z = v;
                h = y;
                previous = d;
                width = w;
            }
        }
        color(0x260d24, .86 * weight);
        sector(0, TAU, 4.4, aperture, 3, 56);
        color(PEARL, weight);
        sector(0, TAU, aperture - .52, aperture, 3.2, 56);
        b.draw();
        try (TechniqueLight light = TechniqueLight.begin(t)) {
            ObserverFields.arc(light, ROSE, weight, 0, TAU, aperture, 3 + flash * 4, 3.4, 56);
            // Oblique orbits pass behind the case and cross in front of the objective.
            for (int side = -1; side <= 1; side += 2) {
                double orbit = r + (side > 0 ? 2 : 5) + 10 * flash;
                double tilt = side * (.72 + .57 * lift);
                double sn = Math.sin(tilt), cs = Math.cos(tilt);
                double theta = side * (.058 * t + .7 * flash);
                double x = orbit * Math.sin(theta), z = orbit * Math.cos(theta);
                for (int k = 1; k <= 64; k++) {
                    double a = theta + k * TAU / 64;
                    double u = orbit * Math.sin(a), v = orbit * Math.cos(a);
                    double tail = (k % 16) / 16.;
                    int tint = side > 0 ? ROSE : ICE;
                    light.beam(
                        EDGE,
                        tint,
                        weight * (.34 + .66 * tail),
                        x,
                        sn * z,
                        cs * z,
                        u,
                        sn * v,
                        cs * v,
                        1 + 2 * tail,
                        1 + 2 * tail);
                    if (k % 4 == 0) {
                        double scale = k % 16 == 0 ? 1.32 + .23 * flash : 1.1;
                        light.beam(
                            PRISM,
                            k % 16 == 0 ? PEARL : tint,
                            weight,
                            x,
                            sn * z,
                            cs * z,
                            u * scale,
                            sn * v * scale,
                            cs * v * scale,
                            1.24,
                            0);
                    }
                    x = u;
                    z = v;
                }
            }
        }
    }

    private static void vane(Tessellator b, double x, double z, double r, double h, double width, double u, double v,
        double d, double y, double w, double start, double end) {
        b.addVertex(r * (x + z * width * start), h, r * (z - x * width * start));
        b.addVertex(d * (u + v * w * start), y, d * (v - u * w * start));
        b.addVertex(d * (u + v * w * end), y, d * (v - u * w * end));
        b.addVertex(r * (x + z * width * end), h, r * (z - x * width * end));
    }

    /** This light shares the pupil's actual line of sight, including its narrowing at lock. */
    static void glint(double t) {
        double weight = smooth(t, 12, 38) * smooth(t, 172, 154);
        if (weight < .002) return;
        double burst = slam(t) + smooth(t, 52, 60) * smooth(t, 70, 60);
        double reach = 8 + 21 * burst;
        try (TechniqueLight light = TechniqueLight.begin(t)) {
            light.beam(RAY, ROSE, weight, 0, 0, -reach, 0, 0, reach, 6, 6);
            light.beam(EDGE, PEARL, weight, 0, .2, -reach, 0, .2, reach, 1.5, 1.5);
            light.beam(PRISM, ICE, weight * (.4 + .6 * burst), -reach * 1.6, 0, 0, reach * 1.6, 0, 0, 1.4, 1.4);
        }
    }

    /** The gaps only exist during compression. Erase their guides before the full-circle warning. */
    static double guide(double t) {
        int lock = ObserverClock.lock(ObserverClock.ECLIPSE, 1);
        return smooth(t, 4, 26) * smooth(t, lock, lock - 5);
    }

    static double gap(int blade) {
        return (blade + .5) * TAU / 8;
    }

    private static void corridor(int blade, double inner, double fade) {
        double a = gap(blade), x = Math.sin(a), z = Math.cos(a);
        double start = ObserverPattern.outer(ObserverClock.through(ObserverClock.ECLIPSE, 0)) - ObserverPattern.DEPTH;
        double pitch = (ObserverPattern.outer(0) - start) / 20;
        for (int j = 0; j < 20; j++) {
            double r = start + j * pitch, end = r + pitch * .65;
            double focus = smooth(Math.abs(r - inner), 7, 0);
            color(0x083448, .82 * fade);
            ObserverGlass.strip(x * r, z * r, x * end, z * end, .23, .084);
            color(ICE, (.63 + .37 * focus) * fade);
            ObserverGlass.strip(x * r, z * r, x * end, z * end, .079 + .073 * focus, .096);
        }
    }

    /** Fold each sector into a long black face, a raised red spine and a white-hot bevel at floor level. */
    static void steel(double t, double eyeX, double eyeY, double eyeZ) {
        double fade = metal(t), path = guide(t);
        if (fade + path <= 0) {
            for (int beat = 1; beat <= 2; beat++)
                fissures(beat, t - ObserverClock.contact(ObserverClock.ECLIPSE, beat));
            return;
        }
        double outer = ObserverPattern.outer(t), inner = outer - ObserverPattern.DEPTH;
        double rise = smooth(t, 42, 60), sweep = highlight(t);
        for (int blade = 0; blade < 8; blade++) {
            if (path > 0) corridor(blade, inner, path);
            if (fade <= 0) continue;
            double axis = blade * TAU / 8;
            // Keep the two low cutting edges legible when the player is inside this blade's raised back.
            double across = eyeX * Math.cos(axis) - eyeZ * Math.sin(axis);
            double along = eyeX * Math.sin(axis) + eyeZ * Math.cos(axis);
            double near = Math.max(0, Math.abs(across) - outer * Math.sin(HALF));
            double end = Math.max(0, Math.max(inner - along, along - outer));
            double height = Math.max(0, eyeY - 3);
            double body = fade * smooth(near * near + end * end + height * height, 1, 25);
            double x = Math.sin(axis - HALF), z = Math.cos(axis - HALF);
            for (int j = -8; j < 8; j++) {
                double a = axis + HALF * (j + 1) / 8;
                double u = Math.sin(a), v = Math.cos(a);
                double h = crest(j), k = crest(j + 1);
                double p = .39 + h * .31 * rise, q = .39 + k * .31 * rise;
                boolean lit = (j < 0 ? -j - 1 : j) % 4 < 2;
                double gleam = smooth(Math.abs(Math.abs(j + .5) - sweep), 1.7, 0);
                color(lit ? 0x970027 : 0x5e0b2a, .79 * body);
                fold(x, z, u, v, outer, .28, .28, outer - 1, h, k);
                // A broken plane in the black steel catches the moving reflection on both flanks.
                color(lit ? 0x261c3b : 0x120e22, .66 * body);
                fold(x, z, u, v, outer - 1, h, k, inner + 4.1, p, q);
                color(lit ? 0x6a2448 : 0x371731, .72 * body);
                fold(x, z, u, v, inner + 4.1, p, q, inner + 1.4, .66, .66);
                if (gleam > .002) {
                    color(0xffbfa4, gleam * body * .62);
                    fold(x, z, u, v, inner + 4.1, p, q, inner + 3.83, .9 * p + .066, .9 * q + .066);
                }
                color(0xec1749, .88 * fade);
                fold(x, z, u, v, inner + 1.4, .66, .66, inner + .29, .32, .32);
                color(PEARL, .96 * fade);
                fold(x, z, u, v, inner + .29, .32, .32, inner, .14, .14);
                x = u;
                z = v;
            }
        }
    }

    private static void fold(double x, double z, double u, double v, double from, double h, double k, double to,
        double y, double w) {
        Tessellator b = Tessellator.instance;
        b.addVertex(x * from, h, z * from);
        b.addVertex(u * from, k, v * from);
        b.addVertex(u * to, w, v * to);
        b.addVertex(x * to, y, z * to);
    }

    private static double metal(double t) {
        int lock = ObserverClock.lock(ObserverClock.ECLIPSE, 1);
        int hit = ObserverClock.contact(ObserverClock.ECLIPSE, 0);
        return smooth(t, hit - 18, hit) * smooth(t, lock + 4, lock);
    }

    private static double crest(int step) {
        return .58 + ((step & 3) == 0 ? 3.16 : 2.23) * (1 - step * step / 64.);
    }

    private static double highlight(double t) {
        return 4 - 4 * Math.cos((t - ObserverClock.contact(ObserverClock.ECLIPSE, 0)) * .24);
    }

    private static double slam(double t) {
        int at = ObserverClock.contact(ObserverClock.ECLIPSE, t < 146 ? 1 : 2);
        return smooth(t, at - 5, at) * smooth(t, at + 11, at);
    }

    /** The inner slam folds inwards. The outer slam tears outwards, through four rows of loose paving. */
    static double wave(int beat, double age) {
        double inner = ObserverPattern.ringInner(ObserverClock.ECLIPSE, beat);
        double outer = ObserverPattern.ringOuter(ObserverClock.ECLIPSE, beat);
        // Leave a small margin for the black rim of the split even at the narrow end.
        double q = Math.min(7.75, Math.max(.25, age)) / 8;
        return inner + (outer - inner) * (beat == 1 ? 1 - q : q);
    }

    private static void fissures(int beat, double age) {
        if (age <= 0 || age >= 16) return;
        double fade = smooth(age, 16, 7);
        int tint = beat == 1 ? 0xff4a68 : 0xffaf52;
        for (int i = 0; i < 16; i++) {
            double axis = (i / 2) * TAU / 8, side = (i & 1) == 0 ? -1 : 1;
            double a = axis + side * .11, r = wave(beat, 0);
            double x = Math.sin(a) * r, z = Math.cos(a) * r;
            for (int j = 1; j <= 8 && age > j - 1; j++) {
                double next = axis + side * (.17 + .085 * Math.sin(i * 1.7 + j * 3.71));
                a += (next - a) * Math.min(1, age - j + 1);
                r = wave(beat, Math.min(j, age));
                double u = Math.sin(a) * r, v = Math.cos(a) * r;
                split(x, z, u, v, .38 - .021 * j, tint, fade);
                if (j == 3 || j == 6) {
                    double fork = a + side * .17 * Math.min(1, age - j + 1);
                    split(x, z, Math.sin(fork) * r, Math.cos(fork) * r, .16, tint, fade);
                }
                x = u;
                z = v;
            }
        }
    }

    private static void split(double x, double z, double u, double v, double width, int tint, double fade) {
        color(0x130919, .97 * fade);
        ObserverGlass.strip(x, z, u, v, width, .084);
        color(tint, fade);
        ObserverGlass.strip(x, z, u, v, width * .33, .098);
    }

    /** Bevel, spine and the film pulled back up by the real blades before each strike. */
    static void cut(TechniqueLight light, Vector3d eye, double t) {
        double live = metal(t);
        double crown = ObserverMotion.crown(t), recoil = slam(t);
        if (live + crown + recoil <= 0) return;
        double outer = ObserverPattern.outer(t), inner = outer - ObserverPattern.DEPTH;
        double r = ObserverMotion.bladeRadius(t), y = ObserverMotion.bladeHeight(t);
        double tension = .39 * live + .7 * crown + .85 * recoil;
        double focus = highlight(t);
        int beat = t < 146 ? 1 : 2;
        double age = t - ObserverClock.contact(ObserverClock.ECLIPSE, beat);
        double start = ObserverPattern.ringInner(ObserverClock.ECLIPSE, beat);
        int tint = beat == 1 ? ROSE : 0xff843d;
        if (age >= 0 && age < 8) {
            ObserverFields.arc(light, tint, smooth(age, 8, 4), 0, TAU, wave(beat, age), 1.04, .16, 96);
        }
        for (int blade = 0; blade < 8; blade++) {
            double a = blade * TAU / 8, x = Math.sin(a), z = Math.cos(a);
            if (live > 0) {
                ObserverFields.arc(light, ROSE, live, a - HALF, a + HALF, inner + .56, .89, .48, 16);
                ObserverFields.arc(light, PEARL, live, a - HALF, a + HALF, inner + .13, .22, .24, 16);
                for (int j = -8; j < 8; j++) {
                    double left = a + HALF * j / 8, right = a + HALF * (j + 1) / 8;
                    double glint = smooth(Math.abs(Math.abs(j + .5) - focus), 2, 0);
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
                        .21 + .45 * glint,
                        .21 + .45 * glint);
                }
                light.pulse(ROSE, live, inner * x, .39, inner * z, .85, 2.15);
            }
            // These paired shoulders ride the actual pivot. The cold guide remains confined to the gap.
            double edge = Math.max(live * smooth(t, 54, 60), crown);
            if (edge > 0) {
                double reach = r - 3.8 * live - .8 * crown;
                for (int side = -1; side <= 1; side += 2) {
                    double dx = x * reach + side * z * 1.4, dz = z * reach - side * x * 1.4;
                    light.beam(PRISM, tint, edge, dx, y + .4, dz, x * r, y + 2.28, z * r, .14, .89);
                    light.beam(EDGE, RIM, edge, dx, y + .4, dz, x * r, y + 2.28, z * r, .06, .19);
                }
            }
            light.beam(RAY, ROSE, tension, eye.x, eye.y, eye.z, x * r, y, z * r, .17, .4);
            if (crown + recoil <= 0) continue;
            light.tube(PRISM, RIM, crown + recoil, x * r, y, z * r, x * r, .15, z * r, .58, 2.4);
            light.beam(RAY, PEARL, recoil, x * start, .18, z * start, x * r, y, z * r, .15, 1.1);
        }
        wake(light, t, tint, Math.max(live, Math.max(crown, recoil)));
    }

    /** Sample the shutter path analytically, so joining mid-slam never leaves a streak across the arena. */
    private static void wake(TechniqueLight light, double t, int tint, double weight) {
        if (t < 60 || t >= 159) return;
        double r = ObserverMotion.bladeRadius(t), h = ObserverMotion.bladeHeight(t);
        for (int j = 1; j <= 3; j++) {
            double previous = Math.max(60, t - j * 1.65);
            double d = ObserverMotion.bladeRadius(previous), y = ObserverMotion.bladeHeight(previous);
            double speed = Math.min(1, Math.abs(r - d) + Math.abs(h - y));
            double alpha = weight * speed * (1 - .26 * j);
            for (int i = 0; alpha > .002 && i < 8; i++) {
                double axis = i * TAU / 8, x = Math.sin(axis), z = Math.cos(axis);
                double tail = 1.15 + .31 * j;
                for (int side = -1; side <= 1; side += 2) {
                    double across = side * .14;
                    light.beam(
                        EDGE,
                        side > 0 ? tint : 0xcd81ff,
                        alpha,
                        x * r + z * across * r,
                        h + tail - .31,
                        z * r - x * across * r,
                        x * d + z * across * d,
                        y + tail,
                        z * d - x * across * d,
                        .84 - .21 * j,
                        .21 * (3 - j));
                }
            }
            r = d;
            h = y;
        }
    }
}
