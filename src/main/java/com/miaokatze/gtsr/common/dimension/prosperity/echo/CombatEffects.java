// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityTracker;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.INetHandler;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ArenaFlight;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;

import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;

/** Finite S2C geometry. Common classes never link to a client renderer. */
public final class CombatEffects {

    public static final int RANGE_SQUARED = 128 * 128;
    private static final SimpleNetworkWrapper NETWORK = NetworkRegistry.INSTANCE.newSimpleChannel("gtsr_combatfx");

    public interface Receiver {

        void receive(Signal signal, INetHandler source);
    }

    public static Receiver receiver;
    public static BiConsumer<GravitySignal, INetHandler> gravityReceiver;

    private CombatEffects() {}

    public static void register() {
        NETWORK.registerMessage(Handler.class, Signal.class, 0, Side.CLIENT);
        NETWORK.registerMessage(GravityHandler.class, GravitySignal.class, 1, Side.CLIENT);
    }

    /** Two edges per victim. Late trackers can replay just the active edge. Motion is vanilla player movement. */
    public static void gravity(Entity caster, EntityPlayer victim, int sequence, int edge) {
        if (caster.worldObj == null || caster.worldObj.isRemote) return;
        EntityTracker tracker = caster.worldObj instanceof WorldServer world ? world.getEntityTracker() : null;
        Set<EntityPlayer> actors = tracker != null ? tracker.getTrackingPlayers(victim) : null;
        Iterable<?> viewers = tracker != null ? tracker.getTrackingPlayers(caster) : caster.worldObj.playerEntities;
        // A player never tracks themselves. Deliver their control edge even across a view-distance change.
        if (victim instanceof EntityPlayerMP target && target.worldObj == caster.worldObj
            && ArenaFlight.connected(target))
            NETWORK.sendTo(new GravitySignal(target, caster, victim, sequence, edge), target);
        for (Object object : viewers) {
            if (!(object instanceof EntityPlayerMP p) || p.playerNetServerHandler == null
                || p == victim
                || actors != null && !actors.contains(p)
                || p.getDistanceSqToEntity(caster) > RANGE_SQUARED) continue;
            NETWORK.sendTo(new GravitySignal(p, caster, victim, sequence, edge), p);
        }
    }

    public static void gravitySnapshot(EntityPlayerMP viewer, Entity caster, EntityPlayer victim, int sequence,
        int edge) {
        if (viewer.playerNetServerHandler == null || viewer.worldObj != caster.worldObj
            || viewer.worldObj.isRemote
            || victim.worldObj != viewer.worldObj
            || viewer.getDistanceSqToEntity(caster) > RANGE_SQUARED) return;
        // Forge fires StartTracking independently for the two actors. Only the second spawn completes this pair.
        if (viewer != victim && viewer.worldObj instanceof WorldServer world) {
            EntityTracker tracker = world.getEntityTracker();
            if (tracker != null && (!tracker.getTrackingPlayers(caster)
                .contains(viewer)
                || !tracker.getTrackingPlayers(victim)
                    .contains(viewer)))
                return;
        }
        NETWORK.sendTo(new GravitySignal(viewer, caster, victim, sequence, edge), viewer);
    }

    public static void gravityWarning(EntityPlayerMP viewer, Entity caster, int sequence, int remaining,
        CombatGeometry area, int skill) {
        if (!viewer.worldObj.isRemote && area != null && remaining > 0)
            sendTo(viewer, caster, sequence, 0, remaining, 2, area, skill, 0);
    }

    /** Restore an already running field for a new observer, without replaying the hit, cue, or force. */
    public static final int GRAVITY_REPLAY = 5;

    public static void gravityField(EntityPlayerMP viewer, EntitySilentKing king, int sequence, int remaining,
        CombatGeometry area) {
        if (!viewer.worldObj.isRemote && area != null && remaining > 0)
            sendTo(viewer, king, sequence, 0, remaining, 2, area, king.getSkillId(), GRAVITY_REPLAY);
    }

    /** One local-only impulse edge per affected player. Vanilla still carries movement and all other observers. */
    public static void gravityDrift(EntitySilentKing king, EntityPlayerMP actor, int slot, int tick) {
        if (actor.worldObj != king.worldObj || actor.worldObj.isRemote || !ArenaFlight.connected(actor)) return;
        NETWORK.sendTo(new GravitySignal(actor, king, slot, tick, king.battlefieldRadius() == 0), actor);
    }

    public static final class GravitySignal implements IMessage {

        // High bit: a K3 pose snapshot. Low bits: ticks since the actual landing. Never grants control.
        public static final int CANCEL = 0, CAUGHT = 1, LANDED = 2, RECOVER = 128;
        public int dimension, entity, target, sequence;
        public UUID recipient, source, victim;
        public boolean valid, deck;
        public int edge, drift, start;

        public GravitySignal() {}

