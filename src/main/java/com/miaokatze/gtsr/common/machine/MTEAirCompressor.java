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
import static gregtech.api.enums.HatchElement.OutputHatch;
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
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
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
import com.miaokatze.gtsr.api.compat.GTVersionCompat;
import com.miaokatze.gtsr.api.compat.ICoolingHatchHolder;
import com.miaokatze.gtsr.api.compat.SteamCoolingSupport;
import com.miaokatze.gtsr.api.recipe.GTSRRecipeMaps;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressBar;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.dimension.prosperity.air.ProsperityAirLookup;
import com.miaokatze.gtsr.common.machine.base.MTESteamCoolingHatch;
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
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;
import com.miaokatze.gtsr.config.Config;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IIconContainer;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.objects.overclockdescriber.OverclockDescriber;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.common.blocks.BlockCasings1;
import gregtech.common.blocks.ItemMachines;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

@IMetaTileEntity.SkipGenerateDescription
public class MTEAirCompressor extends MTESteamMultiBlockBase<MTEAirCompressor>
    implements ISurvivalConstructable, MachineVisualHost, SteamFuelHost {

    @Override
    public boolean supportsBatchMode() {
        return true;
    }

    public static final int BRONZE_OUTPUT_PER_CYCLE = 1_600;
    public static final int BRONZE_CYCLE_TICKS = 20;
    public static final int BRONZE_STEAM_RATE = 20;

    private static final int[] OUTPUT_PER_CYCLE = { BRONZE_OUTPUT_PER_CYCLE, 6_400, 12_800, 19_200, 28_800, 44_800 };
    private static final int[] CYCLE_TICKS = { BRONZE_CYCLE_TICKS, 20, 12, 8, 5, 3 };
    private static final int[] STEAM_RATE = { BRONZE_STEAM_RATE, 60, 240, 680, 1_800, 5_600 };

    private final MachineVisualState machineVisualState = new MachineVisualState();
    private final SteamCycleFluidOutput paidCycleOutput = new SteamCycleFluidOutput();
    private final FluidStack[] outputFluidsScratch = new FluidStack[1];
    private FluidStack outputProbeScratch;
    private Fluid cachedOutputFluid;
    private int cachedOutputDim = Integer.MIN_VALUE;
    private boolean pendingFlushMoved;
    private boolean mMotionShape;

    // Only retained mechanical casings on hatch-replaceable positions count toward this minimum.
    private static final int REPLACEABLE_CASING_POSITIONS = 23;
    private static final int MIN_MECHANICAL_CASINGS = minimumCasings(REPLACEABLE_CASING_POSITIONS);
    private int mMechanicalCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int HORIZONTAL_OFF_SET = 1;
    private static final int VERTICAL_OFF_SET = 2;
    private static final int DEPTH_OFF_SET = 0;

    private static IStructureDefinition<MTEAirCompressor> STRUCTURE_DEFINITION = null;
    private static ReviewedStructure<MTEAirCompressor> REVIEWED_DEFINITION;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);

    public int mSetTier = -1;
    protected int mCasingCount = 0;

    public MTEAirCompressor(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
    }

    public MTEAirCompressor(String aName) {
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
        return new MTEAirCompressor(mName);
    }

    @Override
    public String getMachineType() {
        return "空气压缩机";
    }

    @Override
    public int steamMaterialRank() {
        return mSetTier;
    }

    @Override
    public int steamCycleGroupKey() {
        return 0;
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
    public IStructureDefinition<MTEAirCompressor> getStructureDefinition() {
        if (STRUCTURE_DEFINITION == null) {
            final int bronzeCasingIndex = ((BlockCasings1) GregTechAPI.sBlockCasings1).getTextureIndex(10);

            STRUCTURE_DEFINITION = StructureDefinition.<MTEAirCompressor>builder()
                .addChannel(
                    "casing",
                    1,
                    OrdinarySteamMaterials.casingChoices()
                        .size())
                .addShape(
                    STRUCTURE_PIECE_MAIN,
                    transpose(
                        new String[][] { { "EBE", "CDC", "BBB", "CDC", "EBE" }, { "EBE", "CDC", "B B", "CDC", "EBE" },
                            { "E~E", "CDC", "B B", "CDC", "EBE" }, { "EBE", "BBB", "BBB", "BBB", "EBE" } }))
                .addShape(
                    "motion",
                    transpose(
                        MachineVisualDefinition.get("air_compressor")
                            .shapeLayers()))
                .addElement(
                    'B',
                    ofChain(
                        buildHatchAdder(MTEAirCompressor.class).atLeast(PressureSteamInputHatch)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .shouldReject(t -> !t.mSteamInputFluids.isEmpty() && !t.mInputHatches.isEmpty())
                            .build(),
                        buildHatchAdder(MTEAirCompressor.class).atLeast(OutputHatch)
                            .hatchItemFilterAnd(
                                t -> stack -> !(ItemMachines.getMetaTileEntity(stack) instanceof MTESteamCoolingHatch))
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTEAirCompressor.class).atLeast(SteamCoolingHatch)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        onElementPass(
                            t -> t.mMechanicalCasingCount++,
                            onElementPass(
                                MTEAirCompressor::onCasingAdded,
                                withChannel(
                                    "casing",
                                    ofBlocksTiered(
                                        MTEAirCompressor::getCasingTier,
                                        OrdinarySteamMaterials.casingChoices(),
                                        -1,
                                        (MTEAirCompressor t, Integer tier) -> t.mSetTier = tier,
                                        (MTEAirCompressor t) -> t.mSetTier))))))
                .addElement(
                    'C',
                    onElementPass(
                        MTEAirCompressor::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTEAirCompressor::getPipeTier,
                                OrdinarySteamMaterials.pipeChoices(),
                                -1,
                                (MTEAirCompressor t, Integer tier) -> { if (tier > t.mSetTier) t.mSetTier = tier; },
                                (MTEAirCompressor t) -> t.mSetTier))))
                .addElement(
                    'D',
                    onElementPass(
                        MTEAirCompressor::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTEAirCompressor::getGearTier,
                                OrdinarySteamMaterials.gearChoices(),
                                -1,
                                (MTEAirCompressor t, Integer tier) -> { if (tier > t.mSetTier) t.mSetTier = tier; },
                                (MTEAirCompressor t) -> t.mSetTier))))
                .addElement(
                    'E',
                    onElementPass(
                        MTEAirCompressor::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTEAirCompressor::getFrameTier,
                                OrdinarySteamMaterials.frameChoices(),
                                -1,
                                (MTEAirCompressor t, Integer tier) -> { if (tier > t.mSetTier) t.mSetTier = tier; },
                                (MTEAirCompressor t) -> t.mSetTier))))
                .addElement(
                    'G',
                    ofBlock(GTVersionCompat.getReinforcedGlassBlock(), GTVersionCompat.getReinforcedGlassMeta()))
                .build();
        }
        if (!ControllerRevision.isNew(mName)) return STRUCTURE_DEFINITION;
        if (REVIEWED_DEFINITION == null) {
            REVIEWED_DEFINITION = ReviewedStructure.create(
                ControllerRevision.AIR_COMPRESSOR.designId(),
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
        mCasingCount++;
    }

    @Override
    public void construct(ItemStack stackSize, boolean hintsOnly) {
        if (ControllerRevision.isNew(mName)) {
            Offsets offsets = mainOffsets();
            buildPiece(STRUCTURE_PIECE_MAIN, stackSize, hintsOnly, offsets.a(), offsets.b(), offsets.c());
            return;
        }
        buildPiece("motion", stackSize, hintsOnly, 1, 2, 0);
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
        return survivalBuildPiece("motion", stackSize, 1, 2, 0, elementBudget, env, false, true);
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
            mMotionShape = checkPiece("motion", 1, 2, 0, new ArrayList<>());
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
        int legacyMinimum = mMotionShape ? minimumCasings(visualDefinition().countToken('B')) : MIN_MECHANICAL_CASINGS;
        if (mMechanicalCasingCount < minimumCasings(getStructureDefinition(), STRUCTURE_PIECE_MAIN, legacyMinimum)) {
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
        if (mOutputHatches.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mSetTier = -1;
            return;
        }
        updateAllHatchTextures();
    }

    @Override
    public RecipeMap<?> getRecipeMap() {
        return GTSRRecipeMaps.airCompressorRecipes;
    }

    @Override
    public OverclockDescriber getOverclockDescriber() {
        return null;
    }

    private void ejectPaidFluid(FluidStack stack) {
        int before = stack.amount;
        addOutputPartial(stack);
        if (stack.amount < before) pendingFlushMoved = true;
    }

    private Fluid resolveOutputFluid(World world, int dimensionId) {
        if (cachedOutputFluid != null && cachedOutputDim == dimensionId) {
            return cachedOutputFluid;
        }
        FluidStack resolved;
        if (Config.prosperityDimId >= 0 && dimensionId == Config.prosperityDimId) {
            final Materials prosperityAir = ProsperityAirLookup
                .of(world, getBaseMetaTileEntity().getXCoord(), getBaseMetaTileEntity().getZCoord());
            resolved = prosperityAir != null && prosperityAir.mGas != null ? prosperityAir.getGas(1)
                : Materials.Air.getGas(1);
        } else if (dimensionId == -1) {
            resolved = Materials.NetherAir.getFluid(1);
        } else {
            resolved = Materials.Air.getGas(1);
        }
        cachedOutputFluid = resolved != null ? resolved.getFluid() : null;
        cachedOutputDim = dimensionId;
        return cachedOutputFluid;
    }

    private boolean hasFluidOutputRoom(FluidStack outputFluid) {
        if (!protectsExcessFluid()) return true;
        int remaining = outputFluid.amount;
        if (remaining <= 0) return true;
        if (outputProbeScratch == null || outputProbeScratch.getFluid() != outputFluid.getFluid()
            || outputProbeScratch.tag != null) {
            outputProbeScratch = new FluidStack(outputFluid.getFluid(), remaining);
        } else {
            outputProbeScratch.amount = remaining;
        }
        for (int i = 0, n = mOutputHatches.size(); i < n; i++) {
            var hatch = mOutputHatches.get(i);
            if (hatch == null || !hatch.isValid()) continue;
            if (!hatch.canStoreFluid(outputProbeScratch)) continue;
            outputProbeScratch.amount = remaining;
            int accepted = hatch.fill(ForgeDirection.UNKNOWN, outputProbeScratch, false);
            remaining -= accepted;
            if (remaining <= 0) return true;
        }
        return false;
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        if (paidCycleOutput.hasPending()) {
            pendingFlushMoved = false;
            boolean emptied = paidCycleOutput.flush(this::ejectPaidFluid);
            if (pendingFlushMoved) markDirty();
            if (!emptied) return CheckRecipeResultRegistry.FLUID_OUTPUT_FULL;
        }
        if (getTotalSteamStored() <= 0) {
            return CheckRecipeResultRegistry.NO_RECIPE;
        }
        // 繁荣维度按群系选气，未命中时回落普通空气；下界产出下界空气。
        final World world = getBaseMetaTileEntity().getWorld();
        final int dimensionId = world.provider.dimensionId;
        int material = OrdinarySteamMaterials.index(mSetTier);
        final int amount = OUTPUT_PER_CYCLE[material];
        final Fluid fluid = resolveOutputFluid(world, dimensionId);
        final FluidStack outputFluid = fluid != null ? new FluidStack(fluid, amount) : Materials.Air.getGas(amount);

        if (!hasFluidOutputRoom(outputFluid)) {
            return CheckRecipeResultRegistry.FLUID_OUTPUT_FULL;
        }

        lEUt = -STEAM_RATE[material];
        mMaxProgresstime = CYCLE_TICKS[material];
        mEfficiencyIncrease = 10000;
        outputFluidsScratch[0] = outputFluid;
        mOutputFluids = outputFluidsScratch;
        updateSlots();
        return CheckRecipeResultRegistry.SUCCESSFUL;
    }

    @Override
    protected boolean addFluidOutputs(FluidStack[] fluids) {
        if (fluids.length != 1 || fluids[0] == null) return super.addFluidOutputs(fluids);
        boolean hadPending = paidCycleOutput.hasPending();
        paidCycleOutput.complete(fluids[0], this::addOutputPartial);
        if (hadPending || paidCycleOutput.hasPending()) {
            markDirty();
        }
        return true;
    }

    @Override
    public int getMaxParallelRecipes() {
        return OUTPUT_PER_CYCLE[OrdinarySteamMaterials.index(mSetTier)] / BRONZE_OUTPUT_PER_CYCLE;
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
        return Textures.BlockIcons.OVERLAY_FRONT_STEAM_COMPRESSOR;
    }

    @Override
    protected IIconContainer getActiveOverlay() {
        return Textures.BlockIcons.OVERLAY_FRONT_STEAM_COMPRESSOR_ACTIVE;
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
        tt.addMachineType(StatCollector.translateToLocal("gtsr.tooltip.air_compressor.type"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.air_compressor.desc"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.air_compressor.desc_2"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.air_compressor.desc_3"))
            .addInfo(
                StatCollector.translateToLocalFormatted(
                    "gtsr.tooltip.air_compressor.cycle_span",
                    CYCLE_TICKS[0],
                    NumberFormatUtil.formatNumber(OUTPUT_PER_CYCLE[0]),
                    CYCLE_TICKS[CYCLE_TICKS.length - 1],
                    NumberFormatUtil.formatNumber(OUTPUT_PER_CYCLE[OUTPUT_PER_CYCLE.length - 1])))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.shared.steam_cost")
                    + EnumChatFormatting.WHITE
                    + " 400/1200 L/s"
                    + EnumChatFormatting.GRAY
                    + " ("
                    + StatCollector.translateToLocal("gtsr.gui.tier.bronze")
                    + "/"
                    + StatCollector.translateToLocal("gtsr.gui.tier.steel")
                    + ")")
            .addInfo(
                EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.shared.superheated_quadruples"))
            .addInfo(
                EnumChatFormatting.LIGHT_PURPLE + StatCollector.translateToLocal("gtsr.tooltip.air_compressor.nether"))
            .addInfo(GTSRUtils.getAddedByLine());
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.AIR_COMPRESSOR)) {
            tt.beginStructureBlock(
                visualDefinition().size(0),
                visualDefinition().size(1),
                visualDefinition().size(2),
                false)
                .addCasingInfoMin(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.mechanical_casing"),
                    minimumCasings(visualDefinition().countToken('B')),
                    false)
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.structure.AirCompressor.hatches"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.structurelib.ordinary_steam_material_levels"))
                .addController(StatCollector.translateToLocal("gtsr.tooltip.air_compressor.ctrl"))
                .addOutputHatch(StatCollector.translateToLocal("gtsr.tooltip.air_compressor.output_hatch"), 1)
                .addOtherStructurePart(
                    StatCollector.translateToLocal("gtsr.tooltip.air_compressor.steam_input"),
                    StatCollector.translateToLocal("gtsr.tooltip.shared.any_casing"),
                    1)
                .addStructureInfo("")
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.casing"),
                    visualDefinition().countToken('B'),
                    false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.pipe"),
                    visualDefinition().countToken('C'),
                    false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.gear_box"),
                    visualDefinition().countToken('D'),
                    false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.frame"),
                    visualDefinition().countToken('E'),
                    false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.reinforced_glass"),
                    visualDefinition().countToken('G'),
                    false)
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.air_compressor.legacy_structure"))
                .addSubChannelUsage(GTSRStructureChannels.CASING)
                .addStructureInfo(
                    EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.shared.parallel")
                        + ": "
                        + EnumChatFormatting.GOLD
                        + "1"
                        + EnumChatFormatting.GRAY
                        + " ("
                        + StatCollector.translateToLocal("gtsr.gui.tier.bronze")
                        + ")"
                        + EnumChatFormatting.GOLD
                        + "/4"
                        + EnumChatFormatting.GRAY
                        + " ("
                        + StatCollector.translateToLocal("gtsr.gui.tier.steel")
                        + ")")
                .addStructureHint("gtsr.tooltip.shared.no_maintenance")
                .addStructureHint("gtsr.tooltip.air_compressor.optional_cooling");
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
        paidCycleOutput.save(aNBT);
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        mSetTier = aNBT.getInteger("mSetTier");
        paidCycleOutput.load(aNBT);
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
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mSetTier, val -> mSetTier = val));
    }

    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        return new com.miaokatze.gtsr.common.gui.MTEAirCompressorGui(this);
    }

    @Override
    public String[] getInfoData() {
        if (!mMachine) {
            return new String[] {
                EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.air_compressor.type"),
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building") };
        }
        String tierText = OrdinarySteamMaterials.displayName(mSetTier);
        String steamType = hasSuperheatedSteamInHatch()
            ? StatCollector.translateToLocal("gtsr.gui.steam_type.superheated")
            : StatCollector.translateToLocal("gtsr.gui.steam_type.normal");
        return new String[] {
            EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.air_compressor.type"),
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                + EnumChatFormatting.GOLD
                + tierText,
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.steam_type")
                + EnumChatFormatting.YELLOW
                + steamType,
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.parallel")
                + EnumChatFormatting.YELLOW
                + getMaxParallelRecipes() };
    }

    @Override
    public MachineVisualState visualState() {
        return machineVisualState;
    }

    @Override
    public MachineVisualDefinition visualDefinition() {
        return MachineVisualDefinition.get("air_compressor");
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
