// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;

/** Measure the actual animated sockets, including the permanent offsets of each combat form. */
class FoundryMotionTest {

    private static RigAsset rig() throws IOException {
        byte[] triangle = "v 0 0 0\nv 1 0 0\nv 0 1 0\nvt 0 0\ng root\nf 1/1 2/1 3/1\n".getBytes(StandardCharsets.UTF_8);
        return new RigAsset(
            "gtsr",
            "dc-02",
            path -> path.getResourcePath()
                .endsWith(".obj") ? new ByteArrayInputStream(triangle)
                    : FoundryMotionTest.class.getResourceAsStream("/assets/gtsr/" + path.getResourcePath()));
    }

    private static BossPose at(int slot, int tick, int phase) {
        BossPose pose = new BossPose();
        pose.begin(FoundryClock.clip(slot), tick, tick, FoundryClock.contact(slot, 0), 0);
        pose.sampleFoundry(slot, tick, phase, -1);
        return pose;
    }

    private static RigAsset actualRig() throws IOException {
        return new RigAsset("gtsr", "dc-02", path -> {
            InputStream in = FoundryMotionTest.class.getResourceAsStream("/assets/gtsr/" + path.getResourcePath());
            if (in == null) throw new FileNotFoundException(path.toString());
            return in;
        });
    }

    private static BossPose eye(RigAsset rig, int slot, int t, float facing, double x, double y, double z) {
        BossPose pose = new BossPose();
        int phase = slot == 4 ? 2 : 4;
        String clip = FoundryClock.clip(slot);
        pose.begin(clip, t, t, FoundryClock.contact(slot, 0), facing);
        pose.sampleFoundry(slot, t, phase, -1);
        pose.view(x, y, z);
        pose.prepareOpacity(rig, rig.clipTime(clip, t), (phase - 1) * 60);
        return pose;
    }

    @Test
    void onlyTheToolAtTheActualCameraFadesIncludingItsLamps() throws IOException {
        RigAsset rig = actualRig();
        // Eye offsets after knockback in the two-player recording. The pilot moves through different assemblies.
        BossPose seam = eye(rig, 4, 63, 180, 0, 1.62, -9);
        assertEquals(0, seam.opacity("breaker_l"));
        assertEquals(0, seam.opacity("breaker_r"));
        BossPose sleeve = eye(rig, 4, 70, 180, -4.708, 2.406, -9.507);
        assertEquals(0, sleeve.opacity("forearm_r__glow"));
        assertEquals(1, sleeve.opacity("forearm_l"));
        double angle = Math.toRadians(FoundryClock.angle(8, 75));
        BossPose swing = eye(rig, 8, 75, 180, -19.8 * Math.sin(angle), 2.585, -19.8 * Math.cos(angle));
        assertEquals(0, swing.opacity("ram_l__glow"));
        assertEquals(1, swing.opacity("arm_l"));
        assertEquals(1, swing.opacity("hand_r"));
        // A second view can reuse every joint from the first, never the first view's opacity.
        swing.view(-14, 15, -17);
        swing.prepareOpacity(rig, rig.clipTime(FoundryClock.clip(8), 75), 180);
        assertEquals(1, swing.opacity("ram_l__glow"));
        assertEquals(0, eye(rig, 10, 109, 180, 4.231, 1.62, -8.692).opacity("hand_l"));
        BossPose hook = eye(rig, 9, 56, 180, -FoundryClock.HOOK_X, 1.62, -FoundryClock.HOOK_Z);
        assertEquals(0, eye(rig, 9, 72, 180, 0, 1.62, 0).opacity("body"));
        assertEquals(1, eye(rig, 9, 72, 180, 8, 1.62, 0).opacity("body"));
        assertEquals(0, hook.opacity("hand_l"));
        assertEquals(1, eye(rig, 11, 75, 180, 6.82, 1.62, -2).opacity("ram_l"));
    }

