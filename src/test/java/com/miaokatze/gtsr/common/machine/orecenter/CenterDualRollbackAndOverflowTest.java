// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import org.junit.jupiter.api.Test;

import gregtech.common.tileentities.machines.IDualInputInventory;

/**
 * Pure-Java regression tests for Stage 1B atomic debit & rollback hardening:
 * - take() exception marks TAKE_THREW_UNKNOWN (rolledBackCleanly == false) while still compensating prefix
 * - restore() exception never aborts prefix compensation
 * - RollbackVerifier failure (e.g. post-restore reread mismatch) marks rolledBackCleanly == false
 * - Checked overflow guard prevents int/long wrap-around during restore
 */
class CenterDualRollbackAndOverflowTest {

    @Test
    void takeThrowingMarksUnknownAndStillCompensatesPrefix() {
        List<String> events = new ArrayList<>();
        long[] balances = { 10L, 20L, 30L };

        CenterPhase2Logic.TransactionalSlot s0 = slot(0, balances, events, false, false);
        CenterPhase2Logic.TransactionalSlot s1 = slot(1, balances, events, false, false);
        CenterPhase2Logic.TransactionalSlot s2 = new CenterPhase2Logic.TransactionalSlot() {

            @Override
            public long take(long amount) {
                events.add("take:2");
                throw new IllegalStateException("Simulated take failure");
            }

            @Override
            public boolean restore(long amount) {
                events.add("restore:2");
                return true;
            }
        };

        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(
            Arrays.asList(
                new CenterPhase2Logic.DebitOperation(s0, 10L),
                new CenterPhase2Logic.DebitOperation(s1, 20L),
                new CenterPhase2Logic.DebitOperation(s2, 5L)));

        assertFalse(outcome.committed);
        assertFalse(outcome.rolledBackCleanly, "Throwing take() must never claim clean rollback");
        assertTrue(outcome.hasUnknownEffect, "Throwing take() must mark unknown effect");
        assertEquals(2, outcome.failedIndex);
        assertEquals(10L, balances[0], "Prefix slot 0 must be fully restored");
        assertEquals(20L, balances[1], "Prefix slot 1 must be fully restored");
        assertEquals(Arrays.asList("take:0", "take:1", "take:2", "restore:1", "restore:0"), events);
    }

    @Test
    void restoreThrowingOnCurrentOrPrefixNeverAbortsRemainingPrefixCompensation() {
        List<String> events = new ArrayList<>();
        long[] balances = { 4L, 4L, 4L, 4L };

        CenterPhase2Logic.TransactionalSlot s0 = slot(0, balances, events, false, false);
        CenterPhase2Logic.TransactionalSlot s1 = slot(1, balances, events, false, true);
        CenterPhase2Logic.TransactionalSlot s2 = slot(2, balances, events, false, false);
        CenterPhase2Logic.TransactionalSlot s3 = new CenterPhase2Logic.TransactionalSlot() {

            @Override
            public long take(long amount) {
                events.add("take:3");
                balances[3] -= 1L;
                return 1L; // short take (requested 4)
            }

            @Override
            public boolean restore(long amount) {
                events.add("restore:3:throw");
                throw new RuntimeException("Simulated markDirty throw during failing slot restore");
            }
        };

        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(
            Arrays.asList(
                new CenterPhase2Logic.DebitOperation(s0, 4L),
                new CenterPhase2Logic.DebitOperation(s1, 4L),
                new CenterPhase2Logic.DebitOperation(s2, 4L),
                new CenterPhase2Logic.DebitOperation(s3, 4L)));

        assertFalse(outcome.committed);
        assertFalse(outcome.rolledBackCleanly, "Throwing restore() must mark rollback unclean");
        assertEquals(3, outcome.failedIndex);
        assertEquals(4L, balances[0], "Slot 0 must STILL be restored even when slot 3 and slot 1 restore() threw");
        assertEquals(4L, balances[2], "Slot 2 must STILL be restored even when slot 3 restore() threw");
        assertEquals(
            Arrays.asList(
                "take:0",
                "take:1",
                "take:2",
                "take:3",
                "restore:3:throw",
                "restore:2",
                "restore:1:throw",
                "restore:0"),
            events);
    }

