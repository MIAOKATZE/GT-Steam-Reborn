// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import static com.miaokatze.gtsr.client.echo.BattlefieldScenes.Scene.arc;
import static com.miaokatze.gtsr.client.echo.BattlefieldScenes.Scene.smooth;
import static com.miaokatze.gtsr.client.echo.BattlefieldScenes.Scene.unit;
import static java.lang.Math.PI;
import static java.lang.Math.cos;
import static java.lang.Math.sin;

import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.client.encounter.CourtRift;
import com.miaokatze.gtsr.client.encounter.FineRuneRenderer;
import com.miaokatze.gtsr.client.encounter.TechniqueLight;
import com.miaokatze.gtsr.client.encounter.TechniqueMaterial;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock.Area;
import com.miaokatze.miaokatzecore.api.animation.MiaoBlockMotion;
import com.miaokatze.miaokatzecore.client.render.GlScope;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * A single translucent batch in the locked combat frame. Even without a program the silhouettes,
 * feathered crests, colour and locations of all safety boundaries are determined by this mesh.
 */
@SideOnly(Side.CLIENT)
class CourtLight {

    static final int ICE = 0xB5F4FF, WHITE = 0xF3FFFD, BLUE = 0x52C8FF;
    private final CourtWave water;
    private double eyeX, eyeY, eyeZ;
    private boolean low, shader;
    private boolean drawing;
    private boolean fractured;

    CourtLight(int skill) {
        water = skill == CourtClock.TIDE ? new CourtWave() : null;
    }

    void viewpoint(double x, double y, double z) {
        eyeX = x;
        eyeY = y;
        eyeZ = z;
    }

    void draw(CourtScene scene, double ox, double oy, double oz, double t, boolean compact) {
        double x = scene.x - ox, y = scene.y - oy, z = scene.z - oz;
        double dx = ActiveRenderInfo.objectX - x, dz = ActiveRenderInfo.objectZ - z;
        viewpoint(dx * scene.ux + dz * scene.uz, ActiveRenderInfo.objectY - y, dx * scene.fx + dz * scene.fz);
        try (GlScope ignored = new GlScope()) {
            FineRuneRenderer.unlit();
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glShadeModel(GL11.GL_SMOOTH);
            GL11.glPushMatrix();
            shader = false;
            try {
                GL11.glTranslated(x, y, z);
                GL11.glRotated(Math.toDegrees(Math.atan2(scene.fx, scene.fz)), 0, 1, 0);
                fractured = scene.skill == CourtClock.RIFT && CourtRift.draw(t, fracture(t));
                shader = TechniqueMaterial.COURT.bind(t, scene.skill);
                Tessellator.instance.startDrawingQuads();
                drawing = true;
                emit(scene, t, compact || dx * dx + dz * dz > 55 * 55);
            } finally {
                try {
                    finishBatch();
                } finally {
                    GL11.glPopMatrix();
                }
            }
        }
    }

    private void finishBatch() {
        try {
            if (drawing) Tessellator.instance.draw();
        } finally {
            drawing = false;
            if (shader) ShaderProgram.unbind();
            shader = false;
        }
    }

    void emit(CourtScene scene, double t, boolean compact) {
        low = compact;
        int s = scene.skill;
        int beat = 0;
        while (beat + 1 < CourtClock.count(s) && t >= CourtClock.through(s, beat) + 1) ++beat;
        if (s != CourtClock.WEIGHT && s != CourtClock.BOIL && s != CourtClock.RIFT) {
            double progress = CourtClock.progress(s, beat, t);
            int from = CourtClock.firstZone(s, beat), to = CourtClock.firstZone(s, beat + 1);
            int start = beat == 0 ? 0
                : s == CourtClock.RAIN ? CourtClock.contact(s, beat - 1) : CourtClock.through(s, beat - 1) + 1;
            int hit = CourtClock.contact(s, beat);
            double charge = smooth(t, start, hit);
            double alpha = smooth(t, start, start + 4)
                * (1 - smooth(t, CourtClock.through(s, beat), CourtClock.through(s, beat) + 5));
            if (alpha > .002) for (int i = from; i < to; i++) {
                Area area = CourtClock.area(s, i);
                mark(area, progress, charge, alpha, scene.geometry.radius, 0);
                if (s == CourtClock.TIDE && t < hit) {
                    // A low track runs ahead of each breaker. Neither track crosses the eight-block passage.
                    for (int j = -1; j <= 1; j += 2) {
                        double x = area.x + j * area.width * .5;
                        stripe(x, .04, 0, x, .04, area.travel, .095, BLUE, .55 * alpha);
                    }
                }
            }
        }
        switch (s) {
            case CourtClock.GATE -> gate(t);
            case CourtClock.SPIKES -> spikes(t);
            case CourtClock.BOLT -> storm(scene, t);
            case CourtClock.BOIL -> fever(scene, t);
            case CourtClock.BOOK -> volume(t);
            case CourtClock.FALL -> fall(t);
            case CourtClock.CROSS -> crossing(scene, t);
            case CourtClock.SURGE -> surge(t, Math.min(36, scene.geometry.radius));
            case CourtClock.RIFT -> rift(scene, t);
            case CourtClock.RAIN -> rain(t);
            case CourtClock.WEIGHT -> weight(scene, t);
            case CourtClock.BOUNCE -> bounce(scene, t);
            case CourtClock.TIDE -> water.draw(this, t, compact);
        }
    }

    // Negative V selects the textured floor wash. V=0..1 is reserved for the closed water surface.
    void vertex(double x, double y, double z, double u, double v, int rgb, double alpha) {
        Tessellator batch = Tessellator.instance;
        batch.setColorRGBA_I(rgb, (int) (255 * Math.max(0, Math.min(1, alpha))));
        batch.addVertexWithUV(x, y, z, u, v);
    }

    static double noise(int k) {
        int h = k * 0x7feb352d + 0x1a6fda9;
        h = (h ^ h >>> 16) * 0x846ca68b;
        return ((h ^ h >>> 16) & 65535) / 65536.;
    }

    static double hold(double t, double a, double b, double c, double d) {
        return smooth(t, a, b) * (1 - smooth(t, c, d));
    }

