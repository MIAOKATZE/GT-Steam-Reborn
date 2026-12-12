// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

import com.miaokatze.gtsr.common.machine.turbine.MegaSteamTurbinePolicy;
import com.miaokatze.gtsr.common.machine.turbine.SteamTurbineSteamTypes;
import com.miaokatze.gtsr.common.machine.turbine.SteamTurbineSteamTypes.SteamType;
import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.structure.RebuiltMachineMaterials;

/**
 * Pure-Java property-based suites for {@link SteamFluidDrillCycle} and {@link MegaSteamTurbinePolicy}.
 */
class SteamDrillAndMegaTurbinePolicyPropertyTest {

    @Provide
    Arbitrary<SteamFuel> allFuelsIncludingNull() {
        return Arbitraries.of(SteamFuel.values())
            .injectNull(0.15);
    }

    @Provide
    Arbitrary<Integer> allMaterialsIncludingUnknown() {
        return Arbitraries.of(
            RebuiltMachineMaterials.STEEL,
            RebuiltMachineMaterials.ALUMINIUM,
            RebuiltMachineMaterials.STAINLESS_STEEL,
            RebuiltMachineMaterials.TITANIUM,
            RebuiltMachineMaterials.TUNGSTEN_STEEL,
            0,
            -1,
            99);
    }

    // ==================== SteamFluidDrillCycle Properties ====================

    @Property(tries = 200)
    void drillRestoreClampsAndFlagsUncertainty(@ForAll @IntRange(min = -2000, max = 12_000) int amount,
        @ForAll boolean heated, @ForAll boolean unresolved, @ForAll @IntRange(min = -500, max = 12_000) int request,
        @ForAll @IntRange(min = 1, max = 10_000) int limit) {
        SteamFluidDrillCycle cycle = new SteamFluidDrillCycle();
        cycle.restore(amount, heated, unresolved, request, limit);

        int expectedPrepaid = Math.max(0, Math.min(limit, amount));
        int expectedUnresolvedReq = Math.max(0, Math.min(limit, request));
        boolean expectedUncertain = unresolved || request != 0 || amount < 0 || amount > limit;
        boolean expectedSuperheated = heated && (expectedPrepaid > 0 || expectedUncertain);

        assertEquals(expectedPrepaid, cycle.prepaid());
        assertEquals(expectedUnresolvedReq, cycle.unresolvedRequest());
        assertEquals(expectedUncertain, cycle.isUncertain());
        assertEquals(expectedSuperheated, cycle.superheated());

        if (expectedUncertain) {
            assertEquals(0, cycle.select(1, 100_000, 100_000), "Uncertain cycle must never select fuel");
            assertFalse(
                cycle.attemptPayment(1, heated, limit, () -> {}),
                "Uncertain cycle must reject payment attempts");
            assertThrows(IllegalArgumentException.class, () -> cycle.paid(1, heated));
            assertThrows(IllegalStateException.class, () -> cycle.spend(1));
        }
    }

    @Property(tries = 200)
    void drillSelectPreservesPrepaidIdentityAndPrefersSuperheated(@ForAll @IntRange(min = 0, max = 4000) int prepaid,
        @ForAll boolean prepaidHeated, @ForAll @IntRange(min = 1, max = 6000) int required,
        @ForAll @IntRange(min = 0, max = 6000) int ordinaryAvail,
        @ForAll @IntRange(min = 0, max = 6000) int heatedAvail) {
        SteamFluidDrillCycle cycle = new SteamFluidDrillCycle();
        cycle.restore(prepaid, prepaidHeated);
        assertFalse(cycle.isUncertain());

        int selected = cycle.select(required, ordinaryAvail, heatedAvail);
        if (prepaid > 0) {
            if (prepaidHeated) {
                int expected = (prepaid + heatedAvail >= required) ? 2 : 0;
                assertEquals(expected, selected, "Prepaid superheated cycle must only use superheated steam");
            } else {
                int expected = (prepaid + ordinaryAvail >= required) ? 1 : 0;
                assertEquals(expected, selected, "Prepaid ordinary cycle must only use ordinary steam");
            }
        } else {
            int expected = heatedAvail >= required ? 2 : (ordinaryAvail >= required ? 1 : 0);
            assertEquals(expected, selected, "Unpaid cycle must prefer superheated over ordinary");
        }
    }

