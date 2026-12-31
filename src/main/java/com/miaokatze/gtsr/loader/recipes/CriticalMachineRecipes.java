// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.loader.recipes;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.api.recipe.CriticalRecipeMaps;
import com.miaokatze.gtsr.api.recipe.CriticalRecipeMaps.SteamMode;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.critical.CompoundRecipe;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends;
import com.miaokatze.gtsr.common.critical.CriticalCompiledLayout;
import com.miaokatze.gtsr.common.critical.CriticalConfiguration;
import com.miaokatze.gtsr.common.critical.CriticalConstructionEconomy;
import com.miaokatze.gtsr.common.critical.CriticalConstructionProgress;
import com.miaokatze.gtsr.common.critical.CriticalEnergyMath;
import com.miaokatze.gtsr.common.critical.CriticalEnergyRuntime;
import com.miaokatze.gtsr.common.critical.CriticalFoundationChunk;
import com.miaokatze.gtsr.common.critical.CriticalGTRecipes;
import com.miaokatze.gtsr.common.critical.CriticalGeometry;
import com.miaokatze.gtsr.common.critical.CriticalLayoutDefinition;
import com.miaokatze.gtsr.common.critical.CriticalMachineKind;
import com.miaokatze.gtsr.common.critical.CriticalPlasmaCatalog;
import com.miaokatze.gtsr.common.critical.CriticalSolarIrradiation;
import com.miaokatze.gtsr.common.critical.CriticalSolarPolicy;
import com.miaokatze.gtsr.common.critical.CriticalStellarPolicy;
import com.miaokatze.gtsr.common.critical.CriticalTier;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.Materials;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTRecipe;
import gtPlusPlus.core.material.MaterialMisc;

/** Physical manufacturing recipes plus real work-recipe views. */
public final class CriticalMachineRecipes {

    private static boolean registered;

    private CriticalMachineRecipes() {}

    public static void register() {
        if (registered) return;
        CriticalManufacturingRecipes.registerShells();
        registerConstruction();
        registerSolar();
        registerTurbine();
        registerChemicalFuels();
        registerStellarLifecycle();
        for (GTRecipe original : RecipeMaps.fusionRecipes.getAllRecipes()) {
            if (!CriticalGTRecipes.supportedFusion(original)) continue;
            GTRecipe display = original.copy();
            display.mDuration = CriticalStellarPolicy.duration(original.mDuration);
            CriticalRecipeMaps.addFusionRecipe(display, original.mEUt, original.mDuration);
        }
        registered = true;
    }

    /** Freeze the exact canonical paid bill once at loadComplete, never in the NEI render loop. */
    private static void registerConstruction() {
        for (CriticalMachineKind kind : CriticalMachineKind.releasedValues()) {
            CriticalConfiguration config = new CriticalConfiguration(CriticalTier.T3, kind, 8, 0, 0);
            CriticalLayoutDefinition definition = CriticalLayoutDefinition.select(2, 31, false, config.tier, kind);
            CriticalCompiledLayout layout = CriticalCompiledLayout.get(definition, config);
            List<CriticalGeometry.Voxel> paid = new ArrayList<>();
            for (CriticalGeometry.Voxel voxel : layout.voxels())
                if (!CriticalLayoutDefinition.isLoom(voxel)) paid.add(voxel);
            CriticalConstructionEconomy economy = CriticalConstructionEconomy
                .freeze(config, paid, definition.cacheKey());
            ItemStack controller = switch (kind) {
                case SOLAR -> GTSRItemList.CriticalSolar.get(1);
                case TURBINE -> GTSRItemList.CriticalTurbine.get(1);
                case SUN -> GTSRItemList.CriticalSun.get(1);
                case BATTERY -> GTSRItemList.CriticalBattery.get(1);
                default -> throw new IllegalArgumentException("Unreleased construction " + kind);
            };
            for (int group = 0; group < 3; group++) {
                ItemStack[][] items = new ItemStack[3][];
                FluidStack[][] fluids = new FluidStack[3][];
                int[] steps = new int[] { 1, 1, 1 };
                List<ItemStack> allItems = new ArrayList<>();
                List<FluidStack> allFluids = new ArrayList<>();
                for (int row = 0; row < 3; row++) {
                    if (group == 0) {
                        items[row] = economy.itemsForDisplayRow(group, row, paid);
                        fluids[row] = economy.fluidsForDisplayRow(group, row, paid);
                        if (row == 0) steps[row] = CriticalRecipeMaps.EXAMPLE_CHUNKS * CriticalFoundationChunk.CELLS;
                        if (row == 1) {
                            steps[row] = CriticalFoundationChunk.HEATING_DURATION;
                            fluids[row][0].amount = CriticalFoundationChunk.HEATING_STEAM_PER_TICK;
                        }
                    } else {
                        CriticalConstructionEconomy.DisplayRow profile = economy.displayRowProfile(group, row, paid);
                        steps[row] = profile.steps;
                        items[row] = profile.perStepItems();
                        fluids[row] = profile.perStepFluids();
                    }
                    java.util.Collections.addAll(allItems, items[row]);
                    java.util.Collections.addAll(allFluids, fluids[row]);
                }
                GTRecipe recipe = GTValues.RA.stdBuilder()
                    .itemInputsUnsafe(allItems.toArray(new ItemStack[0]))
                    .itemOutputs(controller.copy())
                    .fluidInputs(allFluids.toArray(new FluidStack[0]))
                    .duration(CriticalConstructionProgress.STEP_DURATION)
                    .eut(0)
                    .build()
                    .orElseThrow(() -> new IllegalStateException("Invalid construction catalogue " + kind));
                CriticalRecipeMaps.addConstruction(recipe, kind, group, items, fluids, steps);
            }
        }
    }

