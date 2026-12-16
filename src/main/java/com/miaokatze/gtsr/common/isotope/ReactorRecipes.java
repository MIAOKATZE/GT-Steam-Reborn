// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.isotope;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;

import gregtech.api.enums.GTValues;
import gregtech.api.objects.OreDictItemStack;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMapBackend;
import gregtech.api.recipe.RecipeMapBuilder;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

public final class ReactorRecipes {

    private ReactorRecipes() {}

    private static final class Assembly {

        String id;
        IsotopeRecipes.Port[] inputs;
        int amount, ticks, circuit;
    }

    private static final class Fuel {

        String id;
        long heat, coolant;
    }

    public static final class Cooling {

        String cold, warm;
        int bonus, flow;

        public FluidStack cold() {
            return IsotopeMaterials.fluid(cold, 1);
        }

        public FluidStack warm() {
            return IsotopeMaterials.fluid(warm, 1);
        }
    }

    private static final class Data {

        Assembly[] assembly;
        Fuel[] fuels;
        Cooling[] cooling;
        int[] costs;
    }

    private static final Data DATA = IsotopeMaterials.read("reactor", Data.class);
    public static final Map<String, Cycle> CYCLES = new LinkedHashMap<>();
    public static final RecipeMap<RecipeMapBackend> MAP = RecipeMapBuilder
        .<RecipeMapBackend>of("gtsr.recipe.fluid_reactor", props -> new RecipeMapBackend(props) {

            @Override
            public boolean containsInput(Fluid f) {
                if (f == null) return false;
                if ("ic2distilledwater".equals(f.getName())) return true;
                for (Cooling c : DATA.cooling) if (c.cold.equals(f.getName())) return true;
                return super.containsInput(f);
            }
        })
        .maxIO(0, 0, 3, 3)
        .neiSpecialInfoFormatter(info -> Collections.singletonList(info.recipe.mSpecialValue + "×"))
        .build();

    public static Cooling coolant(int index) {
        return DATA.cooling[index];
    }

    public static final class Cycle {

        public final GTRecipe recipe;
        public final String id;
        public final boolean boosted;
        private final int multiplier;
        private final Fuel fuel;

        private Cycle(IsotopeRecipes.Entry r, Fuel fuel, GTRecipe recipe) {
            this.recipe = recipe;
            id = r.id;
            this.fuel = fuel;
            multiplier = r.multiplier;
            boosted = multiplier >= 5;
        }

        public long rate(int mode, int coolant) {
            return fuel.heat * multiplier * (100 + coolant(coolant).bonus) / (100L * DATA.costs[mode]);
        }

        public long water(int mode, int coolant) {
            return (rate(mode, coolant) * recipe.mDuration * (mode >= 3 ? 1000L : 1L) + 159) / 160;
        }

        public long cooling(int mode, int coolant) {
            long ratio = (boosted ? 6 : 1) * (multiplier % 2 == 0 ? 2 : 1) * (mode >= 3 ? 2 : 1);
            return fuel.coolant * ratio * coolant(coolant).flow * recipe.mDuration / 2000;
        }

        public long portion(long volume, int elapsed) {
            return volume * (elapsed + 1) / recipe.mDuration - volume * elapsed / recipe.mDuration;
        }
    }

    static void register(IsotopeRecipes.Entry r) {
        Fuel family = null;
        for (Fuel f : DATA.fuels)
            if (r.id.startsWith(f.id) && (family == null || f.id.length() > family.id.length())) family = f;
        if (family == null || CYCLES.containsKey(r.id)) throw new IllegalArgumentException(r.id);
        var builder = r.builder()
            .specialValue(r.multiplier);
        // The booster is selected explicitly. A GT subset collision is allowed only within the same fuel pair.
        for (Cycle other : CYCLES.values()) {
            if (other.recipe.mFluidInputs[0].isFluidEqual(r.inputs[0].liquid())) {
                if (other.boosted == (r.multiplier >= 5)) throw new IllegalArgumentException(r.id);
                builder.ignoreCollision();
            }
        }
        var recipes = builder.addTo(MAP);
        if (recipes.size() != 1) throw new IllegalStateException(r.id);
        CYCLES.put(
            r.id,
            new Cycle(
                r,
                family,
                recipes.iterator()
                    .next()));
    }

    private static ItemStack part(String id, int amount) {
        switch (id) {
            case "shield":
                return new ItemStack(ReactorCasings.block, amount, 0);
            case "constraint":
                return new ItemStack(ReactorCasings.block, amount, 1);
            case "crown_casting":
                return new ItemStack(ReactorCasings.block, amount, 2);
            case "controller":
                return GTSRItemList.SingularityFluidFuelReactor.get(amount);
            default:
                throw new IllegalArgumentException(id);
        }
    }

    static void finish() {
        if (CYCLES.size() != 24) throw new IllegalStateException("Missing reactor cycles");
        for (Cooling c : DATA.cooling) {
            c.cold();
            c.warm();
        }
        for (Assembly a : DATA.assembly) {
            List<Object> items = new ArrayList<>();
            items.add(GTUtility.getIntegratedCircuit(a.circuit));
            var builder = GTValues.RA.stdBuilder()
                .duration(a.ticks)
                .eut(1920);
            for (IsotopeRecipes.Port p : a.inputs) {
                if (p.fluid) builder.fluidInputs(p.liquid());
                else if (p.key.startsWith("ore:")) items.add(new OreDictItemStack(p.key.substring(4), p.amount));
                else if (p.key.contains(":")) items.add(p.item());
                else items.add(part(p.key, p.amount));
            }
            if (items.size() > 9 || builder.itemInputs(items.toArray())
                .itemOutputs(part(a.id, a.amount))
                .addTo(RecipeMaps.assemblerRecipes)
                .size() != 1) throw new IllegalStateException(a.id);
        }
    }
}
