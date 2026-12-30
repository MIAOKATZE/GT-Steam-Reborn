// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class HiveWardTest {

    @Test
    void everyCellMeetsItsNeighboursAtBothDetailLevelsIncludingTheLongitudeSeam() {
        for (int columns : new int[] { 16, 24 }) {
            int rows = columns / 2 + 1;
            HiveWard.Cell[] cells = HiveWard.cells(columns, rows);
            for (int row = 0; row < rows; row++) {
                for (int col = 0; col < columns; col++) {
                    int n = columns * row + col;
                    HiveWard.Cell cell = cells[n];
                    HiveWard.Cell next = cells[columns * row + (col + 1) % columns];
                    same(cell, 1, next, 5);
                    same(cell, 2, next, 4);
                    if (row + 1 < rows) {
                        HiveWard.Cell above = cells[columns * (row + 1) + (col + row % 2) % columns];
                        same(cell, 0, above, 4);
                        same(cell, 1, above, 3);
                    }
                    for (int i = 0; i < 6; i++) {
                        double x = cell.x + cell.vx[i], y = cell.y + cell.vy[i], z = cell.z + cell.vz[i];
                        assertEquals(1., x * x + y * y + z * z, 1e-9);
                    }
                }
            }
        }
    }

    private static void same(HiveWard.Cell a, int i, HiveWard.Cell b, int j) {
        assertEquals(a.x + a.vx[i], b.x + b.vx[j], 1e-9);
        assertEquals(a.y + a.vy[i], b.y + b.vy[j], 1e-9);
        assertEquals(a.z + a.vz[i], b.z + b.vz[j], 1e-9);
    }
}
