// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;

import com.cleanroommc.modularui.api.UIFactory;
import com.cleanroommc.modularui.factory.GuiManager;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.miaokatze.gtsr.common.gui.mui2.V9MachineUi;
import com.miaokatze.gtsr.common.items.HubTerminal;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;
import com.miaokatze.gtsr.common.machine.MTEDecayWarehouse;
import com.miaokatze.gtsr.common.machine.MTEFluidFuelReactor;
import com.miaokatze.gtsr.common.machine.MTEIsotopeSource;
import com.miaokatze.gtsr.common.machine.MTESpacetimeCalibration;
import com.miaokatze.gtsr.common.terminal.TerminalServerSessions;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** A distinct, synced native MUI2 route for the handheld terminal, independent of GT's controller GUI. */
public final class CriticalMachineTerminalFactory implements UIFactory<PosGuiData> {

    private static final CriticalMachineTerminalFactory INSTANCE = new CriticalMachineTerminalFactory();
    private static boolean registered;

    private CriticalMachineTerminalFactory() {}

    /** Called while the common HubTerminal item is constructed on both physical sides. */
    public static void register() {
        if (!registered) {
            GuiManager.registerFactory(INSTANCE);
            registered = true;
        }
    }

    public static boolean open(EntityPlayer player, IGregTechTileEntity base) {
        if (!(player instanceof EntityPlayerMP serverPlayer) || base == null || base.getWorld() != player.worldObj)
            return false;
        PosGuiData data = new PosGuiData(player, base.getXCoord(), base.getYCoord(), base.getZCoord());
        if (data.getTileEntity() != base || !INSTANCE.canInteractWith(player, data) || !hasTerminal(player))
            return false;
        Object previousContainer = player.openContainer;
        GuiManager.open(INSTANCE, data, serverPlayer);
        com.miaokatze.gtsr.common.terminal.MachineTerminalHistory.recordOpened(player, base, previousContainer);
        return true;
    }

    private static boolean hasTerminal(EntityPlayer player) {
        ItemStack held = player.getHeldItem();
        return held != null && held.getItem() instanceof HubTerminal;
    }

    public static boolean usesIndustrialTerminal(Object controller) {
        return controller instanceof MTEDecayWarehouse || controller instanceof MTEIsotopeSource
            || controller instanceof MTEFluidFuelReactor
            || controller instanceof MTESpacetimeCalibration;
    }

    private static Object machine(PosGuiData data) {
        TileEntity tile = data.getTileEntity();
        return tile != null && !tile.isInvalid() && tile instanceof IGregTechTileEntity base && base.canAccessData()
            ? base.getMetaTileEntity()
            : null;
    }

    @Override
    public String getFactoryName() {
        return "gtsr:critical_terminal";
    }

    @Override
    public boolean canInteractWith(EntityPlayer player, PosGuiData data) {
        if (!TerminalServerSessions.canInspectLocalPosition(player, data, 64)) return false;
        Object controller = machine(data);
        if (controller instanceof MTECriticalMachine critical)
            return (data.getWorld().isRemote || hasTerminal(player)) && critical.getCriticalState()
                .canUse(player);
        return usesIndustrialTerminal(controller) && (data.getWorld().isRemote
            || hasTerminal(player) && ((IGregTechTileEntity) data.getTileEntity()).isUseableByPlayer(player));
    }

    @Override
    public ModularPanel createPanel(PosGuiData data, PanelSyncManager manager, UISettings settings) {
        // MUI2 also accepts client-requested open packets: validate coordinates before any tile lookup.
        if (!canInteractWith(data.getPlayer(), data) || !data.getWorld().isRemote && !hasTerminal(data.getPlayer())) {
            settings.canInteractWith(player -> false);
            return ModularPanel.defaultPanel("critical_terminal_denied");
        }
        Object controller = machine(data);
        settings.canInteractWith(player -> canInteractWith(player, data) && machine(data) == controller);
        if (controller instanceof MTECriticalMachine critical)
            return new MTECriticalMachineTerminalGui(critical).build(data, manager, settings);
        if (controller instanceof MTEDecayWarehouse warehouse) return DecayWarehouseTerminal.build(warehouse, manager);
        if (controller instanceof MTESpacetimeCalibration calibration) return SpacetimeTerminal.build(
            data,
            calibration,
            manager,
            () -> canInteractWith(data.getPlayer(), data) && machine(data) == controller);
        return IsotopeTerminal
            .build(controller, manager, () -> canInteractWith(data.getPlayer(), data) && machine(data) == controller);
    }

    @SideOnly(Side.CLIENT)
    @Override
    public ModularScreen createScreen(PosGuiData data, ModularPanel panel) {
        if (panel instanceof CriticalTerminalPanel)
            return new com.miaokatze.gtsr.common.gui.mui2.BoundedTerminalScreen("gtsr", panel, 568, 300);
        var screen = new ModularScreen("gtsr", panel);
        if (usesIndustrialTerminal(machine(data))) V9MachineUi.industrial()
            .attachScreen(screen);
        return screen;
    }

    @Override
    public void writeGuiData(PosGuiData data, PacketBuffer buffer) {
        buffer.writeVarIntToBuffer(data.getX());
        buffer.writeVarIntToBuffer(data.getY());
        buffer.writeVarIntToBuffer(data.getZ());
    }

    @Override
    public PosGuiData readGuiData(EntityPlayer player, PacketBuffer buffer) {
        return new PosGuiData(
            player,
            buffer.readVarIntFromBuffer(),
            buffer.readVarIntFromBuffer(),
            buffer.readVarIntFromBuffer());
    }
}
