// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.chunk.IChunkProvider;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.BaseSparseWorld;
import com.miaokatze.gtsr.ContractSupport;

/**
 * Regression tests for chunk-load OOM guard in {@link CriticalMachineState#bindHost(TileEntity)} and
 * {@link CriticalMachineState#markDirty()}.
 */
class CriticalMachineStateChunkLoadGuardTest {

    private static final class StubChunkWorld extends BaseSparseWorld {

        private IChunkProvider provider;

        @Override
        public IChunkProvider getChunkProvider() {
            return provider;
        }
    }

    private static final class CountingTileEntity extends TileEntity {

        final AtomicInteger markDirtyCalls = new AtomicInteger();

        @Override
        public void markDirty() {
            markDirtyCalls.incrementAndGet();
        }
    }

    private static StubChunkWorld createWorld(IChunkProvider provider) throws ReflectiveOperationException {
        StubChunkWorld world = (StubChunkWorld) ContractSupport.unsafe()
            .allocateInstance(StubChunkWorld.class);
        world.isRemote = false;
        world.provider = provider;
        return world;
    }

    private static IChunkProvider chunkProviderReturning(AtomicBoolean loaded) {
        return (IChunkProvider) Proxy.newProxyInstance(
            IChunkProvider.class.getClassLoader(),
            new Class<?>[] { IChunkProvider.class },
            (proxy, method, args) -> {
                if ("chunkExists".equals(method.getName()) || "func_73149_a".equals(method.getName())) {
                    return loaded.get();
                }
                Class<?> ret = method.getReturnType();
                if (ret == boolean.class) return false;
                if (ret == int.class) return 0;
                return null;
            });
    }

    private static boolean isReconciled(CriticalMachineState state) throws ReflectiveOperationException {
        Field f = CriticalMachineState.class.getDeclaredField("placementInvalidationsReconciled");
        f.setAccessible(true);
        return f.getBoolean(state);
    }

    @Test
    void bindHostAndMarkDirtySkipHostMarkDirtyWhenChunkNotLoaded() throws Exception {
        AtomicBoolean chunkLoaded = new AtomicBoolean(false);
        StubChunkWorld world = createWorld(chunkProviderReturning(chunkLoaded));

        CountingTileEntity host = new CountingTileEntity();
        host.setWorldObj(world);
        host.xCoord = 32;
        host.yCoord = 64;
        host.zCoord = 48;

        CriticalMachineState state = new CriticalMachineState();
        state.bindHost(host);

        assertEquals(0, host.markDirtyCalls.get(), "bindHost must not call host.markDirty() while chunk is unloaded");
        assertFalse(isReconciled(state), "reconcilePlacementInvalidations must be deferred while unloaded");

        state.markDirty();
        assertEquals(0, host.markDirtyCalls.get(), "markDirty must not call host.markDirty() while chunk is unloaded");

        chunkLoaded.set(true);
        state.markDirty();
        assertEquals(1, host.markDirtyCalls.get(), "markDirty must forward to host.markDirty() once chunk is loaded");
    }

    @Test
    void bindHostAndMarkDirtyHandleNullChunkProviderWithoutNpe() throws Exception {
        StubChunkWorld world = createWorld(null);

        CountingTileEntity host = new CountingTileEntity();
        host.setWorldObj(world);
        host.xCoord = 16;
        host.yCoord = 64;
        host.zCoord = 16;

        CriticalMachineState state = new CriticalMachineState();
        assertDoesNotThrow(() -> state.bindHost(host));
        assertDoesNotThrow(state::markDirty);
        assertEquals(0, host.markDirtyCalls.get(), "null chunkProvider must not invoke host.markDirty()");
    }

    @Test
    void markDirtyForwardsWhenWorldIsNull() {
        CountingTileEntity host = new CountingTileEntity();
        CriticalMachineState state = new CriticalMachineState();
        state.bindHost(host);
        state.markDirty();
        assertEquals(1, host.markDirtyCalls.get(), "detached host with worldObj == null should still markDirty");
    }
}
