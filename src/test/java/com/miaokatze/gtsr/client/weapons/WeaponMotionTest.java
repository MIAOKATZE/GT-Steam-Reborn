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
            int duration = WeaponReload.duration(kind, WeaponMode.STANDARD, 0, 60);
            Snapshot prior = null;
            ArrayList<String> timeline = new ArrayList<>();
            for (int age = 0; age <= duration; age++) {
                Snapshot s = new Snapshot();
                s.kind = kind.id;
                s.reloadDuration = duration;
                s.reloadTicks = duration - age;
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
                case QLZ04 -> "4/magazine_reload 10/feed_out 17/feed_guide 26/feed_seat";
                case SINGULARITY, CONTAINMENT -> "";
            };
            assertEquals(expected, String.join(" ", timeline));
        }
    }

    @Test
    void theDetentSoundsOnceAtTheEndOfAnActualFortyFiveDegreeStep() {
        Snapshot before = new Snapshot(), now = new Snapshot();
        before.kind = now.kind = WeaponKind.QLZ04.id;
        before.shotAge = 2;
        now.shotAge = 3;
        assertNull(WeaponMotion.handling(before, now));
        for (int mode : new int[] { WeaponMode.ALTERNATE, WeaponMode.DRUM }) {
            before.mode = now.mode = mode;
            assertEquals("drum_stop", WeaponMotion.handling(before, now));
            assertNull(WeaponMotion.handling(now, now));
            before.mode = WeaponMode.STANDARD;
            assertNull(WeaponMotion.handling(before, now));
        }
    }

    @Test
    void everyArmRemainsOneRigidVanillaBoxThroughEveryPose() {
        for (WeaponKind kind : WeaponKind.values()) {
            for (int step = 0; step <= 100; step++) {
                float t = step / 100F;
                WeaponView view = new WeaponView(firstPerson(kind, WeaponMotion.reach(t), t), kind, t);
                Vec3 support = switch (kind) {
                    case CONTAINMENT -> WeaponMotion.cellHand(16 * t);
                    case SINGULARITY -> WeaponMotion.singleHand(t);
                    default -> new FeedMotion(kind, 0, false, kind.reloadTicks, t * kind.reloadTicks).hand();
                };
                rigid(view, WeaponMotion.RIGHT, WeaponPose.localGrip());
                rigid(view, WeaponMotion.LEFT, support);
            }
        }
    }

    private static void rigid(WeaponView view, WeaponMotion.Arm arm, Vec3 contact) {
        Vec3 origin = arm.end(contact);
        double pixel = view.scale * WeaponMotion.Arm.PIXEL;
        assertEquals(
            1,
            arm.x.crossProduct(arm.y)
                .dotProduct(arm.z),
            1e-9);
        Vec3[] axes = { arm.x, arm.y, arm.z };
        int[] dimensions = { 4, -12, 4 };
        for (int mask = 1; mask < 8; mask++) {
            Vec3 corner = origin;
            double squared = 0;
            for (int i = 0; i < 3; i++) {
                if ((mask & (1 << i)) == 0) continue;
                Vec3 axis = axes[i];
                double edge = dimensions[i] * WeaponMotion.Arm.PIXEL;
                corner = corner.addVector(axis.xCoord * edge, axis.yCoord * edge, axis.zCoord * edge);
                squared += dimensions[i] * dimensions[i];
            }
            assertEquals(
                squared * pixel * pixel,
                view.point(origin)
                    .squareDistanceTo(view.point(corner)),
                1e-9);
        }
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
    void bothDrumModesExchangeAnEntireLoadedAssemblyWithOneSeatSound() {
        WeaponKind k = WeaponKind.QLZ04;
        for (int mode : new int[] { WeaponMode.ALTERNATE, WeaponMode.DRUM }) {
            for (int loaded = 0; loaded < 8; loaded++) {
                ArrayList<String> timeline = new ArrayList<>();
                Snapshot prior = null;
                int duration = WeaponReload.duration(k, mode, loaded, 60);
                assertEquals(44, duration);
                for (int age = 0; age < duration; age++) {
                    Snapshot s = new Snapshot();
                    s.kind = k.id;
                    s.mode = mode;
                    s.reloadDuration = duration;
                    s.reloadTicks = duration - age;
                    s.reserve = 60;
                    s.magazine = age < 31 ? loaded : 8;
                    String cue = WeaponMotion.handling(prior, s);
                    if (cue != null) timeline.add(age + "/" + cue);
                    FeedMotion m = new FeedMotion(k, mode, false, duration, age);
                    assertTrue(m.fromWheel && m.wheel);
                    assertEquals(8, m.replacementRounds(s));
                    if (age == 0) samePoint(Vec3.createVectorHelper(0, 0, 0), m.outgoing());
                    if (age == 16) assertTrue(m.outgoing().yCoord < 0 && m.tumble() != 0);
                    assertEquals(age >= 18, m.incoming() != null);
                    if (age >= 31) samePoint(Vec3.createVectorHelper(0, 0, 0), m.incoming());
                    prior = s;
                }
                assertEquals(
                    "4/magazine_reload 12/feed_out 20/feed_guide 31/feed_seat 37/feed_guide 40/drum_stop",
                    String.join(" ", timeline));
            }
        }
    }

    @Test
    void theServerSeatReceiptReplacesThePreviewEvenWithReserveLeft() {
        Snapshot s = new Snapshot();
        s.mode = WeaponMode.ALTERNATE;
        s.reloadDuration = 44;
        s.reloadTicks = 14;
        s.magazine = 2;
        s.reserve = 3;
        FeedMotion m = new FeedMotion(WeaponKind.QLZ04, s.mode, false, 44, 30);
        assertEquals(5, m.replacementRounds(s));
        s.reloadTicks = 13;
        s.magazine = 4;
        s.reserve = 1;
        assertEquals(4, m.replacementRounds(s));
        assertEquals(WeaponMotion.drum(4, 3), WeaponMotion.drum(3, 0), 1e-6);
    }

    @Test
    void servicingTheFeedKeepsTheReceiverAtTheHipAndOutOfTheSightLine() {
        for (WeaponKind kind : WeaponKind.values()) {
            WeaponView hip = firstPerson(kind, 0, 0);
            for (int i = 0; i <= 1000; i++) {
                WeaponView view = firstPerson(kind, WeaponMotion.reach(i / 1000F), 0);
                samePoint(hip.forward, view.forward);
                assertEquals(hip.origin.zCoord, view.origin.zCoord, 1e-9);
                assertEquals(hip.origin.xCoord, view.origin.xCoord, 1e-9);
                assertTrue(view.origin.yCoord >= hip.origin.yCoord && view.origin.yCoord <= hip.origin.yCoord + .015);
                assertTrue(view.up.dotProduct(hip.up) >= Math.cos(Math.toRadians(8)));
                assertTrue(view.point(WeaponPose.localGrip()).yCoord < -.09);
            }
        }
    }

    @Test
    void aimRaisesTheGunAndKickMovesBothHandsWithoutStretchingTheGrip() {
        Vec3 grip = WeaponPose.localGrip();
        for (WeaponKind kind : WeaponKind.values()) {
            WeaponView previous = firstPerson(kind, 0, 0);
            for (int i = 1; i <= 100; i++) {
                WeaponView ready = firstPerson(kind, 0, i / 100F);
                assertTrue(
                    ready.origin.xCoord < previous.origin.xCoord && ready.origin.yCoord > previous.origin.yCoord);
                previous = ready;
                assertTrue(ready.muzzle(kind).yCoord < 0 && ready.point(grip).xCoord > .09);
                Vec3 support = WeaponMotion.support(kind);
                for (float k : new float[] { .1F, .5F, 1, 1.32F }) {
                    WeaponView kick = new WeaponView(ready, kind, k);
                    assertTrue(kick.forward.dotProduct(ready.up) > 0);
                    assertTrue(kick.muzzle(kind).yCoord > ready.muzzle(kind).yCoord);
                    assertTrue(kick.point(grip).zCoord > ready.point(grip).zCoord);
                    assertEquals(
                        ready.point(grip)
                            .squareDistanceTo(ready.point(support)),
                        kick.point(grip)
                            .squareDistanceTo(kick.point(support)),
                        1e-9);
                }
            }
        }
    }

    @Test
    void everyShotAdvancesOnePitchWithoutReversingAndTheTailClearsAtZero() {
        for (WeaponKind kind : new WeaponKind[] { WeaponKind.T20, WeaponKind.LM12 }) {
            BeltFeed path = BeltFeed.of(kind);
            for (int remaining = 0; remaining <= kind.capacity; remaining++) {
                int last = Math.min(remaining, path.slots);
                assertEquals(last, last - path.first(path.progress(kind.interval)) + 1);
                assertEquals(last + 1, last - path.first(0) + 1);
                for (int slot = 0; slot <= last; slot++) {
                    double x = path.offset(path.x, slot, 0), y = path.offset(path.y, slot, 0);
                    for (int sample = 1; sample <= 32; sample++) {
                        float progress = path.progress(kind.interval * sample / 32F);
                        double nx = path.offset(path.x, slot, progress), ny = path.offset(path.y, slot, progress);
                        assertTrue(nx >= x - 1e-9 && ny >= y - 1e-9);
                        x = nx;
                        y = ny;
                    }
                    if (slot > 0) {
                        assertEquals(path.offset(path.x, slot - 1, 0), x, 1e-9);
                        assertEquals(path.offset(path.y, slot - 1, 0), y, 1e-9);
                    }
                }
            }
        }
    }

    @Test
    void bothFeedsPassThroughTheFrameEvenWhenTheStockStaysPut() {
        for (WeaponKind kind : new WeaponKind[] { WeaponKind.LM12, WeaponKind.T20, WeaponKind.QLZ04 }) {
            for (int mode = 0; mode < WeaponMode.count(kind); mode++) for (int loaded = 0; loaded <= 1; loaded++) {
                int duration = WeaponReload.duration(kind, mode, loaded, 100);
                FeedMotion timing = new FeedMotion(kind, mode, false, duration, 0);
                for (int tick : new int[] { timing.release, timing.seat - 5 }) {
                    FeedMotion feed = new FeedMotion(kind, mode, false, duration, tick);
                    WeaponView view = firstPerson(kind, WeaponMotion.reach(tick / (float) duration), 0);
                    Vec3 palm = view.point(feed.hand());
                    assertTrue(palm.xCoord < 0 && palm.yCoord < -.11);
                    assertTrue(Math.abs(palm.yCoord) < -palm.zCoord * Math.tan(Math.toRadians(35)));
                }
            }
        }
    }

    private static WeaponView firstPerson(WeaponKind kind, float reach, float focus) {
        return new WeaponView(
            Vec3.createVectorHelper(0, 0, 0),
            Vec3.createVectorHelper(1, 0, 0),
            Vec3.createVectorHelper(0, 1, 0),
            Vec3.createVectorHelper(0, 0, -1),
            kind,
            reach,
            focus);
    }

    @Test
    void remoteCrushReturnsToTheInsulatedGripWithoutFetchingACore() {
        assertEquals(0, WeaponKind.SINGULARITY.reloadTicks);
        samePoint(WeaponMotion.support(WeaponKind.SINGULARITY), WeaponMotion.singleHand(0));
        samePoint(WeaponPose.remoteHand(.2F), WeaponMotion.singleHand(.2F));
        for (int tick = 0; tick <= WeaponMode.DRAW_TICKS; tick++) {
            float charge = tick / (float) WeaponMode.DRAW_TICKS;
            WeaponView view = firstPerson(WeaponKind.SINGULARITY, .27F * charge, 0);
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
        WeaponView hip = firstPerson(WeaponKind.CONTAINMENT, 0, 0);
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
