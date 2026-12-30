// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.miaokatze.gtsr.common.critical.CompoundRecipe.Component;
import com.miaokatze.gtsr.common.critical.CriticalGTRecipes.ChemicalFuel;

import gregtech.api.enums.Materials;
import gregtech.api.util.GTUtility;
import gtPlusPlus.core.fluids.GTPPFluids;

/** Legacy version 5 identities. Only unfinished receipts use the original circuit-selected catalogue. */
public final class CriticalChemicalRecipes {

    private static Map<GTUtility.FluidId, BigInteger> cachedPrices = ImmutableMap.of();
    private static List<CompoundRecipe> cachedCatalog = ImmutableList.of();
    private static List<GTUtility.FluidId> cachedIdentities = ImmutableList.of();
    private static Fluid cachedPromoter, cachedOzone;
    private static volatile Map<String, CompoundRecipe> displayCatalog = ImmutableMap.of();

    private CriticalChemicalRecipes() {}

    public static synchronized List<CompoundRecipe> catalog(List<ChemicalFuel> fuels) {
        FluidStack[] identities = { fluid(Materials.Diesel), fluid(Materials.LightFuel), fluid(Materials.HeavyFuel),
            fluid(Materials.NitroFuel), fluid(Materials.GasolineRegular), fluid(Materials.GasolinePremium),
            fluid(Materials.Ethanol), fluid(Materials.Methanol), fluid(Materials.Hydrogen), fluid(Materials.Methane),
            fluid(Materials.Benzene), fluid(Materials.NefariousGas), stack(GTPPFluids.RP1RocketFuel),
            stack(GTPPFluids.DenseHydrazineFuelMixture), stack(GTPPFluids.CN3H7O3RocketFuel),
            stack(GTPPFluids.H8N4C2O4RocketFuel), fluid(Materials.Ethylene), fluid(Materials.Propene),
            fluid(Materials.Butene), fluid(Materials.Butadiene), fluid(Materials.Ethane), fluid(Materials.Propane),
            fluid(Materials.Butane), fluid(Materials.Toluene) };
        ChemicalFuel[] selected = new ChemicalFuel[identities.length];
        Map<GTUtility.FluidId, ChemicalFuel> prices = prices(fuels);
        Map<GTUtility.FluidId, BigInteger> signature = new LinkedHashMap<>();
        for (ChemicalFuel fuel : prices.values()) signature.put(GTUtility.FluidId.create(fuel.fluid), fuel.euPerL);
        Fluid promoterFluid = FluidRegistry.getFluid("combustionpromotor");
        FluidStack ozoneStack = fluid(Materials.Ozone);
        Fluid ozoneFluid = ozoneStack == null ? null : ozoneStack.getFluid();
        List<GTUtility.FluidId> identitySignature = new ArrayList<>();
        for (FluidStack identity : identities)
            identitySignature.add(identity == null ? null : GTUtility.FluidId.create(identity));
        if (signature.equals(cachedPrices) && identitySignature.equals(cachedIdentities)
            && promoterFluid == cachedPromoter
            && ozoneFluid == cachedOzone) return cachedCatalog;
        for (int i = 0; i < identities.length; i++) {
            if (identities[i] == null) continue;
            ChemicalFuel fuel = prices.get(GTUtility.FluidId.create(identities[i]));
            if (fuel != null && fuel.euPerL.signum() > 0) selected[i] = fuel;
        }
        ChemicalFuel promoter = auxiliary("combustionpromotor", prices);
        ChemicalFuel ozone = auxiliary(fluid(Materials.Ozone), prices);
        List<CompoundRecipe> immutable = ImmutableList.copyOf(buildCircuitCatalog(selected, promoter, ozone));
        // Native identity/price registration changes invalidate an early empty registration result.
        cachedPrices = ImmutableMap.copyOf(signature);
        cachedCatalog = immutable;
        cachedIdentities = identitySignature;
        cachedPromoter = promoterFluid;
        cachedOzone = ozoneFluid;
        if (immutable.size() >= displayCatalog.size()) {
            Map<String, CompoundRecipe> index = new LinkedHashMap<>();
            for (CompoundRecipe recipe : immutable) index.put(recipe.id, recipe);
            displayCatalog = ImmutableMap.copyOf(index);
        }
        return immutable;
    }

    /** Lookup for client labels; callers localize the component FluidStacks using the active language. */
    public static CompoundRecipe byId(String id) {
        if (displayCatalog.isEmpty()) catalog(CriticalGTRecipes.chemicalFuels());
        return displayCatalog.get(id);
    }

