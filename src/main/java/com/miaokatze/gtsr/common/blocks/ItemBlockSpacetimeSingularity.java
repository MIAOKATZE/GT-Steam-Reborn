// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.blocks;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

/** Keeps the existing visible singularity item icon with a single dedicated stable variant. */
public final class ItemBlockSpacetimeSingularity extends ItemBlockRunawaySingularity {

    public ItemBlockSpacetimeSingularity(Block block) {
        super(block);
        setHasSubtypes(false);
    }

    @Override
    public String getUnlocalizedName(ItemStack stack) {
        return "tile.SpacetimeSingularity";
    }

    @Override
    public int getMetadata(int damage) {
        return 0;
    }
}
