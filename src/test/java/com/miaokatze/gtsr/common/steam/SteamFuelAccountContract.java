// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.steam;

import net.minecraftforge.fluids.Fluid;

public final class SteamFuelAccountContract {

    public static void main(String[] args) {
        int[] minimumRanks = { 1, 2, 5, 4, 4, 5 };
        int[] speeds = { 1, 4, 16, 1, 4, 16 };
        String[] names = { "steam", "ic2superheatedsteam", "supercriticalsteam", "densesteam",
            "densesuperheatedsteam", "densesupercriticalsteam" };
        for (SteamFuel fuel : SteamFuel.values()) {
            require(fuel == SteamFuel.of(new Fluid(names[fuel.ordinal()])), "registered steam identity");
            require(fuel.speed() == speeds[fuel.ordinal()], "temperature rate for " + fuel);
            for (int rank = 1; rank <= 6; rank++) {
                require(fuel.isAllowed(rank) == (rank >= minimumRanks[fuel.ordinal()]), "material gate for " + fuel);
            }
        }

        SteamFuelAccount account = new SteamFuelAccount();
        SteamFuel dense = SteamFuel.DENSE_STEAM;
        int paid = 0;
        for (int tick = 0; tick < 5; tick++) {
            int needed = (int) account.required(dense, 1600, dense.billingDivisor());
            paid += needed;
            account.credit(dense, needed, dense.billingDivisor());
            require(account.spend(dense, 1600, dense.billingDivisor()), "exact fractional billing");
            if (tick == 1) {
                SteamFuelAccount reloaded = new SteamFuelAccount();
                reloaded.load(account.save());
                account = reloaded;
            }
        }
        require(paid == 4 && account.pendingCoolant() == 25, "five 0.8 L ticks consume 4 L, return 25 L water");
        account.credit(dense, 1, dense.billingDivisor());
        account.spend(dense, 800, dense.billingDivisor());
        SteamFuel steam = SteamFuel.STEAM;
        require(account.required(steam, 159, 1) == 159, "preview ignores prior fuel credit");
        account.credit(steam, 0, 1);
        require(account.available(dense) == 1200 && account.pendingCoolant() == 25, "zero receipt preserves buffers");
        account.spend(dense, 1200, dense.billingDivisor(), false);
        require(account.pendingCoolant() == 25, "temporarily missing receiver preserves existing coolant only");
        account.credit(steam, 159, 1);
        require(account.available(dense) == 0 && account.pendingCoolant() == 0, "real fuel switch clears buffers");
        account.spend(steam, 159, 1);
        SteamFuelAccount reloaded = new SteamFuelAccount();
        reloaded.load(account.save());
        require(reloaded.pendingCoolant() == 0, "159 L ordinary steam stays fractional");
        reloaded.credit(steam, 1, 1);
        reloaded.spend(steam, 1, 1);
        require(reloaded.pendingCoolant() == 1, "same steam recovers 1 L after reload");
        System.out.println("PASS six fuels, material gates, fractional billing, coolant, reload and real fuel switching");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
