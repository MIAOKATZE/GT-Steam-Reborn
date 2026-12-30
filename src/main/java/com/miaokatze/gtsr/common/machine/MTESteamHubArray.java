// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlocksTiered;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.onElementPass;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.withChannel;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.withRedstoneHatch;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidHandler;

import org.apache.commons.lang3.tuple.Pair;

import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizons.modularui.common.widget.DynamicPositionedColumn;
import com.gtnewhorizons.modularui.common.widget.FakeSyncWidget;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.gui.MTESteamHubArrayGui;
import com.miaokatze.gtsr.common.machine.base.HubArrayOptSupport;
import com.miaokatze.gtsr.common.machine.base.HubMaterial;
import com.miaokatze.gtsr.common.machine.base.IHubCacheNode;
import com.miaokatze.gtsr.common.machine.base.MTEHubArrayBase;
import com.miaokatze.gtsr.common.machine.base.MTEOverpressureSteamCacheNode;
import com.miaokatze.gtsr.common.machine.base.MTEReinforcedSteamCacheNode;
import com.miaokatze.gtsr.common.machine.base.MTESteamCacheNode;
import com.miaokatze.gtsr.common.machine.base.MTESteamHubInputHatch;
import com.miaokatze.gtsr.common.machine.base.MTESteamHubOutputHatch;
import com.miaokatze.gtsr.common.structure.MachineShape;
import com.miaokatze.gtsr.common.terminal.TerminalUiType;
import com.miaokatze.gtsr.common.util.UnitFormatUtil;

import gregtech.api.interfaces.IHatchElement;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.util.IGTHatchAdder;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;

