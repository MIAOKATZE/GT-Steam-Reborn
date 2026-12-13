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
import static gregtech.api.enums.HatchElement.InputHatch;
import static gregtech.api.enums.HatchElement.OutputHatch;
import static gregtech.api.enums.Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL;
import static gregtech.api.enums.Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL_ACTIVE;
import static gregtech.api.enums.Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL_ACTIVE_GLOW;
import static gregtech.api.enums.Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL_GLOW;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.apache.commons.lang3.tuple.Pair;

import com.google.common.collect.ImmutableList;
import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizons.modularui.api.math.Alignment;
import com.gtnewhorizons.modularui.common.widget.DynamicPositionedColumn;
import com.gtnewhorizons.modularui.common.widget.FakeSyncWidget;
import com.gtnewhorizons.modularui.common.widget.SlotWidget;
import com.gtnewhorizons.modularui.common.widget.TextWidget;
import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;
import com.miaokatze.gtsr.api.compat.GTVersionCompat;
import com.miaokatze.gtsr.api.recipe.GTSRRecipeMaps;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.gui.MTEGearSteamCompressorGui;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRMultiBlockBase;
import com.miaokatze.gtsr.common.machine.base.MTEHatchPressureSteamInput;
import com.miaokatze.gtsr.common.machine.base.MTEPressureSteamCoolingHatch;
import com.miaokatze.gtsr.common.machine.base.MTESteamCoolingHatch;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.GTSRStructureChannels;
import com.miaokatze.gtsr.common.structure.ReviewedStructure;
import com.miaokatze.gtsr.common.structure.ReviewedStructure.Offsets;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.compat.gtnl.IndependentSteamSupport;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IHatchElement;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTUtility;
import gregtech.api.util.IGTHatchAdder;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.common.blocks.ItemMachines;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;
import gregtech.common.tileentities.machines.IDualInputHatch;

