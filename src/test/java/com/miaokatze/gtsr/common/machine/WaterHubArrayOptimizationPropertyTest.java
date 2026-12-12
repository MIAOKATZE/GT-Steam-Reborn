// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import net.jqwik.api.constraints.Size;

import com.miaokatze.gtsr.common.machine.base.HubArrayOptSupport;

/**
 * Pure-Java property-based tests guarding Opt-1..Opt-6 invariants for {@code MTEHubArrayBase},
 * {@code MTEWaterHubArray}, {@code MTESteamHubArray}, and {@code MTEWaterHubOutputHatch}.
 */
class WaterHubArrayOptimizationPropertyTest {

    // Channel order: BRONZE(1), STEEL(2), TUNGSTEN_STEEL(3), ALUMINIUM(4), STAINLESS_STEEL(5), TITANIUM(6)
    private static final long[] WATER_PER_UNIT = { 1_280_000L, 5_120_000L, 20_480_000L, 7_680_000L, 10_240_000L,
        15_360_000L };
    private static final long[] STEAM_PER_UNIT = { 320_000_000L, 1_280_000_000L, 20_480_000_000L, 2_560_000_000L,
        5_120_000_000L, 10_240_000_000L };

    private static final class SimHatch {

        final int id;
        Object controller;

        SimHatch(int id) {
            this.id = id;
        }
    }

    private static final class SimLayerDelta {

        final boolean succeeds;
        final int casingTier;
        final int pipeTier;
        final int frameTier;
        final int casingDelta;
        final int unitChannel;
        final int unitDelta;
        final int inputHatchesAdded;
        final int outputHatchesAdded;

        SimLayerDelta(boolean succeeds, int casingTier, int pipeTier, int frameTier, int casingDelta, int unitChannel,
            int unitDelta, int inputHatchesAdded, int outputHatchesAdded) {
            this.succeeds = succeeds;
            this.casingTier = casingTier;
            this.pipeTier = pipeTier;
            this.frameTier = frameTier;
            this.casingDelta = casingDelta;
            this.unitChannel = unitChannel;
            this.unitDelta = unitDelta;
            this.inputHatchesAdded = inputHatchesAdded;
            this.outputHatchesAdded = outputHatchesAdded;
        }
    }

    private static final class SimProbeState {

        final Object controllerToken = new Object();
        int casingTier = 1;
        int pipeTier = 1;
        int frameTier = 1;
        int casingAmount = 12;
        int stackCount = 0;
        final int[] unitCounts = new int[6];
        final List<SimHatch> inputHatches = new ArrayList<>();
        final List<SimHatch> outputHatches = new ArrayList<>();
        final List<SimHatch> allHatches = new ArrayList<>();

        SimHatch attachNew(List<SimHatch> target, int id) {
            SimHatch h = new SimHatch(id);
            h.controller = controllerToken;
            target.add(h);
            allHatches.add(h);
            return h;
        }

        void applyLayer(SimLayerDelta layer, int layerIdx) {
            casingTier = layer.casingTier;
            pipeTier = layer.pipeTier;
            frameTier = layer.frameTier;
            casingAmount += layer.casingDelta;
            unitCounts[layer.unitChannel] += layer.unitDelta;
            for (int k = 0; k < layer.inputHatchesAdded; k++) {
                attachNew(inputHatches, layerIdx * 100 + k);
            }
            for (int k = 0; k < layer.outputHatchesAdded; k++) {
                attachNew(outputHatches, layerIdx * 100 + 50 + k);
            }
        }
    }

    @Provide
    Arbitrary<SimLayerDelta> layerDeltas() {
        return Combinators.combine(
            Arbitraries.of(true, true, true, false),
            Arbitraries.integers()
                .between(1, 6),
            Arbitraries.integers()
                .between(1, 6),
            Arbitraries.integers()
                .between(1, 6),
            Arbitraries.integers()
                .between(0, 8),
            Arbitraries.integers()
                .between(0, 5),
            Arbitraries.integers()
                .between(0, 9),
            Arbitraries.integers()
                .between(0, 3))
            .flatAs(
                (ok, ct, pt, ft, cd, ch, ud, inH) -> Arbitraries.integers()
                    .between(0, 3)
                    .map(outH -> new SimLayerDelta(ok, ct, pt, ft, cd, ch, ud, inH, outH)));
    }