    private void mark(Area a, double progress, double power, double alpha, double limit, double slope) {
        double x = a.x, z = a.at(progress), y = slope > 0 ? .114 : .047;
        int edge = power > .93 ? WHITE : ICE;
        double width = .14 + power * .08, wash = alpha * (.21 + power * .18);
        if (a.radius > 0) {
            double radius = a.radius > 30 ? Math.min(limit, a.radius) : a.radius;
            band(x, y, z, a.inner, radius, BLUE, wash, wash, -2);
            ring(x, y + .009, z, radius, width, edge, alpha);
            if (a.inner > 0) ring(x, y + .009, z, a.inner, width, edge, alpha);
            return;
        }
        double rx = a.cos * a.width / 2, rz = -a.sin * a.width / 2;
        double fx = a.sin * a.depth / 2, fz = a.cos * a.depth / 2;
        double back = y + slope * (z - fz), front = y + slope * (z + fz);
        vertex(x - rx - fx, back, z - rz - fz, 0, -2, BLUE, wash);
        vertex(x + rx - fx, back, z + rz - fz, 1, -2, BLUE, wash);
        vertex(x + rx + fx, front, z + rz + fz, 1, -1, BLUE, wash);
        vertex(x - rx + fx, front, z - rz + fz, 0, -1, BLUE, wash);
        for (int k = -1; k <= 1; k += 2) {
            double h = k > 0 ? front : back;
            stripe(x + k * rx - fx, back, z + k * rz - fz, x + k * rx + fx, front, z + k * rz + fz, width, edge, alpha);
            stripe(x - rx + k * fx, h, z - rz + k * fz, x + rx + k * fx, h, z + rz + k * fz, width, edge, alpha);
        }
    }

    private void ring(double x, double y, double z, double r, double w, int rgb, double alpha) {
        if (r <= .02 || alpha < .005) return;
        double width = Math.min(r, w * (shader ? 1.31 : .76));
        if (shader) band(x, y, z, r - width, r + width, rgb, alpha, alpha, 9);
        else if (w < .04) band(x, y, z, r - width, r + width, rgb, alpha, alpha, 3);
        else {
            band(x, y, z, r - width, r, rgb, 0, alpha, 3);
            band(x, y, z, r, r + width, rgb, alpha, 0, 3);
        }
    }

    private void band(double x, double y, double z, double a, double b, int rgb, double strength, double fade,
        int layer) {
        int n = low ? 36 : b > 12 ? 112 : 64;
        if (b < .8) n = low ? 9 : 12;
        double px = 1, pz = 0;
        for (int i = 1; i <= n; ++i) {
            double angle = i * 2 * PI / n, dx = cos(angle), dz = sin(angle);
            vertex(x + a * px, y, z + a * pz, layer == 9 ? -1 : 0, layer, rgb, strength);
            vertex(x + b * px, y, z + b * pz, 1, layer < 0 ? -1 : layer, rgb, fade);
            vertex(x + b * dx, y, z + b * dz, 1, layer < 0 ? -1 : layer, rgb, fade);
            vertex(x + a * dx, y, z + a * dz, layer == 9 ? -1 : 0, layer, rgb, strength);
            px = dx;
            pz = dz;
        }
    }

    private void stripe(double x, double y, double z, double u, double v, double w, double width, int color,
        double alpha) {
        double d = width * (shader ? 1.31 : .76) / Math.max(.001, Math.hypot(w - z, u - x));
        double a = (w - z) * d, b = (x - u) * d;
        ribbon(x, y + .006, z, a, 0, b, u, v + .006, w, a, 0, b, 9, 9, color, alpha, alpha);
    }

    /** Only the fracture itself is opaque. Its two illuminated lips use the same feathered edge as warnings. */
    private void fissure(Area cut, double y, double split, int color) {
        double x = cut.x, z = cut.z, a = cut.cos * cut.width * split * .5, b = -cut.sin * cut.width * split * .5;
        double dx = cut.sin * cut.depth * .5, dz = cut.cos * cut.depth * .5;
        vertex(x - dx - a, y, z - dz - b, 0, 3, color, split);
        vertex(x + dx - a, y, z + dz - b, 1, 3, color, split);
        vertex(x + dx + a, y, z + dz + b, 1, 3, color, split);
        vertex(x - dx + a, y, z - dz + b, 0, 3, color, split);
    }

    /** Taper close geometry even when a shader pack owns the active program. */
    private double clearance(double x, double y, double z, double radius) {
        double dx = eyeX - x, dy = eyeY - y, dz = eyeZ - z;
        double near = .51 + radius * .66, far = 1.46 + radius * 2.24;
        return smooth(dx * dx + dy * dy + dz * dz, near * near, far * far);
    }

    /** A tapered shaft with actual endpoints. View-aligned expansion also works from directly overhead. */
    void ray(double x, double y, double z, double u, double v, double w, double tail, double head, int color, double a,
        double b) {
        ray(x, y, z, u, v, w, tail, head, color, a, b, false);
    }

    private void ray(double x, double y, double z, double u, double v, double w, double tail, double head, int color,
        double a, double b, boolean bolt) {
        a *= clearance(x, y, z, tail);
        b *= clearance(u, v, w, head);
        if (a + b < .004) return;
        double dx = u - x, dy = v - y, dz = w - z;
        double ax = eyeX - x, ay = eyeY - y, az = eyeZ - z;
        double i = dy * az - dz * ay, j = dz * ax - dx * az, k = dx * ay - dy * ax;
        double length = Math.sqrt(i * i + j * j + k * k);
        if (length < .00001) {
            i = 1;
            j = k = 0;
            length = 1;
        }
        i /= length;
        j /= length;
        k /= length;
        if (bolt) {
            // Overlap adjacent tips by the rolled ends only. A squared-off corona exposes every kink.
            ribbon(
                x - dx * .24,
                y - dy * .24,
                z - dz * .24,
                tail * i,
                tail * j,
                tail * k,
                u + dx * .24,
                v + dy * .24,
                w + dz * .24,
                head * i,
                head * j,
                head * k,
                10,
                11,
                color,
                a,
                b);
        } else ribbon(x, y, z, tail * i, tail * j, tail * k, u, v, w, head * i, head * j, head * k, 2, 2, color, a, b);
    }

