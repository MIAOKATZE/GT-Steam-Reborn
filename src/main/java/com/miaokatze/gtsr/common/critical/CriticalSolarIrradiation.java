// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.Debit;
import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.FluidAmount;
import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.Input;
import com.miaokatze.gtsr.common.isotope.IsotopeRecipes;
import com.miaokatze.gtsr.common.items.IrradiatedDust;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;

import gregtech.api.enums.GTValues;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gtPlusPlus.core.material.MaterialMisc;

/** One catalogue for NEI and live selection. Resolve it after GT and GG have finished registering fuels. */
public final class CriticalSolarIrradiation {

    private static final int LIMIT = CriticalEnergyMath.IRRADIATION_PARALLEL;
    private static final Set<Fluid> HEATABLE = new HashSet<>();
    private static final List<GTRecipe> RECIPES = loadRecipes();

    private final List<Target> targets = new ArrayList<>();
    final List<ItemStack> costs = new ArrayList<>(), products = new ArrayList<>();

    private static List<GTRecipe> loadRecipes() {
        HEATABLE.add(
            GTModHandler.getDistilledWater(1)
                .getFluid());
        HEATABLE.add(
            MaterialMisc.SOLAR_SALT_COLD.getFluidStack(1)
                .getFluid());
        for (CriticalPlasmaCatalog.Entry entry : CriticalPlasmaCatalog.entries()) HEATABLE.add(entry.input.getFluid());
        List<GTRecipe> recipes = new ArrayList<>();
        for (boolean moon : new boolean[] { true, false }) {
            ItemStack source = IrradiatedDust.source(moon);
            if (source == null) continue;
            recipes.add(
                GTValues.RA.stdBuilder()
                    .itemInputs(source)
                    .itemOutputs((moon ? GTSRItemList.IrradiatedMoonDust : GTSRItemList.IrradiatedStoneDust).get(1))
                    .duration(CriticalEnergyMath.CYCLE_TICKS)
                    .eut(0)
                    .build()
                    .orElseThrow(() -> new IllegalStateException("Invalid solar dust recipe")));
        }
        recipes.addAll(IsotopeRecipes.stellar());
        recipes.removeIf(
            recipe -> heatable(
                recipe.mFluidInputs.length == 0 ? GTUtility.getFluidForFilledItem(recipe.mInputs[0], true)
                    : recipe.mFluidInputs[0]));
        return Collections.unmodifiableList(recipes);
    }

    public static List<GTRecipe> recipes() {
        return RECIPES;
    }

    public static boolean heatable(FluidStack fluid) {
        return fluid != null && HEATABLE.contains(fluid.getFluid());
    }

    /** Configured circuits select an isotope reaction but never enter the debit. */
    CriticalSolarIrradiation(ItemStack[] stock, List<Input> fluids) {
        Set<GTUtility.ItemId> selectors = new HashSet<>();
        Map<GTUtility.ItemId, ItemStack> items = new LinkedHashMap<>();
        for (ItemStack stack : stock) {
            if (stack == null) continue;
            selectors.add(GTUtility.ItemId.createWithoutNBT(stack));
            if (stack.stackSize <= 0) continue;
            ItemStack sum = items.computeIfAbsent(GTUtility.ItemId.create(stack), ignored -> {
                ItemStack copy = stack.copy();
                copy.stackSize = 0;
                return copy;
            });
            sum.stackSize += Math.min(stack.stackSize, LIMIT - sum.stackSize);
        }
        Set<GTUtility.FluidId> scheduled = new HashSet<>();
        for (GTRecipe recipe : RECIPES) {
            boolean liquid = recipe.mFluidInputs.length > 0;
            int circuit = liquid ? 0 : 1;
            if (recipe.mInputs.length > circuit
                && !selectors.contains(GTUtility.ItemId.createWithoutNBT(recipe.mInputs[circuit]))) continue;
            if (liquid) {
                FluidStack cost = recipe.mFluidInputs[0];
                if (scheduled.add(GTUtility.FluidId.create(cost)) && CriticalEnergyPorts.total(fluids, cost)
                    .compareTo(BigInteger.valueOf(cost.amount)) >= 0) targets.add(new Target(recipe, null));
            } else {
                // Exact isotope NBT carries the decay clock. Keep distinct clocks as separate paid inputs.
                for (Iterator<ItemStack> it = items.values()
                    .iterator(); it.hasNext();) {
                    ItemStack item = it.next();
                    if (item.isItemEqual(recipe.mInputs[0]) && !heatable(GTUtility.getFluidForFilledItem(item, true))) {
                        targets.add(new Target(recipe, item));
                        it.remove();
                    }
                }
            }
        }
    }

    boolean available() {
        return !targets.isEmpty();
    }

    void reserve(MTECriticalMachine host, CriticalEnergyPorts.Allocation allocation, List<Debit> debits,
        List<FluidAmount> outputs) {
        List<IntUnaryOperator> offers = new ArrayList<>();
        for (Target target : targets) {
            offers.add(request -> target.reserve(host, allocation, debits, outputs, request));
        }
        CriticalEnergyMath.allocate(LIMIT, offers);
    }

    private final class Target {

        private final GTRecipe recipe;
        private final ItemStack item;

        Target(GTRecipe recipe, ItemStack item) {
            this.recipe = recipe;
            this.item = item;
        }

        int reserve(MTECriticalMachine host, CriticalEnergyPorts.Allocation allocation, List<Debit> debits,
            List<FluidAmount> outputs, int request) {
            FluidStack fluid = item == null ? recipe.mFluidInputs[0] : null;
            int max = item == null ? allocation.available(fluid)
                .divide(BigInteger.valueOf(fluid.amount))
                .min(BigInteger.valueOf(request))
                .intValue() : Math.min(item.stackSize, request);
            int low = 0, high = max;
            while (low < high) {
                int count = high == max ? high : low + (high - low + 1) / 2;
                int itemsBefore = products.size(), fluidsBefore = outputs.size();
                appendProducts(count, outputs);
                boolean fits = CriticalEnergyPorts.outputs(host, outputs, products.toArray(new ItemStack[0])) != null;
                products.subList(itemsBefore, products.size())
                    .clear();
                outputs.subList(fluidsBefore, outputs.size())
                    .clear();
                if (fits) low = count;
                else high = count - 1;
            }
            if (low == 0) return 0;
            if (item == null) debits.addAll(allocation.take(fluid, BigInteger.valueOf((long) low * fluid.amount)));
            else {
                ItemStack paid = item.copy();
                paid.stackSize = low;
                costs.add(paid);
                item.stackSize -= low;
            }
            appendProducts(low, outputs);
            return low;
        }

        private void appendProducts(int count, List<FluidAmount> outputs) {
            for (ItemStack output : recipe.mOutputs) {
                ItemStack product = output.copy();
                product.stackSize = Math.multiplyExact(count, output.stackSize);
                products.add(product);
            }
            for (FluidStack output : recipe.mFluidOutputs)
                outputs.add(new FluidAmount(output, BigInteger.valueOf((long) output.amount * count)));
        }
    }
}
