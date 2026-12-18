// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.position;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect.field;

import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.init.Items;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.critical.CriticalGeometry;
import com.miaokatze.gtsr.common.critical.CriticalLoomStructure;
import com.miaokatze.gtsr.common.critical.CriticalStructures;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;
import com.miaokatze.gtsr.common.machine.MTESteamSingularityEntangler;
import com.miaokatze.gtsr.common.machine.base.MTEHatchHighPressureSteamInput;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalInputME;
import com.miaokatze.gtsr.common.machine.orecenter.CenterAdmissionFault;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.main.GTSteamReborn;
import com.mojang.authlib.GameProfile;

import appeng.me.helpers.AENetworkProxy;
import appeng.me.helpers.IGridProxyable;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchDynamo;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;
import gregtech.common.tileentities.machines.outputme.MTEHatchOutputBusME;
import gregtech.common.tileentities.machines.outputme.MTEHatchOutputME;

/**
 * Two explicit runs separated by a complete JVM exit. PREPARED is deliberately BLOCKED, never PASS.
 * The journal is an observation of WorldEvent.Save, never an alternative machine persistence backend.
 * All reloads below come from the same real world; no loadNBTData, manual tile ticks or forced formation.
 */
public final class TestLabRecoveryRestart implements TestLabTask {

    static final String PREFIX = "recovery.";
    private static final String JVM = UUID.randomUUID()
        .toString();
    private static final Set<TestLabRecoveryRestart> SAVE_OBSERVERS = new LinkedHashSet<>();
    private final String key;
    private final boolean resume;
    private final boolean cleanupOnly;
    private final List<ForgeChunkManager.Ticket> tickets = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private TestLabTask fixture;
    private WorldServer world;
    private NBTTagCompound journal, previous;
    private IGregTechTileEntity controller;
    private MTEMultiBlockBase machine;
    private final List<IGregTechTileEntity> ports = new ArrayList<>();
    private final Set<String> checkedPorts = new LinkedHashSet<>();
    private ChunkCoordIntPair deferredChunk;
    private final int deferredTicks;
    private int unknownTicks;
    private boolean deferredReleased;
    private boolean loadBoundaryOnly;
    private boolean resumeProbeRegistered, unexpectedLoadLogged;
    private File file;
    private int originX, originZ, loadCursor, phase, since, frozenTicks;
    private boolean previousRecovering, prepared, cleaning;
    private long resumedEnergy;
    private long loadedNativeTimer;
    private long preparedSinkFluid, preparedSinkEu;
    private TestLabCenterMeNetwork longNetwork;
    private MTEHatchOutputBusME longItemOutput;
    private MTEHatchOutputME longFluidOutput;
    private int longDeliveredAt = -1;
    private final Map<String, Long> longExpectedItems = new LinkedHashMap<>(),
        longExpectedFluids = new LinkedHashMap<>();
    private Map<String, Long> longDebits;
    private Map<String, Long> longInputFluids;
    private int faultObservedTicks;
    private boolean faultUnlockVerified;

    private TestLabRecoveryRestart(String key, boolean resume) {
        this(key, resume, false);
    }

    private TestLabRecoveryRestart(String key, boolean resume, boolean cleanupOnly) {
        this.key = key;
        // The ordinary controller must outlive GT's 100-tick initial check with a real chunk absent.
        this.deferredTicks = "entangler".equals(key) ? 160 : 60;
        this.resume = resume;
        this.cleanupOnly = cleanupOnly;
    }

    static List<TestLabTask> cases(String... keys) {
        List<TestLabTask> result = new ArrayList<>();
        for (String key : keys) {
            result.add(new TestLabRecoveryRestart(key, false));
            result.add(new TestLabRecoveryRestart(key, true));
            result.add(new TestLabRecoveryRestart(key, false, true));
        }
        return result;
    }

    static TestLabRecoveryRestart select(String id) {
        for (TestLabTask task : TestLabCatalog.tasks()) {
            if (task instanceof TestLabRecoveryRestart restart && restart.id()
                .equals(id)) return restart;
        }
        throw new IllegalArgumentException("Unknown explicit JVM recovery case: " + id);
    }

    public String id() {
        return PREFIX + (cleanupOnly ? "cleanup." : resume ? "resume." : "prepare.") + key;
    }

    public String displayName() {
        return "Actual JVM stop/start recovery: " + key
            + (cleanupOnly ? " explicit cleanup only" : resume ? " resume" : " prepare (NOT PASS)");
    }

    public int timeoutTicks() {
        return key.startsWith("critical") ? 36000 : 16000;
    }

    public boolean requiresFixtureChunks() {
        return false;
    }

    public void start(WorldServer world, int ignoredX, int y, int ignoredZ) throws Exception {
        require(world.provider instanceof TestLabWorldProvider, "Owned lab world required");
        this.world = world;
        originX = TestLabRuntime.originX(PREFIX + "prepare." + key);
        originZ = TestLabRuntime.originZ(PREFIX + "prepare." + key);
        file = new File(
            world.getSaveHandler()
                .getWorldDirectory(),
            "gtsr-testlab/recovery-" + key + ".dat");
        if (cleanupOnly) {
            require(file.isFile(), "No owned recovery journal to clean");
            try (FileInputStream in = new FileInputStream(file)) {
                journal = CompressedStreamTools.readCompressed(in);
            }
            require(
                journal.getInteger("schema") == 1 && key.equals(journal.getString("case")),
                "Cleanup journal identity mismatch");
            if (journal.hasKey("originX") && journal.hasKey("originZ")) {
                originX = journal.getInteger("originX");
                originZ = journal.getInteger("originZ");
            }
            for (TestLabRecoveryRestart observer : new ArrayList<>(SAVE_OBSERVERS)) if (observer.file.equals(file)) {
                MinecraftForge.EVENT_BUS.unregister(observer);
                FMLCommonHandler.instance()
                    .bus()
                    .unregister(observer);
                observer.prepared = false;
                observer.disposeLongNetwork();
                for (ForgeChunkManager.Ticket ticket : observer.tickets) TestLabRuntime.releaseOwnedTicket(ticket);
                observer.tickets.clear();
                SAVE_OBSERVERS.remove(observer);
            }
            evidence.put("recoveryVerified", false);
            evidence.put("journal", file.getAbsolutePath());
            resetOwnedFixture();
            cleaning = true;
            return;
        }
        if (resume) {
            require(file.isFile(), "No prepared disk journal; run prepare and fully stop the server first");
            try (FileInputStream in = new FileInputStream(file)) {
                journal = CompressedStreamTools.readCompressed(in);
            }
            require(
                journal.getInteger("schema") == 1 && key.equals(journal.getString("case")),
                "Journal identity mismatch");
            require(!JVM.equals(journal.getString("jvm")), "A new JVM is mandatory; hot reload is not a restart");
            require(
                "SAVED".equals(journal.getString("stage")),
                "No actual world-save observation; PREPARED alone cannot resume");
            require(
                originX == journal.getInteger("originX") && originZ == journal.getInteger("originZ"),
                "Station layout/catalog changed");
            // Acquire the controller first, before it can receive a natural tile tick in this JVM.
            NBTTagCompound pos = journal.getCompoundTag("controller");
            require(
                journal.hasKey("deferredBlock", 10),
                "Prepared journal has no real delayed structure-block witness");
            NBTTagCompound deferred = journal.getCompoundTag("deferredBlock");
            deferredChunk = new ChunkCoordIntPair(deferred.getInteger("x") >> 4, deferred.getInteger("z") >> 4);
            require(
                deferredChunk.chunkXPos != pos.getInteger("x") >> 4
                    || deferredChunk.chunkZPos != pos.getInteger("z") >> 4,
                "Delayed chunk contains the controller");
            loadBoundaryOnly = "heavy".equals(key) && journal.getBoolean("loadBoundaryOnly");
            if (loadBoundaryOnly) {
                NBTTagList chunks = journal.getTagList("nativeGeometryChunks", 10);
                require(
                    chunks.tagCount() > 0 && chunks.tagCount() <= 16,
                    "Small native geometry chunk list missing or unexpectedly large");
                // Same server-thread boundary: real disk reads, no manual world or tile tick.
                for (int i = 0; i < chunks.tagCount(); i++) {
                    NBTTagCompound chunk = chunks.getCompoundTagAt(i);
                    retain(chunk.getInteger("x"), chunk.getInteger("z"));
                }
                loadCursor = 169;
                deferredReleased = true;
                evidence.put("recoveryProofMode", "NATIVE_LOAD_BOUNDARY");
                evidence.put("realStructureChunkWithheldTicks", 0);
            } else {
                require(
                    ForgeChunkManager.getPersistentChunksFor(world)
                        .get(deferredChunk)
                        .isEmpty(),
                    "Delayed structure chunk is already held by an external ticket; do not disturb its owner");
                requireDeferredUnloaded();
                evidence.put("recoveryProofMode", "DEFERRED_NATIVE_CHUNK");
                // Register before acquiring even the controller chunk: a provider or another native
                // tile may load our still-withheld body chunk during that first acquisition/tick.
                MinecraftForge.EVENT_BUS.register(this);
                resumeProbeRegistered = true;
            }
            retain(pos.getInteger("x") >> 4, pos.getInteger("z") >> 4);
            if (!loadBoundaryOnly) requireDeferredUnloaded();
            controller = tile(pos);
            machine = (MTEMultiBlockBase) controller.getMetaTileEntity();
            recordEnhancedRuntimeMethods();
            require(controller.getMetaTileID() == pos.getInteger("metaId"), "New world tile has a different MTE id");
            require(
                controller.isAllowedToWork() == journal.getBoolean("allowed"),
                "World restore changed the GT work switch");
            require(
                selectedState(machine).equals(journal.getCompoundTag("state")),
                "Actual new GT tile lost saved progress/heat/pending outputs");
            readSavedPorts(loadBoundaryOnly);
            if (journal.hasKey("centerMeCell", 10)) {
                NBTTagCompound drive = journal.getCompoundTag("centerMeCell");
                retain(drive.getInteger("x") >> 4, drive.getInteger("z") >> 4);
                verifyCenterMeCell(drive);
                evidence.put("nativeMeCellReadFromWorld", true);
            }
            if ("center_long".equals(key)) {
                verifyLongCells(journal.getTagList("longMeCells", 10), true);
                NBTTagCompound witness = journal.getCompoundTag("longFixture");
                require(
                    ((MTEHatchOutputBusME) tile(witness.getCompoundTag("output")).getMetaTileEntity()).getProvider()
                        .getCachedAmount() == journal.getLong("longItemCached"),
                    "Saved native long item provider cache changed at world read");
                require(
                    ((MTEHatchOutputME) tile(witness.getCompoundTag("fluidOutput")).getMetaTileEntity()).getProvider()
                        .getCachedAmount() == journal.getLong("longFluidCached"),
                    "Saved native long fluid provider cache changed at world read");
                evidence.put("largePaidPendingReadFromWorld", true);
                evidence.put("largeNativeMeCellsReadFromWorld", true);
            }
            if ("center_fault".equals(key)) {
                NBTTagCompound faultTag = selectedState(machine).getCompoundTag("CenterAdmissionFault");
                CenterAdmissionFault restoredFault = CenterAdmissionFault.fromNBT(faultTag);
                require(
                    restoredFault != null && restoredFault.status == CenterAdmissionFault.FaultStatus.QUARANTINED_ACTIVE
                        && restoredFault.faultId.toString()
                            .equals(journal.getString("faultId")),
                    "New world tile lost or mutated quarantined CenterAdmissionFault UUID");
                evidence.put("faultId", restoredFault.faultId.toString());
            }
            if (!loadBoundaryOnly) requireDeferredUnloaded();
            evidence.put("differentJvm", true);
            evidence.put("newTileReadFromWorld", true);
            evidence.put("actualSavedPortStocksReadBack", true);
            evidence.put(
                "savedState",
                journal.getCompoundTag("state")
                    .toString());
            if ("entangler".equals(key)) {
                require(
                    controller.getMetaTileID() == MetaTileEntityID.STEAM_SINGULARITY_ENTANGLER_NEW.ID,
                    "Expected the current entangler");
                require(ports.size() == 2 && entanglerOutput() == 0, "Expected steam input and empty output bus");
                evidence.put("entanglerMeta", controller.getMetaTileID());
            }
            previous = selectedState(machine);
            loadedNativeTimer = controller.getTimer();
            previousRecovering = GtsrStructureRecovery.isRecovering(machine);
            if (loadBoundaryOnly) {
                require(
                    GtsrStructureRecovery.state(machine) == null && machine.getmStartUpCheck() >= 0,
                    "Heavy turbine must reload on its own guard and GT startup clock");
            } else {
                require(previousRecovering, "No deferred structure check on newly read controller");
            }
            if (key.startsWith("critical")) {
                evidence.put("criticalLoadedNativeMirror", nativeMirror(previous).toString());
                evidence.put("criticalLoadedActive", controller.isActive());
                evidence.put("criticalLoadedNativeTimer", loadedNativeTimer);
            }
            if (loadBoundaryOnly) {
                evidence.put("nativeLoadBoundaryVerified", true);
                evidence.put(
                    "savedRotorEfficiency",
                    journal.getCompoundTag("state")
                        .getInteger("turbineEfficiency"));
                evidence.put("nativeInitialStartup", machine.getmStartUpCheck());
            }
            checkLegacyTickets();
        } else {
            require(
                !file.exists(),
                "Existing recovery journal retained; resume/inspect it before preparing another fixture");
            require(
                !key.startsWith("center") || MTEMineralIntegrationCenter.REGISTRATION_ENABLED,
                "Center registration disabled");
            journal = new NBTTagCompound();
            journal.setInteger("schema", 1);
            journal.setInteger("dimension", world.provider.dimensionId);
            journal.setString("case", key);
            journal.setString("jvm", JVM);
            journal.setString("stage", "BUILDING");
            journal.setInteger("originX", originX);
            journal.setInteger("originZ", originZ);
            writeJournal();
        }
        evidence.put("journal", file.getAbsolutePath());
        evidence.put("stationOrigin", originX + ",65," + originZ);
        evidence.put(
            "scope",
            "center paid batch; center_long native >int item/fluid paid pending and exact finite ME receipt; "
                + "heavy/mega native efficiency; critical turbine paid journal; entangler heat and cycle with withheld chunk");
    }

