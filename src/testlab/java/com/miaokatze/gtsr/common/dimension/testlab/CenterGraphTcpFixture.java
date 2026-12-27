// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.UserListOps;
import net.minecraft.server.management.UserListOpsEntry;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.items.CenterModuleItems;
import com.miaokatze.gtsr.common.machine.orecenter.CenterAdmissionFault;
import com.miaokatze.gtsr.common.machine.orecenter.CenterFixtureGeometry;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;
import com.miaokatze.gtsr.common.machine.orecenter.CenterProcess;
import com.miaokatze.gtsr.common.machine.orecenter.IdleReason;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;
import com.miaokatze.gtsr.main.GTSteamReborn;
import com.miaokatze.miaokatzecore.api.testlab.ArtifactIdentity;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.util.GTOreDictUnificator;

/** Dedicated server fixture. All edits after the two starting graphs must arrive via the production UI. */
public final class CenterGraphTcpFixture {

    static final String CASE_ID = "ore_integration_center.graph_tcp";
    static final String PREFIX = "gtsr.graphTcp.";
    static final String ORE_RULE = "^(?:rawOre|ore)(?!Tin$)(?:Copper|Iron)$";
    static final String ITEM_AUX_RULE = "minecraft:iron_ingot@0";
    static final String FLUID_AUX_RULE = "water";
    static final long FIRST = 101L, SECOND = 102L;
    static final int X = 4, Y = 100, Z = 5;

    final String runId = UUID.fromString(System.getProperty(PREFIX + "run"))
        .toString();
    final UUID actorId = UUID.fromString(System.getProperty(PREFIX + "actor"));
    final Path receiptDir = Paths.get(System.getProperty(PREFIX + "receipts"));
    private final Path ownedWorld = Paths.get(System.getProperty(PREFIX + "world"));
    private final List<Map<String, Object>> changes = new ArrayList<>();
    private MTEMineralIntegrationCenter center;
    private boolean ready, done, disabled;
    private boolean reviewBuilt, loadedModule;
    private final boolean interactive = Boolean.getBoolean(PREFIX + "interactive");
    private long revision;
    private boolean fullCenterVerified;
    private final boolean fullCenter = Boolean.getBoolean(PREFIX + "fullCenter");
    private final boolean presetLoad = Boolean.getBoolean(PREFIX + "presetLoad");
    private TestLabCenterPresetLoad workload;
    private int workloadTicks;
    private EntityPlayerMP businessActor;
    private static final UUID NON_OWNER_UUID = UUID.fromString("00000000-0000-4000-8000-0000000000fe");
    private int faultAuthStage;
    private CenterAdmissionFault liveFault1, liveFault2;
    private boolean grantedTempOp;
    private final List<Map<String, Object>> faultPacketLog = new ArrayList<>();

    static boolean requested() {
        return System.getProperty(PREFIX + "run") != null;
    }

