// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui;

import java.util.function.Supplier;

import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.sync.BooleanSyncValue;
import com.cleanroommc.modularui.value.sync.GenericSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.miaokatze.gtsr.common.critical.CriticalMachineKind;
import com.miaokatze.gtsr.common.gui.CriticalControllerLayout.Lamp;
import com.miaokatze.miaoui.skin.UiSkin;

import codegt.mui2.v7.modules.AnnunciatorLampBank.LampState;
import codegt.mui2.v7.modules.RuntimeDiagramLegend;
import codegt.mui2.v7.modules.StatusFooterDock.DockTone;

/** Presentation values come from the same S2C snapshot and actions as the production widget tree. */
public final class CriticalTerminalTelemetry implements CriticalControllerLayout.Telemetry {

    private static final int COPPER = 0xFFC48A50, GOLD = 0xFFEAC879, MUTED = 0xFF43535F, LIVE = 0xFF82B49B;
    private static final String POWER = "power";
    private static final String SOLAR_ROUTE = "ui.solar.change_route";
    private static final String STEAM_MODE = "ui.change_mode";
    private static final String SUN_PAUSE = "ui.sun.production_pause";

    private final Supplier<CriticalBusinessSnapshot> sample;
    private final BooleanSyncValue permitted;
    private final StringSyncValue actionName;
    private final StringSyncValue actionDetail;
    private final BooleanSyncValue actionAccepted;
    private final Supplier<String> armedAction;
    private CriticalMachineKind legendKind;

    private CriticalTerminalTelemetry(PanelSyncManager sync, Supplier<String> armedAction) {
        var snapshot = (GenericSyncValue<?, ?>) sync.findSyncHandlerNullable("critical.businessSnapshot", 0);
        if (snapshot == null) throw new IllegalStateException("Missing production Critical runtime snapshot");
        this.sample = () -> (CriticalBusinessSnapshot) snapshot.getValue();
        this.permitted = (BooleanSyncValue) sync.findSyncHandlerNullable("critical.permitted", 0);
        this.actionName = (StringSyncValue) sync.findSyncHandlerNullable("critical.actionName", 0);
        this.actionDetail = (StringSyncValue) sync.findSyncHandlerNullable("critical.actionDetail", 0);
        this.actionAccepted = (BooleanSyncValue) sync.findSyncHandlerNullable("critical.actionAccepted", 0);
        this.armedAction = armedAction;
    }

    public static void mount(ModularPanel panel, PanelSyncManager sync, UiSkin.Context skin, int width, int height,
        Supplier<String> armedAction) {
        CriticalControllerLayout.mount(panel, skin, width, height, new CriticalTerminalTelemetry(sync, armedAction));
    }

    @Override
    public boolean hasSample() {
        return !"ui.state.loading".equals(
            sample.get()
                .runtimeStatusKey());
    }

    @Override
    public boolean hasRuntime() {
        return hasSample() && sample.get()
            .runtimeCount() > 0;
    }

    @Override
    public boolean hasBatch() {
        return hasRuntime() && sample.get()
            .batchDuration() > 0;
    }

    @Override
    public boolean canUse() {
        return permitted.getValue();
    }

    @Override
    public String title() {
        return hasSample() ? tr("machine." + kind().key) : copy("title");
    }

    @Override
    public String primaryTitle() {
        return hasSample() ? tr(switch (kind()) {
            case BATTERY -> "ui.runtime.chemical.heat";
            case TURBINE -> "ui.runtime.steam.heat";
            case SOLAR -> "ui.runtime.solar.dimension";
            case SUN -> "ui.runtime.sun.reserve";
            default -> "ui.energy";
        }) : copy("primary");
    }