    /**
     * Pin curved cuts to a shared centreline, otherwise triangulation bends the highlight at every join.
     * With a pack, interpolate to transparent sides. Fine droplets and sparks need just one quad.
     */
    private void ribbon(double x, double y, double z, double a, double b, double c, double u, double v, double w,
        double d, double e, double f, double from, double to, int color, double start, double end) {
        boolean simple = shader || from == 2 && a * a + b * b + c * c + d * d + e * e + f * f < .011;
        int step = simple && (from < 4 || from > 5) ? 2 : 1;
        for (int i = -1; i < 1; i += step) {
            int j = i + step;
            double left = simple || i == 0 ? 1 : 0, right = simple || j == 0 ? 1 : 0;
            vertex(x + i * a, y + i * b, z + i * c, i, from, color, start * left);
            vertex(x + j * a, y + j * b, z + j * c, j, from, color, start * right);
            vertex(u + j * d, v + j * e, w + j * f, j, to, color, end * right);
            vertex(u + i * d, v + i * e, w + i * f, i, to, color, end * left);
        }
    }

    private void curtain(double x, double z, double u, double w, double base, double height, int color, double alpha) {
        vertex(x, base, z, 0, 4, color, alpha);
        vertex(u, base, w, 1, 4, color, alpha);
        vertex(u, base + height, w, 1, 5, color, 0);
        vertex(x, base + height, z, 0, 5, color, 0);
    }

    private void shock(double x, double z, double age, double radius) {
        if (age < 0 || age > 20) return;
        double q = 1 - smooth(age, 0, 20), r = .07 + radius * (1 - q);
        ring(x, .14 + 1.12 * q, z, r, .11 + .24 * q, ICE, q);
        band(x, .1, z, r * .62, r, ICE, 0, q * .85, 3);
    }

    private void gate(double t) {
        double alpha = hold(t, 1, 20, 65, 79);
        Area gate = CourtClock.area(CourtClock.GATE, 0);
        int w = (int) gate.width / 2;
        double depth = gate.depth * .5;
        double gap = depth - (depth - .02) * smooth(t, 18, 64), flash = hold(t, 56, 64, 65, 80);
        for (int side = -1; side <= 1; side += 2) {
            double z = 14 + side * gap;
            double scope = smooth(Math.abs(eyeZ - z), .25, 1.28);
            curtain(-w, z, w, z, .08, 5 + 15 * flash, ICE, .78 * alpha * scope);
            stripe(-w, .105, z, w, .105, z, .175, WHITE, alpha);
            for (int i = 1 - w; i < w; ++i) {
                double h = .14 + .72 * noise(i) + flash * 4.8 * noise(-i);
                double visibility = smooth(Math.hypot(i - eyeX, z - eyeZ), .32, 1.1);
                ray(i, .09, z, i, h, z, .044, .013, WHITE, alpha * visibility, 0);
                double q = (noise(i + 17) + .043 * t) % 1, y = .2 + 8.4 * q;
                double drift = side * (1.1 + .65 * noise(i + 3)) * (1 - q);
                ray(i, y, z, i, y + .18, z + drift, .049, .012, ICE, alpha * visibility * (1 - q), 0);
            }
        }
        // Compress the weave between both planes, then let the seam flare out from the centre.
        double weave = smooth(gap, .06, 1.12) * alpha;
        if (weave > .002) for (int k = -9; k <= 9; k++) {
            double z = gate.z + gap * k / 10.;
            stripe(-w, .09, z, w, .09, z, .014, WHITE, weave * .46);
        }
        if (flash > .002) {
            double span = w * smooth(t, 56, 64);
            stripe(-span, .15, gate.z, span, .15, gate.z, .73 * flash, BLUE, flash);
            stripe(-span, .16, gate.z, span, .16, gate.z, .19, WHITE, flash);
        }
    }

