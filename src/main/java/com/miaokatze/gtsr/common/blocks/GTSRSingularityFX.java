// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.blocks;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.miaokatze.gtsr.common.fx.GTSRFXParticle;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * 奇点粒子：吸积/消散/向心粒子（extends EntityFX，vanilla 传统粒子管道，不依赖引擎渲染）。
 * 继承 GTSRFXParticle 以兼容既有引擎入口调用；静态入口走 Minecraft.effectRenderer。自包含实现。
 */
@SideOnly(Side.CLIENT)
public class GTSRSingularityFX extends GTSRFXParticle {

    /** 活跃粒子计数（诊断日志用：吸积盘走 vanilla 管道，不在引擎统计内） */
    private static int activeCount;

    private int mode;
    private ForgeDirection diskFront;
    private final double centerX;
    private final double centerY;
    private final double centerZ;
    private double radius;
    private double angle;
    private float alpha = 1.0F;
    private float orbitSpeed;
    private double initRSq;
    private float shrinkFactor = 0.98F;
    private float darkScale = 1.0F;
    private float absorbBrightness;
    private double spawnR; // mode 0 吸积盘出生半径（消散钳制基准）
    private int durationTicks; // mode 0 消散感知：奇点持续 tick 数（-1 表示永不消散）
    private int spawnElapsed; // mode 0 消散感知：粒子出生时已流逝的 tick 数

    public GTSRSingularityFX(World world, double cx, double cy, double cz, double spawnR) {
        this(world, cx, cy, cz, spawnR, 0);
    }

    public GTSRSingularityFX(World world, double cx, double cy, double cz, double spawnR, int mode) {
        super(world, cx, cy, cz);
        this.mode = mode;
        this.centerX = cx;
        this.centerY = cy;
        this.centerZ = cz;
        this.particleGravity = 0.0F;
        // 吸积盘：中心平面内随机轨道
        double r = spawnR * (0.45D + 0.55D * this.rand.nextDouble());
        double theta = this.rand.nextDouble() * 2.0D * Math.PI;
        this.posX = cx + Math.cos(theta) * r;
        this.posZ = cz + Math.sin(theta) * r;
        this.posY = cy + (this.rand.nextDouble() - 0.5D) * 0.4D;
        this.radius = r;
        this.spawnR = r;
        this.angle = theta;
        this.orbitSpeed = (float) ((0.06D + this.rand.nextDouble() * 0.09D) * (this.rand.nextBoolean() ? 1.0D : -1.0D));
        this.initRSq = r * r;
        this.shrinkFactor = 0.988F + (this.rand.nextFloat() * 2.0F - 1.0F) * 0.0015F;
        this.particleScale = 0.12F + this.rand.nextFloat() * 0.1F;
        this.particleMaxAge = 150 + this.rand.nextInt(70);
        this.prevPosX = this.posX;
        this.prevPosY = this.posY;
        this.prevPosZ = this.posZ;
        this.setRBGColorF(1.0F, 1.0F, 1.0F);
        GTSRSingularityFX.activeCount++;
    }

