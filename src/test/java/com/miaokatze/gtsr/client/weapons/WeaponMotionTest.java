// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;

import net.minecraft.util.Vec3;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponPose;

class WeaponMotionTest {

    @Test
    void handlingFollowsTheSameClockForLateObserversAndCancelledLoads() {
        for (WeaponKind kind : WeaponKind.values()) {
            Snapshot prior = null;
            ArrayList<String> timeline = new ArrayList<>();
            for (int age = 0; age <= kind.reloadTicks; age++) {
                Snapshot s = new Snapshot();
                s.kind = kind.id;
                s.reloadDuration = kind.reloadTicks;
                s.reloadTicks = kind.reloadTicks - age;
                String cue = WeaponMotion.handling(prior, s);
                if (cue != null) timeline.add(age + "/" + cue);
                assertNull(WeaponMotion.handling(null, s));
                assertNull(WeaponMotion.handling(s, s));
                if (age > 1) assertNull(WeaponMotion.handling(s, prior));
                prior = s;
            }
            String expected = switch (kind) {
                case T20, LM12 -> "5/magazine_reload 13/feed_out 25/feed_guide 33/feed_seat 39/drum_stop 42/feed_guide";
                case QLZ04 -> "5/magazine_reload 14/feed_out 21/feed_guide 32/feed_seat";
                case SINGULARITY -> "12/magazine_reload 42/feed_guide 62/feed_seat 75/drum_stop";
                case CONTAINMENT -> "";
            };
            assertEquals(expected, String.join(" ", timeline));
        }
    }

    @Test
    void theDetentSoundsOnceAtTheEndOfAnActualFortyFiveDegreeStep() {
        Snapshot before = new Snapshot(), now = new Snapshot();
        before.kind = now.kind = WeaponKind.QLZ04.id;
        before.mode = now.mode = WeaponMode.DRUM;
        before.shotAge = 2;
        now.shotAge = 3;
        assertEquals("drum_stop", WeaponMotion.handling(before, now));
        assertNull(WeaponMotion.handling(now, now));
        before.reloadDuration = now.reloadDuration = 40;
        before.reloadTicks = 39;
        now.reloadTicks = 38;
        assertEquals("drum_stop", WeaponMotion.handling(before, now));
        assertNull(WeaponMotion.handling(now, now));
        before.mode = WeaponMode.STANDARD;
        assertNull(WeaponMotion.handling(before, now));
    }

    @Test
    void thePalmStraddlesTheGripWithoutReachingTheReceiverOrThePosts() {
        Vec3 grip = WeaponPose.localGrip();
        Vec3 wrist = WeaponMotion.handleWrist(grip), fist = WeaponMotion.knuckles(grip);
        assertTrue(wrist.xCoord > .061 && fist.xCoord < -.061);
        assertEquals(fist.zCoord, wrist.zCoord, 1e-9);
        assertTrue(fist.yCoord - WeaponMotion.FIST_HALF > .22);
        assertTrue(fist.zCoord - WeaponMotion.FIST_HALF > .14 && fist.zCoord + WeaponMotion.FIST_HALF < .397);
    }

    @Test
    void beltTailStaysInTheBoxAndTheHandChangesPartsOnlyAtRest() {
        for (WeaponKind kind : new WeaponKind[] { WeaponKind.LM12, WeaponKind.T20 }) {
            boolean heavy = kind == WeaponKind.T20;
            // Local OBJ hopper lip and lowest round, before the independent offsets.
            double lip = heavy ? -.074 : -.063, bottom = heavy ? -.131 : -.114;
            for (int frame = 0; frame <= 500; frame++) {
                float reload = frame / 500F;
                Vec3 box = WeaponMotion.hopper(reload), belt = WeaponMotion.feedOffset(kind, reload);
                assertTrue(box.yCoord + lip - (belt.yCoord + bottom) > .026);
                assertTrue(Math.abs(box.xCoord - belt.xCoord) < .019);
                assertEquals(-.1, belt.zCoord - box.zCoord, 1e-9);
                if (box.xCoord < 0) assertEquals(-64, WeaponMotion.cover(reload), 1e-6);
                Vec3 hand = WeaponMotion.feedHand(kind, false, reload);
                if (reload >= .26F && reload <= .66F)
                    samePoint(belt.addVector(heavy ? -.368 : -.301, heavy ? .017 : -.009, .241), hand);
                if (reload >= .84F && reload <= .94F) {
                    assertEquals(0, WeaponMotion.cover(reload), 1e-6);
                    assertEquals(.421 + WeaponMotion.bolt(reload, 0), hand.zCoord, 1e-7);
                }
            }
            assertTrue(WeaponMotion.hopper(.42F).xCoord < -.7);
            samePoint(WeaponMotion.hopper(.42F), WeaponMotion.hopper(.50F));
            assertEquals(1, WeaponMotion.recoil(kind, heavy ? .55F : .24F), 1e-6);
            assertEquals(0, WeaponMotion.recoil(kind, heavy ? 3.6F : 1), 1e-6);
        }
    }