    @Test
    void rollbackVerifierFailureMarksRollbackUnclean() {
        long[] balances = { 4L, 4L };
        List<String> events = new ArrayList<>();

        CenterPhase2Logic.TransactionalSlot s0 = slot(0, balances, events, false, false);
        CenterPhase2Logic.TransactionalSlot s1 = new CenterPhase2Logic.TransactionalSlot() {

            @Override
            public long take(long amount) {
                return 0L;
            }

            @Override
            public boolean restore(long amount) {
                return true;
            }
        };

        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterPhase2Logic.executeAtomicDebits(
            Arrays.asList(new CenterPhase2Logic.DebitOperation(s0, 4L), new CenterPhase2Logic.DebitOperation(s1, 4L)),
            (ops, applied, failedIndex) -> false);

        assertFalse(outcome.committed);
        assertFalse(outcome.rolledBackCleanly, "Failed post-restore verification must mark rollback unclean");
        assertEquals(4L, balances[0]);
    }

    @Test
    void checkedIntOverflowGuardRejectsWrapAround() {
        Item testItem = new Item();
        ItemStack live = new ItemStack(testItem, Integer.MAX_VALUE);
        IDualInputInventory inv = dualInventory(live);

        // 1. ItemDebitSlot take/restore > Integer.MAX_VALUE guard.
        CenterPhase2Logic.DebitOperation oversizeOp = CenterHatchIO
            .createDualItemDebitOperation(null, inv, live, (long) Integer.MAX_VALUE + 1L);
        assertEquals(0L, oversizeOp.slot.take((long) Integer.MAX_VALUE + 1L), "take > MAX_INT must be rejected");
        assertFalse(oversizeOp.slot.restore((long) Integer.MAX_VALUE + 1L), "restore > MAX_INT must be rejected");
        assertEquals(Integer.MAX_VALUE, live.stackSize);

        // 2. Real CenterHatchIO dual-slot overflow rollback guard when concurrent refill would wrap int.
        CenterPhase2Logic.DebitOperation drainMax = CenterHatchIO
            .createDualItemDebitOperation(null, inv, live, Integer.MAX_VALUE);
        CenterPhase2Logic.DebitOperation triggerOverflow = new CenterPhase2Logic.DebitOperation(
            new CenterPhase2Logic.TransactionalSlot() {

                @Override
                public long take(long amount) {
                    live.stackSize = 2; // Concurrent refill before rollback
                    return 0L; // Trigger short-take rollback
                }

                @Override
                public boolean restore(long amount) {
                    return true;
                }
            },
            1L);

        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterHatchIO
            .executeAtomicDebits(Arrays.asList(drainMax, triggerOverflow));
        assertFalse(outcome.committed);
        assertFalse(outcome.rolledBackCleanly, "Overflowing dual-slot restore must quarantine cleanly");
        assertEquals(2, live.stackSize, "Overflowing restore must not mutate or wrap stackSize negative");
    }

