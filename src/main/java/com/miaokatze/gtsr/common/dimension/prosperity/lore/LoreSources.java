// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.RuinSite;

/** Stable, authored witnesses. No recipe or executable machine behavior is inferred from their names. */
public final class LoreSources {

    private static final List<String> ARCHIVE = Arrays
        .asList("brass_chronicle", "patina_seal", "sigh_glass", "mire_memory", "royal_sap", "broken_edict");

    // Both place names occupy one released survey slot. Do not derive these from catalog order.
    private static final Map<String, Integer> SITES = new HashMap<>();
    private static final Map<String, String> SURVEYS = new HashMap<>();

    static {
        for (int i = 0; i < RuinSite.NAMES.length; i++) SITES.put(RuinSite.NAMES[i], i);
        pair("boiler_shrine", "pressure_registry");
        pair("weaving_mill", "weft_memory_hall");
        pair("sniper_watch", "signal_lensworks");
        pair("mirror_barracks", "oath_checkpoint");
        pair("resonant_station", "resonance_exchange");
        pair("switchhouse", "last_shift_shelter");
        pair("pumping_house", "canal_measure_hut");
        pair("workers_lodging", "empty_payroll_kiosk");
        pair("shore_crane", "anchor_rope_locker");
        pair("cold_altar", "slag_sorter_annex");
        pair("trench_infirmary", "evacuation_notice_house");
        pair("ash_crematory", "silt_sampling_booth");
        pair("rift_observatory", "lens_inspection_box");
        pair("weighbridge", "freight_weigh_cabin");
        pair("valve_yard", "filter_pressure_nook");
        pair("archivist_kiosk", "family_address_counter");
        pair("sap_collector", "silent_tea_room");
        pair("mire_boardwalk", "gauge_keeper_hut");
        pair("pilgrim_arch", "fractured_flag_room");
        pair("signal_bridge", "broken_clock_balcony");
        pair("fungus_cellar", "seal_membrane_post");
        pair("boiler_chapel", "song_roll_archive");
        pair("broken_aqueduct", "return_label_shed");
        pair("gear_garden", "maintenance_oil_cache");
        pair("expedition_camp", "unposted_letter_booth");
    }

    private static void pair(String oldSite, String site) {
        int kind = SITES.getOrDefault(oldSite, -1);
        if (kind < 2 || SITES.put(site, kind) != null || SURVEYS.put(oldSite, site) != null)
            throw new IllegalStateException("Invalid history site " + site);
    }

    static String surveyTitle(String oldSite) {
        return SURVEYS.get(oldSite);
    }

    static int kind(String prefab) {
        return SITES.getOrDefault(prefab, -1);
    }

    static int survey(String prefab, String node) {
        Integer kind = SITES.get(prefab);
        return kind != null && kind >= 7 && !SURVEYS.containsKey(prefab) && (prefab + "-memory").equals(node) ? kind
            : -1;
    }

    // Reuse the original cache evidence bits. The original chest provenance is still checked on pickup.
    enum Cache {

        MIRE(8, "mire", "mire_grotto_cache", "ruin_water_meter", "mire_sounding_weight"),
        ARCHIVE(9, "archive", "city_archive_cache", "ruin_school_register", "sealed_archive_tube"),
        RAIL(10, "rail", "rail_service_cache", "ruin_tram_turnout", "rail_repair_token");

        final int bit;
        final String origin, legacy, site, relic, node;

        Cache(int bit, String origin, String legacy, String site, String relic) {
            this.bit = bit;
            this.origin = origin;
            this.legacy = legacy;
            this.site = site;
            this.relic = relic;
            node = site + "-record";
        }

        static Cache reading(String prefab, String node) {
            for (Cache cache : ALL) if (cache.site.equals(prefab) && cache.node.equals(node)) return cache;
            return null;
        }

        static final Cache[] ALL = values();
    }

    private LoreSources() {}

    static boolean archiveRelic(String id) {
        return ARCHIVE.contains(id);
    }

    static boolean completeArchive(Set<String> evidence) {
        return evidence.containsAll(ARCHIVE);
    }

    public static String chestRelic(int kind) {
        switch (kind) {
            case 7:
                return "switchyard_key";
            case 8:
                return "pump_valve_core";
            case 9:
                return "shelter_workbadge";
            case 11:
                return "cold_furnace_ember";
            case 12:
                return "trench_medic_badge";
            case 14:
                return "sigh_glass";
            case 17:
                return "brass_chronicle";
            case 18:
                return "royal_sap";
            case 19:
                return "mire_memory";
            case 23:
                return "broken_edict";
            default:
                return "";
        }
    }

    public static String bossRelic(EchoKind kind) {
        switch (kind) {
            case DI02:
                return "patina_seal";
            case DI05:
                return "webbed_shuttle";
            case DI08:
                return "cracked_sighting_lens";
            case DI10:
                return "bridge_pass";
            case DI13:
                return "resonant_clapper";
            case DC02:
                return "foundry_heart_fragment";
            case DC08:
                return "hive_memory_knot";
            default:
                return "";
        }
    }
}
