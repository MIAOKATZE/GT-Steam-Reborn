// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.weapons.PortableWeaponClient;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverPattern;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.config.Config;
import com.miaokatze.miaokatzecore.client.camera.WorldCameraHooks;

/** Client presentation only. Never steer the player, displace the crosshair or write GameSettings. */
public final class BattleCamera extends Gui {

    private static final BattleCamera INSTANCE = new BattleCamera();
    private static final BattlePulse MOTION = new BattlePulse();
    private static WorldClient world;
    private static EntityClientPlayerMP player;
    private static SceneBossSignal boss;
    private static CombatEffects.Signal movingTool;
    private static int nextToolAge;
    private static CombatEffects.Signal sweepingWing;
    private static int hurt, stasisImpactUntil;
    private static float viewImpulse, inversion, compression, eyeDrop, descent;

    private BattleCamera() {}

    static void clear() {
        movingTool = null;
        sweepingWing = null;
        stasisImpactUntil = 0;
        player = null;
        world = null;
        boss = null;
        viewImpulse = inversion = compression = eyeDrop = descent = 0;
    }

    static float eyeDrop(EntityPlayer owner) {
        return owner == player ? eyeDrop : 0;
    }

    static void tick(Minecraft mc, SceneBossSignal s) {
        if (s == null || s.score() == 0 || mc.thePlayer == null || !mc.thePlayer.isEntityAlive()) {
            if (boss != null) clear();
            return;
        }
        if (world != mc.theWorld || player != mc.thePlayer
            || boss == null
            || boss.kind != s.kind
            || !boss.site.equals(s.site)
            || boss.entity != s.entity) {
            world = mc.theWorld;
            movingTool = null;
            sweepingWing = null;
            player = mc.thePlayer;
            hurt = player.hurtTime;
            MOTION.begin(s);
        } else if (!mc.isGamePaused()) {
            if (player.hurtTime > hurt && player.ticksExisted >= stasisImpactUntil)
                MOTION.queue(.94, player.attackedAtYaw);
            hurt = player.hurtTime;
            if (movingTool != null) followTool(movingTool, false);
            if (sweepingWing != null) followWing(sweepingWing);
            MOTION.tick(s);
        }
        boss = s;
    }

    static void stasis(EntityPlayer victim) {
        if (player != victim || boss == null || boss.kind != SceneBossSignal.COURT) return;
        stasisImpactUntil = player.ticksExisted + 4;
        MOTION.court(11, 0, 1, .27);
    }

    private static void followTool(CombatEffects.Signal s, boolean first) {
        if (!live(Minecraft.getMinecraft()) || !(world.getEntityByID(s.entity) instanceof EntityOldEcho machine)
            || !machine.getUniqueID()
                .equals(s.source)
            || machine.getSkillId() != s.skill
            || !machine.isEntityAlive()
            || FoundryClock.stopped(machine.foundryFlags()) != 0) {
            movingTool = null;
            return;
        }
        int age = first ? FoundryClock.contact(s.skill, 0) : machine.getSkillTicks();
        if (first) nextToolAge = age;
        if (age < nextToolAge) return;
        if (age > FoundryClock.through(s.skill)) {
            movingTool = null;
            return;
        }
        int beat = FoundryClock.liveBeat(s.skill, age);
        if (beat < 0) return;
        double x = player.posX, y = player.boundingBox.minY, z = player.posZ;
        double strength = BattlePulse.tooling(s.skill, age, s.geometry, x, y, z);
        if (strength <= 0 || !s.geometry.sharesFloor(world, x, y, z) || !machine.canEntityBeSeen(player)) return;
        double bearing = BattlePulse.toolBearing(s.skill, s.geometry, x, z, Math.toRadians(player.rotationYaw));
        MOTION.foundry(s.skill, beat, strength, bearing);
        // One impulse per contact group, including late entrants to a still-live pour.
        nextToolAge = FoundryClock.contact(s.skill, beat + 1);
        if (nextToolAge < 0) movingTool = null;
    }

    private static void followWing(CombatEffects.Signal s) {
        if (!(world.getEntityByID(s.entity) instanceof EntityOldEcho hive) || !hive.getUniqueID()
            .equals(s.source) || hive.getSkillId() != 6) {
            sweepingWing = null;
            return;
        }
        int age = hive.getSkillTicks() - HiveClock.contact(6, s.direction);
        if (age > 18) {
            sweepingWing = null;
            return;
        }
        double x = player.posX, y = player.boundingBox.minY, z = player.posZ;
        if (Math.abs(y - s.geometry.y) > 5 || !HiveClock.wingHit(s.geometry, s.direction, age, x, z)
            || !s.geometry.sharesFloor(world, x, y, z)
            || !hive.canEntityBeSeen(player)) return;
        double yaw = Math.toRadians(player.rotationYaw);
        double bearing = (s.geometry.x - x) * Math.cos(yaw) + (s.geometry.z - z) * Math.sin(yaw);
        MOTION.hive(6, s.direction, 1, bearing);
        sweepingWing = null;
    }

