// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.entity.player.PlayerCapabilities;

import org.junit.jupiter.api.Test;

class ArenaFlightTest {

    @Test
    void onlyCreativePlayersRetainFlightIncludingEquipmentRegrants() {
        PlayerCapabilities caps = new PlayerCapabilities();
        for (int bits = 0; bits < 8; bits++) {
            caps.isCreativeMode = (bits & 4) != 0;
            for (int tick = 0; tick < 3; tick++) {
                caps.allowFlying = (bits & 2) != 0;
                caps.isFlying = (bits & 1) != 0;
                caps.allowEdit = false;
                ArenaFlight.ground(caps);
                assertEquals((bits & 6) == 6, caps.allowFlying);
                assertEquals((bits & 5) == 5, caps.isFlying);
                assertEquals((bits & 4) != 0, caps.isCreativeMode);
                assertEquals(false, caps.allowEdit);
            }
        }
    }
}
