// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;
import com.miaokatze.gtsr.main.GTSteamReborn;

/** A depth-tested lens at the muzzle, in the particle basis. Only the small visible quad runs GLSL. */
final class ChargeShader {

    private ShaderProgram program;
    private int age, strength, critical;
    private boolean failed;

    void reset() {
        if (program != null) program.close();
        program = null;
        failed = false;
    }

    boolean draw(double radius, double seconds, float power, boolean dense) {
        if (failed || !GLContext.getCapabilities().OpenGL21
            || SingularityShaderCompat.isShaderPackInUse(GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM))
            || SingularityShaderCompat.isRenderingShadowPass()) return false;
        try {
            if (program == null) {
                program = new ShaderProgram("gtsr", "shaders/weapons/charge.vert", "shaders/weapons/charge.frag");
                if (program.getProgram() == 0) throw new IllegalStateException("Cannot link 1017 shaders");
                age = program.getUniformLocation("age");
                strength = program.getUniformLocation("strength");
                critical = program.getUniformLocation("critical");
            }
            program.use();
            GL20.glUniform1f(age, (float) seconds);
            GL20.glUniform1f(strength, power);
            GL20.glUniform1f(critical, dense ? 1 : 0);
        } catch (RuntimeException | LinkageError error) {
            ShaderProgram.unbind();
            reset();
            failed = true;
            GTSteamReborn.LOG.warn("Using geometric 1017 charge until resource reload", error);
            return false;
        }
        try {
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            Tessellator t = Tessellator.instance;
            t.startDrawingQuads();
            for (int i = 0; i < 4; i++) {
                int u = i == 1 || i == 2 ? 1 : 0, v = i >= 2 ? 1 : 0;
                double x = radius * (2 * u - 1), y = radius * (2 * v - 1);
                t.addVertexWithUV(
                    x * ActiveRenderInfo.rotationX + y * ActiveRenderInfo.rotationYZ,
                    y * ActiveRenderInfo.rotationXZ,
                    x * ActiveRenderInfo.rotationZ + y * ActiveRenderInfo.rotationXY,
                    u,
                    v);
            }
            t.draw();
            return true;
        } finally {
            ShaderProgram.unbind();
        }
    }
}