    @Test
    void rotatedViewClearsThePistonGraduallyAndRegainsItsOriginalCoverage() throws IOException {
        RigAsset rig = actualRig();
        float previous = 0;
        for (int i = 0; i <= 40; i++) {
            BossPose p = eye(rig, 8, 73, 90, -19, 1.62, -3 - i * .08);
            float coverage = p.opacity("ram_l");
            assertTrue(coverage >= previous && coverage - previous < .1);
            assertEquals(coverage, p.opacity("ram_l__glow"));
            previous = coverage;
        }
        assertEquals(1, previous);
    }

    private static Vector3d point(BossPose pose, RigAsset rig, double tick, int phase, String bone, double x, double y,
        double z) {
        return new Matrix4d().set(pose.matrix(rig, bone, tick, (phase - 1) * 60))
            .transformPosition(x, y, z, new Vector3d())
            .mul(-1, 1, -1);
    }

    @Test
    void threePairsLatchIndependentlyAndRemainSeatedThroughTheFollowup() throws IOException {
        FoundryMotion motion = new FoundryMotion();
        for (int row = 0; row < 3; row++) {
            motion.sample(3, 21 + 5 * row, 2, -1);
            assertTrue(motion.latch(row) < 1);
            motion.sample(3, 22 + 5 * row, 2, -1);
            assertEquals(1, motion.latch(row));
            if (row < 2) assertTrue(motion.latch(row + 1) < 1);
        }
        RigAsset rig = rig();
        for (int slot : new int[] { 1, 2, 4 }) {
            int tick = FoundryClock.contact(slot, 0);
            BossPose closed = at(slot, tick, 2);
            closed.foundry.sealed(tick + 1);
            for (int row = 0; row < 3; row++) assertEquals(1, closed.foundry.latch(row));
            assertTrue(FoundryMotion.light(closed.foundry, "core__glow") < .15);
            BossPose open = at(slot, tick, 2);
            Vector3d hit = point(closed, rig, tick, 2, "breaker_r", -5.03, .60, -1.75);
            assertEquals(0, hit.distance(point(open, rig, tick, 2, "breaker_r", -5.03, .60, -1.75)), 1E-6);
        }
        motion.sample(1, 12, 3, -1);
        motion.sealed(FoundryClock.ARMOR_TICKS - 6);
        assertTrue(motion.latch(0) > motion.latch(1) && motion.latch(1) > motion.latch(2));
    }

    @Test
    void sixPlatesSealTheCellAndTwoOriginalDiesMeetAtFloorHeight() throws IOException {
        RigAsset rig = rig();
        for (int phase : new int[] { 2, 3 }) {
            BossPose brace = at(3, 32, phase);
            for (int side : new int[] { -1, 1 }) {
                double height = 0;
                for (int i = 0; i < 3; i++) {
                    String bone = "mantlet_" + (side == 1 ? "r_" : "l_") + i;
                    Vector3d seat = point(brace, rig, 32, phase, bone, -side * (3.21 + .82 * i), 5.75 + .57 * i, 1.38);
                    assertTrue(Math.abs(seat.x) < .18 && seat.z > 3.6 && seat.y > height + .88, bone);
                    height = seat.y;
                }
                for (int t = 42; t <= 63; t++) {
                    Vector3d face = point(
                        at(4, t, phase),
                        rig,
                        t,
                        phase,
                        side == 1 ? "breaker_r" : "breaker_l",
                        -side * 5.03,
                        .6,
                        -3.13);
                    assertEquals(side * (FoundryClock.jaw(t) - FoundryClock.JAW), face.x, .01);
                    assertEquals(.025, face.y, 1E-7);
                    assertEquals(9, face.z, .01);
                }
            }
        }
    }

    @Test
    void pressureAlternatesPistonsThenDrivesBothTogether() throws IOException {
        RigAsset rig = rig();
        for (int phase : new int[] { 3, 4 }) for (int beat = 0; beat < 3; beat++) {
            int hit = FoundryClock.contact(6, beat);
            for (int s : new int[] { -1, 1 }) {
                String bone = s > 0 ? "hand_l" : "hand_r";
                double raised = point(at(6, hit - 6, phase), rig, hit - 6, phase, bone, s * 4.91, 3.45, .0225).y;
                double down = point(at(6, hit, phase), rig, hit, phase, bone, s * 4.91, 3.45, .0225).y;
                boolean active = beat == 2 || (beat == 0 ? s < 0 : s > 0);
                assertEquals(active, raised - down > 5, "vent " + phase + "/" + beat + "/" + bone);
            }
        }
    }

