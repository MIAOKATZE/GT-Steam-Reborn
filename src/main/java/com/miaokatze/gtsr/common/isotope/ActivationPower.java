// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.isotope;

public final class ActivationPower {

    private ActivationPower() {}

    public static int band(double energy) {
        return Beam.NEUTRON.band(Math.max(Beam.NEUTRON.minimum, (int) Math.ceil(energy)));
    }

    public static int baseEUt(double energy) {
        return Beam.NEUTRON.baseEUt(Math.max(Beam.NEUTRON.minimum, (int) Math.ceil(energy)));
    }

    public static double coefficient(double energy, int ceiling) {
        return Beam.NEUTRON.coefficient(energy, ceiling);
    }

    public static int power(double energy, int ceiling, int level) {
        return Beam.NEUTRON.power(energy, ceiling, level);
    }
}
