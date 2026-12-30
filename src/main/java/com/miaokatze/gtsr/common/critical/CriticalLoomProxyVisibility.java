// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import net.minecraft.block.Block;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

/** Only section capture crosses threads. A requested mask and an installed omission have different lifetimes. */
public final class CriticalLoomProxyVisibility {

    private static final Map<World, Index> WORLDS = new WeakHashMap<>();
    private static final Map<TileEntityCriticalRenderAnchor, Registration> ANCHORS = new WeakHashMap<>();
    private static final Map<String, List<CriticalGeometry.Voxel>> PROXIES = new HashMap<>();
    private static final ThreadLocal<Build> BUILD = new ThreadLocal<>();
    private static volatile int sections;
    private static volatile int pendingSections;
    // Never shrink while a deferred build can still be using an older section snapshot.
    private static volatile int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
    private static volatile int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

    private CriticalLoomProxyVisibility() {}

    private static final class Index {

        final Long2IntOpenHashMap anchors = new Long2IntOpenHashMap();
        // A pre-registration terrain upload must not acknowledge the first build containing the TESR.
        final Set<Long> firstBuilds = new java.util.LinkedHashSet<>();
        final Map<Long, Map<Long, Cell>> requested = new HashMap<>();
        final Map<Long, Build> installed = new HashMap<>();
        final Map<Object, Long> keys = new java.util.IdentityHashMap<>();
        final Set<Group> held = new HashSet<>();
        final Set<Long> pending = new java.util.LinkedHashSet<>();
        final Set<Long> staticRetries = new HashSet<>();

        void queueAnchor(long key) {
            if (firstBuilds.add(key)) pendingSections++;
        }

        void acknowledge(long key) {
            if (pending.remove(key)) pendingSections--;
        }
    }

    /** Identity is the mask generation. A withdrawal and re-entry never share a Group. */
    private static final class Group {

        final Set<Cell> hidden = new HashSet<>();
        final Set<Long> waiting = new HashSet<>();
        final net.minecraft.util.AxisAlignedBB bounds = net.minecraft.util.AxisAlignedBB.getBoundingBox(
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Integer.MIN_VALUE,
            Integer.MIN_VALUE,
            Integer.MIN_VALUE);
        int required;
        long drawn = Long.MIN_VALUE;
    }

    public static final class Cell {

        public final int x, y, z;
        public final CriticalGeometry.Voxel voxel;
        private final Group group;

