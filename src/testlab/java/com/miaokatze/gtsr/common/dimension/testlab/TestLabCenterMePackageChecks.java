// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.items.CenterModuleItems;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.MachineSource;
import appeng.api.networking.storage.IBaseMonitor;
import appeng.api.storage.IMEMonitorHandlerReceiver;
import appeng.api.storage.data.IAEItemStack;
import appeng.me.GridAccessException;
import gregtech.api.enums.ItemList;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;

/** Native payment-boundary regression only; this does not exercise ME module installation or player permissions. */
final class TestLabCenterMePackageChecks {

    private final TestLabCenterMeNetwork network;
    private final MTEMineralIntegrationCenter center;
    private final MTEHatchInputBusME bus;
    private final int[] filters = { 0, 1, 15 };
    private final ItemStack[] packages = { CenterModuleItems.stack(CenterModule.CRUSHER, 1),
        CenterModuleItems.stack(CenterModule.WASHER, 1), CenterModuleItems.stack(CenterModule.LOGISTICS, 1) };

    TestLabCenterMePackageChecks(WorldServer world, int x, int y, int z) {
        network = new TestLabCenterMeNetwork(world, x, y, z, 0, 0, true);
        center = (MTEMineralIntegrationCenter) TestLabFixtures
            .machine(
                world,
                x,
                y,
                z + 8,
                GTSRItemList.OreIntegrationCenter.get(1)
                    .getItemDamage())
            .getMetaTileEntity();
        bus = (MTEHatchInputBusME) TestLabFixtures.machine(
            world,
            x + 2,
            y,
            z + 8,
            ItemList.Hatch_Input_Bus_ME.get(1)
                .getItemDamage())
            .getMetaTileEntity();
        require(bus.getClass() == MTEHatchInputBusME.class, "Package probe requires the exact native ME input bus");
        bus.getBaseMetaTileEntity()
            .enableWorking();
        bus.setConnectsToAllSides(false);
        for (int i = 0; i < filters.length; i++) bus.setSlotConfig(filters[i], packages[i]);
        bus.setSlotConfig(14, packages[0]); // Duplicate filter on the same network must not add stock.
        network.input(bus);
    }

    Map<String, Object> tick() throws ReflectiveOperationException {
        if (!network.ready()) return null;
        // Explicitly register just this bus for the detached payment boundary, without claiming structure admission.
        center.mInputBusses.clear();
        center.mInputBusses.add(bus);
        bus.setInventorySlotContents(bus.getCircuitSlot(), new ItemStack(Items.stick, 3));
        bus.setInventorySlotContents(bus.getManualSlot(), new ItemStack(Items.apple, 7));
        ItemStack circuit = bus.getStackInSlot(bus.getCircuitSlot())
            .copy();
        ItemStack manual = bus.getStackInSlot(bus.getManualSlot())
            .copy();
        for (ItemStack pack : packages) network.supplyItem(pack, 1);
        network.verifyInputCells();
        Method itemSlots = com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect
            .method(MTEMineralIntegrationCenter.class, "itemSlots");
        List<?> slots = (List<?>) itemSlots.invoke(center);
        require(slots.size() == 5, "Duplicate network filter created another source");
        List<Object> meSlots = new ArrayList<>();
        List<Map<String, Object>> receipts = new ArrayList<>();
        for (int i = 0; i < filters.length; i++) {
            Object selected = null;
            for (Object slot : slots) if (slot.getClass()
                .getSimpleName()
                .equals("MeSlot")) {
                    Field index = slot.getClass()
                        .getSuperclass()
                        .getDeclaredField("index");
                    index.setAccessible(true);
                    if (index.getInt(slot) == filters[i]) selected = slot;
                }
            require(selected != null, "Production itemSlots omitted the configured ME package filter");
            meSlots.add(selected);
            Map<String, Long> before = network.inputItems(), expected = new LinkedHashMap<>(before);
            String key = key(packages[i]);
            require(before.getOrDefault(key, 0L) == 1, "ME package supply must contain exactly one real item");
            expected.remove(key);
            require(take(selected, packages[i]), "Production MeSlot did not pay the package from native ME storage");
            require(
                network.inputItems()
                    .equals(expected),
                "Package payment changed the wrong native ME quantity");
            unchanged(circuit, manual);
            network.verifyInputCells();
            Map<String, Object> receipt = new LinkedHashMap<>();
            receipt.put("filter", filters[i]);
            receipt.put("package", key);
            receipt.put("meQuantityBefore", 1);
            receipt.put("meQuantityAfter", 0);
            receipt.put("physicalCircuitAndManualUnchanged", true);
            receipts.add(receipt);
        }
        require(
            network.inputItems()
                .isEmpty(),
            "Package payment did not empty the finite ME resource cells");
        for (int i = 0; i < meSlots.size(); i++) {
            require(!take(meSlots.get(i), packages[i]), "An empty ME source falsely paid a second package");
            unchanged(circuit, manual);
        }
        require(
            network.inputItems()
                .isEmpty(),
            "Empty-network retries changed the native ME inventory");
        network.verifyInputCells();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("filters", Arrays.asList(0, 1, 15));
        result.put("payments", receipts);
        result.put("emptyNetworkRetriesRejected", true);
        result.put("physicalCircuitSentinel", key(circuit) + " x" + circuit.stackSize);
        result.put("physicalManualSentinel", key(manual) + " x" + manual.stackSize);
        result.put("finiteCellNbtMatchesMonitor", true);
        try {
            result.put("nativeMeteredDebit", meteredDebit(meSlots));
            result.put("nativeMultiSlotReceiptBoundary", nativeMultiSlotReceiptBoundary());
        } catch (GridAccessException failure) {
            throw new IllegalStateException("Finite native ME grid became unavailable", failure);
        }
        result.put(
            "boundary",
            "production itemSlots/MeSlot.takePackage and real ME payment only; no ME module installation, structure or player-permission acceptance");
        return result;
    }

