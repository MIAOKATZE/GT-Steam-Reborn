// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.isAir;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.onElementPass;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.minimumCasings;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.withRedstoneHatch;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.StatCollector;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import com.gtnewhorizon.structurelib.alignment.IAlignmentLimits;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.alignment.enumerable.Flip;
import com.gtnewhorizon.structurelib.alignment.enumerable.Rotation;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.miaokatze.gtsr.api.compat.GTVersionCompat;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.blocks.SingularityPreset;
import com.miaokatze.gtsr.common.blocks.TileSpacetimeSingularity;
import com.miaokatze.gtsr.common.dimension.prosperity.portal.SpacetimeGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.travel.SpacetimeEffects;
import com.miaokatze.gtsr.common.gui.MTESpacetimeCalibrationGui;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.MachineShape;
import com.miaokatze.gtsr.common.structure.MachineShape.Offsets;

import bartworks.system.material.WerkstoffLoader;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.GregTechAPI;
import gregtech.api.casing.Casings;
import gregtech.api.enums.HatchElement;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IHatchElement;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchMaintenance;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.ExoticEnergyInputHelper;
import gregtech.api.util.GTUtility;
import gregtech.api.util.IGTHatchAdder;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.api.util.shutdown.ShutDownReason;
import gregtech.api.util.shutdown.ShutDownReasonRegistry;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchSteamBusInput;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchSteamBusOutput;

