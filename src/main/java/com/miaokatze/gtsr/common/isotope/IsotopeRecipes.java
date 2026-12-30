// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.isotope;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.critical.CriticalEnergyMath;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.enums.GTValues;
import gregtech.api.objects.SubstituteFluidStack;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMapBackend;
import gregtech.api.recipe.RecipeMapBuilder;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.recipe.RecipeMetadataKey;
import gregtech.api.recipe.metadata.SimpleRecipeMetadataKey;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipeBuilder;
import gregtech.api.util.GTRecipeConstants;

public final class IsotopeRecipes {

    private IsotopeRecipes() {}

    private static final List<GTRecipe> STELLAR = new ArrayList<>();
    // Presentation data must not change GT's native fusion metadata contract.
    static final Map<GTRecipe, Reaction> REACTIONS = new IdentityHashMap<>();
    private static final Set<GTRecipe> SEEDED_NANITES = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Set<GTRecipe> SCROLL_INPUTS = Collections.newSetFromMap(new IdentityHashMap<>());
    public static final RecipeMetadataKey<Integer> PKE_RANGE = SimpleRecipeMetadataKey
        .create(Integer.class, "gtsr.pke_range");

    public static final RecipeMap<RecipeMapBackend> ACTIVATION = source("gtsr.recipe.activation", Beam.NEUTRON);
    public static final RecipeMap<RecipeMapBackend> PROTON = source("gtsr.recipe.protonsource", Beam.PROTON);
    public static final RecipeMap<RecipeMapBackend> FLUID_DECAY = RecipeMapBuilder
        .<RecipeMapBackend>of("gtsr.recipe.warehouse_decay", props -> new RecipeMapBackend(props) {

            @Override
            public boolean containsInput(ItemStack item) {
                return item != null && (isSource(item, true) || isSource(item, false)
                    || RecipeMaps.isotopeDecay.containsInput(item)
                    || super.containsInput(item));
            }
        })
        .maxIO(0, 1, 1, 1)
        .minInputs(0, 1)
        .frontend(IsotopeFrontend::decay)
        .build();

    public static boolean seededNanites(GTRecipe recipe) {
        return SEEDED_NANITES.contains(recipe);
    }

    public static boolean hasOverflowInputs(GTRecipe recipe) {
        return SCROLL_INPUTS.contains(recipe);
    }

    public static int reactionCount() {
        return REACTIONS.size();
    }

    public static boolean hasReaction(GTRecipe recipe) {
        return REACTIONS.containsKey(recipe);
    }

    private static RecipeMap<RecipeMapBackend> source(String name, Beam beam) {
        var map = RecipeMapBuilder.<RecipeMapBackend>of(name, props -> new RecipeMapBackend(props) {

            @Override
            public boolean containsInput(ItemStack item) {
                return isSource(item, true) || isSource(item, false) || super.containsInput(item);
            }

            @Override
            public boolean containsInput(Fluid fluid) {
                return fluid != null && (beam.accepts(fluid) || super.containsInput(fluid));
            }
        })
            .maxIO(9, 9, 1, beam == Beam.PROTON ? 1 : 2)
            .dontUseProgressBar()
            .addSpecialTexture(73, 22, 31, 21, goodgenerator.client.GUI.GGUITextures.PICTURE_NEUTRON_ACTIVATOR)
            .neiHandlerInfo(
                b -> b.setHeight(157)
                    .setMaxRecipesPerPage(1))
            .frontend((ui, nei) -> IsotopeFrontend.source(ui, nei, beam));
        if (beam == Beam.PROTON) map.addSpecialTexture(86, 29, 5, 7, IsotopeFrontend.PROTON_GLYPH);
        return map.build();
    }

    public static int range(GTRecipe recipe) {
        return recipe.getMetadataOrDefault(PKE_RANGE, recipe.getMetadataOrDefault(GTRecipeConstants.NKE_RANGE, 0));
    }

    public static boolean isSource(ItemStack item, boolean critical) {
        if (item == null || item.stackSize < 1) return false;
        var source = critical ? com.miaokatze.gtsr.common.api.enums.GTSRItemList.CriticalSteamEntangledSingularity
            : com.miaokatze.gtsr.common.api.enums.GTSRItemList.SteamEntangledSingularity;
        return source.hasBeenSet() && source.isStackEqual(item, false, true);
    }

