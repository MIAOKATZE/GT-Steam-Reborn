// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.structure;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import net.minecraft.world.World;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

/**
 * Chunk-indexed, zero-polling structure change notification for reviewed multiblocks.
 *
 * <p>
 * GT5U's {@code RunnableMachineUpdate} BFS only propagates through GT machine blocks, so decorative
 * blocks (e.g. Chisel) sever update delivery between hatches and the controller. Registering each
 * loaded reviewed controller's world AABB by chunk lets block/TE mutations wake the controller via
 * native {@code onMachineBlockUpdate()} without steady-state polling.
 */
public final class ReviewedStructureClaims {

    private static final String GTSR_PACKAGE_PREFIX = "com.miaokatze.gtsr.";
    private static final Map<World, SpatialIndex<IGregTechTileEntity>> WORLDS = new WeakHashMap<>();
    private static volatile boolean anyTracked;

    private ReviewedStructureClaims() {}

    public static void syncController(IGregTechTileEntity tile) {
        if (tile == null) return;
        World world = tile.getWorld();
        if (world == null || world.isRemote) return;
        int x = tile.getXCoord(), y = tile.getYCoord(), z = tile.getZCoord();
        if (tile.isDead() || tile.isInvalidTileEntity()) {
            untrack(world, x, y, z);
            return;
        }
        IMetaTileEntity mte = tile.getMetaTileEntity();
        if (mte instanceof com.miaokatze.gtsr.common.machine.MTECriticalMachine
            || !(mte instanceof MTEEnhancedMultiBlockBase<?>multi)
            || !mte.getClass()
                .getName()
                .startsWith(GTSR_PACKAGE_PREFIX)) {
            untrack(world, x, y, z);
            return;
        }
        IStructureDefinition<?> definition = multi.getStructureDefinition();
        if (!(definition instanceof ReviewedStructure<?>reviewed)) {
            untrack(world, x, y, z);
            return;
        }
        ExtendedFacing facing = multi.getExtendedFacing();
        if (facing == null) facing = ExtendedFacing.of(tile.getFrontFacing());
        int[] bounds = reviewed.worldBounds(x, y, z, facing);
        SpatialIndex<IGregTechTileEntity> index = WORLDS.computeIfAbsent(world, w -> new SpatialIndex<>());
        index.track(x, y, z, bounds, tile);
        anyTracked = true;
    }

    public static void untrack(World world, int x, int y, int z) {
        if (!anyTracked || world == null || world.isRemote) return;
        SpatialIndex<IGregTechTileEntity> index = WORLDS.get(world);
        if (index == null) return;
        index.untrack(x, y, z);
        if (index.isEmpty()) {
            WORLDS.remove(world);
            refreshAnyTracked();
        }
    }

    public static void onBlockChanged(World world, int x, int y, int z) {
        if (!anyTracked || world == null || world.isRemote) return;
        SpatialIndex<IGregTechTileEntity> index = WORLDS.get(world);
        if (index == null || index.isEmpty()) return;
        index.notifyAt(x, y, z, tile -> {
            if (tile.isDead() || tile.isInvalidTileEntity() || tile.getWorld() != world) return;
            tile.onMachineBlockUpdate();
        });
        if (index.isEmpty()) {
            WORLDS.remove(world);
            refreshAnyTracked();
        }
    }

    public static void unload(World world) {
        if (world == null) return;
        if (WORLDS.remove(world) != null) refreshAnyTracked();
    }

    private static void refreshAnyTracked() {
        boolean active = false;
        for (SpatialIndex<?> index : WORLDS.values()) {
            if (!index.isEmpty()) {
                active = true;
                break;
            }
        }
        anyTracked = active;
    }

    /** Pure-Java chunk-indexed AABB tracker testable without loading MC/GT classes. */
    static final class SpatialIndex<T> {

        private final Map<CoordKey, Entry<T>> entries = new HashMap<>();
        private final Long2ObjectOpenHashMap<Entry<T>[]> chunks = new Long2ObjectOpenHashMap<>();

        boolean isEmpty() {
            return entries.isEmpty();
        }

        int trackedCount() {
            return entries.size();
        }

        int chunkCount() {
            return chunks.size();
        }

        void track(int x, int y, int z, int[] bounds, T target) {
            CoordKey key = new CoordKey(x, y, z);
            Entry<T> existing = entries.get(key);
            if (existing != null && existing.matches(bounds, target)) return;
            if (existing != null) removeFromChunks(existing);
            Entry<T> entry = new Entry<>(key, bounds, target);
            entries.put(key, entry);
            addToChunks(entry);
        }

