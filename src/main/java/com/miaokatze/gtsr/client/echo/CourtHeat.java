// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.opengl.GL11;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.client.encounter.FineRuneRenderer;
import com.miaokatze.gtsr.client.encounter.TechniqueMaterial;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.miaokatzecore.client.render.GlScope;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * C5 stays on the recipients through the following cast. The server explicitly flags the local victim.
 * Subscribe to rendering and ticks only for the lifetime of the effect.
 */
@SideOnly(Side.CLIENT)
public final class CourtHeat implements BattlefieldLayer {

    private static final CourtHeat INSTANCE = new CourtHeat();
    private static final int LAST = CourtClock.PULSES * CourtClock.INTERVAL;
    private final List<EntityPlayer> players = new ArrayList<>();
    private final CourtLight light = new CourtLight(CourtClock.BOIL);
    private EntityOldEcho source;
    private EntityPlayer viewer;
    private CombatGeometry field;
    private int start;
    private boolean local;

    private CourtHeat() {}

    public static void register() {
        CombatEffectsClient.layer(INSTANCE);
    }

    @Override
    public void receive(Entity entity, CombatEffects.Signal s) {
        if (s.skill != CourtClock.BOIL || s.stage != 1
            || !(entity instanceof EntityOldEcho echo)
            || !echo.isCourtBattle()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null) return;
        boolean previous = source != null;
        players.clear();
        field = s.geometry;
        source = echo;
        start = echo.ticksExisted - Math.max(0, CourtClock.end(s.skill) - s.duration - CourtClock.BOIL_START);
        viewer = mc.thePlayer;
        local = s.direction == 3;
        for (Object o : mc.theWorld.playerEntities) {
            EntityPlayer p = (EntityPlayer) o;
            if (p == viewer ? local : inside(p)) players.add(p);
        }
        if (!previous) {
            MinecraftForge.EVENT_BUS.register(this);
            FMLCommonHandler.instance()
                .bus()
                .register(this);
        }
        if (players.isEmpty()) reset();
    }

    @Override
    public void reset() {
        if (source == null) return;
        MinecraftForge.EVENT_BUS.unregister(this);
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        players.clear();
        local = false;
        viewer = null;
        source = null;
        field = null;
    }

    @Override
    public void render(Entity entity, CombatEffects.Signal signal, double ox, double oy, double oz, float partial) {
        // The attack's last packet precedes the final pulse by 123 ticks.
    }

    private boolean inside(EntityPlayer player) {
        if (!player.isEntityAlive() || player.capabilities.isCreativeMode
            || player.capabilities.disableDamage
            || player.worldObj != source.worldObj
            || player.worldObj.getEntityByID(player.getEntityId()) != player) return false;
        double x = player.posX - field.x, z = player.posZ - field.z;
        double dy = player.boundingBox.minY - field.y;
        return x * x + z * z <= field.radius * field.radius && dy >= -1.01 && dy <= 5.01;
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (source == null || event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || source.worldObj != mc.theWorld
            || viewer != mc.thePlayer
            || mc.theWorld.getEntityByID(source.getEntityId()) != source
            || !source.isCourtBattle()
            || !source.isEntityAlive()
            || source.ticksExisted - start > LAST + 5) {
            reset();
            return;
        }
        for (int i = players.size() - 1; i >= 0; --i) if (!inside(players.get(i))) {
            if (players.get(i) == viewer) local = false;
            players.remove(i);
        }
        if (players.isEmpty()) reset();
    }

    static double pulse(double age) {
        if (age < 0 || age > LAST + 5) return 0;
        int beat = Math.min(CourtClock.PULSES, Math.max(1, (int) Math.round(age / CourtClock.INTERVAL)));
        double k = age - beat * CourtClock.INTERVAL;
        return CourtLight.hold(k, -4, 0, .15, 5);
    }