    @Provide
    Arbitrary<List<SimLayerDelta>> layerLists() {
        return layerDeltas().list()
            .ofMinSize(1)
            .ofMaxSize(12);
    }

    // I1: Transactional layer-probe rollback matches legacy recheckAcceptedLayers + detaches failed-layer hatches
    @Property(tries = 200)
    void transactionalProbeRollbackMatchesLegacyRecheck(@ForAll("layerLists") List<SimLayerDelta> layers) {
        // Transactional path
        SimProbeState tx = new SimProbeState();
        int[] scratchUnits = new int[6];
        for (int i = 0; i < layers.size(); i++) {
            SimLayerDelta layer = layers.get(i);
            int prevCT = tx.casingTier;
            int prevPT = tx.pipeTier;
            int prevFT = tx.frameTier;
            int prevCasing = tx.casingAmount;
            int prevIn = tx.inputHatches.size();
            int prevOut = tx.outputHatches.size();
            System.arraycopy(tx.unitCounts, 0, scratchUnits, 0, 6);

            tx.applyLayer(layer, i);
            if (!layer.succeeds) {
                tx.casingTier = prevCT;
                tx.pipeTier = prevPT;
                tx.frameTier = prevFT;
                tx.casingAmount = prevCasing;
                System.arraycopy(scratchUnits, 0, tx.unitCounts, 0, 6);
                for (int k = tx.inputHatches.size() - 1; k >= prevIn; k--) {
                    SimHatch h = tx.inputHatches.remove(k);
                    if (h.controller == tx.controllerToken) h.controller = null;
                }
                for (int k = tx.outputHatches.size() - 1; k >= prevOut; k--) {
                    SimHatch h = tx.outputHatches.remove(k);
                    if (h.controller == tx.controllerToken) h.controller = null;
                }
                break;
            }
            tx.stackCount++;
        }

        // Legacy recheck path: replay only accepted layers [0 .. acceptedCount)
        SimProbeState legacy = new SimProbeState();
        int accepted = 0;
        for (SimLayerDelta layer : layers) {
            if (!layer.succeeds) break;
            accepted++;
        }
        for (int i = 0; i < accepted; i++) {
            legacy.applyLayer(layers.get(i), i);
            legacy.stackCount++;
        }

        assertEquals(legacy.stackCount, tx.stackCount);
        assertEquals(legacy.casingTier, tx.casingTier);
        assertEquals(legacy.pipeTier, tx.pipeTier);
        assertEquals(legacy.frameTier, tx.frameTier);
        assertEquals(legacy.casingAmount, tx.casingAmount);
        assertArrayEquals(legacy.unitCounts, tx.unitCounts);
        assertEquals(legacy.inputHatches.size(), tx.inputHatches.size());
        assertEquals(legacy.outputHatches.size(), tx.outputHatches.size());
        for (SimHatch h : tx.allHatches) {
            boolean inAccepted = tx.inputHatches.contains(h) || tx.outputHatches.contains(h);
            if (inAccepted) {
                assertEquals(tx.controllerToken, h.controller, "Accepted hatch must stay attached");
            } else {
                assertNull(h.controller, "Failed-layer hatch must have controller detached");
            }
        }
    }

    @Property(tries = 200)
    void diffGatedStructureUpdateFiresOnlyOnInitialOrDelta(@ForAll boolean hasCompleted, @ForAll boolean prevFormed,
        @ForAll boolean newFormed, @ForAll @IntRange(min = -1, max = 6) int prevTier,
        @ForAll @IntRange(min = -1, max = 6) int newTier, @ForAll @IntRange(min = 0, max = 30) int prevStacks,
        @ForAll @IntRange(min = 0, max = 30) int newStacks, @ForAll @IntRange(min = 0, max = 270) int prevUnits,
        @ForAll @IntRange(min = 0, max = 270) int newUnits) {
        boolean actual = HubArrayOptSupport.shouldIssueStructureUpdate(
            hasCompleted,
            prevFormed,
            newFormed,
            prevTier,
            newTier,
            prevStacks,
            newStacks,
            prevUnits,
            newUnits);
        boolean expected = !hasCompleted || prevFormed != newFormed
            || prevTier != newTier
            || prevStacks != newStacks
            || prevUnits != newUnits;
        assertEquals(expected, actual);
    }

