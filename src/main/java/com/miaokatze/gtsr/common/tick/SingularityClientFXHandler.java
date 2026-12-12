// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.tick;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.blocks.GTSRSingularityFX;
import com.miaokatze.gtsr.common.blocks.TileRunawaySingularity;
import com.miaokatze.gtsr.common.blocks.TileSpacetimeSingularity;
import com.miaokatze.gtsr.common.fx.GTSRBeamFX;
import com.miaokatze.gtsr.common.fx.GTSRFXEngine;
import com.miaokatze.gtsr.common.fx.GTSRGlowFX;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * 客户端 tick：驱动奇点动画（吸积盘/电弧/光束/辉光/消散）
 */
@SideOnly(Side.CLIENT)
public class SingularityClientFXHandler {

    private final Map<TileRunawaySingularity, Integer> arcCooldowns = new HashMap<TileRunawaySingularity, Integer>();
    /** 每奇点 2 片锥形光片（数组，独立随机方位与旋转轴），实例防重复生成 */
    private final Map<TileRunawaySingularity, GTSRBeamFX[]> beams = new HashMap<TileRunawaySingularity, GTSRBeamFX[]>();
    /** 每奇点 1 个常驻辉光，实例防重复生成 */
    private final Map<TileRunawaySingularity, GTSRGlowFX> glows = new HashMap<TileRunawaySingularity, GTSRGlowFX>();
    /** Retained sets avoid copying all tracked tile references on every client tick. */
    private final Set<TileRunawaySingularity> lastSeen = new HashSet<>();
    private final Set<TileRunawaySingularity> current = new HashSet<>();
    private World lastWorld;

    void retireEffects(TileRunawaySingularity tile) {
        GTSRBeamFX[] group = this.beams.remove(tile);
        if (group != null) for (GTSRBeamFX beam : group) if (beam != null) beam.setDead();
        GTSRGlowFX glow = this.glows.remove(tile);
        if (glow != null) glow.setDead();
        this.arcCooldowns.remove(tile);
    }

    void resetForWorld(World world) {
        for (GTSRBeamFX[] group : this.beams.values()) for (GTSRBeamFX beam : group) if (beam != null) beam.setDead();
        for (GTSRGlowFX glow : this.glows.values()) if (glow != null) glow.setDead();
        this.beams.clear();
        this.glows.clear();
        this.arcCooldowns.clear();
        this.lastSeen.clear();
        this.current.clear();
        this.lastWorld = world;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        tick(mc.theWorld, mc.thePlayer, mc.isGamePaused());
    }