    @SubscribeEvent
    public void edge(RenderGameOverlayEvent.Post e) {
        if (!local || source == null || e.type != RenderGameOverlayEvent.ElementType.ALL) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (viewer != mc.thePlayer || mc.gameSettings.thirdPersonView != 0 || mc.gameSettings.hideGUI) return;
        double t = source.ticksExisted - start + e.partialTicks;
        double beat = pulse(t), state = CourtLight.hold(t, 0, 8, LAST, LAST + 5);
        if (state <= .001) return;
        int w = e.resolution.getScaledWidth(), h = e.resolution.getScaledHeight();
        try (GlScope ignored = new GlScope()) {
            FineRuneRenderer.unlit();
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glShadeModel(GL11.GL_SMOOTH);
            boolean shader = TechniqueMaterial.COURT.bind(t, CourtClock.BOIL);
            try {
                Tessellator.instance.startDrawingQuads();
                double span = Math.min(w * .112, h * (.134 + beat * .045));
                double strength = state * (shader ? .49 + beat * .48 : .11 + beat * .17);
                for (int side = 0; side <= 1; ++side) {
                    double x = side * w, sign = side == 0 ? 1 : -1;
                    int parts = shader ? 1 : 48;
                    for (int j = 0; j < parts; ++j) {
                        double v = (double) j / parts, u = (j + 1.) / parts;
                        double a = shader ? 1 : .65 + .28 * Math.sin(26 * v - .22 * t + side);
                        double b = shader ? 1 : .65 + .28 * Math.sin(26 * u - .22 * t + side);
                        double offset = 6 + side * 1.27;
                        light.vertex(x, h * v, 0, 0, offset + v, 0xFF4922, strength);
                        light.vertex(x + sign * span * a, h * v, 0, 1, offset + v, 0xFF722E, 0);
                        light.vertex(x + sign * span * b, h * u, 0, 1, offset + u, 0xFF722E, 0);
                        light.vertex(x, h * u, 0, 0, offset + u, 0xFF4922, strength);
                    }
                }
                Tessellator.instance.draw();
            } finally {
                if (shader) ShaderProgram.unbind();
            }
        }
    }

    // Heat reaches the outer seams after the breastplate. A second, narrow trace travels inside the glow.
    static double conduction(double age, double delay) {
        double t = age - delay;
        return CourtLight.hold(age, 0, 5, LAST + 1, LAST + 5)
            * (.22 + .78 * Math.max(pulse(t), .63 * CourtLight.hold(t, 0, 2, 2.5, 9)));
    }

    private double x, y, z, sin, cos;

    private void trace(double a, double b, double c, double u, double v, double w, double heat, double next) {
        double x0 = x + a * cos - c * sin, z0 = z + a * sin + c * cos;
        double x1 = x + u * cos - w * sin, z1 = z + u * sin + w * cos;
        light.ray(x0, y + b, z0, x1, y + v, z1, .054, .041, 0xFF2706, heat * .41, next * .41);
        light.ray(x0, y + b, z0, x1, y + v, z1, .015, .012, 0xFFB052, heat, next);
    }

