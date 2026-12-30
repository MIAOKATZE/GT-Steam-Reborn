// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.INetHandler;
import net.minecraft.util.Vec3;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.network.ClientRecipientIdentity;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects.GravitySignal;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTraction;
import com.miaokatze.gtsr.common.weapons.WeaponPose;
import com.miaokatze.gtsr.config.Config;
import com.miaokatze.miaokatzecore.client.camera.WorldCameraHooks;
import com.miaokatze.miaokatzecore.client.camera.WorldCameras;

/** Only the server's catch can turn a player. A floor warning or nearby impact never grants camera control. */
public final class GravityView {

    private static final Map<EntityPlayer, GravityView> HELD = new IdentityHashMap<>();
    private static RoyalTraction drift;
    private final ClientRecipientIdentity.Audience audience;
    private final EntitySilentKing king;
    private final int sequence, skill, start, release, end;
    private final ThroneLight light;
    private int sinceLanding = -1;
    private int watchedTick = -1, stalled;

    private GravityView(ClientRecipientIdentity.Audience audience, EntitySilentKing king, int sequence,
        EntityPlayer p) {
        this.audience = audience;
        this.king = king;
        this.sequence = sequence;
        boolean prison = (sequence & 31) == RoyalGravity.PRISON_SLOT;
        skill = prison ? EntitySilentKing.SKILL_VERDICT : EntitySilentKing.SKILL_THRONE;
        start = prison ? RoyalGravity.GATHER : RoyalGravity.FIRST;
        release = prison ? RoyalGravity.RELEASE : RoyalGravity.contact(1);
        end = prison ? release : start + RoyalGravity.UPRIGHT;
        light = prison ? null : new ThroneLight(p, HELD.size() < 8 || p == Minecraft.getMinecraft().thePlayer);
    }

