// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
