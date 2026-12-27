// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
    private TechniqueLight edges;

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
        if (s != CourtClock.WEIGHT && s != CourtClock.BOIL) {
            double progress = CourtClock.progress(s, beat, t);
            int from = CourtClock.firstZone(s, beat), to = CourtClock.firstZone(s, beat + 1);
            int start = beat == 0 ? 0 : CourtClock.through(s, beat - 1) + 1;
            int hit = CourtClock.contact(s, beat);
            double charge = smooth(t, start, hit);
            double alpha = smooth(t, start, start + 4)
                * (1 - smooth(t, CourtClock.through(s, beat), CourtClock.through(s, beat) + 5));
            if (alpha > .002) for (int i = from; i < to; i++) {
                Area area = CourtClock.area(s, i);
                double slope = s == CourtClock.RIFT && beat == 1 ? Math.tan(CourtScene.spineTilt(t)) : 0;
                mark(area, progress, charge, alpha, scene.geometry.radius, slope);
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
            case CourtClock.CROSS -> crossing(t);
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
        if (edges != null) {
            edges.vertex(TechniqueLight.EDGE, rgb, alpha, x, y, z, v - 4, u);
            return;
        }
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
        double gap = 3 - 2.96 * smooth(t, 46, 64), flash = hold(t, 56, 64, 65, 80);
        for (int side = -1; side <= 1; side += 2) {
            double z = 14 + side * gap;
            double scope = smooth(Math.abs(eyeZ - z), .25, 1.28);
            curtain(-16, z, 16, z, .08, 1 + 8 * flash, ICE, .78 * alpha * scope);
            stripe(-16, .105, z, 16, .105, z, .175, WHITE, alpha);
            for (int i = -15; i <= 15; ++i) {
                double h = .14 + .72 * noise(i) + flash * 4.8 * noise(-i);
                double visibility = smooth(Math.hypot(i - eyeX, z - eyeZ), .32, 1.1);
                ray(i, .09, z, i, h, z, .044, .013, WHITE, alpha * visibility, 0);
            }
        }
        for (int k = -10; k <= 10; k++) {
            double z = 14 + gap * k / 10.;
            stripe(-16, .09, z, 16, .09, z, .014, WHITE, alpha * .46);
        }
    }

    private void spikes(double t) {
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
            if (x * x + z * z > 25) continue;
            double h = CourtScene.spike(x, z, t);
            if (h <= .04) continue;
            double alpha = hold(t, 50, 61, 65, 83);
            double u = x * 1.04, w = 14 + z * 1.04;
            ray(x - .28, h * .31, 14 + z, u, h + .08, w, .025, .085, ICE, 0, alpha);
            ray(u, h, w, u, h + 1.3, w, .09, 0, WHITE, alpha, 0);
        }
        shock(0, 14, t - 62, 5.2);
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
        double core = hold(t, 51, 60, 62, 72), burst = hold(t, 87, 96, 99, 116);
        double f = smooth(t, 51, 60);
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
                .29,
                32);
            for (int i = 0; i < (low ? 4 : 8); ++i) {
                double a = i * 2.4, r = 2 + 2.6 * noise(i);
                lightning(t, r * cos(a), .1, 14 + r * sin(a), 0, 9 * core, 14, 14 * i, core, .102, 11);
            }
        }
        if (burst > .002) {
            int n = low ? 10 : 22;
            for (int i = 0; i < n; i++) {
                double a = i * 2 * PI / n, r = 6.6 + noise(i) * 4;
                double x = r * sin(a), z = 14 + r * cos(a);
                double h = (5.5 + noise(i + 13) * 9.5) * smooth(t, 86, 96);
                lightning(t, x, .05, z, x * 1.16, h, 14 + (z - 14) * 1.16, i * 28, burst, .12, 12);
                lightning(
                    t,
                    x,
                    .2,
                    z,
                    sin(a + 2 * PI / n) * 8,
                    .3,
                    14 + cos(a + 2 * PI / n) * 8,
                    i * 38,
                    burst,
                    .074,
                    5);
            }
        }
        shock(0, 14, t - 60, 5);
        if (t >= 96 && t < 118) ring(0, .23, 14, 5 + 7 * smooth(t, 96, 118), .22, ICE, burst);
    }

    private void fever(CourtScene scene, double t) {
        // Heat rises around the actual participants. The floor remains deliberately unmarked.
        double g = hold(t, 12, 44, 49, 66);
        if (g < .003) return;
        for (int i = 0; i < (low ? 60 : 156); ++i) {
            double a = i * 2.4, r = 11 + noise(i) * 9;
            double k = unit(t - 18 * noise(i + 23), 6, 48);
            double x = scene.mouth.x + r * cos(a) * (1 - k), z = scene.mouth.z + r * sin(a) * (1 - k);
            double y = scene.mouth.y - (1 - k) * (13 + 6 * noise(i + 37));
            ray(x, y, z, x - 1.45 * cos(a), y + 2.3, z - 1.45 * sin(a), .15, .035, 0xFF746C, 0, g);
        }
    }

    private void volume(double t) {
        double g = hold(t, 3, 20, 112, 154);
        for (int sign = -1; sign <= 1; sign += 2) {
            double x = sign * 4;
            stripe(x, .096, -20, x, .096, 20, .22, WHITE, g);
            for (int k = -19; k < 20; k += 2) {
                stripe(x + sign * .09, .09, k, x + sign * .82, .09, k, .053, ICE, g);
            }
            double k = hold(t, 74, 90, 91, 105);
            curtain(x, -20, x, 20, .07, k * 4, ICE, k * .56);
        }
    }

    private void fall(double t) {
        double g = hold(t, 5, 36, 81, 100), a = g * (.46 + .47 * smooth(t, 37, 79));
        vertex(-7, .032, 7, 0, 3, 0x08131C, a);
        vertex(7, .032, 7, 1, 3, 0x08131C, a);
        vertex(7, .032, 21, 1, 3, 0x08131C, a);
        vertex(-7, .032, 21, 0, 3, 0x08131C, a);
        if (t > 80) {
            shock(0, 14, t - 80, 9.9);
            return;
        }
        double h = CourtScene.ceiling(t);
        for (int i = -7; i <= 7; i += 14)
            for (int j = -7; j <= 7; j += 14) ray(i, .1, 14 + j, i, h, 14 + j, .022, .109, ICE, .48 * g, .95 * g);
    }

    private void crossing(double t) {
        for (int beat = 0; beat < 3; beat++) {
            double age = t - CourtClock.contact(CourtClock.CROSS, beat);
            double power = hold(age, -11, -4, 1, 11);
            if (power < .002) continue;
            double tip = unit(-age, 0, 11), top = 1 - .93 * smooth(age, 1, 11);
            double contact = hold(age, -2, 0, 1, 8), glow = hold(age, -4.7, 0, .6, 6);
            int color = beat == 1 ? 0xFFDB98 : 0x8DDBFF;
            if (contact > .001) for (int k = 0; k < 2; k++) {
                Area cut = CourtClock.area(CourtClock.CROSS, beat * 2 + k);
                double x = cut.sin * cut.depth * .5, z = cut.cos * cut.depth * .5;
                stripe(cut.x - x, .23, cut.z - z, cut.x + x, .23, cut.z + z, .32, color, contact);
            }

            // The floor owns the first batch. Query the resolved world target only after releasing its shader.
            if (drawing) {
                finishBatch();
                edges = TechniqueLight.begin(t);
            }
            try (TechniqueLight light = edges) {
                boolean volume = light != null && TechniqueLight.volumeReady();
                for (int k = 0; k < 2; k++) {
                    Area cut = CourtClock.area(CourtClock.CROSS, beat * 2 + k);
                    for (int sign = -1; sign <= 1; sign += 2) {
                        double dx = sign * cut.sin, dz = sign * cut.cos;
                        double r = reach(cut, tip), y = height(tip), x = cut.x + dx * r, z = cut.z + dz * r;
                        if (volume) {
                            // Quadratic in q. The half-time sample is on the blade, not halfway along the chord.
                            double mid = (tip + top) * .5, rm = reach(cut, mid), rb = reach(cut, top);
                            light.curve(
                                beat == 1 ? TechniqueLight.ARC : TechniqueLight.PRISM,
                                color,
                                power * .97,
                                x,
                                y,
                                z,
                                cut.x + dx * rm,
                                height(mid),
                                cut.z + dz * rm,
                                cut.x + dx * rb,
                                height(top),
                                cut.z + dz * rb,
                                .81 + .075 * beat,
                                2.05);
                            if (contact > .002) seam(light, cut, age, contact, color, dx, dz);
                        } else {
                            atlasBlade(cut, dx, dz, tip, top, color, power, beat);
                        }
                        if (light != null && glow > .002) light
                            .pulse(beat == 1 ? color : ICE, .87 * glow * clearance(x, y, z, .83), x, y, z, .83, 2.7);
                    }
                }
            } finally {
                edges = null;
            }
            return; // A contact and its afterglow expire before the next pair starts.
        }
    }

    // The long edge touches down at its far end. The victim is near the intersection instead.
    // Let the lift of the paving stones catch a moving light along each half of the fracture.
    private static void seam(TechniqueLight light, Area cut, double age, double gain, int tint, double dx, double dz) {
        double half = cut.depth * .5;
        double lift = MiaoBlockMotion.pulse(unit(age, -1, 20));
        double height = .43 + .86 * lift;
        double inner = 1.15;
        double front = inner + (half - inner) * unit(age, -.6, 7.5);
        light.tube(
            TechniqueLight.RAY,
            tint,
            gain * .50,
            cut.x + dx * inner,
            height,
            cut.z + dz * inner,
            cut.x + dx * half,
            height,
            cut.z + dz * half,
            .39,
            2.55);
        light.pulse(tint, gain * .81, cut.x + dx * front, height + .38, cut.z + dz * front, .83, 3.16);
    }

    private static double reach(Area cut, double q) {
        return cut.depth * .5 * (1 - q) * (1 - q);
    }

    private static double height(double q) {
        return .19 + 32.81 * q * q;
    }

    /** The atlas follows the same parabola in two perpendicular sections for views along the cut. */
    private void atlasBlade(Area cut, double dx, double dz, double tip, double top, int color, double gain, int beat) {
        double plane = Math.abs((eyeX - cut.x) * dz - (eyeZ - cut.z) * dx);
        double power = gain * (.2 + .78 * smooth(plane, .1, 1.65)), span = cut.depth * .5;
        int n = low ? 12 : 24;
        double x0 = 0, z0 = 0, y0 = 0, r0 = 0, h0 = 0, q0 = 0, alpha0 = 0, w0 = 0;
        for (int i = 0; i <= n; ++i) {
            double f = (double) i / n, q = tip + (top - tip) * f, p = 1 - q;
            double r = reach(cut, q), x = cut.x + dx * r, y = height(q), z = cut.z + dz * r;
            double width = (.84 + .075 * beat) * (1 - .62 * f);
            double length = width / Math.sqrt(32.81 * 32.81 * q * q + span * span * p * p);
            double dr = length * 32.81 * q, dh = length * span * p;
            double alpha = 1 - smooth(f, .15, 1);
            if (i > 0) {
                ribbon(
                    x0,
                    y0,
                    z0,
                    dx * r0,
                    h0,
                    dz * r0,
                    x,
                    y,
                    z,
                    dx * dr,
                    dh,
                    dz * dr,
                    4 + q0,
                    4 + q,
                    color,
                    alpha0 * power,
                    alpha * power);
                double side = .68 * power;
                ribbon(
                    x0,
                    y0,
                    z0,
                    dz * w0,
                    0,
                    -dx * w0,
                    x,
                    y,
                    z,
                    dz * width,
                    0,
                    -dx * width,
                    4 + q0,
                    4 + q,
                    color,
                    alpha0 * side,
                    alpha * side);
            }
            x0 = x;
            y0 = y;
            z0 = z;
            r0 = dr;
            h0 = dh;
            q0 = q;
            w0 = width;
            alpha0 = alpha;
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
            double q = unit(age, -1, 26), r = outer ? Math.min(field, 16 + 20 * q) : 16 * (1 - q);
            double alpha = hold(age, -2, 0, 10, 26), rise = sin(PI * q);
            ring(0, .44 + 1.64 * rise * force, 0, r, .34 * force, WHITE, alpha);
            ring(0, .29 + 1.22 * rise, 0, outer ? Math.max(16, r - 1.34) : Math.min(16, r + 1.34), .15, ICE, alpha);
        }
    }

    private void rift(CourtScene scene, double t) {
        // Three independent rigid displacements unwind in reverse. Never obscure the next live cut.
        double rim = hold(t, 79, 92, 260, 299), axis = hold(t, 143, 153, 244, 278);
        double split = hold(t, 192, 200, 226, 263);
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
        if (axis > .001) fissure(CourtClock.area(CourtClock.RIFT, 1), .031, axis, 0x010515);
        if (split < .001) return;
        for (int i = 2; i < 5; i++) {
            Area a = CourtClock.area(CourtClock.RIFT, i);
            double r = .5 * a.depth, x = r * a.sin, z = r * a.cos;
            double h = split * (i - 1) * 1.72;
            fissure(a, .101, split, 0x030611);
            for (int side = -1; side <= 1; side += 2) {
                double u = a.x + side * split * a.cos * a.width * .5;
                double v = a.z - side * split * a.sin * a.width * .5;
                curtain(u - x, v - z, u + x, v + z, .06, 2.8 * h, BLUE, .39 * split);
                stripe(u - x, .12, v - z, u + x, .12, v + z, .16, WHITE, split);
            }
        }
    }

    private void rain(double t) {
        double wet = hold(t, 5, 41, 91, 120);
        if (wet < .001) return;
        for (int j = 0; j < 3; j++) {
            Area a = CourtClock.area(CourtClock.RAIN, j);
            int density = low ? 83 : 268;
            for (int i = 0; i < density; ++i) {
                int k = (j * 277 + i) * 7;
                double x = a.x + (noise(k) - .5) * 3.88, z = a.z + (noise(k + 1) - .5) * 21.88;
                double seed = noise(k + 2);
                if (i < (low ? 3 : 8)) {
                    double wave = (seed + t * .069) % 1;
                    ring(x, .073, z, .06 + .6 * wave, .026, ICE, wet * (1 - wave));
                }
                double lift = smooth(t, 14 + seed * 23, 56) * (.12 + noise(k + 4) * 1.65);
                double speed = 1.06 + 1.33 * noise(k + 5);
                double base = 49 + seed * 23, age = t - base, period = 36 / speed;
                if (age > period && base + period < 88) age -= period;
                double y = lift + speed * Math.max(0, age);
                if (y > 38) continue;
                double tail = Math.min(y, .045 + .07 * seed + speed * 2.67 * smooth(age, 0, 3));
                double amp = wet * (.45 + seed * .54) * (1 - smooth(y, 25, 38));
                double w = .024 + .046 * noise(k + 6);
                ray(x, y - tail, z, x, y, z, .004, w, ICE, 0, amp);
                ray(x, y, z, x, y + w * 2.88, z, w, .006, WHITE, amp, amp * .23);
            }
        }
    }

    private void weight(CourtScene scene, double t) {
        double alpha = hold(t, 3, 24, 43, 65);
        if (alpha <= .003) return;
        double r = Math.min(scene.geometry.radius, 36);
        for (int i = 0; i < (low ? 120 : 410); ++i) {
            double angle = 2.4 * i, seed = noise(i), radius = r * Math.sqrt(seed);
            double start = 1.26 + noise(i + 53) * 12;
            double press = smooth(t, 12 + noise(i + 137) * 12, 40);
            double y = .16 + start * (1 - press), out = unit(t, 40, 61);
            double x = radius * sin(angle), z = radius * cos(angle);
            double drift = .52 * out * (1 + seed), h = t >= 40 ? .037 : .11 + start * .26 * arc(t, 21, 43);
            ray(x, y + h, z, x + drift * cos(angle), y, z - drift * sin(angle), .012, .083, ICE, 0, alpha * .84);
        }
        if (t < 41) for (int i = 0; i < 4; ++i) {
            double y = (5 + 4 * i) * (1 - smooth(t, 9 + i * 3, 40));
            ring(0, y + .14, 0, r * (.95 - .06 * i), .21, ICE, alpha * .38);
        }
    }

    private static double jumpX(CourtScene c, double t) {
        if (t < 60) return c.mouth.x * (1 - unit(t, 28, 60));
        if (t < 92) return -6 * unit(t, 60, 92);
        return -6 + 11 * unit(t, 92, 124);
    }

    private static double jumpY(CourtScene c, double t) {
        if (t < 60) return c.mouth.y * (1 - Math.pow(unit(t, 28, 60), 2)) + .32;
        double q = t < 92 ? unit(t, 60, 92) : unit(t, 92, 124);
        return .32 + (t < 92 ? 51 : 70) * q * (1 - q);
    }

    private static double jumpZ(CourtScene c, double t) {
        return c.mouth.z + (14 - c.mouth.z) * unit(t, 28, 60);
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
        for (int i = 0; i < 3; ++i) {
            Area hit = CourtClock.area(CourtClock.BOUNCE, i);
            int at = CourtClock.contact(CourtClock.BOUNCE, i);
            shock(hit.x, hit.z, t - at, hit.radius);
            if (i > 0 && t < at - 32 && t >= at - 39)
                ring(hit.x, .12, hit.z, hit.radius, .16, WHITE, .72 * unit(t, at - 39, at - 32));
        }
        if (t < 19 || t > 136) return;
        int n = low ? 20 : 36;
        double a = hold(t, 19, 28, 124, 136);
        double x = jumpX(scene, t), y = jumpY(scene, t), z = jumpZ(scene, t);
        spark(x, y, z, 1.26, .75 * a, BLUE);
        spark(x, y, z, .57, a, WHITE);
        for (int i = 1; i <= n; i++) {
            double q = 1 - (double) i / n, at = t - 11 * (1 - q);
            if (at < 28) break;
            double u = jumpX(scene, at), v = jumpY(scene, at), w = jumpZ(scene, at);
            double taper = smooth(i, 0, low ? 2 : 3);
            double h = (.023 + .286 * q * q) * (.36 + .64 * taper);
            double tip = i == 1 ? 0 : h;
            ray(x, y, z, u, v, w, tip * 2.91, h * 2.5, BLUE, i == 1 ? 0 : a * q * .48, a * q * .41);
            ray(x, y, z, u, v, w, tip, .98 * h, WHITE, i == 1 ? 0 : a * q, a * q);
            x = u;
            y = v;
            z = w;
        }
    }
}
