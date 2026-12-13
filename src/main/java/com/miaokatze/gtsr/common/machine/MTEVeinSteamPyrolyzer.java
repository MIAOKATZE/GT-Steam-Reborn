// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlocksTiered;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.onElementPass;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.withChannel;
import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.PressureSteamInputHatch;
import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.SteamCoolingHatch;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.minimumCasings;
import static gregtech.api.enums.GTValues.emptyItemStackArray;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.Collections;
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

import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;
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
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.GTSRHatchElement;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;
import com.miaokatze.gtsr.common.steam.SteamFuelHost;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.GTSRStructureChannels;
import com.miaokatze.gtsr.common.structure.OrdinarySteamMaterials;
import com.miaokatze.gtsr.common.structure.ReviewedStructure;
import com.miaokatze.gtsr.common.structure.ReviewedStructure.Offsets;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.common.util.UndergroundOilHelper;
import com.miaokatze.gtsr.common.workeffects.FireboxEffects;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import gregtech.api.GregTechAPI;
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
import gregtech.common.tileentities.machines.IDualInputHatch;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

@IMetaTileEntity.SkipGenerateDescription
public class MTEVeinSteamPyrolyzer extends MTESteamMultiBlockBase<MTEVeinSteamPyrolyzer>
    implements ISurvivalConstructable, MachineVisualHost, FireboxEffects.Host, SteamFuelHost {

    @Override
    public boolean supportsBatchMode() {
        return true;
    }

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

    // 探测时显示的每抽升数是 GT 内部储量除以 UndergroundOil.DIVIDER。
    private static final int[] CAP_PER_OP = { 500, 2_000, 3_000, 6_000, 12_000, 20_000 };
    private static final int MAX_VEIN_AMOUNT = CAP_PER_OP[CAP_PER_OP.length - 1] * UndergroundOil.DIVIDER;
    private static final int[] INCREASE_PER_OP = { 2, 5, 8, 12, 18, 28 };
    private static final int[] CYCLE_TICKS = { 7_200, 3_600, 2_850, 2_200, 1_650, 1_200 };
    private static final int[] STEAM_RATE = { 50, 200, 430, 840, 1_720, 3_800 };

    private static IStructureDefinition<MTEVeinSteamPyrolyzer> STRUCTURE_DEFINITION = null;
    private static ReviewedStructure<MTEVeinSteamPyrolyzer> REVIEWED_DEFINITION;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);

    private Fluid mLockedFluid = null;
    private final ArrayList<ChunkCoordIntPair> mVeinChunks = new ArrayList<>();
    private int mChunkRange = -1;

    protected int mCountCasing = 0;
    public int mSetTier = -1;

    private boolean mApplyFluidIncrease = false;
    private int paidRefillTier;
    private boolean lastRefillExhausted;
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
    public int steamMaterialRank() {
        return mSetTier;
    }

    @Override
    public int steamCycleGroupKey() {
        return Math.max(0, mChunkRange);
    }

    @Override
    public boolean isHighPressure() {
        return mSetTier >= 2 && mSetTier <= 6;
    }

    @Nullable
    public static Integer getCasingTier(Block block, int meta) {
        return OrdinarySteamMaterials.casingRank(block, meta);
    }

    @Nullable
    public static Integer getGearTier(Block block, int meta) {
        return OrdinarySteamMaterials.gearRank(block, meta);
    }

    @Nullable
    public static Integer getFireboxTier(Block block, int meta) {
        return OrdinarySteamMaterials.fireboxRank(block, meta);
    }

    @Nullable
    public static Integer getFrameTier(Block block, int meta) {
        return OrdinarySteamMaterials.frameRank(block, meta);
    }

    protected int getCasingTextureID() {
        return OrdinarySteamMaterials.casingTexture(mSetTier);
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
                .addChannel(
                    "casing",
                    1,
                    OrdinarySteamMaterials.casingChoices()
                        .size())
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
                                withChannel(
                                    "casing",
                                    ofBlocksTiered(
                                        MTEVeinSteamPyrolyzer::getCasingTier,
                                        OrdinarySteamMaterials.casingChoices(),
                                        -1,
                                        (MTEVeinSteamPyrolyzer t, Integer tier) -> t.mSetTier = tier,
                                        (MTEVeinSteamPyrolyzer t) -> t.mSetTier))))))
                .addElement(
                    'C',
                    onElementPass(
                        MTEVeinSteamPyrolyzer::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTEVeinSteamPyrolyzer::getGearTier,
                                OrdinarySteamMaterials.gearChoices(),
                                -1,
                                (MTEVeinSteamPyrolyzer t, Integer tier) -> {
                                    if (tier > t.mSetTier) t.mSetTier = tier;
                                },
                                (MTEVeinSteamPyrolyzer t) -> t.mSetTier))))
                .addElement(
                    'D',
                    onElementPass(
                        MTEVeinSteamPyrolyzer::onCasingAdded,
                        FireboxEffects.element(
                            withChannel(
                                "casing",
                                ofBlocksTiered(
                                    MTEVeinSteamPyrolyzer::getFireboxTier,
                                    OrdinarySteamMaterials.fireboxChoices(),
                                    -1,
                                    (MTEVeinSteamPyrolyzer t, Integer tier) -> {
                                        if (tier > t.mSetTier) t.mSetTier = tier;
                                    },
                                    (MTEVeinSteamPyrolyzer t) -> t.mSetTier)))))
                .addElement(
                    'E',
                    onElementPass(
                        MTEVeinSteamPyrolyzer::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTEVeinSteamPyrolyzer::getFrameTier,
                                OrdinarySteamMaterials.frameChoices(),
                                -1,
                                (MTEVeinSteamPyrolyzer t, Integer tier) -> {
                                    if (tier > t.mSetTier) t.mSetTier = tier;
                                },
                                (MTEVeinSteamPyrolyzer t) -> t.mSetTier))))
                .build();
        }
        if (!ControllerRevision.isNew(mName)) return STRUCTURE_DEFINITION;
        if (REVIEWED_DEFINITION == null) {
            REVIEWED_DEFINITION = ReviewedStructure.create(
                ControllerRevision.VEIN_STEAM_PYROLYZER.designId(),
                STRUCTURE_DEFINITION,
                Collections.emptyMap(),
                t -> t.mSetTier);
        }
        return REVIEWED_DEFINITION;
    }

    private Offsets mainOffsets() {
        return getStructureDefinition() instanceof ReviewedStructure<?>reviewed ? reviewed.offsets(STRUCTURE_PIECE_MAIN)
            : LEGACY_OFFSETS;
    }

    private void onCasingAdded() {
        mCountCasing++;
    }

    @Override
    public void construct(ItemStack stackSize, boolean hintsOnly) {
        Offsets offsets = mainOffsets();
        buildPiece(STRUCTURE_PIECE_MAIN, stackSize, hintsOnly, offsets.a(), offsets.b(), offsets.c());
    }

    @Override
    public int survivalConstruct(ItemStack stackSize, int elementBudget, ISurvivalBuildEnvironment env) {
        if (mMachine) return -1;
        Offsets offsets = mainOffsets();
        return survivalBuildPiece(
            STRUCTURE_PIECE_MAIN,
            stackSize,
            offsets.a(),
            offsets.b(),
            offsets.c(),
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

        Offsets offsets = mainOffsets();
        if (!checkPiece(STRUCTURE_PIECE_MAIN, offsets.a(), offsets.b(), offsets.c(), errors)) {
            mSetTier = -1;
            return;
        }
        int requiredCasings = minimumCasings(getStructureDefinition(), STRUCTURE_PIECE_MAIN, MIN_MECHANICAL_CASINGS);
        if (mMechanicalCasingCount < requiredCasings) {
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

        if (lastRefillExhausted) {
            lastRefillExhausted = false;
            return CheckRecipeResultRegistry.NO_RECIPE;
        }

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

        if (mVeinChunks.isEmpty()) findVeinChunks(baseTE, currentRange);
        if (mVeinChunks.isEmpty()) return CheckRecipeResultRegistry.NO_RECIPE;

        int material = OrdinarySteamMaterials.index(mSetTier);
        lEUt = -STEAM_RATE[material];
        mMaxProgresstime = CYCLE_TICKS[material];
        // 必须显式置满效率：自定义 checkProcessing 不经过标准 processingLogic 流程的
        // mEfficiency 初始化（MTEMultiBlockBase 中仅该流程在配方启动时设效率），而父类
        // MTESteamMultiBlockBase.onRunningTick 按 -lEUt*10000/max(1000,mEfficiency) 扣蒸汽；
        // 不设置时效率长期 <=1000 导致 10 倍蒸汽消耗（钢 40000L/s），且缺汽反复
        // POWER_LOSS 停机将效率归零，永远完不成配方升不上效率，形成恶性循环
        mEfficiency = 10000;
        mEfficiencyIncrease = 10000;
        mOutputItems = emptyItemStackArray;
        mApplyFluidIncrease = true;
        paidRefillTier = mSetTier;
        updateSlots();
        return CheckRecipeResultRegistry.SUCCESSFUL;
    }

    private void findVeinChunks(IGregTechTileEntity base, int range) {
        if (mLockedFluid == null || range < 1 || range > 8) return;
        int xStart = Math.floorDiv(base.getXCoord() >> 4, range) * range;
        int zStart = Math.floorDiv(base.getZCoord() >> 4, range) * range;
        for (int x = xStart; x < xStart + range; x++) {
            for (int z = zStart; z < zStart + range; z++) {
                FluidStack fluid = UndergroundOil.undergroundOil(base.getWorld(), x, z, -1);
                if (fluid != null && fluid.getFluid() == mLockedFluid && fluid.amount > 0) {
                    mVeinChunks.add(new ChunkCoordIntPair(x, z));
                }
            }
        }
    }

    @Override
    protected void outputAfterRecipe() {
        if (!mApplyFluidIncrease) return;
        mApplyFluidIncrease = false;
        IGregTechTileEntity base = getBaseMetaTileEntity();
        if (mVeinChunks.isEmpty()) findVeinChunks(base, mChunkRange);
        int material = OrdinarySteamMaterials.index(paidRefillTier);
        int limit = CAP_PER_OP[material] * UndergroundOil.DIVIDER;
        int increase = INCREASE_PER_OP[material] * UndergroundOil.DIVIDER;
        int total = 0;
        for (ChunkCoordIntPair chunk : mVeinChunks) {
            int x = chunk.chunkXPos, z = chunk.chunkZPos;
            if (UndergroundOilHelper.getFluidType(base.getWorld(), x, z) != mLockedFluid) continue;
            UndergroundOilHelper.capFluidAmountIfBug(base.getWorld(), x, z, MAX_VEIN_AMOUNT, MAX_VEIN_AMOUNT);
            total += UndergroundOilHelper.increaseFluidAmount(base.getWorld(), x, z, increase, limit);
        }
        lastRefillExhausted = total == 0;
        if (lastRefillExhausted) mVeinChunks.clear();
        markDirty();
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
            .addInfo(
                StatCollector.translateToLocalFormatted(
                    "gtsr.tooltip.vein_pyrolyzer.capacity",
                    NumberFormatUtil.formatNumber(CAP_PER_OP[0]),
                    NumberFormatUtil.formatNumber(CAP_PER_OP[CAP_PER_OP.length - 1])))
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
            .addInfo(GTSRUtils.getAddedByLine());
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.VEIN_STEAM_PYROLYZER)) {
            tt.beginStructureBlock(7, 7, 7, false)
                .addCasingInfoMin(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.mechanical_casing"),
                    MIN_MECHANICAL_CASINGS,
                    false)
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.structure.VeinSteamPyrolyzer.hatches"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.structurelib.ordinary_steam_material_levels"))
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
                .addSubChannelUsage(GTSRStructureChannels.CASING)
                .addStructureHint("gtsr.tooltip.shared.no_maintenance")
                .addStructureHint("gtsr.tooltip.vein_pyrolyzer.hint_bronze");
        }
        return tt.toolTipFinisher();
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
        aNBT.setBoolean("gtsrPaidVeinPending", mApplyFluidIncrease);
        aNBT.setInteger("gtsrPaidVeinTier", paidRefillTier);
        if (mApplyFluidIncrease && !mVeinChunks.isEmpty()) {
            int[] chunks = new int[2 * mVeinChunks.size()];
            for (int i = 0; i < mVeinChunks.size(); i++) {
                ChunkCoordIntPair chunk = mVeinChunks.get(i);
                chunks[2 * i] = chunk.chunkXPos;
                chunks[2 * i + 1] = chunk.chunkZPos;
            }
            aNBT.setIntArray("gtsrPaidVeinChunks", chunks);
        }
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
        mApplyFluidIncrease = aNBT.hasKey("gtsrPaidVeinPending") ? aNBT.getBoolean("gtsrPaidVeinPending")
            : mMaxProgresstime > 0;
        paidRefillTier = aNBT.hasKey("gtsrPaidVeinTier") ? aNBT.getInteger("gtsrPaidVeinTier") : mSetTier;
        mVeinChunks.clear();
        int[] chunks = aNBT.getIntArray("gtsrPaidVeinChunks");
        for (int i = 0; i + 1 < Math.min(chunks.length, 128); i += 2) {
            var chunk = new ChunkCoordIntPair(chunks[i], chunks[i + 1]);
            if (!mVeinChunks.contains(chunk)) mVeinChunks.add(chunk);
        }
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
                        + (OrdinarySteamMaterials.displayName(mSetTier))))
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
        String tierText = OrdinarySteamMaterials.displayName(mSetTier);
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
