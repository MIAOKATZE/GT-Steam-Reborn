// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.JarURLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.launchwrapper.IClassTransformer;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.biome.WorldChunkManager;
import net.minecraft.world.biome.WorldChunkManagerHell;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.api.recipe.GTSRRecipeMaps;
import com.miaokatze.gtsr.client.gui.terminal.GuiTcdsTerminalScreen;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority;
import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority.BiomeId;
import com.miaokatze.gtsr.common.dimension.prosperity.air.ProsperityAirAudit;
import com.miaokatze.gtsr.common.dimension.prosperity.air.ProsperityAirLookup;
import com.miaokatze.gtsr.common.dimension.prosperity.air.GTSRProsperityAirMaterials;
import com.miaokatze.gtsr.common.gui.MTEThermoChemicalDenseSteamGeneratorGui;
import com.miaokatze.gtsr.common.gui.mui2.TcdsTerminalPanel;
import com.miaokatze.gtsr.common.machine.MTEAirCompressor;
import com.miaokatze.gtsr.common.machine.MTEVeinSteamPyrolyzer;
import com.miaokatze.gtsr.common.machine.tcds.MTEThermoChemicalDenseSteamGenerator;
import com.miaokatze.gtsr.common.terminal.TcdsTerminalData;
import com.miaokatze.gtsr.config.Config;
import com.miaokatze.gtsr.loader.MachineLoader;
import com.miaokatze.gtsr.loader.recipes.ProcessingMachineRecipes;
import com.miaokatze.gtsr.loader.recipes.ProsperityAirCompressorRecipes;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.asm.transformers.EventSubscriptionTransformer;
import cpw.mods.fml.relauncher.FMLRelaunchLog;
import cpw.mods.fml.relauncher.Side;
import gregtech.GTMod;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.Materials;
import gregtech.api.interfaces.internal.IGTRecipeAdder;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.objects.GTUOFluid;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.util.GTChunkAssociatedData;
import gregtech.api.util.GTRecipeBuilder;
import gregtech.api.util.GTRecipeConstants;
import gregtech.common.GTMockWorld;
import gregtech.common.UndergroundOil;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTEHatchCustomFluidBase;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

/** Native detached controller cycles against GTNH 2.9.2's actual GT .277 development artifact. */
public final class ThermalMachineBalanceContract {

    private static final int[] VEIN_CAPS = { 500, 2_000, 3_000, 6_000, 12_000, 20_000 };
    private static final int[] VEIN_REFILLS = { 2, 5, 8, 12, 18, 28 };
    private static final int[] VEIN_STEAM = { 50, 200, 430, 840, 1_720, 3_800 };
    private static final int[] VEIN_TICKS = { 7_200, 3_600, 2_850, 2_200, 1_650, 1_200 };
    private static final int[] AIR_YIELDS = { 1_600, 6_400, 12_800, 19_200, 28_800, 44_800 };
    private static final int[] AIR_TICKS = { 20, 20, 12, 8, 5, 3 };
    private static final int[] AIR_STEAM = { 20, 60, 240, 680, 1_800, 5_600 };
    private static final int PROSPERITY = 78;
    private static final int TEST_TICKS = 120;
    private static int checks;

    public static void main(String[] args) throws Exception {
        Issue37RegistrationRegression.launch(ThermalMachineBalanceContract.class.getName(), "5.09.54.277");
    }

