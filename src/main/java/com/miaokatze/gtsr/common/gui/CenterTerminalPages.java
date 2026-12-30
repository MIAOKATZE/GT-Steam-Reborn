// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import static com.miaokatze.gtsr.common.gui.CenterGraphGui.tr;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.LongFunction;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.oredict.OreDictionary;

import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.BufferBuilder;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.utils.Platform;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.miaokatze.gtsr.common.gui.mui2.TerminalUiStyle;
import com.miaokatze.gtsr.common.items.CenterModuleItems;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraphPreview;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;
import com.miaokatze.gtsr.common.machine.orecenter.CenterPlanner;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;
import com.miaokatze.gtsr.main.GTSteamReborn;

final class CenterTerminalPages {

    private static final CenterModule[] MODULES = CenterModule.values();
    private static final String[] SLOT_CODES = { "A1", "P1", "P2", "L1", "L2", "L3" };
    private static final String[] GRADES = { "I", "II", "III" };
    private final CenterGraphSync sync;
    private final LongFunction<ItemStack> sampleForGraph;
    private int slot, grade = 1, scope = -1;
    private boolean allPacks;
    private CenterGraphSync.Snapshot referenceSnapshot;
    private final List<List<CenterGraph>> moduleReferences = new ArrayList<>(MODULES.length);
    private CenterModule selected = CenterModule.SPEED;
    private boolean showDirectory = true, showDetails = true, focused;
    private int statsColumn = -1, formula, route;
    private boolean resetArmed, trialRequested;
    private CenterPlanner.Session trialJob;
    private CenterPlanner.Batch trialBatch;
    private CenterGraph trialGraphSnapshot;
    private ItemStack trialSampleSnapshot;
    private NBTTagCompound trialStateSnapshot;
    private int trialQuantity, trialRootLimit;
    private long trialRevision = -1, trialEnvironment;
    private String trialStatus;
    private Object[] trialStatusArgs = new Object[0];
    private final TextFieldWidget batchSize = CenterGraphGui.field("calc_batch_size", 7);
    private final TextFieldWidget search = CenterGraphGui.field("ledger_search", 64);

    CenterTerminalPages(CenterGraphSync sync, LongFunction<ItemStack> sampleForGraph) {
        this.sync = sync;
        this.sampleForGraph = sampleForGraph;
        batchSize.value(new com.cleanroommc.modularui.value.StringValue("64"));
        for (CenterModule ignored : MODULES) moduleReferences.add(new ArrayList<>());
    }

    private NBTTagCompound state() {
        return sync.terminal();
    }

    private int mask() {
        return state().getInteger("Sectors");
    }

    private int tier() {
        return state().hasKey("Tier") ? state().getInteger("Tier") : -1;
    }

    private int value(String key, int index) {
        int[] values = state().getIntArray(key);
        return index < values.length ? values[index] : 0;
    }

    private int installedGrade() {
        return value("Grades", slot);
    }

    private int count(CenterModule module, int grade) {
        return value("Packs", module.ordinal() * 3 + grade - 1);
    }

    private int kind() {
        return slot % 6 == 0 ? 0 : slot % 6 <= 2 ? 1 : 2;
    }

    private static CenterModule moduleAt(int index) {
        return index >= 0 && index < MODULES.length ? MODULES[index] : MODULES[0];
    }

    private static String gradeLabel(int level) {
        return level >= 1 && level <= GRADES.length ? GRADES[level - 1] : "–";
    }

    private void select(int index) {
        slot = index;
        int currentGrade = installedGrade();
        if (currentGrade > 0) {
            selected = moduleAt(value("Modules", slot));
            grade = Math.max(1, Math.min(GRADES.length, currentGrade));
        } else {
            if (selected.kind != kind()) {
                for (CenterModule module : MODULES) if (module.kind == kind()) {
                    selected = module;
                    break;
                }
            }
            grade = 1;
        }
    }

    private boolean removing() {
        return installedGrade() == grade && value("Modules", slot) == selected.ordinal();
    }

    private void apply() {
        int argument = ((removing() ? -1 : selected.ordinal()) << 2) | grade;
        sync.edit(CenterGraphSync.Action.ASSEMBLY, sync.snapshot(), -1, slot, argument, "");
    }

