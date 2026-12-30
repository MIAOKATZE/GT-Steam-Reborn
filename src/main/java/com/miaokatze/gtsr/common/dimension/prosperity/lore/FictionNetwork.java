// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.INetHandler;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;

import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;

/** Server-to-client presentation only. No C2S path can start or finish the event. */
public final class FictionNetwork {

    private static final SimpleNetworkWrapper NETWORK = NetworkRegistry.INSTANCE.newSimpleChannel("gtsr_fiction");

    public static final int MARKS = 5;
    public static BiConsumer<Sky, INetHandler> skyReceiver;
    public static BiConsumer<CourtSignal, INetHandler> courtReceiver;

    private FictionNetwork() {}

    public static void register() {
        NETWORK.registerMessage(Handler.class, Sky.class, 0, Side.CLIENT);
        NETWORK.registerMessage(CourtHandler.class, CourtSignal.class, 1, Side.CLIENT);
    }

    public static void send(EntityPlayerMP player, int phase, long serial) {
        if (player.playerNetServerHandler == null) return;
        Sky sky = new Sky(player, phase, serial);
        if (phase == 3) {
            FictionBattle battle = FictionTimeline.get(player.worldObj).battle;
            if (battle != null) sky.hits = battle.hits(player);
        }
        NETWORK.sendTo(sky, player);
    }

    /** Immediate personal edge. Regular phase-three heartbeats repair re-entry without replaying a strike. */
    public static void marks(EntityPlayer player, int count) {
        if (!(player instanceof EntityPlayerMP mp) || mp.playerNetServerHandler == null) return;
        Sky edge = new Sky(mp, MARKS, mp.worldObj.getTotalWorldTime());
        edge.hits = count;
        NETWORK.sendTo(edge, mp);
    }

    public static void stasis(EntityOldEcho owner, int round, int serial, int stage, List<CourtSignal.Subject> actors) {
        for (Object raw : owner.worldObj.playerEntities) {
            if (!(raw instanceof EntityPlayerMP p) || p.playerNetServerHandler == null) continue;
            if (p.getDistanceSqToEntity(owner) <= CombatEffects.RANGE_SQUARED || owner.inBattlefield(p)) {
                stasisTo(p, owner, round, serial, stage, actors);
            } else {
                CourtSignal.Subject release = CourtSignal
                    .distantRelease(stage, actors, p.getEntityId(), p.getUniqueID());
                if (release != null)
                    stasisTo(p, owner, round, serial, stage, java.util.Collections.singletonList(release));
            }
        }
    }

    public static void replay(EntityPlayerMP viewer, EntityOldEcho owner, int round, int serial,
        List<CourtSignal.Subject> actors) {
        stasisTo(viewer, owner, round, serial, CourtSignal.STOP, actors);
    }

    private static void stasisTo(EntityPlayerMP viewer, EntityOldEcho owner, int round, int serial, int stage,
        List<CourtSignal.Subject> actors) {
        if (viewer.playerNetServerHandler == null || viewer.worldObj != owner.worldObj) return;
        for (int i = 0; i < actors.size(); i += CourtSignal.CAPACITY) NETWORK.sendTo(
            new CourtSignal(
                owner,
                round,
                serial,
                stage,
                actors.subList(i, Math.min(actors.size(), i + CourtSignal.CAPACITY)),
                viewer.getUniqueID()),
            viewer);
    }

    public static final class Sky implements IMessage {

        public int dimension, phase, hits;
        public UUID player;
        public long serial;
        public boolean valid;

        public Sky() {}

        Sky(EntityPlayerMP player, int phase, long serial) {
            this.dimension = player.dimension;
            this.player = player.getUniqueID();
            this.phase = phase;
            this.serial = serial;
            this.valid = phase >= 0 && phase <= MARKS;
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(dimension);
            buf.writeLong(player.getMostSignificantBits());
            buf.writeLong(player.getLeastSignificantBits());
            buf.writeByte(phase);
            buf.writeLong(serial);
            buf.writeByte(hits);
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            valid = false;
            int length = buf.readableBytes();
            if (length != 29 && length != 30) return;
            dimension = buf.readInt();
            player = new UUID(buf.readLong(), buf.readLong());
            phase = buf.readUnsignedByte();
            serial = buf.readLong();
            hits = buf.isReadable() ? buf.readUnsignedByte() : 0;
            valid = serial >= 0
                && (phase == MARKS ? length == 30 && hits <= CourtClock.LIMIT : phase <= 4 && hits < CourtClock.LIMIT);
        }
    }

    public static final class Handler implements IMessageHandler<Sky, IMessage> {

        @Override
        public IMessage onMessage(Sky message, MessageContext context) {
            if (message.valid && context.side == Side.CLIENT && skyReceiver != null)
                skyReceiver.accept(message, context.netHandler);
            return null;
        }
    }

    public static final class CourtHandler implements IMessageHandler<CourtSignal, IMessage> {

        @Override
        public IMessage onMessage(CourtSignal message, MessageContext context) {
            if (message.valid && context.side == Side.CLIENT && courtReceiver != null)
                courtReceiver.accept(message, context.netHandler);
            return null;
        }
    }
}