    public static void run(String version) throws Exception {
        Issue37Runtime.set(null, FMLRelaunchLog.class, "side", Side.SERVER);
        Launch.classLoader.registerTransformer(ForgeWorldEvents.class.getName());
        var allocator = Issue37Runtime.bootstrap(version);
        require(version.equals(GTMod.class.getAnnotation(Mod.class).version()), "GT .277 Dev artifact");
        require(UndergroundOil.DIVIDER == 5_000, "native oil divider");
        System.out.println("SOURCE changed controllers " + MTEAirCompressor.class.getProtectionDomain()
            .getCodeSource().getLocation());
        verifyProductionJar();

        Materials.Steam.mGas = FluidRegistry.getFluid("steam");
        Materials.Air.mGas = registerFluid("air", true);
        Materials.NetherAir.mFluid = registerFluid("netherair", true);
        Materials.DistilledWater.mFluid = registerFluid("ic2distilledwater", false);
        new GTSRProsperityAirMaterials().onMaterialsInit();
        GTValues.RA = (IGTRecipeAdder) Proxy.newProxyInstance(
            ThermalMachineBalanceContract.class.getClassLoader(),
            new Class<?>[] { IGTRecipeAdder.class },
            (proxy, method, args) -> {
                require("stdBuilder".equals(method.getName()), "offline recipe adder entry point");
                return GTRecipeBuilder.builder();
            });

        register(ControllerRevision.VEIN_STEAM_PYROLYZER, "gtsr.vein.steam.pyrolyzer", MTEVeinSteamPyrolyzer.class);
        register(ControllerRevision.AIR_COMPRESSOR, "gtsr.air_compressor", MTEAirCompressor.class);
        register(ControllerRevision.TCDS_CONTROLLER, "gtsr.tcds.dense.steam.generator",
            MTEThermoChemicalDenseSteamGenerator.class);

        var chunk = Class.forName("gregtech.common.UndergroundOil$ChunkData");
        var chunkConstructor = chunk.getDeclaredConstructor(int.class, GTUOFluid.class, String.class);
        chunkConstructor.setAccessible(true);
        var storage = UndergroundOil.class.getDeclaredField("STORAGE");
        storage.setAccessible(true);
        Method put = GTChunkAssociatedData.class.getDeclaredMethod("set", World.class, int.class, int.class,
            GTChunkAssociatedData.IData.class);
        put.setAccessible(true);
        Method amount = chunk.getDeclaredMethod("getAmount");
        amount.setAccessible(true);
        GTUOFluid vein = (GTUOFluid) allocator.allocateInstance(GTUOFluid.class);
        vein.Registry = registerFluid("thermal_balance_oil", false).getName();
        verifyRefills(chunkConstructor, put, storage.get(null), amount, vein);

        List<AirSource> air = airSources();
        verifyAir(air);
        verifyNei(air);
        verifyCombustion();
        System.out.printf("RESULT PASS native GT %s thermal balance checks=%d%n", version, checks);
    }

    private static void verifyProductionJar() throws Exception {
        String path = System.getProperty("gtsr.thermal.productionJar");
        if (path == null) return;
        Class<?>[] production = {
            MTEAirCompressor.class, MTEVeinSteamPyrolyzer.class, MTEThermoChemicalDenseSteamGenerator.class,
            ProcessingMachineRecipes.class, ProsperityAirCompressorRecipes.class, ProsperityAirLookup.class,
            ProsperityAirAudit.class, MTEThermoChemicalDenseSteamGeneratorGui.class, TcdsTerminalData.class,
            GuiTcdsTerminalScreen.class, TcdsTerminalPanel.class };
        for (Class<?> type : production) {
            var location = type.getProtectionDomain().getCodeSource().getLocation();
            require(location.openConnection() instanceof JarURLConnection jar
                && Files.isSameFile(Path.of(path), Path.of(jar.getJarFileURL().toURI())),
                type.getName() + " loaded from provided dev JAR");
        }
        System.out.printf("SOURCE provided dev JAR production classes=%d overlays=0%n", production.length);
    }

    private static void register(ControllerRevision revision, String name, Class<? extends MetaTileEntity> machine)
        throws Exception {
        Class<?> factory = Class.forName(MachineLoader.class.getName() + "$ControllerFactory");
        Method method = MachineLoader.class.getDeclaredMethod("registerController", ControllerRevision.class,
            String.class, String.class, factory);
        method.setAccessible(true);
        var constructor = machine.getConstructor(int.class, String.class, String.class);
        Object binding = Proxy.newProxyInstance(factory.getClassLoader(), new Class<?>[] { factory },
            (proxy, invocation, args) -> constructor.newInstance(args));
        method.invoke(null, revision, name, machine.getSimpleName(), binding);
        require(GregTechAPI.METATILEENTITIES[revision.oldId()].getClass() == machine, "old controller registered");
        require(GregTechAPI.METATILEENTITIES[revision.newId()].getClass() == machine, "new controller registered");
    }

