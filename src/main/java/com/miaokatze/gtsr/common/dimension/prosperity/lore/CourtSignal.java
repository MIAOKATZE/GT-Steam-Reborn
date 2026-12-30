// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import io.netty.buffer.ByteBuf;

/** A bounded snapshot on each lock/release edge, shared by the audience. No per-blade packets. */
public final class CourtSignal implements IMessage {

    public static final int STOP = 0, STRIKE = 1, CANCEL = 2;
    static final int CAPACITY = 16;
    private static final int HEADER = 82, SUBJECT = 56;

    @Desugar
    public record Subject(int entity, UUID id, double x, double feet, double z, float eye, float yaw, float pitch) {

        public Subject(EntityPlayer player) {
            this(
                player.getEntityId(),
                player.getUniqueID(),
                player.posX,
                player.posY - player.yOffset,
                player.posZ,
                player.getEyeHeight(),
                player.rotationYaw,
                player.rotationPitch);
        }

        boolean valid() {
            return entity >= 0 && inside(x, feet, z)
                && eye >= 0
                && eye <= 16
                && Float.isFinite(yaw)
                && pitch >= -90
                && pitch <= 90;
        }
    }

    public int dimension, entity, round, serial, stage;
    public UUID source, recipient;
    public double x, y, z, radius;
    public Subject[] subjects;
    public boolean valid;

    public CourtSignal() {}

    /** A teleported victim may already be outside tracking range when the hold is released. */
    static Subject distantRelease(int stage, List<Subject> actors, int entity, UUID id) {
        if (stage == CANCEL) for (Subject subject : actors) if (subject.entity() == entity && subject.id()
            .equals(id)) return subject;
        return null;
    }

    CourtSignal(EntityOldEcho owner, int round, int serial, int stage, List<Subject> actors, UUID recipient) {
        this.recipient = recipient;
        this.dimension = owner.dimension;
        this.entity = owner.getEntityId();
        this.source = owner.getUniqueID();
        this.round = round;
        this.serial = serial;
        this.stage = stage;
        x = owner.battlefieldX();
        y = owner.battlefieldY();
        z = owner.battlefieldZ();
        radius = owner.battlefieldRadius();
        subjects = actors.toArray(new Subject[0]);
    }

    private static boolean inside(double x, double y, double z) {
        return Math.abs(x) <= 30000000 && Math.abs(y) <= 4096 && Math.abs(z) <= 30000000;
    }

    @Override
    public void toBytes(ByteBuf b) {
        b.writeInt(dimension)
            .writeInt(entity)
            .writeInt(round)
            .writeInt(serial);
        b.writeLong(source.getMostSignificantBits())
            .writeLong(source.getLeastSignificantBits());
        b.writeLong(recipient.getMostSignificantBits())
            .writeLong(recipient.getLeastSignificantBits());
        b.writeDouble(x)
            .writeDouble(y)
            .writeDouble(z)
            .writeDouble(radius);
        b.writeByte(stage)
            .writeByte(subjects.length);
        for (Subject actor : subjects) {
            b.writeInt(actor.entity)
                .writeLong(actor.id.getMostSignificantBits())
                .writeLong(actor.id.getLeastSignificantBits());
            b.writeDouble(actor.x)
                .writeDouble(actor.feet)
                .writeDouble(actor.z);
            b.writeFloat(actor.eye)
                .writeFloat(actor.yaw)
                .writeFloat(actor.pitch);
        }
    }

    @Override
    public void fromBytes(ByteBuf b) {
        valid = false;
        if (b.readableBytes() < HEADER || b.readableBytes() > HEADER + CAPACITY * SUBJECT) return;
        dimension = b.readInt();
        entity = b.readInt();
        round = b.readInt();
        serial = b.readInt();
        source = new UUID(b.readLong(), b.readLong());
        recipient = new UUID(b.readLong(), b.readLong());
        x = b.readDouble();
        y = b.readDouble();
        z = b.readDouble();
        radius = b.readDouble();
        stage = b.readUnsignedByte();
        int n = b.readUnsignedByte();
        if (n == 0 || n > CAPACITY
            || b.readableBytes() != n * SUBJECT
            || stage > CANCEL
            || entity < 0
            || round < 0
            || serial <= 0
            || !inside(x, y, z)
            || !(radius > 0 && radius <= 1024)) return;
        subjects = new Subject[n];
        for (int i = 0; i < n; i++) {
            subjects[i] = new Subject(
                b.readInt(),
                new UUID(b.readLong(), b.readLong()),
                b.readDouble(),
                b.readDouble(),
                b.readDouble(),
                b.readFloat(),
                b.readFloat(),
                b.readFloat());
            if (!subjects[i].valid()) return;
        }
        valid = true;
    }
}
