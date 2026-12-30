// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Shear the distant world only. The normal depth test protects nearby players and their field of view. */
@SideOnly(Side.CLIENT)
public final class CourtRift {

    private static final CourtBackdrop BACKDROP = new CourtBackdrop();
    private static ShaderProgram program;
    private static boolean failed, copied;
    private static int scene, clock;

    private CourtRift() {}

    static void nextFrame() {
        if (!copied) BACKDROP.clear();
        copied = false;
    }

    static void reload() {
        BACKDROP.clear();
        copied = failed = false;
        if (program != null) program.close();
        program = null;
    }

    private static void link() {
        try {
            program = new ShaderProgram("gtsr", "shaders/echo/rift.vert", "shaders/echo/rift.frag");
            if (program.getProgram() == 0) throw new IllegalStateException("Incomplete rift shader");
            clock = program.getUniformLocation("clock");
            scene = program.getUniformLocation("scene");
            program.use();
            try {
                for (int i = 0; i < 3; ++i) {
                    CourtClock.Area cut = CourtClock
                        .area(CourtClock.RIFT, CourtClock.firstZone(CourtClock.RIFT, 2) + i);
                    int slot = program.getUniformLocation("cuts[" + i + "]");
                    GL20.glUniform4f(slot, (float) cut.x, (float) cut.z, (float) cut.sin, (float) cut.cos);
                }
            } finally {
                ShaderProgram.unbind();
            }
        } catch (RuntimeException | LinkageError failure) {
            reload();
            failed = true;
            GTSteamReborn.LOG.warn("Using world geometry for the rift until resource reload", failure);
        }
    }

    /** Called in the locked attack frame before the ground marks. No HUD, hand or aim displacement. */
    public static boolean draw(double tick, double strength) {
        if (strength < .001 || failed
            || copied
            || Minecraft.getMinecraft().gameSettings.anaglyph
            || !GLContext.getCapabilities().OpenGL21
            || GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) != 0
            || SingularityShaderCompat.isRenderingShadowPass()
            || SingularityShaderCompat.isShaderPackInUse(0)) return false;
        if (program == null) link();
        if (program == null) return false;
        try (GlScope ignored = new GlScope()) {
            BACKDROP.currentSize();
            if (!BACKDROP.capture()) return false;
            copied = true;
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glColorMask(true, true, true, false);
            program.use();
            try {
                GL20.glUniform1i(scene, 0);
                GL20.glUniform3f(clock, (float) tick, (float) strength, BACKDROP.aspect());
                CourtBackdrop.screen();
            } finally {
                ShaderProgram.unbind();
            }
        }
        return true;
    }
}
