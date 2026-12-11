// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.ForgeChunkManager;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.google.gson.GsonBuilder;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.common.Loader;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Shared assertions, JSON/NBT IO, hashing, and client profile utilities for TestLab fixtures. */
final class TestLabProfileSupport {

    private TestLabProfileSupport() {}

    static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    static double num(Object value) {
        return ((Number) value).doubleValue();
    }

    static void write(Path path, Object value) throws Exception {
        Files.write(
            path,
            new GsonBuilder().setPrettyPrinting()
                .create()
                .toJson(value)
                .getBytes(StandardCharsets.UTF_8));
    }

    static void writeAtomicNbt(File file, NBTTagCompound tag) throws IOException {
        Files.createDirectories(
            file.getParentFile()
                .toPath());
        File temp = new File(file.getParentFile(), file.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            CompressedStreamTools.writeCompressed(tag, out);
        }
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    static String sha(Path path) throws Exception {
        try (InputStream in = Files.newInputStream(path)) {
            return sha(in);
        }
    }

    static String sha(InputStream in) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[65536];
        for (int n; (n = in.read(buffer)) > 0;) digest.update(buffer, 0, n);
        StringBuilder out = new StringBuilder(64);
        for (byte b : digest.digest()) out.append(String.format("%02x", b & 0xff));
        return out.toString();
    }

    static String classHash(Class<?> type) throws Exception {
        try (InputStream stream = type.getResourceAsStream(
            "/" + type.getName()
                .replace('.', '/') + ".class")) {
            return sha(stream);
        }
    }

    static NBTTagCompound position(IGregTechTileEntity tile) {
        NBTTagCompound pos = new NBTTagCompound();
        pos.setInteger("x", tile.getXCoord());
        pos.setInteger("y", tile.getYCoord());
        pos.setInteger("z", tile.getZCoord());
        pos.setInteger("metaId", tile.getMetaTileID());
        return pos;
    }

    static NBTTagCompound position(TileEntity tile) {
        NBTTagCompound pos = new NBTTagCompound();
        pos.setInteger("x", tile.xCoord);
        pos.setInteger("y", tile.yCoord);
        pos.setInteger("z", tile.zCoord);
        return pos;
    }

    static Set<Path> sparkProfiles(Path configDir) throws Exception {
        Set<Path> result = new LinkedHashSet<Path>();
        if (Files.isDirectory(configDir)) {
            try (DirectoryStream<Path> paths = Files.newDirectoryStream(configDir, "profile-*.sparkprofile")) {
                for (Path p : paths) result.add(p.toAbsolutePath());
            }
        }
        return result;
    }

