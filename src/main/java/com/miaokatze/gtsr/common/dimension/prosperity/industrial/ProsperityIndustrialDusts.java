// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
package com.miaokatze.gtsr.common.dimension.prosperity.industrial;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;

import com.miaokatze.gtsr.main.GTSteamReborn;
import com.miaokatze.gtsr.register.CreativeTabManager;

import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TextureSet;
import gregtech.api.interfaces.IIconContainer;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTUtility;

/**
 * Official Forge item identities and GT ore associations, without GT numeric material slots.
 */
public final class ProsperityIndustrialDusts {

    private static final Map<String, DustItem> ITEMS = new LinkedHashMap<>();
    private static boolean bound;

    private ProsperityIndustrialDusts() {}

    /** Called from GTSR preInit, while Forge's active mod container is GTSR. */
    public static void registerItems() {
        if (!ITEMS.isEmpty()) return;
        IndustrialMaterialColors.verifyCoverage(IndustrialRecipeLedger.get());
        for (IndustrialRecipeLedger.MaterialDefinition definition : IndustrialRecipeLedger.get().materials) {
            if (!"dust".equals(definition.phase)) continue;
            String name = registryName(definition.id);
            String path = name.substring(GTSteamReborn.MODID.length() + 1);
            DustItem item = new DustItem(definition, path);
            GameRegistry.registerItem(item, path);
            if (GameRegistry.findItem(GTSteamReborn.MODID, path) != item)
                throw new IllegalStateException("Industrial dust registered outside GTSR: " + name);
            ITEMS.put(definition.id, item);
            CreativeTabManager.addItemToTab(new ItemStack(item, 1, 0));
        }
    }

    /** Called at the end of the existing Materials handler, using GT's official canonical ore API. */
    public static void bindMaterials() {
        if (bound) return;
        if (ITEMS.isEmpty())
            throw new IllegalStateException("Register Forge industrial dust items during GTSR preInit");
        for (DustItem item : ITEMS.values()) {
            Materials material = ProsperityIndustrialMaterials.get(item.definition.id);
            if (material.mMetaItemSubID != -1) throw new IllegalStateException(
                "Industrial facade unexpectedly owns a GT numeric ID: " + material.mName);
            item.material = material;
            GTOreDictUnificator.set(OrePrefixes.dust, material, new ItemStack(item, 1, 0));
        }
        bound = true;
    }

    public static ItemStack get(String ledgerId, int count) {
        if (count <= 0) throw new IllegalArgumentException("Dust count must be positive");
        DustItem item = ITEMS.get(ledgerId);
        if (item == null) throw new IllegalArgumentException("Unregistered industrial dust: " + ledgerId);
        return GTUtility.copyAmountUnsafe(count, new ItemStack(item, 1, 0));
    }

    public static String registryName(String ledgerId) {
        if (ledgerId == null || !ledgerId.matches("planned:[a-z0-9_]+"))
            throw new IllegalArgumentException("Invalid industrial ledger identity: " + ledgerId);
        return GTSteamReborn.MODID + ":industrial_dust_" + ledgerId.substring("planned:".length());
    }

    public static String ledgerId(Item item) {
        if (!(item instanceof DustItem)) return null;
        String id = ((DustItem) item).definition.id;
        return ITEMS.get(id) == item ? id : null;
    }

    public static String ledgerId(ItemStack stack) {
        return stack == null || stack.getItemDamage() != 0 ? null : ledgerId(stack.getItem());
    }

    private static final class DustItem extends Item {

        private final IndustrialRecipeLedger.MaterialDefinition definition;
        private final int color;
        private Materials material;

        private DustItem(IndustrialRecipeLedger.MaterialDefinition definition, String path) {
            this.definition = definition;
            color = IndustrialMaterialColors.getARGB(definition.id) & 0xffffff;
            setUnlocalizedName(GTSteamReborn.MODID + "." + path);
            setCreativeTab(CreativeTabManager.CREATIVE_TAB);
            setMaxStackSize(OrePrefixes.dust.getDefaultStackSize());
        }

        @Override
        public String getItemStackDisplayName(ItemStack stack) {
            return material == null ? definition.en : OrePrefixes.dust.getLocalizedNameForItem(material);
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void registerIcons(IIconRegister register) {
            // TextureSet already schedules its official ITEM atlas icons; no duplicate assets or registrations.
        }

        @Override
        @SideOnly(Side.CLIENT)
        public int getSpriteNumber() {
            return 1;
        }

        @SideOnly(Side.CLIENT)
        private IIconContainer icon() {
            return TextureSet.SET_DULL.mTextures[OrePrefixes.dust.getTextureIndex()];
        }

        @Override
        @SideOnly(Side.CLIENT)
        public IIcon getIconFromDamage(int damage) {
            return icon().getIcon();
        }

        @Override
        @SideOnly(Side.CLIENT)
        public boolean requiresMultipleRenderPasses() {
            return true;
        }

        @Override
        @SideOnly(Side.CLIENT)
        public int getRenderPasses(int damage) {
            return icon().getOverlayIcon() == null ? 1 : 2;
        }

        @Override
        @SideOnly(Side.CLIENT)
        public IIcon getIcon(ItemStack stack, int pass) {
            return pass == 0 ? icon().getIcon() : icon().getOverlayIcon();
        }

        @Override
        @SideOnly(Side.CLIENT)
        public int getColorFromItemStack(ItemStack stack, int pass) {
            return pass == 0 ? color : 0xffffff;
        }
    }
}
