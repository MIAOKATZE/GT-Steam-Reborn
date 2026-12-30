// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import java.util.concurrent.ConcurrentLinkedQueue;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.WorldEvent;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

/** Dimension-local time: never writes DerivedWorldInfo or the primary world's shared clock. */
public final class CriticalNightClock {

    public static final long TIME_ABSENT = FastPath.TIME_ABSENT;
    private static final Object STATE_LOCK = new Object();
    private static volatile Int2ObjectOpenHashMap<State> serverStates = new Int2ObjectOpenHashMap<>();
    private static volatile Int2ObjectOpenHashMap<State> clientStates = new Int2ObjectOpenHashMap<>();
    private static volatile boolean anyActive;
    private static final ConcurrentLinkedQueue<TimeMessage> INCOMING = new ConcurrentLinkedQueue<>();
    private static final SimpleNetworkWrapper NETWORK = NetworkRegistry.INSTANCE.newSimpleChannel("gtsr_criticaltime");
    private static boolean registered;

    private CriticalNightClock() {}

    /** Pure-Java fast-path helpers testable without loading MC/Forge static initializers. */
    public static final class FastPath {

        public static final long TIME_ABSENT = Long.MIN_VALUE;
        public static final long VALIDATE_INTERVAL_TICKS = 20L;

        private FastPath() {}

        public static long resolveTimeOrAbsent(boolean anyActive, boolean stateActive, long stateTime,
            boolean remoteAdvancing, long totalWorldTime, long anchor) {
            if (!anyActive || !stateActive) return TIME_ABSENT;
            long elapsed = remoteAdvancing ? Math.max(0L, totalWorldTime - anchor) : 0L;
            return stateTime + elapsed;
        }

        public static boolean shouldValidateNightOwner(boolean hasOwner, boolean reconciled, boolean currentNight,
            long worldTick) {
            if (!hasOwner) return false;
            return !reconciled || !currentNight || (worldTick % VALIDATE_INTERVAL_TICKS) == 0L;
        }

        public static long computeNextLocalTime(long currentLocalTime, boolean night, boolean advancing) {
            if (night) return Math.floorDiv(currentLocalTime, 24000L) * 24000L + 18000L;
            if (advancing) return currentLocalTime + 1L;
            return currentLocalTime;
        }

        public static boolean shouldMarkLocalTimeDirty(long currentLocalTime, long nextLocalTime) {
            return currentLocalTime != nextLocalTime;
        }
    }

    public static boolean isAnyActive() {
        return anyActive;
    }

    private static void recomputeAnyActiveLocked() {
        boolean active = false;
        for (State s : serverStates.values()) {
            if (s.active) {
                active = true;
                break;
            }
        }
        if (!active) {
            for (State s : clientStates.values()) {
                if (s.active) {
                    active = true;
                    break;
                }
            }
        }
        anyActive = active;
    }

    private static void putServerState(int dimensionId, State state) {
        synchronized (STATE_LOCK) {
            Int2ObjectOpenHashMap<State> next = serverStates.clone();
            next.put(dimensionId, state);
            serverStates = next;
            recomputeAnyActiveLocked();
        }
    }

    private static void removeServerState(int dimensionId, World world) {
        synchronized (STATE_LOCK) {
            State existing = serverStates.get(dimensionId);
            if (existing == null || existing.world != world) return;
            Int2ObjectOpenHashMap<State> next = serverStates.clone();
            next.remove(dimensionId);
            serverStates = next;
            recomputeAnyActiveLocked();
        }
    }

    private static void putClientState(int dimensionId, State state) {
        synchronized (STATE_LOCK) {
            Int2ObjectOpenHashMap<State> next = clientStates.clone();
            next.put(dimensionId, state);
            clientStates = next;
            recomputeAnyActiveLocked();
        }
    }

    private static void removeClientState(int dimensionId, World world) {
        synchronized (STATE_LOCK) {
            State existing = clientStates.get(dimensionId);
            if (existing == null || existing.world != world) return;
            Int2ObjectOpenHashMap<State> next = clientStates.clone();
            next.remove(dimensionId);
            clientStates = next;
            recomputeAnyActiveLocked();
        }
    }

    public static void register() {
        if (registered) return;
        registered = true;
        NETWORK.registerMessage(TimeHandler.class, TimeMessage.class, 0, Side.CLIENT);
        CriticalNightClock.Events events = new Events();
        MinecraftForge.EVENT_BUS.register(events);
        FMLCommonHandler.instance()
            .bus()
            .register(events);
    }

