// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.machinevisual;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.IIcon;

import org.lwjgl.opengl.GL11;

import com.miaokatze.miaokatzecore.client.miaomodel.MiaoStructureAnimation;

/** The workbench blade and journal triangles in controller-local space. */
final class ReviewedRotorRenderer {

    private static final Map<String, float[]> MESHES = new HashMap<>();

    private ReviewedRotorRenderer() {}

    private static float[] read(String file) {
        try (
            InputStream stream = ReviewedRotorRenderer.class
                .getResourceAsStream("/assets/gtsr/machinevisual/reviewed/" + file);
            GZIPInputStream zip = new GZIPInputStream(stream)) {
            byte[] raw = com.google.common.io.ByteStreams.toByteArray(zip);
            if (raw.length % (3 * 7 * 4) != 0) throw new IOException("Incomplete triangle");
            java.nio.FloatBuffer buffer = java.nio.ByteBuffer.wrap(raw)
                .asFloatBuffer();
            float[] mesh = new float[buffer.remaining()];
            buffer.get(mesh);
            return mesh;
        } catch (IOException error) {
            throw new IllegalStateException("Unable to load reviewed rotor " + file, error);
        }
    }

    static void emit(String mesh, MachineVisualClearance.Plan basis, List<IIcon> material) {
        float[] data = MESHES.computeIfAbsent(mesh, ReviewedRotorRenderer::read);
        Tessellator out = Tessellator.instance;
        out.startDrawing(GL11.GL_TRIANGLES);
        int lastSlot = -1;
        IIcon icon = null;
        for (int i = 0; i < data.length; i += 7) {
            int slot = (int) data[i];
            if (lastSlot != slot) {
                icon = material.get(slot);
                lastSlot = slot;
            }
            float x = data[i + 1], y = data[i + 2], z = data[i + 3];
            float nx = data[i + 4], ny = data[i + 5], nz = data[i + 6];
            float shade = MiaoStructureAnimation.shade(
                nx * basis.x[0] + ny * basis.y[0] + nz * basis.z[0],
                nx * basis.x[1] + ny * basis.y[1] + nz * basis.z[1],
                nx * basis.x[2] + ny * basis.y[2] + nz * basis.z[2]);
            out.setColorOpaque_F(shade, shade, shade);
            // Continuous local projection keeps the brushed metal grain attached to each vane.
            double u = Math.abs(nx) > Math.abs(nz) ? z : x;
            double v = Math.abs(ny) > .8 ? z : y;
            double tu = icon == null ? 0 : icon.getInterpolatedU(1 + 14 * (.5 + .5 * Math.sin(u)));
            double tv = icon == null ? 0 : icon.getInterpolatedV(1 + 14 * (.5 + .5 * Math.sin(v)));
            out.addVertexWithUV(
                x * basis.x[0] + y * basis.y[0] + z * basis.z[0],
                x * basis.x[1] + y * basis.y[1] + z * basis.z[1],
                x * basis.x[2] + y * basis.y[2] + z * basis.z[2],
                tu,
                tv);
        }
        MachineVisualClient.recordSubmission(out.draw(), false);
    }
}
