// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.function.BiFunction;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;

import org.apache.commons.lang3.tuple.Pair;

import com.miaokatze.gtsr.common.blocks.BlockSteamComponent;
import com.miaokatze.gtsr.common.blocks.BlockTungstenSteelGearbox;
import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.machine.base.MTEHatchPressureSteamInput;
import com.miaokatze.gtsr.common.machine.base.MTEPressureSteamCoolingHatch;
import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.steam.SteamFuelAccount;
import com.miaokatze.gtsr.common.steam.SteamWorkBudget;
import com.miaokatze.gtsr.common.structure.RebuiltMachineMaterials;
import com.miaokatze.gtsr.loader.recipes.PortableWeaponRecipeContracts;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.Materials;
import gregtech.api.enums.MaterialsIDMap;
import gregtech.api.interfaces.IOutputBus;
import gregtech.api.interfaces.ITexture;
import gregtech.api.logic.ProcessingLogic;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.OverclockCalculator;
import gregtech.api.util.ParallelHelper;
import gregtech.common.blocks.BlockCasings1;
import gregtech.common.blocks.BlockCasings2;
import gregtech.common.blocks.BlockCasings4;
import gregtech.common.blocks.BlockFrameBox;

/** Exercises the production processing logic and native GT helpers without starting a world. */
public final class KineticArrayContracts {

    private static Item input;
    private static Item product;
    private static GTRecipe recipe;
    private static int checks;

    private KineticArrayContracts() {}

    public static void main(String[] args) throws Exception {
        Class<?> bootstrap = Class.forName("com.miaokatze.gtsr.compat.gtnl.GtnlNativeBootstrap");
        Method enter = bootstrap.getDeclaredMethod("enter", String.class, String[].class);
        enter.setAccessible(true);
        if (!(Boolean) enter.invoke(null, KineticArrayContracts.class.getName(), args)) return;
        Method setup = PortableWeaponRecipeContracts.class.getDeclaredMethod("bootstrapGt");
        setup.setAccessible(true);
        setup.invoke(null);
        // Initialize the real GT frame metadata before the shared part catalog captures it.
        var materialIds = MaterialsIDMap.class.getDeclaredConstructor();
        materialIds.setAccessible(true);
        MaterialsIDMap.class.getMethod("register")
            .invoke(materialIds.newInstance());
        // Constructors register all casing items; only their native metadata-to-texture methods are needed here.
        GregTechAPI.sBlockCasings1 = allocate(BlockCasings1.class);
        GregTechAPI.sBlockCasings2 = allocate(BlockCasings2.class);
        GregTechAPI.sBlockCasings4 = allocate(BlockCasings4.class);
        GregTechAPI.sBlockFrames = allocate(BlockFrameBox.class);
        BlocksGTSR.aluminiumPipeCasing = allocate(BlockSteamComponent.class);
        BlocksGTSR.stainlessSteelPipeCasing = allocate(BlockSteamComponent.class);
        BlocksGTSR.aluminiumGearbox = allocate(BlockSteamComponent.class);
        BlocksGTSR.stainlessSteelGearbox = allocate(BlockSteamComponent.class);
        BlocksGTSR.tungstenSteelGearbox = allocate(BlockTungstenSteelGearbox.class);
        GTModHandler.sSuperHeatedSteamFluidIDs.add(FluidRegistry.getFluid("ic2superheatedsteam").getID());
        Method item = PortableWeaponRecipeContracts.class.getDeclaredMethod("item", String.class);
        item.setAccessible(true);
        input = (Item) item.invoke(null, "gtsr_kinetic_contract:input");
        product = (Item) item.invoke(null, "gtsr_kinetic_contract:product");
        recipe = GTValues.RA.stdBuilder()
            .itemInputs(new ItemStack(input, 1))
            .itemOutputs(new ItemStack(product, 1))
            .duration(120)
            .eut(24)
            .addTo(RecipeMaps.maceratorRecipes)
            .iterator()
            .next();
        oldBudgetBaseline();
        materialBudgets();
        admissionLimits();
        fractionalCoolingAdmission();
        preserveSharedFluidOutput();
        pressureFuelWork();
        constructionMaterialOrder();
        materialSyncAndLegacyNbt();
        System.out.println("PASS kinetic array: " + checks + " checks; GT=.277; game_started=false");
    }

