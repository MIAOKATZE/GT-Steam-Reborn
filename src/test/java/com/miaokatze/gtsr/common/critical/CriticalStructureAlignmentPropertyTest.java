// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraftforge.common.util.ForgeDirection;

/** Guards historical commits a1d7e981 and 62d9d778 (structure alignment rotation isometry and shape involutions). */
class CriticalStructureAlignmentPropertyTest {

    @Property(tries = 200)
    void rotateAndUnrotateAreExactIsometricInverses(@ForAll @IntRange(min = -10000, max = 10000) int x,
        @ForAll @IntRange(min = -10000, max = 10000) int z, @ForAll ForgeDirection rawDirection) {
        ForgeDirection normalized = CriticalStructureAlignment.horizontal(rawDirection);
        assertTrue(
            normalized == ForgeDirection.NORTH || normalized == ForgeDirection.SOUTH
                || normalized == ForgeDirection.EAST
                || normalized == ForgeDirection.WEST);

        int rx = CriticalStructureAlignment.rotateX(x, z, rawDirection);
        int rz = CriticalStructureAlignment.rotateZ(x, z, rawDirection);
        assertEquals((long) x * x + (long) z * z, (long) rx * rx + (long) rz * rz);

        double ux = CriticalStructureAlignment.unrotateX(rx, rz, rawDirection);
        double uz = CriticalStructureAlignment.unrotateZ(rx, rz, rawDirection);
        assertEquals((double) x, ux + 0.0);
        assertEquals((double) z, uz + 0.0);

        double yaw = CriticalStructureAlignment.yawDegrees(rawDirection);
        assertTrue(yaw == 0D || yaw == -90D || yaw == 90D || yaw == 180D);
    }

    @Property(tries = 200)
    void shapeCoordinatesAreInvolutions(@ForAll @IntRange(min = -256, max = 256) int coord, @ForAll boolean selector) {
        int a1 = CriticalStructureAlignment.shapeA(coord, selector);
        int a2 = CriticalStructureAlignment.shapeA(a1, selector);
        assertEquals(coord, a2);

        int c1 = CriticalStructureAlignment.shapeC(coord, selector);
        int c2 = CriticalStructureAlignment.shapeC(c1, selector);
        assertEquals(coord, c2);
    }
}