        private Cell(int x, int y, int z, CriticalGeometry.Voxel voxel, Group group) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.voxel = voxel;
            this.group = group;
        }
    }

    public static final class Build {

        private final WeakReference<World> world;
        private final long key;
        private final Map<Long, Cell> mask;
        private final Set<Cell> hidden = new HashSet<>();
        private Object section;

        private Build(World world, long key, Map<Long, Cell> mask) {
            this.world = new WeakReference<>(world);
            this.key = key;
            this.mask = new HashMap<>(mask);
        }
    }

    public static boolean hasOwners() {
        return sections != 0;
    }

    public static boolean needsSectionUpdate() {
        return pendingSections != 0;
    }

    /** Client thread. Section coordinates, including the case where the renderer was recreated after the TE. */
    public static void sectionAdded(World world, int x, int y, int z) {
        if (ANCHORS.isEmpty()) return;
        synchronized (CriticalLoomProxyVisibility.class) {
            Index index = WORLDS.get(world);
            long key = sectionKey(x << 4, y << 4, z << 4);
            if (index == null) return;
            if (index.anchors.containsKey(key)) index.queueAnchor(key);
            // A reloaded renderer may still need the off-screen half of an already admitted group.
            if (mayOwn(x << 4, y << 4, z << 4) && index.requested.containsKey(key) && index.pending.add(key))
                pendingSections++;
        }
    }

    public static boolean mayOwn(int x, int y, int z) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    public static synchronized Build capture(World world, int x, int y, int z) {
        Index index = WORLDS.get(world);
        if (index == null) return null;
        long key = sectionKey(x, y, z);
        Map<Long, Cell> mask = index.requested.get(key);
        if (mask == null && !index.installed.containsKey(key)) return null;
        return new Build(world, key, mask == null ? Collections.emptyMap() : mask);
    }

    public static synchronized void cancelled(Build build) {
        World world = build.world.get();
        Index index = WORLDS.get(world);
        if (index != null && (index.requested.containsKey(build.key) || index.installed.containsKey(build.key)))
            redraw(world, build.key);
    }

    public static void beginBuild(Build build) {
        BUILD.set(build);
    }

    public static void endBuild() {
        BUILD.remove();
    }

    public static boolean animated(World world, int x, int y, int z, Block block, int metadata) {
        return lookup(world, x, y, z, block, metadata, false);
    }

    public static boolean suppress(World world, int x, int y, int z, Block block, int metadata) {
        return lookup(world, x, y, z, block, metadata, true);
    }

    private static boolean lookup(World world, int x, int y, int z, Block block, int metadata, boolean hide) {
        Build build = BUILD.get();
        if (build == null || build.world.get() != world) return false;
        Cell cell = build.mask.get(CriticalGeometry.Voxel.positionKey(x, y, z));
        if (cell == null || cell.voxel.block != block || cell.voxel.metadata != metadata) return false;
        if (hide) {
            if (sectionKey(x, y, z) != build.key) return false;
            build.hidden.add(cell);
        }
        return true;
    }

    private static void retire(Index index, long key) {
        Build old = index.installed.remove(key);
        if (old == null) return;
        index.keys.remove(old.section);
        for (Cell cell : old.hidden) {
            cell.group.hidden.remove(cell);
            if (cell.group.hidden.isEmpty()) index.held.remove(cell.group);
        }
        for (Cell cell : old.mask.values()) cell.group.waiting.add(key);
        sections--;
    }

    public static synchronized void installed(Build build, Object section) {
        World world = build.world.get();
        Index index = WORLDS.get(world);
        if (index == null) return;
        retire(index, build.key);
        index.acknowledge(build.key);
        index.staticRetries.remove(build.key);
        if (build.mask.isEmpty()) {
            if (index.requested.containsKey(build.key)) redraw(world, build.key);
            return;
        }
        build.section = section;
        index.installed.put(build.key, build);
        index.keys.put(section, build.key);
        sections++;
        for (Cell cell : build.hidden) {
            cell.group.hidden.add(cell);
            index.held.add(cell.group);
        }
        for (Cell cell : build.mask.values()) cell.group.waiting.remove(build.key);
        if (!build.mask.equals(index.requested.get(build.key))) redraw(world, build.key);
    }

    public static synchronized void installedStatic(World world, Object section, int x, int y, int z) {
        Index index = WORLDS.get(world);
        if (index == null) return;
        long key = sectionKey(x, y, z);
        retire(index, key);
        index.acknowledge(key);
        // An empty native section may have no meshing task at all. Retry a racing pre-mask
        // installation once, then wait for a block change, a new mask or a real build.
        if (index.requested.containsKey(key) && index.staticRetries.add(key)) redraw(world, key);
    }

    public static synchronized void disposed(World world, Object section) {
        Index index = WORLDS.get(world);
        if (index == null) return;
        Long key = index.keys.get(section);
        if (key != null) retire(index, key);
    }

    public static synchronized void unload(World world) {
        Index index = WORLDS.remove(world);
        if (index != null) {
            sections -= index.installed.size() + index.requested.size();
            pendingSections -= index.firstBuilds.size() + index.pending.size();
        }
        if (WORLDS.isEmpty()) {
            minX = minY = minZ = Integer.MAX_VALUE;
            maxX = maxY = maxZ = Integer.MIN_VALUE;
        }
        ANCHORS.values()
            .removeIf(registration -> registration.world.get() == world);
    }

    public static Set<String> ready(TileEntityCriticalRenderAnchor anchor) {
        Registration registration = ANCHORS.get(anchor);
        Set<String> ready = new HashSet<>();
        if (registration == null) return ready;
        registration.active.forEach(
            (name, group) -> {
                if (group.waiting.isEmpty() && group.hidden.size() == group.required) ready.add(name);
            });
        return ready;
    }

    public static void drawn(TileEntityCriticalRenderAnchor anchor, Set<String> groups, long frame) {
        Registration registration = ANCHORS.get(anchor);
        if (registration != null)
            registration.active.forEach((name, group) -> { if (groups.contains(name)) group.drawn = frame; });
    }

    public static synchronized boolean needsFallback(World world, long frame) {
        Index index = WORLDS.get(world);
        if (index != null) for (Group group : index.held) if (group.drawn != frame) return true;
        return false;
    }

    public static synchronized List<Cell> fallback(World world, long frame,
        java.util.function.Predicate<net.minecraft.util.AxisAlignedBB> visible) {
        Index index = WORLDS.get(world);
        if (index == null) return Collections.emptyList();
        List<Cell> cells = null;
        for (Group group : index.held) if (group.drawn != frame && visible.test(group.bounds)) {
            if (cells == null) cells = new ArrayList<>();
            cells.addAll(group.hidden);
        }
        return cells == null ? Collections.emptyList() : cells;
    }

    public static synchronized void publishVisibleGroups(TileEntityCriticalRenderAnchor anchor, Set<String> next) {
        Registration registration = ANCHORS.get(anchor);
        if (registration == null || registration.active.keySet()
            .equals(next)) return;
        World world = registration.world.get();
        Index index = WORLDS.get(world);
        Set<Long> dirty = new HashSet<>();
        for (String name : new HashSet<>(registration.active.keySet())) if (!next.contains(name)) {
            Group group = registration.active.remove(name);
            for (long key : registration.keys.remove(name)) {
                Map<Long, Cell> mask = index.requested.get(key);
                mask.values()
                    .removeIf(cell -> cell.group == group);
                if (mask.isEmpty()) {
                    index.requested.remove(key);
                    sections--;
                }
                dirty.add(key);
            }
        }
        for (String name : next) if (!registration.active.containsKey(name)) {
            List<CriticalGeometry.Voxel> voxels = registration.groups.get(name);
            if (voxels == null) continue;
            Group group = new Group();
            registration.active.put(name, group);
            for (CriticalGeometry.Voxel voxel : voxels) {
                int x = registration.worldX(voxel), y = registration.y + voxel.y, z = registration.worldZ(voxel);
                Cell cell = new Cell(x, y, z, voxel, group);
                group.required++;
                group.bounds.minX = Math.min(group.bounds.minX, x);
                group.bounds.minY = Math.min(group.bounds.minY, y);
                group.bounds.minZ = Math.min(group.bounds.minZ, z);
                group.bounds.maxX = Math.max(group.bounds.maxX, x + 1);
                group.bounds.maxY = Math.max(group.bounds.maxY, y + 1);
                group.bounds.maxZ = Math.max(group.bounds.maxZ, z + 1);
                request(index, cell, sectionKey(x, y, z));
                // Only critical material neighbours cull faces against these non-opaque blocks.
                for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
                    int nx = x + side.offsetX, ny = y + side.offsetY, nz = z + side.offsetZ;
                    if (sectionKey(nx, ny, nz) != sectionKey(x, y, z) && world.blockExists(nx, ny, nz)
                        && world.getBlock(nx, ny, nz) instanceof CriticalMaterials.MaterialBlock)
                        request(index, cell, sectionKey(nx, ny, nz));
                }
            }
            registration.keys.put(name, new HashSet<>(group.waiting));
            dirty.addAll(group.waiting);
        }
        for (long key : dirty) {
            index.staticRetries.remove(key);
            redraw(world, key);
        }
    }

    private static void request(Index index, Cell cell, long key) {
        cell.group.waiting.add(key);
        index.requested.computeIfAbsent(key, ignored -> {
            int x = (int) (key >> 38) << 4, y = (int) (key & 4095) << 4, z = (int) (key << 26 >> 38) << 4;
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x + 15);
            maxY = Math.max(maxY, y + 15);
            maxZ = Math.max(maxZ, z + 15);
            sections++;
            return new HashMap<>();
        })
            .put(CriticalGeometry.Voxel.positionKey(cell.x, cell.y, cell.z), cell);
    }

    /** A group can straddle the camera edge. Never wait for a camera move to schedule the other half. */
    public static synchronized Long pollRebuild(World world) {
        Index index = WORLDS.get(world);
        if (index == null) return null;
        boolean initial = !index.firstBuilds.isEmpty();
        Set<Long> queue = initial ? index.firstBuilds : index.pending;
        if (queue.isEmpty()) return null;
        Long next = queue.iterator()
            .next();
        queue.remove(next);
        pendingSections--;
        if (initial) index.acknowledge(next);
        return next;
    }

    private static void redraw(World world, long key) {
        Index index = WORLDS.get(world);
        if (index != null && index.pending.add(key)) pendingSections++;
        int x = (int) (key >> 38) << 4, y = (int) (key & 4095) << 4, z = (int) (key << 26 >> 38) << 4;
        // Dependencies are explicit. Mark the interior so vanilla's one-block padding stays in this section.
        world.markBlockRangeForRenderUpdate(x + 8, y + 8, z + 8, x + 8, y + 8, z + 8);
    }

    public static synchronized void refresh(TileEntityCriticalRenderAnchor anchor) {
        World world = anchor.getWorldObj();
        if (world == null || !world.isRemote) return;
        CriticalMachineState state = anchor.getVisualState();
        boolean visible = !anchor.isInvalid() && anchor.isLoomVisible()
            && anchor.xCoord == CriticalRenderAnchors.getX(state)
            && anchor.yCoord == CriticalRenderAnchors.getY(state)
            && anchor.zCoord == CriticalRenderAnchors.getZ(state);
        Registration old = ANCHORS.get(anchor);
        if (old != null && visible
            && old.world.get() == world
            && old.x == state.getOriginX()
            && old.y == state.getOriginY()
            && old.z == state.getOriginZ()
            && old.frame == state.getStructureFacing()
            && old.slug.equals(slugs(state))) return;
        remove(anchor);
        if (!visible) return;
        long key = sectionKey(anchor.xCoord, anchor.yCoord, anchor.zCoord);
        Registration registration = new Registration(
            world,
            key,
            state.getOriginX(),
            state.getOriginY(),
            state.getOriginZ(),
            state.blockWorldX(0, 0),
            state.blockWorldZ(0, 0),
            state.getStructureFacing(),
            slugs(state),
            proxies(state));
        ANCHORS.put(anchor, registration);
        // Angelica discovers a global TESR only after meshing the section containing its anchor.
        // The rotor can be in view while that section has never entered the camera frustum.
        Index index = WORLDS.computeIfAbsent(world, ignored -> new Index());
        index.anchors.addTo(key, 1);
        index.queueAnchor(key);
    }

    public static synchronized void remove(TileEntityCriticalRenderAnchor anchor) {
        publishVisibleGroups(anchor, Collections.emptySet());
        Registration old = ANCHORS.remove(anchor);
        if (old == null) return;
        Index index = WORLDS.get(old.world.get());
        if (index == null) return;
        long key = old.anchorSection;
        if (index.anchors.addTo(key, -1) == 1) {
            index.anchors.remove(key);
            if (index.firstBuilds.remove(key)) pendingSections--;
        }
    }

    private static String slugs(CriticalMachineState state) {
        return state.getVisualHostId() + "#"
            + state.getStructureId()
            + "#"
            + modelSlugs(state)
            + "#plugins="
            + state.getParallelPlugins()
            + ','
            + state.getSpeedPlugins()
            + ','
            + state.getEfficiencyPlugins();
    }

    private static String modelSlugs(CriticalMachineState state) {
        String loom = CriticalGeometry.visualLoomSlug(state);
        return state.getStructureId()
            .isEmpty() || state.getState() == 0 ? loom
                : loom + "|" + CriticalGeometry.visualBaseSlug(state) + "|" + CriticalGeometry.visualMachineSlug(state);
    }

    private static List<CriticalGeometry.Voxel> proxies(CriticalMachineState state) {
        String slug = modelSlugs(state);
        List<CriticalGeometry.Voxel> models = PROXIES.computeIfAbsent(slug, ignored -> {
            List<CriticalGeometry.Voxel> result = new ArrayList<>();
            for (String modelSlug : slug.split("\\|"))
                for (CriticalGeometry.Voxel voxel : CriticalGeometry.getModel(modelSlug).voxels)
                    if (CriticalGeometry.isDynamic(modelSlug, voxel.group)) result.add(voxel);
            return result;
        });
        if (state.getStructureId()
            .isEmpty() || state.getState() == 0
            || !state.hasPhysicalPlugins()) return models;
        // Plugin templates have no authored dynamic groups: the installed, integer-sampled cells
        // inherit the slot's base carrier. Registration owns these exact cells for both add/remove.
        List<CriticalGeometry.Voxel> result = new ArrayList<>(models);
        for (CriticalGeometry.Voxel voxel : CriticalGeometry.physicalPlugins(state))
            if (CriticalGeometry.isDynamic(voxel.model, voxel.group)) result.add(voxel);
        return Collections.unmodifiableList(result);
    }

    private static long sectionKey(int x, int y, int z) {
        return ((long) (x >> 4) & 0x3ffffffL) << 38 | ((long) (z >> 4) & 0x3ffffffL) << 12 | (y >> 4) & 0xfffL;
    }

    private static final class Registration {

        final WeakReference<World> world;
        final long anchorSection;
        final int x, y, z;
        final int blockOriginX, blockOriginZ;
        final ForgeDirection frame;
        final String slug;
        final Map<String, List<CriticalGeometry.Voxel>> groups = new HashMap<>();
        final Map<String, Group> active = new HashMap<>();
        final Map<String, Set<Long>> keys = new HashMap<>();

        Registration(World world, long anchorSection, int x, int y, int z, int blockOriginX, int blockOriginZ,
            ForgeDirection frame, String slug, List<CriticalGeometry.Voxel> voxels) {
            this.world = new WeakReference<>(world);
            this.anchorSection = anchorSection;
            this.x = x;
            this.y = y;
            this.z = z;
            this.blockOriginX = blockOriginX;
            this.blockOriginZ = blockOriginZ;
            this.frame = frame;
            this.slug = slug;
            for (CriticalGeometry.Voxel voxel : voxels)
                groups.computeIfAbsent(voxel.model + ':' + voxel.group, ignored -> new ArrayList<>())
                    .add(voxel);
        }

        int worldX(CriticalGeometry.Voxel voxel) {
            return blockOriginX + CriticalStructureAlignment.rotateX(voxel.x, voxel.z, frame);
        }

        int worldZ(CriticalGeometry.Voxel voxel) {
            return blockOriginZ + CriticalStructureAlignment.rotateZ(voxel.x, voxel.z, frame);
        }
    }
}
