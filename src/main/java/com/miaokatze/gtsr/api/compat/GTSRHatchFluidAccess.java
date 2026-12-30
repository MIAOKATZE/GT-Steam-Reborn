// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.api.compat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntConsumer;

import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;

import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.LongFluidSource;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalInputME;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.MachineSource;
import appeng.api.storage.data.IAEFluidStack;
import appeng.me.GridAccessException;
import appeng.me.helpers.AENetworkProxy;
import appeng.util.Platform;
import appeng.util.item.AEFluidStack;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInputDebug;
import gregtech.api.util.GTUtility;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gregtech.common.tileentities.machines.IDualInputInventory;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputME;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputSlave;
import gregtech.common.tileentities.machines.MTEHatchInputME;

/**
 * GT265 工作流体访问。扣除方法返回实际支付量，部分支付由调用方持久化托管。
 * 原生 ME 使用公开网络代理实扣，避免配方窗口内 drain 仅修改虚拟 extracted。
 * 原生 PatternSlot 是 AE 已投料的持久引用；Slave 归并到真实 master。
 * 未知第三方 dual 必须另行适配，不能假设其数组可写且持久。
 */
public final class GTSRHatchFluidAccess {

    private static final WeakHashMap<IActionHost, MachineSource> MACHINE_SOURCES = new WeakHashMap<>();
    private static final ConcurrentHashMap<Fluid, IAEFluidStack> AE_FLUID_PROTOTYPES = new ConcurrentHashMap<>();

    private GTSRHatchFluidAccess() {}

    private static MachineSource machineSourceOf(MTEHatchInputME me) {
        IActionHost host = (IActionHost) me.getBaseMetaTileEntity();
        synchronized (MACHINE_SOURCES) {
            MachineSource cached = MACHINE_SOURCES.get(host);
            if (cached == null) {
                cached = new MachineSource(host);
                MACHINE_SOURCES.put(host, cached);
            }
            return cached;
        }
    }

    private static IAEFluidStack createAeFluidRequest(FluidStack identity, long amount) {
        IAEFluidStack request;
        if (identity.tag == null) {
            Fluid fluid = identity.getFluid();
            IAEFluidStack prototype = AE_FLUID_PROTOTYPES.get(fluid);
            if (prototype == null && fluid != null) {
                prototype = AEFluidStack.create(new FluidStack(fluid, 1));
                if (prototype != null) {
                    AE_FLUID_PROTOTYPES.putIfAbsent(fluid, prototype);
                }
            }
            request = prototype != null ? prototype.copy() : AEFluidStack.create(new FluidStack(identity, 1));
        } else {
            request = AEFluidStack.create(new FluidStack(identity, 1));
        }
        if (request != null) {
            request.setStackSize(amount);
        }
        return request;
    }

    private static boolean isMeConfigured(MTEHatchInputME me, FluidStack identity) {
        if (me.getClass() != MTEHatchInputME.class || !me.isAllowedToWork()) return false;
        for (FluidStack fluid : me.getStoredFluids()) {
            if (fluid != null && fluid.isFluidEqual(identity)) return true;
        }
        return false;
    }

    private static MTEHatch resolveSingleHatch(List<? extends MTEHatch> hatches) {
        MTEHatch hatch = hatches.get(0);
        if (hatch == null || !hatch.isValid()) return null;
        if (hatch instanceof MTEHatchInputME me) {
            if (me.getClass() != MTEHatchInputME.class && me.getClass() != MTEHatchCriticalInputME.class) return null;
            if (me.getClass() == MTEHatchCriticalInputME.class) {
                try {
                    me.getProxy()
                        .getStorage()
                        .getFluidInventory();
                } catch (GridAccessException unavailable) {
                    return null;
                }
            }
        }
        return hatch;
    }

    private static long probeSingleHatchAmount(MTEHatch hatch, FluidStack identity, long amount) {
        return hatch instanceof MTEHatchInputME me ? probeMeFluidAmount(me, identity, amount)
            : probeOrdinaryFluidAmount(hatch, identity, amount);
    }

    public static FluidStack probeFluidAmount(MTEHatch hatch, Fluid fluid, int amount) {
        return fluid == null ? null : probeFluidAmount(hatch, new FluidStack(fluid, amount));
    }

