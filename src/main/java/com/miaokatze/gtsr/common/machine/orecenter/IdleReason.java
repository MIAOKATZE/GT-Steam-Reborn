// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

/**
 * 19-state deterministic diagnostic reason for {@link MTEMineralIntegrationCenter}.
 * Pure-Java (zero MC/GT {@code <clinit>} dependency) so unit/property tests and UI widgets share one source of truth.
 */
public enum IdleReason {

    RUNNING("running", false),
    DISABLED("disabled", false),
    INCOMPLETE_STRUCTURE("incomplete_structure", true),
    MAINTENANCE_REQUIRED("maintenance_required", true),
    NO_GRAPHS("no_graphs", true),
    ALL_GRAPHS_DISABLED("all_graphs_disabled", true),
    NO_REQUIRED_PORTS("no_required_ports", true),
    NO_MODULES("no_modules", true),
    NO_INPUTS("no_inputs", false),
    NO_MATCHING_GRAPH("no_matching_graph", true),
    MISSING_MODULE_FOR_STEP("missing_module_for_step", true),
    INSUFFICIENT_ENERGY_HATCH_TIER("insufficient_energy_hatch_tier", true),
    INSUFFICIENT_ENERGY("insufficient_energy", true),
    INSUFFICIENT_STEAM("insufficient_steam", true),
    MISSING_FLUID("missing_fluid", true),
    NO_VALID_RECIPE("no_valid_recipe", true),
    OUTPUT_FULL("output_full", true),
    CHAIN_TARGET_BLOCKED("chain_target_blocked", true),
    QUEUE_WAITING("queue_waiting", false);

    public static final int STATE_COUNT = values().length;
    public static final String KEY_PREFIX = "gtsr.ore_center.idle.";

    public final String code;
    public final String translationKey;
    private final boolean error;

    IdleReason(String code, boolean error) {
        this.code = code;
        this.translationKey = KEY_PREFIX + code;
        this.error = error;
    }

    public boolean isError() {
        return error;
    }

    public static IdleReason fromName(String name) {
        if (name == null || name.isEmpty()) return NO_INPUTS;
        try {
            return valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return NO_INPUTS;
        }
    }

    /** Immutable diagnostic inputs used to deterministically resolve the active {@link IdleReason}. */
    public static final class Snapshot {

        public final boolean running;
        public final boolean allowedToWork;
        public final boolean structureFormed;
        public final boolean maintenanceRequired;
        public final boolean hasRequiredPorts;
        public final boolean hasModules;
        public final int configuredGraphCount;
        public final int enabledGraphCount;
        public final boolean outputFull;
        public final boolean hasAnyInput;
        public final boolean queueWaiting;
        public final boolean insufficientEnergyHatchTier;
        public final boolean insufficientEnergy;
        public final boolean insufficientSteam;
        public final boolean missingModuleForStep;
        public final boolean chainTargetBlocked;
        public final boolean missingFluid;
        public final boolean noMatchingGraph;

        public Snapshot(boolean running, boolean allowedToWork, boolean structureFormed, boolean maintenanceRequired,
            boolean hasRequiredPorts, boolean hasModules, int configuredGraphCount, int enabledGraphCount,
            boolean outputFull, boolean hasAnyInput, boolean queueWaiting, boolean insufficientEnergyHatchTier,
            boolean insufficientEnergy, boolean insufficientSteam, boolean missingModuleForStep,
            boolean chainTargetBlocked, boolean missingFluid, boolean noMatchingGraph) {
            this.running = running;
            this.allowedToWork = allowedToWork;
            this.structureFormed = structureFormed;
            this.maintenanceRequired = maintenanceRequired;
            this.hasRequiredPorts = hasRequiredPorts;
            this.hasModules = hasModules;
            this.configuredGraphCount = configuredGraphCount;
            this.enabledGraphCount = enabledGraphCount;
            this.outputFull = outputFull;
            this.hasAnyInput = hasAnyInput;
            this.queueWaiting = queueWaiting;
            this.insufficientEnergyHatchTier = insufficientEnergyHatchTier;
            this.insufficientEnergy = insufficientEnergy;
            this.insufficientSteam = insufficientSteam;
            this.missingModuleForStep = missingModuleForStep;
            this.chainTargetBlocked = chainTargetBlocked;
            this.missingFluid = missingFluid;
            this.noMatchingGraph = noMatchingGraph;
        }
    }

    /**
     * Deterministically resolves the single highest-priority {@link IdleReason} from a controller snapshot.
     * Priority order: runtime state -> structure/maintenance/ports/modules -> graph config -> output -> inputs/queue
     * -> specific planner/commit blockers -> fallback {@link #NO_VALID_RECIPE}.
     */
    public static IdleReason resolve(Snapshot s) {
        if (s == null) return INCOMPLETE_STRUCTURE;
        if (s.running) return RUNNING;
        if (!s.allowedToWork) return DISABLED;
        if (!s.structureFormed) return INCOMPLETE_STRUCTURE;
        if (s.maintenanceRequired) return MAINTENANCE_REQUIRED;
        if (!s.hasRequiredPorts) return NO_REQUIRED_PORTS;
        if (!s.hasModules) return NO_MODULES;
        if (s.configuredGraphCount <= 0) return NO_GRAPHS;
        if (s.enabledGraphCount <= 0) return ALL_GRAPHS_DISABLED;
        if (s.outputFull) return OUTPUT_FULL;
        if (!s.hasAnyInput) return NO_INPUTS;
        if (s.queueWaiting) return QUEUE_WAITING;
        if (s.insufficientEnergyHatchTier) return INSUFFICIENT_ENERGY_HATCH_TIER;
        if (s.insufficientEnergy) return INSUFFICIENT_ENERGY;
        if (s.insufficientSteam) return INSUFFICIENT_STEAM;
        if (s.missingModuleForStep) return MISSING_MODULE_FOR_STEP;
        if (s.chainTargetBlocked) return CHAIN_TARGET_BLOCKED;
        if (s.missingFluid) return MISSING_FLUID;
        if (s.noMatchingGraph) return NO_MATCHING_GRAPH;
        return NO_VALID_RECIPE;
    }
}
