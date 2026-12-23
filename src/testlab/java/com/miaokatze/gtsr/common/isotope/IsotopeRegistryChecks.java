// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.isotope;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.machine.MTEFluidFuelReactor;
import com.miaokatze.gtsr.common.machine.MTEIsotopeSource;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.GregTechAPI;
import gregtech.api.recipe.RecipeMaps;
import gtPlusPlus.core.item.materials.DustDecayable;

/** Tests the registered recipes and machine prototypes without placing anything in the world. */
public final class IsotopeRegistryChecks {

    private IsotopeRegistryChecks() {}

    private static void verifyAssembler(ItemStack output, int expected) {
        long count = RecipeMaps.assemblerRecipes.getAllRecipes()
            .stream()
            .filter(
                recipe -> java.util.Arrays.stream(recipe.mOutputs)
                    .anyMatch(output::isItemEqual))
            .count();
        if (count != expected) throw new IllegalStateException("Assembler registrations: " + output + " = " + count);
    }

    private static void verifyAssembly(ItemStack output, int voltage, int seconds, int fluidAmount) {
        verifyAssembler(output, 1);
        var r = RecipeMaps.assemblerRecipes.getAllRecipes()
            .stream()
            .filter(recipe -> output.isItemEqual(recipe.mOutputs[0]))
            .findFirst()
            .orElseThrow(IllegalStateException::new);
        ItemStack circuit = gregtech.api.util.GTUtility.getIntegratedCircuit(24);
        if (r.mHidden || r.mEUt != voltage
            || r.mDuration != 20 * seconds
            || r.mInputs.length > 9
            || r.mFluidInputs.length != 1
            || r.mFluidInputs[0].amount != fluidAmount
            || java.util.Arrays.stream(r.mInputs)
                .filter(circuit::isItemEqual)
                .count() != 1)
            throw new IllegalStateException("Incorrect assembly " + output);
        ItemStack[] bill = java.util.Arrays.stream(r.mInputs)
            .map(ItemStack::copy)
            .toArray(ItemStack[]::new);
        int slot = 0;
        while (!circuit.isItemEqual(bill[slot])) slot++;
        if (bill[slot].stackSize != 0) throw new IllegalStateException("Consumed circuit " + output);
        bill[slot].stackSize = 1;
        if (RecipeMaps.assemblerRecipes.findRecipeQuery()
            .items(bill)
            .fluids(r.mFluidInputs)
            .voltage(voltage)
            .caching(false)
            .find() != r
            || RecipeMaps.assemblerRecipes.findRecipeQuery()
                .items(bill)
                .fluids(r.mFluidInputs)
                .voltage(voltage / 4)
                .caching(false)
                .find() == r)
            throw new IllegalStateException("Assembly lookup or tier mismatch " + output);
        var insufficient = r.mFluidInputs[0].copy();
        insufficient.amount--;
        if (RecipeMaps.assemblerRecipes.findRecipeQuery()
            .items(bill)
            .fluids(insufficient)
            .voltage(voltage)
            .caching(false)
            .find() == r) throw new IllegalStateException("Assembly accepted insufficient fluid " + output);
        bill[slot] = gregtech.api.util.GTUtility.getIntegratedCircuit(23);
        bill[slot].stackSize = 1;
        if (RecipeMaps.assemblerRecipes.findRecipeQuery()
            .items(bill)
            .fluids(r.mFluidInputs)
            .voltage(voltage)
            .caching(false)
            .find() == r) throw new IllegalStateException("Assembly accepted incorrect selector " + output);
    }

