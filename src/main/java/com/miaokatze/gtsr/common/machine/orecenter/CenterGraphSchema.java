// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

/**
 * NBT serialization and lossless Schema 1 -> Schema 2 migration for {@link CenterGraph} (>= v2.1.0 saves).
 * Handles legacy {@code EXTRACTOR} -> {@link CenterProcess#FLUID_EXTRACTOR}, legacy {@code Auxiliary} array splitting,
 * and multi-target {@code Targets[]}/{@code Filters} linearization into acyclic linear chains.
 */
public final class CenterGraphSchema {

    public static final int SCHEMA_V1 = 1;
    public static final int SCHEMA_V2 = 2;
    public static final int CURRENT_SCHEMA = SCHEMA_V2;
    public static final String SCHEMA_KEY = "SchemaVersion";

    private static final Pattern ITEM_KEY_PATTERN = Pattern.compile("[A-Za-z0-9_.|/-]+:[A-Za-z0-9_.|/-]+@[0-9]{1,5}");
    private static final Pattern FLUID_NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.:/-]+");

    private CenterGraphSchema() {}

    /** Detects whether an NBT graph tag is Schema 1 (v2.1.0-v2.2.33) or Schema 2 (linear + HANDOFF). */
    public static int detectSchemaVersion(NBTTagCompound tag) {
        if (tag == null) return SCHEMA_V2;
        if (tag.hasKey(SCHEMA_KEY, 3)) {
            int version = tag.getInteger(SCHEMA_KEY);
            return version >= SCHEMA_V2 ? SCHEMA_V2 : SCHEMA_V1;
        }
        NBTTagList nodes = tag.getTagList("Nodes", 10);
        for (int i = 0; i < nodes.tagCount(); i++) {
            NBTTagCompound step = nodes.getCompoundTagAt(i);
            if (step.hasKey("Targets", 11)) return SCHEMA_V1;
            if (step.hasKey("Next", 3)) return SCHEMA_V2;
        }
        return SCHEMA_V1;
    }

    /** Serializes a {@link CenterGraph} in Schema 2 format. */
    public static NBTTagCompound saveGraph(CenterGraph graph) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger(SCHEMA_KEY, CURRENT_SCHEMA);
        tag.setLong("Id", graph.id);
        tag.setString("Name", graph.name);
        tag.setInteger("Priority", graph.priority);
        tag.setBoolean("Enabled", graph.enabled);

        tag.setTag("Rules", writeStringList(graph.rules()));
        NBTTagList steps = new NBTTagList();
        for (int i = 0; i < graph.nodes.size(); i++) {
            CenterGraph.Node node = graph.nodes.get(i);
            NBTTagCompound step = new NBTTagCompound();
            step.setString("Process", node.process.name());
            step.setInteger("Next", node.next);
            if (node.next == CenterGraph.HANDOFF || node.handoffGraphId != 0) {
                step.setInteger("HandoffGraphId", node.handoffGraphId);
            }
            step.setInteger("Circuit", node.circuit);
            if (node.hasItemAuxWhitelist()) {
                step.setTag("ItemAux", writeStringList(node.itemAuxWhitelist()));
            }
            if (node.hasFluidAuxWhitelist()) {
                step.setTag("FluidAux", writeStringList(node.fluidAuxWhitelist()));
            }
            steps.appendTag(step);
        }
        tag.setTag("Nodes", steps);

        if (!graph.itemAuxWhitelist()
            .isEmpty()) {
            tag.setTag("ItemAux", writeStringList(graph.itemAuxWhitelist()));
        }
        if (!graph.fluidAuxWhitelist()
            .isEmpty()) {
            tag.setTag("FluidAux", writeStringList(graph.fluidAuxWhitelist()));
        }
        if (!graph.entryRoutes()
            .isEmpty()) {
            NBTTagList routes = new NBTTagList();
            for (CenterGraph.EntryRoute route : graph.entryRoutes()) {
                NBTTagCompound entry = new NBTTagCompound();
                entry.setInteger("Node", route.node);
                entry.setString("Rule", route.rule);
                routes.appendTag(entry);
            }
            tag.setTag("EntryRoutes", routes);
        }
        if (!graph.excludedRules()
            .isEmpty()) {
            tag.setTag("EntryExclusions", writeStringList(graph.excludedRules()));
        }
        return tag;
    }

    /** Serializes a list of {@link CenterGraph} instances in Schema 2 format. */
    public static NBTTagList saveGraphs(List<CenterGraph> graphs) {
        NBTTagList list = new NBTTagList();
        if (graphs == null) return list;
        for (int i = 0; i < graphs.size(); i++) {
            list.appendTag(saveGraph(graphs.get(i)));
        }
        return list;
    }

    /** Loads a single {@link CenterGraph}, auto-migrating Schema 1 saves to Schema 2. */
    public static CenterGraph loadGraph(NBTTagCompound tag) {
        if (tag == null) throw new IllegalArgumentException("Graph NBT tag must not be null");
        if (detectSchemaVersion(tag) >= SCHEMA_V2) {
            return loadGraphV2(tag);
        }
        long baseCompanionId = Math.max(1L, tag.getLong("Id") + 1L);
        return migrateV1ToGraphs(tag, baseCompanionId).get(0);
    }

    /**
     * Bounded graph load/migration result so callers can preserve a pre-migration V1 NBT backup
     * whenever expanded Schema 1 companion chains exceed {@code maxGraphs}.
     */
    public static final class LoadResult {

        public final List<CenterGraph> graphs;
        public final int overflowCount;
        public final boolean migratedFromV1;
        public final NBTTagList rawLegacyBackup;

        public LoadResult(List<CenterGraph> graphs, int overflowCount, boolean migratedFromV1,
            NBTTagList rawLegacyBackup) {
            this.graphs = graphs == null ? Collections.emptyList() : graphs;
            this.overflowCount = Math.max(0, overflowCount);
            this.migratedFromV1 = migratedFromV1;
            this.rawLegacyBackup = rawLegacyBackup;
        }
    }

    /**
     * Loads a list of saved graphs from NBT, losslessly migrating any Schema 1 graphs (including split-target
     * companion chains) into valid acyclic Schema 2 linear chains.
     */
    public static List<CenterGraph> loadGraphs(NBTTagList list) {
        if (list == null || list.tagCount() == 0) return Collections.emptyList();
        long maxId = 0L;
        for (int i = 0; i < list.tagCount(); i++) {
            long id = list.getCompoundTagAt(i)
                .getLong("Id");
            if (id > maxId) maxId = id;
        }
        long nextCompanionId = maxId + 1L;
        List<CenterGraph> result = new ArrayList<>(list.tagCount());
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound tag = list.getCompoundTagAt(i);
            if (detectSchemaVersion(tag) >= SCHEMA_V2) {
                result.add(loadGraphV2(tag));
            } else {
                List<CenterGraph> migrated = migrateV1ToGraphs(tag, nextCompanionId);
                result.addAll(migrated);
                for (CenterGraph g : migrated) {
                    if (g.id >= nextCompanionId) nextCompanionId = g.id + 1L;
                }
            }
        }
        return result;
    }

    /**
     * Loads and migrates saved graphs bounded to {@code maxGraphs}. When Schema 1 migration expands
     * beyond {@code maxGraphs}, preserves a deep copy of the original pre-migration NBT list in
     * {@link LoadResult#rawLegacyBackup} and reports the dropped count in {@link LoadResult#overflowCount}.
     */
    public static LoadResult loadGraphsBounded(NBTTagList list, int maxGraphs) {
        if (list == null || list.tagCount() == 0) {
            return new LoadResult(Collections.emptyList(), 0, false, null);
        }
        int limit = Math.max(0, maxGraphs);
        long maxId = 0L;
        for (int i = 0; i < list.tagCount(); i++) {
            long id = list.getCompoundTagAt(i)
                .getLong("Id");
            if (id > maxId) maxId = id;
        }
        long nextCompanionId = maxId + 1L;
        boolean migratedFromV1 = false;
        List<CenterGraph> expanded = new ArrayList<>(list.tagCount());
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound tag = list.getCompoundTagAt(i);
            if (detectSchemaVersion(tag) >= SCHEMA_V2) {
                expanded.add(loadGraphV2(tag));
            } else {
                migratedFromV1 = true;
                List<CenterGraph> migrated = migrateV1ToGraphs(tag, nextCompanionId);
                expanded.addAll(migrated);
                for (CenterGraph g : migrated) {
                    if (g.id >= nextCompanionId) nextCompanionId = g.id + 1L;
                }
            }
        }
        int overflowCount = Math.max(0, expanded.size() - limit);
        List<CenterGraph> bounded = overflowCount > 0 ? new ArrayList<>(expanded.subList(0, limit)) : expanded;
        NBTTagList rawLegacyBackup = (migratedFromV1 && overflowCount > 0) ? (NBTTagList) list.copy() : null;
        return new LoadResult(bounded, overflowCount, migratedFromV1, rawLegacyBackup);
    }

    /**
     * Losslessly migrates a single Schema 1 NBT graph into one or more Schema 2 linear chains.
     * Index 0 is always the primary trunk; indices 1..k are companion linear chains extracted from split targets.
     */
    public static List<CenterGraph> migrateV1ToGraphs(NBTTagCompound tag, long nextCompanionId) {
        if (tag == null) throw new IllegalArgumentException("Graph NBT tag must not be null");
        List<String> rules = readStringList(tag.getTagList("Rules", 8), CenterGraph.MAX_RULES);
        List<String> excluded = readStringList(tag.getTagList("EntryExclusions", 8), CenterGraph.MAX_RULES);
        NBTTagList rawNodes = tag.getTagList("Nodes", 10);
        if (rawNodes.tagCount() > CenterGraph.MAX_NODES) {
            throw new IllegalArgumentException("Graph exceeds node budget: " + rawNodes.tagCount());
        }

        int n = rawNodes.tagCount();
        long id = Math.max(0L, tag.getLong("Id"));
        String name = sanitizeName(tag.getString("Name"));
        int priority = tag.getInteger("Priority");
        boolean enabled = tag.getBoolean("Enabled");

        if (n == 0) {
            return Collections.singletonList(
                new CenterGraph(
                    id,
                    name,
                    priority,
                    enabled,
                    rules,
                    Collections.emptyList(),
                    Collections.emptyList(),
                    excluded,
                    Collections.emptyList(),
                    Collections.emptyList()));
        }

        V1Node[] v1Nodes = new V1Node[n];
        for (int i = 0; i < n; i++) {
            v1Nodes[i] = parseV1Node(rawNodes.getCompoundTagAt(i), i, n);
        }

        NBTTagList rawRoutes = tag.getTagList("EntryRoutes", 10);
        if (rawRoutes.tagCount() > CenterGraph.MAX_RULES) {
            throw new IllegalArgumentException("Too many entry routes: " + rawRoutes.tagCount());
        }
        List<CenterGraph.EntryRoute> rawEntryRoutes = new ArrayList<>(rawRoutes.tagCount());
        for (int i = 0; i < rawRoutes.tagCount(); i++) {
            NBTTagCompound row = rawRoutes.getCompoundTagAt(i);
            int targetNode = row.getInteger("Node");
            String rule = row.getString("Rule");
            if (targetNode >= 0 && targetNode < n && rule != null && !rule.isEmpty()) {
                rawEntryRoutes.add(new CenterGraph.EntryRoute(targetNode, rule));
            }
        }

        // Determine primary trunk node set: nodes reachable along primaryNext from node 0 and all entry routes.
        boolean[] inPrimary = new boolean[n];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(0);
        inPrimary[0] = true;
        for (CenterGraph.EntryRoute route : rawEntryRoutes) {
            if (!inPrimary[route.node]) {
                inPrimary[route.node] = true;
                queue.add(route.node);
            }
        }
        while (!queue.isEmpty()) {
            int cur = queue.poll();
            int next = v1Nodes[cur].primaryNext;
            if (next >= 0 && next < n && !inPrimary[next]) {
                inPrimary[next] = true;
                queue.add(next);
            }
        }

        // Remap primary nodes preserving topological order (ascending original index).
        int[] primaryIndexMap = new int[n];
        List<Integer> primaryOrder = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            if (inPrimary[i]) {
                primaryIndexMap[i] = primaryOrder.size();
                primaryOrder.add(i);
            } else {
                primaryIndexMap[i] = -1;
            }
        }

        List<CenterGraph.Node> primaryNodes = new ArrayList<>(primaryOrder.size());
        for (int idx = 0; idx < primaryOrder.size(); idx++) {
            int orig = primaryOrder.get(idx);
            V1Node src = v1Nodes[orig];
            int mappedNext = src.primaryNext >= 0 ? primaryIndexMap[src.primaryNext] : src.primaryNext;
            primaryNodes.add(new CenterGraph.Node(src.process, mappedNext, 0, src.circuit, src.itemAux, src.fluidAux));
        }

        List<CenterGraph.EntryRoute> primaryEntryRoutes = new ArrayList<>(rawEntryRoutes.size());
        for (CenterGraph.EntryRoute route : rawEntryRoutes) {
            int mapped = primaryIndexMap[route.node];
            if (mapped >= 0) primaryEntryRoutes.add(new CenterGraph.EntryRoute(mapped, route.rule));
        }

        CenterGraph primaryGraph = new CenterGraph(
            id,
            name,
            priority,
            enabled,
            rules,
            primaryNodes,
            primaryEntryRoutes,
            excluded,
            Collections.emptyList(),
            Collections.emptyList());

        List<CenterGraph> migrated = new ArrayList<>();
        migrated.add(primaryGraph);

        // Extract secondary split-target branches into companion linear chains so no reachable stage is lost.
        Set<Integer> emittedBranchRoots = new HashSet<>();
        long companionId = Math.max(1L, nextCompanionId);
        int branchCounter = 1;
        for (int orig = 0; orig < n; orig++) {
            V1Node src = v1Nodes[orig];
            for (Map.Entry<Integer, List<String>> branch : src.secondaryTargets.entrySet()) {
                int branchStart = branch.getKey();
                if (inPrimary[branchStart] || !emittedBranchRoots.add(branchStart)) continue;
                List<Integer> chainOrigIndices = traceLinearChain(v1Nodes, branchStart);
                if (chainOrigIndices.isEmpty()) continue;

                List<CenterGraph.Node> companionNodes = new ArrayList<>(chainOrigIndices.size());
                for (int c = 0; c < chainOrigIndices.size(); c++) {
                    V1Node step = v1Nodes[chainOrigIndices.get(c)];
                    int stepNext = c + 1 < chainOrigIndices.size() ? c + 1
                        : (step.primaryNext == CenterGraph.UNCONNECTED ? CenterGraph.UNCONNECTED : CenterGraph.BUS);
                    companionNodes.add(
                        new CenterGraph.Node(step.process, stepNext, 0, step.circuit, step.itemAux, step.fluidAux));
                }

                List<String> branchRules = branch.getValue()
                    .isEmpty() ? rules : branch.getValue();
                String companionName = buildCompanionName(name, branchCounter++);
                migrated.add(
                    new CenterGraph(
                        companionId++,
                        companionName,
                        priority,
                        enabled,
                        branchRules,
                        companionNodes,
                        Collections.emptyList(),
                        excluded));
            }
        }

        return migrated;
    }

    private static CenterGraph loadGraphV2(NBTTagCompound tag) {
        List<String> rules = readStringList(tag.getTagList("Rules", 8), CenterGraph.MAX_RULES);
        List<String> excluded = readStringList(tag.getTagList("EntryExclusions", 8), CenterGraph.MAX_RULES);
        List<String> chainItemAux = tag.hasKey("ItemAux", 9)
            ? readStringList(tag.getTagList("ItemAux", 8), CenterGraph.MAX_AUXILIARY)
            : Collections.emptyList();
        List<String> chainFluidAux = tag.hasKey("FluidAux", 9)
            ? readStringList(tag.getTagList("FluidAux", 8), CenterGraph.MAX_AUXILIARY)
            : Collections.emptyList();

        NBTTagList rawNodes = tag.getTagList("Nodes", 10);
        if (rawNodes.tagCount() > CenterGraph.MAX_NODES) {
            throw new IllegalArgumentException("Graph exceeds node budget: " + rawNodes.tagCount());
        }
        List<CenterGraph.Node> steps = new ArrayList<>(rawNodes.tagCount());
        for (int i = 0; i < rawNodes.tagCount(); i++) {
            NBTTagCompound step = rawNodes.getCompoundTagAt(i);
            CenterProcess process = CenterProcess.fromName(step.getString("Process"));
            int next = step.hasKey("Next", 3) ? step.getInteger("Next") : CenterGraph.BUS;
            int handoffGraphId = next == CenterGraph.HANDOFF ? Math.max(0, step.getInteger("HandoffGraphId")) : 0;
            int circuit = process.supportsCircuit()
                ? Math.max(0, Math.min(CenterGraph.MAX_CIRCUIT, step.getInteger("Circuit")))
                : 0;
            List<String> itemAux = step.hasKey("ItemAux", 9)
                ? readStringList(step.getTagList("ItemAux", 8), CenterGraph.MAX_AUXILIARY)
                : Collections.emptyList();
            List<String> fluidAux = step.hasKey("FluidAux", 9)
                ? readStringList(step.getTagList("FluidAux", 8), CenterGraph.MAX_AUXILIARY)
                : Collections.emptyList();
            steps.add(new CenterGraph.Node(process, next, handoffGraphId, circuit, itemAux, fluidAux));
        }

        NBTTagList rawRoutes = tag.getTagList("EntryRoutes", 10);
        if (rawRoutes.tagCount() > CenterGraph.MAX_RULES) {
            throw new IllegalArgumentException("Too many entry routes: " + rawRoutes.tagCount());
        }
        List<CenterGraph.EntryRoute> entryRoutes = new ArrayList<>(rawRoutes.tagCount());
        for (int i = 0; i < rawRoutes.tagCount(); i++) {
            NBTTagCompound row = rawRoutes.getCompoundTagAt(i);
            entryRoutes.add(new CenterGraph.EntryRoute(row.getInteger("Node"), row.getString("Rule")));
        }

        return new CenterGraph(
            tag.getLong("Id"),
            tag.getString("Name"),
            tag.getInteger("Priority"),
            tag.getBoolean("Enabled"),
            rules,
            steps,
            entryRoutes,
            excluded,
            chainItemAux,
            chainFluidAux);
    }

    private static final class V1Node {

        final CenterProcess process;
        final int circuit;
        final int primaryNext;
        final Map<Integer, List<String>> secondaryTargets;
        final List<String> itemAux;
        final List<String> fluidAux;

        V1Node(CenterProcess process, int circuit, int primaryNext, Map<Integer, List<String>> secondaryTargets,
            List<String> itemAux, List<String> fluidAux) {
            this.process = process;
            this.circuit = circuit;
            this.primaryNext = primaryNext;
            this.secondaryTargets = secondaryTargets;
            this.itemAux = itemAux;
            this.fluidAux = fluidAux;
        }
    }

    private static V1Node parseV1Node(NBTTagCompound step, int nodeIndex, int totalNodes) {
        CenterProcess process = CenterProcess.fromName(step.getString("Process"));
        int circuit = process.supportsCircuit()
            ? Math.max(0, Math.min(CenterGraph.MAX_CIRCUIT, step.getInteger("Circuit")))
            : 0;

        // Parse legacy Filters map: slot -> allow rules.
        Map<Integer, List<String>> allowFiltersBySlot = new HashMap<>();
        if (step.hasKey("Filters", 9)) {
            NBTTagList filters = step.getTagList("Filters", 10);
            for (int f = 0; f < filters.tagCount(); f++) {
                NBTTagCompound filter = filters.getCompoundTagAt(f);
                if (!filter.getBoolean("Allow")) continue;
                int slot = filter.getInteger("Slot");
                List<String> fRules = readStringList(filter.getTagList("Rules", 8), CenterGraph.MAX_RULES);
                if (!fRules.isEmpty()) allowFiltersBySlot.put(slot, fRules);
            }
        }

        // Parse legacy Targets[] into primaryNext + ordered secondaryTargets.
        int[] targets = step.getIntArray("Targets");
        int primaryNext = CenterGraph.BUS;
        boolean hasUnconnected = false;
        Map<Integer, List<String>> secondaryTargets = new LinkedHashMap<>();
        for (int slot = 0; slot < targets.length; slot++) {
            int t = targets[slot];
            if (t == CenterGraph.UNCONNECTED) {
                hasUnconnected = true;
            } else if (t > nodeIndex && t < totalNodes) {
                if (primaryNext < 0) {
                    primaryNext = t;
                } else if (t != primaryNext && !secondaryTargets.containsKey(t)) {
                    List<String> slotRules = allowFiltersBySlot.getOrDefault(slot, Collections.emptyList());
                    secondaryTargets.put(t, slotRules);
                }
            }
        }
        if (primaryNext < 0 && hasUnconnected) {
            primaryNext = CenterGraph.UNCONNECTED;
        }

        // Split legacy Auxiliary string list into separate itemAux and fluidAux whitelists.
        List<String> itemAux = new ArrayList<>();
        List<String> fluidAux = new ArrayList<>();
        if (step.hasKey("Auxiliary", 9)) {
            NBTTagList aux = step.getTagList("Auxiliary", 8);
            for (int i = 0; i < aux.tagCount(); i++) {
                String entry = aux.getStringTagAt(i);
                if (entry == null || entry.isEmpty()) continue;
                if (ITEM_KEY_PATTERN.matcher(entry)
                    .matches()) {
                    if (itemAux.size() < CenterGraph.MAX_AUXILIARY) itemAux.add(entry);
                } else if (FLUID_NAME_PATTERN.matcher(entry)
                    .matches()) {
                        if (fluidAux.size() < CenterGraph.MAX_AUXILIARY) fluidAux.add(entry);
                    }
            }
        }

        return new V1Node(process, circuit, primaryNext, secondaryTargets, itemAux, fluidAux);
    }

    private static List<Integer> traceLinearChain(V1Node[] nodes, int start) {
        List<Integer> chain = new ArrayList<>();
        int cur = start;
        while (cur >= 0 && cur < nodes.length && chain.size() < CenterGraph.MAX_NODES) {
            chain.add(cur);
            int next = nodes[cur].primaryNext;
            if (next <= cur || next >= nodes.length) break;
            cur = next;
        }
        return chain;
    }

    private static String sanitizeName(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), 32));
        for (int i = 0; i < raw.length() && sb.length() < 32; i++) {
            char c = raw.charAt(i);
            if (!Character.isISOControl(c)) sb.append(c);
        }
        return sb.toString();
    }

    private static String buildCompanionName(String baseName, int branchIndex) {
        String suffix = "#" + branchIndex;
        String base = baseName == null || baseName.isEmpty() ? "Branch" : baseName;
        int maxBase = 32 - suffix.length();
        if (base.length() > maxBase) base = base.substring(0, maxBase);
        return base + suffix;
    }

    private static NBTTagList writeStringList(List<String> values) {
        NBTTagList list = new NBTTagList();
        for (int i = 0; i < values.size(); i++) list.appendTag(new NBTTagString(values.get(i)));
        return list;
    }

    private static List<String> readStringList(NBTTagList list, int maxCount) {
        if (list == null) return Collections.emptyList();
        if (list.tagCount() > maxCount) {
            throw new IllegalArgumentException("String list exceeds budget: " + list.tagCount());
        }
        List<String> result = new ArrayList<>(list.tagCount());
        for (int i = 0; i < list.tagCount(); i++) result.add(list.getStringTagAt(i));
        return result;
    }
}
