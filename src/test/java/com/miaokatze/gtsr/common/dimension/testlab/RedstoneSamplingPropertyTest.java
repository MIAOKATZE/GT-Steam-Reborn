// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

class RedstoneSamplingPropertyTest {

    @Property(tries = 200)
    void onlySixStrongSidesInOrderWitnessTheEntireCycle(@ForAll @IntRange(min = 1, max = 500) int duration,
        @ForAll @IntRange(min = 0, max = 5) int incomplete) {
        TestLabMachineTask.RedstoneCycle cycle = new TestLabMachineTask.RedstoneCycle();
        for (int i = 0; i < duration; i++) cycle.sample(1, 6);
        cycle.sample(0, incomplete);
        assertEquals(0, cycle.stage);
        cycle.sample(0, 6);
        cycle.sample(1, incomplete);
        cycle.sample(0, 6);
        assertEquals(1, cycle.stage);
        for (int i = 0; i < duration; i++) cycle.sample(1, 6);
        cycle.sample(0, incomplete);
        cycle.sample(Double.NaN, 6);
        assertEquals(2, cycle.stage);
        cycle.sample(0, 6);
        assertEquals(3, cycle.stage);
    }
}
