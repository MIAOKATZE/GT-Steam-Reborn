// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.isotope;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;
import gregtech.api.objects.OreDictItemStack;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMapBackend;
import gregtech.api.recipe.RecipeMapBuilder;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.recipe.RecipeMetadataKey;
import gregtech.api.recipe.metadata.SimpleRecipeMetadataKey;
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
    }

    static final RecipeMetadataKey<Long> BASE_STEAM = SimpleRecipeMetadataKey.create(Long.class, "gtsr.base_steam");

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
        .maxIO(0, 0, 6, 6)
        .frontend(IsotopeFrontend::reactor)
        .build();

    public static Cooling coolant(int index) {
        return DATA.cooling[index];
    }

    public static final class Cycle {

        public final GTRecipe recipe;
        public final String id;
        public final boolean boosted;

        private final ThermalCycle.Fuel[] profiles = new ThermalCycle.Fuel[5];

        private Cycle(IsotopeRecipes.Entry r, Fuel fuel, GTRecipe recipe) {
            this.recipe = recipe;
            id = r.id;

            int multiplier = r.multiplier;
            boosted = multiplier >= 5;
            for (int n = 0; n < profiles.length; n++) {
                var medium = coolant(n);
                long flow = fuel.coolant * (boosted ? 6 : 1) * (multiplier % 2 == 0 ? 2 : 1) * medium.flow;
                if (flow % 2000 != 0) throw new IllegalArgumentException("Non-integral base coolant rate: " + id);
                profiles[n] = new ThermalCycle.Fuel(
                    recipe.mDuration,
                    recipe.getMetadataOrDefault(BASE_STEAM, 0L) * (100 + medium.bonus) / 100,
                    flow / 2000);
            }
        }

        public ThermalCycle.Fuel profile(int coolant) {
            return profiles[coolant];
        }
    }

    static void register(IsotopeRecipes.Entry r) {
        Fuel family = null;
        for (Fuel f : DATA.fuels)
            if (r.id.startsWith(f.id) && (family == null || f.id.length() > family.id.length())) family = f;
        if (family == null || CYCLES.containsKey(r.id)) throw new IllegalArgumentException(r.id);
        var builder = r.builder()
            .metadata(BASE_STEAM, Math.multiplyExact(family.heat, r.multiplier))
            .specialValue(r.multiplier);
        // A matching suspension takes priority over the unboosted recipe. A GT subset collision is allowed only within
        // the same fuel pair.
        for (Cycle other : CYCLES.values()) {
            if (other.recipe.mFluidInputs[0].isFluidEqual(r.inputs[0].liquid())) {
                if (other.boosted == (r.multiplier >= 5)) throw new IllegalArgumentException(r.id);
                builder.ignoreCollision();
            }
        }
        var recipes = builder.addTo(MAP);
        if (recipes.isEmpty()) return;
        CYCLES.put(
            r.id,
            new Cycle(
                r,
                family,
                recipes.iterator()
                    .next()));
    }

    private static void controller(GTSRItemList output, int circuit, long voltage, int seconds, int solder,
        Object... parts) {
        Object[] inputs = java.util.Arrays.copyOf(parts, parts.length + 1);
        inputs[parts.length] = GTUtility.getIntegratedCircuit(circuit);
        if (inputs.length > 9 || GTValues.RA.stdBuilder()
            .itemInputs(inputs)
            .fluidInputs(Materials.SolderingAlloy.getMolten(solder))
            .itemOutputs(output.get(1))
            .duration(20 * seconds)
            .eut(voltage)
            .addTo(RecipeMaps.assemblerRecipes)
            .isEmpty()) throw new IllegalStateException("Missing controller recipe " + output);
    }

    private static ItemStack part(String id, int amount) {
        switch (id) {
            case "shield":
                return new ItemStack(ReactorCasings.block, amount, 0);
            case "constraint":
                return new ItemStack(ReactorCasings.block, amount, 1);
            case "crown_casting":
                return new ItemStack(ReactorCasings.block, amount, 2);
            default:
                throw new IllegalArgumentException(id);
        }
    }

    static void finish() {
        if (CYCLES.isEmpty()) {
            GTSteamReborn.LOG.warn("[GTSR] No reactor cycles registered");
        }
        for (Cooling c : DATA.cooling) {
            c.cold();
            c.warm();
        }
        // Restore the two paused controllers and keep all six selectors in one assembler range.
        controller(
            GTSRItemList.SingularityNeutronSource,
            18,
            TierEU.RECIPE_HV,
            30,
            576,
            ItemList.Hull_HV.get(1),
            ItemList.Emitter_HV.get(2),
            ItemList.Sensor_HV.get(2),
            new OreDictItemStack("circuitAdvanced", 4),
            ItemList.Casing_CleanStainlessSteel.get(4),
            GTSRItemList.SteamEntangledSingularity.get(2));
        controller(
            GTSRItemList.SingularityProtonSource,
            19,
            TierEU.RECIPE_EV,
            60,
            1152,
            ItemList.Hull_EV.get(1),
            ItemList.Emitter_EV.get(4),
            ItemList.Sensor_EV.get(2),
            new OreDictItemStack("circuitData", 4),
            ItemList.Field_Generator_EV.get(1),
            ItemList.Casing_StableTitanium.get(4),
            GTSRItemList.SteamEntangledSingularity.get(4));
        controller(
            GTSRItemList.SingularityFluidFuelReactor,
            20,
            TierEU.RECIPE_EV,
            120,
            2304,
            ItemList.Hull_EV.get(1),
            ItemList.Sensor_EV.get(4),
            new OreDictItemStack("circuitData", 8),
            ItemList.Field_Generator_EV.get(2),
            part("shield", 8),
            part("constraint", 4),
            part("crown_casting", 4),
            GTSRItemList.SteamEntangledSingularity.get(8));
        for (Assembly a : DATA.assembly) {
            List<ItemStack> items = new ArrayList<>();
            items.add(GTUtility.getIntegratedCircuit(a.circuit));
            var builder = GTValues.RA.stdBuilder()
                .duration(a.ticks)
                .eut(TierEU.RECIPE_EV);
            for (IsotopeRecipes.Port p : a.inputs) {
                if (p.fluid) builder.fluidInputs(p.liquid());
                else items.add(p.item());
            }
            if (items.size() > 9) throw new IllegalArgumentException(a.id);
            builder.itemInputs(items.toArray(new ItemStack[0]))
                .itemOutputs(part(a.id, a.amount))
                .addTo(RecipeMaps.assemblerRecipes);
        }
    }
}
