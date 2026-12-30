// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.ObserverGlass.CRIMSON;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.ICE;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.PEARL;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.TAU;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.color;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.sector;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.smooth;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.strip;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.EDGE;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.FLARE;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.PRISM;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.RAY;
import static com.miaokatze.gtsr.client.encounter.TechniqueLight.SPARK;
import static java.lang.Math.toRadians;

import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.Tessellator;

import org.joml.Vector3d;
import org.lwjgl.opengl.GL11;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverPattern;

/** Local +Z points away from the eye. Only the filled areas describe damage, on the server's frozen axes. */
final class ObserverFields {

    private static final int BLUE = 0x70b8ff, LILAC = 0xa396ff;
    private static final double FLOOR = .065, TIP = .13;
    private final Vector3d optic = new Vector3d(), nozzle = new Vector3d(), head = new Vector3d();

    private final Vector3d shaft = new Vector3d(), wing = new Vector3d(), spine = new Vector3d();

    void draw(EntityOldEcho eye, CombatGeometry g, double t, double ox, double oy, double oz, float partial) {
        int id = eye.getSkillId();
        if (!ObserverClock.terrain(id) && id != ObserverClock.GAZE) return;
        int linger = id == ObserverClock.VOLLEY ? 13 : id == ObserverClock.GAZE ? 1 : 17;
        if (t >= ObserverClock.last(id) + linger) return;
        double angle = Math.atan2(g.tx - g.x, g.tz - g.z);
        GL11.glTranslated(g.x - ox, g.y - oy, g.z - oz);
        GL11.glRotated(Math.toDegrees(angle), 0, 1, 0);
        double flash = id == ObserverClock.EXPOSURE ? smooth(t, 37, 44) * smooth(t, 46, 44) : 0;
        if (id != ObserverClock.VOLLEY) {
            if (!BossPose.optic(eye, partial, optic)) optic.set(eye.posX, eye.posY + eye.height * .5, eye.posZ);
            optic.sub(g.x, g.y, g.z)
                .rotateY(-angle);
        }
        int beat = frameBeat(id, t);
        int contact = ObserverClock.contact(id, beat), lock = ObserverClock.lock(id, beat);
        boolean rings = id == ObserverClock.EXPOSURE || id == ObserverClock.ECLIPSE;
        boolean shader = t < contact && TechniqueMaterial.floor(3, PEARL, 0, 0, t - lock, contact - lock);
        Tessellator b = Tessellator.instance;
        try {
            b.startDrawingQuads();
            if (id == ObserverClock.EXPOSURE) {
                color(PEARL, (.14 + .21 * smooth(t, 0, 44) + .45 * smooth(t, 39, 44)) * smooth(t, 48, 44));
                if (t < 48) sector(0, TAU, 0, ObserverPattern.APERTURE, .038, 72);
            } else if (id == ObserverClock.VOLLEY) lanes(null, t);
            else if (beat == 0 || id == ObserverClock.GAZE) arcs(null, t, id, beat);
            if (rings) rings(null, id, t);
            b.draw();
        } finally {
            if (shader) ShaderProgram.unbind();
        }
        if (id == ObserverClock.VOLLEY || id == ObserverClock.ECLIPSE) {
            b.startDrawingQuads();
            if (id == ObserverClock.VOLLEY) volley(null, eye, g, t, angle);
            else {
                double dx = ox + ActiveRenderInfo.objectX - g.x, dz = oz + ActiveRenderInfo.objectZ - g.z;
                double cs = Math.cos(angle), sn = Math.sin(angle);
                ObserverEclipse.steel(t, dx * cs - dz * sn, oy + ActiveRenderInfo.objectY - g.y, dx * sn + dz * cs);
            }
            b.draw();
        }
        try (TechniqueLight light = TechniqueLight.begin(t)) {
            if (id == ObserverClock.EXPOSURE) {
                if (t < 61) shutter(light, t, flash);
            } else if (id == ObserverClock.VOLLEY) {
                lanes(light, t);
                volley(light, eye, g, t, angle);
            } else {
                if (beat == 0 || id == ObserverClock.GAZE) arcs(light, t, id, beat);
                if (id == ObserverClock.ECLIPSE) ObserverEclipse.cut(light, optic, t);
            }
            if (rings) rings(light, id, t);
        }
    }

