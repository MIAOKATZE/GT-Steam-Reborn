// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.terminal;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.api.UIFactory;
import com.cleanroommc.modularui.factory.GuiManager;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.miaokatze.gtsr.common.gui.MTECriticalMachineTerminalGui;
import com.miaokatze.gtsr.common.gui.SpacetimeTerminal;
import com.miaokatze.gtsr.common.gui.mui2.BoundedTerminalScreen;
import com.miaokatze.gtsr.common.gui.mui2.TcdsTerminalPanel;
import com.miaokatze.gtsr.common.gui.mui2.V9MachineUi;
import com.miaokatze.gtsr.common.gui.mui2.entanglement.EntanglementTerminalPanel;
import com.miaokatze.gtsr.common.gui.mui2.hub.HubTerminalFactory;
import com.miaokatze.gtsr.common.gui.mui2.hub.HubTerminalPanel;
import com.miaokatze.gtsr.common.gui.mui2.inventory.AggregatorConfigPanel;
import com.miaokatze.gtsr.common.gui.mui2.worker.RemoteWorkerNodePanel;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;
import com.miaokatze.gtsr.common.machine.MTECrustMatterAggregator;
import com.miaokatze.gtsr.common.machine.MTESpacetimeCalibration;
import com.miaokatze.gtsr.common.machine.base.MTERemoteWorkerNode;
import com.miaokatze.gtsr.common.machine.base.MTESingularityMachineBase;
import com.miaokatze.gtsr.common.machine.tcds.MTEThermoChemicalDenseSteamGenerator;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** A server-issued route to the same dedicated panels and real authoritative inventories/actions. */
public final class RemoteTerminalFactory implements UIFactory<RemoteTerminalGuiData> {

    private static final RemoteTerminalFactory INSTANCE = new RemoteTerminalFactory();
    private static boolean registered;

    private RemoteTerminalFactory() {}

    public static void register() {
        if (registered) return;
        registered = true;
        GuiManager.registerFactory(INSTANCE);
    }

    static boolean open(EntityPlayerMP player, MachineTerminalHistory.Entry entry) {
        if (!"ready".equals(MachineTerminalHistory.status(player, entry))) return false;
        IGregTechTileEntity base = MachineTerminalHistory.resolve(entry);
        MachineTerminalHistory.Grant grant = new MachineTerminalHistory.Grant(player, entry, base);
        boolean loom = base.getMetaTileEntity() instanceof MTECriticalMachine machine && machine.isKindSelector();
        RemoteTerminalGuiData data = new RemoteTerminalGuiData(
            player,
            entry.x,
            entry.y,
            entry.z,
            entry.dimension,
            entry.kind,
            grant,
            loom);
        if (!data.canUseRemote(player)) return false;
        Object previous = player.openContainer;
        GuiManager.open(INSTANCE, data, player);
        MachineTerminalHistory.recordOpened(player, base, previous);
        return player.openContainer != previous;
    }

    @Override
    public String getFactoryName() {
        return "gtsr:remote_machine_terminal";
    }

    @Override
    public boolean canInteractWith(EntityPlayer player, RemoteTerminalGuiData data) {
        return data.canUseRemote(player);
    }

