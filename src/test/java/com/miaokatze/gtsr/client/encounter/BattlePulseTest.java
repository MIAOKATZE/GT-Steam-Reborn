// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalCrush;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalSilence;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;

class BattlePulseTest {

    private final BattlePulse pulse = new BattlePulse();
    private final SceneBossSignal scene = new SceneBossSignal();

    private void begin() {
        scene.state = 2;
        scene.maxHealth = scene.health = 50000;
        pulse.begin(scene);
    }

    @Test
    void hiveRepliesDrawInThenResolveOnceWithoutPulsingThroughMissingVoices() {
        begin();
        for (int i = 0; i < 40; i++) pulse.tick(scene);
        pulse.hive(10, 1, 1, -4);
        pulse.tick(scene);
        float first = pulse.widen(.85F);
        assertTrue(first < 0 && pulse.roll(.85F) < 0);
        for (int i = 0; i < 24; i++) pulse.tick(scene);
        assertFalse(pulse.moving());
        pulse.hive(10, 5, 1, 4);
        pulse.tick(scene);
        assertTrue(pulse.widen(.85F) < first && pulse.roll(.85F) > 0);
        pulse.hive(10, 6, 1, -4);
        pulse.tick(scene);
        assertTrue(pulse.widen(.85F) > 2.5F);
        assertEquals(0, pulse.roll(.85F));
        for (int i = 0; i < 12; i++) pulse.tick(scene);
        pulse.hive(10, 7, 1, 1);
        pulse.hive(6, 0, 0, 1);
        pulse.tick(scene);
        assertFalse(pulse.moving());
    }

    @Test
    void silkUsesStrongerWallOnlyAndWingsBankFromTheirActualSide() {
        begin();
        for (int i = 0; i < 40; i++) pulse.tick(scene);
        pulse.hive(9, 2, .1, 5);
        pulse.hive(9, 2, 1, -5);
        pulse.hive(9, 2, .1, 5);
        pulse.tick(scene);
        assertEquals(0, pulse.lift(.85F));
        assertTrue(pulse.roll(.85F) < 0 && pulse.widen(.85F) < 0);
        pulse.hive(6, 0, 1, 4);
        pulse.tick(scene);
        float left = pulse.roll(.85F);
        pulse.hive(6, 1, 1, -4);
        pulse.tick(scene);
        assertEquals(-left, pulse.roll(.85F));
        assertTrue(left > 1.2F);
    }

    @Test
    void eachFootprintResolvesBeforeTheNextAndGazeDoesNotBank() {
        begin();
        for (int i = 0; i < 40; i++) pulse.tick(scene);
        float last = 0;
        for (int step = 0; step < 5; step++) {
            pulse.eye(7, step, 1, 8);
            pulse.tick(scene);
            assertTrue(pulse.widen(.85F) < last);
            last = pulse.widen(.85F);
            for (int t = 1; t < 12; t++) pulse.tick(scene);
            assertFalse(pulse.moving());
        }
        pulse.eye(6, 1, 1, 10);
        pulse.tick(scene);
        assertTrue(pulse.widen(.85F) < 0);
        assertEquals(0, pulse.roll(.85F));
        assertEquals(0, pulse.lift(.85F));
        pulse.eye(8, 4, 1, 8);
        pulse.tick(scene);
        assertTrue(pulse.widen(.85F) > 2);
    }

    @Test
    void courtSwingsOverAPlaneButBothFinalBladesShareOneUprightSeal() {
        begin();
        for (int i = 0; i < 40; i++) pulse.tick(scene);
        pulse.court(4, 0, 1, -3.125);
        pulse.tick(scene);
        assertTrue(pulse.roll(.85F) < -.3F);
        assertEquals(0, pulse.lift(.85F));
        for (int i = 0; i < 8; i++) pulse.tick(scene);
        assertEquals(0, pulse.impact(0));
        pulse.court(8, 2, .08, -3.125);
        pulse.court(8, 3, 1, 3.125);
        pulse.court(8, 2, .08, -3.125);
        pulse.tick(scene);
        assertEquals(.086F, pulse.lift(.85F), .001F);
        assertEquals(0, pulse.roll(.85F));
        assertEquals(2.32F, pulse.widen(.8F), .001F);
        for (int i = 0; i < 8; i++) pulse.tick(scene);
        pulse.court(8, 4, 1, 1);
        pulse.tick(scene);
        assertEquals(0, pulse.impact(.8F));
    }

