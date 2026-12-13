// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.base;

import static net.minecraft.util.StatCollector.translateToLocal;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizons.modularui.api.screen.ModularWindow;
import com.gtnewhorizons.modularui.api.screen.UIBuildContext;
import com.gtnewhorizons.modularui.common.widget.SlotWidget;
import com.gtnewhorizons.modularui.common.widget.TextWidget;
import com.miaokatze.gtsr.common.util.HubBindingUtil;
import com.miaokatze.gtsr.common.util.HubTeleportUtil;

import cpw.mods.fml.common.network.ByteBufUtils;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.HarvestTool;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.modularui.IAddUIWidgets;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.render.TextureFactory;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTUtility;
import io.netty.buffer.ByteBuf;

public abstract class MTERemoteWorkerNode extends MetaTileEntity implements IAddUIWidgets {

    private static Item sMiningPipeItem = null;
    private ItemStack mPendingMiningPipe;

    protected static Item getMiningPipeItem() {
        if (sMiningPipeItem == null) {
            ItemStack pipe = GTModHandler.getIC2Item("miningPipe", 0);
            if (pipe != null) {
                sMiningPipeItem = pipe.getItem();
            }
        }
        return sMiningPipeItem;
    }

    protected static boolean isMiningPipe(ItemStack aStack) {
        if (aStack == null) return false;
        Item pipeItem = getMiningPipeItem();
        return pipeItem != null && aStack.getItem() == pipeItem;
    }

    protected int mHubX = 0;
    protected int mHubY = 0;
    protected int mHubZ = 0;
    protected int mHubDim = 0;
    protected String mHubType = "";
    protected boolean mIsOutputMode = true;
    protected boolean mRegistered = false;
    // 是否已绑定到枢纽（独立于 mHubDim，避免主世界 dim=0 被误判为未绑定）
    protected boolean mBound = false;
    protected long mNextRegistrationTick = 0L;

    // 节点自定义名：按原版物品 display.Name NBT 结构对称存储（saveNBTData/setItemNBT/loadNBTData 三处），
    // 使铁砧改名、物品显示名、破坏保留与机器读取走同一标签，天然互通；空串表示未自定义（UI 回退默认类型名）
    protected String mCustomName = "";

    public String getCustomName() {
        return mCustomName == null ? "" : mCustomName;
    }

    public void setCustomName(String name) {
        this.mCustomName = name == null ? "" : name;
    }

    public static String sanitizeCustomName(String name) {
        return WorkerNodeName.clean(name);
    }

    /**
     * 本地化名称：有自定义名时优先显示自定义名，否则回退父类默认名。
     * 客户端自定义名由本类 writeToStream/readFromStream 随 GT 描述包同步。
     */
    @Override
    public String getLocalName() {
        return getCustomName().isEmpty() ? super.getLocalName() : getCustomName();
    }

    protected boolean mIsWorking = false;
    protected int mWorkProgress = 0;
    protected static final int WORK_CYCLE = 20;
    private static final int CHUNK_REQUEST_RETRY_DELAY = 20;
    private static final int HUB_CHUNK_REFRESH_INTERVAL = 100;

    // 区块加载申请标志：运行态即可，不写 NBT——世界重载后 Forge ticket 失效，
    // 标志随 MetaTileEntity 重建自然复位为 false，首个 postTick 会重新申请
    // （参照 GT5U MTEDrillerBase 的 mWorkChunkNeedsReload 模式）
    protected boolean mSelfChunkRequested = false;
    protected boolean mWorkChunksRequested = false;
    private int mSelfChunkRequestRetryTicks = 0;
    private int mWorkChunkRequestRetryTicks = 0;
    private int mHubChunkRefreshTicks = 0;
    private int mHubChunkRetryDelay = 0;
    private int mRegistrationBackoffDelay = 0;
    private final WorkerChunkCadence mChunkCadence = new WorkerChunkCadence();
    private IGregTechTileEntity mCachedHubBase;
    private IHubArray mCachedHub;

    /**
     * Pure-Java steady-state cadence and transition helper for {@link #updateChunkLoading}.
     * Gates redundant per-tick ticket verification to a 20-tick cadence once self-chunk is active,
     * while reacting immediately to binding, chunkloader-enable, or work-permission transitions.
     */
    public static final class WorkerChunkCadence {

        public static final int SELF_VERIFY_INTERVAL = 20;

        private boolean hasActiveTicket = false;
        private int selfVerifyTicks = 0;

