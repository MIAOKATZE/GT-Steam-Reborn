// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class CombatClockTest {

    @Test
    void aHundredTickDeathHasFiveEdgesAndLateTrackingReadsTheSameAge() {
        for (long start : new long[] { 0, 524280, Integer.MAX_VALUE, 1L << 39 }) {
            int stamp = 0, edges = 0;
            for (int age = 1; age <= 100; age++) {
                long now = start + age;
                int next = EntityEncounterBase.corpseStamp(stamp, now, age);
                if (next != stamp) edges++;
                stamp = next;
                assertEquals(age, EntityEncounterBase.readClock(stamp, now));
                assertEquals(next, EntityEncounterBase.corpseStamp(next, now, age));
                int reload = EntityEncounterBase.corpseStamp(0, now + 140, age);
                assertEquals(age, EntityEncounterBase.readClock(reload, now + 140));
            }
            assertEquals(5, edges);
            assertEquals(0, EntityEncounterBase.corpseStamp(stamp, start + 101, 0));
            int jump = EntityEncounterBase.corpseStamp(stamp, start + 104, 17);
            assertEquals(17, EntityEncounterBase.readClock(jump, start + 104));
        }
    }

    @Test
    void aWorldTimeCorrectionCannotReplayTheSlamOrPreventANewCast() {
        for (long start : new long[] { 0, 5327, 524280, Integer.MAX_VALUE, 1L << 39 }) {
            int stamp = EntityEncounterBase.encodeClock(start, 60);
            int age = 60;
            for (int delta : new int[] { 0, 7, 4, -2, 11, 20, 13, 19, 22 }) {
                int next = EntityEncounterBase.advanceClock(stamp, age, stamp, start + delta);
                assertEquals(Math.max(age, Math.min(80, 60 + delta)), next);
                age = next;
            }
            assertEquals(80, age);
            assertEquals(0, EntityEncounterBase.advanceClock(stamp, age, 0, start + 23));
            int restart = EntityEncounterBase.encodeClock(start + 23, 0);
            assertEquals(1, EntityEncounterBase.advanceClock(stamp, age, restart, start + 24));
        }
    }

    @Test
    void checkpointsInterpolateOnlyUntilNextSecondEvenAcrossWraparound() {
        for (long at : new long[] { 0, 1, 524279, 524288, 16777213, Integer.MAX_VALUE, 1L << 39 }) {
            for (int age = 0; age <= 4095; age++) {
                int stamp = EntityEncounterBase.encodeClock(at, age);
                assertTrue(stamp < 0);
                for (int ahead : new int[] { -100, -1, 0, 1, 6, 19, 20, 21, 1024 }) {
                    int expected = age + Math.max(0, Math.min(20, ahead));
                    assertEquals(expected, EntityEncounterBase.readClock(stamp, at + ahead));
                }
            }
        }
    }

    @Test
    void onlyARealReflectionMayCarryIdentityAndTruncationNeverReusesThePreviousVictim() {
        CombatEffects.Signal pulse = new CombatEffects.Signal();
        pulse.player = new UUID(2, 3);
        pulse.source = new UUID(3, 4);
        pulse.entity = 7;
        pulse.skill = ObserverClock.BLADE;
        pulse.palette = 3;
        pulse.sequence = 32;
        pulse.duration = ObserverClock.WOUND;
        pulse.geometry = new CombatGeometry(CombatGeometry.POINT, 1, 4, 1, 1, 1, 2, 0);
        pulse.target = 42;
        pulse.victim = pulse.player;
        CombatEffects.Signal read = new CombatEffects.Signal();
        ByteBuf wire = Unpooled.buffer(128, 128);
        try {
            pulse.toBytes(wire);
            assertEquals(127, wire.readableBytes());
            read.fromBytes(wire.duplicate());
            assertTrue(read.valid);
            assertEquals(pulse.victim, read.victim);
            assertEquals(pulse.target, read.target);
            for (int length = 0; length < 127; length++) {
                read.fromBytes(wire.slice(0, length));
                assertEquals(length == 105 || length == 107, read.valid);
                assertNull(read.victim);
                assertEquals(-1, read.target);
            }
            for (int offset : new int[] { 12, 15, 105, 106 }) {
                int before = wire.getUnsignedByte(offset);
                wire.setByte(offset, offset == 106 ? 1 : 2);
                read.fromBytes(wire.duplicate());
                assertFalse(read.valid);
                wire.setByte(offset, before);
            }
            wire.setInt(107, pulse.entity);
            read.fromBytes(wire.duplicate());
            assertFalse(read.valid);
            pulse.direction = 1;
            pulse.victim = null;
            pulse.toBytes(wire.clear());
            assertEquals(107, wire.readableBytes());
            read.fromBytes(wire.duplicate());
            assertTrue(read.valid);
            assertNull(read.victim);
            assertEquals(1, read.direction);
        } finally {
            wire.release();
        }
    }
}