    @Test
    void pressureFrontDoesNotShakeUnreachedPaving() {
        CombatGeometry swept = new CombatGeometry(CombatGeometry.LINE, 10, 32, 0, 10, 6, 2, 0);
        assertEquals(0, BattlePulse.pass(swept, 10, 32, 6.01));
        assertEquals(0, BattlePulse.pass(swept, 10, 32, -.01));
        assertEquals(0, BattlePulse.pass(swept, 10, 37, 6));
        assertEquals(1, BattlePulse.pass(swept, 12, 32, 6));
        assertEquals(.25, BattlePulse.pass(swept, 7, 32, 5));
        assertEquals(0, BattlePulse.pass(swept, 14, 32, 6));
    }

    @Test
    void pairedDiesAreOneStrokeAndTheHammerCarriesMoreVerticalWeight() {
        begin();
        for (int i = 0; i < 40; i++) pulse.tick(scene);
        pulse.foundry(1, 0, 1, 0);
        pulse.tick(scene);
        double hammer = pulse.lift(.85F);
        assertTrue(hammer > .14);
        pulse.foundry(6, 0, .32, 1);
        pulse.foundry(6, 0, .9, -3);
        pulse.foundry(6, 0, .68, 2);
        pulse.queue(1, 90);
        pulse.tick(scene);
        assertTrue(pulse.widen(.85F) < 0);
        assertTrue(pulse.lift(.85F) < hammer / 4);
        assertTrue(pulse.roll(.85F) < 0);
        for (int i = 0; i < 9; i++) pulse.tick(scene);
        assertEquals(0, pulse.widen(.5F));
        assertEquals(0, pulse.lift(.5F));
        assertEquals(0, pulse.roll(.5F));
    }

    @Test
    void strengthIsBoundedAndAimDoesNotMovePlayer() {
        for (int i = -10; i <= 120; i++) {
            float full = BattlePulse.strength(i, 0);
            assertTrue(full >= 0 && full <= 1);
            assertEquals(full * .12F, BattlePulse.strength(i, 1), .00001F);
            assertEquals(full, BattlePulse.strength(i, -3));
        }
        assertEquals(0, BattlePulse.strength(0, .2F));
    }

    @Test
    void zoomSuppressesBothCameraAxesWithoutHidingTheCue() {
        assertEquals(.8F, BattlePulse.lens(80, 0, 70, 70), 1e-6F);
        assertEquals(0, BattlePulse.lens(80, 1, 70, 70));
        assertTrue(BattlePulse.strength(80, 1) > 0);
        assertEquals(0, BattlePulse.lens(80, 0, 45, 70));
        assertEquals(0, BattlePulse.lens(80, 0, 32, 32));
        assertEquals(0, BattlePulse.lens(0, 0, 70, 70));
        float previous = 1;
        for (int i = 0; i <= 100; i++) {
            float scale = BattlePulse.lens(100, i / 100F, 70, 70);
            assertTrue(scale >= 0 && scale <= previous);
            previous = scale;
        }
    }

    @Test
    void crushHandFloorAndVictimShareBothContactTicks() {
        for (int beat = 0; beat < 2; beat++) {
            int contact = beat == 0 ? 30 : 58, duration = beat == 0 ? 30 : 28;
            int sequence = 320 + 4 * beat;
            assertEquals(contact, RoyalCrush.contact(beat));
            assertEquals(contact + 14, RoyalCrush.end(beat + 1));
            for (int t = -8; t <= 74; t++) {
                assertEquals(
                    Math.max(0, Math.min(duration, contact - t)),
                    RoyalCrush.remaining(sequence, true, duration, t));
                assertEquals(Math.max(0, Math.min(12, contact + 12 - t)), RoyalCrush.remaining(sequence, false, 12, t));
            }
            CrushFeedback body = new CrushFeedback();
            float last = 0;
            for (int t = 0; t <= RoyalCrush.LOAD; t++) {
                int until = RoyalCrush.LOAD - t;
                assertFalse(body.release(until, until > 0));
                assertEquals(last, body.sample(0), 1e-6);
                last = body.sample(1);
                assertEquals(RoyalCrush.pressure(t), last, 1e-6);
            }
            assertEquals(1, last);
            for (int i = 0; i < 6; i++) {
                body.release(28 - i, false);
                assertTrue(body.sample(.5F) <= last);
                last = body.sample(1);
            }
            assertEquals(0, last);
            assertTrue(body.release(21, false));
        }
        double previous = 0;
        for (int frame = -10; frame <= 210; frame++) {
            double compression = RoyalCrush.pressure(frame / 10D);
            assertTrue(compression >= previous && compression <= 1);
            previous = compression;
        }
        assertEquals(.60, RoyalCrush.pressure(9), 1e-8);
        assertEquals(.69, RoyalCrush.pressure(13), 1e-8);
        assertEquals(1, RoyalCrush.pressure(16));
    }

