// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.nei;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import appeng.api.storage.data.IAEStack;
import appeng.container.implementations.ContainerPatternTerm;
import appeng.container.sync.deltas.AEStackInventoryDelta;
import appeng.container.sync.handlers.AEStackInventorySyncHandler;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Copies one loom material list into the processing pattern editor. */
@SideOnly(Side.CLIENT)
public final class CriticalPatternTransfer {

    private CriticalPatternTransfer() {}

    public static boolean supports(GuiContainer gui) {
        return gui != null && gui.inventorySlots instanceof ContainerPatternTerm;
    }

    public static boolean transfer(GuiContainer gui, ItemStack[] items, FluidStack[] fluids) {
        if (!supports(gui)) return false;
        ContainerPatternTerm terminal = (ContainerPatternTerm) gui.inventorySlots;
        List<IAEStack<?>> inputs = new ArrayList<>();
        for (ItemStack item : items) {
            if (item != null && item.stackSize > 0) inputs.add(AEItemStack.create(item));
        }
        for (FluidStack fluid : fluids) {
            if (fluid != null && fluid.amount > 0) inputs.add(AEFluidStack.create(fluid));
        }
        if (inputs.isEmpty() || inputs.size() > terminal.inputsSync.get()
            .getSizeInventory()) return false;

        gui.mc.displayGuiScreen(gui);
        // AE2 processes input changes before mode changes in a batch. Crafting mode drops fluids and caps items at one.
        if (terminal.isCraftingMode()) {
            terminal.craftingModeSync.set(false);
            terminal.getSyncManager()
                .flushSync();
        }
        replaceSlots(terminal.inputsSync, inputs);
        // Construction changes the world. The target controller is only a page label.
        replaceSlots(terminal.outputsSync, Collections.emptyList());
        terminal.getSyncManager()
            .flushSync();
        return true;
    }

    private static void replaceSlots(AEStackInventorySyncHandler slots, List<IAEStack<?>> stacks) {
        for (int i = 0; i < slots.get()
            .getSizeInventory(); i++) {
            IAEStack<?> stack = i < stacks.size() ? stacks.get(i) : null;
            if (stack != null || slots.get()
                .getAEStackInSlot(i) != null) {
                slots.applyAndQueueDelta(new AEStackInventoryDelta(i, stack));
            }
        }
    }
}
