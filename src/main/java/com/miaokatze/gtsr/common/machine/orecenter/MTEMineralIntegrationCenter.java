package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import org.joml.Vector3f;

import com.google.common.collect.ImmutableList;
import com.gtnewhorizon.structurelib.alignment.IAlignmentLimits;
import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.alignment.enumerable.Flip;
import com.gtnewhorizon.structurelib.alignment.enumerable.Rotation;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.miaokatze.gtsr.common.items.CenterModuleItems;
import com.miaokatze.gtsr.common.machine.base.GtsrTranslatableStructureError;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRExtendedPowerMultiBlockBase;
import com.miaokatze.gtsr.common.machine.base.MTEHatchHighPressureSteamInput;
import com.miaokatze.gtsr.common.machine.base.MTEHatchPressureSteamInput;
import com.miaokatze.gtsr.common.machine.base.MTEHighPressureFluidCoolingHatch;
import com.miaokatze.gtsr.common.machine.base.MTEOverpressureTurbineInputHatch;
import com.miaokatze.gtsr.common.machine.base.MTEPressureSteamCoolingHatch;
import com.miaokatze.gtsr.common.machine.base.MTESteamCoolingHatch;
import com.miaokatze.gtsr.common.machine.base.MTESteamInputHatchGeneric;
import com.miaokatze.gtsr.common.machine.base.SteamGrade;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;
import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.steam.SteamFuelAccount;
import com.miaokatze.gtsr.common.steam.SteamWorkBudget;
import com.miaokatze.gtsr.common.structure.GTSRStructureChannels;
import com.miaokatze.gtsr.compat.gtnl.GTNLMixinSelection;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import appeng.me.GridAccessException;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.enums.Materials;
import gregtech.api.enums.SoundResource;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.INEIPreviewModifier;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBusCompressed;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.TranslatableText;
import gregtech.api.util.FluidEjectionHelper;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility.FluidId;
import gregtech.api.util.GTUtility.ItemId;
import gregtech.api.util.ItemEjectionHelper;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.api.util.VoidProtectionHelper;
import gregtech.api.util.shutdown.ShutDownReason;
import gregtech.api.util.shutdown.ShutDownReasonRegistry;
import gregtech.client.GTSoundLoop;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;
import gregtech.common.tileentities.machines.MTEHatchInputME;
import gregtech.common.tileentities.machines.outputme.MTEHatchOutputBusME;
import gregtech.common.tileentities.machines.outputme.MTEHatchOutputME;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTEHatchCustomFluidBaseDebug;
import io.netty.buffer.ByteBuf;
import mcp.mobius.waila.api.IWailaConfigHandler;
import mcp.mobius.waila.api.IWailaDataAccessor;
import tectech.thing.metaTileEntity.hatch.MTEHatchEnergyMulti;

/**
 * The controller owns inventory, payment, progress and all rolled output. Module buildings display its configuration.
 */
