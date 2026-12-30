// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraftforge.common.util.ForgeDirection;

class CriticalNativeTileScanPropertyTest {

    private static final ForgeDirection[] FRAMES = { ForgeDirection.NORTH, ForgeDirection.SOUTH, ForgeDirection.WEST,
        ForgeDirection.EAST, ForgeDirection.UP, ForgeDirection.DOWN, ForgeDirection.UNKNOWN, null };

    private static final ForgeDirection[] HORIZONTAL = { ForgeDirection.NORTH, ForgeDirection.EAST,
        ForgeDirection.SOUTH, ForgeDirection.WEST };

    @Example
    void skippingStableScanKeepsDamageAndHeatDecisions() {
        for (int flags = 0; flags < 256; flags++) {
            checkDecision(flags, false);
            checkDecision(flags, true);
        }
    }

    private static void checkDecision(int flags, boolean restart) {
        boolean loaded = (flags & 1) != 0;
        boolean cached = (flags & 2) != 0;
        boolean validGeometry = cached || (flags & 4) != 0;
        boolean active = (flags & 8) != 0;
        boolean recovering = (flags & 16) != 0;
        boolean otherwisePending = (flags & 32) != 0;
        boolean damaged = (flags & 64) != 0;
        boolean nativePending = (flags & 128) != 0;
        // A cache miss can restart recovery while validating, before the second recovery read.
        boolean recoveringNow = active && (recovering || (!cached && restart));
        boolean scan = CriticalMachineState.needsNativeScan(loaded, validGeometry, recoveringNow);
        if (!loaded || !validGeometry || !recoveringNow) assertFalse(scan);
        else assertTrue(scan);
        // Failed geometry already carries the readiness verdict from that exact check.
        boolean pending = validGeometry ? scan && nativePending : nativePending;
        boolean preserve = recoveringNow && !damaged;
        assertEquals(loaded && !validGeometry && !nativePending, loaded && !validGeometry && !pending);
        assertEquals(
            preserve && (!loaded || nativePending || otherwisePending),
            preserve && (!loaded || pending || otherwisePending));
    }

    @Property(tries = 200)
    void nativeOffsetsMatchStructureLib(@ForAll int x, @ForAll int z, @ForAll @IntRange(min = 0, max = 255) int y,
        @ForAll @IntRange(min = 0, max = 111) int vx, @ForAll @IntRange(min = 0, max = 179) int vy,
        @ForAll @IntRange(min = 0, max = 111) int vz, @ForAll @IntRange(min = 24, max = 43) int revision) {
        for (boolean selector : new boolean[] { true, false }) {
            for (ForgeDirection frame : FRAMES) {
                CriticalLayoutDefinition layout = CriticalLayoutDefinition
                    .select(2, revision, revision < 25, CriticalTier.T3, CriticalMachineKind.SOLAR);
                WorldScan scan = new WorldScan(layout, selector, frame, x, y, z);
                int[] abc = {
                    CriticalStructureAlignment.shapeA(vx, selector) - CriticalStructureAlignment.controllerA(selector),
                    CriticalLayoutDefinition.V2_CONTROLLER_Y - vy, CriticalStructureAlignment.shapeC(vz, selector)
                        - CriticalStructureAlignment.controllerC(selector) };
                int[] xyz = new int[3];
                CriticalStructureAlignment.facing(frame, selector)
                    .getWorldOffset(abc, xyz);
                assertFalse(scan.pending(vx, vy, vz));
                scan.assertRead(x + xyz[0], y + xyz[1], z + xyz[2]);
            }
        }
    }

    @Property(tries = 200)
    void v1NativeOffsetsMatchAllHorizontalRotations(@ForAll int x, @ForAll int z,
        @ForAll @IntRange(min = 0, max = 255) int y, @ForAll @IntRange(min = 0, max = 79) int vx,
        @ForAll @IntRange(min = 0, max = 161) int vy, @ForAll @IntRange(min = 0, max = 79) int vz,
        @ForAll boolean selector) {
        CriticalLayoutDefinition layout = CriticalLayoutDefinition
            .select(1, 0, false, CriticalTier.T1, CriticalMachineKind.SUN);
        for (ForgeDirection frame : HORIZONTAL) {
            WorldScan scan = new WorldScan(layout, selector, frame, x, y, z);
            int expectedX = x + CriticalStructureAlignment.rotateX(
                vx - CriticalLayoutDefinition.V1_CONTROLLER_X,
                vz - CriticalLayoutDefinition.V1_CONTROLLER_Z,
                frame);
            int expectedY = y + vy - CriticalLayoutDefinition.V1_CONTROLLER_Y;
            int expectedZ = z + CriticalStructureAlignment.rotateZ(
                vx - CriticalLayoutDefinition.V1_CONTROLLER_X,
                vz - CriticalLayoutDefinition.V1_CONTROLLER_Z,
                frame);
            assertFalse(scan.pending(vx, vy, vz));
            scan.assertRead(expectedX, expectedY, expectedZ);
        }
    }

    @Property(tries = 200)
    void unloadingOrChangingWorldCannotReuseReadiness(@ForAll int x, @ForAll int z,
        @ForAll @IntRange(min = 0, max = 79) int vx, @ForAll @IntRange(min = 0, max = 79) int vz,
        @ForAll boolean selector) {
        CriticalLayoutDefinition layout = CriticalLayoutDefinition
            .select(1, 0, false, CriticalTier.T1, CriticalMachineKind.SUN);
        WorldScan first = new WorldScan(layout, selector, ForgeDirection.NORTH, x, 64, z);
        WorldScan second = new WorldScan(layout, selector, ForgeDirection.NORTH, x, 64, z);
        assertFalse(first.pending(vx, 3, vz));
        first.assertRead(x + vx - 40, 67, z + vz - 33);
        second.loaded = false;
        assertTrue(second.pending(vx, 3, vz));
        assertEquals(0, second.reads);
        second.loaded = true;
        second.missing = true;
        assertTrue(second.pending(vx, 3, vz));
        second.assertRead(x + vx - 40, 67, z + vz - 33);
        second.missing = false;
        assertFalse(second.pending(vx, 3, vz));
        second.loaded = false;
        assertTrue(second.pending(vx, 3, vz));
        assertEquals(4, second.checks);
        assertEquals(2, second.reads);
        assertEquals(1, first.checks);
    }

    private static final class WorldScan extends CriticalMachineState.NativeTileScan {

        boolean loaded = true, missing;
        int checks, reads, chunkX, chunkZ, x, y, z;

        WorldScan(CriticalLayoutDefinition layout, boolean selector, ForgeDirection frame, int x, int y, int z) {
            super(layout, selector, frame, x, y, z);
        }

        @Override
        boolean chunkExists(int cx, int cz) {
            checks++;
            chunkX = cx;
            chunkZ = cz;
            return loaded;
        }

        @Override
        boolean pendingLoaded(int wx, int wy, int wz) {
            assertTrue(loaded);
            reads++;
            x = wx;
            y = wy;
            z = wz;
            return missing;
        }

        void assertRead(int wx, int wy, int wz) {
            assertEquals(1, reads);
            assertEquals(Math.floorDiv(wx, 16), chunkX);
            assertEquals(Math.floorDiv(wz, 16), chunkZ);
            assertEquals(wx, x);
            assertEquals(wy, y);
            assertEquals(wz, z);
        }
    }
}
