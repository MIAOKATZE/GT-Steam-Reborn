// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.terminal.entanglement;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;

import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.common.tileentities.machines.MTEHatchInputME;

/** Per-position, per-fluid limits. Probing never calls drain(false), including on GT594 ME hatches. */
public final class EntanglementInputs {

    public static final int KINDS = 9;
    private static final int MAX_LIMITS = 8192;
    private static final String[] NORMAL = { "steam", "ic2superheatedsteam", "supercriticalsteam", "pyrotheum",
        "cryotheum", "ic2uumatter", "densesteam", "densesuperheatedsteam", "densesupercriticalsteam" };
    private static final String[] DENSE = { "densesteam", "densesuperheatedsteam", "densesupercriticalsteam",
        "pyrotheum", "cryotheum", "ic2uumatter", "steam", "ic2superheatedsteam", "supercriticalsteam" };
    private static final Pattern LIMIT_KEY_PATTERN = Pattern.compile("-?\\d{1,10},-?\\d{1,10},-?\\d{1,10},[0-8]");
    private static final Comparator<Input> INPUT_ORDER = Comparator.comparingInt((Input input) -> input.x)
        .thenComparingInt(input -> input.y)
        .thenComparingInt(input -> input.z)
        .thenComparingInt(input -> input.kind);
    private static final FluidStack[] NORMAL_PROBES = new FluidStack[KINDS];
    private static final FluidStack[] DENSE_PROBES = new FluidStack[KINDS];

    private final Map<String, Long> limits = new LinkedHashMap<>();
    private final long[] kindAmountsScratch = new long[KINDS];
    private final FluidStack[] activeProbesScratch = new FluidStack[KINDS];
    private int revision;

    /**
     * Pure-Java accumulation and limit-resolution helper for {@link #collect}.
     * Zero MC/GT dependencies so property tests can verify exact equivalence against legacy scans.
     */
    public static final class HatchFluidAccumulator {

        public static long saturatingAdd(long first, long second) {
            return second > Long.MAX_VALUE - first ? Long.MAX_VALUE : first + second;
        }

        public static long accumulate(long current, long present, boolean meHatch) {
            if (present <= 0L) return current;
            return meHatch ? Math.max(current, present) : saturatingAdd(current, present);
        }

        public static String key(int x, int y, int z, int kind) {
            return x + "," + y + "," + z + "," + kind;
        }

        public static long resolveLimit(Map<String, Long> limits, int x, int y, int z, int kind) {
            if (limits == null || limits.isEmpty()) return -1L;
            return limits.getOrDefault(key(x, y, z, kind), -1L);
        }

        public static long requestedAmount(long stored, long limit) {
            long clamped = Math.max(0L, stored);
            return limit < 0L ? clamped : Math.min(clamped, limit);
        }
    }

    public static final class Input {

        public final MTEHatch hatch;
        public final int x, y, z, kind;
        public final long stored, limit;
        public final String key;
        private final FluidStack probe;

        Input(MTEHatch hatch, int kind, FluidStack probe, long stored, long limit) {
            this.hatch = hatch;
            IGregTechTileEntity base = hatch.getBaseMetaTileEntity();
            x = base.getXCoord();
            y = base.getYCoord();
            z = base.getZCoord();
            this.kind = kind;
            this.probe = probe;
            this.stored = Math.max(0, stored);
            this.limit = limit;
            key = key(x, y, z, kind);
        }

        Input(MTEHatch hatch, int x, int y, int z, int kind, FluidStack probe, long stored, long limit, String key) {
            this.hatch = hatch;
            this.x = x;
            this.y = y;
            this.z = z;
            this.kind = kind;
            this.probe = probe;
            this.stored = Math.max(0, stored);
            this.limit = limit;
            this.key = key;
        }

        public long requested() {
            return limit < 0 ? stored : Math.min(stored, limit);
        }
    }

    public static String key(int x, int y, int z, int kind) {
        return x + "," + y + "," + z + "," + kind;
    }

    private static FluidStack cachedProbe(boolean critical, int kind) {
        if (!EntanglementMath.supported(critical, kind)) return null;
        FluidStack[] cache = critical ? DENSE_PROBES : NORMAL_PROBES;
        FluidStack probe = cache[kind];
        if (probe != null) return probe;
        FluidStack resolved = FluidRegistry.getFluidStack((critical ? DENSE : NORMAL)[kind], 1);
        if (kind == 5 && resolved == null) resolved = FluidRegistry.getFluidStack("uumatter", 1);
        if (resolved != null) cache[kind] = resolved;
        return resolved;
    }

    public static FluidStack fluid(boolean critical, int kind) {
        FluidStack probe = cachedProbe(critical, kind);
        return probe == null ? null : probe.copy();
    }

    public static long stored(MTEHatch hatch, FluidStack probe) {
        if (probe == null) return 0;
        FluidTankInfo[] tanks = GTSRHatchFluidAccess.inputTanks(hatch);
        if (tanks == null || tanks.length == 0) return 0;
        boolean isMeHatch = hatch instanceof MTEHatchInputME;
        long amount = 0;
        for (FluidTankInfo tank : tanks) {
            if (tank == null || tank.fluid == null || tank.fluid.amount <= 0 || !tank.fluid.isFluidEqual(probe)) {
                continue;
            }
            // Stocking ME slots can report the same network inventory more than once.
            amount = HatchFluidAccumulator.accumulate(amount, tank.fluid.amount, isMeHatch);
        }
        return amount;
    }