    ParentWidget<?> assembly() {
        ParentWidget<?> page = new ParentWidget<>().name("center_assembly");
        ParentWidget<?> bar = card("center_assembly_workbar").left(0)
            .right(0)
            .top(0)
            .height(13);
        bar.child(button("directory", () -> tr("assembly.directory"), () -> {
            showDirectory = !showDirectory;
            page.scheduleResize();
        }).pos(3, 0)
            .size(38, 13));
        bar.child(button("inspector", () -> tr("assembly.inspector"), () -> {
            showDetails = !showDetails;
            page.scheduleResize();
        }).pos(43, 0)
            .size(38, 13));
        bar.child(
            CriticalGuiStyle
                .label(
                    () -> tr(
                        "assembly.readout",
                        tr(
                            state().getBoolean("PaymentFault") ? "assembly.fault"
                                : state().getBoolean("Active") ? "assembly.running"
                                    : state().getBoolean("CheckingFormation") ? "assembly.rechecking"
                                        : state().getBoolean("Formed") ? "assembly.idle" : "assembly.unformed"),
                        Integer.bitCount(mask()),
                        installed(),
                        sync.snapshot()
                            .capacity()),
                    () -> 0xFFEDE6D8,
                    Alignment.CenterRight)
                .left(84)
                .right(2)
                .top(0)
                .height(13));
        page.child(bar);
        ParentWidget<?> resources = card("center_assembly_resources").left(0)
            .right(0)
            .top(14)
            .height(68);
        for (int i = 0; i < 12; i++) {
            int row = i + 2;
            var readout = CriticalGuiStyle
                .fitted(() -> CenterOperationText.line(state(), row), () -> 0xFFD9E6E2, Alignment.CenterLeft)
                .asWidget();
            readout.widthRel(.48f)
                .top(2 + (i / 2) * 11)
                .height(11);
            if ((i & 1) == 0) readout.left(4);
            else readout.right(3);
            resources.child(readout);
        }
        page.child(resources);

        ParentWidget<?> queue = card("center_queue_controls").left(0)
            .right(0)
            .top(84)
            .height(17);
        queue.child(
            button(
                "queue_toggle",
                () -> tr(state().getBoolean("QueueMode") ? "queue.on" : "queue.off"),
                () -> sync.edit(
                    CenterGraphSync.Action.QUEUE,
                    sync.snapshot(),
                    -1,
                    state().getBoolean("QueueMode") ? 0 : 1,
                    0,
                    "")).pos(3, 2)
                        .size(66, 13));
        queue.child(
            CriticalGuiStyle
                .fitted(
                    () -> state().getInteger("QueueParallel") > 0
                        ? tr("queue.parallel", state().getInteger("QueueParallel"))
                        : tr("queue.detecting"),
                    () -> 0xFFE3B87B,
                    Alignment.CenterLeft)
                .asWidget()
                .left(73)
                .top(2)
                .size(109, 13));
        queue.child(
            CriticalGuiStyle.fitted(() -> tr("queue.hint"), () -> 0xFFC0C9C8, Alignment.CenterLeft)
                .asWidget()
                .left(187)
                .right(3)
                .top(2)
                .height(13));
        page.child(queue);

        ParentWidget<?> directory = card("center_assembly_directory").left(0)
            .top(103)
            .bottom(0)
            .width(113)
            .setEnabledIf(w -> showDirectory);
        directory.child(
            label(() -> tr("assembly.pads")).pos(4, 3)
                .size(103, 13));
        for (int filter = -1; filter < 2; filter++) {
            int id = filter;
            directory.child(
                button("pad_filter_" + filter, () -> tr("terminal.pad_filter." + id), () -> scope = id)
                    .pos(4 + (filter + 1) * 35, 19)
                    .size(33, 13));
        }
        directory.child(
            new PadDirectory().left(4)
                .right(4)
                .top(35)
                .bottom(4));
        page.child(directory);

        ParentWidget<?> center = card("center_assembly_map")
            .left(() -> showDirectory ? 115 : 0, com.cleanroommc.modularui.widget.sizer.Unit.Measure.PIXEL)
            .right(() -> showDetails ? 182 : 0, com.cleanroommc.modularui.widget.sizer.Unit.Measure.PIXEL)
            .top(103)
            .bottom(0);
        ParentWidget<?> mapHead = new ParentWidget<>()
            .background(
                (IDrawable) (ctx, x, y, width, height, theme) -> GuiDraw.drawRect(x, y, width, height, 0xFF27373C))
            .left(0)
            .right(0)
            .top(1)
            .height(14);
        mapHead.child(
            label(() -> tr("terminal.assembly_view")).pos(3, 0)
                .size(85, 14));
        mapHead.child(
            CriticalGuiStyle.label(() -> tr("terminal.assembly_rings"), () -> 0xFFCCCCBE, Alignment.CenterRight)
                .left(89)
                .right(3)
                .top(0)
                .height(14));
        center.child(mapHead);
        center.child(
            new Miniature().name("center_assembly_scene")
                .left(1)
                .right(1)
                .top(15)
                .bottom(16));
        ParentWidget<?> mapFoot = card("center_assembly_sector_bar").left(1)
            .right(1)
            .bottom(1)
            .height(15);
        mapFoot.child(
            label(() -> tr("terminal.sector")).pos(1, 0)
                .size(22, 15));
        for (int s = 0; s < 6; s++) {
            int sector = s;
            mapFoot.child(
                button("sector_" + s, () -> "0" + (sector + 1), () -> select(sector * 6 + slot % 6)).left(23 + s * 17)
                    .top(2)
                    .size(15, 12)
                    .background(
                        new com.cleanroommc.modularui.drawable.DynamicDrawable(
                            () -> sector == slot / 6 ? TerminalUiStyle.CHIP_ACTIVE : TerminalUiStyle.CHIP_NORMAL)));
        }
        mapFoot.child(
            button("focus_sector", () -> tr(focused ? "assembly.whole" : "assembly.focus"), () -> focused = !focused)
                .right(3)
                .top(2)
                .size(49, 12)
                .setEnabledIf(w -> Integer.bitCount(mask()) > 1));
        center.child(mapFoot);
        page.child(center);

        ParentWidget<?> detail = card("center_assembly_inspector").right(0)
            .top(103)
            .bottom(0)
            .width(180)
            .setEnabledIf(w -> showDetails);
        detail.child(
            label(() -> tr("assembly.pad")).pos(4, 2)
                .size(96, 11));
        detail.child(
            CriticalGuiStyle
                .label(
                    () -> "S0" + (slot / 6 + 1) + " / " + SLOT_CODES[slot % 6],
                    () -> 0xFFE3B87B,
                    Alignment.CenterRight)
                .right(4)
                .top(2)
                .size(71, 11));
        ParentWidget<?> selection = card("center_assembly_selection").left(4)
            .right(4)
            .top(14)
            .height(24);
        selection.child(
            new SelectedPack().pos(3, 3)
                .size(18, 18));
        selection.child(
            label(() -> pack(selected, grade).getDisplayName()).left(24)
                .right(3)
                .top(1)
                .height(11));
        selection.child(
            label(
                () -> installedGrade() != 0 ? tr("terminal.installed_grade", gradeLabel(installedGrade()))
                    : tr((mask() & 1 << (slot / 6)) == 0 ? "assembly.planned" : "assembly.vacant")).left(24)
                        .right(3)
                        .top(12)
                        .height(11));
        detail.child(selection);
        detail.child(
            label(() -> tr("assembly.pack")).pos(4, 40)
                .size(95, 11));
        for (int g = 1; g <= 3; g++) {
            int level = g;
            detail.child(
                button("pack_grade_" + g, () -> tr("terminal.pack_grade", gradeLabel(level)), () -> grade = level)
                    .right(4 + (3 - g) * 24)
                    .top(40)
                    .size(22, 11)
                    .background(
                        new com.cleanroommc.modularui.drawable.DynamicDrawable(
                            () -> grade == level ? TerminalUiStyle.CHIP_ACTIVE : TerminalUiStyle.CHIP_NORMAL)));
        }
        detail.child(
            new PackPicker().pos(4, 53)
                .size(171, 66));
        detail.child(
            label(() -> tr("assembly.bus_count", count(selected, grade))).pos(4, 121)
                .size(88, 12));
        detail.child(
            button(
                "apply_module",
                () -> tr(
                    (mask() & 1 << (slot / 6)) == 0 ? "terminal.wait_sector"
                        : removing() ? "assembly.remove" : "assembly.install"),
                this::apply).right(4)
                    .top(120)
                    .size(78, 13));
        detail.child(
            label(() -> installedGrade() == 0 ? "" : roleText(moduleAt(value("Modules", slot)))).pos(4, 135)
                .size(170, 10)
                .tooltipBuilder(t -> { if (installedGrade() != 0) padTooltip(t, slot); }));
        detail.child(
            label(() -> installedGrade() == 0 ? "" : usageText(moduleAt(value("Modules", slot)))).pos(4, 146)
                .size(170, 10));
        detail.child(
            label(() -> tr("assembly.bus")).pos(4, 158)
                .size(108, 12));
        detail.child(
            button(
                "stock_all",
                () -> tr(allPacks ? "terminal.compatible_packs" : "terminal.all_packs"),
                () -> allPacks = !allPacks).right(4)
                    .top(157)
                    .size(53, 13));
        detail.child(
            new PackStock().left(4)
                .right(4)
                .top(171)
                .bottom(3));
        return page.child(detail);
    }

