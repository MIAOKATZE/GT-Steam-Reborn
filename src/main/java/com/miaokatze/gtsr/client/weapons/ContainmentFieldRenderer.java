// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import static com.miaokatze.gtsr.client.weapons.FieldMesh.TAU;
import static com.miaokatze.gtsr.client.weapons.FieldMesh.clamp;

import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.weapons.EntityContainmentField;

/** The floor trace and shell stay at full range while the charge inside them drains. */
public final class ContainmentFieldRenderer extends Render {

    static final int MINT = 0x55FFB8, ICE = 0xBCFFEA, TEAL = 0x11BFAA;
    private static final int SHADE = 0x005F60;

    // The existing, capped field tracker owns the cache lifetime and removes by physical entity, not network ID.
    private static final Map<EntityContainmentField, Rim> RIMS = new IdentityHashMap<>();

    static void watch(EntityContainmentField field) {
        RIMS.put(field, new Rim());
    }

    static void clear() {
        RIMS.clear();
    }

    static void forget(EntityContainmentField field) {
        RIMS.remove(field);
    }

    @Override
    public void doRender(Entity entity, double x, double y, double z, float yaw, float partial) {
        EntityContainmentField field = (EntityContainmentField) entity;
        double time = field.age() + partial, remaining = field.duration() - time;
        double distance = Math.sqrt(FieldMesh.eyeDistanceSquared(x, y, z));
        double r = field.radius(), visibility = FieldMesh.attenuation(Math.max(0, distance - r), 104);
        if (field.isDead || remaining <= 0 || visibility <= 0) return;
        boolean compact = distance > 64 || FieldMesh.low();
        Rim rim = null;
        Entity viewer = Minecraft.getMinecraft().renderViewEntity;
        if (viewer != null && viewer.worldObj == field.worldObj && distance < r + 40) {
            rim = RIMS.get(field);
            if (rim != null) rim.update(field, viewer.boundingBox.minY, compact);
        }
        try (GlScope scope = new GlScope()) {
            FieldMesh mesh = new FieldMesh(x, y, z);
            double fade = clamp(remaining / 13);
            double edge = visibility * (.62 + .38 * fade);
            double phase = time * .009 + entity.getEntityId() % 64;
            int steps = compact ? 4 : 8;
            mesh.begin(false);
            if (rim != null) rim.trace(mesh, edge, fade);
            belt(mesh, r, 0, .011, phase, steps, SHADE, .48 * edge);
            mesh.draw();
            mesh.begin(true);
            belt(mesh, r, 0, .0038, phase, steps, ICE, .76 * edge);
            shell(mesh, r, phase, edge, compact);
            inner(mesh, r, phase, time, fade, visibility, compact);
            mesh.draw();
        }
    }

    private static void shell(FieldMesh mesh, double r, double phase, double power, boolean compact) {
        int ribs = compact ? 4 : 8, steps = compact ? 14 : 28;
        for (int k = 0; k < ribs; k++) {
            double base = phase + k * TAU / ribs;
            for (int i = 0; i <= steps; i++) {
                double lat = (2D * i / steps - 1) * 1.48;
                double a = base + .34 * Math.sin(lat), y = r * Math.sin(lat), radius = r * Math.cos(lat);
                double strength = (.17 + .47 * Math.pow(Math.cos(lat * 4), 8)) * power;
                mesh.edge(
                    i,
                    Math.cos(a) * radius,
                    y,
                    Math.sin(a) * radius,
                    Math.cos(a + .005) * radius,
                    y,
                    Math.sin(a + .005) * radius,
                    MINT,
                    strength,
                    strength * .5);
            }
        }
    }