    /** Fresh batches require exact component proportions. Exact ties keep catalogue order. */
    public static Match best(List<ChemicalFuel> fuels, Map<GTUtility.FluidId, BigInteger> litres, int circuit) {
        if (circuit < 2 || circuit > 9) return null;
        return select(fuels, litres, catalog(fuels), circuit, null);
    }

    /** Validate an already-frozen payment, retaining its original allowance for off-ratio inputs. */
    public static Match matchExact(List<ChemicalFuel> fuels, Map<GTUtility.FluidId, BigInteger> litres, int circuit,
        String id) {
        if (circuit < 2 || circuit > 9 || id == null || id.isEmpty()) return null;
        return select(fuels, litres, catalog(fuels), circuit, id);
    }

    private static Match select(List<ChemicalFuel> fuels, Map<GTUtility.FluidId, BigInteger> litres,
        List<CompoundRecipe> recipes, int circuit, String exactId) {
        BigInteger total = BigInteger.ZERO, heat = BigInteger.ZERO;
        Map<GTUtility.FluidId, ChemicalFuel> prices = prices(fuels);
        for (Map.Entry<GTUtility.FluidId, BigInteger> entry : litres.entrySet()) {
            if (entry.getValue()
                .signum() < 0) throw new IllegalArgumentException("Negative input volume");
            total = total.add(entry.getValue());
            ChemicalFuel fuel = prices.get(entry.getKey());
            if (fuel != null) heat = heat.add(
                entry.getValue()
                    .multiply(fuel.euPerL));
        }
        if (total.signum() == 0 || heat.signum() == 0) return null;
        Match best = null;
        for (CompoundRecipe recipe : recipes) {
            if (circuit != 0 && recipe.selectorCircuit != circuit) continue;
            if (exactId != null && !recipe.id.equals(exactId)) continue;
            BigInteger[] amounts = new BigInteger[recipe.components.size()];
            int[] ratios = new int[amounts.length];
            for (int i = 0; i < amounts.length; i++) {
                Component part = recipe.components.get(i);
                amounts[i] = litres.getOrDefault(GTUtility.FluidId.create(part.fuel.fluid), BigInteger.ZERO);
                ratios[i] = part.ratio;
            }
            // Only fresh circuit selections enforce the new gate. Already-paid manifests keep
            // their frozen reaction and valuation, including historical off-ratio payments.
            if (circuit != 0 && exactId == null && !proportional(amounts, ratios)) continue;
            CriticalChemicalMath.Evaluation value = CriticalChemicalMath
                .evaluate(amounts, ratios, total, heat, recipe.peakMultiplier);
            if (!value.eligible) continue;
            if (best == null || value.generatedNumerator.multiply(best.evaluation.generatedDenominator)
                .compareTo(best.evaluation.generatedNumerator.multiply(value.generatedDenominator)) > 0)
                best = new Match(recipe, value, total, heat);
        }
        return best;
    }

    private static boolean proportional(BigInteger[] amounts, int[] ratios) {
        if (amounts[0].signum() <= 0) return false;
        for (int i = 1; i < amounts.length; i++) if (!amounts[i].multiply(BigInteger.valueOf(ratios[0]))
            .equals(amounts[0].multiply(BigInteger.valueOf(ratios[i])))) return false;
        return true;
    }

    /**
     * One acquisition gate per group, two only for the final promoted reaction. Remaining materials are
     * genuine subsets of all eligible feedstocks, including lower-tier industrial products; a higher
     * circuit never accumulates a fixed tail of every preceding gate.
     */
    private static List<CompoundRecipe> buildCircuitCatalog(ChemicalFuel[] selected, ChemicalFuel promoter,
        ChemicalFuel ozone) {
        ChemicalFuel[] materials = new ChemicalFuel[26];
        System.arraycopy(selected, 0, materials, 0, selected.length);
        materials[24] = promoter;
        materials[25] = ozone;
        int[] base = { 0, 1, 2, 3, 6, 7, 8, 9, 10, 16, 17, 18, 19, 20, 21, 22, 23 };
        int[] gates = { 4, 5, 12, 13, 14, 15 };
        List<CompoundRecipe> result = new ArrayList<>(1024);
        for (int size = 2; size <= 9; size++) {
            int gateCount = size == 2 ? 0 : size == 9 ? 2 : 1;
            List<Integer> pool = new ArrayList<>();
            for (int index : base) pool.add(index);
            for (int i = 0; i < Math.min(size - 3, gates.length - 1); i++) pool.add(gates[i]);
            if (size >= 4) pool.add(25);
            int variableCount = size - gateCount;
            long combinations = choose(pool.size(), variableCount);
            for (int variant = 0; variant < 128; variant++) {
                // Equal rank strata cover the entire combinatorial space, including its far end.
                // A fixed in-stratum offset avoids both a lexicographic prefix and order/random-seed drift.
                long lower = combinations * variant / 128;
                long upper = combinations * (variant + 1) / 128;
                long rank = lower + (variant == 0 ? 0 : (variant * 37L + size * 17L) % (upper - lower));
                int[] subset = unrank(pool.size(), variableCount, rank);
                int[] identities = new int[size];
                int cursor = 0;
                if (gateCount > 0) identities[cursor++] = gates[Math.min(size - 3, gates.length - 1)];
                if (gateCount > 1) identities[cursor++] = 24;
                for (int index : subset) identities[cursor++] = pool.get(index);
                Component[] parts = new Component[size];
                for (int i = 0; i < identities.length; i++) {
                    int identity = identities[i];
                    parts[i] = component(materials[identity], identity >= 24 ? 1 : 2 + identity % 4);
                }
                // Stable identities encode the actual set, never a presentation slot or sample ordinal.
                Arrays.sort(identities);
                StringBuilder id = new StringBuilder("reaction.").append(size);
                for (int identity : identities) id.append('.')
                    .append(identity);
                add(result, id.toString(), circuitPeak(size, variant), parts);
            }
        }
        return result;
    }

