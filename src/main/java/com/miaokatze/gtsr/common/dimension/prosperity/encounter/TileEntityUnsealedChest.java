// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtsr.common.gui.mui2.inventory.UnsealedChestModularContainer;

/** Independent 54-slot chest: MUI/vanilla viewers and the same persistent hopper inventory. */
public final class TileEntityUnsealedChest extends TileEntity implements IInventory {

    private ItemStack[] contents = new ItemStack[54];
    private int viewers, ticks;
    private final Set<UnsealedChestModularContainer> modularViewers = Collections
        .newSetFromMap(new IdentityHashMap<>());
    private int rewardTier;
    private boolean rewardGenerated;
    private String storyOrigin = "";
    private int storyEvent = -1;
    public float lidAngle, prevLidAngle;

    public int getRewardTier() {
        return rewardTier;
    }

    @Override
    public Packet getDescriptionPacket() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("rewardTier", rewardTier);
        return new S35PacketUpdateTileEntity(xCoord, yCoord, zCoord, 1, tag);
    }

    @Override
    public void onDataPacket(NetworkManager network, S35PacketUpdateTileEntity packet) {
        rewardTier = Math.max(
            0,
            Math.min(
                5,
                packet.func_148857_g()
                    .getInteger("rewardTier")));
    }

    public boolean canBeginReward() {
        if (rewardGenerated) return false;
        for (ItemStack stack : contents) if (stack != null) return false;
        return true;
    }

    /** Never refill a consumed reward or alter an existing player's inventory. */
    public boolean beginReward(int tier) {
        if (!canBeginReward()) return false;
        rewardTier = com.miaokatze.gtsr.common.dimension.prosperity.remaster.ChestTier.clamp(tier);
        rewardGenerated = true;
        markDirty();
        return true;
    }

    public void setStoryOrigin(String origin, int event) {
        storyOrigin = origin;
        storyEvent = event >= 8 && event <= 10 ? event : -1;
        markDirty();
    }

    public void recordStory(EntityPlayer player) {
        if (!worldObj.isRemote && isUseableByPlayer(player) && validStoryOrigin()) {
            com.miaokatze.gtsr.common.dimension.prosperity.lore.HistoryProgress.visit(player, 27 + storyEvent - 8);
            com.miaokatze.gtsr.common.dimension.prosperity.lore.HistoryProgress.event(player, storyEvent);
        }
    }

    private boolean validStoryOrigin() {
        if (!(worldObj instanceof net.minecraft.world.WorldServer)
            || !(worldObj.provider instanceof com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins)
            || storyEvent < 8
            || storyEvent > 10) return false;
        String[] parts = storyOrigin.split(":", -1);
        if (parts.length != 5 || !parts[0].equals("cache")
            || !parts[1].equals(new String[] { "mire", "archive", "rail" }[storyEvent - 8])) return false;
        try {
            if (Long.parseLong(parts[2]) != worldObj.getSeed()) return false;
            Integer.parseInt(parts[3]);
            Integer.parseInt(parts[4]);
        } catch (NumberFormatException invalid) {
            return false;
        }
        return com.miaokatze.gtsr.common.dimension.prosperity.echo.RuinsEncounterData.get(worldObj)
            .created(storyOrigin, "chest");
    }

    public int getSizeInventory() {
        return contents.length;
    }

    public ItemStack getStackInSlot(int slot) {
        return contents[slot];
    }

    public ItemStack decrStackSize(int slot, int count) {
        ItemStack stack = contents[slot];
        if (stack == null) return null;
        ItemStack out = stack.stackSize <= count ? stack : stack.splitStack(count);
        if (stack == out || stack.stackSize <= 0) contents[slot] = null;
        markDirty();
        return out;
    }

    public ItemStack getStackInSlotOnClosing(int slot) {
        ItemStack out = contents[slot];
        contents[slot] = null;
        markDirty();
        return out;
    }

    public void setInventorySlotContents(int slot, ItemStack stack) {
        contents[slot] = stack;
        if (stack != null)
            stack.stackSize = Math.min(stack.stackSize, Math.min(getInventoryStackLimit(), stack.getMaxStackSize()));
        markDirty();
    }

    public String getInventoryName() {
        return "container.gtsr.unsealedChest";
    }

    public boolean hasCustomInventoryName() {
        return false;
    }

    public int getInventoryStackLimit() {
        return 64;
    }

    public boolean isUseableByPlayer(EntityPlayer player) {
        return worldObj != null && player != null
            && player.worldObj == worldObj
            && player.isEntityAlive()
            && !(player instanceof FakePlayer)
            && !isInvalid()
            && worldObj.getTileEntity(xCoord, yCoord, zCoord) == this
            && player.getDistanceSq(xCoord + .5, yCoord + .5, zCoord + .5) <= 64;
    }

    public boolean isItemValidForSlot(int slot, ItemStack stack) {
        return true;
    }

    private void syncViewers() {
        if (!worldObj.isRemote) worldObj.addBlockEvent(xCoord, yCoord, zCoord, getBlockType(), 1, viewers);
    }

    public void openInventory() {}

    public void closeInventory() {}

    /** Main-thread identity tokens make repeated close hooks and 200t recount races harmless. */
    public void openModularInventory(UnsealedChestModularContainer container) {
        if (worldObj != null && !worldObj.isRemote && container.isViewing(this) && modularViewers.add(container))
            updateViewerCount();
    }

    public void closeModularInventory(UnsealedChestModularContainer container) {
        if (worldObj != null && !worldObj.isRemote && modularViewers.remove(container)) updateViewerCount();
    }

    private boolean updateViewerCount() {
        int count = modularViewers.size();
        if (viewers != count) {
            viewers = count;
            syncViewers();
            return true;
        }
        return false;
    }

    public int getViewerCount() {
        return viewers;
    }

    public boolean receiveClientEvent(int id, int value) {
        if (id == 1) {
            viewers = value;
            return true;
        }
        return super.receiveClientEvent(id, value);
    }

    public void updateEntity() {
        // Opening registers a lease. Keep the recount for stale leases and finish both lid frames before idling.
        if (viewers == 0 && lidAngle == 0 && prevLidAngle == 0 && modularViewers.isEmpty()) return;
        if (!worldObj.isRemote && ++ticks % 200 == 0) {
            modularViewers.clear();
            for (Object obj : worldObj.getEntitiesWithinAABB(
                EntityPlayer.class,
                AxisAlignedBB.getBoundingBox(xCoord - 8, yCoord - 8, zCoord - 8, xCoord + 9, yCoord + 9, zCoord + 9))) {
                EntityPlayer player = (EntityPlayer) obj;
                if (!player.isEntityAlive() || player.worldObj != worldObj || !isUseableByPlayer(player)) continue;
                if (player.openContainer instanceof UnsealedChestModularContainer container
                    && container.isViewing(this)) modularViewers.add(container);
            }
            if (!updateViewerCount()) syncViewers();
        }
        prevLidAngle = lidAngle;
        lidAngle = Math.max(0, Math.min(1, lidAngle + (viewers > 0 ? .1F : -.1F)));
        if (!worldObj.isRemote && ((prevLidAngle == 0 && lidAngle > 0) || (prevLidAngle >= .5F && lidAngle < .5F))) {
            worldObj.playSoundEffect(
                xCoord + .5,
                yCoord + .5,
                zCoord + .5,
                lidAngle > prevLidAngle ? "random.chestopen" : "random.chestclosed",
                .5F,
                .85F);
        }
    }

    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        contents = new ItemStack[54];
        rewardTier = tag.getInteger("rewardTier");
        rewardGenerated = tag.getBoolean("rewardGenerated");
        storyOrigin = tag.getString("storyOrigin");
        storyEvent = tag.hasKey("storyEvent") ? tag.getInteger("storyEvent") : -1;
        NBTTagList list = tag.getTagList("Items", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound item = list.getCompoundTagAt(i);
            int slot = item.getByte("Slot") & 255;
            if (slot < contents.length) contents[slot] = ItemStack.loadItemStackFromNBT(item);
        }
    }

    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        NBTTagList list = new NBTTagList();
        for (int slot = 0; slot < contents.length; slot++) if (contents[slot] != null) {
            NBTTagCompound item = new NBTTagCompound();
            item.setByte("Slot", (byte) slot);
            contents[slot].writeToNBT(item);
            list.appendTag(item);
        }
        tag.setTag("Items", list);
        tag.setInteger("rewardTier", rewardTier);
        tag.setBoolean("rewardGenerated", rewardGenerated);
        tag.setString("storyOrigin", storyOrigin);
        tag.setInteger("storyEvent", storyEvent);
    }
}
