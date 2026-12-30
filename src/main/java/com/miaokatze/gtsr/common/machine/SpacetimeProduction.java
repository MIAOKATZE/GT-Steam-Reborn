// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.interfaces.IOutputHatch;
import gregtech.api.util.FluidEjectionHelper;
import gregtech.api.util.OverclockCalculator;

/** Only raw gases collected by the six biomes. Saves use registry names, never mask positions. */
public final class SpacetimeProduction {

    public static final long PRODUCTION = 1L << 62;
    public static final long LUV = 32_768L;
    public static final List<String> FLUIDS = Collections.unmodifiableList(
        Arrays
            .asList("wastesigh", "thickgrease", "metalgrit", "umbralmire", "sanzu_residual_steam", "withered_breath"));
    public static final long ALL = (1L << FLUIDS.size()) - 1;
    private static final int LITRES_PER_TICK = 1_000_000 / (20 * 20);
    // Forge stacks have a signed int amount. One more perfect OC would overflow a single tick.
    private static final int MAX_OC = (31 - Integer.numberOfLeadingZeros(Integer.MAX_VALUE / LITRES_PER_TICK)) / 2;
    private static final String SELECTION = "SpacetimeFluids", MODE = "SpacetimeProduction";

    private SpacetimeProduction() {}

    public static boolean producing(long setting) {
        return (setting & PRODUCTION) != 0;
    }

    public static boolean valid(long setting) {
        return (setting & ~(ALL | PRODUCTION)) == 0 && (!producing(setting) || (setting & ALL) != 0);
    }

    static void save(NBTTagCompound tag, long setting) {
        NBTTagCompound fluids = new NBTTagCompound();
        for (int i = 0; i < FLUIDS.size(); i++) if ((setting & 1L << i) != 0) fluids.setBoolean(FLUIDS.get(i), true);
        tag.setTag(SELECTION, fluids);
        tag.setBoolean(MODE, producing(setting));
    }

    static long load(NBTTagCompound tag) {
        NBTTagCompound fluids = tag.getCompoundTag(SELECTION);
        long setting = tag.getBoolean(MODE) ? PRODUCTION : 0;
        for (int i = 0; i < FLUIDS.size(); i++) if (fluids.getBoolean(FLUIDS.get(i))) setting |= 1L << i;
        return setting;
    }

    public static long baseCost(long setting) {
        int count = Long.bitCount(setting & ALL);
        return count == 0 ? 0 : LUV / 2 * (count + 1);
    }

    public static long totalPerSecond(long setting, int litresPerTick) {
        return producing(setting) ? litresPerTick * 20L * Long.bitCount(setting & ALL) : 0;
    }

    /** A disconnected draft still shows the minimum supply and the matching base yield. */
    public static Rate rated(long setting, long power) {
        return rate(setting, Math.max(baseCost(setting), power));
    }

    public static final class Rate {

        public final int litres;
        public final long cost;

        private Rate(int litres, long cost) {
            this.litres = litres;
            this.cost = cost;
        }

        public int multiplier() {
            return litres / LITRES_PER_TICK;
        }

        List<FluidStack> outputs(long setting) {
            List<FluidStack> outputs = new ArrayList<>();
            for (int i = 0; i < FLUIDS.size(); i++) {
                if ((setting & 1L << i) == 0) continue;
                FluidStack stack = FluidRegistry.getFluidStack(FLUIDS.get(i), litres);
                if (stack == null) return Collections.emptyList();
                outputs.add(stack);
            }
            return outputs;
        }
    }

    /** Ask GT to respect ME cell checks and shared capacity. The caller commits only after paying for this tick. */
    static FluidEjectionHelper reserve(List<FluidStack> outputs, List<? extends IOutputHatch> hatches) {
        if (outputs.isEmpty() || hatches.isEmpty()) return null;
        var transaction = new FluidEjectionHelper(hatches, true, true);
        return transaction.ejectFluids(outputs, 1) == 1 ? transaction : null;
    }

    public static Rate rate(long setting, long power) {
        long base = baseCost(setting);
        if (base == 0 || power < base) return new Rate(0, base);
        var calculator = new OverclockCalculator().setRecipeEUt(base)
            .setEUt(power)
            .setDuration(400)
            .setAmperageOC(true)
            .enablePerfectOC()
            .setMaxOverclocks(MAX_OC)
            .calculate();
        // Stream the exact fraction each tick, including the sub-tick part of a 400-tick cycle.
        return new Rate(LITRES_PER_TICK << (2 * calculator.getPerformedOverclocks()), calculator.getConsumption());
    }
}