    private void spikes(double t) {
        if (t <= 50 || t >= 94) return;
        Area field = CourtClock.area(CourtClock.SPIKES, 0);
        int r = (int) field.radius;
        double alpha = hold(t, 50, 61, 65, 83);
        double sweep = smooth(t, 55, 65);
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (!field.contains(x, z + field.z, 0)) continue;
            double h = CourtScene.spike(x, z, t);
            if (h <= .04) continue;
            int k = CourtScene.spikeIndex(x, z);
            double skew = .32 * smooth(h, 0, 3);
            double u = x * 1.04 + skew * (noise(k + 131) - .5);
            double w = 14 + z * 1.04 + skew * (noise(k + 83) - .5);
            double flare = hold(t, 54 + noise(k) * 5, 62, 63, 74 + noise(k) * 5);
            ray(x - .28, h * .31 * sweep, 14 + z, u, h + .08, w, .035, .085 + .074 * flare, ICE, 0, alpha);
            ray(u, h, w, u, h + .28 + 1.65 * flare, w, .048 + .091 * flare, 0, WHITE, alpha, 0);
        }
        shock(0, 14, t - 62, field.radius);
    }

    private void lightning(double t, double x, double y, double z, double u, double v, double w, int seed, double alpha,
        double width, int n) {
        if (alpha <= .002) return;
        double px = x, py = y, pz = z;
        int step = (int) Math.floor(t * .88) * 374;
        for (int i = 1; i <= n; i++) {
            double f = i / (double) n;
            int k = seed + i * 17;
            double wiggle = Math.min(1, n * f) * Math.min(1, n * (1 - f));
            double a = x + (u - x) * f + wiggle * ((noise(k) - .5) * 2.8 + noise(k + step) - .5);
            double b = y + (v - y) * f + wiggle * (noise(k + 1 + step) - .5);
            double c = z + (w - z) * f + wiggle * ((noise(k + 2) - .5) * 2.8 + noise(k + 2 + step) - .5);
            double r = width * (.87 + noise(k + 3) * .48);
            if (shader) ray(px, py, pz, a, b, c, r * 3.6, r * 3.6, BLUE, alpha, alpha, true);
            else {
                ray(px, py, pz, a, b, c, r * 2.6, r * 2.4, BLUE, alpha * .28, alpha * .25);
                ray(px, py, pz, a, b, c, r, r, WHITE, alpha, alpha);
            }
            if (!low && i % 4 == 2) {
                double dx = (noise(k + 4) - .5) * 4.5, dz = (noise(k + 5) - .5) * 4.5;
                ray(px, py, pz, a + dx, b + .43, c + dz, r * .58, r * .35, ICE, alpha, .85 * alpha);
                ray(a + dx, b + .43, c + dz, a + 1.38 * dx, b + 3.15, c + 1.38 * dz, r * .35, .005, ICE, alpha, 0);
            }
            px = a;
            py = b;
            pz = c;
        }
    }

    private void storm(CourtScene scene, double t) {
        Area halo = CourtClock.area(CourtClock.BOLT, 1);
        double core = hold(t, 51, 60, 62, 72), burst = hold(t, 87, 96, 99, 109);
        double f = smooth(t, 51, 60);
        double ion = hold(t, 24, 52, 60, 71);
        if (ion > .002) {
            for (int i = 0; i < (low ? 12 : 32); i++) {
                double angle = 2.4 * i + t * .023, q = (noise(i) + t * .062) % 1;
                double r = (halo.inner - .15) * (1 - q), h = .1 + q * q * (.8 + 3.3 * f);
                ray(
                    r * cos(angle),
                    h,
                    14 + r * sin(angle),
                    r * .67 * cos(angle),
                    h * 1.43,
                    14 + r * .67 * sin(angle),
                    .018,
                    .056,
                    ICE,
                    0,
                    ion * sin(q * PI));
            }
            spark(0, .32, 14, 1.62, ion, WHITE);
        }
        if (core > .002) {
            lightning(
                t,
                0,
                .1,
                14,
                scene.mouth.x * f,
                scene.mouth.y * f,
                14 + (scene.mouth.z - 14) * f,
                1,
                core,
                .36,
                40);
            for (int i = 0; i < (low ? 4 : 8); ++i) {
                double a = i * 2.4, r = 2 + (halo.inner - 2.4) * noise(i);
                lightning(t, r * cos(a), .1, 14 + r * sin(a), 0, 9 * core, 14, 14 * i, core, .102, 11);
            }
        }
        if (burst > .002) {
            // A narrow afterglow on the ground connects the feet of the outer discharges.
            double reach = halo.inner + (halo.radius - halo.inner) * smooth(t, 87, 96);
            band(0, .106, halo.z, halo.inner, reach, 0x6885FD, 0, .62 * burst, 3);
            int n = low ? 10 : 22;
            for (int i = 0; i < n; i++) {
                double a = i * 2 * PI / n, r = halo.inner + .8 + noise(i) * (halo.radius - halo.inner - 1.6);
                double x = r * sin(a), z = 14 + r * cos(a);
                double h = (5.5 + noise(i + 13) * 9.5) * smooth(t, 86, 96);
                lightning(t, x, .05, z, x * 1.16, h, 14 + (z - 14) * 1.16, i * 28, burst, .12, 12);
                lightning(
                    t,
                    x,
                    .2,
                    z,
                    sin(a + 2 * PI / n) * 11,
                    .3,
                    14 + cos(a + 2 * PI / n) * 11,
                    i * 38,
                    burst,
                    .074,
                    5);
            }
        }
        // The ring returns to the original body of the strike. Branches stay inside the inner disk.
        int back = CourtClock.contact(CourtClock.BOLT, 2);
        double inward = hold(t, back - 20, back - 8, back, back + 14);
        if (inward > .002) {
            double sweep = smooth(t, back - 20, back), lash = hold(t, back - 5, back, back + 1, back + 12);
            double r = halo.inner * (1 - sweep);
            ring(0, .14, 14, r, .26, WHITE, inward);
            int n = low ? 6 : 14;
            for (int j = 0; j < n; ++j) {
                double a = j * 2 * PI / n, reach = halo.inner * (.74 + .24 * noise(j + 88));
                double x = reach * sin(a), z = reach * cos(a);
                lightning(
                    t,
                    x,
                    .2,
                    z + 14,
                    r * sin(a),
                    .35 + 3.7 * sweep,
                    14 + r * cos(a),
                    51 * j,
                    inward * .88,
                    .11,
                    7);
            }
            if (lash > .002) {
                lightning(t, 0, 17, 14, 0, .04, 14, 611, lash, .48, 36);
                spark(0, .43, 14, 2.1, lash, WHITE);
            }
        }
        shock(0, 14, t - back, halo.inner);
        shock(0, 14, t - 60, halo.inner);
        if (t >= 96 && t < 109) ring(0, .23, halo.z, halo.radius, .22, ICE, burst);
    }

    private void fever(CourtScene scene, double t) {
        // Heat rises around the actual participants. The floor remains deliberately unmarked.
        double g = hold(t, 12, 44, 49, 66);
        if (g < .003) return;
        double flare = hold(t, 39, CourtClock.BOIL_START, 49, 60);
        spark(scene.mouth.x, scene.mouth.y, scene.mouth.z, 2.3, .75 * flare, 0xFF633E);
        spark(scene.mouth.x, scene.mouth.y, scene.mouth.z, .92, flare, 0xFFF4AB);
        for (int i = 0; i < (low ? 60 : 156); ++i) {
            double a = i * 2.4, r = 11 + noise(i) * 9;
            double k = unit(t - 18 * noise(i + 23), 6, 48);
            double x = scene.mouth.x + r * cos(a) * (1 - k), z = scene.mouth.z + r * sin(a) * (1 - k);
            double y = scene.mouth.y - (1 - k) * (13 + 6 * noise(i + 37));
            double run = Math.min(1 - k, .13);
            ray(
                x,
                y,
                z,
                x - r * run * cos(a),
                y + 14 * run,
                z - r * run * sin(a),
                .15,
                .035,
                i % 5 == 0 ? 0xFFB158 : 0xFF746C,
                0,
                g * (1 - smooth(k, .93, 1)));
        }
    }

    private void volume(double t) {
        double g = hold(t, 3, 20, 112, 154);
        double reach = 1.43 - .89 * smooth(t, 20, 86);
        double k = hold(t, 74, 90, 91, 105);
        for (int sign = -1; sign <= 1; sign += 2) {
            double x = sign * 4;
            stripe(x, .096, -20, x, .096, 20, .22, WHITE, g);
            for (int z = -19; z < 20; z += 2) {
                stripe(x + sign * .09, .09, z, x + sign * reach, .09, z, .053, ICE, g);
                if (k > .002) ray(x, .1, z, x, 1 + k * 5, z, .1, .041, 0xFFE2A7, k, 0);
            }
            curtain(x, -20, x, 20, .07, k * 4, ICE, k * .56);
        }
    }

    private void fall(double t) {
        double g = hold(t, 5, 36, 81, 100), a = g * (.46 + .47 * smooth(t, 37, 79));
        vertex(-7, .032, 7, 0, 3, 0x08131C, a);
        vertex(7, .032, 7, 1, 3, 0x08131C, a);
        vertex(7, .032, 21, 1, 3, 0x08131C, a);
        vertex(-7, .032, 21, 0, 3, 0x08131C, a);
        double h = CourtScene.ceiling(t);
        // Keep the moving square distinct from the fixed shadow at all camera elevations.
        for (int s = -7; s <= 7; s += 14) {
            stripe(s, h + .03, 7, s, h + .03, 21, .11, ICE, g);
            stripe(-7, h + .03, 14 + s, 7, h + .03, 14 + s, .11, ICE, g);
        }
        if (t > 80) {
            shock(0, 14, t - 80, 9.9);
            return;
        }
        for (int i = -7; i <= 7; i += 14)
            for (int j = -7; j <= 7; j += 14) ray(i, .1, 14 + j, i, h, 14 + j, .022, .109, ICE, .48 * g, .95 * g);
    }

    /** Each edge travels the entire strip in six ticks and passes the intersection on the strike. */
    static double front(double age) {
        return smooth(age, -3, 3) - .5;
    }

    private void crossing(CourtScene scene, double t) {
        for (int beat = 0; beat < 3; beat++) {
            double age = t - CourtClock.contact(CourtClock.CROSS, beat);
            double power = hold(age, -4.6, -1, 1.5, 5.8);
            if (power < .002) continue;
            double hit = hold(age, -2, 0, .6, 7), peak = hold(age, -1.1, 0, .3, 3);
            int color = beat == 0 ? 0x8DDBFF : beat == 1 ? 0xFFDB98 : 0xCAABFF;
            for (int k = 0; k < 2; k++) {
                Area cut = CourtClock.area(CourtClock.CROSS, beat * 2 + k);
                double dx = cut.sin, dz = cut.cos;
                double d = front(age) * cut.depth;
                double x = cut.x + dx * d, z = cut.z + dz * d;
                // The two high anchors are on opposite sides of the broken ring. Feather the low
                // end when looking along an active strip, keeping the edge of the warning readable.
                double u = scene.edges[k].x, v = scene.edges[k].y, w = scene.edges[k].z;
                double plane = Math.abs((eyeX - cut.x) * dz - (eyeZ - cut.z) * dx);
                double glow = power * (.19 + .8 * smooth(plane, .1, 1.65));
                double width = .37 + .047 * beat;
                ribbon(x, .17, z, dz * width, 0, -dx * width, u, v, w, dz * .052, 0, -dx * .052, 4, 5, color, glow, 0);
                ray(x, .17, z, u, v, w, .118, .041, WHITE, glow, power * .76);
                for (int j = 1; j <= 6; ++j) {
                    double prev = front(age - .19 * j) * cut.depth;
                    if (prev >= d - .01) continue;
                    ray(cut.x + dx * prev, .15, cut.z + dz * prev, u, v, w, .17, .035, color, glow * .046 * (7 - j), 0);
                }
                if (hit > .002) {
                    double a = .5 * cut.depth;
                    stripe(cut.x - a * dx, .23, cut.z - a * dz, cut.x + a * dx, .23, cut.z + a * dz, .38, color, hit);
                }
            }
            spark(0, .45, 14, 1.59, peak, WHITE);
            if (!drawing) return;
            // Resolve the late world lights after releasing the field material. The geometrical
            // cut above survives in the fixed pipeline and under external shader packs.
            finishBatch();
            try (TechniqueLight light = TechniqueLight.begin(t)) {
                if (!TechniqueLight.volumeReady()) return;
                for (int k = 0; k < 2; k++) {
                    Area cut = CourtClock.area(CourtClock.CROSS, beat * 2 + k);
                    double d = front(age) * cut.depth, x = cut.x + cut.sin * d, z = cut.z + cut.cos * d;
                    light.tube(
                        beat == 1 ? TechniqueLight.ARC : TechniqueLight.PRISM,
                        color,
                        power * .88,
                        x,
                        .18,
                        z,
                        scene.edges[k].x,
                        scene.edges[k].y,
                        scene.edges[k].z,
                        .52 + .047 * beat,
                        2.4);
                    double lift = MiaoBlockMotion.pulse(unit(age, -1, 20));
                    double dx = cut.sin * cut.depth * .5, dz = cut.cos * cut.depth * .5;
                    double y = .43 + .86 * lift;
                    light.tube(
                        TechniqueLight.RAY,
                        color,
                        hit * .69,
                        cut.x - dx,
                        y,
                        cut.z - dz,
                        cut.x + dx,
                        y,
                        cut.z + dz,
                        .35,
                        2.55);
                    if (Math.abs(d) > 1.3) light.pulse(color, hit * .84, x, y, z, .76, 2.65);
                }
                light.pulse(WHITE, peak * clearance(0, .53, 14, 1), 0, .53, 14, .96, 3.2);
            }
            return;
        }
    }

    private void surge(double t, double field) {
        for (int i = 0; i < 3; i++) {
            double at = CourtClock.contact(CourtClock.SURGE, i);
            double age = t - at;
            if (age < -6 || age >= 26) continue;
            // The fixed lip answers instantly. The secondary crest follows the displaced paving.
            double lip = hold(age, -6, 0, 1.4, 11);
            double force = .83 + .24 * i;
            boolean outer = i == 1;
            if (lip > .001) {
                double spread = 2.8 * force * lip;
                band(
                    0,
                    .12,
                    0,
                    outer ? 16 : 16 - spread,
                    outer ? Math.min(field, 16 + spread) : 16,
                    BLUE,
                    outer ? .82 * lip : 0,
                    outer ? 0 : .82 * lip,
                    3);
                ring(0, .22, 0, 16, .17 + .31 * lip, WHITE, lip);
                if (i == 2) band(0, .18, 0, 16 - spread, 16, 0xD1ABFF, 0, .62 * lip, 3);
                double h = lip * force;
                int n = low ? 48 : 112;
                double x = 16, z = 0;
                for (int j = 1; j <= n; j++) {
                    double a = j * 2 * PI / n, u = 16 * cos(a), w = 16 * sin(a);
                    double height = h * (1.9 + 1.48 * noise(j / 3));
                    double near = smooth(Math.hypot(eyeX - u, eyeZ - w), .9, 3);
                    curtain(x, z, u, w, .13, height, BLUE, near * lip * .57);
                    ray(u, .19, w, u, height * 1.38, w, .091, .009, WHITE, near * lip, 0);
                    x = u;
                    z = w;
                }
            }
            if (age < 0) continue;
            double r = CourtScene.wavefront(i, age, field);
            double alpha = 1 - smooth(age, 12, 20);
            if (alpha < .002 || r < .05) continue;
            ring(0, .24 + 3.16 * alpha, 0, r, .34 * force, WHITE, alpha);
            double back = outer ? Math.max(16, r - 1.34) : Math.max(0, Math.min(16, r + (i == 0 ? -1.34 : 1.34)));
            ring(0, .29 + 2.12 * alpha, 0, back, .15, ICE, alpha);
            int count = low ? 48 : 112;
            for (int j = 0; j < count; j++) {
                double angle = j * 2 * PI / count, next = (j + 1) * 2 * PI / count;
                double x = r * cos(angle), z = r * sin(angle), far = smooth(Math.hypot(x - eyeX, z - eyeZ), 1, 3);
                double gust = .66 + .12 * sin(31 * angle + age * .35) + .22 * cos(46 * angle - age * .51);
                curtain(x, z, r * cos(next), r * sin(next), .14, (1.3 + 4 * gust) * alpha, ICE, .54 * alpha * far);
            }
        }
    }

    static double fracture(double t) {
        return hold(t, 166, 193, 201, 231) * (.23 + .77 * hold(t, 187, 200, 202, 226));
    }

    private void rift(CourtScene scene, double t) {
        // The next warning begins while the previous rift is still harmful. Draw both footprints.
        int skill = CourtClock.RIFT;
        for (int k = 0; k < CourtClock.count(skill); ++k) {
            int first = CourtClock.contact(skill, k), last = CourtClock.through(skill, k);
            int from = k == 0 ? 0 : CourtClock.contact(skill, k - 1);
            double alpha = hold(t, from, from + 5, last, last + 5);
            if (alpha < .001) continue;
            double slope = k == 1 ? Math.tan(CourtScene.spineTilt(t)) : 0;
            for (int i = CourtClock.firstZone(skill, k); i < CourtClock.firstZone(skill, k + 1); ++i)
                mark(CourtClock.area(skill, i), 0, smooth(t, from, first), alpha, scene.geometry.radius, slope);
        }
        double rim = hold(t, 79, 92, 260, 299);
        double axis = hold(t, 143, 148, CourtClock.through(skill, 1), 191);
        double split = hold(t, 191, 200, CourtClock.through(skill, 2), 278);
        if (rim > .001) {
            double bound = Math.max(18.01, Math.min(36, scene.geometry.radius));
            band(0, .019, 0, 18, bound, 0x020613, rim * .96, rim, 3);
            ring(0, .14, 0, 18, .22, 0x5091BE, .79 * rim);
            // Retain staggered sections of the original horizon behind the missing rim, low in the frame.
            int n = low ? 24 : 60;
            for (int j = 0; j < n; j++) {
                double from = j * 2 * PI / n, to = (j + 1) * 2 * PI / n;
                double h = rim * (1.7 + 4.1 * noise(j / 3) + 1.3 * split);
                double x = bound * Math.cos(from), z = bound * Math.sin(from);
                double u = bound * Math.cos(to), w = bound * Math.sin(to);
                curtain(x, z, u, w, 0, h, 0x071421, rim * .92);
                ray(x, h, z, u, h, w, .036, .036, ICE, rim * .69, rim * .69);
            }
        }
        if (axis > .001) openCut(1, t, axis);
        double tear = fracture(t);
        if (tear > .001) {
            for (int i = 0; i < 3; i++) {
                Area a = CourtClock.area(CourtClock.RIFT, 2 + i);
                double drift = i == 0 ? .66 : i == 1 ? -.83 : 0;
                if (!fractured && i < 2) {
                    // Two inclined open wounds remain visible even with an external shader pack.
                    double px = a.x, py = .19, pz = a.z, side = 0;
                    for (int j = 1; j <= 32; j++) {
                        double h = j * 1.18 * smooth(t, 166, 197);
                        double x = a.x + drift * h + .22 * sin(h * 2.73 + t * .12);
                        double z = a.z - .14 * h, edge = tear * (.38 + .17 * sin(.38 * h + t * .28));
                        ribbon(px, py, pz, side, 0, 0, x, h, z, edge, 0, 0, 3, 3, 0x010814, tear, tear);
                        for (int k = -1; k <= 1; k += 2)
                            ray(px + k * side, py, pz, x + k * edge, h, z, .11, .11, ICE, tear, tear);
                        px = x;
                        py = h;
                        pz = z;
                        side = edge;
                    }
                }
                for (int j = 0; j < (low ? 17 : 62); ++j) {
                    double along = a.depth * (noise(j + 19) - .5), rise = (noise(j + 33) + t * .0075) % 1;
                    double h = rise * rise * (5 + noise(j + 45) * 12) * tear;
                    double x = a.x + along * a.sin + h * drift, z = a.z + along * a.cos - h * .115;
                    ray(x, h, z, x + .45 * drift, h + .45, z - .052, .033, .009, ICE, tear * (1 - rise), 0);
                }
            }
        }
        if (split > .001) for (int i = 2; i < 5; ++i) openCut(i, t, split);
    }

    static double riftPulse(int beat, double t) {
        int first = CourtClock.contact(CourtClock.RIFT, beat);
        int last = CourtClock.through(CourtClock.RIFT, beat);
        if (t < first - 4 || t > last + 5) return 0;
        double dt = t - first;
        double distance = Math.abs(dt - CourtClock.RIFT_INTERVAL * Math.rint(dt / CourtClock.RIFT_INTERVAL));
        return 1 - smooth(distance, 0, 5);
    }

    private void openCut(int zone, double t, double split) {
        Area a = CourtClock.area(CourtClock.RIFT, zone);
        int beat = CourtClock.beat(CourtClock.RIFT, zone);
        double pulse = riftPulse(beat, t);
        double half = a.width * .5 * split, r = a.depth * .5;
        double x = r * a.sin, z = r * a.cos;
        int first = CourtClock.contact(CourtClock.RIFT, beat);
        double cycle = (t - first) / CourtClock.RIFT_INTERVAL;
        double phase = cycle - Math.floor(cycle);
        double glint = t >= first && t < CourtClock.through(CourtClock.RIFT, beat) ? sin(phase * PI) : 0;
        fissure(a, .101, split, 0x030611);
        // The dark trough and its two live lips retain the exact server width through the final pulse.
        for (int side = -1; side <= 1; side += 2) {
            double u = a.x + side * half * a.cos, v = a.z - side * half * a.sin;
            double near = smooth(Math.abs((eyeX - u) * a.cos - (eyeZ - v) * a.sin), .12, 1.3);
            double h = split * (4 + zone * 1.6 + 4.4 * pulse);
            curtain(u - x, v - z, u + x, v + z, .13, h, ICE, split * near * (.24 + .34 * pulse));
            stripe(u - x, .14, v - z, u + x, .14, v + z, .16 + .21 * pulse, WHITE, split);
            // Between pulses, two opposing highlights trace the still dangerous edges.
            if (glint > .001) {
                double p = side * (phase * 2 - 1) * .83;
                double start = p - .17, end = p + .17;
                stripe(u + x * start, .18, v + z * start, u + x * end, .18, v + z * end, .31, 0xB59AFF, glint);
            }
            for (int j = 0; j < (low ? 12 : 32); ++j) {
                double q = j * 2.4 + zone * 1.33;
                double along = r * (2 * noise(j + zone * 47) - 1);
                double height = (.36 + .64 * Math.abs(sin(q + t * .23))) * (1.2 + 4.8 * pulse) * split;
                double sx = u + along * a.sin, sz = v + along * a.cos;
                ray(sx, .14, sz, sx, height, sz, .06 + .066 * pulse, .007, WHITE, split * near, 0);
            }
        }
        // Two descending sheets meet at the centre, exactly on each damage tick.
        for (int side = -1; side <= 1; side += 2) {
            double d = side * half * (1 - pulse);
            double u = a.x + d * a.cos, v = a.z - d * a.sin;
            stripe(u - x, .17, v - z, u + x, .17, v + z, .31, BLUE, split * pulse);
        }
    }

    private void rain(double t) {
        int skill = CourtClock.RAIN;
        int first = CourtClock.contact(skill, 0), next = CourtClock.contact(skill, 1);
        double wet = hold(t, 5, 41, CourtClock.through(skill, 1), 120);
        if (wet < .001) return;
        double crest = hold(t, first - 5, first, first + 4, first + 13) + hold(t, next - 5, next, next + 4, next + 13);
        // A drop is reused on the second lift. Both pulses keep the same five lanes and four clear passages.
        int density = low ? 142 : 436, ripples = low ? 4 : 10;
        for (int j = 0; j < CourtClock.firstZone(skill, 1); j++) {
            Area a = CourtClock.area(skill, j);
            if (crest > .001) for (int side = -1; side <= 1; side += 2) {
                double x = a.x + side * a.width * .5;
                double clearance = smooth(Math.abs(x - eyeX), .12, .83);
                curtain(x, a.z - a.depth * .5, x, a.z + a.depth * .5, .1, 2.26 * crest, ICE, .46 * clearance * crest);
            }
            for (int i = 0; i < density; ++i) {
                int k = (j * 439 + i) * 7;
                double inset = i < ripples ? 1.46 : .12;
                double x = a.x + (noise(k) - .5) * (a.width - inset);
                double z = a.z + (noise(k + 1) - .5) * (a.depth - inset);
                double seed = noise(k + 2);
                if (i < ripples) {
                    double wave = (seed + t * .069) % 1;
                    ring(x, .073, z, .06 + .6 * wave, .026, ICE, wet * (1 - wave));
                }
                double lift = smooth(t, 14 + seed * 23, first - 2) * (.12 + noise(k + 4) * 1.65);
                double speed = 1.38 + 1.13 * noise(k + 5);
                double delay = -3 + seed * 11;
                boolean second = t >= next + delay;
                double age = t - (second ? next : first) - delay;
                double y = lift + speed * Math.max(0, age);
                if (y > 38) continue;
                double tail = Math.min(y, .045 + .07 * seed + speed * 2.67 * smooth(age, 0, 3));
                double amp = wet * (.45 + seed * .54) * (1 - smooth(y, 25, 38));
                double w = .024 + .046 * noise(k + 6);
                ray(x, y - tail, z, x, y, z, .004, w, second ? 0xA3BBFF : ICE, 0, amp);
                if (i % 3 == 0) ray(x, y, z, x, y + w * 2.88, z, w, .006, WHITE, amp, amp * .23);
            }
        }
    }

    private void weight(CourtScene scene, double t) {
        double alpha = hold(t, 3, 24, 43, 65);
        if (alpha <= .003) return;
        double r = Math.min(scene.geometry.radius, 36);
        double out = unit(t, 40, 61);
        double streak = .26 * arc(t, 21, 43);
        double scatter = hold(t, 30, 40, 47, 63);
        for (int i = 0; i < (low ? 120 : 410); ++i) {
            double angle = 2.4 * i, seed = noise(i), radius = r * Math.sqrt(seed);
            double start = 1.26 + noise(i + 53) * 12;
            double press = smooth(t, 12 + noise(i + 137) * 12, 40);
            double y = .16 + start * (1 - press), dx = sin(angle), dz = cos(angle);
            double drift = 1.16 * out * (1 + seed), h = t >= 40 ? .037 : .11 + start * streak;
            double x = (radius + drift) * dx, z = (radius + drift) * dz;
            ray(x, y + h, z, x + drift * dz, y, z - drift * dx, .012, .083, ICE, 0, alpha * .84);
            if (i % 4 == 0 && scatter > .001)
                ray(x, .19, z, x + 1.85 * dx, .21, z + 1.85 * dz, .21, .075, WHITE, scatter * .38, 0);
        }
        double release = smooth(t, 40, 50);
        if (t < 50) for (int i = 0; i < 4; ++i) {
            double y = (5 + 4 * i) * (1 - smooth(t, 9 + i * 3, 40));
            double radius = r * (1 - (.05 + .06 * i) * (1 - release));
            ring(0, y + .14, 0, radius, .21 + .24 * scatter, ICE, alpha * (.38 + .33 * scatter) * (1 - release));
        }
    }

    private static int landing(double t) {
        int i = 0;
        while (i + 1 < CourtClock.count(CourtClock.BOUNCE) && t > CourtClock.contact(CourtClock.BOUNCE, i)) ++i;
        return i;
    }

    static double jumpX(CourtScene c, double t) {
        int skill = CourtClock.BOUNCE, i = landing(t);
        int at = CourtClock.contact(skill, i);
        if (i == 0) return c.mouth.x * (1 - Math.pow(unit(t, 33, at), 2));
        double start = CourtClock.area(skill, i - 1).x;
        return start + (CourtClock.area(skill, i).x - start) * unit(t, CourtClock.contact(skill, i - 1), at);
    }

    static double jumpY(CourtScene c, double t) {
        int skill = CourtClock.BOUNCE, i = landing(t);
        int at = CourtClock.contact(skill, i);
        if (i == 0) return .32 + c.mouth.y * (1 - Math.pow(unit(t, 33, at), 2)) + 2.9 * arc(t, 33, at);
        double q = unit(t, CourtClock.contact(skill, i - 1), at);
        return .32 + (46.8 - 8.4 * i) * q * (1 - q);
    }

    static double jumpZ(CourtScene c, double t) {
        Area first = CourtClock.area(CourtClock.BOUNCE, 0);
        return c.mouth.z + (first.z - c.mouth.z) * Math.pow(unit(t, 33, CourtClock.contact(CourtClock.BOUNCE, 0)), 2);
    }

    /** Radial wedges leave a round tip even in the fixed-function fallback. */
    private void spark(double x, double y, double z, double radius, double alpha, int color) {
        alpha *= clearance(x, y, z, radius);
        if (alpha < .002) return;
        double dx = eyeX - x, dy = eyeY - y, dz = eyeZ - z;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double horizontal = Math.hypot(dx, dz);
        double ax = horizontal < .0001 ? 1 : dz / horizontal, az = horizontal < .0001 ? 0 : -dx / horizontal;
        double bx = az * dy / len, by = (ax * dz - az * dx) / len, bz = -ax * dy / len;
        int n = low ? 12 : 24;
        double a = x + ax * radius, b = y, c = z + az * radius;
        for (int i = 1; i <= n; i++) {
            double theta = i * 2 * PI / n, p = cos(theta) * radius, q = sin(theta) * radius;
            vertex(x, y, z, 0, 3, color, alpha);
            vertex(a, b, c, 0, 3, color, 0);
            a = x + ax * p + bx * q;
            b = y + by * q;
            c = z + az * p + bz * q;
            vertex(a, b, c, 0, 3, color, 0);
            vertex(x, y, z, 0, 3, color, alpha);
        }
    }

    private void bounce(CourtScene scene, double t) {
        int count = CourtClock.count(CourtClock.BOUNCE);
        for (int i = 0; i < count; ++i) {
            Area hit = CourtClock.area(CourtClock.BOUNCE, i);
            int at = CourtClock.contact(CourtClock.BOUNCE, i);
            shock(hit.x, hit.z, t - at, hit.radius);
            if (t >= at && t < at + 22) {
                double impact = i == count - 1 ? 1.78 : .84 + .24 * i;
                for (int j = 0; j < (low ? 24 : 69 + i * 16); j++) {
                    double angle = j * 2.399 + .42 * i, u = unit(t, at, at + 12 + 10 * noise(j));
                    double reach = hit.radius * u * (2 - u) * (.57 + .43 * noise(j + 3));
                    double h = 4 * u * (1 - u) * (.39 + 3.99 * Math.pow(noise(j + 45), 3) * impact);
                    double x = hit.x + reach * cos(angle), z = hit.z + reach * sin(angle);
                    ray(
                        x - .44 * cos(angle),
                        .22 + h * (.42 + 1.16 * u),
                        z - .44 * sin(angle),
                        x,
                        .22 + h,
                        z,
                        .022,
                        .06 + .066 * impact,
                        i == count - 1 ? 0xFFE3A8 : ICE,
                        0,
                        1 - u);
                }
            }
            if (i > 0) {
                int previous = CourtClock.contact(CourtClock.BOUNCE, i - 1);
                if (t < previous && t >= previous - 7)
                    ring(hit.x, .12, hit.z, hit.radius, .16, WHITE, .72 * unit(t, previous - 7, previous));
            }
        }
        int last = CourtClock.contact(CourtClock.BOUNCE, count - 1);
        if (t < 19 || t > last + 12) return;
        int n = low ? 24 : 59;
        double a = hold(t, 19, 28, last, last + 12);
        double x = jumpX(scene, t), y = jumpY(scene, t), z = jumpZ(scene, t);
        double finish = smooth(t, last - 12, last);
        spark(x, y, z, 1.26 + .61 * finish, .75 * a, BLUE);
        if (finish > .001) spark(x, y, z, 1.16, .74 * a * finish, 0xFFE3A8);
        spark(x, y, z, .57, a, WHITE);
        for (int i = 1; i <= n; i++) {
            double q = 1 - (double) i / n, at = t - 21.24 * (1 - q);
            if (at < 33) break;
            double u = jumpX(scene, at), v = jumpY(scene, at), w = jumpZ(scene, at);
            double taper = smooth(i, 0, low ? 2 : 3);
            double h = (.023 + .286 * q * q) * (.36 + .64 * taper);
            double tip = i == 1 ? 0 : h;
            ray(x, y, z, u, v, w, tip * 2.91, h * 2.5, BLUE, i == 1 ? 0 : a * q * .48, a * q * .41);
            ray(x, y, z, u, v, w, tip, .98 * h, WHITE, i == 1 ? 0 : a * q, a * q);
            if (!low) for (int side = -1; side <= 1; side += 2) {
                double drift = side * (1.21 - 1.1 * q), f = .36 * at;
                ray(
                    x + drift * sin(f + .13),
                    y,
                    z + drift * cos(f + .13),
                    u + drift * sin(f),
                    v,
                    w + drift * cos(f),
                    .054,
                    .13,
                    ICE,
                    a * q * .82,
                    a * q * .82);
            }
            x = u;
            y = v;
            z = w;
        }
    }
}
