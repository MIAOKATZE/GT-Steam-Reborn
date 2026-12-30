// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.block;

import net.minecraft.block.BlockRotatedPillar;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.util.IIcon;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Axis bits select bark or end grain. Existing vertical logs remain metadata zero. */
public final class BlockProsperityRustLog extends BlockRotatedPillar {

    private final String endTexture;
    @SideOnly(Side.CLIENT)
    private IIcon endIcon;

    public BlockProsperityRustLog(String name, String side, String end) {
        super(Material.wood);
        setBlockName(name);
        setBlockTextureName(side);
        setHardness(2.0F);
        setStepSound(soundTypeWood);
        endTexture = end;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister register) {
        super.registerBlockIcons(register);
        endIcon = register.registerIcon(endTexture);
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected IIcon getSideIcon(int meta) {
        return blockIcon;
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected IIcon getTopIcon(int meta) {
        return endIcon;
    }

    @Override
    public int damageDropped(int meta) {
        return 0;
    }
}
