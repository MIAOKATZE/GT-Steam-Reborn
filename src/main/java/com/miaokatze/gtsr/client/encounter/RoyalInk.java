// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.ObserverGlass.TAU;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.color;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.sector;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.strip;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.ARC;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.EDGE;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.FLARE;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.RAY;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.SPARK;

import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.Tessellator;

import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.lwjgl.opengl.GL11;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;

/** The translucent part of the throne cast. Keep readable silhouettes even without the filigree shader. */
public final class RoyalInk {

    private static final int GOLD = 0xFFCB65, PEARL = 0xFFF6CF, VIOLET = 0xCA9FFF, SHADOW = 0x301740;
    private static final int SILVER = 0xECF9FF, AMBER = 0xFF9C32, IRIS = 0x9D67F9;
    private static final double H = .071;
    private final Vector3d right = new Vector3d(), up = new Vector3d(), normal = new Vector3d();
    private final Vector3d eye = new Vector3d();
    private final RoyalFlight flight = new RoyalFlight();
    private final Matrix4d joint = new Matrix4d();
    private final Knot first = new Knot(), second = new Knot(), third = new Knot();
    private double t, range;
    private int detail;
    private int[] sentries;
    private int refresh;

    private static double unit(double t, double a, double b) {
        return Math.max(0, Math.min(1, (t - a) / (b - a)));
    }

    private double f(double a, double b) {
        return BossRigMotion.smooth((t - a) / (b - a));
    }

    /** Work in locked mark coordinates. The step, point and orbit positions are independent of the camera. */
    public void draw(EntitySilentKing king, double tick, double x, double y, double z, double fx, double fz,
        double distance, Vector3d mass, int particles) {
        t = tick;
        range = distance;
        detail = particles;
        int slot = king.getSkillId();
        if (slot == EntitySilentKing.SKILL_SEAL) flight.track(king);
        if (slot == EntitySilentKing.SKILL_EDICT && t > 84) return;
        try (GlScope ignored = new GlScope()) {
            ObserverGlass.setup();
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glTranslated(x, y, z);
            GL11.glRotated(Math.toDegrees(Math.atan2(fx, fz)), 0, 1, 0);
            double dx = ActiveRenderInfo.objectX - x, dz = ActiveRenderInfo.objectZ - z;
            eye.set(fz * dx - fx * dz, ActiveRenderInfo.objectY - y, fx * dx + fz * dz);
            Tessellator b = Tessellator.instance;
            if (slot != EntitySilentKing.SKILL_EDICT
                && t < RoyalTechniques.end(slot, RoyalTechniques.count(slot) - 1) + 1) {
                boolean shader = TechniqueMaterial.floor(2, GOLD, 0, 0, t, RoyalTechniques.impact(slot, 0));
                try {
                    b.startDrawingQuads();
                    ground(slot, null);
                    b.draw();
                } finally {
                    if (shader) ShaderProgram.unbind();
                }
            }
            double size = slot == EntitySilentKing.SKILL_WELL ? shadow(mass) : 0;
            try (TechniqueLight light = TechniqueLight.begin(t)) {
                if (slot != EntitySilentKing.SKILL_EDICT) ground(slot, light);
                switch (slot) {
                    case EntitySilentKing.SKILL_ECHO -> pressure(light);
                    case EntitySilentKing.SKILL_PULSE -> wind(light);
                    case EntitySilentKing.SKILL_SHOCK -> hem(light);
                    case EntitySilentKing.SKILL_SWEEP -> stairs(light);
                    case EntitySilentKing.SKILL_SEAL -> nails(light);
                    case EntitySilentKing.SKILL_ORBIT -> wheel(light);
                    case EntitySilentKing.SKILL_CROWN -> meteor(light);
                    case EntitySilentKing.SKILL_EDICT -> salute(light, king, fx, fz);
                    case EntitySilentKing.SKILL_WELL -> point(light, mass, size);
                }
            }
        }
    }

