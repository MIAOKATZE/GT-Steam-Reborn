// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.imageio.ImageIO;

import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;

/** ToolGT hemisphere visibility follows the rig corners, including faces that share the same paint UVs. */
final class BossSurface {

    private static final FloatBuffer AMBIENT = vector(.57f, .57f, .61f, 1);
    private static final FloatBuffer KEY = vector(-.52f, .79f, -.64f, 0);
    private static final FloatBuffer FILL = vector(.86f, -.24f, -.38f, 0);
    private static final FloatBuffer WARM = vector(.53f, .49f, .43f, 1);
    private static final FloatBuffer COOL = vector(.24f, .30f, .37f, 1);
    private static final FloatBuffer SHEEN = vector(.13f, .14f, .16f, 1);
    private static final FloatBuffer WHITE = vector(1, 1, 1, 1);
    private static final FloatBuffer FADE = vector(1, 1, 1, 1);

    private BossSurface() {}

    private static FloatBuffer vector(float x, float y, float z, float w) {
        FloatBuffer buffer = ByteBuffer.allocateDirect(4 * Float.BYTES)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer();
        buffer.put(x)
            .put(y)
            .put(z)
            .put(w);
        buffer.flip();
        return buffer;
    }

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

    /** Scoped by the rig draw. Both lights are placed before the animated joints move. */
    private static void lights() {
        RenderHelper.enableStandardItemLighting();
        GL11.glLightModel(GL11.GL_LIGHT_MODEL_AMBIENT, AMBIENT);
        GL11.glLightModeli(GL11.GL_LIGHT_MODEL_TWO_SIDE, GL11.GL_TRUE);
        GL11.glLightModeli(GL12.GL_LIGHT_MODEL_COLOR_CONTROL, GL12.GL_SEPARATE_SPECULAR_COLOR);
        GL11.glLight(GL11.GL_LIGHT0, GL11.GL_POSITION, KEY);
        GL11.glLight(GL11.GL_LIGHT1, GL11.GL_POSITION, FILL);
        GL11.glLight(GL11.GL_LIGHT0, GL11.GL_DIFFUSE, WARM);
        GL11.glLight(GL11.GL_LIGHT1, GL11.GL_DIFFUSE, COOL);
        GL11.glLight(GL11.GL_LIGHT0, GL11.GL_SPECULAR, WHITE);
        GL11.glLight(GL11.GL_LIGHT1, GL11.GL_SPECULAR, WHITE);
        GL11.glMaterial(GL11.GL_FRONT_AND_BACK, GL11.GL_SPECULAR, SHEEN);
        GL11.glMaterialf(GL11.GL_FRONT_AND_BACK, GL11.GL_SHININESS, 19);
    }

    static void apply(float alpha, boolean stageLights) {
        if (stageLights) lights();
        GL11.glShadeModel(GL11.GL_SMOOTH);
        if (alpha < 1) {
            // Display lists carry opaque vertex colors. Preserve the entity's live fade and the skin alpha.
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL13.GL_COMBINE);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE1_ALPHA, GL13.GL_CONSTANT);
            GL11.glTexEnv(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_COLOR, FADE.put(3, alpha));
        }
    }
}
