// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.isAir;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlocksTiered;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.onElementPass;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.withChannel;
import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.SteamInputBus;
import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.SteamOutputBus;
import static gregtech.api.enums.HatchElement.Energy;
import static gregtech.api.enums.HatchElement.ExoticEnergy;
import static gregtech.api.enums.HatchElement.InputHatch;
import static gregtech.api.enums.HatchElement.OutputHatch;
import static gregtech.api.enums.Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL;
import static gregtech.api.enums.Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL_ACTIVE;
import static gregtech.api.enums.Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL_ACTIVE_GLOW;
import static gregtech.api.enums.Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL_GLOW;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.apache.commons.lang3.tuple.Pair;

import com.google.common.collect.ImmutableList;
import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizons.modularui.api.math.Alignment;
import com.gtnewhorizons.modularui.common.widget.DynamicPositionedColumn;
import com.gtnewhorizons.modularui.common.widget.FakeSyncWidget;
import com.gtnewhorizons.modularui.common.widget.SlotWidget;
import com.gtnewhorizons.modularui.common.widget.TextWidget;
import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;
import com.miaokatze.gtsr.api.compat.GTVersionCompat;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.gui.MTEKineticProcessingArrayGui;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRMultiBlockBase;
import com.miaokatze.gtsr.common.machine.base.MTEHatchHighPressureSteamInput;
import com.miaokatze.gtsr.common.machine.base.MTEHatchPressureSteamInput;
import com.miaokatze.gtsr.common.machine.base.MTEHighPressureFluidCoolingHatch;
import com.miaokatze.gtsr.common.machine.base.MTEPressureSteamCoolingHatch;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;
import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.steam.SteamFuelAccount;
import com.miaokatze.gtsr.common.steam.SteamWorkBudget;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.GTSRStructureChannels;
import com.miaokatze.gtsr.common.structure.RebuiltMachineGlass;
import com.miaokatze.gtsr.common.structure.RebuiltMachineMaterials;
import com.miaokatze.gtsr.common.structure.ReviewedStructure;
import com.miaokatze.gtsr.common.structure.ReviewedStructure.Offsets;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.compat.gtnl.IndependentSteamSupport;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import bartworks.system.material.Werkstoff;
import bartworks.system.material.WerkstoffLoader;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.ICleanroom;
import gregtech.api.interfaces.IHatchElement;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.logic.ProcessingLogic;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.recipe.check.SimpleCheckRecipeResult;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.ExoticEnergyInputHelper;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.api.util.HatchElementBuilder;
import gregtech.api.util.IGTHatchAdder;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.api.util.OverclockCalculator;
import gregtech.api.util.ParallelHelper;
import gregtech.api.util.VoidProtectionHelper;
import gregtech.common.blocks.ItemMachines;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;
import gregtech.common.misc.GTStructureChannels;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gregtech.common.tileentities.machines.basic.MTEBoxinator;
import gregtech.common.tileentities.machines.basic.MTEPotionBrewer;
import gregtech.common.tileentities.machines.basic.MTERockBreaker;

