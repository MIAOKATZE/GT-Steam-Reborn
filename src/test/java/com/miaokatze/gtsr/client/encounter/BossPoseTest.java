// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalCrush;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalSilence;

class BossPoseTest {

    @Test
    void interruptionsBlendFromTheDisplayedPoseWithoutSpinningThroughZero() {
        BossPose pose = new BossPose();
        BossPose.Joint joint = new BossPose.Joint();
        Matrix4d start = new Matrix4d().translation(0, 0, 2)
            .rotateY(Math.toRadians(179));
        Matrix4d end = new Matrix4d().translation(0, 0, 4)
            .rotateY(Math.toRadians(-179));
        pose.begin("idle", 1, 1, 0, 0);
        pose.transition(joint, start);
        pose.begin("attack", 2, 0, 40, 0);
        pose.transition(joint, end);
        assertTrue(start.equals(joint.action, 1e-8));
        pose.begin("attack", 4, 2, 40, 0);
        pose.transition(joint, end);
        assertEquals(3, joint.action.m32(), 1e-8);
        assertEquals(-1, joint.action.m00(), 1e-8);
        Matrix4d interrupted = new Matrix4d(joint.action);
        pose.begin("death", 5, 0, 0, 0);
        pose.transition(joint, start);
        assertTrue(interrupted.equals(joint.action, 1e-8));
        pose.begin("death", 8, 3, 0, 0);
        pose.transition(joint, start);
        assertTrue(start.equals(joint.action, 1e-8));
        pose.begin("idle", 65, 65, 0, 0);
        pose.transition(joint, end);
        assertTrue(end.equals(joint.action, 1e-8));
        assertEquals(180, BossRigMotion.facing(179, -179, .5F));
        assertEquals(-180, BossRigMotion.facing(-179, 179, .5F));
    }

    @Test
    void attackAccentsHaveBoundedWindupContactAndRecovery() {
        assertEquals(0, BossRigMotion.drive(-19));
        assertEquals(1, BossRigMotion.drive(-5));
        assertEquals(-1, BossRigMotion.drive(0));
        assertEquals(0, BossRigMotion.drive(14));
        for (int i = -200; i <= 200; i++) assertTrue(Math.abs(BossRigMotion.drive(i / 10D)) <= 1);
        for (String code : Arrays.asList("dc-02", "dc-08", "dc-10", "do-01", "do-02")) {
            for (int id = 1; id <= (code.startsWith("do-") ? 8 : 10); id++)
                assertTrue(BossRigMotion.contact(code, id) > 0);
            assertEquals(0, BossRigMotion.contact(code, 0));
        }
    }

    private RigAsset rig(String code) throws IOException {
        // A one-triangle mesh keeps the pure rig test independent of the optional model sources.
        byte[] triangle = "v 0 0 0\nv 1 0 0\nv 0 1 0\nvt 0 0\ng root\nf 1/1 2/1 3/1\n".getBytes(StandardCharsets.UTF_8);
        return new RigAsset(
            "gtsr",
            code,
            path -> path.getResourcePath()
                .endsWith(".obj") ? new ByteArrayInputStream(triangle)
                    : getClass().getResourceAsStream("/assets/gtsr/" + path.getResourcePath()));
    }

    @Test
    void foldLeadsWithBothFlanksAndVerdictExecutesBothFinalPlanesTogether() {
        BossPose pose = new BossPose();
        int fold = CourtClock.FOLD_START;
        pose.begin("rift_storm", fold, fold, fold, 0);
        pose.sampleCourt(CourtClock.FOLD, fold, 60);
        for (int i = 0; i < 8; i++)
            assertEquals(i != 2 && i != 6, pose.radiance("do-01", "archon_" + i + "__glow") > .85F);
        int t = CourtClock.contact(8, 2);
        pose.begin("court_verdict", 200, t, CourtClock.contact(8, 0), 0);
        pose.sampleCourt(8, t, 180);
        for (int i = 0; i < 8; i++) assertEquals((i & 1) == 0, pose.radiance("do-01", "archon_" + i + "__glow") > .9F);
    }

    @Test
    void courtKeepsTheSealUprightAndTheInclinedRimsOpenAroundIt() throws IOException {
        RigAsset rig = rig("do-01");
        String[] rims = { "meridian", "horizon", "fold_axis" };
        // Normals of the original inclined planes, measured before the phase and action transforms.
        Vector3d[] normals = { new Vector3d(.342, 0, -.94), new Vector3d(-.332, .866, -.375),
            new Vector3d(.872, -.334, .359) };
        for (int skill : new int[] { 1, 2, 3, 5, 6, 7, 8 }) {
            int first = CourtClock.contact(skill, 0);
            assertEquals(first, BossRigMotion.contact("do-01", skill));
            BossPose pose = new BossPose();
            for (int form = 0; form <= 180; form += 60) {
                for (int t = 0; t <= CourtClock.end(skill); t++) {
                    pose.begin("attack", t, t, first, 0);
                    pose.sampleCourt(skill, t, form);
                    Matrix4d seal = new Matrix4d().set(pose.matrix(rig, "reliquary", t, form));
                    assertEquals(Math.cos(Math.toRadians(8)), seal.m11(), 1e-7);
                    Matrix4d centre = new Matrix4d().set(pose.matrix(rig, "root", t, form))
                        .invertAffine();
                    for (int j = 0; j < rims.length; j++) {
                        Matrix4d rim = new Matrix4d(centre).mul(new Matrix4d().set(pose.matrix(rig, rims[j], t, form)));
                        Vector3d normal = rim.transformDirection(new Vector3d(normals[j]));
                        assertTrue(Math.abs(normal.z) > .75);
                        assertEquals(1, rim.determinant(), 1e-7);
                    }
                }
            }
        }
    }

