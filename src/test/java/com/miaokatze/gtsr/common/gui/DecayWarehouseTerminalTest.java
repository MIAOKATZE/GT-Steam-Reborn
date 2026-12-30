// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;

import net.minecraft.network.PacketBuffer;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.gui.DecayWarehouseTerminal.Material;
import com.miaokatze.gtsr.common.gui.DecayWarehouseTerminal.Snapshot;
import com.miaokatze.gtsr.common.gui.DecayWarehouseTerminal.Stock;

import io.netty.buffer.Unpooled;

class DecayWarehouseTerminalTest {

    private static final Material GAS = new Material(true, 631, 0);
    private static final Material DUST = new Material(false, 30721, 28635);
    private static final Stock FULL = new Stock(DUST, DUST, Long.MAX_VALUE, Long.MAX_VALUE, 0.125, 1056, 99, true);

    @Test
    void speedUnitsRoundUpButOnlyFullBucketsCanDecay() {
        for (long amount : new long[] { 0, 1, 999, 1000, 1001, 2501, Long.MAX_VALUE }) {
            Stock gas = new Stock(GAS, DUST, amount, 0, 90, 0, 0, false);
            assertEquals(amount / 1000, gas.ready());
            assertEquals(amount == 0 ? 0 : 1 + (amount - 1) / 1000, gas.units());
        }
        assertEquals(Long.MAX_VALUE, FULL.ready());
        assertEquals(Long.MAX_VALUE, FULL.units());
    }

    @Test
    void onePacketPreservesAllStockAndBufferCountsAndThePaidPeriod() throws IOException {
        PacketBuffer wire = new PacketBuffer(Unpooled.buffer());
        try {
            for (Snapshot state : Arrays.asList(
                Snapshot.EMPTY,
                new Snapshot(
                    "running",
                    Long.MAX_VALUE,
                    7,
                    true,
                    740,
                    Arrays.asList(
                        new Stock(GAS, DUST, 2501, 0, 90, 80, 57, false),
                        new Stock(DUST, GAS, 0, 1000, 600, 0, 0, false),
                        FULL)),
                new Snapshot("blocked", 0, 0, false, 20, Collections.nCopies(Snapshot.MAX_ROWS, FULL)))) {
                state.write(wire);
                assertTrue(wire.readableBytes() < 32000);
                assertEquals(state, Snapshot.read(wire));
                assertEquals(0, wire.readableBytes());
            }
        } finally {
            wire.release();
        }
    }

    @Test
    void rejectOutOfBoundsRowCountBeforeAllocation() throws IOException {
        PacketBuffer wire = new PacketBuffer(Unpooled.buffer());
        try {
            Snapshot.EMPTY.write(wire);
            wire.writerIndex(wire.writerIndex() - 1);
            wire.writeVarIntToBuffer(Snapshot.MAX_ROWS + 1);
            assertThrows(IOException.class, () -> Snapshot.read(wire));
        } finally {
            wire.release();
        }
    }
}
