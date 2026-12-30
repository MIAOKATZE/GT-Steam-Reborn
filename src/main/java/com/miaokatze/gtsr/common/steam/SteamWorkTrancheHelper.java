// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.steam;

/**
 * Pure-Java tranche pre-payment and cache-validity helper used exclusively by
 * {@link com.miaokatze.gtsr.mixin.MTESteamMultiBaseMixin} and
 * {@link com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess}.
 * <p>
 * Has zero Minecraft/GregTech {@code <clinit>} dependencies so property-based tests can exercise the
 * exact production arithmetic directly.
 */
public final class SteamWorkTrancheHelper {

    /** Number of running ticks pre-paid per tranche (1 second at 20 TPS). */
    public static final int TRANCHE_TICKS = 20;

    private SteamWorkTrancheHelper() {}

    /** Ceiling division of {@code max(0, work - currentCredit)} by {@code divisor}. */
    public static long requiredLitres(long currentCredit, long work, int divisor) {
        if (work <= 0 || divisor <= 0) return 0L;
        long unpaid = Math.max(0L, work - Math.max(0L, currentCredit));
        return unpaid / divisor + (unpaid % divisor == 0L ? 0L : 1L);
    }

    /**
     * Computes the workMillis window covered by a single tranche, never exceeding {@code remainingMillis}.
     */
    public static long computeTrancheWorkMillis(long remainingMillis, int firstAdvanceMillis, long stepMillis,
        int maxTrancheTicks) {
        if (remainingMillis <= 0L || firstAdvanceMillis <= 0) return 0L;
        if (maxTrancheTicks <= 1 || stepMillis <= 0L || remainingMillis <= firstAdvanceMillis) {
            return Math.min(remainingMillis, firstAdvanceMillis);
        }
        long extraTicks = maxTrancheTicks - 1L;
        if (extraTicks > (Long.MAX_VALUE - firstAdvanceMillis) / stepMillis) {
            return remainingMillis;
        }
        return Math.min(remainingMillis, firstAdvanceMillis + extraTicks * stepMillis);
    }

    /**
     * Computes the target fluid litres to probe/pay for the current tranche.
     * Falls back to the exact single-tick requirement when {@code allowMultiTick} is false or on overflow.
     */
    public static long computeTrancheTargetLitres(long currentCredit, long perBaseTick, long remainingMillis,
        int firstAdvanceMillis, long stepMillis, int divisor, boolean allowMultiTick) {
        if (perBaseTick <= 0L || firstAdvanceMillis <= 0 || divisor <= 0) return 0L;
        if (perBaseTick > Long.MAX_VALUE / firstAdvanceMillis) return Long.MAX_VALUE;
        long singleWork = perBaseTick * firstAdvanceMillis;
        long singleNeeded = requiredLitres(currentCredit, singleWork, divisor);
        if (!allowMultiTick || singleNeeded == 0L || remainingMillis <= firstAdvanceMillis) {
            return singleNeeded;
        }
        long trancheMillis = computeTrancheWorkMillis(remainingMillis, firstAdvanceMillis, stepMillis, TRANCHE_TICKS);
        if (trancheMillis <= firstAdvanceMillis || perBaseTick > Long.MAX_VALUE / trancheMillis) {
            return singleNeeded;
        }
        long trancheWork = perBaseTick * trancheMillis;
        long trancheNeeded = requiredLitres(currentCredit, trancheWork, divisor);
        if (trancheNeeded > Integer.MAX_VALUE) {
            return singleNeeded;
        }
        return Math.max(singleNeeded, trancheNeeded);
    }

    /**
     * Given {@code availableLitres} probed from steam sources, returns the exact fluid litres to debit:
     * <ul>
     * <li>{@code 0} if {@code availableLitres < singleTickNeeded} (exact starvation tick preserved).</li>
     * <li>{@code trancheTargetLitres} if {@code availableLitres >= trancheTargetLitres} (full tranche).</li>
     * <li>Otherwise, the exact litres required for the maximum whole-tick prefix affordable by
     * {@code availableLitres}, leaving any sub-tick remainder untouched in the hatch.</li>
     * </ul>
     */
    public static long computeAffordablePayLitres(long availableLitres, long singleTickNeeded, long trancheTargetLitres,
        long currentCredit, long perBaseTick, long remainingMillis, int firstAdvanceMillis, long stepMillis,
        int divisor) {
        if (singleTickNeeded <= 0L) return 0L;
        if (availableLitres < singleTickNeeded) return 0L;
        if (availableLitres >= trancheTargetLitres || stepMillis <= 0L || perBaseTick <= 0L || divisor <= 0) {
            return Math.min(availableLitres, trancheTargetLitres);
        }
        if (perBaseTick > Long.MAX_VALUE / firstAdvanceMillis || perBaseTick > Long.MAX_VALUE / stepMillis) {
            return singleTickNeeded;
        }
        long credit0 = Math.max(0L, currentCredit);
        long addedWork = availableLitres > Long.MAX_VALUE / divisor ? Long.MAX_VALUE : availableLitres * divisor;
        long totalBudget = credit0 > Long.MAX_VALUE - addedWork ? Long.MAX_VALUE : credit0 + addedWork;
        long firstWork = perBaseTick * firstAdvanceMillis;
        if (totalBudget < firstWork) {
            return singleTickNeeded;
        }
        long stepWork = perBaseTick * stepMillis;
        long extraTicks = (totalBudget - firstWork) / stepWork;
        long maxExtraMillis = Math.max(0L, remainingMillis - firstAdvanceMillis);
        long coveredExtraMillis = extraTicks > maxExtraMillis / stepMillis ? maxExtraMillis : extraTicks * stepMillis;
        long coveredMillis = firstAdvanceMillis + coveredExtraMillis;
        if (perBaseTick > Long.MAX_VALUE / coveredMillis) {
            return singleTickNeeded;
        }
        long pay = requiredLitres(credit0, perBaseTick * coveredMillis, divisor);
        return Math.max(singleTickNeeded, Math.min(availableLitres, pay));
    }

    /** Returns true when the zero-alloc single-hatch fast path applies. */
    public static boolean shouldUseSingleHatchFastPath(int hatchCount, int dualCount) {
        return hatchCount == 1 && dualCount == 0;
    }

    /** Returns true when a cached working hatch/fuel reference remains valid for reuse. */
    public static boolean isWorkingHatchCacheValid(boolean hasCachedHatch, boolean hatchValid, boolean structureChanged,
        boolean paymentMissed, boolean fuelMatches) {
        return hasCachedHatch && hatchValid && !structureChanged && !paymentMissed && fuelMatches;
    }
}
