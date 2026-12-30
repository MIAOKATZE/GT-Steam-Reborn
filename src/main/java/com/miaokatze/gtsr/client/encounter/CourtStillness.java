// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IReloadableResourceManager;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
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

    private static final CourtBackdrop BACKDROP = new CourtBackdrop();
    private static ShaderProgram program;
    private static Subject owner;
    private static boolean failed, captured;
    private static int clock, surface, scene;
    static int captures, backgrounds, blades;

    private CourtStillness() {}

    static void register() {
        if (Minecraft.getMinecraft()
            .getResourceManager() instanceof IReloadableResourceManager manager)
            manager.registerReloadListener(ignored -> {
                if (!Minecraft.getMinecraft()
                    .func_152345_ab()) return;
                clear();
                CourtRift.reload();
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
        BACKDROP.clear();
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

    static void startFrame() {
        CourtRift.nextFrame();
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
            if (!BACKDROP.currentSize() || owner != subject) {
                if (tick >= CourtClock.RESUME || !BACKDROP.capture()) return false;
                captured = true;
                captures++;
                owner = subject;
            }
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            bind(tick, 0);
            try {
                CourtBackdrop.screen();
                backgrounds++;
            } finally {
                ShaderProgram.unbind();
            }
            return true;
        }
    }

    private static void bind(double tick, int pass) {
        BACKDROP.bind();
        program.use();
        GL20.glUniform1i(scene, 0);
        GL20.glUniform1i(surface, pass);
        GL20.glUniform3f(
            clock,
            (float) (tick - CourtClock.STOP),
            (float) (tick - CourtClock.RESUME),
            BACKDROP.aspect());
    }

    static boolean steel(Subject subject, double tick) {
        if (owner != subject || program == null || !available()) return false;
        bind(tick, 1);
        blades++;
        return true;
    }
}