    static void registerServer(MinecraftServer server) {
        if (requested() && server.isDedicatedServer()) {
            FMLCommonHandler.instance()
                .bus()
                .register(new CenterGraphTcpFixture());
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || done) return;
        try {
            MinecraftServer server = MinecraftServer.getServer();
            WorldServer world = server.worldServerForDimension(0);
            if (!ready) {
                verifyWorld(world, ownedWorld, runId);
                write(receiptDir, "server-ready.json", Collections.singletonMap("runId", runId));
                ready = true;
            }
            if (presetLoad) {
                tickPresetLoad(server, world);
                return;
            }
            if (faultAuthStage > 0) {
                tickFaultAuth(server, world);
                return;
            }
            if (center == null) {
                for (Object candidate : server.getConfigurationManager().playerEntityList) {
                    EntityPlayerMP actor = (EntityPlayerMP) candidate;
                    if (actorId.equals(actor.getUniqueID()) && actor.worldObj == world) {
                        businessActor = actor;
                        place(world, actor);
                        break;
                    }
                }
                return;
            }
            if (!reviewBuilt
                && (fullCenter || interactive || Files.isRegularFile(receiptDir.resolve("native-projector.png")))) {
                buildReviewWing(world);
                reviewBuilt = true;
            }
            if (reviewBuilt && !loadedModule && center.installModuleFromBus(1)) {
                require(center.installModuleFromBus(3), "Cannot install the review logistics module");
                if (fullCenter && !interactive) {
                    require(
                        center.installModuleFromBus(4) && center.installModuleFromBus(5),
                        "Cannot install two layout test logistics packs");
                }
                if (interactive)
                    require(center.installModuleFromBus(4), "Cannot install the second review logistics module");
                loadedModule = true;
            }
            if (interactive) return;
            if (fullCenter && reviewBuilt && !fullCenterVerified) {
                NBTTagCompound state = center.terminalState();
                if (world.getTotalWorldTime() % 80 == 0) {
                    Map<String, Object> status = new LinkedHashMap<>();
                    status.put("tier", state.getInteger("Tier"));
                    status.put("sectors", state.getInteger("Sectors"));
                    status.put("formed", state.getBoolean("Formed"));
                    status.put("moduleInstalled", loadedModule);
                    status.put("power", state.getLong("Power"));
                    write(receiptDir, "server-formation.json", status);
                }
                if (!loadedModule) return;
                if (state.getInteger("Sectors") != 63) return;
                require(
                    state.getBoolean("Formed") && state.getLong("Power") > 0,
                    "Tower casings did not bind the four required I/O ports and the energy hatch");
                require(state.getIntArray("Grades")[1] > 0, "Installed module is missing from the six-sector snapshot");
                fullCenterVerified = true;
                businessActor.playerNetServerHandler.setPlayerLocation(X + .5, Y, Z - 2.5, 0, 0);
                write(receiptDir, "server-full-ready.json", Collections.singletonMap("sectors", 63));
            }
            long current = center.graphRevision();
            if (current == revision) return;
            revision = current;
            List<CenterGraph> graphs = center.graphSnapshot();
            require(graphs.size() == 2, "Expected two live graphs");
            CenterGraph edited = graphs.get(0).id == FIRST ? graphs.get(0) : graphs.get(1);
            require(edited.id == FIRST, "Edited graph lost its identity");
            require(!edited.nodes.isEmpty(), "Edited graph lost its linear steps");
            CenterGraph.Node firstStep = edited.nodes.get(0);
            Map<String, Object> change = new LinkedHashMap<>();
            change.put("revision", revision);
            change.put("first", graphs.get(0).id);
            change.put("enabled", edited.enabled);
            change.put("rules", edited.rules());
            change.put("itemAux", firstStep.itemAuxWhitelist());
            change.put("fluidAux", firstStep.fluidAuxWhitelist());
            changes.add(change);
            write(receiptDir, "server-progress.json", change);
            if (!edited.enabled) disabled = true;
            if (!disabled || !edited.enabled
                || graphs.get(0).id != SECOND
                || !edited.rules()
                    .equals(Collections.singletonList(ORE_RULE))
                || !firstStep.itemAuxWhitelist()
                    .equals(Collections.singletonList(ITEM_AUX_RULE))
                || !firstStep.fluidAuxWhitelist()
                    .equals(Collections.singletonList(FLUID_AUX_RULE)))
                return;
            NBTTagCompound checkpoint = new NBTTagCompound();
            center.saveNBTData(checkpoint);
            NBTTagList saved = checkpoint.getTagList("CenterGraphs", 10);
            require(
                saved.tagCount() == 2 && CenterGraph.load(saved.getCompoundTagAt(0)).id == SECOND
                    && CenterGraph.load(saved.getCompoundTagAt(1))
                        .save()
                        .equals(edited.save()),
                "Graph order or edits absent from NBT");
            beginFaultAuth(world);
        } catch (Exception failure) {
            done = true;
            restoreFaultAuthState(MinecraftServer.getServer());
            if (workload != null) try {
                workload.stop(
                    MinecraftServer.getServer()
                        .worldServerForDimension(0));
            } catch (RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
            }
            GTSteamReborn.LOG.error("Ore center dedicated graph fixture failed", failure);
            Map<String, Object> status = report(runId, "FAIL");
            status.put("error", failure.toString());
            status.put("changes", changes);
            write(receiptDir, "server-checks.json", status);
        }
    }

    private void tickPresetLoad(MinecraftServer server, WorldServer world) {
        if (workload == null) {
            for (Object candidate : server.getConfigurationManager().playerEntityList) {
                EntityPlayerMP actor = (EntityPlayerMP) candidate;
                if (!actorId.equals(actor.getUniqueID()) || actor.worldObj != world) continue;
                require(!actor.canCommandSenderUseCommand(2, "miaotest"), "Business actor is OP2");
                workload = new TestLabCenterPresetLoad();
                workload.startTcp(world, actor, receiptDir);
                break;
            }
            return;
        }
        require(workloadTicks < workload.timeoutTicks(), "Preset load timed out: " + workload.debug(world));
        TestLabReport.Result result = workload.tick(world, ++workloadTicks);
        if (result == null) return;
        workload.stop(world);
        Map<String, Object> status = report(runId, "PASS");
        status.put("actorOp", false);
        status.put("preset", result.details);
        write(receiptDir, "server-checks.json", status);
        done = true;
    }

