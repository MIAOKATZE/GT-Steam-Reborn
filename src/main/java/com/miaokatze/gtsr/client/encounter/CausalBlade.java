// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.Entity;

import org.joml.Vector3d;
import org.lwjgl.opengl.GL11;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.client.echo.BattlefieldLayer;
import com.miaokatze.gtsr.client.echo.CombatEffectsClient;
import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects.Signal;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The mirror holds one real skin. The eye's two blades fly to a snapshot even after that player moves. */
@SideOnly(Side.CLIENT)
public final class CausalBlade implements BattlefieldLayer {

    private static final Map<EntityOldEcho, Signal> WOUNDS = new WeakHashMap<>();
    private final Vector3d lens = new Vector3d();
    private final ModelBiped reflection = new ModelBiped();

    private CausalBlade() {}

    public static void register() {
        CombatEffectsClient.layer(new CausalBlade());
    }

    static CombatGeometry wound(EntityOldEcho echo) {
        Signal s = WOUNDS.get(echo);
        return s == null ? null : s.geometry;
    }

    @Override
    public void receive(Entity source, Signal s) {
        if (!(source instanceof EntityOldEcho echo) || !echo.isObserverBattle()) return;
        if (s.skill == ObserverClock.BLADE && s.stage == 1) WOUNDS.put(echo, s);
        else WOUNDS.remove(echo);
    }

    @Override
    public void reset() {
        WOUNDS.clear();
    }

    @Override
    public void render(Entity source, Signal s, double ox, double oy, double oz, float partial) {
        if (s.skill != ObserverClock.BLADE || !(source instanceof EntityOldEcho eye)
            || !eye.isObserverBattle()
            || eye.getSkillId() != s.skill
            || SingularityShaderCompat.isRenderingShadowPass()) return;
        double t = eye.getSkillTicks() + (double) partial;
        if (t >= ObserverClock.DRAW + 24) return;
        boolean empty = s.direction == 1;
        AbstractClientPlayer player = null;
        if (!empty && s.victim != null) {
            // The accepted recipient names the login identity. A local offline profile may use a different UUID.
            AbstractClientPlayer self = Minecraft.getMinecraft().thePlayer;
            boolean local = s.victim.equals(s.player);
            Entity target = local ? self : eye.worldObj.getEntityByID(s.target);
            if (target instanceof AbstractClientPlayer p && p.getEntityId() == s.target
                && p.isEntityAlive()
                && (local || p != self && p.getUniqueID()
                    .equals(s.victim)))
                player = p;
        }
        try (GlScope scope = new GlScope()) {
            FineRuneRenderer.unlit();
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            if (player != null && t <= ObserverClock.DRAW && BossPose.optic(eye, partial, lens)) {
                project(player, t, partial, ox, oy, oz);
            }
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            if (empty) {
                if (t < ObserverClock.DRAW && BossPose.optic(eye, partial, lens)) {
                    GL11.glTranslated(lens.x - ox, lens.y - oy, lens.z - oz);
                    GL11.glRotated(180 - eye.rotationYawHead, 0, 1, 0);
                    brackets(t, 0, true);
                }
                return;
            }
            double x = s.geometry.x, y = s.geometry.y, z = s.geometry.z;
            if (s.stage == 0) {
                if (player == null) return;
                x = player.lastTickPosX + (player.posX - player.lastTickPosX) * partial;
                y = player.lastTickPosY + (player.posY - player.lastTickPosY) * partial - player.yOffset;
                z = player.lastTickPosZ + (player.posZ - player.lastTickPosZ) * partial;
            }
            double angle = Math.atan2(x - eye.posX, z - eye.posZ);
            double dist = Math.hypot(x - ox, z - oz);
            double inEye = player == Minecraft.getMinecraft().renderViewEntity && dist < 1.3 ? 1 - dist / 1.3 : 0;
            GL11.glTranslated(
                x - ox - .64 * Math.sin(angle) * inEye,
                y + 1.15 + .4 * inEye - oy,
                z - oz - .64 * Math.cos(angle) * inEye);
            GL11.glRotated(Math.toDegrees(angle), 0, 1, 0);
            if (s.stage == 0) brackets(t, inEye, false);
            else cuts(t - ObserverClock.WOUND, inEye);
        }
    }

