// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.imageio.ImageIO;

import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/** ToolGT hemisphere visibility follows the rig corners, including faces that share the same paint UVs. */
final class BossSurface {

    private static final FloatBuffer FADE = ByteBuffer.allocateDirect(4 * Float.BYTES)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(0, 1)
        .put(1, 1)
        .put(2, 1);

    private BossSurface() {}

    /** First 32 gray samples identify the exact OBJ. A replacement mesh must never inherit unrelated shadows. */
    static byte[] read(RigAsset.Opener opener, ResourceLocation texture, RigMeshData mesh) {
        String path = texture.getResourcePath()
            .replace(".png", "_ao.png");
        try (InputStream stream = opener.open(new ResourceLocation(texture.getResourceDomain(), path))) {
            if (stream == null) return null;
            BufferedImage image = ImageIO.read(stream);
            int corners = mesh.triangles() * 3;
            byte[] sha = mesh.sourceSha256();
            if (image == null || image.getType() != BufferedImage.TYPE_BYTE_GRAY
                || image.getWidth() != 256
                || image.getHeight() != (corners + sha.length + 255) / 256) return null;
            byte[] gray = (byte[]) image.getRaster()
                .getDataElements(0, 0, 256, image.getHeight(), null);
            for (int i = 0; i < sha.length; i++) if (sha[i] != gray[i]) return null;
            return gray;
        } catch (IOException missing) {
            return null;
        }
    }

    static void apply(float alpha) {
        GL11.glShadeModel(GL11.GL_SMOOTH);
        if (alpha < 1) {
            // Display lists carry opaque vertex colors. Preserve the entity's live fade and the skin alpha.
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL13.GL_COMBINE);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE1_ALPHA, GL13.GL_CONSTANT);
            GL11.glTexEnv(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_COLOR, FADE.put(3, alpha));
        }
    }
}
