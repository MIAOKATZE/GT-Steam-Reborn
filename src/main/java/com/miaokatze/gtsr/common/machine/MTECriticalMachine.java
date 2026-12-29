// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.miaokatze.gtsr.api.compat.GTVersionCompat;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.critical.CriticalControllerTextures;
import com.miaokatze.gtsr.common.critical.CriticalGeometry;
import com.miaokatze.gtsr.common.critical.CriticalMachineKind;
import com.miaokatze.gtsr.common.critical.CriticalMachineState;
import com.miaokatze.gtsr.common.critical.CriticalNativeMEFunding;
import com.miaokatze.gtsr.common.critical.CriticalStellarBatch;
import com.miaokatze.gtsr.common.critical.CriticalStructures;
import com.miaokatze.gtsr.common.critical.CriticalTooltips;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRExtendedPowerMultiBlockBase;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;

import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchDynamo;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.MultiblockTooltipBuilder;

/** One GT host owns the construction journal and runs the critical engine. */
@IMetaTileEntity.SkipGenerateDescription
public final class MTECriticalMachine extends MTEGTSRExtendedPowerMultiBlockBase<MTECriticalMachine>
    implements com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable {

    private final CriticalMachineKind presetKind;
    private final CriticalMachineState state = new CriticalMachineState();
    private long energySpentThisTick;
    private long energyEmittedThisTick;
    private boolean preserveBatchDuringStructureStop;
    private int dynamoPacketsSpentThisTick;
    private final java.util.Map<MTEHatch, Long> hatchEnergySpent = new java.util.IdentityHashMap<>();
    private final java.util.Map<MTEHatch, Integer> dynamoPacketsSpent = new java.util.IdentityHashMap<>();
    private final java.util.Set<MTEHatch> energyHatchSeenScratch = java.util.Collections
        .newSetFromMap(new java.util.IdentityHashMap<>());
    private final java.util.Set<MTEHatch> dynamoHatchSeenScratch = java.util.Collections
        .newSetFromMap(new java.util.IdentityHashMap<>());

    /**
     * Pure-Java steady-state gate helpers for hatch discovery caching, post-construction hibernation,
     * and native recipe-result/active diffing.
     */
    public static final class SteadyStateGates {

        public static final int HATCH_DISCOVERY_INTERVAL_TICKS = 100;
        public static final int RESULT_NONE = 0;
        public static final int RESULT_INSUFFICIENT_POWER = 1;
        public static final int RESULT_SUCCESSFUL = 2;

        private SteadyStateGates() {}

        public static boolean shouldRunHatchDiscovery(boolean force, boolean dirty, boolean sameOwner,
            long cachedRevision, long currentRevision, long lastDiscoveryTick, long nowTick) {
            if (force || dirty || !sameOwner || cachedRevision != currentRevision) return true;
            if (lastDiscoveryTick == Long.MIN_VALUE) return true;
            return nowTick - lastDiscoveryTick >= HATCH_DISCOVERY_INTERVAL_TICKS || nowTick < lastDiscoveryTick;
        }

        public static boolean canHibernatePostConstruction(int journalState, boolean structureValidated,
            boolean recovering, boolean hatchesDirty, boolean sameOwner, long cachedRevision, long currentRevision,
            boolean hasCachedPorts) {
            return journalState == 2 && structureValidated
                && !recovering
                && !hatchesDirty
                && sameOwner
                && cachedRevision == currentRevision
                && hasCachedPorts;
        }

        public static boolean shouldRunHatchDiscoveryPostConstruction(boolean force, boolean dirty, boolean sameOwner,
            long cachedRevision, long currentRevision, long lastDiscoveryTick, long nowTick, int journalState,
            boolean structureValidated, boolean recovering, boolean hasCachedPorts) {
            if (force || dirty || !sameOwner || cachedRevision != currentRevision) return true;
            if (lastDiscoveryTick == Long.MIN_VALUE || nowTick < lastDiscoveryTick) return true;
            return !canHibernatePostConstruction(
                journalState,
                structureValidated,
                recovering,
                dirty,
                sameOwner,
                cachedRevision,
                currentRevision,
                hasCachedPorts) && nowTick - lastDiscoveryTick >= HATCH_DISCOVERY_INTERVAL_TICKS;
        }

        public static boolean shouldUpdateActive(boolean currentActive, boolean desiredActive) {
            return currentActive != desiredActive;
        }

        public static int displayResultKind(int reasonCode, boolean working) {
            if (reasonCode == 1) return RESULT_INSUFFICIENT_POWER;
            return working ? RESULT_SUCCESSFUL : RESULT_NONE;
        }

        public static boolean shouldUpdateDisplayResult(int prevKind, long prevEu, int nextKind, long nextEu) {
            return prevKind != nextKind || (nextKind == RESULT_INSUFFICIENT_POWER && prevEu != nextEu);
        }
    }

    private final java.util.Map<Long, TileEntity> portSnapshot = new java.util.LinkedHashMap<>();
    private final java.util.Map<Long, TileEntity> portProbeScratch = new java.util.LinkedHashMap<>();
    private int previousJournalState = -1;
    private boolean previousCanonicalValidation;
    private boolean loomStructureValid, loomGeometryValid;
    private boolean loomValidationPending;
    private long loomValidationTick = Long.MIN_VALUE, meSnapshotTick = Long.MIN_VALUE;
    private long hatchDiscoveryTick = Long.MIN_VALUE;
    private CriticalMachineState hatchDiscoveryOwner;
    private long hatchDiscoveryRevision = Long.MIN_VALUE;
    private List<CriticalGeometry.Voxel> cachedResourcePorts;
    private boolean hatchesDirty = true;
    private boolean hasLegacyResources = true;
    private java.lang.ref.WeakReference<MTECriticalMachine> cachedPartner;
    private int lastDisplayResultKind = Integer.MIN_VALUE;
    private long lastDisplayResultEu = Long.MIN_VALUE;
    private ItemStack[] meItemsSnapshot = new ItemStack[0];
    private FluidStack[] meFluidsSnapshot = new FluidStack[0];
    private final java.util.List<gregtech.api.metatileentity.implementations.MTEHatchDataAccess> criticalDataHatches = new java.util.ArrayList<>();
    private final java.util.List<gregtech.api.metatileentity.implementations.MTEHatchBulkCatalystHousing> criticalCatalystHatches = new java.util.ArrayList<>();
    private World previewWorld;
    private NBTTagCompound previewSelection;

    /** Auxiliary chambers already consumed by the critical recipe paths use the same native declaration. */
    public enum CriticalHatchElement implements gregtech.api.interfaces.IHatchElement<MTECriticalMachine> {

        DataAccess("gt.blockmachines.hatch.dataaccess.name",
            gregtech.api.metatileentity.implementations.MTEHatchDataAccess.class) {

            @Override
            public long count(MTECriticalMachine machine) {
                return machine.criticalDataHatches.size();
            }
        },
        BulkCatalyst("gt.blockmachines.hatch.catalystbulk.name",
            gregtech.api.metatileentity.implementations.MTEHatchBulkCatalystHousing.class) {

            @Override
            public long count(MTECriticalMachine machine) {
                return machine.criticalCatalystHatches.size();
            }
        };

        private final String translationKey;
        private final Class<? extends IMetaTileEntity> type;

        CriticalHatchElement(String translationKey, Class<? extends IMetaTileEntity> type) {
            this.translationKey = translationKey;
            this.type = type;
        }

        @Override
        public List<? extends Class<? extends IMetaTileEntity>> mteClasses() {
            return java.util.Collections.singletonList(type);
        }

        @Override
        public gregtech.api.util.IGTHatchAdder<? super MTECriticalMachine> adder() {
            return (machine, tile, casing) -> tile != null && type.isInstance(tile.getMetaTileEntity())
                && machine.addCriticalAuxiliaryHatch(tile, casing);
        }

        @Override
        public String getDisplayName() {
            return StatCollector.translateToLocal(translationKey);
        }

        @Override
        public String getDescriptionLangKey() {
            return translationKey;
        }
    }

    private boolean addCriticalAuxiliaryHatch(IGregTechTileEntity tile, int casing) {
        if (tile.getMetaTileEntity() instanceof gregtech.api.metatileentity.implementations.MTEHatchDataAccess hatch) {
            hatch.updateTexture(casing);
            if (!criticalDataHatches.contains(hatch)) criticalDataHatches.add(hatch);
            return true;
        }
        if (tile
            .getMetaTileEntity() instanceof gregtech.api.metatileentity.implementations.MTEHatchBulkCatalystHousing hatch) {
            hatch.updateTexture(casing);
            if (!criticalCatalystHatches.contains(hatch)) criticalCatalystHatches.add(hatch);
            return true;
        }
        return false;
    }

    public MTECriticalMachine(int id, String name, String localizedName, CriticalMachineKind kind) {
        super(id, name, localizedName);
        presetKind = kind;
        state.setLoomController(kind == null);
        state.presetKind(kind == null ? CriticalMachineKind.SUN : kind);
        registerCriticalProgress();
    }

    public MTECriticalMachine(String name, CriticalMachineKind kind) {
        super(name);
        presetKind = kind;
        state.setLoomController(kind == null);
        state.presetKind(kind == null ? CriticalMachineKind.SUN : kind);
        registerCriticalProgress();
    }

    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        return new com.miaokatze.gtsr.common.gui.MTECriticalMachineGui(this);
    }

    private void registerCriticalProgress() {
        registerEntry(
            GTSRProgressEntry
                .of(
                    "criticalConstruction",
                    "gtsr.critical.construction",
                    "%.1f%%",
                    EnumChatFormatting.YELLOW,
                    () -> constructionPercent())
                .showZero());
        registerEntry(
            GTSRProgressEntry
                .of("criticalBatch", "gtsr.critical.batch", "%.1f%%", EnumChatFormatting.GREEN, () -> batchPercent())
                .showZero());
        registerEntry(
            GTSRProgressEntry
                .of(
                    "criticalStoredEnergy",
                    "gtsr.spacetime.gui.energy",
                    "%,.0f EU",
                    EnumChatFormatting.AQUA,
                    () -> getCriticalState().getBufferedEnergy())
                .showZero());
    }

    private double constructionPercent() {
        CriticalMachineState current = getCriticalState();
        if (current.getState() == 2) return 100D;
        int total = current.getJobTotal();
        return total <= 0 ? 0D : Math.min(100D, 100D * current.getConstructionPlaced() / total);
    }

    private double batchPercent() {
        CriticalMachineState current = getCriticalState();
        return current.getBatchDuration() <= 0 ? 0D
            : Math.min(100D, 100D * current.getBatchProgress() / current.getBatchDuration());
    }

    /** Keep the saved journal in its original form. Only the scanner needs the extra construction detail. */
    private static String scannerDetail(CriticalMachineState current) {
        if (current.getState() == 2)
            return StatCollector.translateToLocal("gtsr.critical." + current.getRuntimeStatusKey());
        String message = current.getStatus();
        int world = message.lastIndexOf("，世界(");
        if (world >= 0) {
            String key = message.startsWith("玩家占用") ? "player" : message.startsWith("通道净空") ? "path" : "occupied";
            return StatCollector.translateToLocalFormatted("gtsr.critical.scan." + key, message.substring(world + 3));
        }
        if (message.startsWith("首次施工占位检查 ") || message.startsWith("等待检查区块 ")) return StatCollector
            .translateToLocalFormatted("gtsr.critical.scan.clearance", message.substring(message.lastIndexOf(' ') + 1));
        String key = switch (message) {
            case "待配置" -> "scan.configure";
            case "地基灌注中" -> "view.phase.pouring";
            case "地基热养护中" -> "view.phase.heating";
            case "地基静态养护中" -> "view.phase.curing";
            case "修复核验中" -> "ui.repair.scanning";
            case "新工程需要当前版拟态织机；旧工程仍可按原账完成或拆除" -> "scan.legacy";
            case "没有施工权限", "没有修复权限", "目标位置无施工权限，拆除暂停" -> "action.permission";
            case "施工区与已登记区域重叠" -> "scan.overlap";
            case "施工高度超出世界" -> "scan.height";
            case "修复冲突，位置被占据，请先清空对应占位，再由织机修复" -> "ui.highlight.clear_occupancy";
            case "上一工程仍有已付资源待结清", "拆除完成，请取出控制器内回收物品与流体" -> "scan.collect";
            case "拆除回收等待输出空间", "拆除等待恒星未用电量退回，请为退款提供输出空间", "拆除等待遗留发电交付，请腾出GT储能或输出空间" -> "ui.recover.dismantle_output";
            case "ME扣料结果待人工核验，任务已锁定", "施工已付边界异常，任务待人工核验" -> "runtime.uncertain";
            default -> "";
        };
        return key.isEmpty() ? "" : StatCollector.translateToLocal("gtsr.critical." + key);
    }

    @Override
    public String[] getInfoData() {
        java.util.List<String> info = new java.util.ArrayList<>(java.util.Arrays.asList(super.getInfoData()));
        CriticalMachineState current = getCriticalState();
        if (current.getGeometryVersion() == 2) info.add(StatCollector.translateToLocal("gtsr.critical.v2.shared"));
        String detail = scannerDetail(current);
        if (!detail.isEmpty()) info.add(detail);
        info.add(
            StatCollector.translateToLocal("gtsr.critical.status." + current.getState()) + " / "
                + StatCollector.translateToLocal("gtsr.critical.reason." + current.getReasonCode()));
        if (current.getState() == 1 || current.getState() == 3 || current.getState() == 4) info.add(
            StatCollector.translateToLocal("gtsr.critical.construction") + " "
                + current.getStage()
                + ": "
                + current.getConstructionPlaced()
                + "/"
                + current.getJobTotal());
        info.add(
            StatCollector.translateToLocal("gtsr.spacetime.gui.energy") + " "
                + com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil
                    .formatNumber(current.getBufferedEnergy())
                + " / "
                + com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil.formatNumber(current.energyCapacity())
                + " EU");
        return info.toArray(new String[0]);
    }

    @Override
    public void getWailaNBTData(EntityPlayerMP player, TileEntity tile, NBTTagCompound tag, World world, int x, int y,
        int z) {
        super.getWailaNBTData(player, tile, tag, world, x, y, z);
        CriticalMachineState current = getCriticalState();
        tag.setLong("energyUsage", -lEUt);
        tag.setInteger("criticalState", current.getState());
        tag.setInteger("criticalReason", current.getReasonCode());
        tag.setInteger("criticalStage", current.getStage());
        tag.setInteger("criticalJobProgress", current.getConstructionPlaced());
        tag.setInteger("criticalJobTotal", current.getJobTotal());
        tag.setLong("criticalBufferedEnergy", current.getBufferedEnergy());
        tag.setLong("criticalEnergyCapacity", current.energyCapacity());
    }

    @Override
    public void getWailaBody(ItemStack stack, java.util.List<String> tip,
        mcp.mobius.waila.api.IWailaDataAccessor accessor, mcp.mobius.waila.api.IWailaConfigHandler config) {
        super.getWailaBody(stack, tip, accessor, config);
        NBTTagCompound tag = accessor.getNBTData();
        int journal = tag.getInteger("criticalState");
        tip.add(
            StatCollector.translateToLocal("gtsr.critical.status." + journal) + " / "
                + StatCollector.translateToLocal("gtsr.critical.reason." + tag.getInteger("criticalReason")));
        if (journal == 1 || journal == 3 || journal == 4) tip.add(
            StatCollector.translateToLocal("gtsr.critical.construction") + " "
                + tag.getInteger("criticalStage")
                + ": "
                + tag.getInteger("criticalJobProgress")
                + "/"
                + tag.getInteger("criticalJobTotal"));
        tip.add(
            StatCollector.translateToLocal("gtsr.spacetime.gui.energy") + " "
                + com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil
                    .formatNumber(tag.getLong("criticalBufferedEnergy"))
                + " / "
                + com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil
                    .formatNumber(tag.getLong("criticalEnergyCapacity"))
                + " EU");
    }

    public boolean isKindSelector() {
        return presetKind == null;
    }

    public CriticalMachineKind getPresetKind() {
        return presetKind;
    }

    public CriticalMachineState getCriticalState() {
        getLocalCriticalState();
        if (isKindSelector() && state.isLoomJournalOwner()) return state;
        if (state.getGeometryVersion() == 2 && getBaseMetaTileEntity() != null) {
            IGregTechTileEntity tile = getBaseMetaTileEntity();
            if (tile.getFrontFacing() == state.getControllerFacing(isKindSelector())) {
                int partnerX = state.blockWorldX(56, isKindSelector() ? 35 : 47);
                int partnerZ = state.blockWorldZ(56, isKindSelector() ? 35 : 47);
                ForgeDirection expectedPartnerFacing = state.getControllerFacing(!isKindSelector());
                MTECriticalMachine cached = cachedPartner == null ? null : cachedPartner.get();
                if (cached != null) {
                    IGregTechTileEntity cachedTile = cached.getBaseMetaTileEntity();
                    if (cachedTile != null && !cachedTile.isDead()
                        && !(cachedTile instanceof TileEntity te && te.isInvalid())
                        && cachedTile.getWorld() == tile.getWorld()
                        && cachedTile.getXCoord() == partnerX
                        && cachedTile.getYCoord() == tile.getYCoord()
                        && cachedTile.getZCoord() == partnerZ
                        && cachedTile.getFrontFacing() == expectedPartnerFacing
                        && cached.isKindSelector() != isKindSelector()
                        && cached.getLocalCriticalState()
                            .getGeometryVersion() == 2) {
                        CriticalMachineState other = resolvePartnerState(cached);
                        if (other != null) return other;
                    }
                    cachedPartner = null;
                }
                if (tile.getWorld()
                    .getChunkProvider()
                    .chunkExists(partnerX >> 4, partnerZ >> 4)
                    && tile.getWorld()
                        .getTileEntity(partnerX, tile.getYCoord(), partnerZ) instanceof IGregTechTileEntity gt
                    && gt.getFrontFacing() == expectedPartnerFacing
                    && gt.getMetaTileEntity() instanceof MTECriticalMachine partner
                    && partner.isKindSelector() != isKindSelector()
                    && partner.getLocalCriticalState()
                        .getGeometryVersion() == 2) {
                    CriticalMachineState other = resolvePartnerState(partner);
                    if (other != null) {
                        cachedPartner = new java.lang.ref.WeakReference<>(partner);
                        return other;
                    }
                }
            }
        }
        return state;
    }

    private CriticalMachineState resolvePartnerState(MTECriticalMachine partner) {
        CriticalMachineState other = partner.getLocalCriticalState();
        if (isKindSelector() && !state.isLoomJournalOwner()
            && CriticalMachineState.supportsV2Kind(partner.getPresetKind())) return other;
        if (!isKindSelector() && other.isLoomJournalOwner()
            && other.getKind() == presetKind
            && state.isLoomOwnedMainOf(other)) return other;
        return null;
    }

    /** Local state owns persistence only on a journal host; linked main controllers are passive proxies. */
    public CriticalMachineState getLocalCriticalState() {
        if (getBaseMetaTileEntity() instanceof TileEntity tile) state.bindHost(tile);
        return state;
    }

    /** Never treat an unloaded or merely turned journal owner as an orphan. No copied task is reset. */
    public boolean canRemoveOrphanedMain(net.minecraft.entity.player.EntityPlayer player) {
        CriticalMachineState local = getLocalCriticalState();
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        if (tile == null || !local.canRemoveOrphanedMain(player) || getCriticalState() != local) return false;
        int x = local.blockWorldX(56, 47), z = local.blockWorldZ(56, 47);
        if (!tile.getWorld()
            .getChunkProvider()
            .chunkExists(x >> 4, z >> 4)) return false;
        if (tile.getWorld()
            .getTileEntity(x, tile.getYCoord(), z) instanceof IGregTechTileEntity gt
            && gt.getMetaTileEntity() instanceof MTECriticalMachine partner
            && partner.isKindSelector()
            && local.isLoomOwnedMainOf(partner.getLocalCriticalState())) return false;
        return true;
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity tile) {
        return new MTECriticalMachine(mName, presetKind);
    }

    @Override
    protected com.gtnewhorizon.structurelib.alignment.IAlignmentLimits getInitialAlignmentLimits() {
        return (direction, rotation, flip) -> direction.offsetY == 0 && direction != ForgeDirection.UNKNOWN
            && rotation == com.gtnewhorizon.structurelib.alignment.enumerable.Rotation.NORMAL
            && flip == com.gtnewhorizon.structurelib.alignment.enumerable.Flip.NONE;
    }

    /** Both native declarations describe the same rotated region from their respective controller fronts. */
    @Override
    public com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing getExtendedFacing() {
        if (state == null) return com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing.DEFAULT;
        return com.miaokatze.gtsr.common.critical.CriticalStructureAlignment
            .facing(getLocalCriticalState().getStructureFacing(), isKindSelector() || state.getGeometryVersion() != 2);
    }

    @Override
    public IStructureDefinition<MTECriticalMachine> getStructureDefinition() {
        return CriticalStructures.definition(this);
    }

    /** Use GT's declaration entry point so StructureLib-aware tools can capture the piece and offsets. */
    public boolean buildCriticalPiece(String piece, ItemStack trigger, boolean hintsOnly, int a, int b, int c) {
        return buildPiece(piece, trigger, hintsOnly, a, b, c);
    }

    public int survivalBuildCriticalPiece(String piece, ItemStack trigger, int a, int b, int c, int budget,
        com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment environment) {
        return survivalBuildPiece(piece, trigger, a, b, c, budget, environment, false);
    }

    @Override
    public void construct(ItemStack stack, boolean hintsOnly) {
        CriticalStructures.construct(this, stack, hintsOnly);
    }

    /** BlockRenderer repeats survival callbacks until its DummyWorld receives no writes. */
    public void constructPreview(ItemStack trigger) {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        if (tile == null || !CriticalStructures.isPreviewWorld(tile.getWorld())) return;
        CriticalMachineState current = getCriticalState();
        NBTTagCompound selection = current.getConfiguration()
            .write();
        selection.setInteger("previewTriggerCount", trigger == null ? 0 : trigger.stackSize);
        selection.setInteger("previewControllerZ", current.getControllerZ());
        World world = tile.getWorld();
        if (world == previewWorld && selection.equals(previewSelection)) return;
        CriticalStructures.construct(this, trigger, false);
        previewWorld = world;
        previewSelection = selection;
    }

    @Override
    public int survivalConstruct(ItemStack stack, int budget,
        com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment environment) {
        return CriticalStructures.survivalConstruct(this, stack, budget, environment);
    }

    @Override
    public void onFirstTick(IGregTechTileEntity tile) {
        super.onFirstTick(tile);
        hatchesDirty = true;
    }

    @Override
    public void checkMachine(IGregTechTileEntity tile, ItemStack stack, List<StructureError> errors) {
        hatchesDirty = true;
        CriticalMachineState current = getCriticalState();
        boolean loomLoaded = current.areLoomChunksLoaded();
        // Keep explicit/native GT checks authoritative, including their hatch registration transaction.
        boolean loomValid = current.getState() == 2 && !current.isStructureValidated() ? isLoomStructureValid()
            : forceLoomStructureCheck();
        boolean physicalPending = current.getState() != 0 && !current.areStructureChunksLoaded();
        boolean targetPending = current.getState() == 2 && !current.isStructureValidated();
        boolean nativePending = current.areLoomNativeTilesPending();
        if (current.hasKnownStructureDamage() || loomLoaded && !nativePending && !isLoomGeometryValid())
            GtsrStructureRecovery.confirmedDamage(this);
        else if (!loomLoaded || nativePending || physicalPending || targetPending)
            GtsrStructureRecovery.markUnknown(this);
        if (!loomValid || !current.isFabricationHostValid() || physicalPending || targetPending)
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
    }

    @Override
    public void clearHatches() {
        super.clearHatches();
        criticalDataHatches.clear();
        criticalCatalystHatches.clear();
        // GT structure checks can clear the lists without changing any port's TileEntity identity.
        hatchesDirty = true;
        meSnapshotTick = Long.MIN_VALUE;
    }

    private static long hatchLayoutRevision(CriticalMachineState current) {
        long rev = current.getState() & 0xFFL;
        rev = (rev << 8) | (current.getGeometryVersion() & 0xFFL);
        rev = (rev << 16) | (current.getV2LayoutRevision() & 0xFFFFL);
        rev = (rev << 1) | (current.isLoomJournalOwner() ? 1L : 0L);
        rev = (rev << 8) | (current.getConfiguration().kind.ordinal() & 0xFFL);
        return 31 * rev + current.portRevision();
    }

    private void discoverHatches(boolean force) {
        CriticalMachineState current = getCriticalState();
        if (current.getWorldObj() == null) return;
        long now = current.getWorldObj()
            .getTotalWorldTime();
        long revision = hatchLayoutRevision(current);
        boolean sameOwner = hatchDiscoveryOwner == current;
        if (!SteadyStateGates.shouldRunHatchDiscoveryPostConstruction(
            force,
            hatchesDirty,
            sameOwner,
            hatchDiscoveryRevision,
            revision,
            hatchDiscoveryTick,
            now,
            current.getState(),
            current.isStructureValidated(),
            GtsrStructureRecovery.isRecovering(this),
            cachedResourcePorts != null)) {
            return;
        }
        boolean layoutChanged = !sameOwner || hatchDiscoveryRevision != revision;
        hatchDiscoveryTick = now;
        hatchDiscoveryOwner = current;
        hatchDiscoveryRevision = revision;
        if (force || hatchesDirty || layoutChanged || cachedResourcePorts == null || current.getState() != 2) {
            cachedResourcePorts = current.getResourceHatchPorts();
        }
        portProbeScratch.clear();
        for (int i = 0, n = cachedResourcePorts.size(); i < n; i++) {
            CriticalGeometry.Voxel port = cachedResourcePorts.get(i);
            portProbeScratch.put(port.positionKey(), current.findStandardHatch(port));
        }
        boolean changed = portProbeScratch.size() != portSnapshot.size();
        if (!changed) {
            for (java.util.Map.Entry<Long, TileEntity> entry : portProbeScratch.entrySet()) {
                if (!portSnapshot.containsKey(entry.getKey()) || portSnapshot.get(entry.getKey()) != entry.getValue()) {
                    changed = true;
                    break;
                }
            }
        }
        if (!force && !hatchesDirty && !changed) return;
        clearHatches();
        meSnapshotTick = Long.MIN_VALUE;
        portSnapshot.clear();
        portSnapshot.putAll(portProbeScratch);
        for (TileEntity tile : portSnapshot.values()) if (tile instanceof IGregTechTileEntity gt
            && gt.getMetaTileEntity() instanceof gregtech.api.metatileentity.implementations.MTEHatchDataAccess data
            && !criticalDataHatches.contains(data)) criticalDataHatches.add(data);
        for (TileEntity tile : portSnapshot.values()) if (tile instanceof IGregTechTileEntity gt && gt
            .getMetaTileEntity() instanceof gregtech.api.metatileentity.implementations.MTEHatchBulkCatalystHousing catalyst
            && !criticalCatalystHatches.contains(catalyst)) criticalCatalystHatches.add(catalyst);
        for (TileEntity tile : portSnapshot.values())
            if (CriticalMachineState.isStandardHatchHost(tile) && tile instanceof IGregTechTileEntity gt)
                if (!addExoticEnergyInputToMachineList(
                    gt,
                    CriticalControllerTextures.casingIndex(current.getGeometryVersion() == 2))
                    && !addEnergyInputToMachineList(
                        gt,
                        CriticalControllerTextures.casingIndex(current.getGeometryVersion() == 2))
                    && !addDynamoToMachineList(
                        gt,
                        CriticalControllerTextures.casingIndex(current.getGeometryVersion() == 2))
                    && !addExoticDynamoToMachineList(
                        gt,
                        CriticalControllerTextures.casingIndex(current.getGeometryVersion() == 2)))
                    addToMachineList(gt, CriticalControllerTextures.casingIndex(current.getGeometryVersion() == 2));
        hatchesDirty = false;
    }

    @Override
    public void onPostTick(IGregTechTileEntity tile, long tick) {
        super.onPostTick(tile, tick);
        if (!tile.isServerSide()) return;
        CriticalMachineState current = getCriticalState();
        if (getLocalCriticalState().getGeometryVersion() == 2) {
            byte light = 4;
            if (tile instanceof gregtech.api.metatileentity.BaseMetaTileEntity base && base.getLightValue() != light)
                base.setLightValue(light);
        }
        discoverHatches(false);
        if (current != state || state.isLoomOwnedMain()) {
            refreshNativeStructure(current, tile);
            boolean desiredActive = current != state && current.isWorking();
            if (SteadyStateGates.shouldUpdateActive(tile.isActive(), desiredActive)) {
                tile.setActive(desiredActive);
            }
            return;
        }
        energySpentThisTick = 0;
        energyEmittedThisTick = 0;
        dynamoPacketsSpentThisTick = 0;
        if (!hatchEnergySpent.isEmpty()) hatchEnergySpent.clear();
        if (!dynamoPacketsSpent.isEmpty()) dynamoPacketsSpent.clear();
        current.updateEntity();
        chargeBattery();
        refreshNativeStructure(current, tile);
        exportHatchResources();
        syncNativeMachineDisplay(current);
        boolean desiredActive = current.isWorking();
        if (SteadyStateGates.shouldUpdateActive(tile.isActive(), desiredActive)) {
            tile.setActive(desiredActive);
        }
    }

    /** Passive mains observe the journal's formation changes without waiting for a neighbour update. */
    private void refreshNativeStructure(CriticalMachineState current, IGregTechTileEntity tile) {
        if (previousJournalState != current.getState()
            || previousCanonicalValidation != current.isStructureValidated()) {
            previousJournalState = current.getState();
            previousCanonicalValidation = current.isStructureValidated();
            checkStructure(true, tile);
        }
    }

    /** The critical journal is the sole processing engine; GT still owns structure and host lifecycle. */
    @Override
    protected void runMachine(IGregTechTileEntity tile, long tick) {
        // Native recipe processing must never consume the display-only progress/EU fields below.
    }

    private void syncNativeMachineDisplay(CriticalMachineState current) {
        boolean construction = current.getState() == 1 || current.getState() == 4;
        // GT uses max progress > 0 as its lifecycle activity flag, not merely as an informational duration.
        // Paused journal progress is retained without activating native leases or sounds.
        mProgresstime = !current.isWorking() ? 0
            : construction ? current.getConstructionElapsedTicks() : current.getBatchProgress();
        mMaxProgresstime = !current.isWorking() ? 0
            : construction ? current.getConstructionDurationTicks() : current.getBatchDuration();
        lEUt = energyEmittedThisTick - energySpentThisTick;
        mEUt = (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, lEUt));
        mEfficiency = current.isWorking() || lEUt != 0L ? 10000 : 0;
        if (current.isWorking()) mLastWorkingTick = mTotalRunTime;
        // Structure validity and maintenance bits remain the result of GT's real checks.
        int nextKind = SteadyStateGates.displayResultKind(current.getReasonCode(), current.isWorking());
        long nextEu = nextKind == SteadyStateGates.RESULT_INSUFFICIENT_POWER ? current.getBatchEuPerTick() : 0L;
        if (SteadyStateGates.shouldUpdateDisplayResult(lastDisplayResultKind, lastDisplayResultEu, nextKind, nextEu)) {
            lastDisplayResultKind = nextKind;
            lastDisplayResultEu = nextEu;
            setCheckRecipeResult(
                nextKind == SteadyStateGates.RESULT_INSUFFICIENT_POWER
                    ? gregtech.api.recipe.check.CheckRecipeResultRegistry.insufficientPower(nextEu)
                    : nextKind == SteadyStateGates.RESULT_SUCCESSFUL
                        ? gregtech.api.recipe.check.CheckRecipeResultRegistry.SUCCESSFUL
                        : gregtech.api.recipe.check.CheckRecipeResultRegistry.NONE);
        }
    }

    @Override
    protected boolean supportsCraftingMEBuffer() {
        return false;
    }

    @Override
    public boolean getDefaultHasMaintenanceChecks() {
        return false;
    }

    @Override
    public void stopMachine(gregtech.api.util.shutdown.ShutDownReason reason) {
        boolean allowed = getBaseMetaTileEntity() != null && getBaseMetaTileEntity().isAllowedToWork();
        preserveBatchDuringStructureStop = allowed
            && reason == gregtech.api.util.shutdown.ShutDownReasonRegistry.STRUCTURE_INCOMPLETE;
        try {
            super.stopMachine(reason);
            lastDisplayResultKind = Integer.MIN_VALUE;
            lastDisplayResultEu = Long.MIN_VALUE;
            // Keep monitoring and player repair recovery alive after either loom or target damage.
            if (preserveBatchDuringStructureStop) getBaseMetaTileEntity().enableWorking();
        } finally {
            preserveBatchDuringStructureStop = false;
        }
    }

    public boolean isStructureStopInProgress() {
        return preserveBatchDuringStructureStop;
    }

    @Override
    public void onDisableWorking() {
        super.onDisableWorking();
        if (presetKind == CriticalMachineKind.SOLAR && !preserveBatchDuringStructureStop)
            getCriticalState().updateSolarPowerDemand();
    }

    public boolean isLoomValidationPending() {
        MTECriticalMachine owner = loomValidationOwner();
        return owner != this ? owner.isLoomValidationPending() : loomValidationPending;
    }

    public boolean isLoomStructureValid() {
        MTECriticalMachine owner = loomValidationOwner();
        if (owner != this) return owner.isLoomStructureValid();
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        if (tile == null) return false;
        if (loomValidationTick == Long.MIN_VALUE) return forceLoomStructureCheck();
        if (loomValidationPending) {
            long now = tile.getWorld()
                .getTotalWorldTime();
            if (now - loomValidationTick >= 20) {
                loomValidationTick = now;
                CriticalMachineState current = getCriticalState();
                // Probe only known port/chunk availability while waiting; never repeat an unknown full scan.
                if (current.areLoomChunksLoaded() && !current.areLoomNativeTilesPending())
                    return forceLoomStructureCheck();
            }
            return false;
        }
        return loomStructureValid;
    }

    /** Indexed dependency events revoke cached evidence; ordinary stable ticks perform no loom geometry scan. */
    public void invalidateLoomValidation(boolean geometry) {
        MTECriticalMachine owner = loomValidationOwner();
        if (owner != this) {
            owner.invalidateLoomValidation(geometry);
            return;
        }
        hatchesDirty = true;
        if (geometry) {
            loomValidationTick = Long.MIN_VALUE;
            loomGeometryValid = loomStructureValid = false;
        }
    }

    @Override
    public void onMachineBlockUpdate() {
        // Our journal receives exact chunk writes and tile lifecycle events. GT's recursive
        // neighbour notice has no source position. Preserve native startup and explicit checks.
        if (!getCriticalState().hasStructureWatch()) super.onMachineBlockUpdate();
    }

    public boolean forceLoomStructureCheck() {
        MTECriticalMachine owner = loomValidationOwner();
        if (owner != this) return owner.forceLoomStructureCheck();
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        if (tile == null) return false;
        loomValidationTick = tile.getWorld()
            .getTotalWorldTime();
        if (!getCriticalState().areLoomChunksLoaded() || getCriticalState().areLoomNativeTilesPending()) {
            GtsrStructureRecovery.markUnknown(this);
            loomValidationPending = true;
            loomGeometryValid = loomStructureValid = false;
            return false;
        }
        loomValidationPending = false;
        clearHatches();
        loomGeometryValid = com.miaokatze.gtsr.common.critical.CriticalLoomStructure.validateGeometry(this);
        loomValidationPending = !loomGeometryValid && getCriticalState().areLoomNativeTilesPending();
        if (loomValidationPending) GtsrStructureRecovery.markUnknown(this);
        loomStructureValid = loomGeometryValid
            && com.miaokatze.gtsr.common.critical.CriticalLoomStructure.validateInterfaces(this);
        discoverHatches(true);
        if (tile.isServerSide() && getCriticalState() == state)
            com.miaokatze.gtsr.common.critical.CriticalRenderAnchors.ensure(state, loomGeometryValid);
        return loomStructureValid;
    }

    private MTECriticalMachine loomValidationOwner() {
        CriticalMachineState current = getCriticalState();
        return current != state && current.getHost() instanceof IGregTechTileEntity tile
            && tile.getMetaTileEntity() instanceof MTECriticalMachine machine ? machine : this;
    }

    /** Only the current owner can reuse a positive verdict. Cold or pending owners must recheck their ports. */
    public boolean hasCachedLoomGeometry(CriticalMachineState expected) {
        return state == expected && loomGeometryValid
            && !loomValidationPending
            && loomValidationTick != Long.MIN_VALUE
            && getCriticalState() == expected;
    }

    public boolean isLoomGeometryValid() {
        MTECriticalMachine owner = loomValidationOwner();
        if (owner != this) return owner.isLoomGeometryValid();
        isLoomStructureValid();
        return loomGeometryValid;
    }

    public boolean applyConstructionDebug(net.minecraft.entity.player.EntityPlayer player, int requirements, int speed,
        boolean ignoreEnergy) {
        return getCriticalState().applyConstructionDebug(player, requirements, speed, ignoreEnergy);
    }

    public boolean resetConstructionDebug(net.minecraft.entity.player.EntityPlayer player) {
        return getCriticalState().resetConstructionDebug(player);
    }

    public int getConstructionDebugRequirements() {
        return getCriticalState().getConstructionDebugRequirements();
    }

    public int getConstructionDebugSpeed() {
        return getCriticalState().getConstructionDebugSpeed();
    }

    public boolean getConstructionDebugIgnoreEnergy() {
        return getCriticalState().getConstructionDebugIgnoreEnergy();
    }

    @Override
    public boolean checkRecipe(ItemStack stack) {
        return false;
    }

    public long availableCriticalEnergy() {
        long total = getBaseMetaTileEntity() == null ? 0 : getBaseMetaTileEntity().getStoredEU();
        for (int i = 0, n = mExoticEnergyHatches.size(); i < n; i++) {
            MTEHatch hatch = mExoticEnergyHatches.get(i);
            if (hatch.isValid()) {
                long stored = hatch.getBaseMetaTileEntity()
                    .getStoredEU();
                total = total > Long.MAX_VALUE - stored ? Long.MAX_VALUE : total + stored;
            }
        }
        for (int i = 0, n = mEnergyHatches.size(); i < n; i++) {
            MTEHatch hatch = mEnergyHatches.get(i);
            if (hatch.isValid()) {
                long stored = hatch.getBaseMetaTileEntity()
                    .getStoredEU();
                total = total > Long.MAX_VALUE - stored ? Long.MAX_VALUE : total + stored;
            }
        }
        return total;
    }

    private void refreshCriticalMESnapshot() {
        long now = getBaseMetaTileEntity().getWorld()
            .getTotalWorldTime();
        if (meSnapshotTick != Long.MIN_VALUE && now - meSnapshotTick < 20) return;
        meSnapshotTick = now;
        meItemsSnapshot = com.miaokatze.gtsr.common.critical.CriticalNativeMEFunding.snapshotItems(mInputBusses);
        meFluidsSnapshot = CriticalNativeMEFunding.snapshotFluids(mInputHatches, null);
    }

    public ItemStack[] criticalMEItemsSnapshot() {
        refreshCriticalMESnapshot();
        return meItemsSnapshot;
    }

    public FluidStack[] criticalMEFluidsSnapshot() {
        refreshCriticalMESnapshot();
        return meFluidsSnapshot;
    }

    public List<MTEHatchInput> getCriticalInputHatches() {
        return java.util.Collections.unmodifiableList(mInputHatches);
    }

    public java.util.List<gregtech.common.tileentities.machines.IDualInputHatch> getCriticalDualInputHatches() {
        return new java.util.ArrayList<>(mDualInputHatches);
    }

    public java.util.List<gregtech.api.metatileentity.implementations.MTEHatchInputBus> getCriticalInputBusses() {
        return java.util.Collections.unmodifiableList(mInputBusses);
    }

    public java.util.List<gregtech.api.metatileentity.implementations.MTEHatchOutput> getCriticalOutputHatches() {
        return java.util.Collections.unmodifiableList(mOutputHatches);
    }

    public java.util.List<gregtech.api.metatileentity.implementations.MTEHatchOutputBus> getCriticalOutputBusses() {
        return java.util.Collections.unmodifiableList(mOutputBusses);
    }

    public java.util.List<gregtech.api.util.GTRecipe.RecipeAssemblyLine> criticalAssemblyRecipes() {
        java.util.Set<gregtech.api.util.GTRecipe.RecipeAssemblyLine> recipes = java.util.Collections
            .newSetFromMap(new java.util.IdentityHashMap<>());
        for (gregtech.api.metatileentity.implementations.MTEHatchDataAccess hatch : criticalDataHatches)
            if (hatch.isValid()) recipes.addAll(hatch.getAssemblyLineRecipes());
        return new java.util.ArrayList<>(recipes);
    }

    public long criticalRecipeVoltage() {
        long voltage = 0;
        for (int i = 0, n = mExoticEnergyHatches.size(); i < n; i++) {
            MTEHatch hatch = mExoticEnergyHatches.get(i);
            if (hatch.isValid()) voltage = Math.max(voltage, hatch.maxEUInput());
        }
        for (int i = 0, n = mEnergyHatches.size(); i < n; i++) {
            MTEHatch hatch = mEnergyHatches.get(i);
            if (hatch.isValid()) voltage = Math.max(voltage, hatch.maxEUInput());
        }
        return voltage;
    }

    public long criticalRecipePower() {
        return Math.min(
            Math.max(0L, criticalEnergyTickCap() - energySpentThisTick),
            gregtech.api.util.GTUtility.addSafe(getBaseMetaTileEntity().getStoredEU(), availableHatchEnergyThisTick()));
    }

    public static long criticalEnergyTickCap() {
        return com.miaokatze.gtsr.common.critical.CriticalTier.T3.recipeVoltage() * 16L;
    }

    /** Canonical physical host identity; construction permission owner is intentionally unrelated. */
    public com.miaokatze.gtsr.common.critical.CriticalStellarRuntime.PowerPort criticalStellarPowerPort() {
        return new com.miaokatze.gtsr.common.critical.CriticalStellarRuntime.PowerPort() {

            @Override
            public long available() {
                return criticalRecipePower();
            }

            @Override
            public com.miaokatze.gtsr.common.critical.CriticalEnergyDebit debit(long requested) {
                return debitCriticalEnergy(requested);
            }

            @Override
            public long refund(long requested) {
                // This callback is used only while settling a prepaid local refund, never for generation.
                // Even with a full buffer (accepted=0), existing stored EU can drain through real dynamos.
                return emitCriticalEnergy(requested);
            }

            @Override
            public boolean burnHelium3(long requested, java.util.function.LongConsumer confirmed) {
                if (requested <= 0L) return true;
                FluidStack helium = gregtech.api.enums.Materials.Helium3.getGas(1);
                if (helium == null) return true;
                long remaining = requested;
                java.util.Set<gregtech.api.metatileentity.implementations.MTEHatchInput> seen = null;
                for (int i = 0, n = mInputHatches.size(); i < n && remaining > 0L; i++) {
                    gregtech.api.metatileentity.implementations.MTEHatchInput hatch = mInputHatches.get(i);
                    if (hatch == null || !hatch.isValid()) continue;
                    if (n > 1) {
                        if (seen == null) seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
                        if (!seen.add(hatch)) continue;
                    }
                    if (hatch instanceof com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalInputME critical) {
                        for (int slot = 0; slot < gregtech.common.tileentities.machines.MTEHatchInputME.SLOT_COUNT
                            && remaining > 0L; slot++) {
                            com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.LongFluidSource source = critical
                                .getLongInputSource(slot);
                            if (source == null) continue;
                            FluidStack proto = source.prototype();
                            if (proto == null || !proto.isFluidEqual(helium)) continue;
                            long avail = source.available();
                            if (avail <= 0L) continue;
                            long take = Math.min(remaining, avail);
                            long actual = source.extract(take, true);
                            if (actual < 0L || actual > take) return false;
                            if (actual > 0L) {
                                confirmed.accept(actual);
                                remaining -= actual;
                            }
                        }
                    } else if (hatch instanceof gregtech.common.tileentities.machines.MTEHatchInputME me) {
                        if (!me.isAllowedToWork()) continue;
                        int want = (int) Math.min(remaining, Integer.MAX_VALUE);
                        FluidStack drained = me.drain(ForgeDirection.UNKNOWN, new FluidStack(helium, want), true);
                        if (drained != null && drained.amount > 0) {
                            if (!drained.isFluidEqual(helium) || drained.amount > want) return false;
                            confirmed.accept(drained.amount);
                            remaining -= drained.amount;
                        }
                    } else if (!(hatch instanceof gregtech.common.tileentities.machines.IRecipeProcessingAwareHatch)) {
                        int want = (int) Math.min(remaining, Integer.MAX_VALUE);
                        FluidStack drained = hatch.drain(ForgeDirection.UNKNOWN, new FluidStack(helium, want), true);
                        if (drained != null && drained.amount > 0) {
                            if (!drained.isFluidEqual(helium) || drained.amount > want) return false;
                            confirmed.accept(drained.amount);
                            remaining -= drained.amount;
                        }
                    }
                }
                if (remaining > 0L && !mDualInputHatches.isEmpty()) {
                    java.util.List<com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.Input> inputs = com.miaokatze.gtsr.common.critical.CriticalEnergyPorts
                        .snapshot(MTECriticalMachine.this);
                    java.math.BigInteger amount = com.miaokatze.gtsr.common.critical.CriticalEnergyPorts
                        .total(inputs, helium)
                        .min(java.math.BigInteger.valueOf(remaining));
                    com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.DebitResult receipt = com.miaokatze.gtsr.common.critical.CriticalEnergyPorts
                        .debitConfirmed(
                            com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.take(inputs, helium, amount),
                            (source, actual) -> confirmed.accept(actual));
                    return !receipt.uncertain;
                }
                return true;
            }

            @Override
            public long emitHeliumPlasma(long requested) {
                if (requested <= 0) return 0;
                com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.OutputPlan plan = stellarPlasmaOutput(requested);
                if (plan != null) {
                    plan.commit();
                    return requested;
                }
                if (requested == 1 || stellarPlasmaOutput(1) == null) return 0;
                // A native ME hatch can free space during a recipe check, so keep the original upper bound.
                long low = 1, high = requested;
                while (low < high) {
                    long distance = high - low;
                    long middle = low + distance / 2 + distance % 2;
                    if (stellarPlasmaOutput(middle) != null) low = middle;
                    else high = middle - 1;
                }
                plan = stellarPlasmaOutput(low);
                if (plan == null) return 0;
                plan.commit();
                return low;
            }

            @Override
            public String identity() {
                IGregTechTileEntity base = getBaseMetaTileEntity();
                return base.getWorld().provider.dimensionId + ":"
                    + base.getXCoord()
                    + ":"
                    + base.getYCoord()
                    + ":"
                    + base.getZCoord();
            }

            @Override
            public void changed() {
                getBaseMetaTileEntity().markDirty();
            }
        };
    }

    private com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.OutputPlan stellarPlasmaOutput(long litres) {
        return com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.outputs(
            this,
            java.util.Collections.singletonList(
                new com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.FluidAmount(
                    gregtech.api.enums.Materials.Helium.getPlasma(1),
                    java.math.BigInteger.valueOf(litres))),
            new ItemStack[0]);
    }

    public boolean hasCriticalStellarRefundOutput() {
        for (MTEHatchDynamo hatch : mDynamoHatches) if (hatch.isValid() && hatch.maxEUOutput() > 0
            && hatch.maxEUOutput() <= Integer.MAX_VALUE
            && hatch.maxAmperesOut() > 0) return true;
        return false;
    }

    public ItemStack[] criticalRecipeItemsSnapshot() {
        java.util.List<ItemStack> items = new java.util.ArrayList<>();
        java.util.Collections.addAll(items, criticalPhysicalItemsSnapshot());
        java.util.Collections.addAll(items, criticalMEItemsSnapshot());
        if (getCriticalState().getKind() == CriticalMachineKind.PROCESSING
            && com.miaokatze.gtsr.common.critical.CriticalProcessingModes.selected(getCriticalState())
                .equals(GTVersionCompat.requireGppRecipeMap("quantumForceTransformerRecipes").unlocalizedName))
            for (gregtech.api.metatileentity.implementations.MTEHatchBulkCatalystHousing hatch : criticalCatalystHatches)
                if (hatch.isValid() && hatch.getItemStack() != null && hatch.getItemCount() > 0) {
                    ItemStack catalyst = hatch.getItemStack()
                        .copy();
                    catalyst.stackSize = hatch.getItemCount();
                    items.add(catalyst);
                }
        java.util.Set<gregtech.api.metatileentity.implementations.MTEHatchInputBus> seen = java.util.Collections
            .newSetFromMap(new java.util.IdentityHashMap<>());
        for (gregtech.api.metatileentity.implementations.MTEHatchInputBus bus : mInputBusses)
            if (bus.isValid() && seen.add(bus)) {
                int circuitSlot = bus instanceof gregtech.api.metatileentity.implementations.MTEHatchInputBusDebug
                    ? bus.getSizeInventory() - 1
                    : bus.getCircuitSlot();
                if (circuitSlot < 0) continue;
                ItemStack circuit = bus.getStackInSlot(circuitSlot);
                if (circuit != null) items.add(circuit.copy());
            }
        return items.toArray(new ItemStack[0]);
    }

    public ItemStack[] criticalPhysicalItemsSnapshot() {
        return com.miaokatze.gtsr.common.critical.CriticalHatchFunding.snapshotItems(mInputBusses);
    }

    public FluidStack[] criticalPhysicalFluidsSnapshot() {
        return com.miaokatze.gtsr.common.critical.CriticalHatchFunding.snapshotFluids(mInputHatches);
    }

    public String getCriticalInputOverviewForGui() {
        StringBuilder text = new StringBuilder();
        for (ItemStack stack : criticalPhysicalItemsSnapshot())
            appendInputOverview(text, stack.getDisplayName(), java.math.BigInteger.valueOf(stack.stackSize));
        java.util.List<com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.Input> fluidInputs = com.miaokatze.gtsr.common.critical.CriticalEnergyPorts
            .snapshot(this);
        for (com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.FluidAmount fluid : com.miaokatze.gtsr.common.critical.CriticalEnergyPorts
            .quantities(fluidInputs, false)) appendInputOverview(text, fluid.fluid.getLocalizedName(), fluid.amount);
        for (ItemStack stack : criticalMEItemsSnapshot())
            appendInputOverview(text, "ME: " + stack.getDisplayName(), java.math.BigInteger.valueOf(stack.stackSize));
        for (com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.FluidAmount fluid : com.miaokatze.gtsr.common.critical.CriticalEnergyPorts
            .quantities(fluidInputs, true))
            appendInputOverview(text, "ME: " + fluid.fluid.getLocalizedName(), fluid.amount);
        return text.length() == 0 ? "\u2014" : text.toString();
    }

    public String getCriticalOutputOverviewForGui() {
        StringBuilder text = new StringBuilder();
        for (gregtech.api.metatileentity.implementations.MTEHatchOutputBus bus : mOutputBusses) {
            if (!bus.isValid()) continue;
            for (int slot = 0; slot < bus.getSizeInventory(); slot++) {
                ItemStack stack = bus.getStackInSlot(slot);
                if (stack != null && stack.stackSize > 0)
                    appendInputOverview(text, stack.getDisplayName(), stack.stackSize);
            }
        }
        for (gregtech.api.metatileentity.implementations.MTEHatchOutput hatch : mOutputHatches) {
            if (!hatch.isValid()) continue;
            for (net.minecraftforge.fluids.FluidTankInfo tank : hatch.getTankInfo(ForgeDirection.UNKNOWN))
                if (tank != null && tank.fluid != null && tank.fluid.amount > 0)
                    appendInputOverview(text, tank.fluid.getLocalizedName(), tank.fluid.amount);
        }
        return text.length() == 0 ? "\u2014" : text.toString();
    }

    /** Read-only output descriptors for receiving-client localization. */
    public ItemStack[] criticalOutputItemsSnapshot() {
        java.util.List<ItemStack> result = new java.util.ArrayList<>();
        for (gregtech.api.metatileentity.implementations.MTEHatchOutputBus bus : mOutputBusses) {
            if (!bus.isValid()) continue;
            for (int slot = 0; slot < bus.getSizeInventory(); slot++) {
                ItemStack stack = bus.getStackInSlot(slot);
                if (stack != null && stack.stackSize > 0) result.add(stack.copy());
            }
        }
        return result.toArray(new ItemStack[0]);
    }

    public net.minecraftforge.fluids.FluidStack[] criticalOutputFluidsSnapshot() {
        java.util.List<net.minecraftforge.fluids.FluidStack> result = new java.util.ArrayList<>();
        for (gregtech.api.metatileentity.implementations.MTEHatchOutput hatch : mOutputHatches) {
            if (!hatch.isValid()) continue;
            for (net.minecraftforge.fluids.FluidTankInfo tank : hatch.getTankInfo(ForgeDirection.UNKNOWN))
                if (tank != null && tank.fluid != null && tank.fluid.amount > 0) result.add(tank.fluid.copy());
        }
        return result.toArray(new net.minecraftforge.fluids.FluidStack[0]);
    }

    private static void appendInputOverview(StringBuilder text, String name, int amount) {
        appendInputOverview(text, name, java.math.BigInteger.valueOf(amount));
    }

    private static void appendInputOverview(StringBuilder text, String name, java.math.BigInteger amount) {
        if (text.length() >= 2048) return;
        if (text.length() > 0) text.append('\n');
        text.append(name)
            .append(" x ")
            .append(amount);
    }

    public CriticalNativeMEFunding.Result fundCriticalHatchInputs(ItemStack[] items, FluidStack[] fluids,
        CriticalStellarBatch fusion) {
        CriticalNativeMEFunding.Result result = fusion == null
            ? com.miaokatze.gtsr.common.critical.CriticalHatchFunding
                .fund(this, mInputBusses, mInputHatches, items, fluids)
            : fusion.fund(this);
        meSnapshotTick = Long.MIN_VALUE;
        return result;
    }

    public boolean canConsumeCriticalEnergy(long amount) {
        long budget = com.miaokatze.gtsr.common.critical.CriticalTier.T3.recipeVoltage() * 16L;
        long buffered = getBaseMetaTileEntity() == null ? 0L : getBaseMetaTileEntity().getStoredEU();
        return amount >= 0 && amount <= budget - energySpentThisTick
            && amount <= gregtech.api.util.GTUtility.addSafe(buffered, availableHatchEnergyThisTick());
    }

    public com.miaokatze.gtsr.common.critical.CriticalNativeMEFunding.ItemConsumption consumeAllCriticalInputItem(
        ItemStack wanted) {
        com.miaokatze.gtsr.common.critical.CriticalNativeMEFunding.ItemConsumption result = com.miaokatze.gtsr.common.critical.CriticalHatchFunding
            .consumeAllItem(this, mInputBusses, wanted);
        meSnapshotTick = Long.MIN_VALUE;
        return result;
    }

    public boolean consumeCriticalEnergy(long amount) {
        long budget = com.miaokatze.gtsr.common.critical.CriticalTier.T3.recipeVoltage() * 16L;
        long buffered = getBaseMetaTileEntity().getStoredEU();
        if (amount < 0 || amount > budget - energySpentThisTick
            || amount > gregtech.api.util.GTUtility.addSafe(buffered, availableHatchEnergyThisTick())) return false;
        long fromBuffer = Math.min(amount, buffered);
        if (amount > fromBuffer && !drainNativeHatchEnergy(amount - fromBuffer)) return false;
        if (fromBuffer > 0) getBaseMetaTileEntity().decreaseStoredEnergyUnits(fromBuffer, false);
        energySpentThisTick += amount;
        return true;
    }

    /**
     * GT's aggregate helper ignores individual decreaseStoredEnergyUnits return values. Debit each
     * explicit tile directly and acknowledge only a successful native decrease. No speculative rollback.
     */
    public com.miaokatze.gtsr.common.critical.CriticalEnergyDebit debitCriticalEnergy(long amount) {
        if (amount < 0) throw new IllegalArgumentException("negative debit");
        long remaining = Math.min(amount, criticalRecipePower());
        long confirmed = 0;
        if (remaining == 0) return new com.miaokatze.gtsr.common.critical.CriticalEnergyDebit(amount, 0, false);
        long fromBuffer = Math.min(remaining, getBaseMetaTileEntity().getStoredEU());
        try {
            if (fromBuffer > 0) {
                if (!getBaseMetaTileEntity().decreaseStoredEnergyUnits(fromBuffer, false))
                    return new com.miaokatze.gtsr.common.critical.CriticalEnergyDebit(amount, 0, true);
                confirmed += fromBuffer;
                remaining -= fromBuffer;
                energySpentThisTick += fromBuffer;
            }
            com.miaokatze.gtsr.common.critical.CriticalEnergyDebit hatches = debitNativeHatchEnergy(remaining);
            return new com.miaokatze.gtsr.common.critical.CriticalEnergyDebit(
                amount,
                confirmed + hatches.confirmed,
                hatches.uncertain);
        } catch (RuntimeException failure) {
            return new com.miaokatze.gtsr.common.critical.CriticalEnergyDebit(amount, confirmed, true);
        }
    }

    private com.miaokatze.gtsr.common.critical.CriticalEnergyDebit debitNativeHatchEnergy(long amount) {
        long remaining = amount;
        long confirmed = 0;
        energyHatchSeenScratch.clear();
        try {
            for (int listIdx = 0; listIdx < 2 && remaining > 0; listIdx++) {
                java.util.List<? extends MTEHatch> hatches = listIdx == 0 ? mExoticEnergyHatches : mEnergyHatches;
                for (int i = 0, n = hatches.size(); i < n && remaining > 0; i++) {
                    MTEHatch hatch = hatches.get(i);
                    if (!energyHatchSeenScratch.add(hatch) || !hatch.isValid()) continue;
                    long portion = Math.min(
                        remaining,
                        Math.min(
                            nativeHatchBudget(hatch),
                            hatch.getBaseMetaTileEntity()
                                .getStoredEU()));
                    if (portion <= 0) continue;
                    // Reserve this tick's source budget even if the external call becomes uncertain.
                    hatchEnergySpent.put(hatch, hatchEnergySpent.getOrDefault(hatch, 0L) + portion);
                    energySpentThisTick += portion;
                    if (!hatch.getBaseMetaTileEntity()
                        .decreaseStoredEnergyUnits(portion, false))
                        return new com.miaokatze.gtsr.common.critical.CriticalEnergyDebit(amount, confirmed, true);
                    confirmed += portion;
                    remaining -= portion;
                }
            }
            return new com.miaokatze.gtsr.common.critical.CriticalEnergyDebit(amount, confirmed, false);
        } catch (RuntimeException failure) {
            return new com.miaokatze.gtsr.common.critical.CriticalEnergyDebit(amount, confirmed, true);
        } finally {
            energyHatchSeenScratch.clear();
        }
    }

    private long nativeHatchBudget(MTEHatch hatch) {
        long voltage = hatch.maxEUInput(), amperage = hatch.maxWorkingAmperesIn();
        long nativePower = voltage > 0 && amperage > Long.MAX_VALUE / voltage ? Long.MAX_VALUE : voltage * amperage;
        return Math.max(0L, nativePower - hatchEnergySpent.getOrDefault(hatch, 0L));
    }

    private long availableHatchEnergyThisTick() {
        long total = 0;
        energyHatchSeenScratch.clear();
        try {
            for (int listIdx = 0; listIdx < 2; listIdx++) {
                java.util.List<? extends MTEHatch> hatches = listIdx == 0 ? mExoticEnergyHatches : mEnergyHatches;
                for (int i = 0, n = hatches.size(); i < n; i++) {
                    MTEHatch hatch = hatches.get(i);
                    if (energyHatchSeenScratch.add(hatch) && hatch.isValid()) {
                        long legal = Math.min(
                            hatch.getBaseMetaTileEntity()
                                .getStoredEU(),
                            nativeHatchBudget(hatch));
                        total = gregtech.api.util.GTUtility.addSafe(total, legal);
                    }
                }
            }
        } finally {
            energyHatchSeenScratch.clear();
        }
        return total;
    }

    private boolean drainNativeHatchEnergy(long amount) {
        if (amount < 0 || availableHatchEnergyThisTick() < amount) return false;
        long remaining = amount;
        // Drain one explicit hatch at a time, so exotic hatches cannot bypass another hatch's native rate budget.
        for (MTEHatch hatch : getExoticAndNormalEnergyHatchList()) {
            if (!hatch.isValid()) continue;
            long portion = Math.min(
                remaining,
                Math.min(
                    nativeHatchBudget(hatch),
                    hatch.getBaseMetaTileEntity()
                        .getStoredEU()));
            if (portion <= 0) continue;
            if (!gregtech.api.util.ExoticEnergyInputHelper
                .drainEnergy(portion, java.util.Collections.singletonList(hatch))) return false;
            hatchEnergySpent.put(hatch, hatchEnergySpent.getOrDefault(hatch, 0L) + portion);
            remaining -= portion;
            if (remaining == 0) break;
        }
        return remaining == 0;
    }

    private void chargeBattery() {
        if (state.getKind() != CriticalMachineKind.BATTERY || !state.isEnabled() || !state.isStructureValidated())
            return;
        if (!(getBaseMetaTileEntity() instanceof BaseMetaTileEntity) || !isValid()) return;
        long free = Math.max(0L, maxEUStore() - getEUVar());
        long budget = Math.max(
            0L,
            state.getTier()
                .recipeVoltage() * 16L - energySpentThisTick);
        long charge = Math.min(free, Math.min(availableHatchEnergyThisTick(), budget));
        if (charge == 0) return;
        com.miaokatze.gtsr.common.critical.CriticalEnergyDebit receipt = debitNativeHatchEnergy(charge);
        // The controller owns this native buffer. Credit only confirmed withdrawals, including a paid prefix.
        if (receipt.confirmed > 0) setEUVar(getEUVar() + receipt.confirmed);
    }

    public long emitCriticalEnergy(long amount) {
        long free = Math.max(0L, maxEUStore() - getBaseMetaTileEntity().getStoredEU());
        long accepted = Math.min(Math.max(0L, amount), free);
        if (accepted > 0 && !getBaseMetaTileEntity().increaseStoredEnergyUnits(accepted, false)) accepted = 0;
        CriticalMachineKind kind = state.getKind();
        if (kind != CriticalMachineKind.BATTERY && kind != CriticalMachineKind.TURBINE
            && kind != CriticalMachineKind.SUN
            && kind != CriticalMachineKind.ACCELERATOR) return accepted;
        if (!(getBaseMetaTileEntity() instanceof BaseMetaTileEntity) || !isValid()) return accepted;
        long voltage = state.getTier()
            .recipeVoltage();
        long left = Math
            .min(getBaseMetaTileEntity().getStoredEU(), Math.max(0L, voltage * 16L - energyEmittedThisTick));
        int ampBudget = Math.max(0, 16 - dynamoPacketsSpentThisTick);
        dynamoHatchSeenScratch.clear();
        try {
            // The GT aggregate ignores the destination's result. Keep the established packet limits
            // and settle each accepted port operation against the controller's own GT buffer.
            for (int listIdx = 0; listIdx < 2 && ampBudget > 0 && left > 0; listIdx++) {
                java.util.List<? extends MTEHatch> outputs = listIdx == 0 ? mDynamoHatches : mExoticDynamoHatches;
                for (int i = 0, n = outputs.size(); i < n && ampBudget > 0 && left > 0; i++) {
                    MTEHatch hatch = outputs.get(i);
                    if (!dynamoHatchSeenScratch.add(hatch) || !hatch.isValid()
                        || hatch.maxEUOutput() > Integer.MAX_VALUE) continue;
                    long nativeAmps = Math.min(
                        ampBudget,
                        Math.max(0L, hatch.maxAmperesOut() - dynamoPacketsSpent.getOrDefault(hatch, 0)));
                    IGregTechTileEntity target = hatch.getBaseMetaTileEntity();
                    for (long amp = 0; amp < nativeAmps && left > 0; amp++) {
                        long hatchFree = Math.max(0L, hatch.maxEUStore() - target.getStoredEU());
                        long packet = Math.min(left, Math.min(hatch.maxEUOutput(), hatchFree));
                        if (packet <= 0 || !target.increaseStoredEnergyUnits(packet, false)) break;
                        setEUVar(getEUVar() - packet);
                        energyEmittedThisTick += packet;
                        dynamoPacketsSpent.put(hatch, dynamoPacketsSpent.getOrDefault(hatch, 0) + 1);
                        dynamoPacketsSpentThisTick++;
                        left -= packet;
                        ampBudget--;
                    }
                }
            }
        } finally {
            dynamoHatchSeenScratch.clear();
        }
        return accepted;
    }

    private void exportHatchResources() {
        if (!hasLegacyResources && !state.hasLegacyOutputResources()) return;
        boolean anyRemaining = false;
        for (int slot = CriticalMachineState.INPUT_SLOTS; slot < state.getSizeInventory(); slot++) {
            ItemStack stack = state.getStackInSlot(slot);
            if (stack != null) {
                if (addOutputAtomic(stack.copy())) state.setInventorySlotContents(slot, null);
                else anyRemaining = true;
            }
        }
        net.minecraftforge.fluids.FluidTankInfo[] tanks = state.getTankInfo(ForgeDirection.UNKNOWN);
        for (int slot = 8; slot < tanks.length; slot++) {
            FluidStack fluid = tanks[slot].fluid;
            if (fluid != null) {
                FluidStack remainder = fluid.copy();
                addOutputPartial(remainder, getOutputHatches(new FluidStack[] { fluid }), true);
                int delivered = fluid.amount - remainder.amount;
                if (delivered > 0) {
                    FluidStack transfer = fluid.copy();
                    transfer.amount = delivered;
                    state.drain(ForgeDirection.UNKNOWN, transfer, true);
                }
                if (remainder.amount > 0) anyRemaining = true;
            }
        }
        if (!anyRemaining) {
            hasLegacyResources = false;
            state.clearLegacyOutputResources();
        }
    }

    @Override
    public long maxEUStore() {
        return getCriticalState().energyCapacity();
    }

    @Override
    public void saveNBTData(NBTTagCompound n) {
        super.saveNBTData(n);
        NBTTagCompound journal = new NBTTagCompound();
        state.writeToNBT(journal);
        n.setTag("criticalState", journal);
    }

    @Override
    public void setItemNBT(NBTTagCompound n) {
        super.setItemNBT(n);
        NBTTagCompound journal = new NBTTagCompound();
        getLocalCriticalState().writeToNBT(journal);
        if (journal.hasKey("criticalStellarRuntime", 10)) {
            NBTTagCompound itemStellar = (NBTTagCompound) journal.getCompoundTag("criticalStellarRuntime")
                .copy();
            com.miaokatze.gtsr.common.critical.CriticalStellarRuntime.markItemCopy(itemStellar);
            journal.setTag("criticalStellarRuntime", itemStellar);
        }
        n.setTag("criticalState", journal);
        if (getBaseMetaTileEntity() != null) n.setLong("mStoredEnergy", getBaseMetaTileEntity().getStoredEU());
    }

    @Override
    public boolean isAccessAllowed(net.minecraft.entity.player.EntityPlayer player) {
        return getCriticalState().canUse(player);
    }

    @Override
    public float getExplosionResistance(ForgeDirection side) {
        return 10000F;
    }

    @Override
    public int getLightOpacity() {
        return getLocalCriticalState().getGeometryVersion() == 2 ? 255 : super.getLightOpacity();
    }

    private void resetInstanceValidationCaches() {
        loomValidationTick = Long.MIN_VALUE;
        loomValidationPending = true;
        loomStructureValid = false;
        loomGeometryValid = false;
        previousJournalState = -1;
        previousCanonicalValidation = false;
        hatchesDirty = true;
        hatchDiscoveryTick = Long.MIN_VALUE;
        hatchDiscoveryOwner = null;
        hatchDiscoveryRevision = Long.MIN_VALUE;
        cachedResourcePorts = null;
        portSnapshot.clear();
        portProbeScratch.clear();
        meSnapshotTick = Long.MIN_VALUE;
        meItemsSnapshot = new ItemStack[0];
        meFluidsSnapshot = new FluidStack[0];
        lastDisplayResultKind = Integer.MIN_VALUE;
        lastDisplayResultEu = Long.MIN_VALUE;
        previewWorld = null;
        previewSelection = null;
        cachedPartner = null;
    }

    @Override
    public void loadNBTData(NBTTagCompound n) {
        super.loadNBTData(n);
        resetInstanceValidationCaches();
        hasLegacyResources = true;
        if (n.hasKey("criticalState", 10)) state.readFromNBT(n.getCompoundTag("criticalState"));
        else state.presetKind(presetKind);
    }

    @Override
    public void onRemoval() {
        resetInstanceValidationCaches();
        CriticalMachineState current = getCriticalState();
        if (presetKind == CriticalMachineKind.SOLAR) current.releaseSolarNightDemand();
        if (!state.isLoomOwnedMain() && current == state) state.invalidate();
        super.onRemoval();
    }

    @Override
    public void onUnload() {
        resetInstanceValidationCaches();
        if (!state.isLoomOwnedMain() && getCriticalState() == state) state.onChunkUnload();
        super.onUnload();
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        return CriticalTooltips.create(presetKind);
    }

    @Override
    public RecipeMap<?> getRecipeMap() {
        return com.miaokatze.gtsr.api.recipe.CriticalRecipeMaps.forKind(presetKind);
    }

    @Override
    public java.util.Collection<RecipeMap<?>> getAvailableRecipeMaps() {
        RecipeMap<?> map = getRecipeMap();
        if (map == null) return java.util.Collections.emptyList();
        if (presetKind == CriticalMachineKind.SOLAR) {
            return java.util.Arrays.asList(map, com.miaokatze.gtsr.api.recipe.CriticalRecipeMaps.stellarIrradiation);
        }
        if (presetKind == CriticalMachineKind.SUN)
            return java.util.Arrays.asList(map, com.miaokatze.gtsr.api.recipe.CriticalRecipeMaps.stellarLifecycle);
        return java.util.Collections.singletonList(map);
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity tile, ForgeDirection side, ForgeDirection facing, int color,
        boolean active, boolean redstone) {
        return CriticalControllerTextures
            .get(presetKind, side, facing, active, getLocalCriticalState().getGeometryVersion() == 2);
    }
}
