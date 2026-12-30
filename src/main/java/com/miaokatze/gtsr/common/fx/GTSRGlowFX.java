// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.fx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;

import org.lwjgl.opengl.GL11;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * 世界辉光特效：多层同心 additive billboard 圆，极微弱波动 + 寿命渐出。
 * 走 vanilla 粒子管道（EffectRenderer）：渲染时机 = 方块 pass 0 后、pass 1 前，深度测试开启——
 * 普通方块遮挡、染色玻璃/水等半透明面不遮挡。
 */
@SideOnly(Side.CLIENT)
public class GTSRGlowFX extends EntityFX {

    private static final ResourceLocation GLOW = new ResourceLocation("gtsr", "textures/misc/glow_soft.png");
    private static final ResourceLocation PARTICLES_TEXTURE = new ResourceLocation("textures/particle/particles.png");

    private final World world;
    private final double x;
    private final double y;
    private final double z;
    private final float radius;
    private final float colorR;
    private final float colorG;
    private final float colorB;
    private final float baseAlpha;
    private final int maxAge;
    private int age;
    private float breathe = 1.0F;
    private float breatheTarget = 1.0F;
    private int breatheChangeIn;

    public GTSRGlowFX(World world, double x, double y, double z, float radius, float colorR, float colorG, float colorB,
        int durationTicks) {
        super(world, x, y, z, 0.0D, 0.0D, 0.0D);
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.radius = radius;
        this.colorR = colorR;
        this.colorG = colorG;
        this.colorB = colorB;
        this.baseAlpha = 0.55F; // 多层光晕强度（0.9 过曝成白块、0.32 太淡）
        this.maxAge = Math.max(1, durationTicks);
        this.particleMaxAge = this.maxAge; // 粒子管道按 EntityFX 生命周期管理
    }

    public static GTSRGlowFX spawn(World world, double x, double y, double z, float radius, float colorR, float colorG,
        float colorB, int durationTicks) {
        GTSRGlowFX glow = new GTSRGlowFX(world, x, y, z, radius, colorR, colorG, colorB, durationTicks);
        Minecraft.getMinecraft().effectRenderer.addEffect(glow);
        return glow;
    }

    @Override
    public void onUpdate() {
        this.age++;
        // 颤动：每 30~59 tick 换目标（0.9~1.1，强弱差别 20%），每 tick 向目标逼近 8% → 慢速、烈度低
        this.breatheChangeIn--;
        if (this.breatheChangeIn <= 0) {
            this.breatheChangeIn = 30 + this.world.rand.nextInt(30);
            this.breatheTarget = 0.9F + this.world.rand.nextFloat() * 0.2F;
        }
        this.breathe += (this.breatheTarget - this.breathe) * 0.08F;
        if (this.age >= this.maxAge) {
            this.setDead(); // 同步 EntityFX.isDead，粒子管道据此移除
        }
    }

    @Override
    public void renderParticle(Tessellator tess, float p, float rx, float rz, float ry, float rxz, float ryz) {
        if (Minecraft.getMinecraft().thePlayer != null
            && Minecraft.getMinecraft().thePlayer.getDistanceSq(x, y, z) > 4096.0D) return;
        // 颤动强度字段（onUpdate 缓慢随机波动），随寿命渐出
        float fade = Math.max(0.0F, 1.0F - (float) this.age / (float) this.maxAge);
        // 近场衰减：贴脸（<3 格）时淡出，避免 additive 辉光近距全屏泛白
        float dist = 100.0F;
        if (Minecraft.getMinecraft().thePlayer != null) {
            dist = (float) Minecraft.getMinecraft().thePlayer.getDistance(this.x, this.y, this.z);
        }
        float nearFade = Math.min(1.0F, dist / 3.0F);
        float alpha = this.baseAlpha * this.breathe * fade * nearFade;
        // 完全自管批次：先冲刷共享批次，独立 draw；结束后完整恢复 layer 0 层状态。
        // 粒子管道每层粒子共享一个批次、层末一次 draw，绘制时状态 = 层内最后一次设置的状态——
        // 若不恢复纹理/混合，glow_soft 会污染同层原版粒子的批次（"光效外圈透明效果被引用到其他效果"）。
        tess.draw();
        Minecraft.getMinecraft().renderEngine.bindTexture(GLOW);
        GL11.glDepthMask(false);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        tess.startDrawingQuads();
        tess.setBrightness(0x00F000F0);
        // vanilla EntityFX.renderParticle 正确 billboard 公式（参数 rotationX/rotationXZ/rotationZ/rotationYZ/rotationXY）
        float arX = ActiveRenderInfo.rotationX;
        float arXZ = ActiveRenderInfo.rotationXZ;
        float arZ = ActiveRenderInfo.rotationZ;
        float arYZ = ActiveRenderInfo.rotationYZ;
        float arXY = ActiveRenderInfo.rotationXY;
        float ix = (float) (this.x - (double) EntityFX.interpPosX);
        float iy = (float) (this.y - (double) EntityFX.interpPosY);
        float iz = (float) (this.z - (double) EntityFX.interpPosZ);
        for (int i = 0; i < 3; i++) {
            float s = this.radius * (1.0F - (float) i * 0.25F);
            float a = alpha * (1.0F - (float) i * 0.3F);
            if (a <= 0.0F) {
                continue;
            }
            tess.setColorRGBA_F(this.colorR, this.colorG, this.colorB, a);
            tess.addVertexWithUV(
                (double) (ix - arX * s - arYZ * s),
                (double) (iy - arXZ * s),
                (double) (iz - arZ * s - arXY * s),
                0.0D,
                1.0D);
            tess.addVertexWithUV(
                (double) (ix - arX * s + arYZ * s),
                (double) (iy + arXZ * s),
                (double) (iz - arZ * s + arXY * s),
                1.0D,
                1.0D);
            tess.addVertexWithUV(
                (double) (ix + arX * s + arYZ * s),
                (double) (iy + arXZ * s),
                (double) (iz + arZ * s + arXY * s),
                1.0D,
                0.0D);
            tess.addVertexWithUV(
                (double) (ix + arX * s - arYZ * s),
                (double) (iy - arXZ * s),
                (double) (iz + arZ * s - arXY * s),
                0.0D,
                0.0D);
        }
        tess.draw();
        // 恢复 layer 0 层状态（层纹理 particles.png、normal 混合、GL_BLEND 保持开启），并恢复外层批次
        Minecraft.getMinecraft().renderEngine.bindTexture(PARTICLES_TEXTURE);
        GL11.glDepthMask(true);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        tess.startDrawingQuads();
    }
}
