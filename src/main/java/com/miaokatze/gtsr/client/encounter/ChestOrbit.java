// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.renderer.Tessellator;

/** The three interrupted light rails and the original twelve signs share one clock and release point. */
public final class ChestOrbit {

    public static final int SIGNS = 12;
    private static final int STEPS = 48;
    private static final double COS = Math.cos(Math.PI * 2 / STEPS), SIN = Math.sin(Math.PI * 2 / STEPS);

    private ChestOrbit() {}

    public static int rails(double distanceSq) {
        return distanceSq < 12 * 12 ? 3 : distanceSq < 18 * 18 ? 1 : 0;
    }

    public static double opacity(double phase, double distanceSq) {
        return SealGlyphs.clamp((24 * 24 - distanceSq) / (24 * 24 - 16 * 16)) * SealGlyphs.clamp((1 - phase) / .21);
    }

    public static double charge(int slot, double wake) {
        return smooth((SIGNS + 2) * wake - slot, 3);
    }

    /** Locked rings turn against the released orbit. Reverse over the observed 24-tick ignition. */
    public static double turn(double time, double speed, double wake) {
        if (wake <= 0) return -time * speed;
        if (wake >= 1) return time * speed;
        double start = time - wake * 24;
        double offset = Math.IEEEremainder(2 * start * speed, 2 * Math.PI);
        return -time * speed + (offset + 48 * wake * speed) * smooth(wake, 1);
    }

    public static int gap(int remaining, int total) {
        if (total <= 0 || remaining >= total) return 0;
        return 4 + (int) Math.round(20 * (1 - Math.max(0, remaining) / (double) total));
    }

    private static double smooth(double value, double duration) {
        double t = SealGlyphs.clamp(value / duration);
        return t * t * (3 - 2 * t);
    }

    public static double radius(double phase) {
        return .82 - .54 * smooth(phase, .70) + 1.16 * smooth(phase - .70, .30);
    }

    private static double height(double phase) {
        return .60 + .53 * smooth(phase - .12, .51);
    }

    /** Incremental rotation avoids trigonometry per strip vertex. The moving head leaves a pair of tapered tails. */
    static void drawRails(double time, double phase, double wake, int layers, double alpha, int gap) {
        Tessellator t = Tessellator.instance;
        double pull = smooth(phase, .70), burst = smooth(phase - .70, .30);
        double radius = radius(phase), y = height(phase);
        double yaw = -.53 + .23 * Math.sin(time * .009) + .48 * pull;
        int color = phase > 0 && phase < .7 ? 0xFFC362 : wake < .5 ? 0xFF513F : 0x63F5C2;
        double rotation = turn(time, .014, wake) + 3.8 * pull + burst;
        for (int layer = 0; layer < layers; layer++) {
            double tilt = (layer == 0 ? .086 : layer == 1 ? .98 : -.91) * (1 - .71 * pull + .46 * burst);
            double pitch = Math.sin(tilt), horizontal = Math.cos(tilt);
            double heading = layer == 0 ? 0 : yaw;
            double right = Math.cos(heading), forward = Math.sin(heading);
            double angle = rotation * (layer == 1 ? -1 : 1) + layer * 1.7;
            double x = Math.sin(angle), z = -Math.cos(angle);
            double r = radius + layer * .046 * (1 - pull);
            double glow = alpha * (layer == 0 ? .81 : .67);
            for (int i = 0; i < STEPS; i++) {
                double nx = x * COS - z * SIN, nz = z * COS + x * SIN;
                int mark = i % 12;
                if (i >= gap && mark < (phase > 0 ? 10 : wake < .5 ? 11 : 8)) {
                    double width = (mark == 0 ? .013 : mark == 1 ? .010 : .0075) * (1 + burst);
                    double ax = x * right - z * horizontal * forward, az = x * forward + z * horizontal * right;
                    double bx = nx * right - nz * horizontal * forward, bz = nx * forward + nz * horizontal * right;
                    SealGlyphs.tint(color, glow * (mark < 2 ? 1 : .71));
                    strip(t, ax, z * pitch, az, bx, nz * pitch, bz, y, r, width);
                    if (layers > 1) {
                        SealGlyphs.tint(color, glow * (mark < 3 ? .29 : .14));
                        strip(t, ax, z * pitch, az, bx, nz * pitch, bz, y, r, width * 3.4);
                    }
                    if (mark == 0) {
                        double px = r * ax, py = y + r * z * pitch, pz = r * az;
                        SealGlyphs.tint(0xFFF5C9, alpha);
                        t.addVertex(px - .017, py, pz);
                        t.addVertex(px, py + .033, pz + .012);
                        t.addVertex(px + .017, py, pz);
                        t.addVertex(px, py - .033, pz - .012);
                    }
                }
                x = nx;
                z = nz;
            }
        }
    }