    public TestLabReport.Result tick(WorldServer world, int tick) throws Exception {
        if (cleaning) {
            if (!TestLabFixtures.tickReset(world)) return null;
            journal.setString("stage", "CLEANED");
            writeJournal();
            Files.move(
                file.toPath(),
                new File(file.getParentFile(), "recovery-" + key + "-completed-" + journal.getString("jvm") + ".dat")
                    .toPath());
            evidence.put("ownedFixtureCleanup", true);
            evidence.put("recoveryFrozenTicks", frozenTicks);
            return new TestLabReport.Result(
                TestLabReport.Status.PASS,
                cleanupOnly ? "Explicit owned fixture cleanup only; recovery NOT_RUN"
                    : "Real JVM world recovery, native recheck, output, bad-block rejection and cleanup",
                evidence);
        }
        if (resume && machine != null && phase == 0) observeFreeze();
        if (resume && phase == 0 && !deferredReleased) {
            if (tick <= deferredTicks) {
                requireDeferredUnloaded();
                require(
                    GtsrStructureRecovery.isRecovering(machine) && !machine.mMachine,
                    "Native recovery ended or formed while a real required structure chunk was still unloaded");
                return null;
            }
            if ("entangler".equals(key)) {
                requireDeferredUnloaded();
                require(
                    unknownTicks > 0 && !unexpectedLoadLogged && controller.getTimer() - loadedNativeTimer > 100,
                    "No withheld-chunk verdict after the ordinary startup check");
                evidence.put("unknownStructureTicks", unknownTicks);
                evidence.put("controllerTicksBeforeRelease", controller.getTimer() - loadedNativeTimer);
                evidence.put("frozenHeat", previous.getDouble("mHeat"));
                evidence.put("frozenProgress", previous.getInteger("mProgresstime"));
                evidence.put("frozenPortStocks", true);
            }
            // Bring back actual saved blocks through the native provider. This does not write a production field.
            deferredReleased = true;
            retain(deferredChunk.chunkXPos, deferredChunk.chunkZPos);
            readSavedPorts(true);
            NBTTagCompound witness = journal.getCompoundTag("deferredBlock");
            int wx = witness.getInteger("x"), wy = witness.getInteger("y"), wz = witness.getInteger("z");
            require(
                witness.getString("block")
                    .equals(net.minecraft.block.Block.blockRegistry.getNameForObject(world.getBlock(wx, wy, wz)))
                    && world.getBlockMetadata(wx, wy, wz) == witness.getInteger("metadata"),
                "Delayed saved structure block changed on disk");
            evidence.put("realStructureChunkWithheldTicks", deferredTicks);
            evidence.put("delayedStructureBlock", witness.toString());
            evidence.put("externalTicketDidNotPreloadDelayedChunk", true);
        }
        int width = "center_long".equals(key) ? 18 : 13;
        if (loadCursor < width * width) {
            for (int n = 0; n < 8 && loadCursor < width * width; n++, loadCursor++)
                retain((originX >> 4) + loadCursor % width, (originZ >> 4) + loadCursor / width);
            return null;
        }
        if (!resume) return prepare(tick);
        if (phase == 0) {
            NBTTagList savedPorts = journal.getTagList("ports", 10);
            if (ports.isEmpty())
                for (int i = 0; i < savedPorts.tagCount(); i++) ports.add(tile(savedPorts.getCompoundTagAt(i)));
            if (loadBoundaryOnly && !machine.mMachine && machine.getmStartUpCheck() > 0) return null;
            if (GtsrStructureRecovery.isRecovering(machine)) return null;
            require(
                loadBoundaryOnly || frozenTicks >= deferredTicks,
                "Recovery window shorter than the required natural world ticks");
            require(machine.mMachine, "Native structure recheck rejected intact saved fixture");
            if (loadBoundaryOnly) {
                int currentEfficiency = selectedState(machine).getInteger("turbineEfficiency");
                require(
                    currentEfficiency >= journal.getCompoundTag("state")
                        .getInteger("turbineEfficiency"),
                    "First natural formation lost the saved rotor efficiency");
                evidence.put("firstNativeRecheckRotorEfficiency", currentEfficiency);
            }
            evidence.put("nativeStructureRevalidated", true);
            checkLegacyTickets();
            if ("center_long".equals(key)) {
                beginLongResume();
            } else if ("center".equals(key) || "center_fault".equals(key)) {
                IGregTechTileEntity output = tile(journal.getCompoundTag("output"));
                for (int i = 0; i < output.getSizeInventory(); i++) output.setInventorySlotContents(i, null);
                if (journal.hasKey("centerSteamSupply", 10)) {
                    IGregTechTileEntity steamPort = tile(journal.getCompoundTag("centerSteamPort"));
                    MTEHatchHighPressureSteamInput hatch = (MTEHatchHighPressureSteamInput) steamPort
                        .getMetaTileEntity();
                    FluidStack supply = FluidStack.loadFluidStackFromNBT(journal.getCompoundTag("centerSteamSupply"));
                    require(
                        hatch.getFluid() == null && supply != null
                            && hatch.fill(ForgeDirection.UNKNOWN, supply, true) == supply.amount,
                        "Could not return the test-owned future steam after recovery");
                    evidence.put("withheldFutureSteamReturned", supply.amount);
                }
                // Only the real buses/tanks are replenished. Saved controller state is never loaded by this probe.
                for (IGregTechTileEntity port : ports) if (port.getMetaTileEntity() instanceof MTEHatchInput) {
                    if (journal.hasKey("centerSteamPort", 10)
                        && position(port).equals(journal.getCompoundTag("centerSteamPort"))) continue;
                    FluidStack fluid = ((MTEHatchInput) port.getMetaTileEntity()).getFluid();
                    if (fluid != null) TestLabSupply.add(world, port, fluid);
                }
            } else if ("entangler".equals(key)) {
                for (IGregTechTileEntity port : ports) if (port.getMetaTileEntity() instanceof MTEHatchInput)
                    TestLabSupply.add(world, port, FluidRegistry.getFluidStack("supercriticalsteam", 1));
            } else if (!key.startsWith("critical")) {
                for (IGregTechTileEntity port : ports) if (port.getMetaTileEntity() instanceof MTEHatchInput) {
                    FluidStack fluid = ((MTEHatchInput) port.getMetaTileEntity()).getFluid();
                    if (fluid != null) TestLabSupply.add(world, port, fluid);
                }
            }
            for (IGregTechTileEntity port : ports) if (port.getMetaTileEntity() instanceof MTEHatchDynamo)
                if (port.getStoredEU() > 0) port.decreaseStoredEnergyUnits(port.getStoredEU(), false);
            resumedEnergy = dynamoEnergy();
            phase = 1;
            since = tick;
            return null;
        }
        if (phase == 1) {
            require(controller.isAllowedToWork(), "Native recovery switched the intact fixture off");
            boolean delivered;
            if ("center_long".equals(key)) {
                delivered = observeLongDelivery(tick);
            } else if ("center_fault".equals(key)) {
                delivered = observeCenterFaultQuarantine();
            } else if ("center".equals(key)) {
                MTEMineralIntegrationCenter center = (MTEMineralIntegrationCenter) machine;
                require(center.batchSequence() == journal.getLong("sequence"), "Paid batch was restarted/duplicated");
                IGregTechTileEntity output = tile(journal.getCompoundTag("output"));
                net.minecraft.item.ItemStack product = net.minecraft.item.ItemStack
                    .loadItemStackFromNBT(journal.getCompoundTag("product"));
                int count = 0;
                for (int i = 0; i < output.getSizeInventory(); i++) {
                    net.minecraft.item.ItemStack stack = output.getStackInSlot(i);
                    if (stack != null && stack.isItemEqual(product)) count += stack.stackSize;
                }
                require(count == 0 || count == journal.getInteger("expected"), "Partial/duplicate paid output");
                delivered = count == journal.getInteger("expected");
                evidence.put("actualPaidOutput", count);
            } else if (machine instanceof MTECriticalMachine) {
                var state = ((MTECriticalMachine) machine).getCriticalState();
                delivered = state.getBatchId()
                    .isEmpty()
                    && !state.runtimeSnapshot()
                        .energy()
                        .getBoolean("funded");
                if (delivered) {
                    MTEHatchOutput output = (MTEHatchOutput) tile(journal.getCompoundTag("output")).getMetaTileEntity();
                    require(
                        output.getFluidAmount() == journal.getLong("expectedFluid"),
                        "Paid critical fluid output mismatch");
                    evidence.put("actualPaidFluidOutput", output.getFluidAmount());
                }
                checkLegacyTickets();
            } else if ("entangler".equals(key)) {
                int products = entanglerOutput();
                require(products <= 1, "Duplicate singularity output immediately after recovery");
                delivered = products == 1;
                evidence.put("entanglerOutput", products);
            } else delivered = dynamoEnergy() > resumedEnergy;
            if (!delivered) {
                require(tick - since < 1800, "Saved paid batch/real dynamo did not resume");
                return null;
            }
            if (journal.hasKey("centerMeCell", 10)) {
                verifyCenterMeCell(journal.getCompoundTag("centerMeCell"));
                evidence.put("noRepeatNativeMeDebit", true);
            }
            evidence.put("realOutputAfterRecovery", true);
            // Break an actual required world block only after the intact recovery has delivered.
            NBTTagCompound broken = machine instanceof MTECriticalMachine ? requiredLoomDamageBlock()
                : journal.getCompoundTag("entangler".equals(key) ? "deferredBlock" : "output");
            evidence.put("actualBrokenWorldBlock", broken.toString());
            // GT nulls the MTE base during removal. Retire the native AE nodes while getLocation is still valid.
            disposeLongNetwork();
            require(
                world.setBlockToAir(broken.getInteger("x"), broken.getInteger("y"), broken.getInteger("z")),
                "Required world block removal failed");
            phase = 2;
            since = tick;
            return null;
        }
        if (phase == 2) {
            // Wait for GT's natural native structure lifecycle, never invoke checkStructure/updateEntity here.
            if (machine.mMachine || GtsrStructureRecovery.isRecovering(machine)) {
                require(tick - since < 4000, "Real missing required world block was never rejected");
                return null;
            }
            evidence.put("actualBrokenWorldBlockRejected", true);
            TestLabSupply.clear(world);
            resetOwnedFixture();
            cleaning = true;
        }
        return null;
    }

