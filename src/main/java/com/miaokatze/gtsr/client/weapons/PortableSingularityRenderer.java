// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
        double distance = x * x + y * y + z * z;
        if (entity.isDead || distance > 112 * 112 || remaining <= 0) return;
        try (GlScope scope = new GlScope()) {
            FieldMesh mesh = new FieldMesh(x, y, z);
            double scale = (.12 + .88 * (1 - Math.pow(1 - clamp(age / 8), 3))) * (.1 + .90 * clamp(remaining / 9));
            double radius = (core.critical() ? .82 : .56) * scale;
            double opacity = clamp(Math.sqrt(distance) / (1.8 * radius) - .35)
                * FieldMesh.attenuation(Math.sqrt(distance), 112);
            drawCore(mesh, age, radius, core.absorptionRadius() * scale, core.critical(), distance > 48 * 48, opacity);
        }
    }

    static void drawCore(FieldMesh mesh, double time, double radius, double reach, boolean critical, boolean far,
        double opacity) {
        int tint = color(critical), light = critical ? 0xFFD1FB : 0xF2FFFF;
        int steps = far ? 16 : 36;
        mesh.begin(true);
        mesh.halo(0, 0, 0, radius, radius * 1.85, tint, .19 * opacity, 0, steps);
        // Angular speed increases toward the center. The second, counter-rotating sheet only appears at critical mass.
        int sheets = critical ? 2 : 1;
        for (int sheet = 0; sheet < sheets; sheet++) {
            int arms = far ? 2 : 4;
            for (int k = 0; k < arms; k++) {
                double start = k * TAU / arms + time * (sheet == 0 ? .073 : -.099);
                for (int i = 0; i <= steps; i++) {
                    double t = (double) i / steps, s = 1 - t;
                    double a = start + (sheet == 0 ? 1 : -1) * 6 * t * t;
                    double r = radius * (1.08 + s * (2.6 + .58 * Math.sin(k * 19 + time * .09)));
                    double x = Math.cos(a), z = Math.sin(a);
                    double y = r * ((sheet == 0 ? .27 : -.72) * x + .11 * Math.cos(a * 2 + time * .075));
                    double w = radius * (k % 3 == 0 ? .30 : .09) * (.44 + t);
                    double power = opacity * t * (.28 + .4 * Math.pow(Math.sin(a + time * .09), 2));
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
        int tails = far ? 2 : critical ? 8 : 5;
        for (int k = 0; k < tails; k++) {
            double t = (time * .018 + k * .4142) % 1;
            double phase = k * 2.4 + time * .034;
            double amplitude = .53 * Math.sin(k * 11.7);
            for (int i = 0; i <= 5; i++) {
                double u = Math.max(0, t - (5 - i) * .007);
                double a = phase + 3 * u * u * u;
                double r = debrisRadius(radius, reach, u);
                double x = Math.cos(a) * r, z = Math.sin(a) * r;
                double y = amplitude * r * Math.cos(a * 1.5 - phase);
                double alpha = opacity * i / 5.0 * Math.sin(t * Math.PI);
                mesh.edge(i, x, y, z, x * 1.01, y + radius * .1, z * 1.01, tint, alpha, 0);
                if (i == 5 && !far) mesh.halo(x, y, z, 0, .09, 0xE9C48B, alpha, .3 * alpha, 4);
            }
        }
        mesh.draw();
        mesh.begin(false);
        mesh.halo(0, 0, 0, 0, radius, 0x020107, opacity, opacity, steps);
        mesh.halo(0, 0, 0, radius, radius * 1.38, 0x211237, opacity, 0, steps);
        mesh.draw();
        mesh.begin(true);
        mesh.halo(0, 0, 0, radius * .955, radius, light, 0, opacity, steps);
        mesh.halo(0, 0, 0, radius, radius * 1.09, light, opacity, .5 * opacity, steps);
        mesh.halo(0, 0, 0, radius * 1.04, radius * 1.4, tint, .65 * opacity, 0, steps);
        if (critical) mesh.halo(0, 0, 0, radius * 1.34, radius * 1.39, 0xFF5AA8, .72 * opacity, 0, steps);
        mesh.draw();
    }

    static double debrisRadius(double core, double reach, double time) {
        return core + (.84 * reach - core) * (1 - time * time);
    }

    static void collapse(FieldMesh mesh, double t, double radius, boolean critical) {
        double wave = 1 - (1 - t) * (1 - t), fade = 1 - t;
        int tint = color(critical);
        mesh.begin(true);
        mesh.flare(0, 0, 0, radius * (.12 + .43 * fade), tint, fade * fade);
        mesh.halo(0, 0, 0, wave * radius * .34, wave * radius * .52, tint, .6 * fade, 0, 32);
        for (int i = 0; i <= 64; i++) {
            double a = i * TAU / 64;
            double x = Math.cos(a) * radius * wave, z = Math.sin(a) * radius * wave;
            mesh.edge(i, x, .06, z, x * .77, -.12, z * .77, tint, fade, 0);
        }
        for (int i = 0; i < 22; i++) {
            double a = i * 2.4, h = i / 11.0 - 1, d = Math.sqrt(1 - h * h);
            double r = wave * radius * (.75 + .23 * Math.sin(i * 57));
            double x = r * d * Math.cos(a), y = r * h, z = r * d * Math.sin(a);
            mesh.flare(x, y, z, .24 * fade, tint, fade);
        }
        mesh.draw();
    }

    @Override
    protected ResourceLocation getEntityTexture(Entity entity) {
        return null;
    }
}
