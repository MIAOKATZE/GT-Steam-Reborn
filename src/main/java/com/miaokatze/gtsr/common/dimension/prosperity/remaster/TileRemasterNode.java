// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;

/** Ownership is validated against the immutable prefab, never accepted from an interaction packet. */
public final class TileRemasterNode extends TileEntity {

    public String siteId = "", nodeId = "", role = "", display = "{}";
    public NBTTagCompound geometryOrigin = new NBTTagCompound();
    private boolean loaded;
    private BranchBeeSpawner bees;

    public boolean isBeeSpawner() {
        return bees != null;
    }

    void initializeBees(int delay) {
        role = "branchBees";
        bees = new BranchBeeSpawner(this, delay);
        markDirty();
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
    }

    public void initialize(String site, String node, String role) {
        this.siteId = site;
        this.nodeId = node;
        this.role = role;
        refresh();
    }

    public void refresh() {
        if (worldObj == null || worldObj.isRemote || siteId.isEmpty()) return;
        com.google.gson.JsonObject view = RemasterRuntime.view(this);
        String updated = view.toString();
        if (display.equals(updated)) return;
        display = updated;
        markDirty();
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
        worldObj.func_147451_t(xCoord, yCoord, zCoord);
    }

    @Override
    public void updateEntity() {
        if (bees != null) {
            if (worldObj != null && !worldObj.isRemote) bees.updateSpawner();
            return;
        }
        if (worldObj != null && !worldObj.isRemote && siteId.isEmpty() && geometryOrigin.hasKey("site"))
            RemasterRuntime.initializeNatural(this);
        if (worldObj != null && !worldObj.isRemote && !siteId.isEmpty()) {
            if (!loaded) {
                loaded = true;
                RemasterRuntime.initializeLoaded(this);
            }
            RemasterRuntime.tick(this);
            if (worldObj.getTotalWorldTime() % 20 == 0) refresh();
        }
    }

    @Override
    public void readFromNBT(NBTTagCompound n) {
        super.readFromNBT(n);
        siteId = n.getString("siteId");
        nodeId = n.getString("nodeId");
        role = n.getString("role");
        bees = "branchBees".equals(role) ? new BranchBeeSpawner(this, n.getShort("beeDelay")) : null;
        display = n.hasKey("display") ? n.getString("display") : "{}";
        geometryOrigin = n.getCompoundTag("gtsr.remasterGeometryOrigin");
    }

    @Override
    public void writeToNBT(NBTTagCompound n) {
        super.writeToNBT(n);
        n.setString("siteId", siteId);
        n.setString("nodeId", nodeId);
        n.setString("role", role);
        if (bees != null) n.setShort("beeDelay", (short) bees.spawnDelay);
        n.setString("display", display);
        n.setTag("gtsr.remasterGeometryOrigin", geometryOrigin);
    }

    @Override
    public net.minecraft.util.AxisAlignedBB getRenderBoundingBox() {
        return isBeeSpawner() || "spawner".equals(role)
            ? net.minecraft.util.AxisAlignedBB
                .getBoundingBox(xCoord - 1, yCoord - 1, zCoord - 1, xCoord + 2, yCoord + 2, zCoord + 2)
            : super.getRenderBoundingBox();
    }

    @Override
    public Packet getDescriptionPacket() {
        NBTTagCompound n = new NBTTagCompound();
        writeToNBT(n);
        return new S35PacketUpdateTileEntity(xCoord, yCoord, zCoord, 7, n);
    }

    @Override
    public void onDataPacket(NetworkManager manager, S35PacketUpdateTileEntity packet) {
        if (com.miaokatze.gtsr.common.dimension.prosperity.altar.SpacetimeAltarStorySync
            .restoreDescriptionType(this, packet)) return;
        readFromNBT(packet.func_148857_g());
        if (worldObj != null) {
            worldObj.func_147451_t(xCoord, yCoord, zCoord);
            worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
        }
    }
}
