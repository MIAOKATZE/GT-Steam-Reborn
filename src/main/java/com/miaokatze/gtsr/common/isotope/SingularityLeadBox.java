// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.isotope;

import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gtPlusPlus.core.block.ModBlocks;

/** Delegates the lid, orientation, GUI factory and chest render type to GT++. */
public final class SingularityLeadBox extends BlockContainer {

    public static final String KEY = "singularity_lead_box";

    private SingularityLeadBox() {
        super(Material.iron);
        setBlockName("gtsr." + KEY);
        setBlockTextureName("miscutils:TileEntities/DecayablesChest_top");
        setHardness(5F);
        setResistance(1F);
        setCreativeTab(CreativeTabs.tabDecorations);
        setBlockBounds(1F / 16, 0, 1F / 16, 15F / 16, 14F / 16, 15F / 16);
    }

    public static void register() {
        GameRegistry.registerBlock(new SingularityLeadBox(), GlowingItem.class, KEY);
        GameRegistry.registerTileEntity(SingularityLeadTile.class, "gtsr:" + KEY);
    }

    public static final class GlowingItem extends ItemBlock {

        public GlowingItem(Block block) {
            super(block);
        }

        @Override
        @SideOnly(Side.CLIENT)
        public boolean hasEffect(ItemStack stack, int pass) {
            return true;
        }
    }

    @Override
    public TileEntity createNewTileEntity(World world, int meta) {
        return new SingularityLeadTile();
    }

    @Override
    public boolean isOpaqueCube() {
        return false;
    }

    @Override
    public boolean renderAsNormalBlock() {
        return false;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getRenderType() {
        return ModBlocks.blockDecayablesChest.getRenderType();
    }

    @Override
    public void onBlockPlacedBy(World w, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
        ModBlocks.blockDecayablesChest.onBlockPlacedBy(w, x, y, z, placer, stack);
    }

    @Override
    public boolean onBlockActivated(World w, int x, int y, int z, EntityPlayer player, int side, float a, float b,
        float c) {
        return ModBlocks.blockDecayablesChest.onBlockActivated(w, x, y, z, player, side, a, b, c);
    }

    @Override
    public void breakBlock(World w, int x, int y, int z, Block block, int meta) {
        if (!w.isRemote && w.getTileEntity(x, y, z) instanceof SingularityLeadTile tile) {
            // The GT++ drop helper excludes the last slot. Transfer every stack with its timer intact.
            for (int slot = 0; slot < tile.getSizeInventory(); slot++) {
                ItemStack stack = tile.getStackInSlotOnClosing(slot);
                if (stack != null) w.spawnEntityInWorld(new EntityItem(w, x + .5, y + .5, z + .5, stack));
            }
        }
        super.breakBlock(w, x, y, z, block, meta);
    }
}
