// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.compat.gtnl;

import static com.miaokatze.gtsr.ContractSupport.require;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.ContractSupport;
import com.miaokatze.gtsr.api.compat.IAdditionalSteamSourceHolder;
import com.miaokatze.gtsr.common.machine.MTEHeavySteamTurbine;
import com.miaokatze.gtsr.common.machine.MTEKineticProcessingArray;
import com.miaokatze.gtsr.common.machine.MTEMegaSteamTurbineArray;
import com.miaokatze.gtsr.common.machine.turbine.SteamTurbineSteamTypes.SteamType;
import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.compat.gtnl.GTNLSteamPayment.Fuel;
import com.miaokatze.gtsr.compat.gtnl.GTNLSteamPayment.Receipt;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInput;

/** Actual payment helper with controlled local tank balances; no wireless network or game is booted. */
public final class GtnlPaymentContract {

    private GtnlPaymentContract() {}

    public static void main(String[] args) throws Exception {
        if (!GtnlNativeBootstrap.enter(GtnlPaymentContract.class.getName(), args)) return;
        Fluid ordinary = fluid("steam"), hot = fluid("ic2superheatedsteam");
        Fluid dense = fluid("densesupercriticalsteam"), compressed = fluid("gtnl_contract_compressed");
        List<Fuel> fuels = java.util.Arrays.asList(
            new Fuel(new FluidStack(ordinary, 1), 1),
            new Fuel(new FluidStack(hot, 1), 10),
            new Fuel(new FluidStack(dense, 1), 50),
            new Fuel(new FluidStack(compressed, 1), 1000));
        var holder = new GtnlCoolingContract.Holder();
        var pressure = new GtnlCoolingContract.Tank(10000);
        holder.pressure.add(pressure);

        Tanks mixed = new Tanks().with(ordinary, 10000)
            .with(hot, 1);
        require(!GTNLSteamPayment.canBoost(fuels, 1000, mixed), "1L hot sample must not qualify for acceleration");
        equal(0, mixed.realCalls, "boost eligibility is simulation only");
        Receipt paid = GTNLSteamPayment.pay(fuels, 1000, false, mixed);
        require(
            paid != null && paid.fluid()
                .getFluid() == ordinary,
            "native ordinary-first fuel order retained");
        equal(1000, paid.amount(), "ordinary physical request retains GTNL native energy result");
        GTNLSteamPayment.cool(holder, paid);
        equal(0, pressure.steam, "ordinary payment with a hot sample returns no pressure steam");
        equal(1000, holder.accumulated, "ordinary physical volume follows the 160:1 cooling ledger");
        equal(1, mixed.amount(hot), "unpaid hot sample is untouched");

        Tanks insufficient = new Tanks().with(ordinary, 999)
            .with(hot, 99);
        require(
            GTNLSteamPayment.pay(fuels, 1000, false, insufficient) == null,
            "insufficient fuels reject the payment");
        equal(0, insufficient.realCalls, "failed simulations do not partially pay either fuel");
        equal(999, insufficient.amount(ordinary), "insufficient ordinary balance remains intact");
        equal(99, insufficient.amount(hot), "insufficient hot balance remains intact");

        Tanks boosted = new Tanks().with(ordinary, 10000)
            .with(hot, 500);
        require(GTNLSteamPayment.canBoost(fuels, 1000, boosted), "full 4A hot payment qualifies");
        paid = GTNLSteamPayment.pay(fuels, 1000, true, boosted);
        require(
            paid != null && paid.fluid()
                .getFluid() == hot,
            "boosted mode pays only selected hot fuel");
        equal(400, paid.amount(), "native energy 1000 times four divided by native factor ten");
        equal(100, boosted.amount(hot), "boost makes one real physical payment");
        equal(10000, boosted.amount(ordinary), "boost never pays ordinary as a second charge");
        equal(1, boosted.realCalls, "one selected fuel produces one actual local-tank drain");
        GTNLSteamPayment.cool(holder, paid);
        equal(400, pressure.steam, "400L actual hot consumption returns exactly 400L ordinary steam");

        require(
            GTNLSteamPayment.pay(fuels, 1000, true, boosted) == null,
            "locked boost stops when hot becomes inadequate");
        equal(10000, boosted.amount(ordinary), "locked boost cannot fall back to abundant ordinary fuel");
        equal(1, boosted.realCalls, "failed locked payment has no extra real drain");
        equal(400, pressure.steam, "failed payment has no cooling credit");

        Tanks nativeDense = new Tanks().with(dense, 20);
        paid = GTNLSteamPayment.pay(fuels, 1000, false, nativeDense);
        require(paid != null, "GTNL dense fuel remains payable");
        equal(20, paid.amount(), "dense native energy factor fifty retained");
        GTNLSteamPayment.cool(holder, paid);
        equal(400, pressure.steam, "other GTNL fuel types gain no invented pressure cooling");
        equal(1000, holder.accumulated, "other GTNL fuel types gain no invented water cooling");
        Tanks tiny = new Tanks().with(hot, 1);
        paid = GTNLSteamPayment.pay(fuels, 1, true, tiny);
        require(paid != null, "sub-liter energy conversion still requires a physical liter");
        equal(1, paid.amount(), "native minimum physical payment preserved");

        Tanks boundary = new Tanks().with(hot, Integer.MAX_VALUE);
        require(
            GTNLSteamPayment.pay(fuels, Long.MAX_VALUE, true, boundary) == null,
            "unrepresentable request fails safely");
        equal(0, boundary.realCalls, "overflow cannot issue a negative or truncated real drain");
        nativeInlet(ordinary, hot);
        nativePipeless(ordinary, hot);
        turbineSupply(hot);
        System.out.println(
            "PASS production GTNL payment: native conversion, sample exploit, simulation, lock and cooling receipts");
    }