    @Property(tries = 200)
    void drillPaidSpendAndAttemptPaymentConservation(@ForAll @IntRange(min = 1, max = 2000) int firstReq,
        @ForAll @IntRange(min = 1, max = 2000) int secondReq, @ForAll boolean heated, @ForAll boolean failSecond) {
        SteamFluidDrillCycle cycle = new SteamFluidDrillCycle();
        int limit = 4000;

        boolean ok1 = cycle.attemptPayment(firstReq, heated, limit, () -> cycle.paid(firstReq, heated));
        assertTrue(ok1);
        assertFalse(cycle.isUncertain());
        assertEquals(0, cycle.unresolvedRequest());
        assertEquals(firstReq, cycle.prepaid());
        assertEquals(heated, cycle.superheated());

        assertThrows(IllegalArgumentException.class, () -> cycle.paid(1, !heated));

        if (failSecond) {
            AtomicInteger calls = new AtomicInteger(0);
            boolean ok2 = cycle.attemptPayment(secondReq, heated, limit, () -> {
                calls.incrementAndGet();
                throw new RuntimeException("simulated withdrawal failure");
            });
            assertFalse(ok2, "Throwing payment must return false");
            assertTrue(cycle.isUncertain(), "Throwing payment must latch uncertain");
            assertEquals(secondReq, cycle.unresolvedRequest());
            assertEquals(1, calls.get());

            boolean ok3 = cycle.attemptPayment(1, heated, limit, calls::incrementAndGet);
            assertFalse(ok3);
            assertEquals(1, calls.get(), "Uncertain cycle must never replay payment runnable");
        } else {
            boolean ok2 = cycle.attemptPayment(secondReq, heated, limit, () -> cycle.paid(secondReq, heated));
            assertTrue(ok2);
            assertEquals(firstReq + secondReq, cycle.prepaid());

            cycle.spend(firstReq);
            assertEquals(secondReq, cycle.prepaid());
            assertEquals(heated, cycle.superheated());

            cycle.spend(secondReq);
            assertEquals(0, cycle.prepaid());
            assertFalse(cycle.superheated(), "Draining prepaid to zero must clear superheated identity");
        }
    }

    @Property(tries = 200)
    void drillWorkPerTickAndRestoredWorkPerTickContract(@ForAll("allFuelsIncludingNull") SteamFuel fuel,
        @ForAll @IntRange(min = -2, max = 20) int savedWorkPerTick) {
        int expectedWork = (fuel == SteamFuel.SUPERHEATED || fuel == SteamFuel.DENSE_SUPERHEATED) ? fuel.speed() : 1;
        assertEquals(expectedWork, SteamFluidDrillCycle.workPerTick(fuel));

        int restored = SteamFluidDrillCycle.restoredWorkPerTick(savedWorkPerTick, fuel);
        assertTrue(restored >= 1, "restoredWorkPerTick must always be >= 1");
        if (fuel != null && (savedWorkPerTick == 0 || savedWorkPerTick == fuel.speed())) {
            assertEquals(fuel.speed(), restored);
        } else {
            assertEquals(expectedWork, restored);
        }
    }

