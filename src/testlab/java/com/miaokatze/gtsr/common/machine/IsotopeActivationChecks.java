// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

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
                var logic = MTEIsotopeSource.activationLogic(() -> bound, () -> 1)
                    .setMachine(machine)
                    .setVoidProtection(false, false)
                    .setRecipeMap(IsotopeRecipes.ACTIVATION)
                    .setAvailableVoltage(512)
                    .setAvailableAmperage(1);
                if (liquid) logic.setInputFluids(recipe.mFluidInputs[0].copy());
                else logic.setInputItems(recipe.mInputs[0].copy());
                if (!logic.process()
                    .wasSuccessful() || logic.getCalculatedEut() != 512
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
        if (chance != 44 || fluidChance != 9) throw new IllegalStateException("Lost activation chances");
        for (String key : new String[] { "nuclide_ag107", "nuclide_cd112" }) {
            var stack = IsotopeMaterials.item(key, 0, 1);
            var gap = MTEIsotopeSource.activationLogic(() -> 400, () -> 1)
                .setMachine(machine)
                .setVoidProtection(false, false)
                .setRecipeMap(IsotopeRecipes.ACTIVATION)
                .setAvailableVoltage(512)
                .setAvailableAmperage(1)
                .setInputItems(stack);
            if (gap.process()
                .wasSuccessful() || stack.stackSize != 1) throw new IllegalStateException("NKE gap " + key);
        }
        for (int level = 1; level <= 14; level++) {
            int coil = level;
            int count = level * 8;
            int power = (512 * (21 - level) + 19) / 20;
            var batch = MTEIsotopeSource.activationLogic(() -> 220, () -> coil)
                .setMachine(machine)
                .setVoidProtection(false, false)
                .setRecipeMap(IsotopeRecipes.ACTIVATION)
                .setAvailableVoltage(512L * count)
                .setAvailableAmperage(1)
                .setInputItems(IsotopeMaterials.item("nuclide_ag107", 0, count + 1));
            if (!batch.process()
                .wasSuccessful() || batch.getCurrentParallels() != count || batch.getCalculatedEut() != power * count)
                throw new IllegalStateException("Coil " + coil);
        }
        GTSteamReborn.LOG.info("[GTSR] isotope activation verified: 294 boundaries, 2 gaps, 14 coils, 44 chances");
    }
}
