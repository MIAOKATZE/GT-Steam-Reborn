// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/** Single ignition contract; provisional balance values live here for both runtime and recipe displays. */
public final class CriticalStellarPolicy {

    /** The hot-star ledger and its fuel receipts are unchanged. Only new fusion batches use pooled billing. */
    public static final int VERSION = 4, BATCH_VERSION = 5, MAX_PARALLEL = 65_536;
    public static final int DURATION_TICKS = 400;
    public static final long IGNITION_EU = 10_000_000_000_000L;
    public static final long IGNITION_HELIUM3_L = 50_000_000L;
    public static final long SUSTAIN_EUT = 1_000_000L, SUSTAIN_HELIUM3_L_PER_TICK = 100L;
    public static final long MKV_STARTUP = 20_480_000_000L;

    private CriticalStellarPolicy() {}

    /** One curve for the server, the terminal and the tooltip. The standing charge is never discounted. */
    public static double saving(double parallel) {
        if (!(parallel > 0)) return 0;
        if (parallel >= MAX_PARALLEL) return .5;
        return .5 * Math.log1p(48 * parallel / MAX_PARALLEL) / Math.log(49);
    }

    public static long discountedEuPerTick(long raw, int parallel) {
        if (raw < 0 || parallel < 0 || parallel > MAX_PARALLEL) throw new IllegalArgumentException("fusion bill");
        return (long) Math.ceil(raw * (1 - saving(parallel)));
    }

    /** Same passes as GT's doCheckRecipe: unpainted inputs are shared, never a separate extra pass. */
    static <T> int fusionColors(List<T> hatches, ToIntFunction<T> color) {
        int mask = 0;
        for (T hatch : hatches) {
            int dye = color.applyAsInt(hatch);
            if (dye >= 0 && dye < 16) mask |= 1 << dye;
        }
        return mask == 0 ? 1 : mask;
    }

    public static <T> List<T> fusionInputs(List<T> hatches, ToIntFunction<T> color, int group) {
        List<T> selected = new ArrayList<>();
        for (T hatch : hatches) {
            int dye = color.applyAsInt(hatch);
            if (dye == -1 || dye == group) selected.add(hatch);
        }
        return selected;
    }

    public static boolean nativeCapability(long threshold, long nativeEut, long mkVVoltage) {
        return threshold >= 0 && threshold <= MKV_STARTUP && nativeEut >= 0 && nativeEut <= mkVVoltage;
    }

    public static int duration(int nativeTicks) {
        if (nativeTicks <= 0) throw new IllegalArgumentException("nativeTicks");
        return DURATION_TICKS;
    }

    /** Frozen v2 billing, retained only for in-flight batches saved before the duration policy changed. */
    public static long runEuPerTick(long nativeEuPerTick, int parallel) {
        return runEuPerTick(nativeEuPerTick, 400, parallel);
    }

    public static long runEuPerTick(long nativeEuPerTick, int nativeTicks, int parallel) {
        if (parallel < 1 || parallel > MAX_PARALLEL) throw new IllegalArgumentException("parallel");
        if (nativeEuPerTick < 0) throw new IllegalArgumentException("nativeEuPerTick");
        if (nativeTicks <= 0) throw new IllegalArgumentException("nativeTicks");
        // Remaining fraction = clamp(nativeTicks / 8000, 0.001, 0.10). Round the actual sum once.
        long factor = (long) parallel * Math.min(800, Math.max(8, nativeTicks));
        // Split before multiplying. The remainder term fits even at MAX_PARALLEL, without BigInteger
        // allocation on every capacity probe. An unrepresentable final charge still fails exactly.
        long whole = Math.multiplyExact(nativeEuPerTick / 8000, factor);
        return Math.addExact(whole, (nativeEuPerTick % 8000 * factor + 7999) / 8000);
    }

    public static int powerLimitedParallel(long power, long nativeEuPerTick, int maximum) {
        return powerLimitedParallel(power, nativeEuPerTick, 400, maximum);
    }

    public static int powerLimitedParallel(long power, long nativeEuPerTick, int nativeTicks, int maximum) {
        int low = 0, high = Math.min(MAX_PARALLEL, Math.max(0, maximum));
        while (low < high) {
            int middle = low + (high - low + 1) / 2;
            if (runEuPerTick(nativeEuPerTick, nativeTicks, middle) <= power) low = middle;
            else high = middle - 1;
        }
        return low;
    }

    /** Sustain was already charged from the shared tick cap. Fusion receives only the real remainder. */
    public static long processingPowerBudget(long remainingPower, long tickCap, boolean sustainPaid) {
        if (!sustainPaid || remainingPower < 0 || tickCap <= 0) return 0;
        return Math.min(tickCap, remainingPower);
    }
}
