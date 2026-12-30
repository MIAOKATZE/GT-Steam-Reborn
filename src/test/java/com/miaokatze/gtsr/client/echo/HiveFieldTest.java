// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;

class HiveFieldTest {

    @Test
    void mortarCloudsRetainTheirEdgeAndAirborneSporesUntilContactEnds() {
        BossFieldMesh mesh = new BossFieldMesh((x, y, z) -> y);
        mesh.eye(0, 90, -22);
        CombatEffects.Signal signal = new CombatEffects.Signal();
        signal.stage = 1;
        for (int id : new int[] { 4, 14 }) {
            signal.skill = id;
            signal.duration = HiveClock.span(id, 0, 1);
            double radius = 6.5;
            signal.geometry = new CombatGeometry(CombatGeometry.POINT, 0, 84, 14, 0, -1.7, radius, 0);
            for (boolean low : new boolean[] { true, false }) {
                for (int tick = 0; tick < signal.duration; tick++) {
                    HiveField.build(mesh, null, signal, tick, low);
                    int rim = 0, spores = 0;
                    for (int i = 0; i < mesh.size; i++) {
                        double r = Math.hypot(mesh.x[i], mesh.z[i] - 14);
                        if (r > radius - .45 && mesh.alpha[i] > .4) rim++;
                        if (mesh.y[i] > 84.55 && mesh.alpha[i] > .19) spores++;
                    }
                    assertTrue(mesh.size <= (low ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT));
                    assertTrue(rim >= 10, "missing live edge H" + id + " at " + tick);
                    assertTrue(spores >= 3, "missing live cloud H" + id + " at " + tick);
                }
                HiveField.build(mesh, null, signal, signal.duration, low);
                assertEquals(0, mesh.size);
            }
        }
    }

    @Test
    void theSeekerShadowClosesWhileThePodHoversAndTheOuterWarningStaysFixed() {
        BossFieldMesh mesh = new BossFieldMesh((x, y, z) -> y);
        mesh.eye(0, 90, -22);
        CombatEffects.Signal s = new CombatEffects.Signal();
        s.stage = 0;
        s.skill = 14;
        s.geometry = new CombatGeometry(CombatGeometry.POINT, 0, 84, 14, 1.05, -1.8, 6.5, 0);
        for (boolean low : new boolean[] { true, false }) {
            for (int beat = 0; beat < 6; beat++) {
                s.direction = beat;
                s.duration = HiveClock.span(14, beat, 0);
                double previous = Double.MAX_VALUE;
                for (int age = -13; age < 0; age++) {
                    HiveField.build(mesh, null, s, s.duration + age, low);
                    assertTrue(mesh.size <= (low ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT));
                    double rim = 0, shadow = 0;
                    for (int i = 0; i < mesh.size; i++) {
                        if (mesh.y[i] > 84.3) continue;
                        double r = Math.hypot(mesh.x[i], mesh.z[i] - 14);
                        if (mesh.rgb[i] == 0x16372b) shadow = Math.max(shadow, r);
                        rim = Math.max(rim, r);
                    }
                    assertTrue(shadow > 1 && shadow <= previous + 1E-6);
                    if (age == -13) assertTrue(shadow > 3);
                    if (age >= -7) assertTrue(shadow < 1.3);
                    assertEquals(6.5, rim, .01);
                    previous = shadow;
                }
            }
        }
    }
}