public final class MTEMineralIntegrationCenter extends MTEGTSRExtendedPowerMultiBlockBase<MTEMineralIntegrationCenter>
    implements ISurvivalConstructable, INEIPreviewModifier, MachineVisualHost {

    /** Source-level release switch for the controller, module items, recipes and development fixtures. */
    public static final boolean REGISTRATION_ENABLED = true;
    public static final int MAX_PORTS = 64;

    private static final CenterModule[] MODULES = CenterModule.values();
    private static final SteamGrade[] STEAMS = SteamGrade.values();
    private static int budgetTick = Integer.MIN_VALUE;
    private static long workInTick;
    private static final long PLANNING_WORLD_NANOS = 650_000;

    /**
     * Pure-Java steady-state gate helpers (zero MC/GT {@code <clinit>} dependency).
     */
    public static final class CenterSteadyStateGate {

        private CenterSteadyStateGate() {}

        public static boolean shouldUpdateActive(boolean currentActive, boolean desiredActive) {
            return currentActive != desiredActive;
        }

        public static boolean shouldUpdateFirebox(boolean synced, boolean lastWorking, boolean currentWorking) {
            return !synced || lastWorking != currentWorking;
        }

        public static boolean shouldSkipEmptyAdmission(boolean hasMeInputBus, boolean hasPhysicalItem) {
            return !hasMeInputBus && !hasPhysicalItem;
        }

        public static boolean canUseFastSteamTank(boolean fluidMatches, boolean hasTag, int tankAmount, long needed) {
            return fluidMatches && !hasTag && needed > 0L && needed <= Integer.MAX_VALUE && tankAmount >= needed;
        }
    }

    private boolean lastTowerFireboxWorking;
    private boolean towerFireboxSynced;
    private int installedModuleCount;
    private final CenterStructure structure = new CenterStructure();
    private final CenterSingleTickKernel kernel = new CenterSingleTickKernel();
    private final MachineVisualState visual = new MachineVisualState();
    private final Vector3f structureCenter = new Vector3f();
    private int approximateStructureRadius;
    private boolean receivedStructureGeometry;

    private static final class Visual {

        static final MachineVisualDefinition CROWN = MachineVisualDefinition
            .decorative("/assets/gtsr/orecenter/crown-motion.json");
    }

    @Override
    public MachineVisualState visualState() {
        return visual;
    }

    @Override
    public MachineVisualDefinition visualDefinition() {
        return Visual.CROWN;
    }

    @Override
    public ExtendedFacing visualFacing() {
        // The sparse structure uses +X when facing north, opposite to StructureLib's default A axis.
        return ExtendedFacing.of(getExtendedFacing().getDirection(), Rotation.NORMAL, Flip.HORIZONTAL);
    }

    @Override
    public int motionIdleGraceTicks() {
        return 8;
    }

    private final int[] modules = new int[36], grades = new int[36];
    private long installedModuleMask;
    private long brokenModuleMask;
    private final int[][] bayGradeCounts = new int[CenterModule.MODULE_COUNT][CenterModule.GRADES];
    private final List<CenterGraph> graphs = new ArrayList<>();
    private NBTTagList legacyGraphsBackup;
    private int migrationOverflowCount;
    private CenterGraph.CompiledGraphSet compiledGraphs;
    private long graphRevision, nextGraphId = 1;
    private IdleReason lastIdleReason = IdleReason.INCOMPLETE_STRUCTURE;
    private long lastIdleRequiredEut;
    private long lastIdleAvailableEut;
    private String lastIdleDetail = "";
    private boolean lastBlockedByEnergyTier, lastBlockedByEnergy, lastBlockedBySteam, lastBlockedByMissingModule,
        lastBlockedByChainTarget, lastBlockedByMissingFluid, lastNoMatchingGraph, lastQueueWaiting, lastOutputBlocked,
        lastHadAnyInput;
    private int defaultRouteKey = -1;
    private List<CenterGraph> defaultRoute;
    private boolean configuredGraphs;
    private final List<ItemStack> pendingItems = new ArrayList<>();
    private final List<FluidStack> pendingFluids = new ArrayList<>();
    private final List<MTEHatch> steamHatches = new ArrayList<>();
    private final List<MTESteamCoolingHatch> coolingHatches = new ArrayList<>();
    private final CenterLedger ledger = new CenterLedger();
    private final CenterPlanner.RouteCache routeCache = new CenterPlanner.RouteCache();
    private final ChainCompiler<ItemId, FluidId, GTRecipe> chainCompiler = new ChainCompiler<>();
    private long planEpoch = 1L;
    private CenterBatchOutput.Prepared paidOutput;
    // Unexpected native partial payment is quarantined, never silently retried as a fresh unpaid batch.
    private CenterAdmissionFault admissionFault;
    private int planningRootLimit = CenterPlanner.MAX_ROOTS;
    private boolean plannedBatchMode;
    private boolean queueMode;
    private boolean awaitingStructureReview;
    private int queueParallel, powerParallel;
    private boolean energyPortRejected;
    private String idleSubreason = "";
    private IdleReason stalled;
    private String stallReason = "";
    private CenterStructure.DebugBuild debugBuild;
    private boolean debugIgnoreFluids, debugIgnoreEnergy;
    private int selectedSlot, totalTicks, elapsed, steamKind, plannedTier = -1, plannedMask;
    private int textureTier = -1;
    private long steamTotal, energyTotal, sequence, nextProbe, coolingSteam;
    private long workingSteamCredit;
    private int baseWorkTicks;
    private long workingEnergyCredit;
    private boolean fixedSteamSettlement;
    private long batchSteamUnits;
    private SteamFuelAccount steamAccount = new SteamFuelAccount();
    private SteamFuel legacyCoolingFuel;
    private final int[] boostFluids = new int[4];
    private int batchModules, batchRounds;
    private int batchParallel, batchRoots;
    private int batchCapacity, batchModifier = 1;
    private boolean batched;
    private double weightedTicks;
    private long processingEnergy, maintenanceEnergy, processingSteam, maintenanceSteam;
    private boolean billBreakdownKnown;
    private NBTTagList chainTimes = new NBTTagList();

    public MTEMineralIntegrationCenter(int id, String name, String regionalName) {
        super(id, name, regionalName);
    }

    private MTEMineralIntegrationCenter(String name) {
        super(name);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity te) {
        return new MTEMineralIntegrationCenter(mName);
    }

    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        return new com.miaokatze.gtsr.common.gui.CenterMachineGui(this);
    }

    @Override
    public IStructureDefinition<MTEMineralIntegrationCenter> getStructureDefinition() {
        return CenterNativeStructure.INSTANCE;
    }

    /**
     * Optional read-only StructureLib projection capability. A server-thread consumer receives the names and
     * controller-relative A/B/C anchors of the native pieces. A null visitor only checks the current proof.
     * A null result means native formation or its current range is unconfirmed.
     *
     * <p>
     * The caller uses this controller's definition and alignment to verify the actual members once before
     * authorizing any edit. Neither the declared layout nor the proof revision is permission to modify the world.
     */
    public NBTTagCompound visitFormedStructure(BiConsumer<String, ChunkCoordinates> visitor) {
        var te = getBaseMetaTileEntity();
        if (te == null || te.getWorld() == null
            || te.getWorld().isRemote
            || te.getMetaTileEntity() != this
            || !mMachine
            || debugBuild != null
            || isModuleMigrationPending()
            || !hasRequiredPorts()) return null;
        long revision = structure.projectionRevision(te);
        if (revision < 0) return null;
        int mask = structure.sectorMask(te);
        boolean prefix = (mask & (mask + 1)) == 0;
        if (visitor != null) {
            structure.visitFormedPieces(visitor);
            if (revision != structure.projectionRevision(te)) return null;
        }
        var channels = new NBTTagCompound();
        if (prefix) channels.setInteger(CenterStructure.SECTOR_CHANNEL, Integer.bitCount(mask));
        var result = new NBTTagCompound();
        result.setLong("revision", revision);
        result.setInteger("main", constructionTier(structure.tier(te)));
        result.setTag("channels", channels);
        // The normal build trigger selects the service front and cannot express a gapped sector mask.
        result.setBoolean("configurationExact", prefix && structure.usesCurrentServiceLayout());
        if (!prefix) {
            var required = new NBTTagCompound();
            required.setBoolean(CenterStructure.SECTOR_CHANNEL, true);
            result.setTag("requiredChannels", required);
        }
        result.setInteger("portCount", portCount());
        return result;
    }

    /** Native bounds and service roles for the rendered port choices of this construction trigger. */
    public NBTTagCompound getProjectionHatchPreset(ItemStack trigger) {
        if (trigger == null) return null;
        var models = new NBTTagList();
        for (var model : CenterStructure.requiredPortModels()) models.appendTag(model.writeToNBT(new NBTTagCompound()));
        var result = new NBTTagCompound();
        result.setBoolean("directConstruct", true);
        result.setInteger("slotLimit", MAX_PORTS);
        result.setInteger("casingTexture", CenterStructure.casingTexture(selectedTier(trigger)));
        result.setTag("requiredHatchModels", models);
        return result;
    }

    @Override
    protected IAlignmentLimits getInitialAlignmentLimits() {
        return (direction, rotation, flip) -> direction != ForgeDirection.UNKNOWN && direction.offsetY == 0
            && rotation.isNotRotated()
            && flip == Flip.NONE;
    }

    @Override
    public void setExtendedFacing(ExtendedFacing facing) {
        if (facing == null || !getAlignmentLimits().isNewExtendedFacingValid(facing)) return;
        IGregTechTileEntity base = getBaseMetaTileEntity();
        // GT's alignment setter requires a bound base for its notifications. Keep its default until then.
        if (base == null) return;
        ForgeDirection direction = facing.getDirection();
        // onFacingChange re-enters this setter. Compare the actual base, including the initial DOWN state.
        if (base.getFrontFacing() != direction) base.setFrontFacing(direction);
        if (base.getFrontFacing() == direction) super.setExtendedFacing(facing);
    }

    private void updateStructureGeometry() {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        if (base == null) {
            structureCenter.set(0, 0, 0);
            approximateStructureRadius = 0;
        } else if (!base.isClientSide()) {
            CenterStructure.Geometry geometry = structure.geometry(base);
            structureCenter.set(geometry.centerX, geometry.centerY, geometry.centerZ);
            approximateStructureRadius = geometry.radius;
        } else if (!receivedStructureGeometry) {
            structureCenter.set(base.getXCoord() + 0.5f, base.getYCoord() + 0.5f, base.getZCoord() + 0.5f);
            approximateStructureRadius = 0;
        }
    }

    @Override
    public Vector3f getCenter() {
        updateStructureGeometry();
        return structureCenter;
    }

    @Override
    public int getApproximateRadius() {
        updateStructureGeometry();
        return approximateStructureRadius;
    }

    @Override
    public void writeToStream(ByteBuf buffer) {
        super.writeToStream(buffer);
        updateStructureGeometry();
        buffer.writeFloat(structureCenter.x);
        buffer.writeFloat(structureCenter.y);
        buffer.writeFloat(structureCenter.z);
        buffer.writeInt(approximateStructureRadius);
    }

    @SideOnly(Side.CLIENT)
    @Override
    public void readFromStream(ByteBuf buffer) {
        super.readFromStream(buffer);
        int oldRadius = approximateStructureRadius;
        structureCenter.set(buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
        approximateStructureRadius = buffer.readInt();
        receivedStructureGeometry = true;
        if (oldRadius != approximateStructureRadius) restartActivitySound();
    }

    @SideOnly(Side.CLIENT)
    @Override
    protected GTSoundLoop createSoundLoop(SoundResource activitySound) {
        GTSoundLoop loop = super.createSoundLoop(activitySound);
        // Enhanced's default implementation reads its private walker radius; this machine checks incrementally.
        loop.setVolume(Math.max(1f, getApproximateRadius() / 16f * getSoundRadiusMultiplier()));
        return loop;
    }

    @Override
    public boolean onWrenchRightClick(ForgeDirection side, ForgeDirection wrenchingSide, EntityPlayer player, float x,
        float y, float z, ItemStack tool) {
        if (installedModuleMask != 0L) return false;
        return totalTicks == 0 && super.onWrenchRightClick(side, wrenchingSide, player, x, y, z, tool);
    }

    @Override
    public void construct(ItemStack stack, boolean hintsOnly) {
        structure.construct(getBaseMetaTileEntity(), selectedTier(stack), selectedSectors(stack), hintsOnly, stack);
    }

    private boolean nativeBuildFailed;

    void rejectNativePlacement() {
        nativeBuildFailed = true;
    }

    boolean buildNativePiece(CenterNativeStructure.Piece piece, boolean hintsOnly, ItemStack trigger) {
        nativeBuildFailed = false;
        return buildPiece(piece.name, trigger, hintsOnly, piece.baseA, piece.baseB, piece.baseC) && !nativeBuildFailed;
    }

    private World previewConstructionWorld;

    @Override
    public void onPreviewConstruct(ItemStack stack) {
        World world = getBaseMetaTileEntity().getWorld();
        previewConstructionWorld = gregtech.api.GregTechAPI.isDummyWorld(world) ? world : null;
    }

    @Override
    public int survivalConstruct(ItemStack stack, int budget, ISurvivalBuildEnvironment env) {
        // The native NEI completion callback places the selected structure and preview ports together.
        if (previewConstructionWorld != null && previewConstructionWorld == getBaseMetaTileEntity().getWorld())
            return 0;
        return structure.survivalConstruct(
            getBaseMetaTileEntity(),
            selectedTier(stack),
            selectedSectors(stack),
            budget,
            env,
            stack);
    }

    static int selectedTier(ItemStack stack) {
        // Construction follows material progress. Resource indices are also stored in formation snapshots.
        int value = stack == null ? 1
            : ChannelDataAccessor.hasSubChannel(stack, "casing") ? ChannelDataAccessor.getChannelData(stack, "casing")
                : stack.stackSize;
        return switch (Math.max(1, Math.min(CenterStructure.TOWER_TIERS, value))) {
            case 1 -> 0;
            case 2 -> 1;
            case 3 -> 4;
            case 4 -> 5;
            case 5 -> 2;
            default -> 3;
        };
    }

    static int selectedSectors(ItemStack stack) {
        int value = ChannelDataAccessor.hasSubChannel(stack, CenterStructure.SECTOR_CHANNEL)
            ? ChannelDataAccessor.getChannelData(stack, CenterStructure.SECTOR_CHANNEL)
            : 1;
        return (1 << Math.max(1, Math.min(6, value))) - 1;
    }

    @Override
    public void onPreviewStructureComplete(ItemStack stack) {
        if (!gregtech.api.GregTechAPI.isDummyWorld(getBaseMetaTileEntity().getWorld())) return;
        previewConstructionWorld = null;
        textureTier = selectedTier(stack);
        construct(stack, false);
        structure.showPreviewPorts(getBaseMetaTileEntity(), textureTier);
    }

    @Override
    public String[] getStructureDescription(ItemStack stack) {
        return structureDescription().toArray(new String[0]);
    }

    private static List<String> structureDescription() {
        var lines = ImmutableList.<String>builder()
            .add(
                StatCollector.translateToLocal("gtsr.ore_center.structure.tier"),
                StatCollector.translateToLocal("gtsr.ore_center.structure.sectors"),
                StatCollector.translateToLocal("gtsr.ore_center.structure.port_positions"),
                StatCollector.translateToLocal("gtsr.ore_center.structure.required_ports"),
                StatCollector.translateToLocal("gtsr.ore_center.structure.required_fluid_ports"),
                StatCollector.translateToLocalFormatted("gtsr.ore_center.structure.port_limit", MAX_PORTS),
                StatCollector.translateToLocal("gtsr.ore_center.structure.optional_ports"));
        if (GTNLMixinSelection.pipelessEnabled())
            lines.add(StatCollector.translateToLocal("gtsr.ore_center.structure.pipeless_supply"));
        return lines.build();
    }

    @Override
    public void checkMachine(IGregTechTileEntity te, ItemStack stack, List<StructureError> errors) {
        towerFireboxSynced = false;
        structure.nativeStructureCheck(te);
        bindHatches(te);
        if (structure.sectorMask(te) == 0) {
            if (structure.isCheckingFormation(te)) GtsrStructureRecovery.markUnknown(this);
            else GtsrStructureRecovery.confirmedDamage(this);
            structure.appendStructureErrors(errors);
            return;
        }
        if (!hasValidDualPort(mDualInputHatches)) checkHasInputBus(errors);
        checkHasOutputBus(errors);
        if (!hasValidDualFluidPort(mDualInputHatches)) checkHasInputHatch(errors);
        checkHasOutputHatch(errors);
        checkPortLimit(errors);
        if (!structure.isExecutionReady(te)) GtsrStructureRecovery.markUnknown(this);
        if (!errors.isEmpty() && GtsrStructureRecovery.isRecovering(this)) GtsrStructureRecovery.markUnknown(this);
    }

    @Override
    protected void onStructureCheckFinished(IGregTechTileEntity te) {
        super.onStructureCheckFinished(te);
        float oldX = structureCenter.x, oldY = structureCenter.y, oldZ = structureCenter.z;
        int oldRadius = approximateStructureRadius;
        updateStructureGeometry();
        // Enhanced already requests the full stream on success; also publish a changed conservative failed range.
        if (!mMachine && (oldRadius != approximateStructureRadius || oldX != structureCenter.x
            || oldY != structureCenter.y
            || oldZ != structureCenter.z)) te.issueTileUpdate();
        if (mMachine && ShutDownReasonRegistry.STRUCTURE_INCOMPLETE.getKey()
            .equals(
                te.getLastShutDownReason()
                    .getKey())) {
            te.setShutDownReason(ShutDownReasonRegistry.NONE);
            te.setShutdownStatus(false);
        }
    }

    @Override
    protected boolean hasStructureErrors() {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        return super.hasStructureErrors() && (te == null || !te.isServerSide()
            || !GtsrStructureRecovery.isRecovering(this)
            || !structure.isCheckingFormation(te));
    }

    @Override
    public void stopMachine(ShutDownReason reason) {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        if (reason == ShutDownReasonRegistry.STRUCTURE_INCOMPLETE && te != null
            && (debugBuild != null || GtsrStructureRecovery.isRecovering(this) && structure.isCheckingFormation(te)))
            return;
        flushDirtyBoundary(te);
        super.stopMachine(reason);
    }

    private void bindHatches(IGregTechTileEntity te) {
        kernel.wakeUp();
        clearHatches();
        planningRootLimit = maxPlanningRoots();
        energyPortRejected = false;
        steamHatches.clear();
        coolingHatches.clear();
        structure.collectHatches(te, (hatch, casingTexture) -> {
            IMetaTileEntity meta = hatch.getMetaTileEntity();
            if (meta instanceof MTEHatch port) {
                if (isCoolingPort(port)) {
                    coolingHatches.add((MTESteamCoolingHatch) port);
                    port.updateTexture(casingTexture);
                    return;
                }
                if (isSteamPort(port)) {
                    steamHatches.add(port);
                    port.updateTexture(casingTexture);
                    return;
                }
                if (port instanceof MTEHatchEnergyMulti) {
                    if (!addExoticEnergyInputToMachineList(hatch, casingTexture)) energyPortRejected = true;
                    return;
                }
            }
            addToMachineList(hatch, casingTexture);
        });
    }

    static boolean acceptsPort(IMetaTileEntity meta) {
        if (meta instanceof IDualInputHatch) return true;
        if (!(meta instanceof MTEHatch hatch)) return false;
        return hatch instanceof MTEHatchInput || hatch instanceof MTEHatchInputBus
            || hatch instanceof MTEHatchOutput
            || hatch instanceof MTEHatchOutputBus
            || hatch instanceof MTEHatchEnergy
            || hatch instanceof MTEHatchEnergyMulti
            || isCoolingPort(hatch)
            || isSteamPort(hatch);
    }

    private static boolean isSteamPort(MTEHatch hatch) {
        Class<?> type = hatch.getClass();
        return type == MTEHatchHighPressureSteamInput.class || type == MTEHatchPressureSteamInput.class
            || type == MTEHatchCustomFluidBaseDebug.class
            || type == MTESteamInputHatchGeneric.class
            || type == MTEOverpressureTurbineInputHatch.class
            || PipelessSteamSupport.isSupplyHatch(hatch);
    }

    private static boolean isCoolingPort(MTEHatch hatch) {
        Class<?> type = hatch.getClass();
        return type == MTEHighPressureFluidCoolingHatch.class || type == MTEPressureSteamCoolingHatch.class
            || type == MTESteamCoolingHatch.class;
    }

    void checkPortLimit(List<StructureError> errors) {
        int ports = portCount();
        if (ports > MAX_PORTS) errors.add(
            new GtsrTranslatableStructureError(
                TranslatableText.lang(
                    "gtsr.ore_center.status.native.port_limit",
                    TranslatableText.literal(ports),
                    TranslatableText.literal(MAX_PORTS))));
    }

    private boolean hasRequiredPorts() {
        return CenterPhase2Logic.hasRequiredPorts(
            portCount(),
            MAX_PORTS,
            hasValidPort(mInputBusses),
            hasValidPort(mOutputBusses),
            hasValidPort(mInputHatches),
            hasValidPort(mOutputHatches),
            hasValidDualPort(mDualInputHatches),
            hasValidDualFluidPort(mDualInputHatches));
    }

    private int portCount() {
        return mInputBusses.size() + mDualInputHatches.size()
            + mOutputBusses.size()
            + mInputHatches.size()
            + mOutputHatches.size()
            + mEnergyHatches.size()
            + mExoticEnergyHatches.size()
            + steamHatches.size()
            + coolingHatches.size();
    }

    private static boolean hasValidPort(List<? extends MTEHatch> ports) {
        for (MTEHatch port : ports) if (port != null && port.isValid()) return true;
        return false;
    }

    private static boolean isValidDualHatch(IDualInputHatch dual) {
        return CenterHatchIO.resolveDualOwner(dual) != null;
    }

    private static boolean hasValidDualPort(List<? extends IDualInputHatch> duals) {
        if (duals == null) return false;
        for (int i = 0, n = duals.size(); i < n; i++) {
            if (isValidDualHatch(duals.get(i))) return true;
        }
        return false;
    }

    private static boolean hasValidDualFluidPort(List<? extends IDualInputHatch> duals) {
        if (duals == null) return false;
        for (int i = 0, n = duals.size(); i < n; i++) {
            IDualInputHatch resolved = CenterHatchIO.resolveDualOwner(duals.get(i));
            if (resolved != null && resolved.supportsFluids()) return true;
        }
        return false;
    }

    /** Computes max(h.maxEUInput()) across all valid standard and exotic/multi-amp energy hatches. */
    public long maxEnergyHatchEuPerTick() {
        int stdSize = mEnergyHatches.size();
        int exoticSize = mExoticEnergyHatches.size();
        long[] inputs = new long[stdSize + exoticSize];
        int count = 0;
        for (int i = 0; i < stdSize; i++) {
            MTEHatchEnergy hatch = mEnergyHatches.get(i);
            if (hatch != null && hatch.isValid()) {
                inputs[count++] = hatch.maxEUInput();
            }
        }
        for (int i = 0; i < exoticSize; i++) {
            MTEHatch hatch = mExoticEnergyHatches.get(i);
            if (hatch != null && hatch.isValid()) {
                inputs[count++] = hatch.maxEUInput();
            }
        }
        if (count == 0) return 0L;
        return CenterPhase2Logic
            .maxEnergyHatchEuPerTick(count == inputs.length ? inputs : java.util.Arrays.copyOf(inputs, count));
    }

    /** Transition-only rebuild of cached CompiledGraphSet and bayGradeCounts (never called on steady-state ticks). */
    private void rebuildCompiledGraphs() {
        for (int m = 0; m < bayGradeCounts.length; m++) {
            java.util.Arrays.fill(bayGradeCounts[m], 0);
        }
        IGregTechTileEntity te = getBaseMetaTileEntity();
        int mask = te != null ? structure.sectorMask(te) : 0x3F;
        int tier = te != null ? structure.tier(te) : -1;
        long m = installedModuleMask;
        while (m != 0L) {
            int i = Long.numberOfTrailingZeros(m);
            m &= m - 1L;
            int grade = grades[i];
            if (grade < 1 || grade > CenterModule.GRADES) continue;
            if (te != null && (mask & (1 << (i / 6))) == 0) continue;
            CenterModule module = MODULES[modules[i]];
            if (tier >= 0 && !module.acceptsGrade(grade, tier)) continue;
            bayGradeCounts[module.ordinal()][grade - 1]++;
        }
        CenterGraph.DagValidationResult dag = CenterGraph.validateAcyclic(graphs);
        if (dag.valid) {
            compiledGraphs = CenterGraph.rebuildIfChanged(compiledGraphs, graphs, bayGradeCounts);
        }
        planEpoch++;
        chainCompiler.invalidateOnEpoch(planEpoch);
    }

    private void invalidatePlanCaches() {
        routeCache.clear();
        planEpoch++;
        chainCompiler.invalidateOnEpoch(planEpoch);
        wakeUpKernel(getBaseMetaTileEntity());
    }

    private void markDirtyTracked(IGregTechTileEntity te) {
        if (te == null) return;
        CenterTickTiming.recordOps(te, 0, 0, 0, 1, 0, 0, 0);
        te.markDirty();
    }

    private void wakeUpKernel(IGregTechTileEntity te) {
        kernel.wakeUp();
        if (te != null) {
            CenterTickTiming.recordOps(te, 0, 0, 0, 0, 0, 0, 1);
        }
    }

    private void issueTileUpdateTracked(IGregTechTileEntity te) {
        if (te == null) return;
        CenterTickTiming.recordOps(te, 0, 0, 0, 0, 1, 0, 0);
        te.issueTileUpdate();
    }

    public long brokenModuleMask() {
        return brokenModuleMask;
    }

    public int brokenModuleCount() {
        return Long.bitCount(brokenModuleMask);
    }

    public static String voltageTierLabel(long eut) {
        long v = Math.abs(eut);
        if (v <= 0L) return "None";
        if (v <= 8L) return "ULV";
        if (v <= 32L) return "LV";
        if (v <= 128L) return "MV";
        if (v <= 512L) return "HV";
        if (v <= 2048L) return "EV";
        if (v <= 8192L) return "IV";
        if (v <= 32768L) return "LuV";
        if (v <= 131072L) return "ZPM";
        if (v <= 524288L) return "UV";
        if (v <= 2097152L) return "UHV";
        if (v <= 8388608L) return "UEV";
        if (v <= 33554432L) return "UIV";
        if (v <= 134217728L) return "UMV";
        if (v <= 536870912L) return "UXV";
        return "MAX";
    }

    public CenterGraph.CompiledGraphSet compiledGraphSet() {
        if (compiledGraphs == null) rebuildCompiledGraphs();
        return compiledGraphs;
    }

    public IdleReason idleReason() {
        return resolveCurrentIdleReason();
    }

    public long idleRequiredEut() {
        return lastIdleRequiredEut;
    }

    public long idleAvailableEut() {
        return lastIdleAvailableEut;
    }

    public String idleDetail() {
        return lastIdleDetail;
    }

    private void clearPlannerBlockers() {
        idleSubreason = "";
        lastBlockedByEnergyTier = false;
        lastBlockedByEnergy = false;
        lastBlockedBySteam = false;
        lastBlockedByMissingModule = false;
        lastBlockedByChainTarget = false;
        lastBlockedByMissingFluid = false;
        lastNoMatchingGraph = false;
        lastQueueWaiting = false;
        lastOutputBlocked = false;
        lastIdleRequiredEut = 0L;
        lastIdleAvailableEut = 0L;
        lastIdleDetail = "";
    }

    private void recordPlannerDiagnostics(CenterPlanner.Session session) {
        if (session == null) return;
        lastBlockedByEnergyTier = session.blockedByEnergyHatchTier();
        lastBlockedByEnergy = session.blockedByEnergy();
        lastBlockedByMissingModule = session.blockedByMissingModule();
        lastBlockedByChainTarget = session.blockedByChainTarget();
        lastBlockedByMissingFluid = session.blockedByMissingFluid();
        lastNoMatchingGraph = session.noMatchingGraph();
        lastQueueWaiting = session.queueWaiting();
        if (lastBlockedByEnergyTier) {
            lastIdleRequiredEut = session.requiredEnergyTierEut();
            lastIdleAvailableEut = session.availableEnergyTierEut();
            lastIdleDetail = voltageTierLabel(lastIdleRequiredEut) + " ("
                + lastIdleRequiredEut
                + " EU/t) > "
                + voltageTierLabel(lastIdleAvailableEut)
                + " ("
                + lastIdleAvailableEut
                + " EU/t)";
        } else if (lastBlockedByEnergy) {
            lastIdleRequiredEut = session.requiredPower();
            lastIdleAvailableEut = getMaxInputEu();
        } else if (lastBlockedByMissingModule) {
            lastIdleDetail = session.missingModuleName();
        } else if (session.blockedByHeat()) {
            idleSubreason = "heat";
            lastIdleDetail = session.requiredHeat() + " K > " + session.heatCapacity() + " K";
        } else if (lastBlockedByMissingFluid) {
            lastIdleDetail = session.missingFluidName();
        }
    }

    private void stall(IdleReason reason, String detail) {
        stalled = reason;
        stallReason = detail;
    }

    private IdleReason resolveCurrentIdleReason() {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        boolean running = elapsed < totalTicks;
        boolean allowed = te != null && te.isAllowedToWork();
        boolean formed = mMachine && te != null && structure.isExecutionReady(te);
        if (admissionFault != null) return IdleReason.MAINTENANCE_REQUIRED;
        if (running && !formed && (te == null || !te.isActive())) return IdleReason.INCOMPLETE_STRUCTURE;
        if (running && stalled != null) return stalled;
        boolean maintenance = isModuleMigrationPending();
        boolean ports = hasRequiredPorts();
        int sectors = te != null ? structure.sectorMask(te) : 0;
        int activeModules = 0;
        long m = installedModuleMask;
        while (m != 0L) {
            int i = Long.numberOfTrailingZeros(m);
            m &= m - 1L;
            if (grades[i] > 0 && (sectors & (1 << (i / 6))) != 0) activeModules++;
        }
        int totalGraphs = configuredGraphs ? graphs.size() : (activeModules > 0 ? 1 : 0);
        int enabledGraphs = 0;
        if (configuredGraphs) {
            for (int i = 0; i < graphs.size(); i++) if (graphs.get(i).enabled) enabledGraphs++;
        } else if (activeModules > 0) {
            enabledGraphs = 1;
        }
        boolean outputFull = !pendingItems.isEmpty() || !pendingFluids.isEmpty() || lastOutputBlocked;
        lastIdleReason = IdleReason.resolve(
            new IdleReason.Snapshot(
                running,
                allowed,
                formed,
                maintenance,
                ports,
                activeModules > 0,
                totalGraphs,
                enabledGraphs,
                outputFull,
                lastHadAnyInput,
                lastQueueWaiting,
                lastBlockedByEnergyTier,
                lastBlockedByEnergy,
                lastBlockedBySteam,
                lastBlockedByMissingModule,
                lastBlockedByChainTarget,
                lastBlockedByMissingFluid,
                lastNoMatchingGraph));
        if (lastIdleReason == IdleReason.NO_INPUTS && "logistics".equals(idleSubreason))
            return IdleReason.MISSING_MODULE_FOR_STEP;
        return lastIdleReason;
    }

    @Override
    public boolean supportsBatchMode() {
        return true;
    }

    @Override
    public boolean getDefaultBatchMode() {
        return false;
    }

    @Override
    protected int getMaxBatchSize() {
        return 200;
    }

    @Override
    public void setBatchMode(boolean enabled) {
        if (enabled == isBatchModeEnabled()) return;
        super.setBatchMode(enabled);
        kernel.wakeUp();
        IGregTechTileEntity te = getBaseMetaTileEntity();
        if (te != null) te.markDirty();
    }

    private int maxPlanningRoots() {
        return isBatchModeEnabled() ? CenterPlanner.MAX_BATCH_ROOTS : CenterPlanner.MAX_ROOTS;
    }

    public String configureQueue(EntityPlayer player, boolean enabled) {
        if (!canEditGraphs(player)) return "status.read_only";
        queueMode = enabled;
        queueParallel = 0;
        planningRootLimit = maxPlanningRoots();
        nextProbe = 0;
        kernel.wakeUp();
        getBaseMetaTileEntity().markDirty();
        return "status.saved";
    }

    public boolean canResolveFault(EntityPlayer player) {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        return te != null && !te.isClientSide() && te.getMetaTileEntity() == this && isAuthorizedForFault(te, player);
    }

    private boolean isAuthorizedForFault(IGregTechTileEntity te, EntityPlayer player) {
        if (te == null || te.isClientSide() || player == null) return false;
        if (player.worldObj != te.getWorld() || !te.isUseableByPlayer(player)) return false;
        if (player.canCommandSenderUseCommand(2, "gtsrfault")) return true;
        UUID ownerUuid = te.getOwnerUuid();
        if (ownerUuid != null && ownerUuid.equals(player.getUniqueID())) return true;
        String ownerName = te.getOwnerName();
        return ownerName != null && !ownerName.isEmpty() && ownerName.equals(player.getCommandSenderName());
    }

    /** Clears a quarantined admission fault without unresolved debt after operator/owner inspection. */
    public CenterAdmissionFault.FaultResolutionResult clearAdmissionFault(EntityPlayer player, UUID expectedFaultId) {
        return resolveAdmissionFault(player, expectedFaultId, false);
    }

    /** Writes off a quarantined admission fault (including unresolved debt) after operator/owner inspection. */
    public CenterAdmissionFault.FaultResolutionResult writeOffAdmissionFault(EntityPlayer player,
        UUID expectedFaultId) {
        return resolveAdmissionFault(player, expectedFaultId, true);
    }

    private CenterAdmissionFault.FaultResolutionResult resolveAdmissionFault(EntityPlayer player, UUID expectedFaultId,
        boolean writeOff) {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        boolean instanceMatches = te != null && !te.isClientSide() && te.getMetaTileEntity() == this;
        boolean authorized = isAuthorizedForFault(te, player);
        CenterAdmissionFault.ResolutionOutcome outcome = CenterAdmissionFault
            .evaluateResolution(admissionFault, authorized, instanceMatches, expectedFaultId, writeOff);
        if (outcome.isResolved()) {
            admissionFault = null;
            planningRootLimit = maxPlanningRoots();
            nextProbe = 0;
            kernel.wakeUp();
            te.markDirty();
        }
        return outcome.result;
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity te, ForgeDirection side, ForgeDirection facing, int colorIndex,
        boolean active, boolean redstone) {
        ITexture casing = Textures.BlockIcons.getCasingTextureForId(CenterStructure.casingTexture(textureTier));
        if (side != facing) return new ITexture[] { casing };
        return new ITexture[] { casing,
            TextureFactory.of(
                active ? Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL_ACTIVE
                    : Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL) };
    }

    @Override
    public byte getUpdateData() {
        return (byte) (textureTier + 1);
    }

    @Override
    public void onValueUpdate(byte value) {
        textureTier = value >= 1 && value <= CenterStructure.TOWER_TIERS ? value - 1 : -1;
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        var tooltip = new MultiblockTooltipBuilder();
        for (String line : structureDescription()) tooltip.addStructureInfo(line);
        tooltip.addSubChannelUsage(GTSRStructureChannels.CASING);
        return tooltip.toolTipFinisher("GTSR");
    }

    @Override
    public int getMaxEfficiency(ItemStack stack) {
        return 10000;
    }

    @Override
    public boolean getDefaultHasMaintenanceChecks() {
        return false;
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        return CheckRecipeResultRegistry.NO_RECIPE;
    }

    @Override
    protected void runMachine(IGregTechTileEntity te, long tick) {
        // GT uses the mirrored progress and products for its GUI. The center owns all transactions.
    }

    @Override
    public void onScrewdriverRightClick(ForgeDirection side, EntityPlayer player, float x, float y, float z,
        ItemStack tool) {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        if (te.isClientSide() || side != te.getFrontFacing()) return;
        if (player.isSneaking()) {
            selectedSlot = (selectedSlot + 1) % modules.length;
            te.markDirty();
            player.addChatMessage(new ChatComponentText("Module pad " + (selectedSlot + 1) + "/36"));
        } else player.addChatMessage(new ChatComponentText(changeModule(te, selectedSlot)));
    }

    public boolean installModuleFromBus(int slot) {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        if (te == null || te.isClientSide() || slot < 0 || slot >= grades.length || grades[slot] != 0) return false;
        return changeModule(te, slot).startsWith("Installed ");
    }

    public int batchProgress() {
        return elapsed;
    }

    public long batchSequence() {
        return sequence;
    }

    private String changeModule(IGregTechTileEntity te, int slot) {
        return changeModule(te, slot, null, 0);
    }

    public String applyModuleEdit(EntityPlayer player, int slot, int choice, int grade) {
        if (!canEditGraphs(player) || slot < 0 || slot >= grades.length || choice < -1 || choice >= MODULES.length)
            return "module.invalid";
        IGregTechTileEntity te = getBaseMetaTileEntity();
        if (choice == -1) {
            if (grades[slot] != grade || grade < 1) return "module.invalid";
            return changeModule(te, slot).startsWith("Module package") ? "module.removed" : "module.blocked";
        }
        CenterModule module = MODULES[choice];
        int kind = slot % 6 == 0 ? 0 : slot % 6 <= 2 ? 1 : 2;
        if (module.kind != kind || !module.acceptsGrade(grade, structure.tier(te))) return "module.invalid";
        if (grades[slot] != 0) return "module.occupied";
        String result = changeModule(te, slot, module, grade);
        return result.startsWith("Installed ") ? "module.installed"
            : result.startsWith("No compatible") ? "module.no_pack" : "module.blocked";
    }

    private String changeModule(IGregTechTileEntity te, int slot, CenterModule choice, int choiceGrade) {
        if (debugBuild != null || totalTicks > 0 || (structure.sectorMask(te) & 1 << (slot / 6)) == 0) {
            return "The center must be formed and between batches.";
        }
        if (pendingItems.size() >= CenterPlanner.MAX_OUTPUTS) return "The shared output is full.";
        if (grades[slot] > 0) {
            CenterModule module = MODULES[modules[slot]];
            if (!structure.remove(te, slot, module, grades[slot])) return "Module removal could not be verified.";
            pendingItems.add(CenterModuleItems.stack(module, grades[slot]));
            mirrorBatchOutputs();
            grades[slot] = 0;
            installedModuleMask &= ~(1L << slot);
            brokenModuleMask &= ~(1L << slot);
            if (installedModuleCount > 0) installedModuleCount--;
            rebuildCompiledGraphs();
            invalidatePlanCaches();
            wakeUpKernel(te);
            markDirtyTracked(te);
            return "Module package queued at the shared output.";
        }
        int type = slot % 6;
        int kind = type == 0 ? 0 : type <= 2 ? 1 : 2;
        int tier = structure.tier(te);
        List<ItemStack> supply = CenterHatchIO.readItemSupply(mInputBusses, mDualInputHatches, collectMeItemSources());
        for (int i = 0, n = supply.size(); i < n; i++) {
            ItemStack pack = supply.get(i);
            CenterModule module = CenterModuleItems.moduleOf(pack);
            int grade = CenterModuleItems.gradeOf(pack);
            if (choice != null && (module != choice || grade != choiceGrade)) continue;
            if (module == null || module.kind != kind || !module.acceptsGrade(grade, tier)) continue;
            if (!structure.canInstall(te, slot, module, grade)) return "The module installation is not ready.";
            if (!CenterHatchIO.takePackageFromBuses(mInputBusses, mDualInputHatches, pack))
                return "No compatible package in the input bus.";
            if (!structure.install(te, slot, module, grade)) {
                // Same-thread validation normally cannot change, but a failed commit must retain the paid item.
                ItemStack returned = pack.copy();
                returned.stackSize = 1;
                pendingItems.add(returned);
                mirrorBatchOutputs();
                te.markDirty();
                return "The module installation is not ready.";
            }
            modules[slot] = module.ordinal();
            grades[slot] = grade;
            installedModuleMask |= 1L << slot;
            brokenModuleMask &= ~(1L << slot);
            installedModuleCount++;
            rebuildCompiledGraphs();
            invalidatePlanCaches();
            wakeUpKernel(te);
            markDirtyTracked(te);
            return "Installed " + module.key + " " + grade;
        }
        return "No compatible package in the input bus.";
    }

    /** Visual snapshots contain only installed virtual ownership; real-sector pauses do not erase the model. */
    public int[] installedModuleTypes() {
        int[] snapshot = modules.clone();
        for (int i = 0; i < snapshot.length; i++)
            if (grades[i] <= 0 || !structure.moduleIntact(getBaseMetaTileEntity(), i, MODULES[modules[i]], grades[i]))
                snapshot[i] = -1;
        return snapshot;
    }

    public int[] installedModuleGrades() {
        int[] snapshot = grades.clone();
        for (int i = 0; i < snapshot.length; i++) if (snapshot[i] > 0
            && !structure.moduleIntact(getBaseMetaTileEntity(), i, MODULES[modules[i]], snapshot[i])) snapshot[i] = 0;
        return snapshot;
    }

    public long moduleVisualRevision() {
        return structure.moduleRevision();
    }

    public NBTTagCompound operationStatus() {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        NBTTagCompound tag = new NBTTagCompound();
        tag.setBoolean("ModuleMigrationPending", isModuleMigrationPending());
        if (isModuleMigrationPending()) tag.setString("ModuleMigrationProblem", moduleMigrationProblem());
        tag.setBoolean("GraphLocked", graphEditLocked());
        tag.setBoolean("QueueMode", queueMode);
        tag.setBoolean("BatchMode", isBatchModeEnabled());
        tag.setInteger("ConfiguredBatchModifier", isBatchModeEnabled() ? getMaxBatchSize() : 1);
        tag.setInteger("QueueParallel", Math.min(queueParallel, powerParallel));
        int sectors = structure.sectorMask(te);
        tag.setInteger("Tier", structure.tier(te));
        tag.setInteger("Sectors", sectors);
        tag.setBoolean("Formed", mMachine);
        tag.setInteger("Ports", portCount());
        tag.setInteger("PortLimit", MAX_PORTS);
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        tag.setBoolean(
            "CheckingFormation",
            awaitingStructureReview || !mMachine && tile != null && structure.isCheckingFormation(tile));
        tag.setBoolean("Active", te.isActive());
        int installed = 0;
        long m = installedModuleMask;
        while (m != 0L) {
            int i = Long.numberOfTrailingZeros(m);
            m &= m - 1L;
            if (grades[i] > 0 && (sectors & 1 << i / 6) != 0) installed++;
        }
        tag.setInteger("Installed", installed);
        tag.setInteger("BrokenModules", Long.bitCount(brokenModuleMask));
        tag.setLong("BrokenModuleMask", brokenModuleMask);
        tag.setInteger("Graphs", graphs.size());
        tag.setInteger("MigrationOverflowCount", migrationOverflowCount);
        tag.setInteger("Elapsed", elapsed);
        tag.setInteger("Duration", totalTicks);
        if (admissionFault != null) {
            tag.setBoolean("PaymentFault", true);
            tag.setString("FaultId", admissionFault.faultId.toString());
            tag.setString("FaultStage", admissionFault.stage.name());
            tag.setString("FaultStatus", admissionFault.status.name());
            tag.setBoolean("FaultHasDebt", admissionFault.hasUnresolvedDebt);
            tag.setString("FaultSummaryCode", admissionFault.summaryCode);
            tag.setLong("FaultBatchSequence", admissionFault.batchSequence);
            tag.setLong("FaultCreatedTick", admissionFault.createdTick);
        }
        tag.setLong("Energy", energyTotal);
        tag.setInteger("BatchModules", batchModules);
        tag.setInteger("BatchRounds", batchRounds);
        tag.setLong("Steam", steamTotal);
        writeBillDetails(tag, "");
        SteamGrade steam = STEAMS[steamKind];
        SteamFuel fuel = SteamFuel.values()[steamKind];
        int divisor = baseWorkTicks == 0 ? steam.getDivisor() : steamDivisor(fuel, fixedSteamSettlement);
        long units = fixedSteamSettlement ? batchSteamUnits : tickCeiling(steamTotal, divisor);
        tag.setInteger("SteamDensity", divisor);
        tag.setLong("SteamUnits", units);
        if (totalTicks > 0) {
            int paymentTicks = !fixedSteamSettlement && baseWorkTicks > 0 ? baseWorkTicks : totalTicks;
            int work = !fixedSteamSettlement && baseWorkTicks > 0 ? Math.min(fuel.speed(), paymentTicks) : 1;
            long peakSteam = baseWorkTicks == 0 ? SteamWorkBudget.peak(units, paymentTicks, 1)
                : tickCeiling(SteamWorkBudget.peak(steamTotal, paymentTicks, work), divisor);
            tag.setLong("SteamPeak", peakSteam);
            tag.setLong("EnergyPeak", SteamWorkBudget.peak(energyTotal, paymentTicks, work));
        }
        Fluid steamFluid = steam.resolveFluid();
        if (steamFluid != null) tag.setString("SteamFluid", steamFluid.getName());
        tag.setLong("Power", getMaxInputEu());
        long voltage = maxEnergyHatchEuPerTick();
        tag.setLong("Voltage", voltage);
        tag.setLong("MaxEnergyHatchEuPerTick", voltage);
        IdleReason reason = resolveCurrentIdleReason();
        tag.setString("IdleReason", reason.name());
        String detailKey = "";
        if (graphEditLocked() && reason == stalled) detailKey = stallReason;
        else if ((reason == IdleReason.INSUFFICIENT_ENERGY_HATCH_TIER || reason == IdleReason.INSUFFICIENT_ENERGY)
            && voltage == 0) detailKey = energyPortRejected ? "energy_port_rejected" : "no_energy_port";
        else if (reason == IdleReason.OUTPUT_FULL && !graphEditLocked()) {
            if (!pendingItems.isEmpty()) detailKey = "item_output";
            else if (!pendingFluids.isEmpty()) detailKey = "fluid_output";
        } else if (reason == IdleReason.NO_VALID_RECIPE || reason == IdleReason.MISSING_MODULE_FOR_STEP
            || reason == IdleReason.INSUFFICIENT_STEAM) detailKey = idleSubreason;
        tag.setString("IdleReasonKey", detailKey.isEmpty() ? reason.translationKey : IdleReason.KEY_PREFIX + detailKey);
        tag.setLong("IdleRequiredEut", lastIdleRequiredEut);
        tag.setLong("IdleAvailableEut", lastIdleAvailableEut);
        tag.setString("IdleDetail", lastIdleDetail);
        NBTTagList boosts = new NBTTagList();
        for (int i = 0; i < boostFluids.length; i++) {
            NBTTagCompound row = new NBTTagCompound();
            Fluid material = CenterPlanner.boostFluid(i);
            if (material != null) row.setString("FluidName", material.getName());
            row.setInteger("Amount", boostFluids[i]);
            boosts.appendTag(row);
        }
        tag.setTag("BoostCosts", boosts);
        return tag;
    }

    private void writeBillDetails(NBTTagCompound tag, String prefix) {
        int parallel = totalTicks > elapsed ? batchParallel : queueParallel;
        int used = totalTicks > elapsed ? Math.min(batchRoots, parallel) : 0;
        tag.setInteger(prefix + "PowerParallel", powerParallel);
        tag.setInteger(prefix + "TotalParallel", parallel);
        tag.setInteger(prefix + "UsedParallel", used);
        tag.setInteger(prefix + "IdleParallel", Math.max(0, parallel - used));
        tag.setInteger(prefix + "BatchRoots", batchRoots);
        tag.setInteger(prefix + "BatchCapacity", batchCapacity);
        tag.setBoolean(prefix + "Batched", batched);
        tag.setInteger(prefix + "BatchModifier", batchModifier);
        tag.setBoolean(prefix + "BillBreakdownKnown", billBreakdownKnown);
        tag.setLong(prefix + "ProcessingEnergy", processingEnergy);
        tag.setLong(prefix + "MaintenanceEnergy", maintenanceEnergy);
        tag.setLong(prefix + "ProcessingSteam", processingSteam);
        tag.setLong(prefix + "MaintenanceSteam", maintenanceSteam);
        tag.setDouble(prefix + "WeightedTicks", weightedTicks);
        tag.setTag(prefix + "ChainTimes", chainTimes.copy());
    }

    public NBTTagCompound terminalState() {
        NBTTagCompound tag = operationStatus();
        tag.setIntArray("Modules", modules.clone());
        tag.setIntArray("Grades", grades.clone());
        int[] packs = new int[MODULES.length * 3];
        List<ItemStack> itemSupply = CenterHatchIO
            .readItemSupply(mInputBusses, mDualInputHatches, collectMeItemSources());
        for (int i = 0, n = itemSupply.size(); i < n; i++) {
            ItemStack item = itemSupply.get(i);
            CenterModule module = CenterModuleItems.moduleOf(item);
            if (module != null) {
                int type = module.ordinal() * 3 + CenterModuleItems.gradeOf(item) - 1;
                packs[type] += Math.min(Math.max(0, item.stackSize), Integer.MAX_VALUE - packs[type]);
            }
        }
        tag.setIntArray("Packs", packs);
        NBTTagList fluids = new NBTTagList();
        List<CenterHatchIO.FluidSupplySlot> fluidSupply = CenterHatchIO
            .readFluidSupply(mInputHatches, mDualInputHatches, collectMeFluidSources());
        tag.setInteger("SteamSpeedTenths", maxAcceptedSteamSpeedTenths(tag.getInteger("Tier"), fluidSupply));
        for (int i = 0, n = fluidSupply.size(); i < n; i++) {
            FluidStack fluid = fluidSupply.get(i)
                .get();
            if (fluid != null && fluid.amount > 0 && fluids.tagCount() < 32) {
                NBTTagCompound available = new NBTTagCompound();
                available.setString(
                    "FluidName",
                    fluid.getFluid()
                        .getName());
                available.setInteger("Amount", fluid.amount);
                fluids.appendTag(available);
            }
        }
        tag.setTag("Fluids", fluids);
        return tag;
    }

    public NBTTagList terminalLedger() {
        return ledger.save();
    }

    public long terminalLedgerRevision() {
        return ledger.revision();
    }

    public boolean resetTerminalLedger(EntityPlayer player) {
        if (!canEditGraphs(player)) return false;
        ledger.clear();
        getBaseMetaTileEntity().markDirty();
        return true;
    }

    /** Includes an unfinished batch waiting for fuel, power or cooling. */
    public boolean graphEditLocked() {
        return elapsed < totalTicks;
    }

    public boolean setGraphs(List<CenterGraph> config) {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        if (graphEditLocked() || te == null
            || te.isClientSide()
            || config.size() > CenterGraph.MAX_GRAPHS
            || config.stream()
                .filter(g -> g.enabled && g.fallback())
                .count() > 1)
            return false;
        List<CenterGraph> next = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        long sequence = nextGraphId;
        for (CenterGraph graph : config) {
            if (graph.id >= Long.MAX_VALUE - CenterGraph.MAX_GRAPHS) return false;
            if (graph.id > 0 && !ids.add(graph.id)) return false;
            if (graph.id >= sequence) sequence = graph.id + 1;
        }
        for (CenterGraph graph : config) {
            if (graph.id == 0) graph = graph.withId(sequence++);
            next.add(graph);
        }
        if (!CenterGraph.validateAcyclic(next).valid) return false;
        graphs.clear();
        graphs.addAll(next);
        configuredGraphs = true;
        legacyGraphsBackup = null;
        migrationOverflowCount = 0;
        nextGraphId = sequence;
        graphRevision++;
        rebuildCompiledGraphs();
        invalidatePlanCaches();
        planningRootLimit = maxPlanningRoots();
        kernel.wakeUp();
        te.markDirty();
        return true;
    }

    public long graphRevision() {
        return graphRevision;
    }

    public int graphCapacity() {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        if (te == null) return 0;
        int mask = structure.sectorMask(te);
        int count = 0;
        long m = installedModuleMask;
        while (m != 0L) {
            int i = Long.numberOfTrailingZeros(m);
            m &= m - 1L;
            if ((mask & 1 << (i / 6)) != 0 && grades[i] > 0
                && MODULES[modules[i]] == CenterModule.LOGISTICS
                && structure.moduleIntact(te, i, CenterModule.LOGISTICS, grades[i])) count += grades[i];
        }
        return count;
    }

    public long lastGraphId() {
        return graphs.isEmpty() ? -1 : graphs.get(graphs.size() - 1).id;
    }

    public List<CenterGraph> graphSnapshot() {
        return Collections.unmodifiableList(new ArrayList<>(graphs));
    }

    public boolean canEditGraphs(EntityPlayer player) {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        return te != null && !te.isClientSide()
            && player != null
            && player.worldObj == te.getWorld()
            && te.getMetaTileEntity() == this
            && te.isUseableByPlayer(player);
    }

    public String applyWandDebug(EntityPlayer player, boolean fluids, boolean energy, boolean quick) {
        if (!canEditGraphs(player)
            || !player.capabilities.isCreativeMode && !player.canCommandSenderUseCommand(2, "gtsrdebug"))
            return "gtsr.wand.debug.denied";
        if (quick && (debugBuild != null || elapsed < totalTicks)) return "gtsr.wand.debug.build_busy";
        IGregTechTileEntity te = getBaseMetaTileEntity();
        debugIgnoreFluids = fluids;
        debugIgnoreEnergy = energy;
        if (quick) debugBuild = structure.debugBuild(te, player, modules, grades);
        te.markDirty();
        return quick ? "gtsr.wand.debug.build_started" : "gtsr.wand.debug.applied";
    }

    /** Only registered presets may allocate a linked bundle. Ordinary edits must still reference known IDs. */
    public boolean importGraphPreset(EntityPlayer player, long expectedRevision, CenterPresets.Preset preset,
        String[] names) {
        if (graphEditLocked() || !canEditGraphs(player)
            || expectedRevision != graphRevision
            || !preset.importable()
            || graphs.size() + preset.chainCount() > graphCapacity()) return false;
        return setGraphs(preset.appendTo(graphs, nextGraphId, names));
    }

    public boolean applyGraphEdit(EntityPlayer player, long expectedRevision, List<CenterGraph> edit) {
        if (graphEditLocked() || !canEditGraphs(player) || expectedRevision != graphRevision) return false;
        Set<Long> known = new HashSet<>();
        for (CenterGraph graph : graphs) known.add(graph.id);
        if (edit.stream()
            .anyMatch(graph -> graph.id != 0 && !known.contains(graph.id))) return false;
        if (edit.size() > Math.max(graphCapacity(), graphs.size())) return false;
        return setGraphs(edit);
    }

    @Override
    public void onPostTick(IGregTechTileEntity te, long tick) {
        long measured = CenterTickTiming.begin();
        try {
            tickCenter(te, tick);
        } finally {
            CenterTickTiming.end(te, CenterTickTiming.Stage.TOTAL, measured);
        }
    }

    private void tickCenter(IGregTechTileEntity te, long tick) {
        if (te.isServerSide() && debugBuild == null) refreshFormation(te, tick);
        long measured = CenterTickTiming.begin();
        try {
            super.onPostTick(te, tick);
        } finally {
            CenterTickTiming.end(te, CenterTickTiming.Stage.BASE, measured);
        }
        if (te.isClientSide()) {
            visual.observe(this, tick, false, 0, 0, true);
            return;
        }
        try {
            tickBatch(te, tick);
        } finally {
            mirrorProgress();
            if (mOutputItems == null && !pendingItems.isEmpty() || mOutputFluids == null && !pendingFluids.isEmpty())
                mirrorBatchOutputs();
            visual.observe(this, tick, mMachine, mProgresstime, mMaxProgresstime, true);
            boolean fireboxWorking = mMachine && te.isActive();
            if (CenterSteadyStateGate
                .shouldUpdateFirebox(towerFireboxSynced, lastTowerFireboxWorking, fireboxWorking)) {
                lastTowerFireboxWorking = fireboxWorking;
                towerFireboxSynced = true;
                structure.updateTowerFireboxWork(te, fireboxWorking);
            }
        }
    }

    private static void setActiveIfChanged(IGregTechTileEntity te, boolean active) {
        if (CenterSteadyStateGate.shouldUpdateActive(te.isActive(), active)) {
            te.setActive(active);
        }
    }

    private void mirrorProgress() {
        mProgresstime = elapsed;
        mMaxProgresstime = totalTicks;
    }

    private void flushDirtyBoundary(IGregTechTileEntity te) {
        long maintTime = CenterTickTiming.begin();
        try {
            if (kernel.maintenance()
                .consumeDirtyOnBoundary() && te != null) {
                try {
                    markDirtyTracked(te);
                } catch (RuntimeException failure) {
                    if (admissionFault == null) {
                        quarantineSingleTickFault(
                            te,
                            CenterAdmissionFault.FaultStage.LATE_MARK_DIRTY,
                            sequence,
                            "gtsr.orecenter.fault.late_mark_dirty",
                            markDirtyFaultEntries(),
                            false);
                    }
                }
            }
        } finally {
            CenterTickTiming.end(te, CenterTickTiming.Stage.MAINTENANCE, maintTime);
        }
    }

    private void tickBatch(IGregTechTileEntity te, long tick) {
        awaitingStructureReview = false;
        if (admissionFault != null) {
            flushDirtyBoundary(te);
            setActiveIfChanged(te, false);
            return;
        }
        if (plannedBatchMode != isBatchModeEnabled()) {
            plannedBatchMode = isBatchModeEnabled();
            planningRootLimit = maxPlanningRoots();
            wakeUpKernel(te);
            markDirtyTracked(te);
        }
        if (debugBuild != null) {
            setActiveIfChanged(te, false);
            runDebugBuild(te);
            return;
        }
        long maintTime = CenterTickTiming.begin();
        try {
            if ((tick % 20) == 0 && plannedMask != 0 && elapsed >= totalTicks) drainCooling(te);
            if (!mMachine || !structure.isExecutionReady(te) || !hasRequiredPorts()) {
                flushDirtyBoundary(te);
                setActiveIfChanged(te, false);
                return;
            }
            if (installedModuleMask != 0L) {
                long m = installedModuleMask;
                int scannedModules = 0;
                while (m != 0L) {
                    int i = Long.numberOfTrailingZeros(m);
                    m &= m - 1L;
                    if (grades[i] == 0) continue;
                    scannedModules++;
                    CenterModule module = MODULES[modules[i]];
                    if (structure.moduleBroken(i, module, grades[i])) {
                        grades[i] = 0;
                        installedModuleMask &= ~(1L << i);
                        brokenModuleMask |= 1L << i;
                        if (installedModuleCount > 0) installedModuleCount--;
                        rebuildCompiledGraphs();
                        invalidatePlanCaches();
                        wakeUpKernel(te);
                        markDirtyTracked(te);
                    }
                }
                if (scannedModules > 0) {
                    CenterTickTiming.recordOps(te, 0, scannedModules, 0, 0, 0, 0, 0);
                }
            }
        } finally {
            CenterTickTiming.end(te, CenterTickTiming.Stage.MAINTENANCE, maintTime);
        }
        if (elapsed < totalTicks) {
            payTick(te);
            if (elapsed < totalTicks) {
                return;
            }
            kernel.maintenance()
                .resetCoolingTimer();
            flushDirtyBoundary(te);
            drainOutput(te);
        } else if (tick % 10 == 0) {
            drainOutput(te);
        }
        if (!pendingItems.isEmpty() || !pendingFluids.isEmpty()) {
            kernel.backoff()
                .onIdle(tick);
            setActiveIfChanged(te, false);
            return;
        }
        totalTicks = elapsed = 0;
        tryStartSingleTickBatch(te, tick);
        boolean activeNow = elapsed < totalTicks && te.isAllowedToWork();
        setActiveIfChanged(te, activeNow);
        if (activeNow) {
            visual.advanced(te.getTimer());
        }
    }

    private CenterMeInputs.ItemSources collectMeItemSources() {
        if (mInputBusses.isEmpty()) return null;
        CenterMeInputs.ItemSources sources = null;
        int queried = 0;
        for (int i = 0, n = mInputBusses.size(); i < n; i++) {
            MTEHatchInputBus bus = mInputBusses.get(i);
            if (bus != null && bus.getClass() == MTEHatchInputBusME.class) {
                if (sources == null) sources = new CenterMeInputs.ItemSources();
                sources.add(bus);
                queried++;
            }
        }
        if (queried > 0) {
            CenterTickTiming.recordOps(getBaseMetaTileEntity(), queried, 0, 0, 0, 0, 0, 0);
        }
        return sources;
    }

    private CenterMeInputs.FluidSources collectMeFluidSources() {
        if (mInputHatches.isEmpty()) return null;
        CenterMeInputs.FluidSources sources = null;
        int queried = 0;
        for (int i = 0, n = mInputHatches.size(); i < n; i++) {
            MTEHatchInput hatch = mInputHatches.get(i);
            if (hatch != null && CenterMeInputs.supportsFluid(hatch)) {
                if (sources == null) sources = new CenterMeInputs.FluidSources();
                sources.add(hatch);
                queried++;
            }
        }
        if (queried > 0) {
            CenterTickTiming.recordOps(getBaseMetaTileEntity(), queried, 0, 0, 0, 0, 0, 0);
        }
        return sources;
    }

    private boolean hasPotentiallyStockedMeInput(IGregTechTileEntity te) {
        int queried = 0;
        for (int i = 0, n = mInputBusses.size(); i < n; i++) {
            MTEHatchInputBus bus = mInputBusses.get(i);
            if (bus == null || bus.getClass() != MTEHatchInputBusME.class) continue;
            MTEHatchInputBusME meBus = (MTEHatchInputBusME) bus;
            if (!meBus.isValid() || !meBus.isAllowedToWork()
                || !meBus.getProxy()
                    .isActive())
                continue;
            queried++;
            try {
                if (meBus.getProxy()
                    .getStorage()
                    .getItemInventory()
                    .getStorageList()
                    .isEmpty()) continue;
                for (int s = 0; s < MTEHatchInputBusME.SLOT_COUNT; s++) {
                    if (meBus.getSlotConfig(s) != null) {
                        CenterTickTiming.recordOps(te, queried, 0, 0, 0, 0, 0, 0);
                        return true;
                    }
                }
            } catch (GridAccessException ignored) {
                // Offline ME bus provides no input.
            }
        }
        for (int i = 0, n = mInputHatches.size(); i < n; i++) {
            MTEHatchInput hatch = mInputHatches.get(i);
            if (hatch == null || !CenterMeInputs.supportsFluid(hatch)) continue;
            MTEHatchInputME meHatch = (MTEHatchInputME) hatch;
            if (!meHatch.isValid() || !meHatch.isAllowedToWork()
                || !meHatch.getProxy()
                    .isActive())
                continue;
            queried++;
            try {
                if (meHatch.getProxy()
                    .getStorage()
                    .getFluidInventory()
                    .getStorageList()
                    .isEmpty()) continue;
                for (int s = 0; s < MTEHatchInputME.SLOT_COUNT; s++) {
                    if (meHatch.getSlotConfig(s) != null) {
                        CenterTickTiming.recordOps(te, queried, 0, 0, 0, 0, 0, 0);
                        return true;
                    }
                }
            } catch (GridAccessException ignored) {
                // Offline ME fluid hatch provides no input.
            }
        }
        if (queried > 0) {
            CenterTickTiming.recordOps(te, queried, 0, 0, 0, 0, 0, 0);
        }
        return false;
    }

    private void tryStartSingleTickBatch(IGregTechTileEntity te, long tick) {
        if (!te.isAllowedToWork()) return;
        if (!kernel.backoff()
            .shouldProbe(tick)) return;
        if (!structure.isNewBatchReady(te)) {
            awaitingStructureReview = true;
            kernel.backoff()
                .onIdle(tick);
            return;
        }
        boolean physicalEmpty = CenterHatchIO
            .canSkipEmptyAdmission(mInputBusses, mInputHatches, mDualInputHatches, null, null);
        if (physicalEmpty && !hasPotentiallyStockedMeInput(te)) {
            lastHadAnyInput = false;
            clearPlannerBlockers();
            lastIdleReason = IdleReason.NO_INPUTS;
            planningRootLimit = maxPlanningRoots();
            kernel.backoff()
                .onIdle(tick);
            return;
        }
        CenterMeInputs.ItemSources meItemSources = collectMeItemSources();
        CenterMeInputs.FluidSources meFluidSources = collectMeFluidSources();
        if (physicalEmpty && CenterHatchIO
            .canSkipEmptyAdmission(mInputBusses, mInputHatches, mDualInputHatches, meItemSources, meFluidSources)) {
            lastHadAnyInput = false;
            clearPlannerBlockers();
            lastIdleReason = IdleReason.NO_INPUTS;
            planningRootLimit = maxPlanningRoots();
            kernel.backoff()
                .onIdle(tick);
            return;
        }
        int tier = plannedTier;
        int mask = plannedMask;
        int[][] counts = new int[MODULES.length][3];
        int[] best = new int[MODULES.length];
        int logistics = 0;
        int scannedModules = 0;
        long m = installedModuleMask;
        while (m != 0L) {
            int i = Long.numberOfTrailingZeros(m);
            m &= m - 1L;
            if (grades[i] <= 0 || (mask & 1 << (i / 6)) == 0) continue;
            scannedModules++;
            CenterModule module = MODULES[modules[i]];
            if (!module.acceptsGrade(grades[i], tier) || !structure.moduleIntact(te, i, module, grades[i])) continue;
            best[module.ordinal()] = Math.max(best[module.ordinal()], grades[i]);
            counts[module.ordinal()][grades[i] - 1]++;
            if (module == CenterModule.LOGISTICS) logistics += grades[i];
        }
        if (scannedModules > 0) {
            CenterTickTiming.recordOps(te, 0, scannedModules, 0, 0, 0, 0, 0);
        }
        clearPlannerBlockers();
        queueParallel = powerParallel = 0;
        if (logistics == 0) {
            lastHadAnyInput = false;
            idleSubreason = "logistics";
            lastOutputBlocked = false;
            kernel.backoff()
                .onIdle(tick);
            return;
        }
        List<CenterGraph> liveGraphs = configuredGraphs ? assignedGraphs(logistics) : defaultGraphs(best);
        long measured = CenterTickTiming.begin();
        long callStart = measured == 0 ? 0 : System.nanoTime();
        CenterSingleTickKernel.TransactionOutcome txOutcome = CenterSingleTickKernel.SingleTickTransaction
            .run(new CenterSingleTickKernel.TransactionHooks() {

                private CenterHatchIO.WindowSession windowSession;
                private CenterHatchIO.CloseReceipt lastCloseReceipt;
                private CenterHatchIO.InputSnapshot snapshot;
                private CenterPlanner.Batch plannedBatch;
                private SingleTickCommitResult commitResult;

                @Override
                public CenterSingleTickKernel.WindowOpenReceipt startAwareWindow() {
                    windowSession = CenterHatchIO.startAwareHatchWindowSession(
                        mInputBusses,
                        mInputHatches,
                        mDualInputHatches,
                        MTEMineralIntegrationCenter.this);
                    if (windowSession.openSucceeded) {
                        return CenterSingleTickKernel.WindowOpenReceipt.ok(windowSession.opened.size());
                    }
                    int rolledBack = windowSession.openRollbackReceipt != null
                        && windowSession.openRollbackReceipt.allOk ? windowSession.openRollbackReceipt.entries.size()
                            : 0;
                    // Hatch k threw during startRecipeProcessing(); its state is unknown even if [k-1..0] closed
                    // cleanly.
                    CenterSingleTickKernel.RollbackReceipt openRollback = CenterSingleTickKernel.RollbackReceipt
                        .failed(rolledBack, windowSession.failedOpenIndex, true);
                    return CenterSingleTickKernel.WindowOpenReceipt
                        .failed(windowSession.opened.size(), windowSession.failedOpenIndex, openRollback);
                }

                @Override
                public boolean snapshotAndPlan() {
                    long snapTime = CenterTickTiming.begin();
                    CenterTickTiming.recordOps(te, 0, 0, 1, 0, 0, 0, 0);
                    try {
                        snapshot = CenterHatchIO.captureSnapshot(
                            mInputBusses,
                            mInputHatches,
                            mDualInputHatches,
                            meItemSources,
                            meFluidSources);
                    } finally {
                        CenterTickTiming.end(te, CenterTickTiming.Stage.INPUT_SNAPSHOT, snapTime);
                    }
                    if (snapshot == null || snapshot.isEmpty()) {
                        lastHadAnyInput = false;
                        clearPlannerBlockers();
                        lastIdleReason = IdleReason.NO_INPUTS;
                        planningRootLimit = maxPlanningRoots();
                        return false;
                    }
                    boolean allowFluidOnly = hasFluidOnlyGraph(liveGraphs) && snapshot.fluids().length > 0;
                    if (snapshot.items().length == 0 && !allowFluidOnly) {
                        lastHadAnyInput = false;
                        clearPlannerBlockers();
                        lastIdleReason = IdleReason.NO_INPUTS;
                        planningRootLimit = maxPlanningRoots();
                        return false;
                    }
                    lastHadAnyInput = true;
                    CenterPlanner.Session session = null;
                    for (int attempt = 0; attempt < 4; attempt++) {
                        session = planSingleTick(te, liveGraphs, snapshot, counts, tier, mask, meFluidSources);
                        queueParallel = session.parallelLimit();
                        powerParallel = session.powerParallel();
                        int retryLimit = session.smallerRootLimit();
                        if (retryLimit <= 0) break;
                        planningRootLimit = retryLimit;
                    }
                    if (session == null || session.smallerRootLimit() > 0) {
                        lastOutputBlocked = false;
                        return false;
                    }
                    CenterPlanner.Batch batch = session.batch();
                    if (batch == null) {
                        planningRootLimit = maxPlanningRoots();
                        lastOutputBlocked = false;
                        recordPlannerDiagnostics(session);
                        resolveCurrentIdleReason();
                        return false;
                    }
                    plannedBatch = batch;
                    return true;
                }

                @Override
                public boolean validateAndStageOutputs() {
                    long commitTime = CenterTickTiming.begin();
                    try {
                        SingleTickCommitResult[] commitOut = new SingleTickCommitResult[1];
                        if (!commit(te, plannedBatch, tier, snapshot, meFluidSources, commitOut)) {
                            lastOutputBlocked = commitOut[0] != null && commitOut[0].outputBlocked;
                            return false;
                        }
                        commitResult = commitOut[0];
                        return true;
                    } finally {
                        CenterTickTiming.end(te, CenterTickTiming.Stage.COMMIT, commitTime);
                    }
                }

                @Override
                public CenterPhase2Logic.AtomicDebitOutcome executeDebits() {
                    long debitTime = CenterTickTiming.begin();
                    try {
                        return CenterHatchIO.InputSnapshot.executeAtomicDebits(commitResult.operations);
                    } finally {
                        CenterTickTiming.end(te, CenterTickTiming.Stage.COMMIT_DEBIT, debitTime);
                    }
                }

                @Override
                public CenterSingleTickKernel.WindowCloseReceipt endAwareWindow() {
                    CenterHatchIO.CloseReceipt raw = CenterHatchIO
                        .endAwareHatchWindowWithReceipt(windowSession.opened, MTEMineralIntegrationCenter.this);
                    lastCloseReceipt = raw;
                    if (measured != 0) CenterTickTiming.planning(te, measured, callStart, System.nanoTime());
                    List<CenterSingleTickKernel.WindowCloseEntry> entries = new ArrayList<>(raw.entries.size());
                    for (int i = 0; i < raw.entries.size(); i++) {
                        CenterHatchIO.CloseEntry entry = raw.entries.get(i);
                        CenterSingleTickKernel.WindowCloseStatus status = switch (entry.status) {
                            case OK -> CenterSingleTickKernel.WindowCloseStatus.OK;
                            case REJECTED -> CenterSingleTickKernel.WindowCloseStatus.REJECTED;
                            case THREW_UNKNOWN -> CenterSingleTickKernel.WindowCloseStatus.THREW_UNKNOWN;
                            case NULL_UNKNOWN -> CenterSingleTickKernel.WindowCloseStatus.NULL_UNKNOWN;
                        };
                        entries.add(
                            new CenterSingleTickKernel.WindowCloseEntry(
                                i,
                                entry.hatch == null ? "hatch#" + i
                                    : entry.hatch.getClass()
                                        .getSimpleName(),
                                status));
                    }
                    return new CenterSingleTickKernel.WindowCloseReceipt(entries, raw.allOk);
                }

                @Override
                public CenterSingleTickKernel.RollbackReceipt rollbackCommittedDebits(
                    CenterSingleTickKernel.WindowCloseReceipt closeReceipt) {
                    lastOutputBlocked = false;
                    List<CenterPhase2Logic.DebitOperation> ops = commitResult == null ? Collections.emptyList()
                        : commitResult.operations;
                    return CenterHatchIO.rollbackOperationsWithReceipt(ops, closeReceipt);
                }

                @Override
                public CenterSingleTickKernel.PublishReceipt publishCommit() {
                    publishCommittedBatch(
                        te,
                        plannedBatch,
                        commitResult.steamKind,
                        commitResult.duration,
                        commitResult.steamAccount,
                        commitResult.preparedOutput);
                    clearPlannerBlockers();
                    kernel.backoff()
                        .onCommit(tick);
                    kernel.maintenance()
                        .consumeDirtyOnBoundary();
                    try {
                        markDirtyTracked(te);
                    } catch (RuntimeException failure) {
                        return CenterSingleTickKernel.PublishReceipt.lateMarkDirtyFailed();
                    }
                    return CenterSingleTickKernel.PublishReceipt.ok();
                }

                @Override
                public void quarantineFault(String reason, int failedIndex, long actualAtFailure) {
                    CenterAdmissionFault.FaultStage stage = switch (reason) {
                        case CenterSingleTickKernel.STAGE_WINDOW_OPEN -> CenterAdmissionFault.FaultStage.WINDOW_OPEN;
                        case CenterSingleTickKernel.STAGE_DEBIT_ROLLBACK -> CenterAdmissionFault.FaultStage.DEBIT_ROLLBACK;
                        case CenterSingleTickKernel.STAGE_DEBIT_THREW -> CenterAdmissionFault.FaultStage.DEBIT_THREW;
                        case CenterSingleTickKernel.STAGE_WINDOW_CLOSE -> CenterAdmissionFault.FaultStage.WINDOW_CLOSE;
                        case CenterSingleTickKernel.STAGE_LATE_MARK_DIRTY -> CenterAdmissionFault.FaultStage.LATE_MARK_DIRTY;
                        default -> CenterAdmissionFault.FaultStage.OUTPUT_COMMIT;
                    };
                    boolean persistenceUnconfirmed = stage == CenterAdmissionFault.FaultStage.LATE_MARK_DIRTY;
                    boolean hasDebt = !persistenceUnconfirmed;
                    String summaryCode = "gtsr.orecenter.fault." + stage.name()
                        .toLowerCase(java.util.Locale.ROOT);
                    long faultSequence = persistenceUnconfirmed ? sequence : sequence + 1L;
                    List<CenterAdmissionFault.FaultEntry> entries = buildTransactionFaultEntries(
                        stage,
                        failedIndex,
                        actualAtFailure,
                        windowSession,
                        lastCloseReceipt,
                        plannedBatch);
                    quarantineSingleTickFault(te, stage, faultSequence, summaryCode, entries, hasDebt);
                }
            });
        if (txOutcome != CenterSingleTickKernel.TransactionOutcome.COMMITTED
            && txOutcome != CenterSingleTickKernel.TransactionOutcome.QUARANTINED) {
            kernel.backoff()
                .onIdle(tick);
        }
    }

    private CenterPlanner.Session planSingleTick(IGregTechTileEntity te, List<CenterGraph> liveGraphs,
        CenterHatchIO.InputSnapshot snapshot, int[][] counts, int tier, int mask,
        CenterMeInputs.FluidSources meFluidSources) {
        CenterTickTiming.recordOps(te, 0, 0, 0, 0, 0, 1, 0);
        CenterGraph.CompiledGraphSet precompiled = compiledGraphs;
        CenterPlanner.Session session = new CenterPlanner.Session(
            liveGraphs,
            snapshot.items(),
            snapshot.fluids(),
            counts,
            tier,
            Integer.bitCount(mask),
            maxEnergyHatchEuPerTick(),
            getMaxInputEu(),
            CenterPlanner.HEAT[tier],
            te.getWorld()
                .getSeed() ^ sequence
                ^ (long) te.getXCoord() * 341873128712L
                ^ (long) te.getZCoord() * 132897987541L,
            debugIgnoreFluids,
            debugIgnoreEnergy,
            planningRootLimit,
            plannedBatchMode ? getMaxBatchSize() : 1,
            routeCache,
            graphRevision,
            precompiled,
            maxAcceptedSteamSpeedTenths(
                tier,
                CenterHatchIO.readFluidSupply(mInputHatches, mDualInputHatches, meFluidSources)),
            chainCompiler,
            planEpoch);
        session.queueMode(queueMode);
        long graph = CenterTickTiming.begin();
        boolean timed = graph != 0;
        long queries = timed ? session.nativeRecipeQueries() : 0;
        long hits = timed ? session.reusedRecipeQueries() : 0;
        long routeHits = timed ? routeCache.hits() : 0;
        int routeChecks = timed ? session.routeChecks() : 0;
        int stockEntries = timed ? session.stockViewEntries() : 0;
        while (!session.advanceUntil(Integer.MAX_VALUE, Long.MAX_VALUE, timed)) {
            // Complete planning synchronously inside the single-tick atomic window.
        }
        if (timed) CenterTickTiming.graph(
            te,
            graph,
            session,
            session.nativeRecipeQueries() - queries,
            session.reusedRecipeQueries() - hits,
            routeCache.hits() - routeHits,
            session.routeChecks() - routeChecks,
            session.stockViewEntries() - stockEntries);
        return session;
    }

    private static final class SingleTickCommitResult {

        final boolean debited;
        final boolean outputBlocked;
        final List<CenterPhase2Logic.DebitOperation> operations;
        final CenterBatchOutput.Prepared preparedOutput;
        final int steamKind;
        final int duration;
        final SteamFuelAccount steamAccount;

        private SingleTickCommitResult(boolean debited, boolean outputBlocked,
            List<CenterPhase2Logic.DebitOperation> operations, CenterBatchOutput.Prepared preparedOutput, int steamKind,
            int duration, SteamFuelAccount steamAccount) {
            this.debited = debited;
            this.outputBlocked = outputBlocked;
            this.operations = operations;
            this.preparedOutput = preparedOutput;
            this.steamKind = steamKind;
            this.duration = duration;
            this.steamAccount = steamAccount;
        }

        static SingleTickCommitResult failed(boolean outputBlocked) {
            return new SingleTickCommitResult(false, outputBlocked, null, null, 0, 0, null);
        }

        static SingleTickCommitResult ok(List<CenterPhase2Logic.DebitOperation> operations,
            CenterBatchOutput.Prepared preparedOutput, int steamKind, int duration, SteamFuelAccount steamAccount) {
            return new SingleTickCommitResult(
                true,
                false,
                operations,
                preparedOutput,
                steamKind,
                duration,
                steamAccount);
        }
    }

    private boolean commit(IGregTechTileEntity te, CenterPlanner.Batch batch, int tier,
        CenterHatchIO.InputSnapshot snapshot, CenterMeInputs.FluidSources meFluidSources,
        SingleTickCommitResult[] out) {
        long validationTime = CenterTickTiming.begin();
        if (!structure.isNewBatchReady(te) || (batch.consumed.isEmpty() && batch.consumedFluids.isEmpty()))
            return false;
        long liveMaxHatchEu = maxEnergyHatchEuPerTick();
        if (!debugIgnoreEnergy && batch.maxRequiredEut > liveMaxHatchEu) {
            lastBlockedByEnergyTier = true;
            lastIdleRequiredEut = batch.maxRequiredEut;
            lastIdleAvailableEut = liveMaxHatchEu;
            lastIdleDetail = voltageTierLabel(batch.maxRequiredEut) + " ("
                + batch.maxRequiredEut
                + " EU/t) > "
                + voltageTierLabel(liveMaxHatchEu)
                + " ("
                + liveMaxHatchEu
                + " EU/t)";
            return false;
        }
        boolean meOutput = hasMeOutput();
        double capacity = outputCapacityRatio(batch, meOutput);
        if (capacity < 1) {
            if (batch.roots > 1 && !meOutput) planningRootLimit = Math.max(1, (int) (batch.roots * capacity));
            out[0] = SingleTickCommitResult.failed(true);
            return false;
        }
        if (!meOutput && !batch.outputFluids.isEmpty() && stageFluidOutputs(batch.outputFluids) == null) {
            out[0] = SingleTickCommitResult.failed(true);
            return false;
        }
        SteamFuelAccount nextSteamAccount = steamAccount;
        SteamFuel creditedFuel = steamAccount.fuel();
        if (!fixedSteamSettlement && creditedFuel != null) nextSteamAccount = steamAccount
            .withBillingDivisor(steamDivisor(creditedFuel, false), steamDivisor(creditedFuel, true));
        int accepted = 0;
        if (!debugIgnoreFluids) {
            List<CenterHatchIO.FluidSupplySlot> dedicated = CenterHatchIO.steamSupply(steamHatches);
            List<CenterHatchIO.FluidSupplySlot> supply = new ArrayList<>(dedicated);
            supply.addAll(CenterHatchIO.readFluidSupply(mInputHatches, mDualInputHatches, meFluidSources));
            Map<CenterHatchIO.FluidSupplySlot, Integer> ingredientReservations = Collections.emptyMap();
            if (!batch.consumedFluids.isEmpty()) {
                ingredientReservations = new LinkedHashMap<>();
                for (int i = 0, n = batch.consumedFluids.size(); i < n; i++) {
                    CenterHatchIO.reserveFluid(supply, batch.consumedFluids.get(i), ingredientReservations);
                }
            }
            accepted = chooseSteam(batch, tier, dedicated, ingredientReservations, nextSteamAccount);
            if (accepted < 0) accepted = chooseSteam(batch, tier, supply, ingredientReservations, nextSteamAccount);
            if (accepted < 0) {
                lastBlockedBySteam = true;
                return false;
            }
        }
        SteamFuel fuel = SteamFuel.values()[accepted];
        int duration = steamDuration(batch.ticks, fuel);
        if (!debugIgnoreEnergy && SteamWorkBudget.peak(batch.energy, duration, 1) > getMaxInputEu()) {
            lastBlockedByEnergy = true;
            lastIdleRequiredEut = SteamWorkBudget.peak(batch.energy, duration, 1);
            lastIdleAvailableEut = getMaxInputEu();
            return false;
        }
        CenterBatchOutput.Prepared prepared = new CenterBatchOutput.Prepared(batch.outputs);
        prepared.advance(Long.MAX_VALUE);
        List<CenterPhase2Logic.DebitOperation> operations = snapshot.buildAtomicDebits(batch);
        if (operations == null) {
            return false;
        }
        CenterTickTiming.end(te, CenterTickTiming.Stage.COMMIT_VALIDATION, validationTime);
        out[0] = SingleTickCommitResult.ok(operations, prepared, accepted, duration, nextSteamAccount);
        return true;
    }

    private void publishCommittedBatch(IGregTechTileEntity te, CenterPlanner.Batch batch, int accepted, int duration,
        SteamFuelAccount nextSteamAccount, CenterBatchOutput.Prepared preparedOutput) {
        long publicationTime = CenterTickTiming.begin();
        SteamFuel fuel = SteamFuel.values()[accepted];
        elapsed = 0;
        if (baseWorkTicks == 0 && coolingSteam > 0) legacyCoolingFuel = SteamFuel.values()[steamKind];
        baseWorkTicks = batch.ticks;
        totalTicks = duration;
        steamTotal = debugIgnoreFluids ? 0 : batch.steam;
        energyTotal = debugIgnoreEnergy ? 0 : batch.energy;
        steamKind = accepted;
        fixedSteamSettlement = true;
        steamAccount = nextSteamAccount;
        batchSteamUnits = steamAccount.required(fuel, steamTotal, steamDivisor(fuel, true));
        workingSteamCredit = 0;
        workingEnergyCredit = 0;
        System.arraycopy(batch.boostFluids, 0, boostFluids, 0, boostFluids.length);
        batchModules = batch.usedModules;
        batchRounds = batch.chargedRounds;
        stalled = null;
        batchParallel = batch.parallel;
        powerParallel = batch.powerParallel;
        batchRoots = batch.roots;
        batchCapacity = batch.capacity;
        batchModifier = batch.batchModifier;
        batched = batch.batched;
        weightedTicks = batch.weightedTicks;
        processingEnergy = batch.processingEnergy;
        maintenanceEnergy = batch.maintenanceEnergy;
        processingSteam = batch.processingSteam;
        maintenanceSteam = batch.maintenanceSteam;
        billBreakdownKnown = true;
        chainTimes = batch.chainTimes;
        sequence++;
        pendingItems.addAll(batch.outputs);
        pendingFluids.addAll(batch.outputFluids);
        paidOutput = preparedOutput;
        lastOutputBlocked = false;
        planningRootLimit = maxPlanningRoots();
        mirrorBatchOutputs();
        for (ItemStack item : batch.consumed) ledger.add(item, 0, item.stackSize);
        for (ItemStack item : batch.bonuses) ledger.add(item, 2, item.stackSize);
        CenterTickTiming.end(te, CenterTickTiming.Stage.COMMIT_PUBLICATION, publicationTime);
    }

    private static String itemResourceKey(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return "item:unknown";
        return "item:" + stack.getUnlocalizedName() + "@" + stack.getItemDamage();
    }

    private static String fluidResourceKey(FluidStack stack) {
        if (stack == null || stack.getFluid() == null) return "fluid:unknown";
        return "fluid:" + stack.getFluid()
            .getName();
    }

    private static List<CenterAdmissionFault.FaultEntry> markDirtyFaultEntries() {
        return Collections.singletonList(
            new CenterAdmissionFault.FaultEntry("CONTROLLER", "tile_entity", "nbt.mark_dirty", 0L, 0L, 0L, true));
    }

    private static List<CenterAdmissionFault.FaultEntry> buildFluidFaultEntries(List<FluidStack> fluids) {
        if (fluids == null || fluids.isEmpty()) {
            return Collections.singletonList(
                new CenterAdmissionFault.FaultEntry(
                    "OUTPUT_HATCH",
                    "output_hatch",
                    "fluid:unknown",
                    0L,
                    0L,
                    1L,
                    false));
        }
        List<CenterAdmissionFault.FaultEntry> entries = new ArrayList<>(fluids.size());
        for (int i = 0, n = fluids.size(); i < n; i++) {
            FluidStack fluid = fluids.get(i);
            entries.add(
                new CenterAdmissionFault.FaultEntry(
                    "OUTPUT_HATCH",
                    "output_hatch#" + i,
                    fluidResourceKey(fluid),
                    0L,
                    0L,
                    fluid == null ? 1L : Math.max(1L, fluid.amount),
                    false));
        }
        return entries;
    }

    private static List<CenterAdmissionFault.FaultEntry> buildTransactionFaultEntries(
        CenterAdmissionFault.FaultStage stage, int failedIndex, long actualAtFailure,
        CenterHatchIO.WindowSession windowSession, CenterHatchIO.CloseReceipt closeReceipt,
        CenterPlanner.Batch plannedBatch) {
        if (stage == CenterAdmissionFault.FaultStage.LATE_MARK_DIRTY) {
            return markDirtyFaultEntries();
        }
        List<CenterAdmissionFault.FaultEntry> entries = new ArrayList<>();
        if (stage == CenterAdmissionFault.FaultStage.WINDOW_OPEN) {
            int hatchIdx = failedIndex >= 0 ? failedIndex : (windowSession != null ? windowSession.failedOpenIndex : 0);
            entries.add(
                new CenterAdmissionFault.FaultEntry(
                    "AWARE_HATCH",
                    "aware_hatch#" + Math.max(0, hatchIdx),
                    "window_open:unknown",
                    0L,
                    0L,
                    1L,
                    false));
            if (windowSession != null && windowSession.openRollbackReceipt != null
                && !windowSession.openRollbackReceipt.allOk) {
                for (CenterHatchIO.CloseEntry ce : windowSession.openRollbackReceipt.entries) {
                    if (ce.status != CenterHatchIO.CloseStatus.OK) {
                        entries.add(
                            new CenterAdmissionFault.FaultEntry(
                                "AWARE_HATCH",
                                ce.hatch != null ? ce.hatch.getClass()
                                    .getSimpleName() : "aware_hatch",
                                "window_rollback:" + ce.status.name()
                                    .toLowerCase(java.util.Locale.ROOT),
                                0L,
                                0L,
                                1L,
                                false));
                    }
                }
            }
            return entries;
        }
        if (stage == CenterAdmissionFault.FaultStage.WINDOW_CLOSE && closeReceipt != null) {
            for (CenterHatchIO.CloseEntry ce : closeReceipt.entries) {
                if (ce.status != CenterHatchIO.CloseStatus.OK) {
                    entries.add(
                        new CenterAdmissionFault.FaultEntry(
                            "AWARE_HATCH",
                            ce.hatch != null ? ce.hatch.getClass()
                                .getSimpleName() : "aware_hatch",
                            "window_close:" + ce.status.name()
                                .toLowerCase(java.util.Locale.ROOT),
                            0L,
                            0L,
                            1L,
                            false));
                }
            }
        }
        if (stage == CenterAdmissionFault.FaultStage.OUTPUT_COMMIT && plannedBatch != null) {
            for (int i = 0, n = plannedBatch.outputs.size(); i < n; i++) {
                ItemStack out = plannedBatch.outputs.get(i);
                entries.add(
                    new CenterAdmissionFault.FaultEntry(
                        "OUTPUT_BUS",
                        "output_bus#" + i,
                        itemResourceKey(out),
                        0L,
                        0L,
                        out == null ? 1L : Math.max(1L, out.stackSize),
                        false));
            }
            for (int i = 0, n = plannedBatch.outputFluids.size(); i < n; i++) {
                FluidStack out = plannedBatch.outputFluids.get(i);
                entries.add(
                    new CenterAdmissionFault.FaultEntry(
                        "OUTPUT_HATCH",
                        "output_hatch#" + i,
                        fluidResourceKey(out),
                        0L,
                        0L,
                        out == null ? 1L : Math.max(1L, out.amount),
                        false));
            }
        } else if (plannedBatch != null) {
            String srcId = failedIndex >= 0 ? "op#" + failedIndex
                : stage.name()
                    .toLowerCase(java.util.Locale.ROOT);
            for (int i = 0, n = plannedBatch.consumed.size(); i < n; i++) {
                ItemStack in = plannedBatch.consumed.get(i);
                entries.add(
                    new CenterAdmissionFault.FaultEntry(
                        "INPUT_BUS",
                        srcId,
                        itemResourceKey(in),
                        0L,
                        0L,
                        in == null ? 1L : Math.max(1L, in.stackSize),
                        false));
            }
            for (int i = 0, n = plannedBatch.consumedFluids.size(); i < n; i++) {
                FluidStack in = plannedBatch.consumedFluids.get(i);
                entries.add(
                    new CenterAdmissionFault.FaultEntry(
                        "INPUT_HATCH",
                        srcId,
                        fluidResourceKey(in),
                        0L,
                        0L,
                        in == null ? 1L : Math.max(1L, in.amount),
                        false));
            }
        }
        if (entries.isEmpty()) {
            entries.add(
                new CenterAdmissionFault.FaultEntry(
                    "INPUT_PORT",
                    failedIndex >= 0 ? "op#" + failedIndex
                        : stage.name()
                            .toLowerCase(java.util.Locale.ROOT),
                    "resource:unknown",
                    Math.max(0L, actualAtFailure),
                    0L,
                    actualAtFailure < 0L ? 1L : 0L,
                    false));
        }
        return entries;
    }

    private void quarantineSingleTickFault(IGregTechTileEntity te, CenterAdmissionFault.FaultStage stage,
        long faultSequence, String summaryCode, List<CenterAdmissionFault.FaultEntry> entries, boolean hasDebt) {
        long tick = te != null ? te.getTimer() : 0L;
        admissionFault = CenterAdmissionFault.createActive(
            stage,
            faultSequence,
            tick,
            hasDebt,
            entries,
            CenterAdmissionFault.sanitizeSummaryCode(summaryCode));
        if (te != null) {
            te.setActive(false);
            kernel.maintenance()
                .consumeDirtyOnBoundary();
            try {
                markDirtyTracked(te);
            } catch (RuntimeException ignored) {
                // Already quarantined; persistence unconfirmed state is preserved in admissionFault.
            }
        }
    }

    private void refreshFormation(IGregTechTileEntity te, long tick) {
        long measured = CenterTickTiming.begin();
        try {
            structure.tick(te);
            int mask = structure.sectorMask(te);
            int tier = structure.tier(te);
            if (textureTier != tier) {
                textureTier = tier;
                issueTileUpdateTracked(te);
            }
            if (tier != plannedTier || mask != plannedMask) {
                invalidatePlanCaches();
                planningRootLimit = maxPlanningRoots();
                plannedTier = tier;
                plannedMask = mask;
                rebuildCompiledGraphs();
                towerFireboxSynced = false;
                wakeUpKernel(te);
                checkStructure(true, te);
            } else if (mask != 0 && structure.hatchesNeedBinding(te)) {
                bindHatches(te);
                wakeUpKernel(te);
                if (mMachine != hasRequiredPorts()) checkStructure(true, te);
            }
        } finally {
            CenterTickTiming.end(te, CenterTickTiming.Stage.STRUCTURE, measured);
        }
    }

    private static boolean hasTickBudget() {
        int serverTick = MinecraftServer.getServer()
            .getTickCounter();
        if (serverTick != budgetTick) {
            budgetTick = serverTick;
            workInTick = 0;
        }
        return workInTick < PLANNING_WORLD_NANOS;
    }

    private void runDebugBuild(IGregTechTileEntity te) {
        if (!hasTickBudget()) return;
        long start = System.nanoTime();
        String result;
        try {
            result = debugBuild.advance(te, start + 1_700_000 - workInTick);
        } finally {
            workInTick += System.nanoTime() - start;
        }
        if (result != null) {
            debugBuild.notifyPlayer(result);
            debugBuild = null;
        }
    }

    private static boolean hasFluidOnlyGraph(List<CenterGraph> sourceGraphs) {
        if (sourceGraphs == null) return false;
        for (int i = 0, n = sourceGraphs.size(); i < n; i++) {
            CenterGraph g = sourceGraphs.get(i);
            if (g.enabled && g.acceptsFluidOnly()) return true;
        }
        return false;
    }

    private List<CenterGraph> assignedGraphs(int logistics) {
        if (graphs.size() <= logistics) return graphs;
        List<CenterGraph> allocation = new ArrayList<>(graphs);
        allocation.sort(Comparator.comparingLong(g -> g.id));
        long last = allocation.get(logistics - 1).id;
        allocation.clear();
        for (CenterGraph graph : graphs) if (graph.id <= last) allocation.add(graph);
        return allocation;
    }

    List<CenterGraph> defaultGraphs(int[] best) {
        if (best[CenterModule.CRUSHER.ordinal()] == 0) return Collections.emptyList();
        boolean wash = best[CenterModule.WASHER.ordinal()] > 0;
        boolean spin = best[CenterModule.CENTRIFUGE.ordinal()] > 0;
        int key = (wash ? 1 : 0) | (spin ? 2 : 0);
        if (defaultRouteKey == key) return defaultRoute;
        List<CenterGraph.Node> nodes = new ArrayList<>();
        nodes.add(new CenterGraph.Node(CenterProcess.CRUSHER, wash || spin ? 1 : CenterGraph.BUS));
        if (wash) nodes.add(new CenterGraph.Node(CenterProcess.WASHER, spin ? 2 : CenterGraph.BUS));
        if (spin) {
            nodes.add(new CenterGraph.Node(CenterProcess.CRUSHER, nodes.size() + 1));
            nodes.add(new CenterGraph.Node(CenterProcess.CENTRIFUGE, CenterGraph.BUS));
        }
        defaultRoute = Collections.singletonList(new CenterGraph(0, true, Collections.emptyList(), nodes));
        defaultRouteKey = key;
        return defaultRoute;
    }

    /** Reject batches too large even for empty native ports before taking any supplies. */
    private double outputCapacityRatio(CenterPlanner.Batch batch, boolean meOutput) {
        if (meOutput) return new VoidProtectionHelper().setMachine(this, true, true)
            .setItemOutputs(batch.outputs.toArray(new ItemStack[0]))
            .setFluidOutputs(batch.outputFluids.toArray(new FluidStack[0]))
            .setMaxParallel(1)
            .build()
            .getMaxParallel();
        long requiredSlots = batch.requiredItemSlots, distinctSlots = 0;
        double availableSlots = 0;
        for (MTEHatchOutputBus bus : mOutputBusses) if (bus.isValid()) {
            if (bus instanceof MTEHatchOutputBusCompressed packed) {
                var inventory = packed.getAEInventory();
                distinctSlots += inventory.getSlots();
                availableSlots += inventory.getSlots() * (inventory.getAESlotLimit(0, null) / 64.0);
            } else {
                int slots = bus.getBaseMetaTileEntity()
                    .getSizeInventory();
                distinctSlots += slots;
                availableSlots += slots;
            }
        }
        long requiredFluid = 0, availableFluid = 0;
        for (FluidStack fluid : batch.outputFluids) requiredFluid += fluid.amount;
        for (MTEHatchOutput hatch : mOutputHatches) if (hatch.isValid()) availableFluid += hatch.getCapacity();
        double itemFraction = requiredSlots == 0 ? 1
            : Math.min(availableSlots / requiredSlots, (double) distinctSlots / batch.distinctOutputs);
        double fluidFraction = requiredFluid == 0 ? 1 : (double) availableFluid / requiredFluid;
        return Math.min(itemFraction, fluidFraction);
    }

    private boolean hasMeOutput() {
        for (MTEHatchOutputBus bus : mOutputBusses) if (bus instanceof MTEHatchOutputBusME) return true;
        for (MTEHatchOutput hatch : mOutputHatches) if (hatch instanceof MTEHatchOutputME) return true;
        return false;
    }

    private int chooseSteam(CenterPlanner.Batch batch, int tier, List<CenterHatchIO.FluidSupplySlot> sources,
        Map<CenterHatchIO.FluidSupplySlot, ? extends Number> ingredients, SteamFuelAccount account) {
        for (int i = STEAMS.length - 1; i >= 0; i--) {
            SteamFuel fuel = SteamFuel.values()[i];
            Fluid fluid = STEAMS[i].resolveFluid();
            if (fluid == null || !acceptsSteam(tier, fuel)) continue;
            int duration = steamDuration(batch.ticks, fuel);
            if (!debugIgnoreEnergy && SteamWorkBudget.peak(batch.energy, duration, 1) > getMaxInputEu()) continue;
            long charge = SteamWorkBudget.peak(batch.steam, duration, 1);
            int divisor = steamDivisor(fuel, true);
            long needed = account.required(fuel, charge, divisor);
            if (!SteamWorkBudget.hasCoolingRoom(account, fuel, charge, divisor, coolingHatches)) {
                idleSubreason = "cooling";
                continue;
            }
            if (needed > Integer.MAX_VALUE) continue;
            if (needed == 0) return i;
            int remaining = (int) needed;
            for (CenterHatchIO.FluidSupplySlot slot : sources) {
                long alreadyReserved = reserved(ingredients, slot);
                long available = slot.available(fluid, null, alreadyReserved + remaining);
                remaining -= (int) Math.max(0, available - alreadyReserved);
                if (remaining <= 0) return i;
            }
        }
        return -1;
    }

    static int fuelSpeedTenths(SteamFuel fuel) {
        if (fuel == null) return 10;
        return switch (fuel) {
            case SUPERHEATED, DENSE_SUPERHEATED -> 12;
            case SUPERCRITICAL, DENSE_SUPERCRITICAL -> 15;
            default -> 10;
        };
    }

    static int steamDuration(int baseTicks, SteamFuel fuel) {
        return CenterPhase2Logic.steamDuration(baseTicks, fuelSpeedTenths(fuel));
    }

    static int maxAcceptedSteamSpeedTenths(int tier) {
        int max = 0;
        for (SteamFuel fuel : SteamFuel.values()) {
            if (acceptsSteam(tier, fuel)) {
                max = Math.max(max, fuelSpeedTenths(fuel));
            }
        }
        return max == 0 ? 10 : max;
    }

    private int maxAcceptedSteamSpeedTenths(int tier, List<CenterHatchIO.FluidSupplySlot> tanks) {
        int fastestAvailable = 0;
        List<CenterHatchIO.FluidSupplySlot> dedicated = CenterHatchIO.steamSupply(steamHatches);
        SteamFuel[] fuels = SteamFuel.values();
        for (int i = STEAMS.length - 1; i >= 0; i--) {
            if (i >= fuels.length) continue;
            SteamFuel fuel = fuels[i];
            Fluid fluid = STEAMS[i].resolveFluid();
            if (fluid == null || !acceptsSteam(tier, fuel)) continue;
            boolean hasFluid = false;
            for (CenterHatchIO.FluidSupplySlot slot : dedicated) {
                if (slot.available(fluid, null, 1L) > 0L) {
                    hasFluid = true;
                    break;
                }
            }
            if (!hasFluid && tanks != null) {
                for (CenterHatchIO.FluidSupplySlot slot : tanks) {
                    if (slot.available(fluid, null, 1L) > 0L) {
                        hasFluid = true;
                        break;
                    }
                }
            }
            if (hasFluid) {
                fastestAvailable = Math.max(fastestAvailable, fuelSpeedTenths(fuel));
            }
        }
        return fastestAvailable == 0 ? maxAcceptedSteamSpeedTenths(tier) : fastestAvailable;
    }

    static int steamDivisor(SteamFuel fuel, boolean fixedSettlement) {
        return fixedSettlement && fuel.isDense() ? 1250 : fuel.billingDivisor();
    }

    static int constructionTier(int towerTier) {
        return switch (towerTier) {
            case 0 -> 1;
            case 1 -> 2;
            case 2 -> 5;
            case 3 -> 6;
            case 4 -> 3;
            case 5 -> 4;
            default -> 0;
        };
    }

    static boolean acceptsSteam(int tier, SteamFuel fuel) {
        if (!fuel.isAllowed(constructionTier(tier))) return false;
        return switch (tier) {
            case 0 -> fuel == SteamFuel.STEAM;
            case 3 -> fuel.isSupercritical();
            default -> fuel.speed() > 1;
        };
    }

    private static long reserved(Map<CenterHatchIO.FluidSupplySlot, ? extends Number> ingredients,
        CenterHatchIO.FluidSupplySlot slot) {
        Number value = ingredients.get(slot);
        return value == null ? 0 : value.longValue();
    }

    private static FluidStack readSteamTankFluid(MTEHatch tank) {
        FluidStack contents = tank != null && tank.isValid() ? tank.getFluid() : null;
        if (contents != null && contents.getFluid() == Materials.DenseSupercriticalSteam.mGas
            && PipelessSteamSupport.isSupplyHatch(tank)) return null;
        return contents;
    }

    private boolean hasEnergyTwoLists(long required) {
        for (int i = 0, n = mEnergyHatches.size(); i < n; i++) {
            if (required == 0) return true;
            MTEHatch hatch = mEnergyHatches.get(i);
            if (hatch != null && hatch.isValid()) {
                required -= Math.min(
                    required,
                    hatch.getBaseMetaTileEntity()
                        .getStoredEU());
            }
        }
        for (int i = 0, n = mExoticEnergyHatches.size(); i < n; i++) {
            if (required == 0) return true;
            MTEHatch hatch = mExoticEnergyHatches.get(i);
            if (hatch != null && hatch.isValid()) {
                required -= Math.min(
                    required,
                    hatch.getBaseMetaTileEntity()
                        .getStoredEU());
            }
        }
        return required == 0;
    }

    private long takeEnergyTwoLists(long required) {
        long paid = 0;
        for (int i = 0, n = mEnergyHatches.size(); i < n && paid < required; i++) {
            MTEHatch hatch = mEnergyHatches.get(i);
            if (hatch == null || !hatch.isValid()) continue;
            var base = hatch.getBaseMetaTileEntity();
            long share = Math.min(required - paid, base.getStoredEU());
            if (share > 0 && base.decreaseStoredEnergyUnits(share, false)) paid += share;
        }
        for (int i = 0, n = mExoticEnergyHatches.size(); i < n && paid < required; i++) {
            MTEHatch hatch = mExoticEnergyHatches.get(i);
            if (hatch == null || !hatch.isValid()) continue;
            var base = hatch.getBaseMetaTileEntity();
            long share = Math.min(required - paid, base.getStoredEU());
            if (share > 0 && base.decreaseStoredEnergyUnits(share, false)) paid += share;
        }
        return paid;
    }

    private static long tickCeiling(long amount, long ticks) {
        return amount / ticks + (amount % ticks == 0 ? 0 : 1);
    }

    /** Exact remainder distribution without multiplying an entire batch's bill by elapsed ticks. */
    static long tickCharge(long amount, int elapsed, int ticks) {
        long remainder = amount % ticks;
        return amount / ticks + remainder * (elapsed + 1) / ticks - remainder * elapsed / ticks;
    }

    private void payTick(IGregTechTileEntity te) {
        stall(IdleReason.INSUFFICIENT_STEAM, "steam_interrupted");
        if (baseWorkTicks > 0) {
            payAcceleratedTick(te);
            return;
        }
        boolean nextActive = false;
        try {
            if (admissionFault != null) return;
            int density = STEAMS[steamKind].getDivisor();
            long units = tickCeiling(steamTotal, density);
            long steamDebit = tickCharge(units, elapsed, totalTicks);
            if (steamDebit > Integer.MAX_VALUE) return;
            int steam = (int) steamDebit;
            int unpaidSteam = (int) Math.max(0, steamDebit - workingSteamCredit);
            long eu = tickCharge(energyTotal, elapsed, totalTicks);
            Map<CenterHatchIO.FluidSupplySlot, Integer> money = null;
            MTEHatch steamTank = null;
            if (units > 0 && (unpaidSteam > 0 || steam == 0)) {
                // Dense steam can round a tick's debit to zero. Still require a live supply to advance.
                int required = Math.max(1, unpaidSteam);
                Fluid fluid = STEAMS[steamKind].resolveFluid();
                if (fluid == null) return;
                for (int i = 0, n = steamHatches.size(); i < n; i++) {
                    MTEHatch hatch = steamHatches.get(i);
                    FluidStack contents = readSteamTankFluid(hatch);
                    if (contents == null || contents.getFluid() != fluid
                        || contents.tag != null
                        || contents.amount <= 0) continue;
                    if (contents.amount >= required) steamTank = hatch;
                    break;
                }
                if (steamTank == null) {
                    List<CenterHatchIO.FluidSupplySlot> supply = new ArrayList<>(
                        CenterHatchIO.steamSupply(steamHatches));
                    supply.addAll(
                        CenterHatchIO.readFluidSupply(mInputHatches, mDualInputHatches, collectMeFluidSources()));
                    money = new LinkedHashMap<>();
                    if (!CenterHatchIO.reserveFluid(supply, new FluidStack(fluid, required), money)) return;
                }
            }
            long stored = 0;
            for (int i = 0, n = mEnergyHatches.size(); i < n && stored < eu; i++) {
                MTEHatch hatch = mEnergyHatches.get(i);
                if (hatch.isValid()) {
                    stored += Math.min(
                        eu - stored,
                        hatch.getBaseMetaTileEntity()
                            .getStoredEU());
                }
            }
            for (int i = 0, n = mExoticEnergyHatches.size(); i < n && stored < eu; i++) {
                MTEHatch hatch = mExoticEnergyHatches.get(i);
                if (hatch.isValid()) {
                    stored += Math.min(
                        eu - stored,
                        hatch.getBaseMetaTileEntity()
                            .getStoredEU());
                }
            }
            if (stored < eu) {
                stall(IdleReason.INSUFFICIENT_ENERGY, "stored_energy");
                return;
            }
            if (unpaidSteam > 0) {
                // ME power can disappear between simulation and extraction. Keep actual payments for this work tick.
                try {
                    if (steamTank != null) {
                        FluidStack drained = steamTank.drain(unpaidSteam, true);
                        workingSteamCredit += drained == null ? 0 : drained.amount;
                    } else {
                        for (var debit : money.entrySet()) {
                            workingSteamCredit += (int) debit.getKey()
                                .takeLong(debit.getValue());
                        }
                    }
                } catch (RuntimeException failure) {
                    Fluid steamFluid = STEAMS[steamKind].resolveFluid();
                    String steamKey = steamFluid != null ? "fluid:" + steamFluid.getName() : "fluid:steam_" + steamKind;
                    quarantineSingleTickFault(
                        te,
                        CenterAdmissionFault.FaultStage.WORKING_PAYMENT,
                        sequence,
                        "gtsr.orecenter.fault.working_steam",
                        Collections.singletonList(
                            new CenterAdmissionFault.FaultEntry(
                                steamTank != null ? "STEAM_HATCH" : "FLUID_INPUT",
                                steamTank != null ? steamTank.getClass()
                                    .getSimpleName() : "steam_supply",
                                steamKey,
                                0L,
                                0L,
                                Math.max(1L, unpaidSteam),
                                false)),
                        true);
                    return;
                }
            }
            if (workingSteamCredit < steamDebit) return;
            if (eu > 0 && !drainEnergyInput(eu)) {
                stall(IdleReason.INSUFFICIENT_ENERGY, "stored_energy");
                return;
            }
            stalled = null;
            workingSteamCredit -= steamDebit;
            if (!coolingHatches.isEmpty()) coolingSteam += (long) steam * density;
            elapsed++;
            visual.advanced(te.getTimer());
            nextActive = elapsed < totalTicks;
            boolean hasPendingCoolant = coolingSteam >= 160 || steamAccount.pendingCoolant() > 0;
            int actions = kernel.maintenance()
                .onWorkTick(hasPendingCoolant, true);
            if ((actions & CenterSingleTickKernel.ACTION_COOLING) != 0) drainCooling(te);
            if (admissionFault == null && (actions & CenterSingleTickKernel.ACTION_DIRTY) != 0) {
                try {
                    markDirtyTracked(te);
                } catch (RuntimeException failure) {
                    if (admissionFault == null) {
                        quarantineSingleTickFault(
                            te,
                            CenterAdmissionFault.FaultStage.LATE_MARK_DIRTY,
                            sequence,
                            "gtsr.orecenter.fault.late_mark_dirty",
                            markDirtyFaultEntries(),
                            false);
                    }
                }
            }
        } catch (RuntimeException failure) {
            if (admissionFault == null) {
                Fluid steamFluid = STEAMS[steamKind].resolveFluid();
                String resKey = steamTotal > 0
                    ? (steamFluid != null ? "fluid:" + steamFluid.getName() : "fluid:steam_" + steamKind)
                    : "energy:eu";
                quarantineSingleTickFault(
                    te,
                    CenterAdmissionFault.FaultStage.WORKING_PAYMENT,
                    sequence,
                    "gtsr.orecenter.fault.working_payment",
                    Collections.singletonList(
                        new CenterAdmissionFault.FaultEntry(
                            "CONTROLLER",
                            "working_payment",
                            resKey,
                            0L,
                            0L,
                            1L,
                            false)),
                    true);
            }
        } finally {
            if (!nextActive && elapsed < totalTicks) flushDirtyBoundary(te);
            setActiveIfChanged(te, nextActive);
        }
    }

    private void payAcceleratedTick(IGregTechTileEntity te) {
        boolean nextActive = false;
        try {
            if (admissionFault != null) return;
            SteamFuel fuel = SteamFuel.values()[steamKind];
            int paymentTicks = fixedSteamSettlement ? totalTicks : baseWorkTicks;
            int step = fixedSteamSettlement ? 1 : fuel.speed();
            int offset = elapsed * step;
            int work = Math.min(step, paymentTicks - offset);
            if (work <= 0) return;
            long steam = SteamWorkBudget.charge(steamTotal, paymentTicks, offset, work);
            long eu = SteamWorkBudget.charge(energyTotal, paymentTicks, offset, work);
            int divisor = steamDivisor(fuel, fixedSteamSettlement);
            boolean hasCoolingRoom = SteamWorkBudget.hasCoolingRoom(steamAccount, fuel, steam, divisor, coolingHatches);
            if (!hasCoolingRoom) {
                drainCooling(te);
                if (admissionFault != null) return;
                hasCoolingRoom = SteamWorkBudget.hasCoolingRoom(steamAccount, fuel, steam, divisor, coolingHatches);
                if (!hasCoolingRoom) {
                    stall(IdleReason.INSUFFICIENT_STEAM, "cooling");
                    return;
                }
            }
            long unpaidEnergy = Math.max(0, eu - workingEnergyCredit);
            if (!hasEnergyTwoLists(unpaidEnergy)) {
                stall(IdleReason.INSUFFICIENT_ENERGY, "stored_energy");
                return;
            }
            long needed = steamAccount.required(fuel, steam, divisor);
            if (needed > Integer.MAX_VALUE) return;
            if (needed > 0) {
                Fluid fluid = STEAMS[steamKind].resolveFluid();
                if (fluid == null) return;
                MTEHatch fastSteamTank = null;
                for (int i = 0, n = steamHatches.size(); i < n; i++) {
                    MTEHatch hatch = steamHatches.get(i);
                    FluidStack contents = readSteamTankFluid(hatch);
                    if (contents == null || contents.getFluid() != fluid
                        || contents.tag != null
                        || contents.amount <= 0) continue;
                    if (CenterSteadyStateGate.canUseFastSteamTank(true, false, contents.amount, needed)) {
                        fastSteamTank = hatch;
                    }
                    break;
                }
                if (fastSteamTank != null) {
                    try {
                        FluidStack drained = fastSteamTank.drain((int) needed, true);
                        int paid = drained == null ? 0 : drained.amount;
                        if (steamAccount.credit(fuel, paid, divisor) && legacyCoolingFuel != null
                            && legacyCoolingFuel != fuel) {
                            coolingSteam = 0;
                            legacyCoolingFuel = null;
                        }
                    } catch (RuntimeException failure) {
                        quarantineSingleTickFault(
                            te,
                            CenterAdmissionFault.FaultStage.WORKING_PAYMENT,
                            sequence,
                            "gtsr.orecenter.fault.working_steam",
                            Collections.singletonList(
                                new CenterAdmissionFault.FaultEntry(
                                    "STEAM_HATCH",
                                    fastSteamTank.getClass()
                                        .getSimpleName(),
                                    "fluid:" + fluid.getName(),
                                    0L,
                                    0L,
                                    Math.max(1L, needed),
                                    false)),
                            true);
                        return;
                    }
                } else {
                    Map<CenterHatchIO.FluidSupplySlot, Integer> money = new LinkedHashMap<>();
                    List<CenterHatchIO.FluidSupplySlot> supply = new ArrayList<>(
                        CenterHatchIO.steamSupply(steamHatches));
                    supply.addAll(
                        CenterHatchIO.readFluidSupply(mInputHatches, mDualInputHatches, collectMeFluidSources()));
                    if (!CenterHatchIO.reserveFluid(supply, new FluidStack(fluid, (int) needed), money)) return;
                    try {
                        for (var debit : money.entrySet()) {
                            int paid = (int) debit.getKey()
                                .takeLong(debit.getValue());
                            if (steamAccount.credit(fuel, paid, divisor) && legacyCoolingFuel != null
                                && legacyCoolingFuel != fuel) {
                                coolingSteam = 0;
                                legacyCoolingFuel = null;
                            }
                        }
                    } catch (RuntimeException failure) {
                        quarantineSingleTickFault(
                            te,
                            CenterAdmissionFault.FaultStage.WORKING_PAYMENT,
                            sequence,
                            "gtsr.orecenter.fault.working_steam",
                            Collections.singletonList(
                                new CenterAdmissionFault.FaultEntry(
                                    "FLUID_INPUT",
                                    "steam_supply",
                                    "fluid:" + fluid.getName(),
                                    0L,
                                    0L,
                                    Math.max(1L, needed),
                                    false)),
                            true);
                        return;
                    }
                }
                if (steamAccount.required(fuel, steam, divisor) != 0) return;
            }
            if (unpaidEnergy > 0) {
                workingEnergyCredit += takeEnergyTwoLists(unpaidEnergy);
            }
            boolean collectCooling = !coolingHatches.isEmpty();
            if (workingEnergyCredit < eu) {
                stall(IdleReason.INSUFFICIENT_ENERGY, "stored_energy");
                return;
            }
            if (steam > 0 && !steamAccount.spend(fuel, steam, divisor, collectCooling)) return;
            stalled = null;
            workingEnergyCredit -= eu;
            elapsed++;
            visual.advanced(te.getTimer());
            nextActive = elapsed < totalTicks;
            boolean hasPendingCoolant = coolingSteam >= 160 || steamAccount.pendingCoolant() > 0;
            boolean roomAfter = !collectCooling
                || SteamWorkBudget.hasCoolingRoom(steamAccount, fuel, steam, divisor, coolingHatches);
            int actions = kernel.maintenance()
                .onWorkTick(hasPendingCoolant, roomAfter);
            if ((actions & CenterSingleTickKernel.ACTION_COOLING) != 0) drainCooling(te);
            if (admissionFault == null && (actions & CenterSingleTickKernel.ACTION_DIRTY) != 0) {
                try {
                    markDirtyTracked(te);
                } catch (RuntimeException failure) {
                    if (admissionFault == null) {
                        quarantineSingleTickFault(
                            te,
                            CenterAdmissionFault.FaultStage.LATE_MARK_DIRTY,
                            sequence,
                            "gtsr.orecenter.fault.late_mark_dirty",
                            markDirtyFaultEntries(),
                            false);
                    }
                }
            }
        } catch (RuntimeException failure) {
            if (admissionFault == null) {
                Fluid steamFluid = STEAMS[steamKind].resolveFluid();
                String resKey = steamTotal > 0
                    ? (steamFluid != null ? "fluid:" + steamFluid.getName() : "fluid:steam_" + steamKind)
                    : "energy:eu";
                quarantineSingleTickFault(
                    te,
                    CenterAdmissionFault.FaultStage.WORKING_PAYMENT,
                    sequence,
                    "gtsr.orecenter.fault.working_payment",
                    Collections.singletonList(
                        new CenterAdmissionFault.FaultEntry(
                            "CONTROLLER",
                            "working_payment",
                            resKey,
                            0L,
                            0L,
                            1L,
                            false)),
                    true);
            }
        } finally {
            if (!nextActive && elapsed < totalTicks) flushDirtyBoundary(te);
            setActiveIfChanged(te, nextActive);
        }
    }

    private void drainCooling(IGregTechTileEntity te) {
        boolean dirty = false;
        try {
            for (MTESteamCoolingHatch hatch : coolingHatches) {
                if (coolingSteam < 160) break;
                if (!hatch.isValid()) continue;
                int moved = hatch.pushCoolingWater((int) Math.min(Integer.MAX_VALUE, coolingSteam / 160));
                if (moved > 0) {
                    coolingSteam -= moved * 160L;
                    dirty = true;
                }
            }
            SteamFuel fuel = steamAccount.fuel();
            if (fuel != null && steamAccount.pendingCoolant() > 0 && fuel.coolant() != null) {
                for (MTESteamCoolingHatch hatch : coolingHatches) {
                    if (!hatch.isValid()) continue;
                    int toPush = (int) Math.min(Integer.MAX_VALUE, steamAccount.pendingCoolant());
                    int moved = hatch.acceptCoolingFluid(new FluidStack(fuel.coolant(), toPush), true);
                    if (moved > 0) {
                        steamAccount.takeCoolant(moved);
                        dirty = true;
                    }
                    if (steamAccount.pendingCoolant() == 0) break;
                }
            }
        } catch (RuntimeException failure) {
            List<CenterAdmissionFault.FaultEntry> coolingEntries = new ArrayList<>();
            if (coolingSteam >= 160) {
                coolingEntries.add(
                    new CenterAdmissionFault.FaultEntry(
                        "COOLING_HATCH",
                        "cooling_water",
                        "fluid:water",
                        0L,
                        0L,
                        coolingSteam / 160L,
                        false));
            }
            SteamFuel fuel = steamAccount.fuel();
            if (fuel != null && steamAccount.pendingCoolant() > 0) {
                Fluid coolant = fuel.coolant();
                coolingEntries.add(
                    new CenterAdmissionFault.FaultEntry(
                        "COOLING_HATCH",
                        "cooling_fluid",
                        coolant != null ? "fluid:" + coolant.getName() : "fluid:coolant",
                        0L,
                        0L,
                        steamAccount.pendingCoolant(),
                        false));
            }
            if (coolingEntries.isEmpty()) {
                coolingEntries.add(
                    new CenterAdmissionFault.FaultEntry(
                        "COOLING_HATCH",
                        "cooling_hatch",
                        "fluid:coolant",
                        0L,
                        0L,
                        1L,
                        false));
            }
            quarantineSingleTickFault(
                te,
                CenterAdmissionFault.FaultStage.COOLING,
                sequence,
                "gtsr.orecenter.fault.cooling",
                coolingEntries,
                true);
            return;
        }
        if (dirty && te != null) {
            try {
                markDirtyTracked(te);
            } catch (RuntimeException failure) {
                if (admissionFault == null) {
                    quarantineSingleTickFault(
                        te,
                        CenterAdmissionFault.FaultStage.LATE_MARK_DIRTY,
                        sequence,
                        "gtsr.orecenter.fault.late_mark_dirty",
                        markDirtyFaultEntries(),
                        false);
                }
            }
        }
    }

    private void drainOutput(IGregTechTileEntity te) {
        if (pendingItems.isEmpty() && pendingFluids.isEmpty()) return;
        long measured = CenterTickTiming.begin();
        try {
            ejectBatch(te);
        } finally {
            CenterTickTiming.end(te, CenterTickTiming.Stage.OUTPUT, measured);
        }
    }

    private FluidEjectionHelper stageFluidOutputs(List<FluidStack> outputs) {
        FluidEjectionHelper transaction = new FluidEjectionHelper(
            getOutputHatches(outputs.toArray(new FluidStack[0])),
            true);
        return transaction.ejectFluids(outputs, 1) == 1 ? transaction : null;
    }

    private void ejectBatch(IGregTechTileEntity te) {
        long planningTime = CenterTickTiming.begin();
        CenterBatchOutput.BatchOutputCommitter itemCommitter = null;
        FluidEjectionHelper fluidOutput = null;
        if (!pendingItems.isEmpty()) {
            var busses = getOutputBusses();
            itemCommitter = CenterBatchOutput.emptyBussesWithReceipt(busses, pendingItems, paidOutput);
            if (itemCommitter == null) {
                ItemEjectionHelper nativeOutput = new ItemEjectionHelper(busses, true);
                if (nativeOutput.ejectItems(pendingItems, 1) != 1) {
                    kernel.backoff()
                        .onIdle(te.getTimer());
                    CenterTickTiming.end(te, CenterTickTiming.Stage.OUTPUT_PLANNING, planningTime);
                    return;
                }
                final List<ItemStack> snapshot = new ArrayList<>(pendingItems);
                itemCommitter = () -> {
                    String[] keys = new String[snapshot.size()];
                    long[] amounts = new long[snapshot.size()];
                    for (int i = 0; i < snapshot.size(); i++) {
                        ItemStack s = snapshot.get(i);
                        keys[i] = s == null || s.getItem() == null ? "output#" + i
                            : s.getUnlocalizedName() + "@" + s.getItemDamage();
                        amounts[i] = s == null ? 0L : Math.max(0L, s.stackSize);
                    }
                    CenterOutputAccounting.Tracker tracker = new CenterOutputAccounting.Tracker(keys, amounts);
                    try {
                        nativeOutput.commit();
                        for (int i = 0; i < amounts.length; i++) {
                            tracker.markConfirmed(i, amounts[i]);
                        }
                    } catch (RuntimeException failure) {
                        for (int i = 0; i < amounts.length; i++) {
                            tracker.markAttemptedUnknown(i, amounts[i]);
                        }
                    }
                    return tracker.build();
                };
            }
        }
        if (!pendingFluids.isEmpty()) {
            fluidOutput = stageFluidOutputs(pendingFluids);
            if (fluidOutput == null) {
                kernel.backoff()
                    .onIdle(te.getTimer());
                CenterTickTiming.end(te, CenterTickTiming.Stage.OUTPUT_PLANNING, planningTime);
                return;
            }
        }
        CenterTickTiming.end(te, CenterTickTiming.Stage.OUTPUT_PLANNING, planningTime);
        long applicationTime = CenterTickTiming.begin();
        try {
            CenterOutputAccounting.OutputCommitReceipt itemReceipt = null;
            List<ItemStack> originalItems = null;
            if (itemCommitter != null) {
                originalItems = new ArrayList<>(pendingItems);
                itemReceipt = itemCommitter.commit();
                // Immediately remove confirmed and attempted_unknown items from pendingItems BEFORE ledger/fluid.
                List<ItemStack> remaining = new ArrayList<>();
                for (CenterOutputAccounting.Entry entry : itemReceipt.entries) {
                    if (entry.unattemptedAmount > 0L && entry.productIndex < originalItems.size()) {
                        ItemStack rem = originalItems.get(entry.productIndex)
                            .copy();
                        rem.stackSize = (int) Math.min(Integer.MAX_VALUE, entry.unattemptedAmount);
                        remaining.add(rem);
                    }
                }
                pendingItems.clear();
                pendingItems.addAll(remaining);
                paidOutput = null;
            }
            if (itemReceipt != null && itemReceipt.hasFault()) {
                List<CenterAdmissionFault.FaultEntry> faultEntries = new ArrayList<>();
                for (CenterOutputAccounting.Entry entry : itemReceipt.entries) {
                    if (entry.unattemptedAmount > 0L || entry.attemptedUnknownAmount > 0L
                        || itemReceipt.persistenceUnconfirmed) {
                        faultEntries.add(
                            new CenterAdmissionFault.FaultEntry(
                                "OUTPUT_BUS",
                                "output_bus",
                                entry.resourceKey,
                                entry.unattemptedAmount,
                                0L,
                                entry.attemptedUnknownAmount,
                                itemReceipt.persistenceUnconfirmed));
                    }
                }
                boolean onlyPersistenceUnconfirmed = itemReceipt.persistenceUnconfirmed && !itemReceipt.hasUnattempted()
                    && !itemReceipt.hasAttemptedUnknown();
                CenterAdmissionFault.FaultStage stage = onlyPersistenceUnconfirmed
                    ? CenterAdmissionFault.FaultStage.LATE_MARK_DIRTY
                    : CenterAdmissionFault.FaultStage.OUTPUT_COMMIT;
                quarantineSingleTickFault(
                    te,
                    stage,
                    sequence,
                    onlyPersistenceUnconfirmed ? "gtsr.orecenter.fault.late_mark_dirty"
                        : "gtsr.orecenter.fault.output_commit",
                    faultEntries,
                    !onlyPersistenceUnconfirmed);
                return;
            }
            if (itemReceipt != null && originalItems != null) {
                try {
                    for (CenterOutputAccounting.Entry entry : itemReceipt.entries) {
                        if (entry.confirmedAmount > 0L && entry.productIndex < originalItems.size()) {
                            ItemStack item = originalItems.get(entry.productIndex);
                            if (CenterModuleItems.moduleOf(item) == null) {
                                ledger.add(item, 1, (int) Math.min(Integer.MAX_VALUE, entry.confirmedAmount));
                            }
                        }
                    }
                } catch (RuntimeException failure) {
                    quarantineSingleTickFault(
                        te,
                        CenterAdmissionFault.FaultStage.OUTPUT_COMMIT,
                        sequence,
                        "gtsr.orecenter.fault.output_ledger",
                        Collections.singletonList(
                            new CenterAdmissionFault.FaultEntry(
                                "CONTROLLER",
                                "ledger",
                                "output_ledger",
                                0L,
                                0L,
                                0L,
                                false)),
                        false);
                    return;
                }
            }
            if (fluidOutput != null) {
                List<CenterAdmissionFault.FaultEntry> fluidFaultEntries = null;
                try {
                    fluidOutput.commit();
                } catch (RuntimeException failure) {
                    fluidFaultEntries = buildFluidFaultEntries(pendingFluids);
                }
                pendingFluids.clear();
                if (fluidFaultEntries != null) {
                    quarantineSingleTickFault(
                        te,
                        CenterAdmissionFault.FaultStage.OUTPUT_COMMIT,
                        sequence,
                        "gtsr.orecenter.fault.output_fluid",
                        fluidFaultEntries,
                        true);
                }
            }
        } finally {
            mirrorBatchOutputs();
            kernel.maintenance()
                .resetCoolingTimer();
            kernel.maintenance()
                .consumeDirtyOnBoundary();
            if (pendingItems.isEmpty() && pendingFluids.isEmpty() && admissionFault == null) wakeUpKernel(te);
            try {
                markDirtyTracked(te);
            } catch (RuntimeException failure) {
                if (admissionFault == null) {
                    quarantineSingleTickFault(
                        te,
                        CenterAdmissionFault.FaultStage.LATE_MARK_DIRTY,
                        sequence,
                        "gtsr.orecenter.fault.late_mark_dirty",
                        markDirtyFaultEntries(),
                        false);
                }
            }
            CenterTickTiming.end(te, CenterTickTiming.Stage.OUTPUT_APPLICATION, applicationTime);
        }
    }

    private void mirrorBatchOutputs() {
        mOutputItems = pendingItems.isEmpty() ? null : pendingItems.toArray(new ItemStack[0]);
        mOutputFluids = pendingFluids.isEmpty() ? null : pendingFluids.toArray(new FluidStack[0]);
    }

    /** Initialize only controller-local DTO/ledger types; no world, registry mutation or real resource transaction. */
    static void warmUpLocalTypes(ItemStack sample) {
        new CenterLedger().add(sample.copy(), 0, 1);
        new CenterBatchOutput.Prepared(Collections.singletonList(sample)).advance(Long.MAX_VALUE);
        CenterMeInputs.warmUp(sample);
        try {
            ClassLoader loader = MTEMineralIntegrationCenter.class.getClassLoader();
            Class.forName(CenterHatchIO.class.getName(), true, loader);
        } catch (ClassNotFoundException impossible) {
            throw new IllegalStateException("Missing center payment types", impossible);
        }
    }

    @Override
    public String[] getInfoData() {
        IdleReason status = idleReason();
        String statusLine = StatCollector.canTranslate(status.translationKey)
            ? StatCollector.translateToLocal(status.translationKey)
            : status.name();
        if (lastIdleDetail != null && !lastIdleDetail.isEmpty() && status != IdleReason.RUNNING) {
            statusLine = statusLine + " (" + lastIdleDetail + ")";
        }
        long maxHatch = maxEnergyHatchEuPerTick();
        IGregTechTileEntity te = getBaseMetaTileEntity();
        int currentTier = te != null ? structure.tier(te) : -1;
        int heatCap = currentTier >= 0 && currentTier < CenterPlanner.HEAT.length ? CenterPlanner.HEAT[currentTier] : 0;
        return new String[] { "Mineral Processing Integration Center", "Status: " + statusLine,
            "Max Energy Hatch: " + maxHatch
                + " EU/t ("
                + voltageTierLabel(maxHatch)
                + ") · Heat Cap: "
                + heatCap
                + " K",
            "Chain Compiler: hits " + chainCompiler.compiledHits()
                + " / fallbacks "
                + chainCompiler.interpreterFallbacks()
                + " / cached "
                + chainCompiler.cacheSize(),
            "Pad " + (selectedSlot + 1)
                + "/36"
                + (brokenModuleMask != 0L ? " · Broken modules: " + Long.bitCount(brokenModuleMask) : ""),
            "Batch " + sequence + " · " + elapsed + "/" + totalTicks + " t",
            "Buffered outputs " + pendingItems.size()
                + "/"
                + pendingFluids.size()
                + (migrationOverflowCount > 0
                    ? StatCollector.translateToLocal("gtsr.orecenter.graph_overflow") + migrationOverflowCount
                    : "") };
    }

    @Override
    public void getWailaNBTData(EntityPlayerMP player, TileEntity tile, NBTTagCompound tag, World world, int x, int y,
        int z) {
        super.getWailaNBTData(player, tile, tag, world, x, y, z);
        IdleReason status = idleReason();
        tag.setString("gtsrIdleReason", status.name());
        tag.setString("gtsrIdleReasonKey", status.translationKey);
        tag.setLong("gtsrMaxEnergyHatchEut", maxEnergyHatchEuPerTick());
        tag.setLong("gtsrIdleRequiredEut", lastIdleRequiredEut);
        tag.setLong("gtsrIdleAvailableEut", lastIdleAvailableEut);
        if (brokenModuleMask != 0L) {
            tag.setInteger("gtsrBrokenModuleCount", Long.bitCount(brokenModuleMask));
        }
        if (migrationOverflowCount > 0) {
            tag.setInteger("gtsrMigrationOverflowCount", migrationOverflowCount);
        }
        if (lastIdleDetail != null && !lastIdleDetail.isEmpty()) {
            tag.setString("gtsrIdleDetail", lastIdleDetail);
        }
    }

    @Override
    public void getWailaBody(ItemStack stack, List<String> tip, IWailaDataAccessor accessor,
        IWailaConfigHandler config) {
        super.getWailaBody(stack, tip, accessor, config);
        NBTTagCompound tag = accessor.getNBTData();
        if (tag == null || !tag.hasKey("gtsrIdleReason")) return;
        IdleReason status = IdleReason.fromName(tag.getString("gtsrIdleReason"));
        String key = tag.getString("gtsrIdleReasonKey");
        String label = (key != null && !key.isEmpty() && StatCollector.canTranslate(key))
            ? StatCollector.translateToLocal(key)
            : status.name();
        String detail = tag.getString("gtsrIdleDetail");
        if (status == IdleReason.INSUFFICIENT_ENERGY_HATCH_TIER && (detail == null || detail.isEmpty())
            && tag.hasKey("gtsrIdleRequiredEut")) {
            long req = tag.getLong("gtsrIdleRequiredEut");
            long avail = tag.getLong("gtsrIdleAvailableEut");
            detail = voltageTierLabel(
                req) + " (" + req + " EU/t) > " + voltageTierLabel(avail) + " (" + avail + " EU/t)";
        }
        if (detail != null && !detail.isEmpty() && status != IdleReason.RUNNING) {
            tip.add("Status: " + label + " (" + detail + ")");
        } else {
            tip.add("Status: " + label);
        }
        if (tag.hasKey("gtsrMaxEnergyHatchEut")) {
            long maxHatch = tag.getLong("gtsrMaxEnergyHatchEut");
            tip.add("Energy Hatch Tier: " + maxHatch + " EU/t (" + voltageTierLabel(maxHatch) + ")");
        }
    }

    public boolean isModuleMigrationPending() {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        return te != null && te.getWorld() != null
            && !te.getWorld().isRemote
            && (structure.hasUnconvertedModules() || CenterClaims.get(te.getWorld())
                .migrationPending(new CenterStructure.Frame(te)));
    }

    public String moduleMigrationProblem() {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        return te == null ? ""
            : CenterClaims.migrationProblem(te.getWorld(), te.getXCoord(), te.getYCoord(), te.getZCoord());
    }

    @Override
    public void setItemNBT(NBTTagCompound tag) {
        super.setItemNBT(tag);
        // Native GT drops call this once before controller removal. Ownership travels in the existing journal.
        NBTTagCompound saved = new NBTTagCompound();
        saveNBTData(saved);
        for (Object key : saved.func_150296_c()) {
            String name = (String) key;
            if (name.startsWith("Center") || name.equals("oreCenterStructure")) tag.setTag(
                name,
                saved.getTag(name)
                    .copy());
        }
    }

    @Override
    public void saveNBTData(NBTTagCompound tag) {
        super.saveNBTData(tag);
        if (admissionFault != null) tag.setTag("CenterAdmissionFault", CenterAdmissionFault.toNBT(admissionFault));
        else tag.removeTag("CenterAdmissionFault");
        // Only the Center* fields are a batch journal. Older builds must not replay the GUI mirrors.
        tag.removeTag("mProgresstime");
        tag.removeTag("mMaxProgresstime");
        tag.removeTag("mOutputItemsLength");
        tag.removeTag("mOutputFluidsLength");
        if (mOutputItems != null) for (int i = 0; i < mOutputItems.length; i++) tag.removeTag("mOutputItem" + i);
        if (mOutputFluids != null) for (int i = 0; i < mOutputFluids.length; i++) tag.removeTag("mOutputFluids" + i);
        tag.setIntArray("CenterModules", modules.clone());
        tag.setIntArray("CenterGrades", grades.clone());
        tag.removeTag("CenterDebugItems");
        tag.setBoolean("CenterDebugFluids", debugIgnoreFluids);
        tag.setBoolean("CenterDebugEnergy", debugIgnoreEnergy);
        tag.setInteger("CenterPad", selectedSlot);
        tag.setInteger("CenterDuration", totalTicks);
        tag.setInteger("CenterElapsed", elapsed);
        tag.setInteger("CenterSteamKind", steamKind);
        tag.setLong("CenterSteam", steamTotal);
        tag.setLong("CenterCoolingSteam", coolingSteam);
        tag.setLong("CenterWorkingSteamCredit", workingSteamCredit);
        tag.setInteger("CenterBaseWorkTicks", baseWorkTicks);
        tag.setLong("CenterWorkingEnergyCredit", workingEnergyCredit);
        tag.setBoolean("CenterFixedSteamSettlement", fixedSteamSettlement);
        tag.setLong("CenterBatchSteamUnits", batchSteamUnits);
        tag.setTag("CenterSteamAccount", steamAccount.save());
        if (legacyCoolingFuel != null) tag.setString("CenterLegacyCoolingFuel", legacyCoolingFuel.name());
        tag.setIntArray("CenterBoostFluids", boostFluids.clone());
        tag.setInteger("CenterBatchModules", batchModules);
        tag.setInteger("CenterBatchRounds", batchRounds);
        tag.setLong("CenterEnergy", energyTotal);
        writeBillDetails(tag, "Center");
        tag.setLong("CenterSequence", sequence);
        tag.setLong("CenterGraphRevision", graphRevision);
        tag.setLong("CenterNextGraphId", nextGraphId);
        tag.setBoolean("CenterGraphConfigured", configuredGraphs);
        tag.setBoolean("CenterQueueMode", queueMode);
        tag.setTag("CenterLedger", ledger.save());
        NBTTagList configs = CenterGraphSchema.saveGraphs(graphs);
        NBTTagList items = new NBTTagList(), fluids = new NBTTagList();
        for (ItemStack item : pendingItems) {
            NBTTagCompound saved = item.writeToNBT(new NBTTagCompound());
            saved.setInteger("CenterQuantity", item.stackSize);
            items.appendTag(saved);
        }
        for (FluidStack fluid : pendingFluids) fluids.appendTag(fluid.writeToNBT(new NBTTagCompound()));
        tag.setTag("CenterGraphs", configs);
        if (legacyGraphsBackup != null && legacyGraphsBackup.tagCount() > 0) {
            tag.setTag("CenterGraphsLegacyBackup", legacyGraphsBackup.copy());
            tag.setInteger("CenterMigrationOverflowCount", migrationOverflowCount);
        } else {
            tag.removeTag("CenterGraphsLegacyBackup");
            tag.removeTag("CenterMigrationOverflowCount");
        }
        tag.setTag("CenterItemOutputs", items);
        tag.setTag("CenterFluidOutputs", fluids);
        structure.save(tag, getBaseMetaTileEntity());
    }

    @Override
    public void onUnload() {
        flushDirtyBoundary(getBaseMetaTileEntity());
        paidOutput = null;
        com.miaokatze.gtsr.common.machinevisual.VirtualStructureNetwork.remove(getBaseMetaTileEntity());
        structure.detach(getBaseMetaTileEntity());
        invalidatePlanCaches();
        kernel.reset();
        super.onUnload();
    }

    @Override
    public void onRemoval() {
        flushDirtyBoundary(getBaseMetaTileEntity());
        paidOutput = null;
        com.miaokatze.gtsr.common.machinevisual.VirtualStructureNetwork.remove(getBaseMetaTileEntity());
        structure.controllerRemoved(getBaseMetaTileEntity());
        invalidatePlanCaches();
        kernel.reset();
        super.onRemoval();
    }

    @Override
    public void loadNBTData(NBTTagCompound tag) {
        super.loadNBTData(tag);
        planningRootLimit = maxPlanningRoots();
        paidOutput = null;
        admissionFault = tag.hasKey("CenterAdmissionFault", 10)
            ? CenterAdmissionFault.fromNBT(tag.getCompoundTag("CenterAdmissionFault"))
            : null;
        debugIgnoreFluids = tag.getBoolean("CenterDebugFluids");
        debugIgnoreEnergy = tag.getBoolean("CenterDebugEnergy");
        queueMode = tag.getBoolean("CenterQueueMode");
        queueParallel = 0;
        // Even legacy callers may hand us an NBT array aliasing this controller's current storage.
        int[] types = tag.getIntArray("CenterModules")
            .clone(),
            levels = tag.getIntArray("CenterGrades")
                .clone();
        java.util.Arrays.fill(modules, 0);
        java.util.Arrays.fill(grades, 0);
        installedModuleCount = 0;
        installedModuleMask = 0L;
        brokenModuleMask = 0L;
        towerFireboxSynced = false;
        for (int i = 0; i < types.length && i < levels.length && i < grades.length; i++) {
            if (types[i] >= 0 && types[i] < MODULES.length && levels[i] > 0 && levels[i] <= 3) {
                modules[i] = types[i];
                grades[i] = levels[i];
                installedModuleCount++;
                installedModuleMask |= (1L << i);
            }
        }
        selectedSlot = Math.floorMod(tag.getInteger("CenterPad"), 36);
        totalTicks = Math.max(0, Math.min(24000, tag.getInteger("CenterDuration")));
        elapsed = Math.max(0, Math.min(totalTicks, tag.getInteger("CenterElapsed")));
        steamKind = Math.floorMod(tag.getInteger("CenterSteamKind"), STEAMS.length);
        steamTotal = Math.max(0, tag.getLong("CenterSteam"));
        // Coolant carried by an active settlement belongs to its persisted steam account.
        coolingSteam = tag.hasKey("CenterSteamAccount", 10) ? Math.max(0, tag.getLong("CenterCoolingSteam")) : 0;
        workingSteamCredit = Math.max(0, Math.min(Integer.MAX_VALUE, tag.getLong("CenterWorkingSteamCredit")));
        baseWorkTicks = Math.max(0, Math.min(24000, tag.getInteger("CenterBaseWorkTicks")));
        workingEnergyCredit = Math.max(0, tag.getLong("CenterWorkingEnergyCredit"));
        fixedSteamSettlement = baseWorkTicks > 0 && tag.getBoolean("CenterFixedSteamSettlement");
        batchSteamUnits = Math.max(0, tag.getLong("CenterBatchSteamUnits"));
        steamAccount.load(tag.getCompoundTag("CenterSteamAccount"));
        legacyCoolingFuel = SteamFuel.load(tag.getString("CenterLegacyCoolingFuel"));
        int[] fluidCosts = tag.getIntArray("CenterBoostFluids");
        batchModules = tag.getInteger("CenterBatchModules");
        batchRounds = tag.getInteger("CenterBatchRounds");
        for (int i = 0; i < boostFluids.length; i++)
            boostFluids[i] = i < fluidCosts.length ? Math.max(0, fluidCosts[i]) : 0;
        energyTotal = Math.max(0, tag.getLong("CenterEnergy"));
        batchParallel = Math.max(0, Math.min(CenterPlanner.MAX_ROOTS, tag.getInteger("CenterTotalParallel")));
        powerParallel = tag.hasKey("CenterPowerParallel") ? tag.getInteger("CenterPowerParallel") : batchParallel;
        batchRoots = Math.max(0, Math.min(CenterPlanner.MAX_BATCH_ROOTS, tag.getInteger("CenterBatchRoots")));
        batchCapacity = tag.hasKey("CenterBatchCapacity")
            ? Math.max(0, Math.min(CenterPlanner.MAX_BATCH_ROOTS, tag.getInteger("CenterBatchCapacity")))
            : batchParallel;
        batched = tag.getBoolean("CenterBatched");
        batchModifier = tag.hasKey("CenterBatchModifier")
            ? Math.max(1, Math.min(200, tag.getInteger("CenterBatchModifier")))
            : 1;
        billBreakdownKnown = tag.getBoolean("CenterBillBreakdownKnown");
        processingEnergy = Math.max(0, tag.getLong("CenterProcessingEnergy"));
        maintenanceEnergy = Math.max(0, tag.getLong("CenterMaintenanceEnergy"));
        processingSteam = Math.max(0, tag.getLong("CenterProcessingSteam"));
        maintenanceSteam = Math.max(0, tag.getLong("CenterMaintenanceSteam"));
        weightedTicks = tag.getDouble("CenterWeightedTicks");
        if (!Double.isFinite(weightedTicks) || weightedTicks < 0) weightedTicks = 0;
        chainTimes = (NBTTagList) tag.getTagList("CenterChainTimes", 10)
            .copy();
        sequence = tag.getLong("CenterSequence");
        graphRevision = Math.max(0, tag.getLong("CenterGraphRevision"));
        nextGraphId = Math.max(1, Math.min(Long.MAX_VALUE - CenterGraph.MAX_GRAPHS, tag.getLong("CenterNextGraphId")));
        graphs.clear();
        pendingItems.clear();
        pendingFluids.clear();
        NBTTagList configs = tag.getTagList("CenterGraphs", 10), items = tag.getTagList("CenterItemOutputs", 10),
            fluids = tag.getTagList("CenterFluidOutputs", 10);
        configuredGraphs = tag.getBoolean("CenterGraphConfigured") || configs.tagCount() > 0;
        ledger.load(tag.getTagList("CenterLedger", 10));
        Set<Long> ids = new HashSet<>();
        CenterGraphSchema.LoadResult loadResult = CenterGraphSchema.loadGraphsBounded(configs, CenterGraph.MAX_GRAPHS);
        if (loadResult.overflowCount > 0) {
            legacyGraphsBackup = loadResult.rawLegacyBackup != null ? (NBTTagList) loadResult.rawLegacyBackup.copy()
                : (NBTTagList) configs.copy();
            migrationOverflowCount = loadResult.overflowCount;
        } else if (tag.hasKey("CenterGraphsLegacyBackup", 9)) {
            NBTTagList existingBackup = tag.getTagList("CenterGraphsLegacyBackup", 10);
            if (existingBackup.tagCount() > 0) {
                legacyGraphsBackup = (NBTTagList) existingBackup.copy();
                migrationOverflowCount = Math.max(
                    tag.getInteger("CenterMigrationOverflowCount"),
                    Math.max(0, existingBackup.tagCount() - CenterGraph.MAX_GRAPHS));
            } else {
                legacyGraphsBackup = null;
                migrationOverflowCount = 0;
            }
        } else {
            legacyGraphsBackup = null;
            migrationOverflowCount = 0;
        }
        List<CenterGraph> loadedGraphs = loadResult.graphs;
        for (int i = 0; i < loadedGraphs.size() && graphs.size() < CenterGraph.MAX_GRAPHS; i++) {
            CenterGraph graph = loadedGraphs.get(i);
            if (graph == null || graph.id >= Long.MAX_VALUE - CenterGraph.MAX_GRAPHS) continue;
            if (graph.id != 0 && !ids.add(graph.id)) continue;
            nextGraphId = Math.max(nextGraphId, graph.id + 1);
            graphs.add(graph);
        }
        for (int i = 0; i < graphs.size(); i++) if (graphs.get(i).id == 0) graphs.set(
            i,
            graphs.get(i)
                .withId(nextGraphId++));
        rebuildCompiledGraphs();
        for (int i = 0; i < items.tagCount() && i < CenterPlanner.MAX_OUTPUTS; i++) {
            NBTTagCompound saved = items.getCompoundTagAt(i);
            ItemStack item = ItemStack.loadItemStackFromNBT(saved);
            if (item != null && saved.getInteger("CenterQuantity") > 0) {
                item.stackSize = saved.getInteger("CenterQuantity");
                pendingItems.add(item);
            }
        }
        for (int i = 0; i < fluids.tagCount() && i < CenterPlanner.MAX_OUTPUTS; i++) {
            FluidStack fluid = FluidStack.loadFluidStackFromNBT(fluids.getCompoundTagAt(i));
            if (fluid != null && fluid.amount > 0) pendingFluids.add(fluid);
        }
        structure.load(tag);
        invalidatePlanCaches();
        plannedTier = -1;
        plannedMask = 0;
        mMachine = false;
        mProgresstime = elapsed;
        mMaxProgresstime = totalTicks;
        mirrorBatchOutputs();
        kernel.reset();
        kernel.wakeUp();
    }
}
