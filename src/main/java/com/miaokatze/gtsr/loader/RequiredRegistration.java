// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.loader;

/** Required content cannot leave startup running against a partially populated item or machine catalog. */
public final class RequiredRegistration {

    private RequiredRegistration() {}

    public static void run(String phase, String group, Runnable registration) {
        try {
            registration.run();
        } catch (RuntimeException | LinkageError cause) {
            throw new IllegalStateException(
                "[GTSR] Required registration failed: phase=" + phase + ", group=" + group,
                cause);
        }
    }
}
