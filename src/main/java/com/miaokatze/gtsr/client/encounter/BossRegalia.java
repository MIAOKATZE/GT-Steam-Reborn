// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.renderer.Tessellator;

import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;

/** Cut stones, bezels and furnace louvers in author space. Batched using this frame's actual joint matrices. */
final class BossRegalia {

    private static final int BRASS = 0xffac3f, JADE = 0x70ffd1, PEARL = 0xfff6ce, ICE = 0x85dfff, RUBY = 0xff415a;
    private static final Stone[] FOUNDRY = foundry(), HIVE = hive(), KING = king(), EYE = eye(), COURT = court();

    private static Stone[] foundry() {
        List<Stone> stones = new ArrayList<>();
        for (int sign = -1; sign <= 1; sign += 2) {
            String side = sign > 0 ? "_l" : "_r";
            for (int i = -1; i <= 1; i++) stones.add(
                new Stone(
                    "shoulder" + side,
                    sign * (4.48 + i * .54),
                    11.76 + i * .16,
                    -2.69,
                    .24,
                    .73,
                    .21,
                    sign * .27,
                    0,
                    i == 0 ? PEARL : BRASS,
                    true));
            stones.add(new Stone("forearm" + side, sign * 4.99, 6.79, -2.48, .86, .49, .32, 0, 0, 0xff6424, false));
        }
        return stones.toArray(new Stone[0]);
    }

