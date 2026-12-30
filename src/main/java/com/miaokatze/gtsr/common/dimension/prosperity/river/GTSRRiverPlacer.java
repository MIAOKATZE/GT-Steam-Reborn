// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.river;

import java.util.concurrent.atomic.AtomicLong;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority;
import com.miaokatze.gtsr.common.dimension.framework.genlayer.GTSRGenLayerRosterFace;
import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.prosperity.ProsperityTerrainProfile;
import com.miaokatze.gtsr.main.GTSteamReborn;

/**
 * dim78 河流水系的<b>落块器</b>（v1.20.39 T4 重写；v1.20.40 P19 §C 改接分段池水位）：在
 * {@code onPopulate} 窗口里按 {@link GTSRVoronoiRiverField} 纯函数河流场做<b>水面回填 / 河床料
 * 与河滩料铺放 / 落差墙处理</b>。河谷压低已并入 {@link ProsperityTerrainProfile#heightAt}
 * （本类不切地形，只回填）。
 *
 * <p>
 * ═══ 每列断面（H = {@code heightAt}，即含两段式河谷压低后的地表实体顶；P = 本段池水位
 * {@link GTSRVoronoiRiverField#poolLevelAt}，同 segKey 段内恒定）═══
 * <ul>
 * <li><b>置水列</b>（{@code wetAt} 过且 {@link GTSRVoronoiRiverField#submergedAt}(H, P) 为真；
 * <b>P23 R1（v1.20.46 批2 S2）起 {@code wetAt} 恒 false</b>——主干河移除、河流场置水死，
 * 本支路成为死路径（保留不删，S6 收口登记）；水归湖/沼泽池独立通道）：{@code y=H+1..P−1} 置
 * {@link #waterMaterial}（v1.20.40 P19 §I 起为 {@code BlocksGTSR.abyssalFluid} meta 0 静态源；
 * {@code FLAG_POPULATE}）；</li>
 * <li><b>河核列</b>（s ≥ WET_MIN）地表料：选型走 {@link GTSRVoronoiRiverField#bedTopAtSurface}
 * <b>单一真值出口</b>（v1.20.41 P20 S3 起从本类内联三目提出，生产与离线判据共用同一式）——
 * {@link GTSRVoronoiRiverField#submergedAt}(H, P) 为真 = {@code gtsr:prosperityRiverGravel} 床料；水上且
 * s ∈ [WET_MIN, WET_MIN+{@link GTSRVoronoiRiverField#SHORE_FLAT_BAND}] = <b>滩料</b>
 * （草原/森林=硅沙、荒漠=粗沙、沼泽/sanzu=河砾，P19 §A.3 河滩带）；带外露头列 = 床料
 * （干砾浅滩，浅滩重释的派生干出）。RiverGravel 是 {@code BlockFalling}，只写一格且写在固体顶；</li>
 * <li><b>谷坡环列</b>（{@link GTSRVoronoiRiverField#inBankBand}，v1.20.41 P20 S3 需求 1 新增）：
 * 不铺床料、不回填水，改铺<b>滩料</b>＝水陆过渡带。改造前这一格<b>一格都不铺</b> ⇒ 河床砾与一列
 * 之隔的原群系草皮直接相邻＝图上的水陆硬边；其地面另被 {@code heightCore} 下切
 * {@link GTSRVoronoiRiverField#bankCutAt}（需求 2「看不到河床」）；</li>
 * <li><b>落差墙列</b>（<b>P23 R1（v1.20.46 批2 S2）支路删除</b>——原四邻池水位差 ≥
 * 段界陡坎检测（旧 POOL_DROP 判据，字段已删）与"不铺重力料"分支随主干河移除收口：
 * 无水即无瀑面，重力料滚落风险面消失；历史口径见 v1.20.45 版本树）。</li>
 * </ul>
 *
 * <p>
 * ═══ 写入协议（全部既存纪律，零新发明）═══
 * <ul>
 * <li><b>只写本 chunk</b>：写入经 {@link BlockSink}（生产传 {@code ChunkClampedSink} 钳制）；
 * 邻列量（s/池水位/落差检测）一律由 {@link GTSRVoronoiRiverField}/{@code heightAt} <b>纯函数
 * 重算</b>（18×18 含一列邻格环），零跨 chunk 方块读；</li>
 * <li><b>{@link BlockSink#FLAG_POPULATE}（=2）</b>：只送客户端、不触发邻块更新（与原版
 * {@code WorldGenLakes} 事后灌水同形；水是静态源，provider 阶段不排流体 tick——P17 S-C2
 * 的照明/流体实测结论原样沿用）；</li>
 * <li><b>不消费 populate 的 {@code Random}</b>：全部判定走纯函数 ⇒ 既有 rand 流一个数不动。</li>
 * </ul>
 * <p>
 * 巨湖水面回填（{@code fillSanzuLakes}，SEA_LEVEL=68 口径）在 provider 侧，属 P19 批2 巨湖
 * 重构，本类不触碰。
 */
