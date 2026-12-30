// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.Catalog;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.Recipe;
import com.miaokatze.gtsr.common.critical.CriticalChemicalBlends.Result;
import com.miaokatze.gtsr.common.critical.CriticalGTRecipes.ChemicalFuel;

import gregtech.api.util.GTUtility;

/** Full-stock fuel ratio, single rounded auxiliary bill, then the existing receipt ledger. */
final class CriticalChemicalPayment {

    private CriticalChemicalPayment() {}

    enum Problem {

        CONFIG("config", "请选择可用的燃料配方"),
        EXTRA("extra", "输入仓含有配方外的燃料"),
        RATIO("ratio", "燃料比例不符"),
        OXIDIZER("oxidizer", "氧化剂不足"),
        PROMOTER("promoter", "助燃剂不足"),
        SPECIAL("special", "特殊流体不足");

        final String key, reason;

        Problem(String key, String reason) {
            this.key = "runtime.chemical." + key;
            this.reason = reason;
        }
    }

    /** Empty on failure. Stock is already deduplicated by CriticalEnergyPorts, including shared ME views. */
    static Problem plan(Recipe recipe, Set<String> registered, Map<String, BigInteger> stock,
        Map<String, BigInteger> bill) {
        if (recipe == null || !recipe.valid()) return Problem.CONFIG;
        BigInteger total = BigInteger.ZERO;
        int parts = 0;
        for (int i = 0; i < recipe.fuels.length; i++) {
            String id = recipe.fuels[i];
            if (!registered.contains(id)) return Problem.CONFIG;
            BigInteger amount = stock.getOrDefault(id, BigInteger.ZERO);
            if (amount.signum() <= 0) return Problem.RATIO;
            total = total.add(amount);
            parts += recipe.parts[i];
        }
        List<String> selected = Arrays.asList(recipe.fuels);
        for (Map.Entry<String, BigInteger> row : stock.entrySet()) {
            String id = row.getKey();
            if (row.getValue()
                .signum() > 0 && registered.contains(id)
                && !selected.contains(id)) return Problem.EXTRA;
        }
        for (int i = 0; i < recipe.fuels.length; i++) {
            BigInteger amount = stock.get(recipe.fuels[i]);
            if (!amount.multiply(BigInteger.valueOf(parts))
                .equals(total.multiply(BigInteger.valueOf(recipe.parts[i])))) return Problem.RATIO;
        }
        BigInteger oxygen = required(total, recipe.oxy);
        BigInteger promoter = required(total, recipe.pro);
        BigInteger special = required(total, recipe.dose);
        if (stock.getOrDefault(recipe.oxidizer, BigInteger.ZERO)
            .compareTo(oxygen) < 0) return Problem.OXIDIZER;
        if (stock.getOrDefault(CriticalChemicalBlends.PROMOTER, BigInteger.ZERO)
            .compareTo(promoter) < 0) return Problem.PROMOTER;
        if (stock.getOrDefault(recipe.special, BigInteger.ZERO)
            .compareTo(special) < 0) return Problem.SPECIAL;
        for (String fuel : recipe.fuels) bill.put(fuel, stock.get(fuel));
        bill.put(recipe.oxidizer, oxygen);
        bill.put(CriticalChemicalBlends.PROMOTER, promoter);
        if (special.signum() > 0) bill.put(recipe.special, special);
        return null;
    }

    private static BigInteger required(BigInteger total, int parts) {
        return total.multiply(BigInteger.valueOf(parts))
            .add(BigInteger.valueOf(99))
            .divide(BigInteger.valueOf(100));
    }

