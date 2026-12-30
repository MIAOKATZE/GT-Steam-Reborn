// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.util.Collections;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.WorldProvider;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.ChunkProviderServer;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.world.ChunkEvent;

import com.miaokatze.gtsr.BaseFixturePlayer;
import com.miaokatze.gtsr.BaseSparseWorld;
import com.miaokatze.gtsr.ContractSupport;
import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.dimension.framework.DimensionRegistrar;
import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority;
import com.miaokatze.gtsr.common.dimension.framework.GTSRDimensionDef;
import com.miaokatze.gtsr.common.dimension.prosperity.biome.ProsperityBiomeChunkRepair;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.ProsperityWorldGenerator;
import com.miaokatze.gtsr.common.dimension.prosperity.travel.SpacetimeTravel;
import com.miaokatze.gtsr.common.event.AbyssalFluidConversionHandler;
import com.miaokatze.gtsr.config.Config;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.Event;

/** Exercise the actual Forge registry, world writes and travel in an isolated VM. */
public final class ProsperityOwnershipContract {

    public static void main(String[] args) throws Exception {
        if (!ContractSupport.enterNativeBootstrap(ProsperityOwnershipContract.class, args)) return;
        set(Loader.instance(), "namedMods", Collections.emptyMap());
        BlocksGTSR.abyssalFluid = Blocks.lava;
        set(AbyssalFluidConversionHandler.class, "abyssalBucket", Items.lava_bucket);
        GTSRBiomeAuthority
            .recordAllocation(GTSRBiomeAuthority.BiomeId.WITHERED_RIVERBED, 199, 200, new BiomeGenBase(200, false) {});

        register(0, 178, true, false);
        verify(DimensionManager.createProviderFor(0), false);
        DimensionManager.registerDimension(80, 0);
        register(80, 178, true, false);
        verify(DimensionManager.createProviderFor(80), false);
        register(81, 0, true, false);
        verify(new WorldProviderProsperityRuins(), false);
        register(82, 178, false, false);
        verify(new WorldProviderProsperityRuins(), false);
        register(383, 471, true, true);
        verify(new WorldProviderSurface(), false);
        verify(DimensionManager.createProviderFor(383), true);
        Config.planDimension.prosperityDimension = false;
        verify(DimensionManager.createProviderFor(383), false);
        System.out.println("PASS Prosperity registration, population, biome repair, bucket conversion and travel");
    }

    private static void register(int id, int type, boolean enabled, boolean expected) {
        Config.prosperityDimId = id;
        Config.planDimension.prosperityDimension = enabled;
        GTSRDimensionDef def = new GTSRDimensionDef(
            GTSRBiomeAuthority.DIM_KEY_PROSPERITY,
            "Prosperity Ruins",
            0L,
            id,
            type,
            () -> Config.planDimension.prosperityDimension,
            WorldProviderProsperityRuins.class,
            ChunkProviderProsperityRuins::new);
        DimensionRegistrar.preInitDimensions(def);
        check(def.isEnabled() == expected, "registration result for " + id);
    }

    private static void verify(WorldProvider provider, boolean owned) throws Exception {
        Fixture world = allocate(Fixture.class);
        provider.setDimension(Config.prosperityDimId);
        set(world, "provider", provider);
        set(world, "worldInfo", allocate(WorldInfo.class));
        if (provider instanceof WorldProviderProsperityRuins) provider.registerWorld(world);
        set(world, "perWorldStorage", new MapStorage(null) {

            @Override
            public void setData(String id, WorldSavedData data) {
                super.setData(id, data);
                throw new PopulationWrite();
            }
        });
        boolean populated = false;
        try {
            allocate(ProsperityWorldGenerator.class).generate(null, 0, 20, world, null, null);
        } catch (PopulationWrite reached) {
            populated = true;
        }
        // Seed 1, block (0, 320) is dry riverbed. Only a real Prosperity chunk may migrate slot 199.
        Chunk chunk = new Chunk(world, 0, 20);
        chunk.getBiomeArray()[0] = (byte) 199;
        new ProsperityBiomeChunkRepair(provider.dimensionId).onChunkLoad(new ChunkEvent.Load(chunk));
        int biome = chunk.getBiomeArray()[0] & 255;
        for (Item filled : new Item[] { Items.water_bucket, Items.lava_bucket }) {
            FillBucketEvent place = world.bucket(filled);
            check(
                populated == owned && chunk.isModified == owned
                    && biome == (owned ? 200 : 199)
                    && world.writes == (owned ? 1 : 0)
                    && !place.isCanceled()
                    && place.getResult() == (owned ? Event.Result.ALLOW : Event.Result.DEFAULT)
                    && (owned ? place.result.getItem() == Items.bucket : place.result == null),
                "dim=" + provider.dimensionId
                    + " population="
                    + populated
                    + " biome="
                    + biome
                    + " placement="
                    + place.getResult());
        }
        FillBucketEvent scoop = world.bucket(Items.bucket);
        check(
            scoop.getResult() == Event.Result.ALLOW && scoop.result.getItem() == Items.lava_bucket && world.writes == 1,
            "existing source remains collectible across dimensions");
        if (!owned) rejectForeignLanding(provider);
    }

    @SuppressWarnings("unchecked")
    private static void rejectForeignLanding(WorldProvider provider) throws Exception {
        Map<Integer, WorldServer> worlds = (Map<Integer, WorldServer>) ContractSupport
            .get(DimensionManager.class, "worlds");
        WorldServer foreign = allocate(WorldServer.class);
        set(foreign, "provider", provider);
        foreign.theChunkProviderServer = new ChunkProviderServer(foreign, null, null) {

            @Override
            public Chunk loadChunk(int x, int z) {
                throw new AssertionError("landing search touched foreign dimension " + provider.dimensionId);
            }
        };
        worlds.put(provider.dimensionId, foreign);
        try {
            check(SpacetimeTravel.findProsperityLanding() == null, "foreign dimension offered as destination");
        } finally {
            worlds.remove(provider.dimensionId);
        }
    }

    // Stop after the first concrete population write, before structure planning or terrain access.
    private static final class PopulationWrite extends RuntimeException {
    }

    private static final class Fixture extends BaseSparseWorld {

        int writes;

        FillBucketEvent bucket(Item item) {
            writes = 0;
            EntityPlayer player = allocate(BaseFixturePlayer.class);
            player.capabilities = new PlayerCapabilities();
            MovingObjectPosition hit = new MovingObjectPosition(0, 64, 0, 1, Vec3.createVectorHelper(0, 64, 0));
            FillBucketEvent event = new FillBucketEvent(player, new ItemStack(item), this, hit);
            allocate(AbyssalFluidConversionHandler.class).onFillBucket(event);
            return event;
        }

        @Override
        public long getSeed() {
            return 1;
        }

        @Override
        public Block getBlock(int x, int y, int z) {
            return y == 64 ? BlocksGTSR.abyssalFluid : Blocks.air;
        }

        @Override
        public int getBlockMetadata(int x, int y, int z) {
            return 0;
        }

        @Override
        public boolean canMineBlock(EntityPlayer player, int x, int y, int z) {
            return true;
        }

        @Override
        public boolean setBlock(int x, int y, int z, Block block, int metadata, int flags) {
            writes++;
            return true;
        }
    }
}
