// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.loot;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.entity.EntityLiving;
import net.minecraft.item.ItemStack;

import com.kuba6000.mobsinfo.api.MobDrop;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.EchoTrophy;

import cpw.mods.fml.common.Optional;

/** A tier is either a fixed number of distinct picks or one fractional pick, in hundredths. */
public final class EchoLoot {

    private static final int[] ORDINARY = { 100, 40, 8, 1 };
    private static final int[] BEE = { 100, 40, 9, 0 };
    private static final int[] ELITE = { 200, 100, 60, 10 };
    private static final int[] BOSS = { 300, 200, 100, 45 };

    private EchoLoot() {}

    private static int[] rates(String code) {
        if ("dr-18".equals(code)) return BEE;
        if (code.startsWith("dr-")) return ORDINARY;
        return code.startsWith("di-") ? ELITE : BOSS;
    }

    @FunctionalInterface
    private interface TrophyRoll {

        void accept(EchoTrophy item, int percent, int min, int max);
    }

    private static void trophies(String code, TrophyRoll roll) {
        switch (code) {
            case "dc-02" -> {
                roll.accept(EchoTrophy.FURNACE_PLATE, 85, 4, 12);
                roll.accept(EchoTrophy.OVERLOAD_VALVE, 25, 1, 2);
            }
            case "dc-08" -> {
                roll.accept(EchoTrophy.HIVE_SHELL, 90, 6, 16);
                roll.accept(EchoTrophy.ECHO_SAC, 20, 1, 3);
            }
            case "dc-10" -> {
                roll.accept(EchoTrophy.ROYAL_SCALE, 80, 3, 9);
                roll.accept(EchoTrophy.SILENT_SEAL, 15, 1, 1);
            }
            default -> {
                if (code.startsWith("di-")) roll.accept(EchoTrophy.SOLID_ECHO, 35, 1, 1);
                if (code.startsWith("dr-")) roll.accept(EchoTrophy.ECHO_FLAKE, 3, 1, 1);
            }
        }
    }

    public static void drop(EntityLiving entity, String code) {
        List<List<ItemStack>> pools = EchoLootCatalog.pools(code);
        if (pools.isEmpty()) return;
        int[] rates = rates(code);
        Random random = entity.getRNG();
        for (int tier = 0; tier < pools.size(); tier++) {
            List<ItemStack> pool = pools.get(tier);
            int rate = rates[tier];
            if (pool.isEmpty() || rate == 0) continue;
            if (rate < 100 && random.nextInt(100) >= rate) continue;
            if (rate <= 100) {
                entity.entityDropItem(
                    pool.get(random.nextInt(pool.size()))
                        .copy(),
                    .1F);
                continue;
            }
            // Only bosses draw multiple different items from a tier.
            List<ItemStack> remaining = new ArrayList<>(pool);
            for (int i = 0; i < rate / 100 && !remaining.isEmpty(); i++) {
                entity.entityDropItem(
                    remaining.remove(random.nextInt(remaining.size()))
                        .copy(),
                    .1F);
            }
        }
        trophies(code, (item, percent, min, max) -> {
            if (random.nextInt(100) < percent) {
                entity.entityDropItem(item.stack(min == max ? min : min + random.nextInt(max - min + 1)), .1F);
            }
        });
    }

    /**
     * MobsInfo and the crusher use marginal chances. Rare materials must not receive the crusher's flat looting bonus.
     */
    @Optional.Method(modid = "mobsinfo")
    public static void describe(ArrayList<MobDrop> drops, String code) {
        List<List<ItemStack>> pools = EchoLootCatalog.pools(code);
        if (pools.isEmpty()) return;
        int[] rates = rates(code);
        for (int tier = 0; tier < pools.size(); tier++) {
            List<ItemStack> pool = pools.get(tier);
            if (pool.isEmpty() || rates[tier] == 0) continue;
            int chance = Math.min(10000, Math.round(100F * rates[tier] / pool.size()));
            for (ItemStack item : pool) drops.add(
                MobDrop.create(item.copy())
                    .withChance(chance));
        }
        trophies(code, (item, percent, min, max) -> {
            MobDrop entry = MobDrop.create(item.stack(min))
                .withChance(percent * 100);
            if (max != min) entry.withAdditionalInfo("×" + min + "–" + max);
            drops.add(entry);
        });
    }
}
