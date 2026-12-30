// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity;

import java.util.ArrayList;

import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority;
import com.miaokatze.gtsr.common.dimension.framework.genlayer.GTSRGenLayerChain;
import com.miaokatze.gtsr.common.dimension.framework.genlayer.GTSRGenLayerRosterFace;
import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;

/**
 * 繁荣维度噪声高度纯函数（dim1 S4b，plan §1.1 :59-65 列有、分派表并入 S4b；
 * <b>P17 S-A 起按群系分振幅</b>）。
 * <p>
 * <b>关键契约（evolver R7 / plan §3.1 高度红线）</b>：{@link #heightAt(long, int, int)} 是
 * ChunkProviderProsperityRuins 地形填充、古代城（CityPlanner/CityPlan）、残缺机器、outpost、城外废墟
 * 与 {@code /gtsr structure} 指令共用的<b>同一</b>纯函数——同 seed 同坐标必得同一高度，跨 chunk 接缝
 * 一致性由此保证；城市侧<b>禁止读任何方块</b>。
 * <p>
 * <b>P17 S-A 群系化后这条红线为什么仍然成立（决定性证法，不是口头承诺）</b>：身份取自
 * {@link GTSRGenLayerRosterFace}——一条<b>只读 (chainSeed, 坐标) 的纯函数</b>（内存分配账本 +
 * GenLayer 整数链），本类<b>不</b>引用 {@code World}/{@code Chunk}/{@code getBlock}/{@code BiomeGenBase}
 * 任何一处（源级断言：{@code tools/dim1/P17TerrainReliefCheck} REDLINE 组）。四族仍走同一个
 * {@link #heightAt(long, int, int)} 出口 ⇒ 同源由构造保证；身份面取链的 <b>coarse 层</b>
 * （1:4，{@code biomeAtCoarse}），与 {@code GTSRBiomeAuthority.ordinalAt} / {@code CityPlanner.bandIndexAt}
 * 同格同值（行为级逐点对拍：同判据 SOURCE 组），故结构接地与地形永不出两套高度。
 * <p>
 * <b>P18 T3（plan §3.6）振幅核平滑</b>：P17 的档表取数是<b>逐列直接下标</b>——相邻粗格群系不同时
 * 振幅乘子在 4 方块内硬跳（最坏 森1.70 ↔ 沼0.40 = 4.25×），是沼泽悬崖的主因。本类把该取数换成
 * {@link #ampAt(long, int, int)}：同一条 coarse 身份链的粗格档值经 11×11 smoothstep 紧支核
 * （半径 5 粗格 = 20 方块）加权成<b>连续场</b>，硬跳变摊成 40-60 格渐变；粗格档值按 (seed, 粗格)
 * 线程私有缓存（每粗格只求值一次链），取值仍是档表的凸组合 ⇒ 默认口径（全 1 档）与改造前
 * <b>逐位相同</b>，值域/纯函数/四族同源契约不变。
 * <p>
 * 参数口径（02 §2.1 噪声参数表裁剪）：
 * <ul>
 * <li>起伏幅度 ×1.2（02 §2.1 RELIEF_MULT，账本"主起伏 +20%"）；</li>
 * <li>海平面 {@link #SEA_LEVEL}=68（02 §2.1 海拔抬升 +5；<b>v1.20.39 T4 起单点常量</b>），
 * 基准面 BASE=70 使无河地表绝大多数在"海平面"之上——自然水只经河流场
 * （{@link GTSRVoronoiRiverField}）的 populate 后置回填出现，本类只在 heightCore 里做
 * 河谷压低（群系化只改<b>振幅</b>，不改 BASE/域盐/clamp，也不给任何群系加海拔偏移）；</li>
 * <li><b>P17 S-A 改判</b>：02 §1.1「四群系高度性格」不再是"全维度统一缓丘 + 幅度调制"一档，
 * 而是低频 zone 乘子（0.6..1.4，保 C0 连续）之上再乘一档 {@link #RELIEF_AMPLITUDE_BY_ROSTER}
 * （seed 作用域查表）——原 S4b 注释里"per-chunk 群系哈希跳变不可作为高度输入"的否决理由，
 * 针对的是<b>读 Chunk byte 平面 / voronoi 细面</b>那两条取数路（跨 chunk 接缝与城市侧不可同源）；
 * 本类改用<b>零世界读取的 coarse 纯函数面</b>后该理由不再成立，四族同源与接缝一致性都不再受损。
 * 实测四群系 sd 与严格序见 {@code plan/tmp/p17-sa/SA-RESULT.md}（机检：
 * {@code P17TerrainReliefCheck} 的 RELIEF 组把偏序钉死）。</li>
 * </ul>
 * <p>
 * 实现为自研 value noise（splitmix64 哈希 + smoothstep 双线性），本类自身<b>零 {@code net.minecraft}
 * import</b>（身份取数经 {@link GTSRGenLayerRosterFace} 转发，出参只是 int）——离线
 * RasterSink/确定性自检驱动（tools/dim1）可无游戏运行时调用；账本为空（未配槽的离线 JVM）时
 * 身份 = {@link GTSRGenLayerRosterFace#NO_IDENTITY} ⇒ 走 {@link #DEFAULT_RELIEF_AMPLITUDE}
 * = 1.0，与 P17 之前的高度<b>逐位相同</b>（不是巧合：默认档特意取 1.0，使"未装配"与"改造前"
 * 两个口径重合，见 {@link #reliefAmplitudeForRosterIndex(int)} 注释）。
 * <p>
 * <b>P3 起噪声内核不再在本类内实现</b>（plan §5 P3）：{@code valueNoise/floorDiv/smooth/hashUnit}
 * 四方法与 {@code ShatteredTerrainProfile} 的同名件 {@code diff} 实测逐字符等价，已并到
 * {@link GTSRWorldgenHash#valueNoise(long, double, double)} 唯一出处；本类只剩 dim78 专属的
 * <b>高度参数域</b>（波长/幅度/域盐/clamp + P17 的群系振幅档表）。
 */
public final class ProsperityTerrainProfile {

    /** 基准高度（02 §2.1 海平面 68 之上 +2，保证无水地表以陆地为主）。 */
    public static final int BASE_HEIGHT = 70;

    /**
     * <b>基准水位（v1.20.39 T4 起全局单点引用；v1.20.40 P19 §C 起 = 巨湖/无河区口径）</b>：
     * plan §3.2「新增 SEA_LEVEL=68 于 ProsperityTerrainProfile，全局单点引用」。口径 = 水面
     * 所在格线上方：置水最高格 {@code y = SEA_LEVEL - 1 = 67}。<b>河道水面已改走</b>
     * {@link GTSRVoronoiRiverField#poolLevelAt} 的分段池水位（水位阶梯+瀑布，P19 §C）——
     * 本常量保留为巨湖回填（{@code ChunkProviderProsperityRuins.fillSanzuLakes}，批2 重构）
     * 与 {@code isSanzuColumn} 判定（h1≤68）的基准水位，不要与池水位互相改写。
     */
    public static final int SEA_LEVEL = 68;

    /** 起伏倍率（02 §2.1 RELIEF_MULT = 1.2，主起伏 +20%）。 */
    public static final double RELIEF_MULT = 1.2D;

