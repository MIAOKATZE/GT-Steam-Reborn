// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.block;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.IIcon;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.blocks.BlockProsperityStone;

class ProsperityPaletteTest {

    @Test
    void cliffsShareOneLayerAroundCornersAndKeepTheInventoryStone() {
        BlockProsperityStone stone = new BlockProsperityStone("stone", "base");
        stone.registerBlockIcons(name -> new TextureAtlasSprite(name) {});
        IIcon base = stone.getIcon(1, 0);
        Set<IIcon> layers = new HashSet<>();
        for (int x = -96; x <= 96; x++) {
            for (int y = 40; y <= 128; y++) {
                IIcon icon = stone.getIcon(null, x, y, -17, 0);
                assertNotNull(icon);
                for (int side = 1; side < 6; side++) assertSame(icon, stone.getIcon(null, x, y, -17, side));
                layers.add(icon);
            }
        }
        assertEquals(4, layers.size());
        assertTrue(layers.contains(base));
        assertSame(base, stone.getIcon(4, 0));
    }

    @Test
    void groundContoursAreContinuousAcrossPositiveAndNegativeChunkBoundaries() {
        for (int x = -256; x < 256; x += 16) {
            for (int z = -256; z < 256; z++) {
                for (int y = 40; y <= 128; y += 8) {
                    int tint = ProsperityPalette.groundTint(x, y, z);
                    int west = ProsperityPalette.groundTint(x - 1, y, z);
                    int north = ProsperityPalette.groundTint(x, y, z - 1);
                    for (int shift = 0; shift <= 16; shift += 8) {
                        int value = tint >> shift & 255;
                        assertTrue(value >= 231);
                        assertTrue(Math.abs(value - (west >> shift & 255)) <= 3);
                        assertTrue(Math.abs(value - (north >> shift & 255)) <= 3);
                    }
                }
            }
        }
    }
}