    @Test
    void courtTiltsForFoldAndStasisAndLosesItsCommonAxisAtDeath() throws IOException {
        RigAsset rig = rig("do-01");
        BossPose pose = new BossPose();
        for (int skill : new int[] { CourtClock.FOLD, CourtClock.STASIS }) {
            int contact = CourtClock.contact(skill, 0);
            int tilt = skill == CourtClock.FOLD ? 26 : 22;
            for (int t : new int[] { 0, contact, CourtClock.end(skill) }) {
                pose.begin("attack", t, t, contact, 0);
                pose.sampleCourt(skill, t, 180);
                Matrix4d seal = new Matrix4d().set(pose.matrix(rig, "reliquary", t, 180));
                assertEquals(Math.cos(Math.toRadians(t == contact ? tilt : 8)), seal.m11(), 1e-7);
            }
        }
        pose.begin("death", 400, 96, 0, 0);
        pose.sampleCourt(0, 96, 180);
        Vector3d a = new Matrix4d().set(pose.matrix(rig, "meridian", 96, 180))
            .transformPosition(new Vector3d(0, 22.75, 0));
        Vector3d b = new Matrix4d().set(pose.matrix(rig, "horizon", 96, 180))
            .transformPosition(new Vector3d(0, 22.75, 0));
        assertTrue(a.distance(b) > 6);
    }

    @Test
    void eyeRetractsThroughOpenLeavesAndFiresOnlyFromTheFrontOnEveryBeat() throws IOException {
        RigAsset rig = rig("do-02");
        for (int phase = 1; phase <= 4; phase++) {
            double form = BossRigMotion.formTick(phase, 0, 0);
            for (int skill = 1; skill <= 8; skill++) {
                int first = ObserverClock.contact(skill, 0);
                assertEquals(first, BossRigMotion.contact("do-02", skill));
                BossPose pose = new BossPose();
                for (int i = 0; i < ObserverClock.count(skill, phase); i++) {
                    int contact = ObserverClock.contact(skill, i);
                    for (int q = -36; q <= 0; q++) {
                        double t = contact + .25 * q;
                        pose.begin("attack", t, t, first, (float) (t * 8));
                        pose.sampleObserver(skill, t, phase, 0, 36, true);
                        Matrix4d eye = new Matrix4d().set(pose.matrix(rig, "aperture", t, form))
                            .invertAffine();
                        Matrix4d pupil = new Matrix4d(eye).mul(new Matrix4d().set(pose.matrix(rig, "pupil", t, form)));
                        Vector3d center = pupil.transformPosition(new Vector3d(0, 20, -12.6));
                        assertTrue(center.z <= -5 + 1e-7);
                        boolean crossing = center.z > -12.2 && center.z < -5.75;
                        if (crossing) {
                            assertEquals(0, center.x, 1e-7);
                            assertEquals(20, center.y, 1e-7);
                            assertEquals(1, pupil.m22(), 1e-7);
                        }
                        for (int n = 0; n < 8; n++) {
                            Matrix4d leaf = new Matrix4d(eye)
                                .mul(new Matrix4d().set(pose.matrix(rig, "shutter_" + n, t, form)));
                            if (crossing) assertTrue(leaf.m00() > -.75);
                            if (q == -16) assertEquals(-1, leaf.m00(), 1e-7);
                        }
                        if (q == -16) assertTrue(pose.radiance("do-02", "pupil__glow") < .05F);
                        if (q == 0) {
                            assertEquals(-13.65, center.z, 1e-7);
                            assertEquals(1F, pose.radiance("do-02", "pupil__glow"));
                        }
                    }
                }
            }
        }
    }

    @Test
    void eyeCancelsRingSpinAndClearsConvulsionInTheFinalPhase() throws IOException {
        RigAsset rig = rig("do-02");
        for (int phase = 1; phase <= 4; phase++) {
            BossPose pose = new BossPose();
            double form = BossRigMotion.formTick(phase, 0, 0);
            pose.begin("idle", 1, 1, 0, 0);
            pose.sampleObserver(0, 1, phase, 0, 0, false);
            pose.begin("idle", 2, 2, 0, 9);
            pose.sampleObserver(0, 2, phase, 0, 0, phase == 4);
            Matrix4d pupil = new Matrix4d().set(pose.matrix(rig, "pupil", 2, form));
            assertEquals(1, pupil.m22(), 1e-7);
            assertEquals(.60F, pose.radiance("do-02", "pupil__glow"));
            assertEquals(.36F, pose.radiance("do-02", "aperture__glow"));
        }
        assertEquals(80, BossRigMotion.scarDeathTick(220, 240));
        assertEquals(120, BossRigMotion.scarDeathTick(240, 240));
    }

