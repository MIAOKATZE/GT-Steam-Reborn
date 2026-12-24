// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;

/** Server combat clocks drive the articulated rigs, including clients joining mid-transition. */
public final class BossRigMotion {

    // Indices match the synchronized server skill IDs. Every action is authored in server ticks.
    private static final String[] FOUNDRY = { "idle", "seismic_impact", "gravity_salvo", "fault_chain", "fault_line",
        "terminal_quake", "pincer", "overload", "pincer", "terminal_quake", "overload" };
    private static final String[] HIVE = { "idle", "summon_brood", "command_pulse", "brood_ring", "brood_mortar",
        "recall", "wing_wheel", "split_eggs", "split_eggs", "brood_mortar", "recall" };
    private static final String[] KING = { "idle", "silent_edict", "sound_vacuum", "crown_gaze", "royal_shock",
        "royal_sweep", "seal_slash", "crown_orbit", "royal_shock", "seal_slash", "crown_orbit" };

    private BossRigMotion() {}

    /** Each form has one key pose. The phase already points at the destination while the lock counts down. */
    static double formTick(int phase, int remaining, float partial) {
        int span = BossVitality.SHIFT_TICKS;
        int end = (Math.min(4, Math.max(1, phase)) - 1) * span;
        return Math.max(0, end - Math.min(span, Math.max(0, remaining - (double) partial)));
    }

    static String industrialClip(boolean foundry, int skill) {
        String[] actions = foundry ? FOUNDRY : HIVE;
        return skill > 0 && skill < actions.length ? actions[skill] : "idle";
    }

    static String kingClip(int skill) {
        return skill > 0 && skill < KING.length ? KING[skill] : "idle";
    }
}
