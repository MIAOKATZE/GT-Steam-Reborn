import java.lang.reflect.*;
import java.math.BigInteger;
import java.util.*;

import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.*;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.*;

import com.miaokatze.gtsr.common.critical.*;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInput;

/** Actual source runtime, Minecraft NBT, drain receipts and GT wireless API; no live AE grid. */
public final class CriticalCompoundRuntimeContract {

    public static void main(String[] args) throws Exception {
        Issue37RegistrationRegression.launch("CriticalCompoundRuntime", "5.09.54.279");
    }
}

class CriticalCompoundRuntime {

    static int checks;

    static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        checks++;
    }

    static BigInteger b(long n) {
        return BigInteger.valueOf(n);
    }

    static void set(Object object, String name, Object value) throws Exception {
        Class<?> type = object.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                field.set(object, value);
                return;
            } catch (NoSuchFieldException missing) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    static void seed(sun.misc.Unsafe unsafe, String material, String name, int price, boolean gas) throws Exception {
        Fluid fluid = new Fluid(name);
        FluidRegistry.registerFluid(fluid);
        var map = gas ? gregtech.api.recipe.RecipeMaps.gasTurbineFuels : gregtech.api.recipe.RecipeMaps.dieselFuels;
        map.getBackend()
            .compileRecipe(
                gregtech.api.util.GTRecipeBuilder.builder()
                    .fluidInputs(new FluidStack(fluid, 1))
                    .duration(20)
                    .eut(0)
                    .specialValue(price)
                    .build()
                    .orElseThrow());
        if (material != null) {
            var definition = (gregtech.api.enums.Materials) unsafe.allocateInstance(gregtech.api.enums.Materials.class);
            definition.mFluid = fluid;
            gregtech.api.enums.Materials.class.getField(material)
                .set(null, definition);
        }
    }

    public static void run(String version) throws Exception {
        sun.misc.Unsafe unsafe = Issue37Runtime.bootstrap(version);
        for (Class<?> type : List.of(
            CriticalChemicalBlends.class,
            CriticalChemicalMath.class,
            CriticalChemicalRecipes.class,
            CriticalEnergyRuntime.class,
            CriticalEnergyPorts.class))
            System.out.println(
                "SOURCE " + type.getSimpleName()
                    + " "
                    + type.getProtectionDomain()
                        .getCodeSource()
                        .getLocation());
        seed(unsafe, "Diesel", "gtsr_compound_premium", 2500, false);
        seed(unsafe, "Hydrogen", "gtsr_compound_gas", 1200, true);
        seed(unsafe, null, "gtsr_compound_extra", 100, false);
        var liveFuels = CriticalGTRecipes.chemicalFuels();
        var premium = liveFuels.stream()
            .filter(
                f -> f.fluid.getFluid()
                    .getName()
                    .equals("gtsr_compound_premium"))
            .findFirst()
            .orElseThrow();
        var gas = liveFuels.stream()
            .filter(
                f -> f.fluid.getFluid()
                    .getName()
                    .equals("gtsr_compound_gas"))
            .findFirst()
            .orElseThrow();
        var extra = liveFuels.stream()
            .filter(
                f -> f.fluid.getFluid()
                    .getName()
                    .equals("gtsr_compound_extra"))
            .findFirst()
            .orElseThrow();
        Fluid unknown = new Fluid("gtsr_compound_unknown");
        FluidRegistry.registerFluid(unknown);
        UUID owner = UUID.fromString("11111111-2222-3333-4444-555555555555");
        gregtech.common.misc.GlobalEnergyWorldSavedData.INSTANCE = new gregtech.common.misc.GlobalEnergyWorldSavedData();
        gregtech.common.misc.WirelessNetworkManager.strongCheckOrAddUser(owner);
        FakeState state = (FakeState) unsafe.allocateInstance(FakeState.class);
        state.setRuntime(new NBTTagCompound());
        state.worldObj = (ClockWorld) unsafe.allocateInstance(ClockWorld.class);
        MTECriticalMachine host = (MTECriticalMachine) unsafe.allocateInstance(MTECriticalMachine.class);
        IGregTechTileEntity tile = (IGregTechTileEntity) Proxy.newProxyInstance(
            IGregTechTileEntity.class.getClassLoader(),
            new Class<?>[] { IGregTechTileEntity.class },
            (p, m, a) -> {
                if (m.getName()
                    .equals("getOwnerUuid")) return owner;
                if (m.getName()
                    .equals("getMetaTileEntity")) return host;
                if (m.getReturnType() == boolean.class) return false;
                return null;
            });
        host.setBaseMetaTileEntity(tile);
        set(host, "mInputBusses", new ArrayList<>());
        for (String id : List.of("oxygen", "combustionpromotor", "cryotheum", "fire_water"))
            if (FluidRegistry.getFluid(id) == null) FluidRegistry.registerFluid(new Fluid(id));
        var recipe = new CriticalChemicalBlends.Recipe(
            new String[] { "gtsr_compound_premium", "gtsr_compound_gas" },
            new int[] { 1, 1 }, "oxygen", 25, 3, "cryotheum", 1);
        check(CriticalChemicalBlends.save(state, 0, recipe) && CriticalChemicalBlends.revision(state) == 1,
            "valid server preset accepted");
        check(!CriticalChemicalBlends.save(state, 3, recipe) && CriticalChemicalBlends.revision(state) == 1,
            "unknown preset slot rejected without mutation");
        state.setRuntime(reload(state.n));
        check(CriticalChemicalBlends.active(state) == 0 && CriticalChemicalBlends.revision(state) == 1
            && CriticalChemicalBlends.preset(state, 0).special.equals("cryotheum"),
            "active preset and its revision survive compressed NBT");
        set(host, "mDualInputHatches", new ArrayList<>());
        set(host, "mOutputHatches", new ArrayList<>());
        set(host, "mOutputBusses", new ArrayList<>());
        FakeHatch liquid = hatch(unsafe, tile, premium.fluid, 40), gaseous = hatch(unsafe, tile, gas.fluid, 40);
        FakeHatch diluent = hatch(unsafe, tile, new FluidStack(unknown, 1), 100),
            extraFuel = hatch(unsafe, tile, extra.fluid, 10);
        Method start = CriticalEnergyRuntime.class.getDeclaredMethod(
            "startChemical",
            CriticalMachineState.class,
            MTECriticalMachine.class,
            NBTTagCompound.class);
        start.setAccessible(true);
        FakeHatch oxygen = hatch(unsafe, tile, FluidRegistry.getFluidStack("oxygen", 1), 22);
        FakeHatch promoter = hatch(unsafe, tile, FluidRegistry.getFluidStack("combustionpromotor", 1), 7);
        FakeHatch special = hatch(unsafe, tile, FluidRegistry.getFluidStack("cryotheum", 1), 13);
        FakeHatch spare = hatch(unsafe, tile, FluidRegistry.getFluidStack("fire_water", 1), 55);
        var stock = new ArrayList<>(List.of(liquid, gaseous, oxygen, promoter, special, spare, diluent, extraFuel));
        set(host, "mInputHatches", stock);
        for (int[] quantities : new int[][] { { 40, 22, 7, 13, 10 }, { 41, 22, 7, 13, 0 }, { 0, 22, 7, 13, 0 },
            { 40, 19, 7, 13, 0 }, { 40, 22, 2, 13, 0 }, { 40, 22, 7, 0, 0 } }) {
            gaseous.stock = quantities[0];
            oxygen.stock = quantities[1];
            promoter.stock = quantities[2];
            special.stock = quantities[3];
            extraFuel.stock = quantities[4];
            var beforeBill = stock.stream().map(h -> h.stock).collect(java.util.stream.Collectors.toList());
            check(!(boolean) start.invoke(null, state, host, state.n)
                && !state.n.hasKey("chemicalCompoundPayment") && !state.n.hasKey("chemicalDebitIntent")
                && !state.n.getBoolean("uncertain") && !state.n.getBoolean("funded")
                && beforeBill.equals(stock.stream().map(h -> h.stock).collect(java.util.stream.Collectors.toList())),
                "no debit or journal on fuel mismatch or auxiliary shortage " + Arrays.toString(quantities));
        }
        special.stock = 13;
        var expected = CriticalChemicalBlends.evaluate(recipe).generatedEU(b(148000));
        liquid.limit = 0;
        check(!(boolean) start.invoke(null, state, host, state.n) && liquid.stock == 40
            && !state.n.hasKey("chemicalCompoundPayment") && !state.n.hasKey("chemicalPaymentBlend")
            && !state.n.hasKey("chemicalDebitIntent") && !state.n.getBoolean("uncertain"),
            "a zero-litre first drain leaves no frozen bill");
        extraFuel.stock = 1;
        liquid.limit = Integer.MAX_VALUE;
        check(!(boolean) start.invoke(null, state, host, state.n) && liquid.stock == 40 && extraFuel.stock == 1,
            "after zero payment every registered fuel must be checked again");
        extraFuel.stock = 0;
        liquid.limit = 7;
        check(
            !(boolean) start.invoke(null, state, host, state.n) && !state.n.getBoolean("funded")
                && !state.n.getBoolean("uncertain")
                && liquid.stock == 33
                && gaseous.stock == 40,
            "short charge retains receipts and cannot fund partial composition");
        NBTTagList journal = state.n.getTagList("chemicalCompoundPayment", 10);
        check(
            journal.getCompoundTagAt(0)
                .getString("confirmedLitres")
                .equals("7")
                && journal.getCompoundTagAt(0)
                    .getString("targetLitres")
                    .equals("40"),
            "whole-snapshot target and confirmed payment are independent");
        NBTTagCompound partial = reload(state.n);
        oxygen.stock = 19;
        check(!(boolean) start.invoke(null, state, host, state.n) && !state.n.getBoolean("uncertain")
            && liquid.stock == 33 && gaseous.stock == 40 && oxygen.stock == 19,
            "a pending batch waits for every remaining litre before spending another hatch");
        oxygen.stock = 22;
        BigInteger beforeCloseout = gregtech.common.misc.WirelessNetworkManager.getUserEU(owner);
        state.n.getTagList("chemicalCompoundPayment", 10).getCompoundTagAt(0).setString("FluidName", "fire_water");
        check(!CriticalEnergyRuntime.settleChemicalEscrow(state, host) && state.n.getBoolean("uncertain")
            && state.n.hasKey("chemicalCompoundPayment") && state.n.hasKey("chemicalPaymentBlend")
            && gregtech.common.misc.WirelessNetworkManager.getUserEU(owner).equals(beforeCloseout),
            "dismantling cannot pay a priced fuel receipt whose identity changed to an auxiliary");
        state.setRuntime(reload(partial));
        var replacement = new CriticalChemicalBlends.Recipe(recipe.fuels, new int[] { 2, 3 }, "oxygen", 17, 1, "", 0);
        check(CriticalChemicalBlends.save(state, 0, replacement), "replace the active preset before dismantling");
        state.setRuntime(reload(state.n));
        check(CriticalEnergyRuntime.settleChemicalEscrow(state, host) && CriticalEnergyRuntime.settleChemicalEscrow(state, host)
            && !state.n.hasKey("chemicalPaymentBlend") && !state.n.hasKey("chemicalCompoundPayment")
            && gregtech.common.misc.WirelessNetworkManager.getUserEU(owner).subtract(beforeCloseout).equals(b(7 * 2500)),
            "dismantling pays the confirmed prefix at base heat once, without a blend bonus");
        state.setRuntime(reload(partial));
        state.n.setString("chemicalPaymentRecipe", "blend.9");
        check(!(boolean) start.invoke(null, state, host, state.n) && state.n.getBoolean("uncertain")
            && liquid.stock == 33, "unknown preset identity cannot resume");
        state.setRuntime(reload(partial));
        state.n.getTagList("chemicalCompoundPayment", 10).getCompoundTagAt(0).removeTag("confirmedLitres");
        check(!(boolean) start.invoke(null, state, host, state.n) && state.n.getBoolean("uncertain")
            && liquid.stock == 33, "missing receipt cannot be mistaken for zero paid litres");
        state.setRuntime(reload(partial));
        state.n.getCompoundTag("chemicalPaymentBlend").setInteger("pro", 50);
        check(!(boolean) start.invoke(null, state, host, state.n) && state.n.getBoolean("uncertain")
            && liquid.stock == 33 && gaseous.stock == 40, "tampered auxiliary bill locks before debit");
        state.setRuntime(reload(partial));
        check(CriticalChemicalBlends.save(state, 1, replacement) && CriticalChemicalBlends.active(state) == 1,
            "terminal can select a different preset while a prior bill remains in escrow");
        state.setRuntime(reload(state.n));
        liquid.limit = Integer.MAX_VALUE;
        check(
            (boolean) start.invoke(null, state, host, state.n) && state.n.getBoolean("funded")
                && liquid.stock == 0
                && gaseous.stock == 0
                && diluent.stock == 100 && spare.stock == 55
                && oxygen.stock == 2 && promoter.stock == 4 && special.stock == 12,
            "resume only missing litres, keep non-fuel and all auxiliary surplus");
        check(state.n.getString("chemicalBatchHeat").equals("148000")
            && state.n.getString("chemicalBatchLitres").equals("80")
            && new BigInteger(state.n.getString("eu")).equals(expected),
            "only actually paid fuels contribute heat, matching the unrounded terminal estimate");
        check(!state.n.hasKey("chemicalCompoundPayment") && state.n.getInteger("chemicalBatchRule") == 6
            && !state.n.hasKey("chemicalBatchCircuit") && !state.n.hasKey("chemicalPaymentBlend")
            && state.n.getString("chemicalRecipe").equals("blend.0")
            && state.n.getCompoundTag("chemicalBatchBlend").getInteger("pro") == 3
            && state.n.getTagList("chemicalBatchCredits", 10).tagCount() == 5
            && CriticalChemicalBlends.active(state) == 1,
            "frozen selection funds with actual receipts independent of a terminal edit");
        BigInteger before = gregtech.common.misc.WirelessNetworkManager.getUserEU(owner);
        state.n.setInteger("progress", 399);
        CriticalEnergyRuntime.tick(state, host);
        check(
            !state.n.getBoolean("funded") && gregtech.common.misc.WirelessNetworkManager.getUserEU(owner)
                .subtract(before)
                .equals(expected),
            "real GT wireless account receives actual paid EU");
        check(
            !state.n.hasKey("chemicalEUNumerator") && !state.n.hasKey("chemicalEUDenominator"),
            "final settlement floors once without an unbounded persistent rational denominator");
        state.setRuntime(new NBTTagCompound());
        CriticalChemicalBlends.save(state, 0, recipe);
        oxygen.stock = 2000000;
        promoter.stock = 240000;
        special.stock = 80000;
        liquid.stock = 4000000;
        gaseous.stock = 4000000;
        set(host, "mInputHatches", stock);
        check(
            (boolean) start.invoke(null, state, host, state.n) && liquid.stock == 0
                && gaseous.stock == 0
                && new BigInteger(state.n.getString("chemicalBatchHeat")).equals(b(14800000000L)),
            "stock above former heat cap is fully paid without cap");
        state.setRuntime(new NBTTagCompound());
        CriticalChemicalBlends.save(state, 0, recipe);
        oxygen.stock = 20;
        promoter.stock = 3;
        special.stock = 1;
        liquid.stock = 40;
        gaseous.stock = 40;
        gaseous.throwDrain = true;
        check(
            !(boolean) start.invoke(null, state, host, state.n) && state.n.getBoolean("uncertain")
                && liquid.stock == 0
                && gaseous.stock == 40
                && state.n.hasKey("chemicalDebitIntent"),
            "later source exception locks confirmed prefix and debit intent");
        state.setRuntime((NBTTagCompound) state.n.copy());
        gaseous.throwDrain = false;
        CriticalEnergyRuntime.tick(state, host);
        check(gaseous.stock == 40 && !state.n.getBoolean("funded"), "uncertain payment never retries after reload");
        BigInteger huge = BigInteger.TEN.pow(60);
        before = gregtech.common.misc.WirelessNetworkManager.getUserEU(owner);
        state.setRuntime(new NBTTagCompound());
        state.n.setInteger("chemicalSchema", 2);
        state.n.setInteger("chemicalBatchRule", 2);
        state.n.setBoolean("funded", true);
        state.n.setInteger("progress", 399);
        state.n.setString("eu", huge.toString());
        state.n.setString("owner", owner.toString());
        CriticalEnergyRuntime.tick(state, host);
        check(
            gregtech.common.misc.WirelessNetworkManager.getUserEU(owner)
                .subtract(before)
                .equals(huge),
            "old schema2 funded EU stays frozen and GT wireless preserves 10^60 EU");
        migrationPolicies(unsafe, state, host, tile, start, owner);
        strictProportions(unsafe, state, host, tile, start);
        taggedFuels(unsafe, state, host, tile, start);
        System.out.println("PASS CriticalCompoundRuntimeContract checks=" + checks);
    }

    static void migrationPolicies(sun.misc.Unsafe unsafe, FakeState state, MTECriticalMachine host,
        IGregTechTileEntity tile, Method start, UUID owner) throws Exception {
        seed(unsafe, "Diesel", "gtsr_compound_diesel", 480, false);
        seed(unsafe, "LightFuel", "gtsr_compound_light", 360, false);
        seed(unsafe, "Hydrogen", "gtsr_compound_hydrogen", 160, true);
        seed(unsafe, "GasolineRegular", "gtsr_compound_regular", 2000, false);
        seed(unsafe, "GasolinePremium", "gtsr_compound_high", 2500, false);
        String[] rockets = { "gtsr_compound_rocket0", "gtsr_compound_rocket1", "gtsr_compound_rocket2",
            "gtsr_compound_rocket3" };
        for (int i = 0; i < rockets.length; i++) seed(unsafe, null, rockets[i], 900 + i * 200, false);
        gtPlusPlus.core.fluids.GTPPFluids.RP1RocketFuel = FluidRegistry.getFluid(rockets[0]);
        gtPlusPlus.core.fluids.GTPPFluids.DenseHydrazineFuelMixture = FluidRegistry.getFluid(rockets[1]);
        gtPlusPlus.core.fluids.GTPPFluids.CN3H7O3RocketFuel = FluidRegistry.getFluid(rockets[2]);
        gtPlusPlus.core.fluids.GTPPFluids.H8N4C2O4RocketFuel = FluidRegistry.getFluid(rockets[3]);
        // The diverse catalogue samples the full feedstock pool, unlike the former fixed tail.
        // Seed those native identities instead of assuming a three-base subset contains a nine-fluid sample.
        String[] extraBase = { "HeavyFuel", "NitroFuel", "Ethanol", "Methanol", "Methane", "Benzene", "Ethylene",
            "Propene", "Butene", "Butadiene", "Ethane", "Propane", "Butane", "Toluene" };
        for (int i = 0; i < extraBase.length; i++) seed(
            unsafe,
            extraBase[i],
            "gtsr_compound_" + extraBase[i].toLowerCase(java.util.Locale.ROOT),
            100 + i * 20,
            i >= 4);
        Fluid ozone = new Fluid("gtsr_compound_ozone");
        FluidRegistry.registerFluid(ozone);
        gregtech.api.enums.Materials.Ozone.mGas = ozone;
        var fuels = CriticalGTRecipes.chemicalFuels();
        check(
            CriticalChemicalRecipes.catalog(fuels)
                .size() == 1024,
            "migration fixture registers the complete diverse catalogue");
        for (int size : new int[] { 2, 3, 6, 9 }) {
            var recipe = CriticalChemicalRecipes.catalog(fuels)
                .stream()
                .filter(r -> r.components.size() == size)
                .findFirst()
                .orElseThrow();
            var amounts = volumes(recipe, 37);
            var first = gregtech.api.util.GTUtility.FluidId.create(recipe.components.get(0).fuel.fluid);
            amounts.put(
                first,
                amounts.get(first)
                    .add(BigInteger.ONE));
            var expected = CriticalChemicalRecipes.matchExact(fuels, amounts, size, recipe.id);
            state.setRuntime(new NBTTagCompound());
            state.n.setInteger("chemicalSchema", 5);
            state.n.setInteger("chemicalPaymentPolicy", 5);
            state.n.setInteger("chemicalPaymentCircuit", size);
            state.n.setString("chemicalPaymentRecipe", recipe.id);
            state.n.setString("chemicalEscrowOwner", owner.toString());
            NBTTagList oldPayment = payment(recipe, amounts);
            oldPayment.getCompoundTagAt(0)
                .setString("confirmedLitres", "1");
            state.n.setTag("chemicalCompoundPayment", oldPayment);
            var hatches = recipeHatches(unsafe, tile, recipe, amounts);
            hatches.get(0).stock--;
            hatches.get(0).limit = 5;
            set(host, "mInputHatches", hatches);
            check(
                !(boolean) start.invoke(null, state, host, state.n) && state.n.getInteger("chemicalPaymentPolicy") == 5
                    && state.n.getInteger("chemicalPaymentCircuit") == size
                    && state.n.getString("chemicalPaymentRecipe")
                        .equals(expected.recipe.id)
                    && state.n.getTagList("chemicalCompoundPayment", 10)
                        .tagCount() == size,
                "old off-ratio v5 payment keeps its frozen selection " + size);
            int remaining = hatches.get(0).stock;
            String recipeId = state.n.getString("chemicalPaymentRecipe");
            NBTTagCompound saved = reload(state.n);
            BigInteger balance = gregtech.common.misc.WirelessNetworkManager.getUserEU(owner);
            BigInteger paidHeat = recipe.components.get(0).fuel.euPerL.multiply(b(6));
            check(CriticalEnergyRuntime.settleChemicalEscrow(state, host)
                && !state.n.hasKey("chemicalCompoundPayment") && !state.n.getBoolean("uncertain")
                && gregtech.common.misc.WirelessNetworkManager.getUserEU(owner).subtract(balance).equals(paidHeat),
                "legacy closeout pays only the six confirmed litres at the frozen price " + size);
            state.setRuntime(reload(saved));
            state.n.setString(
                "chemicalEscrowOwner",
                UUID.randomUUID()
                    .toString());
            check(
                !(boolean) start.invoke(null, state, host, state.n) && hatches.get(0).stock == remaining,
                "owner protects pending stock " + size);
            state.setRuntime(reload(saved));
            state.n.setString("chemicalPaymentRecipe", "unknown.recipe");
            check(
                !(boolean) start.invoke(null, state, host, state.n) && state.n.getBoolean("uncertain")
                    && hatches.get(0).stock == remaining,
                "unknown recipe locks before debit " + size);
            state.setRuntime(reload(saved));
            state.n.setString("chemicalPaymentRecipe", "unknown.recipe");
            BigInteger beforeCloseout = gregtech.common.misc.WirelessNetworkManager.getUserEU(owner);
            check(!CriticalEnergyRuntime.settleChemicalEscrow(state, host) && state.n.getBoolean("uncertain")
                && state.n.hasKey("chemicalCompoundPayment")
                && gregtech.common.misc.WirelessNetworkManager.getUserEU(owner).equals(beforeCloseout),
                "unknown legacy reaction cannot bypass validation via dismantling " + size);
            state.setRuntime(reload(saved));
            state.n.setInteger("chemicalPaymentPolicy", 99);
            check(
                !(boolean) start.invoke(null, state, host, state.n) && state.n.getBoolean("uncertain")
                    && hatches.get(0).stock == remaining,
                "unknown policy locks before debit " + size);
            state.setRuntime(reload(saved));
            hatches.get(0).limit = Integer.MAX_VALUE;
            check(
                (boolean) start.invoke(null, state, host, state.n) && state.n.getInteger("chemicalBatchRule") == 5
                    && state.n.getInteger("chemicalBatchCircuit") == size
                    && state.n.getString("chemicalRecipe")
                        .equals(recipeId)
                    && hatches.stream()
                        .allMatch(h -> h.stock == 0)
                    && state.n.getString("eu")
                        .equals(expected.evaluation.generatedEU.toString()),
                "removed circuit preserves frozen paid manifest " + size);
            BigInteger before = gregtech.common.misc.WirelessNetworkManager.getUserEU(owner);
            state.setRuntime(reload(state.n));
            state.n.setInteger("progress", 399);
            CriticalEnergyRuntime.tick(state, host);
            check(
                gregtech.common.misc.WirelessNetworkManager.getUserEU(owner)
                    .subtract(before)
                    .equals(expected.evaluation.generatedEU),
                "funded group delivers exact once-floored EU " + size);
        }
    }

    static void strictProportions(sun.misc.Unsafe unsafe, FakeState state, MTECriticalMachine host,
        IGregTechTileEntity tile, Method start) throws Exception {
        CriticalChemicalBlends.examples(CriticalGTRecipes.chemicalFuels());
        for (int size = 2; size <= 7; size++) {
            String[] fuels = CriticalChemicalBlends.fuels().subList(0, size).toArray(new String[0]);
            int[] parts = new int[size];
            for (int i = 0; i < size; i++) parts[i] = 2 * (i + 1);
            var recipe = new CriticalChemicalBlends.Recipe(fuels, parts, "oxygen", 6, 1, "", 0);
            var hatches = new ArrayList<FakeHatch>();
            for (int i = 0; i < size; i++) hatches.add(hatch(unsafe, tile, FluidRegistry.getFluidStack(fuels[i], 1), i + 1));
            hatches.add(hatch(unsafe, tile, FluidRegistry.getFluidStack("oxygen", 1), (size * (size + 1) * 3 + 99) / 100));
            hatches.add(hatch(unsafe, tile, FluidRegistry.getFluidStack("combustionpromotor", 1), 1));
            hatches.add(hatch(unsafe, tile, hatches.get(1).fluid, 1));
            set(host, "mInputHatches", hatches);
            state.setRuntime(new NBTTagCompound());
            check(CriticalChemicalBlends.save(state, 0, recipe), "server accepts fuel count " + size);
            check(!(boolean) start.invoke(null, state, host, state.n) && !state.n.hasKey("chemicalCompoundPayment")
                && !state.n.hasKey("chemicalDebitIntent") && !state.n.getBoolean("uncertain")
                && hatches.stream().allMatch(h -> h.stock > 0), "one extra litre across hatches rejects " + size);
            hatches.get(1).stock--;
            check((boolean) start.invoke(null, state, host, state.n) && state.n.getBoolean("funded")
                && hatches.stream().allMatch(h -> h.stock == 0),
                "split stock funds the smallest exact batch without requiring 100 litres " + size);
        }
    }

    static void taggedFuels(sun.misc.Unsafe unsafe, FakeState state, MTECriticalMachine host, IGregTechTileEntity tile,
        Method start) throws Exception {
        String id = "gtsr_compound_tagged";
        FluidRegistry.registerFluid(new Fluid(id));
        FluidStack tagged = FluidRegistry.getFluidStack(id, 1);
        tagged.tag = new NBTTagCompound();
        tagged.tag.setInteger("grade", 2);
        var prices = new ArrayList<>(CriticalGTRecipes.chemicalFuels());
        prices.add(new CriticalGTRecipes.ChemicalFuel(tagged, b(50), 2));
        for (String aux : List.of("oxygen", "combustionpromotor", "fire_water"))
            prices.add(new CriticalGTRecipes.ChemicalFuel(FluidRegistry.getFluidStack(aux, 1), b(10000), 1));
        CriticalChemicalBlends.examples(prices);
        check(CriticalChemicalBlends.kind(id).equals("rocket")
            && Collections.disjoint(CriticalChemicalBlends.fuels(), List.of("oxygen", "combustionpromotor", "fire_water")),
            "auxiliary roles take priority over native heating values");
        var recipe = new CriticalChemicalBlends.Recipe(new String[] { id, "gtsr_compound_gas" }, new int[] { 1, 1 },
            "oxygen", 1, 1, "", 0);
        state.setRuntime(new NBTTagCompound());
        check(CriticalChemicalBlends.save(state, 0, recipe), "tagged-only GT fuel is available");
        var fuel = hatch(unsafe, tile, FluidRegistry.getFluidStack(id, 1), 10);
        var gas = hatch(unsafe, tile, FluidRegistry.getFluidStack("gtsr_compound_gas", 1), 10);
        var oxygen = hatch(unsafe, tile, FluidRegistry.getFluidStack("oxygen", 1), 3);
        var promoter = hatch(unsafe, tile, FluidRegistry.getFluidStack("combustionpromotor", 1), 3);
        var unused = hatch(unsafe, tile, FluidRegistry.getFluidStack("fire_water", 1), 5);
        var hatches = new ArrayList<>(List.of(fuel, gas, oxygen, promoter, unused));
        set(host, "mInputHatches", hatches);
        check(!(boolean) start.invoke(null, state, host, state.n) && fuel.stock == 10 && gas.stock == 10,
            "an unregistered plain variant cannot impersonate a tagged fuel");
        fuel.fluid = tagged.copy();
        check((boolean) start.invoke(null, state, host, state.n) && fuel.stock == 0 && gas.stock == 0
            && oxygen.stock == 2 && promoter.stock == 2 && unused.stock == 5
            && state.n.getString("chemicalBatchHeat").equals("12500")
            && tagged.isFluidEqual(FluidStack.loadFluidStackFromNBT(
                state.n.getTagList("chemicalBatchCredits", 10).getCompoundTagAt(0))),
            "debit and receipt preserve native tags and exclude auxiliary heat");
        prices.add(new CriticalGTRecipes.ChemicalFuel(FluidRegistry.getFluidStack(id, 1), b(70), 0));
        CriticalChemicalBlends.examples(prices);
        state.setRuntime(new NBTTagCompound());
        CriticalChemicalBlends.save(state, 0, recipe);
        gas.stock = 10;
        fuel.stock = 1;
        hatches.add(hatch(unsafe, tile, FluidRegistry.getFluidStack(id, 1), 10));
        check(CriticalChemicalBlends.price(id).equals(b(70)) && !(boolean) start.invoke(null, state, host, state.n)
            && gas.stock == 10 && fuel.stock == 1 && !state.n.hasKey("chemicalCompoundPayment"),
            "an additional registered variant counts as extra fuel and cannot be silently discarded");
    }

    static NBTTagList payment(CompoundRecipe recipe, Map<gregtech.api.util.GTUtility.FluidId, BigInteger> amounts) {
        NBTTagList result = new NBTTagList();
        for (var part : recipe.components) {
            NBTTagCompound entry = part.fuel.fluid.writeToNBT(new NBTTagCompound());
            entry.setString(
                "targetLitres",
                amounts.get(gregtech.api.util.GTUtility.FluidId.create(part.fuel.fluid))
                    .toString());
            entry.setString("confirmedLitres", "0");
            entry.setString("euPerL", part.fuel.euPerL.toString());
            entry.setInteger("spectrum", part.fuel.spectrum);
            result.appendTag(entry);
        }
        return result;
    }

    static NBTTagCompound reload(NBTTagCompound data) throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        net.minecraft.nbt.CompressedStreamTools.writeCompressed(data, bytes);
        return net.minecraft.nbt.CompressedStreamTools
            .readCompressed(new java.io.ByteArrayInputStream(bytes.toByteArray()));
    }

    static Map<gregtech.api.util.GTUtility.FluidId, BigInteger> volumes(CompoundRecipe recipe, int scale) {
        Map<gregtech.api.util.GTUtility.FluidId, BigInteger> result = new LinkedHashMap<>();
        for (var part : recipe.components)
            result.put(gregtech.api.util.GTUtility.FluidId.create(part.fuel.fluid), b((long) part.ratio * scale));
        return result;
    }

    static ArrayList<FakeHatch> recipeHatches(sun.misc.Unsafe unsafe, IGregTechTileEntity tile, CompoundRecipe recipe,
        Map<gregtech.api.util.GTUtility.FluidId, BigInteger> amounts) throws Exception {
        ArrayList<FakeHatch> result = new ArrayList<>();
        for (var part : recipe.components) result.add(
            hatch(
                unsafe,
                tile,
                part.fuel.fluid,
                amounts.get(gregtech.api.util.GTUtility.FluidId.create(part.fuel.fluid))
                    .intValueExact()));
        return result;
    }

    static FakeHatch hatch(sun.misc.Unsafe unsafe, IGregTechTileEntity tile, FluidStack fluid, int amount)
        throws Exception {
        FakeHatch hatch = (FakeHatch) unsafe.allocateInstance(FakeHatch.class);
        hatch.fluid = fluid.copy();
        hatch.stock = amount;
        hatch.limit = Integer.MAX_VALUE;
        hatch.setBaseMetaTileEntity(tile);
        return hatch;
    }

    static class FakeHatch extends MTEHatchInput {

        FluidStack fluid;
        int stock, limit;
        boolean throwDrain;

        FakeHatch() {
            super("unused", 1, new String[0], null);
        }

        @Override
        public boolean isValid() {
            return true;
        }

        @Override
        public FluidTankInfo[] getTankInfo(ForgeDirection side) {
            return new FluidTankInfo[] { new FluidTankInfo(new FluidStack(fluid, stock), Integer.MAX_VALUE) };
        }

        @Override
        public FluidStack drain(ForgeDirection side, FluidStack request, boolean commit) {
            if (throwDrain) throw new IllegalStateException("injected uncertain drain");
            int amount = Math.min(request.amount, Math.min(stock, limit));
            if (commit) stock -= amount;
            return new FluidStack(fluid, amount);
        }
    }

    static class FakeState extends CriticalMachineState {

        NBTTagCompound n;
        String message;

        @Override
        public CriticalMachineKind getMachineKind() {
            return CriticalMachineKind.BATTERY;
        }

        void setRuntime(NBTTagCompound value) throws Exception {
            n = value;
            Field field = CriticalMachineState.class.getDeclaredField("energyRuntime");
            field.setAccessible(true);
            field.set(this, value);
        }

        @Override
        public void markDirty() {}

        @Override
        public boolean fail(String message) {
            System.out.println("STATE " + message);
            return false;
        }

        @Override
        public void setRuntimeBatch(int p, int d, long e, String message) {
            this.message = message;
        }
    }

    static class ClockWorld extends World {

        ClockWorld() {
            super(null, "unused", (WorldProvider) null, null, null);
        }

        @Override
        public long getTotalWorldTime() {
            return 1;
        }

        @Override
        protected IChunkProvider createChunkProvider() {
            throw new UnsupportedOperationException();
        }

        @Override
        protected int func_152379_p() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Entity getEntityByID(int id) {
            throw new UnsupportedOperationException();
        }
    }
}
