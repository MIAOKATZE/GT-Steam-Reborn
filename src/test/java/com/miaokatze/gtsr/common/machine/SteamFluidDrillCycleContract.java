// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
package com.miaokatze.gtsr.common.machine;

import static com.miaokatze.gtsr.ContractSupport.checks;
import static com.miaokatze.gtsr.ContractSupport.require;

import com.miaokatze.gtsr.common.steam.SteamFuel;

/** Executes the production output and receipt ledger, without launching a game or fabricating native machine ticks. */
public final class SteamFluidDrillCycleContract {

    public static void main(String[] args) {
        fuelCycleSpeeds();
        equal(200, SteamFluidDrillCycle.output(1, 0, 0, false), "bronze cold water");
        equal(2_000, SteamFluidDrillCycle.output(1, 10_000, 0, false), "bronze full water");
        equal(8_000, SteamFluidDrillCycle.output(2, 10_000, 0, false), "steel full water");
        equal(1_600, SteamFluidDrillCycle.output(2, 10_000, 1, false), "steel distilled water");
        equal(800, SteamFluidDrillCycle.output(2, 10_000, 2, false), "steel salt water");
        equal(40, SteamFluidDrillCycle.output(2, 10_000, 3, false), "overworld lava");
        equal(400, SteamFluidDrillCycle.output(2, 10_000, 3, true), "nether lava");
        equal(1, SteamFluidDrillCycle.output(2, 1, 3, false), "cold lava integer boundary");

        SteamFluidDrillCycle payment = new SteamFluidDrillCycle();
        equal(0, payment.prepaid(), "simulation alone never pays");
        payment.paid(300, true);
        boolean rejected = false;
        try {
            payment.spend(1_000);
        } catch (IllegalStateException expected) {
            rejected = true;
        }
        require(rejected && payment.prepaid() == 300, "short receipt cannot produce or lose prepaid steam");
        SteamFluidDrillCycle restored = new SteamFluidDrillCycle();
        restored.restore(payment.prepaid(), payment.superheated());
        restored.paid(700, true);
        restored.spend(1_000);
        equal(0, restored.prepaid(), "completion charges exactly one full cycle");
        restored.paid(1_000, false);
        rejected = false;
        try {
            restored.paid(1, true);
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        require(rejected && restored.prepaid() == 1_000, "cannot relabel an ordinary prepaid receipt");
        restored.spend(1_000);
        restored.paid(3_000, true);
        restored.spend(1_000);
        equal(2_000, restored.prepaid(), "mode change preserves excess physical payment");
        restored.spend(1_000);
        restored.spend(1_000);
        uncertainWithdrawal();
        System.out.println("PASS drill production arithmetic and payment ledger: " + checks() + " checks");
    }

    private static void fuelCycleSpeeds() {
        equal(20, cycleTicks(SteamFuel.STEAM), "ordinary cycle ticks");
        equal(5, cycleTicks(SteamFuel.SUPERHEATED), "superheated cycle ticks");
        equal(20, cycleTicks(SteamFuel.SUPERCRITICAL), "supercritical cycle ticks");
        equal(20, cycleTicks(SteamFuel.DENSE_STEAM), "dense ordinary cycle ticks");
        equal(5, cycleTicks(SteamFuel.DENSE_SUPERHEATED), "dense superheated cycle ticks");
        equal(20, cycleTicks(SteamFuel.DENSE_SUPERCRITICAL), "dense supercritical cycle ticks");

        int[] waterPerCycle = { 2_000, 8_000, 12_000, 18_000, 28_000, 44_000 };
        for (int tier = 1; tier <= waterPerCycle.length; tier++) {
            equal(waterPerCycle[tier - 1], SteamFluidDrillCycle.output(tier, 10_000, 0, false), "full water per cycle");
        }

        equal(1, SteamFluidDrillCycle.restoredWorkPerTick(0, null), "pre-six-tier cycle finishes at one speed");
        equal(16, SteamFluidDrillCycle.restoredWorkPerTick(0, SteamFuel.SUPERCRITICAL), "old supercritical work");
        equal(16, SteamFluidDrillCycle.restoredWorkPerTick(0, SteamFuel.DENSE_SUPERCRITICAL), "old dense work");
        equal(16, SteamFluidDrillCycle.restoredWorkPerTick(16, SteamFuel.SUPERCRITICAL), "resaved old work");
        equal(1, SteamFluidDrillCycle.restoredWorkPerTick(1, SteamFuel.SUPERCRITICAL), "new supercritical work");
        equal(1, SteamFluidDrillCycle.restoredWorkPerTick(1, SteamFuel.DENSE_SUPERCRITICAL), "new dense work");
        equal(4, SteamFluidDrillCycle.restoredWorkPerTick(4, SteamFuel.DENSE_SUPERHEATED), "new hot dense work");
    }

    private static int cycleTicks(SteamFuel fuel) {
        return SteamFluidDrillCycle.TICKS / SteamFluidDrillCycle.workPerTick(fuel);
    }

    private static void uncertainWithdrawal() {
        SteamFluidDrillCycle payment = new SteamFluidDrillCycle();
        int[] sourceBalance = { 1_000 }, calls = { 0 };
        Runnable source = () -> {
            calls[0]++;
            sourceBalance[0] -= 300;
            // Real third-party failure boundary: stock changed, but the return/callback never happened.
            throw new IllegalStateException("withdrawn, receipt unavailable");
        };
        require(
            !payment.attemptPayment(1_000, true, source) && payment.isUncertain(),
            "post-withdraw exception locks payment");
        equal(700, sourceBalance[0], "fixture actually withdrew before throwing");
        equal(0, payment.prepaid(), "unknown withdrawal cannot fabricate a confirmed receipt");
        require(
            payment.superheated() && payment.unresolvedRequest() == 1_000,
            "unknown request keeps its fuel and volume");
        require(!payment.attemptPayment(1_000, true, source), "next cycle cannot replay unknown withdrawal");
        equal(1, calls[0], "source not called a second time");
        SteamFluidDrillCycle restored = new SteamFluidDrillCycle();
        restored.restore(payment.prepaid(), payment.superheated(), payment.isUncertain(), payment.unresolvedRequest());
        require(!restored.attemptPayment(1_000, true, source), "reload preserves the exception lock");
        require(restored.superheated() && restored.unresolvedRequest() == 1_000, "reload preserves the unknown target");
        equal(1, calls[0], "reloaded ledger never calls source again");
        boolean rejected = false;
        try {
            restored.spend(1_000);
        } catch (IllegalStateException expected) {
            rejected = true;
        }
        require(rejected, "unknown payment cannot release production");
        SteamFluidDrillCycle prefix = new SteamFluidDrillCycle();
        prefix.paid(1_000, true);
        require(!prefix.attemptPayment(1_000, true, source), "later exception also locks a known paid prefix");
        equal(1_000, prefix.prepaid(), "confirmed prefix survives the exception");
        rejected = false;
        try {
            prefix.spend(1_000);
        } catch (IllegalStateException expected) {
            rejected = true;
        }
        require(rejected, "even a full known prefix cannot bypass uncertainty");
    }

    private static void equal(int expected, int actual, String message) {
        require(expected == actual, message + ": expected=" + expected + ", actual=" + actual);
    }
}
