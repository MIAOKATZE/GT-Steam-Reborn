// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.block;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Permanent canopy. Each species keeps its own hue even where two crowns meet. */
public final class BlockProsperityCanopyLeaves extends Block {

    private final String topTexture;
    private final int tint;
    @SideOnly(Side.CLIENT)
    private IIcon topIcon;

    public BlockProsperityCanopyLeaves(String name, String side, String top, int tint) {
        super(Material.leaves);
        setBlockName(name);
        setBlockTextureName(side);
        setHardness(0.2F);
        setStepSound(soundTypeGrass);
        this.topTexture = top;
        this.tint = tint;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister register) {
        super.registerBlockIcons(register);
        topIcon = topTexture == null ? blockIcon : register.registerIcon(topTexture);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int meta) {
        return side == 0 || side == 1 ? topIcon : blockIcon;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getBlockColor() {
        return tint;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getRenderColor(int meta) {
        return tint;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int colorMultiplier(IBlockAccess world, int x, int y, int z) {
        int local = world.getBiomeGenForCoords(x, z)
            .getBiomeFoliageColor(x, y, z);
        return canopyColor(tint, local);
    }

    // A single biome lookup per face. Keep three parts species colour to one part local foliage.
    static int canopyColor(int tint, int local) {
        int r = (3 * (tint >> 16 & 255) + (local >> 16 & 255)) >> 2;
        int g = (3 * (tint >> 8 & 255) + (local >> 8 & 255)) >> 2;
        int b = (3 * (tint & 255) + (local & 255)) >> 2;
        return r << 16 | g << 8 | b;
    }
}