    @Test
    void repeatedContactTickDoesNotHoldTheViewDown() {
        CrushFeedback body = new CrushFeedback();
        for (int i = RoyalCrush.LOAD; i >= 0; i--) body.release(i, true);
        assertEquals(1, body.sample(1));
        for (int i = 0; i < 6; i++) body.release(0, true);
        assertEquals(0, body.sample(1));
    }

    @Test
    void steppingOutJustBeforeContactNeverPullsTheViewDownAgain() {
        for (int escape = 1; escape < RoyalCrush.LOAD; escape++) {
            CrushFeedback body = new CrushFeedback();
            for (int i = RoyalCrush.LOAD; i > escape; i--) body.release(i, true);
            for (int i = escape; i >= -6; i--) {
                body.release(i, false);
                assertTrue(body.sample(1) <= body.sample(0));
            }
            assertEquals(0, body.sample(1));
        }
    }

    @Test
    void crushKeepsOtherZoomAndReleasesWithoutAnotherHurtTilt() {
        for (double speed : new double[] { 0, .05, .1, .13, .4 }) {
            double slow = speed * .625;
            double vanilla = (1 + slow / .1) / 2;
            for (double zoom : new double[] { .4, .76, 1, 1.1 }) assertEquals(
                zoom * (1 + speed / .1) / 2,
                zoom * vanilla * CrushFeedback.opticalCorrection(slow, .1, .625),
                1e-6);
        }
        assertEquals(1, CrushFeedback.opticalCorrection(.1, 0, .625));
        for (int beat = 0; beat < 2; beat++) {
            begin();
            pulse.queue(.94, 1);
            pulse.crush(1, beat == 1);
            pulse.tick(scene);
            float strike = pulse.lift(.85F);
            assertEquals(.107F * (beat == 0 ? .88F : 1), strike, 1e-6F);
            pulse.queue(1, -1);
            pulse.tick(scene);
            assertEquals(0, pulse.roll(.5F), 1e-6F);
            pulse.tick(scene);
            assertEquals(-.26F * strike, pulse.lift(.85F), 1e-6F);
        }
    }

    @Test
    void delayedServerTicksKeepBothWarningsAndFallingBoardsOnTheWristClock() {
        for (int cycle = 0; cycle < 2; cycle++) {
            int grab = cycle == 0 ? 22 : 70;
            int sequence = 96 + cycle * 8;
            int windup = cycle == 0 ? 22 : 16;
            int sampled = 0;
            int previous = windup;
            for (int local = 0; local <= 360; local++) {
                int cast = local / 3;
                int warning = RoyalGravity.remaining(sequence, true, windup, cast);
                if (previous > 8 && warning <= 8) sampled++;
                previous = warning;
                assertEquals(Math.max(0, Math.min(windup, grab - cast)), warning);
                assertEquals(
                    Math.max(0, Math.min(37, grab + 37 - cast)),
                    RoyalGravity.remaining(sequence, false, 37, cast));
                assertEquals(
                    Math.max(0, Math.min(12, grab + 44 - cast)),
                    RoyalGravity.remaining(sequence + 4, false, 12, cast));
            }
            assertEquals(1, sampled);
        }
    }

    @Test
    void riseAndRollHoldStillThenAccelerateToContact() {
        for (int i = 0; i < 2; i++) {
            boolean second = i != 0;
            double peak = second ? 4.8 : 3.6;
            float sign = second ? -1 : 1;
            double last = 0, speed = 0;
            for (int frame = -8; frame <= 136; frame++) {
                double age = frame / 4D;
                double y = RoyalGravity.lift(age, second);
                float roll = sign * BattlePulse.inversion(age, second);
                assertTrue(y >= 0 && y <= peak && roll >= 0 && roll <= 180);
                if (age <= 0 || age >= 32) {
                    assertEquals(0, y, 0);
                    assertEquals(0, roll, 0);
                }
                if (age >= 10 && age <= 24) assertEquals(peak, y, 1e-8);
                if (age >= 12 && age <= 24) assertEquals(180, roll);
                if (age > 24 && age <= 32) {
                    assertTrue(last - y > speed);
                    speed = last - y;
                }
                if (age > 0 && age <= 10) assertTrue(y > last);
                last = y;
            }
        }
    }

