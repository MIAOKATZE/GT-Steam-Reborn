// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.entity;

import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.entity.RenderLiving;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.common.dimension.prosperity.entity.GTSRCreatureRoster.Species;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.client.registry.RenderingRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * dim78 生物层渲染接线（<b>client only</b>；由 {@code CommonProxy.preInit} 的
 * {@code event.side.isClient()} 分支调用，专用服永不加载本类）。
 * 历史退役三档已移除，当前 {@link Species} 为空表，仅保留空实现以兼容代理接线。
 */
@SideOnly(Side.CLIENT)
public final class GTSRCreatureRenderers {

    private GTSRCreatureRenderers() {}

    /**
     * 注册三档渲染器（preInit，client）。
     * <p>
     * {@code FML 的 RenderingRegistry} 只是在 preInit 期把 {@code (Class, Render)} 收进一张表、
     * 由 {@code RenderManager} 在后期装载，故本方法必须在 {@code EntityRegistry.registerModEntity}
     * 之后调用（同一 preInit 内，见 {@code CommonProxy} 的新增调用顺序）。
     */
    public static void registerAll() {
        for (final Species species : Species.values()) {
            RenderingRegistry.registerEntityRenderingHandler(species.entityClass(), newCreatureRenderer(species));
        }
        GTSteamReborn.LOG.info(
            "[GTSR] creature renderers registered: {} handlers, own skins under assets/gtsr/textures/entity/",
            Integer.valueOf(Species.values().length));
    }

    /** 名册档 → 渲染器实例（模型按申报的 {@code modelClassName()} 取；纹理路径也只在名册申报一次）。 */
    public static RenderLiving newCreatureRenderer(Species species) {
        throw new IllegalArgumentException("No active creature renderer for species: " + species);
    }

    /** 名册申报的自有皮肤路径 → {@link ResourceLocation}（D1 起 domain 恒 {@code gtsr}）。 */
    public static ResourceLocation textureOf(Species species) {
        return new ResourceLocation(species.skinTexturePath());
    }

    /** 无额外 GL 状态改动的通用渲染器（鸽 / 猎手）。 */
    @SideOnly(Side.CLIENT)
    static class RenderLivingVanillaModel extends RenderLiving {

        private final ResourceLocation texture;
        private float deathPartial;

        RenderLivingVanillaModel(ModelBase model, float shadowSize, ResourceLocation texture) {
            super(model, shadowSize);
            this.texture = texture;
        }

        @Override
        public void doRender(EntityLiving entity, double x, double y, double z, float yaw, float partial) {
            // Vanilla's separate red damage pass calls mainModel directly with alpha .4.
            // Suppress that pass for corpses, then restore the client entity fields even on failure.
            int death = entity.deathTime, hurt = entity.hurtTime;
            float previousPartial = deathPartial;
            deathPartial = partial;
            boolean corpse = entity instanceof ProsperityDeathVisual && entity.getHealth() <= 0;
            if (corpse) {
                entity.deathTime = 0;
                entity.hurtTime = 0;
            }
            try {
                super.doRender(entity, x, y, z, yaw, partial);
            } finally {
                entity.deathTime = death;
                entity.hurtTime = hurt;
                deathPartial = previousPartial;
            }
        }

        @Override
        protected void rotateCorpse(EntityLivingBase entity, float age, float yaw, float partial) {
            super.rotateCorpse(entity, age, yaw, partial);
            if (entity instanceof ProsperityDeathVisual && entity.getHealth() <= 0) {
                float progress = Math.min(
                    1,
                    (float) Math.sqrt(
                        Math.max(
                            0,
                            (((ProsperityDeathVisual) entity).getDeathAnimationTicks() + partial) / 20F * 1.6F)));
                GL11.glRotatef(progress * getDeathMaxRotation(entity), 0, 0, 1);
            }
        }

        @Override
        protected void renderModel(EntityLivingBase entity, float swing, float amount, float age, float headYaw,
            float pitch, float scale) {
            float alpha = entity instanceof ProsperityDeathVisual
                ? ((ProsperityDeathVisual) entity).getDeathAlpha(deathPartial)
                : 1F;
            if (alpha >= 1) {
                super.renderModel(entity, swing, amount, age, headYaw, pitch, scale);
                return;
            }
            if (alpha <= 0) return;
            bindEntityTexture(entity);
            try (GlScope scope = new GlScope()) {
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                GL11.glDisable(GL11.GL_ALPHA_TEST);
                GL11.glDepthMask(false);
                GL11.glColor4f(1, 1, 1, alpha);
                mainModel.render(entity, swing, amount, age, headYaw, pitch, scale);
            }
        }

        @Override
        protected ResourceLocation getEntityTexture(Entity entity) {
            return this.texture;
        }
    }

    /** 带固定缩放的通用渲染器（萤；只覆写 {@link #preRenderCallback}，不覆写任何转型入口）。 */
    @SideOnly(Side.CLIENT)
    static class RenderScaledVanillaModel extends RenderLivingVanillaModel {

        private final float scale;

        RenderScaledVanillaModel(ModelBase model, float shadowSize, ResourceLocation texture, float scale) {
            super(model, shadowSize, texture);
            this.scale = scale;
        }

        @Override
        protected void preRenderCallback(EntityLivingBase entity, float partialTickTime) {
            // 本 MC 映射无 GlStateManager（1.8+ 才有），与原版 RenderBat 一样直调 GL11（同仓
            // client/gui/terminal/GtsrGuiDrawing 的口径）
            GL11.glScalef(this.scale, this.scale, this.scale);
        }
    }
}
