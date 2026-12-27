// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect.field;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect.method;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect.set;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.commons.lang3.tuple.Pair;

import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.AutoPlaceEnvironment;
import com.gtnewhorizon.structurelib.structure.IItemSource;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.miaokatze.gtsr.api.compat.GTVersionCompat;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;
import com.miaokatze.gtsr.common.machine.MTEKineticProcessingArray;
import com.miaokatze.gtsr.common.machine.MTEMegaSteamTurbineArray;
import com.miaokatze.gtsr.common.machine.MTESteamHubArray;
import com.miaokatze.gtsr.common.machine.MTEWaterHubArray;
import com.miaokatze.gtsr.common.machine.base.HubMaterial;
import com.miaokatze.gtsr.common.machine.turbine.MegaSteamTurbineStructureDef;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualSpace;
import com.miaokatze.gtsr.common.structure.GTSRRedstoneHatchLimitError;
import com.miaokatze.gtsr.common.structure.GTSRStructureUtility;
import com.miaokatze.gtsr.common.structure.MachineShape;
import com.miaokatze.gtsr.common.structure.RebuiltMachineMaterials;
import com.mojang.authlib.GameProfile;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.VoltageIndex;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.interfaces.tileentity.IMachineBlockUpdateable;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.structure.error.PositionedStructureError;
import gregtech.api.util.GTLanguageManager;
import gregtech.api.util.GTUtility;
import gregtech.api.util.GlassTier;

/**
 * Destructive probes run only in an empty, separate station. Native definitions supply geometry and native
 * construct/survivalConstruct/checkStructure supply behaviour. No machine formation flag or tick is fabricated.
 */
@SuppressWarnings({ "rawtypes", "unchecked" })
final class TestLabStructureContractTask implements TestLabTask {

    private static final int STATION_Y = 96;
    private int stationX = 16384, stationZ = 16384, stationAttempt;
    private final MetaTileEntityID machineId;
    private final int casing, pipe, gear, height;
    private final boolean extended, newController;
    private final List<ForgeChunkManager.Ticket> tickets = new ArrayList<>();
    private final Set<ChunkCoordIntPair> chunks = new LinkedHashSet<>();
    private final List<Cell> cells = new ArrayList<>();
    private final List<Cell> owned = new ArrayList<>();
    private final List<Cell> spillGuard = new ArrayList<>();
    private final List<Cell> drySites = new ArrayList<>();
    private final List<String> plannedPieces = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private final List<String> failures = new ArrayList<>();
    /** Required contract work which could not execute; this prevents a PASS. */
    private final List<String> notRun = new ArrayList<>();
    /** Explicitly outside this case's requested coverage; retained without downgrading passed contracts. */
    private final List<String> optionalNotRun = new ArrayList<>();
    private final Map<IStructureElement, List<ItemStack>> candidates = new IdentityHashMap<>();
    private final Map<String, String> descriptionFallbacks = new LinkedHashMap<>();
    private IGregTechTileEntity tile;
    private MTEMultiBlockBase machine;
    private TestLabStructure model;
    private ItemStack trigger;
    private Pair<Block, Integer> projectedGlass;
    private AutoPlaceEnvironment environment;
    private CountingSource source;
    private int phase, cursor, shellSlots, floor, preloadCursor;
    private int fillDeadline;
    private Cell compressorCasing;
    private EntanglerStep entanglerStep;
    private Cell changedCell;
    private MTEHatchOutputBus isolatedBus;
    private Block decoration;
    private int decorationMeta;
    private int edgeStarted, quietTicks;
    private boolean cleanupFailed;
    private boolean cleanupPrepared, spillGuardVerified;
    private int spillResidues;
    private boolean steamComponentCase;
    private TestLabSteamComponentProbe steamComponentProbe;

    private TestLabStructureContractTask(MetaTileEntityID id, int casing, int pipe, int gear, int height,
        boolean extended) {
        machineId = id;
        newController = ControllerRevision.isNewMeta(id.ID);
        this.casing = casing;
        this.pipe = pipe;
        this.gear = gear;
        this.height = height;
        this.extended = extended;
    }

    static TestLabTask steamComponents() {
        TestLabStructureContractTask task = new TestLabStructureContractTask(
            MetaTileEntityID.KINETIC_PROCESSING_ARRAY,
            1,
            5,
            5,
            1,
            false);
        task.steamComponentCase = true;
        return task;
    }

    static List<TestLabTask> select(String requested) {
        if ("structure.steam_components".equals(requested) || "steam_components".equals(requested)) {
            return java.util.Collections.singletonList(steamComponents());
        }
        List<TestLabTask> all = new ArrayList<>();
        for (MetaTileEntityID id : MetaTileEntityID.values()) {
            if (ControllerRevision.isNewMeta(id.ID)) {
                if (id == MetaTileEntityID.KINETIC_PROCESSING_ARRAY_NEW
                    || id == MetaTileEntityID.MEGA_STEAM_TURBINE_ARRAY_NEW) {
                    all.add(new TestLabStructureContractTask(id, VoltageIndex.LV, 1, 1, 1, false));
                    all.add(new TestLabStructureContractTask(id, VoltageIndex.HV, 1, 1, 1, false));
                }
                if (id == MetaTileEntityID.AIR_COMPRESSOR_NEW
                    || id == MetaTileEntityID.LARGE_GEOTHERMAL_STEAM_BOILER_NEW
                    || id == MetaTileEntityID.STEAM_SINGULARITY_ENTANGLER_NEW)
                    all.add(new TestLabStructureContractTask(id, 1, 1, 1, 1, false));
                continue;
            }
            Object prototype = GregTechAPI.METATILEENTITIES[id.ID];
            if (!(prototype instanceof MTEMultiBlockBase) || prototype instanceof MTECriticalMachine) continue;
            all.add(
                new TestLabStructureContractTask(
                    id,
                    1,
                    1,
                    1,
                    1,
                    representative(id) || id == MetaTileEntityID.ATMOSPHERIC_CENTRIFUGE));
        }
        for (MetaTileEntityID id : new MetaTileEntityID[] { MetaTileEntityID.KINETIC_PROCESSING_ARRAY,
            MetaTileEntityID.MEGA_STEAM_TURBINE_ARRAY }) {
            // One factor at a time: voltage casing levels and the shared shell/pipe/gear material channel.
            for (int tier = 2; tier <= 12; tier++) all.add(new TestLabStructureContractTask(id, tier, 1, 1, 1, false));
            for (int level = 2; level <= 5; level++) {
                all.add(new TestLabStructureContractTask(id, 1, level, level, 1, false));
            }
        }
        // Turbine's height channel is a one-based layer selection; 5 creates the first extra four-layer stack.
        all.add(new TestLabStructureContractTask(MetaTileEntityID.HEAVY_STEAM_TURBINE, 2, 1, 1, 1, false));
        all.add(new TestLabStructureContractTask(MetaTileEntityID.MEGA_STEAM_TURBINE_ARRAY, 1, 1, 1, 4, false));
        all.add(
            new TestLabStructureContractTask(
                MetaTileEntityID.MEGA_STEAM_TURBINE_ARRAY,
                VoltageIndex.UHV,
                3,
                2,
                5,
                false));
        all.add(
            new TestLabStructureContractTask(
                MetaTileEntityID.MEGA_STEAM_TURBINE_ARRAY,
                VoltageIndex.UHV,
                3,
                2,
                17,
                false));
        all.add(new TestLabStructureContractTask(MetaTileEntityID.MEGA_STEAM_TURBINE_ARRAY, 12, 3, 2, 5, false));
        all.add(new TestLabStructureContractTask(MetaTileEntityID.MEGA_STEAM_TURBINE_ARRAY, 12, 3, 2, 17, false));
        for (MetaTileEntityID id : new MetaTileEntityID[] { MetaTileEntityID.STEAM_HUB_ARRAY,
            MetaTileEntityID.WATER_HUB_ARRAY }) {
            for (int level = 2; level <= 6; level++) {
                all.add(new TestLabStructureContractTask(id, level, level, level, 1, false));
            }
            all.add(new TestLabStructureContractTask(id, 3, 3, 3, 2, false));
            all.add(new TestLabStructureContractTask(id, 3, 3, 3, 30, false));
        }
        List<TestLabTask> result = new ArrayList<>();
        for (TestLabTask task : all) if ("all".equals(requested) || task.id()
            .equals(requested)
            || task.id()
                .equals("structure." + requested)
            || ((TestLabStructureContractTask) task).machineId.name()
                .equalsIgnoreCase(requested))
            result.add(task);
        result.addAll(TestLabStructureFailureTask.select(requested));
        if (result.isEmpty()) throw new IllegalArgumentException("Unknown structure contract: " + requested);
        return result;
    }

    private static boolean representative(MetaTileEntityID id) {
        return id == MetaTileEntityID.AIR_COMPRESSOR || id == MetaTileEntityID.KINETIC_PROCESSING_ARRAY
            || id == MetaTileEntityID.MEGA_STEAM_TURBINE_ARRAY
            || id == MetaTileEntityID.STEAM_HUB_ARRAY
            || id == MetaTileEntityID.WATER_HUB_ARRAY;
    }

    @Override
    public String id() {
        if (steamComponentCase) return "structure.steam_components";
        return "structure." + machineId.name()
            .toLowerCase(Locale.ROOT) + ".c" + casing + "p" + pipe + "g" + gear + "h" + height;
    }

    @Override
    public String displayName() {
        return id() + " native structure contract";
    }

    @Override
    public int timeoutTicks() {
        return steamComponentCase ? 3600 : 2400;
    }

    @Override
    public boolean requiresFixtureChunks() {
        return false;
    }

