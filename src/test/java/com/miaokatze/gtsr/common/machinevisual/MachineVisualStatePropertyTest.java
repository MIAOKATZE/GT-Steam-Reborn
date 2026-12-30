// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machinevisual;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Random;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.minecraft.entity.player.EntityPlayerMP;

import com.sun.management.ThreadMXBean;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class MachineVisualStatePropertyTest {

    @Property(tries = 200)
    void lazyFramesMatchEagerWireBytesIncludingRawProgressRollback(@ForAll long seed) {
        Random random = new Random(seed);
        Capture capture = new Capture();
        MachineVisualState state = capture.state;
        assertNull(state.snapshot());
        long work = 0, lastAdvance = Long.MIN_VALUE, sentAt = Long.MIN_VALUE;
        int flags = 0, orientation = 0, duration = 400, progress = 0;
        long generation = 0, nonce = random.nextLong();
        for (int i = 0; i < 64; i++) {
            long tick = (long) i * 3;
            int nextFlags = random.nextInt(8) == 0 ? random.nextInt(16) : flags;
            int nextOrientation = random.nextInt(8) == 0 ? random.nextInt(96) : orientation;
            int nextDuration = random.nextInt(8) == 0 ? random.nextInt() : duration;
            int nextProgress = random.nextInt(4) == 0 ? random.nextInt() : progress + 1;
            boolean due = sentAt == Long.MIN_VALUE || tick - sentAt >= 20
                || flags != nextFlags
                || orientation != nextOrientation
                || duration != nextDuration
                || nextProgress < progress;
            if (due) sentAt = tick;
            flags = nextFlags;
            orientation = nextOrientation;
            duration = nextDuration;
            progress = nextProgress;
            capture.sent.clear();
            state.sample(null, tick, i, -i, 64, i + 3, 14700, orientation, flags, progress, duration, seed, ~seed);
            // A later successful advance must not leak into an already sampled frame.
            state.advanced(tick + 1);
            MachineVisualSnapshot actual = state.snapshot();
            if (i == 0) {
                generation = actual.generation;
                state.subscribe(null, capture.player, nonce);
            }
            assertSame(actual, state.snapshot());
            MachineVisualSnapshot expected = new MachineVisualSnapshot(
                i,
                -i,
                64,
                i + 3,
                14700,
                orientation,
                flags,
                Math.max(0, Math.min(progress, duration)),
                Math.max(0, duration),
                seed,
                0,
                generation,
                ~seed,
                i + 1L,
                tick,
                work,
                lastAdvance);
            sameBytes(expected, actual);
            assertEquals(due ? 1 : 0, capture.sent.size());
            if (due) sameBytes(expected.withNonce(nonce), capture.sent.get(capture.player));
            work++;
            lastAdvance = tick + 1;
        }
    }

    @Property(tries = 200)
    void lateSubscriptionKeepsHeartbeatAndPerConnectionNonce(@ForAll long nonce) {
        Capture capture = new Capture();
        MachineVisualState state = capture.state;
        state.subscribe(null, capture.player, nonce);
        assertTrue(capture.sent.isEmpty());
        for (int tick = 0; tick <= 13; tick++) sample(state, tick);
        state.subscribe(null, capture.player, nonce);
        MachineVisualSnapshot first = capture.sent.remove(capture.player);
        assertEquals(nonce, first.nonce);
        assertEquals(14, first.sequence);
        assertEquals(13, first.sampledTick);
        assertEquals(0, state.snapshot().nonce);
        state.subscribe(null, capture.player, ~nonce);
        assertEquals(~nonce, capture.sent.remove(capture.player).nonce);
        for (int tick = 14; tick < 20; tick++) sample(state, tick);
        assertTrue(capture.sent.isEmpty());
        sample(state, 20);
        assertEquals(~nonce, capture.sent.remove(capture.player).nonce);
        EntityPlayerMP old = capture.player;
        capture.player = allocate(EntityPlayerMP.class);
        state.subscribe(null, old, nonce);
        assertTrue(capture.sent.isEmpty());
        state.subscribe(null, capture.player, nonce);
        assertEquals(nonce, capture.sent.remove(capture.player).nonce);
        sample(state, 40);
        assertEquals(1, capture.sent.size());
        assertEquals(nonce, capture.sent.remove(capture.player).nonce);
        capture.player = old;
        sample(state, 60);
        assertTrue(capture.sent.isEmpty());
        state.subscribe(null, old, nonce);
        assertEquals(60, capture.sent.remove(old).sampledTick);
        assertEquals(13, first.sampledTick);
        Capture nextWorld = new Capture();
        sample(nextWorld.state, 60);
        assertNotEquals(first.generation, nextWorld.state.snapshot().generation);
    }

    @Example
    void emptyAudienceAllocatesZeroBytesAfterWarmup() {
        ThreadMXBean memory = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
        assertTrue(
            memory != null && memory.isThreadAllocatedMemorySupported() && memory.isThreadAllocatedMemoryEnabled());
        MachineVisualState state = new Capture().state;
        long thread = Thread.currentThread()
            .getId();
        for (int i = 0; i < 100_000; i++) sample(state, i);
        long best = Long.MAX_VALUE;
        for (int round = 1; round <= 4; round++) {
            long before = memory.getThreadAllocatedBytes(thread);
            for (int i = 0; i < 100_000; i++) sample(state, round * 100_000 + i);
            long after = memory.getThreadAllocatedBytes(thread);
            assertTrue(before >= 0 && after >= before);
            best = Math.min(best, after - before);
        }
        assertEquals(0, best);
        assertEquals(500_000, state.snapshot().sequence);
        assertEquals(499_999, state.snapshot().sampledTick);
    }

    private static void sample(MachineVisualState state, int tick) {
        state.sample(null, tick, 1, 2, 3, 4, 14700, 0, 7, tick, 500_000, 31, 79);
    }

    private static void sameBytes(MachineVisualSnapshot expected, MachineVisualSnapshot actual) {
        ByteBuf a = Unpooled.buffer(MachineVisualSnapshot.BYTES);
        ByteBuf b = Unpooled.buffer(MachineVisualSnapshot.BYTES);
        try {
            expected.write(a);
            actual.write(b);
            assertEquals(100, b.readableBytes());
            assertEquals(a, b);
        } finally {
            a.release();
            b.release();
        }
    }

    private static final class Capture {

        EntityPlayerMP player = allocate(EntityPlayerMP.class);
        final Map<EntityPlayerMP, MachineVisualSnapshot> sent = new IdentityHashMap<>();
        final MachineVisualState state = new MachineVisualState(
            (p, host) -> p == player,
            (p, frame) -> { assertNull(sent.put(p, frame), "Duplicate transmission to one connection"); });
    }
}
