// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.client.echo.BossFieldMesh.Style;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;

class FoundryContactTest {

    private static final CombatGeometry DIE = new CombatGeometry(CombatGeometry.CIRCLE, 0, 84, 9, 0, 0, 8, 0);
    private static final CombatGeometry WAVE = new CombatGeometry(CombatGeometry.RING, 0, 84, 9, 0, 0, 14, 5.5);
    private static final CombatGeometry SKIDS = FoundryClock.shoulder(0, 84, 0, 0, 1, 0);
    private static final CombatGeometry GIRDER = new CombatGeometry(CombatGeometry.LINE, 0, 84, -3, 0, 35, 9, 0);

    @Test
    void onlyTheDieSkidsAndGirderEmitHotScale() {
        for (int skill = 1; skill <= FoundryClock.SUNDER; skill++) {
            assertEquals(skill == 1, FoundryContact.accepts(skill, DIE));
            assertEquals(skill == 2 || skill == FoundryClock.SUNDER, FoundryContact.accepts(skill, SKIDS));
        }
        assertTrue(FoundryContact.accepts(1, WAVE));
        assertFalse(FoundryContact.accepts(2, WAVE));
    }

    @Test
    void everyImpactFrameFitsItsBudgetAndLeavesTheLockedFloorInsideTheServerShape() {
        BossFieldMesh m = new BossFieldMesh((x, y, z) -> y);
        m.eye(-23, 89, -8);
        for (int skill : new int[] { 1, 2, FoundryClock.SUNDER }) for (boolean low : new boolean[] { true, false }) {
            CombatGeometry g = skill == 1 ? DIE : skill == 2 ? SKIDS : GIRDER;
            int span = skill == 2 ? FoundryClock.CHARGE_STEPS + 1 : 10;
            for (int frame = 0; frame < 4 * span; frame++) {
                m.build(Style.FOUNDRY, g, skill, 1, frame * .25, span, low, 0);
                assertTrue(m.size <= (low ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT));
                assertTrue(m.size > m.solid && m.solid > m.fill);
                assertEquals(0, m.size % 3);
                boolean bright = false;
                for (int i = 0; i < m.size; i++) {
                    assertTrue(Double.isFinite(m.x[i] + m.y[i] + m.z[i]) && m.alpha[i] >= 0 && m.alpha[i] <= 1);
                    if (i < m.solid) {
                        double z = m.z[i] + (g.z + .5 * (g.tz - g.z) - m.z[i]) * 1e-7;
                        assertTrue(g.contains(m.x[i] * .9999999, g.y, skill == 1 ? m.z[i] + (9 - m.z[i]) * 1e-7 : z));
                    } else if (m.rgb[i] == 0xFFF5BD && m.alpha[i] > .34) bright = true;
                }
                if (frame <= 12) assertTrue(bright);
            }
            m.build(Style.FOUNDRY, g, skill, 1, span, span, low, 0);
            assertEquals(0, m.size);
        }
    }

    @Test
    void theAnnularImpactLeavesTheBoreFreeAndRetainsBothEdges() {
        BossFieldMesh m = new BossFieldMesh((x, y, z) -> y);
        m.eye(-23, 89, -8);
        for (boolean low : new boolean[] { true, false }) for (int stage = 0; stage <= 1; stage++) {
            m.build(Style.FOUNDRY, WAVE, 1, stage, 3, stage == 0 ? 18 : 10, low, 1);
            assertTrue(m.size <= (low ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT));
            double near = Double.MAX_VALUE, far = 0;
            for (int i = 0; i < m.size; i++) {
                double r = Math.hypot(m.x[i], m.z[i] - WAVE.z);
                near = Math.min(near, r);
                far = Math.max(far, r);
            }
            assertEquals(WAVE.inner, near, 1E-6);
            assertEquals(WAVE.radius, far, 1E-6);
        }
    }

    @Test
    void evenMinimalParticlesReadAsThreeDifferentImpacts() {
        BossFieldMesh m = new BossFieldMesh((x, y, z) -> y);
        m.eye(-23, 89, -8);
        m.build(Style.FOUNDRY, DIE, 1, 1, 3, 10, true, 0);
        boolean lofted = false;
        for (int i = m.solid; i < m.size; i++) lofted |= m.y[i] > DIE.y + 1.4 && m.alpha[i] > .2;
        assertTrue(lofted);
        m.build(Style.FOUNDRY, SKIDS, 2, 1, 19, 31, true, 0);
        boolean trailing = false;
        for (int i = m.solid; i < m.size; i++) trailing |= m.z[i] < -1 && m.y[i] > SKIDS.y + .25 && m.alpha[i] > .2;
        assertTrue(trailing);
        m.build(Style.FOUNDRY, GIRDER, FoundryClock.SUNDER, 1, 1.75, 10, true, 0);
        int sides = 0;
        for (int i = m.solid; i < m.size; i++) {
            if (m.y[i] > GIRDER.y + .5 && m.alpha[i] > .2 && Math.abs(m.x[i]) > 3.85) sides |= m.x[i] < 0 ? 1 : 2;
        }
        assertEquals(3, sides);
    }

    @Test
    void crossingHotScaleDimsOnlyNearTheEyeAndKeepsTheFarEdge() {
        BossFieldMesh m = new BossFieldMesh((x, y, z) -> y);
        m.eye(-23, 89, -8);
        m.build(Style.FOUNDRY, GIRDER, FoundryClock.SUNDER, 1, 2, 10, false, 0);
        int count = m.size;
        float[] observer = m.alpha.clone();
        m.eye(7.5, 85.62, 11);
        m.build(Style.FOUNDRY, GIRDER, FoundryClock.SUNDER, 1, 2, 10, false, 0);
        assertEquals(count, m.size);
        boolean dim = false, far = false;
        for (int i = 0; i < count; i++) {
            assertTrue(m.alpha[i] <= observer[i]);
            if (i < m.solid) assertEquals(observer[i], m.alpha[i]);
            if (m.x[i] > 3 && m.y[i] > 84.5 && observer[i] - m.alpha[i] > .3) dim = true;
            if (m.x[i] < -3 && m.y[i] > 84.5 && m.alpha[i] > .45) far = true;
        }
        assertTrue(dim && far);
    }
}
