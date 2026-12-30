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

/** Stable four-bit palette. The three illuminated inlays need no tile entities or scheduled updates. */
public final class BlockRuinsMasonry extends Block {

    public static final int META_COUNT = 16;

    @SideOnly(Side.CLIENT)
    private IIcon[] icons;

    public BlockRuinsMasonry() {
        super(Material.rock);
        setBlockName("Ruins_masonry");
        setHardness(3F);
        setResistance(8F);
        setStepSound(soundTypeStone);
    }

    @Override
    public int damageDropped(int meta) {
        return BlockProsperitySurface.clampWithin(meta, META_COUNT);
    }

    @Override
    public int getLightValue(IBlockAccess world, int x, int y, int z) {
        int meta = world.getBlockMetadata(x, y, z);
        return meta == 8 ? 12 : meta == 13 ? 10 : meta == 14 ? 15 : 0;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister register) {
        icons = new IIcon[META_COUNT];
        for (int i = 0; i < META_COUNT; i++) icons[i] = register.registerIcon("gtsr:ruins_masonry_" + i);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int meta) {
        return icons[damageDropped(meta)];
    }
}
