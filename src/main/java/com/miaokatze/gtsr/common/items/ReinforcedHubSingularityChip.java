// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.items;

import net.minecraft.item.Item;

import com.miaokatze.gtsr.register.CreativeTabManager;

public class ReinforcedHubSingularityChip extends Item {

    public ReinforcedHubSingularityChip() {
        super();
        setUnlocalizedName("ReinforcedHubSingularityChip");
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
        setTextureName("gtsr:ReinforcedHubSingularityChip");
        setMaxStackSize(1);
    }
}