    private void ground(int slot, TechniqueLight light) {
        for (int i = 0; i < RoyalTechniques.count(slot); ++i) {
            int a = RoyalTechniques.warning(slot, i), impact = RoyalTechniques.impact(slot, i);
            int end = RoyalTechniques.end(slot, i);
            if (t < a || t >= end + 1) continue;
            double pulse = f(impact - 18, impact);
            boolean force = RoyalTechniques.amount(slot, i) == 0;
            int c = force ? VIOLET : GOLD;
            double alpha = .68 + .29 * pulse;
            if (light == null) color(force ? 0x7652C0 : 0xAA572E, .17 + .21 * pulse);
            switch (slot) {
                case EntitySilentKing.SKILL_ECHO -> arc(light, c, alpha, 0, 0, RoyalTechniques.ECHO, 0, TAU);
                case EntitySilentKing.SKILL_PULSE -> box(
                    light,
                    c,
                    alpha,
                    0,
                    RoyalTechniques.PULSE_WIDTH * .5,
                    RoyalTechniques.PULSE_DEPTH * .5,
                    false);
                case EntitySilentKing.SKILL_SHOCK -> arc(light, c, alpha, 0, 0, RoyalTechniques.REPEL, 0, TAU);
                case EntitySilentKing.SKILL_SWEEP -> box(
                    light,
                    c,
                    alpha,
                    6 * (i - 1),
                    RoyalTechniques.STEP_WIDTH * .5,
                    RoyalTechniques.STEP_DEPTH * .5,
                    false);
                case EntitySilentKing.SKILL_SEAL -> {
                    if (flight.locked(i)) arc(
                        light,
                        c,
                        alpha,
                        flight.nailX(i),
                        flight.nailZ(i),
                        RoyalTechniques.NAIL,
                        0,
                        TAU,
                        H + flight.nailY(i));
                }
                case EntitySilentKing.SKILL_ORBIT -> {
                    if (t < impact) {
                        // Future swept area, including the two semicircular end caps.
                        box(light, c, alpha, 0, RoyalTechniques.PASS, RoyalTechniques.WHEEL, true);
                        arc(light, c, alpha, -RoyalTechniques.PASS, 0, RoyalTechniques.WHEEL, Math.PI, TAU);
                        arc(light, c, alpha, RoyalTechniques.PASS, 0, RoyalTechniques.WHEEL, 0, Math.PI);
                    } else disk(light, c, alpha, RoyalTechniques.wheelX(t), 0, RoyalTechniques.WHEEL);
                }
                case EntitySilentKing.SKILL_CROWN -> disk(light, c, alpha, 0, 0, RoyalTechniques.CROWN);
                case EntitySilentKing.SKILL_WELL -> disk(light, c, alpha, -3, -1, RoyalTechniques.WELL);
            }
        }
    }

    private static void box(TechniqueLight light, int c, double alpha, double z, double w, double d, boolean rounded) {
        if (light == null) {
            strip(-w, z, w, z, d, H);
            return;
        }
        for (int sign = -1; sign <= 1; sign += 2) {
            double v = z + sign * d, u = sign * w;
            light.beam(EDGE, c, alpha, -w, H, v, w, H, v, .18, .18);
            if (!rounded) light.beam(EDGE, c, alpha, u, H, z - d, u, H, z + d, .15, .15);
        }
    }

    private void disk(TechniqueLight light, int c, double alpha, double x, double z, double r) {
        arc(light, c, alpha, x, z, r, 0, TAU);
    }

    private void arc(TechniqueLight light, int c, double alpha, double x, double z, double r, double a, double b) {
        arc(light, c, alpha, x, z, r, a, b, H);
    }

    private void arc(TechniqueLight light, int c, double alpha, double x, double z, double r, double a, double b,
        double y) {
        int n = (r > 3 ? 56 : 28) >> (detail > 1 ? 1 : 0);
        if (light == null && x == 0 && z == 0) {
            sector(a, b, 0, r, y, n);
            return;
        }
        Tessellator v = Tessellator.instance;
        double near = r - .16, far = r + .16;
        double u = Math.sin(a), w = Math.cos(a);
        for (int j = 1; j <= n; ++j) {
            double angle = a + j * (b - a) / n;
            double dx = Math.sin(angle), dz = Math.cos(angle);
            if (light == null) {
                v.addVertex(x, y, z);
                v.addVertex(x + r * u, y, z + r * w);
                v.addVertex(x + r * dx, y, z + r * dz);
                v.addVertex(x, y, z);
            } else {
                double q = (j - 1.0) / n, p = (double) j / n;
                light.vertex(EDGE, c, alpha, x + near * u, y, z + near * w, q, -1);
                light.vertex(EDGE, c, alpha, x + far * u, y, z + far * w, q, 1);
                light.vertex(EDGE, c, alpha, x + far * dx, y, z + far * dz, p, 1);
                light.vertex(EDGE, c, alpha, x + near * dx, y, z + near * dz, p, -1);
            }
            u = dx;
            w = dz;
        }
    }

    private void pressure(TechniqueLight light) {
        double down = f(33, 40), fade = 1 - f(40, 52);
        if (fade <= 0) return;
        if (t > 33) light.pulse(GOLD, down * fade, 0, .23, 0, .31, 1.34 + 1.45 * down);
        double rise = f(3, 31) * (1 - down), rebound = f(40, 51);
        int count = detail > 1 ? 26 : 63;
        for (int i = 0; i < count; i++) {
            double a = i * 2.4, r = (RoyalTechniques.ECHO - .27) * Math.sqrt((i + .5) / count);
            double x = r * Math.sin(a), z = r * Math.cos(a);
            double h = (.55 + (i % 7) * .64) * rise + (1.6 + (i % 5) * .68) * rebound;
            light.beam(SPARK, i % 2 == 0 ? GOLD : PEARL, fade * .89, x, h * .72 + .1, z, x, h + .12, z, .16, .044);
        }
        for (int i = 0; i < 7; i++) {
            double a = i * TAU / 7, dx = Math.sin(a), dz = Math.cos(a);
            double outer = RoyalTechniques.ECHO - .06;
            double curl = f(7, 40), r = (outer - .09) * (1 - curl);
            double bend = 1.54 * curl * (1 - down), mid = .5 * (r + outer);
            double x = mid * dx + bend * dz, z = mid * dz - bend * dx;
            light.beam(ARC, PEARL, fade, dx * r, .1, dz * r, x, .1 + bend, z, .19, .13);
            light.beam(ARC, GOLD, fade, x, .1 + bend, z, outer * dx, .1, outer * dz, .13, .08);
        }
    }

