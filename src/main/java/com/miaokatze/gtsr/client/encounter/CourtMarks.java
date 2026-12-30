// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraftforge.client.GuiIngameForge;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.lore.FictionSky;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Draw after vanilla or the Tinkers' health replacement, above all rows including absorption. */
public final class CourtMarks {

    // Seven-pixel broken seal framing an upright blade. One slot per earned mark.
    private static final String[] SEAL = { "  .*.  ", " .#+#. ", ".+.*.+.", "#+.@.+#", ".+.*.+.", " .#+#. ",
        "  .#.  " };

    @SubscribeEvent(priority = EventPriority.LOW)
    public void health(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.HEALTH) return;
        Minecraft mc = Minecraft.getMinecraft();
        int n = FictionSky.courtHits(mc.theWorld);
        if (n == 0) return;
        int x = event.resolution.getScaledWidth() / 2 - 91;
        int y = event.resolution.getScaledHeight() - GuiIngameForge.left_height + 1;
        GuiIngameForge.left_height += 9;
        try (GlScope ignored = new GlScope()) {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_CULL_FACE);
            Tessellator t = Tessellator.instance;
            t.startDrawingQuads();
            for (int i = 0; i < n; i++) glyph(t, x + i * 8, y, i + 1 == CourtClock.LIMIT);
            t.draw();
        }
    }

    private static void glyph(Tessellator t, int x, int y, boolean finalSeal) {
        for (int row = 0; row < SEAL.length; row++) {
            for (int col = 0; col < SEAL[row].length(); col++) {
                int color = switch (SEAL[row].charAt(col)) {
                    case '.' -> 0x081524;
                    case '#' -> finalSeal ? 0xFF802E : 0xB48942;
                    case '+' -> finalSeal ? 0xFFF6AD : 0xF8E5AB;
                    case '*' -> finalSeal ? 0xFF4D2E : 0x46C7CC;
                    case '@' -> 0xFFFFFF;
                    default -> 0;
                };
                if (color == 0) continue;
                t.setColorOpaque_I(color);
                int u = x + col, v = y + row;
                t.addVertex(u, v, 0);
                t.addVertex(u + 1, v, 0);
                t.addVertex(u + 1, v + 1, 0);
                t.addVertex(u, v + 1, 0);
            }
        }
    }
}
