// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

/** Smoothstep at 20 Hz. Reversing direction keeps the exact gain on rapid boundary crossings. */
final class BattleEnvelope {

    static final int FULL = 120;

    private BattleEnvelope() {}

    static int tick(int gain, boolean entering) {
        return entering ? Math.min(FULL, gain + 3) : Math.max(0, gain - 2);
    }

    static float volume(int gain) {
        float t = gain / (float) FULL;
        return .58F * t * t * (3F - 2F * t);
    }
}
