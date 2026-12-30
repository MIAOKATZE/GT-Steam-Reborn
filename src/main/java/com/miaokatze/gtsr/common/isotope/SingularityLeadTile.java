// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.isotope;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.factory.GuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.utils.item.InvWrapper;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.SyncHandlers;
import com.cleanroommc.modularui.widgets.SlotGroupWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.SlotGroup;

import gtPlusPlus.core.inventories.InventoryDecayablesChest;
import gtPlusPlus.core.item.materials.DustDecayable;
import gtPlusPlus.core.tileentities.general.TileEntityDecayablesChest;

public final class SingularityLeadTile extends TileEntityDecayablesChest {

    private static final String TITLE = "tile.gtsr.singularity_lead_box.name";
    private final InventoryDecayablesChest[] banks = { super.getInventory(), new InventoryDecayablesChest(),
        new InventoryDecayablesChest(), new InventoryDecayablesChest() };
    private final CombinedInventory slots = new CombinedInventory();
    private long active;

    private final class CombinedInventory extends InventoryDecayablesChest {

        @Override
        public int getSizeInventory() {
            return banks.length * INV_SIZE;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return banks[slot / INV_SIZE].getStackInSlot(slot % INV_SIZE);
        }

        @Override
        public ItemStack[] getInventory() {
            ItemStack[] all = new ItemStack[getSizeInventory()];
            for (int i = 0; i < all.length; i++) all[i] = getStackInSlot(i);
            return all;
        }

        @Override
        public void setInventorySlotContents(int slot, ItemStack stack) {
            banks[slot / INV_SIZE].setInventorySlotContents(slot % INV_SIZE, stack);
            track(slot, stack);
            markDirty();
        }

        @Override
        public void markDirty() {
            SingularityLeadTile.this.markDirty();
        }

        @Override
        public boolean isItemValidForSlot(int slot, ItemStack stack) {
            return stack != null && stack.getItem() instanceof DustDecayable;
        }
    }

    private void track(int slot, ItemStack stack) {
        long mask = 1L << slot;
        if (slots.isItemValidForSlot(slot, stack)) active |= mask;
        else active &= ~mask;
    }

    @Override
    public InventoryDecayablesChest getInventory() {
        return slots;
    }

    @Override
    public boolean canExtractItem(int slot, ItemStack stack, int side) {
        return stack != null;
    }

    @Override
    public boolean isUseableByPlayer(EntityPlayer player) {
        return worldObj != null && worldObj.getTileEntity(xCoord, yCoord, zCoord) == this
            && player.getDistanceSq(xCoord + .5, yCoord + .5, zCoord + .5) <= 64;
    }

    @Override
    public void updateEntity() {
        if (worldObj.isRemote) {
            if (numPlayersUsing > 0 || lidAngle > 0 || prevLidAngle > 0) updateEntityChest();
            return;
        }
        if (active == 0) return;
        advance();
        if ((worldObj.getTotalWorldTime() & 15) == 0) markDirty();
    }

    void advance() {
        for (long mask = active; mask != 0; mask &= mask - 1) {
            int slot = Long.numberOfTrailingZeros(mask);
            ItemStack stack = getStackInSlot(slot);
            if (stack == null || !(stack.getItem() instanceof DustDecayable)) {
                track(slot, stack);
                continue;
            }
            DustDecayable dust = (DustDecayable) stack.getItem();
            // GT++ initializes TickableItem only on an untagged stack. Preserve unrelated tags.
            if (stack.hasTagCompound() && !stack.getTagCompound()
                .hasKey("TickableItem")) {
                ItemStack seed = new ItemStack(dust);
                dust.isTicking(seed);
                stack.getTagCompound()
                    .setTag(
                        "TickableItem",
                        seed.getTagCompound()
                            .getCompoundTag("TickableItem"));
            }
            for (int i = 0; i < 10 && dust.isTicking(stack); i++) {
                if (!dust.tickItemTag(stack)) break;
            }
            if (dust.getTicks(stack) >= dust.maxTicks) {
                setInventorySlotContents(
                    slot,
                    dust.getDecayResult()
                        .copy());
            }
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        for (int i = 1; i < banks.length; i++) {
            NBTTagCompound extra = new NBTTagCompound();
            banks[i].writeToNBT(extra);
            tag.setTag("Bank" + i, extra);
        }
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        for (int i = 1; i < banks.length; i++) banks[i].readFromNBT(tag.getCompoundTag("Bank" + i));
        for (int i = 0; i < getSizeInventory(); i++) track(i, getStackInSlot(i));
    }

    @Override
    public S35PacketUpdateTileEntity getDescriptionPacket() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("facing", getFacing());
        return new S35PacketUpdateTileEntity(xCoord, yCoord, zCoord, 1, tag);
    }

    @Override
    public void onDataPacket(NetworkManager manager, S35PacketUpdateTileEntity packet) {
        setFacing(
            packet.func_148857_g()
                .getInteger("facing"));
    }

    @Override
    public ModularPanel buildUI(GuiData data, PanelSyncManager sync, UISettings settings) {
        SlotGroup group = new SlotGroup("singularityDecay", 10);
        sync.registerSlotGroup(group);
        sync.addOpenListener(player -> openInventory());
        sync.addCloseListener(player -> closeInventory());
        InvWrapper inventory = new InvWrapper(this);
        ModularPanel panel = ModularPanel.defaultPanel("gtsrSingularityDecay", 196, 222);
        panel.bindPlayerInventory();
        panel.child(
            new TextWidget<>(IKey.lang(TITLE)).left(8)
                .top(6));
        panel.child(
            SlotGroupWidget.builder()
                .matrix("IIIIIIIIII", "IIIIIIIIII", "IIIIIIIIII", "IIIIIIIIII", "IIIIIIIIII", "IIIIIIIIII")
                .key(
                    'I',
                    index -> new ItemSlot().slot(
                        SyncHandlers.itemSlot(inventory, index)
                            .slotGroup(group)))
                .build()
                .horizontalCenter()
                .top(20));
        return panel;
    }
}
