// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.ruins;

import static com.miaokatze.gtsr.common.dimension.framework.GTSRChunkProviderBase.findSurfaceY;

import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.dimension.framework.SurfaceGate;
import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.ChunkSliceSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.framework.structure.StructureBuilder;
import com.miaokatze.gtsr.common.dimension.prosperity.TerrainVariants;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;

/**
 * 自然区地表装饰散布器（dim78 S-A1，plan §12 修订 5：修复自然区"光秃秃"；草丛/锈树/碎石三件。
 * <b>P17 S-B2 起按 L1 名册下标分流树与花草，并新增荒漠沙砾趟</b>）。
 * 仅作用于自然区（城 buffer 窗由编排器在装饰调用之前整体 return 天然保证， ProsperityWorldGenerator
 * 编排顺序：城市 → [buffer 窗 return] → 机器 → 散布 → 装饰）。
 * <p>
 * <b>频率登记（P17 S-B2 改判）：</b>改前是"六常量硬编码 + {@code decorate} 零身份入参"
 * （旧 :54-69 + 旧 {@code ProsperityWorldGenerator:182}），实测每 chunk 树数在四群系几乎相等
 * （0.0743/0.0751/0.0505/0.0473，plan/tmp/p17-sb2/out/probe-before.log）且花恒 0 —— 与需求
 * 「青铜森林树更多更大 / 平原矮树 / 沼泽中等 / 沙漠没有树 / 增加更多花草」相反或无表达。
 * 现全部收进一张按名册下标查的档表 {@link #VEG_TIERS_BY_ROSTER}
 * （写法照 {@code ProsperityTerrainProfile.RELIEF_AMPLITUDE_BY_ROSTER} 与
 * {@code ProsperityWorldGenerator.MACHINE_WEIGHTS} 同族），身份缺失（{@code -1}/越界）走
 * {@link #DEFAULT_TIER}＝<b>逐字段等于改前</b>，故降级态与改造前逐位重合，也不构成第二真值源。
 * <b>抑制一律写成档表里该群系的档值 = 0</b>（plan §2 第 8 条），本类不存在任何身份等值判断。
 * <p>
 * <b>两条禁路的落实</b>：① 分流<b>不</b>按地表方块比选 —— {@link #tuftForGround} 的 top 成员比较
 * 次数与四员映射一字未动（{@code SurfaceGateUnifyCheck} 钉死 4 处 / E 别名 3 员 /
 * 本文件 {@code isNaturalTop(} 恰 5 处），新花与新草的可落地面复用该选择器的"返回非空"判定，
 * 树与沙走 {@link #naturalTopAt} 这个<b>只含一处</b> {@code isNaturalTop(} 调用的私有谓词；
 * ② 不用原版花（{@code BlockBush} 随机 tick 自我删除，P17-B/S-B §1 已证）。
 * <p>
 * 确定性：全部随机从 chunk 级哈希派生（盐 {@link #SALT_DECOR}，RuinedMachinePlacer/
 * ProsperitySurfaceScatter 同款 splitmix 范式），同 seed 同坐标跨 chunk 重算一致；禁用 populate 裸
 * Random 语义（Random 仅作哈希种子的取数器）。掷趟顺序固定 = 树 → 花草 → 碎石 → 沙砾
 * （<b>v1.20.41 P20 S6 起追加第五趟：风蚀柱</b>，{@link #placeWindStumpPass}，只用独立盐
 * {@link #SALT_WIND}；灌木成簇另用独立盐 {@link #SALT_SHRUB_CLUSTER}，两者的取数都不占共享流）。
 * <p>
 * <b>P19 U6</b>：树趟三层掷骰的门概率改由 {@link DensityField} 密度场驱动（跨界渐变 + 渗色修复，
 * plan §G），掷骰次数/盐族/形态离散档位纪律不变，见 {@code #placeTreePass} 说明。
 * <p>
 * 让行纪律（不覆盖已有结构）：花草/沙砾逐块 {@code isAirBlock} 让行（02 §8.4 优先级 4 口径）；
 * 树整柱干 + 冠层中心列先查空气、有占用整树跳过。接地：逐列 {@code findSurfaceY}
 * （WorldGenRunawaySingularity.java:82-91 范式）。<b>落点门（P4 起）= 框架单一谓词
 * {@link SurfaceGate}（见 {@link #isNaturalTop}）</b>：dim78 声明集 = 四群系自然区 top
 * ∪ {@code prosperitySurface}（后者 = 城内 meta0-5 冻结块与 S-A1 前旧地表；改造前装饰层漏认它，
 * 与结构层结论相反，属审计 D-5 缺陷，本片补齐）。草丛另有 {@link #tuftForGround} 变体选择器，
 * 只认四自然 top ⇒ {@code prosperitySurface} 上不长草（<b>P17 S-B2 起新花/新草同守这条窄口径</b>）。
 * 碎石用原版 gravel（CityVariants 'g' 键先例；BlockFalling 属性要求必须贴地，逐块独立找地表）。
 * <p>
 * 跨界协议：树冠跨度 = 该档 {@code canopyRadius}（改前恒 2 → 现 1..3）⇒ 干位钳制在 chunk 内
 * {@code radius .. 15-radius}（{@link #placeTree}），冠层任何一格都不出 chunk；
 * ChunkClampedSink 零越界丢弃；草丛/花/沙砾落点单格不跨界。
 */
public final class ProsperityDecorPlacer {

    /** 盐 "decor"（0x006465636F72 截断；chunk 级隔离，区别于机器 0x6D6163 / 散布 0x5C4174）。 */
    private static final long SALT_DECOR = 0x6465636FL;

    /**
     * 盐 "mega"（T7 树木三档，plan §3.7/§3.8）：巨树 chunk 级 1/N 掷骰的<b>独立</b>派生盐——
     * 巨树趟用单独 {@code Random}，普通/灌木两趟的既有随机流一位都不动。
     */
    private static final long SALT_MEGA = 0x6D656761L;

    /**
     * 盐 "wind"（v1.20.41 P20 S6 风蚀柱趟，需求 5）：与 {@link #SALT_MEGA} 同一条纪律——<b>独立</b>
     * {@code Random(chunkSeed ^ 本盐)}，故 {@link #decorate} 既有四趟（树 → 花草 → 碎石 → 沙砾）
     * 的共享 {@code rand} 取数序<b>一位都不动</b>（P20 §3 H-3）。
     */
    private static final long SALT_WIND = 0x77696E64L;

    /**
     * 盐 "shrc"（v1.20.41 P20 S6 灌木成簇，需求 6）：簇的"抑制骰 + 附加株位/形态骰"全部走本盐派生的
     * 独立 {@code Random} ⇒ 主株仍由共享 {@code rand} 掷（逐位同改造前），簇只在其<b>之外</b>加料。
     */
    private static final long SALT_SHRUB_CLUSTER = 0x73687263L;

    /**
     * 盐 "ISLND"（v1.20.43 P22-B S3 岛心巨树趟）：与 {@link #SALT_MEGA} 同一条独立盐纪律，
     * 但<b>禁复用 SALT_MEGA</b>——岛树的 rand 由<b>锚点槽</b>（{@code chunkSeed(worldSeed,
     * ax>>4, az>>4)}，即锚点所在 chunk）派生而非本 chunk，保证"任何被跨 chunk 重算得同一棵树"
     * （树 rand 的种子与渲染 chunk 无关 ⇒ 9 chunk 各自枚举到同一锚点时取到同一条随机流）。
     * <b>S4 起包内可见（去 private）</b>：{@code ProsperityLumenPlacer} 冠下趟重放同一棵树的冠层
     * 时按<b>同一盐</b>派生 formRand（盐单源；本字段值与取数点一字未动）。
     */
    static final long SALT_ISLAND_TREE = 0x49534C4E44L;

    /**
     * 盐 "tfrm"（0x7466726D 截断；v1.20.48 P25 S4 普通树趟<b>同型三抖动</b>的唯一派生盐）：每棵
     * 普通树按 {@code chunkSeed(worldSeed, chunkX, chunkZ) ^ 本盐 ^ 树序号} 派生 formRand（与
     * {@link #SALT_ISLAND_TREE} 的锚点槽派生同一条独立盐纪律，多一棵树就多 XOR 一个掷骰下标），
     * 冠半径 ±1 / 冠形三变体 / 干高带宽抖动的<b>全部</b>掷骰只消费本流 ⇒ 共享 {@code rand} 的
     * 取数点位与顺序一位不动（placeTreePass 普通段之后的植被/碎石/沙砾三趟随机流不受树形影响，
     * H-3 同款）。<b>确定性</b>：同 seed 同 chunk 同树序 ⇒ 同 formRand 种子 ⇒ 同一串固定顺序的
     * 取数（半径抖动 → 冠形选型 → 干高抖动 → 疏叶跳点）⇒ 同树逐位一致。
     */
    private static final long SALT_TREE_FORM = 0x7466726DL;

    /**
     * 盐 "snag"（0x736E6167 截断；v1.20.49 P26-B4 ⑨ 枯木滩趟）：与 {@link #SALT_WIND} 同一条
     * 独立盐纪律——本趟的落点/形态骰全部走 {@code Random(chunkSeed ^ 本盐)}，既有五趟的随机流
     * 一位都不动（H-3）。
     */
    private static final long SALT_MARSH_SNAG = 0x736E6167L;

    /**
     * 盐 "shwd"（0x73687764 截断；v1.20.49 P26-B4 ⑫ 灌木林域的<b>事件补骰</b>）：独立盐第二个
     * 事件骰专用——只掷本 chunk 的第二次灌木事件门，共享 {@code rand} 与簇盐
     * {@link #SALT_SHRUB_CLUSTER} 的取数序一位不动（域外 chunk 连本盐的 Random 都不构造 ⇒ 零成本）。
     */
    private static final long SALT_SHRUB_WOOD = 0x73687764L;

    /**
     * <b>潭前植物加密掷数/chunk</b>（v1.20.54 P31 I-A 新增）：每 chunk 48 次 hash 掷列，命中
     * {@link GrottoCarver#grottoLandingAt}（潭前干台地）才落 {@code prosperityTuftCopper}
     * （零新资产——洞内草趟先例 GrottoCarver 草趟）。密度梯 32/64（plan §3.2）；独立盐
     * {@link GrottoCarver#S_SWAMP_GROTTO_FLORA}（等差族 +0x12×3，src 碰撞预核零命中）。
     */
    public static final int GROTTO_LANDING_ROLLS = 48;

    /**
     * <b>树线</b>（v1.20.49 P26-B4 ③）：接地高度门——{@code naturalTopAt ≥ 100} 的列不落树
     * （脊上森林不上树、裸岩带）。破顶解封后森林脊峰 150~165、山地碎坡顶可达 ~140+，本门把
     * 木本让位给裸岩观感；普通树按<b>树位列</b>精确判，巨树档按 chunk 中心列判（形态学接地归
     * {@code MegaTreeForms} 内部，本类只在掷中后预筛——山脊穿角的残留巨树属该粒度的已知边界，
     * 登记读数），岛心树链路<b>形式同挂</b>（锚点 y0=72 恒不触发 ⇒ 保单一约定）。
     */
    private static final int TREE_LINE_MIN_Y = 100;

    /**
     * 本类所属维度键（P4：门的显式维度入参）。取 L1 账本同一词汇 {@link SurfaceGate#DIM78}
     * （= {@code GTSRBiomeAuthority.DIM_KEY_PROSPERITY}），不另造字符串。
     */
    private static final String DIM_KEY = SurfaceGate.DIM78;

    /** 草丛放置尝试次数下限/chunk（plan §12 修订 5：草丛 2-4 次/chunk；<b>现仅 {@link #DEFAULT_TIER} 用</b>）。 */
    private static final int TUFT_ATTEMPTS_MIN = 2;

    /** 草丛放置尝试次数上限/chunk（含）。 */
    private static final int TUFT_ATTEMPTS_MAX = 4;

    /** 锈树频率分母：每 chunk 1/16 概率一棵（plan §12 修订 5；<b>现仅 {@link #DEFAULT_TIER} 用</b>）。 */
    private static final int TREE_CHANCE_DENOM = 16;

    /** 碎石堆数上限/chunk（0..2 堆，"碎石少量"）。 */
    private static final int RUBBLE_PILES_MAX = 2;

    /** 单堆碎石块数上限（1..3 块小簇）。 */
    private static final int RUBBLE_PIECES_MAX = 3;

    /** findSurfaceY 上界（散布同款 200 门；heightAt clamp 40..180 之下留余量——P26-B4 解封后 180 + 城顶饰 < 200）。 */
    private static final int MAX_SURFACE_Y = 200;

    /** 一格的旧草 / 新草二分概率分母（{@code nextInt(2)==0} ⇒ 旧草，否则该档新草）。 */
    private static final int LEGACY_TUFT_CHANCE_DENOM = 2;

    /** 木种码：干 = {@code prosperityRustLog}、冠 = {@code prosperityRustLeaves}（改前唯一树种）。 */
    public static final int WOOD_RUST = 0;
    /** 木种码：铜绿档（森林混生种，塔冠）。 */
    public static final int WOOD_COPPER = 1;
    /** 木种码：黄铜档（青铜森林主档，广穹冠）。 */
    public static final int WOOD_BRASS = 2;
    /** 木种码：泥炭沼档（沼泽，平展伞冠）。 */
    public static final int WOOD_MARSH = 3;
    /** 混生档关闭的哨兵值（{@code woodSecondary} 取它 ⇒ 一次随机都不掷，恒用主档）。 */
    public static final int WOOD_NONE = -1;

    /** 巨树形态码：关闭（该群系无巨树档；荒漠三档全 0 即用它）。 */
    public static final int MEGA_NONE = 0;
    /** 巨树形态码：GreatOak 式（草原档——vanilla BigTree 分叉参数化 + 遇障自底向上截断，干 20-28）。 */
    public static final int MEGA_GREATOAK = 1;
    /** 巨树形态码：Redwood 式（森林档——圆锥实心层圆干 + 顶部轮枝 + 冠顶 6 层盘收尖，干 28-38）。 */
    public static final int MEGA_REDWOOD = 2;
    /** 巨树形态码：Bayou 式（沼泽/sanzu 档——底部 4 层 2×2+十字板根 + 平展伞冠，可落在水缘，干 20-26）。 */
    public static final int MEGA_BAYOU = 3;

    /** 花种码：锈华花。 */
    public static final int FLOWER_RUST = 0;
    /** 花种码：铜绿霜花。 */
    public static final int FLOWER_PATINA = 1;
    /** 花种码：黄铜金盏。 */
    public static final int FLOWER_BRASS = 2;
    /** 花种码：沼地兰。 */
    public static final int FLOWER_MARSH = 3;

    /** 新草种码：刚毛草（疏高旱生）。 */
    public static final int GRASS_BRISTLE = 0;
    /** 新草种码：苔薹草（密矮湿生）。 */
    public static final int GRASS_SEDGE = 1;

    /** 沙料码：细硅沙 / 粗粒沙 / 河床砾（{@link #SILICA_SAND} 等，全部非 top）。 */
    public static final int SAND_FINE = 0;
    /** 见 {@link #SAND_FINE}。 */
    public static final int SAND_COARSE = 1;
    /** 见 {@link #SAND_FINE}。 */
    public static final int SAND_GRAVEL = 2;

    /**
     * 一群系一行的植被档（P17 S-B2）。字段全部是"档"，不是开关：
     * <ul>
     * <li>{@code treeRolls × 1/treeChanceDenom} = 每 chunk 树位期望；<b>{@code treeRolls=0} 即该群系零树</b>
     * （沙漠的"没有树"就是这么表达的，不是 return，也不是身份等值判断）；档形不变式
     * {@code treeRolls>0 ⇒ treeChanceDenom>0}（防 {@code nextInt(0)} 抛）；</li>
     * <li>{@code trunkMin/trunkSpan}：干 = {@code trunkMin + nextInt(trunkSpan)}；干高带三群系<b>区间分离</b>
     * （平原 4..6 &lt; 沼泽 7..10 &lt; 森林 11..16），机检 T1 组钉；</li>
     * <li>{@code canopyRadius}：冠层水平半径（改前恒 2）；干位按它内收 ⇒ 零越界；</li>
     * <li>{@code woodPrimary/woodSecondary/woodMixDenom}：木种与混生概率（次档 = {@link #WOOD_NONE} ⇒ 不掷）；
     * 树形由木种决定（见 {@link #canopyFor}）⇒ "种类样式多一点"落在同一 chunk 内的两种干色两副冠形；</li>
     * <li>{@code grassRolls/flowerRolls/sandRolls}：植被趟的尝试次数（改前草 2-4、花 0、沙 0）。</li>
     * </ul>
     */
    public static final class VegTier {

        /** 每 chunk 树位掷骰次数（0 = 该群系零树）。 */
        public final int treeRolls;
        /** 单枚树骰的 1/N 命中门。 */
        public final int treeChanceDenom;
        /** 干高下限。 */
        public final int trunkMin;
        /** 干高浮动（{@code nextInt(span)} ⇒ 闭区间 [min, min+span-1]）。 */
        public final int trunkSpan;
        /** 冠层水平半径（格）。 */
        public final int canopyRadius;
        /** 主木种。 */
        public final int woodPrimary;
        /** 混生木种（{@link #WOOD_NONE} = 关）。 */
        public final int woodSecondary;
        /** 混生命中分母（{@code nextInt(denom)==0} ⇒ 取次档）。 */
        public final int woodMixDenom;
        /** 每 chunk 草尝试次数（旧草与新草各半）。 */
        public final int grassRolls;
        /** 每 chunk 花尝试次数。 */
        public final int flowerRolls;
        /** 每 chunk 沙砾斑次数。 */
        public final int sandRolls;
        /** 该档花种。 */
        public final int flowerKind;
        /** 该档新草种。 */
        public final int grassKind;
        /** 该档沙料族（细沙位图，粗沙/砾按掷点派生）。 */
        public final int sandKind;