    /** 高度钳制下界（防极端调制穿 y=20 裂隙带以下的观感）。 */
    private static final int MIN_HEIGHT = 40;
    /**
     * 高度钳制上界。<b>v1.20.49 P26-B4 ①（D7' 破顶放大档）：110 → 180</b>——"高耸入云"解封
     * （森林延绵脊峰目标 150~165，{@code TerrainVariants} 的 DELTA_CAP=96/HEIGHT_SENTINEL=172 双重
     * 软顶 ⇒ 变体列恒 &lt; 172，本钳制线对变体列零截平）。重算：180 + 城变体最高 16 层 + 顶饰 ≈ 208
     * &gt; 散布/findSurfaceY 的 200 门——结构/城市/机器接地经同一 {@code heightAt} 自动上移，
     * {@code PlacementGate}/{@code columnTopSafeY} 的缓存时点不变（同源契约，理论不可能悬空）；
     * 180 恰在 {@code MAX_SURFACE_Y}=200 之下留 20 格余量（装饰/散布列扫上界不动）。
     */
    private static final int MAX_HEIGHT = 180;

    /**
     * dim78 def.seedSalt（身份链域分离盐）。
     * <p>
     * 与 {@code CommonProxy} 构造 def 处、{@code CityPlanner.PROSPERITY_SEED_SALT} 同值的<b>第三处</b>
     * 字面量登记：前两处是既存事实，本类要自建同一条链就必须同盐。三处同值不再靠人眼核——
     * {@code tools/dim1/P17TerrainReliefCheck} 的 SALT 组同时钉「源级字面量相等」与
     * 「行为级同格同值（本类解析出的名册下标 == {@code CityPlanner.bandIndexAt}）」。
     */
    public static final long CHAIN_SEED_SALT = 0x50524F53L;

    /**
     * 群系地势振幅档表（<b>P17 S-A 新增；seed 作用域查表</b>，写法与形状照
     * {@code ProsperityWorldGenerator.MACHINE_WEIGHTS}/{@code SCATTER_WEIGHTS}）：
     * 下标 = L1 维内名册下标（{@link GTSRBiomeAuthority.BiomeId#rosterIndex()}，
     * 注册顺序 锈蚀草原 / 齿轮森林 / 黄铜荒漠 / 起雾沼泽）→ 振幅乘子。
     * <p>
     * 需求原话（成功判据唯一来源）：「青铜森林……地势也相对更起伏」「平原则是矮树」「沼泽则是
     * ……地势最平坦」「沙漠则是没有树，地势相对更平坦一些」⇒ 偏序 <b>森 &gt; 原 ≥ 沙 &gt; 沼</b>。
     * <p>
     * <b>v1.20.41 起上述偏序的「原 ≥ 沙」一支废止</b>，旧句原文保留在上一行不删。覆盖来源是本轮需求 5
     * 原话「黄铜荒漠过于单调了……且地势介于锈蚀草原和齿轮森林之间」——它与更早一轮的「沙漠……地势相对
     * 更平坦一些」直接冲突，按最新指令取新，偏序改钉 <b>森 &gt; 沙 &gt; 原 &gt; 沼</b>（荒漠档
     * 0.80 → 1.30，实测聚合 sd 森 13.145 / 沙 7.688 / 原 6.518 / 沼 1.908）。需求 2 的其余两支
     * （森林最起伏、沼泽最平坦）不变。裁决与授权见 {@code plan/p20-plan.md} §13 C2，判据侧同步重钉见
     * {@code tools/dim1/P17TerrainReliefCheck}。
     * <p>
     * 取档前的事实（{@code plan/tmp/p17-b/B-terrain-river-flora.md} §1.3）：改前四群系 sd 为
     * 森 5.932 / 原 5.903 / 沼 6.607 / 沙 <b>6.746</b> —— 与需求方向<b>完全相反</b>，
     * 逐 seed 严格序命中 0/10；那个差异只是两个无关噪声场在小窗内的相关涨落，不是分化。
     * <p>
     * 本档表的设计约束（实测值见 {@code plan/tmp/p17-sa/SA-RESULT.md}）：
     * <ul>
     * <li><b>四档算数均值精确 = 1.0</b>（(1.10+1.70+0.80+0.40)/4）⇒ 全域期望振幅与改前同阶，
     * 本片只"差异化"，不借机整体加大起伏（那是另一条需求，未获授权）；
     * <b>v1.20.41 起该不变量被需求本身废止</b>：需求 4「齿轮森林地势起伏再更大一些」与需求 5 的荒漠
     * 地势子句联合要求整体加大，荒漠档 0.80 → 1.30 后均值 = <b>1.125</b>（(1.10+1.70+1.30+0.40)/4）。
     * 锚没有取消、只是换值：{@code P17TerrainReliefCheck} 现钉 1.125，任何一档再动而未同步该常量即当场红
     * ⇒ 抓力从"不得整体加大"变为"不得在档表之外整体加大"；旧口径原文保留在本行上方不删；</li>
     * <li>乘子作用位是 <b>zone 乘子之外</b>的独立一档（见 {@link #heightAtWithReliefTier(long, int, int, int)}），
     * 保留 zone 的 0.6..1.4 连续调制，于是同一群系内部仍有"平缓区/起伏区"的长尺度变化；</li>
     * <li>沼泽档最低但<b>不为 0</b>——0 会造出绝对平坦面（与"最平坦"不是同一件事），
     * 且 S-C 的河网要在沼泽里下切河床，需要固体面本身是可变的；</li>
     * <li><b>不触钳制</b>：档形若把森林推到 {@code MIN_HEIGHT}/{@code MAX_HEIGHT} 之外，
     * sd 会被截平（实测同窗下森林 1.90 档有 1259 列触到 y=40 下界，而当前档<b>零触界</b>，
     * 高度域 [41,104] ⊂ [40,110]）——这是选 1.70 而不是 1.90 的决定性理由。</li>
     * </ul>
     * <p>
     * <b>v1.20.39 T5 第 5 元 0.38（plan §3.3「RELIEF=0.38，沼泽级 0.35-0.40 带内取值」）</b>：
     * 遗忘之川不进 selector 等权名册 ⇒ GenLayer 链身份面只产生 0..3，本表第 5 元<b>生产路径取不到</b>
     * （与档表族"4→5 + 长度一致"约定一致，判据/后续消费面用）；"四档算数均值精确 = 1.0"的 P17
     * 不变量按 selector 口径（前 4 元）保持不变。
     */
    public static final double[] RELIEF_AMPLITUDE_BY_ROSTER = { 1.10D, 1.40D, 1.30D, 0.40D, 0.38D };

    /**
     * 默认档（身份不可得 = {@link GTSRGenLayerRosterFace#NO_IDENTITY}，即该维名册零配槽的 EMPTY
     * 降级态，或未装配的离线 JVM）。
     * <p>
     * 取 1.0 是刻意的：它使降级/未装配口径与 P17 改造<b>之前</b>的高度逐位相同，于是
     * ①身份档缺失时"走档表默认档"这条纪律不需要任何等值判断（plan §2 第 8 条），
     * ②离线判据的 BASE 对拍在没有真实账本的 JVM 里天然不红。生产路径取不到该档
     * （实测 524288 chunk 上 -1 = 0 次），故它不是第二个高度真值。
     */
    public static final double DEFAULT_RELIEF_AMPLITUDE = 1.0D;

    private ProsperityTerrainProfile() {}