    private TestLabReport.Result prepare(int tick) throws Exception {
        if (fixture == null) {
            fixture = switch (key) {
                case "center", "center_fault" -> new TestLabIntegrationCenterMachine(true);
                case "center_long" -> new TestLabCenterLongOutput(true);
                case "heavy" -> TestLabMachineTask.turbineReload(MetaTileEntityID.HEAVY_STEAM_TURBINE);
                case "entangler" -> new TestLabMachineTask(MetaTileEntityID.STEAM_SINGULARITY_ENTANGLER_NEW, 1);
                case "mega" -> new TestLabMachineTask(MetaTileEntityID.MEGA_STEAM_TURBINE_ARRAY, 1);
                case "critical_turbine" -> new TestLabCriticalTask("turbine");
                default -> throw new IllegalStateException(key);
            };
            // Keep the ports at the front and the rear wall two chunks beyond both ports and controller.
            if ("entangler".equals(key)) fixture.start(world, originX + 8, 65, originZ + 12);
            else fixture.start(world, originX, 65, originZ);
        }
        // Observe existing test fixture fields only. Production state is read through its native APIs/NBT.
        controller = fixture instanceof TestLabCenterLongOutput longFixture ? longFixture.restartController()
            : (IGregTechTileEntity) field(fixture, key.startsWith("critical") ? "tile" : "controller");
        if (controller != null) machine = (MTEMultiBlockBase) controller.getMetaTileEntity();
        boolean ready = false;
        if (fixture instanceof TestLabCenterLongOutput longFixture) {
            ready = longFixture.prepareRestartCheckpoint(tick);
        } else if (machine instanceof MTEMineralIntegrationCenter) {
            MTEMineralIntegrationCenter center = (MTEMineralIntegrationCenter) machine;
            ready = ((TestLabIntegrationCenterMachine) fixture).prepareRestartCheckpoint(tick);
            if (ready) {
                evidence.put("centerCheckpoint", ((TestLabIntegrationCenterMachine) fixture).checkpointDebug());
                evidence.put("centerCheckpointElapsed", center.batchProgress());
                evidence.put("centerCheckpointDuration", center.maxProgresstime());
                evidence.put("centerCheckpointStillProcessing", center.batchProgress() < center.maxProgresstime());
            }
        } else if (machine instanceof MTECriticalMachine) {
            var state = ((MTECriticalMachine) machine).getCriticalState();
            ready = "RUN".equals(String.valueOf(field(fixture, "phase"))) && state.getBatchProgress() >= 8
                && state.runtimeSnapshot()
                    .energy()
                    .getBoolean("funded");
        } else if (machine instanceof MTESteamSingularityEntangler entangler) {
            ready = controller.isActive() && entangler.mHeat >= 0.25 && machine.mProgresstime > 0;
        } else if (machine != null)
            ready = ((Integer) field(fixture, "phase")) == 2 && machine.mEfficiency > 0 && dynamoFromFixture() > 0;
        if (!ready) {
            // Once the ordinary fixture has installed legitimate ports and inputs, allow only natural ticks.
            // Its longer business probe may deliberately cut fuel/reload chunks and is a separate scenario.
            if (fixture instanceof TestLabMachineTask && ((Integer) field(fixture, "phase")) == 2) return null;
            TestLabReport.Result result = fixture.tick(world, tick);
            require(
                result == null,
                "Fixture ended before restart checkpoint: " + (result == null ? "" : result.detail));
            return null;
        }
        journal.setTag("controller", position(controller));
        evidence.put(
            "actualController",
            Arrays.asList(controller.getXCoord(), controller.getYCoord(), controller.getZCoord()));
        if ("center".equals(key) || "center_fault".equals(key)) evidence.put("fixtureOriginYOffset", 2);
        journal.setInteger("controllerX", controller.getXCoord());
        journal.setInteger("controllerY", controller.getYCoord());
        journal.setInteger("controllerZ", controller.getZCoord());
        if (fixture instanceof TestLabCenterLongOutput longFixture) {
            NBTTagCompound witness = longFixture.restartWitness();
            journal.setTag("longFixture", witness);
            for (String name : new String[] { "product", "fluid", "expectedItems", "expectedFluids", "sequence" })
                journal.setTag(
                    name,
                    witness.getTag(name)
                        .copy());
            ports.addAll(longFixture.restartPorts());
            journal.setTag(
                "output",
                witness.getCompoundTag("output")
                    .copy());
            evidence.put("largeExpectedItems", witness.getLong("expectedItems"));
            evidence.put("largeExpectedFluids", witness.getLong("expectedFluids"));
        } else if ("center".equals(key) || "center_fault".equals(key)) {
            require(
                ((IGregTechTileEntity) field(fixture, "input")).getStackInSlot(0) == null,
                "Restart checkpoint was not paid through the actual input bus");
            journal.setTag("centerMeCell", ((TestLabIntegrationCenterMachine) fixture).restartMeCellWitness());
            evidence.put("centerPaidViaNativeMe", true);
            // Pause the already paid batch through a real empty hatch until the host completes the world save.
            MTEHatchHighPressureSteamInput steam = (MTEHatchHighPressureSteamInput) field(fixture, "steam");
            FluidStack futureSteam = steam.getFillableStack();
            require(futureSteam != null && futureSteam.amount > 0, "Missing test-owned future steam");
            IGregTechTileEntity steamPort = steam.getBaseMetaTileEntity();
            journal.setTag("centerSteamPort", position(steamPort));
            journal.setTag("centerSteamSupply", futureSteam.writeToNBT(new NBTTagCompound()));
            steam.setFillableStack(null);
            steamPort.markDirty();
            for (String name : new String[] { "input", "output", "ordinaryInput", "steam", "cooling" }) {
                Object entry = field(fixture, name);
                ports.add(
                    entry instanceof IGregTechTileEntity ? (IGregTechTileEntity) entry
                        : ((gregtech.api.interfaces.metatileentity.IMetaTileEntity) entry).getBaseMetaTileEntity());
            }
            journal.setTag("output", position((IGregTechTileEntity) field(fixture, "output")));
            NBTTagCompound product = new NBTTagCompound();
            ((net.minecraft.item.ItemStack) field(fixture, "product")).writeToNBT(product);
            journal.setTag("product", product);
            journal.setInteger("expected", (Integer) field(fixture, "expected"));
            journal.setLong("sequence", ((MTEMineralIntegrationCenter) machine).batchSequence());
            if ("center_fault".equals(key)) {
                CenterAdmissionFault fault = CenterAdmissionFault.createActive(
                    CenterAdmissionFault.FaultStage.WINDOW_CLOSE,
                    ((MTEMineralIntegrationCenter) machine).batchSequence(),
                    world.getTotalWorldTime(),
                    true,
                    Collections.singletonList(
                        new CenterAdmissionFault.FaultEntry("dual_me", "pattern_0", "rawOreCopper", 4L, 0L, 0L, false)),
                    "gtsr.orecenter.fault.window_close");
                TestLabReflect.findField(MTEMineralIntegrationCenter.class, "admissionFault")
                    .set(machine, fault);
                controller.markDirty();
                journal.setString("faultId", fault.faultId.toString());
                evidence.put("faultId", fault.faultId.toString());
            }
        } else if (key.startsWith("critical")) {
            MTEHatchInput input = (MTEHatchInput) field(fixture, "fluidInput");
            MTEHatchOutput output = (MTEHatchOutput) field(fixture, "fluidOutput");
            ports.add(input.getBaseMetaTileEntity());
            ports.add(output.getBaseMetaTileEntity());
            journal.setTag("output", position(output.getBaseMetaTileEntity()));
            journal.setLong("expectedFluid", (Long) field(fixture, "expectedFluid"));
        } else {
            ports.addAll(fixturePorts());
            for (IGregTechTileEntity port : ports)
                if (port.getMetaTileEntity() instanceof MTEHatchOutput) journal.setTag("output", position(port));
        }
        NBTTagList portList = new NBTTagList();
        for (IGregTechTileEntity port : ports) portList.appendTag(position(port));
        journal.setTag("ports", portList);
        if ("heavy".equals(key)) {
            NBTTagList chunks = new NBTTagList();
            Set<String> seenChunks = new LinkedHashSet<>();
            for (Object cell : (List<?>) field(field(fixture, "structure"), "cells")) {
                int cx = ((Integer) field(cell, "x")) >> 4, cz = ((Integer) field(cell, "z")) >> 4;
                if (!seenChunks.add(cx + "," + cz)) continue;
                NBTTagCompound chunk = new NBTTagCompound();
                chunk.setInteger("x", cx);
                chunk.setInteger("z", cz);
                chunks.appendTag(chunk);
            }
            journal.setTag("nativeGeometryChunks", chunks);
            journal.setBoolean("loadBoundaryOnly", true);
        }
        journal.setTag("deferredBlock", selectDeferredBlock());
        journal.setString("stage", "PREPARED");
        prepared = true;
        MinecraftForge.EVENT_BUS.register(this);
        FMLCommonHandler.instance()
            .bus()
            .register(this);
        SAVE_OBSERVERS.add(this);
        writeJournal();
        evidence.put("prepared", true);
        evidence.put("fullJvmStopRequired", true);
        evidence.put("externalFixtureTicketsRetainedUntilJvmShutdown", true);
        evidence.put("nextCase", PREFIX + "resume." + key);
        return new TestLabReport.Result(
            TestLabReport.Status.BLOCKED,
            "PREPARED_NOT_PASS: stop this JVM normally, then run the resume case on the same fixed world",
            evidence);
    }

