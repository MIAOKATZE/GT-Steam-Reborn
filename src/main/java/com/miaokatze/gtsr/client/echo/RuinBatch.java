// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import java.util.Arrays;
import java.util.IdentityHashMap;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.init.Blocks;
import net.minecraft.util.IIcon;

import org.joml.Matrix4d;
import org.lwjgl.opengl.GL11;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.client.encounter.TechniqueMaterial;
import com.miaokatze.gtsr.common.dimension.prosperity.architecture.RoyalArchitecture;
import com.miaokatze.gtsr.common.dimension.prosperity.architecture.RuinsArchitecture;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;
import com.miaokatze.miaokatzecore.client.render.GlScope;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * One opaque atlas pass for all three large displacements. Camera-facing box faces are selected in object space.
 * Small contact displacements still go through Core's BlockMotionRenderer and have an independent warning budget.
 */
@SideOnly(Side.CLIENT)
class RuinBatch {

    enum Skin {

        GRAPHITE,
        HULL,
        IRON,
        PILLAR,
        CAP,
        CHAIN,
        TRIM,
        HEARTH,
        CROWN,
        OATH,
        AMBER,
        ROOT,
        PATINA,
        PAVING,
        FERN,
        EMBER,
        MELT;

        IIcon texture() {
            Block block;
            int side = 2, meta = 0;
            switch (this) {
                case GRAPHITE, IRON, TRIM, PAVING -> {
                    block = RuinsArchitecture.get("masonry");
                    meta = this == GRAPHITE ? 1 : this == IRON ? 6 : this == TRIM ? 9 : 12;
                }
                case CAP, PILLAR -> {
                    block = RuinsArchitecture.get("cast_iron_pillar");
                    side = this == CAP ? 1 : 2;
                }
                case HULL -> block = RuinsArchitecture.get("rust_riveted_plate");
                case CHAIN -> block = RuinsArchitecture.get("suspended_chain");
                case HEARTH -> block = RoyalArchitecture.get("heartwood");
                case CROWN -> block = RoyalArchitecture.get("crownwood");
                case OATH -> block = RoyalArchitecture.get("oathwood");
                case AMBER -> block = RoyalArchitecture.get("amber_lattice");
                case ROOT -> block = RoyalArchitecture.get("rootstone");
                case PATINA -> block = RoyalArchitecture.get("patina_mosaic");
                case FERN -> block = RoyalArchitecture.get("crown_fern");
                case MELT -> {
                    block = Blocks.lava;
                    side = 1;
                }
                default -> block = Blocks.glowstone;
            }
            IIcon icon = block == null ? null : block.getIcon(side, meta);
            return icon != null ? icon : Blocks.stone.getIcon(1, 0);
        }
    }

    private static final int LIMIT = 6144;
    private final IIcon[] icons = new IIcon[Skin.values().length];
    private Minecraft mc;
    private float partial;
    private int quads;
    private boolean clipped, passThrough, feathered;
    private final IdentityHashMap<BlockMotionSample, Boolean> displaced = new IdentityHashMap<>();
    int dropped, tiles;
    private double originX, originY, originZ, x, y, z, ux, uz, fx, fz;
    private Tessellator buffer;
    private GlScope scope;
    private boolean shaded;
    final Matrix4d transform = new Matrix4d();
    double eyeX, eyeY, eyeZ;
    int detail;

    void clear() {
        Arrays.fill(icons, null);
    }

    IIcon icon(Skin skin) {
        int i = skin.ordinal();
        if (icons[i] == null) icons[i] = skin.texture();
        return icons[i];
    }

    void prepare(Minecraft client, double ox, double oy, double oz, float p) {
        mc = client;
        partial = p;
        originX = ox;
        originY = oy;
        originZ = oz;
        quads = dropped = tiles = 0;
        feathered = false;
    }

    void frame(BattlefieldScenes.Scene scene) {
        clipped = false;
        passThrough = cutsNearCamera(scene);
        ux = scene.ux;
        uz = scene.uz;
        fx = scene.fx;
        fz = scene.fz;
        x = scene.x - originX;
        y = scene.y - originY;
        z = scene.z - originZ;
        double dx = ActiveRenderInfo.objectX - x, dz = ActiveRenderInfo.objectZ - z;
        eyeX = dx * ux + dz * uz;
        eyeY = ActiveRenderInfo.objectY - y;
        eyeZ = dx * fx + dz * fz;
        detail = Math.max(mc.gameSettings.particleSetting, dx * dx + dz * dz > 52 * 52 ? 2 : 0);
    }

    int vertices() {
        return quads * 4;
    }

    boolean full() {
        if (quads <= LIMIT - 3) return false;
        if (!clipped) dropped++;
        clipped = true;
        return true;
    }

