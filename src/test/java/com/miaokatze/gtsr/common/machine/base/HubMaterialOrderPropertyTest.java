// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

/** Guards historical commit b4443553 (hub material construction-level vs stable channel code bijection). */
class HubMaterialOrderPropertyTest {

    @Property(tries = 200)
    void channelLookupIsBijectiveAndOutOfRangeIsNull(@ForAll @IntRange(min = -10, max = 20) int channel) {
        List<HubMaterial> ordered = HubMaterial.channels();
        assertEquals(HubMaterial.values().length, ordered.size());
        HubMaterial resolved = HubMaterial.fromChannel(channel);
        if (channel < 1 || channel > ordered.size()) {
            assertNull(resolved);
        } else {
            assertEquals(channel, resolved.channel());
            assertEquals(ordered.get(channel - 1), resolved);
        }
    }

    @Property(tries = 200)
    void constructionLevelClampsAndCapacitiesIncreaseStrictly(@ForAll @IntRange(min = -10, max = 20) int level) {
        HubMaterial[] all = HubMaterial.values();
        HubMaterial resolved = HubMaterial.fromConstructionLevel(level);
        int clamped = Math.max(1, Math.min(all.length, level));
        assertEquals(clamped, resolved.constructionLevel());
        assertEquals(all[clamped - 1], resolved);
        for (int i = 1; i < all.length; i++) {
            assertTrue(all[i].steamCapacity() > all[i - 1].steamCapacity());
            assertTrue(all[i].waterCapacity() > all[i - 1].waterCapacity());
        }
    }
}
