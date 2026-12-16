// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.items;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.item.Item;

import com.miaokatze.gtsr.common.util.SingularityDropExplosion;

import gregtech.api.GregTechAPI;

public class SteamEntangledSingularity extends Item {

    public SteamEntangledSingularity() {
        super();
        setUnlocalizedName("SteamEntangledSingularity");
        setCreativeTab(GregTechAPI.TAB_GREGTECH);
        setTextureName("gtsr:SteamEntangledSingularity");
        setMaxStackSize(64);
    }

    @Override
    public boolean onEntityItemUpdate(EntityItem entityItem) {
        SingularityDropExplosion.updateNormalSingularity(entityItem);
        return false;
    }
}
