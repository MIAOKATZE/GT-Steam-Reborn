// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.
package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.structurelib.CommonProxy;
import com.gtnewhorizon.structurelib.StructureLib;
import com.gtnewhorizon.structurelib.alignment.constructable.ConstructableUtility;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.item.ItemConstructableTrigger;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure.Frame;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure.Shape;

import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Four-direction native projector and alignment regression, using the existing detached contract bootstrap. */
final class CenterFacingFixture {

    private static final ForgeDirection[] DIRECTIONS = { ForgeDirection.NORTH, ForgeDirection.EAST,
        ForgeDirection.SOUTH, ForgeDirection.WEST };
    private static int failures;

    static void run() throws Exception {
        failures = 0;
        Map<String, Object> report = new LinkedHashMap<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        Object originalProxy = field(StructureLib.class, "proxy").get(null);
        Set<Class<?>> dummyWorlds = (Set<Class<?>>) field(GregTechAPI.class, "dummyWorlds").get(null);
        boolean alreadyDummy = dummyWorlds.contains(SparseWorld.class);
        Object oldClientUse = field(ConstructableUtility.class, "clientSideLastUse").get(null);
        Map<?, ?> originalUses = new HashMap<>((Map<?, ?>) field(ConstructableUtility.class, "lastUse").get(null));
        CaptureProxy capture = (CaptureProxy) unsafe.allocateInstance(CaptureProxy.class);
        capture.hints = new LinkedHashMap<>();
        field(StructureLib.class, "proxy").set(null, capture);
        GregTechAPI.addDummyWorld(SparseWorld.class);
        try {
            ItemStack trigger = new ItemStack(new ItemConstructableTrigger(), 1);
            for (String mode : new String[] { "placement-direction", "base-setter", "wrench", "alignment-fresh",
                "alignment-after-north" }) {
                for (ForgeDirection requested : DIRECTIONS) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("mode", mode);
                    row.put("requested", requested.name());
                    rows.add(row);
                    try {
                        exercise(mode, requested, trigger, capture, row);
                    } catch (Throwable error) {
                        row.put("status", "BLOCKED");
                        row.put("error", error.toString());
                        row.put(
                            "errorStack",
                            java.util.Arrays.stream(error.getStackTrace())
                                .limit(10)
                                .map(Object::toString)
                                .collect(java.util.stream.Collectors.toList()));
                    }
                }
            }
        } finally {
            field(StructureLib.class, "proxy").set(null, originalProxy);
            if (!alreadyDummy) dummyWorlds.remove(SparseWorld.class);
            field(ConstructableUtility.class, "clientSideLastUse").set(null, oldClientUse);
            Map uses = (Map) field(ConstructableUtility.class, "lastUse").get(null);
            uses.clear();
            uses.putAll(originalUses);
        }
        long blocked = rows.stream()
            .filter(r -> "BLOCKED".equals(r.get("status")))
            .count();
        report.put("status", blocked > 0 ? "BLOCKED" : failures > 0 ? "FAIL" : "PASS");
        report.put("mode", "native-structure-regression");
        report.put(
            "productionSource",
            CenterStructure.class.getProtectionDomain()
                .getCodeSource()
                .getLocation()
                .toString());
        report.put(
            "gtSource",
            BaseMetaTileEntity.class.getProtectionDomain()
                .getCodeSource()
                .getLocation()
                .toString());
        report.put(
            "structureLibSource",
            ExtendedFacing.class.getProtectionDomain()
                .getCodeSource()
                .getLocation()
                .toString());
        report.put("rows", rows);
        report.put("failures", failures);
        report.put(
            "coordinateFailures",
            rows.stream()
                .filter(r -> "FAIL".equals(r.get("coordinateStatus")))
                .count());
        report.put(
            "stateDivergences",
            rows.stream()
                .filter(r -> Boolean.FALSE.equals(r.get("stateConsistent")))
                .count());
        report.put(
            "nbtDirectionLosses",
            rows.stream()
                .filter(r -> Boolean.FALSE.equals(r.get("nbtRetainsRequestedDirection")))
                .count());
        report.put("blocked", blocked);
        report.put("javaVersion", System.getProperty("java.version"));
        report.put(
            "boundary",
            "Detached sparse world; native GT setters, native projector dispatch, real hint API arguments and setBlock data. Dummy-world registration suppresses network transport only. No Minecraft, GL, packets, disk IO or full registry/material validation.");
        String json = new com.google.gson.GsonBuilder().setPrettyPrinting()
            .create()
            .toJson(report);
        String reportPath = System.getProperty("gtsr.centerFacingReport");
        if (reportPath != null) {
            Path target = Paths.get(reportPath);
            Files.createDirectories(target.getParent());
            Files.write(target, json.getBytes(StandardCharsets.UTF_8));
        }
        System.out.println(json);
        if (blocked > 0 || failures > 0)
            throw new AssertionError("Facing diagnostic failures=" + failures + " blocked=" + blocked);
    }

    private static void exercise(String mode, ForgeDirection requested, ItemStack trigger, CaptureProxy capture,
        Map<String, Object> row) throws Exception {
        SparseWorld world = world();
        set(world, "chunkProvider", world.chunks);
        set(world, "worldAccesses", new ArrayList<>());
        set(world, "playerEntities", new ArrayList<>());
        Constructor<MTEMineralIntegrationCenter> constructor = MTEMineralIntegrationCenter.class
            .getDeclaredConstructor(String.class);
        constructor.setAccessible(true);
        MTEMineralIntegrationCenter machine = constructor.newInstance("center_facing_diagnostic");
        BaseMetaTileEntity tile = new BaseMetaTileEntity();
        tile.setWorldObj(world);
        tile.xCoord = 37;
        tile.yCoord = 32;
        tile.zCoord = -45;
        machine.setBaseMetaTileEntity(tile);
        world.tiles.put(key(tile.xCoord, tile.yCoord, tile.zCoord), tile);
        world.cells.put(key(tile.xCoord, tile.yCoord, tile.zCoord), new Cell(GregTechAPI.sBlockMachines, 0));
        row.put("before", state(machine, tile));
        if ("placement-direction".equals(mode)) {
            ClientActor placer = (ClientActor) unsafe.allocateInstance(ClientActor.class);
            placer.rotationPitch = 0;
            placer.rotationYaw = requested == ForgeDirection.NORTH ? 0
                : requested == ForgeDirection.EAST ? 90 : requested == ForgeDirection.SOUTH ? 180 : 270;
            ForgeDirection selected = gregtech.api.metatileentity.BaseTileEntity
                .getSideForPlayerPlacing(placer, ForgeDirection.UP, tile.getValidFacings());
            row.put("nativePlacementDirection", selected.name());
            row.put(
                "placementScope",
                "Native ItemMachines direction-selection and base setter sequence; not full block/item lifecycle");
            tile.setFrontFacing(selected);
        } else if ("base-setter".equals(mode)) tile.setFrontFacing(requested);
        else if ("wrench".equals(mode)) {
            boolean accepted = machine.onWrenchRightClick(tile.getFrontFacing(), requested, null, 0, 0, 0, null);
            row.put("operationAccepted", accepted);
        } else {
            if ("alignment-after-north".equals(mode)) tile.setFrontFacing(ForgeDirection.NORTH);
            row.put("operationAccepted", machine.toolSetExtendedFacing(ExtendedFacing.of(requested)));
        }
        row.put("after", state(machine, tile));
        Map<String, Cell> expected = expected(world, tile, requested);
        row.put("expectedCount", expected.size());
        row.put("expectedCoordinateSha256", digest(expected));
        row.put("expectedSamples", samples(expected));
        ClientActor client = (ClientActor) unsafe.allocateInstance(ClientActor.class);
        client.worldObj = world;
        client.capabilities = new PlayerCapabilities();
        capture.player = client;
        capture.hints.clear();
        capture.starts = capture.ends = 0;
        set(world, "isRemote", true);
        boolean clientResult;
        try {
            clientResult = ConstructableUtility
                .handle(trigger, client, world, tile.xCoord, tile.yCoord, tile.zCoord, 2);
        } finally {
            set(world, "isRemote", false);
        }
        row.put("clientReturn", clientResult);
        row.put("hintGroups", capture.starts + "/" + capture.ends);
        row.put("hintCount", capture.hints.size());
        row.put("hintCoordinateSha256", digest(capture.hints));
        row.put("hintSamples", samples(capture.hints));
        boolean hintsMatch = compare(expected, capture.hints, row, "hints");
        row.put("hintApiCalled", !capture.hints.isEmpty());
        ServerActor server = (ServerActor) unsafe.allocateInstance(ServerActor.class);
        server.worldObj = world;
        server.capabilities = new PlayerCapabilities();
        server.capabilities.isCreativeMode = true;
        ((Map<?, ?>) field(ConstructableUtility.class, "lastUse").get(null)).clear();
        int beforeWrites = world.writes;
        row.put(
            "serverReturn",
            ConstructableUtility.handle(trigger, server, world, tile.xCoord, tile.yCoord, tile.zCoord, 2));
        Map<String, Cell> actual = new HashMap<>(world.cells);
        actual.remove(key(tile.xCoord, tile.yCoord, tile.zCoord));
        row.put("blockWrites", world.writes - beforeWrites);
        row.put("blockCount", actual.size());
        row.put("blockCoordinateSha256", digest(actual));
        row.put("blockSamples", samples(actual));
        boolean blocksMatch = compare(expected, actual, row, "blocks");
        row.put("afterConstruction", state(machine, tile));
        net.minecraft.nbt.NBTTagCompound nbt = new net.minecraft.nbt.NBTTagCompound();
        machine.saveNBTData(nbt);
        machine.loadNBTData(nbt);
        row.put("afterMteNbtRoundtrip", state(machine, tile));
        row.put("nbtScope", "MTE save/load on unchanged base; no vanilla chunk or disk restart");
        boolean coordinatesMatch = hintsMatch && blocksMatch
            && !expected.isEmpty()
            && !capture.hints.isEmpty()
            && world.writes > beforeWrites
            && !Boolean.FALSE.equals(row.get("operationAccepted"));
        Map<String, Object> after = (Map<String, Object>) row.get("after");
        boolean stateConsistent = requested.name()
            .equals(after.get("base"))
            && requested.name()
                .equals(after.get("extendedDirection"))
            && requested.name()
                .equals(after.get("frame"));
        boolean nbtRetained = machine.getExtendedFacing()
            .getDirection() == requested;
        row.put("coordinateStatus", coordinatesMatch ? "PASS" : "FAIL");
        row.put("stateConsistent", stateConsistent);
        row.put("nbtRetainsRequestedDirection", nbtRetained);
        boolean match = coordinatesMatch && stateConsistent && nbtRetained;
        row.put("status", match ? "PASS" : "FAIL");
        if (!match) failures++;
    }

    private static Map<String, Object> state(MTEMineralIntegrationCenter machine, BaseMetaTileEntity tile) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put(
            "base",
            tile.getFrontFacing()
                .name());
        value.put(
            "extended",
            machine.getExtendedFacing()
                .toString());
        value.put(
            "extendedDirection",
            machine.getExtendedFacing()
                .getDirection()
                .name());
        value.put("frame", new Frame(tile).facing.name());
        value.put(
            "visualDirection",
            machine.visualFacing()
                .getDirection()
                .name());
        value.put("canAccessData", tile.canAccessData());
        return value;
    }

    private static Map<String, Cell> expected(SparseWorld world, BaseMetaTileEntity tile, ForgeDirection direction) {
        Map<String, Cell> result = new LinkedHashMap<>();
        ExtendedFacing nativeFacing = ExtendedFacing.of(direction);
        int[] out = new int[3];
        for (String name : new String[] { "tower-service-0", "outer-0" }) {
            Shape piece = CenterStructure.optionalShape(name);
            for (int i = 0; i < piece.count(); i++) {
                nativeFacing.getWorldOffset(new int[] { -piece.x[i], -(piece.y[i] - 2), piece.z[i] + 19 }, out);
                int x = tile.xCoord + out[0], y = tile.yCoord + out[1], z = tile.zCoord + out[2];
                if (y < 0 || y >= world.getHeight()) continue;
                if (x == tile.xCoord && y == tile.yCoord && z == tile.zCoord) continue;
                result.put(key(x, y, z), new Cell(piece.block(i), piece.metadata(i)));
            }
        }
        return result;
    }

    private static boolean compare(Map<String, Cell> expected, Map<String, Cell> actual, Map<String, Object> row,
        String label) {
        int missing = 0, extra = 0, wrongMaterial = 0;
        List<String> differences = new ArrayList<>();
        for (Map.Entry<String, Cell> e : expected.entrySet()) {
            Cell got = actual.get(e.getKey());
            if (got == null) {
                missing++;
                if (differences.size() < 3) differences.add("missing " + e.getKey());
            } else if (got.block() != e.getValue()
                .block() || got.meta()
                    != e.getValue()
                        .meta())
                wrongMaterial++;
        }
        for (String p : actual.keySet()) if (!expected.containsKey(p)) {
            extra++;
            if (differences.size() < 3) differences.add("extra " + p);
        }
        row.put(label + "Missing", missing);
        row.put(label + "Extra", extra);
        row.put(label + "WrongMaterial", wrongMaterial);
        row.put(label + "Differences", differences);
        return missing == 0 && extra == 0 && wrongMaterial == 0;
    }

    private static List<String> samples(Map<String, Cell> cells) {
        return cells.keySet()
            .stream()
            .sorted()
            .limit(3)
            .collect(java.util.stream.Collectors.toList());
    }

    private static String digest(Map<String, Cell> cells) throws Exception {
        java.security.MessageDigest sha = java.security.MessageDigest.getInstance("SHA-256");
        for (String position : new java.util.TreeSet<>(cells.keySet())) {
            Cell cell = cells.get(position);
            String value = position + "|"
                + Block.blockRegistry.getNameForObject(cell.block())
                + "|"
                + cell.meta()
                + "\n";
            sha.update(value.getBytes(StandardCharsets.UTF_8));
        }
        StringBuilder text = new StringBuilder();
        for (byte value : sha.digest()) text.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
        return text.toString();
    }

    private static final class CaptureProxy extends CommonProxy {

        Map<String, Cell> hints;
        EntityPlayer player;
        int starts, ends;

        @Override
        public boolean isCurrentPlayer(EntityPlayer candidate) {
            return candidate == player;
        }

        @Override
        public void hintParticle(World world, int x, int y, int z, Block block, int meta) {
            hints.put(key(x, y, z), new Cell(block, meta));
        }

        @Override
        public void startHinting(World world) {
            starts++;
        }

        @Override
        public void endHinting(World world) {
            ends++;
        }
    }

    private static final class ClientActor extends EntityPlayer {

        private ClientActor() {
            super(null, null);
        }

        @Override
        public void addChatMessage(IChatComponent message) {}

        @Override
        public boolean canCommandSenderUseCommand(int level, String command) {
            return false;
        }

        @Override
        public ChunkCoordinates getPlayerCoordinates() {
            return new ChunkCoordinates(37, 32, -45);
        }
    }

    private static final class ServerActor extends EntityPlayerMP {

        private ServerActor() {
            super(null, null, null, null);
        }

        @Override
        public boolean isSneaking() {
            return true;
        }

        @Override
        public void addChatMessage(IChatComponent message) {}
    }
}
