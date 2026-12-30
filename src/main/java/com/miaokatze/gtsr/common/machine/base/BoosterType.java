// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import bartworks.system.material.Werkstoff;
import bartworks.system.material.WerkstoffLoader;
import gregtech.api.enums.Materials;

/**
 * Shared booster reagent categories and null-safe fluid resolution.
 */
public enum BoosterType {

    PARALLEL,
    SPEED,
    PRIMARY_OUTPUT,
    SECONDARY_OUTPUT,
    STEAM_SAVER;

    public static final String BOOSTER_COOLANT_FLUID = "ic2coolant";

    public Fluid resolveFluid() {
        return resolveBoosterFluid(this);
    }

    public static Fluid resolveBoosterFluid(BoosterType type) {
        if (type == null) return null;
        if (type == PARALLEL) return toFluid(Materials.NitricAcid.getFluid(1));
        if (type == SPEED) return toFluid(Materials.HydrochloricAcid.getFluid(1));
        if (type == PRIMARY_OUTPUT) return toFluid(Materials.SulfuricAcid.getFluid(1));
        if (type == SECONDARY_OUTPUT) return toWerkstoffFluid(WerkstoffLoader.AmmoniumChloride);
        if (type == STEAM_SAVER) {
            Fluid coolant = FluidRegistry.getFluid(BOOSTER_COOLANT_FLUID);
            return coolant != null ? coolant : toFluid(Materials.SuperCoolant.getFluid(1));
        }
        return null;
    }

    private static Fluid toWerkstoffFluid(Werkstoff werkstoff) {
        try {
            FluidStack stack = werkstoff != null ? werkstoff.getFluidOrGas(1) : null;
            return stack != null ? stack.getFluid() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Fluid toFluid(FluidStack stack) {
        return stack != null ? stack.getFluid() : null;
    }
}
