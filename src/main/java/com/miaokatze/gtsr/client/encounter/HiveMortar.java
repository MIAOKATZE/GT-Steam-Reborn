// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.BossRigMotion.smooth;

import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.entity.RenderManager;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;

/** DC-08's split sac. One immediate batch in the existing translucent field pass, no particle entities. */
final class HiveMortar {

    private static final int ROOT = 0x174149, GREEN = 0x348F83, DEW = 0x98E4C4, WAX = 0xE39C42, GOLD = 0xFFDC83,
        PEARL = 0xFFF3C4;
    private static final int FULL = 768, LOW = 320;
    private static final double[] X = new double[24], Y = new double[24];
    private static final double[] R = { .08, .61, .94, 1, .73, .035 }, Z = { -1.21, -.83, -.24, .39, .83, 1.08 };

    static {
        for (int i = 0; i < X.length; i++) {
            X[i] = Math.cos(i * Math.PI / 12);
            Y[i] = Math.sin(i * Math.PI / 12);
        }
    }

    // Render-thread scratch. Coordinates are relative to the render origin before narrowing to the GL pipeline.
    private double x, y, z, dx, dz, rise, run, size, opacity, length, width, viewX, viewY, viewZ, dist;
    private int count;
    private boolean low;

    int draw(CombatGeometry g, int beat, double tick, boolean impact, boolean compact, int budget) {
        if (budget < LOW) return 0;
        boolean mother = beat == 0;
        int start = mother ? HiveClock.RELEASE : HiveClock.contact(HiveClock.SPORE, 0);
        double age = tick - start, elapsed = tick - HiveClock.contact(HiveClock.SPORE, beat);
        int duration = HiveClock.span(HiveClock.SPORE, beat, 1);
        if (age < (mother ? -3 : 0) || impact != (elapsed >= 0) || elapsed >= duration) return 0;
        double u = Math.max(0, HiveClock.flight(beat, tick));
        double span = Math.hypot(g.x - g.tx, g.z - g.tz);
        if (span < .01) return 0;
        dx = (g.x - g.tx) / span;
        dz = (g.z - g.tz) / span;
        // During the last three ticks of intake the launcher and the body retract together in HiveMotion.
        double seated = smooth((age + 3) / 3);
        double travel = impact ? span : span * u - .7625 * (1 - seated);
        x = g.tx + dx * travel - RenderManager.renderPosX;
        y = g.y + (impact ? .32 : HiveClock.height(beat, u)) - RenderManager.renderPosY;
        z = g.tz + dz * travel - RenderManager.renderPosZ;
        double ex = ActiveRenderInfo.objectX - x, ey = ActiveRenderInfo.objectY - y, ez = ActiveRenderInfo.objectZ - z;
        dist = Math.sqrt(ex * ex + ey * ey + ez * ez);
        if (dist < .55) return 0;
        low = compact || budget < FULL || dist > 42;
        size = impact ? g.radius * .25 : mother ? 1.26 : .82;
        opacity = impact ? .55 + .45 * smooth((dist - 2) / 3) : smooth((dist - size * 1.32) / 1.4) * seated;
        if (opacity <= 0) return 0;
        // Central difference is exact on the server's parabola. Keep the local right axis on the split line.
        double slope = impact ? 0 : (HiveClock.height(beat, u + .025) - HiveClock.height(beat, u - .025)) / .05;
        double magnitude = Math.hypot(span, slope);
        // On impact the same meridians turn outwards around the vertical axis.
        rise = impact ? 1 : slope / magnitude;
        run = impact ? 0 : span / magnitude;
        double ahead = ex * dx + ez * dz;
        viewX = (ex * dz - ez * dx) / dist;
        viewY = (ey * run - ahead * rise) / dist;
        viewZ = (ahead * run + ey * rise) / dist;
        count = 0;
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glBegin(GL11.GL_TRIANGLES);
        try {
            if (impact) {
                residue(elapsed, duration);
                if (elapsed < 10) rupture(elapsed, mother);
            } else fly(age, elapsed, mother);
        } finally {
            GL11.glEnd();
        }
        return count;
    }

