// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.recovery;

/** Implemented by the scoped native GT lifecycle mixin. */
public interface IGtsrStructureRecovery {

    GtsrStructureRecovery.State gtsr$getStructureRecovery();

    default boolean gtsr$isWaitingForChunk() {
        return false;
    }
}
