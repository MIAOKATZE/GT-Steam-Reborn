// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
