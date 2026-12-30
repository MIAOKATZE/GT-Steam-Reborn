// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.util.Random;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;

/** A single local frame for the passing front, suspended chips and the impact wave. No world particles. */
final class CourtFront {

    @Desugar
    private record Chip(double x, double z, double start, double life, double travel, double height, double scale) {}

    private static final Chip[] CHIPS = new Chip[83];
    private static final double[] SIN = new double[49], COS = new double[49];

    static {
        Random random = new Random(0x570946);
        for (int i = 0; i < CHIPS.length; i++) {
            double a = i * 2.39996;
            double h = random.nextDouble(), size = random.nextDouble();
            CHIPS[i] = new Chip(
                Math.sin(a),
                Math.cos(a),
                5.96 + 4.6 * random.nextDouble(),
                13 + 9 * random.nextDouble(),
                1.06 + 3.01 * random.nextDouble(),
                .32 + 3.61 * h * h,
                .044 + .142 * size * size);
        }
        for (int i = 0; i < SIN.length; i++) {
            SIN[i] = Math.sin(i * Math.PI / 24);
            COS[i] = Math.cos(i * Math.PI / 24);
        }
    }

    private CourtFront() {}

    static double flight(double tick) {
        return Math.min(tick - CourtClock.STOP, 0) + Math.max(tick - CourtClock.RESUME, 0);
    }

    static void ground(double tick, boolean distant) {
        double age = flight(tick);
        double time = tick < CourtClock.RESUME ? tick - CourtClock.STOP : age;
        Tessellator b = Tessellator.instance;
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(true);
        GL11.glDisable(GL11.GL_BLEND);
        if (age < 8) chips(b, age, distant);
        double p = time / (tick < CourtClock.RESUME ? 9 : 22);
        if (p < 0 || p >= 1) return;
        GL11.glDepthMask(false);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        b.startDrawingQuads();
        b.setBrightness(0xF000F0);
        double wave = p * (2 - p);
        ring(b, .34 + 16 * wave, .18 + wave * .24, (1 - p) * .7);
        if (!distant) ring(b, .18 + 13 * wave, .073, 1 - p);
        b.draw();
    }

    private static void chips(Tessellator b, double age, boolean distant) {
        b.startDrawing(GL11.GL_TRIANGLES);
        b.setBrightness(0xF000F0);
        double kick = Math.max(0, age);
        double fade = Math.min(1, (8 - kick) * .2);
        for (int i = 0; i < CHIPS.length; i += distant ? 4 : 1) {
            Chip c = CHIPS[i];
            double u = (age + c.start) / c.life;
            if (u <= 0 || u >= 1) continue;
            double arch = 4 * u * (1 - u);
            double radius = 1.14 + u * (2 - u) * c.travel + age * .52 + kick * (.23 + .09 * c.travel - .042 * kick);
            double x = c.x * radius, z = c.z * radius;
            double size = c.scale * arch * fade, y = .10 + arch * (c.height + kick * (.18 - .019 * kick));
            // Freeze the original orbital sample. At release the shard tumbles about its tangential axis.
            double spin = kick * (.41 + .11 * c.travel) * ((i & 1) == 0 ? 1 : -1);
            double along = kick == 0 ? size : size * Math.cos(spin);
            double lift = kick == 0 ? 0 : size * Math.sin(spin);
            double rx = along * c.x, rz = along * c.z;
            double sx = size * .48 * c.z, sz = -size * .48 * c.x;
            // Two asymmetric ridges close the thin broken edge. The larger faces point inward.
            for (int sign = -1; sign <= 1; sign += 2) {
                double ridge = .56 * along - sign * .57 * lift;
                double px = x + ridge * c.x, py = y + .56 * lift + sign * .57 * along, pz = z + ridge * c.z;
                b.setColorOpaque_I(sign > 0 ? 0xB1F3F6 : 0x27748B);
                b.addVertex(x - rx, y - lift, z - rz);
                b.addVertex(x + sx, y, z + sz);
                b.addVertex(px, py, pz);
                b.setColorOpaque_I(sign > 0 ? 0x416576 : i % 5 == 0 ? 0xD6AF7D : 0x1D304C);
                b.addVertex(x - sx, y, z - sz);
                b.addVertex(x - rx, y - lift, z - rz);
                b.addVertex(px, py, pz);
                b.setColorOpaque_I(sign > 0 ? 0x71BBC4 : 0x14243B);
                b.addVertex(x + sx, y, z + sz);
                b.addVertex(x + rx, y + lift, z + rz);
                b.addVertex(px, py, pz);
                b.setColorOpaque_I(sign > 0 ? 0xE0FAF4 : 0x355074);
                b.addVertex(x + rx, y + lift, z + rz);
                b.addVertex(x - sx, y, z - sz);
                b.addVertex(px, py, pz);
            }
        }
        b.draw();
    }

    private static void ring(Tessellator b, double radius, double width, double strength) {
        for (int i = 1; i < SIN.length; i++) {
            b.setColorRGBA_I(0xB5F9FF, (int) (226 * strength));
            b.addVertex(SIN[i - 1] * radius, .118, COS[i - 1] * radius);
            b.addVertex(SIN[i] * radius, .118, COS[i] * radius);
            b.setColorRGBA_I(0x579EA8, 0);
            b.addVertex(SIN[i] * (radius - width), .116, COS[i] * (radius - width));
            b.addVertex(SIN[i - 1] * (radius - width), .116, COS[i - 1] * (radius - width));
        }
    }

    /** A shader pack owns the scene. Keep its colours and details under a quiet peripheral shadow. */
    static void horizon(double tick) {
        double power = Math.min(1, Math.min((tick - CourtClock.STOP + 1) / 4, (115 - tick) / 7));
        if (power <= 0) return;
        FineRuneRenderer.unlit();
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glShadeModel(GL11.GL_SMOOTH);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        try {
            GL11.glLoadIdentity();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glLoadIdentity();
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            Tessellator b = Tessellator.instance;
            b.startDrawing(GL11.GL_TRIANGLE_FAN);
            b.setBrightness(0xF000F0);
            b.setColorRGBA_I(0x263847, (int) (power * 36));
            b.addVertex(0, 0, 0);
            b.setColorRGBA_I(0x071625, (int) (power * 165));
            for (int i = 0; i < SIN.length; i++) b.addVertex(1.45 * SIN[i], 1.45 * COS[i], 0);
            b.draw();
        } finally {
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
        }
    }
}
