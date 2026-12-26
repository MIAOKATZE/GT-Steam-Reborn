// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.ChunkEvent;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.architecture.RuinsArchitecture;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.BranchBeeSpawner;
import com.miaokatze.gtsr.common.dimension.prosperity.travel.SpacetimeTravel;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.registry.EntityRegistry;
import cpw.mods.fml.common.registry.GameRegistry;

public final class ForgottenLakeEncounterRegistry {

    public static BlockSealedChest sealedChest;
    public static BlockUnsealedChest unsealedChest;
    private static boolean registered;

    public static void registerBlocks() {
        sealedChest = new BlockSealedChest();
        GameRegistry.registerBlock(sealedChest, "SealedChest");
        GameRegistry.registerTileEntity(TileEntitySealedChest.class, "gtsr.sealedChest");
        unsealedChest = new BlockUnsealedChest();
        GameRegistry.registerBlock(unsealedChest, "UnsealedChest");
        GameRegistry.registerTileEntity(TileEntityUnsealedChest.class, "gtsr.unsealedChest");
        com.miaokatze.gtsr.common.dimension.prosperity.echo.RuinMechanisms.register();
    }

    public static final class CourtReload {

        @SubscribeEvent
        public void startTracking(PlayerEvent.StartTracking event) {
            if (!(event.entityPlayer instanceof EntityPlayerMP viewer)
                || !(viewer.worldObj.provider instanceof WorldProviderProsperityRuins)) return;
            if (event.target instanceof EntitySilentKing king) king.onStartTracking(viewer);
            else if (event.target instanceof EntityOldEcho echo) echo.onStartTracking(viewer);
            else if (event.target instanceof EntityPlayerMP victim) EntitySilentKing.trackingPlayer(viewer, victim);
        }

        @SubscribeEvent
        public void onLoad(ChunkEvent.Load event) {
            if (event.world.isRemote || !(event.world.provider instanceof WorldProviderProsperityRuins)) return;
            ForgottenLakeEncounterData.get(event.world)
                .refreshSlice(event.world, event.getChunk().xPosition, event.getChunk().zPosition);
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void useLamp(PlayerInteractEvent event) {
            World world = event.world;
            if (event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK || event.useBlock == Event.Result.DENY
                || world == null
                || world.isRemote
                || !(world.provider instanceof WorldProviderProsperityRuins)
                || !(event.entityPlayer instanceof EntityPlayerMP player)
                || player.worldObj != world
                || player.getDistanceSq(event.x + .5, event.y + .5, event.z + .5) > 36
                || !world.blockExists(event.x, event.y, event.z)
                || world.getBlock(event.x, event.y, event.z) != RuinsArchitecture.get("amber_lamp")
                || world.getBlockMetadata(event.x, event.y, event.z) != RoyalAscent.LAMP_META) return;
            ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(world);
            int ax = event.x - RoyalAscent.LAMP_X;
            for (int side = -1; side <= 1; side += 2) {
                int az = event.z - side * RoyalAscent.LAMP_SIDE;
                String id = ForgottenLakeEncounterStructure.encounterId(world, ax, az);
                int[] bounds = data.returnBounds(id, event.y);
                if (bounds == null) continue;
                if (player.getHeldItem() != null) {
                    if (!player.isSneaking())
                        player.addChatMessage(new ChatComponentTranslation("encounter.return.hint"));
                    return;
                }
                event.setCanceled(true);
                int room = data.lastClearedRoom(id);
                if (room < 0) {
                    player.addChatMessage(new ChatComponentTranslation("encounter.return.locked"));
                    return;
                }
                int[] p = ForgottenLakeEncounterStructure.platform(ax, az, bounds[0], bounds[1], room);
                boolean moved = SpacetimeTravel.returnToRoom(player, p[0], p[1] + 1, p[2], room * 45F);
                player.addChatMessage(
                    new ChatComponentTranslation(
                        moved ? "encounter.return.arrived" : "encounter.return.blocked",
                        room + 1));
                return;
            }
        }
    }

    public static void preInit() {
        if (registered) return;
        Object mod = Loader.instance()
            .getIndexedModList()
            .get(GTSteamReborn.MODID)
            .getMod();
        EntityRegistry.registerModEntity(EntityResidualOathguard.class, "ResidualOathguard", 40, mod, 96, 3, true);
        EntityRegistry.registerModEntity(EntitySilentKing.class, "SilentKing", 41, mod, 160, 1, true);
        EntityRegistry.registerModEntity(
            com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho.class,
            "OldEcho",
            42,
            mod,
            192,
            2,
            true);
        EntityRegistry.registerModEntity(
            com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoCombatProjectile.class,
            "EchoCombatProjectile",
            43,
            mod,
            96,
            1,
            true);
        com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoWorldEvents echoes = new com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoWorldEvents();
        MinecraftForge.EVENT_BUS.register(echoes);
        MinecraftForge.EVENT_BUS.register(new BranchBeeSpawner.Upgrade());
        MinecraftForge.EVENT_BUS.register(new CourtReload());
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(echoes);
        EncounterNetwork.register();
        com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects.register();
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(new EncounterProgress());
        registered = true;
    }
}
