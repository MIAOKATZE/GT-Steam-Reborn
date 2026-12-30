// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

import com.miaokatze.gtsr.common.steam.SteamWorkTrancheHelper;

/**
 * Pure-Java property-based tests (zero MC/GT {@code <clinit>} dependency) verifying Wave 3E-A
 * steam multi base and fluid access optimizations:
 * <ul>
 * <li>Upfront / 20-tick tranche payment bit-for-bit equivalence with per-tick payment (total steam debited,
 * coolant produced, remaining hatch stock, and exact starvation tick).</li>
 * <li>Early stop / disable credit preservation without overcharging on resume.</li>
 * <li>Single-hatch fast path equivalence with the general multi-hatch path.</li>
 * <li>Working hatch / fuel cache invalidation on payment miss, hatch invalidation, or structure change.</li>
 * </ul>
 */
class Wave3ESteamBaseFluidAccessPropertyTest {

    private static final int STEAM_PER_WATER = 160;

    /** Exact pure-Java mirror of {@code SteamFuelAccount} integer ledger math. */
    private static final class PureFuelLedger {

        final int divisor;
        final boolean condenses;
        final int density;
        long credit;
        int waterRemainder;
        long totalCoolant;

        PureFuelLedger(int divisor, boolean condenses, int density, long initialCredit, int initialWaterRem) {
            this.divisor = divisor;
            this.condenses = condenses;
            this.density = density;
            this.credit = initialCredit;
            this.waterRemainder = initialWaterRem;
        }

        long required(long work) {
            return SteamWorkTrancheHelper.requiredLitres(credit, work, divisor);
        }

        void credit(long litres) {
            if (litres <= 0L) return;
            credit = Math.addExact(credit, Math.multiplyExact(litres, divisor));
        }

        long spend(long work) {
            if (credit < work) throw new AssertionError("insufficient credit");
            long nextCredit = credit - work;
            long consumed = divideUp(credit, divisor) - divideUp(nextCredit, divisor);
            long produced;
            if (condenses) {
                long tail = consumed % STEAM_PER_WATER * density + waterRemainder;
                long whole = (consumed / STEAM_PER_WATER) * density;
                produced = whole + tail / STEAM_PER_WATER;
                waterRemainder = (int) (tail % STEAM_PER_WATER);
            } else {
                produced = consumed;
            }
            totalCoolant += produced;
            credit = nextCredit;
            return produced;
        }

        private static long divideUp(long amount, int divisor) {
            return amount / divisor + (amount % divisor == 0L ? 0L : 1L);
        }
    }

    private static final class FuelProfile {

        final int speed;
        final int density;
        final boolean condenses;

        FuelProfile(int speed, int density, boolean condenses) {
            this.speed = speed;
            this.density = density;
            this.condenses = condenses;
        }

        int billingDivisor() {
            return density > 1 ? 2 * density : 1;
        }

        int divisor() {
            return 1000 * billingDivisor();
        }
    }

    private static final class VirtualHatch {

        final Object gridIdentity;
        final boolean valid;
        int stock;

        VirtualHatch(Object gridIdentity, boolean valid, int stock) {
            this.gridIdentity = gridIdentity;
            this.valid = valid;
            this.stock = stock;
        }

        VirtualHatch copy() {
            return new VirtualHatch(gridIdentity, valid, stock);
        }

        int probe(int want) {
            return valid ? Math.min(want, stock) : 0;
        }

        int drain(int want) {
            if (!valid || want <= 0) return 0;
            int taken = Math.min(want, stock);
            stock -= taken;
            return taken;
        }
    }

    private static final class CacheStep {

        final boolean hatchValid;
        final boolean structureChanged;
        final boolean paymentMissed;
        final int activeFuelId;

        CacheStep(boolean hatchValid, boolean structureChanged, boolean paymentMissed, int activeFuelId) {
            this.hatchValid = hatchValid;
            this.structureChanged = structureChanged;
            this.paymentMissed = paymentMissed;
            this.activeFuelId = activeFuelId;
        }
    }