    void tick(World world, EntityPlayer player, boolean paused) {
        if (world != this.lastWorld) resetForWorld(world);
        if (world == null || paused) return;
        TileRunawaySingularity[] tiles = SingularityFxIndex.snapshot(world);
        if (tiles.length == 0 && this.lastSeen.isEmpty()) return;
        this.current.clear();
        for (TileRunawaySingularity t : tiles) {
            if (t.getWorldObj() != world || t.isInvalid() || !t.usesLegacyVisual()) continue;
            boolean altar = t instanceof com.miaokatze.gtsr.common.dimension.prosperity.altar.TileSpacetimeAltar;
            boolean spacetime = t instanceof TileSpacetimeSingularity || altar;
            if (spacetime && !altar && t.getActiveFactor() <= 0) continue;
            // Validation can precede chunk publication. Never create a replacement tile while checking ownership.
            if (!world.blockExists(t.xCoord, t.yCoord, t.zCoord) || world.getChunkFromBlockCoords(t.xCoord, t.zCoord)
                .getTileEntityUnsafe(t.xCoord & 15, t.yCoord, t.zCoord & 15) != t) continue;
            this.current.add(t);
            this.lastSeen.add(t);
            double cx = t.xCoord + 0.5D;
            double cy = t.yCoord + 0.5D;
            double cz = t.zCoord + (altar ? 0.9D : 0.5D);
            // 距离裁剪（对齐原渲染侧 64/100 格裁剪；粒子管道无渲染侧裁剪，改在生成侧限制）：
            // 玩家超过 100 格不维护该奇点 FX（仅记录 lastSeen，防消散误判）
            if (player == null || player.getDistanceSq(cx, cy, cz) > 10000.0D) {
                // Culling spawning alone leaves 10,000-tick beams/glows updating in EffectRenderer.
                retireEffects(t);
                continue;
            }
            float[] rgb = t.getColorRGB();
            double af = t.getActiveFactor();
            float darkScale = 0.05F + 0.95F * (float) af;
            double effRange = t.getRange() * af;
            // 光效基准（辉光半径基数）：fxRadius 默认 10 → 辉光 2 格；光片 = 1.5×辉光；吸积盘 = 6+辉光
            double glowBase = t.getFxRadius() * 0.2D;
            // 吸积盘（vanilla 传统管道）：概率生成 × 活性系数（af→0 概率趋零，消散时不再中心冒泡），随活性系数变暗。
            // 概率公式基于 effRange（吸收范围）不变；生成半径 = 6 + 当前辉光（fxRadius 默认 10 → 8 格）；
            // nullplus（attributeId=-3）吸积盘更收敛：3 + 当前辉光（仅取消电弧，粒子/光片/辉光保留）
            if (altar && af <= 0) {
                // Dormant natural altars retain only a small light, with no disk or beams.
                GTSRBeamFX[] oldBeams = this.beams.remove(t);
                if (oldBeams != null) for (GTSRBeamFX beam : oldBeams) beam.setDead();
                GTSRGlowFX dormant = this.glows.get(t);
                if (dormant == null || dormant.isDead()) {
                    dormant = GTSRGlowFX.spawn(world, cx, cy, cz, .4F, rgb[0], rgb[1], rgb[2], 10000);
                    this.glows.put(t, dormant);
                }
                dormant.updateParams(.4F, .35F);
                dormant.updateColor(rgb[0], rgb[1], rgb[2]);
                continue;
            }
            double diskP = (0.55D + 0.15D * Math.min(1.0D, effRange / 32.0D)) * af;
            double diskR = (t.getAttributeId() == TileRunawaySingularity.ATTRIBUTE_NULL_PLUS ? 3.0D : 6.0D)
                + glowBase * af;
            // 粒子大小随辉光半径放大：fxRadius=30 时达上限 3 倍（线性，30 以上封顶）
            float particleScale = (float) (1.0D + Math.min(t.getFxRadius(), 30.0D) / 30.0D * 2.0D);
            if (world.rand.nextFloat() < diskP) {
                if (spacetime) {
                    GTSRSingularityFX.spawnVerticalDisk(
                        world,
                        cx,
                        cy,
                        cz,
                        diskR,
                        darkScale,
                        particleScale,
                        altar ? net.minecraftforge.common.util.ForgeDirection.NORTH
                            : ((TileSpacetimeSingularity) t).getFront());
                } else GTSRSingularityFX.spawnDisk(
                    world,
                    cx,
                    cy,
                    cz,
                    diskR,
                    darkScale,
                    t.getDuration(),
                    t.getElapsedTicks(),
                    particleScale);
            }
            // 电弧：外向（中心→边缘），频率中位数 + 大幅波动；一次可多条（1~3 条、方向均匀间隔）。
            // onlypull（-2）与 nullplus（-3）：无吸收行为，跳过电弧；光片/辉光保留（onlypull 仍表现牵引动画，nullplus 为纯静置）
            if (!spacetime && t.getAttributeId() != TileRunawaySingularity.ATTRIBUTE_ONLY_PULL
                && t.getAttributeId() != TileRunawaySingularity.ATTRIBUTE_NULL_PLUS) {
                Integer cached = this.arcCooldowns.get(t);
                int cooldown = cached == null ? 3 + world.rand.nextInt(12) : cached.intValue();
                if (cooldown <= 0) {
                    int count = 1 + world.rand.nextInt(3); // 1~3 条
                    double baseYaw = world.rand.nextDouble() * 2.0D * Math.PI;
                    for (int i = 0; i < count; i++) {
                        double yaw = baseYaw + (double) i * 2.0D * Math.PI / (double) count
                            + (world.rand.nextDouble() - 0.5D) * 0.4D;
                        double pitch = (world.rand.nextDouble() - 0.5D) * Math.PI * 0.8D;
                        double ex = cx + Math.cos(pitch) * Math.cos(yaw) * effRange;
                        double ey = cy + Math.sin(pitch) * effRange
                            + (world.rand.nextDouble() - 0.5D) * effRange * 0.4D;
                        double ez = cz + Math.cos(pitch) * Math.sin(yaw) * effRange;
                        GTSRFXEngine.spawnArc(world, cx, cy, cz, ex, ey, ez, 0.08F, 7, 10, 0.5F, 8, darkScale); // 起点=中心，终点=边缘（外向）
                    }
                    cooldown = 4 + world.rand.nextInt(12); // 4~15 tick
                }
                this.arcCooldowns.put(t, Integer.valueOf(cooldown - 1));
            }
            // 光束：每奇点 2 片锥形光片（独立随机初始方位与旋转轴），长度 = 1.5 × 辉光，随活性系数收缩变暗。
            // 辉光基准 glowBase = fxRadius × 0.2（默认 10 → 2 格）；光片 = 1.5×glowBase；af 在长度/半径公式中应用一次
            float glowRadius = (float) glowBase;
            float beamLen = glowRadius * (float) af * 1.5F;
            GTSRBeamFX[] beamGroup = this.beams.get(t);
            boolean beamOk = beamGroup != null;
            if (beamOk) {
                for (GTSRBeamFX b : beamGroup) {
                    if (b == null || b.isDead) {
                        beamOk = false;
                        break;
                    }
                }
            }
            if (!beamOk) {
                // One expired sheet must not leave its still-live sibling behind when rebuilding the pair.
                if (beamGroup != null) for (GTSRBeamFX beam : beamGroup) if (beam != null) beam.setDead();
                beamGroup = new GTSRBeamFX[2];
                for (int i = 0; i < 2; i++) {
                    beamGroup[i] = GTSRBeamFX.add(
                        world,
                        cx,
                        cy,
                        cz,
                        beamLen,
                        0.5F,
                        0.02618F,
                        0.55F,
                        0.85F * rgb[0],
                        0.92F * rgb[1],
                        1.0F * rgb[2],
                        1.0F,
                        10000);
                }
                this.beams.put(t, beamGroup);
            }
            for (GTSRBeamFX b : beamGroup) {
                b.updateParams(beamLen, darkScale);
                // 颜色实时同步：客户端 TE 颜色初始可能为默认 white（NBT 同步延迟），每 tick 用最新颜色更新
                b.updateColor(rgb[0], rgb[1], rgb[2]);
            }
            // 辉光：TC4 节点式多层光晕常驻，半径 = 光效半径 × 20%（默认 10 → 2 格），随活性系数收缩变暗
            float glowR = altar ? .4F + (glowRadius * 1.3F - .4F) * (float) af
                : glowRadius * (float) af * (spacetime ? 1.3F : 1.0F);
            GTSRGlowFX glow = this.glows.get(t);
            if (glow == null || glow.isDead()) {
                glow = GTSRGlowFX.spawn(world, cx, cy, cz, glowR, 0.85F * rgb[0], 0.9F * rgb[1], 1.0F * rgb[2], 10000);
                this.glows.put(t, glow);
            }
            glow.updateParams(glowR, altar ? .35F + .65F * (float) af : darkScale);
            // 颜色实时同步（同光束：NBT 同步延迟期间初始为 white，到达后立即生效）
            glow.updateColor(rgb[0], rgb[1], rgb[2]);
        }
        // 消散检测：上帧活跃但本帧消失的奇点 → 特效随衰减系数收缩、变暗直至消失（无亮闪爆发）
        Iterator<TileRunawaySingularity> seen = this.lastSeen.iterator();
        while (seen.hasNext()) {
            TileRunawaySingularity gone = seen.next();
            if (this.current.contains(gone)) {
                continue;
            }
            seen.remove();
            retireEffects(gone);
            double tx = gone.xCoord + 0.5D;
            double ty = gone.yCoord + 0.5D;
            double tz = gone.zCoord + 0.5D;
            if (player == null || player.getDistanceSq(tx, ty, tz) > 10000.0D) continue;
            // 暗色收缩过渡辉光：颜色接近黑、随 shrinkPerTick 收缩、随寿命渐出
            GTSRGlowFX fade = GTSRGlowFX.spawn(world, tx, ty, tz, 1.0F, 0.1F, 0.1F, 0.12F, 10);
            fade.setShrinkPerTick(0.1F);
        }
        // 清理：dead 光束（任一片死亡整组重建）/ 辉光条目
        Iterator<Map.Entry<TileRunawaySingularity, GTSRBeamFX[]>> beamIt = this.beams.entrySet()
            .iterator();
        while (beamIt.hasNext()) {
            GTSRBeamFX[] beamGroup = beamIt.next()
                .getValue();
            boolean anyDead = false;
            if (beamGroup != null) {
                for (GTSRBeamFX b : beamGroup) {
                    if (b == null || b.isDead) {
                        anyDead = true;
                        break;
                    }
                }
            }
            if (anyDead) {
                for (GTSRBeamFX beam : beamGroup) if (beam != null) beam.setDead();
                beamIt.remove();
            }
        }
        Iterator<Map.Entry<TileRunawaySingularity, GTSRGlowFX>> glowIt = this.glows.entrySet()
            .iterator();
        while (glowIt.hasNext()) {
            GTSRGlowFX glow = glowIt.next()
                .getValue();
            if (glow == null || glow.isDead()) {
                glowIt.remove();
            }
        }
        if (this.arcCooldowns.size() > 64) {
            this.arcCooldowns.clear(); // 清理失效奇点条目
        }
    }
}
