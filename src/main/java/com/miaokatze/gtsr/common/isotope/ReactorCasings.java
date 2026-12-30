// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.isotope;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.common.util.ForgeDirection;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.enums.Textures;
import gregtech.api.render.TextureFactory;
import gregtech.api.util.GTUtility;
import gregtech.common.blocks.BlockCasingsAbstract;
import gregtech.common.blocks.ItemCasings;
import gregtech.common.blocks.MaterialCasings;

public final class ReactorCasings extends BlockCasingsAbstract {

    public static ReactorCasings block;
    private IIcon[][][] icons;

    private ReactorCasings() {
        super(ItemCasings.class, "gtsr.isotope.casing", MaterialCasings.INSTANCE);
    }

    public static void install() {
        block = new ReactorCasings();
        GTUtility.addTexturePage((byte) 124);
        for (int i = 0; i < 3; i++) {
            Textures.BlockIcons.setCasingTextureForId(block.getTextureIndex(i), TextureFactory.of(block, i));
        }
    }

    @Override
    public int getTextureIndex(int meta) {
        return (124 << 7) + 2 + meta;
    }

    @Override
    public int colorMultiplier(IBlockAccess world, int x, int y, int z) {
        return 0xffffff;
    }

    @Override
    public int getRenderType() {
        return 0;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister registry) {
        icons = new IIcon[3][3][256];
        for (int meta = 0; meta < 3; meta++) {
            for (int face = 0; face < 3; face++) {
                for (int mask = 0; mask < 256; mask++) {
                    if (normalize(mask) == mask) icons[meta][face][mask] = registry
                        .registerIcon("gtsr:isotope/" + meta + "_" + face + "_" + mask);
                }
            }
        }
    }

    static int normalize(int mask) {
        int sides = mask & 15;
        return sides | ((sides & 5) == 5 ? mask & 16 : 0)
            | ((sides & 6) == 6 ? mask & 32 : 0)
            | ((sides & 9) == 9 ? mask & 64 : 0)
            | ((sides & 10) == 10 ? mask & 128 : 0);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int meta) {
        return icons[meta >= 0 && meta < 3 ? meta : 0][family(side)][0];
    }

    private static int family(int side) {
        return side == 1 ? 1 : side == 0 ? 2 : 0;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(IBlockAccess world, int x, int y, int z, int side) {
        int meta = world.getBlockMetadata(x, y, z);
        if (meta >= 3) return getIcon(side, 0);
        ForgeDirection normal = ForgeDirection.getOrientation(side);
        int mask = 0;
        for (int i = 0; i < 8; i++) {
            int bit = 1 << i;
            if (i >= 4 && (normalize(mask | bit) & bit) == 0) continue;
            int u = i == 2 || i == 3 ? 0 : (i & 1) == 0 ? -1 : 1;
            int v = i < 2 ? 0 : i == 3 || i >= 6 ? -1 : 1;
            if (side == 2 || side == 5) u = -u;
            int a = x + (side >= 4 ? 0 : u);
            int b = y + (side < 2 ? 0 : v);
            int c = z + (side >= 4 ? u : side < 2 ? -v : 0);
            if (world.getBlock(a, b, c) == this && world.getBlockMetadata(a, b, c) == meta
                && world.isAirBlock(a + normal.offsetX, b + normal.offsetY, c + normal.offsetZ)) mask |= bit;
        }
        return icons[meta][family(side)][mask];
    }
}
