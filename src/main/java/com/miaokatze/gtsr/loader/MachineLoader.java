// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.loader;

import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.GTSRHatchElement;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.critical.CriticalMachineKind;
import com.miaokatze.gtsr.common.machine.MTEAirCompressor;
import com.miaokatze.gtsr.common.machine.MTEAmmoniaPlant;
import com.miaokatze.gtsr.common.machine.MTEAtmosphericCentrifuge;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;
import com.miaokatze.gtsr.common.machine.MTECriticalSingularityCompressor;
import com.miaokatze.gtsr.common.machine.MTECrustMatterAggregator;
import com.miaokatze.gtsr.common.machine.MTECrustSteamBorer;
import com.miaokatze.gtsr.common.machine.MTEDenseStateManipulator;
import com.miaokatze.gtsr.common.machine.MTEGearSteamCompressor;
import com.miaokatze.gtsr.common.machine.MTEHeavySteamTurbine;
import com.miaokatze.gtsr.common.machine.MTEKineticProcessingArray;
import com.miaokatze.gtsr.common.machine.MTELargeCokeOven;
import com.miaokatze.gtsr.common.machine.MTELargeGeothermalSteamBoiler;
import com.miaokatze.gtsr.common.machine.MTELargeSolarOverpressureArray;
import com.miaokatze.gtsr.common.machine.MTELargeSteamFurnace;
import com.miaokatze.gtsr.common.machine.MTEMegaSteamTurbineArray;
import com.miaokatze.gtsr.common.machine.MTEReinforcedBrickBlastFurnace;
import com.miaokatze.gtsr.common.machine.MTESiemensMartinFurnace;
import com.miaokatze.gtsr.common.machine.MTESingularityDrillingHub;
import com.miaokatze.gtsr.common.machine.MTESingularityDrillingNode;
import com.miaokatze.gtsr.common.machine.MTESingularityFluidInputCompartment;
import com.miaokatze.gtsr.common.machine.MTESingularityFluidOutputCompartment;
import com.miaokatze.gtsr.common.machine.MTESingularityMinerNode;
import com.miaokatze.gtsr.common.machine.MTESingularitySteamCompartment;
import com.miaokatze.gtsr.common.machine.MTESingularitySteamOutputCompartment;
import com.miaokatze.gtsr.common.machine.MTESpacetimeCalibration;
import com.miaokatze.gtsr.common.machine.MTESteamFluidDrill;
import com.miaokatze.gtsr.common.machine.MTESteamHubArray;
import com.miaokatze.gtsr.common.machine.MTESteamSingularityEntangler;
import com.miaokatze.gtsr.common.machine.MTEVeinSteamPyrolyzer;
import com.miaokatze.gtsr.common.machine.MTEWaterHubArray;
import com.miaokatze.gtsr.common.machine.base.HubMaterial;
import com.miaokatze.gtsr.common.machine.base.MTEDistilledWaterHatch;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRRedstoneHatch;
import com.miaokatze.gtsr.common.machine.base.MTEHatchHighPressureSteamInput;
import com.miaokatze.gtsr.common.machine.base.MTEHatchPressureSteamInput;
import com.miaokatze.gtsr.common.machine.base.MTEHighPressureFluidCoolingHatch;
import com.miaokatze.gtsr.common.machine.base.MTEHubStorageUnit;
import com.miaokatze.gtsr.common.machine.base.MTEMaterialHubStorageUnit;
import com.miaokatze.gtsr.common.machine.base.MTEMegaAirInputHatch;
import com.miaokatze.gtsr.common.machine.base.MTEOverpressureHubStorageUnit;
import com.miaokatze.gtsr.common.machine.base.MTEOverpressureSteamCacheNode;
import com.miaokatze.gtsr.common.machine.base.MTEOverpressureTurbineInputHatch;
import com.miaokatze.gtsr.common.machine.base.MTEOverpressureWaterCacheNode;
import com.miaokatze.gtsr.common.machine.base.MTEPressureSteamCoolingHatch;
import com.miaokatze.gtsr.common.machine.base.MTEPressureSteamOutputHatch;
import com.miaokatze.gtsr.common.machine.base.MTEReinforcedHubStorageUnit;
import com.miaokatze.gtsr.common.machine.base.MTEReinforcedSteamCacheNode;
import com.miaokatze.gtsr.common.machine.base.MTEReinforcedWaterCacheNode;
import com.miaokatze.gtsr.common.machine.base.MTESteamCacheNode;
import com.miaokatze.gtsr.common.machine.base.MTESteamCoolingHatch;
import com.miaokatze.gtsr.common.machine.base.MTESteamHubInputHatch;
import com.miaokatze.gtsr.common.machine.base.MTESteamHubOutputHatch;
import com.miaokatze.gtsr.common.machine.base.MTESteamInputHatchGeneric;
import com.miaokatze.gtsr.common.machine.base.MTESteamOutputHatch;
import com.miaokatze.gtsr.common.machine.base.MTESteamOutputHatchGeneric;
import com.miaokatze.gtsr.common.machine.base.MTEWaterCacheNode;
import com.miaokatze.gtsr.common.machine.base.MTEWaterHubInputHatch;
import com.miaokatze.gtsr.common.machine.base.MTEWaterHubOutputHatch;
import com.miaokatze.gtsr.common.machine.cluster.MTEBasicLogisticsUnit;
import com.miaokatze.gtsr.common.machine.cluster.MTESteamMineralLogisticsCluster;
import com.miaokatze.gtsr.common.machine.cluster.MTEUnitCentrifuge;
import com.miaokatze.gtsr.common.machine.cluster.MTEUnitCrusher;
import com.miaokatze.gtsr.common.machine.cluster.MTEUnitFurnace;
import com.miaokatze.gtsr.common.machine.cluster.MTEUnitMagneticSeparator;
import com.miaokatze.gtsr.common.machine.cluster.MTEUnitOreWasher;
import com.miaokatze.gtsr.common.machine.cluster.MTEUnitParallelBooster;
import com.miaokatze.gtsr.common.machine.cluster.MTEUnitPrimaryBooster;
import com.miaokatze.gtsr.common.machine.cluster.MTEUnitSecondaryBooster;
import com.miaokatze.gtsr.common.machine.cluster.MTEUnitSifter;
import com.miaokatze.gtsr.common.machine.cluster.MTEUnitSpeedBooster;
import com.miaokatze.gtsr.common.machine.cluster.MTEUnitSteamSaverBooster;
import com.miaokatze.gtsr.common.machine.cluster.MTEUnitThermalCentrifuge;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalInputBusME;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalInputME;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalOutputBusME;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalOutputME;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;
import com.miaokatze.gtsr.common.machine.tcds.MTEThermoChemicalDenseSteamGenerator;
import com.miaokatze.gtsr.register.CreativeTabManager;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;

