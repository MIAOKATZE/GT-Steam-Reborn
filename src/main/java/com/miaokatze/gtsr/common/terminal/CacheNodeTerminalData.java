// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.terminal;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.PacketBuffer;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.machine.MTESteamHubArray;
import com.miaokatze.gtsr.common.machine.MTEWaterHubArray;
import com.miaokatze.gtsr.common.machine.base.IHubCacheNode;
import com.miaokatze.gtsr.common.machine.base.MTERemoteWorkerNode;
import com.miaokatze.gtsr.common.machine.base.MTESteamCacheNode;

import cpw.mods.fml.common.network.ByteBufUtils;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Nearby handheld editor: its anchor is the node itself, never a client supplied remote target. */
public final class CacheNodeTerminalData {

    private CacheNodeTerminalData() {}

    public static boolean canUse(EntityPlayer player, IGregTechTileEntity base) {
        if (MachineTerminalHistory.hasRemoteAccess(player, base))
            return base.getMetaTileEntity() instanceof IHubCacheNode node && node.isBoundToHub();
        return player instanceof net.minecraft.entity.player.EntityPlayerMP
            && !(player instanceof net.minecraftforge.common.util.FakePlayer)
            && base != null
            && base.getWorld() != null
            && player.dimension == base.getWorld().provider.dimensionId
            && base.canAccessData()
            && base.isUseableByPlayer(player)
            && base.getMetaTileEntity() instanceof IHubCacheNode node
            && node.isBoundToHub()
            && GTSRItemList.HubTerminal.isStackEqual(player.getHeldItem(), false, true)
            && player.getDistanceSq(base.getXCoord() + .5, base.getYCoord() + .5, base.getZCoord() + .5) <= 64;
    }

    public static byte[] assembleSnapshot(EntityPlayer player, IGregTechTileEntity base) {
        return assembleSnapshot(player, base, false);
    }

    public static byte[] assembleMui2Snapshot(EntityPlayer player, IGregTechTileEntity base) {
        return assembleSnapshot(player, base, true);
    }

    private static byte[] assembleSnapshot(EntityPlayer player, IGregTechTileEntity base, boolean identifyModel) {
        if (!canUse(player, base)) return null;
        IHubCacheNode node = (IHubCacheNode) base.getMetaTileEntity();
        String type = node.supportsCapacityTier() ? "node" : "node_out";
        if (identifyModel) {
            String model = MTESteamHubArray.steamNodeType(node);
            if (model.isEmpty()) model = MTEWaterHubArray.waterNodeType(node);
            if (!model.isEmpty()) type = model;
        }
        PacketBuffer pb = new PacketBuffer(Unpooled.buffer());
        pb.writeVarIntToBuffer(1);
        CacheHubTerminalData.write(
            pb,
            new CacheHubTerminalData.CacheNodeInfo(
                base.getXCoord(),
                base.getYCoord(),
                base.getZCoord(),
                base.getWorld().provider.dimensionId,
                type,
                node.getCustomName(),
                node.getStoredFluidName(),
                node.getStoredFluidAmount(),
                node.getFluidCapacityLong(),
                node.getTransferRatePercent(),
                node.getCapacityLimitPercent(),
                node.isOutputMode(),
                node.isAutoOutput(),
                node.isOutputModeLocked(),
                node.getEffectiveHubTransferRate(),
                node.getMaximumHubTransferRate(),
                node.getMaximumFluidCapacity()));
        byte[] result = new byte[pb.readableBytes()];
        pb.readBytes(result);
        return result;
    }

    public static void executeAction(EntityPlayer player, IGregTechTileEntity base, int action, byte[] payload) {
        tryExecuteAction(player, base, action, payload);
    }

    /** Returns whether the authorized target accepted this specific action. */
    public static boolean tryExecuteAction(EntityPlayer player, IGregTechTileEntity base, int action, byte[] payload) {
        if (!canUse(player, base) || payload == null || payload.length < 16) return false;
        IHubCacheNode node = (IHubCacheNode) base.getMetaTileEntity();
        ByteBuf buf = Unpooled.wrappedBuffer(payload);
        if (buf.readInt() != base.getXCoord() || buf.readInt() != base.getYCoord()
            || buf.readInt() != base.getZCoord()
            || buf.readInt() != base.getWorld().provider.dimensionId) return false;
        switch (action) {
            case CacheHubTerminalData.ACTION_SET_RATE:
                if (buf.readableBytes() != 8) return false;
                long rate = buf.readLong();
                if (rate < 0 || rate > node.getMaximumHubTransferRate()) return false;
                node.setHubTransferRate(rate);
                break;
            case CacheHubTerminalData.ACTION_SET_CAPACITY:
                if (!node.supportsCapacityTier() || buf.readableBytes() != 8) return false;
                long capacity = buf.readLong();
                if (capacity < 1 || capacity > node.getMaximumFluidCapacity()) return false;
                node.setFluidCapacityLimit(capacity);
                break;
            case CacheHubTerminalData.ACTION_RENAME:
                if (!buf.isReadable()) return false;
                String name = ByteBufUtils.readUTF8String(buf);
                if (buf.isReadable()) return false;
                String cleaned = MTERemoteWorkerNode.sanitizeCustomName(name);
                boolean markRenamedSteamDirty = node instanceof MTESteamCacheNode
                    && !cleaned.equals(node.getCustomName());
                node.setCustomName(cleaned);
                if (markRenamedSteamDirty) base.markDirty();
                break;
            default:
                return false;
        }
        base.issueTileUpdate();
        return true;
    }
}
