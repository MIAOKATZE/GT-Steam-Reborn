// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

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
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.items.CenterModuleItems;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;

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
        network = new TestLabCenterMeNetwork(world, x, y, z, 0, 0);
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
        Method itemSlots = MTEMineralIntegrationCenter.class.getDeclaredMethod("itemSlots");
        itemSlots.setAccessible(true);
        List<?> slots = (List<?>) itemSlots.invoke(center);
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
        result.put(
            "boundary",
            "production itemSlots/MeSlot.takePackage and real ME payment only; no ME module installation, structure or player-permission acceptance");
        return result;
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

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
