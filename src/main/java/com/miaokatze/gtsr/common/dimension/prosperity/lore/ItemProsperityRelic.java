// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.miaokatze.gtsr.register.CreativeTabManager;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Tangible witnesses to the lost age. They never bypass encounter seals. */
public class ItemProsperityRelic extends Item {

    private final String id;

    public ItemProsperityRelic(String id) {
        this.id = id;
        setUnlocalizedName("prosperity." + id);
        setTextureName("gtsr:lore/" + id);
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
        setMaxStackSize(id.equals("old_crown") ? 1 : 64);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(net.minecraft.client.renderer.texture.IIconRegister register) {
        if (NavigatorNetwork.RELIC_ID.equals(id)
            && register instanceof net.minecraft.client.renderer.texture.TextureMap) {
            ((net.minecraft.client.renderer.texture.TextureMap) register).setTextureEntry(
                getIconString(),
                com.miaokatze.gtsr.client.travel.SpacetimeBeaconSprite.surveyCompass(getIconString()));
        }
        super.registerIcons(register);
    }

    @Override
    @SideOnly(Side.CLIENT)
    @SuppressWarnings("unchecked")
    public void addInformation(ItemStack stack, EntityPlayer player, List lines, boolean advanced) {
        if (LoreSources.archiveRelic(id)) lines.add(StatCollector.translateToLocal("gtsr.history.archive"));
        else if (ProsperityAchievements.earnable("relic." + id)) {
            lines.add(StatCollector.translateToLocal("gtsr.history.witness"));
            if (NavigatorNetwork.RELIC_ID.equals(id)) lines.add(StatCollector.translateToLocal("gtsr.navigator.hint"));
        }
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, net.minecraft.world.World world, EntityPlayer player) {
        if (!world.isRemote) {
            HistoryProgress.observeRelic(player, id);
            if (NavigatorNetwork.RELIC_ID.equals(id) && player instanceof net.minecraft.entity.player.EntityPlayerMP)
                NavigatorNetwork.open((net.minecraft.entity.player.EntityPlayerMP) player);
        }
        return stack;
    }
}