    private static GTRecipe activate(Entry r, Beam beam) {
        boolean proton = beam == Beam.PROTON;
        RecipeMap<?> map = proton ? PROTON : ACTIVATION;
        int energy = proton ? r.pke_range : r.nke_range;
        int low = energy % 10000, high = energy / 10000;
        if (low < beam.minimum || high < low
            || high > beam.maximum()
            || r.inputs.length < 1
            || r.inputs.length > (proton ? 2 : 1)
            || r.outputs.length < 1
            || r.outputs.length > 2) throw new IllegalArgumentException(r.id);
        if (r.eut != beam.baseEUt(high) || r.eut != beam.baseEUt(low)) {
            GTSteamReborn.LOG.warn(
                "[GTSR] Beam recipe {} EUt {} mismatches energy window [{}, {}] (expected {}/{})",
                r.id,
                r.eut,
                low,
                high,
                beam.baseEUt(low),
                beam.baseEUt(high));
        }
        if (r.reaction == null) {
            GTSteamReborn.LOG.warn("[GTSR] Beam recipe {} is missing NEI reaction formula", r.id);
        }
        GTRecipeBuilder builder = r.builder();
        for (GTRecipe other : map.getAllRecipes()) {
            // GT's collision predicate includes subset matches. Check both orders before allowing disjoint windows.
            boolean shared = Arrays.stream(r.inputs)
                .anyMatch(
                    p -> p.fluid ? Arrays.stream(other.mFluidInputs)
                        .anyMatch(p.liquid()::isFluidEqual)
                        : Arrays.stream(other.mInputs)
                            .anyMatch(p.item()::isItemEqual));
            if (!shared) continue;
            int previous = range(other);
            if (previous == 0 || (low <= previous / 10000 && high >= previous % 10000)) {
                GTSteamReborn.LOG.warn("[GTSR] Skipping overlapping beam recipe {}", r.id);
                return null;
            }
            builder.ignoreCollision();
        }
        return registerOne(r, builder, map);
    }

    private static GTRecipe registerOne(Entry r, GTRecipeBuilder builder, RecipeMap<?> map) {
        var results = builder.addTo(map);
        if (results.size() != 1) {
            GTSteamReborn.LOG.warn("[GTSR] Isotope recipe {} registered {} entries on {}", r.id, results.size(), r.map);
        }
        if (results.isEmpty()) return null;
        GTRecipe recipe = results.iterator()
            .next();
        if (map == RecipeMaps.nanoForgeRecipes) {
            SEEDED_NANITES.add(recipe);
            if (recipe.mInputs.length > 6) SCROLL_INPUTS.add(recipe);
        }
        if (recipe.mInputs.length > 9
            && (map == RecipeMaps.alloyBlastSmelterRecipes || map == RecipeMaps.mixerNonCellRecipes))
            SCROLL_INPUTS.add(recipe);
        return recipe;
    }

    private static GTRecipe decay(Entry r) {
        if (r.inputs.length != 1 || r.outputs.length != 1) return null;
        if (r.inputs[0].fluid) {
            if (!Double.isFinite(r.half_life) || r.half_life <= 0) {
                GTSteamReborn.LOG.warn("[GTSR] Fluid decay recipe {} has invalid half_life {}", r.id, r.half_life);
                return null;
            }
            GTRecipeBuilder builder = r.builder()
                .metadata(GTRecipeConstants.HALF_LIFE, r.half_life);
            return registerOne(r, builder, FLUID_DECAY);
        }
        // GT owns item decays. Only attach the optional NEI formula when both stacks still match.
        ItemStack source = r.inputs[0].item(), target = r.outputs[0].item();
        return RecipeMaps.isotopeDecay.getAllRecipes()
            .stream()
            .filter(
                v -> v.mInputs.length == 1 && source.isItemEqual(v.mInputs[0])
                    && v.mOutputs.length == 1
                    && target.isItemEqual(v.mOutputs[0]))
            .findFirst()
            .orElse(null);
    }

    private static GTRecipe stellar(Entry r) {
        if (r.ticks != CriticalEnergyMath.CYCLE_TICKS || r.eut != 0
            || r.inputs.length < 1
            || r.inputs.length > 2
            || r.inputs[0].alternatives != null
            || (r.inputs[0].fluid ? r.inputs[0].amount <= 0 : r.inputs[0].amount != 1)
            || r.inputs.length == 2 && (r.inputs[1].fluid || r.inputs[1].amount != 0
                || !r.inputs[1].key.equals("gregtech:gt.integrated_circuit"))
            || r.outputs.length < 1
            || r.outputs.length > 2
            || Arrays.stream(r.outputs)
                .anyMatch(p -> p.chance != 10000 || p.amount != (p.fluid ? 1000 : 1)))
            throw new IllegalArgumentException("Invalid solar cycle");
        GTRecipe recipe = r.builder()
            .build()
            .orElse(null);
        if (recipe != null) STELLAR.add(recipe);
        return recipe;
    }

