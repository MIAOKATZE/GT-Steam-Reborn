// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.register;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.miaokatzecore.api.items.ItemOrderCatalog;

/**
 * 创造模式物品栏管理器
 * 负责管理模组专属的创造模式标签页，包括图标设置、名称显示以及物品列表的维护。
 */
public class CreativeTabManager {

    private static final Logger LOG = LogManager.getLogger("gtsr");

    /**
     * 模组专属的创造模式标签页实例
     */
    public static final CreativeTabs CREATIVE_TAB = new CreativeTabs("gtsr") {

        /**
         * 获取标签页的图标物品
         * 使用测试硬币作为默认图标
         */
        @Override
        public Item getTabIconItem() {
            if (com.miaokatze.gtsr.common.api.enums.GTSRItemList.SteamSingularityEntangler.hasBeenSet()) {
                return com.miaokatze.gtsr.common.api.enums.GTSRItemList.SteamSingularityEntangler.getItem();
            }
            return net.minecraft.init.Items.diamond;
        }

        @Override
        public net.minecraft.item.ItemStack getIconItemStack() {
            if (com.miaokatze.gtsr.common.api.enums.GTSRItemList.SteamSingularityEntangler.hasBeenSet()) {
                return com.miaokatze.gtsr.common.api.enums.GTSRItemList.SteamSingularityEntangler.get(1);
            }
            return new net.minecraft.item.ItemStack(net.minecraft.init.Items.diamond);
        }

        /**
         * 获取标签页的显示名称（未本地化）
         */
        @Override
        public String getTranslatedTabLabel() {
            return "GT Steam Reborn";
        }

        /**
         * 向标签页中添加所有相关物品
         * 注意：Minecraft 1.7.10 中该方法名拼写为 displayAllReleventItems
         */
        @Override
        @SuppressWarnings({ "rawtypes", "unchecked" })
        public void displayAllReleventItems(List list) {
            for (ItemStack item : getItemsToAdd()) {
                if (item != null) {
                    list.add(item);
                }
            }
        }
    };

    private static final List<ItemStack> itemsToAdd = new ArrayList<>();

    public static void addItemToTab(ItemStack itemStack) {
        if (itemStack != null) {
            itemsToAdd.add(itemStack.copy());
            ItemOrderCatalog.invalidate();
        }
    }

    public static void addItemToTabFirst(ItemStack itemStack) {
        if (itemStack != null) {
            if (!itemsToAdd.isEmpty() && itemsToAdd.get(0)
                .isItemEqual(itemStack)) {
                return;
            }
            itemsToAdd.add(0, itemStack.copy());
            ItemOrderCatalog.invalidate();
        }
    }

    public static void initCreativeTab() {
        ItemOrderCatalog.register("gtsr", GTSRItemOrderCatalog::rawItems);
        LOG.info("正在初始化创造模式物品栏，当前包含 " + itemsToAdd.size() + " 个物品");
    }

    public static List<ItemStack> getItemsToAdd() {
        List<ItemStack> result = GTSRItemOrderCatalog.rawCreativeItems();
        ItemOrderCatalog.sort("gtsr", result);
        return result;
    }

    /** 注册入口收集的原始快照；目录供应器只能读取此方法，不能反调已排序目录。 */
    public static List<ItemStack> getRegisteredItems() {
        List<ItemStack> result = new ArrayList<>();
        for (ItemStack stack : itemsToAdd) result.add(stack.copy());
        return result;
    }
}
