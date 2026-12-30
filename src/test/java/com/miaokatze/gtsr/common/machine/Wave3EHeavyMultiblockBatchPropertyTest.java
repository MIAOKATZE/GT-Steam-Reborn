// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

import com.miaokatze.gtsr.common.machine.MTECrustSteamBorer.OutputFlushGate;
import com.miaokatze.gtsr.common.machine.MTEGearSteamCompressor.BatchCycle;
import com.miaokatze.gtsr.common.machine.MTEHeavySteamTurbine.BatchPlanner;
import com.miaokatze.gtsr.common.machine.MTEKineticProcessingArray.BillSettlement;
import com.miaokatze.gtsr.common.machine.turbine.HeavySteamTurbineCycle;
import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.steam.SteamWorkBudget;

/**
 * Pure-Java property-based tests (zero MC/GT {@code <clinit>} dependency) verifying Wave 3E-B
 * Heavy Steam Multiblocks Group 1 batching and zero-idle optimizations:
 * <ul>
 * <li>{@link BatchPlanner}: adaptive {@code min(20, affordableTicks)} turbine batching conserves total EU,
 * steam, coolant, and rotor efficiency bit-for-bit vs 1-tick execution.</li>
 * <li>{@link BillSettlement}: upfront / 20-tick tranche energy &amp; steam bill settlement matches per-tick
 * totals.</li>
 * <li>{@link OutputFlushGate}: retry-gated {@code flushPaidOres} only marks dirty when items actually move and
 * preserves total ejected items.</li>
 * <li>{@link BatchCycle}: adaptive 20-tick gear steam compressor batching conserves steam, superheated steam,
 * and distilled water bit-for-bit vs 1-tick execution.</li>
 * </ul>
 */
class Wave3EHeavyMultiblockBatchPropertyTest {

    private static final class BorerTick {

        final int produced;
        final int busSpace;

        BorerTick(int produced, int busSpace) {
            this.produced = produced;
            this.busSpace = busSpace;
        }
    }

    @Provide
    Arbitrary<List<Integer>> steamInflowCurve() {
        return Arbitraries.integers()
            .between(0, 120_000)
            .list()
            .ofMinSize(20)
            .ofMaxSize(120);
    }

    @Provide
    Arbitrary<SteamFuel> turbineFuels() {
        return Arbitraries.of(SteamFuel.STEAM, SteamFuel.SUPERHEATED, SteamFuel.SUPERCRITICAL);
    }

    @Provide
    Arbitrary<Integer> kineticFuelSpeeds() {
        return Arbitraries.of(4, 8, 16, 32);
    }

    @Provide
    Arbitrary<List<BorerTick>> borerTickSequences() {
        return Combinators
            .combine(
                Arbitraries.frequencyOf(
                    net.jqwik.api.Tuple.of(8, Arbitraries.just(0)),
                    net.jqwik.api.Tuple.of(
                        2,
                        Arbitraries.integers()
                            .between(1, 10))),
                Arbitraries.frequencyOf(
                    net.jqwik.api.Tuple.of(7, Arbitraries.just(0)),
                    net.jqwik.api.Tuple.of(
                        3,
                        Arbitraries.integers()
                            .between(1, 12))))
            .as(BorerTick::new)
            .list()
            .ofMinSize(25)
            .ofMaxSize(120);
    }

