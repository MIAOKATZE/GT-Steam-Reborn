// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.Debit;
import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.FluidAmount;
import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.Input;
import com.miaokatze.gtsr.common.critical.CriticalNativeMEFunding.Result;
import com.miaokatze.gtsr.common.critical.recipe.RecipeMatch;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;

import gregtech.api.enums.GTValues;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipeConstants;
import gregtech.api.util.GTUtility;
import gregtech.api.util.ParallelHelper;

/** One transient reservation. Only the paid receipts, exact escrow and rolled outputs survive a reload. */
public final class CriticalStellarBatch {

    private static final ItemStack[] NO_ITEMS = new ItemStack[0];

    private final CriticalMachineState state;
    private final long budget;
    private final List<FluidAmount> reserved = new ArrayList<>();
    private final List<FluidStack> products = new ArrayList<>();
    private final Map<Input, Integer> costs = new LinkedHashMap<>();
    private final Map<Input, Integer> totals = new LinkedHashMap<>();
    private final Map<MTEHatchInput, Integer> paint = new IdentityHashMap<>();
    private final Map<Input, Stock> origins = new IdentityHashMap<>();
    private final NBTTagList receipts = new NBTTagList();
    private int parallel;
    private long raw;

    private CriticalStellarBatch(CriticalMachineState state, long budget) {
        this.state = state;
        this.budget = budget;
    }

    static RecipeMatch plan(CriticalMachineState state, List<MTEHatchInput> hatches, RecipeMap<?> recipes,
        long budget) {
        if (budget <= 0 || hatches.isEmpty()) return null;
        CriticalStellarBatch batch = new CriticalStellarBatch(state, budget);
        List<Group> groups = batch.groups(hatches);
        if (groups.isEmpty()) return null;
        List<Reaction> reactions = new ArrayList<>();
        Map<GTRecipe, Reaction> seen = new IdentityHashMap<>();
        for (Group group : groups) {
            // GT's indexed lookup rejects a lone constant He3 supply without scanning the fusion catalogue.
            recipes.findRecipeQuery()
                .fluids(group.stock)
                .voltage(GTValues.V[10])
                .filter(CriticalGTRecipes::supportedFusion)
                .findAll()
                .forEachOrdered(recipe -> {
                    Reaction reaction = seen.computeIfAbsent(recipe, key -> {
                        Reaction next = batch.new Reaction(key);
                        reactions.add(next);
                        return next;
                    });
                    reaction.groups.add(group.forRecipe(recipe));
                });
        }
        CriticalEnergyMath.allocate(state.getStellarParallelLimit(), reactions);
        if (batch.parallel == 0) return null;
        for (Reaction reaction : reactions) if (reaction.count > 0) batch.receipts.appendTag(reaction.receipt());
        return batch.match();
    }

    /** ME slots exposing the same monitor have individual limits and one shared balance. */
    private static final class Stock {

        Input largest;

        void include(Input source) {
            if (largest == null || source.amount > largest.amount) largest = source;
        }
    }

    private List<Group> groups(List<MTEHatchInput> hatches) {
        List<Group> result = new ArrayList<>();
        Map<Object, Map<GTUtility.FluidId, Stock>> stock = new IdentityHashMap<>();
        List<MTEHatchInput> common = CriticalStellarPolicy.fusionInputs(hatches, MTEHatchInput::getColor, -1);
        List<Input> shared = CriticalEnergyPorts.snapshot(common, Collections.emptyList());
        int colors = CriticalStellarPolicy.fusionColors(hatches, MTEHatchInput::getColor);
        for (; colors != 0; colors &= colors - 1) {
            int color = Integer.numberOfTrailingZeros(colors);
            List<MTEHatchInput> group = CriticalStellarPolicy.fusionInputs(hatches, MTEHatchInput::getColor, color);
            group.removeAll(common);
            List<Input> local = CriticalEnergyPorts.snapshot(group, Collections.emptyList());
            // Prefer dedicated tanks. A common hatch is queried only once even with all 16 dyes installed.
            local.addAll(shared);
            if (local.isEmpty()) continue;
            Map<Stock, Input> visible = new LinkedHashMap<>();
            for (Input input : local) {
                paint.put(input.hatch, (int) input.hatch.getColor());
                Stock balance = stock.computeIfAbsent(input.stockIdentity(), ignored -> new LinkedHashMap<>())
                    .computeIfAbsent(GTUtility.FluidId.create(input.fluid), ignored -> new Stock());
                balance.include(input);
                origins.put(input, balance);
                visible.merge(balance, input, (a, b) -> a.amount >= b.amount ? a : b);
            }
            List<Input> inputs = new ArrayList<>(visible.values());
            FluidStack[] view = new FluidStack[inputs.size()];
            for (int i = 0; i < view.length; i++) {
                Input source = inputs.get(i);
                view[i] = new FluidStack(source.fluid, (int) Math.min(Integer.MAX_VALUE, source.amount));
            }
            result.add(new Group(inputs, view));
        }
        return result;
    }