    @Test
    void hiveMuzzlesReturnToTheServerOriginOnEachReleaseInEveryForm() throws IOException {
        RigAsset rig = rig("dc-08");
        for (int phase = 1; phase <= 4; phase++) {
            double form = BossRigMotion.formTick(phase, 0, 0);
            for (int skill = 2; skill <= 4; skill++) {
                BossPose pose = new BossPose();
                for (int n = 0;; n++) {
                    int launch = HiveClock.volley(skill, phase, n);
                    if (launch < 0) break;
                    for (int age : new int[] { -3, 0, 2 }) {
                        int t = launch + age;
                        pose.begin(BossRigMotion.industrialClip(false, skill), t, t, HiveClock.contact(skill, 0), 0);
                        pose.sampleHive(skill, t, phase, 0, -1);
                        Matrix4d muzzle = new Matrix4d().set(pose.matrix(rig, "launcher", t, form));
                        Vector3d tip = muzzle.transformPosition(new Vector3d(0, 4.14534, -3.08373));
                        if (age == 0) {
                            assertEquals(0, tip.x, 1e-7);
                            assertEquals(HiveClock.MOUTH_Y, tip.y, 1e-7);
                            assertEquals(-HiveClock.MOUTH_FORWARD, tip.z, 1e-7);
                            assertEquals(1, muzzle.m22(), 1e-7);
                        } else assertTrue(tip.z > -HiveClock.MOUTH_FORWARD + .12);
                    }
                }
            }
        }
    }

    @Test
    void eachChorusSlotLosesOnlyItsOwnValveAndLight() throws IOException {
        RigAsset rig = rig("dc-08");
        String[] valves = { "0_5", "0_1", "1_5", "1_1", "0_0" };
        for (int i = 0; i < HiveClock.VOICES; i++) {
            int skill = HiveClock.CHORUS, t = HiveClock.contact(skill, i + 1) - 2;
            BossPose choir = new BossPose(), sparse = new BossPose();
            int mask = (1 << HiveClock.VOICES) - (1 << i);
            for (BossPose pose : Arrays.asList(choir, sparse)) {
                pose.begin(BossRigMotion.industrialClip(false, skill), t, t, HiveClock.contact(skill, 0), 0);
                pose.sampleHive(skill, t, 4, pose == choir ? mask : mask & ~(1 << i), -1);
            }
            for (int j = 0; j < valves.length; j++) {
                String lamp = "lamp_" + valves[j] + "__glow", gate = "gate_" + valves[j] + "_l";
                Matrix4d a = new Matrix4d().set(choir.matrix(rig, gate, t, 180));
                Matrix4d b = new Matrix4d().set(sparse.matrix(rig, gate, t, 180));
                assertEquals(i != j, a.equals(b, 1e-7));
                if (i == j) {
                    assertTrue(choir.radiance("dc-08", lamp) > .95F);
                    assertEquals(0F, sparse.radiance("dc-08", lamp));
                } else assertEquals(choir.radiance("dc-08", lamp), sparse.radiance("dc-08", lamp));
            }
        }
    }

    @Test
    void hiveWingsArticulateAndPeripheralLightsFailBeforeTheCore() throws IOException {
        RigAsset rig = rig("dc-08");
        BossPose pose = new BossPose();
        for (int skill = 1; skill <= HiveClock.CHORUS; skill++) {
            int first = HiveClock.contact(skill, 0);
            assertEquals(first, BossRigMotion.contact("dc-08", skill));
            for (int t = 0; t <= HiveClock.end(skill); t++) {
                pose.begin(BossRigMotion.industrialClip(false, skill), t, t, first, 0);
                pose.sampleHive(skill, t, 4, 31, -1);
                for (int side = -1; side <= 1; side += 2) {
                    for (int row = 0; row < 3; row++) {
                        String bone = "elytron_" + side + "_" + row;
                        Matrix4d wing = new Matrix4d().set(pose.matrix(rig, bone, t, 180));
                        assertEquals(1, wing.determinant(), 1e-7);
                        assertTrue(wing.equals(new Matrix4d().set(pose.matrix(rig, bone + "__glow", t, 180)), 1e-7));
                    }
                }
            }
        }
        pose.begin("death", 52, 52, 0, 0);
        pose.sampleHive(-1, 52, 4, 0, -1);
        assertEquals(0F, pose.radiance("dc-08", "lamp_0_1__glow"));
        assertTrue(pose.radiance("dc-08", "will_light__glow") > .5F);
        pose.sampleHive(-1, 113, 4, 0, -1);
        assertEquals(0F, pose.radiance("dc-08", "will_light__glow"));
    }

    @Test
    void pressureMovesWithTheActiveToolAndOnlyTheOpenCellBurnsBright() {
        FoundryMotion rig = new FoundryMotion();
        rig.sample(1, 31, 4, -1);
        assertTrue(FoundryMotion.light(rig, "shoulder_r__glow") > .9F);
        assertTrue(FoundryMotion.light(rig, "shoulder_l__glow") < .2F);
        rig.sample(1, 53, 4, -1);
        assertTrue(FoundryMotion.light(rig, "shoulder_l__glow") < .2F);
        assertTrue(FoundryMotion.light(rig, "shoulder_r__glow") > .6F);
        rig.sample(2, 80, 4, 10);
        assertEquals(1F, FoundryMotion.light(rig, "furnace__glow"));
        assertTrue(FoundryMotion.light(rig, "shoulder_r__glow") < .2F);
        rig.sample(-1, 80, 4, -1);
        assertEquals(0F, FoundryMotion.light(rig, "head__glow"));
        assertEquals(0F, FoundryMotion.light(rig, "furnace__glow"));
    }

