// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.travel;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.altar.SpacetimeAltarNavigationSearch;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.items.SpacetimeAnchorBeacon;
import com.miaokatze.gtsr.common.network.ServerPacketAuthority;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;

/** Session handshake carries no coordinates. Target selection belongs entirely to the server. */
public final class BeaconNavigationNetwork {

    private static final SimpleNetworkWrapper NETWORK = NetworkRegistry.INSTANCE.newSimpleChannel("gtsr_beacon");
    private static final ConcurrentLinkedQueue<Pending> QUEUE = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger QUEUED = new AtomicInteger();
    private static final Map<EntityPlayerMP, Session> SESSIONS = new WeakHashMap<>();

    private BeaconNavigationNetwork() {}

    public static void register() {
        NETWORK.registerMessage(HelloHandler.class, Hello.class, 0, Side.SERVER);
        NETWORK.registerMessage(TargetHandler.class, Target.class, 1, Side.CLIENT);
        FMLCommonHandler.instance()
            .bus()
            .register(new BeaconNavigationNetwork());
    }

    public static void hello(long nonce, int dimension) {
        NETWORK.sendToServer(new Hello(nonce, dimension));
    }

    private static boolean carries(EntityPlayerMP player) {
        for (ItemStack stack : player.inventory.mainInventory)
            if (stack != null && stack.stackSize > 0 && stack.getItem() instanceof SpacetimeAnchorBeacon) return true;
        return false;
    }

    /** Called only on the server thread, with the entrance returned by the bounded structure lookup. */
    public static boolean pin(EntityPlayerMP player, String structure, int x, int z) {
        if (!(player.worldObj.provider instanceof WorldProviderProsperityRuins) || !SurveyTarget.inBounds(x, z))
            return false;
        SurveyTarget.pin(player.getEntityData(), player.dimension, player.worldObj.getSeed(), structure, x, z);
        syncSurvey(player, new int[] { x, z });
        return true;
    }

    public static boolean unpin(EntityPlayerMP player) {
        if (!SurveyTarget.clear(player.getEntityData())) return false;
        syncSurvey(player, null);
        return true;
    }

    private static void syncSurvey(EntityPlayerMP player, int[] position) {
        Session session = SESSIONS.get(player);
        if (session == null || session.player.get() != player
            || session.world.get() != player.worldObj
            || session.connection.get() != player.playerNetServerHandler) return;
        session.pinned = position != null;
        Target packet = new Target(session.nonce, player.dimension, position);
        if (session.pinned) packet.reason = Reason.SURVEY;
        NETWORK.sendTo(packet, player);
    }

