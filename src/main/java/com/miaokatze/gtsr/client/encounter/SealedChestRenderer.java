// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;

/** The lid identifies the requirement. The clasp shows whether the server permits opening. */
public final class SealedChestRenderer extends TileEntitySpecialRenderer {

    private static final ResourceLocation TEXTURE = new ResourceLocation(
        "gtsr",
        "textures/entity/royal_chest_sealed.png");

    private static final ResourceLocation RUNES = new ResourceLocation("gtsr", "textures/fx/rune_glyphs.png");
    private final Map<TileEntitySealedChest, Long> transitions = new WeakHashMap<>();

    private static int facing(int meta) {
        return meta == 3 ? 180 : meta == 4 ? 90 : meta == 5 ? -90 : 0;
    }

    static void faceDirection(int meta) {
        GL11.glRotatef(facing(meta), 0, 1, 0);
    }

    @Override
    public void renderTileEntityAt(TileEntity tile, double x, double y, double z, float partial) {
        TileEntitySealedChest seal = (TileEntitySealedChest) tile;
        double distanceSq = x * x + y * y + z * z;
        try (GlScope scope = new GlScope()) {
            GL11.glTranslated(x + .5, y, z + .5);
            faceDirection(tile.getBlockMetadata());
            renderModel(seal.getTier());
            if (distanceSq >= 32 * 32 || !tile.hasWorldObj()) return;
            double time = tile.getWorldObj()
                .getTotalWorldTime() + partial;
            double phase = seal.getOpeningTicks() < 0 ? 0 : SealGlyphs.clamp((seal.getOpeningTicks() + partial) / 60D);
            SealGlyphs.begin();
            drawSeal(seal.getSealKind(), seal.isSealReady(), time, phase, distanceSq);
            if (!seal.isSealReady() && distanceSq < 18 * 18) {
                double rotation = Math.toRadians(facing(tile.getBlockMetadata()));
                for (int i = 0; i < 4; i++) {
                    int mark = seal.cageMark(i);
                    if (mark == 0) break;
                    double bearing = (mark >> 6) * Math.PI / 32 + rotation;
                    SealGlyphs.link(mark & 3, (mark >> 2) & 15, bearing, .66, 1.09 + i * .11, time, 1);
                }
            }
            SealGlyphs.end();
            double alpha = ChestOrbit.opacity(phase, distanceSq);
            if (alpha <= 0) return;
            double wake = wake(seal, time);
            int gap = ChestOrbit.gap(seal.remainingTargets(), seal.targetCount());
            alpha *= .75 + .25 * wake + .15 * gap / 24;
            int rails = ChestOrbit.rails(distanceSq);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            Tessellator t = Tessellator.instance;
            if (rails > 0) {
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                t.startDrawingQuads();
                ChestOrbit.drawRails(time, phase, wake, rails, alpha, gap);
                t.draw();
                GL11.glEnable(GL11.GL_TEXTURE_2D);
            }
            bindTexture(RUNES);
            t.startDrawingQuads();
            ChestOrbit.drawSigns(time, phase, wake, distanceSq, alpha, gap);
            t.draw();
        }
    }

    /** A chest first seen ready starts steady. Only an observed change lights its runes in sequence. */
    private double wake(TileEntitySealedChest seal, double time) {
        Long start = transitions.get(seal);
        if (!seal.isSealReady()) {
            if (start == null || start != -1) transitions.put(seal, -1L);
            return 0;
        }
        if (start == null) return 1;
        if (start == -1) {
            start = (long) time;
            transitions.put(seal, start);
        }
        double progress = SealGlyphs.clamp((time - start) / 24);
        if (progress >= 1) transitions.remove(seal);
        return progress;
    }

    void renderItemModel() {
        renderModel(1);
    }

    private void renderModel(int tier) {
        bindTexture(TEXTURE);
        GL11.glColor4f(1, 1, 1, 1);
        RoyalChestModel.render(0, tier);
    }

    private static int sigil(String kind) {
        return switch (kind) {
            case "click" -> 0;
            case "guards" -> 1;
            case "boss" -> 2;
            case "puzzle" -> 3;
            case "story" -> 4;
            case "altar" -> 5;
            default -> 6;
        };
    }

    static void drawSeal(String kind, boolean ready, double time, double phase, double distanceSq) {
        double wind = Math.min(phase / .65, 1);
        double release = SealGlyphs.clamp((phase - .65) / .35);
        double lift = Math.sin(release * Math.PI);
        double breath = .5 + .5 * Math.sin(time * .068);
        double alpha = SealGlyphs.fade(distanceSq) * (1 - release * release);
        int color = phase > 0 && release == 0 ? 0xFFD78C : ready || phase > 0 ? 0x84FFCE : 0xFF774A;
        double y = .96 + .025 * breath + .2 * lift;
        SealGlyphs.tint(color, alpha * (.68 + .26 * breath));
        SealGlyphs.flat(SealGlyphs.DIAL, time * .014 + wind * wind * 4.71, y, .31 - wind * .08 + release * .59);
        SealGlyphs.upright(
            ready || phase > 0 ? SealGlyphs.OPEN : SealGlyphs.CLOSED,
            0,
            .513 + release * .12,
            .54 + lift * .29,
            .193);
        if (distanceSq > 16 * 16) return;

        SealGlyphs.tint(0x241A16, alpha * .98);
        SealGlyphs.flat(SealGlyphs.HALO, 0, y, .27);
        SealGlyphs.tint(0xFFF1BC, alpha * .96);
        SealGlyphs.flat(sigil(kind), 0, y + .008, .243);
        SealGlyphs.tint(color, alpha * (.53 + .22 * breath + .23 * wind));
        SealGlyphs.flat(SealGlyphs.CLAMPS, 0, .886 + .08 * lift, .405 + release * .26);
        for (int i = 0; i < 4; i++) {
            double angle = i * Math.PI / 2;
            if (i != 0) {
                SealGlyphs.upright(SealGlyphs.BAND, angle, .448 + release * .21, .58 + lift * .10, .42);
                SealGlyphs.upright(sigil(kind), angle, .452 + release * .21, .58 + lift * .10, .15);
            }
            SealGlyphs.upright(SealGlyphs.HALO, angle, i == 0 ? .516 : .46, .56 + lift * .29, .22);
        }
        if (release > 0) {
            SealGlyphs.tint(color, alpha * lift);
            SealGlyphs.flat(SealGlyphs.DIAL, -release * 1.2, .08, .48 + release * .74);
        }
    }
}
