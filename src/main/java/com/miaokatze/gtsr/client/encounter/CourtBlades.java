// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderManager;

import org.lwjgl.opengl.GL11;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.CourtSignal.Subject;

/** The 18 trajectories and the blade's cross-sections are shared with the C11 reference plate. */
final class CourtBlades {

    private static final int RIM = 0xD8FFFB, JADE = 0x165663, ICE = 0x82E5EC, GOLD = 0xD1A55E, DARK = 0x0A1E31;
    // Yaw, elevation, held distance, target height, scale, launch radius, launch tick, roll.
    private static final double[][] BANK = { { 11, 39, 1.15, 1.29, 1.18, 24, 64, -.24 },
        { -28, 21, 1.09, 1.38, 1.05, 18, 61, .78 }, { 24, 25, 1.31, 1.2, 1.08, 21, 62, -.74 },
        { -51, 8, 1.35, 1.31, .9, 22, 58, -.51 }, { 53, 10, 1.34, 1.16, .92, 19, 59, .36 },
        { -19, 6, 1.42, 1.03, 1.12, 16, 60, .02 }, { 18, 12, 1.48, .86, 1, 21, 61, .71 },
        { -74, 34, 1.43, 1.15, .95, 14, 62, -.94 }, { 75, 39, 1.22, 1.36, 1.05, 19, 61, .96 },
        { -104, 13, 1.23, .99, .93, 17, 59, -.24 }, { 104, 8, 1.45, 1.02, .87, 16, 61, .09 },
        { -123, 45, 1.41, .96, .94, 20, 64, .28 }, { 128, 56, 1.61, 1.22, .79, 24, 63, -.24 },
        { -24, 48, 1.49, 1.1, .94, 26, 66, -.94 }, { 45, 67, 1.26, 1.41, .95, 28, 66, .84 },
        { -149, 18, 1.19, 1.22, .85, 15, 62, -.31 }, { 52, 49, 1.39, 1.13, .91, 19, 63, .04 },
        { -3.3, 37, .54, 1.31, 1.07, 26, 66, -.29 } };

    @Desugar
    private record Vertex(double x, double y, double z, int color) {}

    private static final Vertex[] MESH = mesh(false), DISTANT = mesh(true);

    private CourtBlades() {}

    private static Vertex[] mesh(boolean distant) {
        List<Vertex> v = new ArrayList<>();
        double[][] width = { { 0, 0, 0 }, { .57, .161, .055 }, { 1.62, .207, .086 }, { 2.46, .219, .075 },
            { 2.96, .319, .09 }, { 3.1, .122, .085 } };
        double[][] bands = distant ? new double[][] { { 0, 1 }, { .74, .6 }, { 1, 0 } }
            : new double[][] { { 0, 1 }, { .1, .96 }, { .23, .67 }, { .63, .61 }, { .71, .56 }, { .87, .29 },
                { 1, 0 } };
        int[] colors = distant ? new int[] { JADE, ICE } : new int[] { RIM, JADE, DARK, ICE, JADE, RIM };
        for (int x = -1; x <= 1; x += 2) for (int y = -1; y <= 1; y += 2) {
            for (int i = 1; i < bands.length; i++) {
                for (int j = 1; j < width.length; j++) {
                    for (int k : new int[] { 0, 1, 3, 0, 3, 2 }) {
                        double[] w = width[j - 1 + (k & 1)], b = bands[i - 1 + (k >> 1)];
                        v.add(new Vertex(x * w[1] * b[0], y * w[2] * b[1], w[0], colors[i - 1]));
                    }
                }
            }
            v.add(new Vertex(x * .253, 0, 1.57, ICE));
            v.add(new Vertex(x * .433, 0, 2.98, ICE));
            v.add(new Vertex(x * .333, y * .044, 2.76, GOLD));
            v.add(new Vertex(x * .433, 0, 2.98, GOLD));
            v.add(new Vertex(x * .241, 0, 3.14, JADE));
            v.add(new Vertex(x * .333, y * .044, 2.76, GOLD));
            v.add(new Vertex(0, y * .143, 3.08, RIM));
            v.add(new Vertex(x * .13, y * .115, 3.31, GOLD));
            v.add(new Vertex(0, y * .132, 3.57, RIM));
        }
        cylinder(v, 2.91, 3.71, .077, .055, DARK);
        cylinder(v, 3.61, 4.49, .07, .032, JADE);
        cylinder(v, 4.37, 4.99, .12, 0, ICE);
        if (!distant) {
            for (int i = 0; i < 5; i++) cylinder(v, 3.64 + .086 * i, 3.67 + .086 * i, .081, .081, GOLD);
            for (int j = 0; j < 3; j++) for (int i = 0; i < 9; i++) {
                double a = j * Math.PI * 2 / 3 + i * .194 - .88;
                for (int k : new int[] { 0, 1, 3, 0, 3, 2 }) {
                    double q = a + .197 * (k & 1), r = (k & 2) == 0 ? .306 : i == 4 ? .52 : .406;
                    v.add(
                        new Vertex(
                            Math.sin(q) * r,
                            .049 * Math.cos(q),
                            3.32 + Math.cos(q) * r,
                            i % 3 == 0 ? GOLD : ICE));
                }
            }
        }
        return v.toArray(new Vertex[0]);
    }

