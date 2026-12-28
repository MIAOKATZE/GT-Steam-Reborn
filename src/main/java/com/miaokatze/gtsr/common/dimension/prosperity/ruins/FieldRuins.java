// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.ruins;

import java.util.function.IntBinaryOperator;

import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.prosperity.DeepValley;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SealedChestLoot;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.RelicShapes.Kind;

/** A derelict work site belongs to a single chunk. Neither selection nor construction reads its neighbours. */
final class FieldRuins implements RelicShapes.Part {

    private static final int[] DX = { 0, 0, -1, 1 };
    private static final int[] DZ = { -1, 1, 0, 0 };
    private static final Kind[] MINE = { Kind.WINCH, Kind.MINE_PORTAL, Kind.ORE_CHUTE, Kind.PUMP_FRAME };
    private static final Kind[] BANK = { Kind.LANDING, Kind.FLOODGATE, Kind.PUMP_FRAME, Kind.LANDING };
    private static final Kind[] FOREST = { Kind.LOG_SHED, Kind.LOG_SHED, Kind.WAYSTATION, Kind.BROKEN_WALL };
    private static final Kind[] WASTE = { Kind.WIND_TOWER, Kind.KILN, Kind.CISTERN, Kind.ORE_CHUTE };
    private static final Kind[] PLAIN = { Kind.WAYSTATION, Kind.WIND_TOWER, Kind.BROKEN_WALL, Kind.WINCH };

    final int x, z;
    final long detail;
    final boolean valley;
    private final int[] ground = new int[49];
    private int floor, front;
    private BlockSink sink;
    private boolean placed, complete = true;

    static boolean place(World world, long seed, int cx, int cz, int tier, BlockSink sink) {
        FieldRuins site = candidate(seed, cx, cz);
        if (site == null || !site.fit((x, z) -> ProsperityDecorPlacer.constructionGround(world, seed, x, z, 12))
            || MegaTreeAnchors.coversChunk(seed, cx, cz)) return false;
        site.build(
            site.kind(seed, tier),
            (x, y, z, key, meta, flags) -> sink.setBlock(x, y, z, RemasterRuntime.resolve((String) key), meta, flags));
        int reward = site.reward();
        if (site.placed && site.complete && reward != 0) {
            SealedChestLoot.place(world, sink, site.x, site.floor + 1, site.z, reward == 2, seed, 2 + site.front);
        }
        return site.placed;
    }

    private static long rank(long seed, int cx, int cz) {
        return GTSRWorldgenHash.splitmix64(GTSRWorldgenHash.cellSeed(seed, cx, cz, 0x7D06AB114DF6957BL));
    }

    private static int anchor(int chunk, long bits) {
        return (chunk << 4) + 5 + (int) ((bits & 255) % 6);
    }

    // A local maximum spaces the silhouettes without a grid. Narrow valley floors compete only along shared edges.
    static FieldRuins candidate(long seed, int cx, int cz) {
        long rank = rank(seed, cx, cz);
        if (rank < 0) return null;
        int x = anchor(cx, rank), z = anchor(cz, rank >>> 8);
        boolean valley = DeepValley.floorAt(seed, x, z);
        if (!valley && (rank < 0x6000000000000000L || DeepValley.contains(seed, x, z))) return null;
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                if ((i == 0 && j == 0) || (valley && i * j != 0)) continue;
                long other = rank(seed, cx + i, cz + j);
                if (other >= rank
                    && (!valley || DeepValley.floorAt(seed, anchor(cx + i, other), anchor(cz + j, other >>> 8))))
                    return null;
            }
        }
        return new FieldRuins(x, z, GTSRWorldgenHash.splitmix64(rank), valley);
    }

    FieldRuins(int x, int z, long detail, boolean valley) {
        this.x = x;
        this.z = z;
        this.detail = detail;
        this.valley = valley;
    }

    Kind kind(long seed, int tier) {
        int pick = (int) (detail >>> 4 & 3);
        if (valley) return MINE[pick];
        if (tier == 3 || GTSRVoronoiRiverField.isSanzuColumn(seed, x, z)) return BANK[pick];
        if (GTSRVoronoiRiverField.isDryRiverColumn(seed, x, z)) return pick < 2 ? Kind.CISTERN : Kind.PUMP_FRAME;
        return (tier == 2 ? WASTE : tier == 1 ? FOREST : PLAIN)[pick];
    }

    int reward() {
        int roll = (int) (detail & 15);
        return roll == 0 ? 2 : roll <= 4 ? 1 : 0;
    }

    boolean fit(IntBinaryOperator height) {
        int low = Integer.MAX_VALUE;
        floor = 0;
        for (int i = 0; i < ground.length; i++) {
            int top = height.applyAsInt(x + i % 7 - 3, z + i / 7 - 3);
            if (top < 1) return false;
            ground[i] = top;
            floor = Math.max(floor, top);
            low = Math.min(low, top);
            if (floor - low > 3) return false;
        }
        // Preserve the hillside. Face an existing walkable two-step approach, rotating ties per site.
        int best = 3;
        for (int i = 0; i < 4; i++) {
            int dir = ((int) (detail >>> 6) + i) & 3;
            int dx = DX[dir], dz = DZ[dir];
            int first = height.applyAsInt(x + 4 * dx, z + 4 * dz);
            if (Math.abs(first - floor) > 1) continue;
            int next = height.applyAsInt(x + 5 * dx, z + 5 * dz);
            if (Math.abs(next - first) > 1) continue;
            int cost = Math.abs(first - floor) + Math.abs(next - first);
            if (cost < best) {
                front = dir;
                best = cost;
            }
        }
        return best < 3;
    }

    void build(Kind kind, BlockSink sink) {
        this.sink = sink;
        RelicShapes.build(kind, detail, this);
    }

    @Override
    public void put(int u, int y, int v, String block, int meta) {
        int dx = u * DZ[front] + v * DX[front], dz = v * DZ[front] - u * DX[front];
        int start = y == 0 ? Math.min(0, ground[24 + dx + 7 * dz] + 1 - floor) : y;
        for (int dy = start; dy <= y; dy++) {
            boolean wrote = sink.setBlock(x + dx, floor + dy, z + dz, block, meta, BlockSink.FLAG_POPULATE);
            placed |= wrote;
            complete &= wrote;
        }
    }
}