    @Test
    void everyPartialDrumRefillTakesTheShortestDetentPath() {
        for (int before = 0; before < 8; before++) {
            for (int after = before + 1; after <= 8; after++) {
                float start = WeaponMotion.seatDrum(before, after, 0), stop = WeaponMotion.seatDrum(before, after, 2);
                assertEquals(0, Math.IEEEremainder(start - WeaponMotion.drum(before, 3), 360), 1e-6);
                assertTrue(Math.abs(start - stop) <= 180);
                assertEquals(WeaponMotion.drum(after, 3), stop, 1e-6);
                assertEquals(stop, WeaponMotion.drum(after - 1, 0), 1e-6);
            }
        }
    }

    @Test
    void palmRidesTheSingleCoreThroughBothStagesOfInsertion() {
        for (int frame = 12; frame <= 62; frame++) {
            float reload = frame / 100F;
            Vec3 body = WeaponPose.singularityReloadBody(reload), slide = WeaponPose.singularityReloadBarrel(reload);
            Vec3 core = SingularityModel.intakeOffset(reload)
                .addVector(slide.xCoord, slide.yCoord + .076875, slide.zCoord + body.zCoord - .74);
            samePoint(core.addVector(-.146, 0, 0), WeaponMotion.singleHand(reload, 0));
        }
        samePoint(WeaponMotion.support(WeaponKind.SINGULARITY), WeaponMotion.singleHand(1, 0));
        samePoint(WeaponPose.remoteHand(.2F), WeaponMotion.singleHand(0, .2F));
    }

    @Test
    void remoteCrushClearsTheSightAndHandsBackToTheActualReload() {
        for (int tick = 0; tick <= WeaponKind.SINGULARITY.reloadTicks; tick++) {
            float reload = tick / (float) WeaponKind.SINGULARITY.reloadTicks;
            WeaponView view = new WeaponView(
                Vec3.createVectorHelper(0, 0, 0),
                Vec3.createVectorHelper(1, 0, 0),
                Vec3.createVectorHelper(0, 1, 0),
                Vec3.createVectorHelper(0, 0, -1),
                .45F * WeaponMotion.reach(reload));
            for (int sample = 0; sample <= 96; sample++) {
                float remote = sample / 200F;
                Vec3 local = WeaponMotion.singleHand(reload, remote);
                Vec3 palm = view.point(local);
                // Circumradius of a .15-square sleeve plus a clear cone around the reticle.
                assertTrue(Math.hypot(palm.xCoord, palm.yCoord) > Math.sqrt(2) * .075 - .04 * palm.zCoord);
                if (sample == 40) {
                    Vec3 focus = view.point(local.addVector(.07, .21, -.025));
                    assertTrue(focus.xCoord < -.23 && focus.zCoord < -.5);
                }
            }
            samePoint(WeaponMotion.singleHand(reload, 0), WeaponMotion.singleHand(reload, .48F));
        }
    }

    @Test
    void servicingOneCellKeepsTheBeamTipFixedAndThePalmInFrame() {
        WeaponView hip = new WeaponView(
            Vec3.createVectorHelper(0, 0, 0),
            Vec3.createVectorHelper(1, 0, 0),
            Vec3.createVectorHelper(0, 1, 0),
            Vec3.createVectorHelper(0, 0, -1),
            0);
        Vec3 tip = hip.muzzle(WeaponKind.CONTAINMENT);
        for (int frame = 0; frame <= 120; frame++) {
            float age = frame / 8F;
            WeaponView view = new WeaponView(hip, WeaponMotion.cellReach(age));
            samePoint(tip, view.muzzle(WeaponKind.CONTAINMENT));
            assertEquals(0, view.forward.dotProduct(view.up), 1e-9);
            assertEquals(0, view.forward.dotProduct(view.right), 1e-9);
            if (age >= 2 && age <= 12) {
                Vec3 cell = ContainmentModel.cellOffset(ContainmentModel.cellTravel(age));
                Vec3 hand = WeaponMotion.cellHand(age);
                samePoint(cell.addVector(-.314, -.040, .157), hand);
                Vec3 palm = view.point(hand);
                assertTrue(Math.abs(palm.yCoord) < -palm.zCoord * Math.tan(Math.toRadians(35)));
            }
        }
        samePoint(WeaponMotion.support(WeaponKind.CONTAINMENT), WeaponMotion.cellHand(15));
    }

    private static void samePoint(Vec3 expected, Vec3 actual) {
        assertEquals(0, expected.squareDistanceTo(actual), 1e-12);
    }
}