        GravitySignal(EntityPlayerMP player, Entity caster, EntityPlayer actor, int sequence, int edge) {
            dimension = player.dimension;
            entity = caster.getEntityId();
            target = actor.getEntityId();
            this.sequence = sequence;
            recipient = player.getUniqueID();
            source = caster.getUniqueID();
            victim = actor.getUniqueID();
            this.edge = edge;
        }

        GravitySignal(EntityPlayerMP actor, EntitySilentKing king, int slot, int age, boolean court) {
            this(actor, king, actor, king.getSkillAnnouncementSerial(), CANCEL);
            drift = slot;
            start = age;
            deck = court;
        }

        @Override
        public void toBytes(ByteBuf b) {
            b.writeInt(dimension);
            b.writeInt(entity);
            // A negative wire id distinguishes a compact local frame from a truncated original grip.
            b.writeInt(drift == 0 ? target : ~target);
            b.writeInt(sequence);
            b.writeLong(recipient.getMostSignificantBits());
            b.writeLong(recipient.getLeastSignificantBits());
            b.writeLong(source.getMostSignificantBits());
            b.writeLong(source.getLeastSignificantBits());
            if (drift != 0) {
                b.writeByte(drift | (deck ? 128 : 0));
                b.writeByte(start);
                return;
            }
            b.writeLong(victim.getMostSignificantBits());
            b.writeLong(victim.getLeastSignificantBits());
            b.writeByte(edge);
        }

        @Override
        public void fromBytes(ByteBuf b) {
            valid = false;
            drift = start = edge = 0;
            deck = false;
            boolean compact = b.readableBytes() == 50;
            if (!compact && b.readableBytes() != 65) return;
            dimension = b.readInt();
            entity = b.readInt();
            target = b.readInt();
            sequence = b.readInt();
            recipient = new UUID(b.readLong(), b.readLong());
            source = new UUID(b.readLong(), b.readLong());
            if (compact) {
                if (target >= 0) return;
                target = ~target;
                victim = recipient;
                int bits = b.readUnsignedByte();
                deck = (bits & 128) != 0;
                drift = bits & 127;
                start = b.readUnsignedByte();
                valid = entity >= 0 && target != entity
                    && RoyalTechniques.drift(drift)
                    && start >= RoyalTechniques.impact(drift, 0)
                    && start <= RoyalTechniques.end(drift, 0);
                return;
            }
            victim = new UUID(b.readLong(), b.readLong());
            edge = b.readUnsignedByte();
            valid = (edge <= LANDED
                || edge >= RECOVER && edge - RECOVER < RoyalGravity.UPRIGHT - RoyalGravity.HOLD && (sequence & 31) == 0)
                && entity >= 0
                && target >= 0
                && entity != target
                && sequence >= 0
                && sequence < 32000000
                && ((sequence & 31) == 0 || (sequence & 31) == RoyalGravity.PRISON_SLOT);
        }
    }

    public static final class GravityHandler implements IMessageHandler<GravitySignal, IMessage> {

        @Override
        public IMessage onMessage(GravitySignal s, MessageContext context) {
            if (s.valid && context.side == Side.CLIENT && gravityReceiver != null)
                gravityReceiver.accept(s, context.netHandler);
            return null;
        }
    }

    public static void send(Entity source, int sequence, int stage, int duration, int palette,
        CombatGeometry geometry) {
        send(source, sequence, stage, duration, palette, geometry, 0, 0);
    }

    public static void send(Entity source, int sequence, int stage, int duration, int palette, CombatGeometry geometry,
        int skill, int direction) {
        send(source, sequence, stage, duration, palette, geometry, skill, direction, null);
    }

    /** A marker can follow one life without publishing its position every tick. */
    static void send(Entity source, int sequence, int stage, int duration, int palette, CombatGeometry geometry,
        int skill, int direction, EntityPlayer locked) {
        for (Object o : source.worldObj.playerEntities) if (o instanceof EntityPlayerMP) {
            EntityPlayerMP p = (EntityPlayerMP) o;
            sendTo(p, source, sequence, stage, duration, palette, geometry, skill, direction, locked);
        }
    }

    public static void sendTo(EntityPlayerMP p, Entity source, int sequence, int stage, int duration, int palette,
        CombatGeometry geometry, int skill, int direction) {
        sendTo(p, source, sequence, stage, duration, palette, geometry, skill, direction, null);
    }

    static void sendTo(EntityPlayerMP p, Entity source, int sequence, int stage, int duration, int palette,
        CombatGeometry geometry, int skill, int direction, EntityPlayer locked) {
        if (p.worldObj != source.worldObj || p.getDistanceSqToEntity(source) > RANGE_SQUARED
            || p.playerNetServerHandler == null
            || !TechniqueSlots.fits(palette, skill, duration)
            || !TechniqueSlots.matches(source, skill)) return;
        Signal signal = new Signal(p, source, sequence, stage, duration, palette, geometry, skill, direction);
        if (locked != null) {
            signal.target = locked.getEntityId();
            signal.victim = locked.getUniqueID();
        }
        NETWORK.sendTo(signal, p);
    }

    public static final class Signal implements IMessage {

