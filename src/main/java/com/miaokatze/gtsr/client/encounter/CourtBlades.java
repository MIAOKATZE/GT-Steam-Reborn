// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderManager;

import org.lwjgl.opengl.GL11;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.CourtSignal.Subject;

/** The 18 trajectories and the blade's cross-sections are shared with the C11 reference plate. */
final class CourtBlades {

    private static final int RIM = 0xD8FFFB, JADE = 0x165663, ICE = 0x82E5EC, GOLD = 0xD1A55E, DARK = 0x0A1E31;
    // Yaw, elevation, held distance, target height, scale, launch radius, launch tick, roll.
    private static final double[][] BANK = { { 11, 39, 1.15, 1.29, 1.18, 24, 64, -.24 },
        { -28, 21, 1.09, 1.38, 1.05, 18, 61, .78 }, { 24, 25, 1.31, 1.2, 1.08, 21, 62, -.74 },
        { -51, 8, 1.35, 1.31, .9, 22, 58, -.51 }, { 53, 10, 1.34, 1.16, .92, 19, 59, .36 },
        { -19, 6, 1.42, 1.03, 1.12, 16, 60, .02 }, { 18, 12, 1.48, .86, 1, 21, 61, .71 },
        { -74, 34, 1.43, 1.15, .95, 14, 62, -.94 }, { 75, 39, 1.22, 1.36, 1.05, 19, 61, .96 },
        { -104, 13, 1.23, .99, .93, 17, 59, -.24 }, { 104, 8, 1.45, 1.02, .87, 16, 61, .09 },
        { -123, 45, 1.41, .96, .94, 20, 64, .28 }, { 128, 56, 1.61, 1.22, .79, 24, 63, -.24 },
        { -24, 48, 1.49, 1.1, .94, 26, 66, -.94 }, { 45, 67, 1.26, 1.41, .95, 28, 66, .84 },
        { -149, 18, 1.19, 1.22, .85, 15, 62, -.31 }, { 52, 49, 1.39, 1.13, .91, 19, 63, .04 },
        { -5.2, 37, .854, 1.31, 1.07, 26, 66, -.29 } };

    @Desugar
    private record Vertex(double x, double y, double z, int color) {}

    private static final Vertex[] MESH = mesh(false), DISTANT = mesh(true);

    private CourtBlades() {}

    private static Vertex[] mesh(boolean distant) {
        List<Vertex> v = new ArrayList<>();
        double[][] width = { { 0, 0, 0 }, { .57, .161, .055 }, { 1.62, .207, .086 }, { 2.46, .219, .075 },
            { 2.96, .319, .09 }, { 3.1, .122, .085 } };
        double[][] bands = distant ? new double[][] { { 0, 1 }, { .74, .6 }, { 1, 0 } }
            : new double[][] { { 0, 1 }, { .1, .96 }, { .23, .67 }, { .63, .61 }, { .71, .56 }, { .87, .29 },
                { 1, 0 } };
        int[] colors = distant ? new int[] { JADE, ICE } : new int[] { RIM, JADE, DARK, ICE, JADE, RIM };
        for (int x = -1; x <= 1; x += 2) for (int y = -1; y <= 1; y += 2) {
            for (int i = 1; i < bands.length; i++) {
                for (int j = 1; j < width.length; j++) {
                    for (int k : new int[] { 0, 1, 3, 0, 3, 2 }) {
                        double[] w = width[j - 1 + (k & 1)], b = bands[i - 1 + (k >> 1)];
                        v.add(new Vertex(x * w[1] * b[0], y * w[2] * b[1], w[0], colors[i - 1]));
                    }
                }
            }
            v.add(new Vertex(x * .253, 0, 1.57, ICE));
            v.add(new Vertex(x * .433, 0, 2.98, ICE));
            v.add(new Vertex(x * .333, y * .044, 2.76, GOLD));
            v.add(new Vertex(x * .433, 0, 2.98, GOLD));
            v.add(new Vertex(x * .241, 0, 3.14, JADE));
            v.add(new Vertex(x * .333, y * .044, 2.76, GOLD));
            v.add(new Vertex(0, y * .143, 3.08, RIM));
            v.add(new Vertex(x * .13, y * .115, 3.31, GOLD));
            v.add(new Vertex(0, y * .132, 3.57, RIM));
        }
        cylinder(v, 2.91, 3.71, .077, .055, DARK);
        cylinder(v, 3.61, 4.49, .07, .032, JADE);
        cylinder(v, 4.37, 4.99, .12, 0, ICE);
        if (!distant) {
            for (int i = 0; i < 5; i++) cylinder(v, 3.64 + .086 * i, 3.67 + .086 * i, .081, .081, GOLD);
            for (int j = 0; j < 3; j++) for (int i = 0; i < 9; i++) {
                double a = j * Math.PI * 2 / 3 + i * .194 - .88;
                for (int k : new int[] { 0, 1, 3, 0, 3, 2 }) {
                    double q = a + .197 * (k & 1), r = (k & 2) == 0 ? .306 : i == 4 ? .52 : .406;
                    v.add(
                        new Vertex(
                            Math.sin(q) * r,
                            .049 * Math.cos(q),
                            3.32 + Math.cos(q) * r,
                            i % 3 == 0 ? GOLD : ICE));
                }
            }
        }
        return v.toArray(new Vertex[0]);
    }