    /**
     * Clamp swamp and grotto pools to their eight neighbours. Only candidate columns can change.
     * A separate next pass preserves simultaneous updates, including diagonals and dry spillways.
     * Negative water heights denote dry ground. Lake barriers are optional and never lowered.
     */
    public static void settleWater(int side, int[] ground, int[] top, int[] fixed) {
        int count = 0;
        for (int height : top) if (height >= 0) count++;
        if (count == 0) return;
        int[] columns = new int[count];
        int[] next = new int[count];
        boolean[] queued = null;
        for (int i = 0, n = 0; i < top.length; i++) if (top[i] >= 0) columns[n++] = i;
        for (int pass = 0; pass < 96; pass++) {
            int changed = 0;
            for (int n = 0; n < count; n++) {
                int i = columns[n];
                if (queued != null) queued[i] = false;
                int x = i % side;
                int z = i / side;
                int level = top[i];
                for (int row = Math.max(0, z - 1); row <= Math.min(side - 1, z + 1); row++) {
                    int end = row * side + Math.min(side - 1, x + 1);
                    for (int j = row * side + Math.max(0, x - 1); j <= end; j++) {
                        int barrier = Math.max(ground[j], top[j]);
                        if (fixed != null) barrier = Math.max(barrier, fixed[j]);
                        level = Math.min(level, barrier);
                    }
                }
                if (level < top[i]) {
                    columns[changed] = i;
                    next[changed++] = level;
                }
            }
            if (changed == 0) return;
            for (int n = 0; n < changed; n++) top[columns[n]] = next[n];
            // Only a neighbour of a lowered barrier can change on the next simultaneous pass.
            if (queued == null) queued = new boolean[top.length];
            count = 0;
            for (int n = 0; n < changed; n++) {
                int i = columns[n];
                int barrier = Math.max(ground[i], top[i]);
                if (fixed != null) barrier = Math.max(barrier, fixed[i]);
                int x = i % side;
                int z = i / side;
                for (int row = Math.max(0, z - 1); row <= Math.min(side - 1, z + 1); row++) {
                    int end = row * side + Math.min(side - 1, x + 1);
                    for (int j = row * side + Math.max(0, x - 1); j <= end; j++) {
                        if (!queued[j] && top[j] > barrier) {
                            queued[j] = true;
                            next[count++] = j;
                        }
                    }
                }
            }
            if (count == 0) return;
            int[] swap = columns;
            columns = next;
            next = swap;
        }
    }

    /** Small per-thread LRU for the two large water grids. The limit covers all seeds combined. */
    public static final class RegionCache<T> {

        @FunctionalInterface
        public interface Factory<T> {

            T create(long seed, int originX, int originZ);
        }

        private static final class Grid<T> {

            final long seed;
            final int x, z;
            final T value;

            Grid(long seed, int x, int z, T value) {
                this.seed = seed;
                this.x = x;
                this.z = z;
                this.value = value;
            }
        }

        private final int size, capacity;
        private final Factory<T> factory;
        private final ArrayList<Grid<T>> grids;

        public RegionCache(int size, int capacity, Factory<T> factory) {
            if (size <= 0 || capacity <= 0) throw new IllegalArgumentException("Empty terrain cache");
            this.size = size;
            this.capacity = capacity;
            this.factory = factory;
            grids = new ArrayList<>(capacity);
        }

        public T at(long seed, int x, int z) {
            int ox = Math.floorDiv(x, size) * size;
            int oz = Math.floorDiv(z, size) * size;
            for (int i = 0; i < grids.size(); i++) {
                Grid<T> grid = grids.get(i);
                if (grid.seed == seed && grid.x == ox && grid.z == oz) {
                    if (i > 0) grids.add(0, grids.remove(i));
                    return grid.value;
                }
            }
            T value = factory.create(seed, ox, oz);
            if (grids.size() == capacity) grids.remove(capacity - 1);
            grids.add(0, new Grid<>(seed, ox, oz, value));
            return value;
        }
    }

    /**
     * 名册下标 → 振幅乘子（与 {@code ProsperityWorldGenerator.weightForRosterIndex} 同一形状：
     * 越界/缺席一律回退默认档，<b>不</b>写"某个群系 ⇒ 抑制"的身份等值判断）。
     */
    public static double reliefAmplitudeForRosterIndex(int index) {
        return index >= 0 && index < RELIEF_AMPLITUDE_BY_ROSTER.length ? RELIEF_AMPLITUDE_BY_ROSTER[index]
            : DEFAULT_RELIEF_AMPLITUDE;
    }

    // ═══ P18 T3（plan §3.6）：群系间振幅硬切换 → 11×11 smoothstep 核平滑连续场 ═══
    //
    // 改造前 {@code heightAtWithReliefTier} 对 RELIEF 档表做<b>逐列直接下标</b>查询：相邻粗格群系不同时
    // 振幅乘子在 4 方块内硬跳（最坏 森1.70 ↔ 沼0.40 = 4.25×），是沼泽悬崖的主因。本节把取数换成
    // {@link #ampAt(long, int, int)}：粗格档值经 smoothstep 紧支核加权成连续场，硬跳变摊成 40-60 格渐变。
    // <b>契约全部不动</b>：heightAt 签名、同 seed 纯函数、值域 [40,110] 钳制、四族共用同一出口；
    // 只改"群系振幅"这一档的内部来源（zone 乘子 / 波长 / 域盐 / BASE / clamp 原样）。

    /** smoothstep 核半径（<b>粗格</b>单位；plan §3.6 定 5 ⇒ 核直径 11 粗格 = 44 方块）。 */
    private static final int AMP_KERNEL_RADIUS = 5;

    /**
     * 每线程每 seed 的粗格 <b>amp 终值</b>缓存上限（防内存无限增长）。超限<b>整表清空</b>：
     * amp 是 (seed, 粗格) 的纯函数，清空后按需重算值不变（无 LRU 顺序复杂度，也不引入第二真值）。
     * <b>v1.20.40（P19 U8）两处改判，读数零变化</b>：
     * ① 本表从"缓粗格档值、逐列 69 次查表加权"改为<b>缓粗格 amp 终值</b>——ampAt 的核中心 =
     * 列所在粗格、核偏移固定、各粗格档值只依赖 (seed, 该粗格)，故同一粗格内所有列的 amp
     * <b>数学恒等</b>（旧代码只是对每列重复求同一个和），缓存终值与旧逐列加权<b>逐位相同</b>
     * （MicroProfile 实测 2.09µs/列 → 0.03µs/列）；
     * ② 容量 16384 → 65536：实测（GenBenchCheck 4096 chunk 连续域）16384 档每 seed 触整清，
     * 整清后的再取数全走身份短命链（≈1.8µs/次，见 {@link #chainRosterIndexAt}），表现为
     * chunk 耗时锯齿；65536 格 = 1024×1024 方块工作集，单机连续生成域内零淘汰，仍是固定上限
     * （淘汰有界纪律不变）。
     */
    private static final int AMP_CELL_CACHE_CAP = 65536;

    /** 核参与格点（i²+j²&lt;r²；d=r 的格点 smoothstep 权重恰为 0，不入表）——共 69 点。 */
    private static final int[] AMP_KERNEL_DX;
    private static final int[] AMP_KERNEL_DZ;
    /**
     * 归一核权（Σw = 1）。<b>全 1 档场 ⇒ ampAt == 1.0（构造性凭据）</b>：未装配/EMPTY 降级 JVM
     * （身份恒 -1 → 默认档 1.0）下，核平滑后的振幅与改造前<b>逐位相同</b>，P17 之前的
     * "默认口径"语义原样保留。
     */
    private static final double[] AMP_KERNEL_W;

