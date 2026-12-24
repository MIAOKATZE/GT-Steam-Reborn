// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.blocks;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.util.ForgeDirection;

import com.miaokatze.gtsr.common.dimension.prosperity.portal.SpacetimeAttraction;
import com.miaokatze.gtsr.common.machine.MTESpacetimeCalibration;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Stable visuals, with attraction exclusively leased to a live calibration machine. */
public final class TileSpacetimeSingularity extends TileRunawaySingularity {

    private final SpacetimeAttraction attraction = new SpacetimeAttraction();
    private int ownerX, ownerY, ownerZ, ownerDimension, preheatTicks;
    private int lastSyncedPreheat = Integer.MIN_VALUE;
    private ForgeDirection front = ForgeDirection.NORTH;
    private boolean hasOwner, leased, active, visible, orphanChecked;
    private long heartbeat, lastSync = Long.MIN_VALUE;
    private Vec3 cachedCentre;
    private int cachedCentreX = Integer.MIN_VALUE, cachedCentreY = Integer.MIN_VALUE, cachedCentreZ = Integer.MIN_VALUE;

    /** Pure-Java zero-idle gating helpers (zero MC/GT {@code <clinit>} dependency). */
    public static final class FastPath {

        public static final long SYNC_INTERVAL_TICKS = 20L;
        public static final long ORPHAN_CHECK_INTERVAL_TICKS = 20L;

        private FastPath() {}

        public static boolean shouldSyncCalibration(boolean stateChanged, int preheatTicks, int lastSyncedPreheat,
            long heartbeat, long lastSync) {
            if (stateChanged || lastSync == Long.MIN_VALUE) return true;
            return preheatTicks != lastSyncedPreheat && heartbeat - lastSync >= SYNC_INTERVAL_TICKS;
        }

        public static boolean shouldCheckOrphanOwner(boolean hasOwner, boolean orphanChecked, long worldTime) {
            return hasOwner && (!orphanChecked || (worldTime % ORPHAN_CHECK_INTERVAL_TICKS) == 0L);
        }
    }

    public TileSpacetimeSingularity() {
        setParams(32, 0, 0, -1, ATTRIBUTE_NULL_PLUS, "light_blue", 16);
        setType(SingularityType.STABLE);
        setDestroyBlocks(false);
    }

    public void updateCalibration(IGregTechTileEntity owner, ForgeDirection direction, int ticks, boolean running) {
        if (worldObj == null || worldObj.isRemote
            || owner == null
            || owner.getWorld() != worldObj
            || direction == null
            || direction == ForgeDirection.UNKNOWN) return;
        if (hasOwner && !isManagedBy(owner)) return;
        boolean changed = !leased || ownerX != owner.getXCoord()
            || ownerY != owner.getYCoord()
            || ownerZ != owner.getZCoord()
            || front != direction
            || active != running;
        ownerX = owner.getXCoord();
        ownerY = owner.getYCoord();
        ownerZ = owner.getZCoord();
        ownerDimension = owner.getWorld().provider.dimensionId;
        hasOwner = true;
        orphanChecked = false;
        front = direction;
        preheatTicks = Math.max(0, Math.min(600, ticks));
        heartbeat = worldObj.getTotalWorldTime();
        leased = true;
        active = running;
        boolean nextVisible = running || preheatTicks > 0;
        changed |= visible != nextVisible;
        visible = nextVisible;
        if (!active) attraction.releaseAll();
        if (FastPath.shouldSyncCalibration(changed, preheatTicks, lastSyncedPreheat, heartbeat, lastSync)) sync();
    }

    /** Structure checks must recognize the persisted calibration owner before its first heartbeat. */
    @Override
    public boolean isManagedBy(IGregTechTileEntity owner) {
        return hasOwner && worldObj != null
            && owner != null
            && owner.getWorld() == worldObj
            && ownerX == owner.getXCoord()
            && ownerY == owner.getYCoord()
            && ownerZ == owner.getZCoord()
            && ownerDimension == worldObj.provider.dimensionId;
    }

    public ForgeDirection getFront() {
        return front;
    }

    @Override
    public ForgeDirection visualFacing() {
        return front;
    }

    @Override
    protected SingularityPreset defaultVisual() {
        return SingularityPreset.STABLE_LENS;
    }

    @Override
    public boolean usesLegacyVisual() {
        return !hasExplicitVisual();
    }

    @Override
    public int getAttributeId() {
        return ATTRIBUTE_NULL_PLUS;
    }

    @Override
    public void setType(SingularityType ignored) {
        super.setType(SingularityType.STABLE);
    }

    @Override
    public double getActiveFactor() {
        return visible ? (active ? 1.0 : Math.max(.1, preheatTicks / 600.0)) : 0;
    }