    /** Derive the active pass from the entity clock alone, also when tracking starts during a return warning. */
    static int frameBeat(int skill, double tick) {
        int beat = 0;
        while (beat + 1 < ObserverClock.count(skill, 4) && tick >= ObserverClock.through(skill, beat) + 1) beat++;
        return beat;
    }

    private void rings(TechniqueLight light, int skill, double tick) {
        for (int beat = 1; beat < ObserverClock.count(skill, 4); beat++) {
            int lock = ObserverClock.lock(skill, beat), at = ObserverClock.contact(skill, beat);
            if (tick >= lock && tick < at + 16) ring(light, skill, beat, tick - at, at - lock);
        }
    }

    private void ring(TechniqueLight light, int skill, int beat, double age, int lead) {
        double inner = ObserverPattern.ringInner(skill, beat), outer = ObserverPattern.ringOuter(skill, beat);
        boolean eclipse = skill == ObserverClock.ECLIPSE;
        double ramp = smooth(age, -lead, 0), hot = smooth(age, -4, 0) * smooth(age, 8, 0);
        double fade = smooth(age, 16, 0);
        int tint = eclipse ? beat == 1 ? 0xff4a81 : 0xff9258 : beat == 1 ? ICE : LILAC;
        if (light == null) {
            color(eclipse ? 0xa8225a : 0x80baff, (.19 + .18 * ramp + .39 * hot) * smooth(age, 4, 0));
            if (age < 4) sector(0, TAU, inner, outer, .052, 96);
            return;
        }
        arc(light, PEARL, .91 * fade, 0, TAU, inner, .27, FLOOR, 64);
        arc(light, PEARL, .91 * fade, 0, TAU, outer, .36, FLOOR, 96);
        double r = inner + (outer - inner) * (beat == 1 ? 1 - ramp : ramp);
        arc(light, tint, fade, 0, TAU, r, .61 + .46 * hot, FLOOR + .03, 96);
        int teeth = beat == 1 ? 16 : 24;
        for (int i = 0; i < teeth; i++) {
            double angle = TAU * i / teeth + (eclipse ? 0 : age * .043);
            double x = Math.sin(angle), z = Math.cos(angle);
            double end = (i & 1) == 0 ? outer : inner;
            if (!eclipse && age < 2) {
                light.beam(RAY, tint, ramp * .71, optic.x, optic.y, optic.z, x * end, .13, z * end, .07, .31);
            }
            arc(light, tint, fade, angle - .1, angle + .1, end, .43, .28 + hot * 1.24, 5);
            if (age < 0) continue;
            double span = Math.min(1, age / 7);
            double h = (eclipse ? 6.7 : 3.8) * span * (1 - age / 17);
            light.beam(PRISM, PEARL, fade, x * end, .14, z * end, x * end, .46 + h, z * end, .42, .031);
            if (hot > 0) light.beam(FLARE, tint, hot, x * inner, .16, z * inner, x * outer, .16, z * outer, .42, 1.56);
        }
        if (hot > 0) light.pulse(PEARL, 1.18 * hot, optic.x, optic.y, optic.z, 1.7, 3.7);
    }

    /** A single ribbon lies flat against the paving, including at a grazing camera angle. */
    private static void mark(TechniqueLight light, int style, int rgb, double alpha, double x, double z, double u,
        double v, double width) {
        double k = width / Math.max(.0001, Math.hypot(x - u, z - v));
        double a = (v - z) * k, c = (x - u) * k;
        light.vertex(style, rgb, alpha, x + a, FLOOR, z + c, 0, 1);
        light.vertex(style, rgb, alpha, x - a, FLOOR, z - c, 0, -1);
        light.vertex(style, rgb, alpha, u - a, FLOOR, v - c, 1, -1);
        light.vertex(style, rgb, alpha, u + a, FLOOR, v + c, 1, 1);
    }