    private void resetOwnedFixture() {
        if ("center_long".equals(key)) {
            disposeLongNetwork();
            TestLabFixtures.reset(world, originX, originZ, TestLabCenterLongOutput.FIXTURE_CHUNK_WIDTH * 16, true);
        } else TestLabFixtures.reset(world, originX, originZ);
    }

    private void disposeLongNetwork() {
        if (!"center_long".equals(key)) return;
        if (longNetwork != null) longNetwork.dispose();
        if (fixture instanceof TestLabCenterLongOutput longFixture && longFixture.restartNetwork() != null)
            longFixture.restartNetwork()
                .dispose();
        // Explicit cleanup may run in another JVM before the normal resume has reconstructed its graph.
        // Only positions authorized by this exact paid journal and the durable fixture journal are touched.
        NBTTagCompound witness = journal.getCompoundTag("longFixture");
        if (witness.hasNoTags()) return;
        List<NBTTagCompound> locations = new ArrayList<>();
        for (String role : new String[] { "input", "ingredients", "output", "fluidOutput" }) {
            NBTTagCompound pos = witness.getCompoundTag(role);
            NBTTagList savedPorts = journal.getTagList("ports", 10);
            boolean found = false;
            for (int i = 0; i < savedPorts.tagCount(); i++) {
                NBTTagCompound port = savedPorts.getCompoundTagAt(i);
                if (samePosition(port, pos)) {
                    locations.add(port);
                    found = true;
                    break;
                }
            }
            require(found, "Native ME disposal role is not an owned saved GT port: " + role);
        }
        for (String side : new String[] { "input", "output" }) {
            NBTTagCompound grid = witness.getCompoundTag("network")
                .getCompoundTag(side);
            locations.add(grid);
            NBTTagList drives = grid.getTagList("drives", 10);
            for (int i = 0; i < drives.tagCount(); i++) locations.add(drives.getCompoundTagAt(i));
        }
        TestLabFixtures.Journal owned = (TestLabFixtures.Journal) world.perWorldStorage
            .loadData(TestLabFixtures.Journal.class, "gtsr_testlab_fixtures");
        require(owned != null, "No durable ownership journal for native ME disposal");
        int disposed = 0;
        for (NBTTagCompound pos : locations) {
            int px = pos.getInteger("x"), py = pos.getInteger("y"), pz = pos.getInteger("z");
            long packed = ((long) px & 0x3ffffffL) << 38 | ((long) pz & 0x3ffffffL) << 12 | py;
            require(
                px >= originX && px < originX + 18 * 16
                    && pz >= originZ
                    && pz < originZ + 18 * 16
                    && owned.positions.contains(packed),
                "Native ME disposal escaped the owned fixture");
            retain(px >> 4, pz >> 4);
            TileEntity entity = world.getTileEntity(px, py, pz);
            // A prior explicit damage step or interrupted reset may already have removed this exact tile.
            if (entity == null) continue;
            if (pos.hasKey("metaId")) require(
                entity instanceof IGregTechTileEntity
                    && ((IGregTechTileEntity) entity).getMetaTileID() == pos.getInteger("metaId"),
                "Native ME disposal found a different GT port");
            require(entity instanceof IGridProxyable, "Owned native AE fixture tile has a different type");
            AENetworkProxy proxy = ((IGridProxyable) entity).getProxy();
            if (proxy == null) continue;
            proxy.invalidate();
            require(proxy.getNode() == null, "Owned native AE node survived explicit invalidation");
            disposed++;
        }
        evidence.put("ownedNativeMeNodesDisposedBeforeRemoval", true);
        evidence.put("ownedNativeMeDisposalTiles", disposed);
    }

    private static boolean samePosition(NBTTagCompound first, NBTTagCompound second) {
        return first.getInteger("x") == second.getInteger("x") && first.getInteger("y") == second.getInteger("y")
            && first.getInteger("z") == second.getInteger("z");
    }