    private List<CenterGraph> references(CenterModule module) {
        CenterGraphSync.Snapshot snapshot = sync.snapshot();
        if (snapshot != referenceSnapshot) {
            referenceSnapshot = snapshot;
            moduleReferences.forEach(List::clear);
            for (CenterGraph graph : snapshot.graphs()) {
                int used = 0;
                for (CenterGraph.Node node : graph.nodes) used |= 1 << node.process.module.ordinal();
                for (CenterModule candidate : MODULES)
                    if ((used & 1 << candidate.ordinal()) != 0) moduleReferences.get(candidate.ordinal())
                        .add(graph);
            }
        }
        return moduleReferences.get(module.ordinal());
    }

    private boolean usedInBatch(CenterModule module) {
        NBTTagCompound current = state();
        return current.getInteger("Elapsed") < current.getInteger("Duration")
            && (current.getInteger("BatchModules") & 1 << module.ordinal()) != 0;
    }

    private String roleText(CenterModule module) {
        return tr(module.kind == 1 ? "assembly.role.process" : "assembly.role." + module.key);
    }

    private String usageText(CenterModule module) {
        if (module.kind == 2) return tr(
            "assembly.usage.capacity",
            sync.snapshot()
                .graphs()
                .size(),
            sync.snapshot()
                .capacity());
        if (usedInBatch(module)) return tr("assembly.usage.in_batch");
        if (module.kind == 0) return tr("assembly.usage.boost_idle");
        List<CenterGraph> graphs = references(module);
        return tr(
            "assembly.usage.references",
            graphs.stream()
                .filter(graph -> graph.enabled)
                .count(),
            graphs.size());
    }

    private void padTooltip(com.cleanroommc.modularui.screen.RichTooltip tooltip, int pad) {
        String code = "S0" + (pad / 6 + 1) + " / " + SLOT_CODES[pad % 6];
        int g = value("Grades", pad);
        if (g == 0 || (mask() & 1 << (pad / 6)) == 0) {
            tooltip.add(code + "  " + tr((mask() & 1 << (pad / 6)) == 0 ? "assembly.planned" : "assembly.vacant"));
            return;
        }
        CenterModule module = moduleAt(value("Modules", pad));
        tooltip.add(code + "  " + pack(module, Math.max(1, Math.min(GRADES.length, g))).getDisplayName());
        tooltip.add(roleText(module));
        if (module.kind == 1) {
            List<CenterGraph> graphs = references(module);
            tooltip.add(
                tr(
                    "assembly.usage.references",
                    graphs.stream()
                        .filter(graph -> graph.enabled)
                        .count(),
                    graphs.size()));
            for (CenterGraph graph : graphs)
                tooltip.add("  " + graph.name + "  " + tr(graph.enabled ? "enabled" : "disabled"));
        }
        if (module.kind != 1 || usedInBatch(module)) tooltip.add(usageText(module));
    }

    private int installed() {
        int n = 0;
        for (int grade : state().getIntArray("Grades")) if (grade != 0) n++;
        return n;
    }

    ParentWidget<?> statistics() {
        ParentWidget<?> page = card("center_statistics");
        page.child(
            label(() -> tr("stats.title")).pos(7, 5)
                .size(80, 15));
        for (int i = -1; i < 3; i++) {
            int column = i;
            page.child(
                button("stats_column_" + i, () -> tr("stats.column." + column), () -> statsColumn = column)
                    .right(176 + (2 - i) * 36)
                    .top(3)
                    .size(34, 13));
        }
        page.child(
            search.right(55)
                .top(3)
                .size(116, 13)
                .tooltipBuilder(t -> t.add(tr("stats.search"))));
        page.child(button("stats_reset", () -> tr(resetArmed ? "stats.confirm" : "stats.reset"), () -> {
            if (resetArmed) sync.edit(CenterGraphSync.Action.RESET_LEDGER, sync.snapshot(), -1, 0, 0, "");
            resetArmed = !resetArmed;
        }).right(5)
            .top(3)
            .size(47, 13));
        page.child(
            label(() -> tr("terminal.ledger_hint")).left(3)
                .right(3)
                .top(18)
                .height(10));
        page.child(
            new Ledger().left(2)
                .right(2)
                .top(29)
                .bottom(17));
        page.child(
            label(() -> tr("terminal.ledger_detail")).left(3)
                .right(3)
                .bottom(3)
                .height(12));
        return page;
    }

    void disarm() {
        resetArmed = false;
    }

    ParentWidget<?> calculation() {
        ParentWidget<?> page = new ParentWidget<>().name("center_calculation");
        ParentWidget<?> tools = card("center_calculation_tools").left(0)
            .right(0)
            .top(0)
            .height(22);
        tools.child(
            label(() -> tr("calc.route")).pos(2, 3)
                .size(47, 15));
        tools.child(button("calc_route", () -> {
            CenterGraph graph = calculationGraph();
            return graph == null || graph.name.isEmpty() ? tr("graph") + " " + (route + 1) : graph.name;
        }, () -> {
            route = (route + 1) % Math.max(
                1,
                sync.snapshot()
                    .graphs()
                    .size());
            resetTrial();
        }).pos(50, 4)
            .size(83, 14));
        tools.child(
            label(() -> tr("terminal.batch_size")).right(92)
                .top(3)
                .size(55, 15));
        tools.child(
            batchSize.right(47)
                .top(4)
                .size(43, 13));
        tools.child(
            button("calc_run", () -> tr("terminal.trial"), this::runTrial).right(4)
                .top(4)
                .size(40, 13));
        page.child(tools);
        page.child(
            label(() -> tr("terminal.path_readout", path().size())).left(3)
                .right(3)
                .top(24)
                .height(13));
        page.child(
            new PathTable().left(2)
                .widthRel(.468f)
                .top(39)
                .bottom(17));
        page.child(
            new CalculationTable().name("center_calculation_results")
                .leftRelOffset(.468f, 5)
                .right(2)
                .top(39)
                .bottom(17));
        page.child(
            label(() -> trialStatus == null ? tr("terminal.calc_live") : tr(trialStatus, trialStatusArgs)).left(3)
                .right(3)
                .bottom(2)
                .height(12));
        return page;
    }

    private void resetTrial() {
        trialRequested = false;
        trialJob = null;
        trialBatch = null;
        trialGraphSnapshot = null;
        trialSampleSnapshot = null;
        trialStateSnapshot = null;
        trialQuantity = trialRootLimit = 0;
        trialRevision = -1;
        trialStatus = null;
        trialStatusArgs = new Object[0];
    }