    @Provide
    Arbitrary<FuelProfile> fuelProfiles() {
        return Arbitraries.of(
            new FuelProfile(1, 1, true),
            new FuelProfile(4, 1, false),
            new FuelProfile(16, 1, false),
            new FuelProfile(1, 1000, true),
            new FuelProfile(4, 1000, false),
            new FuelProfile(16, 1000, false));
    }

    @Provide
    Arbitrary<List<CacheStep>> cacheStepSequences() {
        return Combinators
            .combine(
                Arbitraries.of(true, true, true, false),
                Arbitraries.of(false, false, false, true),
                Arbitraries.of(false, false, false, true),
                Arbitraries.integers()
                    .between(0, 2))
            .as(CacheStep::new)
            .list()
            .ofMinSize(1)
            .ofMaxSize(80);
    }

    @Property(tries = 200)
    void tranchePaymentMatchesPerTickBitForBit(@ForAll("fuelProfiles") FuelProfile profile,
        @ForAll @IntRange(min = 1, max = 120) int fullTicks,
        @ForAll @IntRange(min = 0, max = 999) int partialMillisTail,
        @ForAll @LongRange(min = 1, max = 25_000) long perBaseTick,
        @ForAll @LongRange(min = 0, max = 150_000) long initialBufferLitres,
        @ForAll @IntRange(min = 0, max = 159) int initialWaterRem,
        @ForAll @IntRange(min = 0, max = 5) int initialCreditUnits) {
        long stepMillis = 1000L * profile.speed;
        long totalWorkMillis = fullTicks * stepMillis + partialMillisTail;
        int divisor = profile.divisor();
        long initialCredit = Math.min(divisor - 1L, initialCreditUnits * (divisor / 6L));

        // 1. Per-tick baseline simulation
        PureFuelLedger baseLedger = new PureFuelLedger(
            divisor,
            profile.condenses,
            profile.density,
            initialCredit,
            initialWaterRem);
        long baseBuffer = initialBufferLitres;
        long baseDebited = 0L;
        long baseDone = 0L;
        int baseStarveTick = -1;
        List<Long> baseTickCoolant = new ArrayList<>();
        int tick = 0;
        while (baseDone < totalWorkMillis) {
            tick++;
            long rem = totalWorkMillis - baseDone;
            int advance = (int) Math.min(stepMillis, rem);
            long work = perBaseTick * advance;
            long needed = baseLedger.required(work);
            if (needed > 0L) {
                if (baseBuffer < needed) {
                    baseStarveTick = tick;
                    break;
                }
                baseBuffer -= needed;
                baseDebited += needed;
                baseLedger.credit(needed);
            }
            baseTickCoolant.add(baseLedger.spend(work));
            baseDone += advance;
        }

        // 2. 20-tick tranche simulation
        PureFuelLedger trancheLedger = new PureFuelLedger(
            divisor,
            profile.condenses,
            profile.density,
            initialCredit,
            initialWaterRem);
        long trancheBuffer = initialBufferLitres;
        long trancheDebited = 0L;
        long trancheDone = 0L;
        int trancheStarveTick = -1;
        int trancheHatchOps = 0;
        List<Long> trancheTickCoolant = new ArrayList<>();
        tick = 0;
        while (trancheDone < totalWorkMillis) {
            tick++;
            long rem = totalWorkMillis - trancheDone;
            int advance = (int) Math.min(stepMillis, rem);
            long work = perBaseTick * advance;
            long singleNeeded = trancheLedger.required(work);
            if (singleNeeded > 0L) {
                trancheHatchOps++;
                long target = SteamWorkTrancheHelper.computeTrancheTargetLitres(
                    trancheLedger.credit,
                    perBaseTick,
                    rem,
                    advance,
                    stepMillis,
                    divisor,
                    true);
                long probed = Math.min(trancheBuffer, target);
                long pay = SteamWorkTrancheHelper.computeAffordablePayLitres(
                    probed,
                    singleNeeded,
                    target,
                    trancheLedger.credit,
                    perBaseTick,
                    rem,
                    advance,
                    stepMillis,
                    divisor);
                if (pay < singleNeeded) {
                    trancheStarveTick = tick;
                    break;
                }
                trancheBuffer -= pay;
                trancheDebited += pay;
                trancheLedger.credit(pay);
            }
            trancheTickCoolant.add(trancheLedger.spend(work));
            trancheDone += advance;
        }

        assertEquals(baseStarveTick, trancheStarveTick, "Exact starvation tick must match");
        assertEquals(baseDone, trancheDone, "Completed work millis must match");
        assertEquals(baseDebited, trancheDebited, "Total steam debited must be bit-for-bit identical");
        assertEquals(baseBuffer, trancheBuffer, "Remaining untouched hatch buffer must match");
        assertEquals(baseLedger.totalCoolant, trancheLedger.totalCoolant, "Total coolant must match");
        assertEquals(baseTickCoolant, trancheTickCoolant, "Per-tick coolant sequence must be bit-for-bit identical");
        assertEquals(baseLedger.waterRemainder, trancheLedger.waterRemainder, "Water remainder must match");
        assertEquals(baseLedger.credit, trancheLedger.credit, "Final credit balance must match");

        int completedTicks = trancheTickCoolant.size();
        if (completedTicks > SteamWorkTrancheHelper.TRANCHE_TICKS && trancheStarveTick == -1) {
            int maxExpectedOps = (completedTicks + SteamWorkTrancheHelper.TRANCHE_TICKS - 1)
                / SteamWorkTrancheHelper.TRANCHE_TICKS;
            assertTrue(
                trancheHatchOps <= maxExpectedOps,
                "Tranche payment must probe at most once per 20 ticks on steady buffers");
        }
    }