    private void wind(TechniqueLight light) {
        if (t > 79) return;
        double strength = f(0, 24) * (1 - f(66, 79));
        double roll = f(26, 44), gust = .015 * Math.max(0, t - 26) * roll;
        int n = detail > 1 ? 27 : 84;
        for (int i = 0; i < n; ++i) {
            double q = i * .417 + t * (.004 + .001 * (i % 7)) + gust;
            double u = q - Math.floor(q), x = RoyalTechniques.PULSE_WIDTH * (.5 - u);
            double opacity = strength * Math.min(1, 10 * Math.min(u, 1 - u));
            double z = (RoyalTechniques.PULSE_DEPTH * .5 - .3) * Math.sin(i * 3.72),
                y = .24 + 2.9 * Math.pow(Math.cos(1.3 * i), 2);
            double tail = Math.min(.46 + 1.87 * roll, RoyalTechniques.PULSE_WIDTH * .5 - x);
            double high = y + .42 * (1 - roll);
            if ((i & 7) == 0) light.tube(ARC, VIOLET, opacity * .6, x, y, z, x + tail, high, z, .12, 1.18);
            else light.beam(ARC, i % 3 == 1 ? GOLD : PEARL, opacity * .72, x, y, z, x + tail, high, z, .12, .015);
        }
        for (int i = 0; i < 5; i++) {
            double q = t * .007 + gust + i * .2, x = (RoyalTechniques.PULSE_WIDTH - 4) * (.5 - (q - Math.floor(q)));
            for (int sign = -1; sign <= 1; sign += 2) light.beam(
                ARC,
                VIOLET,
                strength,
                x,
                .11,
                0,
                x + 1,
                .11,
                (RoyalTechniques.PULSE_DEPTH * .5 - .55) * sign,
                .28,
                .15);
        }
    }

    private void hem(TechniqueLight light) {
        if (t > 61) return;
        double strength = f(7, 25) * (1 - f(45, 61));
        double wave = f(12, 41);
        int count = detail > 1 ? 20 : 40;
        for (int i = 0; i < count; i++) {
            double a = TAU * i / count + .48 * wave;
            double phase = i * .381966 + t * .027;
            phase -= Math.floor(phase);
            boolean crest = i % 4 == 0;
            double r = 3.5 + (RoyalTechniques.REPEL - 3.62) * wave - (crest ? 0 : 2.6 * (1 - phase));
            double dx = Math.sin(a), dz = Math.cos(a);
            double h = .22 + (crest ? .86 : 1.43 * Math.sin(phase * Math.PI)) * wave;
            if (crest) {
                light.tube(
                    SPARK,
                    GOLD,
                    strength * .78,
                    dx * r,
                    h,
                    dz * r,
                    dx * (r - 1.6),
                    .19,
                    dz * (r - 1.6),
                    .18,
                    1.49);
                continue;
            }
            light.beam(
                SPARK,
                (i & 1) == 0 ? PEARL : VIOLET,
                strength * Math.sin(phase * Math.PI),
                dx * r,
                h,
                dz * r,
                dx * (r - .89) - .76 * dz,
                .19,
                dz * (r - .89) + .76 * dx,
                .24,
                .084);
        }
    }

    private void stairs(TechniqueLight light) {
        for (int row = 0; row < 3; row++) {
            double hit = RoyalTechniques.impact(EntitySilentKing.SKILL_SWEEP, row);
            if (t >= hit + 11) continue;
            double countdown = f(hit - 35, hit);
            double alpha = 1 - f(hit + 1, hit + 11);
            double z = (row - 1) * 6;
            if (t > hit - 8) {
                double flash = f(hit - 8, hit) * alpha;
                light.pulse(AMBER, .9 * flash, 0, .24, z, .29, 2.17);
            }
            for (int side = -1; side <= 1; side += 2) {
                double w = RoyalTechniques.STEP_WIDTH * .5, d = RoyalTechniques.STEP_DEPTH * .5;
                double edge = z + side * (d - .08), inner = z + side * (1 - countdown) * (d - .23);
                light.beam(EDGE, PEARL, alpha, -w, .114, edge, -w + countdown * 2 * w, .114, edge, .21, .21);
                light.beam(EDGE, GOLD, alpha * .82, -w, .12, inner, w, .12, inner, .14, .14);
            }
            for (int n = 0; n <= row; n++) {
                double x = (n - row * .5) * .77;
                light.beam(EDGE, PEARL, alpha, x, .13, z - .6, x, .13, z + .6, .33, .33);
            }
        }
    }

    /** Only soften the falling light when the camera itself approaches that segment. */
    static double nailVisibility(double dx, double y, double dz, double low, double high) {
        double dy = Math.max(0, Math.max(low - y, y - high));
        double distanceSq = dx * dx + dy * dy + dz * dz;
        return .06 + .94 * BossRigMotion.smooth(unit(distanceSq, .05, 1));
    }