    private Map<String, Object> nativeMultiSlotReceiptBoundary() throws GridAccessException {
        network.supplyItem(packages[0], 1);
        network.supplyItem(packages[1], 1);
        var monitor = bus.getProxy()
            .getStorage()
            .getItemInventory();
        var listener = new IMEMonitorHandlerReceiver<IAEItemStack>() {

            private boolean replaced;

            @Override
            public boolean isValid(Object token) {
                return token == this;
            }

            @Override
            public void postChange(IBaseMonitor<IAEItemStack> inventory, Iterable<IAEItemStack> changes,
                BaseActionSource source) {
                if (replaced || !(source instanceof MachineSource machine)
                    || machine.via != bus.getBaseMetaTileEntity()) return;
                for (IAEItemStack delta : changes) if (delta.getStackSize() < 0) {
                    replaced = true;
                    // Reapplying the same filter replaces the native slot object, even with identical item and NBT.
                    bus.setSlotConfig(filters[1], packages[1]);
                    break;
                }
            }

            @Override
            public void onListUpdate() {}
        };
        monitor.addListener(listener, listener);
        boolean nativeSuccess;
        try {
            bus.startRecipeProcessing();
            try {
                ItemStack first = bus.getStackInSlot(filters[0]), second = bus.getStackInSlot(filters[1]);
                require(
                    ItemStack.areItemStacksEqual(first, packages[0])
                        && ItemStack.areItemStacksEqual(second, packages[1]),
                    "Bad initial native shadows");
                first.stackSize--;
                second.stackSize--;
            } finally {
                nativeSuccess = bus.endRecipeProcessing(center)
                    .wasSuccessful();
            }
            Map<String, Long> remaining = network.inputItems();
            require(
                nativeSuccess && remaining.equals(java.util.Collections.singletonMap(key(packages[1]), 1L)),
                "Native multi-slot probe did not reproduce success with an uncharged second slot");
            network.verifyInputCells();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("nativeSuccess", nativeSuccess);
            result.put("sameIdentityFilterReapplied", true);
            result.put("unpaidSecondSlotStillInStorage", true);
            return result;
        } finally {
            monitor.removeListener(listener);
            bus.setSlotConfig(filters[1], packages[1]);
            network.removeUnusedInput();
        }
    }

