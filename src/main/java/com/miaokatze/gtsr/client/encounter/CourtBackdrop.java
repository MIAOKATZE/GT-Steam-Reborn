// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/** A single GPU-only copy of the resolved main view. The caller owns the matching GL scope. */
final class CourtBackdrop {

    private final IntBuffer view = BufferUtils.createIntBuffer(16);
    private int texture, width, height;
    private boolean allocated;

    void clear() {
        if (texture != 0) GL11.glDeleteTextures(texture);
        texture = 0;
        allocated = false;
    }

    boolean currentSize() {
        view.clear();
        GL11.glGetInteger(GL11.GL_VIEWPORT, view);
        return allocated && view.get(2) == width && view.get(3) == height;
    }

    float aspect() {
        return (float) width / height;
    }

    void bind() {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
    }

    boolean capture() {
        // Never sample a different read target, a PBO upload or a multisampled scene.
        if (GL11.glGetInteger(GL13.GL_SAMPLES) > 1 || GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING) != 0
            || GL11.glGetInteger(GL11.GL_READ_BUFFER) == GL11.GL_NONE) return false;
        if (GLContext.getCapabilities().OpenGL30) {
            int target = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            if (target != GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)
                || target != 0 && (Minecraft.getMinecraft()
                    .getFramebuffer() == null || target
                        != Minecraft.getMinecraft()
                            .getFramebuffer().framebufferObject))
                return false;
        }
        int w = view.get(2), h = view.get(3);
        if (w < 2 || h < 2 || (long) w * h > 4096 * 2160) return false;
        if (texture == 0) texture = GL11.glGenTextures();
        if (texture == 0) return false;
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        if (w != width || h != height || !allocated) {
            allocated = false;
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexImage2D(
                GL11.GL_TEXTURE_2D,
                0,
                GL11.GL_RGBA8,
                w,
                h,
                0,
                GL11.GL_RGBA,
                GL11.GL_UNSIGNED_BYTE,
                (ByteBuffer) null);
            if (GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) != w) return false;
        }
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, view.get(0), view.get(1), w, h);
        width = w;
        height = h;
        allocated = true;
        return true;
    }

    static void screen() {
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.addVertexWithUV(-1, -1, 0, 0, 0);
        t.addVertexWithUV(1, -1, 0, 1, 0);
        t.addVertexWithUV(1, 1, 0, 1, 1);
        t.addVertexWithUV(-1, 1, 0, 0, 1);
        t.draw();
    }
}
