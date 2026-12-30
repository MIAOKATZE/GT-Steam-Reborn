// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.nei;

import com.gtnewhorizons.modularui.api.ModularUITextures;
import com.miaokatze.gtsr.common.isotope.IsotopeRecipes;

import codechicken.nei.PositionedStack;
import gregtech.api.gui.modularui.GTUITextures;
import gregtech.nei.GTNEIDefaultHandler.CachedDefaultRecipe;
import gregtech.nei.GTNEIDefaultHandler.FixedPositionedStack;

/** Fit the extra column left of GT's progress bar. Keep NEI's original stacks, badges and lookup identity. */
public final class LegacyIsotopeGrid {

    static final int COLUMNS = 4;
    static final int SLOT = 18;

    private LegacyIsotopeGrid() {}

    public static void place(CachedDefaultRecipe cached) {
        boolean nano = IsotopeRecipes.seededNanites(cached.mRecipe);
        int top = cached.mInputs.get(0).rely;
        int item = 0, fluid = firstFluidSlot(cached.mRecipe.mFluidInputs.length);
        for (PositionedStack stack : cached.mInputs) {
            boolean liquid = stack instanceof FixedPositionedStack fixed && fixed.isFluid();
            // The nano forge has a separate fluid row below the two rows of items.
            if (liquid && nano) continue;
            int slot = liquid ? fluid++ : item++;
            stack.relx = 1 + slot % COLUMNS * SLOT;
            stack.rely = top + slot / COLUMNS * SLOT;
        }
    }

    static int firstFluidSlot(int fluids) {
        return 4 * COLUMNS - fluids;
    }

    public static void draw(CachedDefaultRecipe cached) {
        boolean nano = IsotopeRecipes.seededNanites(cached.mRecipe);
        int top = cached.mInputs.get(0).rely - 1;
        int slots = (nano ? 2 : 4) * COLUMNS;
        for (int i = 0; i < slots; i++) {
            boolean fluid = !nano && i >= firstFluidSlot(cached.mRecipe.mFluidInputs.length);
            int x = i % COLUMNS * SLOT;
            int y = top + i / COLUMNS * SLOT;
            (fluid ? ModularUITextures.FLUID_SLOT : ModularUITextures.ITEM_SLOT).draw(x, y, SLOT, SLOT, 0);
            if (nano && i == 0) GTUITextures.OVERLAY_SLOT_LENS.draw(x, y, SLOT, SLOT, 0);
        }
    }
}
