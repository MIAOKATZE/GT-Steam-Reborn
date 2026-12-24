// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import static com.miaokatze.gtsr.client.weapons.FieldMesh.TAU;
import static com.miaokatze.gtsr.client.weapons.FieldMesh.clamp;

import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.common.weapons.EntityContainmentField;

/** The broken ribs mark the real boundary. Only the aurora and the internal wave move through it. */
public final class ContainmentFieldRenderer extends Render {

    static final int MINT = 0x55FFB8, ICE = 0xBCFFEA, TEAL = 0x11BFAA;
    private static final int SHADE = 0x005F60;

    @Override
    public void doRender(Entity entity, double x, double y, double z, float yaw, float partial) {
        EntityContainmentField field = (EntityContainmentField) entity;
        double time = field.age() + partial, remaining = field.duration() - time;
        double distance = x * x + y * y + z * z;
        if (field.isDead || remaining <= 0 || distance > 128 * 128) return;
        try (GlScope scope = new GlScope()) {
            FieldMesh mesh = new FieldMesh(x, y, z);
            drawField(mesh, time, remaining, field.radius(), distance > 64 * 64, entity.getEntityId());
        }
    }

    static void drawField(FieldMesh mesh, double time, double remaining, double r, boolean far, int seed) {
        double fade = clamp(remaining / 13), rise = clamp(time / 12);
        double phase = time * .009 + seed % 64, pulses = time / EntityContainmentField.PERIOD;
        double wave = pulses % 4 / 4;
        double power = fade * (.74 + .12 * Math.cos(pulses * TAU) + .14 * Math.pow(1 - wave, 3));
        int steps = far ? 4 : 8;

        // Deep green back edge retains contrast in full sunlight, even on snow.
        mesh.begin(false);
        belt(mesh, r, .012, .018, phase, steps, SHADE, .58 * fade);
        mesh.draw();
        mesh.begin(true);
        belt(mesh, r, .012, .006, phase, steps, ICE, .88 * fade);
        for (int k = 0; k < 8; k++) {
            double a = phase + k * TAU / 8;
            double x = Math.cos(a) * r, z = Math.sin(a) * r;
            mesh.halo(x, 0, z, 0, .86, MINT, .72 * power, 0, 8);
            // Split the light along the local tangent into narrow vertical anchor marks.
            for (int i = 0; i <= 4; i++) {
                double y = r * (.065 * i - .13), glow = Math.sin(Math.PI * i / 4);
                double dx = Math.sin(a) * .18 * glow, dz = Math.cos(a) * .18 * glow;
                mesh.edge(i, x - dx, y, z + dz, x + dx, y, z - dz, ICE, glow * power, glow * power);
            }
        }
        for (int sign = -1; sign <= 1; sign += 2) {
            belt(mesh, r, sign * .55, .0045, -phase, steps, MINT, .66 * power);
            for (int k = 0; k < 8; k++) {
                double start = phase + k * TAU / 8;
                for (int i = 0; i <= steps; i++) {
                    double t = (double) i / steps, a = start + sign * t * .52;
                    double lat = sign * (.045 + t * 1.40), h = Math.sin(lat), width = Math.cos(lat);
                    double dx = Math.cos(a) * width, dz = Math.sin(a) * width;
                    double intensity = (.16 + .6 * Math.pow(Math.cos(t * TAU), 8)) * power;
                    mesh.edge(
                        i,
                        dx * r,
                        h * r,
                        dz * r,
                        (dx - .007 * Math.sin(a)) * r,
                        h * r,
                        (dz + .007 * Math.cos(a)) * r,
                        MINT,
                        intensity,
                        intensity);
                }
            }
        }

        // Folded curtains are open above and below, so looking out from inside never tints the whole screen.
        int count = far ? 24 : 56;
        for (int band = 0; band < 3; band++) {
            for (int i = 0; i <= count; i++) {
                double t = (double) i / count, a = band * TAU / 3 + 1.8 * t - phase * 1.4;
                double fold = Math.sin(a * 9 + time * .08) + .42 * Math.sin(a * 23 - time * .19);
                double low = .15 + .055 * fold, high = .50 + .13 * fold;
                double dx = Math.cos(a) * r, dz = Math.sin(a) * r;
                double width = .945 - .024 * fold, opacity = Math.sin(t * Math.PI) * power;
                mesh.edge(
                    i,
                    dx * width,
                    low * r,
                    dz * width,
                    dx * .72,
                    high * r,
                    dz * .72,
                    fold < .25 ? TEAL : MINT,
                    opacity * (.19 + .08 * fold),
                    0);
            }
        }
        double radius = r * (.06 + .94 * (1 - Math.pow(1 - rise, 3)));
        double reach = radius * (.08 + .92 * wave);
        belt(mesh, reach, .04, .042, -phase * 3, steps, MINT, fade * .42 * (1 - wave));
        belt(mesh, radius, .27, .013, -phase * 2, steps, ICE, fade * (.18 + .8 * (1 - rise)));

        int bolts = far ? 1 : 3;
        for (int k = 0; k < bolts; k++) {
            double beat = (time + k * 9) / 27;
            double strength = Math.sin(Math.PI * (beat - Math.floor(beat)));
            double angle = phase + k * TAU / 3 + Math.floor(beat) * 2.4;
            for (int i = 0; i <= 16; i++) {
                double t = i / 16.0, arc = Math.sin(Math.PI * t);
                double a = angle + (1 - t) * .86 + .082 * arc * Math.sin(17 * i + time * .75);
                double y = (.18 * t + .26 * arc + .048 * arc * Math.cos(7 * i - time * .61)) * radius;
                double x = Math.cos(a) * radius * .95 * t, z = Math.sin(a) * radius * .95 * t;
                double alpha = power * strength * strength * (.38 + .62 * arc);
                mesh.edge(i, x, y, z, x, y + .12 + .16 * arc, z, ICE, alpha, 0);
            }
        }
        if (!far) {
            for (int k = 0; k < 28; k++) {
                double t = (time * .022 + k * .4142) % 1, a = k * 2.4 - phase;
                double d = radius * (.72 + .18 * Math.sin(k * 5.1));
                double x = Math.cos(a) * d, y = radius * (.52 * t - .16), z = Math.sin(a) * d;
                double glow = Math.sin(t * Math.PI) * power;
                mesh.edge(0, x, y - 1.7 * glow, z, x + .01, y - 1.7 * glow, z + .01, TEAL, 0, 0);
                mesh.edge(1, x, y, z, x + .11 * Math.sin(a), y, z - .11 * Math.cos(a), MINT, glow, glow);
                mesh.halo(x, y, z, 0, .26, ICE, glow, 0, 5);
            }
        }
        double burst = fade * (1 - rise + 1 - wave);
        mesh.flare(0, 0, 0, .9 + 2 * burst, MINT, .36 * fade + .31 * burst);
        for (int k = 0; k < 3; k++) {
            double a = phase * 7 + k * TAU / 3;
            double size = (.83 + .6 * burst) * fade;
            for (int i = 0; i <= 24; i++) {
                double v = i * TAU / 24 + time * .08, x = Math.cos(v) * size, y = Math.sin(v) * size;
                double alpha = i < 16 ? fade * .77 : fade * .12;
                mesh.edge(
                    i,
                    x * Math.cos(a),
                    y,
                    x * Math.sin(a),
                    x * Math.cos(a) * 1.06,
                    y * 1.06,
                    x * Math.sin(a) * 1.06,
                    MINT,
                    alpha,
                    alpha);
            }
        }
        mesh.draw();
    }

    private static void belt(FieldMesh mesh, double r, double y, double width, double phase, int steps, int color,
        double alpha) {
        double radius = r * Math.sqrt(1 - y * y);
        for (int k = 0; k < 12; k++) {
            for (int i = 0; i <= steps; i++) {
                double a = phase + (k + .83 * i / steps) * TAU / 12;
                double x = Math.cos(a) * radius, z = Math.sin(a) * radius;
                double brightness = i > 1 ? alpha * .67 : alpha;
                mesh.edge(
                    i,
                    x,
                    y * r,
                    z,
                    x * (1 - width),
                    (y + width) * r,
                    z * (1 - width),
                    color,
                    brightness,
                    brightness * .64);
            }
        }
    }

    @Override
    protected ResourceLocation getEntityTexture(Entity entity) {
        return null;
    }
}
