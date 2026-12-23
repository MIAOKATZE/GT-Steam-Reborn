package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.machine.base.BoosterType;

import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipeConstants;
import gregtech.api.util.GTUtility.FluidId;
import gregtech.api.util.GTUtility.ItemId;

public final class CenterPlanner {

    private static final int BASE_WORK = 4096, MAX_LOTS = 4096;
    static final int MAX_CANDIDATES = 32;
    static final int MAX_OUTPUTS = 2048, MAX_ROOTS = 4_000_000, MAX_BATCH_ROOTS = 100_000_000;
    private static final int MAX_BATCH_WORK = Integer.MAX_VALUE - 1;
    private static final double BATCH_TICKS = 200;
    // Stable tower IDs: bronze, steel, titanium, tungsten steel, aluminium, stainless steel.
    private static final int[] STEAM = { 4000, 24000, 112000, 384000, 42000, 72000 },
        WIDTH = { 24, 48, 72, 136, 56, 60 }, BASE_PARALLEL = { 240, 960, 2160, 5440, 1120, 1440 },
        CONTROL_EU = { 0, 32, 128, 512, 48, 64 };
    static final int[] HEAT = { 0, 0, 2700, 4500, 0, 0 };
    private static final double[] MACHINE_SPEED = { 1, 2.5, 5.5, 11, 3, 3.75 };
    private static final int[] LOGISTICS_PARALLEL = { 240, 1440, 11520 };
    private static final CenterModule[] MODULES = CenterModule.values();
    private static volatile long startupWarmupNanos = -1;
    private static final Pattern RAW = Pattern.compile("(?:ore|rawOre|variantOre)[A-Z0-9].*");
    private static final Pattern FEED = Pattern
        .compile("(?:ore|rawOre|variantOre|crushed|dustImpure|dustPure)[A-Z0-9].*");

    public static final class Batch {

        public final List<ItemStack> consumed, outputs;
        public final List<ItemStack> bonuses;
        public final List<FluidStack> consumedFluids, outputFluids;
        public final int effectiveTicks, powerParallel;
        public final int ticks, parallel, capacity, roots, chargedRounds, batchModifier;
        public final boolean batched;
        public final double weightedTicks;
        public final List<ChainTime> chains;
        final NBTTagList chainTimes;
        final int[] boostFluids;
        final int usedModules;
        final int distinctOutputs;
        final long requiredItemSlots;
        public final long maxRequiredEut;
        public final long steam, energy, processingSteam, maintenanceSteam, processingEnergy, maintenanceEnergy;

        private Batch(Session plan, int ticks, long processingSteam, long maintenanceSteam, long processingEnergy,
            long maintenanceEnergy) {
            this.consumed = new ArrayList<>(plan.consumed.size());
            this.outputs = new ArrayList<>(plan.outputs.size());
            this.bonuses = new ArrayList<>(plan.bonuses.size());
            this.distinctOutputs = plan.outputs.size();
            this.requiredItemSlots = plan.requiredItemSlots;
            this.maxRequiredEut = plan.maxRequiredEut;
            this.boostFluids = new int[BOOSTS.length];
            this.chargedRounds = plan.chargedRounds();
            if (!plan.ignoreFluids) for (int i = 0; i < boostFluids.length; i++)
                boostFluids[i] = Math.multiplyExact(chargedRounds, plan.boostPrice[i]);
            int used = 0;
            for (CenterModule module : MODULES)
                if (module.kind == 1 && plan.weight[module.ordinal()] == 1) used |= 1 << module.ordinal();
            for (int i = 0; i < BOOSTS.length; i++)
                if (plan.gain[i] > 0) used |= 1 << (CenterModule.SPEED.ordinal() + i);
            this.usedModules = used;
            this.consumedFluids = plan.consumedFluids;
            this.outputFluids = new ArrayList<>(plan.outputFluidChunks);
            this.ticks = ticks;
            this.roots = plan.rootPaid;
            this.parallel = plan.parallelLimit();
            this.powerParallel = plan.powerParallel();
            this.effectiveTicks = CenterPhase2Logic.steamDuration(ticks, plan.steamSpeedTenths);
            this.capacity = plan.capacity;
            this.batched = plan.batched;
            this.batchModifier = plan.batchRounds;
            this.weightedTicks = plan.weightedTicks / plan.rootPaid / plan.finishedSpeed;
            this.chains = new ArrayList<>(plan.origins.size());
            this.chainTimes = new NBTTagList();
            this.processingSteam = processingSteam;
            this.maintenanceSteam = maintenanceSteam;
            this.processingEnergy = processingEnergy;
            this.maintenanceEnergy = maintenanceEnergy;
            this.steam = Math.addExact(processingSteam, maintenanceSteam);
            this.energy = Math.addExact(processingEnergy, maintenanceEnergy);
        }
    }

    public static final class ChainTime {

        public final long graphId;
        public final String name;
        public final int roots;
        public final double ticks;

        private ChainTime(Origin origin, double speed) {
            graphId = origin.graphId;
            name = origin.name;
            roots = origin.roots;
            ticks = origin.path / speed;
        }
    }

    /** Provenance only: carried through the existing lots, never a second recipe traversal. */
    private static final class Origin {

        final long graphId;
        final String name;
        int roots;
        double path;
        boolean rejected;

        Origin(long graphId, ItemStack sample) {
            this.graphId = graphId;
            this.name = sample.getDisplayName();
        }

        Origin(long graphId, FluidStack sample) {
            this.graphId = graphId;
            this.name = sample.getLocalizedName();
        }
    }

    private static final class LotKey {

        final ItemId item;
        final Origin origin;

        LotKey(ItemStack stack, Origin origin) {
            this.item = itemKey(stack);
            this.origin = origin;
        }

