// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

/**
 * Pure-Java jqwik property tests verifying widget-local tooltip coordinate transforms and list/grid hit-testing
 * are invariant across arbitrary screen offsets, panel sizes, and scroll offsets, and never produce false row-0 hover.
 */
class CenterTooltipCoordInvariancePropertyTest {

    @Property(tries = 200)
    void localCoordIsTranslationInvariantAcrossScreenOffsets(@ForAll @IntRange(min = -4096, max = 4096) int areaOrigin,
        @ForAll @IntRange(min = 1, max = 2048) int areaSize, @ForAll @IntRange(min = -512, max = 2560) int relMouse,
        @ForAll @IntRange(min = -4096, max = 4096) int screenShift) {
        int absMouse = areaOrigin + relMouse;
        int base = CenterTerminalLayout.localCoord(absMouse, areaOrigin, areaSize);
        int shifted = CenterTerminalLayout.localCoord(absMouse + screenShift, areaOrigin + screenShift, areaSize);
        assertEquals(base, shifted, "Widget-local coordinate must be invariant under uniform screen translation");
        if (relMouse >= 0 && relMouse < areaSize) {
            assertEquals(relMouse, base, "In-bounds mouse must map to exact local offset");
        } else {
            assertEquals(-1, base, "Out-of-bounds mouse must return -1");
        }
    }

    @Property(tries = 200)
    void localCoordRejectsNegativeOutOfBoundsAndNonPositiveArea(
        @ForAll @IntRange(min = -2048, max = 2048) int areaOrigin, @ForAll @IntRange(min = 1, max = 1024) int areaSize,
        @ForAll @IntRange(min = 1, max = 1024) int outsideMargin) {
        assertEquals(
            -1,
            CenterTerminalLayout.localCoord(areaOrigin - outsideMargin, areaOrigin, areaSize),
            "Mouse above/left of widget must return -1");
        assertEquals(
            -1,
            CenterTerminalLayout.localCoord(areaOrigin + areaSize + outsideMargin - 1, areaOrigin, areaSize),
            "Mouse at or past widget far edge must return -1");
        assertEquals(
            -1,
            CenterTerminalLayout.localCoord(areaOrigin, areaOrigin, 0),
            "Zero-sized widget must return -1");
        assertEquals(
            -1,
            CenterTerminalLayout.localCoord(areaOrigin, areaOrigin, -outsideMargin),
            "Negative-sized widget must return -1");
    }

    @Property(tries = 200)
    void hitRowNeverProducesFalseRowZeroHoverOnNegativeOrHeaderCoords(
        @ForAll @IntRange(min = -512, max = -1) int negativeY, @ForAll @IntRange(min = 0, max = 64) int headerOffset,
        @ForAll @IntRange(min = 8, max = 48) int rowHeight, @ForAll @IntRange(min = 0, max = 100) int firstRow,
        @ForAll @IntRange(min = 1, max = 200) int totalRows, @ForAll @IntRange(min = 16, max = 600) int areaHeight) {
        assertEquals(
            -1,
            CenterTerminalLayout.hitRow(negativeY, headerOffset, rowHeight, firstRow, totalRows, areaHeight),
            "Negative localY must never produce false row-0 hover");
        if (headerOffset > 0) {
            int insideHeader = headerOffset - 1;
            assertEquals(
                -1,
                CenterTerminalLayout.hitRow(insideHeader, headerOffset, rowHeight, firstRow, totalRows, areaHeight),
                "Coordinate inside header must return -1");
        }
        assertEquals(
            -1,
            CenterTerminalLayout.hitRow(areaHeight, headerOffset, rowHeight, firstRow, totalRows, areaHeight),
            "Coordinate at or below areaHeight must return -1");
    }

    @Property(tries = 200)
    void hitRowIsScrollOffsetInvariantAndBoundsSafe(@ForAll @IntRange(min = 0, max = 32) int headerOffset,
        @ForAll @IntRange(min = 10, max = 32) int rowHeight, @ForAll @IntRange(min = 0, max = 50) int firstRow,
        @ForAll @IntRange(min = 1, max = 80) int remainingRows, @ForAll @IntRange(min = 0, max = 400) int relY) {
        int areaHeight = headerOffset + remainingRows * rowHeight;
        int localY = headerOffset + relY;
        int unshifted = CenterTerminalLayout.hitRow(localY, headerOffset, rowHeight, 0, remainingRows, areaHeight);
        int shifted = CenterTerminalLayout
            .hitRow(localY, headerOffset, rowHeight, firstRow, firstRow + remainingRows, areaHeight);
        if (unshifted < 0) {
            assertEquals(-1, shifted);
        } else {
            assertEquals(firstRow + unshifted, shifted, "Scroll offset must shift hit row linearly");
            assertTrue(shifted >= firstRow && shifted < firstRow + remainingRows);
        }
    }

    @Property(tries = 200)
    void hitGridIsBoundsSafeAndScrollInvariant(@ForAll @IntRange(min = 0, max = 80) int originY,
        @ForAll @IntRange(min = 12, max = 40) int cellW, @ForAll @IntRange(min = 12, max = 32) int cellH,
        @ForAll @IntRange(min = 1, max = 9) int cols, @ForAll @IntRange(min = 1, max = 8) int visibleRows,
        @ForAll @IntRange(min = 0, max = 20) int firstRow, @ForAll @IntRange(min = -32, max = 320) int localX,
        @ForAll @IntRange(min = -32, max = 320) int localY) {
        int totalItems = (firstRow + visibleRows) * cols;
        int hit = CenterTerminalLayout
            .hitGrid(localX, localY, 0, originY, cellW, cellH, cols, visibleRows, firstRow, totalItems);
        if (localX < 0 || localY < originY || localX >= cols * cellW || localY >= originY + visibleRows * cellH) {
            assertEquals(-1, hit, "Out-of-bounds grid coordinate must return -1");
        } else {
            int zeroScroll = CenterTerminalLayout
                .hitGrid(localX, localY, 0, originY, cellW, cellH, cols, visibleRows, 0, visibleRows * cols);
            assertEquals(firstRow * cols + zeroScroll, hit, "Grid scroll must shift index by firstRow * cols");
        }
    }
}
