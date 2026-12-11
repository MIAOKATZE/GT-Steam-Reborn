// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.steam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtsr.common.machine.turbine.HeavySteamTurbineCycle;

/**
 * Pure-Java property-based suites for {@link SteamFuelAccount} and {@link HeavySteamTurbineCycle}.
 * Verifies mass, coolant, divisor-rebase, NBT, energy/credit conservation and fuel-selection invariants
 * without booting Minecraft.
 */
class SteamAccountAndTurbinePropertyTest {

    private static long divideUp(long amount, int divisor) {
        return amount / divisor + (amount % divisor == 0 ? 0 : 1);
    }

    private static int divisorFor(SteamFuel fuel, boolean useBillingDivisor) {
        return useBillingDivisor ? fuel.billingDivisor() : fuel.density();
    }

    @Provide
    Arbitrary<SteamFuel> fuels() {
        return Arbitraries.of(SteamFuel.values());
    }

    @Provide
    Arbitrary<List<Integer>> workSequence() {
        return Arbitraries.integers()
            .between(0, 12_000)
            .list()
            .ofMinSize(1)
            .ofMaxSize(16);
    }

    @Provide
    Arbitrary<List<Integer>> tickRooms() {
        return Arbitraries.integers()
            .between(0, 100_000)
            .list()
            .ofMinSize(1)
            .ofMaxSize(12);
    }

    // ==================== SteamFuelAccount Properties ====================

    @Property(tries = 200)
    void steamAccountConservesMassAndCoolantAcrossSequences(@ForAll("fuels") SteamFuel fuel,
        @ForAll boolean useBillingDivisor, @ForAll("workSequence") List<Integer> works) {
        int divisor = divisorFor(fuel, useBillingDivisor);
        SteamFuelAccount account = new SteamFuelAccount();

        long totalPaidLitres = 0;
        long totalSpentWork = 0;

        for (int work : works) {
            long needed = account.required(fuel, work, divisor);
            long availBefore = account.available(fuel);
            assertEquals(
                divideUp(Math.max(0L, work - availBefore), divisor),
                needed,
                "required() must equal ceiling of unpaid work");

            if (needed > 0) {
                account.credit(fuel, needed, divisor);
                totalPaidLitres += needed;
            }
            long availAfterCredit = account.available(fuel);
            assertEquals(availBefore + needed * divisor, availAfterCredit, "credit() must add exact work units");

            long predicted = account.predictedCoolant(fuel, work, divisor);
            long coolantBefore = account.pendingCoolant();

            if (work == 0 && account.fuel() == null) {
                // Empty account has no active fuel yet; zero-work spend is a no-op returning false.
                assertFalse(account.spend(fuel, 0, divisor));
                assertEquals(0L, predicted);
                continue;
            }

            assertTrue(account.spend(fuel, work, divisor), "spend() must succeed after crediting required()");
            totalSpentWork += work;

            assertEquals(availAfterCredit - work, account.available(fuel), "spend() must deduct exact work");
            assertEquals(
                predicted,
                account.pendingCoolant() - coolantBefore,
                "predictedCoolant() must match exact coolant accrued by spend()");

            // Global mass conservation: paid work == spent work + remaining credit.
            assertEquals(
                totalPaidLitres * divisor,
                totalSpentWork + account.available(fuel),
                "Work mass must be conserved");

            // Global physical coolant conservation.
            long consumedLitres = totalPaidLitres - divideUp(account.available(fuel), divisor);
            if (fuel.condenses()) {
                long expectedWater = (consumedLitres * fuel.density()) / SteamFuelAccount.STEAM_PER_WATER;
                int expectedRemainder = (int) ((consumedLitres * fuel.density()) % SteamFuelAccount.STEAM_PER_WATER);
                assertEquals(expectedWater, account.pendingCoolant(), "Condensed water must be conserved");
                assertEquals(
                    expectedRemainder,
                    account.save()
                        .getInteger("water"),
                    "Fractional water remainder must be conserved");
            } else {
                assertEquals(consumedLitres, account.pendingCoolant(), "Non-condensing coolant must be conserved");
            }
        }
    }