    private void project(AbstractClientPlayer player, double t, float partial, double ox, double oy, double oz) {
        float resolve = (float) BossRigMotion.smooth((t - 4) / 38);
        float alpha = (.36F + .56F * resolve) * (float) (1 - BossRigMotion.smooth((t - 50) / 10));
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(lens.x - ox, lens.y + 1.82 - oy, lens.z - oz);
            GL11.glRotated(-Math.toDegrees(Math.atan2(lens.x - ox, oz - lens.z)), 0, 1, 0);
            GL11.glScaled(-2.05, -2.05, 2.05);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            Minecraft.getMinecraft()
                .getTextureManager()
                .bindTexture(player.getLocationSkin());
            GL11.glColor4f(.79F, .94F, 1, alpha);
            boolean bound = TechniqueMaterial.GLASS.bind(t, resolve);
            try {
                reflection.isSneak = player.isSneaking();
                reflection.render(
                    player,
                    player.limbSwing,
                    player.limbSwingAmount,
                    player.ticksExisted + partial,
                    0,
                    player.rotationPitch,
                    .0625F);
            } finally {
                if (bound) ShaderProgram.unbind();
            }
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static void brackets(double tick, double close, boolean empty) {
        double progress = Math.min(tick / ObserverClock.WOUND, 1);
        double r = (empty ? 1.12 : .83 - .42 * close) + (1 - progress) * .35;
        Tessellator b = Tessellator.instance;
        b.startDrawingQuads();
        b.setColorRGBA_I(empty ? 0xff836f : 0xffcdf6, 206);
        for (int i = 0; i < 4; i++) {
            double x = (i < 2 ? -r : r), y = (i % 2 == 0 ? -r : r) * (empty ? .73 : 1.09 - .38 * close);
            double d = .024 - close * .013;
            double gap = empty ? .13 * Math.sin(2.5 * tick + i) : 0;
            line(b, x + gap, y, x * .65 + gap, y, d);
            line(b, x + gap, y, x + gap, y * .72, d);
        }
        int n = (int) Math.floor(progress * 16);
        for (int i = 0; i < n; i++) {
            double x = r * (i - 7.5) / 12;
            line(b, x, r * .75, x, r * (.79 + (i % 4 == 0 ? .06 : 0)), .017 - .01 * close);
        }
        b.draw();
    }

    private static void cuts(double t, double close) {
        double wound = BossRigMotion.smooth(1 - t / 22);
        double cross = BossRigMotion.smooth((t - 16) / 6) * BossRigMotion.smooth((36 - t) / 13);
        if (wound + cross <= 0) return;
        Tessellator b = Tessellator.instance;
        b.startDrawingQuads();
        for (int sign = -1; sign <= 1; sign += 2) {
            double length = (.55 + wound + 3.8 * cross) * (1 - .71 * close);
            double x = length, y = sign * length * .43;
            double weight = (sign < 0 ? .82 * wound : wound) + .87 * cross;
            for (int k = 3; k > 0; k--) {
                b.setColorRGBA_I(k == 1 ? 0xfff7dd : 0xff5445, (int) ((k == 1 ? 230 : 80) * weight));
                line(b, -x, -y, x, y, (.015 + .051 * weight) * (1 - .76 * close) * k * k * .53);
            }
        }
        b.draw();
    }

    private static void line(Tessellator b, double x, double y, double u, double v, double width) {
        double k = width / Math.max(.0001, Math.hypot(x - u, y - v));
        double a = (v - y) * k, c = (x - u) * k;
        b.addVertex(x + a, y + c, 0);
        b.addVertex(x - a, y - c, 0);
        b.addVertex(u - a, v - c, 0);
        b.addVertex(u + a, v + c, 0);
    }
}
