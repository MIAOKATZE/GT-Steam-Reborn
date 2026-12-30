// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

import java.util.List;
import java.util.Locale;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.miaokatze.gtsr.register.CreativeTabManager;

import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Stackable souvenirs kept outside the journal's witness inventory. */
public enum EchoTrophy {

    FURNACE_PLATE("foundry"),
    OVERLOAD_VALVE("foundry"),
    HIVE_SHELL("hive"),
    ECHO_SAC("hive"),
    ROYAL_SCALE("king"),
    SILENT_SEAL("king"),
    ECHO_FLAKE("echo"),
    SOLID_ECHO("elite");

    private final String id = name().toLowerCase(Locale.ROOT);
    private final Item item;

    EchoTrophy(String source) {
        item = new TrophyItem(id, source);
    }

    static void register() {
        for (EchoTrophy trophy : values()) {
            GameRegistry.registerItem(trophy.item, "EchoTrophy_" + trophy.id);
            CreativeTabManager.addItemToTab(trophy.stack(1));
        }
    }

    public ItemStack stack(int count) {
        return new ItemStack(item, count);
    }

    private static final class TrophyItem extends Item {

        private final String sourceKey;

        TrophyItem(String id, String source) {
            sourceKey = "item.prosperity.trophy." + source + ".source";
            setUnlocalizedName("prosperity." + id);
            setTextureName("gtsr:lore/" + id);
            setCreativeTab(CreativeTabManager.CREATIVE_TAB);
        }

        @Override
        @SideOnly(Side.CLIENT)
        @SuppressWarnings("unchecked")
        public void addInformation(ItemStack stack, EntityPlayer player, List lines, boolean advanced) {
            lines.add(StatCollector.translateToLocal(sourceKey));
            lines.add(StatCollector.translateToLocal(getUnlocalizedName() + ".detail"));
        }
    }
}
