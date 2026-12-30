// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.TechniqueSlots;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import io.netty.buffer.ByteBuf;

/** Bounded site snapshot, including players outside the entity tracking radius. */
public final class SceneBossSignal implements IMessage {

    public static final int KING = 1, HIVE = 2, FOUNDRY = 3, CAUSAL_OBSERVER = 4, COURT = 5;
    private static final String[] CODES = { "", "dc-10", "dc-08", "dc-02", "do-02", "do-01" };

    public enum State {

        NORMAL("", 0),
        SHIFT("shift", 0x739CC2),
        SHIELD("shield", 0xBE8339),
        ARMOR("armor", 0x5887A1),
        ANCHORED("anchored", 0x477B91),
        SINGULARITY("singularity", 0x894BCB),
        FRACTURED("", 0xE49742),
        CONVULSION("convulsion", 0xB04384),
        RESISTANCE("resistance", 0x4077A4),
        SCAR("scar", 0x967C40),
        BROOD("brood", 0x427E76),
        WHITE("white", 0x9BAABD),
        REVERSE("reverse", 0x705798);

        public final String key;
        public final int fill;

        State(String key, int fill) {
            this.key = key;
            this.fill = fill;
        }
    }

    private static final State[] STATES = State.values();
    public State condition = State.NORMAL;
    public int skill, secondary;
    public int dimension, kind, state, remaining, total, revivalTicks, entity = -1;
    /** Optional industrial objective, sampled for this visitor only. Y = -1 leaves the original packet unchanged. */
    public int targetX, targetY = -1, targetZ, holdPercent;
    public UUID player;
    public float health, maxHealth;
    public String site = "", code = "";
    public boolean valid;
    /** Client-only clock and floor; neither changes the authoritative network snapshot. */
    public transient float renderRevivalTicks = -1, minimumVisibleHealth;

    public boolean sane() {
        return player != null && kind >= 0
            && kind < CODES.length
            && condition != null
            && (skill == 0 || TechniqueSlots.book(kind, skill) > 0)
            && (secondary == 0 || TechniqueSlots.book(kind, secondary) > 0)
            && validObjective()
            && state >= 0
            && state <= 3
            && total >= 0
            && total <= 4096
            && remaining >= 0
            && remaining <= total
            && revivalTicks >= 0
            && revivalTicks <= 208
            && entity >= -1
            && Float.isFinite(health)
            && Float.isFinite(maxHealth)
            && health >= 0
            && maxHealth >= 0
            && maxHealth <= (kind == COURT ? BossVitality.COURT : BossVitality.CAUSAL_OBSERVER)
            && health <= maxHealth
            && site.matches("[A-Za-z0-9:_-]{0,192}")
            && CODES[kind].equals(code)
            && (kind == 0 ? site.isEmpty() && total == 0 && health == 0 && maxHealth == 0
                : !site.isEmpty() && maxHealth > 0)
            && (kind < CAUSAL_OBSERVER || entity >= 0 && (state == 1 || state == 2)
                && maxHealth == (kind == COURT ? BossVitality.COURT : BossVitality.CAUSAL_OBSERVER));
    }

    private boolean validObjective() {
        if (targetY == -1) return holdPercent == 0;
        if (state != 0 || targetY < 0
            || targetY > 255
            || Math.abs((long) targetX) > 30000000
            || Math.abs((long) targetZ) > 30000000) return false;
        if (kind == FOUNDRY && total == 3) return holdPercent == 0;
        return kind == HIVE && total == 2
            && holdPercent >= 0
            && holdPercent < 100
            && (remaining == 1 || holdPercent == 0);
    }

