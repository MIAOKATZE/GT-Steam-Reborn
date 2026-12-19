// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import net.minecraft.init.Items;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.isotope.IsotopeMaterials;
import com.miaokatze.gtsr.common.machine.MTEDecayWarehouse;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.enums.ItemList;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;

/** Mixed decay under world ticks. The caller owns the fixture journal and reset. */
final class TestLabDecayWarehouse {

    private TestLabStructure structure;
    private IGregTechTileEntity tile, energy;
    private MTEDecayWarehouse warehouse;
    private IInventory input, output;
    private MTEHatchOutput hatch;
    private int started = -1;

    void start(WorldServer world, int x, int y, int z) throws Exception {
        tile = TestLabFixtures.machine(world, x, y, z, MetaTileEntityID.DECAY_WAREHOUSE.ID);
        warehouse = (MTEDecayWarehouse) tile.getMetaTileEntity();
        structure = new TestLabStructure(world, warehouse, new ItemStack(Items.stick));
    }

    private IGregTechTileEntity install(int id) throws Exception {
        var port = structure.install(id);
        if (port == null) throw new IllegalStateException("No decay port for " + id);
        port.enableWorking();
        return port;
    }

    private IGregTechTileEntity port(ItemList item) throws Exception {
        return install(
            item.get(1)
                .getItemDamage());
    }

    boolean tick(int elapsed) throws Exception {
        if (started < 0) {
            if (!structure.buildTick()) return false;
            energy = install(MetaTileEntityIDs.EV4AEnergyHatch.ID);
            input = (IInventory) port(ItemList.Hatch_Input_Bus_EV);
            output = (IInventory) port(ItemList.Hatch_Output_Bus_EV);
            var nitrogen = (MTEHatchInput) port(ItemList.Hatch_Input_EV).getMetaTileEntity();
            var oxygen = (MTEHatchInput) port(ItemList.Hatch_Input_EV).getMetaTileEntity();
            hatch = (MTEHatchOutput) port(ItemList.Hatch_Output_EV).getMetaTileEntity();
            if (!TestLabStructure.checkStructure(warehouse, tile))
                throw new IllegalStateException(structure.describe() + " " + structure.diagnoseFailure());
            input.setInventorySlotContents(0, GTSRItemList.CriticalSteamEntangledSingularity.get(1));
            input.setInventorySlotContents(1, IsotopeMaterials.item("nuclide_mo103", 0, 8));
            if (nitrogen.fill(IsotopeMaterials.fluid("nuclide_n13", 1999), true) != 1999
                || oxygen.fill(IsotopeMaterials.fluid("nuclide_o15", 4500), true) != 4500)
                throw new IllegalStateException("Warehouse rejected isotope fluids");
            tile.enableWorking();
            started = elapsed;
        }
        ((BaseMetaTileEntity) energy).setStoredEU(energy.getEUCapacity());
        if (elapsed - started > 600)
            throw new IllegalStateException("Decay stalled: " + warehouse.status() + " " + warehouse.rows());
        if (warehouse.remainingTicks() == 0 || warehouse.remainingTicks() > MTEDecayWarehouse.CHARGE_TICKS - 60)
            return false;
        if (!warehouse.critical() || input.getStackInSlot(0) != null
            || warehouse.rows()
                .size() != 3)
            throw new IllegalStateException("Expected one shared critical charge and three rows");
        var product = IsotopeMaterials.fluid("msr_nitrogen_15", 1);
        if (!product.isFluidEqual(hatch.getFluid()) || hatch.getFluidAmount() != 4000)
            throw new IllegalStateException("O-15 product amount " + hatch.getFluidAmount());
        if (count("msr_carbon_13") != 1) throw new IllegalStateException("N-13 product amount");
        long pending = 0;
        for (var row : warehouse.rows()) {
            if (row.item() != null) {
                pending += row.stock() + row.output();
                if (row.progress() <= 0) throw new IllegalStateException("No fractional credit");
            } else if (row.fluid()
                .isFluidEqual(IsotopeMaterials.fluid("nuclide_n13", 1))) {
                    if (row.stock() != 999) throw new IllegalStateException("N-13 remainder " + row.stock());
                } else if (row.stock() != 500) throw new IllegalStateException("O-15 remainder " + row.stock());
        }
        if (count("nuclide_tc103") <= 0 || pending + count("nuclide_tc103") != 8)
            throw new IllegalStateException("Mo-103 inventory imbalance");
        NBTTagCompound save = new NBTTagCompound();
        warehouse.saveNBTData(save);
        // GT restores facing through the base tile, so load into a second placed controller.
        var host = TestLabFixtures.machine(
            (WorldServer) tile.getWorld(),
            tile.getXCoord(),
            tile.getYCoord() + 8,
            tile.getZCoord(),
            MetaTileEntityID.DECAY_WAREHOUSE.ID);
        host.disableWorking();
        MTEDecayWarehouse copy = (MTEDecayWarehouse) host.getMetaTileEntity();
        copy.loadNBTData(save);
        NBTTagCompound item = new NBTTagCompound();
        copy.setItemNBT(item);
        if (!save.getTag("decayInventory")
            .equals(item.getTag("decayInventory")) || copy.remainingTicks() != warehouse.remainingTicks()
            || !copy.critical()) throw new IllegalStateException("Decay contents lost on reload");
        GTSteamReborn.LOG.info("[GTSR] Warehouse item, gas, carry, charge and item NBT verified");
        return true;
    }

    private int count(String key) {
        var expected = IsotopeMaterials.item(key, 0, 1);
        int result = 0;
        for (int i = 0; i < output.getSizeInventory(); i++) {
            var stack = output.getStackInSlot(i);
            if (stack != null && stack.isItemEqual(expected)) result += stack.stackSize;
        }
        return result;
    }

    void stop() {
        if (tile != null) tile.disableWorking();
        if (energy != null) energy.disableWorking();
    }
}
