// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.tick;

import java.lang.ref.WeakReference;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import net.minecraft.world.World;

import com.miaokatze.gtsr.common.blocks.TileRunawaySingularity;

/** Tiles own their client-world index. Neither side of the lookup table keeps a disconnected world alive. */
public final class SingularityFxIndex {

    private static final Map<World, WeakReference<SingularityFxIndex>> WORLDS = new WeakHashMap<>();
    private static final TileRunawaySingularity[] EMPTY = new TileRunawaySingularity[0];

    private final World world;
    private final Set<TileRunawaySingularity> tiles = new LinkedHashSet<>();
    private TileRunawaySingularity[] frame;

    private SingularityFxIndex(World world) {
        this.world = world;
    }

    public boolean owns(World world) {
        return this.world == world;
    }

    private static SingularityFxIndex find(World world) {
        WeakReference<SingularityFxIndex> ref = WORLDS.get(world);
        return ref == null ? null : ref.get();
    }

    public static synchronized SingularityFxIndex attach(TileRunawaySingularity tile) {
        World world = tile.getWorldObj();
        SingularityFxIndex index = find(world);
        if (index == null) {
            index = new SingularityFxIndex(world);
            WORLDS.put(world, new WeakReference<>(index));
        }
        if (index.tiles.add(tile)) index.frame = null;
        return index;
    }

    public void detach(TileRunawaySingularity tile) {
        synchronized (SingularityFxIndex.class) {
            if (tiles.remove(tile)) frame = null;
            if (tiles.isEmpty()) WORLDS.remove(world);
        }
    }

    /** Reentrant tile events invalidate the next frame without changing the array currently being rendered. */
    static synchronized TileRunawaySingularity[] snapshot(World world) {
        SingularityFxIndex index = find(world);
        if (index == null) return EMPTY;
        if (index.frame == null) index.frame = index.tiles.toArray(EMPTY);
        return index.frame;
    }
}
