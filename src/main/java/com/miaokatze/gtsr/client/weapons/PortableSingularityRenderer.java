// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import static com.miaokatze.gtsr.client.weapons.FieldMesh.TAU;
import static com.miaokatze.gtsr.client.weapons.FieldMesh.clamp;

import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.common.weapons.EntityWeaponSingularity;

/** A warped accretion disk, a light-absorbing center and the narrow photon ring in front of it. */
final class PortableSingularityRenderer extends Render {

    static int color(boolean critical) {
        return critical ? 0xAC47FF : 0x71CFFF;
    }

    @Override
    public void doRender(Entity entity, double x, double y, double z, float yaw, float partial) {
        EntityWeaponSingularity core = (EntityWeaponSingularity) entity;
        double age = core.life() + partial, remaining = core.duration() - age;
        double distance = FieldMesh.eyeDistanceSquared(x, y, z);
        if (entity.isDead || distance > 112 * 112 || remaining <= 0) return;
        try (GlScope scope = new GlScope()) {
            FieldMesh mesh = new FieldMesh(x, y, z);
            double scale = (.12 + .88 * (1 - Math.pow(1 - clamp(age / 8), 3))) * (.1 + .90 * clamp(remaining / 9));
            double radius = (core.critical() ? .82 : .56) * scale;
            double opacity = clamp(Math.sqrt(distance) / (1.8 * radius) - .35)
                * FieldMesh.attenuation(Math.sqrt(distance), 112);
            drawCore(
                mesh,
                age,
                radius,
                core.absorptionRadius() * scale,
                core.critical(),
                core.unstable(),
                distance > 48 * 48 || FieldMesh.low(),
                opacity);
        }
    }

    static void drawCore(FieldMesh mesh, double time, double radius, double reach, boolean critical, boolean charged,
        boolean far, double opacity) {
        if (opacity <= .002) return;
        int tint = color(critical), light = critical ? 0xFFD1FB : 0xF2FFFF;
        int steps = far ? 12 : 30;
        mesh.begin(true);
        // The strong side of the light path stretches into a long crescent, not another circular glow.
        double node = .28 + .24 * Math.sin(time * .052);
        mesh.lens(radius * 1.06, node, 2.65, radius * .37, tint, .55 * opacity, steps);
        // Angular speed increases toward the center. The second, counter-rotating sheet only appears at critical mass.
        int sheets = critical && !far ? 2 : 1;
        for (int sheet = 0; sheet < sheets; sheet++) {
            int arms = far ? 1 : sheet == 0 ? 3 : 1;
            for (int k = 0; k < arms; k++) {
                double start = k * TAU / arms + .28 * k + time * (sheet == 0 ? .073 : -.099);
                for (int i = 0; i <= steps; i++) {
                    double t = (double) i / steps, s = 1 - t;
                    double a = start + (sheet == 0 ? 1 : -1) * 4.8 * t * t;
                    double r = radius * (1.08 + s * (2.6 + .58 * Math.sin(k * 19 + time * .09)));
                    double x = Math.cos(a), z = Math.sin(a);
                    double y = r * ((sheet == 0 ? .27 : -.72) * x + .11 * Math.cos(a * 2 + time * .075));
                    double w = radius * (k % 3 == 0 ? .30 : .09) * (.44 + t);
                    double power = opacity * t * (.21 + .39 * (.5 + .5 * Math.cos(a - node)));
                    mesh.edge(
                        i,
                        x * r,
                        y,
                        z * r,
                        x * (r + w),
                        y + .72 * w,
                        z * (r + w),
                        k % 3 == 1 ? light : tint,
                        power,
                        0);
                }
            }
        }
        int tails = far ? 2 : critical ? 7 : 4;
        for (int k = 0; k < tails; k++) {
            double t = (time * .031 + k * .4142) % 1;
            double phase = k * 2.4 + time * .034;
            double amplitude = .39 * Math.sin(k * 11.7);
            for (int i = 0; i <= 5; i++) {
                double u = Math.max(0, t - (5 - i) * .013);
                double a = phase + 3 * u * u * u;
                double r = debrisRadius(radius, reach, u);
                double slope = amplitude * Math.cos(a * 1.5 - phase);
                double flat = r * Math.sqrt(1 - slope * slope);
                double x = Math.cos(a) * flat, z = Math.sin(a) * flat, y = r * slope;
                double alpha = opacity * i / 5.0 * clamp(6 * t) * clamp(8 * (1 - t));
                mesh.edge(i, x, y, z, x * 1.006, y + radius * .082, z * 1.006, tint, alpha, 0);
                if (i == 5 && !far) mesh.halo(x, y, z, 0, .066, 0xE9C48B, alpha, .24 * alpha, 4);
            }
        }
        mesh.draw();
        mesh.begin(false);
        mesh.halo(0, 0, 0, 0, radius, 0x020107, opacity, opacity, steps);
        mesh.halo(0, 0, 0, radius, radius * 1.38, 0x211237, opacity, 0, steps);
        mesh.draw();
        mesh.begin(true);
        mesh.halo(0, 0, 0, radius, radius * 1.06, light, .86 * opacity, .16 * opacity, steps);
        mesh.lens(radius * 1.015, node + 3, 1.84, radius * .19, light, .64 * opacity, steps);
        if (charged) {
            mesh.lens(radius * 1.4, node - .36, 2.13, radius * .34, 0xFFE1A3, .95 * opacity, steps);
            mesh.lens(radius * 1.2, node + 2.6, 1.17, radius * .23, 0xFFB46C, .88 * opacity, steps);
        }
        mesh.draw();
    }

    static double debrisRadius(double core, double reach, double time) {
        return core + (.84 * reach - core) * (1 - time * time);
    }

    static void collapse(FieldMesh mesh, double t, double radius, boolean critical, boolean charged) {
        double distance = mesh.distance();
        double wave = 1 - (1 - t) * (1 - t), fade = (1 - t) * FieldMesh.attenuation(distance, 112);
        if (fade <= 0) return;
        boolean low = FieldMesh.low() || distance > 44;
        int tint = color(critical), steps = low ? 16 : 36;
        mesh.begin(true);
        mesh.halo(0, 0, 0, radius * .025, radius * (.06 + .08 * fade), tint, fade * .55, 0, steps);
        if (charged) {
            double r = radius * (.1 + wave * .43);
            mesh.lens(r, .25 + t, 2.37, r * .18, 0xFFCD8A, fade * .76, steps);
            mesh.lens(r, 3.4 + t, 2.14, r * .23, tint, fade * .83, steps);
        }
        for (int i = 0; i <= steps; i++) {
            double a = i * TAU / steps;
            double x = Math.cos(a) * radius * wave, z = Math.sin(a) * radius * wave;
            mesh.edge(i, x, .06, z, x * .92, -.08, z * .92, tint, fade * .7, 0);
        }
        int count = low ? 4 : charged ? 16 : 9;
        for (int i = 0; i < count; i++) {
            double a = i * 2.4, h = i * 2D / count - 1, d = Math.sqrt(1 - h * h);
            double r = wave * radius * (.75 + .23 * Math.sin(i * 57));
            double x = r * d * Math.cos(a), y = r * h, z = r * d * Math.sin(a);
            mesh.edge(0, x * .77, y * .77, z * .77, x * .77, y * .77, z * .77, tint, 0, 0);
            mesh.edge(1, x, y, z, x + .058, y + .052, z, charged ? 0xFFCB87 : tint, fade, .73 * fade);
        }
        mesh.draw();
    }

    @Override
    protected ResourceLocation getEntityTexture(Entity entity) {
        return null;
    }
}