    private static void cylinder(List<Vertex> v, double start, double end, double r1, double r2, int color) {
        for (int i = 0; i < 6; i++) for (int k : new int[] { 0, 1, 3, 0, 3, 2 }) {
            double a = (i + (k & 1)) * Math.PI / 3;
            double r = (k & 2) == 0 ? r1 : r2;
            v.add(new Vertex(Math.cos(a) * r, Math.sin(a) * r, (k & 2) == 0 ? start : end, color));
        }
    }

    private static double unit(double t) {
        return Math.max(0, Math.min(1, t));
    }

    private static double ease(double t) {
        t = unit(t);
        return t * t * (3 - 2 * t);
    }

    static double distance(int index, double tick) {
        double[] key = BANK[index];
        if (tick >= CourtClock.RESUME) return -.17 - 1.17 * (tick - CourtClock.RESUME);
        return key[5] + (key[2] - key[5]) * Math.pow(unit((tick - key[6]) / 8), 1.48);
    }

    static void draw(Subject actor, double tick, boolean firstPerson, double distanceSquared) {
        if (tick < CourtClock.STOP || tick >= 122) return;
        try (GlScope ignored = new GlScope()) {
            GL11.glPushMatrix();
            try {
                boolean distant = !firstPerson && distanceSquared > 22 * 22;
                GL11.glDisable(GL11.GL_FOG);
                GL11.glDisable(GL11.GL_CULL_FACE);
                GL11.glDisable(GL11.GL_ALPHA_TEST);
                GL11.glDisable(GL11.GL_LIGHTING);
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                if (firstPerson) CourtFront.horizon(tick);
                GL11.glTranslated(
                    actor.x() - RenderManager.renderPosX,
                    actor.feet() - RenderManager.renderPosY,
                    actor.z() - RenderManager.renderPosZ);
                GL11.glRotatef(-actor.yaw(), 0, 1, 0);
                if (distanceSquared < 48 * 48) CourtFront.ground(tick, distant);
                if (tick <= 49) return;
                GL11.glTranslated(0, actor.eye(), 0);
                GL11.glRotatef(actor.pitch(), 1, 0, 0);
                GL11.glEnable(GL11.GL_DEPTH_TEST);
                GL11.glDepthMask(true);
                GL11.glDisable(GL11.GL_BLEND);
                Tessellator t = Tessellator.instance;
                t.startDrawing(GL11.GL_TRIANGLES);
                t.setBrightness(0xF000F0);
                for (int i = 0; i < BANK.length; i++) {
                    if (distant && (i & 1) != 0) continue;
                    blade(t, i, tick, firstPerson, distant);
                }
                boolean bound = !distant && TechniqueMaterial.STEEL.bind(tick, ease(1 - Math.abs(tick - 108.5) / 3.5));
                try {
                    t.draw();
                } finally {
                    if (bound) ShaderProgram.unbind();
                }
                if (!distant) trails(t, tick);
            } finally {
                GL11.glPopMatrix();
            }
        }
    }