    private void nails(TechniqueLight light) {
        int slot = EntitySilentKing.SKILL_SEAL;
        for (int i = 0; i < 7; i++) {
            double contact = RoyalTechniques.impact(slot, i), dt = t - contact;
            if (!flight.locked(i) || t < RoyalTechniques.warning(slot, i)) continue;
            double lift = RoyalFlight.nailRelease(i, t);
            if (lift >= 1) continue;
            double x = flight.nailX(i), z = flight.nailZ(i), y = flight.nailY(i) + H;
            double dx = eye.x - x, dz = eye.z - z;
            double ground = nailVisibility(dx, eye.y, dz, y, y + .44);
            if (dt < 0) {
                double closing = f(contact - RoyalTechniques.LOCK, contact);
                // The outer ring never shrinks. An inner iris and four inward barbs count down to impact.
                double r = .29 + (RoyalTechniques.NAIL - .29) * (1 - closing);
                arc(light, PEARL, .82 * ground, x, z, r, 0, TAU, y + .042);
                for (int j = 0; j < 4; j++) {
                    double a = j * TAU / 4 + .65 * closing, u = Math.sin(a), v = Math.cos(a);
                    light.beam(
                        SPARK,
                        GOLD,
                        ground,
                        x + u * r,
                        y,
                        z + v * r,
                        x + u * (r + .94),
                        y + .31,
                        z + v * (r + .94),
                        .28,
                        .044);
                }
                // One notch per tooth, just inside the fixed hit radius. Two locked marks can coexist.
                if (detail < 2) {
                    for (int j = 0; j <= i; ++j) {
                        double a = (j - .5 * i) * .23;
                        double u = Math.sin(a), v = Math.cos(a), outer = RoyalTechniques.NAIL - .16;
                        light.beam(
                            EDGE,
                            GOLD,
                            ground,
                            x + u * (outer - .56),
                            y + .04,
                            z + v * (outer - .56),
                            x + u * outer,
                            y + .04,
                            z + v * outer,
                            .051,
                            .18);
                    }
                }
                double guide = nailVisibility(dx, eye.y, dz, y, y + 12) * (1 - f(contact - 6, contact));
                light.tube(RAY, VIOLET, guide * .52, x, y, z, x, y + 12, z, .32, 1.63);
                light.beam(EDGE, PEARL, guide, x, y, z, x, y + 12, z, .13, .038);
            }
            if (dt < 7) {
                tip(first, slot, i, t, range);
                double duration = Math.min(4.7, t - RoyalTechniques.warning(slot, i));
                tip(second, slot, i, t - duration * .5, range);
                tip(third, slot, i, t - duration, range);
                Vector3d head = first.p, mid = second.p, tail = third.p;
                if (dt < -7) {
                    // Lead from the moving finial to its own lock before the vertical plunge takes over.
                    double near = segmentDistanceSquared(head, right.set(x, y, z));
                    double thread = wheelVisibility(near) * f(contact - RoyalTechniques.LOCK, contact - 12)
                        * (1 - f(contact - 10, contact - 7));
                    light.beam(ARC, GOLD, .72 * thread, head.x, head.y, head.z, x, y, z, .23, .046);
                }
                double near = Math.min(segmentDistanceSquared(head, mid), segmentDistanceSquared(mid, tail));
                double glow = (1 - f(contact, contact + 7)) * wheelVisibility(near);
                if (glow > .01 && duration > .02) {
                    light.curve(
                        ARC,
                        AMBER,
                        glow,
                        head.x,
                        head.y,
                        head.z,
                        mid.x,
                        mid.y,
                        mid.z,
                        tail.x,
                        tail.y,
                        tail.z,
                        .49,
                        2.18);
                    light.pulse(PEARL, glow, head.x, head.y, head.z, .26, 1.29);
                }
                if (dt > -9) {
                    double h = Math.max(y, head.y), top = y + 14 - 8 * f(contact, contact + 7);
                    double alpha = f(contact - 9, contact - 2) * (1 - f(contact, contact + 7))
                        * nailVisibility(dx, eye.y, dz, h, top);
                    light.tube(RAY, AMBER, .76 * alpha, x, h, z, x, top, z, .64, 2.26);
                    light.tube(ARC, PEARL, 1.18 * alpha, x, h, z, x, top, z, .24, 1.53);
                }
            }
            if (dt < 0) continue;
            if (lift > 0 && detail < 2) {
                double alpha = Math.sin(lift * Math.PI) * .74 * nailVisibility(dx, eye.y, dz, y, y + 4.3);
                for (int j = 0; j < 5; ++j) {
                    double a = TAU * j / 5 + lift + i, h = y + (2.4 + .45 * j) * lift;
                    double u = x + .58 * Math.sin(a), v = z + .58 * Math.cos(a);
                    light.beam(SPARK, GOLD, alpha, u, h, v, u, h - .73 * lift, v, .12, .03);
                }
            }
            double ember = (1 - lift) * ground * (.43 + .13 * Math.cos(dt * .47));
            arc(light, GOLD, ember, x, z, .72, 0, TAU, y + .018);
            // A low, dim thread connects spent pins. It never looks like another active damage strip.
            if (i > 0 && flight.locked(i - 1)) {
                double u = flight.nailX(i - 1), v = flight.nailZ(i - 1);
                if (Math.hypot(x - u, z - v) > .75)
                    light.beam(EDGE, VIOLET, ember * .64, x, y + .21, z, u, flight.nailY(i - 1) + .28, v, .077, .077);
            }
            if (dt >= 13) continue;
            double p = dt / 13, alpha = (1 - p) * ground, spread = f(contact, contact + 8);
            light.pulse(AMBER, 1.21 * alpha * (1 - p), x, y + .22, z, .23 + .19 * spread, 1.12 + 1.63 * spread);
            arc(light, PEARL, alpha, x, z, .32 + (RoyalTechniques.NAIL - .32) * spread, 0, TAU, y + .12);
            int sparks = detail == 2 ? 10 : 25;
            for (int j = 0; j < sparks; ++j) {
                double a = 2.4 * j + i, u = Math.sin(a), v = Math.cos(a);
                double r = .32 + (RoyalTechniques.NAIL - .35 + (j % 4) * .31) * p;
                double h = y + (4 + j % 7) * p * (1 - p);
                light.beam(
                    SPARK,
                    j % 3 == 0 ? SILVER : GOLD,
                    alpha,
                    x + r * u,
                    h,
                    z + r * v,
                    x + .41 * r * u,
                    y,
                    z + .41 * r * v,
                    .16,
                    .033);
            }
        }
    }