    private void fly(double age, double elapsed, boolean mother) {
        double launch = 1 - smooth(Math.max(0, age) / 5);
        double compress = smooth((elapsed + 2) / 2);
        double pulse = Math.sin(age * .68) * .042;
        length = 1 + .23 * launch - .34 * compress + pulse;
        width = 1 - .13 * launch + .21 * compress - pulse * .55;
        if (mother) size *= .55 + .45 * smooth((age + 3) / 3);
        else size *= .52 + .48 * smooth(age / 3);
        // Each luminous kernel becomes one of the six flying sacs on impact.
        skin(false, mother);
        if (mother) {
            double split = .43 + .13 * compress;
            for (int i = 0; i < 24; i += 4) embryo(split * X[i], split * Y[i]);
        } else yolk(0, 0, .535, low ? 6 : 4);
        skin(true, mother);
        double wake = smooth(Math.max(0, age) / 3);
        for (int i = 0; i < 24; i += low ? 8 : 4) {
            double flex = .09 * Math.sin(.41 * age + i);
            double tip = .57 + .25 * launch + flex;
            // Reflexed lobes open at discharge, then cup the rear of the sac.
            rim(i, .8, -.42, -.23, ROOT, .89);
            rim(i, .8, -.42, .23, WAX, .85);
            rim(i, .83, -.91, .03, GREEN, .96);
            rim(i, .8, -.42, .23, PEARL, .86);
            rim(i, .83, -.91, .03, GREEN, .95);
            rim(i, tip, -1.39, .12, DEW, .35);
            if (!low) {
                rim(i, .8, -.42, -.23, GOLD, .86);
                rim(i, .83, -.91, .03, ROOT, .97);
                rim(i, tip, -1.39, .12, GREEN, .48);
            }
            if ((i & 7) == 0 && wake > 0) {
                rim(i, .55, -1.1, -.07, WAX, .78);
                rim(i, .55, -1.1, .07, DEW, .88);
                point(X[i] * .35, Y[i] * .35 - .21 * wake, -1.1 - wake * (1.45 + flex), DEW, 0);
            }
        }
        // Twin wakes peel away from the membrane.
        if (wake > 0) for (int side = -1; side <= 1; side += 2) {
            double y = .12 * Math.sin(age * .47);
            point(side * .61, y, -.73, GOLD, .94);
            point(side * .41, y + .12, -.82, PEARL, .8);
            point(side * .84, y - .12, -1.34 - wake * 2.09, WAX, 0);
        }
    }

    /** Double pyramids keep all six individual cores visible within the original vertex limit. */
    private void embryo(double center, double h) {
        int step = low ? 8 : 6;
        for (int i = 0; i < 24; i += step) {
            int j = (i + step) % 24;
            double ax = center + .24 * X[i], ay = h + .24 * Y[i];
            double bx = center + .24 * X[j], by = h + .24 * Y[j];
            point(center, h, -.62 * length, WAX, .98);
            point(ax, ay, .05, GOLD, .9);
            point(bx, by, .05, ROOT, .94);
            point(bx, by, .05, WAX, .92);
            point(ax, ay, .05, GOLD, .97);
            point(center, h, .67 * length, PEARL, 1);
        }
    }

    private void yolk(double center, double h, double r, int step) {
        for (int i = 0; i < 24; i += step) {
            int j = (i + step) % 24;
            double ax = center + r * X[i], ay = h + r * Y[i], bx = center + r * X[j], by = h + r * Y[j];
            point(center, h, -.66 * length, ROOT, .96);
            point(ax, ay, -.18, WAX, .93);
            point(bx, by, -.18, WAX, .93);
            point(ax, ay, -.18, WAX, .93);
            point(bx, by, -.18, WAX, .93);
            point(ax, ay, .33, GOLD, .96);
            point(ax, ay, .33, GOLD, .96);
            point(bx, by, -.18, WAX, .93);
            point(bx, by, .33, WAX, .93);
            point(center, h, .69 * length, PEARL, 1);
            point(ax, ay, .33, GOLD, .98);
            point(bx, by, .33, GOLD, .98);
        }
    }

