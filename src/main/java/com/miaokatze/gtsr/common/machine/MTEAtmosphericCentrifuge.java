// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlocksTiered;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.onElementPass;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.withChannel;
import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.PressureSteamInputHatch;
import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.SteamCoolingHatch;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.minimumCasings;
import static gregtech.api.enums.HatchElement.InputHatch;
import static gregtech.api.enums.HatchElement.OutputHatch;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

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
import com.miaokatze.gtsr.api.compat.GTVersionCompat;
import com.miaokatze.gtsr.api.compat.ICoolingHatchHolder;
import com.miaokatze.gtsr.api.compat.SteamCoolingSupport;
import com.miaokatze.gtsr.api.recipe.GTSRRecipeMaps;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressBar;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.machine.base.MTESteamCoolingHatch;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;
import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.steam.SteamFuelHost;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.GTSRStructureChannels;
import com.miaokatze.gtsr.common.structure.OrdinarySteamMaterials;
import com.miaokatze.gtsr.common.structure.ReviewedStructure;
import com.miaokatze.gtsr.common.structure.ReviewedStructure.Offsets;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IIconContainer;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.logic.ProcessingLogic;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.objects.overclockdescriber.OverclockDescriber;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.common.blocks.BlockCasings1;
import gregtech.common.blocks.ItemMachines;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

