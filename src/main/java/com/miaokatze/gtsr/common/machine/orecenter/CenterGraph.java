// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.regex.Pattern;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.util.GTUtility;

/**
 * Linear processing chain graph with cross-chain HANDOFF (-3) routing, separate item/fluid auxiliary whitelists,
 * general ore/item/fluid entry rules, Kahn DAG acyclicity validation, and immutable precomputed
 * {@link CompiledGraphSet}.
 */
public final class CenterGraph {

    public static final int MAX_GRAPHS = 54;
    public static final int MAX_NODES = 64;
    public static final int MAX_RULES = 128;
    public static final int MAX_AUXILIARY = 32;
    public static final int MAX_CIRCUIT = 24;
    public static final int BUS = -1;
    public static final int UNCONNECTED = -2;
    public static final int HANDOFF = -3;
    public static final int AUTO_POSITION = Integer.MIN_VALUE;
    static final int MAX_DEPTH = 32;
    private static final int MAX_RULE_CHARACTERS = 24576;

    private static final Pattern ITEM_KEY_PATTERN = Pattern.compile("[A-Za-z0-9_.|/-]+:[A-Za-z0-9_.|/-]+@[0-9]{1,5}");
    private static final Pattern FLUID_NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.:/-]+");
    private static final Pattern ITEM_RULE_PATTERN = Pattern
        .compile("item:[A-Za-z0-9_.|/-]+:[A-Za-z0-9_.|/-]+@[0-9]{1,5}");
    private static final Pattern FLUID_RULE_PATTERN = Pattern.compile("fluid:[A-Za-z0-9_.:/-]+");

    /**
     * Pure-Java compiled matcher for ore-dict/regex rules, {@code item:<mod>:<id>@<meta>}, and {@code fluid:<name>}.
     */
    private static final class EntryMatcher {

        private final String itemKey;
        private final String fluidName;
        private final CenterOreRule oreRule;

        EntryMatcher(String rule) {
            if (rule == null || rule.isEmpty()
                || rule.length() > CenterOreRule.MAX_LENGTH
                || rule.indexOf('\n') >= 0
                || rule.indexOf('\r') >= 0) {
                throw new IllegalArgumentException("Entry rule must have 1-1024 characters on one line");
            }
            if (rule.startsWith("fluid:")) {
                if (!FLUID_RULE_PATTERN.matcher(rule)
                    .matches()) {
                    throw new IllegalArgumentException("Invalid fluid entry rule: " + rule);
                }
                this.fluidName = rule.substring(6);
                this.itemKey = null;
                this.oreRule = null;
            } else if (rule.startsWith("item:")) {
                if (!ITEM_RULE_PATTERN.matcher(rule)
                    .matches()) {
                    throw new IllegalArgumentException("Invalid registered item rule: " + rule);
                }
                this.itemKey = rule.substring(5);
                this.fluidName = null;
                this.oreRule = null;
            } else {
                this.itemKey = null;
                this.fluidName = null;
                this.oreRule = new CenterOreRule(rule);
            }
        }

        boolean isFluidRule() {
            return fluidName != null;
        }

        boolean matchesItemKey(String candidateItemKey, String[] tags) {
            if (fluidName != null) return false;
            if (itemKey != null) return candidateItemKey != null && itemKey.equals(candidateItemKey);
            if (tags == null || tags.length == 0) return false;
            try {
                return oreRule.matches(null, tags);
            } catch (CenterOreRule.Limit ignored) {
                return false;
            }
        }

        boolean matchesItemStack(ItemStack stack, String[] tags) {
            if (fluidName != null || stack == null) return false;
            if (itemKey != null) {
                GameRegistry.UniqueIdentifier uid = GameRegistry.findUniqueIdentifierFor(stack.getItem());
                return uid != null && itemKey.equals(uid + "@" + stack.getItemDamage());
            }
            if (tags == null || tags.length == 0) return false;
            try {
                return oreRule.matches(stack, tags);
            } catch (CenterOreRule.Limit ignored) {
                return false;
            }
        }

        boolean matchesFluidName(String candidateFluidName) {
            return fluidName != null && candidateFluidName != null && fluidName.equals(candidateFluidName);
        }

        boolean matchesFluidStack(FluidStack fluid) {
            return fluidName != null && fluid != null
                && fluid.getFluid() != null
                && fluidName.equals(
                    fluid.getFluid()
                        .getName());
        }
    }

    public static final class EntryRoute {

        public final int node;
        public final String rule;
        private final EntryMatcher compiled;

        public EntryRoute(int node, String rule) {
            if (node < 0) throw new IllegalArgumentException("Invalid entry node: " + node);
            this.node = node;
            this.rule = rule;
            this.compiled = new EntryMatcher(rule);
        }

        public boolean isFluidRule() {
            return compiled.isFluidRule();
        }

        public boolean matchesItemKey(String itemKey, String[] tags) {
            return compiled.matchesItemKey(itemKey, tags);
        }

        public boolean matchesFluidName(String fluidName) {
            return compiled.matchesFluidName(fluidName);
        }

        public boolean matches(ItemStack stack, String[] tags) {
            return compiled.matchesItemStack(stack, tags);
        }

        public boolean matchesFluid(FluidStack fluid) {
            return compiled.matchesFluidStack(fluid);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof EntryRoute other)) return false;
            return node == other.node && rule.equals(other.rule);
        }

        @Override
        public int hashCode() {
            return 31 * node + rule.hashCode();
        }
    }

    /** A single linear processing step inside a {@link CenterGraph} chain. */
    public static final class Node {

        public final CenterProcess process;
        /** >= 0: next node index in this chain; -1 (BUS): output; -2 (UNCONNECTED); -3 (HANDOFF): pass downstream. */
        public final int next;
        /**
         * 0: rule-match any eligible downstream chain; > 0: explicit downstream chain ID. Must be 0 if next != HANDOFF.
         */
        public final int handoffGraphId;
        /** Integrated circuit number 0..24 (0 = unset). */
        public final int circuit;
        public final int x, y;
        private final List<String> itemAuxWhitelist;
        private final List<String> fluidAuxWhitelist;

        public Node(CenterProcess process, int next) {
            this(process, next, 0, 0, Collections.emptyList(), Collections.emptyList(), AUTO_POSITION, AUTO_POSITION);
        }

        public Node(CenterProcess process, int next, int circuit) {
            this(
                process,
                next,
                0,
                circuit,
                Collections.emptyList(),
                Collections.emptyList(),
                AUTO_POSITION,
                AUTO_POSITION);
        }

        public Node(CenterProcess process, int next, int handoffGraphId, int circuit) {
            this(
                process,
                next,
                handoffGraphId,
                circuit,
                Collections.emptyList(),
                Collections.emptyList(),
                AUTO_POSITION,
                AUTO_POSITION);
        }

        public Node(CenterProcess process, int next, int handoffGraphId, int circuit, List<String> itemAuxWhitelist,
            List<String> fluidAuxWhitelist) {
            this(
                process,
                next,
                handoffGraphId,
                circuit,
                itemAuxWhitelist,
                fluidAuxWhitelist,
                AUTO_POSITION,
                AUTO_POSITION);
        }

        public Node(CenterProcess process, int next, int handoffGraphId, int circuit, List<String> itemAuxWhitelist,
            List<String> fluidAuxWhitelist, int x, int y) {
            if (process == null || next < HANDOFF || circuit < 0 || circuit > MAX_CIRCUIT) {
                throw new IllegalArgumentException("Invalid processing node");
            }
            if (handoffGraphId < 0) {
                throw new IllegalArgumentException("Negative handoffGraphId: " + handoffGraphId);
            }
            if (next != HANDOFF && handoffGraphId != 0) {
                throw new IllegalArgumentException("handoffGraphId is only valid when next == HANDOFF (-3)");
            }
            if (circuit != 0 && !process.supportsCircuit()) {
                throw new IllegalArgumentException("Process does not support integrated circuit: " + process);
            }
            if (x != AUTO_POSITION && (x < -8192 || x > 8192)) {
                throw new IllegalArgumentException("Node X outside canvas bounds: " + x);
            }
            if (y != AUTO_POSITION && (y < -8192 || y > 8192)) {
                throw new IllegalArgumentException("Node Y outside canvas bounds: " + y);
            }
            this.process = process;
            this.next = next;
            this.handoffGraphId = handoffGraphId;
            this.circuit = circuit;
            this.x = x;
            this.y = y;
            this.itemAuxWhitelist = validateItemAuxList(itemAuxWhitelist);
            this.fluidAuxWhitelist = validateFluidAuxList(fluidAuxWhitelist);
        }

        public boolean isHandoff() {
            return next == HANDOFF;
        }

        public boolean isExplicitHandoff() {
            return next == HANDOFF && handoffGraphId > 0;
        }

        public boolean isRuleMatchHandoff() {
            return next == HANDOFF && handoffGraphId == 0;
        }

        public List<String> itemAuxWhitelist() {
            return itemAuxWhitelist;
        }

        public List<String> fluidAuxWhitelist() {
            return fluidAuxWhitelist;
        }

        public boolean hasItemAuxWhitelist() {
            return !itemAuxWhitelist.isEmpty();
        }

        public boolean hasFluidAuxWhitelist() {
            return !fluidAuxWhitelist.isEmpty();
        }

        public Node withNext(int newNext, int newHandoffGraphId) {
            return new Node(
                process,
                newNext,
                newNext == HANDOFF ? newHandoffGraphId : 0,
                circuit,
                itemAuxWhitelist,
                fluidAuxWhitelist,
                x,
                y);
        }

        public Node withCircuit(int newCircuit) {
            return new Node(process, next, handoffGraphId, newCircuit, itemAuxWhitelist, fluidAuxWhitelist, x, y);
        }

        public Node withAuxWhitelists(List<String> newItemAux, List<String> newFluidAux) {
            return new Node(process, next, handoffGraphId, circuit, newItemAux, newFluidAux, x, y);
        }

        public Node withPosition(int newX, int newY) {
            if (newX < -8192 || newX > 8192 || newY < -8192 || newY > 8192) {
                throw new IllegalArgumentException("Node position outside canvas bounds");
            }
            return new Node(process, next, handoffGraphId, circuit, itemAuxWhitelist, fluidAuxWhitelist, newX, newY);
        }

        public Node withoutPosition() {
            return new Node(
                process,
                next,
                handoffGraphId,
                circuit,
                itemAuxWhitelist,
                fluidAuxWhitelist,
                AUTO_POSITION,
                AUTO_POSITION);
        }

        public boolean acceptsAuxiliaryItemKey(String itemKey) {
            if (itemAuxWhitelist.isEmpty()) return true;
            if (itemKey == null || itemKey.isEmpty()) return false;
            for (int i = 0; i < itemAuxWhitelist.size(); i++) {
                if (itemAuxWhitelist.get(i)
                    .equals(itemKey)) return true;
            }
            return false;
        }

        public boolean acceptsAuxiliaryFluidName(String fluidName) {
            if (fluidAuxWhitelist.isEmpty()) return true;
            if (fluidName == null || fluidName.isEmpty()) return false;
            for (int i = 0; i < fluidAuxWhitelist.size(); i++) {
                if (fluidAuxWhitelist.get(i)
                    .equals(fluidName)) return true;
            }
            return false;
        }

        public boolean acceptsAuxiliary(ItemStack item) {
            if (itemAuxWhitelist.isEmpty()) return true;
            if (item == null) return false;
            GameRegistry.UniqueIdentifier uid = GameRegistry.findUniqueIdentifierFor(item.getItem());
            return uid != null && acceptsAuxiliaryItemKey(uid + "@" + item.getItemDamage());
        }

        public boolean acceptsAuxiliary(FluidStack fluid) {
            if (fluidAuxWhitelist.isEmpty()) return true;
            return fluid != null && fluid.getFluid() != null
                && acceptsAuxiliaryFluidName(
                    fluid.getFluid()
                        .getName());
        }

        /** GT5u catalyst convention: {@code stackSize == 0} means catalyst is required but never consumed. */
        public static boolean isCatalystInput(int stackSize) {
            return stackSize == 0;
        }

        public static boolean isCatalystInput(ItemStack stack) {
            return stack != null && stack.stackSize == 0;
        }

        /** Returns total consumed item count across {@code runs}; zero for catalysts ({@code stackSize == 0}). */
        public static long consumedAmount(int stackSize, long runs) {
            if (runs < 0) throw new IllegalArgumentException("Negative run count: " + runs);
            if (stackSize <= 0 || runs == 0) return 0L;
            return Math.multiplyExact((long) stackSize, runs);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Node other)) return false;
            return process == other.process && next == other.next
                && handoffGraphId == other.handoffGraphId
                && circuit == other.circuit
                && x == other.x
                && y == other.y
                && itemAuxWhitelist.equals(other.itemAuxWhitelist)
                && fluidAuxWhitelist.equals(other.fluidAuxWhitelist);
        }

        @Override
        public int hashCode() {
            return Objects.hash(process, next, handoffGraphId, circuit, x, y, itemAuxWhitelist, fluidAuxWhitelist);
        }
    }

    public static final class BusPosition {

        public final int x, y;

        public BusPosition(int x, int y) {
            if (x < -8192 || x > 8192 || y < -8192 || y > 8192) {
                throw new IllegalArgumentException("Bus position outside canvas bounds");
            }
            this.x = x;
            this.y = y;
        }

        void save(NBTTagCompound graph, String key) {
            NBTTagCompound position = new NBTTagCompound();
            position.setInteger("X", x);
            position.setInteger("Y", y);
            graph.setTag(key, position);
        }

        static BusPosition load(NBTTagCompound graph, String key) {
            NBTTagCompound position = graph.getCompoundTag(key);
            return position.hasKey("X", 3) && position.hasKey("Y", 3)
                ? new BusPosition(position.getInteger("X"), position.getInteger("Y"))
                : null;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BusPosition other)) return false;
            return x == other.x && y == other.y;
        }

        @Override
        public int hashCode() {
            return 31 * x + y;
        }
    }

    /** Result of Kahn's algorithm acyclicity validation over cross-chain HANDOFF edges. */
    public static final class DagValidationResult {

        public final boolean valid;
        public final String errorMessage;
        private final long[] cycleGraphIds;
        private final int[] topoOrder;

        private DagValidationResult(boolean valid, String errorMessage, long[] cycleGraphIds, int[] topoOrder) {
            this.valid = valid;
            this.errorMessage = errorMessage;
            this.cycleGraphIds = cycleGraphIds;
            this.topoOrder = topoOrder;
        }

        public long[] cycleGraphIds() {
            return cycleGraphIds.clone();
        }

        public int[] topoOrder() {
            return topoOrder.clone();
        }

        static DagValidationResult ok(int[] topoOrder) {
            return new DagValidationResult(true, "", new long[0], topoOrder);
        }

        static DagValidationResult cyclic(String errorMessage, long[] cycleGraphIds) {
            return new DagValidationResult(false, errorMessage, cycleGraphIds, new int[0]);
        }
    }

    /**
     * Immutable precomputed graph-set & bay-scaling snapshot.
     * Rebuilt ONLY on graph mutation, NBT load, or bay change; zero allocations during steady-state evaluation.
     */
    public static final class CompiledGraphSet {

        public final List<CenterGraph> graphs;
        private final int[] topoOrder;
        private final long[] sortedGraphIds;
        private final int[] sortedGraphIndices;
        private final int[][] explicitHandoffTargets;
        private final int[][] bayGradeCounts;
        private final int[] bayCounts;
        private final int[] baySpeedSums;
        private final long[] bayStandbyEuSums;
        private final long[] baySteamHoldSums;
        private final long totalStandbyEu;
        private final long totalSteamHold;
        private final long fingerprint;

        private CompiledGraphSet(List<CenterGraph> graphs, int[] topoOrder, int[][] bayGradeCounts) {
            this.graphs = Collections.unmodifiableList(new ArrayList<>(graphs));
            this.topoOrder = topoOrder;

            int n = this.graphs.size();
            long[][] idPairs = new long[n][2];
            for (int i = 0; i < n; i++) {
                idPairs[i][0] = this.graphs.get(i).id;
                idPairs[i][1] = i;
            }
            Arrays.sort(idPairs, (a, b) -> {
                int c = Long.compare(a[0], b[0]);
                return c != 0 ? c : Long.compare(a[1], b[1]);
            });
            this.sortedGraphIds = new long[n];
            this.sortedGraphIndices = new int[n];
            for (int i = 0; i < n; i++) {
                this.sortedGraphIds[i] = idPairs[i][0];
                this.sortedGraphIndices[i] = (int) idPairs[i][1];
            }

            this.explicitHandoffTargets = new int[n][];
            for (int i = 0; i < n; i++) {
                CenterGraph g = this.graphs.get(i);
                int count = 0;
                for (int k = 0; k < g.nodes.size(); k++) {
                    Node node = g.nodes.get(k);
                    if (node.isExplicitHandoff() && resolveExplicitHandoffIndex(node.handoffGraphId) >= 0) count++;
                }
                int[] targets = count == 0 ? EMPTY_INT_ARRAY : new int[count];
                int pos = 0;
                for (int k = 0; k < g.nodes.size(); k++) {
                    Node node = g.nodes.get(k);
                    if (node.isExplicitHandoff()) {
                        int targetIdx = resolveExplicitHandoffIndex(node.handoffGraphId);
                        if (targetIdx >= 0) targets[pos++] = targetIdx;
                    }
                }
                this.explicitHandoffTargets[i] = targets;
            }

            CenterModule[] modules = CenterModule.values();
            int mCount = modules.length;
            this.bayGradeCounts = new int[mCount][CenterModule.GRADES];
            this.bayCounts = new int[mCount];
            this.baySpeedSums = new int[mCount];
            this.bayStandbyEuSums = new long[mCount];
            this.baySteamHoldSums = new long[mCount];
            long standbySum = 0L;
            long steamSum = 0L;
            for (int m = 0; m < mCount; m++) {
                if (bayGradeCounts != null && m < bayGradeCounts.length && bayGradeCounts[m] != null) {
                    int len = Math.min(CenterModule.GRADES, bayGradeCounts[m].length);
                    for (int g = 0; g < len; g++) {
                        int c = bayGradeCounts[m][g];
                        if (c < 0) throw new IllegalArgumentException("Negative bay count: " + c);
                        this.bayGradeCounts[m][g] = c;
                    }
                }
                CenterModule mod = modules[m];
                this.bayCounts[m] = mod.bayCount(this.bayGradeCounts[m]);
                this.baySpeedSums[m] = mod.baySpeedSum(this.bayGradeCounts[m]);
                this.bayStandbyEuSums[m] = mod.bayStandbyEuSum(this.bayCounts[m]);
                this.baySteamHoldSums[m] = mod.baySteamHoldSum(this.bayCounts[m]);
                if (mod.isProcessingModule()) {
                    standbySum += this.bayStandbyEuSums[m];
                    steamSum += this.baySteamHoldSums[m];
                }
            }
            this.totalStandbyEu = standbySum;
            this.totalSteamHold = steamSum;
            this.fingerprint = computeFingerprint(this.graphs, this.bayGradeCounts);
        }

        private static final int[] EMPTY_INT_ARRAY = new int[0];

        public int graphCount() {
            return graphs.size();
        }

        public CenterGraph graphAt(int index) {
            return graphs.get(index);
        }

        public int topoCount() {
            return topoOrder.length;
        }

        /** Zero-allocation topological graph index lookup. */
        public int topoGraphIndexAt(int topoPosition) {
            return topoOrder[topoPosition];
        }

        /** Zero-allocation topological graph lookup. */
        public CenterGraph topoGraphAt(int topoPosition) {
            return graphs.get(topoOrder[topoPosition]);
        }

        public int[] topoOrderCopy() {
            return topoOrder.clone();
        }

        /** Zero-allocation O(log N) lookup of an explicit handoff target graph index by ID, or -1 if absent. */
        public int resolveExplicitHandoffIndex(long handoffGraphId) {
            if (handoffGraphId <= 0 || sortedGraphIds.length == 0) return -1;
            int idx = Arrays.binarySearch(sortedGraphIds, handoffGraphId);
            if (idx < 0) return -1;
            while (idx > 0 && sortedGraphIds[idx - 1] == handoffGraphId) idx--;
            return sortedGraphIndices[idx];
        }

        public int explicitHandoffTargetCount(int graphIndex) {
            return explicitHandoffTargets[graphIndex].length;
        }

        public int explicitHandoffTargetAt(int graphIndex, int offset) {
            return explicitHandoffTargets[graphIndex][offset];
        }

        public int bayCount(CenterModule module) {
            return bayCounts[module.ordinal()];
        }

        public int baySpeedSum(CenterModule module) {
            return baySpeedSums[module.ordinal()];
        }

        public long bayStandbyEuSum(CenterModule module) {
            return bayStandbyEuSums[module.ordinal()];
        }

        public long baySteamHoldSum(CenterModule module) {
            return baySteamHoldSums[module.ordinal()];
        }

        public long totalStandbyEu() {
            return totalStandbyEu;
        }

        public long totalSteamHold() {
            return totalSteamHold;
        }

        public boolean hasProcess(CenterProcess process) {
            return bayCounts[process.module.ordinal()] > 0;
        }

        public double effectiveTimeMultiplier(CenterModule module) {
            int speed = baySpeedSums[module.ordinal()];
            return speed <= 0 ? Double.POSITIVE_INFINITY : module.recipeTimePercent / (100.0 * speed);
        }

        public long fingerprint() {
            return fingerprint;
        }

        /** Zero-allocation structural equality check used by {@link CenterGraph#rebuildIfChanged}. */
        public boolean matchesInputs(List<CenterGraph> candidateGraphs, int[][] candidateBayCounts) {
            if (candidateGraphs == null || candidateGraphs.size() != graphs.size()) return false;
            for (int i = 0; i < graphs.size(); i++) {
                if (!graphs.get(i)
                    .equals(candidateGraphs.get(i))) return false;
            }
            int mCount = bayGradeCounts.length;
            for (int m = 0; m < mCount; m++) {
                int[] row = candidateBayCounts != null && m < candidateBayCounts.length ? candidateBayCounts[m] : null;
                for (int g = 0; g < CenterModule.GRADES; g++) {
                    int val = row != null && g < row.length ? row[g] : 0;
                    if (bayGradeCounts[m][g] != val) return false;
                }
            }
            return true;
        }

        private static long computeFingerprint(List<CenterGraph> graphs, int[][] bayGradeCounts) {
            long h = 0xcbf29ce484222325L;
            for (int i = 0; i < graphs.size(); i++) {
                h = (h ^ graphs.get(i)
                    .hashCode()) * 0x100000001b3L;
            }
            for (int m = 0; m < bayGradeCounts.length; m++) {
                for (int g = 0; g < CenterModule.GRADES; g++) {
                    h = (h ^ bayGradeCounts[m][g]) * 0x100000001b3L;
                }
            }
            return h;
        }
    }

    public final int priority;
    public final boolean enabled;
    public final long id;
    public final String name;
    private final List<String> rules;
    private final List<EntryMatcher> compiled;
    public final List<Node> nodes;
    private final List<EntryRoute> entryRoutes;
    private final List<String> excludedRules;
    private final List<EntryMatcher> excluded;
    private final List<String> itemAuxWhitelist;
    private final List<String> fluidAuxWhitelist;
    private final boolean runnable;
    private final boolean acceptsFluidOnly;
    private final boolean hasHandoff;
    public final BusPosition inputPosition, outputPosition;

    public CenterGraph(int priority, boolean enabled, List<String> oreRules, List<Node> nodes) {
        this(0, "", priority, enabled, oreRules, nodes);
    }

    public CenterGraph(long id, String name, int priority, boolean enabled, List<String> oreRules, List<Node> nodes) {
        this(id, name, priority, enabled, oreRules, nodes, Collections.emptyList(), Collections.emptyList());
    }

    public CenterGraph(long id, String name, int priority, boolean enabled, List<String> oreRules, List<Node> nodes,
        List<EntryRoute> entryRoutes, List<String> excludedRules) {
        this(
            id,
            name,
            priority,
            enabled,
            oreRules,
            nodes,
            entryRoutes,
            excludedRules,
            Collections.emptyList(),
            Collections.emptyList(),
            null,
            null);
    }

    public CenterGraph(long id, String name, int priority, boolean enabled, List<String> oreRules, List<Node> nodes,
        List<EntryRoute> entryRoutes, List<String> excludedRules, List<String> itemAuxWhitelist,
        List<String> fluidAuxWhitelist, BusPosition inputPosition, BusPosition outputPosition) {
        if (nodes == null || oreRules == null || entryRoutes == null || excludedRules == null) {
            throw new IllegalArgumentException("Graph lists must not be null");
        }
        if (nodes.size() > MAX_NODES || oreRules.size() > MAX_RULES
            || entryRoutes.size() > MAX_RULES
            || excludedRules.size() > MAX_RULES) {
            throw new IllegalArgumentException("Graph exceeds its node or rule budget");
        }
        if (id < 0 || name == null
            || name.length() > 32
            || name.chars()
                .anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid graph identity");
        }
        this.priority = priority;
        this.enabled = enabled;
        this.id = id;
        this.name = name;
        this.inputPosition = inputPosition;
        this.outputPosition = outputPosition;
        this.rules = immutableRules(oreRules);
        this.nodes = Collections.unmodifiableList(new ArrayList<>(nodes));
        this.entryRoutes = Collections.unmodifiableList(new ArrayList<>(entryRoutes));
        this.excludedRules = immutableRules(excludedRules);
        this.itemAuxWhitelist = validateItemAuxList(itemAuxWhitelist);
        this.fluidAuxWhitelist = validateFluidAuxList(fluidAuxWhitelist);
        this.excluded = compile(this.excludedRules);

        int[] depth = new int[this.nodes.size()];
        if (!this.nodes.isEmpty()) depth[0] = 1;
        boolean reachable = !this.nodes.isEmpty();
        int ruleChars = this.rules.stream()
            .mapToInt(String::length)
            .sum();
        int ruleCount = this.rules.size() + this.excludedRules.size() + this.entryRoutes.size();
        for (String rule : this.excludedRules) ruleChars += rule.length();
        for (EntryRoute route : this.entryRoutes) {
            if (route.node < 0 || route.node >= this.nodes.size()) {
                throw new IllegalArgumentException("Invalid entry route node: " + route.node);
            }
            depth[route.node] = 1;
            ruleChars += route.rule.length();
        }
        if (ruleCount > MAX_RULES || ruleChars > MAX_RULE_CHARACTERS) {
            throw new IllegalArgumentException("Graph filter budget exceeded");
        }

        boolean foundHandoff = false;
        for (int i = 0; i < this.nodes.size(); i++) {
            Node node = this.nodes.get(i);
            if (node == null) throw new IllegalArgumentException("Null node at index " + i);
            if (depth[i] > MAX_DEPTH) throw new IllegalArgumentException("Graph too deep");
            if (depth[i] == 0) reachable = false;
            int target = node.next;
            if (target < HANDOFF || target >= this.nodes.size() || (target >= 0 && target <= i)) {
                throw new IllegalArgumentException("Invalid or cyclic intra-chain link at node " + i + ": " + target);
            }
            if (target == UNCONNECTED) reachable = false;
            if (target == HANDOFF) foundHandoff = true;
            if (target >= 0 && depth[i] != 0) depth[target] = Math.max(depth[target], depth[i] + 1);
        }

        this.runnable = reachable;
        this.hasHandoff = foundHandoff;
        this.compiled = compile(this.rules);

        boolean fluidEntry = false;
        for (int i = 0; i < this.compiled.size(); i++) {
            if (this.compiled.get(i)
                .isFluidRule()) {
                fluidEntry = true;
                break;
            }
        }
        if (!fluidEntry) {
            for (int i = 0; i < this.entryRoutes.size(); i++) {
                if (this.entryRoutes.get(i)
                    .isFluidRule()) {
                    fluidEntry = true;
                    break;
                }
            }
        }
        this.acceptsFluidOnly = fluidEntry;
    }

    public List<String> rules() {
        return rules;
    }

    public List<EntryRoute> entryRoutes() {
        return entryRoutes;
    }

    public List<String> excludedRules() {
        return excludedRules;
    }

    public List<String> itemAuxWhitelist() {
        return itemAuxWhitelist;
    }

    public List<String> fluidAuxWhitelist() {
        return fluidAuxWhitelist;
    }

    public boolean fallback() {
        return rules.isEmpty();
    }

    public boolean runnable() {
        return runnable;
    }

    public boolean acceptsFluidOnly() {
        return acceptsFluidOnly;
    }

    public boolean hasHandoff() {
        return hasHandoff;
    }

    public CenterGraph reconfigure(String name, int priority, boolean enabled, List<String> rules, List<Node> nodes,
        List<EntryRoute> entries) {
        return new CenterGraph(
            id,
            name,
            priority,
            enabled,
            rules,
            nodes,
            entries,
            excludedRules,
            itemAuxWhitelist,
            fluidAuxWhitelist,
            inputPosition,
            outputPosition);
    }

    public CenterGraph withId(long replacement) {
        return new CenterGraph(
            replacement,
            name,
            priority,
            enabled,
            rules,
            nodes,
            entryRoutes,
            excludedRules,
            itemAuxWhitelist,
            fluidAuxWhitelist,
            inputPosition,
            outputPosition);
    }

    public CenterGraph withBusPositions(BusPosition input, BusPosition output) {
        return new CenterGraph(
            id,
            name,
            priority,
            enabled,
            rules,
            nodes,
            entryRoutes,
            excludedRules,
            itemAuxWhitelist,
            fluidAuxWhitelist,
            input,
            output);
    }

    public CenterGraph withAuxWhitelists(List<String> newItemAux, List<String> newFluidAux) {
        return new CenterGraph(
            id,
            name,
            priority,
            enabled,
            rules,
            nodes,
            entryRoutes,
            excludedRules,
            newItemAux,
            newFluidAux,
            inputPosition,
            outputPosition);
    }

    public boolean matchesItemKey(String itemKey, String[] tags) {
        return permitsItemKeyExclusions(itemKey, tags) && matchesItemKeyRules(compiled, itemKey, tags);
    }

    public boolean permitsItemKeyExclusions(String itemKey, String[] tags) {
        return !matchesItemKeyRules(excluded, itemKey, tags);
    }

    public boolean matches(ItemStack stack, String[] tags) {
        return permitsInputExclusions(stack, tags) && matchesItemStackRules(compiled, stack, tags);
    }

    /** Both explicit and fallback admission must honor the same saved exclusions. */
    public boolean permitsInputExclusions(ItemStack stack, String[] tags) {
        return !matchesItemStackRules(excluded, stack, tags);
    }

    public boolean matchesFluidName(String fluidName) {
        return permitsFluidNameExclusions(fluidName) && matchesFluidNameRules(compiled, fluidName);
    }

    public boolean permitsFluidNameExclusions(String fluidName) {
        return !matchesFluidNameRules(excluded, fluidName);
    }

    public boolean matchesFluid(FluidStack fluid) {
        if (fluid == null || fluid.getFluid() == null) return false;
        return matchesFluidName(
            fluid.getFluid()
                .getName());
    }

    public int entryForItemKey(String itemKey, String[] tags) {
        for (int i = 0; i < entryRoutes.size(); i++) {
            EntryRoute route = entryRoutes.get(i);
            if (route.matchesItemKey(itemKey, tags)) return route.node;
        }
        return 0;
    }

    public int entry(ItemStack stack, String[] tags) {
        for (int i = 0; i < entryRoutes.size(); i++) {
            EntryRoute route = entryRoutes.get(i);
            if (route.matches(stack, tags)) return route.node;
        }
        return 0;
    }

    public int entryForFluidName(String fluidName) {
        if (fluidName == null || fluidName.isEmpty()) return -1;
        for (int i = 0; i < entryRoutes.size(); i++) {
            EntryRoute route = entryRoutes.get(i);
            if (route.matchesFluidName(fluidName)) return route.node;
        }
        for (int i = 0; i < compiled.size(); i++) {
            if (compiled.get(i)
                .matchesFluidName(fluidName)) return 0;
        }
        return -1;
    }

    public int entryForFluid(FluidStack fluid) {
        if (fluid == null || fluid.getFluid() == null) return -1;
        return entryForFluidName(
            fluid.getFluid()
                .getName());
    }

    public boolean acceptsAuxiliaryItemKey(int nodeIndex, String itemKey) {
        if (!itemAuxWhitelist.isEmpty()) {
            if (itemKey == null || !itemAuxWhitelist.contains(itemKey)) return false;
        }
        return nodeIndex >= 0 && nodeIndex < nodes.size()
            && nodes.get(nodeIndex)
                .acceptsAuxiliaryItemKey(itemKey);
    }

    public boolean acceptsAuxiliaryFluidName(int nodeIndex, String fluidName) {
        if (!fluidAuxWhitelist.isEmpty()) {
            if (fluidName == null || !fluidAuxWhitelist.contains(fluidName)) return false;
        }
        return nodeIndex >= 0 && nodeIndex < nodes.size()
            && nodes.get(nodeIndex)
                .acceptsAuxiliaryFluidName(fluidName);
    }

    public boolean acceptsAuxiliary(int nodeIndex, ItemStack item) {
        if (!itemAuxWhitelist.isEmpty()) {
            if (item == null) return false;
            GameRegistry.UniqueIdentifier uid = GameRegistry.findUniqueIdentifierFor(item.getItem());
            if (uid == null || !itemAuxWhitelist.contains(uid + "@" + item.getItemDamage())) return false;
        }
        return nodeIndex >= 0 && nodeIndex < nodes.size()
            && nodes.get(nodeIndex)
                .acceptsAuxiliary(item);
    }

    public boolean acceptsAuxiliary(int nodeIndex, FluidStack fluid) {
        if (!fluidAuxWhitelist.isEmpty()) {
            if (fluid == null || fluid.getFluid() == null
                || !fluidAuxWhitelist.contains(
                    fluid.getFluid()
                        .getName())) {
                return false;
            }
        }
        return nodeIndex >= 0 && nodeIndex < nodes.size()
            && nodes.get(nodeIndex)
                .acceptsAuxiliary(fluid);
    }

    /**
     * Runs Kahn's algorithm over cross-chain explicit HANDOFF edges ({@code next == HANDOFF && handoffGraphId > 0}).
     * Produces a deterministic topological execution order tie-broken by (priority desc, id asc, index asc).
     */
    public static DagValidationResult validateAcyclic(List<CenterGraph> graphs) {
        if (graphs == null || graphs.isEmpty()) return DagValidationResult.ok(new int[0]);
        int n = graphs.size();
        Map<Long, Integer> idToIndex = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) {
            CenterGraph g = graphs.get(i);
            if (g.id > 0) idToIndex.putIfAbsent(g.id, i);
        }

        List<List<Integer>> adj = new ArrayList<>(n);
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
        int[] inDegree = new int[n];

        for (int i = 0; i < n; i++) {
            CenterGraph g = graphs.get(i);
            Set<Integer> seenTargets = null;
            for (int k = 0; k < g.nodes.size(); k++) {
                Node node = g.nodes.get(k);
                if (!node.isExplicitHandoff()) continue;
                Integer targetIdx = idToIndex.get((long) node.handoffGraphId);
                if (targetIdx == null) continue;
                if (targetIdx == i) {
                    return DagValidationResult
                        .cyclic("Cyclic self-handoff detected on chain id=" + g.id, new long[] { g.id });
                }
                if (seenTargets == null) seenTargets = new HashSet<>();
                if (seenTargets.add(targetIdx)) {
                    adj.get(i)
                        .add(targetIdx);
                    inDegree[targetIdx]++;
                }
            }
        }

        Comparator<Integer> tieBreaker = (a, b) -> {
            CenterGraph ga = graphs.get(a);
            CenterGraph gb = graphs.get(b);
            int cmp = Integer.compare(gb.priority, ga.priority);
            if (cmp != 0) return cmp;
            cmp = Long.compare(ga.id, gb.id);
            if (cmp != 0) return cmp;
            return Integer.compare(a, b);
        };

        PriorityQueue<Integer> ready = new PriorityQueue<>(n, tieBreaker);
        for (int i = 0; i < n; i++) {
            if (inDegree[i] == 0) ready.add(i);
        }

        int[] topo = new int[n];
        int emitted = 0;
        while (!ready.isEmpty()) {
            int u = ready.poll();
            topo[emitted++] = u;
            List<Integer> neighbors = adj.get(u);
            for (int j = 0; j < neighbors.size(); j++) {
                int v = neighbors.get(j);
                if (--inDegree[v] == 0) ready.add(v);
            }
        }

        if (emitted < n) {
            long[] cycleIds = new long[n - emitted];
            int pos = 0;
            for (int i = 0; i < n; i++) {
                if (inDegree[i] > 0) cycleIds[pos++] = graphs.get(i).id;
            }
            Arrays.sort(cycleIds);
            return DagValidationResult
                .cyclic("Cyclic cross-chain handoff detected involving chains " + Arrays.toString(cycleIds), cycleIds);
        }
        return DagValidationResult.ok(topo);
    }

    /** Validates acyclicity and compiles an immutable {@link CompiledGraphSet} snapshot. */
    public static CompiledGraphSet compileSet(List<CenterGraph> graphs, int[][] bayGradeCounts) {
        List<CenterGraph> safeGraphs = graphs == null ? Collections.emptyList() : graphs;
        DagValidationResult validation = validateAcyclic(safeGraphs);
        if (!validation.valid) {
            throw new IllegalArgumentException(validation.errorMessage);
        }
        return new CompiledGraphSet(safeGraphs, validation.topoOrder, bayGradeCounts);
    }

    /** Transition-only rebuild: returns {@code current} unchanged if graphs and bay counts are structurally equal. */
    public static CompiledGraphSet rebuildIfChanged(CompiledGraphSet current, List<CenterGraph> graphs,
        int[][] bayGradeCounts) {
        List<CenterGraph> safeGraphs = graphs == null ? Collections.emptyList() : graphs;
        if (current != null && current.matchesInputs(safeGraphs, bayGradeCounts)) {
            return current;
        }
        return compileSet(safeGraphs, bayGradeCounts);
    }

    /** Resolves a clicked ore term against registered ore forms in bounded client-side slices. */
    public static final class PreviewInputs {

        private static final String[] FORMS = { "ore", "variantOre", "crushed", "crushedPurified", "crushedCentrifuged",
            "dustImpure", "dustPure" };
        private final EntryMatcher rule;
        private final String[] names;
        private final Set<GTUtility.ItemId> listed = new HashSet<>();
        private int next;

        public PreviewInputs(String expression) {
            rule = new EntryMatcher(expression);
            names = Arrays.stream(OreDictionary.getOreNames())
                .filter(name -> name.startsWith("rawOre") && name.length() > 6 && Character.isUpperCase(name.charAt(6)))
                .sorted()
                .toArray(String[]::new);
        }

        public boolean advance(List<ItemStack> matches) {
            long end = System.nanoTime() + 1_500_000L;
            while (next < names.length && System.nanoTime() < end) {
                String name = names[next++];
                ItemStack mineral = oreStack(name);
                if (mineral == null) continue;
                if (matchesMineralForm(rule, mineral, name.substring(6), FORMS)
                    && listed.add(GTUtility.ItemId.createNoCopy(mineral))) {
                    matches.add(mineral);
                }
            }
            return next == names.length;
        }
    }

    private static boolean matchesMineralForm(EntryMatcher rule, ItemStack mineral, String material, String[] forms) {
        if (rule.matchesItemStack(mineral, tags(mineral))) return true;
        for (String form : forms) {
            String alias = form + material;
            if (!OreDictionary.doesOreNameExist(alias)) continue;
            for (ItemStack feed : OreDictionary.getOres(alias, false)) {
                if (feed != null && rule.matchesItemStack(feed, tags(feed))) return true;
            }
        }
        return false;
    }

    private static ItemStack oreStack(String name) {
        for (ItemStack stack : OreDictionary.getOres(name, false)) if (stack != null) return stack;
        return null;
    }

    public static String[] tags(ItemStack stack) {
        int[] ids = OreDictionary.getOreIDs(stack);
        String[] names = new String[ids.length];
        for (int i = 0; i < ids.length; i++) names[i] = OreDictionary.getOreName(ids[i]);
        return names;
    }

    public NBTTagCompound save() {
        return CenterGraphSchema.saveGraph(this);
    }

    public static CenterGraph load(NBTTagCompound tag) {
        return CenterGraphSchema.loadGraph(tag);
    }

    private static List<String> immutableRules(List<String> source) {
        if (source.size() > MAX_RULES || source.stream()
            .mapToInt(String::length)
            .sum() > 16384) {
            throw new IllegalArgumentException("Ore-rule budget exceeded");
        }
        return Collections.unmodifiableList(new ArrayList<>(source));
    }

    private static List<EntryMatcher> compile(List<String> rules) {
        List<EntryMatcher> result = new ArrayList<>(rules.size());
        for (int i = 0; i < rules.size(); i++) result.add(new EntryMatcher(rules.get(i)));
        return result;
    }

    private static List<String> validateItemAuxList(List<String> source) {
        if (source == null || source.isEmpty()) return Collections.emptyList();
        if (source.size() > MAX_AUXILIARY)
            throw new IllegalArgumentException("Item auxiliary whitelist exceeds budget");
        List<String> copy = new ArrayList<>(source.size());
        for (int i = 0; i < source.size(); i++) {
            String key = source.get(i);
            if (key == null || key.isEmpty()
                || key.length() > 190
                || !ITEM_KEY_PATTERN.matcher(key)
                    .matches()) {
                throw new IllegalArgumentException("Invalid item auxiliary key: " + key);
            }
            copy.add(key);
        }
        return Collections.unmodifiableList(copy);
    }

    private static List<String> validateFluidAuxList(List<String> source) {
        if (source == null || source.isEmpty()) return Collections.emptyList();
        if (source.size() > MAX_AUXILIARY)
            throw new IllegalArgumentException("Fluid auxiliary whitelist exceeds budget");
        List<String> copy = new ArrayList<>(source.size());
        for (int i = 0; i < source.size(); i++) {
            String key = source.get(i);
            if (key == null || key.isEmpty()
                || key.length() > 190
                || !FLUID_NAME_PATTERN.matcher(key)
                    .matches()) {
                throw new IllegalArgumentException("Invalid fluid auxiliary name: " + key);
            }
            copy.add(key);
        }
        return Collections.unmodifiableList(copy);
    }

    private static boolean matchesItemKeyRules(List<EntryMatcher> matchers, String itemKey, String[] tags) {
        for (int i = 0; i < matchers.size(); i++) {
            if (matchers.get(i)
                .matchesItemKey(itemKey, tags)) return true;
        }
        return false;
    }

    private static boolean matchesItemStackRules(List<EntryMatcher> matchers, ItemStack stack, String[] tags) {
        for (int i = 0; i < matchers.size(); i++) {
            if (matchers.get(i)
                .matchesItemStack(stack, tags)) return true;
        }
        return false;
    }

    private static boolean matchesFluidNameRules(List<EntryMatcher> matchers, String fluidName) {
        for (int i = 0; i < matchers.size(); i++) {
            if (matchers.get(i)
                .matchesFluidName(fluidName)) return true;
        }
        return false;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CenterGraph other)) return false;
        return priority == other.priority && enabled == other.enabled
            && id == other.id
            && name.equals(other.name)
            && rules.equals(other.rules)
            && nodes.equals(other.nodes)
            && entryRoutes.equals(other.entryRoutes)
            && excludedRules.equals(other.excludedRules)
            && itemAuxWhitelist.equals(other.itemAuxWhitelist)
            && fluidAuxWhitelist.equals(other.fluidAuxWhitelist)
            && Objects.equals(inputPosition, other.inputPosition)
            && Objects.equals(outputPosition, other.outputPosition);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
            id,
            name,
            priority,
            enabled,
            rules,
            nodes,
            entryRoutes,
            excludedRules,
            itemAuxWhitelist,
            fluidAuxWhitelist,
            inputPosition,
            outputPosition);
    }
}