        /**
         * public 只为离线判据的<b>反假绿对照臂</b>（{@code P17VegetationFrequencyCheck} 的 ANTI 组要
         * 整行换档来证明"荒漠零树"是档值在起作用、不是不可达分支）；生产侧只读
         * {@link #VEG_TIERS_BY_ROSTER}，不自建档。
         */
        public VegTier(int treeRolls, int treeChanceDenom, int trunkMin, int trunkSpan, int canopyRadius,
            int woodPrimary, int woodSecondary, int woodMixDenom, int grassRolls, int flowerRolls, int sandRolls,
            int flowerKind, int grassKind, int sandKind) {
            this.treeRolls = treeRolls;
            this.treeChanceDenom = treeChanceDenom;
            this.trunkMin = trunkMin;
            this.trunkSpan = trunkSpan;
            this.canopyRadius = canopyRadius;
            this.woodPrimary = woodPrimary;
            this.woodSecondary = woodSecondary;
            this.woodMixDenom = woodMixDenom;
            this.grassRolls = grassRolls;
            this.flowerRolls = flowerRolls;
            this.sandRolls = sandRolls;
            this.flowerKind = flowerKind;
            this.grassKind = grassKind;
            this.sandKind = sandKind;
        }
    }

    /**
     * 群系植被档表（下标 = L1 维内名册下标：锈蚀草原 / 齿轮森林 / 黄铜荒漠 / 起雾沼泽）。
     * 期望树数/chunk = {@code treeRolls/treeChanceDenom} = 原 0.125 / 森 1.000 / 沙 <b>0</b> / 沼 0.333
     * ⇒ 需求偏序 <b>森 &gt; 沼 &gt; 原 &gt; 沙=0</b>；改前实测四群系几乎等密
     * （0.0743/0.0751/0.0505/0.0473）。取档理由与映射论证见 {@code plan/tmp/p17-sb2/DESIGN.md} §2/§3；
     * 实测落带见 {@code plan/tmp/p17-sb2/SB2-RESULT.md} 与本判据 T3 组。
     */
    public static final VegTier[] VEG_TIERS_BY_ROSTER = {
        // 0 锈蚀草原：矮树（4..6）+ 小穹冠 + 旱生刚毛草与锈华花
        new VegTier(1, 8, 4, 3, 1, WOOD_RUST, WOOD_NONE, 0, 6, 4, 0, FLOWER_RUST, GRASS_BRISTLE, SAND_FINE),
        // 1 齿轮森林（用户口径"青铜森林"）：树最多（1.0/chunk）、最大（干 11..16 + 半径 3 冠）、
        // 黄铜主 + 铜绿混生 1/3 ⇒ 同群系两副干色两副冠形
        new VegTier(2, 2, 11, 6, 3, WOOD_BRASS, WOOD_COPPER, 3, 8, 6, 0, FLOWER_PATINA, GRASS_SEDGE, SAND_FINE),
        // 2 黄铜荒漠（用户口径"沙漠"）：treeRolls = 0 ⇒ 一条树骰都不掷（"没有树"真达成，不是"很少"）；
        // 花草压到全档最低但非 0（金盏 + 刚毛草 = 荒漠唯一的植被表达，且仍 > 改前的"花恒 0"），
        // <b>v1.20.41 P20 S6 需求 5</b>：沙砾斑 4 → <b>7</b> 次 + 沙料族 SAND_FINE → <b>SAND_COARSE</b>
        // （= 需求"覆盖更多的粗砂粒"的两处最小落点；粗砂由 1/3 抬到 5/6，砾 1/6 不变，见
        // {@link #placeSandPass} 的料种说明。<b>绝不</b>改 topBlock ⇒ 仍走覆盖斑路，H-4/§1.2 第 5 条）
        new VegTier(0, 0, 4, 3, 1, WOOD_RUST, WOOD_NONE, 0, 3, 1, 7, FLOWER_BRASS, GRASS_BRISTLE, SAND_COARSE),
        // 3 起雾沼泽：中等树（7..10）+ 平展伞冠 + 密矮苔薹草与沼地兰
        new VegTier(1, 3, 7, 4, 2, WOOD_MARSH, WOOD_NONE, 0, 8, 5, 0, FLOWER_MARSH, GRASS_SEDGE, SAND_FINE),
        // 4 遗忘之川（v1.20.39 T5 <b>占位档</b>，plan §3.7 表 sanzu 行：普通档 1/6 骰 干 5..8 r1-2；
        // 灌木 1/4 与 mega 1/32 Bayou 式归 T7 完整化——本片只保证档表族 4→5 长度一致编译绿，
        // 花草沙取湿地近邻档。生产链路 rosterIndex=4 不从 GenLayer 链身份面出现（sanzu 不进
        // selector），平面档当趟生效的接线在 T7）
        new VegTier(1, 6, 5, 4, 2, WOOD_MARSH, WOOD_NONE, 0, 6, 2, 5, FLOWER_MARSH, GRASS_SEDGE, SAND_FINE) };

    /**
     * 默认档的草尝试次数 = 3。改前是"每 chunk {@code 2 + nextInt(3)} 次"（2/3/4 等概率，均值 3），
     * 档表只能表达定值 ⇒ 默认档取<b>均值</b>（不是上限也不是下限）；这一处不是逐位重合，已在
     * {@code plan/tmp/p17-sb2/SB2-RESULT.md} 与 T1 断言里显式申报。
     */
    private static final int DEFAULT_GRASS_ROLLS = (TUFT_ATTEMPTS_MIN + TUFT_ATTEMPTS_MAX) / 2;

    /**
     * 默认档（身份不可得 = {@code rosterIndex < 0} 或越界）。
     * <p>
     * <b>逐字段刻意等于改前</b>：树 1 掷 × 1/{@value #TREE_CHANCE_DENOM}、干 {@value #TUFT_ATTEMPTS_MIN}..5
     * （旧 {@code 3 + nextInt(3)}）、冠半径 2（旧 5×5）、木种 rust、旧草 2..4 次
     * （{@code grassRolls=}​{@value #TUFT_ATTEMPTS_MAX}−1 取均值 3，见 {@link #DEFAULT_GRASS_ROLLS} 说明）、
     * 花 0、沙 0。⇒ 与 S-A 的 {@code DEFAULT_RELIEF_AMPLITUDE = 1.0} 同一纪律：降级/未装配口径与改造前
     * 重合，身份缺失时<b>不需要</b>任何"抑制"判断（plan §2 第 8 条），生产路径取不到该档
     * （P17-A 实测 524288 chunk {@code neg1 = 0}）。
     */
    public static final VegTier DEFAULT_TIER = new VegTier(
        1,
        TREE_CHANCE_DENOM,
        3,
        3,
        2,
        WOOD_RUST,
        WOOD_NONE,
        0,
        DEFAULT_GRASS_ROLLS,
        0,
        0,
        FLOWER_RUST,
        GRASS_BRISTLE,
        SAND_FINE);

    private ProsperityDecorPlacer() {}

    // ═════════════════════════ T7 树木三档（plan §3.7 表 / §3.8）═════════════════════════

    /**
     * 一群系一行的<b>树木三档</b>（T7，plan §3.8"灌木/普通/巨树"）：
     * <ul>
     * <li>{@code shrubDenom}：灌木档 chunk 级 1/N（0 = 关）。灌木 = 干 1-2 节单干 + 两叶盘
     * （Highlands WorldGenHighlandsShrub 形态），概率高但单株生物量极低——"小的更小分布稀疏"
     * 落在单株上，不是把普通档压小；</li>
     * <li>{@code normal}：普通档 = 既有 {@link VegTier} 原行（四冠形 + 密度 + 花草沙全部保留），
     * 本表只引用不自建 ⇒ 不构成第二真值源；</li>
     * <li>{@code megaDenom}：巨树档 chunk 级 1/N（0 = 关），掷中走 {@link MegaTreeForms} 三形态之一；
     * <b>掷骰用独立盐 {@link #SALT_MEGA} 的 chunk 级 Random</b>（Highlands IWorldGenerator 式亮点补发），
     * 与普通/灌木趟的随机流互不扰动。</li>
     * </ul>
     * 荒漠行三档全 0（"维持无木本"继续写成档值，不写身份判断）；sanzu 行 = T5 占位档转正。
     */
    public static final class TreeTierSet {

        /** 灌木档 1/N 分母（0 = 该群系无灌木档）。 */
        public final int shrubDenom;
        /** 普通档（引用 {@link #VEG_TIERS_BY_ROSTER} 原行，不自建副本）。 */
        public final VegTier normal;
        /** 巨树档 1/N 分母（0 = 该群系无巨树档）。 */
        public final int megaDenom;
        /** 巨树形态码（{@link #MEGA_NONE} = 无；仅 {@code megaDenom>0} 时被消费）。 */
        public final int megaForm;

        /** public 只为离线判据读表（同 {@link VegTier} 口径）；生产侧只读 {@link #TREE_TIERS_BY_ROSTER}。 */
        public TreeTierSet(int shrubDenom, VegTier normal, int megaDenom, int megaForm) {
            this.shrubDenom = shrubDenom;
            this.normal = normal;
            this.megaDenom = megaDenom;
            this.megaForm = megaForm;
        }
    }

    /**
     * 树木三档表（下标口径与 {@link #VEG_TIERS_BY_ROSTER} 同族 = L1 维内名册下标，plan §3.7 表起步值）：
     * 
     * <pre>
     *   群系          shrub   normal（保留）        mega（chunk 级亮点）
     *   草原 Steppe   1/2     1/8 骰 干4-6 r1       1/24 GreatOak 干20-28
     *   森林 Forest   1/2     1.0/chunk 干11-16 r3  1/8  Redwood 干28-38
     *   荒漠 Wastes   0       0                    0
     *   沼泽 Swamp    1/2     1/3 干7-10 r2         1/16 Bayou 干20-26
     *   sanzu         1/4     1/6 干5-8 r1-2       1/32 Bayou
     * </pre>
     */
    public static final TreeTierSet[] TREE_TIERS_BY_ROSTER = {
        // 0 锈蚀草原：灌木密而小；普通矮树档保留；巨树 = GreatOak 式大分叉树
        new TreeTierSet(2, VEG_TIERS_BY_ROSTER[0], 24, MEGA_GREATOAK),
        // 1 齿轮森林：普通档树最多最大保留；巨树 = Redwood 式圆锥巨木
        new TreeTierSet(2, VEG_TIERS_BY_ROSTER[1], 8, MEGA_REDWOOD),
        // 2 黄铜荒漠：三档全 0（无木本）
        new TreeTierSet(0, VEG_TIERS_BY_ROSTER[2], 0, MEGA_NONE),
        // 3 起雾沼泽：普通伞冠档保留；巨树 = Bayou 式板根树（可立水缘）
        new TreeTierSet(2, VEG_TIERS_BY_ROSTER[3], 16, MEGA_BAYOU),
        // 4 遗忘之川（T5 占位转正）：普通 1/6 干5-8；巨树 = Bayou 式（稀）
        new TreeTierSet(4, VEG_TIERS_BY_ROSTER[4], 32, MEGA_BAYOU) };

    /**
     * 默认树木档（身份不可得）：三档退化为<b>只有普通默认档</b>（灌木/巨树皆 0）——降级口径与
     * T7 改造前逐位重合，同 {@link #DEFAULT_TIER} 纪律。
     */
    public static final TreeTierSet DEFAULT_TREE_TIERS = new TreeTierSet(0, DEFAULT_TIER, 0, MEGA_NONE);

    /** 名册下标 → 树木三档（越界/缺席回退 {@link #DEFAULT_TREE_TIERS}，同 {@link #tierForRosterIndex} 形状）。 */
    public static TreeTierSet treeTiersForRosterIndex(int index) {
        return index >= 0 && index < TREE_TIERS_BY_ROSTER.length ? TREE_TIERS_BY_ROSTER[index] : DEFAULT_TREE_TIERS;
    }

    // ═══════════════ v1.20.41 P20 S6：风蚀柱 feature（需求 5 的 populate 侧落点）═══════════════

    /**
     * 风蚀柱的<b>名册档</b>（下标口径与 {@link #VEG_TIERS_BY_ROSTER} 同族 = L1 维内名册下标）：
     * 值 = <b>每个落点候选列</b>的 1/N 稀疏骰分母，<b>0 = 该群系零柱</b>（原实现的"每 chunk 1/N"已被
     * 实测否证，机制改判与目标率的推导见本常量下方）。
     * <p>
     * 与 {@code treeRolls = 0} 表达"沙漠没有树"同一条纪律：抑制写成<b>档值</b>，本类不出现任何
     * 身份等值判断（{@code P17VegetationFrequencyCheck} SOURCE 组的四条红线一字不动）。
     * <p>
     * <b>为什么另立一张表、不给 {@link VegTier} / {@link TreeTierSet} 加构造参数</b>：
     * {@code VegTier} 的 14 参构造器被 {@code P17VegetationFrequencyCheck} 的 ANTI 反假绿臂按
     * <b>字面 14 元</b>整行重建（@727-729 一带），加字段即改该臂协议；{@code TreeTierSet} 的语义是
     * "树木三档"，把非木本的沙柱塞进去会污染 {@code DensityField.rowDensity} 的三层枚举。
     * 本表是一维 {@code int[]}，形状与两张档表同族、零构造器改动、越界回退 0。
     * <p>
     * <b>取值的推导（本轮按实测改判机制，保留 §5 的<b>目标率</b>）</b>：P20 §5 S6 的字面口径是
     * "每 chunk 期望 1/12 柱"。本片第一版把它实现成"chunk 级 1/12 骰 → 在 chunk 内找落点列"，
     * 实测柱率只有 <b>0.002591</b>（2 柱 / 772 荒漠 chunk，{@code plan/tmp/p20-s6/veg-AFTER-newcheck-4416.log}
     * 的两版读数），比目标低 32 倍。根因是<b>落点场的空间相干性</b>：
     * {@code windSpineSiteAt} 是 λ53 的连续 valueNoise，满门（{@code n ≥ 0.87}）占 0.8397% 列
     * 但这些列<b>不是独立散布，而是窄条带</b>（一个 16×16 chunk 只占约 0.09 个噪声单胞）⇒
     * "本 chunk 内存在候选列"的概率实测 ≈ <b>3%</b>，而不是按独立列算出的 1−(1−0.0084)^256 = 88.8%。
     * 于是 chunk 级骰的上界就是 1/12 × 3% ≈ 0.0025，<b>结构上不可能</b>达到 0.0833。
     * <p>
     * <b>改判后的机制</b>：骰子从"每 chunk 一次"挪到"<b>每个候选列一次</b>"（{@code nextInt(N)}），
     * 再加一条同 chunk 内最小间距门（{@link #WIND_STUMP_MIN_SPACING}，防一条窄带上摞一排柱子糊成墙）。
     * 目标率不变：候选列期望 2.15 列/chunk ÷ {@code N} 再扣间距抑制 ≈ 落在 [0.03, 0.12] 内。
     * 本轮取 {@code N = 8}。两个数的出处（不是估的，是 {@code plan/tmp/p20-s6/site-out.txt} 的实测分布）：
     * 荒漠 chunk 里"<b>有</b>候选列"的 chunk 只占 <b>2.7124%</b>，但一旦有就是<b>整条窄带穿 chunk</b>
     * （候选-bearing chunk 内平均 83 个候选列，histogram 里 {@code >=13} 的有 2968 个 chunk）⇒
     * 间距门把每个这种 chunk 压到若干个互隔 ≥6 格的可落位，再除以 {@code N} ⇒ 柱率与 {@code 1/N}
     * <b>线性</b>（可落位集合本身与 {@code N} 无关，骰子只是逐候选列独立抽样）。
     * <b>{@code N=2} 的实跑读数 = 0.24352 柱/chunk（188 柱 / 772 荒漠 chunk）超出上界 2 倍</b>
     * ⇒ 按线性外推取 {@code N = 8} ⇒ 期望 ≈ {@code 0.24352 × 2/8 =} <b>0.061 柱/chunk</b>，
     * 居带 [0.03, 0.12] 中位偏下（离上界留 2 倍余量，离下界留 2 倍）。校准后读数见
     * {@code plan/tmp/p20-s6/veg-AFTER-*.log} 的 {@code VEG-S6} 行与判据 S6 组。
     */
    public static final int[] WIND_STUMP_ROLLS_BY_ROSTER = { 0, 0, 8, 0, 0 };

    /** 风蚀柱档的默认值（身份不可得 = 零柱；与 {@link #DEFAULT_TIER} 的"降级不凭空造设施"同纪律）。 */
    public static final int DEFAULT_WIND_STUMP_ROLLS = 0;

    /** 名册下标 → 风蚀柱 1/N 分母（越界/缺席回退 0，形状同 {@link #tierForRosterIndex}）。 */
    public static int windStumpRollsForRosterIndex(int index) {
        return index >= 0 && index < WIND_STUMP_ROLLS_BY_ROSTER.length ? WIND_STUMP_ROLLS_BY_ROSTER[index]
            : DEFAULT_WIND_STUMP_ROLLS;
    }

