// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.structure;

import static net.minecraft.world.ChunkCoordIntPair.chunkXZ2Int;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.event.BlockChangeNotifier;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.util.Vec3Impl;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.Piece;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/** Route edits across gaps in GT's machine-block network. Only GT schedules and runs structure checks. */
public final class MachineUpdates {

    private static final Map<World, MachineUpdates> WORLDS = new WeakHashMap<>();

    private final Map<MTEMultiBlockBase, Watch> controllers = new IdentityHashMap<>();
    private final Long2ObjectOpenHashMap<List<Watch>> chunks = new Long2ObjectOpenHashMap<>();

    private MachineUpdates() {}

    public static void register() {
        BlockChangeNotifier
            .addListener((world, chunk, x, y, z, oldBlock, newBlock, oldMeta, newMeta) -> changed(world, x, y, z));
    }

    public static ControllerRevision revision(MTEMultiBlockBase machine, IGregTechTileEntity tile) {
        if (tile == null || !ControllerRevision.isNew(machine.mName)) return null;
        int id = tile.getMetaTileID();
        ControllerRevision revision = ControllerRevision.byMeta(id);
        return revision != null && revision.newId() == id && tile.getMetaTileEntity() == machine ? revision : null;
    }

    /** Enter only from a real GT check, including unsuccessful checks. Never build definitions during chunk loading. */
    public static void watch(MTEMultiBlockBase machine, IGregTechTileEntity tile) {
        if (!(machine instanceof MTEEnhancedMultiBlockBase<?>multi)) return;
        ControllerRevision revision = revision(machine, tile);
        if (revision == null || !(tile.getWorld() instanceof WorldServer world)) return;
        MachineUpdates index = WORLDS.computeIfAbsent(world, ignored -> new MachineUpdates());
        ExtendedFacing facing = multi.getExtendedFacing();
        Watch old = index.controllers.get(machine);
        if (old != null) {
            if (old.facing == facing && old.x == tile.getXCoord()
                && old.y == tile.getYCoord()
                && old.z == tile.getZCoord()) return;
            index.remove(machine);
        }
        Watch watch = new Watch(
            machine,
            tile.getXCoord(),
            tile.getYCoord(),
            tile.getZCoord(),
            facing,
            ReviewedGeometry.forDesign(revision.designId()).pieces,
            multi.getStructureDefinition());
        index.controllers.put(machine, watch);
        for (long key : watch.keys) index.chunks.computeIfAbsent(key, ignored -> new ArrayList<>())
            .add(watch);
    }

    public static void forget(MTEMultiBlockBase machine) {
        if (WORLDS.isEmpty()) return;
        IGregTechTileEntity tile = machine.getBaseMetaTileEntity();
        if (tile == null || !(tile.getWorld() instanceof WorldServer world)) return;
        MachineUpdates index = WORLDS.get(world);
        if (index == null) return;
        index.remove(machine);
        if (index.controllers.isEmpty()) WORLDS.remove(world);
    }

    private void remove(MTEMultiBlockBase machine) {
        Watch old = controllers.remove(machine);
        if (old == null) return;
        for (long key : old.keys) {
            List<Watch> bucket = chunks.get(key);
            bucket.remove(old);
            if (bucket.isEmpty()) chunks.remove(key);
        }
    }

    public static void unload(World world) {
        if (!world.isRemote) WORLDS.remove(world);
    }

    public static void chunkChanged(World world, int x, int z) {
        if (world.isRemote) return;
        MachineUpdates index = WORLDS.get(world);
        if (index == null) return;
        List<Watch> bucket = index.chunks.get(chunkXZ2Int(x, z));
        if (bucket == null) return;
        for (Watch watch : bucket) watch.machine.onMachineBlockUpdate();
    }

    public static void changed(World world, int x, int y, int z) {
        if (world == null || world.isRemote || WORLDS.isEmpty()) return;
        MachineUpdates index = WORLDS.get(world);
        if (index == null) return;
        List<Watch> bucket = index.chunks.get(chunkXZ2Int(x >> 4, z >> 4));
        if (bucket == null) return;
        for (Watch watch : bucket) {
            if (!watch.machine.mUpdated && watch.contains(x, y, z)) watch.machine.onMachineBlockUpdate();
        }
    }

    static final class Watch {

        final MTEMultiBlockBase machine;
        final int x, y, z;
        final ExtendedFacing facing;
        final Piece[] pieces;
        final IStructureDefinition<?> definition;
        final long[] keys;

        Watch(MTEMultiBlockBase machine, int x, int y, int z, ExtendedFacing facing, Piece[] pieces,
            IStructureDefinition<?> definition) {
            this.machine = machine;
            this.x = x;
            this.y = y;
            this.z = z;
            this.facing = facing;
            this.pieces = pieces;
            this.definition = definition;
            // The orientation permutes and reflects axes, so two opposite corners bound each piece.
            LongOpenHashSet chunks = new LongOpenHashSet();
            for (Piece piece : pieces) {
                int[] s = piece.size, o = piece.offset;
                Vec3Impl start = facing.getWorldOffset(new Vec3Impl(-o[0], -o[1], -o[2]));
                Vec3Impl end = facing.getWorldOffset(new Vec3Impl(s[0] - 1 - o[0], s[1] - 1 - o[1], s[2] - 1 - o[2]));
                int x0 = (x + start.get0()) >> 4, x1 = (x + end.get0()) >> 4;
                int z0 = (z + start.get2()) >> 4, z1 = (z + end.get2()) >> 4;
                for (int cx = Math.min(x0, x1); cx <= Math.max(x0, x1); cx++)
                    for (int cz = Math.min(z0, z1); cz <= Math.max(z0, z1); cz++) chunks.add(chunkXZ2Int(cx, cz));
            }
            keys = chunks.toLongArray();
        }

        boolean contains(int wx, int wy, int wz) {
            if (wx == x && wy == y && wz == z) return false;
            Vec3Impl abc = facing.getOffsetABC(new Vec3Impl(wx - x, wy - y, wz - z));
            // An incomplete array may still grow into any supported length.
            for (Piece piece : pieces) {
                int[] o = piece.offset;
                if (definition
                    .isContainedInStructure(piece.name, abc.get0() + o[0], abc.get1() + o[1], abc.get2() + o[2]))
                    return true;
            }
            return false;
        }
    }
}
