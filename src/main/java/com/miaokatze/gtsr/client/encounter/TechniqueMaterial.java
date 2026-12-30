// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Programs belong to the resource generation, not an entity or dimension. Never replace a shader pack's program. */
@SideOnly(Side.CLIENT)
public enum TechniqueMaterial {

    GLASS("glass"),
    STEEL("steel"),
    FLOOR("floor"),
    RUIN("ruin"),
    COURT("court"),
    LIGHT("light");

    private final String path;
    private ShaderProgram program;
    private boolean failed;
    private int clock, origin, motif, accent, atlas, lightmap, fog, uses;

    TechniqueMaterial(String name) {
        path = "shaders/echo/" + name;
    }

    private static boolean available() {
        return GLContext.getCapabilities().OpenGL21
            && !SingularityShaderCompat.isShaderPackInUse(GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM))
            && !SingularityShaderCompat.isRenderingShadowPass();
    }

    private void link() {
        program = new ShaderProgram("gtsr", path + ".vert", path + ".frag");
        if (program.getProgram() == 0) throw new IllegalStateException("Incomplete technique shader");
        // Resolve every required uniform. GTNHLib may also link a single-stage shader.
        if (this == RUIN) {
            atlas = program.getUniformLocation("atlas");
            lightmap = program.getUniformLocation("lightmap");
            fog = program.getUniformLocation("fogEnabled");
            return;
        }
        clock = program.getUniformLocation("clock");
        if (this == LIGHT) atlas = program.getUniformLocation("profileTex");
        if (this == FLOOR) {
            origin = program.getUniformLocation("origin");
            motif = program.getUniformLocation("motif");
            accent = program.getUniformLocation("accent");
        }
    }

    private boolean begin() {
        if (failed || !available()) return false;
        if (program == null) link();
        program.use();
        uses++;
        return true;
    }

    public boolean bind(double tick, double strength) {
        try {
            if (!begin()) return false;
            GL20.glUniform2f(clock, (float) tick, (float) strength);
            if (this == LIGHT) GL20.glUniform1i(atlas, 0);
            return true;
        } catch (RuntimeException | LinkageError error) {
            return fallback(error);
        }
    }

    public static boolean floor(int style, int color, double x, double z, double age, int duration) {
        try {
            if (!FLOOR.bind(age / 20, Math.min(1, age / Math.max(1, duration)))) return false;
            GL20.glUniform2f(FLOOR.origin, (float) x, (float) z);
            GL20.glUniform1i(FLOOR.motif, style);
            GL20.glUniform3f(FLOOR.accent, (color >> 16) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F);
            return true;
        } catch (RuntimeException | LinkageError error) {
            return FLOOR.fallback(error);
        }
    }

    public static boolean blocks() {
        try {
            if (OpenGlHelper.lightmapTexUnit != GL13.GL_TEXTURE1 || !RUIN.begin()) return false;
            GL20.glUniform1i(RUIN.atlas, 0);
            GL20.glUniform1i(RUIN.lightmap, 1);
            GL20.glUniform1f(RUIN.fog, GL11.glIsEnabled(GL11.GL_FOG) ? 1 : 0);
            return true;
        } catch (RuntimeException | LinkageError error) {
            return RUIN.fallback(error);
        }
    }

    boolean owns(int id) {
        return id != 0 && program != null && id == program.getProgram();
    }

    public int uses() {
        return uses;
    }

    private boolean fallback(Throwable error) {
        if (program != null && program.getProgram() != 0
            && GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) == program.getProgram()) ShaderProgram.unbind();
        close();
        failed = true;
        GTSteamReborn.LOG.warn("Using native rendering for " + path + " until resource reload", error);
        return false;
    }

    private void close() {
        if (program != null) program.close();
        program = null;
        failed = false;
        uses = 0;
    }

    /** Link during the loading screen. If the context is busy, defer to the first eligible pass. */
    public static void reload() {
        if (!Minecraft.getMinecraft()
            .func_152345_ab()) return;
        TechniqueLight.release();
        WorldRadiance.release();
        for (TechniqueMaterial material : values()) material.close();
        if (!available()) return;
        WorldRadiance.warm();
        for (TechniqueMaterial material : values()) {
            try {
                material.link();
            } catch (RuntimeException | LinkageError error) {
                material.fallback(error);
            }
        }
    }
}
