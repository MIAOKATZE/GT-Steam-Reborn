// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.resources.IReloadableResourceManager;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.CourtSignal.Subject;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The lock owns one colour snapshot, made before the blades and HUD. No depth copy or readback. */
@SideOnly(Side.CLIENT)
final class CourtStillness {

    private static final IntBuffer VIEW = BufferUtils.createIntBuffer(16);
    private static ShaderProgram program;
    private static Subject owner;
    private static boolean failed, captured;
    private static int texture, width, height, clock, surface, scene;
    static int captures, backgrounds, blades;

    private CourtStillness() {}

    static void register() {
        if (Minecraft.getMinecraft()
            .getResourceManager() instanceof IReloadableResourceManager manager)
            manager.registerReloadListener(ignored -> {
                if (!Minecraft.getMinecraft()
                    .func_152345_ab()) return;
                clear();
                captures = backgrounds = blades = 0;
                if (program != null) program.close();
                program = null;
                failed = false;
                if (available()) link();
            });
    }

    private static boolean available() {
        if (failed || !GLContext.getCapabilities().OpenGL21
            || SingularityShaderCompat.isRenderingShadowPass()
            || GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) != 0) return false;
        // A selected pack can have completed its composite before RenderWorldLast.
        return !SingularityShaderCompat.isShaderPackInUse(0) || WorldRadiance.mainTarget();
    }

    static void clear() {
        owner = null;
        if (texture != 0) GL11.glDeleteTextures(texture);
        texture = 0;
    }

    private static void link() {
        try {
            program = new ShaderProgram("gtsr", "shaders/echo/stillness.vert", "shaders/echo/stillness.frag");
            if (program.getProgram() == 0) throw new IllegalStateException("Incomplete stasis shader");
            clock = program.getUniformLocation("clock");
            surface = program.getUniformLocation("surface");
            scene = program.getUniformLocation("scene");
        } catch (RuntimeException | LinkageError failure) {
            if (program != null) program.close();
            program = null;
            failed = true;
            GTSteamReborn.LOG.warn("Using native stasis rendering until resource reload", failure);
        }
    }

    private static boolean capture(Subject subject) {
        // Never sample a different read target, a PBO upload or a multisampled scene.
        if (GL11.glGetInteger(GL13.GL_SAMPLES) > 1 || GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING) != 0
            || GL11.glGetInteger(GL11.GL_READ_BUFFER) == GL11.GL_NONE) return false;
        if (GLContext.getCapabilities().OpenGL30) {
            int target = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            if (target != GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)
                || target != 0 && target != Minecraft.getMinecraft()
                    .getFramebuffer().framebufferObject)
                return false;
        }
        int w = VIEW.get(2), h = VIEW.get(3);
        if (w < 2 || h < 2 || (long) w * h > 4096 * 2160) return false;
        if (texture == 0) texture = GL11.glGenTextures();
        if (texture == 0) return false;
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        if (w != width || h != height || owner == null) {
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
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, VIEW.get(0), VIEW.get(1), w, h);
        captured = true;
        captures++;
        width = w;
        height = h;
        owner = subject;
        return true;
    }

    static void startFrame() {
        captured = false;
    }

    static boolean captured() {
        return captured;
    }

    /** Draw before every participant's blades, so hash-map iteration cannot freeze the others in the backdrop. */
    static boolean draw(Subject subject, double tick) {
        if (tick >= CourtClock.RESUME + 7) return true;
        if (Minecraft.getMinecraft().gameSettings.anaglyph || !available()) return false;
        if (program == null) link();
        if (program == null) return false;
        try (GlScope ignored = new GlScope()) {
            GL11.glGetInteger(GL11.GL_VIEWPORT, VIEW);
            if (owner != subject || width != VIEW.get(2) || height != VIEW.get(3)) {
                if (tick >= CourtClock.RESUME || !capture(subject)) return false;
            }
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            bind(tick, 0);
            try {
                Tessellator t = Tessellator.instance;
                t.startDrawingQuads();
                t.addVertexWithUV(-1, -1, 0, 0, 0);
                t.addVertexWithUV(1, -1, 0, 1, 0);
                t.addVertexWithUV(1, 1, 0, 1, 1);
                t.addVertexWithUV(-1, 1, 0, 0, 1);
                t.draw();
                backgrounds++;
            } finally {
                ShaderProgram.unbind();
            }
            return true;
        }
    }

    private static void bind(double tick, int pass) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        program.use();
        GL20.glUniform1i(scene, 0);
        GL20.glUniform1i(surface, pass);
        GL20.glUniform3f(
            clock,
            (float) (tick - CourtClock.STOP),
            (float) (tick - CourtClock.RESUME),
            (float) width / height);
    }

    static boolean steel(Subject subject, double tick) {
        if (owner != subject || program == null || !available()) return false;
        bind(tick, 1);
        blades++;
        return true;
    }
}
