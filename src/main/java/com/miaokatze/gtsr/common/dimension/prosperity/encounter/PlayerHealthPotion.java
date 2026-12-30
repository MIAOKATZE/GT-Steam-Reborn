// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.Collection;
import java.util.UUID;
import java.util.function.IntFunction;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.BaseAttributeMap;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Two independently timed wounds arbitrate a single modifier on the player's native health attribute. */
public abstract class PlayerHealthPotion extends Potion {

    public static final UUID MODIFIER_ID = UUID.fromString("86c9eae5-f2ec-4b16-92ba-1728831d77ea");
    private static final String CAP_KEY = "gtsrLifeDisintegrationCap";
    private static boolean listening;
    private final int ticks;

    PlayerHealthPotion(int id, int color, String name, int ticks) {
        super(id, true, color);
        setPotionName(name);
        setEffectiveness(1D);
        this.ticks = ticks;
    }

    static <P extends PlayerHealthPotion> P register(P current, int id, String key, IntFunction<P> factory) {
        if (current != null) {
            if (current.id != id) throw new IllegalStateException("Already registered GTSR potion." + key);
            return current;
        }
        if (id < 0 || id > 255 || id >= Potion.potionTypes.length) {
            throw new IllegalStateException(
                "Invalid GTSR potion." + key + "=" + id + ". Use an available potion slot in 0..255 on both sides");
        }
        if (Potion.potionTypes[id] != null) {
            throw new IllegalStateException(
                "GTSR potion." + key
                    + "="
                    + id
                    + " is occupied by "
                    + Potion.potionTypes[id].getName()
                    + ". Change config/gtsr/gtsr.cfg on both sides");
        }
        return factory.apply(id);
    }

    public static void registerEvents() {
        if (listening) return;
        listening = true;
        Events events = new Events();
        MinecraftForge.EVENT_BUS.register(events);
        FMLCommonHandler.instance()
            .bus()
            .register(events);
    }

    public void lock(EntityPlayer player) {
        if (player.worldObj.isRemote || !player.isEntityAlive()) return;
        float health = player.getHealth();
        if (!(health > 0) || !Float.isFinite(health)) return;
        player.removePotionEffect(id);
        if (this == LifeDisintegrationPotion.instance()) player.getEntityData()
            .setFloat(CAP_KEY, health);
        player.addPotionEffect(new PotionEffect(id, ticks, 0));
        if (!player.isPotionActive(id)) synchronize(player);
    }

    @Override
    public void applyAttributesModifiersToEntity(EntityLivingBase entity, BaseAttributeMap attributes, int amplifier) {
        synchronize(entity);
    }

    @Override
    public void removeAttributesModifiersFromEntity(EntityLivingBase entity, BaseAttributeMap attributes,
        int amplifier) {
        // Vanilla removes the finished effect from the active map before calling this hook.
        synchronize(entity);
    }

    @Override
    public boolean isReady(int duration, int amplifier) {
        return true;
    }

    @Override
    public void performEffect(EntityLivingBase entity, int amplifier) {
        synchronize(entity);
    }

    private static boolean active(EntityLivingBase entity, Potion potion) {
        return potion != null && entity.isPotionActive(potion.id);
    }

    private static boolean wounded(EntityLivingBase entity) {
        return active(entity, LifeDisintegrationPotion.instance())
            || active(entity, ObservationTerminationPotion.instance());
    }

