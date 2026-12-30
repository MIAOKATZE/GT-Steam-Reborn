// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.terminal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class TerminalSnapshotVersionPropertyTest {

    private static final byte[] ON = { 1, 1, 0, 1 };

    private static PacketTerminalData packet(int version, byte[] payload) {
        return new PacketTerminalData(TerminalUiType.STEAM_HUB, 0, 3, 64, 5, true, version, payload);
    }

    @Property(tries = 200)
    void snapshotVersionRemainsASignedWireInt(@ForAll int version) {
        ByteBuf wire = Unpooled.buffer();
        try {
            packet(version, ON).toBytes(wire);
            assertEquals(TerminalUiType.STEAM_HUB.ordinal(), wire.getUnsignedByte(0));
            assertEquals(version, wire.getInt(1 + 4 * Integer.BYTES + 1));
            PacketTerminalData read = new PacketTerminalData();
            read.fromBytes(wire);
            assertFalse(read.isCorrupt());
            assertEquals(version, read.getSnapshotVersion());
        } finally {
            wire.release();
        }
    }

    @Example
    void noDeltaReceiptNeverStallsOnNegativeVersions() {
        assertEquals(-1, SnapshotVersion.NO_DELTA);
        assertEquals(0, SnapshotVersion.next(-2));
        assertEquals(Integer.MIN_VALUE, SnapshotVersion.next(Integer.MAX_VALUE));
        assertTrue(SnapshotVersion.coversReceipt(Integer.MIN_VALUE, SnapshotVersion.NO_DELTA));
        assertFalse(SnapshotVersion.coversReceipt(Integer.MAX_VALUE, Integer.MIN_VALUE));
        assertTrue(SnapshotVersion.coversReceipt(Integer.MIN_VALUE, Integer.MAX_VALUE));
        assertTrue(SnapshotVersion.coversReceipt(Integer.MIN_VALUE, Integer.MIN_VALUE));
    }

    @Property(tries = 200)
    void orderedWindowRejectsLatePackets(@ForAll int before, @ForAll @IntRange(min = 1) int distance) {
        int after = (int) ((long) before + distance);
        assertTrue(SnapshotVersion.newer(after, before));
        assertFalse(SnapshotVersion.atLeast(before, after));
        assertTrue(SnapshotVersion.atLeast(before, before));
        assertFalse(SnapshotVersion.newer(before, before));
        assertFalse(SnapshotVersion.atLeast(before ^ Integer.MIN_VALUE, before));
        int next = SnapshotVersion.next(before);
        assertNotEquals(SnapshotVersion.NO_DELTA, next);
        assertTrue(SnapshotVersion.newer(next, before));
    }
}