        void untrack(int x, int y, int z) {
            Entry<T> removed = entries.remove(new CoordKey(x, y, z));
            if (removed != null) removeFromChunks(removed);
        }

        void notifyAt(int x, int y, int z, Consumer<T> callback) {
            Entry<T>[] bucket = chunks.get(chunkKey(x >> 4, z >> 4));
            if (bucket == null) return;
            List<CoordKey> stale = null;
            for (Entry<T> entry : bucket) {
                if (entry.isSelf(x, y, z) || !entry.contains(x, y, z)) continue;
                T target = entry.ref.get();
                if (target == null) {
                    if (stale == null) stale = new ArrayList<>(2);
                    stale.add(entry.key);
                    continue;
                }
                callback.accept(target);
            }
            if (stale != null) {
                for (CoordKey key : stale) {
                    Entry<T> removed = entries.remove(key);
                    if (removed != null) removeFromChunks(removed);
                }
            }
        }

        private void addToChunks(Entry<T> entry) {
            int minCx = entry.minX >> 4, maxCx = entry.maxX >> 4;
            int minCz = entry.minZ >> 4, maxCz = entry.maxZ >> 4;
            for (int cx = minCx; cx <= maxCx; cx++) {
                for (int cz = minCz; cz <= maxCz; cz++) {
                    long ck = chunkKey(cx, cz);
                    Entry<T>[] existing = chunks.get(ck);
                    if (existing == null) {
                        @SuppressWarnings("unchecked")
                        Entry<T>[] fresh = (Entry<T>[]) new Entry<?>[] { entry };
                        chunks.put(ck, fresh);
                    } else {
                        Entry<T>[] copy = Arrays.copyOf(existing, existing.length + 1);
                        copy[existing.length] = entry;
                        chunks.put(ck, copy);
                    }
                }
            }
        }

        private void removeFromChunks(Entry<T> entry) {
            int minCx = entry.minX >> 4, maxCx = entry.maxX >> 4;
            int minCz = entry.minZ >> 4, maxCz = entry.maxZ >> 4;
            for (int cx = minCx; cx <= maxCx; cx++) {
                for (int cz = minCz; cz <= maxCz; cz++) {
                    long ck = chunkKey(cx, cz);
                    Entry<T>[] existing = chunks.get(ck);
                    if (existing == null) continue;
                    int match = -1;
                    for (int i = 0; i < existing.length; i++) {
                        if (existing[i] == entry) {
                            match = i;
                            break;
                        }
                    }
                    if (match < 0) continue;
                    if (existing.length == 1) {
                        chunks.remove(ck);
                    } else {
                        @SuppressWarnings("unchecked")
                        Entry<T>[] shrunk = (Entry<T>[]) new Entry<?>[existing.length - 1];
                        System.arraycopy(existing, 0, shrunk, 0, match);
                        System.arraycopy(existing, match + 1, shrunk, match, existing.length - match - 1);
                        chunks.put(ck, shrunk);
                    }
                }
            }
        }

        private static long chunkKey(int cx, int cz) {
            return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
        }

        private static final class Entry<T> {

            final CoordKey key;
            final int minX, maxX, minY, maxY, minZ, maxZ;
            final WeakReference<T> ref;

            Entry(CoordKey key, int[] bounds, T target) {
                this.key = key;
                this.minX = bounds[0];
                this.maxX = bounds[1];
                this.minY = bounds[2];
                this.maxY = bounds[3];
                this.minZ = bounds[4];
                this.maxZ = bounds[5];
                this.ref = new WeakReference<>(target);
            }

            boolean matches(int[] bounds, T target) {
                return ref.get() == target && minX == bounds[0]
                    && maxX == bounds[1]
                    && minY == bounds[2]
                    && maxY == bounds[3]
                    && minZ == bounds[4]
                    && maxZ == bounds[5];
            }

            boolean isSelf(int x, int y, int z) {
                return key.x == x && key.y == y && key.z == z;
            }

            boolean contains(int x, int y, int z) {
                return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
            }
        }

        private static final class CoordKey {

            final int x, y, z;

            CoordKey(int x, int y, int z) {
                this.x = x;
                this.y = y;
                this.z = z;
            }

            @Override
            public boolean equals(Object other) {
                if (this == other) return true;
                if (!(other instanceof CoordKey that)) return false;
                return x == that.x && y == that.y && z == that.z;
            }

            @Override
            public int hashCode() {
                int h = x;
                h = 31 * h + y;
                h = 31 * h + z;
                return h;
            }
        }
    }
}