    public static void resetServerState() {
        synchronized (QUEUE) {
            QUEUE.clear();
            QUEUED.set(0);
        }
        SESSIONS.clear();
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        SpacetimeAltarNavigationSearch.beginTick();
        if (QUEUED.get() > 0) {
            for (int i = 0; i < 32; i++) {
                Pending pending;
                synchronized (QUEUE) {
                    pending = QUEUE.poll();
                    if (pending == null) break;
                    QUEUED.decrementAndGet();
                }
                EntityPlayerMP player = pending.player;
                if (ServerPacketAuthority.isCurrentPlayer(player, pending.connection) && player.isEntityAlive()
                    && pending.hello.dimension == player.dimension) {
                    Session session = SESSIONS.get(player);
                    if (session == null || session.player.get() != player
                        || session.world.get() != player.worldObj
                        || session.connection.get() != player.playerNetServerHandler
                        || session.nonce != pending.hello.nonce) {
                        session = new Session(player, pending.hello.nonce);
                        // Vanilla respawn can reuse Entity.equals IDs; replace the weak key as well.
                        SESSIONS.remove(player);
                        SESSIONS.put(player, session);
                        if (player.worldObj.provider instanceof WorldProviderProsperityRuins) {
                            int[] entrance = SurveyTarget
                                .read(player.getEntityData(), player.dimension, player.worldObj.getSeed());
                            if (entrance != null) syncSurvey(player, entrance);
                        }
                    }
                    // Ack even without a beacon. Repeated hello packets do not reset targets or cause index queries.
                    if (session.lastHelloTick == Long.MIN_VALUE || player.ticksExisted - session.lastHelloTick >= 80) {
                        Target acknowledgement = new Target(session.nonce, player.dimension, null);
                        acknowledgement.acknowledgement = true;
                        NETWORK.sendTo(acknowledgement, player);
                        session.lastHelloTick = player.ticksExisted;
                    }
                }
            }
        }
        if (!SESSIONS.isEmpty()) {
            java.util.Iterator<Map.Entry<EntityPlayerMP, Session>> iterator = SESSIONS.entrySet()
                .iterator();
            while (iterator.hasNext()) {
                Map.Entry<EntityPlayerMP, Session> entry = iterator.next();
                EntityPlayerMP player = entry.getKey();
                Session session = entry.getValue();
                if (session.player.get() != player
                    || !ServerPacketAuthority.isCurrentPlayer(player, session.connection.get())
                    || !player.isEntityAlive()
                    || player.worldObj != session.world.get()) {
                    iterator.remove();
                    continue;
                }
                // A fixed entrance needs no inventory scans, generated-owner searches or periodic packets.
                if (session.pinned || !carries(player)) continue;
                if (player.dimension == 0)
                    SpacetimeAltarNavigationSearch.keepAlive(player.worldObj, player.posX, player.posZ);
                if (player.ticksExisted % 40 != 0) continue;
                int[] nearest;
                if (player.dimension == 0) {
                    nearest = session.target.update(new BeaconTargetLock.Lookup() {

                        @Override
                        public int[] nearest() {
                            return BeaconNavigationNetwork.nearest(player);
                        }

                        @Override
                        public int status(int x, int z) {
                            return SpacetimeAltarNavigationSearch.targetStatus(player.worldObj, x, z);
                        }
                    });
                } else nearest = nearest(player);
                Target packet = new Target(session.nonce, player.dimension, nearest);
                if (player.dimension == 0 && session.target.unavailable()) packet.reason = Reason.UNAVAILABLE;
                if (session.changed(nearest, packet.reason)) {
                    com.miaokatze.gtsr.main.GTSteamReborn.LOG.debug(
                        "[GTSR] Beacon navigation player={} dimension={} reason={} target={}",
                        player.getCommandSenderName(),
                        player.dimension,
                        packet.reason,
                        nearest == null ? "searching" : nearest[0] + "," + nearest[1]);
                }
                NETWORK.sendTo(packet, player);
            }
        }
        SpacetimeAltarNavigationSearch.tick();
    }

    static int[] nearest(EntityPlayerMP player) {
        if (player.dimension == 0) {
            return SpacetimeAltarNavigationSearch.nearest(player.worldObj, player.posX, player.posZ);
        }
        if (!(player.worldObj.provider instanceof WorldProviderProsperityRuins)) return null;
        RemasterSite nearest = null;
        double distance = Double.POSITIVE_INFINITY;
        // generatedOwners excludes merely planned/saved scenes and never loads chunks.
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (RemasterData.GeneratedOwner owner : RemasterData.get(player.worldObj)
            .generatedOwners()) {
            RemasterSite site = owner.site;
            if (site.seed != player.worldObj.getSeed() || !seen.add(site.id())) continue;
            double dx = site.entryX() - player.posX, dz = site.entryZ() - player.posZ;
            double candidate = dx * dx + dz * dz;
            if (candidate < distance || (candidate == distance && nearest != null
                && site.id()
                    .compareTo(nearest.id()) < 0)) {
                nearest = site;
                distance = candidate;
            }
        }
        return nearest == null ? null : new int[] { nearest.entryX(), nearest.entryZ() };
    }

    private static final class Session {

