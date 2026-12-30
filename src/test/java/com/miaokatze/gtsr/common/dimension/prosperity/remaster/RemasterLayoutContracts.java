// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import static com.miaokatze.gtsr.ContractSupport.check;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.nbt.NBTTagCompound;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;

/** Test the coordinates that production reads, independent of decoration, camera and preview metadata. */
final class RemasterLayoutContracts {

    private static int value(JsonObject obj, String key) {
        return obj.get(key)
            .getAsInt();
    }

    private static String block(RemasterPrefab plan, int x, int y, int z) {
        for (RemasterPrefab.Run row : plan.slice(x >> 4, z >> 4)) {
            if (row.y == y && row.z == z && row.x <= x && x < row.x + row.length) return plan.palette[row.paletteIndex];
        }
        return "";
    }

    private static void body(RemasterPrefab plan, int x, int y, int z, EchoKind kind) {
        int radius = (int) Math.ceil((kind.width - 1) / 2);
        for (int i = x - radius; i <= x + radius; i++) for (int j = z - radius; j <= z + radius; j++) {
            String floor = block(plan, i, y - 1, j);
            check(!floor.isEmpty() && !floor.equals("minecraft:air#0"), plan.id + " missing footing " + kind);
            for (int h = 0; h < kind.height; h++) {
                check("minecraft:air#0".equals(block(plan, i, y + h, j)), plan.id + " blocked admission " + kind);
            }
        }
    }

    private static void separated(int x, int z, JsonObject other, String name) {
        int dx = value(other, "x") - x, dz = value(other, "z") - z;
        check(dx * dx + dz * dz >= 16 * 16, name + " within another cage's activation radius");
    }

    private static int cages(RemasterPrefab plan) {
        JsonArray cages = plan.metadata.getAsJsonArray("spawnerPlan");
        if (cages == null || cages.size() == 0) return 0;
        JsonArray previous = plan.metadata.getAsJsonArray("originalSpawners");
        check(previous.size() == cages.size(), plan.id + " changed cage count");
        for (int i = 0; i < cages.size(); i++) {
            JsonObject node = cages.get(i)
                .getAsJsonObject();
            JsonObject old = previous.get(i)
                .getAsJsonObject();
            String name = node.get("id")
                .getAsString();
            int x = value(node, "x"), y = value(node, "y"), z = value(node, "z");
            check(
                node.get("id")
                    .equals(old.get("id"))
                    && node.get("block")
                        .equals(old.get("block")),
                name);
            check(
                node.get("block")
                    .getAsString()
                    .equals(block(plan, x, y, z)),
                name + " wrong cage material");
            String prior = block(plan, value(old, "x"), value(old, "y"), value(old, "z"));
            check("minecraft:air#0".equals(prior), name + " old cage must remain clear");
            if (cages.size() > 1) separated(x, z, plan.metadata.getAsJsonObject("surfaceEntrance"), name);
            for (int k = 0; k < i; k++) separated(
                x,
                z,
                cages.get(k)
                    .getAsJsonObject(),
                name);
            String code = node.get("code")
                .getAsString();
            EchoKind unit = EchoKind.byCode(code);
            check(code.startsWith("dr-") && code.equals(unit.code), name + " reserved or retired species");
            JsonArray a = node.getAsJsonArray("approach");
            body(
                plan,
                a.get(0)
                    .getAsInt(),
                y,
                a.get(2)
                    .getAsInt(),
                unit);
        }
        return cages.size();
    }

