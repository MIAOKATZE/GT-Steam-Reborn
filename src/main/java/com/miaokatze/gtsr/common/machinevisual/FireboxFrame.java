// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machinevisual;

import com.miaokatze.gtsr.common.workeffects.FireboxEffects;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import io.netty.buffer.ByteBuf;

/** Game-rendering state for one observed chunk of one machine, with no serverbound action. */
public final class FireboxFrame implements IMessage {

    public static final int INSTALL = 0, WORKING = 1, IDLE = 2, REMOVE = 3;
    static final int MAX_POSITIONS = 4096;
    private static final int HEADER_BYTES = 49;
    private static final int MAX_CHUNK = 1_875_000;
    public int dimension, x, y, z, chunkX, chunkZ, operation;
    public long session, generation, sequence;
    public boolean working;
    public int[] cells = new int[0];

    public FireboxFrame() {}

    FireboxFrame(int dimension, int x, int y, int z, long chunk, long generation, long sequence, int operation,
        boolean working, int[] cells) {
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.chunkX = (int) (chunk >> 32);
        this.chunkZ = (int) chunk;
        this.operation = operation;
        this.working = working;
        this.cells = cells;
        this.session = MachineVisualNetwork.session();
        this.generation = generation;
        this.sequence = sequence;
    }

    static int cell(int x, int y, int z, int material) {
        return material << 16 | y << 8 | (z & 15) << 4 | x & 15;
    }

    private void validate(int count) {
        if (operation < INSTALL || operation > REMOVE
            || count < 0
            || count > MAX_POSITIONS
            || (operation == INSTALL) != (count != 0)
            || y < 0
            || y > 255
            || Math.abs((long) x) > 30_000_000L
            || Math.abs((long) z) > 30_000_000L
            || Math.abs((long) chunkX) > MAX_CHUNK
            || Math.abs((long) chunkZ) > MAX_CHUNK
            || generation <= 0
            || sequence <= 0) {
            throw new IllegalArgumentException("Invalid firebox frame");
        }
    }

    @Override
    public void fromBytes(ByteBuf buffer) {
        if (buffer.readableBytes() < HEADER_BYTES) throw new IllegalArgumentException("Truncated firebox frame");
        dimension = buffer.readInt();
        x = buffer.readInt();
        y = buffer.readUnsignedByte();
        z = buffer.readInt();
        chunkX = buffer.readInt();
        chunkZ = buffer.readInt();
        session = buffer.readLong();
        generation = buffer.readLong();
        sequence = buffer.readLong();
        operation = buffer.readUnsignedByte();
        working = buffer.readBoolean();
        int count = buffer.readUnsignedShort();
        validate(count);
        if (buffer.readableBytes() != count * Integer.BYTES) throw new IllegalArgumentException("Firebox cell length");
        cells = new int[count];
        for (int i = 0; i < count; i++) {
            int cell = buffer.readInt();
            if (cell < 0 || cell >>> 16 >= FireboxEffects.MATERIAL_COUNT) {
                throw new IllegalArgumentException("Invalid firebox cell");
            }
            cells[i] = cell;
        }
    }

    @Override
    public void toBytes(ByteBuf buffer) {
        validate(cells.length);
        buffer.writeInt(dimension)
            .writeInt(x)
            .writeByte(y)
            .writeInt(z)
            .writeInt(chunkX)
            .writeInt(chunkZ)
            .writeLong(session)
            .writeLong(generation)
            .writeLong(sequence)
            .writeByte(operation)
            .writeBoolean(working)
            .writeShort(cells.length);
        for (int cell : cells) buffer.writeInt(cell);
    }
}