    @Override
    public String primaryValue() {
        if (!hasSample()) return copy("no_reading");
        CriticalBusinessSnapshot data = sample.get();
        String value = switch (kind()) {
            case BATTERY -> runtimeValue(data, "chemical.heat");
            case TURBINE -> runtimeValue(data, "steam.heat");
            case SOLAR -> runtimeValue(data, "solar.dimension");
            case SUN -> runtimeValue(data, "sun.sustain_power");
            default -> data.energy() + " / " + data.capacity() + " EU";
        };
        return value.isEmpty() ? copy("no_reading") : value;
    }

    @Override
    public String companion() {
        if (!hasSample()) return "";
        CriticalBusinessSnapshot data = sample.get();
        String value = switch (kind()) {
            case BATTERY -> runtimeValue(data, "chemical.efficiency");
            case TURBINE -> runtimeValue(data, "steam.multiplier");
            case SOLAR -> runtimeTranslation(data, "solar.route", "ui.solar.route.");
            case SUN -> runtimeValue(data, "sun.sustain_fuel");
            default -> "";
        };
        if (value.isEmpty()) return "";
        String label = switch (kind()) {
            case BATTERY -> tr("ui.runtime.chemical.efficiency");
            case TURBINE -> tr("ui.runtime.steam.multiplier");
            case SOLAR -> tr("ui.runtime.solar.route");
            case SUN -> "He-3";
            default -> "";
        };
        return label + "  " + value;
    }

    @Override
    public String scope() {
        CriticalBusinessSnapshot data = sample.get();
        return switch (kind()) {
            case SUN -> runtimeTranslation(data, "sun.phase", "ui.sun.phase.");
            case BATTERY -> runtimeTranslation(data, "sample_scope", "ui.chemical.sample_scope.");
            default -> runtimeTranslation(data, "sample_scope", "ui.sample_scope.");
        };
    }

    @Override
    public String lampLabel(Lamp lamp) {
        CriticalBusinessSnapshot data = sample.get();
        return copy(switch (lamp) {
            case STRUCTURE -> !hasSample() ? "structure"
                : data.dismantleRequested() ? "dismantling"
                    : data.structureDamaged() ? "damaged"
                        : data.structureChecking() ? "checking"
                            : data.construction.status() == 2 ? "formed" : "unbuilt";
            case POWER -> !hasSample() ? "power" : data.productionEnabled() ? "power_on" : "power_off";
            case BATCH -> !hasSample() ? "batch"
                : "runtime.working".equals(data.runtimeStatusKey()) ? "running"
                    : data.runtimeBlockerKey()
                        .isEmpty() ? "batch_idle" : "blocked";
            case SAMPLE -> hasSample() ? "sampled" : "sample";
        });
    }

    @Override
    public LampState lampState(Lamp lamp) {
        if (!hasSample()) return LampState.OFF;
        CriticalBusinessSnapshot data = sample.get();
        return switch (lamp) {
            case STRUCTURE -> data.structureDamaged() ? LampState.FAULT
                : data.structureChecking() || data.dismantleRequested() ? LampState.WARN
                    : data.construction.status() == 2 ? LampState.OK : LampState.OFF;
            case POWER -> data.productionEnabled() ? LampState.OK : LampState.OFF;
            case BATCH -> "runtime.working".equals(data.runtimeStatusKey()) ? LampState.OK
                : data.runtimeBlockerKey()
                    .isEmpty() ? LampState.OFF : LampState.WARN;
            case SAMPLE -> LampState.INFO;
        };
    }

    @Override
    public boolean showRouteControls() {
        return hasSample() && (kind() == CriticalMachineKind.SOLAR || kind() == CriticalMachineKind.SUN);
    }

    @Override
    public boolean controlAvailable(String action) {
        return canUse() && (!POWER.equals(action) || sample.get().construction.status() == 2);
    }