    private static void registerStellarLifecycle() {
        GTRecipe ignition = GTValues.RA.stdBuilder()
            .fluidInputs(Materials.Helium3.getGas(CriticalStellarPolicy.IGNITION_HELIUM3_L))
            .fluidOutputs(Materials.Helium.getPlasma(CriticalStellarPolicy.IGNITION_HELIUM3_L / 2))
            .duration(CriticalStellarPolicy.DURATION_TICKS)
            .eut(0)
            .build()
            .orElseThrow(() -> new IllegalStateException("Invalid stellar ignition view"));
        CriticalRecipeMaps.addDisplayRecipe(
            CriticalMachineKind.SUN,
            ignition,
            "stellar_ignition",
            BigInteger.valueOf(CriticalStellarPolicy.IGNITION_EU));
        // A complete twenty-second phase preserves the real continuous helium/plasma conversion.
        GTRecipe sustain = GTValues.RA.stdBuilder()
            .fluidInputs(
                Materials.Helium3
                    .getGas(CriticalStellarPolicy.DURATION_TICKS * CriticalStellarPolicy.SUSTAIN_HELIUM3_L_PER_TICK))
            .fluidOutputs(
                Materials.Helium.getPlasma(
                    CriticalStellarPolicy.DURATION_TICKS / 2 * CriticalStellarPolicy.SUSTAIN_HELIUM3_L_PER_TICK))
            .duration(CriticalStellarPolicy.DURATION_TICKS)
            .eut(0)
            .build()
            .orElseThrow(() -> new IllegalStateException("Invalid stellar sustain view"));
        CriticalRecipeMaps.addDisplayRecipe(
            CriticalMachineKind.SUN,
            sustain,
            "stellar_sustain",
            BigInteger.valueOf(CriticalStellarPolicy.SUSTAIN_EUT));
    }

    private static void registerSolar() {
        BigInteger waterSampleEU = BigInteger.valueOf(150000);
        for (int mode = 0; mode < 6; mode++) {
            FluidStack steam = CriticalEnergyRuntime.steam(mode);
            if (steam == null) continue;
            // A small common energy sample fits native int fluid stacks in all six forms.
            steam.amount = CriticalSolarPolicy.steamLitres(CriticalSolarPolicy.waterHalfHeat(waterSampleEU), mode)
                .intValueExact();
            addSolar(
                GTModHandler.getDistilledWater(
                    CriticalSolarPolicy.waterLitres(BigInteger.valueOf(steam.amount), mode)
                        .intValueExact()),
                steam,
                waterSampleEU,
                SteamMode.values()[mode]);
        }
        BigInteger saltSampleEU = waterSampleEU.multiply(BigInteger.valueOf(CriticalSolarPolicy.SALT_POWER_MULTIPLIER));
        int saltLitres = CriticalSolarPolicy.saltLitres(saltSampleEU)
            .intValueExact();
        addSolar(
            MaterialMisc.SOLAR_SALT_COLD.getFluidStack(saltLitres),
            MaterialMisc.SOLAR_SALT_HOT.getFluidStack(saltLitres),
            saltSampleEU,
            SteamMode.SALT);
        for (CriticalPlasmaCatalog.Entry plasma : CriticalPlasmaCatalog.entries()) {
            GTRecipe recipe = GTValues.RA.stdBuilder()
                .fluidInputs(plasma.input.copy())
                .fluidOutputs(plasma.output.copy())
                .duration(CriticalEnergyMath.CYCLE_TICKS)
                .eut(0)
                .build()
                .orElseThrow(() -> new IllegalStateException("Invalid plasma view: " + plasma.id));
            CriticalRecipeMaps.addPlasmaDisplayRecipe(recipe, plasma);
        }
        for (GTRecipe reaction : CriticalSolarIrradiation.recipes())
            CriticalRecipeMaps.addDisplayRecipe(CriticalMachineKind.SOLAR, reaction, "solar_dust", BigInteger.ZERO);
    }