    private void skin(boolean front, boolean mother) {
        int step = low ? mother ? 6 : 4 : 2;
        for (int i = 0; i < 24; i += step) {
            int j = (i + step) % 24, mid = i + step / 2;
            double sight = X[mid] * viewX + Y[mid] * viewY;
            for (int b = 1; b < R.length; b++) {
                double slope = (R[b] - R[b - 1]) / (Z[b] - Z[b - 1]);
                double facing = sight - viewZ * slope;
                if ((facing > 0) != front) continue;
                double gloss = Math.max(0, 1 - Math.abs(facing));
                int color = b <= 1 ? ROOT : b == 5 ? DEW : GREEN;
                double alpha = (front ? .22 : .45) + .31 * gloss * gloss;
                double a = R[b - 1], c = R[b], l = Z[b - 1], h = Z[b];
                rim(i, a, l, 0, ROOT, alpha);
                rim(j, a, l, 0, color, alpha);
                rim(i, c, h, 0, color, alpha);
                rim(j, a, l, 0, color, alpha);
                rim(i, c, h, 0, color, alpha);
                rim(j, c, h, 0, gloss > .67 ? DEW : GREEN, alpha);
                if (low || (i & 3) != 0 || b < 2 || b > 4) continue;
                // Narrow amber vessels follow each valve, splitting into two capillaries at the widest band.
                double wa = b == 2 ? .013 : .048, wc = b == 4 ? .009 : .048;
                rim(i, a, l, -wa, WAX, .84);
                rim(i, a, l, wa, GOLD, .91);
                rim(i, c, h, -wc, WAX, .85);
                rim(i, c, h, -wc, WAX, .85);
                rim(i, a, l, wa, GOLD, .91);
                rim(i, c, h, wc, PEARL, .94);
                if (b == 3) for (int side = -1; side <= 1; side += 2) {
                    rim(i, a, l, 0, WAX, .85);
                    rim(i, a + .013, l + .12, 0, GOLD, .83);
                    rim((i + 24 + side) % 24, c, h, 0, GOLD, .13);
                }
            }
        }
    }

    /** The wet rim and a second crop of motes last exactly as long as the server's entry hazard. */
    private void residue(double age, int duration) {
        width = length = 1;
        int step = low ? 3 : 2;
        double wet = .67 + .28 * Math.cos(age * .41);
        for (int i = 0; i < 24; i += step) {
            int j = (i + step) % 24;
            double h = -.12, r = 3.89;
            rim(i, r, h, 0, GOLD, .97);
            rim(j, r, h, 0, DEW, .93);
            rim(i, 3.25, h, 0, GREEN, .08);
            rim(i, 3.25, h, 0, GREEN, .08);
            rim(j, r, h, 0, DEW, .93);
            rim(j, 3.25, h, 0, GREEN, .08);
            if (low && i % 9 != 0) continue;
            double u = (i * .31 + age / 8) % 1, alpha = (1 - u) * wet;
            double spread = .53 + 2.44 * (.5 + .5 * X[(i * 5) % 24]) + .35 * u;
            double lift = .09 + u * (duration > 12 ? 1.64 : 1.07);
            rim(i, spread, lift, -.11, DEW, alpha);
            rim(i, spread, lift, .11, GOLD, alpha);
            rim(i, spread + .08, lift + .22, 0, PEARL, alpha);
            rim(i, spread, lift, -.11, DEW, alpha);
            rim(i, spread, lift, .11, GOLD, alpha);
            rim(i, spread - .36, lift - .65 * u, 0, GREEN, .04);
        }
    }

