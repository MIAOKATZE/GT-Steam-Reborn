// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machinevisual;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.common.render.IMTERenderer;

/** Opt-in seam; the common interface never resolves a client renderer or GL class. */
public interface MachineVisualHost extends IMetaTileEntity, IMTERenderer {

    MachineVisualState visualState();

    MachineVisualDefinition visualDefinition();

    default MachineVisualDefinition renderDefinition() {
        MachineVisualDefinition nativeShape = visualDefinition();
        return com.miaokatze.gtsr.common.api.enums.ControllerRevision.isNew(getMetaName()) ? nativeShape.reviewed()
            : nativeShape;
    }

    default boolean hasReviewedRotor() {
        return false;
    }

    default boolean rotorRenderingEnabled() {
        return true;
    }

    ExtendedFacing getExtendedFacing();

    default ExtendedFacing visualFacing() {
        return getExtendedFacing();
    }

    /** Retain an already published mesh through a short queue transition while showing its static pose. */
    default int motionIdleGraceTicks() {
        return 0;
    }

    @Override
    default void renderTESR(double x, double y, double z, float partialTick) {
        GTSteamReborn.proxy.renderMachineVisual(this, x, y, z, partialTick);
    }

    @Override
    default AxisAlignedBB getRenderBoundingBox(int x, int y, int z) {
        return renderDefinition().bounds(visualFacing(), x, y, z);
    }

    @Override
    default double getMaxRenderDistanceSquared() {
        return renderDefinition().maxRenderDistanceSquared;
    }

    default boolean withinVisualRange(EntityPlayer player) {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        return renderDefinition().near(
            visualFacing(),
            player.posX - tile.getXCoord(),
            player.posY - tile.getYCoord(),
            player.posZ - tile.getZCoord());
    }
}
