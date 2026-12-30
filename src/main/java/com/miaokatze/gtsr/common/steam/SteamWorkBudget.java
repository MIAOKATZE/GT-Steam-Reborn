// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.steam;

import java.util.List;

import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.machine.base.MTESteamCoolingHatch;

import gregtech.api.metatileentity.implementations.MTEHatch;

/** Exact work fractions and the stored-EU receipts used by independently settled steam machines. */
public final class SteamWorkBudget {

    private SteamWorkBudget() {}

    public static long charge(long total, int duration, int offset, int work) {
        long remainder = total % duration;
        return total / duration * work + remainder * (offset + work) / duration - remainder * offset / duration;
    }

    public static long peak(long total, int duration, int work) {
        long fractional = total % duration * work;
        return total / duration * work + fractional / duration + (fractional % duration == 0 ? 0 : 1);
    }

    public static boolean hasEnergy(long required, Iterable<? extends MTEHatch> hatches) {
        for (MTEHatch hatch : hatches) {
            if (required == 0) return true;
            if (hatch.isValid()) required -= Math.min(
                required,
                hatch.getBaseMetaTileEntity()
                    .getStoredEU());
        }
        return required == 0;
    }

    public static long takeEnergy(long required, Iterable<? extends MTEHatch> hatches) {
        long paid = 0;
        for (MTEHatch hatch : hatches) {
            if (paid == required) break;
            if (!hatch.isValid()) continue;
            var base = hatch.getBaseMetaTileEntity();
            long share = Math.min(required - paid, base.getStoredEU());
            if (share > 0 && base.decreaseStoredEnergyUnits(share, false)) paid += share;
        }
        return paid;
    }

    public static boolean hasCoolingRoom(SteamFuelAccount account, SteamFuel fuel, long work,
        List<? extends MTESteamCoolingHatch> hatches) {
        return hasCoolingRoom(account, fuel, work, fuel.billingDivisor(), hatches);
    }

    public static boolean hasCoolingRoom(SteamFuelAccount account, SteamFuel fuel, long work, int divisor,
        List<? extends MTESteamCoolingHatch> hatches) {
        if (hatches.isEmpty()) return true;
        long returns = account.predictedCoolant(fuel, work, divisor);
        if (account.fuel() == fuel) returns += Math.min(Long.MAX_VALUE - returns, account.pendingCoolant());
        if (returns == 0) return true;
        var coolant = fuel.coolant();
        if (coolant == null) return false;
        for (MTESteamCoolingHatch hatch : hatches) {
            if (hatch.isValid()) returns -= hatch
                .acceptCoolingFluid(new FluidStack(coolant, (int) Math.min(Integer.MAX_VALUE, returns)), false);
            if (returns == 0) return true;
        }
        return false;
    }
}
