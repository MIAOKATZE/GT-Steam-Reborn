// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;

final class RoyalInkTest {

    // Centroids of the six top vertices of each DC-10 crown_n__glow, relative to the corresponding rig pivot.
    private static final double[][] TIPS = { { .019213747, 1.536662762, .333145584 },
        { .019212498, 1.619930528, .217855584 }, { .019214582, 1.703198295, .102563918 },
        { .019216667, 1.786466061, -.012729416 }, { .019215418, 1.703198295, .102563918 },
        { .019217502, 1.619930528, .217855584 }, { .019216253, 1.536662762, .333145584 } };

    @Test
    void wheelFollowsAllSevenFinialsAcrossTheApproachPassAndReturn() {
        for (int i = 0; i < TIPS.length; i++) checkPath(EntitySilentKing.SKILL_ORBIT, i, 42, 131);
    }

    @Test
    void nailFollowsTheTipThroughoutEachPlunge() {
        for (int i = 0; i < TIPS.length; i++) {
            int impact = RoyalTechniques.impact(EntitySilentKing.SKILL_SEAL, i);
            checkPath(EntitySilentKing.SKILL_SEAL, i, impact - 9, impact + 7);
        }
    }

    @Test
    void sevenMovingFootprintsRemainExactAcrossFacingAndElevationChanges() {
        int slot = EntitySilentKing.SKILL_SEAL;
        RoyalFlight flight = new RoyalFlight();
        Matrix4d pivot = new Matrix4d();
        Vector3d eye = new Vector3d(0, 2, 18);
        for (int k = 0; k < 16; ++k) {
            double angle = k * Math.PI / 8, fx = Math.sin(angle), fz = Math.cos(angle);
            for (int i = 0; i < 7; ++i) flight.project(i, i * 1.375 - 6, .5 * i, 5.25 - i * 2, fx, fz);
            for (int i = 0; i < 7; ++i) {
                int at = RoyalTechniques.impact(slot, i);
                flight.sample(slot, at, 14 * fx, 14 * fz, -1);
                flight.pose(i, pivot.identity(), eye);
                assertEquals(14 * fx + i * 1.375 - 6, pivot.m30(), 1e-7);
                assertEquals(1.49 + .5 * i, pivot.m31(), 1e-7);
                assertEquals(14 * fz + 5.25 - i * 2, pivot.m32(), 1e-7);
            }
        }
    }

    @Test
    void commandAlternatesWristsAndFansOutOverlappingNails() {
        int slot = EntitySilentKing.SKILL_SEAL;
        BossRigMotion.Command pose = new BossRigMotion.Command();
        RoyalFlight flight = new RoyalFlight();
        flight.sample(slot, 130, 0, -14, 0);
        Vector3d[] points = new Vector3d[7];
        for (int i = 0; i < 7; ++i) {
            int at = RoyalTechniques.impact(slot, i);
            pose.sample(slot, at, 3);
            assertTrue((pose.right.palmPitch - pose.left.palmPitch) * (i % 2 == 0 ? 1 : -1) > 40);
            Matrix4d pivot = new Matrix4d();
            flight.pose(i, pivot, new Vector3d());
            points[i] = pivot.getTranslation(new Vector3d());
            double toFloor = -pivot.m31() / pivot.m11();
            assertEquals(0, pivot.m30() + pivot.m10() * toFloor, 1e-7);
            assertEquals(-14, pivot.m32() + pivot.m12() * toFloor, 1e-7);
            for (int j = 0; j < i; ++j) assertTrue(points[i].distance(points[j]) > .65);
        }
    }

    @Test
    void threeStairsArePressedOnTheirOwnContactWithIncreasingReach() {
        BossRigMotion.Command pose = new BossRigMotion.Command();
        int slot = EntitySilentKing.SKILL_SWEEP;
        double previous = Double.POSITIVE_INFINITY;
        for (int i = 0; i < RoyalTechniques.count(slot); ++i) {
            int hit = RoyalTechniques.impact(slot, i);
            pose.sample(slot, hit, 2);
            double wrist = pose.left.palmPitch, drop = pose.left.pitch;
            assertTrue(drop < previous && pose.nod < 0);
            previous = drop;
            for (double offset : new double[] { -4, 4 }) {
                pose.sample(slot, hit + offset, 2);
                assertTrue(pose.left.palmPitch > wrist && pose.left.pitch > drop);
            }
        }
    }