    @Test
    void adjacentDamageDoesNotCancelOrRestartThePalmImpact() {
        begin();
        pulse.queue(.94, 1);
        pulse.tick(scene);
        pulse.throne(1, -3, 1);
        pulse.tick(scene);
        float strike = pulse.lift(.85F);
        assertEquals(.107F * .78F * .78F, strike, 1e-6F);
        pulse.queue(.94, 1);
        pulse.tick(scene);
        assertTrue(pulse.roll(.1F) < 0);
        pulse.tick(scene);
        assertEquals(-.26F * strike, pulse.lift(.85F), 1e-6F);
        for (int i = 0; i < 6; i++) pulse.tick(scene);
        pulse.queue(.94, 1);
        pulse.tick(scene);
        assertTrue(pulse.roll(.5F) > 0);
    }

    @Test
    void pullAndImpactApplyOppositeStrokesToTheSameDisk() {
        begin();
        int[] contacts = { 22, 54, 70, 102 };
        double[] force = { .67, .78, .89, 1 };
        int beat = 0;
        for (int tick = 0; tick <= RoyalGravity.END; tick++) {
            boolean contact = beat < contacts.length && tick == contacts[beat];
            if (contact) {
                assertEquals(tick, RoyalGravity.contact(beat));
                CombatGeometry disk = new CombatGeometry(
                    CombatGeometry.POINT,
                    12,
                    60,
                    -9,
                    0,
                    0,
                    beat < 2 ? 4.25 : 4.75,
                    0);
                pulse.queue(1, 1);
                pulse.throne(BattlePulse.proximity(disk, 12, 60, -9), -3, beat);
                pulse.throne(.5, 3, beat);
                pulse.queue(1, 1);
            }
            pulse.tick(scene);
            if (contact) {
                boolean pull = beat % 2 == 0;
                assertEquals(0, pulse.lift(0), 1e-7);
                assertEquals((pull ? -.045 : .107) * force[beat] * force[beat], pulse.lift(.85F), 1e-6);
                if (pull) assertEquals(0, pulse.roll(.85F));
                else assertTrue(pulse.roll(.85F) < 0);
                beat++;
            } else if (beat == 0 || tick - contacts[beat - 1] >= 7) {
                assertEquals(0, pulse.lift(0), 1e-7);
            }
        }
        assertEquals(4, beat);
    }

    @Test
    void simultaneousCutsAndMeteorHaveOneVerticalContactInEitherOrder() {
        for (boolean starFirst : new boolean[] { true, false }) {
            begin();
            if (starFirst) pulse.royal(EntitySilentKing.SKILL_CROWN, 0, 1, -1);
            pulse.royal(EntitySilentKing.SKILL_SEAL, 1, 1, 1);
            if (!starFirst) pulse.royal(EntitySilentKing.SKILL_CROWN, 0, 1, -1);
            pulse.queue(1, -1);
            pulse.tick(scene);
            assertEquals(.165F, pulse.lift(.85F), 1e-6F);
            assertEquals(0F, pulse.roll(.85F));
            pulse.queue(1, 1);
            pulse.tick(scene);
            assertEquals(0F, pulse.roll(.85F));
            for (int i = 0; i < 8; i++) pulse.tick(scene);
            assertEquals(0F, pulse.lift(0));
        }
    }

    @Test
    void eachRoyalStrokeUsesItsOwnAxisAndSettlesWithoutMovingTheAim() {
        for (int skill : new int[] { EntitySilentKing.SKILL_PULSE, EntitySilentKing.SKILL_SHOCK,
            EntitySilentKing.SKILL_SWEEP, EntitySilentKing.SKILL_SEAL, EntitySilentKing.SKILL_ORBIT,
            EntitySilentKing.SKILL_EDICT, EntitySilentKing.SKILL_VERDICT }) {
            for (int axis : new int[] { -1, 1 }) {
                begin();
                pulse.royal(skill, 0, 1, axis);
                pulse.royal(skill, 0, .2, -axis);
                pulse.tick(scene);
                boolean lateral = skill == EntitySilentKing.SKILL_EDICT || skill == EntitySilentKing.SKILL_ORBIT;
                float roll = pulse.roll(.85F);
                if (lateral || skill == EntitySilentKing.SKILL_SEAL || skill == EntitySilentKing.SKILL_SWEEP)
                    assertTrue(roll * axis > 0);
                else assertEquals(0F, roll);
                assertEquals(lateral, pulse.lift(.85F) == 0);
                for (int i = 0; i < 8; i++) pulse.tick(scene);
                assertEquals(0F, pulse.impact(.85F));
            }
        }
    }