    private static State state(World world) {
        if (!anyActive || world == null || world.provider == null) return null;
        if (world.isRemote && com.miaokatze.gtsr.main.GTSteamReborn.proxy != null
            && com.miaokatze.gtsr.main.GTSteamReborn.proxy.isCriticalNightSampling(world)) return null;
        State state = (world.isRemote ? clientStates : serverStates).get(world.provider.dimensionId);
        return state != null && state.world == world ? state : null;
    }

    private static State serverState(World world) {
        int dim = world.provider.dimensionId;
        State state = serverStates.get(dim);
        if (state == null || state.world != world) {
            state = new State(world, CriticalWorldData.get(world));
            putServerState(dim, state);
        }
        return state;
    }

    public static void clearClient() {
        synchronized (STATE_LOCK) {
            if (!clientStates.isEmpty()) {
                clientStates = new Int2ObjectOpenHashMap<>();
                recomputeAnyActiveLocked();
            }
        }
        INCOMING.clear();
    }

    public static long timeOrAbsent(World world) {
        if (!anyActive) return TIME_ABSENT;
        State state = state(world);
        if (state == null || !state.active) return TIME_ABSENT;
        return FastPath.resolveTimeOrAbsent(
            true,
            true,
            state.time,
            world.isRemote && state.advancing,
            world.isRemote && state.advancing ? world.getTotalWorldTime() : 0L,
            state.anchor);
    }

    public static Long time(World world) {
        long value = timeOrAbsent(world);
        return value == TIME_ABSENT ? null : value;
    }

    public static boolean isNight(World world) {
        if (!anyActive) return false;
        State state = state(world);
        return state != null && state.active && state.night;
    }

    public static boolean hasPendingNight(World world, Object connection) {
        for (TimeMessage message : INCOMING)
            if (message.dimension == world.provider.dimensionId && message.clientConnection == connection)
                return message.active && message.night;
        return false;
    }

    public static void anchor(World world, CriticalWorldData data) {
        if (world.isRemote) return;
        int dim = world.provider.dimensionId;
        State state = serverStates.get(dim);
        if (state == null || state.world != world) {
            state = new State(world, data);
            putServerState(dim, state);
        }
        data.initializeLocalClock(world.getWorldTime());
        long midnight = Math.floorDiv(data.getLocalTime(), 24000L) * 24000L + 18000L;
        boolean changed = !state.active || !state.night;
        if (FastPath.shouldMarkLocalTimeDirty(data.getLocalTime(), midnight)) data.setLocalTime(midnight);
        state.active = true;
        state.night = true;
        state.advancing = false;
        state.time = midnight;
        state.reconciled = true;
        anyActive = true;
        world.skylightSubtracted = world.calculateSkylightSubtracted(1.0F);
        if (changed) broadcast(state);
    }

    private static void broadcast(State state) {
        if (state.world.isRemote) return;
        NETWORK.sendToDimension(new TimeMessage(state), state.world.provider.dimensionId);
    }

    private static void send(EntityPlayerMP player) {
        World world = player.worldObj;
        State state = serverState(world);
        NETWORK.sendTo(new TimeMessage(state), player);
    }

    public static void receiveClient(World world, TimeMessage message) {
        if (world == null || !world.isRemote || world.provider.dimensionId != message.dimension) return;
        State state = new State(world, null);
        state.active = message.active;
        state.night = message.night;
        state.advancing = message.advancing;
        state.time = message.time;
        state.anchor = world.getTotalWorldTime();
        putClientState(message.dimension, state);
    }

    private static final class State {

        final World world;
        final CriticalWorldData data;
        volatile boolean active, night, advancing;
        volatile long time, anchor;
        boolean reconciled;

        State(World world, CriticalWorldData data) {
            this.world = world;
            this.data = data;
            if (data != null) {
                // Reconcile persisted ownership against the loaded controller on the next world tick.
                active = false;
                time = data.getLocalTime();
            }
        }
    }

    public static final class Events {

        @SubscribeEvent
        public void load(WorldEvent.Load event) {
            if (!event.world.isRemote) putServerState(
                event.world.provider.dimensionId,
                new State(event.world, CriticalWorldData.get(event.world)));
        }