    static {
        final int r = AMP_KERNEL_RADIUS;
        final int rr = r * r;
        int n = 0;
        for (int i = -r; i <= r; i++) {
            for (int j = -r; j <= r; j++) {
                if (i * i + j * j < rr) {
                    n++;
                }
            }
        }
        AMP_KERNEL_DX = new int[n];
        AMP_KERNEL_DZ = new int[n];
        AMP_KERNEL_W = new double[n];
        double wSum = 0.0D;
        int k = 0;
        for (int i = -r; i <= r; i++) {
            for (int j = -r; j <= r; j++) {
                final int d2 = i * i + j * j;
                if (d2 >= rr) {
                    continue;
                }
                // plan §3.6：d = √(i²+j²) ≤ 5 参与，w = s(1 - d/5)、s(t) = t²(3-2t)
                final double t = 1.0D - Math.sqrt(d2) / r;
                final double w = t * t * (3.0D - 2.0D * t);
                AMP_KERNEL_DX[k] = i;
                AMP_KERNEL_DZ[k] = j;
                AMP_KERNEL_W[k] = w;
                wSum += w;
                k++;
            }
        }
        for (k = 0; k < n; k++) {
            AMP_KERNEL_W[k] /= wSum;
        }
    }

    /**
     * 粗格 <b>amp 终值</b>缓存（线程私有：GenLayer 链 + vanilla IntCache 均<b>非线程安全</b>，
     * 现状的"每调用一条短命链"纪律本来就是单线程域——缓存沿用同一纪律且以 ThreadLocal 结构上
     * 杜绝跨线程共享）。<b>P24-C2（v1.20.47）由两层 {@code HashMap<Long,…>} 改直接映射定长槽表</b>：
     * key = (worldSeed, cellX, cellZ) 全字段精确比较进槽，冲突即覆盖淘汰（下标 = splitmix 散列，
     * 与 {@code GTSRVoronoiRiverField.slotIndex} 同口径，散列只决定淘汰分布、不构成真值）。
     * 值为该粗格的 ampAt 终值（P19 U8 起由"档乘子"改判，见 {@link #AMP_CELL_CACHE_CAP} 注释——
     * 同一粗格内所有列 amp 恒等，缓存终值逐位等价）。省掉 {@code Long} 装箱与两层 HashMap 查找
     * （原热路径每列 2 次查表 + 1 次装箱）。
     */
    private static final ThreadLocal<CellDblSlot[]> AMP_CELL_CACHE = ThreadLocal
        .withInitial(() -> cellDblSlots(AMP_CELL_CACHE_CAP));

    /**
     * (x,z) 列的<b>群系振幅连续场</b>（P18 T3 新增，plan §3.6）：包含 (x,z) 的 relief 粗格
     * （1:4，{@link GTSRGenLayerChain#COARSE_BLOCK_SHIFT}，与身份面同一条 coarse 层）为核中心，
     * 11×11 邻域 smoothstep 紧支核（{@link #AMP_KERNEL_RADIUS}=5 粗格）加权各粗格的
     * {@link #RELIEF_AMPLITUDE_BY_ROSTER} 档值，Σw 归一。
     * <p>
     * <b>纯函数与取数纪律（与改造前路径完全同源）</b>：
     * <ul>
     * <li>单粗格档值 = {@code reliefAmplitudeForRosterIndex(chainRosterIndexAt(worldSeed, 粗格))}——
     * seed 组合 / 盐 / 维 key / coarse 面与 P17 的三参 {@code heightAt} 内联取数<b>逐字同一</b>
     * （CHAIN_SEED_SALT 的三处字面量现状不扩大）；粗格身份走 {@link #chainRosterIndexAt} 的
     * 单一份共享 memo（P19 U8 起本类三处同式取数合并为一份，消"每格 × 缓存份数"的短命链重复）；</li>
     * <li><b>性能（P19 U8 改判）</b>：核中心 = 列所在粗格 ⇒ 同一粗格内所有列的 amp 数学恒等，
     * 本方法缓存<b>粗格 amp 终值</b>（{@link #AMP_CELL_CACHE}，见容量注释①）——每列 1 次查表，
     * 未命中才做一次 69 点核加权；命中/未命中两条路对同一列给出<b>逐位相同</b>的 double；</li>
     * <li>取值域 [{@code RELIEF_AMPLITUDE_BY_ROSTER} 的 min, max]（核是凸组合）⇒ 平滑只收窄
     * 振幅分布，不可能把任何列推出改造前的钳制带；</li>
     * <li><b>账本时点假设</b>：缓存值反映首次求值时的名册账本。生产路径账本在 mod init 期定型、
     * worldgen 之后开始，假设恒成立；离线判据必须在触 ampAt <b>之前</b>完成
     * {@code recordAllocation}（同 seed 先无账本后有账本地查会命中无账本期的缓存——P18 T3 初跑
     * 实证过一次假红）。{@code P17TerrainReliefCheck} 的 RELIEF 组现序是"显式档复算"（不触身份面）
     * 先于 sourceGroup 的账本装配——该组读数在 T3 后退化为无账本默认口径，属 T8 重钉对象
     * （重钉形态：先装配账本再采样，或按 ampAt 场归因）。</li>
     * </ul>
     */
    public static double ampAt(long worldSeed, int x, int z) {
        final int cellX = x >> GTSRGenLayerChain.COARSE_BLOCK_SHIFT;
        final int cellZ = z >> GTSRGenLayerChain.COARSE_BLOCK_SHIFT;
        final CellDblSlot[] slots = AMP_CELL_CACHE.get();
        final CellDblSlot slot = slots[cellSlotIndex(worldSeed, cellX, cellZ, AMP_CELL_CACHE_CAP - 1)];
        if (slot.valid && slot.seed == worldSeed && slot.cx == cellX && slot.cz == cellZ) {
            return slot.val;
        }
        double amp = 0.0D;
        double uniformTier = Double.NaN;
        boolean uniform = true;
        for (int k = 0; k < AMP_KERNEL_DX.length; k++) {
            final double v = reliefAmplitudeForRosterIndex(
                chainRosterIndexAt(worldSeed, cellX + AMP_KERNEL_DX[k], cellZ + AMP_KERNEL_DZ[k]));
            if (k == 0) {
                uniformTier = v;
            } else if (v != uniformTier) {
                uniform = false;
            }
            amp += AMP_KERNEL_W[k] * v;
        }
        // 邻域全同档 ⇒ 加权和数学上恒等于该档值；直接返回避免 Σ(w_k/wSum) 的 ulp 级浮点误差，
        // 使群系腹地与未装配/EMPTY 降级口径（全默认档 1.0）和 P17 硬查表<b>逐位相同</b>。
        final double result = uniform ? uniformTier : amp;
        slot.seed = worldSeed;
        slot.cx = cellX;
        slot.cz = cellZ;
        slot.val = result;
        slot.valid = true;
        return result;
    }

