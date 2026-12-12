// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;

import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.machine.hatch.critical.CriticalMEOutputProvider;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalOutputBusME;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalOutputME;

import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import gregtech.api.enums.Materials;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** A finite producer pays one real output port. Only native GT ticks may flush its cache into AE. */
final class TestLabCriticalMeOutput implements TestLabTask {

    private final MetaTileEntityID target;
    private final boolean fluid;
    private final int amount;
    private TestLabCenterMeNetwork network;
    private IGregTechTileEntity tile;
    private CriticalMEOutputProvider<?> provider;
    private String identity;
    private int submitted, delivered;

    TestLabCriticalMeOutput(MetaTileEntityID target) {
        this.target = target;
        fluid = target == MetaTileEntityID.CRITICAL_OUTPUT_HATCH_ME;
        if (!fluid && target != MetaTileEntityID.CRITICAL_OUTPUT_BUS_ME)
            throw new IllegalArgumentException(target.name());
        amount = fluid ? 1000 : 37;
    }

    @Override
    public String id() {
        return target.name()
            .toLowerCase(Locale.ROOT);
    }

    @Override
    public String displayName() {
        return target.name();
    }

    @Override
    public int timeoutTicks() {
        return 600;
    }

    @Override
    public void start(WorldServer world, int x, int y, int z) {
        submitted = delivered = -1;
        tile = TestLabFixtures.machine(world, x, y, z, target.ID);
        network = new TestLabCenterMeNetwork(world, x, y, z + 8, fluid ? 0 : 1, fluid ? 1 : 0);
        if (fluid) {
            MTEHatchCriticalOutputME hatch = (MTEHatchCriticalOutputME) tile.getMetaTileEntity();
            hatch.setConnectsToAllSides(false);
            provider = hatch.getProvider();
            network.output(hatch);
        } else {
            MTEHatchCriticalOutputBusME bus = (MTEHatchCriticalOutputBusME) tile.getMetaTileEntity();
            bus.setConnectsToAllSides(false);
            provider = bus.getProvider();
            network.output(bus);
        }
        tile.enableWorking();
    }

    @Override
    public TestLabReport.Result tick(WorldServer world, int elapsedTicks) {
        // GT rejects sided fluid calls during the first five base-tile ticks.
        if (tile.getTimer() <= 5 || !network.ready()) {
            require(submitted < 0, "ME output disconnected before collection");
            return null;
        }
        require(tile.getMetaTileID() == target.ID && !provider.getCacheMode(), "Expected direct native ME output");
        if (submitted < 0) {
            requireEmpty();
            if (fluid) submitSteam((MTEHatchCriticalOutputME) tile.getMetaTileEntity());
            else submitItems((MTEHatchCriticalOutputBusME) tile.getMetaTileEntity());
            require(provider.getCachedAmount() == amount && stock() == 0, "Committed output must first enter GT cache");
            submitted = elapsedTicks;
            return null;
        }

        long cached = provider.getCachedAmount();
        long received = stock();
        require(cached >= 0 && cached <= amount && received == amount - cached, "Output lost or duplicated");
        if (delivered < 0) {
            if (cached != 0) return null;
            network.verifyOutputCells();
            delivered = elapsedTicks;
        }
        require(received == amount && cached == 0, "Delivered stock changed before collection");
        if (elapsedTicks - delivered <= provider.getRefreshTime()) return null;

        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("metaTileId", tile.getMetaTileID());
        evidence.put("resource", identity);
        evidence.put("unit", fluid ? "L" : "items");
        evidence.put("sourceDebited", amount);
        evidence.put("simulationDebited", 0);
        if (fluid) evidence.put("externalDrainRejected", true);
        evidence.put("flushTicks", delivered - submitted);
        evidence.put("stableTicks", elapsedTicks - delivered);
        evidence.put("nativeReceived", received);
        evidence.put("me", network.receipt());
        network.collectOutputStock();
        requireEmpty();
        evidence.put("remainingAfterCollection", stock());
        return new TestLabReport.Result(
            TestLabReport.Status.PASS,
            "Registered critical output transferred one batch to finite AE cells through native GT ticks",
            evidence);
    }

    private void submitSteam(MTEHatchCriticalOutputME hatch) {
        FluidStack steam = Materials.Steam.getGas(amount);
        identity = steam.getFluid()
            .getName();
        FluidTank source = new FluidTank(amount);
        require(source.fill(steam, true) == amount, "Missing finite steam supply");
        FluidStack offered = source.drain(amount, false);
        require(
            hatch.fill(ForgeDirection.UNKNOWN, offered, false) == amount && source.getFluidAmount() == amount
                && offered.amount == amount,
            "Steam simulation rejected or mutated its source");
        requireEmpty();
        int accepted = hatch.fill(ForgeDirection.UNKNOWN, offered, true);
        require(accepted == amount && offered.amount == amount, "Critical ME hatch rejected the 1000 L steam lot");
        FluidStack paid = source.drain(accepted, true);
        require(
            paid != null && paid.isFluidEqual(steam) && paid.amount == amount && source.getFluidAmount() == 0,
            "Steam debit mismatch");
        // The provider cache is not a drainable GT tank, even while the full output is present.
        require(
            hatch.getProvider()
                .getCachedAmount(AEFluidStack.create(steam)) == amount,
            "Steam identity missing from critical cache");
        ForgeDirection front = tile.getFrontFacing();
        require(
            hatch.drain(ForgeDirection.UNKNOWN, steam, true) == null && tile.drain(front, steam, false) == null
                && tile.drain(front, steam, true) == null,
            "External drain exposed reserved ME output");
    }

    private void submitItems(MTEHatchCriticalOutputBusME bus) {
        ItemStack source = new ItemStack(Items.iron_ingot, amount);
        identity = TestLabCenterSaturation.key(source);
        // storePartial writes the rejected remainder into its argument even on simulation.
        ItemStack preview = source.copy();
        require(
            bus.storePartial(preview, true) && preview.stackSize == 0 && source.stackSize == amount,
            "Item simulation rejected or mutated its source");
        requireEmpty();
        var key = AEItemStack.create(source);
        require(
            bus.storePartial(source, false) && source.stackSize == 0
                && bus.getProvider()
                    .getCachedAmount(key) == amount,
            "Item debit and critical provider stock differ");
    }

    private long stock() {
        Map<String, Long> items = network.outputItems(), fluids = network.outputFluids();
        Map<String, Long> expected = fluid ? fluids : items;
        require((fluid ? items : fluids).isEmpty(), "Unexpected output on the other ME channel");
        if (expected.isEmpty()) return 0;
        require(expected.size() == 1 && expected.containsKey(identity), "Unexpected ME output identity");
        return expected.get(identity);
    }

    private void requireEmpty() {
        require(provider.getCachedAmount() == 0 && stock() == 0, "Residual stock in ME output or provider");
        network.verifyOutputCells();
    }

    @Override
    public void stop(WorldServer world) {
        try {
            if (tile != null) tile.disableWorking();
        } finally {
            if (network != null) network.dispose();
        }
    }

    @Override
    public String debug(WorldServer world) {
        return id() + " submitted="
            + submitted
            + " delivered="
            + delivered
            + " cached="
            + (provider == null ? -1 : provider.getCachedAmount());
    }
}