    @Property(tries = 200)
    void predictedCoolantAndCoolantWorkLimitAreExactDuals(@ForAll("fuels") SteamFuel initialFuel,
        @ForAll("fuels") SteamFuel candidate, @ForAll boolean useBillingDivisor,
        @ForAll @IntRange(min = 0, max = 5000) int preloadWork, @ForAll @IntRange(min = 0, max = 5000) int preSpendWork,
        @ForAll @IntRange(min = 0, max = 10_000) int room, @ForAll @IntRange(min = 0, max = 200_000) int maximum) {
        int divisor = divisorFor(candidate, useBillingDivisor);
        int initDivisor = divisorFor(initialFuel, useBillingDivisor);

        SteamFuelAccount account = new SteamFuelAccount();
        if (preloadWork > 0) {
            long need = account.required(initialFuel, preloadWork, initDivisor);
            account.credit(initialFuel, need, initDivisor);
            int spend = Math.min(preloadWork, preSpendWork);
            if (spend > 0) {
                assertTrue(account.spend(initialFuel, spend, initDivisor));
            }
        }

        int limit = account.coolantWorkLimit(candidate, room, divisor, maximum);
        assertTrue(limit >= 0 && limit <= maximum, "coolantWorkLimit must stay in [0, maximum]");
        assertTrue(
            account.predictedCoolant(candidate, limit, divisor) <= room,
            "predictedCoolant at coolantWorkLimit must fit within room");
        if (limit < maximum) {
            assertTrue(
                account.predictedCoolant(candidate, limit + 1L, divisor) > room,
                "coolantWorkLimit must be maximal whenever strictly below maximum");
        }
    }

    @Property(tries = 200)
    void divisorRebasePreservesLitreObligationsAndBuffers(@ForAll("fuels") SteamFuel fuel,
        @ForAll boolean startWithBilling, @ForAll @IntRange(min = 1, max = 500) int paidLitres,
        @ForAll @IntRange(min = 0, max = 10_000) int initialSpend) {
        int prevDivisor = divisorFor(fuel, startWithBilling);
        int nextDivisor = divisorFor(fuel, !startWithBilling);

        SteamFuelAccount account = new SteamFuelAccount();
        account.credit(fuel, paidLitres, prevDivisor);
        long spend = Math.min(account.available(fuel), initialSpend);
        if (spend > 0) {
            assertTrue(account.spend(fuel, spend, prevDivisor));
        }

        // Identity rebase returns the same instance.
        assertSame(account, account.withBillingDivisor(prevDivisor, prevDivisor));

        long remainingCreditBefore = account.available(fuel);
        long remainingLitresBefore = divideUp(remainingCreditBefore, prevDivisor);
        long pendingBefore = account.pendingCoolant();
        int waterBefore = account.save()
            .getInteger("water");

        SteamFuelAccount rebased = account.withBillingDivisor(prevDivisor, nextDivisor);
        assertEquals(fuel, rebased.fuel(), "Rebase must preserve active fuel");
        assertEquals(pendingBefore, rebased.pendingCoolant(), "Rebase must preserve pending coolant");
        assertEquals(
            waterBefore,
            rebased.save()
                .getInteger("water"),
            "Rebase must preserve water remainder");
        assertEquals(
            remainingLitresBefore,
            divideUp(rebased.available(fuel), nextDivisor),
            "Rebase must preserve paid litres still owing physical coolant");

        // Draining all remaining credit in the new divisor yields identical final coolant as in the old divisor.
        SteamFuelAccount baseline = new SteamFuelAccount();
        baseline.load(account.save());
        assertTrue(baseline.spend(fuel, baseline.available(fuel), prevDivisor));
        assertTrue(rebased.spend(fuel, rebased.available(fuel), nextDivisor));
        assertEquals(baseline.pendingCoolant(), rebased.pendingCoolant(), "Full drain after rebase must match coolant");
        assertEquals(
            baseline.save()
                .getInteger("water"),
            rebased.save()
                .getInteger("water"),
            "Full drain after rebase must match water remainder");
    }

