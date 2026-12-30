// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;

class HiveMotionTest {

    private final HiveMotion motion = new HiveMotion();

    private Matrix4d pose(int skill, double tick) {
        Matrix4d out = new Matrix4d();
        String clip = HiveClock.clip(skill);
        motion.sample(clip, skill, tick, 4, 12, -1);
        motion.apply(null, "body", clip, tick, out, 0, 0);
        return out;
    }

    @Test
    void theBodyCarriesEveryWindupAndRecoversBeforeTheNextOrdinaryCast() {
        Vector3d crown = new Vector3d(2.48, 5.56, -4.29);
        for (int id = 1; id <= 14; id++) {
            double travel = 0;
            int first = HiveClock.contact(id, 0);
            for (int t = 0; t <= first; t++) {
                Matrix4d body = pose(id, t);
                assertEquals(1, body.determinant(), 1E-7);
                travel = Math.max(
                    travel,
                    body.transformPosition(new Vector3d(crown))
                        .distance(crown));
            }
            assertTrue(travel > 1.25, "no visible crown motion before H" + id);
            // H5 and H10 hand the pose to the next cast on the discharge itself.
            if (id == 5 || id == HiveClock.CHORUS) continue;
            assertTrue(pose(id, HiveClock.recovery(id)).equals(new Matrix4d(), 1E-7), "residual H" + id);
        }
    }

    @Test
    void everyProjectilePortReturnsToItsLockedFrameIncludingOffAxisVolleys() {
        for (int id : new int[] { 2, 4, 13, 14 }) {
            for (int beat = 0; HiveClock.contact(id, beat) >= 0; beat++) {
                if (id == 2 && beat > 0) continue;
                int tick = id == 2 ? HiveClock.RELEASE : HiveClock.contact(id, beat) - HiveClock.lead(id);
                assertTrue(pose(id, tick).equals(new Matrix4d(), 1E-7), "H" + id + " at " + tick);
                assertFalse(pose(id, tick + 5).equals(new Matrix4d(), .01), "no recoil H" + id);
                for (int degrees = 0; degrees < 360; degrees += 30) {
                    double angle = Math.toRadians(degrees);
                    Vector3d port = motion.emission(id, tick, angle)
                        .transformPosition(new Vector3d(0, HiveClock.MOUTH_Y, -HiveClock.MOUTH_FORWARD));
                    assertEquals(HiveClock.MOUTH_Y, port.y, 1E-7);
                    assertEquals(HiveClock.MOUTH_FORWARD * Math.sin(angle), port.x, 1E-7);
                    assertEquals(HiveClock.MOUTH_FORWARD * Math.cos(angle), port.z, 1E-7);
                }
            }
        }
    }

    private Matrix4d joint(int id, double tick, String name) {
        Matrix4d out = new Matrix4d();
        String clip = HiveClock.clip(id);
        motion.sample(clip, id, tick, 4, 0, -1);
        motion.apply(null, name, clip, tick, out, 0, 0);
        return out;
    }

    @Test
    void dorsalSacsAlternateForSixSeekersButTraverseForTheSevenMortars() {
        for (int id : new int[] { 4, 14 }) {
            int count = id == 14 ? 6 : 7;
            for (int i = 0; i < count; i++) {
                int launch = HiveClock.contact(id, i) - HiveClock.lead(id);
                double left = joint(id, launch, "dorsal_1").m31(), right = joint(id, launch, "dorsal_-1").m31();
                int side = id == 14 ? 1 - 2 * (i & 1) : Integer.compare(3, i);
                if (side == 0) assertEquals(left, right, 1E-7);
                else assertTrue(side * (left - right) > (id == 14 ? 1.5 : .45), "H" + id + " volley " + i);
            }
        }
    }

    @Test
    void onlyTheGuardDoorOnTheMarchingSideDropsAndWidens() {
        for (int wave = 0; wave < 2; wave++) {
            int beat = HiveClock.contact(11, wave);
            Matrix4d bay = joint(11, beat, wave == 0 ? "chamber_2_1" : "chamber_2_5");
            Matrix4d opposite = joint(11, beat, wave == 0 ? "chamber_2_5" : "chamber_2_1");
            assertTrue(bay.m31() < -1.8 && bay.m00() > 1.8);
            assertTrue(opposite.m31() > -.5 && opposite.m00() < 1.2);
        }
    }

    @Test
    void theMouthReturnsToTheActualBarbAnchorBeforeEveryVolley() {
        for (int i = 0; HiveClock.contact(13, i) >= 0; i++) {
            int launch = HiveClock.contact(13, i) - HiveClock.lead(13);
            assertTrue(joint(13, launch - 7, "launcher").m32() < -.8);
            assertEquals(0, joint(13, launch, "launcher").m32(), 1E-7);
        }
    }

    @Test
    void workerRowsLightTheRearGatesThenTheMatchingFrontPair() {
        for (int wave = 0; wave < 4; wave++) {
            int beat = HiveClock.contact(12, wave);
            for (int lane = 0; lane < 6; lane++) {
                int row = (wave + lane) % 3;
                double tick = beat - 4 + 1.35 * lane;
                motion.sample(HiveClock.clip(12), 12, tick, 4, 0, -1);
                String lamp = "lamp_" + row + "_";
                int column = lane < 3 ? 2 : 1;
                assertEquals(1, HiveMotion.light(motion, lamp + column), 1E-6);
                assertEquals(1, HiveMotion.light(motion, lamp + (6 - column)), 1E-6);
                assertTrue(HiveMotion.light(motion, lamp + (3 - column)) < .86);
            }
        }
    }

    @Test
    void broodAndTideUseTheShuttersForTheirOwnWave() {
        for (int id : new int[] { 1, 7, 8 }) {
            for (int i = 0; HiveClock.contact(id, i) >= 0; i++) {
                int tick = HiveClock.contact(id, i) - HiveClock.lead(id);
                motion.sample(HiveClock.clip(id), id, tick, 4, 0, -1);
                int row = id == 7 ? 2 : id == 8 ? i % 3 : 0;
                String lamp = "lamp_" + row + "_";
                assertEquals(id != 1 || i != 2, HiveMotion.light(motion, lamp + 1) > .8);
                assertEquals(id != 1 || i != 1, HiveMotion.light(motion, lamp + 5) > .8);
                if (id == 7) {
                    motion.sample(HiveClock.clip(id), id, tick - 9, 4, 0, -1);
                    assertTrue(HiveMotion.light(motion, "lamp_0_0") > HiveMotion.light(motion, "lamp_2_0"));
                }
            }
        }
    }

    @Test
    void theLoweredWingDragsItsMembraneAndReversesAsTheTipLifts() {
        for (int beat = 0; beat < 2; beat++) {
            int tick = HiveClock.contact(6, beat);
            String wing = beat == 0 ? "veil_1_0" : "veil_-1_0";
            String other = beat == 0 ? "veil_-1_0" : "veil_1_0";
            assertTrue(joint(6, tick + 8, wing).m12() > .13);
            assertTrue(joint(6, tick + 22, wing).m12() < -.06);
            assertEquals(0, joint(6, tick + 8, other).m12(), 1E-7);
        }
    }
}
