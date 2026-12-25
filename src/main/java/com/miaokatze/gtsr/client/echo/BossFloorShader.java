// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.client.echo.BossFieldMesh.Style;
import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;
import com.miaokatze.gtsr.main.GTSteamReborn;

/** Optional material for the existing warning fill. Never displace a program owned by another renderer. */
final class BossFloorShader {

    private ShaderProgram program;
    private int origin, clock, motif, accent;
    private boolean failed;

    boolean bind(Style style, double x, double z, double age, int duration) {
        if (failed || !GLContext.getCapabilities().OpenGL21
            || SingularityShaderCompat.isShaderPackInUse(GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM))
            || SingularityShaderCompat.isRenderingShadowPass()) return false;
        try {
            if (program == null) {
                program = new ShaderProgram("gtsr", "shaders/echo/floor.vert", "shaders/echo/floor.frag");
                if (program.getProgram() == 0) throw new IllegalStateException("Cannot link echo floor shaders");
                // Require uniforms from both stages, since GTNHLib can also link a single-stage program.
                origin = program.getUniformLocation("origin");
                clock = program.getUniformLocation("clock");
                motif = program.getUniformLocation("motif");
                accent = program.getUniformLocation("accent");
            }
            program.use();
            GL20.glUniform2f(origin, (float) x, (float) z);
            GL20.glUniform2f(clock, (float) (age / 20), (float) Math.min(1, age / Math.max(1, duration)));
            GL20.glUniform1i(motif, style.ordinal());
            GL20.glUniform3f(
                accent,
                (style.light >> 16) / 255F,
                (style.light >> 8 & 255) / 255F,
                (style.light & 255) / 255F);
            return true;
        } catch (RuntimeException | LinkageError error) {
            unbind();
            reset();
            failed = true;
            GTSteamReborn.LOG.warn("Using plain boss warnings until resource reload", error);
            return false;
        }
    }

    void unbind() {
        // GL_CURRENT_PROGRAM was zero at entry. GlScope covers the fixed pipeline but not GLSL.
        ShaderProgram.unbind();
    }

    void reset() {
        if (program != null) program.close();
        program = null;
        failed = false;
    }
}