    private Map<String, Object> meteredDebit(List<Object> slots)
        throws ReflectiveOperationException, GridAccessException {
        for (ItemStack pack : packages) network.supplyItem(pack, 1);
        var proxy = bus.getProxy();
        var monitor = proxy.getStorage()
            .getItemInventory();
        var energy = proxy.getEnergy();
        double initial = power(energy);
        require(!energy.getHasInfiniteStore() && initial > 3, "Expected a finite charged input ME network");
        ItemStack changed = packages[1].copy();
        changed.setTagCompound(new NBTTagCompound());
        changed.getTagCompound()
            .setBoolean("testlabDifferentIdentity", true);
        Method has = com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect.method(
            slots.get(0)
                .getClass(),
            "has",
            ItemStack.class,
            int.class);
        Method debit = com.miaokatze.gtsr.common.dimension.testlab.TestLabReflect.method(
            slots.get(0)
                .getClass(),
            "take",
            int.class);
        List<String> notifications = new ArrayList<>();
        var listener = new IMEMonitorHandlerReceiver<IAEItemStack>() {

            @Override
            public boolean isValid(Object token) {
                return token == this;
            }

            @Override
            public void postChange(IBaseMonitor<IAEItemStack> inventory, Iterable<IAEItemStack> changes,
                BaseActionSource source) {
                if (!(source instanceof MachineSource machine) || machine.via != bus.getBaseMetaTileEntity()) return;
                for (IAEItemStack delta : changes) if (delta.getStackSize() < 0) {
                    notifications.add(key(delta.getItemStack()) + ":" + delta.getStackSize());
                    if (notifications.size() == 1) bus.setSlotConfig(filters[1], changed);
                }
            }

            @Override
            public void onListUpdate() {}
        };
        monitor.addListener(listener, listener);
        try {
            require(
                (Boolean) has.invoke(slots.get(0), packages[0], 1)
                    && !(Boolean) has.invoke(slots.get(0), packages[0], 2)
                    && !(Boolean) has.invoke(slots.get(1), changed, 1),
                "Exact ME preflight accepted a short or tagged bill");
            require(
                notifications.isEmpty() && power(energy) == initial,
                "ME preflight charged power or notified storage");
            require((Integer) debit.invoke(slots.get(0), 1) == 1, "First metered ME debit failed");
            double afterFirst = power(energy);
            require(
                (Integer) debit.invoke(slots.get(1), 1) == 0 && power(energy) == afterFirst,
                "A listener changed the filter, but the old source was used or charged");
            bus.setSlotConfig(filters[1], packages[1]);
            for (int i = 1; i < slots.size(); i++)
                require((Integer) debit.invoke(slots.get(i), 1) == 1, "Metered debit rejected a current source");
            double charged = initial - power(energy);
            require(
                Math.abs(charged - 3) < 0.0001 && Math.abs(initial - afterFirst - 1) < 0.0001,
                "Native ME power did not follow each actual extraction");
            List<String> expected = new ArrayList<>();
            for (ItemStack pack : packages) expected.add(key(pack) + ":-1");
            require(
                notifications.equals(expected) && network.inputItems()
                    .isEmpty(),
                "Native debit notifications or stock differ");
            network.verifyInputCells();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("chargedAE", charged);
            result.put("notified", notifications);
            result.put("staleFilterRejected", true);
            result.put("boundedPreflightUnpaid", true);
            result.put("duplicateFilterDeduplicated", true);
            return result;
        } finally {
            monitor.removeListener(listener);
            bus.setSlotConfig(filters[1], packages[1]);
        }
    }

    private static double power(IEnergyGrid energy) {
        return energy.extractAEPower(1_000_000, Actionable.SIMULATE, PowerMultiplier.CONFIG);
    }

    private static boolean take(Object slot, ItemStack expected) throws ReflectiveOperationException {
        Method method = slot.getClass()
            .getDeclaredMethod("takePackage", ItemStack.class);
        method.setAccessible(true);
        return (Boolean) method.invoke(slot, expected);
    }

    private void unchanged(ItemStack circuit, ItemStack manual) {
        require(
            ItemStack.areItemStacksEqual(circuit, bus.getStackInSlot(bus.getCircuitSlot()))
                && ItemStack.areItemStacksEqual(manual, bus.getStackInSlot(bus.getManualSlot())),
            "ME package payment changed a native physical circuit or manual sentinel");
    }

    private static String key(ItemStack item) {
        return Item.itemRegistry.getNameForObject(item.getItem()) + "/" + item.getItemDamage();
    }

    void stop() {
        network.stop();
        center.getBaseMetaTileEntity()
            .disableWorking();
        bus.getBaseMetaTileEntity()
            .disableWorking();
    }
}
