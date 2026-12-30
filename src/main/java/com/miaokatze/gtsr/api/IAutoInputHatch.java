// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.api;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

public interface IAutoInputHatch {

    boolean gtsr$isAutoInput();

    void gtsr$setAutoInput(boolean value);

    void gtsr$doAutoInput(IGregTechTileEntity aBaseMetaTileEntity, long aTick);
}
