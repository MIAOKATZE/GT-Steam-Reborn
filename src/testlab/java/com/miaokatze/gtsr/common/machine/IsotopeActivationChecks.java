// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import java.util.Arrays;

import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.isotope.Beam;
import com.miaokatze.gtsr.common.isotope.IsotopeMaterials;
import com.miaokatze.gtsr.common.isotope.IsotopeRecipes;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.GregTechAPI;

/** Exercise the GT search and parallel paths on copies, without writing to a player's machine. */
public final class IsotopeActivationChecks {

    private IsotopeActivationChecks() {}

    public static void verify(MTEIsotopeSource machine, int expectedNeutron, int expectedProton, int expectedItemChance,
        int expectedFluidChance) {
        verifyWindows(machine, Beam.NEUTRON, expectedNeutron, expectedItemChance, expectedFluidChance);
        var proton = (MTEIsotopeSource) GregTechAPI.METATILEENTITIES[MetaTileEntityID.SINGULARITY_PROTON_SOURCE.ID];
        verifyWindows(proton, Beam.PROTON, expectedProton, 0, 0);
        for (String key : new String[] { "nuclide_ag107", "nuclide_cd112", "nuclide_zn69", "msr_technetium_99" }) {
            var stack = IsotopeMaterials.item(key, 0, 1);
            var gap = MTEIsotopeSource
                .activationLogic(() -> Beam.NEUTRON, () -> key.equals("nuclide_zn69") ? 200 : 400, () -> 1, () -> 1200)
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
            int power = Beam.NEUTRON.power(220, 1200, level);
            var batch = MTEIsotopeSource.activationLogic(() -> Beam.NEUTRON, () -> 220, () -> coil, () -> 1200)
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
        GTSteamReborn.LOG.info("[GTSR] isotope activation verified: 484 boundaries, 4 gaps, 14 coils, 55 chances");
    }

    private static void verifyWindows(MTEIsotopeSource machine, Beam beam, int count, int expectedItemChance,
        int expectedFluidChance) {
        var map = beam == Beam.PROTON ? IsotopeRecipes.PROTON : IsotopeRecipes.ACTIVATION;
        if (machine.getRecipeMap() != map || map.getAllRecipes()
            .size() != count) throw new IllegalStateException("Wrong source map " + beam);
        int chance = 0, fluidChance = 0;
        for (var recipe : map.getAllRecipes()) {
            for (int i = 0; i < recipe.mOutputs.length; i++) if (recipe.getOutputChance(i) < 10000) chance++;
            for (int i = 0; i < recipe.mFluidOutputs.length; i++)
                if (recipe.getFluidOutputChance(i) < 10000) fluidChance++;
            int range = IsotopeRecipes.range(recipe);
            for (int bound : new int[] { range % 10000, range / 10000 }) {
                if (recipe.mEUt != beam.baseEUt(bound) || !map.containsInput(beam.supply(bound, 1)))
                    throw new IllegalStateException("Invalid power or supply " + beam + " " + bound);
                var inputs = recipe.copy();
                var logic = MTEIsotopeSource.activationLogic(() -> beam, () -> bound, () -> 1, beam::maximum)
                    .setMachine(machine)
                    .setVoidProtection(false, false)
                    .setRecipeMap(map)
                    .setAvailableVoltage(2097152)
                    .setAvailableAmperage(1)
                    .setInputFluids(inputs.mFluidInputs)
                    .setInputItems(inputs.mInputs);
                if (!logic.process()
                    .wasSuccessful() || logic.getCalculatedEut() != beam.power(bound, beam.maximum(), 1)
                    || logic.getCurrentParallels() != 1
                    || logic.getDuration() != recipe.mDuration)
                    throw new IllegalStateException(beam + " " + bound + ": " + recipe);
                if (logic.getOutputItems() != null) for (var item : logic.getOutputItems()) {
                    if (item != null && Arrays.stream(recipe.mOutputs)
                        .noneMatch(item::isItemEqual)) throw new IllegalStateException("Beam branch " + bound);
                }
                if (logic.getOutputFluids() != null) for (var fluid : logic.getOutputFluids()) {
                    if (fluid != null && Arrays.stream(recipe.mFluidOutputs)
                        .noneMatch(fluid::isFluidEqual)) throw new IllegalStateException("Fluid branch " + bound);
                }
            }
        }
        if (beam == Beam.NEUTRON && (chance != expectedItemChance || fluidChance != expectedFluidChance))
            throw new IllegalStateException(
                "Lost activation chances: item=" + chance
                    + "/"
                    + expectedItemChance
                    + " fluid="
                    + fluidChance
                    + "/"
                    + expectedFluidChance);
    }
}
