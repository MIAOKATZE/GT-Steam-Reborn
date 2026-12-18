// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.isotope;

public final class ActivationPower {

    private ActivationPower() {}

    public static int band(double energy) {
        return (int) Math.ceil(energy / 200d) - 1;
    }

    public static int baseEUt(double energy) {
        return 240 << (2 * band(energy));
    }

    public static double coefficient(double energy, int ceiling) {
        double x = Math.max(0, Math.min(1, (energy - 30) / Math.max(1, ceiling - 30)));
        return 1 + x * x;
    }

    public static int power(double energy, int ceiling, int level) {
        return (int) Math.ceil((double) baseEUt(energy) * coefficient(energy, ceiling) * (21 - level) / 20d);
    }
}
