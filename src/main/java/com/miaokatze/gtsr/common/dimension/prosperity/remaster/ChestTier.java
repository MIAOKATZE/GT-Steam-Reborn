// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.framework.structure.GTSRWorldgenHash;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;

/** Classify the challenge from the owning site. A local captain is not a dungeon boss. */
public final class ChestTier {

    private ChestTier() {}

    public static boolean bossReward(RemasterSite site, JsonObject node) {
        if (!"combat".equals(RemasterRuntime.string(node, "unlockMode", ""))) return false;
        String module = RemasterRuntime.string(node, "combatModule", "");
        return ("fallen_foundry".equals(site.prefab) && "foundry-boss-group".equals(module))
            || ("subsided_factory".equals(site.prefab) && "factory-boss-group".equals(module));
    }

    public static boolean observerReward(RemasterSite site, JsonObject node) {
        if (!"fiction_expansion_project".equals(site.prefab)
            || !"combat".equals(RemasterRuntime.string(node, "unlockMode", ""))
            || !"antimeme-victory".equals(RemasterRuntime.string(node, "combatModule", ""))) return false;
        return numberedVault(node, "antimeme-vault-", 10);
    }

    private static boolean numberedVault(JsonObject node, String prefix, int count) {
        String id = RemasterRuntime.string(node, "id", "");
        if (id.length() != prefix.length() + 1 || !id.startsWith(prefix)) return false;
        int index = id.charAt(prefix.length()) - '0';
        return index >= 0 && index < count;
    }

    /** Only the captain's vault is tied to both the captain and all barracks in that site. */
    static boolean captain(RemasterSite site, JsonObject node) {
        return "combat".equals(RemasterRuntime.string(node, "unlockMode", ""))
            && (site.prefab + "-boss-group").equals(RemasterRuntime.string(node, "combatModule", ""))
            && "medium".equals(RemasterRuntime.string(site.plan().metadata, "category", ""));
    }

    /** Stable per site. Select one vault without making successive visits reroll the contents. */
    private static boolean vault(RemasterSite site, JsonObject node) {
        String group = RemasterRuntime.string(node, "combatModule", ""), selected = null;
        long best = 0;
        for (JsonElement entry : RemasterRuntime.array(site.plan().metadata, "lootPlan7")) {
            JsonObject candidate = entry.getAsJsonObject();
            if (numberedVault(candidate, "deep-vault-", 3)
                || !"combat".equals(RemasterRuntime.string(candidate, "unlockMode", ""))
                || !group.equals(RemasterRuntime.string(candidate, "combatModule", ""))) continue;
            long roll = GTSRWorldgenHash.splitmix64(hash(site, candidate, "vault"));
            if (selected == null || roll > best) {
                best = roll;
                selected = RemasterRuntime.string(candidate, "id", "");
            }
        }
        return RemasterRuntime.string(node, "id", "")
            .equals(selected);
    }

    private static boolean defended(RemasterSite site, JsonObject node) {
        String module = RemasterRuntime.string(node, "combatModule", "");
        for (JsonElement entry : RemasterRuntime.array(site.plan().metadata, "encounterClusters7")) {
            JsonObject group = entry.getAsJsonObject();
            if (module.equals(RemasterRuntime.string(group, "id", ""))) return RemasterRuntime.array(group, "members")
                .size() >= 3
                || RemasterRuntime.array(group, "sealedSpawners")
                    .size() > 0;
        }
        return false;
    }

    public static int resolveTier(RemasterSite site, JsonObject node) {
        if (observerReward(site, node)) return 5;
        if (bossReward(site, node)) return numberedVault(node, "deep-vault-", 3) || vault(site, node) ? 5 : 4;
        if (captain(site, node)) return vault(site, node) ? 4 : 3;
        int fixed = clamp(RemasterRuntime.integer(node, "tier", 1));
        int lo = clamp(RemasterRuntime.integer(node, "tierMin", fixed));
        int hi = clamp(RemasterRuntime.integer(node, "tierMax", node.has("tierMin") ? lo : fixed));
        int cap = 2;
        if ("combat".equals(RemasterRuntime.string(node, "unlockMode", "")) && defended(site, node))
            cap = RemasterRuntime.industrialBossSite(site) ? 4 : 3;
        hi = Math.min(cap, Math.max(lo, hi));
        lo = Math.min(lo, hi);
        return lo + positive(GTSRWorldgenHash.splitmix64(hash(site, node, "tier")), hi - lo + 1);
    }

    public static int resolveNativeTier(TileEntitySealedChest tile, int fixed, boolean boss, boolean conditional) {
        fixed = clamp(fixed);
        if (!boss) return Math.min(conditional ? 4 : 2, fixed);
        // The old procedural ruins also classified minor guardians as bosses.
        if (tile.getEncounterId()
            .startsWith("echo:")) {
            com.miaokatze.gtsr.common.dimension.prosperity.echo.RuinSite owner = com.miaokatze.gtsr.common.dimension.prosperity.echo.RuinsEncounterData
                .get(tile.getWorldObj())
                .site(tile.getEncounterId());
            return owner != null && owner.kind < 2 && owner.kind >= 0 ? Math.max(3, fixed) : Math.min(2, fixed);
        }
        return Math.max(3, fixed);
    }

    public static int clamp(int tier) {
        return Math.max(1, Math.min(5, tier));
    }

    private static int positive(long hash, int bound) {
        return (int) ((hash & Long.MAX_VALUE) % bound);
    }

    private static long hash(RemasterSite site, JsonObject node, String purpose) {
        String key = site.seed + ":" + site.id() + ":" + RemasterRuntime.string(node, "id", "") + ":" + purpose;
        return hash(key);
    }

    private static long hash(String key) {
        long hash = 0xcbf29ce484222325L;
        for (int i = 0; i < key.length(); i++) {
            hash ^= key.charAt(i);
            hash *= 0x100000001b3L;
        }
        return hash;
    }
}