    /** A real external sink on owned test hatches keeps warm turbines running until the host's normal stop. */
    @SubscribeEvent
    public void preparedTick(TickEvent.ServerTickEvent event) {
        if (!prepared || event.phase != TickEvent.Phase.END || !("heavy".equals(key) || "mega".equals(key))) return;
        for (IGregTechTileEntity port : ports) {
            if (port.getMetaTileEntity() instanceof MTEHatchOutput) {
                FluidStack drained = ((MTEHatchOutput) port.getMetaTileEntity())
                    .drain(ForgeDirection.UNKNOWN, Integer.MAX_VALUE, true);
                if (drained != null) preparedSinkFluid += drained.amount;
            }
            if (port.getMetaTileEntity() instanceof MTEHatchDynamo) {
                long before = port.getStoredEU();
                if (before > 0) port.decreaseStoredEnergyUnits(before, false);
                preparedSinkEu += Math.max(0, before - port.getStoredEU());
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onSave(WorldEvent.Save event) {
        if (!prepared || event.world != world) return;
        try {
            if (key.startsWith("critical")) {
                // Inject at save time: the live 20-tick retirement sweep must not turn this into a fake
                // restart test before Forge serializes forcedchunks.dat. The driver checks that disk file.
                for (ForgeChunkManager.Ticket old : new LinkedHashSet<>(
                    ForgeChunkManager.getPersistentChunksFor(world)
                        .values())) {
                    NBTTagCompound tag = old.getModData();
                    if (GTSteamReborn.MODID.equals(old.getModId()) && !old.isPlayerTicket()
                        && "CriticalLoom".equals(tag.getString("OwnerType"))
                        && tag.getInteger("OwnerX") == controller.getXCoord()
                        && tag.getInteger("OwnerY") == controller.getYCoord()
                        && tag.getInteger("OwnerZ") == controller.getZCoord()) ForgeChunkManager.releaseTicket(old);
                }
                ForgeChunkManager.Ticket legacy = newTicket();
                legacy.getModData()
                    .setString("OwnerType", "CriticalLoom");
                legacy.getModData()
                    .setInteger("OwnerX", controller.getXCoord());
                legacy.getModData()
                    .setInteger("OwnerY", controller.getYCoord());
                legacy.getModData()
                    .setInteger("OwnerZ", controller.getZCoord());
                ForgeChunkManager.forceChunk(
                    legacy,
                    new ChunkCoordIntPair(controller.getXCoord() >> 4, controller.getZCoord() >> 4));
                // ForgeInternalHandler is also HIGHEST and registered before this test. Its first save
                // has already run. Invoke the same Forge 1614 serializer after adding the test ticket;
                // no file is patched and the driver independently reads actual forcedchunks.dat.
                Method saveTickets = ForgeChunkManager.class
                    .getDeclaredMethod("saveWorld", net.minecraft.world.World.class);
                saveTickets.setAccessible(true);
                saveTickets.invoke(null, world);
                journal.setBoolean("legacyTicketInjected", true);
            }
            NBTTagCompound savedState = selectedState(machine);
            if ("entangler".equals(key)) require(
                controller.isActive() && savedState.getDouble("mHeat") > 0
                    && savedState.getInteger("mMaxProgresstime") > 0
                    && entanglerOutput() == 0,
                "Expected a working entangler before its first output");
            if ("center".equals(key)) require(
                savedState.getInteger("CenterElapsed") >= 8
                    && savedState.getInteger("CenterElapsed") < savedState.getInteger("CenterDuration"),
                "Center completed before the actual world-save checkpoint: "
                    + ((TestLabIntegrationCenterMachine) fixture).checkpointDebug());
            if ("center_fault".equals(key)) {
                require(savedState.hasKey("CenterAdmissionFault", 10), "CenterAdmissionFault missing at world save");
                CenterAdmissionFault savedFault = CenterAdmissionFault
                    .fromNBT(savedState.getCompoundTag("CenterAdmissionFault"));
                require(
                    savedFault != null && savedFault.faultId.toString()
                        .equals(journal.getString("faultId")),
                    "CenterAdmissionFault UUID mismatch at world save");
            }
            if ("center_long".equals(key)) {
                require(
                    savedState.getInteger("CenterDuration") > 0
                        && savedState.getInteger("CenterElapsed") == savedState.getInteger("CenterDuration"),
                    "Large paid batch was not awaiting actual delivery at final world save");
                require(
                    savedState.getLong("CenterSequence") == journal.getLong("sequence"),
                    "Large paid sequence changed before final world save");
                journal.setTag(
                    "longMeCells",
                    snapshotLongCells(
                        journal.getCompoundTag("longFixture")
                            .getCompoundTag("network")));
                NBTTagCompound witness = journal.getCompoundTag("longFixture");
                journal.setLong(
                    "longItemCached",
                    ((MTEHatchOutputBusME) tile(witness.getCompoundTag("output")).getMetaTileEntity()).getProvider()
                        .getCachedAmount());
                journal.setLong(
                    "longFluidCached",
                    ((MTEHatchOutputME) tile(witness.getCompoundTag("fluidOutput")).getMetaTileEntity()).getProvider()
                        .getCachedAmount());
                require(
                    journal.getLong("longItemCached") > 0 && journal.getLong("longFluidCached") > 0,
                    "Real native output provider blockers were not persisted");
                journal.setTag(
                    "longLedger",
                    ((MTEMineralIntegrationCenter) machine).terminalLedger()
                        .copy());
                require(
                    itemTotals(savedState.getTagList("CenterItemOutputs", 10), false)
                        .equals(itemTotals(witness.getTagList("expectedItemTotals", 10), true))
                        && fluidTotals(savedState.getTagList("CenterFluidOutputs", 10), false)
                            .equals(fluidTotals(witness.getTagList("expectedFluidTotals", 10), true)),
                    "Large paid outputs changed before the final actual save");
            }
            if (journal.hasKey("centerMeCell", 10)) verifyCenterMeCell(journal.getCompoundTag("centerMeCell"));
            journal.setTag("state", savedState);
            journal.setBoolean("allowed", controller.isAllowedToWork());
            journal.setLong("preparedSinkFluid", preparedSinkFluid);
            journal.setLong("preparedSinkEu", preparedSinkEu);
            NBTTagList savedPorts = new NBTTagList();
            for (IGregTechTileEntity port : ports) {
                NBTTagCompound pos = position(port);
                pos.setTag("stock", stock(port));
                savedPorts.appendTag(pos);
            }
            journal.setTag("ports", savedPorts);
            journal.setLong("savedWorldTick", world.getTotalWorldTime());
            NBTTagCompound actualTile = new NBTTagCompound();
            ((TileEntity) controller).writeToNBT(actualTile);
            journal.setTag("actualSavedTile", actualTile);
            journal.setString("stage", "SAVED");
            writeJournal();
        } catch (Exception failure) {
            throw new IllegalStateException(
                "Recovery observation could not be saved; prepared is not valid evidence",
                failure);
        }
    }

    private int entanglerOutput() {
        ItemStack expected = GTSRItemList.SteamEntangledSingularity.get(1);
        int count = 0;
        for (IGregTechTileEntity port : ports) if (port.getMetaTileEntity() instanceof MTEHatchOutputBus) {
            for (int i = 0; i < port.getSizeInventory(); i++) {
                ItemStack stack = port.getStackInSlot(i);
                if (stack != null && stack.isItemEqual(expected)) count += stack.stackSize;
            }
        }
        return count;
    }

    private void observeFreeze() {
        boolean recovering = GtsrStructureRecovery.isRecovering(machine);
        NBTTagCompound current = selectedState(machine);
        if (recovering && previousRecovering) {
            if (key.startsWith("critical")) observeCriticalFreeze(current);
            else require(
                previous.equals(current),
                "Progress/heat/efficiency/paid outputs changed inside native recovery window");
            require(
                controller.isAllowedToWork() == journal.getBoolean("allowed"),
                "Recovery changed the saved work switch");
            if ("entangler".equals(key) && !deferredReleased) {
                if (GtsrStructureRecovery.isUnknownStructurePause(machine)) unknownTicks++;
                NBTTagList saved = journal.getTagList("ports", 10);
                for (int i = 0; i < ports.size(); i++) {
                    require(
                        stock(ports.get(i)).equals(
                            saved.getCompoundTagAt(i)
                                .getCompoundTag("stock")),
                        "Entangler hatch contents changed before structure recovery");
                }
            }
            frozenTicks++;
        }
        previous = current;
        previousRecovering = recovering;
    }

    /** Critical paid state is authoritative; paused GT progress fields are deliberately inactive display mirrors. */
    private void observeCriticalFreeze(NBTTagCompound current) {
        NBTTagCompound saved = journal.getCompoundTag("state");
        NBTTagCompound savedPaid = (NBTTagCompound) saved.copy(), currentPaid = (NBTTagCompound) current.copy();
        for (String key : Arrays.asList("mProgresstime", "mMaxProgresstime", "mEfficiency")) {
            savedPaid.removeTag(key);
            currentPaid.removeTag(key);
        }
        require(savedPaid.equals(currentPaid), "Critical authoritative paid journal changed during native recovery");
        if (controller.getTimer() == loadedNativeTimer) {
            // Task start and its first observation can share ServerTick.END before any native MTE tick.
            require(saved.equals(current), "Critical display changed before its first natural native tick");
            require(
                controller.isActive() == journal.getCompoundTag("actualSavedTile")
                    .getBoolean("mActive"),
                "Critical active display changed before its first natural native tick");
        } else {
            require(
                current.getInteger("mProgresstime") == 0 && current.getInteger("mMaxProgresstime") == 0
                    && current.getInteger("mEfficiency") == 0
                    && !controller.isActive(),
                "Critical paused native display must be inactive with zero progress/duration/efficiency mirrors");
            evidence.put("criticalPausedNativeMirror", nativeMirror(current).toString());
            evidence.put("criticalPausedActive", false);
            evidence.put("criticalPausedNativeTimer", controller.getTimer());
        }
        NBTTagList savedPorts = journal.getTagList("ports", 10);
        require(savedPorts.tagCount() == 2 && ports.size() == 2, "Critical two saved ports are not both loaded");
        for (int i = 0; i < savedPorts.tagCount(); i++) {
            NBTTagCompound pos = savedPorts.getCompoundTagAt(i);
            require(
                world.theChunkProviderServer.chunkExists(pos.getInteger("x") >> 4, pos.getInteger("z") >> 4),
                "Critical saved port chunk disappeared during freeze");
            IGregTechTileEntity port = tile(pos);
            require(port.getMetaTileID() == pos.getInteger("metaId"), "Critical frozen port identity changed");
            require(
                stock(port).equals(pos.getCompoundTag("stock")),
                "Critical frozen port inventory/fluid changed before native structure recovery");
        }
        evidence.put("criticalPaidJournalExactFrozenTicks", frozenTicks + 1);
        evidence.put("criticalPortStocksExactFrozenTicks", frozenTicks + 1);
        evidence.put("criticalNativeMirrorBoundary", "SAVED_EQUALS_NEW_TILE; NATURAL_TICK_PAUSES_DISPLAY_ONLY");
    }

    private static NBTTagCompound nativeMirror(NBTTagCompound state) {
        NBTTagCompound mirror = new NBTTagCompound();
        for (String key : Arrays.asList("mProgresstime", "mMaxProgresstime", "mEfficiency"))
            mirror.setInteger(key, state.getInteger(key));
        return mirror;
    }

    private NBTTagCompound requiredLoomDamageBlock() {
        var state = ((MTECriticalMachine) machine).getCriticalState();
        for (CriticalGeometry.Voxel voxel : CriticalLoomStructure.voxels(state)) {
            if (CriticalStructures.isHatchPosition(voxel)) continue;
            int x = state.blockWorldX(voxel), y = state.blockWorldY(voxel.y), z = state.blockWorldZ(voxel);
            if (!world.theChunkProviderServer.chunkExists(x >> 4, z >> 4) || world.isAirBlock(x, y, z)) continue;
            if (world.getBlock(x, y, z) == gregtech.api.GregTechAPI.sBlockMachines) continue;
            require(CriticalLoomStructure.matchesVoxel(state, voxel), "Required loom damage candidate was not intact");
            NBTTagCompound position = new NBTTagCompound();
            position.setInteger("x", x);
            position.setInteger("y", y);
            position.setInteger("z", z);
            position.setString(
                "block",
                String.valueOf(net.minecraft.block.Block.blockRegistry.getNameForObject(world.getBlock(x, y, z))));
            position.setInteger("metadata", world.getBlockMetadata(x, y, z));
            position.setString("source", "CriticalLoomStructure.voxels; excludes controllers and hatch positions");
            position.setInteger("voxelX", voxel.x);
            position.setInteger("voxelY", voxel.y);
            position.setInteger("voxelZ", voxel.z);
            position.setString("material", voxel.material);
            position.setString("group", voxel.group);
            position.setString("model", voxel.model);
            evidence.put("criticalDamageVoxelFromNativeLoom", true);
            return position;
        }
        throw new IllegalStateException("No loaded required non-hatch loom body voxel can be damaged");
    }

    private void requireDeferredUnloaded() {
        require(
            !world.theChunkProviderServer.chunkExists(deferredChunk.chunkXPos, deferredChunk.chunkZPos),
            "Delayed structure chunk was loaded early by another actor/provider; no frozen-state claim is possible");
    }

    private void recordEnhancedRuntimeMethods() {
        for (Class<?> type = machine.getClass(); type != null; type = type.getSuperclass()) {
            if (!type.getName()
                .equals("gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase")) continue;
            try {
                List<String> names = new ArrayList<>();
                for (Method method : type.getDeclaredMethods()) if (method.getName()
                    .contains("gtsr")) names.add(method.getName());
                names.sort(null);
                evidence.put("runtimeEnhancedGtsrMethods", names);
                GTSteamReborn.LOG.info("[GTSR-RECOVERY-ENHANCED-METHODS] case={} methods={}", key, names);
            } catch (RuntimeException | LinkageError failure) {
                evidence.put("runtimeEnhancedMethodsUnavailable", failure.toString());
                GTSteamReborn.LOG.warn("[GTSR-RECOVERY-ENHANCED-METHODS] inspection unavailable", failure);
            }
            return;
        }
    }

    /** Read-only one-shot cause tracing for this test's exact withheld chunk; never throws into world loading. */
    @SubscribeEvent
    public void deferredChunkLoaded(ChunkEvent.Load event) {
        if (!resume || loadBoundaryOnly
            || deferredReleased
            || unexpectedLoadLogged
            || deferredChunk == null
            || event.world != world
            || event.getChunk().xPosition != deferredChunk.chunkXPos
            || event.getChunk().zPosition != deferredChunk.chunkZPos) return;
        unexpectedLoadLogged = true;
        StringBuilder trace = new StringBuilder("[GTSR-RECOVERY-CHUNK-LOAD] case=").append(key)
            .append(" target=")
            .append(deferredChunk.chunkXPos)
            .append(',')
            .append(deferredChunk.chunkZPos)
            .append(" phase=")
            .append(phase)
            .append(" gridLoaded=")
            .append(loadCursor)
            .append(" nativeStartup=")
            .append(machine == null ? "not-bound" : machine.getmStartUpCheck());
        StackTraceElement[] stack = Thread.currentThread()
            .getStackTrace();
        for (int i = 0; i < Math.min(60, stack.length); i++) trace.append('\n')
            .append("  at ")
            .append(stack[i]);
        GTSteamReborn.LOG.warn(trace.toString());
    }

    private void readSavedPorts(boolean includeDeferred) {
        NBTTagList savedPorts = journal.getTagList("ports", 10);
        for (int i = 0; i < savedPorts.tagCount(); i++) {
            NBTTagCompound pos = savedPorts.getCompoundTagAt(i);
            int cx = pos.getInteger("x") >> 4, cz = pos.getInteger("z") >> 4;
            if (!includeDeferred && cx == deferredChunk.chunkXPos && cz == deferredChunk.chunkZPos) continue;
            String identity = pos.getInteger("x") + "," + pos.getInteger("y") + "," + pos.getInteger("z");
            if (checkedPorts.contains(identity)) continue;
            retain(cx, cz);
            IGregTechTileEntity port = tile(pos);
            require(port.getMetaTileID() == pos.getInteger("metaId"), "Saved port MTE identity changed");
            require(
                stock(port).equals(pos.getCompoundTag("stock")),
                "World read changed paid input/output inventory or tank contents");
            ports.add(port);
            checkedPorts.add(identity);
        }
    }

    private void verifyCenterMeCell(NBTTagCompound drive) {
        TileEntity entity = world.getTileEntity(drive.getInteger("x"), drive.getInteger("y"), drive.getInteger("z"));
        require(entity instanceof IInventory, "Native ME drive was not loaded from its saved world chunk");
        ItemStack cell = ((IInventory) entity).getStackInSlot(0);
        require(
            cell != null && cell.writeToNBT(new NBTTagCompound())
                .equals(drive.getCompoundTag("cell")),
            "Native ME cell changed after the paid batch was saved");
    }

    private boolean observeCenterFaultQuarantine() {
        MTEMineralIntegrationCenter center = (MTEMineralIntegrationCenter) machine;
        NBTTagCompound state = selectedState(machine);
        require(state.hasKey("CenterAdmissionFault", 10), "Quarantined admissionFault cleared prematurely");
        CenterAdmissionFault current = CenterAdmissionFault.fromNBT(state.getCompoundTag("CenterAdmissionFault"));
        require(
            current != null && current.faultId.toString()
                .equals(journal.getString("faultId")),
            "Quarantined admissionFault UUID changed during natural ticks");
        require(
            center.batchSequence() == journal.getLong("sequence"),
            "Quarantined center auto-retried or changed sequence");
        if (journal.hasKey("centerMeCell", 10)) verifyCenterMeCell(journal.getCompoundTag("centerMeCell"));
        if (++faultObservedTicks < deferredTicks) return false;

        if (!faultUnlockVerified) {
            String instanceId = controller.getXCoord() + "," + controller.getYCoord() + "," + controller.getZCoord();
            CenterAdmissionFault.FaultGate gate = new CenterAdmissionFault.FaultGate(instanceId);
            gate.quarantine(current);
            require(
                gate.tryResolve(false, instanceId, current.faultId, true).result
                    == CenterAdmissionFault.FaultResolutionResult.DENIED_UNAUTHORIZED,
                "Unauthorized fault unlock must be rejected");
            require(
                gate.tryResolve(true, instanceId, UUID.randomUUID(), true).result
                    == CenterAdmissionFault.FaultResolutionResult.DENIED_STALE_OR_MISMATCH_ID,
                "Stale/mismatched fault UUID unlock must be rejected");
            require(
                gate.tryResolve(true, instanceId, current.faultId, true).result
                    == CenterAdmissionFault.FaultResolutionResult.WRITTEN_OFF,
                "Exact-ID authorized unlock must succeed");
            require(
                gate.tryResolve(true, instanceId, current.faultId, true).result
                    == CenterAdmissionFault.FaultResolutionResult.DENIED_NO_ACTIVE_FAULT,
                "Resolved fault must not unlock twice");
            FakePlayer op = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "TestLabOp")) {

                @Override
                public boolean canCommandSenderUseCommand(int level, String command) {
                    return true;
                }
            };
            op.setPosition(controller.getXCoord() + 0.5, controller.getYCoord() + 0.5, controller.getZCoord() + 0.5);
            require(
                center.writeOffAdmissionFault(op, current.faultId)
                    == CenterAdmissionFault.FaultResolutionResult.WRITTEN_OFF,
                "Controller writeOffAdmissionFault did not return WRITTEN_OFF");
            faultUnlockVerified = true;
            evidence.put("faultQuarantinedAfterRestart", true);
            evidence.put("faultExactUuidPreserved", true);
            evidence.put("faultZeroAutoRetries", true);
            evidence.put("faultZeroRepeatDebits", true);
            evidence.put("faultSequenceUnchanged", true);
            evidence.put("faultUnauthorizedRejected", true);
            evidence.put("faultStaleIdRejected", true);
            evidence.put("faultExactIdUnlockSucceededOnce", true);
        }
        return true;
    }

    private void beginLongResume() {
        NBTTagCompound witness = journal.getCompoundTag("longFixture");
        longExpectedItems.putAll(itemTotals(witness.getTagList("expectedItemTotals", 10), true));
        longExpectedFluids.putAll(fluidTotals(witness.getTagList("expectedFluidTotals", 10), true));
        longDebits = ledgerColumn(journal.getTagList("longLedger", 10), "C0");
        require(
            ledgerColumn(((MTEMineralIntegrationCenter) machine).terminalLedger(), "C0").equals(longDebits),
            "New JVM lost the already paid input ledger");
        longNetwork = TestLabCenterMeNetwork.restore(world, witness.getCompoundTag("network"));
        longNetwork.input((MTEHatchInputBusME) tile(witness.getCompoundTag("input")).getMetaTileEntity());
        longNetwork.input((MTEHatchCriticalInputME) tile(witness.getCompoundTag("ingredients")).getMetaTileEntity());
        longItemOutput = (MTEHatchOutputBusME) tile(witness.getCompoundTag("output")).getMetaTileEntity();
        longFluidOutput = (MTEHatchOutputME) tile(witness.getCompoundTag("fluidOutput")).getMetaTileEntity();
        longNetwork.output(longItemOutput);
        longNetwork.output(longFluidOutput);
        evidence.put("largeExpectedItems", journal.getLong("expectedItems"));
        evidence.put("largeExpectedFluids", journal.getLong("expectedFluids"));
    }

    private boolean observeLongDelivery(int tick) {
        MTEMineralIntegrationCenter center = (MTEMineralIntegrationCenter) machine;
        require(center.batchSequence() == journal.getLong("sequence"), "Long paid batch started another sequence");
        require(
            ledgerColumn(center.terminalLedger(), "C0").equals(longDebits),
            "Restart charged the long input batch again");
        if (!longNetwork.ready()) return false;
        require(
            longNetwork.inputItems()
                .isEmpty(),
            "Long restart unexpectedly replenished recipe inputs");
        if (longInputFluids == null) longInputFluids = new LinkedHashMap<>(longNetwork.inputFluids());
        require(
            longInputFluids.equals(longNetwork.inputFluids()),
            "Long restart debited native ingredient fluids again");
        String stick = TestLabCenterSaturation.key(new ItemStack(Items.stick));
        Map<String, Long> items = longNetwork.outputItems(), fluids = longNetwork.outputFluids();
        // Only native fixture blockers are removed, never a unit of the paid products.
        Map<String, Long> itemBlocker = new LinkedHashMap<>(), fluidBlocker = new LinkedHashMap<>();
        itemBlocker.put(stick, items.getOrDefault(stick, 0L));
        fluidBlocker.put(FluidRegistry.WATER.getName(), fluids.getOrDefault(FluidRegistry.WATER.getName(), 0L));
        longNetwork.collect(itemBlocker, fluidBlocker);
        items = longNetwork.outputItems();
        fluids = longNetwork.outputFluids();
        for (Map.Entry<String, Long> entry : items.entrySet()) require(
            entry.getValue() <= longExpectedItems.getOrDefault(entry.getKey(), 0L),
            "Repeated/unexpected native ME item output");
        for (Map.Entry<String, Long> entry : fluids.entrySet()) require(
            entry.getValue() <= longExpectedFluids.getOrDefault(entry.getKey(), 0L),
            "Repeated/unexpected native ME fluid output");
        boolean complete = items.equals(longExpectedItems) && fluids.equals(longExpectedFluids)
            && longItemOutput.getProvider()
                .getCachedAmount() == 0
            && longFluidOutput.getProvider()
                .getCachedAmount() == 0;
        if (longDeliveredAt < 0) {
            if (!complete) return false;
            require(
                ledgerColumn(center.terminalLedger(), "C1").equals(longExpectedItems),
                "Long delivery ledger differs from the complete physical ME receipt");
            longDeliveredAt = tick;
        }
        require(complete, "Long paid outputs changed after their first complete native receipt");
        longNetwork.verifyInputCells();
        longNetwork.verifyOutputCells();
        if (tick - longDeliveredAt < 200) return false;
        ItemStack product = ItemStack.loadItemStackFromNBT(journal.getCompoundTag("product"));
        FluidStack fluid = FluidStack.loadFluidStackFromNBT(journal.getCompoundTag("fluid"));
        evidence.put("largeActualItems", items.get(TestLabCenterSaturation.key(product)));
        evidence.put(
            "largeActualFluids",
            fluids.get(
                fluid.getFluid()
                    .getName()));
        evidence.put("largeExpectedItemTotals", longExpectedItems);
        evidence.put("largeActualItemTotals", items);
        evidence.put("largeExpectedFluidTotals", longExpectedFluids);
        evidence.put("largeActualFluidTotals", fluids);
        evidence.put("largeNoDuplicateTicks", tick - longDeliveredAt);
        evidence.put("largeExactlyOnceAfterRestart", true);
        evidence.put("largeNoRepeatDebit", true);
        evidence.put("largeCellNbtMatchesMonitor", true);
        evidence.put("largeNativeMeReceipt", longNetwork.receipt());
        return true;
    }

    private NBTTagList snapshotLongCells(NBTTagCompound network) {
        NBTTagList result = new NBTTagList();
        for (String side : new String[] { "input", "output" }) {
            NBTTagList drives = network.getCompoundTag(side)
                .getTagList("drives", 10);
            for (int i = 0; i < drives.tagCount(); i++) {
                NBTTagCompound pos = (NBTTagCompound) drives.getCompoundTagAt(i)
                    .copy();
                TileEntity drive = world.getTileEntity(pos.getInteger("x"), pos.getInteger("y"), pos.getInteger("z"));
                require(drive instanceof IInventory, "Owned finite ME drive missing at final save");
                NBTTagList cells = new NBTTagList();
                IInventory inventory = (IInventory) drive;
                for (int slot = 0; slot < inventory.getSizeInventory(); slot++) {
                    ItemStack cell = inventory.getStackInSlot(slot);
                    if (cell == null) continue;
                    NBTTagCompound row = cell.writeToNBT(new NBTTagCompound());
                    row.setInteger("slot", slot);
                    cells.appendTag(row);
                }
                pos.setTag("cells", cells);
                result.appendTag(pos);
            }
        }
        require(result.tagCount() > 0, "No real finite ME cells were saved");
        return result;
    }

    private void verifyLongCells(NBTTagList drives, boolean retainChunks) {
        require(drives.tagCount() > 0, "No persisted finite ME cell witnesses");
        for (int i = 0; i < drives.tagCount(); i++) {
            NBTTagCompound pos = drives.getCompoundTagAt(i);
            if (retainChunks) retain(pos.getInteger("x") >> 4, pos.getInteger("z") >> 4);
            TileEntity drive = world.getTileEntity(pos.getInteger("x"), pos.getInteger("y"), pos.getInteger("z"));
            require(drive instanceof IInventory, "Persisted finite ME drive missing from world");
            IInventory inventory = (IInventory) drive;
            NBTTagList expected = pos.getTagList("cells", 10), actual = new NBTTagList();
            for (int slot = 0; slot < inventory.getSizeInventory(); slot++) {
                ItemStack cell = inventory.getStackInSlot(slot);
                if (cell == null) continue;
                NBTTagCompound row = cell.writeToNBT(new NBTTagCompound());
                row.setInteger("slot", slot);
                actual.appendTag(row);
            }
            require(actual.equals(expected), "Native finite ME cell NBT changed across the real JVM restart");
        }
    }

    private static Map<String, Long> itemTotals(NBTTagList list, boolean aggregated) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound row = list.getCompoundTagAt(i);
            ItemStack stack = ItemStack.loadItemStackFromNBT(row);
            long quantity = row.getLong("CenterQuantity");
            require(
                stack != null && quantity > 0 && (aggregated || quantity <= Integer.MAX_VALUE),
                "Invalid native item quantity in long paid checkpoint");
            result.merge(TestLabCenterSaturation.key(stack), quantity, Math::addExact);
        }
        return result;
    }

    private static Map<String, Long> fluidTotals(NBTTagList list, boolean aggregated) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound row = list.getCompoundTagAt(i);
            FluidStack stack = FluidStack.loadFluidStackFromNBT(row);
            long quantity = aggregated ? row.getLong("CenterQuantity") : row.getInteger("Amount");
            require(
                stack != null && quantity > 0 && (aggregated || quantity <= Integer.MAX_VALUE),
                "Invalid native fluid quantity in long paid checkpoint");
            result.merge(
                stack.getFluid()
                    .getName(),
                quantity,
                Math::addExact);
        }
        return result;
    }

    private static Map<String, Long> ledgerColumn(NBTTagList list, String column) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound row = list.getCompoundTagAt(i);
            long value = row.getLong(column);
            if (value != 0) result
                .put(TestLabCenterSaturation.key(ItemStack.loadItemStackFromNBT(row.getCompoundTag("Item"))), value);
        }
        return result;
    }

    /** Choose an actual non-air cell from the fixture's live native structure geometry, never an invented block. */
    private NBTTagCompound selectDeferredBlock() throws Exception {
        // Prefer a body-only chunk, so unrelated hatch natural ticks cannot affect the delayed stock readback.
        for (boolean allowPortChunk : new boolean[] { false, true }) {
            if (fixture instanceof TestLabCenterLongOutput longFixture) {
                for (int[] pos : longFixture.restartStructurePositions()) {
                    NBTTagCompound witness = deferredWitness(pos[0], pos[1], pos[2], allowPortChunk);
                    if (witness != null) return witness;
                }
            } else if (fixture instanceof TestLabIntegrationCenterMachine) {
                for (Object entry : (List<?>) field(fixture, "positions")) {
                    int[] pos = (int[]) entry;
                    NBTTagCompound witness = deferredWitness(pos[0], pos[1], pos[2], allowPortChunk);
                    if (witness != null) return witness;
                }
            } else if (fixture instanceof TestLabCriticalTask) {
                var state = ((MTECriticalMachine) machine).getCriticalState();
                for (Object entry : (List<?>) field(fixture, "tracked")) {
                    CriticalGeometry.Voxel voxel = (CriticalGeometry.Voxel) entry;
                    NBTTagCompound witness = deferredWitness(
                        state.blockWorldX(voxel),
                        state.blockWorldY(voxel.y),
                        state.blockWorldZ(voxel),
                        allowPortChunk);
                    if (witness != null) return witness;
                }
            } else {
                Object structure = field(fixture, "structure");
                for (Object cell : (List<?>) field(structure, "cells")) {
                    NBTTagCompound witness = deferredWitness(
                        (Integer) field(cell, "x"),
                        (Integer) field(cell, "y"),
                        (Integer) field(cell, "z"),
                        allowPortChunk);
                    if (witness != null) return witness;
                }
            }
        }
        throw new IllegalStateException("Fixture has no required saved body block outside its controller chunk");
    }

    private NBTTagCompound deferredWitness(int x, int y, int z, boolean allowPortChunk) {
        int cx = x >> 4, cz = z >> 4;
        if (cx == controller.getXCoord() >> 4 && cz == controller.getZCoord() >> 4 || world.isAirBlock(x, y, z))
            return null;
        if (!"heavy".equals(key)) {
            if (Math.max(Math.abs(cx - (controller.getXCoord() >> 4)), Math.abs(cz - (controller.getZCoord() >> 4)))
                <= 1) return null;
            for (IGregTechTileEntity port : ports)
                if (Math.max(Math.abs(cx - (port.getXCoord() >> 4)), Math.abs(cz - (port.getZCoord() >> 4))) <= 1)
                    return null;
        }
        if (!allowPortChunk) for (IGregTechTileEntity port : ports)
            if (cx == port.getXCoord() >> 4 && cz == port.getZCoord() >> 4) return null;
        NBTTagCompound witness = new NBTTagCompound();
        witness.setInteger("x", x);
        witness.setInteger("y", y);
        witness.setInteger("z", z);
        witness.setString(
            "block",
            String.valueOf(net.minecraft.block.Block.blockRegistry.getNameForObject(world.getBlock(x, y, z))));
        witness.setInteger("metadata", world.getBlockMetadata(x, y, z));
        return witness;
    }

    private static NBTTagCompound selectedState(MTEMultiBlockBase machine) {
        NBTTagCompound nbt = new NBTTagCompound(), selected = new NBTTagCompound();
        machine.saveNBTData(nbt);
        for (String key : Arrays.asList(
            "mProgresstime",
            "mMaxProgresstime",
            "mEfficiency",
            "turbineEfficiency",
            "workingTicks",
            "idleTicks",
            "fullFlowTicks",
            "energyCredit",
            "paidSteam",
            "pendingWater",
            "pendingSteam",
            "excessWater",
            "mHeat",
            "CenterElapsed",
            "CenterDuration",
            "CenterBaseWorkTicks",
            "CenterFixedSteamSettlement",
            "CenterBatchSteamUnits",
            "CenterSteam",
            "CenterSteamAccount",
            "CenterCoolingSteam",
            "CenterWorkingSteamCredit",
            "CenterAdmissionFault",
            "CenterEnergy",
            "CenterBoostFluids",
            "CenterBatchModules",
            "CenterBatchRounds",
            "CenterSteamKind",
            "CenterSequence",
            "CenterItemOutputs",
            "CenterFluidOutputs"))
            if (nbt.hasKey(key)) selected.setTag(
                key,
                nbt.getTag(key)
                    .copy());
        if (nbt.hasKey("criticalState")) {
            NBTTagCompound state = nbt.getCompoundTag("criticalState"), paid = new NBTTagCompound();
            for (String key : Arrays.asList(
                "batchId",
                "cycleTicks",
                "cycleDuration",
                "criticalEnergyRuntime",
                "criticalBatchRecipe",
                "energy",
                "batchEu",
                "batchGenerated",
                "pendingGenerated",
                "pendingItems",
                "pendingFluids",
                "inventory",
                "tanks",
                "escrow",
                "fluidEscrow",
                "enabled",
                "ownerUuid",
                "structureId"))
                if (state.hasKey(key)) paid.setTag(
                    key,
                    state.getTag(key)
                        .copy());
            selected.setTag("criticalPaidJournal", paid);
        }
        return selected;
    }

    private void checkLegacyTickets() {
        if (!key.startsWith("critical")) return;
        Set<ForgeChunkManager.Ticket> unique = new LinkedHashSet<>(
            ForgeChunkManager.getPersistentChunksFor(world)
                .values());
        for (ForgeChunkManager.Ticket ticket : unique) {
            NBTTagCompound nbt = ticket.getModData();
            require(
                !("CriticalLoom".equals(nbt.getString("OwnerType"))
                    && nbt.getInteger("OwnerX") == controller.getXCoord()
                    && nbt.getInteger("OwnerY") == controller.getYCoord()
                    && nbt.getInteger("OwnerZ") == controller.getZCoord()),
                "Obsolete CriticalLoom ticket survived restart/reappeared");
        }
        evidence.put("obsoleteCriticalTicketRejected", journal.getBoolean("legacyTicketInjected"));
        evidence.put("criticalWorksWithExternalTickets", true);
    }

    private long dynamoEnergy() {
        long energy = 0;
        for (IGregTechTileEntity port : ports)
            if (port.getMetaTileEntity() instanceof MTEHatchDynamo) energy += port.getStoredEU();
        return energy;
    }

    private long dynamoFromFixture() throws Exception {
        long energy = 0;
        for (IGregTechTileEntity port : fixturePorts())
            if (port.getMetaTileEntity() instanceof MTEHatchDynamo) energy += port.getStoredEU();
        return energy;
    }

    @SuppressWarnings("unchecked")
    private List<IGregTechTileEntity> fixturePorts() throws Exception {
        return (List<IGregTechTileEntity>) field(fixture, "ports");
    }

    private ForgeChunkManager.Ticket newTicket() {
        return TestLabProfileSupport.newTransientTicket(world);
    }

    private void retain(int x, int z) {
        TestLabProfileSupport.retainChunk(world, x, z, null, tickets);
    }

    private IGregTechTileEntity tile(NBTTagCompound pos) {
        TestLabFixtures.requireChunk(world, pos.getInteger("x") >> 4, pos.getInteger("z") >> 4);
        TileEntity tile = world.getTileEntity(pos.getInteger("x"), pos.getInteger("y"), pos.getInteger("z"));
        require(tile instanceof IGregTechTileEntity, "Saved fixture GT tile is missing");
        return (IGregTechTileEntity) tile;
    }

    private static NBTTagCompound stock(IGregTechTileEntity tile) {
        NBTTagCompound result = new NBTTagCompound();
        if (tile.getMetaTileEntity() instanceof MTEHatchDynamo) result.setLong("storedEu", tile.getStoredEU());
        NBTTagList items = new NBTTagList();
        for (int slot = 0; slot < tile.getSizeInventory(); slot++) {
            net.minecraft.item.ItemStack stack = tile.getStackInSlot(slot);
            if (stack == null) continue;
            NBTTagCompound item = stack.writeToNBT(new NBTTagCompound());
            item.setInteger("slot", slot);
            items.appendTag(item);
        }
        result.setTag("items", items);
        if (tile.getMetaTileEntity() instanceof gregtech.api.metatileentity.implementations.MTEBasicTank) {
            FluidStack fluid = ((gregtech.api.metatileentity.implementations.MTEBasicTank) tile.getMetaTileEntity())
                .getFluid();
            if (fluid != null) result.setTag("fluid", fluid.writeToNBT(new NBTTagCompound()));
        }
        return result;
    }

    private void writeJournal() throws Exception {
        TestLabProfileSupport.writeAtomicNbt(file, journal);
    }

    public void stop(WorldServer world) {
        // Preparation intentionally retains the real paid machine and its work switch until the JVM saves it.
        // A failed resume keeps its journal/fixtures for inspection, never deleting paid evidence automatically.
        // Keep the prepared live tiles pinned through the final save. Forge discards these explicitly
        // transient external fixture tickets at JVM shutdown/load; the driver requires complete process exit.
        if (prepared) return;
        if (resumeProbeRegistered) {
            MinecraftForge.EVENT_BUS.unregister(this);
            resumeProbeRegistered = false;
        }
        if (fixture != null) fixture.stop(world);
        if (longNetwork != null) longNetwork.stop();
        for (ForgeChunkManager.Ticket ticket : tickets) TestLabRuntime.releaseOwnedTicket(ticket);
        tickets.clear();
        if (cleaning) TestLabFixtures.cancelReset();
    }

    public String debug(WorldServer world) {
        return "restart=" + key
            + " phase="
            + phase
            + " loaded="
            + loadCursor
            + ("center_long".equals(key) ? "/324 frozen=" : "/169 frozen=")
            + frozenTicks
            + " startup="
            + (machine == null ? "none" : machine.getmStartUpCheck())
            + " prepared="
            + prepared
            + (fixture instanceof TestLabIntegrationCenterMachine centerFixture ? " " + centerFixture.checkpointDebug()
                : "");
    }
}
