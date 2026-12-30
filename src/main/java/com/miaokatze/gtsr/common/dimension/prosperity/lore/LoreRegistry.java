// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.stats.Achievement;
import net.minecraft.util.DamageSource;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.AchievementPage;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.register.CreativeTabManager;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.registry.GameRegistry;

/** Statistics own chapter access; the persisted flag owns only the first gift. */
public final class LoreRegistry {

    public static final String GIFT_KEY = "gtsr.prosperityHistoryGiven";
    public static ItemProsperityJournal journal;
    public static Item causalFragment, heterogeneousCore;
    public static Achievement silentKingDefeated;
    public static final Map<String, Item> RELICS = new LinkedHashMap<>();
    private static boolean initialized;

    private LoreRegistry() {}

    public static void register() {
        if (initialized) return;
        journal = new ItemProsperityJournal();
        GameRegistry.registerItem(journal, "ProsperityHistory");
        CreativeTabManager.addItemToTab(new ItemStack(journal));
        heterogeneousCore = new ItemCausalFragment("heterogeneous_core");
        GameRegistry.registerItem(heterogeneousCore, "DimensionalHeterogeneousCore");
        CreativeTabManager.addItemToTab(new ItemStack(heterogeneousCore));
        causalFragment = new ItemCausalFragment("causal_fragment");
        GameRegistry.registerItem(causalFragment, "CausalFragment");
        CreativeTabManager.addItemToTab(new ItemStack(causalFragment));
        // A lost chronicle can be rebound; this never grants the achievement or its sealed ending.
        GameRegistry.addShapelessRecipe(new ItemStack(journal), Items.book, Items.gold_nugget);
        for (String id : new String[] { "oath_fragment", "old_crown", "brass_chronicle", "patina_seal", "sigh_glass",
            "mire_memory", "royal_sap", "broken_edict" }) {
            Item relic = id.equals("oath_fragment") ? new ItemOathFragment() : new ItemProsperityRelic(id);
            RELICS.put(id, relic);
            GameRegistry.registerItem(relic, "ProsperityRelic_" + id);
            CreativeTabManager.addItemToTab(new ItemStack(relic));
        }
        for (String id : HistoryProgress.NEW_RELICS) {
            Item relic = new ItemProsperityRelic(id);
            relic.setMaxStackSize(1);
            RELICS.put(id, relic);
            GameRegistry.registerItem(relic, "ProsperityRelic_" + id);
            CreativeTabManager.addItemToTab(new ItemStack(relic));
        }
        EchoTrophy.register();
        silentKingDefeated = new Achievement("achievement.gtsr.silentKing", "gtsr.silentKing", 0, 0, kingCrown(), null)
            .setSpecial()
            .registerStat();
        HistoryProgress.register();
        AchievementPage
            .registerAchievementPage(new AchievementPage("gtsr.history.page", HistoryProgress.achievements()) {

                @Override
                public String getName() {
                    return StatCollector.translateToLocal(super.getName());
                }
            });
        FMLCommonHandler.instance()
            .bus()
            .register(new LoreRegistry());
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(new LoreRegistry());
        HistoryEvents events = new HistoryEvents();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(events);
        FMLCommonHandler.instance()
            .bus()
            .register(events);
        FictionNetwork.register();
        NavigatorNetwork.register();
        FictionCinematic cinematic = new FictionCinematic();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(cinematic);
        FMLCommonHandler.instance()
            .bus()
            .register(cinematic);
        initialized = true;
    }

    public static ItemStack oathFragment() {
        return new ItemStack(RELICS.get("oath_fragment"));
    }

    public static ItemStack kingCrown() {
        return new ItemStack(RELICS.get("old_crown"));
    }

    public static boolean kingChapterUnlocked(EntityPlayer player) {
        return player instanceof EntityPlayerMP && silentKingDefeated != null
            && ((EntityPlayerMP) player).func_147099_x()
                .hasAchievementUnlocked(silentKingDefeated);
    }

    /** Journals do not stack and a compass is only issued when absent. Creative silently deletes overflow. */
    static boolean insertEntryGift(EntityPlayer player, ItemStack gift) {
        return player.inventory.getFirstEmptyStack() >= 0 && player.inventory.addItemStackToInventory(gift);
    }

    /** A refused world drop must leave the witness claim available for a retry. */
    static EntityItem dropWitness(EntityPlayer player, ItemStack gift) {
        EntityItem drop = new EntityItem(player.worldObj, player.posX, player.posY + .3, player.posZ, gift);
        drop.delayBeforeCanPickup = 10;
        drop.func_145797_a(player.getCommandSenderName());
        drop.func_145799_b(player.getCommandSenderName());
        if (!player.worldObj.spawnEntityInWorld(drop) || drop.isDead) return null;
        if (player.worldObj.getEntityByID(drop.getEntityId()) == drop
            || player.worldObj.loadedEntityList.contains(drop)) return drop;
        return null;
    }

    /** Consume the gift marker only after insertion or an owner-tagged drop succeeds. */
    public static boolean giveFirstJournal(EntityPlayer player) {
        if (!(player instanceof EntityPlayerMP) || player instanceof FakePlayer
            || player.worldObj.isRemote
            || !(player.worldObj.provider instanceof WorldProviderProsperityRuins)
            || !player.isEntityAlive()) return false;
        NBTTagCompound data = player.getEntityData();
        NBTTagCompound persisted = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        if (persisted.getBoolean(GIFT_KEY)) return false;
        ItemStack gift = new ItemStack(journal);
        if (!insertEntryGift(player, gift) && dropWitness(player, gift) == null) return false;
        persisted.setBoolean(GIFT_KEY, true);
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, persisted);
        ((EntityPlayerMP) player).inventoryContainer.detectAndSendChanges();
        return true;
    }

    /** Participants get the achievement; the entity's normal death owns the single crown drop. */
    public static void kingDefeated(EntitySilentKing king, DamageSource source, Collection<EntityPlayer> participants) {
        Set<UUID> awarded = new HashSet<>();
        if (source.getEntity() instanceof EntityPlayer) award((EntityPlayer) source.getEntity(), king, awarded);
        for (EntityPlayer player : participants) award(player, king, awarded);
    }

    private static void award(EntityPlayer player, EntitySilentKing king, Set<UUID> awarded) {
        if (!(player instanceof EntityPlayerMP) || player.worldObj != king.worldObj
            || player.capabilities.isCreativeMode
            || !awarded.add(player.getUniqueID())) return;
        if (!kingChapterUnlocked(player)) player.addStat(silentKingDefeated, 1);
        HistoryProgress.majorBossDefeated(player, "dc-10");
        LoreNetwork.send((EntityPlayerMP) player, false);
    }

    @SubscribeEvent
    public void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        giveFirstJournal(event.player);
        NavigatorNetwork.giveCompass(event.player);
    }

    @SubscribeEvent
    public void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        HistoryProgress.restoreArchive(event.player);
        giveFirstJournal(event.player);
        NavigatorNetwork.giveCompass(event.player);
    }

    @SubscribeEvent
    public void respawned(PlayerEvent.PlayerRespawnEvent event) {
        giveFirstJournal(event.player);
        NavigatorNetwork.giveCompass(event.player);
    }

    @SubscribeEvent
    public void joinedWorld(net.minecraftforge.event.entity.EntityJoinWorldEvent event) {
        if (event.entity instanceof EntityPlayer) {
            giveFirstJournal((EntityPlayer) event.entity);
            NavigatorNetwork.giveCompass((EntityPlayer) event.entity);
        }
    }
}