    private void recordTrialFailureStatus(CenterPlanner.Session session) {
        if (session == null) {
            trialStatus = "terminal.trial_missing";
            trialStatusArgs = new Object[0];
            return;
        }
        if (session.blockedByEnergyHatchTier()) {
            long req = session.requiredEnergyTierEut();
            long avail = session.availableEnergyTierEut();
            trialStatus = "terminal.trial_blocked_energy_tier";
            trialStatusArgs = new Object[] { MTEMineralIntegrationCenter.voltageTierLabel(req) + " "
                + req
                + " EU/t > "
                + MTEMineralIntegrationCenter.voltageTierLabel(avail)
                + " "
                + avail
                + " EU/t" };
        } else if (session.blockedByMissingModule()) {
            String mod = session.missingModuleName();
            trialStatus = "terminal.trial_blocked_module";
            trialStatusArgs = new Object[] { mod.isEmpty() ? "?" : CenterOperationText.moduleName(mod) };
        } else if (session.blockedByHeat()) {
            trialStatus = "terminal.trial_blocked_heat";
            trialStatusArgs = new Object[] { session.requiredHeat() };
        } else if (session.blockedByMissingFluid()) {
            String fluid = session.missingFluidName();
            trialStatus = "terminal.trial_blocked_fluid";
            trialStatusArgs = new Object[] { fluid.isEmpty() ? "?" : fluid };
        } else if (session.blockedByChainTarget()) {
            trialStatus = "terminal.trial_blocked_chain_target";
            trialStatusArgs = new Object[0];
        } else if (session.blockedByEnergy()) {
            trialStatus = "terminal.trial_blocked_energy";
            trialStatusArgs = new Object[] { session.requiredPower(), trialStateSnapshot.getLong("Power") };
        } else {
            trialStatus = "terminal.trial_missing";
            trialStatusArgs = new Object[0];
        }
    }

    private void runTrial() {
        resetTrial();
        trialRequested = true;
        CenterGraph trialGraph = calculationGraph();
        trialEnvironment = sync.previewRevision();
        trialRevision = sync.snapshot()
            .revision();
        int quantity;
        try {
            quantity = Integer.parseInt(
                batchSize.getText()
                    .trim());
        } catch (NumberFormatException invalid) {
            quantity = 0;
        }
        if (quantity < 1 || quantity > 4096) {
            trialStatus = "terminal.trial_size";
            return;
        }
        ItemStack sample = null;
        if (trialGraph != null) {
            sample = sampleForGraph.apply(trialGraph.id);
            if (sample == null) for (String rule : trialGraph.rules()) {
                if (!OreDictionary.doesOreNameExist(rule)) continue;
                List<ItemStack> entries = OreDictionary.getOres(rule, false);
                if (!entries.isEmpty()) {
                    sample = entries.get(0);
                    break;
                }
            }
        }
        if (sample == null) {
            trialStatus = "terminal.trial_sample";
            return;
        }
        trialGraphSnapshot = CenterGraph.load(trialGraph.save());
        trialSampleSnapshot = sample.copy();
        trialStateSnapshot = (NBTTagCompound) state().copy();
        trialQuantity = trialRootLimit = quantity;
        trialJob = CenterGraphPreview
            .trial(trialGraphSnapshot, trialSampleSnapshot, trialQuantity, trialStateSnapshot, trialRootLimit);
        trialStatus = trialJob == null ? "terminal.trial_missing" : "terminal.trial_working";
    }

    private List<CenterGraph.Node> path() {
        CenterGraph graph = calculationGraph();
        return graph == null ? Collections.emptyList() : graph.nodes;
    }

    private CenterGraph calculationGraph() {
        List<CenterGraph> graphs = sync.snapshot()
            .graphs();
        return graphs.isEmpty() ? null : graphs.get(Math.min(route, graphs.size() - 1));
    }

    private static final int CALC_ROWS = 15;

    private String amount(int row) {
        NBTTagCompound state = state();
        if (trialRequested && trialBatch == null && row != 3) return "—";
        CenterPlanner.Batch batch = trialRequested ? trialBatch : null;
        if (row >= 6 && row <= 9 && batch == null && !state.getBoolean("BillBreakdownKnown"))
            return tr("calc.legacy_bill");
        int time = batch != null ? batch.effectiveTicks : state.getInteger("Duration");
        long energy = batch != null ? batch.energy : state.getLong("Energy");
        long steam = batch != null ? batch.steam : CenterOperationText.steamUnits(state);
        int parallel = batch != null ? batch.powerParallel : state.getInteger("PowerParallel");
        int used = batch != null ? Math.min(batch.roots, parallel) : state.getInteger("UsedParallel");
        return switch (row) {
            case 0 -> (trialRequested ? Integer.toString(time) : state.getInteger("Elapsed") + " / " + time) + " t";
            case 1 -> steam + (batch != null ? " L eq." : " L");
            case 2 -> energy + " EU";
            case 3 -> state.getLong("Power") + " EU/t";
            case 4 -> parallel + " / " + used + " / " + Math.max(0, parallel - used);
            case 5 -> String
                .format(Locale.ROOT, "%.6f t", batch != null ? batch.weightedTicks : state.getDouble("WeightedTicks"));
            case 6 -> (batch != null ? batch.processingEnergy : state.getLong("ProcessingEnergy")) + " EU";
            case 7 -> (batch != null ? batch.maintenanceEnergy : state.getLong("MaintenanceEnergy")) + " EU";
            case 8 -> (batch != null ? batch.processingSteam : state.getLong("ProcessingSteam")) + " L eq.";
            case 9 -> (batch != null ? batch.maintenanceSteam : state.getLong("MaintenanceSteam")) + " L eq.";
            case 10 -> (batch != null ? (time <= 0 ? 0L : CenterOperationText.ceilDivide(energy, time))
                : CenterOperationText.peak(state, "EnergyPeak", energy)) + " EU/t";
            case 11 -> batch != null ? (time <= 0 ? 0L : CenterOperationText.ceilDivide(steam, time)) + " L eq./t"
                : CenterOperationText.peak(state, "SteamPeak", steam) + " L/t";
            case 12 -> Integer.toString(batch != null ? batch.capacity : state.getInteger("BatchCapacity"));
            case 13 -> Integer.toString(batch != null ? batch.chargedRounds : state.getInteger("BatchRounds"));
            default -> tr(
                (batch != null ? batch.batched : state.getBoolean("Batched")) ? "calc.batched" : "calc.ordinary",
                batch != null ? batch.batchModifier : state.getInteger("BatchModifier"));
        };
    }

    private List<String> chainTimes() {
        List<String> rows = new ArrayList<>();
        if (trialRequested && trialBatch != null) {
            for (var chain : trialBatch.chains) rows.add(
                tr(
                    "calc.chain",
                    chain.name,
                    chain.roots,
                    String.format(Locale.ROOT, "%.2f", 100D * chain.roots / Math.max(1, trialBatch.roots)),
                    String.format(Locale.ROOT, "%.3f", chain.ticks)));
        } else if (!trialRequested) {
            var chains = state().getTagList("ChainTimes", 10);
            long roots = 0;
            for (int i = 0; i < chains.tagCount(); i++) roots += chains.getCompoundTagAt(i)
                .getInteger("Roots");
            for (int i = 0; i < chains.tagCount(); i++) {
                var chain = chains.getCompoundTagAt(i);
                rows.add(
                    tr(
                        "calc.chain",
                        chain.getString("Name"),
                        chain.getInteger("Roots"),
                        String.format(Locale.ROOT, "%.2f", 100D * chain.getInteger("Roots") / Math.max(1, roots)),
                        String.format(Locale.ROOT, "%.3f", chain.getDouble("Ticks"))));
            }
        }
        return rows;
    }

