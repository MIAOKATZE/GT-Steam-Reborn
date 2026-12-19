// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.api.enums;

import com.miaokatze.gtsr.config.Config;

public enum MetaTileEntityID {

    // --- 单方块机器段（相对 0-49；0-3 已腾挪预留） ---
    STEAM_CACHE_NODE(6),
    REINFORCED_STEAM_CACHE_NODE(7),
    OVERPRESSURE_STEAM_CACHE_NODE(8),
    WATER_CACHE_NODE(9),
    // 0-3 预留；矿工/钻井节点位置保持不动
    SINGULARITY_MINER_NODE(4),
    SINGULARITY_DRILLING_NODE(5),
    REINFORCED_WATER_CACHE_NODE(10),
    OVERPRESSURE_WATER_CACHE_NODE(11),
    // 12-15 预留；奇点仓四件套使用新位置
    SINGULARITY_STEAM_COMPARTMENT(16),
    SINGULARITY_STEAM_OUTPUT_COMPARTMENT(17),
    SINGULARITY_FLUID_INPUT_COMPARTMENT(18),
    SINGULARITY_FLUID_OUTPUT_COMPARTMENT(19),

    // --- 多方块机器: 枢纽段 (相对 50-99) ---
    STEAM_HUB_ARRAY(50),
    WATER_HUB_ARRAY(51),
    SINGULARITY_DRILLING_HUB(52),
    STEAM_HUB_ARRAY_NEW(53),
    WATER_HUB_ARRAY_NEW(54),
    SINGULARITY_DRILLING_HUB_NEW(55),

    // --- 多方块机器: 蒸汽基类段 (相对 100-119) ---
    STEAM_FLUID_DRILL(100),
    CRUST_STEAM_BORER(101),
    SINGULARITY_CRUST_STEAM_BORER(102),
    VEIN_STEAM_PYROLYZER(103),
    LARGE_STEAM_FURNACE(104),
    AIR_COMPRESSOR(105),
    ATMOSPHERIC_CENTRIFUGE(106),
    LARGE_GEOTHERMAL_STEAM_BOILER(107),
    LARGE_SOLAR_OVERPRESSURE_ARRAY(108),
    // TCDS 控制器：绝对 ID 14809。硬边界：GT5U .133 自 15065 起为 EV*AWirelessEnergyHatch 连续占用区
    // （15065-15082+，随版本增长），即 BASE=14700 下本 mod 可用相对 ID 上限 364；
    // 相对 365/366 已被 GT5U 占用、禁用（v1.20.2 曾占用 366 与 GT5U 无线能量仓注册冲突的教训）。
    TCDS_CONTROLLER(109),
    STEAM_FLUID_DRILL_NEW(110),
    CRUST_STEAM_BORER_NEW(111),
    SINGULARITY_CRUST_STEAM_BORER_NEW(112),
    VEIN_STEAM_PYROLYZER_NEW(113),
    LARGE_STEAM_FURNACE_NEW(114),
    AIR_COMPRESSOR_NEW(115),
    ATMOSPHERIC_CENTRIFUGE_NEW(116),
    LARGE_GEOTHERMAL_STEAM_BOILER_NEW(117),
    LARGE_SOLAR_OVERPRESSURE_ARRAY_NEW(118),
    TCDS_CONTROLLER_NEW(119),

    // --- 多方块机器: 工作机器段 (相对 150-199) ---
    MEGA_STEAM_TURBINE_ARRAY(150),
    KINETIC_PROCESSING_ARRAY(151),
    LARGE_COKE_OVEN(152),
    SIEMENS_MARTIN_FURNACE(153),
    AMMONIA_PLANT(154),
    GEAR_STEAM_COMPRESSOR(155),
    REINFORCED_BRICK_BLAST_FURNACE(156),
    HEAVY_STEAM_TURBINE(157),
    ORE_INTEGRATION_CENTER(158),
    MEGA_STEAM_TURBINE_ARRAY_NEW(159),
    KINETIC_PROCESSING_ARRAY_NEW(160),
    LARGE_COKE_OVEN_NEW(161),
    SIEMENS_MARTIN_FURNACE_NEW(162),
    AMMONIA_PLANT_NEW(163),
    GEAR_STEAM_COMPRESSOR_NEW(164),
    HEAVY_STEAM_TURBINE_NEW(165),

    // --- 多方块机器: 临界段 (相对 200-249) ---
    CRITICAL_SINGULARITY_COMPRESSOR(200),
    DENSE_STATE_MANIPULATOR(201),
    STEAM_SINGULARITY_ENTANGLER(202),
    SPACETIME_CALIBRATION(203),
    CRITICAL_LOOM(204),
    CRITICAL_SOLAR(205),
    CRITICAL_TURBINE(206),
    CRITICAL_PROCESSING(207),
    CRITICAL_ENTANGLER(208),
    CRITICAL_SUN(209),
    CRITICAL_DIMENSION(210),
    CRITICAL_BATTERY(211),
    CRITICAL_ASSEMBLY(212),
    CRITICAL_ACCELERATOR(213),
    CRITICAL_SINGULARITY_COMPRESSOR_NEW(214),
    DENSE_STATE_MANIPULATOR_NEW(215),
    STEAM_SINGULARITY_ENTANGLER_NEW(216),
    SPACETIME_CALIBRATION_NEW(217),
    SINGULARITY_NEUTRON_SOURCE(218),
    SINGULARITY_FLUID_REACTOR(219),
    SINGULARITY_PROTON_SOURCE(220),
    DECAY_WAREHOUSE(221),

