// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.steam;

import net.minecraft.nbt.NBTTagCompound;

/** Integer fuel credit and physical cooling obligations for the most recently used steam kind. */
public final class SteamFuelAccount {

    public static final int STEAM_PER_WATER = 160;

    private SteamFuel fuel;
    private long credit;
    private int waterRemainder;
    private long pendingCoolant;

    public SteamFuel fuel() {
        return fuel;
    }

    public long pendingCoolant() {
        return pendingCoolant;
    }

    public long available(SteamFuel candidate) {
        return candidate == fuel ? credit : 0;
    }

    /** Requote paid fuel in the new work units while keeping already accrued physical returns. */
    public SteamFuelAccount withBillingDivisor(int previousDivisor, int nextDivisor) {
        if (fuel == null || previousDivisor == nextDivisor) return this;
        var rebased = new SteamFuelAccount();
        rebased.fuel = fuel;
        rebased.waterRemainder = waterRemainder;
        rebased.pendingCoolant = pendingCoolant;
        long whole = credit / previousDivisor;
        long fraction = credit % previousDivisor;
        // A partially spent litre still owes one physical return when its last work unit is used.
        long remaining = fraction == 0 ? 0 : Math.max(1, fraction * nextDivisor / previousDivisor);
        rebased.credit = Math.addExact(Math.multiplyExact(whole, nextDivisor), remaining);
        return rebased;
    }

    public int predictedCoolant(SteamFuel candidate, int work, int divisor) {
        return (int) Math.min(Integer.MAX_VALUE, predictedCoolant(candidate, (long) work, divisor));
    }

    public long predictedCoolant(SteamFuel candidate, long work, int divisor) {
        long consumed = work / divisor + (work % divisor + startedUnit(candidate, divisor)) / divisor;
        if (!candidate.condenses()) return consumed;

        int density = candidate.density();
        int carriedWater = candidate == fuel ? waterRemainder : 0;
        long whole = consumed / STEAM_PER_WATER;
        long tail = (consumed % STEAM_PER_WATER * density + carriedWater) / STEAM_PER_WATER;
        return whole > (Long.MAX_VALUE - tail) / density ? Long.MAX_VALUE : whole * density + tail;
    }

    public int coolantWorkLimit(SteamFuel candidate, int room, int divisor, int maximum) {
        long raw = candidate.condenses()
            ? ((long) room * STEAM_PER_WATER + STEAM_PER_WATER - 1 - (candidate == fuel ? waterRemainder : 0))
                / candidate.density()
            : room;
        return (int) Math.max(0, Math.min(maximum, (raw + 1) * divisor - 1 - startedUnit(candidate, divisor)));
    }

    private long startedUnit(SteamFuel candidate, int divisor) {
        return (divisor - available(candidate) % divisor) % divisor;
    }

    public void takeCoolant(int amount) {
        if (amount <= 0) return;
        pendingCoolant = Math.max(0L, pendingCoolant - amount);
    }

    public void importLegacyCooling(long steam, long superheated) {
        if (fuel == SteamFuel.STEAM) {
            pendingCoolant = steam / STEAM_PER_WATER;
            waterRemainder = (int) (steam % STEAM_PER_WATER);
        } else if (fuel == SteamFuel.SUPERHEATED) {
            pendingCoolant = superheated;
        }
    }

    public long required(SteamFuel candidate, long work, int divisor) {
        long unpaid = Math.max(0, work - (candidate == fuel ? credit : 0));
        return divideUp(unpaid, divisor);
    }

    public boolean credit(SteamFuel candidate, int actualAmount, int divisor) {
        return credit(candidate, (long) actualAmount, divisor);
    }

    public boolean credit(SteamFuel candidate, long actualAmount, int divisor) {
        if (actualAmount <= 0) return false;
        boolean changed = candidate != fuel;
        long nextCredit = Math.addExact(changed ? 0 : credit, Math.multiplyExact(actualAmount, divisor));
        if (changed) {
            fuel = candidate;
            waterRemainder = 0;
            pendingCoolant = 0;
        }
        credit = nextCredit;
        return changed;
    }

    public boolean spend(SteamFuel candidate, long work, int divisor) {
        return spend(candidate, work, divisor, true);
    }

    public boolean spend(SteamFuel candidate, long work, int divisor, boolean collectCooling) {
        if (candidate != fuel || credit < work) return false;
        long nextCredit = Math.subtractExact(credit, work);
        long consumed = divideUp(credit, divisor) - divideUp(nextCredit, divisor);
        // No ledger field may change until the complete physical return fits.
        if (collectCooling) {
            if (fuel.condenses()) {
                int density = fuel.density();
                long tail = consumed % STEAM_PER_WATER * density + waterRemainder;
                long whole = Math.multiplyExact(consumed / STEAM_PER_WATER, density);
                pendingCoolant = Math.addExact(pendingCoolant, Math.addExact(whole, tail / STEAM_PER_WATER));
                waterRemainder = (int) (tail % STEAM_PER_WATER);
            } else {
                pendingCoolant = Math.addExact(pendingCoolant, consumed);
            }
        }
        credit = nextCredit;
        return true;
    }

    public NBTTagCompound save() {
        NBTTagCompound nbt = new NBTTagCompound();
        if (fuel != null) nbt.setString("fuel", fuel.name());
        nbt.setLong("credit", credit);
        nbt.setInteger("water", waterRemainder);
        nbt.setLong("coolant", pendingCoolant);
        return nbt;
    }

    public void load(NBTTagCompound nbt) {
        fuel = SteamFuel.load(nbt.getString("fuel"));
        credit = fuel == null ? 0 : Math.max(0, nbt.getLong("credit"));
        waterRemainder = fuel == null ? 0 : Math.floorMod(nbt.getInteger("water"), STEAM_PER_WATER);
        pendingCoolant = fuel == null ? 0 : Math.max(0, nbt.getLong("coolant"));
    }

    private static long divideUp(long amount, int divisor) {
        return amount / divisor + (amount % divisor == 0 ? 0 : 1);
    }
}
