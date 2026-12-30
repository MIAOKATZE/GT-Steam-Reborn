// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.ruins;

import static com.miaokatze.gtsr.ContractSupport.check;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.world.World;

import com.miaokatze.gtsr.BaseSparseWorld;
import com.miaokatze.gtsr.ContractSupport;
import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.StructureBuilder;
import com.miaokatze.gtsr.common.dimension.prosperity.CompactSceneDecor;

/** Standalone, offline. Use a negative chunk to catch both local coordinate mistakes and reads across the seam. */
public final class ProsperityTreeContracts {

    private static final int X = -32, Z = -48, Y = 74;
    private static final Block AIR = new Block(Material.air) {};
    private static final Block SOIL = new Block(Material.ground) {};
    private static final Block ROCK = new Block(Material.rock) {};
    private static final Block WATER = new Block(Material.water) {};
    private static final Block LOG = new Block(Material.wood) {};
    private static final Block LEAF = new Block(Material.leaves) {};
    private static final Block PLANT = new Block(Material.plants) {};

    private static final class Scene extends BaseSparseWorld {

        private int depth, barrier, plants;
        private Block[] cells;
        private byte[] axis;
        private BitSet wood, leaves;
        private BlockSink sink;

        static Scene make(int depth) {
            Scene w = ContractSupport.allocate(Scene.class);
            w.depth = depth;
            w.cells = new Block[65536];
            w.axis = new byte[65536];
            w.wood = new BitSet();
            w.leaves = new BitSet();
            w.sink = (x, y, z, block, meta, flags) -> block != null && w.setBlock(x, y, z, (Block) block, meta, flags);
            return w;
        }

        private static int index(int x, int y, int z) {
            if (x < X || x > X + 15 || z < Z || z > Z + 15 || y < 0 || y > 255)
                throw new AssertionError("Out of chunk " + x + ", " + y + ", " + z);
            return (y << 8) + ((z - Z) << 4) + (x - X);
        }

        @Override
        public long getSeed() {
            return 17L;
        }

        @Override
        public Block getBlock(int x, int y, int z) {
            int i = index(x, y, z);
            if (i == barrier) return ROCK;
            if (cells[i] != null) return cells[i];
            boolean channel = depth > 0 && x >= X + 6 && x <= X + 9;
            int ground = depth < 0 ? Y + Math.floorDiv(x - X - 8, 2) : channel ? Y - depth : Y;
            if (y < ground) return ROCK;
            if (y == ground) return channel ? BlocksGTSR.prosperityRiverGravel : SOIL;
            return channel && y <= Y ? WATER : AIR;
        }

        @Override
        public boolean isAirBlock(int x, int y, int z) {
            return getBlock(x, y, z) == AIR;
        }

        @Override
        public boolean setBlock(int x, int y, int z, Block block, int meta, int flags) {
            Block prior = getBlock(x, y, z);
            if (prior != AIR && !(prior == WATER && block == LOG))
                throw new AssertionError("Overwrote terrain or feature");
            int i = index(x, y, z);
            cells[i] = block;
            if (block == PLANT) {
                check(getBlock(x, y - 1, z) == SOIL, "Suspended plant");
                plants++;
            }
            if (block == LOG) wood.set(i);
            if (block == LEAF) leaves.set(i);
            if (block == LOG && (meta & ~12) != 0) throw new AssertionError("Invalid pillar bits");
            axis[i] = (byte) meta;
            return true;
        }

        void verify() {
            BitSet remaining = (BitSet) wood.clone();
            ArrayDeque<Integer> connected = new ArrayDeque<>();
            for (int i = wood.nextSetBit(0); i >= 0; i = wood.nextSetBit(i + 1)) {
                Block below = getBlock(X + (i & 15), (i >> 8) - 1, Z + ((i >> 4) & 15));
                if (below == SOIL || below == BlocksGTSR.prosperityRiverGravel) {
                    connected.add(i);
                    remaining.clear(i);
                }
            }
            flood(remaining, connected);
            check(remaining.isEmpty(), "Wood cannot reach soil through wood");
            for (int i = wood.nextSetBit(0); i >= 0; i = wood.nextSetBit(i + 1)) connected.add(i);
            remaining.or(leaves);
            flood(remaining, connected);
            check(remaining.isEmpty(), "Leaf cannot reach a log through face neighbours");
        }

        private static void flood(BitSet remaining, ArrayDeque<Integer> queue) {
            int[] steps = { 1, -1, 16, -16, 256, -256 };
            while (!queue.isEmpty()) {
                int at = queue.remove();
                for (int step : steps) {
                    int next = at + step;
                    if (!remaining.get(next) || Math.abs((at & 15) - (next & 15)) > 1
                        || Math.abs((at & 240) - (next & 240)) > 16) continue;
                    remaining.clear(next);
                    queue.add(next);
                }
            }
        }