    private static void nativeInlet(Fluid ordinary, Fluid hot) throws Exception {
        var allocator = com.miaokatze.gtsr.ContractSupport.unsafe();
        var inlet = Class.forName("com.science.gtnl.common.machine.hatch.WirelessSteamDynamoHatch");
        var alias = fluid("ic2steam");
        var supported = new java.util.HashSet<gregtech.api.util.GTUtility.FluidId>();
        supported.add(gregtech.api.util.GTUtility.FluidId.create(ordinary));
        supported.add(gregtech.api.util.GTUtility.FluidId.create(hot));
        for (int tier : new int[] { 0, 1 }) {
            var hatch = tank(allocator, inlet, ordinary, 0, tier);
            inlet.getField("mLockedFluids")
                .set(hatch, supported);
            var stack = new FluidStack(alias, 1000);
            require(!hatch.isFluidInputAllowed(stack), "native filter must reproduce alias rejection");
            require(hatch.isFluidInputAllowed(PipelessSteamSupport.inletStack(stack, ordinary)), "alias rejected");
            require(PipelessSteamSupport.inletFluid(alias, ordinary) == ordinary, "wrong credit type");
            require(stack.getFluid() == alias && stack.amount == 1000, "source changed");
            require(PipelessSteamSupport.inletFluid(hot, ordinary) == hot, "superheated credit changed");
            stack.tag = new net.minecraft.nbt.NBTTagCompound();
            stack.tag.setInteger("sample", 1);
            require(!hatch.isFluidInputAllowed(PipelessSteamSupport.inletStack(stack, ordinary)), "tag lost");
        }
        System.out.println("PASS native GTNL inlet filter, both tiers");
    }

