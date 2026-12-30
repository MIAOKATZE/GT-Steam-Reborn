// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.compat.gtnl;

import gregtech.api.util.GTUtility;

/** Read-only bridge to the supported upstream SteamTypes values. */
public interface GTNLSteamType {

    GTUtility.FluidId gtsr$getFluid();

    int gtsr$getEfficiencyFactor();
}
