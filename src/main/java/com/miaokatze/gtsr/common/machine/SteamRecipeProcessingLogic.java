// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
    protected ParallelHelper createParallelHelper(@Nonnull GTRecipe recipe) {
        ParallelHelper helper = super.createParallelHelper(recipe);
        long baseWork = baseWorkMillis(recipe);
        previewFuel = batchSize > 1 ? selectFuel(baseWork, steamPerParallel(recipe)) : null;
        if (batchSize <= 1) return helper;

        long window = BATCH_TICKS * WORK_PER_TICK * (previewFuel == null ? 1 : previewFuel.speed());
        int nativeBatchLimit = (int) Math.min(batchSize, roundUp(window, baseWork));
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
        plannedFuel = helper.getCurrentParallel() > width ? previewFuel : null;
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

    private SteamFuel selectFuel(long work, double steamPerLane) {
        List<FluidStack> stacks = storedSteam.get();
        for (SteamFuel fuel : SteamFuel.PRIORITY) {
            if (!fuel.isAllowed(host.steamMaterialRank())) continue;
            long tickWork = Math.min(work, WORK_PER_TICK * fuel.speed());
            long worstCase = (long) Math.ceil(
                Math.abs(steamPerLane) * maxParallel * tickWork / (WORK_PER_TICK * fuel.billingDivisor()));
            for (FluidStack stack : stacks) {
                if (SteamFuel.of(stack) == fuel && stack.amount >= worstCase) return fuel;
            }
        }
        return null;
    }

    private static long roundUp(long numerator, long denominator) {
        return numerator / denominator + (numerator % denominator == 0 ? 0 : 1);
    }
}