    private static void cylinder(List<Vertex> v, double start, double end, double r1, double r2, int color) {
        for (int i = 0; i < 6; i++) for (int k : new int[] { 0, 1, 3, 0, 3, 2 }) {
            double a = (i + (k & 1)) * Math.PI / 3;
            double r = (k & 2) == 0 ? r1 : r2;
            v.add(new Vertex(Math.cos(a) * r, Math.sin(a) * r, (k & 2) == 0 ? start : end, color));
        }
    }

    private static double unit(double t) {
        return Math.max(0, Math.min(1, t));
    }

    private static double ease(double t) {
        t = unit(t);
        return t * t * (3 - 2 * t);
    }

    static final int LEAD = 17;
    static final int ARREST = 74;

    // Keep perspective, the blade, and the light in one clock. The incoming wake is suspended
    // in the same instant as the steel, right up to the authoritative STRIKE.
    static double sampleTime(double tick) {
        return tick < CourtClock.RESUME ? Math.min(tick, ARREST) : tick;
    }

    static double distance(int index, double tick) {
        double[] key = BANK[index];
        if (tick >= CourtClock.RESUME) return -.17 - 1.17 * (tick - CourtClock.RESUME);
        double u = unit((tick - key[6]) / 8);
        // Launch at speed, cross the last few blocks in the visible portion of the flight.
        // Non-zero terminal speed: the point stops on a single frame, with no easing out.
        return key[2] + (key[5] - key[2]) * (1 - u) * (1 - .78 * u);
    }

    static double stroke(int index, double tick, boolean eyes) {
        double d = distance(index, tick);
        if (!eyes || tick < CourtClock.RESUME) return d;
        double f = unit(.27 + .88 * (tick - CourtClock.RESUME));
        return BANK[index][2] * (1 - f) + d * f;
    }

    // The straight arrival path sits below the tall hilt. Even while distant, the
    // point has to clear the boss bar. It converges exactly at the original arrest.
    static double baseHeight(int index, double along) {
        double height = PATHS[index].height;
        return index == LEAD ? height - .318 * Math.max(0, along - BANK[index][2]) : height;
    }

    static double tipSlope(double tick) {
        double along = distance(LEAD, tick);
        Path p = PATHS[LEAD];
        return (baseHeight(LEAD, along) + p.sb * along) / (p.dz * along);
    }

    private static double roll(int i, double u) {
        return BANK[i][7] + (1 - u) * (1.38 + i * .12);
    }

    /** World-space axis, shared by both cameras. A separate screen-space formation loses depth. */
    private static final class Path {

        final double sa, ca, sb, cb, height;
        final double dx, dz;

