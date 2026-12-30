// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.steam;

import java.util.List;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.google.common.collect.ImmutableList;

import gregtech.api.util.GTModHandler;

public enum SteamFuel {

    STEAM("steam", 1, 1, 1, null),
    SUPERHEATED("ic2superheatedsteam", 2, 4, 1, STEAM),
    SUPERCRITICAL("supercriticalsteam", 5, 16, 1, SUPERHEATED),
    DENSE_STEAM("densesteam", 4, 1, 1000, null),
    DENSE_SUPERHEATED("densesuperheatedsteam", 4, 4, 1000, DENSE_STEAM),
    DENSE_SUPERCRITICAL("densesupercriticalsteam", 5, 16, 1000, DENSE_SUPERHEATED);

    public static final List<SteamFuel> PRIORITY = ImmutableList
        .of(DENSE_SUPERCRITICAL, SUPERCRITICAL, DENSE_SUPERHEATED, SUPERHEATED, DENSE_STEAM, STEAM);

    private final String registryName;
    private final int minimumRank;
    private final int speed;
    private final int density;
    private final SteamFuel cooled;

    SteamFuel(String registryName, int minimumRank, int speed, int density, SteamFuel cooled) {
        this.registryName = registryName;
        this.minimumRank = minimumRank;
        this.speed = speed;
        this.density = density;
        this.cooled = cooled;
    }

    public static SteamFuel of(FluidStack stack) {
        return stack == null ? null : of(stack.getFluid());
    }

    public static SteamFuel of(Fluid fluid) {
        if (fluid == null) return null;
        return switch (fluid.getName()) {
            case "steam", "ic2steam" -> STEAM;
            case "ic2superheatedsteam" -> SUPERHEATED;
            case "supercriticalsteam" -> SUPERCRITICAL;
            case "densesteam" -> DENSE_STEAM;
            case "densesuperheatedsteam" -> DENSE_SUPERHEATED;
            case "densesupercriticalsteam" -> DENSE_SUPERCRITICAL;
            default -> {
                FluidStack stack = new FluidStack(fluid, 1);
                if (GTModHandler.isSuperHeatedSteam(stack)) yield SUPERHEATED;
                yield GTModHandler.isAnySteam(stack) ? STEAM : null;
            }
        };
    }

    public static SteamFuel load(String name) {
        if (name == null || name.isEmpty()) return null;
        try {
            return valueOf(name);
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    public boolean isAllowed(int materialRank) {
        return materialRank >= minimumRank && materialRank <= 6;
    }

    public int speed() {
        return speed;
    }

    public int density() {
        return density;
    }

    public boolean isDense() {
        return density > 1;
    }

    public boolean isSupercritical() {
        return speed == 16;
    }

    public boolean condenses() {
        return cooled == null;
    }

    public int billingDivisor() {
        return isDense() ? 2 * density : 1;
    }

    public Fluid resolveFluid() {
        return FluidRegistry.getFluid(registryName);
    }

    public Fluid coolant() {
        if (cooled != null) return cooled.resolveFluid();
        FluidStack water = GTModHandler.getDistilledWater(1);
        return water == null ? null : water.getFluid();
    }
}
