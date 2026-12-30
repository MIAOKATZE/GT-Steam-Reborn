// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import appeng.api.storage.IMEMonitorHandlerReceiver;
import appeng.api.storage.data.IAEItemStack;
import appeng.util.item.AEItemStack;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.IOutputBus;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBusCompressed;

/** Prepared products may cross ticks; native output storage and notifications are always live at delivery. */
final class CenterOutputStagingFixture {

    static void run() throws Exception {
        var world = world();
        MTEHatchOutputBusCompressed bus = compressedBus(world);
        List<IOutputBus> busses = Collections.singletonList(bus);
        ItemStack item = tagged(129, "prepared");
        List<ItemStack> outputs = Collections.singletonList(item);
        var prepared = new CenterBatchOutput.Prepared(outputs);
        check(!prepared.advance(0) && !prepared.ready(), "expired output deadline defers product conversion");
        check(prepared.advance(Long.MAX_VALUE), "output product conversion resumes to completion");
        check(
            bus.getAEInventory()
                .getStorageList()
                .isEmpty(),
            "product preparation never writes a native bus");

        bus.setStackLimitOverride(0);
        check(
            CenterBatchOutput.emptyBusses(busses, outputs, prepared) == null,
            "delivery reads a limit reduced after preparation");
        bus.setStackLimitOverride(1);
        bus.setLockedItem(new ItemStack(Items.gold_ingot));
        check(
            CenterBatchOutput.emptyBusses(busses, outputs, prepared) == null,
            "delivery checks a lock added after preparation");
        bus.clearLock();
        List<ItemStack> tooLarge = Collections.singletonList(tagged(640, "capacity"));
        var overCapacity = new CenterBatchOutput.Prepared(tooLarge);
        check(
            overCapacity.advance(Long.MAX_VALUE)
                && CenterBatchOutput.emptyBusses(busses, tooLarge, overCapacity) == null
                && bus.getAEInventory()
                    .getStorageList()
                    .isEmpty(),
            "partial compressed capacity cannot release any fraction of a batch");
        bus.getAEInventory()
            .setStackInSlot(0, AEItemStack.create(new ItemStack(Items.gold_ingot)));
        check(
            CenterBatchOutput.emptyBusses(busses, outputs, prepared) == null,
            "delivery checks stock inserted after preparation");
        bus.getAEInventory()
            .setStackInSlot(0, (IAEItemStack) null);

        Runnable abandoned = CenterBatchOutput.emptyBusses(busses, outputs, prepared);
        check(
            abandoned != null && bus.getAEInventory()
                .getStorageList()
                .isEmpty(),
            "same-tick item simulation has no storage side effect before fluid confirmation");
        // Discard the callback exactly as the controller does when the fluid half cannot be delivered.
        bus.getAEInventory()
            .setStackInSlot(0, AEItemStack.create(new ItemStack(Items.gold_ingot)));
        check(
            CenterBatchOutput.emptyBusses(busses, outputs, prepared) == null,
            "a later retry does not replay an abandoned output transaction");
        bus.getAEInventory()
            .setStackInSlot(0, (IAEItemStack) null);

        long[] notified = { 0 };
        IMEMonitorHandlerReceiver<IAEItemStack> listener = listener(notified);
        bus.addListener(listener, listener);
        Runnable commit = CenterBatchOutput.emptyBusses(busses, outputs, prepared);
        check(commit != null, "prepared output can use the existing empty compressed bus fast path");
        commit.run();
        check(notified[0] == 129, "native AE listeners receive the full committed insertion delta");
        for (int slot = 0; slot < 3; slot++) {
            IAEItemStack stored = bus.getAEInventory()
                .getAEStackInSlot(slot);
            check(
                stored != null && stored.getStackSize() == (slot == 2 ? 1 : 64)
                    && stored.getItemStack()
                        .getTagCompound()
                        .getString("origin")
                        .equals("prepared"),
                "prepared compressed fill respects native per-slot limit and NBT");
        }
        check(
            CenterBatchOutput.emptyBusses(busses, outputs, prepared) == null,
            "a committed bus cannot be reused as an empty bus on retry");
        bus.removeListener(listener);
        clear(bus);

        item.stackSize = 2;
        item.getTagCompound()
            .setString("origin", "changed");
        Runnable changed = CenterBatchOutput.emptyBusses(busses, outputs, prepared);
        check(changed != null, "changed products fall back to fresh native product conversion");
        changed.run();
        IAEItemStack stored = bus.getAEInventory()
            .getAEStackInSlot(0);
        check(
            stored.getStackSize() == 2 && stored.getItemStack()
                .getTagCompound()
                .getString("origin")
                .equals("changed"),
            "prepared count and NBT cannot replace current pending products");
        clear(bus);

        var refreshed = new CenterBatchOutput.Prepared(outputs);
        check(refreshed.advance(Long.MAX_VALUE), "fresh detached product data is ready");
        CenterBatchOutput.emptyBusses(busses, outputs, refreshed)
            .run();
        bus.getAEInventory()
            .getAEStackInSlot(0)
            .setStackSize(1);
        clear(bus);
        CenterBatchOutput.emptyBusses(busses, outputs, refreshed)
            .run();
        check(
            bus.getAEInventory()
                .getAEStackInSlot(0)
                .getStackSize() == 2,
            "mutating native storage cannot mutate the reusable private product template");
        clear(bus);

        // Verify emptyBussesWithReceipt and OutputCommitReceipt conservation invariant.
        List<ItemStack> receiptOutputs = Collections.singletonList(tagged(129, "receipt"));
        var receiptPrepared = new CenterBatchOutput.Prepared(receiptOutputs);
        check(receiptPrepared.advance(Long.MAX_VALUE), "receipt output preparation completes");
        CenterBatchOutput.BatchOutputCommitter receiptCommitter = CenterBatchOutput
            .emptyBussesWithReceipt(busses, receiptOutputs, receiptPrepared);
        check(receiptCommitter != null, "emptyBussesWithReceipt builds committer for valid empty bus");
        CenterOutputAccounting.OutputCommitReceipt receipt = receiptCommitter.commit();
        check(
            receipt != null && !receipt.hasFault()
                && !receipt.persistenceUnconfirmed
                && receipt.totalOriginal() == 129L
                && receipt.totalConfirmed() == 129L
                && receipt.totalUnattempted() == 0L
                && receipt.totalAttemptedUnknown() == 0L
                && receipt.entries.size() == 1,
            "emptyBussesWithReceipt returns exact confirmed OutputCommitReceipt");
        CenterOutputAccounting.Entry entry = receipt.entries.get(0);
        check(
            entry.confirmedAmount + entry.unattemptedAmount + entry.attemptedUnknownAmount == entry.originalAmount,
            "OutputCommitReceipt entry satisfies confirmed + unattempted + attemptedUnknown == originalAmount");
        check(
            CenterBatchOutput.emptyBussesWithReceipt(busses, receiptOutputs, receiptPrepared) == null,
            "emptyBussesWithReceipt rejects non-empty committed bus on retry");
        clear(bus);

        result.put(
            "preparedOutputProducts",
            "deadline resume, live lock/stock/limit gates, abandoned transaction discard, NBT/count invalidation, native AE notifications, private product copies, and OutputCommitReceipt accounting");
        CenterClaims.unload(world);
    }

