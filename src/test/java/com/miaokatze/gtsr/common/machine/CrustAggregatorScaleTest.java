// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
        int drawMaterial = new int[] { 1, 2, 4, 8, 16 }[tier - 1];
        int costMaterial = new int[] { 1, 4, 16, 64, 128 }[tier - 1];
        int cost = 0;
        for (int i = 1; i <= modules; i++) cost += Math.max(1, i - 1);
        assertEquals(drawMaterial, CrustAggregatorScale.factor(tier));
        assertEquals(costMaterial, CrustAggregatorScale.costFactor(tier));
        assertEquals(modules * drawMaterial, CrustAggregatorScale.draws(modules, tier));
        assertEquals(cost, CrustAggregatorScale.cost(modules));
        double rate = CrustAggregatorScale.scale(1.125, modules, tier);
        assertEquals(1.125 * cost * costMaterial, rate);
        assertEquals((long) Math.ceil(12 * rate) * 20, CrustAggregatorScale.steamPerSecond(true, rate));
        assertEquals((long) Math.ceil(1200 * rate) * 20, CrustAggregatorScale.steamPerSecond(false, rate));
    }
}
