// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import java.util.List;
import java.util.function.Supplier;

import javax.annotation.Nonnull;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.steam.SteamFuelHost;

import gregtech.api.logic.ProcessingLogic;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.OverclockCalculator;
import gregtech.api.util.ParallelHelper;

/** Retains GT input/output handling while applying its 128-tick batch window to material and fuel speed. */
abstract class SteamRecipeProcessingLogic extends ProcessingLogic {

    private static final long WORK_PER_TICK = 1000;
    private static final int BATCH_TICKS = 128;
    private final SteamFuelHost host;
    private final Supplier<List<FluidStack>> storedSteam;
    private SteamFuel previewFuel, plannedFuel;
    private int previewParallel, recipeEfficiency;
    private long previewBudget;
    private long workMillis;
    private int nativeDuration;

    SteamRecipeProcessingLogic(SteamFuelHost host, Supplier<List<FluidStack>> storedSteam) {
        this.host = host;
        this.storedSteam = storedSteam;
    }

    protected abstract long baseWorkMillis(GTRecipe recipe);

    /** Follows the sign convention of the underlying machine's GT processing logic. */
    protected abstract double steamPerParallel(GTRecipe recipe);

    protected long calculatorRecipeEUt(GTRecipe recipe) {
        return recipe.mEUt;
    }

    @Override
    @Nonnull
    protected CheckRecipeResult validateRecipe(@Nonnull GTRecipe recipe) {
        previewFuel = null;
        previewParallel = maxParallel;
        previewBudget = 0;
        var controller = (MTEMultiBlockBase) machine;
        // GT sets this efficiency after a successful recipe check, before the first running tick.
        recipeEfficiency = Math.max(1000, 10_000 - 1000 * (controller.getIdealStatus() - controller.getRepairStatus()));
        if (steamPerParallel(recipe) == 0) return CheckRecipeResultRegistry.SUCCESSFUL;

        List<FluidStack> stacks = storedSteam.get();
        long work = baseWorkMillis(recipe);
        for (SteamFuel fuel : SteamFuel.PRIORITY) {
            if (!fuel.isAllowed(host.steamMaterialRank())) continue;
            long budget = availableWorkFuel(fuel, stacks);
            int width = affordableParallel(recipe, Math.min(work, WORK_PER_TICK * fuel.speed()), budget);
            if (width == 0) continue;
            if (previewFuel == null || width == maxParallel) {
                previewFuel = fuel;
                previewParallel = width;
                previewBudget = budget;
            }
            if (width == maxParallel) break;
        }
        return previewFuel == null ? CheckRecipeResultRegistry.NO_FUEL_FOUND : CheckRecipeResultRegistry.SUCCESSFUL;
    }

    private long availableWorkFuel(SteamFuel fuel, List<FluidStack> stacks) {
        int largestStock = 0;
        for (FluidStack stack : stacks) {
            // getAllSteamStacks totals each native fluid identity. Different identities cannot pay one tick together.
            if (SteamFuel.of(stack) == fuel) largestStock = Math.max(largestStock, stack.amount);
        }
        long stock = largestStock * WORK_PER_TICK * fuel.billingDivisor();
        long credit = largestStock > 0 || fuel.resolveFluid() != null ? host.gtsr$steamFuelCredit(fuel) : 0;
        return Math.min(credit, Long.MAX_VALUE - stock) + stock;
    }

    private int affordableParallel(GTRecipe recipe, long firstWork, long budget) {
        long affordableRate = budget / firstWork;
        if (workRate(recipe, maxParallel) <= affordableRate) return maxParallel;

        long nativeLimit = ((affordableRate + 1) * recipeEfficiency - 1) / 10_000;
        double lane = steamPerParallel(recipe);
        // GT takes ceil of signed consumption before translating it to a positive steam rate.
        double width = lane > 0 ? Math.floor(nativeLimit / lane) : Math.ceil((nativeLimit + 1) / -lane) - 1;
        int estimate = (int) Math.max(0, Math.min(maxParallel - 1, width));
        // Confirm adjacent integer widths against the same native rounding on fractional furnace rates.
        if (workRate(recipe, estimate + 1) <= affordableRate) return estimate + 1;
        return estimate > 0 && workRate(recipe, estimate) > affordableRate ? estimate - 1 : estimate;
    }

    private long workRate(GTRecipe recipe, int width) {
        long rawRecipeEUt = calculatorRecipeEUt(recipe);
        long consumption = (long) Math.ceil((rawRecipeEUt * width) * (steamPerParallel(recipe) / rawRecipeEUt));
        return Math.max(1, Math.abs(consumption) * 10_000 / recipeEfficiency);
    }

