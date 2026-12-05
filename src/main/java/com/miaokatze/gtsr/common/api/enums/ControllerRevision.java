// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.api.enums;

import java.util.HashMap;
import java.util.Map;

/** Controller pairs retained during the structure transition. Both meta IDs include the configured offset. */
public enum ControllerRevision {

    STEAM_HUB_ARRAY(MetaTileEntityID.STEAM_HUB_ARRAY, MetaTileEntityID.STEAM_HUB_ARRAY_NEW, GTSRItemList.SteamHubArray,
        "steam-hub-array-new"),
    WATER_HUB_ARRAY(MetaTileEntityID.WATER_HUB_ARRAY, MetaTileEntityID.WATER_HUB_ARRAY_NEW, GTSRItemList.WaterHubArray,
        "water-hub-array-new"),
    SINGULARITY_DRILLING_HUB(MetaTileEntityID.SINGULARITY_DRILLING_HUB, MetaTileEntityID.SINGULARITY_DRILLING_HUB_NEW,
        GTSRItemList.SingularityDrillingHub, "singularity-drilling-hub-new-r2"),
    STEAM_FLUID_DRILL(MetaTileEntityID.STEAM_FLUID_DRILL, MetaTileEntityID.STEAM_FLUID_DRILL_NEW,
        GTSRItemList.SteamFluidDrill, "steam-fluid-drill-dev"),
    CRUST_STEAM_BORER(MetaTileEntityID.CRUST_STEAM_BORER, MetaTileEntityID.CRUST_STEAM_BORER_NEW,
        GTSRItemList.CrustSteamBorer, "crust-steam-borer-new"),
    SINGULARITY_CRUST_STEAM_BORER(MetaTileEntityID.SINGULARITY_CRUST_STEAM_BORER,
        MetaTileEntityID.SINGULARITY_CRUST_STEAM_BORER_NEW, GTSRItemList.CrustMatterAggregator,
        "crust-matter-aggregator-dev"),
    VEIN_STEAM_PYROLYZER(MetaTileEntityID.VEIN_STEAM_PYROLYZER, MetaTileEntityID.VEIN_STEAM_PYROLYZER_NEW,
        GTSRItemList.VeinSteamPyrolyzer, "vein-steam-pyrolyzer-dev10"),
    LARGE_STEAM_FURNACE(MetaTileEntityID.LARGE_STEAM_FURNACE, MetaTileEntityID.LARGE_STEAM_FURNACE_NEW,
        GTSRItemList.LargeSteamFurnace, "large-steam-furnace-new"),
    AIR_COMPRESSOR(MetaTileEntityID.AIR_COMPRESSOR, MetaTileEntityID.AIR_COMPRESSOR_NEW, GTSRItemList.AirCompressor,
        "air-compressor-new"),
    ATMOSPHERIC_CENTRIFUGE(MetaTileEntityID.ATMOSPHERIC_CENTRIFUGE, MetaTileEntityID.ATMOSPHERIC_CENTRIFUGE_NEW,
        GTSRItemList.AtmosphericCentrifuge, "atmospheric-centrifuge-dev"),
    LARGE_GEOTHERMAL_STEAM_BOILER(MetaTileEntityID.LARGE_GEOTHERMAL_STEAM_BOILER,
        MetaTileEntityID.LARGE_GEOTHERMAL_STEAM_BOILER_NEW, GTSRItemList.LargeGeothermalSteamBoiler,
        "large-geothermal-steam-boiler-new"),
    LARGE_SOLAR_OVERPRESSURE_ARRAY(MetaTileEntityID.LARGE_SOLAR_OVERPRESSURE_ARRAY,
        MetaTileEntityID.LARGE_SOLAR_OVERPRESSURE_ARRAY_NEW, GTSRItemList.LargeSolarOverpressureArray,
        "large-solar-overpressure-array-dev"),
    TCDS_CONTROLLER(MetaTileEntityID.TCDS_CONTROLLER, MetaTileEntityID.TCDS_CONTROLLER_NEW, GTSRItemList.TcdsController,
        "thermo-chemical-dense-steam-generator-dev"),
    MEGA_STEAM_TURBINE_ARRAY(MetaTileEntityID.MEGA_STEAM_TURBINE_ARRAY, MetaTileEntityID.MEGA_STEAM_TURBINE_ARRAY_NEW,
        GTSRItemList.MegaSteamTurbineArray, "mega-steam-turbine-array-new-r2"),
    KINETIC_PROCESSING_ARRAY(MetaTileEntityID.KINETIC_PROCESSING_ARRAY, MetaTileEntityID.KINETIC_PROCESSING_ARRAY_NEW,
        GTSRItemList.KineticProcessingArray, "kinetic-processing-array-dev"),
    LARGE_COKE_OVEN(MetaTileEntityID.LARGE_COKE_OVEN, MetaTileEntityID.LARGE_COKE_OVEN_NEW, GTSRItemList.LargeCokeOven,
        "large-coke-oven-new"),
    SIEMENS_MARTIN_FURNACE(MetaTileEntityID.SIEMENS_MARTIN_FURNACE, MetaTileEntityID.SIEMENS_MARTIN_FURNACE_NEW,
        GTSRItemList.SiemensMartinFurnace, "siemens-martin-furnace-dev"),
    AMMONIA_PLANT(MetaTileEntityID.AMMONIA_PLANT, MetaTileEntityID.AMMONIA_PLANT_NEW, GTSRItemList.AmmoniaPlant,
        "ammonia-plant-new"),
    GEAR_STEAM_COMPRESSOR(MetaTileEntityID.GEAR_STEAM_COMPRESSOR, MetaTileEntityID.GEAR_STEAM_COMPRESSOR_NEW,
        GTSRItemList.GearSteamCompressor, "gear-steam-compressor-new"),
    HEAVY_STEAM_TURBINE(MetaTileEntityID.HEAVY_STEAM_TURBINE, MetaTileEntityID.HEAVY_STEAM_TURBINE_NEW,
        GTSRItemList.HeavySteamTurbine, "heavy-steam-turbine-new-r2"),
    CRITICAL_SINGULARITY_COMPRESSOR(MetaTileEntityID.CRITICAL_SINGULARITY_COMPRESSOR,
        MetaTileEntityID.CRITICAL_SINGULARITY_COMPRESSOR_NEW, GTSRItemList.CriticalSingularityCompressor,
        "critical-singularity-compressor-new"),
    DENSE_STATE_MANIPULATOR(MetaTileEntityID.DENSE_STATE_MANIPULATOR, MetaTileEntityID.DENSE_STATE_MANIPULATOR_NEW,
        GTSRItemList.DenseStateManipulator, "dense-state-manipulator-dev"),
    STEAM_SINGULARITY_ENTANGLER(MetaTileEntityID.STEAM_SINGULARITY_ENTANGLER,
        MetaTileEntityID.STEAM_SINGULARITY_ENTANGLER_NEW, GTSRItemList.SteamSingularityEntangler,
        "steam-singularity-entangler-dev"),
    SPACETIME_CALIBRATION(MetaTileEntityID.SPACETIME_CALIBRATION, MetaTileEntityID.SPACETIME_CALIBRATION_NEW,
        GTSRItemList.SpacetimeCalibration, "spacetime-calibration-dev11"),