    /** One transparent batch for the distant sockets and the burst as the suspended blades resume. */
    private static void trails(Tessellator b, double tick) {
        if (tick > 70 && tick < 103 || tick >= 117) return;
        GL11.glDepthMask(false);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        b.startDrawingQuads();
        b.setBrightness(0xF000F0);
        double burst = ease((tick - 103) / 5) * (1 - ease((tick - 108) / 9));
        for (int i = 0; i < BANK.length; i++) {
            double[] key = BANK[i];
            double a = Math.toRadians(key[0]), e = Math.toRadians(key[1]);
            double sa = Math.sin(a), ca = Math.cos(a), sb = Math.sin(e), cb = Math.cos(e);
            double y = key[3] - 1.62;
            if (burst > 0) {
                double head = Math.max(.72, distance(i, tick) + .34);
                double tail = head + (1.4 + 7 * burst) * (1 + .12 * (i % 3));
                double width = .014 + .071 * burst;
                double x = -sa * cb, z = ca * cb;
                b.setColorRGBA_I(0xD6FAFF, (int) (195 * burst));
                b.addVertex(x * head - ca * width, y + sb * head, z * head - sa * width);
                b.addVertex(x * head + ca * width, y + sb * head, z * head + sa * width);
                b.setColorRGBA_I(0x61CBDC, 0);
                b.addVertex(x * tail + ca * width, y + sb * tail, z * tail + sa * width);
                b.addVertex(x * tail - ca * width, y + sb * tail, z * tail - sa * width);
                continue;
            }
            double strength = ease((tick - 49 - i % 4) / 6) * ease((key[6] + 4 - tick) / 4);
            if (strength < .005) continue;
            double radius = 1.31 * strength;
            double x = -sa * cb * key[5], z = ca * cb * key[5];
            for (int j = 0; j < 24; j++) {
                if (j % 8 == 7) continue;
                double left = j * Math.PI / 12 + key[7], right = left + Math.PI / 12;
                double u = Math.cos(left), v = Math.sin(left), m = Math.cos(right), n = Math.sin(right);
                for (int k = 0; k < 4; k++) {
                    double width = k < 2 ? radius : radius * .87;
                    double sx = k == 1 || k == 2 ? m : u;
                    double sy = k == 1 || k == 2 ? n : v;
                    b.setColorRGBA_I(k < 2 ? RIM : JADE, (int) (strength * (k < 2 ? 222 : 24)));
                    b.addVertex(
                        x + width * (ca * sx + sa * sb * sy),
                        y + key[5] * sb + width * cb * sy,
                        z + width * (sa * sx - ca * sb * sy));
                }
            }
        }
        b.draw();
    }

    private static void blade(Tessellator t, int index, double tick, boolean eyes, boolean distant) {
        double[] key = BANK[index];
        double start = 49 + index % 4;
        double age = tick - CourtClock.RESUME;
        double u = unit((tick - key[6]) / 8);
        double gain = ease((tick - start) / (key[6] - 1 - start)) * (1 - ease((age - 3) / (5 + index % 5)));
        if (gain < .001) return;
        double scale = gain * key[4] * (1 + .33 * (1 - ease(u)));
        double width = scale * (index == 17 ? .41 : 1) * (eyes && age >= 0 ? .58 : 1);
        double roll = key[7] + (1 - ease(u)) * (1.38 + index * .12);
        double a = Math.toRadians(key[0]), b = Math.toRadians(key[1]);
        double sa = Math.sin(a), ca = Math.cos(a), sb = Math.sin(b), cb = Math.cos(b);
        double sr = Math.sin(roll), cr = Math.cos(roll);
        double distance = distance(index, tick);
        double near = eyes && age >= 0 ? .91 + .36 * age : 0;
        if (near > 0 && distance + 4.99 * scale < near) return;
        for (Vertex v : distant ? DISTANT : MESH) {
            double along = distance + scale * v.z;
            double aperture = near > 0 ? ease((along - near) / near) : 1;
            double right = (cr * v.x - sr * v.y) * width * aperture;
            double up = (sr * v.x + cr * v.y) * width * aperture;
            if (near > 0) along = Math.max(near, along);
            double forward = cb * along - sb * up;
            int color = age >= 0 && age < 1 && v.color == JADE ? ICE : v.color;
            t.setColorOpaque_I(color);
            t.addVertex(ca * right - sa * forward, key[3] - 1.62 + cb * up + sb * along, sa * right + ca * forward);
        }
        if (u <= 0 || u >= 1) return;
        // The wake ends exactly on the first stationary sample.
        double head = distance + scale * 4.78;
        double tail = head + 8.74 * u;
        t.setColorOpaque_I(ICE);
        t.addVertex(-sa * cb * head - ca * .04, key[3] - 1.62 + sb * head, ca * cb * head - sa * .04);
        t.addVertex(-sa * cb * head + ca * .04, key[3] - 1.62 + sb * head, ca * cb * head + sa * .04);
        t.setColorOpaque_I(JADE);
        t.addVertex(-sa * cb * tail, key[3] - 1.62 + sb * tail, ca * cb * tail);
    }
}
