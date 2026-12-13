// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.IStructureWalker.ignoreBlockUnloaded;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.onElementPass;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.PressureSteamInputHatch;
import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.SteamCoolingHatch;
import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.SteamOutputBus;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.minimumCasings;
import static gregtech.api.enums.HatchElement.OutputHatch;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;
import com.gtnewhorizon.structurelib.alignment.IAlignmentLimits;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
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
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressBar;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.machine.base.IHubArray;
import com.miaokatze.gtsr.common.machine.base.MTERemoteWorkerNode;
import com.miaokatze.gtsr.common.machine.base.MTESteamCoolingHatch;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.ReviewedStructure;
import com.miaokatze.gtsr.common.structure.ReviewedStructure.Offsets;
import com.miaokatze.gtsr.common.terminal.TerminalNet;
import com.miaokatze.gtsr.common.terminal.TerminalUiType;
import com.miaokatze.gtsr.common.util.GTSROutputBusCompat;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.common.util.HubBindingUtil;
import com.miaokatze.gtsr.common.util.HubTeleportUtil;
import com.miaokatze.gtsr.common.workeffects.FireboxEffects;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IIconContainer;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTUtility;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.common.blocks.ItemMachines;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchSteamBusOutput;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

@IMetaTileEntity.SkipGenerateDescription
public class MTESingularityDrillingHub extends MTESteamMultiBlockBase<MTESingularityDrillingHub>
    implements ISurvivalConstructable, IHubArray, FireboxEffects.Host {

    // Only retained mechanical casings on hatch-replaceable positions count toward this minimum.
    private static final int REPLACEABLE_CASING_POSITIONS = 381;
    private static final int MIN_MECHANICAL_CASINGS = minimumCasings(REPLACEABLE_CASING_POSITIONS);
    private int mMechanicalCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int HORIZONTAL_OFF_SET = 9;
    private static final int VERTICAL_OFF_SET = 10;
    private static final int DEPTH_OFF_SET = 0;

    private static final int BASE_STEAM_PER_SECOND = CostCache.BASE_STEAM_PER_SECOND;

    /**
     * Pure cache-gate and cost helper for {@link #onPostTick}. Refreshes cached steam cost and
     * superheated status only on 20-tick boundaries or when invalidated by structure/NBT/node mutations.
     */
    public static final class CostCache {

        public static final int REFRESH_INTERVAL_TICKS = 20;
        public static final int LIVE_WORKER_REVALIDATE_INTERVAL = 100;
        public static final int MISS_WORKER_RETRY_INTERVAL = 20;
        public static final int BASE_STEAM_PER_SECOND = 8_000;
        private static final int[] DRILL_NODE_STEAM_COST = { 2_000, 6_000, 12_000, 20_000 };
        private static final int[] MINER_NODE_STEAM_COST = { 5_000, 10_000, 20_000, 80_000, 240_000 };

        private boolean dirty = true;
        private int cachedSteamCost = BASE_STEAM_PER_SECOND;
        private boolean cachedSuperheated = false;

        public static boolean shouldSyncFirebox(boolean synced, boolean lastWorking, boolean currentWorking) {
            return !synced || lastWorking != currentWorking;
        }

        public static boolean shouldReuseCachedWorker(boolean hasCached, long lastLookupTick, long nextLookupTick,
            long nowTick) {
            return hasCached && (lastLookupTick == nowTick || nowTick < nextLookupTick);
        }

        public static long nextWorkerLookupTick(long nowTick, boolean hit) {
            return nowTick + (hit ? LIVE_WORKER_REVALIDATE_INTERVAL : MISS_WORKER_RETRY_INTERVAL);
        }

        public static int nodeSteamCost(boolean isMiner, int tier) {
            int clampedTier = Math.max(0, tier);
            if (isMiner) {
                return MINER_NODE_STEAM_COST[Math.min(clampedTier, MINER_NODE_STEAM_COST.length - 1)];
            }
            return DRILL_NODE_STEAM_COST[Math.min(clampedTier, DRILL_NODE_STEAM_COST.length - 1)];
        }

        public static int nodeSteamContribution(boolean isActive, boolean workerPresent, boolean working,
            boolean isMiner, int tier) {
            if (!isActive || !workerPresent || !working) return 0;
            return nodeSteamCost(isMiner, tier);
        }

        public boolean shouldRefresh(long aTick) {
            return dirty || (aTick % REFRESH_INTERVAL_TICKS == 0L);
        }

        public void markDirty() {
            dirty = true;
        }

        public boolean isDirty() {
            return dirty;
        }

        public void update(int steamCost, boolean superheated) {
            this.cachedSteamCost = steamCost;
            this.cachedSuperheated = superheated;
            this.dirty = false;
        }

        public int steamCost() {
            return cachedSteamCost;
        }

        public boolean isSuperheated() {
            return cachedSuperheated;
        }
    }

    private static IStructureDefinition<MTESingularityDrillingHub> STRUCTURE_DEFINITION = null;
    private static ReviewedStructure<MTESingularityDrillingHub> REVIEWED_DEFINITION;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);
    private List<ChunkCoordIntPair> chunkLoadingFootprint;
    private ExtendedFacing chunkLoadingFacing;
    private int chunkLoadingX, chunkLoadingY, chunkLoadingZ;

    /** Canonical structure cells, including unloaded chunks; no block reads or world mutation. */
    public List<ChunkCoordIntPair> getChunkLoadingFootprint() {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        if (base == null) return Collections.emptyList();
        ExtendedFacing facing = getExtendedFacing();
        int x = base.getXCoord(), y = base.getYCoord(), z = base.getZCoord();
        if (chunkLoadingFootprint == null || chunkLoadingFacing != facing
            || chunkLoadingX != x
            || chunkLoadingY != y
            || chunkLoadingZ != z) {
            LinkedHashSet<ChunkCoordIntPair> chunks = new LinkedHashSet<>();
            chunks.add(new ChunkCoordIntPair(x >> 4, z >> 4));
            Offsets offsets = mainOffsets();
            getStructureDefinition().iterate(
                STRUCTURE_PIECE_MAIN,
                base.getWorld(),
                facing,
                x,
                y,
                z,
                offsets.a(),
                offsets.b(),
                offsets.c(),
                ignoreBlockUnloaded((element, world, cellX, cellY, cellZ, a, b, c) -> {
                    chunks.add(new ChunkCoordIntPair(cellX >> 4, cellZ >> 4));
                    return true;
                }));
            chunkLoadingFootprint = Collections.unmodifiableList(new ArrayList<>(chunks));
            chunkLoadingFacing = facing;
            chunkLoadingX = x;
            chunkLoadingY = y;
            chunkLoadingZ = z;
        }
        return chunkLoadingFootprint;
    }

    private static class BoundDrillNode {

        final int x, y, z;
        final int dimensionId;
        final boolean isMiner;
        boolean isActive;
        transient MTERemoteWorkerNode cachedWorker;
        transient long lastLookupTick;
        transient long nextLookupTick;
        transient boolean lastLookupLoaded;

        BoundDrillNode(int x, int y, int z, int dim, boolean isMiner) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.dimensionId = dim;
            this.isMiner = isMiner;
            this.isActive = true;
        }
    }

    private final ArrayList<BoundDrillNode> mBoundNodes = new ArrayList<>();
    private final CostCache mCostCache = new CostCache();
    private int mCasingCount = 0;
    public int mBoundNodeCount = 0;
    public int mSteamCost = 0;
    public boolean mIsSuperheated = false;
    public boolean mIsActivelyRunning = false;
    private boolean mLastFireboxWorking = false;
    private boolean mFireboxWorkingSynced = false;

    // v1.10.61：voidingMode 保护模式下的输出余量缓冲（机器内部暂存，onPostTick 每 tick 重试推送直至清空）
    private ArrayList<ItemStack> gtsr$pendingItemOutputs = null;
    // v1.10.61：F 修复——蒸汽不足标记（depleteInput 失败时置位，仅修正显示状态，不停机）
    private boolean mSteamInsufficient = false;
    private static Fluid sSuperheatedSteamFluid;

    private static FluidStack createSuperheatedSteamStack(int amount) {
        if (sSuperheatedSteamFluid == null) {
            sSuperheatedSteamFluid = FluidRegistry.getFluid("ic2superheatedsteam");
        }
        return sSuperheatedSteamFluid == null ? null : new FluidStack(sSuperheatedSteamFluid, amount);
    }

    private static IIconContainer OVERLAY_OFF;
    private static IIconContainer OVERLAY_ON;

    public MTESingularityDrillingHub(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
    }

    public MTESingularityDrillingHub(String aName) {
        super(aName);
    }

    /**
     * GTSR 进度词条收集钩子（mixin 惰性触发一次）：注册顺序 = GUI 终端显示顺序（绑定节点 → 蒸汽消耗）。
     * 不加 @Override：编译期 GT++ jar 无此方法，运行时由 mixin 注入后多态生效。
     */
    protected void gtsr$collectProgressEntries(GTSRProgressBar bar) {
        bar.registerEntry(
            GTSRProgressEntry.of(
                "bound_nodes",
                "gtsr.gui.singularity_hub.bound_nodes",
                "%.0f",
                EnumChatFormatting.GOLD,
                () -> mBoundNodeCount));
        bar.registerEntry(
            GTSRProgressEntry.of(
                "steam_input",
                "gtsr.tooltip.shared.steam_cost",
                "%,.0f L/s",
                EnumChatFormatting.RED,
                () -> mSteamCost));
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(IIconRegister aBlockIconRegister) {
        OVERLAY_OFF = Textures.BlockIcons.custom("gtsr:MTESingularityDrillingHub_OFF");
        OVERLAY_ON = Textures.BlockIcons.custom("gtsr:MTESingularityDrillingHub_ON");
        super.registerIcons(aBlockIconRegister);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTESingularityDrillingHub(mName);
    }

    @Override
    public String getMachineType() {
        return "奇点钻探枢纽";
    }

    @Override
    public boolean isHighPressure() {
        return true;
    }

    protected int getCasingTextureID() {
        return GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings2, 0);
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
    public void onValueUpdate(byte aValue) {}

    @Override
    public byte getUpdateData() {
        return 0;
    }

    @Override
    public IStructureDefinition<MTESingularityDrillingHub> getStructureDefinition() {
        if (STRUCTURE_DEFINITION == null) {
            final int casingIndex = getCasingTextureID();

            STRUCTURE_DEFINITION = StructureDefinition.<MTESingularityDrillingHub>builder()
                .addShape(
                    STRUCTURE_PIECE_MAIN,
                    transpose(
                        new String[][] {
                            { "            ", "            ", "            ", "            ", "            ",
                                "            ", "            ", "  BBB   BBB ", " B   B B   B", " B   B B   B",
                                " B   B B   B", "  BBB   BBB " },
                            { "            ", "            ", "            ", "            ", "            ",
                                "            ", "            ", "  BBB   BBB ", " BGGGB BGGGB", " BGGGB BGGGB",
                                " BGGGB BGGGB", "  BBB   BBB " },
                            { "            ", "            ", "            ", "            ", "            ",
                                "            ", "            ", "  BBB   BBB ", " B   B B   B", " B   B B   B",
                                " B   B B   B", "  BBB   BBB " },
                            { "            ", "         F  ", "        FCF ", "         F  ", "            ",
                                "            ", "            ", "  BBB   BBB ", " B   B B   B", " B   B B   B",
                                " B   B B   B", "  BBB   BBB " },
                            { "         F  ", "        BCB ", "       FC CF", "        BCB ", "         F  ",
                                "            ", "            ", " GBBBG GBBBG", " B   B B   B", " B   B B   B",
                                " B   B B   B", " GBBBG GBBBG" },
                            { "       GBBBG", "       B C B", "       BC CB", "       B C B", "       GBBBG",
                                "            ", "            ", " GBBBG GBBBG", " B   B B   B", " B   B B   B",
                                " B   B B   B", " GBBBG GBBBG" },
                            { "       GFFFG", "       F C F", "       FC CF", "       F C F", "       GFCFG",
                                "         C  ", "         C  ", " GBBBG GBCBG", " B   B B   B", " B   CCC   B",
                                " B   B B   B", " GBBBG GBBBG" },
                            { "       GFFFG", "       F C F", " FFFFFFFC CF", "       F C F", "       GFCFG",
                                "         C  ", "         C  ", " GBBBG GBCBG", " B   B B   B", " B   CCC   B",
                                " B   B B   B", " GBBBG GBBBG" },
                            { "       GFFFG", "GBBBBBBF C F", "DCCCCCCCC CF", "GEEEEEEF C F", "       GFCFG",
                                "         C  ", "         C  ", " GBBBG GBCBG", " B   B B   B", " B   CCC   B",
                                " B   B B   B", " GBBBG GBBBG" },
                            { "       GFFFG", "GBBBBBBF C F", "DCCCCCCCC CF", "GEEEEEEF C F", "       GFCFG",
                                "         C  ", "         C  ", " GBBBG GBCBG", " B   B B   B", " B   CCC   B",
                                " B   B B   B", " GBBBG GBBBG" },
                            { "       GF~FG", "GBBBBBBFEEEF", "DDDDDDDFEEEF", "GEEEEEEFEEEF", "       GFBFG",
                                "         G  ", "         G  ", " GBBBG GBBBG", " BEEEB BEEEB", " BEEEBGBEEEB",
                                " BEEEB BEEEB", " GBBBG GBBBG" },
                            { " BBBBBBGBBBG", "GBBBBBBBBBBB", "BBBBBBBBBBBB", "GBBBBBBBBBBB", " BBBBBBGBBBG",
                                "         G  ", "         G  ", " GBBBG GBBBG", " BBBBB BBBBB", " BBBBBGBBBBB",
                                " BBBBB BBBBB", " GBBBG GBBBG" } }))
                .addElement('~', onElementPass(x -> {}, ofBlock(GregTechAPI.sBlockCasings2, 0)))
                .addElement(
                    'B',
                    ofChain(
                        buildHatchAdder(MTESingularityDrillingHub.class).atLeast(PressureSteamInputHatch)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .shouldReject(t -> !t.mSteamInputFluids.isEmpty() && !t.mInputHatches.isEmpty())
                            .build(),
                        buildHatchAdder(MTESingularityDrillingHub.class).atLeast(SteamOutputBus)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTESingularityDrillingHub.class).atLeast(OutputHatch)
                            .hatchItemFilterAnd(
                                t -> stack -> !(ItemMachines.getMetaTileEntity(stack) instanceof MTESteamCoolingHatch))
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTESingularityDrillingHub.class).atLeast(SteamCoolingHatch)
                            .casingIndex(casingIndex)
                            .hint(2)
                            .build(),
                        onElementPass(
                            t -> t.mMechanicalCasingCount++,
                            onElementPass(
                                MTESingularityDrillingHub::onCasingAdded,
                                ofBlock(GregTechAPI.sBlockCasings2, 0)))))
                .addElement('C', ofBlock(GregTechAPI.sBlockCasings2, 13))
                .addElement('D', ofBlock(GregTechAPI.sBlockCasings2, 3))
                .addElement('E', FireboxEffects.element(ofBlock(GregTechAPI.sBlockCasings3, 14)))
                .addElement(
                    'F',
                    // 防爆玻璃：三版共用 GregTechAPI.sBlockGlass1 meta10，现有门面直接读取
                    ofBlock(GTVersionCompat.getReinforcedGlassBlock(), GTVersionCompat.getReinforcedGlassMeta()))
                .addElement('G', ofBlock(GregTechAPI.sBlockFrames, Materials.Steel.mMetaItemSubID))
                .build();
        }
        if (!ControllerRevision.isNew(mName)) return STRUCTURE_DEFINITION;
        if (REVIEWED_DEFINITION == null) {
            REVIEWED_DEFINITION = ReviewedStructure
                .create(ControllerRevision.SINGULARITY_DRILLING_HUB.designId(), STRUCTURE_DEFINITION);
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
        mCasingCount = 0;
        mCostCache.markDirty();
        mFireboxWorkingSynced = false;

        Offsets offsets = mainOffsets();
        if (!checkPiece(STRUCTURE_PIECE_MAIN, offsets.a(), offsets.b(), offsets.c(), errors)) {
            return;
        }
        int requiredCasings = minimumCasings(getStructureDefinition(), STRUCTURE_PIECE_MAIN, MIN_MECHANICAL_CASINGS);
        if (mMechanicalCasingCount < requiredCasings) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        if ((this.mSteamInputFluids.isEmpty() && PipelessSteamSupport.count(this) == 0) && this.mInputHatches.isEmpty()
            && !GTSRHatchFluidAccess.hasWorkingFluidDualInput(mDualInputHatches)) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }
        if (this.mOutputBusses.isEmpty() && this.mSteamOutputs.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }
        if (this.mOutputHatches.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        updateAllHatchTextures();
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        // Hub doesn't use the recipe system for steam consumption.
        // Steam consumption and active state are handled entirely in onPostTick().
        // Returning NO_RECIPE prevents the recipe system from interfering.
        return CheckRecipeResultRegistry.NO_RECIPE;
    }

    /**
     * Override to prevent MTESteamMultiBlockBaseMixin's superheated steam 4x speed boost.
     * The drilling hub requires superheated steam but does NOT get speed boost from it.
     * Steam consumption is handled entirely by onPostTick(), so onRunningTick
     * only needs to push cooling products.
     */
    @Override
    public boolean onRunningTick(ItemStack aStack) {
        // Steam is consumed in onPostTick() via depleteInput().
        // No 4x speed boost, no additional steam consumption here.
        // Just push cooling products (handled by the mixin's gtsr$pushCoolingProducts).
        return true;
    }

    @Override
    public boolean needsClientTick() {
        return ControllerRevision.isNew(mName) || super.needsClientTick();
    }

    @Override
    protected void runMachine(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        // Hub does not use the GT recipe system; steam consumption and active state are handled in onPostTick().
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        if (aBaseMetaTileEntity.isClientSide() && ControllerRevision.isNew(mName)) {
            com.miaokatze.gtsr.main.GTSteamReborn.proxy
                .emitReviewedExhaust(this, getExtendedFacing(), aTick, aBaseMetaTileEntity.isActive());
        }
        if (!aBaseMetaTileEntity.isServerSide() || !mMachine) {
            super.onPostTick(aBaseMetaTileEntity, aTick);
            if (aBaseMetaTileEntity.isServerSide()
                && CostCache.shouldSyncFirebox(mFireboxWorkingSynced, mLastFireboxWorking, false)) {
                mLastFireboxWorking = false;
                mFireboxWorkingSynced = true;
                FireboxEffects.setWorking(aBaseMetaTileEntity, false);
            }
            return;
        }

        mBoundNodeCount = mBoundNodes.size();
        if (mCostCache.shouldRefresh(aTick)) {
            int computedCost = CostCache.BASE_STEAM_PER_SECOND;
            for (int i = 0, n = mBoundNodes.size(); i < n; i++) {
                BoundDrillNode node = mBoundNodes.get(i);
                if (!node.isActive) continue;
                MTERemoteWorkerNode worker = resolveWorkerNode(node, false);
                if (worker == null) continue;
                computedCost += CostCache
                    .nodeSteamContribution(true, true, worker.isActivelyWorking(), node.isMiner, worker.getDrillTier());
            }
            mCostCache.update(computedCost, hasSuperheatedSteamInHatch());
        }
        int totalCost = mCostCache.steamCost();
        mSteamCost = totalCost;
        mIsSuperheated = mCostCache.isSuperheated();

        // The hub power switch controls the hub itself. Superheated steam maintains the hub,
        // while working bound nodes only add their tier-dependent cost.
        boolean shouldBeActive = mMachine && aBaseMetaTileEntity.isAllowedToWork() && mIsSuperheated;

        // Consume steam directly in onPostTick, independent of the recipe system.
        if (shouldBeActive && aTick % 20 == 0) {
            FluidStack steamStack = createSuperheatedSteamStack(totalCost);
            if (steamStack != null && depleteInput(steamStack)) {
                // v1.9.40 修复：onRunningTick 覆写不调 super，mixin 的冷却注入不触发，
                // 此处手动推送冷却产物（过热蒸汽 → 压力冷却仓转为普通蒸汽 1:1）。
                // 无压力冷却仓时产物按"冷却仅输出到冷却仓"原则静默丢弃（与 mixin 行为一致）。
                SteamCoolingSupport.pushCoolingProducts((ICoolingHatchHolder) this, totalCost, true);
                mEfficiencyIncrease = 10000;
                mSteamInsufficient = false;
            } else {
                // v1.10.61（F 修复）：蒸汽不足时仅修正显示状态而非停机——与聚合器 no_steam 空转设计一致
                // （结构允许无蒸汽空转、节点照常工作，产出走 voidingMode 保护缓冲），
                // 故不调 stopMachine(POWER_LOSS)，仅让机器显示待机直到蒸汽重新满足消耗量。
                mSteamInsufficient = true;
            }
        }

        // 每 tick 尝试清空本枢纽托管的物品保护余量，成功推入才移除。
        if (gtsr$pendingItemOutputs != null) {
            gtsr$drainPendingOutputs();
        }

        super.onPostTick(aBaseMetaTileEntity, aTick);

        // Active state is managed directly by the hub (runMachine is a no-op so super.onPostTick no longer
        // flips setActive(false) every tick).
        boolean active = shouldBeActive && !mSteamInsufficient;
        if (aBaseMetaTileEntity.isActive() != active) {
            aBaseMetaTileEntity.setActive(active);
        }
        mIsActivelyRunning = active;
        boolean fireboxWorking = mMachine && mIsActivelyRunning;
        if (CostCache.shouldSyncFirebox(mFireboxWorkingSynced, mLastFireboxWorking, fireboxWorking)) {
            mLastFireboxWorking = fireboxWorking;
            mFireboxWorkingSynced = true;
            FireboxEffects.setWorking(aBaseMetaTileEntity, fireboxWorking);
        }

        if (aTick % 20 == 0 && !mBoundNodes.isEmpty()) {
            transferWithBoundNodes();
        }
    }

    private void transferWithBoundNodes() {
        ArrayList<BoundDrillNode> invalidNodes = null;

        for (int i = 0, n = mBoundNodes.size(); i < n; i++) {
            BoundDrillNode node = mBoundNodes.get(i);
            MTERemoteWorkerNode worker = resolveWorkerNode(node, true);
            if (worker == null && node.lastLookupLoaded) {
                if (invalidNodes == null) {
                    invalidNodes = new ArrayList<>();
                }
                invalidNodes.add(node);
            }
        }

        if (invalidNodes != null) {
            mBoundNodes.removeAll(invalidNodes);
            mCostCache.markDirty();
        }
    }

    @Override
    public boolean onRightclick(IGregTechTileEntity aBaseMetaTileEntity, EntityPlayer aPlayer, ForgeDirection side,
        float aX, float aY, float aZ) {
        ItemStack held = aPlayer.getHeldItem();

        // 手持枢纽终端右击：打开专属本枢纽的节点状态管理界面（Modern UI 2），
        // 不走芯片调试、不触发节点绑定，也不占用空手右键（空手右键仍打开普通机器 GUI）。
        // 注：原「空手+潜行」方案不可行——GT BaseMetaTileEntity 在潜行时拦截右击（用于贴墙放方块），
        // 本 MTE 的 onRightclick 根本收不到该事件，故改用持物右击方案。
        // 注2：旧方案为手持蒸汽纠缠奇点右击，现已改由枢纽终端承担（奇点回归纯合成材料）。
        if (held != null && GTSRItemList.HubTerminal.isStackEqual(held, false, true)) {
            if (aBaseMetaTileEntity.isServerSide()) {
                openHubStatusGui(aPlayer);
            }
            return true;
        }

        if (held != null && GTSRItemList.HubSingularityChip.isStackEqual(held, true, true)) {
            if (aBaseMetaTileEntity.isServerSide()) {
                sendBindingDebug(aPlayer);
            }
            return true;
        }

        if (held == null) {
            return super.onRightclick(aBaseMetaTileEntity, aPlayer, side, aX, aY, aZ);
        }

        if (!tryHandleNodeBindClick(aBaseMetaTileEntity, aPlayer, false)) {
            return super.onRightclick(aBaseMetaTileEntity, aPlayer, side, aX, aY, aZ);
        }
        return true;
    }

    /**
     * 手持枢纽节点（采矿/钻井节点）右击本枢纽的绑定处理入口（onRightclick 与潜行放置拦截事件共用）：
     * 类型解析 → 已绑定堆叠解绑 → shift 整组绑定 / 普通拆一绑定。
     * 潜行+手持可放置物品时原版直接走放置路径、onRightclick 收不到事件
     * （ItemInWorldManager.activateBlockOrUseItem 的 useBlock 判定），由
     * bindWhole=true 时绑定整组；普通右击传 false 仅绑定一件。
     *
     * @return true=手持物属本枢纽可处理类型（调用方应吞掉本次交互）；false=非节点类物品
     */
    /** 客户端预检手持物是否为可绑定钻井节点。 */
    public static boolean canBindHeld(ItemStack held) {
        return GTSRItemList.SingularityMinerNode.isStackEqual(held, false, true)
            || GTSRItemList.SingularityDrillingNode.isStackEqual(held, false, true);
    }

    public boolean tryHandleNodeBindClick(IGregTechTileEntity aBaseMetaTileEntity, EntityPlayer aPlayer,
        boolean bindWhole) {
        ItemStack held = aPlayer.getHeldItem();
        String type = null;
        boolean isMiner = false;
        if (GTSRItemList.SingularityMinerNode.isStackEqual(held, false, true)) {
            type = "miner";
            isMiner = true;
        } else if (GTSRItemList.SingularityDrillingNode.isStackEqual(held, false, true)) {
            type = "driller";
        }

        if (type == null) {
            return false;
        }

        if (!aBaseMetaTileEntity.isServerSide()) return true;

        int myX = aBaseMetaTileEntity.getXCoord();
        int myY = aBaseMetaTileEntity.getYCoord();
        int myZ = aBaseMetaTileEntity.getZCoord();
        int myDim = aBaseMetaTileEntity.getWorld().provider.dimensionId;

        // 已绑定本枢纽的堆叠：无论普通/shift，优先走现有解绑交互（完全保留现状逻辑）
        if (held.hasTagCompound() && held.getTagCompound()
            .hasKey("gtsr.hubPos")) {
            NBTTagCompound existing = held.getTagCompound()
                .getCompoundTag("gtsr.hubPos");
            int boundX = existing.getInteger("x");
            int boundY = existing.getInteger("y");
            int boundZ = existing.getInteger("z");
            int boundDim = existing.getInteger("dim");

            if (boundX == myX && boundY == myY && boundZ == myZ && boundDim == myDim) {
                held.getTagCompound()
                    .removeTag("gtsr.hubPos");
                GTUtility.sendChatToPlayer(
                    aPlayer,
                    StatCollector.translateToLocal("gtsr.binding.cleared") + held.getDisplayName()
                        + StatCollector.translateToLocal("gtsr.binding.binding"));
                return true;
            }
        }

        // shift 右击：整个手持堆叠全部绑定（奇点消耗 = 单次成本 × 堆叠数量）；
        // 普通右击：拆出 1 个绑定（奇点按现有成本消耗一次），绑定物回背包，手持剩余保持未绑定
        if (bindWhole) {
            bindWholeHeld(aPlayer, held, type, isMiner, myX, myY, myZ, myDim);
        } else {
            bindOneFromHeld(aPlayer, held, type, isMiner, myX, myY, myZ, myDim);
        }
        return true;
    }

    /**
     * 普通右击：从手持堆叠拆出 1 个绑定到本枢纽（无 singularity_consumed 标记则消耗 1 个蒸汽纠缠奇点
     * 并打标记，仅作用于拆出物），写 hubPos NBT 后放回玩家背包（背包无空位则落地），
     * 手持剩余 N-1 个保持未绑定。绑定他处的堆叠仅覆盖拆出的这 1 个。
     */
    private void bindOneFromHeld(EntityPlayer aPlayer, ItemStack held, String type, boolean isMiner, int myX, int myY,
        int myZ, int myDim) {
        // 先按手持标记状态决定是否消耗：无标记则消耗 1 个奇点（不足则报错不执行，保持手持原状）
        if (!held.hasTagCompound() || !held.getTagCompound()
            .hasKey("gtsr.singularity_consumed")) {
            if (!HubBindingUtil.consumeSteamEntangledSingularities(aPlayer, 1)) {
                GTUtility.sendChatToPlayer(aPlayer, StatCollector.translateToLocal("gtsr.binding.no_singularity"));
                return;
            }
        }

        // 拆 1 个（copy + 减量，≤0 则清手持槽）
        ItemStack bound = held.copy();
        bound.stackSize = 1;
        held.stackSize--;
        if (held.stackSize <= 0) {
            aPlayer.inventory.mainInventory[aPlayer.inventory.currentItem] = null;
        }

        // 打标记（拆出物继承原 NBT，无标记则补；标记/消耗只作用于拆出物）
        if (!bound.hasTagCompound()) {
            bound.setTagCompound(new NBTTagCompound());
        }
        bound.getTagCompound()
            .setBoolean("gtsr.singularity_consumed", true);

        // 写 hubPos（覆盖绑定他处的旧 hubPos；机器侧 output 恒 true 直存，miner 差异键补写）
        NBTTagCompound hubTag = HubBindingUtil.createHubPosTag(myX, myY, myZ, myDim, type, true);
        hubTag.setBoolean("miner", isMiner);
        bound.getTagCompound()
            .setTag("gtsr.hubPos", hubTag);

        GTUtility.addItemToPlayerInventory(aPlayer, bound);
        aPlayer.inventoryContainer.detectAndSendChanges();
        GTUtility
            .sendChatToPlayer(aPlayer, StatCollector.translateToLocal("gtsr.binding.bound") + bound.getDisplayName());
    }

    /**
     * shift 右击：整个手持堆叠全部绑定到本枢纽，奇点消耗 = 单次成本 × 堆叠数量
     * （背包总量不足则报错不执行）。绑定他处的堆叠覆盖整堆。
     */
    private void bindWholeHeld(EntityPlayer aPlayer, ItemStack held, String type, boolean isMiner, int myX, int myY,
        int myZ, int myDim) {
        // 无标记则按堆叠数量消耗奇点并给整堆打标记
        if (!held.hasTagCompound() || !held.getTagCompound()
            .hasKey("gtsr.singularity_consumed")) {
            if (!HubBindingUtil.consumeSteamEntangledSingularities(aPlayer, held.stackSize)) {
                GTUtility.sendChatToPlayer(
                    aPlayer,
                    StatCollector.translateToLocal("gtsr.binding.no_singularity") + " (" + held.stackSize + ")");
                return;
            }
            if (!held.hasTagCompound()) {
                held.setTagCompound(new NBTTagCompound());
            }
            held.getTagCompound()
                .setBoolean("gtsr.singularity_consumed", true);
        }

        // 整堆写 hubPos（覆盖绑定他处的旧 hubPos；机器侧 output 恒 true 直存，miner 差异键补写）
        NBTTagCompound hubTag = HubBindingUtil.createHubPosTag(myX, myY, myZ, myDim, type, true);
        hubTag.setBoolean("miner", isMiner);
        held.getTagCompound()
            .setTag("gtsr.hubPos", hubTag);

        aPlayer.inventoryContainer.detectAndSendChanges();
        GTUtility
            .sendChatToPlayer(aPlayer, StatCollector.translateToLocal("gtsr.binding.bound") + held.getDisplayName());
    }

    private BoundDrillNode findBoundNode(int x, int y, int z, int dim) {
        for (int i = 0, n = mBoundNodes.size(); i < n; i++) {
            BoundDrillNode node = mBoundNodes.get(i);
            if (node.x == x && node.y == y && node.z == z && node.dimensionId == dim) {
                return node;
            }
        }
        return null;
    }

    @Override
    public int receiveFluid(FluidStack fluid, boolean doFill) {
        return 0;
    }

    @Override
    public FluidStack extractFluid(int amount, boolean doDrain) {
        return null;
    }

    @Override
    public void registerCacheNode(int x, int y, int z, int dim, boolean isOutputMode) {
        BoundDrillNode existing = findBoundNode(x, y, z, dim);
        if (existing == null) {
            String type = resolveNodeTypeAt(x, y, z, dim);
            boolean isMiner = "miner".equals(type);
            mBoundNodes.add(new BoundDrillNode(x, y, z, dim, isMiner));
            mCostCache.markDirty();
        }
    }

    @Override
    public void unregisterCacheNode(int x, int y, int z, int dim) {
        BoundDrillNode existing = findBoundNode(x, y, z, dim);
        if (existing != null) {
            existing.cachedWorker = null;
            mBoundNodes.remove(existing);
            mCostCache.markDirty();
        }
    }

    @Override
    public void updateCacheNodeMode(int x, int y, int z, int dim, boolean isOutputMode) {}

    @Override
    public boolean acceptsNodeType(String type) {
        return "miner".equals(type) || "driller".equals(type);
    }

    private String resolveNodeTypeAt(int x, int y, int z, int dim) {
        World world = DimensionManager.getWorld(dim);
        if (world == null) return "miner";
        if (!HubTeleportUtil.ensureAutomationChunkLoaded(world, x, z)) return "miner";
        TileEntity te = world.getTileEntity(x, y, z);
        if (te instanceof IGregTechTileEntity gte) {
            if (gte.getMetaTileEntity() instanceof MTERemoteWorkerNode node) {
                return node.getNodeType();
            }
        }
        return "miner";
    }

    private void sendBindingDebug(EntityPlayer aPlayer) {
        GTUtility.sendChatToPlayer(aPlayer, StatCollector.translateToLocal("gtsr.drilling.debug_title"));
        if (mBoundNodes.isEmpty()) {
            GTUtility.sendChatToPlayer(aPlayer, StatCollector.translateToLocal("gtsr.binding.debug_no_bindings"));
            return;
        }
        for (BoundDrillNode node : mBoundNodes) {
            String nodeType = node.isMiner ? StatCollector.translateToLocal("gtsr.drilling.node_miner")
                : StatCollector.translateToLocal("gtsr.drilling.node_driller");
            String status = node.isActive
                ? EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.info.geothermal_boiler.running")
                : EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.binding.debug_invalid");
            String posInfo = nodeType + " @ ("
                + node.x
                + ", "
                + node.y
                + ", "
                + node.z
                + ") DIM:"
                + node.dimensionId
                + " "
                + status;
            GTUtility.sendChatToPlayer(aPlayer, posInfo);
        }
    }

    public void pushNodeItemOutput(ItemStack stack) {
        if (stack == null) return;
        // v1.10.61：voidingMode 分流——保护时限流（试放+余量入 pending，每 tick 重试推送），
        // 销毁时保持现状（addOutputPartial 满则销毁）
        if (protectsExcessItem()) {
            gtsr$storeItemWithPending(stack);
        } else {
            addOutputPartial(stack);
        }
    }

    /**
     * v1.10.73：simulate 探测可放入数量（不实放）——采矿节点挖矿前预检输出空间。
     * 语义与 tryStoreNodeItemOutput 的探测段完全一致（storePartial simulate 扣减入参副本）。
     */
    public int probeNodeItemOutputCapacity(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0) return 0;
        ItemStack probe = stack.copy();
        gtsr$storeItemIntoBusses(probe, true);
        return stack.stackSize - probe.stackSize;
    }

    /**
     * v1.10.61：全 hub 共用的物品预检/试放 helper（voidingMode 保护时限流）。
     * 先以 simulate 模式计算可放量（storePartial 的 simulate 语义会从副本中扣减可放入数量），
     * 再按该数量实放；不修改入参 stack，返回未放入的余量（调用方决定余量去向）。
     * 总线顺序与 mixin addOutputPartial 一致：mSteamOutputs 优先，其次 mOutputBusses
     * （跳过 MTEHatchSteamBusOutput 去重——蒸汽输出总线已在 mSteamOutputs 处理）。
     */
    public int tryStoreNodeItemOutput(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0) return 0;
        int fits = probeNodeItemOutputCapacity(stack);
        if (fits <= 0) return stack.stackSize;
        ItemStack toPlace = stack.copy();
        toPlace.stackSize = fits;
        gtsr$storeItemIntoBusses(toPlace, false);
        return stack.stackSize - fits + toPlace.stackSize;
    }

    /** RC2 native simulation and insertion share the bus capacity and filter contract. */
    private void gtsr$storeItemIntoBusses(ItemStack stack, boolean simulate) {
        for (int i = 0, n = mSteamOutputs.size(); i < n; i++) {
            if (stack.stackSize <= 0) break;
            MTEHatchOutputBus bus = mSteamOutputs.get(i);
            if (bus == null || !bus.isValid()) continue;
            GTSROutputBusCompat.storePartial(bus, stack, simulate);
        }
        for (int i = 0, n = mOutputBusses.size(); i < n; i++) {
            if (stack.stackSize <= 0) break;
            MTEHatchOutputBus bus = mOutputBusses.get(i);
            if (bus == null || !bus.isValid() || bus instanceof MTEHatchSteamBusOutput) continue;
            GTSROutputBusCompat.storePartial(bus, stack, simulate);
        }
    }

    /** v1.10.61：试放后余量入 pendingItemOutputs（拆卸路径与保护模式共用，余量永不销毁） */
    private void gtsr$storeItemWithPending(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0) return;
        int left = tryStoreNodeItemOutput(stack);
        if (left > 0) {
            gtsr$addToPendingItems(stack, left);
        }
    }

    private void gtsr$addToPendingItems(ItemStack stack, int amount) {
        if (gtsr$pendingItemOutputs == null) {
            gtsr$pendingItemOutputs = new ArrayList<>();
        }
        ItemStack remainder = stack.copy();
        remainder.stackSize = amount;
        for (ItemStack pending : gtsr$pendingItemOutputs) {
            if (pending.isItemEqual(remainder) && ItemStack.areItemStackTagsEqual(pending, remainder)
                && pending.stackSize + amount <= pending.getMaxStackSize()) {
                pending.stackSize += amount;
                return;
            }
        }
        gtsr$pendingItemOutputs.add(remainder);
    }

    /** 每 tick 重试本枢纽托管的物品余量；流体余量始终由钻井节点持有。 */
    private void gtsr$drainPendingOutputs() {
        if (gtsr$pendingItemOutputs != null) {
            for (int i = gtsr$pendingItemOutputs.size() - 1; i >= 0; i--) {
                ItemStack pending = gtsr$pendingItemOutputs.get(i);
                int left = tryStoreNodeItemOutput(pending);
                if (left <= 0) {
                    gtsr$pendingItemOutputs.remove(i);
                } else {
                    pending.stackSize = left;
                }
            }
            if (gtsr$pendingItemOutputs.isEmpty()) {
                gtsr$pendingItemOutputs = null;
            }
        }
    }

    /**
     * 打开节点状态管理界面（terminal-native-ui 轨 A：S2C open 包 + 客户端本地 displayGuiScreen，
     * 零 windowId）。必须在服务端调用；守卫语义照旧（EntityPlayerMP/FakePlayer/基 TE 存活，
     * 与原服务端 open 守卫一致），实际打开由 TerminalClientPacketSink 双校验后承载。
     */
    public void openHubStatusGui(EntityPlayer player) {
        if (!(player instanceof EntityPlayerMP playerMP) || player instanceof FakePlayer) return;
        IGregTechTileEntity base = this.getBaseMetaTileEntity();
        if (base == null) return;
        if (com.miaokatze.gtsr.common.gui.mui2.Mui2TerminalRoutes.singularityHubTerminal) {
            com.miaokatze.gtsr.common.gui.mui2.hub.HubTerminalFactory
                .open(TerminalUiType.SINGULARITY_HUB, player, base);
            return;
        }
        TerminalNet.sendOpen(
            TerminalUiType.SINGULARITY_HUB,
            playerMP,
            base.getXCoord(),
            base.getYCoord(),
            base.getZCoord(),
            0);
    }

    /**
     * 按坐标解析绑定节点对应的 MTERemoteWorkerNode 实例；世界未加载、方块不存在
     * 或目标不是远程工作节点时返回 null。
     * 若目标区块未加载，会尝试主动加载一次（节点自身应持有 Forge chunk ticket，但在 ticket
     * 尚未生效或跨维度首次访问时仍可能处于未加载状态），以保证终端按钮等即时操作可用。
     */
    private MTERemoteWorkerNode resolveWorkerNode(int x, int y, int z, int dim) {
        BoundDrillNode bound = findBoundNode(x, y, z, dim);
        if (bound == null) return null;
        bound.cachedWorker = null;
        bound.lastLookupTick = 0;
        bound.nextLookupTick = 0;
        bound.lastLookupLoaded = false;
        return resolveWorkerNode(bound, true);
    }

    /** Resolves a bound worker once per hub tick; only explicit/periodic validation may load a chunk. */
    private MTERemoteWorkerNode resolveWorkerNode(BoundDrillNode bound, boolean loadChunk) {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        World hubWorld = base == null ? null : base.getWorld();
        long now = hubWorld == null ? 0L : hubWorld.getTotalWorldTime();
        if (CostCache
            .shouldReuseCachedWorker(bound.cachedWorker != null, bound.lastLookupTick, bound.nextLookupTick, now)) {
            if (isLiveCachedWorker(bound) && isWorkerBoundToThisHub(bound.cachedWorker)) return bound.cachedWorker;
            bound.cachedWorker = null;
            bound.nextLookupTick = 0;
        }
        if (!loadChunk && now < bound.nextLookupTick) return null;

        bound.lastLookupTick = now;
        bound.lastLookupLoaded = false;
        World world = DimensionManager.getWorld(bound.dimensionId);
        if (world == null) {
            bound.cachedWorker = null;
            bound.nextLookupTick = CostCache.nextWorkerLookupTick(now, false);
            return null;
        }
        if (!world.blockExists(bound.x, 0, bound.z)) {
            if (!loadChunk || !HubTeleportUtil.ensureAutomationChunkLoaded(world, bound.x, bound.z)) {
                bound.cachedWorker = null;
                bound.nextLookupTick = CostCache.nextWorkerLookupTick(now, false);
                return null;
            }
        }
        if (!world.blockExists(bound.x, bound.y, bound.z)) {
            bound.cachedWorker = null;
            bound.nextLookupTick = CostCache.nextWorkerLookupTick(now, false);
            return null;
        }

        bound.lastLookupLoaded = true;
        TileEntity te = world.getTileEntity(bound.x, bound.y, bound.z);
        if (te instanceof IGregTechTileEntity gte && !gte.isDead()
            && gte.getMetaTileEntity() instanceof MTERemoteWorkerNode node
            && isWorkerBoundToThisHub(node)) {
            bound.cachedWorker = node;
            bound.nextLookupTick = CostCache.nextWorkerLookupTick(now, true);
            return node;
        }
        bound.cachedWorker = null;
        bound.nextLookupTick = CostCache.nextWorkerLookupTick(now, false);
        return null;
    }

    private boolean isLiveCachedWorker(BoundDrillNode bound) {
        IGregTechTileEntity tile = bound.cachedWorker.getBaseMetaTileEntity();
        if (tile == null || tile.isDead()) return false;
        if (tile instanceof TileEntity cachedTile) {
            return !cachedTile.isInvalid() && cachedTile.getWorldObj() != null
                && tile.getMetaTileEntity() == bound.cachedWorker;
        }
        return tile.getWorld() != null && tile.getMetaTileEntity() == bound.cachedWorker;
    }

    private boolean isWorkerBoundToThisHub(MTERemoteWorkerNode node) {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        return base != null && base.getWorld() != null
            && node.isBoundToHubAt(
                base.getXCoord(),
                base.getYCoord(),
                base.getZCoord(),
                base.getWorld().provider.dimensionId);
    }

    /**
     * 序列化当前绑定节点列表（供状态 UI 同步显示）。
     * 每项含：坐标/维度/类型/tier/工作状态(working)/是否允许工作(allowed)/
     * 是否完全停止(retractable)/是否可回收(recyclable，停止或待机即可)。
     */
    public NBTTagList getNodeListTag() {
        NBTTagList list = new NBTTagList();
        for (BoundDrillNode node : mBoundNodes) {
            NBTTagCompound tag = new NBTTagCompound();
            tag.setInteger("x", node.x);
            tag.setInteger("y", node.y);
            tag.setInteger("z", node.z);
            tag.setInteger("dim", node.dimensionId);
            tag.setBoolean("isMiner", node.isMiner);
            MTERemoteWorkerNode worker = resolveWorkerNode(node, false);
            tag.setInteger("tier", worker == null ? 0 : worker.getDrillTier());
            tag.setBoolean("working", worker != null && worker.isActivelyWorking());
            boolean allowed = false;
            boolean retractable = false;
            if (worker != null && worker.getBaseMetaTileEntity() != null) {
                allowed = worker.getBaseMetaTileEntity()
                    .isAllowedToWork();
                retractable = worker.isFullyRetracted();
            }
            tag.setBoolean("allowed", allowed);
            tag.setBoolean("retractable", retractable);
            // 回收按钮可用状态：停止或待机即可回收；离线节点（worker 解析不到）不可回收
            tag.setBoolean("recyclable", worker != null && worker.isRecyclableNow());
            // 节点自定义名（无则为空串，客户端回退显示默认类型名）
            tag.setString("name", worker != null ? worker.getCustomName() : "");
            list.appendTag(tag);
        }
        return list;
    }

    /**
     * 状态 UI 远程开始/停止节点：直接切换节点底座的 allowedToWork 标志，
     * 节点 onPostTick 的边沿监听会完成软禁用/复位；同步更新绑定缓存的 isActive 标志。
     */
    public void setNodeActiveFromGui(int x, int y, int z, int dim, boolean active) {
        MTERemoteWorkerNode node = resolveWorkerNode(x, y, z, dim);
        if (node == null) return;
        IGregTechTileEntity base = node.getBaseMetaTileEntity();
        if (base == null) return;
        if (active) {
            base.enableWorking();
        } else {
            base.disableWorking();
        }
        BoundDrillNode bound = findBoundNode(x, y, z, dim);
        if (bound != null) {
            bound.isActive = active;
            mCostCache.markDirty();
        }
    }

    /**
     * 状态 UI 远程升级节点（消耗玩家背包物品），返回是否升级成功。
     */
    public boolean upgradeNodeFromGui(EntityPlayer player, int x, int y, int z, int dim) {
        MTERemoteWorkerNode node = resolveWorkerNode(x, y, z, dim);
        boolean upgraded = node != null && node.tryUpgrade(player);
        if (upgraded) {
            mCostCache.markDirty();
        }
        return upgraded;
    }

    /**
     * 状态 UI 重命名节点：名字在服务端做安全裁剪（剔 §/去首尾空白/≤24 字符），
     * 裁剪后为空表示清除自定义名（UI 回退默认类型名）。
     * 名字变化由 nodeList 每 tick 变化检测自动同步到枢纽状态 UI 客户端；
     * 节点方块自身（GUI 标题/Waila）另经 issueTileUpdate 触发 description packet 同步。
     */
    public void renameNodeFromGui(int x, int y, int z, int dim, String name) {
        MTERemoteWorkerNode node = resolveWorkerNode(x, y, z, dim);
        if (node == null) return;
        node.setCustomName(MTERemoteWorkerNode.sanitizeCustomName(name));
        // 触发节点 TE 重同步（S35 description packet），客户端 MTE 拿到新自定义名以更新 GUI 标题
        if (node.getBaseMetaTileEntity() != null) {
            node.getBaseMetaTileEntity()
                .issueTileUpdate();
        }
    }

    /**
     * 状态 UI 传送玩家到指定节点。
     * 目标为节点方块正上方 y+1；若该位置不安全，则向上查找最近安全空气格。
     * 每次传送消耗玩家背包 1 个蒸汽纠缠奇点，无冷却，支持跨维度。
     */
    public void teleportPlayerToNodeFromGui(EntityPlayer player, int x, int y, int z, int dim) {
        if (player == null) return;
        if (!canUseStatusAction(player) || findBoundNode(x, y, z, dim) == null) {
            GTUtility.sendChatToPlayer(player, StatCollector.translateToLocal("gtsr.hub_status.teleport_fail_node"));
            return;
        }

        World targetWorld = HubTeleportUtil.resolveTargetWorld(player, dim);
        if (targetWorld == null) {
            GTUtility.sendChatToPlayer(player, StatCollector.translateToLocal("gtsr.hub_status.teleport_fail_dim"));
            return;
        }
        if (!HubTeleportUtil.ensureChunkLoaded(targetWorld, x, z)) {
            GTUtility.sendChatToPlayer(player, StatCollector.translateToLocal("gtsr.hub_status.teleport_fail_node"));
            return;
        }

        MTERemoteWorkerNode node = resolveWorkerNode(x, y, z, dim);
        if (node == null) {
            GTUtility.sendChatToPlayer(player, StatCollector.translateToLocal("gtsr.hub_status.teleport_fail_node"));
            return;
        }
        int safeY = HubTeleportUtil.findSafeTeleportHeight(targetWorld, x, y, z);
        if (safeY < 0) {
            GTUtility.sendChatToPlayer(player, StatCollector.translateToLocal("gtsr.hub_status.teleport_fail_unsafe"));
            return;
        }
        if (!HubTeleportUtil.teleportPlayer(player, targetWorld, dim, x, safeY, z)) {
            GTUtility
                .sendChatToPlayer(player, StatCollector.translateToLocal("gtsr.hub_status.teleport_no_singularity"));
        }
    }

    private boolean canUseStatusAction(EntityPlayer player) {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        World world = base == null ? null : base.getWorld();
        if (com.miaokatze.gtsr.common.terminal.MachineTerminalHistory.hasRemoteAccess(player, base)) return true;
        if (player == null || base == null || world == null || player.dimension != world.provider.dimensionId)
            return false;
        return base.canAccessData()
            && player.getDistanceSq(base.getXCoord() + 0.5D, base.getYCoord() + 0.5D, base.getZCoord() + 0.5D) <= 64.0D;
    }

    /**
     * 状态 UI 快捷回收节点：允许「停止（不允许工作）或待机（未在实际工作）」的节点。
     * 流程：构造带 NBT 的节点本体 + 收集背包中已收回的采矿管道 + 立即清除世界中
     * 未收回的管道并按段数折算为 miningPipe 物品 → 从输出总线推出 →
     * 释放区块加载 → 世界中移除节点方块（不掉落，本体已手动输出）→ 注销绑定缓存。
     */
    public boolean recycleNodeFromGui(int x, int y, int z, int dim) {
        MTERemoteWorkerNode node = resolveWorkerNode(x, y, z, dim);
        if (node == null || !node.isRecyclableNow()) return false;
        IGregTechTileEntity base = node.getBaseMetaTileEntity();
        if (base == null) return false;
        World world = base.getWorld();
        if (world == null) return false;

        // 1. 构造节点本体物品：与 BaseMetaTileEntity.getDrops() 相同的构造方式
        // （sBlockMachines + metaTileID），setItemNBT 会写入 gtsr.hubPos 绑定信息
        // 与 singularity_consumed 标记，玩家重新放置后仍绑定本枢纽
        ItemStack nodeStack = new ItemStack(GregTechAPI.sBlockMachines, 1, base.getMetaTileID());
        NBTTagCompound itemTag = new NBTTagCompound();
        node.setItemNBT(itemTag);
        if (!itemTag.hasNoTags()) {
            nodeStack.setTagCompound(itemTag);
        }

        // 2. 收集节点背包中已收回的采矿管道
        List<ItemStack> pipes = node.drainStoredMiningPipes();

        // 2.5. 立即清除世界中未收回的管道段，按段数折算为 miningPipe 物品一并返还
        // （须在移除节点方块之前调用，此时节点底座与世界句柄仍有效；仅服务端实际改世界）
        int worldPipes = node.clearDeployedPipesAndReturnCount();
        ItemStack worldPipeStack = worldPipes > 0 ? GTModHandler.getIC2Item("miningPipe", worldPipes) : null;

        // 3. 从输出总线推出（v1.10.61）：不再假定总线有足够空间——改走"试放+余量入 pendingItemOutputs"，
        // 放不下的部分由 onPostTick 每 tick 重试推送直至清空（节点本体/管道永不销毁）
        gtsr$storeItemWithPending(nodeStack);
        for (ItemStack pipe : pipes) {
            gtsr$storeItemWithPending(pipe);
        }
        // getIC2Item 在 IC2 缺失时可能返回 null，判空防御
        if (worldPipeStack != null) {
            gtsr$storeItemWithPending(worldPipeStack);
        }

        // 4. 释放该节点持有的全部区块加载 ticket，再移除世界中的节点方块并注销绑定
        node.releaseAllChunks();
        world.setBlockToAir(x, y, z);
        unregisterCacheNode(x, y, z, dim);
        return true;
    }

    public boolean isMachineRunning() {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        return mMachine && base != null && base.isAllowedToWork();
    }

    /** 远程节点注册就绪门（IHubArray）：钻井枢纽要求成形且允许运作（原 RemoteWorkerNode instanceof 门语义）。 */
    @Override
    public boolean isReadyForRemoteRegistration() {
        return isMachineRunning();
    }

    /**
     * 仅尝试交付并返回未放入的余量（fluid.amount 同步缩减）。保护模式下余量由钻井节点
     * 独占持有、持久化并重试；枢纽不再复制同一份余额，避免双端重复交付。
     */
    public int pushNodeFluidOutput(FluidStack fluid) {
        if (fluid == null || fluid.amount <= 0) return 0;
        return gtsr$fillOutputHatches(fluid);
    }

    /** v1.10.61：全 hub 共用的流体试放 helper：逐输出仓 fill 实放，返回未放入余量（fluid.amount 同步缩减） */
    private int gtsr$fillOutputHatches(FluidStack fluid) {
        if (fluid == null || fluid.amount <= 0) return 0;
        for (int i = 0, n = mOutputHatches.size(); i < n; i++) {
            if (fluid.amount <= 0) break;
            MTEHatch hatch = mOutputHatches.get(i);
            if (hatch == null || !hatch.isValid()) continue;
            int offered = fluid.amount;
            int accepted = hatch.fill(fluid.copy(), true);
            fluid.amount -= Math.max(0, Math.min(offered, accepted));
        }
        return fluid.amount;
    }

    @Override
    public int getMaxParallelRecipes() {
        return 1;
    }

    public double getEuDiscountForParallelism() {
        return 1.0d;
    }

    @Override
    public boolean isCorrectMachinePart(ItemStack aStack) {
        return true;
    }

    @Override
    public boolean checkRecipe(ItemStack aStack) {
        return true;
    }

    public int getOutputSlot() {
        return 0;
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
        return OVERLAY_OFF;
    }

    @Override
    protected IIconContainer getActiveOverlay() {
        return OVERLAY_ON;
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
        tt.addMachineType(StatCollector.translateToLocal("gtsr.tooltip.singularity_hub.type"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.singularity_hub.desc"))
            .addInfo(EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.tooltip.singularity_hub.desc_2"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.singularity_hub.desc2"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.singularity_hub.desc2_2"))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.shared.steam_cost")
                    + EnumChatFormatting.WHITE
                    + " "
                    + NumberFormatUtil.formatNumber(BASE_STEAM_PER_SECOND)
                    + " + "
                    + StatCollector.translateToLocal("gtsr.tooltip.singularity_hub.node_cost_desc"))
            .addInfo(
                EnumChatFormatting.RED
                    + StatCollector.translateToLocal("gtsr.tooltip.singularity_hub.superheated_required"))
            .addInfo(GTSRUtils.getAddedByLine());
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.SINGULARITY_DRILLING_HUB)) {
            tt.beginStructureBlock(12, 12, 12, false)
                .addCasingInfoMin(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.mechanical_casing"),
                    MIN_MECHANICAL_CASINGS,
                    false)
                .addStructureInfo(
                    StatCollector.translateToLocal("gtsr.tooltip.structure.SingularityDrillingHub.hatches"))
                .addController(StatCollector.translateToLocal("gtsr.tooltip.singularity_hub.ctrl"))
                .addOtherStructurePart(
                    StatCollector.translateToLocal("gtsr.tooltip.singularity_hub.steam_input_hatch"),
                    StatCollector.translateToLocal("gtsr.tooltip.singularity_hub.steam_input"),
                    1)
                .addOutputBus(StatCollector.translateToLocal("gtsr.tooltip.singularity_hub.output_bus"), 1)
                .addOutputHatch(StatCollector.translateToLocal("gtsr.tooltip.singularity_hub.output_hatch"), 1)
                .addStructureInfo("")
                .addStructureInfo(
                    EnumChatFormatting.DARK_PURPLE + StatCollector.translateToLocal("gtsr.tooltip.shared.steel_only"))
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.steel_casing"), 381, false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.steel_pipe_casing"),
                    67,
                    false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.steel_gear_box_casing"),
                    9,
                    false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.steel_firebox_casing"),
                    45,
                    false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.reinforced_glass"), 66, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.steel_frame_box"), 124, false)
                .addStructureHint("gtsr.tooltip.shared.no_maintenance")
                .addStructureHint("gtsr.tooltip.singularity_hub.hint_node")
                .addStructureHint("gtsr.tooltip.singularity_hub.hint_chunk")
                .addStructureHint("gtsr.tooltip.singularity_hub.hint_status")
                .addStructureHint("gtsr.tooltip.shared.hub_singularity_cost")
                .addStructureHint("gtsr.tooltip.singularity_hub.optional_cooling");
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
        NBTTagList pendingItems = new NBTTagList();
        if (gtsr$pendingItemOutputs != null) {
            for (ItemStack stack : gtsr$pendingItemOutputs) {
                if (stack == null || stack.stackSize <= 0) continue;
                NBTTagCompound entry = stack.writeToNBT(new NBTTagCompound());
                // Native ItemStack Count is a byte; pending output may contain a larger balance.
                entry.setInteger("gtsr.amount", stack.stackSize);
                pendingItems.appendTag(entry);
            }
        }
        aNBT.setTag("gtsr.pendingItems", pendingItems);
        if (!mBoundNodes.isEmpty()) {
            NBTTagList boundList = new NBTTagList();
            for (BoundDrillNode node : mBoundNodes) {
                NBTTagCompound nodeTag = new NBTTagCompound();
                nodeTag.setInteger("x", node.x);
                nodeTag.setInteger("y", node.y);
                nodeTag.setInteger("z", node.z);
                nodeTag.setInteger("dim", node.dimensionId);
                nodeTag.setBoolean("miner", node.isMiner);
                nodeTag.setBoolean("active", node.isActive);
                boundList.appendTag(nodeTag);
            }
            aNBT.setTag("mBoundNodes", boundList);
        }
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        gtsr$pendingItemOutputs = null;
        NBTTagList pendingItems = aNBT.getTagList("gtsr.pendingItems", 10);
        for (int i = 0; i < pendingItems.tagCount(); i++) {
            NBTTagCompound entry = pendingItems.getCompoundTagAt(i);
            ItemStack stack = ItemStack.loadItemStackFromNBT(entry);
            if (stack == null) continue;
            if (entry.hasKey("gtsr.amount")) stack.stackSize = entry.getInteger("gtsr.amount");
            if (stack.stackSize <= 0) continue;
            if (gtsr$pendingItemOutputs == null) gtsr$pendingItemOutputs = new ArrayList<>();
            gtsr$pendingItemOutputs.add(stack);
        }
        mBoundNodes.clear();
        if (aNBT.hasKey("mBoundNodes")) {
            NBTTagList boundList = aNBT.getTagList("mBoundNodes", 10);
            for (int i = 0; i < boundList.tagCount(); i++) {
                NBTTagCompound nodeTag = boundList.getCompoundTagAt(i);
                int x = nodeTag.getInteger("x");
                int y = nodeTag.getInteger("y");
                int z = nodeTag.getInteger("z");
                int dim = nodeTag.getInteger("dim");
                boolean miner = nodeTag.getBoolean("miner");
                boolean active = nodeTag.getBoolean("active");
                BoundDrillNode node = new BoundDrillNode(x, y, z, dim, miner);
                node.isActive = active;
                mBoundNodes.add(node);
            }
        }
        mCostCache.markDirty();
        mFireboxWorkingSynced = false;
    }

    private boolean hasSuperheatedSteamInHatch() {
        // v1.10.6：统一走 SteamCoolingSupport（mSteamInputFluids 本地罐 + mInputHatches 3参 drain 探测）
        return SteamCoolingSupport.hasSuperheatedSteam(this);
    }

    @Deprecated
    @Override
    protected void drawTexts(DynamicPositionedColumn screenElements, SlotWidget inventorySlot) {
        super.drawTexts(screenElements, inventorySlot);
        screenElements.widget(new TextWidget().setStringSupplier(() -> {
            return EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.hub.terminal_hint")
                + EnumChatFormatting.RESET;
        }));
        screenElements.widget(new TextWidget().setStringSupplier(() -> {
            String status = mIsActivelyRunning
                ? EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.gui.status.running")
                : EnumChatFormatting.GRAY + StatCollector.translateToLocal("gtsr.gui.status.idle");
            return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.status")
                + " "
                + status
                + EnumChatFormatting.RESET;
        }))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW
                        + StatCollector.translateToLocal("gtsr.gui.singularity_hub.bound_nodes")
                        + " "
                        + EnumChatFormatting.GOLD
                        + mBoundNodeCount
                        + EnumChatFormatting.RESET))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.shared.steam_cost")
                        + " "
                        + EnumChatFormatting.RED
                        + NumberFormatUtil.formatNumber(mSteamCost)
                        + " L/s"
                        + EnumChatFormatting.RESET))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.steam_type")
                        + " "
                        + EnumChatFormatting.YELLOW
                        + StatCollector.translateToLocal("gtsr.gui.steam_type.superheated")
                        + EnumChatFormatting.RESET))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mBoundNodeCount, val -> mBoundNodeCount = val))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mSteamCost, val -> mSteamCost = val))
            .widget(new FakeSyncWidget.BooleanSyncer(() -> mIsSuperheated, val -> mIsSuperheated = val))
            .widget(new FakeSyncWidget.BooleanSyncer(() -> mIsActivelyRunning, val -> mIsActivelyRunning = val));
    }

    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        return new com.miaokatze.gtsr.common.gui.MTESingularityDrillingHubGui(this);
    }

    @Override
    public String[] getInfoData() {
        int activeNodeCount = 0;
        for (BoundDrillNode node : mBoundNodes) {
            if (node.isActive) activeNodeCount++;
        }

        ArrayList<String> info = new ArrayList<>();
        info.add(
            EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.singularity_hub.type")
                + EnumChatFormatting.RESET);
        if (!mMachine) {
            info.add(EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building"));
            return info.toArray(new String[0]);
        }
        String statusKey;
        EnumChatFormatting statusColor;
        if (mIsActivelyRunning) {
            statusKey = "gtsr.gui.status.running";
            statusColor = EnumChatFormatting.AQUA;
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
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.singularity_hub.bound_nodes")
                + " "
                + EnumChatFormatting.GOLD
                + mBoundNodes.size()
                + EnumChatFormatting.RESET);
        int totalCost = CostCache.BASE_STEAM_PER_SECOND;
        for (BoundDrillNode node : mBoundNodes) {
            if (!node.isActive) continue;
            MTERemoteWorkerNode worker = resolveWorkerNode(node, false);
            if (worker == null) continue;
            totalCost += CostCache
                .nodeSteamContribution(true, true, worker.isActivelyWorking(), node.isMiner, worker.getDrillTier());
        }
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.shared.steam_cost")
                + " "
                + EnumChatFormatting.RED
                + NumberFormatUtil.formatNumber(totalCost)
                + " L/s"
                + EnumChatFormatting.RESET);
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.steam_type")
                + " "
                + EnumChatFormatting.YELLOW
                + StatCollector.translateToLocal("gtsr.gui.steam_type.superheated")
                + EnumChatFormatting.RESET);
        return info.toArray(new String[0]);
    }
}