    public static void verify() {
        verifyAssembly(GTSRItemList.SingularityNeutronSource.get(1), 480, 30, 576);
        verifyAssembly(GTSRItemList.SingularityProtonSource.get(1), 1920, 60, 1152);
        verifyAssembler(GTSRItemList.DecayWarehouse.get(1), 1);
        verifyAssembly(GTSRItemList.SingularityFluidFuelReactor.get(1), 1920, 120, 2304);
        verifyAssembler(IsotopeMaterials.item(SingularityLeadBox.KEY, 0, 1), 1);
        verifyAssembly(new ItemStack(ReactorCasings.block, 1, 0), 1920, 20, 2304);
        verifyAssembly(new ItemStack(ReactorCasings.block, 1, 1), 1920, 30, 1152);
        verifyAssembly(new ItemStack(ReactorCasings.block, 1, 2), 1920, 20, 2000);
        var entries = IsotopeMaterials.read("recipes", IsotopeRecipes.Entry[].class);
        long expectedActivation = java.util.Arrays.stream(entries)
            .filter(e -> "activation".equals(e.map))
            .count();
        long expectedProton = java.util.Arrays.stream(entries)
            .filter(e -> "proton".equals(e.map))
            .count();
        long expectedFluidDecay = java.util.Arrays.stream(entries)
            .filter(e -> "decay".equals(e.map) && e.inputs.length > 0 && e.inputs[0].fluid)
            .count();
        long expectedStellar = java.util.Arrays.stream(entries)
            .filter(e -> "stellar".equals(e.map))
            .count();
        if (IsotopeRecipes.ACTIVATION.getAllRecipes()
            .size() != expectedActivation
            || IsotopeRecipes.PROTON.getAllRecipes()
                .size() != expectedProton
            || IsotopeRecipes.FLUID_DECAY.getAllRecipes()
                .size() != expectedFluidDecay
            || IsotopeRecipes.stellar()
                .size() != expectedStellar)
            throw new IllegalStateException(
                "Missing isotope operations: activation=" + IsotopeRecipes.ACTIVATION.getAllRecipes()
                    .size()
                    + "/"
                    + expectedActivation
                    + " proton="
                    + IsotopeRecipes.PROTON.getAllRecipes()
                        .size()
                    + "/"
                    + expectedProton
                    + " fluidDecay="
                    + IsotopeRecipes.FLUID_DECAY.getAllRecipes()
                        .size()
                    + "/"
                    + expectedFluidDecay
                    + " stellar="
                    + IsotopeRecipes.stellar()
                        .size()
                    + "/"
                    + expectedStellar);
        SingularityLeadTile tile = new SingularityLeadTile();
        if (tile.getSizeInventory() != 60 || tile.getInventoryStackLimit() != 1)
            throw new IllegalStateException("Lead box capacity");
        for (int index : new int[] { 0, 14, 15, 29, 30, 44, 45, 59 }) {
            tile.setInventorySlotContents(index, IsotopeMaterials.item("msr_beryllium_10", 0, 1));
        }
        tile.advance();
        NBTTagCompound data = new NBTTagCompound();
        tile.writeToNBT(data);
        SingularityLeadTile restored = new SingularityLeadTile();
        restored.readFromNBT(data);
        ItemStack stack = restored.getStackInSlot(59);
        DustDecayable dust = (DustDecayable) stack.getItem();
        if (dust.getTicks(stack) != 10) throw new IllegalStateException("Missing tick data");
        for (int tick = 1; tick < dust.maxTicks / 10; tick++) restored.advance();
        for (int index : new int[] { 0, 14, 15, 29, 30, 44, 45, 59 }) {
            if (!IsotopeMaterials.item("msr_boron_10", 0, 1)
                .isItemEqual(restored.getStackInSlot(index)))
                throw new IllegalStateException("Lead box regression at " + index);
        }
        GTSteamReborn.LOG
            .info("[GTSR] isotope assembler (EV decay warehouse), 60-slot NBT and 10x native decay verified");
        var source = (MTEIsotopeSource) GregTechAPI.METATILEENTITIES[MetaTileEntityID.SINGULARITY_NEUTRON_SOURCE.ID];
        var reactor = (MTEFluidFuelReactor) GregTechAPI.METATILEENTITIES[MetaTileEntityID.SINGULARITY_FLUID_REACTOR.ID];
        var proton = (MTEIsotopeSource) GregTechAPI.METATILEENTITIES[MetaTileEntityID.SINGULARITY_PROTON_SOURCE.ID];
        var warehouse = (com.miaokatze.gtsr.common.machine.MTEDecayWarehouse) GregTechAPI.METATILEENTITIES[MetaTileEntityID.DECAY_WAREHOUSE.ID];
        if (!proton.isProton() || source.isProton()
            || proton.getRecipeMap() != IsotopeRecipes.PROTON
            || proton.getStructureDefinition()
                .getStructureFor("gtsr.isotope.proton").length == 0
            || warehouse.getStructureDefinition()
                .getStructureFor("gtsr.isotope.warehouse").length == 0
            || source.getStructureDefinition()
                .getStructureFor("gtsr.isotope.source").length == 0
            || reactor.getStructureDefinition()
                .getStructureFor("gtsr.isotope.reactor").length == 0
            || reactor.visualDefinition().groups.size() != 8)
            throw new IllegalStateException("Invalid isotope multiblock");
        IsotopeReactionChecks.verify();
        verifyCycles();
        verifyPersistence(
            (MTEFluidFuelReactor) reactor.newMetaEntity(null),
            (MTEIsotopeSource) source.newMetaEntity(null));
        if (com.miaokatze.gtsr.api.recipe.CriticalRecipeMaps.stellarIrradiation.getAllRecipes()
            .size()
            < IsotopeRecipes.stellar()
                .size())
            throw new IllegalStateException("Stellar irradiation view is missing runtime recipes");
        int expectedItemChance = 0, expectedFluidChance = 0;
        for (var e : entries) {
            if ("activation".equals(e.map)) {
                for (var out : e.outputs) {
                    if (out.chance < 10000) {
                        if (out.fluid) expectedFluidChance++;
                        else expectedItemChance++;
                    }
                }
            }
        }
        com.miaokatze.gtsr.common.machine.IsotopeActivationChecks
            .verify(source, (int) expectedActivation, (int) expectedProton, expectedItemChance, expectedFluidChance);
    }

