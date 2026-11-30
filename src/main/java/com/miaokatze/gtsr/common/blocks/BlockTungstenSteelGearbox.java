// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.blocks;

/** A native-rendered gearbox with a steel gear recess and robust tungstensteel casing. */
public final class BlockTungstenSteelGearbox extends BlockSteamComponent {

    public BlockTungstenSteelGearbox() {
        super(Palette.TUNGSTEN_STEEL, Shape.GEARBOX);
    }
}