    private static Stone[] hive() {
        List<Stone> stones = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            double a = (i - 1) * Math.PI / 3;
            for (int j = 0; j < 2; j++) {
                double r = 6.43 - j * .65;
                stones.add(
                    new Stone(
                        "crown_" + i,
                        r * Math.cos(a),
                        15.93 - 1.34 * j,
                        r * Math.sin(a),
                        .54 - j * .18,
                        .86 - j * .31,
                        .48,
                        0,
                        a + Math.PI / 2,
                        j == 0 ? JADE : 0xd9fc70,
                        false));
            }
        }
        return stones.toArray(new Stone[0]);
    }

    private static Stone[] king() {
        List<Stone> stones = new ArrayList<>();
        for (int i = -3; i <= 3; i++) stones.add(
            new Stone(
                "crown_" + (3 + i),
                i * .45,
                11.49 - .19 * Math.abs(i),
                -.93,
                .21,
                .48,
                .17,
                0,
                0,
                i == 0 ? RUBY : BRASS,
                false));
        for (int sign = -1; sign <= 1; sign += 2) {
            for (int i = 0; i < 3; i++) stones.add(
                new Stone(
                    "shoulder_" + sign + "_" + i,
                    sign * (2.04 + i * .54),
                    7.84 - i * .4,
                    -1.52,
                    .27,
                    .42,
                    .18,
                    sign * .45,
                    0,
                    i == 1 ? RUBY : PEARL,
                    false));
        }
        return stones.toArray(new Stone[0]);
    }

    private static Stone[] eye() {
        List<Stone> stones = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI / 12;
            boolean hour = i % 3 == 0;
            stones.add(
                new Stone(
                    "aperture",
                    14.68 * Math.sin(a),
                    20 + 14.68 * Math.cos(a),
                    -9.09,
                    hour ? .92 : .57,
                    hour ? 1.36 : .72,
                    .66,
                    a,
                    0,
                    hour ? RUBY : ICE,
                    false));
        }
        double[][] shell = { { 9.41, 44.6, -8.37 }, { -24.8, 14.32, -9.25 }, { 1.7, -6.4, -13.84 },
            { 25.4, 14.16, -13.3 } };
        for (int i = 0; i < shell.length; i++) {
            double[] p = shell[i];
            stones.add(
                new Stone(
                    "cognition_0_mass_" + i,
                    p[0],
                    p[1],
                    p[2],
                    .94,
                    1.82,
                    .94,
                    Math.atan2(p[0], p[1] - 20),
                    0,
                    PEARL,
                    false));
        }
        return stones.toArray(new Stone[0]);
    }

    private static Stone[] court() {
        List<Stone> stones = new ArrayList<>();
        // Keep the shared centre hollow and the three weapon sockets clear.
        seal(stones, "meridian_stratum_0", 20.89, 20.82, 6.81, BRASS);
        seal(stones, "meridian_stratum_1", -9.77, 40.95, -4.35, BRASS);
        seal(stones, "horizon_stratum_0", 20.63, 30.48, 6.67, ICE);
        seal(stones, "horizon_stratum_1", -21.33, 14.67, 7.36, ICE);
        seal(stones, "fold_axis_stratum_0", 6.85, 37.21, -9.79, 0xd09fff);
        seal(stones, "fold_axis_stratum_2", -7.68, 3.83, -5.6, 0xd09fff);
        return stones.toArray(new Stone[0]);
    }

    private static void seal(List<Stone> stones, String joint, double x, double y, double z, int color) {
        double a = Math.atan2(x, y - 22);
        for (int i = -2; i <= 2; i++) {
            double u = i * 1.15, v = .82 - .28 * Math.abs(i);
            stones.add(
                new Stone(
                    joint,
                    x + Math.cos(a) * u + Math.sin(a) * v,
                    y - Math.sin(a) * u + Math.cos(a) * v,
                    z - .52,
                    .85 - .16 * Math.abs(i),
                    1.18 + v,
                    1.02,
                    a + .12 * i,
                    0,
                    i == 0 ? PEARL : color,
                    false));
        }
    }

    static Stone[] stones(String code) {
        return switch (code) {
            case "dc-02" -> FOUNDRY;
            case "dc-08" -> HIVE;
            case "dc-10" -> KING;
            case "do-02" -> EYE;
            case "do-01" -> COURT;
            default -> null;
        };
    }

    static void draw(String code, BossPose pose, float alpha) {
        Stone[] stones = stones(code);
        if (stones == null || SingularityShaderCompat.isRenderingShadowPass()) return;
        // Last pass within RigAsset's GlScope. Sleeping metal inherits the scene lightmap, never fullbright.
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        float glow = pose.ornamentLight();
        if (glow > 0) t.setBrightness(0xf000f0);
        for (Stone stone : stones) {
            Matrix4d m = pose.observerJoint(stone.joint);
            if (m == null) continue;
            float coverage = alpha * pose.opacity(stone.joint);
            if (coverage <= 0) continue;
            stone.draw(t, m, coverage, glow);
        }
        t.draw();
        if (glow <= 0) return;
        // Only the brighter face catches light. A single atlas pass, with no particle or world-light lifetime.
        GL11.glDepthMask(false);
        try (TechniqueLight light = TechniqueLight.begin(0)) {
            for (Stone stone : stones) {
                Vector3d tip = pose.socket(stone.joint, stone.points[8]);
                if (tip == null) continue;
                // Follow the existing pressure, brood and ring channels.
                double power = Math.min(1, pose.radiance(code, stone.joint));
                stone.shine(light, tip, alpha * glow * pose.opacity(stone.joint) * (.22 + .68 * power));
            }
        }
    }

    static final class Stone {

        final String joint;
        private final Vector3d[] points = new Vector3d[10];
        private final int color;
        private final double radius;

        Stone(String joint, double x, double y, double z, double width, double height, double depth, double roll,
            double yaw, int color, boolean louver) {
            this.joint = joint;
            this.color = color;
            radius = Math.sqrt(width * height) * 1.92;
            for (int i = 0; i < 8; i++) {
                double a = (i + (louver ? .5 : 0)) * Math.PI / 2;
                double r = (louver ? Math.sqrt(2) : 1) * (i < 4 ? 1 : .74);
                points[i] = new Vector3d(r * width * Math.sin(a), r * height * Math.cos(a), i < 4 ? 0 : -depth * .36)
                    .rotateZ(-roll)
                    .rotateY(-yaw)
                    .add(x, y, z);
            }
            points[8] = new Vector3d(0, 0, -depth).rotateY(-yaw)
                .add(x, y, z);
            points[9] = new Vector3d(0, 0, depth).rotateY(-yaw)
                .add(x, y, z);
        }

        void shine(TechniqueLight light, Vector3d p, double power) {
            light.beam(
                TechniqueLight.SPORE,
                color,
                power,
                p.x,
                p.y - radius,
                p.z,
                p.x,
                p.y + radius,
                p.z,
                radius,
                radius);
        }

        void draw(Tessellator t, Matrix4d m, float coverage, float glow) {
            for (int i = 0; i < 4; i++) {
                int next = (i + 1) % 4;
                float light = i == 0 ? 1 : i == 1 ? .52F : i == 2 ? .73F : .92F;
                t.setColorRGBA_F(.43F * light, .34F * light, .25F * light, coverage);
                face(t, m, i, next, next + 4, i + 4);
                face(t, m, next, i, 9, 9);
                float k = glow * light / 255;
                float dark = (1 - glow) * .105F * light;
                t.setColorRGBA_F(
                    dark + (color >> 16) * k,
                    dark + (color >> 8 & 255) * k,
                    dark + (color & 255) * k,
                    coverage);
                face(t, m, i + 4, next + 4, 8, 8);
            }
        }

        private void face(Tessellator t, Matrix4d m, int a, int b, int c, int d) {
            vertex(t, m, points[a]);
            vertex(t, m, points[b]);
            vertex(t, m, points[c]);
            vertex(t, m, points[d]);
        }

        private static void vertex(Tessellator t, Matrix4d m, Vector3d p) {
            t.addVertex(
                m.m00() * p.x + m.m10() * p.y + m.m20() * p.z + m.m30(),
                m.m01() * p.x + m.m11() * p.y + m.m21() * p.z + m.m31(),
                m.m02() * p.x + m.m12() * p.y + m.m22() * p.z + m.m32());
        }
    }
}