    /** One set of UVs across an arc avoids a bead of light at each tessellation seam. */
    static void arc(TechniqueLight light, int rgb, double alpha, double from, double to, double r, double width,
        double y, int steps) {
        double x = Math.sin(from), z = Math.cos(from);
        for (int i = 1; i <= steps; i++) {
            double u = (double) (i - 1) / steps, v = (double) i / steps, a = from + (to - from) * v;
            double dx = Math.sin(a), dz = Math.cos(a);
            light.vertex(EDGE, rgb, alpha, x * (r - width), y, z * (r - width), u, -1);
            light.vertex(EDGE, rgb, alpha, x * (r + width), y, z * (r + width), u, 1);
            light.vertex(EDGE, rgb, alpha, dx * (r + width), y, dz * (r + width), v, 1);
            light.vertex(EDGE, rgb, alpha, dx * (r - width), y, dz * (r - width), v, -1);
            x = dx;
            z = dz;
        }
    }

    private void shutter(TechniqueLight light, double t, double flash) {
        double r = ObserverPattern.APERTURE;
        double open = smooth(t, 61, 44);
        // A camera flash in the iris, then the afterimage on the locked floor as the shutter closes.
        if (flash > 0) light.pulse(ICE, 1.08 * flash, optic.x, optic.y, optic.z, 1.17, 2.47);
        if (t >= 44 && t < 51) light.pulse(PEARL, .93 * smooth(t, 51, 44), 0, .29, 0, 1.36, 2.85);
        arc(light, PEARL, .81 * open, 0, TAU, r - .04, .21, FLOOR, 72);
        if (t < 45) arc(light, CRIMSON, .92, 0, TAU * Math.min(1, t / 44), r - .28, .29, FLOOR, 72);
        double reach = smooth(t, 0, 41) * smooth(t, 53, 44);
        double q = r * (1 - smooth(t, 11, 44));
        for (int i = 0; i < 8; i++) {
            double a = i * TAU / 8 - .048 * t, x = r * Math.sin(a), z = r * Math.cos(a);
            // The cone narrows before exposure, but its projected circle never changes size.
            if (reach > 0) {
                double f = (1 - .56 * flash) * reach;
                light.beam(
                    RAY,
                    ICE,
                    (.42 + .51 * flash) * reach,
                    optic.x,
                    optic.y,
                    optic.z,
                    x * f + optic.x * (1 - reach),
                    .16 + optic.y * (1 - reach),
                    z * f + optic.z * (1 - reach),
                    .079,
                    .14 + .32 * flash);
            }
            mark(light, EDGE, PEARL, .7 * open, x, z, Math.sin(a + .6) * q, Math.cos(a + .6) * q, .19);
            arc(light, ICE, .7 * open, a - .087, a + .087, r + .26, .29, FLOOR, 4);
        }
    }