    private static final class Group {

        final List<Input> inputs;
        final FluidStack[] stock;

        Group(List<Input> inputs, FluidStack[] stock) {
            this.inputs = inputs;
            this.stock = stock;
        }

        // GT's parallel estimator keys on Fluid, but consumeInput uses isFluidEqual (including NBT).
        // Only present exact matches to both passes so a tagged lookalike cannot inflate the estimate.
        Group forRecipe(GTRecipe recipe) {
            List<Input> sources = new ArrayList<>();
            List<FluidStack> balances = new ArrayList<>();
            for (int i = 0; i < stock.length; i++) {
                if (!accepts(recipe, stock[i])) continue;
                sources.add(inputs.get(i));
                balances.add(stock[i]);
            }
            return new Group(sources, balances.toArray(new FluidStack[0]));
        }

        private static boolean accepts(GTRecipe recipe, FluidStack fluid) {
            for (FluidStack cost : recipe.mFluidInputs) if (fluid.isFluidEqual(cost)) return true;
            if (recipe.mAltFluidInputs != null) for (FluidStack[] options : recipe.mAltFluidInputs)
                if (options != null) for (FluidStack cost : options) if (fluid.isFluidEqual(cost)) return true;
            return false;
        }

        int inputLimit(GTRecipe recipe, int request) {
            FluidStack[] costs = recipe.mFluidInputs;
            // Both tags can be legal inputs, so filtering unrelated fluids alone cannot separate their balances.
            if (recipe.mAltFluidInputs != null || costs.length == 2 && costs[0].getFluid() == costs[1].getFluid()) {
                // Match GTRecipe.consumeInput's first-slot choice, including first-on-tie ordering.
                FluidStack first = null;
                double best = 0;
                for (FluidStack option : options(recipe, 0)) {
                    if (option == null || option.amount <= 0) continue;
                    double ratio = (double) available(option) / option.amount;
                    if (ratio > best) {
                        first = option;
                        best = ratio;
                    }
                }
                if (first == null) return 0;
                request = (int) Math.min(request, available(first) / first.amount);
                // A single-slot extension also selects exactly one tag. Never pool its alternatives.
                if (costs.length > 1) {
                    long second = 0;
                    for (FluidStack option : options(recipe, 1)) {
                        if (option == null || option.amount <= 0) continue;
                        long cost = option.amount + (option.isFluidEqual(first) ? (long) first.amount : 0L);
                        second = Math.max(second, available(option) / cost);
                    }
                    request = (int) Math.min(request, second);
                }
            }
            return (int) recipe.maxParallelCalculatedByInputs(request, stock, NO_ITEMS);
        }

        private static FluidStack[] options(GTRecipe recipe, int slot) {
            if (recipe.mAltFluidInputs != null && slot < recipe.mAltFluidInputs.length
                && recipe.mAltFluidInputs[slot] != null) return recipe.mAltFluidInputs[slot];
            return new FluidStack[] { recipe.mFluidInputs[slot] };
        }

        private long available(FluidStack cost) {
            long litres = 0;
            for (FluidStack balance : stock) if (balance.isFluidEqual(cost)) litres += balance.amount;
            return litres;
        }
    }

    private final class Reaction implements IntUnaryOperator {

        final GTRecipe recipe;
        final List<Group> groups = new ArrayList<>();
        int count;
        long price;

        Reaction(GTRecipe recipe) {
            this.recipe = recipe;
        }

