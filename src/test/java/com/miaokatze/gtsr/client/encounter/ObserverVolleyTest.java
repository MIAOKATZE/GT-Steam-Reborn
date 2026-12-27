// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverPattern;

class ObserverVolleyTest {

    @Test
    void allFifteenTipsLeaveTheirMirrorsAndStopOnTheLockedRow() {
        int skill = ObserverClock.VOLLEY;
        Vector3d port = new Vector3d(), tip = new Vector3d();
        for (int k = 0; k < ObserverClock.count(skill, 4); k++) {
            int hit = ObserverClock.contact(skill, k);
            for (int i = 0; i < 5; i++) {
                double x = ObserverPattern.column(k, i);
                ObserverMotion.socket(i, hit - 12, port)
                    .add(0, 0, -14);
                ObserverFields.tip(port, x, ObserverFields.travel(-12), tip);
                assertEquals(0, tip.distance(port), 1e-8);
                double height = tip.y;
                for (int frame = -47; frame <= 0; frame++) {
                    ObserverFields.tip(port, x, ObserverFields.travel(frame * .25), tip);
                    assertTrue(tip.y < height);
                    height = tip.y;
                }
                assertEquals(x, tip.x, 1e-8);
                assertEquals(0, tip.z, 1e-8);
                assertTrue(tip.y > 0 && tip.y < .2);
                assertTrue(ObserverPattern.contains(skill, hit, tip.x, tip.z));
                assertFalse(ObserverPattern.contains(skill, hit - 1, tip.x, tip.z));
                assertFalse(ObserverPattern.contains(skill, hit + 1, tip.x, tip.z));
                assertEquals(1, ObserverFields.travel(4), 1e-8);
            }
        }
    }
}
