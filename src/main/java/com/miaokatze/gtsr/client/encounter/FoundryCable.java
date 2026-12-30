// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;

import org.joml.Vector3d;
import org.lwjgl.opengl.GL11;

import com.miaokatze.miaokatzecore.client.render.GlScope;

/** A sagging wire rope in the model pass, including the downtime between two casts. */
final class FoundryCable {

    private static final int SIDES = 8;
    private final Vector3d start = new Vector3d(), end = new Vector3d(), side = new Vector3d(), up = new Vector3d();
    private final Vector3d[] rings = new Vector3d[2 * SIDES];

    FoundryCable() {
        for (int i = 0; i < rings.length; i++) rings[i] = new Vector3d();
    }

    void draw(FoundryArm arm, double tension, double frame, float alpha) {
        if (alpha <= 0 || !arm.anchors(start, end)) return;
        double length = start.distance(end);
        if (length < .21) return;
        double dx = end.x - start.x, dy = end.y - start.y, dz = end.z - start.z;
        if (Math.hypot(dx, dz) < .001) side.set(1, 0, 0);
        else side.set(dz, 0, -dx)
            .normalize();
        double sag = Math.min(Math.min(start.y, end.y) - .25, length * (.38 - .336 * tension));
        int spans = Math.max(10, Math.min(42, (int) Math.ceil(length * 2.22)));
        try (GlScope ignored = new GlScope()) {
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_LIGHTING);
            if (alpha < 1) {
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            }
            Tessellator tess = Tessellator.instance;
            tess.startDrawingQuads();
            for (int i = 0; i <= spans; i++) {
                double u = (double) i / spans;
                double x = start.x + u * dx, y = start.y + u * dy - 4 * u * (1 - u) * sag, z = start.z + u * dz;
                up.set(dx, dy + 4 * sag * (2 * u - 1), dz)
                    .cross(side)
                    .normalize();
                int ring = (i & 1) * SIDES;
                boolean ferrule = i <= 1 || i >= spans - 1;
                double radius = ferrule ? .31 : i % 6 == 0 ? .212 : .165;
                for (int k = 0; k < SIDES; k++) {
                    double a = k * Math.PI / 4 + i * .29;
                    rings[ring + k].set(x, y, z)
                        .fma(radius * Math.cos(a), side)
                        .fma(radius * Math.sin(a), up);
                }
                if (i == 0) continue;
                // Pick out a pair of twisted brass wires. A travelling glint follows the line back to the winch.
                double glint = tension > 0 ? tension * (.5 + .5 * Math.cos(u * 16 + .58 * frame)) : 0;
                int previous = SIDES - ring;
                for (int k = 0; k < SIDES; k++) {
                    int next = (k + 1) % SIDES;
                    double shade = .75 + .25 * Math.sin((k + .5) * Math.PI / 4 + i * .29);
                    if ((k & 1) == 0) shade *= .72;
                    if (ferrule || k % 4 == 1) {
                        double lit = shade * (ferrule ? .87 : .69);
                        tess.setColorRGBA_F(
                            (float) (lit + (1 - lit) * glint),
                            (float) (.6 * lit + .32 * glint),
                            (float) (.26 * lit + .11 * glint),
                            alpha);
                    } else
                        tess.setColorRGBA_F((float) (shade * .52), (float) (shade * .52), (float) (shade * .53), alpha);
                    vertex(tess, rings[previous + k]);
                    vertex(tess, rings[previous + next]);
                    vertex(tess, rings[ring + next]);
                    vertex(tess, rings[ring + k]);
                }
            }
            tess.draw();
        }
    }

    private static void vertex(Tessellator tess, Vector3d point) {
        tess.addVertex(point.x, point.y, point.z);
    }
}