    /** 名册下标 → 枯木滩尝试次数（越界/缺席回退 0，形状同 {@link #windStumpRollsForRosterIndex}）。 */
    public static int marshSnagRollsForRosterIndex(int index) {
        return index >= 0 && index < MARSH_SNAG_ROLLS_BY_ROSTER.length ? MARSH_SNAG_ROLLS_BY_ROSTER[index]
            : DEFAULT_MARSH_SNAG_ROLLS;
    }

    /** 风蚀柱高下限（格；BOP {@code SandstoneSpike} 的 7..10 是<b>区间数值</b>口径，代码本仓自写、零字节搬运）。 */
    private static final int WIND_STUMP_HEIGHT_MIN = 7;
    /** 风蚀柱高浮动（{@code nextInt(4)} ⇒ 闭区间 7..10）。 */
    private static final int WIND_STUMP_HEIGHT_SPAN = 4;
    /**
     * 风蚀柱环带的水平半径（格）：柱心可以落在本 chunk 的<b>任意</b>一列（扫描不再内收），环带每格另过
     * 一道 chunk 内门 ⇒ 贴边柱只是少几格环料，绝不越界（判据侧 {@code sinkCrossChunkDrops == 0}
     * 那条不许红）。<b>第一版的"柱心内收 2 格"是柱率掉到 0.001295 的第二条成因</b>——它把可落面积从
     * 256 列压到 196 列，与稀疏格点 argmax 叠加，见 {@link #WIND_STUMP_SCAN_SIDE} 的实测归因。
     */
    private static final int WIND_STUMP_RING_RADIUS = 1;
    /** 柱身带环的最高层数（最低的 2 层收 3×3 去料环，其上只留中心列 ⇒ "细而陡"）。 */
    private static final int WIND_STUMP_RING_LEVELS = 2;
    /** 去料环留料阈（BOP 范式 {@code nextFloat() <= 0.75} 的整数形：{@code nextInt(4) <= 2} ⇒ 留 3/4、去 1/4）。 */
    private static final int WIND_STUMP_LEAVE_DENOM = 4;
    private static final int WIND_STUMP_LEAVE_HITS = 2;
    /** 柱脚打桩档数（BOP 范式 {@code nextInt(5)} ⇒ 0..4：柱底四正环再随机留几格脚料，制造倒钩轮廓）。 */
    private static final int WIND_STUMP_FOOT_DENOM = 5;
    /**
     * 落点场门值下限——与 {@code TerrainVariants#windSpineSiteAt} 的 javadoc 口径同字面值（0.5），
     * 柱只会落在<b>地形侧确有 +1.5 座台抬升</b>的列上（同一份场 ⇒ 无第二真值）。
     */
    private static final double WIND_STUMP_SITE_MIN = 0.5D;
    /**
     * 同 chunk 内两根柱的最小切比雪夫间距（格）：窄条带在一个候选 chunk 内可给出<b>数十</b>个候选列
     * （实测候选-bearing chunk 的候选列均值 ≈ 2.2525 / 0.0271 ≈ 83 列，见
     * {@code plan/tmp/p20-s6/site-out.txt}），不加间距门会摞成一排"柱墙"。
     * 跨 chunk 的间距<b>不</b>做（1.7.10 populate 无跨 chunk 通道，P20 中继报告 §9），
     * 表现为条带穿过 chunk 界时界两侧各留一柱 —— 登记为设计内。
     */
    private static final int WIND_STUMP_MIN_SPACING = 6;
    /**
     * 落点搜索 = <b>本 chunk 全 16×16 列的顺序扫描 + 首个命中即停</b>（起点按 {@link #WIND_STUMP_JITTER_LEVELS}
     * 抖动，防"永远先扫到同一批列"的规则性）。
     * <p>
     * <b>为什么不做稀疏格点 argmax（本片第一版的错法，实测抓出来）</b>：落点场是 λ53 的连续场，
     * 满门（{@code n ≥ 0.87}）占 <b>0.8397%</b> 列但不是独立分布，而是<b>窄条带</b> ⇒ 一个 chunk 内
     * "存在候选列"的概率 ≈ 1 − (1−0.008397)^256 ≈ <b>88.8%</b>，但任意固定 16 点格网命中该条带的概率
     * 只有 ≈{@code 16 × 0.008397} ≈ 12%（条带宽度 ~1-2 格，4 格步距的格网大概率跨过去）。
     * 第一版（4×4 格点 argmax）实测柱率 = <b>1 柱 / 772 chunk = 0.001295</b>
     * （{@code plan/tmp/p20-s6/veg-AFTER-newcheck-4416.log}），掉在 §5 S6 判据 2 带 [0.03, 0.12]
     * 之下 23 倍 ⇒ 改成逐列扫描。
     * <p>
     * <b>成本（P20 §21-G 口径，populate 侧申报）</b>：只在 1/{@code denom} 的荒漠 chunk 里扫，
     * 命中时平均扫半格网、未命中扫满 256 列 ⇒ 期望 ≈ 0.888×128 + 0.112×256 ≈ <b>142 次场求值
     * / 命中骰的 chunk</b> ⇒ 摊到荒漠每 chunk ≈ 142/12 ≈ <b>11.8 次 valueNoise</b>；
     * 高度链（{@code TerrainVariants.variantAdjustment}）<b>零改动</b>，荒漠地形侧每列求值数仍是
     * §21-G 申报的 +5。
     */
    private static final int WIND_STUMP_SCAN_SIDE = 16;
    /** 落点扫描起点的两轴抖动级数（0..3；只打散"先扫哪一列"，不改变"命中即停"的确定性）。 */
    private static final int WIND_STUMP_JITTER_LEVELS = 4;
    /** 柱顶覆料层数（需求 5 的"风蚀柱顶挂一层粗沙"读感；覆料与铺沙同为覆盖物，<b>不是</b> topBlock）。 */
    private static final int WIND_STUMP_CAP_LEVELS = 1;

    // ═══ v1.20.49 P26-B4 ④：巨大风蚀柱（双档的巨柱窄带；同场 windSpineSiteAt 零第二真值）═══

    /**
     * 巨柱窄带的落点场门值下限——与 {@code TerrainVariants.windSpineSiteAt} <b>同一份场</b>
     * （site ≥ 0.88 ⇔ n₅₃ ≥ ~0.90，约 0.15-0.3% 荒漠列；首演缩样实测窄带占 0.509% 荒漠列，
     * 计划先验偏窄 2 倍，读数见 {@code plan/tmp/p26-b4-readings.md}）。普通档（site ∈ [0.5, 0.88)）的
     * 高度/间距/骰全部不动；本窄带上的列只走巨柱分支（不再掷普通骰 ⇒ 两档互斥、同场不摞）。
     */
    private static final double GIANT_WIND_STUMP_SITE_MIN = 0.88D;
    /**
     * 巨柱稀疏骰分母（每候选列 1/N ⇒ 目标 ~0.008-0.02 巨柱/chunk，一片荒漠视界 2-4 根）。
     * <b>取值由缩样读数钉死</b>：落点场窄带（site ≥ 0.88）实测占 0.509% 荒漠列 ⇒ 每 chunk 期望
     * ~1.30 个窄带候选列，N=64 ⇒ ~0.020 巨柱/chunk（间距门再扣一点），落在目标带内沿；
     * N=32（计划先验值）会到 ~0.04 超带 2 倍。
     */
    private static final int GIANT_WIND_STUMP_ROLL_DENOM = 64;
    /** 巨柱高下限/浮动（{@code 20 + nextInt(16)} ⇒ 20..36 格）。 */
    private static final int GIANT_WIND_STUMP_HEIGHT_MIN = 20;
    private static final int GIANT_WIND_STUMP_HEIGHT_SPAN = 16;
    /**
     * 巨柱同 chunk 最小切比雪夫间距（普通档 6 → 巨柱 12；与最近已立柱（含普通柱）比较——巨柱
     * 稀疏 ⇒ 该门实际约束巨柱-巨柱）。跨 chunk 间距仍不做（1.7.10 populate 无跨 chunk 通道）。
     */
    private static final int GIANT_WIND_STUMP_MIN_SPACING = 12;
    /** 巨柱底部 5×5 去角环层数（柱径 3-5 的"5"来源）。 */
    private static final int GIANT_WIND_STUMP_BASE_LEVELS = 3;
    /** 巨柱中部 3×3 去角环层数（其上只留中心列 = "细而陡"的收顶）。 */
    private static final int GIANT_WIND_STUMP_MID_LEVELS = 4;
    /**
     * 枯木滩名册档（v1.20.49 P26-B4 ⑨；{@link #WIND_STUMP_ROLLS_BY_ROSTER} 的 int[] 表族先例）：
     * 值 = 每 chunk 落点尝试次数，<b>0 = 该群系零枯木</b>（抑制写档值，非身份判断）。密度目标
     * 0.5-1 件/chunk（每尝试还要过 MARSH 档/炭屑滩谓词 + 接地门 + 枯竭河床 bail）。
     * <p>
     * <b>v1.20.53 P30 III-3：沼泽行 8 → 5（钉带密度回归，II-AB 连续边缘门的密度侧配套）</b>。
     * 归因链（A/B + 单变量 overlay + 落点分解，{@code temp/p30-iiie/}）：P30 II-AB 把
     * {@code swampTierAt} 的边缘抑制从 coarse Chebyshev R=4 布尔阶梯连续化为 w3 等值线软门
     * （设计面：沼泽水体档边缘连续化， terrain/回填两侧消费不变）⇒ MARSH 档/炭屑滩可落枯木的
     * 列域扩大（旧 R4 十六格平台边缘带被连续门重新准入）⇒ 枯木滩<b>每次尝试命中率上升</b>。
     * VEG 判据沼泽窗实测（同 306 chunk 同 78336 可落树列，分母零漂）：run1-3 短干段
     * <b>815 → 1071（+31.4%）</b>，而树（7-10）与灌木段 250 根逐位不变 ⇒ 命中率漂移全在枯木滩。
     * 件/chunk 由 P26-B4 钉带时的 ≈1.06 涨到 ≈1.39，越出本表密度目标带 [0.5,1] 上檐；VEG 侧
     * 沼泽干高均值被短干段稀释 2.592 → 2.341，破「干高 森&gt;沼&gt;原」设计序。本表是枯木滩
     * 密度的<b>单一真值旋钮</b>：8 → 5 把件/chunk 回落到 ≈0.87（目标带内、与 P26-B4 钉带态
     * 同量级），沼泽干高均值回 2.652 &gt; 原 2.584。II-AB 的连续门设计面原样保留——
     * <b>不回退边缘语义，只把密度旋钮拧回钉带值</b>（8 的旧值是窄域时代的调参残留）。
     * <p>
     * <b>v1.20.54 P31 批II：沼泽行 5 → 4（λ39 重排的干高链补偿，ORDER 链回带）</b>。
     * 归因链（temp/p31-ii/p17veg-snag4.out vs temp/p31-ib/m2-l39-final-p17veg.out）：P31 I-B 把
     * 沼泽场波长 λMARSH 61→39 / λDEEP 71→39 / λGENTLE 353→250（同场负瓣炭屑滩随场整体重排，
     * javadoc 见 {@code TerrainVariants} P31 申报段）⇒ 可落枯木的 MARSH 档/炭屑滩列域重排 ⇒
     * 沼泽干高均值 2.652 → 2.475，破「干高 森&gt;沼&gt;原」设计序（&lt; 原 2.584，余量 −0.109）；
     * 同因沼泽树密度 3.31 → 3.87 上移（更多枯木桩计入树密度口径）。本表单一真值旋钮 5 → 4：
     * 沼泽干高均值回 <b>2.636711 &gt; 原 2.584000</b>（链回带，余量 +0.053），树密度回落
     * <b>3.418301</b>（M 带树行 [2.78,4.18] 内、远离上檐），森/原读数 1.862007/0.869565 逐位不变
     * （登记红同值纪律复核通过）。P17VegetationFrequencyCheck failed 3→2（ORDER 干高链红消除，
     * 剩两条登记红）。TV 波长改动设计面原样保留——不回退潭缩减，只拧密度旋钮。
     */
    public static final int[] MARSH_SNAG_ROLLS_BY_ROSTER = { 0, 0, 0, 4, 0 };
    /** 枯木滩档默认值（身份不可得 = 零枯木；降级不凭空造设施纪律）。 */
    public static final int DEFAULT_MARSH_SNAG_ROLLS = 0;
    /** 躺倒 marsh 木长度下限/浮动（{@code 2 + nextInt(4)} ⇒ 2..5 格）。 */
    private static final int MARSH_SNAG_LOG_MIN = 2;
    private static final int MARSH_SNAG_LOG_SPAN = 4;
    /** 立枯桩高浮动（{@code 1 + nextInt(3)} ⇒ 1..3 格）。 */
    private static final int MARSH_SNAG_STUMP_SPAN = 3;
    /**
     * 灌木林域的域门中点（与簇场 {@link #SHRUB_CLUSTER_GATE_MIN} 同 0.5 口径；读
     * {@code TerrainVariants.shrubWoodlandAt} 的软门值）。
     */
    private static final double SHRUB_WOODLAND_GATE_MIN = 0.5D;
    /** 灌木林域内附加株下限/浮动（{@code 8 + nextInt(6)} ⇒ 8..14 附加株，加主株 9-15 株/丛）。 */
    private static final int SHRUB_WOODLAND_EXTRA_MIN = 8;
    private static final int SHRUB_WOODLAND_EXTRA_SPAN = 6;
    /** 灌木林域内环带外沿（4 → 8；{@link #SHRUB_CLUSTER_RING_INNER} 3 不动防啃冠；丛跨度 ~17 格）。 */
    private static final int SHRUB_WOODLAND_RING_OUTER = 8;
    /** 灌木林域内草趟增量（6 → 9）。 */
    private static final int SHRUB_WOODLAND_GRASS_EXTRA = 3;

    // ═══════════════ v1.20.41 P20 S6：灌木成簇（需求 6 的 populate 侧落点）═══════════════

    /**
     * 灌木三档的<b>满档强度</b> = {@link #TREE_TIERS_BY_ROSTER} 各档 {@code 1/shrubDenom} 的最大值
     * （现读档表、零缓存，与 {@code DensityField.rowDensity} 的"档值零缓存"纪律一致）。
     * <p>
     * 用途见 {@link #placeShrubCluster}：{@code DensityField.shrubDensityAt} 是身份加权的连续折叠场，
     * 一列读数<b>等于</b>本满档值 ⇔ 该列周围整个内核都由"灌木档最强"的那批身份占满；读数低于本值
     * 即说明该列在<b>界带</b>上（含荒漠侧，以及灌木档更弱的身份如遗忘之川 {@code 1/4} 侧）。
     * 不引入任何字面 0.5、也不做身份等值比较（SOURCE 组红线）。
     */
    private static double shrubTierFullStrength() {
        double max = 0.0D;
        for (final TreeTierSet t : TREE_TIERS_BY_ROSTER) {
            if (t.shrubDenom > 0) {
                max = Math.max(max, 1.0D / t.shrubDenom);
            }
        }
        return max;
    }

    /** 灌木单株的水平内收半径（格；= 干顶叶盘半径 2，与改造前 {@code placeShrub} 的 {@code radius} 同值）。 */
    private static final int SHRUB_RADIUS = 2;
    /**
     * 带外抑制档（分母 / 命中数）：灌木主株落在簇场<b>带外</b>（{@code shrubClusterAt < 0.5}）的列上时，
     * 以 {@code clusterRand.nextInt(5) < 3}（= 0.6）的概率<b>整株不落</b> ⇒ 带外密度 ×0.4。
     * <p>
     * <b>与 P20 §5 S6 字面"带外 ×0.6"的偏离（申报 + 实测理由）</b>：§5 的 "带内 ×2 / 带外 ×0.6" 是在
     * "带内占比 ≈39%" 的先验下推出的均值算式；本片实测簇场满门占比 = <b>14.24%</b> 列
     * （{@code plan/tmp/p20-s6/probe-TVonly.out}，16 seed × 1024²、步距 4），把字面 0.6 与本片的
     * "带内 4..5 株"合起来的净乘子 ≈1.156，会把本已红的 ORDER（森林/平原树密度 2.402 &lt; 2.5）
     * 再压到 ≈2.13 —— 而 §21-A 给本片的处置优先级第一条就是<b>"不许让需求 6 的草原项继续挤
     * 需求 4/5 的差"</b>。取 0.4 ⇒ 净乘子 ≈{@code 0.8576×0.4 + 0.1424×4.5 ≈ 0.98}，
     * 仍落在 §6.1 R4-② 的 [×0.90, ×1.45] 带内，同时"成簇"这条需求语义完全由空间结构兑现
     * （单点散 → 4..5 株一丛），草原总量逐位不回退。
     * <b>留给实机校准的旋钮就是本常量</b>：要看更密的灌木群，把命中数 3 → 2（带外 ×0.6 = §5 字面值，
     * 净乘子 ≈1.156）或 → 1（×0.8，净乘子 ≈1.415，仍在带内上沿之下）。
     */
    private static final int SHRUB_CLUSTER_SKIP_DENOM = 5;
    /** 见 {@link #SHRUB_CLUSTER_SKIP_DENOM}（命中 3 ⇒ 抑制率 3/5 = 0.6 ⇒ 带外密度系数 0.4）。 */
    private static final int SHRUB_CLUSTER_SKIP_HITS = 3;
    /** 带内附加株数下限 / 浮动（{@code 3 + nextInt(2)} ⇒ 3..4 株，加主株成 <b>4..5 株一簇</b>）。 */
    private static final int SHRUB_CLUSTER_EXTRA_MIN = 3;
    private static final int SHRUB_CLUSTER_EXTRA_SPAN = 2;
    /**
     * 簇的水平环带（切比雪夫距离 {@code INNER..OUTER} = 3..4 格）。
     * <p>
     * <b>为什么不是紧贴主株的 ±2</b>：一株灌木的叶盘是 {@code r=2} 缺角方盘（见
     * {@link #placeShrubAt}），落在主株 ±2 内的候选<b>必然</b>踩在主株自己的冠里 ⇒ 整柱空气门拒收
     * （S6 第一版实测： trees/chunk 由 0.974 反跌到 0.885，附加株几乎不落地）。取 3..4 环带
     * ⇒ 丛的整体跨度约 9 格、中心一株 + 环带 3..4 株，既保持"一丛"的读感又互不啃冠。
     */
    private static final int SHRUB_CLUSTER_RING_INNER = 3;
    private static final int SHRUB_CLUSTER_RING_OUTER = 4;
    /** 环带取点的重试倍率（附加株数 × 本倍率 = 最多尝试次数；环带占方盘 24/81 ≈ 30%，再扣边界剔除）。 */
    private static final int SHRUB_CLUSTER_ATTEMPT_MULT = 10;
    /** 簇场门值下限（与 {@code TerrainVariants#shrubClusterAt} 的软门中点同字面值 0.5）。 */
    private static final double SHRUB_CLUSTER_GATE_MIN = 0.5D;