    private static <T> T controller(Class<T> type, int id, World world) {
        BaseMetaTileEntity tile = new BaseMetaTileEntity();
        tile.setWorldObj(world);
        tile.setInitialValuesAsNBT(null, (short) id);
        tile.enableWorking();
        require(tile.getMetaTileID() == id, "controller loaded by native meta ID");
        return type.cast(tile.getMetaTileEntity());
    }

    private static void attach(MetaTileEntity hatch, MTEMultiBlockBase machine) {
        BaseMetaTileEntity tile = new BaseMetaTileEntity();
        tile.setWorldObj(machine.getBaseMetaTileEntity().getWorld());
        hatch.setBaseMetaTileEntity(tile);
    }

    private static Fluid registerFluid(String name, boolean gas) {
        Fluid fluid = new Fluid(name).setGaseous(gas);
        require(FluidRegistry.registerFluid(fluid), "register fixture fluid " + name);
        return fluid;
    }

    private static void verifyRefills(Constructor<?> chunk, Method put, Object storage, Method amount, GTUOFluid vein)
        throws Exception {
        ControllerRevision revision = ControllerRevision.VEIN_STEAM_PYROLYZER;
        Method finish = MTEVeinSteamPyrolyzer.class.getDeclaredMethod("outputAfterRecipe");
        finish.setAccessible(true);
        for (int id : new int[] { revision.oldId(), revision.newId() }) {
            for (int rank = 1; rank <= VEIN_CAPS.length; rank++) {
                int cap = VEIN_CAPS[rank - 1];
                refill(id, rank, cap - VEIN_REFILLS[rank - 1] - 1, cap - 1, chunk, put, storage, amount, vein, finish);
                refill(id, rank, cap - 1, cap, chunk, put, storage, amount, vein, finish);
                refill(id, rank, cap, cap, chunk, put, storage, amount, vein, finish);
            }
            refill(id, 1, 9_999, 9_999, chunk, put, storage, amount, vein, finish);
            refill(id, 1, 10_001, 10_001, chunk, put, storage, amount, vein, finish);
            refill(id, 1, 12_000, 12_000, chunk, put, storage, amount, vein, finish);
            refill(id, 1, 20_000, 20_000, chunk, put, storage, amount, vein, finish);
            refill(id, 1, 20_001, 20_000, chunk, put, storage, amount, vein, finish);
            refill(id, 6, 19_990, 20_000, chunk, put, storage, amount, vein, finish);
            System.out.printf("RESULT pyrolyzer id=%d caps=500,2000,3000,6000,12000,20000 cycles=24%n", id);
        }
    }

    private static void refill(int id, int rank, int before, int after, Constructor<?> chunk, Method put, Object storage,
        Method amount, GTUOFluid vein, Method finish) throws Exception {
        World world = new DetachedWorld();
        var data = chunk.newInstance(before * UndergroundOil.DIVIDER, vein, vein.Registry);
        put.invoke(storage, world, 0, 0, data);
        var machine = controller(MTEVeinSteamPyrolyzer.class, id, world);
        machine.mSetTier = rank;
        require(machine.checkProcessing().wasSuccessful(), "pyrolyzer found native vein");
        require(machine.mMaxProgresstime == VEIN_TICKS[rank - 1] && machine.lEUt == -VEIN_STEAM[rank - 1],
            "pyrolyzer cycle duration and steam rate");
        int debit = VEIN_TICKS[rank - 1] * VEIN_STEAM[rank - 1];
        var steam = addSteam(machine, debit);
        paySteamCycle(machine);
        require(steam.getFluidAmount() == 0, "pyrolyzer exact cycle steam payment");
        finish.invoke(machine);
        require((int) amount.invoke(data) == after * UndergroundOil.DIVIDER,
            "pyrolyzer id=" + id + " rank=" + rank + " initial=" + before + " expected=" + after);
    }

