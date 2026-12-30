// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.api.compat;

import java.util.List;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;

/** Additional steam tanks whose hatch type differs from the native input lists. */
public interface IAdditionalSteamSourceHolder {

    List<MTEHatch> gtsr$getAdditionalSteamSources();

    default boolean gtsr$addAdditionalSteamSource(IGregTechTileEntity tile, int casing) {
        return false;
    }
}
