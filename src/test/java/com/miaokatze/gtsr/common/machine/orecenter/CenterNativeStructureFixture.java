// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.common.machine.orecenter;

import static com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts.*;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.zip.GZIPInputStream;

import net.minecraft.block.Block;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.miaokatze.gtsr.common.machine.orecenter.CenterNativeStructure.Piece;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.GregTechAPI;

/** Independent raw resource oracle for the public StructureLib definition and native navigation. */
final class CenterNativeStructureFixture {

    static void run() throws Exception {
        verifyConstructionOrder();
        List<String> names = new ArrayList<>();
        for (int tier = 0; tier < CenterStructure.TOWER_TIERS; tier++) {
            names.add("tower-" + tier);
            names.add("tower-service-" + tier);
        }
        for (int sector = 0; sector < 6; sector++) {
            names.add("sector-" + sector);
            names.add("outer-" + sector);
        }
        names.add("outer-full");
        int visited = 0;
        for (String name : names) {
            Raw raw = read(name);
            Piece piece = CenterNativeStructure.INSTANCE.piece(name);
            check(piece == CenterNativeStructure.INSTANCE.piece(name), "physical piece is cached " + name);
            check(
                piece.elements == CenterNativeStructure.INSTANCE.getStructureFor(name)
                    && piece.elements == CenterNativeStructure.INSTANCE.getStructureFor(name),
                "public structure query reuses compiled navigation " + name);
            check(
                piece.shape.name.equals(name) && piece.count() == raw.x.length,
                "native piece identifies its actual raw resource " + name);
            check(
                piece.baseA == raw.maxX && piece.baseB == raw.maxY - 2 && piece.baseC == -raw.minZ - 19,
                "piece origin is derived once from raw extrema " + name);
            if (name.startsWith("tower-")) {
                check(
                    CenterNativeStructure.INSTANCE.isContainedInStructure(name, raw.maxX, raw.maxY - 2, -raw.minZ - 19),
                    "controller reserves native occupancy without adding a raw material element " + name);
            }
            boolean[] indices = new boolean[raw.x.length];
            for (int ordinal = 0; ordinal < piece.count(); ordinal++) {
                int index = piece.order[ordinal];
                check(index >= 0 && index < raw.x.length && !indices[index], "ordinal maps to unique full index");
                indices[index] = true;
                check(
                    piece.a(ordinal) == raw.maxX - raw.x[index] && piece.b(ordinal) == raw.maxY - raw.y[index]
                        && piece.c(ordinal) == raw.z[index] - raw.minZ,
                    "ordinal normalized coordinates match raw voxel");
                check(
                    piece.shape.lookup(raw.x[index], raw.y[index], raw.z[index]) == index,
                    "lookup preserves full voxel index without 16-bit truncation");
                check(
                    CenterNativeStructure.INSTANCE.isContainedInStructure(
                        name,
                        raw.maxX - raw.x[index],
                        raw.maxY - raw.y[index],
                        raw.z[index] - raw.minZ),
                    "normalized public occupancy contains every raw voxel");
                check(
                    piece.shape.block(index) == raw.blocks[raw.color[index]]
                        && piece.shape.metadata(index) == raw.meta[raw.color[index]],
                    "native shape palette matches raw binding");
            }
            checkHoles(name, raw);
            visited += walk(name, piece, raw, ForgeDirection.NORTH, true);
            if (name.equals("tower-service-3") || name.equals("outer-0")
                || name.equals("outer-2")
                || name.equals("outer-4")) {
                for (ForgeDirection direction : new ForgeDirection[] { ForgeDirection.EAST, ForgeDirection.SOUTH,
                    ForgeDirection.WEST }) visited += walk(name, piece, raw, direction, false);
            }
            if (name.equals("outer-full")) check(
                raw.x.length == 135944 && raw.x.length > 65535,
                "full outer fixture really crosses the previous compact index boundary");
        }
        for (String name : new String[] { "module-0-speed-1", "module-5-logistics-3", "missing-piece" }) {
            boolean rejected = false;
            try {
                CenterNativeStructure.INSTANCE.getStructureFor(name);
            } catch (NoSuchElementException expected) {
                rejected = true;
            }
            check(rejected, "virtual module or unknown piece cannot become physical projection " + name);
        }
        result.put("nativePhysicalPieces", names.size());
        result.put("nativeWalkerVoxels", visited);
        result.put("nativeRawStructure", "PASS");
    }

