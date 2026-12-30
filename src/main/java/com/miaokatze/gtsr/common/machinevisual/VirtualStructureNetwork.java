// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.common.machinevisual;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.ChunkWatchEvent;
import net.minecraftforge.event.world.WorldEvent;

import com.gtnewhorizon.gtnhlib.util.CoordinatePacker;
import com.gtnewhorizon.structurelib.alignment.IAlignment;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;
import com.miaokatze.gtsr.common.network.ServerPacketAuthority;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

/** Chunk-observation index for loaded owners. No fake world block, client request or owner chunk loading. */
public final class VirtualStructureNetwork {

    private static final Map<World, Index> WORLDS = new IdentityHashMap<>();
    private static final AtomicLong GENERATIONS = new AtomicLong();
    private static final int MAX_CHUNKS = 1024;

    private VirtualStructureNetwork() {}

    public static void register() {
        VirtualStructureNetwork listener = new VirtualStructureNetwork();
        MinecraftForge.EVENT_BUS.register(listener);
        FMLCommonHandler.instance()
            .bus()
            .register(listener);
    }

    public static void observe(MTEMineralIntegrationCenter center) {
        IGregTechTileEntity gt = center.getBaseMetaTileEntity();
        if (!(gt instanceof TileEntity tile) || !(tile.getWorldObj() instanceof WorldServer world)) return;
        Index index = WORLDS.get(world);
        if (index == null) {
            index = new Index(world);
            WORLDS.put(world, index);
        }
        TrackedSource previous = index.sources.get(sourceKey(tile, false));
        VirtualSource source = previous instanceof VirtualSource virtual && virtual.owner == tile ? virtual : null;
        long revision = center.moduleVisualRevision();
        int facing = gt.getFrontFacing()
            .ordinal();
        if (source != null && source.revision == revision && source.facing == facing) return;
        NBTTagCompound visual = new NBTTagCompound();
        visual.setIntArray("types", center.installedModuleTypes());
        visual.setIntArray("grades", center.installedModuleGrades());
        visual.setInteger("facing", facing);
        visual.setLong("revision", revision);
        if (source == null) {
            Set<Long> footprint = new HashSet<>();
            int x0 = tile.xCoord - 176 >> 4, z0 = tile.zCoord - 176 >> 4;
            int x1 = tile.xCoord + 176 >> 4, z1 = tile.zCoord + 176 >> 4;
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) footprint.add(chunk(x, z));
            source = index.install(new VirtualSource(index, tile, footprint));
        }
        source.revision = revision;
        source.facing = facing;
        source.update(visual);
    }

    public static void publishFireboxes(IGregTechTileEntity owner, Map<Long, Integer> positions) {
        if (!(owner instanceof TileEntity tile) || !(tile.getWorldObj() instanceof WorldServer world)) return;
        if (positions.isEmpty()) {
            removeFireboxes(owner);
            return;
        }
        if (positions.size() > FireboxFrame.MAX_POSITIONS) throw new IllegalArgumentException("Too many fireboxes");
        Index index = WORLDS.computeIfAbsent(world, ignored -> new Index(world));
        FireboxSource previous = index.fireboxes(tile);
        if (previous != null && previous.facing == facing(owner) && previous.positions.equals(positions)) return;
        boolean working = previous != null && previous.working;
        index.install(new FireboxSource(index, tile, positions, working));
    }

    public static void setFireboxesWorking(IGregTechTileEntity owner, boolean working) {
        if (!(owner instanceof TileEntity tile)) return;
        Index index = WORLDS.get(tile.getWorldObj());
        FireboxSource source = index == null ? null : index.fireboxes(tile);
        if (source == null) return;
        if (source.facing != facing(owner)) index.remove(source);
        else source.setWorking(working);
    }

    private static int facing(IGregTechTileEntity tile) {
        if (tile.getMetaTileEntity() instanceof IAlignment alignment) {
            return alignment.getExtendedFacing()
                .getIndex();
        }
        return tile.getFrontFacing()
            .ordinal();
    }

    public static void removeFireboxes(IGregTechTileEntity owner) {
        if (owner instanceof TileEntity tile) remove(tile, true);
    }

    public static void remove(IGregTechTileEntity owner) {
        if (owner instanceof TileEntity tile) remove(tile, false);
    }

    public static void remove(TileEntity owner) {
        remove(owner, false);
    }

    private static void remove(TileEntity owner, boolean fireboxes) {
        if (owner == null || owner.getWorldObj() == null) return;
        Index index = WORLDS.get(owner.getWorldObj());
        if (index == null) return;
        TrackedSource source = index.sources.get(sourceKey(owner, fireboxes));
        if (source != null && source.owner == owner) index.remove(source);
    }

    static long position(int x, int y, int z) {
        return ((x & 0x3ffffffL) << 38) | ((z & 0x3ffffffL) << 12) | (y & 0xfffL);
    }

    static long chunk(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    @SubscribeEvent
    public void watch(ChunkWatchEvent.Watch event) {
        Index index = WORLDS.get(event.player.worldObj);
        if (index == null) return;
        long key = chunk(event.chunk.chunkXPos, event.chunk.chunkZPos);
        Set<TrackedSource> sources = index.chunks.get(key);
        if (sources != null) for (TrackedSource source : sources) source.watch(event.player, key);
    }

    @SubscribeEvent
    public void unwatch(ChunkWatchEvent.UnWatch event) {
        Index index = WORLDS.get(event.player.worldObj);
        if (index == null) return;
        long key = chunk(event.chunk.chunkXPos, event.chunk.chunkZPos);
        Set<TrackedSource> sources = index.chunks.get(key);
        if (sources != null) for (TrackedSource source : sources) source.unwatch(event.player, key);
    }

    @SubscribeEvent
    public void chunkUnloaded(ChunkEvent.Unload event) {
        if (event.world.isRemote) return;
        Index index = WORLDS.get(event.world);
        if (index == null) return;
        Set<TrackedSource> sources = index.chunks.get(chunk(event.getChunk().xPosition, event.getChunk().zPosition));
        if (sources != null) for (TrackedSource source : new ArrayList<>(sources)) {
            if (source.owner.xCoord >> 4 == event.getChunk().xPosition
                && source.owner.zCoord >> 4 == event.getChunk().zPosition) index.remove(source);
        }
    }

    @SubscribeEvent
    public void worldUnloaded(WorldEvent.Unload event) {
        Index index = WORLDS.remove(event.world);
        if (index != null) for (TrackedSource source : new ArrayList<>(index.sources.values())) index.remove(source);
    }

    @SubscribeEvent
    public void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.player instanceof EntityPlayerMP player)) return;
        // One logout, over registered visual sources only; no world/TE enumeration or tick polling.
        for (Index index : WORLDS.values())
            for (TrackedSource source : index.sources.values()) source.watchers.remove(player);
    }

    @SubscribeEvent
    public void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.player instanceof EntityPlayerMP player) for (Index index : WORLDS.values())
            for (TrackedSource source : index.sources.values()) source.watchers.remove(player);
    }

    private static long sourceKey(TileEntity tile, boolean fireboxes) {
        // World Y is 0..255. The upper bits of the position's twelve-bit Y field are available for source identity.
        return position(tile.xCoord, tile.yCoord, tile.zCoord) | (fireboxes ? 0x100L : 0L);
    }

    private static final class Index {

        final WorldServer world;
        final Long2ObjectOpenHashMap<TrackedSource> sources = new Long2ObjectOpenHashMap<>();
        final Long2ObjectOpenHashMap<Set<TrackedSource>> chunks = new Long2ObjectOpenHashMap<>();

        Index(WorldServer world) {
            this.world = world;
        }

        FireboxSource fireboxes(TileEntity owner) {
            TrackedSource found = sources.get(sourceKey(owner, true));
            return found instanceof FireboxSource fireboxes && fireboxes.owner == owner ? fireboxes : null;
        }

        <T extends TrackedSource> T install(T source) {
            if (source.footprint.size() > MAX_CHUNKS) throw new IllegalArgumentException("Visual footprint too large");
            TrackedSource previous = sources.get(source.key);
            if (previous != null) remove(previous);
            sources.put(source.key, source);
            for (long area : source.indexedChunks) {
                Set<TrackedSource> bucket = chunks.get(area);
                if (bucket == null) {
                    bucket = new HashSet<>();
                    chunks.put(area, bucket);
                }
                bucket.add(source);
            }
            // Seed existing observers once. Later changes reuse the native chunk-watch events.
            for (Object object : world.playerEntities) if (object instanceof EntityPlayerMP player) {
                for (long area : source.footprint) if (world.getPlayerManager()
                    .isPlayerWatchingChunk(player, (int) (area >> 32), (int) area)) source.watch(player, area);
            }
            return source;
        }

        void remove(TrackedSource source) {
            if (sources.get(source.key) == source) sources.remove(source.key);
            for (long area : source.indexedChunks) {
                Set<TrackedSource> bucket = chunks.get(area);
                if (bucket == null) continue;
                bucket.remove(source);
                if (bucket.isEmpty()) chunks.remove(area);
            }
            source.watchers.forEach(source::removed);
            source.watchers.clear();
        }
    }

    private abstract static class TrackedSource {

        final Index index;
        final TileEntity owner;
        final long key;
        final Set<Long> footprint, indexedChunks;
        final long generation = GENERATIONS.incrementAndGet();
        final Map<EntityPlayerMP, Set<Long>> watchers = new IdentityHashMap<>();
        long sequence;

        TrackedSource(Index index, TileEntity owner, boolean fireboxes, Set<Long> footprint) {
            this.index = index;
            this.owner = owner;
            this.key = sourceKey(owner, fireboxes);
            this.footprint = Collections.unmodifiableSet(new HashSet<>(footprint));
            this.indexedChunks = new HashSet<>(footprint);
            indexedChunks.add(chunk(owner.xCoord >> 4, owner.zCoord >> 4));
        }

        final boolean canSend(EntityPlayerMP player) {
            return ServerPacketAuthority.isCurrentPlayer(player) && player.worldObj == index.world;
        }

        final void watch(EntityPlayerMP player, long area) {
            if (!canSend(player) || !footprint.contains(area)) return;
            Set<Long> watched = watchers.computeIfAbsent(player, ignored -> new HashSet<>());
            boolean first = watched.isEmpty();
            if (watched.add(area)) entered(player, area, first);
        }

        final void unwatch(EntityPlayerMP player, long area) {
            Set<Long> watched = watchers.get(player);
            if (watched == null || !watched.remove(area)) return;
            boolean last = watched.isEmpty();
            if (last) watchers.remove(player);
            left(player, area, last);
        }

        abstract void entered(EntityPlayerMP player, long area, boolean first);

        abstract void left(EntityPlayerMP player, long area, boolean last);

        abstract void removed(EntityPlayerMP player, Set<Long> watched);
    }

    private static final class VirtualSource extends TrackedSource {

        long revision = Long.MIN_VALUE;
        int facing = -1;
        NBTTagCompound visual;

        VirtualSource(Index index, TileEntity owner, Set<Long> footprint) {
            super(index, owner, false, footprint);
        }

        void update(NBTTagCompound next) {
            if (next.equals(visual)) return;
            visual = (NBTTagCompound) next.copy();
            VirtualStructureFrame frame = frame(VirtualStructureFrame.CENTER, visual);
            watchers.keySet()
                .removeIf(player -> !canSend(player));
            for (EntityPlayerMP player : watchers.keySet()) MachineVisualNetwork.sendVirtual(player, frame);
        }

        @Override
        void entered(EntityPlayerMP player, long area, boolean first) {
            if (first && visual != null)
                MachineVisualNetwork.sendVirtual(player, frame(VirtualStructureFrame.CENTER, visual));
        }

        @Override
        void left(EntityPlayerMP player, long area, boolean last) {
            if (last && canSend(player)) {
                MachineVisualNetwork.sendVirtual(player, frame(VirtualStructureFrame.REMOVED, new NBTTagCompound()));
            }
        }

        @Override
        void removed(EntityPlayerMP player, Set<Long> watched) {
            left(player, 0, true);
        }

        VirtualStructureFrame frame(int type, NBTTagCompound data) {
            return new VirtualStructureFrame(
                index.world.provider.dimensionId,
                owner.xCoord,
                owner.yCoord,
                owner.zCoord,
                type,
                generation,
                ++sequence,
                data);
        }
    }

    private static final class FireboxSource extends TrackedSource {

        private static final int[] NO_CELLS = new int[0];
        final Map<Long, Integer> positions;
        final Map<Long, IntArrayList> byChunk;
        final int facing;
        boolean working;

        FireboxSource(Index index, TileEntity owner, Map<Long, Integer> positions, boolean working) {
            this(index, owner, positions, group(positions), working);
        }

        private FireboxSource(Index index, TileEntity owner, Map<Long, Integer> positions,
            Map<Long, IntArrayList> byChunk, boolean working) {
            super(index, owner, true, byChunk.keySet());
            this.positions = Collections.unmodifiableMap(new HashMap<>(positions));
            this.byChunk = byChunk;
            this.facing = facing((IGregTechTileEntity) owner);
            this.working = working;
        }

        private static Map<Long, IntArrayList> group(Map<Long, Integer> positions) {
            Map<Long, IntArrayList> grouped = new HashMap<>();
            positions.forEach((packed, material) -> {
                int x = CoordinatePacker.unpackX(packed), y = CoordinatePacker.unpackY(packed);
                int z = CoordinatePacker.unpackZ(packed);
                grouped.computeIfAbsent(chunk(x >> 4, z >> 4), ignored -> new IntArrayList())
                    .add(FireboxFrame.cell(x, y, z, material));
            });
            return grouped;
        }

        void setWorking(boolean next) {
            if (working == next) return;
            working = next;
            int operation = working ? FireboxFrame.WORKING : FireboxFrame.IDLE;
            watchers.keySet()
                .removeIf(player -> !canSend(player));
            watchers
                .forEach((player, watched) -> { for (long area : watched) send(player, area, operation, NO_CELLS); });
        }

        @Override
        void entered(EntityPlayerMP player, long area, boolean first) {
            send(
                player,
                area,
                FireboxFrame.INSTALL,
                byChunk.get(area)
                    .toIntArray());
        }

        @Override
        void left(EntityPlayerMP player, long area, boolean last) {
            if (canSend(player)) send(player, area, FireboxFrame.REMOVE, NO_CELLS);
        }

        @Override
        void removed(EntityPlayerMP player, Set<Long> watched) {
            if (canSend(player)) for (long area : watched) send(player, area, FireboxFrame.REMOVE, NO_CELLS);
        }

        private void send(EntityPlayerMP player, long area, int operation, int[] cells) {
            MachineVisualNetwork.sendFireboxes(
                player,
                new FireboxFrame(
                    index.world.provider.dimensionId,
                    owner.xCoord,
                    owner.yCoord,
                    owner.zCoord,
                    area,
                    generation,
                    ++sequence,
                    operation,
                    working,
                    cells));
        }
    }

    public static final class FireboxHandler implements IMessageHandler<FireboxFrame, IMessage> {

        @Override
        public IMessage onMessage(FireboxFrame message, MessageContext context) {
            GTSteamReborn.proxy.receiveFireboxes(message, context.getClientHandler());
            return null;
        }
    }

    public static final class Handler implements IMessageHandler<VirtualStructureFrame, IMessage> {

        @Override
        public IMessage onMessage(VirtualStructureFrame message, MessageContext context) {
            GTSteamReborn.proxy.receiveVirtualStructure(message, context.getClientHandler());
            return null;
        }
    }
}
