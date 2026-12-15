// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.base;

import static com.miaokatze.gtsr.common.structure.GTSRStructureChecks.require;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.minimumCasings;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.ToLongFunction;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;

import org.apache.commons.lang3.tuple.Pair;

import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizons.modularui.common.widget.DynamicPositionedColumn;
import com.gtnewhorizons.modularui.common.widget.FakeSyncWidget;
import com.gtnewhorizons.modularui.common.widget.SlotWidget;
import com.gtnewhorizons.modularui.common.widget.TextWidget;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.ReviewedStructure;
import com.miaokatze.gtsr.common.structure.ReviewedStructure.Offsets;
import com.miaokatze.gtsr.common.util.GTSRFluidWindowTexture;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.common.util.HubBindingUtil;
import com.miaokatze.gtsr.common.util.HubTeleportUtil;
import com.miaokatze.gtsr.common.util.UnitFormatUtil;
import com.miaokatze.gtsr.register.TextureManager;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IHatchElement;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.GTUtility;
import gregtech.api.util.HatchElementBuilder;
import gregtech.api.util.IGTHatchAdder;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.common.blocks.ItemMachines;
import io.netty.buffer.ByteBuf;

/**
 * 双枢纽（蒸汽/蓄水）钩子基类（O2-02/A04-H1）：上提两侧逐字镜像的无状态段——绑定缓存节点的
 * 注册/注销/解析与每 tick 节流、状态 UI 列表序列化与远程操作组、绑定调试、芯片判定、
 * 螺丝刀溢流输入切换与节点传输速率计算。
 *
 * 两侧本质差异（类型串族、存储锁表示、绑定列表 NBT 格式）经钩子 {@link #resolveNodeType(IHubCacheNode)}
 * 与子类留存段保留；网络同步 tag 字段（x/y/z/dim/type/name/fluid/stored/cap/rate/capPct/out/auto/modeLocked）
 * 与存档 NBT 键名一律逐字保留——基类化零行为变化（A04 施工图 4.1 镜像方法迁移表）。
 */