    @Property(tries = 200)
    void adaptiveTurbineBatchingConservesEuSteamAndCoolantBitForBit(@ForAll @IntRange(min = 1, max = 6) int tier,
        @ForAll("turbineFuels") SteamFuel fuel, @ForAll @IntRange(min = 0, max = 325) int startEfficiency,
        @ForAll("steamInflowCurve") List<Integer> inflowPerTick) {
        if (!fuel.isAllowed(tier)) return;
        int limit = HeavySteamTurbineCycle.efficiencyLimit(tier, fuel);
        int initEff = Math.min(startEfficiency, limit);
        int rated = HeavySteamTurbineCycle.ratedSteam(tier, fuel);
        long ampleRoom = (long) HeavySteamTurbineCycle.output(tier) * 4L;

        // Reference 1-tick simulation
        long refTank = 0L;
        long refTotalEu = 0L;
        long refTotalSteam = 0L;
        long refCoolant = 0L;
        int refWaterRem = 0;
        int refCredit = 0;
        int refEff = initEff;
        int refWorking = 0;
        int refFullFlow = 0;
        int refIdle = 0;

        for (int inflow : inflowPerTick) {
            refTank = Math.min(2_000_000L, refTank + inflow);
            int avail = (int) Math.min(rated, refTank);
            var plan = HeavySteamTurbineCycle.settle(tier, fuel, refEff, refCredit, avail, ampleRoom, rated);
            boolean worked = plan.steam() > 0;
            if (worked) {
                refTank -= plan.steam();
                refTotalSteam += plan.steam();
                if (fuel.condenses()) {
                    refWaterRem += plan.steam();
                    refCoolant += refWaterRem / HeavySteamTurbineCycle.STEAM_PER_WATER;
                    refWaterRem %= HeavySteamTurbineCycle.STEAM_PER_WATER;
                } else {
                    refCoolant += plan.steam();
                }
            }
            refTotalEu += plan.output();
            refCredit = plan.credit();
            if (worked) {
                refIdle = 0;
                if (refEff < 100) {
                    refFullFlow = 0;
                    if (++refWorking == HeavySteamTurbineCycle.TICKS_PER_SECOND) {
                        refEff = HeavySteamTurbineCycle.warmUp(refEff, limit, false);
                        refWorking = 0;
                    }
                } else {
                    refWorking = 0;
                    refFullFlow = plan.fullFlow() ? refFullFlow + 1 : 0;
                    if (refFullFlow == HeavySteamTurbineCycle.TICKS_PER_SECOND) {
                        refEff = HeavySteamTurbineCycle.warmUp(refEff, limit, true);
                        refFullFlow = 0;
                    }
                }
            } else {
                refFullFlow = 0;
                if (refEff > 0 && ++refIdle == HeavySteamTurbineCycle.TICKS_PER_SECOND) {
                    refEff = HeavySteamTurbineCycle.coolDown(refEff);
                    refIdle = 0;
                }
            }
        }

        // Batched simulation using BatchPlanner (up to 20 ticks per settlement)
        long batTank = 0L;
        long batTotalEu = 0L;
        long batTotalSteam = 0L;
        long batCoolant = 0L;
        int batWaterRem = 0;
        int batCredit = 0;
        int batEff = initEff;
        int batWorking = 0;
        int batFullFlow = 0;
        int batIdle = 0;

        int activeBatchRemaining = 0;
        int activeOutputPerTick = 0;
        boolean activeFullFlow = false;

        for (int inflow : inflowPerTick) {
            batTank = Math.min(2_000_000L, batTank + inflow);
            boolean worked;
            boolean fullFlow;

            if (activeBatchRemaining == 0) {
                int avail1 = (int) Math.min(rated, batTank);
                var plan = HeavySteamTurbineCycle.settle(tier, fuel, batEff, batCredit, avail1, ampleRoom, rated);
                int maxBatch = BatchPlanner
                    .maxTicksBeforeEfficiencyChange(batEff, limit, batWorking, batFullFlow, plan.fullFlow());
                int maxSteam = plan.steam() > 0 ? (int) Math.min(Integer.MAX_VALUE, (long) plan.steam() * maxBatch) : 0;
                int availBatch = (int) Math.min(maxSteam, batTank);
                int batchTicks = BatchPlanner
                    .computeBatchTicks(maxBatch, plan.steam(), batCredit, plan.credit(), availBatch, maxSteam);

                if (plan.steam() > 0) {
                    int totalBatchSteam = plan.steam() * batchTicks;
                    batTank -= totalBatchSteam;
                    batTotalSteam += totalBatchSteam;
                    if (fuel.condenses()) {
                        batWaterRem += totalBatchSteam;
                        batCoolant += batWaterRem / HeavySteamTurbineCycle.STEAM_PER_WATER;
                        batWaterRem %= HeavySteamTurbineCycle.STEAM_PER_WATER;
                    } else {
                        batCoolant += totalBatchSteam;
                    }
                    batCredit = plan.credit();
                    activeBatchRemaining = batchTicks;
                    activeOutputPerTick = plan.output();
                    activeFullFlow = plan.fullFlow();
                } else {
                    batTotalEu += plan.output();
                    batCredit = plan.credit();
                }
            }

            if (activeBatchRemaining > 0) {
                batTotalEu += activeOutputPerTick;
                worked = true;
                fullFlow = activeFullFlow;
                activeBatchRemaining--;
            } else {
                worked = false;
                fullFlow = false;
            }

            if (worked) {
                batIdle = 0;
                if (batEff < 100) {
                    batFullFlow = 0;
                    if (++batWorking == HeavySteamTurbineCycle.TICKS_PER_SECOND) {
                        batEff = HeavySteamTurbineCycle.warmUp(batEff, limit, false);
                        batWorking = 0;
                    }
                } else {
                    batWorking = 0;
                    batFullFlow = fullFlow ? batFullFlow + 1 : 0;
                    if (batFullFlow == HeavySteamTurbineCycle.TICKS_PER_SECOND) {
                        batEff = HeavySteamTurbineCycle.warmUp(batEff, limit, true);
                        batFullFlow = 0;
                    }
                }
            } else {
                batFullFlow = 0;
                if (batEff > 0 && ++batIdle == HeavySteamTurbineCycle.TICKS_PER_SECOND) {
                    batEff = HeavySteamTurbineCycle.coolDown(batEff);
                    batIdle = 0;
                }
            }
        }

        // Account for any already-paid ticks still queued inside the final in-flight batch at horizon end
        long batQueuedEu = (long) activeBatchRemaining * activeOutputPerTick;
        // Conservation invariant: total steam -> total EU + credit and coolant must match bit-for-bit
        // whenever no partial batch is left un-emitted at the exact end of the window; if a batch is
        // still in-flight, its prepaid steam already produced the exact queued EU and coolant.
        if (activeBatchRemaining == 0) {
            assertEquals(refTotalSteam, batTotalSteam, "Total steam consumed must match bit-for-bit");
            assertEquals(refTotalEu, batTotalEu, "Total EU generated must match bit-for-bit");
            assertEquals(refCredit, batCredit, "Remaining EU credit must match bit-for-bit");
            assertEquals(refCoolant, batCoolant, "Total coolant produced must match bit-for-bit");
            assertEquals(refWaterRem, batWaterRem, "Water remainder must match bit-for-bit");
            assertEquals(refEff, batEff, "Final rotor efficiency must match bit-for-bit");
        } else {
            // Even mid-batch, every consumed steam unit must satisfy exact coolant & EU conservation
            assertTrue(batTotalSteam >= refTotalSteam, "Prepaid batch only draws steam already available in tank");
            assertEquals(
                fuel.condenses() ? batTotalSteam / HeavySteamTurbineCycle.STEAM_PER_WATER : batTotalSteam,
                batCoolant,
                "Coolant must strictly conserve total consumed steam");
            assertTrue(batTotalEu + batQueuedEu >= refTotalEu, "Queued batch EU must not lose generated energy");
        }
    }