    @Property(tries = 200)
    void fuelSwitchZeroReceiptAndMissingReceiverRulesHold(@ForAll("fuels") SteamFuel first,
        @ForAll("fuels") SteamFuel second, @ForAll @IntRange(min = 1, max = 200) int firstLitres,
        @ForAll @IntRange(min = 0, max = 5000) int firstSpend, @ForAll @IntRange(min = 1, max = 200) int secondLitres) {
        int d1 = first.billingDivisor();
        int d2 = second.billingDivisor();

        SteamFuelAccount account = new SteamFuelAccount();
        assertTrue(account.credit(first, firstLitres, d1), "Initial positive credit must report fuel change");
        long spend1 = Math.min(account.available(first), firstSpend);
        assertTrue(account.spend(first, spend1, d1));

        NBTTagCompound snapshotBeforeZero = account.save();
        assertFalse(account.credit(second, 0, d2), "Zero credit must not switch fuel");
        assertFalse(account.credit(second, -5, d2), "Negative credit must not switch fuel");
        assertEquals(snapshotBeforeZero, account.save(), "Non-positive credit must leave state untouched");

        // Spending with collectCooling=false preserves existing pendingCoolant and water remainder.
        long availBeforeNoCool = account.available(first);
        long pendingBeforeNoCool = account.pendingCoolant();
        int waterBeforeNoCool = account.save()
            .getInteger("water");
        long partial = availBeforeNoCool / 2;
        assertTrue(account.spend(first, partial, d1, false));
        assertEquals(availBeforeNoCool - partial, account.available(first));
        assertEquals(pendingBeforeNoCool, account.pendingCoolant());
        assertEquals(
            waterBeforeNoCool,
            account.save()
                .getInteger("water"));

        // Real credit on second fuel: switches and resets if different, accumulates if same.
        long availBeforeSwitch = account.available(first);
        long pendingBeforeSwitch = account.pendingCoolant();
        boolean switched = account.credit(second, secondLitres, d2);
        if (first != second) {
            assertTrue(switched, "Positive credit on different fuel must report switch");
            assertEquals(second, account.fuel());
            assertEquals(0L, account.available(first), "Old fuel credit must clear on switch");
            assertEquals((long) secondLitres * d2, account.available(second), "New fuel credit must equal paid work");
            assertEquals(0L, account.pendingCoolant(), "Pending coolant must clear on real switch");
            assertEquals(
                0,
                account.save()
                    .getInteger("water"),
                "Water remainder must clear on real switch");
        } else {
            assertFalse(switched, "Positive credit on same fuel must not report switch");
            assertEquals(availBeforeSwitch + (long) secondLitres * d2, account.available(first));
            assertEquals(pendingBeforeSwitch, account.pendingCoolant());
        }
    }

    @Property(tries = 200)
    void nbtSaveLoadRoundTripIsExactAndSanitizesCorruptInput(@ForAll("fuels") SteamFuel fuel,
        @ForAll boolean emptyAccount, @ForAll boolean useBillingDivisor,
        @ForAll @IntRange(min = 1, max = 500) int litres, @ForAll @IntRange(min = 0, max = 20_000) int spendWork,
        @ForAll @IntRange(min = 0, max = 2000) int probeWork) {
        int divisor = divisorFor(fuel, useBillingDivisor);
        SteamFuelAccount account = new SteamFuelAccount();
        if (!emptyAccount) {
            account.credit(fuel, litres, divisor);
            long spend = Math.min(account.available(fuel), spendWork);
            if (spend > 0) {
                assertTrue(account.spend(fuel, spend, divisor));
            }
        }

        NBTTagCompound saved = account.save();
        SteamFuelAccount reloaded = new SteamFuelAccount();
        reloaded.load(saved);

        assertEquals(account.fuel(), reloaded.fuel(), "NBT round-trip must preserve fuel");
        assertEquals(account.pendingCoolant(), reloaded.pendingCoolant(), "NBT round-trip must preserve coolant");
        for (SteamFuel candidate : SteamFuel.values()) {
            assertEquals(
                account.available(candidate),
                reloaded.available(candidate),
                "NBT round-trip must preserve available credit for " + candidate);
            assertEquals(
                account.predictedCoolant(candidate, probeWork, candidate.billingDivisor()),
                reloaded.predictedCoolant(candidate, probeWork, candidate.billingDivisor()),
                "NBT round-trip must preserve predictedCoolant for " + candidate);
        }
        assertEquals(saved, reloaded.save(), "save(load(save())) must be byte-identical");

        // Unknown fuel name in NBT clears all numeric fields to zero.
        NBTTagCompound corrupt = new NBTTagCompound();
        corrupt.setString("fuel", "NON_EXISTENT_FUEL");
        corrupt.setLong("credit", 999L);
        corrupt.setInteger("water", 77);
        corrupt.setLong("coolant", 55L);
        SteamFuelAccount sanitized = new SteamFuelAccount();
        sanitized.load(corrupt);
        assertEquals(null, sanitized.fuel());
        assertEquals(0L, sanitized.available(fuel));
        assertEquals(0L, sanitized.pendingCoolant());
    }