    public static List<GTRecipe> stellar() {
        return Collections.unmodifiableList(STELLAR);
    }

    static final class Port {

        String key;
        String[] alternatives;
        boolean fluid;
        int amount, meta;
        int chance = 10000;

        ItemStack item() {
            return IsotopeMaterials.item(key, meta, amount);
        }

        FluidStack liquid() {
            return IsotopeMaterials.fluid(key, amount);
        }

        Object input() {
            if (alternatives == null) return fluid ? liquid() : item();
            if (fluid) {
                FluidStack[] values = new FluidStack[alternatives.length + 1];
                values[0] = liquid();
                for (int i = 0; i < alternatives.length; i++)
                    values[i + 1] = IsotopeMaterials.fluid(alternatives[i], amount);
                return new SubstituteFluidStack(values);
            }
            ItemStack[] values = new ItemStack[alternatives.length + 1];
            values[0] = item();
            for (int i = 0; i < alternatives.length; i++)
                values[i + 1] = IsotopeMaterials.item(alternatives[i], 0, amount);
            return values;
        }
    }

    static final class Reaction {

        String formula, type;
    }

    static final class Entry {

        String id, map;
        Reaction reaction;
        boolean legacy;
        int pke_range;
        double half_life;
        int ticks, eut, coil_heat, nke_range, multiplier, nano_forge_tier, chemplant_casing_tier;
        long fusion_threshold;
        Port[] inputs, outputs;

        GTRecipeBuilder builder() {
            GTRecipeBuilder b = GTValues.RA.stdBuilder()
                .duration(ticks)
                .eut(eut);
            for (boolean liquid : new boolean[] { false, true }) {
                Port[] in = Arrays.stream(inputs)
                    .filter(p -> p.fluid == liquid)
                    .toArray(Port[]::new);
                Port[] out = Arrays.stream(outputs)
                    .filter(p -> p.fluid == liquid)
                    .toArray(Port[]::new);
                if (Arrays.stream(in)
                    .anyMatch(p -> p.alternatives != null)) {
                    Object[] variants = Arrays.stream(in)
                        .map(Port::input)
                        .toArray();
                    if (liquid) b.fluidInputs(variants);
                    else b.itemInputs(variants);
                } else if (liquid) b.fluidInputs(
                    Arrays.stream(in)
                        .map(Port::liquid)
                        .toArray(FluidStack[]::new));
                else b.itemInputs(
                    Arrays.stream(in)
                        .map(Port::item)
                        .toArray(ItemStack[]::new));
                if (liquid) b.fluidOutputs(
                    Arrays.stream(out)
                        .map(Port::liquid)
                        .toArray(FluidStack[]::new));
                else b.itemOutputs(
                    Arrays.stream(out)
                        .map(Port::item)
                        .toArray(ItemStack[]::new));
                if (Arrays.stream(out)
                    .anyMatch(p -> p.chance != 10000)) {
                    int[] chances = Arrays.stream(out)
                        .mapToInt(p -> p.chance)
                        .toArray();
                    if (liquid) b.fluidOutputChances(chances);
                    else b.outputChances(chances);
                }
            }
            if ("nanoForgeRecipes".equals(map)) {
                if (nano_forge_tier < 1 || nano_forge_tier > 4) throw new IllegalArgumentException(id);
                b.metadata(GTRecipeConstants.NANO_FORGE_TIER, nano_forge_tier)
                    .ignoreCollision();
            }
            if ("chemicalPlantRecipes".equals(map)) {
                if (chemplant_casing_tier < 1 || chemplant_casing_tier > 7) throw new IllegalArgumentException(id);
                b.metadata(GTRecipeConstants.CHEMPLANT_CASING_TIER, chemplant_casing_tier);
            }
            if (legacy) b.hidden();
            if (pke_range > 0) b.metadata(PKE_RANGE, pke_range)
                .specialValue(pke_range);
            if (coil_heat > 0) b.metadata(GTRecipeConstants.COIL_HEAT, coil_heat);
            if (fusion_threshold > 0) b.metadata(GTRecipeConstants.FUSION_THRESHOLD, fusion_threshold);
            if (nke_range > 0) b.metadata(GTRecipeConstants.NKE_RANGE, nke_range);
            return b;
        }
    }

