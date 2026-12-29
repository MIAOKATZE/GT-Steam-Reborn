// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.machinevisual;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.IIcon;
import net.minecraftforge.client.MinecraftForgeClient;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;

/** The workbench blade and journal triangles in controller-local space. Each surface samples its installed block. */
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

    static void draw(MachineVisualClient.Entry entry, MachineVisualDefinition.Group group,
        MachineVisualVisibility.CellEntry[] binding, MachineVisualRenderAccess access) {
        if (MinecraftForgeClient.getRenderPass() == 1) return;
        float[] data = MESHES.computeIfAbsent(group.mesh, ReviewedRotorRenderer::read);
        MachineVisualClearance.Plan basis = entry.geometry;
        Tessellator out = Tessellator.instance;
        out.startDrawing(GL11.GL_TRIANGLES);
        int lastSlot = -1;
        IIcon icon = null;
        for (int i = 0; i < data.length; i += 7) {
            int slot = (int) data[i];
            if (lastSlot != slot) {
                MachineVisualVisibility.CellEntry face = binding[group.meshPalette[slot]];
                icon = face.block.getIcon(entry.world, face.x, face.y, face.z, 2);
                access.movingBlock(face.x, face.y, face.z);
                out.setBrightness(face.block.getMixedBrightnessForBlock(access, face.x, face.y, face.z));
                lastSlot = slot;
            }
            float x = data[i + 1], y = data[i + 2], z = data[i + 3];
            float nx = data[i + 4], ny = data[i + 5], nz = data[i + 6];
            float light = .72F + .24F * (nx * basis.x[1] + ny * basis.y[1] + nz * basis.z[1]);
            out.setColorOpaque_F(light, light, light);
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
