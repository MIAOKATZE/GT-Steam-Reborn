// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.block.Block;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraftforge.event.world.ExplosionEvent;

/** Coordinate ownership, never a property of a shared registered material or GT machine block. */
public final class CriticalBlockProtection {

    private static final Map<CriticalMachineState, ClientClaim> CLIENT = new WeakHashMap<>();
    private static final Map<World, CriticalWorldData> SERVER_DATA = new WeakHashMap<>();
    private static volatile boolean anyServerRegions;
    private static final ThreadLocal<ArrayDeque<OwnedWrite>> OWNED_WRITES = new ThreadLocal<>();

    private CriticalBlockProtection() {}

    static void registerWorldData(World world, CriticalWorldData data) {
        if (world == null || world.isRemote || data == null) return;
        synchronized (SERVER_DATA) {
            SERVER_DATA.put(world, data);
            if (data.hasRegions()) anyServerRegions = true;
        }
    }

    static void onRegionAcquired() {
        anyServerRegions = true;
    }

    static void onRegionReleased() {
        synchronized (SERVER_DATA) {
            boolean any = false;
            for (CriticalWorldData data : SERVER_DATA.values()) {
                if (data != null && data.hasRegions()) {
                    any = true;
                    break;
                }
            }
            anyServerRegions = any;
        }
    }

    public static void unloadServerWorld(World world) {
        if (world == null || world.isRemote) return;
        synchronized (SERVER_DATA) {
            SERVER_DATA.remove(world);
            boolean any = false;
            for (CriticalWorldData data : SERVER_DATA.values()) {
                if (data != null && data.hasRegions()) {
                    any = true;
                    break;
                }
            }
            anyServerRegions = any;
        }
    }

    public static boolean hasAnyRegions(World world) {
        if (world == null || world.isRemote || !anyServerRegions) return false;
        CriticalWorldData data;
        synchronized (SERVER_DATA) {
            data = SERVER_DATA.get(world);
        }
        if (data == null) {
            data = CriticalWorldData.get(world);
        }
        return data.hasRegions();
    }

    /** Notifications may change other coordinates; exempt only the actual owned write, including nested calls. */
    public static void beginOwnedWrite(World world, int x, int y, int z) {
        ArrayDeque<OwnedWrite> writes = OWNED_WRITES.get();
        if (writes == null) {
            writes = new ArrayDeque<>();
            OWNED_WRITES.set(writes);
        }
        writes.addLast(new OwnedWrite(world, x, y, z));
    }

    public static void endOwnedWrite(World world, int x, int y, int z) {
        ArrayDeque<OwnedWrite> writes = OWNED_WRITES.get();
        if (writes == null) return;
        if (!writes.isEmpty()) writes.removeLast();
        if (writes.isEmpty()) OWNED_WRITES.remove();
    }

    /** Chunk replacement has already changed the world when breakBlock runs, so use its old block/meta payload. */
    public static void recordRemoval(World world, int x, int y, int z, Block removed, int metadata) {
        if (world.isRemote || !(removed instanceof CriticalMaterials.MaterialBlock)
            && removed != gregtech.api.GregTechAPI.sBlockMachines) return;
        if (!isOwnedWrite(world, x, y, z)) CriticalWorldData.get(world)
            .recordRemovedPlacement(world, x, y, z, removed, metadata);
    }

    static boolean isOwnedWrite(World world, int x, int y, int z) {
        ArrayDeque<OwnedWrite> writes = OWNED_WRITES.get();
        if (writes != null) for (OwnedWrite write : writes)
            if (write.world == world && write.x == x && write.y == y && write.z == z) return true;
        return false;
    }

    private static final class OwnedWrite {

        final World world;
        final int x, y, z;