        final WeakReference<EntityPlayerMP> player;
        final WeakReference<World> world;
        final WeakReference<NetHandlerPlayServer> connection;
        final long nonce;
        final BeaconTargetLock target = new BeaconTargetLock();
        private boolean sent, pinned;
        private int[] lastTarget;
        long lastHelloTick = Long.MIN_VALUE;

        Session(EntityPlayerMP player, long nonce) {
            this.player = new WeakReference<>(player);
            world = new WeakReference<>(player.worldObj);
            connection = new WeakReference<>(player.playerNetServerHandler);
            this.nonce = nonce;
        }

        boolean changed(int[] position, Reason reason) {
            boolean changed = !sent || reason != Reason.NONE
                || (position == null) != (lastTarget == null)
                || position != null && lastTarget != null
                    && (position[0] != lastTarget[0] || position[1] != lastTarget[1]);
            sent = true;
            lastTarget = position;
            return changed;
        }
    }

    private static final class Pending {

        final EntityPlayerMP player;
        final NetHandlerPlayServer connection;
        final Hello hello;

        Pending(NetHandlerPlayServer connection, Hello hello) {
            this.connection = connection;
            this.player = connection.playerEntity;
            this.hello = hello;
        }
    }

    public static final class Hello implements IMessage {

        long nonce;
        int dimension;
        boolean valid;

        public Hello() {}

        Hello(long nonce, int dimension) {
            this.nonce = nonce;
            this.dimension = dimension;
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeLong(nonce);
            buf.writeInt(dimension);
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            valid = false;
            if (buf.readableBytes() != 12) return;
            nonce = buf.readLong();
            dimension = buf.readInt();
            valid = nonce != 0;
        }
    }

    public enum Reason {
        NONE,
        UNAVAILABLE,
        SURVEY
    }

    public static final class Target implements IMessage {

        public long nonce;
        public int dimension, x, z;
        public boolean found, valid, acknowledgement;
        public Reason reason = Reason.NONE;

        public Target() {}

        Target(long nonce, int dimension, int[] position) {
            this.nonce = nonce;
            this.dimension = dimension;
            found = position != null;
            if (found) {
                x = position[0];
                z = position[1];
            }
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeLong(nonce);
            buf.writeInt(dimension);
            buf.writeBoolean(found);
            buf.writeInt(x);
            buf.writeInt(z);
            buf.writeBoolean(acknowledgement);
            buf.writeByte(reason.ordinal());
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            valid = false;
            if (buf.readableBytes() != 23) return;
            nonce = buf.readLong();
            dimension = buf.readInt();
            found = buf.readBoolean();
            x = buf.readInt();
            z = buf.readInt();
            acknowledgement = buf.readBoolean();
            int ordinal = buf.readUnsignedByte();
            if (ordinal >= Reason.values().length) return;
            reason = Reason.values()[ordinal];
            valid = nonce != 0 && SurveyTarget.inBounds(x, z)
                && (!acknowledgement || !found && reason == Reason.NONE)
                && (reason != Reason.UNAVAILABLE || dimension == 0)
                && (reason != Reason.SURVEY || dimension != 0 && found);
        }
    }

    public static final class HelloHandler implements IMessageHandler<Hello, IMessage> {

        @Override
        public IMessage onMessage(Hello hello, MessageContext context) {
            if (!hello.valid || context.getServerHandler() == null) return null;
            synchronized (QUEUE) {
                if (QUEUED.get() >= 64) return null;
                QUEUE.add(new Pending(context.getServerHandler(), hello));
                QUEUED.incrementAndGet();
            }
            return null;
        }
    }

    public static final class TargetHandler implements IMessageHandler<Target, IMessage> {

        @Override
        public IMessage onMessage(Target target, MessageContext context) {
            if (target.valid) receive(target);
            return null;
        }

        @SideOnly(Side.CLIENT)
        private void receive(Target target) {
            com.miaokatze.gtsr.client.travel.BeaconNavigationClient.receive(target);
        }
    }
}
