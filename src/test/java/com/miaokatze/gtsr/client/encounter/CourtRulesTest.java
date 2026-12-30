// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterDamage;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterDamage.Projectile;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.CourtSignal;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionNetwork;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Pure geometry, timeline and wire fixtures. No world, GL context or integrated client is required. */
class CourtRulesTest {

    @Test
    void weakPointMatchesTheUncappedProjectileAtEveryBoundary() {
        String[] key = { "court.any", "court.dart", "court.bow", "court.bolt" };
        Projectile[] allowed = { Projectile.NONE, Projectile.DART, Projectile.BOW, Projectile.BOLT };
        for (int hp = 100; hp > 0; --hp) {
            int phase = BossVitality.phase(hp, 100);
            int index = (100 - hp) / 25;
            assertEquals(key[index], EchoBossOverlay.courtWeaknessKey(phase));
            for (Projectile type : Projectile.values()) {
                boolean restricted = type != Projectile.NONE && index != 0 && type != allowed[index];
                assertEquals(restricted, EncounterDamage.courtRestricts(phase, type));
            }
        }
    }

    @Test
    void weakPointFitsBesideTheFrameOrBetweenPhaseAndLayers() {
        for (int width = 256; width <= 640; width++) {
            int x = (width - 256) / 2;
            for (int label : new int[] { 35, 48, 79, 110, 136 }) {
                int center = EchoBossOverlay.weaknessCenter(x, label);
                int half = (Math.min(110, label) + 1) / 2 + 4;
                if (center == x + 128) {
                    assertTrue(center - half >= x + 65 && center + half <= x + 190);
                    assertTrue(x < half * 2 + 8);
                } else {
                    assertTrue(center - half >= x + 260 && center + half <= width - 4);
                }
            }
        }
    }

    @Test
    void reflectedLightRunsFromPointToHiltOnlyOnRelease() {
        int dark = CourtBlades.facet(-1, 0);
        int tip = CourtBlades.facet(0, 0);
        assertTrue(tip > dark);
        assertEquals(dark, CourtBlades.facet(0, 3));
        assertTrue(CourtBlades.facet(1.3, 3) > CourtBlades.facet(1.3, 0));
        for (int i = 0; i < 5; i++) {
            assertEquals(dark, CourtBlades.facet(-.01, i));
            assertEquals(dark, CourtBlades.facet(3, i));
        }
    }

    @Test
    void localStrikeShowsItsFirstFrameEvenWhenTwoTicksPrecedeOneRender() {
        for (int i = 0; i < 90; ++i) {
            double first = i / 30.;
            assertEquals(0., CourtStasisView.strikeAge(first, first), 1e-6);
            assertEquals(1., CourtStasisView.strikeAge(first, first + 1), 1e-6);
            double previous = -1;
            for (double elapsed = first; elapsed < 9; elapsed += .05) {
                double age = CourtStasisView.strikeAge(first, elapsed);
                assertTrue(age >= previous && age <= elapsed + 1e-6);
                if (elapsed >= 7) assertEquals(elapsed, age, 1e-6);
                previous = age;
            }
        }
        assertEquals(3.1, CourtStasisView.strikeAge(3.1, 3.1), 1e-6);
    }

    @Test
    void frozenControlsDrainNewActionsButRememberHeldMovement() {
        GameSettings keys = new GameSettings();
        try {
            keys.keyBindForward.setKeyCode(-97);
            KeyBinding.resetKeyBindingArrayAndHash();
            KeyBinding.setKeyBindState(keys.keyBindRight.getKeyCode(), true);
            KeyBinding.onTick(keys.keyBindInventory.getKeyCode());
            for (KeyBinding key : new KeyBinding[] { keys.keyBindDrop, keys.keyBindsHotbar[1] }) {
                KeyBinding.setKeyBindState(key.getKeyCode(), true);
                KeyBinding.onTick(key.getKeyCode());
                KeyBinding.onTick(key.getKeyCode());
                CourtStasisView.flush(keys);
                assertFalse(key.getIsKeyPressed());
                assertFalse(key.isPressed());
            }
            assertTrue(keys.keyBindInventory.isPressed());
            assertTrue(keys.keyBindRight.getIsKeyPressed());

            // A mouse-bound direction can be released during the stop or held across the release edge.
            KeyBinding.setKeyBindState(-97, true);
            CourtStasisView.mouseButton(keys, 3, false);
            assertFalse(keys.keyBindForward.getIsKeyPressed());
            CourtStasisView.mouseButton(keys, 3, true);
            CourtStasisView.mouseButton(keys, 0, true);
            assertFalse(keys.keyBindAttack.getIsKeyPressed());
            CourtStasisView.flush(keys);
            assertTrue(keys.keyBindForward.getIsKeyPressed());
            assertFalse(keys.keyBindForward.isPressed());
        } finally {
            for (KeyBinding key : keys.keyBindings) key.setKeyCode(0);
            KeyBinding.resetKeyBindingArrayAndHash();
        }
    }