    /** Shared edge samples keep both the geometry and the brush coordinates continuous between quads. */
    static final class Knot {

        final Vector3d p = new Vector3d(), axis = new Vector3d();
        double along, opacity, width;

        void vertex(TechniqueLight light, int style, int rgb, double gain, double radius, double offset, int side) {
            double d = offset + side * radius * width;
            light.vertex(style, rgb, gain * opacity, p.x + d * axis.x, p.y + d * axis.y, p.z + d * axis.z, along, side);
        }
    }

    private static void ribbon(TechniqueLight light, Knot a, Knot b, int style, int rgb, double gain, double radius,
        double offset) {
        a.vertex(light, style, rgb, gain, radius, offset, -1);
        a.vertex(light, style, rgb, gain, radius, offset, 1);
        b.vertex(light, style, rgb, gain, radius, offset, 1);
        b.vertex(light, style, rgb, gain, radius, offset, -1);
    }

    /**
     * The seven DC-10 luminous finials have different heights and setbacks. Sample their actual detached
     * joints in the mark's frame (the throne faces -Z in the OBJ), including tilt, swelling and travel.
     */
    void tip(Knot out, int slot, int i, double age, double distance) {
        flight.sample(slot, age, 0, -distance, 0);
        flight.pose(i, joint.identity(), out.p.set(-eye.x, eye.y, -eye.z - distance));
        int level = Math.abs(i - 3);
        joint.transformPosition(.019215, 1.786466 - level * .083268, -.012729 + level * .115292, out.p);
        out.p.set(-out.p.x, out.p.y, -out.p.z - distance);
        out.axis.set(-joint.m10(), joint.m11(), -joint.m12())
            .normalize();
    }

    /** Keep the near-camera guard in both the shader and plain texture paths. */
    static double wheelVisibility(double distanceSquared) {
        return BossRigMotion.smooth((distanceSquared - .2) / 2.05);
    }

    private double segmentDistanceSquared(Vector3d a, Vector3d b) {
        double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z;
        double x = eye.x - a.x, y = eye.y - a.y, z = eye.z - a.z;
        double s = unit(x * dx + y * dy + z * dz, 0, Math.max(1e-9, dx * dx + dy * dy + dz * dz));
        x -= s * dx;
        y -= s * dy;
        z -= s * dz;
        return x * x + y * y + z * z;
    }

    private void wheel(TechniqueLight light) {
        // Only the free wheel is in mark space. The initial salute and reattachment belong to the king's pose.
        if (t <= 42 || t >= 131) return;
        double alpha = f(42, 50) * (1 - .72 * f(96, 106)) * (1 - f(121, 131));
        for (int i = 0; i < 7; ++i) {
            double span = Math.min(t - 42, 2.45 + .26 * Math.sin(i * 2.4 + t * .11) + f(99, 118));
            tip(first, EntitySilentKing.SKILL_ORBIT, i, t, range);
            tip(second, EntitySilentKing.SKILL_ORBIT, i, t - span * .5, range);
            tip(third, EntitySilentKing.SKILL_ORBIT, i, t - span, range);
            Vector3d a = first.p, mid = second.p, b = third.p;
            // Test the path too: at full speed the eye may lie several blocks behind the actual finial.
            double near = Math.min(segmentDistanceSquared(a, mid), segmentDistanceSquared(mid, b));
            first.opacity = alpha * wheelVisibility(near);
            if (first.opacity < .01) continue;
            // The mid point is a sample on the blade's swept path, not a Bezier control point.
            light.curve(ARC, AMBER, 1.12 * first.opacity, a.x, a.y, a.z, mid.x, mid.y, mid.z, b.x, b.y, b.z, .36, 2.22);
            if (detail < 2) {
                // Short inner glints follow the rotating shafts while the full outer rim leaves the amber wake.
                right.set(a)
                    .fma(-1.52, first.axis);
                up.set(mid)
                    .fma(-1.52, second.axis);
                double inner = .79 * first.opacity * wheelVisibility(segmentDistanceSquared(right, up));
                light.beam(SPARK, PEARL, inner, right.x, right.y, right.z, up.x, up.y, up.z, .18, .037);
                glint(light, first, i, second);
            }
        }
    }