        OwnedWrite(World world, int x, int y, int z) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    public static boolean protects(World world, int x, int y, int z) {
        if (world == null) return false;
        if (com.miaokatze.gtsr.common.machine.orecenter.CenterClaims.protects(world, x, y, z)) return true;
        Block block = world.getBlock(x, y, z);
        if (!(block instanceof CriticalMaterials.MaterialBlock) && block != gregtech.api.GregTechAPI.sBlockMachines)
            return false;
        if (!world.isRemote) return CriticalWorldData.get(world)
            .protectsPlayerBreak(world, x, y, z);
        synchronized (CLIENT) {
            for (Map.Entry<CriticalMachineState, ClientClaim> entry : CLIENT.entrySet()) {
                CriticalMachineState source = entry.getKey(), claim = entry.getValue().state;
                if (source.worldObj != world || !contains(claim, x, y, z) || !isClientSourceLoaded(source)) continue;
                if (claim.protectsPlayerBreak(x, y, z)) return true;
            }
        }
        return false;
    }

    private static boolean contains(CriticalMachineState state, int x, int y, int z) {
        return x >= state.getOriginX() && x < state.getOriginX() + state.getRegionSize()
            && y >= state.getOriginY()
            && y < state.getOriginY() + state.getRegionHeight()
            && z >= state.getOriginZ()
            && z < state.getOriginZ() + state.getRegionSize();
    }

    /** A stale visual object must not protect a later manually rebuilt installation at the same coordinates. */
    private static boolean isClientSourceLoaded(CriticalMachineState source) {
        World world = source.worldObj;
        if (world.getChunkProvider()
            .chunkExists(source.xCoord >> 4, source.zCoord >> 4)
            && CriticalMachineState.resolve(world.getTileEntity(source.xCoord, source.yCoord, source.zCoord)) == source)
            return true;
        int x = CriticalRenderAnchors.getX(source), z = CriticalRenderAnchors.getZ(source);
        if (!world.getChunkProvider()
            .chunkExists(x >> 4, z >> 4)) return false;
        TileEntity tile = world.getTileEntity(x, CriticalRenderAnchors.getY(source), z);
        return tile instanceof TileEntityCriticalRenderAnchor anchor && !anchor.isInvalid()
            && anchor.getVisualState() == source;
    }

    /** Invoked after visual decoding; no WorldSavedData is ever created or consulted on the client. */
    public static void readClientSnapshot(CriticalMachineState source, NBTTagCompound visual) {
        if (source.worldObj == null || !source.worldObj.isRemote) return;
        synchronized (CLIENT) {
            if (!visual.hasKey("protection")) {
                CLIENT.remove(source);
                return;
            }
            NBTTagCompound snapshot = visual.getCompoundTag("protection");
            ClientClaim previous = CLIENT.get(source);
            if (previous != null && previous.state.worldObj == source.worldObj
                && previous.state.xCoord == source.xCoord
                && previous.state.yCoord == source.yCoord
                && previous.state.zCoord == source.zCoord
                && previous.snapshot.equals(snapshot)) return;
            CriticalMachineState claim = new CriticalMachineState();
            claim.worldObj = source.worldObj;
            claim.xCoord = source.xCoord;
            claim.yCoord = source.yCoord;
            claim.zCoord = source.zCoord;
            claim.readProtectionSnapshot(snapshot);
            CLIENT.put(source, new ClientClaim(claim, (NBTTagCompound) snapshot.copy()));
        }
    }

    private static final class ClientClaim {

        final CriticalMachineState state;
        final NBTTagCompound snapshot;

        ClientClaim(CriticalMachineState state, NBTTagCompound snapshot) {
            this.state = state;
            this.snapshot = snapshot;
        }
    }

    /** A cached claim holds its World; explicitly release it before the old client World is discarded. */
    public static void unloadClientWorld(World world) {
        synchronized (CLIENT) {
            CLIENT.entrySet()
                .removeIf(entry -> entry.getKey().worldObj == world || entry.getValue().state.worldObj == world);
        }
    }

    /** Forge fires this after ray collection and before the actual block destruction pass. */
    public static void filterExplosion(ExplosionEvent.Detonate event) {
        if (event.world.isRemote) return;
        Iterator<ChunkPosition> blocks = event.getAffectedBlocks()
            .iterator();
        while (blocks.hasNext()) {
            ChunkPosition position = blocks.next();
            if (protects(event.world, position.chunkPosX, position.chunkPosY, position.chunkPosZ)) blocks.remove();
        }
    }
}