    @Test
    void theEdictFoldsBeforeTheGuardShieldExpires() {
        int slot = EntitySilentKing.SKILL_EDICT;
        BossRigMotion.Command pose = new BossRigMotion.Command();
        pose.sample(slot, 24, 4);
        assertEquals(1, pose.spread);
        pose.sample(slot, RoyalTechniques.WAKE, 4);
        assertEquals(0, pose.spread);
        assertEquals(0, pose.left.pitch);
        assertEquals(0, pose.right.pitch);
        assertTrue(RoyalTechniques.WAKE < RoyalTechniques.length(slot));
    }

    @Test
    void pinLightTracksTheSameStaggeredExtractionAsTheBuriedTooth() {
        int slot = EntitySilentKing.SKILL_SEAL;
        RoyalFlight flight = new RoyalFlight();
        int last = RoyalTechniques.impact(slot, 6);
        for (int i = 0; i < 7; i++) {
            int start = last + 11 + i;
            assertEquals(0, RoyalFlight.nailRelease(i, start));
            assertEquals(1, RoyalFlight.nailRelease(i, start + 15));
            for (double time = start; time <= start + 15; time += .5) {
                double release = RoyalFlight.nailRelease(i, time);
                flight.sample(slot, time, 0, -14, 0);
                Matrix4d joint = new Matrix4d();
                flight.pose(i, joint, new Vector3d());
                double high = 11.9 - .16 * (i - 3) * (i - 3) + .5 * Math.sin(time * .06 + i);
                assertEquals(2.49 + (high - 2.49) * release, joint.m31(), 1e-7);
            }
        }
    }

    private static void checkPath(int slot, int index, int start, int end) {
        RoyalInk ink = new RoyalInk();
        RoyalInk.Knot knot = new RoyalInk.Knot();
        RoyalFlight rig = new RoyalFlight();
        Matrix4d joint = new Matrix4d();
        Vector3d tip = new Vector3d(), eye = new Vector3d(0, 1.62, -4);
        double[] p = TIPS[index];
        for (int sample = 0; sample < 4; sample++) {
            double yaw = .91 + 1.42 * sample, fx = Math.sin(yaw), fz = Math.cos(yaw);
            double distance = 4 + 8 * sample, floor = 1.65 * sample - 2;
            for (double t = start; t <= end; t += .25) {
                rig.sample(slot, t, distance * fx, distance * fz, floor);
                rig.pose(index, joint.identity(), eye);
                joint.transformPosition(p[0], p[1], p[2], tip);
                ink.tip(knot, slot, index, t, distance);
                // Transform the scene-space light back into the independently oriented rig.
                double z = knot.p.z + distance;
                assertEquals(tip.x, fz * knot.p.x + fx * z, .00001);
                assertEquals(tip.y, knot.p.y + floor, .00001);
                assertEquals(tip.z, fz * z - fx * knot.p.x, .00001);
                assertEquals(1, knot.axis.length(), 1e-10);
                joint.transformDirection(0, 1, 0, tip)
                    .normalize();
                assertEquals(tip.x, fz * knot.axis.x + fx * knot.axis.z, 1e-10);
                assertEquals(tip.y, knot.axis.y, 1e-10);
                assertEquals(tip.z, fz * knot.axis.z - fx * knot.axis.x, 1e-10);
            }
        }
    }

    @Test
    void nearWheelFadesContinuouslyEvenOnTheTextureFallback() {
        double previous = 0;
        for (int i = 0; i <= 200; i++) {
            double distance = i * .01;
            double alpha = RoyalInk.wheelVisibility(distance * distance);
            if (i < 44) assertEquals(0, alpha);
            if (i >= 150) assertEquals(1, alpha);
            assertTrue(previous <= alpha && alpha - previous < .02);
            previous = alpha;
        }
    }
}
