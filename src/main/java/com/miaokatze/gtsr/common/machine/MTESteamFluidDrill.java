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
import static gregtech.api.enums.HatchElement.OutputHatch;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;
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
import com.miaokatze.gtsr.api.compat.IAdditionalSteamSourceHolder;
import com.miaokatze.gtsr.api.compat.ICoolingHatchHolder;
import com.miaokatze.gtsr.api.compat.SteamCoolingSupport;
import com.miaokatze.gtsr.api.recipe.GTSRRecipeMaps;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressBar;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.machine.base.MTESteamCoolingHatch;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;
import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.steam.SteamFuelAccount;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.GTSRStructureChannels;
import com.miaokatze.gtsr.common.structure.OrdinarySteamMaterials;
import com.miaokatze.gtsr.common.structure.ReviewedStructure;
import com.miaokatze.gtsr.common.structure.ReviewedStructure.Offsets;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IIconContainer;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.recipe.check.SimpleCheckRecipeResult;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTUtility;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.api.util.VoidProtectionHelper;
import gregtech.common.blocks.BlockCasings1;
import gregtech.common.blocks.ItemMachines;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

@IMetaTileEntity.SkipGenerateDescription
public class MTESteamFluidDrill extends MTESteamMultiBlockBase<MTESteamFluidDrill>
    implements ISurvivalConstructable, MachineVisualHost {

    @Override
    public boolean supportsBatchMode() {
        return true;
    }

    private final MachineVisualState machineVisualState = new MachineVisualState();

    // Only retained mechanical casings on hatch-replaceable positions count toward this minimum.
    private static final int REPLACEABLE_CASING_POSITIONS = 11;
    private static final int MIN_MECHANICAL_CASINGS = minimumCasings(REPLACEABLE_CASING_POSITIONS);
    private int mMechanicalCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int HORIZONTAL_OFF_SET = 2;
    private static final int VERTICAL_OFF_SET = 5;
    private static final int DEPTH_OFF_SET = 0;

    private static final int[] BASE_STEAM_PER_CYCLE = { 1_000, 1_000, 2_200, 4_000, 7_200, 12_000 };
    private static final int[] EFFICIENCY_GAIN = { 33, 3, 5, 8, 12, 16 };
    private static final int MAX_PHYSICAL_PAYMENT = 48_000;
    private final SteamFluidDrillCycle steamPayment = new SteamFluidDrillCycle();
    private final SteamFuelAccount fuelAccount = new SteamFuelAccount();
    private final SteamCycleFluidOutput paidCycleOutput = new SteamCycleFluidOutput();
    private final List<MTEHatch> reusableSteamSources = new ArrayList<>();
    private int cycleOutput, syncedOutput, syncedFuel;
    private boolean cycleSuperheated;
    private SteamFuel cycleFuel, receiptFuel, carryFuel;
    private int receiptPrice, receiptOutput, receiptMode, receiptEfficiency, receiptTier, carryWork;
    private int cycleMode, cycleTier;
    private int cycleWorkPerTick = 1, receiptWorkPerTick = 1;
    private SteamFuel batchFuel;
    private int batchModeIndex, batchTier, batchCyclesLeft;
    private boolean resetEfficiencyAfterBatch;

    private static IStructureDefinition<MTESteamFluidDrill> STRUCTURE_DEFINITION = null;
    private static ReviewedStructure<MTESteamFluidDrill> REVIEWED_DEFINITION;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);

    private int mCountCasing = 0;
    public int mSetTier = -1;
    public int mOutputMode = 0;

    public MTESteamFluidDrill(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
    }

    public MTESteamFluidDrill(String aName) {
        super(aName);
    }

    /**
     * GTSR 进度词条收集钩子（mixin 惰性触发一次）：注册顺序 = GUI 终端显示顺序（效率 → 水输出）。
     * 不加 @Override：编译期 GT++ jar 无此方法，运行时由 mixin 注入后多态生效。
     */
    protected void gtsr$collectProgressEntries(GTSRProgressBar bar) {
        bar.registerEntry(
            GTSRProgressEntry.of(
                "efficiency",
                "gtsr.gui.fluid_drill.efficiency",
                "%.1f%%",
                EnumChatFormatting.GREEN,
                () -> mEfficiency / 100.0));
        bar.registerEntry(
            GTSRProgressEntry.of(
                "water_output",
                "gtsr.gui.fluid_drill.output",
                "%,.0f L/s",
                EnumChatFormatting.LIGHT_PURPLE,
                () -> calculateFinalWaterOutput()));
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTESteamFluidDrill(mName);
    }

    @Override
    public String getMachineType() {
        return "蒸汽流体钻";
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

    private int getCasingTextureID() {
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
        super.updateHatchTexture();
        int textureID = getCasingTextureID();
        for (MTEHatch h : mOutputHatches) h.updateTexture(textureID);
        // v1.20.23：冷却仓底材纹理按当前等级重刷——冷却仓经 addToMachineList 拦截注册进冷却列表，
        // 注册时被 updateTexture(镀铜砖块) 定格且不在标准仓列表内，缺此调用则等级2仍显示等级1底材。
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
    public IStructureDefinition<MTESteamFluidDrill> getStructureDefinition() {
        if (STRUCTURE_DEFINITION == null) {
            final int bronzeCasingIndex = ((BlockCasings1) GregTechAPI.sBlockCasings1).getTextureIndex(10);

            STRUCTURE_DEFINITION = StructureDefinition.<MTESteamFluidDrill>builder()
                .addChannel(
                    "casing",
                    1,
                    OrdinarySteamMaterials.casingChoices()
                        .size())
                .addShape(
                    STRUCTURE_PIECE_MAIN,
                    transpose(
                        new String[][] { { "     ", "     ", "  E  ", "     ", "     " },
                            { "     ", "     ", "  E  ", "     ", "     " },
                            { "     ", "  E  ", " ECE ", "  E  ", "     " },
                            { "     ", "  E  ", " ECE ", "  E  ", "     " },
                            { "     ", "  D  ", " DCD ", "  D  ", "     " },
                            { "  ~  ", " BBB ", "BBCBB", " BBB ", "  B  " } }))
                .addElement(
                    'B',
                    ofChain(
                        buildHatchAdder(MTESteamFluidDrill.class).atLeast(PressureSteamInputHatch)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .shouldReject(t -> !t.mSteamInputFluids.isEmpty() && !t.mInputHatches.isEmpty())
                            .build(),
                        buildHatchAdder(MTESteamFluidDrill.class).atLeast(OutputHatch)
                            .hatchItemFilterAnd(
                                t -> stack -> !(ItemMachines.getMetaTileEntity(stack) instanceof MTESteamCoolingHatch))
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTESteamFluidDrill.class).atLeast(SteamCoolingHatch)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        onElementPass(
                            t -> t.mMechanicalCasingCount++,
                            onElementPass(
                                MTESteamFluidDrill::onCasingAdded,
                                withChannel(
                                    "casing",
                                    ofBlocksTiered(
                                        MTESteamFluidDrill::getCasingTier,
                                        OrdinarySteamMaterials.casingChoices(),
                                        -1,
                                        (MTESteamFluidDrill t, Integer tier) -> t.mSetTier = tier,
                                        (MTESteamFluidDrill t) -> t.mSetTier))))))
                .addElement(
                    'C',
                    onElementPass(
                        MTESteamFluidDrill::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTESteamFluidDrill::getPipeTier,
                                OrdinarySteamMaterials.pipeChoices(),
                                -1,
                                (MTESteamFluidDrill t, Integer tier) -> { if (tier > t.mSetTier) t.mSetTier = tier; },
                                (MTESteamFluidDrill t) -> t.mSetTier))))
                .addElement(
                    'D',
                    onElementPass(
                        MTESteamFluidDrill::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTESteamFluidDrill::getGearTier,
                                OrdinarySteamMaterials.gearChoices(),
                                -1,
                                (MTESteamFluidDrill t, Integer tier) -> { if (tier > t.mSetTier) t.mSetTier = tier; },
                                (MTESteamFluidDrill t) -> t.mSetTier))))
                .addElement(
                    'E',
                    onElementPass(
                        MTESteamFluidDrill::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTESteamFluidDrill::getFrameTier,
                                OrdinarySteamMaterials.frameChoices(),
                                -1,
                                (MTESteamFluidDrill t, Integer tier) -> { if (tier > t.mSetTier) t.mSetTier = tier; },
                                (MTESteamFluidDrill t) -> t.mSetTier))))
                .build();
        }
        if (!ControllerRevision.isNew(mName)) return STRUCTURE_DEFINITION;
        if (REVIEWED_DEFINITION == null) {
            REVIEWED_DEFINITION = ReviewedStructure
                .create(ControllerRevision.STEAM_FLUID_DRILL.designId(), STRUCTURE_DEFINITION);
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

        // v1.9.40 修复：输出仓数量 ==1 → >=1（蒸汽输入仓数量由结构 shouldReject 保证，此处仅要求存在）
        if (this.mOutputHatches.size() < 1
            || ((this.mSteamInputFluids.size() + PipelessSteamSupport.count(this)) < 1 && this.mInputHatches.size() < 1
                && !GTSRHatchFluidAccess.hasWorkingFluidDualInput(mDualInputHatches))) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mSetTier = -1;
            return;
        }

        if (mSetTier <= 0) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mSetTier = -1;
            return;
        }

        updateAllHatchTextures();
    }

    private static final int HIGH_STEAM_PER_SECOND = 4_000;

    private int getSteamPerSecond() {
        return steamPerCycle(mSetTier, mOutputMode);
    }

    private static int steamPerCycle(int tier, int mode) {
        int materialRate = BASE_STEAM_PER_CYCLE[OrdinarySteamMaterials.index(tier)];
        return mode >= 2 ? 4 * materialRate : materialRate;
    }

    private int getEfficiencyIncrease() {
        return EFFICIENCY_GAIN[OrdinarySteamMaterials.index(mSetTier)];
    }

    @Override
    public int getMaxEfficiency(ItemStack aStack) {
        return 10000;
    }

    public int calculateFinalWaterOutput() {
        if (getBaseMetaTileEntity() != null && getBaseMetaTileEntity().isClientSide()) return syncedOutput;
        if (mMaxProgresstime > 0 && cycleOutput > 0) return cycleOutput * cycleWorkPerTick;
        if (receiptFuel != null) return receiptOutput * receiptWorkPerTick;
        if (steamPayment.prepaid() > 0) return outputForSteam(steamPayment.superheated());
        if (batchCyclesLeft > 0) {
            return outputForSteam(batchTier, batchModeIndex, false) * SteamFluidDrillCycle.workPerTick(batchFuel);
        }
        return outputForSteam(false) * SteamFluidDrillCycle.workPerTick(selectCycleFuel());
    }

    private int outputForSteam(boolean heated) {
        return outputForSteam(mSetTier, mOutputMode, heated);
    }

    private int outputForSteam(int tier, int mode, boolean heated) {
        boolean nether = getBaseMetaTileEntity() != null && getBaseMetaTileEntity().getWorld() != null
            && getBaseMetaTileEntity().getWorld().provider.dimensionId == -1;
        return SteamFluidDrillCycle.output(tier, mEfficiency, mode, nether, heated);
    }

    public boolean isDisplayedSuperheated() {
        int index = displayedFuelIndex();
        return index > 0 && SteamFluidDrillCycle.workPerTick(SteamFuel.values()[index - 1]) > 1;
    }

    public int displayedFuelIndex() {
        if (getBaseMetaTileEntity() != null && getBaseMetaTileEntity().isClientSide()) return syncedFuel;
        SteamFuel fuel;
        if (mMaxProgresstime > 0 && cycleOutput > 0) {
            fuel = cycleFuel == null ? cycleSuperheated ? SteamFuel.SUPERHEATED : SteamFuel.STEAM : cycleFuel;
        } else if (receiptFuel != null) {
            fuel = receiptFuel;
        } else if (steamPayment.prepaid() > 0) {
            fuel = steamPayment.superheated() ? SteamFuel.SUPERHEATED : SteamFuel.STEAM;
        } else if (batchCyclesLeft > 0) {
            fuel = batchFuel;
        } else {
            fuel = selectCycleFuel();
            if (fuel == null && steamPayment.superheated()) fuel = SteamFuel.SUPERHEATED;
        }
        return fuel == null ? 0 : fuel.ordinal() + 1;
    }

    public static String displayedFuelName(int index) {
        if (index <= 0 || index > SteamFuel.values().length) return StatCollector.translateToLocal("gtsr.gui.none");
        Fluid fluid = SteamFuel.values()[index - 1].resolveFluid();
        return fluid == null ? StatCollector.translateToLocal("gtsr.gui.none")
            : new FluidStack(fluid, 1).getLocalizedName();
    }

    private List<MTEHatch> steamSources() {
        reusableSteamSources.clear();
        reusableSteamSources.addAll(mInputHatches);
        for (Object candidate : mSteamInputFluids)
            if (candidate instanceof MTEHatch hatch) reusableSteamSources.add(hatch);
        if (this instanceof IAdditionalSteamSourceHolder holder)
            reusableSteamSources.addAll(holder.gtsr$getAdditionalSteamSources());
        return reusableSteamSources;
    }

    private int availableSteam(boolean heated) {
        FluidStack request = heated ? FluidRegistry.getFluidStack("ic2superheatedsteam", getSteamPerSecond())
            : Materials.Steam.getGas(getSteamPerSecond());
        return GTSRHatchFluidAccess.probeWorkingFluid(steamSources(), mDualInputHatches, request);
    }

    private int selectSteam() {
        if (steamPayment.isUncertain()) return 0;
        return steamPayment.select(getSteamPerSecond(), availableSteam(false), availableSteam(true));
    }

    private SteamFuel selectCycleFuel() {
        if (steamPayment.isUncertain()) return null;
        int cost = getSteamPerSecond();
        List<MTEHatch> sources = steamSources();
        for (SteamFuel fuel : SteamFuel.PRIORITY) {
            if (canStartCycle(fuel, mSetTier, cost, sources)) return fuel;
        }
        return null;
    }

    private boolean canStartCycle(SteamFuel fuel, int tier, int cost, List<MTEHatch> sources) {
        if (fuel == null || !fuel.isAllowed(tier)) return false;
        Fluid fluid = fuel.resolveFluid();
        if (fluid == null) return false;
        int required = (int) fuelAccount.required(fuel, cost, fuel.billingDivisor());
        return required == 0
            || GTSRHatchFluidAccess.probeWorkingFluid(sources, mDualInputHatches, new FluidStack(fluid, required))
                >= required;
    }

    private FluidStack[] getOutputFluid(int amount) {
        return getOutputFluid(amount, mOutputMode);
    }

    private FluidStack[] getOutputFluid(int amount, int mode) {
        switch (mode) {
            case 1:
                return new FluidStack[] { GTModHandler.getDistilledWater(amount) };
            case 2:
                return new FluidStack[] { Materials.SaltWater.getFluid(amount) };
            case 3:
                return new FluidStack[] {
                    new FluidStack(net.minecraftforge.fluids.FluidRegistry.getFluid("lava"), amount) };
            default:
                return new FluidStack[] { Materials.Water.getFluid(amount) };
        }
    }

    @Override
    public void onScrewdriverRightClick(ForgeDirection side, EntityPlayer aPlayer, float aX, float aY, float aZ,
        ItemStack aTool) {
        if (mSetTier < 2) {
            GTUtility.sendChatToPlayer(
                aPlayer,
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.mode_bronze_locked"));
            return;
        }
        mOutputMode = (mOutputMode + 1) % 4;
        if (batchCyclesLeft > 0) resetEfficiencyAfterBatch = true;
        else mEfficiency = 0;
        String modeText;
        switch (mOutputMode) {
            case 1:
                modeText = StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.mode_distilled");
                break;
            case 2:
                modeText = StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.mode_brine");
                break;
            case 3:
                modeText = StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.mode_lava");
                break;
            default:
                modeText = StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.mode_water");
                break;
        }
        GTUtility.sendChatToPlayer(
            aPlayer,
            StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.output_mode") + ": " + modeText);
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        if (steamPayment.isUncertain()) return uncertainPaymentResult();
        if (paidCycleOutput.hasPending()) {
            boolean emptied = paidCycleOutput.flush(this::addOutputPartial);
            markDirty();
            if (!emptied) {
                batchCyclesLeft = 0;
                return CheckRecipeResultRegistry.FLUID_OUTPUT_FULL;
            }
        }
        if (receiptFuel == null && steamPayment.prepaid() > 0) return finishLegacyDrillPayment();
        if (receiptFuel == null && batchCyclesLeft > 0
            && (batchTier != mSetTier
                || !canStartCycle(batchFuel, batchTier, steamPerCycle(batchTier, batchModeIndex), steamSources()))) {
            batchCyclesLeft = 0;
        }
        if (batchCyclesLeft == 0 && resetEfficiencyAfterBatch) {
            mEfficiency = 0;
            resetEfficiencyAfterBatch = false;
        }
        boolean continuingBatch = batchCyclesLeft > 0;
        SteamFuel candidate = receiptFuel != null ? receiptFuel : continuingBatch ? batchFuel : selectCycleFuel();
        if (candidate == null) {
            mEfficiency = 0;
            return CheckRecipeResultRegistry.NO_RECIPE;
        }
        ICoolingHatchHolder cooling = (ICoolingHatchHolder) this;
        if (fuelAccount.pendingCoolant() > 0) {
            boolean ready = SteamCoolingSupport.prepareFuelSwitch(cooling, fuelAccount, candidate, mMachine);
            markDirty();
            if (!ready) {
                return CheckRecipeResultRegistry.FLUID_OUTPUT_FULL;
            }
        }
        int mode = receiptFuel != null ? receiptMode : continuingBatch ? batchModeIndex : mOutputMode;
        int tier = receiptFuel != null ? receiptTier : continuingBatch ? batchTier : mSetTier;
        int waterOutput = receiptFuel == null ? outputForSteam(tier, mode, false) : receiptOutput;
        FluidStack[] output = getOutputFluid(waterOutput, mode);
        if (outputBlocked(output)) {
            if (receiptFuel == null) batchCyclesLeft = 0;
            return CheckRecipeResultRegistry.FLUID_OUTPUT_FULL;
        }

        if (receiptFuel == null) {
            receiptFuel = candidate;
            receiptWorkPerTick = SteamFluidDrillCycle.workPerTick(candidate);
            receiptPrice = steamPerCycle(tier, mode);
            receiptOutput = waterOutput;
            receiptMode = mode;
            receiptTier = tier;
            receiptEfficiency = EFFICIENCY_GAIN[OrdinarySteamMaterials.index(tier)];
        }
        int divisor = candidate.billingDivisor();
        int remaining = (int) fuelAccount.required(candidate, receiptPrice, divisor);
        if (remaining > 0) {
            Fluid fluid = candidate.resolveFluid();
            if (fluid == null) return CheckRecipeResultRegistry.NO_RECIPE;
            FluidStack request = new FluidStack(fluid, remaining);
            boolean heated = !candidate.condenses();
            boolean paid = steamPayment.attemptPayment(remaining, heated, MAX_PHYSICAL_PAYMENT, () -> {
                markDirty();
                GTSRHatchFluidAccess.payWorkingFluid(steamSources(), mDualInputHatches, request, amount -> {
                    steamPayment.paid(amount, heated);
                    SteamCoolingSupport.recordFuelPayment(cooling, fuelAccount, candidate, amount, divisor);
                    markDirty();
                });
            });
            markDirty();
            if (!paid) return uncertainPaymentResult();
        }
        if (!fuelAccount
            .spend(candidate, receiptPrice, divisor, SteamCoolingSupport.hasFuelCoolingReceiver(cooling, candidate))) {
            if (steamPayment.prepaid() == 0) receiptFuel = null;
            return CheckRecipeResultRegistry.NO_RECIPE;
        }
        if (steamPayment.prepaid() != 0) steamPayment.spend(steamPayment.prepaid());
        if (continuingBatch) batchCyclesLeft--;
        else if (batchMode && tier == mSetTier) {
            batchFuel = candidate;
            batchTier = tier;
            batchModeIndex = mode;
            batchCyclesLeft = additionalBatchCycles(candidate);
        }
        int initialWork = candidate == carryFuel && mode == cycleMode
            && tier == cycleTier
            && receiptWorkPerTick == cycleWorkPerTick ? carryWork : 0;
        cycleFuel = candidate;
        cycleWorkPerTick = receiptWorkPerTick;
        cycleMode = mode;
        cycleTier = tier;
        cycleOutput = waterOutput;
        cycleSuperheated = !candidate.condenses();
        mMaxProgresstime = SteamFluidDrillCycle.TICKS;
        mProgresstime = initialWork;
        mEfficiencyIncrease = receiptEfficiency;
        mOutputFluids = output;
        receiptFuel = null;
        SteamCoolingSupport.flushFuelCooling(cooling, fuelAccount);
        markDirty();
        updateSlots();
        return CheckRecipeResultRegistry.SUCCESSFUL;
    }

    private static int additionalBatchCycles(SteamFuel fuel) {
        return 128 * SteamFluidDrillCycle.workPerTick(fuel) / SteamFluidDrillCycle.TICKS - 1;
    }

    @Override
    protected boolean addFluidOutputs(FluidStack[] fluids) {
        if (fluids.length != 1 || fluids[0] == null) return super.addFluidOutputs(fluids);
        paidCycleOutput.complete(fluids[0], this::addOutputPartial);
        markDirty();
        return true;
    }

    private boolean outputBlocked(FluidStack[] output) {
        if (!voidingMode.protectFluid || output == null
            || output.length == 0
            || output[0] == null
            || output[0].amount <= 0) {
            return false;
        }
        if (!paidCycleOutput.hasPending() && output.length == 1) {
            FluidStack single = output[0];
            int remaining = single.amount;
            for (int i = 0, n = mOutputHatches.size(); i < n; i++) {
                gregtech.api.metatileentity.implementations.MTEHatchOutput hatch = mOutputHatches.get(i);
                if (hatch == null || !hatch.isValid()) continue;
                int accepted = hatch.fill(ForgeDirection.UNKNOWN, single, false);
                if (accepted >= remaining) return false;
                remaining -= accepted;
            }
        }
        return new VoidProtectionHelper().setMachine(this)
            .setFluidOutputs(output)
            .build()
            .isFluidFull();
    }

    /** A withdrawal started by a pre-upgrade save retains its original steam identity and output rule. */
    private CheckRecipeResult finishLegacyDrillPayment() {
        if (steamPayment.isUncertain()) return uncertainPaymentResult();
        int fuel = selectSteam();
        if (fuel == 0) {
            mEfficiency = 0;
            return CheckRecipeResultRegistry.NO_RECIPE;
        }
        boolean isSuperheated = fuel == 2;
        int waterOutput = outputForSteam(isSuperheated);
        FluidStack[] output = getOutputFluid(waterOutput);

        if (outputBlocked(output)) {
            mOutputFluids = null;
            mMaxProgresstime = 0;
            return CheckRecipeResultRegistry.FLUID_OUTPUT_FULL;
        }

        boolean stateChanged = false;
        int remaining = Math.max(0, getSteamPerSecond() - steamPayment.prepaid());
        if (remaining > 0) {
            FluidStack request = isSuperheated ? FluidRegistry.getFluidStack("ic2superheatedsteam", remaining)
                : Materials.Steam.getGas(remaining);
            // Record each actual receipt immediately; a short network withdrawal cannot disappear or produce a batch.
            final boolean[] paymentMutated = { false };
            boolean confirmed = steamPayment.attemptPayment(remaining, isSuperheated, () -> {
                paymentMutated[0] = true;
                GTSRHatchFluidAccess.payWorkingFluid(
                    steamSources(),
                    mDualInputHatches,
                    request,
                    paid -> { steamPayment.paid(paid, isSuperheated); });
            });
            stateChanged = paymentMutated[0];
            if (!confirmed) {
                if (stateChanged) markDirty();
                return uncertainPaymentResult();
            }
        }
        if (steamPayment.prepaid() < getSteamPerSecond()) {
            mOutputFluids = null;
            mMaxProgresstime = 0;
            mEfficiency = 0;
            if (stateChanged) markDirty();
            return CheckRecipeResultRegistry.NO_RECIPE;
        }
        steamPayment.spend(getSteamPerSecond());
        cycleOutput = waterOutput;
        cycleFuel = null;
        cycleWorkPerTick = 1;
        cycleSuperheated = isSuperheated;
        mMaxProgresstime = SteamFluidDrillCycle.TICKS;
        mEfficiencyIncrease = getEfficiencyIncrease();
        SteamCoolingSupport.pushCoolingProducts((ICoolingHatchHolder) this, getSteamPerSecond(), isSuperheated);
        mOutputFluids = output;
        markDirty();
        updateSlots();
        return CheckRecipeResultRegistry.SUCCESSFUL;
    }

    private CheckRecipeResult uncertainPaymentResult() {
        mOutputFluids = null;
        mMaxProgresstime = 0;
        mEfficiency = 0;
        return SimpleCheckRecipeResult.ofFailurePersistOnShutdown("gtsr_working_fluid_uncertain");
    }

    @Override
    public int getTierRecipes() {
        return 0;
    }

    @Override
    public RecipeMap<?> getRecipeMap() {
        return GTSRRecipeMaps.steamFluidDrillRecipes;
    }

    @Override
    public boolean supportsPowerPanel() {
        return false;
    }

    @Override
    protected IIconContainer getInactiveOverlay() {
        return Textures.BlockIcons.OVERLAY_FRONT_WATER_PUMP;
    }

    @Override
    protected IIconContainer getActiveOverlay() {
        return Textures.BlockIcons.OVERLAY_FRONT_WATER_PUMP_ACTIVE;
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
        tt.addMachineType(StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.type"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.desc"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.desc2"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.desc2_2"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.desc2_3"))
            .addInfo(EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.mode_switch"))
            .addInfo(EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.mode_penalty"))
            .addInfo(
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.mode_bronze_only"))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.output_rates"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.rate_water"))
            .addInfo(
                EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.rate_distilled"))
            .addInfo(EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.rate_brine"))
            .addInfo(EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.rate_lava"))
            .addInfo(
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.high_steam_cost"))
            .addSeparator()
            .addInfo(EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.cycle_cost"))
            .addInfo(EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.superheated"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.steam_payment"))
            .addInfo(GTSRUtils.getAddedByLine());
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.STEAM_FLUID_DRILL)) {
            tt.beginStructureBlock(5, 6, 5, false)
                .addCasingInfoMin(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.mechanical_casing"),
                    MIN_MECHANICAL_CASINGS,
                    false)
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.structure.SteamFluidDrill.hatches"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.structurelib.ordinary_steam_material_levels"))
                .addController(StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.ctrl"))
                .addOtherStructurePart(
                    StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.steam_input"),
                    StatCollector.translateToLocal("gtsr.tooltip.shared.any_casing"),
                    1)
                .addOutputHatch(StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.output_hatch"), 1)
                .addStructureInfo("")
                .addStructureInfo(
                    EnumChatFormatting.BLUE + "Bronze"
                        + EnumChatFormatting.DARK_PURPLE
                        + "/"
                        + EnumChatFormatting.BLUE
                        + "Steel "
                        + EnumChatFormatting.DARK_PURPLE
                        + "Tier")
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.casing"), 11, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.pipe"), 3, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.gear_box"), 4, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.frame"), 10, false)
                .addSubChannelUsage(GTSRStructureChannels.CASING)
                .addStructureHint("gtsr.tooltip.shared.no_maintenance")
                .addStructureHint("gtsr.tooltip.fluid_drill.hint_bronze")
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
        aNBT.setInteger("mSetTier", mSetTier);
        aNBT.setInteger("mOutputMode", mOutputMode);
        aNBT.setInteger("gtsrDrillPaidSteam", steamPayment.prepaid());
        aNBT.setBoolean("gtsrDrillPaidSuperheated", steamPayment.superheated());
        aNBT.setBoolean("gtsrDrillPaymentUncertain", steamPayment.isUncertain());
        aNBT.setInteger("gtsrDrillUnresolvedRequest", steamPayment.unresolvedRequest());
        aNBT.setInteger("gtsrDrillCycleOutput", cycleOutput);
        aNBT.setBoolean("gtsrDrillCycleSuperheated", cycleSuperheated);
        if (cycleFuel != null) aNBT.setString("gtsrDrillCycleFuel", cycleFuel.name());
        aNBT.setInteger("gtsrDrillCycleWorkPerTick", cycleWorkPerTick);
        aNBT.setInteger("gtsrDrillCycleMode", cycleMode);
        aNBT.setInteger("gtsrDrillCycleTier", cycleTier);
        if (batchCyclesLeft > 0 && batchFuel != null) {
            aNBT.setString("gtsrDrillBatchFuel", batchFuel.name());
            aNBT.setInteger("gtsrDrillBatchMode", batchModeIndex);
            aNBT.setInteger("gtsrDrillBatchTier", batchTier);
            aNBT.setInteger("gtsrDrillBatchCyclesLeft", batchCyclesLeft);
        }
        aNBT.setBoolean("gtsrDrillResetEfficiency", resetEfficiencyAfterBatch);
        aNBT.setTag("gtsrDrillFuelAccount", fuelAccount.save());
        paidCycleOutput.save(aNBT);
        if (receiptFuel != null) {
            aNBT.setString("gtsrDrillReceiptFuel", receiptFuel.name());
            aNBT.setInteger("gtsrDrillReceiptWorkPerTick", receiptWorkPerTick);
            aNBT.setInteger("gtsrDrillReceiptPrice", receiptPrice);
            aNBT.setInteger("gtsrDrillReceiptOutput", receiptOutput);
            aNBT.setInteger("gtsrDrillReceiptMode", receiptMode);
            aNBT.setInteger("gtsrDrillReceiptTier", receiptTier);
            aNBT.setInteger("gtsrDrillReceiptEfficiency", receiptEfficiency);
        }
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        mSetTier = aNBT.getInteger("mSetTier");
        mOutputMode = aNBT.getInteger("mOutputMode");
        cycleFuel = SteamFuel.load(aNBT.getString("gtsrDrillCycleFuel"));
        cycleWorkPerTick = SteamFluidDrillCycle
            .restoredWorkPerTick(aNBT.getInteger("gtsrDrillCycleWorkPerTick"), cycleFuel);
        cycleMode = aNBT.getInteger("gtsrDrillCycleMode");
        cycleTier = aNBT.getInteger("gtsrDrillCycleTier");
        batchFuel = SteamFuel.load(aNBT.getString("gtsrDrillBatchFuel"));
        batchModeIndex = aNBT.getInteger("gtsrDrillBatchMode");
        batchTier = aNBT.getInteger("gtsrDrillBatchTier");
        batchCyclesLeft = batchFuel != null && batchFuel.isAllowed(batchTier)
            && batchModeIndex >= 0
            && batchModeIndex <= 3
                ? Math.max(0, Math.min(additionalBatchCycles(batchFuel), aNBT.getInteger("gtsrDrillBatchCyclesLeft")))
                : 0;
        resetEfficiencyAfterBatch = aNBT.getBoolean("gtsrDrillResetEfficiency");
        fuelAccount.load(aNBT.getCompoundTag("gtsrDrillFuelAccount"));
        paidCycleOutput.load(aNBT);
        receiptFuel = SteamFuel.load(aNBT.getString("gtsrDrillReceiptFuel"));
        receiptWorkPerTick = SteamFluidDrillCycle
            .restoredWorkPerTick(aNBT.getInteger("gtsrDrillReceiptWorkPerTick"), receiptFuel);
        receiptPrice = aNBT.getInteger("gtsrDrillReceiptPrice");
        receiptOutput = aNBT.getInteger("gtsrDrillReceiptOutput");
        receiptMode = aNBT.getInteger("gtsrDrillReceiptMode");
        receiptTier = aNBT.getInteger("gtsrDrillReceiptTier");
        receiptEfficiency = aNBT.getInteger("gtsrDrillReceiptEfficiency");
        boolean invalidReceipt = receiptFuel != null && (receiptPrice <= 0 || receiptPrice > MAX_PHYSICAL_PAYMENT
            || receiptOutput <= 0
            || receiptMode < 0
            || receiptMode > 3
            || !receiptFuel.isAllowed(receiptTier)
            || receiptEfficiency <= 0);
        steamPayment.restore(
            aNBT.getInteger("gtsrDrillPaidSteam"),
            aNBT.getBoolean("gtsrDrillPaidSuperheated"),
            aNBT.getBoolean("gtsrDrillPaymentUncertain") || invalidReceipt,
            aNBT.getInteger("gtsrDrillUnresolvedRequest"),
            receiptFuel == null ? HIGH_STEAM_PER_SECOND : MAX_PHYSICAL_PAYMENT);
        cycleOutput = Math.max(0, aNBT.getInteger("gtsrDrillCycleOutput"));
        cycleSuperheated = aNBT.getBoolean("gtsrDrillCycleSuperheated");
        if (cycleOutput == 0 && mMaxProgresstime > 0
            && mOutputFluids != null
            && mOutputFluids.length > 0
            && mOutputFluids[0] != null) cycleOutput = mOutputFluids[0].amount;
    }

    public boolean hasSuperheatedSteamInHatch() {
        // v1.10.6：统一走 SteamCoolingSupport（mSteamInputFluids 本地罐 + mInputHatches 3参 drain 探测）
        return SteamCoolingSupport.hasSuperheatedSteam(this);
    }

    @Override
    protected void drawTexts(DynamicPositionedColumn screenElements, SlotWidget inventorySlot) {
        super.drawTexts(screenElements, inventorySlot);
        screenElements.widget(new FakeSyncWidget.IntegerSyncer(() -> mSetTier, val -> mSetTier = val))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mEfficiency, val -> mEfficiency = val))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mOutputMode, val -> mOutputMode = val))
            .widget(new FakeSyncWidget.IntegerSyncer(this::calculateFinalWaterOutput, val -> syncedOutput = val))
            .widget(new FakeSyncWidget.IntegerSyncer(this::displayedFuelIndex, val -> syncedFuel = val))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                        + EnumChatFormatting.GOLD
                        + (OrdinarySteamMaterials.displayName(mSetTier))))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.steam_type")
                        + EnumChatFormatting.YELLOW
                        + displayedFuelName(displayedFuelIndex())))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.fluid_drill.output_mode")
                        + EnumChatFormatting.LIGHT_PURPLE
                        + getOutputModeDisplayName()))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.fluid_drill.efficiency")
                        + EnumChatFormatting.GREEN
                        + String.format("%.1f%%", mEfficiency / 100F)))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.fluid_drill.output")
                        + EnumChatFormatting.LIGHT_PURPLE
                        + NumberFormatUtil.formatNumber(calculateFinalWaterOutput())
                        + " L/s"));
    }

    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        return new com.miaokatze.gtsr.common.gui.MTESteamFluidDrillGui(this);
    }

    public String getOutputModeDisplayName() {
        return getOutputModeDisplayName(mOutputMode);
    }

    public String getOutputModeDisplayName(int outputMode) {
        switch (outputMode) {
            case 1:
                return StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.mode_distilled");
            case 2:
                return StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.mode_brine");
            case 3:
                return StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.mode_lava");
            default:
                return StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.mode_water");
        }
    }

    @Override
    public String[] getInfoData() {
        if (!mMachine) {
            return new String[] {
                EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.type"),
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building") };
        }
        float efficiencyPercent = mEfficiency / 100F;
        int currentOutput = calculateFinalWaterOutput();
        String tierText = OrdinarySteamMaterials.displayName(mSetTier);
        String steamType = displayedFuelName(displayedFuelIndex());
        return new String[] { EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.fluid_drill.type"),
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                + EnumChatFormatting.GOLD
                + tierText,
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.steam_type")
                + EnumChatFormatting.YELLOW
                + steamType,
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.fluid_drill.output_mode")
                + EnumChatFormatting.LIGHT_PURPLE
                + getOutputModeDisplayName(),
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.fluid_drill.efficiency")
                + EnumChatFormatting.GREEN
                + String.format("%.1f%%", efficiencyPercent),
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.fluid_drill.output")
                + EnumChatFormatting.LIGHT_PURPLE
                + NumberFormatUtil.formatNumber(currentOutput)
                + " L/s" };
    }

    @Override
    public MachineVisualState visualState() {
        return machineVisualState;
    }

    @Override
    public MachineVisualDefinition visualDefinition() {
        return MachineVisualDefinition.get("steam_fluid_drill");
    }

    @Override
    public boolean needsClientTick() {
        return true;
    }

    @Override
    protected void incrementProgressTime() {
        if (cycleFuel == null) super.incrementProgressTime();
        else {
            int work = Math.min(cycleWorkPerTick, mMaxProgresstime - mProgresstime);
            mProgresstime += work;
            carryWork = cycleWorkPerTick - work;
            carryFuel = cycleFuel;
        }
        machineVisualState.advanced(getBaseMetaTileEntity().getTimer());
    }

    @Override
    protected void runMachine(IGregTechTileEntity tile, long tick) {
        carryWork = 0;
        carryFuel = null;
        if (mMaxProgresstime > 0 && !tile.isAllowedToWork()) return;
        super.runMachine(tile, tick);
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        super.onPostTick(aBaseMetaTileEntity, aTick);
        machineVisualState.observe(this, aTick, mMachine, mProgresstime, mMaxProgresstime, true);
    }
}
