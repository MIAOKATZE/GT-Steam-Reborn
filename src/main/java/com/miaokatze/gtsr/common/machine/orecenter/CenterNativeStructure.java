// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import com.gtnewhorizon.structurelib.structure.AutoPlaceEnvironment;
import com.gtnewhorizon.structurelib.structure.IChannelDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElementCheckOnly;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizon.structurelib.structure.StructureUtility;
import com.miaokatze.gtsr.common.critical.CriticalBlockProtection;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure.Shape;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/**
 * Cached sparse pieces consumed by StructureLib's own walkers. Only navigation is compiled here; native block
 * elements own materials, hints and placement. Virtual module buildings are deliberately not physical pieces.
 */
final class CenterNativeStructure implements IStructureDefinition<MTEMineralIntegrationCenter> {

    static final String LEGACY_PORT = "legacy-port";
    static final CenterNativeStructure INSTANCE = new CenterNativeStructure();
    private final Map<String, Piece> pieces = new HashMap<>();
    private final IStructureDefinition<MTEMineralIntegrationCenter> declarations = StructureDefinition
        .<MTEMineralIntegrationCenter>builder()
        .addChannel(CenterStructure.SECTOR_CHANNEL, 1, 6)
        .addChannel("casing", 1, CenterStructure.TOWER_TIERS)
        .addShape(LEGACY_PORT, new String[][] { { "P" } })
        .addElement(
            'P',
            (IStructureElementCheckOnly<MTEMineralIntegrationCenter>) (machine, world, x, y,
                z) -> loaded(world, x, y, z) && acceptedPort(world, x, y, z))
        .build();

    synchronized Piece piece(String name) {
        Piece result = pieces.get(name);
        if (result != null) return result;
        if (!name.matches("tower-(service-)?[0-5]|outer-([0-5]|full)|sector-[0-5]"))
            throw new NoSuchElementException("Not a physical ore center piece: " + name);
        Shape shape = CenterStructure.optionalShape(name);
        if (shape == null) throw new NoSuchElementException("Missing ore center piece: " + name);
        result = new Piece(name, shape);
        pieces.put(name, result);
        return result;
    }

    @Override
    public Collection<IChannelDefinition> getChannelDefinitions() {
        return declarations.getChannelDefinitions();
    }

    @Override
    public IStructureElement<MTEMineralIntegrationCenter>[] getStructureFor(String name) {
        return LEGACY_PORT.equals(name) ? declarations.getStructureFor(name) : piece(name).elements;
    }

    @Override
    public boolean isContainedInStructure(String name, int a, int b, int c) {
        if (LEGACY_PORT.equals(name)) return declarations.isContainedInStructure(name, a, b, c);
        Piece piece = piece(name);
        // StructureLib occupancy coordinates are normalized shape coordinates, not controller-relative ABC.
        if (piece.shape.tower && a == piece.baseA && b == piece.baseB && c == piece.baseC) return true;
        return piece.shape.lookup(-(a - piece.baseA), 2 - (b - piece.baseB), c - piece.baseC - 19) >= 0;
    }

    static boolean loaded(World world, int x, int y, int z) {
        return y >= 0 && y < world.getHeight()
            && world.getChunkProvider()
                .chunkExists(x >> 4, z >> 4);
    }

    static boolean acceptedPort(World world, int x, int y, int z) {
        return world.getBlock(x, y, z) == GregTechAPI.sBlockMachines
            && world.getTileEntity(x, y, z) instanceof IGregTechTileEntity gt
            && MTEMineralIntegrationCenter.acceptsPort(gt.getMetaTileEntity());
    }

    static final class Piece {

        final String name;
        final Shape shape;
        final int baseA, baseB, baseC;
        final int[] order;
        final IStructureElement<MTEMineralIntegrationCenter>[] elements;
        private final IStructureElement<MTEMineralIntegrationCenter>[] rules;

        @SuppressWarnings("unchecked")
        Piece(String name, Shape shape) {
            this.name = name;
            this.shape = shape;
            shape.prepareLookup();
            baseA = shape.maxX;
            baseB = shape.maxY - 2;
            baseC = -shape.minZ - 19;
            int width = shape.maxX - shape.minX + 1, height = shape.maxY - shape.minY + 1;
            long[] sorted = new long[shape.count()];
            for (int i = 0; i < sorted.length; i++) {
                long cell = ((long) (shape.z[i] - shape.minZ) * height + shape.maxY - shape.y[i]) * width + shape.maxX
                    - shape.x[i];
                sorted[i] = cell << 32 | (i & 0xFFFFFFFFL);
            }
            Arrays.sort(sorted);
            order = new int[sorted.length];
            rules = new IStructureElement[shape.count()];
            Map<Integer, IStructureElement<MTEMineralIntegrationCenter>> palette = new HashMap<>();
            List<IStructureElement<MTEMineralIntegrationCenter>> compiled = new ArrayList<>();
            int previousA = 0, previousB = 0, previousC = 0;
            for (int ordinal = 0; ordinal < sorted.length; ordinal++) {
                int index = order[ordinal] = (int) sorted[ordinal];
                int a = a(ordinal), b = b(ordinal), c = c(ordinal);
                appendStep(compiled, previousA, previousB, previousC, a, b, c);
                int color = Byte.toUnsignedInt(shape.ids[index]);
                boolean port = CenterStructure.portCasing(shape, index);
                int key = color * 2 + (port ? 1 : 0);
                IStructureElement<MTEMineralIntegrationCenter> rule = palette
                    .computeIfAbsent(key, ignored -> new SafeElement(shape.block(index), shape.metadata(index), port));
                rules[index] = rule;
                compiled.add(rule);
                previousA = a + 1;
                previousB = b;
                previousC = c;
            }
            elements = compiled.toArray(new IStructureElement[0]);
        }