    /** A small hot facet and intermittent gold filings at the moving tip. No screen-aligned halo. */
    private void glint(TechniqueLight light, Knot k, int i, Knot scratch) {
        if (k.opacity < .02) return;
        Vector3d p = k.p, n = k.axis;
        double q = t * .22 + i * .71;
        q -= Math.floor(q);
        double flare = .55 + .45 * Math.cos(TAU * q);
        double r = .11 + .11 * flare;
        light.beam(
            FLARE,
            PEARL,
            k.opacity * (.44 + .42 * flare),
            p.x - r * n.x,
            p.y - r * n.y,
            p.z - r * n.z,
            p.x + r * n.x,
            p.y + r * n.y,
            p.z + r * n.z,
            r,
            r);
        if (detail != 0 || q >= .8) return;
        // The tangent comes from the actual path, including the lateral sweep across the deck.
        tip(scratch, EntitySilentKing.SKILL_ORBIT, i, Math.max(42, t - q), range);
        Vector3d s = scratch.p;
        double u = .09 + .48 * q;
        light.beam(
            SPARK,
            GOLD,
            k.opacity * (1 - q),
            s.x + n.x * u,
            s.y + n.y * u,
            s.z + n.z * u,
            p.x + .04 * n.x,
            p.y + .04 * n.y,
            p.z + .04 * n.z,
            .066,
            .01);
    }

    private void meteor(TechniqueLight light) {
        if (t < 38 || t >= 153) return;
        double a = Math.min(104, t) * .059, r = 5 - .92 * f(67, 104);
        double height = RoyalSkillVisual.meteorHeight(t);
        double opacity = f(38, 61) * (1 - f(123, 138));
        double fall = f(114, 124), spread = f(124, 137);
        double rim = 2.26 * f(35, 102);
        double reach = .87 * rim + 2.57 * spread;
        double under = Math.max(.35, height - .56 * rim);
        double heat = f(53, 91) * (1 - spread) * (.53 + .35 * fall);
        // The violet wake separates from the fixed crown. Keep it behind the descending sphere.
        double plume = f(113, 122) * (1 - f(124, 130));
        if (plume > .01) {
            double high = RoyalSkillVisual.meteorHeight(t - 6) + 2.7;
            double alpha = plume * nailVisibility(eye.x, eye.y, eye.z, height, high);
            light.beam(RAY, IRIS, .83 * alpha, 0, height, 0, 0, high, 0, 2.43, .29);
            light.beam(ARC, PEARL, .7 * alpha, 0, height, 0, 0, high, 0, .56, .046);
        }
        for (int i = 0; i < 7; i++) {
            double angle = a + TAU * i / 7, next = angle + TAU / 7;
            double x = r * Math.sin(angle), y = 9.2 + r * Math.cos(angle) * Math.cos(.89);
            double z = -r * Math.cos(angle) * Math.sin(.89);
            light.beam(
                EDGE,
                GOLD,
                opacity * .59,
                x,
                y,
                z,
                r * Math.sin(next),
                9.2 + r * Math.cos(next) * Math.cos(.89),
                -r * Math.cos(next) * Math.sin(.89),
                .08,
                .14);
            light.beam(ARC, SILVER, opacity * .44, 0, height, 0, x, y, z, .18, .057);
            // Seven points of ignition travel down the flank of the star, then out through the broken floor.
            if (heat > .01) light.pulse(
                AMBER,
                heat,
                reach * Math.sin(angle),
                under,
                reach * Math.cos(angle),
                .27 + .11 * fall,
                1.52 + .66 * fall);
            if (t >= 120) {
                double out = f(123, 142), flash = f(120, 124) * (1 - f(124, 151));
                light.beam(
                    SPARK,
                    i % 2 == 1 ? VIOLET : GOLD,
                    flash,
                    .37 * x,
                    .23,
                    .37 * z,
                    x * 1.46,
                    .1 + out * 4.2,
                    z * 1.46,
                    .17 * (1 - out),
                    .03);
            }
        }
        if (t < 124 && detail < 2) {
            for (int i = 0; i < 19; i++) {
                double th = TAU * i / 19, radius = .38 + 1.84 * f(54, 111);
                double x = radius * Math.sin(th), z = radius * Math.cos(th);
                double glow = opacity * (.49 + .33 * Math.sin(3.44 * i + .31 * t));
                light.beam(
                    ARC,
                    i % 3 == 0 ? PEARL : GOLD,
                    glow,
                    x,
                    height,
                    z,
                    1.39 * x,
                    height + 1.1 + (9.2 - height) * .63,
                    1.39 * z,
                    .16,
                    .03);
            }
        }
    }

