// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.EnumConnectionState;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.NetworkManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ItemInWorldManager;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.network.ModularNetwork;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.value.sync.ModularSyncManager;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.google.common.collect.ImmutableMap;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.gui.mui2.Mui2ServerActions;
import com.miaokatze.gtsr.common.gui.mui2.Mui2TerminalRoutes;
import com.miaokatze.gtsr.common.gui.mui2.TcdsTerminalFactory;
import com.miaokatze.gtsr.common.gui.mui2.TcdsTerminalPanel;
import com.miaokatze.gtsr.common.gui.mui2.entanglement.EntanglementTerminalFactory;
import com.miaokatze.gtsr.common.gui.mui2.entanglement.EntanglementTerminalPanel;
import com.miaokatze.gtsr.common.gui.mui2.hub.HubTerminalFactory;
import com.miaokatze.gtsr.common.gui.mui2.hub.HubTerminalSession;
import com.miaokatze.gtsr.common.items.HubTerminal;
import com.miaokatze.gtsr.common.machine.MTESteamHubArray;
import com.miaokatze.gtsr.common.machine.MTEWaterHubArray;
import com.miaokatze.gtsr.common.machine.base.IHubCacheNode;
import com.miaokatze.gtsr.common.terminal.TestLabMachineHistoryOpen;
import com.miaokatze.gtsr.common.util.HubBindingUtil;
import com.mojang.authlib.GameProfile;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.CommonMetaTileEntity;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;

/** Exercise the native dedicated-server open path using real GT tiles and a scoped, socketless player. */
final class TestLabNativeTerminalOpen implements TestLabTask {

    static final String ID = "ui.native_terminal_open";
    private static final String TITLE = "手持终端专服开窗与关闭";
    private static final List<MetaTileEntityID> CONTROLLERS = Arrays.asList(
        MetaTileEntityID.TCDS_CONTROLLER,
        MetaTileEntityID.STEAM_SINGULARITY_ENTANGLER,
        MetaTileEntityID.CRITICAL_SINGULARITY_COMPRESSOR,
        MetaTileEntityID.STEAM_HUB_ARRAY,
        MetaTileEntityID.WATER_HUB_ARRAY,
        MetaTileEntityID.SINGULARITY_DRILLING_HUB);