    private static class DetachedWorld extends GTMockWorld {

        private final Chunk origin = new Chunk(this, 0, 0);

        @Override
        public Chunk getChunkFromChunkCoords(int x, int z) {
            if (x != 0 || z != 0) throw new AssertionError("Detached fixture requires origin chunk");
            return origin;
        }
    }

    public static final class ForgeWorldEvents implements IClassTransformer {

        private final EventSubscriptionTransformer forge = new EventSubscriptionTransformer();

        @Override
        public byte[] transform(String name, String transformedName, byte[] bytes) {
            return transformedName.startsWith("net.minecraftforge.event.world.")
                ? forge.transform(name, transformedName, bytes) : bytes;
        }
    }

    private record AirSource(int dimension, BiomeGenBase biome, Fluid gas) {}

    private static List<AirSource> airSources() {
        Config.prosperityDimId = PROSPERITY;
        GTSRBiomeAuthority.scoped(GTSRBiomeAuthority.DIM_KEY_PROSPERITY, PROSPERITY, null);
        AirSource steppe = prosperity(BiomeId.RUSTED_STEPPE, BiomeGenBase.plains, GTSRProsperityAirMaterials.WastesSigh);
        AirSource forest =
            prosperity(BiomeId.GEARWORK_FOREST, BiomeGenBase.forest, GTSRProsperityAirMaterials.ThickGrease);
        AirSource desert =
            prosperity(BiomeId.BRASS_WASTES, BiomeGenBase.desert, GTSRProsperityAirMaterials.MetalGrit);
        AirSource swamp =
            prosperity(BiomeId.FUMAROLE_SWAMP, BiomeGenBase.swampland, GTSRProsperityAirMaterials.UmbralMire);
        AirSource sanzu =
            prosperity(BiomeId.SANZU_RIVER, BiomeGenBase.river, GTSRProsperityAirMaterials.SanzuResidualSteam);
        AirSource withered =
            prosperity(BiomeId.WITHERED_RIVERBED, BiomeGenBase.beach, GTSRProsperityAirMaterials.WitheredBreath);
        return List.of(new AirSource(0, BiomeGenBase.plains, Materials.Air.mGas),
            new AirSource(-1, BiomeGenBase.hell, Materials.NetherAir.mFluid), steppe, forest, desert, swamp, sanzu,
            withered);
    }

    private static AirSource prosperity(BiomeId id, BiomeGenBase biome, Materials material) {
        GTSRBiomeAuthority.recordAllocation(id, biome.biomeID, biome.biomeID, biome);
        return new AirSource(PROSPERITY, biome, material.mGas);
    }

    private static final class AirWorld extends DetachedWorld {
        private WorldChunkManager manager;

        AirWorld(AirSource source) {
            provider.dimensionId = source.dimension;
            manager = new WorldChunkManagerHell(source.biome, 0.5F);
        }

        @Override
        public WorldChunkManager getWorldChunkManager() {
            return manager == null ? super.getWorldChunkManager() : manager;
        }
    }

