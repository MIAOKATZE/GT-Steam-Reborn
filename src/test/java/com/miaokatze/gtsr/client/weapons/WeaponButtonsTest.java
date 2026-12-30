// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.client.weapons.PortableWeaponClient.Buttons;

class WeaponButtonsTest {

    @Test
    void onlyAnUninterruptedReleaseCanFireACharged1017() {
        for (int mask = 0; mask < 64; mask++) {
            Buttons buttons = new Buttons();
            buttons.mouse(0, true, false);
            for (int tick = 0; tick < 100; tick++) {
                assertTrue(buttons.end(true, false, true, false));
                assertTrue(buttons.firing);
                assertFalse(buttons.cancel);
            }
            buttons.begin((mask & 1) == 0, false);
            if ((mask & 16) == 0) buttons.mouse(0, false, (mask & 32) != 0);
            if ((mask & 2) != 0) buttons.interrupt(); // GUI opened and closed within one tick
            boolean sendRelease = buttons.end((mask & 4) == 0, (mask & 8) != 0, false, false);
            assertEquals(mask == 0, sendRelease);
            assertEquals(mask != 0, buttons.cancel);
            assertFalse(buttons.firing);
            buttons.mouse(0, true, false);
            assertTrue(buttons.end(true, false, true, false));
            assertFalse(buttons.cancel);
            assertTrue(buttons.firing);
        }
    }

    @Test
    void aCompleteTapBetweenSamplesOwnsOneTickUnlessControlWasLost() {
        for (int mask = 0; mask < 32; mask++) {
            Buttons buttons = new Buttons();
            buttons.end(true, false, false, false);
            buttons.mouse(0, true, (mask & 1) != 0);
            buttons.mouse(0, false, (mask & 2) != 0);
            if ((mask & 4) != 0) buttons.interrupt();
            buttons.end((mask & 8) == 0, (mask & 16) != 0, false, false);
            assertEquals(mask == 0, buttons.firing);
            assertTrue(buttons.end(true, false, false, false));
            assertFalse(buttons.firing);
        }
    }

    @Test
    void eachButtonMustBeReleasedIndependentlyAfterLosingControlOrSwitchingSlots() {
        for (boolean switched : new boolean[] { true, false }) {
            verifyHandoff(switched);
        }
    }

    private void verifyHandoff(boolean switched) {
        for (int held = 0; held < 4; held++) {
            Buttons buttons = new Buttons();
            boolean left = (held & 1) != 0, right = (held & 2) != 0;
            buttons.mouse(0, true, false);
            buttons.mouse(1, true, false);
            buttons.end(true, false, true, true);
            assertFalse(buttons.end(switched, switched, left, right));
            assertTrue(buttons.cancel);
            for (int tick = 0; !switched && tick < 20; tick++) {
                assertFalse(buttons.begin(false, right));
                assertFalse(buttons.end(false, false, left, right));
                assertFalse(buttons.cancel);
            }
            assertFalse(buttons.begin(true, true));
            buttons.mouse(0, true, false);
            buttons.mouse(1, true, false);
            assertTrue(buttons.end(true, false, true, true));
            assertEquals(!left, buttons.firing);
            assertEquals(!right, buttons.focusing);
            buttons.mouse(0, false, false);
            buttons.mouse(1, false, false);
            assertFalse(buttons.begin(true, false));
            buttons.mouse(0, true, false);
            buttons.mouse(1, true, false);
            assertTrue(buttons.end(true, false, true, true));
            assertTrue(buttons.firing);
            assertTrue(buttons.focusing);
            assertTrue(buttons.begin(true, true));
        }
    }

    @Test
    void aFastRepressBetweenSamplesRearmsOnlyThatButton() {
        Buttons buttons = new Buttons();
        buttons.end(false, false, true, true);
        assertFalse(buttons.begin(true, true));
        buttons.mouse(0, false, false);
        buttons.mouse(0, true, false);
        assertTrue(buttons.end(true, false, true, true));
        assertTrue(buttons.firing);
        assertFalse(buttons.focusing);
    }

    @Test
    void rawPollingCannotStealACanceledPressOrAPressMadeBeforeEquipping() {
        for (int canceled = 0; canceled < 4; canceled++) {
            Buttons buttons = new Buttons();
            if ((canceled & 1) != 0) buttons.mouse(0, true, true);
            if ((canceled & 2) != 0) buttons.mouse(1, true, true);
            for (int tick = 0; tick < 20; tick++) {
                assertTrue(buttons.end(true, false, true, true));
                assertFalse(buttons.firing);
                assertFalse(buttons.focusing);
            }
        }
    }
}