    public static void register() {
        int nativeCount = 0;
        for (Entry r : IsotopeMaterials.read("recipes", Entry[].class)) {
            try {
                GTRecipe result = switch (r.map) {
                    case "stellar" -> stellar(r);
                    case "activation" -> activate(r, Beam.NEUTRON);
                    case "proton" -> activate(r, Beam.PROTON);
                    case "decay" -> decay(r);
                    case "reactor" -> {
                        ReactorRecipes.register(r);
                        yield null;
                    }
                    default -> {
                        nativeCount++;
                        yield registerOne(r, r.builder(), nativeMap(r.map));
                    }
                };
                if (result != null && r.reaction != null) {
                    Reaction prev = REACTIONS.putIfAbsent(result, r.reaction);
                    if (prev != null) {
                        GTSteamReborn.LOG.warn("[GTSR] Duplicate NEI reaction binding for {} (kept existing)", r.id);
                    }
                }
            } catch (IllegalArgumentException e) {
                GTSteamReborn.LOG.warn("[GTSR] Skipping unavailable isotope recipe {} ({})", r.id, e.getMessage());
            }
        }
        ReactorRecipes.finish();
        GTSteamReborn.LOG.info(
            "[GTSR] isotope processes: native={}, stellar={}, activation={}, proton={}, fluid decay={}, reactor={}, controllers=3, casing recipes=3",
            nativeCount,
            STELLAR.size(),
            ACTIVATION.getAllRecipes()
                .size(),
            PROTON.getAllRecipes()
                .size(),
            FLUID_DECAY.getAllRecipes()
                .size(),
            ReactorRecipes.CYCLES.size());
    }

    static RecipeMap<?> nativeMap(String key) {
        switch (key) {
            case "laserEngraverRecipes":
                return RecipeMaps.laserEngraverRecipes;
            case "nanoForgeRecipes":
                return RecipeMaps.nanoForgeRecipes;
            case "chemicalPlantRecipes":
                return RecipeMaps.chemicalPlantRecipes;
            case "sifterRecipes":
                return RecipeMaps.sifterRecipes;
            case "autoclaveRecipes":
                return RecipeMaps.autoclaveRecipes;
            case "fluidHeaterRecipes":
                return RecipeMaps.fluidHeaterRecipes;
            case "mixerNonCellRecipes":
                return RecipeMaps.mixerNonCellRecipes;
            case "electrolyzerRecipes":
                return RecipeMaps.electrolyzerRecipes;
            case "chemicalReactorRecipes":
                return RecipeMaps.chemicalReactorRecipes;
            case "mixerRecipes":
                return RecipeMaps.mixerRecipes;
            case "multiblockChemicalReactorRecipes":
                return RecipeMaps.multiblockChemicalReactorRecipes;
            case "centrifugeRecipes":
                return RecipeMaps.centrifugeRecipes;
            case "distillationTowerRecipes":
                return RecipeMaps.distillationTowerRecipes;
            case "chemicalBathRecipes":
                return RecipeMaps.chemicalBathRecipes;
            case "chemicalDehydratorRecipes":
                return RecipeMaps.chemicalDehydratorRecipes;
            case "chemicalDehydratorNonCellRecipes":
                return RecipeMaps.chemicalDehydratorNonCellRecipes;
            case "centrifugeNonCellRecipes":
                return RecipeMaps.centrifugeNonCellRecipes;
            case "vacuumFreezerRecipes":
                return RecipeMaps.vacuumFreezerRecipes;
            case "fusionRecipes":
                return RecipeMaps.fusionRecipes;
            case "fluidExtractionRecipes":
                return RecipeMaps.fluidExtractionRecipes;
            case "fluidSolidifierRecipes":
                return RecipeMaps.fluidSolidifierRecipes;
            case "blastFurnaceRecipes":
                return RecipeMaps.blastFurnaceRecipes;
            case "alloyBlastSmelterRecipes":
                return RecipeMaps.alloyBlastSmelterRecipes;
            case "assemblerRecipes":
                return RecipeMaps.assemblerRecipes;
            default:
                throw new IllegalArgumentException(key);
        }
    }
}
