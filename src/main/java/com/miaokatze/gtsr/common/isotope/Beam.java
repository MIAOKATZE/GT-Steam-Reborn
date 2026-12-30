// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.isotope;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

/** Operating limits shared by the controller, terminal and NEI. Supply is never a recipe input. */
public enum Beam {

    NEUTRON(30, 3, new int[] { 200, 400, 600, 800, 1000, 1200 }, new int[] { 20, 10, 20, 10, 20, 40 }, "heavywater",
        "deuterium", "deuterium", "tritium", "tritium", "helium-3"),
    PROTON(2, 4, new int[] { 35, 100, 300, 700, 1200, 2000 }, new int[] { 10, 20, 40, 80, 160, 320 },
        "high_purity_hydrogen");

    public final int minimum;
    public final int firstTier;
    private final int[] ends, rates;
    private final String[] media;

    Beam(int minimum, int firstTier, int[] ends, int[] rates, String... media) {
        this.minimum = minimum;
        this.firstTier = firstTier;
        this.ends = ends;
        this.rates = rates;
        this.media = media;
    }

    public int band(int energy) {
        if (energy >= minimum) {
            for (int i = 0; i < ends.length; i++) if (energy <= ends[i]) return i;
        }
        throw new IllegalArgumentException("Energy outside source range: " + energy);
    }

    public int ceiling(int hatchTier, boolean critical) {
        if (hatchTier < firstTier) return 0;
        return ends[Math.min(ends.length - 1, hatchTier - firstTier + (critical ? 1 : 0))];
    }

    public int maximum() {
        return ends[ends.length - 1];
    }

    public String medium(int energy) {
        return media[Math.min(media.length - 1, band(energy))];
    }

    public FluidStack supply(int energy, int amount) {
        return IsotopeMaterials.fluid(medium(energy), amount);
    }

    public boolean accepts(Fluid fluid) {
        for (String key : media) if (IsotopeMaterials.fluid(key, 1)
            .getFluid() == fluid) return true;
        return false;
    }

    public int ratePerSecond(int energy) {
        return rates[band(energy)];
    }

    /** Machine-wide fluid needed for one batch at its actual accelerated duration, independent of parallel count. */
    public int batchVolume(int energy, int durationTicks) {
        if (durationTicks <= 0) throw new IllegalArgumentException("Duration must be positive: " + durationTicks);
        return Math.max(1, (int) (((long) ratePerSecond(energy) * durationTicks + 19) / 20));
    }

    /** Integer apportionment keeps the full debit exact even for short, highly parallel runs. */
    public static int due(int volume, int tick, int duration) {
        return (int) ((long) volume * Math.max(0, Math.min(tick, duration)) / duration);
    }

    public double coefficient(double energy, int ceiling) {
        double x = Math.max(0, Math.min(1, (energy - minimum) / Math.max(1, ceiling - minimum)));
        return 1 + x * x;
    }

    public int baseEUt(int energy) {
        return (this == PROTON ? 960 : 240) << (2 * band(energy));
    }

    public int power(double energy, int ceiling, int coil) {
        return (int) Math.ceil(baseEUt((int) Math.ceil(energy)) * coefficient(energy, ceiling) * (21 - coil) / 20d);
    }
}