    private static void verifyConstructionOrder() throws Exception {
        Block[] casings = { GregTechAPI.sBlockCasings1, GregTechAPI.sBlockCasings2, GregTechAPI.sBlockCasings2,
            GregTechAPI.sBlockCasings4, GregTechAPI.sBlockCasings4, GregTechAPI.sBlockCasings4 };
        int[] metadata = { 10, 0, 1, 1, 2, 0 };
        for (int channel = 1; channel <= casings.length; channel++) {
            int tower = MTEMineralIntegrationCenter.selectedTier(new ItemStack(Items.stick, channel));
            Raw raw = read("tower-service-" + tower);
            int index = raw.index(0, 3, -19);
            check(index >= 0, "every service tower has a casing immediately above the controller");
            int color = raw.color[index];
            check(
                raw.blocks[color] == casings[channel - 1] && raw.meta[color] == metadata[channel - 1],
                "construction channel selects the correct raw tier casing " + channel);
            check(
                MTEMineralIntegrationCenter.constructionTier(tower) == channel,
                "stable native tower identity maps back to the construction channel " + channel);
        }
        check(
            MTEMineralIntegrationCenter.selectedTier(new ItemStack(Items.stick, 0)) == 0,
            "empty construction quantity clamps to bronze");
        check(
            MTEMineralIntegrationCenter.selectedTier(new ItemStack(Items.stick, 9)) == 3,
            "oversized construction quantity clamps to tungsten steel");
        result.put("centerConstructionChannel", "six ascending material choices round-trip to their stable tower IDs");
    }

    private static int walk(String name, Piece piece, Raw raw, ForgeDirection direction, boolean materials)
        throws Exception {
        SparseWorld world = world();
        set(world, "chunkProvider", world.chunks);
        boolean[] seen = new boolean[raw.x.length];
        int[] ordinal = { 0 };
        CenterNativeStructure.INSTANCE.iterate(
            name,
            world,
            ExtendedFacing.of(direction),
            37,
            32,
            -45,
            piece.baseA,
            piece.baseB,
            piece.baseC,
            (element, actualWorld, x, y, z, a, b, c) -> {
                int index = raw.index(-a, 2 - b, c - 19);
                check(index >= 0 && !seen[index], "native walker visits a unique real raw voxel " + name);
                seen[index] = true;
                check(
                    index == piece.order[ordinal[0]] && element == piece.element(ordinal[0]),
                    "native navigation and ordinal element order agree " + name);
                ordinal[0]++;
                int dx = raw.x[index], dz = raw.z[index] + 19;
                int expectedX = 37, expectedZ = -45;
                switch (direction) {
                    case EAST -> {
                        expectedX -= dz;
                        expectedZ += dx;
                    }
                    case SOUTH -> {
                        expectedX -= dx;
                        expectedZ -= dz;
                    }
                    case WEST -> {
                        expectedX += dz;
                        expectedZ -= dx;
                    }
                    default -> {
                        expectedX += dx;
                        expectedZ += dz;
                    }
                }
                check(
                    x == expectedX && y == 32 + raw.y[index] - 2 && z == expectedZ,
                    "native transformed coordinate matches independent raw world placement " + direction + "/" + name);
                if (materials) {
                    String position = key(x, y, z);
                    int color = raw.color[index];
                    world.cells.put(position, new Cell(raw.blocks[color], raw.meta[color]));
                    check(
                        element.check(null, actualWorld, x, y, z)
                            && element.couldBeValid(null, actualWorld, x, y, z, null),
                        "native element accepts the exact raw material and metadata");
                    world.cells.put(position, new Cell(raw.blocks[color], raw.meta[color] ^ 1));
                    check(!element.check(null, actualWorld, x, y, z), "native element rejects wrong raw metadata");
                    world.cells.remove(position);
                }
                return true;
            });
        check(ordinal[0] == raw.x.length, "native iterate visits every physical voxel once " + name + "/" + direction);
        check(
            world.writes == 0 && world.unloadedReads == 0,
            "native query and material contracts neither place blocks nor read unloaded chunks");
        return ordinal[0];
    }

