// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.ruins;

import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.ChunkClampedSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.framework.structure.StructureBuilder;

/** A single chunk-local tree. Grow wood from the foot, then foliage from the wood that actually landed. */
public final class ProsperityTree {

    static final int[] DX = { 1, 1, 0, -1, -1, -1, 0, 1 };
    static final int[] DZ = { 0, 1, 1, 1, 0, -1, -1, -1 };
    private static final int ROOT_DEPTH = 3;
    private static final byte LEAF = 2;
    // The low bit marks wood. Bits 2 and 3 double as BlockRotatedPillar metadata.
    private static final byte STEM = 1, ALONG_X = 5, ALONG_Z = 9, FORK = 13;

    private final World world;
    private final Random random;
    private final int x, y, z, radius, height, stride, plane, origin;
    private final boolean wet;
    private final byte[] cells;
    private final short[] queue;
    private int count;
    private int elbow, leanX, leanZ;

    ProsperityTree(World world, Random random, int x, int y, int z, int radius, int height, boolean wet) {
        this.world = world;
        this.random = random;
        this.x = x;
        this.y = y;
        this.z = z;
        this.radius = radius;
        this.height = height;
        this.wet = wet;
        // Empty outer ring on all six sides. Even the largest crown fits in a signed short index.
        stride = 2 * radius + 3;
        plane = stride * stride;
        origin = (ROOT_DEPTH + 1) * plane + (radius + 1) * (stride + 1);
        cells = new byte[(height + ROOT_DEPTH + 8) * plane];
        queue = new short[cells.length];
        for (int i = 1; i <= height; i++) cells[origin + i * plane] = STEM;
    }

    /** Shift the leader one block above a low fork. Keep both ends of the elbow face-connected. */
    void lean(int direction, int level) {
        if (level < 3 || level >= height || y + height >= 256) return;
        int dx = DX[direction & 6], dz = DZ[direction & 6];
        // Survey the new column before changing the plan. Keep the straight leader if it is obstructed.
        for (int h = level; h <= height; h++) if (!world.isAirBlock(x + dx, y + h, z + dz)) return;
        elbow = level;
        leanX = dx;
        leanZ = dz;
        for (int i = level + 1; i <= height; i++) {
            cells[origin + i * plane] = 0;
            wood(leanX, i, leanZ, STEM);
        }
        wood(0, level, 0, FORK);
        wood(leanX, level, leanZ, FORK);
    }

    static boolean water(Block block) {
        return block != null && (block == BlocksGTSR.abyssalFluid || block == Blocks.water);
    }

    private boolean supportsRoot(Block block) {
        return ProsperityDecorPlacer.isNaturalTop(block) || (wet && block != null
            && (block == BlocksGTSR.prosperityRiverGravel || block == BlocksGTSR.prosperitySilicaSand));
    }

    /** A buttress is a continuous column down to real soil, never a four-block skirt in mid-air. */
    void root(int dx, int dz, int top) {
        int bottom = top;
        while (bottom >= -ROOT_DEPTH) {
            Block block = world.getBlock(x + dx, y + bottom, z + dz);
            if (supportsRoot(block)) {
                for (int i = bottom + 1; i <= top; i++) cells[origin + dx + dz * stride + i * plane] = STEM;
                return;
            }
            if (!world.isAirBlock(x + dx, y + bottom, z + dz) && !(wet && water(block))) return;
            bottom--;
        }
    }

    /** A stepped bough stays face-connected, including at a diagonal change in direction. */
    void branch(int dir, int start, int reach, int lift, int spread, int depth, int drape) {
        int dx = DX[dir & 7], dz = DZ[dir & 7];
        int px = start >= elbow ? leanX : 0, pz = start >= elbow ? leanZ : 0, py = start;
        // Reserve the outermost ring for foliage even on the leaning side.
        if ((px == dx && dx != 0) || (pz == dz && dz != 0)) reach = Math.min(reach, radius - 2);
        reach = Math.max(1, reach);
        for (int k = 1; k <= reach; k++) {
            int target = start + k * lift / reach;
            boolean rise = target > py;
            if (dx != 0) {
                px += dx;
                wood(px, py, pz, dz != 0 || rise ? FORK : ALONG_X);
            }
            if (dz != 0) {
                pz += dz;
                wood(px, py, pz, dx != 0 || rise ? FORK : ALONG_Z);
            }
            while (py < target) {
                py++;
                wood(px, py, pz, py == target ? FORK : STEM);
            }
        }
        crown(px, py, pz, spread, depth, drape);
    }