    private void arcs(TechniqueLight light, double t, int skill, int beat) {
        boolean sweep = skill == ObserverClock.GAZE;
        double outer = sweep ? ObserverPattern.GAZE_MAX : ObserverPattern.outer(t);
        double inner = sweep ? ObserverPattern.GAZE_MIN : outer - ObserverPattern.DEPTH;
        double half = toRadians(sweep ? ObserverPattern.HALF_GAZE : ObserverPattern.HALF_LEAF);
        int at = ObserverClock.contact(skill, beat);
        double wake = smooth(t, at - 11, at);
        for (int i = 0; i < (sweep ? 1 : 8); i++) {
            double axis = sweep ? toRadians(ObserverPattern.sweep(t)) : i * TAU / 8;
            double a = axis - half, b = axis + half;
            if (light == null) {
                color(beat == 1 ? 0xa34183 : sweep ? 0xd13d4b : 0x913644, .24 + .19 * wake);
                sector(a, b, inner, outer, .046, 12);
                continue;
            }
            arc(light, 0xff997e, .88, a, b, inner + .1, .37, FLOOR, 12);
            arc(light, CRIMSON, .76, a, b, outer - .08, .26, FLOOR, 12);
            if (t < at) {
                // Keep the direction cue within the blade. The gaps between adjacent leaves remain clear.
                double q = t % 14 / 14, pulse = .84 * Math.sin(Math.PI * q);
                if (sweep) {
                    int direction = beat == 0 ? 1 : -1;
                    double heading = axis + direction * (.98 * q - .39) * half;
                    for (int r = 12; r <= 28; r += 8) arrow(light, heading, r, direction, pulse);
                } else arrow(light, axis, outer - 1.21 - 3.36 * q, 0, pulse);
            }
            for (int sign = -1; sign <= 1; sign += 2) {
                double x = Math.sin(axis + sign * half), z = Math.cos(axis + sign * half);
                mark(light, EDGE, PEARL, .72, x * inner, z * inner, x * outer, z * outer, .18);
            }
            if (sweep) gaze(light, axis, inner, outer, wake, t);
            else if (wake > 0) {
                // Each blade lifts its own set of narrow glints. Keep the angular gap out of the light batch.
                for (int j = 0; j < 18; j++) {
                    double phi = axis + half * .93 * Math.sin(j * 7.33);
                    double u = (j * .618 + t * .056) % 1;
                    double r = inner + .38 + (outer - inner - 1.43) * u;
                    double x = Math.sin(phi), z = Math.cos(phi), y = .14 + 2.67 * u * u;
                    light.beam(
                        SPARK,
                        j % 3 == 0 ? PEARL : 0xff5598,
                        .85 * wake,
                        r * x,
                        y,
                        r * z,
                        (r + .89) * x,
                        y + 1.16,
                        (r + .89) * z,
                        .18,
                        .033);
                }
            }
        }
    }

    private void gaze(TechniqueLight light, double axis, double inner, double outer, double wake, double t) {
        double x = Math.sin(axis), z = Math.cos(axis), r = (inner + outer) * .5;
        // The eye focuses halfway down the real sweep. The second light grazes the paving along that bearing.
        double power = .3 + .57 * wake;
        light.tube(RAY, 0xff8059, power, x * r, .18, z * r, optic.x, optic.y, optic.z, .64, 2);
        light.tube(RAY, CRIMSON, power, x * inner, .14, z * inner, x * outer, .14, z * outer, .49, 1.35);
        light.pulse(0xffba74, power, x * r, .28, z * r, .84, 2.2);
        for (int j = -4; j <= 4; j++) {
            double a = axis + toRadians(ObserverPattern.HALF_GAZE) * j / 4;
            double dx = Math.sin(a), dz = Math.cos(a);
            if (j % 2 == 0) light.beam(
                RAY,
                j == 0 ? PEARL : CRIMSON,
                power,
                optic.x,
                optic.y,
                optic.z,
                dx * outer,
                .19,
                dz * outer,
                .11,
                j == 0 ? .79 : .29);
            if (wake > 0) for (int k = 0; k < 10; k++) {
                double d = inner + .33 + (outer - inner - .66) * k / 9;
                double h = 1.35 + .96 * Math.sin(j * 5.26 + k * 8.4 + t * .42);
                light.beam(
                    SPARK,
                    k % 2 == 0 ? PEARL : 0xff683e,
                    .67 * wake,
                    dx * d,
                    .14,
                    dz * d,
                    dx * d,
                    h,
                    dz * d,
                    .137,
                    .028);
            }
        }
    }

    private static void arrow(TechniqueLight light, double angle, double radius, int direction, double alpha) {
        double x = Math.sin(angle), z = Math.cos(angle);
        double dx = direction == 0 ? -x : direction * z, dz = direction == 0 ? -z : -direction * x;
        for (int sign = -1; sign <= 1; sign += 2) {
            mark(
                light,
                EDGE,
                PEARL,
                alpha,
                x * radius,
                z * radius,
                x * radius - dx * .62 + sign * dz * .47,
                z * radius - dz * .62 - sign * dx * .47,
                .2);
        }
    }