        public boolean needsReleaseWhenInactive(boolean selfChunkRequested, boolean workChunksRequested) {
            return hasActiveTicket || selfChunkRequested || workChunksRequested;
        }

        public void onReleasedAll() {
            hasActiveTicket = false;
            selfVerifyTicks = 0;
        }

        public void onTicketAcquired() {
            hasActiveTicket = true;
            selfVerifyTicks = SELF_VERIFY_INTERVAL - 1;
        }

        /**
         * Returns true when {@code RemoteWorkerChunkTickets.hasSelf} should be queried this tick:
         * immediately if {@code selfChunkRequested} is false, or once every {@value #SELF_VERIFY_INTERVAL} ticks
         * while in steady state.
         */
        public boolean shouldVerifySelfTicket(boolean selfChunkRequested) {
            if (!selfChunkRequested) {
                selfVerifyTicks = 0;
                return true;
            }
            if (selfVerifyTicks > 0) {
                selfVerifyTicks--;
                return false;
            }
            selfVerifyTicks = SELF_VERIFY_INTERVAL - 1;
            return true;
        }

        public void onSelfVerified(boolean present) {
            if (present) {
                hasActiveTicket = true;
            } else {
                selfVerifyTicks = 0;
            }
        }

        public boolean hasActiveTicket() {
            return hasActiveTicket;
        }
    }

    public MTERemoteWorkerNode(int aID, String aName, String aNameRegional, int aInvSlotCount) {
        super(aID, aName, aNameRegional, aInvSlotCount);
    }

    public MTERemoteWorkerNode(String aName, int aInvSlotCount) {
        super(aName, aInvSlotCount);
    }

    public abstract void doWork(IGregTechTileEntity aBaseMetaTileEntity);

    public abstract String getNodeType();

    public int getDrillTier() {
        return 0;
    }

    /**
     * Returns true if this node is actively working and should consume steam from the hub.
     * Drilling nodes always consume; miner nodes only consume when actively working.
     */
    public boolean isActivelyWorking() {
        return true;
    }