    public static FluidStack probeFluidAmount(MTEHatch hatch, FluidStack want) {
        if (hatch == null || want == null || want.amount <= 0) return null;
        long available = probeSingleHatchAmount(hatch, want, want.amount);
        if (available <= 0) return null;
        FluidStack result = want.copy();
        result.amount = (int) available;
        return result;
    }

    private static long probeMeFluidAmount(MTEHatchInputME me, FluidStack identity, long amount) {
        if (me.getClass() == MTEHatchCriticalInputME.class) {
            return accessCriticalFluid((MTEHatchCriticalInputME) me, identity, amount, false);
        }
        if (!isMeConfigured(me, identity)) return 0;
        IAEFluidStack request = createAeFluidRequest(identity, amount);
        if (request == null) return 0;
        try {
            IAEFluidStack available = me.getProxy()
                .getStorage()
                .getFluidInventory()
                .extractItems(request, Actionable.SIMULATE, machineSourceOf(me));
            return available == null ? 0 : Math.min(amount, available.getStackSize());
        } catch (GridAccessException unavailable) {
            return 0;
        }
    }

    private static long accessCriticalFluid(MTEHatchCriticalInputME hatch, FluidStack identity, long amount,
        boolean consume) {
        LongFluidSource best = null;
        long available = 0;
        for (int slot = 0; slot < MTEHatchInputME.SLOT_COUNT; slot++) {
            LongFluidSource source = hatch.getLongInputSource(slot);
            if (source == null || !source.prototype()
                .isFluidEqual(identity)) continue;
            long offered = source.extract(Math.min(amount, hatch.getLongSlotLimit(slot)), false);
            if (offered > available) {
                best = source;
                available = offered;
            }
        }
        return consume && best != null ? best.extract(available, true) : available;
    }

    /** GT's Debug Input Hatch exposes all phantom slots via getFluidList(), but only the first via getFluid(). */
    public static FluidTankInfo[] inputTanks(MTEHatch hatch) {
        if (!(hatch instanceof MTEHatchInputDebug debug)) return hatch.getTankInfo(ForgeDirection.UNKNOWN);
        FluidStack[] slots = debug.getFluidList();
        FluidTankInfo[] tanks = new FluidTankInfo[slots.length];
        for (int slot = 0; slot < slots.length; slot++) {
            FluidStack fluid = debugFluid(slots, slot);
            if (fluid != null) tanks[slot] = new FluidTankInfo(fluid, Integer.MAX_VALUE);
        }
        return tanks;
    }

    /** Match the GT recipe view without exposing a phantom stack to mutation or billing a duplicate twice. */
    public static FluidStack debugFluid(FluidStack[] slots, int slot) {
        FluidStack fluid = slots[slot];
        if (fluid == null) return null;
        for (int i = 0; i < slot; i++) {
            if (fluid.isFluidEqual(slots[i])) return null;
        }
        return new FluidStack(fluid, Integer.MAX_VALUE);
    }

    private static boolean supplies(MTEHatchInputDebug debug, FluidStack identity) {
        for (FluidStack fluid : debug.getFluidList()) {
            if (fluid != null && fluid.isFluidEqual(identity)) return true;
        }
        return false;
    }

    private static long probeOrdinaryFluidAmount(MTEHatch hatch, FluidStack identity, long amount) {
        if (hatch instanceof MTEHatchInputDebug debug) return supplies(debug, identity) ? amount : 0;
        FluidTankInfo[] tanks = hatch.getTankInfo(ForgeDirection.UNKNOWN);
        if (tanks == null) return 0;
        long available = 0;
        for (FluidTankInfo tank : tanks) {
            if (tank == null || tank.fluid == null || !tank.fluid.isFluidEqual(identity)) continue;
            available += Math.min(amount - available, Math.max(0, tank.fluid.amount));
            if (available == amount) break;
        }
        return available;
    }

