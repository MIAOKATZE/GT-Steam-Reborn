// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntityUnsealedChest;

public final class UnsealedChestRenderer extends TileEntitySpecialRenderer {

    private static final ResourceLocation TEXTURE = new ResourceLocation(
        "gtsr",
        "textures/entity/royal_chest_unsealed.png");

    public void renderTileEntityAt(TileEntity tile, double x, double y, double z, float partial) {
        TileEntityUnsealedChest chest = (TileEntityUnsealedChest) tile;
        float angle = chest.prevLidAngle + (chest.lidAngle - chest.prevLidAngle) * partial;
        angle = 1 - (float) Math.pow(1 - angle, 3);
        try (GlScope scope = new GlScope()) {
            GL11.glTranslated(x + .5, y, z + .5);
            SealedChestRenderer.faceDirection(tile.getBlockMetadata());
            renderModel(angle, chest.getRewardTier());
        }
    }

    void renderModel(float angle) {
        renderModel(angle, 1);
    }

    private void renderModel(float angle, int tier) {
        bindTexture(TEXTURE);
        GL11.glColor4f(1, 1, 1, 1);
        RoyalChestModel.render(angle, tier);
    }
}
