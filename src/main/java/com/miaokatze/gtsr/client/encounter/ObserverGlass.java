// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Small untextured facets shared by the optical assembly, telegraphs and the late causes. */
@SideOnly(Side.CLIENT)
final class ObserverGlass {

    static final int PEARL = 0xfff5dc, CRIMSON = 0xff5749, ICE = 0xa5f1ff, INK = 0x282338;
    static final double TAU = Math.PI * 2;

    private ObserverGlass() {}

    static void setup() {
        FineRuneRenderer.unlit();
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
    }

    static void color(int rgb, double opacity) {
        Tessellator.instance.setColorRGBA_I(rgb, (int) Math.min(255, Math.max(0, 255 * opacity)));
    }

    /** Angular coordinates increase from +Z towards +X, as in the server predicate. */
    static void sector(double from, double to, double inner, double outer, double y, int steps) {
        Tessellator b = Tessellator.instance;
        double sx = Math.sin(from), sz = Math.cos(from);
        for (int i = 1; i <= steps; i++) {
            double a = from + (to - from) * i / steps;
            double dx = Math.sin(a), dz = Math.cos(a);
            b.addVertex(inner * sx, y, inner * sz);
            b.addVertex(outer * sx, y, outer * sz);
            b.addVertex(outer * dx, y, outer * dz);
            b.addVertex(inner * dx, y, inner * dz);
            sx = dx;
            sz = dz;
        }
    }

    static void strip(double x, double z, double u, double v, double width, double y) {
        double k = width / Math.max(.0001, Math.hypot(x - u, z - v));
        double a = (v - z) * k, c = (x - u) * k;
        Tessellator b = Tessellator.instance;
        b.addVertex(x + a, y, z + c);
        b.addVertex(x - a, y, z - c);
        b.addVertex(u - a, y, v - c);
        b.addVertex(u + a, y, v + c);
    }

    /** Crossed tapered planes stay visible from both a low first-person view and an elevated side view. */
    static void ray(double x, double y, double z, double u, double v, double w, double a, double b) {
        double dx = u - x, dz = w - z, dy = v - y;
        double flat = Math.hypot(dx, dz), length = Math.max(.0001, Math.hypot(flat, dy));
        double right = flat < .0001 ? 1 : dz / flat, side = flat < .0001 ? 0 : -dx / flat;
        taper(x, y, z, u, v, w, right, 0, side, a, b);
        taper(x, y, z, u, v, w, side * dy / length, flat / length, -right * dy / length, a, b);
    }

    private static void taper(double x, double y, double z, double u, double v, double w, double dx, double dy,
        double dz, double start, double end) {
        Tessellator b = Tessellator.instance;
        b.addVertex(x + dx * start, y + dy * start, z + dz * start);
        b.addVertex(x - dx * start, y - dy * start, z - dz * start);
        b.addVertex(u - dx * end, v - dy * end, w - dz * end);
        b.addVertex(u + dx * end, v + dy * end, w + dz * end);
    }

    static void facet(double x, double y, double z, double radius, double half, double angle) {
        Tessellator b = Tessellator.instance;
        double dx = radius * Math.cos(angle), dz = radius * Math.sin(angle);
        b.addVertex(x + dx, y, z + dz);
        b.addVertex(x, y + half, z);
        b.addVertex(x - dx, y, z - dz);
        b.addVertex(x, y - half, z);
    }

    static double smooth(double t, double from, double to) {
        return BossRigMotion.smooth((t - from) / (to - from));
    }
}