    /**
     * 向心粒子：出生点 -> 目标点（吸积）。
     */
    private GTSRSingularityFX(World world, double fromX, double fromY, double fromZ, double toX, double toY, double toZ,
        int point, float brightness) {
        super(world, fromX, fromY, fromZ);
        this.mode = 2;
        this.centerX = toX;
        this.centerY = toY;
        this.centerZ = toZ;
        this.absorbBrightness = brightness;
        this.alpha = brightness;
        this.particleGravity = 0.0F;
        double dx = toX - fromX;
        double dy = toY - fromY;
        double dz = toZ - fromZ;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-4D) {
            len = 1.0E-4D;
        }
        double speed = (.31 + .08 * point) / 5;
        this.motionX = dx / len * speed;
        this.motionY = dy / len * speed;
        this.motionZ = dz / len * speed;
        this.posX += .08 - .17 * point;
        this.posY += .18 + .09 * point;
        this.posZ += .06;
        this.particleScale = .077F - .018F * point;
        this.particleMaxAge = 5;
        this.prevPosX = this.posX;
        this.prevPosY = this.posY;
        this.prevPosZ = this.posZ;
        this.setRBGColorF(1.0F, 1.0F, 1.0F);
        GTSRSingularityFX.activeCount++;
    }

    /**
     * 设置消散变黑系数（1.0 为纯白，小于 1.0 时粒子整体变暗）。
     */
    public void setDarkScale(float darkScale) {
        this.darkScale = darkScale;
    }

    /** 当前活跃粒子数（诊断日志用） */
    public static int getActiveCount() {
        return GTSRSingularityFX.activeCount;
    }

    @Override
    public void setDead() {
        if (!this.isDead) {
            GTSRSingularityFX.activeCount--;
        }
        super.setDead();
    }

    public static void spawnDisk(World world, double cx, double cy, double cz, double spawnR, float darkScale,
        int durationTicks, int spawnElapsed, float scaleFactor) {
        spawnOwnedDisk(world, cx, cy, cz, spawnR, darkScale, durationTicks, spawnElapsed, scaleFactor);
    }

    /** Owned consumers can retire this one particle without clearing unrelated singularity effects. */
    public static GTSRSingularityFX spawnOwnedDisk(World world, double cx, double cy, double cz, double spawnR,
        float darkScale, int durationTicks, int spawnElapsed, float scaleFactor) {
        GTSRSingularityFX fx = new GTSRSingularityFX(world, cx, cy, cz, spawnR, 0);
        // 粒子大小随辉光半径放大（fxRadius=30 时达上限 3 倍；scaleFactor 由 handler 计算）
        fx.particleScale *= scaleFactor;
        fx.setDarkScale(darkScale);
        fx.durationTicks = durationTicks;
        fx.spawnElapsed = spawnElapsed;
        Minecraft.getMinecraft().effectRenderer.addEffect(fx);
        return fx;
    }

    public static void spawnAbsorb(World world, double fx, double fy, double fz, double tx, double ty, double tz) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.renderViewEntity == null || mc.renderViewEntity.getDistanceSq(fx, fy, fz) > 32 * 32
            || !world.blockExists((int) Math.floor(tx), (int) Math.floor(ty), (int) Math.floor(tz))) return;
        if (!(world.getTileEntity(
            (int) Math.floor(tx),
            (int) Math.floor(ty),
            (int) Math.floor(tz)) instanceof TileRunawaySingularity node)
            || node.getType() == TileRunawaySingularity.SingularityType.STABLE) return;
        float brightness = node.visual()
            .absorption();
        if (brightness <= 0 || activeCount >= 384) return;
        int count = node.isRogue() ? 2 : 1;
        for (int i = 0; i < count; i++) {
            GTSRSingularityFX particle = new GTSRSingularityFX(world, fx, fy, fz, tx, ty, tz, i, brightness);
            mc.effectRenderer.addEffect(particle);
        }
    }

    public static void spawnVerticalDisk(World world, double cx, double cy, double cz, double spawnR, float darkScale,
        float scaleFactor, ForgeDirection front) {
        GTSRSingularityFX fx = new GTSRSingularityFX(world, cx, cy, cz, spawnR, 0);
        fx.diskFront = front;
        fx.durationTicks = -1;
        fx.particleScale *= scaleFactor;
        fx.setDarkScale(darkScale);
        fx.positionVerticalDisk();
        fx.prevPosX = fx.posX;
        fx.prevPosY = fx.posY;
        fx.prevPosZ = fx.posZ;
        Minecraft.getMinecraft().effectRenderer.addEffect(fx);
    }

    private void positionVerticalDisk() {
        double horizontal = Math.cos(angle) * radius;
        posX = centerX + horizontal * diskFront.offsetZ;
        posY = centerY + Math.sin(angle) * radius;
        posZ = centerZ - horizontal * diskFront.offsetX;
    }

    /**
     * 向心粒子 S2C 调度入口：网络 handler（Netty 线程）调用，调度回客户端主线程后在吸收点生成粒子。
     * 本类为类级 @SideOnly(Side.CLIENT)，服务端永不加载；handler 只保留 common 调用，
     * 避免 Minecraft/WorldClient 引用泄漏进服务端类加载链（1.7.10 SideTransformer 会在链接时抛异常）。
     */
    public static void spawnAbsorbScheduled(int fx, int fy, int fz, int tx, int ty, int tz) {
        Minecraft mc = Minecraft.getMinecraft();
        World world = mc.theWorld;
        mc.func_152344_a(
            () -> {
                if (world != null && world == mc.theWorld)
                    spawnAbsorb(world, fx + .5, fy + .5, fz + .5, tx + .5, ty + .5, tz + .5);
            });
    }

    @Override
    public void onUpdate() {
        this.prevPosX = this.posX;
        this.prevPosY = this.posY;
        this.prevPosZ = this.posZ;
        if (this.mode == 0) {
            // 当前奇点衰减系数 af（与 TileRunawaySingularity.getActiveFactor 同公式，不引用 TE）：
            // 持续期前 80% 保持 1.0，之后线性衰减到 0
            double elapsed = (double) (this.spawnElapsed + this.particleAge);
            double af;
            if (this.durationTicks == -1) {
                af = 1.0D;
            } else if (elapsed >= (double) this.durationTicks) {
                af = 0.0D;
            } else if (elapsed < (double) this.durationTicks * 0.8D) {
                af = 1.0D;
            } else {
                af = Math.max(
                    0.0D,
                    Math.min(1.0D, ((double) this.durationTicks - elapsed) / ((double) this.durationTicks * 0.2D)));
            }
            // 轨道角速度随半径收缩加速（角动量守恒近似 ω∝1/r^1.2），增量封顶防止 r→0 时爆炸
            float angInc = this.orbitSpeed
                * (float) Math.pow((double) (this.initRSq / (this.radius * this.radius)), 0.6D);
            float maxInc = Math.abs(this.orbitSpeed) * 2.5F;
            this.angle += Math.max(-maxInc, Math.min(maxInc, angInc));
            // 收缩：外圈慢速（迟滞感），内圈加速（坠入感，且防粒子在中心堆积成白色亮团）
            float shrink = this.shrinkFactor;
            if (this.radius < 2.0D) {
                shrink = 0.97F;
            }
            if (this.radius < 1.0D) {
                shrink = 0.94F;
            }
            // 收缩的同时受消散系数钳制：奇点消散时盘面随 effRange 一起收拢
            this.radius = Math.min(this.radius * shrink, this.spawnR * af * 0.9D);
            this.posX = this.centerX + Math.cos(this.angle) * this.radius;
            this.posZ = this.centerZ + Math.sin(this.angle) * this.radius;
            this.posY = this.centerY + Math.sin((double) this.particleAge * 0.1D) * 0.15D;
            if (diskFront != null) positionVerticalDisk();
            // 内圈快速湮灭（radius<1.2 开始）+ 寿命后期渐隐（消散加速叠加，af=0 时每 tick 衰减 0.27 快速收尾）
            if (this.radius < 1.2D || (double) this.particleAge > (double) this.particleMaxAge * 0.9D) {
                this.alpha -= 0.15F + (float) ((1.0D - af) * 0.12D);
                if (this.alpha <= 0.0F) {
                    this.setDead();
                    return;
                }
            }
            // 中心湮灭兜底：半径收缩到极小直接消失（防极端堆积成白色亮团）
            if (this.radius < 0.4D) {
                this.setDead();
                return;
            }
        } else {
            this.posX += this.motionX;
            this.posY += this.motionY;
            this.posZ += this.motionZ;
            this.particleScale *= .92F;
            float lifetime = (this.particleAge + 1F) / this.particleMaxAge;
            this.alpha = this.absorbBrightness * (1 - lifetime * lifetime * (3 - 2 * lifetime));
        }
        // 纯白 × darkScale，不随时间变色
        this.particleRed = 1.0F * this.darkScale;
        this.particleGreen = 1.0F * this.darkScale;
        this.particleBlue = 1.0F * this.darkScale;
        if (this.mode == 2) this.setRBGColorF(.91F, .94F, .96F);
        this.particleAge++;
        if (this.particleAge >= this.particleMaxAge) {
            this.setDead();
        }
    }

    @Override
    public int getFXLayer() {
        return 0;
    }

    @Override
    public void renderParticle(Tessellator tess, float p, float rx, float rz, float ry, float rxz, float ryz) {
        // 白色渐变圆帧族（帧 0-5：中心实边缘透明；帧 6-7 是实心白色方块，不可用）：随 age 由小渐大
        int part = (int) ((float) this.particleAge / (float) this.particleMaxAge * 7.0F);
        part = Math.max(0, Math.min(5, part));
        float u0 = (float) (part % 16) / 16.0F;
        float u1 = u0 + 0.0624375F;
        float v0 = (float) (part / 16) / 16.0F;
        float v1 = v0 + 0.0624375F;
        float x = (float) (this.prevPosX + (this.posX - this.prevPosX) * (double) p - (double) interpPosX);
        float y = (float) (this.prevPosY + (this.posY - this.prevPosY) * (double) p - (double) interpPosY);
        float z = (float) (this.prevPosZ + (this.posZ - this.prevPosZ) * (double) p - (double) interpPosZ);
        float s = this.particleScale;
        tess.setColorRGBA_F(this.particleRed, this.particleGreen, this.particleBlue, this.alpha);
        // vanilla EntityFX.renderParticle 正确 billboard 公式（参数 rx=rotX, rz=rotXZ, ry=rotZ, rxz=rotYZ, ryz=rotXY）
        tess.addVertexWithUV(
            (double) (x - rx * s - rxz * s),
            (double) (y - rz * s),
            (double) (z - ry * s - ryz * s),
            (double) u0,
            (double) v1);
        tess.addVertexWithUV(
            (double) (x - rx * s + rxz * s),
            (double) (y + rz * s),
            (double) (z - ry * s + ryz * s),
            (double) u1,
            (double) v1);
        tess.addVertexWithUV(
            (double) (x + rx * s + rxz * s),
            (double) (y + rz * s),
            (double) (z + ry * s + ryz * s),
            (double) u1,
            (double) v0);
        tess.addVertexWithUV(
            (double) (x + rx * s - rxz * s),
            (double) (y - rz * s),
            (double) (z + ry * s - ryz * s),
            (double) u0,
            (double) v0);
    }
}