    private static void verifyAir(List<AirSource> sources) throws Exception {
        ControllerRevision revision = ControllerRevision.AIR_COMPRESSOR;
        Method finish = MTEAirCompressor.class.getDeclaredMethod("addFluidOutputs", FluidStack[].class);
        finish.setAccessible(true);
        var fluids = MTEMultiBlockBase.class.getDeclaredField("mOutputFluids");
        fluids.setAccessible(true);
        for (int id : new int[] { revision.oldId(), revision.newId() }) {
            for (AirSource source : sources) {
                for (int rank = 1; rank <= AIR_YIELDS.length; rank++) {
                    var machine = controller(MTEAirCompressor.class, id, new AirWorld(source));
                    machine.mSetTier = rank;
                    var steam = addSteam(machine, 1_000_000);
                    var output = addOutput(machine);
                    int cycles = TEST_TICKS / AIR_TICKS[rank - 1];
                    int steamBefore = steam.getFluidAmount();
                    for (int cycle = 0; cycle < cycles; cycle++) {
                        require(machine.checkProcessing().wasSuccessful(), "air starts with steam and output space");
                        var planned = (FluidStack[]) fluids.get(machine);
                        require(planned[0].getFluid() == source.gas && planned[0].amount == AIR_YIELDS[rank - 1],
                            "source yield id=" + id + " rank=" + rank + " gas=" + source.gas.getName());
                        require(machine.mMaxProgresstime == AIR_TICKS[rank - 1] && machine.lEUt == -AIR_STEAM[rank - 1],
                            "air cycle duration and steam rate");
                        machine.mEfficiency = 10_000;
                        paySteamCycle(machine);
                        finish.invoke(machine, (Object) planned);
                    }
                    require(steamBefore - steam.getFluidAmount() == TEST_TICKS * AIR_STEAM[rank - 1],
                        "native steam consumed over same elapsed ticks");
                    require(output.getFluidAmount() == cycles * AIR_YIELDS[rank - 1],
                        "native output quantity over same elapsed ticks");
                }
                System.out.printf("RESULT air id=%d source=%s cycles tested over %d ticks at all six ranks%n",
                    id, source.gas.getName(), TEST_TICKS);
            }
            verifyAirBacklog(id, sources.get(0));
        }
    }

    private static void paySteamCycle(MTESteamMultiBlockBase<?> machine) {
        for (int tick = 0; tick < machine.mMaxProgresstime; tick++) {
            if (!machine.onRunningTick(null)) throw new AssertionError("native steam debit failed at tick " + tick);
        }
        checks++;
    }

    private static MTEHatchCustomFluidBase addSteam(MTESteamMultiBlockBase<?> machine, int amount) {
        Fluid steam = Materials.Steam.mGas;
        var hatch = new MTEHatchCustomFluidBase(steam, amount, "fixture.steam", 9, new String[0], null);
        attach(hatch, machine);
        hatch.setFillableStack(new FluidStack(steam, amount));
        machine.mSteamInputFluids.add(hatch);
        return hatch;
    }

    private static MTEHatchOutput addOutput(MTEAirCompressor machine) {
        var hatch = new MTEHatchOutput("fixture.output", 9, new String[0], null);
        attach(hatch, machine);
        machine.mOutputHatches.add(hatch);
        return hatch;
    }

    private static void verifyAirBacklog(int id, AirSource source) {
        var machine = controller(MTEAirCompressor.class, id, new AirWorld(source));
        var saved = new NBTTagCompound();
        saved.setInteger("mSetTier", 1);
        saved.setTag("gtsrCompletedCycleFluid", new FluidStack(source.gas, 800).writeToNBT(new NBTTagCompound()));
        machine.loadNBTData(saved);
        var steam = addSteam(machine, 1_000_000);
        var output = addOutput(machine);
        int capacity = output.getCapacity();
        output.setFillableStack(new FluidStack(source.gas, capacity - 319));
        require(machine.checkProcessing() == CheckRecipeResultRegistry.FLUID_OUTPUT_FULL, "pending partial backlog");
        require(output.getFluidAmount() == capacity, "partial backlog fills available 319 L");
        var intermediate = new NBTTagCompound();
        machine.saveNBTData(intermediate);
        require(FluidStack.loadFluidStackFromNBT(intermediate.getCompoundTag("gtsrCompletedCycleFluid")).amount == 481,
            "481 L of already-paid 800 L batch survives save");
        var resumed = controller(MTEAirCompressor.class, id, new AirWorld(source));
        resumed.loadNBTData(intermediate);
        var resumedSteam = addSteam(resumed, 1_000_000);
        output = addOutput(resumed);
        output.setFillableStack(new FluidStack(source.gas, capacity - 2_080));
        require(resumed.checkProcessing() == CheckRecipeResultRegistry.FLUID_OUTPUT_FULL,
            "remaining 1599 L cannot accept new batch");
        require(output.getFluidAmount() == capacity - 1_599, "recovered old 481 L exactly once");
        output.setFillableStack(new FluidStack(source.gas, capacity - 1_600));
        require(resumed.checkProcessing().wasSuccessful(), "1600 L space starts new bronze batch");
        require(steam.getFluidAmount() == 1_000_000 && resumedSteam.getFluidAmount() == 1_000_000,
            "backlog delivery does not consume steam again");
        System.out.printf("RESULT air id=%d pending=800 recovered=319+481 new-space=1600%n", id);
    }

