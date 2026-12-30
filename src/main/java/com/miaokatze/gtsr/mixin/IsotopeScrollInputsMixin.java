// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import java.util.ArrayList;
import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.miaokatze.gtsr.common.isotope.IsotopeRecipes;

import codechicken.nei.PositionedStack;
import gregtech.api.util.GTRecipe;
import gregtech.nei.GTNEIDefaultHandler;
import gregtech.nei.NEIScrollArea;

/** Keep every reference to GT's optional scrolling API in this client-only transform. */
@Mixin(value = GTNEIDefaultHandler.class, remap = false)
public abstract class IsotopeScrollInputsMixin {

    // LargeNEIFrontend otherwise puts overflow inputs directly on top of the first fluid row.
    @Inject(method = "createCachedRecipe", at = @At("RETURN"), require = 1)
    private void gtsr$scrollAlloyInputs(GTRecipe recipe,
        CallbackInfoReturnable<GTNEIDefaultHandler.CachedDefaultRecipe> callback) {
        if (!IsotopeRecipes.hasOverflowInputs(recipe)) return;
        var cached = callback.getReturnValue();
        List<PositionedStack> items = new ArrayList<>();
        for (PositionedStack stack : cached.mInputs)
            if (stack instanceof GTNEIDefaultHandler.FixedPositionedStack fixed && !fixed.isFluid()) items.add(fixed);
        NEIScrollArea area = IsotopeRecipes.seededNanites(recipe) ? new NEIScrollArea(16, 15, 3, 2)
            : new NEIScrollArea(16, 8, 3, 3);
        cached.addScrollArea(area.setStacks(items));
    }
}