    @Test
    void lateStopNeedsTheLiveCastAndCannotPullBackAnEjectedPlayer() {
        CourtSignal cast = new CourtSignal();
        cast.source = UUID.randomUUID();
        cast.serial = 33;
        cast.x = 11;
        cast.y = 40;
        cast.z = 5;
        cast.radius = 36;
        CourtSignal.Subject target = new CourtSignal.Subject(9, UUID.randomUUID(), 19, 40, 5, 1.62f, 0, 0);
        assertEquals(107, CourtStasisView.heldAge(cast, cast.source, 33, 11, 107, false));
        assertEquals(-1, CourtStasisView.heldAge(cast, cast.source, 33, 11, 108, false));
        for (boolean active : new boolean[] { false, true }) {
            assertEquals(-1, CourtStasisView.heldAge(cast, cast.source, 33, 4, 58, active));
            assertEquals(-1, CourtStasisView.heldAge(cast, cast.source, 34, 11, 60, active));
            assertEquals(-1, CourtStasisView.heldAge(cast, UUID.randomUUID(), 33, 11, 60, active));
            assertEquals(-1, CourtStasisView.heldAge(cast, cast.source, 33, 0, 0, active));
        }
        assertFalse(CourtStasisView.displaced(cast, target, 19, 40, 5));
        assertFalse(CourtStasisView.displaced(cast, target, 47, 45, 5));
        assertTrue(CourtStasisView.displaced(cast, target, 48, 40, 5));
        assertTrue(CourtStasisView.displaced(cast, target, 19, 46, 5));
        assertTrue(CourtStasisView.displaced(cast, target, 512, 64, -128));
    }

    @Test
    void extrapolationCannotReleaseAnActiveLockOrStartALateOne() {
        CourtSignal cast = new CourtSignal();
        cast.source = UUID.randomUUID();
        cast.serial = 7;
        assertEquals(48, CourtStasisView.heldAge(cast, cast.source, 7, 11, 46, false));
        // Twenty client ticks can elapse before the next server checkpoint.
        for (int predicted = 100; predicted <= 120; predicted++) {
            int prior = CourtStasisView.heldAge(cast, cast.source, 7, 11, predicted, true);
            assertEquals(Math.min(107, predicted), prior);
            int late = CourtStasisView.heldAge(cast, cast.source, 7, 11, predicted, false);
            assertEquals(predicted < 108 ? predicted : -1, late);
        }
    }

    @Test
    void currentCrestIsTheOnlyDamagingPart() {
        assertEquals(58, CourtClock.zoneContact(4, 0));
        assertEquals(141, CourtClock.end(4));
        assertEquals(1, CourtClock.zones(4));
        for (int t = 0; t < 141; t++) {
            double center = 2 + 24.0 * (t - 58) / 34;
            boolean active = t >= 58 && t <= 92;
            for (int side : new int[] { -1, 1 }) {
                assertEquals(active, CourtClock.folded(t, center, 7 * side));
                assertFalse(CourtClock.folded(t, center, 7.001 * side));
                assertFalse(CourtClock.folded(t, center + 4.001 * side, 0));
            }
        }
        assertEquals(2, CourtClock.crease(58));
        assertEquals(26, CourtClock.crease(92));
        assertFalse(CourtClock.folded(92, 2, 0));
    }