    /** The twin glints close on the locked column without shrinking its damage footprint. */
    private static void lanes(TechniqueLight light, double t) {
        double half = ObserverPattern.HALF_WIDTH, end = ObserverPattern.HALF_LENGTH;
        int next = frameBeat(ObserverClock.VOLLEY, t);
        for (int k = 0; k < ObserverClock.count(ObserverClock.VOLLEY, 4); k++) {
            int at = ObserverClock.contact(ObserverClock.VOLLEY, k), lock = ObserverClock.lock(ObserverClock.VOLLEY, k);
            if (t < lock || t >= at + 1) continue;
            double hot = smooth(t, at - 15, at), converge = smooth(t, lock, at);
            for (int i = 0; i < ObserverPattern.COLUMNS; i++) {
                double x = ObserverPattern.column(k, i);
                if (k > next) {
                    // Draw the next row as a slim blue outline. Its centre lies in the current row's safe gap.
                    if (light != null) for (int s = -1; s <= 1; s += 2) {
                        double edge = x + s * half;
                        mark(light, EDGE, BLUE, .42, edge, -end, edge, end, .13);
                        mark(light, EDGE, BLUE, .42, x - half, s * end, x + half, s * end, .13);
                    }
                    continue;
                }
                if (light == null) {
                    color(hot > .5 ? 0xb53550 : 0x664369, .22 + .19 * hot);
                    strip(x, -end, x, end, half, .04);
                    continue;
                }
                int rim = hot > .5 ? 0xffb097 : BLUE;
                double slide = (end - .28) * (1 - converge);
                for (int s = -1; s <= 1; s += 2) {
                    // Thin lateral caustics leave the ends open. Only a short inward bevel marks each corner.
                    double edge = x + s * (half - .05);
                    mark(light, EDGE, rim, .56 + .26 * hot, edge, -end, edge, end, .18);
                    for (int j = -1; j <= 1; j += 2) {
                        mark(light, SPARK, rim, .72, edge, j * (end - .06), x + s * .22, j * (end - .06), .17);
                    }
                    mark(light, FLARE, ICE, .62 - .29 * hot, x - .62, s * slide, x + .62, s * slide, .31);
                }
                mark(light, FLARE, CRIMSON, .36 + .51 * hot, x, -end, x, end, .63);
            }
        }
    }

    /** A flight starts at the real mirror's kick and reaches the floor on the contact tick. */
    static double travel(double age) {
        return Math.pow(smooth(age, -12, 0), 1.6);
    }

    static void tip(Vector3d port, double x, double travel, Vector3d result) {
        result.set(port.x + (x - port.x) * travel, TIP + (port.y - TIP) * (1 - travel), port.z * (1 - travel));
    }

    private void volley(TechniqueLight light, EntityOldEcho eye, CombatGeometry g, double t, double angle) {
        double dx = eye.posX - g.x, dz = eye.posZ - g.z;
        double across = dx * Math.cos(angle) - dz * Math.sin(angle),
            along = dz * Math.cos(angle) + dx * Math.sin(angle);
        for (int k = 0; k < ObserverClock.count(ObserverClock.VOLLEY, 4); k++) {
            int at = ObserverClock.contact(ObserverClock.VOLLEY, k);
            double age = t - at;
            if (age < -16 || age >= 13) continue;
            double travel = travel(age), lag = travel - travel(age - 4);
            // At most two lights per mirror. The next row starts charging as the previous impact fades.
            double flash = smooth(age, -16, -12) * smooth(age, -5, -12);
            for (int i = 0; i < ObserverPattern.COLUMNS; i++) {
                double x = ObserverPattern.column(k, i);
                if (light != null && flash > 0) {
                    // The flash rides the recoiling mirror. The projectile keeps the original launch position.
                    ObserverMotion.socket(i, t, nozzle)
                        .add(across, 0, along);
                    light.pulse(ICE, 1.11 * flash, nozzle.x, nozzle.y, nozzle.z, .86, 2.3);
                }
                if (age < 6) {
                    ObserverMotion.socket(i, Math.min(t, at - 12), nozzle)
                        .add(across, 0, along);
                    tip(nozzle, x, travel, head);
                    if (light == null) shard(x, age, k);
                    else if (travel > 0 && age < 4) needle(light, x, travel, lag, age);
                }
                if (light != null && age >= 0) fracture(light, x, age, i + ObserverPattern.COLUMNS * k);
            }
        }
    }