        boolean giant(int form, int seed) {
            return MegaTreeForms
                .place(this, getSeed(), new StructureBuilder(sink), new Random(seed), X >> 4, Z >> 4, form, LOG, LEAF);
        }
    }

    private static void giants() {
        for (int form = ProsperityDecorPlacer.MEGA_GREATOAK; form <= ProsperityDecorPlacer.MEGA_BAYOU; form++) {
            int axes = 0, blocked = 0;
            for (int seed = 0; seed < 12; seed++) {
                Scene slope = Scene.make(-1);
                if (!slope.giant(form, seed)) continue;
                slope.verify();
                Scene replay = Scene.make(-1);
                int foot = slope.wood.nextSetBit(0) >> 8;
                for (int i = slope.wood.nextSetBit(0); i >= 0; i = slope.wood.nextSetBit(i + 1)) {
                    if ((i >> 8) <= foot + 1) {
                        Block below = slope.getBlock(X + (i & 15), (i >> 8) - 1, Z + ((i >> 4) & 15));
                        check(below == LOG || below == SOIL, "Hanging buttress");
                    }
                    if (slope.axis[i] == 4 || slope.axis[i] == 8) {
                        axes |= slope.axis[i];
                        // A bent leader can cross its own planting column. An obstacle on that column
                        // hides the soil, so target a bough outside every possible giant's footing.
                        int x = i & 15, z = (i >> 4) & 15;
                        if (x < 6 || x > 9 || z < 6 || z > 9) replay.barrier = i;
                    }
                }
                if (replay.barrier != 0) {
                    blocked++;
                    replay.giant(form, seed);
                    replay.verify();
                    check(!replay.wood.isEmpty(), "Blocked side branch erased the entire tree");
                }
            }
            check(axes == 12, "Both horizontal branch orientations required for form " + form);
            check(blocked > 0, "No outboard branch tested for form " + form);
        }
        Scene shallow = Scene.make(2);
        check(shallow.giant(ProsperityDecorPlacer.MEGA_BAYOU, 10), "Shallow bank rejected");
        shallow.verify();
        check(shallow.wood.nextSetBit(0) >> 8 == Y - 1, "Stilt roots must touch the riverbed");
        Scene deep = Scene.make(4);
        check(!deep.giant(ProsperityDecorPlacer.MEGA_BAYOU, 10) && deep.wood.isEmpty(), "Deep water tree");
    }

    private static void bentLeader() {
        int x = X + 8, z = Z + 8;
        for (int dir = 0; dir < 8; dir += 2) {
            int sx = x + ProsperityTree.DX[dir], sz = z + ProsperityTree.DZ[dir];
            for (int obstruction = 0; obstruction < 3; obstruction++) {
                Scene w = Scene.make(0);
                if (obstruction == 1) w.barrier = Scene.index(sx, Y + 7, sz);
                if (obstruction == 2) w.barrier = Scene.index(x, Y + 2, z);
                ProsperityTree tree = new ProsperityTree(w, new Random(dir), x, Y, z, 3, 8, false);
                tree.lean(dir, 4);
                tree.branch(dir, 5, 2, 1, 1, 1, 0);
                boolean placed = tree.plant(new StructureBuilder(w.sink), LOG, LEAF);
                if (obstruction == 2) {
                    check(!placed && w.wood.isEmpty() && w.leaves.isEmpty(), "Blocked foot left a partial tree");
                } else {
                    check(placed, "Bent tree rejected instead of using a clear leader");
                    boolean bent = obstruction == 0;
                    check(w.getBlock(bent ? sx : x, Y + 8, bent ? sz : z) == LOG, "Wrong leader position");
                    check(w.getBlock(bent ? x : sx, Y + 8, bent ? z : sz) == AIR, "Duplicate leader");
                    w.verify();
                }
            }
        }
    }

    private static void groundCover() {
        for (int tier = 0; tier < ProsperityDecorPlacer.VEG_TIERS_BY_ROSTER.length; tier++) {
            int plants = 0;
            for (int seed = 0; seed < 8; seed++) {
                Scene w = Scene.make(tier >= 3 ? 2 : -1);
                // A reserved lane crosses the middle of a slope or shallow pool. Never bypass the sink.
                BlockSink outside = (x, y, z, block, meta, flags) -> z != Z + 8
                    && w.sink.setBlock(x, y, z, block, meta, flags);
                ProsperityDecorPlacer.decorate(w, seed, X >> 4, Z >> 4, tier, outside, true);
                check(w.wood.isEmpty() && w.leaves.isEmpty(), "Tree in low-only habitat");
                for (int x = X; x < X + 16; x++) {
                    int floor = tier >= 3 ? Y : Y + Math.floorDiv(x - X - 8, 2);
                    check(w.cells[Scene.index(x, floor + 1, Z + 8)] == null, "Plant in reserved lane");
                }
                plants += w.plants;
            }
            check(plants > 0, "No ground cover sampled in tier " + tier);
        }
    }

