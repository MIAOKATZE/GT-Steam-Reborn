// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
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
    private static int hurt, stasisImpactUntil;
    private static float viewImpulse, inversion, compression, eyeDrop, descent;

    private BattleCamera() {}

    static void clear() {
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
            player = mc.thePlayer;
            hurt = player.hurtTime;
            MOTION.begin(s);
        } else if (!mc.isGamePaused()) {
            if (player.hurtTime > hurt && player.ticksExisted >= stasisImpactUntil)
                MOTION.queue(.94, player.attackedAtYaw);
            hurt = player.hurtTime;
            MOTION.tick(s);
        }
        boss = s;
    }

    static void stasis(EntityPlayer victim) {
        if (player != victim || boss == null || boss.kind != SceneBossSignal.COURT) return;
        stasisImpactUntil = player.ticksExisted + 4;
        MOTION.court(11, 0, 1, .27);
    }

    public static void strike(Minecraft mc, CombatEffects.Signal s) {
        if (s.palette == 4 && s.skill == 11) return;
        if (boss == null || boss.entity != s.entity || !live(mc) || s.stage != 1) return;
        boolean throne = boss.kind == SceneBossSignal.KING && s.skill == EntitySilentKing.SKILL_THRONE;
        boolean captive = boss.kind == SceneBossSignal.KING && GravityView.captiveImpact(player, s);
        double proximity = captive ? 1
            : BattlePulse.proximity(s.geometry, player.posX, player.boundingBox.minY, player.posZ);
        if (proximity <= 0) return;
        if (boss.kind == SceneBossSignal.KING && s.skill == EntitySilentKing.SKILL_ECHO) {
            boolean inside = s.geometry.contains(player.posX, player.boundingBox.minY, player.posZ);
            MOTION.crush(proximity * (inside ? 1 : .18), (s.sequence & 31) >= 4);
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
            if (s.skill == EntitySilentKing.SKILL_PULSE && !RoyalCue.heard()) return;
            double axis = switch (s.skill) {
                case EntitySilentKing.SKILL_EDICT -> RoyalCue.aisle(s.sequence);
                case EntitySilentKing.SKILL_SEAL -> beat == 0 ? 1 : -1;
                case EntitySilentKing.SKILL_ORBIT -> mc.theWorld.getEntityByID(s.entity) instanceof EntitySilentKing k
                    && k.getCombatPhase() == 4 ? -1 : 1;
                case EntitySilentKing.SKILL_SWEEP -> switch (s.direction) {
                        case 2 -> -Math.cos(yaw);
                        case 3 -> Math.cos(yaw);
                        case 4 -> -Math.sin(yaw);
                        case 5 -> Math.sin(yaw);
                        default -> 0;
                    };
                default -> 0;
            };
            boolean inside = s.geometry.contains(player.posX, player.boundingBox.minY, player.posZ);
            MOTION.royal(s.skill, beat, proximity * (inside || captive ? 1 : .23), axis);
            return;
        }
        if (boss.kind == SceneBossSignal.FOUNDRY) {
            if (s.skill == 2) return; // A warning lane is not a measured contact.
            boolean inside = s.geometry.contains(player.posX, player.boundingBox.minY, player.posZ);
            MOTION.foundry(s.skill, s.direction, proximity * (inside ? 1 : .19), bearing);
            return;
        }
        if (boss.kind == SceneBossSignal.HIVE || boss.kind == SceneBossSignal.CAUSAL_OBSERVER
            || boss.kind == SceneBossSignal.COURT) {
            if (!s.geometry.sharesFloor(world, player.posX, player.boundingBox.minY, player.posZ)) return;
            boolean inside = s.geometry.contains(player.posX, player.boundingBox.minY, player.posZ);
            if (boss.kind == SceneBossSignal.COURT) {
                CombatGeometry cut = s.geometry;
                if (cut.shape == CombatGeometry.LINE) {
                    // The start of a long cut can be far behind the camera. Bank across its plane.
                    double dx = cut.tx - cut.x, dz = cut.tz - cut.z;
                    bearing = 3.125 * (dz * Math.cos(yaw) - dx * Math.sin(yaw)) / Math.max(1, Math.hypot(dx, dz));
                }
                MOTION.court(s.skill, s.sequence & 31, proximity * (inside ? 1 : .08), bearing);
                return;
            }
            if (boss.kind == SceneBossSignal.CAUSAL_OBSERVER) {
                if (s.skill != 6 || inside) MOTION.eye(s.skill, s.direction, proximity * (inside ? 1 : .11), bearing);
                return;
            }
            int beat = HiveClock.beat(s.skill, s.sequence, s.direction);
            MOTION.hive(s.skill, beat, proximity * (inside ? 1 : .13), bearing);
            return;
        }
        MOTION.queue(proximity * .68, bearing);
    }

    public static boolean charge(Minecraft mc, int entity, CombatGeometry swept) {
        if (boss == null || boss.kind != SceneBossSignal.FOUNDRY || boss.entity != entity || !live(mc)) return false;
        double proximity = BattlePulse.pass(swept, player.posX, player.boundingBox.minY, player.posZ);
        if (proximity <= 0) return false;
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
        float quiet = RoyalCue.silence(partial);
        float star = RoyalCue.approach(player, partial);
        if (compression == 0 && !MOTION.moving() && quiet == 0 && star == 0) return incoming;
        float aim = player.isUsingItem() ? 1 : PortableWeaponClient.focusProgress();
        viewImpulse = BattlePulse.lens(Config.prosperityCameraStrength, aim, incoming, mc.gameSettings.fovSetting);
        eyeDrop = viewImpulse * .39F * compression;
        float shift = MOTION.widen(partial) - 4.6F * compression - 2.35F * quiet - 1.35F * star;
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
        float hush = RoyalCue.silence(event.partialTicks);
        if (!MOTION.moving() && weight == 0 && hush == 0) return;
        float scale = strength();
        if (scale <= 0 || Minecraft.getMinecraft().gameSettings.hideGUI) return;
        int alpha = (int) (scale
            * (Math.max(47 * MOTION.broad(event.partialTicks), 82 * weight) + 32 * MOTION.impact(event.partialTicks)));
        alpha = Math.max(alpha, (int) (scale * hush * (RoyalCue.heard() ? 88 : 60)));
        if (alpha == 0) return;
        int w = event.resolution.getScaledWidth(), h = event.resolution.getScaledHeight();
        int tint = weight > 0 ? 0x201726
            : hush > 0 ? RoyalCue.heard() ? 0x672A1C : 0x11202C : EchoBossStyle.palette(boss.code);
        try (GlScope ignored = new GlScope()) {
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            INSTANCE.drawGradientRect(0, 0, w, h / 6, alpha << 24 | tint, tint);
            INSTANCE.drawGradientRect(0, h - h / 6, w, h, tint, alpha << 24 | tint);
        }
    }
}
