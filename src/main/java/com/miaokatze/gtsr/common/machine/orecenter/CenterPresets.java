// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.LongFunction;

/**
 * Code-defined linear multi-chain preset bundles for the Mineral Integration Center.
 * Covers classic ore processing (with stage-aware crushed-ore coexistence) and chemical/petrochem/metallurgy lines.
 */
public final class CenterPresets {

    private static final List<Preset> PRESETS = buildPresets();

    private CenterPresets() {}

    public static final class Preset {

        public final String id;
        public final String name;
        public final String group;
        public final String description;
        private final int chainCount;
        private final int nodeCount;
        private final LongFunction<List<CenterGraph>> builder;

        private Preset(String id, String name, String group, String description, int chainCount, int nodeCount,
            LongFunction<List<CenterGraph>> builder) {
            this.id = id;
            this.name = name;
            this.group = group;
            this.description = description;
            this.chainCount = chainCount;
            this.nodeCount = nodeCount;
            this.builder = builder;
        }

        public boolean importable() {
            return true;
        }

        public int chainCount() {
            return chainCount;
        }

        public int nodeCount() {
            return nodeCount;
        }

        /**
         * Builds the complete multi-chain linear preset bundle with deterministic sequential IDs starting at
         * {@code baseGraphId} (>= 1) and wired cross-chain {@link CenterGraph#HANDOFF} links.
         */
        public List<CenterGraph> buildBundle(long baseGraphId) {
            if (baseGraphId < 1L || baseGraphId > Integer.MAX_VALUE - chainCount) {
                throw new IllegalArgumentException("Invalid baseGraphId for preset bundle: " + baseGraphId);
            }
            return Collections.unmodifiableList(builder.apply(baseGraphId));
        }

        /** Builds the primary chain of this preset with the given display name for single-chain preview or import. */
        public CenterGraph graph(String customName) {
            CenterGraph primary = buildBundle(1L).get(0);
            String resolvedName = customName == null ? primary.name : customName;
            return primary.reconfigure(
                resolvedName,
                primary.priority,
                primary.enabled,
                primary.rules(),
                primary.nodes,
                primary.entryRoutes());
        }
    }

    public static List<Preset> all() {
        return PRESETS;
    }

    public static Preset get(String id) {
        if (id != null) {
            for (int i = 0; i < PRESETS.size(); i++) {
                Preset preset = PRESETS.get(i);
                if (preset.id.equals(id)) return preset;
            }
        }
        throw new IllegalArgumentException("Unknown center preset: " + id);
    }

