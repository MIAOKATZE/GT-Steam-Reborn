// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.dimension.prosperity.remaster.ChestTier;

/** Three 16px tiles per tier (front, side, lid). The last tile holds the raised clasp and hinges. */
final class RoyalChestModel {

    private RoyalChestModel() {}

    static void render(float opening, int tier) {
        int front = (ChestTier.clamp(tier) - 1) * 3;
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.setColorOpaque_F(1, 1, 1);
        walls(t, 7, 0, 9, front);
        cap(t, -7, 7, 7, -7, 0, front + 2);
        if (opening > 0) {
            // Closed chests need neither the cavity nor a second draw or matrix transform.
            cap(t, -7, -7, 7, -6, 9, front + 2);
            cap(t, -7, 6, 7, 7, 9, front + 2);
            cap(t, -7, -6, -6, 6, 9, front + 2);
            cap(t, 6, -6, 7, 6, 9, front + 2);
            t.setColorOpaque_F(.44F, .37F, .31F);
            walls(t, -6, 1, 9, front);
            cap(t, -6, -6, 6, 6, 1, front + 2);
            t.draw();
            GL11.glTranslated(0, 9 / 16D, 7 / 16D);
            GL11.glRotated(opening * 105, 1, 0, 0);
            GL11.glTranslated(0, -9 / 16D, -7 / 16D);
            t.startDrawingQuads();
            t.setColorOpaque_F(.62F, .54F, .43F);
            cap(t, -7, 7, 7, -7, 9, front + 2);
            t.setColorOpaque_F(1, 1, 1);
        }
        walls(t, 7, 9, 14, front);
        cap(t, -7, -7, 7, 7, 14, front + 2);
        hardware(t, -2, 2, 6, 11, -8, -7, 48);
        hardware(t, -5, -3, 8, 11, 7, 7.5, 56);
        hardware(t, 3, 5, 8, 11, 7, 7.5, 56);
        t.draw();
    }

    private static void walls(Tessellator t, int r, int bottom, int top, int face) {
        int u = (face % 4) * 16 + 1, v = (face / 4) * 16 + 15 - top;
        wall(t, -r, -r, r, -r, bottom, top, u, v, 14);
        wall(t, r, r, -r, r, bottom, top, u, v, 14);
        u = ((face + 1) % 4) * 16 + 1;
        v = ((face + 1) / 4) * 16 + 15 - top;
        wall(t, -r, r, -r, -r, bottom, top, u, v, 14);
        wall(t, r, -r, r, r, bottom, top, u, v, 14);
    }

    private static void hardware(Tessellator t, int left, int right, int bottom, int top, double front, double back,
        int u) {
        wall(t, left, front, right, front, bottom, top, u, 48, right - left);
        wall(t, right, back, left, back, bottom, top, u, 48, right - left);
        wall(t, left, back, left, front, bottom, top, 52, 48, 1);
        wall(t, right, front, right, back, bottom, top, 52, 48, 1);
        horizontal(t, left, front, right, back, top, 48, 54, 52, 55);
        horizontal(t, left, back, right, front, bottom, 48, 55, 52, 56);
    }

    private static void wall(Tessellator t, double x, double z, double endX, double endZ, int low, int high, int u,
        int v, int width) {
        t.setNormal((float) Math.signum(endZ - z), 0, (float) Math.signum(x - endX));
        point(t, x, low, z, u, v + high - low);
        point(t, x, high, z, u, v);
        point(t, endX, high, endZ, u + width, v);
        point(t, endX, low, endZ, u + width, v + high - low);
    }

    private static void cap(Tessellator t, int x, int z, int endX, int endZ, int y, int tile) {
        int u = (tile % 4) * 16 + 8, v = (tile / 4) * 16 + 8;
        horizontal(t, x, z, endX, endZ, y, u + x, v - z, u + endX, v - endZ);
    }

    private static void horizontal(Tessellator t, int x, double z, int endX, double endZ, int y, int u, int v, int endU,
        int endV) {
        t.setNormal(0, z < endZ ? 1 : -1, 0);
        point(t, x, y, z, u, v);
        point(t, x, y, endZ, u, endV);
        point(t, endX, y, endZ, endU, endV);
        point(t, endX, y, z, endU, v);
    }

    private static void point(Tessellator t, double x, int y, double z, int u, int v) {
        t.addVertexWithUV(x / 16, y / 16D, z / 16, u / 64D, v / 64D);
    }
}