    /**
     * 名册下标 → 植被档（与 {@code ProsperityTerrainProfile.reliefAmplitudeForRosterIndex}、
     * {@code ProsperityWorldGenerator.weightForRosterIndex} 同一形状：越界/缺席一律回退默认档，
     * <b>不</b>写"某个群系 ⇒ 抑制"的身份等值判断）。
     */
    public static VegTier tierForRosterIndex(int index) {
        return index >= 0 && index < VEG_TIERS_BY_ROSTER.length ? VEG_TIERS_BY_ROSTER[index] : DEFAULT_TIER;
    }

    /**
     * populate 入口（<b>P17 S-B2 起带身份入参</b>，与 {@code ProsperitySurfaceScatter.scatter} 的
     * {@code biomeScatterWeight} 同族）：拆成"树趟 → 植被趟（花 + 草）→ 碎石趟 → 沙砾趟"，
     * 趟序固定 ⇒ 同 seed 同坐标逐位一致。
     * <p>
     * <b>v1.20.41 P20 S6 在末尾追加第五趟</b> {@link #placeWindStumpPass}（风蚀柱，需求 5）：
     * ① 位置在<b>最后</b> ⇒ 前四趟对共享 {@code rand} 的取数序逐位不变（H-3）；② 本趟只用
     * {@code new Random(chunkSeed ^ }{@link #SALT_WIND}{@code )} 的独立流；③ 挂点是
     * <b>populate 装饰链</b>而不是群系 feature 列表——P20 中继报告 §9 已证死"全仓无 vanilla feature
     * 挂点（{@code BiomeDecorator} / {@code WorldGenTrees} / {@code genFeatures} 零命中、四群系
     * {@code treesPerChunk = 0}）⇒ 往群系 feature 列表挂新树<b>静默无效</b>"，故本支一律不走那条路。
     *
     * @param rosterIndex L1 维内名册下标（编排器 {@code GTSRBiomeAuthority.ordinalAt} 的
     *                    {@code ordinal}，chunk 中心采样，与机器/散布权重<b>同一次</b>解析；
     *                    {@code -1} ⇒ {@link #DEFAULT_TIER}）
     */
    public static void decorate(World world, long worldSeed, int chunkX, int chunkZ, int rosterIndex, BlockSink sink) {
        decorate(world, worldSeed, chunkX, chunkZ, rosterIndex, sink, false);
    }

    static void decorate(World world, long worldSeed, int chunkX, int chunkZ, int rosterIndex, BlockSink sink,
        boolean lowOnly) {
        if (sink == null) {
            return;
        }
        final Random rand = new Random(GTSRWorldgenHash.chunkSeed(worldSeed, chunkX, chunkZ) ^ SALT_DECOR);
        final StructureBuilder builder = new StructureBuilder(sink);
        final VegTier tier = tierForRosterIndex(rosterIndex);
        // P26-B4 ⑫：灌木林域门（chunk 中心列的软门中点；decorate 侧只读谓词，不进高度链）。
        // 域场是全局噪声场（不读身份面）⇒ 必须按 vegRosterIndex 钉域（roster 0 专属，需求 5 平原档）：
        // 无此腿时荒漠/森林 chunk 中心过门会带走草趟/簇加密（实测荒漠草/chunk 2.15 → 3.30 越带），
        // 身份约束口径与 P20 S8"簇附加株只在本列灌木档满强度处生成"同族。
        final boolean shrubWood = rosterIndex == 0
            && TerrainVariants.shrubWoodlandAt(worldSeed, (chunkX << 4) + 8, (chunkZ << 4) + 8)
                >= SHRUB_WOODLAND_GATE_MIN;
        if (!lowOnly) placeTreePass(
            world,
            worldSeed,
            builder,
            rand,
            sink,
            chunkX,
            chunkZ,
            tier,
            treeTiersForRosterIndex(rosterIndex),
            shrubWood);
        placeVegetationPass(world, builder, rand, chunkX, chunkZ, tier, shrubWood);
        placeRubble(world, builder, rand, chunkX, chunkZ);
        placeSandPass(world, builder, rand, chunkX, chunkZ, tier);
        if (lowOnly) return;
        placeWindStumpPass(world, worldSeed, builder, chunkX, chunkZ, rosterIndex);
        // P26-B4 ⑨：枯木滩趟（末位追加 ⇒ 既有五趟随机流逐位不变，H-3；独立盐 SALT_MARSH_SNAG）
        placeMarshSnagPass(world, worldSeed, builder, chunkX, chunkZ, rosterIndex);
        // P31 I-A：潭前植物加密趟（末位追加 ⇒ 既有六趟随机流逐位不变，H-3；
        // 独立盐 S_SWAMP_GROTTO_FLORA；只消费 GrottoCarver 新公开谓词，零地形成本）
        placeGrottoFloraPass(world, worldSeed, builder, chunkX, chunkZ);
    }

    // ═════════════════════════════ 树趟（P17 S-B2）═════════════════════════════

    /**
     * 树趟（T7 起三段；<b>P19 U6 起三层掷骰由密度场驱动</b>，plan §G）：<b>S3 起最前面追加岛心
     * 巨树段</b>（先落位 ⇒ 同 chunk 后续三段树在各自空气门/整柱门上自然让行）→ 巨树（独立盐
     * chunk 级亮点）→ <b>S4 起旧栖晴晕光点段</b>（{@code ProsperityLumenPlacer.placeLumenPass}
     * 一行委托，独立盐 SALT_LUMEN，共享流零取数——p21 §5 链序「巨树趟（含岛心树）→ 光点趟 →
     * 灌木」）→ 灌木 → 普通。段序固定 ⇒ 同 seed 同坐标逐位一致；岛心巨树、光点与巨树三段各用
     * 独立 Random，普通/灌木的随机流与掷序不受其影响。
     * <p>
     * <b>P19 U6 改造点（只改门，不改流）</b>：三层门的<b>命中概率</b>由"档表 1/N"换成
     * {@link DensityField} 在 chunk 中心的当前密度取值（{@code nextInt(DICE_GATE) < gateOf(密度)}），
     * 修复群系边界整 chunk 硬切（用户 image5「树界过硬」）：跨界 chunk 的树期望按密度场连续过渡。
     * 三条纪律保持：① <b>每 chunk 掷骰次数与盐族纪律不变</b>——巨树仍独立盐 1 骰、灌木 1 骰、
     * 普通 {@code treeRolls} 骰（密度为 0 时跳骰，与改造前"分母 0 不掷"同形，均匀区随机流消耗
     * 逐位同构）；② <b>均匀区期望 == 档表原值逐位</b>——腹地密度即档表行值（DensityField 均匀短路），
     * {@code DICE_GATE}=96000 取全部分母 LCM ⇒ 门概率与 {@code 1/N} 有理数重合；③ <b>密度只驱动
     * 生成概率</b>——干高/冠形/木种仍按主导档 {@code tier} 离散取值（形态不插值，判据友好；
     * <b>v1.20.48 P25 S4</b> 起普通档同档内另有冠半径/冠形/干高的同型三抖动，全部走独立盐
     * {@link #SALT_TREE_FORM}，档间离散纪律与密度门不变，见 {@link #placeTree}）。
     * 混合区里普通档单骰概率 = chunk 级期望密度 ÷ {@code treeRolls}（rolls 数仍按主导档）。
     */
    private static void placeTreePass(World world, long worldSeed, StructureBuilder builder, Random rand,
        BlockSink sink, int chunkX, int chunkZ, VegTier tier, TreeTierSet trees, boolean shrubWood) {
        final int centerX = (chunkX << 4) + 8;
        final int centerZ = (chunkZ << 4) + 8;
        placeIslandTreePass(world, worldSeed, chunkX, chunkZ, sink);
        if (trees.megaForm != MEGA_NONE) {
            final double megaDensity = DensityField.megaDensityAt(worldSeed, centerX, centerZ);
            if (megaDensity > 0.0D) {
                final Random megaRand = new Random(GTSRWorldgenHash.chunkSeed(worldSeed, chunkX, chunkZ) ^ SALT_MEGA);
                if (megaRand.nextInt(DensityField.DICE_GATE) < DensityField.gateOf(megaDensity)
                    // P26-B4 ③ 树线：巨树档按 chunk 中心列预筛（形态学接地归 MegaTreeForms 内部，
                    // 本类唯一可挂点；粒度登记见 TREE_LINE_MIN_Y 注释）
                    && naturalTopAt(world, centerX, centerZ) < TREE_LINE_MIN_Y) {
                    final int wood = pickWood(megaRand, tier);
                    MegaTreeForms.place(
                        world,
                        worldSeed,
                        builder,
                        megaRand,
                        chunkX,
                        chunkZ,
                        trees.megaForm,
                        logOf(wood),
                        leavesOf(wood));
                }
            }
        }
        // S4 光点趟（p21 §5 链序：岛心树+巨树段之后、灌木段之前）：一行委托 + 独立盐，共享 rand 零取数
        ProsperityLumenPlacer.placeLumenPass(world, worldSeed, chunkX, chunkZ, sink);
        final double shrubDensity = DensityField.shrubDensityAt(worldSeed, centerX, centerZ);
        if (shrubDensity > 0.0D && rand.nextInt(DensityField.DICE_GATE) < DensityField.gateOf(shrubDensity)) {
            placeShrubEvent(
                world,
                worldSeed,
                builder,
                rand,
                new Random(GTSRWorldgenHash.chunkSeed(worldSeed, chunkX, chunkZ) ^ SALT_SHRUB_CLUSTER),
                chunkX,
                chunkZ,
                tier);
        }
        // ═══ v1.20.49 P26-B4 ⑫：灌木林域事件补骰（域内事件率 1/2 → ~1/chunk ⇒ 6-12× 成林）═══
        // 独立盐 SALT_SHRUB_WOOD ⇒ 共享 rand 与簇盐流零扰动；域外 chunk 不构造不掷（零成本、
        // 随机流一位不动）。第二次事件同样走 placeShrubEvent（簇参数由 placeShrubCluster 域内分档）。
        if (shrubWood && shrubDensity > 0.0D) {
            final Random woodRand = new Random(GTSRWorldgenHash.chunkSeed(worldSeed, chunkX, chunkZ) ^ SALT_SHRUB_WOOD);
            if (woodRand.nextInt(DensityField.DICE_GATE) < DensityField.gateOf(shrubDensity)) {
                placeShrubEvent(world, worldSeed, builder, rand, woodRand, chunkX, chunkZ, tier);
            }
        }
        if (tier.treeRolls > 0) {
            final double perRoll = DensityField.normalDensityAt(worldSeed, centerX, centerZ) / tier.treeRolls;
            for (int i = 0; i < tier.treeRolls; i++) {
                if (rand.nextInt(DensityField.DICE_GATE) < DensityField.gateOf(perRoll)) {
                    // P25 S4：树序号 i 只喂 formRand 的种子（独立盐），共享 rand 掷序不动
                    placeTree(world, worldSeed, builder, rand, chunkX, chunkZ, tier, i);
                }
            }
        }
    }

    // ═════════════════════════ 岛心巨树趟（v1.20.43 P22-B S3，p21 §4）═════════════════════════

    /**
     * 岛心巨树趟（<b>v1.20.43 P22-B S3 新增</b>，消费 {@link MegaTreeAnchors} 锚点与
     * {@link IslandMegaTree} 形态）：枚举本 chunk 的派生窗（{@code MegaTreeAnchors.windowChunks}
     * 派生 × 同窗——窗宽由 MTA 按冠半径派生、不写死数；现档 CANOPY_RADIUS=160 ⇒ 41×41）内相交的全部活湖锚点，逐锚点以<b>锚点槽</b>派生
     * 独立 {@code Random(chunkSeed(worldSeed, ax>>4, az>>4) ^ }{@link #SALT_ISLAND_TREE}{@code )}
     * 重放同一棵树，写入经 {@link ChunkSliceSink}——非本 chunk 的格静默吸收（owns 单射，先例
     * {@code RuinedMachinePlacer.renderForeignSpans}），邻 chunk 在自己的趟里枚举到<b>同一锚点</b>
     * 重放<b>同一棵</b>树、只写自己那片 ⇒ 跨 chunk 无缝。
     * <p>
     * <b>流纪律（H-3 同款）</b>：本段只消费锚点槽 rand，<b>共享 {@code rand} 一个数都不取</b>
     * ⇒ 既有三段（巨树/灌木/普通）与后三趟（植被/碎石/沙砾）的取数序逐位不变。
     * <b>共享 sink 不重复计账</b>：本段从 {@code decorate} 的原始 {@code sink} 另套切片层，
     * 不动 {@code builder}（builder 仍只服务既有三段）。
     * <p>
     * <b>树干穿水口径（已核实）</b>：水回填（河→湖→微池→sanzu）在
     * {@code ChunkProviderProsperityRuins.onPopulate}（:258-265），装饰经
     * {@code GameRegistry.generateWorld} 在<b>其后</b>驱动（onPopulate 注释链序原文）⇒ 装饰时
     * 湖水已在世界里，树干/枝为<b>无条件写</b>，≤{@code SEA_LEVEL}−1 的穿水段由木取代水
     * （p21 A3 口径），叶仍走 {@code placeLeafIfAir} 不覆写水体。
     * <p>
     * <b>public = 离线判据重放口</b>（{@code tools/dim1/MegaTreeCheck} D 组派生整窗并集对拍；
     * 生产侧唯一调用者是本类 {@code placeTreePass}，先例 {@code RuinedMachinePlacer.spanReadyAt}）。
     */
    /** Pure replay of the first tree draw, shared by generation and unloaded encounter guidance. */
    public static int islandTreeHeightAt(long worldSeed, int ax, int az) {
        final Random heightRand = new Random(
            GTSRWorldgenHash.chunkSeed(worldSeed, ax >> 4, az >> 4) ^ SALT_ISLAND_TREE);
        return IslandMegaTree.TRUNK_HEIGHT_MIN + heightRand.nextInt(IslandMegaTree.TRUNK_HEIGHT_SPAN);
    }

    public static void placeIslandTreePass(World world, long worldSeed, int chunkX, int chunkZ, BlockSink sink) {
        if (sink == null) {
            return;
        }
        final double[][] anchors = new double[MegaTreeAnchors.ENUM_CAP][MegaTreeAnchors.ANCHOR_OUT_LEN];
        final int n = MegaTreeAnchors
            .enumerateAnchors(worldSeed, chunkX, chunkZ, MegaTreeAnchors.CANOPY_RADIUS, anchors);
        if (n == 0) {
            return;
        }
        final StructureBuilder slice = new StructureBuilder(new ChunkSliceSink(sink, chunkX, chunkZ));
        for (int i = 0; i < n; i++) {
            final int ax = (int) anchors[i][0];
            final int az = (int) anchors[i][1];
            final int y0 = (int) anchors[i][4];
            // P26-B4 ③ 树线（形式同挂：岛面锚 y0=72 恒 < 100 ⇒ 永不触发，保 placeTree 单一约定）
            if (y0 >= TREE_LINE_MIN_Y) {
                continue;
            }
            final Random treeRand = new Random(
                GTSRWorldgenHash.chunkSeed(worldSeed, ax >> 4, az >> 4) ^ SALT_ISLAND_TREE);
            if (IslandMegaTree.placeInto(world, slice, treeRand, ax, az, y0)) {
                final int trunkHeight = islandTreeHeightAt(worldSeed, ax, az);
                com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure
                    .initializeChunk(world, ax, az, y0, trunkHeight, chunkX, chunkZ);
            }
        }
    }

