// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.critical.CriticalMachineKind;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;

/** Default processing fixtures use the original geometry and ports. */
public final class TestLabCatalog {

    private TestLabCatalog() {}

    public static List<TestLabTask> tasks() {
        List<TestLabTask> tasks = new ArrayList<>();
        for (MetaTileEntityID id : MetaTileEntityID.values()) {
            // These require dedicated multi-fluid fixtures. Keep the generic UI probes.
            if (id == MetaTileEntityID.SINGULARITY_NEUTRON_SOURCE || id == MetaTileEntityID.SINGULARITY_FLUID_REACTOR
                || id == MetaTileEntityID.SINGULARITY_PROTON_SOURCE
                || id == MetaTileEntityID.DECAY_WAREHOUSE) continue;
            if (id == MetaTileEntityID.ORE_INTEGRATION_CENTER || ControllerRevision.isNewMeta(id.ID)) {
                continue;
            }
            if (isCriticalMegastructure(id)) {
                tasks.add(
                    new TestLabCriticalTask(
                        id.name()
                            .substring("CRITICAL_".length())
                            .toLowerCase(java.util.Locale.ROOT)));
                continue;
            }
            if (TestLabHubTask.handles(id)) {
                tasks.add(new TestLabHubTask(id));
                continue;
            }
            if (id == MetaTileEntityID.SINGULARITY_DRILLING_HUB || id == MetaTileEntityID.SINGULARITY_MINER_NODE
                || id == MetaTileEntityID.SINGULARITY_DRILLING_NODE) {
                tasks.add(new TestLabDrillingTask(id));
                continue;
            }
            TestLabTask hatch = TestLabMachineTask.hatchTask(id);
            if (hatch != null) {
                tasks.add(hatch);
                continue;
            }
            tasks.add(new TestLabMachineTask(id, 1));
            switch (id) {
                case LARGE_COKE_OVEN:
                case LARGE_STEAM_FURNACE:
                case AIR_COMPRESSOR:
                case ATMOSPHERIC_CENTRIFUGE:
                case STEAM_FLUID_DRILL:
                case CRUST_STEAM_BORER:
                case VEIN_STEAM_PYROLYZER:
                case LARGE_GEOTHERMAL_STEAM_BOILER:
                case LARGE_SOLAR_OVERPRESSURE_ARRAY:
                case GEAR_STEAM_COMPRESSOR:
                    tasks.add(new TestLabMachineTask(id, 2));
                    break;
                case HEAVY_STEAM_TURBINE:
                    tasks.add(new TestLabMachineTask(id, 2));
                    tasks.add(new TestLabMachineTask(id, 3));
                    break;
                default:
                    break;
            }
        }
        tasks.add(new TestLabFollowupTask("critical_recovery"));
        tasks.add(new TestLabFollowupTask("ammonia_payment"));
        tasks.add(new TestLabFollowupTask("pressure_hatches"));
        tasks.add(TestLabMachineTask.supercriticalAirCompressor(false));
        tasks.add(TestLabMachineTask.supercriticalAirCompressor(true));
        tasks.add(new TestLabFollowupTask("gtnl_hooks"));
        tasks.add(new TestLabAmmoniaNaturalTask(false));
        tasks.add(new TestLabAmmoniaNaturalTask(true));
        tasks.add(new TestLabSingularityProfile());
        tasks.add(new TestLabStoneBreakers());
        tasks.add(new TestLabRecipeConflicts());
        tasks.add(new TestLabProsperity());
        if (MTEMineralIntegrationCenter.REGISTRATION_ENABLED) {
            tasks.add(new TestLabNativeResearch());
            tasks.add(new TestLabIntegrationCenter(false));
            tasks.add(new TestLabIntegrationCenter(true));
            tasks.add(new TestLabIntegrationCenterMachine());
            tasks.add(new TestLabIntegrationCenterEntityPressure());
            tasks.addAll(TestLabCenterPerfWorkloads.all());
            tasks.add(new TestLabCenterPresetLoad());
            tasks.add(new TestLabCenterSaturation());
            tasks.add(new TestLabCenterSaturation(TestLabCenterSaturation.PREPARE_ID));
        }
        tasks.add(TestLabMachineTask.turbineReload(MetaTileEntityID.HEAVY_STEAM_TURBINE));
        tasks.add(TestLabMachineTask.turbineReload(MetaTileEntityID.MEGA_STEAM_TURBINE_ARRAY));
        tasks.addAll(
            TestLabRecoveryRestart.cases("center", "heavy", "mega", "critical_turbine", "center_long", "center_fault"));
        if (MTEMineralIntegrationCenter.REGISTRATION_ENABLED) {
            tasks.add(new TestLabCenterSaturation(TestLabCenterSaturation.COLD_ID));
            tasks.add(new TestLabCenterLongOutput());
            tasks.add(new TestLabCenterMePatternRollback());
        }
        tasks.add(TestLabStructureContractTask.steamComponents());
        // Slots address physical stations in existing TestLab worlds. Append new stations.
        tasks.add(new TestLabIsotopeIndustry());
        tasks.addAll(TestLabRecoveryRestart.cases("entangler"));
        tasks.add(new TestLabRoyalCourt());
        return Collections.unmodifiableList(tasks);
    }

    static boolean isCriticalMegastructure(MetaTileEntityID id) {
        return id == MetaTileEntityID.CRITICAL_LOOM || Arrays.stream(CriticalMachineKind.values())
            .anyMatch(
                kind -> id.name()
                    .equals("CRITICAL_" + kind.name()));
    }

    public static boolean isExplicitRegression(String id) {
        for (TestLabTask task : tasks()) if (task.id()
            .equals(id)) return !TestLabMetadata.defaultIncluded(task);
        return false;
    }

    public static List<String> machineIds() {
        List<String> result = new ArrayList<>();
        for (MetaTileEntityID id : MetaTileEntityID.values()) {
            if (id == MetaTileEntityID.ORE_INTEGRATION_CENTER && !MTEMineralIntegrationCenter.REGISTRATION_ENABLED)
                continue;
            result.add(
                id.name()
                    .toLowerCase(java.util.Locale.ROOT));
        }
        return Collections.unmodifiableList(result);
    }
}
