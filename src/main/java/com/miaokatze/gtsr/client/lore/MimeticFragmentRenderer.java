// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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

public final class MimeticFragmentRenderer extends AtlasGlintRenderer {

    // Packed 0xXY texels along the two fractures and the iris, ordered in the direction of the pulse.
    private static final int[] PRISM = { 0x0F, 0x1D, 0x2C, 0x3B, 0x18, 0x27, 0x35, 0x46, 0x54, 0x64, 0x84, 0x93, 0xA2,
        0xB1, 0xB0 };
    private static final int[] AMBER = { 0xF3, 0xE4, 0xC2, 0xB3, 0xA4, 0x95, 0xDB, 0xCA, 0xAB, 0x8A, 0x7C, 0x6E, 0x4C,
        0x3D, 0x2E };
    private static final int[] IRIS = { 0x87, 0x98, 0x77, 0xA7, 0x68, 0xB7, 0x58, 0xB6, 0x59, 0xC6, 0x49, 0xD6, 0x39 };

    private MimeticFragmentRenderer() {
        super(new GlintStyle(.45F, .88F, 1F, 1F, .85F, new double[] { .19, -.11 }, new float[] { -38, 24 }));
    }

    public static void register() {
        MinecraftForgeClient.registerItemRenderer(LoreRegistry.mimeticFragment, new MimeticFragmentRenderer());
    }

    @Override
    public void renderItem(ItemRenderType type, ItemStack item, Object... data) {
        if (item.getIconIndex() == null) return;
        boolean flat = type == ItemRenderType.INVENTORY;
        try (GlScope scope = new GlScope()) {
            if (type == ItemRenderType.EQUIPPED_FIRST_PERSON) {
                // Keep the whole shard in view. The base, glint and two texel faces share one transform.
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
            sweep(tess, flat, PRISM, 0x46EBFF, phase);
            sweep(tess, flat, AMBER, 0xFFB73E, phase + .48);
            sweep(tess, flat, IRIS, 0xFF783B, phase * 2);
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
