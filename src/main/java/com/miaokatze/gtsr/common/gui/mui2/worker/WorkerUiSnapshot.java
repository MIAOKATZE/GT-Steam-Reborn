// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui.mui2.worker;

import java.util.OptionalLong;

import net.minecraft.network.PacketBuffer;

import cpw.mods.fml.common.network.ByteBufUtils;

/** Display data only; it never owns inventory, output buffers, upgrade costs or persisted node state. */
public final class WorkerUiSnapshot {

    public final boolean miner, flag, crushed;
    public final String statusKey, fluidName, title;
    public final int depth, tier, extracted, displayRate;
    public final OptionalLong minedBlocks;

    public WorkerUiSnapshot(boolean miner, String statusKey, int depth, boolean flag, int tier, boolean crushed,
        int extracted, int displayRate, String fluidName, String title) {
        this(
            miner,
            statusKey,
            depth,
            flag,
            tier,
            crushed,
            extracted,
            displayRate,
            fluidName,
            title,
            OptionalLong.empty());
    }

    public WorkerUiSnapshot(boolean miner, String statusKey, int depth, boolean flag, int tier, boolean crushed,
        int extracted, int displayRate, String fluidName, String title, OptionalLong minedBlocks) {
        this.miner = miner;
        this.statusKey = statusKey;
        this.depth = depth;
        this.flag = flag;
        this.tier = tier;
        this.crushed = crushed;
        this.extracted = extracted;
        this.displayRate = displayRate;
        this.fluidName = fluidName;
        this.title = title;
        this.minedBlocks = minedBlocks;
    }

    public void write(PacketBuffer out) {
        write(out, false);
    }

    void write(PacketBuffer out, boolean includeMinedBlocks) {
        out.writeBoolean(miner);
        ByteBufUtils.writeUTF8String(out, statusKey);
        out.writeInt(depth);
        out.writeBoolean(flag);
        out.writeInt(tier);
        out.writeBoolean(crushed);
        out.writeInt(extracted);
        out.writeInt(displayRate);
        ByteBufUtils.writeUTF8String(out, fluidName);
        ByteBufUtils.writeUTF8String(out, title);
        if (includeMinedBlocks) out.writeLong(minedBlocks.orElse(-1L));
    }

    public static WorkerUiSnapshot read(PacketBuffer in) {
        return read(in, false);
    }

    static WorkerUiSnapshot read(PacketBuffer in, boolean includeMinedBlocks) {
        return new WorkerUiSnapshot(
            in.readBoolean(),
            ByteBufUtils.readUTF8String(in),
            in.readInt(),
            in.readBoolean(),
            in.readInt(),
            in.readBoolean(),
            in.readInt(),
            in.readInt(),
            ByteBufUtils.readUTF8String(in),
            ByteBufUtils.readUTF8String(in),
            includeMinedBlocks ? readMinedBlocks(in) : OptionalLong.empty());
    }

    private static OptionalLong readMinedBlocks(PacketBuffer in) {
        long count = in.readLong();
        if (count < -1L) throw new IllegalArgumentException("Invalid mined block count");
        return count == -1L ? OptionalLong.empty() : OptionalLong.of(count);
    }
}