public class MachineLoader {

    public static void initMachines() {
        // O2-B03①：先灌入 api 层 GTSRHatchElement 的 machine 具体仓类（晚绑定注册表），
        // 须早于任何机器注册/结构检测/NEI 仓类查询
        GTSRHatchElement.registerMachineHatchClasses(
            MTESteamCoolingHatch.class,
            MTEPressureSteamCoolingHatch.class,
            MTEHatchPressureSteamInput.class,
            MTEHighPressureFluidCoolingHatch.class,
            MTEHatchHighPressureSteamInput.class);
        registerAllMachines();
        addItemsToCreativeTab();
    }

    private static void registerAllMachines() {
        if (MTEMineralIntegrationCenter.REGISTRATION_ENABLED) {
            GTSRItemList.OreIntegrationCenter.set(
                new MTEMineralIntegrationCenter(
                    MetaTileEntityID.ORE_INTEGRATION_CENTER.ID,
                    "gtsr.ore_integration_center",
                    "Mineral Processing Integration Center"));
        }
        GTSRItemList.CriticalLoom
            .set(new MTECriticalMachine(MetaTileEntityID.CRITICAL_LOOM.ID, "gtsr.critical.loom", "Mimetic Loom", null));
        GTSRItemList.CriticalSolar.set(
            new MTECriticalMachine(
                MetaTileEntityID.CRITICAL_SOLAR.ID,
                "gtsr.critical.solar",
                "Dimensional Irradiance Coupling Boiler",
                CriticalMachineKind.SOLAR));
        GTSRItemList.CriticalTurbine.set(
            new MTECriticalMachine(
                MetaTileEntityID.CRITICAL_TURBINE.ID,
                "gtsr.critical.turbine",
                "Supercritical Steam Pulse Power Core",
                CriticalMachineKind.TURBINE));
        GTSRItemList.CriticalProcessing.set(
            new MTECriticalMachine(
                MetaTileEntityID.CRITICAL_PROCESSING.ID,
                "gtsr.critical.processing",
                "Hyperstructural Processing Matrix",
                CriticalMachineKind.PROCESSING));
        GTSRItemList.CriticalEntangler.set(
            new MTECriticalMachine(
                MetaTileEntityID.CRITICAL_ENTANGLER.ID,
                "gtsr.critical.entangler",
                "Dual Singularity Coherence Coupler",
                CriticalMachineKind.ENTANGLER));
        GTSRItemList.CriticalSun.set(
            new MTECriticalMachine(
                MetaTileEntityID.CRITICAL_SUN.ID,
                "gtsr.critical.sun",
                "Artificial Stellar Confinement Core",
                CriticalMachineKind.SUN));
        GTSRItemList.CriticalDimension.set(
            new MTECriticalMachine(
                MetaTileEntityID.CRITICAL_DIMENSION.ID,
                "gtsr.critical.dimension",
                "Metric Phase Mapper",
                CriticalMachineKind.DIMENSION));
        GTSRItemList.CriticalBattery.set(
            new MTECriticalMachine(
                MetaTileEntityID.CRITICAL_BATTERY.ID,
                "gtsr.critical.battery",
                "Multiphase Chemical Energy Matrix",
                CriticalMachineKind.BATTERY));
        GTSRItemList.CriticalAssembly.set(
            new MTECriticalMachine(
                MetaTileEntityID.CRITICAL_ASSEMBLY.ID,
                "gtsr.critical.assembly",
                "Nonsequential Matter Compiler",
                CriticalMachineKind.ASSEMBLY));
        GTSRItemList.CriticalAccelerator.set(
            new MTECriticalMachine(
                MetaTileEntityID.CRITICAL_ACCELERATOR.ID,
                "gtsr.critical.accelerator",
                "Neutron Flux Pulse Energy Emitter",
                CriticalMachineKind.ACCELERATOR));
        // --- 单方块机器 ---
        GTSRItemList.SteamCacheNode.set(
            new MTESteamCacheNode(MetaTileEntityID.STEAM_CACHE_NODE.ID, "gtsr.steam.cache.node", "Steam Cache Node"));
        GTSRItemList.ReinforcedSteamCacheNode.set(
            new MTEReinforcedSteamCacheNode(
                MetaTileEntityID.REINFORCED_STEAM_CACHE_NODE.ID,
                "gtsr.reinforced.steam.cache.node",
                "Reinforced Steam Cache Node"));
        GTSRItemList.OverpressureHubStorageUnit.set(
            new MTEOverpressureHubStorageUnit(
                MetaTileEntityID.OVERPRESSURE_HUB_STORAGE_UNIT.ID,
                "gtsr.overpressure.hub.storage.unit",
                "Tungstensteel Hub Storage Unit"));
        GTSRItemList.WaterCacheNode.set(
            new MTEWaterCacheNode(
                MetaTileEntityID.WATER_CACHE_NODE.ID,
                "gtsr.water.cache.node",
                "Universal Fluid Cache Node"));
        // 耐压/超压通用流体缓存节点：全新 ID，无旧存档机器（同红石仓模式）
        GTSRItemList.ReinforcedWaterCacheNode.set(
            new MTEReinforcedWaterCacheNode(
                MetaTileEntityID.REINFORCED_WATER_CACHE_NODE.ID,
                "gtsr.reinforced.water.cache.node",
                "Reinforced Universal Fluid Cache Node"));
        GTSRItemList.OverpressureWaterCacheNode.set(
            new MTEOverpressureWaterCacheNode(
                MetaTileEntityID.OVERPRESSURE_WATER_CACHE_NODE.ID,
                "gtsr.overpressure.water.cache.node",
                "Overpressure Universal Fluid Cache Node"));
        // 奇点仓四件套（模式锁定）：蒸汽两仓绑蒸汽枢纽阵列、流体两仓绑蓄水枢纽阵列；
        // 全新 ID（单方块段 8-11），无旧存档机器
        GTSRItemList.SingularitySteamCompartment.set(
            new MTESingularitySteamCompartment(
                MetaTileEntityID.SINGULARITY_STEAM_COMPARTMENT.ID,
                "gtsr.singularity.steam.compartment",
                "Singularity Steam Compartment"));
        GTSRItemList.SingularitySteamOutputCompartment.set(
            new MTESingularitySteamOutputCompartment(
                MetaTileEntityID.SINGULARITY_STEAM_OUTPUT_COMPARTMENT.ID,
                "gtsr.singularity.steam.output.compartment",
                "Singularity Steam Output Compartment"));
        GTSRItemList.SingularityFluidInputCompartment.set(
            new MTESingularityFluidInputCompartment(
                MetaTileEntityID.SINGULARITY_FLUID_INPUT_COMPARTMENT.ID,
                "gtsr.singularity.fluid.input.compartment",
                "Singularity Fluid Input Compartment"));
        GTSRItemList.SingularityFluidOutputCompartment.set(
            new MTESingularityFluidOutputCompartment(
                MetaTileEntityID.SINGULARITY_FLUID_OUTPUT_COMPARTMENT.ID,
                "gtsr.singularity.fluid.output.compartment",
                "Singularity Fluid Output Compartment"));
        GTSRItemList.SingularityMinerNode.set(
            new MTESingularityMinerNode(
                MetaTileEntityID.SINGULARITY_MINER_NODE.ID,
                "gtsr.singularity.miner.node",
                "Singularity Miner Node"));
        GTSRItemList.SingularityDrillingNode.set(
            new MTESingularityDrillingNode(
                MetaTileEntityID.SINGULARITY_DRILLING_NODE.ID,
                "gtsr.singularity.drilling.node",
                "Singularity Drilling Node"));
        registerController(
            ControllerRevision.STEAM_SINGULARITY_ENTANGLER,
            "gtsr.steam.singularity.entangler",
            "Steam Singularity Entangler",
            MTESteamSingularityEntangler::new);
        registerController(
            ControllerRevision.CRITICAL_SINGULARITY_COMPRESSOR,
            "gtsr.critical.singularity.compressor",
            "Critical Singularity Compressor",
            MTECriticalSingularityCompressor::new);
        registerController(
            ControllerRevision.SPACETIME_CALIBRATION,
            "gtsr.spacetime.calibration",
            "Spacetime Singularity Calibration Engineering",
            MTESpacetimeCalibration::new);
        registerController(
            ControllerRevision.DENSE_STATE_MANIPULATOR,
            "gtsr.dense.state.manipulator",
            "Dense State Manipulator",
            MTEDenseStateManipulator::new);

        // --- 多方块机器: 存储枢纽及其仓室和模块 ---
        registerController(
            ControllerRevision.STEAM_HUB_ARRAY,
            "gtsr.steam.hub.array",
            "Steam Hub Array",
            MTESteamHubArray::new);
        registerController(
            ControllerRevision.WATER_HUB_ARRAY,
            "gtsr.water.hub.array",
            "Water Hub Array",
            MTEWaterHubArray::new);
        GTSRItemList.SteamHubInputHatch.set(
            new MTESteamHubInputHatch(
                MetaTileEntityID.STEAM_HUB_INPUT_HATCH.ID,
                "gtsr.steam.hub.input.hatch",
                "Steam Hub Input Hatch"));
        GTSRItemList.SteamHubOutputHatch.set(
            new MTESteamHubOutputHatch(
                MetaTileEntityID.STEAM_HUB_OUTPUT_HATCH.ID,
                "gtsr.steam.hub.output.hatch",
                "Steam Hub Output Hatch"));
        GTSRItemList.WaterHubInputHatch.set(
            new MTEWaterHubInputHatch(
                MetaTileEntityID.WATER_HUB_INPUT_HATCH.ID,
                "gtsr.water.hub.input.hatch",
                "Water Hub Input Hatch"));
        GTSRItemList.WaterHubOutputHatch.set(
            new MTEWaterHubOutputHatch(
                MetaTileEntityID.WATER_HUB_OUTPUT_HATCH.ID,
                "gtsr.water.hub.output.hatch",
                "Water Hub Output Hatch"));
        GTSRItemList.OverpressureTurbineInputHatch.set(
            new MTEOverpressureTurbineInputHatch(
                MetaTileEntityID.OVERPRESSURE_TURBINE_INPUT_HATCH.ID,
                "gtsr.overpressure.turbine.input.hatch",
                "Mega Overpressure Steam Input Hatch"));
        GTSRItemList.HubStorageUnit.set(
            new MTEHubStorageUnit(
                MetaTileEntityID.HUB_STORAGE_UNIT.ID,
                "gtsr.hub.storage.unit",
                "Bronze Hub Storage Unit"));
        GTSRItemList.ReinforcedHubStorageUnit.set(
            new MTEReinforcedHubStorageUnit(
                MetaTileEntityID.REINFORCED_HUB_STORAGE_UNIT.ID,
                "gtsr.reinforced.hub.storage.unit",
                "Steel Hub Storage Unit"));
        GTSRItemList.AluminiumHubStorageUnit.set(
            new MTEMaterialHubStorageUnit(
                MetaTileEntityID.ALUMINIUM_HUB_STORAGE_UNIT.ID,
                "gtsr.aluminium.hub.storage.unit",
                "Aluminium Hub Storage Unit",
                HubMaterial.ALUMINIUM));
        GTSRItemList.StainlessSteelHubStorageUnit.set(
            new MTEMaterialHubStorageUnit(
                MetaTileEntityID.STAINLESS_STEEL_HUB_STORAGE_UNIT.ID,
                "gtsr.stainless_steel.hub.storage.unit",
                "Stainless Steel Hub Storage Unit",
                HubMaterial.STAINLESS_STEEL));
        GTSRItemList.TitaniumHubStorageUnit.set(
            new MTEMaterialHubStorageUnit(
                MetaTileEntityID.TITANIUM_HUB_STORAGE_UNIT.ID,
                "gtsr.titanium.hub.storage.unit",
                "Titanium Hub Storage Unit",
                HubMaterial.TITANIUM));
        GTSRItemList.OverpressureSteamCacheNode.set(
            new MTEOverpressureSteamCacheNode(
                MetaTileEntityID.OVERPRESSURE_STEAM_CACHE_NODE.ID,
                "gtsr.overpressure.steam.cache.node",
                "Overpressure Steam Cache Node"));

        // --- 多方块机器: 蒸汽生产 ---
        registerController(
            ControllerRevision.LARGE_SOLAR_OVERPRESSURE_ARRAY,
            "gtsr.large.solar.overpressure.array",
            "Large Solar Overpressure Array",
            MTELargeSolarOverpressureArray::new);
        registerController(
            ControllerRevision.LARGE_GEOTHERMAL_STEAM_BOILER,
            "gtsr.large.geothermal.steam.boiler",
            "Large Geothermal Steam Boiler",
            MTELargeGeothermalSteamBoiler::new);

        // --- 多方块机器: 蒸汽产电 ---
        registerController(
            ControllerRevision.HEAVY_STEAM_TURBINE,
            "gtsr.heavy.steam.turbine",
            "Heavy Steam Turbine",
            MTEHeavySteamTurbine::new);
        registerController(
            ControllerRevision.MEGA_STEAM_TURBINE_ARRAY,
            "gtsr.mega.steam.turbine.array",
            "Mega Steam Turbine Array",
            MTEMegaSteamTurbineArray::new);

        // --- 多方块机器: 工作机器 ---
        registerController(
            ControllerRevision.STEAM_FLUID_DRILL,
            "gtsr.steam.fluid.drill",
            "Steam Fluid Drill",
            MTESteamFluidDrill::new);
        registerController(
            ControllerRevision.CRUST_STEAM_BORER,
            "gtsr.crust.steam.borer",
            "Crust Steam Borer",
            MTECrustSteamBorer::new);
        registerController(
            ControllerRevision.SINGULARITY_CRUST_STEAM_BORER,
            "gtsr.crust.matter.aggregator",
            "Crust Matter Aggregator",
            MTECrustMatterAggregator::new);
        registerController(
            ControllerRevision.VEIN_STEAM_PYROLYZER,
            "gtsr.vein.steam.pyrolyzer",
            "Vein Steam Pyrolyzer",
            MTEVeinSteamPyrolyzer::new);
        registerController(
            ControllerRevision.LARGE_STEAM_FURNACE,
            "gtsr.large.steam.furnace",
            "Large Steam Furnace",
            MTELargeSteamFurnace::new);
        registerController(
            ControllerRevision.AIR_COMPRESSOR,
            "gtsr.air_compressor",
            "Air Compressor",
            MTEAirCompressor::new);
        registerController(
            ControllerRevision.ATMOSPHERIC_CENTRIFUGE,
            "gtsr.atmospheric_centrifuge",
            "Atmospheric Centrifuge",
            MTEAtmosphericCentrifuge::new);
        registerController(
            ControllerRevision.KINETIC_PROCESSING_ARRAY,
            "gtsr.kinetic.processing.array",
            "Kinetic Processing Array",
            MTEKineticProcessingArray::new);

        // --- 多方块机器: 特殊机器 ---
        registerController(
            ControllerRevision.SINGULARITY_DRILLING_HUB,
            "gtsr.singularity.drilling.hub",
            "Singularity Drilling Hub",
            MTESingularityDrillingHub::new);

        // --- 多方块机器: 非典型蒸汽机 ---
        registerController(
            ControllerRevision.LARGE_COKE_OVEN,
            "gtsr.large.coke.oven",
            "Large Coke Oven",
            MTELargeCokeOven::new);
        registerController(
            ControllerRevision.SIEMENS_MARTIN_FURNACE,
            "gtsr.siemens.martin.furnace",
            "Siemens-Martin Furnace",
            MTESiemensMartinFurnace::new);
        GTSRItemList.ReinforcedBrickBlastFurnace.set(
            new MTEReinforcedBrickBlastFurnace(
                MetaTileEntityID.REINFORCED_BRICK_BLAST_FURNACE.ID,
                "gtsr.reinforced.brick.blast.furnace",
                "Reinforced Brick Blast Furnace"));
        registerController(
            ControllerRevision.AMMONIA_PLANT,
            "gtsr.ammonia.plant",
            "Ammonia Plant",
            MTEAmmoniaPlant::new);
        registerController(
            ControllerRevision.GEAR_STEAM_COMPRESSOR,
            "gtsr.gear.steam.compressor",
            "Gear Steam Compressor",
            MTEGearSteamCompressor::new);

        // --- 仓室 ---
        GTSRItemList.SteamInputHatchGeneric.set(
            new MTESteamInputHatchGeneric(
                MetaTileEntityID.STEAM_INPUT_HATCH_GENERIC.ID,
                "gtsr.steam.input.hatch",
                "Steam Input Hatch"));
        GTSRItemList.SteamOutputHatchGeneric.set(
            new MTESteamOutputHatchGeneric(
                MetaTileEntityID.STEAM_OUTPUT_HATCH_GENERIC.ID,
                "gtsr.steam.output.hatch.generic",
                "Output Hatch (Steam)"));
        GTSRItemList.PressureSteamHatch.set(
            new MTEHatchPressureSteamInput(
                MetaTileEntityID.PRESSURE_STEAM_HATCH.ID,
                "gtsr.pressure.steam.hatch",
                "Pressure Steam Hatch",
                0));
        GTSRItemList.HighPressureSteamHatch.set(
            new MTEHatchHighPressureSteamInput(
                MetaTileEntityID.HIGH_PRESSURE_STEAM_HATCH.ID,
                "gtsr.high_pressure.steam.hatch",
                "High-Pressure Steam Hatch",
                0));
        GTSRItemList.PressureSteamOutputHatch.set(
            new MTEPressureSteamOutputHatch(
                MetaTileEntityID.PRESSURE_STEAM_OUTPUT_HATCH.ID,
                "gtsr.pressure.steam.output.hatch",
                "Pressure Steam Output Hatch"));
        GTSRItemList.SteamOutputHatch.set(
            new MTESteamOutputHatch(
                MetaTileEntityID.STEAM_OUTPUT_HATCH.ID,
                "gtsr.steam.output.hatch",
                "Steam Output Hatch"));
        GTSRItemList.SteamCoolingHatch.set(
            new MTESteamCoolingHatch(
                MetaTileEntityID.STEAM_COOLING_HATCH.ID,
                "gtsr.steam.cooling.hatch",
                "Steam Cooling Hatch"));
        GTSRItemList.PressureSteamCoolingHatch.set(
            new MTEPressureSteamCoolingHatch(
                MetaTileEntityID.PRESSURE_STEAM_COOLING_HATCH.ID,
                "gtsr.pressure.steam.cooling.hatch",
                "Pressure Steam Cooling Hatch"));
        GTSRItemList.HighPressureFluidCoolingHatch.set(
            new MTEHighPressureFluidCoolingHatch(
                MetaTileEntityID.HIGH_PRESSURE_FLUID_COOLING_HATCH.ID,
                "gtsr.high_pressure.fluid.cooling.hatch",
                "High-Pressure Fluid Cooling Hatch"));
        // 巨型空气输入仓：仿照 GT5U 液态空气仓，仅允许空气/下界空气
        GTSRItemList.MegaAirInputHatch.set(
            new MTEMegaAirInputHatch(
                MetaTileEntityID.MEGA_AIR_INPUT_HATCH.ID,
                "gtsr.mega.air.input.hatch",
                "Mega Air Input Hatch"));
        // 蒸馏水仓：仿照 GT5U 蓄水仓（Reservoir Hatch），生成蒸馏水
        GTSRItemList.DistilledWaterHatch.set(
            new MTEDistilledWaterHatch(
                MetaTileEntityID.DISTILLED_WATER_HATCH.ID,
                "gtsr.distilled.water.hatch",
                "Distilled Water Hatch"));
        // 红石仓：任意多方块机器通用红石信号输出仓（267 为新 ID，无旧 ID 转换需求）
        GTSRItemList.RedstoneHatch
            .set(new MTEGTSRRedstoneHatch(MetaTileEntityID.REDSTONE_HATCH.ID, "gtsr.redstone_hatch", "Redstone Hatch"));
        GTSRItemList.CriticalInputHatchME.set(
            new MTEHatchCriticalInputME(
                MetaTileEntityID.CRITICAL_INPUT_HATCH_ME.ID,
                "gtsr.critical.me.input_hatch",
                "Critical Stocking Input Hatch (ME)"));
        GTSRItemList.CriticalInputBusME.set(
            new MTEHatchCriticalInputBusME(
                MetaTileEntityID.CRITICAL_INPUT_BUS_ME.ID,
                "gtsr.critical.me.input_bus",
                "Critical Stocking Input Bus (ME)"));
        GTSRItemList.CriticalOutputHatchME.set(
            new MTEHatchCriticalOutputME(
                MetaTileEntityID.CRITICAL_OUTPUT_HATCH_ME.ID,
                "gtsr.critical.me.output_hatch",
                "Critical Output Hatch (ME)"));
        GTSRItemList.CriticalOutputBusME.set(
            new MTEHatchCriticalOutputBusME(
                MetaTileEntityID.CRITICAL_OUTPUT_BUS_ME.ID,
                "gtsr.critical.me.output_bus",
                "Critical Output Bus (ME)"));

        // 蒸汽动力矿物处理物流工程集群（新 ID 段）
        GTSRItemList.ClusterController.set(
            new MTESteamMineralLogisticsCluster(
                MetaTileEntityID.CLUSTER_CONTROLLER.ID,
                "gtsr.cluster.controller",
                "[OLD] Steam Mineral Logistics Cluster"));
        GTSRItemList.ClusterUnitCrusher.set(
            new MTEUnitCrusher(
                MetaTileEntityID.CLUSTER_UNIT_CRUSHER.ID,
                "gtsr.cluster.unit.crusher",
                "[OLD] Cluster Crushing Unit"));
        GTSRItemList.ClusterUnitOreWasher.set(
            new MTEUnitOreWasher(
                MetaTileEntityID.CLUSTER_UNIT_ORE_WASHER.ID,
                "gtsr.cluster.unit.ore_washer",
                "[OLD] Cluster Ore Washing Unit"));
        GTSRItemList.ClusterUnitCentrifuge.set(
            new MTEUnitCentrifuge(
                MetaTileEntityID.CLUSTER_UNIT_CENTRIFUGE.ID,
                "gtsr.cluster.unit.centrifuge",
                "[OLD] Cluster Centrifuge Unit"));
        GTSRItemList.ClusterUnitThermalCentrifuge.set(
            new MTEUnitThermalCentrifuge(
                MetaTileEntityID.CLUSTER_UNIT_THERMOCENTRIFUGE.ID,
                "gtsr.cluster.unit.thermal_centrifuge",
                "[OLD] Cluster Thermal Centrifuge Unit"));
        GTSRItemList.ClusterUnitSifter.set(
            new MTEUnitSifter(
                MetaTileEntityID.CLUSTER_UNIT_SIFTER.ID,
                "gtsr.cluster.unit.sifter",
                "[OLD] Cluster Sifting Unit"));
        GTSRItemList.ClusterUnitMagneticSeparator.set(
            new MTEUnitMagneticSeparator(
                MetaTileEntityID.CLUSTER_UNIT_MAGNETIC_SEPARATOR.ID,
                "gtsr.cluster.unit.magnetic_separator",
                "[OLD] Cluster Magnetic Separation Unit"));
        GTSRItemList.ClusterUnitFurnace.set(
            new MTEUnitFurnace(
                MetaTileEntityID.CLUSTER_UNIT_FURNACE.ID,
                "gtsr.cluster.unit.furnace",
                "[OLD] Cluster Furnace Unit"));
        GTSRItemList.ClusterBoosterParallel.set(
            new MTEUnitParallelBooster(
                MetaTileEntityID.CLUSTER_BOOSTER_PARALLEL.ID,
                "gtsr.cluster.booster.parallel",
                "[OLD] Cluster Parallel Amplifier"));
        GTSRItemList.ClusterBoosterSpeed.set(
            new MTEUnitSpeedBooster(
                MetaTileEntityID.CLUSTER_BOOSTER_SPEED.ID,
                "gtsr.cluster.booster.speed",
                "[OLD] Cluster Speed Amplifier"));
        GTSRItemList.ClusterBoosterPrimary.set(
            new MTEUnitPrimaryBooster(
                MetaTileEntityID.CLUSTER_BOOSTER_PRIMARY.ID,
                "gtsr.cluster.booster.primary",
                "[OLD] Cluster Primary Output Amplifier"));
        GTSRItemList.ClusterBoosterSecondary.set(
            new MTEUnitSecondaryBooster(
                MetaTileEntityID.CLUSTER_BOOSTER_SECONDARY.ID,
                "gtsr.cluster.booster.secondary",
                "[OLD] Cluster Secondary Output Amplifier"));
        GTSRItemList.ClusterBoosterSteamSaver.set(
            new MTEUnitSteamSaverBooster(
                MetaTileEntityID.CLUSTER_BOOSTER_STEAM_SAVER.ID,
                "gtsr.cluster.booster.steam_saver",
                "[OLD] Cluster Steam Saver Amplifier"));
        GTSRItemList.ClusterUnitLogistics.set(
            new MTEBasicLogisticsUnit(
                MetaTileEntityID.CLUSTER_UNIT_LOGISTICS.ID,
                "gtsr.cluster.unit.logistics",
                "[OLD] Cluster Logistics Unit"));

        // --- 多方块机器: 热化学致密蒸汽发生系统（全新 ID 109，无旧存档机器）---
        registerController(
            ControllerRevision.TCDS_CONTROLLER,
            "gtsr.tcds.dense.steam.generator",
            "ThermoChemical Dense Steam Generator",
            MTEThermoChemicalDenseSteamGenerator::new);
    }