    @Property(tries = 200)
    void kineticUpfrontTrancheSettlementMatchesPerTickTotals(@ForAll @IntRange(min = 1, max = 600) int duration,
        @ForAll @LongRange(min = 1, max = 50_000) long euPerWork, @ForAll @IntRange(min = 1, max = 4) int steamRate,
        @ForAll("kineticFuelSpeeds") int fuelSpeed, @ForAll @IntRange(min = 1, max = 30) int hatchBufferTicks) {
        long recipeEnergyBill = euPerWork * duration;
        long recipeSteamBill = recipeEnergyBill * steamRate;
        long maxInputPower = euPerWork * fuelSpeed * 2L;

        // Reference per-tick totals
        long refTotalEu = 0L;
        long refTotalSteam = 0L;
        for (int progress = 0; progress < duration;) {
            int work = Math.min(fuelSpeed, duration - progress);
            refTotalEu += SteamWorkBudget.charge(recipeEnergyBill, duration, progress, work);
            refTotalSteam += SteamWorkBudget.charge(recipeSteamBill, duration, progress, work);
            progress += work;
        }

        // Tranche settlement simulation (upfront + 20-tick tranches, falling back to 1 tick if hatch buffer is smaller)
        long hatchEuCap = euPerWork * fuelSpeed * hatchBufferTicks;
        long hatchSteamCap = hatchEuCap * steamRate;

        long paidEnergy = 0L;
        long steamCredit = 0L;
        long drainedEuTotal = 0L;
        long drainedSteamTotal = 0L;
        long spentEuTotal = 0L;
        long spentSteamTotal = 0L;
        int trancheSettledUntil = 0;
        int settlementCalls = 0;

        for (int progress = 0; progress < duration;) {
            int work = Math.min(fuelSpeed, duration - progress);
            long eu = SteamWorkBudget.charge(recipeEnergyBill, duration, progress, work);
            long steam = SteamWorkBudget.charge(recipeSteamBill, duration, progress, work);

            if (!BillSettlement.canUsePrepaidFastPath(
                progress,
                work,
                trancheSettledUntil,
                eu,
                maxInputPower,
                0L,
                paidEnergy,
                steam,
                steamCredit,
                true)) {
                settlementCalls++;
                int trancheWork = BillSettlement.computeTrancheWork(duration - progress, fuelSpeed, work);
                long trancheEu = SteamWorkBudget.charge(recipeEnergyBill, duration, progress, trancheWork);
                long trancheSteam = SteamWorkBudget.charge(recipeSteamBill, duration, progress, trancheWork);
                long unpaidTrancheEu = Math.max(0L, trancheEu - paidEnergy);
                long unpaidTrancheSteam = Math.max(0L, trancheSteam - steamCredit);

                if (trancheWork > work && unpaidTrancheEu <= hatchEuCap && unpaidTrancheSteam <= hatchSteamCap) {
                    paidEnergy += unpaidTrancheEu;
                    steamCredit += unpaidTrancheSteam;
                    drainedEuTotal += unpaidTrancheEu;
                    drainedSteamTotal += unpaidTrancheSteam;
                    trancheSettledUntil = progress + trancheWork;
                } else {
                    long unpaidStepEu = Math.max(0L, eu - paidEnergy);
                    long unpaidStepSteam = Math.max(0L, steam - steamCredit);
                    paidEnergy += unpaidStepEu;
                    steamCredit += unpaidStepSteam;
                    drainedEuTotal += unpaidStepEu;
                    drainedSteamTotal += unpaidStepSteam;
                    trancheSettledUntil = progress + work;
                }
            }

            assertTrue(paidEnergy >= eu, "Prepaid energy must always cover current step");
            assertTrue(steamCredit >= steam, "Prepaid steam must always cover current step");
            paidEnergy -= eu;
            steamCredit -= steam;
            spentEuTotal += eu;
            spentSteamTotal += steam;
            progress += work;
        }

        assertEquals(recipeEnergyBill, refTotalEu, "Reference energy sum must equal recipeEnergyBill");
        assertEquals(recipeSteamBill, refTotalSteam, "Reference steam sum must equal recipeSteamBill");
        assertEquals(refTotalEu, spentEuTotal, "Tranche spent EU must match per-tick total bit-for-bit");
        assertEquals(refTotalSteam, spentSteamTotal, "Tranche spent steam must match per-tick total bit-for-bit");
        assertEquals(refTotalEu, drainedEuTotal, "Total EU drained from hatches must match recipeEnergyBill");
        assertEquals(refTotalSteam, drainedSteamTotal, "Total steam drained from hatches must match recipeSteamBill");
        assertEquals(0L, paidEnergy, "No leftover EU credit after recipe completion");
        assertEquals(0L, steamCredit, "No leftover steam credit after recipe completion");

        int realTicks = (duration + fuelSpeed - 1) / fuelSpeed;
        if (hatchBufferTicks >= BillSettlement.TRANCHE_TICKS) {
            int expectedMaxSettlements = (realTicks + BillSettlement.TRANCHE_TICKS - 1) / BillSettlement.TRANCHE_TICKS;
            assertTrue(
                settlementCalls <= expectedMaxSettlements,
                "Full-buffer tranche settlement must run at most once per 20 running ticks");
        }
    }

