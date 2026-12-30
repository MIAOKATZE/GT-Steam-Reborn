// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.structure;

import com.miaokatze.gtsr.common.machine.base.GtsrTranslatableStructureError;

import gregtech.api.structure.error.TranslatableText;

/** Send the hatch limit alongside GT's position error using GT's own translatable error codec. */
public final class GTSRRedstoneHatchLimitError extends GtsrTranslatableStructureError {

    public GTSRRedstoneHatchLimitError(int found) {
        super(TranslatableText.lang("gtsr.gui.redstone_hatch.limit", TranslatableText.literal(found)));
    }
}