    // ==================== HeavySteamTurbineCycle Properties ====================

    @Property(tries = 200)
    void turbineSettleConservesEnergyAndEnforcesBounds(@ForAll @IntRange(min = 1, max = 6) int tier,
        @ForAll("fuels") SteamFuel fuel, @ForAll @IntRange(min = 0, max = 400) int efficiency,
        @ForAll @IntRange(min = 0, max = 200_000) int credit,
        @ForAll @IntRange(min = 0, max = 200_000) int availableSteam,
        @ForAll @IntRange(min = 0, max = 200_000) int outputRoom,
        @ForAll @IntRange(min = 0, max = 200_000) int coolantSteamRoom) {
        HeavySteamTurbineCycle.Settlement s = HeavySteamTurbineCycle
            .settle(tier, fuel, efficiency, credit, availableSteam, outputRoom, coolantSteamRoom);

        int rated = HeavySteamTurbineCycle.ratedSteam(tier, fuel);
        int limit = HeavySteamTurbineCycle.efficiencyLimit(tier, fuel);

        assertEquals(
            0,
            s.credit() % HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU,
            "nextCredit must be a multiple of 200");
        assertTrue(s.credit() >= 0, "nextCredit must be non-negative");
        assertTrue(s.steam() >= 0 && s.steam() <= rated, "steam must lie in [0, rated]");
        assertTrue(s.steam() <= availableSteam && s.steam() <= coolantSteamRoom, "steam must respect supply & coolant");
        assertTrue(s.output() >= 0 && s.output() <= outputRoom, "output must lie in [0, outputRoom]");

        if (!s.fullFlow()) {
            assertTrue(s.efficiency() <= 100, "Partial flow effectiveEfficiency must be <= 100");
        } else {
            assertEquals(rated, s.steam(), "fullFlow implies steam == rated");
            assertTrue(rated > 0 && outputRoom > 0, "fullFlow requires positive rated flow and outputRoom");
            assertEquals(Math.min(efficiency, limit), s.efficiency(), "fullFlow uses capped rotor efficiency");
        }

        long prepaidEU = credit / HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU;
        long unitEnergy = (long) s.efficiency() * (fuel.condenses() ? 1 : 2);
        long generatedEU = (long) s.steam() * unitEnergy / HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU;
        assertEquals(
            prepaidEU + generatedEU,
            s.output() + s.credit() / HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU,
            "Whole-EU generation and prepaid credit must balance exactly");
    }