    private static void oldBudgetBaseline() throws Exception {
        ItemStack stock = new ItemStack(input, 4);
        OverclockCalculator calculator = OverclockCalculator.ofNoOverclock(recipe).setEUtDiscount(.6);
        ParallelHelper old = new ParallelHelper().setRecipe(recipe)
            .setMachine(new Machine(1), false, false)
            .setItemInputs(stock)
            .setAvailableEUt(32)
            .setMaxParallel(8)
            .setEUtModifier(1)
            .setConsumption(true)
            .setOutputCalculation(true)
            .setCalculator(calculator)
            .build();
        check(old.getResult().wasSuccessful() && old.getCurrentParallel() == 1, "old native budget admits one");
        check(stock.stackSize == 3 && old.getItemOutputs()[0].stackSize == 1, "old native input/output one");
    }

    private static void materialBudgets() throws Exception {
        int[] parallels = { 2, 3, 4, 2, 2 }, ticks = { 60, 46, 38, 55, 52 };
        int[] eu = { 29, 29, 28, 26, 23 }, steam = { 116, 58, 28, 78, 69 };
        for (int tier = 1; tier <= parallels.length; tier++) {
            Machine machine = new Machine(tier);
            ItemStack stock = new ItemStack(input, 8);
            ProcessingLogic logic = machine.logic(stock);
            check(logic.process().wasSuccessful(), "material " + tier + " starts");
            check(logic.getCurrentParallels() == parallels[tier - 1], "material native parallel " + tier);
            check(stock.stackSize == 8 - parallels[tier - 1], "material native actual consumption " + tier);
            check(logic.getOutputItems()[0].stackSize == parallels[tier - 1], "material native actual output " + tier);
            check(logic.getCalculatedEut() == eu[tier - 1], "native discounted EU ceil applies to total " + tier);
            check(logic.getDuration() == ticks[tier - 1], "no overclock; native material speed " + tier);
            check(machine.steamCostForEUt(logic.getCalculatedEut()) == steam[tier - 1], "steam uses actual EU " + tier);
            check(machine.steam.getFluid().amount == 10000, "preview neither consumes nor duplicates steam " + tier);
        }
        // A generous single supply must admit the physical cap independently of the discount.
        Machine largeSupply = new Machine(1);
        largeSupply.power = 128;
        largeSupply.maxParallel = 4;
        ItemStack four = new ItemStack(input, 4);
        ProcessingLogic logic = largeSupply.logic(four);
        check(logic.process().wasSuccessful() && logic.getCurrentParallels() == 4, "ample single supply admits four");
        check(four.stackSize == 0 && logic.getOutputItems()[0].stackSize == 4, "four actual inputs and outputs");
        check(logic.getCalculatedEut() == 58, "four native discounted recipes cost 58 EU/t");
    }