    @Override
    public void updateEntity() {
        // Deliberately do not enter the parent's expiry, absorption, damage or pull paths.
        if (worldObj == null) return;
        if (worldObj.isRemote) {
            refreshClientFx();
            return;
        }
        long now = worldObj.getTotalWorldTime();
        if (!leased) {
            // A persisted identity survives its lease. Retire orphan cores only after the owner chunk loads.
            if (FastPath.shouldCheckOrphanOwner(hasOwner, orphanChecked, now)
                && worldObj.blockExists(ownerX, ownerY, ownerZ)) {
                orphanChecked = true;
                TileEntity tile = worldObj.getTileEntity(ownerX, ownerY, ownerZ);
                boolean valid = tile instanceof IGregTechTileEntity && isManagedBy((IGregTechTileEntity) tile)
                    && ((IGregTechTileEntity) tile).getMetaTileEntity() instanceof MTESpacetimeCalibration
                    && ((MTESpacetimeCalibration) ((IGregTechTileEntity) tile).getMetaTileEntity())
                        .ownsSingularity(xCoord, yCoord, zCoord);
                if (!valid && worldObj.getTileEntity(xCoord, yCoord, zCoord) == this
                    && worldObj.getBlock(xCoord, yCoord, zCoord) == BlocksGTSR.spacetimeSingularity)
                    worldObj.setBlockToAir(xCoord, yCoord, zCoord);
            }
            return;
        }
        if (now - heartbeat > 40 || !worldObj.blockExists(ownerX, ownerY, ownerZ)) {
            shutdown();
            return;
        }
        TileEntity tile = worldObj.getTileEntity(ownerX, ownerY, ownerZ);
        if (!(tile instanceof IGregTechTileEntity)) {
            shutdown();
            return;
        }
        IGregTechTileEntity owner = (IGregTechTileEntity) tile;
        if (!isManagedBy(owner) || !(owner.getMetaTileEntity() instanceof MTESpacetimeCalibration)) {
            shutdown();
            return;
        }
        MTESpacetimeCalibration machine = (MTESpacetimeCalibration) owner.getMetaTileEntity();
        if (!machine.ownsSingularity(xCoord, yCoord, zCoord)) {
            shutdown();
            return;
        }
        if (!active || !machine.isPortalActive()) {
            attraction.releaseAll();
            return;
        }
        attraction.tick(machine, centreVec());
    }

    private Vec3 centreVec() {
        if (cachedCentre == null || cachedCentreX != xCoord || cachedCentreY != yCoord || cachedCentreZ != zCoord) {
            cachedCentreX = xCoord;
            cachedCentreY = yCoord;
            cachedCentreZ = zCoord;
            cachedCentre = Vec3.createVectorHelper(xCoord + .5, yCoord + .5, zCoord + .5);
        }
        return cachedCentre;
    }

    public void shutdown() {
        boolean changed = leased || visible || active;
        attraction.releaseAll();
        leased = active = visible = orphanChecked = false;
        preheatTicks = 0;
        if (changed && worldObj != null && !worldObj.isRemote) sync();
    }

    private void sync() {
        markDirty();
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
        lastSync = worldObj.getTotalWorldTime();
        lastSyncedPreheat = preheatTicks;
    }

    @Override
    public void invalidate() {
        shutdown();
        super.invalidate();
    }

    @Override
    public void onChunkUnload() {
        shutdown();
        super.onChunkUnload();
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setBoolean("calibrationHasOwner", hasOwner);
        tag.setInteger("calibrationOwnerX", ownerX);
        tag.setInteger("calibrationOwnerY", ownerY);
        tag.setInteger("calibrationOwnerZ", ownerZ);
        tag.setInteger("calibrationOwnerDimension", ownerDimension);
        tag.setInteger("calibrationFront", front.ordinal());
        tag.setInteger("calibrationPreheat", preheatTicks);
        tag.setBoolean("calibrationActive", active);
        tag.setBoolean("calibrationVisible", visible);
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        NBTTagCompound normalized = (NBTTagCompound) tag.copy();
        normalized.removeTag("gtsrSingularityOwner");
        NBTTagCompound parameters = normalized.getCompoundTag("gtsrSingularity");
        parameters.setDouble("range", 32);
        parameters.setDouble("speed", 0);
        parameters.setDouble("damage", 0);
        parameters.setInteger("duration", -1);
        parameters.setInteger("attribute", ATTRIBUTE_NULL_PLUS);
        parameters.setString("color", "light_blue");
        parameters.setDouble("fxRadius", 16);
        parameters.setBoolean("destroyBlocks", false);
        parameters.setString("type", SingularityType.STABLE.name());
        normalized.setTag("gtsrSingularity", parameters);
        super.readFromNBT(normalized);
        setType(SingularityType.STABLE);
        setDestroyBlocks(false);
        hasOwner = tag.getBoolean("calibrationHasOwner");
        ownerX = tag.getInteger("calibrationOwnerX");
        ownerY = tag.getInteger("calibrationOwnerY");
        ownerZ = tag.getInteger("calibrationOwnerZ");
        ownerDimension = tag.getInteger("calibrationOwnerDimension");
        front = ForgeDirection.getOrientation(tag.getInteger("calibrationFront"));
        if (front == ForgeDirection.UNKNOWN) front = ForgeDirection.NORTH;
        preheatTicks = Math.max(0, Math.min(600, tag.getInteger("calibrationPreheat")));
        boolean clientPacket = worldObj != null && worldObj.isRemote;
        active = clientPacket && tag.getBoolean("calibrationActive");
        visible = clientPacket && tag.getBoolean("calibrationVisible");
        // NBT restores visuals only. Server attraction requires a fresh machine heartbeat.
        leased = false;
        orphanChecked = false;
        lastSyncedPreheat = Integer.MIN_VALUE;
    }
}