    /** 返回实际扣除量；请求的 NBT 始终保留。 */
    public static int drainFluidExact(MTEHatch hatch, FluidStack want) {
        if (hatch == null || want == null || want.amount <= 0) return 0;
        if (hatch instanceof MTEHatchInputME me) {
            // 不修改 extracted，父 endRecipeProcessing 不会再次收费。
            if (me.getClass() == MTEHatchCriticalInputME.class) {
                return (int) accessCriticalFluid((MTEHatchCriticalInputME) me, want, want.amount, true);
            }
            if (!isMeConfigured(me, want)) return 0;
            IAEFluidStack request = createAeFluidRequest(want, want.amount);
            if (request == null) return 0;
            try {
                AENetworkProxy proxy = me.getProxy();
                IAEFluidStack extracted = Platform.poweredExtraction(
                    proxy.getEnergy(),
                    proxy.getStorage()
                        .getFluidInventory(),
                    request,
                    machineSourceOf(me));
                return extracted == null ? 0 : (int) Math.max(0, Math.min(want.amount, extracted.getStackSize()));
            } catch (GridAccessException unavailable) {
                return 0;
            }
        }
        if (hatch instanceof MTEHatchInputDebug debug && !supplies(debug, want)) return 0;
        FluidStack real = hatch.drain(ForgeDirection.UNKNOWN, want.copy(), true);
        if (real == null || !real.isFluidEqual(want)) return 0;
        return Math.max(0, Math.min(want.amount, real.amount));
    }

    public static boolean hasFluid(MTEHatch hatch, Fluid fluid, int amount) {
        return probeFluidAmount(hatch, fluid, amount) != null;
    }

    /** 每个 ME 网络只计一次；同网多个过滤仓选择可见量最多的一仓。 */
    private static List<MTEHatch> distinctSources(List<? extends MTEHatch> hatches, FluidStack want) {
        return distinctSources(hatches, want, want.amount);
    }

    private static List<MTEHatch> distinctSources(List<? extends MTEHatch> hatches, FluidStack want, long amount) {
        if (hatches == null || hatches.isEmpty()) return Collections.emptyList();
        if (hatches.size() == 1) {
            MTEHatch single = resolveSingleHatch(hatches);
            return single == null ? Collections.emptyList() : Collections.singletonList(single);
        }
        IdentityHashMap<Object, MTEHatch> sources = new IdentityHashMap<>();
        for (MTEHatch hatch : GTUtility.validMTEList(hatches)) {
            Object identity = hatch;
            if (hatch instanceof MTEHatchInputME me) {
                if (me.getClass() != MTEHatchInputME.class && me.getClass() != MTEHatchCriticalInputME.class) continue;
                try {
                    identity = me.getProxy()
                        .getStorage()
                        .getFluidInventory();
                } catch (GridAccessException unavailable) {
                    continue;
                }
            }
            MTEHatch previous = sources.get(identity);
            if (previous == null) {
                sources.put(identity, hatch);
            } else {
                long current = probeSingleHatchAmount(hatch, want, amount);
                long old = probeSingleHatchAmount(previous, want, amount);
                if (current > old) {
                    sources.put(identity, hatch);
                }
            }
        }
        return new ArrayList<>(sources.values());
    }

    public static int depleteFluidAcross(List<? extends MTEHatch> hatches, FluidStack want) {
        if (hatches == null || hatches.isEmpty() || want == null || want.amount <= 0) return 0;
        if (hatches.size() == 1) {
            MTEHatch single = resolveSingleHatch(hatches);
            return single == null ? 0 : drainFluidExact(single, want);
        }
        int remaining = want.amount;
        FluidStack request = want.copy();
        for (MTEHatch hatch : distinctSources(hatches, want)) {
            if (remaining <= 0) break;
            request.amount = remaining;
            remaining -= drainFluidExact(hatch, request);
        }
        return want.amount - remaining;
    }

    public static boolean hasEnoughAcross(List<? extends MTEHatch> hatches, FluidStack want) {
        return want != null && want.amount > 0 && probeFluidAmountAcross(hatches, want) >= want.amount;
    }