    /**
     * 一次<b>灌木事件</b>（v1.20.41 P20 S6 需求 6「锈蚀草原……灌木群」的落点）：先按改造前的口径掷
     * <b>主株</b>位（共享 {@code rand}，取数序逐位不变），再按 {@link TerrainVariants#shrubClusterAt}
     * 的软门决定"这一株是散点还是一簇"：
     * <ul>
     * <li><b>带外</b>（门值 &lt; 0.5，实测占 roster 0 的 85.76% 列）：主株以 0.4 的概率整株不落
     * ⇒ 带外密度 ×0.6（P20 §5 S6 的字面值直译）；</li>
     * <li><b>带内</b>（门值 ≥ 0.5，实测 14.24% 列）：主株 + {@code 3 + nextInt(2)} 株附加
     * ⇒ 一簇 <b>4..5 株</b>，即需求 6 的"灌木群"。</li>
     * </ul>
     * <b>净期望乘子 = 0.1424 × 4.5 + 0.8576 × 0.6 ≈ 1.155</b>（两次实测门值见
     * {@code plan/tmp/p20-s6/probe-TVonly.out}）——正落在 §6.1 R4-② 为"成簇"定的带中心 ×1.15 上，
     * 亦即带内 / 带外两条系数<b>不是</b>照抄 §5 的 ×2 / ×0.6：把该组字面系数与本片的实测带内占比
     * 14.24% 相乘得到的是 2×0.1424 + 0.6×0.8576 = <b>0.799</b>，反而<b>掉破</b> R4-② 的下界
     * ×0.90（那是"带内占比 ≈39%"这一先验下的算式，实测不成立）⇒ 按 §6.1 的纪律"回到常量域重解"，
     * 带外一支保留字面 0.6、带内一支由 4..5 株的簇承担。
     * <p>
     * <b>流纪律</b>：带外抑制骰与附加株的位置/形态骰全部走 {@code clusterRand}（独立盐
     * {@link #SALT_SHRUB_CLUSTER}）；主株的 {@code pickWood} / 干高骰仍是原位置上的共享 {@code rand}
     * 取数 ⇒ 后三趟（植被 / 碎石 / 沙砾）的随机流与改造前<b>逐位相同</b>（H-3）。
     */
    private static void placeShrubEvent(World world, long worldSeed, StructureBuilder builder, Random rand,
        Random clusterRand, int chunkX, int chunkZ, VegTier tier) {
        final int x = (chunkX << 4) + SHRUB_RADIUS + rand.nextInt(16 - 2 * SHRUB_RADIUS);
        final int z = (chunkZ << 4) + SHRUB_RADIUS + rand.nextInt(16 - 2 * SHRUB_RADIUS);
        final int surfaceY = naturalTopAt(world, x, z);
        if (surfaceY < 0) {
            return;
        }
        final double gate = TerrainVariants.shrubClusterAt(worldSeed, x, z);
        if (gate < SHRUB_CLUSTER_GATE_MIN) {
            if (clusterRand.nextInt(SHRUB_CLUSTER_SKIP_DENOM) < SHRUB_CLUSTER_SKIP_HITS) {
                return;
            }
            placeShrubAt(world, worldSeed, builder, rand, x, z, surfaceY, tier);
            return;
        }
        placeShrubAt(world, worldSeed, builder, rand, x, z, surfaceY, tier);
        placeShrubCluster(world, worldSeed, builder, clusterRand, chunkX, chunkZ, x, z, tier);
    }

    /**
     * 簇的附加株：在主株的 {@code 3..4} 格切比雪夫<b>环带</b>内随机取点（{@link #SHRUB_CLUSTER_RING_INNER}
     * / {@link #SHRUB_CLUSTER_RING_OUTER}，环带理由见那两个常量的注释），每株自带接地门与整柱空气门——
     * 不满足即少一株，<b>不</b>回退到别处（保证"一丛"是真实的小片灌木，而不是满图散点被强行凑数）。
     * <p>
     * 水平界：主株 ∈ {@code [base+2, base+13]}，附加株同样被约束在 {@code [base+2, base+13]} 内
     * （{@link #SHRUB_RADIUS} 内收 ⇒ 单株 r2 叶盘最远落到 {@code [base, base+15]}）⇒
     * {@code ChunkClampedSink} 零越界丢弃（判据侧 {@code sinkCrossChunkDrops == 0} 那条不许红；
     * S6 第一版用 ±2 偏移时该读数 = 316，正是被这条抓出来的）。
     */
    private static void placeShrubCluster(World world, long worldSeed, StructureBuilder builder, Random clusterRand,
        int chunkX, int chunkZ, int centerX, int centerZ, VegTier tier) {
        // ═════ v1.20.41 P20 S8：簇的附加株只在"本列灌木档满强度"处生成（界带不放大借用来的档）═════
        // worldSeed / centerX / centerZ 三个入参由本门引入。
        //
        // 灌木趟的落点门是 DensityField.shrubDensityAt(chunk 中心) > 0（P19 §G 的界带渐变，身份无关），
        // 所以荒漠界带本来就会按借来的密度漏进少量灌木——那是 §G 明许的额度，判据侧由
        // BAND_TREES[荒漠] = {0, 20/609} 单独钉住。但 S6 需求 6 的"成簇"是**形态**乘子、不是**密度**
        // 乘子：原先每一次灌木事件都满额发 3..4 株附加，于是界带上的每一次漏入都被放大 4.5 倍——
        // 荒漠档表写着"三档全 0（无木本）"，却在界带上拿到了草原级的冠量。
        //
        // 实测（逐区/逐列归因见 plan/tmp/p20-s8/，默认臂 4/2/16/120）：荒漠新增的 5 个桩位全部落在
        // 既有主株的 3..4 格切比雪夫环内（正是 SHRUB_CLUSTER_RING_* 的字面签名），株数 8→12、
        // 叶 199→279（×1.40）；而 SHRUB_CLUSTER_SKIP_DENOM 处按 §6.1 R4-② 设计并验收的净乘子只有
        // ×1.155 ⇒ 需求 6 的机制在自己的作用域外越出了它的设计额度，把 M 组"荒漠叶/chunk ≤ 0.38"
        // 顶穿到 0.458128。三条候选缺陷假设（杂树上中心岛 / 湖床误判干地 / submergedAt 门合并）已由
        // 列级证据否证：修前 12 个桩位、修后 6 个桩位全部站在 BlockProsperityNaturalTop 合法干地上，
        // S6 T0 里两株 gtop=72（SEA+4 岛面）的杂树反而已被 S5b/c/d 的岛柱改造消掉。
        //
        // 本门是需求 6 的**作用域收敛**、不是新增强度：只有本列灌木档读数等于满档强度（= 该身份的
        // 灌木档真的在场，而不是被界带按比例借来的）才发附加株。草原/森林/沼泽（1/2）的内部与彼此
        // 相接处读数恒为满档 ⇒ 照旧成簇；荒漠界带与遗忘之川（1/4，S6 之前本来就没有簇）回到单株散点。
        //
        // 修前后读数（判据带一字未动）：荒漠叶/chunk 0.458128 → 0.249589（带 [0.0, 0.38] 转绿）；
        // 草原 meanNeighbor 1.5636 → 1.5278（带 [1.2, 6.5] 仍绿）、草原灌木/chunk 0.4966 → 0.4876
        // （带 [0.437765, 0.705287] 仍绿）⇒ 需求 6 的草原语义未被侵蚀；ORDER 森/原 2.3919 → 2.4166
        // （§6 已登记的本版不动带项，方向是变好）。
        //
        // 流纪律：本门在 clusterRand 取数之前返回，而 clusterRand 是按 chunk 派生的独立盐流
        // （SALT_SHRUB_CLUSTER），不与共享 rand 的取数耦合 ⇒ 主株与植被/碎石/沙砾各趟的随机流逐位
        // 不变（H-3）。
        if (DensityField.shrubDensityAt(worldSeed, centerX, centerZ) + 1.0E-9 < shrubTierFullStrength()) {
            return;
        }
        // ═══ v1.20.49 P26-B4 ⑫：灌木林域分档（域内 附加株 8..14 + 环带外沿 8；域外旧档 3..4 + 4）═══
        // 域外三值与旧常量逐字相同 ⇒ 非灌木林 chunk 的簇行为逐位不变；域内一丛 9-15 株、
        // 丛跨度 ~17 格 = "成林"量级。流纪律不变（全部骰走 clusterRand）。
        final boolean woodland = TerrainVariants.shrubWoodlandAt(worldSeed, centerX, centerZ)
            >= SHRUB_WOODLAND_GATE_MIN;
        final int extraMin = woodland ? SHRUB_WOODLAND_EXTRA_MIN : SHRUB_CLUSTER_EXTRA_MIN;
        final int extraSpan = woodland ? SHRUB_WOODLAND_EXTRA_SPAN : SHRUB_CLUSTER_EXTRA_SPAN;
        final int ringOuter = woodland ? SHRUB_WOODLAND_RING_OUTER : SHRUB_CLUSTER_RING_OUTER;
        final int extra = extraMin + clusterRand.nextInt(extraSpan);
        final int baseX = chunkX << 4;
        final int baseZ = chunkZ << 4;
        final int innerX = baseX + SHRUB_RADIUS;
        final int outerX = baseX + 15 - SHRUB_RADIUS;
        final int innerZ = baseZ + SHRUB_RADIUS;
        final int outerZ = baseZ + 15 - SHRUB_RADIUS;
        int placed = 0;
        for (int attempt = 0; placed < extra && attempt < extra * SHRUB_CLUSTER_ATTEMPT_MULT; attempt++) {
            final int ox = clusterRand.nextInt(2 * ringOuter + 1) - ringOuter;
            final int oz = clusterRand.nextInt(2 * ringOuter + 1) - ringOuter;
            final int cheb = Math.max(Math.abs(ox), Math.abs(oz));
            if (cheb < SHRUB_CLUSTER_RING_INNER || cheb > ringOuter) {
                continue;
            }
            final int x = centerX + ox;
            final int z = centerZ + oz;
            if (x < innerX || x > outerX || z < innerZ || z > outerZ) {
                continue;
            }
            final int surfaceY = naturalTopAt(world, x, z);
            if (surfaceY < 0) {
                continue;
            }
            placeShrubAt(world, worldSeed, builder, clusterRand, x, z, surfaceY, tier);
            placed++;
        }
    }

    /**
     * 单株灌木（T7 灌木档的形态本体，Highlands WorldGenHighlandsShrub 形态参数化）：单干 1-2 节 +
     * 干顶两叶盘（r2 缺角盘 + r1 小盘）。整柱空气门与普通树同款（占用即整株跳过）；干位按叶盘半径
     * {@link #SHRUB_RADIUS} 内收。
     * <p>
     * <b>v1.20.41 P20 S6</b>：本方法是原 {@code placeShrub} 的<b>取位段被上收到
     * {@link #placeShrubEvent}</b> 之后剩下的形态体，形态/空气门/取数对象逐字未动（唯一变化是
     * "用哪个 {@code Random}"：主株传共享流、簇内附加株传独立流，见 {@link #placeShrubEvent}）。
     * <p>
     * <b>枯竭河床 bail（v1.20.48 P25 D6，S3 移交）</b>：方法体首行一行
     * {@link GTSRVoronoiRiverField#isDryRiverColumn} 门——枯竭河床群系禁树禁灌木（与
     * {@link #placeTree} 的树位门同位同口径）。
     */
    private static void placeShrubAt(World world, long worldSeed, StructureBuilder builder, Random rand, int x, int z,
        int surfaceY, VegTier tier) {
        if (GTSRVoronoiRiverField.isDryRiverColumn(worldSeed, x, z)) {
            return; // 枯竭河床群系禁灌木（P25 D6，S3 移交；与 placeTree 同位）
        }
        final int wood = pickWood(rand, tier);
        final int trunkHeight = 1 + rand.nextInt(2);
        for (int i = 1; i <= trunkHeight; i++) {
            if (!world.isAirBlock(x, surfaceY + i, z)) {
                return;
            }
        }
        final Block log = logOf(wood);
        final Block leaves = leavesOf(wood);
        final int topY = surfaceY + trunkHeight;
        placeLeafDisc(builder, world, x, topY, z, 2, leaves);
        placeLeafDisc(builder, world, x, topY + 1, z, 1, leaves);
        for (int i = 1; i <= trunkHeight; i++) {
            builder.setBlock(x, surfaceY + i, z, log, 0, BlockSink.FLAG_POPULATE);
        }
    }

    /** 木种主/次档的按株选取（次档关闭 ⇒ 不掷，恒主档）。 */
    private static int pickWood(Random rand, VegTier tier) {
        if (tier.woodSecondary == WOOD_NONE || tier.woodMixDenom <= 0) {
            return tier.woodPrimary;
        }
        return rand.nextInt(tier.woodMixDenom) == 0 ? tier.woodSecondary : tier.woodPrimary;
    }

    // ══════════════ v1.20.48 P25 S4：普通树同型三抖动（冠半径 ±1 / 冠形三变体 / 干高带宽）══════════════

    /** 冠半径抖动分母（{@code formRand.nextInt(3) - 1} ⇒ −1/0/+1 各 1/3）。 */
    private static final int CANOPY_RADIUS_JITTER_DENOM = 3;

    /**
     * 干高带宽抖动的<b>升档阈</b>：{@code trunkSpan ≥ 6} 的档（现仅齿轮森林 6）抖幅 ±2，其余档 ±1 ——
     * 读的是<b>档值</b>不是身份（本类零身份等值判断的纪律不变）。抖后干高 = 原带对称平移 ≤2 格
     * （均值不动），最大值 +2 ⇒ BAND_TRUNK_MEAN/MAX 的重钉量级不超 ±2（重钉归批 2）。抖后最小
     * 可达干高 = 各档 {@code trunkMin − 1} ≥ 3（四群系 trunkMin 最小 4）⇒ 永不落进 P17
     * "≤2 竖段计入灌木"的计数口径（DEFAULT_TIER 的 trunkMin=3 属身份不可得的降级档，生产取不到）。
     */
    private static final int TRUNK_JITTER_WIDE_SPAN = 6;

    /** 冠形变体码（P25 S4 三抖动之一）：平顶 = 现有盘形骨架逐字保留（= 抖动前形态）。 */
    private static final int CANOPY_FORM_FLAT = 0;
    /** 冠形变体码：尖顶 = 现有冠<b>之上</b>加十字层 + 单格收尖（只动叶块写入形状，不动干高与株数）。 */
    private static final int CANOPY_FORM_SPIRE = 1;
    /** 冠形变体码：疏叶 = 冠层叶盘/十字逐格按 formRand 1/3 跳写（≈33.3% 留空，落在 25-35% 带内）。 */
    private static final int CANOPY_FORM_SPARSE = 2;
    /** 冠形选型分母（{@code formRand.nextInt(3)} ⇒ 三变体等概率；四木种 × 三变体全可达）。 */
    private static final int CANOPY_FORM_DENOM = 3;
    /**
     * 疏叶跳写分母（{@code formRand.nextInt(3) != 0} 才写）。沼泽伞骨 30% 垂格（canopyFor MARSH 臂的
     * 共享 {@code rand} 骰）与四角/伞骨垂枝写入<b>不进</b>疏叶门——那些是 P17 钉过的既有形态面。
     */
    private static final int CANOPY_SPARSE_SKIP_DENOM = 3;

    /**
     * 单棵树：干位按<b>抖动后</b>冠半径内收（{@code radius .. 15-radius} ⇒ 冠层零跨 chunk——类注释
     * 跨界协议的论证改用抖动后半径重述，仍然成立），整柱干空气门，占用即整树跳过；
     * 干高 = {@code trunkMin + nextInt(trunkSpan) + 带宽抖动}。造型 = 木种决定冠形
     * （{@link #canopyFor}）+ 抖动后冠半径 ⇒ 四群系四副骨架。
     * <p>
     * <b>v1.20.48 P25 S4</b>：① <b>枯竭河床 bail</b>（S3 移交，P25 D6）：掷出树位后一行
     * {@link GTSRVoronoiRiverField#isDryRiverColumn} 门——枯竭河床群系禁树禁灌木；② <b>同型三抖动</b>
     * （冠半径 ±1 / 冠形三变体 / 干高带宽 ±1~2）全部只消费独立盐 {@link #SALT_TREE_FORM} 的
     * formRand（树序号入参 = placeTreePass 普通段的掷骰下标，同 seed 同 chunk 同序 ⇒ 同树逐位一致），
     * 共享 {@code rand} 的取数点位与顺序一字不动（H-3）。
     */
    private static void placeTree(World world, long worldSeed, StructureBuilder builder, Random rand, int chunkX,
        int chunkZ, VegTier tier, int treeOrdinal) {
        final int radius = Math.max(1, tier.canopyRadius);
        final Random formRand = new Random(
            GTSRWorldgenHash.chunkSeed(worldSeed, chunkX, chunkZ) ^ SALT_TREE_FORM ^ treeOrdinal);
        final int canopyRadius = Math.max(1, radius + formRand.nextInt(CANOPY_RADIUS_JITTER_DENOM) - 1);
        final int x = (chunkX << 4) + canopyRadius + rand.nextInt(16 - 2 * canopyRadius);
        final int z = (chunkZ << 4) + canopyRadius + rand.nextInt(16 - 2 * canopyRadius);
        if (GTSRVoronoiRiverField.isDryRiverColumn(worldSeed, x, z)) {
            return; // 枯竭河床群系禁树（P25 D6，S3 移交；与 placeShrubAt 同位）
        }
        final int surfaceY = naturalTopAt(world, x, z);
        if (surfaceY < 0) {
            return;
        }
        if (surfaceY >= TREE_LINE_MIN_Y) {
            return; // P26-B4 ③ 树线：脊上森林不上树（≥100 裸岩带）
        }
        final int wood = pickWood(rand, tier);
        final int canopyForm = formRand.nextInt(CANOPY_FORM_DENOM);
        final int trunkJitterSpan = tier.trunkSpan >= TRUNK_JITTER_WIDE_SPAN ? 2 : 1;
        final int trunkJitter = formRand.nextInt(2 * trunkJitterSpan + 1) - trunkJitterSpan;
        final int trunkHeight = Math.max(1, tier.trunkMin + rand.nextInt(Math.max(1, tier.trunkSpan)) + trunkJitter);
        for (int i = 1; i <= trunkHeight; i++) {
            if (!world.isAirBlock(x, surfaceY + i, z)) {
                return; // 让行纪律：整树跳过，不切结构
            }
        }
        final Block log = logOf(wood);
        final Block leaves = leavesOf(wood);
        final int topY = surfaceY + trunkHeight;
        canopyFor(wood, builder, world, x, topY, z, canopyRadius, rand, leaves, canopyForm, formRand);
        // 干（冠层之后写，干格冠层让行已由 isAirBlock 保证，重写干位无副作用但按惯例后置）
        for (int i = 1; i <= trunkHeight; i++) {
            builder.setBlock(x, surfaceY + i, z, log, 0, BlockSink.FLAG_POPULATE);
        }
    }

