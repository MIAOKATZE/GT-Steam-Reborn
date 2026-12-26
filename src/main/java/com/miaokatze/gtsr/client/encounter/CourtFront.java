// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
        b.startDrawing(GL11.GL_TRIANGLES);
        b.setBrightness(0xF000F0);
        for (int i = 0; i < CHIPS.length; i += distant ? 4 : 1) {
            Chip c = CHIPS[i];
            double u = (age + c.start) / c.life;
            if (u <= 0 || u >= 1) continue;
            double arch = 4 * u * (1 - u);
            double radius = 1.14 + u * (2 - u) * c.travel + age * .52;
            double x = c.x * radius, z = c.z * radius;
            double size = c.scale * arch, y = .10 + arch * (c.height + .06 * age);
            double rx = size * c.x, rz = size * c.z;
            for (int sign = -1; sign <= 1; sign += 2) {
                b.setColorOpaque_I(sign > 0 ? 0xB1F3F6 : 0x27748B);
                b.addVertex(x - rx, y + .14 * size, z - rz);
                b.addVertex(x + rz * .48, y, z - rx * .48);
                b.addVertex(x + rx, y + sign * .57 * size, z + rz);
                b.setColorOpaque_I(sign > 0 ? 0x416576 : 0xD6AF7D);
                b.addVertex(x - rx, y + .14 * size, z - rz);
                b.addVertex(x - rz * .48, y + .18 * size, z + rx * .48);
                b.addVertex(x + rx, y + sign * .57 * size, z + rz);
            }
        }
        b.draw();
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

    /** Affect the 3D view before the hand and HUD. Never copy or replace the scene framebuffer. */
    static void horizon(double tick) {
        double power = Math.min(1, Math.min((tick - CourtClock.STOP) / 3, (121 - tick) / 12));
        if (power <= 0) return;
        double delta = Math.max(0, tick - CourtClock.RESUME);
        double shine = tick < CourtClock.RESUME ? .42 * Math.max(0, 1 - (tick - CourtClock.STOP) / 7)
            : Math.max(0, 1 - delta / 4);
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
            b.setColorRGBA_I(shine > 0 ? 0xC4FAFF : 0x164E5F, (int) (power * 84 + 68 * shine));
            b.addVertex(0, 0, 0);
            b.setColorRGBA_I(shine > 0 ? 0x4995B0 : 0x011D2B, (int) (power * 189));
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