    @Property(tries = 200)
    void drillOutputMonotonicityAndHeatedDoubling(@ForAll @IntRange(min = 1, max = 6) int tierA,
        @ForAll @IntRange(min = 1, max = 6) int tierB, @ForAll @IntRange(min = -500, max = 12_000) int effA,
        @ForAll @IntRange(min = -500, max = 12_000) int effB, @ForAll @IntRange(min = 0, max = 3) int mode,
        @ForAll boolean nether) {
        int outCold = SteamFluidDrillCycle.output(tierA, effA, mode, nether, false);
        int outHot = SteamFluidDrillCycle.output(tierA, effA, mode, nether, true);
        assertTrue(outCold >= 0);
        assertEquals(outCold * 2, outHot, "Heated output must be exactly 2x ordinary output");

        if (effA <= 0) {
            assertEquals(SteamFluidDrillCycle.output(tierA, 0, mode, nether, false), outCold);
        }
        if (effA >= 10_000) {
            assertEquals(SteamFluidDrillCycle.output(tierA, 10_000, mode, nether, false), outCold);
        }

        if (effA <= effB) {
            assertTrue(outCold <= SteamFluidDrillCycle.output(tierA, effB, mode, nether, false));
        }
        if (tierA <= tierB) {
            assertTrue(outCold <= SteamFluidDrillCycle.output(tierB, effA, mode, nether, false));
        }

        int m0 = SteamFluidDrillCycle.output(tierA, effA, 0, nether, false);
        int m1 = SteamFluidDrillCycle.output(tierA, effA, 1, nether, false);
        int m2 = SteamFluidDrillCycle.output(tierA, effA, 2, nether, false);
        int m3 = SteamFluidDrillCycle.output(tierA, effA, 3, nether, false);
        assertTrue(m0 >= m1 && m1 >= m2 && m2 >= m3);
        assertTrue(
            SteamFluidDrillCycle.output(tierA, effA, 3, true, false)
                >= SteamFluidDrillCycle.output(tierA, effA, 3, false, false));

        assertEquals(
            SteamFluidDrillCycle.output(2, effA, mode, nether, false),
            SteamFluidDrillCycle.output(0, effA, mode, nether, false));
        assertEquals(
            SteamFluidDrillCycle.output(2, effA, mode, nether, false),
            SteamFluidDrillCycle.output(7, effA, mode, nether, false));
    }

    // ==================== MegaSteamTurbinePolicy Properties ====================

    @Property(tries = 200)
    void megaTurbineSupportsCasingAndPowerMultiplier(@ForAll @IntRange(min = -10, max = 20) int tier,
        @ForAll @IntRange(min = -5, max = 10) int singularity) {
        assertEquals(
            tier >= 1 && tier <= MegaSteamTurbinePolicy.MAX_CASING_TIER,
            MegaSteamTurbinePolicy.supportsCasing(tier));

        int mult = MegaSteamTurbinePolicy.powerMultiplier(singularity);
        if (singularity == 2) {
            assertEquals(5, mult);
        } else if (singularity == 1) {
            assertEquals(2, mult);
        } else {
            assertEquals(1, mult);
        }
    }

    @Property(tries = 200)
    void megaTurbineEfficiencyLimitAndSavingsPercentAdditiveInvariants(
        @ForAll @IntRange(min = 1000, max = 20_000) int steamBase, @ForAll @IntRange(min = 1, max = 8) int casing,
        @ForAll @IntRange(min = 0, max = 16) int rings, @ForAll("allMaterialsIncludingUnknown") int material,
        @ForAll @IntRange(min = 0, max = 2) int singularity, @ForAll @IntRange(min = 0, max = 12) int powerParam) {
        int baseEff = MegaSteamTurbinePolicy.efficiencyLimit(steamBase, casing, rings, material, singularity);
        assertEquals(
            baseEff + 500,
            MegaSteamTurbinePolicy.efficiencyLimit(steamBase, casing + 1, rings, material, singularity),
            "Each casing tier must add exactly +500 efficiency");
        assertEquals(
            baseEff + 1000,
            MegaSteamTurbinePolicy.efficiencyLimit(steamBase, casing, rings + 1, material, singularity),
            "Each ring must add exactly +1000 efficiency");

        int eSteel = MegaSteamTurbinePolicy
            .efficiencyLimit(steamBase, casing, rings, RebuiltMachineMaterials.STEEL, singularity);
        int eAl = MegaSteamTurbinePolicy
            .efficiencyLimit(steamBase, casing, rings, RebuiltMachineMaterials.ALUMINIUM, singularity);
        int eSs = MegaSteamTurbinePolicy
            .efficiencyLimit(steamBase, casing, rings, RebuiltMachineMaterials.STAINLESS_STEEL, singularity);
        int eTi = MegaSteamTurbinePolicy
            .efficiencyLimit(steamBase, casing, rings, RebuiltMachineMaterials.TITANIUM, singularity);
        int eTs = MegaSteamTurbinePolicy
            .efficiencyLimit(steamBase, casing, rings, RebuiltMachineMaterials.TUNGSTEN_STEEL, singularity);
        assertTrue(eSteel < eAl && eAl < eSs && eSs < eTi && eTi < eTs);

        int eS0 = MegaSteamTurbinePolicy.efficiencyLimit(steamBase, casing, rings, material, 0);
        int eS1 = MegaSteamTurbinePolicy.efficiencyLimit(steamBase, casing, rings, material, 1);
        int eS2 = MegaSteamTurbinePolicy.efficiencyLimit(steamBase, casing, rings, material, 2);
        assertEquals(eS0 + 5000, eS1);
        assertEquals(eS0 + 10000, eS2);

        int savings = MegaSteamTurbinePolicy.savingsPercent(powerParam, rings, material, singularity);
        assertTrue(savings >= 0 && savings <= 100, "savingsPercent must stay within [0, 100]");
        assertTrue(
            savings <= MegaSteamTurbinePolicy.savingsPercent(powerParam, rings + 1, material, singularity),
            "Adding a ring must never reduce savingsPercent");
        assertTrue(
            savings <= MegaSteamTurbinePolicy.savingsPercent(powerParam + 1, rings, material, singularity),
            "Increasing powerParameter must never reduce savingsPercent");
        if (singularity < 2) {
            assertTrue(
                savings <= MegaSteamTurbinePolicy.savingsPercent(powerParam, rings, material, singularity + 1),
                "Higher singularity tier must never reduce savingsPercent");
        }
    }