    /**
     * 树形（P17 S-B2 "种类样式多一点"的落点）：一副冠形绑一个木种，r = 该档冠层半径（<b>P25 S4 起
     * = 抖动后半径</b>，由 {@link #placeTree} 传入）。
     * 全部格点相对干顶的偏移都 ≤ r，水平不越 chunk（干位已按抖动后半径内收），垂直由
     * {@code MAX_SURFACE_Y} 与 ChunkClampedSink 的 y 域门兜底。
     * <ul>
     * <li>{@link #WOOD_RUST} 穹顶冠：干顶两层 (2r+1) 缺角 + 顶 3×3 + 十字（= 改前形，r=2 时逐字同）；</li>
     * <li>{@link #WOOD_COPPER} 层叠塔冠：自上而下半径 1→r 的四层盘（针叶感，高干才压得住）；</li>
     * <li>{@link #WOOD_BRASS} 广展穹冠：干顶三层 (2r+1)/(2r+1)/(2r-1) + 顶十字 + 四角垂枝；</li>
     * <li>{@link #WOOD_MARSH} 平展伞冠：单层大平顶 + 顶小盘 + 四边下垂侧枝（沼泽"撑开的伞"）。</li>
     * </ul>
     * <b>v1.20.48 P25 S4 冠形三变体</b>（每木种内按 {@code formRand.nextInt(3)} 独立选型，四木种
     * × 三变体全可达 ⇒ 每木种至少 2 冠形；变体只动叶块写入形状，不动干高概率与株数）：
     * {@link #CANOPY_FORM_FLAT} 平顶 = 上表骨架逐字保留；{@link #CANOPY_FORM_SPIRE} 尖顶 = 骨架
     * "现有顶"之上统一再抬两层（十字层 + 单格收尖）；{@link #CANOPY_FORM_SPARSE} 疏叶 = 骨架的
     * 叶盘/十字经 {@link #canopyLeafDisc}/{@link #canopyCrossTop} 逐格 1/3 跳写（沼泽伞骨 30% 垂格
     * 的共享 {@code rand} 骰与四角/伞骨垂枝写入<b>不进</b>疏叶门，保留不动）。
     */
    private static void canopyFor(int wood, StructureBuilder builder, World world, int x, int topY, int z, int r,
        Random rand, Block leaves, int canopyForm, Random formRand) {
        switch (wood) {
            case WOOD_COPPER: {
                // 塔冠：topY..topY-3（自上而下 1,1,2,r），顶一格收尖
                canopyLeafDisc(builder, world, x, topY + 1, z, 0, leaves, canopyForm, formRand);
                canopyLeafDisc(builder, world, x, topY, z, 1, leaves, canopyForm, formRand);
                canopyLeafDisc(builder, world, x, topY - 1, z, 1, leaves, canopyForm, formRand);
                canopyLeafDisc(builder, world, x, topY - 2, z, 2, leaves, canopyForm, formRand);
                canopyLeafDisc(builder, world, x, topY - 3, z, Math.max(2, r), leaves, canopyForm, formRand);
                if (canopyForm == CANOPY_FORM_SPIRE) {
                    // 尖顶：塔顶之上十字层 + 单格收尖（只动叶块）
                    placeCrossTop(builder, world, x, topY + 2, z, leaves);
                    placeLeafIfAir(builder, world, x, topY + 3, z, leaves);
                }
                return;
            }
            case WOOD_BRASS: {
                canopyLeafDisc(builder, world, x, topY + 2, z, 1, leaves, canopyForm, formRand);
                canopyLeafDisc(builder, world, x, topY + 1, z, Math.max(1, r - 1), leaves, canopyForm, formRand);
                canopyLeafDisc(builder, world, x, topY, z, r, leaves, canopyForm, formRand);
                canopyLeafDisc(builder, world, x, topY - 1, z, r, leaves, canopyForm, formRand);
                // 四角垂枝（对角各 1 格，跨度仍在 r 内；不进疏叶门——垂枝是 P17 既有形态面）
                for (int d = -1; d <= 1; d += 2) {
                    for (int e = -1; e <= 1; e += 2) {
                        placeLeafIfAir(builder, world, x + d * r, topY - 2, z + e * r, leaves);
                    }
                }
                canopyCrossTop(builder, world, x, topY + 3, z, leaves, canopyForm, formRand);
                if (canopyForm == CANOPY_FORM_SPIRE) {
                    // 尖顶：现有顶（十字层）之上再抬两层（十字 + 单格收尖，只动叶块）
                    placeCrossTop(builder, world, x, topY + 4, z, leaves);
                    placeLeafIfAir(builder, world, x, topY + 5, z, leaves);
                }
                return;
            }
            case WOOD_MARSH: {
                canopyLeafDisc(builder, world, x, topY + 1, z, 1, leaves, canopyForm, formRand);
                canopyLeafDisc(builder, world, x, topY, z, r, leaves, canopyForm, formRand);
                // 伞骨下垂：四正边各 1-2 格（30% 概率多挂一格）
                for (int d = -1; d <= 1; d += 2) {
                    for (int e = -1; e <= 1; e += 2) {
                        placeLeafIfAir(builder, world, x + d * r, topY - 1, z + e * (r - 1), leaves);
                        if (rand.nextInt(3) == 0) {
                            placeLeafIfAir(builder, world, x + d * r, topY - 2, z + e * (r - 1), leaves);
                        }
                    }
                }
                if (canopyForm == CANOPY_FORM_SPIRE) {
                    // 尖顶：伞面小盘之上十字 + 单格收尖（只动叶块；伞骨垂格与 30% 骰不动）
                    placeCrossTop(builder, world, x, topY + 2, z, leaves);
                    placeLeafIfAir(builder, world, x, topY + 3, z, leaves);
                }
                return;
            }
            default: {
                // 穹顶冠（= 改前骨架，r=2 时格集合逐字相同）
                for (int dy = -1; dy <= 0; dy++) {
                    canopyLeafDisc(builder, world, x, topY + dy, z, r, leaves, canopyForm, formRand);
                }
                canopyLeafDisc(builder, world, x, topY + 1, z, Math.max(1, r - 1), leaves, canopyForm, formRand);
                canopyCrossTop(builder, world, x, topY + 2, z, leaves, canopyForm, formRand);
                if (canopyForm == CANOPY_FORM_SPIRE) {
                    // 尖顶：穹顶十字之上再抬两层（十字 + 单格收尖，只动叶块）
                    placeCrossTop(builder, world, x, topY + 3, z, leaves);
                    placeLeafIfAir(builder, world, x, topY + 4, z, leaves);
                }
                return;
            }
        }
    }

    /**
     * 一层冠：以干为心、半径 rr 的方盘，去掉 |dx|==rr 且 |dz|==rr 的四角（rr==0 ⇒ 单格）。
     * 包内可见：{@link MegaTreeForms} 冠层盘共用（同一缺角剪形）。
     */
    static void placeLeafDisc(StructureBuilder builder, World world, int x, int y, int z, int rr, Block leaves) {
        if (rr <= 0) {
            placeLeafIfAir(builder, world, x, y, z, leaves);
            return;
        }
        for (int dx = -rr; dx <= rr; dx++) {
            for (int dz = -rr; dz <= rr; dz++) {
                if (Math.abs(dx) == rr && Math.abs(dz) == rr) {
                    continue; // 缺角（改前同款剪形）
                }
                placeLeafIfAir(builder, world, x + dx, y, z + dz, leaves);
            }
        }
    }

    /** 顶层十字（中心 + 四正各一格）。包内可见：{@link MegaTreeForms} 冠顶共用。 */
    static void placeCrossTop(StructureBuilder builder, World world, int x, int y, int z, Block leaves) {
        placeLeafIfAir(builder, world, x, y, z, leaves);
        placeLeafIfAir(builder, world, x + 1, y, z, leaves);
        placeLeafIfAir(builder, world, x - 1, y, z, leaves);
        placeLeafIfAir(builder, world, x, y, z + 1, leaves);
        placeLeafIfAir(builder, world, x, y, z - 1, leaves);
    }

    /**
     * 冠形变体的叶盘消费面（v1.20.48 P25 S4 疏叶臂）：SPARSE 变体把 {@link #placeLeafDisc} 的格点
     * 遍历换成逐格 {@code formRand} 1/3 跳写，其余变体（FLAT/SPIRE 的骨架盘）逐字转发。缺角剪形
     * 与 {@code rr<=0} 单格退化均与 {@link #placeLeafDisc} 同款；跳写骰只消费树位 formRand
     * （独立盐 {@link #SALT_TREE_FORM}），不碰共享 rand，也不改 {@link MegaTreeForms} 共用的包内口。
     * 遍历顺序（外圈向内、先行后列）固定 ⇒ 同树跳点集逐位一致。
     */
    private static void canopyLeafDisc(StructureBuilder builder, World world, int x, int y, int z, int rr, Block leaves,
        int canopyForm, Random formRand) {
        if (canopyForm != CANOPY_FORM_SPARSE) {
            placeLeafDisc(builder, world, x, y, z, rr, leaves);
            return;
        }
        if (rr <= 0) {
            canopyLeafIfAir(builder, world, x, y, z, leaves, formRand);
            return;
        }
        for (int dx = -rr; dx <= rr; dx++) {
            for (int dz = -rr; dz <= rr; dz++) {
                if (Math.abs(dx) == rr && Math.abs(dz) == rr) {
                    continue; // 缺角（placeLeafDisc 同款剪形）
                }
                canopyLeafIfAir(builder, world, x + dx, y, z + dz, leaves, formRand);
            }
        }
    }

    /** 十字层的疏叶消费面（同 {@link #canopyLeafDisc}：五格各自独立 1/3 跳写，非 SPARSE 逐字转发）。 */
    private static void canopyCrossTop(StructureBuilder builder, World world, int x, int y, int z, Block leaves,
        int canopyForm, Random formRand) {
        if (canopyForm != CANOPY_FORM_SPARSE) {
            placeCrossTop(builder, world, x, y, z, leaves);
            return;
        }
        canopyLeafIfAir(builder, world, x, y, z, leaves, formRand);
        canopyLeafIfAir(builder, world, x + 1, y, z, leaves, formRand);
        canopyLeafIfAir(builder, world, x - 1, y, z, leaves, formRand);
        canopyLeafIfAir(builder, world, x, y, z + 1, leaves, formRand);
        canopyLeafIfAir(builder, world, x, y, z - 1, leaves, formRand);
    }

    /** 疏叶单格门：{@code formRand.nextInt(3) != 0} 才写（⇒ 1/3 留空，25-35% 带内的整数实现）。 */
    private static void canopyLeafIfAir(StructureBuilder builder, World world, int x, int y, int z, Block leaves,
        Random formRand) {
        if (formRand.nextInt(CANOPY_SPARSE_SKIP_DENOM) != 0) {
            placeLeafIfAir(builder, world, x, y, z, leaves);
        }
    }

    // ═════════════════════════════ 植被趟（花 + 草）═════════════════════════════

    /**
     * 植被趟（P17 S-B2 新增，改前"花的设施数 = 0"）：花 {@code tier.flowerRolls} 次 +
     * 草 {@code tier.grassRolls} 次；可落地面一律走 {@link #tuftForGround} 的"返回非空"判定
     * （= 四群系自然 top，比框架门更窄 ⇒ 城内冻结板面上不长花草，改前纪律不变）。
     * 草位上旧草（干燥系/湿生系二分）与新草（该档种）各半 ⇒ 六个草丛/花方块全员有真实消费者。
     */
    private static void placeVegetationPass(World world, StructureBuilder builder, Random rand, int chunkX, int chunkZ,
        VegTier tier, boolean shrubWood) {
        final Block flower = flowerOf(tier.flowerKind);
        for (int i = 0; flower != null && i < tier.flowerRolls; i++) {
            placeCrossPlant(builder, world, rand, chunkX, chunkZ, flower, null);
        }
        final Block newTuft = tuftOf(tier.grassKind);
        // P26-B4 ⑫：灌木林域内草趟加密（6 → 9；域外 rolls 与档表逐字相同 ⇒ 随机流一位不动）
        final int grassRolls = shrubWood ? tier.grassRolls + SHRUB_WOODLAND_GRASS_EXTRA : tier.grassRolls;
        for (int i = 0; i < grassRolls; i++) {
            // newTuft 为 null（离线未装配）时 placeCrossPlant 内部自动退化为旧草，不掷空方块
            placeCrossPlant(builder, world, rand, chunkX, chunkZ, null, newTuft);
        }
    }

    /**
     * 单格十字植被落点（花 = {@code flower} 非空；草 = {@code flower==null} 且在 {@code newTuft} 位上
     * 以 1/{@value #LEGACY_TUFT_CHANCE_DENOM} 概率回退旧草选择器）。
     */
    private static void placeCrossPlant(StructureBuilder builder, World world, Random rand, int chunkX, int chunkZ,
        Block flower, Block newTuft) {
        final int x = (chunkX << 4) + rand.nextInt(16);
        final int z = (chunkZ << 4) + rand.nextInt(16);
        final int surfaceY = findSurfaceY(world, x, z);
        if (surfaceY <= 0 || surfaceY > MAX_SURFACE_Y) {
            return;
        }
        final Block legacy = tuftForGround(world.getBlock(x, surfaceY, z));
        if (legacy == null || !world.isAirBlock(x, surfaceY + 1, z)) {
            return;
        }
        final Block plant = flower != null ? flower : (rand.nextInt(LEGACY_TUFT_CHANCE_DENOM) == 0 ? legacy : newTuft);
        if (plant == null) {
            return;
        }
        builder.setBlock(x, surfaceY + 1, z, plant, 0, BlockSink.FLAG_POPULATE);
    }

    /**
     * 草丛二分映射（plan §12 修订 5 双草丛实例的群系分配）：锈草丛 = 草原/荒漠（干燥系），
     * 铜绿草丛 = 森林/沼泽（湿生系）；非自然区 top 返回 null（城内/残骸上不长）。
     * <p>
     * <b>P17 S-B2 的两条纪律</b>：方法体一字未动（{@code SurfaceGateUnifyCheck} 钉它恰 4 处 top 成员比较、
     * H4 钉它四员映射）；本方法的<b>返回值</b>在新植被趟里只当"这格地面有没有群系身份"的谓词用，
     * 新花/新草的<b>种类</b>改由名册档表决定 —— 即"分流走身份，不走地表方块比选"。
     */
    private static Block tuftForGround(Block ground) {
        if (ground == BlocksGTSR.prosperitySteppeTop || ground == BlocksGTSR.prosperityWastesTop) {
            return BlocksGTSR.prosperityTuftRust;
        }
        if (ground == BlocksGTSR.prosperityForestTop || ground == BlocksGTSR.prosperitySwampTop) {
            return BlocksGTSR.prosperityTuftCopper;
        }
        return null;
    }

    // ═════════════════════════════ 码 → 方块（惰性解析）═════════════════════════════
    // 一律"用时取字段"，不得在静态字段里缓存 BlocksGTSR 引用：BlocksGTSR 的赋值发生在
    // loader/BlockLoader 的注册段，早于它就绪的静态初始化会把 null 冻进档表（S-B1 同名册的离线装配
    // 也按此口径）。花/草/沙/树四类共 13 个方块在此单一出处，档表只存码不存引用。

    /** 木种码 → 树干方块（未知码按 {@link #WOOD_RUST} 处理，与 {@link #tierForRosterIndex} 同一降级方向）。 */
    public static Block logOf(int wood) {
        switch (wood) {
            case WOOD_COPPER: {
                return BlocksGTSR.prosperityCopperLog;
            }
            case WOOD_BRASS: {
                return BlocksGTSR.prosperityBrassLog;
            }
            case WOOD_MARSH: {
                return BlocksGTSR.prosperityMarshLog;
            }
            default: {
                return BlocksGTSR.prosperityRustLog;
            }
        }
    }

