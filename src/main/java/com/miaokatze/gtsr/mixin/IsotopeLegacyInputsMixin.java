// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.miaokatze.gtsr.client.nei.LegacyIsotopeGrid;
import com.miaokatze.gtsr.common.isotope.IsotopeRecipes;

import gregtech.api.util.GTRecipe;
import gregtech.nei.GTNEIDefaultHandler;
import gregtech.nei.GTNEIDefaultHandler.CachedDefaultRecipe;

/** GT before NEIScrollArea still creates all overflow stacks, overlapping the fluid row. */
@Mixin(value = GTNEIDefaultHandler.class, remap = false)
public abstract class IsotopeLegacyInputsMixin {

    @Shadow
    private CachedDefaultRecipe currentRecipe;

    @Inject(method = "createCachedRecipe", at = @At("RETURN"), require = 1)
    private void gtsr$placeInputs(GTRecipe recipe, CallbackInfoReturnable<CachedDefaultRecipe> callback) {
        if (IsotopeRecipes.hasOverflowInputs(recipe)) {
            LegacyIsotopeGrid.place(callback.getReturnValue());
        }
    }

    @Inject(method = "drawBackground", at = @At("RETURN"), require = 1)
    private void gtsr$drawInputSlots(int index, CallbackInfo callback) {
        if (IsotopeRecipes.hasOverflowInputs(currentRecipe.mRecipe)) {
            LegacyIsotopeGrid.draw(currentRecipe);
        }
    }
}
