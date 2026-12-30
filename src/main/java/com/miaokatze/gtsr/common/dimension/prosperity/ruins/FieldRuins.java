// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.ruins;

import java.util.function.IntBinaryOperator;

import net.minecraft.block.material.Material;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority.BiomeId;
import com.miaokatze.gtsr.common.dimension.framework.structure.BlockSink;
import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.prosperity.ChunkProviderProsperityRuins;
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
    // Two terrain-specific forms, two local landmarks and remains shared with older expeditions.
    private static final Kind[] PLAIN = { Kind.TERRACE_BUTTRESS, Kind.WEIGHBRIDGE, Kind.WIND_VANE, Kind.STOCK_PEN,
        Kind.WAYSTATION, Kind.BROKEN_WALL };
    private static final Kind[] FOREST = { Kind.LOG_SLIDE, Kind.SAWBENCH, Kind.RESIN_TAP, Kind.CANOPY_LOOKOUT,
        Kind.LOG_SHED, Kind.WAYSTATION };
    private static final Kind[] WASTE = { Kind.SAND_BAFFLES, Kind.SUN_DIAL, Kind.CONDENSER_FINS, Kind.SOLAR_STILL,
        Kind.WIND_TOWER, Kind.KILN, Kind.CISTERN };
    private static final Kind[] MARSH = { Kind.PADDLE_WHEEL, Kind.PEAT_RACK, Kind.VENT_STACKS, Kind.GROUNDED_SKIFF,
        Kind.FLOODGATE, Kind.LANDING };

    final int x, z;
    final long detail;
    final boolean valley;
    private final int[] ground = new int[49];
    private int floor, front, relief;
    private boolean waterside, uphillBehind;
    private BlockSink sink;
    private boolean placed, complete = true;

    static boolean place(World world, long seed, int cx, int cz, BlockSink sink) {
        FieldRuins site = candidate(seed, cx, cz);
        if (site == null) return false;
        // Sample the exact anchor, including lake / riverbed overrides, not the smoothed vegetation band.
        BiomeId biome = ChunkProviderProsperityRuins.identityOf(
            world.getWorldChunkManager()
                .getBiomeGenAt(site.x, site.z));
        if (biome == null
            || (biome == BiomeId.SANZU_RIVER && GTSRVoronoiRiverField.islandPillarAt(seed, site.x, site.z)))
            return false;
        boolean sediment = biome == BiomeId.SANZU_RIVER || biome == BiomeId.WITHERED_RIVERBED;
        boolean bank = biome == BiomeId.FUMAROLE_SWAMP || biome == BiomeId.SANZU_RIVER;
        if (!site.fit(
            (x, z) -> ProsperityDecorPlacer.constructionGround(world, seed, x, z, 12, sediment),
            bank ? (x, z) -> waterLevel(world, x, z) : null) || MegaTreeAnchors.coversChunk(seed, cx, cz)) return false;
        site.build(
            site.kind(biome),
            (x, y, z, key, meta, flags) -> sink.setBlock(x, y, z, RemasterRuntime.resolve((String) key), meta, flags));
        int reward = site.reward();
        if (site.placed && site.complete && reward != 0) {
            SealedChestLoot.place(world, sink, site.x, site.floor + 1, site.z, reward == 2, seed, 2 + site.front);
        }
        return site.placed;
    }

    private static int waterLevel(World world, int x, int z) {
        int y = world.getHeightValue(x, z) - 1;
        if (y < 1 || y > 200) return -1;
        // A fluid with zero light opacity need not be included in the height map.
        if (world.getBlock(x, y + 1, z)
            .getMaterial() == Material.water) return y + 1;
        return world.getBlock(x, y, z)
            .getMaterial() == Material.water ? y : -1;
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
        if (!valley && (rank < 0x5000000000000000L || DeepValley.contains(seed, x, z))) return null;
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

    Kind kind(BiomeId biome) {
        int pick = (int) (detail >>> 4 & 3);
        if (valley) return MINE[pick];
        if (biome == BiomeId.SANZU_RIVER) return waterside ? Kind.SLIPWAY : Kind.LAKE_BEACON;
        if (biome == BiomeId.WITHERED_RIVERBED) return pick < 2 ? Kind.BRIDGE_STUB : Kind.SAND_SCREEN;
        Kind[] local = biome == BiomeId.GEARWORK_FOREST ? FOREST
            : biome == BiomeId.BRASS_WASTES ? WASTE : biome == BiomeId.FUMAROLE_SWAMP ? MARSH : PLAIN;
        if (local == MARSH && waterside) return Kind.PADDLE_WHEEL;
        int roll = (int) (detail >>> 8 & 7);
        if (roll < 3) {
            if (local != MARSH && uphillBehind) return local[0];
            if (relief <= 1) return local[1];
        }
        if (roll >= 6) return local[4 + pick % (local.length - 4)];
        return local[2 + (pick & 1)];
    }

    int reward() {
        int roll = (int) (detail & 15);
        return roll == 0 ? 2 : roll <= 4 ? 1 : 0;
    }

    boolean fit(IntBinaryOperator height, IntBinaryOperator water) {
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
        relief = floor - low;
        int best = Integer.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            int dir = ((int) (detail >>> 6) + i) & 3;
            int dx = DX[dir], dz = DZ[dir];
            int first = height.applyAsInt(x + 4 * dx, z + 4 * dz);
            if (Math.abs(first - floor) > 1) continue;
            int next = height.applyAsInt(x + 5 * dx, z + 5 * dz);
            if (Math.abs(next - first) > 1) continue;
            boolean wet = water != null && nearWater(water, dx, dz);
            int step = 3 * (dx + 7 * dz);
            boolean slope = relief >= 2 && ground[24 - step] > ground[24 + step];
            int cost = Math.abs(first - floor) + Math.abs(next - first) - (wet ? 6 : slope ? 3 : 0);
            if (cost < best) {
                waterside = wet;
                uphillBehind = slope;
                front = dir;
                best = cost;
            }
        }
        return best != Integer.MAX_VALUE;
    }

    // Look just beyond the rear edge, still inside the owning chunk. Never put a foundation in the water.
    private boolean nearWater(IntBinaryOperator water, int dx, int dz) {
        for (int back = 4; back <= 7; back++) {
            if (((x - back * dx) >> 4) != (x >> 4) || ((z - back * dz) >> 4) != (z >> 4)) break;
            for (int side = -2; side <= 2; side++) {
                int level = water.applyAsInt(x - back * dx + side * dz, z - back * dz - side * dx);
                if (level > 0 && level <= floor && floor - level <= 3) return true;
            }
        }
        return false;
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