    private static void inner(FieldMesh mesh, double r, double phase, double time, double fade, double visibility,
        boolean compact) {
        double rise = clamp(time / 12), pulses = time / EntityContainmentField.PERIOD;
        double wave = pulses % 4 / 4;
        double power = visibility * fade * (.72 + .11 * Math.cos(pulses * TAU) + .17 * Math.pow(1 - wave, 3));
        double radius = r * (.06 + .94 * (1 - Math.pow(1 - rise, 3))) * (.2 + .8 * fade);
        int steps = compact ? 3 : 6;
        if (!compact) {
            belt(mesh, radius * (.08 + .91 * wave), .04, .027, -phase * 3, steps, MINT, power * .37 * (1 - wave));
        }
        if (rise < 1 || fade < 1) {
            belt(mesh, radius, .11, .013, -phase * 2, steps, ICE, power * .82);
        }
        int bolts = compact ? 1 : 2;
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
        double burst = (1 - rise + 1 - wave) * power;
        mesh.flare(0, 0, 0, .37 + .46 * burst, MINT, .36 * power + .22 * burst);
    }

    private static void belt(FieldMesh mesh, double r, double y, double width, double phase, int steps, int color,
        double alpha) {
        double radius = r * Math.sqrt(1 - y * y);
        double h = y + width, top = r * Math.sqrt(1 - h * h);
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
                    Math.cos(a) * top,
                    h * r,
                    Math.sin(a) * top,
                    color,
                    brightness,
                    brightness * .64);
            }
        }
    }

    static double groundRadius(double radius, double height) {
        return Math.sqrt(Math.max(0, radius * radius - height * height));
    }

    /** Sample only the loaded standing layer. Never bridge a missing surface, a step or two different decks. */
    private static final class Rim {

        private static final int SAMPLES = 128;
        private final double[] x = new double[SAMPLES], y = new double[SAMPLES], z = new double[SAMPLES];
        private int count, cursor, tick = -1, level;

        void update(EntityContainmentField field, double feet, boolean compact) {
            int now = field.age();
            if (now == tick) return;
            int samples = compact ? SAMPLES / 2 : SAMPLES;
            int floor = (int) Math.floor(feet);
            boolean reset = count != samples || Math.abs(level - floor) > 1 || now - tick > 16;
            tick = now;
            count = samples;
            if (reset) {
                level = floor;
                cursor = 0;
            }
            int budget = reset ? count : count / 16;
            for (int n = 0; n < budget; n++) {
                sample(field, cursor);
                cursor = (cursor + 1) % count;
            }
        }

        private void sample(EntityContainmentField field, int i) {
            double a = TAU * i / count, cos = Math.cos(a), sin = Math.sin(a);
            double height = Math.max(-field.radius(), Math.min(field.radius(), level - field.posY));
            double probe = level + 2.5;
            y[i] = Double.NaN;
            for (int pass = 0; pass < 2; pass++) {
                double r = groundRadius(field.radius(), height);
                if (r < .5) return;
                double bx = field.posX + r * cos, bz = field.posZ + r * sin;
                double floor = CombatGeometry.groundY(field.worldObj, bx, probe, bz);
                if (floor >= probe || floor < level - 3) return;
                height = floor - field.posY;
                double atFloor = groundRadius(field.radius(), height);
                if (atFloor < .5) return;
                double dx = atFloor * cos, dz = atFloor * sin;
                if (Math.floor(bx) == Math.floor(field.posX + dx) && Math.floor(bz) == Math.floor(field.posZ + dz)) {
                    x[i] = dx;
                    z[i] = dz;
                    y[i] = height + .029;
                    return;
                }
            }
        }

        void trace(FieldMesh mesh, double power, double fade) {
            for (int band = 0; band < 2; band++) {
                double width = band == 0 ? .41 : .105 + .085 * (1 - fade);
                double last = Double.NaN;
                for (int n = 0; n <= count; n++) {
                    int i = n % count;
                    if (!Double.isNaN(y[i])) {
                        double inward = 1 - width / Math.sqrt(x[i] * x[i] + z[i] * z[i]);
                        int link = Math.abs(y[i] - last) < .04 ? 1 : 0;
                        mesh.edge(
                            link,
                            x[i],
                            y[i],
                            z[i],
                            x[i] * inward,
                            y[i],
                            z[i] * inward,
                            band == 0 ? SHADE : MINT,
                            power * .93,
                            band == 0 ? .17 * power : .71 * power);
                    }
                    last = y[i];
                }
            }
        }
    }

    @Override
    protected ResourceLocation getEntityTexture(Entity entity) {
        return null;
    }
}
