// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.sync.GenericSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.ProgressWidget;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;

import gregtech.api.modularui2.GTGuiTextures;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;

public final class CenterMachineGui extends MTEMultiBlockBaseGui<MTEMineralIntegrationCenter> {

    private static final String OPERATION = "gtsr.center.operation";
    private static final String FAULT_SYNC = "gtsr.center.fault_sync";
    private final MTEMineralIntegrationCenter machine;

    public CenterMachineGui(MTEMineralIntegrationCenter machine) {
        super(machine);
        this.machine = machine;
    }

    @Override
    protected void registerSyncValues(PanelSyncManager manager) {
        super.registerSyncValues(manager);
        var status = GenericSyncValue.builder(NBTTagCompound.class)
            .getter(manager.isClient() ? NBTTagCompound::new : machine::operationStatus)
            .serializer(PacketBuffer::writeNBTTagCompoundToBuffer)
            .deserializer(PacketBuffer::readNBTTagCompoundFromBuffer)
            .copyImmutable()
            .build();
        manager.syncValue(OPERATION, status);
        CenterGraphSync faultSync = new CenterGraphSync(machine, manager, null, true);
        manager.syncValue(FAULT_SYNC, faultSync.allowC2S());
    }

    @Override
    protected ListWidget<IWidget, ?> createTerminalTextWidget(PanelSyncManager manager, ModularPanel parent) {
        @SuppressWarnings("unchecked")
        var status = (GenericSyncValue<NBTTagCompound, ?>) manager.findSyncHandler(OPERATION, GenericSyncValue.class);
        CenterGraphSync faultSync = manager.findSyncHandler(FAULT_SYNC, CenterGraphSync.class);
        var list = super.createTerminalTextWidget(manager, parent);
        for (int i = 0; i < CenterOperationText.ROWS; i++) {
            int row = i;
            var line = IKey.dynamic(() -> CenterOperationText.nativeLine(status.getValue(), row))
                .asWidget()
                .name("center_gt_operation_" + row);
            if (i == 0)
                line.tooltipBuilder(t -> t.add(StatCollector.translateToLocal("gtsr.ore_center.tooltip.terminal")));
            if (i == 1) {
                var bar = new ProgressWidget().texture(GTGuiTextures.PROGRESSBAR_ARROW_STANDARD, 20)
                    .progress(() -> {
                        NBTTagCompound data = status.getValue();
                        int duration = data.getInteger("Duration");
                        return duration > 0 ? (double) data.getInteger("Elapsed") / duration : 0;
                    })
                    .name("center_gt_batch_progress")
                    .right(2)
                    .top(0)
                    .size(20, 11);
                list.child(
                    new ParentWidget<>().fullWidth()
                        .height(12)
                        .marginBottom(1)
                        .child(
                            line.left(0)
                                .right(24)
                                .top(0)
                                .height(11))
                        .child(bar));
                var diagnostic = IKey.dynamic(() -> CenterOperationText.nativeDiagnosticLine(status.getValue()))
                    .asWidget()
                    .name("center_gt_operation_diagnostic");
                list.child(
                    diagnostic.marginBottom(2)
                        .fullWidth());
                if (faultSync != null) {
                    addFaultControls(list, status, faultSync);
                }
            } else list.child(
                line.marginBottom(2)
                    .fullWidth());
        }
        return list;
    }