        Path(double[] key) {
            double a = Math.toRadians(key[0]), b = Math.toRadians(key[1]);
            sa = Math.sin(a);
            ca = Math.cos(a);
            sb = Math.sin(b);
            cb = Math.cos(b);
            dx = -sa * cb;
            dz = ca * cb;
            height = key[3] - 1.62;
        }

        void put(Tessellator t, double base, double along, double right, double up, Vertex v, boolean eyes) {
            double forward = cb * along - sb * up;
            double x = ca * right - sa * forward;
            double y = base + cb * up + sb * along;
            double z = sa * right + ca * forward;
            if (eyes) t.addVertexWithUV(x, y, z, v.x, v.z);
            else t.addVertex(x, y, z);
        }

        // Start at the moving tip and skim each bevel in its local roll. In the view
        // down the point, disconnected straight filaments would look like floating rods.
        void edgeLight(TechniqueLight light, int i, double head, double level, double u, double gain) {
            boolean lead = i == LEAD;
            double a = roll(i, u), right = Math.cos(a), up = Math.sin(a);
            double rx = ca * right + sa * sb * up, ry = cb * up, rz = sa * right - ca * sb * up;
            double x = dx * head, y = level + sb * head, z = dz * head;
            double scale = BANK[i][4] * (1 + .33 * (1 - ease(u)));
            double along = 1.34 * scale;
            // The light stays at the edge of the original silhouette. At half a block,
            // a free orbit around the blade would read as a second, glowing outline.
            for (int side = -1; side <= 1; side += 2) {
                double w = side * scale * (lead ? .143 : .242);
                double flare = w * 1.51;
                light.curve(
                    TechniqueLight.PRISM,
                    lead && side > 0 ? 0xFFDB8C : 0x72DBFF,
                    gain * (lead ? .225 : .151),
                    x,
                    y,
                    z,
                    x + dx * along + rx * w,
                    y + sb * along + ry * w,
                    z + dz * along + rz * w,
                    x + dx * along * 2 + rx * flare,
                    y + sb * along * 2 + ry * flare,
                    z + dz * along * 2 + rz * flare,
                    lead ? .042 : .064,
                    .084);
            }
        }

        void wake(TechniqueLight light, int i, double tick, boolean eyes) {
            double[] key = BANK[i];
            double move = tick - key[6];
            double age = tick - CourtClock.RESUME;
            if (move < -3 || age >= 6) return;
            double gain = ease((move + 3) / 3) * (1 - ease(age / 6));
            double distance = stroke(i, tick, eyes);
            double head = Math.max(eyes ? .36 : .06, distance);
            double height = baseHeight(i, distance);
            double reach = 3.7 + 7.5 * unit(move / 5) + (age >= 0 ? age * .88 : 0);
            boolean lead = i == LEAD;
            double w = lead ? .77 : .58;
            double kick = age >= 0 ? 1 - ease(age / 3.8) : 0;
            double intensity = gain * (.61 + .22 * Math.cos(i * 5.2) + .46 * kick);
            double from = head + (age >= 0 ? .05 : .63);
            double to = head + reach;
            light.beam(
                TechniqueLight.PRISM,
                lead ? 0xACF9FF : 0x74D7FA,
                intensity,
                dx * from,
                height + sb * from,
                dz * from,
                dx * to,
                height + sb * to,
                dz * to,
                .135 + .14 * kick,
                w * 1.35);
            double wind = unit(move / 8);
            if (eyes) {
                if (age < 0 && (lead || i < 7)) edgeLight(light, i, head, height, wind, gain);
                return;
            }
            int count = lead ? 5 : 1;
            for (int j = 0; j < count; j++) {
                double a = key[7] + 2.61 * j + i * 1.5 + wind * 2.35;
                double start = head + (.16 + .34 * (j % 3) + .14 * (i % 4));
                double end = start + (lead ? 3.4 : 2.6) + 1.3 * (j % 2) + 3 * kick;
                double length = .093 + .057 * (j % 3) + .041 * (i % 3);
                double s = Math.sin(a) * length, c = Math.cos(a) * length;
                double back = a + (j % 2 == 0 ? .64 : -.73);
                double y = Math.sin(back) * w, x = Math.cos(back) * w;
                light.beam(
                    TechniqueLight.SPARK,
                    lead && j % 3 == 0 ? 0xFFD798 : 0x96F3FF,
                    (lead ? .8 : .47) * gain,
                    dx * start + ca * c + sa * sb * s,
                    height + sb * start + cb * s,
                    dz * start + sa * c - ca * sb * s,
                    dx * end + ca * x + sa * sb * y,
                    height + sb * end + cb * y,
                    dz * end + sa * x - ca * sb * y,
                    lead ? .034 : .029,
                    .048);
            }
        }
    }