    @Test
    void dualRollbackRejectsDuplicateRefundAndExternalZeroing() {
        Item testItem = new Item();

        // 1. Clean short-take rollback restores exact pre-debit amount; duplicate refund is rejected.
        ItemStack live = new ItemStack(testItem, 10);
        IDualInputInventory inv = dualInventory(live);
        CenterPhase2Logic.DebitOperation debit4 = CenterHatchIO.createDualItemDebitOperation(null, inv, live, 4L);
        CenterPhase2Logic.DebitOperation shortTake = new CenterPhase2Logic.DebitOperation(
            new CenterPhase2Logic.TransactionalSlot() {

                @Override
                public long take(long amount) {
                    return 0L;
                }

                @Override
                public boolean restore(long amount) {
                    return true;
                }
            },
            1L);

        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterHatchIO
            .executeAtomicDebits(Arrays.asList(debit4, shortTake));
        assertFalse(outcome.committed);
        assertTrue(outcome.rolledBackCleanly, "Primary short-take rollback must restore dual slot cleanly");
        assertEquals(10, live.stackSize);

        assertFalse(
            CenterHatchIO.rollbackOperations(Collections.singletonList(debit4)),
            "Duplicate refund on already-restored dual slot must be rejected");
        assertEquals(10, live.stackSize, "Duplicate refund must not duplicate items");

        // 2. External zeroing after debit must fail rollback instead of false-passing with partial count.
        ItemStack zeroed = new ItemStack(testItem, 10);
        IDualInputInventory zeroedInv = dualInventory(zeroed);
        CenterPhase2Logic.DebitOperation debit4Zeroed = CenterHatchIO
            .createDualItemDebitOperation(null, zeroedInv, zeroed, 4L);
        CenterPhase2Logic.DebitOperation externalZeroShortTake = new CenterPhase2Logic.DebitOperation(
            new CenterPhase2Logic.TransactionalSlot() {

                @Override
                public long take(long amount) {
                    zeroed.stackSize = 0; // External actor wiped the remaining 6 items
                    return 0L;
                }

                @Override
                public boolean restore(long amount) {
                    return true;
                }
            },
            1L);

        CenterPhase2Logic.AtomicDebitOutcome zeroedOutcome = CenterHatchIO
            .executeAtomicDebits(Arrays.asList(debit4Zeroed, externalZeroShortTake));
        assertFalse(zeroedOutcome.committed);
        assertFalse(zeroedOutcome.rolledBackCleanly, "External zeroing must fail exact-remainder rollback check");
        assertEquals(0, zeroed.stackSize, "Rejected rollback must not fabricate items on externally zeroed stack");
    }

    @Test
    void primaryShortTakeAggregatesMultipleDebitsOnSameDualSlot() {
        Item testItem = new Item();
        ItemStack live = new ItemStack(testItem, 10);
        IDualInputInventory inv = dualInventory(live);

        CenterPhase2Logic.DebitOperation first = CenterHatchIO.createDualItemDebitOperation(null, inv, live, 3L);
        CenterPhase2Logic.DebitOperation second = new CenterPhase2Logic.DebitOperation(first.slot, 4L);
        CenterPhase2Logic.DebitOperation shortTake = new CenterPhase2Logic.DebitOperation(
            new CenterPhase2Logic.TransactionalSlot() {

                @Override
                public long take(long amount) {
                    return 0L;
                }

                @Override
                public boolean restore(long amount) {
                    return true;
                }
            },
            1L);

        CenterPhase2Logic.AtomicDebitOutcome outcome = CenterHatchIO
            .executeAtomicDebits(Arrays.asList(first, second, shortTake));
        assertFalse(outcome.committed);
        assertTrue(outcome.rolledBackCleanly, "Primary short-take must aggregate and restore dual slot cleanly");
        assertEquals(10, live.stackSize);
    }

    private static IDualInputInventory dualInventory(ItemStack... items) {
        return (IDualInputInventory) Proxy.newProxyInstance(
            IDualInputInventory.class.getClassLoader(),
            new Class<?>[] { IDualInputInventory.class },
            (proxy, method, args) -> {
                String name = method.getName();
                if ("getItemInputs".equals(name)) return items;
                if ("getFluidInputs".equals(name)) return new FluidStack[0];
                if ("isEmpty".equals(name)) return items.length == 0;
                if ("equals".equals(name)) return proxy == args[0];
                if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                if ("toString".equals(name)) return "TestDualInputInventory";
                return null;
            });
    }

    private static CenterPhase2Logic.TransactionalSlot slot(int idx, long[] balances, List<String> events,
        boolean failRestore, boolean throwRestore) {
        return new CenterPhase2Logic.TransactionalSlot() {

            @Override
            public long take(long amount) {
                events.add("take:" + idx);
                long taken = Math.min(balances[idx], amount);
                balances[idx] -= taken;
                return taken;
            }

            @Override
            public boolean restore(long amount) {
                if (throwRestore) {
                    events.add("restore:" + idx + ":throw");
                    throw new RuntimeException("Simulated restore throw at " + idx);
                }
                events.add("restore:" + idx);
                if (failRestore) return false;
                balances[idx] += amount;
                return true;
            }
        };
    }
}
