// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

/** Per summoner, on the server. Keep distinct hit and death accents when an entire formation is struck. */
public final class SummonVoices {

    private long tick;
    private int hits, deaths;

    public float gain(long now, boolean death) {
        if (tick != now) {
            tick = now;
            hits = deaths = 0;
        }
        if (death ? deaths >= 3 : hits >= 2) return 0;
        int index = death ? deaths++ : hits++;
        return index == 0 ? 1F : index == 1 ? .72F : .50F;
    }
}
