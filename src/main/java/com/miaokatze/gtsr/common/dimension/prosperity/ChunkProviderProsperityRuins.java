// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity;

import java.util.HashMap;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;

import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.dimension.framework.BiomePlaneAccess;
import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority;
import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority.BiomeId;
import com.miaokatze.gtsr.common.dimension.framework.GTSRChunkProviderBase;
import com.miaokatze.gtsr.common.dimension.framework.GTSRSurfaceBorderBand;
import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.ChunkClampedSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.prosperity.biome.BiomeBrassWastes;
import com.miaokatze.gtsr.common.dimension.prosperity.biome.BiomeFumaroleSwamp;
import com.miaokatze.gtsr.common.dimension.prosperity.biome.BiomeGearworkForest;
import com.miaokatze.gtsr.common.dimension.prosperity.biome.BiomeRustedSteppe;
import com.miaokatze.gtsr.common.dimension.prosperity.biome.BiomeSanzuRiver;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRRiverPlacer;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.GrottoCarver;
import com.miaokatze.gtsr.main.GTSteamReborn;

/**
 * 繁荣维度地形生成器（dim1 S4b，plan §1.2 :59-65 / 02 §2 参数表；S-A1 起自然区按群系独立化）。
 * <p>
 * 地形模型 = {@link ProsperityTerrainProfile#heightAt} 高度场（全维度统一缓丘 + 低频幅度调制，
 * 模板异变简化口径，见 Profile 类注释）：每列 y=0..bedrockDepth 基岩（深度 1-4，02 §2.1
 * "基岩层 y0-4"口径）、其上 stone 填至 heightAt，以上留空气。<b>v1.20.39 T4 起 heightAt 已含
 * 河谷压低链（plan §3.2），自然水只经 populate 后置的河流水面回填出现（本类 {@link #onPopulate}
 * → GTSRRiverPlacer），generateTerrain 阶段仍零流体</b>；无洞穴/矿洞（02 §4/§5 裁剪，plan §1
 * 范围红线；<b>唯一例外 = 沼泽 {@link GrottoCarver} 地面浅洞</b>——populate 后置 carve，
 * v1.20.53 P30 II-C：纯函数选址的沼泽地表浅洞族，不走噪声洞穴管线）。
 * <p>
 * 表面与主体替换（<b>P2 起表层链上收框架</b>，S-A1 plan §12 修订 4）：generateTerrain 保持
 * stone 主体（框架 provideChunk 在 generateTerrain 之后才加载 biomes 数组，主体替换无法前移）；
 * 框架内核逐列自顶向下——首个"stone + 上方空气"裸露面落 top（meta 走 biome.field_150604_aj），
 * 其下 filler 1-2 格落 biome.fillerBlock（meta 经 {@link #fillerMetaOf} 直写），其余 stone 主体
 * 整段替换为群系 base 方块（{@link #baseBlockOf}）。本类对该链的贡献只剩一份声明式
 * {@link #spec()}（扫描主体＝stone、写 top/filler meta、整段换主体、不提前 break）与两个材质
 * 钩子；事件段、降级门、下标口径均在 {@code GTSRChunkProviderBase}。不调
 * {@code biome.genTerrainBlocks}（其 parabolic/62 带逻辑服务于原版噪声管线的 meta 现状）。
 * <p>
 * <b>高度红线</b>：地形与古代城（IWorldGenerator 通道）共用 {@link ProsperityTerrainProfile
 * #heightAt(World.getSeed(), x, z)} 同一纯函数——本类不做任何跨 chunk 方块读取；基岩带与
 * heightAt 本切片零改动。
 */
public class ChunkProviderProsperityRuins extends GTSRChunkProviderBase {

    public ChunkProviderProsperityRuins(World world, long seed) {
        super(world, seed);
    }

