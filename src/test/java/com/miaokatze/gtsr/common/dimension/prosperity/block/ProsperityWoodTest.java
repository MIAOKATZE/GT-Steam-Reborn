// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.block;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.IIcon;

import org.junit.jupiter.api.Test;

class ProsperityWoodTest {

    @Test
    void logEndsFollowPlacementAxisAndAlwaysDropOneWoodType() {
        BlockProsperityRustLog wood = new BlockProsperityRustLog("wood", "bark", "end");
        IIcon bark = new TextureAtlasSprite("bark") {};
        IIcon end = new TextureAtlasSprite("end") {};
        wood.registerBlockIcons(name -> "bark".equals(name) ? bark : end);
        for (int side = 0; side < 6; side++) {
            int axis = wood.onBlockPlaced(null, 0, 0, 0, side, 0, 0, 0, 0);
            assertEquals(side < 2 ? 0 : side < 4 ? 8 : 4, axis);
            for (int face = 0; face < 6; face++) {
                assertSame(face / 2 == side / 2 ? end : bark, wood.getIcon(face, axis));
                assertSame(bark, wood.getIcon(face, 12));
            }
        }
        for (int meta = 0; meta < 16; meta++) assertEquals(0, wood.damageDropped(meta));
    }

    @Test
    void canopyPreservesHueWithoutCarryingBetweenChannels() {
        for (int a = 0; a < 256; a++) {
            for (int b = 0; b < 256; b++) {
                int expected = (3 * a + b) / 4;
                int opposite = (3 * (255 - a) + (255 - b)) / 4;
                assertEquals(
                    expected * 0x010001 + (opposite << 8),
                    BlockProsperityCanopyLeaves
                        .canopyColor(a * 0x010001 + ((255 - a) << 8), b * 0x010001 + ((255 - b) << 8)));
            }
        }
    }
}
