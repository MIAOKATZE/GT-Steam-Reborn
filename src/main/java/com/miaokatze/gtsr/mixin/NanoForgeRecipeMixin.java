// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import java.util.Comparator;
import java.util.stream.Stream;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.miaokatze.gtsr.common.isotope.IsotopeRecipes;

import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMapBackend;
import gregtech.api.util.GTRecipe;

@Mixin(value = RecipeMapBackend.class, remap = false)
public abstract class NanoForgeRecipeMixin {

    @Shadow
    private RecipeMap<?> recipeMap;

    // The native charge is a strict subset and can also be the last buffered recipe.
    // Only reorder successful nano forge matches. Keep the native fallback and its input checks.
    @ModifyReturnValue(method = "matchRecipeStream", at = @At("RETURN"), require = 1)
    private Stream<GTRecipe> gtsr$preferSeededCharge(Stream<GTRecipe> matches) {
        if (recipeMap == null || !"gt.recipe.nanoforge".equals(recipeMap.unlocalizedName)) return matches;
        return matches.sorted(Comparator.comparingInt(recipe -> IsotopeRecipes.seededNanites(recipe) ? 0 : 1));
    }
}
