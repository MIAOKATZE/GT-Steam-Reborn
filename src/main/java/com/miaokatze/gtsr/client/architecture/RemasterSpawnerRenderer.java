// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.architecture;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.tileentity.TileEntity;

import org.lwjgl.opengl.GL11;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.client.encounter.SealGlyphs;
import com.miaokatze.gtsr.client.lore.FictionPedestalRenderer;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSpawnerContract;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The cage itself stays in the chunk mesh. Only the winding spindle, quota and release use a TESR. */
@SideOnly(Side.CLIENT)
public final class RemasterSpawnerRenderer extends TileEntitySpecialRenderer {

    private final Map<TileRemasterNode, Dial> dials = new WeakHashMap<>();

    public static void registerRenderer() {
        ClientRegistry.bindTileEntitySpecialRenderer(TileRemasterNode.class, new RemasterSpawnerRenderer());
        FictionPedestalRenderer.registerItems();
    }

    @Override
    public void renderTileEntityAt(TileEntity tile, double x, double y, double z, float partial) {
        TileRemasterNode node = (TileRemasterNode) tile;
        if (FictionPedestalRenderer.render(node, x, y, z, partial)) return;
        double distanceSq = x * x + y * y + z * z;
        if (distanceSq >= 32 * 32 || node.getWorldObj() == null) return;
        if (node.isBeeSpawner()) {
            // An open amber spindle, without a seal, quota or recharge indicator.
            double time = node.getWorldObj()
                .getTotalWorldTime() + partial;
            try (GlScope scope = new GlScope()) {
                GL11.glTranslated(x + .5, y, z + .5);
                SealGlyphs.begin();
                double alpha = SealGlyphs.fade(distanceSq);
                SealGlyphs.spindle(time * .026, .5 + .06 * Math.sin(time * .07), .24, 0xFFAE64, alpha);
                SealGlyphs.tint(0xFFF4C8, alpha);
                SealGlyphs.flat(SealGlyphs.OPEN, time * .012, 1.02, .22);
                SealGlyphs.end();
            }
            return;
        }
        if (!"spawner".equals(node.role)) return;
        Dial dial = dials.get(node);
        if (dial == null || !dial.source.equals(node.display)) {
            dial = new Dial(node.display);
            dials.put(node, dial);
        }
        if (dial.tier == 0) return;
        double time = node.getWorldObj()
            .getTotalWorldTime() + partial;
        try (GlScope scope = new GlScope()) {
            GL11.glTranslated(x + .5, y, z + .5);
            SealGlyphs.begin();
            dial.draw(time, distanceSq);
            SealGlyphs.end();
        }
    }

    /** Never cache a tile/world in the value. Rebuild only when its synchronized description changes. */
    static final class Dial {

        private final String source;
        int tier, runes, slot;
        boolean spent;
        long unlockAt, pulseAt, rechargeAt;

        Dial(String source) {
            this.source = source;
            try {
                JsonObject view = new JsonParser().parse(source)
                    .getAsJsonObject();
                if (!view.has("tier")) return;
                tier = Math.max(1, Math.min(3, (int) number(view, "tier")));
                slot = view.has("slot") ? Math.max(-1, Math.min(15, (int) number(view, "slot"))) : -1;
                spent = view.has("spent") && view.get("spent")
                    .getAsBoolean();
                unlockAt = number(view, "unlockAt");
                pulseAt = number(view, "pulseAt");
                rechargeAt = number(view, "rechargeAt");
                int count = Math.max(0, (int) number(view, "count"));
                runes = spent ? 0 : RemasterSpawnerContract.runes(tier, count);
            } catch (RuntimeException invalid) {
                tier = 0;
            }
        }

        private static long number(JsonObject view, String key) {
            return view.has(key) ? view.get(key)
                .getAsLong() : 0;
        }

        double release(double time) {
            return spent ? SealGlyphs.clamp((time - unlockAt) / 40) : 0;
        }

