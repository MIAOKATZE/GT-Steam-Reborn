// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.onElementPass;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.minimumCasings;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.google.common.collect.ImmutableList;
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
import com.miaokatze.gtsr.api.recipe.GTSRRecipeMaps;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.gui.MTESiemensMartinFurnaceGui;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRMultiBlockBase;
import com.miaokatze.gtsr.common.machine.base.MTEHatchPressureSteamInput;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.ReviewedStructure;
import com.miaokatze.gtsr.common.structure.ReviewedStructure.Offsets;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.common.workeffects.FireboxEffects;
import com.miaokatze.gtsr.compat.gtnl.IndependentSteamSupport;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IHatchElement;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.logic.ProcessingLogic;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.recipe.check.SimpleCheckRecipeResult;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.api.util.IGTHatchAdder;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.api.util.OverclockCalculator;
import gregtech.api.util.ParallelHelper;
import gregtech.api.util.shutdown.ShutDownReasonRegistry;
import gregtech.common.blocks.BlockCasings2;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;
import gregtech.common.tileentities.machines.IDualInputHatch;

@IMetaTileEntity.SkipGenerateDescription
public class MTESiemensMartinFurnace extends MTEGTSRMultiBlockBase<MTESiemensMartinFurnace>
    implements ISurvivalConstructable, MachineVisualHost, FireboxEffects.Host {

    private static final MachineVisualDefinition WORK_VISUAL = MachineVisualDefinition
        .effects("siemens_martin_furnace", -7, -2, -3, 7, 17, 9);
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

    // Only retained mechanical casings on hatch-replaceable positions count toward this minimum.
    private static final int REPLACEABLE_CASING_POSITIONS = 318;
    private static final int MIN_MECHANICAL_CASINGS = minimumCasings(REPLACEABLE_CASING_POSITIONS);
    private int mMechanicalCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int HORIZONTAL_OFF_SET = 7;
    private static final int VERTICAL_OFF_SET = 16;
    private static final int DEPTH_OFF_SET = 3;

    private static final int SUPERHEATED_STEAM_COST = 300;
    private static final int SUPERHEATED_STEAM_COST_OVERHEAT = 3_000;
    private static final int SUPERHEATED_STEAM_COST_MAX = 1_500;
    private static final double TEMPERATURE_INCREMENT = 0.00025d;
    private static final double TEMPERATURE_DECREMENT = 0.001d;
    private static final double OVERHEAT_INCREMENT = 0.0001d; // +0.01%/s above 100%
    private static final double OVERHEAT_DECREMENT = 0.01d; // -1%/s when not running
    private static final double MAX_OVERHEAT = 2.0d; // 200%
    private static final double RECIPE_TIME_REDUCTION_PER_PERCENT = 0.005d; // 0.5% per 1% above 100%
    private static final double MAX_RECIPE_TIME_REDUCTION = 0.5d; // 50% max reduction
    // 基础配方时间倍率：配方时间缩小到配方表的37.5%（在过热削减之前应用）
    private static final double RECIPE_TIME_BASE_FACTOR = 0.375d;
    // 并行：100%炉温 = 128并行，200%炉温线性提升至256并行
    private static final int BASE_PARALLEL = 128;
    private static final int MAX_PARALLEL = 256;
    // 运行配方时空气消耗：1000 L/s = 50 L/tick（预热不消耗空气）
    private static final int AIR_COST_PER_TICK = 50;
    private static final int AIR_COST_PER_SECOND = 1_000;

    private static IStructureDefinition<MTESiemensMartinFurnace> STRUCTURE_DEFINITION = null;
    private static ReviewedStructure<MTESiemensMartinFurnace> REVIEWED_DEFINITION;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);

    public double mFurnaceTemperature = 0.0d;
    private final List<MTEHatchPressureSteamInput> mPressureSteamInputs = new ArrayList<>();
    public boolean mAirSupplyOK = true;

    void addPressureSteamInput(MTEHatchPressureSteamInput hatch) {
        addIfSmartInput(hatch);
        mPressureSteamInputs.add(hatch);
    }

    private boolean addPressureSteamToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (PipelessSteamSupport.add(this, aTileEntity, aBaseCasingIndex)) return true;
        if (aTileEntity == null) return false;
        IMetaTileEntity mte = aTileEntity.getMetaTileEntity();
        if (mte instanceof MTEHatchPressureSteamInput hatch) {
            addPressureSteamInput(hatch);
            return true;
        }
        return false;
    }

    /**
     * 添加流体输入仓到机器列表（用于输入空气）。
     * 巨型空气输入仓（MTEMegaAirInputHatch）继承 MTEHatchInput，会被此方法接受。
     */
    public boolean addInputHatchToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (PipelessSteamSupport.add(this, aTileEntity, aBaseCasingIndex)) return true;
        if (aTileEntity == null) return false;
        IMetaTileEntity aMetaTileEntity = aTileEntity.getMetaTileEntity();
        if (aMetaTileEntity == null) return false;
        if (aMetaTileEntity instanceof MTEHatchInput hatch) {
            addIfSmartInput(hatch);
            hatch.mRecipeMap = getRecipeMap();
            hatch.updateTexture(aBaseCasingIndex);
            return mInputHatches.add(hatch);
        }
        return false;
    }

    // v1.9.39 修复：样板输入仓（MTEHatchCraftingInputME/Slave，implements IDualInputHatch）重定向到
    // mDualInputHatches（仿 GT5U addInputBusToMachineList）。此前裸 instanceof 会把样板仓收进
    // mInputBusses，随后被 GT5U getAllStoredInputs 对 CraftingInputME 的显式跳过逻辑忽略，
    // 导致样板输入静默失效（结构能成型、配方永不消耗）。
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

    /** Declares the same legal hatch types for world checks, NEI and native construction. */
    private enum SiemensMartinHatchElement implements IHatchElement<MTESiemensMartinFurnace> {

        InputBus(MTESiemensMartinFurnace::addInputBusToMachineList, MTEHatchInputBus.class) {

            @Override
            public List<Class<? extends IMetaTileEntity>> mteBlacklist() {
                return ImmutableList.of();
            }
        },
        InputHatch(MTESiemensMartinFurnace::addInputHatchToMachineList, MTEHatchInput.class) {

            @Override
            public List<Class<? extends IMetaTileEntity>> mteBlacklist() {
                return ImmutableList.of();
            }
        },
        OutputBus(MTESiemensMartinFurnace::addOutputBusToMachineList, MTEHatchOutputBus.class) {

            @Override
            public List<Class<? extends IMetaTileEntity>> mteBlacklist() {
                return ImmutableList.of();
            }
        },
        PressureSteamInput(MTESiemensMartinFurnace::addPressureSteamToMachineList, MTEHatchPressureSteamInput.class) {

            @Override
            public List<Class<? extends IMetaTileEntity>> mteBlacklist() {
                return ImmutableList.of();
            }
        };

        private final List<Class<? extends IMetaTileEntity>> mteClasses;
        private final IGTHatchAdder<MTESiemensMartinFurnace> adder;

        @SafeVarargs
        SiemensMartinHatchElement(IGTHatchAdder<MTESiemensMartinFurnace> adder,
            Class<? extends IMetaTileEntity>... classes) {
            this.mteClasses = Collections.unmodifiableList(Arrays.asList(classes));
            this.adder = adder;
        }

        @Override
        public boolean matchesHatch(IMetaTileEntity tile) {
            return PipelessSteamSupport.matches(tile, mteClasses());
        }

        @Override
        public List<? extends Class<? extends IMetaTileEntity>> mteClasses() {
            return PipelessSteamSupport.candidates(mteClasses, this == PressureSteamInput);
        }

        @Override
        public IGTHatchAdder<? super MTESiemensMartinFurnace> adder() {
            return adder;
        }

        @Override
        public long count(MTESiemensMartinFurnace t) {
            return switch (this) {
                case InputBus -> t.mInputBusses.size() + t.mDualInputHatches.size();
                case InputHatch -> t.mInputHatches.size();
                case OutputBus -> t.mOutputBusses.size();
                case PressureSteamInput -> t.mPressureSteamInputs.size() + PipelessSteamSupport.count(t);
            };
        }

        @Override
        public String getDescriptionLangKey() {
            return switch (this) {
                case InputBus -> "GT5U.MBTT.InputBus";
                case InputHatch -> "GT5U.MBTT.InputHatch";
                case OutputBus -> "GT5U.MBTT.OutputBus";
                case PressureSteamInput -> "GTSR.HatchElement.PressureSteamInput";
            };
        }

        @Override
        public String getDisplayName() {
            return StatCollector.translateToLocal(getDescriptionLangKey());
        }
    }

    public MTESiemensMartinFurnace(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
        registerProgressEntries();
    }

    public MTESiemensMartinFurnace(String aName) {
        super(aName);
        registerProgressEntries();
    }

    // GTSR 进度词条：注册顺序 = GUI 终端显示顺序（炉温；状态/蒸汽消耗/并行/空气/过热缩减/配方为文本行保留在 GUI）
    private void registerProgressEntries() {
        // 炉温：>100% 时粉紫、否则红色（与 GUI 原逻辑一致，formatter 内按值取色）
        registerEntryCustom(
            "temperature",
            "gtsr.gui.siemens_martin.temperature",
            EnumChatFormatting.RED,
            () -> mFurnaceTemperature * 100.0d,
            v -> (v > 100.0d ? EnumChatFormatting.LIGHT_PURPLE : EnumChatFormatting.RED) + String.format("%.1f%%", v));
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTESiemensMartinFurnace(mName);
    }

    public String getMachineType() {
        return "Siemens-Martin Furnace";
    }

    protected int getCasingTextureID() {
        return ((BlockCasings2) GregTechAPI.sBlockCasings2).getTextureIndex(0);
    }

    protected void updateHatchTexture() {
        int textureID = getCasingTextureID();
        // v1.9.41 修复：补 mInputHatches（空气输入仓，InputHatch 元素注册）与 mDualInputHatches（样板仓）
        for (MTEHatch h : mInputHatches) h.updateTexture(textureID);
        for (MTEHatch h : mPressureSteamInputs) h.updateTexture(textureID);
        for (MTEHatch h : mInputBusses) h.updateTexture(textureID);
        for (MTEHatch h : mOutputBusses) h.updateTexture(textureID);
        if (mDualInputHatches != null) {
            for (IDualInputHatch dualHatch : mDualInputHatches) {
                if (dualHatch != null) dualHatch.updateTexture(textureID);
            }
        }
        PipelessSteamSupport.updateTextures(this, getCasingTextureID());
    }

    @Override
    public IStructureDefinition<MTESiemensMartinFurnace> getStructureDefinition() {
        if (STRUCTURE_DEFINITION == null) {
            final int casingIndex = GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings2, 0);

            STRUCTURE_DEFINITION = StructureDefinition.<MTESiemensMartinFurnace>builder()
                .addShape(
                    STRUCTURE_PIECE_MAIN,
                    transpose(
                        new String[][] {
                            { "              ", "              ", "              ", "      BBBG    ", "     B   BG   ",
                                "    B     B   ", "    B     B   ", "    B     B   ", "     B   BG   ",
                                "      BBBG    ", "              ", "              " },
                            { "              ", "              ", "              ", "      BBBG    ", "     BGGGBG   ",
                                "    BGGGGGB   ", "    BGGGGGB   ", "    BGGGGGB   ", "     BGGGBG   ",
                                "      BBBG    ", "              ", "              " },
                            { "              ", "              ", "              ", "      BBBG    ", "     B   BG   ",
                                "    B     B   ", "    B     B   ", "    B     B   ", "     B   BG   ",
                                "      BBBG    ", "              ", "              " },
                            { "              ", "              ", "              ", "      BBBG    ", "     B   BG   ",
                                "    B     B   ", "    B     B   ", "    B     B   ", "     B   BG   ",
                                "      BBBG    ", "              ", "              " },
                            { "              ", "              ", "              ", "      BBBG    ", "     B   BG   ",
                                "    B     B   ", "    B     B   ", "    B     B   ", "     B   BG   ",
                                "      BBBG    ", "              ", "              " },
                            { "              ", "              ", "              ", "      BBBG    ", "     B   BG   ",
                                "    B     B   ", "    B     B   ", "    B     B   ", "     B   BG   ",
                                "      BBBG    ", "              ", "              " },
                            { "              ", "              ", "              ", "      BBBG    ", "     B   BG   ",
                                "    B     B   ", "    B     B   ", "    B     B   ", "     B   BG   ",
                                "      BBBG    ", "              ", "              " },
                            { " GFG          ", " F F          ", "F   F         ", "F   F BBBG    ", "F   FB   BG   ",
                                "F   B     B   ", "F   B     B   ", "F   B     B   ", "F   FB   BG   ",
                                "F   F BBBG    ", " F F          ", " GFG          " },
                            { " GFG          ", " FGF          ", "FGGGF         ", "FGGGF BBBG    ", "FGGGFB   BG   ",
                                "FGGGB     B   ", "FGGGB     B   ", "FGGGB     B   ", "FGGGFB   BG   ",
                                "FGGGF BBBG    ", " FGF          ", " GFG          " },
                            { " GFG          ", " F F          ", "F   F         ", "F   F BBBG    ", "F   FB   BG   ",
                                "F   B     B   ", "F   B     B   ", "F   B     B   ", "F   FB   BG   ",
                                "F   F BBBG    ", " F F          ", " GFG          " },
                            { " GFG          ", " F F          ", "F   F         ", "F   F BBBG    ", "F   FB   BG   ",
                                "F   B     B   ", "F   B     B   ", "F   B     B   ", "F   FB   BG   ",
                                "F   F BBBG    ", " F F          ", " GFG          " },
                            { " GFG          ", " F F          ", "F   F         ", "F   F BBBG    ", "F   FB   BG   ",
                                "F   B     B   ", "F   C     B   ", "F   B     B   ", "F   FB   BG   ",
                                "F   F BBBG    ", " F F          ", " GFG          " },
                            { " GFG          ", " F F          ", "F   F         ", "F   F BBBG    ", "F   FB   BG   ",
                                "F   B     B   ", "F   C     B   ", "F   B     B   ", "F   FB   BG   ",
                                "F   F BBBG    ", " F F          ", " GFG          " },
                            { " GFG          ", " F F          ", "F   F         ", "F   F BBBG    ", "F   FB   BG   ",
                                "F   B     B   ", "F   C     B   ", "F   B     B   ", "F   FB   BG   ",
                                "F   F BBBG    ", " F F          ", " GFG          " },
                            { " GFG          ", " F F          ", "F   F         ", "F   F BBBG    ", "F   FB   BGF  ",
                                "F   B     BFF ", "F   C     BFFF", "F   B     BFF ", "F   FB   BGF  ",
                                "F   F BBBG    ", " F F          ", " GFG          " },
                            { " GFG          ", " F F          ", "F   F     BBB ", "F   F BBBGBBB ", "F   FB   BBFB ",
                                "F   B     BFF ", "F   C     CCFF", "F   B     BFF ", "F   FB   BGF  ",
                                "F   F BBBG    ", " F F          ", " GFG          " },
                            { " GFG          ", " F F      BBB ", "F   F     BCB ", "F   F B~BGBCB ", "F   FB   BDCD ",
                                "F   B     BCF ", "F   C     CCFF", "F   B     BFF ", "F   FB   BGF  ",
                                "F   F BBBG    ", " F F          ", " GFG          " },
                            { " GFG          ", " F F      BBB ", "F   F BBB BCB ", "F   F BBBGBCB ", "F   FB   BDCD ",
                                "F   B     BCF ", "F   B     CCFF", "F   B     BFF ", "F   FB   BGF  ",
                                "F   F BBBG    ", " F F          ", " GFG          " },
                            { " GEG          ", " EEE  BBB BBB ", "EEEEE BBB BBB ", "EEEEE EEEGBBB ", "EEEEEEEEEEDED ",
                                "EEEEEEEEEEEEE ", "EEEEEEEEEEEEEE", "EEEEEEEEEEEEE ", "EEEEEEEEEEGE  ",
                                "EEEEE EEEG    ", " EEE          ", " GEG          " } }))
                .addElement('~', onElementPass(x -> {}, ofBlock(GregTechAPI.sBlockCasings2, 0)))
                .addElement(
                    'B',
                    ofChain(
                        buildHatchAdder(MTESiemensMartinFurnace.class).atLeast(SiemensMartinHatchElement.InputBus)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTESiemensMartinFurnace.class).atLeast(SiemensMartinHatchElement.InputHatch)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTESiemensMartinFurnace.class).atLeast(SiemensMartinHatchElement.OutputBus)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTESiemensMartinFurnace.class)
                            .atLeast(SiemensMartinHatchElement.PressureSteamInput)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        onElementPass(t -> t.mMechanicalCasingCount++, ofBlock(GregTechAPI.sBlockCasings2, 0))))
                .addElement('C', ofBlock(GregTechAPI.sBlockCasings2, 13))
                .addElement('D', ofBlock(GregTechAPI.sBlockCasings2, 3))
                .addElement('E', FireboxEffects.element(ofBlock(GregTechAPI.sBlockCasings3, 14)))
                .addElement('F', ofBlock(GregTechAPI.sBlockCasings4, 15))
                .addElement('G', ofBlock(GregTechAPI.sBlockFrames, Materials.Steel.mMetaItemSubID))
                .build();
        }
        if (!ControllerRevision.isNew(mName)) return STRUCTURE_DEFINITION;
        if (REVIEWED_DEFINITION == null) {
            REVIEWED_DEFINITION = ReviewedStructure
                .create(ControllerRevision.SIEMENS_MARTIN_FURNACE.designId(), STRUCTURE_DEFINITION);
        }
        return REVIEWED_DEFINITION;
    }

    private Offsets mainOffsets() {
        return getStructureDefinition() instanceof ReviewedStructure<?>reviewed ? reviewed.offsets(STRUCTURE_PIECE_MAIN)
            : LEGACY_OFFSETS;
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
        PipelessSteamSupport.clear(this);
        mMechanicalCasingCount = 0;
        mPressureSteamInputs.clear();

        Offsets offsets = mainOffsets();
        if (!checkPiece(STRUCTURE_PIECE_MAIN, offsets.a(), offsets.b(), offsets.c(), errors)) {
            return;
        }
        int requiredCasings = minimumCasings(getStructureDefinition(), STRUCTURE_PIECE_MAIN, MIN_MECHANICAL_CASINGS);
        if (mMechanicalCasingCount < requiredCasings) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        // A2：放宽蒸汽来源判定——耐压蒸汽仓、普通输入仓（含 ME 输入仓，经 GTSRHatchFluidAccess 供给超热蒸汽）
        // 任一存在即可；样板仓计入输入判定（与下方 mInputBusses 检查一致）。消耗路径已同时覆盖两类仓。
        if ((this.mPressureSteamInputs.isEmpty() && PipelessSteamSupport.count(this) == 0)
            && this.mInputHatches.isEmpty()
            && this.mDualInputHatches.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }
        // v1.9.39 修复：样板输入仓计入输入判定（重定向后位于 mDualInputHatches，不再计入 mInputBusses）
        if (this.mInputBusses.isEmpty() && this.mDualInputHatches.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }
        if (this.mOutputBusses.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        updateHatchTexture();
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        super.onPostTick(aBaseMetaTileEntity, aTick);
        if (!aBaseMetaTileEntity.isServerSide()) {
            workVisualState.observe(this, aTick, mMachine, mProgresstime, mMaxProgresstime, true);
            return;
        }

        if (GtsrStructureRecovery.isRecovering(this)) return;

        boolean batchTick = (aTick % 20 == 0);
        if (mMachine && aBaseMetaTileEntity.isAllowedToWork()) {
            if (mFurnaceTemperature < 1.0d && mMaxProgresstime > 0) {
                stopMachine(ShutDownReasonRegistry.POWER_LOSS);
            }

            if (batchTick) {
                // Determine 20-tick (1s) steam cost based on temperature and running state
                int steamCostPerSec = SUPERHEATED_STEAM_COST * 20; // default 6000 L/s
                if (mMaxProgresstime > 0) {
                    if (mFurnaceTemperature >= MAX_OVERHEAT) {
                        steamCostPerSec = SUPERHEATED_STEAM_COST_MAX; // 1500 L/s
                    } else if (mFurnaceTemperature >= 1.0d) {
                        steamCostPerSec = SUPERHEATED_STEAM_COST_OVERHEAT; // 3000 L/s
                    }
                }

                if (consumeSuperheatedSteam(steamCostPerSec)) {
                    // 运行配方时消耗空气（预热不消耗空气），空气不足时停止机器（类似蒸汽不足）
                    if (mMaxProgresstime > 0 && !consumeAir(AIR_COST_PER_SECOND)) {
                        mAirSupplyOK = false;
                        mFurnaceTemperature = Math.max(0.0d, mFurnaceTemperature - TEMPERATURE_DECREMENT * 20.0d);
                        stopMachine(ShutDownReasonRegistry.POWER_LOSS);
                    } else {
                        mAirSupplyOK = true;
                        if (mFurnaceTemperature < 1.0d) {
                            mFurnaceTemperature = Math.min(1.0d, mFurnaceTemperature + TEMPERATURE_INCREMENT * 20.0d);
                        }
                        // Overheat: only when running recipe, applied per second
                        else if (mMaxProgresstime > 0) {
                            mFurnaceTemperature = Math.min(MAX_OVERHEAT, mFurnaceTemperature + OVERHEAT_INCREMENT);
                        }
                    }
                } else {
                    mAirSupplyOK = true;
                    if (mFurnaceTemperature > 0.0d) {
                        mFurnaceTemperature = Math.max(0.0d, mFurnaceTemperature - TEMPERATURE_DECREMENT * 20.0d);
                    }
                    if (mMaxProgresstime > 0) {
                        stopMachine(ShutDownReasonRegistry.POWER_LOSS);
                    }
                }

                // Overheat decay when not running recipe, applied per second
                if (mMaxProgresstime <= 0 && mFurnaceTemperature > 1.0d) {
                    mFurnaceTemperature = Math.max(1.0d, mFurnaceTemperature - OVERHEAT_DECREMENT);
                }
            }
        } else if (mMachine && !aBaseMetaTileEntity.isAllowedToWork()) {
            if (mMaxProgresstime > 0) {
                stopMachine(ShutDownReasonRegistry.POWER_LOSS);
            }
            if (batchTick && mFurnaceTemperature > 0.0d) {
                mFurnaceTemperature = Math.max(0.0d, mFurnaceTemperature - TEMPERATURE_DECREMENT * 20.0d);
                // Overheat decay when not allowed to work
                if (mFurnaceTemperature > 1.0d) {
                    mFurnaceTemperature = Math.max(1.0d, mFurnaceTemperature - OVERHEAT_DECREMENT);
                }
            }
        } else if (!mMachine) {
            if (batchTick && mFurnaceTemperature > 0.0d) {
                mFurnaceTemperature = Math.max(0.0d, mFurnaceTemperature - TEMPERATURE_DECREMENT * 20.0d);
            }
        }
        workVisualState.observe(this, aTick, mMachine, mProgresstime, mMaxProgresstime, true);
    }

    /**
     * 从耐压蒸汽输入仓/流体输入仓累计消耗过热蒸汽。
     * v1.7.26 修复：原实现要求单个 hatch 一次满足全部 amount，当过热蒸汽分散在多个仓时
     * 会误判为蒸汽不足，触发 stopMachine(POWER_LOSS) 导致"有充足蒸汽却断点关机"。
     * 现改为两阶段累计消耗：先模拟遍历估算总量，再真正逐仓扣除。
     * v1.10.6 修复：ME 输入仓（mInputHatches，本地罐恒空）补充进探测与实扣路径，
     * 统一走 GTSRHatchFluidAccess（3 参 drain 模拟→实扣）。
     */
    private boolean consumeSuperheatedSteam(int amount) {
        if (PipelessSteamSupport.count(this) > 0) {
            if (amount <= 0) return true;
            FluidStack steam = FluidRegistry.getFluidStack("ic2superheatedsteam", 1);
            if (IndependentSteamSupport.available(this, mInputHatches, mPressureSteamInputs, steam, amount) < amount)
                return false;
            return IndependentSteamSupport.drain(this, mInputHatches, mPressureSteamInputs, steam, amount) == amount;
        }
        if (amount <= 0) return true;
        if (!hasEnoughSuperheatedSteam(amount)) return false;
        Fluid superheated = FluidRegistry.getFluid("ic2superheatedsteam");
        if (superheated == null) return false;

        // v1.10.8：实扣顺序调整——ME 仓先扣（易变源，网络量可能被其他机器抽走）、压力仓殿后（本地罐稳定），
        // 降低 TOCTOU 下"压力仓已扣但 ME 不足"的整 tick 蒸汽浪费。
        int remaining = amount;
        for (int i = 0, n = mInputHatches.size(); i < n; i++) {
            if (remaining <= 0) break;
            MTEHatch hatch = mInputHatches.get(i);
            if (hatch == null || !hatch.isValid()) continue;
            int drained = GTSRHatchFluidAccess.drainFluidExact(hatch, new FluidStack(superheated, remaining));
            remaining -= drained;
        }
        for (MTEHatchPressureSteamInput hatch : mPressureSteamInputs) {
            if (remaining <= 0) break;
            FluidStack drained = hatch.drain(remaining, false);
            if (drained == null || drained.amount <= 0
                || drained.getFluid() == null
                || !"ic2superheatedsteam".equals(
                    drained.getFluid()
                        .getName()))
                continue;
            int take = Math.min(remaining, drained.amount);
            FluidStack paid = hatch.drain(take, true);
            if (paid != null && paid.amount > 0 && paid.getFluid() == superheated) {
                remaining -= Math.min(take, paid.amount);
            }
        }
        return remaining <= 0;
    }

    /**
     * v1.10.8：仅探测超热蒸汽可用性（不消耗），供 checkProcessing 放行配方前预检。
     */
    private boolean hasEnoughSuperheatedSteam(int amount) {
        if (PipelessSteamSupport.count(this) > 0) {
            FluidStack steam = FluidRegistry.getFluidStack("ic2superheatedsteam", 1);
            return amount <= 0
                || IndependentSteamSupport.available(this, mInputHatches, mPressureSteamInputs, steam, amount)
                    >= amount;
        }
        if (amount <= 0) return true;
        Fluid superheated = FluidRegistry.getFluid("ic2superheatedsteam");
        if (superheated == null) return false;
        FluidStack want = new FluidStack(superheated, amount);
        int totalAvailable = 0;
        for (MTEHatchPressureSteamInput hatch : mPressureSteamInputs) {
            FluidStack drained = hatch.drain(amount, false);
            if (drained != null && drained.amount > 0
                && drained.getFluid() != null
                && "ic2superheatedsteam".equals(
                    drained.getFluid()
                        .getName())) {
                totalAvailable += drained.amount;
                if (totalAvailable >= amount) return true;
            }
        }
        for (int i = 0, n = mInputHatches.size(); i < n; i++) {
            MTEHatch hatch = mInputHatches.get(i);
            if (hatch == null || !hatch.isValid()) continue;
            FluidStack sim = GTSRHatchFluidAccess.probeFluidAmount(hatch, want);
            if (sim != null) {
                totalAvailable += sim.amount;
                if (totalAvailable >= amount) return true;
            }
        }
        return false;
    }

    /**
     * v1.10.8：仅探测空气可用性（不消耗），供 checkProcessing 放行配方前预检。
     */
    private boolean hasEnoughAir(int amount) {
        if (amount <= 0) return true;
        FluidStack airSample = Materials.Air.getGas(1);
        if (airSample == null || airSample.getFluid() == null) return false;
        // v1.10.60：窗口外 depleteInput 在 beta-1 + ME 仓会双扣，探测改访问层（getTankInfo 跨仓合计）
        return GTSRHatchFluidAccess.hasEnoughAcross(mInputHatches, Materials.Air.getGas(amount));
    }

    /**
     * 从流体输入仓累计消耗空气。
     * 仅接受 Materials.Air 对应的流体（"air"）。巨型空气输入仓（MTEMegaAirInputHatch）继承 MTEHatchInput，
     * 会被此方法遍历到。
     * v1.7.26 修复：与 consumeSuperheatedSteam 同理，改为两阶段累计消耗，
     * 避免空气分散在多个输入仓时误判为不足而触发 POWER_LOSS 关机。
     */
    private boolean consumeAir(int amount) {
        if (amount <= 0) return true;
        // v1.7.27 修复：Materials.Air 在 GT5U 中注册为 GAS（mGas 已设、mFluid 为 null），
        // 因此 getFluid(1) 返回 null，导致 consumeAir 始终返回 false，
        // 进而触发 stopMachine(POWER_LOSS) 让平炉运行一瞬后断电。
        // 改用 getGas(1) 获取有效的 FluidStack（fluid name 为 "air"，小写），
        // 与 GTSRRecipeLoader 中 Materials.Air.getGas(800) 的写法一致。
        FluidStack airSample = Materials.Air.getGas(1);
        if (airSample == null || airSample.getFluid() == null) return false;

        // v1.9.39 修复：改用父类 depleteInput（内部为 drain(UNKNOWN,...) 的 simulate→实扣两段式）。
        // 原实现用 MTEHatchInput 的 2 参 drain(int, boolean)，对 ME 输入仓（MTEHatchInputME，
        // 本地罐恒空）恒返回 null，导致 ME 仓供空气不可用。
        // v1.10.60：窗口外 depleteInput 在 beta-1 + ME 仓会双扣，实扣改访问层跨仓取流
        return GTSRHatchFluidAccess.depleteFluidAcross(mInputHatches, Materials.Air.getGas(amount)) >= amount;
    }

    @Override
    protected ProcessingLogic createProcessingLogic() {
        return new ProcessingLogic() {

            @Override
            protected OverclockCalculator createOverclockCalculator(GTRecipe recipe) {
                // 无电炉只按温度缩时，不将不足一 tick 的加速转换为额外并行。
                return super.createOverclockCalculator(recipe).setMaxTierSkips(Integer.MAX_VALUE)
                    .setNoOverclock(true);
            }

            @Override
            protected ParallelHelper createParallelHelper(GTRecipe recipe) {
                // 纯热机没有能源仓；配方的 EU 元数据不应限制并行或触发电力门控。
                long recipeBudget = Math.max(0L, recipe.mEUt) * Math.max(1, getMaxParallelRecipes());
                return super.createParallelHelper(recipe).setAvailableEUt(Math.max(32L, recipeBudget));
            }
        }.setMaxParallelSupplier(this::getMaxParallelRecipes)
            .setSpeedBonusSupplier(() -> {
                double overheatPercent = Math.max(0.0d, (mFurnaceTemperature - 1.0d) * 100.0d);
                double reduction = Math
                    .min(MAX_RECIPE_TIME_REDUCTION, overheatPercent * RECIPE_TIME_REDUCTION_PER_PERCENT);
                return RECIPE_TIME_BASE_FACTOR * (1.0d - reduction);
            });
    }

    @Override
    protected void setEnergyUsage(ProcessingLogic logic) {
        super.setEnergyUsage(logic);
        mEUt = 0;
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        if (mFurnaceTemperature < 1.0d) {
            if (hasInputItems()) {
                return SimpleCheckRecipeResult.ofFailure("gtsr.gui.siemens_martin.temperature_low");
            }
            return CheckRecipeResultRegistry.NO_RECIPE;
        }

        // v1.10.8：放行配方前先探测燃料可用性（蒸汽按当前温度成本、空气按运行成本）。
        // 原实现配方输入在父类窗口内先消耗、蒸汽/空气在 onPostTick 稍后检查，
        // 不足时 POWER_LOSS 且已消耗输入批次不退款——燃料不稳定时反复白丢整批输入。
        int probeSteamCost = SUPERHEATED_STEAM_COST;
        if (mFurnaceTemperature >= MAX_OVERHEAT) {
            probeSteamCost = SUPERHEATED_STEAM_COST_MAX / 20;
        } else if (mFurnaceTemperature >= 1.0d) {
            probeSteamCost = SUPERHEATED_STEAM_COST_OVERHEAT / 20;
        }
        if (!hasEnoughSuperheatedSteam(probeSteamCost) || !hasEnoughAir(AIR_COST_PER_TICK)) {
            return CheckRecipeResultRegistry.NO_FUEL_FOUND;
        }

        return super.checkProcessing();
    }

    private boolean hasInputItems() {
        for (MTEHatchInputBus bus : mInputBusses) {
            if (bus.getBaseMetaTileEntity() != null) {
                for (int i = 0; i < bus.getSizeInventory(); i++) {
                    if (bus.getStackInSlot(i) != null) {
                        return true;
                    }
                }
            }
        }
        // v1.10.4：样板仓（mDualInputHatches）计入输入物品判定（仅影响低炉温提示）
        for (IDualInputHatch dual : mDualInputHatches) {
            if (dual instanceof MTEHatchInputBus dualBus && dualBus.getBaseMetaTileEntity() != null) {
                for (ItemStack stack : dual.getAllItems()) {
                    if (stack != null) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Override
    public RecipeMap<?> getRecipeMap() {
        return GTSRRecipeMaps.siemensMartinRecipes;
    }

    @Override
    public int getMaxParallelRecipes() {
        if (mFurnaceTemperature < 1.0d) return 0;
        // 100%炉温 = BASE_PARALLEL，200%炉温线性提升至 MAX_PARALLEL
        if (mFurnaceTemperature <= 1.0d) return BASE_PARALLEL;
        double tempRatio = Math.min(1.0d, (mFurnaceTemperature - 1.0d) / (MAX_OVERHEAT - 1.0d));
        return (int) (BASE_PARALLEL + (MAX_PARALLEL - BASE_PARALLEL) * tempRatio);
    }

    @Override
    public int getMaxEfficiency(ItemStack aStack) {
        return 10000;
    }

    public int getTierRecipes() {
        return 0;
    }

    public boolean supportsPowerPanel() {
        return false;
    }

    @Override
    public boolean getDefaultHasMaintenanceChecks() {
        return false;
    }

    @Override
    protected MTEMultiBlockBaseGui<?> getGui() {
        return new MTESiemensMartinFurnaceGui(this);
    }

    @Deprecated
    @Override
    protected void drawTexts(DynamicPositionedColumn screenElements, SlotWidget inventorySlot) {
        super.drawTexts(screenElements, inventorySlot);
        screenElements
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW
                        + StatCollector.translateToLocal("gtsr.gui.siemens_martin.temperature")
                        + (mFurnaceTemperature > 1.0d ? EnumChatFormatting.LIGHT_PURPLE : EnumChatFormatting.RED)
                        + String.format("%.1f%%", mFurnaceTemperature * 100.0d)
                        + EnumChatFormatting.RESET))
            .widget(new TextWidget().setStringSupplier(() -> {
                String statusKey;
                EnumChatFormatting statusColor;
                if (mMaxProgresstime > 0) {
                    statusKey = "gtsr.gui.status.running";
                    statusColor = EnumChatFormatting.AQUA;
                } else if (mFurnaceTemperature > 0 && mFurnaceTemperature < 1.0d) {
                    statusKey = "gtsr.gui.siemens_martin.status.heating";
                    statusColor = EnumChatFormatting.YELLOW;
                } else {
                    statusKey = "gtsr.gui.status.idle";
                    statusColor = EnumChatFormatting.GRAY;
                }
                return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.status")
                    + " "
                    + statusColor
                    + StatCollector.translateToLocal(statusKey)
                    + EnumChatFormatting.RESET;
            }))
            .widget(new TextWidget().setStringSupplier(() -> {
                int steamCostLps;
                if (mMaxProgresstime > 0) {
                    if (mFurnaceTemperature >= MAX_OVERHEAT) {
                        steamCostLps = SUPERHEATED_STEAM_COST_MAX;
                    } else if (mFurnaceTemperature >= 1.0d) {
                        steamCostLps = SUPERHEATED_STEAM_COST_OVERHEAT;
                    } else {
                        steamCostLps = SUPERHEATED_STEAM_COST * 20;
                    }
                } else {
                    steamCostLps = SUPERHEATED_STEAM_COST * 20;
                }
                return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.siemens_martin.steam_cost")
                    + EnumChatFormatting.RED
                    + NumberFormatUtil.formatNumber(steamCostLps)
                    + " L/s"
                    + EnumChatFormatting.RESET;
            }))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.parallel")
                        + " "
                        + EnumChatFormatting.GOLD
                        + getMaxParallelRecipes()
                        + EnumChatFormatting.RESET))
            .widget(new TextWidget().setStringSupplier(() -> {
                // 空气状态显示：运行配方时显示消耗，空气不足时红色警告
                if (mMaxProgresstime > 0) {
                    String airKey = mAirSupplyOK ? "gtsr.gui.siemens_martin.air_ok" : "gtsr.gui.siemens_martin.air_low";
                    EnumChatFormatting airColor = mAirSupplyOK ? EnumChatFormatting.GREEN : EnumChatFormatting.RED;
                    return EnumChatFormatting.YELLOW
                        + StatCollector.translateToLocal("gtsr.gui.siemens_martin.air_status")
                        + airColor
                        + StatCollector.translateToLocal(airKey)
                        + EnumChatFormatting.GRAY
                        + " ("
                        + NumberFormatUtil.formatNumber(AIR_COST_PER_SECOND)
                        + " L/s)"
                        + EnumChatFormatting.RESET;
                }
                return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.siemens_martin.air_status")
                    + EnumChatFormatting.GRAY
                    + StatCollector.translateToLocal("gtsr.gui.siemens_martin.air_preheat_idle")
                    + EnumChatFormatting.RESET;
            }))
            .widget(new TextWidget().setStringSupplier(() -> {
                if (mFurnaceTemperature > 1.0d) {
                    double overheatPercent = (mFurnaceTemperature - 1.0d) * 100.0d;
                    double reduction = Math
                        .min(MAX_RECIPE_TIME_REDUCTION, overheatPercent * RECIPE_TIME_REDUCTION_PER_PERCENT);
                    return EnumChatFormatting.YELLOW
                        + StatCollector.translateToLocal("gtsr.gui.siemens_martin.overheat_reduction")
                        + EnumChatFormatting.GOLD
                        + String.format("%.1f%%", reduction * 100.0d)
                        + EnumChatFormatting.RESET;
                }
                return EnumChatFormatting.YELLOW
                    + StatCollector.translateToLocal("gtsr.gui.siemens_martin.overheat_reduction")
                    + EnumChatFormatting.GRAY
                    + "0%"
                    + EnumChatFormatting.RESET;
            }))
            .widget(new TextWidget().setStringSupplier(() -> {
                String recipeInfo = mMaxProgresstime > 0
                    ? EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.gui.siemens_martin.recipe.active")
                    : EnumChatFormatting.GRAY + StatCollector.translateToLocal("gtsr.gui.siemens_martin.recipe.none");
                return EnumChatFormatting.YELLOW + StatCollector.translateToLocal(
                    "gtsr.gui.siemens_martin.current_recipe") + " " + recipeInfo + EnumChatFormatting.RESET;
            }))
            .widget(new FakeSyncWidget.DoubleSyncer(() -> mFurnaceTemperature, val -> mFurnaceTemperature = val))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mMaxProgresstime, val -> mMaxProgresstime = val))
            .widget(new FakeSyncWidget.BooleanSyncer(() -> mAirSupplyOK, val -> mAirSupplyOK = val));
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

    protected ITexture getFrontOverlay() {
        return TextureFactory.of(Textures.BlockIcons.OVERLAY_FRONT_STEAM_FURNACE);
    }

    protected ITexture getFrontOverlayActive() {
        return TextureFactory.of(Textures.BlockIcons.OVERLAY_FRONT_STEAM_FURNACE_ACTIVE);
    }

    @Override
    protected IAlignmentLimits getInitialAlignmentLimits() {
        return (d, r, f) -> d.offsetY == 0 && r.isNotRotated() && !f.isVerticallyFliped();
    }

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        aNBT.setDouble("mFurnaceTemperature", mFurnaceTemperature);
        aNBT.setBoolean("mAirSupplyOK", mAirSupplyOK);
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        mFurnaceTemperature = aNBT.getDouble("mFurnaceTemperature");
        mAirSupplyOK = aNBT.getBoolean("mAirSupplyOK");
    }

    @Override
    public String[] getInfoData() {
        ArrayList<String> info = new ArrayList<>();
        info.add(
            EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.type")
                + EnumChatFormatting.RESET);
        if (!mMachine) {
            info.add(EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building"));
            return info.toArray(new String[0]);
        }
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.siemens_martin.temperature")
                + " "
                + (mFurnaceTemperature > 1.0d ? EnumChatFormatting.LIGHT_PURPLE : EnumChatFormatting.RED)
                + String.format("%.1f%%", mFurnaceTemperature * 100.0d)
                + EnumChatFormatting.RESET);
        String statusKey;
        EnumChatFormatting statusColor;
        if (mMaxProgresstime > 0) {
            statusKey = "gtsr.gui.status.running";
            statusColor = EnumChatFormatting.AQUA;
        } else if (mFurnaceTemperature > 0 && mFurnaceTemperature < 1.0d) {
            statusKey = "gtsr.gui.siemens_martin.status.heating";
            statusColor = EnumChatFormatting.YELLOW;
        } else {
            statusKey = "gtsr.gui.status.idle";
            statusColor = EnumChatFormatting.GRAY;
        }
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.status")
                + " "
                + statusColor
                + StatCollector.translateToLocal(statusKey)
                + EnumChatFormatting.RESET);
        int steamCostLps;
        if (mMaxProgresstime > 0) {
            if (mFurnaceTemperature >= MAX_OVERHEAT) {
                steamCostLps = SUPERHEATED_STEAM_COST_MAX;
            } else if (mFurnaceTemperature >= 1.0d) {
                steamCostLps = SUPERHEATED_STEAM_COST_OVERHEAT;
            } else {
                steamCostLps = SUPERHEATED_STEAM_COST * 20;
            }
        } else {
            steamCostLps = SUPERHEATED_STEAM_COST * 20;
        }
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.siemens_martin.steam_cost")
                + " "
                + EnumChatFormatting.RED
                + NumberFormatUtil.formatNumber(steamCostLps)
                + " L/s"
                + EnumChatFormatting.RESET);
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.parallel")
                + " "
                + EnumChatFormatting.GOLD
                + getMaxParallelRecipes()
                + EnumChatFormatting.RESET);
        // 空气状态
        if (mMaxProgresstime > 0) {
            String airKey = mAirSupplyOK ? "gtsr.gui.siemens_martin.air_ok" : "gtsr.gui.siemens_martin.air_low";
            EnumChatFormatting airColor = mAirSupplyOK ? EnumChatFormatting.GREEN : EnumChatFormatting.RED;
            info.add(
                EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.siemens_martin.air_status")
                    + " "
                    + airColor
                    + StatCollector.translateToLocal(airKey)
                    + EnumChatFormatting.GRAY
                    + " ("
                    + NumberFormatUtil.formatNumber(AIR_COST_PER_SECOND)
                    + " L/s)"
                    + EnumChatFormatting.RESET);
        } else {
            info.add(
                EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.siemens_martin.air_status")
                    + " "
                    + EnumChatFormatting.GRAY
                    + StatCollector.translateToLocal("gtsr.gui.siemens_martin.air_preheat_idle")
                    + EnumChatFormatting.RESET);
        }
        if (mFurnaceTemperature > 1.0d) {
            double overheatPercent = (mFurnaceTemperature - 1.0d) * 100.0d;
            double reduction = Math.min(MAX_RECIPE_TIME_REDUCTION, overheatPercent * RECIPE_TIME_REDUCTION_PER_PERCENT);
            info.add(
                EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.siemens_martin.overheat_reduction")
                    + " "
                    + EnumChatFormatting.GOLD
                    + String.format("%.1f%%", reduction * 100.0d)
                    + EnumChatFormatting.RESET);
        }
        String recipeInfo = mMaxProgresstime > 0
            ? EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.gui.siemens_martin.recipe.active")
            : EnumChatFormatting.GRAY + StatCollector.translateToLocal("gtsr.gui.siemens_martin.recipe.none");
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.siemens_martin.current_recipe")
                + " "
                + recipeInfo
                + EnumChatFormatting.RESET);
        return info.toArray(new String[0]);
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        tt.addMachineType(StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.type"))
            .addInfo(EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.desc"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.desc_2"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.desc_3"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.carbon_sources"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.desc2"))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.shared.steam_cost")
                    + EnumChatFormatting.WHITE
                    + NumberFormatUtil.formatNumber(SUPERHEATED_STEAM_COST * 20)
                    + " L/s"
                    + EnumChatFormatting.GRAY
                    + " ("
                    + StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.superheated_only")
                    + ")"
                    + EnumChatFormatting.RESET)
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.steam_only"))
            .addInfo(
                EnumChatFormatting.LIGHT_PURPLE
                    + StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.overheat"))
            .addInfo(
                EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.overheat_steam"))
            .addInfo(
                EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.overheat_recipe"))
            .addInfo(
                EnumChatFormatting.AQUA
                    + StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.recipe_time_reduce"))
            .addInfo(EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.air_cost"))
            .addInfo(
                EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.air_preheat"))
            .addInfo(GTSRUtils.getAddedByLine());
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.SIEMENS_MARTIN_FURNACE)) {
            tt.beginStructureBlock(14, 19, 12, false)
                .addCasingInfoMin(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.mechanical_casing"),
                    MIN_MECHANICAL_CASINGS,
                    false)
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.structure.SiemensMartinFurnace.hatches"))
                .addController(StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.ctrl"))
                .addOtherStructurePart(
                    StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.steam_input_hatch"),
                    StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.steam_input"),
                    1)
                .addInputBus(StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.input_bus"), 1)
                .addOutputBus(StatCollector.translateToLocal("gtsr.tooltip.siemens_martin.output_bus"), 1)
                .addStructureInfo("")
                .addStructureInfo(
                    EnumChatFormatting.DARK_PURPLE + StatCollector.translateToLocal("gtsr.tooltip.shared.steel_only"))
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.steel_casing"), 318, false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.steel_pipe_casing"),
                    20,
                    false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.steel_gear_box_casing"),
                    6,
                    false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.steel_firebox_casing"),
                    91,
                    false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.firebricks"), 238, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.steel_frame_box"), 167, false)
                .addStructureInfo(
                    EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.shared.parallel")
                        + ": "
                        + EnumChatFormatting.GOLD
                        + BASE_PARALLEL
                        + EnumChatFormatting.GRAY
                        + " (100%)"
                        + EnumChatFormatting.GOLD
                        + " / "
                        + MAX_PARALLEL
                        + EnumChatFormatting.GRAY
                        + " (200%)")
                .addStructureHint("gtsr.tooltip.shared.no_maintenance")
                .addStructureHint("gtsr.tooltip.siemens_martin.hint_temp")
                .addStructureHint("gtsr.tooltip.siemens_martin.hint_interrupt")
                .addStructureHint("gtsr.tooltip.siemens_martin.steam_note");
        }
        return tt.toolTipFinisher();
    }
}
