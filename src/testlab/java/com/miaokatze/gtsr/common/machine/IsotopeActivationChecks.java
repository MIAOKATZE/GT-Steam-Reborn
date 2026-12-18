// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import com.miaokatze.gtsr.common.isotope.ActivationPower;
import com.miaokatze.gtsr.common.isotope.IsotopeMaterials;
import com.miaokatze.gtsr.common.isotope.IsotopeRecipes;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.util.GTRecipeConstants;

/** Exercise the GT search and parallel paths on copies, without writing to a player's machine. */
public final class IsotopeActivationChecks {

    private IsotopeActivationChecks() {}

    public static void verify(MTEIsotopeSource machine) {
        int chance = 0, fluidChance = 0;
        for (var recipe : IsotopeRecipes.ACTIVATION.getAllRecipes()) {
            boolean liquid = recipe.mFluidInputs.length == 1;
            int probability = liquid ? recipe.getFluidOutputChance(0) : recipe.getOutputChance(0);
            if (probability < 10000) {
                chance++;
                if (liquid) fluidChance++;
            }
            int range = recipe.getMetadataOrDefault(GTRecipeConstants.NKE_RANGE, 0);
            for (int bound : new int[] { range % 10000, range / 10000 }) {
                if (recipe.mEUt != ActivationPower.baseEUt(bound))
                    throw new IllegalStateException("Base EU/t " + bound);
                var logic = MTEIsotopeSource.activationLogic(() -> bound, () -> 1, () -> 1200)
                    .setMachine(machine)
                    .setVoidProtection(false, false)
                    .setRecipeMap(IsotopeRecipes.ACTIVATION)
                    .setAvailableVoltage(524288)
                    .setAvailableAmperage(1);
                if (liquid) logic.setInputFluids(recipe.mFluidInputs[0].copy());
                else logic.setInputItems(recipe.mInputs[0].copy());
                if (!logic.process()
                    .wasSuccessful() || logic.getCalculatedEut() != ActivationPower.power(bound, 1200, 1)
                    || logic.getCurrentParallels() != 1
                    || logic.getDuration() != recipe.mDuration)
                    throw new IllegalStateException("NKE " + bound + ": " + recipe);
                if (!liquid) for (var item : logic.getOutputItems()) {
                    if (item != null && !item.isItemEqual(recipe.mOutputs[0]))
                        throw new IllegalStateException("NKE branch " + bound);
                }
                if (liquid) for (var fluid : logic.getOutputFluids()) {
                    if (fluid != null && !fluid.isFluidEqual(recipe.mFluidOutputs[0]))
                        throw new IllegalStateException("Fluid NKE " + bound);
                }
            }
        }
        if (chance != 52 || fluidChance != 11) throw new IllegalStateException("Lost activation chances");
        for (String key : new String[] { "nuclide_ag107", "nuclide_cd112", "nuclide_zn69", "msr_technetium_99" }) {
            var stack = IsotopeMaterials.item(key, 0, 1);
            var gap = MTEIsotopeSource
                .activationLogic(() -> key.equals("nuclide_zn69") ? 200 : 400, () -> 1, () -> 1200)
                .setMachine(machine)
                .setVoidProtection(false, false)
                .setRecipeMap(IsotopeRecipes.ACTIVATION)
                .setAvailableVoltage(524288)
                .setAvailableAmperage(1)
                .setInputItems(stack);
            if (gap.process()
                .wasSuccessful() || stack.stackSize != 1) throw new IllegalStateException("NKE gap " + key);
        }
        for (int level = 1; level <= 14; level++) {
            int coil = level;
            int count = level * 8;
            int power = ActivationPower.power(220, 1200, level);
            var batch = MTEIsotopeSource.activationLogic(() -> 220, () -> coil, () -> 1200)
                .setMachine(machine)
                .setVoidProtection(false, false)
                .setRecipeMap(IsotopeRecipes.ACTIVATION)
                .setAvailableVoltage((long) power * count)
                .setAvailableAmperage(1)
                .setInputItems(IsotopeMaterials.item("nuclide_ag107", 0, count + 1));
            if (!batch.process()
                .wasSuccessful() || batch.getCurrentParallels() != count || batch.getCalculatedEut() != power * count)
                throw new IllegalStateException("Coil " + coil);
        }
        GTSteamReborn.LOG.info("[GTSR] isotope activation verified: 320 boundaries, 4 gaps, 14 coils, 52 chances");
    }
}
