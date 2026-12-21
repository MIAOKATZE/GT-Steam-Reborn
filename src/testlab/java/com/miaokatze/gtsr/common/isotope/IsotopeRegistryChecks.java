// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.isotope;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.machine.MTEFluidFuelReactor;
import com.miaokatze.gtsr.common.machine.MTEIsotopeSource;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.GregTechAPI;
import gtPlusPlus.core.item.materials.DustDecayable;

/** Tests inventory behavior and machine prototypes without placing anything in the world. */
public final class IsotopeRegistryChecks {

    private IsotopeRegistryChecks() {}

    public static void verify() {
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
        GTSteamReborn.LOG.info("[GTSR] 60-slot NBT and 10x native decay verified");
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
        verifyPersistence(
            (MTEFluidFuelReactor) reactor.newMetaEntity(null),
            (MTEIsotopeSource) source.newMetaEntity(null));
        com.miaokatze.gtsr.common.machine.IsotopeActivationChecks.verify(source);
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
}