    // I2: Cached capacity & chip multiplier coherence across all unitCounts[0..5], setTier in [1..6], hot-swapped chips
    @Property(tries = 200)
    void cachedCapacityAndChipMultiplierStayCoherent(
        @ForAll @Size(value = 6) List<@IntRange(min = 0, max = 50) Integer> countsList,
        @ForAll @IntRange(min = 1, max = 6) int setTier, @ForAll boolean isWater,
        @ForAll @IntRange(min = 0, max = 2) int initialChip, @ForAll @IntRange(min = 0, max = 2) int swappedChip) {
        long[] perUnit = isWater ? WATER_PER_UNIT : STEAM_PER_UNIT;
        int[] counts = new int[6];
        long expectedBase = 0L;
        for (int i = 0; i < 6; i++) {
            counts[i] = countsList.get(i);
            expectedBase += counts[i] * perUnit[i];
        }

        long cachedBase = HubArrayOptSupport.computeBaseCapacity(counts, perUnit);
        assertEquals(expectedBase, cachedBase);

        for (int chip : new int[] { initialChip, swappedChip }) {
            boolean hasHubChip = chip == 1;
            boolean hasReinforcedChip = chip == 2;
            long expectedTotal = (setTier == HubArrayOptSupport.TUNGSTEN_STEEL_CHANNEL && hasReinforcedChip)
                ? expectedBase * 20L
                : (hasHubChip ? expectedBase * 5L : expectedBase);
            long actualTotal = HubArrayOptSupport
                .applyChipMultiplier(cachedBase, setTier, hasHubChip, hasReinforcedChip);
            assertEquals(expectedTotal, actualTotal);
        }
    }

    // I3: Fluid reference & string lock bijection and fill/drain conservation
    private static final class SimFluid {

        final String name;

        SimFluid(String name) {
            this.name = name;
        }
    }

    private static final class SimWaterLock {

        final Map<String, SimFluid> registry;
        final long capacity;
        long stored;
        String storedFluidType;
        SimFluid storedFluid;

        SimWaterLock(Map<String, SimFluid> registry, long capacity) {
            this.registry = registry;
            this.capacity = capacity;
        }

        void setStoredFluid(SimFluid f) {
            if (f == null) {
                storedFluid = null;
                storedFluidType = null;
            } else {
                storedFluid = f;
                storedFluidType = f.name;
            }
        }

        SimFluid resolveStoredFluid() {
            if (storedFluidType == null) {
                storedFluid = null;
                return null;
            }
            if (storedFluid == null || !storedFluidType.equals(storedFluid.name)) {
                storedFluid = registry.get(storedFluidType);
            }
            return storedFluid;
        }

        int fill(SimFluid incoming, int amount) {
            if (incoming == null || amount <= 0) return 0;
            if (storedFluidType != null && !storedFluidType.equals(incoming.name)) return 0;
            int toAccept = (int) Math.min(amount, Math.max(0L, capacity - stored));
            if (toAccept > 0) {
                if (storedFluidType == null) setStoredFluid(incoming);
                stored += toAccept;
            }
            return toAccept;
        }

        int drain(int maxDrain) {
            if (maxDrain <= 0 || stored <= 0 || storedFluidType == null) return 0;
            int toDrain = (int) Math.min(maxDrain, stored);
            SimFluid f = resolveStoredFluid();
            if (f == null) return 0;
            stored -= toDrain;
            if (stored <= 0) setStoredFluid(null);
            return toDrain;
        }

        void assertBijection() {
            if (stored == 0L) {
                assertNull(storedFluidType);
                assertNull(storedFluid);
            } else {
                assertNotNull(storedFluidType);
                assertNotNull(storedFluid);
                assertEquals(storedFluidType, storedFluid.name);
            }
        }
    }

