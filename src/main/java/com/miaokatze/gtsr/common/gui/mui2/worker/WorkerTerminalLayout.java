// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui.mui2.worker;

import java.util.Locale;
import java.util.OptionalLong;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidRegistry;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widget.WidgetTree;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.miaokatze.gtsr.common.gui.mui2.hub.HubClientText;
import com.miaokatze.miaoui.core.UiBehaviors;
import com.miaokatze.miaoui.skin.UiSkin;
import com.miaokatze.miaoui.widget.MiaoDisplay.MiaoCard;

import codegt.mui2.v7.modules.EmptyTelemetryState;
import codegt.mui2.v7.modules.HeroReadoutCard;
import codegt.mui2.v7.modules.SplitFlapCounter;
import codegt.mui2.v7.modules.StatusFooterDock;
import codegt.mui2.v7.modules.StatusFooterDock.DockTone;

/** Pairs the production node readings with the original supplies and inventory. */
public final class WorkerTerminalLayout {

    private static final String COPY = "gtsr.mui2.worker.";

    private WorkerTerminalLayout() {}

    /** The host supplies the current run's committed ore-block count when available. */
    public static void mount(ModularPanel panel, UiSkin.Context skin, int viewportWidth, BooleanSupplier miner,
        Supplier<WorkerUiSnapshot> snapshots, Supplier<String> receiptKey) {
        ParentWidget<?> body = (ParentWidget<?>) WidgetTree.findFirstWithNameNullable(panel, "worker_body");
        if (body == null || body.getChildren()
            .size() != 2) {
            throw new IllegalStateException("The production worker body changed");
        }
        Flow controls = (Flow) body.getChildren()
            .get(0);
        Widget<?> inventory = (Widget<?>) body.getChildren()
            .get(1);
        if (!body.remove(controls) || !body.remove(inventory)) {
            throw new IllegalStateException("Could not move worker controls");
        }
        Flow supplies = (Flow) controls.getChildren()
            .get(1);
        if (!controls.remove(supplies)) throw new IllegalStateException("Could not move worker supplies");

        int width = Math.min(446, viewportWidth - 12);
        int infoWidth = width - 184;
        int usable = infoWidth - 12;
        int inventoryX = infoWidth + 10;
        boolean compact = infoWidth < 222;
        int depthWidth = 86;
        int depthX = infoWidth - depthWidth - 9;
        int detailWidth = compact ? usable - 2 : depthX - 13;
        int statusWidth = Math.min(222, width - 154);

        panel.removeAll();
        panel.size(width, 218);
        MiaoCard header = new MiaoCard(skin).name("worker-header")
            .pos(5, 5)
            .size(width - 10, 22);
        IKey originalTitle = ((TextWidget<?>) take(controls, "worker_title")).getKey();
        header.child(
            IKey.dynamicKey(
                () -> originalTitle.get()
                    .isEmpty()
                        ? IKey.lang(miner.getAsBoolean() ? "gtsr.drilling.node_miner" : "gtsr.drilling.node_driller")
                        : originalTitle)
                .asWidget()
                .name("worker_title")
                .pos(7, 1)
                .size(width - statusWidth - 30, 20));
        TextWidget<?> status = (TextWidget<?>) take(controls, "worker_status");
        header.child(
            status.right(6)
                .top(3)
                .size(statusWidth, 18)
                .textAlign(Alignment.CenterRight));

        MiaoCard info = new MiaoCard(skin).name("worker-info")
            .pos(5, 30)
            .size(infoWidth, 156);
        mountMetric(info, skin, usable, miner, snapshots);
        info.child(
            take(controls, "worker_tier").pos(7, 72)
                .size(usable - 2, 12)
                .setEnabledIf(w -> snapshots.get() != null));
        info.child(
            take(controls, "worker_flag").pos(7, 85)
                .size(detailWidth, 12)
                .setEnabledIf(w -> snapshots.get() != null));
        info.child(
            take(controls, "worker_extra").pos(7, 98)
                .size(detailWidth, 12)
                .setEnabledIf(w -> snapshots.get() != null && miner.getAsBoolean()));
        TextWidget<?> hubHint = (TextWidget<?>) take(controls, "worker_hub_hint");
        hubHint.textAlign(Alignment.CenterLeft);
        info.child(
            compact ? hubHint.pos(7, 113)
                .size(depthX - 13, 36)
                : hubHint.pos(7, 137)
                    .size(usable - 2, 14));
        info.child(
            new SplitFlapCounter(skin, "worker_depth_readout").pos(depthX, compact ? 110 : 88)
                .size(depthWidth, compact ? 40 : 47)
                .title(() -> copy("gtsr.node.depth"))
                .value(() -> depthText(snapshots.get())));

        MiaoCard bags = new MiaoCard(skin).name("worker-inventory-card")
            .pos(inventoryX, 30)
            .size(169, 108);
        bags.child(
            label("worker-inventory-title", "gtsr.critical.inventory").pos(6, 3)
                .size(156, 16));
        bags.child(
            inventory.name("worker-inventory")
                .pos(4, 23));

        MiaoCard pipePanel = new MiaoCard(skin).name("worker-pipe-card")
            .pos(inventoryX, 143)
            .size(169, 43);
        pipePanel.child(
            label("worker-pipe-title", "gtsr.mui2.worker.pipes").pos(6, 1)
                .size(157, 17));
        pipePanel.child(
            supplies.name("worker-pipe-controls")
                .pos(6, 21)
                .size(156, 18));
        supplies.childPadding(4);
        ((Widget<?>) supplies.getChildren()
            .get(1)).size(97, 18);

        panel.child(header)
            .child(info)
            .child(pipePanel)
            .child(bags)
            .child(
                new StatusFooterDock(skin, "worker_receipt").pos(5, 193)
                    .size(width - 10, 20)
                    .tone(() -> receiptTone(receiptKey.get()))
                    .message(() -> copy(receiptKey.get())));
        UiBehaviors.fitInsideViewport(panel, 3);
    }