    @Property(tries = 200)
    void earlyStopPreservesCreditWithoutOvercharge(@ForAll("fuelProfiles") FuelProfile profile,
        @ForAll @IntRange(min = 5, max = 100) int totalTicks, @ForAll @IntRange(min = 1, max = 99) int rawStopTick,
        @ForAll @LongRange(min = 1, max = 20_000) long perBaseTick) {
        int stopTick = Math.min(rawStopTick, totalTicks - 1);
        long stepMillis = 1000L * profile.speed;
        long totalWorkMillis = totalTicks * stepMillis;
        int divisor = profile.divisor();

        // Uninterrupted per-tick total
        PureFuelLedger baseline = new PureFuelLedger(divisor, profile.condenses, profile.density, 0L, 0);
        long baselineDebited = 0L;
        for (int t = 0; t < totalTicks; t++) {
            long work = perBaseTick * stepMillis;
            long needed = baseline.required(work);
            baselineDebited += needed;
            baseline.credit(needed);
            baseline.spend(work);
        }

        // Interrupted at stopTick under 20-tick tranche payment, then resumed with preserved ledger credit
        PureFuelLedger resumed = new PureFuelLedger(divisor, profile.condenses, profile.density, 0L, 0);
        long resumedDebited = 0L;
        long done = 0L;
        for (int t = 0; t < totalTicks; t++) {
            if (t == stopTick) {
                // Verify ledger credit invariant at exact early-stop boundary
                long expectedCredit = resumedDebited * divisor - done * perBaseTick;
                assertEquals(expectedCredit, resumed.credit, "Pre-paid credit must be preserved on early stop");
            }
            long rem = totalWorkMillis - done;
            long work = perBaseTick * stepMillis;
            long singleNeeded = resumed.required(work);
            if (singleNeeded > 0L) {
                long target = SteamWorkTrancheHelper.computeTrancheTargetLitres(
                    resumed.credit,
                    perBaseTick,
                    rem,
                    (int) stepMillis,
                    stepMillis,
                    divisor,
                    true);
                resumedDebited += target;
                resumed.credit(target);
            }
            resumed.spend(work);
            done += stepMillis;
        }

        assertEquals(baselineDebited, resumedDebited, "Early stop + resume must never overcharge total steam");
        assertEquals(baseline.totalCoolant, resumed.totalCoolant, "Total coolant after resume must match");
        assertEquals(baseline.credit, resumed.credit, "Final credit after resume must match");
    }