    @Override
    @Nonnull
    protected ParallelHelper createParallelHelper(@Nonnull GTRecipe recipe) {
        ParallelHelper helper = super.createParallelHelper(recipe).setMaxParallel(previewParallel);
        if (batchSize <= 1) return helper;

        long baseWork = baseWorkMillis(recipe);
        long workPerTick = WORK_PER_TICK * (previewFuel == null ? 1 : previewFuel.speed());
        long paidWork = previewFuel == null ? workPerTick : previewBudget / workRate(recipe, previewParallel);
        // A short recipe may fit while the resulting first batched tick does not.
        long window = paidWork < workPerTick ? paidWork : BATCH_TICKS * workPerTick;
        int nativeBatchLimit = (int) Math
            .min(batchSize, isRecipeLocked ? window / baseWork : roundUp(window, baseWork));
        helper.enableBatchMode(Math.max(1, nativeBatchLimit));
        if (nativeBatchLimit <= 1 || isRecipeLocked) return helper;

        // Native logic consumes the first parallel set before requesting the extra recipes.
        return helper.setMaxParallelCalculator(new ParallelHelper.MaxParallelCalculator() {

            private int firstWidth;

            @Override
            public double calculate(GTRecipe candidate, int maximum, FluidStack[] fluids, ItemStack[] items) {
                if (firstWidth == 0) {
                    double width = candidate.maxParallelCalculatedByInputs(maximum, fluids, items);
                    firstWidth = (int) width;
                    return width;
                }
                long fittingExtra = ((window - baseWork) * firstWidth) / baseWork;
                return candidate.maxParallelCalculatedByInputs((int) Math.min(maximum, fittingExtra), fluids, items);
            }
        });
    }

    @Override
    @Nonnull
    protected OverclockCalculator createOverclockCalculator(@Nonnull GTRecipe recipe) {
        long realTickWork = WORK_PER_TICK * (previewFuel == null ? 1 : previewFuel.speed());
        long work = baseWorkMillis(recipe);
        long recipeEUt = calculatorRecipeEUt(recipe);
        int admissionDuration = (int) Math.max(1L, isRecipeLocked ? roundUp(work, realTickWork) : work / realTickWork);
        return new OverclockCalculator() {

            @Override
            protected void calculateOverclock() {
                setParallel(getCurrentParallel());
                super.calculateOverclock();
            }
        }.setRecipeEUt(recipeEUt)
            .setEUt(Math.abs((long) recipe.mEUt))
            .setEUtDiscount(recipeEUt == 0 ? 1 : steamPerParallel(recipe) / recipeEUt)
            .setDuration(admissionDuration)
            .setNoOverclock(true);
    }

    @Override
    protected double calculateDuration(@Nonnull GTRecipe recipe, @Nonnull ParallelHelper helper,
        @Nonnull OverclockCalculator calculator) {
        int width = Math.max(1, calculator.getCurrentParallel());
        workMillis = roundUp(baseWorkMillis(recipe) * helper.getCurrentParallel(), width);
        long ticks = Math.max(1L, roundUp(workMillis, WORK_PER_TICK));
        nativeDuration = (int) Math.min(Integer.MAX_VALUE, ticks);
        plannedFuel = previewFuel;
        return ticks;
    }

    long workMillis(int duration) {
        return nativeDuration == duration && workMillis > 0 ? workMillis : WORK_PER_TICK * duration;
    }

    SteamFuel plannedFuel() {
        return plannedFuel;
    }

    void saveWork(NBTTagCompound nbt, int duration) {
        if (duration > 0 && duration == nativeDuration && workMillis > 0) {
            nbt.setInteger("gtsrRecipeNativeDuration", nativeDuration);
            nbt.setLong("gtsrRecipeWorkMillis", workMillis);
            if (plannedFuel != null) nbt.setString("gtsrRecipePlannedFuel", plannedFuel.name());
        }
    }

    void loadWork(NBTTagCompound nbt) {
        nativeDuration = nbt.getInteger("gtsrRecipeNativeDuration");
        workMillis = nbt.getLong("gtsrRecipeWorkMillis");
        plannedFuel = SteamFuel.load(nbt.getString("gtsrRecipePlannedFuel"));
    }

    private static long roundUp(long numerator, long denominator) {
        return numerator / denominator + (numerator % denominator == 0 ? 0 : 1);
    }
}