        int count() {
            return order.length;
        }

        int a(int ordinal) {
            return shape.maxX - shape.x[order[ordinal]];
        }

        int b(int ordinal) {
            return shape.maxY - shape.y[order[ordinal]];
        }

        int c(int ordinal) {
            return shape.z[order[ordinal]] - shape.minZ;
        }

        IStructureElement<MTEMineralIntegrationCenter> element(int ordinal) {
            return rules[order[ordinal]];
        }

        IStructureElement<MTEMineralIntegrationCenter> rule(int index) {
            return rules[index];
        }
    }

    /** StructureLib resets A on row changes and A/B on slice changes. All offsets are non-negative. */
    static void appendStep(List<IStructureElement<MTEMineralIntegrationCenter>> into, int pa, int pb, int pc, int a,
        int b, int c) {
        if (c != pc) into.add(StructureUtility.step(a, b, c - pc));
        else if (b != pb) into.add(StructureUtility.step(a, b - pb, 0));
        else if (a != pa) into.add(StructureUtility.step(a - pa, 0, 0));
    }

    /** Pure role rule: sampling never registers a hatch. The formal GT transaction registers the indexed ports. */
    private static final class SafeElement implements IStructureElement<MTEMineralIntegrationCenter> {

        private final IStructureElement<MTEMineralIntegrationCenter> block;
        private final boolean port;
        private final List<String> description;

        SafeElement(Block block, int meta, boolean port) {
            String name = Block.blockRegistry.getNameForObject(block);
            String[] id = name.split(":", 2);
            // gz stores world metadata. ofBlock uses damageValue, which can normalize distinct world states.
            this.block = StructureUtility.ofBlockUnlocalizedName(id[0], id[1], meta);
            this.port = port;
            List<String> nativeDescription = StructureUtility.ofBlock(block, meta)
                .getDescription(null);
            List<String> accepted = new ArrayList<>(
                nativeDescription == null ? Collections.singletonList(name + " @ " + meta) : nativeDescription);
            if (port) accepted.add("gtsr.ore_center.structure.optional_ports");
            description = Collections.unmodifiableList(accepted);
        }

        @Override
        public boolean check(MTEMineralIntegrationCenter machine, World world, int x, int y, int z) {
            return loaded(world, x, y, z)
                && (block.check(machine, world, x, y, z) || port && acceptedPort(world, x, y, z));
        }

        @Override
        public boolean couldBeValid(MTEMineralIntegrationCenter machine, World world, int x, int y, int z,
            ItemStack trigger) {
            return check(machine, world, x, y, z);
        }

        @Override
        public List<String> getDescription(MTEMineralIntegrationCenter machine) {
            return description;
        }

        private boolean canPlace(World world, int x, int y, int z) {
            if (!loaded(world, x, y, z)) return false;
            TileEntity tile = world.getTileEntity(x, y, z);
            return tile == null && !CriticalBlockProtection.protects(world, x, y, z);
        }

        @Override
        public boolean spawnHint(MTEMineralIntegrationCenter machine, World world, int x, int y, int z,
            ItemStack trigger) {
            return loaded(world, x, y, z)
                && (check(machine, world, x, y, z) || block.spawnHint(machine, world, x, y, z, trigger));
        }

        @Override
        public boolean placeBlock(MTEMineralIntegrationCenter machine, World world, int x, int y, int z,
            ItemStack trigger) {
            boolean placed = check(machine, world, x, y, z)
                || canPlace(world, x, y, z) && block.placeBlock(machine, world, x, y, z, trigger)
                    && check(machine, world, x, y, z);
            if (!placed && machine != null) machine.rejectNativePlacement();
            return placed;
        }

        @Override
        public BlocksToPlace getBlocksToPlace(MTEMineralIntegrationCenter machine, World world, int x, int y, int z,
            ItemStack trigger, AutoPlaceEnvironment env) {
            return block.getBlocksToPlace(machine, world, x, y, z, trigger, env);
        }

        @Override
        public PlaceResult survivalPlaceBlock(MTEMineralIntegrationCenter machine, World world, int x, int y, int z,
            ItemStack trigger, AutoPlaceEnvironment env) {
            if (check(machine, world, x, y, z)) return PlaceResult.SKIP;
            if (!canPlace(world, x, y, z)) return PlaceResult.REJECT;
            PlaceResult result = block.survivalPlaceBlock(machine, world, x, y, z, trigger, env);
            // SL may report ACCEPT after rolling back a failed real extraction. Never advance past that cell.
            if ((result == PlaceResult.ACCEPT || result == PlaceResult.ACCEPT_STOP) && !check(machine, world, x, y, z))
                return PlaceResult.STOP;
            return result;
        }
    }
}
