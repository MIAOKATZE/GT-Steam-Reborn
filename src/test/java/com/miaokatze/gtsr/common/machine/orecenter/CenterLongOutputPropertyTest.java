// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.ContractSupport.method;
import static com.miaokatze.gtsr.ContractSupport.set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.math.BigInteger;
import java.util.Collections;
import java.util.List;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import com.miaokatze.gtsr.common.machine.orecenter.CenterPlanner.Batch;
import com.miaokatze.gtsr.common.machine.orecenter.CenterPlanner.Session;

class CenterLongOutputPropertyTest {

    private static final long MAX = Integer.MAX_VALUE;
    private static final long CAPACITY = CenterPlanner.MAX_OUTPUTS * MAX;

    // Supply the post-recipe root counters only. The real session aggregates, bills, slices and publishes the batch.
    private static Session session(int roots) throws Exception {
        Session plan = CenterPlanner
            .start(Collections.emptyList(), new ItemStack[0], new FluidStack[0], new int[0], 0, 1, 32, 32, 0, 0);
        set(plan, "proposedRoots", roots);
        set(plan, "rootPaid", roots);
        set(plan, "weightedTicks", 20.0 * roots);
        return plan;
    }

    private static ItemStack tagged(Item item, int marker) {
        ItemStack stack = new ItemStack(item, 1, 7);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("marker", marker);
        stack.setTagCompound(tag);
        return stack;
    }

    private static void send(Session plan, ItemStack stack, long amount) throws Exception {
        method(Session.class, "send", ItemStack.class, long.class, boolean.class).invoke(plan, stack, amount, false);
    }

    private static Batch finish(Session plan, int budget) {
        int attempts = 0;
        while (!plan.advanceUntil(budget, Long.MAX_VALUE)) {
            assertTrue(++attempts < CenterModule.values().length + 2 * CenterPlanner.MAX_OUTPUTS + 8);
            assertNull(plan.batch());
            assertFalse(plan.advanceUntil(0, Long.MAX_VALUE));
            assertNull(plan.batch());
            assertFalse(plan.advanceUntil(budget, System.nanoTime()));
            assertNull(plan.batch());
        }
        Batch result = plan.batch();
        assertNotNull(result);
        assertTrue(plan.advanceUntil(0, Long.MAX_VALUE));
        assertSame(result, plan.batch());
        return result;
    }

    @Property(tries = 200)
    void partialFinalizationPreservesLongAmountsAndSeparateIdentities(@ForAll @IntRange(min = 1, max = 7) int full,
        @ForAll @IntRange(min = 0) int tail, @ForAll @IntRange(min = 1, max = 64) int limit,
        @ForAll @IntRange(min = 1, max = 5) int budget) throws Exception {
        long total = full * MAX + tail;
        Item item = new Item().setMaxStackSize(limit);
        ItemStack first = tagged(item, 1);
        ItemStack second = tagged(item, 2);
        Session plan = session(1);
        send(plan, first, MAX - 1);
        send(plan, second, MAX + 1);
        send(plan, first.copy(), total - MAX + 1);
        long bonus = Math.min(MAX + 1, total / 2);
        method(Session.class, "addBonus", ItemStack.class, long.class).invoke(plan, first, bonus);
        Batch batch = finish(plan, budget);
        assertEquals(2, batch.distinctOutputs);
        assertEquals(ceil(total, limit) + ceil(MAX + 1, limit), batch.requiredItemSlots);
        int split = (int) ceil(total, Integer.MAX_VALUE);
        assertEquals(split + 2, batch.outputs.size());
        checkChunks(first, total, batch.outputs.subList(0, split));
        checkChunks(second, MAX + 1, batch.outputs.subList(split, batch.outputs.size()));
        checkChunks(first, bonus, batch.bonuses);
        assertEquals(1, first.stackSize);
        assertEquals(1, second.stackSize);
        batch.outputs.get(0)
            .getTagCompound()
            .setInteger("marker", 0);
        assertEquals(
            1,
            first.getTagCompound()
                .getInteger("marker"));
        assertEquals(
            1,
            batch.bonuses.get(0)
                .getTagCompound()
                .getInteger("marker"));
    }

    private static void checkChunks(ItemStack source, long amount, List<ItemStack> chunks) {
        assertEquals(ceil(amount, Integer.MAX_VALUE), chunks.size());
        long left = amount;
        for (ItemStack chunk : chunks) {
            assertNotSame(source, chunk);
            assertNotSame(source.getTagCompound(), chunk.getTagCompound());
            assertSame(source.getItem(), chunk.getItem());
            assertEquals(source.getItemDamage(), chunk.getItemDamage());
            assertEquals(source.getTagCompound(), chunk.getTagCompound());
            assertEquals(Math.min(MAX, left), (long) chunk.stackSize);
            left -= chunk.stackSize;
        }
        assertEquals(0L, left);
    }