    private static void verifyPersistence(MTEFluidFuelReactor reactor, MTEIsotopeSource source) {
        reactor.setBaseMetaTileEntity(GregTechAPI.constructBaseMetaTileEntity());
        source.setBaseMetaTileEntity(GregTechAPI.constructBaseMetaTileEntity());
        reactor.getBaseMetaTileEntity()
            .setMetaTileID((short) MetaTileEntityID.SINGULARITY_FLUID_REACTOR.ID);
        source.getBaseMetaTileEntity()
            .setMetaTileID((short) MetaTileEntityID.SINGULARITY_NEUTRON_SOURCE.ID);
        // Legacy mode 4 migrates to 4.5 MJ/K and 10 MPa with one tick left.
        NBTTagCompound before = new NBTTagCompound();
        before.setString("fuelCycle", "gtsr:ev-salt/tib-critical-boost-run");
        before.setInteger("fuelElapsed", 1599);
        before.setInteger("steamType", 4);
        before.setInteger("coolingType", 3);
        before.setInteger("reactorSelection", 2);
        before.setLong("paid3", 12345678);
        before.setLong("paid4", 123);
        reactor.loadNBTData(before);
        NBTTagCompound saved = new NBTTagCompound();
        reactor.saveNBTData(saved);
        if (saved.getBoolean("uncertainDebit") || saved.getInteger("fuelElapsed") != 1259
            || !saved.getString("fuelCycle")
                .equals(before.getString("fuelCycle"))
            || saved.getInteger("thermalSetting") != 350850
            || saved.getInteger("steamType") != 4
            || saved.getInteger("coolingType") != 3
            || saved.getLong("paid3") != 12345678
            || saved.getLong("paid4") != 123) throw new IllegalStateException("In-flight reactor payment lost");
        before.setInteger("coolingType", -1);
        reactor.loadNBTData(before);
        reactor.saveNBTData(saved);
        if (!saved.getBoolean("uncertainDebit")) throw new IllegalStateException("Invalid batch resumed");
        NBTTagCompound state = new NBTTagCompound();
        state.setInteger("sourceMeV", 260);
        state.setInteger("batchMeV", 620);
        state.setLong("sourceExpiry", 5000000000L);
        state.setBoolean("sourceCritical", true);
        source.loadNBTData(state);
        NBTTagCompound after = new NBTTagCompound();
        source.saveNBTData(after);
        if (after.getInteger("sourceMeV") != 260 || after.getInteger("batchMeV") != 620
            || after.getLong("sourceExpiry") != 5000000000L
            || !after.getBoolean("sourceCritical"))
            throw new IllegalStateException("Source lifetime or selected branch lost");
        GTSteamReborn.LOG.info("[GTSR] isotope batch payment and source expiry NBT verified");
    }

    private static void verifyCycles() {
        String[] families = { "", "u-", "pu-", "naq-", "enq-", "tib-" };
        long[] heat = { 8400000, 9000000, 36000000, 225000000, 900000000, 3600000000L };
        long[] cold = { 100, 200, 800, 3200, 12800, 51200 };
        int[] duration = { 6000, 4000, 3000, 2400, 2000, 1600 };
        int[] cost = { 1, 3, 5, 1000, 3000, 5000 };
        int cases = 0;
        for (int f = 0; f < families.length; f++) {
            for (int branch = 0; branch < 4; branch++) {
                boolean critical = branch >= 2, boost = branch % 2 == 1;
                String id = "gtsr:ev-salt/" + families[f]
                    + (critical ? "critical-" : "")
                    + (boost ? "boost-" : "")
                    + "run";
                var cycle = ReactorRecipes.CYCLES.get(id);
                int ticks = duration[f];
                if (cycle == null || cycle.recipe.mDuration != ticks || cycle.boosted != boost)
                    throw new IllegalStateException("Invalid cycle " + id);
                int multiplier = (critical ? 2 : 1) * (boost ? 5 : 1);
                if (cycle.recipe.mSpecialValue != multiplier
                    || cycle.recipe.getMetadataOrDefault(ReactorRecipes.BASE_STEAM, 0L) != heat[f] * multiplier)
                    throw new IllegalStateException("NEI steam " + id);
                for (int m = 0; m < 6; m++) {
                    for (int i = 0; i < 5; i++) {
                        var setting = ThermalCycle.Setting.legacy(m);
                        var profile = cycle.profile(i);
                        long steam = heat[f] * (critical ? 2 : 1)
                            * (boost ? 5 : 1)
                            * (4 + i)
                            * (1000L + 350 * (m % 3) + 500 * (m / 3))
                            / (4000L * cost[m]);
                        long flow = cold[f] * (critical ? 2 : 1) * (boost ? 6 : 1) * (5 - i) / 100;
                        if (setting.mode() != m || setting.steamAt(profile, 100) != steam
                            || profile.flow() != flow
                            || setting.steamAt(profile, 99.99) >= steam
                            || setting.steamAt(profile, 0) != 0)
                            throw new IllegalStateException("Cycle accounting " + id + " mode=" + m + " coolant=" + i);
                        cases++;
                    }
                }
            }
        }
        GTSteamReborn.LOG.info("[GTSR] isotope cycles verified: {}", cases);
    }
}