    static void verifyWorld(WorldServer world, Path ownedWorld, String runId) throws IOException {
        Path actual = world.getSaveHandler()
            .getWorldDirectory()
            .toPath()
            .toRealPath();
        Path expected = ownedWorld.toRealPath();
        require(
            actual.equals(expected) && expected.getFileName()
                .toString()
                .equals("MiaoHost-" + runId),
            "Wrong server save");
        String marker = new String(
            Files.readAllBytes(actual.resolve(".miaotest-host-owner.json")),
            StandardCharsets.UTF_8);
        require(
            runId.equals(
                new JsonParser().parse(marker)
                    .getAsJsonObject()
                    .get("runId")
                    .getAsString()),
            "Wrong fixture marker");
    }

    private void place(WorldServer world, EntityPlayerMP actor) {
        require(!actor.canCommandSenderUseCommand(2, "gtsrtest"), "Business actor must not be OP2");
        world.theChunkProviderServer.loadChunk(X >> 4, Z >> 4);
        for (int x = X - 2; x <= X + 2; x++) for (int z = Z - 3; z <= Z + 2; z++) {
            world.setBlock(x, Y - 1, z, Blocks.stone);
        }
        int id = GTSRItemList.OreIntegrationCenter.get(1)
            .getItemDamage();
        int baseType = GregTechAPI.METATILEENTITIES[id].getTileEntityBaseType();
        world.setBlock(X, Y, Z, GregTechAPI.sBlockMachines, baseType, 3);
        TileEntity tile = world.getTileEntity(X, Y, Z);
        require(tile instanceof IGregTechTileEntity, "GT tile placement failed");
        IGregTechTileEntity gt = (IGregTechTileEntity) tile;
        gt.setInitialValuesAsNBT(null, (short) id);
        gt.setOwnerName(actor.getCommandSenderName());
        gt.setOwnerUuid(actorId);
        gt.setFrontFacing(ForgeDirection.NORTH);
        gt.disableWorking();
        center = (MTEMineralIntegrationCenter) gt.getMetaTileEntity();
        actor.inventory.setInventorySlotContents(actor.inventory.currentItem, GTSRItemList.HubTerminal.get(1));
        actor.inventory.setInventorySlotContents(9, GTOreDictUnificator.get(OrePrefixes.rawOre, Materials.Copper, 24));
        actor.playerNetServerHandler.setPlayerLocation(X + .5, Y, Z - 2.5, 0, 0);
        List<CenterGraph.Node> nodes = Arrays.asList(
            new CenterGraph.Node(CenterProcess.CRUSHER, 1),
            new CenterGraph.Node(CenterProcess.WASHER, 2),
            new CenterGraph.Node(CenterProcess.CRUSHER, 3),
            new CenterGraph.Node(CenterProcess.CENTRIFUGE, 4),
            new CenterGraph.Node(CenterProcess.SMELTING, CenterGraph.BUS));
        require(
            center.setGraphs(
                Arrays.asList(
                    new CenterGraph(FIRST, "铜矿加工审阅", 4, true, Collections.singletonList("rawOreCopper"), nodes),
                    new CenterGraph(
                        SECOND,
                        "备用图谱",
                        4,
                        true,
                        Collections.singletonList("rawOreCopper"),
                        Collections.singletonList(new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.BUS))))),
            "Unable to seed graphs");
        revision = center.graphRevision();
        world.markBlockForUpdate(X, Y, Z);
        write(receiptDir, "server-progress.json", Collections.singletonMap("revision", revision));
    }

    private void buildReviewWing(WorldServer world) {
        boolean full = fullCenter;
        Set<Long> chunks = new HashSet<>();
        for (int[] block : full ? CenterFixtureGeometry.fullCenter() : CenterFixtureGeometry.oneSector()) {
            int x = (X + block[0]) >> 4, z = (Z + block[2]) >> 4;
            if (chunks.add(((long) x << 32) | (z & 0xffffffffL))) world.theChunkProviderServer.loadChunk(x, z);
        }
        ItemStack trigger = new ItemStack(com.gtnewhorizon.structurelib.StructureLibAPI.getDefaultHologramItem(), 2);
        if (full) com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor
            .setChannelData(trigger, "ore_center_sectors", 6);
        center.construct(trigger, false);
        // Exercise ordinary casing on the controller level, the beam above it, and the rear of the wall.
        IGregTechTileEntity input = placeReviewPort(world, -1, 0, 0, ItemList.Hatch_Input_Bus_LV);
        placeReviewPort(world, 1, 0, 0, ItemList.Hatch_Output_Bus_LV);
        IGregTechTileEntity fluid = placeReviewPort(world, 0, 1, 0, ItemList.Hatch_Input_IV);
        placeReviewPort(world, 0, 0, 1, ItemList.Hatch_Output_LV);
        placeReviewPort(world, 5, 0, 0, ItemList.Hatch_Energy_LV);
        input.setInventorySlotContents(0, CenterModuleItems.stack(CenterModule.CRUSHER, 1));
        input.setInventorySlotContents(1, CenterModuleItems.stack(CenterModule.WASHER, 1));
        input.setInventorySlotContents(2, CenterModuleItems.stack(CenterModule.SPEED, 1));
        ItemStack logistics = CenterModuleItems.stack(CenterModule.LOGISTICS, 1);
        logistics.stackSize = interactive || fullCenter ? 3 : 1;
        input.setInventorySlotContents(3, logistics);
        ((gregtech.api.metatileentity.implementations.MTEHatchInput) fluid.getMetaTileEntity())
            .fill(ForgeDirection.UNKNOWN, FluidRegistry.getFluidStack("water", 8000), true);
    }

    private static IGregTechTileEntity placeReviewPort(WorldServer world, int x, int y, int z, ItemList type) {
        int id = type.get(1)
            .getItemDamage();
        require(
            world.getBlock(X + x, Y + y, Z + z) == (x == 5 ? GregTechAPI.sBlockCasings3 : GregTechAPI.sBlockCasings2)
                && world.getBlockMetadata(X + x, Y + y, Z + z) == (x == 5 ? 10 : 0),
            "Fixture must replace an actual authored casing");
        world.setBlock(
            X + x,
            Y + y,
            Z + z,
            GregTechAPI.sBlockMachines,
            GregTechAPI.METATILEENTITIES[id].getTileEntityBaseType(),
            3);
        IGregTechTileEntity tile = (IGregTechTileEntity) world.getTileEntity(X + x, Y + y, Z + z);
        tile.setInitialValuesAsNBT(null, (short) id);
        tile.setFrontFacing(ForgeDirection.NORTH);
        return tile;
    }

    private void beginFaultAuth(WorldServer world) throws ReflectiveOperationException {
        require(businessActor != null && center != null, "Missing actor or center for live C2S fault-auth checks");
        String sanitized = CenterAdmissionFault.sanitizeSummaryCode(
            "java.lang.IllegalStateException: secret_token\n\tat com.example.Secret.run(Secret.java:42)");
        require(
            sanitized != null && !sanitized.contains("IllegalStateException") && !sanitized.contains("Secret.java"),
            "Sanitized fault summary leaked raw stacktrace: " + sanitized);
        liveFault1 = CenterAdmissionFault.createActive(
            CenterAdmissionFault.FaultStage.WINDOW_CLOSE,
            center.batchSequence(),
            world.getTotalWorldTime(),
            false,
            Collections.emptyList(),
            sanitized);
        setLiveFault(liveFault1);
        setCenterOwner(NON_OWNER_UUID, "OtherOwner");
        require(
            !businessActor.canCommandSenderUseCommand(2, "gtsrfault"),
            "Business actor must be non-OP before non-owner fault test");
        faultPacketLog.clear();
        writeFaultStep(1, "CLEAR_FAULT", liveFault1.faultId, "status.fault_unauthorized", true, true);
        faultAuthStage = 1;
    }

    private void tickFaultAuth(MinecraftServer server, WorldServer world) throws Exception {
        Path ack = receiptDir.resolve("fault-ack-" + faultAuthStage + ".json");
        if (!Files.isRegularFile(ack)) return;
        switch (faultAuthStage) {
            case 1 -> {
                require(getLiveFault() == liveFault1, "Non-OP non-owner CLEAR_FAULT packet cleared quarantined fault");
                recordFaultCheck("non_op_non_owner_clear", "CLEAR_FAULT", "status.fault_unauthorized", true);
                setCenterOwner(actorId, businessActor.getCommandSenderName());
                writeFaultStep(2, "CLEAR_FAULT", UUID.randomUUID(), "status.fault_mismatch_id", true, false);
                faultAuthStage = 2;
            }
            case 2 -> {
                require(getLiveFault() == liveFault1, "Mismatched faultId CLEAR_FAULT packet cleared fault");
                recordFaultCheck("owner_mismatched_id_clear", "CLEAR_FAULT", "status.fault_mismatch_id", true);
                writeFaultStep(3, "CLEAR_FAULT", liveFault1.faultId, "status.fault_cleared", false, false);
                faultAuthStage = 3;
            }
            case 3 -> {
                require(getLiveFault() == null, "Owner exact-ID CLEAR_FAULT packet did not clear fault");
                recordFaultCheck("owner_exact_id_clear", "CLEAR_FAULT", "status.fault_cleared", false);
                writeFaultStep(4, "CLEAR_FAULT", liveFault1.faultId, "status.fault_none", false, false);
                faultAuthStage = 4;
            }
            case 4 -> {
                require(getLiveFault() == null, "Single-use CLEAR_FAULT replay mutated fault state");
                recordFaultCheck("single_use_replay_clear", "CLEAR_FAULT", "status.fault_none", false);
                CenterAdmissionFault.FaultEntry debt = new CenterAdmissionFault.FaultEntry(
                    "ME_BUS",
                    "tcp-fixture",
                    "rawOreCopper",
                    4L,
                    0L,
                    0L,
                    false);
                liveFault2 = CenterAdmissionFault.createActive(
                    CenterAdmissionFault.FaultStage.OUTPUT_COMMIT,
                    center.batchSequence(),
                    world.getTotalWorldTime(),
                    true,
                    Collections.singletonList(debt),
                    "gtsr.orecenter.fault.output_commit");
                setLiveFault(liveFault2);
                setCenterOwner(NON_OWNER_UUID, "OtherOwner");
                setTempOp(server, true);
                writeFaultStep(5, "CLEAR_FAULT", liveFault2.faultId, "status.fault_debt_writeoff", true, false);
                faultAuthStage = 5;
            }
            case 5 -> {
                require(getLiveFault() == liveFault2, "CLEAR_FAULT bypassed unresolved-debt writeoff requirement");
                recordFaultCheck("op_non_owner_debt_clear_rejected", "CLEAR_FAULT", "status.fault_debt_writeoff", true);
                writeFaultStep(6, "WRITEOFF_FAULT", liveFault2.faultId, "status.fault_written_off", false, false);
                faultAuthStage = 6;
            }
            case 6 -> {
                require(getLiveFault() == null, "OP non-owner WRITEOFF_FAULT packet did not resolve debt fault");
                recordFaultCheck("op_non_owner_writeoff", "WRITEOFF_FAULT", "status.fault_written_off", false);
                writeFaultStep(7, "WRITEOFF_FAULT", liveFault2.faultId, "status.fault_none", false, false);
                faultAuthStage = 7;
            }
            case 7 -> {
                require(getLiveFault() == null, "Single-use WRITEOFF_FAULT replay mutated fault state");
                recordFaultCheck("single_use_replay_writeoff", "WRITEOFF_FAULT", "status.fault_none", false);
                restoreFaultAuthState(server);
                Map<String, Object> status = report(runId, "PASS");
                verifyParityChecks(businessActor, status);
                status.put("faultAuthVerified", true);
                status.put("liveFaultPacketChecks", faultPacketLog);
                status.put("actorUuid", actorId.toString());
                status.put("actorOp", false);
                status.put("savedGraphOrder", Arrays.asList(SECOND, FIRST));
                status.put("changes", changes);
                write(receiptDir, "server-checks.json", status);
                faultAuthStage = 0;
                done = true;
            }
            default -> throw new IllegalStateException("Unexpected faultAuthStage " + faultAuthStage);
        }
    }

    private void setLiveFault(CenterAdmissionFault fault) throws ReflectiveOperationException {
        TestLabReflect.set(center, "admissionFault", fault);
        center.getBaseMetaTileEntity()
            .markDirty();
    }

    private CenterAdmissionFault getLiveFault() throws ReflectiveOperationException {
        return (CenterAdmissionFault) TestLabReflect.field(center, "admissionFault");
    }

    private void setCenterOwner(UUID ownerUuid, String ownerName) {
        IGregTechTileEntity te = center.getBaseMetaTileEntity();
        te.setOwnerUuid(ownerUuid);
        te.setOwnerName(ownerName);
        te.markDirty();
    }

    private void setTempOp(MinecraftServer server, boolean grant) {
        UserListOps ops = server.getConfigurationManager()
            .func_152603_m();
        GameProfile profile = businessActor.getGameProfile();
        if (grant) {
            ops.func_152687_a(new UserListOpsEntry(profile, 2));
            grantedTempOp = true;
            require(businessActor.canCommandSenderUseCommand(2, "gtsrfault"), "Failed to grant temporary OP2");
        } else if (grantedTempOp) {
            ops.func_152684_c(profile);
            grantedTempOp = false;
            require(!businessActor.canCommandSenderUseCommand(2, "gtsrfault"), "Failed to revoke temporary OP2");
        }
    }

    private void restoreFaultAuthState(MinecraftServer server) {
        if (server != null && businessActor != null && grantedTempOp) {
            try {
                setTempOp(server, false);
            } catch (RuntimeException ignored) {}
        }
        if (center != null && businessActor != null) {
            try {
                setCenterOwner(actorId, businessActor.getCommandSenderName());
                setLiveFault(null);
            } catch (Exception ignored) {}
        }
    }

    private void writeFaultStep(int step, String action, UUID faultId, String expectStatus, boolean expectFaultActive,
        boolean verifyBanner) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("step", step);
        payload.put("action", action);
        payload.put("faultId", faultId.toString());
        payload.put("expectStatus", expectStatus);
        payload.put("expectFaultActive", expectFaultActive);
        payload.put("verifyBanner", verifyBanner);
        write(receiptDir, "fault-step-" + step + ".json", payload);
    }

    private void recordFaultCheck(String name, String action, String expectedStatus, boolean serverQuarantined) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("case", name);
        row.put("action", action);
        row.put("expectedStatus", expectedStatus);
        row.put("serverStillQuarantined", serverQuarantined);
        faultPacketLog.add(row);
    }

    private void verifyParityChecks(EntityPlayerMP actor, Map<String, Object> status) {
        require(actor != null && center != null, "Missing actor or center for parity checks");
        require(center.canEditGraphs(actor), "Owner actor lost graph/fault edit authorization");

        // IdleReason, HANDOFF, and batch-mode server parity.
        IdleReason idle = center.idleReason();
        require(idle != null && IdleReason.fromName(idle.name()) == idle, "IdleReason enum parity failed: " + idle);
        CenterGraph handoffGraph = new CenterGraph(
            999L,
            "handoff-parity",
            1,
            true,
            Collections.singletonList("rawOreCopper"),
            Collections.singletonList(new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.HANDOFF)));
        CenterGraph reloadedHandoff = CenterGraph.load(handoffGraph.save());
        require(
            reloadedHandoff != null && reloadedHandoff.nodes.get(0).next == CenterGraph.HANDOFF,
            "CenterGraph.HANDOFF did not round-trip through NBT");
        boolean batchSupported = center.supportsBatchMode();
        boolean batchBefore = center.isBatchModeEnabled();
        center.setBatchMode(!batchBefore);
        boolean batchToggled = center.isBatchModeEnabled();
        center.setBatchMode(batchBefore);
        require(!batchSupported || batchToggled != batchBefore, "Batch mode toggle did not update server state");

        status.put("idleReasonParity", idle.name());
        status.put("handoffParity", CenterGraph.HANDOFF);
        status.put("batchModeParity", batchSupported);
    }

    static void require(boolean condition, String failure) {
        if (!condition) throw new IllegalStateException(failure);
    }

    static Map<String, Object> report(String runId, String status) {
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("runId", runId);
        report.put("status", status);
        Map<String, Object> artifacts = new LinkedHashMap<>();
        artifacts.put(
            "gtsr",
            ArtifactIdentity.capture(CenterGraphTcpFixture.class)
                .asMap());
        artifacts.put(
            "miaokatzecore",
            ArtifactIdentity.capture(ArtifactIdentity.class)
                .asMap());
        report.put("artifacts", artifacts);
        return report;
    }

    static void write(Path dir, String name, Map<String, ?> data) {
        try {
            Path temp = Files.createTempFile(dir, name, ".tmp");
            Files.write(
                temp,
                new Gson().toJson(data)
                    .getBytes(StandardCharsets.UTF_8));
            Files.move(temp, dir.resolve(name), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failure) {
            throw new IllegalStateException("Unable to write " + name, failure);
        }
    }
}