    private static void strip(Tessellator t, double x, double h1, double z, double nx, double h2, double nz, double y,
        double r, double width) {
        double inner = r - width, outer = r + width, h = width * .46;
        t.addVertex(inner * x, y + inner * h1 - h, inner * z);
        t.addVertex(outer * x, y + outer * h1 + h, outer * z);
        t.addVertex(outer * nx, y + outer * h2 + h, outer * nz);
        t.addVertex(inner * nx, y + inner * h2 - h, inner * nz);
    }

    static void drawSigns(double time, double phase, double wake, double distanceSq, double alpha, int gap) {
        double pull = smooth(phase, .70), burst = smooth(phase - .70, .30);
        double radius = radius(phase), y = height(phase);
        double angle = turn(time, .011, wake) + 2.92 * pull + 1.1 * burst;
        double size = 1 - .49 * pull + .50 * burst;
        for (int i = 0; i < SIGNS; i++) {
            double a = angle + i * Math.PI * 2 / SIGNS;
            double s = Math.sin(a), c = Math.cos(a);
            // Rise above the clasp when passing through the front of the chest.
            double front = smooth(c - .52, .48) * (1 - pull);
            double bob = .094 * Math.sin(time * .047 + i * 1.7);
            double cy = y + bob * (1 - pull) * (1 - front) + .42 * front + burst * (i % 3 - 1) * .30;
            double roll = .16 * Math.sin(time * .028 + i) + burst * (i % 2 == 0 ? 1.7 : -1.7);
            double progress = charge(i, wake);
            double flare = 4 * progress * (1 - progress);
            double pulse = .91 + .09 * Math.cos(time * .073 - i * Math.PI / 6);
            double light = alpha * (pulse + flare * .48) * (1 - .19 * front);
            int color = phase > 0 && phase < .70 ? 0xFFBD58 : progress < .5 ? 0xFF6457 : 0x7DFFE1;
            boolean released = i * STEPS / SIGNS < gap;
            if (released) light *= .31;
            double scale = size * (1 + .21 * flare - .10 * front) * (released ? .54 : 1);
            double rx = Math.cos(roll) * scale, ry = Math.sin(roll) * scale;
            if (distanceSq < 12 * 12) {
                SealGlyphs.tint(color, light * .21);
                glyph(i, s, c, radius, cy, rx * 1.14, ry * 1.14);
            }
            SealGlyphs.tint(flare > .60 ? 0xFFF8BF : color, light);
            glyph(i, s, c, radius, cy, rx, ry);
        }
    }

    private static void glyph(int i, double s, double c, double radius, double y, double rx, double ry) {
        Tessellator t = Tessellator.instance;
        double u = (i & 7) / 8D, x = s * radius, z = -c * radius;
        double l = .168 * rx - .224 * ry, r = .168 * rx + .224 * ry;
        double low = .224 * rx + .168 * ry, high = .224 * rx - .168 * ry;
        t.addVertexWithUV(x + c * r, y - high, z + s * r, u, 1);
        t.addVertexWithUV(x - c * l, y - low, z - s * l, u + .125, 1);
        t.addVertexWithUV(x - c * r, y + high, z - s * r, u + .125, 0);
        t.addVertexWithUV(x + c * l, y + low, z + s * l, u, 0);
    }
}