    private static void pressureFuelWork() throws Exception {
        SteamFuel[] fuels = { SteamFuel.SUPERHEATED, SteamFuel.DENSE_SUPERHEATED, SteamFuel.SUPERCRITICAL,
            SteamFuel.DENSE_SUPERCRITICAL };
        int[] expected = { 4, 8, 16, 32 };
        for (int i = 0; i < fuels.length; i++) {
            check(MTEKineticProcessingArray.fuelSpeed(fuels[i]) == expected[i], "kinetic fuel speed " + fuels[i]);
            check(MTEKineticProcessingArray.fuelParallelLimit(8, fuels[i]) == (i < 2 ? 8 : 16),
                "kinetic fuel multiplies the configured base parallel once " + fuels[i]);
        }
        check(SteamWorkBudget.charge(503, 50, 0, 32) == 321, "first 32 units use the exact frozen work fraction");
        check(SteamWorkBudget.charge(503, 50, 32, 18) == 182, "last 18 units account for the entire remainder");
        Fluid supercritical = SteamFuel.SUPERCRITICAL.resolveFluid();
        if (supercritical == null) {
            FluidRegistry.registerFluid(new Fluid("supercriticalsteam"));
            supercritical = SteamFuel.SUPERCRITICAL.resolveFluid();
        }
        Machine machine = new Machine(2);
        machine.power = 16384;
        machine.setAlwaysMaxParallel(false);
        machine.setPowerPanelMaxParallel(8);
        machine.steam.contents(new FluidStack(supercritical, 10000));
        set(machine, "checkingFuel", SteamFuel.SUPERCRITICAL);
        for (int stockSize : new int[] { 20, 11 }) {
            ItemStack stock = new ItemStack(input, stockSize);
            ProcessingLogic logic = machine.logic(stock);
            int expectedParallel = Math.min(stockSize, 16);
            check(logic.process().wasSuccessful() && logic.getCurrentParallels() == expectedParallel,
                "native supercritical preview and commit use the same scaled limit");
            check(stock.stackSize == stockSize - expectedParallel
                && logic.getOutputItems()[0].stackSize == expectedParallel,
                "native supercritical commitment consumes only actual available recipe portions");
            check(machine.steam.getFluid().amount == 10000, "native recipe preflight does not debit steam");
        }
        machine.steam.contents(new FluidStack(supercritical, 1));
        ItemStack stock = new ItemStack(input, 20);
        check(!machine.logic(stock).process().wasSuccessful() && stock.stackSize == 20,
            "advanced fuel peak admission rejects a shortage before material debit");
    }

    private static void admissionLimits() throws Exception {
        Machine panel = new Machine(1);
        panel.setAlwaysMaxParallel(false);
        panel.setPowerPanelMaxParallel(1);
        ItemStack stock = new ItemStack(input, 4);
        ProcessingLogic logic = panel.logic(stock);
        check(logic.process().wasSuccessful() && logic.getCurrentParallels() == 1, "native panel cap one");
        check(stock.stackSize == 3 && logic.getOutputItems()[0].stackSize == 1, "panel actual input/output one");

        Machine single = new Machine(1);
        logic = single.logic(new ItemStack(input, 1));
        check(logic.process().wasSuccessful() && logic.getCurrentParallels() == 1, "single input is limiting");

        Machine limitedOutput = new Machine(1);
        limitedOutput.output.mInventory[0] = new ItemStack(product, 63);
        stock = new ItemStack(input, 4);
        logic = limitedOutput.logic(stock);
        check(logic.process().wasSuccessful() && logic.getCurrentParallels() == 1, "native output protection cap one");
        check(stock.stackSize == 3 && logic.getOutputItems()[0].stackSize == 1, "output cap consumes one");
        check(limitedOutput.output.mInventory[0].stackSize == 63, "preview leaves output inventory untouched");

        Machine noSteam = new Machine(1);
        noSteam.steam.amount(115);
        stock = new ItemStack(input, 4);
        logic = noSteam.logic(stock);
        CheckRecipeResult result = logic.process();
        check(!result.wasSuccessful() && stock.stackSize == 4, "one litre short of discounted steam rejects before input");
        check(noSteam.steam.getFluid().amount == 115, "failed preview preserves steam");

        Machine fullCooling = new Machine(1);
        Cooling cooling = new Cooling();
        list(fullCooling, "mPressureCoolingHatches").add(cooling);
        stock = new ItemStack(input, 4);
        logic = fullCooling.logic(stock);
        check(!logic.process().wasSuccessful() && stock.stackSize == 4, "full cooling rejects before input");
        check(fullCooling.steam.getFluid().amount == 10000, "full cooling preserves steam");
    }