    /** 木种码 → 树冠方块（铜/黄铜/沼三档走 {@code BlockProsperityCanopyLeaves} 双图标，rust 档单图标）。 */
    public static Block leavesOf(int wood) {
        switch (wood) {
            case WOOD_COPPER: {
                return BlocksGTSR.prosperityCopperLeaves;
            }
            case WOOD_BRASS: {
                return BlocksGTSR.prosperityBrassLeaves;
            }
            case WOOD_MARSH: {
                return BlocksGTSR.prosperityMarshLeaves;
            }
            default: {
                return BlocksGTSR.prosperityRustLeaves;
            }
        }
    }

    /** 花种码 → 花方块（四种自有花；未知码回退锈华花）。 */
    public static Block flowerOf(int kind) {
        switch (kind) {
            case FLOWER_PATINA: {
                return BlocksGTSR.prosperityFlowerPatina;
            }
            case FLOWER_BRASS: {
                return BlocksGTSR.prosperityFlowerBrass;
            }
            case FLOWER_MARSH: {
                return BlocksGTSR.prosperityFlowerMarsh;
            }
            default: {
                return BlocksGTSR.prosperityFlowerRust;
            }
        }
    }

    /** 新草种码 → 草方块（刚毛/苔薹；未知码回退刚毛草）。 */
    public static Block tuftOf(int kind) {
        return kind == GRASS_SEDGE ? BlocksGTSR.prosperityTuftSedge : BlocksGTSR.prosperityTuftBristle;
    }

    /** 沙料码 → 非 top 沙/砾方块（未知码回退细硅沙）。 */
    public static Block sandOf(int kind) {
        switch (kind) {
            case SAND_COARSE: {
                return BlocksGTSR.prosperityCoarseSand;
            }
            case SAND_GRAVEL: {
                return BlocksGTSR.prosperityRiverGravel;
            }
            default: {
                return BlocksGTSR.prosperitySilicaSand;
            }
        }
    }

    // ═════════════════════════════ 沙砾趟（P17 S-B2 新增）═════════════════════════════

    /**
     * 荒漠沙砾趟（需求"更多方块种类（沙类）"与本片区铺沙的落点）：{@code tier.sandRolls} 个斑，
     * 每斑 1-3 块贴面覆盖（{@code surfaceY+1} 空气位）。
     * <p>
     * <b>为什么是"覆盖斑"而不是替换 top</b>：替换会把荒漠列从 {@link SurfaceGate} 的 top 名册里抹掉 ⇒
     * {@code SurfaceGateUnifyCheck} D 带（chain 现值 98.967、下界 98.6）连红，且新 top 进名册会让
     * {@code DIM78_SIZE 5→6} 连带三条判据 ⇒ 沙类三块<b>一律非 top</b>、只走覆盖。
     * <b>为什么不在 {@code ProsperitySurfaceScatter} 里铺</b>：散布层的写入落在 D 组"口径 B（散布前）"
     * 之后、"口径 C（装饰前）"之前的采样里（{@code SurfaceGateUnifyCheck:1149}），会把吞列幅度直接抬进
     * 那条带；装饰趟的写入在所有 dim78 采样口径之后。
     * <p>
     * <b>料种（v1.20.41 P20 S6 需求 5 后）</b>：整斑换河床砾的 1/6 概率不变；其余列取
     * {@code sandOf(tier.sandKind)} 作主料 ⇒ 荒漠行的主料已由 {@link #SAND_FINE} 换成
     * {@link #SAND_COARSE}（档表 @224），于是荒漠覆盖率读数变成 <b>粗沙 5/6 · 砾 1/6 · 细沙 0</b>
     * （改前 细沙 2/3 · 粗沙 1/3 · 砾 1/6）。两条纪律：① 上面那枚 {@code rand.nextInt(3)} 硬骰<b>位置在
     * 本方法体内 {@code SAND_COARSE} 那一行，不在计划 §5 原文写的 "@746/@747"</b>（中继报告 §7 已点名该
     * 锚为假锚；本片的对拍以实际行为准）；换档后该骰的两个分支同料（恒粗沙），它<b>保留不删</b>——
     * 一是它仍逐位消耗同一枚随机数（H-3 取数序不变），二是 {@code P17VegetationFrequencyCheck} 的
     * ROSTER 组把它算作"沙料解析调用"的计数之一（删之即红）。② {@link #SAND_FINE}（细硅沙）在装饰层
     * 失去最后一个消费点，但它在生产侧并未孤儿化——{@code GTSRRiverPlacer} 的河滩铺料仍是它的真实
     * 消费者（同文件另有引用，ROSTER 组按源码文本钉"被真实消费方读到"），故零新方块、零名册改动。
     * 需求侧的"更多粗砂粒"因此落在<b>两个单变量</b>上：斑数 4 → 7（总量）与主料档 → 粗沙（质）。
     */
    private static void placeSandPass(World world, StructureBuilder builder, Random rand, int chunkX, int chunkZ,
        VegTier tier) {
        for (int i = 0; i < tier.sandRolls; i++) {
            final int cx = (chunkX << 4) + rand.nextInt(16);
            final int cz = (chunkZ << 4) + rand.nextInt(16);
            final int surfaceY = naturalTopAt(world, cx, cz);
            if (surfaceY < 0) {
                continue;
            }
            final Block bulk = rand.nextInt(3) == 0 ? sandOf(SAND_COARSE) : sandOf(tier.sandKind);
            final Block patch = rand.nextInt(6) == 0 ? sandOf(SAND_GRAVEL) : bulk;
            final int pieces = 1 + rand.nextInt(RUBBLE_PIECES_MAX);
            for (int p = 0; p < pieces; p++) {
                final int px = Math.min(15, Math.max(0, (cx & 15) + rand.nextInt(3) - 1)) + (chunkX << 4);
                final int pz = Math.min(15, Math.max(0, (cz & 15) + rand.nextInt(3) - 1)) + (chunkZ << 4);
                final int py = naturalTopAt(world, px, pz);
                if (py < 0 || !world.isAirBlock(px, py + 1, pz)) {
                    continue;
                }
                builder.setBlock(px, py + 1, pz, patch, 0, BlockSink.FLAG_POPULATE);
            }
        }
    }

    // ═════════════════ v1.20.41 P20 S6：风蚀柱趟（需求 5 的分支地形 feature）═════════════════

    /** 风蚀柱柱身四正环偏移（与 {@link #WIND_STUMP_RING_LEVELS} 一起定义"底部两层的 3×3 去料环"）。 */
    private static final int[] WIND_STUMP_DX = { 1, -1, 0, 0 };
    private static final int[] WIND_STUMP_DZ = { 0, 0, 1, -1 };

    /**
     * 风蚀柱趟（需求 5"黄铜荒漠……也会生成一些分支地形，如风蚀柱"的 feature 侧；地形侧的 +1.5 座台
     * 已由 P20 S4 落在 {@code TerrainVariants} 的荒漠支路）：
     * <ol>
     * <li>档值门：{@link #windStumpRollsForRosterIndex}（0 = 该群系一条骰都不掷）；</li>
     * <li>chunk 级 1/{@code denom} 独立骰（盐 {@link #SALT_WIND}，H-3）；</li>
     * <li>落点 = 扫本 chunk 的 {@value #WIND_STUMP_SCAN_SIDE}×{@value #WIND_STUMP_SCAN_SIDE} 列
     * （起点两轴抖动 0..3），取 {@link TerrainVariants#windSpineSiteAt} <b>≥ {@link #WIND_STUMP_SITE_MIN}</b>
     * 的候选列，每候选列过一次 {@code nextInt(denom)} 稀疏骰 + 同 chunk 最小间距门
     * （{@link #WIND_STUMP_MIN_SPACING}）⇒ 柱只立在确有座台抬升的列上，与地形侧同一份场、零第二真值；
     * 一个 chunk 可立 0..多根（窄带上限由间距门给，16×16 内最多 9 根）；</li>
     * <li>接地门走 {@link #naturalTopAt}（本类唯一的取列谓词，{@code isNaturalTop(} 次数 pin 零改动）；</li>
     * <li>形态 = 高 {@code 7 + nextInt(4)}（即 7..10 格）的柱：
     * 中心列实心、最低两层带四正去料环（柱脚一层按 BOP 范式 {@code nextInt(5)} 打桩）、其上只留中心列，
     * 顶覆 {@link #SAND_COARSE} 一层。柱身料 {@code BlocksGTSR.prosperityWastesBase}（<b>已注册、
     * 非 top</b> ⇒ H-4 零新方块、§1.2 第 5 条"不得把粗砂做成 topBlock"两支都守住）。</li>
     * </ol>
     * <b>与 {@code plan/tmp/p20-s4} 那条"向下镜像 2 格"的偏离（申报，不静默）</b>：§5 S6 原文照 BOP
     * {@code SandstoneSpike} 写了"向下镜像 2 格防悬空"。本仓<b>不</b>实现它，两条理由：
     * ① 本仓柱身料 {@code prosperityWastesBase} 就是荒漠群系的 <b>filler</b>
     * （{@code BiomeBrassWastes.fillerBlock}），柱下两格在 {@code generateTerrain} 后已是同一种方块的
     * 实心地表 ⇒ 镜像写下的两格是<b>同值重写</b>，零观感增益；② 更关键的是它会用
     * {@code FLAG_POPULATE} 覆写 {@code surfaceY} 那一格的<b>自然 top</b>，把该列从
     * {@link SurfaceGate} 的 top 名册归属里抹掉——正是本方法第 4 步刻意规避的那类副作用
     * （连坐 {@code SurfaceGateUnifyCheck} D 带的口径面）。悬空风险在"中心列自底向上逐格实写"的形态下
     * 结构上不存在。
     */
    private static void placeWindStumpPass(World world, long worldSeed, StructureBuilder builder, int chunkX,
        int chunkZ, int rosterIndex) {
        final int denom = windStumpRollsForRosterIndex(rosterIndex);
        if (denom <= 0) {
            return;
        }
        final Random rand = new Random(GTSRWorldgenHash.chunkSeed(worldSeed, chunkX, chunkZ) ^ SALT_WIND);
        // 注意：<b>没有</b> chunk 级前置骰（第一版有，是柱率 0.0026 的直接成因，推导见档表常量注释）。
        // 成本上限由"每 chunk 扫 256 列 × 1 次 valueNoise"给出，申报见 WIND_STUMP_SCAN_SIDE 的注释。
        final int baseX = chunkX << 4;
        final int baseZ = chunkZ << 4;
        int lastX = Integer.MIN_VALUE / 4;
        int lastZ = Integer.MIN_VALUE / 4;
        // 扫描起点两轴抖动 0..3：只打散"先扫到哪一列"，不改变"同一批列同一顺序"的确定性
        final int ox = rand.nextInt(WIND_STUMP_JITTER_LEVELS);
        final int oz = rand.nextInt(WIND_STUMP_JITTER_LEVELS);
        if (!windStumpChunkHasSite(worldSeed, baseX, baseZ, ox, oz)) {
            return; // 阶段一：97.75% 的 chunk 在这里以 16 次求值出局（成本推导见 WIND_STUMP_SCAN_SIDE）
        }
        for (int k = 0; k < WIND_STUMP_SCAN_SIDE * WIND_STUMP_SCAN_SIDE; k++) {
            final int x = baseX + ((k & (WIND_STUMP_SCAN_SIDE - 1)) + ox) % WIND_STUMP_SCAN_SIDE;
            final int z = baseZ + ((k / WIND_STUMP_SCAN_SIDE) + oz) % WIND_STUMP_SCAN_SIDE;
            final double site = TerrainVariants.windSpineSiteAt(worldSeed, x, z);
            if (site < WIND_STUMP_SITE_MIN) {
                continue;
            }
            // ═══ v1.20.49 P26-B4 ④：巨柱窄带（site ≥ 0.88）——同场双档，只走巨柱分支（不掷普通骰
            // ⇒ 两档互斥不摞）；稀疏骰 1/64 + 巨柱间距 ≥12。窄带外（site ∈ [0.5, 0.88)）的
            // 普通档骰序/间距门/形态逐字不动 ⇒ 无窄带候选的 chunk 随机流与改造前逐位相同。═══
            if (site >= GIANT_WIND_STUMP_SITE_MIN) {
                if (rand.nextInt(GIANT_WIND_STUMP_ROLL_DENOM) != 0) {
                    continue; // 巨柱稀疏骰（每候选列一次，普通档同机制）
                }
                if (x >= lastX - GIANT_WIND_STUMP_MIN_SPACING && x <= lastX + GIANT_WIND_STUMP_MIN_SPACING
                    && z >= lastZ - GIANT_WIND_STUMP_MIN_SPACING
                    && z <= lastZ + GIANT_WIND_STUMP_MIN_SPACING) {
                    continue; // 与本 chunk 已立柱（含普通柱）的最小切比雪夫间距门（6 → 巨柱 12）
                }
                final int surfaceY = naturalTopAt(world, x, z);
                if (surfaceY < 0) {
                    continue;
                }
                lastX = x;
                lastZ = z;
                placeGiantWindStump(world, builder, rand, x, z, surfaceY, baseX, baseZ);
                continue;
            }
            if (rand.nextInt(denom) != 0) {
                continue; // 每候选列一次稀疏骰（机制推导见 WIND_STUMP_ROLLS_BY_ROSTER）
            }
            if (x >= lastX - WIND_STUMP_MIN_SPACING && x <= lastX + WIND_STUMP_MIN_SPACING
                && z >= lastZ - WIND_STUMP_MIN_SPACING
                && z <= lastZ + WIND_STUMP_MIN_SPACING) {
                continue; // 同 chunk 内已在本柱左右 6 格立过柱 ⇒ 舍该候选列（防窄带摞成柱墙）
            }
            final int surfaceY = naturalTopAt(world, x, z);
            if (surfaceY < 0) {
                continue; // 水面 / 结构面上不立柱，继续扫下一候选列
            }
            lastX = x;
            lastZ = z;
            placeWindStump(world, builder, rand, x, z, surfaceY, baseX, baseZ);
        }
    }

