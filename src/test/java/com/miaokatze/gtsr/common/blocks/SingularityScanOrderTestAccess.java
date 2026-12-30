// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.blocks;

/** Test-only bridge exposing package-private {@link SingularityScanOrder} methods to cross-package property suites. */
public final class SingularityScanOrderTestAccess {

    private SingularityScanOrderTestAccess() {}

    public static long pack(int dx, int dy, int dz, int distanceSquared) {
        return SingularityScanOrder.pack(dx, dy, dz, distanceSquared);
    }

    public static int x(long point) {
        return SingularityScanOrder.x(point);
    }

    public static int y(long point) {
        return SingularityScanOrder.y(point);
    }

    public static int z(long point) {
        return SingularityScanOrder.z(point);
    }

    public static int distanceSquared(long point) {
        return SingularityScanOrder.distanceSquared(point);
    }

    public static void sort(long[] points, int used) {
        SingularityScanOrder.sort(points, used);
    }
}