    private static void fractionalCoolingAdmission() {
        if (FluidRegistry.getFluid("densesteam") == null) FluidRegistry.registerFluid(new Fluid("densesteam"));
        if (FluidRegistry.getFluid("ic2distilledwater") == null)
            FluidRegistry.registerFluid(new Fluid("ic2distilledwater"));
        Materials.DistilledWater.mFluid = FluidRegistry.getFluid("ic2distilledwater");
        SteamFuelAccount account = new SteamFuelAccount();
        SteamFuel dense = SteamFuel.DENSE_SUPERHEATED;
        int divisor = dense.billingDivisor();
        Cooling denseTank = new Cooling(dense.coolant());
        var denseCooling = Collections.singletonList(denseTank);
        account.credit(dense, 1, divisor);
        check(SteamWorkBudget.hasCoolingRoom(account, dense, 1_600, denseCooling),
            "a full condenser still permits work that does not use a whole litre of dense steam");
        check(account.spend(dense, 1_600, divisor), "pay work from the dense steam credit");
        check(SteamWorkBudget.hasCoolingRoom(account, dense, 399, denseCooling),
            "fractional steam remains below one litre");
        check(!SteamWorkBudget.hasCoolingRoom(account, dense, 400, denseCooling),
            "one complete litre needs condenser room");
        denseTank.freeOneLitre();
        check(SteamWorkBudget.hasCoolingRoom(account, dense, 400, denseCooling), "one litre of room is enough");
        check(account.available(dense) == 400 && account.pendingCoolant() == 0, "preview leaves the account intact");

        SteamFuel steam = SteamFuel.STEAM;
        Cooling waterTank = new Cooling(steam.coolant());
        var waterCooling = Collections.singletonList(waterTank);
        account.credit(steam, 159, 1);
        check(SteamWorkBudget.hasCoolingRoom(account, steam, 159, waterCooling),
            "159 litres of steam do not produce water");
        check(account.spend(steam, 159, 1), "pay 159 litres of ordinary steam");
        SteamFuelAccount restored = new SteamFuelAccount();
        restored.load(account.save());
        check(!SteamWorkBudget.hasCoolingRoom(restored, steam, 1, waterCooling),
            "after reload 159 plus one litre of steam needs room for one litre of water");
        restored.credit(steam, 1, 1);
        check(restored.spend(steam, 1, 1), "complete one litre of water");
        check(!SteamWorkBudget.hasCoolingRoom(restored, steam, 0, waterCooling), "existing water still needs room");
        waterTank.freeOneLitre();
        check(SteamWorkBudget.hasCoolingRoom(restored, steam, 0, waterCooling), "one litre of room accepts pending water");
        check(SteamWorkBudget.hasCoolingRoom(restored, dense, 399, denseCooling) && restored.pendingCoolant() == 1,
            "previewing a different fuel neither reserves room for old cooling nor changes that account");
    }

