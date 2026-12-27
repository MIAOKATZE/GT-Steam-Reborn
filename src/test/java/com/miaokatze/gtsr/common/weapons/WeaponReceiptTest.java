// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.weapons;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class WeaponReceiptTest {

    @Test
    void onlyActiveHudFlagsExtendTheReceiptWithoutAffectingHeat() {
        int base = 0;
        for (int flags = 0; flags < 16; flags++) {
            WeaponNetwork.StatePacket packet = new WeaponNetwork.StatePacket();
            Snapshot state = packet.s = new Snapshot();
            state.hit = (flags & 1) != 0;
            state.inFlight = (flags & 2) != 0;
            state.overheated = (flags & 4) != 0;
            state.alternateAmmo = (flags & 8) != 0;
            ByteBuf wire = Unpooled.buffer();
            try {
                packet.toBytes(wire);
                if (flags == 0) base = wire.readableBytes();
                assertEquals(base + (state.hit || state.inFlight || state.alternateAmmo ? 1 : 0), wire.readableBytes());
                packet.fromBytes(wire);
                assertEquals(0, wire.readableBytes());
                assertEquals(state.hit, packet.s.hit);
                assertEquals(state.inFlight, packet.s.inFlight);
                assertEquals(state.alternateAmmo, packet.s.alternateAmmo);
                assertEquals(state.overheated, packet.s.overheated);
            } finally {
                wire.release();
            }
        }
    }
}