    private void rupture(double age, boolean mother) {
        // The first impact frame is already open. Keep the crests above the displaced paving at ticks 2–6.
        double life = (age + 1.3) / 11.3, open = 1 - (1 - life) * (1 - life) * (1 - life);
        double kick = 4 * life * (1 - life);
        opacity *= 1 - smooth((age - 4) / 6);
        width = length = 1;
        int step = low ? 4 : 2;
        for (int i = 0; i < 24; i += step) {
            int j = (i + step) % 24;
            // A single short pressure flash below the curled skin. Preserve the existing danger boundary.
            if (age < 5) {
                double r = .83 + 2.97 * open, a = 1 - age / 5;
                rim(i, .63 * r, .14, 0, GREEN, .04 * a);
                rim(j, .63 * r, .14, 0, GREEN, .04 * a);
                rim(i, r, .45, 0, PEARL, .96 * a);
                rim(i, r, .45, 0, PEARL, .96 * a);
                rim(j, .63 * r, .14, 0, GREEN, .04 * a);
                rim(j, r, .45, 0, GOLD, .88 * a);
            }
            if ((i & 3) == 0) {
                double split = mother ? Math.abs(X[i]) : .5 - .5 * Y[i];
                double r = .52 + open * (1.03 + .82 * split);
                double h = .52 * (1 - life) + kick * (2.29 - .87 * split);
                double tip = r + .43 + .91 * open;
                double curling = h * (1.11 - .78 * life);
                // The six flaps tear along the veins. Lift the sides first and curl the split edges back down.
                for (int side = -1; side <= 1; side += 2) {
                    double w = side * (.33 + .43 * open);
                    rim(i, r * .48, .1, .36 * w, ROOT, .28);
                    rim(i, r, h, 0, DEW, .95);
                    rim(i, r, h * .64, w, GREEN, .91);
                    rim(i, r, h * .64, w, GREEN, .91);
                    rim(i, r, h, 0, DEW, .95);
                    rim(i, tip, curling, w * .34, DEW, .49);
                    rim(i, r, h * .64, w, ROOT, .75);
                    rim(i, tip, curling, w * .34, DEW, .49);
                    rim(i, tip - .31, curling * .67, w * .89, GREEN, .62);
                }
                rim(i, r * .48, .09, 0, WAX, .41);
                rim(i, r, h, -.1, GOLD, .96);
                rim(i, r, h, .1, PEARL, 1);
                rim(i, r, h, -.1, GOLD, .96);
                rim(i, r, h, .1, PEARL, 1);
                rim(i, tip, curling, 0, GOLD, .72);
            }
            // Beads must have depth. A flat triangle disappears when a viewer looks across the jet.
            double r = .53 + life * (2.54 + .51 * X[i]);
            double h = .48 * (1 - life) + kick * (2.73 + .98 * X[(i * 5 + 1) % 24]);
            double w = .12 + .087 * (1 - life);
            double tail = h - (1 - 2 * life) * 1.26;
            for (int side = -1; side <= 1; side += 2) {
                rim(i, r - w, h, 0, DEW, .94);
                rim(i, r, h, side * w, WAX, 1);
                rim(i, r, h + 1.42 * w, 0, PEARL, 1);
                rim(i, r - w, h, 0, DEW, .94);
                rim(i, r, h, side * w, GOLD, .96);
                rim(i, r - .5, tail, 0, GREEN, .04);
                if (low) continue;
                rim(i, r + w, h, 0, GOLD, .97);
                rim(i, r, h, side * w, WAX, 1);
                rim(i, r, h + 1.42 * w, 0, PEARL, 1);
                rim(i, r + w, h, 0, GOLD, .97);
                rim(i, r, h, side * w, DEW, .81);
                rim(i, r - .5, tail, 0, GREEN, .04);
            }
        }
    }

    private void rim(int i, double r, double h, double tangent, int color, double alpha) {
        double a = X[i] * r - Y[i] * tangent, b = Y[i] * r + X[i] * tangent;
        point(a * width, b * width, h * length, color, alpha);
    }

    private void point(double a, double b, double c, int color, double alpha) {
        if (dist < 6) alpha *= smooth((dist - size * (a * viewX + b * viewY + c * viewZ) - .45) / .96);
        double ahead = run * c - rise * b;
        GL11.glColor4f(
            (color >> 16) / 255F,
            (color >> 8 & 255) / 255F,
            (color & 255) / 255F,
            (float) (opacity * alpha));
        GL11.glVertex3d(
            x + size * (dz * a + dx * ahead),
            y + size * (run * b + rise * c),
            z + size * (dz * ahead - dx * a));
        count++;
    }
}