    private static List<Preset> buildPresets() {
        return Collections.unmodifiableList(
            Arrays.asList(
                new Preset(
                    "ore-mpmc",
                    "Ore MPMC (Classic)",
                    "ore",
                    "Macerate -> Wash -> Thermal Centrifuge -> Macerate -> Centrifuge with stage-aware crushed-ore coexistence",
                    2,
                    5,
                    baseId -> {
                        int mainId = (int) baseId;
                        int centrifugeId = (int) (baseId + 1);
                        CenterGraph main = new CenterGraph(
                            mainId,
                            "MPMC Main",
                            10,
                            true,
                            Arrays.asList(
                                "rawOre.*",
                                "ore.*",
                                "crushed(?!Purified|Centrifuged).*",
                                "crushedPurified.*",
                                "crushedCentrifuged.*"),
                            Arrays.asList(
                                new CenterGraph.Node(CenterProcess.CRUSHER, 1),
                                new CenterGraph.Node(CenterProcess.WASHER, 2),
                                new CenterGraph.Node(CenterProcess.THERMAL_CENTRIFUGE, 3),
                                new CenterGraph.Node(CenterProcess.CRUSHER, CenterGraph.HANDOFF, centrifugeId, 0)),
                            Arrays.asList(
                                new CenterGraph.EntryRoute(0, "rawOre.*"),
                                new CenterGraph.EntryRoute(0, "ore.*"),
                                new CenterGraph.EntryRoute(1, "crushed(?!Purified|Centrifuged).*"),
                                new CenterGraph.EntryRoute(2, "crushedPurified.*"),
                                new CenterGraph.EntryRoute(3, "crushedCentrifuged.*")),
                            Collections.emptyList());
                        CenterGraph centrifuge = new CenterGraph(
                            centrifugeId,
                            "MPMC Centrifuge",
                            5,
                            true,
                            Arrays.asList("dustImpure.*", "dustPure.*"),
                            Collections.singletonList(new CenterGraph.Node(CenterProcess.CENTRIFUGE, CenterGraph.BUS)));
                        return Arrays.asList(main, centrifuge);
                    }),
                new Preset(
                    "ore-mmc",
                    "Ore MMC (Fast)",
                    "ore",
                    "Macerate -> Macerate -> Centrifuge with stage-aware crushed-ore coexistence",
                    1,
                    3,
                    baseId -> Collections.singletonList(
                        new CenterGraph(
                            baseId,
                            "MMC Fast",
                            10,
                            true,
                            Arrays.asList("rawOre.*", "ore.*", "crushed(?!Purified|Centrifuged).*", "dustImpure.*"),
                            Arrays.asList(
                                new CenterGraph.Node(CenterProcess.CRUSHER, 1),
                                new CenterGraph.Node(CenterProcess.CRUSHER, 2),
                                new CenterGraph.Node(CenterProcess.CENTRIFUGE, CenterGraph.BUS)),
                            Arrays.asList(
                                new CenterGraph.EntryRoute(0, "rawOre.*"),
                                new CenterGraph.EntryRoute(0, "ore.*"),
                                new CenterGraph.EntryRoute(1, "crushed(?!Purified|Centrifuged).*"),
                                new CenterGraph.EntryRoute(2, "dustImpure.*")),
                            Collections.emptyList()))),
                new Preset(
                    "ore-fast",
                    "Ore Direct Smelt",
                    "ore",
                    "Direct Crush -> Smelt for rapid early-game ingot throughput",
                    1,
                    2,
                    baseId -> Collections.singletonList(
                        new CenterGraph(
                            baseId,
                            "Direct Smelt",
                            10,
                            true,
                            Arrays.asList("rawOre.*", "ore.*", "crushed(?!Purified|Centrifuged).*"),
                            Arrays.asList(
                                new CenterGraph.Node(CenterProcess.CRUSHER, 1),
                                new CenterGraph.Node(CenterProcess.SMELTING, CenterGraph.BUS)),
                            Arrays.asList(
                                new CenterGraph.EntryRoute(0, "rawOre.*"),
                                new CenterGraph.EntryRoute(0, "ore.*"),
                                new CenterGraph.EntryRoute(1, "crushed(?!Purified|Centrifuged).*")),
                            Collections.emptyList()))),
                new Preset(
                    "ore-smelt-recycle",
                    "Smelt & Scrap Recycling",
                    "ore",
                    "Dedicated Smelting chain paired with a Scrap Recycler chain",
                    2,
                    2,
                    baseId -> Arrays
                        .asList(
                            new CenterGraph(
                                baseId,
                                "Bulk Smelting",
                                10,
                                true,
                                Arrays.asList("dust.*", "crushed.*"),
                                Collections
                                    .singletonList(new CenterGraph.Node(CenterProcess.SMELTING, CenterGraph.BUS))),
                            new CenterGraph(
                                baseId + 1,
                                "Scrap Recycler",
                                5,
                                true,
                                Arrays.asList("cobblestone", "stone"),
                                Collections
                                    .singletonList(new CenterGraph.Node(CenterProcess.RECYCLER, CenterGraph.BUS))))),
                new Preset(
                    "petrochem-crack-distill",
                    "Petrochem Crack -> Distill",
                    "petrochem",
                    "Fluid-entry Cracking unit handing off to a Distillation Tower chain",
                    2,
                    2,
                    baseId -> {
                        int crackId = (int) baseId;
                        int distillId = (int) (baseId + 1);
                        return Arrays.asList(
                            new CenterGraph(
                                crackId,
                                "Hydro-Cracking",
                                10,
                                true,
                                Arrays.asList("fluid:oil", "fluid:oil_heavy", "fluid:oil_light", "fluid:oil_medium"),
                                Collections.singletonList(
                                    new CenterGraph.Node(CenterProcess.CRACKING, CenterGraph.HANDOFF, distillId, 1))),
                            new CenterGraph(
                                distillId,
                                "Distillation Tower",
                                5,
                                true,
                                Arrays.asList(
                                    "fluid:lightly_hydrocracked_gas",
                                    "fluid:severely_hydrocracked_gas",
                                    "fluid:lightly_steamcracked_gas",
                                    "fluid:severely_steamcracked_gas",
                                    "fluid:lightly_hydrocracked_naphtha",
                                    "fluid:severely_hydrocracked_naphtha",
                                    "fluid:lightly_steamcracked_naphtha",
                                    "fluid:severely_steamcracked_naphtha",
                                    "fluid:lightly_hydrocracked_light_fuel",
                                    "fluid:severely_hydrocracked_light_fuel",
                                    "fluid:lightly_steamcracked_light_fuel",
                                    "fluid:severely_steamcracked_light_fuel",
                                    "fluid:lightly_hydrocracked_heavy_fuel",
                                    "fluid:severely_hydrocracked_heavy_fuel",
                                    "fluid:lightly_steamcracked_heavy_fuel",
                                    "fluid:severely_steamcracked_heavy_fuel"),
                                Collections.singletonList(
                                    new CenterGraph.Node(CenterProcess.DISTILLATION_TOWER, CenterGraph.BUS))));
                    }),
                new Preset(
                    "metallurgy-ebf-freezer",
                    "Metallurgy EBF -> Freezer",
                    "metallurgy",
                    "Electric Blast Furnace handing off hot ingots to a Vacuum Freezer chain",
                    2,
                    2,
                    baseId -> {
                        int ebfId = (int) baseId;
                        int freezerId = (int) (baseId + 1);
                        return Arrays.asList(
                            new CenterGraph(
                                ebfId,
                                "Blast Smelting",
                                10,
                                true,
                                Collections.singletonList("dust.*"),
                                Collections.singletonList(
                                    new CenterGraph.Node(CenterProcess.FURNACE, CenterGraph.HANDOFF, freezerId, 1))),
                            new CenterGraph(
                                freezerId,
                                "Vacuum Cooling",
                                5,
                                true,
                                Collections.singletonList("ingotHot.*"),
                                Collections.singletonList(
                                    new CenterGraph.Node(CenterProcess.VACUUM_FREEZER, CenterGraph.BUS))));
                    }),
                new Preset(
                    "crystal-autoclave-bath",
                    "Crystal Bath -> Autoclave",
                    "crystal",
                    "Chemical Bath purification handing off to Autoclave crystal growth",
                    2,
                    2,
                    baseId -> {
                        int bathId = (int) baseId;
                        int autoclaveId = (int) (baseId + 1);
                        return Arrays.asList(
                            new CenterGraph(
                                bathId,
                                "Chemical Bath",
                                10,
                                true,
                                Arrays.asList("crushed.*", "dust.*"),
                                Collections.singletonList(
                                    new CenterGraph.Node(
                                        CenterProcess.CHEMICAL_BATH,
                                        CenterGraph.HANDOFF,
                                        autoclaveId,
                                        0))),
                            new CenterGraph(
                                autoclaveId,
                                "Autoclave Growth",
                                5,
                                true,
                                Arrays.asList("dust.*", "crushedPurified.*"),
                                Collections
                                    .singletonList(new CenterGraph.Node(CenterProcess.AUTOCLAVE, CenterGraph.BUS))));
                    }),
                new Preset(
                    "chem-electro-lcr",
                    "Chem Mixer -> LCR -> Electro",
                    "chemical",
                    "Mixer -> Large Chemical Reactor handing off to an Electrolyzer chain",
                    2,
                    3,
                    baseId -> {
                        int mixReactId = (int) baseId;
                        int electroId = (int) (baseId + 1);
                        return Arrays.asList(
                            new CenterGraph(
                                mixReactId,
                                "Mix & React",
                                10,
                                true,
                                Collections.singletonList("dust.*"),
                                Arrays.asList(
                                    new CenterGraph.Node(CenterProcess.MIXER, 1, 0, 1),
                                    new CenterGraph.Node(CenterProcess.REACTOR, CenterGraph.HANDOFF, electroId, 1))),
                            new CenterGraph(
                                electroId,
                                "Electrolysis",
                                5,
                                true,
                                Collections.singletonList("dust.*"),
                                Collections
                                    .singletonList(new CenterGraph.Node(CenterProcess.ELECTROLYZER, CenterGraph.BUS))));
                    })));
    }
}