    public static void strike(Minecraft mc, CombatEffects.Signal s) {
        if (s.palette == 4 && s.skill == CourtClock.STASIS) return;
        if (boss == null || boss.entity != s.entity || !live(mc) || s.stage != 1) return;
        if (boss.kind == SceneBossSignal.COURT) {
            CombatGeometry g = s.geometry;
            double feet = player.boundingBox.minY;
            int zone = BattlePulse.courtZone(
                s.skill,
                s.sequence & 31,
                CourtClock.end(s.skill) - s.duration,
                g,
                player.posX,
                feet,
                player.posZ);
            if (zone < 0 || !g.sharesFloor(world, player.posX, feet, player.posZ)) return;
            double angle = Math.atan2(g.tx - g.x, g.tz - g.z)
                + Math.toRadians(player.rotationYaw + CourtClock.area(s.skill, zone).angle);
            MOTION.court(s.skill, zone, 1 - Math.abs(feet - g.y) / 6, 3.125 * Math.cos(angle));
            return;
        }
        if (boss.kind == SceneBossSignal.FOUNDRY && s.skill >= 3 && s.skill <= 10) {
            movingTool = switch (s.skill) {
                case 4, 5, FoundryClock.VENT, FoundryClock.SLAG, 8, FoundryClock.TOW, FoundryClock.FALL -> s;
                default -> null;
            };
            if (movingTool != null) followTool(s, true);
            return;
        }
        if (boss.kind == SceneBossSignal.CAUSAL_OBSERVER) {
            // DO-02 sends a basis. Moving field contacts after this edge use the normal local hurt cue.
            int at = ObserverClock.contact(s.skill, 0);
            if (ObserverClock.causal(s.skill)) {
                if (s.direction == 0 && s.target == player.getEntityId()
                    && s.victim != null
                    && s.victim.equals(s.player)) MOTION.eye(s.skill, 0, 1, 0);
            } else if (s.skill == ObserverClock.NEGATIVE && s.direction == 2) {
                // This edge goes only to the actual shooter.
                MOTION.queue(.5, 0);
            } else
                if (ObserverPattern.covers(s.geometry, s.skill, at, player.posX, player.boundingBox.minY, player.posZ)
                    && s.geometry.sharesFloor(world, player.posX, player.boundingBox.minY, player.posZ)) {
                        MOTION.eye(s.skill, 0, .81, 0);
                    }
            return;
        }
        if (boss.kind == SceneBossSignal.HIVE) {
            if (s.skill == 6) {
                sweepingWing = s;
                followWing(s);
                return;
            }
            // The five darts are still travelling. Only an actual wound drives their camera impulse.
            if (s.skill == 13) return;
        }
        boolean throne = boss.kind == SceneBossSignal.KING && s.skill == EntitySilentKing.SKILL_THRONE;
        boolean captive = boss.kind == SceneBossSignal.KING && GravityView.captiveImpact(player, s);
        double proximity = captive ? 1
            : BattlePulse.proximity(s.geometry, player.posX, player.boundingBox.minY, player.posZ);
        if (proximity <= 0) return;
        if (boss.kind == SceneBossSignal.KING && s.skill == EntitySilentKing.SKILL_ECHO) {
            boolean inside = s.geometry.contains(player.posX, player.boundingBox.minY, player.posZ);
            MOTION.crush(proximity * (inside ? 1 : .18));
            return;
        }
        double yaw = Math.toRadians(player.rotationYaw);
        double bearing = (s.geometry.x - player.posX) * Math.cos(yaw) + (s.geometry.z - player.posZ) * Math.sin(yaw);
        if (throne) {
            MOTION.throne(proximity, bearing, (s.sequence & 31) / 4);
            return;
        }
        if (boss.kind == SceneBossSignal.KING && s.skill > 0) {
            int beat = (s.sequence & 31) / 4;
            // Gameplay direction is the locked world-space mark, not a random screen-side sign.
            double axis = Math.max(-1, Math.min(1, bearing * .32));
            boolean inside = s.geometry.contains(player.posX, player.boundingBox.minY, player.posZ);
            MOTION.royal(s.skill, beat, proximity * (inside || captive ? 1 : .23), axis);
            return;
        }
        if (boss.kind == SceneBossSignal.FOUNDRY) {
            if (s.skill == 2) return; // A warning lane is not a measured contact.
            if (!s.geometry.sharesFloor(world, player.posX, player.boundingBox.minY, player.posZ)) return;
            boolean inside = s.geometry.contains(player.posX, player.boundingBox.minY, player.posZ);
            MOTION.foundry(s.skill, s.direction, proximity * (inside ? 1 : .19), bearing);
            return;
        }
        if (boss.kind == SceneBossSignal.HIVE) {
            if (!s.geometry.sharesFloor(world, player.posX, player.boundingBox.minY, player.posZ)) return;
            boolean inside = s.geometry.contains(player.posX, player.boundingBox.minY, player.posZ);
            if (s.skill == 9 && !inside) return;
            MOTION.hive(s.skill, s.direction, proximity * (inside ? 1 : .13), bearing);
            return;
        }
        MOTION.queue(proximity * .68, bearing);
    }