    /**
     * 落点<b>预筛</b>（阶段一）：在 4×4 = 16 个粗格中心（带 0..3 方块抖动）上问一次落点场。
     * <p>
     * <b>为什么可以先粗筛</b>：候选列在空间上是<b>整条窄带</b>而非散点（实测候选-bearing chunk 内
     * 平均 83 个候选列），16 点格网对这种条带的捕获率实测 <b>2.2479% / 2.7124% = 82.9%</b>
     * （{@code plan/tmp/p20-s6/site-out.txt}）⇒ 全列扫描的成本只在 2.25% 的荒漠 chunk 上发生，
     * 代价是漏掉 17% 的候选 chunk（表现：柱群比理论稀 17%，不是位置错偏）。
     * 两轴各自的 {@code cx*4 + ox} 形式保证抖动不会把格点推离 chunk 中心区。
     */
    private static boolean windStumpChunkHasSite(long worldSeed, int baseX, int baseZ, int ox, int oz) {
        for (int cz = 0; cz < WIND_STUMP_PRESIEVE_CELLS; cz++) {
            final int z = baseZ + (cz << 2) + oz;
            if (z > baseZ + 15) {
                continue;
            }
            for (int cx = 0; cx < WIND_STUMP_PRESIEVE_CELLS; cx++) {
                final int x = baseX + (cx << 2) + ox;
                if (x > baseX + 15) {
                    continue;
                }
                if (TerrainVariants.windSpineSiteAt(worldSeed, x, z) >= WIND_STUMP_SITE_MIN) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 预筛格点边长（粗格数；4×4 = 16 点，步距 4 方块 = {@code GTSRGenLayerChain.COARSE_BLOCK_SCALE}）。 */
    private static final int WIND_STUMP_PRESIEVE_CELLS = 4;

    /**
     * 单根风蚀柱（{@link #placeWindStumpPass} 的形态体）：整柱中心列先查空气、任一格被占即<b>整柱不落</b>
     * （让行纪律同 {@link #placeTree}，绝不切结构），再自底向上写。柱心可以贴 chunk 边，环带每格另过
     * 一道 chunk 内门（见 {@link #WIND_STUMP_RING_RADIUS}）。
     */
    private static void placeWindStump(World world, StructureBuilder builder, Random rand, int x, int z, int surfaceY,
        int baseX, int baseZ) {
        final int height = WIND_STUMP_HEIGHT_MIN + rand.nextInt(WIND_STUMP_HEIGHT_SPAN);
        for (int i = 1; i <= height + WIND_STUMP_CAP_LEVELS; i++) {
            if (!world.isAirBlock(x, surfaceY + i, z)) {
                return;
            }
        }
        final Block body = BlocksGTSR.prosperityWastesBase;
        final int foot = rand.nextInt(WIND_STUMP_FOOT_DENOM);
        for (int i = 1; i <= height; i++) {
            builder.setBlock(x, surfaceY + i, z, body, 0, BlockSink.FLAG_POPULATE);
            if (i > WIND_STUMP_RING_LEVELS) {
                continue;
            }
            for (int d = 0; d < WIND_STUMP_DX.length; d++) {
                final int nx = x + WIND_STUMP_DX[d] * WIND_STUMP_RING_RADIUS;
                final int nz = z + WIND_STUMP_DZ[d] * WIND_STUMP_RING_RADIUS;
                if (nx < baseX || nx > baseX + 15 || nz < baseZ || nz > baseZ + 15) {
                    continue; // 柱心贴 chunk 边 ⇒ 该格环带直接舍掉（零越界写）
                }
                // 柱脚一层按打桩档留料，其上两层按 3/4 去料环（BOP 范式的两条骰，本仓整数形）
                final boolean keep = i == 1 ? rand.nextInt(WIND_STUMP_FOOT_DENOM) <= foot
                    : rand.nextInt(WIND_STUMP_LEAVE_DENOM) <= WIND_STUMP_LEAVE_HITS;
                if (!keep || !world.isAirBlock(nx, surfaceY + i, nz)) {
                    continue;
                }
                builder.setBlock(nx, surfaceY + i, nz, body, 0, BlockSink.FLAG_POPULATE);
            }
        }
        final Block cap = sandOf(SAND_COARSE);
        for (int i = height + 1; i <= height + WIND_STUMP_CAP_LEVELS; i++) {
            if (!world.isAirBlock(x, surfaceY + i, z)) {
                return;
            }
            builder.setBlock(x, surfaceY + i, z, cap, 0, BlockSink.FLAG_POPULATE);
        }
    }

    /**
     * 单根<b>巨大风蚀柱</b>（v1.20.49 P26-B4 ④；{@link #placeWindStumpPass} 巨柱窄带的形态体）：
     * 高 20..36、视觉径 3-5——底 {@link #GIANT_WIND_STUMP_BASE_LEVELS} 层 5×5 去角盘 +
     * 中 {@link #GIANT_WIND_STUMP_MID_LEVELS} 层 3×3 去角盘 + 其上中心列，顶部 3×3 粗沙帽岩盘一层。
     * 整柱中心列先查空气、任一格被占即<b>整柱不落</b>（让行纪律同 {@link #placeWindStump}）；
     * 环带每格另过 chunk 内门（贴边少几格料、绝不越界，{@code sinkCrossChunkDrops==0} 那条不许红）。
     * 悬空风险同普通柱：中心列自底向上逐格实写 ⇒ 结构上不存在（不实现"向下镜像"，理由见
     * {@link #placeWindStumpPass} 的申报段）。
     */
    private static void placeGiantWindStump(World world, StructureBuilder builder, Random rand, int x, int z,
        int surfaceY, int baseX, int baseZ) {
        final int height = GIANT_WIND_STUMP_HEIGHT_MIN + rand.nextInt(GIANT_WIND_STUMP_HEIGHT_SPAN);
        for (int i = 1; i <= height + WIND_STUMP_CAP_LEVELS; i++) {
            if (!world.isAirBlock(x, surfaceY + i, z)) {
                return;
            }
        }
        final Block body = BlocksGTSR.prosperityWastesBase;
        final int midStart = GIANT_WIND_STUMP_BASE_LEVELS + GIANT_WIND_STUMP_MID_LEVELS;
        for (int i = 1; i <= height; i++) {
            builder.setBlock(x, surfaceY + i, z, body, 0, BlockSink.FLAG_POPULATE);
            final int rr = i <= GIANT_WIND_STUMP_BASE_LEVELS ? 2 : (i <= midStart ? 1 : 0);
            if (rr == 0) {
                continue; // 收顶段只留中心列（"细而陡"）
            }
            for (int dx = -rr; dx <= rr; dx++) {
                for (int dz = -rr; dz <= rr; dz++) {
                    if ((dx == 0 && dz == 0) || (Math.abs(dx) == rr && Math.abs(dz) == rr)) {
                        continue; // 中心已写；四角剪形（placeLeafDisc 同款）
                    }
                    final int nx = x + dx;
                    final int nz = z + dz;
                    if (nx < baseX || nx > baseX + 15 || nz < baseZ || nz > baseZ + 15) {
                        continue; // 柱心贴 chunk 边 ⇒ 该格环带直接舍掉（零越界写）
                    }
                    if (!world.isAirBlock(nx, surfaceY + i, nz)) {
                        continue;
                    }
                    builder.setBlock(nx, surfaceY + i, nz, body, 0, BlockSink.FLAG_POPULATE);
                }
            }
        }
        // 帽岩：柱顶一层 3×3 粗沙盘（普通柱单格覆料的巨柱版；覆盖物，不是 topBlock——H-4 同款）
        final Block cap = sandOf(SAND_COARSE);
        final int capY = surfaceY + height + 1;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                final int nx = x + dx;
                final int nz = z + dz;
                if (nx < baseX || nx > baseX + 15 || nz < baseZ || nz > baseZ + 15) {
                    continue;
                }
                if (!world.isAirBlock(nx, capY, nz)) {
                    continue;
                }
                builder.setBlock(nx, capY, nz, cap, 0, BlockSink.FLAG_POPULATE);
            }
        }
    }

    // ═══════════════ v1.20.49 P26-B4 ⑨：枯木滩趟（沼泽 MARSH 档/炭屑滩列的装饰 feature）═══════════════

    /**
     * 枯木滩趟（需求 5 沼泽侧的 populate 装饰；<b>零地形成本</b>——落点谓词全部只读
     * {@link TerrainVariants#swampTierAt} 的 MARSH 档与 {@link TerrainVariants#swampCharFlatAt}
     * 炭屑滩列（地形侧下挖的同一次门比较 ⇒ 单一真值），接地走 {@link #naturalTopAt}，枯竭河床
     * bail 与 placeTree/placeShrubAt 同位同口径（P25 D6：枯竭河床禁木）。
     * <p>
     * 形态：每次命中掷 躺倒 marsh 木 {@code 2 + nextInt(4)} 格（四正方向随机、逐格空气门、
     * chunk 内钳制零越界）或 立枯桩 {@code 1 + nextInt(3)} 格。独立盐 {@link #SALT_MARSH_SNAG}
     * ⇒ 既有五趟随机流一位不动（H-3）；密度 = {@link #MARSH_SNAG_ROLLS_BY_ROSTER} × 命中率
     * （目标 0.5-1 件/chunk，读数登记 plan/tmp/p26-b4-readings.md）。
     */
    private static void placeMarshSnagPass(World world, long worldSeed, StructureBuilder builder, int chunkX,
        int chunkZ, int rosterIndex) {
        final int rolls = marshSnagRollsForRosterIndex(rosterIndex);
        if (rolls <= 0) {
            return;
        }
        final Random rand = new Random(GTSRWorldgenHash.chunkSeed(worldSeed, chunkX, chunkZ) ^ SALT_MARSH_SNAG);
        final int baseX = chunkX << 4;
        final int baseZ = chunkZ << 4;
        for (int i = 0; i < rolls; i++) {
            final int x = baseX + rand.nextInt(16);
            final int z = baseZ + rand.nextInt(16);
            if (GTSRVoronoiRiverField.isDryRiverColumn(worldSeed, x, z)) {
                continue; // 枯竭河床群系禁木（P25 D6 同位；W3 零违例的前提）
            }
            final boolean marsh = TerrainVariants.swampTierAt(worldSeed, x, z, rosterIndex)
                == TerrainVariants.SWAMP_TIER_MARSH;
            if (!marsh && !TerrainVariants.swampCharFlatAt(worldSeed, x, z, rosterIndex)) {
                continue; // 只在 MARSH 档/炭屑滩列上落枯木（半淹列水面无 naturalTop 自然跳过）
            }
            final int surfaceY = naturalTopAt(world, x, z);
            if (surfaceY < 0) {
                continue;
            }
            if (rand.nextInt(2) == 0) {
                placeFallenMarshLog(world, builder, rand, x, z, surfaceY, baseX, baseZ);
            } else {
                placeMarshSnagStump(world, builder, rand, x, z, surfaceY);
            }
        }
    }

    /** 躺倒枯木：四正方向随机、长 2..5 格、逐格空气门 + chunk 内钳制（贴边截短、零越界）。 */
    private static void placeFallenMarshLog(World world, StructureBuilder builder, Random rand, int x, int z,
        int surfaceY, int baseX, int baseZ) {
        final int len = MARSH_SNAG_LOG_MIN + rand.nextInt(MARSH_SNAG_LOG_SPAN);
        final int dir = rand.nextInt(4);
        final int dx = dir == 0 ? 1 : (dir == 1 ? -1 : 0);
        final int dz = dir == 2 ? 1 : (dir == 3 ? -1 : 0);
        final Block log = logOf(WOOD_MARSH);
        for (int i = 0; i < len; i++) {
            final int nx = x + dx * i;
            final int nz = z + dz * i;
            if (nx < baseX || nx > baseX + 15 || nz < baseZ || nz > baseZ + 15) {
                continue;
            }
            if (!world.isAirBlock(nx, surfaceY + 1, nz)) {
                continue;
            }
            builder.setBlock(nx, surfaceY + 1, nz, log, 0, BlockSink.FLAG_POPULATE);
        }
    }

    /** 立枯桩：1..3 格竖段，整段空气门（占用即整桩不落，让行纪律同树）。 */
    private static void placeMarshSnagStump(World world, StructureBuilder builder, Random rand, int x, int z,
        int surfaceY) {
        final int h = 1 + rand.nextInt(MARSH_SNAG_STUMP_SPAN);
        for (int i = 1; i <= h; i++) {
            if (!world.isAirBlock(x, surfaceY + i, z)) {
                return;
            }
        }
        final Block log = logOf(WOOD_MARSH);
        for (int i = 1; i <= h; i++) {
            builder.setBlock(x, surfaceY + i, z, log, 0, BlockSink.FLAG_POPULATE);
        }
    }

    // ═══════════════ v1.20.54 P31 I-A：潭前植物加密趟（GrottoCarver 层降重构的配套装饰腿）═══════════════

    /**
     * <b>潭前植物加密趟</b>（P31 I-A 新增）：每 chunk {@link #GROTTO_LANDING_ROLLS} 次 hash 掷列，
     * 命中 {@link GrottoCarver#grottoLandingAt}（site ∧ tread==T−1 ∧ 潭邻的<b>潭前干台地</b>）才在
     * 洞腔内 {@link GrottoCarver#grottoFloorYAt}+1 落 {@code prosperityTuftCopper}（零新资产——
     * 洞内草趟先例；carve 已在 populate 期把该处置空，本趟只查空气让行草趟已落的格）。
     * <p>
     * 独立盐纪律（H-3，{@link #placeMarshSnagPass} 同款）：落点骰全走
     * {@code Random(chunkSeed ^ }{@link GrottoCarver#S_SWAMP_GROTTO_FLORA}{@code )} 的独立流，
     * 既有六趟（树/植被/碎石/沙砾/风蚀柱/枯木滩）随机流一位不动；本趟零地形成本——只读
     * GrottoCarver 公开谓词（单一真值），不动高度链。cross 植物不入 BAND_TREES/干高口径
     * ⇒ P17Veg 理论零影响（判据侧复核）。
     */
    private static void placeGrottoFloraPass(World world, long worldSeed, StructureBuilder builder, int chunkX,
        int chunkZ) {
        final Block tuft = BlocksGTSR.prosperityTuftCopper;
        if (tuft == null) {
            return; // 离线未装配
        }
        final Random rand = new Random(
            GTSRWorldgenHash.chunkSeed(worldSeed, chunkX, chunkZ) ^ GrottoCarver.S_SWAMP_GROTTO_FLORA);
        final int baseX = chunkX << 4;
        final int baseZ = chunkZ << 4;
        for (int i = 0; i < GROTTO_LANDING_ROLLS; i++) {
            final int x = baseX + rand.nextInt(16);
            final int z = baseZ + rand.nextInt(16);
            if (!GrottoCarver.grottoLandingAt(worldSeed, x, z)) {
                continue;
            }
            final int floorY = GrottoCarver.grottoFloorYAt(worldSeed, x, z);
            if (!world.isAirBlock(x, floorY + 1, z)) {
                continue; // 让行（草趟已落/结构占用）
            }
            builder.setBlock(x, floorY + 1, z, tuft, 0, BlockSink.FLAG_POPULATE);
        }
    }

    /** 碎石：0-2 堆，每堆 1-3 块原版 gravel 小簇；gravel 具 BlockFalling 属性必须逐块贴地。 */
    private static void placeRubble(World world, StructureBuilder builder, Random rand, int chunkX, int chunkZ) {
        final int piles = rand.nextInt(RUBBLE_PILES_MAX + 1);
        for (int i = 0; i < piles; i++) {
            final int cx = (chunkX << 4) + 1 + rand.nextInt(14); // 小簇 ±1 不跨界
            final int cz = (chunkZ << 4) + 1 + rand.nextInt(14);
            final int surfaceY = findSurfaceY(world, cx, cz);
            if (surfaceY <= 0 || surfaceY > MAX_SURFACE_Y || !isNaturalTop(world.getBlock(cx, surfaceY, cz))) {
                continue;
            }
            final int pieces = 1 + rand.nextInt(RUBBLE_PIECES_MAX);
            for (int p = 0; p < pieces; p++) {
                final int px = cx + rand.nextInt(3) - 1;
                final int pz = cz + rand.nextInt(3) - 1;
                final int py = findSurfaceY(world, px, pz); // gravel 逐块贴地（防悬空落后掉落破观感）
                if (py <= 0 || py > MAX_SURFACE_Y || !isNaturalTop(world.getBlock(px, py, pz))) {
                    continue;
                }
                if (!world.isAirBlock(px, py + 1, pz)) {
                    continue;
                }
                builder.setBlock(px, py + 1, pz, Blocks.gravel, 0, BlockSink.FLAG_POPULATE);
            }
        }
    }

    /**
     * 单块叶：<b>T7 起只覆写 air/草/雪</b>（plan §3.7 通用纪律，改前纯空气门口径的扩展——叶可落
     * 在草顶/雪盖上，仍绝不切结构/地形/水体）。冠层坐标经干位钳制保证不越界（见类注释跨界协议）。
     * 包内可见：{@link MegaTreeForms} 三形态共用同一叶门。
     */
    static void placeLeafIfAir(StructureBuilder builder, World world, int x, int y, int z, Block leaves) {
        if (!world.isAirBlock(x, y, z)) {
            final Block cur = world.getBlock(x, y, z);
            if (cur != Blocks.grass && cur != Blocks.snow_layer) {
                return;
            }
        }
        builder.setBlock(x, y, z, leaves, 0, BlockSink.FLAG_POPULATE);
    }

    /**
     * "这一列的地面是哪块自然 top，可以放树/沙"——{@link #isNaturalTop} 之上的<b>唯一</b>取列谓词
     * （返回 surfaceY，不过门返回 -1）。本文件 {@code isNaturalTop(} 恰 5 处：定义 + 框架委托 +
     * 本方法 1 处 + 碎石 2 处；新增趟全部经本方法，故 {@code SurfaceGateUnifyCheck} 的那条次数 pin
     * <b>零改动</b>（多一处少一处都红，见其 :557-559）。
     * <p>
     * <b>T7 包内直通</b>：{@link MegaTreeForms} 巨树三形态的接地判定与水缘 ±2 邻列探测也走本谓词
     * （仅放宽可见性，实现体一字未动，次数 pin 不受影响）。
     */
    static int naturalTopAt(World world, int x, int z) {
        final int surfaceY = findSurfaceY(world, x, z);
        if (surfaceY <= 0 || surfaceY > MAX_SURFACE_Y || !isNaturalTop(world.getBlock(x, surfaceY, z))) {
            return -1;
        }
        return surfaceY;
    }

    /**
     * 自然区 top 方块判定（<b>P4 起为一行委托</b>，plan §5 P4 / 审计 A-5 §2 #1）：成员集合与
     * {@link ProsperityOutpostPlacer#isNaturalProsperityTop} 同源于
     * {@link SurfaceGate#landableTops(String)}，本方法自身<b>不含任何方块集合知识</b>；保留本名是
     * 因为既有工具 {@code tools/dim1/ReplaceSurfaceRuntimeCheck:401} 与 {@code :49} 的引用、
     * 以及本类三处调用点的可读性。<b>public 供离线冒烟断言</b>。
     * <p>
     * <b>本片修复的缺陷（审计 D-5）</b>：改造前本方法是 dim78 内唯一<b>不</b>认
     * {@code prosperitySurface} 的门（旧 :192-196 只列四自然 top），于是同一格地表装饰层判"不可落"、
     * 结构层（outpost/机器/散布，同集 5 员）判"可落"——两族结论相反。现补齐为同一 5 员集合。
     * <p>
     * <b>补齐后仍存在的本层更窄面（登记，不视作等价）</b>：草丛走
     * {@link #tuftForGround(Block)}，它是"落哪种草丛"的<b>变体选择器</b>而非门——
     * {@code prosperitySurface} 无群系身份，无法二分 rust/copper，故选择器<b>故意</b>只认四自然 top
     * 并返回 null。因此补齐后 {@code prosperitySurface} 上可以长树/落碎石/铺沙砾，但<b>不长花草</b>
     * （P17 S-B2 的新花与新草同守这条窄口径）。
     * 与 y 域门（{@link #MAX_SURFACE_Y}）和空气让行门同样是本层自有门，均未上收（语义各异，
     * 见 {@code SurfaceGateUnifyCheck} B/D 组）。
     */
    public static boolean isNaturalTop(Block ground) {
        return SurfaceGate.isNaturalTop(DIM_KEY, SurfaceGate.landableTops(DIM_KEY), ground);
    }

    // P3（plan §5 P3 / 审计 A-5 §1 #4）：本类原有一份私有 findSurfaceY(World,int,int)，与
    // ProsperitySurfaceScatter #2 / RuinedMachinePlacer #3 / ProsperityOutpostPlacer #5 /
    // ShatteredDecorPlacer #6 共 5 份实现体逐字符等价（差别只是 Material 用全限定名书写），
    // 已并到框架唯一件 GTSRChunkProviderBase.findSurfaceY（本文件静态导入，四处调用点一字未改）。
}