    private static final Path[] PATHS = paths();

    private static Path[] paths() {
        Path[] paths = new Path[BANK.length];
        for (int i = 0; i < paths.length; i++) paths[i] = new Path(BANK[i]);
        return paths;
    }

    static void draw(Subject actor, double tick, boolean firstPerson, double distanceSquared) {
        if (tick < CourtClock.STOP || tick >= 122) return;
        try (GlScope ignored = new GlScope()) {
            GL11.glPushMatrix();
            try {
                boolean distant = !firstPerson && distanceSquared > 22 * 22;
                GL11.glDisable(GL11.GL_FOG);
                GL11.glDisable(GL11.GL_CULL_FACE);
                GL11.glDisable(GL11.GL_ALPHA_TEST);
                GL11.glDisable(GL11.GL_LIGHTING);
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                GL11.glTranslated(
                    actor.x() - RenderManager.renderPosX,
                    actor.feet() - RenderManager.renderPosY,
                    actor.z() - RenderManager.renderPosZ);
                GL11.glRotatef(-actor.yaw(), 0, 1, 0);
                if (distanceSquared < 48 * 48) {
                    CourtFront.ground(tick, distant);
                    double stop = ease(1 - (tick - CourtClock.STOP) / 8);
                    double release = tick < CourtClock.RESUME ? 0 : ease(1 - (tick - CourtClock.RESUME) / 6);
                    if (stop + release > .002 && !CourtStillness.captured())
                        try (TechniqueLight light = TechniqueLight.begin(tick)) {
                            // World floor only. The blades in the optical near field must never cast room-sized lights.
                            double r = stop > 0 ? 2.35 + 3 * (1 - stop) : 2.27 + 2.63 * (1 - release);
                            for (int sign = -1; sign <= 1; sign += 2) light
                                .pulse(release > 0 ? 0xFFE7B3 : ICE, .54 * stop + release, r * sign, .36, r, .73, 2.8);
                        }
                }
                if (tick <= 49) return;
                GL11.glTranslated(0, actor.eye(), 0);
                GL11.glRotatef(actor.pitch(), 1, 0, 0);
                GL11.glEnable(GL11.GL_DEPTH_TEST);
                GL11.glDepthMask(true);
                GL11.glDisable(GL11.GL_BLEND);
                tick = sampleTime(tick);
                Tessellator t = Tessellator.instance;
                if (tick < CourtClock.RESUME + (firstPerson ? 4 : 12)) {
                    t.startDrawing(GL11.GL_TRIANGLES);
                    t.setBrightness(0xF000F0);
                    for (int i = 0; i < BANK.length; i++) {
                        if (distant && (i & 1) != 0) continue;
                        blade(t, i, tick, firstPerson, distant);
                    }
                    boolean bound = firstPerson && CourtStillness.steel(actor, tick)
                        || !distant && TechniqueMaterial.STEEL.bind(tick, ease(1 - Math.abs(tick - 108.5) / 3.5));
                    try {
                        t.draw();
                    } finally {
                        if (bound) ShaderProgram.unbind();
                    }
                }
                if (!distant) {
                    if (tick <= 70) sockets(t, tick);
                    if (tick < CourtClock.RESUME + 6) {
                        GL11.glDepthMask(false);
                        GL11.glEnable(GL11.GL_BLEND);
                        try (TechniqueLight light = TechniqueLight.begin(tick)) {
                            for (int i = 0; i < PATHS.length; i++) PATHS[i].wake(light, i, tick, firstPerson);
                        }
                    }
                }
            } finally {
                GL11.glPopMatrix();
            }
        }
    }