    @Test
    void foundryDrivesBothShoesAndSeatsTheHammerInEveryForm() throws IOException {
        RigAsset rig = rig("dc-02");
        for (int phase = 1; phase <= 4; phase++) {
            double form = BossRigMotion.formTick(phase, 0, 0);
            for (int skill = 1; skill <= FoundryClock.SUNDER; skill++) {
                BossPose pose = new BossPose();
                int first = FoundryClock.contact(skill, 0);
                assertEquals(first, BossRigMotion.contact("dc-02", skill));
                for (int t = 0; t <= FoundryClock.end(skill); t++) {
                    pose.begin(BossRigMotion.industrialClip(true, skill), t, t, first, 0);
                    pose.sampleFoundry(skill, t, phase, -1);
                    Matrix4d r = new Matrix4d().set(pose.matrix(rig, "foot_r", t, form));
                    Matrix4d l = new Matrix4d().set(pose.matrix(rig, "foot_l", t, form));
                    assertTrue(r.m31() >= 0 && l.m31() >= 0);
                    if (skill != 1 && skill != FoundryClock.SUNDER) assertEquals(0, Math.min(r.m31(), l.m31()), 1e-8);
                    if (skill == 2 && t >= first && t <= first + FoundryClock.CHARGE_STEPS) {
                        int step = (t - first) % 8;
                        if (step <= 4) assertEquals((step - 2) * FoundryClock.CHARGE_STEP, r.m32(), 1e-8);
                        if (step == 0 || step >= 4)
                            assertEquals(((step + 4) % 8 - 2) * FoundryClock.CHARGE_STEP, l.m32(), 1e-8);
                    }
                    for (String bone : Arrays.asList("breaker_r", "breaker_l")) {
                        Matrix4d hammer = new Matrix4d().set(pose.matrix(rig, bone, t, form));
                        assertEquals(1, hammer.determinant(), 1e-7);
                        if (skill == 1 && bone.equals("breaker_r")) {
                            if (t == first - 5) assertTrue(hammer.transformPosition(-5, .60, -1, new Vector3d()).y > 6);
                            if (t >= first && t <= 61) {
                                assertEquals(1, hammer.m11(), 1e-7);
                                assertEquals(.025, hammer.m31() + .60, 1e-7);
                                Vector3d face = hammer.transformPosition(-5.03, .60, -1.75, new Vector3d());
                                assertEquals(0, face.x, .01);
                                assertEquals(-9, face.z, .01);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void girderSocketCableAndTheOriginalBrokenArmShareOneClock() throws IOException {
        RigAsset rig = rig("dc-02");
        BossPose pose = new BossPose();
        Vector3d stump = new Vector3d(), elbow = new Vector3d();
        for (double t : new double[] { 25, 35, 55, 62.5, 82, 98.5, 108, 123, 143, 168 }) {
            pose.begin(BossRigMotion.industrialClip(true, 11), t, t, 108, 0);
            pose.sampleFoundry(11, t, 4, -1);
            SunderPose beam = SunderPose.at(t);
            FoundryMotion.tether(beam, t, stump, elbow);
            Vector3d a = new Matrix4d().set(pose.matrix(rig, "arm_l", t, 180))
                .transformPosition(4.78, 7.25, .2225, new Vector3d())
                .mul(-1, 1, -1);
            Vector3d b = new Matrix4d().set(pose.matrix(rig, "forearm_l", t, 180))
                .transformPosition(4.78, 7.25, .2225, new Vector3d())
                .mul(-1, 1, -1);
            assertTrue(a.equals(stump, 1e-6), "upper cable " + t);
            assertTrue(b.equals(elbow, 1e-6), "lower cable " + t);
            if (t < 55 || t > 123) continue;
            Vector3d hand = new Matrix4d().set(pose.matrix(rig, "hand_r", t, 180))
                .transformPosition(-4.91, 3.45, .0225, new Vector3d())
                .mul(-1, 1, -1);
            assertEquals(beam.pickX + .37 + 1.11 * beam.swing, hand.x, 1e-6);
            assertEquals(Math.max(3.055, beam.pickY - .08 + 1.29 * beam.swing), hand.y, 1e-6);
            assertEquals(beam.pickZ - .75, hand.z, 1e-6);
        }
    }

    @Test
    void foundryDoorsOnlyOpenDuringTheMissAndDeathDoesNotMoveTheFeet() throws IOException {
        RigAsset rig = rig("dc-02");
        for (int time : new int[] { -1, 0, 10, FoundryClock.EXPOSED }) {
            BossPose pose = new BossPose();
            pose.begin("exposed", 0, 0, 0, 0);
            pose.sampleFoundry(2, 70, 4, time);
            Matrix4d frame = new Matrix4d().set(pose.matrix(rig, "furnace", 0, 180))
                .invertAffine();
            Matrix4d door = frame.mul(new Matrix4d().set(pose.matrix(rig, "door_r", 0, 180)));
            assertEquals(time == 10 ? Math.cos(Math.toRadians(106)) : 1, door.m00(), 1e-7);
        }
        BossPose pose = new BossPose();
        for (int t = 0; t <= 96; t++) {
            pose.begin("death", t, t, 0, 0);
            pose.sampleFoundry(-1, t, 4, -1);
            assertTrue(
                new Matrix4d().set(pose.matrix(rig, "foot_l", t, 180))
                    .equals(new Matrix4d(), 1e-8));
            if (t == 96) assertTrue(
                new Matrix4d().set(pose.matrix(rig, "body", t, 180))
                    .m31() < -2);
        }
    }

    @Test
    void crushPinsOneWristThenRollsItOutwardOnlyOnTheReprise() throws IOException {
        RigAsset rig = rig("dc-10");
        int skill = EntitySilentKing.SKILL_ECHO;
        String clip = BossRigMotion.kingClip(skill);
        int first = RoyalCrush.contact(0), second = RoyalCrush.contact(1);
        assertEquals(first, BossRigMotion.contact("dc-10", skill));
        String[] still = { "seat", "lap", "spine", "palm_1", "dais_1", "throne_pier_-1" };
        for (int phase = 1; phase <= 4; phase++) {
            BossPose pose = new BossPose();
            double form = BossRigMotion.formTick(phase, 0, 0);
            Matrix4d[] fixed = new Matrix4d[still.length];
            Vector3d[] tip = new Vector3d[RoyalCrush.end(phase) + 1];
            for (int tick = 0; tick < tip.length; tick++) {
                double time = rig.clipTime(clip, tick);
                pose.begin(clip, tick, time, first, 0);
                pose.sampleCrush(tick, phase);
                for (int i = 0; i < still.length; i++) {
                    Matrix4d current = new Matrix4d().set(pose.matrix(rig, still[i], time, form));
                    if (tick == 0) fixed[i] = current;
                    else assertTrue(current.equals(fixed[i], 1e-8), still[i]);
                }
                Matrix4d hand = new Matrix4d().set(pose.matrix(rig, "palm_-1", time, form));
                assertEquals(1, hand.determinant(), 1e-7);
                if (tick == 8) assertTrue(hand.m01() > .9);
                if (tick == first - RoyalCrush.LOAD) assertTrue(Math.abs(hand.m01()) < .2);
                tip[tick] = hand.transformPosition(new Vector3d(-1.58381926, 3.36, -2.32446757));
            }
            assertTrue(tip[first - RoyalCrush.LOAD].y > 6.4);
            assertTrue(tip[first - 3].y > tip[first].y + .45);
            assertTrue(tip[first].y > tip[first + 3].y + .12);
            assertTrue(tip[first + 3].equals(tip[first + 4], 1e-7));
            if (phase >= 2) {
                assertTrue(tip[second - RoyalCrush.LOAD].y > 6);
                assertTrue(tip[second + 3].x < tip[first + 3].x - .6);
            }
            assertTrue(tip[0].equals(tip[tip.length - 1], 1e-7));
        }
    }

    @Test
    void silenceListensThenCutsAcrossTheMaskAndReversesOnlyOnTheSecondCommand() throws IOException {
        RigAsset rig = rig("dc-10");
        String clip = BossRigMotion.kingClip(EntitySilentKing.SKILL_PULSE);
        int first = RoyalSilence.contact(0), second = RoyalSilence.contact(1);
        for (int phase = 1; phase <= 4; phase++) {
            BossPose pose = new BossPose();
            double form = BossRigMotion.formTick(phase, 0, 0);
            Vector3d[] tips = new Vector3d[RoyalSilence.end(phase) + 1];
            for (int t = 0; t < tips.length; t++) {
                double time = rig.clipTime(clip, t);
                pose.begin(clip, t, time, first, 0);
                pose.sampleSilence(t, phase);
                Matrix4d support = new Matrix4d().set(pose.matrix(rig, "palm_-1", time, form));
                assertEquals(3.5, support.transformPosition(new Vector3d(-1.58381926, 3.36, -2.32446757)).y, .001);
                Matrix4d hand = new Matrix4d().set(pose.matrix(rig, "palm_1", time, form));
                assertEquals(1, hand.determinant(), 1e-7);
                tips[t] = hand.transformPosition(new Vector3d(1.58381926, 3.36, -2.32446757));
                if (t == 16) {
                    assertTrue(hand.m11() < -.8);
                    assertTrue(tips[t].x > .8 && tips[t].y > 9);
                }
                if (t == first - 3) {
                    Matrix4d head = new Matrix4d().set(pose.matrix(rig, "head", time, form));
                    assertTrue(head.m01() > .20);
                }
            }
            assertTrue(tips[first - 3].y > tips[first].y + 1);
            if (phase >= 2) assertTrue(tips[second - RoyalSilence.LISTEN].x > tips[second].x + 1);
            assertTrue(tips[0].equals(tips[tips.length - 1], 1e-7));
        }
    }

    @Test
    void meteorLetsGoBeforeLockAndUnloadsAtTheFall() throws IOException {
        RigAsset rig = rig("dc-10");
        String clip = BossRigMotion.kingClip(EntitySilentKing.SKILL_CROWN);
        BossPose pose = new BossPose();
        int warning = EntitySilentKing.METEOR_WARNING_TICKS;
        int lock = EntitySilentKing.METEOR_TRACKING_TICKS;
        int impact = EntitySilentKing.METEOR_IMPACT_TICKS;
        double[] height = new double[impact + 1];
        for (int t = 0; t <= impact; t++) {
            pose.begin(clip, t, t, impact, 0);
            pose.sampleMeteor(t);
            Matrix4d hand = new Matrix4d().set(pose.matrix(rig, "palm_-1", t, 60));
            Matrix4d face = new Matrix4d().set(pose.matrix(rig, "head", t, 60));
            assertEquals(1, hand.determinant(), 1e-7);
            height[t] = hand.transformPosition(new Vector3d(-1.58381926, 3.36, -2.32446757)).y;
            if (t == warning) assertTrue(face.m12() > .2 && hand.m11() < -.7);
            if (t == lock) assertTrue(face.m12() < -.1);
        }
        assertTrue(height[warning] > 10);
        assertTrue(height[warning] > height[warning + 4] + 1.5);
        assertTrue(height[lock] > height[impact] + 2);
    }

    @Test
    void domainKeepsBothHandsOnTheSeatAndOnlyReversesAfterPhaseTwo() throws IOException {
        RigAsset rig = rig("dc-10");
        int skill = EntitySilentKing.SKILL_SHOCK;
        String clip = BossRigMotion.kingClip(skill);
        int beat = BossRigMotion.contact("dc-10", skill);
        for (int phase = 1; phase <= 4; phase++) {
            BossPose pose = new BossPose();
            double form = BossRigMotion.formTick(phase, 0, 0);
            for (int tick = 0; tick <= 2 * beat; tick++) {
                pose.begin(clip, tick, tick, beat, 0);
                pose.sampleDomain(tick, phase);
                for (int side = -1; side <= 1; side += 2) {
                    Matrix4d hand = new Matrix4d().set(pose.matrix(rig, "palm_" + side, tick, form));
                    Vector3d tip = hand.transformPosition(new Vector3d(side * 1.58381926, 3.36, -2.32446757));
                    assertEquals(3.5, tip.y, .001);
                    assertEquals(-2.8, tip.z, .001);
                }
                Matrix4d chest = new Matrix4d().set(pose.matrix(rig, "spine", tick, form));
                if (tick == beat) assertTrue(chest.m20() > .12);
                if (tick == 2 * beat) {
                    if (phase >= 3) assertTrue(chest.m20() < -.12);
                    else assertTrue(chest.equals(new Matrix4d(), 1e-7));
                }
                Matrix4d crest = new Matrix4d().set(pose.matrix(rig, "crown_0", tick, form));
                assertEquals(1, crest.determinant(), 1e-7);
            }
        }
    }

    private static Matrix4d commandBone(BossPose pose, RigAsset rig, String name, int phase, int tick) {
        Matrix4d bone = new Matrix4d().set(pose.matrix(rig, name, tick, BossRigMotion.formTick(phase, 0, 0)));
        assertEquals(1, bone.determinant(), 1e-7);
        return bone;
    }

    private static void command(BossPose pose, RigAsset rig, int skill, int tick, int phase, int direction, int gap) {
        pose.begin(BossRigMotion.kingClip(skill), tick, tick, BossRigMotion.contact("dc-10", skill), 0);
        pose.sampleCommand(skill, tick, phase, direction, Math.PI, gap);
        for (String name : Arrays.asList("seat", "lap", "dais_1")) {
            assertTrue(commandBone(pose, rig, name, phase, tick).equals(new Matrix4d(), 1e-7));
        }
    }

    @Test
    void pullKeepsTheHookPointedAtTheFirstDirectionUntilTheSecondWindup() throws IOException {
        RigAsset rig = rig("dc-10");
        Vector3d[] axis = { null, new Vector3d(0, 1, 0), new Vector3d(0, 0, -1), new Vector3d(0, 0, 1),
            new Vector3d(1, 0, 0), new Vector3d(-1, 0, 0) };
        for (int first = 1; first <= 5; first++) {
            BossPose pose = new BossPose();
            int next = first == 1 ? 2 : first ^ 1;
            for (int t = 0; t <= 44; t++) {
                command(pose, rig, EntitySilentKing.SKILL_SWEEP, t, 2, t < 14 ? first : next, 0);
                if (t >= 14 && t <= 20 || t >= 38) {
                    int dir = t <= 20 ? first : next;
                    int side = dir == 4 ? 1 : dir == 5 ? -1 : t <= 20 ? -1 : 1;
                    Matrix4d hand = commandBone(pose, rig, "palm_" + side, 2, t);
                    assertTrue(
                        hand.transformDirection(new Vector3d(0, -1, 0))
                            .dot(axis[dir]) > .99);
                }
            }
        }
    }

    @Test
    void theSealCrossesOppositeWristsAboveAndBelowTheSameCrest() throws IOException {
        RigAsset rig = rig("dc-10");
        BossPose pose = new BossPose();
        for (int t = 0; t <= 72; t++) {
            command(pose, rig, EntitySilentKing.SKILL_SEAL, t, 3, 0, 0);
            if (t != 32 && t != 52) continue;
            Vector3d left = commandBone(pose, rig, "palm_-1", 3, t)
                .transformPosition(new Vector3d(-1.76781425, 4.78462770, -1.85428343));
            Vector3d right = commandBone(pose, rig, "palm_1", 3, t)
                .transformPosition(new Vector3d(1.76781425, 4.78462770, -1.85428343));
            assertTrue(Math.abs(left.x - right.x) < 1);
            assertTrue((right.y - left.y) * (t == 32 ? 1 : -1) > 1.8);
        }
    }

    @Test
    void orbitFollowsTheWorldMarkAndReversesBothQuarterTurnsInTheLastPhase() throws IOException {
        RigAsset rig = rig("dc-10");
        for (int phase = 3; phase <= 4; phase++) {
            BossPose pose = new BossPose();
            for (int t = 0; t <= 104; t++) {
                command(pose, rig, EntitySilentKing.SKILL_ORBIT, t, phase, 0, 0);
                Matrix4d head = commandBone(pose, rig, "head", phase, t);
                if (t == 58 || t == 90) {
                    int sign = (t == 58 ? 1 : -1) * (phase == 3 ? 1 : -1);
                    assertTrue(head.m20() * sign < -.2);
                    Matrix4d hand = commandBone(pose, rig, "palm_" + sign, phase, t);
                    assertTrue(hand.m21() < -.3);
                }
                if (t == 42 || t == 74) assertTrue(Math.abs(head.m20()) < .02);
            }
        }
    }

    @Test
    void royalHandsHoldTheBeatWhileTheSleevesAndShouldersSettle() {
        for (int skill : new int[] { EntitySilentKing.SKILL_ORBIT, EntitySilentKing.SKILL_EDICT }) {
            BossRigMotion.Command pose = new BossRigMotion.Command();
            for (int beat = 0; beat < 4; beat++) {
                int t = EntitySilentKing.impactTick(skill, beat);
                int gap = beat % 2 == 0 ? 1 : -1;
                pose.sample(skill, t - 4, 3, 0, Math.PI, gap);
                BossRigMotion.Arm arm = beat == 3 ? pose.left : pose.right;
                double ready = arm.pitch;
                pose.sample(skill, t, 3, 0, Math.PI, -gap);
                assertTrue(Math.abs(arm.pitch - ready) > 7);
                double stop = arm.pitch, wrist = arm.palmRoll, sleeve = arm.roll;
                assertEquals(0, pose.mantle, 1e-7);
                pose.sample(skill, t + 2, 3, 0, Math.PI, -gap);
                assertEquals(stop, arm.pitch, 1e-7);
                assertEquals(wrist, arm.palmRoll, 1e-7);
                assertTrue(Math.abs(arm.roll - sleeve) > 3);
                assertEquals(1, pose.mantle, 1e-7);
                pose.sample(skill, t + 9, 3, 0, Math.PI, -gap);
                assertEquals(0, pose.mantle, 1e-7);
            }
        }
    }

    @Test
    void edictClosesOnTheOldGapEvenWhenTheSignalHasAlreadyChanged() throws IOException {
        RigAsset rig = rig("dc-10");
        for (int sign : new int[] { -1, 1 }) {
            BossPose pose = new BossPose();
            int gap = sign;
            for (int t = 0; t <= 73; t++) {
                boolean hit = t == 19 || t == 33 || t == 47 || t == 61;
                int target = gap;
                if (hit && t < 61) gap = -gap;
                command(pose, rig, EntitySilentKing.SKILL_EDICT, t, 3, 0, gap);
                if (!hit) continue;
                Vector3d left = commandBone(pose, rig, "palm_-1", 3, t)
                    .transformPosition(new Vector3d(-1.76781425, 4.78462770, -1.85428343));
                Vector3d right = commandBone(pose, rig, "palm_1", 3, t)
                    .transformPosition(new Vector3d(1.76781425, 4.78462770, -1.85428343));
                assertTrue((right.x + left.x) * target > .7);
                assertTrue(right.x - left.x > 2);
            }
        }
    }

    @Test
    void verdictMatchesThreeColumnsThenRaisesAndClosesBothPalms() throws IOException {
        RigAsset rig = rig("dc-10");
        BossPose pose = new BossPose();
        int skill = EntitySilentKing.SKILL_VERDICT;
        for (int t = 0; t <= 296; t++) {
            command(pose, rig, skill, t, 4, 0, 0);
            for (int side = -1; side <= 1; side += 2) {
                Matrix4d hand = commandBone(pose, rig, "palm_" + side, 4, t);
                assertEquals(1, hand.determinant(), 1e-7);
                Vector3d tip = hand.transformPosition(new Vector3d(side * 1.58381926, 3.36, -2.32446757));
                if (t >= 216) assertEquals(3.5, tip.y, .001);
                for (int i = 0; i < 3; i++) {
                    if (t != EntitySilentKing.royalImpact(skill, i) - 5) continue;
                    if (i == 2 || (i == 0 ? 1 : -1) == side) assertTrue(tip.y > 6);
                    else assertTrue(tip.y < 5);
                }
                if (t == 166 || t == 196) assertTrue(tip.y > 5);
            }
            Matrix4d head = commandBone(pose, rig, "head", 4, t);
            if (t == 218) assertTrue(head.m12() < -.2);
            if (t == 296) assertTrue(head.equals(new Matrix4d(), 1e-7));
        }
    }

    @Test
    void gravityTurnsOneHandWhileTheOtherBracesForTheSinglePressInEveryForm() throws IOException {
        RigAsset rig = rig("dc-10");
        int skill = EntitySilentKing.SKILL_THRONE;
        for (int phase = 2; phase <= 4; phase++) {
            BossPose pose = new BossPose();
            double form = BossRigMotion.formTick(phase, 0, 0);
            Matrix4d seat = null, lap = null;
            for (double tick = 0; tick < RoyalGravity.END; tick += .5) {
                double time = RoyalSkillVisual.poseTime(skill, tick);
                pose.begin(BossRigMotion.kingClip(skill), tick, time, RoyalGravity.FIRST, 0);
                pose.sampleThrone(tick);
                Matrix4d currentSeat = new Matrix4d().set(pose.matrix(rig, "seat", time, form));
                Matrix4d currentLap = new Matrix4d().set(pose.matrix(rig, "lap", time, form));
                if (tick == 0) {
                    seat = currentSeat;
                    lap = currentLap;
                }
                assertTrue(currentSeat.equals(seat, 1e-9));
                assertTrue(currentLap.equals(lap, 1e-9));
                double age = tick - RoyalGravity.FIRST;
                for (int side = -1; side <= 1; side += 2) {
                    Matrix4d hand = new Matrix4d().set(pose.matrix(rig, "palm_" + side, time, form));
                    assertEquals(1, hand.determinant(), 1e-7);
                    boolean active = side == 1;
                    if (age >= 34 && age <= 40 && active) assertTrue(hand.m11() < -.9);
                    // Innermost fingertip on the authored palm. At rest on the support, its back faces up.
                    Vector3d tip = hand.transformPosition(new Vector3d(side * 1.58381926, 3.36, -2.32446757));
                    assertTrue(tip.y >= 3.499);
                    if (age >= RoyalGravity.HOLD && age <= RoyalGravity.HOLD + 2) {
                        assertTrue(hand.m11() > .97);
                        assertEquals(2.148 * side, tip.x, .001);
                        assertEquals(3.5, tip.y, .001);
                        assertEquals(-2.8, tip.z, .001);
                    }
                }
            }
        }
    }

    @Test
    void actualBossRigsKeepRigidAttachmentsAndCompleteDeathAtTheServerDeadline() throws IOException {
        for (String code : Arrays.asList("dc-02", "dc-08", "dc-10", "do-01", "do-02")) {
            RigAsset rig = rig(code);
            String death = code.equals("do-02") ? "death_a" : "death";
            int length = code.equals("dc-02") || code.equals("dc-08") ? 140 : 240;
            double frames = rig.frames(death);
            double previous = -1;
            for (int t = 0; t <= length; t++) {
                double time = BossRigMotion.deathTick(t, length, frames);
                assertTrue(time > previous);
                previous = time;
            }
            assertEquals(frames, previous);
            if (code.equals("dc-10"))
                assertTrue(rig.visible("head", death, BossRigMotion.deathTick(150, length, frames), 180));
            BossPose pose = new BossPose();
            double clock = 0;
            for (var entry : rig.rig.getAsJsonObject("animations")
                .entrySet()) {
                String clip = entry.getKey();
                if (clip.equals("combat_forms")) continue;
                double time = rig.frames(clip) * .45;
                pose.begin(clip, ++clock, time, 0, 180);
                for (String name : rig.groups.keySet()) pose.matrix(rig, name, time, 120);
                pose.begin(clip, clock += 3, time, 0, 180);
                for (String name : rig.groups.keySet()) {
                    Matrix4d transition = new Matrix4d().set(pose.matrix(rig, name, time, 120));
                    assertEquals(1, transition.determinant(), 1e-7);
                }
                pose.begin(clip, clock += 4, time, 0, 180);
                for (String name : rig.groups.keySet()) {
                    Matrix4d matrix = new Matrix4d().set(pose.matrix(rig, name, time, 120));
                    assertEquals(1, matrix.determinant(), 1e-7);
                    assertTrue(matrix.isFinite());
                    if (!clip.startsWith("death")) assertTrue(
                        reference(rig, name, clip, time).equals(matrix, 1e-7),
                        code + " " + clip + " " + name);
                }
            }
        }
    }

    private static Matrix4d reference(RigAsset rig, String name, String clip, double time) {
        JsonObject group = rig.groups.get(name);
        String parent = RigAsset.text(group, "parent", "");
        Matrix4d result = parent.isEmpty() ? new Matrix4d() : reference(rig, parent, clip, time);
        JsonArray pivot = group.getAsJsonArray("pivot");
        double x = pivot.get(0)
            .getAsDouble(),
            y = pivot.get(1)
                .getAsDouble(),
            z = pivot.get(2)
                .getAsDouble();
        result.translate(x, y, z);
        rig.transform(result, name, "combat_forms", 120);
        rig.transform(result, name, clip, time);
        return result.translate(-x, -y, -z);
    }
}
