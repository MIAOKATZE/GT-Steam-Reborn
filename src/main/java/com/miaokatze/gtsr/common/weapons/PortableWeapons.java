// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.weapons;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.EnumAction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.main.GTSteamReborn;
import com.miaokatze.miaokatzecore.api.firearm.EnchantableGun;
import com.miaokatze.miaokatzecore.api.firearm.FirearmCatalog;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.EntityRegistry;
import cpw.mods.fml.common.registry.GameRegistry;

public final class PortableWeapons {

    public static final Item[] weapons = new Item[WeaponKind.values().length];
    public static final Item[] ammo = new Item[weapons.length], mimicAmmo = new Item[weapons.length];
    static final WeaponController CONTROLLER = new WeaponController();
    private static boolean initialized;
    private static FirearmCatalog<Item, WeaponKind, WeaponKind, Void> catalog;

    public static void registerItems() {
        if (weapons[0] != null) return;
        String[] w = { "PortableLM12", "PortableT20", "PortableQLZ04", "PortableSingularity", "PortableContainment" },
            a = { "Ammo762Pack", "Ammo20Pack", "Ammo35Pack" };
        for (WeaponKind k : WeaponKind.values()) {
            weapons[k.id] = new WeaponItem(k).setUnlocalizedName("gtsr." + w[k.id])
                .setTextureName("gtsr:" + w[k.id]);
            if (k == WeaponKind.CONTAINMENT) {
                ammo[k.id] = new AmmoItem(k, false).setUnlocalizedName("gtsr.ContainmentAmmo")
                    .setTextureName("gtsr:ContainmentAmmo");
                GameRegistry.registerItem(weapons[k.id], w[k.id]);
                GameRegistry.registerItem(ammo[k.id], "ContainmentAmmo");
                GTSRItemList.PortableContainment.set(weapons[k.id]);
                GTSRItemList.ContainmentAmmo.set(ammo[k.id]);
                continue;
            }
            if (k == WeaponKind.SINGULARITY) {
                GameRegistry.registerItem(weapons[k.id], w[k.id]);
                GTSRItemList.PortableSingularity.set(weapons[k.id]);
                continue;
            }
            ammo[k.id] = new AmmoItem(k, false).setUnlocalizedName("gtsr." + a[k.id])
                .setTextureName("gtsr:SteamEntangledSingularity");
            GameRegistry.registerItem(weapons[k.id], w[k.id]);
            GameRegistry.registerItem(ammo[k.id], a[k.id]);
            String mimicName = "Mimic" + a[k.id];
            mimicAmmo[k.id] = new AmmoItem(k, true).setUnlocalizedName("gtsr." + mimicName)
                .setTextureName("gtsr:SteamEntangledSingularity");
            GameRegistry.registerItem(mimicAmmo[k.id], mimicName);
            GTSRItemList.valueOf(mimicName)
                .set(mimicAmmo[k.id]);
            GTSRItemList.valueOf(w[k.id])
                .set(weapons[k.id]);
            GTSRItemList.valueOf(a[k.id])
                .set(ammo[k.id]);
        }
        catalog = buildCatalog(
            weapons,
            ammo,
            mimicAmmo,
            GTSRItemList.SteamEntangledSingularity.getItem(),
            GTSRItemList.CriticalSteamEntangledSingularity.getItem());
    }

    /** The existing Forge items are the catalog keys. No part, rail or auxiliary item is registered. */
    static FirearmCatalog<Item, WeaponKind, WeaponKind, Void> buildCatalog(Item[] guns, Item[] packs, Item[] mimic,
        Item singularity, Item critical) {
        Map<Item, WeaponKind> firearms = new LinkedHashMap<>(), rounds = new LinkedHashMap<>();
        for (WeaponKind kind : WeaponKind.values()) {
            firearms.put(guns[kind.id], kind);
            if (kind == WeaponKind.SINGULARITY) {
                rounds.put(singularity, kind);
                rounds.put(critical, kind);
            } else {
                rounds.put(packs[kind.id], kind);
                if (mimic[kind.id] != null) rounds.put(mimic[kind.id], kind);
            }
        }
        FirearmCatalog.Builder<Item, WeaponKind, WeaponKind, Void> builder = FirearmCatalog
            .builder(firearms, rounds, Collections.emptyMap());
        for (WeaponKind kind : WeaponKind.values()) {
            if (mimic[kind.id] != null) builder.variant(packs[kind.id], mimic[kind.id]);
        }
        return builder.variant(singularity, critical)
            .build();
    }

    public static FirearmCatalog<Item, WeaponKind, WeaponKind, Void> catalog() {
        if (catalog == null) throw new IllegalStateException("Portable weapons have not been registered");
        return catalog;
    }

    public static boolean matches(ItemStack stack, WeaponKind kind, int type) {
        if (stack == null || stack.stackSize <= 0
            || catalog().ammo()
                .get(stack.getItem()) != kind)
            return false;
        if (kind == WeaponKind.SINGULARITY && stack.getItemDamage() != 0) return false;
        Item base = kind == WeaponKind.SINGULARITY ? GTSRItemList.SteamEntangledSingularity.getItem() : ammo[kind.id];
        if (type == 0) return stack.getItem() == base;
        List<Item> options = catalog.rounds(base);
        return type > 0 && type < options.size() && stack.getItem() == options.get(type);
    }

