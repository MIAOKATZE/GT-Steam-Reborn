// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;

class RuinAmbienceTest {

    @Test
    void onlyTheMatchingQuietSiteCanUseABlockContact() {
        String[] blocks = { "crown", "gtsr:draft_condenser_fin", "gtsr:draft5_nest_filament", "gtsr:draft_vent_louver",
            "gtsr:fiction_witness_pedestal", "gtsr:fiction_starter" };
        int[] sites = { SceneBossSignal.KING, SceneBossSignal.HIVE, SceneBossSignal.HIVE, SceneBossSignal.FOUNDRY, 0,
            0 };
        String[] sounds = { "bough", "cistern", "cistern", "cinder", "vault", "vault" };
        for (int i = 0; i < blocks.length; i++) {
            assertEquals(sites[i] == 0 ? sounds[i] : null, RuinAmbience.sound(blocks[i], null));
            for (int kind = SceneBossSignal.KING; kind <= SceneBossSignal.COURT; kind++) {
                SceneBossSignal scene = new SceneBossSignal();
                scene.kind = kind;
                for (int state = 0; state <= 3; state++) {
                    scene.state = state;
                    boolean quiet = state == 0 || state == 3;
                    assertEquals(quiet && sites[i] == kind ? sounds[i] : null, RuinAmbience.sound(blocks[i], scene));
                }
            }
        }
        assertNull(RuinAmbience.sound("gtsr:fiction_stone", null));
    }
}