    /** Use actual living positions. A blocked aisle may have made a soldier kneel further in. */
    private void salute(TechniqueLight light, EntitySilentKing king, double fx, double fz) {
        if (t < 3) return;
        if (sentries == null) sentries = new int[RoyalTechniques.SEATS];
        if (refresh <= t) {
            java.util.Arrays.fill(sentries, -1);
            int found = 0;
            for (Object o : king.worldObj.loadedEntityList) {
                if (!(o instanceof EntityResidualOathguard g) || !g.isEntityAlive()
                    || !king.getEncounterId()
                        .equals(g.getEncounterId()))
                    continue;
                int seat = g.royalSeat();
                if (seat < 0 || seat >= sentries.length) continue;
                sentries[seat] = g.getEntityId();
                ++found;
            }
            refresh = found == sentries.length ? 100 : (int) t + 10;
        }
        double partial = t - Math.floor(t);
        for (int i = 0; i < sentries.length; ++i) {
            double dt = t - (RoyalTechniques.WAKE - 18) - .58 * RoyalTechniques.salute(i);
            if (dt < -20 || dt > 24
                || sentries[i] < 0
                || !(king.worldObj.getEntityByID(sentries[i]) instanceof EntityResidualOathguard g)
                || !g.isEntityAlive()
                || g.royalSeat() != i
                || !king.getEncounterId()
                    .equals(g.getEncounterId()))
                continue;
            double u = g.lastTickPosX + (g.posX - g.lastTickPosX) * partial - king.posX;
            double v = g.lastTickPosZ + (g.posZ - g.lastTickPosZ) * partial - king.posZ;
            double y = g.lastTickPosY + (g.posY - g.lastTickPosY) * partial - king.posY;
            double x = u * fz - v * fx, z = v * fz + u * fx;
            double start = x > 0 ? 3 : -3;
            double q = unit(dt, -20, 0), trail = unit(dt, -14, 7);
            light.beam(
                ARC,
                (i & 2) == 0 ? GOLD : VIOLET,
                .79,
                start + (x - start) * q,
                8 + (y - 6.7) * q * q,
                z * q,
                start + (x - start) * trail,
                8 + (y - 6.7) * trail * trail,
                z * trail,
                .12,
                .034);
            double glow = unit(dt, -4, 3) * (1 - unit(dt, 3, 24));
            if (i % 7 == 0 && glow > .02) light.pulse(AMBER, .74 * glow, x, y + 1.4, z, .32, 2.54);
            if (detail < 2 && glow > .02) {
                double half = Math.copySign(.61 * glow, start);
                light.beam(SPARK, GOLD, glow, x - half, y + 1, z, x + half, y + 1.76, z, .054, .19);
            }
            light.beam(SPARK, PEARL, glow, x, y + .06, z, x, y + 1.2 + 3.27 * unit(dt, 0, 12), z, .19, .03);
        }
    }

    /** A narrow opening attached to the moving spine, just inside the retreating breastplates. */
    static void exposed(BossPose pose, RigAsset rig, double age, double form) {
        double open = BossRigMotion.smooth(age / 8) * (1 - BossRigMotion.smooth((age - 58) / 12));
        if (open <= 0) return;
        try (GlScope ignored = new GlScope()) {
            ObserverGlass.setup();
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glMultMatrix(pose.matrix(rig, "spine", age, form));
            try (TechniqueLight light = TechniqueLight.begin(age)) {
                double half = open * (.83 + .12 * Math.sin(age * .18));
                for (int sign = -1; sign <= 1; sign += 2) {
                    double x = .035 * sign, y = 6.6 + half * sign;
                    light.beam(RAY, GOLD, open * .73, 0, 6.6, -1.32, x, y, -1.32, .67 * open, .04);
                    light.beam(SPARK, PEARL, open, 0, 6.6, -1.34, x, y, -1.34, .25 * open, .05);
                    light.beam(SPARK, GOLD, open * .8, 0, 6.6, -1.38, .88 * sign, 6.6 + .14 * sign, -1.38, .14, .03);
                }
            }
        }
    }

    /** Independent of the opening clip. Remains visible during every permitted spell until the last guard falls. */
    static void ward(int count, double age) {
        if (count <= 0) return;
        try (GlScope ignored = new GlScope(); TechniqueLight light = TechniqueLight.begin(age)) {
            ObserverGlass.setup();
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            for (int i = 0; i < 7; i++) {
                double a = TAU * i / 7, p = a - TAU / 14;
                double glow = .44 + .14 * Math.sin(3 * a - age * .075);
                double x = 7.84 * Math.sin(a), z = 6.17 * Math.cos(a);
                for (int j = 1; j <= 11; j++) {
                    double u = (j - 1) * Math.PI / 22, v = j * Math.PI / 22;
                    light.beam(
                        EDGE,
                        GOLD,
                        glow,
                        x * Math.cos(u),
                        .35 + 14.3 * Math.sin(u),
                        z * Math.cos(u),
                        x * Math.cos(v),
                        .35 + 14.3 * Math.sin(v),
                        z * Math.cos(v),
                        .16,
                        .16,
                        (j - 1) / 11D,
                        j / 11D);
                }
                double top = 5.74 + .35 * Math.sin(a + age * .041);
                for (int dir = -1; dir <= 1; dir += 2) {
                    double l = p + dir * TAU / 14;
                    light.beam(
                        EDGE,
                        PEARL,
                        glow * .88,
                        7.84 * Math.sin(l),
                        1.06,
                        6.17 * Math.cos(l),
                        7.3 * Math.sin(p),
                        top,
                        5.76 * Math.cos(p),
                        .19,
                        .08);
                }
            }
            for (int i = 0; i < count; ++i) {
                double a = TAU * (i * 23 % 50) / 50;
                double x = 7.87 * Math.sin(a), z = 6.2 * Math.cos(a);
                light.beam(ARC, PEARL, .95, x, .27, z, x, 1.15 + .19 * Math.sin(age * .15 - a * 7), z, .29, .06);
            }
        }
    }