    public static void init() {
        if (initialized) return;
        initialized = true;
        WeaponEnchantments.init();
        WeaponNetwork.init();
        EntityRegistry.registerModEntity(
            EntityWeaponProjectile.class,
            "PortableWeaponProjectile",
            44,
            Loader.instance()
                .getIndexedModList()
                .get(GTSteamReborn.MODID)
                .getMod(),
            1024,
            1,
            true);
        EntityRegistry.registerModEntity(
            EntityWeaponSingularity.class,
            "PortableWeaponSingularity",
            45,
            Loader.instance()
                .getIndexedModList()
                .get(GTSteamReborn.MODID)
                .getMod(),
            1024,
            1,
            false);
        EntityRegistry.registerModEntity(
            EntityContainmentField.class,
            "PortableContainmentField",
            46,
            Loader.instance()
                .getIndexedModList()
                .get(GTSteamReborn.MODID)
                .getMod(),
            160,
            20,
            false);
        FMLCommonHandler.instance()
            .bus()
            .register(CONTROLLER);
    }

    public static WeaponKind kind(ItemStack s) {
        return s == null || catalog == null ? null
            : catalog.guns()
                .get(s.getItem());
    }

    public static WeaponKind ammoKind(ItemStack s) {
        return s != null && s.getItem() instanceof AmmoItem ? ((AmmoItem) s.getItem()).kind : null;
    }

    /** Use the Forge entity key without linking GTMD on standalone installations. */
    public static boolean isEmplacement(Entity entity) {
        if (entity == null) return false;
        String key = EntityList.getEntityString(entity);
        return "gtmd.emplacement".equals(key) || "gttacz.emplacement".equals(key);
    }

    public static final class WeaponItem extends Item implements EnchantableGun {

        @Override
        public boolean supportsBulletEnchantments(ItemStack stack) {
            return kind != WeaponKind.SINGULARITY && kind != WeaponKind.CONTAINMENT;
        }

        public final WeaponKind kind;

        WeaponItem(WeaponKind k) {
            kind = k;
            setMaxStackSize(1);
            setCreativeTab(gregtech.api.GregTechAPI.TAB_GREGTECH);
        }

        @Override
        public EnumAction getItemUseAction(ItemStack s) {
            return EnumAction.none;
        }

        @Override
        public int getMaxItemUseDuration(ItemStack s) {
            return 72000;
        }

        @Override
        public boolean onLeftClickEntity(ItemStack s, EntityPlayer player, net.minecraft.entity.Entity entity) {
            return true;
        }

        @Override
        public int getItemEnchantability() {
            return 16;
        }

        @Override
        public boolean isItemTool(ItemStack stack) {
            return true;
        }

        @Override
        public ItemStack onItemRightClick(ItemStack s, World w, EntityPlayer p) {
            p.setItemInUse(s, 72000);
            return s;
        }
    }

    public static final class AmmoItem extends Item {

        public final WeaponKind kind;

        public final boolean mimic;

        @Override
        public boolean hasEffect(ItemStack stack, int pass) {
            return mimic;
        }

        @Override
        public void onUpdate(ItemStack stack, World world, net.minecraft.entity.Entity entity, int slot, boolean held) {
            if (kind == WeaponKind.CONTAINMENT || world.isRemote || !(entity instanceof EntityPlayer)) return;
            EntityPlayer player = (EntityPlayer) entity;
            long now = world.getTotalWorldTime();
            if (!mimic) {
                if (WeaponController.remaining(stack) == 0 && slot >= 0
                    && slot < player.inventory.mainInventory.length
                    && player.inventory.mainInventory[slot] == stack) player.inventory.mainInventory[slot] = null;
                return;
            }
            net.minecraft.nbt.NBTTagCompound n = WeaponController.data(stack);
            String owner = player.getUniqueID()
                .toString();
            if (!owner.equals(n.getString("regenOwner")) || n.getLong("regenTick") > now) {
                n.setString("regenOwner", owner);
                n.setLong("regenTick", now);
            }
            if (player.getEntityData()
                .getLong("gtsr.lastFiring") > now)
                player.getEntityData()
                    .setLong("gtsr.lastFiring", now);
            if (player.getEntityData()
                .getLong("gtsr.lastWeaponShot") > now)
                player.getEntityData()
                    .setLong("gtsr.lastWeaponShot", now);
            long quiet = Math.max(
                player.getEntityData()
                    .getLong("gtsr.lastFiring"),
                player.getEntityData()
                    .getLong("gtsr.lastWeaponShot"));
            if (now - quiet < 100 || stack.getItemDamage() <= 0) {
                n.setLong("regenTick", now);
                return;
            }
            long previous = n.hasKey("regenTick") ? n.getLong("regenTick") : now;
            if (!n.hasKey("regenTick")) n.setLong("regenTick", now);
            if (now - previous >= 40) {
                int rounds = kind == WeaponKind.LM12 ? 10 : kind == WeaponKind.T20 ? 3 : 1;
                stack.setItemDamage(Math.max(0, stack.getItemDamage() - rounds));
                n.setLong("regenTick", now);
                player.inventory.markDirty();
            }
        }

        AmmoItem(WeaponKind k, boolean mimic) {
            kind = k;
            this.mimic = mimic;
            setCreativeTab(gregtech.api.GregTechAPI.TAB_GREGTECH);
            if (k == WeaponKind.CONTAINMENT) setMaxStackSize(64);
            else {
                setMaxStackSize(1);
                setMaxDamage(k.capacity);
            }
        }
    }
}