public final class GTSRRiverPlacer {

    /** 河道统计日志窗口（沿用每 256 chunk 一行口径）。 */
    private static final int LOG_WINDOW_CHUNKS = 256;

    private static final AtomicLong CHUNKS_SERVED = new AtomicLong();
    private static final AtomicLong CORE_COLUMNS = new AtomicLong();
    private static final AtomicLong WATER_COLUMNS = new AtomicLong();
    private static final AtomicLong WATER_CELLS = new AtomicLong();
    private static final AtomicLong BED_PLACED = new AtomicLong();
    private static final AtomicLong FLAT_PLACED = new AtomicLong();
    // P23 R1（v1.20.46 批2 S2）：FALL_COLUMNS 随落差墙支路删除收口。
    private static final AtomicLong WRITES = new AtomicLong();

    /** 河床料缺失锚点是否已打过（一次性；正常生产路径不可达，见 {@link #bedMaterial(int)}）。 */
    private static boolean bedMissingLogged;

    /** 水体方块缺失锚点是否已打过（一次性；正常生产路径不可达，见 {@link #waterMaterial()}）。 */
    private static boolean waterMissingLogged;

    private GTSRRiverPlacer() {}

    /**
     * 本 chunk 的河流水系（唯一生产入口，{@code ChunkProviderProsperityRuins.onPopulate} 调用）。
     *
     * @param worldSeed {@code world.getSeed()}——必须与 {@code heightAt} 的其它调用点同一个值
     *                  （不含 def.seedSalt；身份面的盐在 {@link #tierGrid} 内按 S-A 同式掺入）
     */
    public static void place(World world, long worldSeed, int chunkX, int chunkZ, BlockSink sink) {
        final int baseX = chunkX << 4;
        final int baseZ = chunkZ << 4;
        // —— 1. 身份档（coarse 面 1:4，6×6 格 + 冗余圈：河核列/床/置水判定全部要按列取档）
        final int[] tiers = tierGrid(worldSeed, baseX, baseZ);
        // —— 2. 纯函数重算 18×18（16×16 + 一列邻格环，落差检测与统计都只在本 chunk 内写）
        final double[] s = new double[18 * 18];
        final boolean[] wet = new boolean[18 * 18];
        final int[] h = new int[18 * 18];
        final int[] pool = new int[18 * 18];
        for (int lz = 0; lz < 18; lz++) {
            for (int lx = 0; lx < 18; lx++) {
                final int i = lz * 18 + lx;
                final int x = baseX - 1 + lx;
                final int z = baseZ - 1 + lz;
                final int tier = tierAt(tiers, x, z, baseX, baseZ);
                // P19 U8 求值重排（各列读数与旧顺序逐位相同，纯函数无序依赖）：先算河流场三件
                // （s/wet/pool——它们经河流场列级 memo 互相共解一次 warp+evalBorder），最后算
                // heightAt（其内部 heightCore 复用同一批 memo；heightAt 可能触发的 endFaceBed
                // 段界射线在本列读数全部取完之后，不再冲掉本列的 memo 现场让邻量重算）。
                // T3 审查点落地：不再走 4 参 heightAtWithReliefTier（rosterIndex 形参已被忽略），
                // 直接用 3 参 heightAt——与 generateTerrain/PlacementGate 同一出口
                s[i] = -GTSRVoronoiRiverField.strengthAt(worldSeed, x, z, tier);
                wet[i] = GTSRVoronoiRiverField.wetAt(worldSeed, x, z, tier);
                // P19 §C：本段池水位（同 segKey 段内恒定 ⇒ 水面跨 chunk 一致；落差墙判据）
                pool[i] = GTSRVoronoiRiverField.poolLevelAt(worldSeed, x, z, tier);
                h[i] = ProsperityTerrainProfile.heightAt(worldSeed, x, z);
            }
        }
        final Block water = waterMaterial();
        int coreColumns = 0;
        int waterColumns = 0;
        int waterCells = 0;
        int bedPlaced = 0;
        int flatPlaced = 0;
        int writes = 0;
        // —— 3. 逐列落块：只走本 chunk 的 16×16（邻格环只参与判定，一律不写）
        for (int lz = 1; lz < 17; lz++) {
            for (int lx = 1; lx < 17; lx++) {
                final int i = lz * 18 + lx;
                final int x = baseX + lx - 1;
                final int z = baseZ + lz - 1;
                // P26-B2 床料群系分档：bed 从"每 chunk 一次"改为逐列取档（沼泽=硅砂，其余=河砾，
                // 见 bedMaterial(int)）。tierAt 是粗格数组查表，逐列成本可忽略（GenBench 不受扰）。
                final int tier = tierAt(tiers, x, z, baseX, baseZ);
                final Block bed = bedMaterial(tier);
                if (s[i] < GTSRVoronoiRiverField.WET_MIN) {
                    // 谷坡列（0 < s < WET_MIN）：河谷已由 heightAt 压低，不铺床料、不回填水。
                    // ═══ v1.20.41 P20 S3 需求 1：其中的<b>谷坡环</b>（inBankBand，外缘带噪声扰动）
                    // 改铺滩料＝水陆过渡带。改造前这一格不铺 ⇒ 河床砾与一列之隔的原群系草皮直接
                    // 相邻＝图上水陆硬边。滩料计入 flatCols，与 coreCols 的比值即"滩带真出来了"的
                    // 实机读数（不新增日志字段，避免打既有观测口径）。═══
                    if (GTSRVoronoiRiverField.inBankBand(worldSeed, x, z, s[i])
                        && h[i] > GTSRWorldgenHash.bedrockTopHash(worldSeed, x, z)) {
                        writes += accept(sink, x, h[i], z, flatMaterial(tier, bed), 0);
                        flatPlaced++;
                    }
                    continue;
                }
                coreColumns++;
                final int p = pool[i];
                // 没水判据走河流场单一出口（v1.20.41 P20 S3c T1）：原内联式 `h[i] < p - 1` 与
                // 下方回填门是同一条式的两处复刻，现合并为一次 submergedAt 调用 + 一个局部量。
                final boolean submerged = GTSRVoronoiRiverField.submergedAt(h[i], p);
                // P23 R1（v1.20.46 批2 S2）：落差墙支路（dropColumn 四邻检测循环 + if 分支 +
                // fallColumns 计数）整段删除——主干河移除、wetAt 恒 false 后无水可成瀑面，
                // 落差墙判据（旧 POOL_DROP=3，字段已随 S6 删除）生产侧零消费。
                if (h[i] > GTSRWorldgenHash.bedrockTopHash(worldSeed, x, z)) {
                    // 地表料选型：v1.20.41 P20 S3 起改走河流场单一真值出口 bedTopAtSurface
                    // （水下＝床料、滩带内露头＝滩料、滩带外露头＝干砾床料），生产侧与离线判据
                    // RiverMorphologyCheck 共用同一式——原内联三目已删，不再有两处口径。
                    final Block surface = GTSRVoronoiRiverField.bedTopAtSurface(worldSeed, x, z, s[i], submerged) ? bed
                        : flatMaterial(tier, bed);
                    writes += accept(sink, x, h[i], z, surface, 0);
                    if (surface == bed) {
                        bedPlaced++;
                    } else {
                        flatPlaced++;
                    }
                }
                // 水面回填：置水资格列 且 地表在本段水面之下（水面 = 池水位 p → 最高水格 p−1）。
                // P23 R1：wetAt 恒 false ⇒ 本门恒假，死路径（保留不删，S6 收口登记）——
                // 残留水路径只剩下方沼泽残潭支路与 provider 侧湖/微池回填。
                // 没水门与上方选型门共用同一个 submergedAt 出口结果（S3c T1：一处出口、一次求值，
                // 不再有两处内联式；水柱区间 y=h+1..p−1 是"填到哪"的另一件事，不并进谓词）。
                if (wet[i] && submerged) {
                    waterColumns++;
                    for (int y = h[i] + 1; y <= p - 1; y++) {
                        writes += accept(sink, x, y, z, water, 0);
                        waterCells++;
                    }
                }
                // ═══ [P25 D7 残潭退役] v1.20.42 P22 A1b 沼泽河床残潭置水支路已整段删除（用户裁定
                // 「小湖泊不上枯竭河流」+枯竭语义；RVF swampRiverPoolAt 族同批退役见其类顶登记）：
                // 潭列回填与 8 邻不外流钳制随之零消费，历史实现见版本树。═══
            }
        }
        // —— 4. 观测：每 256 chunk 一行（无河道也是读数，不静默）
        CORE_COLUMNS.addAndGet(coreColumns);
        WATER_COLUMNS.addAndGet(waterColumns);
        WATER_CELLS.addAndGet(waterCells);
        BED_PLACED.addAndGet(bedPlaced);
        FLAT_PLACED.addAndGet(flatPlaced);
        WRITES.addAndGet(writes);
        final long served = CHUNKS_SERVED.incrementAndGet();
        if (served % LOG_WINDOW_CHUNKS == 0) {
            // P23 R1：fallCols 字段随落差墙支路删除一并收口（无水即无瀑面，计数无意义）。
            GTSteamReborn.LOG.info(
                "[GTSR] dim78 river over {} chunks: coreCols={} waterCols={} waterCells={} bedCols={}"
                    + " flatCols={} writes={}",
                served,
                CORE_COLUMNS.get(),
                WATER_COLUMNS.get(),
                WATER_CELLS.get(),
                BED_PLACED.get(),
                FLAT_PLACED.get(),
                WRITES.get());
        }
    }