    private static void verifyNei(List<AirSource> sources) {
        ProcessingMachineRecipes.registerAirCompressorRecipes();
        ProsperityAirCompressorRecipes.register();
        var recipes = GTSRRecipeMaps.airCompressorRecipes.getAllRecipes();
        for (AirSource source : sources) {
            var row = recipes.stream()
                .filter(recipe -> recipe.mFluidOutputs[0].getFluid() == source.gas).toList();
            require(row.size() == 1, "one NEI row per gas");
            var recipe = row.get(0);
            require(recipe.mFluidOutputs[0].amount == 1_600 && recipe.mDuration == 20 && recipe.mEUt == -20,
                "NEI row matches the bronze cycle");
            boolean prosperity = source.dimension == PROSPERITY;
            require(recipe.mFakeRecipe == prosperity
                && (ProsperityAirCompressorRecipes.sourceKey(recipe.mFluidOutputs[0]) != null) == prosperity,
                "NEI prosperity source metadata");
        }
        System.out.println("RESULT NEI air rows=8 bronze=1600L/20t steam=20L/t");
    }

    private static void verifyCombustion() {
        Fluid gas = registerFluid("thermal_balance_gas", true);
        Fluid liquid = registerFluid("thermal_balance_liquid", false);
        GTRecipeBuilder.builder().fluidInputs(new FluidStack(gas, 1))
            .metadata(GTRecipeConstants.FUEL_VALUE, 350).addTo(RecipeMaps.gasTurbineFuels);
        GTRecipeBuilder.builder().fluidInputs(new FluidStack(liquid, 1))
            .metadata(GTRecipeConstants.FUEL_VALUE, 450).addTo(RecipeMaps.dieselFuels);
        ControllerRevision revision = ControllerRevision.TCDS_CONTROLLER;
        for (int id : new int[] { revision.oldId(), revision.newId() }) {
            combust(id, gas, liquid, 100, 100, 0, 2_000, 70_000, 438);
            combust(id, gas, liquid, 100, 0, 100, 2_000, 90_000, 563);
            combust(id, gas, liquid, 100, 100, 100, 4_000, 160_000, 1_000);
            combust(id, gas, liquid, 100, 37, 11, 960, 35_800, 224);
            combust(id, gas, liquid, 1, 1, 0, 19, 0, 0);
            combust(id, gas, liquid, 1, 1, 0, 20, 700, 4);
            combustWithLargeAirBill(id, gas, false);
            combustWithLargeAirBill(id, gas, true);
            System.out.printf("RESULT TCDS id=%d gas=2000L oil=2000L dual=4000L reduced=960L boundary=19/20L%n",
                id);
            System.out.printf("RESULT TCDS id=%d large-bill short=2147483659L exact=2147483660L terminal=2147483660L%n",
                id);
        }
    }

