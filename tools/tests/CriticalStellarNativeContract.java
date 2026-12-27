import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;

import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts;
import com.miaokatze.gtsr.common.critical.CriticalGTRecipes;
import com.miaokatze.gtsr.common.critical.CriticalMachineState;
import com.miaokatze.gtsr.common.critical.CriticalNativeMEFunding;
import com.miaokatze.gtsr.common.critical.CriticalStellarBatch;
import com.miaokatze.gtsr.common.critical.CriticalStellarPolicy;
import com.miaokatze.gtsr.common.critical.recipe.RecipeMatch;
import com.miaokatze.gtsr.common.machine.MTECriticalMachine;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalInputME;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.objects.SubstituteFluidStack;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipeBuilder;
import gregtech.api.util.GTRecipeConstants;

/** Real GT205 builder/typed metadata, isolated bootstrap; no full modpack recipe registration. */
public final class CriticalStellarNativeContract {
    public static void main(String[] args) throws Exception {
        Issue37RegistrationRegression.launch("CriticalStellarNativeRuntime", "5.09.54.279");
    }
}

class CriticalStellarNativeRuntime {
    private static int checks;

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }

    private static GTRecipeBuilder recipe(FluidStack input, FluidStack output) {
        return GTRecipeBuilder.builder().fluidInputs(input).fluidOutputs(output).duration(17).eut(7_864_320);
    }

    private static boolean capability(GTRecipe recipe) {
        return CriticalStellarPolicy.nativeCapability(
            recipe.getMetadataOrDefault(GTRecipeConstants.FUSION_THRESHOLD, -1L), recipe.mEUt,
            gregtech.api.enums.GTValues.V[10]);
    }

    static class Input extends MTEHatchInput {
        byte color;
        FluidStack content;
        Input() { super("unused", 1, new String[0], null); }
        @Override public boolean isValid() { return true; }
        @Override public void updateSlots() {}
        @Override public FluidTankInfo[] getTankInfo(ForgeDirection side) {
            return new FluidTankInfo[] { new FluidTankInfo(content.copy(), Integer.MAX_VALUE) };
        }
        @Override public FluidStack drain(ForgeDirection side, FluidStack request, boolean commit) {
            if (!request.isFluidEqual(content)) return null;
            int taken = Math.min(request.amount, content.amount);
            if (commit) content.amount -= taken;
            return new FluidStack(content, taken);
        }
    }

    static class State extends CriticalMachineState {
        int cap, space;
        @Override public int getStellarParallelLimit() { return cap; }
        @Override public boolean canDeliverScaledBatch(ItemStack[] items, List<CriticalEnergyPorts.FluidAmount> outputs) {
            return outputs.stream().mapToLong(output -> output.amount.longValueExact()).sum() <= space;
        }
    }

    /** Two stocking slots can advertise different visible limits on the very same AE monitor. */
    static class StockView extends MTEHatchCriticalInputME implements CriticalEnergyPorts.LongFluidSource {
        int[] storage;
        Fluid fluid;
        int limit;
        StockView() { super("unused", 1, new String[0], null); }
        @Override public boolean isValid() { return true; }
        @Override public void updateSlots() {}
        @Override public CriticalEnergyPorts.LongFluidSource getLongInputSource(int slot) { return slot == 0 ? this : null; }
        @Override public Object networkIdentity() { return storage; }
        @Override public FluidStack prototype() { return new FluidStack(fluid, 1); }
        @Override public long available() { return Math.min(limit, storage[0]); }
        @Override public long extract(long wanted, boolean commit) {
            long actual = Math.min(wanted, available());
            if (commit) storage[0] -= (int) actual;
            return actual;
        }
    }

    private static Fluid fluid(String id) {
        Fluid fluid = new Fluid("gtsr_stellar_fixture_" + id);
        FluidRegistry.registerFluid(fluid);
        return fluid;
    }

    static Input hatch(sun.misc.Unsafe unsafe, Fluid fluid, int amount, int color) throws Exception {
        Input hatch = (Input) unsafe.allocateInstance(Input.class);
        hatch.content = new FluidStack(fluid, amount);
        hatch.color = (byte) color;
        hatch.setBaseMetaTileEntity((IGregTechTileEntity) Proxy.newProxyInstance(IGregTechTileEntity.class.getClassLoader(),
            new Class<?>[] { IGregTechTileEntity.class }, (proxy, method, args) -> switch (method.getName()) {
                case "getColorization" -> hatch.color;
                case "getMetaTileEntity" -> hatch;
                default -> null;
            }));
        return hatch;
    }

    private static GTRecipe fusion(FluidStack a, FluidStack b, FluidStack product, int ticks, int eut) {
        return GTRecipeBuilder.builder().fluidInputs(a, b).fluidOutputs(product).duration(ticks).eut(eut)
            .metadata(GTRecipeConstants.FUSION_THRESHOLD, 1L).build().orElseThrow();
    }

    private static int litres(FluidStack[] outputs, Fluid type) {
        return Arrays.stream(outputs).filter(stack -> stack.getFluid() == type).mapToInt(stack -> stack.amount).sum();
    }

    private static void pooled(sun.misc.Unsafe unsafe) throws Exception {
        Method plan = CriticalStellarBatch.class.getDeclaredMethod("plan", CriticalMachineState.class, List.class,
            RecipeMap.class, long.class);
        plan.setAccessible(true);
        State state = (State) unsafe.allocateInstance(State.class);
        state.cap = 6144;
        state.space = Integer.MAX_VALUE;
        MTECriticalMachine host = (MTECriticalMachine) unsafe.allocateInstance(MTECriticalMachine.class);
        host.mInputBusses = new ArrayList<>();
        Fluid he3 = fluid("he3"), d = fluid("d"), be = fluid("be"), si = fluid("si"), mg = fluid("mg");
        Fluid n = fluid("nitrogen"), fe = fluid("iron"), he = fluid("helium");
        RecipeMap<?> recipes = RecipeMaps.fusionRecipes;
        for (GTRecipe recipe : List.of(
            fusion(new FluidStack(he3, 100), new FluidStack(d, 250), new FluidStack(he, 125), 16, 15360),
            fusion(new FluidStack(be, 16), new FluidStack(d, 375), new FluidStack(n, 125), 16, 15360),
            fusion(new FluidStack(si, 16), new FluidStack(mg, 16), new FluidStack(fe, 144), 32, 7680)))
            recipes.getBackend().compileRecipe(recipe);
        Input fuel = hatch(unsafe, he3, 50100000, 0), isolated = hatch(unsafe, d, 1, 0);
        Input beryllium = hatch(unsafe, be, 16 * 3073, 15), deuterium = hatch(unsafe, d, 375 * 3073, 15);
        Input silicon = hatch(unsafe, si, 16 * 3073, 14), magnesium = hatch(unsafe, mg, 16 * 3073, 14);
        host.mInputHatches = new ArrayList<>(List.of(fuel, isolated, beryllium, deuterium, silicon, magnesium));
        RecipeMatch batch = (RecipeMatch) plan.invoke(null, state, host.mInputHatches, recipes, 147406L);
        check(batch != null && batch.parallel == 6144 && batch.euPerTick == 147406 && batch.durationTicks == 400,
            "The real GT parallel helper fills a shared two-reaction budget");
        check(litres(batch.fluidOutputs, n) == 3072 * 125 && litres(batch.fluidOutputs, fe) == 3072 * 144
            && litres(batch.fluidOutputs, he) == 0, "A continuous He3 supply does not combine with a differently painted D hatch");
        check(litres(batch.fluidInputs, be) == 3072 * 16 && litres(batch.fluidInputs, d) == 3072 * 375,
            "Escrow equals the exact input delta");
        RecipeMatch reduced = (RecipeMatch) plan.invoke(null, state, host.mInputHatches, recipes, 147405L);
        check(reduced.parallel < 6144 && reduced.euPerTick <= 147405, "One missing EU/t reduces the paid batch");
        state.space = 125 + 144;
        RecipeMatch small = (RecipeMatch) plan.invoke(null, state, host.mInputHatches, recipes, Long.MAX_VALUE);
        check(small.parallel == 2 && litres(small.fluidOutputs, n) == 125 && litres(small.fluidOutputs, fe) == 144,
            "Every native reaction reserves against the combined output capacity");
        state.space = Integer.MAX_VALUE;
        magnesium.color = 13;
        check(batch.fusion.fund(host) == CriticalNativeMEFunding.Result.SHORTAGE
            && beryllium.content.amount == 3073 * 16, "A repainted route aborts before the first drain");
        magnesium.color = 14;
        check(batch.fusion.fund(host) == CriticalNativeMEFunding.Result.SUCCESS && beryllium.content.amount == 16
            && deuterium.content.amount == 375 && silicon.content.amount == 16 && magnesium.content.amount == 16
            && isolated.content.amount == 1 && fuel.content.amount == 50100000, "Exact real drain calls respect colour and cap");
        Input shared = hatch(unsafe, d, 3, -1);
        host.mInputHatches = new ArrayList<>(List.of(beryllium, silicon, shared));
        for (GTRecipe recipe : List.of(
            fusion(new FluidStack(be, 1), new FluidStack(d, 1), new FluidStack(n, 1), 16, 15360),
            fusion(new FluidStack(si, 1), new FluidStack(d, 1), new FluidStack(fe, 1), 32, 7680)))
            recipes.getBackend().compileRecipe(recipe);
        RecipeMatch pooled = (RecipeMatch) plan.invoke(null, state, host.mInputHatches, recipes, Long.MAX_VALUE);
        check(pooled.parallel == 3 && litres(pooled.fluidInputs, d) == 3 && litres(pooled.fluidOutputs, n) > 0
            && litres(pooled.fluidOutputs, fe) > 0, "Two colours share one unpainted stock exactly once");
        shared.content.tag = new NBTTagCompound();
        shared.content.tag.setBoolean("different", true);
        check(plan.invoke(null, state, host.mInputHatches, recipes, Long.MAX_VALUE) == null,
            "Tagged lookalike cannot fool GT's fluid-type-only parallel estimator");
        check(pooled.fusion.fund(host) == CriticalNativeMEFunding.Result.SHORTAGE && silicon.content.amount == 16,
            "Disappearing common input cancels before dedicated hatches are drained");
        StockView narrow = (StockView) unsafe.allocateInstance(StockView.class);
        StockView wide = (StockView) unsafe.allocateInstance(StockView.class);
        narrow.setBaseMetaTileEntity(beryllium.getBaseMetaTileEntity());
        wide.setBaseMetaTileEntity(silicon.getBaseMetaTileEntity());
        narrow.storage = wide.storage = new int[] {7};
        narrow.fluid = wide.fluid = d;
        narrow.limit = 1;
        wide.limit = 8;
        host.mInputHatches = new ArrayList<>(List.of(beryllium, silicon, narrow, wide));
        RecipeMatch network = (RecipeMatch) plan.invoke(null, state, host.mInputHatches, recipes, Long.MAX_VALUE);
        check(network.parallel == 7 && litres(network.fluidOutputs, n) == 1 && litres(network.fluidOutputs, fe) == 6,
            "ME slots respect individual limits but count their common network only once");
        narrow.storage[0] = 6;
        check(network.fusion.fund(host) == CriticalNativeMEFunding.Result.SHORTAGE && narrow.storage[0] == 6
            && silicon.content.amount == 16, "Network stock is rechecked in aggregate before the first withdrawal");
        narrow.storage[0] = 7;
        check(network.fusion.fund(host) == CriticalNativeMEFunding.Result.SUCCESS && narrow.storage[0] == 0,
            "Both coloured ME routes debit their own shares");

        Fluid isotope = fluid("typed");
        Input abundant = hatch(unsafe, isotope, 400, 14), scarce = hatch(unsafe, isotope, 1, 14);
        abundant.content.tag = new NBTTagCompound();
        abundant.content.tag.setInteger("mass", 2);
        scarce.content.tag = new NBTTagCompound();
        scarce.content.tag.setInteger("mass", 3);
        host.mInputHatches = new ArrayList<>(List.of(abundant, scarce));
        recipes.getBackend().compileRecipe(fusion(new FluidStack(abundant.content, 1), new FluidStack(scarce.content, 1),
            new FluidStack(he, 1), 16, 15360));
        for (int cap : new int[] { 10, CriticalStellarPolicy.MAX_PARALLEL }) {
            state.cap = cap;
            RecipeMatch tagged = (RecipeMatch) plan.invoke(null, state, host.mInputHatches, recipes, Long.MAX_VALUE);
            check(tagged != null && tagged.parallel == 1 && litres(tagged.fluidOutputs, he) == 1
                && litres(tagged.fluidInputs, isotope) == 2, "Each NBT variant independently bounds fusion at cap " + cap);
            check(tagged.fusion.fund(host) == CriticalNativeMEFunding.Result.SUCCESS && abundant.content.amount == 399
                && scarce.content.amount == 0, "The two tagged ingredients are both paid in full");
            abundant.content.amount = 400;
            scarce.content.amount = 1;
        }

        // An extension can register one substitutable input. GT estimates by Fluid, then consumes only one tag.
        Fluid single = fluid("single_alternative");
        Input red = hatch(unsafe, single, 10, 14), blue = hatch(unsafe, single, 9, 14);
        red.content.tag = abundant.content.tag;
        blue.content.tag = scarce.content.tag;
        host.mInputHatches = new ArrayList<>(List.of(red, blue));
        recipes.getBackend().compileRecipe(GTRecipeBuilder.builder()
            .fluidInputs(new SubstituteFluidStack(new FluidStack(red.content, 2), new FluidStack(blue.content, 2)))
            .fluidOutputs(new FluidStack(he, 1)).duration(16).eut(15360)
            .metadata(GTRecipeConstants.FUSION_THRESHOLD, 1L).buildWithAlt().orElseThrow());
        state.cap = 9;
        RecipeMatch selected = (RecipeMatch) plan.invoke(null, state, host.mInputHatches, recipes, Long.MAX_VALUE);
        check(selected != null && selected.parallel == 5 && litres(selected.fluidInputs, single) == 10
            && litres(selected.fluidOutputs, he) == 5, "Variants of one alternative slot are not additive");
        check(selected.fusion.fund(host) == CriticalNativeMEFunding.Result.SUCCESS && red.content.amount == 0
            && blue.content.amount == 9, "Only the winning alternative is consumed");

        Fluid blend = fluid("alternatives");
        Input a = hatch(unsafe, blend, 10, 14), b = hatch(unsafe, blend, 9, 14);
        a.content.tag = abundant.content.tag;
        b.content.tag = scarce.content.tag;
        host.mInputHatches = new ArrayList<>(List.of(a, b));
        FluidStack unitA = new FluidStack(a.content, 1), unitB = new FluidStack(b.content, 1);
        recipes.getBackend().compileRecipe(GTRecipeBuilder.builder()
            .fluidInputs(new SubstituteFluidStack(unitA, unitB), unitA.copy())
            .fluidOutputs(new FluidStack(he, 1)).duration(16).eut(15360)
            .metadata(GTRecipeConstants.FUSION_THRESHOLD, 1L).buildWithAlt().orElseThrow());
        state.cap = 9;
        for (int amountB : new int[] { 9, 10, 11 }) {
            a.content.amount = 10;
            b.content.amount = amountB;
            int expected = amountB > 10 ? 9 : 5;
            RecipeMatch overlap = (RecipeMatch) plan.invoke(null, state, host.mInputHatches, recipes, Long.MAX_VALUE);
            check(overlap != null && overlap.parallel == expected && litres(overlap.fluidInputs, blend) == 2 * expected,
                "Overlapping alternatives pay for both slots, including GT's first-on-tie choice");
            check(overlap.fusion.fund(host) == CriticalNativeMEFunding.Result.SUCCESS && a.content.amount == (amountB > 10 ? 1 : 0)
                && b.content.amount == (amountB > 10 ? 2 : amountB), "Actual debits follow the winning tagged alternative");
        }
    }

    public static void run(String version) throws Exception {
        sun.misc.Unsafe unsafe = Issue37Runtime.bootstrap(version);
        String jar = System.getProperty("stellar.jar");
        for (Class<?> type : new Class<?>[] { CriticalGTRecipes.class, CriticalStellarPolicy.class }) {
            java.net.URL actual = type.getProtectionDomain().getCodeSource().getLocation();
            if (jar != null) {
                java.net.URL container = actual.getProtocol().equals("jar")
                    ? ((java.net.JarURLConnection) actual.openConnection()).getJarFileURL() : actual;
                if (!java.nio.file.Path.of(container.toURI()).toRealPath().equals(java.nio.file.Path.of(jar).toRealPath()))
                    throw new AssertionError("Product overlay: " + actual);
            }
            System.out.println("SOURCE " + type.getName() + "=" + actual);
        }
        Fluid inputFluid = new Fluid("gtsr_stellar_native_input"), outputFluid = new Fluid("gtsr_stellar_native_output");
        FluidRegistry.registerFluid(inputFluid); FluidRegistry.registerFluid(outputFluid);
        FluidStack input = new FluidStack(inputFluid, 125), output = new FluidStack(outputFluid, 125);
        GTRecipe legal = recipe(input, output).metadata(GTRecipeConstants.FUSION_THRESHOLD, 20_480_000_000L).build().orElseThrow();
        check(CriticalGTRecipes.supportedFusion(legal), "Real GT builder defaults satisfy the native fusion contract");
        check(capability(legal), "Typed MkV long threshold and voltage are accepted");
        check(CriticalStellarPolicy.duration(legal.mDuration) == 400, "Real native duration is fixed at twenty seconds");
        GTRecipe missing = recipe(input, output).specialValue(1).build().orElseThrow();
        check(!capability(missing), "Legacy mSpecialValue does not impersonate typed threshold");
        GTRecipe over = recipe(input, output).metadata(GTRecipeConstants.FUSION_THRESHOLD, 20_480_000_001L).build().orElseThrow();
        check(!capability(over), "Above-MkV startup capability is refused");
        GTRecipe voltage = recipe(input, output).eut(gregtech.api.enums.TierEU.RECIPE_UIV)
            .metadata(GTRecipeConstants.FUSION_THRESHOLD, 1L).build().orElseThrow();
        check(!capability(voltage), "Above-MkV native voltage is refused independently of startup");
        var unknown = gregtech.api.recipe.metadata.SimpleRecipeMetadataKey.create(Integer.class, "gtsr_stellar_unknown_contract");
        GTRecipe extended = recipe(input, output).metadata(GTRecipeConstants.FUSION_THRESHOLD, 1L)
            .metadata(unknown, 1).build().orElseThrow();
        check(!CriticalGTRecipes.supportedFusion(extended), "Unknown metadata is refused without widening native capability");
        Method fingerprint = CriticalGTRecipes.class.getDeclaredMethod("fusionFingerprint", GTRecipe.class, long.class);
        fingerprint.setAccessible(true);
        input.tag = new NBTTagCompound(); input.tag.setInteger("Aa", 1); input.tag.setInteger("BB", 2);
        GTRecipe taggedA = recipe(input.copy(), output).metadata(GTRecipeConstants.FUSION_THRESHOLD, 1L).build().orElseThrow();
        input.tag = new NBTTagCompound(); input.tag.setInteger("BB", 2); input.tag.setInteger("Aa", 1);
        GTRecipe taggedB = recipe(input.copy(), output).metadata(GTRecipeConstants.FUSION_THRESHOLD, 1L).build().orElseThrow();
        check(fingerprint.invoke(null, taggedA, 1L).equals(fingerprint.invoke(null, taggedB, 1L)),
            "Recipe fingerprint ignores compound insertion order, including colliding NBT keys");
        input.tag.setInteger("Aa", 3);
        GTRecipe taggedC = recipe(input.copy(), output).metadata(GTRecipeConstants.FUSION_THRESHOLD, 1L).build().orElseThrow();
        check(!fingerprint.invoke(null, taggedA, 1L).equals(fingerprint.invoke(null, taggedC, 1L)),
            "Recipe fingerprint distinguishes actual NBT identity");
        pooled(unsafe);
        System.out.println("PASS CriticalStellarNativeContract checks=" + checks);
    }
}
