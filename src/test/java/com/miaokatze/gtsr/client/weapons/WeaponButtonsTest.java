// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.client.weapons.PortableWeaponClient.Buttons;

class WeaponButtonsTest {

    @Test
    void onlyAnUninterruptedReleaseCanFireACharged1017() {
        for (int mask = 0; mask < 8; mask++) {
            Buttons buttons = new Buttons();
            for (int tick = 0; tick < 100; tick++) {
                assertTrue(buttons.end(true, false, true, false));
                assertTrue(buttons.firing);
                assertFalse(buttons.cancel);
            }
            buttons.begin((mask & 1) == 0, true, false);
            if ((mask & 2) != 0) buttons.interrupt(); // GUI opened and closed within one tick
            boolean sendRelease = buttons.end((mask & 4) == 0, false, false, false);
            assertEquals(mask == 0, sendRelease);
            assertEquals(mask != 0, buttons.cancel);
            assertFalse(buttons.firing);
            assertTrue(buttons.end(true, false, true, false));
            assertFalse(buttons.cancel);
            assertTrue(buttons.firing);
        }
    }

    @Test
    void eachButtonMustBeReleasedIndependentlyAfterCameraControl() {
        for (int held = 0; held < 4; held++) {
            Buttons buttons = new Buttons();
            boolean left = (held & 1) != 0, right = (held & 2) != 0;
            buttons.end(true, false, true, true);
            assertFalse(buttons.end(false, false, left, right));
            assertTrue(buttons.cancel);
            for (int tick = 0; tick < 20; tick++) {
                assertFalse(buttons.begin(false, left, right));
                assertFalse(buttons.end(false, false, left, right));
                assertFalse(buttons.cancel);
            }
            assertEquals(!right, buttons.begin(true, true, true));
            assertTrue(buttons.end(true, false, true, true));
            assertEquals(!left, buttons.firing);
            assertEquals(!right, buttons.focusing);
            assertFalse(buttons.begin(true, false, false));
            assertTrue(buttons.end(true, false, true, true));
            assertTrue(buttons.firing);
            assertTrue(buttons.focusing);
        }
    }

    @Test
    void aFastRepressBetweenSamplesRearmsOnlyThatButton() {
        Buttons buttons = new Buttons();
        buttons.end(false, false, true, true);
        assertFalse(buttons.begin(true, true, true));
        buttons.released(0);
        assertTrue(buttons.end(true, false, true, true));
        assertTrue(buttons.firing);
        assertFalse(buttons.focusing);
    }

    @Test
    void switchingGunsStillCancelsThePreviousSlotBeforeSendingNewControls() {
        Buttons buttons = new Buttons();
        buttons.end(true, false, true, false);
        assertTrue(buttons.end(true, true, false, true));
        assertTrue(buttons.cancel);
        assertFalse(buttons.firing);
        assertTrue(buttons.focusing);
    }
}
