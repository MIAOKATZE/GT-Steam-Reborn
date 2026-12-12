// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.tick;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.get;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.AbstractList;
import java.util.Set;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.chunk.Chunk;

import com.miaokatze.gtsr.BaseSparseWorld;
import com.miaokatze.gtsr.common.blocks.TileRunawaySingularity;
import com.miaokatze.gtsr.common.blocks.TileSpacetimeSingularity;
import com.miaokatze.gtsr.common.dimension.prosperity.altar.TileSpacetimeAltar;

class SingularityFxIndexPropertyTest {

    @Property(tries = 200)
    void noWorldScanAcrossPauseReplacementAndDisconnect(@ForAll int x, @ForAll int z,
        @ForAll @IntRange(min = 0, max = 255) int y, @ForAll boolean unload) throws Exception {
        SingularityClientFXHandler handler = new SingularityClientFXHandler();
        FxWorld first = world(), second = world();
        handler.tick(first, null, false);
        assertEquals(0, first.lookups);
        LegacyTile old = bind(first, x, y, z);
        old.validate();
        first.loaded = false;
        handler.tick(first, null, false);
        assertEquals(0, first.chunk.reads);
        assertSeen(handler);
        first.loaded = true;
        handler.tick(first, null, false);
        assertSeen(handler);
        first.chunk.tile = old;
        handler.tick(first, null, false);
        assertSeen(handler, old);
        assertEquals(2, first.chunk.reads);
        old.onChunkUnload();
        assertEquals(0, SingularityFxIndex.snapshot(first).length);
        assertTrue(old.canUpdate());
        handler.tick(first, null, false);
        assertSeen(handler, old);
        LegacyTile next = bind(first, x, y, z);
        first.chunk.tile = next;
        handler.tick(first, null, true);
        assertSeen(handler, old);
        handler.tick(first, null, false);
        assertSeen(handler, next);
        if (unload) old.onChunkUnload();
        else old.invalidate();
        handler.tick(first, null, false);
        assertSeen(handler, next);
        LegacyTile other = bind(second, x, y, z);
        second.chunk.tile = other;
        handler.tick(second, null, true);
        assertSeen(handler);
        handler.tick(second, null, false);
        assertSeen(handler, other);
        handler.tick(null, null, true);
        assertSeen(handler);
        next.invalidate();
        other.onChunkUnload();
        assertEquals(0, SingularityFxIndex.snapshot(first).length);
        assertEquals(0, SingularityFxIndex.snapshot(second).length);
    }

    @Property(tries = 200)
    void reentrantReplacementWaitsForNextFrame(@ForAll int x, @ForAll int z) throws Exception {
        FxWorld world = world();
        LegacyTile old = bind(world, x, 80, z);
        world.chunk.tile = old;
        SingularityClientFXHandler handler = new SingularityClientFXHandler();
        handler.tick(world, null, false);
        assertSeen(handler, old);
        TileRunawaySingularity[] frame = SingularityFxIndex.snapshot(world);
        assertSame(frame, SingularityFxIndex.snapshot(world));
        world.chunk.onRead = () -> {
            old.invalidate();
            world.chunk.tile = bind(world, x, 80, z);
        };
        handler.tick(world, null, false);
        assertSeen(handler);
        assertSame(old, frame[0]);
        handler.tick(world, null, false);
        assertSeen(handler, world.chunk.tile);
        world.chunk.tile.onChunkUnload();
        handler.tick(world, null, false);
        assertSeen(handler);
        int checks = world.lookups;
        handler.tick(world, null, false);
        assertEquals(checks, world.lookups);
    }

    @Property(tries = 200)
    void firstClientUpdateRepairsMissingValidation(@ForAll int x, @ForAll boolean altar) throws Exception {
        FxWorld world = world();
        TileRunawaySingularity tile = altar ? new TileSpacetimeAltar() : new TileSpacetimeSingularity();
        tile.xCoord = x;
        tile.validate();
        assertEquals(0, SingularityFxIndex.snapshot(world).length);
        tile.setWorldObj(world);
        tile.updateEntity();
        tile.updateEntity();
        assertEquals(1, SingularityFxIndex.snapshot(world).length);
        assertSame(tile, SingularityFxIndex.snapshot(world)[0]);
        world.chunk.tile = tile;
        SingularityClientFXHandler handler = new SingularityClientFXHandler();
        handler.tick(world, null, false);
        assertEquals(altar ? 1 : 0, world.lookups);
        assertEquals(altar ? 1 : 0, world.chunk.reads);
        if (altar) assertSeen(handler, tile);
        else assertSeen(handler);
        tile.onChunkUnload();
        assertEquals(0, SingularityFxIndex.snapshot(world).length);
        tile.validate();
        assertSame(tile, SingularityFxIndex.snapshot(world)[0]);
        tile.invalidate();
        assertEquals(0, SingularityFxIndex.snapshot(world).length);
        handler.tick(world, null, false);
        assertSeen(handler);
    }