        @Override
        public int applyAsInt(int request) {
            int remaining = request;
            for (Group group : groups) {
                if (remaining == 0) break;
                for (int i = 0; i < group.stock.length; i++) {
                    Input slot = group.inputs.get(i);
                    Input source = origins.get(slot).largest;
                    long local = Math.min(Integer.MAX_VALUE, slot.amount) - costs.getOrDefault(slot, 0);
                    long shared = Math.min(Integer.MAX_VALUE, source.amount) - totals.getOrDefault(source, 0);
                    group.stock[i].amount = (int) Math.min(local, shared);
                }
                int high = group.inputLimit(recipe, remaining);
                // A fully affordable share needs just one combined output probe.
                int low = high > 0 && fits(high) ? high : 0;
                if (low == 0 && high > 0) high--;
                while (low < high) {
                    int mid = low + (high - low + 1) / 2;
                    if (fits(mid)) low = mid;
                    else high = mid - 1;
                }
                if (low == 0) continue;
                int[] before = new int[group.stock.length];
                for (int i = 0; i < before.length; i++) before[i] = group.stock[i].amount;
                ParallelHelper execution = CriticalGTRecipes
                    .helper(recipe, NO_ITEMS, group.stock, low, Long.MAX_VALUE, true, true);
                int granted = execution.getCurrentParallel();
                if (granted == 0) continue;
                for (int i = 0; i < before.length; i++) {
                    int delta = before[i] - group.stock[i].amount;
                    if (delta <= 0) continue;
                    costs.merge(group.inputs.get(i), delta, Math::addExact);
                    totals.merge(origins.get(group.inputs.get(i)).largest, delta, Math::addExact);
                }
                for (FluidStack output : execution.getFluidOutputs())
                    if (output != null && output.amount > 0) products.add(output.copy());
                CriticalGTRecipes.reserveOutputs(reserved, recipe, granted);
                count += granted;
                parallel += granted;
                remaining -= granted;
                raw -= price;
                price = CriticalStellarPolicy.runEuPerTick(recipe.mEUt, recipe.mDuration, count);
                raw = Math.addExact(raw, price);
            }
            return request - remaining;
        }

        private boolean fits(int extra) {
            long subtotal = raw - price
                + CriticalStellarPolicy.runEuPerTick(recipe.mEUt, recipe.mDuration, count + extra);
            if (CriticalStellarPolicy.discountedEuPerTick(subtotal, parallel + extra) > budget) return false;
            List<FluidAmount> outputs = new ArrayList<>(reserved);
            CriticalGTRecipes.reserveOutputs(outputs, recipe, extra);
            return state.canDeliverScaledBatch(NO_ITEMS, outputs);
        }

        private NBTTagCompound receipt() {
            NBTTagCompound tag = new NBTTagCompound();
            long threshold = recipe.getMetadataOrDefault(GTRecipeConstants.FUSION_THRESHOLD, -1L);
            tag.setString("nativeFingerprint", CriticalGTRecipes.fusionFingerprint(recipe, threshold));
            tag.setInteger("nativeDurationTicks", recipe.mDuration);
            tag.setLong("nativeEuPerTick", recipe.mEUt);
            tag.setLong("fusionThreshold", threshold);
            tag.setInteger("parallel", count);
            return tag;
        }
    }

    private RecipeMatch match() {
        List<FluidStack> escrow = new ArrayList<>();
        costs.forEach((input, amount) -> {
            FluidStack paid = input.fluid.copy();
            paid.amount = amount;
            escrow.add(paid);
        });
        NBTTagCompound single = receipts.tagCount() == 1 ? receipts.getCompoundTagAt(0) : new NBTTagCompound();
        String fingerprint = receipts.tagCount() == 1 ? single.getString("nativeFingerprint")
            : CriticalGTRecipes.fingerprint(receipts);
        return new RecipeMatch(
            "native_fusion",
            NO_ITEMS,
            escrow.toArray(new FluidStack[0]),
            NO_ITEMS,
            products.toArray(new FluidStack[0]),
            CriticalStellarPolicy.DURATION_TICKS,
            CriticalStellarPolicy.discountedEuPerTick(raw, parallel),
            0,
            fingerprint,
            single.getInteger("nativeDurationTicks"),
            single.getLong("nativeEuPerTick"),
            single.getLong("fusionThreshold"),
            parallel,
            CriticalStellarPolicy.BATCH_VERSION,
            this);
    }

    void writeRecipes(NBTTagCompound journal) {
        journal.setTag("fusionRecipes", receipts);
    }

    /** Validate the combined stock as well as the actual coloured routes before the first mutation. */
    public Result fund(MTECriticalMachine host) {
        List<Debit> draws = new ArrayList<>();
        for (Map.Entry<Input, Integer> entry : costs.entrySet()) {
            Input source = entry.getKey();
            if (!host.getCriticalInputHatches()
                .contains(source.hatch) || !source.hatch.isValid()
                || source.hatch.getColor() != paint.get(source.hatch)) return Result.SHORTAGE;
            draws.add(source.reserve(entry.getValue()));
        }
        List<Debit> checks = new ArrayList<>();
        totals
            .forEach((source, used) -> { if (used > costs.getOrDefault(source, 0)) checks.add(source.reserve(used)); });
        if (!CriticalEnergyPorts.canDebit(draws) || !checks.isEmpty() && !CriticalEnergyPorts.canDebit(checks))
            return Result.SHORTAGE;
        try {
            if (!CriticalEnergyPorts.commitDebits(draws)) return Result.COMMIT_FAILED;
            host.updateSlots();
            return Result.SUCCESS;
        } catch (RuntimeException failure) {
            return Result.COMMIT_FAILED;
        }
    }
}