    private static void preserveSharedFluidOutput() throws Exception {
        Method legacyCooling = MTEKineticProcessingArray.class.getDeclaredMethod("outputCoolingSteam", long.class);
        Method flushCooling = MTEKineticProcessingArray.class.getDeclaredMethod("drainRecipeCooling");
        legacyCooling.setAccessible(true);
        flushCooling.setAccessible(true);
        SteamFuel fuel = SteamFuel.SUPERHEATED;
        Fluid recipeFluid = FluidRegistry.getFluid("ic2distilledwater");

        for (boolean legacy : new boolean[] { false, true }) {
            Machine machine = new Machine(1);
            MTEHatchOutput shared = new MTEHatchOutput("kinetic_shared_output", 1, new String[0], null) {

                @Override
                public boolean isValid() {
                    return true;
                }
            };
            shared.setBaseMetaTileEntity(new BaseMetaTileEntity());
            machine.mOutputHatches.add(shared);
            machine.mOutputFluids = new FluidStack[] { new FluidStack(recipeFluid, 12) };
            SteamFuelAccount account = (SteamFuelAccount) get(machine, "steamAccount");
            if (legacy) {
                legacyCooling.invoke(machine, 17L);
            } else {
                account.credit(fuel, 17, 1);
                check(account.spend(fuel, 17, 1), "register new work steam as physically consumed");
                flushCooling.invoke(machine);
            }
            check(shared.getFluid() == null && account.pendingCoolant() == 17,
                "shared tank stays free while recipe fluid is pending even on the legacy in-flight path");
            check(machine.finishFluidOutput(), "native fluid output commits before deferred cooling");
            check(shared.getFluid() != null && shared.getFluid().getFluid() == recipeFluid
                && shared.getFluid().amount == 12 && account.pendingCoolant() == 17,
                "incompatible shared tank keeps the cooling debt while delivering the actual recipe output");
            shared.drain(12, true);
            flushCooling.invoke(machine);
            check(shared.getFluid() != null && shared.getFluid().getFluid() == fuel.coolant()
                && shared.getFluid().amount == 17 && account.pendingCoolant() == 0,
                "deferred cooling resumes when the tank is free, with no loss or duplication");
        }
    }

    private static void constructionMaterialOrder() {
        checkConstructionParts("shell", RebuiltMachineMaterials.shellChoices(), RebuiltMachineMaterials::shellTier);
        checkConstructionParts("pipe", RebuiltMachineMaterials.pipeChoices(), RebuiltMachineMaterials::pipeTier);
        checkConstructionParts("gear", RebuiltMachineMaterials.gearChoices(), RebuiltMachineMaterials::gearTier);
        checkConstructionParts("frame", RebuiltMachineMaterials.frameChoices(), RebuiltMachineMaterials::frameTier);
    }

    private static void checkConstructionParts(String part, List<Pair<Block, Integer>> choices,
        BiFunction<Block, Integer, Integer> materialOf) {
        // Steel, aluminium, stainless steel, titanium, tungsten steel in construction order.
        int[] savedMaterialIds = { 1, 4, 5, 2, 3 };
        check(choices.size() == savedMaterialIds.length, part + " has five construction options");
        for (int i = 0; i < savedMaterialIds.length; i++) {
            Pair<Block, Integer> choice = choices.get(i);
            Integer material = materialOf.apply(choice.getLeft(), choice.getRight());
            check(material != null && material == savedMaterialIds[i],
                part + " channel " + (i + 1) + " resolves to the expected saved material ID");
            check(RebuiltMachineMaterials.materialRank(savedMaterialIds[i]) == i + 2,
                part + " channel " + (i + 1) + " follows steam material progression");
        }
    }