    @Override
    public void fromBytes(ByteBuf b) {
        valid = false;
        targetY = -1;
        targetX = targetZ = holdPercent = 0;
        if (b.readableBytes() < 51 || b.readableBytes() > 261) return;
        dimension = b.readInt();
        player = new UUID(b.readLong(), b.readLong());
        kind = b.readUnsignedByte();
        state = b.readUnsignedByte();
        remaining = b.readInt();
        total = b.readInt();
        revivalTicks = b.readInt();
        entity = b.readInt();
        health = b.readFloat();
        maxHealth = b.readFloat();
        int index = b.readUnsignedByte();
        // Wire IDs 10 and 11 were retired. Keep existing state and skill IDs intact.
        if (index >= 12) index -= 2;
        else if (index >= 10) index = State.NORMAL.ordinal();
        if (index >= STATES.length) return;
        condition = STATES[index];
        skill = b.readUnsignedByte();
        secondary = b.readUnsignedByte();
        int n = b.readUnsignedByte();
        if (n > 192 || b.readableBytes() < n + 1) return;
        byte[] text = new byte[n];
        b.readBytes(text);
        site = new String(text, StandardCharsets.US_ASCII);
        n = b.readUnsignedByte();
        if (n > 8 || b.readableBytes() != n && b.readableBytes() != n + 10) return;
        text = new byte[n];
        b.readBytes(text);
        code = new String(text, StandardCharsets.US_ASCII);
        if (b.isReadable()) {
            targetX = b.readInt();
            targetY = b.readUnsignedByte();
            targetZ = b.readInt();
            holdPercent = b.readUnsignedByte();
        }
        valid = sane();
    }

    @Override
    public void toBytes(ByteBuf b) {
        b.writeInt(dimension);
        b.writeLong(player.getMostSignificantBits());
        b.writeLong(player.getLeastSignificantBits());
        b.writeByte(kind);
        b.writeByte(state);
        b.writeInt(remaining);
        b.writeInt(total);
        b.writeInt(revivalTicks);
        b.writeInt(entity);
        b.writeFloat(health);
        b.writeFloat(maxHealth);
        int index = condition.ordinal();
        b.writeByte(index < 10 ? index : index + 2);
        b.writeByte(skill);
        b.writeByte(secondary);
        byte[] text = site.getBytes(StandardCharsets.US_ASCII);
        b.writeByte(text.length);
        b.writeBytes(text);
        text = code.getBytes(StandardCharsets.US_ASCII);
        b.writeByte(text.length);
        b.writeBytes(text);
        if (targetY >= 0) {
            b.writeInt(targetX);
            b.writeByte(targetY);
            b.writeInt(targetZ);
            b.writeByte(holdPercent);
        }
    }

    public float visibleHealth() {
        return state == 0 || state == 3 ? 0 : health;
    }

    public float visibleHealth(float partialTicks) {
        if (kind >= CAUSAL_OBSERVER || state != 1 || renderRevivalTicks < 0) return visibleHealth();
        float partial = Float.isFinite(partialTicks) ? Math.max(0, Math.min(1, partialTicks)) : 0;
        float age = Math.min(revivalDuration(), Math.min(revivalTicks + 10, renderRevivalTicks + partial));
        float predicted = 1 + (maxHealth - 1) * age / revivalDuration();
        minimumVisibleHealth = Math.min(maxHealth, Math.max(minimumVisibleHealth, predicted));
        return minimumVisibleHealth;
    }

    public int revivalDuration() {
        return kind == 1 ? 200 : 208;
    }

    /** Sentries are counted down. The pressure valves and samples are filled in as they are found. */
    public float sealProgress() {
        if (state != 0 || total == 0) return 0;
        return (kind == KING ? remaining : total - remaining + holdPercent * .01F) / total;
    }

    /** A cleared site releases its music, even while its last title fades. */
    public int score() {
        return state == 1 || state == 2 ? kind : 0;
    }

    boolean sameReading(SceneBossSignal other) {
        return other != null && kind == other.kind
            && state == other.state
            && entity == other.entity
            && site.equals(other.site)
            && code.equals(other.code)
            && condition == other.condition
            && skill == other.skill
            && secondary == other.secondary
            && health == other.health
            && maxHealth == other.maxHealth
            && revivalTicks == other.revivalTicks
            && remaining == other.remaining
            && total == other.total
            && targetX == other.targetX
            && targetY == other.targetY
            && targetZ == other.targetZ
            && holdPercent == other.holdPercent;
    }

    public int layers() {
        return BossVitality.layers(visibleHealth(), BossVitality.LAYER);
    }

    public int layers(float partialTicks) {
        return BossVitality.layers(visibleHealth(partialTicks), BossVitality.LAYER);
    }

    public float segment() {
        return BossVitality.segment(visibleHealth(), BossVitality.LAYER);
    }

    public float segment(float partialTicks) {
        return BossVitality.segment(visibleHealth(partialTicks), BossVitality.LAYER);
    }
}
