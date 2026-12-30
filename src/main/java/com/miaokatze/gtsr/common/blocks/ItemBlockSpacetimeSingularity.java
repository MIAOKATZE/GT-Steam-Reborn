// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
