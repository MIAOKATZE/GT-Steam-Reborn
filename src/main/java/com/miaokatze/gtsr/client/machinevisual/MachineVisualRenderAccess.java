// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.
package com.miaokatze.gtsr.client.machinevisual;

import net.minecraft.block.Block;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraftforge.common.util.ForgeDirection;

import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

/** A capture's native light samples, retained without a world reference for local invalidation. */
final class MachineVisualRenderAccess implements IBlockAccess {

    private static final int LIMIT = 32768;
    private final Long2IntOpenHashMap[] lighting = new Long2IntOpenHashMap[16];
    private Long2BooleanOpenHashMap opacity;
    private IBlockAccess source;
    private int entries;
    private boolean moving;
    private int cx, cy, cz, exposed;

    boolean begin(IBlockAccess next) {
        if (source != null) return false;
        source = next;
        entries = 0;
        moving = false;
        if (opacity != null) opacity.clear();
        for (Long2IntOpenHashMap cache : lighting) if (cache != null) cache.clear();
        return true;
    }

    void end() {
        source = null;
    }

    void movingBlock(int x, int y, int z) {
        moving = true;
        cx = x;
        cy = y;
        cz = z;
        exposed = -1;
    }

    @Override
    public int getLightBrightnessForSkyBlocks(int x, int y, int z, int minimum) {
        int nativeLight = sample(x, y, z, minimum);
        // A rotor's palette cell or a face uncovered by motion can still be inside solid terrain.
        // Keep native AO diagonals, dark air/glass and all nonzero neighbour light intact.
        if (nativeLight != 0 || !moving || Math.abs(x - cx) + Math.abs(y - cy) + Math.abs(z - cz) > 1)
            return nativeLight;
        // A glass/solid swap can change the fallback decision without changing either light channel.
        boolean solid = source.getBlock(x, y, z)
            .isOpaqueCube();
        if (opacity == null) opacity = new Long2BooleanOpenHashMap();
        opacity.put(position(x, y, z), solid);
        if (!solid) return nativeLight;
        if (exposed < 0) {
            int sky = 0, block = 0;
            for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
                int light = sample(cx + side.offsetX, cy + side.offsetY, cz + side.offsetZ, 0);
                sky = Math.max(sky, light >>> 16);
                block = Math.max(block, light & 65535);
            }
            exposed = sky << 16 | block;
        }
        return exposed;
    }

    boolean changed(IBlockAccess world) {
        for (int minimum = 0; minimum < lighting.length; minimum++) {
            Long2IntOpenHashMap cache = lighting[minimum];
            if (cache == null) continue;
            var samples = cache.long2IntEntrySet()
                .fastIterator();
            while (samples.hasNext()) {
                var entry = samples.next();
                long key = entry.getLongKey();
                int x = (int) (key >> 38), y = (int) (key << 52 >> 52), z = (int) (key << 26 >> 38);
                if (world.getLightBrightnessForSkyBlocks(x, y, z, minimum) != entry.getIntValue()) return true;
                if (opacity != null && opacity.containsKey(key)
                    && world.getBlock(x, y, z)
                        .isOpaqueCube() != opacity.get(key))
                    return true;
            }
        }
        return false;
    }

    private static long position(int x, int y, int z) {
        return ((long) x & 0x3ffffffL) << 38 | ((long) z & 0x3ffffffL) << 12 | (long) y & 0xfffL;
    }

    private int sample(int x, int y, int z, int minimum) {
        // Outside vanilla coordinate/light ranges, preserve the delegate's exact behavior without a packed key.
        if (x < -33554432 || x > 33554431
            || z < -33554432
            || z > 33554431
            || y < -2048
            || y > 2047
            || minimum < 0
            || minimum > 15) return source.getLightBrightnessForSkyBlocks(x, y, z, minimum);
        Long2IntOpenHashMap cache = lighting[minimum];
        if (cache == null) {
            cache = new Long2IntOpenHashMap();
            cache.defaultReturnValue(-1);
            lighting[minimum] = cache;
        }
        long key = position(x, y, z);
        int result = cache.get(key);
        if (result != -1) return result;
        result = source.getLightBrightnessForSkyBlocks(x, y, z, minimum);
        if (result != -1 && entries < LIMIT) {
            cache.put(key, result);
            entries++;
        }
        return result;
    }

    @Override
    public Block getBlock(int x, int y, int z) {
        return source.getBlock(x, y, z);
    }

    @Override
    public TileEntity getTileEntity(int x, int y, int z) {
        return source.getTileEntity(x, y, z);
    }

    @Override
    public int getBlockMetadata(int x, int y, int z) {
        return source.getBlockMetadata(x, y, z);
    }

    @Override
    public int isBlockProvidingPowerTo(int x, int y, int z, int side) {
        return source.isBlockProvidingPowerTo(x, y, z, side);
    }

    @Override
    public boolean isAirBlock(int x, int y, int z) {
        return source.isAirBlock(x, y, z);
    }

    @Override
    public BiomeGenBase getBiomeGenForCoords(int x, int z) {
        return source.getBiomeGenForCoords(x, z);
    }

    @Override
    public int getHeight() {
        return source.getHeight();
    }

    @Override
    public boolean extendedLevelsInChunkCache() {
        return source.extendedLevelsInChunkCache();
    }

    @Override
    public boolean isSideSolid(int x, int y, int z, ForgeDirection side, boolean fallback) {
        return source.isSideSolid(x, y, z, side, fallback);
    }
}