    /**
     * 河滩料（P19 plan §A.3 群系档表）：草原/森林 = 硅沙、荒漠 = 粗沙、<b>沼泽 = 硅沙
     * （v1.20.49 P26-B2 需求变更：原档表沼泽=河砾致沼泽河段从床到岸清一色砾、硅砂一处不出，
     * 用户诉求"干枯河床与沼泽衔接缺硅砂"——case 3 由河砾改硅砂；sanzu 占位档（case 4，生产
     * 链不出）保河砾原值）</b>；越界/缺席（离线 -1）回退硅沙（常态河口径）。字段缺失
     * （BlockLoader 未跑）时回退床料 {@code fallback}（其自身再退 stone，见
     * {@link #bedMaterial(int)}）——断面仍闭合。v1.20.49 P26-B2 起 public：离线判据
     * {@code RiverMorphologyCheck} K 组与生产共用本表（单一真值，先例 {@code bedTopAtSurface}）。
     */
    public static Block flatMaterial(int rosterIndex, Block fallback) {
        final Block flat;
        switch (rosterIndex) {
            case 2: {
                flat = BlocksGTSR.prosperityCoarseSand;
                break;
            }
            // P26-B2：沼泽滩料河砾→硅砂（需求变更归因见 javadoc）；case 4 不动
            case 3: {
                flat = BlocksGTSR.prosperitySilicaSand;
                break;
            }
            case 4: {
                flat = BlocksGTSR.prosperityRiverGravel;
                break;
            }
            default: {
                flat = BlocksGTSR.prosperitySilicaSand;
                break;
            }
        }
        return flat != null ? flat : fallback;
    }
    // [P25 D7 残潭退役] neighborBarrier（P22 A1b 潭邻阻挡面）随下方潭置水支路删除而生产
    // 零消费，兑现删除（历史实现见版本树）；微池/三档的邻水语义不受影响（fillSwampPools
    // 回填路径本就不经本方法）。