    private final Map<MetaTileEntityID, IGregTechTileEntity> machines = new LinkedHashMap<>();
    private final List<Map<String, Object>> checks = new ArrayList<>();
    private Iterator<Map.Entry<MetaTileEntityID, IGregTechTileEntity>> targets;
    private EntityPlayerMP actor;
    private EmbeddedChannel channel;
    private boolean historyQueued, historyFinished;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return TITLE;
    }

    @Override
    public int timeoutTicks() {
        return 80;
    }

    @Override
    public boolean requiresFixtureChunks() {
        return false;
    }

    @Override
    public void start(WorldServer world, int x, int y, int z) {
        MinecraftServer server = MinecraftServer.getServer();
        require(
            server.isDedicatedServer() && world.provider instanceof TestLabWorldProvider
                && server.getConfigurationManager().playerEntityList.isEmpty(),
            "Expected an empty dedicated Testlab server");
        require(
            Mui2TerminalRoutes.tcdsTerminal && Mui2TerminalRoutes.cacheHubTerminal
                && Mui2TerminalRoutes.singularityHubTerminal
                && Mui2TerminalRoutes.cacheNodeEditor,
            "The test requires the enabled MUI2 routes for TCDS, hubs and cache nodes");
        actor = new EntityPlayerMP(
            server,
            world,
            new GameProfile(TestLabFixtures.OWNER, "GTSR Test Lab"),
            new ItemInWorldManager(world));
        actor.dimension = world.provider.dimensionId;
        actor.inventory.setInventorySlotContents(0, GTSRItemList.HubTerminal.get(1));
        NetworkManager connection = new NetworkManager(false);
        actor.playerNetServerHandler = new NetHandlerPlayServer(server, connection, actor);
        channel = new EmbeddedChannel(connection);
        connection.setConnectionState(EnumConnectionState.PLAY);

        List<MetaTileEntityID> ids = new ArrayList<>(CONTROLLERS);
        ids.addAll(TestLabUiTerminalCatalog.CACHE_NODES);
        for (int i = 0; i < ids.size(); i++) {
            int blockX = x + 1 + i % 8;
            int blockZ = z + 1 + i / 8;
            require(world.isAirBlock(blockX, y, blockZ), "Occupied terminal Testlab station");
            MetaTileEntityID id = ids.get(i);
            IGregTechTileEntity tile = TestLabFixtures.machine(world, blockX, y, blockZ, id.ID);
            machines.put(id, tile);
            if (tile.getMetaTileEntity() instanceof IHubCacheNode node) loadBinding(tile, node);
        }
        targets = machines.entrySet()
            .iterator();
    }

    private void loadBinding(IGregTechTileEntity tile, IHubCacheNode node) {
        String type = MTESteamHubArray.steamNodeType(node);
        IGregTechTileEntity hub = machines.get(MetaTileEntityID.STEAM_HUB_ARRAY);
        if (type.isEmpty()) {
            type = MTEWaterHubArray.waterNodeType(node);
            hub = machines.get(MetaTileEntityID.WATER_HUB_ARRAY);
        }
        require(!type.isEmpty(), "No native hub type for cache node " + tile.getMetaTileID());
        NBTTagCompound hubPos = HubBindingUtil.createHubPosTag(
            hub.getXCoord(),
            hub.getYCoord(),
            hub.getZCoord(),
            hub.getWorld().provider.dimensionId,
            type,
            false);
        NBTTagCompound saved = new NBTTagCompound();
        tile.getMetaTileEntity()
            .saveNBTData(saved);
        saved.setTag("gtsr.hubPos", hubPos);
        saved.setBoolean("gtsr.singularity_consumed", true);
        tile.getMetaTileEntity()
            .loadNBTData(saved);
        require(node.isBoundToHub(), "Cache node did not load its hub binding");
    }

    @Override
    public TestLabReport.Result tick(WorldServer world, int elapsedTicks) {
        // Let GT reach its native interaction-ready tick, then honor MUI2's one open per player per tick.
        if (elapsedTicks <= 2) return null;
        if (targets.hasNext()) {
            Map.Entry<MetaTileEntityID, IGregTechTileEntity> target = targets.next();
            openMachine(world, target.getKey(), target.getValue());
            return null;
        }
        if (!historyQueued) {
            historyQueued = true;
            enqueueHistory();
            return null;
        }
        if (!historyFinished) return null;
        boolean passed = checks.size() == machines.size() + 1 && checks.stream()
            .allMatch(check -> Boolean.TRUE.equals(check.get("passed")));
        return new TestLabReport.Result(
            passed ? TestLabReport.Status.PASS : TestLabReport.Status.FAIL,
            passed ? "Native MUI2 windows opened, initialized their server sync handlers and disposed"
                : "One or more dedicated server windows failed to open, sync or close",
            ImmutableMap.of("checks", checks, "actor", "EntityPlayerMP with scoped EmbeddedChannel"));
    }

    private void openMachine(WorldServer world, MetaTileEntityID id, IGregTechTileEntity tile) {
        int x = tile.getXCoord(), y = tile.getYCoord(), z = tile.getZCoord();
        actor.setPosition(x + 0.5, y + 0.5, z - 0.5);
        var players = MinecraftServer.getServer()
            .getConfigurationManager().playerEntityList;
        require(players.isEmpty(), "Terminal test requires an otherwise empty server");
        players.add(actor);
        try {
            switch (id) {
                case TCDS_CONTROLLER -> checkWindow(
                    id.name(),
                    TcdsTerminalFactory.PANEL_NAME,
                    TcdsTerminalPanel.SYNC_KEY,
                    tile,
                    () -> clickController(tile));
                case STEAM_SINGULARITY_ENTANGLER, CRITICAL_SINGULARITY_COMPRESSOR -> checkWindow(
                    id.name(),
                    EntanglementTerminalFactory.PANEL_NAME,
                    EntanglementTerminalPanel.SYNC_KEY,
                    tile,
                    () -> clickController(tile));
                case STEAM_HUB_ARRAY, WATER_HUB_ARRAY, SINGULARITY_DRILLING_HUB -> checkWindow(
                    id.name(),
                    HubTerminalFactory.PANEL_NAME,
                    HubTerminalSession.SYNC_KEY,
                    tile,
                    () -> clickController(tile));
                default -> checkWindow(id.name(), "cache_node_editor", HubTerminalSession.SYNC_KEY, tile, () -> {
                    ItemStack held = actor.getHeldItem();
                    require(
                        ((HubTerminal) held.getItem())
                            .onItemUse(held, actor, world, x, y, z, ForgeDirection.NORTH.ordinal(), 0.5f, 0.5f, 0.5f),
                        "Cache-node click declined");
                });
            }
        } finally {
            players.remove(actor);
        }
    }

    private void clickController(IGregTechTileEntity tile) {
        require(
            ((CommonMetaTileEntity) tile.getMetaTileEntity())
                .onRightclick(tile, actor, ForgeDirection.NORTH, 0.5f, 0.5f, 0.5f),
            "Controller click declined");
    }

    private void enqueueHistory() {
        EntityPlayerMP player = actor;
        var players = MinecraftServer.getServer()
            .getConfigurationManager().playerEntityList;
        // Player liveness must span the native deferred authority check, without registering at a world tick.
        Mui2ServerActions.enqueue(() -> { if (actor == player && players.isEmpty()) players.add(player); });
        try {
            TestLabMachineHistoryOpen.enqueue(
                player,
                open -> checkWindow("history", TestLabMachineHistoryOpen.PANEL, "machine_history", null, open));
        } finally {
            Mui2ServerActions.enqueue(() -> {
                players.remove(player);
                historyFinished = true;
                if (checks.size() == machines.size()) checks.add(
                    ImmutableMap
                        .of("target", "history", "passed", false, "error", "Deferred history opener not invoked"));
            });
        }
    }

    private void checkWindow(String target, String panelName, String syncKey, IGregTechTileEntity tile, Runnable open) {
        Map<String, Object> check = new LinkedHashMap<>();
        check.put("target", target);
        checks.add(check);
        ModularSyncManager sync = null;
        try {
            require(actor.openContainer == actor.inventoryContainer, "Previous container remains open");
            open.run();
            if (!(actor.openContainer instanceof ModularContainer container))
                throw new IllegalStateException("Native route did not install a ModularContainer");
            sync = container.getSyncManager();
            PanelSyncManager panel = sync.getMainPSM();
            check.put("panel", panel.getPanelName());
            check.put("windowId", container.windowId);
            require(
                container.windowId > 0 && !sync.isClient() && sync.isOpen() && panelName.equals(panel.getPanelName()),
                "Unexpected native server panel " + panel.getPanelName());
            require(container.canInteractWith(actor), "Installed container denied its opener");
            if (tile != null) require(
                container.getGuiData() instanceof PosGuiData data && data.getTileEntity() == tile,
                "The container did not retain the opened GT tile");
            SyncHandler<?> handler = panel.findSyncHandlerNullable(syncKey, 0);
            require(handler != null && handler.isValid(), "Missing active sync handler " + syncKey);
            check.put(
                "sync",
                handler.getClass()
                    .getName());
            container.detectAndSendChanges();
        } catch (RuntimeException | LinkageError error) {
            TestLabUiTask.recordError(check, "openError", error);
        } finally {
            try {
                ModularNetwork.SERVER.closeAll(actor, false);
                require(
                    actor.openContainer == actor.inventoryContainer && (sync == null || sync.isDisposed()),
                    "Native close did not restore the inventory and dispose its sync manager");
                check.put("closed", true);
            } catch (RuntimeException | LinkageError error) {
                TestLabUiTask.recordError(check, "closeError", error);
            }
        }
        check.put("passed", !check.containsKey("openError") && !check.containsKey("closeError"));
    }

    @Override
    public void stop(WorldServer world) {
        try {
            if (actor != null) {
                MinecraftServer.getServer()
                    .getConfigurationManager().playerEntityList.remove(actor);
                ModularNetwork.SERVER.onPlayerLeave(actor);
            }
        } finally {
            actor = null;
            if (channel != null) {
                channel.close();
                Object packet;
                while ((packet = channel.readOutbound()) != null) ReferenceCountUtil.release(packet);
                channel = null;
            }
            for (IGregTechTileEntity tile : machines.values()) {
                int x = tile.getXCoord(), y = tile.getYCoord(), z = tile.getZCoord();
                if (world.getTileEntity(x, y, z) != (TileEntity) tile) continue;
                if (tile.getMetaTileEntity() instanceof IHubCacheNode) TestLabFixtures.unbindNode(tile);
                world.removeTileEntity(x, y, z);
                world.setBlockToAir(x, y, z);
                require(world.isAirBlock(x, y, z), "Owned terminal fixture remained after cleanup");
            }
            machines.clear();
        }
    }

    private static void require(boolean reached, String failure) {
        if (!reached) throw new IllegalStateException(failure);
    }
}