    private static void checkHoles(String name, Raw raw) {
        check(
            !CenterNativeStructure.INSTANCE.isContainedInStructure(name, -1, -1, -1),
            "normalized coordinates outside physical bounds are absent");
        for (int i = 0; i < raw.x.length; i++) {
            int x = raw.x[i] + 1, y = raw.y[i], z = raw.z[i];
            boolean controller = name.startsWith("tower-") && x == 0 && y == 2 && z == -19;
            if (x <= raw.maxX && raw.index(x, y, z) < 0 && !controller) {
                check(
                    !CenterNativeStructure.INSTANCE
                        .isContainedInStructure(name, raw.maxX - x, raw.maxY - y, z - raw.minZ),
                    "sparse gap remains absent in public occupancy " + name);
                return;
            }
        }
        throw new AssertionError("Expected a sparse gap in " + name);
    }

    private static Raw read(String name) throws Exception {
        InputStream resource = CenterNativeStructureFixture.class
            .getResourceAsStream("/assets/gtsr/orecenter/" + name + ".gz");
        check(resource != null, "physical raw resource exists " + name);
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(resource)))) {
            int colors = in.readUnsignedShort(), count = in.readInt();
            Raw raw = new Raw(colors, count);
            for (int i = 0; i < colors; i++) {
                byte[] bytes = new byte[in.readUnsignedByte()];
                in.readFully(bytes);
                String[] id = new String(bytes, StandardCharsets.UTF_8).split(":", 2);
                raw.blocks[i] = GameRegistry.findBlock(id[0], id[1]);
                raw.meta[i] = in.readUnsignedByte();
                check(
                    raw.blocks[i] != null,
                    "raw palette binding is registered " + new String(bytes, StandardCharsets.UTF_8));
            }
            for (int i = 0; i < count; i++) {
                raw.x[i] = in.readShort();
                raw.y[i] = in.readUnsignedByte();
                raw.z[i] = in.readShort();
                raw.color[i] = in.readUnsignedByte();
                raw.maxX = Math.max(raw.maxX, raw.x[i]);
                raw.maxY = Math.max(raw.maxY, raw.y[i]);
                raw.minZ = Math.min(raw.minZ, raw.z[i]);
                raw.lookup[i] = Raw.position(raw.x[i], raw.y[i], raw.z[i]) << 32 | (i & 0xFFFFFFFFL);
            }
            check(in.read() == -1, "raw resource has no trailing data " + name);
            Arrays.sort(raw.lookup);
            return raw;
        }
    }

    private static final class Raw {

        final int[] x, y, z, color, meta;
        final Block[] blocks;
        final long[] lookup;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE;

        Raw(int colors, int count) {
            blocks = new Block[colors];
            meta = new int[colors];
            x = new int[count];
            y = new int[count];
            z = new int[count];
            color = new int[count];
            lookup = new long[count];
        }

        static long position(int x, int y, int z) {
            return (long) (x + 128) << 17 | (long) y << 9 | z + 128;
        }

        int index(int x, int y, int z) {
            if (x < -128 || x > 128 || y < 0 || y > 127 || z < -128 || z > 128) return -1;
            long target = position(x, y, z);
            int low = 0, high = lookup.length - 1;
            while (low <= high) {
                int mid = (low + high) >>> 1;
                long cell = lookup[mid] >>> 32;
                if (cell < target) low = mid + 1;
                else if (cell > target) high = mid - 1;
                else return (int) lookup[mid];
            }
            return -1;
        }
    }
}
