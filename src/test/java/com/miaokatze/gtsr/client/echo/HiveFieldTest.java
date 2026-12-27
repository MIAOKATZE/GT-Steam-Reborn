// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
            double radius = id == 4 ? 4.75 : 4.25;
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
}
