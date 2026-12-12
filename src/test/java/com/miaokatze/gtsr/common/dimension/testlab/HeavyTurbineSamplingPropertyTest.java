// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtsr.common.machine.turbine.HeavySteamTurbineCycle;

class HeavyTurbineSamplingPropertyTest {

    @Property(tries = 200)
    void pulseWitnessRejectsUnobservedWork(@ForAll @IntRange(min = 0, max = 19) int observed,
        @ForAll @IntRange(min = 1, max = 19) int missed) {
        NBTTagCompound rotor = new NBTTagCompound();
        rotor.setInteger("workingTicks", observed);
        rotor.setInteger("turbineEfficiency", 0);
        assertTrue(TestLabHeavySteamTurbineProbe.matchesPulseWarmup(rotor, observed));
        for (int i = 0; i < missed; i++) {
            int ticks = rotor.getInteger("workingTicks") + 1;
            if (ticks == HeavySteamTurbineCycle.TICKS_PER_SECOND) {
                ticks = 0;
                rotor.setInteger("turbineEfficiency", HeavySteamTurbineCycle.warmUp(0, 125, false));
            }
            rotor.setInteger("workingTicks", ticks);
            assertFalse(TestLabHeavySteamTurbineProbe.matchesPulseWarmup(rotor, observed));
        }
    }

    @Example
    void fourUnobservedTicksCannotBeTreatedAsAColdStart() {
        NBTTagCompound rotor = new NBTTagCompound();
        rotor.setInteger("workingTicks", 4);
        rotor.setInteger("turbineEfficiency", 0);
        assertFalse(TestLabHeavySteamTurbineProbe.matchesPulseWarmup(rotor, 0));
        rotor.setInteger("workingTicks", 0);
        rotor.setInteger("turbineEfficiency", 2);
        assertFalse(TestLabHeavySteamTurbineProbe.matchesPulseWarmup(rotor, 16));
        assertTrue(TestLabHeavySteamTurbineProbe.matchesPulseWarmup(rotor, 20));
    }
}