        @Override
        public int hashCode() {
            return 31 * item.hashCode() + System.identityHashCode(origin);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof LotKey)) return false;
            LotKey key = (LotKey) other;
            return origin == key.origin && item.equals(key.item);
        }
    }

    private static final class Lot {

        final ItemStack stack;
        final boolean incoming, primary, seekingEntry;
        final Origin origin;
        long quantity;
        GTRecipe recipe;
        double path;

        Lot(ItemStack stack, long quantity, boolean incoming, boolean primary, boolean seekingEntry, Origin origin,
            double path) {
            this.stack = stack;
            this.quantity = quantity;
            this.incoming = incoming;
            this.primary = primary;
            this.seekingEntry = seekingEntry;
            this.origin = origin;
            this.path = path;
        }
    }

    private static final class FluidLot {

        final FluidStack stack;
        final boolean incoming;
        final Origin origin;
        long quantity;
        double path;

        FluidLot(FluidStack stack, long quantity, boolean incoming, Origin origin, double path) {
            this.stack = stack;
            this.quantity = quantity;
            this.incoming = incoming;
            this.origin = origin;
            this.path = path;
        }
    }

    private static final class FluidLotQueue {

        final List<FluidLot> lots = new ArrayList<>();
        int cursor;

        void add(FluidStack fluid, long quantity, boolean incoming, Origin origin, double path) {
            if (fluid == null || quantity <= 0) return;
            for (int i = cursor; i < lots.size(); i++) {
                FluidLot prior = lots.get(i);
                if (prior.incoming == incoming && prior.origin == origin && prior.stack.isFluidEqual(fluid)) {
                    prior.quantity = Math.addExact(prior.quantity, quantity);
                    prior.path = Math.max(prior.path, path);
                    return;
                }
            }
            FluidStack copy = fluid.copy();
            copy.amount = 1;
            lots.add(new FluidLot(copy, quantity, incoming, origin, path));
        }

        FluidLot next() {
            return lots.get(cursor++);
        }

        void repeat() {
            cursor--;
        }
    }

    private static final class WorkGraph {

        final CenterGraph graph;
        final List<LotQueue> input;
        final List<FluidLotQueue> fluidInput;

        WorkGraph(CenterGraph graph) {
            this.graph = graph;
            input = new ArrayList<>(graph.nodes.size());
            fluidInput = new ArrayList<>(graph.nodes.size());
            for (int i = 0; i < graph.nodes.size(); i++) {
                input.add(new LotQueue());
                fluidInput.add(new FluidLotQueue());
            }
        }
    }

    private static final class LotQueue {

        final List<Lot> lots = new ArrayList<>();
        int cursor;
        private final Map<LotKey, Lot> incoming = new HashMap<>(), main = new HashMap<>(), side = new HashMap<>();

        void add(ItemStack item, boolean feed, boolean primary, boolean seekingEntry, Origin origin, double path) {
            add(item, item.stackSize, feed, primary, seekingEntry, origin, path);
        }

        void add(ItemStack item, long quantity, boolean feed, boolean primary, boolean seekingEntry, Origin origin,
            double path) {
            Map<LotKey, Lot> index = feed ? incoming : primary ? main : side;
            LotKey key = new LotKey(item, origin);
            Lot prior = index.get(key);
            if (prior == null) {
                Lot lot = new Lot(item, quantity, feed, primary, seekingEntry, origin, path);
                lots.add(lot);
                index.put(key, lot);
            } else {
                prior.quantity = Math.addExact(prior.quantity, quantity);
                prior.path = Math.max(prior.path, path);
            }
        }

        Lot next() {
            Lot lot = lots.get(cursor++);
            (lot.incoming ? incoming : lot.primary ? main : side).remove(new LotKey(lot.stack, lot.origin));
            return lot;
        }

        void repeat() {
            cursor--;
        }
    }

    private static final class ItemQuantity {

        final ItemStack stack;
        long quantity;

        ItemQuantity(ItemStack stack) {
            this.stack = stack.copy();
            this.stack.stackSize = 1;
        }
    }

    private static final class FluidQuantity {

        final FluidStack stack;
        long quantity;

        FluidQuantity(FluidStack stack) {
            this.stack = stack.copy();
            this.stack.amount = 1;
        }
    }

    private static final class FeedRoute {

        final LotQueue queue;
        final boolean raw, intermediate;
        final long graphId;

        FeedRoute(LotQueue queue, boolean raw, boolean intermediate, long graphId) {
            this.queue = queue;
            this.raw = raw;
            this.intermediate = intermediate;
            this.graphId = graphId;
        }
    }

    /** Controller-owned decisions only; neither a session's queues nor inventory escape into this cache. */
    static final class RouteCache {

        private static final int LIMIT = 512;
        private final Map<RouteKey, RouteDecision> decisions = new LinkedHashMap<>();
        private CenterGraph[] graphs;
        private int[] grades;
        private long revision;
        private int tier, sectors;
        private long hits, misses, evictions;

        void clear() {
            decisions.clear();
            graphs = null;
            grades = null;
        }

        private void bind(List<WorkGraph> effective, int[] best, int tier, int sectors, long revision) {
            boolean same = graphs != null && graphs.length == effective.size()
                && this.revision == revision
                && this.tier == tier
                && this.sectors == sectors
                && Arrays.equals(grades, best);
            for (int i = 0; same && i < graphs.length; i++) same = graphs[i] == effective.get(i).graph;
            if (same) return;
            clear();
            graphs = new CenterGraph[effective.size()];
            for (int i = 0; i < graphs.length; i++) graphs[i] = effective.get(i).graph;
            grades = best.clone();
            this.tier = tier;
            this.sectors = sectors;
            this.revision = revision;
        }

        private RouteDecision get(RouteKey key) {
            RouteDecision result = decisions.get(key);
            if (result == null) misses++;
            else hits++;
            return result;
        }

        private void put(RouteKey key, RouteDecision route) {
            if (decisions.size() == LIMIT && !decisions.containsKey(key)) {
                decisions.remove(
                    decisions.keySet()
                        .iterator()
                        .next());
                evictions++;
            }
            decisions.put(key, route);
        }

        long hits() {
            return hits;
        }

        long misses() {
            return misses;
        }

        long evictions() {
            return evictions;
        }

        int size() {
            return decisions.size();
        }
    }

    private static final class RouteKey {

        final ItemId item;
        final String[] tags;

        RouteKey(ItemStack stack, String[] tags) {
            // ItemId.createNoCopy is safe here only with our private NBT snapshot.
            item = itemKey(stack.copy());
            this.tags = tags.clone();
        }

        @Override
        public int hashCode() {
            return 31 * item.hashCode() + Arrays.hashCode(tags);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof RouteKey)) return false;
            RouteKey key = (RouteKey) other;
            return item.equals(key.item) && Arrays.equals(tags, key.tags);
        }
    }

    private static final class RouteDecision {

        final long graphId;
        final int entry;
        final boolean raw, intermediate;

        RouteDecision(long graphId, int entry, boolean raw, boolean intermediate) {
            this.graphId = graphId;
            this.entry = entry;
            this.raw = raw;
            this.intermediate = intermediate;
        }
    }

    /** One cold graph/entry comparison per existing advance work unit. */
    private static final class PendingRoute {

        final RouteKey key;
        final boolean raw, feed;
        int graphCursor, entryCursor;
        WorkGraph selected, fallback;

        PendingRoute(ItemStack stack) {
            key = new RouteKey(stack, CenterGraph.tags(stack));
            raw = anyTag(key.tags, RAW);
            feed = anyTag(key.tags, FEED);
        }
    }

    /** References stay current as this session consumes them; no quantity or reservation is cached. */
    static final class NodeStocks {

        final List<ItemStack> items = new ArrayList<>();
        final List<FluidStack> fluids = new ArrayList<>();
        final List<FluidStack> matchedFluids = new ArrayList<>();
        final Iterator<ItemStack> auxiliary;
        final ItemStack circuit;
        FluidStack[] workingFluids = new FluidStack[0], plainCopies = new FluidStack[0],
            plainSources = new FluidStack[0];
        boolean reuseFluidInputs = true;
        int fluidCursor;
        boolean ready;

        NodeStocks(CenterGraph.Node node, Map<ItemId, ItemStack> auxiliary) {
            this.auxiliary = auxiliary.values()
                .iterator();
            circuit = node.circuit == 0 ? null : ItemList.Circuit_Integrated.getWithDamage(0, node.circuit);
        }

        FluidStack[] fluidInputs(boolean ordinaryLookup) {
            matchedFluids.clear();
            for (FluidStack stock : fluids) if (stock.amount > 0) matchedFluids.add(stock);
            int count = matchedFluids.size();
            if (!ordinaryLookup || !reuseFluidInputs) {
                FluidStack[] detached = new FluidStack[count];
                for (int i = 0; i < count; i++) detached[i] = matchedFluids.get(i)
                    .copy();
                return detached;
            }
            if (workingFluids.length != count) {
                workingFluids = new FluidStack[count];
                plainCopies = new FluidStack[count];
                plainSources = new FluidStack[count];
            }
            for (int i = 0; i < count; i++) {
                FluidStack stock = matchedFluids.get(i);
                if (stock.tag != null) {
                    workingFluids[i] = stock.copy();
                    continue;
                }
                // Native checks borrow the working inputs synchronously. Consumption may lower their amounts.
                // Restore the view from our stock and keep the reusable objects separate from its array slots.
                FluidStack copy = plainCopies[i];
                if (plainSources[i] != stock) {
                    plainSources[i] = stock;
                    plainCopies[i] = copy = stock.copy();
                }
                copy.amount = stock.amount;
                copy.tag = null;
                workingFluids[i] = copy;
            }
            return workingFluids;
        }

        void detachFluidInputs() {
            reuseFluidInputs = false;
            workingFluids = plainCopies = plainSources = null;
        }
    }

    /** Startup-only warm-up using one registered ore, private inventory copies and the ordinary native query path. */
    public static long warmUpRegisteredQueries() {
        startupWarmupNanos = -1;
        long start = System.nanoTime();
        ItemStack copper = GTOreDictUnificator.get(OrePrefixes.ore, Materials.Copper, 1);
        if (copper == null || copper.getItem() == null) {
            throw new IllegalStateException("Center warm-up requires registered copper ore");
        }
        FluidStack water = Materials.Water.getFluid(1_000_000);
        if (water == null || water.getFluid() == null) {
            throw new IllegalStateException("Center warm-up requires registered water");
        }
        CenterGraph graph = CenterPresets.get("ore-mpmc")
            .graph("Startup warm-up");
        int[][] counts = new int[MODULES.length][3];
        for (CenterModule module : MODULES)
            if (module.kind == 1 || module == CenterModule.LOGISTICS) counts[module.ordinal()][2] = 1;
        Session session = new Session(
            Collections.singletonList(graph),
            new ItemStack[] { copper },
            new FluidStack[] { water },
            counts,
            3,
            6,
            Integer.MAX_VALUE,
            Long.MAX_VALUE,
            4500,
            0,
            false,
            false,
            1,
            1,
            new RouteCache(),
            0);
        for (int slice = 0; slice < 64; slice++) {
            if (!session.advanceUntil(64, Long.MAX_VALUE)) continue;
            if (session.batch() == null || session.nativeRecipeQueries() == 0) {
                throw new IllegalStateException("Center warm-up did not resolve the registered copper recipe");
            }
            MTEMineralIntegrationCenter.warmUpLocalTypes(copper);
            CenterBatchOutput.warmUp(copper);
            startupWarmupNanos = System.nanoTime() - start;
            return startupWarmupNanos;
        }
        throw new IllegalStateException("Center warm-up exceeded its bounded preparation allowance");
    }

    public static long startupWarmupNanos() {
        return startupWarmupNanos;
    }

    public static Batch plan(List<CenterGraph> graphs, ItemStack[] items, FluidStack[] fluids, int[] grades, int tier,
        int sectors, long voltage, long availableEUt, int heat, long seed) {
        Session planner = start(graphs, items, fluids, grades, tier, sectors, voltage, availableEUt, heat, seed);
        while (!planner.advance(32, Long.MAX_VALUE)) {
            // Offline/test entry point. The controller resumes one bounded slice per server tick.
        }
        return planner.batch();
    }

    public static Session start(List<CenterGraph> graphs, ItemStack[] items, FluidStack[] fluids, int[] grades,
        int tier, int sectors, long voltage, long availableEUt, int heat, long seed) {
        int[][] counts = new int[MODULES.length][3];
        for (int i = 0; i < grades.length && i < counts.length; i++) {
            int grade = grades[i];
            if (grade >= 1 && grade <= 3) counts[i][grade - 1] = 1;
        }
        return new Session(graphs, items, fluids, counts, tier, sectors, voltage, availableEUt, heat, seed);
    }

    static final class Boost {

        final BoosterType type;
        final double[] gain, steam, eu;
        final int[] price;
        final double cap;

        Boost(BoosterType type, double[] gain, int[] price, double[] steam, double[] eu, double cap) {
            this.type = type;
            this.gain = gain;
            this.price = price;
            this.steam = steam;
            this.eu = eu;
            this.cap = cap;
        }
    }

    private static final Boost[] BOOSTS = {
        new Boost(
            BoosterType.SPEED,
            new double[] { 5, 10, 20 },
            new int[] { 4, 14, 45 },
            new double[] { .05, .12, .24 },
            new double[] { .03, .07, .14 },
            50),
        new Boost(
            BoosterType.PARALLEL,
            new double[] { 4, 8, 16 },
            new int[] { 4, 12, 36 },
            new double[] { .04, .10, .20 },
            new double[] { .02, .06, .12 },
            48),
        new Boost(
            BoosterType.PRIMARY_OUTPUT,
            new double[] { .5, 1, 2 },
            new int[] { 8, 24, 75 },
            new double[] { .08, .16, .30 },
            new double[] { .04, .09, .18 },
            8),
        new Boost(
            BoosterType.SECONDARY_OUTPUT,
            new double[] { 1, 2.5, 5 },
            new int[] { 3, 10, 30 },
            new double[] { .05, .12, .22 },
            new double[] { .03, .07, .14 },
            20) };

    static Fluid boostFluid(int index) {
        return BoosterType.resolveBoosterFluid(BOOSTS[index].type);
    }

    public static final class Session {

        private final List<WorkGraph> graphs = new ArrayList<>();
        private final Map<ItemId, ItemStack> consumed = new LinkedHashMap<>();
        private final Map<ItemId, ItemQuantity> outputs = new LinkedHashMap<>(), bonuses = new LinkedHashMap<>();
        private final List<FluidStack> consumedFluids = new ArrayList<>();
        private final Map<FluidId, FluidQuantity> outputFluids = new LinkedHashMap<>();
        private final Map<ItemId, ItemStack> auxiliary = new LinkedHashMap<>();
        private final Map<ItemId, FeedRoute> feedRoutes = new HashMap<>();
        private final Map<Long, WorkGraph> routeGraphs = new HashMap<>();
        private final Map<CenterGraph.Node, NodeStocks> nodeStocks = new IdentityHashMap<>();
        private final CenterRecipeMemo recipeMemo = new CenterRecipeMemo();
        private RouteCache routeCache;
        private final ChainCompiler<ItemId, FluidId, GTRecipe> chainCompiler;
        private final long planEpoch;
        private final List<CenterGraph> configured;
        private final FluidStack[] fluidSnapshot;
        private final long routingRevision;
        private final Map<ItemId, Origin> origins = new LinkedHashMap<>();
        private final Map<FluidId, Origin> fluidOrigins = new LinkedHashMap<>();
        private final List<FluidStack> available = new ArrayList<>();
        private final List<ItemStack> inputs = new ArrayList<>();
        private final List<ItemStack> deferredInputs = new ArrayList<>();
        private final int[][] counts;
        private final int[][] acceptedCounts = new int[MODULES.length][CenterModule.GRADES];
        private final int[] best = new int[MODULES.length];
        private final double[] weight = new double[MODULES.length], gain = new double[4];
        private final int[] boostPrice = new int[4];
        private final int tier, sectors, heat, rootLimit, batchRounds, steamSpeedTenths;
        private final long voltage, maxEUt;
        private final boolean ignoreFluids, ignoreEnergy;
        private final Random random;
        private CenterGraph.CompiledGraphSet compiledSet;
        private boolean dagValid = true;
        private List<CenterGraph> orderedConfigured;
        private int graphIndex, nodeIndex, inputIndex, deferredIndex, workLimit, admissionLimit, parallel;
        private int capacity, capacityRetry, paidFluidRoots, rootUnit = 1, powerLimit = Integer.MAX_VALUE;
        private long requiredPower;
        private boolean batched;
        private boolean queueMode;
        private int executions, rootPaid, proposedRoots, proposedFluidRoots;
        private boolean fluidInputsRouted;
        private int outputItemChunks, outputFluidChunks, bonusChunks;
        private long requiredItemSlots;
        private long maxRequiredEut;
        private boolean blockedByEnergyHatchTier, blockedByEnergy, blockedByMissingModule, blockedByChainTarget,
            blockedByMissingFluid, blockedByHeat, noMatchingGraph, queueWaiting;
        private long requiredEnergyTierEut;
        private int requiredHeat;
        private String missingModuleName = "";
        private String missingFluidName = "";
        private long sessionCompiledHits, sessionInterpreterFallbacks;
        private boolean fastPathChecked;
        private boolean recordingChain, recordingSafe;
        private CompiledChainPlan.PlanCacheKey<ItemId> recordingKey;
        private int recordingGraphIndex = -1;
        private long recordingRootUnit;
        private int recordingEntryTimes;
        private final List<ChainCompiler.StepInput<ItemId, FluidId, GTRecipe>> recordingStepInputs = new ArrayList<>();
        private int routeChecks, stockViewEntries;
        private double weightedTicks, workSteam, recipeEU, steamMultiplier = 1, euMultiplier = 1;
        private boolean finished, failed, workLimitReached, boostConfigured;
        private Batch result;
        private PendingRoute pendingRoute;
        private int preparePhase, prepareCursor, finishPhase;
        private boolean prepared;
        private Batch finishing;
        private Iterator<ItemStack> finishItems;
        private Iterator<ItemQuantity> finishQuantities;
        private Iterator<FluidQuantity> finishFluids;
        private ItemQuantity finishItem;
        private FluidQuantity finishFluid;
        private long finishRemaining;
        private Iterator<Origin> finishOrigins;
        private double finishedSpeed;
        long billNanos, listNanos, chainNanos;
        CenterTickTiming.Yield lastYield = CenterTickTiming.Yield.NONE;

        Session(List<CenterGraph> configured, ItemStack[] items, FluidStack[] fluids, int[][] counts, int tier,
            int sectors, long voltage, long maxEUt, int heat, long seed) {
            this(configured, items, fluids, counts, tier, sectors, voltage, maxEUt, heat, seed, false, false);
        }

        Session(List<CenterGraph> configured, ItemStack[] items, FluidStack[] fluids, int[][] counts, int tier,
            int sectors, long voltage, long maxEUt, int heat, long seed, boolean ignoreFluids, boolean ignoreEnergy) {
            this(
                configured,
                items,
                fluids,
                counts,
                tier,
                sectors,
                voltage,
                maxEUt,
                heat,
                seed,
                ignoreFluids,
                ignoreEnergy,
                MAX_ROOTS,
                1);
        }

        Session(List<CenterGraph> configured, ItemStack[] items, FluidStack[] fluids, int[][] counts, int tier,
            int sectors, long voltage, long maxEUt, int heat, long seed, boolean ignoreFluids, boolean ignoreEnergy,
            int rootLimit, int batchRounds) {
            this(
                configured,
                items,
                fluids,
                counts,
                tier,
                sectors,
                voltage,
                maxEUt,
                heat,
                seed,
                ignoreFluids,
                ignoreEnergy,
                rootLimit,
                batchRounds,
                null,
                0);
        }

        Session(List<CenterGraph> configured, ItemStack[] items, FluidStack[] fluids, int[][] counts, int tier,
            int sectors, long voltage, long maxEUt, int heat, long seed, boolean ignoreFluids, boolean ignoreEnergy,
            int rootLimit, int batchRounds, RouteCache cache, long routingRevision) {
            this(
                configured,
                items,
                fluids,
                counts,
                tier,
                sectors,
                voltage,
                maxEUt,
                heat,
                seed,
                ignoreFluids,
                ignoreEnergy,
                rootLimit,
                batchRounds,
                cache,
                routingRevision,
                null);
        }

        Session(List<CenterGraph> configured, ItemStack[] items, FluidStack[] fluids, int[][] counts, int tier,
            int sectors, long voltage, long maxEUt, int heat, long seed, boolean ignoreFluids, boolean ignoreEnergy,
            int rootLimit, int batchRounds, RouteCache cache, long routingRevision,
            CenterGraph.CompiledGraphSet precompiled) {
            this(
                configured,
                items,
                fluids,
                counts,
                tier,
                sectors,
                voltage,
                maxEUt,
                heat,
                seed,
                ignoreFluids,
                ignoreEnergy,
                rootLimit,
                batchRounds,
                cache,
                routingRevision,
                precompiled,
                10);
        }

        Session(List<CenterGraph> configured, ItemStack[] items, FluidStack[] fluids, int[][] counts, int tier,
            int sectors, long voltage, long maxEUt, int heat, long seed, boolean ignoreFluids, boolean ignoreEnergy,
            int rootLimit, int batchRounds, RouteCache cache, long routingRevision,
            CenterGraph.CompiledGraphSet precompiled, int steamSpeedTenths) {
            this(
                configured,
                items,
                fluids,
                counts,
                tier,
                sectors,
                voltage,
                maxEUt,
                heat,
                seed,
                ignoreFluids,
                ignoreEnergy,
                rootLimit,
                batchRounds,
                cache,
                routingRevision,
                precompiled,
                steamSpeedTenths,
                null,
                0L);
        }

        Session(List<CenterGraph> configured, ItemStack[] items, FluidStack[] fluids, int[][] counts, int tier,
            int sectors, long voltage, long maxEUt, int heat, long seed, boolean ignoreFluids, boolean ignoreEnergy,
            int rootLimit, int batchRounds, RouteCache cache, long routingRevision,
            CenterGraph.CompiledGraphSet precompiled, int steamSpeedTenths,
            ChainCompiler<ItemId, FluidId, GTRecipe> chainCompiler, long planEpoch) {
            if (tier < 0 || tier >= BASE_PARALLEL.length
                || sectors < 1
                || sectors > 6
                || configured.size() > CenterGraph.MAX_GRAPHS) {
                throw new IllegalArgumentException("Invalid center configuration");
            }
            this.tier = tier;
            this.sectors = sectors;
            this.voltage = voltage;
            this.maxEUt = maxEUt;
            this.heat = heat;
            this.rootLimit = Math.max(1, Math.min(MAX_BATCH_ROOTS, rootLimit));
            this.batchRounds = Math.max(1, Math.min(200, batchRounds));
            this.steamSpeedTenths = Math.max(10, steamSpeedTenths);
            this.ignoreFluids = ignoreFluids;
            this.ignoreEnergy = ignoreEnergy;
            this.random = new Random(seed);
            this.counts = new int[counts.length][];
            for (int i = 0; i < counts.length; i++) this.counts[i] = counts[i].clone();
            this.configured = new ArrayList<>(configured);
            this.routingRevision = routingRevision;
            this.compiledSet = precompiled;
            this.routeCache = cache;
            this.chainCompiler = chainCompiler;
            this.planEpoch = planEpoch;
            // Capture independent inventory values now; expensive derived preparation is sliced below.
            fluidSnapshot = new FluidStack[fluids.length];
            for (int i = 0; i < fluids.length; i++) if (fluids[i] != null) fluidSnapshot[i] = fluids[i].copy();
            for (ItemStack stack : items) if (stack != null && stack.stackSize > 0) inputs.add(stack.copy());
        }

        /** One existing module, fluid or graph per work unit, in topological execution order. */
        private void prepareSessionUnit() {
            if (preparePhase == 0) {
                CenterModule module = MODULES[prepareCursor];
                int id = module.ordinal();
                for (int g = 0; g < CenterModule.GRADES; g++) {
                    if (counts[id][g] > 0 && module.acceptsGrade(g + 1, tier)) {
                        best[id] = g + 1;
                        acceptedCounts[id][g] = counts[id][g];
                    }
                }
                if (best[id] > 0) weight[id] = .10;
                if (++prepareCursor == MODULES.length) {
                    prepareCursor = 0;
                    preparePhase++;
                }
                return;
            }
            if (preparePhase == 1) {
                if (prepareCursor < fluidSnapshot.length) {
                    FluidStack fluid = fluidSnapshot[prepareCursor++];
                    if (fluid != null && fluid.amount > 0) mergeFluid(available, fluid, fluid.amount);
                    return;
                }
                // Reuse precompiled CompiledGraphSet if it matches; otherwise compile once for this session.
                if (compiledSet == null || !compiledSet.matchesInputs(configured, acceptedCounts)) {
                    CenterGraph.DagValidationResult dag = CenterGraph.validateAcyclic(configured);
                    dagValid = dag.valid;
                    if (dag.valid) {
                        compiledSet = CenterGraph.compileSet(configured, acceptedCounts);
                    } else {
                        List<CenterGraph> fallbackOrder = new ArrayList<>(configured);
                        fallbackOrder.sort(
                            Comparator.comparingInt((CenterGraph g) -> g.priority)
                                .reversed());
                        orderedConfigured = fallbackOrder;
                        compiledSet = CenterGraph.compileSet(Collections.emptyList(), acceptedCounts);
                    }
                } else {
                    dagValid = true;
                }
                if (orderedConfigured == null) {
                    orderedConfigured = new ArrayList<>(compiledSet.topoCount());
                    for (int i = 0; i < compiledSet.topoCount(); i++) {
                        orderedConfigured.add(compiledSet.topoGraphAt(i));
                    }
                }
                prepareCursor = 0;
                preparePhase++;
                return;
            }
            if (prepareCursor < orderedConfigured.size()) {
                CenterGraph graph = orderedConfigured.get(prepareCursor++);
                if (!graph.enabled || !graph.runnable()) return;
                for (CenterGraph.Node node : graph.nodes) {
                    if (!node.process.installed(acceptedCounts)) {
                        blockedByMissingModule = true;
                        if (missingModuleName.isEmpty()) missingModuleName = node.process.module.key;
                        return;
                    }
                }
                WorkGraph work = new WorkGraph(graph);
                graphs.add(work);
                for (CenterGraph.Node node : graph.nodes) weight[node.process.module.ordinal()] = .20;
                // Duplicate IDs disable cross-batch routing just as in legacy fixtures.
                if (routeGraphs.put(graph.id, work) != null) routeCache = null;
                return;
            }
            if (routeCache != null) routeCache.bind(graphs, best, tier, sectors, routingRevision);
            prepared = true;
        }

        private void prepare(ItemStack stack, boolean reserveOthers) {
            FeedRoute route = feedRoutes.get(itemKey(stack));
            LotQueue queue = route.queue;
            if (queue != null && proposedRoots < admissionLimit) {
                Origin known = origins.get(itemKey(stack));
                if (known != null && known.rejected) return;
                int quantity = Math.min(stack.stackSize, admissionLimit - proposedRoots);
                if (reserveOthers) {
                    int slots = inputs.size() - inputIndex + 1;
                    quantity = Math.min(quantity, (admissionLimit - proposedRoots + slots - 1) / slots);
                    if (quantity < stack.stackSize) {
                        ItemStack deferred = stack.copy();
                        deferred.stackSize -= quantity;
                        deferredInputs.add(deferred);
                    }
                }
                stack.stackSize = quantity;
                Origin origin = origins.computeIfAbsent(itemKey(stack), key -> new Origin(route.graphId, stack));
                queue.add(stack, true, route.raw, route.intermediate, origin, 0);
                if (queue.lots.size() > MAX_LOTS) failed = workLimitReached = true;
                proposedRoots += quantity;
            } else if (queue == null && auxiliary.size() < MAX_LOTS) {
                merge(auxiliary, stack, stack.stackSize);
            }
        }

        private boolean prepareRoute(ItemStack stack) {
            ItemId item = itemKey(stack);
            if (feedRoutes.containsKey(item)) return true;
            if (pendingRoute == null) {
                pendingRoute = new PendingRoute(stack);
                RouteDecision cached = routeCache == null ? null : routeCache.get(pendingRoute.key);
                if (cached != null) {
                    bindRoute(item, stack, cached);
                    pendingRoute = null;
                    return true;
                }
            }
            PendingRoute pending = pendingRoute;
            if (pending.selected == null && pending.graphCursor < graphs.size()) {
                routeChecks++;
                WorkGraph graph = graphs.get(pending.graphCursor++);
                if (!graph.graph.fallback() && graph.graph.matches(stack, pending.key.tags)) pending.selected = graph;
                else if (pending.fallback == null && graph.graph.fallback()
                    && pending.feed
                    && graph.graph.permitsInputExclusions(stack, pending.key.tags)) pending.fallback = graph;
                return false;
            }
            if (pending.selected == null) pending.selected = pending.fallback;
            int entry = 0;
            if (pending.selected != null) {
                List<CenterGraph.EntryRoute> entries = pending.selected.graph.entryRoutes();
                if (pending.entryCursor < entries.size()) {
                    routeChecks++;
                    CenterGraph.EntryRoute candidate = entries.get(pending.entryCursor++);
                    if (!candidate.matches(stack, pending.key.tags)) return false;
                    entry = candidate.node;
                }
            }
            RouteDecision decision = new RouteDecision(
                pending.selected == null ? 0 : pending.selected.graph.id,
                pending.selected == null ? -1 : entry,
                pending.raw,
                !pending.raw && pending.feed);
            if (routeCache != null) routeCache.put(pending.key, decision);
            bindRoute(item, stack, decision);
            pendingRoute = null;
            return true;
        }

        private void bindRoute(ItemId item, ItemStack stack, RouteDecision decision) {
            WorkGraph graph = decision.entry < 0 ? null : routeGraphs.get(decision.graphId);
            // Duplicate-ID legacy sessions still use their own selected graph, never the cross-batch cache.
            if (routeCache == null && pendingRoute != null && decision.entry >= 0) graph = pendingRoute.selected;
            feedRoutes.put(
                item,
                new FeedRoute(
                    graph == null ? null : graph.input.get(decision.entry),
                    decision.raw,
                    decision.intermediate,
                    graph == null ? 0 : graph.graph.id));
        }

        /** Routes fluid-only 0-item entry chains from available fluid stocks. */
        private void prepareFluidRoutes() {
            if (fluidInputsRouted) return;
            fluidInputsRouted = true;
            if (available.isEmpty() || graphs.isEmpty()) return;
            for (int f = 0; f < available.size(); f++) {
                FluidStack fluid = available.get(f);
                if (fluid == null || fluid.amount <= 0) continue;
                for (int g = 0; g < graphs.size(); g++) {
                    WorkGraph work = graphs.get(g);
                    if (!work.graph.acceptsFluidOnly() || !work.graph.matchesFluid(fluid)) continue;
                    int entry = work.graph.entryForFluid(fluid);
                    if (entry < 0 || entry >= work.fluidInput.size()) continue;
                    FluidId fid = FluidId.createNoCopy(fluid.getFluid(), null, fluid.tag);
                    Origin origin = fluidOrigins.computeIfAbsent(fid, k -> new Origin(work.graph.id, fluid));
                    work.fluidInput.get(entry)
                        .add(fluid, fluid.amount, true, origin, 0);
                    proposedFluidRoots++;
                    break;
                }
            }
        }

        private boolean prepareStocks(WorkGraph work, int stepIndex, CenterGraph.Node node) {
            NodeStocks stocks = nodeStocks.computeIfAbsent(node, key -> new NodeStocks(key, auxiliary));
            if (stocks.ready) return true;
            if (stocks.auxiliary.hasNext()) {
                stockViewEntries++;
                ItemStack stack = stocks.auxiliary.next();
                if (work.graph.acceptsAuxiliary(stepIndex, stack)) stocks.items.add(stack);
                return false;
            }
            if (stocks.fluidCursor < available.size()) {
                stockViewEntries++;
                FluidStack fluid = available.get(stocks.fluidCursor++);
                if (work.graph.acceptsAuxiliary(stepIndex, fluid)) stocks.fluids.add(fluid);
                return false;
            }
            stocks.ready = true;
            return true;
        }

        private int configureBoosts() {
            // The native batch modifier bounds the time window, not the number of sub-tick recipe groups.
            // Dose affordability still limits every actual P-sized group admitted to this transaction.
            int affordableRounds = batchRounds > 1 ? rootLimit : 1;
            for (int i = 0; i < BOOSTS.length; i++) {
                Boost b = BOOSTS[i];
                int module = CenterModule.SPEED.ordinal() + i;
                if (best[module] == 0) continue;
                Fluid ingredient = boostFluid(i);
                if (ingredient == null) continue;
                for (int g = 0; g < best[module]; g++) {
                    int required = b.price[g];
                    for (int repeat = 0; repeat < counts[module][g]; repeat++) {
                        FluidStack fluid = new FluidStack(ingredient, required);
                        if (!ignoreFluids && !useFluid(available, fluid, required)) break;
                        if (!ignoreFluids) mergeFluid(consumedFluids, fluid, required);
                        boostPrice[i] += b.price[g];
                        gain[i] = Math.min(b.cap, gain[i] + b.gain[g]);
                        steamMultiplier += b.steam[g];
                        euMultiplier += b.eu[g];
                    }
                }
                if (!ignoreFluids && boostPrice[i] > 0 && affordableRounds > 1) {
                    FluidStack fluid = new FluidStack(ingredient, 1);
                    long remaining = 0;
                    for (FluidStack stock : available) if (stock.isFluidEqual(fluid)) remaining += stock.amount;
                    affordableRounds = (int) Math.min(affordableRounds, 1 + remaining / boostPrice[i]);
                }
            }
            return affordableRounds;
        }

        public Batch batch() {
            return result;
        }

        /** GUI stage only; native matching can still inspect quantities during routing. */
        boolean routingReady() {
            return prepared && inputIndex >= inputs.size();
        }

        void queueMode(boolean enabled) {
            queueMode = enabled;
        }

        int parallelLimit() {
            if (!boostConfigured) return 0;
            if (parallel == 0) parallel = (int) Math.ceil(processingWidth());
            return parallel;
        }

        int powerParallel() {
            return Math.min(parallelLimit(), powerLimit);
        }

        public long requiredPower() {
            return requiredPower;
        }

        int smallerRootLimit() {
            if (capacityRetry > 0) return capacityRetry;
            int offered = Math.max(rootPaid, proposedRoots);
            return workLimitReached && offered > 1 ? offered / 2 : 0;
        }

        int executions() {
            return executions;
        }

        int workLimit() {
            return workLimit;
        }

        long nativeRecipeQueries() {
            return recipeMemo.queries();
        }

        long reusedRecipeQueries() {
            return recipeMemo.hits();
        }

        long cachedCandidateChecks() {
            return recipeMemo.checks();
        }

        int routeChecks() {
            return routeChecks;
        }

        int stockViewEntries() {
            return stockViewEntries;
        }

        public boolean blockedByEnergyHatchTier() {
            return blockedByEnergyHatchTier;
        }

        public long requiredEnergyTierEut() {
            return requiredEnergyTierEut;
        }

        public long availableEnergyTierEut() {
            return Math.max(0L, voltage);
        }

        public boolean blockedByEnergy() {
            return blockedByEnergy;
        }

        public boolean blockedByMissingModule() {
            return blockedByMissingModule;
        }

        public String missingModuleName() {
            return missingModuleName;
        }

        public boolean blockedByChainTarget() {
            return blockedByChainTarget;
        }

        public boolean blockedByMissingFluid() {
            return blockedByMissingFluid;
        }

        public String missingFluidName() {
            return missingFluidName;
        }

        public boolean blockedByHeat() {
            return blockedByHeat;
        }

        public int requiredHeat() {
            return requiredHeat;
        }

        public int heatCapacity() {
            return heat;
        }

        public long compiledPlanHits() {
            return sessionCompiledHits;
        }

        public long interpreterFallbacks() {
            return sessionInterpreterFallbacks;
        }

        Random randomForTest() {
            return random;
        }

        public boolean noMatchingGraph() {
            return noMatchingGraph;
        }

        public boolean queueWaiting() {
            return queueWaiting;
        }

        public boolean advance(int queryBudget, long timeBudgetNanos) {
            long start = System.nanoTime();
            long duration = Math.max(0, timeBudgetNanos);
            long deadline = duration == Long.MAX_VALUE || start > Long.MAX_VALUE - duration ? Long.MAX_VALUE
                : start + duration;
            return advanceUntil(queryBudget, deadline);
        }

        /** Includes preparation and finalization in the controller's existing absolute deadline. */
        public boolean advanceUntil(int queryBudget, long deadlineNanos) {
            return advanceUntil(queryBudget, deadlineNanos, false);
        }

        long finalizationNanos;

        boolean advanceUntil(int queryBudget, long deadlineNanos, boolean timed) {
            if (timed) finalizationNanos = billNanos = listNanos = chainNanos = 0;
            lastYield = CenterTickTiming.Yield.NONE;
            if (finished) return true;
            // No recipe revision is exposed by GT. A different tick always returns to the native index.
            recipeMemo.clear();
            int used = 0;
            while (!prepared) {
                if (exhausted(queryBudget, deadlineNanos, used)) return false;
                prepareSessionUnit();
                used++;
            }
            if (!boostConfigured) {
                if (exhausted(queryBudget, deadlineNanos, used)) return false;
                int affordableRounds = configureBoosts();
                boostConfigured = true;
                admissionLimit = (int) Math.min(rootLimit, (long) parallelLimit() * affordableRounds);
                workLimit = MAX_BATCH_WORK;
                used++;
            }
            while (!failed && inputIndex < inputs.size()) {
                if (exhausted(queryBudget, deadlineNanos, used)) return false;
                ItemStack stack = inputs.get(inputIndex);
                if (prepareRoute(stack)) {
                    inputIndex++;
                    prepare(stack, true);
                }
                used++;
            }
            while (!failed && deferredIndex < deferredInputs.size() && proposedRoots < admissionLimit) {
                if (exhausted(queryBudget, deadlineNanos, used)) return false;
                ItemStack stack = deferredInputs.get(deferredIndex);
                if (prepareRoute(stack)) {
                    prepare(stack, false);
                    deferredIndex++;
                }
                used++;
            }
            if (!failed && !fluidInputsRouted) {
                prepareFluidRoutes();
            }
            if (proposedRoots == 0 && proposedFluidRoots == 0) {
                if (!inputs.isEmpty() || !available.isEmpty()) noMatchingGraph = true;
                finished = true;
                return true;
            }
            if (!fastPathChecked && !failed && graphIndex == 0 && nodeIndex == 0) {
                fastPathChecked = true;
                if (tryCompiledFastPath()) {
                    graphIndex = graphs.size();
                    nodeIndex = 0;
                }
            }
            while (graphIndex < graphs.size() && !failed) {
                if (exhausted(queryBudget, deadlineNanos, used)) return false;
                WorkGraph work = graphs.get(graphIndex);
                if (nodeIndex == work.graph.nodes.size()) {
                    graphIndex++;
                    nodeIndex = 0;
                    continue;
                }
                LotQueue lots = work.input.get(nodeIndex);
                FluidLotQueue fluidLots = work.fluidInput.get(nodeIndex);
                boolean hasItemLot = lots.cursor < lots.lots.size();
                boolean hasFluidLot = fluidLots.cursor < fluidLots.lots.size();
                if (!hasItemLot && !hasFluidLot) {
                    nodeIndex++;
                    continue;
                }
                CenterGraph.Node currentNode = work.graph.nodes.get(nodeIndex);
                if (!prepareStocks(work, nodeIndex, currentNode)) {
                    used++;
                    continue;
                }
                if (hasItemLot) {
                    Lot lot = lots.next();
                    if (lot.quantity > 0) {
                        try {
                            process(work, currentNode, lot);
                        } catch (ArithmeticException overflow) {
                            failed = workLimitReached = true;
                        }
                        used++;
                    }
                } else {
                    FluidLot fluidLot = fluidLots.next();
                    if (fluidLot.quantity > 0) {
                        try {
                            processFluid(work, currentNode, fluidLot);
                        } catch (ArithmeticException overflow) {
                            failed = workLimitReached = true;
                        }
                        used++;
                    }
                }
            }
            if (!failed && proposedRoots < admissionLimit && deferredIndex < deferredInputs.size()) {
                // Refill seats released by native recipe rejection using the same bounded queues.
                // Their cursors retain completed work; no recipe pre-scan or second planner is involved.
                recordingSafe = false;
                graphIndex = nodeIndex = 0;
                lastYield = CenterTickTiming.Yield.DEFERRED;
                return false;
            }
            if (recordingChain) {
                if (!failed && recordingSafe
                    && rootPaid > 0
                    && !recordingStepInputs.isEmpty()
                    && recordingRootUnit > 0L
                    && chainCompiler != null) {
                    chainCompiler.compileAndCache(
                        recordingKey,
                        dagValid,
                        recordingRootUnit,
                        recordingStepInputs,
                        activeBoostFluidKeys());
                }
                // Never negative-cache dynamic contention or partial recordings when recordingSafe == false.
                recordingChain = false;
                recordingStepInputs.clear();
            }
            if (failed || rootPaid == 0) {
                finished = true;
                return true;
            }
            if (!timed) return finishUntil(queryBudget, deadlineNanos, used, false);
            long start = System.nanoTime();
            try {
                return finishUntil(queryBudget, deadlineNanos, used, true);
            } finally {
                finalizationNanos = System.nanoTime() - start;
            }
        }

        private boolean finishUntil(int queryBudget, long deadlineNanos, int used, boolean timed) {
            if (finishing == null) {
                if (exhausted(queryBudget, deadlineNanos, used)) return false;
                long start = timed ? System.nanoTime() : 0;
                try {
                    finishing = conclude();
                } catch (ArithmeticException overflow) {
                    workLimitReached = true;
                } finally {
                    if (timed) billNanos = System.nanoTime() - start;
                }
                used++;
                if (finishing == null) {
                    finished = true;
                    return true;
                }
                finishItems = consumed.values()
                    .iterator();
                List<Origin> allOrigins = new ArrayList<>(origins.size() + fluidOrigins.size());
                allOrigins.addAll(origins.values());
                allOrigins.addAll(fluidOrigins.values());
                finishOrigins = allOrigins.iterator();
            }
            if (finishPhase < 4) {
                long start = timed ? System.nanoTime() : 0;
                try {
                    while (finishPhase < 4) {
                        if (finishPhase == 0) {
                            while (finishItems.hasNext()) {
                                if (exhausted(queryBudget, deadlineNanos, used)) return false;
                                finishing.consumed.add(finishItems.next());
                                used++;
                            }
                        } else if (finishPhase < 3) {
                            List<ItemStack> destination = finishPhase == 1 ? finishing.outputs : finishing.bonuses;
                            while (finishRemaining > 0 || finishQuantities.hasNext()) {
                                if (exhausted(queryBudget, deadlineNanos, used)) return false;
                                if (finishRemaining == 0) {
                                    finishItem = finishQuantities.next();
                                    finishRemaining = finishItem.quantity;
                                }
                                ItemStack chunk = finishRemaining <= Integer.MAX_VALUE ? finishItem.stack
                                    : finishItem.stack.copy();
                                chunk.stackSize = (int) Math.min(Integer.MAX_VALUE, finishRemaining);
                                destination.add(chunk);
                                finishRemaining -= chunk.stackSize;
                                used++;
                            }
                        } else while (finishRemaining > 0 || finishFluids.hasNext()) {
                            if (exhausted(queryBudget, deadlineNanos, used)) return false;
                            if (finishRemaining == 0) {
                                finishFluid = finishFluids.next();
                                finishRemaining = finishFluid.quantity;
                            }
                            FluidStack chunk = finishRemaining <= Integer.MAX_VALUE ? finishFluid.stack
                                : finishFluid.stack.copy();
                            chunk.amount = (int) Math.min(Integer.MAX_VALUE, finishRemaining);
                            finishing.outputFluids.add(chunk);
                            finishRemaining -= chunk.amount;
                            used++;
                        }
                        finishPhase++;
                        if (finishPhase < 3) finishQuantities = (finishPhase == 1 ? outputs : bonuses).values()
                            .iterator();
                        else if (finishPhase == 3) finishFluids = outputFluids.values()
                            .iterator();
                    }
                } finally {
                    if (timed) listNanos = System.nanoTime() - start;
                }
            }
            long start = timed ? System.nanoTime() : 0;
            try {
                while (finishOrigins.hasNext()) {
                    if (exhausted(queryBudget, deadlineNanos, used)) return false;
                    finishChain(finishOrigins.next());
                    used++;
                }
                result = finishing;
                finishing = null;
                finished = true;
                return true;
            } finally {
                if (timed) chainNanos = System.nanoTime() - start;
            }
        }

        private boolean exhausted(int budget, long deadline, int used) {
            if (used >= budget) lastYield = CenterTickTiming.Yield.WORK_LIMIT;
            else if (deadline != Long.MAX_VALUE && System.nanoTime() - deadline >= 0)
                lastYield = CenterTickTiming.Yield.DEADLINE;
            else return false;
            return true;
        }

        private void finishChain(Origin origin) {
            if (origin.roots <= 0) return;
            ChainTime chain = new ChainTime(origin, finishedSpeed);
            finishing.chains.add(chain);
            NBTTagCompound row = new NBTTagCompound();
            row.setLong("GraphId", chain.graphId);
            row.setString("Name", chain.name);
            row.setInteger("Roots", chain.roots);
            row.setDouble("Ticks", chain.ticks);
            finishing.chainTimes.appendTag(row);
        }

        private void process(WorkGraph work, CenterGraph.Node node, Lot lot) {
            int index = node.process.module.ordinal();
            long recipeVoltage = ignoreEnergy ? Integer.MAX_VALUE : recipeVoltage(node.process, tier, voltage);
            RecipeMap<?> map = node.process.recipes();
            NodeStocks stocks = nodeStocks.get(node);
            var candidates = new ArrayList<ItemStack>();
            var matchedAuxiliary = new ArrayList<ItemStack>();
            ItemStack nativeLot = lot.stack.copy();
            int nativeQuantity = (int) Math.min(Integer.MAX_VALUE, lot.quantity);
            nativeLot.stackSize = nativeQuantity;
            candidates.add(nativeLot);
            for (ItemStack stack : stocks.items) {
                if (stack.stackSize > 0) {
                    candidates.add(stack.copy());
                    matchedAuxiliary.add(stack);
                }
            }
            if (stocks.circuit != null) candidates.add(stocks.circuit.copy());
            ItemStack[] itemStocks = candidates.toArray(new ItemStack[0]);
            FluidStack[] fluidStocks = stocks.fluidInputs(CenterRecipeMemo.ordinaryLookup(map));
            GTRecipe recipe = lot.recipe == null ? recipeMemo.find(map, itemStocks, fluidStocks, recipeVoltage, heat)
                : lot.recipe;
            if (recipe != null && !usableRecipe(recipe, heat)) {
                if (usableRecipeIgnoringHeat(recipe) && recipeRequiredHeat(recipe) > heat) {
                    recordHeatBlock(recipeRequiredHeat(recipe));
                }
                recipe = null;
            }
            if (recipe != null && !ignoreEnergy
                && !CenterPhase2Logic.isRecipePermittedByEnergyTier(node.process, recipe.mEUt, voltage)) {
                blockedByEnergyHatchTier = true;
                requiredEnergyTierEut = Math.max(requiredEnergyTierEut, Math.abs((long) recipe.mEUt));
                recipe = null;
            }
            if (recipe == null && map != null) {
                GTRecipe higherTier = !ignoreEnergy
                    ? recipeMemo.find(map, itemStocks, fluidStocks, Integer.MAX_VALUE, heat)
                    : null;
                if (higherTier != null && usableRecipe(higherTier, heat)
                    && !CenterPhase2Logic.isRecipePermittedByEnergyTier(node.process, higherTier.mEUt, voltage)) {
                    blockedByEnergyHatchTier = true;
                    requiredEnergyTierEut = Math.max(requiredEnergyTierEut, Math.abs((long) higherTier.mEUt));
                } else if (higherTier == null) {
                    GTRecipe higherHeat = recipeMemo
                        .find(map, itemStocks, fluidStocks, recipeVoltage, Integer.MAX_VALUE);
                    if (higherHeat != null && usableRecipeIgnoringHeat(higherHeat)
                        && recipeRequiredHeat(higherHeat) > heat) {
                        recordHeatBlock(recipeRequiredHeat(higherHeat));
                    } else if (!ignoreFluids) {
                        GTRecipe fluidMissing = findWithoutFluidStock(
                            map,
                            work.graph,
                            nodeIndex,
                            itemStocks,
                            recipeVoltage,
                            heat);
                        if (fluidMissing != null) recordMissingFluid(fluidMissing, null);
                    }
                }
            }
            if (stocks.reuseFluidInputs && recipeMemo.requiresDetachedInputs()) stocks.detachFluidInputs();
            if (ignoreFluids && recipe == null)
                recipe = findWithoutFluidStock(map, work.graph, nodeIndex, itemStocks, recipeVoltage, heat);
            int times = 0;
            if (recipe != null) {
                int remainingWork = workLimit - executions;
                int limit = Math.min(nativeQuantity, remainingWork + 1);
                if (ignoreFluids) fluidStocks = virtualFluids(recipe, limit);
                int lo;
                if (recipe.mInputs.length == 1 && recipe.mFluidInputs.length <= 1) {
                    lo = (int) recipe.maxParallelCalculatedByInputs(limit, fluidStocks, itemStocks);
                } else {
                    // Several input slots can compete for the same alternative. Keep the native bounded probes there.
                    lo = 0;
                    int hi = limit;
                    while (lo < hi) {
                        int mid = (lo + hi + 1) >>> 1;
                        if (recipe.isRecipeInputEqual(false, false, mid, fluidStocks, itemStocks)) lo = mid;
                        else hi = mid - 1;
                    }
                }
                if (lo > remainingWork) {
                    failed = workLimitReached = true;
                    return;
                }
                if (lo > 0 && recipe.isRecipeInputEqual(true, false, lo, fluidStocks, itemStocks)
                    && itemStocks[0].stackSize < nativeQuantity) times = lo;
            }
            if (times == 0) {
                if (recordingChain) recordingSafe = false;
                if (lot.seekingEntry && nodeIndex + 1 < work.input.size()) work.input.get(nodeIndex + 1)
                    .add(lot.stack, lot.quantity, true, false, true, lot.origin, lot.path);
                else if (!lot.incoming) send(lot.stack, lot.quantity, false);
                else {
                    proposedRoots -= Math.toIntExact(lot.quantity);
                    lot.origin.rejected = true;
                }
                return;
            }
            int paid = nativeQuantity - itemStocks[0].stackSize;
            boolean hasRemainder = !lot.incoming && (lot.quantity > nativeQuantity || itemStocks[0].stackSize > 0);
            if (lot.incoming) {
                merge(consumed, lot.stack, paid);
                payRoots(lot.origin, paid, Math.max(1, paid / times));
                proposedRoots -= Math.toIntExact(lot.quantity - paid);
            } else if (lot.quantity > nativeQuantity) {
                // Keep a recipe-input remainder together with the unsliced quantity. Each native call
                // sees a legal stack, and successful continuations still spend the existing work budget.
                lot.quantity -= paid;
                lot.recipe = recipe;
                work.input.get(nodeIndex)
                    .repeat();
            } else if (itemStocks[0].stackSize > 0) send(itemStocks[0], false);
            List<CompiledChainPlan.ResourceAmount<ItemId>> recordedItemInputs = null;
            List<CompiledChainPlan.ResourceAmount<FluidId>> recordedFluidInputs = null;
            if (recordingChain && recordingSafe) {
                recordedItemInputs = new ArrayList<>();
                recordedFluidInputs = new ArrayList<>();
                if (paid <= 0 || paid % times != 0 || hasRemainder) {
                    recordingSafe = false;
                } else {
                    recordedItemInputs
                        .add(new CompiledChainPlan.ResourceAmount<>(itemKey(lot.stack), paid / times, false));
                }
            }
            for (int i = 0; i < matchedAuxiliary.size(); i++) {
                ItemStack original = matchedAuxiliary.get(i);
                if (CenterGraph.Node.isCatalystInput(original)) {
                    if (recordedItemInputs != null) {
                        recordedItemInputs.add(new CompiledChainPlan.ResourceAmount<>(itemKey(original), 1L, true));
                    }
                    continue;
                }
                int spent = original.stackSize - itemStocks[i + 1].stackSize;
                if (spent > 0) {
                    if (recordedItemInputs != null) {
                        if (spent % times != 0) recordingSafe = false;
                        else recordedItemInputs
                            .add(new CompiledChainPlan.ResourceAmount<>(itemKey(original), spent / times, false));
                    }
                    merge(consumed, original, spent);
                    original.stackSize -= spent;
                }
            }
            if (!ignoreFluids) for (int i = 0; i < fluidStocks.length; i++) {
                FluidStack original = stocks.matchedFluids.get(i);
                int spent = original.amount - fluidStocks[i].amount;
                if (spent > 0) {
                    if (recordedFluidInputs != null) {
                        if (spent % times != 0 || original.getFluid() == null) recordingSafe = false;
                        else recordedFluidInputs.add(
                            new CompiledChainPlan.ResourceAmount<>(
                                FluidId.createNoCopy(original.getFluid(), null, original.tag),
                                spent / times,
                                false));
                    }
                    mergeFluid(consumedFluids, original, spent);
                    original.amount -= spent;
                }
            }
            if (recordingChain && recordingSafe) {
                recordCompiledStep(work, node, map, recipe, lot, times, paid, recordedItemInputs, recordedFluidInputs);
            }
            recordStepExecution(work, node, recipe, times, lot.primary, lot.origin, lot.path);
        }

        private void processFluid(WorkGraph work, CenterGraph.Node node, FluidLot lot) {
            if (recordingChain) recordingSafe = false;
            long liveAvail = 0L;
            if (lot.incoming && !ignoreFluids) {
                for (FluidStack stock : available) {
                    if (stock != null && stock.isFluidEqual(lot.stack) && stock.amount > 0) {
                        liveAvail += stock.amount;
                    }
                }
            } else {
                liveAvail = lot.quantity;
            }
            int nativeFluidQty = (int) CenterPhase2Logic.clampFluidQuantity(lot.quantity, liveAvail);
            if (nativeFluidQty <= 0) {
                if (lot.incoming) lot.origin.rejected = true;
                return;
            }
            long recipeVoltage = ignoreEnergy ? Integer.MAX_VALUE : recipeVoltage(node.process, tier, voltage);
            RecipeMap<?> map = node.process.recipes();
            NodeStocks stocks = nodeStocks.get(node);
            var candidates = new ArrayList<ItemStack>();
            var matchedAuxiliary = new ArrayList<ItemStack>();
            for (ItemStack stack : stocks.items) {
                if (stack.stackSize > 0) {
                    candidates.add(stack.copy());
                    matchedAuxiliary.add(stack);
                }
            }
            if (stocks.circuit != null) candidates.add(stocks.circuit.copy());
            ItemStack[] itemStocks = candidates.toArray(new ItemStack[0]);

            FluidStack primaryFluid = lot.stack.copy();
            primaryFluid.amount = nativeFluidQty;
            FluidStack[] auxFluids = stocks.fluidInputs(false);
            var fluidList = new ArrayList<FluidStack>(1 + auxFluids.length);
            var matchedAuxFluids = new ArrayList<FluidStack>(auxFluids.length);
            fluidList.add(primaryFluid);
            for (int i = 0; i < auxFluids.length; i++) {
                FluidStack aux = stocks.matchedFluids.get(i);
                if (aux.amount > 0 && !aux.isFluidEqual(primaryFluid)) {
                    fluidList.add(auxFluids[i]);
                    matchedAuxFluids.add(aux);
                }
            }
            FluidStack[] fluidStocks = fluidList.toArray(new FluidStack[0]);
            GTRecipe recipe = recipeMemo.find(map, itemStocks, fluidStocks, recipeVoltage, heat);
            if (recipe != null && !usableRecipe(recipe, heat)) {
                if (usableRecipeIgnoringHeat(recipe) && recipeRequiredHeat(recipe) > heat) {
                    recordHeatBlock(recipeRequiredHeat(recipe));
                }
                recipe = null;
            }
            if (recipe != null && !ignoreEnergy
                && !CenterPhase2Logic.isRecipePermittedByEnergyTier(node.process, recipe.mEUt, voltage)) {
                blockedByEnergyHatchTier = true;
                requiredEnergyTierEut = Math.max(requiredEnergyTierEut, Math.abs((long) recipe.mEUt));
                recipe = null;
            }
            if (recipe == null && map != null) {
                GTRecipe higherTier = !ignoreEnergy
                    ? recipeMemo.find(map, itemStocks, fluidStocks, Integer.MAX_VALUE, heat)
                    : null;
                if (higherTier != null && usableRecipe(higherTier, heat)
                    && !CenterPhase2Logic.isRecipePermittedByEnergyTier(node.process, higherTier.mEUt, voltage)) {
                    blockedByEnergyHatchTier = true;
                    requiredEnergyTierEut = Math.max(requiredEnergyTierEut, Math.abs((long) higherTier.mEUt));
                } else if (higherTier == null) {
                    GTRecipe higherHeat = recipeMemo
                        .find(map, itemStocks, fluidStocks, recipeVoltage, Integer.MAX_VALUE);
                    if (higherHeat != null && usableRecipeIgnoringHeat(higherHeat)
                        && recipeRequiredHeat(higherHeat) > heat) {
                        recordHeatBlock(recipeRequiredHeat(higherHeat));
                    } else if (!ignoreFluids) {
                        GTRecipe fluidMissing = findWithoutAuxFluidStock(
                            map,
                            work.graph,
                            nodeIndex,
                            itemStocks,
                            primaryFluid,
                            recipeVoltage,
                            heat);
                        if (fluidMissing != null) recordMissingFluid(fluidMissing, primaryFluid);
                    }
                }
            }
            int times = 0;
            if (recipe != null) {
                int remainingWork = workLimit - executions;
                // Only incoming fluid recipes compete with item roots for admission.
                int room = lot.incoming ? admissionLimit - proposedRoots - paidFluidRoots : admissionLimit;
                if (room <= 0) return;
                int maxRuns = Math.min(room, remainingWork + 1);
                int lo = 0;
                int hi = Math.max(1, maxRuns);
                while (lo < hi) {
                    int mid = (lo + hi + 1) >>> 1;
                    if (recipe.isRecipeInputEqual(false, false, mid, fluidStocks, itemStocks)) lo = mid;
                    else hi = mid - 1;
                }
                if (lo > remainingWork) {
                    failed = workLimitReached = true;
                    return;
                }
                if (lo > 0 && recipe.isRecipeInputEqual(true, false, lo, fluidStocks, itemStocks)
                    && fluidStocks[0].amount < nativeFluidQty) times = lo;
            }
            if (times == 0) {
                if (!lot.incoming) addOutputFluid(lot.stack, lot.quantity);
                else lot.origin.rejected = true;
                return;
            }
            int paidFluid = nativeFluidQty - fluidStocks[0].amount;
            if (lot.incoming) {
                if (!ignoreFluids) {
                    if (!useFluid(available, lot.stack, paidFluid)) {
                        lot.origin.rejected = true;
                        return;
                    }
                    mergeFluid(consumedFluids, lot.stack, paidFluid);
                }
                paidFluidRoots += times;
                payRoots(lot.origin, times, 1);
            } else if (lot.quantity > nativeFluidQty) {
                lot.quantity -= paidFluid;
                work.fluidInput.get(nodeIndex)
                    .repeat();
            } else if (fluidStocks[0].amount > 0) {
                addOutputFluid(lot.stack, fluidStocks[0].amount);
            }
            for (int i = 0; i < matchedAuxiliary.size(); i++) {
                ItemStack original = matchedAuxiliary.get(i);
                if (CenterGraph.Node.isCatalystInput(original)) continue;
                int spent = original.stackSize - itemStocks[i].stackSize;
                if (spent > 0) {
                    merge(consumed, original, spent);
                    original.stackSize -= spent;
                }
            }
            if (!ignoreFluids) {
                for (int i = 0; i < matchedAuxFluids.size(); i++) {
                    FluidStack original = matchedAuxFluids.get(i);
                    int spent = original.amount - fluidStocks[i + 1].amount;
                    if (spent > 0) {
                        mergeFluid(consumedFluids, original, spent);
                        original.amount -= spent;
                    }
                }
            }
            recordStepExecution(work, node, recipe, times, false, lot.origin, lot.path);
        }

        private void recordStepExecution(WorkGraph work, CenterGraph.Node node, GTRecipe recipe, int times,
            boolean lotPrimary, Origin origin, double lotPath) {
            int index = node.process.module.ordinal();
            executions += times;
            weight[index] = 1;
            CenterModule module = node.process.module;
            double effMultiplier = compiledSet != null ? compiledSet.effectiveTimeMultiplier(module)
                : module.effectiveTimeMultiplier(acceptedCounts[index]);
            double processingTicks = recipe.mDuration * effMultiplier;
            workSteam += (double) recipe.mDuration * times * module.steamRate * module.energyMultiplier();
            double path = lotPath + processingTicks;
            recordPath(origin, path);
            maxRequiredEut = Math
                .max(maxRequiredEut, CenterPhase2Logic.requiredEnergyHatchTierEut(node.process, recipe.mEUt));
            if (CenterPhase2Logic.shouldBillRecipeEnergy(node.process, node.process.module.standbyEU, recipe.mEUt)) {
                recipeEU += (double) times * recipe.mDuration
                    * Math.abs((long) recipe.mEUt)
                    * module.energyMultiplier();
            }
            for (int slot = 0; slot < recipe.mOutputs.length; slot++) {
                ItemStack original = recipe.mOutputs[slot];
                if (original == null || original.stackSize <= 0) continue;
                double chance = recipe.getOutputChance(slot) / 10000.0;
                int ordinary = sample(times, chance);
                int extra = 0;
                if (slot > 0 && node.process.mineralYield && chance > 0 && chance < 1) {
                    extra = sample(times - ordinary, Math.min(1 - chance, chance * gain[3] / 100) / (1 - chance));
                }
                boolean primary = slot == 0 && lotPrimary && node.process.mineralYield;
                produce(work, node, original, (long) ordinary * original.stackSize, primary, origin, path);
                if (failed) return;
                if (extra > 0) {
                    long added = (long) extra * original.stackSize;
                    addBonus(original, added);
                    if (failed) return;
                    produce(work, node, original, added, false, origin, path);
                    if (failed) return;
                }
            }
            for (int i = 0; i < recipe.mFluidOutputs.length; i++) {
                FluidStack f = recipe.mFluidOutputs[i];
                if (f != null && f.amount > 0) {
                    long amount = (long) f.amount * sample(times, recipe.getFluidOutputChance(i) / 10000.0);
                    if (amount > 0) produceFluid(work, node, f, amount, origin, path);
                    if (failed) return;
                }
            }
        }

        private void produce(WorkGraph graph, CenterGraph.Node node, ItemStack stack, long quantity, boolean primary,
            Origin origin, double path) {
            if (quantity <= 0) return;
            if (node.isHandoff()) {
                handoffItem(node, stack, quantity, primary, origin, path);
                return;
            }
            int target = node.next;
            if (target < 0) send(stack, quantity, primary);
            else {
                LotQueue queue = graph.input.get(target);
                queue.add(stack.copy(), quantity, false, primary, false, origin, path);
                if (queue.lots.size() > MAX_LOTS) failed = workLimitReached = true;
            }
        }

        private void produceFluid(WorkGraph graph, CenterGraph.Node node, FluidStack fluid, long quantity,
            Origin origin, double path) {
            if (quantity <= 0) return;
            if (node.isHandoff()) {
                handoffFluid(node, fluid, quantity, origin, path);
                return;
            }
            int target = node.next;
            if (target < 0) addOutputFluid(fluid, quantity);
            else {
                FluidLotQueue queue = graph.fluidInput.get(target);
                queue.add(fluid, quantity, false, origin, path);
                if (queue.lots.size() > MAX_LOTS) failed = workLimitReached = true;
            }
        }

        private void handoffItem(CenterGraph.Node node, ItemStack stack, long quantity, boolean primary, Origin origin,
            double path) {
            String[] tags = CenterGraph.tags(stack);
            if (node.isExplicitHandoff()) {
                for (int downstream = graphIndex + 1; downstream < graphs.size(); downstream++) {
                    WorkGraph target = graphs.get(downstream);
                    if (target.graph.id != node.handoffGraphId) continue;
                    int entry = target.graph.entry(stack, tags);
                    if (!CenterPhase2Logic.isValidHandoffEntry(
                        entry,
                        target.input.size(),
                        target.graph.permitsInputExclusions(stack, tags))) {
                        send(stack, quantity, primary);
                        return;
                    }
                    LotQueue queue = target.input.get(entry);
                    queue.add(stack.copy(), quantity, false, primary, false, origin, path);
                    if (queue.lots.size() > MAX_LOTS) failed = workLimitReached = true;
                    return;
                }
                blockedByChainTarget = true;
                send(stack, quantity, primary);
                return;
            }
            for (int downstream = graphIndex + 1; downstream < graphs.size(); downstream++) {
                WorkGraph target = graphs.get(downstream);
                if (!target.graph.fallback() && target.graph.matches(stack, tags)) {
                    int entry = target.graph.entry(stack, tags);
                    if (!CenterPhase2Logic.isValidHandoffEntry(
                        entry,
                        target.input.size(),
                        target.graph.permitsInputExclusions(stack, tags))) {
                        continue;
                    }
                    LotQueue queue = target.input.get(entry);
                    queue.add(stack.copy(), quantity, false, primary, false, origin, path);
                    if (queue.lots.size() > MAX_LOTS) failed = workLimitReached = true;
                    return;
                }
            }
            send(stack, quantity, primary);
        }

        private void handoffFluid(CenterGraph.Node node, FluidStack fluid, long quantity, Origin origin, double path) {
            String fluidName = fluid != null && fluid.getFluid() != null ? fluid.getFluid()
                .getName() : null;
            if (node.isExplicitHandoff()) {
                for (int downstream = graphIndex + 1; downstream < graphs.size(); downstream++) {
                    WorkGraph target = graphs.get(downstream);
                    if (target.graph.id != node.handoffGraphId) continue;
                    int entry = target.graph.entryForFluid(fluid);
                    if (!CenterPhase2Logic.isValidHandoffEntry(
                        entry,
                        target.fluidInput.size(),
                        fluidName != null && target.graph.permitsFluidNameExclusions(fluidName))) {
                        addOutputFluid(fluid, quantity);
                        return;
                    }
                    FluidLotQueue queue = target.fluidInput.get(entry);
                    queue.add(fluid, quantity, false, origin, path);
                    if (queue.lots.size() > MAX_LOTS) failed = workLimitReached = true;
                    return;
                }
                blockedByChainTarget = true;
                addOutputFluid(fluid, quantity);
                return;
            }
            for (int downstream = graphIndex + 1; downstream < graphs.size(); downstream++) {
                WorkGraph target = graphs.get(downstream);
                if (target.graph.acceptsFluidOnly() && target.graph.matchesFluid(fluid)) {
                    int entry = target.graph.entryForFluid(fluid);
                    if (!CenterPhase2Logic.isValidHandoffEntry(
                        entry,
                        target.fluidInput.size(),
                        fluidName != null && target.graph.permitsFluidNameExclusions(fluidName))) {
                        continue;
                    }
                    FluidLotQueue queue = target.fluidInput.get(entry);
                    queue.add(fluid, quantity, false, origin, path);
                    if (queue.lots.size() > MAX_LOTS) failed = workLimitReached = true;
                    return;
                }
            }
            addOutputFluid(fluid, quantity);
        }

        private void send(ItemStack stack, boolean eligible) {
            send(stack, stack.stackSize, eligible);
        }

        private void send(ItemStack stack, long quantity, boolean eligible) {
            if (quantity <= 0) return;
            if (chunks(quantity) > MAX_OUTPUTS) {
                failed = workLimitReached = true;
                return;
            }
            if (eligible && gain[2] > 0) {
                long extra = sample(quantity, gain[2] / 100);
                if (extra > 0) addBonus(stack, extra);
                if (failed) return;
                quantity = Math.addExact(quantity, extra);
            }
            ItemQuantity output = outputs.computeIfAbsent(itemKey(stack), key -> new ItemQuantity(stack));
            int stackLimit = Math.max(1, Math.min(64, stack.getMaxStackSize()));
            long before = output.quantity;
            output.quantity = Math.addExact(before, quantity);
            outputItemChunks = Math
                .addExact(outputItemChunks, Math.toIntExact(chunks(output.quantity) - chunks(before)));
            requiredItemSlots = Math
                .addExact(requiredItemSlots, slots(output.quantity, stackLimit) - slots(before, stackLimit));
            checkOutputBudget();
        }

        private void addBonus(ItemStack stack, long quantity) {
            if (quantity <= 0) return;
            ItemQuantity bonus = bonuses.computeIfAbsent(itemKey(stack), key -> new ItemQuantity(stack));
            long before = bonus.quantity;
            bonus.quantity = Math.addExact(before, quantity);
            bonusChunks = Math.addExact(bonusChunks, Math.toIntExact(chunks(bonus.quantity) - chunks(before)));
            checkOutputBudget();
        }

        private void addOutputFluid(FluidStack stack, long quantity) {
            if (quantity <= 0) return;
            FluidId key = FluidId.createNoCopy(stack.getFluid(), null, stack.tag);
            FluidQuantity output = outputFluids.get(key);
            if (output == null) {
                output = new FluidQuantity(stack);
                outputFluids.put(FluidId.createNoCopy(output.stack.getFluid(), null, output.stack.tag), output);
            }
            long before = output.quantity;
            output.quantity = Math.addExact(before, quantity);
            outputFluidChunks = Math
                .addExact(outputFluidChunks, Math.toIntExact(chunks(output.quantity) - chunks(before)));
            checkOutputBudget();
        }

        private void checkOutputBudget() {
            if ((long) outputItemChunks + outputFluidChunks > MAX_OUTPUTS || bonusChunks > MAX_OUTPUTS)
                failed = workLimitReached = true;
        }

        private static long slots(long quantity, int limit) {
            return quantity / limit + (quantity % limit == 0 ? 0 : 1);
        }

        private static long chunks(long quantity) {
            return slots(quantity, Integer.MAX_VALUE);
        }

        private long sample(long n, double p) {
            return CenterBinomial.samplePlannerLong(random, n, p);
        }

        private int sample(int n, double p) {
            return CenterBinomial.samplePlanner(random, n, p);
        }

        private double machineSpeed() {
            return MACHINE_SPEED[tier] * (1 + gain[0] / BOOSTS[0].cap) * (1 + gain[0] / 100);
        }

        private double processingWidth() {
            long logistics = 0;
            int module = CenterModule.LOGISTICS.ordinal();
            for (int g = 0; g < 3; g++)
                if (moduleGradeAccepted(module, g)) logistics += (long) LOGISTICS_PARALLEL[g] * counts[module][g];
            double base = (long) BASE_PARALLEL[tier] * sectors + logistics;
            double boost = (1 + gain[1] / WIDTH[tier]) * (1 + gain[1] / BOOSTS[1].cap)
                * (1 + 3 * gain[1] / BOOSTS[1].cap);
            return Math.min(MAX_ROOTS, base * boost);
        }

        private boolean moduleGradeAccepted(int module, int grade) {
            return counts[module][grade] > 0 && MODULES[module].acceptsGrade(grade + 1, tier);
        }

        private int chargedRounds() {
            return 1 + (rootPaid - 1) / parallelLimit();
        }

        private void payRoots(Origin origin, int amount, int unit) {
            if (rootPaid == 0) rootUnit = unit;
            else if (rootUnit != unit) rootUnit = 1;
            rootPaid += amount;
            origin.roots += amount;
            weightedTicks += origin.path * amount;
        }

        private void recordPath(Origin origin, double path) {
            if (path <= origin.path) return;
            double extra = path - origin.path;
            weightedTicks += extra * origin.roots;
            origin.path = path;
        }

        private boolean settleBoosts() {
            if (ignoreFluids) return true;
            // The first round was reserved before recipe matching. Recipes can also use these fluids,
            // so verify the rest against the actual remaining stock before committing the batch.
            int additionalRounds = chargedRounds() - 1;
            if (additionalRounds == 0) return true;
            for (int i = 0; i < BOOSTS.length; i++) {
                int cost = Math.multiplyExact(additionalRounds, boostPrice[i]);
                if (cost == 0) continue;
                FluidStack fluid = new FluidStack(boostFluid(i), cost);
                if (!useFluid(available, fluid, cost)) return false;
                mergeFluid(consumedFluids, fluid, cost);
            }
            return true;
        }

        private Batch conclude() {
            double scale = 1 + .06 * (sectors - 1);
            finishedSpeed = machineSpeed();
            double time = weightedTicks / rootPaid / finishedSpeed;
            if (!Double.isFinite(time) || time <= 0 || time > 24000) return null;
            batched = batchRounds > 1 && time < BATCH_TICKS;
            // Preserve fractional recipe time. Batch capacity is serial work over a fixed window;
            // the machine's actual parallelLimit never changes when batch mode is switched on.
            double window = batched ? Math.min(BATCH_TICKS, batchRounds * Math.max(1, time)) : time;
            capacity = batched ? (int) Math.min(MAX_BATCH_ROOTS, Math.floor(parallelLimit() * (window / time)))
                : parallelLimit();
            if (rootPaid > capacity) {
                capacityRetry = capacity;
                return null;
            }
            int ticks = Math.max(batched ? 1 : 10, (int) Math.ceil(window));
            double idleEU = 0, hold = 0;
            for (CenterModule module : MODULES) {
                int i = module.ordinal();
                int bayCount = compiledSet != null ? compiledSet.bayCount(module) : module.bayCount(acceptedCounts[i]);
                if (bayCount <= 0) continue;
                long steamHold = compiledSet != null ? compiledSet.baySteamHoldSum(module)
                    : module.baySteamHoldSum(acceptedCounts[i]);
                long standbyEu = compiledSet != null ? compiledSet.bayStandbyEuSum(module)
                    : module.bayStandbyEuSum(acceptedCounts[i]);
                hold += weight[i] * steamHold * .20;
                idleEU += weight[i] * standbyEu;
            }
            if (idleEU > 0) idleEU += CONTROL_EU[tier];
            long processingEnergy = ignoreEnergy ? 0 : bill(recipeEU);
            long maintenanceEnergy = ignoreEnergy ? 0 : bill(idleEU * ticks * scale * euMultiplier);
            long energy = Math.addExact(processingEnergy, maintenanceEnergy);
            // Do not stretch a recipe's fixed time to hide insufficient supply.
            int effectiveDuration = CenterPhase2Logic.steamDuration(ticks, steamSpeedTenths);
            // Estimate only the variable part. Every retry is billed again before any external debit.
            requiredPower = ceilDivide(energy, effectiveDuration);
            if (!ignoreEnergy) {
                double budget = (double) maxEUt * effectiveDuration - maintenanceEnergy;
                int affordable = budget < 0 ? 0
                    : recipeEU > 0 ? (int) Math.floor(budget * rootPaid / recipeEU) : capacity;
                powerLimit = Math.min(capacity, Math.max(0, affordable)) / rootUnit * rootUnit;
                if (maxEUt < requiredPower) {
                    blockedByEnergy = true;
                    if (rootPaid > rootUnit) {
                        capacityRetry = Math.max(rootUnit, Math.min(rootPaid - rootUnit, powerLimit));
                    }
                    return null;
                }
                powerLimit = Math.max(rootPaid, powerLimit);
            }
            // A smaller retry can change the ore mix and lower its average cost. Do not wait for
            // more roots than the controller admitted for this attempt. Stock never sets this limit.
            if (queueMode && proposedRoots > 0 && rootPaid < Math.min(rootLimit, powerParallel())) {
                queueWaiting = true;
                return null;
            }
            if (!settleBoosts()) {
                workLimitReached = true;
                return null;
            }
            long processingSteam = ignoreFluids ? 0 : bill(workSteam / (20 * WIDTH[tier]));
            long maintenanceSteam = ignoreFluids ? 0
                : bill(scale * (STEAM[tier] * (1 + .1 * (sectors - 1)) + steamMultiplier * hold) * ticks / 20);
            return new Batch(this, ticks, processingSteam, maintenanceSteam, processingEnergy, maintenanceEnergy);
        }

        private void recordHeatBlock(int neededHeat) {
            if (neededHeat <= heat) return;
            blockedByHeat = true;
            requiredHeat = requiredHeat == 0 ? neededHeat : Math.min(requiredHeat, neededHeat);
        }

        private void recordMissingFluid(GTRecipe recipe, FluidStack excludePrimary) {
            blockedByMissingFluid = true;
            if (!missingFluidName.isEmpty() || recipe == null || recipe.mFluidInputs == null) return;
            for (FluidStack req : recipe.mFluidInputs) {
                if (req == null || req.getFluid() == null || req.amount <= 0) continue;
                if (excludePrimary != null && req.isFluidEqual(excludePrimary)) continue;
                long have = 0L;
                for (FluidStack stock : available) {
                    if (stock != null && stock.isFluidEqual(req) && stock.amount > 0) have += stock.amount;
                }
                if (have < req.amount) {
                    missingFluidName = req.getLocalizedName();
                    return;
                }
            }
            for (FluidStack req : recipe.mFluidInputs) {
                if (req != null && req.getFluid() != null && req.amount > 0) {
                    missingFluidName = req.getLocalizedName();
                    return;
                }
            }
        }

        private long computeAuxSignature() {
            long itemMix = 0L;
            int itemCount = 0;
            for (Map.Entry<ItemId, ItemStack> entry : auxiliary.entrySet()) {
                ItemStack stack = entry.getValue();
                if (stack != null && stack.stackSize > 0) {
                    itemMix ^= Long.rotateLeft(
                        entry.getKey()
                            .hashCode() * 0x9E3779B97F4A7C15L,
                        7);
                    itemCount++;
                }
            }
            long fluidMix = 0L;
            int fluidCount = 0;
            if (!ignoreFluids) {
                for (int i = 0, n = available.size(); i < n; i++) {
                    FluidStack fluid = available.get(i);
                    if (fluid != null && fluid.amount > 0 && fluid.getFluid() != null) {
                        FluidId fid = FluidId.createNoCopy(fluid.getFluid(), null, fluid.tag);
                        fluidMix ^= Long.rotateLeft(fid.hashCode() * 0xBF58476D1CE4E5B9L, 13);
                        fluidCount++;
                    }
                }
            }
            long h = 0xcbf29ce484222325L;
            h = (h ^ itemMix) * 0x100000001b3L;
            h = (h ^ itemCount) * 0x100000001b3L;
            h = (h ^ fluidMix) * 0x100000001b3L;
            h = (h ^ fluidCount) * 0x100000001b3L;
            return h;
        }

        private Set<FluidId> activeBoostFluidKeys() {
            Set<FluidId> keys = null;
            for (int i = 0; i < BOOSTS.length; i++) {
                if (boostPrice[i] <= 0) continue;
                Fluid f = boostFluid(i);
                if (f == null) continue;
                if (keys == null) keys = new HashSet<>();
                keys.add(FluidId.createNoCopy(f, null, null));
            }
            return keys == null ? Collections.emptySet() : keys;
        }

        private boolean tryCompiledFastPath() {
            if (chainCompiler == null || compiledSet == null || !dagValid || failed) return false;
            if (proposedFluidRoots != 0 || proposedRoots <= 0) return false;
            if (deferredIndex < deferredInputs.size() || origins.size() != 1) return false;
            int entryGraphIdx = -1;
            int entryNodeIdx = -1;
            Lot entryLot = null;
            for (int g = 0; g < graphs.size(); g++) {
                WorkGraph work = graphs.get(g);
                for (int n = 0; n < work.input.size(); n++) {
                    LotQueue q = work.input.get(n);
                    int pending = q.lots.size() - q.cursor;
                    if (pending == 0) continue;
                    if (pending > 1 || entryLot != null) return false;
                    entryGraphIdx = g;
                    entryNodeIdx = n;
                    entryLot = q.lots.get(q.cursor);
                }
            }
            if (entryLot == null || !entryLot.incoming
                || entryLot.seekingEntry
                || entryLot.quantity <= 0L
                || entryLot.quantity > Integer.MAX_VALUE) {
                return false;
            }
            if (entryLot.primary && gain[2] > 0) return false;
            ItemId rootItemKey = itemKey(entryLot.stack);
            CompiledChainPlan.PlanCacheKey<ItemId> key = new CompiledChainPlan.PlanCacheKey<>(
                planEpoch,
                compiledSet.fingerprint(),
                tier,
                heat,
                voltage,
                ignoreFluids,
                ignoreEnergy,
                false,
                rootItemKey,
                entryGraphIdx,
                entryNodeIdx,
                computeAuxSignature());
            Predicate<CompiledChainPlan.CompiledStep<GTRecipe>> livenessGuard = step -> {
                GTRecipe r = step.recipeRef;
                if (r == null || r.getClass() != GTRecipe.class) return false;
                if (!r.mEnabled || r.mFakeRecipe || r.mHidden || !r.mCanBeBuffered) return false;
                if (!usableRecipe(r, heat)) return false;
                CenterProcess[] procs = CenterProcess.values();
                if (step.processOrdinal < 0 || step.processOrdinal >= procs.length) return false;
                CenterProcess proc = procs[step.processOrdinal];
                return ignoreEnergy || CenterPhase2Logic.isRecipePermittedByEnergyTier(proc, r.mEUt, voltage);
            };
            CompiledChainPlan<ItemId, FluidId, GTRecipe> plan = chainCompiler
                .getIfValid(key, planEpoch, compiledSet.fingerprint(), livenessGuard);
            if (plan == null) {
                recordingChain = true;
                recordingSafe = true;
                recordingKey = key;
                recordingGraphIndex = entryGraphIdx;
                recordingRootUnit = 0L;
                recordingEntryTimes = 0;
                recordingStepInputs.clear();
                return false;
            }
            if (plan.status() != CompiledChainPlan.CompileStatus.COMPILED) {
                sessionInterpreterFallbacks++;
                return false;
            }
            Map<ItemId, Long> availableItems = new LinkedHashMap<>();
            availableItems.put(rootItemKey, entryLot.quantity);
            for (Map.Entry<ItemId, ItemStack> aux : auxiliary.entrySet()) {
                ItemStack st = aux.getValue();
                if (st != null && st.stackSize > 0
                    && !aux.getKey()
                        .equals(rootItemKey)) {
                    availableItems.put(aux.getKey(), (long) st.stackSize);
                }
            }
            Map<FluidId, Long> availableFluids = new LinkedHashMap<>();
            if (!ignoreFluids) {
                for (int i = 0, n = available.size(); i < n; i++) {
                    FluidStack fs = available.get(i);
                    if (fs != null && fs.amount > 0 && fs.getFluid() != null) {
                        FluidId fid = FluidId.createNoCopy(fs.getFluid(), null, fs.tag);
                        Long prev = availableFluids.get(fid);
                        availableFluids.put(fid, (prev == null ? 0L : prev.longValue()) + fs.amount);
                    }
                }
            }
            // Phase 1: Zero-RNG preflight and complete runtime validation before any RNG draw.
            CompiledChainPlan.PreflightPlan<ItemId, FluidId> preflight = plan
                .preflight(entryLot.quantity, availableItems, availableFluids, gain[3] / 100.0, ignoreFluids);
            if (!preflight.ok || preflight.executedRoots <= 0L
                || preflight.executedRoots > entryLot.quantity
                || preflight.executedRoots > Integer.MAX_VALUE) {
                sessionInterpreterFallbacks++;
                chainCompiler.recordFallback(
                    preflight.ok ? CompiledChainPlan.FallbackReason.STOCK_CONTENTION : preflight.fallbackReason);
                return false;
            }
            Long rootConsumed = preflight.consumedItems.get(rootItemKey);
            if (rootConsumed == null || rootConsumed.longValue() != preflight.executedRoots) {
                sessionInterpreterFallbacks++;
                chainCompiler.recordFallback(CompiledChainPlan.FallbackReason.STOCK_CONTENTION);
                return false;
            }
            long batches = preflight.batches;
            if (batches <= 0L) {
                sessionInterpreterFallbacks++;
                chainCompiler.recordFallback(CompiledChainPlan.FallbackReason.STOCK_CONTENTION);
                return false;
            }
            long totalStepExecs = 0L;
            List<CompiledChainPlan.CompiledStep<GTRecipe>> steps = plan.steps();
            int remainingWork = workLimit - executions;
            for (int i = 0, n = steps.size(); i < n; i++) {
                long stepExec;
                try {
                    stepExec = Math.multiplyExact(steps.get(i).unitInputMultiplier, batches);
                    totalStepExecs = Math.addExact(totalStepExecs, stepExec);
                } catch (ArithmeticException overflow) {
                    sessionInterpreterFallbacks++;
                    chainCompiler.recordFallback(CompiledChainPlan.FallbackReason.ARITHMETIC_OVERFLOW);
                    return false;
                }
                if (stepExec <= 0L || stepExec > Integer.MAX_VALUE || totalStepExecs > (long) remainingWork) {
                    sessionInterpreterFallbacks++;
                    chainCompiler.recordFallback(CompiledChainPlan.FallbackReason.WORK_LIMIT_EXCEEDED);
                    return false;
                }
            }
            // Build prototype maps and verify complete availability before mutating RNG or session state.
            Map<ItemId, ItemStack> itemPrototypes = new HashMap<>();
            itemPrototypes.put(rootItemKey, entryLot.stack);
            for (Map.Entry<ItemId, ItemStack> aux : auxiliary.entrySet()) {
                if (aux.getValue() != null) itemPrototypes.putIfAbsent(aux.getKey(), aux.getValue());
            }
            Map<FluidId, FluidStack> fluidPrototypes = new HashMap<>();
            for (int i = 0, n = available.size(); i < n; i++) {
                FluidStack fs = available.get(i);
                if (fs != null && fs.getFluid() != null) {
                    fluidPrototypes.putIfAbsent(FluidId.createNoCopy(fs.getFluid(), null, fs.tag), fs);
                }
            }
            for (int i = 0, n = steps.size(); i < n; i++) {
                GTRecipe r = steps.get(i).recipeRef;
                if (r.mOutputs != null) {
                    for (ItemStack out : r.mOutputs) {
                        if (out != null && out.stackSize > 0) itemPrototypes.putIfAbsent(itemKey(out), out);
                    }
                }
                if (r.mFluidOutputs != null) {
                    for (FluidStack fout : r.mFluidOutputs) {
                        if (fout != null && fout.getFluid() != null && fout.amount > 0) {
                            fluidPrototypes.putIfAbsent(FluidId.createNoCopy(fout.getFluid(), null, fout.tag), fout);
                        }
                    }
                }
            }
            for (Map.Entry<ItemId, Long> e : preflight.consumedItems.entrySet()) {
                long qty = e.getValue()
                    .longValue();
                if (qty <= 0L || qty > Integer.MAX_VALUE) {
                    sessionInterpreterFallbacks++;
                    chainCompiler.recordFallback(CompiledChainPlan.FallbackReason.ARITHMETIC_OVERFLOW);
                    return false;
                }
                if (!itemPrototypes.containsKey(e.getKey())) {
                    sessionInterpreterFallbacks++;
                    chainCompiler.recordFallback(CompiledChainPlan.FallbackReason.PROTOTYPE_MISSING);
                    return false;
                }
                if (!e.getKey()
                    .equals(rootItemKey)) {
                    ItemStack auxStock = auxiliary.get(e.getKey());
                    if (auxStock == null || auxStock.stackSize < qty) {
                        sessionInterpreterFallbacks++;
                        chainCompiler.recordFallback(CompiledChainPlan.FallbackReason.STOCK_CONTENTION);
                        return false;
                    }
                }
            }
            if (!ignoreFluids) {
                for (Map.Entry<FluidId, Long> e : preflight.consumedFluids.entrySet()) {
                    long qty = e.getValue()
                        .longValue();
                    if (qty <= 0L || qty > Integer.MAX_VALUE) {
                        sessionInterpreterFallbacks++;
                        chainCompiler.recordFallback(CompiledChainPlan.FallbackReason.ARITHMETIC_OVERFLOW);
                        return false;
                    }
                    if (!fluidPrototypes.containsKey(e.getKey())) {
                        sessionInterpreterFallbacks++;
                        chainCompiler.recordFallback(CompiledChainPlan.FallbackReason.PROTOTYPE_MISSING);
                        return false;
                    }
                }
            }
            for (ItemId k : preflight.deterministicOutputs.keySet()) {
                if (!itemPrototypes.containsKey(k)) {
                    sessionInterpreterFallbacks++;
                    chainCompiler.recordFallback(CompiledChainPlan.FallbackReason.PROTOTYPE_MISSING);
                    return false;
                }
            }
            List<CompiledChainPlan.ProbabilisticOutput<ItemId>> probOutputs = plan.probabilisticItemOutputs();
            for (int i = 0, n = probOutputs.size(); i < n; i++) {
                CompiledChainPlan.ProbabilisticOutput<ItemId> pout = probOutputs.get(i);
                if (pout.amountPerTrial > 0L && pout.chanceBasisPoints > 0 && !itemPrototypes.containsKey(pout.key)) {
                    sessionInterpreterFallbacks++;
                    chainCompiler.recordFallback(CompiledChainPlan.FallbackReason.PROTOTYPE_MISSING);
                    return false;
                }
            }
            for (FluidId k : preflight.outputFluids.keySet()) {
                if (!fluidPrototypes.containsKey(k)) {
                    sessionInterpreterFallbacks++;
                    chainCompiler.recordFallback(CompiledChainPlan.FallbackReason.PROTOTYPE_MISSING);
                    return false;
                }
            }

            // Phase 2: Point of no return — materialize probabilistic outputs and commit atomically.
            // Never return false after materialize() because session RNG has already been advanced.
            CompiledChainPlan.EvaluationResult<ItemId, FluidId> eval = plan
                .materialize(preflight, gain[3] / 100.0, random);
            if (!eval.usedCompiledPlan) {
                failed = workLimitReached = true;
                return true;
            }

            // Apply evaluation atomically to session state.
            graphs.get(entryGraphIdx).input.get(entryNodeIdx)
                .next();
            int paidRoots = (int) eval.executedRoots;
            merge(consumed, entryLot.stack, paidRoots);
            payRoots(entryLot.origin, paidRoots, Math.toIntExact(plan.rootUnit()));
            proposedRoots -= Math.toIntExact(entryLot.quantity - paidRoots);
            for (Map.Entry<ItemId, Long> e : eval.consumedItems.entrySet()) {
                if (e.getKey()
                    .equals(rootItemKey)) continue;
                int spent = (int) e.getValue()
                    .longValue();
                ItemStack auxStock = auxiliary.get(e.getKey());
                merge(consumed, auxStock, spent);
                auxStock.stackSize -= spent;
            }
            if (!ignoreFluids) {
                for (Map.Entry<FluidId, Long> e : eval.consumedFluids.entrySet()) {
                    int spent = (int) e.getValue()
                        .longValue();
                    FluidStack proto = fluidPrototypes.get(e.getKey());
                    useFluid(available, proto, spent);
                    mergeFluid(consumedFluids, proto, spent);
                }
            }
            executions += (int) totalStepExecs;
            maxRequiredEut = Math.max(maxRequiredEut, eval.maxRequiredEut);
            double chainPath = 0.0;
            for (int i = 0, n = steps.size(); i < n; i++) {
                CompiledChainPlan.CompiledStep<GTRecipe> step = steps.get(i);
                long stepTimes = Math.multiplyExact(step.unitInputMultiplier, batches);
                chainPath = Math.max(chainPath, Math.max(0.0, step.stepTimeTicks));
                if (step.moduleOrdinal >= 0 && step.moduleOrdinal < MODULES.length) {
                    CenterModule mod = MODULES[step.moduleOrdinal];
                    weight[step.moduleOrdinal] = 1;
                    workSteam += (double) step.recipeDurationTicks * stepTimes * mod.steamRate * mod.energyMultiplier();
                    if (step.billsEnergy) {
                        recipeEU += (double) stepTimes * step.recipeDurationTicks
                            * Math.abs(step.recipeEut)
                            * mod.energyMultiplier();
                    }
                }
            }
            recordPath(entryLot.origin, chainPath);
            for (Map.Entry<ItemId, Long> e : eval.outputs.entrySet()) {
                send(
                    itemPrototypes.get(e.getKey()),
                    e.getValue()
                        .longValue(),
                    false);
                if (failed) return true;
            }
            for (Map.Entry<ItemId, Long> e : eval.bonuses.entrySet()) {
                addBonus(
                    itemPrototypes.get(e.getKey()),
                    e.getValue()
                        .longValue());
                if (failed) return true;
            }
            for (Map.Entry<FluidId, Long> e : eval.outputFluids.entrySet()) {
                addOutputFluid(
                    fluidPrototypes.get(e.getKey()),
                    e.getValue()
                        .longValue());
                if (failed) return true;
            }
            sessionCompiledHits++;
            chainCompiler.recordApplied();
            return true;
        }

        private void recordCompiledStep(WorkGraph work, CenterGraph.Node node, RecipeMap<?> map, GTRecipe recipe,
            Lot lot, int times, int paid, List<CompiledChainPlan.ResourceAmount<ItemId>> stepItemInputs,
            List<CompiledChainPlan.ResourceAmount<FluidId>> stepFluidInputs) {
            if (!recordingChain || !recordingSafe) return;
            if (graphIndex != recordingGraphIndex) {
                recordingSafe = false;
                return;
            }
            long unitMult;
            if (recordingStepInputs.isEmpty()) {
                if (!lot.incoming || lot.seekingEntry || paid <= 0 || paid % times != 0) {
                    recordingSafe = false;
                    return;
                }
                recordingRootUnit = paid / times;
                recordingEntryTimes = times;
                unitMult = 1L;
            } else {
                if (lot.incoming || lot.seekingEntry || recordingEntryTimes <= 0 || times % recordingEntryTimes != 0) {
                    recordingSafe = false;
                    return;
                }
                unitMult = times / recordingEntryTimes;
            }
            boolean ordinaryBackend = CenterRecipeMemo.ordinaryLookup(map);
            boolean bufferable = recipe.getClass() == GTRecipe.class && recipe.mCanBeBuffered;
            int consumableInputSlots = 0;
            if (recipe.mInputs != null) {
                for (ItemStack in : recipe.mInputs) {
                    if (in != null && in.stackSize > 0) consumableInputSlots++;
                }
            }
            boolean multiSlot = consumableInputSlots > 1 || (recipe.mInputs != null && recipe.mInputs.length > 2)
                || (recipe.mFluidInputs != null && recipe.mFluidInputs.length > 1);
            boolean non100Input = !ordinaryInputs(recipe);
            boolean dynamicHandoff = node.isHandoff() && !node.isExplicitHandoff();

            List<CompiledChainPlan.ProbabilisticOutput<ItemId>> itemOutputs = new ArrayList<>();
            boolean terminalStep = node.next < 0 && !node.isHandoff();
            if (recipe.mOutputs != null) {
                for (int slot = 0; slot < recipe.mOutputs.length; slot++) {
                    ItemStack out = recipe.mOutputs[slot];
                    if (out == null || out.stackSize <= 0) continue;
                    int chanceBp = recipe.getOutputChance(slot);
                    if (!terminalStep && chanceBp < 10000) {
                        recordingSafe = false;
                        return;
                    }
                    boolean bonusEligible = terminalStep && slot > 0
                        && node.process.mineralYield
                        && chanceBp > 0
                        && chanceBp < 10000;
                    itemOutputs.add(
                        new CompiledChainPlan.ProbabilisticOutput<>(
                            itemKey(out),
                            out.stackSize,
                            chanceBp,
                            bonusEligible,
                            bonusEligible));
                }
            }
            List<CompiledChainPlan.ResourceAmount<FluidId>> fluidOutputs = new ArrayList<>();
            if (recipe.mFluidOutputs != null) {
                for (int i = 0; i < recipe.mFluidOutputs.length; i++) {
                    FluidStack fout = recipe.mFluidOutputs[i];
                    if (fout == null || fout.getFluid() == null || fout.amount <= 0) continue;
                    if (recipe.getFluidOutputChance(i) < 10000) {
                        recordingSafe = false;
                        return;
                    }
                    fluidOutputs.add(
                        new CompiledChainPlan.ResourceAmount<>(
                            FluidId.createNoCopy(fout.getFluid(), null, fout.tag),
                            fout.amount,
                            false));
                }
            }
            CenterModule module = node.process.module;
            double effMultiplier = compiledSet != null ? compiledSet.effectiveTimeMultiplier(module)
                : module.effectiveTimeMultiplier(acceptedCounts[module.ordinal()]);
            double stepTicks = recipe.mDuration * effMultiplier;
            double cumulativePathTicks = lot.path + stepTicks;
            long stepSteam = Math.round((double) recipe.mDuration * module.steamRate * module.energyMultiplier());
            boolean billsEu = CenterPhase2Logic.shouldBillRecipeEnergy(node.process, module.standbyEU, recipe.mEUt);
            long stepEu = billsEu
                ? Math.round((double) recipe.mDuration * Math.abs((long) recipe.mEUt) * module.energyMultiplier())
                : 0L;
            long reqTier = CenterPhase2Logic.requiredEnergyHatchTierEut(node.process, recipe.mEUt);
            recordingStepInputs.add(
                ChainCompiler.StepInput.of(
                    nodeIndex,
                    work.graph.id,
                    node.process.ordinal(),
                    module.ordinal(),
                    recipe,
                    ordinaryBackend,
                    bufferable,
                    multiSlot,
                    false,
                    non100Input,
                    lot.seekingEntry,
                    dynamicHandoff,
                    unitMult,
                    stepItemInputs,
                    stepFluidInputs,
                    itemOutputs,
                    fluidOutputs,
                    recipe.mDuration,
                    recipe.mEUt,
                    billsEu,
                    reqTier,
                    cumulativePathTicks,
                    stepSteam,
                    stepEu));
        }

        private static long ceilDivide(long numerator, long denominator) {
            return numerator / denominator + (numerator % denominator == 0 ? 0 : 1);
        }

        private static long bill(double amount) {
            if (!Double.isFinite(amount) || amount < 0 || amount >= Long.MAX_VALUE)
                throw new ArithmeticException("Center bill overflow");
            return (long) Math.ceil(amount);
        }

    }

    static boolean equal(ItemStack left, ItemStack right) {
        return left.getItem() == right.getItem() && left.getItemDamage() == right.getItemDamage()
            && ItemStack.areItemStackTagsEqual(left, right);
    }

    private static boolean anyTag(String[] tags, Pattern pattern) {
        for (String tag : tags) if (pattern.matcher(tag)
            .matches()) return true;
        return false;
    }

    static boolean isIntermediate(ItemStack item) {
        String[] tags = CenterGraph.tags(item);
        return !anyTag(tags, RAW) && anyTag(tags, FEED);
    }

    static GTRecipe findRecipe(RecipeMap<?> map, ItemStack[] items, FluidStack[] fluids, long voltage, int heat) {
        return selectRecipe(findRecipeCandidates(map, items, fluids, voltage, heat));
    }

    static GTRecipe selectRecipe(List<GTRecipe> found) {
        return found.isEmpty() || found.size() > MAX_CANDIDATES ? null : found.get(0);
    }

    static List<GTRecipe> findRecipeCandidates(RecipeMap<?> map, ItemStack[] items, FluidStack[] fluids, long voltage,
        int heat) {
        return findRecipeCandidates(null, map, items, fluids, voltage, heat);
    }

    static List<GTRecipe> findRecipeCandidates(CenterProcess process, RecipeMap<?> map, ItemStack[] items,
        FluidStack[] fluids, long voltage, int heat) {
        List<GTRecipe> found = new ArrayList<>();
        if (map == null) return found;
        map.findRecipeQuery()
            .items(items)
            .fluids(fluids)
            .voltage(voltage)
            .caching(false)
            .filter(
                r -> usableRecipe(r, heat) && CenterPhase2Logic.isRecipePermittedByEnergyTier(process, r.mEUt, voltage))
            .findAll()
            .limit(MAX_CANDIDATES + 1L)
            .forEach(found::add);
        return found;
    }

    static boolean usableRecipe(GTRecipe recipe, int heat) {
        return usableRecipeIgnoringHeat(recipe) && recipeRequiredHeat(recipe) <= heat;
    }

    static boolean usableRecipeIgnoringHeat(GTRecipe recipe) {
        return !recipe.mFakeRecipe && recipe.mEnabled
            && !recipe.mHidden
            && !recipe.getMetadataOrDefault(GTRecipeConstants.CLEANROOM, false)
            && !recipe.getMetadataOrDefault(GTRecipeConstants.LOW_GRAVITY, false)
            && ordinaryInputs(recipe);
    }

    static int recipeRequiredHeat(GTRecipe recipe) {
        return recipe == null ? 0 : recipe.getMetadataOrDefault(GTRecipeConstants.COIL_HEAT, 0);
    }

    private static GTRecipe findWithoutAuxFluidStock(RecipeMap<?> map, CenterGraph graph, int stepIndex,
        ItemStack[] items, FluidStack primaryFluid, long voltage, int heat) {
        if (map == null || primaryFluid == null || primaryFluid.getFluid() == null) return null;
        for (GTRecipe recipe : map.getAllRecipes()) {
            if (recipe.mFluidInputs == null || recipe.mFluidInputs.length < 2
                || recipe.mEUt > voltage * map.getAmperage()
                || !usableRecipe(recipe, heat)) continue;
            boolean usesPrimary = false;
            boolean accepted = true;
            for (FluidStack fluid : recipe.mFluidInputs) {
                if (fluid == null) continue;
                if (fluid.isFluidEqual(primaryFluid)) {
                    usesPrimary = true;
                } else if (!graph.acceptsAuxiliary(stepIndex, fluid)) {
                    accepted = false;
                    break;
                }
            }
            if (!usesPrimary || !accepted) continue;
            FluidStack[] fluids = virtualFluids(recipe, 1);
            if (!recipe.isRecipeInputEqual(false, false, 1, fluids, items)) continue;
            return recipe;
        }
        return null;
    }

    private static GTRecipe findWithoutFluidStock(RecipeMap<?> map, CenterGraph graph, int stepIndex, ItemStack[] items,
        long voltage, int heat) {
        if (map == null || items.length == 0 || !map.containsInput(items[0])) return null;
        for (GTRecipe recipe : map.getAllRecipes()) {
            if (recipe.mFluidInputs.length == 0 || recipe.mEUt > voltage * map.getAmperage()
                || !usableRecipe(recipe, heat)) continue;
            boolean accepted = true;
            for (FluidStack fluid : recipe.mFluidInputs) {
                if (fluid != null && !graph.acceptsAuxiliary(stepIndex, fluid)) {
                    accepted = false;
                    break;
                }
            }
            if (!accepted) continue;
            FluidStack[] fluids = virtualFluids(recipe, 1);
            if (!recipe.isRecipeInputEqual(false, false, 1, fluids, items)) continue;
            ItemStack[] sample = java.util.Arrays.stream(items)
                .map(ItemStack::copy)
                .toArray(ItemStack[]::new);
            if (recipe.isRecipeInputEqual(true, false, 1, fluids, sample) && sample[0].stackSize < items[0].stackSize)
                return recipe;
        }
        return null;
    }

    private static FluidStack[] virtualFluids(GTRecipe recipe, int limit) {
        List<FluidStack> fluids = new ArrayList<>();
        for (FluidStack fluid : recipe.mFluidInputs) if (fluid != null) mergeFluid(
            fluids,
            fluid,
            (int) Math.min(Integer.MAX_VALUE / recipe.mFluidInputs.length, (long) fluid.amount * limit));
        return fluids.toArray(new FluidStack[0]);
    }

    static long recipeVoltage(CenterProcess process, int tier, long suppliedVoltage) {
        return CenterPhase2Logic.effectiveRecipeVoltage(process, suppliedVoltage);
    }

    private static boolean ordinaryInputs(GTRecipe recipe) {
        if (recipe.mInputChances != null) for (int chance : recipe.mInputChances) if (chance != 10000) return false;
        if (recipe.mFluidInputChances != null)
            for (int chance : recipe.mFluidInputChances) if (chance != 10000) return false;
        return true;
    }

    static ItemId itemKey(ItemStack stack) {
        return ItemId.createNoCopy(stack.getItem(), stack.getItemDamage(), stack.getTagCompound());
    }

    private static void merge(Map<ItemId, ItemStack> stacks, ItemStack item, int amount) {
        ItemId key = itemKey(item);
        ItemStack prior = stacks.get(key);
        if (prior != null) {
            prior.stackSize = Math.addExact(prior.stackSize, amount);
            return;
        }
        ItemStack copy = item.copy();
        copy.stackSize = amount;
        stacks.put(key, copy);
    }

    private static void mergeFluid(List<FluidStack> stacks, FluidStack item, int amount) {
        for (FluidStack stack : stacks) if (stack.isFluidEqual(item)) {
            int moved = Math.min(Integer.MAX_VALUE - stack.amount, amount);
            stack.amount += moved;
            amount -= moved;
            if (amount == 0) return;
        }
        FluidStack copy = item.copy();
        copy.amount = amount;
        stacks.add(copy);
    }

    private static boolean useFluid(List<FluidStack> stacks, FluidStack item, int amount) {
        int remaining = amount;
        for (FluidStack stack : stacks) if (stack.isFluidEqual(item)) {
            if (stack.amount >= remaining) {
                remaining = 0;
                break;
            }
            remaining -= stack.amount;
        }
        if (remaining != 0) return false;
        for (FluidStack stack : stacks) if (stack.isFluidEqual(item)) {
            int used = Math.min(amount, stack.amount);
            stack.amount -= used;
            amount -= used;
            if (amount == 0) break;
        }
        return true;
    }
}