    private static void addSolar(FluidStack input, FluidStack output, BigInteger sampleEquivalentEU, SteamMode mode) {
        GTRecipe recipe = GTValues.RA.stdBuilder()
            .fluidInputs(input)
            .fluidOutputs(output)
            .duration(CriticalEnergyMath.CYCLE_TICKS)
            .eut(0)
            .build()
            .orElseThrow(() -> new IllegalStateException("Invalid solar conversion view: " + mode));
        CriticalRecipeMaps.addSolarDisplayRecipe(recipe, sampleEquivalentEU, mode);
    }

    private static void registerTurbine() {
        for (int mode = 0; mode < 6; mode++) {
            FluidStack steam = CriticalEnergyRuntime.steam(mode);
            if (steam == null) continue;
            steam.amount = mode < 3 ? 160 : 4;
            BigInteger baseEu = CriticalEnergyMath.steamHeatPerL(mode)
                .multiply(BigInteger.valueOf(steam.amount))
                .divide(BigInteger.valueOf(2));
            add(
                CriticalMachineKind.TURBINE,
                "turbine",
                new ItemStack[0],
                new ItemStack[0],
                new FluidStack[] { steam },
                new FluidStack[] { GTModHandler.getDistilledWater(mode < 3 ? 1 : 25) },
                baseEu);
        }
    }

    private static void registerChemicalFuels() {
        registerChemicalMixtures(CriticalGTRecipes.chemicalFuels());
    }

    private static void registerChemicalMixtures(List<CriticalGTRecipes.ChemicalFuel> fuels) {
        for (CompoundRecipe compound : CriticalChemicalBlends.examples(fuels)) {
            List<FluidStack> inputs = new ArrayList<>();
            BigInteger inputHeat = BigInteger.ZERO;
            for (CompoundRecipe.Component component : compound.components) {
                FluidStack input = component.fuel.fluid.copy();
                input.amount = component.ratio;
                inputs.add(input);
                inputHeat = inputHeat.add(component.fuel.euPerL.multiply(BigInteger.valueOf(component.ratio)));
            }
            GTRecipe recipe = GTValues.RA.stdBuilder()
                .fluidInputs(inputs.toArray(new FluidStack[0]))
                .duration(CriticalEnergyMath.CYCLE_TICKS)
                .eut(0)
                .build()
                .orElseThrow(() -> new IllegalStateException("Invalid chemical compound view: " + compound.id));
            CriticalRecipeMaps.addChemicalRecipe(recipe, compound, inputHeat, compound.example.generatedEU(inputHeat));
        }
    }

    private static void add(CriticalMachineKind kind, String operation, ItemStack[] items, ItemStack[] outputs,
        FluidStack[] fluids, FluidStack[] fluidOutputs, BigInteger baseEu) {
        GTRecipe recipe = GTValues.RA.stdBuilder()
            .itemInputs(items)
            .itemOutputs(outputs)
            .fluidInputs(fluids)
            .fluidOutputs(fluidOutputs)
            .duration(CriticalEnergyMath.CYCLE_TICKS)
            .eut(0)
            .build()
            .orElseThrow(() -> new IllegalStateException("Invalid critical runtime view: " + operation));
        CriticalRecipeMaps.addDisplayRecipe(kind, recipe, operation, baseEu);
    }
}