    @Property(tries = 200)
    void fluidLockBijectionAndConservationHoldAcrossOps(@ForAll @LongRange(min = 100, max = 100_000) long capacity,
        @ForAll @Size(min = 1, max = 30) List<@IntRange(min = -5000, max = 5000) Integer> deltas,
        @ForAll @Size(min = 30, max = 30) List<@IntRange(min = 0, max = 2) Integer> fluidChoices) {
        SimFluid[] fluids = { new SimFluid("water"), new SimFluid("distilledwater"), new SimFluid("lava") };
        Map<String, SimFluid> reg = new HashMap<>();
        for (SimFluid f : fluids) reg.put(f.name, f);

        SimWaterLock lock = new SimWaterLock(reg, capacity);
        long totalFilled = 0L;
        long totalDrained = 0L;

        for (int i = 0; i < deltas.size(); i++) {
            int d = deltas.get(i);
            if (d > 0) {
                totalFilled += lock.fill(fluids[fluidChoices.get(i)], d);
            } else if (d < 0) {
                totalDrained += lock.drain(-d);
            }
            lock.assertBijection();
            assertEquals(totalFilled - totalDrained, lock.stored, "Fluid volume must be conserved");
            assertTrue(lock.stored >= 0L && lock.stored <= capacity);
        }
    }

    // I4: Overflow output 90% threshold monotonicity
    @Property(tries = 200)
    void overflowThresholdIsMonotonicAndExact(@ForAll @LongRange(min = 0, max = 1_000_000_000_000L) long capacity,
        @ForAll @LongRange(min = 0, max = 1_000_000_000_000L) long storedA,
        @ForAll @LongRange(min = 0, max = 1_000_000_000_000L) long storedB) {
        long lo = Math.min(storedA, storedB);
        long hi = Math.max(storedA, storedB);
        long threshold = HubArrayOptSupport.computeOverflowThreshold(capacity);
        assertEquals((long) (capacity * 0.9), threshold);

        boolean canLoOverflow = HubArrayOptSupport.canAutoOutput(lo, threshold, true);
        boolean canHiOverflow = HubArrayOptSupport.canAutoOutput(hi, threshold, true);
        if (canLoOverflow) {
            assertTrue(canHiOverflow, "Overflow eligibility must be monotonic in stored amount");
        }
        assertEquals(lo > 0L, HubArrayOptSupport.canAutoOutput(lo, threshold, false));
        assertFalse(HubArrayOptSupport.canAutoOutput(0L, threshold, true));
        assertFalse(HubArrayOptSupport.canAutoOutput(0L, threshold, false));
    }

    // I5: Lazy invalidNodes prune equivalence vs eager prune (preserving unloaded-chunk nodes and ordering)
    private static final class SimBoundNode {

        final int id;
        final boolean chunkLoaded;
        final boolean valid;

        SimBoundNode(int id, boolean chunkLoaded, boolean valid) {
            this.id = id;
            this.chunkLoaded = chunkLoaded;
            this.valid = valid;
        }

        boolean shouldPrune() {
            // Unloaded chunks are never pruned; only loaded-and-invalid entries are removed.
            return chunkLoaded && !valid;
        }
    }

    @Provide
    Arbitrary<List<SimBoundNode>> boundNodeLists() {
        Arbitrary<Boolean> bools = Arbitraries.of(true, false);
        return Combinators.combine(bools, bools)
            .as((loaded, valid) -> new boolean[] { loaded, valid })
            .list()
            .ofMinSize(0)
            .ofMaxSize(25)
            .map(flags -> {
                List<SimBoundNode> list = new ArrayList<>(flags.size());
                for (int i = 0; i < flags.size(); i++) {
                    list.add(new SimBoundNode(i, flags.get(i)[0], flags.get(i)[1]));
                }
                return list;
            });
    }

    @Property(tries = 200)
    void lazyPruneMatchesEagerPruneAndPreservesUnloadedNodes(@ForAll("boundNodeLists") List<SimBoundNode> source) {
        List<SimBoundNode> lazy = new ArrayList<>(source);
        List<SimBoundNode> eager = new ArrayList<>(source);

        int pruned = HubArrayOptSupport.pruneMatchingLazy(lazy, SimBoundNode::shouldPrune);

        List<SimBoundNode> eagerInvalid = new ArrayList<>();
        for (SimBoundNode n : eager) {
            if (n.shouldPrune()) eagerInvalid.add(n);
        }
        eager.removeAll(eagerInvalid);

        assertEquals(eagerInvalid.size(), pruned);
        assertEquals(eager, lazy, "Surviving nodes and their exact order must match eager prune");
        for (SimBoundNode n : source) {
            if (!n.chunkLoaded) {
                assertTrue(lazy.contains(n), "Unloaded-chunk nodes must never be pruned");
            }
        }
    }
}
