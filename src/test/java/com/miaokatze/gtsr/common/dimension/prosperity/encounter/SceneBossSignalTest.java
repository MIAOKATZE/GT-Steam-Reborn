// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.UUID;

import net.minecraft.entity.DataWatcher;
import net.minecraft.util.AxisAlignedBB;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.client.encounter.SceneBossCache;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverCombat;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.TechniqueSlots;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal.State;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class SceneBossSignalTest {

    private static final UUID PLAYER = new UUID(23, -617);
    private static final String[] CODES = { "", "dc-10", "dc-08", "dc-02", "do-02", "do-01" };
    private static final int[] LAYERS = { 0, 240, 100, 160, 500, 999 };

    private static SceneBossSignal scene(int kind) {
        SceneBossSignal s = new SceneBossSignal();
        s.player = PLAYER;
        s.dimension = -42;
        if (kind == 0) return s;
        s.kind = kind;
        s.code = CODES[kind];
        s.site = "ruins:-4_9";
        s.entity = 57;
        s.state = 2;
        s.health = s.maxHealth = LAYERS[kind] * 1000;
        return s;
    }

    private static SceneBossSignal roundTrip(SceneBossSignal s) {
        ByteBuf wire = Unpooled.buffer();
        try {
            s.toBytes(wire);
            SceneBossSignal decoded = new SceneBossSignal();
            decoded.fromBytes(wire);
            assertTrue(decoded.valid, s.code);
            assertEquals(0, wire.readableBytes());
            assertEquals(s.player, decoded.player);
            assertEquals(s.dimension, decoded.dimension);
            assertTrue(s.sameReading(decoded));
            return decoded;
        } finally {
            wire.release();
        }
    }

    @Test
    void industrialObjectiveTravelsWithItsSceneAndOnlyWhileDormant() {
        for (int kind : new int[] { SceneBossSignal.FOUNDRY, SceneBossSignal.HIVE }) {
            SceneBossSignal s = scene(kind);
            s.state = 0;
            s.total = kind == SceneBossSignal.HIVE ? 2 : 3;
            s.remaining = 1;
            SceneBossSignal original = roundTrip(s);
            assertEquals(-1, original.targetY);
            s.targetX = -1264;
            s.targetY = 30;
            s.targetZ = 1281;
            assertFalse(original.sameReading(s));
            SceneBossSignal at = roundTrip(s);
            s.holdPercent = 50;
            assertFalse(at.sameReading(s));
            if (kind == SceneBossSignal.HIVE) {
                assertEquals(.75F, roundTrip(s).sealProgress());
                s.remaining = 2;
                assertFalse(s.sane());
            } else assertFalse(s.sane());
            s.holdPercent = 0;
            s.remaining = 0;
            assertEquals(s.targetY, roundTrip(s).targetY);
            assertEquals(1F, s.sealProgress());
            s.state = 1;
            assertFalse(s.sane());
        }
    }

    @Test
    void truncatedObjectiveCannotLeakCoordinatesIntoTheNextScene() {
        SceneBossSignal s = scene(SceneBossSignal.HIVE);
        s.state = 0;
        s.total = 2;
        s.remaining = 1;
        s.targetY = 42;
        s.holdPercent = 72;
        ByteBuf b = Unpooled.buffer();
        try {
            s.toBytes(b);
            SceneBossSignal decoded = new SceneBossSignal();
            for (int n = 1; n < 10; n++) {
                decoded.fromBytes(b.slice(0, b.readableBytes() - n));
                assertFalse(decoded.valid);
            }
            decoded.fromBytes(b);
            assertTrue(decoded.valid);
            scene(SceneBossSignal.KING).toBytes(b.clear());
            decoded.fromBytes(b);
            assertTrue(decoded.valid);
            assertEquals(-1, decoded.targetY);
            assertEquals(0, decoded.holdPercent);
        } finally {
            b.release();
        }
    }

    @Test
    void everyReservedNumberSurvivesItsOwnBossHeaderWithoutClamping() {
        for (int kind = 0; kind < CODES.length; kind++) {
            SceneBossSignal s = scene(kind);
            int capacity = TechniqueSlots.capacity(kind);
            s.skill = s.secondary = capacity;
            assertEquals(capacity, roundTrip(s).skill);
            s.secondary++;
            assertFalse(s.sane());
            s.secondary = 0;
            s.skill++;
            assertFalse(s.sane());
        }
    }

    @Test
    void fiveBossesKeepTheirLastLayerAtExactBoundaries() {
        for (int kind = 1; kind < CODES.length; kind++) {
            SceneBossSignal s = roundTrip(scene(kind));
            assertEquals(kind, s.score());
            assertEquals(LAYERS[kind], s.layers());
            assertEquals(1F, s.segment());
            s.health = 1001;
            s = roundTrip(s);
            assertEquals(2, s.layers());
            assertEquals(.001F, s.segment());
            s.health = 1000;
            s = roundTrip(s);
            assertEquals(1, s.layers());
            assertEquals(1F, s.segment());
            s.state = 1;
            assertEquals(kind, roundTrip(s).score());
            if (kind >= SceneBossSignal.CAUSAL_OBSERVER) continue;
            for (int inactive : new int[] { 0, 3 }) {
                s.state = inactive;
                SceneBossSignal hidden = roundTrip(s);
                assertEquals(0, hidden.score());
                assertEquals(0, hidden.layers());
                assertEquals(0F, hidden.segment());
            }
        }
    }

    @Test
    void statusAndEachCastIndependentlyInvalidateTheLastReading() {
        SceneBossSignal baseline = scene(SceneBossSignal.KING);
        SceneBossSignal s = roundTrip(baseline);
        for (State state : State.values()) {
            s.condition = state;
            assertEquals(state, roundTrip(s).condition);
            assertEquals(state == State.NORMAL, s.sameReading(baseline));
        }
        s.condition = State.NORMAL;
        s.skill = 8;
        assertFalse(roundTrip(s).sameReading(baseline));
        s.skill = 0;
        s.secondary = 3;
        assertFalse(roundTrip(s).sameReading(baseline));
        s.secondary = 0;
        s.health--;
        assertFalse(roundTrip(s).sameReading(baseline));
    }

    @Test
    void unusedKingSlotDoesNotAliasTheFourthPhase() {
        SceneBossSignal s = scene(SceneBossSignal.KING);
        s.skill = 11;
        assertFalse(s.sane());
        s.skill = 0;
        s.secondary = 11;
        assertFalse(s.sane());
    }

    @Test
    void oldCourtStatesLeaveTheCurrentCastVisible() {
        assertEquals(9, State.SCAR.ordinal());
        SceneBossSignal court = scene(SceneBossSignal.COURT);
        court.skill = 11;
        ByteBuf wire = Unpooled.buffer();
        try {
            court.toBytes(wire);
            for (int old : new int[] { 10, 11 }) {
                wire.setByte(46, old);
                SceneBossSignal decoded = new SceneBossSignal();
                decoded.fromBytes(wire.duplicate());
                assertTrue(decoded.valid);
                assertEquals(State.NORMAL, decoded.condition);
                assertEquals(court.skill, decoded.skill);
            }
        } finally {
            wire.release();
        }
    }

    @Test
    void trackedTitleAdvancesBetweenSiteSnapshotsAndClearsOnShift() throws Exception {
        EntitySilentKing king = allocate(EntitySilentKing.class);
        SceneBossSignal s = scene(SceneBossSignal.KING);
        s.health = 40_000;
        DataWatcher watcher = watch(king, s);
        SceneBossSignal before = roundTrip(s);
        for (int id = 1; id <= TechniqueSlots.capacity(SceneBossSignal.KING); id++) {
            if (!TechniqueSlots.playable(SceneBossSignal.KING, id)) continue;
            watcher.updateObject(25, id);
            assertEquals(0, before.skill);
            assertEquals(id, BossReadout.primary(BossReadout.tracked(before, king)));
            BossReadout.capture(s, king);
            assertFalse(s.sameReading(before));
            assertEquals(id, roundTrip(s).skill);
            watcher.updateObject(29, 60);
            BossReadout.capture(s, king);
            assertEquals(0, roundTrip(s).skill);
            assertEquals(0, BossReadout.primary(king));
            watcher.updateObject(29, 0);
        }
        king.setEntityId(s.entity + 1);
        assertNull(BossReadout.tracked(s, king));
        king.setEntityId(s.entity);
        watcher.updateObject(21, s.site + "-neighbor");
        assertNull(BossReadout.tracked(s, king));
    }

    @Test
    void nearbyAndRemotePlayersSeeTheSameTelegraphPriority() throws Exception {
        EntitySilentKing king = allocate(EntitySilentKing.class);
        SceneBossSignal royal = scene(SceneBossSignal.KING);
        DataWatcher crown = watch(king, royal);
        crown.updateObject(16, 2);
        crown.updateObject(25, EntitySilentKing.SKILL_ECHO);
        BossReadout.capture(royal, king);
        SceneBossSignal remote = roundTrip(royal);
        assertEquals(State.SHIELD, remote.condition);
        assertEquals(EntitySilentKing.SKILL_ECHO, remote.skill);
        assertEquals(0, remote.secondary);
        crown.updateObject(25, EntitySilentKing.SKILL_CROWN);
        BossReadout.capture(royal, king);
        assertEquals(EntitySilentKing.SKILL_CROWN, roundTrip(royal).skill);
        assertEquals(0, royal.secondary);
        crown.updateObject(29, 1);
        SceneBossSignal shift = scene(SceneBossSignal.KING);
        BossReadout.capture(shift, king);
        assertEquals(State.SHIFT, shift.condition);
        assertEquals(0, shift.skill);
        assertEquals(0, shift.secondary);
        SceneBossSignal elsewhere = scene(SceneBossSignal.KING);
        elsewhere.site = "ruins:17_6";
        BossReadout.capture(elsewhere, king);
        assertEquals(State.NORMAL, elsewhere.condition);

        EntityOldEcho echo = allocate(EntityOldEcho.class);
        set(echo, "boundingBox", AxisAlignedBB.getBoundingBox(0, 0, 0, 0, 0, 0));
        set(echo, "firstUpdate", true);
        SceneBossSignal court = scene(SceneBossSignal.COURT);
        court.site = "court:fixture";
        DataWatcher strike = watch(echo, court);
        strike.updateObject(25, EchoKind.DO01.ordinal());
        strike.updateObject(26, 11);
        strike.updateObject(16, 8 | 16); // Retired watcher flags cannot override the current cast.
        BossReadout.capture(court, echo);
        assertEquals(State.NORMAL, BossReadout.state(echo));
        assertEquals(BossReadout.state(echo), roundTrip(court).condition);
        assertEquals(11, court.skill);
        SceneBossSignal wrongBoss = scene(SceneBossSignal.CAUSAL_OBSERVER);
        wrongBoss.site = court.site;
        BossReadout.capture(wrongBoss, echo);
        assertEquals(State.NORMAL, wrongBoss.condition);
        assertEquals(0, wrongBoss.skill);
    }

    @Test
    void detachedSkillCannotEnableClientCullingOverridesBeforeWorldAttachment() throws Exception {
        EntityOldEcho echo = allocate(EntityOldEcho.class);
        set(echo, "boundingBox", AxisAlignedBB.getBoundingBox(0, 0, 0, 0, 0, 0));
        set(echo, "firstUpdate", true);
        DataWatcher metadata = watch(echo, scene(SceneBossSignal.CAUSAL_OBSERVER));
        metadata.updateObject(25, EchoKind.DO02.ordinal());
        assertTrue(echo.isApparition());
        assertTrue(echo.ignoreFrustumCheck);
        metadata.updateObject(21, ObserverCombat.PREFIX + "fixture");
        assertTrue(echo.isObserverBattle());
        metadata.updateObject(26, 10);
        metadata.updateObject(27, 60);
        assertNull(echo.worldObj);
        assertFalse(echo.ignoreFrustumCheck);
        metadata.updateObject(25, EchoKind.DO01.ordinal());
        assertTrue(echo.ignoreFrustumCheck);
    }

    private static DataWatcher watch(EntityEncounterBase boss, SceneBossSignal s) throws Exception {
        DataWatcher watcher = new DataWatcher(boss);
        set(boss, "dataWatcher", watcher);
        boss.entityInit();
        boss.setEntityId(s.entity);
        watcher.updateObject(21, s.site);
        return watcher;
    }

    @Test
    void rejectTruncationTrailingBytesImpossibleLengthsAndInvalidValues() {
        SceneBossSignal s = scene(SceneBossSignal.HIVE);
        s.site = String.join("", Collections.nCopies(192, "a"));
        s.remaining = s.total = 4096;
        s.skill = s.secondary = TechniqueSlots.capacity(s.kind);
        s.revivalTicks = 208;
        SceneBossSignal decoded = roundTrip(s);
        ByteBuf wire = Unpooled.buffer();
        try {
            s.toBytes(wire);
            int size = wire.readableBytes();
            for (int n = 0; n < size; n++) {
                decoded.fromBytes(wire.slice(0, n));
                assertFalse(decoded.valid, "truncated at " + n);
            }
            wire.writeZero(252 - size);
            for (int n = size + 1; n <= 252; n++) {
                decoded.fromBytes(wire.slice(0, n));
                assertFalse(decoded.valid, "padded to " + n);
            }
            // Fixed header ends with condition, primary, secondary and the unsigned site length.
            int codeLength = size - s.code.length() - 1;
            for (int offset : new int[] { 20, 21, 46, 47, 48, 49, 50, codeLength }) {
                int saved = wire.getUnsignedByte(offset);
                wire.setByte(offset, 255);
                decoded.fromBytes(wire.slice(0, size));
                assertFalse(decoded.valid, "invalid byte at " + offset);
                wire.setByte(offset, saved);
            }
            for (float hp : new float[] { -1, Float.NaN, Float.POSITIVE_INFINITY, s.maxHealth + 1 }) {
                wire.setFloat(38, hp);
                decoded.fromBytes(wire.slice(0, size));
                assertFalse(decoded.valid, "health " + hp);
            }
        } finally {
            wire.release();
        }
    }

    @Test
    void finalBossesRequireLiveIdentityAndUseServerHealthEvenDuringAwakening() {
        for (int kind : new int[] { SceneBossSignal.CAUSAL_OBSERVER, SceneBossSignal.COURT }) {
            SceneBossSignal s = scene(kind);
            s.state = 1;
            s.health = 8732;
            SceneBossCache cache = new SceneBossCache();
            Object world = new Object();
            cache.receive(world, s.dimension, PLAYER, roundTrip(s));
            cache.tick(world);
            assertEquals(
                s.health,
                cache.get(world)
                    .visibleHealth(.5F));
            s.maxHealth--;
            assertFalse(s.sane());
            s.maxHealth++;
            s.entity = -1;
            assertFalse(s.sane());
            s.entity = 1;
            s.state = 3;
            assertFalse(s.sane());
        }
    }

    @Test
    void revivalPredictionIsBoundedAndNeverLeaksIntoTheNextBody() {
        for (int kind = 1; kind <= SceneBossSignal.FOUNDRY; kind++) {
            SceneBossSignal s = scene(kind);
            s.state = 1;
            s.health = 1;
            SceneBossCache cache = new SceneBossCache();
            Object world = new Object();
            cache.receive(world, s.dimension, PLAYER, roundTrip(s));
            for (int i = 0; i < 400; i++) cache.tick(world);
            SceneBossSignal predicted = cache.get(world);
            float cap = 1F + (s.maxHealth - 1F) * 10 / (kind == SceneBossSignal.KING ? 200 : 208);
            assertEquals(cap, predicted.visibleHealth(.5F));
            assertEquals(1F, predicted.visibleHealth());
            assertTrue(s.sameReading(predicted));
            cache.receive(world, s.dimension, PLAYER, roundTrip(s));
            assertEquals(
                cap,
                cache.get(world)
                    .visibleHealth(Float.NaN));
            s.entity++;
            cache.receive(world, s.dimension, PLAYER, roundTrip(s));
            assertEquals(
                1F,
                cache.get(world)
                    .visibleHealth(0F));
        }
    }

    @Test
    void dormantBarReadsTheSameCounterAsItsCaption() {
        for (int kind = SceneBossSignal.KING; kind <= SceneBossSignal.FOUNDRY; kind++) {
            SceneBossSignal s = scene(kind);
            s.state = 0;
            assertEquals(0F, roundTrip(s).sealProgress());
            s.total = kind == SceneBossSignal.KING ? 32 : kind == SceneBossSignal.FOUNDRY ? 3 : 2;
            for (s.remaining = s.total; s.remaining >= 0; s.remaining--) {
                SceneBossSignal received = roundTrip(s);
                int completed = s.total - s.remaining;
                assertEquals(
                    kind == SceneBossSignal.KING ? s.remaining : completed,
                    Math.round(received.sealProgress() * s.total));
                assertEquals(0, received.layers());
                assertEquals(0, received.score());
            }
        }
    }

    @Test
    void victoryIsBriefAndDoesNotRepeatOnHeartbeatsOrReentry() {
        for (int kind = SceneBossSignal.KING; kind <= SceneBossSignal.FOUNDRY; kind++) checkVictory(kind);
    }

    private static void checkVictory(int kind) {
        SceneBossCache cache = new SceneBossCache();
        Object world = new Object();
        SceneBossSignal boss = scene(kind);
        SceneBossSignal cleared = scene(kind);
        cleared.state = 3;
        cleared.entity = -1;
        cleared.health = 0;
        cache.receive(world, boss.dimension, PLAYER, roundTrip(cleared));
        assertFalse(cache.showVictory());
        cache.receive(world, boss.dimension, PLAYER, roundTrip(boss));
        cache.receive(world, boss.dimension, PLAYER, roundTrip(cleared));
        for (int tick = 0; tick < 60; tick++) {
            if (tick == 40) cache.receive(world, boss.dimension, PLAYER, roundTrip(cleared));
            assertTrue(cache.showVictory());
            cache.tick(world);
        }
        assertFalse(cache.showVictory());
        cache.receive(world, boss.dimension, PLAYER, roundTrip(cleared));
        assertFalse(cache.showVictory());
        assertEquals(3, cache.get(world).state);
        cache.receive(world, boss.dimension, PLAYER, roundTrip(boss));
        cache.receive(world, boss.dimension, PLAYER, roundTrip(cleared));
        cache.tick(new Object());
        assertFalse(cache.showVictory());
        cache.receive(world, boss.dimension, PLAYER, roundTrip(boss));
        cleared.site = "ruins:12_24";
        cache.receive(world, boss.dimension, PLAYER, roundTrip(cleared));
        assertFalse(cache.showVictory());
    }

    @Test
    void onlyTheCorrectRecipientCanClearTheHudAndReleaseTheScore() {
        SceneBossCache cache = new SceneBossCache();
        Object world = new Object();
        SceneBossSignal active = roundTrip(scene(SceneBossSignal.COURT));
        SceneBossSignal clear = roundTrip(scene(0));
        cache.receive(world, active.dimension, PLAYER, active);
        cache.receive(world, 0, PLAYER, clear);
        cache.receive(world, active.dimension, new UUID(0, 0), clear);
        cache.receive(world, active.dimension, PLAYER, scene(0));
        assertSame(active, cache.get(world));
        cache.receive(world, active.dimension, PLAYER, clear);
        assertNull(cache.get(world));
        cache.receive(world, active.dimension, PLAYER, active);
        cache.tick(new Object());
        assertNull(cache.get(world));
    }
}