    @Test
    void listeningAndRotatingMarksStayOnTheServerBeatEvenWhenJoiningLate() {
        for (int t = -2; t <= RoyalSilence.LISTEN + 1; t++) {
            assertEquals(1, RoyalSilence.hush(t) + RoyalSilence.hush(RoyalSilence.LISTEN - t), 1e-8);
            assertTrue(RoyalSilence.hush(t + 1) >= RoyalSilence.hush(t));
        }
        for (int beat = 0; beat < 4; beat++) {
            for (int part = 0; part < 4; part++) {
                int sequence = 64 + beat * 4 + part;
                assertEquals(beat % 2 == 0 ? 1 : -1, RoyalCue.aisle(sequence));
                assertEquals(-RoyalCue.aisle(sequence), RoyalCue.aisle(sequence + 32));
                if (beat > 1) continue;
                int hit = RoyalSilence.contact(beat);
                for (int t = hit - 12; t <= hit; t++) {
                    assertEquals(hit - t, RoyalSilence.remaining(sequence, true, 12, t));
                    assertEquals(12 - (hit - t), RoyalSilence.remaining(sequence, false, 12, hit + hit - t));
                }
            }
            for (int sign : new int[] { -1, 1 })
                assertEquals(.8, RoyalCue.firstAngle(.8 + sign * beat * Math.PI / 2, beat, sign < 0), 1e-10);
        }
    }

    @Test
    void ringsAndBeamsUseImpactFootprint() {
        CombatGeometry ring = new CombatGeometry(CombatGeometry.RING, 1, 60, 1, 0, 0, 32, 28);
        assertEquals(0, BattlePulse.proximity(ring, 1, 60, 1));
        assertEquals(1, BattlePulse.proximity(ring, 31, 60, 1));
        assertEquals(.5, BattlePulse.proximity(ring, 31, 63, 1));
        assertEquals(0, BattlePulse.proximity(ring, 31, 66, 1));
        CombatGeometry lane = new CombatGeometry(CombatGeometry.LINE, 1, 60, 1, 80, 1, 2, 0);
        assertEquals(1, BattlePulse.proximity(lane, 77, 60, 1));
        assertEquals(0, BattlePulse.proximity(lane, 96, 60, 1));
        assertEquals(0, BattlePulse.proximity(lane, 1, 60, 12));
        CombatGeometry cone = new CombatGeometry(CombatGeometry.CONE, 1, 60, 1, 2, 1, 20, 0);
        assertEquals(0, BattlePulse.proximity(cone, -4, 60, 1));
        assertEquals(1, BattlePulse.proximity(cone, 4, 60, 1));
    }

    @Test
    void overlappingAttacksChooseOneSideAndSettle() {
        begin();
        for (int i = 0; i < 100; i++) pulse.queue(.4, 1);
        pulse.queue(.9, -1);
        for (int i = 0; i < 40; i++) {
            pulse.tick(scene);
            if (i == 0) assertTrue(pulse.roll(.5F) < 0);
            for (int f = 0; f <= 20; f++) {
                float p = f / 20F;
                assertTrue(pulse.impact(p) <= .901F);
                assertTrue(Math.abs(pulse.lift(p)) <= .025F);
                assertTrue(Math.abs(pulse.roll(p)) <= .66F);
                assertTrue(pulse.widen(p) <= 3.781F);
            }
            if (i >= 8) assertEquals(0, pulse.impact(.5F));
        }
        assertFalse(pulse.moving());
        scene.health = 24000;
        pulse.tick(scene);
        assertTrue(pulse.broad(.5F) > 0);
        for (int i = 0; i < 20; i++) pulse.tick(scene);
        assertFalse(pulse.moving());
    }

    @Test
    void sustainedDamageCannotFreezeTrailOrLeakIntoNextFight() {
        begin();
        for (int i = 0; i < 33; i++) {
            scene.health -= 22;
            pulse.tick(scene);
            assertTrue(pulse.trail() >= scene.health);
            if (i < 4) assertEquals(50000, pulse.trail());
            if (i > 5) assertTrue(pulse.trail() < 50000);
        }
        for (int i = 0; i < 100; i++) pulse.tick(scene);
        assertEquals(scene.health, pulse.trail());
        pulse.queue(1, -1);
        scene.health = 1;
        pulse.begin(scene);
        pulse.tick(scene);
        assertEquals(1, pulse.trail());
        assertEquals(0, pulse.impact(.5F));
    }
}
