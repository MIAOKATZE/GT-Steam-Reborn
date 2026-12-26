// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;

class TechniqueTakesTest {

    @Test
    void allPairedAndPersonalViewsParseBeforeTheClientsAreStarted() {
        for (int i = 0; i < TechniqueTakes.size(); i++) {
            RoyalTake spectator = TechniqueTakes.take(i);
            JsonObject setup = new JsonObject();
            setup.addProperty("index", i);
            RoyalTake player = TechniqueTakes.take(setup);
            assertNull(player.eye);
            assertEquals(spectator.skill, player.skill);
            assertEquals(spectator.phase, player.phase);
            assertEquals(spectator.end, player.end);
            float fov = TechniqueTakes.spectatorFov(i);
            assertTrue(fov >= 30 && fov <= 110);
            for (int age = 0; age <= player.end; age++) {
                assertTrue(Math.abs(TechniqueTakes.spectatorPitch(spectator, age)) < 90);
            }
        }
    }
}
