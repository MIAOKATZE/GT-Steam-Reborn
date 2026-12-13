package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import org.joml.Vector3f;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Iterables;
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
import gregtech.api.metatileentity.implementations.MTEHatchInputBusCompressed;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBusCompressed;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.TranslatableText;
import gregtech.api.util.FluidEjectionHelper;
import gregtech.api.util.GTUtility.FluidId;
import gregtech.api.util.GTUtility.ItemId;
import gregtech.api.util.ItemEjectionHelper;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.api.util.VoidProtectionHelper;
import gregtech.api.util.shutdown.ShutDownReason;
import gregtech.api.util.shutdown.ShutDownReasonRegistry;
import gregtech.client.GTSoundLoop;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;
import gregtech.common.tileentities.machines.outputme.MTEHatchOutputBusME;
import gregtech.common.tileentities.machines.outputme.MTEHatchOutputME;
import io.netty.buffer.ByteBuf;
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
    private static final int PREPARATION_TICKS = 10;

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

    private long controllerDeadline;
    private boolean lastTowerFireboxWorking;
    private boolean towerFireboxSynced;
    private int installedModuleCount;
    private final CenterStructure structure = new CenterStructure();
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
    private final List<CenterGraph> graphs = new ArrayList<>();
    private long graphRevision, nextGraphId = 1;
    private int defaultRouteKey = -1;
    private List<CenterGraph> defaultRoute;
    private boolean configuredGraphs;
    private final List<ItemStack> pendingItems = new ArrayList<>();
    private final List<FluidStack> pendingFluids = new ArrayList<>();
    private final List<MTEHatch> steamHatches = new ArrayList<>();
    private final List<MTESteamCoolingHatch> coolingHatches = new ArrayList<>();
    private List<FluidSlot> inputFluidSlots;
    private int inputFluidSlotCount = -1;
    private final CenterLedger ledger = new CenterLedger();
    private final CenterPlanner.RouteCache routeCache = new CenterPlanner.RouteCache();
    private CenterPlanner.Session planning;
    private Admission admission;
    private CenterBatchOutput.Prepared paidOutput;
    // Unexpected native partial payment is quarantined, never silently retried as a fresh unpaid batch.
    private NBTTagCompound admissionFault;
    // Unpaid preparation is deliberately transient. Only committed products belong to the saved batch journal.
    private int preparationElapsed;
    private long preparationLastTick = Long.MIN_VALUE;
    private int planningRootLimit = CenterPlanner.MAX_ROOTS;
    private boolean plannedBatchMode;
    private boolean queueMode;
    private boolean awaitingStructureReview;
    private int queueParallel;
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
        for (int grade : grades) if (grade > 0) return false;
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
        checkHasInputBus(errors);
        checkHasOutputBus(errors);
        checkHasInputHatch(errors);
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
        super.stopMachine(reason);
    }

    private void bindHatches(IGregTechTileEntity te) {
        discardPlanning();
        admission = null;
        inputFluidSlots = null;
        clearHatches();
        steamHatches.clear();
        coolingHatches.clear();
        structure.collectHatches(te, (hatch, casingTexture) -> {
            MTEHatch port = (MTEHatch) hatch.getMetaTileEntity();
            Class<?> type = port.getClass();
            if (isCoolingPort(port)) coolingHatches.add((MTESteamCoolingHatch) port);
            else if (isSteamPort(port)) steamHatches.add(port);
            else if (type == MTEHatchEnergyMulti.class) {
                addMultiAmpEnergyInputToMachineList(hatch, casingTexture);
                return;
            } else {
                addToMachineList(hatch, casingTexture);
                return;
            }
            port.updateTexture(casingTexture);
        });
    }

    static boolean acceptsPort(IMetaTileEntity meta) {
        if (!(meta instanceof MTEHatch hatch)) return false;
        Class<?> type = meta.getClass();
        return type == MTEHatchInput.class || type == MTEHatchInputBus.class
            || type == MTEHatchInputBusME.class
            || meta instanceof MTEHatchInput input && CenterMeInputs.supportsFluid(input)
            || type == MTEHatchOutputBusME.class
            || type == MTEHatchOutputME.class
            || type == MTEHatchInputBusCompressed.class
            || type == MTEHatchOutput.class
            || type == MTEHatchOutputBus.class
            || type == MTEHatchOutputBusCompressed.class
            || type == MTEHatchEnergy.class
            || type == MTEHatchEnergyMulti.class
            || isCoolingPort(hatch)
            || isSteamPort(hatch);
    }

    private static boolean isSteamPort(MTEHatch hatch) {
        Class<?> type = hatch.getClass();
        return type == MTEHatchHighPressureSteamInput.class || type == MTEHatchPressureSteamInput.class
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
        return portCount() <= MAX_PORTS && hasValidPort(mInputBusses)
            && hasValidPort(mOutputBusses)
            && hasValidPort(mInputHatches)
            && hasValidPort(mOutputHatches);
    }

    private int portCount() {
        return mInputBusses.size() + mOutputBusses.size()
            + mInputHatches.size()
            + mOutputHatches.size()
            + mEnergyHatches.size()
            + mExoticEnergyHatches.size()
            + steamHatches.size()
            + coolingHatches.size();
    }

    private static boolean hasValidPort(List<? extends MTEHatch> ports) {
        for (MTEHatch port : ports) if (port.isValid()) return true;
        return false;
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
        discardPlanning();
        planningRootLimit = maxPlanningRoots();
        nextProbe = 0;
        getBaseMetaTileEntity().markDirty();
        return "status.saved";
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
        var tooltip = new MultiblockTooltipBuilder()
            .addMachineType(StatCollector.translateToLocal("gtsr.ore_center.tooltip.type"))
            .addInfo(StatCollector.translateToLocal("gtsr.ore_center.tooltip.terminal"))
            .addInfo(StatCollector.translateToLocal("gtsr.ore_center.tooltip.queue"));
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
            if (installedModuleCount > 0) installedModuleCount--;
            discardPlanning();
            routeCache.clear();
            te.markDirty();
            return "Module package queued at the shared output.";
        }
        int type = slot % 6;
        int kind = type == 0 ? 0 : type <= 2 ? 1 : 2;
        int tier = structure.tier(te);
        for (Slot input : itemSlots()) {
            ItemStack pack = input.get();
            CenterModule module = CenterModuleItems.moduleOf(pack);
            int grade = CenterModuleItems.gradeOf(pack);
            if (choice != null && (module != choice || grade != choiceGrade)) continue;
            if (module == null || module.kind != kind || !module.acceptsGrade(grade, tier)) continue;
            if (!structure.canInstall(te, slot, module, grade)) return "The module installation is not ready.";
            if (!input.takePackage(pack)) return "No compatible package in the input bus.";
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
            installedModuleCount++;
            discardPlanning();
            routeCache.clear();
            te.markDirty();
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
        tag.setBoolean("QueueMode", queueMode);
        tag.setBoolean("BatchMode", isBatchModeEnabled());
        tag.setInteger("ConfiguredBatchModifier", isBatchModeEnabled() ? getMaxBatchSize() : 1);
        tag.setInteger("QueueParallel", queueParallel);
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
        for (int i = 0; i < grades.length; i++) if (grades[i] > 0 && (sectors & 1 << i / 6) != 0) installed++;
        tag.setInteger("Installed", installed);
        tag.setInteger("Graphs", graphs.size());
        tag.setInteger("Elapsed", elapsed);
        tag.setInteger("Duration", totalTicks);
        boolean preparing = isPreparing();
        tag.setBoolean("Preprocessing", preparing);
        tag.setString("WorkStage", workStage());
        if (admissionFault != null) tag.setBoolean("PaymentFault", true);
        tag.setInteger("PreparationElapsed", preparationElapsed);
        if (preparing) {
            tag.setInteger("Elapsed", Math.min(PREPARATION_TICKS - 1, preparationElapsed));
            tag.setInteger("Duration", PREPARATION_TICKS);
        }
        tag.setLong("Energy", energyTotal);
        tag.setInteger("BatchModules", batchModules);
        tag.setInteger("BatchRounds", batchRounds);
        tag.setLong("Steam", steamTotal);
        writeBillDetails(tag, "");
        if (preparing) {
            tag.setLong("Energy", 0);
            tag.setLong("Steam", 0);
        }
        SteamGrade steam = STEAMS[steamKind];
        SteamFuel fuel = SteamFuel.values()[steamKind];
        int divisor = baseWorkTicks == 0 ? steam.getDivisor() : steamDivisor(fuel, fixedSteamSettlement);
        long units = fixedSteamSettlement ? batchSteamUnits : tickCeiling(steamTotal, divisor);
        tag.setInteger("SteamDensity", divisor);
        tag.setLong("SteamUnits", preparing ? 0 : units);
        if (totalTicks > 0 && !preparing) {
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
        tag.setLong("Voltage", getMaxInputVoltage());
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
        int parallel = totalTicks > elapsed ? batchParallel : Math.max(queueParallel, batchParallel);
        int used = Math.min(batchRoots, parallel);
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
        for (Slot slot : itemSlots()) {
            ItemStack item = slot.get();
            CenterModule module = CenterModuleItems.moduleOf(item);
            if (module != null) {
                int type = module.ordinal() * 3 + CenterModuleItems.gradeOf(item) - 1;
                packs[type] += Math.min(Math.max(0, item.stackSize), Integer.MAX_VALUE - packs[type]);
            }
        }
        tag.setIntArray("Packs", packs);
        NBTTagList fluids = new NBTTagList();
        for (FluidSlot slot : fluidSlots()) {
            FluidStack fluid = slot.get();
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

    /** Used by the server-side graph editor. Existing batches keep their saved result. */
    public boolean setGraphs(List<CenterGraph> config) {
        IGregTechTileEntity te = getBaseMetaTileEntity();
        if (te == null || te.isClientSide()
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
        graphs.clear();
        graphs.addAll(next);
        configuredGraphs = true;
        nextGraphId = sequence;
        graphRevision++;
        discardPlanning();
        routeCache.clear();
        planningRootLimit = maxPlanningRoots();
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
        for (int i = 0; i < grades.length; i++) if ((mask & 1 << (i / 6)) != 0 && grades[i] > 0
            && MODULES[modules[i]] == CenterModule.LOGISTICS
            && structure.moduleIntact(te, i, CenterModule.LOGISTICS, grades[i])) count += grades[i];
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
        discardPlanning();
        if (quick) debugBuild = structure.debugBuild(te, player, modules, grades);
        te.markDirty();
        return quick ? "gtsr.wand.debug.build_started" : "gtsr.wand.debug.applied";
    }

    public boolean applyGraphEdit(EntityPlayer player, long expectedRevision, List<CenterGraph> edit) {
        if (!canEditGraphs(player) || expectedRevision != graphRevision) return false;
        Set<Long> known = new HashSet<>();
        for (CenterGraph graph : graphs) known.add(graph.id);
        if (edit.stream()
            .anyMatch(graph -> graph.id != 0 && !known.contains(graph.id))) return false;
        if (edit.size() > Math.max(graphCapacity(), graphs.size())) return false;
        return setGraphs(edit);
    }

    @Override
    public void onPostTick(IGregTechTileEntity te, long tick) {
        controllerDeadline = System.nanoTime() + 850_000;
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

    private void discardPlanning() {
        planning = null;
        admission = null;
    }

    private boolean isPreparing() {
        return (planning != null || admission != null) && elapsed >= totalTicks
            && pendingItems.isEmpty()
            && pendingFluids.isEmpty();
    }

    public String workStage() {
        if (admissionFault != null) return "payment_fault";
        if (elapsed < totalTicks) return "processing";
        if (isPreparing())
            return preparationElapsed < 5 || planning == null || !planning.routingReady() ? "species" : "quantity";
        return "idle";
    }

    private void mirrorProgress() {
        // The waiting recipe uses GT's normal progress channel, without publishing unpaid products.
        mProgresstime = isPreparing() ? Math.min(PREPARATION_TICKS - 1, preparationElapsed) : elapsed;
        mMaxProgresstime = isPreparing() ? PREPARATION_TICKS : totalTicks;
    }

    private void advancePreparation(long tick) {
        if (planning == null && admission == null || preparationLastTick == tick) return;
        preparationLastTick = tick;
        preparationElapsed = Math.min(PREPARATION_TICKS, preparationElapsed + 1);
    }

    private void tickBatch(IGregTechTileEntity te, long tick) {
        awaitingStructureReview = false;
        if (admissionFault != null) {
            setActiveIfChanged(te, false);
            return;
        }
        if (plannedBatchMode != isBatchModeEnabled()) {
            plannedBatchMode = isBatchModeEnabled();
            discardPlanning();
            planningRootLimit = maxPlanningRoots();
            te.markDirty();
        }
        if (debugBuild != null) {
            setActiveIfChanged(te, false);
            runDebugBuild(te);
            return;
        }
        if ((tick % 20) == 0 && plannedMask != 0) drainCooling(te);
        if (!mMachine || !structure.isExecutionReady(te) || !hasRequiredPorts()) {
            discardPlanning();
            setActiveIfChanged(te, false);
            return;
        }
        if (installedModuleCount > 0) {
            for (int i = 0; i < grades.length; i++) {
                if (grades[i] == 0) continue;
                CenterModule module = MODULES[modules[i]];
                if (structure.moduleBroken(i, module, grades[i])) {
                    grades[i] = 0;
                    if (installedModuleCount > 0) installedModuleCount--;
                    discardPlanning();
                    routeCache.clear();
                    te.markDirty();
                }
            }
        }
        if (elapsed < totalTicks) {
            payTick(te);
            if (elapsed < totalTicks) {
                if (planning == null || planning.batch() == null
                    || admission == null
                    || !admission.ready()
                    || preparationElapsed < PREPARATION_TICKS) advancePlanning(te, tick, false);
                return;
            }
            drainOutput(te);
        } else if (tick % 10 == 0) {
            drainOutput(te);
        }
        if (!pendingItems.isEmpty() || !pendingFluids.isEmpty()) {
            setActiveIfChanged(te, false);
            return;
        }
        totalTicks = elapsed = 0;
        advancePlanning(te, tick, true);
        boolean activePreparing = isPreparing() && te.isAllowedToWork();
        setActiveIfChanged(te, activePreparing);
        if (activePreparing) {
            visual.advanced(te.getTimer());
        }
    }

    private void advancePlanning(IGregTechTileEntity te, long tick, boolean allowCommit) {
        if (!te.isAllowedToWork()) return;
        if (tick < nextProbe) return;
        advancePreparation(tick);
        // Leave room for the final non-interruptible native lookup or inventory operation.
        if (!hasTickBudget()) return;
        long start = System.nanoTime();
        long slice = allowCommit ? 450_000 : 350_000;
        long deadline = start + Math.min(slice, PLANNING_WORLD_NANOS - workInTick);
        // Output and preparation share this controller tick: never grant a fresh slice after an expensive delivery.
        if (controllerDeadline != 0) deadline = Math.min(deadline, controllerDeadline);
        if (deadline - start <= 100_000) return;
        long measured = CenterTickTiming.begin();
        long callStart = measured == 0 ? 0 : System.nanoTime();
        try {
            planTick(te, tick, plannedTier, plannedMask, allowCommit, deadline);
        } finally {
            long callEnd = System.nanoTime();
            workInTick += callEnd - start;
            CenterTickTiming.planning(te, measured, callStart, callEnd);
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
                te.issueTileUpdate();
            }
            if (tier != plannedTier || mask != plannedMask) {
                discardPlanning();
                routeCache.clear();
                planningRootLimit = maxPlanningRoots();
                plannedTier = tier;
                plannedMask = mask;
                towerFireboxSynced = false;
                checkStructure(true, te);
            } else if (mask != 0 && structure.hatchesNeedBinding(te)) {
                bindHatches(te);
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

    private void planTick(IGregTechTileEntity te, long tick, int tier, int mask, boolean allowCommit, long deadline) {
        if (planning == null) {
            long snapshot = CenterTickTiming.begin();
            try {
                openPlanningSession(te, tick, tier, mask, deadline);
            } finally {
                CenterTickTiming.end(te, CenterTickTiming.Stage.INPUT_SNAPSHOT, snapshot);
            }
            if (planning == null) return;
        }
        // From tick five, overlap live-source indexing with the existing recipe planner. No source is reserved yet.
        if (preparationElapsed >= 5 && admission != null) advanceAdmission(te, planning.batch(), deadline);
        long graph = CenterTickTiming.begin();
        boolean timed = graph != 0;
        long queries = timed ? planning.nativeRecipeQueries() : 0;
        long hits = timed ? planning.reusedRecipeQueries() : 0;
        long routeHits = timed ? routeCache.hits() : 0;
        int routeChecks = timed ? planning.routeChecks() : 0;
        int stockEntries = timed ? planning.stockViewEntries() : 0;
        boolean ready = planning.advanceUntil(64, deadline, timed);
        if (timed) CenterTickTiming.graph(
            te,
            graph,
            planning,
            planning.nativeRecipeQueries() - queries,
            planning.reusedRecipeQueries() - hits,
            routeCache.hits() - routeHits,
            planning.routeChecks() - routeChecks,
            planning.stockViewEntries() - stockEntries);
        queueParallel = planning.parallelLimit();
        if (!ready) return;
        CenterPlanner.Batch batch = planning.batch();
        if (batch != null && admission != null && preparationElapsed >= 5) {
            advanceAdmission(te, batch, deadline);
            if (admission.failed) {
                discardPlanning();
                admission = null;
                nextProbe = tick + 1;
                return;
            }
            if (!admission.ready()) return;
        }
        // An already-paid batch remains the only transaction allowed to own the output buffer.
        if (batch != null && (!allowCommit || preparationElapsed < PREPARATION_TICKS)) return;
        if (batch != null && !structure.isNewBatchReady(te)) {
            awaitingStructureReview = true;
            return;
        }
        // Keep a ready plan for the next tick instead of stacking the atomic inventory transaction onto spent time.
        if (batch != null && System.nanoTime() >= deadline - 100_000) return;
        int retryLimit = planning.smallerRootLimit();
        int queueLimit = Math.max(1, planning.parallelLimit());
        CenterPlanner.Session completedPlan = planning;
        planning = null;
        if (retryLimit > 0) {
            admission = null;
            if (queueMode && retryLimit < queueLimit) {
                if (planningRootLimit > queueLimit) {
                    planningRootLimit = queueLimit;
                    return;
                }
                planningRootLimit = maxPlanningRoots();
                nextProbe = tick + 20;
                return;
            }
            planningRootLimit = retryLimit;
            return;
        }
        if (queueMode && batch == null) planningRootLimit = maxPlanningRoots();
        if (batch == null) admission = null;
        nextProbe = tick + 20;
        if (batch != null) {
            long measured = CenterTickTiming.begin();
            try {
                if (commit(te, batch, tier)) nextProbe = tick + 1;
                else if (admission != null && admission.outputBlocked) {
                    // Retain the unpaid plan while waiting for output space, never the native output transaction.
                    planning = completedPlan;
                } else admission = null;
            } finally {
                CenterTickTiming.end(te, CenterTickTiming.Stage.COMMIT, measured);
            }
        }
    }

    /**
     * Zero-allocation fast pre-check before opening an {@link Admission}: if no ME input bus is present
     * and every physical input bus slot is empty, {@code admission.itemSnapshots} is guaranteed empty.
     */
    private boolean canSkipEmptyAdmission() {
        boolean hasMeInputBus = false;
        boolean hasPhysicalItem = false;
        for (int i = 0, n = mInputBusses.size(); i < n; i++) {
            MTEHatchInputBus bus = mInputBusses.get(i);
            if (bus == null || !bus.isValid()) continue;
            if (bus instanceof MTEHatchInputBusME) {
                hasMeInputBus = true;
                break;
            }
            if (bus instanceof MTEHatchInputBusCompressed packed) {
                var inv = packed.getAEInventory();
                for (int s = 0, slots = inv.getSlots(); s < slots; s++) {
                    var stock = inv.getAEStackInSlot(s);
                    if (stock != null && stock.getStackSize() > 0) {
                        hasPhysicalItem = true;
                        break;
                    }
                }
            } else {
                IGregTechTileEntity tile = bus.getBaseMetaTileEntity();
                for (int s = 0, slots = tile.getSizeInventory(); s < slots; s++) {
                    if (!bus.isValidSlot(s)) continue;
                    ItemStack stack = tile.getStackInSlot(s);
                    if (stack != null && stack.stackSize > 0) {
                        hasPhysicalItem = true;
                        break;
                    }
                }
            }
            if (hasPhysicalItem) break;
        }
        return CenterSteadyStateGate.shouldSkipEmptyAdmission(hasMeInputBus, hasPhysicalItem);
    }

    private void openPlanningSession(IGregTechTileEntity te, long tick, int tier, int mask, long deadline) {
        if (admission == null) {
            if (canSkipEmptyAdmission()) {
                planningRootLimit = maxPlanningRoots();
                nextProbe = tick + 20;
                return;
            }
            int[][] counts = new int[MODULES.length][3];
            int[] best = new int[MODULES.length];
            int logistics = 0;
            for (int i = 0; i < grades.length; i++) if (grades[i] > 0 && (mask & 1 << (i / 6)) != 0) {
                CenterModule module = MODULES[modules[i]];
                if (!module.acceptsGrade(grades[i], tier) || !structure.moduleIntact(te, i, module, grades[i]))
                    continue;
                best[module.ordinal()] = Math.max(best[module.ordinal()], grades[i]);
                counts[module.ordinal()][grades[i] - 1]++;
                if (module == CenterModule.LOGISTICS) logistics += grades[i];
            }
            if (logistics == 0) {
                nextProbe = tick + 20;
                return;
            }
            List<CenterGraph> live = configuredGraphs ? assignedGraphs(logistics) : defaultGraphs(best);
            admission = new Admission();
            admission.sourceGraphs = live;
            admission.moduleCounts = counts;
            preparationElapsed = 0;
            preparationLastTick = Long.MIN_VALUE;
            advancePreparation(tick);
        }
        if (admission.discoveringSources()) {
            long measured = CenterTickTiming.begin();
            try {
                if (!admission.discoverSources(deadline)) return;
            } finally {
                CenterTickTiming.end(te, CenterTickTiming.Stage.INPUT_DISCOVERY, measured);
            }
        }
        if (admission.phase < 2) {
            long measured = CenterTickTiming.begin();
            try {
                admission.advance(null, deadline);
            } finally {
                CenterTickTiming.end(te, CenterTickTiming.Stage.INPUT_STOCK, measured);
            }
            if (admission.phase < 2) return;
        }
        if (admission.itemSnapshots.isEmpty()) {
            admission = null;
            planningRootLimit = maxPlanningRoots();
            nextProbe = tick + 20;
            return;
        }
        if (System.nanoTime() >= deadline) return;
        long fragments = CenterTickTiming.begin();
        boolean fluidsReady;
        try {
            if (admission.fluidFragments == null) admission.fluidFragments = new FluidFragments(
                admission.fluidSnapshots,
                admission.fluidAmounts,
                CenterPlanner.MAX_OUTPUTS);
            fluidsReady = admission.fluidFragments.advance(deadline);
        } finally {
            CenterTickTiming.end(te, CenterTickTiming.Stage.INPUT_FLUID_FRAGMENTS, fragments);
        }
        if (!fluidsReady || System.nanoTime() >= deadline) return;
        long setup = CenterTickTiming.begin();
        planning = new CenterPlanner.Session(
            admission.sourceGraphs,
            admission.itemSnapshots.toArray(new ItemStack[0]),
            admission.fluidFragments.result.toArray(new FluidStack[0]),
            admission.moduleCounts,
            tier,
            Integer.bitCount(mask),
            getMaxInputVoltage(),
            getMaxInputEu(),
            CenterPlanner.HEAT[tier],
            getBaseMetaTileEntity().getWorld()
                .getSeed() ^ sequence ^ (long) te.getXCoord() * 341873128712L ^ (long) te.getZCoord() * 132897987541L,
            debugIgnoreFluids,
            debugIgnoreEnergy,
            planningRootLimit,
            plannedBatchMode ? getMaxBatchSize() : 1,
            routeCache,
            graphRevision);
        planning.queueMode(queueMode);
        advancePreparation(tick);
        CenterTickTiming.end(te, CenterTickTiming.Stage.INPUT_SESSION, setup);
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
        nodes.add(new CenterGraph.Node(CenterProcess.CRUSHER, new int[] { wash || spin ? 1 : -1 }));
        if (wash) nodes.add(new CenterGraph.Node(CenterProcess.WASHER, new int[] { spin ? 2 : -1 }));
        if (spin) {
            nodes.add(new CenterGraph.Node(CenterProcess.CRUSHER, new int[] { nodes.size() + 1 }));
            nodes.add(new CenterGraph.Node(CenterProcess.CENTRIFUGE, new int[0]));
        }
        defaultRoute = Collections.singletonList(new CenterGraph(0, true, Collections.emptyList(), nodes));
        defaultRouteKey = key;
        return defaultRoute;
    }

    private void advanceAdmission(IGregTechTileEntity te, CenterPlanner.Batch batch, long deadline) {
        long measured = CenterTickTiming.begin();
        try {
            admission.advance(batch, deadline);
        } finally {
            CenterTickTiming.end(te, CenterTickTiming.Stage.PAYMENT_PREPARATION, measured);
        }
    }

    private boolean commit(IGregTechTileEntity te, CenterPlanner.Batch batch, int tier) {
        long validationTime = CenterTickTiming.begin();
        if (admission != null) admission.outputBlocked = false;
        if (!structure.isNewBatchReady(te) || batch.consumed.isEmpty()) return false;
        boolean meOutput = hasMeOutput();
        double capacity = outputCapacityRatio(batch, meOutput);
        if (capacity < 1) {
            if (admission != null && meOutput) admission.outputBlocked = true;
            if (batch.roots > 1 && !meOutput) planningRootLimit = Math.max(1, (int) (batch.roots * capacity));
            return false;
        }
        Admission payment = admission;
        if (payment == null || payment.batch != batch || !payment.ready() || !payment.validate()) return false;
        // Total tank capacity only bounds the batch size. Native staging also checks fluid identity and locks.
        if (!meOutput && !batch.outputFluids.isEmpty() && stageFluidOutputs(batch.outputFluids) == null) {
            payment.outputBlocked = true;
            return false;
        }
        Map<Slot, Integer> debits = payment.debits;
        Map<FluidSlot, Long> ingredients = payment.ingredients;
        SteamFuelAccount nextSteamAccount = steamAccount;
        SteamFuel creditedFuel = steamAccount.fuel();
        if (!fixedSteamSettlement && creditedFuel != null) nextSteamAccount = steamAccount
            .withBillingDivisor(steamDivisor(creditedFuel, false), steamDivisor(creditedFuel, true));
        int accepted = 0;
        if (!debugIgnoreFluids) {
            List<FluidSlot> dedicated = steamSlots();
            List<FluidSlot> supply = new ArrayList<>(dedicated);
            supply.addAll(payment.tanks);
            accepted = chooseSteam(batch, tier, dedicated, ingredients, nextSteamAccount);
            if (accepted < 0) accepted = chooseSteam(batch, tier, supply, ingredients, nextSteamAccount);
            if (accepted < 0) return false;
        }
        SteamFuel fuel = SteamFuel.values()[accepted];
        int duration = steamDuration(batch.ticks, fuel);
        if (!debugIgnoreEnergy && SteamWorkBudget.peak(batch.energy, duration, 1) > getMaxInputEu()) return false;
        CenterTickTiming.end(te, CenterTickTiming.Stage.COMMIT_VALIDATION, validationTime);
        long debitTime = CenterTickTiming.begin();
        // AE inventory hooks publish each quantity change. Persist each touched bus once per paid batch.
        Set<MTEHatchInputBusCompressed> compressed = null;
        int appliedItems = 0, appliedFluids = 0;
        String paying = "item";
        try {
            for (var debit : debits.entrySet()) {
                int taken;
                if (debit.getKey() instanceof CompressedSlot slot) {
                    if (compressed == null) compressed = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
                    compressed.add(slot.bus);
                    taken = slot.extract(debit.getValue());
                } else taken = debit.getKey()
                    .take(debit.getValue());
                if (taken != debit.getValue()) {
                    paymentFault(
                        te,
                        payment,
                        appliedItems,
                        appliedFluids,
                        taken,
                        taken < 0 ? "item:native_window" : "item");
                    return false;
                }
                appliedItems++;
            }
            paying = "fluid";
            for (var debit : ingredients.entrySet()) {
                long taken = debit.getKey()
                    .takeLong(debit.getValue());
                if (taken != debit.getValue()) {
                    paymentFault(te, payment, appliedItems, appliedFluids, taken, "fluid");
                    return false;
                }
                appliedFluids++;
            }
        } catch (RuntimeException failure) {
            paymentFault(
                te,
                payment,
                appliedItems,
                appliedFluids,
                -1,
                paying + ":"
                    + failure.getClass()
                        .getName());
            return false;
        } finally {
            if (compressed != null) compressed.forEach(MTEHatchInputBusCompressed::markDirty);
        }
        CenterTickTiming.end(te, CenterTickTiming.Stage.COMMIT_DEBIT, debitTime);
        long publicationTime = CenterTickTiming.begin();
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
        batchParallel = batch.parallel;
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
        paidOutput = payment.output;
        admission = null;
        mirrorBatchOutputs();
        for (ItemStack item : batch.consumed) ledger.add(item, 0, item.stackSize);
        for (ItemStack item : batch.bonuses) ledger.add(item, 2, item.stackSize);
        te.markDirty();
        CenterTickTiming.end(te, CenterTickTiming.Stage.COMMIT_PUBLICATION, publicationTime);
        return true;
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

    private int chooseSteam(CenterPlanner.Batch batch, int tier, List<FluidSlot> sources,
        Map<FluidSlot, ? extends Number> ingredients, SteamFuelAccount account) {
        for (int i = STEAMS.length - 1; i >= 0; i--) {
            SteamFuel fuel = SteamFuel.values()[i];
            Fluid fluid = STEAMS[i].resolveFluid();
            if (fluid == null || !acceptsSteam(tier, fuel)) continue;
            int duration = steamDuration(batch.ticks, fuel);
            if (!debugIgnoreEnergy && SteamWorkBudget.peak(batch.energy, duration, 1) > getMaxInputEu()) continue;
            long charge = SteamWorkBudget.peak(batch.steam, duration, 1);
            int divisor = steamDivisor(fuel, true);
            long needed = account.required(fuel, charge, divisor);
            if (!SteamWorkBudget.hasCoolingRoom(account, fuel, charge, divisor, coolingHatches)) continue;
            if (needed > Integer.MAX_VALUE) continue;
            if (needed == 0) return i;
            int remaining = (int) needed;
            for (FluidSlot slot : sources) {
                long alreadyReserved = reserved(ingredients, slot);
                long available = slot.available(fluid, null, alreadyReserved + remaining);
                remaining -= (int) Math.max(0, available - alreadyReserved);
                if (remaining <= 0) return i;
            }
        }
        return -1;
    }

    static int steamDuration(int baseTicks, SteamFuel fuel) {
        int speed = switch (fuel) {
            case SUPERHEATED, DENSE_SUPERHEATED -> 12;
            case SUPERCRITICAL, DENSE_SUPERCRITICAL -> 15;
            default -> 10;
        };
        return (int) tickCeiling(10L * baseTicks, speed);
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

    private static long reserved(Map<FluidSlot, ? extends Number> ingredients, FluidSlot slot) {
        Number value = ingredients.get(slot);
        return value == null ? 0 : value.longValue();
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
        if (baseWorkTicks > 0) {
            payAcceleratedTick(te);
            return;
        }
        boolean nextActive = false;
        try {
            int density = STEAMS[steamKind].getDivisor();
            long units = tickCeiling(steamTotal, density);
            long steamDebit = tickCharge(units, elapsed, totalTicks);
            if (steamDebit > Integer.MAX_VALUE) return;
            int steam = (int) steamDebit;
            int unpaidSteam = (int) Math.max(0, steamDebit - workingSteamCredit);
            long eu = tickCharge(energyTotal, elapsed, totalTicks);
            Map<FluidSlot, Integer> money = null;
            MTEHatch steamTank = null;
            if (units > 0 && (unpaidSteam > 0 || steam == 0)) {
                // Dense steam can round a tick's debit to zero. Still require a live supply to advance.
                int required = Math.max(1, unpaidSteam);
                Fluid fluid = STEAMS[steamKind].resolveFluid();
                if (fluid == null) return;
                for (int i = 0, n = steamHatches.size(); i < n; i++) {
                    MTEHatch hatch = steamHatches.get(i);
                    FluidStack contents = FluidSlot.get(hatch);
                    if (contents == null || contents.getFluid() != fluid
                        || contents.tag != null
                        || contents.amount <= 0) continue;
                    if (contents.amount >= required) steamTank = hatch;
                    break;
                }
                if (steamTank == null) {
                    List<FluidSlot> supply = steamSlots();
                    supply.addAll(fluidSlots());
                    money = new LinkedHashMap<>();
                    if (!reserve(supply, new FluidStack(fluid, required), money)) return;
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
            if (stored < eu) return;
            if (unpaidSteam > 0) {
                // ME power can disappear between simulation and extraction. Keep actual payments for this work tick.
                if (steamTank != null) workingSteamCredit += FluidSlot.take(steamTank, unpaidSteam);
                else for (var debit : money.entrySet()) {
                    workingSteamCredit += debit.getKey()
                        .take(debit.getValue());
                    te.markDirty();
                }
                te.markDirty();
            }
            if (workingSteamCredit < steamDebit || eu > 0 && !drainEnergyInput(eu)) return;
            workingSteamCredit -= steamDebit;
            if (!coolingHatches.isEmpty()) coolingSteam += (long) steam * density;
            elapsed++;
            visual.advanced(te.getTimer());
            nextActive = elapsed < totalTicks;
            te.markDirty();
        } finally {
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
            drainCooling(te);
            if (!SteamWorkBudget.hasCoolingRoom(steamAccount, fuel, steam, divisor, coolingHatches)) return;
            long unpaidEnergy = Math.max(0, eu - workingEnergyCredit);
            var energy = Iterables.concat(mEnergyHatches, mExoticEnergyHatches);
            if (!SteamWorkBudget.hasEnergy(unpaidEnergy, energy)) return;
            long needed = steamAccount.required(fuel, steam, divisor);
            if (needed > Integer.MAX_VALUE) return;
            if (needed > 0) {
                Fluid fluid = STEAMS[steamKind].resolveFluid();
                if (fluid == null) return;
                MTEHatch fastSteamTank = null;
                for (int i = 0, n = steamHatches.size(); i < n; i++) {
                    MTEHatch hatch = steamHatches.get(i);
                    FluidStack contents = FluidSlot.get(hatch);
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
                        int paid = FluidSlot.take(fastSteamTank, (int) needed);
                        if (steamAccount.credit(fuel, paid, divisor) && legacyCoolingFuel != null
                            && legacyCoolingFuel != fuel) {
                            coolingSteam = 0;
                            legacyCoolingFuel = null;
                        }
                        if (paid > 0) te.markDirty();
                    } catch (RuntimeException failure) {
                        admissionFault = new NBTTagCompound();
                        admissionFault.setString(
                            "Reason",
                            "working_steam:" + failure.getClass()
                                .getName());
                        admissionFault.setLong("Sequence", sequence);
                        te.markDirty();
                        return;
                    }
                } else {
                    Map<FluidSlot, Integer> money = new LinkedHashMap<>();
                    List<FluidSlot> supply = steamSlots();
                    supply.addAll(fluidSlots());
                    if (!reserve(supply, new FluidStack(fluid, (int) needed), money)) return;
                    try {
                        for (var debit : money.entrySet()) {
                            int paid = debit.getKey()
                                .take(debit.getValue());
                            if (steamAccount.credit(fuel, paid, divisor) && legacyCoolingFuel != null
                                && legacyCoolingFuel != fuel) {
                                coolingSteam = 0;
                                legacyCoolingFuel = null;
                            }
                            if (paid > 0) te.markDirty();
                        }
                    } catch (RuntimeException failure) {
                        admissionFault = new NBTTagCompound();
                        admissionFault.setString(
                            "Reason",
                            "working_steam:" + failure.getClass()
                                .getName());
                        admissionFault.setLong("Sequence", sequence);
                        te.markDirty();
                        return;
                    }
                }
                if (steamAccount.required(fuel, steam, divisor) != 0) return;
            }
            if (unpaidEnergy > 0) {
                workingEnergyCredit += SteamWorkBudget.takeEnergy(unpaidEnergy, energy);
                te.markDirty();
            }
            boolean collectCooling = !coolingHatches.isEmpty();
            if (workingEnergyCredit < eu || steam > 0 && !steamAccount.spend(fuel, steam, divisor, collectCooling))
                return;
            workingEnergyCredit -= eu;
            if (collectCooling) drainCooling(te);
            elapsed++;
            visual.advanced(te.getTimer());
            nextActive = elapsed < totalTicks;
            te.markDirty();
        } finally {
            setActiveIfChanged(te, nextActive);
        }
    }

    private void drainCooling(IGregTechTileEntity te) {
        for (MTESteamCoolingHatch hatch : coolingHatches) {
            if (coolingSteam < 160) break;
            if (!hatch.isValid()) continue;
            int moved = hatch.pushCoolingWater((int) Math.min(Integer.MAX_VALUE, coolingSteam / 160));
            if (moved > 0) {
                coolingSteam -= moved * 160L;
                te.markDirty();
            }
        }
        SteamFuel fuel = steamAccount.fuel();
        if (fuel == null || steamAccount.pendingCoolant() == 0 || fuel.coolant() == null) return;
        for (MTESteamCoolingHatch hatch : coolingHatches) {
            if (!hatch.isValid()) continue;
            int toPush = (int) Math.min(Integer.MAX_VALUE, steamAccount.pendingCoolant());
            int moved = hatch.acceptCoolingFluid(new FluidStack(fuel.coolant(), toPush), true);
            if (moved > 0) {
                steamAccount.takeCoolant(moved);
                te.markDirty();
            }
            if (steamAccount.pendingCoolant() == 0) break;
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
        Runnable itemOutput = null;
        FluidEjectionHelper fluidOutput = null;
        if (!pendingItems.isEmpty()) {
            var busses = getOutputBusses();
            itemOutput = CenterBatchOutput.emptyBusses(busses, pendingItems, paidOutput);
            if (itemOutput == null) {
                ItemEjectionHelper nativeOutput = new ItemEjectionHelper(busses, true);
                if (nativeOutput.ejectItems(pendingItems, 1) != 1) return;
                itemOutput = nativeOutput::commit;
            }
        }
        if (!pendingFluids.isEmpty()) {
            fluidOutput = stageFluidOutputs(pendingFluids);
            if (fluidOutput == null) return;
        }
        CenterTickTiming.end(te, CenterTickTiming.Stage.OUTPUT_PLANNING, planningTime);
        long applicationTime = CenterTickTiming.begin();
        if (itemOutput != null) itemOutput.run();
        if (fluidOutput != null) fluidOutput.commit();
        for (ItemStack item : pendingItems)
            if (CenterModuleItems.moduleOf(item) == null) ledger.add(item, 1, item.stackSize);
        pendingItems.clear();
        pendingFluids.clear();
        paidOutput = null;
        mirrorBatchOutputs();
        te.markDirty();
        CenterTickTiming.end(te, CenterTickTiming.Stage.OUTPUT_APPLICATION, applicationTime);
    }

    private void mirrorBatchOutputs() {
        mOutputItems = pendingItems.isEmpty() ? null : pendingItems.toArray(new ItemStack[0]);
        mOutputFluids = pendingFluids.isEmpty() ? null : pendingFluids.toArray(new FluidStack[0]);
    }

    private static final class SlotStock {

        final Slot slot;
        final int amount;

        SlotStock(Slot slot, int amount) {
            this.slot = slot;
            this.amount = amount;
        }
    }

    /** One batch's unpaid source allocation. It owns copies/slot references, never a native transaction or a lock. */
    private final class Admission {

        final List<Slot> slots;
        final List<FluidSlot> tanks;
        final Map<ItemId, List<SlotStock>> stock = new HashMap<>();
        final Map<FluidId, List<FluidStock>> fluids = new HashMap<>();
        final Map<Slot, Integer> debits = new LinkedHashMap<>();
        final Map<Slot, ItemStack> itemIdentity = new IdentityHashMap<>();
        final Map<FluidSlot, Long> ingredients = new LinkedHashMap<>();
        final Map<FluidSlot, FluidStack> fluidIdentity = new IdentityHashMap<>();
        final Map<FluidId, Integer> fluidCursors = new HashMap<>();
        final List<ItemStack> itemSnapshots = new ArrayList<>();
        final List<FluidStack> fluidSnapshots = new ArrayList<>();
        final List<Long> fluidAmounts = new ArrayList<>();
        List<CenterGraph> sourceGraphs;
        int[][] moduleCounts;
        CenterPlanner.Batch batch;
        CenterBatchOutput.Prepared output;
        int phase, cursor, demandCursor, sourceCursor, left;
        boolean failed, outputBlocked;
        List<SlotStock> itemSources;
        List<FluidStock> fluidSources;
        FluidId fluidKey;
        ItemInputs itemInputs;
        FluidInputs fluidInputs;
        FluidFragments fluidFragments;

        Admission() {
            this(new ArrayList<>(), new ArrayList<>());
            itemInputs = new ItemInputs(slots);
            fluidInputs = new FluidInputs(tanks);
        }

        Admission(List<Slot> slots, List<FluidSlot> tanks) {
            this.slots = slots;
            this.tanks = tanks;
        }

        boolean discoveringSources() {
            return itemInputs != null || fluidInputs != null;
        }

        boolean discoverSources(long deadline) {
            for (int units = 0; units < 64 && System.nanoTime() < deadline; units++) {
                if (itemInputs != null) {
                    if (!itemInputs.step()) itemInputs = null;
                } else if (fluidInputs != null) {
                    if (!fluidInputs.step()) fluidInputs = null;
                } else return true;
            }
            return !discoveringSources();
        }

        boolean ready() {
            return !failed && phase == 5;
        }

        void advance(CenterPlanner.Batch plan, long deadline) {
            if (failed || ready()) return;
            if (plan != null && batch == null) {
                batch = plan;
                output = new CenterBatchOutput.Prepared(plan.outputs);
            }
            for (int units = 0; units < 1024 && !failed && !ready(); units++) {
                if ((phase < 2 || (units & 7) == 0) && System.nanoTime() >= deadline) return;
                if (phase == 0) {
                    if (cursor < slots.size()) {
                        Slot slot = slots.get(cursor++);
                        ItemStack item = slot.get();
                        if (item != null && item.stackSize > 0) {
                            ItemStack snapshot = item.copy();
                            itemSnapshots.add(snapshot);
                            ItemId key = CenterPlanner.itemKey(snapshot);
                            List<SlotStock> group = stock.get(key);
                            if (group == null) {
                                group = new ArrayList<>();
                                stock.put(key, group);
                            }
                            group.add(new SlotStock(slot, item.stackSize));
                            itemIdentity.put(slot, snapshot);
                        }
                    } else {
                        cursor = 0;
                        phase++;
                    }
                } else if (phase == 1) {
                    if (cursor < tanks.size()) {
                        FluidSlot slot = tanks.get(cursor++);
                        FluidStock reading = slot.snapshot();
                        if (reading != null) {
                            FluidStack snapshot = reading.identity;
                            fluidSnapshots.add(snapshot);
                            fluidAmounts.add(reading.amount);
                            FluidId key = FluidId.create(snapshot);
                            List<FluidStock> group = fluids.get(key);
                            if (group == null) {
                                group = new ArrayList<>();
                                fluids.put(key, group);
                            }
                            group.add(reading);
                            fluidIdentity.put(slot, snapshot);
                        }
                    } else phase++;
                } else if (batch == null) return;
                else if (phase == 2) {
                    if (left == 0) {
                        if (demandCursor == batch.consumed.size()) {
                            phase++;
                            demandCursor = sourceCursor = 0;
                            continue;
                        }
                        ItemStack need = batch.consumed.get(demandCursor++);
                        left = need.stackSize;
                        itemSources = stock.get(CenterPlanner.itemKey(need));
                        sourceCursor = 0;
                    }
                    if (itemSources == null || sourceCursor == itemSources.size()) {
                        failed = true;
                        continue;
                    }
                    SlotStock source = itemSources.get(sourceCursor++);
                    int count = Math.min(left, source.amount - debits.getOrDefault(source.slot, 0));
                    if (count > 0) debits.put(source.slot, debits.getOrDefault(source.slot, 0) + count);
                    left -= count;
                } else if (phase == 3) {
                    if (debugIgnoreFluids || left == 0 && demandCursor == batch.consumedFluids.size()) {
                        phase++;
                        continue;
                    }
                    if (left == 0) {
                        FluidStack need = batch.consumedFluids.get(demandCursor++);
                        left = need.amount;
                        fluidKey = FluidId.create(need);
                        fluidSources = fluids.get(fluidKey);
                        sourceCursor = fluidCursors.getOrDefault(fluidKey, 0);
                    }
                    if (fluidSources == null || sourceCursor == fluidSources.size()) {
                        failed = true;
                        continue;
                    }
                    FluidStock source = fluidSources.get(sourceCursor);
                    long prior = ingredients.getOrDefault(source.slot, 0L);
                    int count = (int) Math.min(left, source.amount - prior);
                    if (count > 0) ingredients.put(source.slot, prior + count);
                    left -= count;
                    if (prior + count == source.amount) sourceCursor++;
                    fluidCursors.put(fluidKey, sourceCursor);
                } else if (output.advance(deadline)) phase++;
                else return;
            }
        }

        /** Final live comparisons only; never rebuild an inventory index at the payment boundary. */
        boolean validate() {
            for (var debit : debits.entrySet()) {
                Slot slot = debit.getKey();
                if (!slot.has(itemIdentity.get(slot), debit.getValue())) return false;
            }
            for (var debit : ingredients.entrySet()) {
                FluidStack expected = fluidIdentity.get(debit.getKey());
                long amount = debit.getValue();
                if (debit.getKey()
                    .available(expected.getFluid(), expected, amount) < amount) return false;
            }
            return true;
        }
    }

    private static final class FluidStock {

        final FluidSlot slot;
        final FluidStack identity;
        final long amount;

        FluidStock(FluidSlot slot, FluidStack identity, long amount) {
            this.slot = slot;
            this.identity = identity;
            this.amount = amount;
        }
    }

    private void paymentFault(IGregTechTileEntity te, Admission payment, int items, int fluids, long actual,
        String reason) {
        admissionFault = new NBTTagCompound();
        admissionFault.setString("Reason", reason);
        admissionFault.setLong("ActualAtFailure", actual);
        admissionFault.setLong("Sequence", sequence + 1);
        NBTTagList receipts = new NBTTagList();
        int index = 0;
        for (var debit : payment.debits.entrySet()) {
            NBTTagCompound row = payment.itemIdentity.get(debit.getKey())
                .writeToNBT(new NBTTagCompound());
            row.setLong("Requested", debit.getValue());
            row.setLong(
                "Paid",
                index < items ? debit.getValue() : index == items && actual >= 0 && "item".equals(reason) ? actual : 0);
            row.setBoolean("Uncertain", index == items && actual < 0 && reason.startsWith("item:"));
            row.setInteger("Slot", debit.getKey().index);
            row.setInteger("X", debit.getKey().te.getXCoord());
            row.setInteger("Y", debit.getKey().te.getYCoord());
            row.setInteger("Z", debit.getKey().te.getZCoord());
            receipts.appendTag(row);
            index++;
        }
        admissionFault.setTag("Items", receipts);
        receipts = new NBTTagList();
        index = 0;
        for (var debit : payment.ingredients.entrySet()) {
            NBTTagCompound row = payment.fluidIdentity.get(debit.getKey())
                .writeToNBT(new NBTTagCompound());
            row.setLong("Requested", debit.getValue());
            row.setLong(
                "Paid",
                index < fluids ? debit.getValue()
                    : index == fluids && actual >= 0 && "fluid".equals(reason) ? actual : 0);
            row.setBoolean("Uncertain", index == fluids && actual < 0 && reason.startsWith("fluid:"));
            var tile = debit.getKey().tank.getBaseMetaTileEntity();
            row.setInteger("X", tile.getXCoord());
            row.setInteger("Y", tile.getYCoord());
            row.setInteger("Z", tile.getZCoord());
            receipts.appendTag(row);
            index++;
        }
        admissionFault.setTag("Fluids", receipts);
        discardPlanning();
        admission = null;
        te.setActive(false);
        te.markDirty();
    }

    private static class Slot {

        final IGregTechTileEntity te;
        final IMetaTileEntity owner;
        final int index;

        Slot(IGregTechTileEntity te, int index) {
            this.te = te;
            this.owner = te.getMetaTileEntity();
            this.index = index;
        }

        ItemStack get() {
            return te.getStackInSlot(index);
        }

        boolean has(ItemStack expected, int quantity) {
            if (te.getMetaTileEntity() != owner || !(owner instanceof MTEHatch hatch) || !hatch.isValid()) return false;
            ItemStack live = get();
            return live != null && live.stackSize >= quantity
                && live.isItemEqual(expected)
                && ItemStack.areItemStackTagsEqual(live, expected);
        }

        boolean takePackage(ItemStack expected) {
            ItemStack current = get();
            if (current == null || current.stackSize < 1 || !ItemStack.areItemStacksEqual(current, expected))
                return false;
            ItemStack taken = te.decrStackSize(index, 1);
            return taken != null && taken.stackSize == 1
                && taken.isItemEqual(expected)
                && ItemStack.areItemStackTagsEqual(taken, expected);
        }

        int take(int count) {
            ItemStack taken = te.decrStackSize(index, count);
            return taken == null ? 0 : taken.stackSize;
        }
    }

    private static final class CompressedSlot extends Slot {

        private final MTEHatchInputBusCompressed bus;

        CompressedSlot(MTEHatchInputBusCompressed bus, int index) {
            super(bus.getBaseMetaTileEntity(), index);
            this.bus = bus;
        }

        @Override
        ItemStack get() {
            var stock = bus.getAEInventory()
                .getAEStackInSlot(index);
            return stock == null ? null : stock.getItemStack();
        }

        @Override
        boolean takePackage(ItemStack expected) {
            var current = bus.getAEInventory()
                .getAEStackInSlot(index);
            if (current == null || current.getStackSize() < 1
                || !current.getItemStack()
                    .isItemEqual(expected)
                || !ItemStack.areItemStackTagsEqual(current.getItemStack(), expected)) return false;
            var taken = bus.getAEInventory()
                .extractAEItem(index, 1, false, true);
            bus.markDirty();
            return taken != null && taken.getStackSize() == 1;
        }

        @Override
        int take(int count) {
            int taken = extract(count);
            bus.markDirty();
            return taken;
        }

        int extract(int count) {
            var taken = bus.getAEInventory()
                .extractAEItem(index, count, false, true);
            return taken == null ? 0 : (int) taken.getStackSize();
        }
    }

    private static final class MeSlot extends Slot {

        private final MTEMineralIntegrationCenter host;
        private final CenterMeInputs.ItemSource source;

        MeSlot(MTEMineralIntegrationCenter host, CenterMeInputs.ItemSource source) {
            super(source.bus.getBaseMetaTileEntity(), source.index);
            this.host = host;
            this.source = source;
        }

        @Override
        ItemStack get() {
            return source.get();
        }

        @Override
        boolean has(ItemStack expected, int quantity) {
            return source.has(expected, quantity);
        }

        @Override
        boolean takePackage(ItemStack expected) {
            ItemStack current = source.get();
            // ME filter indices overlap physical circuit/manual indices outside the native recipe window.
            return expected != null && current != null
                && current.stackSize >= 1
                && current.isItemEqual(expected)
                && ItemStack.areItemStackTagsEqual(current, expected)
                && source.takeDirect(1) == 1;
        }

        @Override
        int take(int count) {
            return source.take(count, host);
        }
    }

    private static class FluidSlot {

        final MTEHatch tank;

        FluidSlot(MTEHatch tank) {
            this.tank = tank;
        }

        FluidStack get() {
            return get(tank);
        }

        static FluidStack get(MTEHatch tank) {
            FluidStack contents = tank.isValid() ? tank.getFluid() : null;
            if (contents != null && contents.getFluid() == Materials.DenseSupercriticalSteam.mGas
                && PipelessSteamSupport.isSupplyHatch(tank)) return null;
            return contents;
        }

        FluidStock snapshot() {
            FluidStack live = get();
            return live == null || live.amount <= 0 ? null : new FluidStock(this, live.copy(), live.amount);
        }

        long available(Fluid fluid, FluidStack exact, long cap) {
            FluidStack live = get();
            if (live == null || live.getFluid() != fluid || exact != null && !live.isFluidEqual(exact)) return 0;
            return Math.min(cap, Math.max(0, live.amount));
        }

        long takeLong(long count) {
            return count < 0 || count > Integer.MAX_VALUE ? 0 : take((int) count);
        }

        int take(int count) {
            return take(tank, count);
        }

        static int take(MTEHatch tank, int count) {
            FluidStack taken = tank.drain(count, true);
            return taken == null ? 0 : taken.amount;
        }
    }

    private static final class MeFluidSlot extends FluidSlot {

        // Bound recipe views by the existing snapshot size, independently of the network's total stock.
        private static final long SNAPSHOT_LIMIT = (long) Integer.MAX_VALUE * CenterPlanner.MAX_OUTPUTS;
        private final CenterMeInputs.FluidSource source;

        MeFluidSlot(CenterMeInputs.FluidSource source) {
            super(source.hatch);
            this.source = source;
        }

        @Override
        FluidStock snapshot() {
            long amount = source.amount(SNAPSHOT_LIMIT);
            return amount <= 0 ? null : new FluidStock(this, stackView(amount), amount);
        }

        @Override
        long available(Fluid fluid, FluidStack exact, long cap) {
            return source.amount(fluid, exact, Math.min(cap, SNAPSHOT_LIMIT));
        }

        @Override
        FluidStack get() {
            long available = source.amount(SNAPSHOT_LIMIT);
            return available <= 0 ? null : stackView(available);
        }

        private FluidStack stackView(long available) {
            FluidStack stack = source.prototype.copy();
            stack.amount = (int) Math.min(Integer.MAX_VALUE, available);
            return stack;
        }

        @Override
        int take(int count) {
            return (int) source.take(count);
        }

        @Override
        long takeLong(long count) {
            return source.take(count);
        }
    }

    private List<Slot> itemSlots() {
        List<Slot> slots = new ArrayList<>();
        ItemInputs inputs = new ItemInputs(slots);
        while (inputs.step()) {}
        return slots;
    }

    private final class ItemInputs {

        private final List<Slot> slots;
        private final CenterMeInputs.ItemSources me = new CenterMeInputs.ItemSources();
        private int physical, index, network;
        private int size = -1;

        ItemInputs(List<Slot> slots) {
            this.slots = slots;
        }

        boolean step() {
            if (physical < mInputBusses.size()) {
                MTEHatchInputBus bus = mInputBusses.get(physical);
                if (!bus.isValid()) {
                    nextPhysical();
                    return true;
                }
                if (bus.getClass() == MTEHatchInputBusME.class) {
                    MTEHatchInputBusME input = (MTEHatchInputBusME) bus;
                    slots.add(new Slot(input.getBaseMetaTileEntity(), input.getManualSlot()));
                    slots.add(new Slot(input.getBaseMetaTileEntity(), input.getCircuitSlot()));
                    nextPhysical();
                    return true;
                }
                if (bus instanceof MTEHatchInputBusCompressed packed) {
                    if (size < 0) size = packed.getAEInventory()
                        .getSlots();
                    if (index < size) slots.add(new CompressedSlot(packed, index++));
                } else {
                    IGregTechTileEntity tile = bus.getBaseMetaTileEntity();
                    if (size < 0) size = tile.getSizeInventory();
                    if (index < size) {
                        int slot = index++;
                        if (bus.isValidSlot(slot)) slots.add(new Slot(tile, slot));
                    }
                }
                if (index >= size) nextPhysical();
                return true;
            }
            if (network >= mInputBusses.size()) return false;
            int before = me.result.size();
            me.add(mInputBusses.get(network++));
            for (int i = before; i < me.result.size(); i++)
                slots.add(new MeSlot(MTEMineralIntegrationCenter.this, me.result.get(i)));
            return true;
        }

        private void nextPhysical() {
            physical++;
            index = 0;
            size = -1;
        }
    }

    private List<FluidSlot> fluidSlots() {
        boolean me = false;
        for (MTEHatchInput hatch : mInputHatches) if (CenterMeInputs.supportsFluid(hatch)) {
            me = true;
            break;
        }
        if (!me && inputFluidSlots != null && inputFluidSlotCount == mInputHatches.size()) return inputFluidSlots;
        List<FluidSlot> slots = new ArrayList<>();
        FluidInputs inputs = new FluidInputs(slots);
        while (inputs.step()) {}
        inputFluidSlotCount = mInputHatches.size();
        inputFluidSlots = me ? null : slots;
        return slots;
    }

    private final class FluidInputs {

        private final List<FluidSlot> slots;
        private final CenterMeInputs.FluidSources me = new CenterMeInputs.FluidSources();
        private int physical, network;

        FluidInputs(List<FluidSlot> slots) {
            this.slots = slots;
        }

        boolean step() {
            if (physical < mInputHatches.size()) {
                MTEHatchInput hatch = mInputHatches.get(physical++);
                if (hatch.isValid() && !CenterMeInputs.supportsFluid(hatch)) slots.add(new FluidSlot(hatch));
                return true;
            }
            if (network >= mInputHatches.size()) return false;
            int before = me.result.size();
            me.add(mInputHatches.get(network++));
            for (int i = before; i < me.result.size(); i++) slots.add(new MeFluidSlot(me.result.get(i)));
            return true;
        }
    }

    /** Keep every configured identity visible before spending the remaining bounded quantity-copy budget. */
    static FluidStack[] splitFluidSnapshot(List<FluidStack> identities, List<Long> amounts, int budget) {
        FluidFragments fragments = new FluidFragments(identities, amounts, budget);
        fragments.advance(Long.MAX_VALUE);
        return fragments.result.toArray(new FluidStack[0]);
    }

    static final class FluidFragments {

        final List<FluidStack> result = new ArrayList<>();
        private final List<FluidStack> identities;
        private final List<Long> amounts;
        private final long[] remaining;
        private final int budget;
        private int initial, extra;

        FluidFragments(List<FluidStack> identities, List<Long> amounts, int budget) {
            if (identities.size() > budget) throw new IllegalArgumentException("Too many configured fluid identities");
            this.identities = identities;
            this.amounts = amounts;
            this.budget = budget;
            remaining = new long[identities.size()];
        }

        boolean advance(long deadline) {
            return advance(deadline, Integer.MAX_VALUE);
        }

        boolean advance(long deadline, int units) {
            while (initial < identities.size()) {
                if (units-- <= 0 || deadline != Long.MAX_VALUE && System.nanoTime() >= deadline) return false;
                int index = initial++;
                long count = amounts.get(index);
                if (count > 0) remaining[index] = count - add(index, count);
            }
            while (extra < identities.size() && result.size() < budget) {
                if (units-- <= 0 || deadline != Long.MAX_VALUE && System.nanoTime() >= deadline) return false;
                if (remaining[extra] == 0) extra++;
                else remaining[extra] -= add(extra, remaining[extra]);
            }
            return true;
        }

        private int add(int index, long count) {
            FluidStack part = identities.get(index)
                .copy();
            part.amount = (int) Math.min(Integer.MAX_VALUE, count);
            result.add(part);
            return part.amount;
        }
    }

    /** Initialize only controller-local DTO/ledger types; no world, registry mutation or real resource transaction. */
    static void warmUpLocalTypes(ItemStack sample) {
        new SlotStock(null, 0);
        new FluidSlot(null);
        new CenterLedger().add(sample.copy(), 0, 1);
        new CenterBatchOutput.Prepared(Collections.singletonList(sample)).advance(Long.MAX_VALUE);
        CenterMeInputs.warmUp(sample);
        try {
            ClassLoader loader = MTEMineralIntegrationCenter.class.getClassLoader();
            for (Class<?> type : new Class<?>[] { Admission.class, FluidStock.class, MeSlot.class, MeFluidSlot.class })
                Class.forName(type.getName(), true, loader);
        } catch (ClassNotFoundException impossible) {
            throw new IllegalStateException("Missing center payment types", impossible);
        }
    }

    private List<FluidSlot> steamSlots() {
        List<FluidSlot> next = new ArrayList<>();
        for (MTEHatch hatch : steamHatches) if (hatch.isValid()) next.add(new FluidSlot(hatch));
        return next;
    }

    private static boolean reserve(List<FluidSlot> tanks, FluidStack need, Map<FluidSlot, Integer> debits) {
        return reserveFrom(tanks, need, debits, 0) >= 0;
    }

    private static int reserveFrom(List<FluidSlot> tanks, FluidStack need, Map<FluidSlot, Integer> debits, int cursor) {
        int left = need.amount;
        if (left <= 0) return cursor;
        for (int i = cursor; i < tanks.size(); i++) {
            FluidSlot slot = tanks.get(i);
            FluidStack fluid = slot.get();
            if (fluid == null || !fluid.isFluidEqual(need)) continue;
            int prior = debits.getOrDefault(slot, 0);
            int n = Math.min(left, fluid.amount - prior);
            if (n > 0) debits.put(slot, prior + n);
            left -= n;
            if (left == 0) return i;
        }
        return -1;
    }

    @Override
    public String[] getInfoData() {
        return new String[] { "Mineral Processing Integration Center", "Pad " + (selectedSlot + 1) + "/36",
            "Batch " + sequence + " · " + elapsed + "/" + totalTicks + " t",
            "Buffered outputs " + pendingItems.size() + "/" + pendingFluids.size() };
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
        if (admissionFault != null) tag.setTag("CenterAdmissionFault", admissionFault.copy());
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
        NBTTagList configs = new NBTTagList(), items = new NBTTagList(), fluids = new NBTTagList();
        for (CenterGraph graph : graphs) configs.appendTag(graph.save());
        for (ItemStack item : pendingItems) {
            NBTTagCompound saved = item.writeToNBT(new NBTTagCompound());
            saved.setInteger("CenterQuantity", item.stackSize);
            items.appendTag(saved);
        }
        for (FluidStack fluid : pendingFluids) fluids.appendTag(fluid.writeToNBT(new NBTTagCompound()));
        tag.setTag("CenterGraphs", configs);
        tag.setTag("CenterItemOutputs", items);
        tag.setTag("CenterFluidOutputs", fluids);
        structure.save(tag, getBaseMetaTileEntity());
    }

    @Override
    public void onUnload() {
        inputFluidSlots = null;
        admission = null;
        paidOutput = null;
        com.miaokatze.gtsr.common.machinevisual.VirtualStructureNetwork.remove(getBaseMetaTileEntity());
        structure.detach(getBaseMetaTileEntity());
        discardPlanning();
        routeCache.clear();
        super.onUnload();
    }

    @Override
    public void onRemoval() {
        inputFluidSlots = null;
        admission = null;
        paidOutput = null;
        com.miaokatze.gtsr.common.machinevisual.VirtualStructureNetwork.remove(getBaseMetaTileEntity());
        structure.controllerRemoved(getBaseMetaTileEntity());
        discardPlanning();
        routeCache.clear();
        super.onRemoval();
    }

    @Override
    public void loadNBTData(NBTTagCompound tag) {
        inputFluidSlots = null;
        super.loadNBTData(tag);
        admission = null;
        paidOutput = null;
        admissionFault = tag.hasKey("CenterAdmissionFault", 10)
            ? (NBTTagCompound) tag.getCompoundTag("CenterAdmissionFault")
                .copy()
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
        towerFireboxSynced = false;
        for (int i = 0; i < types.length && i < levels.length && i < grades.length; i++) {
            if (types[i] >= 0 && types[i] < MODULES.length && levels[i] > 0 && levels[i] <= 3) {
                modules[i] = types[i];
                grades[i] = levels[i];
                installedModuleCount++;
            }
        }
        selectedSlot = Math.floorMod(tag.getInteger("CenterPad"), 36);
        totalTicks = Math.max(0, Math.min(24000, tag.getInteger("CenterDuration")));
        elapsed = Math.max(0, Math.min(totalTicks, tag.getInteger("CenterElapsed")));
        steamKind = Math.floorMod(tag.getInteger("CenterSteamKind"), STEAMS.length);
        steamTotal = Math.max(0, tag.getLong("CenterSteam"));
        coolingSteam = Math.max(0, tag.getLong("CenterCoolingSteam"));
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
        for (int i = 0; i < configs.tagCount() && i < CenterGraph.MAX_GRAPHS; i++) {
            try {
                CenterGraph graph = CenterGraph.load(configs.getCompoundTagAt(i));
                if (graph.id >= Long.MAX_VALUE - CenterGraph.MAX_GRAPHS) continue;
                if (graph.id != 0 && !ids.add(graph.id)) continue;
                nextGraphId = Math.max(nextGraphId, graph.id + 1);
                graphs.add(graph);
            } catch (IllegalArgumentException ignored) {
                // A malformed graph is not executable.
            }
        }
        for (int i = 0; i < graphs.size(); i++) if (graphs.get(i).id == 0) graphs.set(
            i,
            graphs.get(i)
                .withId(nextGraphId++));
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
        discardPlanning();
        preparationElapsed = 0;
        preparationLastTick = Long.MIN_VALUE;
        routeCache.clear();
        plannedTier = -1;
        plannedMask = 0;
        mMachine = false;
        mProgresstime = elapsed;
        mMaxProgresstime = totalTicks;
        mirrorBatchOutputs();
    }
}
