// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.steam;

/** Opts a GT++ steam controller into material-gated processing fuels. */
public interface SteamFuelHost {

    int steamMaterialRank();

    default long steamWorkMillis(int nativeDuration) {
        return 1000L * nativeDuration;
    }

    /** Independent machine cycles share a native time window when the mode and material match. */
    default int steamCycleGroupKey() {
        return -1;
    }

    default SteamFuel steamPlannedRecipeFuel() {
        return null;
    }

    /** Read-only balance in thousandths of the ordinary-equivalent steam used by processing recipes. */
    default long gtsr$steamFuelCredit(SteamFuel fuel) {
        return 0;
    }
}
