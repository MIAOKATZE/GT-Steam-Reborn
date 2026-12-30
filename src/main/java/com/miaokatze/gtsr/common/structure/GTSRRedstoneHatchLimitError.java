// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.structure;

import com.miaokatze.gtsr.common.machine.base.GtsrTranslatableStructureError;

import gregtech.api.structure.error.TranslatableText;

/** Send the hatch limit alongside GT's position error using GT's own translatable error codec. */
public final class GTSRRedstoneHatchLimitError extends GtsrTranslatableStructureError {

    public GTSRRedstoneHatchLimitError(int found) {
        super(TranslatableText.lang("gtsr.gui.redstone_hatch.limit", TranslatableText.literal(found)));
    }
}
