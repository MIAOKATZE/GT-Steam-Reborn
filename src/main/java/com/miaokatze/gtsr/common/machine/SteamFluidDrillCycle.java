// SPDX-License-Identifier: AGPL-3.0-only
package com.miaokatze.gtsr.common.machine;

import com.miaokatze.gtsr.common.steam.SteamFuel;

/** One drill cycle uses one steam type. Real partial withdrawals remain prepaid until a cycle can finish paying. */
public final class SteamFluidDrillCycle {

    public static final int TICKS = 20;
    private static final int[] WATER_CAPACITY = { 2_000, 8_000, 12_000, 18_000, 28_000, 44_000 };
    private int prepaid;
    private boolean superheated;
    private boolean uncertain;
    private int unresolvedRequest;

    public int prepaid() {
        return prepaid;
    }

    public boolean superheated() {
        return superheated;
    }

    public boolean isUncertain() {
        return uncertain;
    }

    public int unresolvedRequest() {
        return unresolvedRequest;
    }

    public void restore(int amount, boolean heated) {
        restore(amount, heated, false);
    }

    public void restore(int amount, boolean heated, boolean unresolved) {
        restore(amount, heated, unresolved, 0);
    }

    public void restore(int amount, boolean heated, boolean unresolved, int request) {
        restore(amount, heated, unresolved, request, 4_000);
    }

    void restore(int amount, boolean heated, boolean unresolved, int request, int limit) {
        prepaid = Math.max(0, Math.min(limit, amount));
        unresolvedRequest = Math.max(0, Math.min(limit, request));
        uncertain = unresolved || request != 0 || amount < 0 || amount > limit;
        superheated = heated && (prepaid > 0 || uncertain);
    }

    /** An external source may mutate before throwing. Never replay that unknown withdrawal, including after reload. */
    public boolean attemptPayment(int requested, boolean heated, Runnable payment) {
        return attemptPayment(requested, heated, 4_000, payment);
    }

    boolean attemptPayment(int requested, boolean heated, int limit, Runnable payment) {
        if (uncertain) return false;
        if (requested <= 0 || requested > limit - prepaid || prepaid > 0 && heated != superheated)
            throw new IllegalArgumentException("Invalid drill payment request");
        superheated = heated;
        unresolvedRequest = requested;
        try {
            payment.run();
            unresolvedRequest = 0;
            return true;
        } catch (RuntimeException failure) {
            uncertain = true;
            return false;
        }
    }

    /** 0 = unavailable, 1 = ordinary, 2 = superheated. Never complete a prepaid cycle with another fuel. */
    public int select(int required, int ordinaryAvailable, int heatedAvailable) {
        if (uncertain) return 0;
        if (prepaid > 0)
            return prepaid + (superheated ? heatedAvailable : ordinaryAvailable) >= required ? (superheated ? 2 : 1)
                : 0;
        if (heatedAvailable >= required) return 2;
        return ordinaryAvailable >= required ? 1 : 0;
    }

    public void paid(int amount, boolean heated) {
        if (uncertain || amount < 0 || prepaid > 0 && heated != superheated)
            throw new IllegalArgumentException("Drill payment must retain its steam identity");
        if (amount == 0) return;
        prepaid += amount;
        unresolvedRequest = Math.max(0, unresolvedRequest - amount);
        superheated = heated;
    }

    public void spend(int required) {
        if (uncertain || required <= 0 || prepaid < required) throw new IllegalStateException("Unpaid drill cycle");
        prepaid -= required;
        if (prepaid == 0) superheated = false;
    }

    static int workPerTick(SteamFuel fuel) {
        return fuel == SteamFuel.SUPERHEATED || fuel == SteamFuel.DENSE_SUPERHEATED ? fuel.speed() : 1;
    }

    static int restoredWorkPerTick(int savedWorkPerTick, SteamFuel fuel) {
        // Six-tier saves without this field advanced a committed cycle at the steam's full speed.
        if (fuel != null && (savedWorkPerTick == 0 || savedWorkPerTick == fuel.speed())) return fuel.speed();
        return workPerTick(fuel);
    }

    public static int output(int tier, int efficiency, int mode, boolean nether, boolean heated) {
        int maximum = WATER_CAPACITY[tier >= 1 && tier <= 6 ? tier - 1 : 1];
        int output = (int) (200 + Math.max(0, Math.min(10_000, efficiency)) / 10_000F * (maximum - 200));
        if (mode == 1) output = (int) (output * .20);
        else if (mode == 2) output = (int) (output * .10);
        else if (mode == 3) output = (int) (output * (nether ? .05 : .005));
        // Only the legacy prepaid cycle retains the original superheated output bonus.
        return output * (heated ? 2 : 1);
    }
}
