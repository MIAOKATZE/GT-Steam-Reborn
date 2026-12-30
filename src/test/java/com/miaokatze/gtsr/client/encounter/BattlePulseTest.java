// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;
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
    void hiveProtectionBreathesOnceAndSpawningAnArmyNeverShakesTheCamera() {
        begin();
        for (int i = 0; i < 40; i++) pulse.tick(scene);
        pulse.hive(10, 0, 1, -4);
        pulse.tick(scene);
        assertTrue(pulse.widen(.85F) < 0);
        assertEquals(0, pulse.lift(.85F));
        assertEquals(0, pulse.roll(.85F));
        for (int i = 0; i < 24; i++) pulse.tick(scene);
        assertFalse(pulse.moving());
        for (int id : new int[] { 1, 5, 7, 8, 11, 12, 13 })
            for (int beat = 0; beat < 5; beat++) pulse.hive(id, beat, 1, -4);
        pulse.hive(10, 1, 1, 4);
        pulse.hive(6, 0, 0, 1);
        pulse.tick(scene);
        assertFalse(pulse.moving());
        pulse.hive(14, 2, 1, -3);
        pulse.tick(scene);
        assertTrue(pulse.widen(.85F) > 1 && pulse.lift(.85F) > 0);
    }

    @Test
    void silkUsesStrongerWallOnlyAndWingsBankFromTheirActualSide() {
        begin();
        for (int i = 0; i < 40; i++) pulse.tick(scene);
        pulse.hive(9, 0, .1, 5);
        pulse.hive(9, 0, 1, -5);
        pulse.hive(9, 0, .1, 5);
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
    void observerReactsOnlyToRealWoundsAndKeepsGazeLevel() {
        begin();
        for (int i = 0; i < 40; i++) pulse.tick(scene);
        for (int id : new int[] { 2, 3, 9 }) pulse.eye(id, 0, 1, 8);
        pulse.tick(scene);
        assertFalse(pulse.moving());
        for (int id : new int[] { 4, 5, 7, 11 }) {
            pulse.eye(id, 0, 1, 0);
            pulse.tick(scene);
            assertTrue(pulse.impact(.85F) > 0);
            for (int t = 1; t < 12; t++) pulse.tick(scene);
            pulse.eye(id, 1, 1, 0);
            pulse.tick(scene);
            assertFalse(pulse.moving());
        }
        pulse.eye(8, 0, 1, 8);
        pulse.tick(scene);
        assertTrue(pulse.widen(.85F) < 0);
        assertEquals(0, pulse.roll(.85F));
        assertEquals(0, pulse.lift(.85F));
        // The paired raid samples halfway through a tick, including when a spectator has just returned.
        for (int tick = 0; tick < 12; tick++) {
            float delta = pulse.widen(.5F);
            assertTrue(delta >= -1.95F && delta <= 0);
            if (tick == 0) assertTrue(delta < 0);
            pulse.tick(scene);
        }
        assertEquals(0, pulse.widen(.5F));
    }

    @Test
    void courtSwingsOverAFoldButAllThreeFinalRiftsShareOneVerticalImpulse() {
        begin();
        for (int i = 0; i < 40; i++) pulse.tick(scene);
        pulse.court(4, 0, 1, -3.125);
        pulse.tick(scene);
        assertTrue(pulse.roll(.85F) < -.3F);
        assertEquals(0, pulse.lift(.85F));
        for (int i = 0; i < 8; i++) pulse.tick(scene);
        assertEquals(0, pulse.impact(0));
        pulse.court(10, 2, .08, -3.125);
        pulse.court(10, 3, 1, 3.125);
        pulse.court(10, 4, .08, -3.125);
        pulse.tick(scene);
        assertEquals(.086F, pulse.lift(.85F), .001F);
        assertEquals(0, pulse.roll(.85F));
        assertEquals(2.32F, pulse.widen(.8F), .001F);
        for (int i = 0; i < 8; i++) pulse.tick(scene);
        pulse.court(10, 5, 1, 1);
        pulse.court(5, 0, 1, 1);
        pulse.court(13, 0, 1, 1);
        pulse.tick(scene);
        assertEquals(0, pulse.impact(.8F));
    }

    @Test
    void courtChecksTheActualShapeAtTheFirstContactOnly() {
        CombatGeometry axis = new CombatGeometry(CombatGeometry.LINE, 10, 32, 0, 40, 0, 36, 0);
        assertEquals(-1, BattlePulse.courtZone(6, 0, 90, axis, 10, 32, 0));
        assertEquals(1, BattlePulse.courtZone(6, 0, 90, axis, 10, 32, -6));
        assertEquals(-1, BattlePulse.courtZone(15, 0, 64, axis, 10, 32, -6));
        assertEquals(1, BattlePulse.courtZone(15, 0, 64, axis, 10, 32, -14));
        assertEquals(-1, BattlePulse.courtZone(15, 0, 64, axis, 24, 32, -14));
        assertEquals(-1, BattlePulse.courtZone(15, 0, 82, axis, 21, 32, -14));
        assertEquals(-1, BattlePulse.courtZone(12, 0, 58, axis, 24, 32, -4));
        assertEquals(3, BattlePulse.courtZone(12, 0, 58, axis, 24, 32, -9));
        assertEquals(8, BattlePulse.courtZone(12, 5, 80, axis, 24, 32, -9));
        assertEquals(-1, BattlePulse.courtZone(4, 0, 58, axis, 31, 32, 0));
        assertEquals(0, BattlePulse.courtZone(4, 0, 58, axis, 12, 32, 0));
        assertEquals(4, BattlePulse.courtZone(8, 4, 118, axis, 24, 32, 0));
        assertEquals(-1, BattlePulse.courtZone(11, 0, 108, axis, 24, 32, 0));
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
        pulse.foundry(4, 0, .32, 1);
        pulse.foundry(4, 0, .9, -3);
        pulse.foundry(4, 0, .68, 2);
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
    void furnaceSupportsAreSilentAndOnlyTheMovingFaceKicks() {
        begin();
        for (int i = 0; i < 40; i++) pulse.tick(scene);
        pulse.foundry(3, 0, 1, 3);
        pulse.tick(scene);
        assertEquals(0, pulse.impact(.8F));
        for (int slot : new int[] { 1, 6, 7, 9, 10, 11 }) {
            int beats = slot == 6 || slot == 7 ? 3 : 2;
            for (int i = 0; i <= beats; i++) {
                pulse.foundry(slot, i, 1, 3);
                pulse.tick(scene);
                assertEquals(i < beats, Math.abs(pulse.widen(.8F)) > .01, slot + "/" + i);
                for (int t = 0; t < 10; t++) pulse.tick(scene);
            }
        }
        CombatGeometry origin = new CombatGeometry(CombatGeometry.LINE, 10, 32, 0, 11, 0, 0, 0);
        assertEquals(1, BattlePulse.tooling(6, 32, origin, 18, 32, 0));
        assertEquals(1, BattlePulse.tooling(6, 50, origin, 18, 32, 0));
        assertEquals(0, BattlePulse.tooling(6, 51, origin, 18, 32, 0));
        assertEquals(1, BattlePulse.tooling(6, 68, origin, 40, 32, 0));
        assertEquals(1, BattlePulse.tooling(9, 72, origin, 16, 32, 0));
        assertEquals(0, BattlePulse.tooling(9, 73, origin, 16, 32, 0));
        assertEquals(1, BattlePulse.tooling(9, 103, origin, 16, 32, 0));
        assertEquals(0, BattlePulse.tooling(4, 62, origin, 17.8, 32, 0));
        assertEquals(1, BattlePulse.tooling(4, 63, origin, 17.8, 32, 0));
        assertEquals(0, BattlePulse.tooling(8, 73, origin, 15.99, 32, 0));
        assertEquals(1, BattlePulse.tooling(8, 73, origin, 23, 32, 0));
        assertEquals(0, BattlePulse.tooling(10, 62, origin, 32.01, 32, 0));
        assertEquals(1, BattlePulse.tooling(10, 62, origin, 32, 32, 0));
        assertEquals(0, BattlePulse.tooling(10, 83, origin, 32, 32, 0));
        assertEquals(1, BattlePulse.tooling(10, 84, origin, 36, 32, 13));
        for (int t = 42; t < 116; t++) {
            boolean hot = t <= 59 || t >= 70 && t <= 87 || t >= 98;
            assertEquals(hot ? 1 : 0, BattlePulse.tooling(7, t, origin, 40, 32, 6));
        }
    }

    @Test
    void toolPressureArrivesFromTheTravellingHeadAndCancelsAtTheJawSeam() {
        CombatGeometry axis = new CombatGeometry(CombatGeometry.LINE, 4, 32, 8, 4, 9, 0, 0);
        for (int slot : new int[] { 5, 8 }) {
            assertEquals(-3.125, BattlePulse.toolBearing(slot, axis, 4, 20, 0), 1E-8);
            assertEquals(3.125, BattlePulse.toolBearing(slot, axis, 4, 20, Math.PI), 1E-8);
            assertEquals(0, BattlePulse.toolBearing(slot, axis, 4, 20, Math.PI / 2), 1E-8);
        }
        assertEquals(0, BattlePulse.toolBearing(4, axis, 4, 15.8, 0), 1E-8);
        assertEquals(-BattlePulse.toolBearing(4, axis, 5, 15.8, 0), BattlePulse.toolBearing(4, axis, 3, 15.8, 0), 1E-8);
        assertEquals(1, BattlePulse.tooling(4, 42, axis, 17.11, 32, 15.8));
        assertEquals(0, BattlePulse.tooling(4, 43, axis, 17.11, 32, 15.8));
        assertEquals(0, BattlePulse.tooling(4, 42, axis, 17.11, 37.01, 15.8));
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
    void crushBracesOnlyOverTheOneContactAndFullyReleases() {
        int contact = RoyalTechniques.impact(EntitySilentKing.SKILL_ECHO, 0);
        assertEquals(40, contact);
        assertEquals(1, RoyalTechniques.count(EntitySilentKing.SKILL_ECHO));
        float previous = 0;
        for (int i = 0; i <= 340; i++) {
            double age = i * .25;
            float brace = CrushFeedback.compression(age);
            if (age <= 32 || age >= 47) assertEquals(0, brace);
            if (age == contact) assertEquals(1, brace);
            assertTrue(age <= contact ? previous <= brace : previous >= brace);
            previous = brace;
        }
        begin();
        pulse.queue(.94, 1);
        pulse.crush(1);
        pulse.tick(scene);
        float strike = pulse.lift(.85F);
        assertEquals(.107F * .88F, strike, 1e-6F);
        pulse.queue(1, -1);
        pulse.tick(scene);
        assertEquals(0, pulse.roll(.5F), 1e-6F);
        pulse.tick(scene);
        assertEquals(-.26F * strike, pulse.lift(.85F), 1e-6F);
    }

    @Test
    void delayedServerTicksKeepTheWarningAndFallingBoardsOnTheWristClock() {
        int sampled = 0, previous = 40;
        for (int local = 0; local <= 480; local++) {
            int cast = local / 3;
            int warning = RoyalGravity.remaining(96, true, 40, cast);
            if (previous > 8 && warning <= 8) sampled++;
            previous = warning;
            assertEquals(Math.max(0, 40 - cast), warning);
            assertEquals(Math.max(0, Math.min(53, 93 - cast)), RoyalGravity.remaining(96, false, 53, cast));
            assertEquals(Math.max(0, Math.min(12, 100 - cast)), RoyalGravity.remaining(100, false, 12, cast));
        }
        assertEquals(1, sampled);
    }

    @Test
    void turnOnlyAtApexAndStayInvertedThroughTheEntireDescentAndImpact() {
        double last = 0, speed = 0;
        float turn = 0;
        for (int frame = -8; frame <= 300; frame++) {
            double age = frame / 4D;
            double y = RoyalGravity.lift(age);
            float roll = BattlePulse.inversion(age);
            assertTrue(y >= 0 && y <= 7.5 && roll >= 0 && roll <= 180);
            if (age <= 0 || age >= 48) assertEquals(0, y, 0);
            if (age <= 10 || age >= 65) assertEquals(0, roll, 0);
            if (age >= 10 && age <= 40) assertEquals(7.5, y, 1e-8);
            if (age > 10 && age <= 34) assertTrue(roll > turn);
            if (age >= 34 && age <= 51) assertEquals(180, roll);
            if (age > 51 && age <= 65) assertTrue(roll < turn);
            if (age > 40 && age <= 48) {
                assertTrue(last - y > speed);
                speed = last - y;
            }
            if (age > 0 && age <= 10) assertTrue(y > last);
            last = y;
            turn = roll;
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
        assertEquals(.107F, strike, 1e-6F);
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
        int[] contacts = { 40, 88 };
        double[] force = { .72, 1 };
        int beat = 0;
        for (int tick = 0; tick <= RoyalGravity.END; tick++) {
            boolean contact = beat < contacts.length && tick == contacts[beat];
            if (contact) {
                assertEquals(tick, RoyalGravity.contact(beat));
                CombatGeometry disk = new CombatGeometry(CombatGeometry.POINT, 12, 60, -9, 0, 0, 4.25, 0);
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
        assertEquals(2, beat);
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
    void theShellPullsUpBeforeItsSingleImpact() {
        begin();
        pulse.royal(EntitySilentKing.SKILL_VERDICT, 3, 1, 0);
        pulse.tick(scene);
        assertTrue(pulse.lift(.85F) < 0);
        for (int i = 0; i < 8; i++) pulse.tick(scene);
        pulse.royal(EntitySilentKing.SKILL_VERDICT, 4, 1, 0);
        pulse.tick(scene);
        assertEquals(.14F, pulse.lift(.85F), 1e-6);
    }

    @Test
    void eachRoyalStrokeUsesItsOwnAxisAndSettlesWithoutMovingTheAim() {
        for (int skill : new int[] { EntitySilentKing.SKILL_PULSE, EntitySilentKing.SKILL_SHOCK,
            EntitySilentKing.SKILL_SWEEP, EntitySilentKing.SKILL_SEAL, EntitySilentKing.SKILL_ORBIT,
            EntitySilentKing.SKILL_EDICT, EntitySilentKing.SKILL_VERDICT, EntitySilentKing.SKILL_WELL }) {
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
