// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.bootstrap;

/** Frozen profiles are exact matches; nearby, decorated and missing versions stay unverified. */
public final class GTNHCompatibilityBootstrapContract {

    public static void main(String[] args) {
        require("2.9.0".equals(GTNHCompatibilityBootstrap.profileFor("5.09.54.265")));
        require("2.9.1".equals(GTNHCompatibilityBootstrap.profileFor("5.09.54.275")));
        require("2.9.2".equals(GTNHCompatibilityBootstrap.profileFor("5.09.54.277")));
        require("2.9.3".equals(GTNHCompatibilityBootstrap.profileFor("5.09.54.279")));
        for (String unknown : new String[] { null, "", "missing", "5.09.54.264", "5.09.54.278", "5.09.54.280",
            "5.09.54.277-dirty", "5.09.54.279-dirty" }) {
            require(GTNHCompatibilityBootstrap.profileFor(unknown) == null);
        }
        System.out.println("GTNH bootstrap profiles: 12 checks PASS");
    }

    private static void require(boolean condition) {
        if (!condition) throw new AssertionError("Unexpected GTNH compatibility profile");
    }
}