    private static void mountMetric(MiaoCard info, UiSkin.Context skin, int width, BooleanSupplier miner,
        Supplier<WorkerUiSnapshot> snapshots) {
        Supplier<OptionalLong> amount = () -> metricAmount(snapshots.get());
        Supplier<String> metric = () -> copy(COPY + (miner.getAsBoolean() ? "mined_this_run" : "last_extraction"));
        Supplier<String> detail = () -> copy(COPY + (miner.getAsBoolean() ? "mined_unit" : "extraction_period"));
        info.child(
            new HeroReadoutCard(skin, "worker_metric").pos(6, 5)
                .size(width, 65)
                .title(() -> miner.getAsBoolean() ? metric.get() : fluidName(snapshots.get()))
                .currentText(() -> amountText(amount.get(), miner.getAsBoolean()))
                .nextText(() -> miner.getAsBoolean() ? "" : metric.get())
                .deltaText(detail)
                .hoverSummary(
                    () -> miner.getAsBoolean() ? amountText(amount.get(), true) + " " + detail.get()
                        : fluidName(snapshots.get()) + " · " + amountText(amount.get(), false) + " · " + detail.get())
                .setEnabledIf(
                    w -> amount.get()
                        .isPresent()));
        info.child(
            new EmptyTelemetryState(skin, "worker_metric_empty").pos(6, 5)
                .size(width, 65)
                .title(metric)
                .subtitle(
                    () -> copy(
                        COPY + (snapshots.get() == null ? "waiting"
                            : miner.getAsBoolean() ? "no_count" : "no_extraction")))
                .setEnabledIf(
                    w -> !amount.get()
                        .isPresent()));
    }

    private static OptionalLong metricAmount(WorkerUiSnapshot snapshot) {
        if (snapshot == null) return OptionalLong.empty();
        if (snapshot.miner) return snapshot.minedBlocks;
        return snapshot.extracted > 0 ? OptionalLong.of(snapshot.extracted) : OptionalLong.empty();
    }

    private static String amountText(OptionalLong amount, boolean miner) {
        return amount.isPresent() ? String.format(Locale.ROOT, "%,d", amount.getAsLong()) + (miner ? "" : " L") : "";
    }

    private static String depthText(WorkerUiSnapshot snapshot) {
        return snapshot == null ? "-" : Long.toString(-(long) snapshot.depth);
    }

    private static String fluidName(WorkerUiSnapshot snapshot) {
        if (snapshot == null || snapshot.fluidName.isEmpty()) return copy(COPY + "unknown_fluid");
        return FluidRegistry.getFluid(snapshot.fluidName) == null ? snapshot.fluidName
            : HubClientText.fluid(snapshot.fluidName);
    }

    private static TextWidget<?> label(String name, String key) {
        return IKey.lang(key)
            .asWidget()
            .name(name)
            .textAlign(Alignment.CenterLeft);
    }

    private static DockTone receiptTone(String key) {
        switch (key) {
            case "gtsr.mui2.hub.pending":
                return DockTone.PENDING;
            case "gtsr.mui2.worker.upgraded":
                return DockTone.SUCCESS;
            case "gtsr.mui2.hub.rejected":
                return DockTone.ERROR;
            default:
                return DockTone.READY;
        }
    }

    private static String copy(String key) {
        return StatCollector.translateToLocal(key);
    }

    private static Widget<?> take(Flow controls, String name) {
        Widget<?> child = (Widget<?>) WidgetTree.findFirstWithNameNullable(controls, name);
        if (child == null || !controls.remove(child)) throw new IllegalStateException("Could not move " + name);
        return child;
    }
}