    @FunctionalInterface
    private interface ControllerFactory {

        IMetaTileEntity create(int id, String name, String regionalName);
    }

    private static void registerController(ControllerRevision revision, String name, String regionalName,
        ControllerFactory factory) {
        requireFreeControllerId(revision.oldId(), name);
        String newName = ControllerRevision.newName(name);
        requireFreeControllerId(revision.newId(), newName);
        factory.create(revision.oldId(), name, "[OLD] " + regionalName);
        revision.activeItem()
            .set(factory.create(revision.newId(), newName, regionalName));
    }

    private static void requireFreeControllerId(int id, String name) {
        if (id <= 0 || id >= GregTechAPI.METATILEENTITIES.length) {
            throw new IllegalStateException("GTSR controller " + name + " has out-of-range meta tile ID " + id);
        }
        IMetaTileEntity occupant = GregTechAPI.METATILEENTITIES[id];
        if (occupant != null) {
            throw new IllegalStateException(
                "GTSR controller " + name
                    + " cannot use meta tile ID "
                    + id
                    + " occupied by "
                    + occupant.getMetaName());
        }
    }

    /**
     * Add items to creative tab in the same order as MetaTileEntityID enum.
     */
    private static void addItemsToCreativeTab() {
        // --- 单方块机器 (1-5) ---
        CreativeTabManager.addItemToTab(GTSRItemList.SteamCacheNode.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ReinforcedSteamCacheNode.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.OverpressureSteamCacheNode.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.WaterCacheNode.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ReinforcedWaterCacheNode.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.OverpressureWaterCacheNode.get(1));
        // 奇点仓四件套：紧随缓存节点组（单方块段）
        CreativeTabManager.addItemToTab(GTSRItemList.SingularitySteamCompartment.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.SingularitySteamOutputCompartment.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.SingularityFluidInputCompartment.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.SingularityFluidOutputCompartment.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.SteamSingularityEntangler.get(1));
        // --- 多方块机器: 枢纽及仓室模块 (6-14) ---
        CreativeTabManager.addItemToTab(GTSRItemList.SteamHubArray.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.WaterHubArray.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.SteamHubInputHatch.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.SteamHubOutputHatch.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.WaterHubInputHatch.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.WaterHubOutputHatch.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.HubStorageUnit.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ReinforcedHubStorageUnit.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.AluminiumHubStorageUnit.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.StainlessSteelHubStorageUnit.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.TitaniumHubStorageUnit.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.OverpressureHubStorageUnit.get(1));
        // --- 多方块机器: 蒸汽生产 (15-16) ---
        CreativeTabManager.addItemToTab(GTSRItemList.LargeSolarOverpressureArray.get(1));
        // 蒸馏水仓：创造物品栏排序在大型超压太阳能阵列后面
        CreativeTabManager.addItemToTab(GTSRItemList.DistilledWaterHatch.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.LargeGeothermalSteamBoiler.get(1));
        // --- 多方块机器: 蒸汽产电及特殊仓室 (17-18) ---
        CreativeTabManager.addItemToTab(GTSRItemList.MegaSteamTurbineArray.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.HeavySteamTurbine.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.OverpressureTurbineInputHatch.get(1));
        // --- 多方块机器: 工作机器 (19-26) ---
        CreativeTabManager.addItemToTab(GTSRItemList.SteamFluidDrill.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.CrustSteamBorer.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.CrustMatterAggregator.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.VeinSteamPyrolyzer.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.LargeSteamFurnace.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.AirCompressor.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.AtmosphericCentrifuge.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.KineticProcessingArray.get(1));
        // --- 多方块机器: 特殊机器 (27-29) ---
        CreativeTabManager.addItemToTab(GTSRItemList.SingularityDrillingHub.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.SingularityMinerNode.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.SingularityDrillingNode.get(1));
        // --- 多方块机器: 非典型蒸汽机 (30-33) ---
        CreativeTabManager.addItemToTab(GTSRItemList.LargeCokeOven.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.SiemensMartinFurnace.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ReinforcedBrickBlastFurnace.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.AmmoniaPlant.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.GearSteamCompressor.get(1));
        // --- 仓室 (34-40) ---
        CreativeTabManager.addItemToTab(GTSRItemList.SteamInputHatchGeneric.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.SteamOutputHatchGeneric.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.PressureSteamHatch.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.HighPressureSteamHatch.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.PressureSteamOutputHatch.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.SteamOutputHatch.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.SteamCoolingHatch.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.PressureSteamCoolingHatch.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.HighPressureFluidCoolingHatch.get(1));
        // --- 仓室 (41) ---
        CreativeTabManager.addItemToTab(GTSRItemList.MegaAirInputHatch.get(1));
        // 红石仓：任意多方块机器通用红石信号输出仓
        CreativeTabManager.addItemToTab(GTSRItemList.RedstoneHatch.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.CriticalInputHatchME.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.CriticalInputBusME.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.CriticalOutputHatchME.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.CriticalOutputBusME.get(1));
        // --- 新增奇点机器 (43-44) ---
        CreativeTabManager.addItemToTab(GTSRItemList.CriticalSingularityCompressor.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.CriticalLoom.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.CriticalSolar.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.CriticalTurbine.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.CriticalSun.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.CriticalBattery.get(1));

        CreativeTabManager.addItemToTab(GTSRItemList.SpacetimeCalibration.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.DenseStateManipulator.get(1));
        // --- 集群家族：总控、七工作单元、五增幅器与物流单元（顺序与注册一致） ---
        CreativeTabManager.addItemToTab(GTSRItemList.ClusterController.get(1));
        if (MTEMineralIntegrationCenter.REGISTRATION_ENABLED) {
            CreativeTabManager.addItemToTab(GTSRItemList.OreIntegrationCenter.get(1));
        }
        CreativeTabManager.addItemToTab(GTSRItemList.ClusterUnitCrusher.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ClusterUnitOreWasher.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ClusterUnitCentrifuge.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ClusterUnitThermalCentrifuge.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ClusterUnitSifter.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ClusterUnitMagneticSeparator.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ClusterUnitFurnace.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ClusterBoosterParallel.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ClusterBoosterSpeed.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ClusterBoosterPrimary.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ClusterBoosterSecondary.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ClusterBoosterSteamSaver.get(1));
        CreativeTabManager.addItemToTab(GTSRItemList.ClusterUnitLogistics.get(1));
        // --- 热化学致密蒸汽发生系统（TCDS）控制器（109） ---
        CreativeTabManager.addItemToTab(GTSRItemList.TcdsController.get(1));
    }
}