    /** 一次写入；返回 1/0 只为统计，不参与任何生成判定（丢弃语义见 {@code BlockSink} 契约）。 */
    private static int accept(BlockSink sink, int x, int y, int z, Block block, int meta) {
        return sink.setBlock(x, y, z, block, meta, BlockSink.FLAG_POPULATE) ? 1 : 0;
    }

    /**
     * 河床料（P26-B2 v1.20.49 起<b>群系分档</b>）：沼泽档（roster 3）=
     * {@code prosperitySilicaSand}（非重力，与滩料同料 ⇒ 沼泽河段断面全硅砂），其余档
     * （0/1/2/4 与越界/缺席 -1）恒 {@code gtsr:prosperityRiverGravel}（T2 起 BlockFalling 派生）
     * <b>逐位不变</b>——非沼泽段床料不动是本片硬约束。改造前本方法无参、全群系统一河砾
     * （沼泽缺硅砂的根因之一，见 u49-riverbed §2）。v1.20.49 P26-B2 起 public：离线判据
     * {@code RiverMorphologyCheck} K 组与生产共用本表（单一真值）。
     * <p>
     * <b>{@code BlockLoader} 未跑时档表静态字段为 null</b>——生产路径由 preInit 顺序保证非 null，
     * 真为 null 时回退 {@code Blocks.stone} 并打<b>一次性</b> WARN（断面仍闭合，只是床料退化）。
     */
    public static Block bedMaterial(int rosterIndex) {
        final Block bed;
        switch (rosterIndex) {
            case 3: {
                // P26-B2：沼泽床料引入硅砂（D6；其余档恒河砾不变）
                bed = BlocksGTSR.prosperitySilicaSand;
                break;
            }
            default: {
                bed = BlocksGTSR.prosperityRiverGravel;
                break;
            }
        }
        if (bed != null) {
            return bed;
        }
        if (!bedMissingLogged) {
            bedMissingLogged = true;
            GTSteamReborn.LOG.warn(
                "[GTSR] dim78 river bed material MISSING (BlocksGTSR 档表字段 == null"
                    + " before BlockLoader) -> 河床退化为 stone，水断面不变（一次性告警）");
        }
        return Blocks.stone;
    }