    public static long probeFluidAmountAcross(List<? extends MTEHatch> hatches, FluidStack want) {
        if (hatches == null || hatches.isEmpty() || want == null || want.amount <= 0) return 0;
        if (hatches.size() == 1) {
            MTEHatch single = resolveSingleHatch(hatches);
            return single == null ? 0 : probeSingleHatchAmount(single, want, want.amount);
        }
        long available = 0;
        for (MTEHatch hatch : distinctSources(hatches, want)) {
            available += probeSingleHatchAmount(hatch, want, want.amount - available);
            if (available >= want.amount) break;
        }
        return Math.min(available, want.amount);
    }

    /** Long 请求保留完整 AE 数量；普通仓每个真实罐只探测一次，同一 ME 网络只计一次。 */
    public static long probeFluidAmountAcross(List<? extends MTEHatch> hatches, FluidStack identity, long amount) {
        if (hatches == null || hatches.isEmpty() || identity == null || amount <= 0) return 0;
        if (hatches.size() == 1) {
            MTEHatch single = resolveSingleHatch(hatches);
            return single == null ? 0 : probeSingleHatchAmount(single, identity, amount);
        }
        long remaining = amount;
        for (MTEHatch hatch : longRequestSources(hatches, identity, amount)) {
            remaining -= probeSingleHatchAmount(hatch, identity, remaining);
            if (remaining == 0) break;
        }
        return amount - remaining;
    }

    private static long depleteSingleHatchLong(MTEHatch hatch, FluidStack identity, long remaining) {
        if (hatch instanceof MTEHatchInputME me) {
            if (me.getClass() == MTEHatchCriticalInputME.class) {
                return accessCriticalFluid((MTEHatchCriticalInputME) me, identity, remaining, true);
            }
            if (!isMeConfigured(me, identity)) return 0;
            IAEFluidStack request = createAeFluidRequest(identity, remaining);
            if (request == null) return 0;
            try {
                AENetworkProxy proxy = me.getProxy();
                IAEFluidStack extracted = Platform.poweredExtraction(
                    proxy.getEnergy(),
                    proxy.getStorage()
                        .getFluidInventory(),
                    request,
                    machineSourceOf(me));
                return extracted == null ? 0 : Math.min(remaining, extracted.getStackSize());
            } catch (GridAccessException unavailable) {
                return 0;
            }
        }
        if (hatch instanceof MTEHatchInputDebug debug) return supplies(debug, identity) ? remaining : 0;
        long drained = 0;
        FluidStack chunk = null;
        while (remaining > 0) {
            int step = (int) Math.min(remaining, Integer.MAX_VALUE);
            if (chunk == null) {
                chunk = new FluidStack(identity, step);
            } else {
                chunk.amount = step;
            }
            int taken = drainFluidExact(hatch, chunk);
            if (taken == 0) break;
            drained += taken;
            remaining -= taken;
        }
        return drained;
    }

    /** 返回实际 long 支付量；AE 单次有界提取，普通仓按 int 块实扣后才继续下一块。 */
    public static long depleteFluidAcross(List<? extends MTEHatch> hatches, FluidStack identity, long amount) {
        if (hatches == null || hatches.isEmpty() || identity == null || amount <= 0) return 0;
        if (hatches.size() == 1) {
            MTEHatch single = resolveSingleHatch(hatches);
            return single == null ? 0 : depleteSingleHatchLong(single, identity, amount);
        }
        long remaining = amount;
        for (MTEHatch hatch : longRequestSources(hatches, identity, amount)) {
            remaining -= depleteSingleHatchLong(hatch, identity, remaining);
            if (remaining == 0) break;
        }
        return amount - remaining;
    }

    private static List<? extends MTEHatch> longRequestSources(List<? extends MTEHatch> hatches, FluidStack identity,
        long amount) {
        if (hatches.size() == 1) {
            MTEHatch hatch = hatches.get(0);
            if (hatch != null && hatch.getClass() == MTEHatchInputME.class && hatch.isValid()) {
                // The only source wins regardless of its simulated amount. The caller still checks native stock.
                return Collections.singletonList(hatch);
            }
        }
        return distinctSources(hatches, identity, amount);
    }