    /**
     * 高度场地形填充：Block[] 下标 x&lt;&lt;12 | z&lt;&lt;8 | y（S1 框架约定）。
     * 每列：基岩（y=0 恒有，1..3 按列哈希递减概率，整体深度 1-4 对齐 02 §2.1 基岩带）+
     * stone 至 heightAt（含）。
     * <p>
     * <b>P3</b>：本方法内的 {@link #bedrockTop(long,int,int)} 与 {@code ChunkProviderShatteredGrounds}
     * 的同名私有件<b>逐字符相同</b>，已并为框架件一份；哈希算法本身在
     * {@code GTSRWorldgenHash.bedrockTopHash}（本片只搬位置，不改任何数值）。
     */
    @Override
    protected void generateTerrain(int chunkX, int chunkZ, Block[] blocks, byte[] metadata,
        BiomeGenBase[] biomesForGeneration) {
        final long worldSeed = this.worldObj.getSeed();
        final int baseX = chunkX * 16;
        final int baseZ = chunkZ * 16;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                final int column = x << 12 | z << 8;
                final int height = ProsperityTerrainProfile.heightAt(worldSeed, baseX + x, baseZ + z);
                final int bedrockTop = bedrockTop(worldSeed, baseX + x, baseZ + z);
                for (int y = 0; y <= bedrockTop; y++) {
                    blocks[column | y] = Blocks.bedrock;
                }
                for (int y = bedrockTop + 1; y <= height; y++) {
                    blocks[column | y] = Blocks.stone;
                }
            }
        }
    }

    /**
     * 表层/主体替换核心（P2 起为框架 {@code GTSRChunkProviderBase.applyBiomeSurface} 的
     * <b>dim78 声明式规格 + 公开静态缝</b>）：
     * <ul>
     * <li>规格：扫描主体 {@code Blocks.stone}、top 写 {@code biome.field_150604_aj}（差异①）、
     * filler meta 查 {@link #fillerMetaOf}、filler 段以下<b>整段</b>换 {@link #baseBlockOf}
     * （差异②）、<b>不</b>提前 break（差异③，必须扫到 y=1 才能整段换主体）、不跳过悬空格；</li>
     * <li>零 World 依赖的纯数组变换由框架保证，本静态缝供
     * {@code tools/dim1/ReplaceSurfaceRuntimeCheck} / {@code SurfaceByteParityDump} /
     * {@code SurfaceDegradationCheck} / {@code SurfaceTranspositionCheck} 离线驱动同一运行时代码；</li>
     * <li>降级态（缺席群系 / 空表）是否铺表层由框架门统一决定（plan §5 P2 判据 B）：
     * 缺席列一格不写，绝不出现 plains/grass/dirt。</li>
     * </ul>
     */
    public static void applyBiomeSurface(long worldSeed, int baseX, int baseZ, Block[] blocks, byte[] metadata,
        BiomeGenBase[] biomes) {
        GTSRChunkProviderBase.applyBiomeSurface(worldSeed, baseX, baseZ, blocks, metadata, biomes, spec());
    }

    /** 本 provider 的表层规格（每次新建：{@code bodyBlock} 惰性读，避免早于 BlockLoader 定值）。 */
    private static GTSRChunkProviderBase.SurfaceSpec spec() {
        return new GTSRChunkProviderBase.SurfaceSpec(
            GTSRBiomeAuthority.DIM_KEY_PROSPERITY,
            () -> Blocks.stone,
            true,
            ChunkProviderProsperityRuins::fillerMetaOf,
            ChunkProviderProsperityRuins::baseBlockOf,
            false,
            false,
            // 水核与中心岛保留湖料；岸带按湿砾/干砂/坡岩渐混原始四族皮。
            // filler在水核外同样恢复周边料，见LakeWetBandTopSelector。
            // SurfaceSpecUnreachableCheck 的"分配点恰 1 处"计数不受影响（仍是本行一处 new）。
            new LakeWetBandTopSelector());
    }

    @Override
    protected GTSRChunkProviderBase.SurfaceSpec surfaceSpec() {
        return spec();
    }

    /**
     * L1 群系身份（两跳：实例账本 → 实际 id 反查，与 {@code ShatteredBiomes.identityOf} 同形状；
     * plan §2.1 L1「身份的唯一出口」）。返回 {@code null} = 本维名册点名不到（外来群系 /
     * 未注册实例）。第二跳仅命中账本记录的<b>实际 id</b>（{@link GTSRBiomeAuthority#actualIdOf}），
     * 不做 {@code biomeID - idStart} 减法，供离线合成实例与注册后新建实例同样可命名。
     */
    public static BiomeId identityOf(BiomeGenBase biome) {
        if (biome == null) {
            return null;
        }
        final GTSRBiomeAuthority authority = GTSRBiomeAuthority.forDimKey(GTSRBiomeAuthority.DIM_KEY_PROSPERITY);
        final GTSRBiomeAuthority.Resolution byInstance = authority.of(biome);
        if (byInstance.resolved()) {
            return byInstance.biomeId;
        }
        for (final BiomeId key : BiomeId.values()) {
            if (key.dimKey()
                .equals(GTSRBiomeAuthority.DIM_KEY_PROSPERITY) && authority.actualIdOf(key) == biome.biomeID) {
                return key;
            }
        }
        return null;
    }

    /**
     * 群系主体 base 方块映射（S-A1，plan §12 修订 4：自然区主体 stone 按群系替换为 base 方块；
     * v1.20.39 G4 地底石化，plan §3.7：四群系 wholeBody 统一改返 prosperityStone——整段同质单一变体，
     * 第二变体无消费面不做。topBlock/filler 表层链保留现状，各群系 base 壤土方块仍注册、仍作 filler）。
     * <b>P2b 起身份读面收口 L1</b>：经 {@link #identityOf} 解析为 {@link BiomeId} 后 switch——
     * 不再 {@code instanceof} 判类（plan §2.1 L1 禁止项），也不读 Chunk 保存的 byte 平面。
     * 名册点名不到（S1 平坦模板群系 / 外来群系 / 缺席实例）回退 {@link Blocks#stone}，与
     * 改造前 instanceof 未命中口径逐格一致（行为矩阵由
     * {@code tools/dim1/SurfaceBiomeMatrixCheck} 行为钉断言，逐字节回归由
     * {@code SurfaceByteParityDump} 对拍断言；wholeBody 口径变化的重钉归 v1.20.39 T8）。
     */
    private static Block baseBlockOf(BiomeGenBase biome) {
        final BiomeId key = identityOf(biome);
        if (key == null) {
            return Blocks.stone;
        }
        switch (key) {
            case RUSTED_STEPPE: {
                return BlocksGTSR.prosperityStone;
            }
            case GEARWORK_FOREST: {
                return BlocksGTSR.prosperityStone;
            }
            case BRASS_WASTES: {
                return BlocksGTSR.prosperityStone;
            }
            case FUMAROLE_SWAMP: {
                return BlocksGTSR.prosperityStone;
            }
            case SANZU_RIVER: {
                // 湖列在 provideChunk 期已认领群系，主体与 filler 同走湖自己的废岩。
                return BlocksGTSR.prosperityStone;
            }
            case WITHERED_RIVERBED: {
                // P25 D6：枯竭河床 wholeBody 同走 prosperityStone（SANZU_RIVER 同口径；同为
                // populate 后置写平面的 roster-only 群系，本分支供写平面后的离线/复算消费面）。
                return BlocksGTSR.prosperityStone;
            }
            default: {
                return Blocks.stone;
            }
        }
    }

    /**
     * filler meta 群系映射（S-A1 起独立方块族 meta 恒 0，plan §12 修订 2/4）。
     * <b>P2b 起身份读面收口 L1</b>：同 {@link #baseBlockOf} 经 {@link #identityOf} 后 switch，
     * meta <b>数值仍逐字取自各群系类的 {@code FILLER_META} 常量</b>（群系侧单一真值，本方法
     * 只做"身份 → 常量"的选取，不复制数值）；名册点名不到回退 meta 0，与改造前 instanceof
     * 未命中口径一致。表与群系常量的对应关系由 {@code tools/dim1/SurfaceBiomeMatrixCheck}
     * 的<b>行为钉</b>（真实表层链输出逐格对账）钉住，不再是源码文本钉。
     */
    private static int fillerMetaOf(BiomeGenBase biome) {
        final BiomeId key = identityOf(biome);
        if (key == null) {
            return 0;
        }
        switch (key) {
            case RUSTED_STEPPE: {
                return BiomeRustedSteppe.FILLER_META;
            }
            case GEARWORK_FOREST: {
                return BiomeGearworkForest.FILLER_META;
            }
            case BRASS_WASTES: {
                return BiomeBrassWastes.FILLER_META;
            }
            case FUMAROLE_SWAMP: {
                return BiomeFumaroleSwamp.FILLER_META;
            }
            case SANZU_RIVER: {
                return BiomeSanzuRiver.FILLER_META;
            }
            default: {
                return 0;
            }
        }
    }

    /**
     * populate 钩子（<b>= dim78 河流水面回填的唯一生产入口</b>，v1.20.39 T4 起按 plan §3.2
     * 接 {@link GTSRRiverPlacer} 新河流场：水面回填（s≥WET_MIN 且 h1&lt;SEA_LEVEL 置水至
     * y=67）/ riverStyle 档表（浅滩·干谷断流·沼地河）/ 瀑布落差列处理 / 河床料铺放；
     * <b>T5 起追加巨湖回填与遗忘之川群系指派</b>，见 {@link #fillSanzuLakes} 与
     * {@link #assignSanzuRiverBiome}；<b>v1.20.40 P19 §E 起追加沼泽微池回填</b>
     * （{@link #fillSwampPools}）、§I 起全部水体 = 深渊执念（{@link GTSRRiverPlacer#waterMaterial()}，
     * 视觉色由 BlockAbyssalFluid.colorMultiplier 按群系分档）——后置链序 plan §5：水面回填 →
     * 巨湖回填 → 微池回填 → sanzu 写平面 → <b>沼泽浅洞 carve</b>（v1.20.53 P30 II-C，
     * {@link GrottoCarver#carve}——表层替换与全部置水通道落定之后再开口：洞腔空气/潭水/洞草
     * 只依赖 {@link GrottoCarver} 的纯函数谓词，任一 chunk 可独立重算，与既有水体通道互不干扰）
     * → decorate（decorate 在本方法返回之后才由 GameRegistry.generateWorld 驱动，写入当趟生效）。
     * <p>
     * <b>为什么只能挂在这里</b>（P17-Q2 裁决，码据见 {@link GTSRRiverPlacer} 类注释）：框架表层内核
     * {@code GTSRChunkProviderBase.applyBiomeSurface} 的列门是「本格须为主体方块」({{@code :348})+
     * 「上方须为空气或空槽」（{@code :352} 与 {@code isAirOrEmpty:90-92}）——在
     * {@link #generateTerrain} 阶段往裸数组里灌水会让"水在 stone 之上"的那些列<b>整列不铺表层、
     * 不换主体</b>（P17-B 码据）。那是三份表层字节对拍（{@code SurfaceByteParityDump} /
     * {@code SurfaceDegradationCheck} / {@code SurfaceTranspositionCheck}）的口径面，本片<b>一字未动</b>。
     * 故水只能在 Chunk 组装、表层替换之后写，本方法是 dim78 唯一那个钩子（框架 {@code populate}
     * 只转调它，形与 dim79 侧 {@code ChunkProviderShatteredGrounds:109} 的装饰挂点同构）。
     * <p>
     * <b>不消费 {@code random} 参数</b>：河流与 sanzu 的全部判定走 {@link GTSRVoronoiRiverField} 的
     * 纯函数（必须"任一 chunk 可独立重算"才接得上跨 chunk 的河道），因此本方法一处都不碰
     * {@code this.rand} ⇒ 既有 rand 取数序一字不变，兄弟挂点（结构/装饰在
     * {@code GameRegistry.generateWorld} 阶段、<b>晚于</b>本方法）看到的世界状态只多了"河/湖/sanzu"。
     * <p>
     * 与四族同源：本方法不新算任何高度——断面用的地表就是
     * {@link ProsperityTerrainProfile#heightAt}（与 {@link #generateTerrain} 同一算式，且已含
     * 河谷压低与巨湖压低链）。
     */
    @Override
    protected void onPopulate(Random random, int chunkX, int chunkZ) {
        final long worldSeed = this.worldObj.getSeed();
        final BlockSink sink = new ChunkClampedSink(this.worldObj, chunkX, chunkZ);
        GTSRRiverPlacer.place(this.worldObj, worldSeed, chunkX, chunkZ, sink);
        fillSanzuLakes(worldSeed, chunkX, chunkZ, sink);
        boolean wild = !CompactSceneTerrain.reservedChunk(worldSeed, chunkX, chunkZ);
        fillSwampPools(worldSeed, chunkX, chunkZ, sink, wild);
        assignSanzuRiverBiome(worldSeed, chunkX, chunkZ, wild ? sink : null);
        assignWitheredRiverbedBiome(worldSeed, chunkX, chunkZ);
        // v1.20.53 P30 II-C：沼泽地面浅洞——后置链末段 carve（洞腔/潭/草全走 GrottoCarver 纯函数）
        GrottoCarver.carve(this.worldObj, worldSeed, chunkX, chunkZ, sink);
    }

    // ═════════════════ v1.20.39 T5（plan §3.3）：巨湖回填 + 遗忘之川指派 ═════════════════

    /** 巨湖回填观察窗口（chunk 数；与 GTSRRiverPlacer 的 256 口径同款量级，单独一条 lake 行）。 */
    private static final int LAKE_LOG_WINDOW_CHUNKS = 1024;

    private static final AtomicLong LAKE_CHUNKS_SERVED = new AtomicLong();
    private static final AtomicLong LAKE_WATER_CELLS = new AtomicLong();
    /** v1.20.41 P20 S5：已写岛底柱的<b>列数</b>（每湖 5 柱 × 3×3 = 45 列量级，供 §15.6 判据 3 取数）。 */
    private static final AtomicLong LAKE_PILLAR_COLUMNS = new AtomicLong();
    /** v1.20.41 P20 S5：岛底柱实际<b>写入的方块格数</b>（口径 = 本地表之上的部分，见 {@link #fillSanzuLakes}）。 */
    private static final AtomicLong LAKE_PILLAR_CELLS = new AtomicLong();
    /** 沼泽微池回填观察（v1.20.40 P19 §E；窗口与巨湖行同款）。 */
    private static final AtomicLong SWAMP_CHUNKS_SERVED = new AtomicLong();
    private static final AtomicLong SWAMP_WATER_CELLS = new AtomicLong();
    /**
     * v1.20.41 P20 S5：沼泽三档 + NONE 的"<b>实际送水</b>列数"分桶累计（下标 =
     * {@code TerrainVariants.SWAMP_TIER_NONE/POOL/DEEP/MARSH} 的 int 值）。与
     * {@link #SWAMP_WATER_CELLS}（水格数）互补：本表回答"哪一档真的被灌到了"，
     * 是 §21-F 三档分布位移的复测取数口。
     */
    private static final AtomicLong[] SWAMP_TIER_WATERED_COLS = { new AtomicLong(), new AtomicLong(), new AtomicLong(),
        new AtomicLong() };

    /**
     * <b>湖滨湿带的表层选择器</b>（v1.20.41 P20 S5，plan §15.4 第三条形态「湿带：水陆之间一条
     * <b>不积水</b>的半湿表层带」）。
     * <p>
     * <b>它是 P20 S1 混合带的包装层，不是第二真值</b>——这是 §15.4「复用 S1 的表层钩子出口
     * （{@code SurfaceTopSelector}），不得另起第二真值」的落地形态：
     * <ol>
     * <li>群系交界的<b>皮肤选择</b>逻辑一行都不在此重写：本类第一个动作就是
     * {@link GTSRSurfaceBorderBand#forChunk} 拿到 S1 那份 selector，并把每一列<b>原样委托</b>给它；
     * 委托结果在本类眼里只是"这一列 S1 会铺什么"，湿带只在 S1 答案之上做一次<b>范围极窄的改派</b>
     * （判据 = {@link GTSRVoronoiRiverField#lakeWetBandAt}，三门：湖滨带内 + 地表贴水 +
     * 不深于水面 2 格）。域外的列 ⇒ 逐字返回委托结果 ⇒ 与框架默认路径逐字节相同。
     * <b>P22 A2b（G3）改写上句的判据</b>：三门布尔谓词换成同包内
     * {@link LakeWetBandTopSelector#wetBandGravelAt}——核心（三门全真）恒砾一字不动，仅在各门
     * 外缘加五档噪声覆盖率外檐（A2a 读数：布尔边 ⇒ 外缘 100% 材质阶跃）；
     * {@code lakeWetBandAt} 本体仍是河流场的公开谓词（消费面 = 本包装层核心 + 离线探针）。</li>
     * <li>改派只取<b>同维名册内已注册的方块</b>（{@link BlocksGTSR#prosperityRiverGravel}
     * 即 {@code GTSRRiverPlacer} 现有的河滩料；<b>P26-B3（D3·c3）追加第二改派料
     * {@link BlocksGTSR#prosperitySilicaSand}（干滩档，先于湿砾檐裁定，判定
     * {@link LakeWetBandTopSelector#dryBeachSandAt}）</b>；<b>P29-B2（D3，v1.20.52）追加
     * 第三改派料 {@link BlocksGTSR#prosperityStone}（滩坡上半废岩档，硅砂档后裁定，判定
     * {@link LakeWetBandTopSelector#shoreSlopeStoneAt}）</b>——三料均零新方块（H-4 ⇒ 名册读数
     * 不变），也不引入 plains/grass/dirt（S1 降级口径的强条件仍然成立）。</li>
     * <li>框架侧那条"spec.topSelector == null ⇒ 走 {@code forChunk} 默认"的解析序
     * （{@code GTSRChunkProviderBase.applyBiomeSurface:394}）<b>不被绕过、只被前移</b>：
     * 本类替框架调了同一次 {@code forChunk}，入参（dimKey / 未掺盐 worldSeed / baseX / baseZ）
     * 与框架那行逐字同值 ⇒ 两条路只会剩一条生效，不会同时存在两份混合带实现。</li>
     * </ol>
     * <p>
     * <b>为什么 delegate 是懒绑定的</b>：{@code SurfaceSpec} 由 {@code surfaceSpec()} <b>每 chunk
     * 新建一份</b>（{@code GTSRChunkProviderBase:293}），但该钩子签名里没有 chunk 坐标，而
     * {@code forChunk} 的固定成本（一条短命粗层链 + 一张粗格身份窗）绝不可下沉到逐列
     * （S1 类注释的同一条纪律）。故本实例在<b>首列</b>用世界坐标反推 chunk 原点
     * （{@code x & ~15}）解析一次并持有；实例的生命周期 = 一个 chunk ⇒ 状态不可能跨 chunk 泄漏，
     * 而框架警告的"任何跨列状态都会把 chunk 边界写进地表"在这里由"坐标一变即重解析"挡死
     * （生产不可达，防御口径）。
     */
    private static final class LakeWetBandTopSelector implements GTSRChunkProviderBase.SurfaceTopSelector {

        /** S1 混合带本体；{@code null} = 本维不启用混合带（未绑定/白名单外），此时基线 = biome.topBlock。 */
        private GTSRChunkProviderBase.SurfaceTopSelector blended;
        private boolean resolved;
        private int boundBaseX;
        private int boundBaseZ;

        /** G3（P22 A2b）羽化盐域：ASCII {@code "WETB"}——新域，与 BORDER/河/湖/主干/振幅各域互不相关。 */
        private static final long S_WETB_JITTER = 0x57455442L;
        /** 羽化噪声波长（方块）：{@code 13 % 16 = 13}（H-1），与 S1 BORDER 同数值但独立盐域。 */
        private static final double WETB_JITTER_SCALE = 13.0D;
        /** 每格岸外压力差；直接复用湖外实际距离标尺，避免材质檐再按远站距放大。 */
        private static final double WETB_HALO_UNIT = 1.0D / GTSRVoronoiRiverField.LAKE_SHORE_DISTANCE_SCALE;
        /**
         * 外檐五档铺砾阈值（{@code valueNoise} ∈ [-1,1)，{@code >= 阈值} 即铺）。分位基准取自
         * {@code plan/tmp/p22-a2b/calib}（scale=13、同 seed 网格：-0.80≈0.97 / -0.74≈0.96 /
         * -0.65≈0.93 / -0.60≈0.92 / -0.50≈0.85）；但 valueNoise 是 13 格<b>平滑场</b> ⇒ 边界按
         * "段"整体制裁、实测覆盖系统性偏离网格分位（段内近 0 或近 1），故阈值经三轮 A2bProbe
         * 实测校准：第一轮（-0.71/-0.58/-0.40/-0.25/-0.06，MAX=8）dryPureSkin=7.4%；第二轮
         * （-0.77/-0.71/-0.58/-0.50/-0.40，MAX=10）stepRate=5.59% 达标、dryPureSkin=5.27% 微超；
         * 本值 = 第三轮（终读数复跑见 {@code plan/tmp/p22-a2b/PROGRESS.md}，两向申报）。
         * 逐档递减即羽化梯度，檐缘无连续等值线；出檐 >{@link #WETB_HALO_MAX} 格当量不铺
         * （陡崖/急压段的硬边 = 地形自身的边，非布尔门产物，不属本判据对象，保留并披露）。
         */
        private static final double WETB_T1 = -0.80D;
        private static final double WETB_T2 = -0.74D;
        private static final double WETB_T3 = -0.65D;
        private static final double WETB_T4 = -0.60D;
        private static final double WETB_T5 = -0.50D;
        /**
         * 外檐最大深度（格当量）：超界整档排除，不向远处外扩。<b>P27-L（v1.20.50）归一单源</b>：
         * 本值改引 RVF 的 {@code SANZU_SHORE_SLOPE_HALO}（滩坡档 h 帽 = SEA+RISE+该值 ⇒ 材质
         * 羽化外檐与群系平面爬坡帽共用同一份 10，{@code SANZU_DRY_BEACH_RISE} 三处同源先例
         * 同款；字面仍 = 10.0，SLMC 判据侧字面钉对拍）。
         */
        private static final double WETB_HALO_MAX = GTSRVoronoiRiverField.SANZU_SHORE_SLOPE_HALO;
        /**
         * 陆侧羽化最大外伸（格当量，<b>P32 T1-4 G3 新增</b>）：羽化域 {@code e ∈
         * (WETB_HALO_MAX, 本值] = (10,40]}，对应压力域 {@code lake ∈ [LAKE_SHORE, LAKE_SHORE+δ)}、
         * δ = 40×{@link #WETB_HALO_UNIT} = <b>0.015</b>（重标后恰 = 今日檐实际压力 reach 的
         * 保持）。“<b>独立常量，不挂 h 帽</b>”——79 帽是高度语义、本值是距离语义，P27-L 的
         * 同值巧合（10=10）只在檐侧延续、不向羽化侧延续（E-B §4）；40 格 = 今日实际外伸深度的
         * 保持（P28 后檐实测 ≈34 格 + 新场名义带宽 113→133 的 +6 格，F3 读数）。
         */
        private static final double WETB_FEATHER_MAX = 40.0D;
        /**
         * 陆侧羽化三档阈值（{@code valueNoise} ∈ [-1,1)，{@code >= 阈值} 即铺；<b>P32 T1-4 G3
         * 新增，独立于檐梯 {@link #WETB_T1}..{@link #WETB_T5} 名册</b>——三档核心/檐与求值序
         * 一字不动）：续在檐梯 T5=−0.50 的下降沿之后，档距 e≤15 / e≤25 / e≤40 格。起点初值
         * {−0.30,−0.10,+0.20}（网格分位 ≈0.63/0.55/0.30），经三轮 A2bProbe 类探针实测定档
         * （脚本 {@code temp/p32-q1/}，读数 {@code plan/tmp/p32-t1p4-cpr.md}）：R1（+0.20）末档
         * 覆盖 0.3493 &gt; 0.30 帽 ∧ 外缘阶跃率 0.3047 &gt; 0.20 带 ⇒ 按失败迭代条款「降末档
         * 覆盖率」升末档阈值；R2（+0.25）0.3152 仍微超；<b>R3 终值 {−0.30,−0.10,+0.30}</b>：
         * 覆盖 0.7443/0.5934/0.2786 单调续降（T5 实测 0.8692 → F1 0.7443 → F2 0.5934 → F3
         * 0.2786 ≤ 0.3）、外缘阶跃率 0.1962 ≤ 0.20（a2b 档带）。valueNoise 是 13 格<b>平滑场</b>
         * ⇒ 实测覆盖系统性偏离网格分位（段化上偏，檐梯同款现象）；40 格外恒 0（残余
         * 0.28→0 步长按设计披露）。零新料/零新盐/零新场（复用 {@link #wetBandJitter} λ13 场）。
         */
        private static final double WETB_FT1 = -0.30D;
        private static final double WETB_FT2 = -0.10D;
        private static final double WETB_FT3 = 0.30D;
        /**
         * <b>滩坡下半硅砂过渡带的升高</b>（格，P29-B1 新增，v1.20.52）：硅砂档核心 h 窗上沿 =
         * {@code SEA_LEVEL + SANZU_DRY_BEACH_RISE + 本值} = 68+1+4 = <b>73</b>——滩坡带
         * h∈[70,79]（滩坡档帽）按「下半过渡/上半基岩」二分，本常量取分档中点偏下的 4 ⇒
         * 下半 h∈[70,73] 恒硅砂（水线过渡；原为羽化档部分覆盖 ⇒ GenLayer 料穿透，P29 证据
         * §2.2-2），上半 h∈(73,79] 归 B2 废岩档 {@link #shoreSlopeStoneAt}。本常量同时是
         * 硅砂档的<b>硬上界</b>：高于它的列硅砂档整档不裁 ⇒ 旧羽化高度腿（h−69）不再越过 73
         * 抢占废岩带（topAt 链硅砂→废岩的裁定序由此成立）。
         */
        private static final int SANZU_SHORE_SAND_RISE = 4;

        @Override
        public Block topAt(long seed, int x, int z, BiomeGenBase biome) {
            if (!this.resolved) {
                this.resolved = true;
                this.boundBaseX = x & ~15;
                this.boundBaseZ = z & ~15;
                this.blended = GTSRSurfaceBorderBand
                    .forChunk(GTSRBiomeAuthority.DIM_KEY_PROSPERITY, seed, this.boundBaseX, this.boundBaseZ);
            } else if ((x & ~15) != this.boundBaseX || (z & ~15) != this.boundBaseZ) {
                // 越出本实例绑定的 chunk（生产不可达：spec 每 chunk 新建）⇒ 重绑定，绝不沿用旧窗
                this.boundBaseX = x & ~15;
                this.boundBaseZ = z & ~15;
                this.blended = GTSRSurfaceBorderBand
                    .forChunk(GTSRBiomeAuthority.DIM_KEY_PROSPERITY, seed, this.boundBaseX, this.boundBaseZ);
            }
            final boolean lakeColumn = identityOf(biome) == BiomeId.SANZU_RIVER;
            // 真实水核（含中心岛）直取湖料；岸带身份不能覆盖掉羽化空档的周边原料。
            final boolean lakeCore = lakeColumn && GTSRVoronoiRiverField.lakeWaterAt(seed, x, z);
            if (lakeCore && ProsperityTerrainProfile.heightAt(seed, x, z) <= ProsperityTerrainProfile.SEA_LEVEL) {
                return biome.topBlock;
            }
            final BiomeGenBase landBiome = lakeCore ? biome : surroundingLandBiome(seed, x, z, biome);
            final Block base = lakeCore || this.blended == null ? landBiome.topBlock
                : this.blended.topAt(seed, x, z, landBiome);
            final Block gravel = BlocksGTSR.prosperityRiverGravel;
            if (!lakeColumn && base == gravel) {
                return base; // 已是湿料，省一次湖场求值
            }
            // P26-B3（D3·c3 + D4·d2，v1.20.49）：干滩硅砂档<b>先于</b>湿砾檐裁定——干滩核心
            // （b1 滩缘腿 h=SEA+RISE 干列）恒硅砂、陆侧沿 WETB 五档羽化；湿域列（h≤SEA）在本档
            // 首行恒假 ⇒ 湿砾档（核心恒砾+羽化檐）语义与求值序逐字不动。
            final Block drySand = BlocksGTSR.prosperitySilicaSand;
            if (drySand != null && base != drySand && dryBeachSandAt(seed, x, z)) {
                return drySand;
            }
            // P29-B2（D3·B2，v1.20.52）：滩坡上半繁荣废岩档——drySand 档后、湿砾檐前追加
            // （裁定序 = 硅砂 → 废岩 → 河砾：废岩带 h>73 的列硅砂档已被硬上界整档截断 ⇒ 本档
            // 先于湿砾檐裁定只发生在自身域内，湿域/干滩/滩坡下半三档先行语义与求值序一字不动；
            // 79 帽单源引 RVF 常量，见 shoreSlopeStoneAt）。
            final Block slopeStone = BlocksGTSR.prosperityStone;
            if (slopeStone != null && base != slopeStone && shoreSlopeStoneAt(seed, x, z)) {
                return slopeStone;
            }
            // P23 R1（v1.20.46 批2 S2）：湖全域站格化后湿带/羽化檐可落在<b>任意</b> chunk（原
            // trunk 门时代 chunk(0,0) 类窗口恒 NO_LAKE、此路不可达）——BlocksGTSR 字段未注册的
            // 离线 JVM（BlockLoader 未跑，如 ReplaceSurfaceRuntimeCheck 装配面）回退 base，
            // 不写 null top（bedMaterial/waterMaterial 的同款防线；生产 preInit 顺序保证非 null）。
            if (gravel != null && wetBandGravelAt(seed, x, z)) {
                return gravel;
            }
            // P32 T1-4（G3 湖↔陆表层软过渡，v1.20.55）：裁定链最末位（base 回退之前）追加
            // 第 4 档陆侧羽化——压力域 lake ∈ [SHORE, SHORE+δ) 与三档核心域（lake<SHORE）
            // 结构性不相交 ⇒ 0/17892 三守卫与三档核心/檐求值序一字不动；空档列回退 base
            // （透传取邻料：活趟 base = 周边群系皮，混合由覆盖率空档+base 透传构成）。
            final Block feather = landFeatherAt(seed, x, z);
            if (feather != null) {
                return feather;
            }
            return base;
        }

        /**
         * 水核列直取湖群系 filler，避免湖床下方透传周边四群系下垫。岸外恢复陆料并保持 S1 混合带
         * （与 top 同一档裁定、同一 meta 等值门，见 {@code GTSRSurfaceBorderBand#fillerAt}），
         * 因而陆侧羽化空档延续原始四族群系填充。
         * <p>
         * <b>不重复绑定</b>（刻意不调 forChunk 第二条路）：内核同列循环先写 top 后写 filler、
         * spec 每 chunk 新建 ⇒ 本方法被调时 topAt 已完成绑定；若未触发过（理论不可达）则
         * {@code blended==null} 恰为直通回退，不存在"用错 chunk 窗"的路径。Sanzu L4 的
         * "forChunk 实参面计数恰 2"钉因此零移动。
         */
        @Override
        public Block fillerAt(long seed, int x, int z, BiomeGenBase biome) {
            if (identityOf(biome) == BiomeId.SANZU_RIVER && GTSRVoronoiRiverField.lakeWaterAt(seed, x, z)) {
                return biome.fillerBlock;
            }
            final BiomeGenBase landBiome = surroundingLandBiome(seed, x, z, biome);
            return this.blended == null ? landBiome.fillerBlock : this.blended.fillerAt(seed, x, z, landBiome);
        }

        /** 从尚未叠加湖身份的原始粗层名册取邻料，并继续使用 S1 混合面。 */
        private BiomeGenBase surroundingLandBiome(long seed, int x, int z, BiomeGenBase biome) {
            if (identityOf(biome) != BiomeId.SANZU_RIVER || !(this.blended instanceof GTSRSurfaceBorderBand)) {
                return biome;
            }
            final BiomeGenBase land = ((GTSRSurfaceBorderBand) this.blended)
                .biomeAtTier(ProsperityTerrainProfile.chainRosterIndexAt(seed, x >> 2, z >> 2));
            return land == null ? biome : land;
        }

        /**
         * <b>湿带外缘羽化判定</b>（P22 A2b，G3）：本列裸露面是否铺湿料
         * （{@link BlocksGTSR#prosperityRiverGravel}）。
         * <p>
         * A2a 取证（{@code plan/tmp/p22-a2a/REPORT.md} §1）：改造前三门（湖滨带 ∧ h≤SEA ∧
         * h≥SEA−{@code LAKE_WET_BAND_DROP}，与 {@code GTSRVoronoiRiverField#lakeWetBandAt} 同式）
         * 是纯布尔 ⇒ 湿带外缘 2133/2133 = 100% 材质阶跃、94.2% 为砾→异族皮全族跳。本判定
         * <b>核心一字不动</b>：核心分支<b>直接复用</b> {@code lakeWetBandAt}（非复刻）⇒ 三门全真
         * 恒铺砾由构造保证，plan §15.4 的湿带语义与湖岸衔接判据（Sanzu A 组）不受影响。
         * <p>
         * 外缘改为<b>连续出檐距离</b> e 上的<b>五档覆盖率外檐</b>：
         * <ul>
         * <li>{@code e = max(高度出窗块数, 距带区间 [WATER,SHORE) 的格当量数)}——高度腿按<b>方块</b>
         * 计（h−sea 本身就是格点跳），湖压腿按 {@link #WETB_HALO_UNIT}（粗格/格当量）折算，
         * 两腿共用阈值梯（几何上陡岸 1 方块与 1 粗格当量同属"贴檐"，无第三条真值）；
         * "双门同出窗"的角部列自动归入较高档；<b>湖盆侧与陆侧对称羽化</b>：A2a 边集实测 39%
         * 的"外缘边"面向湖盆侧（水线列），只羽化陆侧到不了验收线；浅水砾滩本就是水陆之间的
         * 自然形态，深湖盆（e 超界）恒不铺——改派集合 = 核心 ∪ 双侧外檐散点；</li>
         * <li>档一 e≤1 覆盖 ≈0.96、档二 e≤2 ≈0.95、档三 e≤3 ≈0.90、档四 e≤5 ≈0.85、
         * 档五 e≤10 ≈0.80、e>10 不铺（不向远处外扩；陡崖/急压段本就留硬边，见阈值注释）；</li>
         * <li>裁定 = 逐列值噪声（盐域 {@code "WETB"}、波长 13）对照档位阈值——纯世界坐标
         * 函数 ⇒ 跨 chunk 一致；覆盖率随 e 逐档递减 ⇒ 檐缘无连续等值线（羽化的定义面）。</li>
         * </ul>
         * 候选方块仍只有 prosperityRiverGravel（零新方块，H-4）。验收读数（阶跃率/全族跳/
         * 各档覆盖率）在 {@code plan/tmp/p22-a2b/PROGRESS.md}（A2bProbe after 跑）。
         */
        private static boolean wetBandGravelAt(long worldSeed, int x, int z) {
            // 核心 = 原三门谓词<b>逐字复用</b>（lakeWetBandAt 本体，非复刻）：三门全真恒铺砾，
            // 改派集合包含关系由构造保证（A2a 验收"核心不变"的机制面凭据）。
            if (GTSRVoronoiRiverField.lakeWetBandAt(worldSeed, x, z)) {
                return true;
            }
            // 外檐 = 到三门判定域 [WATER, SHORE)×[SEA−drop, SEA] 的连续出檐距离（格当量），
            // 干侧与湖盆侧共用同一标尺：水线两侧都是"湿→干"的自然渐变带（浅滩砾），
            // 而 A2a 边集里 39% 的外缘边实际面向湖盆侧——只羽化陆侧永远到不了验收线。
            final double lake = GTSRVoronoiRiverField.lakeAt(worldSeed, x, z);
            final int sea = ProsperityTerrainProfile.SEA_LEVEL;
            final int drop = GTSRVoronoiRiverField.LAKE_WET_BAND_DROP;
            final int h = ProsperityTerrainProfile.heightAt(worldSeed, x, z);
            double e = Math.max(h - sea, sea - drop - h);
            final double eBand = Math.max(
                (lake - GTSRVoronoiRiverField.LAKE_SHORE) / WETB_HALO_UNIT,
                (GTSRVoronoiRiverField.LAKE_WATER_LEVEL - lake) / WETB_HALO_UNIT);
            if (eBand > e) {
                e = eBand;
            }
            if (e > WETB_HALO_MAX) {
                return false; // 湖心深盆 / 高台 / 带远侧：整档排除，不外扩
            }
            final double n = wetBandJitter(worldSeed, x, z);
            final double t = e <= 1.0D ? WETB_T1
                : e <= 2.0D ? WETB_T2 : e <= 3.0D ? WETB_T3 : e <= 5.0D ? WETB_T4 : WETB_T5;
            return n >= t;
        }

        /**
         * <b>干滩硅砂档判定</b>（P26-B3 D3·c3 + D4·d2 新增，v1.20.49）：本列裸露面是否铺干滩料
         * （{@link BlocksGTSR#prosperitySilicaSand}）。与 {@link #wetBandGravelAt} 同构的
         * 「确定性核心 + 出檐五档羽化」两段，材质语义沿水线分带：<b>湿域（h ≤ SEA）恒砾
         * （本档首行直接 false，湿砾核心+檐一字不动）→ 干滩环（h = SEA+
         * {@code SANZU_DRY_BEACH_RISE}、b1 滩缘腿域）恒硅砂 → 陆侧按覆盖率梯递减羽化</b>
         * （d2 湖→陆衔接：视觉上滩→草渐变，语义上平面身份谓词零新真值）。
         * <ul>
         * <li>核心 = 岸带压内（{@code lakeAt < LAKE_SHORE}）∧ h ≤ SEA+
         * {@code SANZU_DRY_BEACH_RISE}+{@link #SANZU_SHORE_SAND_RISE}（=73）——b1 滩缘腿 h 窗的
         * 干列（水上 1 格）恒硅砂（对应湿带核心恒砾）；<b>P29-B1（v1.20.52）核心上沿 69→73</b>：
         * 滩坡下半 h∈[70,73]（原为羽化档部分覆盖 ⇒ GenLayer 料穿透）并入核心恒硅砂，硬上界
         * 见方法体（岸带外列 e ∈ (0,10] 格当量、走羽化档）；</li>
         * <li>外缘 e = max(高度出窗格数（h − SEA−RISE）, 岸压出窗格当量（lakeAt − SHORE）/
         * {@link #WETB_HALO_UNIT})——两条腿分别覆盖「陡岸往上爬」与「平岸往陆侧走」，<b>只向
         * 陆侧出檐</b>（无湖盆侧腿：h ≤ SEA 首行已截断）；梯/硬界/抖动场全部复用
         * {@link #WETB_T1}..{@link #WETB_T5}/{@link #WETB_HALO_MAX}/{@link #wetBandJitter}
         * ⇒ <b>零新场求值</b>（与湿檐同一张 λ13 抖动场、同一组阈值，仅 e 的定义域不同）；</li>
         * <li>候选方块 prosperitySilicaSand：非 top 名册、已注册（BlockLoader）、非重力
         * （BlockProsperityNaturalBase）——「砾当 top」同性质先例（P22 全绿）。</li>
         * </ul>
         */
        private static boolean dryBeachSandAt(long worldSeed, int x, int z) {
            final int h = ProsperityTerrainProfile.heightAt(worldSeed, x, z);
            if (h <= ProsperityTerrainProfile.SEA_LEVEL) {
                return false; // 湿域归河砾档（核心恒砾+檐，一字不动）；干滩档只向陆侧
            }
            // P29-B1（v1.20.52）：硅砂档硬上界 73——高于它的列整档不裁（滩坡上半归 B2 废岩档，
            // topAt 链本档之后的 shoreSlopeStoneAt）。删除的只是旧羽化高度腿在 74-79 段的
            // 概率檐；h ≤ 69 的旧核心行为不动，h∈[70,73] 岸内带由旧概率羽化收为恒硅砂
            // （B1 目标本体，方法 javadoc 已登记）。
            if (h > ProsperityTerrainProfile.SEA_LEVEL + GTSRVoronoiRiverField.SANZU_DRY_BEACH_RISE
                + SANZU_SHORE_SAND_RISE) {
                return false;
            }
            final double lake = GTSRVoronoiRiverField.lakeAt(worldSeed, x, z);
            if (lake < GTSRVoronoiRiverField.LAKE_SHORE) {
                return true; // 干滩核心（b1 滩缘腿干列 + P29-B1 滩坡下半 h∈[70,73]）：恒硅砂
            }
            double e = Math.max(
                h - (ProsperityTerrainProfile.SEA_LEVEL + GTSRVoronoiRiverField.SANZU_DRY_BEACH_RISE),
                (lake - GTSRVoronoiRiverField.LAKE_SHORE) / WETB_HALO_UNIT);
            if (e > WETB_HALO_MAX) {
                return false; // 高台 / 岸带远侧：整档排除，不外扩
            }
            final double n = wetBandJitter(worldSeed, x, z);
            final double t = e <= 1.0D ? WETB_T1
                : e <= 2.0D ? WETB_T2 : e <= 3.0D ? WETB_T3 : e <= 5.0D ? WETB_T4 : WETB_T5;
            return n >= t;
        }

        /**
         * <b>滩坡上半繁荣废岩档判定</b>（P29-B2 D3 新增，v1.20.52）：本列裸露面是否铺岸坡基岩料
         * （{@link BlocksGTSR#prosperityStone}）。与 {@link #dryBeachSandAt} 同构的「确定性核心 +
         * 出檐五档羽化」两段，材质语义沿滩坡分带：<b>滩坡下半 h∈[70,73] 恒硅砂（B1 扩核，水线
         * 过渡）→ 滩坡上半 h∈(73,79] 恒废岩（本档核心，岸坡基岩）→ 陆侧按覆盖率梯递减羽化</b>。
         * <ul>
         * <li>核心 = 岸带压内（{@code lakeAt < LAKE_SHORE}）∧ h∈(73, 79帽]——79 帽
         * {@code = SEA_LEVEL + SANZU_DRY_BEACH_RISE + SANZU_SHORE_SLOPE_HALO}，与 RVF
         * {@code isSanzuColumn} 滩坡档（平面爬坡帽）同一构造式<b>单源引用</b>（WETB_HALO_MAX
         * 引 SANZU_SHORE_SLOPE_HALO 的同款先例），不另立字面；h≤73 首行恒假 ⇒ 湿域（河砾档）/
         * 干滩/滩坡下半（硅砂档）三档先行裁定语义与求值序一字不动；</li>
         * <li>外缘 e = max(高度出窗格数（h − 79帽）, 岸压出窗格当量（lakeAt − SHORE）/
         * {@link #WETB_HALO_UNIT})——与干滩档同款「陡岸往上爬 + 平岸往陆侧走」两腿、只向陆侧
         * 出檐（h≤73 首行已截断）；梯/硬界/抖动场全部复用 {@link #WETB_T1}..{@link #WETB_T5}/
         * {@link #WETB_HALO_MAX}/{@link #wetBandJitter} ⇒ <b>零新场求值/零新盐</b>（与湿檐/
         * 干滩檐同一张 λ13 抖动场、同一组阈值，仅 e 的定义域不同）；e &gt; HALO_MAX 整档排除
         * （高台/岸带远侧硬边 = 地形自身的边，同干滩档口径保留并披露）；</li>
         * <li>候选方块 prosperityStone：岛底柱/wholeBody base 同方块先例
         * （{@code fillSanzuLakes} 柱趟/{@code baseBlockOf}），非 top 名册、已注册（BlockLoader）
         * ⇒ H-4 安全；{@code ProsperityDecorPlacer.tuftForGround} 四员映射外 ⇒ 废岩滩不长草簇
         * （P17 S-B2 纪律，该方法体零改动）。残骸不入表层 pass（S4a 结构通道继续管）。</li>
         * </ul>
         */
        private static boolean shoreSlopeStoneAt(long worldSeed, int x, int z) {
            final int h = ProsperityTerrainProfile.heightAt(worldSeed, x, z);
            if (h <= ProsperityTerrainProfile.SEA_LEVEL + GTSRVoronoiRiverField.SANZU_DRY_BEACH_RISE
                + SANZU_SHORE_SAND_RISE) {
                return false; // 湿域/干滩/滩坡下半（h≤73）归河砾/硅砂档，本档只裁滩坡上半
            }
            final double lake = GTSRVoronoiRiverField.lakeAt(worldSeed, x, z);
            final int slopeCap = ProsperityTerrainProfile.SEA_LEVEL + GTSRVoronoiRiverField.SANZU_DRY_BEACH_RISE
                + GTSRVoronoiRiverField.SANZU_SHORE_SLOPE_HALO;
            if (lake < GTSRVoronoiRiverField.LAKE_SHORE && h <= slopeCap) {
                return true; // 滩坡上半核心（设计滩环内 h∈(73,79]）：恒繁荣废岩
            }
            double e = Math.max(h - slopeCap, (lake - GTSRVoronoiRiverField.LAKE_SHORE) / WETB_HALO_UNIT);
            if (e > WETB_HALO_MAX) {
                return false; // 高台 / 岸带远侧：整档排除，不外扩
            }
            final double n = wetBandJitter(worldSeed, x, z);
            final double t = e <= 1.0D ? WETB_T1
                : e <= 2.0D ? WETB_T2 : e <= 3.0D ? WETB_T3 : e <= 5.0D ? WETB_T4 : WETB_T5;
            return n >= t;
        }

        /**
         * <b>陆侧羽化档判定</b>（P32 T1-4 G3 新增，v1.20.55）：三档核心/檐（e ≤
         * {@link #WETB_HALO_MAX}=10 格）之外的陆侧 10→{@link #WETB_FEATHER_MAX}=40 格第 4 档
         * 概率补丁——湖↔陆表层材质软过渡（plan E-B §3 终案；topAt 链最末位、base 回退之前）。
         * 返回 {@code null} = 不在域内 / 梯未命中 ⇒ 调用方回退 base。
         * <ul>
         * <li><b>域</b>：压力域 {@code lake ∈ [LAKE_SHORE, LAKE_SHORE+δ)}、δ =
         * 40×{@link #WETB_HALO_UNIT} = 0.05（⇔ e = (lake−SHORE)/unit ∈ (10,40]）——与三档
         * 核心域 {@code lake<SHORE} <b>结构性不相交</b> ⇒ 0/17892 三守卫不动、核心域穿透 0
         * 由构造保持；e≤10 列归三档檐既有概率面（本档不裁 ⇒ 檐空档列保持 base，行为不动）；
         * e&gt;40 整档排除（不向远处外扩）。</li>
         * <li><b>料</b>（h 键窗与三档一致，窗内高度腿 ≤0 ⇒ e 实由压力腿主导）：h∈[66,68]
         * （SEA−drop..SEA）湿砾 / h∈(68,73] 硅砂 / h∈(73,79]（79 帽单源构造式同
         * {@link #shoreSlopeStoneAt}）废岩 / h&gt;79 陡岸硬边 = 地形自身的边，保留并披露
         * （同三档檐口径）/ h&lt;66 窗外套档不羽化。<b>零新料/零新盐/零新场</b>——三料均为既有
         * 改派料（H-4 名册读数不变），抖动场复用 {@link #wetBandJitter}，阈值梯机制同款而
         * 阈值常量为羽化梯自有 3 档（{@link #WETB_FT1}..{@link #WETB_FT3}，檐梯
         * {@link #WETB_T1}..{@link #WETB_T5} 名册不扩）。</li>
         * <li><b>base 透传取邻料</b>：梯未命中的空档列返回 null ⇒ topAt 末位 {@code return
         * base}——活趟 base = 周边群系皮（链面 4 家 top 族料，F1 证据），混合由「覆盖率空档
         * + base 透传」构成、不经 biomeAtTier 显式取料；材质带只依赖 lake−SHORE ⇒ 与平面缘
         * shoreAt 解耦（平面缘抖动不再成缝，设计红利）。</li>
         * </ul>
         * 离线 JVM 防线同 {@code topAt} 檐档（:429-431 同款）：BlocksGTSR 未注册 ⇒ 料为
         * {@code null} ⇒ 回退 base，不写 null top。
         */
        private static Block landFeatherAt(long worldSeed, int x, int z) {
            final double lake = GTSRVoronoiRiverField.lakeAt(worldSeed, x, z);
            if (lake < GTSRVoronoiRiverField.LAKE_SHORE) {
                return null; // 核心域（lake<SHORE）归三档核心/檐——羽化域与之结构性不相交
            }
            final double e = (lake - GTSRVoronoiRiverField.LAKE_SHORE) / WETB_HALO_UNIT;
            if (e <= WETB_HALO_MAX || e > WETB_FEATHER_MAX) {
                return null; // ≤10 格归三档檐既有概率面（空档列保持 base）；>40 格整档排除
            }
            final int h = ProsperityTerrainProfile.heightAt(worldSeed, x, z);
            final int slopeCap = ProsperityTerrainProfile.SEA_LEVEL + GTSRVoronoiRiverField.SANZU_DRY_BEACH_RISE
                + GTSRVoronoiRiverField.SANZU_SHORE_SLOPE_HALO;
            final Block material;
            if (h > slopeCap) {
                return null; // h>79 陡岸：硬边 = 地形自身的边，保留并披露（同三档檐口径）
            } else if (h > ProsperityTerrainProfile.SEA_LEVEL + GTSRVoronoiRiverField.SANZU_DRY_BEACH_RISE
                + SANZU_SHORE_SAND_RISE) {
                    material = BlocksGTSR.prosperityStone; // 滩坡上半窗 (73,79]：废岩羽化补丁
                } else if (h > ProsperityTerrainProfile.SEA_LEVEL) {
                    material = BlocksGTSR.prosperitySilicaSand; // 干滩窗 (68,73]：硅砂羽化补丁
                } else if (h >= ProsperityTerrainProfile.SEA_LEVEL - GTSRVoronoiRiverField.LAKE_WET_BAND_DROP) {
                    material = BlocksGTSR.prosperityRiverGravel; // 湿砾窗 [66,68]：湿砾羽化补丁
                } else {
                    return null; // h<66（湖盆侧残余片）：窗外套档不羽化
                }
            final double n = wetBandJitter(worldSeed, x, z);
            final double t = e <= 15.0D ? WETB_FT1 : e <= 25.0D ? WETB_FT2 : WETB_FT3;
            return n >= t ? material : null; // 空档列 null ⇒ topAt 回退 base（透传取邻料）
        }

        /** 羽化抖动场（独立盐域 + 波长 13；与 S1 BORDER_JITTER 无相关）。 */
        private static double wetBandJitter(long worldSeed, int x, int z) {
            return GTSRWorldgenHash.valueNoise(worldSeed ^ S_WETB_JITTER, x / WETB_JITTER_SCALE, z / WETB_JITTER_SCALE);
        }
    }

    /**
     * 巨湖回填只在真实湖核内，从地表 h+1 至 SEA_LEVEL−1 写水。
     * 岸带认领与水域分离，外岸低洼不因群系身份新增独立水；地形床深由 heightAt 控制。
     * <p>
     * v1.20.40（P19 §D/§I）：湖水区已随 heightCore 渐深（湖心最深 {@code LAKE_CENTER_DEPTH}
     * 格）+ 湖形 domain-warp 破圆；水体 = {@link GTSRRiverPlacer#waterMaterial()}（深渊执念，
     * meta 0 静态源）。
     * <p>
     * <b>v1.20.41 P20 S5（plan §15.3/§15.5）追加两处</b>：
     * <ol>
     * <li><b>水深 10 → 28</b> 使本段的回填水柱从 9–10 格变成 <b>27–28 格</b>（床 40/41 → 水面顶 67）；
     * 置水高度式 {@code y ∈ [h+1, SEA_LEVEL−1]} <b>一字未改</b> ⇒ 水柱长度是 heightCore 床深的
     * 被动读数，本方法不另立水深真值。</li>
     * <li><b>岛底柱</b>：置水循环之后同 chunk 再扫一趟 {@link GTSRVoronoiRiverField#islandPillarAt}
     * 为真的列，把 {@code y ∈ [LAKE_PILLAR_FLOOR_Y, LAKE_PILLAR_TOP_Y]} = [40,71] 中<b>本地表之上</b>
     * 的格写 {@link BlocksGTSR#prosperityStone}（已注册、非 top ⇒ H-4 安全）。
     * 本地表以下本来就是 {@link #generateTerrain} 填的实心 stone ⇒ 只补 [h+1,71] 即得
     * <b>[40,71] 逐格连续</b>的柱，写量从 32 格/列降到最多 31、中心柱常为 0。
     * 逐列谓词 ⇒ 每根柱的每一列由<b>它自己所在 chunk</b> 写满同一个 y 区间，3×3 截面骑在 chunk
     * 边界上也只是"两边各写自己那几列"，{@code ChunkClampedSink} 零越界丢弃。
     * 与 {@code ChunkSpans.MAX_SLICE_HEIGHT = 12} 无关（§15.5 表末行：柱高 32 格走不了字符盘模板路）。
     * <b>不消费 populate 的 {@code Random}</b>（同既有纪律，H-3）。</li>
     * </ol>
     * 观察口径：{@code LAKE_WATER_CELLS} 在写柱<b>之前</b>累计 ⇒ 被柱吃到的那几格水同时计入两个
     * 计数器（水柱长度读数会略偏大，属已知观察计数器语义，不改）。
     */
    private static void fillSanzuLakes(long worldSeed, int chunkX, int chunkZ, BlockSink sink) {
        final Block water = GTSRRiverPlacer.waterMaterial();
        int waterCells = 0;
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                final int x = (chunkX << 4) + lx;
                final int z = (chunkZ << 4) + lz;
                // 压力水核与床生成同判；滩带低洼不置水。
                if (!GTSRVoronoiRiverField.sanzuShoreWaterAt(worldSeed, x, z)) {
                    continue;
                }
                final int h = ProsperityTerrainProfile.heightAt(worldSeed, x, z);
                if (h < ProsperityTerrainProfile.SEA_LEVEL) {
                    for (int y = h + 1; y <= ProsperityTerrainProfile.SEA_LEVEL - 1; y++) {
                        if (sink.setBlock(x, y, z, water, 0, BlockSink.FLAG_POPULATE)) {
                            waterCells++;
                        }
                    }
                }
            }
        }
        LAKE_WATER_CELLS.addAndGet(waterCells);
        // ═══ v1.20.41 P20 S5（plan §15.5）岛底柱：置水之后写柱 ⇒ 柱身覆盖水格，后写者胜 ═══
        int pillarColumns = 0;
        int pillarCells = 0;
        final int top = GTSRVoronoiRiverField.LAKE_PILLAR_TOP_Y;
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                final int x = (chunkX << 4) + lx;
                final int z = (chunkZ << 4) + lz;
                if (!GTSRVoronoiRiverField.islandPillarAt(worldSeed, x, z)) {
                    continue;
                }
                pillarColumns++;
                final int h = ProsperityTerrainProfile.heightAt(worldSeed, x, z);
                for (int y = Math.max(GTSRVoronoiRiverField.LAKE_PILLAR_FLOOR_Y, h + 1); y <= top; y++) {
                    if (sink.setBlock(x, y, z, BlocksGTSR.prosperityStone, 0, BlockSink.FLAG_POPULATE)) {
                        pillarCells++;
                    }
                }
            }
        }
        LAKE_PILLAR_COLUMNS.addAndGet(pillarColumns);
        LAKE_PILLAR_CELLS.addAndGet(pillarCells);
        if (LAKE_CHUNKS_SERVED.incrementAndGet() % LAKE_LOG_WINDOW_CHUNKS == 0) {
            // P23 R1（批2 S2）：湖全域站格化（trunk 门删除）+ D_MIN 淘汰——日志括号串同步。
            GTSteamReborn.LOG.info(
                "[GTSR] dim78 sanzu lake over {} chunks: waterCells={} pillarColumns={} pillarCells={}"
                    + " (station-grid lakePressure, abyssal fluid, per-column pillar predicate)",
                LAKE_CHUNKS_SERVED.get(),
                LAKE_WATER_CELLS.get(),
                LAKE_PILLAR_COLUMNS.get(),
                LAKE_PILLAR_CELLS.get());
        }
    }

    /**
     * <b>沼泽微池回填</b>（v1.20.40 P19 plan §E，与 {@link #fillSanzuLakes} 同构的 populate
     * 后置回填）：roster 3（喷气沼泽）的微池列（{@link GTSRVoronoiRiverField#swampLakeAt}
     * &lt; {@link GTSRVoronoiRiverField#SWAMP_POOL_WATER_LEVEL}，水径 8-16 格）且列地表低于
     * 本段池水面（{@code h < pool−1}，与河流回填同一门）——从地表向上置水至 y=pool−1，
     * 水面 = 本段池水位（与沼泽河同水面，微池成"水面贴地的沼地水网"）。地形压低已由
     * heightCore 微池段完成（压至 {@code pool−2±0.5} ⇒ 常态 1-2 层水）。roster 门走
     * {@link GTSRRiverPlacer#tierGrid}（与 placer/heightCore 同一身份面，无第二真值）；
     * 水体 = {@link GTSRRiverPlacer#waterMaterial()}；不消费 populate 的 {@code Random}。
     * <p>
     * <b>v1.20.41 P20 S5 两处改动</b>（plan §5 S6-4 的"三档回填门"由 §23-C 转派到本片：本方法是
     * §23-C 点名的<b>第三处</b> {@code h < pool − 1} 复刻的宿主，与"回填门改取档位"是同一次改动，
     * 顺路收口零额外风险）：
     * <ol>
     * <li><b>回填门改取 {@link TerrainVariants#swampTierAt}</b>（需求 3「表面水池 / 深水池 / 水沼地」
     * 三档各走各自置水语义）：本列只要被判成<b>任一</b>水体档（POOL/DEEP/MARSH）就送水，不再只吃
     * 微池 Voronoi 压力门。改造前"地形侧已按档挖好床、回填侧却只认微池门"＝<b>挖而不灌</b>，
     * 正是需求 3 抱怨"太单调"的机制面。微池压力门作为 POOL 档的<b>并集</b>入口保留（防既有
     * 微池水网退化）。<b>置水高度式一字不改</b>（{@code y ∈ [h+1, pool−1]}）⇒ 三档水层厚度
     * 由 S4/S4b 已验收的<b>地形侧下挖深度</b>给出（POOL 1–2 层 / DEEP 5–9 层 / MARSH 0–1 层），
     * <b>零新增水位常量</b>。本片<b>只消费</b>档位，不改 {@code TerrainVariants} 的判档语义
     * （§21-D 的互斥修复已验收）。</li>
     * <li><b>消灭第三处复刻</b>：门 {@code h < pool − 1} 改走
     * {@link GTSRVoronoiRiverField#submergedAt(int, int)} 唯一出口。该出口<b>签名锁死 int</b>
     * （§23-A 对拍：合计 255,428 样本差异 0，而 double 形参对照臂差 2,093 例，全部来自
     * {@code pool = Integer.MIN_VALUE} 处的 int 回绕）⇒ <b>禁止"顺手泛化"</b>。</li>
     * </ol>
     * 观察：日志行增印三档<b>实际送水列数</b>分桶，供 §21-F 的三档分布位移复测取数。
     * <p>
     * <b>v1.20.42 P22 A3 两处改动</b>（沼泽水体避群系边缘 + 包含性收口）：
     * <ol>
     * <li><b>边缘门</b>：三档腿经 {@code swampTierAt} 的 {@code SWG_TIER} 槽已乘<b>连续边缘门</b>
     * （{@code TerrainVariants.swampInteriorGateAt}——v1.20.53 P30 II-AB 起 v1.20.42 P22 A3 的
     * coarse Chebyshev 布尔阶梯连续化，单点分流、两侧同一真值）自动衰减；本方法的
     * SwampFieldGrid 微池腿显式乘同门 ≥ 0.5 ⇒ 三档+微池统一"潭缘 = 群系混合等值线"；微池的
     * <b>地形压低在 heightCore 微池段</b>（本片禁区）⇒ 边缘微池留 1-2 格干洼地、
     * 不置水（设计代价，见 A3 交付披露）。</li>
     * <li><b>包含性钳制（N8 不动点）</b>：18×18 网格上把沼泽水顶只降不升地钳到 8 邻阻挡面 min
     * （干列/被钳干空坑列 = 固体顶 h，0 余量——"8 邻固体顶 ≥ 水顶"验收口径，A1b 残潭 N8 钳制
     * 同族；水邻 = 其水面，水—水同面不流）——收口 v1.20.40 申报"微池 69/71 桶低地悬空"（改前
     * 8 seed×512² 实测悬空 874 列 = 边缘 681 + 腹地低地 193；1 级钳制仍漏 276 对"空坑邻外流"，
     * 故取 Jacobi 不动点，实测 2-3 趟收敛）；钳到本床面之下则整列不置水（"宁缺不悬"，
     * wg41-E-options D2 处置先例）。置水区间高度式 {@code y ∈ [h+1, 顶]} 与三档水层厚度语义
     * （由地形侧下挖深度给出）不变——钳制只在"会外流"的列上削顶。</li>
     * </ol>
     */
    private static void fillSwampPools(long worldSeed, int chunkX, int chunkZ, BlockSink sink, boolean wild) {
        final int baseX = chunkX << 4;
        final int baseZ = chunkZ << 4;
        final int[] tiers = GTSRRiverPlacer.tierGrid(worldSeed, baseX, baseZ);
        final Block water = GTSRRiverPlacer.waterMaterial();
        int waterCells = 0;
        final int[] wateredByTier = new int[4];
        // ═══ v1.20.42 P22 A3 快挡：7×7 档格无 roster 3 ⇒ 全 chunk 无沼泽水体（边缘门要求水列
        // 所在粗格本身为 3，档格覆盖 [base−4, base+24) ⊇ 列域 [base, base+16)）——非沼泽 chunk
        // 零网格求值，比改造前"逐列 tierAt+swampTierAt 短路"更便宜。═══
        boolean anySwamp = false;
        for (int i = 0; i < tiers.length && !anySwamp; i++) {
            anySwamp = tiers[i] == 3;
        }
        if (anySwamp) {
            // ═══ v1.20.42 P22 A3：沼泽水顶场（区域缓存）═══ 包含性钳制的低地排干链是池尺度
            // （探针实测最深 43 趟），per-chunk 有界窗口追不上（1/2/4/8 圈环实测漏 59/31/43/72 对，
            // 全窗不动点理想值 0）⇒ 钳制在 256 格<b>区域场</b>上一次算清（+64 环），按 (seed, 区域)
            // 缓存——纯函数 ⇒ 同列恒同值、跨 chunk 接缝一致（每列只从<b>自己区域</b>的场取值，
            // 与哪个 chunk 先生成无关）。场内逐列存钳后水顶/床高/档位，本方法只读场置水。
            // 更长的跨区域排干链（>64 环深）理论可漏——A3 探针 8 seed×512² 实测 0（判据 P17 A3 组）。═══
            for (int lz = 0; lz < 16; lz++) {
                for (int lx = 0; lx < 16; lx++) {
                    final int x = baseX + lx;
                    final int z = baseZ + lz;
                    final SwampFieldGrid field = swampFieldAt(worldSeed, x, z);
                    final int fi = x - field.originX
                        + SWAMP_FIELD_MARGIN
                        + (z - field.originZ + SWAMP_FIELD_MARGIN) * SWAMP_FIELD_SIDE;
                    final int fillTop = field.top[fi];
                    final int h = field.h[fi];
                    // Relaxed water levels, including the region halo, are the only source of a peat waterline.
                    // The submerged toe is pale silt. The dry lip remains dark and one block above it at most.
                    if (wild && (fillTop == h + 1 || fillTop <= h && field.bank(fi))
                        && GTSRRiverPlacer.tierAt(tiers, x, z, baseX, baseZ) == 3
                        && GTSRVoronoiRiverField.lakeAt(worldSeed, x, z)
                            >= GTSRVoronoiRiverField.SANZU_BIOME_SHORE_MAX) {
                        Block soil = fillTop > h ? BlocksGTSR.prosperitySilicaSand : BlocksGTSR.prosperityRiverGravel;
                        if (soil != null) sink.setBlock(x, h, z, soil, 0, BlockSink.FLAG_POPULATE);
                    }
                    if (fillTop < h + 1) {
                        continue; // 无水体名义项或被钳干（宁缺不悬）
                    }
                    for (int y = h + 1; y <= fillTop; y++) {
                        if (sink.setBlock(x, y, z, water, 0, BlockSink.FLAG_POPULATE)) {
                            waterCells++;
                        }
                    }
                    final int swamp = field.st[fi];
                    wateredByTier[swamp]++;
                }
            }
        }
        SWAMP_WATER_CELLS.addAndGet(waterCells);
        for (int t = 0; t < 4; t++) {
            SWAMP_TIER_WATERED_COLS[t].addAndGet(wateredByTier[t]);
        }
        if (SWAMP_CHUNKS_SERVED.incrementAndGet() % LAKE_LOG_WINDOW_CHUNKS == 0) {
            GTSteamReborn.LOG.info(
                "[GTSR] dim78 swamp pools over {} chunks: waterCells={} wateredCols none={} pool={} deep={}"
                    + " marsh={} (tier-gated backfill via swampTierAt; gate = submergedAt"
                    + " + swampInteriorGate edge gate + region-field containment clamp)",
                SWAMP_CHUNKS_SERVED.get(),
                SWAMP_WATER_CELLS.get(),
                SWAMP_TIER_WATERED_COLS[0].get(),
                SWAMP_TIER_WATERED_COLS[1].get(),
                SWAMP_TIER_WATERED_COLS[2].get(),
                SWAMP_TIER_WATERED_COLS[3].get());
        }
    }

    // ═══════════════ v1.20.42 P22 A3：沼泽水顶场（区域缓存的包含性钳制）═══════════════

    /** 水顶场区域边长（方块，2 的幂，区域原点 = 坐标按本值对齐）。 */
    private static final int SWAMP_FIELD_REGION = 256;
    /** 场环宽（方块）：排干链跨区域可见深度的保守界（探针实测最深链 ~43 格 ⇒ 64 留余量）。 */
    private static final int SWAMP_FIELD_MARGIN = 64;
    /** 场边长 = 区域 + 两侧环。 */
    private static final int SWAMP_FIELD_SIDE = SWAMP_FIELD_REGION + 2 * SWAMP_FIELD_MARGIN;
    /** 每 seed 保留的区域场数（超限整清——纪律同 Profile 各表，重算值不变）。 */
    private static final int SWAMP_FIELD_CACHE_CAP = 4;
    // [v1.20.53 P30 II-AB 瀑布退役] 原 P27 批次B-B1 的瀑布潭转换常量族（pool 段界落差 DROP=2 /
    // 潭心池水位钳低下限 FLOOR=62）随沼泽瀑布全套删除——潭心钳低腿/高水台腿/转换趟无承载对象，
    // nominal 只剩三档/微池名义水位 poolLevelAt−1 原式。
    private static final ThreadLocal<HashMap<Long, HashMap<Long, SwampFieldGrid>>> SWAMP_FIELD_CACHE = ThreadLocal
        .withInitial(HashMap::new);

    /**
     * 沼泽水顶场（v1.20.42 P22 A3）：一个 256×256 区域（+64 环）上的<b>钳后水顶场</b>——
     * {@link #fillSwampPools} 的唯一取数口。构建（纯函数，同 seed 同区域恒同值）：
     * <ol>
     * <li>逐列 nominal（三档/微池名义水顶，含 A3 连续边缘门与 submerged 门）与 fixed（河/主干/
     * 巨湖水面，其它置水通道不动；<b>原第四腿"残潭水面"随 P25 D7 残潭退役摘除</b>，
     * 见构建体内登记）。<b>v1.20.50 P27/P28 的瀑布潭腿（潭心潭面钳低/高水台）已随 v1.20.53
     * P30 II-AB 沼泽瀑布全套退役删除</b>——nominal 只剩三档/微池名义水位 {@code poolLevelAt−1}
     * 原式，pool 段位表（pl）无消费者一并退役；</li>
     * <li>N8 Jacobi 不动点钳制：干列/被钳干列的阻挡面 = 固体顶 h（"8 邻固体顶 ≥ 水顶"验收口径，
     * 0 余量；A1b 残潭 N8 钳制同族），水邻 = 其当前水面；单调下降必收敛（趟上限 96 为保守界）；
     * fixed 屏障 {@code max(fixed,·)} 只降不升（高 fixed 水不抽干邻居，也不被抽干）。
     * <b>v1.20.53 P30 II-AB：瀑布潭转换趟（双潭落差快照/同面连通 sheet/fixed←nominal 转换）与
     * 其后的悬空修复环整段退役</b>——fixed 只剩巨湖水腿（顶 SEA_LEVEL−1=67，湖平面压力域
     * 钳制后滩列 h ≥ 67 不悬空）⇒ 两者无承载对象；水顶快照语义保留（tops = nominal 初值，
     * N8 钳制其上）；</li>
     * <li>被钳到床面之下的列 top &lt; h+1 ⇒ 整列不置水（"宁缺不悬"，wg41-E-options D2 先例）。</li>
     * </ol>
     * 缓存纪律：线程私有、(seed, 区域原点) 键、上限 {@link #SWAMP_FIELD_CACHE_CAP} 超限整清
     * （重算值不变，同 {@code ProsperityTerrainProfile} 各表）。首触一个区域做一次
     * {@code 384²} 列求值（数百 ms 量级、摊到该区域 256 个 chunk）；此后每 chunk 只读场。
     */
    private static final class SwampFieldGrid {

        final int originX;
        final int originZ;
        /** 钳后水顶（-1 = 无沼泽水体名义项）；置水另行判 top ≥ h+1。 */
        final int[] top = new int[SWAMP_FIELD_SIDE * SWAMP_FIELD_SIDE];
        /** 床高（heightAt 整链终值，含微池/三档/河谷/巨湖压低）。 */
        final int[] h = new int[SWAMP_FIELD_SIDE * SWAMP_FIELD_SIDE];
        /** {@code TerrainVariants.swampTierAt} 档位（微池列 = NONE 桶）。 */
        final byte[] st = new byte[SWAMP_FIELD_SIDE * SWAMP_FIELD_SIDE];

        // Owner columns always have SWAMP_FIELD_MARGIN cells on each side.
        boolean bank(int i) {
            int floor = h[i];
            return touches(floor, i - 1) || touches(floor, i + 1)
                || touches(floor, i - SWAMP_FIELD_SIDE)
                || touches(floor, i + SWAMP_FIELD_SIDE);
        }

        private boolean touches(int floor, int other) {
            int water = top[other];
            return water > h[other] && floor >= water && floor - water <= 1;
        }

        SwampFieldGrid(long worldSeed, int regionX, int regionZ) {
            this.originX = regionX;
            this.originZ = regionZ;
            final int w = SWAMP_FIELD_SIDE;
            final int[] nominal = new int[w * w];
            final int[] fixed = new int[w * w];
            for (int lz = 0; lz < w; lz++) {
                for (int lx = 0; lx < w; lx++) {
                    final int i = lz * w + lx;
                    final int x = regionX - SWAMP_FIELD_MARGIN + lx;
                    final int z = regionZ - SWAMP_FIELD_MARGIN + lz;
                    final int tier = ProsperityTerrainProfile.chainRosterIndexAt(worldSeed, x >> 2, z >> 2);
                    final int pRaw = GTSRVoronoiRiverField.poolLevelAt(worldSeed, x, z, tier);
                    final int hv = ProsperityTerrainProfile.heightAt(worldSeed, x, z);
                    this.h[i] = hv;
                    nominal[i] = -1;
                    fixed[i] = -1;
                    this.st[i] = 0;
                    final boolean sub = GTSRVoronoiRiverField.submergedAt(hv, pRaw);
                    // ═══ v1.20.52 P29 C 片 C2：湖平面压力域门 ═══ 平面域（lake ≤ SHORE+JITTER，
                    // 含抖动滩缘整环）内不建沼泽 nominal/档位（st 归 NONE 桶、nominal 留 −1）——
                    // 湖滩沼泽水网的 roster 门根因腿收口（p29-r §2.3-3/4）。门放 heightAt 之后
                    // （LAKE_MEMO 已热，+1 次 memo get/列）；域外（门=1）逐位同。湖 fixed=67 腿
                    // （下方巨湖水腿，不在本 if 内）不动——湖自身水面照常；fillSwampPools 主体
                    // 读场零改动。
                    if (tier == 3 && TerrainVariants.lakePlaneTerrainAllowedAt(worldSeed, x, z) > 0.0D) {
                        final int t = sub ? TerrainVariants.swampTierAt(worldSeed, x, z, 3) : 0;
                        this.st[i] = (byte) t;
                        // [v1.20.53 P30 II-AB 瀑布退役] 原 P27 §redirect2 潭心潭面钳低腿与 P28 ③B
                        // 高水台腿（潭心深水 min(p−2, FLOOR) / 潭缘环名义水位 p−1+2×避让×入流门）整段
                        // 删除——nominal 只剩三档/微池名义水位 poolLevelAt−1 原式，pool 段位表无消费者。
                        // A3 边缘门：三档腿经 swampTierAt 的 SWG_TIER 槽已乘连续边缘门（v1.20.53
                        // P30 II-AB 由 coarse Chebyshev 布尔阶梯连续化——TerrainVariants.swampGates
                        // 单点分流，两侧同一真值）；微池腿显式乘同门 ≥ 0.5（= TV TIER_MIN 中点口径；
                        // O1a：微池比较式并入 RVF swampPoolWaterAt 单一出口；三档腿用已求出的档位值
                        // t 比较（一次求值），不并入 swampTieredAt 布尔出口）。
                        if (sub && TerrainVariants.swampInteriorGateAt(worldSeed, x, z) >= 0.5D
                            && (t != TerrainVariants.SWAMP_TIER_NONE
                                || GTSRVoronoiRiverField.swampPoolWaterAt(worldSeed, x, z, 3))) {
                            nominal[i] = pRaw - 1;
                        }
                    }
                    // 河/主干水腿（A1a 新门）：P23 R1（批2 S2）起 wetAt 恒 false——本腿成为死路径
                    // （保留不删，S6 收口登记）；fixed 水面只剩巨湖一腿（原第二腿"残潭"随 P25 D7 退役）。
                    if (sub && GTSRVoronoiRiverField.wetAt(worldSeed, x, z, tier)) {
                        fixed[i] = pRaw - 1;
                    }
                    if (GTSRVoronoiRiverField.lakeAt(worldSeed, x, z) < GTSRVoronoiRiverField.LAKE_SHORE
                        && hv < ProsperityTerrainProfile.SEA_LEVEL) {
                        fixed[i] = Math.max(fixed[i], ProsperityTerrainProfile.SEA_LEVEL - 1); // 巨湖水
                    }
                    // [P25 D7 残潭退役] 原"残潭（A1b）"fixed 腿（swampRiverPoolColumnAt ⇒ fixed =
                    // p + SWAMP_RIVER_POOL_FILL_TOP）已摘除：S1 同批删除 RVF swampRiverPoolAt 族，
                    // 本场对其零消费；沼泽侧 fixed 水面由 nominal 的三档/微池两腿（swampTierAt /
                    // swampPoolWaterAt）独占。
                }
            }
            // ═══ v1.20.53 P30 II-AB 瀑布退役 ═══ 原 P27 批次B-B1 转换趟（双潭落差：快照/候选
            // 判定/同面连通 sheet/fixed←nominal 转换）与 P28 §redirect2 悬空修复环整段删除——
            // fixed 只剩巨湖水腿（顶 SEA_LEVEL−1=67，湖平面压力域钳制后滩列 h ≥ 67 不悬空）⇒
            // 两者无承载对象；水顶快照语义保留（tops = nominal 初值，N8 钳制其上）。
            final int[] tops = nominal.clone();
            // N8 不动点钳制（Jacobi 逐趟，趟用上趟快照 ⇒ 确定性与扫描序无关；单调下降必收敛；
            // 区域窗边裁剪：窗外邻格视同不存在）。
            for (int pass = 0; pass < 96; pass++) {
                boolean changed = false;
                final int[] cur = tops.clone();
                for (int lz = 0; lz < w; lz++) {
                    for (int lx = 0; lx < w; lx++) {
                        final int i = lz * w + lx;
                        if (nominal[i] < 0) {
                            continue;
                        }
                        int t = cur[i];
                        for (int dz = -1; dz <= 1; dz++) {
                            final int nz = lz + dz;
                            if (nz < 0 || nz >= w) {
                                continue;
                            }
                            for (int dx = -1; dx <= 1; dx++) {
                                if (dx == 0 && dz == 0) {
                                    continue;
                                }
                                final int nx = lx + dx;
                                if (nx < 0 || nx >= w) {
                                    continue;
                                }
                                final int j = nz * w + nx;
                                final int b = fixed[j] >= 0
                                    ? Math.max(fixed[j], cur[j] >= this.h[j] + 1 ? cur[j] : this.h[j])
                                    : (cur[j] >= this.h[j] + 1 ? cur[j] : this.h[j]);
                                if (b < t) {
                                    t = b;
                                }
                            }
                        }
                        if (t < cur[i]) {
                            tops[i] = t;
                            changed = true;
                        }
                    }
                }
                if (!changed) {
                    break;
                }
            }
            System.arraycopy(tops, 0, this.top, 0, tops.length);
        }
    }

    /** Pure read-only water surface used by shore planning; -1 means this column receives no water. */
    public static int naturalWaterTopAt(long worldSeed, int x, int z) {
        int h = ProsperityTerrainProfile.heightAt(worldSeed, x, z);
        if (GTSRVoronoiRiverField.islandPillarAt(worldSeed, x, z)) return -1;
        int direct = GTSRVoronoiRiverField.sanzuShoreWaterAt(worldSeed, x, z) && h < ProsperityTerrainProfile.SEA_LEVEL
            ? ProsperityTerrainProfile.SEA_LEVEL - 1
            : -1;
        int roster = ProsperityTerrainProfile.chainRosterIndexAt(worldSeed, x >> 2, z >> 2);
        boolean nominal = roster == 3 && (GTSRVoronoiRiverField.swampPoolWaterAt(worldSeed, x, z, roster)
            || TerrainVariants.swampTieredAt(worldSeed, x, z, roster));
        boolean lakeFixed = GTSRVoronoiRiverField.lakeAt(worldSeed, x, z) < GTSRVoronoiRiverField.LAKE_SHORE
            && h < ProsperityTerrainProfile.SEA_LEVEL;
        if (!nominal && !lakeFixed) return direct;
        boolean swampChunk = false;
        for (int tier : GTSRRiverPlacer.tierGrid(worldSeed, x & ~15, z & ~15)) if (tier == 3) {
            swampChunk = true;
            break;
        }
        if (!swampChunk) return direct;
        SwampFieldGrid field = swampFieldAt(worldSeed, x, z);
        int i = x - field.originX + SWAMP_FIELD_MARGIN + (z - field.originZ + SWAMP_FIELD_MARGIN) * SWAMP_FIELD_SIDE;
        return field.top[i] >= h + 1 ? Math.max(direct, field.top[i]) : direct;
    }

    /** 列所在区域的水顶场（构建并缓存；区域原点 = 坐标按 {@link #SWAMP_FIELD_REGION} 对齐）。 */
    private static SwampFieldGrid swampFieldAt(long worldSeed, int x, int z) {
        final HashMap<Long, HashMap<Long, SwampFieldGrid>> bySeed = SWAMP_FIELD_CACHE.get();
        HashMap<Long, SwampFieldGrid> regions = bySeed.get(worldSeed);
        if (regions == null) {
            regions = new HashMap<>();
            bySeed.put(worldSeed, regions);
        }
        final int regX = Math.floorDiv(x, SWAMP_FIELD_REGION) * SWAMP_FIELD_REGION;
        final int regZ = Math.floorDiv(z, SWAMP_FIELD_REGION) * SWAMP_FIELD_REGION;
        final Long key = Long.valueOf(packRegion(regX, regZ));
        SwampFieldGrid field = regions.get(key);
        if (field == null) {
            if (regions.size() >= SWAMP_FIELD_CACHE_CAP) {
                regions.clear();
            }
            field = new SwampFieldGrid(worldSeed, regX, regZ);
            regions.put(key, field);
        }
        return field;
    }

    /** (regX, regZ) → long 打包（低 32 位 regZ；与 Profile.packCell 同式负坐标两侧一致）。 */
    private static long packRegion(int regX, int regZ) {
        return ((long) regX << 32) | (regZ & 0xFFFFFFFFL);
    }

    /**
     * <b>遗忘之湖群系指派</b>（populate 后置，RTG BiomeAnalyzer.newRepair 先例；plan §3.3
     * 已定机制；<b>P23 R1（v1.20.46 批2 S2）改名+谓词湖化</b>）：列满足
     * {@code lakeAt < sanzuBiomeShoreAt} ∧ 四档 h 帽（核心 h ≤ SEA；岛档 lake&lt;LAKE_ISLAND →
     * h ≤ 72；滩坡档 lake&lt;LAKE_SHORE → h ≤ 79；抖动滩缘 → h ≤ SEA+
     * SANZU_DRY_BEACH_RISE(=69)——P27-L 四档化，前两档为 v1.20.50 新增）
     * （{@link GTSRVoronoiRiverField#isSanzuColumn} 单点谓词，与空气压缩机的三途余汽判定同一份
     * ——湖面+可变宽湖滩带；<b>P26-B3 D2·b1 起含 h=69 干滩环滩缘腿</b>，置水域
     * {@code h < SEA} 不随动）⇒ 经
     * {@link BiomePlaneAccess#writeColumn}（群系平面<b>唯一写通道</b>，short/byte 双通道）写
     * {@link BiomeSanzuRiver}。湖形+滩带形状天然来自湖压力场与噪声调制的交集，无第二套形状
     * 逻辑。sanzu 未配槽（无槽降级）时账本点名不到实例 ⇒ 平面一格不写（与
     * ProsperityAirLookup 的同门判定一致，不伪造）。写后置
     * {@code chunk.isModified = true}：平面列不属于方块写，须显式标脏防丢（GT5U
     * {@code GTWorldgenerator:734} 先例）。
     */
    private void assignSanzuRiverBiome(long worldSeed, int chunkX, int chunkZ, BlockSink sediment) {
        final BiomeGenBase sanzu = GTSRBiomeAuthority.forDimKey(GTSRBiomeAuthority.DIM_KEY_PROSPERITY)
            .biomeOf(BiomeId.SANZU_RIVER);
        if (sanzu == null) {
            return;
        }
        final Chunk chunk = this.worldObj.getChunkFromChunkCoords(chunkX, chunkZ);
        if (chunk == null) {
            return;
        }
        boolean wrote = false;
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                final int x = (chunkX << 4) + lx;
                final int z = (chunkZ << 4) + lz;
                if (GTSRVoronoiRiverField.isSanzuColumn(worldSeed, x, z)) {
                    wrote |= BiomePlaneAccess.writeColumn(chunk, lx, lz, sanzu);
                    // Use the same beach admission as the biome plane. Never paint over the island or lake floor.
                    if (sediment != null && !GTSRVoronoiRiverField.lakeWaterAt(worldSeed, x, z)) {
                        int h = ProsperityTerrainProfile.heightAt(worldSeed, x, z);
                        int step = h - (ProsperityTerrainProfile.SEA_LEVEL - 1);
                        Block tide = step == 0 ? BlocksGTSR.prosperitySilicaSand
                            : step == 1 ? BlocksGTSR.prosperityCoarseSand : null;
                        if (tide != null) sediment.setBlock(x, h, z, tide, 0, BlockSink.FLAG_POPULATE);
                    }
                }
            }
        }
        if (wrote) {
            chunk.isModified = true;
        }
    }

    /**
     * <b>枯竭河床群系指派</b>（P25，populate 后置；与 {@link #assignSanzuRiverBiome} 同通道同构）：
     * 列满足 {@code !isSanzuColumn ∧ isDryRiverColumn}（枯竭河床干床+过渡滩带，
     * {@link GTSRVoronoiRiverField#isDryRiverColumn} 单点谓词——S1 冻结接口，与
     * {@code PlacementGate.dryColumnAt} ⑥ 腿同一份实现，无第二真值）⇒ 经
     * {@link BiomePlaneAccess#writeColumn}（群系平面<b>唯一写通道</b>，short/byte 双通道）写
     * {@code BiomeId.WITHERED_RIVERBED} 实例。
     * <p>
     * <b>写次序语义（两平面零双写）</b>：{@link #onPopulate} 里 sanzu 平面<b>先写</b>
     * （{@link #assignSanzuRiverBiome} 在本方法之前调用），本方法<b>显式跳过 sanzu 列</b>
     * （谓词左腿 {@code !isSanzuColumn}）⇒ 同一列不可能被两个平面先后改写——湖面/湖滩列
     * 恒归 sanzu，干河床列恒归 withered，交列集为空。跳过腿是<b>谓词级</b>而非写后覆盖，
     * 故写序对结果不可见（离线对拍按谓词即可复算，与调用次序无关）。
     * <p>
     * 未配槽（{@code biomeOf} 返回 null——S2 接线前的空窗/无槽降级）时账本点名不到实例 ⇒
     * 平面一格不写（与 {@link #assignSanzuRiverBiome} 的取槽口径逐字一致，不伪造）。写后置
     * {@code chunk.isModified = true}：平面列不属于方块写，须显式标脏防丢（同 sanzu 先例，
     * GT5U {@code GTWorldgenerator:734}）。
     */
    private void assignWitheredRiverbedBiome(long worldSeed, int chunkX, int chunkZ) {
        final BiomeGenBase withered = GTSRBiomeAuthority.forDimKey(GTSRBiomeAuthority.DIM_KEY_PROSPERITY)
            .biomeOf(BiomeId.WITHERED_RIVERBED);
        if (withered == null) {
            return;
        }
        final Chunk chunk = this.worldObj.getChunkFromChunkCoords(chunkX, chunkZ);
        if (chunk == null) {
            return;
        }
        boolean wrote = false;
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                final int x = (chunkX << 4) + lx;
                final int z = (chunkZ << 4) + lz;
                if (!GTSRVoronoiRiverField.isSanzuColumn(worldSeed, x, z)
                    && GTSRVoronoiRiverField.isDryRiverColumn(worldSeed, x, z)) {
                    wrote |= BiomePlaneAccess.writeColumn(chunk, lx, lz, withered);
                }
            }
        }
        if (wrote) {
            chunk.isModified = true;
        }
    }
}
