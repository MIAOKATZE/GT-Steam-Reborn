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
import com.miaokatze.gtsr.common.weapons.WeaponReload;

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
                case LM12 -> "4/magazine_reload 17/feed_out 26/feed_guide 36/feed_seat 46/drum_stop 55/feed_guide 58/drum_stop";
                case T20 -> "6/magazine_reload 20/feed_out 30/feed_guide 43/feed_seat 54/drum_stop 63/feed_guide 66/drum_stop";
                case QLZ04 -> "4/magazine_reload 12/feed_out 20/feed_guide 31/feed_seat 37/feed_guide 40/drum_stop";
                case SINGULARITY, CONTAINMENT -> "";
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
    void oldBoxFallsAfterReleaseAndTheReplacementArrivesOnThePaymentTick() {
        for (WeaponKind kind : new WeaponKind[] { WeaponKind.LM12, WeaponKind.T20, WeaponKind.QLZ04 }) {
            for (int loaded = 0; loaded <= 1; loaded++) {
                int duration = WeaponReload.duration(kind, 0, loaded, 100);
                FeedMotion m = new FeedMotion(kind, 0, false, duration, 0);
                samePoint(m.hand(), WeaponMotion.support(kind));
                for (int i = 0; i <= duration * 8; i++) {
                    float age = i / 8F;
                    FeedMotion feed = new FeedMotion(kind, 0, false, duration, age);
                    if (age < m.fetch) assertNull(feed.incoming());
                    if (age >= m.release + 10) assertNull(feed.outgoing());
                    if (age > m.release && age < m.release + 10) {
                        assertTrue(feed.tumble() > 0);
                        assertTrue(feed.outgoing().xCoord < -.4);
                    }
                    if (age >= m.seat) samePoint(feed.incoming(), Vec3.createVectorHelper(0, 0, 0));
                    if (age >= m.release && age <= m.seat && !m.launcher) assertEquals(-73, feed.cover(), .0001);
                    if (loaded > 0) assertEquals(0, feed.bolt());
                    assertTrue(
                        Double.isFinite(
                            feed.hand()
                                .lengthVector()));
                }
                FeedMotion gap = new FeedMotion(kind, 0, false, duration, m.fetch - .1F);
                assertTrue(gap.outgoing().yCoord < -.3);
                FeedMotion overlap = new FeedMotion(kind, 0, false, duration, m.fetch);
                assertTrue(overlap.incoming().yCoord < -.8);
                assertTrue(
                    overlap.outgoing()
                        .squareDistanceTo(overlap.incoming()) > .12);
                FeedMotion end = new FeedMotion(kind, 0, false, duration, duration);
                samePoint(end.hand(), WeaponMotion.support(kind));
                assertEquals(0, end.bolt(), 1e-6);
                assertEquals(0, end.cover(), 1e-6);
            }
            assertEquals(1, WeaponMotion.recoil(kind, kind == WeaponKind.LM12 ? .24F : .55F), 1e-6);
            assertEquals(0, WeaponMotion.recoil(kind, 4), 1e-6);
        }
    }

    @Test
    void partialWheelAgreesWithTheServerAndNeverExchangesTheAxle() {
        WeaponKind k = WeaponKind.QLZ04;
        for (int missing = 1; missing <= 8; missing++) for (boolean swap : new boolean[] { true, false }) {
            int prefix = WeaponReload.prefix(2, swap);
            int duration = WeaponReload.duration(k, 2, 8 - missing, 60) + prefix;
            for (int i = 0; i < missing; i++) {
                int contact = 14 + 7 * i + prefix;
                FeedMotion feed = new FeedMotion(k, 2, swap, duration, contact - .001F);
                assertTrue(WeaponReload.contact(k, 2, duration - prefix, contact - prefix));
                assertNull(feed.outgoing());
                Vec3 local = feed.carrier()
                    .subtract(feed.round());
                assertEquals(.145, Math.hypot(local.xCoord, local.yCoord - WeaponMotion.DRUM_Y), 1e-5);
                assertEquals(.13, local.zCoord, 1e-5);
                assertEquals(local.xCoord, local.yCoord - WeaponMotion.DRUM_Y, 1e-5);
            }
            FeedMotion closed = new FeedMotion(k, 2, swap, duration, duration);
            samePoint(WeaponMotion.support(k), closed.hand());
            samePoint(Vec3.createVectorHelper(0, 0, 0), closed.carrier());
            assertNull(closed.round());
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
    void servicingTheFeedKeepsTheReceiverAtTheHipAndOutOfTheSightLine() {
        WeaponView hip = firstPerson(0);
        for (int i = 0; i <= 1000; i++) {
            WeaponView view = firstPerson(WeaponMotion.reach(i / 1000F));
            samePoint(hip.forward, view.forward);
            assertEquals(hip.origin.zCoord, view.origin.zCoord, 1e-9);
            assertEquals(hip.origin.xCoord, view.origin.xCoord, 1e-9);
            assertTrue(view.origin.yCoord >= hip.origin.yCoord && view.origin.yCoord <= hip.origin.yCoord + .015);
            assertTrue(view.up.dotProduct(hip.up) >= Math.cos(Math.toRadians(8)));
            assertTrue(view.point(WeaponPose.localGrip()).yCoord < -.09);
        }
    }

    @Test
    void bothFeedsPassThroughTheFrameEvenWhenTheStockStaysPut() {
        for (WeaponKind kind : new WeaponKind[] { WeaponKind.LM12, WeaponKind.T20, WeaponKind.QLZ04 }) {
            for (int loaded = 0; loaded <= 1; loaded++) {
                int duration = WeaponReload.duration(kind, 0, loaded, 100);
                FeedMotion timing = new FeedMotion(kind, 0, false, duration, 0);
                for (int tick : new int[] { timing.release, timing.seat - 5 }) {
                    FeedMotion feed = new FeedMotion(kind, 0, false, duration, tick);
                    WeaponView view = firstPerson(WeaponMotion.reach(tick / (float) duration));
                    Vec3 palm = view.point(feed.hand());
                    assertTrue(palm.xCoord < 0 && palm.yCoord < -.11);
                    assertTrue(Math.abs(palm.yCoord) < -palm.zCoord * Math.tan(Math.toRadians(35)));
                }
            }
        }
    }

    private static WeaponView firstPerson(float reach) {
        return new WeaponView(
            Vec3.createVectorHelper(0, 0, 0),
            Vec3.createVectorHelper(1, 0, 0),
            Vec3.createVectorHelper(0, 1, 0),
            Vec3.createVectorHelper(0, 0, -1),
            reach);
    }

    @Test
    void remoteCrushReturnsToTheInsulatedGripWithoutFetchingACore() {
        assertEquals(0, WeaponKind.SINGULARITY.reloadTicks);
        samePoint(WeaponMotion.support(WeaponKind.SINGULARITY), WeaponMotion.singleHand(0));
        samePoint(WeaponPose.remoteHand(.2F), WeaponMotion.singleHand(.2F));
        for (int tick = 0; tick <= WeaponMode.DRAW_TICKS; tick++) {
            float charge = tick / (float) WeaponMode.DRAW_TICKS;
            WeaponView view = firstPerson(.27F * charge);
            for (int sample = 0; sample <= 96; sample++) {
                float remote = sample / 200F;
                Vec3 local = WeaponMotion.singleHand(remote);
                Vec3 palm = view.point(local);
                // Circumradius of a .15-square sleeve plus a clear cone around the reticle.
                assertTrue(Math.hypot(palm.xCoord, palm.yCoord) > Math.sqrt(2) * .075 - .04 * palm.zCoord);
                if (sample == 40) {
                    Vec3 focus = view.point(local.addVector(.07, .21, -.025));
                    assertTrue(focus.xCoord < -.23 && focus.zCoord < -.5);
                }
            }
            samePoint(WeaponMotion.singleHand(0), WeaponMotion.singleHand(.48F));
        }
    }

    @Test
    void servicingOneCellKeepsTheBeamTipFixedAndThePalmInFrame() {
        WeaponView hip = firstPerson(0);
        Vec3 tip = hip.muzzle(WeaponKind.CONTAINMENT);
        for (int frame = -96; frame <= 128; frame++) {
            float age = frame / 8F;
            WeaponView view = new WeaponView(hip, WeaponMotion.cellReach(age));
            samePoint(tip, view.muzzle(WeaponKind.CONTAINMENT));
            assertTrue(view.origin.zCoord >= hip.origin.zCoord - 1e-9);
            assertTrue(view.origin.yCoord <= hip.origin.yCoord + .015);
            assertEquals(0, view.forward.dotProduct(view.up), 1e-9);
            assertEquals(0, view.forward.dotProduct(view.right), 1e-9);
            if (age >= 8 && age <= 12) {
                Vec3 cell = ContainmentModel.incoming(age);
                Vec3 hand = WeaponMotion.cellHand(age);
                samePoint(cell.addVector(-.379, -.026, .074), hand);
                Vec3 palm = view.point(hand);
                assertTrue(Math.abs(palm.yCoord) < -palm.zCoord * Math.tan(Math.toRadians(35)));
            }
        }
        samePoint(WeaponMotion.support(WeaponKind.CONTAINMENT), WeaponMotion.cellHand(16));
    }

    private static void samePoint(Vec3 expected, Vec3 actual) {
        assertEquals(0, expected.squareDistanceTo(actual), 1e-12);
    }
}