    /**
     * coarse 身份链的<b>单一份共享 memo</b>（P19 U8 性能批新增；公开供 TerrainVariants /
     * ruins.DensityField 复用，消此前 amp/roster/变体三处各自为政的同式短命链取数）。
     * 取数式与本类既有注释口径<b>逐字同一</b>：
     * {@code GTSRGenLayerRosterFace.rosterIndexAt(worldSeed ^ CHAIN_SEED_SALT,
     * GTSRBiomeAuthority.DIM_KEY_PROSPERITY, cellX << COARSE_BLOCK_SHIFT, cellZ << COARSE_BLOCK_SHIFT)}
     * ——同 seed 同粗格必得同 int，缓存只是记忆化，不构成第二真值；账本时点假设与 {@link #ampAt}
     * 注释同款。容量 {@link #CHAIN_CELL_CACHE_CAP}（固定上限，冲突即覆盖淘汰、重算值不变），
     * 线程私有（GenLayer 链与 vanilla IntCache 均非线程安全的既有纪律）。
     * <b>P24-C2：同 {@link #ampAt} 改直接映射定长槽表</b>（消 {@code Long} 装箱与两层 HashMap）。
     */
    public static int chainRosterIndexAt(long worldSeed, int cellX, int cellZ) {
        final CellIntSlot[] slots = CHAIN_CELL_CACHE.get();
        final CellIntSlot slot = slots[cellSlotIndex(worldSeed, cellX, cellZ, CHAIN_CELL_CACHE_CAP - 1)];
        if (!(slot.valid && slot.seed == worldSeed && slot.cx == cellX && slot.cz == cellZ)) {
            slot.seed = worldSeed;
            slot.cx = cellX;
            slot.cz = cellZ;
            slot.val = GTSRGenLayerRosterFace.rosterIndexAt(
                worldSeed ^ CHAIN_SEED_SALT,
                GTSRBiomeAuthority.DIM_KEY_PROSPERITY,
                cellX << GTSRGenLayerChain.COARSE_BLOCK_SHIFT,
                cellZ << GTSRGenLayerChain.COARSE_BLOCK_SHIFT);
            slot.valid = true;
        }
        return slot.val;
    }

    /** 共享身份 memo 的粗格数上限（= 65536 格 = 1024×1024 方块工作集；同 {@link #AMP_CELL_CACHE_CAP} 口径）。 */
    private static final int CHAIN_CELL_CACHE_CAP = 65536;

    private static final ThreadLocal<CellIntSlot[]> CHAIN_CELL_CACHE = ThreadLocal
        .withInitial(() -> cellIntSlots(CHAIN_CELL_CACHE_CAP));

    /** 粗格双精度槽（P24-C2：ampAt 的 amp 终值）。 */
    private static final class CellDblSlot {

        long seed;
        int cx;
        int cz;
        boolean valid;
        double val;
    }

    /** 粗格整型槽（P24-C2：chainRosterIndexAt 的名册下标）。 */
    private static final class CellIntSlot {

        long seed;
        int cx;
        int cz;
        boolean valid;
        int val;
    }

    private static CellDblSlot[] cellDblSlots(int cap) {
        final CellDblSlot[] a = new CellDblSlot[cap];
        for (int i = 0; i < cap; i++) {
            a[i] = new CellDblSlot();
        }
        return a;
    }

    private static CellIntSlot[] cellIntSlots(int cap) {
        final CellIntSlot[] a = new CellIntSlot[cap];
        for (int i = 0; i < cap; i++) {
            a[i] = new CellIntSlot();
        }
        return a;
    }

    /**
     * (seed, cellX, cellZ) → 槽下标（P24-C2；splitmix 终混取高位，与
     * {@code GTSRVoronoiRiverField.slotIndex} 同式/同口径 —— 散列只决定直接映射表的淘汰分布，
     * 正确性只靠槽内全键精确比较）。<b>包内共享</b>：{@code TerrainVariants.weightsAt} 的同口径槽表复用本式。
     */
    static int cellSlotIndex(long worldSeed, int cellX, int cellZ, int mask) {
        long k = worldSeed ^ (cellX * 0x9E3779B97F4A7C15L) ^ (cellZ * 0xC2B2AE3D27D4EB4FL);
        k ^= k >>> 33;
        k *= 0xFF51AFD7ED558CCDL;
        k ^= k >>> 33;
        return (int) (k >>> 40) & mask;
    }

    // ═══ P18 T4（plan §3.2）：河谷压低链并入 heightCore ═══
    //
    // 在 T3 的 amp 平滑结果 h0 之后追加河谷链。v1.20.40（P19 plan §A.1）起为 <b>两段式</b>：
    // 外段 e1 = clamp(1 − s/VALLEY_LEVEL, 0, 1) 把 h0 压向 poolLevel+RIM_EPS（贴水缓坡谷带）、
    // 内段 s ≥ S_ERODE 向 bedFromPool 二次 lerp（s=WET_MIN 收完）；水面/床锚 = 河流场
    // poolLevelAt 的分段池水位（P19 §C），低地防抬升与 [40,110] 钳制语义不变。
    // <b>契约红线全部不动</b>：签名 / 同 seed 纯函数 / 值域 / 四族共用（PlacementGate.groundFn
    // 直引自动获得河谷压低——结构接地随河谷下沉，这是设计意图）。s = 0 的列（河谷外）
    // 一步短路，零河流成本。

    /**
     * 河谷链的名册下标缓存（线程私有，key = (worldSeed, 粗格)。<b>v1.20.40（P19 U8）改判</b>：
     * 本表与 ampAt 的身份取数原是两份各自为政的同式 memo——现合并为 {@link #chainRosterIndexAt}
     * 单一份共享 memo（TerrainVariants / DensityField 同此），本方法保留为 heightCore 内的
     * 就地取数名，取数路径不变；账本时点假设与 ampAt 注释同款。
     */
    private static int rosterIndexCached(long worldSeed, int x, int z) {
        return chainRosterIndexAt(
            worldSeed,
            x >> GTSRGenLayerChain.COARSE_BLOCK_SHIFT,
            z >> GTSRGenLayerChain.COARSE_BLOCK_SHIFT);
    }

    /**
     * (x,z) 列的地表实体高度（最高实体方块的 y）。<b>生产唯一入口</b>。
     * 两个调用点必须传<b>同一</b> seed：{@code World.getSeed()}（不含 def.seedSalt）——
     * ChunkProviderProsperityRuins 与 CityPlanner/CityPlan 均如此（契约见类注释）。
     * <p>
     * <b>P3（plan §5 P3 / §2.1 L2）</b>：噪声内核 {@code valueNoise} 已上收到
     * {@link GTSRWorldgenHash#valueNoise(long, double, double)} 一份（与 dim79 侧逐字符等价）。
     * <b>P17 S-A</b>：本方法在 P3 的基础上多了一步"身份 → 振幅档"的取数（见类注释的红线证法），
     * 波长 / 域盐 / BASE / clamp 全部保持原值；P3 合并前后"逐点一致"的口径由
     * {@code tools/dim1/SurfaceYParityCheck} 的 SITE 摘要继续钉（BASE 快照随本轮重录）。
     * <p>
     * <b>P18 T3（plan §3.6）</b>："身份 → 振幅档"的一步由<b>逐列直接下标</b>改为
     * {@link #ampAt(long, int, int)} 平滑场（类注释 P18 节）；签名 / 纯函数 / 值域 / 四族共用
     * 契约不变。
     */
    public static int heightAt(long worldSeed, int x, int z) {
        return heightAtMemoized(worldSeed, x, z);
    }

