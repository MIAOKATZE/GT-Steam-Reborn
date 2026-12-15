// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.jqwik.api.ForAll;
import net.jqwik.api.GenerationMode;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

class CrustAggregatorScaleTest {

    @Property(generation = GenerationMode.EXHAUSTIVE)
    void materialScalesEachMarginalDrawAndBill(@ForAll @IntRange(min = 1, max = 5) int tier,
        @ForAll @IntRange(min = 0, max = 25) int modules) {
        int material = new int[] { 1, 2, 4, 8, 16 }[tier - 1];
        int cost = 0;
        for (int i = 1; i <= modules; i++) cost += Math.max(1, i - 1);
        assertEquals(modules * material, CrustAggregatorScale.draws(modules, tier));
        assertEquals(cost, CrustAggregatorScale.cost(modules));
        double rate = CrustAggregatorScale.scale(1.125, modules, tier);
        assertEquals(1.125 * cost * material, rate);
        assertEquals((long) Math.ceil(12 * rate) * 20, CrustAggregatorScale.steamPerSecond(true, rate));
        assertEquals((long) Math.ceil(1200 * rate) * 20, CrustAggregatorScale.steamPerSecond(false, rate));
    }
}
