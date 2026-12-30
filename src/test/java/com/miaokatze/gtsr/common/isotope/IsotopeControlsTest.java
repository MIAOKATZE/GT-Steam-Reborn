// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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

    @Test
    void beamMediumAndLimitsMatchEachWorkbenchBand() {
        verifyBands(
            Beam.NEUTRON,
            3,
            30,
            new int[] { 200, 400, 600, 800, 1000, 1200 },
            new int[] { 20, 10, 20, 10, 20, 40 },
            new String[] { "heavywater", "deuterium", "deuterium", "tritium", "tritium", "helium-3" });
        verifyBands(
            Beam.PROTON,
            4,
            2,
            new int[] { 35, 100, 300, 700, 1200, 2000 },
            new int[] { 10, 20, 40, 80, 160, 320 },
            new String[] { "high_purity_hydrogen" });
    }

    private void verifyBands(Beam beam, int tier, int first, int[] ends, int[] rates, String[] media) {
        assertEquals(0, beam.ceiling(tier - 1, true));
        assertThrows(IllegalArgumentException.class, () -> beam.ratePerSecond(beam.minimum - 1));
        assertThrows(IllegalArgumentException.class, () -> beam.ratePerSecond(beam.maximum() + 1));
        assertThrows(IllegalArgumentException.class, () -> beam.batchVolume(beam.minimum, 0));
        for (int i = 0; i < ends.length; i++) {
            assertEquals(ends[i], beam.ceiling(tier + i, false));
            assertEquals(ends[Math.min(ends.length - 1, i + 1)], beam.ceiling(tier + i, true));
            int low = i == 0 ? first : ends[i - 1] + 1;
            for (int e = low; e <= ends[i]; e++) {
                assertEquals(i, beam.band(e));
                assertEquals(media[Math.min(i, media.length - 1)], beam.medium(e));
                assertEquals(240 << (2 * (tier + i - 3)), beam.baseEUt(e));
                assertEquals(rates[i], beam.ratePerSecond(e));
                assertEquals(rates[i] * 30, beam.batchVolume(e, 600));
                assertEquals(Math.max(1, (rates[i] + 19) / 20), beam.batchVolume(e, 1));
                for (int coil = 1; coil <= 14; coil++) {
                    if (e > first) assertTrue(beam.power(e, ends[i], coil) >= beam.power(e - 1, ends[i], coil));
                }
            }
        }
    }

    @Test
    void everyBatchPaysExactlyOnceEvenWhenItsCostDoesNotDivideItsDuration() {
        for (int duration : new int[] { 1, 13, 240, 600, 4000, 9801 }) {
            for (int volume : new int[] { 100, 276, 2208, 5000, 560000 }) {
                int paid = 0;
                for (int tick = 1; tick <= duration; tick++) {
                    int due = Beam.due(volume, tick, duration);
                    assertTrue(due >= paid);
                    assertEquals((long) volume * tick / duration, due);
                    paid += due - paid;
                }
                assertEquals(volume, paid);
            }
        }
    }
}