    /** Keep a finite cross-section even when a player stands directly below the launching mirror. */
    static void axes(Vector3d port, double x, double age, Vector3d shaft, Vector3d wing, Vector3d spine) {
        double turn = smooth(age, -7, 0);
        shaft.set(x - port.x, TIP - port.y, -port.z)
            .normalize(1 - turn);
        shaft.z += Math.copySign(turn, -port.z);
        shaft.normalize();
        spine.set(0, shaft.z, -shaft.y)
            .normalize();
        spine.cross(shaft, wing);
    }

    /** A real eight-faced shard slews into its locked slit, unfurling to full length only on the ground. */
    private void shard(double x, double age, int row) {
        double load = smooth(age, -16, -12) * smooth(age, 6, 1);
        if (load <= 0) return;
        axes(nozzle, x, age, shaft, wing, spine);
        double y = head.y + .41 * smooth(age, -7, 0);
        Tessellator b = Tessellator.instance;
        for (int end = -1; end <= 1; end += 2) {
            double s = (2.91 + (ObserverPattern.HALF_LENGTH - 3) * smooth(age, -4, 0)) * load * end;
            double a = head.x + shaft.x * s, h = y + shaft.y * s, z = head.z + shaft.z * s;
            for (int i = 0; i < 4; i++) {
                color(i == 0 ? PEARL : i == 2 ? 0x4a467d : (row & 1) == 1 ? ICE : 0xff92c1, .91 * load);
                b.addVertex(a, h, z);
                for (int j = i; j <= i + 1; j++) {
                    Vector3d axis = (j & 1) == 0 ? wing : spine;
                    double d = (axis == wing ? ObserverPattern.HALF_WIDTH * .75 : .39) * load * ((j & 2) == 0 ? 1 : -1);
                    b.addVertex(head.x + d * axis.x, y + d * axis.y, head.z + d * axis.z);
                }
                b.addVertex(a, h, z);
            }
        }
    }

    private void needle(TechniqueLight light, double x, double travel, double lag, double age) {
        double dx = nozzle.x - x, dy = nozzle.y - TIP, dz = nozzle.z;
        double span = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (lag * span < .01) return;
        // Colour separation belongs to the volume itself. The tail follows at most four ticks of the flight.
        double back = Math.min(6.4 / span, lag);
        double live = smooth(age, 4, 0) * smooth(travel * span, 0, .81);
        light.tube(
            PRISM,
            ICE,
            1.14 * live,
            head.x,
            head.y,
            head.z,
            head.x + dx * back,
            head.y + dy * back,
            head.z + dz * back,
            .66,
            1.88);
    }

    /** The first spark splits along the existing ground cut. Fragments retain their incoming momentum. */
    private static void fracture(TechniqueLight light, double x, double age, int lane) {
        double hot = smooth(age, 6, 0), q = age / 13, fade = smooth(q, 1, .24);
        if (hot > 0) {
            double end = ObserverPattern.HALF_LENGTH * (.23 + .77 * smooth(age, 0, 3));
            light.pulse(0x7edcff, 1.14 * hot, x, .26, 0, .98, 2.48);
            for (int s = -1; s <= 1; s += 2) mark(light, SPARK, BLUE, .69 * hot, x, s * end, x, 0, .26);
        }
        if (q <= 0) return;
        for (int i = 0; i < 5; i++) {
            double a = (i + lane * .23) * 2.39996;
            double dx = Math.cos(a) * (ObserverPattern.HALF_WIDTH - .04),
                dz = Math.sin(a) * (ObserverPattern.HALF_LENGTH - .2);
            double speed = 3.2 + .91 * (i % 4), tail = Math.max(0, q - .108);
            double y = TIP + speed * q * (1 - q);
            light.beam(
                PRISM,
                i % 3 == 0 ? LILAC : ICE,
                .54 * fade,
                x + dx * q,
                y,
                dz * q,
                x + dx * tail,
                TIP + speed * tail * (1 - tail),
                dz * tail,
                .12,
                .17);
        }
    }
}