    @Example
    void exactChunkBudgetStillPublishesTheEntireBatch() throws Exception {
        Session plan = session(1);
        ItemStack source = tagged(new Item(), 1);
        send(plan, source, CAPACITY - 1);
        send(plan, source, 1);
        Batch batch = finish(plan, 32);
        assertEquals(CenterPlanner.MAX_OUTPUTS, batch.outputs.size());
        checkChunks(source, CAPACITY, batch.outputs);
        assertEquals(0, plan.smallerRootLimit());
    }

    @Property(tries = 200)
    void overflowingBatchNeverPublishesAndRetryOnlyIncludesAcceptedRoots(
        @ForAll @IntRange(min = 2, max = 240) int roots, @ForAll @IntRange(min = 1, max = 4096) int extra)
        throws Exception {
        long perRoot = CAPACITY / roots + extra;
        ItemStack source = tagged(new Item(), 1);
        Session rejected = session(roots);
        send(rejected, source, perRoot * (roots - 1));
        send(rejected, source, perRoot);
        assertTrue(rejected.advanceUntil(Integer.MAX_VALUE, Long.MAX_VALUE));
        assertNull(rejected.batch());
        int accepted = rejected.smallerRootLimit();
        assertEquals(roots / 2, accepted);
        Session retry = session(accepted);
        send(retry, source, accepted * perRoot);
        Batch result = finish(retry, 64);
        assertEquals(accepted, result.roots);
        checkChunks(source, accepted * perRoot, result.outputs);
        assertTrue(rejected.advanceUntil(Integer.MAX_VALUE, Long.MAX_VALUE));
        assertNull(rejected.batch());
        assertEquals(1, source.stackSize);
    }

    @Property(tries = 200)
    void slotAndChunkCountsNeverWrap(@ForAll long raw, @ForAll @IntRange(min = 1) int limit) throws Exception {
        var slots = method(Session.class, "slots", long.class, int.class);
        var chunks = method(Session.class, "chunks", long.class);
        for (long n : new long[] { 0, MAX, MAX + 1, CAPACITY, CAPACITY + 1, Long.MAX_VALUE, raw & Long.MAX_VALUE }) {
            assertEquals(ceil(n, limit), (long) slots.invoke(null, n, limit));
            assertEquals(ceil(n, Integer.MAX_VALUE), (long) chunks.invoke(null, n));
        }
    }

    private static long ceil(long n, int divisor) {
        return BigInteger.valueOf(n)
            .add(BigInteger.valueOf(divisor - 1L))
            .divide(BigInteger.valueOf(divisor))
            .longValueExact();
    }

    // Native locked tanks require CenterRecoveryTransactionFixture. Check the controller's null path without FML.
    @Example
    void failedFluidStagingReturnsBeforeAnyDebitPublicationOrBufferClear() throws Exception {
        ClassNode controller = new ClassNode();
        try (InputStream in = getClass().getResourceAsStream("MTEMineralIntegrationCenter.class")) {
            assertNotNull(in);
            new ClassReader(in).accept(controller, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        checkGuard(controller, "commit", Opcodes.IRETURN, "buildAtomicDebits", "ok");
        checkGuard(controller, "ejectBatch", Opcodes.RETURN, "commit", "clear", "commit", "clear");
    }

    private static void checkGuard(ClassNode owner, String name, int exit, String... effects) {
        MethodNode target = owner.methods.stream()
            .filter(m -> name.equals(m.name))
            .findFirst()
            .get();
        int rejected = -1, seen = 0;
        for (AbstractInsnNode insn : target.instructions.toArray()) {
            if (!(insn instanceof MethodInsnNode call)) continue;
            if (call.owner.equals(owner.name) && call.name.equals("stageFluidOutputs")) {
                AbstractInsnNode branch = call.getNext();
                while (branch.getOpcode() != Opcodes.IFNONNULL) {
                    assertTrue(branch.getOpcode() == Opcodes.ASTORE || branch.getOpcode() == Opcodes.ALOAD);
                    branch = branch.getNext();
                }
                AbstractInsnNode last = ((JumpInsnNode) branch).label.getPrevious();
                assertEquals(exit, last.getOpcode());
                if (exit == Opcodes.IRETURN) assertEquals(
                    Opcodes.ICONST_0,
                    last.getPrevious()
                        .getOpcode());
                rejected = target.instructions.indexOf(last);
            }
            for (String effect : effects) if (effect.equals(call.name)) {
                assertTrue(rejected >= 0 && target.instructions.indexOf(insn) > rejected, name + "." + effect);
                assertEquals(effects[seen++], call.name);
                break;
            }
        }
        assertEquals(effects.length, seen);
    }
}