    public static boolean charge(Minecraft mc, int entity, CombatGeometry swept) {
        if (boss == null || boss.kind != SceneBossSignal.FOUNDRY || boss.entity != entity || !live(mc)) return false;
        double proximity = BattlePulse.pass(swept, player.posX, player.boundingBox.minY, player.posZ);
        if (proximity <= 0 || !swept.sharesFloor(world, player.posX, player.boundingBox.minY, player.posZ))
            return false;
        double yaw = Math.toRadians(player.rotationYaw);
        double bearing = (swept.tx - player.posX) * Math.cos(yaw) + (swept.tz - player.posZ) * Math.sin(yaw);
        MOTION.foundry(2, 0, proximity, bearing);
        return true;
    }

    private static boolean live(Minecraft mc) {
        return player == mc.thePlayer && world == mc.theWorld
            && mc.renderViewEntity == player
            && mc.currentScreen == null
            && !mc.isGamePaused()
            && player.isEntityAlive()
            && !player.isPlayerSleeping();
    }

    private static float strength() {
        if (boss == null || Config.prosperityCameraStrength <= 0 || !live(Minecraft.getMinecraft())) return 0;
        float aim = player.isUsingItem() ? 1 : PortableWeaponClient.focusProgress();
        return BattlePulse.strength(Config.prosperityCameraStrength, aim);
    }

    public static void orient(float partial) {
        CourtStasisView.restrain(Minecraft.getMinecraft().thePlayer);
        // Consume only the preceding projection for this world pass. Hand and secondary views stay still.
        float scaled = viewImpulse, turn = inversion, pressure = compression;
        viewImpulse = inversion = compression = 0;
        descent = GravityView.eyeDescent(Minecraft.getMinecraft().thePlayer, turn);
        if (turn != 0) GL11.glRotatef(turn, 0, 0, 1);
        if (pressure != 0) GL11.glTranslatef(0, eyeDrop, 0);
        if (scaled == 0 || MOTION.impact(partial) == 0) return;
        GL11.glRotatef(scaled * MOTION.roll(partial), 0, 0, 1);
        GL11.glTranslatef(0, scaled * MOTION.lift(partial), 0);
    }

    /** Apply after the view rotations so that down is world-down even at 180 degrees or when looking skyward. */
    public static void finishOrientation() {
        if (descent != 0) GL11.glTranslatef(0, descent, 0);
        descent = 0;
    }

    public static float worldFov(float incoming, float partial) {
        viewImpulse = compression = eyeDrop = 0;
        inversion = GravityView.camera(Minecraft.getMinecraft(), partial);
        if (boss == null || Config.prosperityCameraStrength <= 0) return incoming;
        Minecraft mc = Minecraft.getMinecraft();
        if (!live(mc)) return incoming;
        if (mc.gameSettings.thirdPersonView == 0 && !mc.gameSettings.debugCamEnable && WorldCameraHooks.frame() == null)
            compression = CrushFeedback.weight(player, partial);
        float draw = RoyalCue.shift(player, partial);
        if (compression == 0 && !MOTION.moving() && draw == 0) return incoming;
        float aim = player.isUsingItem() ? 1 : PortableWeaponClient.focusProgress();
        viewImpulse = BattlePulse.lens(Config.prosperityCameraStrength, aim, incoming, mc.gameSettings.fovSetting);
        eyeDrop = viewImpulse * .39F * compression;
        float shift = MOTION.widen(partial) - 4.6F * compression - draw;
        return incoming + viewImpulse * shift * Math.min(1, incoming / 70);
    }

    static float damageTrail(SceneBossSignal s) {
        return boss != null && s.entity == boss.entity && s.kind == boss.kind && s.site.equals(boss.site)
            ? Math.min(s.maxHealth, Math.max(s.health, MOTION.trail()))
            : s.health;
    }

    static void edges(RenderGameOverlayEvent.Post event) {
        if (boss == null) return;
        float weight = CrushFeedback.weight(player, event.partialTicks);
        if (!MOTION.moving() && weight == 0) return;
        float scale = strength();
        if (scale <= 0 || Minecraft.getMinecraft().gameSettings.hideGUI) return;
        int alpha = (int) (scale
            * (Math.max(47 * MOTION.broad(event.partialTicks), 82 * weight) + 32 * MOTION.impact(event.partialTicks)));
        if (alpha == 0) return;
        int w = event.resolution.getScaledWidth(), h = event.resolution.getScaledHeight();
        int tint = weight > 0 ? 0x201726 : EchoBossStyle.palette(boss.code);
        try (GlScope ignored = new GlScope()) {
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            INSTANCE.drawGradientRect(0, 0, w, h / 6, alpha << 24 | tint, tint);
            INSTANCE.drawGradientRect(0, h - h / 6, w, h, tint, alpha << 24 | tint);
        }
    }
}
