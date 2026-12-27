// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.Arrays;

import net.minecraft.world.WorldServer;

import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.ChestTier;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.TileRemasterNode;

/** Observe the actual pressure registry ledger, without replacing a guard or opening the chest. */
final class FieldSeals {

    private FieldSeals() {}

    static String pick(RemasterSite site, boolean vault) {
        for (JsonObject entry : RemasterRuntime.nodes(site)) {
            if (!"chest".equals(RemasterRuntime.string(entry, "role", ""))) continue;
            String mode = RemasterRuntime.string(entry, "unlockMode", "");
            int tier = ChestTier.resolveTier(site, entry);
            if (vault ? "combat".equals(mode) && tier == 4 : "direct".equals(mode) && tier >= 1 && tier <= 2)
                return RemasterRuntime.string(entry, "id", "");
        }
        throw new IllegalStateException("No matching cache " + site.id() + " vault=" + vault);
    }

    static String inspect(RemasterSite site, WorldServer world, String node, String kind, Object target) {
        if (!kind.startsWith("@")) {
            if (!(target instanceof TileRemasterNode cage) || !"spawner".equals(cage.role)
                || !site.id()
                    .equals(cage.siteId)
                || !node.equals(cage.nodeId)) throw new IllegalStateException("Missing registry cage " + node);
            return "cage " + node;
        }
        if (!(target instanceof TileEntitySealedChest chest) || !site.id()
            .equals(chest.getRemasterSite()) || !node.equals(chest.getRemasterNode()))
            throw new IllegalStateException("Wrong chest " + node);
        int tier = chest.getTier();
        boolean open = RemasterRuntime.chestReady(chest);
        String sample = node + " tier=" + tier + " ready=" + open;
        if (tier != RemasterRuntime.rewardTier(chest)) throw new IllegalStateException("Wrong tier " + sample);
        if ("@public".equals(kind)) {
            if (tier < 1 || tier > 2 || !open) throw new IllegalStateException("Invalid public cache " + sample);
            return sample;
        }
        boolean guards = RemasterRuntime.combatCleared(world, site, site.prefab + "-guard-group");
        boolean boss = RemasterRuntime.combatCleared(world, site, site.prefab + "-boss-group");
        int[] marks;
        try {
            marks = (int[]) TestLabReflect.call(RemasterRuntime.class, "sealTargets", chest);
        } catch (Exception error) {
            throw new IllegalStateException("Missing seal telemetry", error);
        }
        sample += " bossClear=" + boss + " guardsClear=" + guards + " marks=" + Arrays.toString(marks);
        if (tier != 4 || open != (boss && guards)
            || marks == null
            || marks.length != 6
            || (marks[0] == 0) != open
            || marks[2] == 0
            || marks[3] == 0
            || marks[4] == 0
            || marks[5] != 0) throw new IllegalStateException("Invalid IV seal " + sample);
        return sample;
    }
}
