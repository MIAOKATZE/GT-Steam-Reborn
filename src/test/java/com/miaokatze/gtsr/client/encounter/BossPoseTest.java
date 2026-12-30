// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;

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

    @Test
    void regaliaAnchorsBelongToTheRigAndOnlyWakeWithTheFight() throws IOException {
        for (String code : new String[] { "dc-02", "dc-08", "dc-10", "do-01", "do-02" }) {
            RigAsset rig = rig(code);
            BossRegalia.Stone[] stones = BossRegalia.stones(code);
            assertTrue(stones.length >= 6 && stones.length <= 32);
            assertEquals(code.startsWith("do-"), stones.length >= 20);
            for (BossRegalia.Stone stone : stones) assertTrue(rig.groups.containsKey(stone.joint), stone.joint);
        }
        for (int duration : new int[] { 208, EntitySilentKing.AWAKENING_TICKS }) {
            float last = 0;
            for (int i = 0; i <= duration; i++) {
                assertEquals(0F, BossPose.ignition(true, false, i, duration));
                float lit = BossPose.ignition(false, true, i, duration);
                assertTrue(lit >= last && lit <= 1);
                if (i == 0) assertEquals(0F, lit);
                last = lit;
            }
            assertEquals(1F, last);
            assertEquals(1F, BossPose.ignition(false, false, 0, duration));
        }
    }

    @Test
    void noLitSocketsBeforeMaterializationOrAfterTheCarrierGoesDark() {
        BossPose hive = new BossPose(), foundry = new BossPose(), eye = new BossPose(), court = new BossPose();
        hive.begin("death", 44, 44, 0, 0);
        hive.sampleHive(-1, 44, 4, 0, -1);
        assertEquals(0F, hive.ornamentLight());
        foundry.begin("death", 58, 58, 0, 0);
        foundry.sampleFoundry(-1, 58, 4, -1);
        assertEquals(0F, foundry.ornamentLight());
        for (String name : new String[] { "spawn", "death" }) {
            int t = name.equals("spawn") ? 0 : 132;
            court.begin(name, t, t, 0, 0);
            court.sampleCourt(0, t, 0);
            assertEquals(0F, court.ornamentLight());
            eye.begin(name, t, t, 0, 0);
            eye.sampleObserver(0, t, 4, 0, 0, false);
            assertEquals(0F, eye.ornamentLight());
        }
    }

    @Test
    void lateCausesRemainNeutralThroughTheWoundAndThenLaunchTogether() throws IOException {
        RigAsset rig = rig("do-02");
        for (int skill = 1; skill <= ObserverClock.LANCE; skill++) {
            int end = ObserverClock.end(skill);
            assertEquals(0, ObserverOptics.accent(skill, 0));
            assertEquals(0, ObserverOptics.accent(skill, end));
            double peak = 0;
            for (double t = 0; t <= end; t += .25) {
                double value = ObserverOptics.accent(skill, t);
                assertTrue(value >= 0 && value <= 1);
                peak = Math.max(peak, value);
            }
            if (skill != ObserverClock.ECLIPSE) assertTrue(peak > .8);
            if (!ObserverClock.causal(skill)) continue;
            int release = ObserverClock.contact(skill, 0) + ObserverClock.AFTER;
            for (int dt = -18; dt <= 3; dt++) {
                double t = release + dt;
                BossPose pose = new BossPose(), base = new BossPose();
                pose.begin("attack", t, t, ObserverClock.contact(skill, 0), 0);
                pose.sampleObserver(skill, t, 4, 0, 0, false);
                base.begin("idle", t, t, 0, 0);
                base.sampleObserver(0, t, 4, 0, 0, false);
                for (String bone : new String[] { "aperture", "shutter_1", "cognition_0_mass_2" }) {
                    Matrix4d a = new Matrix4d().set(pose.matrix(rig, bone, t, -1));
                    Matrix4d b = new Matrix4d().set(base.matrix(rig, bone, t, -1));
                    assertEquals(dt <= 0, a.equals(b, 1e-6), skill + " / " + dt + " / " + bone);
                }
                assertEquals(dt <= 0, ObserverOptics.accent(skill, t) == 0);
            }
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
    void eyeRetractsThroughOpenLeavesAndClosesOnExposure() throws IOException {
        RigAsset rig = rig("do-02");
        for (int phase = 1; phase <= 4; phase++) {
            double form = BossRigMotion.formTick(phase, 0, 0);
            for (int skill = 1; skill <= 11; skill++) {
                if (skill == ObserverClock.REVERSE || skill == ObserverClock.ECLIPSE) continue;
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
                        boolean closed = !ObserverClock.causal(skill)
                            && q == (skill == ObserverClock.EXPOSURE ? 0 : -16);
                        for (int n = 0; n < 8; n++) {
                            Matrix4d leaf = new Matrix4d(eye)
                                .mul(new Matrix4d().set(pose.matrix(rig, "shutter_" + n, t, form)));
                            if (crossing) assertTrue(leaf.m00() > -.75);
                            if (closed) assertEquals(-1, leaf.m00(), 1e-7);
                            if (q == 0 && skill == ObserverClock.SKIP) {
                                double a = n * Math.PI / 4;
                                Vector3d tip = new Vector3d(24.55 * Math.sin(a), 20 + 24.55 * Math.cos(a), -9.83);
                                leaf.transformPosition(tip);
                                // The pupil reaches 6.08 * 1.30 + 2.55 under skip plus reverse.
                                assertTrue(Math.hypot(tip.x, tip.y - 20) > 10.5);
                            }
                        }
                        if (closed) assertTrue(pose.radiance("do-02", "pupil__glow") < .05F);
                        if (q == 0 && !closed) {
                            assertEquals(-13.65, center.z, 1e-7);
                            assertEquals(ObserverClock.causal(skill) ? .6F : 1F, pose.radiance("do-02", "pupil__glow"));
                        }
                    }
                }
            }
        }
    }

    @Test
    void eclipseFacesTheFloorThroughBothSlamsRegardlessOfTargetHeight() throws IOException {
        RigAsset rig = rig("do-02");
        double form = BossRigMotion.formTick(4, 0, 0);
        for (int sight : new int[] { -18, 0, 31, 80 }) {
            BossPose pose = new BossPose();
            double last = 0;
            for (int t = 0; t < ObserverClock.end(ObserverClock.ECLIPSE); t++) {
                pose.begin("final_erasure", t, t, 60, 0);
                pose.sampleObserver(ObserverClock.ECLIPSE, t, 4, 0, sight, false);
                Matrix4d eye = pose.bone(rig, "pupil", t, form);
                Vector3d axis = eye.transformDirection(new Vector3d(0, 0, -1))
                    .normalize();
                if (t >= 39 && t <= 163) {
                    assertEquals(-1, axis.y, 1e-7);
                    double height = 6.25 + .3 * eye.transformPosition(new Vector3d(0, 20, -17.5)).y;
                    assertTrue(height > 4);
                    if (t == 60 || t == 112 || t == 134 || t == 154) {
                        for (int i = 0; i < 20; i++) {
                            String name = "cognition_" + i / 4 + "_mass_" + i % 4;
                            Vector3d normal = pose.bone(rig, name, t, form)
                                .transformDirection(new Vector3d(0, 0, -1))
                                .normalize();
                            assertTrue(normal.y < -.9, name + " tilted away from the floor at " + t);
                        }
                    }
                    if (t == 134 || t == 154) assertTrue(height < last);
                    last = height;
                } else if (t == 174) assertTrue(axis.y > -.9);
            }
        }
    }

    @Test
    void observerUsesActualPortsAndEightActualLeaves() throws IOException {
        RigAsset rig = rig("do-02");
        double form = BossRigMotion.formTick(4, 0, 0);
        for (int t : new int[] { 36, 54, 72, 90 }) {
            BossPose pose = new BossPose();
            pose.begin("projection", t, t, 48, 0);
            pose.sampleObserver(6, t, 4, 0, 31, false);
            for (int i = 0; i < ObserverMotion.PORTS.length; i++) {
                String name = ObserverMotion.PORTS[i];
                JsonArray pivot = rig.groups.get(name)
                    .getAsJsonArray("pivot");
                Vector3d p = new Vector3d(
                    pivot.get(0)
                        .getAsDouble(),
                    pivot.get(1)
                        .getAsDouble(),
                    pivot.get(2)
                        .getAsDouble());
                new Matrix4d().set(pose.matrix(rig, name, t, form))
                    .transformPosition(p);
                p.mul(-.3, .3, -.3)
                    .add(0, 6.25, 0);
                assertEquals(0, p.distance(ObserverMotion.socket(i, t, new Vector3d())), 1e-6);
            }
        }
        for (int t = 60; t <= 154; t++) {
            if (t > 112 && t != 134 && t != 154) continue;
            BossPose pose = new BossPose();
            pose.begin("final_erasure", t, t, 60, 0);
            pose.sampleObserver(10, t, 4, 0, 31, false);
            for (int k = 0; k < 8; k++) {
                double angle = k * Math.PI / 4;
                Vector3d base = new Vector3d(14.35 * Math.sin(angle), 20 + 14.35 * Math.cos(angle), -9.83);
                Matrix4d blade = new Matrix4d().set(pose.matrix(rig, "shutter_" + k, t, form));
                Vector3d tip = new Vector3d(base).add(10.2 * Math.sin(angle), 10.2 * Math.cos(angle), 0);
                blade.transformPosition(base)
                    .mul(-.3, .3, -.3)
                    .add(0, 6.25, 0);
                blade.transformPosition(tip)
                    .mul(-.3, .3, -.3)
                    .add(0, 6.25, 0);
                pose.renderEye.set(base)
                    .lerp(tip, .5)
                    .add(0, -6.25, 0)
                    .mul(-1, 1, -1);
                assertEquals(0, pose.opacity("shutter_" + k), 1e-6);
                pose.renderEye.y += 10;
                assertEquals(1, pose.opacity("shutter_" + k), 1e-6);
                double outer = t == 154 ? 30 : t == 134 ? 18 : 35 - (t - 60) * 22 / 52D;
                assertEquals(1.5, base.y, 1e-6);
                assertEquals(outer - .6, base.x * Math.sin(angle) + base.z * Math.cos(angle), 1e-6);
                assertEquals(outer - 9, Math.hypot(tip.x, tip.z), .15);
            }
        }
        BossPose flip = new BossPose();
        flip.begin("gravity_inversion", 40, 40, 40, 0);
        flip.sampleObserver(9, 40, 4, 0, 0, false);
        Matrix4d plate = new Matrix4d().set(flip.matrix(rig, "aperture", 40, form))
            .invertAffine();
        plate.mul(new Matrix4d().set(flip.matrix(rig, "pupil", 40, form)));
        assertTrue(plate.m22() < -1);
        ObserverMotion film = new ObserverMotion();
        assertEquals(-17.5, film.front(), 1e-7);
        film.sample("gravity_inversion", 9, 40, 4, 0, 40, 0, 0, false);
        Vector3d source = plate.transformPosition(new Vector3d(0, 20, film.front()));
        assertTrue(source.z < plate.transformPosition(new Vector3d(0, 20, -11.37)).z);
        Matrix4d iris = new Matrix4d();
        assertEquals(-Math.PI / 2, ObserverOptics.bearing(64 << 8, 0, iris), 1e-7);
        assertEquals(0, ObserverOptics.bearing(64 << 8, 0, iris.rotateZ(Math.PI / 2)), 1e-7);
        assertTrue(ObserverMotion.afterimage(5.6) > .4);
        assertEquals(0, ObserverMotion.afterimage(35), 1e-7);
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
            BossPose pose = new BossPose();
            for (int age : new int[] { -3, 0, 2 }) {
                int t = HiveClock.RELEASE + age;
                pose.begin(HiveClock.clip(2), t, t, HiveClock.contact(2, 0), 0);
                pose.sampleHive(2, t, phase, 0, -1);
                Matrix4d muzzle = new Matrix4d().set(pose.matrix(rig, "launcher", t, form));
                Vector3d tip = muzzle.transformPosition(new Vector3d(0, HiveClock.MOUTH_Y, -HiveClock.MOUTH_FORWARD));
                if (age == 0) {
                    assertEquals(0, tip.x, 1e-7);
                    assertEquals(HiveClock.MOUTH_Y, tip.y, 1e-7);
                    assertEquals(-HiveClock.MOUTH_FORWARD, tip.z, 1e-7);
                    assertEquals(1, muzzle.m22(), 1e-7);
                } else assertTrue(tip.z > -HiveClock.MOUTH_FORWARD + .12);
            }
        }
    }

    @Test
    void hiveLowerShuttersReleaseTogetherAndEggsOnlyPulseNearHatching() {
        HiveMotion motion = new HiveMotion();
        for (int age : new int[] { -30, -3, 0, 11, 22 }) {
            int tick = HiveClock.contact(3, 0) + age;
            motion.sample(HiveClock.clip(3), 3, tick, 4, 0, -1);
            for (int i = 0; i < 6; i++) {
                Matrix4d gate = new Matrix4d();
                motion.apply(null, "gate_2_" + i + "_r", "", tick, gate, 0, 0);
                boolean venting = age >= -3 && age <= 11;
                assertEquals(venting, gate.m11() < .96);
                assertEquals(venting, HiveMotion.light(motion, "lamp_2_" + i + "__glow") > .5);
            }
        }
        int end = HiveClock.INCUBATION;
        for (int age = 0; age <= end - 40; age++) assertEquals(0, HiveRetinue.contraction(age));
        assertTrue(HiveRetinue.contraction(end - 8) > .91);
        assertTrue(HiveRetinue.contraction(end - 4) < .24);
        assertEquals(1, HiveRetinue.contraction(end));
    }

    @Test
    void chorusLightsAllGatesAndKeepsTheNextAttackFree() {
        BossPose singing = new BossPose(), idle = new BossPose();
        for (BossPose pose : Arrays.asList(singing, idle)) {
            pose.begin(HiveClock.clip(3), 13, 13, 40, 0);
            pose.sampleHive(3, 13, 4, pose == singing ? 12 : 0, -1);
        }
        for (int i = 0; i < 18; i++) {
            String lamp = "lamp_" + i / 6 + "_" + i % 6 + "__glow";
            assertTrue(singing.radiance("dc-08", lamp) > idle.radiance("dc-08", lamp), lamp);
        }
        assertEquals(40, HiveClock.recovery(10));
        assertEquals(262, HiveClock.end(10));
    }

    @Test
    void hiveWingsFollowTheirLiveSectorsAndPeripheralLightsFailBeforeTheCore() throws IOException {
        RigAsset rig = rig("dc-08");
        BossPose pose = new BossPose();
        for (int skill = 1; skill <= 14; skill++) {
            int first = HiveClock.contact(skill, 0);
            assertEquals(first, BossRigMotion.contact("dc-08", skill));
            assertTrue(rig.hasClip(HiveClock.clip(skill)), HiveClock.clip(skill));
            for (int t = 0; t <= HiveClock.end(skill); t++) {
                pose.begin(BossRigMotion.industrialClip(false, skill), t, t, first, 0);
                pose.sampleHive(skill, t, 4, 0, -1);
                for (int side = -1; side <= 1; side += 2) {
                    for (int row = 0; row < 3; row++) {
                        String bone = "elytron_" + side + "_" + row;
                        Matrix4d wing = new Matrix4d().set(pose.matrix(rig, bone, t, 180));
                        double d = wing.determinant();
                        if (skill != 6) assertEquals(1, d, 1e-7);
                        else assertTrue(d >= .61 && d <= 1.91);
                        assertTrue(wing.equals(new Matrix4d().set(pose.matrix(rig, bone + "__glow", t, 180)), 1e-7));
                        int beat = side > 0 ? 0 : 1;
                        int age = t - HiveClock.contact(6, beat);
                        if (skill == 6 && age >= 0 && age <= 18) {
                            Vector3d tip = wing.transformPosition(
                                new Vector3d(
                                    side * (3.11 - .37 * row + 3.502 - .44 * row),
                                    12.71 - 2.22 * row - 8.408 + 1.09 * row,
                                    1.5 + .49 * row + 2.349 + .26 * row));
                            double a = Math.atan2(-tip.x, -tip.z);
                            String label = bone + "@" + t + " " + tip;
                            assertEquals(HiveClock.wing(beat, age), a, Math.toRadians(16), label);
                            assertTrue(Math.hypot(tip.x, tip.z) > 6 && Math.hypot(tip.x, tip.z) < 11.7, label);
                            assertTrue(tip.y > -.5 && tip.y < 2.1, label);
                        }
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
    void hiveGuardUsesItsLeftArmAndActualShieldWithTheOriginalAlphaMask() throws IOException {
        RigAsset rig = rig("dr-09");
        BossPose pose = new BossPose();
        for (int t = 28; t <= 48; t++) {
            String clip = t < 40 ? "walk" : "idle";
            pose.begin(clip, t, t, 0, 0);
            pose.guard = HiveClock.smooth((t - 31) / 9.);
            Matrix4d shield = new Matrix4d().set(pose.matrix(rig, "shield", t, -1));
            assertEquals(1, shield.determinant(), 1e-6);
            assertTrue(shield.equals(new Matrix4d().set(pose.matrix(rig, "shield__glow", t, -1)), 1e-6));
            if (t >= 40) {
                Vector3d plate = shield.transformPosition(new Vector3d(.599, 1.12, -.55));
                assertTrue(
                    Math.abs(plate.x) < .24 && plate.y > .6 && plate.y < 1.5 && plate.z < -.36,
                    plate.toString());
            }
        }
        int jade = HiveRetinue.plate(0x62868a8e), gold = HiveRetinue.plate(0xffca8f53);
        assertEquals(0x62, jade >>> 24);
        assertTrue((jade >> 8 & 255) > (jade >> 16 & 255));
        assertTrue((gold >> 16 & 255) > (gold >> 8 & 255));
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
                    if (skill != 1 && skill != 9 && skill != 10 && skill != FoundryClock.SUNDER)
                        assertEquals(0, Math.min(r.m31(), l.m31()), 1e-8);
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

    private static Vector3d tooth(BossPose pose, RigAsset rig, int i, int phase, int tick) {
        String name = "crown_" + i;
        double form = BossRigMotion.formTick(phase, 0, 0);
        JsonArray p = rig.groups.get(name)
            .getAsJsonArray("pivot");
        Matrix4d bone = new Matrix4d().set(pose.matrix(rig, name, tick, form));
        Matrix4d glow = new Matrix4d().set(pose.matrix(rig, name + "__glow", tick, form));
        assertTrue(bone.equals(glow, 1e-7), "glow detached from its only tooth " + i);
        return bone.transformPosition(
            new Vector3d(
                p.get(0)
                    .getAsDouble(),
                p.get(1)
                    .getAsDouble(),
                p.get(2)
                    .getAsDouble()));
    }

    @Test
    void everyRoyalGestureKeepsItsSeatAndRemountsTheSameSevenTeeth() throws IOException {
        RigAsset rig = rig("dc-10");
        for (int slot = 1; slot <= 12; slot++) {
            int phase = RoyalTechniques.phase(slot);
            if (phase == 0 || slot == EntitySilentKing.SKILL_THRONE) continue;
            assertEquals(RoyalTechniques.impact(slot, 0), BossRigMotion.contact("dc-10", slot));
            BossPose pose = new BossPose();
            Vector3d[] start = new Vector3d[7];
            double travel = 0, hand = 0;
            for (int tick = 0; tick < RoyalTechniques.length(slot); tick++) {
                command(pose, rig, slot, tick, phase);
                Matrix4d arm = commandBone(pose, rig, "palm_-1", phase, tick);
                hand = Math.max(hand, Math.abs(arm.m10()) + Math.abs(arm.m12()) + Math.abs(arm.m20()));
                for (int i = 0; i < 7; i++) {
                    Vector3d p = tooth(pose, rig, i, phase, tick);
                    if (tick == 0) start[i] = p;
                    if (slot == EntitySilentKing.SKILL_VERDICT && tick == 196) {
                        int offset = i - 3;
                        assertEquals(1.16 * offset, p.x, 1e-6);
                        assertEquals(14.75 - .22 * offset * offset, p.y, 1e-6);
                        assertEquals(-1.16 - .22 * offset * offset, p.z, 1e-6);
                    }
                    double d = start[i].distance(p);
                    travel = Math.max(travel, d);
                    if (tick == RoyalTechniques.length(slot) - 1)
                        assertTrue(d < .01, "missing return " + slot + " #" + i + " distance " + d);
                }
            }
            assertTrue(hand > .06, "no gesture at slot " + slot);
            if (slot != EntitySilentKing.SKILL_VERDICT)
                assertEquals(RoyalFlight.detached(slot), travel > 4.5, "teeth at slot " + slot + " range " + travel);
        }
    }

    @Test
    void fallingToothTrailSoftensOnlyAtTheEyeAndKeepsItsRemoteEnds() {
        double last = 0;
        for (int i = 0; i <= 100; i++) {
            double r = i * .01;
            double alpha = RoyalInk.nailVisibility(r, 1.62, 0, 1.5, 10.1);
            assertEquals(alpha, RoyalInk.nailVisibility(0, 1.62, -r, 1.5, 10.1));
            assertTrue(alpha >= last && alpha <= 1);
            if (i <= 21) assertTrue(alpha < .1);
            last = alpha;
        }
        assertEquals(1, last);
        assertEquals(1, RoyalInk.nailVisibility(0, 1.62, 0, 4, 10.1));
        assertEquals(1, RoyalInk.nailVisibility(0, 14, 0, 1.5, 10.1));
    }

    @Test
    void aToothPassingThroughTheEyeFadesWithItsGlowForThisViewOnly() throws IOException {
        RigAsset rig = rig("dc-10");
        int slot = EntitySilentKing.SKILL_SEAL;
        for (int i = 0; i < 7; i++) {
            String group = "crown_" + i;
            int at = RoyalTechniques.impact(slot, i) + 1;
            BossPose pose = new BossPose();
            command(pose, rig, slot, at, 3);
            Vector3d hit = tooth(pose, rig, i, 3, at);
            assertEquals(1F, pose.opacity(group));
            for (double offset : new double[] { 0, .83, 12 }) {
                command(pose, rig, slot, at, 3);
                pose.view(-hit.x - offset, hit.y, -hit.z);
                assertEquals(0, tooth(pose, rig, i, 3, at).distance(hit), 1e-7);
                float alpha = pose.opacity(group);
                assertEquals(alpha, pose.opacity(group + "__glow"));
                assertEquals(1F, pose.opacity("spine"));
                if (offset == 0) assertEquals(0F, alpha);
                else if (offset > 1) assertEquals(1F, alpha);
                else assertTrue(alpha > 0 && alpha < 1);
            }
        }
    }

    @Test
    void orbitUsesEveryContactPositionInTheSameTiltedPlane() throws IOException {
        RigAsset rig = rig("dc-10");
        int slot = EntitySilentKing.SKILL_ORBIT;
        for (int phase = 3; phase <= 4; phase++) {
            BossPose pose = new BossPose();
            for (int t = RoyalTechniques.impact(slot, 0); t <= RoyalTechniques.end(slot, 0); ++t) {
                command(pose, rig, slot, t, phase);
                Vector3d center = new Vector3d(-RoyalTechniques.wheelX(t), 1.92, -14);
                for (int i = 0; i < 7; i++) {
                    Vector3d p = tooth(pose, rig, i, phase, t).sub(center);
                    assertEquals(1.98, p.length(), 1e-6);
                    assertEquals(0, p.y * Math.sin(RoyalFlight.tilt(t)) - p.z * Math.cos(RoyalFlight.tilt(t)), 1e-6);
                }
            }
        }
    }

    @Test
    void everyDescendingToothPointsDownAtItsActualWarning() throws IOException {
        RigAsset rig = rig("dc-10");
        int slot = EntitySilentKing.SKILL_SEAL;
        for (int i = 0; i < 7; i++) {
            int t = RoyalTechniques.impact(slot, i);
            BossPose pose = new BossPose();
            command(pose, rig, slot, t - 9, 3);
            assertTrue(tooth(pose, rig, i, 3, t - 9).y > 9);
            command(pose, rig, slot, t, 3);
            Vector3d p = tooth(pose, rig, i, 3, t);
            assertEquals(0, p.x, 1e-6);
            assertEquals(2.49, p.y, 1e-6);
            assertEquals(-14, p.z, 1e-6);
            assertTrue(
                new Matrix4d().set(pose.matrix(rig, "crown_" + i, t, 120))
                    .m11() < -1.5);
        }
    }

    @Test
    void wellReleasesFromTheActualFingertipEvenForASideTarget() throws IOException {
        RigAsset rig = rig("dc-10");
        for (int phase = 2; phase <= 4; ++phase) {
            BossPose pose = new BossPose();
            pose.begin(BossRigMotion.kingClip(12), 54, 54, 54, 0);
            pose.sampleCommand(12, 54, phase, 14, 0, 0);
            Vector3d tip = commandBone(pose, rig, "palm_-1", phase, 54)
                .transformPosition(new Vector3d(-1.58381926, 3.36, -2.32446757));
            assertEquals(RoyalTechniques.WELL_HEIGHT, tip.y + .68, .001);
            for (int yaw = -180; yaw < 180; yaw += 15) {
                Vector3d world = new Vector3d(tip).rotateY(Math.toRadians(180 - yaw));
                assertEquals(RoyalTechniques.wellX(yaw), world.x, .001);
                assertEquals(RoyalTechniques.wellZ(yaw), world.z, .001);
            }
        }
    }

    @Test
    void aMissedStarOpensTheChestWithoutTeleportingTheTeeth() throws IOException {
        RigAsset rig = rig("dc-10");
        BossPose cast = new BossPose(), miss = new BossPose();
        int slot = EntitySilentKing.SKILL_CROWN;
        for (int tick = 120; tick < 150; tick++) {
            command(cast, rig, slot, tick, 3);
            miss.begin(tick < 124 ? BossRigMotion.kingClip(slot) : "exposed", tick, tick, 0, 0);
            miss.sampleCommand(slot, tick, 3, 0, -14, 0);
            for (int i = 0; i < 7; i++)
                assertEquals(0, tooth(cast, rig, i, 3, tick).distance(tooth(miss, rig, i, 3, tick)), 1e-6);
        }
        Matrix4d closed = commandBone(cast, rig, "thorax_4", 3, 149);
        Matrix4d open = commandBone(miss, rig, "thorax_4", 3, 149);
        assertTrue(!closed.equals(open, 1e-4));
    }

    @Test
    void summonedSoldierHasALiveKneelingPoseAndReturnsToBindPose() throws IOException {
        RigAsset rig = rig("dr-09");
        assertTrue(!reference(rig, "thigh_r", "kneel", 36).equals(reference(rig, "thigh_r", "kneel", 0), 1e-6));
        for (String name : Arrays.asList("helmet", "shield", "sword", "calf_l", "calf_r")) {
            assertTrue(reference(rig, name, "kneel", 36).equals(reference(rig, name, "death", 36), 1e-6));
            assertEquals(1, reference(rig, name, "kneel", 0).determinant(), 1e-6);
        }
        assertTrue(reference(rig, "visor_light", "kneel", 36).equals(reference(rig, "helmet", "kneel", 36), 1e-6));
    }

    private static Matrix4d commandBone(BossPose pose, RigAsset rig, String name, int phase, int tick) {
        Matrix4d bone = new Matrix4d().set(pose.matrix(rig, name, tick, BossRigMotion.formTick(phase, 0, 0)));
        assertEquals(1, bone.determinant(), 1e-7);
        return bone;
    }

    private static void command(BossPose pose, RigAsset rig, int skill, int tick, int phase) {
        pose.begin(BossRigMotion.kingClip(skill), tick, tick, BossRigMotion.contact("dc-10", skill), 0);
        pose.sampleCommand(skill, tick, phase, 0, -14, 0);
        for (String name : Arrays.asList("seat", "lap", "dais_1")) {
            assertTrue(commandBone(pose, rig, name, phase, tick).equals(new Matrix4d(), 1e-7));
        }
    }

    @Test
    void verdictMatchesThreeColumnsThenRaisesAndClosesBothPalms() throws IOException {
        RigAsset rig = rig("dc-10");
        BossPose pose = new BossPose();
        int skill = EntitySilentKing.SKILL_VERDICT;
        for (int t = 0; t <= 296; t++) {
            command(pose, rig, skill, t, 4);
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
