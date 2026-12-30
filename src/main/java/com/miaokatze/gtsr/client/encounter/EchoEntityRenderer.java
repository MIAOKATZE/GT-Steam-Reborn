// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;

/** DO02 hangs face down inside the archive rings. Only the combat form turns to pursue a player. */
public final class EchoEntityRenderer extends Render {

    private static final ResourceLocation EXPOSED_EYE = new ResourceLocation(
        "gtsr",
        "liminal/do-02/textures/model/do-02_alt.png");
    private final RigRepository repository;

    public EchoEntityRenderer(RigRepository repository) {
        this.repository = repository;
        shadowSize = .5F;
    }

    @Override
    public void doRender(Entity entity, double x, double y, double z, float yaw, float partial) {
        EntityOldEcho echo = (EntityOldEcho) entity;
        RigAsset asset = repository.get(echo.getKind().code);
        if (asset == null) return;
        try (GlScope scope = new GlScope()) {
            GL11.glTranslated(x, y, z);
            boolean observer = echo.isObserverBattle();
            boolean court = echo.isCourtBattle();
            float facing = echo.getEncounterState() == EntityOldEcho.IDLE ? echo.getHomeYaw() : yaw;
            // Both bosses use the server's head bearing.
            if (observer || court)
                facing = BossRigMotion.facing(echo.prevRotationYawHead, echo.rotationYawHead, partial);
            else if (echo.isMajorBoss() && echo.getEncounterState() != EntityOldEcho.IDLE)
                facing = BossRigMotion.facing(echo.prevRotationYaw, echo.rotationYaw, partial);
            if (com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveBrood.member(echo))
                facing = BossRigMotion.facing(echo.prevRenderYawOffset, echo.renderYawOffset, partial);
            GL11.glRotatef(180 - facing, 0, 1, 0);
            GL11.glEnable(GL11.GL_NORMALIZE);
            if (!echo.isMajorBoss() && !echo.isApparition())
                RigAsset.fillLight(entity.getBrightnessForRender(partial), false);
            if (HiveRetinue.render(echo, asset, partial)) return;
            String clip = echo.getVisualClip();
            double tick = echo.getVisualTicks(partial);
            if (court) {
                // The origin of the restored law rings is their shared hollow centre.
                GL11.glTranslated(0, 6, 0);
                GL11.glScalef(.79F, .79F, .79F);
            } else if (observer) {
                float scale = echo.height / 40F;
                GL11.glScalef(scale, scale, scale);
            } else if (echo.isApparition()) {
                // Pivot the 40-unit rig about its center. Local -Z now looks down at the starter.
                GL11.glTranslatef(0, echo.height * .5F, 0);
                GL11.glRotatef(-90, 1, 0, 0);
                GL11.glScalef(.40F, .40F, .40F);
                GL11.glTranslatef(0, -20, 0);
            }
            if (echo.getHealth() > 0) {
                if (echo.getKind()
                    .isHeavy()) {
                    boolean foundry = echo.getKind() == EchoKind.DC02;
                    int skill = echo.getSkillId();
                    if (echo.getIndustrialBossStage() < 2) {
                        clip = foundry ? "revival" : "spawn";
                        tick = echo.getRevivalTicks() + (echo.getIndustrialBossStage() == 1 ? partial : 0);
                        // Frame 46 is the first complete hive. The dormant boss must remain visible.
                        if (!foundry) tick = 46 + (asset.frames(clip) - 46) * tick / 208;
                    } else if (echo.isExposed()) {
                        clip = "exposed";
                        tick = echo.ticksExisted + partial;
                    } else if (skill > 0) {
                        clip = BossRigMotion.industrialClip(foundry, skill);
                        tick = echo.getSkillTicks() + partial;
                    }
                } else if (echo.getKind()
                    .isMinor()) {
                        int stagger = echo.staggerAge();
                        if (stagger >= 0 && asset.hasClip("stagger")) {
                            clip = "stagger";
                            tick = stagger + partial;
                        } else if (echo.mirrorGuarding()) {
                            int age = echo.mirrorAge();
                            // A late return can end on the shield thrust, never mask the forward hit.
                            if (age >= 0 && age < asset.frames("mirror_return")) {
                                clip = "mirror_return";
                                tick = age + partial;
                            }
                        }
                    } else if ((observer || court) && echo.isExposed()) {
                        clip = "exposed";
                        tick = echo.getSkillTicks() + partial;
                    } else if (echo.getKind() == EchoKind.DO02 && echo.getDemonstrationStage() == 1) {
                        clip = "projection";
                    } else if (echo.getKind() == EchoKind.DO01 && !court) {
                        // The ritual's 120-frame assembly is compressed into the 80-tick spawn window.
                        tick = "spawn".equals(clip) ? tick * 1.5 : tick - 80;
                    }
            } else if (echo.isMajorBoss()) {
                double elapsed = echo.getDeathAnimationTicks() + partial;
                int duration = echo.getDeathAnimationDuration();
                tick = observer && "death_b".equals(clip) ? BossRigMotion.scarDeathTick(elapsed, duration)
                    : BossRigMotion.deathTick(elapsed, duration, asset.frames(clip));
            }
            double form = echo.isMajorBoss()
                ? BossRigMotion.formTick(echo.getCombatPhase(), echo.getPhaseLockTicks(), partial)
                : -1;
            int action = echo.getHealth() > 0 && !echo.isExposed() && !echo.awakening() ? echo.getSkillId() : 0;
            BossPose pose = echo.isMajorBoss() ? BossPose.of(echo, asset.code, clip, tick, action, facing, partial)
                : null;
            asset.render(
                clip,
                tick,
                echo.getDeathAlpha(partial) * CubeRuneParticle.spawnAlpha(echo, partial),
                form,
                observer && echo.isExposed() ? EXPOSED_EYE : asset.texture,
                pose);
            if (pose != null && pose.foundry != null) pose.foundry.cable(echo, partial);
            if (echo.getKind() == EchoKind.DC08) HiveRetinue.veil(echo, partial);
            if (observer) ObserverOptics.draw(echo, asset, partial);
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (!echo.isApparition() && (echo.isCourtBattle() || !echo.getKind()
            .isRitual()) && mc.objectMouseOver != null && mc.objectMouseOver.entityHit == entity) {
            try (GlScope scope = new GlScope()) {
                func_147906_a(entity, EchoBossStyle.name(echo.getKind().code, echo.isMajorBoss()), x, y, z, 32);
            }
        }
    }

    @Override
    protected ResourceLocation getEntityTexture(Entity entity) {
        EntityOldEcho echo = (EntityOldEcho) entity;
        if (echo.isObserverBattle() && echo.isExposed()) return EXPOSED_EYE;
        String code = echo.getKind().code;
        return new ResourceLocation("gtsr", "liminal/" + code + "/textures/model/" + code + ".png");
    }
}
