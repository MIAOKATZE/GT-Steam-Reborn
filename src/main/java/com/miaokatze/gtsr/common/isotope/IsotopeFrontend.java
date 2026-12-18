// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.isotope;

import java.math.BigDecimal;
import java.util.Locale;

import net.minecraft.util.StatCollector;

import gregtech.api.enums.GTValues;
import gregtech.api.recipe.BasicUIPropertiesBuilder;
import gregtech.api.recipe.NEIRecipePropertiesBuilder;
import gregtech.api.recipe.RecipeMapFrontend;
import gregtech.api.recipe.maps.FluidOnlyFrontend;
import gregtech.api.util.GTRecipeConstants;
import gregtech.nei.RecipeDisplayInfo;

final class IsotopeFrontend {

    private IsotopeFrontend() {}

    static RecipeMapFrontend source(BasicUIPropertiesBuilder ui, NEIRecipePropertiesBuilder nei) {
        return new RecipeMapFrontend(ui, nei) {

            @Override
            public void drawDescription(RecipeDisplayInfo info) {
                int range = info.recipe.getMetadataOrDefault(GTRecipeConstants.NKE_RANGE, 0);
                int high = range / 10000;
                String tier = GTValues.VN[3 + ActivationPower.band(high)];
                info.drawText(text("activation.range", range % 10000, high));
                info.drawText(text("activation.power", grouped(info.recipe.mEUt), tier));
                info.drawText(text("activation.duration", seconds(info.recipe.mDuration)));
            }
        };
    }

    static RecipeMapFrontend reactor(BasicUIPropertiesBuilder ui, NEIRecipePropertiesBuilder nei) {
        return new FluidOnlyFrontend(ui, nei) {

            @Override
            public void drawDescription(RecipeDisplayInfo info) {
                long steam = info.recipe.getMetadataOrDefault(ReactorRecipes.BASE_STEAM, 0L);
                info.drawText(text("fluid_reactor.cycle", seconds(info.recipe.mDuration)));
                info.drawText(text("fluid_reactor.multiplier", info.recipe.mSpecialValue));
                info.drawText(text("fluid_reactor.steam", grouped(steam)));
            }
        };
    }

    private static String text(String key, Object... args) {
        return StatCollector.translateToLocalFormatted("gtsr.recipe." + key, args);
    }

    private static String grouped(long value) {
        return String.format(Locale.US, "%,d", value);
    }

    private static String seconds(int ticks) {
        return BigDecimal.valueOf(ticks * 5L, 2)
            .stripTrailingZeros()
            .toPlainString();
    }
}