        @SubscribeEvent
        public void unload(WorldEvent.Unload event) {
            if (event.world.isRemote) {
                if (com.miaokatze.gtsr.main.GTSteamReborn.proxy != null) {
                    com.miaokatze.gtsr.main.GTSteamReborn.proxy.clearCriticalNightClient(event.world);
                }
                removeClientState(event.world.provider.dimensionId, event.world);
                INCOMING.removeIf(message -> message.dimension == event.world.provider.dimensionId);
            } else {
                removeServerState(event.world.provider.dimensionId, event.world);
            }
        }

        @SubscribeEvent
        public void tick(TickEvent.WorldTickEvent event) {
            if (event.phase != TickEvent.Phase.END || event.world.isRemote) return;
            State state = serverState(event.world);
            if (!state.data.hasLocalClock()) return;
            boolean previousNight = state.night;
            boolean previousActive = state.active;
            boolean hasOwner = state.data.hasNightOwner();
            long worldTick = event.world.getTotalWorldTime();
            if (!hasOwner) {
                state.night = false;
                state.reconciled = true;
            } else if (FastPath.shouldValidateNightOwner(true, state.reconciled, state.night, worldTick)) {
                state.night = state.data.validateNightOwner(event.world);
                state.reconciled = true;
            }
            // The underlying world's natural clock kept advancing throughout the override.
            // Releasing ownership removes our override instead of leaving a permanent local clock.
            state.active = state.night;
            if (state.active != previousActive) {
                synchronized (STATE_LOCK) {
                    recomputeAnyActiveLocked();
                }
            }
            if (state.active || previousActive) {
                event.world.skylightSubtracted = event.world.calculateSkylightSubtracted(1.0F);
            }
            state.advancing = false;
            long currentLocal = state.data.getLocalTime();
            long next = FastPath.computeNextLocalTime(currentLocal, state.night, state.advancing);
            if (FastPath.shouldMarkLocalTimeDirty(currentLocal, next)) {
                state.data.setLocalTime(next);
            }
            state.time = next;
            if (previousNight != state.night || (worldTick % FastPath.VALIDATE_INTERVAL_TICKS) == 0L) broadcast(state);
        }

        @SubscribeEvent
        public void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.player instanceof EntityPlayerMP player) send(player);
        }

        @SubscribeEvent
        public void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
            if (event.player instanceof EntityPlayerMP player) send(player);
        }

        @SubscribeEvent
        public void respawn(PlayerEvent.PlayerRespawnEvent event) {
            if (event.player instanceof EntityPlayerMP player) send(player);
        }

        @SubscribeEvent
        @SideOnly(Side.CLIENT)
        public void disconnected(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
            clearClient();
            com.miaokatze.gtsr.client.critical.CriticalNightClient.clear(null);
        }

        @SubscribeEvent
        @SideOnly(Side.CLIENT)
        public void client(TickEvent.ClientTickEvent event) {
            if (event.phase == TickEvent.Phase.END)
                com.miaokatze.gtsr.client.critical.CriticalNightClient.drain(INCOMING);
        }
    }

    public static final class TimeMessage implements IMessage {

        public int dimension;
        public boolean active, night, advancing;
        public long time;
        public transient Object clientConnection;

        public TimeMessage() {}

        private TimeMessage(State state) {
            dimension = state.world.provider.dimensionId;
            active = state.active;
            night = state.night;
            advancing = state.advancing;
            time = state.time;
        }

        @Override
        public void fromBytes(ByteBuf buffer) {
            dimension = buffer.readInt();
            active = buffer.readBoolean();
            night = buffer.readBoolean();
            advancing = buffer.readBoolean();
            time = buffer.readLong();
        }

        @Override
        public void toBytes(ByteBuf buffer) {
            buffer.writeInt(dimension);
            buffer.writeBoolean(active);
            buffer.writeBoolean(night);
            buffer.writeBoolean(advancing);
            buffer.writeLong(time);
        }
    }

    public static final class TimeHandler implements IMessageHandler<TimeMessage, IMessage> {

        @Override
        @SideOnly(Side.CLIENT)
        public IMessage onMessage(TimeMessage message, MessageContext context) {
            message.clientConnection = context.getClientHandler();
            INCOMING.removeIf(
                previous -> previous.dimension == message.dimension
                    && previous.clientConnection == message.clientConnection);
            INCOMING.add(message);
            return null;
        }
    }
}
