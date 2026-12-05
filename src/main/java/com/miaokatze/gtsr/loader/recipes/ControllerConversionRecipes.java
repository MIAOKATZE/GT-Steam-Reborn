// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.loader.recipes;

import com.miaokatze.gtsr.common.api.enums.ControllerRevision;

import gregtech.api.GregTechAPI;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTModHandler.RecipeBits;

public final class ControllerConversionRecipes {

    private ControllerConversionRecipes() {}

    public static void register() {
        long bits = RecipeBits.KEEPNBT | RecipeBits.NOT_REMOVABLE
            | RecipeBits.DO_NOT_CHECK_FOR_COLLISIONS
            | RecipeBits.DONT_UNIFY_OUTPUT;
        for (ControllerRevision revision : ControllerRevision.values()) {
            if (!GTModHandler.addShapelessCraftingRecipe(
                revision.activeItem()
                    .get(1),
                bits,
                new Object[] { GregTechAPI.METATILEENTITIES[revision.oldId()].getStackForm(1) })) {
                throw new IllegalStateException("Failed to register workbench conversion for " + revision);
            }
        }
    }
}
