// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.turbine;

import java.util.function.Function;

import com.miaokatze.gtsr.common.steam.SteamFuel;

/** Per-tick generation truncates to whole EU. Prepaid whole EU retain the legacy 1/200 EU credit unit. */
public final class HeavySteamTurbineCycle {

    public static final int BRONZE_OUTPUT_EUT = 256;
    public static final int STEEL_OUTPUT_EUT = 1024;
    public static final int ENERGY_UNITS_PER_EU = 200;
    public static final int STEAM_PER_WATER = 160;
    public static final int TICKS_PER_SECOND = 20;

    private HeavySteamTurbineCycle() {}

    public static int output(int tier) {
        return switch (tier) {
            case 1 -> BRONZE_OUTPUT_EUT;
            case 2 -> STEEL_OUTPUT_EUT;
            case 3 -> 4_096;
            case 4 -> 8_192;
            case 5 -> 16_384;
            case 6 -> 32_768;
            default -> 0;
        };
    }

    public static int ratedSteam(int tier, boolean superheated) {
        return ratedSteam(tier, superheated ? SteamFuel.SUPERHEATED : SteamFuel.STEAM);
    }

    public static int ratedSteam(int tier, SteamFuel fuel) {
        return fuel == null || !fuel.isAllowed(tier) ? 0 : output(tier) * (fuel.condenses() ? 2 : 1);
    }

    public static int efficiencyLimit(int tier, boolean superheated) {
        return efficiencyLimit(tier, superheated ? SteamFuel.SUPERHEATED : SteamFuel.STEAM);
    }

    public static int efficiencyLimit(int tier, SteamFuel fuel) {
        if (fuel == null || !fuel.isAllowed(tier)) return 0;
        if (fuel.isSupercritical()) return tier == 5 ? 300 : 325;
        if (fuel.condenses()) {
            return switch (tier) {
                case 1 -> 125;
                case 2 -> 150;
                case 3 -> 165;
                case 4 -> 180;
                case 5 -> 195;
                case 6 -> 210;
                default -> 0;
            };
        }
        return switch (tier) {
            case 2 -> 200;
            case 3 -> 220;
            case 4 -> 235;
            case 5 -> 250;
            case 6 -> 275;
            default -> 0;
        };
    }

    public static int warmUp(int efficiency, int limit, boolean fullFlowSecond) {
        if (efficiency < 100) return Math.min(100, efficiency + 2);
        return fullFlowSecond && efficiency < limit ? efficiency + 1 : efficiency;
    }

    public static int coolDown(int efficiency) {
        return Math.max(0, efficiency - 10);
    }

    /** A null preview means no stock; keep a blocked stocked kind for the existing failure path. */
    public static SteamFuel selectFuel(int tier, int prepaidOrdinarySteam, Function<SteamFuel, Settlement> preview) {
        if (prepaidOrdinarySteam > 0) return SteamFuel.STEAM;
        SteamFuel firstStocked = null;
        SteamFuel partialFlow = null;
        for (SteamFuel candidate : SteamFuel.PRIORITY) {
            if (!candidate.isAllowed(tier)) continue;
            if (partialFlow != null && partialFlow.speed() != candidate.speed()) return partialFlow;
            Settlement plan = preview.apply(candidate);
            if (plan == null) continue;
            if (firstStocked == null) firstStocked = candidate;
            if (plan.fullFlow()) return candidate;
            if (partialFlow == null && plan.steam() > 0) partialFlow = candidate;
        }
        return partialFlow != null ? partialFlow : firstStocked;
    }

    /** Discard sub-EU generation each tick; retain prepaid whole EU from litre rounding or refused output. */
    public static Settlement settle(int tier, boolean superheated, int efficiency, int credit, int availableSteam,
        long outputRoom, int coolantSteamRoom) {
        return settle(
            tier,
            superheated ? SteamFuel.SUPERHEATED : SteamFuel.STEAM,
            efficiency,
            credit,
            availableSteam,
            outputRoom,
            coolantSteamRoom);
    }