    /**
     * heightAt 的<b>列级 memo</b>（P19 U8 性能批，plan §J/U6 遗留"isSanzuColumn 含 heightAt 整链
     * 每次完整求值"的消重面）：heightCore 是 (worldSeed, x, z) 的纯函数 ⇒ 同列重复调用（生产
     * populate 链同一列经 generateTerrain / GTSRRiverPlacer / fillSanzuLakes / fillSwampPools /
     * isSanzuColumn 重复求值 4-5 次）逐位同值，缓存只是记忆化，不构成第二真值。
     * 结构：ThreadLocal <b>直接映射</b>定长表（{@link #HEIGHT_MEMO_CAP}，按 (seed,x,z) 精确键，
     * 冲突即覆盖淘汰——容量有界、无需清空逻辑）；账本时点假设与 ampAt 注释同款（首求值定型）。
     * 无重入：heightCore 内部不回调 heightAt（endFaceBed/strengthAt 等只走河流场侧）。
     */
    private static int heightAtMemoized(long worldSeed, int x, int z) {
        final int idx = heightMemoIndex(worldSeed, x, z);
        final long[] seeds = HEIGHT_MEMO_SEED.get();
        // Empty slots are all zeroes. A valid height is always at least MIN_HEIGHT, even at seed 0, (0,0).
        if (seeds[idx] == worldSeed && HEIGHT_MEMO_X.get()[idx] == x
            && HEIGHT_MEMO_Z.get()[idx] == z
            && HEIGHT_MEMO_VAL.get()[idx] != 0) {
            return HEIGHT_MEMO_VAL.get()[idx];
        }
        final int y = heightCore(worldSeed, x, z);
        seeds[idx] = worldSeed;
        HEIGHT_MEMO_X.get()[idx] = x;
        HEIGHT_MEMO_Z.get()[idx] = z;
        HEIGHT_MEMO_VAL.get()[idx] = y;
        return y;
    }

    /** 列级 memo 容量（直接映射、定长 = 容量天然有界；2048 槽 > 生产单 chunk 工作集 18×18+环）。 */
    private static final int HEIGHT_MEMO_CAP = 2048;
    private static final ThreadLocal<long[]> HEIGHT_MEMO_SEED = ThreadLocal
        .withInitial(() -> new long[HEIGHT_MEMO_CAP]);
    private static final ThreadLocal<int[]> HEIGHT_MEMO_X = ThreadLocal.withInitial(() -> new int[HEIGHT_MEMO_CAP]);
    private static final ThreadLocal<int[]> HEIGHT_MEMO_Z = ThreadLocal.withInitial(() -> new int[HEIGHT_MEMO_CAP]);
    private static final ThreadLocal<int[]> HEIGHT_MEMO_VAL = ThreadLocal.withInitial(() -> new int[HEIGHT_MEMO_CAP]);

    /** (seed,x,z) → 槽下标（splitmix 终混取高位；任何确定性散列都可，正确性与下标无关）。 */
    private static int heightMemoIndex(long worldSeed, int x, int z) {
        long k = worldSeed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        k ^= k >>> 33;
        k *= 0xFF51AFD7ED558CCDL;
        k ^= k >>> 33;
        return (int) (k >>> 40) & (HEIGHT_MEMO_CAP - 1);
    }

    /**
     * 身份档显式形态（<b>签名保留口</b>）。
     * <p>
     * <b>P17 语义（已废止）</b>：本方法曾是"三参出口解析身份 → 转调本方法"的目标，rosterIndex
     * 直接选振幅档，离线判据借此用一段算术批量复算四群系高程分布。
     * <b>P18 T3（plan §3.6 / §5 契约）改判</b>：振幅取数改为 {@link #ampAt(long, int, int)}
     * 平滑场后，(x,z) 列的振幅由邻域粗格<b>共同</b>决定，单点 rosterIndex 不再是充分的显式化
     * 参数——本方法与 {@link #heightAt(long, int, int)} 现在转调<b>同一个</b> {@link #heightCore}，
     * <b>rosterIndex 入参被忽略</b>（保留签名是为了 GTSRRiverPlacer / P17RiverNetworkCheck 等
     * 既有调用面零改动；它们传入的档值不再参与振幅）。"三参 == 显式形态"的逐位一致性由构造
     * 保证（两个出口同一函数体），仍可被 {@code P17TerrainReliefCheck} 的 SOURCE 组钉住；
     * 按<b>显式档</b>复算四群系高程分布的旧口径随 RELIEF 组一起在 T8 重钉。
     *
     * @param rosterIndex P18 起不再参与高度计算（见上）；保留签名兼容既有调用面
     */
    public static int heightAtWithReliefTier(long worldSeed, int x, int z, int rosterIndex) {
        return heightAtMemoized(worldSeed, x, z);
    }

    /**
     * 唯一高度算术体（P18 起三参出口与显式形态公共的核心；改造前是
     * {@code heightAtWithReliefTier} 的函数体，振幅取数位由直接下标换成 {@link #ampAt}；
     * v1.20.39 T4 起在 amp 平滑之后追加<b>河谷压低链</b>——plan §3.2）。
     */
    private static int heightCore(long worldSeed, int x, int z) {
        return CompactSceneTerrain.heightAt(worldSeed, x, z);
    }

    /** Columns with a rock ceiling above traversable air cannot safely take deep structure footings. */
    public static boolean windArchOpeningAt(long seed, int x, int z) {
        WindArch arch = WindArch.at(seed, x, z);
        return arch != null && arch.opening(x, z, arch.rise(x, z)) > 0;
    }

    /** Original relief, river and lake chain, before any compact-scene branch; cannot call a scene planner. */
    public static int originalHeightAt(long worldSeed, int x, int z) {
        return reliefAt(worldSeed, x, z, false);
    }

