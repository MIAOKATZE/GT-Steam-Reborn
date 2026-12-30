// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.loot;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.google.gson.Gson;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.util.GTOreDictUnificator;

/** Resolves the same four ordered pools for combat, MobsInfo and machine drops after item registration. */
public final class EchoLootCatalog {

    private EchoLootCatalog() {}

    /** Shared stack templates. Copy before giving to an entity, inventory or third-party API. */
    public static List<List<ItemStack>> pools(String code) {
        return Cache.POOLS.getOrDefault(code, Collections.emptyList());
    }

    private static final class Cache {

        static final Map<String, List<List<ItemStack>>> POOLS = load();
    }

    private static final class Table {

        Map<String, String> items;
        Map<String, List<Map<String, Integer>>> pools;
    }

    private static Map<String, List<List<ItemStack>>> load() {
        InputStream stream = EchoLootCatalog.class.getResourceAsStream("/assets/gtsr/loot/echo.json");
        if (stream == null) throw new IllegalStateException("Missing echo loot table");
        Table table;
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            table = new Gson().fromJson(reader, Table.class);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read echo loot table", e);
        }

        Map<String, ItemStack> items = new HashMap<>();
        List<String> missing = new ArrayList<>();
        table.items.forEach((id, key) -> {
            ItemStack stack = resolve(key);
            if (stack == null) missing.add(key);
            items.put(id, stack);
        });
        if (!missing.isEmpty()) GTSteamReborn.LOG.warn("[GTSR] Unavailable echo loot omitted: {}", missing);

        Map<String, List<List<ItemStack>>> result = new HashMap<>();
        table.pools.forEach((code, tiers) -> {
            if (tiers.size() != 4) throw new IllegalStateException("Expected four loot pools for " + code);
            List<List<ItemStack>> pools = new ArrayList<>(4);
            for (Map<String, Integer> tier : tiers) {
                List<ItemStack> stacks = new ArrayList<>(tier.size());
                tier.forEach((id, count) -> {
                    if (!items.containsKey(id) || count < 1 || count > 64)
                        throw new IllegalStateException("Invalid loot entry for " + code + ": " + id + " x " + count);
                    ItemStack template = items.get(id);
                    if (template == null) return;
                    ItemStack stack = template.copy();
                    stack.stackSize = count;
                    stacks.add(stack);
                });
                pools.add(Collections.unmodifiableList(stacks));
            }
            result.put(code, Collections.unmodifiableList(pools));
        });
        return result;
    }

    private static ItemStack resolve(String key) {
        String[] parts = key.split(":");
        if ("ore".equals(parts[0])) return GTOreDictUnificator.getFirstOre(parts[1], 1);
        Item item = GameRegistry.findItem(parts[0], parts[1]);
        return item == null ? null : new ItemStack(item, 1, parts.length == 3 ? Integer.parseInt(parts[2]) : 0);
    }
}