    // --- 仓室段 (相对 250-350) ---
    STEAM_INPUT_HATCH_GENERIC(250),
    STEAM_OUTPUT_HATCH_GENERIC(251),
    PRESSURE_STEAM_HATCH(252),
    PRESSURE_STEAM_OUTPUT_HATCH(253),
    STEAM_OUTPUT_HATCH(254),
    STEAM_COOLING_HATCH(255),
    PRESSURE_STEAM_COOLING_HATCH(256),
    // 巨型空气输入仓：仅允许空气/下界空气，容量 100,000,000 L
    MEGA_AIR_INPUT_HATCH(257),
    // 蒸馏水仓：蓄水仓同性质，生成蒸馏水，容量 2,000,000,000 L
    DISTILLED_WATER_HATCH(258),
    STEAM_HUB_INPUT_HATCH(259),
    STEAM_HUB_OUTPUT_HATCH(260),
    WATER_HUB_INPUT_HATCH(261),
    WATER_HUB_OUTPUT_HATCH(262),
    OVERPRESSURE_TURBINE_INPUT_HATCH(263),
    HUB_STORAGE_UNIT(264),
    REINFORCED_HUB_STORAGE_UNIT(265),
    OVERPRESSURE_HUB_STORAGE_UNIT(266),
    // 红石仓：任意多方块机器通用红石信号输出仓（全新 ID，无旧存档机器）
    REDSTONE_HATCH(267),
    CRITICAL_INPUT_HATCH_ME(268),
    CRITICAL_INPUT_BUS_ME(269),
    CRITICAL_OUTPUT_HATCH_ME(270),
    CRITICAL_OUTPUT_BUS_ME(271),
    // 272 was used by the old mineral center and remains reserved for its migration.
    HIGH_PRESSURE_FLUID_COOLING_HATCH(273),
    ALUMINIUM_HUB_STORAGE_UNIT(274),
    STAINLESS_STEEL_HUB_STORAGE_UNIT(275),
    TITANIUM_HUB_STORAGE_UNIT(276),
    HIGH_PRESSURE_STEAM_HATCH(277),

    // --- Retired Processing Cluster tombstone range (relative 351-364, absolute 15051-15064) ---
    // Permanently reserved and guarded below so these 14 IDs are never reused or shifted.

    ;

    public final int ID;
    final int defaultId;

    private static final int BASE = 14700;
    public static final int RETIRED_MINERAL_CENTER_RELATIVE = 272;
    public static final int RETIRED_CLUSTER_MIN_RELATIVE = 351;
    public static final int RETIRED_CLUSTER_MAX_RELATIVE = 364;
    public static final int MAX_ALLOWED_RELATIVE_EXCLUSIVE = 365;
    public static final int RETIRED_CLUSTER_MIN_DEFAULT_ID = BASE + RETIRED_CLUSTER_MIN_RELATIVE;
    public static final int RETIRED_CLUSTER_MAX_DEFAULT_ID = BASE + RETIRED_CLUSTER_MAX_RELATIVE;

    /**
     * 新段位规则（BASE = 14700）：
     * 单方块 0-49 / 枢纽 50-99 / 蒸汽基类 100-119（TCDS 控制器 = 109，绝对 14809）/ 工作机器 150-199 / 临界 200-249 / 仓室 250-350。
     * 墓碑保留段 351-364（绝对 15051-15064）：已退役处理集群，永久保留禁止复用或平移。
     * 硬边界：相对 365+ = 绝对 15065+ 属 GT5U（.133 起 EV*AWirelessEnergyHatch 连续占用区 15065-15082+，随版本增长），本 mod 禁用。
     * 教训：v1.20.2 曾将 TCDS 控制器置于相对 366，落入上述 GT5U 占用区引发注册冲突，v1.20.3 迁至蒸汽基类段 109。
     */
    MetaTileEntityID(int relative) {
        if (relative < 0) {
            throw new IllegalArgumentException("MetaTileEntityID relative must be >= 0: " + relative);
        }
        if (relative == RETIRED_MINERAL_CENTER_RELATIVE) {
            throw new IllegalArgumentException(
                "MetaTileEntityID relative " + relative + " is reserved for legacy mineral center migration");
        }
        if (relative >= RETIRED_CLUSTER_MIN_RELATIVE && relative <= RETIRED_CLUSTER_MAX_RELATIVE) {
            throw new IllegalArgumentException(
                "MetaTileEntityID relative " + relative + " is tombstoned (retired Processing Cluster 351-364)");
        }
        if (relative >= MAX_ALLOWED_RELATIVE_EXCLUSIVE) {
            throw new IllegalArgumentException(
                "MetaTileEntityID relative " + relative + " exceeds hard boundary (< 365, GT5U starts at 15065)");
        }
        this.defaultId = BASE + relative;
        this.ID = defaultId + Config.metaIdOffset;
    }

    public int relativeId() {
        return defaultId - BASE;
    }

}