    /** The saved direction of each sealed chest, in the released lootPlan7 order. */
    private static void savedChests(String id, String expected, int changed, int added) {
        String layout = id.equals("fallen_foundry") || id.equals("subsided_factory") ? "compact-prefab"
            : "natural-prefab";
        RemasterSite current = new RemasterSite(id, 0, 42, 60, 73, 91, layout);
        NBTTagCompound record = current.save();
        record.removeTag("planRevision");
        // The facing/count fixture compares the two released layouts, not future re-authored routes.
        current = RemasterSite.read(record);
        record.removeTag("distributedSpawners");
        RemasterSite saved = RemasterSite.read(record);
        check(
            current.id()
                .equals(saved.id()) && saved.originalSpawners,
            id + " old owner");
        check(!RemasterSite.read(current.save()).originalSpawners, id + " current owner");
        if (id.equals("subsided_factory")) {
            check(saved.minY() == 53 && current.minY() == 21, "Factory floor version");
            check(!saved.containsAuthored(100, 30, 120) && current.containsAuthored(100, 30, 120), "Factory depth");
        }
        JsonArray old = saved.plan().metadata.getAsJsonArray("lootPlan7");
        JsonArray fresh = current.plan().metadata.getAsJsonArray("lootPlan7");
        boolean factory = id.equals("subsided_factory");
        check(fresh.size() == expected.length() + added, id + " expanded chest count");
        check(old.size() == (factory ? expected.length() : fresh.size()), id + " saved chest count");
        // The old factory alone has its own frozen slice set. Elsewhere new vaults are append-only.
        Set<String> names = new HashSet<>();
        for (int i = 0; i < fresh.size(); i++) {
            JsonObject currentChest = fresh.get(i)
                .getAsJsonObject();
            String name = currentChest.get("id")
                .getAsString();
            check(names.add(name), id + " reused loot ledger " + name);
            if (i >= old.size()) continue;
            JsonObject chest = old.get(i)
                .getAsJsonObject();
            check(
                name.equals(
                    chest.get("id")
                        .getAsString())
                    && value(chest, "x") == value(currentChest, "x")
                    && value(chest, "z") == value(currentChest, "z")
                    && (factory || value(chest, "y") == value(currentChest, "y")),
                id + " saved chest " + name);
            int original = RemasterFacing.nodeMeta(saved, chest);
            int facing = RemasterFacing.nodeMeta(current, currentChest);
            if (i >= expected.length()) {
                check(original == facing && facing >= 2 && facing <= 5, id + " appended facing " + name);
                continue;
            }
            check(original == expected.charAt(i) - '0', id + " saved direction " + name);
            if (original != facing) changed--;
        }
        check(changed == 0, id + " chest direction changes");
    }

    static void verify() {
        savedChests("fallen_foundry", "542544353253344235345434425534", 16, 20);
        savedChests("fiction_expansion_project", "55555555", 6, 10);
        savedChests("oath_checkpoint", "545434452243425", 2, 0);
        savedChests("resonance_exchange", "3534343344243522", 1, 0);
        savedChests("subsided_factory", "4432452533425533422425334", 13, 20);
        int total = 0;
        Set<String> elites = new HashSet<>();
        for (String id : RemasterCatalog.ids()) {
            RemasterPrefab p = RemasterCatalog.get(id, 0);
            total += cages(p);
            if (!id.equals("subsided_factory")) RemasterArenaContracts.savedCages(p);
            Set<String> team = new HashSet<>();
            for (JsonElement raw : p.metadata.getAsJsonArray("spawns")) {
                JsonObject spot = raw.getAsJsonObject();
                String code = spot.get("code")
                    .getAsString();
                EchoKind kind = EchoKind.byCode(code);
                check(code.equals(kind.code) && !code.startsWith("do-"), id + " retired or event-only spawn");
                if (code.startsWith("dr-")) team.add(code);
                if (code.startsWith("di-")) check(elites.add(code), id + " duplicate elite " + code);
                body(p, value(spot, "x"), value(spot, "y"), value(spot, "z"), kind);
            }
            check(team.isEmpty() || team.size() > 1, id + " single-species guard team");
            if (id.equals("fiction_expansion_project")) body(p, 83, 1, 78, EchoKind.DO02);
        }
        check(elites.size() == 10, "Ten distinct active elites must guard the ten medium sites");
        check(total == 63, "Sealed spawner ledger coverage");
        RemasterArenaContracts.verify();
    }
}
