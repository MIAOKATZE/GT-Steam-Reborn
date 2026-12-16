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

    public static void verify() {
        ItemStack box = IsotopeMaterials.item(SingularityLeadBox.KEY, 0, 1);
        for (ItemStack output : new ItemStack[] { box, GTSRItemList.SingularityNeutronSource.get(1),
            GTSRItemList.SingularityFluidFuelReactor.get(1), new ItemStack(ReactorCasings.block, 1, 0),
            new ItemStack(ReactorCasings.block, 1, 1), new ItemStack(ReactorCasings.block, 1, 2) }) {
            long count = RecipeMaps.assemblerRecipes.getAllRecipes()
                .stream()
                .filter(recipe -> recipe.mOutputs.length > 0 && output.isItemEqual(recipe.mOutputs[0]))
                .count();
            if (count != 1) throw new IllegalStateException("Assembler registrations: " + output + " = " + count);
        }
        if (IsotopeRecipes.ACTIVATION.getAllRecipes()
            .size() != 147
            || IsotopeRecipes.stellar()
                .size() != 37)
            throw new IllegalStateException("Missing isotope operations");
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
        GTSteamReborn.LOG.info("[GTSR] isotope assembler, 60-slot NBT and 10x native decay verified");
        var source = (MTEIsotopeSource) GregTechAPI.METATILEENTITIES[MetaTileEntityID.SINGULARITY_NEUTRON_SOURCE.ID];
        var reactor = (MTEFluidFuelReactor) GregTechAPI.METATILEENTITIES[MetaTileEntityID.SINGULARITY_FLUID_REACTOR.ID];
        if (source.getStructureDefinition()
            .getStructureFor("gtsr.isotope.source").length == 0
            || reactor.getStructureDefinition()
                .getStructureFor("gtsr.isotope.reactor").length == 0
            || reactor.visualDefinition().groups.size() != 8)
            throw new IllegalStateException("Invalid isotope multiblock");
        verifyCycles();
        verifyPersistence(
            (MTEFluidFuelReactor) reactor.newMetaEntity(null),
            (MTEIsotopeSource) source.newMetaEntity(null));
        if (com.miaokatze.gtsr.api.recipe.CriticalRecipeMaps.stellarIrradiation.getAllRecipes()
            .size() != 39) throw new IllegalStateException("Stellar irradiation view does not match runtime");
        com.miaokatze.gtsr.common.machine.IsotopeActivationChecks.verify(source);
    }

    private static void verifyPersistence(MTEFluidFuelReactor reactor, MTEIsotopeSource source) {
        reactor.setBaseMetaTileEntity(GregTechAPI.constructBaseMetaTileEntity());
        source.setBaseMetaTileEntity(GregTechAPI.constructBaseMetaTileEntity());
        reactor.getBaseMetaTileEntity()
            .setMetaTileID((short) MetaTileEntityID.SINGULARITY_FLUID_REACTOR.ID);
        source.getBaseMetaTileEntity()
            .setMetaTileID((short) MetaTileEntityID.SINGULARITY_NEUTRON_SOURCE.ID);
        // A mode change targets the next batch only. Keep both the in-flight control state and debit receipts.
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
        if (saved.getBoolean("uncertainDebit") || saved.getInteger("fuelElapsed") != 1599
            || !saved.getString("fuelCycle")
                .equals(before.getString("fuelCycle"))
            || saved.getInteger("reactorSelection") != 2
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
                for (int m = 0; m < 6; m++) {
                    for (int i = 0; i < 5; i++) {
                        long steam = heat[f] * (critical ? 2 : 1) * (boost ? 5 : 1) * (4 + i) / (4 * cost[m]);
                        long water = (steam * ticks * (m >= 3 ? 1000 : 1) + 159) / 160;
                        long coolant = cold[f] * (critical ? 2 : 1)
                            * (boost ? 6 : 1)
                            * (m >= 3 ? 2 : 1)
                            * (5 - i)
                            * ticks
                            / 100;
                        long charged = 0, distilled = 0;
                        for (int t = 0; t < ticks; t++) {
                            charged += cycle.portion(cycle.cooling(m, i), t);
                            distilled += cycle.portion(cycle.water(m, i), t);
                        }
                        if (cycle.rate(m, i) != steam || charged != coolant || distilled != water)
                            throw new IllegalStateException("Cycle accounting " + id + " mode=" + m + " coolant=" + i);
                        cases++;
                    }
                }
            }
        }
        GTSteamReborn.LOG.info("[GTSR] isotope cycles verified: {}", cases);
    }
}
