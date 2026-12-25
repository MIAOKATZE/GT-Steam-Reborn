// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.IIcon;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.chunk.Chunk;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.client.echo.ArenaSurface.Tile;
import com.miaokatze.gtsr.client.echo.BossFieldMesh.Style;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;

class ArenaSurfaceTest {

    private static final ArenaSurface.Sampler FLAT = (x, y, z) -> new Tile(x, (int) y, z, null, null, 0xFFFFFF, 1);

    @Test
    void everyFootprintKeepsItsRefugeAndReturnsAllPavingBeforeExpiry() {
        for (Style style : Style.values()) for (int shape = 0; shape <= CombatGeometry.CHAIN; shape++) {
            CombatGeometry g = new CombatGeometry(
                shape,
                -19.3,
                74,
                7,
                22,
                -15,
                7,
                shape == CombatGeometry.RING ? 5 : 0);
            for (int seed = 0; seed < 64; seed++) {
                ArenaSurface fx = new ArenaSurface(style, 17, 0);
                fx.scatter(g, seed, 10, 3, 0, 75, 0, FLAT);
                assertTrue(fx.size > 0 && fx.size <= fx.probes && fx.probes <= 17);
                Set<Long> occupied = new HashSet<>();
                for (int i = 0; i < fx.size; i++) {
                    Tile tile = fx.tiles[i];
                    assertTrue(occupied.add((long) tile.x << 32 | (tile.z & 0xffffffffL)));
                    assertTrue(g.contains(tile.x + .5, tile.y, tile.z + .5));
                    assertTrue(tile.start >= 0 && tile.end > tile.start && tile.end <= 10);
                    tile.pose(style, (tile.start + tile.end) * .5);
                    assertEquals(1, tile.alpha);
                    assertTrue(tile.lift > 0 && tile.lift < 1.5);
                    assertTrue(tile.width > 0 && tile.width < .5);
                    assertTrue(style == Style.MIRROR ? tile.shift < 0 : tile.shift > 0);
                    for (double age : new double[] { 0, tile.start, tile.end, 10 }) {
                        tile.pose(style, age);
                        assertEquals(
                            0,
                            tile.alpha + tile.lift + Math.abs(tile.shift) + Math.abs(tile.pitch) + Math.abs(tile.spin));
                    }
                }
            }
        }
    }

    @Test
    void longCutsSampleNearTheObserverWithStableParticleReduction() {
        CombatGeometry lane = new CombatGeometry(CombatGeometry.LINE, -64, 82, 0, 64, 0, 1.5, 0);
        ArenaSurface full = new ArenaSurface(Style.FOUNDRY, 64, 0);
        ArenaSurface reduced = new ArenaSurface(Style.FOUNDRY, 64, 1);
        for (ArenaSurface fx : new ArenaSurface[] { full, reduced }) fx.scatter(lane, 112, 10, 3, 0, 82, 0, FLAT);
        assertTrue(reduced.size > 0 && reduced.size < full.size);
        for (int i = 0; i < reduced.size; i++) {
            assertEquals(full.tiles[i].x, reduced.tiles[i].x);
            assertEquals(full.tiles[i].z, reduced.tiles[i].z);
            assertEquals(full.tiles[i].start, reduced.tiles[i].start);
        }
        ArenaSurface distant = new ArenaSurface(Style.FOUNDRY, 64, 0);
        distant.scatter(lane, 112, 10, 3, 0, 82, -80, FLAT);
        assertEquals(0, distant.probes);
        ArenaSurface missing = new ArenaSurface(Style.FOUNDRY, 3, 0);
        missing.scatter(lane, 112, 10, 3, 0, 82, 0, (x, y, z) -> null);
        assertTrue(missing.probes > 0 && missing.probes <= 3);
        assertEquals(0, missing.size);
    }

    @Test
    void onlyExposedLoadedCubesMaySupplyTextureAndLight() {
        Column column = new Column();
        assertNull(ArenaSurface.sample(column, -1, 80, -2, 4));
        assertEquals(0, column.reads);
        column.isChunkLoaded = true;
        column.cover = new Block(Material.water) {};
        assertNull(ArenaSurface.sample(column, -1, 80, -2, 4));
        column.cover = new Block(Material.rock) {

            @Override
            public boolean hasTileEntity(int meta) {
                return meta == 7;
            }

            @Override
            public IIcon getIcon(int face, int meta) {
                throw new AssertionError("sampled machinery");
            }
        };
        assertNull(ArenaSurface.sample(column, -1, 80, -2, 4));
        column.cover = column.air;
        Tile tile = ArenaSurface.sample(column, -1, 80, -2, 4);
        assertNotNull(tile);
        assertSame(column.top, tile.top);
        assertSame(column.side, tile.side);
        assertEquals(80, tile.y);
        assertEquals(.5 + 12 / 30D, tile.light);
    }

    private static final class Column extends Chunk {

        final IIcon top = new TextureAtlasSprite("top") {}, side = new TextureAtlasSprite("side") {};
        final Block air = new Block(Material.air) {};
        final Block floor = new Block(Material.rock) {

            @Override
            public IIcon getIcon(int face, int meta) {
                assertEquals(7, meta);
                return face == 1 ? top : side;
            }
        };
        int reads;
        Block cover;

        Column() {
            super(null, -1, -1);
        }

        @Override
        public Block getBlock(int x, int y, int z) {
            assertEquals(15, x);
            assertEquals(14, z);
            reads++;
            return y > 80 ? air : y == 80 ? cover : floor;
        }

        @Override
        public int getBlockMetadata(int x, int y, int z) {
            return 7;
        }

        @Override
        public int getSavedLightValue(EnumSkyBlock type, int x, int y, int z) {
            assertEquals(80, y);
            return type == EnumSkyBlock.Sky ? 15 : 12;
        }
    }
}