    private static float synchronize(EntityLivingBase entity) {
        if (!(entity instanceof EntityPlayer) || entity.worldObj.isRemote) return Float.POSITIVE_INFINITY;
        boolean ordinary = active(entity, LifeDisintegrationPotion.instance());
        boolean eclipse = active(entity, ObservationTerminationPotion.instance());
        NBTTagCompound data = entity.getEntityData();
        if (!ordinary && data.hasKey(CAP_KEY)) data.removeTag(CAP_KEY);
        IAttributeInstance health = entity.getEntityAttribute(SharedMonsterAttributes.maxHealth);
        AttributeModifier previous = health.getModifier(MODIFIER_ID);
        if (!ordinary && !eclipse) {
            if (previous != null) health.removeModifier(previous);
            return Float.POSITIVE_INFINITY;
        }
        // A restored ordinary effect may lack its snapshot. Eclipse never writes over that snapshot.
        float cap = 1F;
        if (!eclipse) {
            cap = data.getFloat(CAP_KEY);
            if (!(cap > 0) || !Float.isFinite(cap)) {
                cap = entity.getHealth();
                if (!(cap > 0) || !Float.isFinite(cap)) return Float.POSITIVE_INFINITY;
                data.setFloat(CAP_KEY, cap);
            }
        }
        // The native attribute instance caches its total. Rebuild only if another modifier moved the ceiling.
        if (previous == null || entity.getMaxHealth() != cap) adjust(health, previous, cap);
        // Some packs clamp maxHealth to at least 1; this must never heal a surviving half-HP player.
        float limit = Math.min(cap, entity.getMaxHealth());
        if (entity.getHealth() > limit) entity.setHealth(limit);
        return limit;
    }

    private static void adjust(IAttributeInstance health, AttributeModifier previous, float cap) {
        Collection<?> modifiers = health.func_111122_c();
        double raw = health.getBaseValue();
        for (Object value : modifiers) {
            AttributeModifier modifier = (AttributeModifier) value;
            if (!MODIFIER_ID.equals(modifier.getID()) && modifier.getOperation() == 0) raw += modifier.getAmount();
        }
        double withBaseMultipliers = raw;
        for (Object value : modifiers) {
            AttributeModifier modifier = (AttributeModifier) value;
            if (!MODIFIER_ID.equals(modifier.getID()) && modifier.getOperation() == 1)
                withBaseMultipliers += raw * modifier.getAmount();
        }
        raw = withBaseMultipliers;
        for (Object value : modifiers) {
            AttributeModifier modifier = (AttributeModifier) value;
            if (!MODIFIER_ID.equals(modifier.getID()) && modifier.getOperation() == 2) raw *= 1D + modifier.getAmount();
        }
        // A smaller external maximum is never raised to the stored cap.
        double amount = raw > cap && Double.isFinite(raw) ? cap / raw - 1D : 0D;
        if (previous == null || Double.compare(previous.getAmount(), amount) != 0) {
            if (previous != null) health.removeModifier(previous);
            health.applyModifier(new AttributeModifier(MODIFIER_ID, "GTSR life disintegration", amount, 2));
        }
    }

    private static void remove(EntityPlayer player) {
        if (player.worldObj.isRemote) return;
        if (ObservationTerminationPotion.instance() != null)
            player.removePotionEffect(ObservationTerminationPotion.instance().id);
        if (LifeDisintegrationPotion.instance() != null)
            player.removePotionEffect(LifeDisintegrationPotion.instance().id);
        synchronize(player);
    }

    public static final class Events {

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void heal(LivingHealEvent event) {
            EntityLivingBase entity = event.entityLiving;
            if (!(entity instanceof EntityPlayer) || entity.worldObj.isRemote || !wounded(entity)) return;
            float available = synchronize(entity) - entity.getHealth();
            if (!(available > 0)) event.setCanceled(true);
            else event.amount = Math.min(event.amount, available);
        }

        @SubscribeEvent
        public void tick(TickEvent.PlayerTickEvent event) {
            if (event.phase == TickEvent.Phase.END && !event.player.worldObj.isRemote && wounded(event.player))
                synchronize(event.player);
        }

        /** Reconcile independently restored attributes and effects once on login or world transfer. */
        @SubscribeEvent
        public void join(EntityJoinWorldEvent event) {
            if (event.entity instanceof EntityPlayer player && !event.world.isRemote) synchronize(player);
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void death(LivingDeathEvent event) {
            if (event.entityLiving instanceof EntityPlayer player) remove(player);
        }

        @SubscribeEvent
        public void clone(PlayerEvent.Clone event) {
            if (event.wasDeath) remove(event.entityPlayer);
        }
    }
}