    private static void sockets(Tessellator b, double tick) {
        GL11.glDepthMask(false);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        b.startDrawingQuads();
        b.setBrightness(0xF000F0);
        for (int i = 0; i < BANK.length; i++) {
            double[] key = BANK[i];
            Path p = PATHS[i];
            double sa = p.sa, ca = p.ca, sb = p.sb, cb = p.cb;
            double y = baseHeight(i, key[5]);
            double strength = ease((tick - 49 - i % 4) / 6) * ease((key[6] + 4 - tick) / 4);
            if (strength < .005) continue;
            double radius = 1.31 * strength;
            double x = -sa * cb * key[5], z = ca * cb * key[5];
            for (int j = 0; j < 24; j++) {
                if (j % 8 == 7) continue;
                double left = j * Math.PI / 12 + key[7], right = left + Math.PI / 12;
                double u = Math.cos(left), v = Math.sin(left), m = Math.cos(right), n = Math.sin(right);
                for (int k = 0; k < 4; k++) {
                    double width = k < 2 ? radius : radius * .87;
                    double sx = k == 1 || k == 2 ? m : u;
                    double sy = k == 1 || k == 2 ? n : v;
                    b.setColorRGBA_I(k < 2 ? RIM : JADE, (int) (strength * (k < 2 ? 222 : 24)));
                    b.addVertex(
                        x + width * (ca * sx + sa * sb * sy),
                        y + key[5] * sb + width * cb * sy,
                        z + width * (sa * sx - ca * sb * sy));
                }
            }
        }
        b.draw();
    }

    // The strike catches first at the point. Reflected light runs back towards the hilt as it passes.
    static int facet(double age, double z) {
        if (age < 0 || age >= 3) return JADE;
        double glow = 1 - ease(Math.abs(age - .43 * z) / .96);
        int r = (int) ((JADE >> 16) + glow * ((ICE >> 16) - (JADE >> 16)));
        int g = (int) ((JADE >> 8 & 255) + glow * ((ICE >> 8 & 255) - (JADE >> 8 & 255)));
        int b = (int) ((JADE & 255) + glow * ((ICE & 255) - (JADE & 255)));
        return r << 16 | g << 8 | b;
    }

    private static void blade(Tessellator t, int index, double tick, boolean eyes, boolean distant) {
        double[] key = BANK[index];
        double start = 49 + index % 4;
        double age = tick - CourtClock.RESUME;
        double u = unit((tick - key[6]) / 8);
        double gain = ease((tick - start) / (key[6] - 1 - start)) * (1 - ease((age - 3) / (5 + index % 5)));
        if (gain < .001) return;
        double scale = gain * key[4] * (1 + .33 * (1 - ease(u)));
        double width = scale * (index == LEAD ? .56 : 1);
        double roll = roll(index, u);
        double sr = Math.sin(roll), cr = Math.cos(roll);
        double distance = stroke(index, tick, eyes);
        // The first-person near plane opens only on release. The sharp point passes
        // below the eye, the cross-guard then disappears behind it, never across the lens.
        double near = eyes && age >= 0 ? .24 + .52 * age : 0;
        if (near > 0 && distance + 4.99 * scale < near) return;
        if (near > 0) width *= (1 - .57 * ease(age / 1.08));
        Path path = PATHS[index];
        double base = baseHeight(index, distance);
        for (Vertex v : distant ? DISTANT : MESH) {
            double along = distance + scale * v.z;
            double aperture = near > 0 ? ease((along - near) / (.38 + near * .56)) : 1;
            double right = (cr * v.x - sr * v.y) * width * aperture;
            double up = (sr * v.x + cr * v.y) * width * aperture;
            t.setColorOpaque_I(v.color == JADE ? facet(age, v.z) : v.color);
            path.put(t, base, Math.max(near, along), right, up, v, eyes);
        }
    }
}
