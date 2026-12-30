// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.MobSpawnerBaseLogic;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityMobSpawner;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.event.world.ChunkEvent;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoSpecies;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** The wild swarm uses vanilla timing and local population limits, independently of sealed ruin objectives. */
public final class BranchBeeSpawner extends MobSpawnerBaseLogic {

    public static final int COUNT = 8;
    public static final String NODE = "beeSpawner82:", BLOCK = "gtsr:draft6_spawner_fragile";
    private final TileRemasterNode tile;

    BranchBeeSpawner(TileRemasterNode tile, int delay) {
        this.tile = tile;
        NBTTagCompound n = new NBTTagCompound();
        n.setString("EntityId", EchoSpecies.entityName(EchoKind.DR18));
        n.setShort("Delay", (short) Math.max(-1, Math.min(800, delay)));
        n.setShort("SpawnCount", (short) 2);
        n.setShort("MaxNearbyEntities", (short) 6);
        n.setShort("SpawnRange", (short) 6);
        n.setShort("RequiredPlayerRange", (short) 16);
        n.setShort("MinSpawnDelay", (short) 400);
        n.setShort("MaxSpawnDelay", (short) 800);
        readFromNBT(n);
    }

    @Override
    public Entity func_98265_a(Entity entity) {
        if (!(entity instanceof EntityOldEcho)) return null;
        EntityOldEcho bee = (EntityOldEcho) entity;
        double x = bee.posX, y = bee.posY, z = bee.posZ;
        bee.initializeEcho(EchoKind.DR18, "", tile.xCoord + .5, tile.yCoord + 1, tile.zCoord + .5, false);
        bee.setPosition(x, y, z);
        getSpawnerWorld().spawnEntityInWorld(bee);
        return bee;
    }

    @Override
    public void func_98267_a(int event) {
        tile.markDirty();
    }

    @Override
    public World getSpawnerWorld() {
        return tile.getWorldObj();
    }

    @Override
    public int getSpawnerX() {
        return tile.xCoord;
    }

    @Override
    public int getSpawnerY() {
        return tile.yCoord;
    }

    @Override
    public int getSpawnerZ() {
        return tile.zCoord;
    }

    public static boolean place(World world, int x, int y, int z, int delay) {
        RemasterBlock cage = RemasterBlocks.get(BLOCK);
        if (world.isRemote || cage == null || !world.setBlock(x, y, z, cage, 0, 2)) return false;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (!(tile instanceof TileRemasterNode)) return false;
        ((TileRemasterNode) tile).initializeBees(delay);
        return true;
    }

    public static final class Upgrade {

        @SubscribeEvent
        public void onChunkLoad(ChunkEvent.Load event) {
            World world = event.world;
            if (world.isRemote || !(world.provider instanceof WorldProviderProsperityRuins)) return;
            Chunk chunk = event.getChunk();
            List<TileEntityMobSpawner> old = null;
            for (Object entry : chunk.chunkTileEntityMap.values()) {
                if (entry == null || entry.getClass() != TileEntityMobSpawner.class) continue;
                if (old == null) old = new ArrayList<>();
                old.add((TileEntityMobSpawner) entry);
            }
            if (old == null) return;
            for (TileEntityMobSpawner tile : old) {
                int x = tile.xCoord, y = tile.yCoord, z = tile.zCoord;
                if (tile.isInvalid() || (x >> 4) != chunk.xPosition
                    || (z >> 4) != chunk.zPosition
                    || world.getBlock(x, y, z) != Blocks.mob_spawner
                    || world.getTileEntity(x, y, z) != tile) continue;
                NBTTagCompound n = new NBTTagCompound();
                tile.writeToNBT(n);
                NBTTagCompound bee = n.getCompoundTag("SpawnData");
                NBTTagList choices = n.getTagList("SpawnPotentials", 10);
                if (EntityList.stringToClassMapping.get(n.getString("EntityId")) != EntityOldEcho.class
                    || choices.tagCount() != 1
                    || !n.getString("EntityId")
                        .equals(
                            choices.getCompoundTagAt(0)
                                .getString("Type"))
                    || !bee.equals(
                        choices.getCompoundTagAt(0)
                            .getCompoundTag("Properties"))
                    || !EchoKind.DR18.code.equals(bee.getString("echoKind"))
                    || !bee.getBoolean("echoInitialized")
                    || !bee.getString("encounter")
                        .isEmpty()
                    || bee.getDouble("ax") != x + .5
                    || bee.getDouble("ay") != y + 1
                    || bee.getDouble("az") != z + .5
                    || n.getShort("SpawnCount") != 2
                    || n.getShort("MaxNearbyEntities") != 6
                    || n.getShort("SpawnRange") != 6
                    || n.getShort("RequiredPlayerRange") != 16
                    || n.getShort("MinSpawnDelay") != 400
                    || n.getShort("MaxSpawnDelay") != 800) continue;
                if (ForgottenLakeEncounterData.get(world)
                    .ownsBeeCage(world, x, y, z)) place(world, x, y, z, n.getShort("Delay"));
            }
        }
    }
}
