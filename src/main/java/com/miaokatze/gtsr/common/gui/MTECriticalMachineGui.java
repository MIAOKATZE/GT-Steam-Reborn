// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui;

import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.utils.Alignment.MainAxis;
import com.cleanroommc.modularui.value.sync.BooleanSyncValue;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.miaokatze.gtsr.common.critical.CriticalMachineState;
import com.miaokatze.gtsr.common.gui.mui2.TerminalViewport;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;

/** Ordinary right-click uses the GT multiblock UI with a brief loom/journal summary. */
public final class MTECriticalMachineGui extends MTEMultiBlockBaseGui<MTECriticalMachine> {

    private final CriticalMachineState state;
    private final boolean loomController;
    private IPanelHandler constructionPanel;

    public MTECriticalMachineGui(MTECriticalMachine machine) {
        super(machine);
        state = machine.getCriticalState();
        loomController = machine.isKindSelector();
    }

    @Override
    public ModularPanel build(PosGuiData data, PanelSyncManager manager, UISettings settings) {
        ModularPanel panel = super.build(data, manager, settings);
        // GT places the machine title above the panel. Long controller names take a second line.
        if (!loomController) panel.topRel(0.5f, 9, 0.5f);
        if (manager.isClient() && loomController && GTSteamReborn.proxy != null) {
            GTSteamReborn.proxy.mountCriticalLoomMachineUi(panel, multiblock::getLocalName, tr("inventory"));
        }
        return panel;
    }

    @Override
    public Flow createMainColumn(ModularPanel panel, PanelSyncManager manager) {
        Flow main = super.createMainColumn(panel, manager);
        if (!loomController) return main;
        main.name("loom-machine-column");
        int count = main.getChildren()
            .size();
        Flow terminalRow = (Flow) main.getChildren()
            .get(0);
        ParentWidget<?> terminal = (ParentWidget<?>) terminalRow.getChildren()
            .get(0);
        Flow toolbar = (Flow) main.getChildren()
            .get(count - 2);
        Flow inventory = (Flow) main.getChildren()
            .get(count - 1);
        Flow buttons = (Flow) inventory.getChildren()
            .get(
                inventory.getChildren()
                    .size() - 1);
        terminal.name("loom-machine-terminal");
        ((Widget<?>) terminal.getChildren()
            .get(0)).name("loom-machine-feed");
        toolbar.name("loom-machine-toolbar");
        inventory.name("loom-machine-inventory");
        buttons.name("loom-machine-actions");
        if (count == 4) ((Widget<?>) main.getChildren()
            .get(1)).name("loom-machine-muffler");
        return main;
    }

    @Override
    protected Flow createButtonColumn(ModularPanel panel, PanelSyncManager manager) {
        // GT205 has no separate controller-slot flag. Keep its button layout without this unused storage slot.
        return Flow.column()
            .width(18)
            .leftRel(1, -2, 1)
            .mainAxisAlignment(MainAxis.END)
            .reverseLayout(true)
            .child(createPowerSwitchButton())
            .child(createStructureUpdateButton(manager))
            .child(
                new ButtonWidget<>().name("critical_native_construction")
                    .setEnabledIf(w -> loomController)
                    .size(18)
                    .overlay(IKey.str("C"))
                    .tooltipBuilder(t -> t.add(IKey.lang("gtsr.critical.tab.construction")))
                    .onMousePressed(button -> {
                        if (button != 0) return false;
                        constructionPanel.openPanel();
                        return true;
                    }));
    }