    @Test
    void eightLeavesAndNozzleOpenInTheThirdAsWellAsFourthForm() throws IOException {
        RigAsset rig = rig();
        Vector3d expected = new Vector3d();
        FoundryMotion motion = new FoundryMotion();
        for (int phase = 3; phase <= 4; phase++) for (int id = 5; id <= 7; id++) {
            int t = id == 5 ? 78 : 42;
            BossPose pose = at(id, t, phase);
            motion.nozzle(id, t, phase, expected);
            Vector3d lip = point(pose, rig, t, phase, "furnace", 0, 9.03, -2.64);
            assertEquals(0, expected.distance(lip), 1E-6, "jet leaves the actual nozzle");
            for (int i = 0; i < 8; i++) assertTrue(motion.petals("arc_" + i));
        }
        motion.sample(3, 32, 2, -1);
        assertFalse(motion.petals("arc_0"));
    }

    @Test
    void ventLightsStayOnTheirMovingPetalsAndExtinguishInOrder() throws IOException {
        RigAsset rig = rig();
        FoundryMotion motion = new FoundryMotion();
        Vector3d lip = new Vector3d(), light = new Vector3d();
        int start = FoundryClock.contact(6, 0);
        for (int phase = 3; phase <= 4; phase++) for (int dt = 0; dt <= FoundryClock.EXPOSED; dt++) {
            int t = start + dt;
            motion.nozzle(6, t, phase, lip);
            BossPose pose = at(6, t, phase);
            for (int i = 0; i < 8; i++) {
                String glow = "arc_" + i + "__glow";
                double a = i * Math.PI / 4;
                Vector3d strip = point(
                    pose,
                    rig,
                    t,
                    phase,
                    glow,
                    1.505 * Math.cos(a),
                    9.03 + 1.505 * Math.sin(a),
                    -1.54);
                motion.rim(lip, i, phase, light);
                assertEquals(0, strip.distance(light), .001, glow);
                double end = (i + 1) * FoundryClock.EXPOSED / 8.0;
                if (dt >= end) assertEquals(.17, FoundryMotion.light(motion, glow), 1E-5);
                if (dt < end - 2) assertTrue(FoundryMotion.light(motion, glow) > .9);
            }
        }
    }

    @Test
    void poursShiftTheWeightBetweenStationaryFeet() throws IOException {
        RigAsset rig = rig();
        for (int slot : new int[] { 5, 7 }) for (String foot : new String[] { "foot_l", "foot_r" }) {
            int start = FoundryClock.contact(slot, 0);
            Vector3d planted = point(at(slot, start, 3), rig, start, 3, foot, 0, 0, 0);
            boolean lifted = false;
            for (int t = 0; t <= FoundryClock.through(slot); t++) {
                Vector3d sample = point(at(slot, t, 3), rig, t, 3, foot, 0, 0, 0);
                if (t < start) lifted |= sample.y > 1;
                else assertEquals(0, planted.distance(sample), 1E-6);
            }
            assertTrue(lifted);
        }
    }

