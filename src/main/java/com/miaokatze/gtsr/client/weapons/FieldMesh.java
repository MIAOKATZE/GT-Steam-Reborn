// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.encounter.FineRuneRenderer;

/** Camera-relative strips. One vanilla quad batch per blend pass, including the translucent feather edges. */
final class FieldMesh {

    static final double TAU = 2 * Math.PI;
    private final Tessellator tess = Tessellator.instance;
    private final double cameraX, cameraY, cameraZ;
    private double ax, ay, az, bx, by, bz, a, b;
    private int rgb;

    FieldMesh(double x, double y, double z) {
        cameraX = ActiveRenderInfo.objectX - x;
        cameraY = ActiveRenderInfo.objectY - y;
        cameraZ = ActiveRenderInfo.objectZ - z;
        GL11.glTranslated(x, y, z);
        FineRuneRenderer.unlit();
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glShadeModel(GL11.GL_SMOOTH);
    }

    static double eyeDistanceSquared(double x, double y, double z) {
        x -= ActiveRenderInfo.objectX;
        y -= ActiveRenderInfo.objectY;
        z -= ActiveRenderInfo.objectZ;
        return x * x + y * y + z * z;
    }

    static boolean low() {
        return Minecraft.getMinecraft().gameSettings.particleSetting > 0;
    }

    double distance() {
        return Math.sqrt(cameraX * cameraX + cameraY * cameraY + cameraZ * cameraZ);
    }

    void begin(boolean additive) {
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, additive ? GL11.GL_ONE : GL11.GL_ONE_MINUS_SRC_ALPHA);
        tess.startDrawingQuads();
    }

    void draw() {
        tess.draw();
    }

    static double clamp(double value) {
        return Math.max(0, Math.min(1, value));
    }

    /** A spectator may stand near the impact even when the weapon is outside tracking range. */
    static double attenuation(double distance, double range) {
        double t = clamp((range - distance) * 2 / range);
        return t * t * (3 - 2 * t);
    }

    double segmentDistance(double dx, double dy, double dz) {
        double length2 = dx * dx + dy * dy + dz * dz;
        double t = length2 == 0 ? 0 : clamp((cameraX * dx + cameraY * dy + cameraZ * dz) / length2);
        double x = cameraX - t * dx, y = cameraY - t * dy, z = cameraZ - t * dz;
        return Math.sqrt(x * x + y * y + z * z);
    }

    private void vertex(double x, double y, double z, int color, double alpha) {
        tess.setColorRGBA_I(color, (int) (255 * clamp(alpha)));
        tess.addVertex(x, y, z);
    }

    /** The first pair starts a new strip. Copy only its trailing edge to form the next quad. */
    void edge(int i, double x, double y, double z, double u, double v, double w, int color, double inner,
        double outer) {
        if (i != 0) {
            vertex(ax, ay, az, rgb, a);
            vertex(bx, by, bz, rgb, b);
            vertex(u, v, w, color, outer);
            vertex(x, y, z, color, inner);
        }
        ax = x;
        ay = y;
        az = z;
        bx = u;
        by = v;
        bz = w;
        rgb = color;
        a = inner;
        b = outer;
    }

    /** Vanilla particle basis also follows the reversed third-person camera. */
    void halo(double x, double y, double z, double inner, double outer, int color, double alpha, double fade,
        int segments) {
        double dxEye = x - cameraX, dyEye = y - cameraY, dzEye = z - cameraZ;
        double distance = dxEye * dxEye + dyEye * dyEye + dzEye * dzEye;
        // Passing through an emitter must not turn its camera-facing glow into a full-screen flash.
        double visibility = clamp(distance / Math.max(.04, outer * outer) - .18);
        if (visibility <= 0 || outer <= 0 || alpha <= 0 && fade <= 0) return;
        for (int i = 0; i <= segments; i++) {
            double angle = TAU * i / segments, c = Math.cos(angle), s = Math.sin(angle);
            double dx = c * ActiveRenderInfo.rotationX + s * ActiveRenderInfo.rotationYZ;
            double dy = s * ActiveRenderInfo.rotationXZ;
            double dz = c * ActiveRenderInfo.rotationZ + s * ActiveRenderInfo.rotationXY;
            edge(
                i,
                x + dx * inner,
                y + dy * inner,
                z + dz * inner,
                x + dx * outer,
                y + dy * outer,
                z + dz * outer,
                color,
                alpha * visibility,
                fade * visibility);
        }
    }

    /** Short, offset caustics in the same optical plane as the dark core. */
    void lens(double radius, double start, double length, double width, int color, double gain, int steps) {
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps, a = start + length * t;
            double c = Math.cos(a), s = Math.sin(a), shape = Math.sin(Math.PI * t);
            double dx = c * ActiveRenderInfo.rotationX + s * ActiveRenderInfo.rotationYZ;
            double dy = s * ActiveRenderInfo.rotationXZ;
            double dz = c * ActiveRenderInfo.rotationZ + s * ActiveRenderInfo.rotationXY;
            double r = radius * (1 + .26 * shape * shape), tip = r + width * shape;
            edge(i, dx * r, dy * r, dz * r, dx * tip, dy * tip, dz * tip, color, gain * shape, 0);
        }
    }

    void flare(double x, double y, double z, double size, int color, double brightness) {
        halo(x, y, z, 0, size, color, brightness, 0, 12);
        halo(x, y, z, 0, size * .32, 0xEAFFFB, brightness * 1.5, 0, 8);
    }
}
