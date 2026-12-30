// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.nei;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraftforge.fluids.Fluid;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.isotope.Beam;

class IsotopeMediaTest {

    @Test
    void everyEnergyUsesOnlyItsOwnMediumIncludingSharedBands() {
        for (Beam beam : Beam.values()) {
            Map<String, Fluid> media = new HashMap<>();
            List<Fluid> supplies = new ArrayList<>();
            for (int energy = beam.minimum; energy <= beam.maximum(); energy++) {
                if (beam.band(energy) == supplies.size())
                    supplies.add(media.computeIfAbsent(beam.medium(energy), Fluid::new));
            }
            for (int energy = beam.minimum; energy <= beam.maximum(); energy++) {
                for (Fluid fluid : media.values()) {
                    assertEquals(
                        beam.medium(energy)
                            .equals(fluid.getName()),
                        IsotopeMedia.matches(beam, energy * 10001, supplies, fluid));
                }
            }
            assertFalse(IsotopeMedia.matches(beam, 0, supplies, supplies.get(0)));
            assertFalse(IsotopeMedia.matches(beam, beam.maximum() * 10001 + 10000, supplies, supplies.get(0)));
        }
    }

    @Test
    void aWindowCrossingTheHeavyWaterBoundaryMatchesBothMediaOnce() {
        Fluid heavy = new Fluid("heavywater");
        Fluid deuterium = new Fluid("deuterium");
        List<Fluid> media = java.util.Arrays.asList(heavy, deuterium);
        int range = 201 * 10000 + 200;
        assertTrue(IsotopeMedia.matches(Beam.NEUTRON, range, media, heavy));
        assertTrue(IsotopeMedia.matches(Beam.NEUTRON, range, media, deuterium));
        assertFalse(IsotopeMedia.matches(Beam.NEUTRON, range, media, new Fluid("heavywater")));
    }
}
