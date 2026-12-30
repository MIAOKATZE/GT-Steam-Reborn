// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import com.google.gson.JsonArray;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;

public class CourtMotionTest {

    private static final String[] RINGS = { "meridian", "horizon", "fold_axis" };

    private static RigAsset rig() throws IOException {
        byte[] triangle = "v 0 0 0\nv 1 0 0\nv 0 1 0\nvt 0 0\ng root\nf 1/1 2/1 3/1\n".getBytes(StandardCharsets.UTF_8);
        return new RigAsset(
            "gtsr",
            "do-01",
            path -> path.getResourcePath()
                .endsWith(".obj") ? new ByteArrayInputStream(triangle)
                    : CourtMotionTest.class.getResourceAsStream("/assets/gtsr/" + path.getResourcePath()));
    }

    private static Matrix4d frame(RigAsset rig, BossPose pose, String group, int t) {
        return new Matrix4d().set(pose.matrix(rig, group, t, 180));
    }

    private static Vector3d pivot(RigAsset rig, BossPose pose, String group, int t) {
        JsonArray p = rig.groups.get(group)
            .getAsJsonArray("pivot");
        Vector3d pivot = new Vector3d(
            p.get(0)
                .getAsDouble(),
            p.get(1)
                .getAsDouble(),
            p.get(2)
                .getAsDouble());
        return frame(rig, pose, group, t).transformPosition(pivot);
    }

    private static double radius(RigAsset rig, String ring, int slot, int t) {
        BossPose pose = new BossPose();
        pose.begin(CourtClock.clip(slot), t, t, CourtClock.contact(slot, 0), 0);
        pose.sampleCourt(slot, t, 180);
        Vector3d center = pivot(rig, pose, ring, t);
        double sum = 0;
        for (int i = 0; i < 3; i++) sum += center.distance(pivot(rig, pose, ring + "_stratum_" + i, t));
        return sum / 3;
    }

    @Test
    public void shardsContractAtArrestAndBreatheWithTheThreePressureBeats() throws IOException {
        RigAsset rig = rig();
        for (String ring : RINGS) {
            double open = radius(rig, ring, CourtClock.STASIS, 0);
            for (int t = CourtClock.STOP; t <= CourtClock.RESUME; t++)
                assertTrue(radius(rig, ring, CourtClock.STASIS, t) < open, ring + " at " + t);
            double outside = radius(rig, ring, CourtClock.SURGE, 98);
            assertTrue(radius(rig, ring, CourtClock.SURGE, 60) + 3 < outside);
            assertTrue(radius(rig, ring, CourtClock.SURGE, 136) + 3 < outside);
        }
    }

    @Test
    public void crossSlantsInOppositeDirectionsAndBoilSuppressesTheRims() throws IOException {
        RigAsset rig = rig();
        BossPose pose = new BossPose();
        for (int i = 0; i < 3; i++) {
            int t = CourtClock.contact(CourtClock.CROSS, i);
            pose.begin(CourtClock.clip(CourtClock.CROSS), t, t, 58, 0);
            pose.sampleCourt(CourtClock.CROSS, t, 180);
            assertEquals(i - 1, Math.signum(frame(rig, pose, "root", t).m01()), 1e-6);
        }
        pose.begin(CourtClock.clip(CourtClock.BOIL), 44, 44, CourtClock.BOIL_START, 0);
        pose.sampleCourt(CourtClock.BOIL, 44, 180);
        for (String ring : RINGS) assertTrue(pose.radiance("do-01", ring) < .4F);
    }

    @Test
    public void originalThreeRingsRemainHollowAcrossEveryAction() throws IOException {
        RigAsset rig = rig();
        assertEquals(32, rig.groups.size());
        assertFalse(rig.groups.containsKey("reliquary"));
        assertFalse(rig.groups.containsKey("archon_0"));
        BossPose pose = new BossPose();
        for (int slot = 1; slot <= CourtClock.TIDE; slot++) {
            String clip = CourtClock.clip(slot);
            assertTrue(rig.hasClip(clip), clip);
            int first = CourtClock.contact(slot, 0);
            assertEquals(first, BossRigMotion.contact("do-01", slot));
            for (int t = 0; t <= CourtClock.end(slot); t += 2) {
                pose.begin(clip, t, t, first, 0);
                pose.sampleCourt(slot, t, 180);
                Vector3d origin = frame(rig, pose, "root", t)
                    .transformPosition(new Vector3d(-.7013157580529158, 21.920124623103955, -1.0492294373042481));
                assertEquals(0, origin.length(), 1e-6);
                for (String ring : RINGS) for (int i = 0; i < 3; ++i) {
                    String shard = ring + "_stratum_" + i;
                    Matrix4d surface = frame(rig, pose, shard, t);
                    assertEquals(1, surface.determinant3x3(), 1e-6);
                    assertTrue(surface.equals(frame(rig, pose, shard + "__glow", t), 1e-6));
                    float glow = pose.radiance("do-01", shard + "__glow");
                    assertTrue(glow > 0 && glow <= 1.4F);
                }
            }
        }
    }

    @Test
    public void riftHoldsTheFinalPoseForOneHundredTicks() throws IOException {
        RigAsset rig = rig();
        BossPose pose = new BossPose();
        Matrix4d[] frozen = new Matrix4d[3];
        for (int t = 200; t <= 300; ++t) {
            pose.begin("rift_storm", t, t, 84, 0);
            pose.sampleCourt(CourtClock.RIFT, t, 180);
            for (int k = 0; k < 3; ++k) {
                Matrix4d next = frame(rig, pose, RINGS[k] + "_stratum_1", t);
                if (t == 200) frozen[k] = next;
                else assertTrue(frozen[k].equals(next, 1e-8));
            }
        }
    }

    @Test
    public void foldAndStasisMoveAllRimsAndTheDeathClipScattersEveryShard() throws IOException {
        RigAsset rig = rig();
        for (int slot : new int[] { CourtClock.FOLD, CourtClock.STASIS }) {
            BossPose pose = new BossPose();
            int contact = CourtClock.contact(slot, 0);
            pose.begin(CourtClock.clip(slot), 0, 0, contact, 0);
            pose.sampleCourt(slot, 0, 180);
            Matrix4d[] idle = new Matrix4d[3];
            for (int i = 0; i < 3; ++i) idle[i] = frame(rig, pose, RINGS[i], 0);
            pose.begin(CourtClock.clip(slot), contact, contact, contact, 0);
            pose.sampleCourt(slot, contact, 180);
            for (int i = 0; i < 3; ++i) {
                assertFalse(frame(rig, pose, RINGS[i], contact).equals(idle[i], .09));
                assertTrue(pose.radiance("do-01", RINGS[i]) > .95F);
            }
        }
        BossPose pose = new BossPose();
        pose.begin("death", 96, 96, 0, 0);
        pose.sampleCourt(0, 96, 180);
        for (String ring : RINGS) for (int i = 0; i < 3; ++i)
            assertFalse(frame(rig, pose, ring, 96).equals(frame(rig, pose, ring + "_stratum_" + i, 96), .5));
    }
}
