// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlocksTiered;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.onElementPass;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.withChannel;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.minimumCasings;
import static gregtech.api.enums.HatchElement.OutputHatch;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import com.google.common.collect.ImmutableList;
import com.gtnewhorizon.structurelib.alignment.IAlignmentLimits;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizons.modularui.common.widget.DynamicPositionedColumn;
import com.gtnewhorizons.modularui.common.widget.FakeSyncWidget;
import com.gtnewhorizons.modularui.common.widget.SlotWidget;
import com.gtnewhorizons.modularui.common.widget.TextWidget;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.gui.MTELargeCokeOvenGui;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRMultiBlockBase;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.GTSRStructureChannels;
import com.miaokatze.gtsr.common.structure.OrdinarySteamMaterials;
import com.miaokatze.gtsr.common.structure.ReviewedStructure;
import com.miaokatze.gtsr.common.structure.ReviewedStructure.Offsets;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.common.workeffects.FireboxEffects;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IHatchElement;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.logic.ProcessingLogic;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.FluidEjectionHelper;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.IGTHatchAdder;
import gregtech.api.util.ItemEjectionHelper;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.api.util.OverclockCalculator;
import gregtech.api.util.ParallelHelper;
import gregtech.common.blocks.BlockCasings1;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;
import gregtech.common.tileentities.machines.IDualInputHatch;

