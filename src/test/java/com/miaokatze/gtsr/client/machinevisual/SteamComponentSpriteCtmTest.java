// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.machinevisual;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.awt.image.BufferedImage;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.blocks.BlockSteamComponent.Shape;

/** Regression tests for Modernity / MyCTMLib dynamic CTM synthesis in {@link SteamComponentSprite}. */
class SteamComponentSpriteCtmTest {

    @Test
    void omittedOrBlankCtmMethodDefaultsToCompact() {
        assertNull(SteamComponentSprite.resolveConfiguredMethodName(null));
        assertNull(SteamComponentSprite.resolveConfiguredMethodName(""));
        assertNull(SteamComponentSprite.resolveConfiguredMethodName("   "));
        assertEquals("full", SteamComponentSprite.resolveConfiguredMethodName(" full "));
        assertEquals("fixed", SteamComponentSprite.resolveConfiguredMethodName("fixed"));
    }

    @Test
    void composeGridImagesSupportsMixedResolutionAndRejectsInvalidSheets() {
        BufferedImage detail16 = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        BufferedImage validCompactSheet64 = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);

        BufferedImage[] tiles = SteamComponentSprite
            .composeGridImages(validCompactSheet64, detail16, 2, 2, Shape.FIREBOX, 0xA0A0A0);
        assertNotNull(tiles);
        assertEquals(4, tiles.length);
        for (BufferedImage tile : tiles) {
            assertNotNull(tile);
            assertEquals(32, tile.getWidth());
            assertEquals(32, tile.getHeight());
        }

        // Width not divisible by cols -> clean null fallback (no partial sprites).
        BufferedImage oddWidthSheet = new BufferedImage(63, 64, BufferedImage.TYPE_INT_ARGB);
        assertNull(SteamComponentSprite.composeGridImages(oddWidthSheet, detail16, 2, 2, Shape.PIPE, 0xFFFFFF));

        // Height too short for requested rows -> clean null fallback.
        BufferedImage shortSheet = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        assertNull(SteamComponentSprite.composeGridImages(shortSheet, detail16, 2, 2, Shape.GEARBOX, 0xFFFFFF));
    }

    @Test
    void connectedPipesKeepEveryTexelOfThePipeSheetInsteadOfRepeatingTheIsolatedBore() {
        BufferedImage detail = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int size : new int[] { 16, 32 }) {
            BufferedImage sheet = new BufferedImage(size * 2, size * 2, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < sheet.getHeight(); y++) {
                for (int x = 0; x < sheet.getWidth(); x++) {
                    sheet.setRGB(x, y, 0xff000000 | ((x + 3 * y) & 255) * 0x010101);
                }
            }
            BufferedImage[] tiles = SteamComponentSprite.composeGridImages(sheet, detail, 2, 2, Shape.PIPE, 0x808080);
            for (int y = 0; y < sheet.getHeight(); y++) {
                for (int x = 0; x < sheet.getWidth(); x++) {
                    assertEquals(sheet.getRGB(x, y), tiles[2 * (y / size) + x / size].getRGB(x % size, y % size));
                }
            }
        }
    }
}
