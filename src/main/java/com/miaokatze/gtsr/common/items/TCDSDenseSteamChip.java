// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.items;

import net.minecraft.item.Item;

import com.miaokatze.gtsr.register.CreativeTabManager;

/**
 * 致密蒸汽芯片：装入热化学致密蒸汽发生系统（TCDS）控制器槽位，产出切换为致密变体——
 * 普通档致密蒸汽、过热档致密过热蒸汽（均 ÷1000）。仿 GeothermalOverheatChip。
 */
public class TCDSDenseSteamChip extends Item {

    public TCDSDenseSteamChip(String unlocalizedName) {
        super();
        setUnlocalizedName(unlocalizedName);
        setTextureName("gtsr:TcdsBoostChip");
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
        setMaxStackSize(1);
    }
}