/** LuV utility machine. No recipe or synthetic progress timer is used to sustain its portal. */
@IMetaTileEntity.SkipGenerateDescription
public class MTESpacetimeCalibration extends MTEEnhancedMultiBlockBase<MTESpacetimeCalibration>
    implements ISurvivalConstructable {

    private static IStructureDefinition<MTESpacetimeCalibration> legacyDefinition;
    private static IStructureDefinition<MTESpacetimeCalibration> definition;
    private static final int OFFSET_X = 21, OFFSET_Y = 43, OFFSET_Z = 1;
    private static final Offsets LEGACY_OFFSETS = new Offsets(OFFSET_X, OFFSET_Y, OFFSET_Z);
    // C includes the two marked utility-port positions; all remain interchangeable.
    private static final int MIN_CASINGS = minimumCasings(824);
    private int mCasingCount;
    private boolean corePositionKnown, replaceCore;
    private int coreX, coreY, coreZ;
    private int guiState;
    private boolean lastPublishedVisible;
    private Vec3 lastPublishedCentre;
    private int preheatTicks;
    private boolean portalActive;
    private boolean mChunksChecked;
    private boolean mCachedChunksLoaded;
    private long setting, revision, availablePower, lastDraw;
    private int lastOutput;
    private SpacetimeProduction.Rate rate;
    private List<FluidStack> outputs;

    public MTESpacetimeCalibration(int id, String name, String localizedName) {
        super(id, name, localizedName);
    }

    public MTESpacetimeCalibration(String name) {
        super(name);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity tile) {
        return new MTESpacetimeCalibration(mName);
    }

    @Override
    protected IAlignmentLimits getInitialAlignmentLimits() {
        return (direction, rotation, flip) -> direction.offsetY == 0 && direction != ForgeDirection.UNKNOWN
            && rotation == Rotation.NORMAL
            && flip == Flip.NONE;
    }

    private boolean legalFacing() {
        return getExtendedFacing().getDirection().offsetY == 0
            && getExtendedFacing().getDirection() != ForgeDirection.UNKNOWN
            && getExtendedFacing().getRotation() == Rotation.NORMAL
            && getExtendedFacing().getFlip() == Flip.NONE;
    }

    private static Block requiredBlock(String mod, String name) {
        Block block = GameRegistry.findBlock(mod, name);
        if (block == null) throw new IllegalStateException("Missing portal material " + mod + ":" + name);
        return block;
    }

    private static IStructureDefinition<MTESpacetimeCalibration> createStructureDefinition(MachineShape shape) {
        if (WerkstoffLoader.RhodiumPlatedPalladium == null)
            throw new IllegalStateException("Missing Rhodium Plated Palladium material");
        var builder = StructureDefinition.<MTESpacetimeCalibration>builder();
        if (shape != null) shape.addTo(builder);
        else builder.addShape("main", transpose(SpacetimeGeometry.shape()));
        return builder
            .addElement(
                'C',
                withRedstoneHatch(
                    ofChain(
                        buildHatchAdder(MTESpacetimeCalibration.class).atLeast(UtilityHatchElement.values())
                            .casingIndex(6)
                            .hint(1)
                            .build(),
                        onElementPass(t -> t.mCasingCount++, ofBlock(GregTechAPI.sBlockCasings1, 6)))))
            .addElement('Q', ofBlock(GregTechAPI.sBlockCasings1, 15))
            .addElement(
                'R',
                ofBlock(requiredBlock("gregtech", "bw.frames"), WerkstoffLoader.RhodiumPlatedPalladium.getmID()))
            .addElement('G', ofBlock(GTVersionCompat.getTieredBorosilicateGlassBlock(), 3))
            .addElement('F', ofBlock(GregTechAPI.sBlockReinforced, 10))
            .addElement('-', isAir())
            .addElement('S', coreElement())
            .build();
    }

    @Override
    public IStructureDefinition<MTESpacetimeCalibration> getStructureDefinition() {
        MachineShape shape = machineShape();
        if (shape != null) {
            if (definition == null) definition = createStructureDefinition(shape);
            return definition;
        }
        if (legacyDefinition == null) legacyDefinition = createStructureDefinition(null);
        return legacyDefinition;
    }

    private MachineShape machineShape() {
        return ControllerRevision.isNew(mName) ? MachineShape.of(ControllerRevision.SPACETIME_CALIBRATION) : null;
    }

    private Offsets mainOffsets() {
        MachineShape shape = machineShape();
        return shape == null ? LEGACY_OFFSETS : shape.offsets("main");
    }

    @Override
    public void construct(ItemStack stack, boolean hintsOnly) {
        Offsets offsets = mainOffsets();
        if (legalFacing()) buildPiece("main", stack, hintsOnly, offsets.a(), offsets.b(), offsets.c());
    }

    @Override
    public int survivalConstruct(ItemStack stack, int budget, ISurvivalBuildEnvironment env) {
        if (mMachine || !legalFacing()) return -1;
        Offsets offsets = mainOffsets();
        return survivalBuildPiece("main", stack, offsets.a(), offsets.b(), offsets.c(), budget, env, false, true);
    }

    @Override
    public void checkMachine(IGregTechTileEntity tile, ItemStack stack, List<StructureError> errors) {
        mCasingCount = 0;
        availablePower = 0;
        rate = null;
        Offsets offsets = mainOffsets();
        boolean footprintLoaded = chunksLoaded();
        mCachedChunksLoaded = footprintLoaded;
        mChunksChecked = true;
        if (!footprintLoaded) {
            GtsrStructureRecovery.markUnknown(this);
            return;
        }
        if (!legalFacing() || !checkPiece("main", offsets.a(), offsets.b(), offsets.c(), errors)
            || mCasingCount < minimumCasings(machineShape(), "main", MIN_CASINGS)
            || (mEnergyHatches.isEmpty() && mExoticEnergyHatches.isEmpty())
            || mMaintenanceHatches.isEmpty()
            || getExoticAndNormalEnergyHatchList().stream()
                .anyMatch(hatch -> hatch.maxEUInput() < SpacetimeProduction.LUV)) {
            if (errors.isEmpty()) errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
        } else {
            availablePower = ExoticEnergyInputHelper.getTotalEuMulti(getExoticAndNormalEnergyHatchList());
        }
    }

    private boolean chunksLoaded() {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        // Check corners and all covering chunks without loading any; partial unload disables attraction immediately.
        Vec3 a;
        Vec3 b;
        MachineShape shape = machineShape();
        if (shape != null) {
            var bounds = shape.summary()
                .minimum();
            Offsets offsets = bounds.offsets();
            a = reviewedCorner(tile, -offsets.a(), -offsets.b(), -offsets.c());
            b = reviewedCorner(
                tile,
                bounds.width() - 1 - offsets.a(),
                bounds.height() - 1 - offsets.b(),
                bounds.depth() - 1 - offsets.c());
        } else {
            a = localToWorld(2, 0, 0);
            b = localToWorld(45, 46, 9);
        }
        if (Math.min(a.yCoord, b.yCoord) < 0 || Math.max(a.yCoord, b.yCoord) > tile.getWorld()
            .getHeight()) return false;
        int minX = ((int) Math.floor(Math.min(a.xCoord, b.xCoord))) >> 4;
        int maxX = ((int) Math.floor(Math.max(a.xCoord, b.xCoord))) >> 4;
        int minZ = ((int) Math.floor(Math.min(a.zCoord, b.zCoord))) >> 4;
        int maxZ = ((int) Math.floor(Math.max(a.zCoord, b.zCoord))) >> 4;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) if (!tile.getWorld()
            .getChunkProvider()
            .chunkExists(x, z)) return false;
        return true;
    }

    private Vec3 reviewedCorner(IGregTechTileEntity tile, int a, int b, int c) {
        return getExtendedFacing().getWorldOffset(Vec3.createVectorHelper(a, b, c))
            .addVector(tile.getXCoord() + .5, tile.getYCoord() + .5, tile.getZCoord() + .5);
    }

    @Override
    protected void runMachine(IGregTechTileEntity tile, long tick) {
        // The standard base maintains structure/maintenance/error flags; this utility has no recipes.
    }

    @Override
    public void onPostTick(IGregTechTileEntity tile, long tick) {
        super.onPostTick(tile, tick);
        if (!tile.isServerSide()) return;
        if (GtsrStructureRecovery.isRecovering(this)) {
            if (tile.isActive()) tile.setActive(false);
            if (portalActive || guiState == 8) shutdownCoreForUnload();
            portalActive = false;
            guiState = 3;
            return;
        }
        if (!mMachine) {
            stopWithState(3);
            return;
        }
        boolean coarseTick = (tick % 20 == 0);
        if (coarseTick || getRepairStatus() != getIdealStatus()) {
            checkMaintenance();
        }
        if (!mChunksChecked || coarseTick) {
            mCachedChunksLoaded = chunksLoaded();
            mChunksChecked = true;
        }
        if (!mCachedChunksLoaded || !legalFacing()) {
            stopWithState(3);
            return;
        }
        if (!tile.isAllowedToWork()) {
            stopWithState(6);
            return;
        }
        if (getRepairStatus() != getIdealStatus() || !doRandomMaintenanceDamage()) {
            stopWithState(4);
            return;
        }
        if (SpacetimeProduction.producing(setting)) {
            if (guiState != 9 || coarseTick) produce(tile, coarseTick);
            return;
        }
        // Never place and immediately tear down a cold core every tick while its hatches are empty.
        long draw = preheatTicks < 600 ? 30720 : 15360;
        var hatches = getExoticAndNormalEnergyHatchList();
        if (storedEnergy(hatches) < draw) {
            stopWithState(5);
            return;
        }
        if ((!corePositionKnown || replaceCore || coarseTick) && !ensureCore()) {
            stopWithState(7);
            return;
        }
        TileSpacetimeSingularity core = ownedCore(coreX, coreY, coreZ);
        if (core == null) {
            stopWithState(7);
            return;
        }
        if (!ExoticEnergyInputHelper.drainEnergy(draw, hatches)) {
            stopWithState(5);
            return;
        }
        lastDraw = draw;
        boolean wasActive = portalActive;
        if (preheatTicks < 600) preheatTicks++;
        portalActive = preheatTicks >= 600;
        guiState = portalActive ? 2 : 1;
        if (!tile.isActive()) tile.setActive(true);
        if (!portalActive || portalActive != wasActive || coarseTick) {
            core.updateCalibration(tile, getExtendedFacing().getDirection(), preheatTicks, portalActive);
        }
        if (!ControllerRevision.isNew(mName) && (coarseTick || !lastPublishedVisible || portalActive != wasActive))
            publish(portalActive, coreCentre());
    }

    private void produce(IGregTechTileEntity tile, boolean coarseTick) {
        if (rate == null) {
            rate = SpacetimeProduction.rate(setting, availablePower);
            outputs = rate.outputs(setting);
        }
        if (rate.litres == 0 && SpacetimeProduction.valid(setting)) {
            stopWithState(5);
            return;
        }
        if (outputs.isEmpty()) {
            stopWithState(10);
            return;
        }
        var hatches = getExoticAndNormalEnergyHatchList();
        if (storedEnergy(hatches) < rate.cost) {
            stopWithState(5);
            return;
        }
        // Simulate the entire batch once, including shared ME capacity. Commit only after this tick is paid.
        var transaction = SpacetimeProduction.reserve(outputs, getOutputHatches());
        if (transaction == null) {
            stopWithState(9);
            return;
        }
        boolean starting = guiState != 8;
        if ((starting || coarseTick || !corePositionKnown) && !ensureCore()) {
            stopWithState(7);
            return;
        }
        TileSpacetimeSingularity core = ownedCore(coreX, coreY, coreZ);
        if (core == null) {
            stopWithState(7);
            return;
        }
        if (!ExoticEnergyInputHelper.drainEnergy(rate.cost, hatches)) {
            stopWithState(5);
            return;
        }
        transaction.commit();
        lastDraw = rate.cost;
        lastOutput = rate.litres;
        if (starting || coarseTick) core.updateCalibration(tile, getExtendedFacing().getDirection(), 0, true);
        guiState = 8;
        if (!tile.isActive()) tile.setActive(true);
    }

    public long setting() {
        return setting;
    }

    public long availablePower() {
        return availablePower;
    }

    /** Monotonic within this live controller. An open terminal cannot survive its replacement or unload. */
    public long revision() {
        return revision;
    }

    public void configure(long next) {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        if (tile == null || !tile.isServerSide() || !SpacetimeProduction.valid(next) || setting == next) return;
        if (SpacetimeProduction.producing(setting) != SpacetimeProduction.producing(next)) {
            deactivate();
            // An unloaded core retains its previous mode's visual even across a world save.
            replaceCore = corePositionKnown;
        }
        setting = next;
        revision++;
        rate = null;
        if (SpacetimeProduction.producing(next)) guiState = 0;
        tile.markDirty();
    }

    private void stopWithState(int state) {
        if (!corePositionKnown && preheatTicks == 0 && !portalActive && !lastPublishedVisible) {
            IGregTechTileEntity tile = getBaseMetaTileEntity();
            if (tile != null && tile.isServerSide() && tile.isActive()) tile.setActive(false);
            guiState = state;
            return;
        }
        deactivate();
        guiState = state;
    }

    /** Contact is an authorization boundary: validate the complete structure before any dimension transfer. */
    public boolean validatePortalForTravel() {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        if (tile == null || !tile.isServerSide()) return false;
        if (!isPortalActive()) return false;
        checkStructure(true, tile);
        if (GtsrStructureRecovery.isRecovering(this)) return false;
        checkMaintenance();
        if (!portalActive || preheatTicks < 600
            || !mMachine
            || !legalFacing()
            || !chunksLoaded()
            || !tile.isAllowedToWork()
            || getRepairStatus() != getIdealStatus()
            || !ownsSingularityAtCurrentCentre()
            || getStoredEnergyForGui() < 15360) {
            deactivate();
            return false;
        }
        return true;
    }

    private void publish(boolean active, Vec3 centre) {
        SpacetimeEffects.portalState(
            getBaseMetaTileEntity(),
            active,
            centre.xCoord,
            centre.yCoord,
            centre.zCoord,
            getExtendedFacing().getDirection(),
            preheatTicks);
        lastPublishedVisible = active || preheatTicks > 0;
        lastPublishedCentre = centre;
    }

    private void deactivate() {
        deactivate(true);
    }

    private void deactivate(boolean removeCoreBlock) {
        if (removeCoreBlock) {
            retireCore();
        } else {
            shutdownCoreForUnload();
        }
        preheatTicks = 0;
        portalActive = false;
        guiState = 0;
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        if (tile != null && tile.isServerSide()) {
            if (tile.isActive()) tile.setActive(false);
            if (lastPublishedVisible) publish(false, lastPublishedCentre);
        }
    }

    @Override
    public void stopMachine(ShutDownReason reason) {
        if (GtsrStructureRecovery.isRecovering(this) && reason == ShutDownReasonRegistry.STRUCTURE_INCOMPLETE) return;
        deactivate();
        super.stopMachine(reason);
    }

    @Override
    public void onUnload() {
        // GTProxy.onWorldUnload iterates World.loadedTileEntityList directly with processingLoadedTiles == false;
        // removing the core block here mutates that list and triggers ConcurrentModificationException.
        deactivate(false);
        super.onUnload();
    }

    @Override
    public void onRemoval() {
        deactivate();
        super.onRemoval();
    }

    @Override
    public void onTickFail(IGregTechTileEntity tile, long tick) {
        deactivate();
        super.onTickFail(tile, tick);
    }

    private boolean addUtilityHatch(IGregTechTileEntity tile, int casingIndex) {
        return addEnergyInputToMachineList(tile, casingIndex) || addExoticEnergyInputToMachineList(tile, casingIndex)
            || addMaintenanceToMachineList(tile, casingIndex)
            || addInputBusToMachineList(tile, casingIndex)
            || addOutputBusToMachineList(tile, casingIndex)
            || addInputHatchToMachineList(tile, casingIndex)
            || addOutputHatchToMachineList(tile, casingIndex);
    }

    /** Candidate matching mirrors the standard adders, including ME/dual inputs and steam-bus exclusions. */
    private enum UtilityHatchElement implements IHatchElement<MTESpacetimeCalibration> {

        Energy(HatchElement.Energy),
        Maintenance(HatchElement.Maintenance),
        InputBus(HatchElement.InputBus),
        OutputBus(HatchElement.OutputBus),
        InputHatch(HatchElement.InputHatch),
        OutputHatch(HatchElement.OutputHatch);

        private final HatchElement nativeHint;

        UtilityHatchElement(HatchElement nativeHint) {
            this.nativeHint = nativeHint;
        }

        @Override
        public IGTHatchAdder<MTESpacetimeCalibration> adder() {
            return MTESpacetimeCalibration::addUtilityHatch;
        }

        @Override
        public List<Class<? extends IMetaTileEntity>> mteClasses() {
            return switch (this) {
                case Energy -> {
                    List<Class<? extends IMetaTileEntity>> classes = new ArrayList<>();
                    classes.add(MTEHatchEnergy.class);
                    classes.addAll(ExoticEnergyInputHelper.getAllClasses());
                    yield classes;
                }
                case Maintenance -> java.util.Arrays.asList(MTEHatchMaintenance.class);
                case InputBus -> java.util.Arrays.asList(MTEHatchInputBus.class, IDualInputHatch.class);
                case OutputBus -> java.util.Arrays.asList(MTEHatchOutputBus.class);
                case InputHatch -> java.util.Arrays.asList(MTEHatchInput.class);
                case OutputHatch -> java.util.Arrays.asList(MTEHatchOutput.class);
            };
        }

        @Override
        public boolean matchesHatch(IMetaTileEntity mte) {
            if (mte instanceof MTEHatch energy
                && (energy instanceof MTEHatchEnergy || ExoticEnergyInputHelper.isExoticEnergyInput(mte)))
                return this == Energy && energy.maxEUInput() >= SpacetimeProduction.LUV;
            if (mte instanceof MTEHatchMaintenance) return this == Maintenance;
            if (mte instanceof MTEHatchSteamBusInput || mte instanceof MTEHatchSteamBusOutput) return false;
            if (mte instanceof IDualInputHatch || mte instanceof MTEHatchInputBus) return this == InputBus;
            if (mte instanceof MTEHatchOutputBus) return this == OutputBus;
            if (mte instanceof MTEHatchInput) return this == InputHatch;
            return this == OutputHatch && mte instanceof MTEHatchOutput;
        }

        @Override
        public long count(MTESpacetimeCalibration machine) {
            return switch (this) {
                case Energy -> machine.mEnergyHatches.size() + machine.mExoticEnergyHatches.size();
                case Maintenance -> machine.mMaintenanceHatches.size();
                case InputBus -> machine.mInputBusses.size() + machine.mDualInputHatches.size();
                case OutputBus -> machine.mOutputBusses.size();
                case InputHatch -> machine.mInputHatches.size();
                case OutputHatch -> machine.mOutputHatches.size();
            };
        }

        @Override
        public String getDescriptionLangKey() {
            return nativeHint.getDescriptionLangKey();
        }

        @Override
        public String getDisplayName() {
            return nativeHint.getDisplayName();
        }
    }

    private static IStructureElement<MTESpacetimeCalibration> coreElement() {
        final IStructureElement<MTESpacetimeCalibration> air = isAir();
        return new IStructureElement<MTESpacetimeCalibration>() {

            @Override
            public boolean check(MTESpacetimeCalibration machine, World world, int x, int y, int z) {
                return world.isAirBlock(x, y, z) || machine.ownedCore(x, y, z) != null;
            }

            @Override
            public boolean spawnHint(MTESpacetimeCalibration machine, World world, int x, int y, int z,
                ItemStack trigger) {
                return air.spawnHint(machine, world, x, y, z, trigger);
            }

            @Override
            public boolean placeBlock(MTESpacetimeCalibration machine, World world, int x, int y, int z,
                ItemStack trigger) {
                // A construct request must never erase an existing singularity or foreign block.
                return check(machine, world, x, y, z);
            }
        };
    }

    private TileSpacetimeSingularity ownedCore(int x, int y, int z) {
        IGregTechTileEntity owner = getBaseMetaTileEntity();
        if (owner == null || !owner.getWorld()
            .blockExists(x, y, z)) return null;
        if (owner.getWorld()
            .getBlock(x, y, z) != BlocksGTSR.spacetimeSingularity) return null;
        TileEntity tile = owner.getWorld()
            .getTileEntity(x, y, z);
        return tile instanceof TileSpacetimeSingularity core && core.isManagedBy(owner) ? core : null;
    }

    private boolean ensureCore() {
        Vec3 centre = coreCentre();
        int x = (int) Math.floor(centre.xCoord), y = (int) Math.floor(centre.yCoord),
            z = (int) Math.floor(centre.zCoord);
        if (corePositionKnown && (replaceCore || coreX != x || coreY != y || coreZ != z)) {
            deactivate();
            if (corePositionKnown) return false;
        }
        World world = getBaseMetaTileEntity().getWorld();
        if (!world.blockExists(x, y, z)) return false;
        if (ownedCore(x, y, z) == null) {
            if (!world.isAirBlock(x, y, z) || !world.setBlock(x, y, z, BlocksGTSR.spacetimeSingularity, 0, 3))
                return false;
            TileEntity placed = world.getTileEntity(x, y, z);
            if (!(placed instanceof TileSpacetimeSingularity core)) return false;
            if (SpacetimeProduction.producing(setting)) core.setVisualPreset(SingularityPreset.STABLE_WELL);
            else if (ControllerRevision.isNew(mName)) core.setVisualPreset(SingularityPreset.CALIBRATOR_PHASE);
            core.updateCalibration(getBaseMetaTileEntity(), getExtendedFacing().getDirection(), 0, false);
            if (ownedCore(x, y, z) == null) return false;
        }
        boolean newlyTracked = !corePositionKnown;
        coreX = x;
        coreY = y;
        coreZ = z;
        corePositionKnown = true;
        if (newlyTracked) getBaseMetaTileEntity().markDirty();
        return true;
    }

    private void shutdownCoreForUnload() {
        if (!corePositionKnown) return;
        IGregTechTileEntity owner = getBaseMetaTileEntity();
        TileSpacetimeSingularity core = ownedCore(coreX, coreY, coreZ);
        if (core != null && owner.isServerSide()) {
            core.shutdown();
        }
    }

    private void retireCore() {
        if (!corePositionKnown) return;
        IGregTechTileEntity owner = getBaseMetaTileEntity();
        TileSpacetimeSingularity core = ownedCore(coreX, coreY, coreZ);
        if (core != null && owner.isServerSide()) {
            core.shutdown();
            owner.getWorld()
                .setBlockToAir(coreX, coreY, coreZ);
        }
        // Retain an unloaded coordinate so a later tick can safely retire it before moving the core.
        if (owner != null && owner.getWorld()
            .blockExists(coreX, coreY, coreZ)) {
            corePositionKnown = false;
            replaceCore = false;
            owner.markDirty();
        }
    }

    public boolean ownsSingularity(int x, int y, int z) {
        return corePositionKnown && coreX == x && coreY == y && coreZ == z && ownedCore(x, y, z) != null;
    }

    private boolean ownsSingularityAtCurrentCentre() {
        Vec3 centre = coreCentre();
        return ownsSingularity(
            (int) Math.floor(centre.xCoord),
            (int) Math.floor(centre.yCoord),
            (int) Math.floor(centre.zCoord));
    }

    public double coreLocalZ() {
        return ControllerRevision.isNew(mName) ? 1.5 : 4.5;
    }

    private Vec3 coreCentre() {
        return localToWorld(23.5, 24.5, coreLocalZ());
    }

    public boolean isPortalActive() {
        return portalActive && !SpacetimeProduction.producing(setting);
    }

    @Override
    public void saveNBTData(NBTTagCompound nbt) {
        super.saveNBTData(nbt);
        SpacetimeProduction.save(nbt, setting);
        nbt.setInteger("SpacetimePreheatTicks", preheatTicks);
        nbt.setBoolean("SpacetimeCoreKnown", corePositionKnown);
        nbt.setBoolean("SpacetimeReplaceCore", replaceCore);
        nbt.setInteger("SpacetimeCoreX", coreX);
        nbt.setInteger("SpacetimeCoreY", coreY);
        nbt.setInteger("SpacetimeCoreZ", coreZ);
    }

    @Override
    public void loadNBTData(NBTTagCompound nbt) {
        super.loadNBTData(nbt);
        setting = SpacetimeProduction.load(nbt);
        revision++;
        rate = null;
        guiState = 0;
        corePositionKnown = nbt.getBoolean("SpacetimeCoreKnown");
        replaceCore = corePositionKnown && nbt.getBoolean("SpacetimeReplaceCore");
        coreX = nbt.getInteger("SpacetimeCoreX");
        coreY = nbt.getInteger("SpacetimeCoreY");
        coreZ = nbt.getInteger("SpacetimeCoreZ");
        preheatTicks = SpacetimeProduction.producing(setting) ? 0
            : Math.max(0, Math.min(600, nbt.getInteger("SpacetimePreheatTicks")));
        portalActive = false;
    }

    public int getStateForGui() {
        return guiState;
    }

    public int getPreheatTicksForGui() {
        return preheatTicks;
    }

    public int getCoreCountForGui() {
        return corePositionKnown && ownedCore(coreX, coreY, coreZ) != null ? 1 : 0;
    }

    public long getEnergyCostForGui() {
        return guiState == 1 || guiState == 2 || guiState == 8 ? lastDraw : 0;
    }

    /** Litres per fluid in the last successfully paid and committed tick. */
    public int getProductionForGui() {
        return guiState == 8 ? lastOutput : 0;
    }

    public long getInputVoltageForGui() {
        long voltage = 0;
        for (MTEHatch hatch : getExoticAndNormalEnergyHatchList()) voltage = Math.max(voltage, hatch.maxEUInput());
        return voltage;
    }

    public long getStoredEnergyForGui() {
        return storedEnergy(getExoticAndNormalEnergyHatchList());
    }

    private static long storedEnergy(List<MTEHatch> hatches) {
        long stored = 0;
        for (MTEHatch hatch : hatches) stored = GTUtility.addSafe(
            stored,
            hatch.getBaseMetaTileEntity()
                .getStoredEU());
        return stored;
    }

    public long getEnergyCapacityForGui() {
        long capacity = 0;
        for (MTEHatch hatch : getExoticAndNormalEnergyHatchList()) capacity = GTUtility.addSafe(
            capacity,
            hatch.getBaseMetaTileEntity()
                .getEUCapacity());
        return capacity;
    }

    @Override
    public boolean drainEnergyInput(long energy) {
        if (energy <= 0) return true;
        List<MTEHatch> hatches = getExoticAndNormalEnergyHatchList();
        // The GT helper drains each hatch in turn, even when the total is insufficient.
        return storedEnergy(hatches) >= energy && ExoticEnergyInputHelper.drainEnergy(energy, hatches);
    }

    @Override
    public void clearHatches() {
        super.clearHatches();
        mExoticEnergyHatches.clear();
    }

    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        return new MTESpacetimeCalibrationGui(this);
    }

    /** Approved model points map from tile centre through the same ExtendedFacing as checkPiece. */
    public Vec3 localToWorld(double x, double y, double z) {
        Vec3 delta = getExtendedFacing().getWorldOffset(Vec3.createVectorHelper(x - 23.5, 2.5 - y, 7.5 - z));
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        return Vec3.createVectorHelper(
            tile.getXCoord() + .5 + delta.xCoord,
            tile.getYCoord() + .5 + delta.yCoord,
            tile.getZCoord() + .5 + delta.zCoord);
    }

    public Vec3 worldToLocal(double x, double y, double z) {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        Vec3 abc = getExtendedFacing().getOffsetABC(
            Vec3.createVectorHelper(x - tile.getXCoord() - .5, y - tile.getYCoord() - .5, z - tile.getZCoord() - .5));
        return Vec3.createVectorHelper(23.5 + abc.xCoord, 2.5 - abc.yCoord, 7.5 - abc.zCoord);
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.SPACETIME_CALIBRATION)) {
            tt.beginStructureBlock(43, 46, 9, false)
                .addController(StatCollector.translateToLocal("gtsr.spacetime.controller"))
                .addCasingInfoMin(Casings.LuVMachineCasing.getLocalizedName(), MIN_CASINGS, false)
                .addEnergyHatch(StatCollector.translateToLocal("gtsr.spacetime.energy"), 1)
                .addMaintenanceHatch(StatCollector.translateToLocal("gtsr.spacetime.maintenance"), 1)
                .addStructureInfo(StatCollector.translateToLocal("gtsr.spacetime.materials"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.spacetime.optional_io"));
        }
        return tt.toolTipFinisher();
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity tile, ForgeDirection side, ForgeDirection facing, int color,
        boolean active, boolean redstone) {
        ITexture casing = Textures.BlockIcons.getCasingTextureForId(6);
        if (side != facing) return new ITexture[] { casing };
        return new ITexture[] { casing, TextureFactory.of(
            active ? Textures.BlockIcons.OVERLAY_FRONT_SCANNER_ACTIVE : Textures.BlockIcons.OVERLAY_FRONT_SCANNER) };
    }
}
