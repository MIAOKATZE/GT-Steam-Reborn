// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongSupplier;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.LongFluidSource;
import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.LongItemSource;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalInputBusME;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalInputME;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Exercise the actual powered slot, the AE monitor and its finite cells independently. */
final class TestLabCriticalMeInput implements TestLabTask {

    private static final long DEBIT = (1L << 31) + 17;
    private static final long LIMIT = DEBIT + 31;
    private static final long STOCK = LIMIT + 997;

    private enum Phase {
        CONNECT,
        DEBIT_STOCK,
        SETTLE
    }

    @FunctionalInterface
    private interface Extraction {

        long extract(long amount, boolean commit);
    }

    private final MetaTileEntityID target;
    private final boolean fluid;
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private TestLabCenterMeNetwork network;
    private IGregTechTileEntity port;
    private MTEHatchCriticalInputME hatch;
    private MTEHatchCriticalInputBusME bus;
    private FluidStack water;
    private ItemStack iron;
    private String key;
    private Phase phase = Phase.CONNECT;

    TestLabCriticalMeInput(MetaTileEntityID target) {
        this.target = target;
        fluid = target == MetaTileEntityID.CRITICAL_INPUT_HATCH_ME;
        if (!fluid && target != MetaTileEntityID.CRITICAL_INPUT_BUS_ME)
            throw new IllegalArgumentException("Not a critical ME input");
    }

    @Override
    public String id() {
        return target.name()
            .toLowerCase(Locale.ROOT);
    }

    @Override
    public String displayName() {
        return target.name() + " native AE input";
    }

    @Override
    public int timeoutTicks() {
        return 1200;
    }

    @Override
    public void start(WorldServer world, int x, int y, int z) {
        require(world.provider instanceof TestLabWorldProvider, "Expected owned lab dimension");
        TestLabFixtures.attach(world);
        port = TestLabFixtures.machine(world, x + 80, y + 12, z + 80, target.ID);
        network = new TestLabCenterMeNetwork(world, x + 48, y + 12, z + 80, 0, 0);
        if (fluid) {
            water = new FluidStack(FluidRegistry.WATER, 1);
            key = water.getFluid()
                .getName();
            hatch = (MTEHatchCriticalInputME) port.getMetaTileEntity();
            hatch.setConnectsToAllSides(false);
            hatch.setLongSlotLimit(0, LIMIT);
            network.input(hatch);
        } else {
            iron = new ItemStack(Items.iron_ingot);
            key = TestLabCenterSaturation.key(iron);
            bus = (MTEHatchCriticalInputBusME) port.getMetaTileEntity();
            bus.setConnectsToAllSides(false);
            bus.setLongSlotLimit(0, LIMIT);
            network.input(bus);
        }
        port.enableWorking();
        configure(true);
        evidence.put("resource", key);
        evidence.put("slotLimit", LIMIT);
        evidence.put("metaId", target.ID);
    }

    private void configure(boolean selected) {
        if (fluid) hatch.setSlotConfig(0, selected ? water : null);
        else bus.setSlotConfig(0, selected ? iron : null);
    }

    @Override
    public TestLabReport.Result tick(WorldServer world, int elapsedTicks) throws Exception {
        require(
            world.getTileEntity(port.getXCoord(), port.getYCoord(), port.getZCoord()) == port
                && port.getMetaTileEntity() == (fluid ? hatch : bus),
            "Critical input host changed");
        if (!network.ready()) return null;
        if (phase == Phase.CONNECT) {
            checkStock(0);
            long supplied = fluid ? network.supplyFluid(water.getFluid(), STOCK) : network.supplyItem(iron, STOCK);
            require(supplied == STOCK, "Native cells did not receive the full supply");
            evidence.put("supplied", supplied);
            phase = Phase.DEBIT_STOCK;
            return null;
        }
        if (fluid) {
            LongFluidSource source = hatch.getLongInputSource(0);
            require(
                source != null && source.prototype()
                    .isFluidEqual(water),
                "Wrong ME fluid filter");
            require(
                source.networkIdentity() == hatch.getProxy()
                    .getStorage()
                    .getFluidInventory(),
                "Wrong fluid grid");
            probe(source::available, source::extract);
        } else {
            LongItemSource source = bus.getLongInputSource(0);
            require(source != null && ItemStack.areItemStacksEqual(source.prototype(), iron), "Wrong ME item filter");
            require(
                source.networkIdentity() == bus.getProxy()
                    .getStorage()
                    .getItemInventory(),
                "Wrong item grid");
            probe(source::available, source::extract);
        }
        if (phase == Phase.DEBIT_STOCK) {
            phase = Phase.SETTLE;
            return null;
        }
        evidence.put("network", network.receipt());
        return new TestLabReport.Result(TestLabReport.Status.PASS, "Native ME long input reconciled", evidence);
    }

    private void probe(LongSupplier available, Extraction source) {
        if (phase == Phase.DEBIT_STOCK) {
            checkStock(STOCK);
            require(available.getAsLong() == LIMIT, "ME availability ignored the long slot limit");
            require(source.extract(LIMIT + 1, true) == 0, "ME input exceeded the slot limit");
            long simulated = source.extract(DEBIT, false);
            require(simulated == DEBIT, "ME simulation truncated the long request");
            checkStock(STOCK);
            long paid = source.extract(DEBIT, true);
            require(paid == simulated && available.getAsLong() == STOCK - paid, "ME payment differed from simulation");
            checkStock(STOCK - paid);
            evidence.put("simulated", simulated);
            evidence.put("committed", paid);
            evidence.put("remaining", STOCK - paid);
            configure(false);
            require(available.getAsLong() == 0 && source.extract(1, true) == 0, "Stale ME filter allowed a debit");
            checkStock(STOCK - paid);
            configure(true);
            return;
        }
        // Reacquire the slot next tick so an old monitor snapshot cannot certify its own payment.
        long remaining = STOCK - DEBIT;
        checkStock(remaining);
        require(available.getAsLong() == remaining, "ME stock changed across ticks");
        require(source.extract(remaining + 1, true) == 0, "Insufficient ME stock was partially debited");
        checkStock(remaining);
        long settled = source.extract(remaining, true);
        require(DEBIT + settled == STOCK && available.getAsLong() == 0, "ME input failed conservation");
        checkStock(0);
        evidence.put("settled", settled);
        evidence.put("finalStock", 0);
    }

    private void checkStock(long expected) {
        Map<String, Long> items = network.inputItems(), fluids = network.inputFluids();
        Map<String, Long> stock = fluid ? fluids : items;
        require((fluid ? items : fluids).isEmpty(), "Unexpected resource on the other ME channel");
        require(
            expected == 0 ? stock.isEmpty() : stock.size() == 1 && stock.getOrDefault(key, 0L) == expected,
            "ME monitor disagrees with expected stock " + expected + " actual=" + stock);
        network.verifyInputCells();
    }

    @Override
    public String debug(WorldServer world) {
        return id() + " phase=" + phase + " " + evidence;
    }

    @Override
    public void stop(WorldServer world) {
        try {
            if (port != null && !port.isDead()) {
                port.disableWorking();
                if (hatch != null || bus != null) configure(false);
            }
        } finally {
            if (network != null) network.dispose();
        }
    }
}
