// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.CenterGraphTcpFixture.require;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;

/** A barrier only. Never transport health, inventories, coordinates, effects or client expectations here. */
public final class RaidSync {

    static final String KEY = "gtsr.testlab.raid.", PILOT = "GtsrPilot", WATCH = "GtsrWatch";
    static final int TREE_RETURN = 87, TREE_REJOIN = 88, TREE_DEATH = 89, TREE_REVISIT = 90, FINISH = 255;
    private static final Map<UUID, Integer> ACK = new ConcurrentHashMap<>();
    private static SimpleNetworkWrapper channel;
    static volatile int active;
    static final String RUN = UUID.fromString(System.getProperty(KEY + "run"))
        .toString();
    static final Path RECEIPTS = Paths.get(System.getProperty(KEY + "receipts"));
    static final boolean TREE_FOCUS = "tree-focus".equals(System.getProperty(KEY + "lane"));
    static final boolean TREE = TREE_FOCUS || "tree".equals(System.getProperty(KEY + "lane"));
    static final boolean TECHNIQUES = "techniques".equals(System.getProperty(KEY + "lane"));
    static final boolean JOURNEY = TECHNIQUES && Boolean.getBoolean(KEY + "journey");
    static final boolean VERDICT = "verdict".equals(System.getProperty(KEY + "lane"));
    static final boolean RANGE = !VERDICT && !TECHNIQUES && !"boss".equals(System.getProperty(KEY + "lane"));
    static final boolean BOSS = !VERDICT && !TECHNIQUES && !"guns".equals(System.getProperty(KEY + "lane"));

    static boolean rejoin(int step) {
        return TREE && step == TREE_REJOIN || VERDICT && step == RaidVerdict.REJOIN;
    }

    private RaidSync() {}

    static void register() {
        require(RECEIPTS.isAbsolute() && Files.isDirectory(RECEIPTS), "Missing private receipts");
        channel = NetworkRegistry.INSTANCE.newSimpleChannel("GTSRRaidLab");
        channel.registerMessage(Barrier.class, Step.class, 0, Side.CLIENT);
        channel.registerMessage(Barrier.class, Step.class, 1, Side.SERVER);
        if (FMLCommonHandler.instance()
            .getSide()
            .isClient()) RaidClient.register();
        else FMLCommonHandler.instance()
            .bus()
            .register(new RaidServer());
    }

    static UUID uuid(String name) {
        require(PILOT.equals(name) || WATCH.equals(name), "Unexpected player " + name);
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
    }

    static Map<String, Object> start(String who) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("runId", RUN);
        data.put("actor", who);
        return data;
    }

    static void progress(Map<String, Object> data, int step) {
        data.put("step", step);
        CenterGraphTcpFixture.write(RECEIPTS, "progress.json", data);
    }

    static void finish(Map<String, Object> data, Throwable failure) {
        data.put("ok", failure == null);
        if (failure != null) {
            data.put("error", failure.toString());
            GTSteamReborn.LOG.error("Raid fixture failed at step {}", data.get("step"), failure);
        }
        CenterGraphTcpFixture.write(RECEIPTS, "report.json", data);
    }

    static void begin(int step, EntityPlayerMP pilot, EntityPlayerMP watch) {
        ACK.clear();
        active = step;
        channel.sendTo(new Step(step), pilot);
        channel.sendTo(new Step(step), watch);
    }

    static boolean both() {
        return ACK.size() == 2 && ACK.getOrDefault(uuid(PILOT), -1) == active
            && ACK.getOrDefault(uuid(WATCH), -1) == active;
    }

    static void acknowledge(int step) {
        channel.sendToServer(new Step(step));
    }

    public static final class Step implements IMessage {

        int step;

        public Step() {}

        Step(int step) {
            this.step = step;
        }

        @Override
        public void fromBytes(ByteBuf in) {
            step = in.readableBytes() == 1 ? in.readUnsignedByte() : 0;
        }

        @Override
        public void toBytes(ByteBuf out) {
            out.writeByte(step);
        }
    }

    public static final class Barrier implements IMessageHandler<Step, IMessage> {

        @Override
        public IMessage onMessage(Step message, MessageContext context) {
            if (context.side == Side.CLIENT) active = message.step;
            else if (message.step > 0 && message.step == active) {
                EntityPlayerMP player = context.getServerHandler().playerEntity;
                if (!(player instanceof FakePlayer)
                    && (uuid(PILOT).equals(player.getUniqueID()) || uuid(WATCH).equals(player.getUniqueID())))
                    ACK.put(player.getUniqueID(), message.step);
            }
            return null;
        }
    }
}
