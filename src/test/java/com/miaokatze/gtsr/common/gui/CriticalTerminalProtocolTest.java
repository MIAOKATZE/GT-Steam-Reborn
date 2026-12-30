// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;

import net.minecraft.network.PacketBuffer;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.Recipe;

import io.netty.buffer.Unpooled;

/** The terminal sends choices and integer amounts, never client-supplied energy or efficiency. */
class CriticalTerminalProtocolTest {

    @Test
    void presetsAndMaximumSizeAreSelfDelimiting() throws IOException {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            for (int i = 0; i < CriticalChemicalBlends.SLOTS; i++)
                roundTrip(packet, CriticalChemicalBlends.defaults(i));
            String[] names = new String[7];
            for (int i = 0; i < 7; i++) names[i] = new String(new char[255]).replace('\0', 'a') + i;
            roundTrip(packet, new Recipe(names, new int[] { 1, 99, 2, 3, 4, 5, 6 }, "oxygen", 1, 99, "cryotheum", 5));
        } finally {
            packet.release();
        }
    }

    private static void roundTrip(PacketBuffer packet, Recipe original) throws IOException {
        MTECriticalMachineTerminalGui.writeRecipe(packet, original);
        assertTrue(packet.readableBytes() + 9 <= 10000);
        packet.writeInt(123456789);
        Recipe received = MTECriticalMachineTerminalGui.readRecipe(packet);
        assertEquals(123456789, packet.readInt());
        assertFalse(packet.isReadable());
        assertArrayEquals(original.fuels, received.fuels);
        assertArrayEquals(original.parts, received.parts);
        assertEquals(original.oxidizer, received.oxidizer);
        assertEquals(original.special, received.special);
        assertEquals(original.oxy, received.oxy);
        assertEquals(original.pro, received.pro);
        assertEquals(original.dose, received.dose);
    }

    @Test
    void malformedChoicesAreRejectedBeforeAccessingRegistryOrWorld() throws IOException {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            for (int count : new int[] { 0, 1, 8, 255 }) {
                packet.writeByte(count);
                assertThrows(IOException.class, () -> MTECriticalMachineTerminalGui.readRecipe(packet));
            }
            Recipe r = CriticalChemicalBlends.defaults(0);
            r.fuels[1] = r.fuels[0];
            reject(packet, r);
            r = CriticalChemicalBlends.defaults(1);
            r.fuels[0] = CriticalChemicalBlends.PROMOTER;
            reject(packet, r);
            for (int n : new int[] { 0, 100, 255 }) {
                r = CriticalChemicalBlends.defaults(2);
                r.parts[0] = n;
                reject(packet, r);
                reject(packet, new Recipe(r.fuels, new int[] { 1, 1, 1, 1, 1, 1 }, "oxygen", n, 2, "", 0));
            }
            r = CriticalChemicalBlends.defaults(0);
            reject(packet, new Recipe(r.fuels, r.parts, "oxygen", 1, 1, "", 1));
            reject(packet, new Recipe(r.fuels, r.parts, "oxygen", 1, 1, "cryotheum", 6));
            reject(packet, new Recipe(r.fuels, r.parts, "unknown", 1, 1, "", 0));
        } finally {
            packet.release();
        }
    }

    private static void reject(PacketBuffer packet, Recipe recipe) throws IOException {
        packet.clear();
        MTECriticalMachineTerminalGui.writeRecipe(packet, recipe);
        assertThrows(IOException.class, () -> MTECriticalMachineTerminalGui.readRecipe(packet));
    }
}