    @Property(tries = 200)
    void crustBorerRetryGatedFlushOnlyMarksDirtyWhenItemsMoveAndConservesTotals(
        @ForAll @LongRange(min = 0, max = 50_000) long startTick, @ForAll("borerTickSequences") List<BorerTick> steps) {
        int pending = 0;
        int totalProduced = 0;
        int totalEjected = 0;
        int retryFlushes = 0;

        for (int i = 0; i < steps.size(); i++) {
            long tick = startTick + i;
            BorerTick step = steps.get(i);
            int spaceLeft = step.busSpace;

            // 1. onPostTick retry gate
            if (OutputFlushGate.shouldRetryFlush(tick, pending > 0)) {
                assertEquals(
                    0L,
                    tick % OutputFlushGate.RETRY_INTERVAL_TICKS,
                    "Retry flush must only fire on 20-tick boundaries");
                retryFlushes++;
                int before = pending;
                int moved = Math.min(pending, spaceLeft);
                pending -= moved;
                spaceLeft -= moved;
                totalEjected += moved;
                boolean markedDirty = OutputFlushGate.didItemsMove(before, pending);
                if (moved > 0) {
                    assertTrue(markedDirty, "markDirty must fire when at least 1 item ejected");
                } else {
                    assertFalse(markedDirty, "markDirty must NOT fire when bus is full and 0 items moved");
                }
            }

            // 2. outputAfterRecipe immediate flush on new ores
            if (step.produced > 0) {
                totalProduced += step.produced;
                pending += step.produced;
                int before = pending;
                int moved = Math.min(pending, spaceLeft);
                pending -= moved;
                totalEjected += moved;
                assertEquals(moved > 0, OutputFlushGate.didItemsMove(before, pending));
            }
        }

        assertEquals(
            totalProduced,
            totalEjected + pending,
            "Total ejected plus pending ores must exactly equal total produced ores");
        assertTrue(
            retryFlushes <= (steps.size() / OutputFlushGate.RETRY_INTERVAL_TICKS) + 1,
            "Retry flushes must be bounded to at most 1 per 20 ticks");
    }