        void draw(double time, double distanceSq) {
            double pulse = pulseAt > 0 ? SealGlyphs.clamp(1 - (time - pulseAt) / 24) : 0;
            double release = release(time);
            double recharge = spent && rechargeAt > 0 ? SealGlyphs.clamp(1 - (rechargeAt - time) / 200) : 0;
            double flash = release < 1 ? Math.sin(release * Math.PI) : 0;
            double spin = time * (spent ? .006 : .02 + tier * .006) + pulse * 1.25;
            double wave = .5 + .5 * Math.sin(time * .07);
            double alpha = SealGlyphs.fade(distanceSq);
            int color = spent ? 0xFFE399 : SealGlyphs.cageColor(tier);
            double size = spent ? .13 + .10 * recharge : .23 + .05 * wave + .13 * pulse;
            double y = .46 + .08 * wave - .20 * release;

            SealGlyphs.tint(color, alpha * (spent ? .46 + .38 * recharge : .84));
            SealGlyphs.upright(SealGlyphs.HALO, spin, 0, y, size * 1.6);
            SealGlyphs.upright(SealGlyphs.HALO, spin + Math.PI / 2, 0, y, size * 1.6);
            if (distanceSq <= 16 * 16) {
                SealGlyphs.spindle(spin, y, size, color, alpha);
                SealGlyphs.tint(0xFFF4C8, alpha * (.55 + .39 * wave));
            }
            SealGlyphs.upright(SealGlyphs.SPARK, spin, 0, y, size);
            SealGlyphs.upright(SealGlyphs.SPARK, spin + Math.PI / 2, 0, y, size);
            SealGlyphs.tint(color, alpha * .8);
            SealGlyphs.flat(SealGlyphs.DIAL, spin, 1.02, .28 + .18 * flash);
            if (distanceSq > 16 * 16) return;

            // Spending the quota only softens the cage. Its worksite seal remains until actual removal.
            for (int i = 0; slot >= 0 && i < 4; i++)
                SealGlyphs.link(tier, slot, i * Math.PI / 2, .525, 1.11, time, alpha);
            SealGlyphs.tint(color, alpha * (.64 + .28 * wave));
            SealGlyphs.flat(release == 1 ? SealGlyphs.OPEN : SealGlyphs.CLOSED, 0, 1.062, .22);
            if (!spent) {
                SealGlyphs.collar(.51 + pulse * .14, .71, alpha * (.47 + pulse * .48), color);
                SealGlyphs.tint(color, alpha * (.77 + .18 * wave));
                for (int i = 0; i < runes; i++) {
                    double a = i * Math.PI * 2 / (4 * tier + 4) + time * (tier == 2 ? -.012 : tier == 3 ? .024 : .012);
                    SealGlyphs.upright(11 + tier, a, .745 + pulse * .12, .31 + .045 * Math.sin(3 * a), .163);
                }
                SealGlyphs.tint(color, alpha * (.46 + .43 * pulse));
                SealGlyphs.flat(SealGlyphs.CLAMPS, 0, 1.008, .455);
                SealGlyphs.flat(SealGlyphs.DIAL, -spin, y, size);
                if (pulse > 0) {
                    SealGlyphs.tint(0xFFF1C3, alpha * pulse);
                    SealGlyphs.sparks(time, .83 - .26 * pulse, .46 * (1 - pulse), 5 + tier * 2);
                }
            } else if (release < 1) {
                SealGlyphs.collar(.51 + release * .44, .71 + release * .32, alpha * (1 - release), color);
                SealGlyphs.tint(color, alpha * flash);
                SealGlyphs.flat(SealGlyphs.DIAL, spin, .10 + release * .45, .49 + release * .88);
                SealGlyphs.sparks(time, .68 + release * .59, release * .71, 16);
            } else if (recharge > 0) {
                SealGlyphs.tint(color, alpha * recharge);
                SealGlyphs.flat(SealGlyphs.CLAMPS, 0, 1.008, .66 - .205 * recharge);
                SealGlyphs.sparks(time, .78 - .31 * recharge, .23 * (1 - recharge), 6);
            }
        }
    }
}