    @Example
    void overlimitPreservesEverySupportedUnchippedSteamBill() {
        int checked = 0;
        int legacyMismatches = 0;
        long largestDrift = 0;
        int[] materials = { RebuiltMachineMaterials.STEEL, RebuiltMachineMaterials.ALUMINIUM,
            RebuiltMachineMaterials.STAINLESS_STEEL, RebuiltMachineMaterials.TITANIUM,
            RebuiltMachineMaterials.TUNGSTEN_STEEL };
        for (int tier = 1; tier <= MegaSteamTurbinePolicy.MAX_CASING_TIER; tier++) {
            long voltage = 8L << (2 * tier);
            for (int material : materials) {
                int rank = RebuiltMachineMaterials.materialRank(material);
                for (int power = 2; power <= 10; power += 2) {
                    for (int mode = 0; mode <= 2; mode++) {
                        // Four extra rings activate the chip and give six power groups.
                        long nominal = voltage * 4 * power * 6 * MegaSteamTurbinePolicy.powerMultiplier(mode);
                        float savings = MegaSteamTurbinePolicy.savingsPercent(power, 4, material, mode) / 100.0f;
                        float discounted = nominal * Math.max(0, 1 - savings);
                        for (SteamType type : SteamTurbineSteamTypes.PRIORITY) {
                            if (type.requiresHighTier() && tier < 6) continue;
                            if (!type.fuel()
                                .isAllowed(rank)) continue;
                            long withoutChip = legacySteamBill(type, discounted, false);
                            long withChip = legacySteamBill(type, discounted, true);
                            assertEquals(withoutChip, type.steamDemand(nominal, savings));
                            if (withoutChip != withChip) legacyMismatches++;
                            largestDrift = Math.max(largestDrift, Math.abs(withoutChip - withChip));
                            checked++;
                        }
                    }
                }
            }
        }
        assertEquals(1_650, checked);
        assertEquals(32, legacyMismatches);
        assertEquals(16L, largestDrift);
    }

    private static long legacySteamBill(SteamType type, float discounted, boolean chip) {
        return (long) (discounted * SteamTurbineSteamTypes.effectiveSteamEffFactor(type, chip)
            / SteamTurbineSteamTypes.effectiveSteamEuPerL(type, chip));
    }

    @Property(tries = 200)
    void steamDebitUsesDensityAtAnyOutputMultiplier(@ForAll SteamType type,
        @ForAll @LongRange(min = 0, max = 12_000_000_000L) long nominal,
        @ForAll @IntRange(min = 0, max = 100) int savingsPercent) {
        float savings = savingsPercent / 100.0f;
        long expected = type == SteamType.NONE ? 0
            : (long) (nominal * (1 - savings)
                / type.fuel()
                    .density());
        assertEquals(expected, type.steamDemand(nominal, savings));
    }
}