    private static MTEHatchCraftingInputME nativeOwner(IDualInputHatch dual) {
        if (dual != null && dual.getClass() == MTEHatchCraftingInputME.class) {
            MTEHatchCraftingInputME master = (MTEHatchCraftingInputME) dual;
            return master.isValid() ? master : null;
        }
        if (dual != null && dual.getClass() == MTEHatchCraftingInputSlave.class) {
            MTEHatchCraftingInputSlave slave = (MTEHatchCraftingInputSlave) dual;
            if (!slave.isValid()) return null;
            MTEHatchCraftingInputME master = slave.getMaster();
            return master != null && master.getClass() == MTEHatchCraftingInputME.class && master.isValid() ? master
                : null;
        }
        return null;
    }

    public static boolean isWorkingFluidDualInput(IDualInputHatch dual) {
        MTEHatchCraftingInputME owner = nativeOwner(dual);
        return owner != null && owner.supportsFluids();
    }

    public static boolean hasWorkingFluidDualInput(List<? extends IDualInputHatch> duals) {
        for (IDualInputHatch dual : duals) if (isWorkingFluidDualInput(dual)) return true;
        return false;
    }

    public static boolean hasUnsupportedDuals(List<? extends IDualInputHatch> duals) {
        if (duals == null) return false;
        for (IDualInputHatch dual : duals) {
            if (dual != null && dual.getClass() != MTEHatchCraftingInputME.class
                && dual.getClass() != MTEHatchCraftingInputSlave.class) return true;
        }
        return false;
    }

    public static boolean hasUnsupportedWorkingFluidSources(List<? extends MTEHatch> hatches,
        List<? extends IDualInputHatch> duals) {
        if (hasUnsupportedDuals(duals)) return true;
        if (hatches != null) {
            for (MTEHatch hatch : hatches) {
                if (hatch instanceof MTEHatchInputME && hatch.getClass() != MTEHatchInputME.class
                    && hatch.getClass() != MTEHatchCriticalInputME.class) return true;
            }
        }
        if (duals != null) {
            for (IDualInputHatch dual : duals) {
                if (dual instanceof MTEHatchCraftingInputSlave slave && slave.getMaster() != null
                    && slave.getMaster()
                        .getClass() != MTEHatchCraftingInputME.class)
                    return true;
            }
        }
        return false;
    }

    private static long accessDuals(List<? extends IDualInputHatch> duals, FluidStack want, long amount,
        boolean consume, IntConsumer paid) {
        if (duals == null || duals.isEmpty() || want == null || amount <= 0) return 0;
        Set<MTEHatchCraftingInputME> owners = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<IDualInputInventory> inventories = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<FluidStack> stacks = Collections.newSetFromMap(new IdentityHashMap<>());
        long remaining = amount;
        for (IDualInputHatch dual : duals) {
            MTEHatchCraftingInputME owner = nativeOwner(dual);
            if (owner == null || !owners.add(owner)) continue;
            boolean changed = false;
            try {
                for (Iterator<? extends IDualInputInventory> it = owner.inventories(); it.hasNext();) {
                    IDualInputInventory inventory = it.next();
                    if (!(inventory instanceof MTEHatchCraftingInputME.PatternSlot<?>) || !inventories.add(inventory))
                        continue;
                    for (FluidStack stack : inventory.getFluidInputs()) {
                        if (stack == null || !stacks.add(stack) || stack.amount <= 0 || !stack.isFluidEqual(want))
                            continue;
                        int take = (int) Math.min(remaining, stack.amount);
                        if (consume) {
                            stack.amount -= take;
                            changed |= take > 0;
                            if (take > 0 && paid != null) paid.accept(take);
                        }
                        remaining -= take;
                        if (remaining <= 0) break;
                    }
                    if (remaining <= 0) break;
                }
            } finally {
                if (changed) {
                    gregtech.api.interfaces.tileentity.IGregTechTileEntity base = owner.getBaseMetaTileEntity();
                    if (base != null) base.markDirty();
                }
            }
            if (remaining <= 0) break;
        }
        return amount - remaining;
    }

