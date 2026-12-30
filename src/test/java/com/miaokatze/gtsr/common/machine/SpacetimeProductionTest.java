// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import static com.miaokatze.gtsr.common.machine.SpacetimeProduction.ALL;
import static com.miaokatze.gtsr.common.machine.SpacetimeProduction.FLUIDS;
import static com.miaokatze.gtsr.common.machine.SpacetimeProduction.PRODUCTION;
import static com.miaokatze.gtsr.common.machine.SpacetimeProduction.rate;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.industrial.IndustrialRecipeLedger;

class SpacetimeProductionTest {

    @Test
    void onlyCollectibleBiomeGasesSurviveReload() {
        assertEquals(
            Arrays.asList(
                "wastesigh",
                "thickgrease",
                "metalgrit",
                "umbralmire",
                "sanzu_residual_steam",
                "withered_breath"),
            FLUIDS);
        assertEquals(63L, ALL);
        assertFalse(FLUIDS.contains("abyssal_obsession"));
        for (var def : IndustrialRecipeLedger.get().materials) assertFalse(FLUIDS.contains(def.name), def.name);
        NBTTagCompound tag = new NBTTagCompound();
        assertEquals(0L, SpacetimeProduction.load(tag));
        for (int i = 0; i < FLUIDS.size(); i++) {
            long selection = PRODUCTION | (1L << i);
            SpacetimeProduction.save(tag, selection);
            assertTrue(
                tag.getCompoundTag("SpacetimeFluids")
                    .getBoolean(FLUIDS.get(i)));
            tag.getCompoundTag("SpacetimeFluids")
                .setBoolean("abyssal_obsession", true);
            assertEquals(selection, SpacetimeProduction.load(tag));
        }
        // A removed output must never reopen a portal or turn into a different fluid.
        NBTTagCompound removed = new NBTTagCompound();
        removed.setBoolean("abyssal_obsession", true);
        for (var def : IndustrialRecipeLedger.get().materials) removed.setBoolean(def.name, true);
        tag.setTag("SpacetimeFluids", removed);
        assertEquals(PRODUCTION, SpacetimeProduction.load(tag));
        assertFalse(SpacetimeProduction.valid(SpacetimeProduction.load(tag)));
        for (long mask = 1; mask <= ALL; mask++) {
            SpacetimeProduction.save(tag, PRODUCTION | mask);
            assertEquals(PRODUCTION | mask, SpacetimeProduction.load(tag));
            assertEquals(16_384L * (Long.bitCount(mask) + 1), SpacetimeProduction.baseCost(mask));
        }
        SpacetimeProduction.save(tag, ALL);
        assertEquals(ALL, SpacetimeProduction.load(tag));
        assertTrue(SpacetimeProduction.valid(PRODUCTION | ALL));
        assertFalse(SpacetimeProduction.valid(PRODUCTION));
        assertFalse(SpacetimeProduction.valid(ALL + 1));
        assertFalse(SpacetimeProduction.valid(-1));
    }

    @Test
    void everyCountAndOverclockConservesEnergyEvenBelowOneTick() {
        for (int count = 1; count <= FLUIDS.size(); count++) {
            long setting = PRODUCTION | ((1L << count) - 1);
            long base = 32_768L + 16_384L * (count - 1);
            assertEquals(0, rate(setting, base - 1).litres);
            for (int oc = 0; oc <= 9; oc++) {
                long power = base << (2 * oc);
                var running = rate(setting, power);
                assertEquals(power, running.cost);
                assertEquals(1_000_000L << (2 * oc), 400L * running.litres);
                assertEquals(running.litres, rate(setting, power * 4 - 1).litres);
            }
            var max = rate(setting, Long.MAX_VALUE);
            assertEquals(base << 18, max.cost);
            assertTrue(max.litres > Integer.MAX_VALUE / 4);
        }
    }

    @Test
    void allSelectionsKeepRatedAndPaidTotalsSeparate() {
        for (long mask = 1; mask <= ALL; mask++) {
            int count = Long.bitCount(mask);
            long setting = PRODUCTION | mask;
            long cost = SpacetimeProduction.baseCost(mask);
            long base = count * 50_000L;
            var starved = rate(setting, cost - 1);
            var draft = SpacetimeProduction.rated(setting, cost - 1);
            assertEquals(0, SpacetimeProduction.totalPerSecond(setting, starved.litres));
            assertEquals(0, SpacetimeProduction.totalPerSecond(mask, draft.litres));
            assertEquals(base, SpacetimeProduction.totalPerSecond(setting, draft.litres));
            assertEquals(cost, draft.cost);
            for (int oc = 0; oc <= 9; oc++) {
                int factor = 1 << (2 * oc);
                var paid = rate(setting, cost * factor);
                assertEquals(factor, paid.multiplier());
                assertEquals(cost * factor, paid.cost);
                assertEquals(base * factor, SpacetimeProduction.totalPerSecond(setting, paid.litres));
                // An output reservation refused by even one hatch commits no litres.
                assertEquals(0, SpacetimeProduction.totalPerSecond(setting, 0));
            }
        }
    }
}
