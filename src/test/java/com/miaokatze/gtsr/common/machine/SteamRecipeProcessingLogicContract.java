// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import static com.miaokatze.gtsr.ContractSupport.require;

import java.lang.reflect.Method;
import java.util.ArrayList;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.loader.recipes.PortableWeaponRecipeContracts;

import cpw.mods.fml.common.registry.GameRegistry;

/** Tests the real furnace recipe admission through the native GT processing logic and parallel helper. */
public final class SteamRecipeProcessingLogicContract {

    public static void main(String[] args) throws Exception {
        if (!com.miaokatze.gtsr.ContractSupport.enterNativeBootstrap(SteamRecipeProcessingLogicContract.class, args))
            return;
        Method setup = com.miaokatze.gtsr.ContractSupport.method(PortableWeaponRecipeContracts.class, "bootstrapGt");
        setup.invoke(null);
        Method item = com.miaokatze.gtsr.ContractSupport
            .method(PortableWeaponRecipeContracts.class, "item", String.class);
        Item regular = (Item) item.invoke(null, "gtsr_steam_contract:regular_input");
        Item product = (Item) item.invoke(null, "gtsr_steam_contract:product");
        GameRegistry.addSmelting(new ItemStack(regular, 1), new ItemStack(product, 1), 0);

        new AdmissionChecks(regular).checks();
        System.out.println("PASS native steam recipe admission, credit, fuel lock and partial parallel");
    }

    private static final class AdmissionChecks {

        private final Furnace furnace = new Furnace();
        private final Item regular;

        private AdmissionChecks(Item regular) {
            this.regular = regular;
        }

        private void checks() {
            Fluid heated = SteamFuel.SUPERHEATED.resolveFluid();
            require(heated != null, "heated steam registered");
            for (int batchSize : new int[] { 1, 128 }) {
                ItemStack stock = new ItemStack(regular, 8);
                furnace.mSetTier = 1;
                furnace.stock = new FluidStack(heated, 1000);
                require(
                    !furnace.logic(stock, batchSize)
                        .process()
                        .wasSuccessful() && stock.stackSize == 8,
                    "bronze rejects illegal fuel before material intake, batch size " + batchSize);

                furnace.mSetTier = 2;
                furnace.stock.amount = 7;
                require(
                    !furnace.logic(stock, batchSize)
                        .process()
                        .wasSuccessful() && stock.stackSize == 8,
                    "steel needs a full first tick for at least one lane, batch size " + batchSize);

                furnace.stock.amount = 16;
                SteamRecipeProcessingLogic partial = furnace.logic(stock, batchSize);
                require(
                    partial.process()
                        .wasSuccessful() && partial.getCalculatedEut() == 4,
                    "native first width is two of four, batch size " + batchSize);
                require(
                    stock.stackSize == (batchSize == 1 ? 6 : 0) && furnace.stock.amount == 16,
                    "material follows actual native parallel and preview spends no steam");
                require(partial.plannedFuel() == SteamFuel.SUPERHEATED, "admitted ticket locks its fuel");
            }

            furnace.mSetTier = 4;
            Fluid dense = SteamFuel.DENSE_SUPERHEATED.resolveFluid();
            if (dense == null) FluidRegistry.registerFluid(new Fluid("densesuperheatedsteam"));
            furnace.stock = null;
            furnace.creditFuel = SteamFuel.DENSE_SUPERHEATED;
            furnace.credit = 7_999;
            ItemStack stock = new ItemStack(regular, 8);
            require(
                !furnace.logic(stock, 1)
                    .process()
                    .wasSuccessful() && stock.stackSize == 8,
                "short same-fuel credit");
            furnace.credit = 8_000;
            SteamRecipeProcessingLogic creditOnly = furnace.logic(stock, 1);
            require(
                creditOnly.process()
                    .wasSuccessful() && creditOnly.getCurrentParallels() == 1
                    && stock.stackSize == 7,
                "credit alone pays one first tick without a physical tank");
            require(
                creditOnly.plannedFuel() == furnace.creditFuel && furnace.credit == 8_000,
                "preview neither clears nor debits credit");

            furnace.mSetTier = 6;
            Fluid supercritical = SteamFuel.SUPERCRITICAL.resolveFluid();
            if (supercritical == null) {
                FluidRegistry.registerFluid(new Fluid("supercriticalsteam"));
                supercritical = SteamFuel.SUPERCRITICAL.resolveFluid();
            }
            furnace.stock = new FluidStack(supercritical, 139);
            furnace.credit = 0;
            ItemStack shortStock = new ItemStack(regular, 20);
            SteamRecipeProcessingLogic shortBatch = furnace.logic(shortStock, 128);
            require(
                shortBatch.process()
                    .wasSuccessful() && shortBatch.getCalculatedEut() == 9,
                "short-duration batch retains four-unit native first width");
            require(
                shortBatch.getCurrentParallels() == 6 && shortStock.stackSize == 14
                    && shortBatch.workMillis(shortBatch.getDuration()) == 15_360,
                "the first tick admits only the extra partial round that can actually be paid");
        }
    }

    private static final class Furnace extends MTELargeSteamFurnace {

        private FluidStack stock;
        private SteamFuel creditFuel;
        private long credit;

        private Furnace() {
            super("gtsr_steam_admission_contract");
        }

        private SteamRecipeProcessingLogic logic(ItemStack input, int batchSize) {
            var logic = (SteamRecipeProcessingLogic) createProcessingLogic();
            logic.setRecipeMap(getRecipeMap())
                .setMachine(this)
                .setVoidProtection(false, false)
                .setAvailableVoltage(32)
                .setAvailableAmperage(8)
                .setMaxParallelSupplier(() -> 4)
                .setBatchSize(batchSize)
                .setInputItems(input);
            return logic;
        }

        @Override
        public ArrayList<FluidStack> getAllSteamStacks() {
            ArrayList<FluidStack> result = new ArrayList<>();
            if (stock != null) result.add(stock);
            return result;
        }

        @Override
        public long gtsr$steamFuelCredit(SteamFuel fuel) {
            return fuel == creditFuel ? credit : 0;
        }

        @Override
        public int getIdealStatus() {
            return 6;
        }

        @Override
        public int getRepairStatus() {
            return 6;
        }
    }
}
