// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
final class ItemCausalFragment extends Item {

    ItemCausalFragment(String id) {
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
        if (this == LoreRegistry.causalFragment) {
            lines.add(StatCollector.translateToLocal(key + ".use"));
            lines.add(StatCollector.translateToLocal(key + ".effect"));
        }
    }
}