    private static void nativePipeless(Fluid ordinary, Fluid hot) throws Exception {
        sun.misc.Unsafe allocator = com.miaokatze.gtsr.ContractSupport.unsafe();
        Class<?> nativeType = PipelessSteamSupport.hatchClass();
        MTEHatch nativeHatch = tank(allocator, nativeType, hot, 1000, 0);
        Sources controller = new Sources();
        require(
            PipelessSteamSupport.add(controller, nativeHatch.getBaseMetaTileEntity(), 0),
            "real GTNL tier-0 hatch accepted");
        require(
            PipelessSteamSupport.add(controller, nativeHatch.getBaseMetaTileEntity(), 0),
            "same real hatch can be rediscovered");
        equal(1, PipelessSteamSupport.count(controller), "structure registration deduplicates the same hatch");
        require(
            PipelessSteamSupport
                .matches(nativeHatch, java.util.Collections.singletonList(PipelessSteamSupport.hatchClass())),
            "real tier-0 hatch passes structure candidate matching");
        equal(
            1000,
            PipelessSteamSupport.available(controller, new FluidStack(hot, 1)),
            "native tank balance discovered");
        equal(1000, nativeHatch.getFluidAmount(), "availability uses native simulation without payment");
        List<FluidStack> snapshot = PipelessSteamSupport.getStored(controller);
        equal(1, snapshot.size(), "one native hatch exposes one stock entry");
        snapshot.get(0).amount = 1;
        equal(1000, nativeHatch.getFluidAmount(), "stock snapshot does not expose mutable local tank storage");
        equal(
            400,
            PipelessSteamSupport.drain(controller, new FluidStack(hot, 1), 400, true),
            "native simulation returns requested volume");
        equal(1000, nativeHatch.getFluidAmount(), "native simulated drain leaves local storage untouched");
        equal(
            0,
            PipelessSteamSupport.drain(controller, new FluidStack(ordinary, 1), 400, false),
            "other fuel identity cannot drain selected native tank");
        equal(
            400,
            PipelessSteamSupport.drain(controller, new FluidStack(hot, 1), 400, false),
            "real public native drain pays physical volume");
        equal(600, nativeHatch.getFluidAmount(), "native local tank charged once without a network refill tick");
        equal(
            600,
            PipelessSteamSupport.drain(controller, new FluidStack(hot, 1), 1000, false),
            "depletion returns actual remaining physical volume");
        equal(0, nativeHatch.getFluidAmount(), "native tank can be exhausted");

        MTEHatch higherTier = tank(allocator, nativeType, hot, 1000, 1);
        require(
            PipelessSteamSupport.add(controller, higherTier.getBaseMetaTileEntity(), 0),
            "advanced wireless hatch is accepted");
        require(
            PipelessSteamSupport
                .matches(higherTier, java.util.Collections.singletonList(PipelessSteamSupport.hatchClass())),
            "candidate matching accepts the advanced wireless hatch");
        MTEHatch ordinaryInput = tank(allocator, MTEHatchInput.class, ordinary, 1000, 0);
        require(
            !PipelessSteamSupport.add(controller, ordinaryInput.getBaseMetaTileEntity(), 0),
            "ordinary input hatch is not registered as an extra wireless source");
        equal(2, PipelessSteamSupport.count(controller), "ordinary hatches do not enter the wireless source count");

        Sources large = new Sources();
        MTEHatch first = tank(allocator, nativeType, hot, Integer.MAX_VALUE, 0);
        MTEHatch second = tank(allocator, nativeType, hot, 9, 0);
        PipelessSteamSupport.add(large, first.getBaseMetaTileEntity(), 0);
        PipelessSteamSupport.add(large, second.getBaseMetaTileEntity(), 0);
        long demand = Integer.MAX_VALUE + 9L;
        equal(
            demand,
            PipelessSteamSupport.drain(large, new FluidStack(hot, 1), demand, true),
            "long demand is simulated across int-sized native tanks");
        equal(
            demand,
            PipelessSteamSupport.drain(large, new FluidStack(hot, 1), demand, false),
            "long demand pays across native tanks without truncation");
        equal(0, first.getFluidAmount() + second.getFluidAmount(), "large payment exhausts both native tanks exactly");
        System.out.println(
            "PASS actual GTNL hatch: candidate/adder/count, native simulation/drain, local storage and long demand");
    }

    private static void turbineSupply(Fluid hot) throws Exception {
        ContractSupport.method(com.miaokatze.gtsr.loader.recipes.PortableWeaponRecipeContracts.class, "bootstrapGt")
            .invoke(null);
        Class<?> type = PipelessSteamSupport.hatchClass();
        var first = tank(ContractSupport.unsafe(), type, hot, 100, 0);
        var second = tank(ContractSupport.unsafe(), type, hot, 40, 1);
        ContractSupport.set(first, "mFluidCapacity", 8_000_000);
        ContractSupport.set(second, "mFluidCapacity", Integer.MAX_VALUE);
        var mega = new MTEMegaSteamTurbineArray("pipeless_mega");
        var inlet = MTEMegaSteamTurbineArray.MegaSteamTurbineArrayHatchElement.PressureSteamInput;
        for (var hatch : new MTEHatch[] { first, second }) {
            require(
                inlet.adder()
                    .apply(mega, hatch.getBaseMetaTileEntity(), (short) 0),
                "mega turbine accepts both GTNL supply tiers");
        }
        var idleCheck = ContractSupport.method(mega.getClass(), "shouldCheckRecipeThisTick", long.class);
        mega.setTotalRunTime(5L);
        require((Boolean) idleCheck.invoke(mega, 5L), "a silent GTNL refill wakes an idle turbine on GT's retry");
        var inputs = mega.getStoredFluids();
        equal(2, inputs.size(), "mega publishes each local tank exactly once");
        var probe = ContractSupport
            .method(mega.getClass(), "getTotalSteamAmount", SteamType.class, List.class, long.class);
        equal(
            140,
            (Long) probe.invoke(mega, SteamType.SH_STEAM, inputs, 141L),
            "two same-fluid GTNL tanks are counted once each");
        equal(140, first.getFluidAmount() + second.getFluidAmount(), "mega admission does not debit local tanks");
        var pay = ContractSupport
            .method(mega.getClass(), "depleteSteamByType", SteamType.class, long.class, List.class);
        require((Boolean) pay.invoke(mega, SteamType.SH_STEAM, 120L, inputs), "mega pays from both local tanks");
        equal(20, second.getFluidAmount(), "mega debits only the outstanding amount from tier one");

        mega.clearHatches();
        require(
            mega.getStoredFluids()
                .isEmpty(),
            "a rejected structure cannot retain its steam supplies");
        mega.setTotalRunTime(12L);
        require(!(Boolean) idleCheck.invoke(mega, 12L), "removing the last GTNL supply restores event-only checks");

        var kinetic = new MTEKineticProcessingArray("pipeless_kinetic");
        var register = ContractSupport
            .method(kinetic.getClass(), "addPressureSteamToMachineList", IGregTechTileEntity.class, int.class);
        require((Boolean) register.invoke(kinetic, second.getBaseMetaTileEntity(), 0), "kinetic steam port");
        kinetic.setTotalRunTime(5L);
        require((Boolean) idleCheck.invoke(kinetic, 5L), "kinetic retries a recipe after a silent GTNL refill");
        kinetic.clearHatches();
        require(
            kinetic.getStoredFluids()
                .isEmpty(),
            "kinetic discards the former steam supply");

        var heavy = new MTEHeavySteamTurbine("pipeless_heavy");
        var fuel = MTEHeavySteamTurbine.DynamoElement.FUEL;
        require(
            fuel.matchesHatch(second) && !MTEHeavySteamTurbine.DynamoElement.OUTPUT.matchesHatch(second),
            "GTNL supplies only match the heavy turbine fuel element");
        require(
            fuel.adder()
                .apply(heavy, second.getBaseMetaTileEntity(), (short) 0),
            "heavy turbine accepts the GTNL fuel hatch");
        equal(1, fuel.count(heavy), "the dedicated fuel hatch satisfies the structure count");
        var available = ContractSupport.method(heavy.getClass(), "availableSteam", SteamFuel.class, int.class);
        equal(
            20,
            (Integer) available.invoke(heavy, SteamFuel.SUPERHEATED, 21),
            "heavy reads the remaining local steam");
        ContractSupport.method(heavy.getClass(), "consumeSteam", SteamFuel.class, int.class)
            .invoke(heavy, SteamFuel.SUPERHEATED, 15);
        equal(5, second.getFluidAmount(), "heavy turbine debits exactly the local bill");
        heavy.clearHatches();
        equal(0, fuel.count(heavy), "a structure reset drops the former supply");
        System.out.println("PASS GTNL turbine registration, stock and local payment");
    }

