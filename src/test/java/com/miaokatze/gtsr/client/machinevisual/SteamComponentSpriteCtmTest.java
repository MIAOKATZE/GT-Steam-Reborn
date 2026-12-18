// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
}
