// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.base;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidHandler;

import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.common.util.HatchTextureDefaults;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.util.GTModHandler;
import gregtech.common.blocks.BlockCasings1;

@IMetaTileEntity.SkipGenerateDescription
public class MTESteamOutputHatch extends MTEHatchOutput {

    private static final int CAPACITY = 128_000;
    private static final int OUTPUT_PER_TICK = 6_400;
    private static final int OUTPUT_PER_SECOND = 128_000;
    private static final int DEFAULT_TEXTURE_INDEX = ((BlockCasings1) GregTechAPI.sBlockCasings1).getTextureIndex(10);
    private final OutputPushGate mPushGate = new OutputPushGate();

    /**
     * Pure-Java short-circuit and adaptive idle-backoff gate for rate-limited fluid output hatches.
     * Empty tanks short-circuit immediately (zero neighbor lookup) and reset backoff so new fluid
     * pushes on the very first tick. Active flow pushes every tick (1t); missing/full neighbors back
     * off 5 -> 10 -> 20t and wake immediately on any fluid-amount or facing transition.
     */
    public static final class OutputPushGate {

        public static final int ACTIVE_INTERVAL = 1;
        public static final int INITIAL_IDLE_INTERVAL = 5;
        public static final int MAX_IDLE_INTERVAL = 20;

        private int interval = ACTIVE_INTERVAL;
        private int cooldown = 0;
        private int lastAmount = 0;
        private int lastFacingOrdinal = -1;

        public boolean shouldAttempt(int fluidAmount, int facingOrdinal) {
            if (fluidAmount <= 0) {
                interval = ACTIVE_INTERVAL;
                cooldown = 0;
                lastAmount = 0;
                lastFacingOrdinal = facingOrdinal;
                return false;
            }
            if (fluidAmount != lastAmount || facingOrdinal != lastFacingOrdinal) {
                interval = ACTIVE_INTERVAL;
                cooldown = 0;
                lastAmount = fluidAmount;
                lastFacingOrdinal = facingOrdinal;
                return true;
            }
            if (cooldown > 0) {
                cooldown--;
                return false;
            }
            return true;
        }

        public void recordFlow(int remainingAmount) {
            interval = ACTIVE_INTERVAL;
            cooldown = 0;
            lastAmount = Math.max(0, remainingAmount);
        }

        public void recordIdle() {
            interval = interval < INITIAL_IDLE_INTERVAL ? INITIAL_IDLE_INTERVAL
                : Math.min(interval * 2, MAX_IDLE_INTERVAL);
            cooldown = interval - 1;
        }

        public void reset() {
            interval = ACTIVE_INTERVAL;
            cooldown = 0;
            lastFacingOrdinal = -1;
        }

        public int currentInterval() {
            return interval;
        }

        public int currentCooldown() {
            return cooldown;
        }
    }

    public MTESteamOutputHatch(int aID, String aName, String aNameRegional) {
        this(aID, aName, aNameRegional, 1);
    }

    public MTESteamOutputHatch(int aID, String aName, String aNameRegional, int aTier) {
        this(
            aID,
            aName,
            aNameRegional,
            aTier,
            new String[] { "Steam Output for Solar Array", "Capacity: " + CAPACITY + "L",
                "Output: " + OUTPUT_PER_SECOND + "L/s", "Fluid Type: Steam Only", "No External Input Allowed" },
            4);
    }

    public MTESteamOutputHatch(int aID, String aName, String aNameRegional, int aTier, String[] aDescription,
        int inventorySize) {
        super(aID, aName, aNameRegional, aTier, aDescription, inventorySize);
        setDefaultTextureIndex();
    }

    public MTESteamOutputHatch(String aName, int aTier, String[] aDescription, ITexture[][][] aTextures) {
        super(aName, aTier, aDescription, aTextures);
        setDefaultTextureIndex();
    }

    private void setDefaultTextureIndex() {
        HatchTextureDefaults.set(this, 0, DEFAULT_TEXTURE_INDEX & 127);
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTESteamOutputHatch(mName, mTier, mDescriptionArray, mTextures);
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

    public boolean acceptsFluid(FluidStack aFluid) {
        return false;
    }

    @Override
    public int fill(ForgeDirection side, FluidStack aFluid, boolean doFill) {
        if (aFluid == null) return 0;
        if (!GTModHandler.isSteam(aFluid)) return 0;
        return super.fill(side, aFluid, doFill);
    }

    /**
     * 供子类绕过本类的普通蒸汽校验，直接调用父类输出仓的 fill。
     */
    protected int fillHatchOutput(ForgeDirection side, FluidStack aFluid, boolean doFill) {
        return super.fill(side, aFluid, doFill);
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
            if (!aBaseMetaTileEntity.isAllowedToWork()) {
                mPushGate.reset();
                return;
            }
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
    public boolean canStoreFluid(FluidStack aFluidToStore) {
        if (aFluidToStore == null) return false;
        return GTModHandler.isSteam(aFluidToStore);
    }

    @Override
    public String[] getDescription() {
        return new String[] { StatCollector.translateToLocal("gtsr.tooltip.steam_output_hatch.name"),
            EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.shared.capacity")
                + EnumChatFormatting.GOLD
                + String.format("%,d", CAPACITY)
                + " "
                + StatCollector.translateToLocal("gtsr.tooltip.shared.l"),
            EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.shared.output_rate")
                + EnumChatFormatting.GOLD
                + String.format("%,d", OUTPUT_PER_SECOND)
                + " "
                + StatCollector.translateToLocal("gtsr.tooltip.shared.l_s"),
            EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.shared.fluid_type")
                + EnumChatFormatting.YELLOW
                + StatCollector.translateToLocal("gtsr.tooltip.shared.steam_only"),
            EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.shared.no_external_input"),
            GTSRUtils.getAddedByLine() };
    }
}
