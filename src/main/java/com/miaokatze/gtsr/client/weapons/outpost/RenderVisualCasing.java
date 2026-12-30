// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons.outpost;

/**
 * Adapted from GT-Outpost by MiaoKatze, originally AGPL-3.0-or-later.
 * Original algorithms retained; portable networking/pose replaces turret context.
 */
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.model.IModelCustom;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.client.weapons.WeaponModelLoader;

public final class RenderVisualCasing extends Render {

    private static final ResourceLocation TEXTURE = new ResourceLocation("gtsr:textures/weapons/casing.png");

    public void doRender(Entity e, double x, double y, double z, float yaw, float partial) {
        IModelCustom model = WeaponModelLoader.casing();
        if (model == null) return;
        try (GlScope scope = new GlScope()) {
            GL11.glTranslatef((float) x, (float) y, (float) z);
            float ry = e.prevRotationYaw + MathHelper.wrapAngleTo180_float(e.rotationYaw - e.prevRotationYaw) * partial;
            GL11.glRotatef(ry, 0, 1, 0);
            // The side belt carries 40 and 92 model-unit diameters. Match the two spent case mouths.
            boolean heavy = e.getEntityData()
                .getBoolean("gtsr.heavyCasing");
            float radiusScale = heavy ? 1.21F : .52F;
            GL11.glScalef(radiusScale, radiusScale, heavy ? 1.44F : .92F);
            GL11.glColor4f(1, 1, 1, 1);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            net.minecraft.client.Minecraft.getMinecraft()
                .getTextureManager()
                .bindTexture(TEXTURE);
            model.renderAll();
        }
    }

    protected ResourceLocation getEntityTexture(Entity e) {
        return TEXTURE;
    }
}
