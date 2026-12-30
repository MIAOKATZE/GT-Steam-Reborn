// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.stats.Achievement;

/** Stable catalog definitions. Pending definitions never create items, entities or world generation. */
public final class ProsperityAchievements {

    public static final class Definition {

        public final String id, name, description, source, kind, icon;
        /** False until this source has an implemented, server-owned evidence hook. */
        public final boolean earnable;

        private Definition(String id, String name, String description, String source, String kind, String icon,
            boolean earnable) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.source = source;
            this.kind = kind;
            this.icon = icon;
            this.earnable = earnable;
        }
    }

    private static final Map<String, Definition> DEFINITIONS = new LinkedHashMap<>();
    private static final Map<String, Achievement> REGISTERED = new LinkedHashMap<>();
    public static final Map<String, Definition> CATALOG = Collections.unmodifiableMap(DEFINITIONS);
    public static final Map<String, Achievement> ACHIEVEMENTS = Collections.unmodifiableMap(REGISTERED);

    static {
        define(
            "explore.pressure_registry",
            "探访失压登记所",
            "首次进入失压登记所。",
            "pressure_registry",
            "explore",
            "brass_chronicle",
            true);
        define(
            "relic.future_pressure_witness",
            "见证·停压核验印",
            "从失压登记所的解封储备箱中取得停压核验印。",
            "pressure_registry",
            "relic",
            "future_pressure_witness",
            true);
        define("defeat.di-15", "击败蚀辉螺台", "在失压登记所参与击败蚀辉螺台。", "pressure_registry", "minor-boss", "brass_chronicle", true);
        define(
            "explore.recovery_exchange",
            "探访回收交换场",
            "首次进入回收交换场。",
            "recovery_exchange",
            "explore",
            "brass_chronicle",
            true);
        define(
            "relic.future_recovery_witness",
            "见证·未销回收签",
            "从回收交换场的解封储备箱中取得未销回收签。",
            "recovery_exchange",
            "relic",
            "future_recovery_witness",
            true);
        define("defeat.di-09", "击败驮隙巨兽", "在回收交换场参与击败驮隙巨兽。", "recovery_exchange", "minor-boss", "brass_chronicle", true);
        define(
            "explore.weft_memory_hall",
            "探访纬忆织造馆",
            "首次进入纬忆织造馆。",
            "weft_memory_hall",
            "explore",
            "brass_chronicle",
            true);
        define(
            "relic.future_weft_witness",
            "见证·姓名织谱",
            "从纬忆织造馆的解封储备箱中取得姓名织谱。",
            "weft_memory_hall",
            "relic",
            "future_weft_witness",
            true);
        define("defeat.di-05", "击败织网缄虫", "在纬忆织造馆参与击败织网缄虫。", "weft_memory_hall", "minor-boss", "brass_chronicle", true);
        define("explore.canal_tollhouse", "探访逆流税关", "首次进入逆流税关。", "canal_tollhouse", "explore", "brass_chronicle", true);
        define(
            "relic.future_canal_witness",
            "见证·末航税票",
            "从逆流税关的解封储备箱中取得末航税票。",
            "canal_tollhouse",
            "relic",
            "future_canal_witness",
            true);
        define("defeat.di-12", "击败蚀渊鳐", "在逆流税关参与击败蚀渊鳐。", "canal_tollhouse", "minor-boss", "brass_chronicle", true);
        define(
            "explore.signal_lensworks",
            "探访偏光镜务所",
            "首次进入偏光镜务所。",
            "signal_lensworks",
            "explore",
            "brass_chronicle",
            true);
        define(
            "relic.future_lens_witness",
            "见证·归正视标",
            "从偏光镜务所的解封储备箱中取得归正视标。",
            "signal_lensworks",
            "relic",
            "future_lens_witness",
            true);
        define("defeat.di-08", "击败裂弦狙手", "在偏光镜务所参与击败裂弦狙手。", "signal_lensworks", "minor-boss", "brass_chronicle", true);
        define("explore.oath_checkpoint", "探访换誓关堡", "首次进入换誓关堡。", "oath_checkpoint", "explore", "brass_chronicle", true);
        define(
            "relic.future_oath_witness",
            "见证·双面换岗牌",
            "从换誓关堡的解封储备箱中取得双面换岗牌。",
            "oath_checkpoint",
            "relic",
            "future_oath_witness",
            true);
        define("defeat.di-10", "击败镜铠卫", "在换誓关堡参与击败镜铠卫。", "oath_checkpoint", "minor-boss", "brass_chronicle", true);
        define("explore.ash_name_vault", "探访存名灰庭", "首次进入存名灰庭。", "ash_name_vault", "explore", "brass_chronicle", true);
        define(
            "relic.future_ash_witness",
            "见证·未焚名册",
            "从存名灰庭的解封储备箱中取得未焚名册。",
            "ash_name_vault",
            "relic",
            "future_ash_witness",
            true);
        define("defeat.di-06", "击败噬雷藤", "在存名灰庭参与击败噬雷藤。", "ash_name_vault", "minor-boss", "brass_chronicle", true);
        define(
            "explore.resonance_exchange",
            "探访异拍钟务院",
            "首次进入异拍钟务院。",
            "resonance_exchange",
            "explore",
            "brass_chronicle",
            true);
        define(
            "relic.future_sound_witness",
            "见证·反相钟舌",
            "从异拍钟务院的解封储备箱中取得反相钟舌。",
            "resonance_exchange",
            "relic",
            "future_sound_witness",
            true);
        define(
            "defeat.di-13",
            "击败共振钟螺",
            "在异拍钟务院参与击败共振钟螺。",
            "resonance_exchange",
            "minor-boss",
            "brass_chronicle",
            true);
        define(
            "explore.roadbed_testyard",
            "探访旧路试验场",
            "首次进入旧路试验场。",
            "roadbed_testyard",
            "explore",
            "brass_chronicle",
            true);
        define(
            "relic.future_road_witness",
            "见证·归途路标",
            "从旧路试验场的解封储备箱中取得归途路标。",
            "roadbed_testyard",
            "relic",
            "future_road_witness",
            true);
        define("defeat.di-04", "击败跃隙猎手", "在旧路试验场参与击败跃隙猎手。", "roadbed_testyard", "minor-boss", "brass_chronicle", true);
        define(
            "explore.anchor_calibration_house",
            "探访定锚校准台",
            "首次进入定锚校准台。",
            "anchor_calibration_house",
            "explore",
            "brass_chronicle",
            true);
        define(
            "relic.future_anchor_witness",
            "见证·定锚坐标章",
            "从定锚校准台的解封储备箱中取得定锚坐标章。",
            "anchor_calibration_house",
            "relic",
            "future_anchor_witness",
            true);
        define(
            "defeat.di-03",
            "击败奇点幽影",
            "在定锚校准台参与击败奇点幽影。",
            "anchor_calibration_house",
            "minor-boss",
            "brass_chronicle",
            true);
        define(
            "explore.last_shift_shelter",
            "探访末班候车亭",
            "首次进入末班候车亭。",
            "last_shift_shelter",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.seal_membrane_post",
            "探访换膜值守屋",
            "首次进入换膜值守屋。",
            "seal_membrane_post",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.empty_payroll_kiosk",
            "探访空薪票亭",
            "首次进入空薪票亭。",
            "empty_payroll_kiosk",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.canal_measure_hut",
            "探访水尺观测台",
            "首次进入水尺观测台。",
            "canal_measure_hut",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.silt_sampling_booth",
            "探访沉渣采样台",
            "首次进入沉渣采样台。",
            "silt_sampling_booth",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.evacuation_notice_house",
            "探访撤离告示庭",
            "首次进入撤离告示庭。",
            "evacuation_notice_house",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.fractured_flag_room",
            "探访断旗换誓台",
            "首次进入断旗换誓台。",
            "fractured_flag_room",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.return_label_shed",
            "探访退件标签廊",
            "首次进入退件标签廊。",
            "return_label_shed",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.song_roll_archive",
            "探访歌卷藏室",
            "首次进入歌卷藏室。",
            "song_roll_archive",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.broken_clock_balcony",
            "探访停钟阳台站",
            "首次进入停钟阳台站。",
            "broken_clock_balcony",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.lens_inspection_box",
            "探访镜片检验间",
            "首次进入镜片检验间。",
            "lens_inspection_box",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.family_address_counter",
            "探访旧址登记柜",
            "首次进入旧址登记柜。",
            "family_address_counter",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.slag_sorter_annex",
            "探访筛渣装置场",
            "首次进入筛渣装置场。",
            "slag_sorter_annex",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.anchor_rope_locker",
            "探访旧锚绳具架",
            "首次进入旧锚绳具架。",
            "anchor_rope_locker",
            "explore",
            "brass_chronicle",
            true);
        define("explore.silent_tea_room", "探访缄默茶室", "首次进入缄默茶室。", "silent_tea_room", "explore", "brass_chronicle", true);
        define(
            "explore.freight_weigh_cabin",
            "探访拒收衡量台",
            "首次进入拒收衡量台。",
            "freight_weigh_cabin",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.filter_pressure_nook",
            "探访滤压小庐",
            "首次进入滤压小庐。",
            "filter_pressure_nook",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.unposted_letter_booth",
            "探访未寄书信台",
            "首次进入未寄书信台。",
            "unposted_letter_booth",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.gauge_keeper_hut",
            "探访读表员小居",
            "首次进入读表员小居。",
            "gauge_keeper_hut",
            "explore",
            "brass_chronicle",
            true);
        define(
            "explore.maintenance_oil_cache",
            "探访保养油封库",
            "首次进入保养油封库。",
            "maintenance_oil_cache",
            "explore",
            "brass_chronicle",
            true);
        define(
            "relic.future_city_address_witness",
            "见证·繁荣测绘罗盘",
            "在繁荣维度领取繁荣测绘罗盘。",
            "prosperity_arrival",
            "relic",
            "future_city_address_witness",
            true);
        define(
            "relic.future_city_return_witness",
            "见证·扩建工程见证",
            "在虚构扩大工程阅读《扩建校准纪要》，从工程见证箱取得扩建工程见证。",
            "fiction_expansion_project",
            "relic",
            "future_city_return_witness",
            true);
        define(
            "relic.foundry_heart_fragment",
            "见证·铸造炉心残片",
            "取得崩垣铸造战场的铸造炉心残片。",
            "fallen_foundry",
            "relic",
            "foundry_heart_fragment",
            true);
        define(
            "explore.fallen_foundry",
            "探访崩垣铸造战场",
            "首次进入崩垣铸造战场。",
            "fallen_foundry",
            "explore",
            "foundry_heart_fragment",
            true);
        define(
            "defeat.dc-02",
            "击败崩垣",
            "在崩垣铸造战场参与击败崩垣。",
            "fallen_foundry",
            "major-boss",
            "foundry_heart_fragment",
            true);
        define(
            "relic.hive_memory_knot",
            "见证·巢识记忆结",
            "取得巢识沉降工厂的巢识记忆结。",
            "subsided_factory",
            "relic",
            "hive_memory_knot",
            true);
        define(
            "explore.subsided_factory",
            "探访巢识沉降工厂",
            "首次进入巢识沉降工厂。",
            "subsided_factory",
            "explore",
            "hive_memory_knot",
            true);
        define("defeat.dc-08", "击败巢识", "在巢识沉降工厂参与击败巢识。", "subsided_factory", "major-boss", "hive_memory_knot", true);
        define("relic.old_crown", "见证·旧日王冠", "取得遗忘湖巨树王庭的旧日王冠。", "forgotten_lake_court", "relic", "old_crown", true);
        define(
            "explore.forgotten_lake_court",
            "探访遗忘湖巨树王庭",
            "首次进入遗忘湖巨树王庭。",
            "forgotten_lake_court",
            "explore",
            "old_crown",
            true);
        define("defeat.dc-10", "击败缄王", "在遗忘湖巨树王庭参与击败缄王。", "forgotten_lake_court", "major-boss", "old_crown", true);
        define(
            "defeat.do-02",
            "破镜之后",
            "在虚构扩大工程参与击败因果观测者。",
            "fiction_expansion_project",
            "major-boss",
            "causal_fragment",
            true);
        define(
            "defeat.do-01",
            "法外之物",
            "在虚构扩大工程参与击败天外神庭。",
            "fiction_expansion_project",
            "major-boss",
            "heterogeneous_core",
            true);
        define(
            "ending.fifteen_witnesses",
            "十五见证同在",
            "以众人交存的见证启动工程，或在通关后补齐个人见证名录。",
            "fiction_expansion_project",
            "ending",
            "old_crown",
            true);
        define(
            "ending.suppressed",
            "重新命名世界",
            "见证观测环解封，或于工程告成后补录完整的个人名册。",
            "fiction_expansion_project",
            "ending",
            "old_crown",
            true);
    }

    private ProsperityAchievements() {}

    private static void define(String id, String name, String description, String source, String kind, String icon,
        boolean earnable) {
        if (DEFINITIONS.put(id, new Definition(id, name, description, source, kind, icon, earnable)) != null)
            throw new IllegalStateException("Duplicate prosperity definition " + id);
    }

    /** Preserve released statistic IDs when an authored site gets a different watch captain. */
    static String defeatId(String code) {
        switch (code) {
            case "di-02":
                return "defeat.di-15";
            case "di-07":
                return "defeat.di-09";
            case "di-11":
                return "defeat.di-06";
            case "di-01":
                return "defeat.di-03";
            default:
                return "defeat." + code;
        }
    }

    public static boolean earnable(String id) {
        Definition definition = DEFINITIONS.get(id);
        return definition != null && definition.earnable;
    }

    public static void register() {
        if (!REGISTERED.isEmpty()) return;
        // New graph starts beyond the legacy page; six lanes have deterministic, distinct coordinates.
        String[] kinds = { "explore", "relic", "major-boss", "minor-boss", "city", "ending" };
        for (int lane = 0; lane < kinds.length; lane++) {
            int index = 0;
            for (Definition definition : DEFINITIONS.values()) {
                if (!kinds[lane].equals(definition.kind)) continue;
                Item icon = "causal_fragment".equals(definition.icon) ? LoreRegistry.causalFragment
                    : "heterogeneous_core".equals(definition.icon) ? LoreRegistry.heterogeneousCore
                        : LoreRegistry.RELICS.get(definition.icon);
                if (icon == null) throw new IllegalStateException("Missing real relic icon " + definition.icon);
                // Each definition owns independent evidence; receiving a relic must not require a prior visit.
                Achievement parent = null;
                Achievement achievement = new Achievement(
                    "achievement.gtsr." + definition.id,
                    "gtsr." + definition.id,
                    12 + lane * 4,
                    -12 + index++ * 2,
                    new ItemStack(icon),
                    parent);
                if ("major-boss".equals(definition.kind) || "ending".equals(definition.kind)) achievement.setSpecial();
                REGISTERED.put(definition.id, achievement.registerStat());
            }
        }
    }
}