@IMetaTileEntity.SkipGenerateDescription
public class MTELargeCokeOven extends MTEGTSRMultiBlockBase<MTELargeCokeOven>
    implements IConstructable, ISurvivalConstructable, MachineVisualHost, FireboxEffects.Host {

    @Override
    public boolean supportsBatchMode() {
        return true;
    }

    private static final MachineVisualDefinition WORK_VISUAL = MachineVisualDefinition
        .effects("large_coke_oven", -1, -1, 0, 6, 6, 3);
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

    private static final int TICKS_PER_SECOND = 20;
    private static final int TIER_UNKNOWN = -1;
    private static final int TIER_STEEL = 2;
    private static final String OUTPUT_PROTECTION_NBT_KEY = "gtsr.cokeOutputProtection";

    // 热量以 1.0 表示满温；配方仅在启动时采样。
    private static final double HEAT_UP_PER_SECOND = 0.0001d; // 运行中：+0.01%/s
    private static final double HEAT_DOWN_PER_SECOND = 0.001d; // 停机时：-0.1%/s
    // 各等级并行数上限
    private static final int[] PARALLEL = { 24, 64, 96, 144, 216, 320 };
    private static final double[] COLD_DURATION = { 1, .75, .67, .58, .49, .40 };
    private static final double[] HOT_DURATION = { .50, .25, .23, .20, .17, .14 };
    private static final double STEEL_DURATION_REDUCTION = 0.25d;
    private static final double MAX_HEAT_DURATION_REDUCTION = 0.50d;
    private static final double MAX_TOTAL_DURATION_REDUCTION = 0.75d;

    public double mHeat = 0.0d;
    // 默认值 -1 表示「未确定」，与 checkMachine() 中的重置值一致。
    // 客户端在收到第一次 onValueUpdate 之前会保持该值，
    // 此时 getCasingTextureID() 返回等级1（青铜）贴图，避免显示错误的等级2底材。
    public int mTier = -1;
    private int mCachedParallel = PARALLEL[0];
    private final List<ItemStack> pendingItems = new ArrayList<>();
    private final List<FluidStack> pendingFluids = new ArrayList<>();
    private int activeBatchParallel;
    private int completedBatchParallel = -1;

    // v1.9.39 修复：样板输入仓（MTEHatchCraftingInputME/Slave，implements IDualInputHatch）重定向到
    // mDualInputHatches（仿 GT5U addInputBusToMachineList）。此前裸 instanceof 会把样板仓收进
    // mInputBusses，随后被 GT5U getAllStoredInputs 对 CraftingInputME 的显式跳过逻辑忽略，
    // 导致样板输入静默失效（结构能成型、配方永不消耗）。
    @Override
    public boolean addInputBusToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (aTileEntity == null) return false;
        IMetaTileEntity aMetaTileEntity = aTileEntity.getMetaTileEntity();
        if (aMetaTileEntity == null) return false;
        if (aMetaTileEntity instanceof IDualInputHatch dualHatch) {
            dualHatch.updateTexture(aBaseCasingIndex);
            dualHatch.updateCraftingIcon(this.getMachineCraftingIcon());
            if (!mDualInputHatches.contains(dualHatch)) {
                addIfSmartInput(aMetaTileEntity);
                mDualInputHatches.add(dualHatch);
            }
            return true;
        }
        if (aMetaTileEntity instanceof MTEHatchInputBus hatch) {
            addIfSmartInput(hatch);
            hatch.mRecipeMap = getRecipeMap();
            hatch.updateTexture(aBaseCasingIndex);
            return mInputBusses.add(hatch);
        }
        return false;
    }

    @Override
    public boolean addOutputBusToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (aTileEntity == null) return false;
        IMetaTileEntity aMetaTileEntity = aTileEntity.getMetaTileEntity();
        if (aMetaTileEntity == null) return false;
        if (aMetaTileEntity instanceof MTEHatchOutputBus hatch) {
            addIfSmartInput(hatch);
            hatch.updateTexture(aBaseCasingIndex);
            return mOutputBusses.add(hatch);
        }
        return false;
    }

    /** The local adders also accept steam buses, unlike the standard GT bus elements. */
    private enum CokeOvenHatchElement implements IHatchElement<MTELargeCokeOven> {

        InputBus(MTELargeCokeOven::addInputBusToMachineList, MTEHatchInputBus.class),
        OutputBus(MTELargeCokeOven::addOutputBusToMachineList, MTEHatchOutputBus.class);

        private final IGTHatchAdder<MTELargeCokeOven> adder;
        private final List<Class<? extends IMetaTileEntity>> classes;

        @SafeVarargs
        CokeOvenHatchElement(IGTHatchAdder<MTELargeCokeOven> adder, Class<? extends IMetaTileEntity>... classes) {
            this.adder = adder;
            this.classes = ImmutableList.copyOf(classes);
        }

        @Override
        public IGTHatchAdder<? super MTELargeCokeOven> adder() {
            return adder;
        }

        @Override
        public List<? extends Class<? extends IMetaTileEntity>> mteClasses() {
            return classes;
        }

        @Override
        public long count(MTELargeCokeOven t) {
            return this == InputBus ? t.mInputBusses.size() + t.mDualInputHatches.size() : t.mOutputBusses.size();
        }

        @Override
        public String getDescriptionLangKey() {
            return this == InputBus ? "GT5U.MBTT.InputBus" : "GT5U.MBTT.OutputBus";
        }

        @Override
        public String getDisplayName() {
            return StatCollector.translateToLocal(getDescriptionLangKey());
        }
    }

    // Only retained mechanical casings on hatch-replaceable positions count toward this minimum.
    private static final int REPLACEABLE_CASING_POSITIONS = 39;
    private static final int MIN_MECHANICAL_CASINGS = minimumCasings(REPLACEABLE_CASING_POSITIONS);
    private int mMechanicalCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int HORIZONTAL_OFF_SET = 1;
    private static final int VERTICAL_OFF_SET = 5;
    private static final int DEPTH_OFF_SET = 0;
    private static IStructureDefinition<MTELargeCokeOven> STRUCTURE_DEFINITION = null;
    private static ReviewedStructure<MTELargeCokeOven> REVIEWED_DEFINITION;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);

    public MTELargeCokeOven(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
        registerProgressEntries();
    }

    public MTELargeCokeOven(String aName) {
        super(aName);
        registerProgressEntries();
    }

    // GTSR 进度词条：注册顺序 = GUI 终端显示顺序（炉温；状态/配方时长/并行为文本行保留在 GUI）
    private void registerProgressEntries() {
        registerEntry(
            "temperature",
            "gtsr.gui.coke_oven.temperature",
            "%.1f%%",
            EnumChatFormatting.RED,
            () -> getHeat() * 100.0d);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTELargeCokeOven(mName);
    }

    @Override
    public boolean getDefaultHasMaintenanceChecks() {
        return false;
    }

    @Override
    public boolean shouldDisplayCheckRecipeResult() {
        return true;
    }

    @Override
    public boolean showRecipeTextInGUI() {
        return true;
    }

    @Override
    public boolean supportsVoidProtection() {
        return true;
    }

    @Override
    public RecipeMap<?> getRecipeMap() {
        // 切换为 GT5U 原版焦炉配方表（同 MTECokeOven.java）
        // 包含煤炭→焦煤、煤块→焦煤块、原木→木炭、甘蔗/仙人掌等共8个配方
        return RecipeMaps.cokeOvenRecipes;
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

    @Override
    public IStructureDefinition<MTELargeCokeOven> getStructureDefinition() {
        if (STRUCTURE_DEFINITION == null) STRUCTURE_DEFINITION = createStructureDefinition();
        if (!ControllerRevision.isNew(mName)) return STRUCTURE_DEFINITION;
        if (REVIEWED_DEFINITION == null) {
            REVIEWED_DEFINITION = ReviewedStructure.create(
                ControllerRevision.LARGE_COKE_OVEN.designId(),
                STRUCTURE_DEFINITION,
                Collections.emptyMap(),
                t -> t.mTier);
        }
        return REVIEWED_DEFINITION;
    }

    private Offsets mainOffsets() {
        return getStructureDefinition() instanceof ReviewedStructure<?>reviewed ? reviewed.offsets(STRUCTURE_PIECE_MAIN)
            : LEGACY_OFFSETS;
    }

    /** All tiered parts share one material rank. */
    private static IStructureDefinition<MTELargeCokeOven> createStructureDefinition() {
        final int bronzeCasingIndex = ((BlockCasings1) GregTechAPI.sBlockCasings1).getTextureIndex(10);

        return StructureDefinition.<MTELargeCokeOven>builder()
            .addChannel(
                "casing",
                1,
                OrdinarySteamMaterials.casingChoices()
                    .size())
            .addShape(
                STRUCTURE_PIECE_MAIN,
                transpose(
                    new String[][] { { "   GFFF", "    F F", "   GFFF" }, { "   GFFF", "    F F", "   GFFF" },
                        { "BBBGFFF", "BBBBF F", "BBBGFFF" }, { "BBBGFFF", "BCCCC F", "BBBGFFF" },
                        { "BBBGFFF", "BCCCC F", "BBBGFFF" }, { "B~BGFFF", "BCCCC F", "BBBGFFF" },
                        { "BBBGEEE", "BBBDEEE", "BBBGEEE" } }))
            .addElement(
                'B',
                ofChain(
                    buildHatchAdder(MTELargeCokeOven.class)
                        .atLeast(CokeOvenHatchElement.InputBus, CokeOvenHatchElement.OutputBus)
                        .casingIndex(bronzeCasingIndex)
                        .hint(1)
                        .build(),
                    buildHatchAdder(MTELargeCokeOven.class).atLeast(OutputHatch)
                        .casingIndex(bronzeCasingIndex)
                        .hint(1)
                        .build(),
                    onElementPass(
                        t -> t.mMechanicalCasingCount++,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTELargeCokeOven::getCasingTier,
                                OrdinarySteamMaterials.casingChoices(),
                                -1,
                                (MTELargeCokeOven t, Integer tier) -> t.mTier = tier,
                                (MTELargeCokeOven t) -> t.mTier)))))
            .addElement(
                'C',
                withChannel(
                    "casing",
                    ofBlocksTiered(
                        MTELargeCokeOven::getPipeTier,
                        OrdinarySteamMaterials.pipeChoices(),
                        -1,
                        (MTELargeCokeOven t, Integer tier) -> { if (tier > t.mTier) t.mTier = tier; },
                        (MTELargeCokeOven t) -> t.mTier)))
            .addElement(
                'D',
                withChannel(
                    "casing",
                    ofBlocksTiered(
                        MTELargeCokeOven::getGearTier,
                        OrdinarySteamMaterials.gearChoices(),
                        -1,
                        (MTELargeCokeOven t, Integer tier) -> { if (tier > t.mTier) t.mTier = tier; },
                        (MTELargeCokeOven t) -> t.mTier)))
            .addElement(
                'E',
                FireboxEffects.element(
                    withChannel(
                        "casing",
                        ofBlocksTiered(
                            MTELargeCokeOven::getFireboxTier,
                            OrdinarySteamMaterials.fireboxChoices(),
                            -1,
                            (MTELargeCokeOven t, Integer tier) -> { if (tier > t.mTier) t.mTier = tier; },
                            (MTELargeCokeOven t) -> t.mTier))))
            .addElement('F', ofBlock(GregTechAPI.sBlockCasings4, 15))
            .addElement(
                'G',
                withChannel(
                    "casing",
                    ofBlocksTiered(
                        MTELargeCokeOven::getFrameTier,
                        OrdinarySteamMaterials.frameChoices(),
                        -1,
                        (MTELargeCokeOven t, Integer tier) -> { if (tier > t.mTier) t.mTier = tier; },
                        (MTELargeCokeOven t) -> t.mTier)))
            .build();
    }

    private void updateHatchTexture() {
        int textureID = getCasingTextureID();
        for (MTEHatch h : mInputBusses) h.updateTexture(textureID);
        for (MTEHatch h : mOutputBusses) h.updateTexture(textureID);
        for (MTEHatch h : mOutputHatches) h.updateTexture(textureID);
        // v1.9.41 修复：补 mDualInputHatches（样板仓经自定义 adder 重定向至此），
        // 此前 tier2 时样板仓底材停滞青铜
        if (mDualInputHatches != null) {
            for (IDualInputHatch dualHatch : mDualInputHatches) {
                if (dualHatch != null) dualHatch.updateTexture(textureID);
            }
        }
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        tt.addMachineType(StatCollector.translateToLocal("gtsr.tooltip.coke_oven.type"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.coke_oven.desc"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.coke_oven.desc_2"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.coke_oven.desc2"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.coke_oven.desc3"))
            .addSeparator()
            .addInfo(EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.coke_oven.formula"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.coke_oven.accel"))
            .addInfo(GTSRUtils.getAddedByLine());
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.LARGE_COKE_OVEN)) {
            tt.beginStructureBlock(7, 7, 3, true)
                .addCasingInfoMin(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.mechanical_casing"),
                    MIN_MECHANICAL_CASINGS,
                    false)
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.structure.LargeCokeOven.hatches"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.structurelib.ordinary_steam_material_levels"))
                .addController(StatCollector.translateToLocal("gtsr.tooltip.coke_oven.ctrl"))
                .addInputBus(StatCollector.translateToLocal("gtsr.tooltip.coke_oven.input_bus"), 1)
                .addOutputBus(StatCollector.translateToLocal("gtsr.tooltip.coke_oven.output_bus"), 1)
                .addOutputHatch(StatCollector.translateToLocal("gtsr.tooltip.coke_oven.output_hatch"), 1)
                .addStructureInfo("")
                .addStructureInfo(
                    EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.shared.bronze_steel_tier"))
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.casing"), 39, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.firebox"), 9, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.pipe"), 12, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.gear_box"), 1, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.frame"), 14, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.firebrick"), 45, false)
                .addStructureInfo(
                    EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.coke_oven.parallel"))
                .addSubChannelUsage(GTSRStructureChannels.CASING)
                .addStructureHint("gtsr.tooltip.shared.no_maintenance");
        }
        return tt.toolTipFinisher();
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
        // Note: checkStructure() already calls clearHatches() before calling checkMachine(),
        // so we must NOT call clearHatches() here again, otherwise checkPiece()-registered
        // hatches will be cleared before we can count them.
        mTier = -1;

        Offsets offsets = mainOffsets();
        if (!checkPiece(STRUCTURE_PIECE_MAIN, offsets.a(), offsets.b(), offsets.c(), errors)) {
            mTier = -1;
            return;
        }
        int requiredCasings = minimumCasings(getStructureDefinition(), STRUCTURE_PIECE_MAIN, MIN_MECHANICAL_CASINGS);
        if (mMechanicalCasingCount < requiredCasings) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        if (mTier < 1) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mTier = -1;
            return;
        }

        // v1.9.39 修复：样板输入仓计入输入判定（重定向后位于 mDualInputHatches，不再计入 mInputBusses）
        if ((mInputBusses.isEmpty() && mDualInputHatches.isEmpty()) || mOutputBusses.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mTier = -1;
            return;
        }

        mCachedParallel = PARALLEL[OrdinarySteamMaterials.index(mTier)];
        updateHatchTexture();
    }

    @Override
    public int getMaxParallelRecipes() {
        return mCachedParallel;
    }

    @Override
    protected ProcessingLogic createProcessingLogic() {
        return new ProcessingLogic() {

            @Override
            @Nonnull
            protected OverclockCalculator createOverclockCalculator(@Nonnull GTRecipe recipe) {
                // 无电炉只按炉温缩时，不将不足一 tick 的加速转换为额外并行。
                return super.createOverclockCalculator(recipe).setMaxTierSkips(Integer.MAX_VALUE)
                    .setNoOverclock(true);
            }

            @Override
            protected ParallelHelper createParallelHelper(@Nonnull GTRecipe recipe) {
                // 纯热机没有能源仓；配方的 EU 元数据不应限制并行或触发电力门控。
                long recipeBudget = Math.max(0L, recipe.mEUt) * Math.max(1, getMaxParallelRecipes());
                return super.createParallelHelper(recipe).setAvailableEUt(Math.max(32L, recipeBudget));
            }
        }.setMaxParallelSupplier(this::getTrueParallel)
            .setSpeedBonusSupplier(this::getRecipeDurationMultiplier);
    }

    @Override
    protected void setEnergyUsage(ProcessingLogic logic) {
        super.setEnergyUsage(logic);
        mEUt = 0;
    }

    /** 只供 GT5U 在配方检查时采样；已开始批次使用父类最终 mMaxProgresstime。 */
    private double getRecipeDurationMultiplier() {
        if (mTier > TIER_STEEL) {
            int material = OrdinarySteamMaterials.index(mTier);
            return COLD_DURATION[material] + (HOT_DURATION[material] - COLD_DURATION[material]) * getHeat();
        }
        double tierReduction = mTier == TIER_STEEL ? STEEL_DURATION_REDUCTION : 0.0d;
        double heatReduction = MAX_HEAT_DURATION_REDUCTION * getHeat();
        return 1.0d - Math.min(MAX_TOTAL_DURATION_REDUCTION, tierReduction + heatReduction);
    }

    @Override
    public void onPostTick(IGregTechTileEntity tile, long tick) {
        boolean coarseTick = (tick % TICKS_PER_SECOND == 0L);
        if (tile.isServerSide() && mMachine && coarseTick && (!pendingItems.isEmpty() || !pendingFluids.isEmpty())) {
            retryPendingOutputs();
        }
        long completedBeforeTick = recipesDone;
        completedBatchParallel = -1;
        super.onPostTick(tile, tick);
        if (!tile.isServerSide()) {
            workVisualState.observe(this, tick, mMachine, mProgresstime, mMaxProgresstime, true);
            return;
        }
        // 父类在 outputAfterRecipe 后按 max(current,last) 累加，还可能同 tick 开下一批。
        // 完成批只使用该批捕获值，不读取下一批状态，也不受旧 lastParallel 影响。
        if (completedBatchParallel >= 0) recipesDone = completedBeforeTick + completedBatchParallel;
        if (coarseTick) updateHeat(tile.isActive());
        workVisualState.observe(this, tick, mMachine, mProgresstime, mMaxProgresstime, true);
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        if (!pendingItems.isEmpty()) return CheckRecipeResultRegistry.ITEM_OUTPUT_FULL;
        if (!pendingFluids.isEmpty()) return CheckRecipeResultRegistry.FLUID_OUTPUT_FULL;
        CheckRecipeResult result = super.checkProcessing();
        if (result.wasSuccessful()) {
            activeBatchParallel = Math.max(1, processingLogic.getCurrentParallels());
            markDirty();
        }
        return result;
    }

    @Override
    protected void outputAfterRecipe() {
        completedBatchParallel = Math.max(1, activeBatchParallel);
        activeBatchParallel = 0;
        markDirty();
        super.outputAfterRecipe();
    }

    @Override
    public boolean addItemOutputs(ItemStack[] outputs) {
        for (ItemStack stack : outputs) {
            if (stack != null && stack.stackSize > 0) pendingItems.add(stack.copy());
        }
        retryPendingItems();
        markDirty();
        return pendingItems.isEmpty();
    }

    @Override
    protected boolean addFluidOutputs(FluidStack[] outputs) {
        for (FluidStack stack : outputs) {
            if (stack != null && stack.amount > 0) pendingFluids.add(stack.copy());
        }
        retryPendingFluids();
        markDirty();
        return pendingFluids.isEmpty();
    }

    private void retryPendingOutputs() {
        if (pendingItems.isEmpty() && pendingFluids.isEmpty()) return;
        boolean changed = retryPendingItems() | retryPendingFluids();
        if (changed) markDirty();
    }

    private boolean retryPendingItems() {
        if (pendingItems.isEmpty()) return false;
        ItemEjectionHelper helper = new ItemEjectionHelper(this);
        // helper 只扣副本内已安排交付的部分；提交后只保留剩余量，绝不整组重试。
        List<ItemStack> remaining = new ArrayList<>();
        boolean changed = false;
        for (ItemStack original : pendingItems) {
            ItemStack stack = original.copy();
            helper.ejectStack(stack);
            if (stack.stackSize != original.stackSize) changed = true;
            if (stack.stackSize > 0) remaining.add(stack);
        }
        helper.commit();
        if (changed) {
            pendingItems.clear();
            pendingItems.addAll(remaining);
        }
        return changed;
    }

    private boolean retryPendingFluids() {
        if (pendingFluids.isEmpty()) return false;
        FluidEjectionHelper helper = new FluidEjectionHelper(
            getOutputHatches(pendingFluids.toArray(new FluidStack[0])),
            protectsExcessFluid());
        List<FluidStack> remaining = new ArrayList<>();
        boolean changed = false;
        for (FluidStack original : pendingFluids) {
            FluidStack stack = original.copy();
            helper.ejectStack(stack);
            if (stack.amount != original.amount) changed = true;
            if (stack.amount > 0) remaining.add(stack);
        }
        helper.commit();
        if (changed) {
            pendingFluids.clear();
            pendingFluids.addAll(remaining);
        }
        return changed;
    }

    private void updateHeat(boolean active) {
        if (GtsrStructureRecovery.isRecovering(this)) return;
        boolean working = mMachine && (mMaxProgresstime > 0 || active);
        double current = getHeat();
        if (working) {
            if (current < 1.0d) setHeat(current + HEAT_UP_PER_SECOND);
        } else {
            if (current > 0.0d) setHeat(current - HEAT_DOWN_PER_SECOND);
        }
    }

    public double getHeat() {
        return normalizedHeat(mHeat);
    }

    public void setHeat(double heat) {
        mHeat = normalizedHeat(heat);
    }

    public int getCokeTier() {
        return mTier;
    }

    public void setCokeTier(int tier) {
        mTier = tier >= 1 && tier <= 6 ? tier : TIER_UNKNOWN;
        mCachedParallel = PARALLEL[OrdinarySteamMaterials.index(mTier)];
    }

    public String getTemperatureText() {
        return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.coke_oven.temperature")
            + EnumChatFormatting.RED
            + String.format(Locale.ROOT, "%.1f%%", getHeat() * 100.0d)
            + EnumChatFormatting.RESET;
    }

    public String getStatusText() {
        String key;
        EnumChatFormatting color;
        if (mMaxProgresstime > 0) {
            key = "gtsr.gui.status.running";
            color = EnumChatFormatting.AQUA;
        } else if (getHeat() > 0.0d) {
            key = "gtsr.gui.coke_oven.status.cooling";
            color = EnumChatFormatting.BLUE;
        } else {
            key = "gtsr.gui.status.idle";
            color = EnumChatFormatting.WHITE;
        }
        return EnumChatFormatting.YELLOW + StatCollector.translateToLocal(
            "gtsr.gui.status") + " " + color + StatCollector.translateToLocal(key) + EnumChatFormatting.RESET;
    }

    /** 与父 GUI 进度分母相同，展示本批最终总时长，不用当前炉温重算。 */
    public String getRecipeTimeText() {
        String value = mMaxProgresstime > 0
            ? EnumChatFormatting.GOLD
                + String.format(Locale.ROOT, "%.2fs", mMaxProgresstime / (double) TICKS_PER_SECOND)
            : EnumChatFormatting.WHITE + "-";
        return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.coke_oven.recipe_time")
            + value
            + EnumChatFormatting.RESET;
    }

    public String getParallelText() {
        return EnumChatFormatting.YELLOW + StatCollector.translateToLocal(
            "gtsr.gui.parallel") + " " + EnumChatFormatting.GOLD + getMaxParallelRecipes() + EnumChatFormatting.RESET;
    }

    @Override
    protected @Nonnull MTEMultiBlockBaseGui<?> getGui() {
        return new MTELargeCokeOvenGui(this);
    }

    /** ModularUI 1 兼容适配；进度和总时长同步由父 GUI 提供。 */
    @Deprecated
    @Override
    protected void drawTexts(DynamicPositionedColumn screenElements, SlotWidget inventorySlot) {
        super.drawTexts(screenElements, inventorySlot);
        screenElements.widget(new TextWidget().setStringSupplier(this::getTemperatureText))
            .widget(new TextWidget().setStringSupplier(this::getStatusText))
            .widget(new TextWidget().setStringSupplier(this::getRecipeTimeText))
            .widget(new TextWidget().setStringSupplier(this::getParallelText))
            .widget(new FakeSyncWidget.DoubleSyncer(this::getHeat, this::setHeat))
            .widget(new FakeSyncWidget.IntegerSyncer(this::getCokeTier, this::setCokeTier));
    }

    @Override
    public String[] getInfoData() {
        ArrayList<String> info = new ArrayList<>();
        info.add(EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.coke_oven.type"));
        if (!mMachine) {
            info.add(EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building"));
        } else {
            info.add(getTemperatureText());
            info.add(getStatusText());
            info.add(getRecipeTimeText());
            info.add(getParallelText());
        }
        return info.toArray(new String[0]);
    }

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        aNBT.setDouble("mHeat", getHeat());
        aNBT.setInteger("mTier", mTier);
        aNBT.setBoolean(OUTPUT_PROTECTION_NBT_KEY, true);
        aNBT.setInteger("gtsr.activeBatchParallel", activeBatchParallel);
        NBTTagList items = new NBTTagList();
        for (ItemStack stack : pendingItems) {
            NBTTagCompound entry = stack.writeToNBT(new NBTTagCompound());
            entry.setInteger("gtsr.amount", stack.stackSize);
            items.appendTag(entry);
        }
        aNBT.setTag("gtsr.pendingItems", items);
        NBTTagList fluids = new NBTTagList();
        for (FluidStack stack : pendingFluids) fluids.appendTag(stack.writeToNBT(new NBTTagCompound()));
        aNBT.setTag("gtsr.pendingFluids", fluids);
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        setHeat(aNBT.getDouble("mHeat"));
        setCokeTier(aNBT.getInteger("mTier"));
        activeBatchParallel = aNBT.hasKey("gtsr.activeBatchParallel")
            ? Math.max(0, aNBT.getInteger("gtsr.activeBatchParallel"))
            : (mMaxProgresstime > 0 ? Math.max(1, lastParallel) : 0);
        pendingItems.clear();
        NBTTagList items = aNBT.getTagList("gtsr.pendingItems", 10);
        for (int i = 0; i < items.tagCount(); i++) {
            NBTTagCompound entry = items.getCompoundTagAt(i);
            ItemStack stack = ItemStack.loadItemStackFromNBT(entry);
            if (stack != null) {
                stack.stackSize = entry.getInteger("gtsr.amount");
                if (stack.stackSize > 0) pendingItems.add(stack);
            }
        }
        pendingFluids.clear();
        NBTTagList fluids = aNBT.getTagList("gtsr.pendingFluids", 10);
        for (int i = 0; i < fluids.tagCount(); i++) {
            FluidStack stack = FluidStack.loadFluidStackFromNBT(fluids.getCompoundTagAt(i));
            if (stack != null && stack.amount > 0) pendingFluids.add(stack);
        }
        // 旧焦炉不支持保护，其默认 VOID_ALL 并非玩家主动选择；首次升级恢复保护。
        // 此后保留玩家在 GT 标准界面中明确选择的丢弃模式。
        if (!aNBT.getBoolean(OUTPUT_PROTECTION_NBT_KEY)) setVoidingMode(getDefaultVoidingMode());
    }

    private static double normalizedHeat(double heat) {
        return Double.isFinite(heat) ? Math.max(0.0d, Math.min(1.0d, heat)) : 0.0d;
    }

    @Override
    public IAlignmentLimits getAlignmentLimits() {
        return IAlignmentLimits.UPRIGHT;
    }

    protected int getCasingTextureID() {
        return OrdinarySteamMaterials.casingTexture(mTier);
    }

    /**
     * 客户端-服务端同步：把服务端的 mTier 通过单字节同步给客户端。
     * <p>
     * 修复问题：等级2大型焦炉退出重进存档后，控制器贴图错误地显示为等级1（青铜）底材。
     * 原因：客户端 mTier 默认值 1，未收到服务端 mTier=2 的同步，getCasingTextureID() 走等级1分支。
     * <p>
     * 通过 onValueUpdate/getUpdateData 实现 GTNH 标准的"无 GUI 持续同步"，
     * 服务端 mTier 变化时会自动推送到客户端，避免玩家必须重新触发结构检测才能恢复贴图。
     * <p>
     * 参考：MTELargeSteamFurnace / MTELargeGeothermalSteamBoiler 等机器的实现模式。
     */
    @Override
    public void onValueUpdate(byte aValue) {
        setCokeTier(aValue);
    }

    @Override
    public byte getUpdateData() {
        return (byte) mTier;
    }

    protected ITexture getFrontOverlay() {
        return TextureFactory.of(Textures.BlockIcons.OVERLAY_FRONT_STEAM_FURNACE);
    }

    protected ITexture getFrontOverlayActive() {
        return TextureFactory.of(Textures.BlockIcons.OVERLAY_FRONT_STEAM_FURNACE_ACTIVE);
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity aBaseMetaTileEntity, ForgeDirection side, ForgeDirection facing,
        int aColorIndex, boolean aActive, boolean aRedstone) {
        if (side == facing) {
            return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(getCasingTextureID()),
                aActive ? getFrontOverlayActive() : getFrontOverlay() };
        }
        return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(getCasingTextureID()) };
    }
}