    static void receive(CombatEffects.GravitySignal s, INetHandler connection) {
        var audience = ClientRecipientIdentity.capture(connection, s.dimension, s.recipient);
        if (audience == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        mc.func_152344_a(() -> {
            if (!audience.current()) return;
            // The local session profile may not equal the UUID assigned by the server at login.
            boolean local = s.victim.equals(audience.player());
            Entity target = local ? mc.thePlayer : mc.theWorld.getEntityByID(s.target);
            if (!(target instanceof EntityPlayer p) || p.getEntityId() != s.target
                || !local && (p == mc.thePlayer || !p.getUniqueID()
                    .equals(s.victim)))
                return;
            if (s.drift != 0) {
                if (local && mc.theWorld.getEntityByID(s.entity) instanceof EntitySilentKing king
                    && king.getUniqueID()
                        .equals(s.source)
                    && (drift == null || !drift.current(p))) drift = RoyalTraction.local(p, king, s);
                return;
            }
            GravityView old = HELD.get(p);
            if (s.edge == GravitySignal.CANCEL || s.edge == GravitySignal.LANDED) {
                if (old != null && old.sequence == s.sequence
                    && old.king.getUniqueID()
                        .equals(s.source)) {
                    boolean contact = s.edge == GravitySignal.LANDED;
                    if (local) GripInterpolation.release(p, contact);
                    if (!contact || old.end == old.release) HELD.remove(p);
                    else if (old.sinceLanding < 0) {
                        // The server has landed this body. Start recovery here even if the local cast clock is late.
                        old.sinceLanding = 0;
                        old.stalled = 0;
                    }
                }
                return;
            }
            Entity caster = mc.theWorld.getEntityByID(s.entity);
            if (!(caster instanceof EntitySilentKing king) || !king.getUniqueID()
                .equals(s.source) || !king.isEntityAlive() || !p.isEntityAlive()) return;
            if (old != null && old.king == king && old.sequence == s.sequence) return;
            GravityView grip = new GravityView(audience, king, s.sequence, p);
            if (s.edge >= GravitySignal.RECOVER) grip.sinceLanding = s.edge - GravitySignal.RECOVER;
            HELD.put(p, grip);
        });
    }

    private boolean expired() {
        if (sinceLanding >= 0) return release + ++sinceLanding >= end;
        int now = king.getSkillTicks();
        // A slow fight may legitimately take much longer than the local timer. Time out only a stuck watcher.
        stalled = now == watchedTick ? stalled + 1 : 0;
        watchedTick = now;
        return stalled > RoyalGravity.HOLD || progress() >= end;
    }

    /** Prediction can reach a release several ticks before the server lands a victim. Wait for its release edge. */
    static int progress(int predicted, int release, int sinceLanding) {
        if (sinceLanding >= 0) return release + sinceLanding;
        return predicted >= release + 20 ? predicted : Math.min(predicted, release - 1);
    }

    private int progress() {
        return progress(king.getSkillTicks(), release, sinceLanding);
    }

    public static boolean held(EntityPlayer p) {
        if (!posing(p)) return false;
        GravityView grip = HELD.get(p);
        return grip.sinceLanding < 0 && grip.progress() < grip.release;
    }

    /** The released victim can already walk while their armour, cape and held item are still righting. */
    public static boolean posing(EntityPlayer p) {
        if (HELD.isEmpty()) return false;
        GravityView grip = HELD.get(p);
        return grip != null && p.isEntityAlive()
            && !p.isPlayerSleeping()
            && p.worldObj == Minecraft.getMinecraft().theWorld
            && grip.king.isEntityAlive()
            && grip.king.getSkillId() == grip.skill
            && grip.progress() < grip.end;
    }

    static boolean gathered(EntityPlayer p) {
        return posing(p) && HELD.get(p).skill == EntitySilentKing.SKILL_VERDICT;
    }

    /** The body inside the falling shell can still be well above the disk when its impact packet arrives. */
    static boolean captiveImpact(EntityPlayer p, CombatEffects.Signal signal) {
        if (HELD.isEmpty()) return false;
        GravityView grip = HELD.get(p);
        return grip != null && grip.skill == signal.skill
            && grip.king.getEntityId() == signal.entity
            && grip.king.getUniqueID()
                .equals(signal.source)
            && signal.sequence == grip.sequence + 4
            && posing(p);
    }

    public static void drift(EntityPlayer p) {
        if (drift != null) drift.predict(p);
    }

    static void tick(Minecraft mc) {
        if (drift != null && (mc.theWorld == null || !drift.current(mc.thePlayer))) drift = null;
        if (HELD.isEmpty()) return;
        if (mc.theWorld == null || mc.thePlayer == null || !mc.thePlayer.isEntityAlive()) {
            HELD.clear();
            return;
        }
        if (mc.isGamePaused()) return;
        HELD.entrySet()
            .removeIf(entry -> {
                GravityView grip = entry.getValue();
                EntityPlayer p = entry.getKey();
                EntitySilentKing king = grip.king;
                if (grip.light != null) grip.light.sample(p);
                return !grip.audience.current() || !p.isEntityAlive()
                    || !king.isEntityAlive()
                    || mc.theWorld.getEntityByID(p.getEntityId()) != p
                    || mc.theWorld.getEntityByID(king.getEntityId()) != king
                    || king.getSkillId() != grip.skill
                    || grip.expired();
            });
    }

    private static float roll(EntityPlayer p, float partial) {
        if (!posing(p)) return 0;
        GravityView grip = HELD.get(p);
        double t = grip.progress() + (grip.stalled == 0 ? partial : 1);
        if (grip.skill == EntitySilentKing.SKILL_VERDICT)
            return (float) (RoyalGravity.gather(t) * Math.min(1, (RoyalGravity.RELEASE - t) / 9)
                * (5 + 8 * Math.sin((t - RoyalGravity.GATHER) * .1)));
        return BattlePulse.inversion(t - grip.start);
    }

    static float camera(Minecraft mc, float partial) {
        if (HELD.isEmpty() || !Config.prosperityThroneInversion
            || Config.prosperityCameraStrength <= 0
            || mc.thePlayer == null
            || mc.gameSettings.thirdPersonView != 0
            || mc.renderViewEntity != mc.thePlayer
            || mc.currentScreen != null
            || mc.gameSettings.debugCamEnable
            || WorldCameras.currentOwnerId() != null
            || WorldCameraHooks.orthographicActive()
            || WorldCameraHooks.frame() != null) return 0;
        return roll(mc.thePlayer, partial);
    }

    /** Rotate the eye about the same mid-body pivot as the armour, keeping the near plane above the paving. */
    public static float eyeDescent(EntityPlayer p, float turn) {
        if (turn == 0 || p == null) return 0;
        return (float) Math.min(1.36, Math.max(0, 1.62 - p.height * .5) * (1 - Math.cos(Math.toRadians(turn))));
    }

    /** Inside vanilla's body-yaw matrix and its push/pop pair. Armor, held items and cape share this pivot. */
    public static void body(EntityPlayer p, float partial) {
        float brace = CrushFeedback.weight(p, partial);
        if (brace > 0) {
            GL11.glTranslatef(0, -CrushFeedback.drop(p.isSneaking(), brace), -.30F * brace);
            return;
        }
        float degrees = roll(p, partial);
        if (!HELD.isEmpty() && posing(p)) {
            GravityView grip = HELD.get(p);
            if (grip.light != null) {
                double age = grip.progress() - grip.start + (grip.stalled == 0 ? partial : 1);
                grip.light.prepare(p, age, degrees, grip.sinceLanding >= 0);
                double correction = grip.light.descent(p, partial);
                if (correction < 0) GL11.glTranslated(0, correction, 0);
            }
        }
        if (degrees == 0) return;
        float centre = p.height * .5F;
        GL11.glTranslatef(0, centre, 0);
        GL11.glRotatef(-degrees, 0, 0, 1);
        GL11.glTranslatef(0, -centre, 0);
    }

    public static boolean bracing(EntityPlayer p) {
        return CrushFeedback.weight(p, 1) > 0 || CrushFeedback.weight(p, 0) > 0;
    }

    /** Guns draw after RenderPlayer has popped the body matrix. Keep their visual sockets in the same frame. */
    public static Vec3 weaponOrigin(EntityPlayer p, Vec3 origin, float partial, boolean first) {
        if (!first && posing(p)) {
            ThroneLight light = HELD.get(p).light;
            if (light != null) {
                double correction = light.descent(p, partial);
                if (correction < 0) {
                    // WeaponView rotates this point about the unadjusted player. Convert world down into
                    // the socket's frame first, otherwise a fully inverted gun would travel upward.
                    double turn = Math.toRadians(roll(p, partial)), yaw = Math.toRadians(WeaponPose.yaw(p, partial));
                    double side = correction * Math.sin(turn);
                    return origin.addVector(side * Math.cos(yaw), correction * Math.cos(turn), side * Math.sin(yaw));
                }
            }
        }
        float w = CrushFeedback.weight(p, partial);
        if (w <= 0) return origin;
        if (first) {
            float drop = BattleCamera.eyeDrop(p);
            if (drop == 0) return origin;
            Vec3 up = WeaponPose.up(p, partial);
            return origin.addVector(-up.xCoord * drop, -up.yCoord * drop, -up.zCoord * drop);
        }
        double yaw = Math.toRadians(WeaponPose.yaw(p, partial));
        return origin
            .addVector(-Math.sin(yaw) * .30 * w, -CrushFeedback.drop(p.isSneaking(), w), Math.cos(yaw) * .30 * w);
    }

    /** A world-space gun follows the body in third person and counters camera roll in first person. */
    public static float weaponRoll(EntityPlayer p, float partial, boolean firstPerson) {
        return firstPerson ? camera(Minecraft.getMinecraft(), partial) : roll(p, partial);
    }

    /** An uneven bend at the hips keeps suspended players from running in mid-air. Never touch weapon aim. */
    public static void pose(ModelBiped model, Entity actor, float age) {
        if (age == 0 || !(actor instanceof EntityPlayer p)) return;
        if (!posing(p)) {
            CrushFeedback.brace(model, p, CrushFeedback.weight(p, age - p.ticksExisted));
            return;
        }
        GravityView grip = HELD.get(p);
        double t = grip.progress() - grip.start + Math.max(0, Math.min(1, age - p.ticksExisted));
        float weight = grip.skill == EntitySilentKing.SKILL_VERDICT
            ? (float) (RoyalGravity.gather(t + grip.start) * Math.min(1, (grip.end - grip.start - t) / 5))
            : (float) Math.max(RoyalGravity.rise(t), RoyalGravity.inversion(t));
        float swing = (float) Math.sin(t * .32);
        model.bipedLeftLeg.rotateAngleX += weight * (.27F + .08F * swing - model.bipedLeftLeg.rotateAngleX);
        model.bipedRightLeg.rotateAngleX += weight * (-.44F - .10F * swing - model.bipedRightLeg.rotateAngleX);
        if (p.getHeldItem() == null) {
            model.bipedLeftArm.rotateAngleZ -= weight * (.58F - .13F * swing);
            model.bipedRightArm.rotateAngleZ += weight * (.79F + .11F * swing);
        }
        if (grip.light != null) grip.light.underlay(p, model, HELD.size());
    }
}
