// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.PipelessVent;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlocksTiered;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.onElementPass;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.PressureSteamInputHatch;
import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.SteamCoolingHatch;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.minimumCasings;
import static gregtech.api.enums.GTValues.emptyItemStackArray;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.apache.commons.lang3.tuple.Pair;

import com.google.common.collect.ImmutableList;
import com.gtnewhorizon.structurelib.alignment.IAlignmentLimits;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizons.modularui.common.widget.DynamicPositionedColumn;
import com.gtnewhorizons.modularui.common.widget.FakeSyncWidget;
import com.gtnewhorizons.modularui.common.widget.SlotWidget;
import com.gtnewhorizons.modularui.common.widget.TextWidget;
import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;
import com.miaokatze.gtsr.api.compat.ICoolingHatchHolder;
import com.miaokatze.gtsr.api.compat.SteamCoolingSupport;
import com.miaokatze.gtsr.common.api.enums.GTSRHatchElement;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.common.util.UndergroundOilHelper;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IIconContainer;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.api.util.shutdown.ShutDownReason;
import gregtech.common.UndergroundOil;
import gregtech.common.blocks.BlockCasings1;
import gregtech.common.blocks.BlockCasings2;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

@IMetaTileEntity.SkipGenerateDescription
public class MTEVeinSteamPyrolyzer extends MTESteamMultiBlockBase<MTEVeinSteamPyrolyzer>
    implements ISurvivalConstructable, MachineVisualHost {

    private static final MachineVisualDefinition WORK_VISUAL = MachineVisualDefinition
        .effects("vein_steam_pyrolyzer", -3, -1, -1, 4, 6, 6);
    private final MachineVisualState workVisualState = new MachineVisualState();

    @Override
    public MachineVisualState visualState() {
        return workVisualState;
    }

    @Override
    public MachineVisualDefinition visualDefinition() {
        return WORK_VISUAL;
    }

    @Override
    public boolean needsClientTick() {
        return true;
    }

    @Override
    protected void incrementProgressTime() {
        super.incrementProgressTime();
        workVisualState.advanced(getBaseMetaTileEntity().getTimer());
    }

    @Override
    public void onPostTick(IGregTechTileEntity tile, long tick) {
        super.onPostTick(tile, tick);
        workVisualState.observe(this, tick, mMachine, mProgresstime, mMaxProgresstime, true);
    }

    // Only retained mechanical casings on hatch-replaceable positions count toward this minimum.
    private static final int REPLACEABLE_CASING_POSITIONS = 8;
    private static final int MIN_MECHANICAL_CASINGS = minimumCasings(REPLACEABLE_CASING_POSITIONS);
    private int mMechanicalCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int HORIZONTAL_OFF_SET = 3;
    private static final int VERTICAL_OFF_SET = 5;
    private static final int DEPTH_OFF_SET = 1;

    // 储量上限与保险阈值口径：每抽 L 数（玩家探测可见值）= GT5U 内部 amount ÷ UndergroundOil.DIVIDER(5000)。
    // 自然生成油田每抽最高 350，上限 500/2000 不影响自然储量；>10000 只可能是无上限时期的 bug 遗留
    private static final int CAP_PER_OP_BRONZE = 500;
    private static final int CAP_PER_OP_STEEL = 2000;
    private static final int BUG_THRESHOLD_PER_OP = 10000;

    private static IStructureDefinition<MTEVeinSteamPyrolyzer> STRUCTURE_DEFINITION = null;

    private Fluid mLockedFluid = null;
    private final ArrayList<ChunkCoordIntPair> mVeinChunks = new ArrayList<>();
    private int mChunkRange = -1;

    protected int mCountCasing = 0;
    public int mSetTier = -1;

    private boolean mApplyFluidIncrease = false;
    public String mLockedFluidName = "";
    public int mChipRangeBonus = 0;
    // MUI1 客户端没有服务端仓口列表，蒸汽类型通过专用同步通道显示。
    private boolean mSuperheatedSteamForGui;

    public MTEVeinSteamPyrolyzer(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
    }

    public MTEVeinSteamPyrolyzer(String aName) {
        super(aName);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEVeinSteamPyrolyzer(mName);
    }

    @Override
    public String getMachineType() {
        return "矿脉蒸汽热解器";
    }

    @Override
    public boolean isHighPressure() {
        return mSetTier >= 2;
    }

    @Nullable
    public static Integer getCasingTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockCasings1 && meta == 10) return 1;
        if (block == GregTechAPI.sBlockCasings2 && meta == 0) return 2;
        return null;
    }

    @Nullable
    public static Integer getGearTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockCasings2 && meta == 2) return 1;
        if (block == GregTechAPI.sBlockCasings2 && meta == 3) return 2;
        return null;
    }

    @Nullable
    public static Integer getFireboxTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockCasings3) {
            if (meta == 13) return 1;
            if (meta == 14) return 2;
        }
        return null;
    }

    @Nullable
    public static Integer getFrameTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockFrames && meta == Materials.Bronze.mMetaItemSubID) return 1;
        if (block == GregTechAPI.sBlockFrames && meta == Materials.Steel.mMetaItemSubID) return 2;
        return null;
    }

    protected int getCasingTextureID() {
        if (mSetTier == 2) {
            return ((BlockCasings2) GregTechAPI.sBlockCasings2).getTextureIndex(0);
        }
        return ((BlockCasings1) GregTechAPI.sBlockCasings1).getTextureIndex(10);
    }

    /**
     * v1.10.62：覆写 GT5U ICasingTextureProvider 钩子（GT5U SolarFactory 同款），控制器贴图按
     * getCasingTextureID()（== 2 判定）推导——修复未成型时字节同步回绕值 127 被基类
     * isHighPressure() >= 2 误判为钢外壳（刚放置即显示等级2底材）的问题。
     * GT .265/.275/.277 的 MTESteamMultiBlockBase 均实现 ICasingTextureProvider，此方法为共有钩子。
     */
    public ITexture getCasingTexture() {
        return Textures.BlockIcons.getCasingTextureForId(getCasingTextureID());
    }

    protected void updateAllHatchTextures() {
        int textureID = getCasingTextureID();
        for (MTEHatch h : mSteamInputs) h.updateTexture(textureID);
        for (MTEHatch h : mSteamOutputs) h.updateTexture(textureID);
        for (MTEHatch h : mSteamInputFluids) h.updateTexture(textureID);
        for (MTEHatch h : mInputHatches) h.updateTexture(textureID);
        for (MTEHatch h : mOutputHatches) h.updateTexture(textureID);
        for (MTEHatch h : mInputBusses) h.updateTexture(textureID);
        for (MTEHatch h : mOutputBusses) h.updateTexture(textureID);
        if (mDualInputHatches != null) {
            for (IDualInputHatch dualHatch : mDualInputHatches) {
                if (dualHatch != null) dualHatch.updateTexture(textureID);
            }
        }
        SteamCoolingSupport.updateHatchTextures((ICoolingHatchHolder) this, textureID);
        PipelessSteamSupport.updateTextures(this, getCasingTextureID());
    }

    @Override
    public void onValueUpdate(byte aValue) {
        mSetTier = aValue;
    }

    @Override
    public byte getUpdateData() {
        return (byte) mSetTier;
    }

    @Override
    public IStructureDefinition<MTEVeinSteamPyrolyzer> getStructureDefinition() {
        if (STRUCTURE_DEFINITION == null) {
            final int bronzeCasingIndex = ((BlockCasings1) GregTechAPI.sBlockCasings1).getTextureIndex(10);

            STRUCTURE_DEFINITION = StructureDefinition.<MTEVeinSteamPyrolyzer>builder()
                .addShape(
                    STRUCTURE_PIECE_MAIN,
                    transpose(
                        new String[][] {
                            { "       ", "       ", "       ", "   E   ", "       ", "       ", "       " },
                            { "       ", "       ", "       ", "   E   ", "       ", "       ", "       " },
                            { "       ", "       ", "   E   ", "  EDE  ", "   E   ", "       ", "       " },
                            { "       ", "       ", "   E   ", "  EDE  ", "   E   ", "       ", "       " },
                            { "       ", "       ", "   D   ", "  DDD  ", "   D   ", "       ", "       " },
                            { "       ", "   ~   ", "  DDD  ", " CDDDC ", "  DDD  ", "   C   ", "       " },
                            { "   B   ", "  DBD  ", " DDDDD ", "BBDDDBB", " DDDDD ", "  DBD  ", "   B   " } }))
                .addElement(
                    'B',
                    ofChain(
                        buildHatchAdder(MTEVeinSteamPyrolyzer.class).anyOf(PipelessVent)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTEVeinSteamPyrolyzer.class).atLeast(PressureSteamInputHatch)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .shouldReject(t -> !t.mSteamInputFluids.isEmpty() && !t.mInputHatches.isEmpty())
                            .build(),
                        buildHatchAdder(MTEVeinSteamPyrolyzer.class).atLeast(GTSRHatchElement.SteamOutputBus)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTEVeinSteamPyrolyzer.class).atLeast(SteamCoolingHatch)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        onElementPass(
                            t -> t.mMechanicalCasingCount++,
                            onElementPass(
                                MTEVeinSteamPyrolyzer::onCasingAdded,
                                ofBlocksTiered(
                                    MTEVeinSteamPyrolyzer::getCasingTier,
                                    ImmutableList.of(
                                        Pair.of(GregTechAPI.sBlockCasings1, 10),
                                        Pair.of(GregTechAPI.sBlockCasings2, 0)),
                                    -1,
                                    (MTEVeinSteamPyrolyzer t, Integer tier) -> t.mSetTier = tier,
                                    (MTEVeinSteamPyrolyzer t) -> t.mSetTier)))))
                .addElement(
                    'C',
                    onElementPass(
                        MTEVeinSteamPyrolyzer::onCasingAdded,
                        ofBlocksTiered(
                            MTEVeinSteamPyrolyzer::getGearTier,
                            ImmutableList
                                .of(Pair.of(GregTechAPI.sBlockCasings2, 2), Pair.of(GregTechAPI.sBlockCasings2, 3)),
                            -1,
                            (MTEVeinSteamPyrolyzer t, Integer tier) -> { if (tier > t.mSetTier) t.mSetTier = tier; },
                            (MTEVeinSteamPyrolyzer t) -> t.mSetTier)))
                .addElement(
                    'D',
                    onElementPass(
                        MTEVeinSteamPyrolyzer::onCasingAdded,
                        ofBlocksTiered(
                            MTEVeinSteamPyrolyzer::getFireboxTier,
                            ImmutableList
                                .of(Pair.of(GregTechAPI.sBlockCasings3, 13), Pair.of(GregTechAPI.sBlockCasings3, 14)),
                            -1,
                            (MTEVeinSteamPyrolyzer t, Integer tier) -> { if (tier > t.mSetTier) t.mSetTier = tier; },
                            (MTEVeinSteamPyrolyzer t) -> t.mSetTier)))
                .addElement(
                    'E',
                    onElementPass(
                        MTEVeinSteamPyrolyzer::onCasingAdded,
                        ofBlocksTiered(
                            MTEVeinSteamPyrolyzer::getFrameTier,
                            ImmutableList.of(
                                Pair.of(GregTechAPI.sBlockFrames, Materials.Bronze.mMetaItemSubID),
                                Pair.of(GregTechAPI.sBlockFrames, Materials.Steel.mMetaItemSubID)),
                            -1,
                            (MTEVeinSteamPyrolyzer t, Integer tier) -> { if (tier > t.mSetTier) t.mSetTier = tier; },
                            (MTEVeinSteamPyrolyzer t) -> t.mSetTier)))
                .build();
        }
        return STRUCTURE_DEFINITION;
    }

    private void onCasingAdded() {
        mCountCasing++;
    }

    @Override
    public void construct(ItemStack stackSize, boolean hintsOnly) {
        buildPiece(STRUCTURE_PIECE_MAIN, stackSize, hintsOnly, HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);
    }

    @Override
    public int survivalConstruct(ItemStack stackSize, int elementBudget, ISurvivalBuildEnvironment env) {
        if (mMachine) return -1;
        return survivalBuildPiece(
            STRUCTURE_PIECE_MAIN,
            stackSize,
            HORIZONTAL_OFF_SET,
            VERTICAL_OFF_SET,
            DEPTH_OFF_SET,
            elementBudget,
            env,
            false,
            true);
    }

    @Override
    public void checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack, List<StructureError> errors) {
        mMechanicalCasingCount = 0;
        mCountCasing = 0;
        mSetTier = -1;

        if (!checkPiece(STRUCTURE_PIECE_MAIN, HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET, errors)) {
            mSetTier = -1;
            return;
        }
        if (mMechanicalCasingCount < MIN_MECHANICAL_CASINGS) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        if (mSetTier <= 0) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mSetTier = -1;
            return;
        }
        if ((mSteamInputFluids.size() + PipelessSteamSupport.count(this)) < 1 && mInputHatches.size() < 1
            && !GTSRHatchFluidAccess.hasWorkingFluidDualInput(mDualInputHatches)) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mSetTier = -1;
            return;
        }

        updateAllHatchTextures();
        mChipRangeBonus = getChipRangeBonus();
    }

    private int getChipRangeBonus() {
        ItemStack controllerStack = getControllerSlot();
        if (controllerStack == null) return 0;
        if (GTSRItemList.VeinPyrolyzerChipT3.isStackEqual(controllerStack, true, true)) return 7;
        if (GTSRItemList.VeinPyrolyzerChipT2.isStackEqual(controllerStack, true, true)) return 3;
        if (GTSRItemList.VeinPyrolyzerChipT1.isStackEqual(controllerStack, true, true)) return 1;
        return 0;
    }

    @Override
    public void stopMachine(ShutDownReason aReason) {
        mApplyFluidIncrease = false;
        super.stopMachine(aReason);
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        IGregTechTileEntity baseTE = getBaseMetaTileEntity();
        if (baseTE.getWorld().isRemote) return CheckRecipeResultRegistry.NO_RECIPE;

        int controllerChunkX = baseTE.getXCoord() >> 4;
        int controllerChunkZ = baseTE.getZCoord() >> 4;

        if (mLockedFluid == null) {
            FluidStack undergroundFluid = UndergroundOil.undergroundOilReadInformation(baseTE);
            if (undergroundFluid == null || undergroundFluid.getFluid() == null) {
                return CheckRecipeResultRegistry.NO_RECIPE;
            }
            mLockedFluid = undergroundFluid.getFluid();
            mLockedFluidName = mLockedFluid.getName();
        }

        int baseRange = 1;
        int chipBonus = getChipRangeBonus();
        mChipRangeBonus = chipBonus;
        int currentRange = baseRange + chipBonus;

        if (mChunkRange != currentRange) {
            mChunkRange = currentRange;
            mVeinChunks.clear();
        }

        if (mVeinChunks.isEmpty()) {
            FluidStack tOil = new FluidStack(mLockedFluid, 0);
            int xStart = Math.floorDiv(controllerChunkX, currentRange) * currentRange;
            int zStart = Math.floorDiv(controllerChunkZ, currentRange) * currentRange;
            for (int i = 0; i < currentRange; i++) {
                for (int j = 0; j < currentRange; j++) {
                    FluidStack tFluid = UndergroundOil.undergroundOil(baseTE.getWorld(), xStart + i, zStart + j, -1);
                    if (tFluid != null && tOil.isFluidEqual(tFluid) && tFluid.amount > 0) {
                        mVeinChunks.add(new ChunkCoordIntPair(xStart + i, zStart + j));
                    }
                }
            }
            if (mVeinChunks.isEmpty()) {
                return CheckRecipeResultRegistry.NO_RECIPE;
            }
        }

        if (mApplyFluidIncrease) {
            mApplyFluidIncrease = false;
            int increasePerOp = mSetTier == 2 ? 25000 : 10000;
            int capInternal = (mSetTier == 2 ? CAP_PER_OP_STEEL : CAP_PER_OP_BRONZE) * UndergroundOil.DIVIDER;
            int bugThreshold = BUG_THRESHOLD_PER_OP * UndergroundOil.DIVIDER;
            int totalIncreased = 0;
            for (Iterator<ChunkCoordIntPair> it = mVeinChunks.iterator(); it.hasNext();) {
                ChunkCoordIntPair chunk = it.next();
                UndergroundOilHelper.capFluidAmountIfBug(
                    baseTE.getWorld(),
                    chunk.chunkXPos,
                    chunk.chunkZPos,
                    capInternal,
                    bugThreshold);
                int actual = UndergroundOilHelper.increaseFluidAmount(
                    baseTE.getWorld(),
                    chunk.chunkXPos,
                    chunk.chunkZPos,
                    increasePerOp,
                    capInternal);
                totalIncreased += actual;
            }
            if (totalIncreased <= 0) {
                mVeinChunks.clear();
                return CheckRecipeResultRegistry.NO_RECIPE;
            }
        }

        int steamPerTick = mSetTier == 2 ? 200 : 50;
        int workTime = mSetTier == 2 ? 3600 : 7200;
        lEUt = -steamPerTick;
        mMaxProgresstime = workTime;
        // 必须显式置满效率：自定义 checkProcessing 不经过标准 processingLogic 流程的
        // mEfficiency 初始化（MTEMultiBlockBase 中仅该流程在配方启动时设效率），而父类
        // MTESteamMultiBlockBase.onRunningTick 按 -lEUt*10000/max(1000,mEfficiency) 扣蒸汽；
        // 不设置时效率长期 <=1000 导致 10 倍蒸汽消耗（钢 40000L/s），且缺汽反复
        // POWER_LOSS 停机将效率归零，永远完不成配方升不上效率，形成恶性循环
        mEfficiency = 10000;
        mEfficiencyIncrease = 10000;
        mOutputItems = emptyItemStackArray;
        mApplyFluidIncrease = true;
        updateSlots();
        return CheckRecipeResultRegistry.SUCCESSFUL;
    }

    @Override
    public int getMaxEfficiency(ItemStack aStack) {
        return 10000;
    }

    @Override
    public int getTierRecipes() {
        return 1;
    }

    @Override
    public boolean supportsPowerPanel() {
        return false;
    }

    @Override
    protected IIconContainer getInactiveOverlay() {
        return Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL;
    }

    @Override
    protected IIconContainer getActiveOverlay() {
        return Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL_ACTIVE;
    }

    // GT .265/.275/.277 的 MTESteamMultiBlockBase 均要求实现两个 glow overlay 钩子。
    // 无发光层使用 Textures.BlockIcons.VOID，为原生纹理构造器提供非 null 图标。
    @Override
    protected IIconContainer getActiveGlowOverlay() {
        return Textures.BlockIcons.VOID;
    }

    @Override
    protected IIconContainer getInactiveGlowOverlay() {
        return Textures.BlockIcons.VOID;
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        tt.addMachineType(StatCollector.translateToLocal("gtsr.tooltip.vein_pyrolyzer.type"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.vein_pyrolyzer.desc"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.vein_pyrolyzer.desc_2"))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.shared.steam_cost")
                    + EnumChatFormatting.WHITE
                    + " 1,000/4,000 L/s"
                    + EnumChatFormatting.GRAY
                    + " ("
                    + StatCollector.translateToLocal("gtsr.gui.tier.bronze")
                    + "/"
                    + StatCollector.translateToLocal("gtsr.gui.tier.steel")
                    + ")"
                    + EnumChatFormatting.RESET)
            .addInfo(
                EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.shared.superheated_quadruples"))
            .beginStructureBlock(7, 7, 7, false)
            .addCasingInfoMin(
                StatCollector.translateToLocal("gtsr.tooltip.shared.mechanical_casing"),
                MIN_MECHANICAL_CASINGS,
                false)
            .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.structure.VeinSteamPyrolyzer.hatches"))
            .addController(StatCollector.translateToLocal("gtsr.tooltip.vein_pyrolyzer.ctrl"))
            .addOtherStructurePart(
                StatCollector.translateToLocal("gtsr.tooltip.vein_pyrolyzer.steam_input"),
                StatCollector.translateToLocal("gtsr.tooltip.shared.any_casing"),
                1)
            .addStructureInfo("")
            .addStructureInfo(
                EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.gui.tier.bronze")
                    + EnumChatFormatting.DARK_PURPLE
                    + "/"
                    + EnumChatFormatting.BLUE
                    + StatCollector.translateToLocal("gtsr.gui.tier.steel")
                    + " "
                    + EnumChatFormatting.DARK_PURPLE
                    + StatCollector.translateToLocal("gtsr.gui.tier"))
            .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.casing"), 8, false)
            .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.gear_box"), 3, false)
            .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.frame"), 10, false)
            .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.firebox"), 33, false)
            .addStructureHint("gtsr.tooltip.shared.no_maintenance")
            .addStructureHint("gtsr.tooltip.vein_pyrolyzer.hint_bronze")
            .addInfo(GTSRUtils.getAddedByLine())
            .toolTipFinisher();
        return tt;
    }

    @Override
    protected IAlignmentLimits getInitialAlignmentLimits() {
        return (d, r, f) -> d.offsetY == 0 && r.isNotRotated() && !f.isVerticallyFliped();
    }

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        if (mLockedFluid != null) {
            aNBT.setString("mLockedFluid", mLockedFluid.getName());
        }
        aNBT.setInteger("mChunkRange", mChunkRange);
        aNBT.setInteger("mSetTier", mSetTier);
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        if (aNBT.hasKey("mLockedFluid")) {
            String fluidName = aNBT.getString("mLockedFluid");
            mLockedFluid = net.minecraftforge.fluids.FluidRegistry.getFluid(fluidName);
            if (mLockedFluid != null) mLockedFluidName = mLockedFluid.getName();
        }
        mChunkRange = aNBT.getInteger("mChunkRange");
        mSetTier = aNBT.getInteger("mSetTier");
    }

    public boolean hasSuperheatedSteamInHatch() {
        // v1.10.6：统一走 SteamCoolingSupport（mSteamInputFluids 本地罐 + mInputHatches 3参 drain 探测）
        return SteamCoolingSupport.hasSuperheatedSteam(this);
    }

    @Override
    protected void drawTexts(DynamicPositionedColumn screenElements, SlotWidget inventorySlot) {
        super.drawTexts(screenElements, inventorySlot);
        screenElements.widget(new FakeSyncWidget.IntegerSyncer(() -> mSetTier, val -> mSetTier = val))
            .widget(
                new FakeSyncWidget.BooleanSyncer(
                    this::hasSuperheatedSteamInHatch,
                    val -> mSuperheatedSteamForGui = val))
            .widget(new FakeSyncWidget.StringSyncer(() -> mLockedFluidName, val -> mLockedFluidName = val))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mChipRangeBonus, val -> mChipRangeBonus = val))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                        + EnumChatFormatting.GOLD
                        + (mSetTier == 2 ? StatCollector.translateToLocal("gtsr.gui.tier.steel")
                            : StatCollector.translateToLocal("gtsr.gui.tier.bronze"))))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.steam_type")
                        + EnumChatFormatting.YELLOW
                        + (mSuperheatedSteamForGui ? StatCollector.translateToLocal("gtsr.gui.steam_type.superheated")
                            : StatCollector.translateToLocal("gtsr.gui.steam_type.normal"))))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.vein_pyrolyzer.chip")
                        + EnumChatFormatting.GREEN
                        + (mChipRangeBonus >= 7 ? "T3(+7)"
                            : mChipRangeBonus >= 3 ? "T2(+3)"
                                : mChipRangeBonus >= 1 ? "T1(+1)" : StatCollector.translateToLocal("gtsr.gui.none"))))
            .widget(new TextWidget().setStringSupplier(() -> {
                if (mLockedFluidName.isEmpty()) {
                    return EnumChatFormatting.YELLOW
                        + StatCollector.translateToLocal("gtsr.gui.vein_pyrolyzer.target_fluid")
                        + EnumChatFormatting.LIGHT_PURPLE
                        + StatCollector.translateToLocal("gtsr.gui.none");
                }
                Fluid fluid = FluidRegistry.getFluid(mLockedFluidName);
                String localName = fluid != null ? fluid.getLocalizedName(new FluidStack(fluid, 0)) : mLockedFluidName;
                return EnumChatFormatting.YELLOW
                    + StatCollector.translateToLocal("gtsr.gui.vein_pyrolyzer.target_fluid")
                    + EnumChatFormatting.LIGHT_PURPLE
                    + localName;
            }));
    }

    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        return new com.miaokatze.gtsr.common.gui.MTEVeinSteamPyrolyzerGui(this);
    }

    @Override
    public String[] getInfoData() {
        if (!mMachine) {
            return new String[] {
                EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.vein_pyrolyzer.type"),
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building") };
        }
        String tierText = mSetTier == 2 ? StatCollector.translateToLocal("gtsr.gui.tier.steel")
            : StatCollector.translateToLocal("gtsr.gui.tier.bronze");
        String statusKey;
        EnumChatFormatting statusColor;
        if (mMaxProgresstime > 0) {
            statusKey = "gtsr.gui.status.running";
            statusColor = EnumChatFormatting.AQUA;
        } else {
            statusKey = "gtsr.gui.status.idle";
            statusColor = EnumChatFormatting.GRAY;
        }
        String steamType = hasSuperheatedSteamInHatch()
            ? StatCollector.translateToLocal("gtsr.gui.steam_type.superheated")
            : StatCollector.translateToLocal("gtsr.gui.steam_type.normal");
        return new String[] {
            EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.vein_pyrolyzer.type"),
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                + EnumChatFormatting.GOLD
                + tierText,
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.status")
                + " "
                + statusColor
                + StatCollector.translateToLocal(statusKey),
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.steam_type")
                + EnumChatFormatting.YELLOW
                + steamType };
    }
}