    @Override
    public boolean isFacingValid(ForgeDirection facing) {
        return facing != ForgeDirection.UP && facing != ForgeDirection.DOWN && facing != ForgeDirection.UNKNOWN;
    }

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        savePendingMiningPipe(aNBT);
        if (isBound()) {
            aNBT.setTag(
                "gtsr.hubPos",
                HubBindingUtil.createHubPosTag(mHubX, mHubY, mHubZ, mHubDim, mHubType, mIsOutputMode));
        }
        aNBT.setBoolean("mIsWorking", mIsWorking);
        aNBT.setInteger("mWorkProgress", mWorkProgress);
        // 自定义名：按原版物品 display.Name 结构写入（aNBT → display(compound) → Name(string)），三处对称
        if (!getCustomName().isEmpty()) {
            NBTTagCompound displayTag = new NBTTagCompound();
            displayTag.setString("Name", getCustomName());
            aNBT.setTag("display", displayTag);
        }
    }

    /**
     * 机器被破坏时，由 BaseMetaTileEntity.getDrops() 调用，用于把绑定数据写入掉落物的 NBT。
     * 默认实现（CommonMetaTileEntity.setItemNBT）为空，必须覆写才能让破坏后的物品保留 gtsr.hubPos 等绑定信息。
     * 字段语义与 saveNBTData 完全一致（output 无反转）。
     */
    @Override
    public void setItemNBT(NBTTagCompound aNBT) {
        super.setItemNBT(aNBT);
        savePendingMiningPipe(aNBT);
        if (isBound()) {
            // 与 saveNBTData 一致：output 直接存储 mIsOutputMode，无反转
            aNBT.setTag(
                "gtsr.hubPos",
                HubBindingUtil.createHubPosTag(mHubX, mHubY, mHubZ, mHubDim, mHubType, mIsOutputMode));
        }
        // 保留奇点消耗标记，避免玩家通过破坏→重新放置来重复利用蒸汽纠缠奇点
        aNBT.setBoolean("gtsr.singularity_consumed", true);
        // 自定义名写入掉落物（原版 display.Name 结构）：物品栏直接显示自定义名，
        // 铁砧改名走的也是同一标签，重新放置后 loadNBTData 读回，破坏保留天然成立
        if (!getCustomName().isEmpty()) {
            NBTTagCompound displayTag = new NBTTagCompound();
            displayTag.setString("Name", getCustomName());
            aNBT.setTag("display", displayTag);
        }
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        mPendingMiningPipe = ItemStack.loadItemStackFromNBT(aNBT.getCompoundTag("gtsr.pendingMiningPipe"));
        mHubChunkRefreshTicks = 0;
        mHubChunkRetryDelay = 0;
        mRegistrationBackoffDelay = 0;
        mCachedHubBase = null;
        mCachedHub = null;
        mChunkCadence.onReleasedAll();
        if (aNBT.hasKey("gtsr.hubPos")) {
            NBTTagCompound hubTag = aNBT.getCompoundTag("gtsr.hubPos");
            mHubX = hubTag.getInteger("x");
            mHubY = hubTag.getInteger("y");
            mHubZ = hubTag.getInteger("z");
            mHubDim = hubTag.getInteger("dim");
            mHubType = hubTag.getString("type");
            mIsOutputMode = hubTag.hasKey("output") && hubTag.getBoolean("output");
            // 已从 NBT 读取到绑定信息，标记为已绑定
            mBound = true;
        } else {
            mHubX = 0;
            mHubY = 0;
            mHubZ = 0;
            mHubDim = 0;
            mHubType = "";
            mIsOutputMode = true;
            mRegistered = false;
            // 无绑定信息，标记为未绑定
            mBound = false;
        }
        mIsWorking = aNBT.getBoolean("mIsWorking");
        mWorkProgress = aNBT.getInteger("mWorkProgress");
        // 读取自定义名（null 防御：旧节点无 display 标签时回退空串）。
        // 物品被铁砧改名后放置，机器 NBT 经此路径自然获得该名字
        if (aNBT.hasKey("display")) {
            NBTTagCompound displayTag = aNBT.getCompoundTag("display");
            mCustomName = displayTag.hasKey("Name") ? displayTag.getString("Name") : "";
        } else {
            mCustomName = "";
        }
    }

    // ===== GTNH 2.9.0–2.9.2 客户端描述包同步（GT .265/.275/.277）=====
    // CommonBaseMetaTileEntity 先写基座数据，再调用本方法；S35 的 NBT "X" 承载 ByteBuf 字节。
    // 读侧调用 readFromStream 后由基座 issueTextureUpdate；这里保留 super 前缀并对称追加字段。
    // 自定义名使用 bool 哨兵 + UTF8；false 明确清空客户端旧名。
    @Override
    public void writeToStream(ByteBuf buf) {
        super.writeToStream(buf);
        boolean hasName = !getCustomName().isEmpty();
        buf.writeBoolean(hasName);
        if (hasName) ByteBufUtils.writeUTF8String(buf, getCustomName());
    }

    @Override
    public void readFromStream(ByteBuf buf) {
        super.readFromStream(buf);
        mCustomName = buf.readBoolean() ? ByteBufUtils.readUTF8String(buf) : "";
    }

    @Override
    public void addAdditionalTooltipInformation(ItemStack stack, List<String> tooltip) {
        super.addAdditionalTooltipInformation(stack, tooltip);
        addWorkerPageInformation(stack, tooltip);
    }

    /** The authored page may replace these lines; GT keeps its own tank/upgrade details. */
    public void addWorkerPageInformation(ItemStack stack, List<String> tooltip) {
        if (stack != null && stack.hasTagCompound()
            && stack.getTagCompound()
                .hasKey("gtsr.hubPos")) {
            NBTTagCompound hubTag = stack.getTagCompound()
                .getCompoundTag("gtsr.hubPos");
            int hubX = hubTag.getInteger("x");
            int hubY = hubTag.getInteger("y");
            int hubZ = hubTag.getInteger("z");
            String hubType = hubTag.getString("type");
            tooltip.add(
                EnumChatFormatting.GREEN + translateToLocal(
                    "gtsr.binding.bound_to") + " " + hubType + " @ " + hubX + ", " + hubY + ", " + hubZ);
        } else {
            tooltip.add(EnumChatFormatting.YELLOW + translateToLocal("gtsr.tooltip.shared.node_unbound"));
        }
    }

    protected boolean isBound() {
        // 用 mBound 判断绑定状态，避免主世界 dim=0 被误判为未绑定
        return mBound;
    }

    public boolean isBoundToHubAt(int x, int y, int z, int dim) {
        return mBound && mHubX == x && mHubY == y && mHubZ == z && mHubDim == dim;
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        super.onPostTick(aBaseMetaTileEntity, aTick);
        if (!aBaseMetaTileEntity.isServerSide()) return;

        if (!mRegistered && isBound() && aTick >= mNextRegistrationTick) {
            mRegistered = registerWithHub(aBaseMetaTileEntity);
            if (!mRegistered) {
                mRegistrationBackoffDelay = MTEFilteredCacheNode.RegistrationBackoff
                    .nextFailureDelay(mRegistrationBackoffDelay);
                mNextRegistrationTick = aTick + mRegistrationBackoffDelay;
            } else {
                mRegistrationBackoffDelay = 0;
            }
        }

        updateChunkLoading(aBaseMetaTileEntity);

        if (aBaseMetaTileEntity.isActive() != mIsWorking) {
            aBaseMetaTileEntity.setActive(mIsWorking);
        }
        mIsWorking = false;
    }

    @Override
    public void onRemoval() {
        // 节点被移除时释放全部区块加载 ticket，避免残留强制加载
        mCachedHubBase = null;
        mCachedHub = null;
        releaseAllChunks();
        super.onRemoval();
    }

    @Override
    public void onUnload() {
        mCachedHubBase = null;
        mCachedHub = null;
        releaseAllChunks();
        super.onUnload();
    }

    /**
     * 区块加载维护（服务端每 tick 调用）：已绑定的节点始终加载自身所在区块，
     * 保证枢纽终端可以跨维度解析；允许工作时再额外申请工作范围区块，
     * 停止工作时仅释放工作范围区块、保留自身区块加载。
     * 注意：子类若覆写 onPostTick 且不调用 super.onPostTick，需自行调用本方法。
     */
    protected void updateChunkLoading(IGregTechTileEntity aBaseMetaTileEntity) {
        if (!GTValues.enableChunkloaders) {
            if (mChunkCadence.needsReleaseWhenInactive(mSelfChunkRequested, mWorkChunksRequested)) {
                releaseAllChunks();
            }
            return;
        }
        if (mSelfChunkRequestRetryTicks > 0) {
            mSelfChunkRequestRetryTicks--;
        }
        if (mWorkChunkRequestRetryTicks > 0) {
            mWorkChunkRequestRetryTicks--;
        }

        if (isBound()) {
            // A hub drives the node. Keep both ends of the control chain alive, resolving only
            // existing loaded worlds/chunks; verify self ticket on a 20-tick cadence once steady.
            if (mChunkCadence.shouldVerifySelfTicket(mSelfChunkRequested)) {
                mSelfChunkRequested = RemoteWorkerChunkTickets.hasSelf((TileEntity) aBaseMetaTileEntity);
                mChunkCadence.onSelfVerified(mSelfChunkRequested);
            }
            if (!mSelfChunkRequested && mSelfChunkRequestRetryTicks == 0) {
                requestSelfChunk();
            }
            if (mSelfChunkRequested && mHubChunkRefreshTicks-- <= 0) {
                World hubWorld = DimensionManager.getWorld(mHubDim);
                // Only normal node ticks may reopen the bound controller chunk in an existing
                // world. Never initialize a dimension from serialized binding or a Forge callback.
                HubTeleportUtil.ensureAutomationChunkLoaded(hubWorld, mHubX, mHubZ);
                TileEntity hub = hubWorld != null && hubWorld.blockExists(mHubX, mHubY, mHubZ)
                    ? hubWorld.getTileEntity(mHubX, mHubY, mHubZ)
                    : null;
                if (!(hub instanceof IGregTechTileEntity gt) || !(gt.getMetaTileEntity() instanceof IHubArray)) {
                    hub = null;
                    mCachedHubBase = null;
                    mCachedHub = null;
                } else {
                    mCachedHubBase = gt;
                    mCachedHub = (IHubArray) gt.getMetaTileEntity();
                }
                RemoteWorkerChunkTickets.bindHub((TileEntity) aBaseMetaTileEntity, hub);
                if (hub != null) {
                    mHubChunkRetryDelay = 0;
                    mHubChunkRefreshTicks = HUB_CHUNK_REFRESH_INTERVAL;
                } else {
                    mHubChunkRetryDelay = MTEFilteredCacheNode.RegistrationBackoff
                        .nextFailureDelay(mHubChunkRetryDelay);
                    mHubChunkRefreshTicks = mHubChunkRetryDelay;
                }
            }
            // 允许工作时再额外加载工作范围区块
            if (aBaseMetaTileEntity.isAllowedToWork()) {
                if (!mWorkChunksRequested && mWorkChunkRequestRetryTicks == 0) {
                    requestWorkChunks();
                }
            } else if (mWorkChunksRequested) {
                // 停止工作时仅释放工作范围区块，保留自身区块加载
                releaseWorkChunks();
            }
        } else if (mChunkCadence.needsReleaseWhenInactive(mSelfChunkRequested, mWorkChunksRequested)) {
            // 完全解绑或移除时释放全部 ticket（仅在持有 ticket 时执行，稳态零开销）
            releaseAllChunks();
        }
    }

    /**
     * 申请加载节点自身所在区块。
     * 绑定节点始终加载自身区块，以保证枢纽终端可以跨维度解析并操控该节点。
     * 仅在 requestChunkLoad 真正成功后才设置标志；申请失败（如 ticket 达到上限）时设置短暂退避，
     * 避免每 tick 重复请求，同时保留后续重试机会。
     */
    protected void requestSelfChunk() {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        if (base == null) return;
        ChunkCoordIntPair selfChunk = new ChunkCoordIntPair(base.getXCoord() >> 4, base.getZCoord() >> 4);
        if (RemoteWorkerChunkTickets.ensure((TileEntity) base, java.util.Collections.singletonList(selfChunk))) {
            mSelfChunkRequested = true;
            mSelfChunkRequestRetryTicks = 0;
            mChunkCadence.onTicketAcquired();
        } else {
            mSelfChunkRequestRetryTicks = CHUNK_REQUEST_RETRY_DELAY;
        }
    }

    /**
     * 申请加载当前工作范围覆盖的全部区块，具体范围由 collectWorkChunks 钩子收集。
     * 任一 chunk 申请失败都会让 mWorkChunksRequested 保持 false，并在短暂退避后重试。
     */
    protected void requestWorkChunks() {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        if (base == null) return;
        List<ChunkCoordIntPair> chunks = new ArrayList<>();
        collectWorkChunks(chunks);
        boolean allLoaded = RemoteWorkerChunkTickets.ensure((TileEntity) base, chunks);
        if (allLoaded) {
            mWorkChunksRequested = true;
            mWorkChunkRequestRetryTicks = 0;
            mChunkCadence.onTicketAcquired();
        } else {
            mWorkChunkRequestRetryTicks = CHUNK_REQUEST_RETRY_DELAY;
        }
    }

    /**
     * 仅释放工作范围覆盖的区块，但保留节点自身所在区块的加载。
     * 用于节点被主动停止（isAllowedToWork=false）时，仍让终端可以跨维度解析并操控该节点。
     */
    protected void releaseWorkChunks() {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        if (base == null) {
            mWorkChunksRequested = false;
            return;
        }
        TileEntity te = (TileEntity) base;
        RemoteWorkerChunkTickets
            .ensure(te, java.util.Collections.singletonList(new ChunkCoordIntPair(te.xCoord >> 4, te.zCoord >> 4)));
        mWorkChunksRequested = false;
        mWorkChunkRequestRetryTicks = 0;
    }

    /**
     * 收集当前工作范围覆盖的区块坐标。默认实现：以节点所在区块为中心、
     * getWorkChunkRadius() 为半径的正方形区域。
     * 工作范围不符合「中心+半径」模型的子类（如钻井节点从所在区块向正方向 range×range）
     * 应覆写本方法而非 getWorkChunkRadius()。
     */
    protected void collectWorkChunks(List<ChunkCoordIntPair> out) {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        int centerChunkX = te.getXCoord() >> 4;
        int centerChunkZ = te.getZCoord() >> 4;
        int chunkRadius = getWorkChunkRadius();
        for (int x = centerChunkX - chunkRadius; x <= centerChunkX + chunkRadius; x++) {
            for (int z = centerChunkZ - chunkRadius; z <= centerChunkZ + chunkRadius; z++) {
                out.add(new ChunkCoordIntPair(x, z));
            }
        }
    }

    /**
     * 当前工作范围对应的 chunk 半径（以节点所在区块为中心）。基类默认 0（仅自身区块），
     * 子类按各自等级对应的工作范围覆写。
     */
    protected int getWorkChunkRadius() {
        return 0;
    }

    /**
     * 释放本节点持有的全部区块加载 ticket，并复位申请标志，
     * 使下一 tick 的 updateChunkLoading 可按需重新申请。
     * public：枢纽快捷回收节点时需跨包调用（hub 在 machine 包，本类在 machine.base 包）。
     */
    public void releaseAllChunks() {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        if (base != null) {
            RemoteWorkerChunkTickets.release((TileEntity) base);
        }
        mSelfChunkRequested = false;
        mWorkChunksRequested = false;
        mSelfChunkRequestRetryTicks = 0;
        mWorkChunkRequestRetryTicks = 0;
        mHubChunkRefreshTicks = 0;
        mHubChunkRetryDelay = 0;
        mChunkCadence.onReleasedAll();
    }

    /**
     * 节点是否已完全停止（允许快捷回收的判定条件）。
     * 基类默认实现：不再允许工作即视为完全停止；
     * 有采矿管道的子类应覆写本方法，追加「管道全部收回」条件。
     */
    public boolean isFullyRetracted() {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        return base == null || !base.isAllowedToWork();
    }

    /**
     * 节点当前是否允许快捷回收（枢纽状态 UI 回收按钮的判定条件，放宽自 isFullyRetracted）：
     * 「停止（不允许工作）或待机（未在实际工作）」即可回收，不再要求管道全部收回——
     * 未收回的管道由回收流程调用 clearDeployedPipesAndReturnCount 立即清除并折算返还。
     */
    public boolean isRecyclableNow() {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        return (base == null || !base.isAllowedToWork()) || !isActivelyWorking();
    }

    /**
     * 立即清除本节点在世界中已部署的采矿管道方块，返回清除的段数
     * （由枢纽回收流程按段数折算为 IC2 miningPipe 物品返还玩家）。
     * 默认实现：无世界管道的节点返回 0；有管道的子类（采矿/钻井节点）覆写本方法。
     */
    public int clearDeployedPipesAndReturnCount() {
        return 0;
    }

    /**
     * 尝试升级节点（消耗玩家背包物品）。基类默认不支持升级，返回 false；
     * 支持升级的子类覆写本方法实现具体升级逻辑。
     */
    public boolean tryUpgrade(EntityPlayer player) {
        return false;
    }

    /**
     * 取出节点背包中全部采矿管道（枢纽快捷回收用），取出后对应槽位清空。
     * 返回的列表可能为空，但不会为 null。
     */
    public List<ItemStack> drainStoredMiningPipes() {
        List<ItemStack> pipes = new ArrayList<>();
        for (int i = 0; i < mInventory.length; i++) {
            ItemStack stack = mInventory[i];
            if (isMiningPipe(stack) && stack.stackSize > 0) {
                pipes.add(stack.copy());
                mInventory[i] = null;
            }
        }
        return pipes;
    }

    /**
     * 等级变化钩子（升级成功后调用）：释放旧范围 ticket 并复位标志，
     * 下一 tick 的 updateChunkLoading 会按新范围重新申请工作区块。
     */
    public void onTierChanged() {
        releaseAllChunks();
    }

    @Override
    public String[] getInfoData() {
        return new String[0];
    }

    protected boolean registerWithHub(IGregTechTileEntity aBaseMetaTileEntity) {
        World world = DimensionManager.getWorld(mHubDim);
        if (world == null || !world.blockExists(mHubX, mHubY, mHubZ)) return false;

        TileEntity te = world.getTileEntity(mHubX, mHubY, mHubZ);
        if (!(te instanceof IGregTechTileEntity gte)) return false;

        if (!(gte.getMetaTileEntity() instanceof IHubArray hub)) return false;

        // O2-B02 接口化：钻井枢纽的「成形且允许运作」门收进 IHubArray.isReadyForRemoteRegistration
        if (!hub.isReadyForRemoteRegistration()) return false;

        if (!hub.acceptsNodeType(mHubType)) return false;

        hub.registerCacheNode(
            aBaseMetaTileEntity.getXCoord(),
            aBaseMetaTileEntity.getYCoord(),
            aBaseMetaTileEntity.getZCoord(),
            aBaseMetaTileEntity.getWorld().provider.dimensionId,
            mIsOutputMode);
        mCachedHubBase = gte;
        mCachedHub = hub;
        return true;
    }

    protected IHubArray getBoundHub() {
        if (!isBound()) {
            mCachedHubBase = null;
            mCachedHub = null;
            return null;
        }
        if (mCachedHub != null && mCachedHubBase != null
            && !mCachedHubBase.isDead()
            && mCachedHubBase.getMetaTileEntity() == mCachedHub
            && mCachedHubBase.getXCoord() == mHubX
            && mCachedHubBase.getYCoord() == mHubY
            && mCachedHubBase.getZCoord() == mHubZ) {
            World cachedWorld = mCachedHubBase.getWorld();
            if (cachedWorld != null && cachedWorld.provider != null && cachedWorld.provider.dimensionId == mHubDim) {
                return mCachedHub;
            }
        }
        mCachedHubBase = null;
        mCachedHub = null;
        World world = DimensionManager.getWorld(mHubDim);
        if (world == null || !world.blockExists(mHubX, mHubY, mHubZ)) return null;

        TileEntity te = world.getTileEntity(mHubX, mHubY, mHubZ);
        if (!(te instanceof IGregTechTileEntity gte)) return null;

        if (gte.getMetaTileEntity() instanceof IHubArray hub) {
            mCachedHubBase = gte;
            mCachedHub = hub;
            return hub;
        }
        return null;
    }

    @Override
    public boolean onRightclick(IGregTechTileEntity aBaseMetaTileEntity, EntityPlayer aPlayer, ForgeDirection side,
        float aX, float aY, float aZ) {
        if (aBaseMetaTileEntity.isServerSide()) {
            Object previousContainer = aPlayer.openContainer;
            openGui(aPlayer);
            com.miaokatze.gtsr.common.terminal.MachineTerminalHistory
                .recordOpened(aPlayer, aBaseMetaTileEntity, previousContainer);
        }
        return true;
    }

    @Override
    protected boolean useMui2() {
        return com.miaokatze.gtsr.common.gui.mui2.Mui2TerminalRoutes.remoteWorkerNodes;
    }

    @Override
    public com.cleanroommc.modularui.screen.ModularPanel buildUI(com.cleanroommc.modularui.factory.PosGuiData data,
        com.cleanroommc.modularui.value.sync.PanelSyncManager syncManager,
        com.cleanroommc.modularui.screen.UISettings settings) {
        return com.miaokatze.gtsr.common.gui.mui2.worker.RemoteWorkerNodePanel.build(this, data, syncManager, settings);
    }

    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    @Override
    public com.cleanroommc.modularui.screen.ModularScreen createScreen(
        com.cleanroommc.modularui.factory.PosGuiData data, com.cleanroommc.modularui.screen.ModularPanel mainPanel) {
        return new com.cleanroommc.modularui.screen.ModularScreen("gregtech", mainPanel)
            .useTheme(getGuiTheme().getId());
    }

    /** Read-only UI data; implementations expose their private display fields without changing persisted state. */
    public com.miaokatze.gtsr.common.gui.mui2.worker.WorkerUiSnapshot getWorkerUiSnapshot() {
        return null;
    }

    /** Shared upgrade facts for a tooltip; the actual transaction remains tryUpgrade. */
    public ItemStack getWorkerUpgradeItem(int targetTier) {
        return null;
    }

    public int getWorkerUpgradeCost(int targetTier) {
        return 0;
    }

    @Override
    public int getGUIHeight() {
        // 194 = 原 182 + 12：为节点 GUI 底部「枢纽远程管理提示」文本行腾出空间
        return 194;
    }

    @Override
    public void addUIWidgets(ModularWindow.Builder builder, UIBuildContext buildContext) {
        final int slotCount = mInventory.length;
        builder.widget(new SlotWidget(inventoryHandler, 0).setPos(52, 24));
        for (int i = 1; i < slotCount; i++) {
            builder.widget(new SlotWidget(inventoryHandler, i).setPos(106 + (i - 1) * 18, 24));
        }
        addDisplayTexts(builder);

        // 底部固定提示：告知玩家可在枢纽端远程管理本节点（手持枢纽终端右击枢纽打开状态界面）
        // 位置说明：getGUIHeight 加高到 194 后，玩家背包区下移至 y=111，显示文本区最末行（y=88）与背包区
        // 之间留出 y≈99~108 单行空档；窗口宽 176，x=7 起可用约 162px。
        // 文案按 0.75 缩放适配单行：中文全文案 21 字×9px×0.75≈142px，英文精简文案 35 字符×6px×0.75≈158px，均不溢出换行。
        builder.widget(
            new TextWidget()
                .setStringSupplier(() -> EnumChatFormatting.GOLD + translateToLocal("gtsr.gui.node.hub_status_hint"))
                .setDefaultColor(0xFFFFFFFF)
                .setScale(0.75f)
                .setPos(7, 101));
    }

    protected void addDisplayTexts(ModularWindow.Builder builder) {}

    @Override
    public ITexture[] getTexture(IGregTechTileEntity aBaseMetaTileEntity, ForgeDirection side, ForgeDirection facing,
        int aColorIndex, boolean aActive, boolean aRedstone) {
        ITexture background = TextureFactory.of(GregTechAPI.sBlockCasings2, 0);
        if (side == facing) {
            return new ITexture[] { background, aActive ? getFrontOverlayActive() : getFrontOverlay() };
        }
        return new ITexture[] { background };
    }

    protected ITexture getFrontOverlay() {
        return TextureFactory.of(Textures.BlockIcons.OVERLAY_FRONT_STEAM_FURNACE);
    }

    protected ITexture getFrontOverlayActive() {
        return TextureFactory.of(Textures.BlockIcons.OVERLAY_FRONT_STEAM_FURNACE_ACTIVE);
    }

    @Override
    public boolean isElectric() {
        return false;
    }

    @Override
    public boolean isPneumatic() {
        return false;
    }

    @Override
    public boolean isSteampowered() {
        return false;
    }

    @Override
    public boolean isEnetInput() {
        return false;
    }

    @Override
    public boolean isEnetOutput() {
        return false;
    }

    @Override
    public long getMinimumStoredEU() {
        return 0;
    }

    @Override
    public long maxEUStore() {
        return 0;
    }

    @Override
    public long maxEUInput() {
        return 0;
    }

    @Override
    public long maxEUOutput() {
        return 0;
    }

    @Override
    public long maxAmperesIn() {
        return 0;
    }

    @Override
    public long maxAmperesOut() {
        return 0;
    }

    @Override
    public int getProgresstime() {
        return mWorkProgress;
    }

    @Override
    public int maxProgresstime() {
        return maxProgresstimeInternal();
    }

    /**
     * Subclasses override this to return their work cycle length.
     * Used by both Waila progress display and internal tracking.
     */
    protected int maxProgresstimeInternal() {
        return WORK_CYCLE;
    }

    @Override
    public boolean isAccessAllowed(EntityPlayer aPlayer) {
        return true;
    }

    @Override
    public String[] getDescription() {
        return new String[] { StatCollector.translateToLocal("gt.blockmachines." + mName + ".name") };
    }

    @Override
    public boolean allowPutStack(IGregTechTileEntity aBaseMetaTileEntity, int aIndex, ForgeDirection side,
        ItemStack aStack) {
        return isInputSlot(aIndex) && isMiningPipe(aStack);
    }

    protected boolean isInputSlot(int aIndex) {
        return aIndex == 0;
    }

    @Override
    public boolean allowPullStack(IGregTechTileEntity aBaseMetaTileEntity, int aIndex, ForgeDirection side,
        ItemStack aStack) {
        return !isInputSlot(aIndex);
    }

    @Override
    public byte getTileEntityBaseType() {
        return HarvestTool.WrenchLevel0.toTileEntityBaseType();
    }

    protected ItemStack consumeMiningPipeFromInputs() {
        if (mPendingMiningPipe != null) {
            ItemStack pending = mPendingMiningPipe;
            mPendingMiningPipe = null;
            return pending;
        }
        int inputCount = getInputSlotCount();
        for (int i = 0; i < inputCount; i++) {
            ItemStack stack = mInventory[i];
            if (isMiningPipe(stack) && stack.stackSize > 0) {
                stack.stackSize--;
                ItemStack result = stack.copy();
                result.stackSize = 1;
                if (stack.stackSize <= 0) {
                    mInventory[i] = null;
                }
                return result;
            }
        }
        return null;
    }

    /** A rejected placement retains the reserved pipe with this node, including removal and reload. */
    protected void retainMiningPipe(ItemStack pipe) {
        mPendingMiningPipe = pipe;
        getBaseMetaTileEntity().markDirty();
    }

    protected boolean advanceMiningPipe(FakePlayer player, int x, int targetY, int z, int tipDepth, Block tip,
        ItemStack pipe) {
        if (!GTUtility.setBlockByFakePlayer(player, x, targetY, z, tip, 0, false)) {
            retainMiningPipe(pipe);
            return false;
        }
        // Only retire the previous tip after the new pipe really exists in the world.
        if (tipDepth < 0 && player.worldObj.getBlock(x, targetY + 1, z) == tip) {
            Block shaft = GTUtility.getBlockFromItem(pipe.getItem());
            if (shaft != null && shaft != Blocks.air) player.worldObj.setBlock(x, targetY + 1, z, shaft);
        }
        getBaseMetaTileEntity().markDirty();
        return true;
    }

    private void savePendingMiningPipe(NBTTagCompound tag) {
        if (mPendingMiningPipe == null) tag.removeTag("gtsr.pendingMiningPipe");
        else tag.setTag("gtsr.pendingMiningPipe", mPendingMiningPipe.writeToNBT(new NBTTagCompound()));
    }

    protected int getInputSlotCount() {
        return 1;
    }
}