    /** Lay down the opaque core before the shared additive pass. */
    private double shadow(Vector3d center) {
        double alpha = f(2, 19) * (1 - f(138, 154));
        if (alpha < .003) return 0;
        normal.set(eye)
            .sub(center);
        if (normal.lengthSquared() < 1.21) return 0;
        normal.normalize();
        if (Math.abs(normal.y) > .999) right.set(1, 0, 0);
        else right.set(normal.z, 0, -normal.x)
            .normalize();
        normal.cross(right, up)
            .normalize();
        double size = (.47 + .31 * f(51, 80)) * alpha;
        Tessellator b = Tessellator.instance;
        b.startDrawingQuads();
        color(SHADOW, .97);
        surface(center, 0, size);
        color(0x090512, .99);
        surface(center, 0, .86 * size);
        b.draw();
        return size;
    }

    private void point(TechniqueLight light, Vector3d center, double size) {
        if (size <= 0) return;
        double alpha = f(2, 19) * (1 - f(138, 154));
        Knot a = first, b = second;
        for (int i = 0; i <= 36; i++) {
            double q = i / 36D;
            b.axis.set(right)
                .mul(Math.cos(TAU * q))
                .fma(Math.sin(TAU * q), up);
            b.p.set(center)
                .fma(size, b.axis);
            b.along = q;
            b.width = 1;
            b.opacity = alpha;
            if (i > 0) {
                ribbon(light, a, b, EDGE, PEARL, .96, .22 * size, .025 * size);
                ribbon(light, a, b, RAY, VIOLET, .64, .41 * size, .14 * size);
            }
            Knot swap = a;
            a = b;
            b = swap;
        }
        double drift = f(54, 78), release = f(138, 154);
        double turn = .63 + .37 * drift, theta = .11 * t + .77 * drift + .53 * release;
        double cy = Math.cos(turn), cz = -Math.sin(turn);
        for (int j = 0; j < 6; ++j) {
            double angle = TAU * j / 6 + theta;
            double r = size * (1.88 + .08 * Math.sin(3 * angle + theta)) + 1.96 * release;
            Vector3d head = first.p, mid = second.p, tail = third.p;
            double visibility = orbitPoint(first, center, size, cy, cz, angle, r);
            visibility = Math.min(visibility, orbitPoint(second, center, size, cy, cz, angle - .46, r));
            visibility = Math.min(visibility, orbitPoint(third, center, size, cy, cz, angle - .92, r));
            if (visibility <= .01) continue;
            light.curve(
                ARC,
                j % 2 == 1 ? IRIS : GOLD,
                .76 * alpha * visibility,
                head.x,
                head.y,
                head.z,
                mid.x,
                mid.y,
                mid.z,
                tail.x,
                tail.y,
                tail.z,
                size * .21,
                1.69);
        }
        if (detail > 1) return;
        for (int i = 0; i < 14; ++i) {
            double angle = i * 2.4 - theta * (1 + i % 4 * .08);
            double r = 1.27 + .21 * (i % 12) + 1.17 * drift + 1.63 * release;
            orbit(
                light,
                center,
                size,
                turn + (i % 3 - 1) * .17,
                angle,
                -.57,
                r,
                .088,
                alpha * .62,
                i % 2 == 1 ? VIOLET : GOLD);
        }
    }

    /** Only the near half of the accretion plane can cross in front of the opaque core. */
    private double orbitPoint(Knot out, Vector3d center, double size, double cy, double cz, double angle,
        double radius) {
        double c = Math.cos(angle);
        out.axis.set(Math.sin(angle), c * cy, c * cz);
        out.p.set(center)
            .fma(radius, out.axis);
        double facing = normal.dot(out.axis);
        if (facing >= 0) return 1;
        return BossRigMotion.smooth((radius * radius * (1 - facing * facing) / (size * size) - 1) * 2);
    }

    private void orbit(TechniqueLight light, Vector3d center, double size, double tilt, double angle, double span,
        double radius, double width, double alpha, int rgb) {
        Knot a = first, b = second;
        double cy = Math.cos(tilt), cz = -Math.sin(tilt);
        for (int i = 0; i <= 7; ++i) {
            double q = i / 7D;
            b.opacity = alpha * orbitPoint(b, center, size, cy, cz, angle - q * span, radius);
            b.along = q;
            b.width = 1 - .56 * q;
            if (i > 0) ribbon(light, a, b, ARC, rgb, .93, width, 0);
            Knot swap = a;
            a = b;
            b = swap;
        }
    }

    private void surface(Vector3d o, double near, double far) {
        Tessellator b = Tessellator.instance;
        double x = right.x, y = right.y, z = right.z;
        for (int i = 1; i <= 36; ++i) {
            double s = Math.sin(TAU * i / 36), c = Math.cos(TAU * i / 36);
            b.addVertex(o.x + x * near, o.y + y * near, o.z + z * near);
            b.addVertex(o.x + x * far, o.y + y * far, o.z + z * far);
            x = c * right.x + s * up.x;
            y = c * right.y + s * up.y;
            z = c * right.z + s * up.z;
            b.addVertex(o.x + x * far, o.y + y * far, o.z + z * far);
            b.addVertex(o.x + x * near, o.y + y * near, o.z + z * near);
        }
    }
}
