// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.api.compat;

/** A controller that owns its steam/input/output implementation. */
public interface ISelfManagedSteamMachine {

    boolean gtsr$allowsCoolingRegistration();
}
