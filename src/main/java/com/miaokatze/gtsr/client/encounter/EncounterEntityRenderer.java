// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;

/** The imported rig uses world units; dormant throne is exactly spawn frame zero. */
public final class EncounterEntityRenderer extends Render {

    private final RigRepository repository;
    private final String code;

    public EncounterEntityRenderer(RigRepository repository, String code) {
        this.repository = repository;
        this.code = code;
        shadowSize = code.equals("dc-10") ? 2.0F : 0.4F;
    }

    @Override
    public void doRender(Entity entity, double x, double y, double z, float yaw, float partial) {
        RigAsset asset = repository.get(code);
        if (asset == null) return;
        String clip = "idle";
        double time = entity.ticksExisted + partial;
        double form = -1;
        if (entity instanceof EntitySilentKing) {
            EntitySilentKing king = (EntitySilentKing) entity;
            form = BossRigMotion.formTick(king.getCombatPhase(), king.getLockTicks(), partial);
            int state = king.getEncounterState();
            time = king.getVisualPhaseTicks() + partial;
            if (state == 0) {
                clip = "spawn";
                time = 0;
            } else if (state == 1) {
                clip = "spawn";
                time *= 104.0 / EntitySilentKing.AWAKENING_TICKS;
            } else if (state == 4) {
                clip = "death";
                time = king.getDeathAnimationTicks() + partial;
            } else if (state == 2) {
                int skill = king.getSkillId();
                if (king.isExposed()) {
                    clip = "exposed";
                } else if (skill != 0) {
                    clip = BossRigMotion.kingClip(skill);
                    time = RoyalSkillVisual.poseTime(skill, king.getSkillTicks() + partial);
                } else if (king.getMeteorTicks() >= 0) {
                    clip = "crown_gaze";
                    time = king.getMeteorTicks() + partial;
                }
            }
        } else if (entity instanceof EntityResidualOathguard) {
            EntityResidualOathguard guard = (EntityResidualOathguard) entity;
            if (guard.getHealth() <= 0) {
                clip = "death";
                time = Math.min(48, guard.getDeathAnimationTicks() + partial);
            } else
                if (guard.getEncounterState() == 1 && guard.getVisualPhaseTicks() < EntityResidualOathguard.RECOVERED) {
                    clip = "attack";
                    double swing = guard.getVisualPhaseTicks() + partial;
                    int strike = EntityResidualOathguard.WINDUP;
                    time = swing < strike ? swing * 15 / strike
                        : 15 + (swing - strike) * 15 / (EntityResidualOathguard.RECOVERED - strike);
                } else if ((guard.getEncounterState() == 1 || guard.getEncounterState() == 2)
                    && guard.limbSwingAmount > 0.02F) clip = "walk";
        }
        try (GlScope scope = new GlScope()) {
            GL11.glTranslated(x, y, z);
            float facing = entity instanceof EntitySilentKing ? ((EntitySilentKing) entity).getHomeYaw()
                : entity instanceof EntityResidualOathguard
                    && ((EntityResidualOathguard) entity).getEncounterState() == 0
                        ? ((EntityResidualOathguard) entity).getHomeYaw()
                        : yaw;
            GL11.glRotatef(180 - facing, 0, 1, 0);
            GL11.glEnable(GL11.GL_NORMALIZE);
            RigAsset.light(entity.getBrightnessForRender(partial), entity instanceof EntitySilentKing);
            asset.render(
                clip,
                time,
                ((com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase) entity)
                    .getDeathAlpha(partial) * CubeRuneParticle.spawnAlpha(entity, partial),
                form,
                asset.texture);
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.objectMouseOver != null && mc.objectMouseOver.entityHit == entity) {
            try (GlScope scope = new GlScope()) {
                String label = entity instanceof EntitySilentKing king
                    && king.getEncounterState() == EntitySilentKing.DORMANT
                        ? net.minecraft.util.StatCollector.translateToLocal("echo.name.throne")
                        : EchoBossStyle.name(code, entity instanceof EntitySilentKing);
                func_147906_a(entity, label, x, y, z, 32);
            }
        }
    }

    @Override
    protected ResourceLocation getEntityTexture(Entity entity) {
        return new ResourceLocation("gtsr", "liminal/" + code + "/textures/model/" + code + ".png");
    }
}
