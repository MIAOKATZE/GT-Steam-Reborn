// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.mixin;

import java.util.ArrayList;
import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.miaokatze.gtsr.common.isotope.IsotopeFrontend;
import com.miaokatze.gtsr.common.isotope.IsotopeRecipes;

import codechicken.nei.PositionedStack;
import gregtech.api.recipe.RecipeMapFrontend;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.nei.GTNEIDefaultHandler;
import gregtech.nei.NEIScrollArea;
import gregtech.nei.RecipeDisplayInfo;

/** Native decay ignores metadata text. Keep the original slots and native line advance for all isotope notes. */
@Mixin(value = GTNEIDefaultHandler.class, remap = false)
public abstract class IsotopeDescriptionMixin {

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

    @WrapOperation(
        method = "drawDescription",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/api/recipe/RecipeMapFrontend;drawDescription(Lgregtech/nei/RecipeDisplayInfo;)V"),
        require = 1)
    private void gtsr$describeReaction(RecipeMapFrontend frontend, RecipeDisplayInfo info, Operation<Void> original) {
        if (info.recipeMap == RecipeMaps.isotopeDecay && IsotopeRecipes.hasReaction(info.recipe)) {
            IsotopeFrontend.drawDecay(info);
            return;
        }
        original.call(frontend, info);
        if (info.recipeMap == RecipeMaps.fusionRecipes || info.recipeMap == RecipeMaps.multiblockChemicalReactorRecipes
            || info.recipeMap == RecipeMaps.assemblerRecipes
            || info.recipeMap == RecipeMaps.mixerRecipes
            || info.recipeMap == RecipeMaps.laserEngraverRecipes) IsotopeFrontend.drawReaction(info);
    }
}