    public static Settlement settle(int tier, SteamFuel fuel, int efficiency, int credit, int availableSteam,
        long outputRoom, int coolantSteamRoom) {
        int rated = ratedSteam(tier, fuel);
        int prepaidEU = credit / ENERGY_UNITS_PER_EU;
        if (outputRoom <= 0) return new Settlement(0, 0, prepaidEU * ENERGY_UNITS_PER_EU, 0, false);
        if (rated == 0) {
            int output = (int) Math.min(outputRoom, prepaidEU);
            return new Settlement(0, output, (prepaidEU - output) * ENERGY_UNITS_PER_EU, 0, false);
        }
        int flow = Math.min(rated, Math.min(availableSteam, coolantSteamRoom));
        int limitedEfficiency = Math.min(efficiency, efficiencyLimit(tier, fuel));
        int unitEnergy = limitedEfficiency * (fuel.condenses() ? 1 : 2);
        long fullFlowOutput = prepaidEU + (long) rated * unitEnergy / ENERGY_UNITS_PER_EU;
        boolean fullFlow = flow == rated && outputRoom >= fullFlowOutput;
        int effectiveEfficiency = fullFlow ? limitedEfficiency : Math.min(100, limitedEfficiency);
        unitEnergy = effectiveEfficiency * (fuel.condenses() ? 1 : 2);
        if (unitEnergy > 0 && !fullFlow) {
            long demand = Math.max(0L, outputRoom - prepaidEU) * ENERGY_UNITS_PER_EU;
            flow = (int) Math.min(flow, (demand + unitEnergy - 1) / unitEnergy);
        }
        int energy = prepaidEU + (int) ((long) flow * unitEnergy / ENERGY_UNITS_PER_EU);
        int output = (int) Math.min(outputRoom, energy);
        return new Settlement(
            flow,
            output,
            (energy - output) * ENERGY_UNITS_PER_EU,
            effectiveEfficiency,
            fullFlow && flow == rated);
    }

    public static long usableDynamoCapacity(long voltage, long amperes, long capacity, long stored) {
        return Math.min(voltage * amperes, Math.max(0, capacity - stored));
    }

    public static final class Settlement {

        private final int steam, output, credit, efficiency;
        private final boolean fullFlow;

        private Settlement(int steam, int output, int credit, int efficiency, boolean fullFlow) {
            this.steam = steam;
            this.output = output;
            this.credit = credit;
            this.efficiency = efficiency;
            this.fullFlow = fullFlow;
        }

        public int steam() {
            return steam;
        }

        public int output() {
            return output;
        }

        public int credit() {
            return credit;
        }

        public int efficiency() {
            return efficiency;
        }

        public boolean fullFlow() {
            return fullFlow;
        }
    }

    /**
     * Pure-Java transient reload guard for a warm heavy turbine whose required ports or fuel
     * arrive asynchronously after a chunk reload. Preserves work switch and rotor heat until
     * the first fueled tick, player disable, non-structural shutdown, or grace expiry.
     */
    public static final class ReloadGuard {

        public static final int GRACE_TICKS = 200;

        private int remaining;

        public void onLoad(int savedEfficiency) {
            remaining = savedEfficiency > 0 ? GRACE_TICKS : 0;
        }

        public boolean isGuarding() {
            return remaining > 0;
        }

        public int remainingTicks() {
            return remaining;
        }

        public void finish() {
            remaining = 0;
        }

        public boolean shouldSuppressStructureStop(boolean structureIncomplete) {
            return remaining > 0 && structureIncomplete;
        }

        public boolean shouldFreezeCounters(boolean workedThisTick) {
            return remaining > 0 && !workedThisTick;
        }

        public boolean shouldRecheckStructure(boolean formed, boolean allowedToWork, long tick) {
            return remaining > 0 && allowedToWork && !formed && tick > 1 && tick % TICKS_PER_SECOND == 0;
        }

        public void onTickEnd(boolean allowedToWork, boolean workedThisTick, boolean recoveringStructure) {
            if (remaining <= 0) return;
            if (!allowedToWork || workedThisTick) {
                remaining = 0;
                return;
            }
            if (!recoveringStructure) {
                remaining--;
            }
        }
    }
}