    private static void fallenAndGarden() throws Exception {
        Method fallen = ContractSupport.method(
            ProsperityDecorPlacer.class,
            "placeFallenMarshLog",
            World.class,
            StructureBuilder.class,
            Random.class,
            int.class,
            int.class,
            int.class,
            int.class,
            int.class);
        int axes = 0;
        for (int seed = 0; seed < 32; seed++) {
            Scene w = Scene.make(0);
            w.barrier = Scene.index(X + 9, Y + 1, Z + 8);
            fallen.invoke(null, w, new StructureBuilder(w.sink), new Random(seed), X + 8, Z + 8, Y, X, Z);
            check(w.wood.cardinality() >= 2 && w.wood.cardinality() <= 5, "Truncated fallen log");
            int first = w.wood.nextSetBit(0);
            int step = w.wood.nextSetBit(first + 1) - first;
            check(step == 1 || step == 16, "Fallen log is not horizontal");
            for (int n = 0; n < w.wood.cardinality(); n++) {
                int i = first + n * step;
                check(w.wood.get(i) && w.axis[i] == (step == 1 ? 4 : 8), "Broken or misaligned fallen log");
                axes |= w.axis[i];
            }
        }
        check(axes == 12, "Missing fallen log orientation");
        Method garden = ContractSupport
            .method(CompactSceneDecor.class, "tree", World.class, int.class, int.class, int.class, int.class);
        Scene scene = Scene.make(0);
        scene.barrier = Scene.index(X + 10, Y + 4, Z + 8);
        garden.invoke(null, scene, X + 8, Y, Z + 8, 4);
        check(scene.wood.isEmpty() && scene.leaves.isEmpty(), "Industrial footprint preflight failed");
        scene.barrier = 0;
        garden.invoke(null, scene, X + 8, Y, Z + 8, 4);
        scene.verify();
        check(!scene.leaves.isEmpty(), "Empty garden");
    }

    public static void main(String[] args) throws Exception {
        BlocksGTSR.prosperitySurface = BlocksGTSR.prosperitySteppeTop = BlocksGTSR.prosperityForestTop = SOIL;
        BlocksGTSR.prosperitySwampTop = BlocksGTSR.prosperityWastesTop = SOIL;
        BlocksGTSR.prosperityRustLog = BlocksGTSR.prosperityCopperLog = LOG;
        BlocksGTSR.prosperityBrassLog = BlocksGTSR.prosperityMarshLog = LOG;
        BlocksGTSR.prosperityRustLeaves = BlocksGTSR.prosperityCopperLeaves = LEAF;
        BlocksGTSR.prosperityBrassLeaves = BlocksGTSR.prosperityMarshLeaves = LEAF;
        BlocksGTSR.prosperityTuftRust = BlocksGTSR.prosperityTuftCopper = PLANT;
        BlocksGTSR.prosperityTuftBristle = BlocksGTSR.prosperityTuftSedge = PLANT;
        BlocksGTSR.prosperityFlowerRust = BlocksGTSR.prosperityFlowerPatina = PLANT;
        BlocksGTSR.prosperityFlowerBrass = BlocksGTSR.prosperityFlowerMarsh = PLANT;
        BlocksGTSR.prosperityRiverGravel = new Block(Material.ground) {};
        BlocksGTSR.abyssalFluid = WATER;
        giants();
        bentLeader();
        groundCover();
        fallenAndGarden();
        int wooded = 0;
        for (int seed = 0; seed < 32; seed++) {
            Scene scene = Scene.make(-1);
            ProsperityDecorPlacer.decorate(scene, seed, X >> 4, Z >> 4, 1, scene.sink);
            scene.verify();
            if (!scene.leaves.isEmpty()) wooded++;
            Scene edge = Scene.make(0);
            for (int i = 0; i < 256; i++) edge.cells[((Y + 7) << 8) + i] = LEAF;
            ProsperityDecorPlacer.decorate(edge, seed, X >> 4, Z >> 4, 1, edge.sink, true);
            check(edge.plants > 0, "Forest floor under foliage stayed bare");
            check(edge.wood.isEmpty() && edge.leaves.isEmpty(), "Tall plants in protected chunk");
        }
        check(wooded > 0, "No trees sampled from production decoration pass");
        System.out.println("Prosperity trees: " + ContractSupport.checks() + " checks, " + wooded + " wooded samples");
    }
}