    public List<Input> collect(List<MTEHatch> hatches, boolean critical) {
        if (hatches == null || hatches.isEmpty()) return Collections.emptyList();
        int kindCount = KINDS;
        boolean anyProbe = false;
        for (int kind = 0; kind < kindCount; kind++) {
            FluidStack probe = cachedProbe(critical, kind);
            activeProbesScratch[kind] = probe;
            if (probe != null) anyProbe = true;
        }
        if (!anyProbe) return Collections.emptyList();

        List<Input> inputs = null;
        boolean hasLimits = !limits.isEmpty();
        for (MTEHatch hatch : hatches) {
            if (hatch == null) continue;
            IGregTechTileEntity base = hatch.getBaseMetaTileEntity();
            if (base == null) continue;
            FluidTankInfo[] tanks = GTSRHatchFluidAccess.inputTanks(hatch);
            if (tanks == null || tanks.length == 0) continue;

            Arrays.fill(kindAmountsScratch, 0, kindCount, 0L);
            boolean isMeHatch = hatch instanceof MTEHatchInputME;
            boolean anyFound = false;
            for (FluidTankInfo tank : tanks) {
                if (tank == null || tank.fluid == null || tank.fluid.amount <= 0) continue;
                long present = tank.fluid.amount;
                for (int kind = 0; kind < kindCount; kind++) {
                    FluidStack probe = activeProbesScratch[kind];
                    if (probe != null && tank.fluid.isFluidEqual(probe)) {
                        kindAmountsScratch[kind] = HatchFluidAccumulator
                            .accumulate(kindAmountsScratch[kind], present, isMeHatch);
                        anyFound = true;
                        break;
                    }
                }
            }
            if (!anyFound) continue;

            int x = base.getXCoord();
            int y = base.getYCoord();
            int z = base.getZCoord();
            for (int kind = 0; kind < kindCount; kind++) {
                long amount = kindAmountsScratch[kind];
                if (amount <= 0L) continue;
                String key = key(x, y, z, kind);
                long limit = hasLimits ? limits.getOrDefault(key, -1L) : -1L;
                if (inputs == null) inputs = new ArrayList<>();
                inputs.add(new Input(hatch, x, y, z, kind, activeProbesScratch[kind], amount, limit, key));
            }
        }
        if (inputs == null) return Collections.emptyList();
        if (inputs.size() > 1) inputs.sort(INPUT_ORDER);
        return inputs;
    }

    public static long add(long first, long second) {
        return second > Long.MAX_VALUE - first ? Long.MAX_VALUE : first + second;
    }

    public long drain(List<Input> inputs, int kind) {
        if (inputs == null || inputs.isEmpty()) return 0L;
        long total = 0;
        for (Input input : inputs) {
            if (input.kind != kind || input.probe == null) continue;
            long remaining = input.requested();
            while (remaining > 0) {
                FluidStack request = input.probe.copy();
                request.amount = (int) Math.min(Integer.MAX_VALUE, remaining);
                FluidStack got = input.hatch.drain(ForgeDirection.UNKNOWN, request, true);
                if (got == null || got.amount <= 0) break;
                int actual = (int) Math.min(remaining, got.amount);
                total = add(total, actual);
                remaining -= actual;
            }
        }
        return total;
    }

    public int revision() {
        return revision;
    }

    /** Call only on the server thread, after resolving all edited keys against current input hatches. */
    public boolean apply(Map<String, Long> changes, int expectedRevision) {
        return apply(changes, expectedRevision, false);
    }

    public boolean apply(Map<String, Long> changes, int expectedRevision, boolean reset) {
        if (expectedRevision != revision || changes.size() > 6) return false;
        int size = reset ? 0 : limits.size();
        for (Map.Entry<String, Long> change : changes.entrySet()) {
            if (change.getValue() < -1) return false;
            if (change.getValue() >= 0 && (reset || !limits.containsKey(change.getKey()))) size++;
            if (!reset && change.getValue() == -1 && limits.containsKey(change.getKey())) size--;
        }
        if (size > MAX_LIMITS) return false;
        if (reset) limits.clear();
        for (Map.Entry<String, Long> change : changes.entrySet()) {
            if (change.getValue() < 0) limits.remove(change.getKey());
            else limits.put(change.getKey(), change.getValue());
        }
        revision++;
        return true;
    }

    public boolean reset(int expectedRevision) {
        if (expectedRevision != revision) return false;
        limits.clear();
        revision++;
        return true;
    }

    public void save(NBTTagCompound nbt) {
        NBTTagList list = new NBTTagList();
        for (Map.Entry<String, Long> entry : limits.entrySet()) {
            NBTTagCompound item = new NBTTagCompound();
            item.setString("input", entry.getKey());
            item.setLong("limit", entry.getValue());
            list.appendTag(item);
        }
        nbt.setTag("entanglementInputLimits", list);
    }

    public void load(NBTTagCompound nbt) {
        limits.clear();
        revision = 0;
        NBTTagList list = nbt.getTagList("entanglementInputLimits", 10);
        for (int i = 0; i < Math.min(MAX_LIMITS, list.tagCount()); i++) {
            NBTTagCompound item = list.getCompoundTagAt(i);
            String key = item.getString("input");
            if (LIMIT_KEY_PATTERN.matcher(key)
                .matches() && item.hasKey("limit", 4)
                && item.getLong("limit") >= 0) {
                limits.put(key, item.getLong("limit"));
            }
        }
    }
}
