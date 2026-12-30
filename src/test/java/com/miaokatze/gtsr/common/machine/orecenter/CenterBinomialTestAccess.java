// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.Random;

/** Test-only bridge exposing package-private {@link CenterBinomial} methods to cross-package property suites. */
public final class CenterBinomialTestAccess {

    private CenterBinomialTestAccess() {}

    public static int sample(Random random, int trials, double probability) {
        return CenterBinomial.sample(random, trials, probability);
    }

    public static int geometric(Random random, int trials, double probability) {
        return CenterBinomial.geometric(random, trials, probability);
    }
}