    @Override
    public String controlText(String action) {
        CriticalBusinessSnapshot data = sample.get();
        return switch (action) {
            case POWER -> hasSample() ? tr("ui.terminal.power.production." + data.productionEnabled()) : copy("power");
            case SOLAR_ROUTE -> {
                String route = runtimeTranslation(data, "solar.route", "ui.solar.route.");
                yield route.isEmpty() ? copy("route") : route;
            }
            case STEAM_MODE -> tr("steam_mode." + data.steamMode());
            case SUN_PAUSE -> {
                String pause = runtimeTranslation(data, "sun.production_paused", "ui.sun.production_pause.");
                yield pause.isEmpty() ? tr(SUN_PAUSE) : pause;
            }
            case "recipe_preview" -> tr("ui.terminal.action.recipe");
            default -> confirmation().equals(tr("ui.terminal.confirm_hint") + " ? " + tr(action))
                ? tr("ui.terminal.action.confirm")
                : tr(action);
        };
    }

    @Override
    public DockTone receiptTone() {
        if (!confirmation().isEmpty()) return DockTone.DIRTY;
        if (!actionName.getValue()
            .isEmpty()) return actionAccepted.getValue() ? DockTone.SUCCESS : DockTone.ERROR;
        return hasSample() ? DockTone.READY : DockTone.PENDING;
    }

    @Override
    public String receiptTag() {
        if (!confirmation().isEmpty()) return copy("confirm");
        if (actionName.getValue()
            .isEmpty()) return "";
        return actionAccepted.getValue() ? copy("accepted") : copy("incomplete");
    }

    @Override
    public String receiptMessage() {
        if (!confirmation().isEmpty()) return copy("confirm_again");
        if (!actionName.getValue()
            .isEmpty()) {
            String detail = actionDetail.getValue();
            return detail.isEmpty() ? tr(actionName.getValue()) : tr(detail);
        }
        CriticalBusinessSnapshot data = sample.get();
        String state = data.dismantleRequested() || data.structureDamaged() || data.structureChecking()
            ? data.engineeringStatusKey()
            : data.runtimeStatusKey();
        return hasSample() ? tr(state) : copy("waiting");
    }

    private String confirmation() {
        String action = armedAction.get();
        return action.isEmpty() ? "" : tr("ui.terminal.confirm_hint") + " ? " + tr(action);
    }

    @Override
    public void updateLegend(RuntimeDiagramLegend legend) {
        CriticalMachineKind kind = kind();
        if (kind == legendKind) return;
        legendKind = kind;
        legend.clearEntries();
        switch (kind) {
            case SOLAR -> {
                entry(legend, "supplied", LIVE);
                entry(legend, "output_full", COPPER);
                entry(legend, "dust", GOLD);
            }
            case TURBINE -> entry(legend, "steam", COPPER);
            case BATTERY -> entry(legend, "efficiency", GOLD);
            case SUN -> {
                entry(legend, "phase", GOLD);
                entry(legend, "sustain", COPPER);
            }
            default -> {}
        }
        entry(legend, "idle", MUTED);
    }

    private static void entry(RuntimeDiagramLegend legend, String label, int color) {
        legend.addEntry(tr("ui.terminal.legend." + label), color, false);
    }

    private CriticalMachineKind kind() {
        return sample.get()
            .configuration().kind;
    }

    private static String runtimeTranslation(CriticalBusinessSnapshot sample, String suffix, String prefix) {
        String value = runtimeValue(sample, suffix);
        if (value.isEmpty()) return "";
        String key = "gtsr.critical." + prefix + value;
        String localized = StatCollector.translateToLocal(key);
        return key.equals(localized) ? "" : localized;
    }

    private static String runtimeValue(CriticalBusinessSnapshot sample, String suffix) {
        String label = "ui.runtime." + suffix;
        for (int i = 0; i < sample.runtimeCount(); i++) {
            if (label.equals(sample.runtime(i, 0))) {
                String value = sample.runtime(i, 1);
                return "—".equals(value) ? "" : value;
            }
        }
        return "";
    }

    private static String tr(String suffix) {
        return StatCollector.translateToLocal("gtsr.critical." + suffix);
    }

    private static String copy(String suffix) {
        return CriticalControllerLayout.copy(suffix);
    }
}