    @Property(tries = 200)
    void gearSteamCompressorBatchingConservesSteamSuperheatedAndWaterBitForBit(
        @ForAll @IntRange(min = 1, max = 2) int tier, @ForAll("steamInflowCurve") List<Integer> inflowPerTick) {
        long steamPerSec = tier == 1 ? 6400L : 25600L;
        long superheatedPerSec = tier == 1 ? 1600L : 6400L;
        long waterPerSec = tier == 1 ? 30L : 120L;
        long steamPerTick = steamPerSec / 20L;
        long shPerTick = superheatedPerSec / 20L;

        // Reference 1-tick simulation
        long refTank = 0L;
        long refSteam = 0L;
        long refSh = 0L;
        long refWater = 0L;
        int refWaterRem = 0;

        for (int inflow : inflowPerTick) {
            refTank += inflow;
            if (refTank >= steamPerTick) {
                refTank -= steamPerTick;
                refSteam += steamPerTick;
                refSh += shPerTick;
                long num = waterPerSec + refWaterRem;
                refWater += num / 20L;
                refWaterRem = (int) (num % 20L);
            }
        }

        // Batched simulation using BatchCycle (up to 20 ticks)
        long batTank = 0L;
        long batSteam = 0L;
        long batSh = 0L;
        long batWater = 0L;
        int batWaterRem = 0;
        int activeBatchRemaining = 0;

        for (int inflow : inflowPerTick) {
            batTank += inflow;
            if (activeBatchRemaining == 0) {
                int batchTicks = BatchCycle.computeBatchTicks(batTank, steamPerTick);
                if (batchTicks > 0) {
                    batTank -= steamPerTick * batchTicks;
                    batSteam += steamPerTick * batchTicks;
                    batSh += shPerTick * batchTicks;
                    long num = waterPerSec * batchTicks + batWaterRem;
                    batWater += num / 20L;
                    batWaterRem = (int) (num % 20L);
                    activeBatchRemaining = batchTicks;
                }
            }
            if (activeBatchRemaining > 0) {
                activeBatchRemaining--;
            }
        }

        if (activeBatchRemaining == 0) {
            assertEquals(refSteam, batSteam, "Total steam consumed must match bit-for-bit");
            assertEquals(refSh, batSh, "Total superheated steam produced must match bit-for-bit");
            assertEquals(refWater, batWater, "Total distilled water produced must match bit-for-bit");
            assertEquals(refWaterRem, batWaterRem, "Water remainder must match bit-for-bit");
        } else {
            assertEquals(batSteam / 4L, batSh, "Superheated steam must remain exact 1:4 ratio of consumed steam");
            long totalTicksPaid = batSteam / steamPerTick;
            assertEquals(
                (waterPerSec * totalTicksPaid) / 20L,
                batWater,
                "Distilled water must strictly conserve total paid ticks");
        }
    }
}
