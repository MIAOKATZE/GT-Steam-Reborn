// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.api.compat;

import java.util.function.BiPredicate;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.util.HatchElementBuilder;
import gregtech.api.util.IGTHatchAdder;

/** Existing facade over public builder delegates shared by GT5U .265/.275/.277; no version dispatch. */
public final class HatchElementBuilderCompat {

    private HatchElementBuilderCompat() {}

    public static <T> IGTHatchAdder<? super T> adder(HatchElementBuilder<T> builder) {
        return builder.getAdder();
    }

    public static <T> BiPredicate<? super T, ? super IGregTechTileEntity> shouldSkip(HatchElementBuilder<T> builder) {
        return builder.getShouldSkip();
    }
}