        public int dimension, entity, sequence, stage, duration, palette, skill, direction;
        public int target = -1;
        public UUID victim;
        public UUID player, source;
        public CombatGeometry geometry;
        public boolean valid;

        public Signal() {}

        Signal(EntityPlayerMP p, Entity e, int sequence, int stage, int duration, int palette, CombatGeometry g) {
            this(p, e, sequence, stage, duration, palette, g, 0, 0);
        }

        Signal(EntityPlayerMP p, Entity e, int sequence, int stage, int duration, int palette, CombatGeometry g,
            int skill, int direction) {
            this.skill = skill;
            this.direction = direction;
            dimension = p.dimension;
            player = p.getUniqueID();
            source = e.getUniqueID();
            entity = e.getEntityId();
            this.sequence = sequence;
            this.stage = stage;
            this.duration = duration;
            this.palette = palette;
            geometry = g;
            valid = true;
        }

        public void toBytes(ByteBuf b) {
            b.writeInt(dimension);
            b.writeInt(entity);
            b.writeInt(sequence);
            b.writeByte(stage);
            b.writeShort(duration);
            b.writeByte(palette);
            b.writeLong(player.getMostSignificantBits());
            b.writeLong(player.getLeastSignificantBits());
            b.writeLong(source.getMostSignificantBits());
            b.writeLong(source.getLeastSignificantBits());
            b.writeByte(geometry.shape);
            b.writeDouble(geometry.x);
            b.writeDouble(geometry.y);
            b.writeDouble(geometry.z);
            b.writeDouble(geometry.tx);
            b.writeDouble(geometry.tz);
            b.writeDouble(geometry.radius);
            b.writeDouble(geometry.inner);
            b.writeByte(skill);
            b.writeByte(direction);
            if (victim != null) {
                b.writeInt(target);
                b.writeLong(victim.getMostSignificantBits());
                b.writeLong(victim.getLeastSignificantBits());
            }
        }

        public void fromBytes(ByteBuf b) {
            valid = false;
            int length = b.readableBytes();
            target = -1;
            victim = null;
            if (length != 105 && length != 107 && length != 127) return;
            skill = direction = 0;
            dimension = b.readInt();
            entity = b.readInt();
            sequence = b.readInt();
            stage = b.readUnsignedByte();
            duration = b.readUnsignedShort();
            palette = b.readUnsignedByte();
            player = new UUID(b.readLong(), b.readLong());
            source = new UUID(b.readLong(), b.readLong());
            int shape = b.readUnsignedByte();
            geometry = new CombatGeometry(
                shape,
                b.readDouble(),
                b.readDouble(),
                b.readDouble(),
                b.readDouble(),
                b.readDouble(),
                b.readDouble(),
                b.readDouble());
            if (length >= 107) {
                skill = b.readUnsignedByte();
                direction = b.readUnsignedByte();
            }
            if (palette == 2 && (skill == EntitySilentKing.SKILL_THRONE || skill == EntitySilentKing.SKILL_VERDICT)) {
                // Only one footprint per beat. No unused slot may select a nonexistent clock on the client.
                int slot = sequence & 31;
                if (sequence >= 32000000 || (slot & 3) != 0 || slot > (skill == EntitySilentKing.SKILL_THRONE ? 4 : 16))
                    return;
            }
            if (length == 127) {
                target = b.readInt();
                victim = new UUID(b.readLong(), b.readLong());
                if (palette != 3 || !ObserverClock.causal(skill)
                    || direction != 0
                    || stage > 1
                    || target < 0
                    || target == entity
                    || victim.equals(source)) return;
            }
            double[] values = { geometry.x, geometry.y, geometry.z, geometry.tx, geometry.tz, geometry.radius,
                geometry.inner };
            for (double v : values) if (!Double.isFinite(v)) return;
            double spanX = geometry.tx - geometry.x, spanZ = geometry.tz - geometry.z;
            if ((shape == CombatGeometry.LINE || shape == CombatGeometry.CHAIN)
                && spanX * spanX + spanZ * spanZ > 128 * 128) return;
            valid = entity >= 0 && sequence >= 0
                && TechniqueSlots.fits(palette, skill, duration)
                && (direction <= 5 || direction == 6 && palette == 3 && skill == 4)
                && stage <= 2
                && shape <= 5
                && geometry.radius >= 0
                && geometry.radius <= 64
                && geometry.inner >= 0
                && geometry.inner <= geometry.radius
                && Math.abs(geometry.x) <= 30000000
                && Math.abs(geometry.z) <= 30000000
                && Math.abs(geometry.tx) <= 30000000
                && Math.abs(geometry.tz) <= 30000000
                && Math.abs(geometry.y) <= 4096;
        }
    }

    public static final class Handler implements IMessageHandler<Signal, IMessage> {

        public IMessage onMessage(Signal s, MessageContext context) {
            if (s.valid && context.side == Side.CLIENT && receiver != null) receiver.receive(s, context.netHandler);
            return null;
        }
    }
}