    private static void addFaultControls(ListWidget<IWidget, ?> list, GenericSyncValue<NBTTagCompound, ?> status,
        CenterGraphSync faultSync) {
        String[] armedFaultId = { "" };
        int[] armedAction = { 0 };
        var summary = IKey.dynamic(() -> {
            NBTTagCompound data = status.getValue();
            String id = CenterGraphGui.faultShortId(data);
            String debt = data.getBoolean("FaultHasDebt") ? " " + CenterGraphGui.tr("fault.debt_badge") : "";
            return EnumChatFormatting.RED + CenterGraphGui.tr("fault.banner", CenterGraphGui.faultSummary(data), id)
                + debt
                + EnumChatFormatting.RESET;
        })
            .asWidget()
            .name("center_gt_fault_summary")
            .fullWidth()
            .marginBottom(1)
            .setEnabledIf(
                w -> status.getValue()
                    .getBoolean("PaymentFault"))
            .tooltipBuilder(t -> CenterGraphGui.populateFaultTooltip(t, mergeAuth(status.getValue(), faultSync)));
        list.child(summary);

        ParentWidget<?> actions = new ParentWidget<>().name("center_gt_fault_actions")
            .fullWidth()
            .height(15)
            .marginBottom(2)
            .setEnabledIf(w -> {
                NBTTagCompound data = status.getValue();
                boolean active = data.getBoolean("PaymentFault");
                if (!active || !data.getString("FaultId")
                    .equals(armedFaultId[0])) {
                    armedAction[0] = 0;
                    armedFaultId[0] = "";
                }
                return active;
            });

        ButtonWidget<?> clearBtn = CenterGraphGui.button(
            "gt_fault_clear",
            () -> armedAction[0] == 1 ? CenterGraphGui.tr("fault.clear.confirm") : CenterGraphGui.tr("fault.clear"),
            () -> {
                NBTTagCompound data = mergeAuth(status.getValue(), faultSync);
                if (!data.getBoolean("PaymentFault")) return;
                if (!data.getBoolean("CanResolveFault")) {
                    faultSync.setStatus("status.fault_unauthorized");
                    armedAction[0] = 0;
                    armedFaultId[0] = "";
                    return;
                }
                if (data.getBoolean("FaultHasDebt")) {
                    faultSync.setStatus("status.fault_debt_writeoff");
                    armedAction[0] = 0;
                    armedFaultId[0] = "";
                    return;
                }
                String faultId = data.getString("FaultId");
                if (armedAction[0] == 1 && faultId.equals(armedFaultId[0])) {
                    armedAction[0] = 0;
                    armedFaultId[0] = "";
                    faultSync.resolveFault(false, faultId);
                } else {
                    armedAction[0] = 1;
                    armedFaultId[0] = faultId;
                }
            })
            .left(0)
            .widthRel(0.49f)
            .top(0)
            .height(14)
            .tooltipBuilder(t -> {
                NBTTagCompound data = mergeAuth(status.getValue(), faultSync);
                t.add(CenterGraphGui.tr("fault.clear.tooltip"));
                if (data.getBoolean("FaultHasDebt")) t.add(CenterGraphGui.tr("fault.clear.debt_blocked"));
                if (!data.getBoolean("CanResolveFault")) t.add(CenterGraphGui.tr("fault.unauthorized_hint"));
                CenterGraphGui.populateFaultTooltip(t, data);
            });

        ButtonWidget<?> writeoffBtn = CenterGraphGui.button(
            "gt_fault_writeoff",
            () -> armedAction[0] == 2 ? CenterGraphGui.tr("fault.writeoff.confirm")
                : CenterGraphGui.tr("fault.writeoff"),
            () -> {
                NBTTagCompound data = mergeAuth(status.getValue(), faultSync);
                if (!data.getBoolean("PaymentFault")) return;
                if (!data.getBoolean("CanResolveFault")) {
                    faultSync.setStatus("status.fault_unauthorized");
                    armedAction[0] = 0;
                    armedFaultId[0] = "";
                    return;
                }
                String faultId = data.getString("FaultId");
                if (armedAction[0] == 2 && faultId.equals(armedFaultId[0])) {
                    armedAction[0] = 0;
                    armedFaultId[0] = "";
                    faultSync.resolveFault(true, faultId);
                } else {
                    armedAction[0] = 2;
                    armedFaultId[0] = faultId;
                }
            })
            .right(0)
            .widthRel(0.49f)
            .top(0)
            .height(14)
            .tooltipBuilder(t -> {
                NBTTagCompound data = mergeAuth(status.getValue(), faultSync);
                t.add(CenterGraphGui.tr("fault.writeoff.tooltip"));
                if (!data.getBoolean("CanResolveFault")) t.add(CenterGraphGui.tr("fault.unauthorized_hint"));
                CenterGraphGui.populateFaultTooltip(t, data);
            });

        actions.child(clearBtn);
        actions.child(writeoffBtn);
        list.child(actions);

        var receipt = IKey
            .dynamic(() -> EnumChatFormatting.GOLD + CenterGraphGui.tr(faultSync.status()) + EnumChatFormatting.RESET)
            .asWidget()
            .name("center_gt_fault_receipt")
            .fullWidth()
            .marginBottom(2)
            .setEnabledIf(
                w -> faultSync.status()
                    .startsWith("status.fault_"));
        list.child(receipt);
    }

    private static NBTTagCompound mergeAuth(NBTTagCompound statusData, CenterGraphSync faultSync) {
        NBTTagCompound merged = statusData == null ? new NBTTagCompound() : (NBTTagCompound) statusData.copy();
        merged.setBoolean(
            "CanResolveFault",
            faultSync.terminal()
                .getBoolean("CanResolveFault"));
        return merged;
    }
}