    @Override
    protected void registerSyncValues(PanelSyncManager manager) {
        super.registerSyncValues(manager);
        if (loomController) {
            manager.syncValue("critical.native.loom", new BooleanSyncValue(state::isLoomStructureValid));
        } else {
            manager.syncValue("critical.native.runtime", new StringSyncValue(state::getRuntimeStatusKey));
            manager.syncValue(
                "critical.native.blocker_detail",
                new StringSyncValue(
                    () -> "runtime.blocked".equals(state.getRuntimeBlockerKey()) ? state.getStatus() : ""));
        }
        manager.syncValue("critical.native.status", new IntSyncValue(state::getStatusCode));
        manager.syncValue("critical.native.dismantleQueued", new BooleanSyncValue(state::isDismantleRequested));
        manager.syncValue(
            "critical.native.integrity",
            new IntSyncValue(
                () -> manager.isClient() || state.getStatusCode() != 2 ? 0
                    : state.hasKnownStructureDamage() ? 2 : state.isGeometryValidated() ? 0 : 1));
        constructionPanel = manager.syncedPanel("critical.native.construction", true, (childManager, handler) -> {
            CriticalConstructionView view = new CriticalConstructionView(state, childManager);
            ParentWidget<?> content = new ParentWidget<>().size(475, 230)
                .child(
                    IKey.lang("gtsr.critical.tab.construction")
                        .color(CriticalGuiStyle.TEXT_TITLE)
                        .asWidget()
                        .pos(8, 7)
                        .size(435, 12))
                .child(
                    view.create()
                        .pos(6, 22));
            int panelWidth = 475;
            int panelHeight = 230;
            if (childManager.isClient() && GTSteamReborn.proxy != null) {
                int[] viewport = GTSteamReborn.proxy.getScaledViewport(487, 234);
                panelWidth = Math.min(475, viewport[0] - 12);
                panelHeight = Math.min(230, viewport[1] - 4);
            }
            return new ModularPanel("critical_native_construction").size(panelWidth, panelHeight)
                .background(CriticalGuiStyle.PANEL)
                .child(
                    TerminalViewport.wrapExact("critical_native_construction_viewport", content, 475, 230)
                        .sizeRel(1f))
                .child(ButtonWidget.panelCloseButton());
        });
    }

    @Override
    protected ListWidget<IWidget, ?> createTerminalTextWidget(PanelSyncManager manager, ModularPanel panel) {
        IntSyncValue status = manager.findSyncHandler("critical.native.status", IntSyncValue.class);
        BooleanSyncValue dismantleQueued = manager
            .findSyncHandler("critical.native.dismantleQueued", BooleanSyncValue.class);
        IntSyncValue integrity = manager.findSyncHandler("critical.native.integrity", IntSyncValue.class);
        ListWidget<IWidget, ?> list = super.createTerminalTextWidget(manager, panel);
        if (loomController) {
            BooleanSyncValue loom = manager.findSyncHandler("critical.native.loom", BooleanSyncValue.class);
            line(
                list,
                () -> (loom.getValue() ? EnumChatFormatting.GREEN : EnumChatFormatting.RED)
                    + tr(loom.getValue() ? "loom.formed" : "loom.unformed"));
            line(
                list,
                () -> EnumChatFormatting.YELLOW + tr(
                    dismantleQueued.getValue() ? "ui.dismantle.queued"
                        : integrity.getValue() == 2 ? "ui.repair.damaged"
                            : integrity.getValue() == 1 ? "ui.repair.validating" : "status." + status.getValue()));
            line(list, () -> EnumChatFormatting.GRAY + tr("ui.native.loom_hint"));
        } else {
            StringSyncValue runtime = manager.findSyncHandler("critical.native.runtime", StringSyncValue.class);
            StringSyncValue detail = manager.findSyncHandler("critical.native.blocker_detail", StringSyncValue.class);
            line(list, () -> {
                String key = runtime.getValue();
                if ("runtime.blocked".equals(key)) return EnumChatFormatting.RED + detail.getValue();
                boolean blocked = status.getValue() == 2 && !"runtime.working".equals(key)
                    && !"runtime.ready".equals(key);
                return (blocked ? EnumChatFormatting.RED : EnumChatFormatting.YELLOW) + tr(key);
            });
            line(
                list,
                () -> !dismantleQueued.getValue() && integrity.getValue() == 0 ? ""
                    : EnumChatFormatting.YELLOW + tr(
                        dismantleQueued.getValue() ? "ui.dismantle.queued"
                            : integrity.getValue() == 2 ? "ui.repair.damaged" : "ui.repair.validating"));
            line(
                list,
                () -> !dismantleQueued.getValue() && integrity.getValue() == 0 ? ""
                    : EnumChatFormatting.GRAY + tr(
                        dismantleQueued.getValue() ? "ui.dismantle.await_delivery"
                            : integrity.getValue() == 2 ? "ui.repair.at_loom" : "ui.repair.await_validation"));
            line(list, () -> EnumChatFormatting.GRAY + tr("ui.native.main_hint"));
        }
        line(
            list,
            () -> status.getValue() == 2 && !dismantleQueued.getValue() && (loomController || integrity.getValue() == 2)
                ? EnumChatFormatting.GRAY + tr("ui.highlight.entry_hint")
                : "");
        return list;
    }

    private static void line(ListWidget<IWidget, ?> list, java.util.function.Supplier<String> text) {
        list.child(
            IKey.dynamic(text)
                .asWidget()
                .fullWidth()
                .setEnabledIf(
                    widget -> !text.get()
                        .isEmpty())
                .marginBottom(2));
    }

    private static String tr(String suffix) {
        return StatCollector.translateToLocal("gtsr.critical." + suffix);
    }
}