@IMetaTileEntity.SkipGenerateDescription
public class MTEGearSteamCompressor extends MTEGTSRMultiBlockBase<MTEGearSteamCompressor>
    implements IConstructable, ISurvivalConstructable, MachineVisualHost {

    private final MachineVisualState machineVisualState = new MachineVisualState();

    // Only retained mechanical casings on hatch-replaceable positions count toward this minimum.
    private static final int REPLACEABLE_CASING_POSITIONS = 99;
    private static final int MIN_MECHANICAL_CASINGS = minimumCasings(REPLACEABLE_CASING_POSITIONS);
    private int mMechanicalCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int HORIZONTAL_OFF_SET = 4;
    private static final int VERTICAL_OFF_SET = 3;
    private static final int DEPTH_OFF_SET = 1;
    private static final int BRONZE_CASING_INDEX = GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings1, 10);
    private static IStructureDefinition<MTEGearSteamCompressor> STRUCTURE_DEFINITION = null;
    private static ReviewedStructure<MTEGearSteamCompressor> REVIEWED_DEFINITION;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);

    private static final long[] STEAM_CONSUMPTION_PER_SEC = { 0, 6400, 25600 };
    private static final long[] SUPERHEATED_OUTPUT_PER_SEC = { 0, 1600, 6400 };
    private static final long[] DISTILLED_WATER_OUTPUT_PER_SEC = { 0, 30, 120 };

    @SuppressWarnings({ "rawtypes", "unchecked" })
    private static final List<Pair<Block, Integer>> ALLOWED_CASINGS = ImmutableList
        .of(Pair.of(GregTechAPI.sBlockCasings1, 10), Pair.of(GregTechAPI.sBlockCasings2, 0));

    @SuppressWarnings({ "rawtypes", "unchecked" })
    private static final List<Pair<Block, Integer>> PIPE_CASINGS = ImmutableList
        .of(Pair.of(GregTechAPI.sBlockCasings2, 12), Pair.of(GregTechAPI.sBlockCasings2, 13));

    @SuppressWarnings({ "rawtypes", "unchecked" })
    private static final List<Pair<Block, Integer>> GEAR_CASINGS = ImmutableList
        .of(Pair.of(GregTechAPI.sBlockCasings2, 2), Pair.of(GregTechAPI.sBlockCasings2, 3));

    @SuppressWarnings({ "rawtypes", "unchecked" })
    private static final List<Pair<Block, Integer>> FRAME_CASINGS = ImmutableList.of(
        Pair.of(GregTechAPI.sBlockFrames, Materials.Bronze.mMetaItemSubID),
        Pair.of(GregTechAPI.sBlockFrames, Materials.Steel.mMetaItemSubID));

    private int mCasingAmount = 0;
    public int mCasingTier = -1;
    private int mPipeTier = -1;
    private int mGearTier = -1;
    private int mFrameTier = -1;
    private int mSyncedEffectiveTier = -1;

    private final List<MTEHatchPressureSteamInput> mPressureSteamInputs = new ArrayList<>();
    private final List<MTESteamCoolingHatch> mSteamCoolingHatches = new ArrayList<>();
    private final List<MTEPressureSteamCoolingHatch> mPressureCoolingHatches = new ArrayList<>();

    /** Declares the same legal hatch types for world checks, NEI and native construction. */
    private enum GearSteamCompressorHatchElement implements IHatchElement<MTEGearSteamCompressor> {

        PressureSteamInput("GTSR.HatchElement.PressureSteamInput",
            MTEGearSteamCompressor::addPressureSteamToMachineList, MTEHatchPressureSteamInput.class) {

            @Override
            public long count(MTEGearSteamCompressor t) {
                return t.mPressureSteamInputs.size() + PipelessSteamSupport.count(t);
            }

            @Override
            public List<Class<? extends IMetaTileEntity>> mteBlacklist() {
                return ImmutableList.of();
            }
        },

        CoolingHatch("GTSR.HatchElement.CoolingHatch", MTEGearSteamCompressor::addCoolingHatchToMachineList,
            MTEPressureSteamCoolingHatch.class, MTESteamCoolingHatch.class) {

            @Override
            public long count(MTEGearSteamCompressor t) {
                return t.mSteamCoolingHatches.size() + t.mPressureCoolingHatches.size();
            }

            @Override
            public List<Class<? extends IMetaTileEntity>> mteBlacklist() {
                return ImmutableList.of();
            }
        };

        private final String translationKey;
        private final List<Class<? extends IMetaTileEntity>> mteClasses;
        private final IGTHatchAdder<MTEGearSteamCompressor> adder;

        @SafeVarargs
        GearSteamCompressorHatchElement(String translationKey, IGTHatchAdder<MTEGearSteamCompressor> adder,
            Class<? extends IMetaTileEntity>... mteClasses) {
            this.translationKey = translationKey;
            this.mteClasses = ImmutableList.copyOf(mteClasses);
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
        public IGTHatchAdder<? super MTEGearSteamCompressor> adder() {
            return adder;
        }

        @Override
        public String getDisplayName() {
            // 使用三版共用的 1.7.10 原版 StatCollector 翻译。
            return StatCollector.translateToLocal(translationKey);
        }

        @Override
        public String getDescriptionLangKey() {
            return translationKey;
        }
    }

    public long mSteamConsumedLastTick = 0;
    public long mSuperheatedOutputLastTick = 0;
    public long mWaterOutputLastTick = 0;
    /** Water numerator carried in twentieths of a litre; only paid cycles advance it. */
    private int mWaterOutputRemainder;
    private final Set<Fluid> probedFluidsScratch = new HashSet<>();
    private FluidStack steamProbeScratch;

    /**
     * Pure-Java 20-tick adaptive batching helper for {@link MTEGearSteamCompressor}.
     */
    public static final class BatchCycle {

        public static final int MAX_BATCH_TICKS = 20;

        private BatchCycle() {}

        public static int computeBatchTicks(long availableSteam, long steamPerTick) {
            if (steamPerTick <= 0L || availableSteam < steamPerTick) return 0;
            return (int) Math.min(MAX_BATCH_TICKS, availableSteam / steamPerTick);
        }
    }

    public MTEGearSteamCompressor(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
        registerProgressEntries();
    }

    public MTEGearSteamCompressor(String aName) {
        super(aName);
        registerProgressEntries();
    }

    // GTSR 进度词条：注册顺序 = GUI 终端显示顺序（蒸汽输入/超热蒸汽输出/水输出；等级为文本行保留在 GUI）
    private void registerProgressEntries() {
        registerEntry(
            "steam_input",
            "gtsr.gui.gear_compressor.steam_in",
            "%,.0f L/s",
            EnumChatFormatting.RED,
            () -> mSteamConsumedLastTick);
        registerEntry(
            "steam_output",
            "gtsr.gui.gear_compressor.sh_steam_out",
            "%,.0f L/s",
            EnumChatFormatting.AQUA,
            () -> mSuperheatedOutputLastTick);
        registerEntry(
            "water_output",
            "gtsr.gui.gear_compressor.water_out",
            "%,.0f L/s",
            EnumChatFormatting.BLUE,
            () -> mWaterOutputLastTick);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEGearSteamCompressor(mName);
    }

    @Override
    public RecipeMap<?> getRecipeMap() {
        return GTSRRecipeMaps.gearSteamCompressorRecipes;
    }

    @Override
    public IStructureDefinition<MTEGearSteamCompressor> getStructureDefinition() {
        if (STRUCTURE_DEFINITION == null) {
            STRUCTURE_DEFINITION = StructureDefinition.<MTEGearSteamCompressor>builder()
                .addChannel("casing", 1, ALLOWED_CASINGS.size())
                .addShape(
                    STRUCTURE_PIECE_MAIN,
                    transpose(
                        new String[][] {
                            { "         ", "         ", "  BBBBB  ", "  BBBBB  ", "  BBBBB  ", "         ",
                                "         " },
                            { "F       F", " BBBBBBB ", " BDDDDDB ", " BDDDDDB ", " BDDDDDB ", " BBBBBBB ",
                                "F       F" },
                            { "F       F", " CEEEEEC ", " C     C ", " C     C ", " C     C ", " CEEEEEC ",
                                "F       F" },
                            { "F       F", " CBB~BBC ", " BDDDDDB ", " BDDDDDB ", " BDDDDDB ", " CBBBBBC ",
                                "F       F" },
                            { "BB     BB", "BCBBBBBCB", "BBBBBBBBB", "BBBBBBBBB", "BBBBBBBBB", "BCBBBBBCB",
                                "BB     BB" } }))
                .addElement(
                    'B',
                    ofChain(
                        buildHatchAdder(MTEGearSteamCompressor.class)
                            .atLeast(GearSteamCompressorHatchElement.PressureSteamInput)
                            .casingIndex(BRONZE_CASING_INDEX)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTEGearSteamCompressor.class)
                            .atLeast(GearSteamCompressorHatchElement.CoolingHatch)
                            .casingIndex(BRONZE_CASING_INDEX)
                            .hint(2)
                            .build(),
                        buildHatchAdder(MTEGearSteamCompressor.class).atLeast(InputHatch, OutputHatch)
                            .hatchItemFilterAnd(
                                t -> stack -> !(ItemMachines.getMetaTileEntity(stack) instanceof MTESteamCoolingHatch))
                            .casingIndex(BRONZE_CASING_INDEX)
                            .hint(3)
                            .build(),
                        onElementPass(
                            t -> t.mMechanicalCasingCount++,
                            onElementPass(
                                MTEGearSteamCompressor::onCasingAdded,
                                withChannel(
                                    "casing",
                                    ofBlocksTiered(
                                        MTEGearSteamCompressor::getCasingTier,
                                        ALLOWED_CASINGS,
                                        -1,
                                        (t, tier) -> t.mCasingTier = tier,
                                        t -> t.mCasingTier))))))
                .addElement(
                    'C',
                    onElementPass(
                        MTEGearSteamCompressor::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTEGearSteamCompressor::getPipeTier,
                                PIPE_CASINGS,
                                -1,
                                (t, tier) -> t.mPipeTier = tier,
                                t -> t.mPipeTier))))
                .addElement(
                    'D',
                    onElementPass(
                        MTEGearSteamCompressor::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTEGearSteamCompressor::getGearTier,
                                GEAR_CASINGS,
                                -1,
                                (t, tier) -> t.mGearTier = tier,
                                t -> t.mGearTier))))
                .addElement(
                    'E',
                    onElementPass(
                        MTEGearSteamCompressor::onCasingAdded,
                        // 防爆玻璃：三版共用 GregTechAPI.sBlockGlass1 meta10，现有门面直接读取
                        ofBlock(GTVersionCompat.getReinforcedGlassBlock(), GTVersionCompat.getReinforcedGlassMeta())))
                .addElement(
                    'F',
                    onElementPass(
                        MTEGearSteamCompressor::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTEGearSteamCompressor::getFrameTier,
                                FRAME_CASINGS,
                                -1,
                                (t, tier) -> t.mFrameTier = tier,
                                t -> t.mFrameTier))))
                .build();
        }
        if (!ControllerRevision.isNew(mName)) return STRUCTURE_DEFINITION;
        if (REVIEWED_DEFINITION == null) {
            REVIEWED_DEFINITION = ReviewedStructure.create(
                ControllerRevision.GEAR_STEAM_COMPRESSOR.designId(),
                STRUCTURE_DEFINITION,
                Collections.emptyMap(),
                t -> t.mCasingTier,
                MTEGearSteamCompressor::onCasingAdded);
        }
        return REVIEWED_DEFINITION;
    }

    private Offsets mainOffsets() {
        return getStructureDefinition() instanceof ReviewedStructure<?>reviewed ? reviewed.offsets(STRUCTURE_PIECE_MAIN)
            : LEGACY_OFFSETS;
    }

    @Nullable
    public static Integer getCasingTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockCasings1 && meta == 10) return 1;
        if (block == GregTechAPI.sBlockCasings2 && meta == 0) return 2;
        return null;
    }

    @Nullable
    public static Integer getPipeTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockCasings2 && meta == 12) return 1;
        if (block == GregTechAPI.sBlockCasings2 && meta == 13) return 2;
        return null;
    }

    @Nullable
    public static Integer getGearTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockCasings2 && meta == 2) return 1;
        if (block == GregTechAPI.sBlockCasings2 && meta == 3) return 2;
        return null;
    }

    @Nullable
    public static Integer getFrameTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockFrames && meta == Materials.Bronze.mMetaItemSubID) return 1;
        if (block == GregTechAPI.sBlockFrames && meta == Materials.Steel.mMetaItemSubID) return 2;
        return null;
    }

    private void onCasingAdded() {
        mCasingAmount++;
    }

    private boolean addPressureSteamToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (PipelessSteamSupport.add(this, aTileEntity, aBaseCasingIndex)) return true;
        if (aTileEntity == null) return false;
        IMetaTileEntity mte = aTileEntity.getMetaTileEntity();
        if (mte instanceof MTEHatchPressureSteamInput hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            mPressureSteamInputs.add(hatch);
            return true;
        }
        return false;
    }

    private boolean addCoolingHatchToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (aTileEntity == null) return false;
        IMetaTileEntity mte = aTileEntity.getMetaTileEntity();
        if (mte instanceof MTEPressureSteamCoolingHatch hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            return mPressureCoolingHatches.add(hatch);
        }
        if (mte instanceof MTESteamCoolingHatch hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            return mSteamCoolingHatches.add(hatch);
        }
        return false;
    }

    private int getEffectiveTier() {
        int tier = Math.max(Math.max(mCasingTier, mPipeTier), Math.max(mGearTier, mFrameTier));
        if (tier <= 0 || tier > 2) return -1;
        if (mCasingTier > 0 && mPipeTier > 0 && mGearTier > 0 && mFrameTier > 0) {
            if (mCasingTier == mPipeTier && mPipeTier == mGearTier && mGearTier == mFrameTier) return tier;
        }
        return -1;
    }

    @Override
    public void checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack, List<StructureError> errors) {
        PipelessSteamSupport.clear(this);
        mMechanicalCasingCount = 0;
        mCasingAmount = 0;
        mCasingTier = -1;
        mPipeTier = -1;
        mGearTier = -1;
        mFrameTier = -1;
        mSyncedEffectiveTier = -1;
        mPressureSteamInputs.clear();
        mSteamCoolingHatches.clear();
        mPressureCoolingHatches.clear();

        Offsets offsets = mainOffsets();
        if (!checkPiece(STRUCTURE_PIECE_MAIN, offsets.a(), offsets.b(), offsets.c(), errors)) {
            return;
        }
        int requiredCasings = minimumCasings(getStructureDefinition(), STRUCTURE_PIECE_MAIN, MIN_MECHANICAL_CASINGS);
        if (mMechanicalCasingCount < requiredCasings) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        int tier = getEffectiveTier();
        if (tier <= 0) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        boolean hasSteamInput = !mInputHatches.isEmpty() || hasPressureSteamHatch() || !mDualInputHatches.isEmpty();
        boolean hasOutput = !mOutputHatches.isEmpty() || hasSteamCoolingHatch() || !mPressureCoolingHatches.isEmpty();
        if (!hasSteamInput || !hasOutput) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        updateAllHatchTextures();
    }

    private boolean hasPressureSteamHatch() {
        return PipelessSteamSupport.count(this) > 0 || !mPressureSteamInputs.isEmpty();
    }

    private boolean hasSteamCoolingHatch() {
        return !mSteamCoolingHatches.isEmpty() || !mPressureCoolingHatches.isEmpty();
    }

    private FluidStack reuseSteamProbe(FluidStack template, int amount) {
        if (steamProbeScratch != null && steamProbeScratch.isFluidEqual(template)) {
            steamProbeScratch.amount = amount;
            return steamProbeScratch;
        }
        steamProbeScratch = new FluidStack(template, amount);
        return steamProbeScratch;
    }

    private long probeAvailableSteam(long maxNeeded) {
        if (maxNeeded <= 0) return 0;
        if (PipelessSteamSupport.count(this) > 0) {
            long available = 0;
            for (FluidStack fluid : IndependentSteamSupport.steamKinds(this, getStoredFluids(), mPressureSteamInputs)) {
                available += IndependentSteamSupport
                    .available(this, mInputHatches, mPressureSteamInputs, fluid, maxNeeded - available);
                if (available >= maxNeeded) return maxNeeded;
            }
            return available;
        }
        long available = 0;
        probedFluidsScratch.clear();
        List<FluidStack> stored = getStoredFluids();
        int probeCap = (int) Math.min(maxNeeded, Integer.MAX_VALUE);
        for (int i = 0, n = stored.size(); i < n; i++) {
            FluidStack fs = stored.get(i);
            if (fs == null || !GTModHandler.isAnySteam(fs) || fs.amount <= 0) continue;
            if (!probedFluidsScratch.add(fs.getFluid())) continue;
            available += GTSRHatchFluidAccess.probeFluidAmountAcross(mInputHatches, reuseSteamProbe(fs, probeCap));
            if (available >= maxNeeded) return maxNeeded;
        }
        for (int i = 0, n = mPressureSteamInputs.size(); i < n; i++) {
            MTEHatchPressureSteamInput hatch = mPressureSteamInputs.get(i);
            FluidStack fs = hatch.getFluid();
            if (fs != null && GTModHandler.isAnySteam(fs) && fs.amount > 0) {
                available += fs.amount;
                if (available >= maxNeeded) return maxNeeded;
            }
        }
        return available;
    }

    private boolean depleteSteam(long required) {
        return depleteSteam(required, false);
    }

    private boolean depleteSteam(long required, boolean alreadyVerified) {
        if (required <= 0) return true;
        if (!alreadyVerified && !hasEnoughSteam(required)) return false;
        if (PipelessSteamSupport.count(this) > 0) {
            long remaining = required;
            for (FluidStack fluid : IndependentSteamSupport.steamKinds(this, getStoredFluids(), mPressureSteamInputs)) {
                long amount = Math.min(
                    remaining,
                    IndependentSteamSupport.available(this, mInputHatches, mPressureSteamInputs, fluid, remaining));
                remaining -= IndependentSteamSupport.drain(this, mInputHatches, mPressureSteamInputs, fluid, amount);
                if (remaining <= 0) break;
            }
            return remaining <= 0;
        }
        long remaining = required;
        List<FluidStack> stored = getStoredFluids();
        for (int i = 0, n = stored.size(); i < n; i++) {
            FluidStack fs = stored.get(i);
            if (fs == null || !GTModHandler.isAnySteam(fs) || fs.amount <= 0 || remaining <= 0) continue;
            int toDrain = (int) Math.min(remaining, fs.amount);
            int drained = GTSRHatchFluidAccess.depleteFluidAcross(mInputHatches, reuseSteamProbe(fs, toDrain));
            remaining -= drained;
            if (remaining <= 0) return true;
        }
        for (int i = 0, n = mPressureSteamInputs.size(); i < n; i++) {
            MTEHatchPressureSteamInput hatch = mPressureSteamInputs.get(i);
            FluidStack fs = hatch.getFluid();
            if (fs != null && GTModHandler.isAnySteam(fs) && fs.amount > 0) {
                int canDrain = (int) Math.min(remaining, fs.amount);
                hatch.drain(canDrain, true);
                remaining -= canDrain;
                if (remaining <= 0) return true;
            }
        }
        return remaining <= 0;
    }

    private boolean hasEnoughSteam(long required) {
        return probeAvailableSteam(required) >= required;
    }

    private void outputSuperheatedSteam(long amount) {
        if (amount <= 0) return;
        boolean pushedToCoolingHatch = false;
        for (MTEPressureSteamCoolingHatch hatch : mPressureCoolingHatches) {
            int toPush = (int) Math.min(amount, Integer.MAX_VALUE);
            int pushed = hatch.pushCoolingSteam(toPush);
            if (pushed > 0) {
                amount -= pushed;
                pushedToCoolingHatch = true;
            }
            if (amount <= 0) return;
        }
        if (!pushedToCoolingHatch || amount > 0) {
            int toOutput = (int) Math.min(amount, Integer.MAX_VALUE);
            if (toOutput > 0) {
                addOutput(FluidRegistry.getFluidStack("ic2superheatedsteam", toOutput));
            }
        }
    }

    // v1.9.40 修复：蒸馏水（冷却产物）优先推入普通蒸汽冷却仓，剩余量回退输出仓。
    // 此前蒸馏水直接 addOutput，mSteamCoolingHatches 仅作结构计数/贴图装饰。
    private void outputDistilledWater(long amount) {
        if (amount <= 0) return;
        for (MTESteamCoolingHatch hatch : mSteamCoolingHatches) {
            if (amount <= 0) break;
            int pushed = hatch.pushCoolingWater((int) Math.min(amount, Integer.MAX_VALUE));
            amount -= pushed;
        }
        int toOutput = (int) Math.min(amount, Integer.MAX_VALUE);
        if (toOutput > 0) {
            addOutput(GTModHandler.getDistilledWater(toOutput));
        }
    }

    @Nonnull
    @Override
    public CheckRecipeResult checkProcessing() {
        int tier = getEffectiveTier();
        if (tier <= 0 || tier > 2) return CheckRecipeResultRegistry.INTERNAL_ERROR;

        long steamPerTick = STEAM_CONSUMPTION_PER_SEC[tier] / 20;
        long available = probeAvailableSteam(steamPerTick * BatchCycle.MAX_BATCH_TICKS);
        int batchTicks = BatchCycle.computeBatchTicks(available, steamPerTick);
        if (batchTicks <= 0 || !depleteSteam(steamPerTick * batchTicks, true)) {
            mSteamConsumedLastTick = 0;
            mSuperheatedOutputLastTick = 0;
            mWaterOutputLastTick = 0;
            return CheckRecipeResultRegistry.NO_FUEL_FOUND;
        }

        long superheatedOut = (SUPERHEATED_OUTPUT_PER_SEC[tier] / 20) * batchTicks;
        long waterNumerator = DISTILLED_WATER_OUTPUT_PER_SEC[tier] * (long) batchTicks + mWaterOutputRemainder;
        long waterOut = waterNumerator / 20;
        mWaterOutputRemainder = (int) (waterNumerator % 20);

        outputSuperheatedSteam(superheatedOut);
        outputDistilledWater(waterOut);

        mSteamConsumedLastTick = STEAM_CONSUMPTION_PER_SEC[tier];
        mSuperheatedOutputLastTick = SUPERHEATED_OUTPUT_PER_SEC[tier];
        mWaterOutputLastTick = DISTILLED_WATER_OUTPUT_PER_SEC[tier];

        mMaxProgresstime = batchTicks;
        mEUt = 0;
        return CheckRecipeResultRegistry.GENERATING;
    }

    @Override
    public boolean addToMachineList(IGregTechTileEntity tTileEntity, int aBaseCasingIndex) {
        return addInputToMachineList(tTileEntity, aBaseCasingIndex)
            || addOutputToMachineList(tTileEntity, aBaseCasingIndex)
            || addPressureSteamToMachineList(tTileEntity, aBaseCasingIndex)
            || addCoolingHatchToMachineList(tTileEntity, aBaseCasingIndex);
    }

    private void updateAllHatchTextures() {
        int textureIndex = getCasingTextureIndex();
        for (MTEHatchPressureSteamInput hatch : mPressureSteamInputs) {
            hatch.updateTexture(textureIndex);
        }
        for (MTESteamCoolingHatch hatch : mSteamCoolingHatches) {
            hatch.updateTexture(textureIndex);
        }
        for (MTEPressureSteamCoolingHatch hatch : mPressureCoolingHatches) {
            hatch.updateTexture(textureIndex);
        }
        for (var inputHatch : GTUtility.validMTEList(mInputHatches)) {
            inputHatch.updateTexture(textureIndex);
        }
        for (var outputHatch : GTUtility.validMTEList(mOutputHatches)) {
            outputHatch.updateTexture(textureIndex);
        }
        // v1.10.6：样板仓（mDualInputHatches）纹理更新（InputHatch 元素可接受样板仓）
        for (IDualInputHatch dual : mDualInputHatches) {
            if (dual != null) dual.updateTexture(textureIndex);
        }
        PipelessSteamSupport.updateTextures(this, getCasingTextureIndex());
    }

    private int getCasingTextureIndex() {
        int tier = mSyncedEffectiveTier > 0 ? mSyncedEffectiveTier : getEffectiveTier();
        if (tier == 2) return GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings2, 0);
        return BRONZE_CASING_INDEX;
    }

    @Override
    public void onValueUpdate(byte aValue) {
        mSyncedEffectiveTier = aValue;
    }

    @Override
    public byte getUpdateData() {
        return (byte) getEffectiveTier();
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
    public boolean supportsPowerPanel() {
        return false;
    }

    @Override
    public String[] getStructureDescription(ItemStack stackSize) {
        return new String[0];
    }

    @Override
    public int getMaxEfficiency(ItemStack aStack) {
        return 10000;
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity aBaseMetaTileEntity, ForgeDirection side, ForgeDirection facing,
        int aColorIndex, boolean aActive, boolean aRedstone) {
        int casingIndex = getCasingTextureIndex();
        if (side == facing) {
            if (aActive) return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(casingIndex),
                TextureFactory.of(OVERLAY_FRONT_ORE_DRILL_ACTIVE), TextureFactory.builder()
                    .addIcon(OVERLAY_FRONT_ORE_DRILL_ACTIVE_GLOW)
                    .extFacing()
                    .glow()
                    .build() };
            return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(casingIndex),
                TextureFactory.of(OVERLAY_FRONT_ORE_DRILL), TextureFactory.builder()
                    .addIcon(OVERLAY_FRONT_ORE_DRILL_GLOW)
                    .extFacing()
                    .glow()
                    .build() };
        }
        return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(casingIndex) };
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        tt.addMachineType(StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.type"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.desc"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.desc2"))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.bronze_steam_in")
                    + EnumChatFormatting.WHITE
                    + " 6,400 L/s")
            .addInfo(
                EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.bronze_sh_out")
                    + EnumChatFormatting.WHITE
                    + " 1,600 L/s")
            .addInfo(
                EnumChatFormatting.BLUE
                    + StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.bronze_water_out")
                    + EnumChatFormatting.WHITE
                    + " 30 L/s")
            .addSeparator()
            .addInfo(
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.steel_steam_in")
                    + EnumChatFormatting.WHITE
                    + " 25,600 L/s")
            .addInfo(
                EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.steel_sh_out")
                    + EnumChatFormatting.WHITE
                    + " 6,400 L/s")
            .addInfo(
                EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.steel_water_out")
                    + EnumChatFormatting.WHITE
                    + " 120 L/s")
            .addInfo(GTSRUtils.getAddedByLine());
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.GEAR_STEAM_COMPRESSOR)) {
            tt.beginStructureBlock(9, 5, 7, true)
                .addCasingInfoMin(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.mechanical_casing"),
                    MIN_MECHANICAL_CASINGS,
                    false)
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.structure.GearSteamCompressor.hatches"))
                .addController(StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.ctrl"))
                .addOtherStructurePart(
                    StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.steam_input"),
                    StatCollector.translateToLocal("gtsr.tooltip.shared.any_casing"),
                    1)
                .addOtherStructurePart(
                    StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.cooling_hatch"),
                    StatCollector.translateToLocal("gtsr.tooltip.shared.any_casing"),
                    2)
                .addOutputHatch(StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.output_hatch"), 3)
                .addStructureInfo("")
                .addStructureInfo(
                    EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.shared.bronze_steel_tier"))
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.casing"), 99, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.pipe"), 18, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.gear_box"), 30, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.frame"), 12, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.reinforced_glass"), 10, false)
                .addSubChannelUsage(GTSRStructureChannels.CASING)
                .addStructureHint("gtsr.tooltip.shared.no_maintenance");
        }
        return tt.toolTipFinisher();
    }

    @Override
    public String[] getInfoData() {
        if (!mMachine) {
            return new String[] {
                EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.type"),
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building") };
        }
        int tier = getEffectiveTier();
        String tierText = tier == 2 ? StatCollector.translateToLocal("gtsr.gui.tier.steel")
            : StatCollector.translateToLocal("gtsr.gui.tier.bronze");
        return new String[] {
            EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.gear_compressor.type"),
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                + EnumChatFormatting.GOLD
                + tierText,
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.gear_compressor.steam_in")
                + EnumChatFormatting.RED
                + NumberFormatUtil.formatNumber(mSteamConsumedLastTick)
                + " L/s",
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.gear_compressor.sh_steam_out")
                + EnumChatFormatting.AQUA
                + NumberFormatUtil.formatNumber(mSuperheatedOutputLastTick)
                + " L/s",
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.gear_compressor.water_out")
                + EnumChatFormatting.BLUE
                + NumberFormatUtil.formatNumber(mWaterOutputLastTick)
                + " L/s" };
    }

    @Override
    protected @Nonnull MTEMultiBlockBaseGui<?> getGui() {
        return new MTEGearSteamCompressorGui(this);
    }

    @Deprecated
    @Override
    protected void drawTexts(DynamicPositionedColumn screenElements, SlotWidget inventorySlot) {
        super.drawTexts(screenElements, inventorySlot);

        screenElements.widget(new FakeSyncWidget.IntegerSyncer(() -> mCasingTier, val -> mCasingTier = val));
        screenElements
            .widget(new FakeSyncWidget.LongSyncer(() -> mSteamConsumedLastTick, val -> mSteamConsumedLastTick = val));
        screenElements.widget(
            new FakeSyncWidget.LongSyncer(() -> mSuperheatedOutputLastTick, val -> mSuperheatedOutputLastTick = val));
        screenElements
            .widget(new FakeSyncWidget.LongSyncer(() -> mWaterOutputLastTick, val -> mWaterOutputLastTick = val));

        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.gear_compressor.tier")
                        + EnumChatFormatting.GREEN
                        + (mCasingTier == 2 ? StatCollector.translateToLocal("gtsr.gui.tier.steel")
                            : mCasingTier == 1 ? StatCollector.translateToLocal("gtsr.gui.tier.bronze")
                                : StatCollector.translateToLocal("gtsr.gui.tier.none")))
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));

        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.gear_compressor.steam_in")
                        + EnumChatFormatting.RED
                        + NumberFormatUtil.formatNumber(mSteamConsumedLastTick)
                        + " L/s")
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));

        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.GOLD
                        + StatCollector.translateToLocal("gtsr.gui.gear_compressor.sh_steam_out")
                        + EnumChatFormatting.AQUA
                        + NumberFormatUtil.formatNumber(mSuperheatedOutputLastTick)
                        + " L/s")
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));

        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.gear_compressor.water_out")
                        + EnumChatFormatting.BLUE
                        + NumberFormatUtil.formatNumber(mWaterOutputLastTick)
                        + " L/s")
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));
    }

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        aNBT.setInteger("mCasingTier", mCasingTier);
        aNBT.setInteger("mPipeTier", mPipeTier);
        aNBT.setInteger("mGearTier", mGearTier);
        aNBT.setInteger("mFrameTier", mFrameTier);
        aNBT.setInteger("mSyncedEffectiveTier", mSyncedEffectiveTier);
        aNBT.setLong("mSteamConsumedLastTick", mSteamConsumedLastTick);
        aNBT.setLong("mSuperheatedOutputLastTick", mSuperheatedOutputLastTick);
        aNBT.setLong("mWaterOutputLastTick", mWaterOutputLastTick);
        aNBT.setInteger("mWaterOutputRemainder", mWaterOutputRemainder);
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        mCasingTier = aNBT.getInteger("mCasingTier");
        mPipeTier = aNBT.getInteger("mPipeTier");
        mGearTier = aNBT.getInteger("mGearTier");
        mFrameTier = aNBT.getInteger("mFrameTier");
        mSyncedEffectiveTier = aNBT.getInteger("mSyncedEffectiveTier");
        mSteamConsumedLastTick = aNBT.getLong("mSteamConsumedLastTick");
        mSuperheatedOutputLastTick = aNBT.getLong("mSuperheatedOutputLastTick");
        mWaterOutputLastTick = aNBT.getLong("mWaterOutputLastTick");
        mWaterOutputRemainder = Math.max(0, Math.min(19, aNBT.getInteger("mWaterOutputRemainder")));
    }

    @Override
    public MachineVisualState visualState() {
        return machineVisualState;
    }

    @Override
    public MachineVisualDefinition visualDefinition() {
        return MachineVisualDefinition.get("gear_steam_compressor");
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
        machineVisualState.observe(this, aTick, mMachine, mProgresstime, mMaxProgresstime, true);
    }
}
