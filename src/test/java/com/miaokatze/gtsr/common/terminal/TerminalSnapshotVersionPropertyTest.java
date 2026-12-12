// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.terminal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

import com.miaokatze.gtsr.client.terminal.ClusterTerminalClientCache;
import com.miaokatze.gtsr.common.gui.mui2.cluster.ClusterSnapshot;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class TerminalSnapshotVersionPropertyTest {

    // valid, bit 0, key 0, enabled
    private static final byte[] ON = { 1, 1, 0, 1 };
    private static final byte[] OFF = { 1, 1, 0, 0 };

    private static PacketTerminalData packet(int version, byte[] payload) {
        return new PacketTerminalData(TerminalUiType.CLUSTER_TERMINAL, 0, 3, 64, 5, true, version, payload);
    }

    @Example
    void reconnectClearsTheOldAnchorAndItsVersion() {
        ClusterTerminalClientCache.clear();
        try {
            PacketTerminalData reset = packet(1, OFF);
            ClusterTerminalClientCache.accept(packet(99, ON));
            ClusterTerminalClientCache.accept(reset);
            assertTrue(ClusterTerminalClientCache.getBool(ClusterTerminalData.KEY_ENABLED, false));
            ClusterTerminalClientCache.clear();
            ClusterTerminalClientCache.accept(reset);
            assertFalse(ClusterTerminalClientCache.getBool(ClusterTerminalData.KEY_ENABLED, true));
        } finally {
            ClusterTerminalClientCache.clear();
        }
    }

    @Property(tries = 200)
    void snapshotVersionRemainsASignedWireInt(@ForAll int version) {
        ByteBuf wire = Unpooled.buffer();
        try {
            packet(version, ON).toBytes(wire);
            assertEquals(3, wire.getUnsignedByte(0));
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
    void signedWrapKeepsTheNewestDelta() {
        ClusterSnapshot old = ClusterSnapshot.merge(null, Integer.MAX_VALUE, OFF);
        assertNotNull(old);
        ClusterSnapshot current = ClusterSnapshot.merge(old, Integer.MIN_VALUE, ON);
        assertTrue(current.getBool(ClusterTerminalData.KEY_ENABLED, false));
        assertSame(current, ClusterSnapshot.merge(current, Integer.MAX_VALUE, OFF));
        assertSame(current, ClusterSnapshot.merge(current, Integer.MIN_VALUE + 1, new byte[] { 1, 1 }));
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

    @Property(tries = 200)
    void emptySessionAcceptsAnyFirstVersionAndEqualVersionsStillMerge(@ForAll int version) {
        ClusterSnapshot first = ClusterSnapshot.merge(null, version, ON);
        assertNotNull(first);
        assertEquals(version, first.version);
        ClusterSnapshot same = ClusterSnapshot.merge(first, version, OFF);
        assertFalse(same.getBool(ClusterTerminalData.KEY_ENABLED, true));
        assertTrue(first.getBool(ClusterTerminalData.KEY_ENABLED, false));
    }
}