    @Override
    public ModularPanel createPanel(RemoteTerminalGuiData data, PanelSyncManager manager, UISettings settings) {
        if (!canInteractWith(data.getPlayer(), data)) {
            settings.canInteractWith(player -> false);
            return ModularPanel.defaultPanel("remote_terminal_denied");
        }
        settings.canInteractWith(player -> data.canUseRemote(player));
        settings.customContainer(com.miaokatze.gtsr.common.gui.mui2.inventory.GuardedModularContainer::new);
        IMetaTileEntity machine = data.getTileEntity() instanceof IGregTechTileEntity base ? base.getMetaTileEntity()
            : null;
        return switch (data.terminalKind) {
            case CRITICAL -> new MTECriticalMachineTerminalGui((MTECriticalMachine) machine)
                .build(data, manager, settings);
            case CALIBRATION -> SpacetimeTerminal
                .build(data, (MTESpacetimeCalibration) machine, manager, () -> data.canUseRemote(data.getPlayer()));
            case TCDS -> TcdsTerminalPanel.build(data, (MTEThermoChemicalDenseSteamGenerator) machine, manager);
            case CLUSTER -> ModularPanel.defaultPanel("remote_terminal_denied");
            case AGGREGATOR -> AggregatorConfigPanel.build(data, (MTECrustMatterAggregator) machine, manager, settings);
            case ENTANGLEMENT -> EntanglementTerminalPanel.build(data, (MTESingularityMachineBase) machine, manager);
            case WORKER -> RemoteWorkerNodePanel.build((MTERemoteWorkerNode) machine, data, manager, settings);
            default -> HubTerminalPanel
                .build(HubTerminalFactory.forType(hubType(data.terminalKind)), data, machine, manager);
        };
    }

    private static TerminalUiType hubType(MachineTerminalHistory.Kind kind) {
        return switch (kind) {
            case STEAM_HUB -> TerminalUiType.STEAM_HUB;
            case WATER_HUB -> TerminalUiType.WATER_HUB;
            case DRILLING_HUB -> TerminalUiType.SINGULARITY_HUB;
            case CACHE_NODE -> TerminalUiType.CACHE_NODE;
            default -> throw new IllegalArgumentException("Not a hub: " + kind);
        };
    }

    @SideOnly(Side.CLIENT)
    @Override
    public ModularScreen createScreen(RemoteTerminalGuiData data, ModularPanel panel) {
        return switch (data.terminalKind) {
            case CALIBRATION -> {
                var screen = new ModularScreen("gtsr", panel);
                V9MachineUi.industrial()
                    .attachScreen(screen);
                yield screen;
            }
            case CRITICAL -> new BoundedTerminalScreen("gtsr", panel, 568, 300);
            case AGGREGATOR -> new ModularScreen("gtsr", panel);
            case ENTANGLEMENT -> new BoundedTerminalScreen("gtsr", panel, 620, 340);
            case CLUSTER -> new ModularScreen("gtsr", panel);
            case WORKER -> new ModularScreen("gtsr", panel);
            case CACHE_NODE -> new BoundedTerminalScreen("gtsr", panel, 436, 218, 9);
            case TCDS -> new BoundedTerminalScreen("gtsr", panel, 556, 282);
            default -> new BoundedTerminalScreen("gtsr", panel, 616, 304);
        };
    }

    @Override
    public void writeGuiData(RemoteTerminalGuiData data, PacketBuffer buffer) {
        buffer.writeInt(data.getX());
        buffer.writeInt(data.getY());
        buffer.writeInt(data.getZ());
        buffer.writeInt(data.targetDimension);
        buffer.writeByte(data.terminalKind.ordinal());
        buffer.writeLong(data.epoch);
        if (data.terminalKind == MachineTerminalHistory.Kind.CRITICAL) buffer.writeBoolean(data.loomController);
    }

    @Override
    public RemoteTerminalGuiData readGuiData(EntityPlayer player, PacketBuffer buffer) {
        int x = buffer.readInt(), y = buffer.readInt(), z = buffer.readInt(), dimension = buffer.readInt();
        int kind = buffer.readUnsignedByte();
        long epoch = buffer.readLong();
        if (kind >= MachineTerminalHistory.Kind.values().length)
            throw new IllegalArgumentException("Invalid remote terminal descriptor");
        MachineTerminalHistory.Kind terminal = MachineTerminalHistory.Kind.values()[kind];
        boolean loom = terminal == MachineTerminalHistory.Kind.CRITICAL && buffer.isReadable() && buffer.readBoolean();
        if (buffer.isReadable()) throw new IllegalArgumentException("Trailing remote terminal descriptor");
        // A C2S UIFactory open packet receives no grant and cannot bind server slots/actions.
        return new RemoteTerminalGuiData(player, x, y, z, dimension, terminal, null, loom, epoch);
    }
}