    private static ItemStack tagged(int amount, String origin) {
        ItemStack item = new ItemStack(Items.iron_ingot, amount);
        item.setTagCompound(new NBTTagCompound());
        item.getTagCompound()
            .setString("origin", origin);
        return item;
    }

    private static MTEHatchOutputBusCompressed compressedBus(SparseWorld world) {
        int id = GregTechAPI.METATILEENTITIES.length - 1;
        check(GregTechAPI.METATILEENTITIES[id] == null, "output fixture prototype ID is unoccupied");
        try {
            var prototype = new MTEHatchOutputBusCompressed(id, "fixture_compressed_output", "Fixture output", 2, 1);
            var bus = (MTEHatchOutputBusCompressed) prototype.newMetaEntity(null);
            var tile = new BaseMetaTileEntity();
            tile.setWorldObj(world);
            tile.yCoord = 80;
            bus.setBaseMetaTileEntity(tile);
            check(bus.isValid(), "output fixture uses an exact native compressed bus and live base tile");
            return bus;
        } finally {
            GregTechAPI.METATILEENTITIES[id] = null;
        }
    }

    private static void clear(MTEHatchOutputBusCompressed bus) {
        for (int slot = 0; slot < bus.getAEInventory()
            .getSlots(); slot++)
            bus.getAEInventory()
                .setStackInSlot(slot, (IAEItemStack) null);
    }

    @SuppressWarnings("unchecked")
    private static IMEMonitorHandlerReceiver<IAEItemStack> listener(long[] notified) {
        return (IMEMonitorHandlerReceiver<IAEItemStack>) Proxy.newProxyInstance(
            CenterOutputStagingFixture.class.getClassLoader(),
            new Class<?>[] { IMEMonitorHandlerReceiver.class },
            (proxy, method, args) -> switch (method.getName()) {
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "output fixture AE listener";
            case "isValid" -> true;
            case "postChange" -> {
            for (IAEItemStack stack : (Iterable<IAEItemStack>) args[1]) notified[0] += stack.getStackSize();
            yield null;
            }
            case "onListUpdate" -> null;
            default -> throw new AssertionError("Unexpected native AE listener method " + method);
            });
    }
}
