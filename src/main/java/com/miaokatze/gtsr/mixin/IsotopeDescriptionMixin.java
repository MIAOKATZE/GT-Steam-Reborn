// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import java.util.List;

import net.minecraft.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.miaokatze.gtsr.client.nei.IsotopeMedia;
import com.miaokatze.gtsr.common.isotope.IsotopeFrontend;
import com.miaokatze.gtsr.common.isotope.IsotopeRecipes;

import gregtech.api.recipe.RecipeMapFrontend;
import gregtech.api.recipe.RecipeMaps;
import gregtech.nei.GTNEIDefaultHandler;
import gregtech.nei.RecipeDisplayInfo;

/** Native decay ignores metadata text. Keep the original slots and native line advance for all isotope notes. */
@Mixin(value = GTNEIDefaultHandler.class, remap = false)
public abstract class IsotopeDescriptionMixin {

    @Unique
    private List<String> gtsr$reactorMedium;

    @Inject(method = "loadUsageRecipes(Lnet/minecraft/item/ItemStack;)V", at = @At("RETURN"), require = 1)
    private void gtsr$includeMedia(ItemStack input, CallbackInfo callback) {
        gtsr$reactorMedium = IsotopeMedia.addUsages((GTNEIDefaultHandler) (Object) this, input);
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
        if (gtsr$reactorMedium != null) info.drawTextMultipleLines(gtsr$reactorMedium);
        if (info.recipeMap == RecipeMaps.fusionRecipes || info.recipeMap == RecipeMaps.multiblockChemicalReactorRecipes
            || info.recipeMap == RecipeMaps.assemblerRecipes
            || info.recipeMap == RecipeMaps.mixerRecipes
            || info.recipeMap == RecipeMaps.laserEngraverRecipes) IsotopeFrontend.drawReaction(info);
    }
}