    /** Type discovery only: quantities must be probed against the real paid pattern inventories. */
    public static List<FluidStack> getDualFluidIdentities(List<? extends IDualInputHatch> duals) {
        if (duals == null || duals.isEmpty()) return Collections.emptyList();
        List<FluidStack> fluids = new ArrayList<>();
        Set<MTEHatchCraftingInputME> owners = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<IDualInputInventory> inventories = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<FluidStack> stacks = Collections.newSetFromMap(new IdentityHashMap<>());
        for (IDualInputHatch dual : duals) {
            MTEHatchCraftingInputME owner = nativeOwner(dual);
            if (owner == null || !owners.add(owner)) continue;
            for (Iterator<? extends IDualInputInventory> it = owner.inventories(); it.hasNext();) {
                IDualInputInventory inventory = it.next();
                if (!(inventory instanceof MTEHatchCraftingInputME.PatternSlot<?>) || !inventories.add(inventory))
                    continue;
                for (FluidStack fluid : inventory.getFluidInputs()) {
                    if (fluid == null || !stacks.add(fluid) || fluid.amount <= 0) continue;
                    boolean duplicate = false;
                    for (FluidStack known : fluids) if (known.isFluidEqual(fluid)) {
                        duplicate = true;
                        break;
                    }
                    if (!duplicate) fluids.add(new FluidStack(fluid, 1));
                }
            }
        }
        return fluids;
    }

    public static int depleteFluidFromDuals(List<? extends IDualInputHatch> duals, FluidStack want) {
        return want == null ? 0 : (int) accessDuals(duals, want, want.amount, true, null);
    }

    public static int probeFluidAmountFromDuals(List<? extends IDualInputHatch> duals, FluidStack want) {
        return want == null ? 0 : (int) accessDuals(duals, want, want.amount, false, null);
    }

    public static long depleteFluidFromDuals(List<? extends IDualInputHatch> duals, FluidStack identity, long amount) {
        return accessDuals(duals, identity, amount, true, null);
    }

    public static long probeFluidAmountFromDuals(List<? extends IDualInputHatch> duals, FluidStack identity,
        long amount) {
        return accessDuals(duals, identity, amount, false, null);
    }

    public static int probeWorkingFluid(List<? extends MTEHatch> hatches, List<? extends IDualInputHatch> duals,
        FluidStack want) {
        if (want == null || want.amount <= 0) return 0;
        int ordinary = (int) probeFluidAmountAcross(hatches, want);
        if (ordinary >= want.amount || duals == null || duals.isEmpty()) return ordinary;
        return ordinary + (int) accessDuals(duals, want, want.amount - ordinary, false, null);
    }

    public static int drainWorkingFluid(List<? extends MTEHatch> hatches, List<? extends IDualInputHatch> duals,
        FluidStack want) {
        if (want == null || want.amount <= 0) return 0;
        int ordinary = depleteFluidAcross(hatches, want);
        if (ordinary >= want.amount || duals == null || duals.isEmpty()) return ordinary;
        return ordinary + (int) accessDuals(duals, want, want.amount - ordinary, true, null);
    }

    /** 每笔确定支付立即回写托管；后续源异常不能丢掉已经支付的前缀。 */
    public static void payWorkingFluid(List<? extends MTEHatch> hatches, List<? extends IDualInputHatch> duals,
        FluidStack want, IntConsumer paid) {
        if (want == null || want.amount <= 0) return;
        int remaining = want.amount;
        if (hatches != null && !hatches.isEmpty()) {
            if (hatches.size() == 1) {
                MTEHatch single = resolveSingleHatch(hatches);
                if (single != null) {
                    int taken = drainFluidExact(single, want);
                    if (taken > 0) {
                        if (paid != null) paid.accept(taken);
                        remaining -= taken;
                    }
                }
            } else {
                FluidStack request = want.copy();
                for (MTEHatch hatch : distinctSources(hatches, want)) {
                    if (remaining <= 0) break;
                    request.amount = remaining;
                    int taken = drainFluidExact(hatch, request);
                    if (taken > 0) {
                        if (paid != null) paid.accept(taken);
                        remaining -= taken;
                    }
                }
            }
        }
        if (remaining > 0 && duals != null && !duals.isEmpty()) {
            accessDuals(duals, want, remaining, true, paid);
        }
    }

    public static void updateDualHatchTextures(List<? extends IDualInputHatch> duals, int textureID) {
        if (duals == null) return;
        for (IDualInputHatch dual : duals) {
            if (dual != null) dual.updateTexture(textureID);
        }
    }
}
