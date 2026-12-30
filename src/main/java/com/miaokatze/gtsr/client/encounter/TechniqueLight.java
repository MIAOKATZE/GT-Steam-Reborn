// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.DynamicTexture;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Local, depth-tested streaks. One sheet and one tessellator batch for every strand of a cast.
 * Callers own the GlScope and model transform. The compatibility path keeps the same energy
 * profile when another renderer owns the shader program.
 */
@SideOnly(Side.CLIENT)
public final class TechniqueLight implements AutoCloseable {

    public static final int RAY = 0, EDGE = 1, ARC = 2, PRISM = 3, FLARE = 4, SPARK = 5, HEAT = 6, SPORE = 7;
    // Half-texel centres with a two-row gutter between adjacent profiles. See light.frag.
    static final int WIDTH = 128, ROWS = 64, STYLES = 8;
    private static final TechniqueLight STREAM = new TechniqueLight();
    private static DynamicTexture sheet;
    private static int atlasDraws, vertices;
    private boolean shaded, hidden, active, transformed;
    private int size;
    private double stamp;

    private TechniqueLight() {}

    public static int atlasDraws() {
        return atlasDraws;
    }

    public static int vertices() {
        return vertices;
    }

    static void release() {
        if (sheet != null) sheet.deleteGlTexture();
        sheet = null;
        atlasDraws = vertices = 0;
    }

    /** An analytic point-spread profile, evaluated just once on first use after a resource change. */
    private static double lobe(double r2) {
        return 1 / (1 + r2 * (1 + .35 * r2));
    }

    static int sample(int style, double along, double across) {
        double x = 2 * along - 1, d = Math.abs(across), s = d * d;
        double halo = lobe(14 * s), hot = lobe(310 * s), remaining = 1 - along;
        double mask = 1 - BossRigMotion.smooth((d - .7) / .3);
        int rgb = 0xffffff;
        double power;
        switch (style) {
            case ARC -> {
                double wire = d - .38;
                power = (.75 * hot + .39 * halo + .18 * lobe(wire * wire * 210)) * remaining * (1.1 - .36 * along);
            }
            case PRISM -> {
                // Dichroic facets flank the white needle. The centre leads the split reflection.
                double rim = d - (.08 + along * .46);
                double shoulder = lobe(130 * rim * rim);
                if (d > .12) rgb = across < 0 ? 0xb09aff : 0x84efff;
                power = (.85 * hot + .36 * halo + .53 * shoulder) * (1 - along * along);
            }
            case SPARK -> power = (.77 * hot + .52 * halo) * remaining * remaining;
            case SPORE, FLARE -> {
                double q = x * x + s;
                if (q >= 1) return 0x00ffffff;
                mask = (1 - q) * (1 - q);
                if (style == SPORE) {
                    double ring = q - .112;
                    power = .91 * lobe(q * 21) + .46 * lobe(q * 2) + .28 * lobe(680 * ring * ring);
                } else {
                    power = .55 * lobe(q * 11) + .66 * lobe(q * 180) + .55 * lobe(470 * s) + .32 * lobe(220 * x * x);
                }
            }
            case EDGE -> power = .84 * lobe(s * 420) + .41 * lobe(s * 23);
            case HEAT -> {
                rgb = d < .14 ? 0xfff9da : 0xff9b4a;
                power = .76 * lobe(s * 80) + .47 * lobe(s * 6);
            }
            default -> power = .76 * hot + .46 * halo;
        }
        return (int) (255 * Math.min(1, power * mask) + .5) << 24 | rgb;
    }

