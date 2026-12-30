// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.lore;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.MinecraftForgeClient;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;
import com.miaokatze.miaokatzecore.api.itemfx.GlintStyle;
import com.miaokatze.miaokatzecore.client.itemfx.AtlasGlintRenderer;
import com.miaokatze.miaokatzecore.client.render.GlScope;

public final class CausalFragmentRenderer extends AtlasGlintRenderer {

    // Packed 0xXY texels in pulse order on the two 16px sprites.
    private static final int[] PRISM = { 0x28, 0x26, 0x46, 0x45, 0x55, 0x54, 0x73, 0x74, 0x83, 0x84, 0x93, 0xA3, 0xB2,
        0xC1 };
    private static final int[] AMBER = { 0xC4, 0xD7, 0xC9, 0xB8, 0xA7, 0xA8, 0x99, 0x89, 0x79, 0x6A, 0x5B, 0x4B, 0x3C,
        0x2C, 0x1D };
    private static final int[] IRIS = { 0x77, 0x87, 0x67, 0x86, 0x76, 0x96, 0x57, 0x95, 0x58, 0xA6, 0x47, 0x48 };
    private static final int[] HALO = { 0x70, 0x80, 0xA1, 0xB1, 0xC2, 0xD3, 0xE4, 0xE5, 0xF7, 0xF8, 0xEA, 0xEB, 0xDC,
        0xCD, 0xBE, 0xAE, 0x8F, 0x7F, 0x5E, 0x4E, 0x3D, 0x2C, 0x1B, 0x1A, 0x08, 0x07, 0x15, 0x14, 0x23, 0x32, 0x41,
        0x51 };
    private static final int[] FOLD = { 0x73, 0x64, 0x55, 0x46, 0x47, 0x48, 0x49, 0x5A, 0x6B, 0x7C, 0x8C, 0x9B, 0xAA,
        0xB9, 0xB8, 0xB7, 0xB6, 0xA5, 0x94, 0x83 };
    private static final int[] HEART = { 0x85, 0x86, 0x67, 0x97, 0x68, 0x98, 0x79, 0x89 };

    private final boolean core;

    private CausalFragmentRenderer(boolean core) {
        super(
            core ? new GlintStyle(.38F, .82F, .72F, 1F, .9F, new double[] { .08, -.14 }, new float[] { 45, -45 })
                : new GlintStyle(.45F, .88F, 1F, 1F, .85F, new double[] { .19, -.11 }, new float[] { -38, 24 }));
        this.core = core;
    }

    public static void register() {
        MinecraftForgeClient.registerItemRenderer(LoreRegistry.causalFragment, new CausalFragmentRenderer(false));
        MinecraftForgeClient.registerItemRenderer(LoreRegistry.heterogeneousCore, new CausalFragmentRenderer(true));
    }

    @Override
    public void renderItem(ItemRenderType type, ItemStack item, Object... data) {
        if (item.getIconIndex() == null) return;
        boolean flat = type == ItemRenderType.INVENTORY;
        try (GlScope scope = new GlScope()) {
            if (type == ItemRenderType.EQUIPPED_FIRST_PERSON) {
                // Keep the whole item in view. The base, glint and two texel faces share one transform.
                GL11.glTranslatef(.35F, .37F, 0);
                GL11.glScalef(.51F, .51F, .51F);
            }
            super.renderItem(type, item, data);
            if (!flat) {
                if (type == ItemRenderType.ENTITY) GL11.glTranslatef(-.5F, -.5F, 0);
                // ItemRenderer.renderItemIn2D starts at the bottom right of the sprite.
                GL11.glTranslatef(1, 1, 0);
                GL11.glScalef(-1F / 16, -1F / 16, 1);
            }
            OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDepthMask(false);
            GL11.glDepthFunc(GL11.GL_EQUAL);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);

            double phase = Minecraft.getSystemTime() % 3200L / 3200D;
            Tessellator tess = Tessellator.instance;
            tess.startDrawingQuads();
            if (core) {
                sweep(tess, flat, HALO, 0xFFD47D, phase);
                sweep(tess, flat, FOLD, 0x62E9DB, phase + .3);
                sweep(tess, flat, HEART, 0xBBFFF0, phase * 2);
            } else {
                sweep(tess, flat, PRISM, 0x46EBFF, phase);
                sweep(tess, flat, AMBER, 0xFFB73E, phase + .48);
                sweep(tess, flat, IRIS, 0xFF783B, phase * 2);
            }
            tess.draw();
        }
    }

    private static void sweep(Tessellator tess, boolean flat, int[] path, int rgb, double phase) {
        for (int i = 0; i < path.length; i++) {
            double t = phase - .6 * i / path.length;
            double glow = Math.max(0, 1 - 5 * Math.abs(t - Math.rint(t)));
            int x = path[i] >> 4;
            int y = path[i] & 15;
            tess.setColorRGBA_I(rgb, 20 + (int) (215 * glow * glow));
            pixel(tess, x, y, 0);
            if (!flat) pixel(tess, x, y, -.0625);
        }
    }

    private static void pixel(Tessellator tess, int x, int y, double z) {
        tess.addVertex(x, y, z);
        tess.addVertex(x, y + 1, z);
        tess.addVertex(x + 1, y + 1, z);
        tess.addVertex(x + 1, y, z);
    }
}