    private void start() {
        scope = new GlScope();
        mc.entityRenderer.enableLightmap(partial);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, .1F);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDepthMask(true);
        GL11.glShadeModel(GL11.GL_SMOOTH);
        mc.getTextureManager()
            .bindTexture(TextureMap.locationBlocksTexture);
        shaded = TechniqueMaterial.blocks();
        Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        buffer = tess;
    }

    void finish() {
        try {
            if (buffer != null) {
                if (feathered) {
                    GL11.glEnable(GL11.GL_BLEND);
                    GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                }
                buffer.draw();
            }
        } finally {
            tiles = displaced.size();
            displaced.clear();
            buffer = null;
            try {
                if (scope != null) {
                    try {
                        if (shaded) ShaderProgram.unbind();
                        shaded = false;
                        mc.entityRenderer.disableLightmap(partial);
                    } finally {
                        scope.close();
                    }
                }
            } finally {
                scope = null;
                mc = null;
            }
        }
    }

    static int color(int rgb, double shade, double heat) {
        int r = Math.min(255, (int) ((rgb >> 16 & 255) * shade + heat * 135));
        int g = Math.min(255, (int) ((rgb >> 8 & 255) * shade * (1 - .28 * heat) + heat * 40));
        int b = Math.min(255, (int) ((rgb & 255) * shade * (1 - .5 * heat) + heat * 13));
        return r << 16 | g << 8 | b;
    }

    // A cool bevel on the pulled face only. The two endpoints shared by adjacent cuts use the same height.
    static int foldTint(int rgb, double shade, double height) {
        double q = Math.min(1, Math.max(0, height * .145));
        int r = (int) ((rgb >> 16 & 255) * shade * (1 - .22 * q));
        int g = Math.min(255, (int) ((rgb >> 8 & 255) * shade * (1 + .16 * q)));
        int b = Math.min(255, (int) ((rgb & 255) * shade * (1 + .28 * q)));
        return r << 16 | g << 8 | b;
    }

    void face(int light) {
        if (buffer == null) start();
        buffer.setBrightness(light);
        quads++;
    }

    static boolean cutsNearCamera(BattlefieldScenes.Scene scene) {
        return scene instanceof CreaseScene || scene instanceof RoyalScene
            || scene instanceof CourtScene
            || scene instanceof EclipsePaving
            || scene instanceof SunderScene;
    }

    /** Opaque at a distance. The closed verdict sphere has its own eye cavity and never enters this path. */
    static int coverage(double squaredDistance) {
        if (squaredDistance >= 19.8025) return 255;
        if (squaredDistance <= 2.4025) return 0;
        double q = (squaredDistance - 2.4025) / 17.4;
        return (int) Math.round(255 * q * q * (3 - 2 * q));
    }

    void vertex(IIcon icon, double px, double py, double pz, double u, double v, int color) {
        Matrix4d m = transform;
        double a = m.m00() * px + m.m10() * py + m.m20() * pz + m.m30();
        double h = m.m01() * px + m.m11() * py + m.m21() * pz + m.m31();
        double b = m.m02() * px + m.m12() * py + m.m22() * pz + m.m32();
        int alpha = 255;
        if (passThrough) {
            double dx = a - eyeX, dy = h - eyeY, dz = b - eyeZ;
            alpha = coverage(dx * dx + dy * dy + dz * dz);
            feathered |= alpha < 255;
        }
        buffer.setColorRGBA_I(color, alpha);
        buffer.addVertexWithUV(
            x + ux * a + fx * b,
            y + h,
            z + uz * a + fz * b,
            icon.getInterpolatedU(.025 + u * 15.95),
            icon.getInterpolatedV(.025 + v * 15.95));
    }

    /** Double-sided cutout. The fern keeps its native atlas alpha even through the fallback path. */
    void card(Skin skin, double width, double height, int color) {
        if (full() || width < .003 || height < .003) return;
        IIcon tex = icon(skin);
        face(0xD000F0);
        double w = .5 * width, h = .5 * height;
        vertex(tex, -w, -h, 0, 0, 1, color);
        vertex(tex, -w, h, 0, 0, 0, color);
        vertex(tex, w, h, 0, 1, 0, color);
        vertex(tex, w, -h, 0, 1, 1, color);
    }

    /** Paired top and underside positions on the same two transverse cuts, in a translated local frame. */
    void slab(BlockMotionSample tile, double width, double v0, double v1, double y0, double z0, double y1, double z1,
        double h0, double d0, double h1, double d1) {
        if (full()) return;
        if (tile != null && Math.max(y0, y1) > .02) displaced.put(tile, Boolean.TRUE);
        double a = width * .5, dx = eyeX - transform.m30();
        double dy = eyeY - transform.m31() - y0, dz = eyeZ - transform.m32() - z0;
        boolean top = dy * (z1 - z0) >= dz * (y1 - y0);
        int rgb = tile == null ? 0xFFFFFF : tile.color;
        int light = tile == null ? 0xB000B0 : tile.packedLight;
        int lifted = (int) Math.min(112, 15 * Math.max(0, Math.max(y0, y1)));
        light = (light & 0xFFFF0000) | Math.max(112 + lifted, light & 0xFFFF);
        IIcon tex = tile == null ? icon(Skin.PAVING) : tile.icon(top ? 1 : 0);
        double up = (z1 - z0) / Math.max(.00001, Math.hypot(y1 - y0, z1 - z0));
        double shade = top ? .80 + .20 * up : .64 - .09 * up;
        int first = foldTint(rgb, shade, y0), last = foldTint(rgb, shade, y1);
        face(light);
        vertex(tex, -a, top ? y0 : h0, top ? z0 : d0, 0, v0, first);
        vertex(tex, a, top ? y0 : h0, top ? z0 : d0, 1, v0, first);
        vertex(tex, a, top ? y1 : h1, top ? z1 : d1, 1, v1, last);
        vertex(tex, -a, top ? y1 : h1, top ? z1 : d1, 0, v1, last);
        if (Math.abs(dx) <= a) return;
        double q = Math.copySign(a, dx);
        tex = tile == null ? icon(Skin.PAVING) : tile.icon(dx > 0 ? 5 : 4);
        int shoulder = foldTint(rgb, .73, Math.max(y0, y1)), root = color(rgb, .42, 0);
        face(light);
        vertex(tex, q, y0, z0, v0, 0, shoulder);
        vertex(tex, q, y1, z1, v1, 0, shoulder);
        vertex(tex, q, h1, d1, v1, 1, root);
        vertex(tex, q, h0, d0, v0, 1, root);
    }

    /** transform contains only translation and rotation. Dimensions stay separate so face culling is exact. */
    void box(Skin skin, BlockMotionSample tile, double width, double height, double depth, double shade, double heat) {
        box(skin, tile, width, height, depth, shade, heat, 0, 1);
    }

    void box(Skin skin, BlockMotionSample tile, double width, double height, double depth, double shade, double heat,
        double v0, double v1) {
        if (full()) return;
        if (tile != null && height >= .4 && transform.m31() + height * .5 > .02) displaced.put(tile, Boolean.TRUE);
        double a = .5 * width, h = .5 * height, b = .5 * depth;
        Matrix4d m = transform;
        double dx = eyeX - m.m30(), dy = eyeY - m.m31(), dz = eyeZ - m.m32();
        double cx = dx * m.m00() + dy * m.m01() + dz * m.m02();
        double cy = dx * m.m10() + dy * m.m11() + dz * m.m12();
        double cz = dx * m.m20() + dy * m.m21() + dz * m.m22();
        int rgb = tile == null ? 0xFFFFFF : tile.color;
        int light = tile == null ? 0xB000B0 : tile.packedLight;
        int blockLight = Math.max(light & 0xFFFF, Math.min(240, 112 + (int) (168 * heat)));
        light = (light & 0xFFFF0000) | blockLight;
        if (Math.abs(cy) > h) {
            double q = cy > 0 ? h : -h;
            IIcon tex = tile == null ? icon(skin) : tile.icon(cy > 0 ? 1 : 0);
            int tint = color(rgb, shade * (.79 + .21 * (cy > 0 ? m.m11() : -m.m11())), heat);
            face(light);
            vertex(tex, -a, q, -b, 0, v0, tint);
            vertex(tex, a, q, -b, 1, v0, tint);
            vertex(tex, a, q, b, 1, v1, tint);
            vertex(tex, -a, q, b, 0, v1, tint);
        }
        if (Math.abs(cx) > a) {
            double q = cx > 0 ? a : -a;
            IIcon tex = tile == null ? icon(skin) : tile.icon(cx > 0 ? 5 : 4);
            int tint = color(rgb, shade * (.70 + .22 * (cx > 0 ? m.m01() : -m.m01())), heat);
            face(light);
            vertex(tex, q, -h, -b, v0, 1, tint);
            vertex(tex, q, h, -b, v0, 0, tint);
            vertex(tex, q, h, b, v1, 0, tint);
            vertex(tex, q, -h, b, v1, 1, tint);
        }
        if (Math.abs(cz) > b) {
            double q = cz > 0 ? b : -b;
            IIcon tex = tile == null ? icon(skin) : tile.icon(cz > 0 ? 3 : 2);
            int tint = color(rgb, shade * (.83 + .17 * (cz > 0 ? m.m21() : -m.m21())), heat);
            face(light);
            vertex(tex, -a, -h, q, 0, 1, tint);
            vertex(tex, -a, h, q, 0, 0, tint);
            vertex(tex, a, h, q, 1, 0, tint);
            vertex(tex, a, -h, q, 1, 1, tint);
        }
    }
}