    private static void bindSheet() {
        if (sheet != null) {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, sheet.getGlTextureId());
            return;
        }
        sheet = new DynamicTexture(WIDTH, ROWS * STYLES);
        int[] data = sheet.getTextureData();
        for (int y = 0; y < STYLES * ROWS; y++) {
            double across = ((y % ROWS + .5) - ROWS * .5) / 29;
            for (int x = 0; x < WIDTH; x++) {
                data[y * WIDTH + x] = sample(y / ROWS, x / (double) (WIDTH - 1), across);
            }
        }
        sheet.updateDynamicTexture();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, sheet.getGlTextureId());
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }

    public static TechniqueLight begin(double tick) {
        TechniqueLight s = STREAM;
        if (s.active) throw new IllegalStateException("Nested light pass");
        s.stamp = tick;
        s.transformed = false;
        s.hidden = SingularityShaderCompat.isRenderingShadowPass();
        s.active = true;
        s.size = 0;
        return s;
    }

    private void start() {
        FineRuneRenderer.unlit();
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glMatrixMode(GL11.GL_TEXTURE);
        GL11.glLoadIdentity();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        bindSheet();
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
        Tessellator.instance.startDrawingQuads();
        shaded = TechniqueMaterial.LIGHT.bind(stamp, 1);
    }

    @Override
    public void close() {
        active = false;
        if (size == 0) return;
        try {
            Tessellator.instance.draw();
            if (!shaded) atlasDraws++;
            vertices += size;
        } finally {
            if (shaded) ShaderProgram.unbind();
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        }
    }

    public static boolean volumeReady() {
        return WorldRadiance.ready();
    }

    private boolean volume(int style, int rgb, double energy, double ax, double ay, double az, double mx, double my,
        double mz, double bx, double by, double bz, double radius, double reach) {
        if (hidden || energy <= .002 || radius <= .002) return true;
        if (!WorldRadiance.ready()) return false;
        if (!transformed) {
            WorldRadiance.model();
            transformed = true;
        }
        WorldRadiance.add(style, rgb, energy, ax, ay, az, mx, my, mz, bx, by, bz, radius, reach);
        return true;
    }

    /** All three emitters use the current world transform. Radius is in blocks, reach limits surface illumination. */
    public void pulse(int rgb, double energy, double x, double y, double z, double radius, double reach) {
        if (!volume(WorldRadiance.POINT, rgb, energy, x, y, z, x, y, z, x, y, z, radius, reach))
            beam(SPORE, rgb, energy, x, y - radius, z, x, y + radius, z, radius, radius);
    }

    public void tube(int style, int rgb, double energy, double ax, double ay, double az, double bx, double by,
        double bz, double radius, double reach) {
        if (!volume(style, rgb, energy, ax, ay, az, ax, ay, az, bx, by, bz, radius, reach))
            beam(style, rgb, energy, ax, ay, az, bx, by, bz, radius, radius);
    }

    /** M is the true halfway point of a moving joint, not a Bezier control point. */
    public void curve(int style, int rgb, double energy, double ax, double ay, double az, double mx, double my,
        double mz, double bx, double by, double bz, double radius, double reach) {
        if (!volume(style + WorldRadiance.CURVE, rgb, energy, ax, ay, az, mx, my, mz, bx, by, bz, radius, reach)) {
            beam(style, rgb, energy, ax, ay, az, mx, my, mz, radius, radius, 0, .5);
            beam(style, rgb, energy, mx, my, mz, bx, by, bz, radius, radius, .5, 1);
        }
    }

    /** Pass longitudinal distance from the head (0..1), then signed transverse distance (-1..1). */
    public void vertex(int style, int rgb, double alpha, double x, double y, double z, double along, double across) {
        if (hidden) return;
        if (size == 0) start();
        Tessellator b = Tessellator.instance;
        b.setColorRGBA_I(rgb, (int) Math.max(0, Math.min(255, 255 * alpha + .5)));
        double u = (.5 + (WIDTH - 1) * Math.min(1, Math.max(0, along))) / WIDTH;
        double v = ((style + .5) * ROWS + Math.min(1, Math.max(-1, across)) * 29) / (STYLES * ROWS);
        b.addVertexWithUV(x, y, z, u, v);
        size++;
    }

    public void beam(int style, int rgb, double alpha, double x, double y, double z, double u, double v, double w,
        double start, double end) {
        beam(style, rgb, alpha, x, y, z, u, v, w, start, end, 0, 1);
    }

    public void beam(int style, int rgb, double alpha, double x, double y, double z, double u, double v, double w,
        double start, double end, double t0, double t1) {
        if (hidden || alpha < .002 || start <= 0 && end <= 0) return;
        double dx = u - x, dy = v - y, dz = w - z;
        double r2 = dx * dx + dz * dz, length = Math.sqrt(r2 + dy * dy);
        if (length < .0001) return;
        double flat = Math.sqrt(r2);
        double right = flat < .0001 ? 1 : dz / flat, side = flat < .0001 ? 0 : -dx / flat;
        // Normalize by the number of crossed planes. A perpendicular view can see both.
        double a = alpha * .73;
        strip(style, rgb, a, x, y, z, u, v, w, right, 0, side, start, end, t0, t1);
        strip(
            style,
            rgb,
            a,
            x,
            y,
            z,
            u,
            v,
            w,
            side * dy / length,
            flat / length,
            -right * dy / length,
            start,
            end,
            t0,
            t1);
    }

    private void strip(int style, int rgb, double alpha, double x, double y, double z, double u, double v, double w,
        double dx, double dy, double dz, double start, double end, double t0, double t1) {
        vertex(style, rgb, alpha, x + start * dx, y + start * dy, z + start * dz, t0, 1);
        vertex(style, rgb, alpha, x - start * dx, y - start * dy, z - start * dz, t0, -1);
        vertex(style, rgb, alpha, u - end * dx, v - end * dy, w - end * dz, t1, -1);
        vertex(style, rgb, alpha, u + end * dx, v + end * dy, w + end * dz, t1, 1);
    }
}
