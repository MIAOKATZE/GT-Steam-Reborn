// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraftforge.client.event.RenderWorldLastEvent;

import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * The last world pass. Only real world-space emitters enter this batch. Screen bounds are
 * conservative, the luminous volume and receiver point are evaluated per camera ray in view
 * space. Never sample the bound framebuffer directly and never download its depth to the CPU.
 */
@SideOnly(Side.CLIENT)
public final class WorldRadiance {

    // Keep uniform use well below the GL 2.1 minimum. One batch for a normal encounter.
    static final int LIMIT = 24;
    static final int CURVE = 8, POINT = 16;
    private static final FloatBuffer HEADS = BufferUtils.createFloatBuffer(4 * LIMIT);
    private static final FloatBuffer MIDS = BufferUtils.createFloatBuffer(4 * LIMIT);
    private static final FloatBuffer TAILS = BufferUtils.createFloatBuffer(4 * LIMIT);
    private static final FloatBuffer TINTS = BufferUtils.createFloatBuffer(4 * LIMIT);
    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);
    private static final IntBuffer VIEWPORT = BufferUtils.createIntBuffer(16);
    private static final Matrix4f MODEL = new Matrix4f(), PROJECTION = new Matrix4f();
    private static boolean collecting, failed, checked, eligible;
    private static int texture, width, height, count, batches, samples, omitted;
    private static ShaderProgram program;
    private static int heads, mids, tails, tints, clip, inverse, depth, screen, clock;

    public static int batches() {
        return batches;
    }

    public static int sources() {
        return samples;
    }

    public static int dropped() {
        return omitted;
    }

    static void release() {
        if (program != null) program.close();
        program = null;
        if (texture != 0) GL11.glDeleteTextures(texture);
        texture = width = height = count = batches = samples = omitted = 0;
        failed = collecting = checked = eligible = false;
    }

    private static void link() {
        program = new ShaderProgram("gtsr", "shaders/echo/radiance.vert", "shaders/echo/radiance.frag");
        if (program.getProgram() == 0) throw new IllegalStateException("Incomplete radiance shader");
        heads = program.getUniformLocation("heads[0]");
        mids = program.getUniformLocation("mids[0]");
        tails = program.getUniformLocation("tails[0]");
        tints = program.getUniformLocation("tints[0]");
        clip = program.getUniformLocation("clip");
        inverse = program.getUniformLocation("eyeFromClip");
        screen = program.getUniformLocation("screen");
        depth = program.getUniformLocation("worldDepth");
        clock = program.getUniformLocation("clock");
    }

    static void warm() {
        if (program != null || failed || !GLContext.getCapabilities().OpenGL30) return;
        try {
            link();
        } catch (RuntimeException | LinkageError error) {
            disable(error);
        }
    }

    private static void disable(Throwable error) {
        failed = true;
        GTSteamReborn.LOG.warn("Using local light profiles until the next resource reload", error);
    }

    /** Opening an empty frame never calls the driver. Only accept sources in RenderWorldLast. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void start(RenderWorldLastEvent event) {
        count = 0;
        checked = false;
        collecting = !failed;
    }

    static boolean mainTarget() {
        if (!GLContext.getCapabilities().OpenGL30 || SingularityShaderCompat.isRenderingShadowPass()) return false;
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (draw != GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)) return false;
        if (draw != 0 && (Minecraft.getMinecraft()
            .getFramebuffer() == null || draw
                != Minecraft.getMinecraft()
                    .getFramebuffer().framebufferObject))
            return false;
        return GL11.glGetInteger(GL13.GL_SAMPLES) <= 1;
    }

    private static boolean canCapture() {
        if (!mainTarget()) return false;
        int bound = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        // A light strand can request a volume while its local detail batch is open.
        if (bound != 0 && !TechniqueMaterial.LIGHT.owns(bound)) return false;
        VIEWPORT.clear();
        GL11.glGetInteger(GL11.GL_VIEWPORT, VIEWPORT);
        int w = VIEWPORT.get(2), h = VIEWPORT.get(3);
        if (w < 1 || h < 1 || (long) w * h > 4096 * 2160) return false;
        int draw = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        // GL_DEPTH_BITS was removed from core profiles. Ask for the attached depth plane.
        return GL30.glGetFramebufferAttachmentParameteri(
            GL30.GL_READ_FRAMEBUFFER,
            draw == 0 ? GL11.GL_DEPTH : GL30.GL_DEPTH_ATTACHMENT,
            GL30.GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE) > 0;
    }

    static boolean ready() {
        if (!collecting || failed) return false;
        if (!checked) {
            checked = true;
            eligible = canCapture();
            if (eligible && program == null) {
                warm();
                eligible = !failed;
            }
        }
        return eligible;
    }

    static void model() {
        MATRIX.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MATRIX);
        MODEL.set(MATRIX);
    }

    static void position(FloatBuffer out, Matrix4f m, double x, double y, double z, double w) {
        out.put((float) (m.m00() * x + m.m10() * y + m.m20() * z + m.m30()));
        out.put((float) (m.m01() * x + m.m11() * y + m.m21() * z + m.m31()));
        out.put((float) (m.m02() * x + m.m12() * y + m.m22() * z + m.m32()));
        out.put((float) w);
    }

    static void add(int style, int rgb, double gain, double ax, double ay, double az, double mx, double my, double mz,
        double bx, double by, double bz, double radius, double reach) {
        if (count >= LIMIT) {
            omitted++;
            return;
        }
        if (count++ == 0) {
            HEADS.clear();
            MIDS.clear();
            TAILS.clear();
            TINTS.clear();
        }
        position(HEADS, MODEL, ax, ay, az, Math.min(2.6, radius));
        position(MIDS, MODEL, mx, my, mz, style);
        position(TAILS, MODEL, bx, by, bz, Math.max(0, Math.min(5, reach)));
        TINTS.put((rgb >> 16 & 255) / 255F)
            .put((rgb >> 8 & 255) / 255F)
            .put((rgb & 255) / 255F)
            .put((float) Math.min(2.5, gain));
    }

    private static void allocate(int w, int h) {
        int pbo = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        if (pbo != 0) GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        try {
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexImage2D(
                GL11.GL_TEXTURE_2D,
                0,
                GL14.GL_DEPTH_COMPONENT24,
                w,
                h,
                0,
                GL11.GL_DEPTH_COMPONENT,
                GL11.GL_UNSIGNED_INT,
                (ByteBuffer) null);
        } finally {
            if (pbo != 0) GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, pbo);
        }
        width = w;
        height = h;
    }

    private static void upload(int uniform, FloatBuffer data) {
        data.flip();
        GL20.glUniform4(uniform, data);
    }

    private static void render(float partial) {
        // Iris can already have completed its composite at this event. Use the resolved main target
        // only and leave any still-bound third-party program untouched.
        if (GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) != 0 || !mainTarget()) return;
        VIEWPORT.clear();
        GL11.glGetInteger(GL11.GL_VIEWPORT, VIEWPORT);
        int x = VIEWPORT.get(0), y = VIEWPORT.get(1), w = VIEWPORT.get(2), h = VIEWPORT.get(3);
        if (w < 1 || h < 1 || (long) w * h > 4096 * 2160) return;
        MATRIX.clear();
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, MATRIX);
        PROJECTION.set(MATRIX);
        if (Math.abs(PROJECTION.m23()) < .001 || Math.abs(PROJECTION.determinant()) < 1e-9) return;
        try (GlScope ignored = new GlScope()) {
            FineRuneRenderer.unlit();
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            OpenGlHelper.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
            if (texture == 0) texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            if (width != w || height != h) allocate(w, h);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, x, y, w, h);
            program.use();
            try {
                GL20.glUniformMatrix4(clip, false, MATRIX);
                PROJECTION.invert()
                    .get(MATRIX);
                GL20.glUniformMatrix4(inverse, false, MATRIX);
                GL20.glUniform1i(depth, 0);
                GL20.glUniform1f(clock, (Minecraft.getMinecraft().theWorld.getTotalWorldTime() & 4095) + partial);
                GL20.glUniform4f(screen, x, y, 1F / w, 1F / h);
                upload(heads, HEADS);
                upload(mids, MIDS);
                upload(tails, TAILS);
                upload(tints, TINTS);
                Tessellator b = Tessellator.instance;
                b.startDrawingQuads();
                for (int i = 0; i < count; ++i) {
                    b.addVertex(-1, -1, i);
                    b.addVertex(1, -1, i);
                    b.addVertex(1, 1, i);
                    b.addVertex(-1, 1, i);
                }
                b.draw();
                samples += count;
                batches++;
            } finally {
                ShaderProgram.unbind();
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void finish(RenderWorldLastEvent event) {
        collecting = false;
        if (count == 0 || Minecraft.getMinecraft().theWorld == null) return;
        try {
            render(event.partialTicks);
        } catch (RuntimeException | LinkageError error) {
            disable(error);
        } finally {
            count = 0;
        }
    }
}
