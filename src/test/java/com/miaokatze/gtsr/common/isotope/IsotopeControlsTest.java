// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.isotope;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.isotope.ThermalCycle.Fuel;
import com.miaokatze.gtsr.common.isotope.ThermalCycle.Setting;

class IsotopeControlsTest {

    private static final Fuel THORIUM = new Fuel(6000, 8400000, 5);

    @Test
    void everySettingPeaksOnlyAtFullHeat() {
        for (int c = 0; c <= 1000; c++) for (int p = 0; p <= 1000; p++) {
            Setting s = new Setting(c, p);
            assertEquals(s, Setting.unpack(s.packed()));
            assertEquals((c >= 700 ? 2 : c >= 350 ? 1 : 0) + (p >= 500 ? 3 : 0), s.mode());
            int end = 100 * s.warmupTicks();
            assertEquals(100d, s.temperature(end));
            assertEquals(0, s.steamAt(THORIUM, 0));
            assertTrue(s.steamAt(THORIUM, s.temperature(end - 1)) < s.steamAt(THORIUM, 100));
            assertEquals((int) Math.ceil(6000L * (4000 - c - p) / 4000d), s.duration(THORIUM));
            assertEquals(5 * (1 + c / 2000d) * (1 + p / 1000d), s.coolant(THORIUM), 1e-9);
        }
    }

    @Test
    void switchingFuelRetainsTemperatureAndStoppingCoolsWithinFiveSeconds() {
        Setting s = new Setting(1000, 1000);
        assertEquals(2400, s.warmupTicks());
        int heat = 0;
        for (int t = 0; t < 2400; t++) heat = s.heat(heat);
        assertEquals(5040, s.steamAt(THORIUM, s.temperature(heat)));
        assertEquals(50400, s.steamAt(new Fuel(6000, 84000000, 60), s.temperature(heat)));
        assertEquals(1500, s.remap(3000, 6000, THORIUM));
        assertEquals(2999, s.remap(5999, 6000, THORIUM));
        for (int t = 0; t < 100; t++) heat = s.cool(heat);
        assertEquals(0, heat);
    }

    @Test
    void powerIsMonotoneForEveryCeilingAndCoil() {
        for (int cap = 200; cap <= 1200; cap += 200) {
            int base = new int[] { 240, 960, 3840, 15360, 61440, 245760 }[cap / 200 - 1];
            assertEquals(base, ActivationPower.baseEUt(cap - 199));
            assertEquals(base, ActivationPower.baseEUt(cap));
            assertEquals(1d, ActivationPower.coefficient(30, cap));
            assertEquals(2d, ActivationPower.coefficient(cap, cap));
            for (int coil = 1; coil <= 14; coil++) for (int e = 30; e < cap; e++)
                assertTrue(ActivationPower.power(e, cap, coil) <= ActivationPower.power(e + 1, cap, coil));
        }
        assertEquals(6528, ActivationPower.power(600, 600, 4));
    }
}