public abstract class MTEHubArrayBase<T extends MTEHubArrayBase<T>> extends MTEGTSRMultiBlockBase<T>
    implements IHubController {

    /** 绑定节点解析失败后的重试间隔（tick）：两侧原独立常量现值同为 20，统一单源。 */
    protected static final int BOUND_NODE_RETRY_INTERVAL = 20;

    /** 已解析且存活的绑定节点重验间隔（tick）：稳态避免每 20t 重复跨维度 world/TE 查询。 */
    protected static final int LIVE_NODE_REVALIDATE_INTERVAL = 100;

    /**
     * Pure-Java cache-hit and retry gate for bound node resolution (zero MC/GT {@code <clinit>} dependency).
     */
    public static final class HubNodeCacheGate {

        public static final int MISS_RETRY_INTERVAL = BOUND_NODE_RETRY_INTERVAL;
        public static final int LIVE_REVALIDATE_INTERVAL = LIVE_NODE_REVALIDATE_INTERVAL;

        private HubNodeCacheGate() {}

        public static boolean shouldReuseCachedLive(boolean hasCached, long lastLookupTick, long nextLookupTick,
            long nowTick) {
            return hasCached && (lastLookupTick == nowTick || nowTick < nextLookupTick);
        }

        public static boolean shouldSkipMissRetry(boolean loadChunk, long nextLookupTick, long nowTick) {
            return !loadChunk && nowTick < nextLookupTick;
        }

        public static long nextLookupTick(long nowTick, boolean hit) {
            return nowTick + (hit ? LIVE_REVALIDATE_INTERVAL : MISS_RETRY_INTERVAL);
        }
    }

    /** 非缓存节点（奇点仓等）的固定交互速率上限（L/tick）：两侧原独立常量现值同为 1,000,000，统一单源。 */
    protected static final int DEFAULT_NODE_TRANSFER_RATE = 1_000_000;

    /** 结构件名（字面值两侧一致，单源上提；结构定义本体仍留子类）。 */
    protected static final String STRUCTURE_PIECE_BASE = "base";
    protected static final String STRUCTURE_PIECE_STACK = "stack";
    protected static final String STRUCTURE_PIECE_CAP = "cap";

    /** 基材外壳纹理索引（sBlockCasings1:10）：结构注册与贴图回退共用。 */
    protected static final int CASING_INDEX = GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings1, 10);

    // 正面枢纽框架层（customAlpha pass1 图标，extFacing 对齐多方块旋转）：registerIcons（仅客户端）时
    // 构造并静态缓存，getTexture 复用勿每调用 new，服务端类加载不触碰渲染类
    protected static ITexture FRAME_UNBOUND_FACING;

    private static Item sHubChipItem;
    private static boolean sHubChipResolved;
    private static Item sReinforcedChipItem;
    private static boolean sReinforcedChipResolved;

    /**
     * 绑定缓存节点记录（坐标 + 解析缓存）。
     * NBT 序列化两侧格式不同（Steam：NBTTagList 逐项；Water：count+nodeN），读写实现留子类。
     */
    protected static class BoundCacheNode {

        public final int x, y, z;
        public final int dimensionId;
        public final boolean isReinforced;
        public boolean isOutputMode;
        public transient IGregTechTileEntity cachedTile;
        public transient long lastLookupTick;
        public transient long nextLookupTick;
        public transient boolean lastLookupLoaded;

        public BoundCacheNode(int x, int y, int z, int dim, boolean reinforced, boolean outputMode) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.dimensionId = dim;
            this.isReinforced = reinforced;
            this.isOutputMode = outputMode;
        }

        /** 无 reinforced 维度的便捷构造（蓄水枢纽族：该字段恒 false 且不参与序列化）。 */
        public BoundCacheNode(int x, int y, int z, int dim, boolean outputMode) {
            this(x, y, z, dim, false, outputMode);
        }

        public void invalidateCache() {
            cachedTile = null;
            lastLookupTick = 0;
            nextLookupTick = 0;
            lastLookupLoaded = false;
        }
    }

    protected final ArrayList<BoundCacheNode> mBoundNodes = new ArrayList<>();
    public boolean mOverflowInput = false;
    public int mSetTier = -1;
    private final int[] unitCounts = new int[HubMaterial.channels()
        .size()];
    private final int[] mUnitCountsScratch = new int[HubMaterial.channels()
        .size()];
    private long mCachedBaseUnitCapacity = -1L;
    private boolean mHasCompletedStructureCheck = false;
    public int mStackCount = 0;
    protected int mCasingTier = -1;
    protected int mPipeTier = -1;
    protected int mFrameTier = -1;
    /** 渲染状态同步去重 key（存储流体名），服务端 onPostTick 维护，变化才 issueTileUpdate。 */
    protected String mLastSyncKey = null;
    // 存储流体名的客户端副本（description packet 同步）：正面流体窗取流体用，空串=无（回退默认流体）
    protected String mClientFluidName = "";

    /**
     * 窗流体记忆名（服务端真值）：存储非空时每 tick 刷新为当前存储流体名，抽干清空后保持不变；
     * 新流体到来覆盖记忆，方块破坏即重置（存档键 gtsr.memoryFluid 只进 TE 存档，物品链不携带，
     * 旧档无键=空串→族默认流体）。
     */
    protected String mMemoryFluidName = "";

    protected MTEHubArrayBase(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
    }

    protected MTEHubArrayBase(String aName) {
        super(aName);
    }

    /** 按实际节点类判定本族类型字符串（类型串族不同，两侧各持一份 instanceof 表）。 */
    protected abstract String resolveNodeType(IHubCacheNode node);

    /** 总容量公式（单元计数与芯片倍率族差异：字段留子类，读数经本钩子单点化）。 */
    public abstract long getTotalCapacity();

    /** Native removal/unload also enters clearHatches; release custom I/O references there too. */
    @Override
    public void clearHatches() {
        mAutoOutputBackoff.resetAll();
        detachHatchControllers();
        super.clearHatches();
    }

    public boolean isFormed() {
        return mMachine;
    }

    /**
     * 远程节点注册就绪门（IHubArray）：双枢纽恒就绪——历史语义为仅钻井枢纽设
     * 「成形且允许运作」门（见 MTESingularityDrillingHub 覆写）。
     */
    @Override
    public boolean isReadyForRemoteRegistration() {
        return true;
    }

    // region 绑定缓存节点注册/注销/模式同步（IHubArray）

    protected BoundCacheNode findBoundNode(int x, int y, int z, int dim) {
        for (int i = 0, n = mBoundNodes.size(); i < n; i++) {
            BoundCacheNode node = mBoundNodes.get(i);
            if (node.x == x && node.y == y && node.z == z && node.dimensionId == dim) {
                return node;
            }
        }
        return null;
    }

    @Override
    public void registerCacheNode(int x, int y, int z, int dim, boolean isOutputMode) {
        BoundCacheNode existing = findBoundNode(x, y, z, dim);
        if (existing != null) {
            existing.isOutputMode = isOutputMode;
            existing.invalidateCache();
        } else {
            mBoundNodes.add(new BoundCacheNode(x, y, z, dim, false, isOutputMode));
        }
    }

    @Override
    public void unregisterCacheNode(int x, int y, int z, int dim) {
        BoundCacheNode existing = findBoundNode(x, y, z, dim);
        if (existing != null) {
            existing.invalidateCache();
            mBoundNodes.remove(existing);
        }
    }

    @Override
    public void updateCacheNodeMode(int x, int y, int z, int dim, boolean isOutputMode) {
        BoundCacheNode existing = findBoundNode(x, y, z, dim);
        if (existing != null) {
            existing.isOutputMode = isOutputMode;
        }
    }

    // endregion

    // region 绑定节点解析（每 tick 节流 / 行为触发即时重解析）

    protected IHubCacheNode resolveCacheNodeForAction(int x, int y, int z, int dim) {
        BoundCacheNode bound = findBoundNode(x, y, z, dim);
        if (bound == null) return null;
        bound.invalidateCache();
        IHubCacheNode node = resolveCacheNode(bound, false);
        IGregTechTileEntity base = getBaseMetaTileEntity();
        return node != null && base != null
            && node.isBoundToHubAt(
                base.getXCoord(),
                base.getYCoord(),
                base.getZCoord(),
                base.getWorld().provider.dimensionId) ? node : null;
    }

    /**
     * Resolves a bound node at most once per world tick. UI polling never loads chunks; explicit transfer/action
     * operations may load the target chunk. A temporarily unavailable world/chunk is not treated as an invalid node.
     */
    protected IHubCacheNode resolveCacheNode(BoundCacheNode bound, boolean loadChunk) {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        World hubWorld = base == null ? null : base.getWorld();
        long now = hubWorld == null ? 0L : hubWorld.getTotalWorldTime();
        if (HubNodeCacheGate
            .shouldReuseCachedLive(bound.cachedTile != null, bound.lastLookupTick, bound.nextLookupTick, now)) {
            if (isLiveCachedNode(bound)) {
                IMetaTileEntity mte = bound.cachedTile.getMetaTileEntity();
                if (mte instanceof IHubCacheNode node && isNodeBoundToThisHub(node)) return node;
            }
            bound.cachedTile = null;
            bound.nextLookupTick = 0;
        }
        if (HubNodeCacheGate.shouldSkipMissRetry(loadChunk, bound.nextLookupTick, now)) return null;

        bound.lastLookupTick = now;
        bound.lastLookupLoaded = false;
        World world = DimensionManager.getWorld(bound.dimensionId);
        if (world == null) {
            bound.cachedTile = null;
            bound.nextLookupTick = HubNodeCacheGate.nextLookupTick(now, false);
            return null;
        }
        if (!world.blockExists(bound.x, 0, bound.z)) {
            if (!loadChunk || !HubTeleportUtil.ensureAutomationChunkLoaded(world, bound.x, bound.z)) {
                bound.cachedTile = null;
                bound.nextLookupTick = HubNodeCacheGate.nextLookupTick(now, false);
                return null;
            }
        }
        if (!world.blockExists(bound.x, bound.y, bound.z)) {
            bound.cachedTile = null;
            bound.nextLookupTick = HubNodeCacheGate.nextLookupTick(now, false);
            return null;
        }

        bound.lastLookupLoaded = true;
        TileEntity te = world.getTileEntity(bound.x, bound.y, bound.z);
        if (te instanceof IGregTechTileEntity gte && !gte.isDead()
            && gte.getMetaTileEntity() instanceof IHubCacheNode node
            && isNodeBoundToThisHub(node)) {
            bound.cachedTile = gte;
            bound.nextLookupTick = HubNodeCacheGate.nextLookupTick(now, true);
            return node;
        }
        bound.cachedTile = null;
        bound.nextLookupTick = HubNodeCacheGate.nextLookupTick(now, false);
        return null;
    }

    private boolean isLiveCachedNode(BoundCacheNode bound) {
        IGregTechTileEntity tile = bound.cachedTile;
        if (tile == null || tile.isDead()) return false;
        if (tile instanceof TileEntity te) {
            return !te.isInvalid() && te.getWorldObj() != null;
        }
        return tile.getWorld() != null;
    }

    private boolean isNodeBoundToThisHub(IHubCacheNode node) {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        return base != null && base.getWorld() != null
            && node.isBoundToHubAt(
                base.getXCoord(),
                base.getYCoord(),
                base.getZCoord(),
                base.getWorld().provider.dimensionId);
    }

    // endregion

    // region 状态 UI 列表序列化与远程操作组（网络 tag 字段名逐字保留）

    /**
     * 序列化当前绑定缓存节点列表（供状态 UI 同步显示）。
     * 每项含：坐标/维度/类型(type)/自定义名(name)/流体名(fluid)/储量(stored,long)/容量(cap,long)/
     * 速率百分比(rate)/输出模式(out)。节点无法解析时数据回退为空/0，行仍显示（标记离线）。
     */
    public NBTTagList getCacheNodeListTag() {
        NBTTagList list = new NBTTagList();
        for (BoundCacheNode node : mBoundNodes) {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setInteger("x", node.x);
            tag.setInteger("y", node.y);
            tag.setInteger("z", node.z);
            tag.setInteger("dim", node.dimensionId);
            IHubCacheNode cacheNode = resolveCacheNode(node, false);
            tag.setString("type", cacheNode != null ? resolveNodeType(cacheNode) : "");
            // 节点自定义名（无则为空串，客户端回退显示默认类型名；奇点仓恒空串）
            tag.setString("name", cacheNode != null ? cacheNode.getCustomName() : "");
            tag.setString("fluid", cacheNode != null ? cacheNode.getStoredFluidName() : "");
            // stored/cap 必须 long：强化/超压节点容量超出 int 范围
            tag.setLong("stored", cacheNode != null ? cacheNode.getStoredFluidAmount() : 0L);
            tag.setLong("cap", cacheNode != null ? cacheNode.getFluidCapacityLong() : 0L);
            // 速率百分比（奇点仓无速率档恒 100；GUI 侧 S4 再对仓隐藏/改容量按钮）
            tag.setInteger("rate", cacheNode != null ? cacheNode.getTransferRatePercent() : 0);
            tag.setLong("actualRate", cacheNode != null ? cacheNode.getEffectiveHubTransferRate() : 0L);
            tag.setLong("maxRate", cacheNode != null ? cacheNode.getMaximumHubTransferRate() : 0L);
            tag.setLong("maxCap", cacheNode != null ? cacheNode.getMaximumFluidCapacity() : 0L);
            // 容量档百分比（S4：缓存节点与接收仓生效；发送仓恒 100，GUI 容量按钮对其禁用）
            tag.setInteger("capPct", cacheNode != null ? cacheNode.getCapacityLimitPercent() : 100);
            tag.setBoolean("out", cacheNode != null ? cacheNode.isOutputMode() : node.isOutputMode);
            // 自动输出开关（与方向模式解耦）：节点离线时回退 false（奇点仓恒 false）
            tag.setBoolean("auto", cacheNode != null && cacheNode.isAutoOutput());
            tag.setBoolean("modeLocked", cacheNode != null && cacheNode.isOutputModeLocked());
            list.appendTag(tag);
        }
        return list;
    }

    /** 状态 UI 循环节点交互速率百分比（与手持芯片右击同一循环逻辑；奇点仓为 no-op）。 */
    public void setCacheNodeRateFromGui(int x, int y, int z, int dim, long value) {
        IHubCacheNode node = resolveCacheNodeForAction(x, y, z, dim);
        if (node != null && value >= 0 && value <= node.getMaximumHubTransferRate()) node.setHubTransferRate(value);
    }

    public void setCacheNodeCapacityFromGui(int x, int y, int z, int dim, long value) {
        IHubCacheNode node = resolveCacheNodeForAction(x, y, z, dim);
        if (node != null && node.supportsCapacityTier() && value > 0 && value <= node.getMaximumFluidCapacity())
            node.setFluidCapacityLimit(value);
    }

    public void cycleCacheNodeRateFromGui(int x, int y, int z, int dim) {
        IHubCacheNode node = resolveCacheNodeForAction(x, y, z, dim);
        if (node == null) return;
        node.cycleTransferRatePercent();
    }

    /** 状态 UI 循环节点容量上限百分比（S4：缓存节点与接收仓；发送仓为 no-op，与空手 Shift 右击同逻辑）。 */
    public void cycleCacheNodeCapFromGui(int x, int y, int z, int dim) {
        IHubCacheNode node = resolveCacheNodeForAction(x, y, z, dim);
        if (node == null) return;
        node.cycleCapacityLimitPercent();
    }

    /** 状态 UI 切换节点输出模式：写节点本体 + 同步枢纽侧绑定记录（IHubArray.updateCacheNodeMode）。 */
    public void setCacheNodeModeFromGui(int x, int y, int z, int dim, boolean output) {
        IHubCacheNode node = resolveCacheNodeForAction(x, y, z, dim);
        if (node == null) return;
        // 模式锁定节点（奇点仓）：服务端整体拒改（节点与枢纽侧记录都不动，避免传输方向错位）
        if (node.isOutputModeLocked()) return;
        node.setOutputMode(output);
        updateCacheNodeMode(x, y, z, dim, output);
    }

    /** 状态 UI 切换节点自动输出开关：只写节点本体（与方向模式解耦，枢纽绑定记录无需同步）。 */
    public void setCacheNodeAutoFromGui(int x, int y, int z, int dim, boolean auto) {
        IHubCacheNode node = resolveCacheNodeForAction(x, y, z, dim);
        if (node == null) return;
        node.setAutoOutput(auto);
    }

    /**
     * 状态 UI 重命名节点：名字在服务端做安全裁剪（剔 §/去首尾空白/≤24 字符），
     * 裁剪后为空表示清除自定义名（UI 回退默认类型名）。
     * 名字变化由列表每 tick 变化检测自动同步到枢纽状态 UI 客户端；
     * 节点方块自身（GUI 标题/Waila）另经 issueTileUpdate 触发 description packet 同步。
     */
    public void renameCacheNodeFromGui(int x, int y, int z, int dim, String name) {
        IHubCacheNode node = resolveCacheNodeForAction(x, y, z, dim);
        if (node == null) return;
        node.setCustomName(MTERemoteWorkerNode.sanitizeCustomName(name));
        // 触发节点 TE 重同步（S35 description packet），客户端 MTE 拿到新自定义名以更新 GUI 标题
        if (node instanceof MetaTileEntity mte && mte.getBaseMetaTileEntity() != null) {
            mte.getBaseMetaTileEntity()
                .issueTileUpdate();
        }
    }

    /** Performs the same validated, one-singularity teleport used by the drilling hub status UI. */
    public void teleportPlayerToNodeFromGui(EntityPlayer player, int x, int y, int z, int dim) {
        if (player == null) return;
        if (!canUseStatusAction(player) || findBoundNode(x, y, z, dim) == null) {
            GTUtility.sendChatToPlayer(player, StatCollector.translateToLocal("gtsr.hub_status.teleport_fail_node"));
            return;
        }

        World targetWorld = HubTeleportUtil.resolveTargetWorld(player, dim);
        if (targetWorld == null) {
            GTUtility.sendChatToPlayer(player, StatCollector.translateToLocal("gtsr.hub_status.teleport_fail_dim"));
            return;
        }
        if (!HubTeleportUtil.ensureChunkLoaded(targetWorld, x, z)) {
            GTUtility.sendChatToPlayer(player, StatCollector.translateToLocal("gtsr.hub_status.teleport_fail_node"));
            return;
        }

        IHubCacheNode node = resolveCacheNodeForAction(x, y, z, dim);
        if (node == null || !acceptsNodeType(resolveNodeType(node))) {
            GTUtility.sendChatToPlayer(player, StatCollector.translateToLocal("gtsr.hub_status.teleport_fail_node"));
            return;
        }

        int safeY = HubTeleportUtil.findSafeTeleportHeight(targetWorld, x, y, z);
        if (safeY < 0) {
            GTUtility.sendChatToPlayer(player, StatCollector.translateToLocal("gtsr.hub_status.teleport_fail_unsafe"));
            return;
        }
        if (!HubTeleportUtil.teleportPlayer(player, targetWorld, dim, x, safeY, z)) {
            GTUtility
                .sendChatToPlayer(player, StatCollector.translateToLocal("gtsr.hub_status.teleport_no_singularity"));
        }
    }

    public boolean canUseStatusAction(EntityPlayer player) {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        World world = base == null ? null : base.getWorld();
        if (com.miaokatze.gtsr.common.terminal.MachineTerminalHistory.hasRemoteAccess(player, base)) return true;
        if (!(player instanceof net.minecraft.entity.player.EntityPlayerMP)
            || player instanceof net.minecraftforge.common.util.FakePlayer
            || base == null
            || world == null
            || player.dimension != world.provider.dimensionId) return false;
        return base.canAccessData() && base.isUseableByPlayer(player)
            && player.getDistanceSq(base.getXCoord() + 0.5D, base.getYCoord() + 0.5D, base.getZCoord() + 0.5D) <= 64.0D;
    }

    // endregion

    // region 芯片判定 / 绑定调试 / 螺丝刀 / 节点传输速率

    protected static boolean isHubChipStack(ItemStack stack) {
        if (stack == null) return false;
        if (!sHubChipResolved) {
            ItemStack ref = GTSRItemList.HubSingularityChip.get(1);
            if (ref != null) {
                sHubChipItem = ref.getItem();
                sHubChipResolved = true;
            } else {
                return GTSRItemList.HubSingularityChip.isStackEqual(stack, true, true);
            }
        }
        return stack.getItem() == sHubChipItem;
    }

    protected static boolean isReinforcedChipStack(ItemStack stack) {
        if (stack == null) return false;
        if (!sReinforcedChipResolved) {
            ItemStack ref = GTSRItemList.ReinforcedHubSingularityChip.get(1);
            if (ref != null) {
                sReinforcedChipItem = ref.getItem();
                sReinforcedChipResolved = true;
            } else {
                return GTSRItemList.ReinforcedHubSingularityChip.isStackEqual(stack, true, true);
            }
        }
        return stack.getItem() == sReinforcedChipItem;
    }

    /** 普通或强化奇点芯片任一在位（绑定/传输门控）。 */
    protected boolean hasChipInstalled() {
        ItemStack stack = getControllerSlot();
        return stack != null && (isHubChipStack(stack) || isReinforcedChipStack(stack));
    }

    protected boolean hasHubChipInstalled() {
        return isHubChipStack(getControllerSlot());
    }

    /** 强化奇点芯片（等级3 前置）：容量×20 与超压节点绑定门控共用。 */
    protected boolean hasReinforcedChipInstalled() {
        return supportsReinforcedChip(mSetTier) && isReinforcedChipStack(getControllerSlot());
    }

    /** 手持芯片右击的绑定列表调试输出（节点不足/无芯片提示 + 逐节点坐标与方向）。 */
    protected void sendBindingDebug(EntityPlayer aPlayer) {
        GTUtility.sendChatToPlayer(aPlayer, StatCollector.translateToLocal("gtsr.binding.debug_title"));
        if (mBoundNodes.isEmpty()) {
            GTUtility.sendChatToPlayer(aPlayer, StatCollector.translateToLocal("gtsr.binding.debug_no_bindings"));
            return;
        }
        if (!hasChipInstalled()) {
            GTUtility.sendChatToPlayer(aPlayer, StatCollector.translateToLocal("gtsr.binding.debug_no_chip"));
        }
        for (BoundCacheNode node : mBoundNodes) {
            String mode = node.isOutputMode ? StatCollector.translateToLocal("gtsr.binding.debug_output")
                : StatCollector.translateToLocal("gtsr.binding.debug_input");
            String posInfo = StatCollector.translateToLocal("gtsr.binding.debug_node") + "("
                + node.x
                + ", "
                + node.y
                + ", "
                + node.z
                + ") DIM:"
                + node.dimensionId
                + " "
                + StatCollector.translateToLocal("gtsr.binding.debug_mode")
                + mode;
            GTUtility.sendChatToPlayer(aPlayer, posInfo);
        }
    }

    @Override
    public void onScrewdriverRightClick(ForgeDirection side, EntityPlayer aPlayer, float aX, float aY, float aZ,
        ItemStack aTool) {
        mOverflowInput = !mOverflowInput;
        if (aPlayer.worldObj.isRemote) return;
        GTUtility.sendChatToPlayer(
            aPlayer,
            StatCollector.translateToLocal("gtsr.tooltip.shared.overflow_input") + ": "
                + (mOverflowInput ? EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.shared.on")
                    : EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.shared.off")));
    }

    /**
     * 按节点交互速率百分比计算实际传输速率。
     * S1 类型拓宽：缓存节点=速率百分比实算；奇点仓=固定常量（getEffectiveHubTransferRate 默认实现）。
     */
    protected int getNodeTransferRate(IGregTechTileEntity gte) {
        IMetaTileEntity mte = gte.getMetaTileEntity();
        if (mte instanceof IHubCacheNode cacheNode) {
            return (int) Math.min(cacheNode.getEffectiveHubTransferRate(), Integer.MAX_VALUE);
        }
        return DEFAULT_NODE_TRANSFER_RATE;
    }

    // endregion

    // region 周期服务 tick / 跨节点传输 / 存档 NBT 骨架（A04-H3）

    /**
     * Pure storage hubs never run recipes; skip GT5U's startRecipeProcessing / ValidMTEList hatch iteration while
     * keeping all base onPostTick structure/maintenance/timer behavior intact.
     */
    @Override
    protected void runMachine(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        if (mEfficiency > 0) {
            mEfficiency = Math.max(0, mEfficiency - efficiencyDecrease);
        }
    }

    protected final AutoOutputBackoff mAutoOutputBackoff = new AutoOutputBackoff();

    /**
     * Pure-Java per-hatch auto-output backoff tracker (no MC/GT class initialization dependency).
     * Active flow ({@code filled > 0}) keeps an immediate 1-tick push cadence; idle/blocked hatches
     * ({@code adjacent == null} or {@code filled == 0}) back off {@code 5t -> 10t -> 20t}, resetting
     * immediately on flow resume, storage {@code 0 -> >0} transition, or structure rebuild.
     */
    public static final class AutoOutputBackoff {

        public static final int ACTIVE_INTERVAL = 1;
        public static final int INITIAL_IDLE_INTERVAL = 5;
        public static final int MAX_IDLE_INTERVAL = 20;

        private int[] intervals = new int[0];
        private int[] cooldowns = new int[0];
        private boolean wasEmpty = true;

        public static int nextIdleInterval(int previousInterval) {
            if (previousInterval < INITIAL_IDLE_INTERVAL) return INITIAL_IDLE_INTERVAL;
            int doubled = previousInterval >= MAX_IDLE_INTERVAL ? MAX_IDLE_INTERVAL : previousInterval * 2;
            return Math.min(doubled, MAX_IDLE_INTERVAL);
        }

        public void resetAll() {
            Arrays.fill(intervals, ACTIVE_INTERVAL);
            Arrays.fill(cooldowns, 0);
            wasEmpty = true;
        }

        public void onStorageEmpty() {
            wasEmpty = true;
        }

        public void prepareForTick(int hatchCount) {
            if (intervals.length < hatchCount) {
                int prevLen = intervals.length;
                intervals = Arrays.copyOf(intervals, hatchCount);
                cooldowns = Arrays.copyOf(cooldowns, hatchCount);
                Arrays.fill(intervals, prevLen, hatchCount, ACTIVE_INTERVAL);
            }
            if (wasEmpty) {
                wasEmpty = false;
                for (int i = 0; i < hatchCount; i++) {
                    intervals[i] = ACTIVE_INTERVAL;
                    cooldowns[i] = 0;
                }
            }
        }

        public boolean shouldAttempt(int index) {
            if (cooldowns[index] > 0) {
                cooldowns[index]--;
                return false;
            }
            return true;
        }

        public void recordFlow(int index) {
            intervals[index] = ACTIVE_INTERVAL;
            cooldowns[index] = 0;
        }

        public void recordIdle(int index) {
            int next = nextIdleInterval(intervals[index]);
            intervals[index] = next;
            cooldowns[index] = next - 1;
        }

        public int currentInterval(int index) {
            return intervals[index];
        }

        public int currentCooldown(int index) {
            return cooldowns[index];
        }
    }

    /**
     * 服务端成形后每 tick 骨架：容量钳制 → 自动输出 → 存储流体名同步去重 → 周期传输分派。
     * 族差异经钩子保留（储量表量/自动输出/同步流体名/传输触发节奏——Steam 用持久化 mTickCounter
     * 计数、Water 用世界 aTick 取模，触发语义两侧原样保留）。
     */
    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        super.onPostTick(aBaseMetaTileEntity, aTick);
        if (!aBaseMetaTileEntity.isServerSide() || !mMachine) return;

        long stored = getStoredFluidAmount();
        if (stored > 0L) {
            long totalCapacity = getTotalCapacity();
            if (stored > totalCapacity) {
                setStoredFluidAmount(totalCapacity);
            }
            autoOutputStored(totalCapacity);
        } else {
            mAutoOutputBackoff.onStorageEmpty();
        }

        // 窗流体记忆维护（服务端）：存储非空即刷新记忆名，覆盖枢纽灌入/近亲注入/读档恢复全路径，
        // 每 tick 收敛；抽干清空后窗保持记忆流体
        String current = storedFluidNameForSync();
        if (!current.isEmpty() && !current.equals(mMemoryFluidName)) mMemoryFluidName = current;

        // 存储流体名变化才发 description packet（首流锁定、抽干清空后保持记忆流体，量变化不发包，稳态零流量）
        String syncKey = current.isEmpty() ? mMemoryFluidName : current;
        if (!syncKey.equals(mLastSyncKey)) {
            mLastSyncKey = syncKey;
            aBaseMetaTileEntity.issueTileUpdate();
        }

        if (!mBoundNodes.isEmpty()) {
            onBoundTransferTick(aTick);
        }
    }

    /** 当前存储量（族字段 mSteamStored/mWaterStored 留子类；IHubController hatch 视角读数）。 */
    @Override
    public abstract long getStoredFluidAmount();

    /** 写当前存储量（容量钳制用）。 */
    protected abstract void setStoredFluidAmount(long amount);

    /** 自动输出族差异钩子（溢流输出 hatch 循环；传入已计算的 totalCapacity 避免重复计算）。 */
    protected abstract void autoOutputStored(long totalCapacity);

    /** 存储流体名同步 key（空串=无存储；蒸汽侧取 FluidStack 名、水侧取 String 名）。 */
    protected abstract String storedFluidNameForSync();

    /**
     * 流体窗显示名（同步写值与去重 key 单源）：存储非空显示存储流体；存储空回退
     * {@link #mMemoryFluidName} 记忆名。记忆语义：服务端每 tick 收敛（见 {@link #onPostTick}），
     * 抽干清空后窗保持记忆流体，新流体覆盖记忆，方块破坏即重置（存档键 gtsr.memoryFluid 只进
     * TE 存档，物品/掉落链不携带；旧档无键回退空串→族默认流体）。
     */
    protected String displayFluidNameForSync() {
        String cur = storedFluidNameForSync();
        return cur.isEmpty() ? mMemoryFluidName : cur;
    }

    /** 周期传输触发族差异钩子（Steam：mTickCounter 计数取模；Water：世界 aTick 取模）。 */
    protected abstract void onBoundTransferTick(long aTick);

    /**
     * 跨维度绑定传输模板：逐绑定节点解析（行为触发可加载目标区块）→ 类型过滤 → 无效节点清理 →
     * 芯片门控后按方向调用族传输钩子。流体锁表示差异（Steam FluidStack 锁 / Water String 锁）
     * 全部收敛在 transferOneNode 钩子内。
     */
    protected void transferWithBoundNodes() {
        if (mBoundNodes.isEmpty()) return;
        boolean chipInstalled = hasChipInstalled();
        ArrayList<BoundCacheNode> invalidNodes = null;

        for (int i = 0, n = mBoundNodes.size(); i < n; i++) {
            BoundCacheNode node = mBoundNodes.get(i);
            // 节点类型过滤对齐 resolveNodeType+acceptsNodeType，而非硬 instanceof
            IHubCacheNode cacheNode = resolveCacheNode(node, true);
            if (cacheNode == null) {
                if (node.lastLookupLoaded) {
                    if (invalidNodes == null) invalidNodes = new ArrayList<>();
                    invalidNodes.add(node);
                }
                continue;
            }
            if (!acceptsNodeType(resolveNodeType(cacheNode)) || node.cachedTile == null) {
                if (invalidNodes == null) invalidNodes = new ArrayList<>();
                invalidNodes.add(node);
                continue;
            }
            // The live node owns its direction; a persisted hub entry may predate a mode change.
            node.isOutputMode = cacheNode.isOutputMode();
            if (!chipInstalled) continue;
            transferOneNode(node, node.cachedTile, getNodeTransferRate(node.cachedTile));
        }

        if (invalidNodes != null) {
            mBoundNodes.removeAll(invalidNodes);
        }
    }

    /** 单节点传输钩子：output 分支枢纽→节点（extract 族），input 分支节点→枢纽（receive 族）。 */
    protected abstract void transferOneNode(BoundCacheNode node, IGregTechTileEntity gte, int nodeRate);

    /**
     * 存档骨架：公共 tier/溢流开关字段与绑定列表键名两侧一致（mSetTier/mCasingTier/mPipeTier/
     * mFrameTier/mOverflowInput/mBoundNodes），族字段（储量/单元计数/存储流体）留子类写入；
     * 绑定列表两侧格式不同（Steam NBTTagList 逐项 / Water count+nodeN），经钩子保留。
     */
    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        aNBT.setInteger("mSetTier", mSetTier);
        aNBT.setInteger("mCasingTier", mCasingTier);
        aNBT.setInteger("mPipeTier", mPipeTier);
        aNBT.setInteger("mFrameTier", mFrameTier);
        aNBT.setBoolean("mOverflowInput", mOverflowInput);
        // 窗流体记忆名（仅服务端存档携带；物品链不写——破坏重置语义）
        if (!mMemoryFluidName.isEmpty()) aNBT.setString("gtsr.memoryFluid", mMemoryFluidName);
        if (!mBoundNodes.isEmpty()) {
            saveBoundNodes(aNBT);
        }
    }

    /** 绑定列表序列化钩子（mBoundNodes 键名固定，内部格式两侧保留）。 */
    protected abstract void saveBoundNodes(NBTTagCompound aNBT);

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        mSetTier = aNBT.getInteger("mSetTier");
        mCasingTier = aNBT.getInteger("mCasingTier");
        mPipeTier = aNBT.getInteger("mPipeTier");
        mFrameTier = aNBT.getInteger("mFrameTier");
        mOverflowInput = aNBT.getBoolean("mOverflowInput");
        // 窗流体记忆名读回；旧档无键回退空串（窗回退族默认流体，存档兼容）
        mMemoryFluidName = aNBT.hasKey("gtsr.memoryFluid") ? aNBT.getString("gtsr.memoryFluid") : "";
        mBoundNodes.clear();
        if (aNBT.hasKey("mBoundNodes")) {
            loadBoundNodes(aNBT);
        }
    }

    /** 绑定列表反序列化钩子（旧档两种格式各自回归）。 */
    protected abstract void loadBoundNodes(NBTTagCompound aNBT);

    // endregion

    // region 绑定流（onRightclick 模板 + bindOne/bindWhole + 成本钩子，吸收 O2-11 双枢纽绑定流）

    /** 客户端预检手持物是否属于本枢纽可绑定类型。 */
    public final boolean canBindHeld(ItemStack held) {
        return resolveHeldType(held) != null;
    }

    /** 手持物类型识别表（本族缓存节点 + 奇点仓物品；无法识别返回 null 走默认右键）。 */
    protected abstract String resolveHeldType(ItemStack held);

    /** 打开缓存节点状态管理界面（Modern UI 2，独立 factory；两侧 factory 不同）。 */
    protected abstract void openHubStatusGui(EntityPlayer player);

    /** 本族奇点仓类型对（输入仓类型, 输出仓类型）：模式锁定与恒定 output 判定共用。 */
    protected abstract Pair<String, String> singularityCompartmentTypes();

    /** 该类型绑定是否需要强化奇点芯片（等级3）门控：两侧仅超压档为 true。 */
    protected boolean requiresReinforcedChipToBind(String type) {
        return false;
    }

    /** 该类型是否属于强化变体（写入 hubPos 的 reinforced 标记）：仅蒸汽族 reinforced_steam 为 true。 */
    protected boolean isReinforcedType(String type) {
        return false;
    }

    /**
     * 绑定奇点成本钩子（吸收 O2-11 三态）：基类默认 0（蓄水枢纽族恒 0，自动退化为仅打标记）；
     * 蒸汽枢纽覆写查表（reinforced_steam=1、overpressure_steam=8、奇点仓=1），
     * 钻井枢纽成本恒 1（未挂本基类，经 HubBindingUtil 同窗口部分吸收）。
     */
    protected int getBindSingularityCost(String type) {
        return 0;
    }

    /** 奇点仓类型（模式锁定，右键已绑定分支只解绑不翻转）。 */
    protected boolean isModeLockedType(String type) {
        Pair<String, String> compartmentTypes = singularityCompartmentTypes();
        return type.equals(compartmentTypes.getLeft()) || type.equals(compartmentTypes.getRight());
    }

    /**
     * 锁定类型绑定时的 item output 恒定值（反转语义：false=枢纽→节点/接收仓，true=节点→枢纽/发送仓；
     * 与节点 loadNBTData 强制归位值互补）。非锁定类型保持 false（现状）。
     */
    protected boolean getLockedItemOutput(String type) {
        return type.equals(singularityCompartmentTypes().getRight());
    }

    /** 绑定 hubPos 的族差异字段（默认无；蒸汽族覆写补写 reinforced 标记）。 */
    protected void writeBindExtras(NBTTagCompound hubTag, boolean isReinforced) {}

    @Override
    public boolean onRightclick(IGregTechTileEntity aBaseMetaTileEntity, EntityPlayer aPlayer, ForgeDirection side,
        float aX, float aY, float aZ) {
        ItemStack held = aPlayer.getHeldItem();

        // 手持枢纽终端右击：打开缓存节点状态管理界面（Modern UI 2，独立 factory），
        // 不占用空手右键（空手仍打开主 GUI），与钻井枢纽的打开方式保持一致
        if (held != null && GTSRItemList.HubTerminal.isStackEqual(held, false, true)) {
            if (aBaseMetaTileEntity.isServerSide()) {
                openHubStatusGui(aPlayer);
            }
            return true;
        }

        if (held != null && (isHubChipStack(held) || isReinforcedChipStack(held))) {
            if (aBaseMetaTileEntity.isServerSide()) {
                sendBindingDebug(aPlayer);
            }
            return true;
        }

        if (held == null) {
            return super.onRightclick(aBaseMetaTileEntity, aPlayer, side, aX, aY, aZ);
        }

        if (!tryHandleNodeBindClick(aBaseMetaTileEntity, aPlayer, false)) {
            return super.onRightclick(aBaseMetaTileEntity, aPlayer, side, aX, aY, aZ);
        }
        return true;
    }

    /**
     * 手持缓存节点类物品右击本枢纽的绑定处理入口（onRightclick 与潜行放置拦截事件共用）：
     * 类型解析 → 芯片门控 → 已绑定堆叠翻转/解绑 → shift 整组绑定 / 普通拆一绑定。
     * bindWhole=true 时绑定整组；普通右击传 false 仅绑定一件。
     *
     * @return true=手持物属本枢纽可处理类型（调用方应吞掉本次交互）；false=非节点类物品
     */
    public boolean tryHandleNodeBindClick(IGregTechTileEntity aBaseMetaTileEntity, EntityPlayer aPlayer,
        boolean bindWhole) {
        ItemStack held = aPlayer.getHeldItem();
        String type = resolveHeldType(held);

        if (type == null) {
            return false;
        }

        if (!aBaseMetaTileEntity.isServerSide()) return true;

        if (requiresReinforcedChipToBind(type) && !hasReinforcedChipInstalled()) {
            GTUtility.sendChatToPlayer(
                aPlayer,
                StatCollector.translateToLocal("gtsr.binding.overpressure_no_reinforced_chip"));
            return true;
        }

        if (!hasChipInstalled()) {
            GTUtility.sendChatToPlayer(aPlayer, StatCollector.translateToLocal("gtsr.binding.no_chip"));
            return true;
        }

        int myX = aBaseMetaTileEntity.getXCoord();
        int myY = aBaseMetaTileEntity.getYCoord();
        int myZ = aBaseMetaTileEntity.getZCoord();
        int myDim = aBaseMetaTileEntity.getWorld().provider.dimensionId;

        // 已绑定本枢纽的堆叠：无论普通/shift，优先走现有 output 翻转/解绑交互（完全保留现状逻辑）
        if (held.hasTagCompound() && held.getTagCompound()
            .hasKey("gtsr.hubPos")) {
            NBTTagCompound existing = held.getTagCompound()
                .getCompoundTag("gtsr.hubPos");
            int boundX = existing.getInteger("x");
            int boundY = existing.getInteger("y");
            int boundZ = existing.getInteger("z");
            int boundDim = existing.getInteger("dim");

            if (boundX == myX && boundY == myY && boundZ == myZ && boundDim == myDim) {
                // 奇点仓模式锁定：不提供 output 翻转，右击只解绑（沿用现解绑文案）
                if (isModeLockedType(type)) {
                    held.getTagCompound()
                        .removeTag("gtsr.hubPos");
                    GTUtility.sendChatToPlayer(
                        aPlayer,
                        StatCollector.translateToLocal("gtsr.binding.cleared") + held.getDisplayName()
                            + StatCollector.translateToLocal("gtsr.binding.binding"));
                    return true;
                }
                boolean isOutput = existing.hasKey("output") && existing.getBoolean("output");

                if (!isOutput) {
                    existing.setBoolean("output", true);
                    GTUtility.sendChatToPlayer(
                        aPlayer,
                        StatCollector.translateToLocal("gtsr.binding.bound_input") + held.getDisplayName()
                            + StatCollector.translateToLocal("gtsr.binding.mode_input"));
                } else {
                    held.getTagCompound()
                        .removeTag("gtsr.hubPos");
                    GTUtility.sendChatToPlayer(
                        aPlayer,
                        StatCollector.translateToLocal("gtsr.binding.cleared") + held.getDisplayName()
                            + StatCollector.translateToLocal("gtsr.binding.binding"));
                }
                return true;
            }
        }

        // shift 右击：整个手持堆叠全部绑定（奇点消耗 = 单次成本 × 堆叠数量）；
        // 普通右击：拆出 1 个绑定（奇点按类型成本消耗一次），绑定物回背包，手持剩余保持未绑定
        boolean isReinforced = isReinforcedType(type);
        if (bindWhole) {
            bindWholeHeld(aPlayer, held, type, isReinforced, myX, myY, myZ, myDim);
        } else {
            bindOneFromHeld(aPlayer, held, type, isReinforced, myX, myY, myZ, myDim);
        }
        return true;
    }

    /**
     * 普通右击：从手持堆叠拆出 1 个缓存节点绑定到本枢纽（无 singularity_consumed 标记则按类型成本
     * 消耗一次奇点：成本表见 getBindSingularityCost；0 成本族仅打标记），
     * 写 hubPos NBT 后放回玩家背包（背包无空位则落地），手持剩余 N-1 个保持未绑定。
     * 绑定他处的堆叠仅覆盖拆出的这 1 个。
     */
    protected void bindOneFromHeld(EntityPlayer aPlayer, ItemStack held, String type, boolean isReinforced, int myX,
        int myY, int myZ, int myDim) {
        // 先按手持标记状态决定是否消耗：无标记则按类型成本消耗一次（不足则报错不执行，保持手持原状）
        if (!held.hasTagCompound() || !held.getTagCompound()
            .hasKey("gtsr.singularity_consumed")) {
            int singularityCost = getBindSingularityCost(type);
            if (singularityCost > 0 && !HubBindingUtil.consumeSteamEntangledSingularities(aPlayer, singularityCost)) {
                GTUtility.sendChatToPlayer(
                    aPlayer,
                    StatCollector.translateToLocal("gtsr.binding.no_singularity") + " (" + singularityCost + ")");
                return;
            }
        }

        // 拆 1 个（copy + 减量，≤0 则清手持槽）
        ItemStack bound = held.copy();
        bound.stackSize = 1;
        held.stackSize--;
        if (held.stackSize <= 0) {
            aPlayer.inventory.mainInventory[aPlayer.inventory.currentItem] = null;
        }

        // 打标记（拆出物继承原 NBT，无标记则补；标记/消耗只作用于拆出物）
        if (!bound.hasTagCompound()) {
            bound.setTagCompound(new NBTTagCompound());
        }
        bound.getTagCompound()
            .setBoolean("gtsr.singularity_consumed", true);

        // 写 hubPos（覆盖绑定他处的旧 hubPos；机器侧 output 按语义直存，族差异字段经钩子补写）
        NBTTagCompound hubTag = HubBindingUtil.createHubPosTag(myX, myY, myZ, myDim, type, getLockedItemOutput(type));
        writeBindExtras(hubTag, isReinforced);
        bound.getTagCompound()
            .setTag("gtsr.hubPos", hubTag);

        GTUtility.addItemToPlayerInventory(aPlayer, bound);
        aPlayer.inventoryContainer.detectAndSendChanges();
        String modeKey = getLockedItemOutput(type) ? "gtsr.binding.mode_input" : "gtsr.binding.mode_output";
        GTUtility.sendChatToPlayer(
            aPlayer,
            StatCollector.translateToLocal("gtsr.binding.bound_output") + bound.getDisplayName()
                + StatCollector.translateToLocal(modeKey));
    }

    /**
     * shift 右击：整个手持堆叠全部绑定到本枢纽，奇点消耗 = 单次成本 × 堆叠数量
     * （背包总量不足则报错不执行；0 成本族仅打标记）。绑定他处的堆叠覆盖整堆。
     */
    protected void bindWholeHeld(EntityPlayer aPlayer, ItemStack held, String type, boolean isReinforced, int myX,
        int myY, int myZ, int myDim) {
        // 无标记则按"单次成本 × 堆叠数量"消耗奇点并给整堆打标记
        if (!held.hasTagCompound() || !held.getTagCompound()
            .hasKey("gtsr.singularity_consumed")) {
            int singularityCost = getBindSingularityCost(type) * held.stackSize;
            if (singularityCost > 0 && !HubBindingUtil.consumeSteamEntangledSingularities(aPlayer, singularityCost)) {
                GTUtility.sendChatToPlayer(
                    aPlayer,
                    StatCollector.translateToLocal("gtsr.binding.no_singularity") + " (" + singularityCost + ")");
                return;
            }
            if (!held.hasTagCompound()) {
                held.setTagCompound(new NBTTagCompound());
            }
            held.getTagCompound()
                .setBoolean("gtsr.singularity_consumed", true);
        }

        // 整堆写 hubPos（覆盖绑定他处的旧 hubPos；机器侧 output 按语义直存，族差异字段经钩子补写）
        NBTTagCompound hubTag = HubBindingUtil.createHubPosTag(myX, myY, myZ, myDim, type, getLockedItemOutput(type));
        writeBindExtras(hubTag, isReinforced);
        held.getTagCompound()
            .setTag("gtsr.hubPos", hubTag);

        aPlayer.inventoryContainer.detectAndSendChanges();
        String modeKey = getLockedItemOutput(type) ? "gtsr.binding.mode_input" : "gtsr.binding.mode_output";
        GTUtility.sendChatToPlayer(
            aPlayer,
            StatCollector.translateToLocal("gtsr.binding.bound_output") + held.getDisplayName()
                + StatCollector.translateToLocal(modeKey));
    }

    // endregion

    // region 展示层与结构校验模板（A04-H4：registerIcons/getTexture/描述同步/drawTexts/getInfoData/
    // createTooltip + checkMachine 骨架；族差异经钩子参数化，网络 tag 键与 lang 键逐字保留）

    /** 族 lang 前缀（"steam_hub"/"water_hub"）：GUI 词条、tooltip 与 Waila 键组合用。 */
    protected abstract String guiLangPrefix();

    /** 单层存储单元容量倍数（25/9）：GUI 存储上限读数用。 */
    protected abstract int unitsPerStack();

    public final int getTotalUnitCount() {
        int sum = 0;
        for (int c : unitCounts) {
            sum += c;
        }
        return sum;
    }

    public final int getMatchingUnitCount() {
        return getUnitCount(HubMaterial.fromChannel(mSetTier));
    }

    protected final int getUnitCount(HubMaterial material) {
        return material == null ? 0 : unitCounts[material.channel() - 1];
    }

    private void setUnitCount(HubMaterial material, int count) {
        unitCounts[material.channel() - 1] = Math.max(0, count);
        mCachedBaseUnitCapacity = -1L;
    }

    protected abstract long unitCapacityForMaterial(HubMaterial material);

    protected final void invalidateCachedBaseUnitCapacity() {
        mCachedBaseUnitCapacity = -1L;
    }

    protected final long getCachedBaseUnitCapacity() {
        long cached = mCachedBaseUnitCapacity;
        if (cached < 0L) {
            long total = 0L;
            List<HubMaterial> channels = HubMaterial.channels();
            for (int i = 0, n = channels.size(); i < n; i++) {
                int count = unitCounts[i];
                if (count > 0) {
                    total += count * unitCapacityForMaterial(channels.get(i));
                }
            }
            cached = total;
            mCachedBaseUnitCapacity = cached;
        }
        return cached;
    }

    protected final long getUnitCapacity(ToLongFunction<HubMaterial> perUnit) {
        long total = 0;
        List<HubMaterial> channels = HubMaterial.channels();
        for (int i = 0, n = channels.size(); i < n; i++) {
            HubMaterial material = channels.get(i);
            total += getUnitCount(material) * perUnit.applyAsLong(material);
        }
        return total;
    }

    protected final void saveUnitCounts(NBTTagCompound nbt, String bronze, String steel, String tungsten) {
        nbt.setInteger(bronze, getUnitCount(HubMaterial.BRONZE));
        nbt.setInteger(steel, getUnitCount(HubMaterial.STEEL));
        nbt.setInteger(tungsten, getUnitCount(HubMaterial.TUNGSTEN_STEEL));
        nbt.setInteger("mAluminiumUnitCount", getUnitCount(HubMaterial.ALUMINIUM));
        nbt.setInteger("mStainlessSteelUnitCount", getUnitCount(HubMaterial.STAINLESS_STEEL));
        nbt.setInteger("mTitaniumUnitCount", getUnitCount(HubMaterial.TITANIUM));
    }

    protected final void loadUnitCounts(NBTTagCompound nbt, String bronze, String steel, String tungsten) {
        setUnitCount(HubMaterial.BRONZE, nbt.getInteger(bronze));
        setUnitCount(HubMaterial.STEEL, nbt.getInteger(steel));
        setUnitCount(HubMaterial.TUNGSTEN_STEEL, nbt.getInteger(tungsten));
        setUnitCount(HubMaterial.ALUMINIUM, nbt.getInteger("mAluminiumUnitCount"));
        setUnitCount(HubMaterial.STAINLESS_STEEL, nbt.getInteger("mStainlessSteelUnitCount"));
        setUnitCount(HubMaterial.TITANIUM, nbt.getInteger("mTitaniumUnitCount"));
    }

    public static boolean supportsReinforcedChip(int tier) {
        return HubMaterial.fromChannel(tier) == HubMaterial.TUNGSTEN_STEEL;
    }

    protected static <H extends MTEHubArrayBase<H>> HatchElementBuilder<H> storageConstructionHatches(
        Class<H> controller) {
        return buildHatchAdder(controller).anyOf(StorageUnitElement.INSTANCE)
            .casingIndex(CASING_INDEX)
            .hint(2)
            .hatchItemFilterAnd((hub, trigger) -> {
                int channel = trigger == null ? 1 : ChannelDataAccessor.getChannelData(trigger, "casing");
                HubMaterial material = HubMaterial.fromConstructionLevel(channel);
                return stack -> HubMaterial.fromUnit(ItemMachines.getMetaTileEntity(stack)) == material;
            });
    }

    private enum StorageUnitElement implements IHatchElement<MTEHubArrayBase<?>> {

        INSTANCE;

        @Override
        public List<Class<? extends IMetaTileEntity>> mteClasses() {
            return Collections.singletonList(MTESteamStorageUnit.class);
        }

        @Override
        public IGTHatchAdder<MTEHubArrayBase<?>> adder() {
            return (hub, tile, texture) -> {
                HubMaterial material = HubMaterial.fromUnit(tile.getMetaTileEntity());
                if (material == null) return false;
                hub.setUnitCount(material, hub.getUnitCount(material) + 1);
                return true;
            };
        }

        @Override
        public long count(MTEHubArrayBase<?> hub) {
            return hub.getTotalUnitCount();
        }

        @Override
        public String getDescriptionLangKey() {
            return "gtsr.structurelib.hub_storage_rule";
        }

        @Override
        public String getDisplayName() {
            return StatCollector.translateToLocal(getDescriptionLangKey());
        }
    }

    /** 存储缓冲词条键（steam_buffer/water_buffer，非前缀可推导故单列钩子）。 */
    protected abstract String bufferLangKey();

    /** 正面流体窗回退流体（steam/WATER）：客户端无存储时渲染用。 */
    protected abstract Fluid familyFallbackFluid();

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(IIconRegister aBlockIconRegister) {
        if (FRAME_UNBOUND_FACING == null) {
            FRAME_UNBOUND_FACING = TextureFactory.builder()
                .addIcon(TextureManager.HUB_FRAME_UNBOUND)
                .extFacing()
                .build();
        }
        super.registerIcons(aBlockIconRegister);
    }

    /**
     * GTNH 2.9.0–2.9.2 共用 ByteBuf 描述包路径（GT .265/.275/.277）。
     * super 保留 Enhanced 基类的 center XYZ float×3、radius int、朝向 byte 前缀；
     * 本类再追加 mSetTier int、显示流体名 UTF8，空串也写长度前缀；读侧顺序必须一致。
     */
    @Override
    public void writeToStream(ByteBuf buf) {
        super.writeToStream(buf);
        buf.writeInt(mSetTier);
        ByteBufUtils.writeUTF8String(buf, displayFluidNameForSync());
    }

    /** 与写侧对称读取；CommonBaseMetaTileEntity.readDescriptionBuffer 在读完后统一刷新纹理。 */
    @Override
    public void readFromStream(ByteBuf buf) {
        super.readFromStream(buf);
        mSetTier = buf.readInt();
        mClientFluidName = ByteBufUtils.readUTF8String(buf);
    }

    protected int tierCasingTextureIndex() {
        HubMaterial material = HubMaterial.fromChannel(mSetTier);
        return material == null ? CASING_INDEX : material.casingTexture();
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity aBaseMetaTileEntity, ForgeDirection side, ForgeDirection facing,
        int colorIndex, boolean active, boolean redstoneLevel) {
        int casingTextureId = tierCasingTextureIndex();
        if (side == facing) {
            // 正面三层：tier 基材 + 内缩流体窗（存储流体，空回退族默认流体）+ 枢纽框架层
            Fluid fluid = FluidRegistry.getFluid(mClientFluidName);
            if (fluid == null) fluid = familyFallbackFluid();
            return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(casingTextureId),
                GTSRFluidWindowTexture.getOrCreate(fluid), FRAME_UNBOUND_FACING };
        }
        return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(casingTextureId) };
    }

    public final String tierDisplayText() {
        HubMaterial material = HubMaterial.fromChannel(mSetTier);
        return material == null ? HubMaterial.BRONZE.localizedName() : material.localizedName();
    }

    /** 族同步器追加钩子（三档单元计数 IntegerSyncer ×3 + 存储量 LongSyncer），顺序=两侧现状顺序。 */
    protected abstract void addFamilySyncers(DynamicPositionedColumn screenElements);

    @Deprecated
    @Override
    protected void drawTexts(DynamicPositionedColumn screenElements, SlotWidget inventorySlot) {
        super.drawTexts(screenElements, inventorySlot);
        screenElements.widget(new TextWidget().setStringSupplier(() -> {
            return EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.hub.terminal_hint")
                + EnumChatFormatting.RESET;
        }));
        screenElements.widget(new TextWidget().setStringSupplier(() -> {
            return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                + EnumChatFormatting.GOLD
                + tierDisplayText()
                + EnumChatFormatting.RESET;
        }))
            .widget(new TextWidget().setStringSupplier(() -> {
                ItemStack chip = getControllerSlot();
                String chipText;
                if (isReinforcedChipStack(chip)) {
                    if (supportsReinforcedChip(mSetTier)) {
                        chipText = EnumChatFormatting.GREEN
                            + StatCollector.translateToLocal("gtsr.gui.chip.reinforced_installed");
                    } else {
                        chipText = EnumChatFormatting.RED
                            + StatCollector.translateToLocal("gtsr.gui.chip.need_higher_tier");
                    }
                } else if (isHubChipStack(chip)) {
                    chipText = EnumChatFormatting.GREEN
                        + StatCollector.translateToLocal("gtsr.gui.chip.singularity_installed");
                } else {
                    chipText = EnumChatFormatting.GRAY + StatCollector.translateToLocal("gtsr.gui.chip.none");
                }
                return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.chip")
                    + " "
                    + chipText
                    + EnumChatFormatting.RESET;
            }))
            .widget(new TextWidget().setStringSupplier(() -> {
                String status = mMaxProgresstime > 0
                    ? EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.gui.status.running")
                    : EnumChatFormatting.GRAY + StatCollector.translateToLocal("gtsr.gui.status.idle");
                return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.status")
                    + " "
                    + status
                    + EnumChatFormatting.RESET;
            }))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW
                        + StatCollector.translateToLocal("gtsr.gui." + guiLangPrefix() + ".storage_units")
                        + " "
                        + EnumChatFormatting.GOLD
                        + getTotalUnitCount()
                        + "/"
                        + (unitsPerStack() * mStackCount)
                        + EnumChatFormatting.RESET))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal(bufferLangKey())
                        + " "
                        + EnumChatFormatting.LIGHT_PURPLE
                        + UnitFormatUtil.format(getStoredFluidAmount())
                        + " L"
                        + EnumChatFormatting.RESET))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW
                        + StatCollector.translateToLocal("gtsr.gui." + guiLangPrefix() + ".total_capacity")
                        + " "
                        + EnumChatFormatting.LIGHT_PURPLE
                        + UnitFormatUtil.format(getTotalCapacity())
                        + " L"
                        + EnumChatFormatting.RESET))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mSetTier, val -> mSetTier = val))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mMaxProgresstime, val -> mMaxProgresstime = val))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mStackCount, val -> mStackCount = val));
        addFamilySyncers(screenElements);
        for (HubMaterial material : HubMaterial.channels()) {
            screenElements.widget(
                new FakeSyncWidget.IntegerSyncer(() -> getUnitCount(material), count -> setUnitCount(material, count)));
        }
    }

    @Override
    public String[] getInfoData() {
        ArrayList<String> info = new ArrayList<>();
        info.add(
            EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip." + guiLangPrefix() + ".type")
                + EnumChatFormatting.RESET);
        if (!mMachine) {
            info.add(EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building"));
            return info.toArray(new String[0]);
        }
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                + EnumChatFormatting.GOLD
                + tierDisplayText()
                + EnumChatFormatting.RESET);
        String statusKey = mMaxProgresstime > 0 ? "gtsr.gui.status.running" : "gtsr.gui.status.idle";
        EnumChatFormatting statusColor = mMaxProgresstime > 0 ? EnumChatFormatting.AQUA : EnumChatFormatting.GRAY;
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.status")
                + " "
                + statusColor
                + StatCollector.translateToLocal(statusKey)
                + EnumChatFormatting.RESET);
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui." + guiLangPrefix() + ".storage_units")
                + " "
                + EnumChatFormatting.GOLD
                + getTotalUnitCount()
                + "/"
                + (unitsPerStack() * mStackCount)
                + EnumChatFormatting.RESET);
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal(bufferLangKey())
                + " "
                + EnumChatFormatting.LIGHT_PURPLE
                + UnitFormatUtil.format(getStoredFluidAmount())
                + " L"
                + EnumChatFormatting.RESET);
        return info.toArray(new String[0]);
    }

    /** tooltip 结构块尺寸（beginStructureBlock 宽/高/深）：蒸汽 9×32×9、蓄水 7×31×7。 */
    protected abstract int[] tooltipStructureDims();

    /** tooltip 族专属结构信息段：蒸汽侧 4 行 casingExactly、蓄水侧 counts 行（历史差异保留）。 */
    protected abstract void addFamilyStructureInfo(MultiblockTooltipBuilder tt);

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        String prefix = "gtsr.tooltip." + guiLangPrefix();
        int[] dims = tooltipStructureDims();
        final MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        tt.addMachineType(StatCollector.translateToLocal(prefix + ".type"))
            .addInfo(StatCollector.translateToLocal(prefix + ".desc"))
            .addInfo(StatCollector.translateToLocal(prefix + ".desc2"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal(prefix + ".desc2_2"))
            .addInfo(EnumChatFormatting.GRAY + StatCollector.translateToLocal(prefix + ".chip_1"))
            .addInfo(EnumChatFormatting.GRAY + StatCollector.translateToLocal(prefix + ".chip_2"))
            .addInfo(
                EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.shared.screwdriver_overflow"))
            .addInfo(
                EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.tooltip.shared.overflow_input_desc"))
            .addInfo(GTSRUtils.getAddedByLine());
        ControllerRevision revision = ControllerRevision.byMeta(getBaseMetaTileEntity().getMetaTileID());
        if (!ControllerTooltips.addReviewedStructure(tt, mName, revision)) {
            tt.beginStructureBlock(dims[0], dims[1], dims[2], false)
                .addController(StatCollector.translateToLocal(prefix + ".ctrl"))
                .addOtherStructurePart(
                    StatCollector.translateToLocal(prefix + ".hub_input"),
                    StatCollector.translateToLocal("gtsr.tooltip.shared.any_casing"),
                    1)
                .addOtherStructurePart(
                    StatCollector.translateToLocal(prefix + ".hub_output"),
                    StatCollector.translateToLocal("gtsr.tooltip.shared.any_casing"),
                    1)
                .addOtherStructurePart(
                    StatCollector.translateToLocal(prefix + ".storage"),
                    StatCollector.translateToLocal(prefix + ".storage"),
                    2)
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.hub_array.material_levels"));
            addFamilyStructureInfo(tt);
            tt.addStructureHint(prefix + ".height")
                .addStructureHint("gtsr.tooltip.shared.no_maintenance")
                .addStructureHint(prefix + ".hint_tier1")
                .addStructureHint(prefix + ".hint_tier2")
                .addStructureHint(prefix + ".hint_tier4")
                .addStructureHint(prefix + ".hint_tier5")
                .addStructureHint(prefix + ".hint_tier6")
                .addStructureHint(prefix + ".hint_tier3")
                .addStructureHint("gtsr.tooltip.shared.hub_singularity_cost")
                .addStructureHint("gtsr.tooltip.shared.overflow_input_screwdriver")
                .addStructureHint(prefix + ".hint_status");
        }
        return tt.toolTipFinisher();
    }

    // 结构探偏移钩子（探高模板参数化）：蒸汽 4/0/1、蓄水 3/0/0。
    protected abstract int horizontalOffset();

    protected abstract int verticalOffset();

    protected abstract int depthOffset();

    /** 校验前置：把当前挂接的族 hatch 控制器引用置空（重建期间 hatch 回退独立运行）。 */
    protected abstract void detachHatchControllers();

    /** 族结构状态复位（计数/族 tier/列表清空）；公共 tier 与堆叠字段由模板先复位。 */
    protected abstract void resetFamilyStructureState();

    /** 事务性探层快照：保存可选堆叠层校验前可被修改的族状态（如外壳计数、族 tier、仓列表长度）。 */
    protected Object snapshotFamilyStructureState() {
        return null;
    }

    /** 事务性探层回滚：仅撤销失败堆叠层新增的族仓引用与计数/tier 变更。 */
    protected void restoreFamilyStructureState(Object snapshot) {}

    /** CAP 件校验钩子：蒸汽侧校验顶盖件（垂直偏移 -1），蓄水侧无 CAP（默认通过）。 */
    protected boolean checkCapPiece(List<StructureError> errors) {
        return true;
    }

    /** 全部族 tier 字段已探得（>0）：蒸汽含 Gear 四轴、蓄水三轴。 */
    protected abstract boolean areTiersComplete();

    /** 族 tier 字段互等：轴数两侧不同（蒸汽含 GearTier），差异显式化于各自覆写。 */
    protected abstract boolean areTiersConsistent();

    private boolean checkUnitRules(List<StructureError> errors) {
        int matching = getMatchingUnitCount();
        return require(matching > 0 && matching == getTotalUnitCount(), errors);
    }

    /** 结构成形后给族 hatch 换装当前 tier 外壳。 */
    protected abstract void updateHatchTextures(int tierCasingIndex);

    /** Counts only mechanical casing at hatch/storage replacement positions. */
    protected abstract int getMechanicalCasingCount();

    protected abstract int getMechanicalCasingSlots();

    private void resetCommonStructureState() {
        mSetTier = -1;
        mCasingTier = -1;
        mPipeTier = -1;
        mFrameTier = -1;
        mStackCount = 0;
        Arrays.fill(unitCounts, 0);
        mCachedBaseUnitCapacity = -1L;
    }

    private boolean probeStackLayers(List<StructureError> errors) {
        for (int i = 0; i < 30; i++) {
            int bOffset = 1 + i;
            int prevCasingTier = mCasingTier;
            int prevPipeTier = mPipeTier;
            int prevFrameTier = mFrameTier;
            int prevInputHatches = mInputHatches.size();
            int prevOutputHatches = mOutputHatches.size();
            System.arraycopy(unitCounts, 0, mUnitCountsScratch, 0, unitCounts.length);
            Object familySnapshot = snapshotFamilyStructureState();

            if (!checkPiece(STRUCTURE_PIECE_STACK, horizontalOffset(), bOffset, depthOffset(), null)) {
                if (mInputHatches.size() != prevInputHatches || mOutputHatches.size() != prevOutputHatches) {
                    return recheckAcceptedLayers(mStackCount, errors);
                }
                mCasingTier = prevCasingTier;
                mPipeTier = prevPipeTier;
                mFrameTier = prevFrameTier;
                System.arraycopy(mUnitCountsScratch, 0, unitCounts, 0, unitCounts.length);
                restoreFamilyStructureState(familySnapshot);
                mCachedBaseUnitCapacity = -1L;
                return true;
            }
            mStackCount++;
        }
        return true;
    }

    private boolean recheckAcceptedLayers(int acceptedLayers, List<StructureError> errors) {
        // A failed optional layer may already have registered hatches, units and tier state.
        detachHatchControllers();
        clearHatches();
        resetCommonStructureState();
        resetFamilyStructureState();
        if (!checkPiece(STRUCTURE_PIECE_BASE, horizontalOffset(), verticalOffset(), depthOffset(), errors))
            return false;
        for (int i = 0; i < acceptedLayers; i++) {
            if (!checkPiece(STRUCTURE_PIECE_STACK, horizontalOffset(), 1 + i, depthOffset(), errors)) return false;
            mStackCount++;
        }
        return true;
    }

    protected final void constructReviewed(ReviewedStructure<?> reviewed, ItemStack trigger, boolean hintsOnly,
        int height) {
        String piece = reviewed.piece(height);
        Offsets offsets = reviewed.offsets(piece);
        buildPiece(piece, trigger, hintsOnly, offsets.a(), offsets.b(), offsets.c());
    }

    protected final int survivalConstructReviewed(ReviewedStructure<?> reviewed, ItemStack trigger, int height,
        int budget, ISurvivalBuildEnvironment env) {
        String piece = reviewed.piece(height);
        Offsets offsets = reviewed.offsets(piece);
        return survivalBuildPiece(piece, trigger, offsets.a(), offsets.b(), offsets.c(), budget, env, false, true);
    }

    protected final int reviewedMaterialGrade() {
        HubMaterial material = HubMaterial.fromChannel(mCasingTier);
        return material == null ? -1 : material.constructionLevel();
    }

    /** These parts are checked as tier-dependent decorations instead of native symbols on reviewed hubs. */
    protected void recordReviewedMaterial() {
        mPipeTier = mCasingTier;
        mFrameTier = mCasingTier;
    }

    private boolean checkReviewedStructure(ReviewedStructure<?> reviewed, List<StructureError> errors) {
        ReviewedStructure.Detection detected = reviewed.detectLength(getBaseMetaTileEntity(), getExtendedFacing());
        if (detected.length() == 0 && detected.unloaded()) {
            GtsrStructureRecovery.markUnknown(this);
            errors.add(StructureErrorRegistry.BLOCK_NOT_LOADED);
            return false;
        }
        String piece = reviewed.piece(Math.max(1, detected.length()));
        Offsets offsets = reviewed.offsets(piece);
        if (!checkPiece(piece, offsets.a(), offsets.b(), offsets.c(), errors)) return false;
        if (!require(detected.length() > 0, errors)) return false;
        recordReviewedMaterial();
        mStackCount = detected.length();
        return true;
    }

    private void issueTileUpdateIfStructureChanged(boolean prevFormed, int prevSetTier, int prevStackCount,
        int prevTotalUnits, boolean newFormed) {
        if (HubArrayOptSupport.shouldIssueStructureUpdate(
            mHasCompletedStructureCheck,
            prevFormed,
            newFormed,
            prevSetTier,
            mSetTier,
            prevStackCount,
            mStackCount,
            prevTotalUnits,
            getTotalUnitCount())) {
            mHasCompletedStructureCheck = true;
            IGregTechTileEntity base = getBaseMetaTileEntity();
            if (base != null) {
                base.issueTileUpdate();
            }
        }
    }

    /**
     * checkMachine 骨架（reset→BASE→探高→CAP→tier 一致→三段互斥→贴图→diff-gated issueTileUpdate）：
     * 失败分支的复位动作时序逐字保留；piece 序列与 tier 字段集差异经钩子参数化
     * （蒸汽有 CAP+Gear，蓄水无——O2-A04 施工图 4.1 迁移表末行落地）。
     */
    @Override
    public void checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack, List<StructureError> errors) {
        final boolean prevFormed = mMachine;
        final int prevSetTier = mSetTier;
        final int prevStackCount = mStackCount;
        final int prevTotalUnits = getTotalUnitCount();

        detachHatchControllers();
        resetCommonStructureState();
        resetFamilyStructureState();

        int requiredCasings;
        if (getStructureDefinition() instanceof ReviewedStructure<?>reviewed) {
            if (!checkReviewedStructure(reviewed, errors)) {
                issueTileUpdateIfStructureChanged(prevFormed, prevSetTier, prevStackCount, prevTotalUnits, false);
                return;
            }
            requiredCasings = minimumCasings(reviewed, reviewed.piece(mStackCount), 0);
        } else {
            if (!checkPiece(STRUCTURE_PIECE_BASE, horizontalOffset(), verticalOffset(), depthOffset(), errors)
                || !probeStackLayers(errors)
                || !require(mStackCount > 0, errors)
                || !checkCapPiece(errors)) {
                issueTileUpdateIfStructureChanged(prevFormed, prevSetTier, prevStackCount, prevTotalUnits, false);
                return;
            }
            requiredCasings = minimumCasings(getMechanicalCasingSlots());
        }

        if (!require(getMechanicalCasingCount() >= requiredCasings, errors)) {
            issueTileUpdateIfStructureChanged(prevFormed, prevSetTier, prevStackCount, prevTotalUnits, false);
            return;
        }

        if (!require(areTiersComplete(), errors)) {
            issueTileUpdateIfStructureChanged(prevFormed, prevSetTier, prevStackCount, prevTotalUnits, false);
            return;
        }
        if (!require(areTiersConsistent(), errors)) {
            issueTileUpdateIfStructureChanged(prevFormed, prevSetTier, prevStackCount, prevTotalUnits, false);
            return;
        }
        mSetTier = mCasingTier;

        if (!checkUnitRules(errors)) {
            issueTileUpdateIfStructureChanged(prevFormed, prevSetTier, prevStackCount, prevTotalUnits, false);
            return;
        }

        getCachedBaseUnitCapacity();
        updateHatchTextures(tierCasingTextureIndex());

        issueTileUpdateIfStructureChanged(
            prevFormed,
            prevSetTier,
            prevStackCount,
            prevTotalUnits,
            errors == null || errors.isEmpty());
    }

    // endregion
}