    @Test
    void allEighteenBladesStopShortUntilTheSharedImpact() {
        for (int i = 0; i <= 1024; i++) {
            double t = 48 + 60.0 * i / 1024;
            assertEquals(0, CourtFront.flight(t));
        }
        assertEquals(-1, CourtFront.flight(47));
        assertEquals(1, CourtFront.flight(109));
        assertEquals(10, CourtClock.LIMIT);
        assertEquals(1200, CourtClock.COOLDOWN);
        assertEquals(168, CourtClock.end(11));
        assertEquals(108, CourtClock.contact(11, 0));
        assertEquals(1, CourtClock.count(11));
        for (int t = 0; t < 168; t++) assertEquals(t >= 48 && t < 108, CourtClock.stopped(t));
        for (int i = 0; i < 18; i++) {
            double gap = CourtBlades.distance(i, 75);
            if (i == CourtBlades.LEAD) assertEquals(.54, gap, 1.e-7);
            else assertTrue(gap >= 1 && gap < 1.7);
            double previous = Double.POSITIVE_INFINITY;
            for (double t = 48; t < 108; t += .25) {
                double value = CourtBlades.distance(i, t);
                assertTrue(value >= gap && value <= previous);
                if (t >= 75) assertEquals(gap, value);
                previous = value;
            }
            assertTrue(CourtBlades.distance(i, 108) < 0);
        }
    }

    @Test
    void centerPointStaysBelowTheBossBarThroughoutItsFlight() {
        // 70 degree vertical FOV, including an allowance for the status badge.
        double last = .54;
        for (double t = 66; t <= 74; t += .0625) {
            double slope = CourtBlades.tipSlope(t);
            assertTrue(slope > 0 && slope < last);
            last = slope;
        }
        assertTrue(last < .05);
        assertEquals(last, CourtBlades.tipSlope(107.99));
    }

    @Test
    void arrestLocksTheMovingSteelAndItsWakeOnTheSameSample() {
        int close = 0;
        for (int i = 0; i < 18; i++) {
            double stop = CourtBlades.distance(i, 74);
            if (stop < 1) close++;
            for (double t = 74; t < 108; t += .125) {
                assertEquals(74, CourtBlades.sampleTime(t));
                assertEquals(stop, CourtBlades.stroke(i, t, true));
                assertEquals(stop, CourtBlades.stroke(i, t, false));
            }
            assertTrue(CourtBlades.stroke(i, 108, true) < stop);
            assertEquals(CourtBlades.distance(i, 109), CourtBlades.stroke(i, 109, true));
        }
        assertEquals(1, close);
        assertEquals(108, CourtBlades.sampleTime(108));
        assertTrue(CourtBlades.stroke(CourtBlades.LEAD, 73.75, true) > .69);
    }

    @Test
    void snapshotIsBoundedAndRejectsTruncationAndNonFiniteCoordinates() {
        CourtSignal original = new CourtSignal();
        original.entity = 3;
        original.serial = 41;
        original.source = UUID.randomUUID();
        original.recipient = UUID.randomUUID();
        original.radius = 36;
        original.subjects = new CourtSignal.Subject[16];
        for (int i = 0; i < original.subjects.length; i++)
            original.subjects[i] = new CourtSignal.Subject(i + 5, UUID.randomUUID(), i, 42, -7, 1.62F, 90, -45);
        ByteBuf buf = Unpooled.buffer();
        original.toBytes(buf);
        assertEquals(978, buf.readableBytes());
        CourtSignal decoded = new CourtSignal();
        decoded.fromBytes(buf.duplicate());
        assertTrue(decoded.valid);
        assertEquals(original.recipient, decoded.recipient);
        assertEquals(original.source, decoded.source);
        assertEquals(original.subjects[15], decoded.subjects[15]);
        for (int n = 0; n < buf.readableBytes(); n++) {
            decoded.fromBytes(buf.slice(0, n));
            assertFalse(decoded.valid);
        }
        buf.setByte(81, 17);
        decoded.fromBytes(buf.duplicate());
        assertFalse(decoded.valid);
        buf.setByte(81, 16);
        buf.setDouble(102, Double.NaN);
        decoded.fromBytes(buf.duplicate());
        assertFalse(decoded.valid);
        buf.release();
    }

    @Test
    void tenthSealIsAnEdgeNeverAHeartbeat() {
        FictionNetwork.Sky edge = new FictionNetwork.Sky();
        edge.player = UUID.randomUUID();
        edge.phase = FictionNetwork.MARKS;
        edge.hits = 10;
        ByteBuf buf = Unpooled.buffer();
        edge.toBytes(buf);
        FictionNetwork.Sky decoded = new FictionNetwork.Sky();
        decoded.fromBytes(buf.duplicate());
        assertTrue(decoded.valid);
        buf.setByte(20, 3);
        decoded.fromBytes(buf.duplicate());
        assertFalse(decoded.valid);
        buf.setByte(29, 9);
        decoded.fromBytes(buf.duplicate());
        assertTrue(decoded.valid);
        buf.release();
    }
}
