// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.EnumRarity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.miaokatze.gtsr.register.CreativeTabManager;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A stackable crafting material. Picking it up does not advance the witness collection. */
final class ItemMimeticFragment extends Item {

    ItemMimeticFragment(String id) {
        setUnlocalizedName("prosperity." + id);
        setTextureName("gtsr:lore/" + id);
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
        setMaxStackSize(64);
    }

    @Override
    public EnumRarity getRarity(ItemStack stack) {
        return EnumRarity.epic;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public boolean hasEffect(ItemStack stack, int pass) {
        return true;
    }

    @Override
    @SideOnly(Side.CLIENT)
    @SuppressWarnings("unchecked")
    public void addInformation(ItemStack stack, EntityPlayer player, List lines, boolean advanced) {
        String key = getUnlocalizedName();
        lines.add(StatCollector.translateToLocal(key + ".source"));
        if (this == LoreRegistry.mimeticFragment) {
            lines.add(StatCollector.translateToLocal(key + ".use"));
            lines.add(StatCollector.translateToLocal(key + ".effect"));
        }
    }
}
