import java.lang.reflect.Field;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts;
import com.miaokatze.gtsr.common.critical.CriticalSolarIrradiation;
import com.miaokatze.gtsr.common.isotope.IsotopeRecipes;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;

import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipeBuilder;

/** Isolated GT and GG registration. Test-only feeds never enter the game catalogue. */
public final class CriticalSolarIrradiationContract {
    public static void main(String[] args) throws Exception {
        Issue37RegistrationRegression.launch("SolarIrradiationRuntime", "5.09.54.279");
    }
}

class SolarIrradiationRuntime {
    private static int checks;

    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
        checks++;
    }

    private static GTRecipe liquid(Fluid fluid, Fluid output) {
        return GTRecipeBuilder.builder().fluidInputs(new FluidStack(fluid, 5))
            .fluidOutputs(new FluidStack(output, 20)).duration(400).eut(0).build().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    public static void run(String version) throws Exception {
        var unsafe = Issue37Runtime.bootstrap(version);
        Issue37Runtime.set(null, cpw.mods.fml.relauncher.FMLRelaunchLog.class, "side", cpw.mods.fml.relauncher.Side.SERVER);
        CriticalNEICatalogRuntime.fullConstruction();
        Fluid feed = CriticalPlasmaFixture.fluid("solar_fixture_input");
        Fluid irradiated = CriticalPlasmaFixture.fluid("solar_fixture_irradiated");
        Fluid water = CriticalPlasmaFixture.fluid("ic2distilledwater");
        Fluid nitrogen = CriticalPlasmaFixture.fluid("nitrogen");
        Fluid salt = CriticalPlasmaFixture.fluid("nei_solar_cold_salt");
        ItemStack selector = new ItemStack(Items.paper, 0);
        GTRecipe item = GTRecipeBuilder.builder().itemInputs(new ItemStack(Items.sugar), selector)
            .fluidOutputs(new FluidStack(irradiated, 1000)).duration(400).eut(0).build().orElseThrow();
        GTRecipe valid = liquid(feed, irradiated), badWater = liquid(water, irradiated),
            badNitrogen = liquid(nitrogen, irradiated), badSalt = liquid(salt, irradiated);
        Field field = IsotopeRecipes.class.getDeclaredField("STELLAR");
        field.setAccessible(true);
        ((List<GTRecipe>)field.get(null)).addAll(List.of(item, valid, badWater, badNitrogen, badSalt));
        CriticalNEICatalogRuntime.solarCatalogue();
        List<GTRecipe> registered = CriticalSolarIrradiation.recipes();
        check(registered.contains(item) && registered.contains(valid), "both forms of irradiation are indexed");
        check(!registered.contains(badWater) && !registered.contains(badNitrogen) && !registered.contains(badSalt),
            "all heating routes exclude their feeds even when another product is selected");

        MTECriticalMachine host = (MTECriticalMachine) unsafe.allocateInstance(MTECriticalMachine.class);
        var first = CriticalStellarNativeRuntime.hatch(unsafe, feed, 30, 0);
        var second = CriticalStellarNativeRuntime.hatch(unsafe, feed, 55, 15);
        var working = CriticalStellarNativeRuntime.hatch(unsafe, water, 1000, 6);
        host.mInputHatches = new ArrayList<>(List.of(first, first, second, working));
        host.mOutputHatches = new ArrayList<>();
        host.mOutputBusses = new ArrayList<>();
        var sink = (CriticalEnergyPolicyRuntime.Output) unsafe.allocateInstance(CriticalEnergyPolicyRuntime.Output.class);
        sink.stored = BigInteger.ZERO;
        sink.setBaseMetaTileEntity(first.getBaseMetaTileEntity());
        var snapshot = CriticalEnergyPorts.snapshot(host.mInputHatches, List.of());
        ItemStack aged = new ItemStack(Items.sugar, 5);
        aged.stackTagCompound = new NBTTagCompound();
        aged.stackTagCompound.setLong("clock", 250L);
        ItemStack fresh = new ItemStack(Items.sugar, 300);
        var ctor = CriticalSolarIrradiation.class.getDeclaredConstructor(ItemStack[].class, List.class);
        ctor.setAccessible(true);
        var reserve = CriticalSolarIrradiation.class.getDeclaredMethod("reserve", MTECriticalMachine.class,
            CriticalEnergyPorts.Allocation.class, List.class, List.class);
        reserve.setAccessible(true);
        Field costs = CriticalSolarIrradiation.class.getDeclaredField("costs");
        costs.setAccessible(true);
        for (int pass = 0; pass < 3; pass++) {
            var debits = new ArrayList<CriticalEnergyPorts.Debit>();
            var allocation = new CriticalEnergyPorts.Allocation(snapshot);
            var outputs = new ArrayList<CriticalEnergyPorts.FluidAmount>();
            ItemStack[] stock = pass == 1 ? new ItemStack[] { aged, fresh } : new ItemStack[] { aged, fresh, selector };
            var plan = ctor.newInstance(stock, snapshot);
            reserve.invoke(plan, host, allocation, debits, outputs);
            List<ItemStack> items = (List<ItemStack>) costs.get(plan);
            if (pass == 0) {
                check(items.isEmpty() && debits.isEmpty() && outputs.isEmpty(), "blocked outputs reserve no inputs");
                host.mOutputHatches.add(sink);
            } else if (pass == 1) {
                check(items.isEmpty() && debits.stream().mapToLong(d -> d.amount).sum() == 85,
                    "without a selector only the two fluid hatches participate");
            } else {
                check(items.stream().mapToInt(s -> s.stackSize).sum() == 239
                    && items.stream().filter(s -> s.hasTagCompound() && s.stackTagCompound.getLong("clock") == 250)
                        .mapToInt(s -> s.stackSize).sum() == 5,
                    "17 fluid reactions and both isotope clocks share 256 slots without billing the selector");
                check(outputs.stream().mapToLong(out -> out.amount.longValueExact()).sum() == 239340,
                    "every reserved fluid product is retained");
                check(CriticalEnergyPorts.debit(debits) && first.content.amount == 0 && second.content.amount == 0
                    && working.content.amount == 1000, "each physical hatch is drained once, water remains available for heating");
            }
        }
        System.out.println("PASS CriticalSolarIrradiationContract checks=" + checks);
    }
}