    ;

    private static final String NEW_SUFFIX = ".new";
    private static final Map<Integer, ControllerRevision> BY_META = new HashMap<>();
    private static final Map<Integer, ControllerRevision> BY_DEFAULT_NEW_META = new HashMap<>();

    static {
        for (ControllerRevision revision : values()) {
            BY_META.put(revision.oldId(), revision);
            BY_META.put(revision.newId(), revision);
            BY_DEFAULT_NEW_META.put(revision.newId.defaultId, revision);
        }
    }

    private final MetaTileEntityID oldId;
    private final MetaTileEntityID newId;
    private final GTSRItemList activeItem;
    private final String designId;

    ControllerRevision(MetaTileEntityID oldId, MetaTileEntityID newId, GTSRItemList activeItem, String designId) {
        this.oldId = oldId;
        this.newId = newId;
        this.activeItem = activeItem;
        this.designId = designId;
    }

    public int oldId() {
        return oldId.ID;
    }

    public int newId() {
        return newId.ID;
    }

    public GTSRItemList activeItem() {
        return activeItem;
    }

    public String designId() {
        return designId;
    }

    public static ControllerRevision byMeta(int id) {
        return BY_META.get(id);
    }

    public static boolean isNewMeta(int id) {
        ControllerRevision revision = byMeta(id);
        return revision != null && revision.newId() == id;
    }

    /** Resolve a bundled new-controller stack, whose damage uses the default ID range. */
    public static int configuredNewMeta(int defaultMeta) {
        ControllerRevision revision = BY_DEFAULT_NEW_META.get(defaultMeta);
        return revision == null ? defaultMeta : revision.newId();
    }

    public static String newName(String oldName) {
        return oldName + NEW_SUFFIX;
    }

    public static boolean isNew(String name) {
        return name != null && name.endsWith(NEW_SUFFIX);
    }

    public static String originalName(String name) {
        return isNew(name) ? name.substring(0, name.length() - NEW_SUFFIX.length()) : name;
    }
}
