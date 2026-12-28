// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Vanilla inventory effects address the first 18-pixel cell at (0, 198) in a 256-pixel sheet. */
@SideOnly(Side.CLIENT)
public final class ObservationTerminationIcon {

    private static final ResourceLocation SHEET = new ResourceLocation(
        "gtsr",
        "textures/gui/observation_termination.png");

    private ObservationTerminationIcon() {}

    public static void bind() {
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(SHEET);
    }
}
