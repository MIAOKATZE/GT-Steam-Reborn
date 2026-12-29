// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.crossmod.bq;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

class BqFluidCellPropertyTest {

    @Example
    void onlyNonConsumingGtsrTasksGetCellIcons() {
        long gtsr = 0x4754535200000000L;
        UUID overclock = new UUID(gtsr, 58);
        assertTrue(BqCompat.showCellIcons(overclock, false, false));
        assertFalse(BqCompat.showCellIcons(overclock, true, false));
        assertFalse(BqCompat.showCellIcons(overclock, false, true));
        assertFalse(BqCompat.showCellIcons(null, false, false));
        for (int bit = 0; bit < Long.SIZE; bit++)
            assertFalse(BqCompat.showCellIcons(new UUID(gtsr ^ (1L << bit), 58), false, false));
        assertEquals(1, BqCompat.fullCells(1000));
        assertEquals(4, BqCompat.fullCells(4000));
    }

    @Property
    void neverRoundTheRequiredVolume(@ForAll @IntRange(min = 1, max = 2147483) int cells) {
        int amount = 1000 * cells;
        assertEquals(cells, BqCompat.fullCells(amount));
        assertEquals(0, BqCompat.fullCells(amount - 1));
        assertEquals(0, BqCompat.fullCells(amount + 1));
        assertEquals(0, BqCompat.fullCells(-amount));
    }
}
