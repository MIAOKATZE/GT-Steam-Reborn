// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
package com.miaokatze.gtsr.common.dimension.prosperity.fluid;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidContainerRegistry;
import net.minecraftforge.fluids.FluidStack;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.util.GTUtility;

/** Fixed GT cells live alongside the NBT-backed IC2 universal cells used in existing saves. */
public final class ProsperityFluidContainers {

    private static MaterialCell cells;

    private ProsperityFluidContainers() {}

    /** GT's postload builds both canner recipes from each Forge pair, including 144 L molten cells. */
    public static void registerCells() {
        MaterialCell item = new MaterialCell();
        GameRegistry.registerItem(item, MaterialCell.REGISTRY_NAME);
        ProsperityNativeFluids.forEachFluid((fluid, state) -> {
            ItemStack full = item.bind(fluid, state);
            if (full == null) return;
            FluidStack contents = item.contents(full);
            if (!FluidContainerRegistry.registerFluidContainer(contents, full, ItemList.Cell_Empty.get(1)))
                throw new IllegalStateException("Conflicting GT cell for " + fluid.getName());
            filledCell(new FluidStack(fluid, 1000));
        });
        cells = item;
    }

    public static ItemStack standardCell(Fluid fluid, int count) {
        return cells == null ? null : cells.stack(fluid, count);
    }

    /** Existing quest counts represent buckets. Never silently trade a full bucket for one ingot of molten metal. */
    public static ItemStack preferredCell(FluidStack contents, int count) {
        if (contents != null && contents.amount == 1000 && count > 0 && ItemList.Cell_Empty.hasBeenSet()) {
            ItemStack full = FluidContainerRegistry.fillFluidContainer(contents, ItemList.Cell_Empty.get(1));
            FluidStack actual = full == null ? null : FluidContainerRegistry.getFluidForFilledItem(full);
            if (actual != null && actual.isFluidStackIdentical(contents))
                return GTUtility.copyAmountUnsafe(count, full);
        }
        return filledCell(contents, count);
    }

    public static ItemStack emptyCell(int count) {
        if (count <= 0) throw new IllegalArgumentException("Cell count must be positive");
        ItemStack cell = ItemList.Cell_Universal_Fluid.get(1);
        if (cell == null || cell.getItem() == null)
            throw new IllegalStateException("Native universal fluid cell is unavailable");
        return GTUtility.copyAmountUnsafe(count, cell);
    }

    public static ItemStack filledCell(FluidStack contents) {
        return filledCell(contents, 1);
    }

    /** Fill one container through GT's native API, then copy the requested stack count. */
    public static ItemStack filledCell(FluidStack contents, int count) {
        if (contents == null || contents.getFluid() == null || contents.amount != 1000)
            throw new IllegalArgumentException("A universal cell requires exactly 1000L");
        if (count <= 0) throw new IllegalArgumentException("Cell count must be positive");
        ItemStack filled = GTUtility.fillFluidContainer(contents.copy(), emptyCell(1), false, true);
        FluidStack actual = GTUtility.getFluidForFilledItem(filled, true);
        if (actual == null || actual.amount != 1000 || !actual.isFluidEqual(contents)) throw new IllegalStateException(
            "Native universal cell did not preserve fluid: " + contents.getFluid()
                .getName());
        ItemStack empty = GTUtility.getContainerForFilledItem(filled, true);
        if (empty == null || !ItemList.Cell_Universal_Fluid.isStackEqual(empty, false, true)
            || GTUtility.getFluidForFilledItem(empty, true) != null)
            throw new IllegalStateException("Native universal cell did not return its empty shell");
        return GTUtility.copyAmountUnsafe(count, filled);
    }
}
