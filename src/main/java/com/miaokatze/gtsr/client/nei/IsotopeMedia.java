// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.nei;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.isotope.Beam;
import com.miaokatze.gtsr.common.isotope.IsotopeRecipes;
import com.miaokatze.gtsr.common.isotope.ReactorRecipes;

import codechicken.nei.recipe.StackInfo;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.nei.GTNEIDefaultHandler;

/** Operating fluids are metered by the controller. Only extend the current U lookup, never GT's shared recipes. */
public final class IsotopeMedia {

    private IsotopeMedia() {}

    public static List<String> addUsages(GTNEIDefaultHandler handler, ItemStack input) {
        var map = handler.getRecipeMap();
        if (map != IsotopeRecipes.ACTIVATION && map != IsotopeRecipes.PROTON && map != ReactorRecipes.MAP) return null;
        if (input == null) return null;
        FluidStack contents = GTUtility.getFluidForFilledItem(input, true);
        if (contents == null) contents = StackInfo.getFluid(input);
        if (contents == null || contents.getFluid() == null) return null;
        Fluid fluid = contents.getFluid();
        if (map == ReactorRecipes.MAP) {
            String key;
            if (contents.isFluidEqual(GTModHandler.getDistilledWater(1))) key = "gtsr.recipe.fluid_reactor.water";
            else if (Supplies.COOLANTS.contains(fluid)) key = "gtsr.recipe.fluid_reactor.coolant";
            else return null;
            include(handler, recipe -> true);
            String text = StatCollector.translateToLocalFormatted(key, contents.getLocalizedName());
            return Minecraft.getMinecraft().fontRenderer.listFormattedStringToWidth(text, 158);
        }
        Beam beam = map == IsotopeRecipes.ACTIVATION ? Beam.NEUTRON : Beam.PROTON;
        List<Fluid> supplies = beam == Beam.NEUTRON ? Supplies.NEUTRON : Supplies.PROTON;
        if (supplies.contains(fluid))
            include(handler, recipe -> matches(beam, IsotopeRecipes.range(recipe), supplies, fluid));
        return null;
    }

    private static void include(GTNEIDefaultHandler handler, Predicate<GTRecipe> matches) {
        // A target can also be a supply in a different energy band. Retain GT's exact target matches once.
        var nativeHits = new HashSet<>(handler.arecipes);
        for (var cached : handler.getCache()) {
            if (!nativeHits.contains(cached) && matches.test(cached.mRecipe)) handler.arecipes.add(cached);
        }
    }

    static boolean matches(Beam beam, int range, List<Fluid> supplies, Fluid fluid) {
        int low = range % 10000, high = range / 10000;
        if (low < beam.minimum || high < low || high > beam.maximum()) return false;
        for (int i = beam.band(low), last = beam.band(high); i <= last; i++) {
            if (supplies.get(i) == fluid) return true;
        }
        return false;
    }

    /** Resolve registered fluids once, after post-init, without retaining any NEI cache entries across reloads. */
    private static final class Supplies {

        static final List<Fluid> NEUTRON = resolve(Beam.NEUTRON);
        static final List<Fluid> PROTON = resolve(Beam.PROTON);
        static final List<Fluid> COOLANTS = new ArrayList<>();

        static {
            for (int i = 0; i < ReactorRecipes.coolantCount(); i++) COOLANTS.add(
                ReactorRecipes.coolant(i)
                    .cold()
                    .getFluid());
        }

        private static List<Fluid> resolve(Beam beam) {
            List<Fluid> fluids = new ArrayList<>();
            int last = beam.firstTier + beam.band(beam.maximum());
            for (int tier = beam.firstTier; tier <= last; tier++) {
                int ceiling = beam.ceiling(tier, false);
                fluids.add(
                    beam.supply(ceiling, 1)
                        .getFluid());
            }
            return fluids;
        }
    }
}
