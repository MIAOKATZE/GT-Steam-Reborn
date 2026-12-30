// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.singularity;

import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import com.google.common.io.ByteStreams;
import com.miaokatze.gtsr.common.blocks.SingularityVisual.Color;

final class SingularityProgram {

    private final int id;
    private final Map<String, Integer> uniforms = new HashMap<>();

    SingularityProgram(IResourceManager resources, String name) throws IOException {
        int vertex = 0, fragment = 0, program = 0;
        try {
            vertex = compile(resources, name + ".vert", GL20.GL_VERTEX_SHADER);
            fragment = compile(resources, name + ".frag", GL20.GL_FRAGMENT_SHADER);
            program = GL20.glCreateProgram();
            GL20.glAttachShader(program, vertex);
            GL20.glAttachShader(program, fragment);
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE)
                throw new IOException(name + ": " + GL20.glGetProgramInfoLog(program, 8192));
            id = program;
        } catch (IOException | RuntimeException failure) {
            if (program != 0) GL20.glDeleteProgram(program);
            throw failure;
        } finally {
            if (vertex != 0) GL20.glDeleteShader(vertex);
            if (fragment != 0) GL20.glDeleteShader(fragment);
        }
    }

    private static int compile(IResourceManager resources, String path, int type) throws IOException {
        String source;
        try (InputStream stream = resources.getResource(new ResourceLocation("gtsr", "shaders/singularity/" + path))
            .getInputStream()) {
            source = new String(ByteStreams.toByteArray(stream), StandardCharsets.UTF_8);
        }
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) != GL11.GL_FALSE) return shader;
        String log = GL20.glGetShaderInfoLog(shader, 8192);
        GL20.glDeleteShader(shader);
        throw new IOException(path + ": " + log);
    }

    void use() {
        GL20.glUseProgram(id);
    }

    void dispose() {
        GL20.glDeleteProgram(id);
    }

    private int uniform(String name) {
        Integer location = uniforms.get(name);
        if (location == null) {
            location = GL20.glGetUniformLocation(id, name);
            uniforms.put(name, location);
        }
        return location;
    }

    void integer(String name, int value) {
        GL20.glUniform1i(uniform(name), value);
    }

    void number(String name, double value) {
        GL20.glUniform1f(uniform(name), (float) value);
    }

    void pair(String name, float x, float y) {
        GL20.glUniform2f(uniform(name), x, y);
    }

    void point(String name, double x, double y, double z) {
        GL20.glUniform3f(uniform(name), (float) x, (float) y, (float) z);
    }

    void color(String name, Color value) {
        point(name, value.red(), value.green(), value.blue());
    }

    void transform(FloatBuffer matrix) {
        GL20.glUniformMatrix4(uniform("vp"), false, matrix);
    }
}