    private static void combust(int id, Fluid gas, Fluid liquid, int flow, int gasLitres, int liquidLitres,
        int airLitres, int steam, int waterLitres) {
        var machine = controller(MTEThermoChemicalDenseSteamGenerator.class, id, new DetachedWorld());
        machine.mMachine = true;
        machine.mHeat = 100;
        machine.setFlow(flow);
        var gasTank = addInput(machine, gas, gasLitres);
        var oilTank = addInput(machine, liquid, liquidLitres);
        var airTank = addInput(machine, Materials.Air.mGas, airLitres);
        var waterTank = addInput(machine, Materials.DistilledWater.mFluid, 2_000);
        boolean burns = steam > 0;
        require(machine.checkProcessing().wasSuccessful() == burns, "thermal result id=" + id + " air=" + airLitres);
        require(machine.mCurrentOutputEquivalent == steam && machine.mCurrentAirConsumption == (burns ? airLitres : 0),
            "thermal output and air readout");
        require(gasTank.getFluidAmount() == (burns ? 0 : gasLitres) &&
            oilTank.getFluidAmount() == (burns ? 0 : liquidLitres) &&
            airTank.getFluidAmount() == (burns ? 0 : airLitres) && waterTank.getFluidAmount() == 2_000 - waterLitres,
            "ordinary hatches debit exact fuel, air and water");
        var snapshot = TcdsTerminalData.readSnapshot(TcdsTerminalData.assembleSnapshot(machine));
        require(snapshot != null && snapshot.airConsumption == (burns ? airLitres : 0),
            "terminal snapshot preserves regular air amount");
    }

    private static void combustWithLargeAirBill(int id, Fluid gas, boolean enough) {
        int fuel = 107_374_183;
        int water = 1_599_703;
        long bill = 2_147_483_660L;
        long supply = enough ? bill : bill - 1;
        var machine = controller(MTEThermoChemicalDenseSteamGenerator.class, id, new DetachedWorld());
        machine.mMachine = true;
        machine.mHeat = 100;
        machine.setFlow(fuel);
        var gasTank = addInput(machine, gas, fuel, 14);
        var waterTank = addInput(machine, Materials.DistilledWater.mFluid, water, 14);
        List<MTEHatchInput> airTanks = new ArrayList<>();
        for (long left = supply; left > 0;) {
            int stock = (int) Math.min(left, 131_072_000);
            airTanks.add(addInput(machine, Materials.Air.mGas, stock, 14));
            left -= stock;
        }
        require(machine.checkProcessing().wasSuccessful() == enough, "large air affordability");
        require(machine.mCurrentOutputEquivalent == (enough ? 255_952_480 : 0), "large air steam output");
        long expectedAir = enough ? bill : 0;
        require(machine.mCurrentAirConsumption == expectedAir, "exact air bill above int limit");
        require(gasTank.getFluidAmount() == (enough ? 0 : fuel) && waterTank.getFluidAmount() == (enough ? 0 : water)
            && airTanks.stream().mapToLong(MTEHatchInput::getFluidAmount).sum() == (enough ? 0 : supply),
            "all ordinary tank balances after large air request");

        byte[] payload = TcdsTerminalData.assembleSnapshot(machine);
        var snapshot = TcdsTerminalData.readSnapshot(payload);
        require(snapshot != null && snapshot.airConsumption == expectedAir, "terminal full precision air readout");
        require(machine.getEntryValue("tcds_air") == expectedAir, "machine display full precision air readout");
        if (enough) {
            byte[] legacy = Arrays.copyOf(payload, payload.length - Long.BYTES);
            var legacySnapshot = TcdsTerminalData.readSnapshot(legacy);
            require(legacySnapshot != null && legacySnapshot.airConsumption == Integer.MAX_VALUE,
                "original terminal snapshot remains decodable");
            require(TcdsTerminalData.readSnapshot(Arrays.copyOf(payload, payload.length - 1)) == null,
                "partial terminal extension rejected");
        }
    }

    private static MTEHatchInput addInput(MTEThermoChemicalDenseSteamGenerator machine, Fluid fluid, int amount) {
        return addInput(machine, fluid, amount, 5);
    }

    private static MTEHatchInput addInput(MTEThermoChemicalDenseSteamGenerator machine, Fluid fluid, int amount,
        int tier) {
        var hatch = new MTEHatchInput("fixture.input", tier, new String[0], null);
        attach(hatch, machine);
        require(amount <= hatch.getCapacity(), "fixture stock fits native hatch tier " + tier);
        if (amount > 0) hatch.setFillableStack(new FluidStack(fluid, amount));
        machine.mInputHatches.add(hatch);
        return hatch;
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
        checks++;
    }
}