    static void spark(Object mc, String command) throws Exception {
        Object handler = TestLabReflect
            .field(TestLabReflect.type("net.minecraftforge.client.ClientCommandHandler"), "instance");
        Object player = TestLabReflect.field(mc, "thePlayer|field_71439_g");
        Object accepted = TestLabReflect.call(handler, "executeCommand|func_71556_a", player, command);
        require(accepted instanceof Number && ((Number) accepted).intValue() > 0, "Client command refused: " + command);
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    static void launchFlatWorld(Object mc, long seed, Path save, String title) throws Exception {
        Object settings = TestLabReflect.type("net.minecraft.world.WorldSettings")
            .getConstructor(
                long.class,
                TestLabReflect.type("net.minecraft.world.WorldSettings$GameType"),
                boolean.class,
                boolean.class,
                TestLabReflect.type("net.minecraft.world.WorldType"))
            .newInstance(
                seed,
                Enum.valueOf((Class) TestLabReflect.type("net.minecraft.world.WorldSettings$GameType"), "SURVIVAL"),
                false,
                false,
                TestLabReflect.field(TestLabReflect.type("net.minecraft.world.WorldType"), "FLAT|field_77138_c"));
        TestLabReflect.call(
            mc,
            "launchIntegratedServer|func_71371_a",
            save.getFileName()
                .toString(),
            title,
            settings);
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    static void forceReflectiveChunks(Object world, Collection<?> chunks, List<Object> tickets, int maxTickets,
        String runId) throws Exception {
        Object mods = TestLabReflect.call(
            TestLabReflect.call(TestLabReflect.type("cpw.mods.fml.common.Loader"), "instance"),
            "getIndexedModList");
        Object mod = TestLabReflect.call(TestLabReflect.call(mods, "get", "gtsr"), "getMod");
        Object normal = Enum
            .valueOf((Class) TestLabReflect.type("net.minecraftforge.common.ForgeChunkManager$Type"), "NORMAL");
        Object ticket = null;
        int remaining = 0;
        for (Object item : chunks) {
            if (remaining == 0) {
                require(tickets.size() < maxTickets, "Bounded owned retention tickets");
                ticket = TestLabReflect.call(
                    TestLabReflect.type("net.minecraftforge.common.ForgeChunkManager"),
                    "requestTicket",
                    mod,
                    world,
                    normal);
                require(ticket != null, "No owned Forge retention ticket");
                tickets.add(ticket);
                remaining = ((Number) TestLabReflect.call(ticket, "getMaxChunkListDepth")).intValue();
                require(remaining > 0, "Zero ticket capacity");
                Object data = TestLabReflect.call(ticket, "getModData");
                TestLabReflect.call(data, "setString|func_74778_a", "OwnerType", "TestLabTransient");
                TestLabReflect.call(data, "setString|func_74778_a", "profileRunId", runId);
            }
            int x;
            int z;
            Object pair;
            if (item instanceof String) {
                String[] parts = ((String) item).split(",");
                x = Integer.parseInt(parts[0]);
                z = Integer.parseInt(parts[1]);
                pair = TestLabReflect.type("net.minecraft.world.ChunkCoordIntPair")
                    .getConstructor(int.class, int.class)
                    .newInstance(x, z);
            } else {
                x = ((Number) TestLabReflect.field(item, "chunkXPos|field_77276_a")).intValue();
                z = ((Number) TestLabReflect.field(item, "chunkZPos|field_77275_b")).intValue();
                pair = item;
            }
            TestLabReflect.call(
                TestLabReflect.type("com.miaokatze.gtsr.common.dimension.testlab.TestLabFixtures"),
                "requireChunk",
                world,
                x,
                z);
            TestLabReflect
                .call(TestLabReflect.type("net.minecraftforge.common.ForgeChunkManager"), "forceChunk", ticket, pair);
            remaining--;
        }
    }

    static List<IWidget> widgets(IWidget root) {
        List<IWidget> list = new ArrayList<>();
        list.add(root);
        for (IWidget child : root.getChildren()) list.addAll(widgets(child));
        return list;
    }

    static ForgeChunkManager.Ticket newTransientTicket(WorldServer world) {
        Object mod = Loader.instance()
            .getIndexedModList()
            .get(GTSteamReborn.MODID)
            .getMod();
        ForgeChunkManager.Ticket ticket = ForgeChunkManager.requestTicket(mod, world, ForgeChunkManager.Type.NORMAL);
        require(ticket != null, "Failed to allocate TestLab transient chunk ticket");
        ticket.getModData()
            .setString("OwnerType", "TestLabTransient");
        return ticket;
    }

    static void retainChunk(WorldServer world, int chunkX, int chunkZ, Set<ChunkCoordIntPair> chunks,
        List<ForgeChunkManager.Ticket> tickets) {
        ChunkCoordIntPair chunk = new ChunkCoordIntPair(chunkX, chunkZ);
        if (chunks != null && !chunks.add(chunk)) return;
        for (ForgeChunkManager.Ticket ticket : tickets) if (ticket.getChunkList()
            .contains(chunk)) return;
        ForgeChunkManager.Ticket ticket = tickets.isEmpty() ? null : tickets.get(tickets.size() - 1);
        if (ticket == null || ticket.getChunkListDepth() > 0 && ticket.getChunkList()
            .size() >= ticket.getChunkListDepth()) {
            ticket = newTransientTicket(world);
            tickets.add(ticket);
        }
        ForgeChunkManager.forceChunk(ticket, chunk);
        require(
            ticket.getChunkList()
                .contains(chunk),
            "FIXTURE_BLOCKED ticket failed to retain " + chunkX + ',' + chunkZ);
        TestLabFixtures.requireChunk(world, chunkX, chunkZ);
    }

    static void releaseTickets(List<ForgeChunkManager.Ticket> tickets, Set<ChunkCoordIntPair> chunks) {
        for (ForgeChunkManager.Ticket ticket : tickets) TestLabRuntime.releaseOwnedTicket(ticket);
        tickets.clear();
        if (chunks != null) chunks.clear();
    }
}