    private void seams(EntityPlayer actor, double p, double age, boolean compact) {
        double yaw = Math.toRadians(
            actor.prevRenderYawOffset
                + p * MathHelper.wrapAngleTo180_float(actor.renderYawOffset - actor.prevRenderYawOffset));
        sin = Math.sin(yaw);
        cos = Math.cos(yaw);
        double walk = Math.min(1, actor.prevLimbSwingAmount + p * (actor.limbSwingAmount - actor.prevLimbSwingAmount));
        double swing = Math.cos((actor.limbSwing - (1 - p) * actor.limbSwingAmount) * .6662) * walk;
        double crouch = actor.isSneaking() ? .17 : 0;
        double chest = 1.15 - crouch, shoulder = chest + .15, waist = .78 - .34 * crouch;
        double core = conduction(age, 0), join = conduction(age, 1), elbow = conduction(age, 2.3);
        double tip = conduction(age, 3.6);
        double armor = actor.getCurrentArmor(2) == null ? .139 : .202;
        for (int side = -1; side <= 1; side += 2) {
            double arm = side * .37;
            double stride = side * swing;
            double handY = shoulder - .54 * Math.cos(stride);
            double footY = waist - .64 * Math.cos(1.32 * stride);
            for (int face = -1; face <= 1; face += 2) {
                double d = armor * face;
                double cuff = d + .54 * Math.sin(stride);
                double boot = face * .164 - .64 * Math.sin(1.32 * stride) - crouch;
                trace(0, chest, d, side * .18, chest + .066, d, core, core);
                trace(side * .18, chest + .066, d, arm, shoulder, d, core, join);
                trace(arm, shoulder, d, arm + side * .032, (shoulder + handY) * .5, (d + cuff) * .5, join, elbow);
                trace(arm + side * .032, (shoulder + handY) * .5, (d + cuff) * .5, arm, handY, cuff, elbow, tip);
                trace(0, chest, d, side * .173, chest - .165, d, core, join);
                trace(side * .173, chest - .165, d, side * .112, waist, d, join, elbow);
                trace(side * .112, waist, d, side * .126, footY, boot, elbow, tip);
            }
            trace(arm, handY, -.14 + .54 * Math.sin(stride), arm, handY, .14 + .54 * Math.sin(stride), tip, tip);
        }
        int n = compact ? 12 : 32;
        for (int i = 0; i < n; i++) {
            double f = (age * .042 + CourtLight.noise(i + 19)) % 1;
            double a = i * 2.4 + .042 * age, radius = .29 + (.19 + core * .11) * f;
            double u = x + radius * Math.sin(a), v = z + radius * Math.cos(a);
            double h = y + .15 + CourtLight.noise(i + 42) * .88 + f * .85;
            double width = .016 + .018 * core, strength = (.31 + .68 * core) * Math.sin(f * Math.PI);
            light.ray(
                u,
                h,
                v,
                u + .054 * Math.cos(a),
                h + .16 + .19 * core,
                v + .054 * Math.sin(a),
                width,
                .002,
                0xFF4913,
                strength,
                0);
            if (!compact) {
                light.ray(u, h, v, u, h + .072, v, .018, .004, 0xFFD476, strength, 0);
                if (i % 3 == 0) {
                    double steam = strength * conduction(age, 3.6);
                    double drift = .14 * Math.sin(age * .21 + i);
                    light.ray(u, h + .19, v, u + drift, h + .74, v - drift, .055, .18, 0xFFD8B1, steam * .36, 0);
                }
            }
        }
    }

    @SubscribeEvent
    public void bodies(RenderWorldLastEvent e) {
        if (source == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (players.size() == 1 && local && mc.renderViewEntity == viewer && mc.gameSettings.thirdPersonView == 0)
            return;
        double p = e.partialTicks, age = source.ticksExisted - start + p;
        if (age < 0 || age > LAST + 5) return;
        try (GlScope ignored = new GlScope()) {
            FineRuneRenderer.unlit();
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glShadeModel(GL11.GL_SMOOTH);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            light.viewpoint(ActiveRenderInfo.objectX, ActiveRenderInfo.objectY, ActiveRenderInfo.objectZ);
            boolean shader = TechniqueMaterial.COURT.bind(age, CourtClock.BOIL);
            try {
                Tessellator.instance.startDrawingQuads();
                for (EntityPlayer actor : players) {
                    if (actor == mc.renderViewEntity && mc.gameSettings.thirdPersonView == 0
                        || actor.isInvisibleToPlayer(viewer)) continue;
                    x = actor.lastTickPosX + p * (actor.posX - actor.lastTickPosX) - RenderManager.renderPosX;
                    y = actor.lastTickPosY + p * (actor.posY - actor.lastTickPosY)
                        - actor.yOffset
                        - RenderManager.renderPosY;
                    z = actor.lastTickPosZ + p * (actor.posZ - actor.lastTickPosZ) - RenderManager.renderPosZ;
                    double distance = x * x + y * y + z * z;
                    if (distance < 64 * 64)
                        seams(actor, p, age, mc.gameSettings.particleSetting > 0 || distance > 24 * 24);
                }
                Tessellator.instance.draw();
            } finally {
                if (shader) ShaderProgram.unbind();
            }
        }
    }
}