    private abstract static class Surface<S extends Surface<S>> extends Widget<S> implements Interactable {

        private String caption;
        private int color;
        private final IDrawable text;

        Surface() {
            this(Alignment.CenterLeft);
        }

        Surface(Alignment alignment) {
            text = CenterGraphGui.compact(() -> caption, () -> color, alignment);
        }

        void text(ModularGuiContext context, String value, int x, int y, int width, int height, boolean active) {
            caption = value;
            color = active ? CriticalGuiStyle.TEXT_ACCENT : CriticalGuiStyle.TEXT_BODY;
            if (width > 0) text.draw(context, x, y, width, height, null);
        }

        void item(ModularGuiContext context, ItemStack stack, int x, int y, int size) {
            if (stack != null) GuiDraw.drawItem(stack, x, y, size, size, context.getCurrentDrawingZ());
        }
    }

    private final class PadDirectory extends Surface<PadDirectory> {

        private int first;
        private final List<Integer> items = new ArrayList<>(42);

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            items.clear();
            for (int sector = 0; sector < 6; sector++) {
                items.add(-sector - 1);
                if (sector != slot / 6) continue;
                for (int i = sector * 6; i < (sector + 1) * 6; i++) {
                    int grade = value("Grades", i);
                    if (scope == -1 || scope == 0 && grade > 0 || scope == 1 && grade == 0) items.add(i);
                }
            }
            int visible = Math.max(1, getArea().height / 13);
            first = Math.min(first, Math.max(0, items.size() - visible));
            int contentW = items.size() > visible ? getArea().width - 5 : getArea().width;
            for (int i = first; i < Math.min(items.size(), first + visible); i++) {
                int pad = items.get(i), y = (i - first) * 13;
                if (pad < 0) {
                    int sector = -pad - 1, levels = 0;
                    for (int place = sector * 6; place < (sector + 1) * 6; place++)
                        if (value("Grades", place) != 0) levels++;
                    (sector == slot / 6 ? TerminalUiStyle.CHIP_ACTIVE : TerminalUiStyle.CHIP_NORMAL)
                        .draw(context, 0, y, contentW, 12, theme.getTheme());
                    text(context, tr("terminal.sector") + " 0" + (sector + 1), 1, y, 64, 12, sector == slot / 6);
                    text(
                        context,
                        (mask() & 1 << sector) == 0 ? tr("assembly.planned") : levels + " / 6",
                        contentW - 27,
                        y,
                        25,
                        12,
                        false);
                } else {
                    int level = value("Grades", pad);
                    if (pad == slot) TerminalUiStyle.CHIP_ACTIVE.draw(context, 0, y, contentW, 12, theme.getTheme());
                    text(context, SLOT_CODES[pad % 6], 3, y, 23, 12, pad == slot);
                    String name = level == 0 ? tr("assembly.vacant")
                        : tr("assembly.short." + moduleAt(value("Modules", pad)).key);
                    text(context, name, 24, y, contentW - 40, 12, pad == slot);
                    text(context, level == 0 ? "–" : gradeLabel(level), contentW - 17, y, 17, 12, false);
                }
            }
            CenterTerminalLayout.drawScrollbar(getArea().width - 4, 0, getArea().height, first, visible, items.size());
        }

        @Override
        public Result onMousePressed(int button) {
            int localY = CenterTerminalLayout.localMouseY(getContext(), getArea());
            int row = CenterTerminalLayout.hitRow(localY, 0, 13, first, items.size(), getArea().height);
            if (button != 0 || row < 0) return Result.IGNORE;
            int entry = items.get(row);
            select(entry < 0 ? (-entry - 1) * 6 + slot % 6 : entry);
            return Result.SUCCESS;
        }

