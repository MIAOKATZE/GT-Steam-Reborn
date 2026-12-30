// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;

import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL11;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

class EchoProjectileRendererTest {

    @Test
    void theBatchedGlyphCornersFollowTheOriginalOrbit() {
        Matrix4d frame = new Matrix4d();
        Vector3d actual = new Vector3d();
        for (double t : new double[] { 0, .75, 24.5, 121, 370.25, 821 }) {
            for (int i = 0; i < 4; i++) {
                float alpha = EchoProjectileRenderer.satellite(frame, t, i);
                assertEquals(.68F * (float) (.78 + .22 * Math.sin(t * .075 + i)), alpha);
                double angle = i * Math.PI / 2 + t * .011;
                double z = Math.toRadians(Math.sin(t * .025 + i) * 7);
                for (double x : new double[] { -.15, -.1, .1, .15 }) {
                    double h = Math.abs(x) == .15 ? .2 : .145;
                    for (double y : new double[] { -h, h }) {
                        frame.transformPosition(x, y, 0, actual);
                        double u = x * Math.cos(z) - y * Math.sin(z);
                        double v = y * Math.cos(z) + x * Math.sin(z);
                        assertEquals(.28 * Math.cos(angle) + u * Math.sin(angle), actual.x, 1E-10);
                        assertEquals(Math.sin(t * .07 + i * 1.7) * (.045 + .03 * .08) + v, actual.y, 1E-10);
                        assertEquals(.28 * Math.sin(angle) - u * Math.cos(angle), actual.z, 1E-10);
                    }
                }
            }
        }
    }

    @Test
    void projectileDrawsStayInModelViewWithoutAnOptionalRendererDependency() throws IOException {
        int required = GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT
            | GL11.GL_DEPTH_BUFFER_BIT
            | GL11.GL_TEXTURE_BIT
            | GL11.GL_COLOR_BUFFER_BIT
            | GL11.GL_LINE_BIT
            | GL11.GL_LIGHTING_BIT;
        assertEquals(required, EchoProjectileRenderer.STATE & required);
        ClassNode node = new ClassNode();
        try (InputStream in = getClass().getResourceAsStream("EchoProjectileRenderer.class")) {
            new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        boolean scoped = false;
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode op : method.instructions.toArray()) {
                if (!(op instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) op;
                assertFalse(call.owner.contains("/angelica/"));
                assertFalse(call.owner.endsWith("/GlScope"), "popping a lightmap matrix flushes the entity batch");
                assertFalse(
                    call.owner.endsWith("RuneRenderer") && call.name.equals("orbit"),
                    "the general orbit function opens six full texture scopes");
                if (call.owner.endsWith("/MatrixAttributeScope") && call.name.equals("close")) scoped = true;
            }
        }
        assertTrue(scoped);
    }
}
