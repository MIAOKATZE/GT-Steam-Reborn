// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.items;

import net.minecraft.item.Item;

import com.miaokatze.gtsr.register.CreativeTabManager;

public class SteamTurbineCycleOverlimitChip extends Item {

    public SteamTurbineCycleOverlimitChip() {
        super();
        setUnlocalizedName("SteamTurbineCycleOverlimitChip");
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
        setTextureName("gtsr:SteamTurbineCycleOverlimitChip");
        setMaxStackSize(1);
    }
}