    @Property(tries = 200)
    void dormantCalibrationDoesNoChunkLookupsBeforeOrAfterVisibility(@ForAll int x, @ForAll int z,
        @ForAll @IntRange(min = 1, max = 80) int idleTicks, @ForAll boolean active) throws Exception {
        FxWorld world = world();
        TileSpacetimeSingularity tile = new TileSpacetimeSingularity();
        tile.setWorldObj(world);
        tile.xCoord = x;
        tile.yCoord = 72;
        tile.zCoord = z;
        world.chunk.tile = tile;
        tile.validate();
        SingularityClientFXHandler handler = new SingularityClientFXHandler();
        for (int i = 0; i < idleTicks; i++) handler.tick(world, null, false);
        assertSeen(handler);
        assertEquals(0, world.lookups);
        assertEquals(0, world.chunk.reads);

        NBTTagCompound packet = new NBTTagCompound();
        packet.setInteger("x", x);
        packet.setInteger("y", 72);
        packet.setInteger("z", z);
        packet.setBoolean("calibrationVisible", true);
        packet.setBoolean("calibrationActive", active);
        packet.setInteger("calibrationPreheat", idleTicks);
        tile.readFromNBT(packet);
        handler.tick(world, null, false);
        assertSeen(handler, tile);
        assertEquals(1, world.lookups);
        assertEquals(1, world.chunk.reads);

        tile.shutdown();
        for (int i = 0; i < idleTicks; i++) handler.tick(world, null, false);
        assertSeen(handler);
        assertEquals(1, world.lookups);
        assertEquals(1, world.chunk.reads);
        tile.invalidate();
        assertEquals(0, SingularityFxIndex.snapshot(world).length);
    }

    private static FxWorld world() throws Exception {
        FxWorld world = allocate(FxWorld.class);
        world.chunk = allocate(FxChunk.class);
        world.loaded = world.isRemote = true;
        world.loadedTileEntityList = new AbstractList<TileEntity>() {

            @Override
            public TileEntity get(int index) {
                throw new AssertionError("Unexpected global tile read");
            }

            @Override
            public int size() {
                throw new AssertionError("Unexpected global tile count");
            }
        };
        return world;
    }

    private static LegacyTile bind(FxWorld world, int x, int y, int z) {
        LegacyTile tile = new LegacyTile();
        tile.setWorldObj(world);
        tile.xCoord = x;
        tile.yCoord = y;
        tile.zCoord = z;
        tile.validate();
        return tile;
    }

    private static void assertSeen(SingularityClientFXHandler handler, TileEntity... expected) throws Exception {
        Set<?> seen = (Set<?>) get(handler, "lastSeen");
        assertEquals(expected.length, seen.size());
        for (TileEntity tile : expected) assertTrue(seen.contains(tile));
        assertEquals(seen, get(handler, "current"));
    }

    private static final class LegacyTile extends TileRunawaySingularity {

        @Override
        public boolean usesLegacyVisual() {
            return true;
        }
    }

    private static final class FxWorld extends BaseSparseWorld {

        FxChunk chunk;
        int lookups;
        boolean loaded;

        @Override
        public boolean blockExists(int x, int y, int z) {
            lookups++;
            return loaded;
        }

        @Override
        public Chunk getChunkFromBlockCoords(int x, int z) {
            assertTrue(loaded);
            return chunk;
        }
    }

    private static final class FxChunk extends Chunk {

        TileEntity tile;
        Runnable onRead;
        int reads;

        private FxChunk() {
            super(null, 0, 0);
        }

        @Override
        public TileEntity getTileEntityUnsafe(int x, int y, int z) {
            reads++;
            if (onRead != null) {
                Runnable action = onRead;
                onRead = null;
                action.run();
            }
            if (tile != null) {
                assertEquals(tile.xCoord & 15, x);
                assertEquals(tile.yCoord, y);
                assertEquals(tile.zCoord & 15, z);
            }
            return tile;
        }
    }
}
