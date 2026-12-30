// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;

import gregtech.api.enums.Materials;

/**
 * Six-grade steam equivalence and fluid resolution shared by multi-grade steam machines.
 * <p>
 * Ordinal order is persisted in machine NBT (e.g. {@code CenterSteamKind}) and must not be reordered.
 */
public enum SteamGrade {

    STEAM(1, "steam"),
    SUPERHEATED_STEAM(2, "ic2superheatedsteam"),
    SUPERCRITICAL_STEAM(4, "supercriticalsteam"),
    DENSE_STEAM(1000, "densesteam"),
    DENSE_SUPERHEATED_STEAM(2000, "densesuperheatedsteam"),
    DENSE_SUPERCRITICAL_STEAM(4000, "densesupercriticalsteam");

    private final int divisor;
    private final String fluidName;

    SteamGrade(int divisor, String fluidName) {
        this.divisor = divisor;
        this.fluidName = fluidName;
    }

    public int getDivisor() {
        return divisor;
    }

    public String getFluidName() {
        return fluidName;
    }

    public Fluid resolveFluid() {
        switch (this) {
            case STEAM:
                return Materials.Steam.mGas;
            case SUPERHEATED_STEAM:
            case SUPERCRITICAL_STEAM:
                return FluidRegistry.getFluid(fluidName);
            case DENSE_STEAM:
                return Materials.DenseSteam.mGas;
            case DENSE_SUPERHEATED_STEAM:
                return Materials.DenseSuperheatedSteam.mGas;
            case DENSE_SUPERCRITICAL_STEAM:
                return Materials.DenseSupercriticalSteam.mGas;
            default:
                return null;
        }
    }
}