    @Override
    public String performancePhase() {
        return "structure.contract." + phase;
    }

    @Override
    public void start(WorldServer world, int ignoredX, int ignoredY, int ignoredZ) throws Exception {
        if (!(world.provider instanceof TestLabWorldProvider)) throw new IllegalArgumentException("Not testlab");
        // A lambda walker aborts at the first unloaded block. Load the bounded station before model iteration.
        phase = -1;
    }

    private void initializeStation(WorldServer world) throws Exception {
        if (!(world.provider instanceof TestLabWorldProvider)) throw new IllegalArgumentException("Not testlab");
        retain(world, stationX, stationZ);
        if (!world.isAirBlock(stationX, STATION_Y, stationZ))
            throw new IllegalStateException("FIXTURE_BLOCKED independent controller station occupied; never overwrite");
        owned.add(new Cell(null, stationX, STATION_Y, stationZ));
        tile = TestLabFixtures.machine(world, stationX, STATION_Y, stationZ, machineId.ID);
        machine = (MTEMultiBlockBase) tile.getMetaTileEntity();
        if (newController) {
            evidence.put("controllerMeta", tile.getMetaTileID());
            evidence.put("controllerName", machine.getMetaName());
            if (tile.getMetaTileID() != machineId.ID || !ControllerRevision.isNew(machine.getMetaName()))
                throw new IllegalStateException("Expected the new controller for " + machineId);
        }
        boolean casingFromMaster = hub() && casing == 3;
        boolean materialFromMaster = rebuiltMachine() && pipe == 3;
        trigger = new ItemStack(Items.stick, materialFromMaster || casingFromMaster ? 3 : 1);
        if (!casingFromMaster) ChannelDataAccessor.setChannelData(trigger, "casing", casing);
        int glassChannel = 0;
        if (rebuiltMachine()) {
            // Use GT's indicator for the actual material. #215 uses EV reinforced glass over HV casings.
            List<Pair<Block, Integer>> glasses = GlassTier.getGlassList();
            projectedGlass = casing == VoltageIndex.HV
                ? Pair.of(GTVersionCompat.getReinforcedGlassBlock(), GTVersionCompat.getReinforcedGlassMeta())
                : glasses.stream()
                    .filter(g -> GlassTier.getGlassBlockTier(g.getLeft(), g.getRight()) >= casing)
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("No registered glass for casing " + casing));
            glassChannel = GlassTier.getGlassChannelValue(projectedGlass.getLeft(), projectedGlass.getRight());
            if (glassChannel < 1)
                throw new IllegalStateException("Missing native glass indicator for " + projectedGlass);
            ChannelDataAccessor.setChannelData(trigger, "glass", glassChannel);
            if (!materialFromMaster) ChannelDataAccessor.setChannelData(trigger, "material", pipe);
            if (machine instanceof MTEMegaSteamTurbineArray) {
                ChannelDataAccessor.setChannelData(trigger, "lenght", 1 + (height - 1) / 4);
            }
        }
        ChannelDataAccessor.setChannelData(trigger, "pipe", pipe);
        ChannelDataAccessor.setChannelData(trigger, "gear", gear);
        ChannelDataAccessor.setChannelData(trigger, "height", height);
        // This contract invokes native construct/survivalConstruct, so enumerate their current default shape.
        model = new TestLabStructure(world, machine, trigger, true);
        if (machine instanceof MTESteamHubArray || machine instanceof MTEWaterHubArray
            || machine instanceof MTEMegaSteamTurbineArray) configureVariablePieces();
        else plannedPieces.add(
            machineId == MetaTileEntityID.AIR_COMPRESSOR || machineId == MetaTileEntityID.ATMOSPHERIC_CENTRIFUGE
                ? "motion"
                : "main");
        evidence.put("shapePieces", new ArrayList<>(plannedPieces));
        IStructureDefinition definition = (IStructureDefinition) machine.getClass()
            .getMethod("getStructureDefinition")
            .invoke(machine);
        if (newController) {
            evidence.put(
                "definitionClass",
                definition.getClass()
                    .getName());
            require(definition instanceof StructureDefinition<?>, "expected a native StructureLib definition");
        }
        int expectedVisits = 0;
        for (String piece : plannedPieces)
            for (IStructureElement element : (IStructureElement[]) definition.getStructureFor(piece))
                if (!element.isNavigating()) expectedVisits++;
        List<?> rawCells = (List<?>) field(model, "cells");
        evidence.put("definitionElementVisits", expectedVisits);
        evidence.put("enumeratedElementVisits", rawCells.size());
        if (rawCells.size() != expectedVisits) throw new IllegalStateException(
            "FIXTURE_BLOCKED incomplete native enumeration expected=" + expectedVisits + " actual=" + rawCells.size());
        Set<String> positions = new LinkedHashSet<>();
        for (Object raw : rawCells) {
            Cell cell = new Cell(
                (IStructureElement) field(raw, "element"),
                (int) field(raw, "x"),
                (int) field(raw, "y"),
                (int) field(raw, "z"));
            if (!world.blockExists(cell.x, cell.y, cell.z) || Math.abs((cell.x >> 4) - (stationX >> 4)) > 6
                || Math.abs((cell.z >> 4) - (stationZ >> 4)) > (machine instanceof MTEMegaSteamTurbineArray ? 8 : 6))
                throw new IllegalStateException("FIXTURE_BLOCKED native position outside loaded station " + cell.key());
            if (positions.add(cell.key())) cells.add(cell);
        }
        if (cells.size() < minimumShapeCells()
            || cells.size() > (machine instanceof MTEMegaSteamTurbineArray ? 50000 : 16000))
            throw new IllegalStateException("FIXTURE_BLOCKED native shape sanity rejected cells=" + cells.size());
        source = new CountingSource();
        environment = AutoPlaceEnvironment.fromLegacy(
            source,
            FakePlayerFactory.get(world, new GameProfile(TestLabFixtures.OWNER, "[GTSR Structure Contract]")),
            msg -> {});
        evidence.put("origin", stationX + "," + STATION_Y + "," + stationZ);
        evidence.put("nativeCells", cells.size());
        evidence.put("structureTriggerMaster", trigger.stackSize);
        if (casingFromMaster || materialFromMaster) evidence.put("materialSelection", "master fallback");
        else if (hub() || rebuiltMachine()) evidence.put("materialSelection", "explicit channel");
        evidence.put(
            "channels",
            rebuiltMachine() ? "casing=" + casing + ",material=" + pipe + ",glass=" + glassChannel + ",height=" + height
                : "casing=" + casing + ",pipe=" + pipe + ",gear=" + gear + ",height=" + height);
        evidence.put("legacyStationsTouched", false);
        evidence.put("loadedStationChunks", chunks.size());
        evidence.put("clientDescriptionRendering", "NOT_RUN: dedicated-server resource validation only");
        if (machineId == MetaTileEntityID.LARGE_SOLAR_OVERPRESSURE_ARRAY
            || machineId == MetaTileEntityID.LARGE_GEOTHERMAL_STEAM_BOILER_NEW) declareSpillGuard();
    }

    private void declareSpillGuard() {
        int minX = stationX, maxX = stationX, minZ = stationZ, maxZ = stationZ, maxY = STATION_Y;
        for (Cell cell : cells) {
            minX = Math.min(minX, cell.x);
            maxX = Math.max(maxX, cell.x);
            minZ = Math.min(minZ, cell.z);
            maxZ = Math.max(maxZ, cell.z);
            maxY = Math.max(maxY, cell.y);
        }
        // Water can spread seven blocks sideways and descend to the lab's fixed y=64 platform.
        minX -= 8;
        maxX += 8;
        minZ -= 8;
        maxZ += 8;
        long volume = (long) (maxX - minX + 1) * (maxZ - minZ + 1) * (maxY - 64);
        if (volume <= 0 || volume > 100000)
            throw new IllegalStateException("FIXTURE_BLOCKED fluid guard exceeds bounded station volume: " + volume);
        for (int y = 65; y <= maxY; y++) for (int z = minZ; z <= maxZ; z++)
            for (int x = minX; x <= maxX; x++) spillGuard.add(new Cell(null, x, y, z));
        evidence.put("declaredFluidGuard", minX + ",65," + minZ + ".." + maxX + ',' + maxY + ',' + maxZ);
        evidence.put("declaredFluidGuardCells", spillGuard.size());
    }

    private void configureVariablePieces() throws Exception {
        if (machine instanceof MTEMegaSteamTurbineArray) {
            // TestLabStructure already enumerated the selected complete turbine with its own offsets.
            int extra = MegaSteamTurbineStructureDef.constructExtraStacks(trigger);
            plannedPieces.add(
                newController ? MachineShape.of(ControllerRevision.MEGA_STEAM_TURBINE_ARRAY)
                    .piece(extra + 1) : MegaSteamTurbineStructureDef.piece(extra));
            evidence.put("expectedExtraStacks", extra);
        } else {
            ((List<?>) field(model, "cells")).clear();
            ((Map<?, ?>) field(model, "elementGroups")).clear();
            ((List<?>) field(model, "elementOrder")).clear();
            int a = (int) field(machine, "HORIZONTAL_OFF_SET");
            int b = (int) field(machine, "VERTICAL_OFF_SET");
            int c = (int) field(machine, "DEPTH_OFF_SET");
            boolean steam = machine instanceof MTESteamHubArray;
            int totalHeight = (int) method(machine, "getConstructTotalHeight", ItemStack.class)
                .invoke(machine, trigger);
            if (steam) {
                model.piece("cap", a, -1, c);
                plannedPieces.add("cap");
            }
            model.piece("base", a, b, c);
            plannedPieces.add("base");
            for (int n = 0; n < totalHeight - (steam ? 2 : 1); n++) {
                model.piece("stack", a, 1 + n, c);
                plannedPieces.add("stack");
            }
            evidence.put("expectedTotalHeight", totalHeight);
        }
    }

    @Override
    public TestLabReport.Result tick(WorldServer world, int elapsedTicks) throws Exception {
        try {
            if (phase == -1) {
                // Same 169-chunk bound as the ordinary lab, centred around this separate station.
                for (int budget = 0; budget < 16 && preloadCursor < 169; budget++, preloadCursor++) retain(
                    world,
                    stationX + (preloadCursor % 13 - 6) * 16,
                    stationZ + (preloadCursor / 13
                        - (ControllerRevision.byMeta(machineId.ID) == ControllerRevision.MEGA_STEAM_TURBINE_ARRAY ? 4
                            : 6))
                        * 16);
                if (preloadCursor < 169) return null;
                initializeStation(world);
                phase = 0;
            }
            if (phase == 0) {
                // Validate emptiness before claiming a coordinate. An occupied station is infrastructure BLOCKED.
                for (int budget = 0; budget < 128 && cursor < cells.size(); budget++, cursor++) {
                    Cell cell = cells.get(cursor);
                    retain(world, cell.x, cell.z);
                    if (cell.y < 0 || cell.y >= 256 || !world.isAirBlock(cell.x, cell.y, cell.z))
                        throw new IllegalStateException(
                            "FIXTURE_BLOCKED occupied/native-height position " + cell.key());
                    TestLabFixtures.track(world, cell.x, cell.y, cell.z);
                    owned.add(cell);
                }
                if (cursor < cells.size()) return null;
                phase = spillGuard.isEmpty() ? 1 : 7;
                cursor = 0;
            }
            if (phase == 7) {
                for (int budget = 0; budget < 4096 && cursor < spillGuard.size(); budget++, cursor++) {
                    Cell cell = spillGuard.get(cursor);
                    if (cell.x == stationX && cell.y == STATION_Y && cell.z == stationZ) continue;
                    if (!world.blockExists(cell.x, cell.y, cell.z) || !world.isAirBlock(cell.x, cell.y, cell.z)
                        || world.getTileEntity(cell.x, cell.y, cell.z) != null)
                        throw new IllegalStateException(
                            "FIXTURE_BLOCKED occupied declared fluid-guard position " + cell.key());
                }
                if (cursor < spillGuard.size()) return null;
                spillGuardVerified = true;
                evidence.put("fluidGuardBeforeConstruct", "PASS: entire declared volume verified empty");
                phase = 1;
            }
            if (phase == 1) {
                String before = fingerprint(world);
                ((IConstructable) machine).construct(trigger, true);
                require(before.equals(fingerprint(world)), "hintsOnly modified world");
                evidence.put("hintsOnlyEmptyWorldFingerprint", before);
                ((IConstructable) machine).construct(trigger, false);
                evidence.put("nativeConstructWorldFingerprint", fingerprint(world));
                if (machine instanceof MTEMegaSteamTurbineArray && casing > VoltageIndex.UHV) {
                    require(before.equals(evidence.get("nativeConstructWorldFingerprint")), "above-UHV turbine built");
                    evidence.put("rejectedCasingTier", casing);
                    phase = 6;
                    cursor = owned.size() - 1;
                    return null;
                }
                if (machineId == MetaTileEntityID.LARGE_GEOTHERMAL_STEAM_BOILER_NEW) {
                    // GT's ofAnyWater places sources in creative mode. Test the first check with empty water sites.
                    for (Cell cell : cells) {
                        if (world.getBlock(cell.x, cell.y, cell.z) != Blocks.water) continue;
                        drySites.add(cell);
                        world.setBlock(cell.x, cell.y, cell.z, Blocks.air, 0, 2);
                    }
                    int expected = MachineShape.of(ControllerRevision.LARGE_GEOTHERMAL_STEAM_BOILER)
                        .coordinates("main", "native:F")
                        .size();
                    evidence.put("dryWaterSites", drySites.size());
                    require(expected == 18 && drySites.size() == expected, "expected 18 native water sites");
                }
                phase = 2;
                cursor = 0;
                return null;
            }
            if (phase == 2) {
                if (rebuiltMachine() || newController) {
                    evidence.put("candidatePredicateMatrix", "OUT_OF_SCOPE: native required-port installation below");
                    phase = 3;
                    return null;
                }
                for (int budget = 0; budget < 64 && cursor < cells.size(); budget++, cursor++) {
                    Cell cell = cells.get(cursor);
                    if (!candidates.containsKey(cell.element)) inspectCandidates(world, cell);
                    if (hasHatch(candidates.get(cell.element))) shellSlots++;
                }
                if (cursor < cells.size()) return null;
                evidence.put("explicitCandidateGroups", candidates.size());
                evidence.put("hatchReplaceablePositions", shellSlots);
                phase = 3;
                return null;
            }
            if (phase == 3) {
                installRequiredPorts(world);
                if (machineId == MetaTileEntityID.STEAM_SINGULARITY_ENTANGLER_NEW) {
                    entanglerStep = EntanglerStep.STARTUP;
                    edgeStarted = elapsedTicks;
                    phase = 15;
                    return null;
                }
                if (steamComponentCase) {
                    startSteamComponentProbe(world, elapsedTicks);
                    phase = 10;
                    return null;
                }
                for (Cell site : drySites)
                    require(world.isAirBlock(site.x, site.y, site.z), "water site not empty at " + site.key());
                boolean formed = TestLabStructure.checkStructure(machine, tile);
                evidence.put("nativeCheckStructure", formed);
                if (!formed) {
                    if (newController || representative(machineId)
                        || machineId == MetaTileEntityID.ATMOSPHERIC_CENTRIFUGE
                        || machineId == MetaTileEntityID.HEAVY_STEAM_TURBINE)
                        require(false, "native constructed representative rejected: " + model.diagnoseFailure());
                    else notRun
                        .add("formation: native shape constructed; specialized port/topology fixture not supplied");
                }
                verifyPopulatedHints(world);
                if (formed && rebuiltMachine()) glassProbe(world);
                if (formed && newController) {
                    if (machineId == MetaTileEntityID.AIR_COMPRESSOR_NEW) {
                        edgeStarted = elapsedTicks;
                        phase = 12;
                        return null;
                    }
                    verifyCasingRepair(world);
                    fillDeadline = elapsedTicks + 100;
                    phase = drySites.isEmpty() ? 5 : 11;
                    return null;
                }
                if (formed && (extended || machineId == MetaTileEntityID.HEAVY_STEAM_TURBINE)) survivalProbe(world);
                if (formed && machineId == MetaTileEntityID.AIR_COMPRESSOR && extended) redstoneProbe(world);
                if (formed && !rebuiltMachine()
                    && ((representative(machineId) && machineId != MetaTileEntityID.AIR_COMPRESSOR)
                        || machineId == MetaTileEntityID.HEAVY_STEAM_TURBINE))
                    mixedTierProbe(world);
                if (formed && rebuiltMachine()) rebuiltRestProbe(world);
                if (formed && extended && !rebuiltMachine()) {
                    floor = GTSRStructureUtility.minimumCasings(shellSlots);
                    evidence.put("expectedMinimumCasings", floor);
                    evidence.put("initialMechanicalCasings", casingCount());
                    phase = 4;
                    cursor = 0;
                } else phase = 5;
                return null;
            }
            if (phase == 10) {
                if (!steamComponentProbe.tick(world, elapsedTicks)) return null;
                phase = 5;
            }
            if (phase == 11) {
                int filled = 0;
                for (Cell site : drySites)
                    if (GTUtility.isSourceWater(world.getBlock(site.x, site.y, site.z), world, site.x, site.y, site.z))
                        filled++;
                if (filled < drySites.size() && elapsedTicks < fillDeadline) return null;
                evidence.put("automaticWaterFill", filled);
                require(filled == drySites.size(), "boiler did not refill all dry sites");
                require(TestLabStructure.checkStructure(machine, tile), "filled boiler failed native recheck");
                phase = 5;
            }
            if (phase >= 12 && phase <= 14) {
                if (!observeCompressor(world, elapsedTicks)) return null;
                redstoneProbe(world);
                phase = 5;
            }
            if (phase == 15) {
                if (!observeEntangler(world, elapsedTicks)) return null;
                phase = 5;
            }
            if (phase == 4) {
                // Two cells per server tick; replacement search also has its own finite candidate budget.
                for (int budget = 0; budget < 2 && cursor < cells.size() && casingCount() > floor; budget++, cursor++) {
                    Cell cell = cells.get(cursor);
                    if (world.getTileEntity(cell.x, cell.y, cell.z) != null || world.isAirBlock(cell.x, cell.y, cell.z))
                        continue;
                    replaceCountedCasing(world, cell, true);
                }
                if (casingCount() > floor && cursor < cells.size()) return null;
                if (casingCount() != floor) notRun
                    .add("minimum boundary unreachable with available legal hatch types; actual=" + casingCount());
                else minimumBoundary(world);
                phase = 5;
                return null;
            }
            if (phase == 5) {
                if (representative(machineId) || rebuiltMachine()) checkTiers();
                if (!extended && machineId != MetaTileEntityID.HEAVY_STEAM_TURBINE)
                    optionalNotRun.add("survival/minimum-boundary: representative matrix only");
                if (!evidence.containsKey("redstone0to4and5")) {
                    evidence.put("redstone0to4and5", "NOT_RUN: air-compressor representative only");
                    optionalNotRun.add("redstone0to4and5: air-compressor representative only");
                }
                if (!evidence.containsKey("mixedTierCounterexample")) {
                    evidence.put("mixedTierCounterexample", "NOT_RUN: single-family representative matrix only");
                    optionalNotRun.add("mixed-tier: single-family representative matrix only");
                }
                evidence.put("production", "NOT_RUN: structure contract scope only");
                phase = 6;
                cursor = owned.size() - 1;
            }
        } catch (Exception | LinkageError problem) {
            String message = problem.getClass()
                .getSimpleName() + ": "
                + problem.getMessage();
            if (message.contains("FIXTURE_BLOCKED occupied") && (phase < 1 || phase == 7) && stationAttempt < 3) {
                retryEmptyStation(world);
                return null;
            }
            if (message.contains("FIXTURE_BLOCKED")) evidence.put("fixtureBlocked", message);
            else failures.add(message);
            phase = 6;
            cursor = owned.size() - 1;
        }
        if (phase == 6) {
            prepareCleanup(world);
            for (int budget = 0; budget < 128 && cursor >= 0; budget++, cursor--) {
                Cell cell = owned.get(cursor);
                clearOwned(world, cell);
            }
            if (cursor >= 0) return null;
            phase = spillGuardVerified ? 8 : 9;
            cursor = 0;
        }
        if (phase == 8) {
            for (int budget = 0; budget < 4096 && cursor < spillGuard.size(); budget++, cursor++) {
                Cell cell = spillGuard.get(cursor);
                if (world.isAirBlock(cell.x, cell.y, cell.z) && world.getTileEntity(cell.x, cell.y, cell.z) == null)
                    continue;
                cleanupFailed = true;
                spillResidues++;
                // Only observe the predeclared empty guard. Never erase an unowned block to manufacture PASS.
                if (spillResidues <= 8) evidence.put(
                    "fluidGuardResidue" + spillResidues,
                    cell.key() + " block="
                        + Block.blockRegistry.getNameForObject(world.getBlock(cell.x, cell.y, cell.z))
                        + " meta="
                        + world.getBlockMetadata(cell.x, cell.y, cell.z));
            }
            if (cursor < spillGuard.size()) return null;
            evidence
                .put("fluidGuardAfterCleanup", spillResidues == 0 ? "PASS: declared volume remains empty" : "BLOCKED");
            evidence.put("fluidGuardResidueCount", spillResidues);
            phase = 9;
        }
        if (phase == 9) {
            release();
            evidence.put("cleanup", cleanupFailed ? "BLOCKED" : "PASS");
            evidence.put("failures", failures);
            evidence.put("notRun", notRun);
            evidence.put("optionalNotRun", optionalNotRun);
            TestLabReport.Status status = cleanupFailed || evidence.containsKey("fixtureBlocked")
                ? TestLabReport.Status.BLOCKED
                : !failures.isEmpty() ? TestLabReport.Status.FAIL
                    : notRun.isEmpty() ? TestLabReport.Status.PASS : TestLabReport.Status.UNSUPPORTED;
            return new TestLabReport.Result(
                status,
                "structure_contract=" + status
                    + " case="
                    + id()
                    + " failures="
                    + failures.size()
                    + " requiredNotRun="
                    + notRun.size()
                    + " optionalNotRun="
                    + optionalNotRun.size(),
                evidence);
        }
        return null;
    }

    private void startSteamComponentProbe(WorldServer world, int elapsedTicks) {
        Block gearbox = TestLabSteamComponentProbe.verifyRegistryAndRecipes(world, evidence);
        Cell gear = cells.stream()
            .filter(
                cell -> world.getBlock(cell.x, cell.y, cell.z) == gearbox
                    && world.getBlockMetadata(cell.x, cell.y, cell.z) == 0)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("Tungstensteel KPA construction placed no GTSR gearbox"));
        // A non-structure neighbor exercises the same native notification path without changing KPA's material rules.
        Cell outside = null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            int x = stationX + side.offsetX, y = STATION_Y + side.offsetY, z = stationZ + side.offsetZ;
            if (!world.isAirBlock(x, y, z) || world.getTileEntity(x, y, z) != null
                || cells.stream()
                    .anyMatch(cell -> cell.x == x && cell.y == y && cell.z == z))
                continue;
            outside = new Cell(null, x, y, z);
            break;
        }
        if (outside == null) throw new IllegalStateException("FIXTURE_BLOCKED no free neighbor outside the KPA shape");
        TestLabFixtures.track(world, outside.x, outside.y, outside.z);
        owned.add(outside);
        steamComponentProbe = new TestLabSteamComponentProbe(
            machine,
            gearbox,
            gear.x,
            gear.y,
            gear.z,
            outside.x,
            outside.y,
            outside.z,
            elapsedTicks,
            evidence);
    }

    private void prepareCleanup(WorldServer world) {
        if (cleanupPrepared) return;
        cleanupPrepared = true;
        // Solar fills water from onPostTick even while disabled. Remove the controller first, then drain all
        // owned liquid cells in one bounded pass while the complete container walls and floor still exist.
        if (!owned.isEmpty()) clearOwned(world, owned.get(0));
        int drained = 0;
        for (Cell cell : owned) if (world.getBlock(cell.x, cell.y, cell.z)
            .getMaterial()
            .isLiquid()) {
                clearOwned(world, cell);
                drained++;
            }
        evidence.put("cleanupDrainedOwnedLiquidsBeforeWalls", drained);
    }

    private void clearOwned(WorldServer world, Cell cell) {
        try {
            world.setBlock(cell.x, cell.y, cell.z, Blocks.air, 0, 2);
            if (!world.isAirBlock(cell.x, cell.y, cell.z) || world.getTileEntity(cell.x, cell.y, cell.z) != null)
                cleanupFailed = true;
        } catch (RuntimeException | LinkageError cleanupProblem) {
            cleanupFailed = true;
            evidence.put(
                "cleanupProblem",
                cleanupProblem.getClass()
                    .getSimpleName() + ": "
                    + cleanupProblem.getMessage());
        }
    }

    private void inspectCandidates(WorldServer world, Cell cell) {
        IStructureElement.BlocksToPlace blocks = cell.element
            .getBlocksToPlace(machine, world, cell.x, cell.y, cell.z, trigger, environment);
        List<ItemStack> stacks = new ArrayList<>();
        if (blocks != null) {
            // A chain unions predicates but may expose only its concrete casing stacks. Predicate-only
            // hatch declarations are native GT205 behaviour, not a malformed candidate group.
            if (blocks.getStacks() != null) for (ItemStack stack : blocks.getStacks()) {
                require(stack != null && stack.getItem() != null, "invalid candidate at " + cell.key());
                if (stack != null && stack.getItem() != null) stacks.add(stack.copy());
            }
            if (blocks.getPredicate() != null) {
                int considered = 0;
                for (int id = 0; id < GregTechAPI.METATILEENTITIES.length; id++) {
                    Object prototype = GregTechAPI.METATILEENTITIES[id];
                    if (!(prototype instanceof gregtech.api.metatileentity.implementations.MTEHatch)
                        && !(prototype instanceof com.miaokatze.gtsr.common.machine.base.MTESteamStorageUnit)) continue;
                    if (++considered > 4096) throw new IllegalStateException("Native hatch candidate budget exceeded");
                    ItemStack candidate = new ItemStack(GregTechAPI.sBlockMachines, 1, id);
                    if (blocks.getPredicate()
                        .test(candidate) && !containsStack(stacks, candidate)) stacks.add(candidate);
                }
            }
        }
        candidates.put(cell.element, stacks);
        if (hasHatch(stacks)) {
            List<String> descriptions = cell.element.getDescription(machine);
            require(
                descriptions != null && !descriptions.isEmpty(),
                "hatch candidates without description at " + cell.key());
            if (descriptions != null) for (String description : descriptions) validateDescription(description);
        }
    }

    private static boolean containsStack(List<ItemStack> stacks, ItemStack candidate) {
        for (ItemStack stack : stacks)
            if (stack.getItem() == candidate.getItem() && stack.getItemDamage() == candidate.getItemDamage())
                return true;
        return false;
    }

    private void retryEmptyStation(WorldServer world) {
        // Preflight has not constructed anything: only our controller and verified air were claimed.
        // Release those claims, leave the occupied coordinate untouched, and inspect a separate station.
        for (Cell cell : owned) clearOwned(world, cell);
        release();
        stationAttempt++;
        stationX = 16384 + stationAttempt * 512;
        cells.clear();
        owned.clear();
        spillGuard.clear();
        plannedPieces.clear();
        candidates.clear();
        evidence.clear();
        failures.clear();
        notRun.clear();
        optionalNotRun.clear();
        tile = null;
        machine = null;
        model = null;
        cursor = 0;
        preloadCursor = 0;
        shellSlots = 0;
        phase = -1;
        cleanupPrepared = false;
        cleanupFailed = false;
        spillGuardVerified = false;
        evidence.put("stationRelocations", stationAttempt);
    }

    private int minimumShapeCells() {
        switch (machineId) {
            case AIR_COMPRESSOR:
                return 23;
            case KINETIC_PROCESSING_ARRAY:
                return 399;
            case MEGA_STEAM_TURBINE_ARRAY:
                return 19400 + 5170 * Math.min(4, Math.max(0, (height - 1) / 4));
            case STEAM_HUB_ARRAY:
                return 70 + 25 * height;
            case WATER_HUB_ARRAY:
                return 25 + 13 * height;
            default:
                return 1;
        }
    }

    private void validateDescription(String description) {
        require(
            description != null && !description.trim()
                .isEmpty(),
            "empty hatch description");
        if (description == null || !description.matches("[a-zA-Z0-9_]+(?:\\.[a-zA-Z0-9_]+){2,}")) return;
        // Native descriptions may already be display text. Keys are checked against packaged UTF-8 resources,
        // because dedicated servers need not populate StatCollector with a client's selected language.
        String domain = description.startsWith("GTSR.") || description.startsWith("gtsr.") ? "gtsr" : "gregtech";
        if ("gregtech".equals(domain)) {
            validateNativeGtDescription(description);
            return;
        }
        for (String locale : new String[] { "en_US", "zh_CN" }) {
            try {
                Map<String, String> dictionary = DescriptionResources.dictionary(domain, locale);
                String value = dictionary.get(description);
                require(
                    value != null && !value.trim()
                        .isEmpty(),
                    "missing packaged description " + domain + '/' + locale + ": " + description);
            } catch (IOException missingResource) {
                String reason = "description resources unavailable: " + missingResource.getMessage();
                if (!notRun.contains(reason)) notRun.add(reason);
            }
        }
    }

    private void validateNativeGtDescription(String description) {
        try {
            String english = DescriptionResources.dictionary("gregtech", "en_US")
                .get(description);
            String source = "packaged en_US";
            if (!hasText(english)) {
                // GT183 GTLanguageManager.writeToLangFile injects the registered English text into this fallback
                // map before choosing a user-language/config translation. Read that actual registered value.
                if (GTLanguageManager.hasGTLocalizationKey(description)) {
                    Field fallback = com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect
                        .findField(GTLanguageManager.class, "stringTranslateLanguageListFallBack");
                    english = ((Map<String, String>) fallback.get(null)).get(description);
                    source = "GTLanguageManager registered English fallback";
                }
            }
            require(
                hasText(english) && !description.equals(english),
                "missing native GT English resource/registered fallback: " + description);
            if (!hasText(english) || description.equals(english)) return;
            String chinese = DescriptionResources.dictionary("gregtech", "zh_CN")
                .get(description);
            if (!hasText(chinese)) {
                descriptionFallbacks.put(description, "zh_CN absent; " + source + ": " + english);
                evidence.put("nativeGtDescriptionFallbacks", descriptionFallbacks);
            } else if (!"packaged en_US".equals(source)) {
                descriptionFallbacks.put(description, source + ": " + english + "; packaged zh_CN exists");
                evidence.put("nativeGtDescriptionFallbacks", descriptionFallbacks);
            }
        } catch (IOException | ReflectiveOperationException unavailable) {
            String reason = "native GT description evidence unavailable: " + unavailable.getMessage();
            if (!notRun.contains(reason)) notRun.add(reason);
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim()
            .isEmpty();
    }

    private static final class DescriptionResources {

        private static final Map<String, Map<String, String>> CACHE = new LinkedHashMap<>();

        static synchronized Map<String, String> dictionary(String domain, String locale) throws IOException {
            String path = "/assets/" + domain + "/lang/" + locale + ".lang";
            Map<String, String> cached = CACHE.get(path);
            if (cached != null) return cached;
            InputStream resource = TestLabStructureContractTask.class.getResourceAsStream(path);
            if (resource == null) throw new IOException(path);
            Map<String, String> result = new LinkedHashMap<>();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(resource, StandardCharsets.UTF_8))) {
                for (String line; (line = reader.readLine()) != null;) {
                    if (line.startsWith("\uFEFF")) line = line.substring(1);
                    if (line.trim()
                        .isEmpty()
                        || line.trim()
                            .startsWith("#"))
                        continue;
                    int equals = line.indexOf('=');
                    if (equals > 0) result.put(
                        line.substring(0, equals)
                            .trim(),
                        line.substring(equals + 1));
                }
            }
            CACHE.put(path, result);
            return result;
        }
    }

    private void installRequiredPorts(WorldServer world) throws Exception {
        if (machineId == MetaTileEntityID.SINGULARITY_DRILLING_HUB) {
            // Same real metadata as TestLabDrillingTask, without its remote-node or deposit production fixture.
            int[] ids = { ItemList.Hatch_Input_HV.get(1)
                .getItemDamage(),
                ItemList.Hatch_Output_Bus_HV.get(1)
                    .getItemDamage(),
                ItemList.Hatch_Output_HV.get(1)
                    .getItemDamage() };
            for (int id : ids) if (model.install(id) == null)
                throw new IllegalStateException("required native drilling-hub hatch not installable id=" + id);
            evidence
                .put("drillingHubRequiredPorts", "HV fluid input, HV item output bus, HV fluid output; real metadata");
            return;
        }
        if (hub()) {
            MetaTileEntityID storage = switch (casing) {
                case 1 -> MetaTileEntityID.HUB_STORAGE_UNIT;
                case 2 -> MetaTileEntityID.REINFORCED_HUB_STORAGE_UNIT;
                case 3 -> MetaTileEntityID.ALUMINIUM_HUB_STORAGE_UNIT;
                case 4 -> MetaTileEntityID.STAINLESS_STEEL_HUB_STORAGE_UNIT;
                case 5 -> MetaTileEntityID.TITANIUM_HUB_STORAGE_UNIT;
                case 6 -> MetaTileEntityID.OVERPRESSURE_HUB_STORAGE_UNIT;
                default -> throw new IllegalStateException("Unexpected hub construction level " + casing);
            };
            require(model.install(storage.ID) != null, "matching hub storage unit not installable " + storage);
            evidence.put("storageUnitMeta", storage.ID);
            boolean water = machine instanceof MTEWaterHubArray;
            model.install((water ? MetaTileEntityID.WATER_HUB_INPUT_HATCH : MetaTileEntityID.STEAM_HUB_INPUT_HATCH).ID);
            model.install(
                (water ? MetaTileEntityID.WATER_HUB_OUTPUT_HATCH : MetaTileEntityID.STEAM_HUB_OUTPUT_HATCH).ID);
            ((IInventory) tile).setInventorySlotContents(
                1,
                (casing == 6 ? GTSRItemList.ReinforcedHubSingularityChip : GTSRItemList.HubSingularityChip).get(1));
            return;
        }
        // Reuse existing catalog's port requests, not its build/start/tick/thermal-fixture paths.
        MetaTileEntityID portRecipe = newController ? MetaTileEntityID.valueOf(
            ControllerRevision.byMeta(machineId.ID)
                .name())
            : machineId;
        TestLabMachineTask requestSource = new TestLabMachineTask(portRecipe, 1);
        setField(requestSource, "controller", tile);
        setField(requestSource, "multi", machine);
        setField(requestSource, "structure", model);
        method(requestSource, "prepare", WorldServer.class).invoke(requestSource, world);
        for (Object request : (List<?>) field(requestSource, "requests")) {
            int id = (int) field(request, "meta");
            IGregTechTileEntity found = model.install(id);
            if (found == null && (boolean) field(request, "required"))
                throw new IllegalStateException("required native hatch not installable id=" + id);
        }
    }

    /** Only GT's own block notifications and server ticks may change formation during this probe. */
    private boolean observeCompressor(WorldServer world, int tick) {
        int waited = tick - edgeStarted;
        if (waited > 160) throw new IllegalStateException(
            "Compressor timed out during " + (phase == 12 ? "startup" : phase == 13 ? "break" : "repair")
                + ", formed="
                + machine.mMachine
                + ", update="
                + machine.mUpdate);
        if (machine.mStartUpCheck >= 0 || machine.mUpdated
            || machine.mUpdate > 0
            || machine.mMachine != (phase != 13)) {
            quietTicks = 0;
            return false;
        }
        if (++quietTicks < 3) return false;
        quietTicks = 0;
        edgeStarted = tick;
        if (phase == 12) {
            compressorCasing = cells.stream()
                .filter(c -> Math.abs(c.x - stationX) + Math.abs(c.y - STATION_Y) + Math.abs(c.z - stationZ) == 1)
                .filter(
                    c -> world.getBlock(c.x, c.y, c.z) == GregTechAPI.sBlockCasings1
                        && world.getBlockMetadata(c.x, c.y, c.z) == 10
                        && world.getTileEntity(c.x, c.y, c.z) == null)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No adjacent bronze compressor casing"));
            evidence.put("casingRepairPosition", compressorCasing.key());
            evidence.put("startupSettleTicks", waited);
            if (!world.setBlockToAir(compressorCasing.x, compressorCasing.y, compressorCasing.z))
                throw new IllegalStateException("Compressor casing removal failed");
            phase = 13;
            return false;
        }
        Cell c = compressorCasing;
        if (phase == 13) {
            evidence.put("naturalBreakTicks", waited);
            if (!world.isAirBlock(c.x, c.y, c.z) || !world.setBlock(c.x, c.y, c.z, GregTechAPI.sBlockCasings1, 10, 3))
                throw new IllegalStateException("Compressor casing replacement failed");
            phase = 14;
            return false;
        }
        evidence.put("naturalRestoreTicks", waited);
        return true;
    }

    private void verifyPopulatedHints(WorldServer world) {
        String before = fingerprint(world);
        ((IConstructable) machine).construct(trigger, true);
        require(before.equals(fingerprint(world)), "formed hintsOnly modified world");
        evidence.put("hintsOnlyPopulatedWorldFingerprint", before);
    }

    private enum EntanglerStep {

        STARTUP(true),
        CASING_REMOVED(false),
        BUS_INSTALLED(true),
        BUS_REMOVED(false),
        CASING_RESTORED(true),
        CHISEL_REMOVED(false),
        CHISEL_RESTORED(true),
        BRONZE_FRAME(false),
        STEEL_FRAME(true);

        final boolean formed;

        EntanglerStep(boolean formed) {
            this.formed = formed;
        }
    }

    /** Prove disconnection in the actual pack: GT cannot propagate past the first six neighbours. */
    private Cell isolatedCell(WorldServer world, Predicate<Cell> matches) {
        search: for (Cell cell : cells) {
            if ((cell.x >> 4) == (stationX >> 4) && (cell.z >> 4) == (stationZ >> 4)) continue;
            if (!matches.test(cell) || world.getTileEntity(cell.x, cell.y, cell.z) != null) continue;
            for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
                int x = cell.x + side.offsetX, y = cell.y + side.offsetY, z = cell.z + side.offsetZ;
                if (GregTechAPI.isMachineBlock(world.getBlock(x, y, z), world.getBlockMetadata(x, y, z))
                    || world.getTileEntity(x, y, z) instanceof IMachineBlockUpdateable) continue search;
            }
            return cell;
        }
        throw new IllegalStateException("No isolated cross-chunk cell during " + entanglerStep);
    }

    /** No forced checks, including startup. Each edit waits for the previous GT update to drain completely. */
    private boolean observeEntangler(WorldServer world, int tick) {
        int waited = tick - edgeStarted;
        if (waited > 180) throw new IllegalStateException(
            "Entangler timed out during " + entanglerStep
                + ", formed="
                + machine.mMachine
                + ", update="
                + machine.mUpdate);
        if (machine.mStartUpCheck >= 0 || machine.mUpdated
            || machine.mUpdate > 0
            || machine.mMachine != entanglerStep.formed) {
            quietTicks = 0;
            return false;
        }
        if (++quietTicks < 3) return false;
        quietTicks = 0;
        edgeStarted = tick;
        evidence.put("naturalTicks_" + entanglerStep, waited);
        Cell cell = changedCell;
        switch (entanglerStep) {
            case STARTUP -> {
                evidence.put("nativeCheckStructure", machine.mMachine);
                verifyPopulatedHints(world);
                changedCell = isolatedCell(
                    world,
                    c -> world.getBlock(c.x, c.y, c.z) == GregTechAPI.sBlockCasings2
                        && world.getBlockMetadata(c.x, c.y, c.z) == 0);
                evidence.put("isolatedPortPosition", changedCell.key());
                removeProbeCell(world);
                entanglerStep = EntanglerStep.CASING_REMOVED;
            }
            case CASING_REMOVED -> {
                int meta = ItemList.Hatch_Output_Bus_HV.get(1)
                    .getItemDamage();
                isolatedBus = (MTEHatchOutputBus) TestLabFixtures.machine(world, cell.x, cell.y, cell.z, meta)
                    .getMetaTileEntity();
                evidence.put("isolatedBusMeta", meta);
                entanglerStep = EntanglerStep.BUS_INSTALLED;
            }
            case BUS_INSTALLED -> {
                require(machine.mOutputBusses.contains(isolatedBus), "isolated output bus not registered");
                removeProbeCell(world);
                entanglerStep = EntanglerStep.BUS_REMOVED;
            }
            case BUS_REMOVED -> {
                require(!machine.mOutputBusses.contains(isolatedBus), "removed output bus still registered");
                require(world.setBlock(cell.x, cell.y, cell.z, GregTechAPI.sBlockCasings2, 0, 3), "port not restored");
                entanglerStep = EntanglerStep.CASING_RESTORED;
            }
            case CASING_RESTORED -> {
                changedCell = isolatedCell(
                    world,
                    c -> "chisel:tyrian".equals(Block.blockRegistry.getNameForObject(world.getBlock(c.x, c.y, c.z))));
                decoration = world.getBlock(changedCell.x, changedCell.y, changedCell.z);
                decorationMeta = world.getBlockMetadata(changedCell.x, changedCell.y, changedCell.z);
                evidence.put("isolatedChiselPosition", changedCell.key());
                evidence.put(
                    "isolatedChiselBlock",
                    Block.blockRegistry.getNameForObject(decoration) + ":" + decorationMeta);
                removeProbeCell(world);
                entanglerStep = EntanglerStep.CHISEL_REMOVED;
            }
            case CHISEL_REMOVED -> {
                require(
                    world.setBlock(cell.x, cell.y, cell.z, decoration, decorationMeta, 3),
                    "decoration not restored");
                entanglerStep = EntanglerStep.CHISEL_RESTORED;
            }
            case CHISEL_RESTORED -> {
                changedCell = cells.stream()
                    .filter(c -> world.getBlock(c.x, c.y, c.z) == GregTechAPI.sBlockFrames)
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Entangler has no steel frame"));
                evidence.put("framePosition", changedCell.key());
                replaceFrame(world, Materials.Steel, Materials.Bronze);
                entanglerStep = EntanglerStep.BRONZE_FRAME;
            }
            case BRONZE_FRAME -> {
                replaceFrame(world, Materials.Bronze, Materials.Steel);
                entanglerStep = EntanglerStep.STEEL_FRAME;
            }
            case STEEL_FRAME -> {
                return true;
            }
        }
        return false;
    }

    private void removeProbeCell(WorldServer world) {
        Cell c = changedCell;
        if (!world.setBlockToAir(c.x, c.y, c.z) || !world.isAirBlock(c.x, c.y, c.z))
            throw new IllegalStateException("Failed to remove " + c.key());
    }

    private void replaceFrame(WorldServer world, Materials before, Materials after) {
        Cell c = changedCell;
        Block frames = GregTechAPI.sBlockFrames;
        if (frames.getDamageValue(world, c.x, c.y, c.z) != before.mMetaItemSubID
            || !world.setBlock(c.x, c.y, c.z, frames, after.mMetaItemSubID, 3)
            || frames.getDamageValue(world, c.x, c.y, c.z) != after.mMetaItemSubID)
            throw new IllegalStateException("Failed to change frame material at " + c.key());
    }

    private void verifyCasingRepair(WorldServer world) {
        for (Cell cell : cells) {
            Block block = world.getBlock(cell.x, cell.y, cell.z);
            if (block != GregTechAPI.sBlockCasings1 && block != GregTechAPI.sBlockCasings2) continue;
            int meta = world.getBlockMetadata(cell.x, cell.y, cell.z);
            world.setBlock(cell.x, cell.y, cell.z, Blocks.air, 0, 2);
            require(!TestLabStructure.checkStructure(machine, tile), "missing casing accepted at " + cell.key());
            world.setBlock(cell.x, cell.y, cell.z, block, meta, 2);
            require(TestLabStructure.checkStructure(machine, tile), "casing repair rejected at " + cell.key());
            evidence.put("casingRepairPosition", cell.key());
            return;
        }
        throw new IllegalStateException("No casing found for removal and repair");
    }

    private void survivalProbe(WorldServer world) throws Exception {
        if (!(machine instanceof ISurvivalConstructable)) {
            notRun.add("survivalConstruct unavailable");
            return;
        }
        List<Cell> holes = new ArrayList<>();
        for (Cell cell : cells) {
            if (world.getTileEntity(cell.x, cell.y, cell.z) != null || world.isAirBlock(cell.x, cell.y, cell.z))
                continue;
            Block block = world.getBlock(cell.x, cell.y, cell.z);
            ItemStack resource = new ItemStack(block, 1, world.getBlockMetadata(cell.x, cell.y, cell.z));
            if (resource.getItem() == null) continue;
            if (holes.size() < 2) {
                holes.add(cell);
                source.add(resource);
            }
            if (holes.size() == 2) break;
        }
        if (holes.size() != 2) {
            notRun.add("survival: fewer than two item-backed positions");
            return;
        }
        for (Cell cell : holes) world.setBlock(cell.x, cell.y, cell.z, Blocks.air, 0, 2);
        require(!TestLabStructure.checkStructure(machine, tile), "two missing structure blocks accepted");
        ISurvivalBuildEnvironment env = ISurvivalBuildEnvironment.create(source, environment.getActor());
        int first = ((ISurvivalConstructable) machine).survivalConstruct(trigger, 1, env);
        int present = 0;
        for (Cell cell : holes) if (!world.isAirBlock(cell.x, cell.y, cell.z)) present++;
        require(
            present == 1 && source.consumed == 1,
            "survival budget1 expected one block/one resource; present=" + present + " consumed=" + source.consumed);
        int second = ((ISurvivalConstructable) machine).survivalConstruct(trigger, 1, env);
        require(source.consumed == 2, "survival resume did not consume second resource: " + source.consumed);
        require(TestLabStructure.checkStructure(machine, tile), "survival resume did not restore native formation");
        evidence.put(
            "survivalBudgetResume",
            "two-missing-block repair only; not whole-machine survival build; first=" + first
                + ",second="
                + second
                + ",realResourcesConsumed="
                + source.consumed);
        int skips = 0;
        for (Cell cell : cells) if (world.getTileEntity(cell.x, cell.y, cell.z) instanceof IGregTechTileEntity) {
            String before = fingerprint(world);
            int consumed = source.consumed;
            IStructureElement.PlaceResult result = cell.element
                .survivalPlaceBlock(machine, world, cell.x, cell.y, cell.z, trigger, environment);
            require(
                result == IStructureElement.PlaceResult.SKIP && consumed == source.consumed
                    && before.equals(fingerprint(world)),
                "legal existing hatch did not SKIP without consumption/world changes at " + cell.key() + ": " + result);
            skips++;
        }
        evidence.put("legalExistingHatchSkipCount", skips);
    }

    private boolean replaceCountedCasing(WorldServer world, Cell cell, boolean preserveFormation) throws Exception {
        List<ItemStack> stacks = candidates.get(cell.element);
        if (stacks == null) return false;
        Block previous = world.getBlock(cell.x, cell.y, cell.z);
        int previousMeta = world.getBlockMetadata(cell.x, cell.y, cell.z);
        int count = casingCount();
        int attempts = 0;
        for (ItemStack stack : stacks) {
            int id = hatchId(stack);
            if (id < 0 || id == MetaTileEntityID.REDSTONE_HATCH.ID) continue;
            if (++attempts > 12) break;
            TestLabFixtures.machine(world, cell.x, cell.y, cell.z, id);
            boolean formed = TestLabStructure.checkStructure(machine, tile);
            if ((!preserveFormation || formed) && casingCount() == count - 1) return true;
            world.removeTileEntity(cell.x, cell.y, cell.z);
            world.setBlock(cell.x, cell.y, cell.z, previous, previousMeta, 2);
            TestLabStructure.checkStructure(machine, tile);
        }
        return false;
    }

    private void redstoneProbe(WorldServer world) throws Exception {
        List<Cell> replaced = new ArrayList<>();
        List<Block> blocks = new ArrayList<>();
        List<Integer> metas = new ArrayList<>();
        int initial = casingCount();
        require(TestLabStructure.checkStructure(machine, tile), "redstone zero baseline rejected");
        Object port = newController
            ? ((StructureDefinition<?>) ((MTEEnhancedMultiBlockBase<?>) machine).getStructureDefinition()).getElements()
                .get('B')
            : null;
        for (Cell cell : cells) {
            if ((newController ? cell.element != port : !hasHatch(candidates.get(cell.element)))
                || world.getTileEntity(cell.x, cell.y, cell.z) != null
                || world.isAirBlock(cell.x, cell.y, cell.z)) continue;
            replaced.add(cell);
            blocks.add(world.getBlock(cell.x, cell.y, cell.z));
            metas.add(world.getBlockMetadata(cell.x, cell.y, cell.z));
            TestLabFixtures.machine(world, cell.x, cell.y, cell.z, MetaTileEntityID.REDSTONE_HATCH.ID);
            int n = replaced.size();
            boolean formed = TestLabStructure.checkStructure(machine, tile);
            require(formed == (n <= 4), "redstone count " + n + " formation=" + formed);
            if (n <= 4)
                require(casingCount() == initial - n, "redstone hatch incorrectly counted as mechanical casing");
            if (n == 5) {
                List<?> errors = (List<?>) field(machine, "structureErrors");
                require(
                    errors.stream()
                        .filter(GTSRRedstoneHatchLimitError.class::isInstance)
                        .count() == 1,
                    "expected exactly one redstone limit error: " + errors);
                require(
                    errors.stream()
                        .anyMatch(PositionedStructureError.class::isInstance),
                    "missing location of excess redstone hatch");
                evidence.put("redstoneLimitAndPosition", true);
                break;
            }
        }
        require(replaced.size() == 5, "redstone boundary needs five shell positions");
        for (int n = replaced.size() - 1; n >= 0; n--) {
            Cell cell = replaced.get(n);
            world.removeTileEntity(cell.x, cell.y, cell.z);
            world.setBlock(cell.x, cell.y, cell.z, blocks.get(n), metas.get(n), 2);
            if (n == 4) require(TestLabStructure.checkStructure(machine, tile), "redstone 5->4 restoration rejected");
        }
        require(
            TestLabStructure.checkStructure(machine, tile) && casingCount() == initial,
            "redstone fixture restoration failed");
        evidence.put(
            "redstone0to4and5",
            "native count0..4 PASS/count5 FAIL/5to4 PASS; each hatch excluded from casing count");
    }

    private void minimumBoundary(WorldServer world) throws Exception {
        require(TestLabStructure.checkStructure(machine, tile), "minimum casing count rejected");
        evidence.put("minimumCasingPASS", casingCount());
        for (Cell cell : cells) {
            if (world.getTileEntity(cell.x, cell.y, cell.z) != null || world.isAirBlock(cell.x, cell.y, cell.z))
                continue;
            Block block = world.getBlock(cell.x, cell.y, cell.z);
            int meta = world.getBlockMetadata(cell.x, cell.y, cell.z);
            if (!replaceCountedCasing(world, cell, false)) continue;
            require(!TestLabStructure.checkStructure(machine, tile), "minimum minus one casings incorrectly formed");
            evidence.put("minimumMinusOneFAIL", casingCount());
            world.removeTileEntity(cell.x, cell.y, cell.z);
            world.setBlock(cell.x, cell.y, cell.z, block, meta, 2);
            require(TestLabStructure.checkStructure(machine, tile), "casing restoration rejected");
            evidence.put("casingRestorationPASS", casingCount());
            return;
        }
        notRun.add("minimum-minus-one: no replaceable remaining casing");
    }

    private void checkTiers() throws Exception {
        Map<String, Integer> observed = new LinkedHashMap<>();
        for (String name : new String[] { "mCasingTier", "mFrameTier", "mPipeTier", "mGearTier", "mStackCount",
            "mGlassTier", "mMaterialTier" }) {
            try {
                observed.put(name, (int) field(machine, name));
            } catch (NoSuchFieldException ignored) {}
        }
        evidence.put("nativeTiers", observed);
        int formedCasing = hub() ? HubMaterial.fromConstructionLevel(casing)
            .channel() : casing;
        int formedParts = rebuiltMachine() ? switch (pipe) {
            case 1 -> RebuiltMachineMaterials.STEEL;
            case 2 -> RebuiltMachineMaterials.ALUMINIUM;
            case 3 -> RebuiltMachineMaterials.STAINLESS_STEEL;
            case 4 -> RebuiltMachineMaterials.TITANIUM;
            case 5 -> RebuiltMachineMaterials.TUNGSTEN_STEEL;
            default -> throw new IllegalStateException("Unexpected array construction level " + pipe);
        } : hub() ? formedCasing : pipe;
        if (observed.containsKey("mCasingTier"))
            require(observed.get("mCasingTier") == formedCasing, "casing channel mismatch " + observed);
        if (observed.containsKey("mFrameTier") && !rebuiltMachine())
            require(observed.get("mFrameTier") == formedCasing, "frame must share casing channel " + observed);
        if (rebuiltMachine()) {
            int expected = GlassTier.getGlassBlockTier(projectedGlass.getLeft(), projectedGlass.getRight());
            require(observed.get("mGlassTier") == expected, "native glass tier mismatch " + observed);
            require(observed.get("mMaterialTier") == formedParts, "material channel mismatch " + observed);
            evidence.put("frameMaterial", "construction level " + pipe + " selects formed material " + formedParts);
            evidence.put(
                "minimumCasingBoundary",
                "OUT_OF_SCOPE: rebuilt fixed bodies use required blocks and explicit ports");
        }
        if (observed.containsKey("mPipeTier"))
            require(observed.get("mPipeTier") == formedParts, "pipe channel mismatch " + observed);
        if (observed.containsKey("mGearTier")) require(
            observed.get("mGearTier") == (rebuiltMachine() || hub() ? formedParts : gear),
            "gear/material channel mismatch " + observed);
        if (machine instanceof MTEMegaSteamTurbineArray)
            require(observed.get("mStackCount") == (height - 1) / 4, "one-based turbine height mismatch " + observed);
    }

    private boolean rebuiltMachine() {
        return machine instanceof MTEKineticProcessingArray || machine instanceof MTEMegaSteamTurbineArray;
    }

    private boolean hub() {
        return machine instanceof MTESteamHubArray || machine instanceof MTEWaterHubArray;
    }

    private void glassProbe(WorldServer world) {
        Object glass = ((StructureDefinition<?>) ((MTEEnhancedMultiBlockBase<?>) machine).getStructureDefinition())
            .getElements()
            .get('G');
        Cell probe = null;
        int count = 0;
        for (Cell cell : cells) {
            if (cell.element != glass) continue;
            if (world.getBlock(cell.x, cell.y, cell.z) != projectedGlass.getLeft()
                || world.getBlockMetadata(cell.x, cell.y, cell.z) != projectedGlass.getRight())
                throw new IllegalStateException("Glass placement disagrees with GT indicator at " + cell.key());
            count++;
            probe = cell;
        }
        if (probe == null) throw new IllegalStateException("Missing native G element");
        evidence.put("nativeGlassBlocks", count);
        if (pipe != 1 || height != 1 || (casing != VoltageIndex.LV && casing != VoltageIndex.HV)) return;

        // Both candidate voltages satisfy the casing. A rejection here isolates the uniform-glass requirement.
        boolean reinforced = casing == VoltageIndex.HV;
        Block same = reinforced ? GTVersionCompat.getTieredBorosilicateGlassBlock() : Blocks.glass;
        int sameMeta = reinforced ? 1 : 0;
        Block other = reinforced ? Blocks.glass : GTVersionCompat.getReinforcedGlassBlock();
        int otherMeta = reinforced ? 0 : GTVersionCompat.getReinforcedGlassMeta();
        int x = probe.x, y = probe.y, z = probe.z;
        try {
            require(world.setBlock(x, y, z, same, sameMeta, 2), "same-tier glass substitution failed");
            require(TestLabStructure.checkStructure(machine, tile), "same-tier glass rejected");
            require(
                probe.element.survivalPlaceBlock(machine, world, x, y, z, trigger, environment)
                    == IStructureElement.PlaceResult.SKIP && world.getBlock(x, y, z) == same
                    && world.getBlockMetadata(x, y, z) == sameMeta,
                "survival placement did not keep equivalent glass");
            require(world.setBlock(x, y, z, other, otherMeta, 2), "mixed-tier glass substitution failed");
            require(!TestLabStructure.checkStructure(machine, tile), "mixed HV and EV glass accepted");
            evidence.put("mixedTierCounterexample", "glass HV/EV at " + probe.key());
        } finally {
            world.setBlock(x, y, z, projectedGlass.getLeft(), projectedGlass.getRight(), 2);
            require(TestLabStructure.checkStructure(machine, tile), "glass restoration rejected");
        }
    }

    /** Use an actual moving rest block, then invoke the canonical complete checker before and after repair. */
    private void rebuiltRestProbe(WorldServer world) throws Exception {
        MachineVisualHost host = (MachineVisualHost) machine;
        MachineVisualDefinition definition = host.visualDefinition();
        MachineVisualDefinition.Cell member = definition.groups.get(0).members.get(0);
        int[] position = MachineVisualSpace.transform(host.getExtendedFacing(), member.x, member.y, member.z);
        int x = tile.getXCoord() + position[0], y = tile.getYCoord() + position[1], z = tile.getZCoord() + position[2];
        Block block = world.getBlock(x, y, z);
        int meta = world.getBlockMetadata(x, y, z);
        require(!world.isAirBlock(x, y, z), "moving rest cube missing before probe");
        world.setBlock(x, y, z, Blocks.air, 0, 2);
        boolean rejected = !TestLabStructure.checkStructure(machine, tile);
        require(rejected, "missing moving rest cube accepted by full native structure check");
        world.setBlock(x, y, z, block, meta, 2);
        boolean restored = TestLabStructure.checkStructure(machine, tile);
        require(restored, "moving rest cube restoration did not restore native formation");
        evidence.put("movingRestMissingRejected", rejected);
        evidence.put("movingRestRestoreFormed", restored);
        evidence.put("movingRestProbePosition", x + "," + y + "," + z);
        String[][] layers = definition.shapeLayers();
        frameProbe: for (int ly = 0; ly < layers.length; ly++) {
            for (int lz = 0; lz < layers[ly].length; lz++) {
                int lx = layers[ly][lz].indexOf('E');
                if (lx < 0) continue;
                int[] framePosition = MachineVisualSpace.transform(
                    host.getExtendedFacing(),
                    lx - definition.offset(0),
                    definition.offset(1) - ly,
                    lz - definition.offset(2));
                int fx = tile.getXCoord() + framePosition[0], fy = tile.getYCoord() + framePosition[1],
                    fz = tile.getZCoord() + framePosition[2];
                Block frameBlock = world.getBlock(fx, fy, fz);
                int frameMeta = world.getBlockMetadata(fx, fy, fz);
                int wrongMeta = pipe == 1 ? gregtech.api.enums.Materials.Titanium.mMetaItemSubID
                    : gregtech.api.enums.Materials.Steel.mMetaItemSubID;
                world.setBlock(fx, fy, fz, GregTechAPI.sBlockFrames, wrongMeta, 2);
                require(!TestLabStructure.checkStructure(machine, tile), "mixed material frame accepted");
                world.setBlock(fx, fy, fz, frameBlock, frameMeta, 2);
                require(TestLabStructure.checkStructure(machine, tile), "material frame restoration rejected");
                evidence.put("mixedFrameRejectedAndRestored", true);
                break frameProbe;
            }
        }
        if (machine instanceof MTEMegaSteamTurbineArray) {
            MTEMegaSteamTurbineArray turbine = (MTEMegaSteamTurbineArray) machine;
            int expected = MegaSteamTurbineStructureDef.constructExtraStacks(trigger);
            require(turbine.mStackCount == expected, "native axial extra-group mismatch");
            require(turbine.getGroupCount() == expected + 1, "native total group count mismatch");
            require(turbine.getPowerGroupCount() == expected + 2, "native power group count mismatch");
            evidence.put("nativeExtraGroups", turbine.mStackCount);
            evidence.put("nativeTotalGroups", turbine.getGroupCount());
            evidence.put("nativePowerGroups", turbine.getPowerGroupCount());
        }
    }

    private int casingCount() throws Exception {
        try {
            return (int) field(machine, "mMechanicalCasingCount");
        } catch (NoSuchFieldException ignored) {
            try {
                return (int) field(machine, "mCasingAmount");
            } catch (NoSuchFieldException missing) {
                return (int) field(machine, "mCasingCount");
            }
        }
    }

    private void mixedTierProbe(WorldServer world) throws Exception {
        int checked = 0;
        for (String channel : new String[] { "casing", "pipe", "gear" }) {
            ItemStack mixed = trigger.copy();
            int current = ChannelDataAccessor.getChannelData(mixed, channel);
            ChannelDataAccessor.setChannelData(mixed, channel, current == 1 ? 2 : 1);
            for (Cell cell : cells) {
                if (world.getTileEntity(cell.x, cell.y, cell.z) != null || world.isAirBlock(cell.x, cell.y, cell.z))
                    continue;
                Block block = world.getBlock(cell.x, cell.y, cell.z);
                int meta = world.getBlockMetadata(cell.x, cell.y, cell.z);
                IStructureElement.BlocksToPlace alternatives = cell.element
                    .getBlocksToPlace(machine, world, cell.x, cell.y, cell.z, mixed, environment);
                boolean different = false;
                if (alternatives != null && alternatives.getStacks() != null)
                    for (ItemStack stack : alternatives.getStacks()) if (stack != null && hatchId(stack) < 0
                        && stack.getItem() != null
                        && (stack.getItem() != net.minecraft.item.Item.getItemFromBlock(block)
                            || stack.getItemDamage() != meta))
                        different = true;
                if (!different) continue;
                world.setBlock(cell.x, cell.y, cell.z, Blocks.air, 0, 2);
                cell.element.placeBlock(machine, world, cell.x, cell.y, cell.z, mixed);
                boolean changed = block != world.getBlock(cell.x, cell.y, cell.z)
                    || meta != world.getBlockMetadata(cell.x, cell.y, cell.z);
                if (changed) {
                    require(
                        !TestLabStructure.checkStructure(machine, tile),
                        "mixed " + channel + " tier unexpectedly formed");
                    checked++;
                }
                world.removeTileEntity(cell.x, cell.y, cell.z);
                world.setBlock(cell.x, cell.y, cell.z, block, meta, 2);
                require(TestLabStructure.checkStructure(machine, tile), "mixed tier restoration failed for " + channel);
                if (changed) break;
            }
        }
        evidence.put("mixedTierCounterexample", "nativeSingleBlockCounterexamples=" + checked);
        if (checked == 0) notRun.add("mixed-tier: no different native material selected");
    }

    private void require(boolean condition, String message) {
        if (!condition) failures.add(message);
    }

    private String fingerprint(WorldServer world) {
        long hash = 0xcbf29ce484222325L;
        for (Cell cell : owned) {
            hash = (hash ^ Block.getIdFromBlock(world.getBlock(cell.x, cell.y, cell.z))) * 0x100000001b3L;
            hash = (hash ^ world.getBlockMetadata(cell.x, cell.y, cell.z)) * 0x100000001b3L;
            TileEntity te = world.getTileEntity(cell.x, cell.y, cell.z);
            if (te != null) {
                NBTTagCompound nbt = new NBTTagCompound();
                te.writeToNBT(nbt);
                hash = (hash ^ nbt.hashCode()) * 0x100000001b3L;
            }
        }
        return Long.toHexString(hash);
    }

    private void retain(WorldServer world, int x, int z) {
        TestLabProfileSupport.retainChunk(world, x >> 4, z >> 4, chunks, tickets);
    }

    private void release() {
        TestLabProfileSupport.releaseTickets(tickets, chunks);
    }

    @Override
    public void stop(WorldServer world) {
        // Interrupted runs remain in the fixture journal for explicit regeneration. Never clear an unclaimed block.
        if (tile != null) tile.disableWorking();
        prepareCleanup(world);
        release();
    }

    @Override
    public String debug(WorldServer world) {
        return id() + " phase=" + phase + " cursor=" + cursor + " cells=" + cells.size() + " failures=" + failures;
    }

    private static boolean hasHatch(List<ItemStack> stacks) {
        if (stacks != null) for (ItemStack stack : stacks) if (hatchId(stack) >= 0) return true;
        return false;
    }

    private static int hatchId(ItemStack stack) {
        if (stack == null || stack.getItem() != net.minecraft.item.Item.getItemFromBlock(GregTechAPI.sBlockMachines))
            return -1;
        int id = stack.getItemDamage();
        return id >= 0 && id < GregTechAPI.METATILEENTITIES.length
            && GregTechAPI.METATILEENTITIES[id] != null
            && !(GregTechAPI.METATILEENTITIES[id] instanceof MTEMultiBlockBase) ? id : -1;
    }

    private static void setField(Object owner, String name, Object value) throws Exception {
        set(owner, name, value);
    }

    private static final class Cell {

        final IStructureElement element;
        final int x, y, z;

        Cell(IStructureElement element, int x, int y, int z) {
            this.element = element;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        String key() {
            return x + "," + y + "," + z;
        }
    }

    /** Finite item-backed source: simulation cannot debit, each committed extraction is recorded. */
    private static final class CountingSource implements IItemSource {

        final List<ItemStack> inventory = new ArrayList<>();
        int consumed;

        void add(ItemStack stack) {
            inventory.add(stack.copy());
        }

        @Override
        public Map<ItemStack, Integer> take(Predicate<ItemStack> predicate, boolean simulate, int count) {
            Map<ItemStack, Integer> taken = new LinkedHashMap<>();
            for (ItemStack stack : inventory) {
                if (count <= 0) break;
                if (stack.stackSize <= 0 || !predicate.test(stack)) continue;
                int amount = Math.min(count, stack.stackSize);
                ItemStack result = stack.copy();
                result.stackSize = amount;
                taken.put(result, amount);
                count -= amount;
                if (!simulate) {
                    stack.stackSize -= amount;
                    consumed += amount;
                }
            }
            return taken.isEmpty() ? Collections.emptyMap() : taken;
        }
    }
}
