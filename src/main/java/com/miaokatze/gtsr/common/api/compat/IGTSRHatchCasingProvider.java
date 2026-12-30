// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.api.compat;

/** Provides the casing texture index used by GTSR hatches. */
public interface IGTSRHatchCasingProvider {

    /**
     * Returns the casing texture index for GTSR hatches.
     *
     * @return the casing texture index
     */
    int getGTSRHatchCasingTextureIndex();
}
