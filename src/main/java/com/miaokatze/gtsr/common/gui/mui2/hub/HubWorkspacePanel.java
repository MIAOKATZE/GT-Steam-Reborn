// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui.mui2.hub;

import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.gui.mui2.ResponsiveTerminalPanel;
import com.miaokatze.gtsr.common.terminal.CacheHubTerminalData;
import com.miaokatze.gtsr.common.terminal.SingularityHubTerminalData;
import com.miaokatze.gtsr.common.terminal.TerminalUiType;
import com.miaokatze.miaoui.skin.BuiltinSkins;
import com.miaokatze.miaoui.skin.UiSkin;

import codegt.mui2.v7.modules.ConsequenceTelemetryBar.Tone;
import codegt.mui2.v7.modules.LongFluidReadout;
import codegt.mui2.v7.modules.StatusFooterDock.DockTone;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public final class HubWorkspacePanel extends ResponsiveTerminalPanel implements HubWorkspace.Session {

    private final TerminalUiType type;
    private final HubTerminalSession session;
    private final HubTerminalViewState view;
    private HubWorkspace workspace;
    private UiSkin.Context skin;
    private String language = "";
    private byte[] numericPayload;

    public HubWorkspacePanel(TerminalUiType type, HubTerminalSession session) {
        super(HubTerminalFactory.PANEL_NAME, 616, 304, BuiltinSkins.INDUSTRIAL);
        this.type = type;
        this.session = session;
        view = session.view;
        view.searchText = row -> HubClientText.name(row) + " "
            + row.type()
            + (row.cache == null ? "" : " " + HubClientText.fluid(row.cache.fluid) + " " + row.cache.fluid);
        onUpdateListener(panel -> consume());
    }

    @Override
    protected void layout(UiSkin.Context skin, int width, int height) {
        this.skin = skin;
        if (workspace != null) workspace.closeEditor();
        workspace = new HubWorkspace(this, skin, this, width, height);
        workspace.refreshEditor();
    }

    private void consume() {
        boolean wasAwaiting = session.awaiting;
        long revision = view.revision;
        session.consume(view);
        if (wasAwaiting && !session.awaiting && editing() && session.receiptKey.endsWith(".processed"))
            view.cancelEdit();
        if (revision != view.revision || wasAwaiting != session.awaiting) {
            validate();
            workspace.refreshEditor();
        }
        String current = HubClientText.language();
        boolean languageChanged = !language.equals(current);
        if (languageChanged) {
            language = current;
            view.refresh();
        }
        if (revision != view.revision || languageChanged) workspace.refreshDirectory();
    }

    @Override
    public boolean drilling() {
        return view.drilling;
    }

    @Override
    public boolean waiting() {
        return view.revision == 0;
    }

    @Override
    public int pageSize() {
        return HubTerminalViewState.PAGE_SIZE;
    }

    @Override
    public int count() {
        return Math.min(pageSize(), Math.max(0, view.filtered() - view.page * pageSize()));
    }

    @Override
    public String query() {
        return view.query;
    }

    @Override
    public void query(String value) {
        view.query(value);
        workspace.refreshDirectory();
    }

    @Override
    public String sort() {
        return text("gtsr.mui2.hub.sort." + view.sort);
    }

    @Override
    public void sortNext() {
        view.nextSort();
        workspace.refreshDirectory();
    }

    @Override
    public void page(int delta) {
        view.page(delta);
        workspace.refreshDirectory();
    }

    @Override
    public String page() {
        return (view.page + 1) + "/" + view.pages() + " (" + view.filtered() + "/" + view.total() + ")";
    }

    @Override
    public boolean pageAllowed(int delta) {
        return view.page + delta >= 0 && view.page + delta < view.pages();
    }

    @Override
    public void select(int index) {
        view.select(index);
    }

    @Override
    public boolean hasSelection() {
        return view.selectedRow() != null;
    }

    @Override
    public String rowName() {
        return HubClientText.name(view.selectedRow());
    }

    @Override
    public String selection() {
        return hasSelection() ? view.selectedRow().key.toString() : "";
    }

    @Override
    public boolean online() {
        return hasSelection() && view.selectedRow()
            .online();
    }

    @Override
    public String field() {
        return view.nameDraft();
    }

    @Override
    public void field(String value) {
        if (!session.awaiting) view.nameDraft(value);
    }

    @Override
    public String receipt() {
        return text(session.receiptKey);
    }

    @Override
    public boolean editing() {
        return view.editing != null;
    }

    @Override
    public String numeric() {
        return view.numericDraft;
    }

    @Override
    public int titleColor() {
        return skin.skin()
            .palette()
            .textTitle();
    }

    @Override
    public int mutedColor() {
        return skin.skin()
            .palette()
            .textMuted();
    }

    @Override
    public String title() {
        return text(switch (type) {
            case STEAM_HUB -> "gtsr.cache_hub_status.title.steam";
            case WATER_HUB -> "gtsr.cache_hub_status.title.water";
            default -> "gtsr.hub_status.title";
        });
    }

    @Override
    public ItemStack icon(int index) {
        return iconFor(view.row(index));
    }

    private static ItemStack iconFor(HubTerminalViewState.Row row) {
        if (row == null) return null;
        if (row.worker == null) return HubClientText.icon(row.type());
        return (row.worker.isMiner ? GTSRItemList.SingularityMinerNode : GTSRItemList.SingularityDrillingNode).get(1);
    }

    @Override
    public boolean selected(int index) {
        HubTerminalViewState.Row row = view.row(index);
        return row != null && row.key.equals(view.selected);
    }

    @Override
    public String row(int index, int column) {
        HubTerminalViewState.Row row = view.row(index);
        if (row == null) return "";
        return switch (column) {
            case 0 -> HubClientText.name(row);
            case 1 -> row.worker == null
                ? (row.online() ? HubClientText.fluid(row.cache.fluid) : text("gtsr.cache_hub_status.offline"))
                : text(row.worker.isMiner ? "gtsr.drilling.node_miner" : "gtsr.drilling.node_driller");
            case 3 -> row.key.toString();
            default -> row.worker == null
                ? number(
                    row.cache.stored) + " / " + number(row.cache.cap) + " L · " + number(row.cache.actualRate) + " L/s"
                : workerStatus(row);
        };
    }

    @Override
    public String rowLabel(int index, int column, int width) {
        return HubClientText.clip(row(index, column), width);
    }

    @Override
    public String columnValue(int index, int metric) {
        HubTerminalViewState.Row row = view.row(index);
        if (row == null || !row.online()) return "";
        if (row.worker != null) return metric == 0 ? "Mk" + (row.worker.tier + 1) : workerStatus(row);
        return metric == 1 ? compact(row.cache.actualRate) + " L/s"
            : compact(row.cache.stored) + "/" + compact(row.cache.cap) + " L";
    }

    @Override
    public String selectedReadout(int metric) {
        HubTerminalViewState.Row row = view.selectedRow();
        if (row == null || !row.online()) return "—";
        if (row.worker != null) return "Mk" + (row.worker.tier + 1);
        return compact(metric == 0 ? row.cache.stored : row.cache.actualRate);
    }

    @Override
    public String selectedLimit(int metric) {
        CacheHubTerminalData.CacheNodeInfo cache = cache();
        if (cache == null) return "";
        return text("gtsr.mui2.hub.deluxe." + (metric == 0 ? "limit" : "maximum")) + " "
            + compact(metric == 0 ? cache.cap : cache.maxRate);
    }

    @Override
    public String metric(int metric) {
        CacheHubTerminalData.CacheNodeInfo cache = cache();
        if (cache == null) return "";
        return metric == 0 ? number(cache.stored) + " / " + number(cache.cap) + " L"
            : number(cache.actualRate) + " / " + number(cache.maxRate) + " L/s";
    }

    @Override
    public double displayedRatio(int metric) {
        CacheHubTerminalData.CacheNodeInfo cache = cache();
        if (cache == null) return Double.NaN;
        long maximum = metric == 0 ? cache.cap : cache.maxRate;
        return maximum <= 0 ? Double.NaN : (double) (metric == 0 ? cache.stored : cache.actualRate) / maximum;
    }

    @Override
    public boolean workerFlag(int flag) {
        HubTerminalViewState.Row row = view.selectedRow();
        if (row == null || row.worker == null) return false;
        return switch (flag) {
            case 0 -> row.worker.allowed;
            case 1 -> row.worker.working;
            case 2 -> row.worker.retractable;
            default -> row.worker.recyclable;
        };
    }

    @Override
    public DockTone receiptTone() {
        return switch (session.receiptKey) {
            case "gtsr.mui2.hub.pending" -> DockTone.PENDING;
            case "gtsr.mui2.hub.rejected", "gtsr.cache_hub_status.invalid_value" -> DockTone.ERROR;
            case "gtsr.mui2.hub.processed" -> DockTone.SUCCESS;
            default -> editing() ? DockTone.DIRTY : DockTone.READY;
        };
    }

    @Override
    public String editorBaseline() {
        CacheHubTerminalData.CacheNodeInfo cache = cache();
        if (cache == null) return "";
        return number(rateEditor() ? cache.actualRate : cache.cap) + (rateEditor() ? " L/s" : " L");
    }

    @Override
    public String range() {
        CacheHubTerminalData.CacheNodeInfo cache = cache();
        if (cache == null) return "";
        return text("gtsr.cache_hub_status.range") + "  "
            + (rateEditor() ? "0 – " + number(cache.maxRate) + " L/s" : "1 – " + number(cache.maxCap) + " L");
    }

    @Override
    public String editPreview() {
        if (numericPayload == null) return text("gtsr.mui2.cache_terminal.whole_number");
        long value = java.nio.ByteBuffer.wrap(numericPayload)
            .getLong(16);
        if (rateEditor() && value == 0) return text("gtsr.mui2.cache_terminal.paused");
        CacheHubTerminalData.CacheNodeInfo cache = cache();
        if (!rateEditor() && cache != null && value < cache.stored)
            return text("gtsr.mui2.cache_terminal.intake_paused");
        return "→ " + number(value) + (rateEditor() ? " L/s" : " L");
    }

    @Override
    public Tone editTone() {
        return numericPayload == null ? Tone.INVALID : Tone.DRAFT_CHANGE;
    }

    @Override
    public void numeric(String value) {
        if (session.awaiting) return;
        view.numericDraft = value;
        validate();
    }

    private void validate() {
        numericPayload = null;
        if (!editing()) return;
        try {
            numericPayload = view.numericPayload(view.numericDraft);
        } catch (IllegalArgumentException invalid) {
            // Keep the draft so the player can correct the value.
        }
    }

    private boolean rateEditor() {
        return view.editingAction == CacheHubTerminalData.ACTION_SET_RATE;
    }

    private CacheHubTerminalData.CacheNodeInfo cache() {
        HubTerminalViewState.Row row = view.selectedRow();
        return row == null || !row.online() ? null : row.cache;
    }

    @Override
    public String hint(String key) {
        CacheHubTerminalData.CacheNodeInfo node = cache();
        return text(switch (key) {
            case "rate" -> "gtsr.cache_hub_status.rate_tip";
            case "capacity" -> "gtsr.cache_hub_status.cap_tip";
            case "auto" -> "gtsr.cache_hub_status.auto_tip";
            case "mode" -> node != null && node.out ? "gtsr.cache_hub_status.mode_tip_input"
                : "gtsr.cache_hub_status.mode_tip_output";
            default -> "gtsr.hub_status." + key;
        });
    }

    @Override
    public String actionName(String key) {
        CacheHubTerminalData.CacheNodeInfo node = cache();
        return text(switch (key) {
            case "edit-title" -> rateEditor() ? "gtsr.cache_hub_status.edit_rate"
                : "gtsr.cache_hub_status.edit_capacity";
            case "rate", "capacity" -> "gtsr.hub.control." + key;
            case "confirm", "cancel" -> "gtsr.cache_hub_status." + key;
            case "toggle" -> workerFlag(0) ? "gtsr.hub_status.stop" : "gtsr.hub_status.start";
            case "auto" -> node != null && node.auto ? "gtsr.hub.control.auto_on" : "gtsr.hub.control.auto_off";
            case "mode" -> node != null && node.out ? "gtsr.hub.control.hub_to_node" : "gtsr.hub.control.node_to_hub";
            default -> "gtsr.mui2.hub." + key;
        });
    }

    @Override
    public boolean allowed(String key) {
        if (session.awaiting) return false;
        if ("cancel".equals(key)) return editing();
        HubTerminalViewState.Row row = view.selectedRow();
        if (row == null) return false;
        return switch (key) {
            case "confirm" -> numericPayload != null;
            case "teleport" -> true;
            case "toggle", "upgrade" -> drilling();
            case "recycle" -> drilling() && row.worker.recyclable;
            case "mode" -> row.online() && row.cache != null && !row.cache.modeLocked;
            case "auto", "rate" -> row.online() && row.cache != null;
            case "capacity" -> row.capacity();
            case "rename" -> row.online();
            default -> false;
        };
    }

    @Override
    public void action(String key) {
        if (!allowed(key)) return;
        switch (key) {
            case "confirm" -> session.submit(view.editingAction, numericPayload);
            case "cancel" -> view.cancelEdit();
            case "rate", "capacity" -> {
                view.edit(
                    "rate".equals(key) ? CacheHubTerminalData.ACTION_SET_RATE
                        : CacheHubTerminalData.ACTION_SET_CAPACITY);
                validate();
            }
            case "rename" -> send(
                drilling() ? SingularityHubTerminalData.ACTION_RENAME : CacheHubTerminalData.ACTION_RENAME,
                null,
                view.nameDraft());
            case "teleport" -> send(CacheHubTerminalData.ACTION_TELEPORT, null, null);
            case "mode" -> send(CacheHubTerminalData.ACTION_SET_MODE, !cache().out, null);
            case "auto" -> send(CacheHubTerminalData.ACTION_SET_AUTO, !cache().auto, null);
            case "toggle" -> send(SingularityHubTerminalData.ACTION_TOGGLE, !workerFlag(0), null);
            case "recycle" -> send(SingularityHubTerminalData.ACTION_RECYCLE, null, null);
            case "upgrade" -> send(SingularityHubTerminalData.ACTION_UPGRADE, null, null);
            default -> throw new IllegalArgumentException(key);
        }
    }

    private void send(int action, Boolean target, String name) {
        session.submit(action, view.selectedPayload(target, name));
    }

    private static String workerStatus(HubTerminalViewState.Row row) {
        return text(
            !row.worker.allowed ? "gtsr.hub_status.status.stopped"
                : row.worker.working ? "gtsr.gui.status.running" : "gtsr.gui.status.idle");
    }

    private static String number(long amount) {
        return LongFluidReadout.formatGrouped(amount);
    }

    private static String compact(long amount) {
        return LongFluidReadout.formatCompact(amount);
    }

    private static String text(String key) {
        return StatCollector.translateToLocal(key);
    }
}
