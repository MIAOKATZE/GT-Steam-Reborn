// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.blocks;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import com.miaokatze.gtsr.client.machinevisual.SteamComponentSprite;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.Dyes;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Textures.BlockIcons;
import gregtech.common.blocks.MaterialCasings;

public class BlockSteamComponent extends Block {

    public enum Palette {

        ALUMINIUM("Aluminium", "aluminium", "MACHINE_CASING_FROST_PROOF"),
        STAINLESS_STEEL("StainlessSteel", "stainlesssteel", "MACHINE_CASING_CLEAN_STAINLESSSTEEL"),
        TUNGSTEN_STEEL("TungstenSteel", "tungstensteel", "MACHINE_CASING_ROBUST_TUNGSTENSTEEL");

        private final String registryPrefix;
        private final String textureSuffix;
        private final String casingTexture;

        Palette(String registryPrefix, String textureSuffix, String casingTexture) {
            this.registryPrefix = registryPrefix;
            this.textureSuffix = textureSuffix;
            this.casingTexture = casingTexture;
        }
    }

    public enum Shape {

        PIPE("PipeCasing", "pipe"),
        GEARBOX("Gearbox", "gearbox"),
        FIREBOX("Firebox", "firebox");

        private final String registrySuffix;
        private final String texturePart;

        Shape(String registrySuffix, String texturePart) {
            this.registrySuffix = registrySuffix;
            this.texturePart = texturePart;
        }
    }

    private final Palette palette;
    private final Shape shape;

    public BlockSteamComponent(Palette palette, Shape shape) {
        super(MaterialCasings.INSTANCE);
        this.palette = palette;
        this.shape = shape;
        setBlockName(registryName());
        setHardness(5.0F);
        setResistance(10.0F);
        setHarvestLevel("wrench", 2);
        setStepSound(soundTypeMetal);
    }

    public final String registryName() {
        return palette.registryPrefix + shape.registrySuffix;
    }

    public final boolean isFirebox() {
        return shape == Shape.FIREBOX;
    }

    @Override
    public int getRenderType() {
        return GregTechAPI.sBlockCasings2.getRenderType();
    }

    @Override
    public void onBlockAdded(World world, int x, int y, int z) {
        if (GregTechAPI.isMachineBlock(this, world.getBlockMetadata(x, y, z))) {
            GregTechAPI.causeMachineUpdate(world, x, y, z);
        }
    }

    @Override
    public void breakBlock(World world, int x, int y, int z, Block block, int meta) {
        super.breakBlock(world, x, y, z, block, meta);
        if (GregTechAPI.isMachineBlock(this, meta)) {
            GregTechAPI.causeMachineUpdate(world, x, y, z);
        }
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister register) {
        String iconName = "gtsr:machine_casing_" + shape.texturePart + "_" + palette.textureSuffix;
        blockIcon = SteamComponentSprite.register(register, iconName, casingTexture(), shape, materialColor());
    }

    @SideOnly(Side.CLIENT)
    private int materialColor() {
        Materials material = switch (palette) {
            case ALUMINIUM -> Materials.Aluminium;
            case STAINLESS_STEEL -> Materials.StainlessSteel;
            case TUNGSTEN_STEEL -> Materials.TungstenSteel;
        };
        short[] color = material.getRGBA();
        return (color[0] & 255) << 16 | (color[1] & 255) << 8 | color[2] & 255;
    }

    @SideOnly(Side.CLIENT)
    public final String casingTexture() {
        return palette.casingTexture;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int meta) {
        if (isFirebox() && (side == 0 || side == 1)) {
            return switch (palette) {
                case ALUMINIUM -> BlockIcons.MACHINE_CASING_FROST_PROOF.getIcon();
                case STAINLESS_STEEL -> BlockIcons.MACHINE_CASING_CLEAN_STAINLESSSTEEL.getIcon();
                case TUNGSTEN_STEEL -> BlockIcons.MACHINE_CASING_ROBUST_TUNGSTENSTEEL.getIcon();
            };
        }
        return blockIcon;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getRenderColor(int meta) {
        return Dyes.MACHINE_METAL.toInt();
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int colorMultiplier(IBlockAccess world, int x, int y, int z) {
        return getRenderColor(0);
    }
}