    private void wood(int dx, int dy, int dz, byte axis) {
        int i = origin + dx + dz * stride + dy * plane;
        cells[i] = (cells[i] & STEM) == 0 ? axis : FORK;
    }

    /** Round the shoulders, break up only the outside rim, and hang streamers from marsh crowns. */
    void crown(int cx, int cy, int cz, int spread, int depth, int drape) {
        for (int dx = -spread; dx <= spread; dx++) for (int dz = -spread; dz <= spread; dz++) {
            int d = dx * dx + dz * dz;
            int room = spread * spread + spread / 2 - d;
            if (room < 0 || (room == 0 && random.nextInt(4) == 0)) continue;
            int layer = Math.min(depth, (room * depth + spread) / (spread * spread));
            if (layer > 0 && d > 0 && random.nextInt(spread + 1) == 0) layer--;
            int tail = drape > 0 && d >= spread * spread && random.nextInt(3) == 0 ? 1 + random.nextInt(drape) : 0;
            for (int dy = -layer - tail; dy <= layer; dy++) leaf(cx + dx, cy + dy, cz + dz);
        }
    }

    void leaf(int dx, int dy, int dz) {
        if (dy <= 0 || Math.abs(dx) > radius || Math.abs(dz) > radius) return;
        int i = origin + dx + dz * stride + dy * plane;
        if (cells[i] == 0) cells[i] = LEAF;
    }

    /** Stagger sweeping lower boughs below a narrow, uninterrupted leader. */
    void spire(int whorls, int spacing) {
        int phase = random.nextInt(8);
        for (int tier = 0; tier < whorls; tier++) {
            int h = Math.max(4, height - (whorls - tier) * spacing);
            int width = radius - tier * (radius - 2) / Math.max(1, whorls - 1);
            int arms = 3 + random.nextInt(2);
            for (int b = 0; b < arms; b++) {
                int dir = phase + 2 * b;
                int spread = width >= 4 && (b == 0 || random.nextBoolean()) ? 2 : 1;
                int length = Math.max(1, width - spread - (b == 0 ? 0 : random.nextInt(2)));
                int level = h + random.nextInt(2);
                branch(dir, level, length, 0, spread, 1, 0);
                if (length >= 2) crown(DX[dir & 7], level, DZ[dir & 7], 1, 1, 0);
            }
            crown(0, h + 1, 0, width >= 4 ? 2 : 1, 1, 0);
            phase += 1 + 2 * random.nextInt(2);
        }
        crown(0, height - 1, 0, 2, 1, 0);
        crown(0, height + 1, 0, 1, 1, 0);
        leaf(0, height + 3, 0);
    }

    /** Low lateral arms, then a raised crown with the smaller lobes set further back. */
    void umbrella(int phase, int branches, int reach, int spread, int drape) {
        for (int i = 0; i < branches; i++) {
            int dir = phase + 8 * i / branches;
            int length = Math.max(1, i == 0 ? reach : reach - random.nextInt(2));
            int lift = drape == 0 ? (length + 1) / 2 : 1;
            int level = Math.max(3, height - lift - (i == 0 ? spread + 1 : random.nextInt(spread + 1)));
            int size = i == 0 ? spread : Math.min(spread, Math.max(1, radius - length));
            branch(dir, level, length, lift, size, drape == 0 ? Math.max(1, size - 1) : 1, drape);
        }
        crown(leanX, height + 1, leanZ, spread, drape == 0 ? 2 : 1, 0);
    }