    static boolean capture(CriticalMachineState state, NBTTagCompound data, List<CriticalEnergyPorts.Input> inputs) {
        Catalog catalog = CriticalChemicalBlends.catalog();
        int slot = CriticalChemicalBlends.active(state);
        Recipe recipe = CriticalChemicalBlends.preset(state, slot);
        if (!catalog.supports(recipe)) return state.failRuntime(Problem.CONFIG.key, Problem.CONFIG.reason);
        Map<String, BigInteger> stock = new LinkedHashMap<>();
        for (CriticalEnergyPorts.Input source : inputs) {
            String id = source.fluid.getFluid()
                .getName();
            ChemicalFuel fuel = catalog.prices.get(id);
            if (fuel == null) {
                if (!CriticalChemicalProfiles.auxiliary(id) || source.fluid.tag != null) continue;
            } else if (!source.fluid.isFluidEqual(fuel.fluid)) {
                if (catalog.identities.contains(GTUtility.FluidId.create(source.fluid)))
                    return state.failRuntime(Problem.EXTRA.key, Problem.EXTRA.reason);
                continue;
            }
            stock.merge(id, BigInteger.valueOf(source.amount), BigInteger::add);
        }
        Map<String, BigInteger> bill = new LinkedHashMap<>();
        Problem problem = plan(recipe, catalog.prices.keySet(), stock, bill);
        if (problem != null) return state.failRuntime(problem.key, problem.reason);
        NBTTagList payment = new NBTTagList();
        for (Map.Entry<String, BigInteger> target : bill.entrySet()) {
            String id = target.getKey();
            ChemicalFuel fuel = catalog.prices.get(id);
            FluidStack stack = fuel == null ? FluidRegistry.getFluidStack(id, 1) : fuel.fluid;
            NBTTagCompound entry = stack.writeToNBT(new NBTTagCompound());
            entry.setString(
                "targetLitres",
                target.getValue()
                    .toString());
            entry.setString("confirmedLitres", "0");
            entry.setString("euPerL", fuel == null ? "0" : fuel.euPerL.toString());
            entry.setInteger("spectrum", fuel == null ? -1 : fuel.spectrum);
            payment.appendTag(entry);
        }
        data.setTag("chemicalCompoundPayment", payment);
        data.setTag("chemicalPaymentBlend", CriticalChemicalBlends.write(recipe));
        data.setString("chemicalPaymentRecipe", "blend." + slot);
        return true;
    }

    /** Frozen quantities, shares, spectra and EU/L are independent of later terminal or GT recipe edits. */
    static Settlement verify(NBTTagCompound data) {
        String preset = data.getString("chemicalPaymentRecipe");
        boolean known = false;
        for (int i = 0; i < CriticalChemicalBlends.SLOTS; i++) if (preset.equals("blend." + i)) known = true;
        Recipe recipe = CriticalChemicalBlends.read(data.getCompoundTag("chemicalPaymentBlend"));
        NBTTagList entries = data.getTagList("chemicalCompoundPayment", 10);
        if (!known || recipe == null || entries.tagCount() != recipe.inputs().length)
            throw new IllegalStateException("Invalid frozen blend");
        Map<String, ChemicalFuel> fuels = new LinkedHashMap<>();
        Map<String, BigInteger> targets = new LinkedHashMap<>();
        BigInteger litres = BigInteger.ZERO, heat = BigInteger.ZERO;
        for (int i = 0; i < entries.tagCount(); i++) {
            NBTTagCompound entry = entries.getCompoundTagAt(i);
            FluidStack fluid = FluidStack.loadFluidStackFromNBT(entry);
            if (fluid == null) throw new IllegalStateException("Unknown frozen fluid");
            String id = fluid.getFluid()
                .getName();
            BigInteger target = new BigInteger(entry.getString("targetLitres"));
            BigInteger price = new BigInteger(entry.getString("euPerL"));
            if (price.signum() == 0 && fluid.tag != null) throw new IllegalStateException("Invalid auxiliary tag");
            if (targets.put(id, target) != null) throw new IllegalStateException("Duplicate frozen fluid");
            if (price.signum() > 0) {
                fuels.put(id, new ChemicalFuel(fluid, price, entry.getInteger("spectrum")));
                heat = heat.add(target.multiply(price));
                litres = litres.add(target);
            }
        }
        Map<String, BigInteger> expected = new LinkedHashMap<>();
        if (plan(recipe, fuels.keySet(), targets, expected) != null || !expected.equals(targets))
            throw new IllegalStateException("Frozen shares or auxiliary bill changed");
        Result result = CriticalChemicalBlends.evaluate(recipe, fuels);
        if (result == null) throw new IllegalStateException("Invalid frozen profile");
        return new Settlement(litres, heat, result.generatedEU(heat), (int) Math.floor(result.score * 100));
    }

    static final class Settlement {

        final BigInteger litres, heat, eu;
        final int efficiencyHundredths;

        Settlement(BigInteger litres, BigInteger heat, BigInteger eu, int efficiencyHundredths) {
            this.litres = litres;
            this.heat = heat;
            this.eu = eu;
            this.efficiencyHundredths = efficiencyHundredths;
        }
    }
}