    /**
     * <b>维度水体方块</b>（v1.20.40 P19 plan §I 换块：{@code BlocksGTSR.abyssalFluid}，
     * 材料名 {@code abyssal_obsession}/深渊执念，meta 0 = 静态源）——river 河面/巨湖
     * （provider {@code fillSanzuLakes}）/沼泽微池（{@code fillSwampPools}）全部水体同块，
     * 视觉色由 {@code BlockAbyssalFluid.colorMultiplier} 按群系分档（{@code BiomeSanzuRiver}
     * 更深一档）；流动 tick 由 BlockFluidClassic 天然行为承担。{@code BlockLoader} 未跑
     * （理论不可达：worldgen 晚于 preInit）时回退 {@code Blocks.water} 并打<b>一次性</b> WARN
     * （断面仍闭合，只是水体退化为原版水）。
     */
    public static Block waterMaterial() {
        final Block fluid = BlocksGTSR.abyssalFluid;
        if (fluid != null) {
            return fluid;
        }
        if (!waterMissingLogged) {
            waterMissingLogged = true;
            GTSteamReborn.LOG.warn(
                "[GTSR] dim78 water material MISSING (BlocksGTSR.abyssalFluid == null"
                    + " before BlockLoader) -> 水体退化为原版水，水断面不变（一次性告警）");
        }
        return Blocks.water;
    }

    // ————————————————————————— 身份格网 —————————————————————————

    /** coarse 面（1:4）的格网起点：覆盖 [baseX-4, baseX+20) ⇒ 含一列邻格环所需的边圈。 */
    private static int cellOrigin(int base) {
        return (base - 4) >> 2;
    }

    /**
     * 本 chunk 及其一列邻格环的 L1 名册下标（coarse 身份面，与 {@code heightAt} 内部的取数口
     * <b>同一个</b> {@link GTSRGenLayerRosterFace}，盐沿用 {@link ProsperityTerrainProfile#CHAIN_SEED_SALT}
     * 的<b>常数引用</b>——不抄字面量，不新增第二真值）。缺失身份 =
     * {@link GTSRGenLayerRosterFace#NO_IDENTITY}，由档表各自回退默认档（无身份等值判断）。
     * <b>public 供同片消费面复用</b>（v1.20.40 P19 §E：provider {@code fillSwampPools} 的
     * 微池 roster 门走同一格网，不建第二份身份取数）。
     */
    public static int[] tierGrid(long worldSeed, int baseX, int baseZ) {
        final long chainSeed = worldSeed ^ ProsperityTerrainProfile.CHAIN_SEED_SALT;
        final int cx0 = cellOrigin(baseX);
        final int cz0 = cellOrigin(baseZ);
        final int[] tiers = new int[7 * 7];
        for (int cz = 0; cz < 7; cz++) {
            for (int cx = 0; cx < 7; cx++) {
                tiers[cz * 7 + cx] = GTSRGenLayerRosterFace
                    .rosterIndexAt(chainSeed, GTSRBiomeAuthority.DIM_KEY_PROSPERITY, (cx0 + cx) << 2, (cz0 + cz) << 2);
            }
        }
        return tiers;
    }

    /** 方块坐标 → 档（列坐标可落在邻格环，故格网比 6×6 多留一圈冗余；public 同 {@link #tierGrid}）。 */
    public static int tierAt(int[] tiers, int x, int z, int baseX, int baseZ) {
        final int cx = ((x >> 2) - cellOrigin(baseX));
        final int cz = ((z >> 2) - cellOrigin(baseZ));
        if (cx < 0 || cz < 0 || cx >= 7 || cz >= 7) {
            // 理论不可达（列域 [base-4, base+20)）；真到了这里按身份不可得处理，不伪造档
            return GTSRGenLayerRosterFace.NO_IDENTITY;
        }
        return tiers[cz * 7 + cx];
    }
}