    @Property(tries = 200)
    void turbineMultiTickSettleConservesCumulativeWholeEU(@ForAll @IntRange(min = 1, max = 6) int tier,
        @ForAll("fuels") SteamFuel fuel, @ForAll @IntRange(min = 0, max = 350) int initialEfficiency,
        @ForAll @IntRange(min = 0, max = 50_000) int initialCredit, @ForAll("tickRooms") List<Integer> rooms,
        @ForAll("tickRooms") List<Integer> supplies) {
        int steps = Math.min(rooms.size(), supplies.size());
        int credit = initialCredit;
        long totalGeneratedEU = initialCredit / HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU;
        long totalOutputEU = 0;

        for (int i = 0; i < steps; i++) {
            int supply = supplies.get(i);
            int room = rooms.get(i);
            HeavySteamTurbineCycle.Settlement s = HeavySteamTurbineCycle
                .settle(tier, fuel, initialEfficiency, credit, supply, room, supply);
            assertEquals(0, s.credit() % HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU);
            long unitEnergy = (long) s.efficiency() * (fuel.condenses() ? 1 : 2);
            totalGeneratedEU += (long) s.steam() * unitEnergy / HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU;
            totalOutputEU += s.output();
            credit = s.credit();
        }

        assertEquals(
            totalGeneratedEU,
            totalOutputEU + credit / HeavySteamTurbineCycle.ENERGY_UNITS_PER_EU,
            "Multi-tick whole-EU balance must be conserved without drift");
    }

    @Property(tries = 200)
    void selectFuelHonorsPriorityOrderingAndLegacyPrepaidSteam(@ForAll @IntRange(min = 1, max = 6) int tier,
        @ForAll @IntRange(min = 0, max = 5) int prepaidOrdinarySteam,
        @ForAll @Size(6) List<@IntRange(min = 0, max = 3) Integer> states) {
        // state per fuel in SteamFuel.PRIORITY order: 0=absent(null), 1=blocked(steam=0), 2=partial, 3=fullFlow
        if (prepaidOrdinarySteam > 0) {
            SteamFuel picked = HeavySteamTurbineCycle.selectFuel(
                tier,
                prepaidOrdinarySteam,
                f -> { throw new AssertionError("prepaidOrdinarySteam > 0 must return STEAM before probing"); });
            assertEquals(SteamFuel.STEAM, picked);
            return;
        }

        Map<SteamFuel, HeavySteamTurbineCycle.Settlement> previews = new EnumMap<>(SteamFuel.class);
        for (int i = 0; i < SteamFuel.PRIORITY.size(); i++) {
            SteamFuel f = SteamFuel.PRIORITY.get(i);
            int mode = states.get(i);
            int rated = HeavySteamTurbineCycle.ratedSteam(tier, f);
            if (mode == 0 || rated == 0) {
                previews.put(f, null);
            } else if (mode == 1) {
                previews.put(f, HeavySteamTurbineCycle.settle(tier, f, 100, 0, rated, 1_000_000, 0));
            } else if (mode == 2) {
                previews
                    .put(f, HeavySteamTurbineCycle.settle(tier, f, 100, 0, Math.max(1, rated / 2), 1_000_000, rated));
            } else {
                previews.put(f, HeavySteamTurbineCycle.settle(tier, f, 100, 0, rated, 1_000_000, rated));
            }
        }

        SteamFuel actual = HeavySteamTurbineCycle.selectFuel(tier, 0, previews::get);

        // Declarative priority oracle:
        // 1. Highest speed group with at least one usable fuel (steam > 0): prefer fullFlow over partial, dense over
        // ordinary.
        // 2. Otherwise, first stocked allowed fuel in PRIORITY order (or null if none).
        SteamFuel expected = null;
        int[] speedGroups = { 16, 4, 1 };
        for (int speed : speedGroups) {
            SteamFuel fullPick = null;
            SteamFuel partialPick = null;
            for (SteamFuel f : SteamFuel.PRIORITY) {
                if (!f.isAllowed(tier) || f.speed() != speed) continue;
                HeavySteamTurbineCycle.Settlement plan = previews.get(f);
                if (plan == null) continue;
                if (plan.fullFlow() && fullPick == null) fullPick = f;
                else if (plan.steam() > 0 && partialPick == null) partialPick = f;
            }
            if (fullPick != null || partialPick != null) {
                expected = fullPick != null ? fullPick : partialPick;
                break;
            }
        }
        if (expected == null) {
            for (SteamFuel f : SteamFuel.PRIORITY) {
                if (f.isAllowed(tier) && previews.get(f) != null) {
                    expected = f;
                    break;
                }
            }
        }

        assertEquals(expected, actual, "selectFuel() must match priority specification for tier=" + tier);
    }
}