@IMetaTileEntity.SkipGenerateDescription
public class MTEKineticProcessingArray extends MTEGTSRMultiBlockBase<MTEKineticProcessingArray>
    implements IConstructable, ISurvivalConstructable, MachineVisualHost {

    private final MachineVisualState machineVisualState = new MachineVisualState();
    public int mGlassTier = -1;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int HORIZONTAL_OFF_SET = 6;
    private static final int VERTICAL_OFF_SET = 6;
    private static final int DEPTH_OFF_SET = 4;
    private static final long BOOST_DURATION_TICKS = 1200L * 20L;
    private static final int SOLID_STEEL_CASING_INDEX = GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings2, 0);
    private static final List<Pair<Block, Integer>> SHELL_CHOICES = RebuiltMachineMaterials.shellChoices();
    private static IStructureDefinition<MTEKineticProcessingArray> STRUCTURE_DEFINITION;
    private static ReviewedStructure<MTEKineticProcessingArray> REVIEWED_DEFINITION;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);

    private int mCasingAmount = 0;
    public int mCasingTier = -1;
    public int mMaterialTier = -1;
    public int mPipeTier = -1;
    public int mGearTier = -1;
    private int mSyncedCasingTier = -1;
    // Render only a material accepted by the latest structure check (or received from the server).
    private int mTextureMaterialTier = -1;

    private ItemStack internalMachineStack = null;
    private RecipeMap<?> recipeMap = null;
    private long boostModeUntil = 0;
    public int mMachineTier = 0;
    public int maxParallel = 0;
    private int mStackSize = 0;

    private final List<MTEHatchPressureSteamInput> mPressureSteamInputs = new ArrayList<>();
    private final List<MTEPressureSteamCoolingHatch> mPressureCoolingHatches = new ArrayList<>();

    private static HatchElementBuilder<MTEKineticProcessingArray> ioConstructionHatches() {
        HatchElementBuilder<MTEKineticProcessingArray> builder = buildHatchAdder(MTEKineticProcessingArray.class)
            .atLeast(SteamInputBus, InputHatch, SteamOutputBus, OutputHatch, Energy.or(ExoticEnergy))
            // Pressure cooling uses the earlier dedicated hatch counter.
            .hatchItemFilterAnd(
                t -> stack -> !(ItemMachines.getMetaTileEntity(stack) instanceof MTEPressureSteamCoolingHatch))
            .casingIndex(SOLID_STEEL_CASING_INDEX)
            .hint(1);
        return builder;
    }

    /**
     * Local hatch elements for pressure steam input and cooling hatches.
     * <p>
     * These elements use custom adders to populate machine-specific hatch lists.
     * Candidate classes, descriptions and counters match the custom registration lists.
     */
    private enum KineticProcessingArrayHatchElement implements IHatchElement<MTEKineticProcessingArray> {

        PressureSteamInput("GTSR.HatchElement.PressureSteamInput",
            MTEKineticProcessingArray::addPressureSteamToMachineList, MTEHatchHighPressureSteamInput.class,
            MTEHatchPressureSteamInput.class) {

            @Override
            public long count(MTEKineticProcessingArray t) {
                return t.mPressureSteamInputs.size() + PipelessSteamSupport.count(t);
            }
        },

        PressureSteamCooling("GTSR.HatchElement.PressureSteamCooling",
            MTEKineticProcessingArray::addPressureCoolingToMachineList, MTEHighPressureFluidCoolingHatch.class,
            MTEPressureSteamCoolingHatch.class) {

            @Override
            public long count(MTEKineticProcessingArray t) {
                return t.mPressureCoolingHatches.size();
            }
        };

        private final String translationKey;
        private final List<Class<? extends IMetaTileEntity>> mteClasses;
        private final IGTHatchAdder<MTEKineticProcessingArray> adder;

        @SafeVarargs
        KineticProcessingArrayHatchElement(String translationKey, IGTHatchAdder<MTEKineticProcessingArray> adder,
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
        public IGTHatchAdder<? super MTEKineticProcessingArray> adder() {
            return adder;
        }

        @Override
        public String getDisplayName() {
            // 使用 1.7.10 原版 StatCollector 单参翻译；GTNH 2.9.0–2.9.2 共用此调用。
            return StatCollector.translateToLocal(translationKey);
        }

        @Override
        public String getDescriptionLangKey() {
            return translationKey;
        }
    }

    /**
     * Pure-Java helper governing throttled {@code markDirty()} cadence: always marks dirty immediately
     * on real state transitions (start/stop/completion/mode change) and otherwise checkpoints at
     * 20-tick boundaries while dirty work is pending.
     */
    public static final class MarkDirtyThrottle {

        public static final int CHECKPOINT_INTERVAL_TICKS = 20;

        private MarkDirtyThrottle() {}

        public static boolean shouldMarkDirty(long tick, boolean stateTransition, boolean dirtyPending) {
            if (stateTransition) return true;
            return dirtyPending && (tick % CHECKPOINT_INTERVAL_TICKS == 0L);
        }
    }

    /**
     * Pure-Java helper for TST-inspired upfront / 20-tick tranche bill settlement.
     */
    public static final class BillSettlement {

        public static final int TRANCHE_TICKS = 20;

        private BillSettlement() {}

        public static int computeTrancheWork(int remainingWork, int fuelSpeed, int minWork) {
            if (remainingWork <= 0) return 0;
            long maxWindow = (long) Math.max(1, fuelSpeed) * TRANCHE_TICKS;
            long clamped = Math.min(remainingWork, Math.max(Math.max(1, minWork), maxWindow));
            return (int) Math.min(Integer.MAX_VALUE, clamped);
        }

        public static boolean canUsePrepaidFastPath(int progress, int work, int trancheSettledUntil, long eu,
            long maxInputPower, long tickEnergy, long paidEnergy, long steam, long availableSteam,
            boolean coolingVerified) {
            return progress + work <= trancheSettledUntil && eu <= maxInputPower - tickEnergy
                && paidEnergy >= eu
                && (steam == 0L || availableSteam >= steam)
                && coolingVerified;
        }
    }

    public double mSteamRate = 0;
    public long mSteamPerAmp = 0;
    public long mRealtimeSteamCost = 0;
    private static final int TIME_PER_TICK = 32;
    private final SteamFuelAccount steamAccount = new SteamFuelAccount();
    private SteamFuel recipeFuel;
    private SteamFuel checkingFuel;
    private long recipeEnergyBill;
    private long recipeSteamBill;
    private long paidEnergy;
    private long tickEnergy;
    private long tickSteam;
    private int timeBudget;
    private int workDone;
    private boolean recipeInputsConsumed;
    private boolean fuelPaymentUncertain;
    private boolean dirtyPending;
    private int trancheSettledUntil;
    private boolean trancheCoolingVerified;
    private long cachedMaxInputPower;
    private boolean lastBoostActive;
    private final ArrayList<MTEHatch> workingSteamHatchesScratch = new ArrayList<>();
    private FluidStack steamRequestScratch;
    private FluidStack coolantRequestScratch;
    public int mFuelParallelMultiplier = 1;
    public int mParallelCount = 0;
    public String mMachineName = "";
    public long mMaxRecipeVoltage = 0;
    public long mBoostRemainingSeconds = 0;

    public MTEKineticProcessingArray(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
        cleanroomReference.setCleanroom(KineticCleanroom.INSTANCE);
        registerProgressEntries();
    }

    public MTEKineticProcessingArray(String aName) {
        super(aName);
        cleanroomReference.setCleanroom(KineticCleanroom.INSTANCE);
        registerProgressEntries();
    }

    // GTSR 进度词条：注册顺序 = GUI 终端显示顺序（蒸汽速率/每安培/高压蒸汽/并行；电压与增幅模式为文本行保留在 GUI）
    private void registerProgressEntries() {
        registerEntry(
            "steam_rate",
            "gtsr.gui.kinetic_array.steam_rate",
            "%.2f",
            EnumChatFormatting.AQUA,
            () -> mSteamRate);
        registerEntry(
            "steam_per_amp",
            "gtsr.gui.kinetic_array.steam_per_amp",
            "%,.0f L/t",
            EnumChatFormatting.YELLOW,
            () -> mSteamPerAmp);
        registerEntry(
            "hp_steam",
            "gtsr.gui.kinetic_array.hp_steam",
            "%,.0f L/t",
            EnumChatFormatting.RED,
            () -> mRealtimeSteamCost);
        // 并行：显示 "当前/上限"，formatter 内读机器字段拼上限
        registerEntryCustom(
            "parallel",
            "gtsr.gui.kinetic_array.parallel",
            EnumChatFormatting.LIGHT_PURPLE,
            () -> mParallelCount,
            v -> NumberFormatUtil.formatNumber((long) v) + EnumChatFormatting.WHITE
                + "/"
                + EnumChatFormatting.YELLOW
                + NumberFormatUtil.formatNumber(maxParallel)
                + (mFuelParallelMultiplier > 1 ? " ×" + mFuelParallelMultiplier : ""));
    }

    /** One material channel validates shell, pipe and gear together; legacy fields remain derived mirrors. */
    public void setMaterialTier(int tier) {
        mMaterialTier = tier;
        mPipeTier = tier;
        mGearTier = tier;
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEKineticProcessingArray(mName);
    }

    @Override
    public IStructureDefinition<MTEKineticProcessingArray> getStructureDefinition() {
        if (STRUCTURE_DEFINITION == null) {
            IStructureElement<MTEKineticProcessingArray> casing = ofChain(
                buildHatchAdder(MTEKineticProcessingArray.class)
                    .atLeast(KineticProcessingArrayHatchElement.PressureSteamInput)
                    .casingIndex(SOLID_STEEL_CASING_INDEX)
                    .hint(1)
                    .build(),
                buildHatchAdder(MTEKineticProcessingArray.class)
                    .atLeast(KineticProcessingArrayHatchElement.PressureSteamCooling)
                    .casingIndex(SOLID_STEEL_CASING_INDEX)
                    .hint(1)
                    .build(),
                ioConstructionHatches().build(),
                onElementPass(
                    MTEKineticProcessingArray::onCasingAdded,
                    withChannel(
                        "material",
                        ofBlocksTiered(
                            RebuiltMachineMaterials::shellTier,
                            SHELL_CHOICES,
                            -1,
                            (t, tier) -> t.setMaterialTier(tier),
                            t -> t.mMaterialTier))));
            STRUCTURE_DEFINITION = StructureDefinition.<MTEKineticProcessingArray>builder()
                .addChannel(
                    "casing",
                    1,
                    RebuiltMachineMaterials.voltageChoices()
                        .size())
                .addChannel("material", 1, SHELL_CHOICES.size())
                .addChannel(
                    "glass",
                    1,
                    RebuiltMachineGlass.choices()
                        .size())
                .addShape(STRUCTURE_PIECE_MAIN, transpose(visualDefinition().shapeLayers()))
                .addElement('B', casing)
                .addElement('H', casing)
                .addElement(
                    'R',
                    withChannel(
                        "material",
                        ofBlocksTiered(
                            RebuiltMachineMaterials::shellTier,
                            SHELL_CHOICES,
                            -1,
                            (t, tier) -> t.setMaterialTier(tier),
                            t -> t.mMaterialTier)))
                .addElement(
                    'S',
                    withChannel(
                        "material",
                        ofBlocksTiered(
                            RebuiltMachineMaterials::pipeTier,
                            RebuiltMachineMaterials.pipeChoices(),
                            -1,
                            (t, tier) -> t.setMaterialTier(tier),
                            t -> t.mMaterialTier)))
                .addElement('A', isAir())
                .addElement(
                    'U',
                    withChannel(
                        "casing",
                        ofBlocksTiered(
                            RebuiltMachineMaterials::voltageTier,
                            RebuiltMachineMaterials.voltageChoices(),
                            -1,
                            (t, tier) -> t.mCasingTier = tier,
                            t -> t.mCasingTier)))
                .addElement(
                    'G',
                    withChannel(
                        "glass",
                        ofBlocksTiered(
                            RebuiltMachineGlass::tier,
                            RebuiltMachineGlass.choices(),
                            -1,
                            (t, tier) -> t.mGlassTier = tier,
                            t -> t.mGlassTier)))
                .addElement(
                    'C',
                    withChannel(
                        "material",
                        ofBlocksTiered(
                            RebuiltMachineMaterials::pipeTier,
                            RebuiltMachineMaterials.pipeChoices(),
                            -1,
                            (t, tier) -> t.setMaterialTier(tier),
                            t -> t.mMaterialTier)))
                .addElement(
                    'D',
                    withChannel(
                        "material",
                        ofBlocksTiered(
                            RebuiltMachineMaterials::gearTier,
                            RebuiltMachineMaterials.gearChoices(),
                            -1,
                            (t, tier) -> t.setMaterialTier(tier),
                            t -> t.mMaterialTier)))
                .addElement(
                    'E',
                    withChannel(
                        "material",
                        ofBlocksTiered(
                            RebuiltMachineMaterials::frameTier,
                            RebuiltMachineMaterials.frameChoices(),
                            -1,
                            (t, tier) -> t.setMaterialTier(tier),
                            t -> t.mMaterialTier)))
                .build();
        }
        if (!ControllerRevision.isNew(mName)) return STRUCTURE_DEFINITION;
        if (REVIEWED_DEFINITION == null) {
            StructureDefinition<MTEKineticProcessingArray> nativeStructure = (StructureDefinition<MTEKineticProcessingArray>) STRUCTURE_DEFINITION;
            REVIEWED_DEFINITION = ReviewedStructure.create(
                ControllerRevision.KINETIC_PROCESSING_ARRAY.designId(),
                STRUCTURE_DEFINITION,
                Collections.singletonMap(
                    "material:casing",
                    nativeStructure.getElements()
                        .get('U')),
                array -> RebuiltMachineMaterials.materialRank(array.mMaterialTier) - 1);
        }
        return REVIEWED_DEFINITION;
    }

    private Offsets mainOffsets() {
        return getStructureDefinition() instanceof ReviewedStructure<?>reviewed ? reviewed.offsets(STRUCTURE_PIECE_MAIN)
            : LEGACY_OFFSETS;
    }

    private static Block TIER6_FRAME_BLOCK;
    private static Integer TIER6_FRAME_META;

    private static Block getTier6FrameBlock() {
        if (TIER6_FRAME_BLOCK == null) {
            TIER6_FRAME_BLOCK = GregTechAPI.sBlockFramesBW;
            if (TIER6_FRAME_BLOCK == null) TIER6_FRAME_BLOCK = GameRegistry.findBlock("gregtech", "bw.frames");
        }
        return TIER6_FRAME_BLOCK;
    }

    private static int getTier6FrameMeta() {
        if (TIER6_FRAME_META == null) {
            Werkstoff werkstoff = WerkstoffLoader.RhodiumPlatedPalladium;
            TIER6_FRAME_META = werkstoff != null ? (int) werkstoff.getmID() : 88;
        }
        return TIER6_FRAME_META;
    }

    @Nullable
    public static Integer getCasingTier(Block block, int meta) {
        return RebuiltMachineMaterials.voltageTier(block, meta);
    }

    @Nullable
    public static Integer getPipeTier(Block block, int meta) {
        return RebuiltMachineMaterials.pipeTier(block, meta);
    }

    @Nullable
    public static Integer getGearTier(Block block, int meta) {
        return RebuiltMachineMaterials.gearTier(block, meta);
    }

    @Nullable
    public static Integer getFrameTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockFrames) {
            if (meta == Materials.Steel.mMetaItemSubID) return 1;
            if (meta == Materials.Aluminium.mMetaItemSubID) return 2;
            if (meta == Materials.StainlessSteel.mMetaItemSubID) return 3;
            if (meta == Materials.Titanium.mMetaItemSubID) return 4;
            if (meta == Materials.TungstenSteel.mMetaItemSubID) return 5;
            if (meta == Materials.Iridium.mMetaItemSubID) return 7;
            if (meta == Materials.Osmium.mMetaItemSubID) return 8;
            if (meta == Materials.Neutronium.mMetaItemSubID) return 9;
            if (meta == Materials.Bedrockium.mMetaItemSubID) return 10;
            if (meta == 397) return 11; // Infinity (UIV)
            if (meta == 588) return 12; // SpaceTime
        }
        if (block == getTier6FrameBlock() && meta == getTier6FrameMeta()) return 6;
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
            addIfSmartInput(hatch);
            mPressureSteamInputs.add(hatch);
            return true;
        }
        return false;
    }

    private boolean addPressureCoolingToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (aTileEntity == null) return false;
        IMetaTileEntity mte = aTileEntity.getMetaTileEntity();
        if (mte instanceof MTEPressureSteamCoolingHatch hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            mPressureCoolingHatches.add(hatch);
            return true;
        }
        return false;
    }

    @Override
    public void checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack, List<StructureError> errors) {
        PipelessSteamSupport.clear(this);
        mCasingAmount = 0;
        mCasingTier = -1;
        mMaterialTier = -1;
        mPipeTier = -1;
        mGearTier = -1;
        mSyncedCasingTier = -1;
        mTextureMaterialTier = -1;
        mGlassTier = -1;
        mPressureSteamInputs.clear();
        mPressureCoolingHatches.clear();

        Offsets offsets = mainOffsets();
        if (!checkPiece(STRUCTURE_PIECE_MAIN, offsets.a(), offsets.b(), offsets.c(), errors)) {
            return;
        }
        if (mCasingTier <= 0 || mCasingTier > 12
            || mGlassTier < mCasingTier
            || RebuiltMachineMaterials.materialRank(mMaterialTier) == 0) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        boolean hasEnergy = !mEnergyHatches.isEmpty() || !mExoticEnergyHatches.isEmpty();
        boolean hasSteamInput = !(mPressureSteamInputs.isEmpty() && PipelessSteamSupport.count(this) == 0)
            || !mInputHatches.isEmpty()
            || GTSRHatchFluidAccess.hasWorkingFluidDualInput(mDualInputHatches);
        // 兼容 Crafting Input Bus/Buffer/Proxy (ME) 等 DualInputHatch：GT5U 父类 addInputBusToMachineList
        // 会将 IDualInputHatch 实例（MTEHatchCraftingInputME/Slave extends MTEHatchInputBus）自动重定向到
        // mDualInputHatches（supportsCraftingMEBuffer() 默认 true），此处需一并计入有效输入判断，
        // 否则玩家只放样板输入总成时 hasInput=false 导致结构检测失败。仿照 GT5U MTEEnhancedMultiBlockBase.checkHasAnyInput。
        boolean hasInput = !mInputBusses.isEmpty() || !mInputHatches.isEmpty() || !mDualInputHatches.isEmpty();
        boolean hasOutput = !mOutputBusses.isEmpty() || !mOutputHatches.isEmpty() || !mPressureCoolingHatches.isEmpty();
        if (!hasEnergy || !hasSteamInput || !hasInput || !hasOutput) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        mTextureMaterialTier = mMaterialTier;
        updateAllHatchTextures();
    }

    private void checkInternalMachine() {
        ItemStack controllerStack = getControllerSlot();

        if (controllerStack == null || controllerStack.stackSize < 1) {
            resetMachineInfo();
            return;
        }

        // recipeMap 为运行时引用不可序列化，读档后 internalMachineStack 已从 NBT 恢复但 recipeMap 为 null；
        // 此时 internalMachineStack 与控制器槽内的机器 stack 完全一致（单台机器时连 stackSize 都相同），
        // 若仅靠 stack 比对会判定"未变更"而永不重建 recipeMap，导致重进存档后机器罢工。
        // 故 recipeMap 为 null 时也视为需要重新推导（自愈，最坏代价为每 tick 一次廉价重查）。
        boolean machineChanged = internalMachineStack == null
            || !ItemStack.areItemStacksEqual(internalMachineStack, controllerStack)
            || recipeMap == null;

        if (machineChanged) {
            MTEBasicMachine mte = getMTE(controllerStack);
            if (mte == null) {
                resetMachineInfo();
                return;
            }
            internalMachineStack = controllerStack.copy();
            internalMachineStack.stackSize = 1;
            recipeMap = mapToMultiblockRecipeMap(mte.getRecipeMap());
            mMachineTier = mte.mTier;
            mMachineName = mte.getInventoryName();

            for (var tInputBus : mInputBusses) {
                tInputBus.mRecipeMap = recipeMap;
            }
            for (var tInputHatch : mInputHatches) {
                tInputHatch.mRecipeMap = recipeMap;
            }
        }

        mStackSize = controllerStack.stackSize;
        maxParallel = (1 + 2 * mMachineTier) + mStackSize;
    }

    /**
     * 将单方块机器的配方表映射到对应的多方块配方表。
     * 电解机/离心机/化学反应釜/搅拌机/碎石机/干燥机（化学脱水机）分别映射到 GT++ 工业电解机、
     * GT++ 工业离心机、GT5U 大型化学反应釜、GT++ 大型搅拌机、GT++ 工业碎石机、
     * GT++ 工业脱水机（与 GT5U/GT++ 官方多方块实现同表驱动）。
     * 其他机器（如打包机、酿造机）保持原配方表不变（官方多方块同表）。
     * <p>
     * GTNH 2.9.0–2.9.2 的这些配方图均位于 RecipeMaps（GT .265/.275/.277）。
     * 现有 {@link GTVersionCompat#gppRecipeMap(String)} 门面直接读取公开字段；
     * 不探测旧宿主、不吞链接异常。只有输入 original 本身为空时，此方法返回 null。
     * </p>
     */
    private static RecipeMap<?> mapToMultiblockRecipeMap(@Nullable RecipeMap<?> original) {
        if (original == null) {
            return null;
        }
        if (original == RecipeMaps.electrolyzerRecipes) {
            return GTVersionCompat.gppRecipeMap("electrolyzerNonCellRecipes");
        }
        if (original == RecipeMaps.centrifugeRecipes) {
            return GTVersionCompat.gppRecipeMap("centrifugeNonCellRecipes");
        }
        if (original == RecipeMaps.chemicalReactorRecipes) {
            return RecipeMaps.multiblockChemicalReactorRecipes;
        }
        if (original == RecipeMaps.mixerRecipes) {
            return GTVersionCompat.gppRecipeMap("mixerNonCellRecipes");
        }
        if (original == GTVersionCompat.gppRecipeMap("chemicalDehydratorRecipes")) {
            return GTVersionCompat.gppRecipeMap("chemicalDehydratorNonCellRecipes");
        }
        if (original == RecipeMaps.rockBreakerFakeRecipes) {
            return GTVersionCompat.gppRecipeMap("multiblockRockBreakerRecipes");
        }
        return original;
    }

    private void resetMachineInfo() {
        if (internalMachineStack == null && recipeMap == null) return;
        internalMachineStack = null;
        recipeMap = null;
        mMaxRecipeVoltage = 0;
        mMachineTier = 0;
        maxParallel = 0;
        mStackSize = 0;
        mMachineName = "";
        mSteamRate = 0;
        mSteamPerAmp = 0;
        mRealtimeSteamCost = 0;
        mParallelCount = 0;

        for (var tInputBus : mInputBusses) {
            tInputBus.mRecipeMap = null;
        }
        for (var tInputHatch : mInputHatches) {
            tInputHatch.mRecipeMap = null;
        }
    }

    @Nullable
    private static MTEBasicMachine getMTE(ItemStack itemStack) {
        if (itemStack == null || itemStack.stackSize < 1) return null;
        if (itemStack.getItem() != Item.getItemFromBlock(GregTechAPI.sBlockMachines)) return null;
        int meta = itemStack.getItemDamage();
        if (meta < 0 || meta >= GregTechAPI.MAXIMUM_METATILE_IDS) return null;
        IMetaTileEntity mte = GregTechAPI.METATILEENTITIES[meta];
        // 放宽白名单：除 MTEBasicMachineWithRecipe 外，接受打包机/酿造机/碎石机。
        // 三者是 MTEBasicMachine 直系子类，getRecipeMap 返回有数据的数据表，KPA 的
        // ProcessingLogic 可直接驱动（打包机/酿造机与官方多方块同表，碎石机经
        // mapToMultiblockRecipeMap 映射到工业碎石机表）。
        if (mte instanceof MTEBasicMachineWithRecipe || mte instanceof MTEBoxinator
            || mte instanceof MTEPotionBrewer
            || mte instanceof MTERockBreaker) {
            return (MTEBasicMachine) mte;
        }
        return null;
    }

    private long getWorldTime() {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        return base == null || base.getWorld() == null ? 0L
            : base.getWorld()
                .getTotalWorldTime();
    }

    private boolean isBoostModeActive() {
        if (boostModeUntil <= 0L) return false;
        IGregTechTileEntity base = getBaseMetaTileEntity();
        return base != null && base.getWorld() != null
            && boostModeUntil > base.getWorld()
                .getTotalWorldTime();
    }

    private long getBoostRemainingSeconds() {
        if (!isBoostModeActive()) return 0L;
        return (boostModeUntil - getWorldTime() + 19L) / 20L;
    }

    private long getMaxRecipeVoltage() {
        if (internalMachineStack == null || mMachineTier < 0
            || mMachineTier >= GTValues.V.length
            || mCasingTier < 1
            || mGlassTier < mCasingTier) return 0L;
        int voltageTier = Math
            .min(mCasingTier, Math.min(mMachineTier + (isBoostModeActive() ? 1 : 0), GTValues.V.length - 1));
        return GTValues.V[voltageTier];
    }

    private void updateBoostDisplay() {
        mBoostRemainingSeconds = getBoostRemainingSeconds();
        mMaxRecipeVoltage = getMaxRecipeVoltage();
    }

    public int getSteamConsumptionRate() {
        return switch (mMaterialTier) {
            case RebuiltMachineMaterials.TUNGSTEN_STEEL -> 1;
            case RebuiltMachineMaterials.TITANIUM -> 2;
            case RebuiltMachineMaterials.ALUMINIUM, RebuiltMachineMaterials.STAINLESS_STEEL -> 3;
            default -> 4;
        };
    }

    /** The same final EU drain used by the GT running tick, with the int negation performed as long. */
    @Override
    protected long getActualEnergyUsage() {
        return Math.abs((long) mEUt) * 10000L / Math.max(1000, mEfficiency);
    }

    public long steamCostForEUt(long actualEUt) {
        return actualEUt * getSteamConsumptionRate();
    }

    private long calculateSteamCostPerTick() {
        return mEUt < 0 ? steamCostForEUt(getActualEnergyUsage()) : 0;
    }

    private boolean hasSufficientSuperheatedSteam(long required) {
        if (PipelessSteamSupport.count(this) > 0) {
            FluidStack steam = FluidRegistry.getFluidStack("ic2superheatedsteam", 1);
            return required <= 0
                || IndependentSteamSupport.available(this, mInputHatches, mPressureSteamInputs, steam, required)
                    >= required;
        }
        if (required <= 0) return true;
        long total = 0;
        // v1.10.4：ME 输入仓兼容——3 参 drain(UNKNOWN,...) 模拟（本地罐/网络均有效）
        // v1.10.6：统一走 GTSRHatchFluidAccess 探测（按需量）
        FluidStack superheatedProbe = FluidRegistry.getFluidStack("ic2superheatedsteam", 1);
        if (superheatedProbe != null) {
            total = GTSRHatchFluidAccess.probeFluidAmountAcross(mInputHatches, superheatedProbe, required);
            if (total >= required) return true;
            total += GTSRHatchFluidAccess
                .probeFluidAmountFromDuals(mDualInputHatches, superheatedProbe, required - total);
            if (total >= required) return true;
        }
        for (MTEHatchPressureSteamInput hatch : mPressureSteamInputs) {
            FluidStack fs = hatch.getFluid();
            if (fs != null && GTModHandler.isSuperHeatedSteam(fs) && fs.amount > 0) {
                total += fs.amount;
                if (total >= required) return true;
            }
        }
        return false;
    }

    private boolean depleteSuperheatedSteam(long required) {
        if (PipelessSteamSupport.count(this) > 0) {
            if (required <= 0) return true;
            FluidStack steam = FluidRegistry.getFluidStack("ic2superheatedsteam", 1);
            if (IndependentSteamSupport.available(this, mInputHatches, mPressureSteamInputs, steam, required)
                < required) return false;
            return IndependentSteamSupport.drain(this, mInputHatches, mPressureSteamInputs, steam, required)
                == required;
        }
        long remaining = required;
        FluidStack superheatedProbe = FluidRegistry.getFluidStack("ic2superheatedsteam", 1);
        if (superheatedProbe != null) {
            remaining -= GTSRHatchFluidAccess.depleteFluidAcross(mInputHatches, superheatedProbe, remaining);
            remaining -= GTSRHatchFluidAccess.depleteFluidFromDuals(mDualInputHatches, superheatedProbe, remaining);
        }
        if (remaining <= 0) return true;
        for (MTEHatchPressureSteamInput hatch : mPressureSteamInputs) {
            FluidStack fs = hatch.getFluid();
            if (fs != null && GTModHandler.isSuperHeatedSteam(fs) && fs.amount > 0) {
                int canDrain = (int) Math.min(remaining, fs.amount);
                hatch.drain(canDrain, true);
                remaining -= canDrain;
                if (remaining <= 0) return true;
            }
        }
        return remaining <= 0;
    }

    private void outputCoolingSteam(long steamAmount) {
        SteamFuel fuel = SteamFuel.SUPERHEATED;
        steamAccount.credit(fuel, steamAmount, fuel.billingDivisor());
        steamAccount.spend(
            fuel,
            steamAmount,
            fuel.billingDivisor(),
            !mPressureCoolingHatches.isEmpty() || !mOutputHatches.isEmpty());
        tickSteam += steamAmount;
        drainRecipeCooling();
    }

    private boolean hasCoolingSteamSpace(long required) {
        if (mPressureCoolingHatches.isEmpty()) return true;
        long capacity = 0;
        for (MTEPressureSteamCoolingHatch hatch : GTUtility.validMTEList(mPressureCoolingHatches)) {
            FluidStack fluid = hatch.getFluid();
            capacity += hatch.getCapacity() - (fluid != null ? fluid.amount : 0);
            if (capacity >= required) return true;
        }
        return required <= 0;
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        super.onPostTick(aBaseMetaTileEntity, aTick);
        if (aBaseMetaTileEntity.isServerSide()) {
            boolean boostActive = isBoostModeActive();
            if (aTick % 20L == 0L || boostActive != lastBoostActive) {
                lastBoostActive = boostActive;
                updateBoostDisplay();
            }
            if (mMaxProgresstime <= 0 && mParallelCount != 0) mParallelCount = 0;
        }
        machineVisualState.observe(this, aTick, mMachine, mProgresstime, mMaxProgresstime, true);
    }

    @Override
    public boolean onRightclick(IGregTechTileEntity aBaseMetaTileEntity, EntityPlayer aPlayer, ForgeDirection side,
        float aX, float aY, float aZ) {
        ItemStack held = aPlayer.getHeldItem();
        if (held != null && GTSRItemList.SteamEntangledSingularity.isStackEqual(held, false, true)) {
            if (aBaseMetaTileEntity.isServerSide()) {
                held.stackSize--;
                if (held.stackSize <= 0) {
                    aPlayer.inventory.mainInventory[aPlayer.inventory.currentItem] = null;
                }
                boostModeUntil = getWorldTime() + BOOST_DURATION_TICKS;
                updateBoostDisplay();
                aPlayer.inventoryContainer.detectAndSendChanges();
            }
            return true;
        }
        return super.onRightclick(aBaseMetaTileEntity, aPlayer, side, aX, aY, aZ);
    }

    @Override
    public boolean onRunningTick(ItemStack aStack) {
        if (recipeFuel != null) return payRecipeWork();
        long steamPerTick = calculateSteamCostPerTick();
        drainRecipeCooling();
        if (!hasSufficientSuperheatedSteam(steamPerTick) || !SteamWorkBudget
            .hasCoolingRoom(steamAccount, SteamFuel.SUPERHEATED, steamPerTick, mPressureCoolingHatches)) {
            stopMachine();
            return false;
        }
        if (!super.onRunningTick(aStack)) return false;
        if (steamPerTick > 0) {
            if (!depleteSuperheatedSteam(steamPerTick)) {
                stopMachine();
                return false;
            }
            outputCoolingSteam(steamPerTick);
        }
        mRealtimeSteamCost = steamPerTick;
        return true;
    }

    @Override
    protected void runMachine(IGregTechTileEntity te, long tick) {
        timeBudget = TIME_PER_TICK;
        tickEnergy = 0;
        tickSteam = 0;
        boolean wasRunning = mMaxProgresstime > 0;
        SteamFuel prevFuel = recipeFuel;
        do {
            workDone = 0;
            super.runMachine(te, tick);
        } while (workDone > 0 && timeBudget > 0 && mMaxProgresstime > 0 && recipeFuel != null);
        if (steamAccount.fuel() != null) {
            mRealtimeSteamCost = tickSteam;
            if (mMaxProgresstime <= 0 || mProgresstime >= trancheSettledUntil) {
                drainRecipeCooling();
            }
        }
        boolean isRunning = mMaxProgresstime > 0;
        boolean stateTransition = (wasRunning != isRunning) || (prevFuel != recipeFuel) || fuelPaymentUncertain;
        if (MarkDirtyThrottle.shouldMarkDirty(tick, stateTransition, dirtyPending)) {
            markDirty();
            dirtyPending = false;
        }
    }

    private boolean payRecipeWork() {
        if (fuelPaymentUncertain) return false;
        int speed = fuelSpeed(recipeFuel);
        int timePerWork = TIME_PER_TICK / speed;
        int work = Math.min(timeBudget / timePerWork, mMaxProgresstime - mProgresstime);
        if (work <= 0) return false;
        if (mProgresstime + work == mMaxProgresstime && !hasRecipeOutputRoom()) return false;
        long eu = SteamWorkBudget.charge(recipeEnergyBill, mMaxProgresstime, mProgresstime, work);
        long steam = SteamWorkBudget.charge(recipeSteamBill, mMaxProgresstime, mProgresstime, work);
        int divisor = recipeFuel.billingDivisor();
        boolean collectCooling = !mPressureCoolingHatches.isEmpty() || !mOutputHatches.isEmpty();

        if (!BillSettlement.canUsePrepaidFastPath(
            mProgresstime,
            work,
            trancheSettledUntil,
            eu,
            cachedMaxInputPower,
            tickEnergy,
            paidEnergy,
            steam,
            steamAccount.available(recipeFuel),
            mPressureCoolingHatches.isEmpty() || trancheCoolingVerified)) {
            cachedMaxInputPower = getMaxInputPower();
            if (eu > cachedMaxInputPower - tickEnergy) return false;
            if (!settleTranche(recipeFuel, mProgresstime, work, eu, steam)) return false;
        }
        if (paidEnergy < eu || steam > 0 && !steamAccount.spend(recipeFuel, steam, divisor, collectCooling)) {
            return false;
        }
        paidEnergy -= eu;
        tickEnergy += eu;
        tickSteam += steam > 0 ? Math.max(1L, steam / divisor) : 0L;
        workDone = work;
        timeBudget -= work * timePerWork;
        dirtyPending = true;
        if (mProgresstime + work >= trancheSettledUntil) {
            drainRecipeCooling();
        }
        return true;
    }

    private boolean settleTranche(SteamFuel fuel, int offset, int minWork, long minEu, long minSteam) {
        int remaining = mMaxProgresstime - offset;
        int trancheWork = BillSettlement.computeTrancheWork(remaining, fuelSpeed(fuel), minWork);
        int divisor = fuel.billingDivisor();
        var hatches = getExoticAndNormalEnergyHatchList();
        drainRecipeCooling();

        if (trancheWork > minWork) {
            long trancheEu = SteamWorkBudget.charge(recipeEnergyBill, mMaxProgresstime, offset, trancheWork);
            long trancheSteam = SteamWorkBudget.charge(recipeSteamBill, mMaxProgresstime, offset, trancheWork);
            long unpaidTrancheEu = Math.max(0L, trancheEu - paidEnergy);
            long neededTrancheSteam = steamAccount.required(fuel, trancheSteam, divisor);
            if (SteamWorkBudget.hasCoolingRoom(steamAccount, fuel, trancheSteam, mPressureCoolingHatches)
                && SteamWorkBudget.hasEnergy(unpaidTrancheEu, hatches)
                && hasRecipeSteam(fuel, neededTrancheSteam)
                && payRecipeSteam(fuel, trancheSteam)) {
                if (unpaidTrancheEu > 0) {
                    paidEnergy += SteamWorkBudget.takeEnergy(unpaidTrancheEu, hatches);
                    dirtyPending = true;
                }
                trancheSettledUntil = offset + trancheWork;
                trancheCoolingVerified = true;
                return true;
            }
        }

        long unpaidStep = Math.max(0L, minEu - paidEnergy);
        if (!SteamWorkBudget.hasCoolingRoom(steamAccount, fuel, minSteam, mPressureCoolingHatches)
            || !SteamWorkBudget.hasEnergy(unpaidStep, hatches)
            || !payRecipeSteam(fuel, minSteam)) {
            return false;
        }
        if (unpaidStep > 0) {
            paidEnergy += SteamWorkBudget.takeEnergy(unpaidStep, hatches);
            dirtyPending = true;
        }
        trancheSettledUntil = offset + minWork;
        trancheCoolingVerified = false;
        return true;
    }

    private void trySettleInitialTranche(SteamFuel fuel) {
        if (fuel == null || mMaxProgresstime <= 0 || fuelPaymentUncertain) return;
        int speed = fuelSpeed(fuel);
        int trancheWork = BillSettlement.computeTrancheWork(mMaxProgresstime, speed, Math.min(mMaxProgresstime, speed));
        if (trancheWork <= 0) return;
        int divisor = fuel.billingDivisor();
        long trancheEu = SteamWorkBudget.charge(recipeEnergyBill, mMaxProgresstime, 0, trancheWork);
        long trancheSteam = SteamWorkBudget.charge(recipeSteamBill, mMaxProgresstime, 0, trancheWork);
        long unpaidTrancheEu = Math.max(0L, trancheEu - paidEnergy);
        long neededTrancheSteam = steamAccount.required(fuel, trancheSteam, divisor);
        var hatches = getExoticAndNormalEnergyHatchList();
        drainRecipeCooling();
        if (SteamWorkBudget.hasCoolingRoom(steamAccount, fuel, trancheSteam, mPressureCoolingHatches)
            && SteamWorkBudget.hasEnergy(unpaidTrancheEu, hatches)
            && hasRecipeSteam(fuel, neededTrancheSteam)
            && payRecipeSteam(fuel, trancheSteam)) {
            if (unpaidTrancheEu > 0) {
                paidEnergy += SteamWorkBudget.takeEnergy(unpaidTrancheEu, hatches);
                dirtyPending = true;
            }
            trancheSettledUntil = trancheWork;
            trancheCoolingVerified = true;
        }
    }

    private boolean hasRecipeOutputRoom() {
        if (!protectsExcessItem() && !protectsExcessFluid()) return true;
        return new VoidProtectionHelper().setMachine(this)
            .setItemOutputs(mOutputItems == null ? GTValues.emptyItemStackArray : mOutputItems)
            .setFluidOutputs(mOutputFluids == null ? GTValues.emptyFluidStackArray : mOutputFluids)
            .setMaxParallel(1)
            .build()
            .getMaxParallel() > 0;
    }

    private List<MTEHatch> workingSteamHatches() {
        workingSteamHatchesScratch.clear();
        for (int i = 0, n = mPressureSteamInputs.size(); i < n; i++) {
            MTEHatch hatch = mPressureSteamInputs.get(i);
            if (hatch != null && hatch.isValid()) workingSteamHatchesScratch.add(hatch);
        }
        for (int i = 0, n = mInputHatches.size(); i < n; i++) {
            MTEHatch hatch = mInputHatches.get(i);
            if (hatch != null && hatch.isValid()) workingSteamHatchesScratch.add(hatch);
        }
        return workingSteamHatchesScratch;
    }

    private FluidStack reuseSteamRequest(net.minecraftforge.fluids.Fluid fluid, int amount) {
        if (steamRequestScratch != null && steamRequestScratch.getFluid() == fluid && steamRequestScratch.tag == null) {
            steamRequestScratch.amount = amount;
            return steamRequestScratch;
        }
        steamRequestScratch = new FluidStack(fluid, amount);
        return steamRequestScratch;
    }

    private FluidStack reuseCoolantRequest(net.minecraftforge.fluids.Fluid fluid, int amount) {
        if (coolantRequestScratch != null && coolantRequestScratch.getFluid() == fluid
            && coolantRequestScratch.tag == null) {
            coolantRequestScratch.amount = amount;
            return coolantRequestScratch;
        }
        coolantRequestScratch = new FluidStack(fluid, amount);
        return coolantRequestScratch;
    }

    private boolean hasRecipeSteam(SteamFuel fuel, long needed) {
        if (needed == 0) return true;
        net.minecraftforge.fluids.Fluid fluid = fuel.resolveFluid();
        if (needed > Integer.MAX_VALUE || fluid == null) return false;
        FluidStack request = reuseSteamRequest(fluid, (int) needed);
        long supplied = GTSRHatchFluidAccess.probeWorkingFluid(workingSteamHatches(), mDualInputHatches, request);
        return supplied + PipelessSteamSupport.drain(this, request, needed - supplied, true) >= needed;
    }

    private boolean payRecipeSteam(SteamFuel fuel, long steam) {
        int divisor = fuel.billingDivisor();
        long needed = steamAccount.required(fuel, steam, divisor);
        if (needed == 0) return true;
        net.minecraftforge.fluids.Fluid fluid = fuel.resolveFluid();
        if (needed > Integer.MAX_VALUE || fluid == null) return false;
        FluidStack request = reuseSteamRequest(fluid, (int) needed);
        List<MTEHatch> hatches = workingSteamHatches();
        int local = GTSRHatchFluidAccess.probeWorkingFluid(hatches, mDualInputHatches, request);
        if (local + PipelessSteamSupport.drain(this, request, needed - local, true) < needed) return false;
        try {
            GTSRHatchFluidAccess.payWorkingFluid(hatches, mDualInputHatches, request, paid -> {
                steamAccount.credit(fuel, paid, divisor);
                dirtyPending = true;
            });
            long outstanding = steamAccount.required(fuel, steam, divisor);
            if (outstanding > 0) {
                int paid = (int) PipelessSteamSupport.drain(this, request, outstanding, false);
                if (paid > 0) {
                    steamAccount.credit(fuel, paid, divisor);
                    dirtyPending = true;
                }
            }
        } catch (RuntimeException uncertain) {
            fuelPaymentUncertain = true;
            markDirty();
            dirtyPending = false;
            return false;
        }
        return steamAccount.required(fuel, steam, divisor) == 0;
    }

    private void drainRecipeCooling() {
        SteamFuel source = steamAccount.fuel();
        if (source == null || source.coolant() == null || steamAccount.pendingCoolant() == 0) return;
        if (mPressureCoolingHatches.isEmpty()) {
            // GT commits the recipe's protected fluid output before outputAfterRecipe. Shared tanks
            // must stay available until that commit, even when a heating step has already finished.
            if (mOutputHatches.isEmpty() || mOutputFluids != null && mOutputFluids.length != 0) return;
            int pending = (int) Math.min(Integer.MAX_VALUE, steamAccount.pendingCoolant());
            FluidStack coolant = reuseCoolantRequest(source.coolant(), pending);
            addOutputPartial(coolant);
            steamAccount.takeCoolant(pending - coolant.amount);
            if (pending != coolant.amount) dirtyPending = true;
            return;
        }
        for (int i = 0, n = mPressureCoolingHatches.size(); i < n; i++) {
            MTEPressureSteamCoolingHatch hatch = mPressureCoolingHatches.get(i);
            if (hatch == null || !hatch.isValid()) continue;
            int pending = (int) Math.min(Integer.MAX_VALUE, steamAccount.pendingCoolant());
            int moved = hatch.acceptCoolingFluid(reuseCoolantRequest(source.coolant(), pending), true);
            if (moved > 0) {
                steamAccount.takeCoolant(moved);
                dirtyPending = true;
            }
            if (steamAccount.pendingCoolant() == 0) break;
        }
    }

    static int fuelSpeed(SteamFuel fuel) {
        return fuel.speed() * (fuel.isDense() ? 2 : 1);
    }

    static int fuelParallelLimit(int base, SteamFuel fuel) {
        return (int) Math.min(Integer.MAX_VALUE, (long) base * (fuel.isSupercritical() ? 2 : 1));
    }

    @Nonnull
    @Override
    public CheckRecipeResult checkProcessing() {
        mParallelCount = 0;
        checkInternalMachine();
        if (internalMachineStack == null) {
            updateBoostDisplay();
            return SimpleCheckRecipeResult.ofFailure("no_machine");
        }

        long effectiveV = getMaxRecipeVoltage();
        mMaxRecipeVoltage = effectiveV;
        mBoostRemainingSeconds = getBoostRemainingSeconds();
        double rate = getSteamConsumptionRate();
        mSteamRate = rate;
        mSteamPerAmp = (long) (rate * effectiveV);
        if (fuelPaymentUncertain) return SimpleCheckRecipeResult.ofFailure("insufficient_steam");
        CheckRecipeResult result = CheckRecipeResultRegistry.NO_RECIPE;
        int rank = RebuiltMachineMaterials.materialRank(mMaterialTier);
        for (SteamFuel candidate : SteamFuel.PRIORITY) {
            if (candidate.speed() == 1 || !candidate.isAllowed(rank) || candidate.resolveFluid() == null) continue;
            checkingFuel = candidate;
            recipeInputsConsumed = false;
            try {
                CheckRecipeResult attempt = super.checkProcessing();
                if (attempt.wasSuccessful()) {
                    recipeFuel = candidate;
                    recipeEnergyBill = getActualEnergyUsage() * mMaxProgresstime;
                    recipeSteamBill = steamCostForEUt(recipeEnergyBill);
                    trancheSettledUntil = 0;
                    trancheCoolingVerified = false;
                    cachedMaxInputPower = getMaxInputPower();
                    mFuelParallelMultiplier = candidate.isSupercritical() ? 2 : 1;
                    mParallelCount = processingLogic.getCurrentParallels();
                    trySettleInitialTranche(candidate);
                    return attempt;
                }
                if (recipeInputsConsumed) return attempt;
                if (attempt != CheckRecipeResultRegistry.NO_RECIPE) result = attempt;
            } finally {
                checkingFuel = null;
            }
        }

        return result;
    }

    private double getEUtDiscount() {
        return switch (mMaterialTier) {
            case RebuiltMachineMaterials.TUNGSTEN_STEEL -> 0.29;
            case RebuiltMachineMaterials.TITANIUM -> 0.39;
            case RebuiltMachineMaterials.ALUMINIUM -> 0.53;
            case RebuiltMachineMaterials.STAINLESS_STEEL -> 0.47;
            default -> 0.6;
        };
    }

    private double getDurationModifier() {
        return 1 / switch (mMaterialTier) {
            case RebuiltMachineMaterials.TUNGSTEN_STEEL -> 3.2;
            case RebuiltMachineMaterials.TITANIUM -> 2.65;
            case RebuiltMachineMaterials.ALUMINIUM -> 2.2;
            case RebuiltMachineMaterials.STAINLESS_STEEL -> 2.35;
            default -> 2.0;
        };
    }

    @Override
    protected ProcessingLogic createProcessingLogic() {
        return new ProcessingLogic() {

            @Nonnull
            @Override
            protected CheckRecipeResult validateRecipe(@Nonnull GTRecipe recipe) {
                // ParallelHelper copies inputs with consumption disabled. Its calculator supplies the exact
                // discounted, rounded EU/t and actual input/output-limited parallels before any real input is spent.
                OverclockCalculator calculator = createOverclockCalculator(recipe);
                ParallelHelper preview = createParallelHelper(recipe).setConsumption(false)
                    .setOutputCalculation(false)
                    .setRecipeLocked(
                        recipeLockableMachine,
                        isRecipeLocked && recipeLockableMachine != null
                            && recipeLockableMachine.getSingleRecipeCheck() != null)
                    .setCalculator(calculator)
                    .build();
                if (!preview.getResult()
                    .wasSuccessful()) return preview.getResult();
                long calculatedEUt = calculator.getConsumption();
                if (calculatedEUt > Integer.MAX_VALUE) return CheckRecipeResultRegistry.POWER_OVERFLOW;
                int startingEfficiency = 10000 - (getIdealStatus() - getRepairStatus()) * 1000;
                long actualEUt = calculatedEUt * 10000L / Math.max(1000, startingEfficiency);
                if (checkingFuel != null) {
                    int duration = calculator.getDuration();
                    if (actualEUt > Long.MAX_VALUE / duration / getSteamConsumptionRate())
                        return CheckRecipeResultRegistry.POWER_OVERFLOW;
                    int work = Math.min(duration, fuelSpeed(checkingFuel));
                    if (actualEUt > getMaxInputPower() / work)
                        return CheckRecipeResultRegistry.insufficientPower(actualEUt * work);
                    long steamWork = steamCostForEUt(actualEUt) * work;
                    long needed = steamAccount.required(checkingFuel, steamWork, checkingFuel.billingDivisor());
                    long recipeSteam = 0;
                    FluidStack identity = new FluidStack(checkingFuel.resolveFluid(), 1);
                    if (recipe.mFluidInputs != null) for (FluidStack input : recipe.mFluidInputs) {
                        if (input != null && input.amount > 0 && input.isFluidEqual(identity))
                            recipeSteam += (long) input.amount * preview.getCurrentParallel();
                    }
                    if (recipeSteam > Integer.MAX_VALUE || !hasRecipeSteam(checkingFuel, needed + recipeSteam))
                        return SimpleCheckRecipeResult.ofFailure("insufficient_steam");
                    if (!SteamWorkBudget.hasCoolingRoom(steamAccount, checkingFuel, steamWork, mPressureCoolingHatches))
                        return SimpleCheckRecipeResult.ofFailure("gtsr.gui.kinetic_array.cooling_full");
                    return CheckRecipeResultRegistry.SUCCESSFUL;
                }
                long neededSteam = steamCostForEUt(actualEUt);
                if (neededSteam > 0 && !hasSufficientSuperheatedSteam(neededSteam)) {
                    return SimpleCheckRecipeResult.ofFailure("insufficient_steam");
                }
                // 冷却仓余量预检：有耐压蒸汽冷却仓时冷凝蒸汽全量进仓，余量不足则待机等空间。
                // 输入蒸汽不足优先（已在上方返回），输出空间不足其次。
                if (!hasCoolingSteamSpace(neededSteam)) {
                    return SimpleCheckRecipeResult.ofFailure("gtsr.gui.kinetic_array.cooling_full");
                }
                return CheckRecipeResultRegistry.SUCCESSFUL;
            }

            @Override
            @Nonnull
            protected OverclockCalculator createOverclockCalculator(@Nonnull GTRecipe recipe) {
                return OverclockCalculator.ofNoOverclock(recipe)
                    .setEUt(getMaxRecipeVoltage())
                    .setMaxTierSkips(0)
                    .setEUtDiscount(getEUtDiscount())
                    .setDurationModifier(getDurationModifier());
            }

            @Override
            @Nonnull
            protected ParallelHelper createParallelHelper(@Nonnull GTRecipe recipe) {
                ParallelHelper helper = super.createParallelHelper(recipe);
                if (checkingFuel == null) return helper.setAvailableEUt(getMaxInputPower());
                int work = Math.min(
                    fuelSpeed(checkingFuel),
                    Math.max(1, (int) Math.ceil(recipe.mDuration * getDurationModifier())));
                int efficiency = Math.max(1000, 10000 - (getIdealStatus() - getRepairStatus()) * 1000);
                long available = getMaxInputPower() / work;
                available = available / 10000 * efficiency + available % 10000 * efficiency / 10000;
                return helper.setAvailableEUt(available)
                    .setMaxParallel(fuelParallelLimit(getTrueParallel(), checkingFuel));
            }

            @Override
            @Nonnull
            protected CheckRecipeResult applyRecipe(@Nonnull GTRecipe recipe, @Nonnull ParallelHelper helper,
                @Nonnull OverclockCalculator calculator, @Nonnull CheckRecipeResult result) {
                recipeInputsConsumed = true;
                return super.applyRecipe(recipe, helper, calculator, result);
            }
        }.setMaxParallelSupplier(this::getTrueParallel)
            .setEuModifierSupplier(this::getEUtDiscount);
    }

    @Override
    protected void setProcessingLogicPower(ProcessingLogic logic) {
        logic.setAvailableVoltage(getMaxRecipeVoltage());
        logic.setAvailableAmperage(getMaxInputAmps());
        logic.setAmperageOC(false);
        logic.setMaxTierSkips(0);
    }

    @Override
    public int getMaxParallelRecipes() {
        return maxParallel;
    }

    @Override
    public RecipeMap<?> getRecipeMap() {
        return recipeMap;
    }

    @Override
    protected boolean canUseControllerSlotForRecipe() {
        return false;
    }

    @Override
    protected @Nonnull MTEMultiBlockBaseGui<?> getGui() {
        return new MTEKineticProcessingArrayGui(this);
    }

    @Deprecated
    @Override
    protected void drawTexts(DynamicPositionedColumn screenElements, SlotWidget inventorySlot) {
        super.drawTexts(screenElements, inventorySlot);

        screenElements.widget(new FakeSyncWidget.IntegerSyncer(() -> mMachineTier, val -> mMachineTier = val));
        screenElements.widget(new FakeSyncWidget.LongSyncer(() -> mMaxRecipeVoltage, val -> mMaxRecipeVoltage = val));
        screenElements
            .widget(new FakeSyncWidget.LongSyncer(() -> mBoostRemainingSeconds, val -> mBoostRemainingSeconds = val));
        screenElements.widget(new FakeSyncWidget.IntegerSyncer(() -> mCasingTier, val -> mCasingTier = val));
        screenElements.widget(new FakeSyncWidget.IntegerSyncer(() -> mMaterialTier, this::setMaterialTier));
        screenElements.widget(new FakeSyncWidget.DoubleSyncer(() -> mSteamRate, val -> mSteamRate = val));
        screenElements.widget(new FakeSyncWidget.LongSyncer(() -> mSteamPerAmp, val -> mSteamPerAmp = val));
        screenElements.widget(new FakeSyncWidget.LongSyncer(() -> mRealtimeSteamCost, val -> mRealtimeSteamCost = val));
        screenElements.widget(new FakeSyncWidget.IntegerSyncer(() -> maxParallel, val -> maxParallel = val));
        screenElements.widget(
            new FakeSyncWidget.IntegerSyncer(() -> mFuelParallelMultiplier, val -> mFuelParallelMultiplier = val));
        screenElements.widget(new FakeSyncWidget.IntegerSyncer(() -> mParallelCount, val -> mParallelCount = val));
        screenElements.widget(new FakeSyncWidget.StringSyncer(() -> mMachineName, val -> mMachineName = val));

        screenElements.widget(TextWidget.dynamicString(() -> {
            if (mMachineTier <= 0) {
                return EnumChatFormatting.GOLD
                    + StatCollector.translateToLocal("gtsr.gui.kinetic_array.max_recipe_voltage")
                    + EnumChatFormatting.RED
                    + "NULL";
            }
            int voltageTier = GTUtility.getTier(mMaxRecipeVoltage);
            return EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.kinetic_array.max_recipe_voltage")
                + EnumChatFormatting.YELLOW
                + NumberFormatUtil.formatNumber(mMaxRecipeVoltage)
                + " EU/t ("
                + (voltageTier >= 0 && voltageTier < GTValues.VN.length ? GTValues.VN[voltageTier] : "?")
                + ")";
        })
            .setTextAlignment(Alignment.CenterLeft)
            .setDefaultColor(COLOR_TEXT_WHITE.get())
            .setEnabled(w -> mMachine));

        screenElements.widget(TextWidget.dynamicString(() -> {
            if (mBoostRemainingSeconds > 0) {
                return EnumChatFormatting.GOLD + StatCollector
                    .translateToLocalFormatted("gtsr.gui.kinetic_array.boost_mode_remaining", mBoostRemainingSeconds);
            }
            return EnumChatFormatting.GRAY
                + StatCollector.translateToLocal("gtsr.gui.kinetic_array.boost_mode_disabled");
        })
            .setTextAlignment(Alignment.CenterLeft)
            .setDefaultColor(COLOR_TEXT_WHITE.get())
            .setEnabled(w -> mMachine));

        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.kinetic_array.steam_rate")
                        + EnumChatFormatting.AQUA
                        + String.format("%.2f", mSteamRate))
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));

        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.GOLD
                        + StatCollector.translateToLocal("gtsr.gui.kinetic_array.steam_per_amp")
                        + EnumChatFormatting.YELLOW
                        + NumberFormatUtil.formatNumber(mSteamPerAmp)
                        + " L/t")
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));

        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.kinetic_array.hp_steam")
                        + EnumChatFormatting.RED
                        + NumberFormatUtil.formatNumber(mRealtimeSteamCost)
                        + " L/t")
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));

        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.kinetic_array.parallel")
                        + EnumChatFormatting.LIGHT_PURPLE
                        + mParallelCount
                        + EnumChatFormatting.GRAY
                        + "/"
                        + EnumChatFormatting.YELLOW
                        + maxParallel
                        + (mFuelParallelMultiplier > 1 ? " ×" + mFuelParallelMultiplier : ""))
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));
    }

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        aNBT.setInteger("mCasingTier", mCasingTier);
        aNBT.setInteger("mMaterialTier", mMaterialTier);
        aNBT.setInteger("mSyncedCasingTier", mSyncedCasingTier);
        aNBT.setInteger("mMachineTier", mMachineTier);
        aNBT.setLong("boostModeUntil", boostModeUntil);
        aNBT.setInteger("maxParallel", maxParallel);
        aNBT.setInteger("mStackSize", mStackSize);
        aNBT.setDouble("mSteamRate", mSteamRate);
        aNBT.setLong("mSteamPerAmp", mSteamPerAmp);
        aNBT.setLong("mRealtimeSteamCost", mRealtimeSteamCost);
        aNBT.setInteger("mParallelCount", mParallelCount);
        if (recipeFuel != null) aNBT.setString("KineticRecipeFuel", recipeFuel.name());
        aNBT.setLong("KineticRecipeEnergyBill", recipeEnergyBill);
        aNBT.setLong("KineticRecipeSteamBill", recipeSteamBill);
        aNBT.setLong("KineticPaidEnergy", paidEnergy);
        aNBT.setBoolean("KineticFuelPaymentUncertain", fuelPaymentUncertain);
        aNBT.setTag("KineticSteamAccount", steamAccount.save());
        if (mMachineName != null && !mMachineName.isEmpty()) {
            aNBT.setString("mMachineName", mMachineName);
        }
        if (internalMachineStack != null) {
            NBTTagCompound stackNBT = new NBTTagCompound();
            internalMachineStack.writeToNBT(stackNBT);
            aNBT.setTag("internalMachineStack", stackNBT);
        }
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        mCasingTier = aNBT.getInteger("mCasingTier");
        setMaterialTier(aNBT.hasKey("mMaterialTier") ? aNBT.getInteger("mMaterialTier") : -1);
        mTextureMaterialTier = -1;
        mSyncedCasingTier = aNBT.getInteger("mSyncedCasingTier");
        mMachineTier = aNBT.getInteger("mMachineTier");
        boostModeUntil = aNBT.getLong("boostModeUntil");
        maxParallel = aNBT.getInteger("maxParallel");
        mStackSize = aNBT.getInteger("mStackSize");
        mSteamRate = aNBT.getDouble("mSteamRate");
        mSteamPerAmp = aNBT.getLong("mSteamPerAmp");
        mRealtimeSteamCost = aNBT.getLong("mRealtimeSteamCost");
        mParallelCount = aNBT.getInteger("mParallelCount");
        recipeFuel = SteamFuel.load(aNBT.getString("KineticRecipeFuel"));
        mFuelParallelMultiplier = recipeFuel != null && recipeFuel.isSupercritical() ? 2 : 1;
        recipeEnergyBill = Math.max(0, aNBT.getLong("KineticRecipeEnergyBill"));
        recipeSteamBill = Math.max(0, aNBT.getLong("KineticRecipeSteamBill"));
        paidEnergy = Math.max(0, aNBT.getLong("KineticPaidEnergy"));
        fuelPaymentUncertain = aNBT.getBoolean("KineticFuelPaymentUncertain");
        steamAccount.load(aNBT.getCompoundTag("KineticSteamAccount"));
        mMachineName = aNBT.getString("mMachineName");
        if (aNBT.hasKey("internalMachineStack")) {
            internalMachineStack = ItemStack.loadItemStackFromNBT(aNBT.getCompoundTag("internalMachineStack"));
        }
    }

    @Override
    public boolean addToMachineList(IGregTechTileEntity tTileEntity, int aBaseCasingIndex) {
        return addInputToMachineList(tTileEntity, aBaseCasingIndex)
            || addOutputToMachineList(tTileEntity, aBaseCasingIndex)
            || addEnergyInputToMachineList(tTileEntity, aBaseCasingIndex)
            || addExoticEnergyInputToMachineList(tTileEntity, aBaseCasingIndex)
            || addPressureSteamToMachineList(tTileEntity, aBaseCasingIndex)
            || addPressureCoolingToMachineList(tTileEntity, aBaseCasingIndex);
    }

    private void updateAllHatchTextures() {
        int textureIndex = getCasingTextureIndex();
        for (MTEHatchPressureSteamInput hatch : mPressureSteamInputs) {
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
        for (var inputBus : GTUtility.validMTEList(mInputBusses)) {
            inputBus.updateTexture(textureIndex);
        }
        // Crafting Input Bus/Buffer/Proxy (ME) 等 DualInputHatch 仓室：GT5U 父类 addInputBusToMachineList
        // 在结构检测时将它们重定向到 mDualInputHatches（supportsCraftingMEBuffer 默认 true），纹理被设为
        // 与其它真实仓口共用本次成型材料的机身纹理；内部电压柜不改变仓口外观。
        // 注意：IDualInputHatch 是接口（extends IMetaTileEntity），不满足 GTUtility.validMTEList 的
        // <E extends MetaTileEntity> 泛型约束，故用普通遍历 + null 检查；接口已声明 updateTexture(int)。
        for (IDualInputHatch dualHatch : mDualInputHatches) {
            if (dualHatch != null) {
                dualHatch.updateTexture(textureIndex);
            }
        }
        for (var outputBus : GTUtility.validMTEList(mOutputBusses)) {
            outputBus.updateTexture(textureIndex);
        }
        for (var energyHatch : GTUtility.validMTEList(getExoticAndNormalEnergyHatchList())) {
            energyHatch.updateTexture(textureIndex);
        }
        PipelessSteamSupport.updateTextures(this, getCasingTextureIndex());
    }

    @Override
    public void clearHatches() {
        super.clearHatches();
        mExoticEnergyHatches.clear();
    }

    @Override
    public long getMaxInputVoltage() {
        return ExoticEnergyInputHelper.getMaxInputVoltageMulti(getExoticAndNormalEnergyHatchList());
    }

    @Override
    public long getAverageInputVoltage() {
        return ExoticEnergyInputHelper.getAverageInputVoltageMulti(getExoticAndNormalEnergyHatchList());
    }

    @Override
    public long getMaxInputAmps() {
        return ExoticEnergyInputHelper.getMaxWorkingInputAmpsMulti(getExoticAndNormalEnergyHatchList());
    }

    @Override
    public long getMaxInputPower() {
        return ExoticEnergyInputHelper.getTotalEuMulti(getExoticAndNormalEnergyHatchList());
    }

    @Override
    public long getMaxInputEu() {
        return getMaxInputPower();
    }

    @Override
    public boolean drainEnergyInput(long eu) {
        return eu <= 0 || ExoticEnergyInputHelper.drainEnergy(eu, getExoticAndNormalEnergyHatchList());
    }

    private int getCasingTextureIndex() {
        int materialRank = RebuiltMachineMaterials.materialRank(mTextureMaterialTier);
        if (materialRank >= 2) {
            var casing = SHELL_CHOICES.get(materialRank - 2);
            return GTUtility.getCasingTextureIndex(casing.getLeft(), casing.getRight());
        }
        return SOLID_STEEL_CASING_INDEX;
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

    // 覆写父类默认 false，启用 GUI "溢出销毁"按钮。VOID_NONE（默认，不销毁）：
    // 输出放不下时机器待机等待空间，不销毁产物；其余销毁模式由标准输出逻辑处理。
    @Override
    public boolean supportsVoidProtection() {
        return true;
    }

    @Override
    public void onValueUpdate(byte aValue) {
        int voltageTier = aValue & 0x0F;
        mSyncedCasingTier = voltageTier >= 1 && voltageTier <= 12 ? voltageTier : -1;
        mCasingTier = mSyncedCasingTier;
        int materialTier = (aValue >>> 4) & 0x07;
        mTextureMaterialTier = RebuiltMachineMaterials.materialRank(materialTier) != 0 ? materialTier : -1;
        setMaterialTier(mTextureMaterialTier);
    }

    @Override
    public byte getUpdateData() {
        int voltageTier = mCasingTier >= 1 && mCasingTier <= 12 ? mCasingTier : 0;
        int materialTier = RebuiltMachineMaterials.materialRank(mTextureMaterialTier) != 0 ? mTextureMaterialTier : 0;
        // GT reserves the top bit; voltage uses four bits and the stable material code uses three.
        return (byte) (voltageTier | materialTier << 4);
    }

    @Override
    public boolean shouldDisplayCheckRecipeResult() {
        return false;
    }

    @Override
    public boolean supportsPowerPanel() {
        return true;
    }

    @Override
    public String[] getStructureDescription(ItemStack stackSize) {
        return new String[] { StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.structure_size"),
            StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.structure_casings"),
            StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.structure_glass"),
            StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.structure_io"),
            StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.structure_pressure"),
            StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.structure_required"),
            StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.structure_material"),
            StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.structure_channels") };
    }

    @Override
    public int getMaxEfficiency(ItemStack aStack) {
        return 10000;
    }

    @Override
    public String[] getInfoData() {
        if (!mMachine) {
            return new String[] {
                EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.type"),
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building") };
        }
        int voltageTier = GTUtility.getTier(mMaxRecipeVoltage);
        return new String[] {
            EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.type"),
            EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.kinetic_array.max_recipe_voltage")
                + EnumChatFormatting.YELLOW
                + NumberFormatUtil.formatNumber(mMaxRecipeVoltage)
                + " EU/t ("
                + (voltageTier >= 0 && voltageTier < GTValues.VN.length ? GTValues.VN[voltageTier] : "?")
                + ")",
            mBoostRemainingSeconds > 0
                ? EnumChatFormatting.GOLD + StatCollector
                    .translateToLocalFormatted("gtsr.gui.kinetic_array.boost_mode_remaining", mBoostRemainingSeconds)
                : EnumChatFormatting.GRAY
                    + StatCollector.translateToLocal("gtsr.gui.kinetic_array.boost_mode_disabled"),
            EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.kinetic_array.steam_rate")
                + EnumChatFormatting.AQUA
                + String.format("%.2f", mSteamRate),
            EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.kinetic_array.steam_per_amp")
                + EnumChatFormatting.YELLOW
                + NumberFormatUtil.formatNumber(mSteamPerAmp)
                + " L/t",
            EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.kinetic_array.hp_steam")
                + EnumChatFormatting.RED
                + NumberFormatUtil.formatNumber(mRealtimeSteamCost)
                + " L/t",
            EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.kinetic_array.parallel")
                + EnumChatFormatting.LIGHT_PURPLE
                + mParallelCount };
    }

    public int getTierRecipes() {
        return mMachineTier;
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
        tt.addMachineType(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.type"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.desc"))
            .addSeparator()
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.parallel_formula"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.desc2"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.desc2_2"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.hint_pipe"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.hint_gear"))
            .addSeparator()
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.desc3"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.desc3_2"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.desc2_3"))
            .addInfo(GTSRUtils.getAddedByLine());
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.KINETIC_PROCESSING_ARRAY)) {
            tt.beginStructureBlock(8, 9, 9, true)
                .addController(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.ctrl"))
                .addEnergyHatch(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.energy"), 1)
                .addInputHatch(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.steam_input"), 1)
                .addInputBus(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.input"), 1)
                .addOutputBus(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.output"), 1)
                .addOutputHatch(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.output_hatch"), 1)
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.structure_casings"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.structure_glass"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.structure_material"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.kinetic_array.structure_required"))
                .addSubChannelUsage(GTStructureChannels.TIER_CASING)
                .addSubChannelUsage(GTSRStructureChannels.MATERIAL)
                .addSubChannelUsage(GTSRStructureChannels.GLASS)
                .addStructureHint("gtsr.structurelib.channel.material.usage");
        }
        return tt.toolTipFinisher();
    }

    @Override
    public MachineVisualState visualState() {
        return machineVisualState;
    }

    @Override
    public MachineVisualDefinition visualDefinition() {
        return MachineVisualDefinition.get("kinetic_processing_array");
    }

    @Override
    public boolean needsClientTick() {
        return true;
    }

    @Override
    protected void incrementProgressTime() {
        if (recipeFuel == null) super.incrementProgressTime();
        else mProgresstime += workDone;
        machineVisualState.advanced(getBaseMetaTileEntity().getTimer());
    }

    @Override
    protected void outputAfterRecipe() {
        super.outputAfterRecipe();
        drainRecipeCooling();
        recipeFuel = null;
        mFuelParallelMultiplier = 1;
        recipeEnergyBill = 0;
        recipeSteamBill = 0;
        paidEnergy = 0;
        trancheSettledUntil = 0;
        trancheCoolingVerified = false;
        markDirty();
        dirtyPending = false;
    }

    /**
     * Built-in cleanroom provider for the Kinetic Processing Array. Allows recipes requiring cleanroom to run.
     */
    private static class KineticCleanroom implements ICleanroom {

        static final KineticCleanroom INSTANCE = new KineticCleanroom();

        private KineticCleanroom() {}

        @Override
        public int getCleanness() {
            return 10000;
        }

        @Override
        public boolean isValidCleanroom() {
            return true;
        }

        @Override
        public void pollute() {}
    }
}