    private static MTEHatch tank(sun.misc.Unsafe allocator, Class<?> type, Fluid fluid, int amount, int tier)
        throws Exception {
        MTEHatch hatch = (MTEHatch) allocator.allocateInstance(type);
        Field tierField = hatch.getClass()
            .getField("mTier");
        tierField.setAccessible(true);
        tierField.set(hatch, (byte) tier);
        hatch.mFluid = new FluidStack(fluid, amount);
        IGregTechTileEntity tile = (IGregTechTileEntity) Proxy.newProxyInstance(
            GtnlPaymentContract.class.getClassLoader(),
            new Class<?>[] { IGregTechTileEntity.class },
            (proxy, method, values) -> {
                if (method.getName()
                    .equals("getMetaTileEntity")) return hatch;
                if (method.getName()
                    .equals("getFrontFacing")) return net.minecraftforge.common.util.ForgeDirection.NORTH;
                if (method.getName()
                    .equals("isServerSide")) return true;
                Class<?> returned = method.getReturnType();
                if (returned == boolean.class) return false;
                if (returned == int.class) return 0;
                if (returned == long.class) return 0L;
                if (returned == byte.class) return (byte) 0;
                if (returned == short.class) return (short) 0;
                if (returned == float.class) return 0F;
                if (returned == double.class) return 0D;
                return null;
            });
        hatch.setBaseMetaTileEntity(tile);
        return hatch;
    }

    private static final class Sources implements IAdditionalSteamSourceHolder {

        private final List<MTEHatch> hatches = new ArrayList<>();

        @Override
        public List<MTEHatch> gtsr$getAdditionalSteamSources() {
            return hatches;
        }
    }

    private static Fluid fluid(String name) {
        if (FluidRegistry.getFluid(name) == null) FluidRegistry.registerFluid(new Fluid(name));
        return FluidRegistry.getFluid(name);
    }

    private static void equal(long expected, long actual, String label) {
        require(expected == actual, label + ": expected=" + expected + ", actual=" + actual);
    }

    private static final class Tanks implements GTNLSteamPayment.Drain {

        private final Map<Fluid, Integer> amounts = new HashMap<>();
        private int realCalls;

        private Tanks with(Fluid fluid, int amount) {
            amounts.put(fluid, amount);
            return this;
        }

        private int amount(Fluid fluid) {
            return amounts.getOrDefault(fluid, 0);
        }

        @Override
        public int drain(FluidStack request, boolean simulate) {
            int paid = Math.min(request.amount, amount(request.getFluid()));
            if (!simulate) {
                realCalls++;
                amounts.put(request.getFluid(), amount(request.getFluid()) - paid);
            }
            return paid;
        }
    }
}
