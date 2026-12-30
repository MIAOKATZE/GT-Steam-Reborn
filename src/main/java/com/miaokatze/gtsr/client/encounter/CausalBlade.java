// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
    private final Map<EntityOldEcho, Integer> reflections = new WeakHashMap<>();
    private final ObserverFields fields = new ObserverFields();
    private final Vector3d lens = new Vector3d();
    private final ModelBiped reflection = new ModelBiped();

    private CausalBlade() {}

    public static void register() {
        CombatEffectsClient.layer(new CausalBlade());
    }

    public static boolean lost(EntityOldEcho echo) {
        Signal signal = WOUNDS.get(echo);
        return signal != null && signal.skill == echo.getSkillId()
            && ObserverClock.causal(signal.skill)
            && signal.direction == 1
            && signal.stage == 0
            && echo.getSkillTicks() < ObserverClock.contact(signal.skill, 0);
    }

    static CombatGeometry wound(EntityOldEcho echo) {
        Signal s = WOUNDS.get(echo);
        if (s == null || s.skill != echo.getSkillId()) return null;
        return s.stage == 1 || ObserverClock.terrain(s.skill) ? s.geometry : null;
    }

    @Override
    public void receive(Entity source, Signal s) {
        if (!(source instanceof EntityOldEcho echo) || !echo.isObserverBattle()) return;
        if (s.skill == ObserverClock.NEGATIVE && s.direction == 2) {
            reflections.put(echo, echo.ticksExisted);
            return;
        }
        if (s.stage != 2 && (ObserverClock.terrain(s.skill) || ObserverClock.causal(s.skill))) WOUNDS.put(echo, s);
        else WOUNDS.remove(echo);
        // Reflection is a separate sequence. A concurrent wound or new warning cannot retire its return path.
        if (s.stage == 2) reflections.remove(echo);
    }

    @Override
    public void reset() {
        WOUNDS.clear();
        reflections.clear();
        ObserverOptics.reset();
    }

    @Override
    public void render(Entity source, Signal s, double ox, double oy, double oz, float partial) {
        if (!(source instanceof EntityOldEcho eye) || !eye.isObserverBattle()
            || eye.getSkillId() != s.skill && !(s.skill == ObserverClock.NEGATIVE && s.direction == 2)
            || SingularityShaderCompat.isRenderingShadowPass()) return;
        double t = eye.getSkillTicks() + (double) partial;
        if (!ObserverClock.causal(s.skill)) {
            if (ObserverClock.terrain(s.skill) || s.skill == ObserverClock.GAZE) {
                try (GlScope scope = new GlScope()) {
                    ObserverGlass.setup();
                    fields.draw(eye, s.geometry, t, ox, oy, oz, partial);
                }
            } else if (s.skill == ObserverClock.NEGATIVE && s.direction == 2 && reflections.containsKey(eye)) {
                double age = eye.ticksExisted + (double) partial - reflections.get(eye);
                if (age < ObserverClock.AFTER && BossPose.optic(eye, partial, lens)) {
                    try (GlScope scope = new GlScope()) {
                        ObserverGlass.setup();
                        GL11.glTranslated(lens.x - ox, lens.y - oy, lens.z - oz);
                        CausalInjury.reflect(lens, s.geometry, age);
                    }
                }
            }
            return;
        }
        int first = ObserverClock.contact(s.skill, 0), draw = first + ObserverClock.AFTER;
        if (t >= draw + 32) return;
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
            ObserverGlass.setup();
            boolean tracked = BossPose.optic(eye, partial, lens);
            if (!tracked) lens.set(eye.posX, eye.posY + eye.height * .5, eye.posZ);
            if (player != null && s.stage < 2 && t <= draw && tracked) {
                project(player, s.skill, t - first, partial, ox, oy, oz);
            }
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            if (s.stage == 1 && s.skill != ObserverClock.BLADE && t >= draw) {
                GL11.glPushMatrix();
                try {
                    GL11.glTranslated(lens.x - ox, lens.y - oy, lens.z - oz);
                    CausalInjury.release(s.skill, lens, s.geometry, t - draw, empty);
                } finally {
                    GL11.glPopMatrix();
                }
            }
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            if (empty) {
                if (t < draw && tracked) {
                    GL11.glTranslated(lens.x - ox, lens.y - oy, lens.z - oz);
                    GL11.glRotated(180 - eye.rotationYawHead, 0, 1, 0);
                    brackets(t, first, 0, true);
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
            Minecraft mc = Minecraft.getMinecraft();
            boolean firstPerson = player != null && player == mc.renderViewEntity
                && mc.gameSettings.thirdPersonView == 0;
            // The first wound belongs to the viewer even when facing away. The late cause still belongs to the
            // original world position. Never bring the late blade back to a player who has already moved.
            double age = t - first;
            if (firstPerson && s.stage == 1 && age >= 0 && age < ObserverClock.AFTER) {
                GL11.glLoadIdentity();
                GL11.glTranslated(0, -.16, -.94);
                double fade = ObserverGlass.smooth(age, ObserverClock.AFTER, ObserverClock.AFTER - 4);
                GL11.glScaled(fade, fade, fade);
                if (s.skill == ObserverClock.BLADE) cuts(age, 1);
                else CausalInjury.wound(s.skill, age, 1);
                return;
            }
            double dist = Math.hypot(x - ox, z - oz);
            double inEye = firstPerson && dist < 1.3 ? 1 - dist / 1.3 : 0;
            GL11.glTranslated(
                x - ox - .64 * Math.sin(angle) * inEye,
                y + 1.15 + .4 * inEye - oy,
                z - oz - .64 * Math.cos(angle) * inEye);
            GL11.glRotated(Math.toDegrees(angle), 0, 1, 0);
            if (s.stage == 0) brackets(t, first, inEye, false);
            else if (s.skill == ObserverClock.BLADE) cuts(age, inEye);
            else if (!firstPerson || dist > 1.3) CausalInjury.wound(s.skill, age, inEye);
        }
    }

    private void project(AbstractClientPlayer player, int skill, double age, float partial, double ox, double oy,
        double oz) {
        // The glass shader's cut is authored at frame 48. All four injuries lead their cause by twelve ticks.
        double t = age + ObserverClock.WOUND;
        float resolve = (float) BossRigMotion.smooth((t - 4) / 38);
        float alpha = (.36F + .56F * resolve) * (float) (1 - BossRigMotion.smooth((t - 50) / 10));
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(lens.x - ox, lens.y + 1.82 - oy, lens.z - oz);
            GL11.glRotated(-Math.toDegrees(Math.atan2(lens.x - ox, oz - lens.z)), 0, 1, 0);
            double compress = skill == ObserverClock.IMPLOSION
                ? ObserverGlass.smooth(age, -6, 1) * ObserverGlass.smooth(age, 9, 2)
                : 0;
            double ash = skill == ObserverClock.CINDER ? ObserverGlass.smooth(age, 0, 11) : 0;
            GL11.glTranslated(0, -1.8 * compress - 1.9 * ash, 0);
            // Bring the projected skin into focus with the iris. The collapsed silhouettes retain their
            // original sizes, so the ash line and implosion still meet the centre of the pupil.
            double size = 2.22 + .50 * resolve;
            GL11.glScaled(
                -size + (size - .35) * compress,
                -size + (size - .45) * compress + (size - .15) * ash,
                size - (size - .45) * compress);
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

    private static void brackets(double tick, int first, double close, boolean empty) {
        double progress = Math.min(tick / first, 1);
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
        double x = (.55 + wound + 3.8 * cross) * (1 - .71 * close);
        try (TechniqueLight light = TechniqueLight.begin(t)) {
            for (int sign = -1; sign <= 1; sign += 2) {
                double y = sign * x * .43, weight = (sign < 0 ? .82 * wound : wound) + .87 * cross;
                double width = (.12 + .31 * weight) * (1 - .76 * close);
                light.beam(TechniqueLight.EDGE, 0xff5548, .82 * weight, -x, -y, 0, x, y, 0, width, width);
                light.beam(TechniqueLight.FLARE, 0xffdfb4, .71 * weight, -x, -y, 0, x, y, 0, width, width);
                if (t < ObserverClock.AFTER) {
                    for (int i = 0; i < 19; i++) {
                        double k = i * .1 - .9;
                        double s = sign * (.027 + .16 * Math.sin(i * 13.3 + t * .044));
                        double q = k + (.1 + .013 * t) * sign;
                        light.beam(
                            TechniqueLight.SPARK,
                            i % 3 == 0 ? 0xff6457 : 0xffecd3,
                            weight,
                            x * k,
                            y * k + x * s,
                            0,
                            x * q,
                            y * q + x * s,
                            0,
                            width * .19,
                            0);
                    }
                }
            }
        }
    }

    static void line(Tessellator b, double x, double y, double u, double v, double width) {
        double k = width / Math.max(.0001, Math.hypot(x - u, y - v));
        double a = (v - y) * k, c = (x - u) * k;
        b.addVertex(x + a, y + c, 0);
        b.addVertex(x - a, y - c, 0);
        b.addVertex(u - a, v - c, 0);
        b.addVertex(u + a, v + c, 0);
    }
}
