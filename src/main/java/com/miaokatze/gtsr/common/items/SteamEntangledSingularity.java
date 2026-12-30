// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
