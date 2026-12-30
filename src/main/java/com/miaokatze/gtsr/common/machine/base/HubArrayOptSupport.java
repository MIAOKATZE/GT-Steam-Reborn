// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Pure-Java optimization helpers shared by {@link MTEHubArrayBase} and its subclasses.
 * Intentionally free of Minecraft/GregTech references so property tests can exercise them without {@code <clinit>}.
 */
public final class HubArrayOptSupport {

    /** Stable channel code for tungsten steel (the only tier that activates the reinforced singularity chip). */
    public static final int TUNGSTEN_STEEL_CHANNEL = 3;

    private HubArrayOptSupport() {}

    public static boolean shouldIssueStructureUpdate(boolean hasCompletedCheck, boolean prevFormed, boolean newFormed,
        int prevSetTier, int newSetTier, int prevStackCount, int newStackCount, int prevTotalUnits, int newTotalUnits) {
        return !hasCompletedCheck || prevFormed != newFormed
            || prevSetTier != newSetTier
            || prevStackCount != newStackCount
            || prevTotalUnits != newTotalUnits;
    }

    public static long computeBaseCapacity(int[] unitCounts, long[] perUnitCapacities) {
        long total = 0L;
        int n = Math.min(unitCounts.length, perUnitCapacities.length);
        for (int i = 0; i < n; i++) {
            int count = unitCounts[i];
            if (count > 0) {
                total += count * perUnitCapacities[i];
            }
        }
        return total;
    }

    public static long applyChipMultiplier(long baseCapacity, int setTier, boolean hasHubChip,
        boolean hasReinforcedChip) {
        if (setTier == TUNGSTEN_STEEL_CHANNEL && hasReinforcedChip) {
            return baseCapacity * 20L;
        }
        return hasHubChip ? baseCapacity * 5L : baseCapacity;
    }

    public static long computeOverflowThreshold(long totalCapacity) {
        return (long) (totalCapacity * 0.9);
    }

    public static boolean canAutoOutput(long stored, long overflowThreshold, boolean isOverflowHatch) {
        if (stored <= 0L) return false;
        return !isOverflowHatch || stored >= overflowThreshold;
    }

    /**
     * Lazy-allocating invalid-node pruner: allocates a removal list only when at least one element matches
     * {@code shouldPrune}. Preserves order of surviving elements and returns the number of pruned entries.
     */
    public static <T> int pruneMatchingLazy(List<T> items, Predicate<T> shouldPrune) {
        if (items.isEmpty()) return 0;
        ArrayList<T> toRemove = null;
        for (int i = 0, n = items.size(); i < n; i++) {
            T item = items.get(i);
            if (shouldPrune.test(item)) {
                if (toRemove == null) toRemove = new ArrayList<>();
                toRemove.add(item);
            }
        }
        if (toRemove == null) return 0;
        items.removeAll(toRemove);
        return toRemove.size();
    }
}
