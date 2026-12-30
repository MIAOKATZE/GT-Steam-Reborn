// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidHandler;

import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;

@IMetaTileEntity.SkipGenerateDescription
public class MTESteamOutputHatchGeneric extends MTEHatchOutput {

    private static final int CAPACITY = 16_000;
    private static final int OUTPUT_PER_TICK = 800;
    private static final int OUTPUT_PER_SECOND = 16_000;
    private final MTESteamOutputHatch.OutputPushGate mPushGate = new MTESteamOutputHatch.OutputPushGate();

    public MTESteamOutputHatchGeneric(int aID, String aName, String aNameRegional) {
        this(aID, aName, aNameRegional, 1);
    }

    public MTESteamOutputHatchGeneric(int aID, String aName, String aNameRegional, int aTier) {
        this(
            aID,
            aName,
            aNameRegional,
            aTier,
            new String[] { "Output Hatch for Multiblocks", "Capacity: " + CAPACITY + "L",
                "Output: " + OUTPUT_PER_SECOND + "L/s", "Fluid Type: Any Fluid", "For Steam Multiblock Machines" },
            4);
    }

    public MTESteamOutputHatchGeneric(int aID, String aName, String aNameRegional, int aTier, String[] aDescription,
        int inventorySize) {
        super(aID, aName, aNameRegional, aTier, aDescription, inventorySize);
    }

    public MTESteamOutputHatchGeneric(String aName, int aTier, String[] aDescription, ITexture[][][] aTextures) {
        super(aName, aTier, aDescription, aTextures);
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTESteamOutputHatchGeneric(mName, mTier, mDescriptionArray, mTextures);
    }

    @Override
    public boolean onRightclick(IGregTechTileEntity aBaseMetaTileEntity, EntityPlayer aPlayer, ForgeDirection side,
        float aX, float aY, float aZ) {
        return super.onRightclick(aBaseMetaTileEntity, aPlayer, side, aX, aY, aZ);
    }

    @Override
    public int getCapacity() {
        return CAPACITY;
    }

    protected int getOutputPerTick() {
        return OUTPUT_PER_TICK;
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        // GT205's output-hatch tick owns an unbounded push and an inventory notification;
        // its ancestors have no tick work. Replace only the push, notifying with the real tank
        // visible (temporarily hiding mFluid around super would mislead native watchers).
        if (!aBaseMetaTileEntity.isServerSide()) return;
        try {
            if (!aBaseMetaTileEntity.isAllowedToWork()) return;
            int stored = mFluid == null ? 0 : mFluid.amount;
            ForgeDirection outputDirection = aBaseMetaTileEntity.getFrontFacing();
            if (!mPushGate.shouldAttempt(stored, outputDirection.ordinal())) return;
            IFluidHandler tank = aBaseMetaTileEntity.getITankContainerAtSide(outputDirection);
            if (tank == null) {
                mPushGate.recordIdle();
                return;
            }
            FluidStack outgoing = drain(getOutputPerTick(), false);
            if (outgoing == null || outgoing.amount <= 0) {
                mPushGate.recordFlow(0);
                return;
            }
            int offered = outgoing.amount;
            int accepted = tank.fill(outputDirection.getOpposite(), outgoing, true);
            if (accepted > 0) {
                drain(Math.min(offered, accepted), true);
                mPushGate.recordFlow(mFluid == null ? 0 : mFluid.amount);
            } else {
                mPushGate.recordIdle();
            }
        } finally {
            detectInventoryChange();
        }
    }

    @Override
    public String[] getDescription() {
        return new String[0];
    }
}