@IMetaTileEntity.SkipGenerateDescription
public class MTEAtmosphericCentrifuge extends MTESteamMultiBlockBase<MTEAtmosphericCentrifuge>
    implements ISurvivalConstructable, MachineVisualHost, SteamFuelHost {

    @Override
    public boolean supportsBatchMode() {
        return true;
    }

    private static final int[] PARALLEL = { 4, 16, 32, 48, 72, 112 };
    private static final int[] ORDINARY_TICKS = { 1_000, 1_000, 600, 360, 200, 100 };
    private static final int[] ORDINARY_STEAM = { 25, 25, 54, 100, 220, 480 };
    private static final int[] RARE_AIR_TICKS = { 40_000, 40_000, 26_000, 16_000, 8_800, 4_800 };
    private static final int[] RARE_STEAM = { 250, 250, 480, 900, 1_800, 3_500 };

    private final MachineVisualState machineVisualState = new MachineVisualState();
    private boolean mMotionShape;

    // Only retained mechanical casings on hatch-replaceable positions count toward this minimum.
    private static final int REPLACEABLE_CASING_POSITIONS = 89;
    private static final int MIN_MECHANICAL_CASINGS = minimumCasings(REPLACEABLE_CASING_POSITIONS);
    private int mMechanicalCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int HORIZONTAL_OFF_SET = 3;
    private static final int VERTICAL_OFF_SET = 2;
    private static final int DEPTH_OFF_SET = 0;

    private static IStructureDefinition<MTEAtmosphericCentrifuge> STRUCTURE_DEFINITION = null;
    private static ReviewedStructure<MTEAtmosphericCentrifuge> REVIEWED_DEFINITION;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);

    public int mSetTier = -1;
    protected int mCasingCount = 0;

    public MTEAtmosphericCentrifuge(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
    }

    public MTEAtmosphericCentrifuge(String aName) {
        super(aName);
    }

    /**
     * GTSR 进度词条收集钩子（mixin 惰性触发一次）：注册顺序 = GUI 终端显示顺序（并行数）。
     * 不加 @Override：编译期 GT++ jar 无此方法，运行时由 mixin 注入后多态生效。
     */
    protected void gtsr$collectProgressEntries(GTSRProgressBar bar) {
        bar.registerEntry(
            GTSRProgressEntry
                .of("parallel", "gtsr.gui.parallel", "%.0f", EnumChatFormatting.GOLD, () -> getMaxParallelRecipes()));
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEAtmosphericCentrifuge(mName);
    }

    @Override
    public String getMachineType() {
        return "大气离心机";
    }

    @Override
    public int steamMaterialRank() {
        return mSetTier;
    }

    @Override
    public long steamWorkMillis(int nativeDuration) {
        return ((SteamRecipeProcessingLogic) processingLogic).workMillis(nativeDuration);
    }

    @Override
    public SteamFuel steamPlannedRecipeFuel() {
        return ((SteamRecipeProcessingLogic) processingLogic).plannedFuel();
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
    public IStructureDefinition<MTEAtmosphericCentrifuge> getStructureDefinition() {
        if (STRUCTURE_DEFINITION == null) {
            final int bronzeCasingIndex = ((BlockCasings1) GregTechAPI.sBlockCasings1).getTextureIndex(10);

            STRUCTURE_DEFINITION = StructureDefinition.<MTEAtmosphericCentrifuge>builder()
                .addChannel(
                    "casing",
                    1,
                    OrdinarySteamMaterials.casingChoices()
                        .size())
                .addShape(
                    STRUCTURE_PIECE_MAIN,
                    transpose(
                        new String[][] {
                            { " EBBBE ", "EBBBBBE", "BBBBBBB", "BBBBBBB", "BBBBBBB", "EBBBBBE", " EBBBE " },
                            { " EDDDE ", "ED   DE", "D     D", "D  C  D", "D     D", "ED   DE", " EDDDE " },
                            { " EB~BE ", "EB C BE", "B  C  B", "BCCCCCB", "B  C  B", "EB C BE", " EBBBE " },
                            { " EBBBE ", "EBBBBBE", "BBBBBBB", "BBBBBBB", "BBBBBBB", "EBBBBBE", " EBBBE " } }))
                .addShape(
                    "motion",
                    transpose(
                        MachineVisualDefinition.get("atmospheric_centrifuge")
                            .shapeLayers()))
                .addElement(
                    'B',
                    ofChain(
                        buildHatchAdder(MTEAtmosphericCentrifuge.class).atLeast(PressureSteamInputHatch)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .shouldReject(t -> !t.mSteamInputFluids.isEmpty() && !t.mInputHatches.isEmpty())
                            .build(),
                        buildHatchAdder(MTEAtmosphericCentrifuge.class).atLeast(InputHatch, OutputHatch)
                            .hatchItemFilterAnd(
                                t -> stack -> !(ItemMachines.getMetaTileEntity(stack) instanceof MTESteamCoolingHatch))
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTEAtmosphericCentrifuge.class).atLeast(SteamCoolingHatch)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        onElementPass(
                            t -> t.mMechanicalCasingCount++,
                            onElementPass(
                                MTEAtmosphericCentrifuge::onCasingAdded,
                                withChannel(
                                    "casing",
                                    ofBlocksTiered(
                                        MTEAtmosphericCentrifuge::getCasingTier,
                                        OrdinarySteamMaterials.casingChoices(),
                                        -1,

                                        (MTEAtmosphericCentrifuge t, Integer tier) -> {
                                            if (tier > t.mSetTier) t.mSetTier = tier;
                                        },
                                        (MTEAtmosphericCentrifuge t) -> t.mSetTier))))))
                .addElement(
                    'C',
                    onElementPass(
                        MTEAtmosphericCentrifuge::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTEAtmosphericCentrifuge::getGearTier,
                                OrdinarySteamMaterials.gearChoices(),
                                -1,
                                (MTEAtmosphericCentrifuge t, Integer tier) -> {
                                    if (tier > t.mSetTier) t.mSetTier = tier;
                                },
                                (MTEAtmosphericCentrifuge t) -> t.mSetTier))))
                .addElement(
                    'D',
                    onElementPass(
                        MTEAtmosphericCentrifuge::onCasingAdded,
                        // 防爆玻璃：三版共用 GregTechAPI.sBlockGlass1 meta10，现有门面直接读取
                        ofBlock(GTVersionCompat.getReinforcedGlassBlock(), GTVersionCompat.getReinforcedGlassMeta())))
                .addElement(
                    'E',
                    onElementPass(
                        MTEAtmosphericCentrifuge::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTEAtmosphericCentrifuge::getFrameTier,
                                OrdinarySteamMaterials.frameChoices(),
                                -1,
                                (MTEAtmosphericCentrifuge t, Integer tier) -> {
                                    if (tier > t.mSetTier) t.mSetTier = tier;
                                },
                                (MTEAtmosphericCentrifuge t) -> t.mSetTier))))
                .build();
        }
        if (!ControllerRevision.isNew(mName)) return STRUCTURE_DEFINITION;
        if (REVIEWED_DEFINITION == null) {
            REVIEWED_DEFINITION = ReviewedStructure.create(
                ControllerRevision.ATMOSPHERIC_CENTRIFUGE.designId(),
                STRUCTURE_DEFINITION,
                Collections.emptyMap(),
                t -> t.mSetTier,
                MTEAtmosphericCentrifuge::onCasingAdded);
        }
        return REVIEWED_DEFINITION;
    }

    private Offsets mainOffsets() {
        return getStructureDefinition() instanceof ReviewedStructure<?>reviewed ? reviewed.offsets(STRUCTURE_PIECE_MAIN)
            : LEGACY_OFFSETS;
    }

    private void onCasingAdded() {
        mCasingCount++;
    }

    @Override
    public void construct(ItemStack stackSize, boolean hintsOnly) {
        if (ControllerRevision.isNew(mName)) {
            Offsets offsets = mainOffsets();
            buildPiece(STRUCTURE_PIECE_MAIN, stackSize, hintsOnly, offsets.a(), offsets.b(), offsets.c());
            return;
        }
        buildPiece("motion", stackSize, hintsOnly, 4, 3, 0);
    }

    @Override
    public int survivalConstruct(ItemStack stackSize, int elementBudget, ISurvivalBuildEnvironment env) {
        if (mMachine) return -1;
        if (ControllerRevision.isNew(mName)) {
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
        // A failed legacy-shape fallback clears the motion piece's hatch quotas between build passes.
        clearHatches();
        mMechanicalCasingCount = 0;
        mSetTier = -1;
        mCasingCount = 0;
        checkPiece("motion", 4, 3, 0, new ArrayList<>());
        return survivalBuildPiece("motion", stackSize, 4, 3, 0, elementBudget, env, false, true);
    }

    @Override
    public void checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack, List<StructureError> errors) {
        mMechanicalCasingCount = 0;
        mSetTier = -1;
        mCasingCount = 0;
        if (ControllerRevision.isNew(mName)) {
            Offsets offsets = mainOffsets();
            mMotionShape = checkPiece(STRUCTURE_PIECE_MAIN, offsets.a(), offsets.b(), offsets.c(), errors);
            if (!mMotionShape) {
                mSetTier = -1;
                return;
            }
        } else {
            mMotionShape = checkPiece("motion", 4, 3, 0, new ArrayList<>());
            if (!mMotionShape) {
                // A failed candidate pass may have collected partial hatch/casing facts.
                clearHatches();
                mMechanicalCasingCount = 0;
                mSetTier = -1;
                mCasingCount = 0;
                if (!checkPiece(STRUCTURE_PIECE_MAIN, HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET, errors)) {
                    mSetTier = -1;
                    return;
                }
            }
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
        if ((mSteamInputFluids.isEmpty() && PipelessSteamSupport.count(this) == 0) && mInputHatches.isEmpty()
            && !GTSRHatchFluidAccess.hasWorkingFluidDualInput(mDualInputHatches)) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mSetTier = -1;
            return;
        }
        if (mInputHatches.size() > 10) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mSetTier = -1;
            return;
        }
        if (mOutputHatches.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mSetTier = -1;
            return;
        }
        if (mOutputHatches.size() > 10) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mSetTier = -1;
            return;
        }
        updateAllHatchTextures();
    }

    @Override
    public RecipeMap<?> getRecipeMap() {
        return GTSRRecipeMaps.atmosphericCentrifugeRecipes;
    }

    @Override
    public OverclockDescriber getOverclockDescriber() {
        return null;
    }

    @Override
    protected boolean canUseControllerSlotForRecipe() {
        return false;
    }

    public boolean hasRareGasChip() {
        ItemStack stack = getControllerSlot();
        return stack != null && GTSRItemList.RareGasSeparationChip.isStackEqual(stack, true, true);
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        CheckRecipeResult result = super.checkProcessing();
        if (!result.wasSuccessful()) return result;

        // v1.7.29 修复：移除手动 VoidProtectionHelper 二次检查（v1.7.26 遗留的 dead code）。
        // 本类调用 super.checkProcessing() 且 override createProcessingLogic() + setMaxParallelSupplier，
        // vanilla ParallelHelper（doCheckRecipe 内部）已基于 voidingMode 做了完整的流体输出预检查：
        // - VOID_NONE：输出仓满时 super.checkProcessing() 已返回 FLUID_OUTPUT_FULL，根本到不了这里
        // - VOID_FLUID/VOID_ALL：预检查跳过，super.checkProcessing() 返回 SUCCESSFUL，机器持续运作，
        // 多余流体由 vanilla FluidEjectionHelper 自动销毁
        // 此处重复检查会与 vanilla 判定不同步（setMaxParallel(1) 与实际并行 4/16 不一致），
        // 虽然当前使用 setMachine(this) 与 vanilla 判定一致不会引发 bug，但属于冗余 dead code，
        // 存在被未来维护者误改（如改回 setMachine(this, false, true)）而引入 bug 的风险。
        // 与 v1.7.28 修复 MTEAmmoniaPlant 保持一致。

        return result;
    }

    @Override
    public int getMaxParallelRecipes() {
        return PARALLEL[OrdinarySteamMaterials.index(mSetTier)];
    }

    private static boolean isRareGasRecipe(GTRecipe recipe) {
        return recipe.mFluidOutputs != null && recipe.mFluidOutputs.length > 3;
    }

    @Override
    protected ProcessingLogic createProcessingLogic() {
        return new SteamRecipeProcessingLogic(this, this::getAllSteamStacks) {

            @Nonnull
            @Override
            protected CheckRecipeResult validateRecipe(@Nonnull GTRecipe recipe) {
                boolean chipMode = mSetTier >= 2 && hasRareGasChip();
                return isRareGasRecipe(recipe) == chipMode ? super.validateRecipe(recipe)
                    : CheckRecipeResultRegistry.NO_RECIPE;
            }

            @Override
            protected long baseWorkMillis(GTRecipe recipe) {
                int material = OrdinarySteamMaterials.index(mSetTier);
                // Preserve the 1:2 duration relationship of the Nether-air and the ordinary-air rare routes.
                return isRareGasRecipe(recipe)
                    ? Math.max(1L, 1000L * RARE_AIR_TICKS[material] * recipe.mDuration / RARE_AIR_TICKS[0])
                    : 1000L * ORDINARY_TICKS[material];
            }

            @Override
            protected double steamPerParallel(GTRecipe recipe) {
                int material = OrdinarySteamMaterials.index(mSetTier);
                return isRareGasRecipe(recipe) ? -RARE_STEAM[material] : -ORDINARY_STEAM[material];
            }

            @Override
            protected long calculatorRecipeEUt(GTRecipe recipe) {
                return (long) steamPerParallel(recipe);
            }
        }.setMaxParallelSupplier(this::getTrueParallel);
    }

    @Override
    public int getTierRecipes() {
        return 0;
    }

    @Override
    public int getMaxEfficiency(ItemStack aStack) {
        return 10000;
    }

    @Override
    public boolean supportsPowerPanel() {
        return false;
    }

    @Override
    protected IIconContainer getInactiveOverlay() {
        return Textures.BlockIcons.OVERLAY_FRONT_STEAM_CENTRIFUGE;
    }

    @Override
    protected IIconContainer getActiveOverlay() {
        return Textures.BlockIcons.OVERLAY_FRONT_STEAM_CENTRIFUGE_ACTIVE;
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
        tt.addMachineType(StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.type"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.desc"))
            .addInfo(
                EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.desc_2"))
            .addInfo(
                EnumChatFormatting.GRAY
                    + StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.chip_info.1")
                    + " "
                    + EnumChatFormatting.YELLOW
                    + StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.chip_info.2")
                    + EnumChatFormatting.GRAY
                    + StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.chip_info.3"))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.shared.steam_cost")
                    + EnumChatFormatting.WHITE
                    + " 25–480 / 250–3500 L/t"
                    + EnumChatFormatting.GRAY
                    + " ("
                    + StatCollector.translateToLocal("gtsr.gui.tier.base")
                    + "/"
                    + StatCollector.translateToLocal("gtsr.gui.tier.rare_gas")
                    + ")")
            .addInfo(
                EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.shared.superheated_quadruples"))
            .addInfo(GTSRUtils.getAddedByLine());
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.ATMOSPHERIC_CENTRIFUGE)) {
            tt.beginStructureBlock(
                visualDefinition().size(0),
                visualDefinition().size(1),
                visualDefinition().size(2),
                false)
                .addCasingInfoMin(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.mechanical_casing"),
                    MIN_MECHANICAL_CASINGS,
                    false)
                .addStructureInfo(
                    StatCollector.translateToLocal("gtsr.tooltip.structure.AtmosphericCentrifuge.hatches"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.structurelib.ordinary_steam_material_levels"))
                .addController(StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.ctrl"))
                .addInputHatch(StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.input_hatch"), 1)
                .addOutputHatch(StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.output_hatch"), 1)
                .addOtherStructurePart(
                    StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.steam_input"),
                    StatCollector.translateToLocal("gtsr.tooltip.shared.any_casing"),
                    1)
                .addStructureInfo(
                    EnumChatFormatting.LIGHT_PURPLE
                        + StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.mega_air_hint"))
                .addStructureInfo("")
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.casing"),
                    visualDefinition().countToken('B'),
                    false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.gear_box"),
                    visualDefinition().countToken('C'),
                    false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.frame"),
                    visualDefinition().countToken('E'),
                    false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.reinforced_glass"),
                    visualDefinition().countToken('D'),
                    false)
                .addStructureInfo(
                    StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.legacy_structure"))
                .addSubChannelUsage(GTSRStructureChannels.CASING)
                .addStructureInfo(
                    EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.shared.parallel")
                        + ": "
                        + EnumChatFormatting.GOLD
                        + "4"
                        + EnumChatFormatting.GRAY
                        + " ("
                        + StatCollector.translateToLocal("gtsr.gui.tier.bronze")
                        + ")"
                        + EnumChatFormatting.GOLD
                        + "/16"
                        + EnumChatFormatting.GRAY
                        + " ("
                        + StatCollector.translateToLocal("gtsr.gui.tier.steel")
                        + ")")
                .addStructureInfo("")
                .addOtherStructurePart(
                    StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.chip"),
                    StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.chip_desc"))
                .addStructureHint("gtsr.tooltip.shared.no_maintenance")
                .addStructureHint("gtsr.tooltip.atmospheric_centrifuge.optional_cooling");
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
        aNBT.setInteger("mSetTier", mSetTier);
        ((SteamRecipeProcessingLogic) processingLogic).saveWork(aNBT, mMaxProgresstime);
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        mSetTier = aNBT.getInteger("mSetTier");
        ((SteamRecipeProcessingLogic) processingLogic).loadWork(aNBT);
    }

    public boolean hasSuperheatedSteamInHatch() {
        // v1.10.6：统一走 SteamCoolingSupport（mSteamInputFluids 本地罐 + mInputHatches 3参 drain 探测）
        return SteamCoolingSupport.hasSuperheatedSteam(this);
    }

    @Override
    protected void drawTexts(DynamicPositionedColumn screenElements, SlotWidget inventorySlot) {
        super.drawTexts(screenElements, inventorySlot);
        screenElements.widget(new TextWidget().setStringSupplier(() -> {
            String tierText = OrdinarySteamMaterials.displayName(mSetTier);
            return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                + EnumChatFormatting.GOLD
                + tierText
                + EnumChatFormatting.RESET;
        }))
            .widget(new TextWidget().setStringSupplier(() -> {
                String steamType = hasSuperheatedSteamInHatch()
                    ? StatCollector.translateToLocal("gtsr.gui.steam_type.superheated")
                    : StatCollector.translateToLocal("gtsr.gui.steam_type.normal");
                return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.steam_type")
                    + EnumChatFormatting.YELLOW
                    + steamType
                    + EnumChatFormatting.RESET;
            }))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.parallel")
                        + EnumChatFormatting.YELLOW
                        + getMaxParallelRecipes()
                        + EnumChatFormatting.RESET))
            .widget(new TextWidget().setStringSupplier(() -> {
                boolean hasChip = hasRareGasChip();
                if (hasChip && mSetTier < 2) {
                    return EnumChatFormatting.YELLOW
                        + StatCollector.translateToLocal("gtsr.gui.atmospheric_centrifuge.chip")
                        + EnumChatFormatting.RED
                        + StatCollector.translateToLocal("gtsr.gui.atmospheric_centrifuge.need_steel")
                        + EnumChatFormatting.RESET;
                }
                return EnumChatFormatting.YELLOW
                    + StatCollector.translateToLocal("gtsr.gui.atmospheric_centrifuge.chip")
                    + (hasChip ? EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.gui.installed")
                        : EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.not_installed"))
                    + EnumChatFormatting.RESET;
            }))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mSetTier, val -> mSetTier = val));
    }

    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        return new com.miaokatze.gtsr.common.gui.MTEAtmosphericCentrifugeGui(this);
    }

    @Override
    public String[] getInfoData() {
        if (!mMachine) {
            return new String[] {
                EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.type"),
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building") };
        }
        String tierText = OrdinarySteamMaterials.displayName(mSetTier);
        String steamType = hasSuperheatedSteamInHatch()
            ? StatCollector.translateToLocal("gtsr.gui.steam_type.superheated")
            : StatCollector.translateToLocal("gtsr.gui.steam_type.normal");
        return new String[] {
            EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.atmospheric_centrifuge.type"),
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                + EnumChatFormatting.GOLD
                + tierText,
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.steam_type")
                + EnumChatFormatting.YELLOW
                + steamType,
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.parallel")
                + EnumChatFormatting.YELLOW
                + getMaxParallelRecipes(),
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.atmospheric_centrifuge.chip")
                + (hasRareGasChip() && mSetTier < 2
                    ? EnumChatFormatting.RED
                        + StatCollector.translateToLocal("gtsr.gui.atmospheric_centrifuge.need_steel")
                    : hasRareGasChip() ? EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.gui.installed")
                        : EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.not_installed")) };
    }

    @Override
    public MachineVisualState visualState() {
        return machineVisualState;
    }

    @Override
    public MachineVisualDefinition visualDefinition() {
        return MachineVisualDefinition.get("atmospheric_centrifuge");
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

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        super.onPostTick(aBaseMetaTileEntity, aTick);
        machineVisualState.observe(this, aTick, mMachine, mProgresstime, mMaxProgresstime, mMotionShape);
    }
}
