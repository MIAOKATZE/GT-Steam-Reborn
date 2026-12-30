// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.api.enums;

import java.util.HashMap;
import java.util.Map;

/** Registered controllers and their persistent structure identifiers. Retired IDs are reserved for old saves. */
public enum ControllerRevision {

    STEAM_HUB_ARRAY(50, MetaTileEntityID.STEAM_HUB_ARRAY_NEW, GTSRItemList.SteamHubArray, "steam-hub-array-new"),
    WATER_HUB_ARRAY(51, MetaTileEntityID.WATER_HUB_ARRAY_NEW, GTSRItemList.WaterHubArray, "water-hub-array-new"),
    SINGULARITY_DRILLING_HUB(52, MetaTileEntityID.SINGULARITY_DRILLING_HUB_NEW, GTSRItemList.SingularityDrillingHub,
        "singularity-drilling-hub-new-r2"),
    STEAM_FLUID_DRILL(100, MetaTileEntityID.STEAM_FLUID_DRILL_NEW, GTSRItemList.SteamFluidDrill,
        "steam-fluid-drill-dev"),
    CRUST_STEAM_BORER(101, MetaTileEntityID.CRUST_STEAM_BORER_NEW, GTSRItemList.CrustSteamBorer,
        "crust-steam-borer-new"),
    SINGULARITY_CRUST_STEAM_BORER(102, MetaTileEntityID.SINGULARITY_CRUST_STEAM_BORER_NEW,
        GTSRItemList.CrustMatterAggregator, "crust-matter-aggregator-dev"),
    VEIN_STEAM_PYROLYZER(103, MetaTileEntityID.VEIN_STEAM_PYROLYZER_NEW, GTSRItemList.VeinSteamPyrolyzer,
        "vein-steam-pyrolyzer-dev10"),
    LARGE_STEAM_FURNACE(104, MetaTileEntityID.LARGE_STEAM_FURNACE_NEW, GTSRItemList.LargeSteamFurnace,
        "large-steam-furnace-new"),
    AIR_COMPRESSOR(105, MetaTileEntityID.AIR_COMPRESSOR_NEW, GTSRItemList.AirCompressor, "air-compressor-new"),
    ATMOSPHERIC_CENTRIFUGE(106, MetaTileEntityID.ATMOSPHERIC_CENTRIFUGE_NEW, GTSRItemList.AtmosphericCentrifuge,
        "atmospheric-centrifuge-dev"),
    LARGE_GEOTHERMAL_STEAM_BOILER(107, MetaTileEntityID.LARGE_GEOTHERMAL_STEAM_BOILER_NEW,
        GTSRItemList.LargeGeothermalSteamBoiler, "large-geothermal-steam-boiler-new"),
    LARGE_SOLAR_OVERPRESSURE_ARRAY(108, MetaTileEntityID.LARGE_SOLAR_OVERPRESSURE_ARRAY_NEW,
        GTSRItemList.LargeSolarOverpressureArray, "large-solar-overpressure-array-dev"),
    TCDS_CONTROLLER(109, MetaTileEntityID.TCDS_CONTROLLER_NEW, GTSRItemList.TcdsController,
        "thermo-chemical-dense-steam-generator-dev"),
    MEGA_STEAM_TURBINE_ARRAY(150, MetaTileEntityID.MEGA_STEAM_TURBINE_ARRAY_NEW, GTSRItemList.MegaSteamTurbineArray,
        "mega-steam-turbine-array-new-r2"),
    KINETIC_PROCESSING_ARRAY(151, MetaTileEntityID.KINETIC_PROCESSING_ARRAY_NEW, GTSRItemList.KineticProcessingArray,
        "kinetic-processing-array-dev"),
    LARGE_COKE_OVEN(152, MetaTileEntityID.LARGE_COKE_OVEN_NEW, GTSRItemList.LargeCokeOven, "large-coke-oven-new"),
    SIEMENS_MARTIN_FURNACE(153, MetaTileEntityID.SIEMENS_MARTIN_FURNACE_NEW, GTSRItemList.SiemensMartinFurnace,
        "siemens-martin-furnace-dev"),
    AMMONIA_PLANT(154, MetaTileEntityID.AMMONIA_PLANT_NEW, GTSRItemList.AmmoniaPlant, "ammonia-plant-new"),
    GEAR_STEAM_COMPRESSOR(155, MetaTileEntityID.GEAR_STEAM_COMPRESSOR_NEW, GTSRItemList.GearSteamCompressor,
        "gear-steam-compressor-new"),
    HEAVY_STEAM_TURBINE(157, MetaTileEntityID.HEAVY_STEAM_TURBINE_NEW, GTSRItemList.HeavySteamTurbine,
        "heavy-steam-turbine-new-r2"),
    CRITICAL_SINGULARITY_COMPRESSOR(200, MetaTileEntityID.CRITICAL_SINGULARITY_COMPRESSOR_NEW,
        GTSRItemList.CriticalSingularityCompressor, "critical-singularity-compressor-new"),
    DENSE_STATE_MANIPULATOR(201, MetaTileEntityID.DENSE_STATE_MANIPULATOR_NEW, GTSRItemList.DenseStateManipulator,
        "dense-state-manipulator-dev"),
    STEAM_SINGULARITY_ENTANGLER(202, MetaTileEntityID.STEAM_SINGULARITY_ENTANGLER_NEW,
        GTSRItemList.SteamSingularityEntangler, "steam-singularity-entangler-dev"),
    SPACETIME_CALIBRATION(203, MetaTileEntityID.SPACETIME_CALIBRATION_NEW, GTSRItemList.SpacetimeCalibration,
        "spacetime-calibration-dev11"),

    ;

    private static final String NEW_SUFFIX = ".new";
    private static final Map<Integer, ControllerRevision> BY_META = new HashMap<>();
    private static final Map<Integer, ControllerRevision> BY_DEFAULT_NEW_META = new HashMap<>();

    static {
        for (ControllerRevision revision : values()) {
            BY_META.put(revision.newId(), revision);
            BY_DEFAULT_NEW_META.put(revision.newId.defaultId, revision);
        }
    }

    private final int oldId;
    private final MetaTileEntityID newId;
    private final GTSRItemList activeItem;
    private final String designId;

    ControllerRevision(int retiredRelative, MetaTileEntityID newId, GTSRItemList activeItem, String designId) {
        this.oldId = MetaTileEntityID.retiredControllerId(retiredRelative);
        this.newId = newId;
        this.activeItem = activeItem;
        this.designId = designId;
    }

    public int oldId() {
        return oldId;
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
        return BY_META.containsKey(id);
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