@IMetaTileEntity.SkipGenerateDescription
public class MTESteamHubArray extends MTEHubArrayBase<MTESteamHubArray>
    implements IConstructable, ISurvivalConstructable {

    /** 自动输出速率：每 tick 1,000,000 L = 20,000,000 L/s */
    private static final int AUTO_OUTPUT_RATE = 1_000_000;

    private static IStructureDefinition<MTESteamHubArray> currentDefinition;

    private static IStructureDefinition<MTESteamHubArray> buildDefinition(MachineShape shape) {
        var builder = StructureDefinition.<MTESteamHubArray>builder()
            .addChannel(
                "casing",
                1,
                HubMaterial.casingChoices()
                    .size())
            .addChannel("height", 1, 30);
        shape.addTo(builder, MTESteamHubArray::materialGrade, MTESteamHubArray::setMaterialGrade);
        return builder
            .addElement(
                'A',
                withRedstoneHatch(
                    ofChain(
                        storageConstructionHatches(MTESteamHubArray.class).build(),
                        onElementPass(
                            MTESteamHubArray::onCasingAdded,
                            withChannel(
                                "casing",
                                ofBlocksTiered(
                                    MTESteamHubArray::getCasingTier,
                                    HubMaterial.casingChoices(),
                                    -1,
                                    (MTESteamHubArray t, Integer tier) -> t.mCasingTier = tier,
                                    (MTESteamHubArray t) -> t.mCasingTier))))))
            .addElement(
                'C',
                withRedstoneHatch(
                    ofChain(
                        buildHatchAdder(MTESteamHubArray.class)
                            .atLeast(SteamHubHatchElement.SteamInput, SteamHubHatchElement.SteamOutput)
                            .casingIndex(CASING_INDEX)
                            .hint(1)
                            .build(),
                        onElementPass(
                            MTESteamHubArray::onCasingAdded,
                            withChannel(
                                "casing",
                                ofBlocksTiered(
                                    MTESteamHubArray::getCasingTier,
                                    HubMaterial.casingChoices(),
                                    -1,
                                    (MTESteamHubArray t, Integer tier) -> t.mCasingTier = tier,
                                    (MTESteamHubArray t) -> t.mCasingTier))))))
            .build();
    }

    @Nullable
    public static Integer getCasingTier(Block block, int meta) {
        return HubMaterial.casingTier(block, meta);
    }

    @Nullable
    public static Integer getPipeTier(Block block, int meta) {
        return HubMaterial.pipeTier(block, meta);
    }

    @Nullable
    public static Integer getGearTier(Block block, int meta) {
        return HubMaterial.gearTier(block, meta);
    }

    @Nullable
    public static Integer getFrameTier(Block block, int meta) {
        return HubMaterial.frameTier(block, meta);
    }

    private enum SteamHubHatchElement implements IHatchElement<MTESteamHubArray> {

        SteamInput(MTESteamHubArray::addSteamInputToMachineList, MTESteamHubInputHatch.class),
        SteamOutput(MTESteamHubArray::addSteamOutputToMachineList, MTESteamHubOutputHatch.class);

        private final List<Class<? extends IMetaTileEntity>> mteClasses;
        private final IGTHatchAdder<MTESteamHubArray> adder;

        @SafeVarargs
        SteamHubHatchElement(IGTHatchAdder<MTESteamHubArray> adder, Class<? extends IMetaTileEntity>... classes) {
            this.mteClasses = Collections.unmodifiableList(Arrays.asList(classes));
            this.adder = adder;
        }

        @Override
        public List<? extends Class<? extends IMetaTileEntity>> mteClasses() {
            return mteClasses;
        }

        @Override
        public boolean matchesHatch(IMetaTileEntity mte) {
            // 奇点仓可远程绑定，但不能作为枢纽结构的专用输入/输出仓。
            if (mte instanceof MTESingularitySteamCompartment || mte instanceof MTESingularitySteamOutputCompartment) {
                return false;
            }
            return IHatchElement.super.matchesHatch(mte);
        }

        @Override
        public IGTHatchAdder<? super MTESteamHubArray> adder() {
            return adder;
        }

        @Override
        public String getDescriptionLangKey() {
            return "gtsr.hatch_element." + name();
        }

        @Override
        public String getDisplayName() {
            return StatCollector.translateToLocal(getDescriptionLangKey());
        }

        @Override
        public long count(MTESteamHubArray t) {
            if (this == SteamInput) return t.mSteamInputHatches.size();
            return t.mSteamOutputHatches.size();
        }
    }

    private final ArrayList<MTESteamHubInputHatch> mSteamInputHatches = new ArrayList<>();
    private final ArrayList<MTESteamHubOutputHatch> mSteamOutputHatches = new ArrayList<>();

    private int mCasingAmount = 0;
    private int mGearTier = -1;
    public long mSteamStored = 0;
    private FluidStack mStoredFluidType = null;
    private long mTickCounter = 0;

    public MTESteamHubArray(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
        registerProgressEntries();
    }

    public MTESteamHubArray(String aName) {
        super(aName);
        registerProgressEntries();
    }

    // GTSR 进度词条：注册顺序 = GUI 终端显示顺序（存储单元/蒸汽缓冲/存储种类/总容量；等级/芯片/状态为文本行保留在 GUI）
    private void registerProgressEntries() {
        // 存储单元：显示 "已装/上限(25×堆叠)"，formatter 内读机器字段拼上限
        registerEntryCustom(
            "storage_units",
            "gtsr.gui.steam_hub.storage_units",
            EnumChatFormatting.GOLD,
            this::getTotalUnitCount,
            v -> (long) v + "/" + (25 * mStackCount));
        registerEntryCustom(
            "steam_buffer",
            "gtsr.gui.steam_hub.steam_buffer",
            EnumChatFormatting.LIGHT_PURPLE,
            () -> mSteamStored,
            v -> UnitFormatUtil.format((long) v) + " L");
        // 存储种类：formatter 读基类客户端字段 mClientFluidName（description packet/stream 双通道同步，
        // 仅名字变化发包），显示锁定流体本地化名；值口径 0/1（有无存储类型锁，该词条显示为文本无数值）；
        // 零值仍显示（空存储显式提示「无」，词条不静默消失）
        registerEntry(
            GTSRProgressEntry
                .ofCustom(
                    "stored_fluid_type",
                    "gtsr.gui.steam_hub.stored_fluid_type",
                    EnumChatFormatting.AQUA,
                    () -> mStoredFluidType != null ? 1.0d : 0.0d,
                    v -> formatStoredFluidName())
                .showZero());
        registerEntryCustom(
            "total_capacity",
            "gtsr.gui.steam_hub.total_capacity",
            EnumChatFormatting.LIGHT_PURPLE,
            () -> getTotalCapacity(),
            v -> UnitFormatUtil.format((long) v) + " L");
    }

    /** 存储种类词条显示文本：空存储显式提示（词条常显不隐藏），有锁显示本地化流体名。 */
    private String formatStoredFluidName() {
        return mClientFluidName == null || mClientFluidName.isEmpty()
            ? StatCollector.translateToLocal("gtsr.gui.hub.stored_fluid_none")
            : localizedFluidName(mClientFluidName);
    }

    /** 流体注册名 → 本地化名；注册表未命中回退注册名字符串（同 TCDS 词条燃料名口径）。 */
    private static String localizedFluidName(String fluidName) {
        Fluid f = FluidRegistry.getFluid(fluidName);
        return f != null ? f.getLocalizedName(new FluidStack(f, 0)) : fluidName;
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTESteamHubArray(mName);
    }

    @Override
    protected ControllerRevision controllerRevision() {
        return ControllerRevision.STEAM_HUB_ARRAY;
    }

    @Override
    public IStructureDefinition<MTESteamHubArray> getStructureDefinition() {
        if (currentDefinition == null) currentDefinition = buildDefinition(machineShape());
        return currentDefinition;
    }

    @Override
    protected void detachHatchControllers() {
        for (MTESteamHubInputHatch hatch : mSteamInputHatches) {
            if (hatch.mController == this) hatch.mController = null;
        }
        for (MTESteamHubOutputHatch hatch : mSteamOutputHatches) {
            if (hatch.mController == this) hatch.mController = null;
        }
    }

    @Override
    protected void resetFamilyStructureState() {
        mCasingAmount = 0;
        mGearTier = -1;
        mSteamInputHatches.clear();
        mSteamOutputHatches.clear();
        mAutoOutputBackoff.resetAll();
    }

    @Override
    protected void recordMaterial() {
        super.recordMaterial();
        mGearTier = mCasingTier;
    }

    @Override
    protected boolean areTiersComplete() {
        return mCasingTier > 0 && mPipeTier > 0 && mGearTier > 0 && mFrameTier > 0;
    }

    @Override
    protected boolean areTiersConsistent() {
        return mCasingTier == mPipeTier && mCasingTier == mGearTier && mCasingTier == mFrameTier;
    }

    @Override
    protected void updateHatchTextures(int tierCasingIndex) {
        for (MTESteamHubInputHatch hatch : mSteamInputHatches) {
            hatch.updateTexture(tierCasingIndex);
        }
        for (MTESteamHubOutputHatch hatch : mSteamOutputHatches) {
            hatch.updateTexture(tierCasingIndex);
        }
    }

    private void onCasingAdded() {
        mCasingAmount++;
    }

    public boolean addSteamInputToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (aTileEntity == null) return false;
        IMetaTileEntity aMetaTileEntity = aTileEntity.getMetaTileEntity();
        if (aMetaTileEntity instanceof MTESingularitySteamCompartment) return false;
        if (aMetaTileEntity instanceof MTESteamHubInputHatch hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            hatch.mController = this;
            return mSteamInputHatches.add(hatch);
        }
        return false;
    }

    public boolean addSteamOutputToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (aTileEntity == null) return false;
        IMetaTileEntity aMetaTileEntity = aTileEntity.getMetaTileEntity();
        if (aMetaTileEntity instanceof MTESingularitySteamOutputCompartment) return false;
        if (aMetaTileEntity instanceof MTESteamHubOutputHatch hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            hatch.mController = this;
            return mSteamOutputHatches.add(hatch);
        }
        return false;
    }

    @Override
    public int receiveFluid(FluidStack fluid, boolean doFill) {
        return receiveSteam(fluid, doFill);
    }

    @Override
    public FluidStack extractFluid(int amount, boolean doDrain) {
        return extractSteam(amount, doDrain);
    }

    public int receiveSteam(FluidStack aFluid, boolean doFill) {
        if (aFluid == null || aFluid.amount <= 0) return 0;
        boolean isAllowed = hasReinforcedChipInstalled() ? MTESteamHubOutputHatch.isAnySteamFluid(aFluid)
            : MTESteamHubOutputHatch.isSteamFluid(aFluid);
        if (!isAllowed) return 0;
        if (mStoredFluidType != null && !mStoredFluidType.isFluidEqual(aFluid)) return 0;

        long capacity = getTotalCapacity();
        long canAccept = Math.max(0L, capacity - mSteamStored);

        if (mOverflowInput) {
            if (doFill) {
                if (mStoredFluidType == null) {
                    mStoredFluidType = new FluidStack(aFluid.getFluid(), 0);
                }
                long actualStore = Math.min(aFluid.amount, canAccept);
                mSteamStored += actualStore;
            }
            return aFluid.amount;
        }

        int toAccept = (int) Math.min(aFluid.amount, canAccept);

        if (doFill && toAccept > 0) {
            if (mStoredFluidType == null) {
                mStoredFluidType = new FluidStack(aFluid.getFluid(), 0);
            }
            mSteamStored += toAccept;
        }

        return toAccept;
    }

    public FluidStack extractSteam(int maxDrain, boolean doDrain) {
        if (maxDrain <= 0 || mSteamStored <= 0 || mStoredFluidType == null) return null;

        int toDrain = (int) Math.min(maxDrain, mSteamStored);
        FluidStack result = new FluidStack(mStoredFluidType.getFluid(), toDrain);

        if (doDrain) {
            mSteamStored -= toDrain;
            if (mSteamStored <= 0) {
                mStoredFluidType = null;
            }
        }

        return result;
    }

    public FluidStack getStoredFluidStack() {
        if (mStoredFluidType == null || mSteamStored <= 0) return null;
        int amount = (int) Math.min(mSteamStored, Integer.MAX_VALUE);
        return new FluidStack(mStoredFluidType.getFluid(), amount);
    }

    private static int getConstructTotalHeight(ItemStack trigger) {
        int selection = trigger == null ? 1 : ChannelDataAccessor.getChannelData(trigger, "height");
        return (int) Math.max(3, Math.min(32L, (long) selection + 2));
    }

    @Override
    protected int getMechanicalCasingCount() {
        return mCasingAmount;
    }

    @Override
    public void construct(ItemStack stackSize, boolean hintsOnly) {
        MachineShape shape = machineShape();
        constructShape(shape, stackSize, hintsOnly, getConstructTotalHeight(stackSize) - 2);
    }

    @Override
    public int survivalConstruct(ItemStack stackSize, int elementBudget, ISurvivalBuildEnvironment env) {
        if (mMachine) return -1;
        MachineShape shape = machineShape();
        int height = getConstructTotalHeight(stackSize) - 2;
        return survivalConstructShape(shape, stackSize, height, elementBudget, env);
    }

    @Override
    public String[] getStructureDescription(ItemStack stackSize) {
        return new String[] { StatCollector.translateToLocal("gtsr.structurelib.channel.steam_hub_height.usage"),
            StatCollector.translateToLocal("gtsr.structurelib.hub_material_channels"),
            StatCollector.translateToLocal("gtsr.structurelib.hub_storage_rule"),
            StatCollector.translateToLocal("gtsr.structurelib.hub_ports_optional") };
    }

    @Override
    public boolean getDefaultHasMaintenanceChecks() {
        return false;
    }

    @Override
    public boolean shouldDisplayCheckRecipeResult() {
        return false;
    }

    @Override
    public boolean showRecipeTextInGUI() {
        return false;
    }

    @Override
    protected long unitCapacityForMaterial(HubMaterial material) {
        return material.steamCapacity();
    }

    @Override
    public long getTotalCapacity() {
        long base = getCachedBaseUnitCapacity();
        if (hasReinforcedChipInstalled()) return base * 20;
        return hasHubChipInstalled() ? base * 5 : base;
    }

    public long getSteamStored() {
        return mSteamStored;
    }

    public int getPressureUnitCount() {
        return getUnitCount(HubMaterial.BRONZE);
    }

    public int getReinforcedUnitCount() {
        return getUnitCount(HubMaterial.STEEL);
    }

    // A04-H3 族差异钩子（服务 tick 骨架见 MTEHubArrayBase.onPostTick：容量钳制→自动输出→同步去重→周期分派）
    @Override
    public long getStoredFluidAmount() {
        return mSteamStored;
    }

    @Override
    protected void setStoredFluidAmount(long amount) {
        mSteamStored = amount;
    }

    @Override
    protected String storedFluidNameForSync() {
        return mStoredFluidType != null ? mStoredFluidType.getFluid()
            .getName() : "";
    }

    @Override
    protected void onBoundTransferTick(long aTick) {
        mTickCounter++;
        if (mTickCounter % 20 == 0) {
            transferWithBoundNodes();
        }
    }

    @Override
    protected void autoOutputStored(long totalCapacity) {
        if (mSteamStored <= 0 || mStoredFluidType == null) {
            mAutoOutputBackoff.onStorageEmpty();
            return;
        }
        int hatchCount = mSteamOutputHatches.size();
        if (hatchCount == 0) return;
        long overflowThreshold = HubArrayOptSupport.computeOverflowThreshold(totalCapacity);
        Fluid fluid = mStoredFluidType.getFluid();
        mAutoOutputBackoff.prepareForTick(hatchCount);
        for (int i = 0; i < hatchCount; i++) {
            if (mSteamStored <= 0) break;
            MTESteamHubOutputHatch hatch = mSteamOutputHatches.get(i);
            if (!HubArrayOptSupport.canAutoOutput(mSteamStored, overflowThreshold, hatch.mOverflowOutput)) continue;
            if (!mAutoOutputBackoff.shouldAttempt(i)) continue;
            IGregTechTileEntity hatchBase = hatch.getBaseMetaTileEntity();
            if (hatchBase == null) {
                mAutoOutputBackoff.recordIdle(i);
                continue;
            }
            ForgeDirection hatchFront = hatchBase.getFrontFacing();
            IFluidHandler adjacent = hatchBase.getITankContainerAtSide(hatchFront);
            if (adjacent == null) {
                mAutoOutputBackoff.recordIdle(i);
                continue;
            }

            int toPush = (int) Math.min(AUTO_OUTPUT_RATE, mSteamStored);
            FluidStack toExport = new FluidStack(fluid, toPush);
            int pushed = adjacent.fill(hatchFront.getOpposite(), toExport, true);
            if (pushed > 0) {
                mAutoOutputBackoff.recordFlow(i);
                mSteamStored -= pushed;
                if (mSteamStored <= 0) {
                    mStoredFluidType = null;
                    mAutoOutputBackoff.onStorageEmpty();
                    return;
                }
            } else {
                mAutoOutputBackoff.recordIdle(i);
            }
        }
    }

    // 蒸汽枢纽族绑定差异钩子（绑定流主体见 MTEHubArrayBase.onRightclick / bindOne / bindWhole 模板）
    @Override
    protected String resolveHeldType(ItemStack held) {
        if (GTSRItemList.SteamCacheNode.isStackEqual(held, false, true)) return "steam";
        if (GTSRItemList.ReinforcedSteamCacheNode.isStackEqual(held, false, true)) return "reinforced_steam";
        if (GTSRItemList.OverpressureSteamCacheNode.isStackEqual(held, false, true)) return "overpressure_steam";
        if (GTSRItemList.SingularitySteamCompartment.isStackEqual(held, false, true)) return "singularity_steam";
        if (GTSRItemList.SingularitySteamOutputCompartment.isStackEqual(held, false, true)) {
            return "singularity_steam_out";
        }
        return null;
    }

    @Override
    protected boolean isReinforcedType(String type) {
        return "reinforced_steam".equals(type);
    }

    @Override
    protected boolean requiresReinforcedChipToBind(String type) {
        return "overpressure_steam".equals(type);
    }

    /** 绑定奇点成本表：steam=0、reinforced_steam=1、overpressure_steam=8、奇点蒸汽仓/输出仓=1。 */
    @Override
    protected int getBindSingularityCost(String type) {
        if ("reinforced_steam".equals(type)) return 1;
        if ("overpressure_steam".equals(type)) return 8;
        if ("singularity_steam".equals(type) || "singularity_steam_out".equals(type)) return 1;
        return 0;
    }

    @Override
    protected Pair<String, String> singularityCompartmentTypes() {
        return Pair.of("singularity_steam", "singularity_steam_out");
    }

    @Override
    protected void writeBindExtras(NBTTagCompound hubTag, boolean isReinforced) {
        hubTag.setBoolean("reinforced", isReinforced);
    }

    @Override
    public boolean acceptsNodeType(String type) {
        return "steam".equals(type) || "reinforced_steam".equals(type)
            || "overpressure_steam".equals(type)
            || "singularity_steam".equals(type)
            || "singularity_steam_out".equals(type);
    }

    /**
     * 打开缓存节点状态管理界面（terminal-native-ui 轨 A：S2C open 包 + 客户端本地 displayGuiScreen，
     * 零 windowId）。必须在服务端调用；守卫语义照旧（EntityPlayerMP/FakePlayer/基 TE 存活，
     * 与原服务端 open 守卫一致），实际打开由 TerminalClientPacketSink 双校验后承载。
     */
    @Override
    public void openHubStatusGui(EntityPlayer player) {
        if (!(player instanceof EntityPlayerMP) || player instanceof FakePlayer) return;
        IGregTechTileEntity base = this.getBaseMetaTileEntity();
        if (base == null) return;
        com.miaokatze.gtsr.common.gui.mui2.hub.HubTerminalFactory.open(TerminalUiType.STEAM_HUB, player, base);
    }

    /**
     * 按实际节点类判定类型字符串（不用缓存字段，避免 BoundCacheNode 无 reinforced 字段时误判）。
     * 各节点类与四仓互不继承、共同实现 IHubCacheNode（S1 起），instanceof 顺序无关。
     */
    @Override
    protected String resolveNodeType(IHubCacheNode node) {
        return steamNodeType(node);
    }

    public static String steamNodeType(IHubCacheNode node) {
        if (node instanceof MTEOverpressureSteamCacheNode) return "overpressure_steam";
        if (node instanceof MTEReinforcedSteamCacheNode) return "reinforced_steam";
        if (node instanceof MTESteamCacheNode) return "steam";
        if (node instanceof MTESingularitySteamOutputCompartment) return "singularity_steam_out";
        if (node instanceof MTESingularitySteamCompartment) return "singularity_steam";
        return "";
    }

    /** 单节点传输（Steam FluidStack 锁）：output 分支 extractSteam→fill 实扣，input 分支 drain→receiveSteam。 */
    @Override
    protected void transferOneNode(BoundCacheNode node, IGregTechTileEntity gte, int nodeRate) {
        if (node.isOutputMode) {
            FluidStack toSend = extractSteam(nodeRate, false);
            if (toSend != null && toSend.amount > 0) {
                int filled = gte.fill(ForgeDirection.UNKNOWN, toSend, true);
                if (filled > 0) extractSteam(filled, true);
            }
        } else {
            FluidStack drained = gte.drain(ForgeDirection.UNKNOWN, nodeRate, false);
            if (drained != null && drained.amount > 0) {
                int accepted = receiveSteam(drained, false);
                if (accepted > 0) {
                    FluidStack committed = gte.drain(ForgeDirection.UNKNOWN, new FluidStack(drained, accepted), true);
                    if (committed != null && committed.amount > 0) receiveSteam(committed, true);
                }
            }
        }
    }

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        aNBT.setLong("mSteamStored", mSteamStored);
        saveUnitCounts(aNBT, "mPressureUnitCount", "mReinforcedUnitCount", "mOverpressureUnitCount");
        aNBT.setInteger("mGearTier", mGearTier);
        aNBT.setLong("mTickCounter", mTickCounter);
        if (mStoredFluidType != null) {
            NBTTagCompound fluidTag = new NBTTagCompound();
            mStoredFluidType.writeToNBT(fluidTag);
            aNBT.setTag("mStoredFluidType", fluidTag);
        }
    }

    /** 绑定列表 Steam 格式：NBTTagList 逐项（x/y/z/dim/reinforced/outputMode，键名存档契约不动）。 */
    @Override
    protected void saveBoundNodes(NBTTagCompound aNBT) {
        NBTTagList boundList = new NBTTagList();
        for (BoundCacheNode node : mBoundNodes) {
            NBTTagCompound nodeTag = new NBTTagCompound();
            nodeTag.setInteger("x", node.x);
            nodeTag.setInteger("y", node.y);
            nodeTag.setInteger("z", node.z);
            nodeTag.setInteger("dim", node.dimensionId);
            nodeTag.setBoolean("reinforced", node.isReinforced);
            nodeTag.setBoolean("outputMode", node.isOutputMode);
            boundList.appendTag(nodeTag);
        }
        aNBT.setTag("mBoundNodes", boundList);
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        mSteamStored = aNBT.getLong("mSteamStored");
        loadUnitCounts(aNBT, "mPressureUnitCount", "mReinforcedUnitCount", "mOverpressureUnitCount");
        mGearTier = aNBT.getInteger("mGearTier");
        mTickCounter = aNBT.getLong("mTickCounter");
        if (aNBT.hasKey("mStoredFluidType")) {
            mStoredFluidType = FluidStack.loadFluidStackFromNBT(aNBT.getCompoundTag("mStoredFluidType"));
        }
    }

    @Override
    protected void loadBoundNodes(NBTTagCompound aNBT) {
        NBTTagList boundList = aNBT.getTagList("mBoundNodes", 10);
        for (int i = 0; i < boundList.tagCount(); i++) {
            NBTTagCompound nodeTag = boundList.getCompoundTagAt(i);
            int x = nodeTag.getInteger("x");
            int y = nodeTag.getInteger("y");
            int z = nodeTag.getInteger("z");
            int dim = nodeTag.getInteger("dim");
            boolean reinforced = nodeTag.getBoolean("reinforced");
            boolean outputMode = nodeTag.getBoolean("outputMode");
            mBoundNodes.add(new BoundCacheNode(x, y, z, dim, reinforced, outputMode));
        }
    }

    // A04-H4 展示层钩子（描述同步/正面贴图/GUI 文本/Waila/tooltip 模板见 MTEHubArrayBase 展示层 region）

    @Override
    protected String guiLangPrefix() {
        return "steam_hub";
    }

    @Override
    protected int unitsPerStack() {
        return 25;
    }

    @Override
    protected String bufferLangKey() {
        return "gtsr.gui.steam_hub.steam_buffer";
    }

    @Override
    protected Fluid familyFallbackFluid() {
        return FluidRegistry.getFluid("steam");
    }

    @Override
    protected void addFamilySyncers(DynamicPositionedColumn screenElements) {
        screenElements.widget(new FakeSyncWidget.LongSyncer(() -> mSteamStored, val -> mSteamStored = val));
    }

    @Override
    protected MTEMultiBlockBaseGui<?> getGui() {
        return new MTESteamHubArrayGui(this);
    }
}
