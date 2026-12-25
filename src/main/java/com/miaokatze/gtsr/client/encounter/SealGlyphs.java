// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

/** One depth-tested, unlit batch per seal. Call within the tile's GlScope, centered on its base. */
public final class SealGlyphs {

    private static final ResourceLocation ATLAS = new ResourceLocation("gtsr", "textures/fx/seal_works.png");
    public static final int CLOSED = 6, OPEN = 7, DIAL = 8, CLAMPS = 9, BAND = 10, SPARK = 11, HALO = 15;

    private SealGlyphs() {}

    public static void begin() {
        FineRuneRenderer.unlit();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(ATLAS);
        Tessellator.instance.startDrawingQuads();
    }

    public static void tint(int rgb, double alpha) {
        Tessellator.instance.setColorRGBA_I(rgb, (int) (255 * clamp(alpha)));
    }

    public static double clamp(double f) {
        return Math.max(0, Math.min(1, f));
    }

    public static double fade(double distanceSq) {
        return clamp((32 * 32 - distanceSq) / (32 * 32 - 20 * 20));
    }

    public static void upright(int tile, double yaw, double radius, double y, double size) {
        double s = Math.sin(yaw), c = Math.cos(yaw);
        quad(tile, s * radius, y, -c * radius, c * size, s * size, 0, size, 0);
    }

    public static void flat(int tile, double yaw, double y, double size) {
        double x = Math.cos(yaw) * size, z = Math.sin(yaw) * size;
        quad(tile, 0, y, 0, x, z, -z, 0, x);
    }

    private static void quad(int tile, double x, double y, double z, double dx, double dz, double vx, double vy,
        double vz) {
        Tessellator t = Tessellator.instance;
        double u = (tile & 3) * .25, v = (tile >> 2) * .25;
        t.addVertexWithUV(x - dx - vx, y - vy, z - dz - vz, u, v + .25);
        t.addVertexWithUV(x - dx + vx, y + vy, z - dz + vz, u, v);
        t.addVertexWithUV(x + dx + vx, y + vy, z + dz + vz, u + .25, v);
        t.addVertexWithUV(x + dx - vx, y - vy, z + dz - vz, u + .25, v + .25);
    }

    public static void collar(double radius, double y, double alpha, int color) {
        tint(color, alpha);
        for (int i = 0; i < 4; i++) {
            upright(BAND, i * Math.PI / 2, radius, y, radius);
        }
    }

    /** Four pairs of planar facets sample a single white texel in the spark sprite. */
    public static void spindle(double spin, double y, double size, int color, double alpha) {
        Tessellator t = Tessellator.instance;
        double x = Math.cos(spin) * size * .49, z = Math.sin(spin) * size * .49;
        double u = 55.5 / 64, v = 39.5 / 64;
        for (int i = 0; i < 4; i++) {
            double strength = alpha * (i % 2 == 0 ? .62 : .32);
            for (int side = -1; side <= 1; side += 2) {
                double tip = y + side * size * .88;
                tint(color, side > 0 ? strength : strength * .6);
                t.addVertexWithUV(x, y, z, u, v);
                t.addVertexWithUV(x * .1, tip, z * .1, u, v);
                t.addVertexWithUV(-z * .1, tip, x * .1, u, v);
                t.addVertexWithUV(-z, y, x, u, v);
            }
            double oldX = x;
            x = -z;
            z = oldX;
        }
    }

    public static void sparks(double time, double radius, double rise, int count) {
        for (int i = 0; i < count; i++) {
            double angle = i * 2.4 + time * .024;
            double wave = Math.sin(time * .067 + i * 1.6);
            upright(SPARK, angle, radius + wave * .06, .54 + wave * .24 + rise, .028 + .014 * wave);
        }
    }

    public static void end() {
        Tessellator.instance.draw();
    }
}