    private static long choose(int n, int k) {
        if (k < 0 || k > n) return 0;
        long result = 1;
        for (int i = 1; i <= k; i++) result = result * (n - k + i) / i;
        return result;
    }

    /** Lexicographic combinadic unranking; ranks themselves are sampled across the full range. */
    private static int[] unrank(int poolSize, int count, long rank) {
        int[] result = new int[count];
        int first = 0;
        for (int slot = 0; slot < count; slot++) {
            for (int candidate = first; candidate < poolSize; candidate++) {
                long block = choose(poolSize - candidate - 1, count - slot - 1);
                if (rank < block) {
                    result[slot] = candidate;
                    first = candidate + 1;
                    break;
                }
                rank -= block;
            }
        }
        return result;
    }

    private static int circuitPeak(int size, int variant) {
        int[] minimum = { 2, 13, 25, 37, 49, 61, 73, 87 };
        int[] maximum = { 12, 24, 36, 48, 60, 72, 86, 100 };
        return minimum[size - 2] + variant % (maximum[size - 2] - minimum[size - 2] + 1);
    }

    private static Map<GTUtility.FluidId, ChemicalFuel> prices(List<ChemicalFuel> fuels) {
        Map<GTUtility.FluidId, ChemicalFuel> result = new LinkedHashMap<>();
        for (ChemicalFuel fuel : fuels) result.putIfAbsent(GTUtility.FluidId.create(fuel.fluid), fuel);
        return result;
    }

    private static FluidStack fluid(Materials material) {
        if (material == null) return null;
        FluidStack fluid = material.getFluid(1);
        return fluid != null ? fluid : material.getGas(1);
    }

    private static FluidStack stack(Fluid fluid) {
        return fluid == null ? null : new FluidStack(fluid, 1);
    }

    private static ChemicalFuel auxiliary(String name, Map<GTUtility.FluidId, ChemicalFuel> prices) {
        return auxiliary(stack(FluidRegistry.getFluid(name)), prices);
    }

    private static ChemicalFuel auxiliary(FluidStack fluid, Map<GTUtility.FluidId, ChemicalFuel> prices) {
        if (fluid == null) return null;
        return prices.getOrDefault(GTUtility.FluidId.create(fluid), new ChemicalFuel(fluid, BigInteger.ZERO, -1));
    }

    private static Component component(ChemicalFuel fuel, int ratio) {
        return fuel == null ? null : new Component(fuel, ratio);
    }

    private static void add(List<CompoundRecipe> target, String id, int peak, Component... components) {
        for (Component component : components) if (component == null) return;
        for (int i = 0; i < components.length; i++) for (int j = i + 1; j < components.length; j++)
            if (components[i].fuel.fluid.isFluidEqual(components[j].fuel.fluid)) return;
        target.add(new CompoundRecipe(id, peak, components));
    }

    public static final class Match {

        public final CompoundRecipe recipe;
        public final CriticalChemicalMath.Evaluation evaluation;
        public final BigInteger totalLitres, rawHeat;

        private Match(CompoundRecipe recipe, CriticalChemicalMath.Evaluation evaluation, BigInteger totalLitres,
            BigInteger rawHeat) {
            this.recipe = recipe;
            this.evaluation = evaluation;
            this.totalLitres = totalLitres;
            this.rawHeat = rawHeat;
        }
    }
}
