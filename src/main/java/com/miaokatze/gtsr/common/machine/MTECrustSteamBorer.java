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
import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.SteamOutputBus;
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
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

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
import com.miaokatze.gtsr.common.api.progress.GTSRProgressBar;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.machine.base.VoidMinerUtilityShim;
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
import com.miaokatze.gtsr.common.workeffects.FireboxEffects;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import bwcrossmod.galacticgreg.VoidMinerUtility;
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
import gregtech.api.util.GTUtility;
import gregtech.api.util.ItemEjectionHelper;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.common.blocks.BlockCasings1;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

@IMetaTileEntity.SkipGenerateDescription
public class MTECrustSteamBorer extends MTESteamMultiBlockBase<MTECrustSteamBorer>
    implements ISurvivalConstructable, MachineVisualHost, FireboxEffects.Host, SteamFuelHost {

    @Override
    public boolean supportsBatchMode() {
        return true;
    }

    private final MachineVisualState machineVisualState = new MachineVisualState();

    // Only retained mechanical casings on hatch-replaceable positions count toward this minimum.
    private static final int REPLACEABLE_CASING_POSITIONS = 48;
    private static final int MIN_MECHANICAL_CASINGS = minimumCasings(REPLACEABLE_CASING_POSITIONS);
    private int mMechanicalCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int HORIZONTAL_OFF_SET = 4;
    private static final int VERTICAL_OFF_SET = 9;
    private static final int DEPTH_OFF_SET = 2;

    protected static final int STEAM_L_EUT = 100;
    public static final int WORK_TIME_TICKS = 500;
    public static final int STEAM_PER_SECOND = STEAM_L_EUT * 20;
    private static final int[] STEAM_RATE = { 100, 100, 450, 1_300, 3_000, 8_000 };
    private static final int[] COLD_TICKS = { 500, 500, 360, 270, 200, 140 };
    private static final int[] ORE_DRAWS = { 1, 1, 2, 4, 6, 10 };
    private final List<ItemStack> pendingOres = new ArrayList<>();
    private final List<ItemStack> pendingRemainderScratch = new ArrayList<>();
    private int paidDrawCount = 1;

    /**
     * Pure-Java gate for output-full hibernation: retries pending ore flushes at 20-tick boundaries
     * and only triggers {@code markDirty()} when at least one item actually moved.
     */
    public static final class OutputFlushGate {

        public static final int RETRY_INTERVAL_TICKS = 20;

        private OutputFlushGate() {}

        public static boolean shouldRetryFlush(long tick, boolean hasPending) {
            return hasPending && (tick % RETRY_INTERVAL_TICKS == 0L);
        }

        public static boolean didItemsMove(int totalBefore, int totalAfter) {
            return totalAfter < totalBefore;
        }
    }

    private static IStructureDefinition<MTECrustSteamBorer> STRUCTURE_DEFINITION = null;
    private static ReviewedStructure<MTECrustSteamBorer> REVIEWED_DEFINITION;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);

    protected int mCountCasing = 0;
    public int mSetTier = -1;
    protected VoidMinerUtility.DropMap dropMap = null;
    protected VoidMinerUtility.DropMap extraDropMap = null;

    public int mCurrentDimId = 0;
    public boolean canMineInCurrentDim = false;
    public String mLastOreName = "";

    /** 钻头热量 0-1（0%→100%）：运行升温 0.05%/s，停机降温 1%/s；100% 时配方时长减半（%20 节拍结算，同地热锅炉先例） */
    public double mHeat = 0.0d;
    private static final double HEAT_UP_PER_SECOND = 0.0005d;
    private static final double HEAT_DOWN_PER_SECOND = 0.01d;

    public MTECrustSteamBorer(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
    }

    public MTECrustSteamBorer(String aName) {
        super(aName);
    }

    /**
     * GTSR 进度词条收集钩子（mixin 惰性触发一次）：注册顺序 = GUI 终端显示顺序（蒸汽消耗 → 工作周期 → 热量）。
     * 不加 @Override：编译期 GT++ jar 无此方法，运行时由 mixin 注入后多态生效。
     */
    protected void gtsr$collectProgressEntries(GTSRProgressBar bar) {
        bar.registerEntry(
            GTSRProgressEntry.of(
                "steam_input",
                "gtsr.gui.crust_borer.steam_cost",
                "%,.0f L/s",
                EnumChatFormatting.RED,
                this::baseSteamPerSecond));
        bar.registerEntry(
            GTSRProgressEntry.of(
                "work_cycle",
                "gtsr.gui.crust_borer.work_cycle",
                "%.0fs",
                EnumChatFormatting.YELLOW,
                () -> baseCycleTicks() / 20.0));
        bar.registerEntry(
            GTSRProgressEntry
                .of("heat", "gtsr.gui.crust_borer.heat", "%.1f%%", EnumChatFormatting.GOLD, () -> mHeat * 100)
                .showZero());
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTECrustSteamBorer(mName);
    }

    @Override
    public String getMachineType() {
        return "蒸汽地壳钻探器";
    }

    @Override
    public int steamMaterialRank() {
        return mSetTier;
    }

    @Override
    public int steamCycleGroupKey() {
        return mCurrentDimId & Integer.MAX_VALUE;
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
    public static Integer getPipeTier(Block block, int meta) {
        return OrdinarySteamMaterials.pipeRank(block, meta);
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

    @Override
    public ITexture getCasingTexture() {
        return Textures.BlockIcons.getCasingTextureForId(getCasingTextureID());
    }

    public int baseSteamPerSecond() {
        return 20 * STEAM_RATE[OrdinarySteamMaterials.index(mSetTier)];
    }

    public int baseCycleTicks() {
        return (int) Math.max(1, Math.round(COLD_TICKS[OrdinarySteamMaterials.index(mSetTier)] * (1.0 - .5 * mHeat)));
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
        mSetTier = aValue >= 1 && aValue <= 6 ? aValue : -1;
    }

    @Override
    public byte getUpdateData() {
        return (byte) (mSetTier >= 1 && mSetTier <= 6 ? mSetTier : 0);
    }

    protected boolean hasSuperheatedSteamInHatch() {
        // v1.10.6：统一走 SteamCoolingSupport（mSteamInputFluids 本地罐 + mInputHatches 3参 drain 探测）
        return SteamCoolingSupport.hasSuperheatedSteam(this);
    }

    @Override
    public IStructureDefinition<MTECrustSteamBorer> getStructureDefinition() {
        if (STRUCTURE_DEFINITION == null) {
            final int bronzeCasingIndex = ((BlockCasings1) GregTechAPI.sBlockCasings1).getTextureIndex(10);

            STRUCTURE_DEFINITION = StructureDefinition.<MTECrustSteamBorer>builder()
                .addChannel(
                    "casing",
                    1,
                    OrdinarySteamMaterials.casingChoices()
                        .size())
                .addShape(
                    STRUCTURE_PIECE_MAIN,
                    transpose(
                        new String[][] {
                            { "         ", "         ", "         ", "         ", "    F    ", "         ", "         ",
                                "         ", "         " },
                            { "         ", "         ", "         ", "         ", "    F    ", "         ", "         ",
                                "         ", "         " },
                            { "         ", "         ", "         ", "         ", "    F    ", "         ", "         ",
                                "         ", "         " },
                            { "         ", "         ", "         ", "         ", "    F    ", "         ", "         ",
                                "         ", "         " },
                            { "         ", "         ", "         ", "    F    ", "   FCF   ", "    F    ", "         ",
                                "         ", "         " },
                            { "         ", "         ", "         ", "    F    ", "   FCF   ", "    F    ", "         ",
                                "         ", "         " },
                            { "         ", "         ", "         ", "    F    ", "   FCF   ", "    F    ", "         ",
                                "         ", "         " },
                            { "         ", "         ", "         ", "   EFE   ", "   FCF   ", "   EFE   ", "         ",
                                "         ", "         " },
                            { "         ", "         ", "  FD DF  ", "  DCBCD  ", "   BCB   ", "  DCBCD  ", "  FD DF  ",
                                "         ", "         " },
                            { "         ", "   B B   ", "  FB~BF  ", " BB   BB ", "  F C F  ", " BB   BB ", "  FBFBF  ",
                                "   B B   ", "         " },
                            { "   B B   ", "  BBBBB  ", " BFFFFFB ", "BBF   FBB", " BF C FB ", "BBF   FBB", " BFFFFFB ",
                                "  BBBBB  ", "   B B   " } }))
                .addElement(
                    'B',
                    ofChain(
                        buildHatchAdder(MTECrustSteamBorer.class).atLeast(PressureSteamInputHatch)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .shouldReject(t -> !t.mSteamInputFluids.isEmpty() && !t.mInputHatches.isEmpty())
                            .build(),
                        buildHatchAdder(MTECrustSteamBorer.class).atLeast(SteamOutputBus)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTECrustSteamBorer.class).atLeast(SteamCoolingHatch)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        onElementPass(
                            t -> t.mMechanicalCasingCount++,
                            onElementPass(
                                MTECrustSteamBorer::onCasingAdded,
                                withChannel(
                                    "casing",
                                    ofBlocksTiered(
                                        MTECrustSteamBorer::getCasingTier,
                                        OrdinarySteamMaterials.casingChoices(),
                                        -1,
                                        (MTECrustSteamBorer t, Integer tier) -> t.mSetTier = tier,
                                        (MTECrustSteamBorer t) -> t.mSetTier))))))
                .addElement(
                    'C',
                    onElementPass(
                        MTECrustSteamBorer::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTECrustSteamBorer::getPipeTier,
                                OrdinarySteamMaterials.pipeChoices(),
                                -1,
                                (MTECrustSteamBorer t, Integer tier) -> { if (tier > t.mSetTier) t.mSetTier = tier; },
                                (MTECrustSteamBorer t) -> t.mSetTier))))
                .addElement(
                    'D',
                    onElementPass(
                        MTECrustSteamBorer::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTECrustSteamBorer::getGearTier,
                                OrdinarySteamMaterials.gearChoices(),
                                -1,
                                (MTECrustSteamBorer t, Integer tier) -> { if (tier > t.mSetTier) t.mSetTier = tier; },
                                (MTECrustSteamBorer t) -> t.mSetTier))))
                .addElement(
                    'E',
                    onElementPass(
                        MTECrustSteamBorer::onCasingAdded,
                        FireboxEffects.element(
                            withChannel(
                                "casing",
                                ofBlocksTiered(
                                    MTECrustSteamBorer::getFireboxTier,
                                    OrdinarySteamMaterials.fireboxChoices(),
                                    -1,
                                    (MTECrustSteamBorer t, Integer tier) -> {
                                        if (tier > t.mSetTier) t.mSetTier = tier;
                                    },
                                    (MTECrustSteamBorer t) -> t.mSetTier)))))
                .addElement(
                    'F',
                    onElementPass(
                        MTECrustSteamBorer::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTECrustSteamBorer::getFrameTier,
                                OrdinarySteamMaterials.frameChoices(),
                                -1,
                                (MTECrustSteamBorer t, Integer tier) -> { if (tier > t.mSetTier) t.mSetTier = tier; },
                                (MTECrustSteamBorer t) -> t.mSetTier))))
                .build();
        }
        if (!ControllerRevision.isNew(mName)) return STRUCTURE_DEFINITION;
        if (REVIEWED_DEFINITION == null) {
            REVIEWED_DEFINITION = ReviewedStructure.create(
                ControllerRevision.CRUST_STEAM_BORER.designId(),
                STRUCTURE_DEFINITION,
                Collections.emptyMap(),
                borer -> borer.mSetTier);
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

        // 取消双注册后，蒸汽输出总线只在 mSteamOutputs 中，需要合并计数
        // v1.9.40 修复：输出数量 ==1 → >=1（蒸汽输入仓数量由结构 shouldReject 保证，此处仅要求存在）
        if (((this.mSteamInputFluids.size() + PipelessSteamSupport.count(this)) < 1 && this.mInputHatches.size() < 1
            && !GTSRHatchFluidAccess.hasWorkingFluidDualInput(mDualInputHatches))
            || (this.mOutputBusses.size() + this.mSteamOutputs.size()) < 1) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mSetTier = -1;
            return;
        }

        updateAllHatchTextures();
    }

    @Override
    public void onFirstTick(IGregTechTileEntity aBaseMetaTileEntity) {
        super.onFirstTick(aBaseMetaTileEntity);
        mCurrentDimId = getBaseMetaTileEntity().getWorld().provider.dimensionId;
        canMineInCurrentDim = isValidDimension(mCurrentDimId);
        if (canMineInCurrentDim) {
            calculateDropMap();
        }
    }

    protected boolean isValidDimension(int dimId) {
        return dimId == 0 || dimId == -1;
    }

    protected void calculateDropMap() {
        String dimName = VoidMinerUtilityShim.dimIdToName(mCurrentDimId);
        if (dimName == null) {
            dropMap = new VoidMinerUtility.DropMap();
            extraDropMap = new VoidMinerUtility.DropMap();
            return;
        }
        dropMap = VoidMinerUtilityShim.getDropMap(dimName);
        extraDropMap = VoidMinerUtilityShim.getExtraDropMap(dimName);
        dropMap.isDistributionCached(extraDropMap);
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        if (aBaseMetaTileEntity.isServerSide() && mMachine
            && OutputFlushGate.shouldRetryFlush(aTick, !pendingOres.isEmpty())) {
            flushPaidOres();
        }
        super.onPostTick(aBaseMetaTileEntity, aTick);
        machineVisualState.observe(this, aTick, mMachine, mProgresstime, mMaxProgresstime, true);
        if (aTick % 20 != 0) return;
        // 配方完成同 tick 会立即重启新配方，重启 tick 存在 1 tick 的 mMaxProgresstime==0 空窗，
        // 机器实际连续运行，不应视为停机（同 MTELargeGeothermalSteamBoiler 先例）
        boolean isRunning = mMaxProgresstime > 0;
        if (isRunning) {
            mHeat = Math.min(1.0d, mHeat + HEAT_UP_PER_SECOND);
        } else {
            mHeat = Math.max(0.0d, mHeat - HEAT_DOWN_PER_SECOND);
        }
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        if (!pendingOres.isEmpty()) return CheckRecipeResultRegistry.ITEM_OUTPUT_FULL;
        if (!canMineInCurrentDim) {
            return CheckRecipeResultRegistry.NO_RECIPE;
        }

        if (getTotalSteamStored() > 0) {
            int material = OrdinarySteamMaterials.index(mSetTier);
            lEUt = -STEAM_RATE[material];
            mMaxProgresstime = baseCycleTicks();
            paidDrawCount = ORE_DRAWS[material];
            // 显式置满效率：自定义 checkProcessing 不经标准流程的 mEfficiency 初始化，
            // 父类 onRunningTick 按 -lEUt*10000/max(1000,mEfficiency) 扣蒸汽，
            // 效率 <=1000 时 10 倍消耗且缺汽停机归零效率形成恶性循环（同热解机 bug）
            mEfficiency = 10000;
            mEfficiencyIncrease = 10000;
            mOutputItems = emptyItemStackArray;
            updateSlots();
            return CheckRecipeResultRegistry.SUCCESSFUL;
        }

        return CheckRecipeResultRegistry.NO_RECIPE;
    }

    @Override
    protected void outputAfterRecipe() {
        boolean added = false;
        if (dropMap != null && dropMap.getTotalWeight() > 0) {
            for (int draw = 0; draw < paidDrawCount; draw++) {
                GTUtility.ItemId oreId = dropMap.nextOre();
                ItemStack ore = oreId == null ? null : oreId.getItemStack();
                if (ore == null) continue;
                pendingOres.add(ore);
                mLastOreName = ore.getDisplayName();
                added = true;
            }
        }
        paidDrawCount = 1;
        boolean flushed = flushPaidOres();
        if (added && !flushed) markDirty();
    }

    private boolean flushPaidOres() {
        if (pendingOres.isEmpty()) return false;
        var output = new ItemEjectionHelper(this);
        pendingRemainderScratch.clear();
        int totalBefore = 0;
        int totalAfter = 0;
        for (int i = 0, n = pendingOres.size(); i < n; i++) {
            ItemStack paid = pendingOres.get(i);
            totalBefore += paid.stackSize;
            ItemStack copy = paid.copy();
            output.ejectStack(copy);
            if (copy.stackSize > 0) {
                totalAfter += copy.stackSize;
                pendingRemainderScratch.add(copy);
            }
        }
        if (!OutputFlushGate.didItemsMove(totalBefore, totalAfter)) {
            pendingRemainderScratch.clear();
            return false;
        }
        output.commit();
        pendingOres.clear();
        pendingOres.addAll(pendingRemainderScratch);
        pendingRemainderScratch.clear();
        markDirty();
        return true;
    }

    @Override
    public int getMaxEfficiency(ItemStack aStack) {
        return 10000;
    }

    @Override
    public int getTierRecipes() {
        return 0;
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
        tt.addMachineType(StatCollector.translateToLocal("gtsr.tooltip.crust_borer.type"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.crust_borer.desc"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.crust_borer.desc_2"))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.shared.steam_cost")
                    + EnumChatFormatting.WHITE
                    + " 2000 L/s")
            .addInfo(
                EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.shared.superheated_quadruples"))
            .addInfo(GTSRUtils.getAddedByLine());
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.CRUST_STEAM_BORER)) {
            tt.beginStructureBlock(9, 11, 9, false)
                .addCasingInfoMin(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.mechanical_casing"),
                    MIN_MECHANICAL_CASINGS,
                    false)
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.structure.CrustSteamBorer.hatches"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.structurelib.ordinary_steam_material_levels"))
                .addController(StatCollector.translateToLocal("gtsr.tooltip.crust_borer.ctrl"))
                .addOutputBus(StatCollector.translateToLocal("gtsr.tooltip.crust_borer.output_bus"), 1)
                .addOtherStructurePart(
                    StatCollector.translateToLocal("gtsr.tooltip.crust_borer.steam_input"),
                    StatCollector.translateToLocal("gtsr.tooltip.shared.any_casing"),
                    1)
                .addStructureInfo("")
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.casing"), 48, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.frame"), 43, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.gear_box"), 8, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.pipe"), 11, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.firebox"), 4, false)
                .addStructureInfo(
                    EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.shared.parallel")
                        + ": "
                        + EnumChatFormatting.GOLD
                        + "1")
                .addSubChannelUsage(GTSRStructureChannels.CASING)
                .addStructureHint("gtsr.tooltip.shared.no_maintenance")
                .addStructureHint("gtsr.tooltip.shared.optional_cooling");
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
        aNBT.setDouble("mHeat", mHeat);
        aNBT.setInteger("mCurrentDimId", mCurrentDimId);
        aNBT.setBoolean("canMineInCurrentDim", canMineInCurrentDim);
        aNBT.setString("mLastOreName", mLastOreName);
        aNBT.setInteger("mSetTier", mSetTier);
        aNBT.setInteger("gtsrPaidBorerDraws", paidDrawCount);
        var ores = new NBTTagList();
        for (ItemStack ore : pendingOres) ores.appendTag(ore.writeToNBT(new NBTTagCompound()));
        if (ores.tagCount() > 0) aNBT.setTag("gtsrPendingBorerOres", ores);
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        mCurrentDimId = aNBT.getInteger("mCurrentDimId");
        canMineInCurrentDim = aNBT.getBoolean("canMineInCurrentDim");
        mLastOreName = aNBT.getString("mLastOreName");
        mSetTier = aNBT.hasKey("mSetTier") ? aNBT.getInteger("mSetTier") : -1;
        paidDrawCount = Math.max(1, Math.min(ORE_DRAWS[5], aNBT.getInteger("gtsrPaidBorerDraws")));
        pendingOres.clear();
        NBTTagList ores = aNBT.getTagList("gtsrPendingBorerOres", 10);
        for (int index = 0; index < Math.min(ORE_DRAWS[5], ores.tagCount()); index++) {
            ItemStack ore = ItemStack.loadItemStackFromNBT(ores.getCompoundTagAt(index));
            if (ore != null && ore.stackSize > 0) pendingOres.add(ore);
        }
        mHeat = aNBT.hasKey("mHeat") ? aNBT.getDouble("mHeat") : 0.0d;
        if (canMineInCurrentDim) {
            calculateDropMap();
        }
    }

    @Deprecated
    @Override
    protected void drawTexts(DynamicPositionedColumn screenElements, SlotWidget inventorySlot) {
        super.drawTexts(screenElements, inventorySlot);
        screenElements
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                        + EnumChatFormatting.GOLD
                        + OrdinarySteamMaterials.displayName(mSetTier)))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mSetTier, val -> mSetTier = val))
            .widget(new TextWidget().setStringSupplier(() -> {
                String statusText;
                if (!canMineInCurrentDim) {
                    statusText = EnumChatFormatting.RED
                        + StatCollector.translateToLocal("gtsr.gui.crust_borer.invalid_dim");
                } else if (mMaxProgresstime <= 0) {
                    statusText = EnumChatFormatting.YELLOW
                        + StatCollector.translateToLocal("gtsr.gui.crust_borer.no_steam");
                } else {
                    statusText = EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.gui.status.running");
                }
                return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.status") + statusText;
            }))
            .widget(new FakeSyncWidget.BooleanSyncer(() -> canMineInCurrentDim, val -> canMineInCurrentDim = val))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mMaxProgresstime, val -> mMaxProgresstime = val))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.crust_borer.dimension")
                        + (canMineInCurrentDim ? EnumChatFormatting.GREEN + String.valueOf(mCurrentDimId)
                            : EnumChatFormatting.RED
                                + StatCollector.translateToLocal("gtsr.gui.crust_borer.invalid_dim"))))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mCurrentDimId, val -> mCurrentDimId = val))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.crust_borer.mining")
                        + (mLastOreName != null && !mLastOreName.isEmpty() ? EnumChatFormatting.GREEN + mLastOreName
                            : EnumChatFormatting.GRAY + StatCollector.translateToLocal("gtsr.gui.none"))))
            .widget(new FakeSyncWidget.StringSyncer(() -> mLastOreName, val -> mLastOreName = val))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.crust_borer.steam_cost")
                        + EnumChatFormatting.RED
                        + NumberFormatUtil.formatNumber(baseSteamPerSecond())
                        + " L/s"))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.crust_borer.work_cycle")
                        + EnumChatFormatting.YELLOW
                        + (baseCycleTicks() / 20.0)
                        + "s"));
    }

    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        return new com.miaokatze.gtsr.common.gui.MTECrustSteamBorerGui(this);
    }

    @Override
    public String[] getInfoData() {
        if (!mMachine) {
            return new String[] {
                EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.crust_borer.type"),
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building") };
        }
        String dimInfo = canMineInCurrentDim ? EnumChatFormatting.GREEN + String.valueOf(mCurrentDimId)
            : EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.crust_borer.invalid_dim");
        String oreInfo = mLastOreName != null && !mLastOreName.isEmpty() ? EnumChatFormatting.GREEN + mLastOreName
            : EnumChatFormatting.GRAY + StatCollector.translateToLocal("gtsr.gui.none");
        boolean boosted = hasSuperheatedSteamInHatch();
        int workTime = boosted ? baseCycleTicks() / 4 : baseCycleTicks();
        String statusText;
        if (!canMineInCurrentDim) {
            statusText = EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.crust_borer.invalid_dim");
        } else if (getTotalSteamStored() <= 0) {
            statusText = EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.crust_borer.no_steam");
        } else {
            statusText = EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.gui.status.running");
        }
        return new String[] { EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.crust_borer.type"),
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                + EnumChatFormatting.GOLD
                + StatCollector.translateToLocal("gtsr.gui.tier.bronze"),
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.status") + statusText,
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.crust_borer.dimension") + dimInfo,
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.crust_borer.mining") + oreInfo,
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.crust_borer.steam_cost")
                + EnumChatFormatting.RED
                + NumberFormatUtil.formatNumber(baseSteamPerSecond())
                + " L/s",
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.crust_borer.work_cycle")
                + EnumChatFormatting.YELLOW
                + (workTime / 20)
                + "s",
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.crust_borer.heat")
                + EnumChatFormatting.GOLD
                + String.format("%.1f%%", mHeat * 100) };
    }

    @Override
    public MachineVisualState visualState() {
        return machineVisualState;
    }

    @Override
    public MachineVisualDefinition visualDefinition() {
        return MachineVisualDefinition.get("crust_steam_borer");
    }

    @Override
    public boolean needsClientTick() {
        return true;
    }

    @Override
    protected void incrementProgressTime() {
        super.incrementProgressTime();
        machineVisualState.advanced(getBaseMetaTileEntity().getTimer());
    }
}