        @Override
        public boolean onMouseScroll(UpOrDown direction, int amount) {
            first = Math.max(0, first + (direction == UpOrDown.UP ? -1 : 1));
            return true;
        }
    }

    private final class SelectedPack extends Surface<SelectedPack> {

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            TerminalUiStyle.SLOT_FRAME.draw(context, 0, 0, 18, 18, theme.getTheme());
            item(context, pack(selected, grade), 2, 2, 14);
        }
    }

    /** Interactive 2D construction diagram. Only the six lanes and 36 published pad positions are drawn. */
    private final class Miniature extends Surface<Miniature> {

        private final int[] px = new int[36], pz = new int[36], sx = new int[36], sy = new int[36];
        private int visibleMask, halfWidth, halfHeight;

        Miniature() {
            super(Alignment.Center);
            CenterStructure.visitAssemblyPads((pad, x, z) -> {
                px[pad] = x;
                pz[pad] = z;
            });
            tooltipBuilder(t -> {
                int lx = CenterTerminalLayout.localMouseX(getContext(), getArea());
                int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
                int pad = lx >= 0 && ly >= 0 ? padAt(lx, ly) : -1;
                if (pad >= 0) padTooltip(t, pad);
                else t.add(tr("terminal.scene_controls"));
            });
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            int width = getArea().width, height = getArea().height;
            visibleMask = 0;
            if (width <= 0 || height <= 0) return;
            GuiDraw.drawRect(0, 0, width, height, 0xFF151F27);
            for (int i = 10; i < width; i += 12) GuiDraw.drawRect(i, 0, 1, height, 0xFF22333B);
            for (int i = 10; i < height; i += 12) GuiDraw.drawRect(0, i, width, 1, 0xFF22333B);
            if (width < 72 || height < 72) return;
            int built = mask(), selectedSector = slot / 6;
            visibleMask = focused ? 1 << selectedSector : 63;
            float radius = Math.min(width, height) / 2f - 15;
            float cx = width / 2f, cy = height / 2f;
            if (focused) {
                cx -= (float) Math.cos(bearing(selectedSector)) * radius * .43f;
                cy -= (float) Math.sin(bearing(selectedSector)) * radius * .43f;
                radius *= 1.30f;
            }
            drawSectors(cx, cy, radius, built, selectedSector);
            float hub = radius * .185f;
            GuiDraw.drawCircle(cx - hub, cy - hub, hub * 2, 0xFF718891, 24);
            GuiDraw.drawCircle(cx - hub + 2, cy - hub + 2, hub * 2 - 4, 0xFF263742, 24);
            TerminalUiStyle.CHIP_NORMAL
                .draw(context, Math.round(cx) - 14, Math.round(cy) - 7, 28, 14, theme.getTheme());
            text(
                context,
                tier() < 0 ? "—" : tr("terminal.tier." + tier()),
                Math.round(cx) - 14,
                Math.round(cy) - 7,
                28,
                14,
                built != 0);

            float scale = radius / 110f;
            halfWidth = Math.max(6, Math.min(18, Math.round(scale * 8)));
            halfHeight = Math.max(4, Math.min(9, Math.round(scale * 4)));
            for (int i = 0; i < sx.length; i++) {
                if ((visibleMask & 1 << (i / 6)) == 0) continue;
                sx[i] = Math.round(cx + px[i] * scale);
                sy[i] = Math.round(cy + pz[i] * scale);
                boolean formed = (built & 1 << (i / 6)) != 0;
                int g = formed ? value("Grades", i) : 0, x = sx[i] - halfWidth, y = sy[i] - halfHeight;
                boolean selectedPad = i == slot;
                (selectedPad ? TerminalUiStyle.CHIP_ACTIVE : TerminalUiStyle.CHIP_NORMAL)
                    .draw(context, x, y, 2 * halfWidth, 2 * halfHeight, theme.getTheme());
                int stripe = formed ? 0xFF68808C : 0xFF3A4953;
                int labelInset = 2;
                if (g > 0) {
                    CenterModule module = moduleAt(value("Modules", i));
                    stripe = usedInBatch(module) ? 0xFF83DDBC : 0xFFDEAC6A;
                    if (halfWidth >= 12) {
                        int iconSize = Math.min(2 * halfHeight - 2, halfWidth - 2);
                        item(context, pack(module, g), x + 2, sy[i] - iconSize / 2, iconSize);
                        labelInset += iconSize;
                    }
                }
                GuiDraw.drawRect(x + 1, y + 2, 1, 2 * halfHeight - 4, stripe);
                text(
                    context,
                    SLOT_CODES[i % 6],
                    x + labelInset,
                    y,
                    2 * halfWidth - labelInset - 2,
                    2 * halfHeight,
                    selectedPad);
            }
            markTooltipDirty();
        }

        private void drawSectors(float cx, float cy, float radius, int built, int selectedSector) {
            float halfGap = Math.min(2.5f, radius * .055f);
            float border = Math.max(1, radius * .022f);
            Platform.setupDrawColor();
            Platform.startDrawing(Platform.DrawMode.QUADS, Platform.VertexFormat.POS_COLOR, buffer -> {
                for (int sector = 0; sector < 6; sector++) {
                    if ((visibleMask & 1 << sector) == 0) continue;
                    double angle = bearing(sector);
                    boolean present = (built & 1 << sector) != 0;
                    band(
                        buffer,
                        cx,
                        cy,
                        radius * .22f,
                        radius,
                        angle,
                        halfGap,
                        present ? sector == selectedSector ? 0xFFDBAC72 : 0xFF6B8592 : 0xFF3E515C);
                    band(
                        buffer,
                        cx,
                        cy,
                        radius * .22f + border,
                        radius - border,
                        angle,
                        halfGap + border,
                        present ? 0xFF324653 : 0xFF222F3A);
                    band(
                        buffer,
                        cx,
                        cy,
                        radius * .47f,
                        radius * .48f,
                        angle,
                        halfGap + border,
                        present ? 0xFF7C7770 : 0xFF41515B);
                    band(
                        buffer,
                        cx,
                        cy,
                        radius * .725f,
                        radius * .74f,
                        angle,
                        halfGap + border,
                        present ? 0xFF718C97 : 0xFF41515B);
                    band(
                        buffer,
                        cx,
                        cy,
                        radius * .93f,
                        radius * .95f,
                        angle,
                        halfGap + border,
                        present ? 0xFF5B818B : 0xFF344952);
                }
            });
            Platform.endDrawColor();
        }

        private void band(BufferBuilder buffer, float cx, float cy, float inner, float outer, double angle,
            float halfGap, int color) {
            // Both endpoints lie the same distance from the radial divider, giving parallel sides to adjacent sectors.
            double innerHalf = Math.PI / 6 - Math.asin(halfGap / inner);
            double outerHalf = Math.PI / 6 - Math.asin(halfGap / outer);
            for (int t = 0; t < 8; t++) {
                double from = t / 4.0 - 1, to = (t + 1) / 4.0 - 1;
                vertex(buffer, cx, cy, inner, angle + innerHalf * from, color);
                vertex(buffer, cx, cy, inner, angle + innerHalf * to, color);
                vertex(buffer, cx, cy, outer, angle + outerHalf * to, color);
                vertex(buffer, cx, cy, outer, angle + outerHalf * from, color);
            }
        }

        private void vertex(BufferBuilder buffer, float cx, float cy, float radius, double angle, int color) {
            buffer.pos(cx + (float) Math.cos(angle) * radius, cy + (float) Math.sin(angle) * radius, 0)
                .color(color >> 16 & 255, color >> 8 & 255, color & 255, 255)
                .endVertex();
        }

        private double bearing(int sector) {
            return (2 - sector) * Math.PI / 3;
        }

        private int padAt(int x, int y) {
            int hit = -1, distance = Integer.MAX_VALUE;
            for (int i = 0; i < sx.length; i++) {
                if ((visibleMask & 1 << (i / 6)) == 0) continue;
                int dx = x - sx[i], dy = y - sy[i];
                int squared = dx * dx + dy * dy;
                if (Math.abs(dx) <= halfWidth && Math.abs(dy) <= halfHeight && squared < distance) {
                    hit = i;
                    distance = squared;
                }
            }
            return hit;
        }

        @Override
        public Result onMousePressed(int button) {
            int lx = CenterTerminalLayout.localMouseX(getContext(), getArea());
            int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
            int pad = lx >= 0 && ly >= 0 ? padAt(lx, ly) : -1;
            if (button != 0 || pad < 0) return Result.IGNORE;
            select(pad);
            return Result.SUCCESS;
        }
    }

    private final class PackPicker extends Surface<PackPicker> {

        private static final int CELL_W = 34, CELL_H = 22;

        PackPicker() {
            tooltipBuilder(t -> {
                int lx = CenterTerminalLayout.localMouseX(getContext(), getArea());
                int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
                CenterModule module = at(lx, ly);
                if (module != null) {
                    ItemStack stack = pack(module, grade);
                    for (String line : stack.getTooltip(GTSteamReborn.proxy.getClientPlayer(), false)) t.add(line);
                }
            });
        }

        private CenterModule at(int x, int y) {
            int total = 0;
            for (CenterModule module : MODULES) if (module.kind == kind()) total++;
            int index = CenterTerminalLayout.hitGrid(x, y, 0, 0, CELL_W, CELL_H, 5, 3, 0, total);
            if (index < 0) return null;
            for (CenterModule module : MODULES) if (module.kind == kind() && index-- == 0) return module;
            return null;
        }

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            int index = 0;
            for (CenterModule module : MODULES) {
                if (module.kind != kind()) continue;
                int x = (index % 5) * CELL_W, y = (index++ / 5) * CELL_H;
                (module == selected ? TerminalUiStyle.CHIP_ACTIVE : TerminalUiStyle.SLOT_FRAME)
                    .draw(context, x + 1, y + 1, CELL_W - 2, CELL_H - 2, theme.getTheme());
                item(context, pack(module, grade), x + 9, y + 1, 13);
                text(context, Integer.toString(count(module, grade)), x + 23, y + 1, 10, 10, false);
                text(context, tr("assembly.short." + module.key), x + 1, y + 14, CELL_W - 2, 7, module == selected);
            }
            markTooltipDirty();
        }

        @Override
        public Result onMousePressed(int button) {
            int lx = CenterTerminalLayout.localMouseX(getContext(), getArea());
            int ly = CenterTerminalLayout.localMouseY(getContext(), getArea());
            CenterModule module = at(lx, ly);
            if (button != 0 || module == null) return Result.IGNORE;
            selected = module;
            return Result.SUCCESS;
        }
    }

    private final class PackStock extends Surface<PackStock> {

        private int first;

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            int w = getArea().width, h = getArea().height;
            if (h < 13) return;
            int total = 0;
            for (CenterModule module : MODULES) if (allPacks || module.kind == kind()) total++;
            int visible = Math.max(0, (h - 13) / 13);
            first = Math.min(first, Math.max(0, total - visible));
            int contentW = total > visible ? w - 5 : w;
            TerminalUiStyle.CHIP_NORMAL.draw(context, 0, 0, contentW, 12, theme.getTheme());
            text(context, tr("terminal.stock_module"), 1, 0, contentW - 65, 12, false);
            text(context, tr("terminal.stock_input"), contentW - 63, 0, 31, 12, false);
            text(context, tr("terminal.stock_return"), contentW - 32, 0, 31, 12, false);
            int row = 0, index = 0;
            for (CenterModule module : MODULES) {
                if (!allPacks && module.kind != kind()) continue;
                if (index++ < first || 13 + (row + 1) * 13 > h) continue;
                int y = 13 + row++ * 13;
                if ((row & 1) == 0) GuiDraw.drawRect(0, y, contentW, 12, 0xFF30363D);
                GuiDraw.drawRect(0, y + 12, contentW, 1, 0xFF484E54);
                text(context, tr("assembly.short." + module.key), 1, y, contentW - 68, 12, module == selected);
                text(context, Integer.toString(count(module, grade)), contentW - 59, y, 25, 12, false);
                int returned = value("Returns", module.ordinal() * 3 + grade - 1);
                text(context, Integer.toString(returned), contentW - 28, y, 27, 12, false);
            }
            CenterTerminalLayout.drawScrollbar(w - 4, 13, h - 13, first, visible, total);
        }

        @Override
        public boolean onMouseScroll(UpOrDown direction, int amount) {
            int count = 0;
            for (CenterModule module : MODULES) if (allPacks || module.kind == kind()) count++;
            int max = Math.max(0, count - Math.max(1, (getArea().height - 13) / 13));
            first = Math.max(0, Math.min(max, first + (direction == UpOrDown.UP ? -1 : 1)));
            return true;
        }
    }

    private static final class StatRow {

        final ItemStack stack;
        final long[] amounts;

        StatRow(ItemStack stack, long[] amounts) {
            this.stack = stack;
            this.amounts = amounts;
        }
    }

    private final class Ledger extends Surface<Ledger> {

        private List<StatRow> rows = Collections.emptyList();
        private NBTTagList seen;
        private String query;
        private int first, filtered = -2;

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            String text = search.getText()
                .toLowerCase(Locale.ROOT)
                .trim();
            NBTTagList ledger = sync.ledger();
            if (seen != ledger || filtered != statsColumn || !text.equals(query)) {
                if (filtered != statsColumn || !text.equals(query)) first = 0;
                seen = ledger;
                filtered = statsColumn;
                query = text;
                rows = new ArrayList<>();
                for (int i = 0; i < ledger.tagCount(); i++) {
                    NBTTagCompound nbt = ledger.getCompoundTagAt(i);
                    ItemStack stack = ItemStack.loadItemStackFromNBT(nbt.getCompoundTag("Item"));
                    if (stack == null || !stack.getDisplayName()
                        .toLowerCase(Locale.ROOT)
                        .contains(query)
                        && !String.valueOf(net.minecraft.item.Item.itemRegistry.getNameForObject(stack.getItem()))
                            .toLowerCase(Locale.ROOT)
                            .contains(query))
                        continue;
                    long[] values = { nbt.getLong("C0"), nbt.getLong("C1"), nbt.getLong("C2") };
                    if (filtered < 0 || values[filtered] > 0) rows.add(new StatRow(stack, values));
                }
                if (filtered >= 0) rows.sort(
                    Comparator.comparingLong((StatRow row) -> row.amounts[filtered])
                        .reversed());
            }
            int width = getArea().width, col = width / 6;
            TerminalUiStyle.CHIP_NORMAL.draw(context, 0, 0, width, 17, theme.getTheme());
            text(context, tr("stats.item"), 6, 0, 3 * col, 17, true);
            for (int i = 0; i < 3; i++)
                text(context, tr("stats.column." + i), width - (3 - i) * col, 0, col, 17, i == filtered);
            int visible = Math.max(0, (getArea().height - 18) / 20);
            first = Math.min(first, Math.max(0, rows.size() - visible));
            for (int i = first; i < Math.min(first + visible, rows.size()); i++) {
                StatRow row = rows.get(i);
                int y = 18 + (i - first) * 20;
                if ((i & 1) != 0) GuiDraw.drawRect(0, y, width, 20, 0xFF394046);
                item(context, row.stack, 4, y + 2, 16);
                text(context, row.stack.getDisplayName(), 24, y, width - 3 * col - 25, 20, false);
                for (int j = 0; j < 3; j++) text(
                    context,
                    String.format(Locale.ROOT, "%,d", row.amounts[j]),
                    width - (3 - j) * col,
                    y,
                    col,
                    20,
                    filtered == j);
            }
            if (rows.isEmpty()) text(context, tr("stats.empty"), 6, 20, width - 12, 20, false);
            CenterTerminalLayout.drawScrollbar(width - 4, 18, getArea().height - 18, first, visible, rows.size());
        }

        @Override
        public boolean onMouseScroll(UpOrDown direction, int amount) {
            first = Math.max(0, first + (direction == UpOrDown.UP ? -1 : 1));
            return true;
        }
    }

    private final class PathTable extends Surface<PathTable> {

        private int first;

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            int width = getArea().width, height = getArea().height;
            TerminalUiStyle.CARD.draw(context, 0, 0, width, height, theme.getTheme());
            TerminalUiStyle.CHIP_NORMAL.draw(context, 1, 1, width - 2, 15, theme.getTheme());
            text(context, tr("calc.path"), 3, 1, width - 7, 15, true);
            GuiDraw.drawRect(2, 16, width - 4, 13, 0xFF30363D);
            text(context, tr("terminal.processes"), 3, 16, width / 2 - 4, 13, false);
            text(context, tr("terminal.path_outlet"), width / 2, 16, width / 2 - 6, 13, false);
            List<CenterGraph.Node> path = path();
            int visible = Math.max(1, (height - 30) / 21);
            first = Math.min(first, Math.max(0, path.size() - visible));
            int contentW = path.size() > visible ? width - 8 : width - 4;
            for (int i = first; i < Math.min(path.size(), first + visible); i++) {
                CenterGraph.Node node = path.get(i);
                int y = 29 + (i - first) * 21;
                if ((i & 1) != 0) GuiDraw.drawRect(2, y, contentW, 21, 0xFF2F343B);
                text(
                    context,
                    "#" + (i + 1) + " " + CenterGraphGui.processName(node.process),
                    3,
                    y,
                    contentW / 2 - 3,
                    20,
                    false);
                text(context, stepDestination(node), contentW / 2 + 1, y, contentW / 2 - 4, 20, true);
            }
            CenterTerminalLayout.drawScrollbar(width - 5, 29, height - 30, first, visible, path.size());
        }

        private String stepDestination(CenterGraph.Node node) {
            if (node.next >= 0 && node.next < path().size()) {
                return "→ #" + (node.next + 1) + " " + CenterGraphGui.processName(path().get(node.next).process);
            }
            if (node.next == CenterGraph.HANDOFF) {
                if (node.handoffGraphId <= 0) return "→ Handoff (Auto)";
                for (CenterGraph g : sync.snapshot()
                    .graphs()) {
                    if (g.id == node.handoffGraphId) {
                        return "→ Handoff: " + (g.name.isEmpty() ? "#" + g.id : g.name);
                    }
                }
                return "→ Handoff #" + node.handoffGraphId;
            }
            return "→ " + tr(node.next == CenterGraph.BUS ? "output" : "unconnected");
        }

        @Override
        public boolean onMouseScroll(UpOrDown direction, int amount) {
            first = Math.max(0, first + (direction == UpOrDown.UP ? -1 : 1));
            return true;
        }
    }

    private final class CalculationTable extends Surface<CalculationTable> {

        @Override
        public void onUpdate() {
            super.onUpdate();
            if (trialRequested && (sync.snapshot()
                .revision() != trialRevision || trialEnvironment != sync.previewRevision())) resetTrial();
            if (trialJob != null && trialJob.advance(4, 200_000)) {
                trialBatch = trialJob.batch();
                if (trialBatch != null) {
                    trialJob = null;
                    trialStatus = "terminal.trial_ready";
                    trialStatusArgs = new Object[0];
                } else {
                    int retry = CenterGraphPreview.retryLimit(trialJob);
                    if (retry > 0 && retry < trialRootLimit) {
                        trialRootLimit = retry;
                        trialJob = CenterGraphPreview.trial(
                            trialGraphSnapshot,
                            trialSampleSnapshot,
                            trialQuantity,
                            trialStateSnapshot,
                            trialRootLimit);
                        trialStatus = trialJob == null ? "terminal.trial_retry_failed" : "terminal.trial_retry";
                        trialStatusArgs = new Object[0];
                    } else {
                        CenterPlanner.Session finishedTrial = trialJob;
                        trialJob = null;
                        if (retry != 0) {
                            trialStatus = "terminal.trial_retry_failed";
                            trialStatusArgs = new Object[0];
                        } else {
                            recordTrialFailureStatus(finishedTrial);
                        }
                    }
                }
            }
        }

        private int first;
        private int formulaRow;
        private final IDrawable right = CriticalGuiStyle
            .fitted(() -> amount(formulaRow), () -> 0xFFE7DDC8, Alignment.CenterRight);

        @Override
        public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
            int w = getArea().width;
            TerminalUiStyle.CARD.draw(context, 0, 0, w, getArea().height, theme.getTheme());
            TerminalUiStyle.CHIP_NORMAL.draw(context, 1, 1, w - 2, 15, theme.getTheme());
            text(context, tr("calc.result"), 3, 1, w - 6, 15, true);
            List<String> chains = chainTimes();
            int visible = Math.max(1, (getArea().height - 63) / 15);
            int total = CALC_ROWS + 1 + chains.size();
            first = Math.min(first, Math.max(0, total - visible));
            for (int row = first; row < Math.min(total, first + visible); row++) {
                int y = 16 + (row - first) * 15;
                GuiDraw.drawRect(2, y, w - 4, 14, row == formula ? 0xFF474E58 : 0xFF2F343B);
                if (row < CALC_ROWS) {
                    text(context, tr("calc.row." + row), 3, y, w / 2, 14, row == formula);
                    formulaRow = row;
                    right.draw(context, w / 2, y, w / 2 - 3, 14, null);
                } else text(
                    context,
                    row == CALC_ROWS ? tr("calc.chains") : chains.get(row - CALC_ROWS - 1),
                    3,
                    y,
                    w - 6,
                    14,
                    row == CALC_ROWS);
            }
            int detail = getArea().height - 44;
            CenterTerminalLayout.drawScrollbar(w - 6, 16, Math.max(0, detail - 17), first, visible, total);
            GuiDraw.drawRect(2, detail, w - 4, 1, 0xFF434B53);
            text(context, tr("calc.row." + formula) + " · " + tr("calc.detail"), 3, detail + 3, w - 6, 14, true);
            text(context, tr("calc.formula." + formula), 3, detail + 18, w - 7, 20, false);
        }

        @Override
        public Result onMousePressed(int button) {
            if (button != 0) return Result.IGNORE;
            int localY = CenterTerminalLayout.localMouseY(getContext(), getArea());
            int row = CenterTerminalLayout.hitRow(localY, 16, 15, first, CALC_ROWS, getArea().height - 47);
            if (row < 0) return Result.IGNORE;
            formula = row;
            return Result.SUCCESS;
        }

        @Override
        public boolean onMouseScroll(UpOrDown direction, int amount) {
            first = Math.max(0, first + (direction == UpOrDown.UP ? -1 : 1));
            return true;
        }
    }

    private static ItemStack pack(CenterModule module, int grade) {
        return CenterModuleItems.stack(module, grade);
    }

    static ParentWidget<?> card(String name) {
        return new ParentWidget<>().name(name)
            .background(TerminalUiStyle.CARD);
    }

    private static ButtonWidget<?> button(String key, java.util.function.Supplier<String> label, Runnable action) {
        return CenterGraphGui.button(key, label, action);
    }

    static ParentWidget<?> label(java.util.function.Supplier<String> text) {
        return CriticalGuiStyle.label(text, () -> CriticalGuiStyle.TEXT_TITLE, Alignment.CenterLeft);
    }
}