    private static void materialSyncAndLegacyNbt() throws Exception {
        Method texture = MTEKineticProcessingArray.class.getDeclaredMethod("getCasingTextureIndex");
        texture.setAccessible(true);
        int[] expected = { 16, 50, 48, 17, 49 };
        for (int tier = 1; tier <= expected.length; tier++) {
            Machine server = new Machine(tier);
            server.mCasingTier = 12;
            set(server, "mTextureMaterialTier", tier);
            byte data = server.getUpdateData();
            check((data & 0x80) == 0, "material update stays inside GT seven bits " + tier);
            Machine client = new Machine(1);
            client.onValueUpdate(data);
            check(client.mMaterialTier == tier, "native packet material roundtrip " + tier);
            check(((Integer) get(client, "mSyncedCasingTier")) == 12, "packet preserves voltage " + tier);
            check(((Integer) texture.invoke(client)) == expected[tier - 1], "native casing texture metadata " + tier);

            NBTTagCompound legacy = new NBTTagCompound();
            legacy.setInteger("mMaterialTier", tier);
            legacy.setInteger("mCasingTier", 1);
            Machine restored = new Machine(1);
            restored.loadNBTData(legacy);
            check(restored.mMaterialTier == tier && restored.mPipeTier == tier && restored.mGearTier == tier,
                "legacy NBT restores shared material " + tier);
            check(((Integer) texture.invoke(restored)) == 16, "unvalidated reload uses steel fallback " + tier);
        }
        Machine empty = new Machine(1);
        empty.loadNBTData(new NBTTagCompound());
        check(empty.mMaterialTier == -1 && ((Integer) texture.invoke(empty)) == 16, "old missing material uses steel");
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), type));
    }

    private static Object get(Object owner, String name) throws Exception {
        Field field = MTEKineticProcessingArray.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static void set(Object owner, String name, Object value) throws Exception {
        Field field = MTEKineticProcessingArray.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(owner, value);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object owner, String name) throws Exception {
        return (List<Object>) get(owner, name);
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }

    private static final class Machine extends MTEKineticProcessingArray {

        private long power = 32;
        private final Steam steam = new Steam();
        private final MTEHatchOutputBus output = new MTEHatchOutputBus("kinetic_output", 0, 1, new String[0], null);

        private Machine(int tier) throws Exception {
            super("kinetic_contract");
            BaseMetaTileEntity tile = new BaseMetaTileEntity();
            Field facing = BaseMetaTileEntity.class.getDeclaredField("mFacing");
            facing.setAccessible(true);
            facing.set(tile, ForgeDirection.NORTH);
            setBaseMetaTileEntity(tile);
            setMaterialTier(tier);
            fixAllIssues();
            mCasingTier = mGlassTier = mMachineTier = 1;
            maxParallel = 8;
            set(this, "internalMachineStack", new ItemStack(input, 1));
            list(this, "mPressureSteamInputs").add(steam);
        }

        private ProcessingLogic logic(ItemStack stock) {
            ProcessingLogic logic = createProcessingLogic();
            setProcessingLogicPower(logic);
            return logic.setRecipeMap(RecipeMaps.maceratorRecipes)
                .setMachine(this)
                .setVoidProtection(true, true)
                .setInputItems(stock);
        }

        private boolean finishFluidOutput() {
            boolean accepted = addFluidOutputs(mOutputFluids);
            mOutputFluids = null;
            outputAfterRecipe();
            return accepted;
        }

        @Override
        public long getMaxInputPower() {
            return power;
        }

        @Override
        public List<IOutputBus> getOutputBusses() {
            return Collections.<IOutputBus>singletonList(output);
        }

        @Override
        public boolean canDumpItemToME(List<gregtech.api.util.GTUtility.ItemId> outputs) {
            return false;
        }
    }

    private static final class Steam extends MTEHatchPressureSteamInput {

        private Steam() {
            super("kinetic_steam", 1, new String[0], null);
            amount(10000);
        }

        private void amount(int amount) {
            mFluid = FluidRegistry.getFluidStack("ic2superheatedsteam", amount);
        }

        private void contents(FluidStack stack) {
            mFluid = stack;
        }

        @Override
        public boolean isValid() {
            return true;
        }

        @Override
        public FluidTankInfo[] getTankInfo(ForgeDirection side) {
            return new FluidTankInfo[] { new FluidTankInfo(mFluid, getCapacity()) };
        }
    }

    private static final class Cooling extends MTEPressureSteamCoolingHatch {

        private Cooling() {
            this(FluidRegistry.getFluid("steam"));
        }

        private Cooling(Fluid fluid) {
            super("kinetic_cooling", 8, new String[0], (ITexture[][][]) null);
            setBaseMetaTileEntity(new BaseMetaTileEntity());
            mFluid = new FluidStack(fluid, getCapacity());
        }

        private void freeOneLitre() {
            mFluid.amount--;
        }

        @Override
        public boolean canStoreFluid(FluidStack fluid) {
            return fluid != null && mFluid.isFluidEqual(fluid);
        }

        @Override
        public boolean isValid() {
            return true;
        }
    }
}