    @Test
    void headFollowsTheLiveAngleAndTheHookStaysFixedWhileTheMachineTravels() throws IOException {
        RigAsset rig = rig();
        Vector3d glow = new Vector3d();
        for (int t = 13; t <= FoundryClock.contact(8, 0); t++) {
            FoundryMotion.windingWrist(t, glow);
            Vector3d wrist = point(at(8, t, 4), rig, t, 4, "hand_l", 4.91, 3.45, .0225);
            assertEquals(0, wrist.distance(glow), 1E-6);
        }
        for (int t = 46; t <= 100; t++) {
            Vector3d p = point(at(8, t, 4), rig, t, 4, "ram_l", 4.91, 2.82, -5.32);
            assertEquals(22, Math.hypot(p.x, p.z), .01);
            assertEquals(FoundryClock.angle(8, t), Math.toDegrees(Math.atan2(p.x, p.z)), .02);
        }
        for (int t = 88; t <= 118; t++) {
            Vector3d p = point(at(9, t, 4), rig, t, 4, "ram_l", 4.91, 2.82, -5.32);
            assertEquals(20, Math.hypot(p.x, p.z), .01);
            assertEquals(FoundryClock.angle(9, t), Math.toDegrees(Math.atan2(p.x, p.z)), .02);
        }
        for (int t = 36; t <= 72; t++) {
            BossPose pose = at(9, t, 4);
            pose.foundry.sample(9, t, 4, -1, (14 * 256 + 1) << 9);
            Vector3d wrist = point(pose, rig, t, 4, "hand_l", 4.91, 3.45, .0225);
            assertEquals(FoundryClock.HOOK_X, wrist.x, 1E-6);
            assertEquals(14 + FoundryClock.HOOK_Z, wrist.z + 14 * FoundryClock.pull(t), 1E-6);
            if (t == 56) for (String side : new String[] { "l", "r" })
                assertTrue(point(pose, rig, t, 4, "foot_" + side, 0, 0, 0).y > 2);
        }
    }

    @Test
    void chassisTakesOffAndLandsOnTheClosedChestNotOnTheDetachedHand() throws IOException {
        RigAsset rig = rig();
        BossPose airborne = at(10, 47, 4), impact = at(10, 62, 4);
        for (String side : new String[] { "l", "r" })
            assertTrue(point(airborne, rig, 47, 4, "foot_" + side, 0, 0, 0).y > 8.5);
        Vector3d contact = point(impact, rig, 62, 4, "door_l", 1.18, 7.91, -2.78);
        assertEquals(.03, contact.y, .025);
        assertTrue(FoundryClock.covers(10, 62, contact.x, contact.z));
        Vector3d support = point(impact, rig, 62, 4, "breaker_r", -5.03, .60, -1.75);
        assertEquals(.025, support.y, 1E-6);
        assertTrue(FoundryClock.covers(10, 62, support.x, support.z));
        assertFalse(FoundryClock.covers(10, 62, 10.01, support.z));
    }

    @Test
    void thePistonGuardSlidesOverThePlantedShoeOnDeepCrouches() throws IOException {
        RigAsset rig = rig();
        Matrix4d guard = new Matrix4d();
        Vector3d point = new Vector3d();
        for (int slot = 1; slot <= FoundryClock.SUNDER; slot++) {
            int phase = slot <= 2 ? 1 : slot <= 4 ? 2 : slot <= 7 ? 3 : 4;
            BossPose pose = new BossPose();
            for (int tick = 0; tick <= FoundryClock.end(slot); tick++) {
                pose.begin(FoundryClock.clip(slot), tick, tick, FoundryClock.contact(slot, 0), 0);
                pose.sampleFoundry(slot, tick, phase, -1);
                for (int s = -1; s <= 1; s += 2) {
                    guard.set(pose.matrix(rig, s < 0 ? "shin_r" : "shin_l", tick, (phase - 1) * 60));
                    assertEquals(1, guard.determinant(), 1E-7);
                    assertTrue(guard.transformPosition(s * 1.07, 1.299, -2.25, point).y >= 0);
                    assertTrue(guard.transformPosition(s * .505, 3.094, -2.375, point).y >= 0);
                }
            }
        }
    }

    @Test
    void toeAndFurnaceStayAboveTheDeckThroughReboundAndRighting() throws IOException {
        RigAsset rig = rig();
        BossPose pose = new BossPose();
        for (int frame = 0; frame <= FoundryClock.end(10) * 4; frame++) {
            double t = frame * .25;
            pose.begin(FoundryClock.clip(10), t, t, FoundryClock.contact(10, 0), 0);
            pose.sampleFoundry(10, t, 4, -1);
            for (int s : new int[] { -1, 1 }) {
                String side = s == 1 ? "l" : "r";
                Vector3d toe = point(pose, rig, t, 4, "foot_" + side, s * 2.77, .26, -3.36);
                Vector3d door = point(pose, rig, t, 4, "door_" + side, s * 1.18, 7.91, -2.78);
                assertTrue(toe.y >= 0 && door.y >= 0, side + " crossed the deck at " + t);
            }
        }
    }
}