    /** Bias the broadest side toward a real water edge, without probing another chunk. */
    static int shore(World world, int x, int y, int z, int phase) {
        for (int i = 0; i < 4; i++) {
            int dir = (phase + i * 2) & 6;
            for (int step = 1; step <= 2; step++) {
                int px = x + step * DX[dir], pz = z + step * DZ[dir];
                if ((px >> 4) != (x >> 4) || (pz >> 4) != (z >> 4)) break;
                if (water(world.getBlock(px, y, pz)) || water(world.getBlock(px, y - 1, pz))) return dir;
            }
        }
        return -1;
    }

    boolean plant(StructureBuilder builder, Block log, Block leaves) {
        if (log == null || leaves == null || y <= ROOT_DEPTH || y + height + 4 >= 256) return false;
        // The upper section of a bent leader was checked by lean(). Nothing writes until land().
        int stemTop = elbow == 0 ? height : elbow;
        for (int h = 1; h <= stemTop; h++) if (!world.isAirBlock(x, y + h, z)) return false;
        int foot = origin + plane;
        if (wet) {
            for (int i = 0; i > -ROOT_DEPTH && water(world.getBlock(x, y + i, z)); i--) {
                foot -= plane;
                cells[foot] = STEM;
            }
            if (!supportsRoot(world.getBlock(x, y + (foot - origin) / plane - 1, z))) return false;
        }
        land(foot, true, builder, log);
        // Start the second flood from every successful wood placement. Rejected cells never become bridges.
        grow(true, builder, log);
        grow(false, builder, leaves);
        return count > 0;
    }

    private void grow(boolean wood, StructureBuilder builder, Block block) {
        for (int cursor = 0; cursor < count; cursor++) {
            int i = queue[cursor];
            land(i - 1, wood, builder, block);
            land(i + 1, wood, builder, block);
            land(i - stride, wood, builder, block);
            land(i + stride, wood, builder, block);
            land(i - plane, wood, builder, block);
            land(i + plane, wood, builder, block);
        }
    }

    private void land(int i, boolean wood, StructureBuilder builder, Block block) {
        byte value = cells[i];
        if (value == 0 || wood != ((value & STEM) != 0)) return;
        cells[i] = 0;
        int px = x + i % stride - radius - 1;
        int py = y + i / plane - ROOT_DEPTH - 1;
        int pz = z + i / stride % stride - radius - 1;
        if (!world.isAirBlock(px, py, pz) && !(wet && wood && py <= y && water(world.getBlock(px, py, pz)))) return;
        if (builder.setBlock(px, py, pz, block, value & 12, BlockSink.FLAG_POPULATE)) queue[count++] = (short) i;
    }

    /** Compact industrial gardens keep their original two-block radius, headroom and obstruction preflight. */
    public static void garden(World world, int x, int y, int z, int height) {
        Random random = new Random(GTSRWorldgenHash.cellSeed(world.getSeed(), x, z, 0x47415244454EL));
        boolean rust = world.getBlock(x, y, z) == BlocksGTSR.prosperitySteppeTop;
        ProsperityTree shape = new ProsperityTree(world, random, x, y, z, 2, height, false);
        int dir = random.nextInt(4) * 2;
        if (rust) {
            shape.lean(dir, height - 1);
            shape.branch(dir + 3, Math.max(3, height - 1), 1, 1, 1, 1, 0);
            shape.crown(DX[dir], height + 1, DZ[dir], 1, 1, 0);
            shape.crown(0, height, 0, 2, 0, 0);
        } else {
            shape.branch(dir, Math.max(3, height - 1), 1, 0, 1, 0, 0);
            shape.branch(dir + 4, height, 1, 0, 1, 1, 0);
            shape.crown(0, height + 1, 0, 1, 1, 0);
        }
        shape.plant(
            new StructureBuilder(new ChunkClampedSink(world, x >> 4, z >> 4)),
            rust ? BlocksGTSR.prosperityRustLog : BlocksGTSR.prosperityCopperLog,
            rust ? BlocksGTSR.prosperityRustLeaves : BlocksGTSR.prosperityCopperLeaves);
    }
}