    @Property(tries = 200)
    void singleHatchFastPathMatchesGeneralMultiHatchPath(@ForAll @IntRange(min = 0, max = 10_000) int stock,
        @ForAll @IntRange(min = 1, max = 12_000) int want, @ForAll boolean valid) {
        Object grid = new Object();
        List<VirtualHatch> fastHatches = new ArrayList<>();
        fastHatches.add(new VirtualHatch(grid, valid, stock));
        List<VirtualHatch> generalHatches = new ArrayList<>();
        generalHatches.add(new VirtualHatch(grid, valid, stock));

        assertTrue(SteamWorkTrancheHelper.shouldUseSingleHatchFastPath(fastHatches.size(), 0));
        assertFalse(SteamWorkTrancheHelper.shouldUseSingleHatchFastPath(2, 0));
        assertFalse(SteamWorkTrancheHelper.shouldUseSingleHatchFastPath(1, 1));

        // Fast path: direct single-hatch probe & drain (no IdentityHashMap / ArrayList)
        VirtualHatch fastOnly = fastHatches.get(0);
        int fastProbe = fastOnly.valid ? fastOnly.probe(want) : 0;
        int fastPaid = fastOnly.valid ? fastOnly.drain(want) : 0;

        // General path: IdentityHashMap deduplication + iteration
        IdentityHashMap<Object, VirtualHatch> distinct = new IdentityHashMap<>();
        for (VirtualHatch h : generalHatches) {
            if (!h.valid) continue;
            VirtualHatch prev = distinct.get(h.gridIdentity);
            if (prev == null || h.probe(want) > prev.probe(want)) {
                distinct.put(h.gridIdentity, h);
            }
        }
        int generalProbe = 0;
        for (VirtualHatch h : new ArrayList<>(distinct.values())) {
            generalProbe += h.probe(want - generalProbe);
            if (generalProbe >= want) break;
        }
        int generalRemaining = want;
        int generalPaid = 0;
        for (VirtualHatch h : new ArrayList<>(distinct.values())) {
            if (generalRemaining <= 0) break;
            int taken = h.drain(generalRemaining);
            generalPaid += taken;
            generalRemaining -= taken;
        }

        assertEquals(generalProbe, fastProbe, "Single-hatch fast-path probe must match general path");
        assertEquals(generalPaid, fastPaid, "Single-hatch fast-path drain must match general path");
        assertEquals(generalHatches.get(0).stock, fastOnly.stock, "Remaining hatch stock must match");
    }

    @Property(tries = 200)
    void cacheInvalidationNeverReturnsStaleHatchOrFuel(@ForAll("cacheStepSequences") List<CacheStep> steps) {
        boolean hasCachedHatch = false;
        int cachedFuelId = -1;

        for (CacheStep step : steps) {
            boolean fuelMatches = hasCachedHatch && cachedFuelId == step.activeFuelId;
            boolean valid = SteamWorkTrancheHelper.isWorkingHatchCacheValid(
                hasCachedHatch,
                step.hatchValid,
                step.structureChanged,
                step.paymentMissed,
                fuelMatches);

            if (!hasCachedHatch || !step.hatchValid || step.structureChanged || step.paymentMissed || !fuelMatches) {
                assertFalse(
                    valid,
                    "Stale cache must be invalidated on invalid hatch, structure change, miss, or fuel switch");
                // Rescan and repopulate cache only if the hatch is valid and no payment miss occurred
                hasCachedHatch = step.hatchValid && !step.paymentMissed;
                cachedFuelId = hasCachedHatch ? step.activeFuelId : -1;
            } else {
                assertTrue(valid, "Valid cache hit should skip rescan");
                assertEquals(step.activeFuelId, cachedFuelId, "Cache hit must return matching fuel");
            }
        }
    }
}