    static int reliefAt(long worldSeed, int x, int z, boolean wild) {
        // P27-L（D1·2c，v1.20.50）：湖压力求值上移到振幅位之前——lakeAt 有 LAKE_MEMO 列槽
        // 记忆化 ⇒ 下方湖段（原 :616 起的巨湖压低段）复用同一值，零重扫、零新增求值序变化。
        final double lake = GTSRVoronoiRiverField.lakeAt(worldSeed, x, z);
        // 低频幅度调制（连续化保留）：波长 384，乘子 0.6..1.4
        final double zone = GTSRWorldgenHash.valueNoise(worldSeed ^ 0x5A0E5A0EL, x / 384.0D, z / 384.0D);
        // P17 S-A：再乘一档群系振幅（森 > 原 ≥ 沙 > 沼；默认档 1.0 = 改造前口径）；
        // P18 T3：该档由平滑场 ampAt 给出（plan §3.6），群系边界 40-60 格渐变、无 4.25× 硬跳。
        // ═══ P27-L（D1·2c）湖域振幅带 ═══ lake ≤ sanzuBiomeShoreAt 恒取 sanzu 振幅档
        // （RELIEF_AMPLITUDE_BY_ROSTER[4]=0.38，<b>档表单源、禁字面量</b>——GenLayer 红线约束下
        // "湖域列用 sanzu 档"的唯一等价物：核原料从身份面换成压力面）；带外
        // s01((lake−shoreAt)/LAKE_AMP_BELT_DELTA) 收敛回 ampAt——smoothstep 起点导数 0 ⇒ C1
        // 连续、shoreAt 抖动只摆动起点不造坎（2a/2b 是"把硬换个位置"，已否证）。
        // <b>构造性逐位保证</b>：① 湖水区（lake &lt; LAKE_WATER_LEVEL）短路取 sanzu 档——域内
        // 高度由湖段 min 到床/岛面 max 主导，且免 ampAt 求值（GenBench 带列成本对冲）；② 带外
        // （lake ≥ shoreAt+Δ 的两臂，含 SHORE+JITTER+Δ 快速臂——sanzuBiomeShoreAt &lt; SHORE+
        // JITTER 恒成立 ⇒ 该臂蕴含带外）<b>直接返回 ampAt 本值</b>，与改造前逐位相同（无
        // sanzuAmp+(ampAt−sanzuAmp)·1 的 ulp 漂移）；③ 抖动滩缘 [SHORE, shoreAt) 属"平面内"
        // 取 sanzu 档——平面缘由带过渡，无 4.25× 硬跳的湖版复发。
        final double sanzuAmp = RELIEF_AMPLITUDE_BY_ROSTER[4];
        final double ampBase;
        if (lake < GTSRVoronoiRiverField.LAKE_WATER_LEVEL) {
            ampBase = sanzuAmp; // waterCore 短路（2c：湖域列振幅档）
        } else if (lake >= GTSRVoronoiRiverField.SANZU_BIOME_SHORE_MAX + GTSRVoronoiRiverField.LAKE_AMP_BELT_DELTA) {
            ampBase = ampAt(worldSeed, x, z); // 带外快速臂：零额外噪声求值、逐位同改造前
        } else {
            final double shoreAt = GTSRVoronoiRiverField.sanzuBiomeShoreAt(worldSeed, x, z);
            if (lake <= shoreAt) {
                ampBase = sanzuAmp;
            } else {
                final double t = (lake - shoreAt) / GTSRVoronoiRiverField.LAKE_AMP_BELT_DELTA;
                if (t >= 1.0D) {
                    ampBase = ampAt(worldSeed, x, z); // 带外慢臂：逐位同改造前
                } else {
                    final double e = t * t * (3.0D - 2.0D * t);
                    ampBase = sanzuAmp + (ampAt(worldSeed, x, z) - sanzuAmp) * e;
                }
            }
        }
        final double amplitude = (1.0D + 0.4D * zone) * ampBase;
        // 统一缓丘：主波长 180 ±12（×1.2）+ 次波长 56 ±5.4（×1.2）
        final double h1 = GTSRWorldgenHash.valueNoise(worldSeed, x / 180.0D, z / 180.0D);
        final double h2 = GTSRWorldgenHash.valueNoise(worldSeed ^ 0x11L, x / 56.0D, z / 56.0D);
        // 细起伏：波长 17 ±1.5（不乘 relief，避免高频锯齿被放大）
        final double h3 = GTSRWorldgenHash.valueNoise(worldSeed ^ 0x22L, x / 17.0D, z / 17.0D);
        final double relief = (h1 * 10.0D + h2 * 4.5D) * RELIEF_MULT * amplitude + h3 * 1.5D;
        // ═══ P19 §H 群系内分支地形变体：h0 上注入丘陵/沙丘/夹持形态项（TerrainVariants），
        // 全软门；均匀区逐位同改造前，两段式压低/湖段/钳制语义在其下游原样作用 ═══
        final int rosterIndex = rosterIndexCached(worldSeed, x, z);
        final double s = -GTSRVoronoiRiverField.strengthAt(worldSeed, x, z, rosterIndex);
        final int h0 = TerrainVariants
            .variantAdjustment(worldSeed, x, z, rosterIndex, BASE_HEIGHT + (int) Math.round(relief), wild, s);
        int y = h0;
        if (s > 0.0D) {
            final int pool = GTSRVoronoiRiverField.poolLevelAt(worldSeed, x, z, rosterIndex);
            final double rim = pool + GTSRVoronoiRiverField.RIM_EPS;
            final double valley = GTSRVoronoiRiverField.VALLEY_LEVEL;
            // —— 外段：全谷带压向贴水缓坡（rim）——
            double lowered = h0;
            final double e1 = Math.max(0.0D, 1.0D - s / valley);
            if (e1 < 1.0D) {
                lowered = h0 * e1 + rim * (1.0D - e1);
            }
            // —— 内段：切床域（s ≥ S_ERODE）向床二次 lerp，s=WET_MIN 收完 ——
            if (s >= GTSRVoronoiRiverField.S_ERODE) {
                final double bed = GTSRVoronoiRiverField.bedFromPool(worldSeed, x, z, rosterIndex, pool);
                final double span = GTSRVoronoiRiverField.WET_MIN - GTSRVoronoiRiverField.S_ERODE;
                final double t = Math.min(1.0D, (s - GTSRVoronoiRiverField.S_ERODE) / span);
                lowered = lowered * (1.0D - t) + bed * t;
            }
            // ═══ v1.20.41 P20 S3 需求 2「看不到河床」主修：岸坡下切 ═══
            // 谷坡环（水陆过渡带，与 GTSRRiverPlacer 的滩料同一谓词 inBankBand）整段再削
            // bankCutAt（∈[BANK_CUT_DEPTH/2, BANK_CUT_DEPTH] 格），使床料在断面上成宽度出露——
            // 改造前 board 恒 1 格 ⇒ 水面贴岸、看不见河床。
            // <b>沼泽档（roster 3）豁免——v1.20.49 P26-B2 移除</b>：原豁免护的是 A7 旧档表语义
            // 「沼泽床 ∈[66.5,67.5]＝水面近地」（§5 S3 判据 3 的处置＝下切域限缩 roster ∈
            // {0,1,2,4}）；P26-B2 沼泽 bedTarget/depth 随枯竭下调（66.5/1.0→64.5/2.0）后该语义
            // 退役，批内量化复核（plan/tmp/p26-b2-readings.md）：下调后沼泽谷坡环列−床列高差
            // 中位 1.999 &lt; 2.5 格（豁免在位读数；P26 前基线 1.177）⇒ 按批2复核规则「中位
            // &lt;2.5 ⇒ 移除豁免」删去 {@code rosterIndex != 3} 条件——沼泽谷坡环与其余群系同走
            // 岸坡下切（修 u49-riverbed §3-②「沼泽岸坡不出露、砾面高台直达群系边」）。
            if (GTSRVoronoiRiverField.inBankBand(worldSeed, x, z, s)) {
                lowered -= GTSRVoronoiRiverField.bankCutAt(worldSeed, x, z);
            }
            // ═══ 残潭下挖支路（v1.20.42 P22 A1b 引入）<b>已删（P25 用户裁定退役）</b>：残潭场
            // 整体退役（"小湖泊不上枯竭河流"），枯竭语义改由 GTSRVoronoiRiverField.isDryRiverColumn
            // （D6 干河床谓词）承载；swampRiverPoolAt 与 SWAMP_RIVER_POOL_* 常量已同批删除（RVF
            // 类顶登记 + 退役段）。非潭列 lowered 逐位不变（本支路原本只减不加 ⇒ 删除后全列
            // lowered 与 v1.20.47 的非潭列逐位一致、潭列回到无潭值）。═══
            // P26-B2（v1.20.49）低地防抬升门复核（阈值不动）：沼泽河核列被门吃掉占比 0.43%、
            // 草原 20.1%——两档门内列的"原生地面−床"高差 max 均 &lt; 1 格（0.899/0.854），按批2
            // 复核规则「占比 &gt;15% 且高差 &gt;2 ⇒ 阈 1.0→0.5」两条件无一同时成立 ⇒ 阈值保持
            // 1.0 不动，读数登记 plan/tmp/p26-b2-readings.md（床料贴原生地面的观感由床档下调
            // 承担，不在本门再让步）。
            if (h0 > lowered + 1.0D) {
                y = (int) Math.round(lowered);
            }
            // Follow the same warped thalweg as the gravel bed. Leave pool drainage and the original survey alone.
            if (wild && rosterIndex != 3
                && s > GTSRVoronoiRiverField.WET_MIN
                && lake >= GTSRVoronoiRiverField.SANZU_BIOME_SHORE_MAX) {
                double depth = (s - GTSRVoronoiRiverField.WET_MIN) / (1D - GTSRVoronoiRiverField.WET_MIN);
                y -= (int) Math.round((1.5D + .45D * h2) * depth * depth * (3D - 2D * depth));
            }
        }
        if (wild && rosterIndex != 3) y += TerrainVariants.riverTerrace(worldSeed, x, z, s, lake);
        // ═══ v1.20.40（P19 plan §E）沼泽微池压低：roster 3（喷气沼泽）第二激活档。微池列
        // （独立低频 Voronoi，间隔 220、水径 8-16）压至沼泽档床再降 1（≈pool−2±0.5）——
        // 水面 = 本段池水位 pool 的贴地口径（与沼泽河同水面），回填后 1-2 层水成沼地肌理；
        // min 语义 = 低地不抬升。═══
        final double poolPressure = GTSRVoronoiRiverField.swampLakeAt(worldSeed, x, z, rosterIndex);
        // P25 微池腹地门：加 && TerrainVariants.swampInteriorAt（对齐残潭第六腿先例——A3 边缘门
        // 的粗层真值，(seed, 粗格) memo、边缘列"地形不挖/回填不灌"两侧同判）——边缘列不起微池。
        // ═══ v1.20.52 P29 C 片 C2：微池湖平面域第四肢 lake ≥ LAKE_SHORE+SANZU_BIOME_SHORE_JITTER ═══
        // 硬阈 = TerrainVariants.lakePlaneTerrainAllowedAt 门 0 域上界（口径一致）；直用局部量
        // lake（heightCore 顶部 :502 LAKE_MEMO 已算）——零新求值；平面域内微池不挖（湖滩沼泽
        // 水网根因腿之一收口）。缓入带 [SHORE+JITTER, +0.02) 内微池仍可挖但 TV 夹持已缓升
        // （~45 格带，接受——登记 plan/tmp/p29-c-readings.md）。
        // The water edge still uses the original pressure threshold. Give its exposed bank another
        // radius to reach the surrounding hillside instead of cutting directly down to the pool bed.
        double poolRadius = GTSRVoronoiRiverField.SWAMP_POOL_WATER_LEVEL;
        if (poolPressure < (wild ? 2D : 1D) * poolRadius && lake >= GTSRVoronoiRiverField.SANZU_BIOME_SHORE_MAX
            && (wild || TerrainVariants.swampInteriorAt(worldSeed, x, z))) {
            final int pool = GTSRVoronoiRiverField.poolLevelAt(worldSeed, x, z, rosterIndex);
            final double bed = GTSRVoronoiRiverField.bedFromPool(worldSeed, x, z, rosterIndex, pool) - 1.0D;
            double weight = wild ? TerrainVariants.poolBankWeight(worldSeed, x, z, poolPressure / poolRadius, s) : 1D;
            y = Math.min(y, (int) Math.round(y * (1D - weight) + bed * weight));
        }
        // ═══ v1.20.39 T5 巨湖压低（plan §3.3）：<b>P23 R1（v1.20.46 批2 S2）全域站格化</b>——
        // lakeAt 已去 trunk 门（湖独立激活），本段 trunk 门随之删除（否则带外湖无床无压低、
        // fillSanzuLakes 的 h<68 散水成灾）；湖放大（水半径 92→200 档）后压低/渐深经
        // lakeAt/lakeBedAt/lakeIslandTopAt/lakeShoreBlend 场值自动跟随（渐深 28、湖心锚 40=
        // MIN_HEIGHT 机制不动，无按旧湖半径写死的分支——核验结论），
        // <b>非河道列也压</b>——湖水区（c_lake < LAKE_WATER_LEVEL）压至渐深湖床（v1.20.40
        // P19 §D：湖滨锚=水面下 1 → 湖心锚=水面下 LAKE_CENTER_DEPTH）；湖滨带
        // [WATER, SHORE) 从湖床线性渐变回当前地形（与河谷 e 的联合 = 先河谷后巨湖、湖水区取
        // 两者之深 ⇒ e 与 bed 在湖心联合作用）。v1.20.40 起湖滨带渐变加 min 语义：与河谷/
        // 微池压低取更深者，防"河道/低地穿湖滨带被渐变抬高成坝"。═══
        // P27-L（2c）：本段的 lakeAt 求值已上移到 heightCore 顶部振幅位（LAKE_MEMO 复用，
        // 值逐位相同），此处直用局部量 lake。═══
        if (lake < GTSRVoronoiRiverField.LAKE_SHORE) {
            final double lakeBed = GTSRVoronoiRiverField.lakeBedAt(worldSeed, x, z, lake);
            if (lake < GTSRVoronoiRiverField.LAKE_WATER_LEVEL) {
                y = Math.min(y, (int) Math.round(lakeBed));
                // ═══ v1.20.41 P20 S5（plan §15.5）中心固定岛：湖段 min 压低之后<b>唯一允许的
                // 抬升支路</b>——岛域（lakeAt < LAKE_ISLAND）把地表从湖床抬到岛面 72。
                // 抬升面本身是 s01(k) 衰减（岛缘 k=0 ⇒ 值 = 湖心锚 40，与上面的床值同侧连续），
                // 故岛缘不出现单格悬崖；抬升量恒 ≤ 72 ⇒ 与 MAX_HEIGHT=180 / HEIGHT_SENTINEL=172
                // 零接触。岛外列 lakeIslandTopAt 返回 NaN 哨兵 ⇒ 本支路一步短路、零改动。═══
                final double islandTop = GTSRVoronoiRiverField.lakeIslandTopAt(worldSeed, x, z, lake);
                if (!Double.isNaN(islandTop)) {
                    y = Math.max(y, (int) Math.round(islandTop));
                }
            } else {
                // ═══ v1.20.41 P20 S5（plan §15.4 第一判据）湖滨带形状：改造前这里是
                // <b>线性</b> lerp（在环带两端各留一个折角 = "衔接生硬"的形状根因之一）。
                // 生产侧唯一出口 lakeShoreBlend 现在直接使用连续 s01 缓入缓出，去掉历史四级权重量化，
                // 环带<b>宽度不动</b>（理由见该常量的 LAKE_SHORE 注释）。min 语义原样保留 ⇒
                // 环带恒不高于本列无湖时的原地形 ⇒ "环形堤"在本式下结构上不可表示。═══
                final double q = GTSRVoronoiRiverField.lakeShoreBlend(lake);
                y = (int) Math.min(y, Math.round(lakeBed * (1.0D - q) + y * q));
            }
        }
        // 整段岸域使用含高/低频两条宽度腿的共同上界；保持岸面至少贴水线。
        // 灌水已单独收口真实水核，此钳制只塑造连贯干岸，不再负责掩盖滩域泛水。
        if (lake >= GTSRVoronoiRiverField.LAKE_WATER_LEVEL && lake < GTSRVoronoiRiverField.SANZU_BIOME_SHORE_MAX
            && lake < GTSRVoronoiRiverField.sanzuBiomeShoreAt(worldSeed, x, z)
            && y < SEA_LEVEL - 1) {
            y = SEA_LEVEL - 1;
        }
        if (wild) {
            y = TerrainVariants.shoreHeight(worldSeed, x, z, y, lake);
            y = LocalLandforms.heightAt(worldSeed, x, z, rosterIndex, y);
            y = DeepValley.heightAt(worldSeed, x, z, y);
            if (rosterIndex == 2) {
                WindArch arch = WindArch.at(worldSeed, x, z);
                if (arch != null) y += arch.rise(x, z);
            }
        }
        return y < MIN_HEIGHT ? MIN_HEIGHT : Math.min(y, MAX_HEIGHT);
    }
}
